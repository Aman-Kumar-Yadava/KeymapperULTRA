package com.example

import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ComponentType
import com.example.data.model.FpsViewConfig
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.withControlConfig
import com.example.engine.GameInputBridge
import com.example.engine.InputDispatcher
import com.example.engine.KeyLabelMapper
import com.example.engine.PointerSlotAllocator
import com.example.engine.PrivilegeManager
import com.example.engine.TouchInjectionSink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class BridgeFakeSink : TouchInjectionSink {
    val commands = mutableListOf<String>()
    override var isReady: Boolean = false
    override var backendLabel: String = "BridgeFakeMultiTouch"

    override fun start(): Boolean {
        isReady = true
        return true
    }

    override fun send(command: String): Boolean {
        if (!isReady) return false
        synchronized(commands) { commands.add(command) }
        return true
    }

    override fun stop() {
        isReady = false
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameInputBridgeConcurrencyTest {

    private fun createBridge(
        sink: BridgeFakeSink,
        scope: TestScope,
        clockRef: () -> Long
    ): Pair<GameInputBridge, InputDispatcher> {
        val context: Context = ApplicationProvider.getApplicationContext()
        val pm = PrivilegeManager(context)
        val dispatcher = InputDispatcher(
            privilegeManager = pm,
            customSink = sink,
            scope = scope
        )
        dispatcher.startServer()
        val bridge = GameInputBridge(
            privilegeManager = pm,
            dispatcher = dispatcher,
            onMouseModeChanged = {},
            scope = scope,
            commandScope = scope,
            clockMs = clockRef
        )
        return bridge to dispatcher
    }

    @Test
    fun mouseSynDroppedDoesNotInterruptHeldWasd() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val nodes = listOf(
            KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
            KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.72f, yRatio = 0.50f)
        )
        bridge.updateMapping(nodes, 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Hold W on keyboard device /dev/input/event1
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W DOWN")
        testDispatcher.scheduler.runCurrent()
        assertTrue(bridge.keyboardState.isHeld(KeyEvent.KEYCODE_W))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))

        // Move mouse on /dev/input/event2 so bridge classifies it as a mouse device
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000028")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Emit SYN_DROPPED on the mouse device only
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_DROPPED 00000000")
        testDispatcher.scheduler.runCurrent()

        // WASD MUST stay held and Slot 0 MUST remain active!
        assertTrue("W must remain held after mouse SYN_DROPPED", bridge.keyboardState.isHeld(KeyEvent.KEYCODE_W))
        assertNotNull("Joystick Slot 0 must remain active after mouse SYN_DROPPED", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertFalse(
            "Slot 0 must not receive pointer UP on mouse SYN_DROPPED",
            sink.commands.any { it.startsWith("U ${PointerSlotAllocator.SLOT_JOYSTICK} ") }
        )
        // View Slot 1 was cleanly released/re-anchored
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
    }

    @Test
    fun manualViewButtonBindingActivatesLookOnlyWhileHeldAndPreservesWasd() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val customViewNode = KeyNode(
            id = 2L,
            componentType = ComponentType.FPS_VIEW,
            label = "VIEW",
            xRatio = 0.72f,
            yRatio = 0.50f
        ).withControlConfig(
            FpsViewConfig(
                inputBindingCode = KeyLabelMapper.CODE_MOUSE_RIGHT,
                inputBindingLabel = "Mouse-R",
                sensitivityX = 80,
                sensitivityY = 80
            )
        )
        bridge.updateMapping(
            listOf(
                KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
                customViewNode
            ),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Hold W on keyboard
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))

        // Move mouse WITHOUT holding Mouse-R -> View must NOT activate
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000030")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNull("View must stay inactive until bound Mouse-R is held", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Hold Mouse-R + move mouse -> BOTH Slot 0 (WASD) and Slot 1 (VIEW) active!
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_RIGHT DOWN")
        nowMs = 140L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000030")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Release Mouse-R -> ONLY Slot 1 releases; WASD Slot 0 remains active
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_RIGHT UP")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNotNull("WASD Slot 0 must remain active after releasing View hold button", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertTrue(bridge.keyboardState.isHeld(KeyEvent.KEYCODE_W))
    }

    @Test
    fun manualViewButtonBindingDoesNotHijackCursorMode() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val customViewNode = KeyNode(
            id = 2L,
            componentType = ComponentType.FPS_VIEW,
            label = "VIEW",
            xRatio = 0.72f,
            yRatio = 0.50f
        ).withControlConfig(
            FpsViewConfig(
                inputBindingCode = KeyLabelMapper.CODE_MOUSE_SIDE_1,
                inputBindingLabel = "Mouse-4"
            )
        )
        bridge.updateMapping(listOf(customViewNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.CURSOR_VISIBLE)

        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_SIDE DOWN")
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000030")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()

        assertNull("Custom View button must not activate camera look outside VIEW_LOCKED", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
    }

    @Test
    fun leavingForegroundImmediatelyCancelsActiveLoopTapAndBlocksNewTaps() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { 100L }

        val loopNode = KeyNode(
            id = 9L,
            componentType = ComponentType.TOUCH,
            label = "LoopFire",
            hotkeyCode = KeyEvent.KEYCODE_F,
            hotkeyLabel = "F",
            xRatio = 0.80f,
            yRatio = 0.70f
        ).withControlConfig(
            com.example.data.model.RepeatedTapConfig(
                hotkeyCode = KeyEvent.KEYCODE_F,
                hotkeyLabel = "F",
                xRatio = 0.80f,
                yRatio = 0.70f,
                repeatIntervalMs = 40,
                tapDurationMs = 15,
                activationMode = com.example.data.model.RepeatActivationMode.FIXED_DURATION,
                maxDurationMs = 5000
            )
        )
        bridge.updateMapping(listOf(loopNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)

        // Trigger fixed-duration loop tap (would otherwise keep tapping for 5 seconds even after key release!)
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_F DOWN")
        testDispatcher.scheduler.advanceTimeBy(120)
        testDispatcher.scheduler.runCurrent()
        val downsWhileInGame = sink.commands.count { it.startsWith("D ") }
        assertTrue("Loop tap must fire while game is in foreground", downsWhileInGame >= 2)

        // Device locks / user switches away from game
        bridge.setGameInForeground(false)
        assertFalse(dispatcher.isInjectionCurrentlyAllowed())

        // Advance past the rest of the 5-second loop duration and send more key events
        testDispatcher.scheduler.advanceTimeBy(5000)
        testDispatcher.scheduler.runCurrent()
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_F DOWN")
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()

        val downsAfterLock = sink.commands.count { it.startsWith("D ") }
        assertEquals("Loop tap MUST stop immediately on lock/background and never tap again", downsWhileInGame, downsAfterLock)
        assertEquals(0, dispatcher.activeSlotCount())
    }

    @Test
    fun customCursorHidesSystemCursorAndRoutesLeftClicksWhenActive() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { 100L }

        bridge.updateCursorPreferences(
            customCursorEnabled = true,
            preventDuplicateCursors = true,
            cursorSpeed = 1.0f,
            startXRatio = 0.5f,
            startYRatio = 0.5f
        )
        bridge.updateMapping(
            listOf(KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW")),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)
        assertTrue("Entering foreground in custom cursor mode must send PI 0", sink.commands.contains("PI 0"))

        // Simulate daemon confirming OS cursor is hidden
        bridge.customCursorEngine.updateSystemCursorState(
            com.example.data.model.SystemCursorState.HIDDEN_PRIVILEGED,
            "Hidden via setPointerIcon"
        )
        assertTrue(bridge.customCursorEngine.snapshot().shouldShowCustomCursor)

        // Move custom cursor and click left mouse button -> injects tap at custom cursor position!
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000032")
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_CURSOR_CLICK))

        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_CURSOR_CLICK))

        // Enter FPS View Mode -> custom cursor hides while OS cursor stays hidden
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)
        assertFalse(bridge.customCursorEngine.snapshot().shouldShowCustomCursor)
        assertEquals(
            com.example.data.model.PointerGrabStatus.ACTIVE_ROOT_GRAB,
            bridge.diagnostics.value.grabStatus
        )
    }

    @Test
    fun togglingHidePointerInViewModeImmediatelyEmitsDaemonCommand() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val sink = BridgeFakeSink()
        val (bridge, _) = createBridge(sink, testScope) { 100L }

        bridge.updateMapping(
            listOf(KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW")),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE,
            hidePointerInViewMode = true
        )
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)
        sink.commands.clear()

        bridge.setHidePointerInViewMode(false)
        assertTrue("Disabling hide pointer must send PI 1 immediately", sink.commands.contains("PI 1"))
        assertEquals(
            com.example.data.model.PointerGrabStatus.DISABLED_BY_USER,
            bridge.diagnostics.value.grabStatus
        )

        sink.commands.clear()
        bridge.setHidePointerInViewMode(true)
        assertTrue("Re-enabling hide pointer must send PI 0 immediately", sink.commands.contains("PI 0"))
    }

    @Test
    fun legacyToggleKeyOnFpsViewNodeDoesNotBlockFreeMouseMovement() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        // Simulate an older saved profile where hotkeyCode/hotkeyLabel held the mode-toggle key ("Mouse-M" / "L-Ctrl").
        val legacyViewNode = KeyNode(
            id = 3L,
            componentType = ComponentType.FPS_VIEW,
            label = "View",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_MIDDLE,
            hotkeyLabel = "Mouse-M",
            switchMouseHotkey = "Mouse-M",
            xRatio = 0.68f,
            yRatio = 0.44f
        )
        bridge.updateMapping(listOf(legacyViewNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event4: EV_REL REL_X 00000014")
        bridge.processEvdevLine("/dev/input/event4: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()

        assertNotNull("Legacy View node must still steer camera on free mouse movement", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
    }

    @Test
    fun comboReceiverSynDroppedDuringViewModePreservesHeldWasd() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val nodes = listOf(
            KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
            KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.72f, yRatio = 0.50f)
        )
        bridge.updateMapping(nodes, 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Both keyboard and mouse events arrive from the same 2.4GHz combo dongle (/dev/input/event5)
        bridge.processEvdevLine("/dev/input/event5: EV_KEY KEY_W DOWN")
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event5: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event5: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        bridge.processEvdevLine("/dev/input/event5: EV_SYN SYN_DROPPED 00000000")
        testDispatcher.scheduler.runCurrent()

        assertTrue("W must stay held on combo dongle SYN_DROPPED during VIEW_LOCKED", bridge.keyboardState.isHeld(KeyEvent.KEYCODE_W))
        assertNotNull("WASD Slot 0 must remain active", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNull("View Slot 1 should cleanly re-anchor", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
    }

    @Test
    fun evAbsAndTrailingFlushDriveViewWithoutWaitingForScreenEdge() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        bridge.updateMapping(
            listOf(KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.72f, yRatio = 0.50f)),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // First ABS sample initializes baseline; second ABS sample moves camera immediately without SYN_REPORT
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event6: EV_ABS ABS_X 00000200")
        bridge.processEvdevLine("/dev/input/event6: EV_ABS ABS_X 00000220")
        testDispatcher.scheduler.runCurrent()
        assertNotNull("EV_ABS delta must drive View slot immediately", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Delta inside 4ms throttle window must flush via trailing timer
        val movesBefore = sink.commands.count { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") }
        nowMs = 121L
        bridge.processEvdevLine("/dev/input/event6: EV_REL REL_X 00000018")
        nowMs = 126L
        testDispatcher.scheduler.advanceTimeBy(10L)
        testDispatcher.scheduler.runCurrent()
        val movesAfter = sink.commands.count { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") }
        assertTrue("Trailing flush must deliver delta after throttle window", movesAfter > movesBefore)
    }

    @Test
    fun presetTemplatesAndCatalogDefaultFpsViewToMouseMove() {
        val ffView = com.example.data.PresetTemplates.freeFirePreset.nodes.first { it.componentType == ComponentType.FPS_VIEW }
        val pubgView = com.example.data.PresetTemplates.pubgPreset.nodes.first { it.componentType == ComponentType.FPS_VIEW }
        val codView = com.example.data.PresetTemplates.codPreset.nodes.first { it.componentType == ComponentType.FPS_VIEW }
        val catView = com.example.data.BattlegroundButtonCatalog.items.first { it.componentType == ComponentType.FPS_VIEW }

        assertEquals(KeyLabelMapper.CODE_MOUSE_MOVE, ffView.hotkeyCode)
        assertEquals(KeyLabelMapper.CODE_MOUSE_MOVE, pubgView.hotkeyCode)
        assertEquals(KeyLabelMapper.CODE_MOUSE_MOVE, codView.hotkeyCode)
        assertEquals(KeyLabelMapper.CODE_MOUSE_MOVE, catView.defaultHotkeyCode)
    }

    @Test
    fun wasdCameraAndMultipleButtonsWorkSimultaneouslyWithZeroCollisions() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val nodes = listOf(
            KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
            KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.74f, yRatio = 0.48f),
            KeyNode(
                id = 3L,
                componentType = ComponentType.TOUCH,
                label = "Fire",
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.85f,
                yRatio = 0.72f,
                touchType = com.example.data.model.TouchBehaviorType.PRESS
            ),
            KeyNode(
                id = 4L,
                componentType = ComponentType.TOUCH,
                label = "Scope",
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_RIGHT,
                hotkeyLabel = "Mouse-R",
                xRatio = 0.88f,
                yRatio = 0.45f,
                touchType = com.example.data.model.TouchBehaviorType.PRESS
            ),
            KeyNode(
                id = 5L,
                componentType = ComponentType.TOUCH,
                label = "Jump",
                hotkeyCode = KeyEvent.KEYCODE_SPACE,
                hotkeyLabel = "Space",
                xRatio = 0.92f,
                yRatio = 0.64f,
                touchType = com.example.data.model.TouchBehaviorType.PRESS
            )
        )
        bridge.updateMapping(nodes, 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE, density = 3.0f)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Hold W + D (also testing numeric EV_KEY 00000001 format)
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W 00000001")
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_D 00000001")
        // Simultaneously hold Fire + Scope + Jump and burst mouse movement
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_RIGHT DOWN")
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_SPACE DOWN")
        nowMs = 120L
        repeat(15) {
            bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000008")
        }
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()

        // All 5 distinct inputs MUST be active simultaneously on unique slots!
        assertEquals(5, dispatcher.activeSlotCount())
        val slots = dispatcher.slotAllocator.snapshot().map { it.slot }
        assertEquals("Every active input must occupy a unique multitouch slot", 5, slots.toSet().size)
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNotNull(dispatcher.slotAllocator.get("node_3"))
        assertNotNull(dispatcher.slotAllocator.get("node_4"))
        assertNotNull(dispatcher.slotAllocator.get("node_5"))

        // Release only Fire & D; W, Scope, Jump, and View MUST stay down!
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_D 00000000")
        testDispatcher.scheduler.runCurrent()

        assertEquals(4, dispatcher.activeSlotCount())
        assertNull(dispatcher.slotAllocator.get("node_3"))
        assertNotNull(dispatcher.slotAllocator.get("node_4"))
        assertNotNull(dispatcher.slotAllocator.get("node_5"))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertTrue(bridge.keyboardState.isHeld(KeyEvent.KEYCODE_W))
        assertFalse(bridge.keyboardState.isHeld(KeyEvent.KEYCODE_D))
    }

    @Test
    fun highFrequencyMouseBurstDoesNotDuplicateInFlightViewCommands() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, _) = createBridge(sink, testScope) { nowMs }

        bridge.updateMapping(
            listOf(KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.74f, yRatio = 0.48f)),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Fire 20 rapid mouse packets within the same millisecond without running queued jobs yet
        nowMs = 120L
        repeat(20) {
            bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000005")
            bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        }
        testDispatcher.scheduler.runCurrent()

        val viewMoves = sink.commands.count { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") }
        assertTrue("Coalesced mouse burst should emit compact smooth steps (got $viewMoves)", viewMoves in 1..4)
    }

    @Test
    fun evdevPathValidationRejectsUnsafePaths() {
        assertTrue(GameInputBridge.isValidEvdevPath("/dev/input/event0"))
        assertTrue(GameInputBridge.isValidEvdevPath("/dev/input/event12"))
        assertFalse(GameInputBridge.isValidEvdevPath(null))
        assertFalse(GameInputBridge.isValidEvdevPath(""))
        assertFalse(GameInputBridge.isValidEvdevPath("/dev/input/event"))
        assertFalse(GameInputBridge.isValidEvdevPath("/dev/input/event2; id"))
        assertFalse(GameInputBridge.isValidEvdevPath("/dev/input/event2' && rm -rf /"))
        assertFalse(GameInputBridge.isValidEvdevPath("/dev/input/mouse0"))
    }

    @Test
    fun mousegrabOutputFormatDrivesNegativeRelativeDeltaAndKeepsWasdHeld() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        bridge.updateMapping(
            listOf(
                KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
                KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.74f, yRatio = 0.48f)
            ),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Hold W while receiving exact mousegrab.c formatted negative REL_X (-10 = fffffff6)
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W DOWN")
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X fffffff6")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()

        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        val viewSlot = dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW)
        assertNotNull("Negative hex REL_X from mousegrab must activate View slot", viewSlot)
        val moveCmd = sink.commands.lastOrNull { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") }
        assertNotNull("Expected View move command", moveCmd)
        val moveX = moveCmd!!.split(' ')[2].toFloat()
        assertTrue("Negative REL_X must move camera touch left of anchor (got $moveX)", moveX < 0.74f * 2400f)
    }

    @Test
    fun fireViewSeamlessHandoffFromViewAndBackWhileWasdHeld() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val fireViewNode = KeyNode(
            id = 3L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
            hotkeyLabel = "Mouse-L",
            xRatio = 0.16f,
            yRatio = 0.44f
        ).withControlConfig(
            com.example.data.model.FireViewConfig(
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.16f,
                yRatio = 0.44f,
                useViewSensitivity = true,
                keepFiringAtEdge = true
            )
        )
        bridge.updateMapping(
            listOf(
                KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
                KeyNode(id = 2L, componentType = ComponentType.FPS_VIEW, label = "VIEW", xRatio = 0.74f, yRatio = 0.48f),
                fireViewNode
            ),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // 1) Hold W on keyboard + steer camera on OWNER_VIEW
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W DOWN")
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        // 2) Press Mouse-L (Fire + View) -> OWNER_VIEW must release and OWNER_FIRE_VIEW must press at (384, 475)
        nowMs = 135L
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNull("VIEW must stop while Fire + View is held", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        val fireSlot = dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW)
        assertNotNull("Fire + View must hold Slot 1 while pressed", fireSlot)
        assertEquals(PointerSlotAllocator.SLOT_VIEW, fireSlot!!.slot)
        assertNotNull("WASD Slot 0 must remain active during Fire + View", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))

        // Verify fire finger landed at the placed Fire + View button position
        val fireDown = sink.commands.last { it.startsWith("D ${PointerSlotAllocator.SLOT_VIEW} ") }
        val fx = fireDown.split(' ')[2].toFloat()
        val fy = fireDown.split(' ')[3].toFloat()
        assertEquals(0.16f * 2400f, fx, 1.5f)
        assertEquals(0.44f * 1080f, fy, 1.5f)

        // 3) Move mouse while holding fire -> drags OWNER_FIRE_VIEW smoothly from (fx, fy)
        val cmdCountBeforeDrag = sink.commands.size
        nowMs = 150L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000018")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        val dragCmds = sink.commands.subList(cmdCountBeforeDrag, sink.commands.size)
        assertTrue("Expected drag move on Slot 1 during Fire + View", dragCmds.any { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") })
        assertFalse("Fire + View must not lift during normal drag", dragCmds.any { it.startsWith("U ${PointerSlotAllocator.SLOT_VIEW} ") })
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // 4) Large flick past edge with keepFiringAtEdge=true must NOT lift the firing finger
        val cmdCountBeforeEdge = sink.commands.size
        nowMs = 165L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000900")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        val edgeCmds = sink.commands.subList(cmdCountBeforeEdge, sink.commands.size)
        assertFalse("keepFiringAtEdge must prevent lifting Slot 1", edgeCmds.any { it.startsWith("U ${PointerSlotAllocator.SLOT_VIEW} ") })
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        // 5) Hold fire with NO mouse movement past normal idle timeout (1200ms) -> must NOT idle-lift
        testDispatcher.scheduler.advanceTimeBy(1200L)
        testDispatcher.scheduler.runCurrent()
        assertNotNull("Fire + View must stay held down even when mouse is stationary", dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        // 6) Release Mouse-L -> OWNER_FIRE_VIEW lifts, next mouse move smoothly resumes OWNER_VIEW, WASD stays held
        nowMs = 1400L
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        testDispatcher.scheduler.runCurrent()
        assertNull("OWNER_FIRE_VIEW must release on Mouse-L UP", dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        assertFalse(bridge.viewAimEngine.isFireViewHandoffActive())

        nowMs = 1416L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000018")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull("OWNER_VIEW must resume seamlessly after releasing Fire + View", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNotNull("WASD Slot 0 must remain held throughout full cycle", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
    }

    @Test
    fun fireViewAppliesIndependentSensitivityAndCleansUpOnForegroundExit() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val fireViewNode = KeyNode(
            id = 4L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = KeyEvent.KEYCODE_F,
            hotkeyLabel = "F",
            xRatio = 0.84f,
            yRatio = 0.70f
        ).withControlConfig(
            com.example.data.model.FireViewConfig(
                hotkeyCode = KeyEvent.KEYCODE_F,
                hotkeyLabel = "F",
                xRatio = 0.84f,
                yRatio = 0.70f,
                useViewSensitivity = false,
                sensitivityX = 160,
                sensitivityY = 120,
                invertX = true,
                smoothAimCurve = false
            )
        )
        bridge.updateMapping(listOf(fireViewNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.CURSOR_VISIBLE)

        // Keyboard trigger F works cleanly and applies inverted X drag
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_F DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000010")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        val moveCmd = sink.commands.last { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") }
        val moveX = moveCmd.split(' ')[2].toFloat()
        assertTrue("invertX=true must move fire finger left on positive REL_X (got $moveX)", moveX < 0.84f * 2400f)

        // Leaving foreground while holding Fire + View must release pointer and reset handoff state
        bridge.setGameInForeground(false)
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        assertFalse(bridge.viewAimEngine.isFireViewHandoffActive())
    }

    @Test
    fun fireViewAloneReplacesDeletedViewButtonWithDualInputs() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        // Notice: NO FPS_VIEW node in this profile — player deleted it and uses Fire + View alone!
        val fireViewOnlyNode = KeyNode(
            id = 5L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
            hotkeyLabel = "Mouse-L",
            xRatio = 0.85f,
            yRatio = 0.70f,
            switchMouseHotkey = "Mouse-M"
        ).withControlConfig(
            com.example.data.model.FireViewConfig(
                viewInputCode = KeyLabelMapper.CODE_MOUSE_MOVE,
                viewInputLabel = "Mouse-Move",
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.85f,
                yRatio = 0.70f,
                sensitivityX = 120,
                sensitivityY = 120,
                smoothAimCurve = false,
                switchMouseHotkey = "Mouse-M",
                keepFiringAtEdge = true
            )
        )
        bridge.updateMapping(
            listOf(
                KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f),
                fireViewOnlyNode
            ),
            2400,
            1080,
            KeyLabelMapper.CODE_MOUSE_MIDDLE
        )
        bridge.setGameInForeground(true)

        // Toggle into VIEW_LOCKED via Fire + View's mode hotkey even without an FPS_VIEW node
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_MIDDLE DOWN")
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_MIDDLE UP")
        testDispatcher.scheduler.runCurrent()
        assertEquals(MouseControlMode.VIEW_LOCKED, bridge.mouseModeMachine.mode)

        // 1) Normal look without Fire trigger pressed: drives OWNER_VIEW cleanly (NOT touching Fire button)
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W DOWN")
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000018")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull("Fire + View must steer normal camera View when FPS_VIEW is deleted", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        val normalViewDown = sink.commands.last { it.startsWith("D ${PointerSlotAllocator.SLOT_VIEW} ") }
        val vx = normalViewDown.split(' ')[2].toFloat()
        val vy = normalViewDown.split(' ')[3].toFloat()
        assertTrue("Normal View touch must NOT land on top of Fire button", kotlin.math.abs(vx - 0.85f * 2400f) > 50f || kotlin.math.abs(vy - 0.70f * 1080f) > 50f)

        // 2) Press Fire Trigger (Mouse-L): holds Fire at (0.85, 0.70) and drags with mouse without lifting
        nowMs = 140L
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        val fireDown = sink.commands.last { it.startsWith("D ${PointerSlotAllocator.SLOT_VIEW} ") }
        assertEquals(0.85f * 2400f, fireDown.split(' ')[2].toFloat(), 1.5f)
        assertEquals(0.70f * 1080f, fireDown.split(' ')[3].toFloat(), 1.5f)
        val fireDrag = sink.commands.last { it.startsWith("M ${PointerSlotAllocator.SLOT_VIEW} ") }
        assertTrue("Fire drag must move right from fire anchor", fireDrag.split(' ')[2].toFloat() > 0.85f * 2400f)

        // 3) Release Fire Trigger (Mouse-L UP): returns immediately to simple View behavior
        nowMs = 160L
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000018")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        assertNotNull("Simple View must resume automatically after Fire trigger release", dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNotNull("WASD must stay uninterrupted throughout", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
    }

    @Test
    fun fireViewWithManualViewInputBindingSupportsSeparateLookAndFire() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        // Standalone Fire + View where View Input = Mouse-R and Fire Trigger = Mouse-L
        val dualManualNode = KeyNode(
            id = 6L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
            hotkeyLabel = "Mouse-L",
            xRatio = 0.85f,
            yRatio = 0.70f
        ).withControlConfig(
            com.example.data.model.FireViewConfig(
                viewInputCode = KeyLabelMapper.CODE_MOUSE_RIGHT,
                viewInputLabel = "Mouse-R",
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.85f,
                yRatio = 0.70f
            )
        )
        bridge.updateMapping(listOf(dualManualNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Mouse move alone without Mouse-R or Mouse-L must NOT move camera
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        // Hold View Input (Mouse-R) -> steers normal camera View
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_RIGHT DOWN")
        nowMs = 140L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Press Fire Trigger (Mouse-L) while holding Mouse-R -> switches to Fire + Drag
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        nowMs = 160L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        // Release Fire Trigger while STILL holding Mouse-R -> smoothly resumes OWNER_VIEW
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        nowMs = 180L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Release Mouse-R -> stops camera cleanly
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_RIGHT UP")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))

        // Holding Fire Trigger ALONE (without Mouse-R) still holds Fire and drags camera
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        nowMs = 200L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000020")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
    }

    @Test
    fun cooldown06ModeFiresOncePer600MsOnRapidMouseScrollUp() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 1000L
        val sink = BridgeFakeSink()
        val (bridge, _) = createBridge(sink, testScope) { nowMs }

        val sprintNode = KeyNode(
            id = 77L,
            componentType = ComponentType.TOUCH,
            label = "Sprint",
            hotkeyCode = KeyLabelMapper.CODE_SCROLL_UP,
            hotkeyLabel = "Scroll-Up",
            touchType = com.example.data.model.TouchBehaviorType.COOLDOWN_06,
            xRatio = 0.80f,
            yRatio = 0.30f
        ).withControlConfig(
            com.example.data.model.TapConfig(
                hotkeyCode = KeyLabelMapper.CODE_SCROLL_UP,
                hotkeyLabel = "Scroll-Up",
                xRatio = 0.80f,
                yRatio = 0.30f,
                tapBehavior = com.example.data.model.TouchBehaviorType.COOLDOWN_06
            )
        )
        bridge.updateMapping(listOf(sprintNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)

        // First scroll-up tick at t=1000ms -> MUST trigger tap #1
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL 00000001")
        testDispatcher.scheduler.advanceTimeBy(30L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, sink.commands.count { it.startsWith("D ") })

        // Multiple extra scroll ticks inside 600ms window (1040ms, 1200ms, 1599ms) -> MUST all be ignored!
        nowMs = 1040L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL 00000001")
        nowMs = 1200L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL_HI_RES 00000078")
        nowMs = 1599L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL 00000001")
        testDispatcher.scheduler.advanceTimeBy(30L)
        testDispatcher.scheduler.runCurrent()
        assertEquals("Rapid extra scroll ticks within 0.6s must not double-toggle Sprint", 1, sink.commands.count { it.startsWith("D ") })

        // Next scroll-up tick at t=1600ms (exactly 600ms after first trigger) -> MUST trigger tap #2
        nowMs = 1600L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL 00000001")
        testDispatcher.scheduler.advanceTimeBy(30L)
        testDispatcher.scheduler.runCurrent()
        assertEquals("Scroll tick at >=600ms must trigger Sprint again", 2, sink.commands.count { it.startsWith("D ") })
    }

    @Test
    fun editOverlayKeepsCursorActiveRoutesClicksAndCapturesTriggerWithoutMouseMoveDrift() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { 100L }

        val gameFire = KeyNode(
            id = 88L,
            componentType = ComponentType.TOUCH,
            label = "Skill",
            hotkeyCode = KeyEvent.KEYCODE_F,
            hotkeyLabel = "F",
            xRatio = 0.85f,
            yRatio = 0.72f
        )
        bridge.updateMapping(listOf(gameFire), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)
        assertFalse(bridge.customCursorEngine.snapshot().shouldShowCustomCursor)

        // Enter Edit Mapping overlay -> custom cursor appears & mode shifts out of VIEW_LOCKED
        bridge.setEditOverlayActive(true)
        assertTrue(bridge.customCursorEngine.snapshot().shouldShowCustomCursor)
        assertEquals(MouseControlMode.CURSOR_VISIBLE, bridge.mouseModeMachine.mode)

        // Game hotkeys must NOT inject taps into node_88 while Edit Mapping overlay is open
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_F DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNull("Game hotkey F must not fire behind Edit Mapping overlay", dispatcher.slotAllocator.get("node_88"))

        // Left-click at cursor routes through OWNER_CURSOR_CLICK (simulating press-and-hold on canvas)
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_CURSOR_CLICK))

        // Long-press adds empty button and opens next-input capture with allowMouseMove = false
        var capturedCode = 0
        var capturedLabel = ""
        bridge.setNextInputCaptureListener({ code, label ->
            capturedCode = code
            capturedLabel = label
        }, allowMouseMove = false)
        testDispatcher.scheduler.runCurrent()
        assertNull("Starting capture must release OWNER_CURSOR_CLICK so pointer isn't stuck", dispatcher.slotAllocator.get(InputDispatcher.OWNER_CURSOR_CLICK))

        // Releasing Mouse-L UP from the press-and-hold must NOT accidentally bind Mouse-L, and small mouse movement must steer cursor without binding Mouse-Move!
        val beforeX = bridge.customCursorEngine.snapshot().xPx
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT UP")
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000018")
        assertEquals(0, capturedCode)
        assertTrue("Mouse drift during trigger capture must still move the native cursor", bridge.customCursorEngine.snapshot().xPx > beforeX)

        // User scrolls up -> immediately saved as the button's trigger!
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL 00000001")
        assertEquals(KeyLabelMapper.CODE_SCROLL_UP, capturedCode)
        assertEquals("Scroll-U", capturedLabel)

        bridge.setEditOverlayActive(false)
    }

    @Test
    fun swipeTriggerScalesDistanceBySensitivityAndDurationBySpeedWithoutStoppingWasd() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { 100L }

        val wasd = KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f)
        val swipeNode = KeyNode(
            id = 90L,
            componentType = ComponentType.SWIPE,
            label = "Swipe",
            hotkeyCode = KeyLabelMapper.CODE_SCROLL_UP,
            hotkeyLabel = "Scroll-U",
            xRatio = 0.40f,
            yRatio = 0.50f,
            endXRatio = 0.60f,
            endYRatio = 0.50f,
            swipeDurationMs = 200,
            swipeSpeed = 2.0f,
            swipeSensitivity = 1.5f
        ).withControlConfig(
            com.example.data.model.SwipeConfig(
                hotkeyCode = KeyLabelMapper.CODE_SCROLL_UP,
                hotkeyLabel = "Scroll-U",
                startXRatio = 0.40f,
                startYRatio = 0.50f,
                endXRatio = 0.60f,
                endYRatio = 0.50f,
                durationMs = 200,
                speedMultiplier = 2.0f,
                sensitivity = 1.5f
            )
        )
        bridge.updateMapping(listOf(wasd, swipeNode), 2000, 1000, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)

        // Hold W on WASD while triggering swipe via Scroll-Up
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_W DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))

        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_WHEEL 00000001")
        testDispatcher.scheduler.runCurrent()

        val swipeSlot = dispatcher.slotAllocator.get("${InputDispatcher.OWNER_SWIPE_PREFIX}node_90")
        assertNotNull("Swipe must start on its own slot without interfering with WASD", swipeSlot)
        assertNotNull("WASD must remain active during swipe", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))

        // duration = 200ms / 2.0x = 100ms total; advance 120ms to complete swipe cleanly
        testDispatcher.scheduler.advanceTimeBy(120L)
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get("${InputDispatcher.OWNER_SWIPE_PREFIX}node_90"))

        // Start = 0.40 * 2000 = 800. Base delta = 0.20 -> scaled by 1.5x = 0.30 -> end = 0.70 * 2000 = 1400!
        val swipeUp = sink.commands.last { it.startsWith("U ${swipeSlot!!.slot} ") }
        val upX = swipeUp.split(' ')[2].toFloat()
        assertEquals(1400f, upX, 3f)
        val swipeMoves = sink.commands.count { it.startsWith("M ${swipeSlot!!.slot} ") }
        assertTrue("Swipe must emit smooth intermediate moves (got $swipeMoves)", swipeMoves >= 4)
        assertNotNull("WASD must remain held after swipe finishes", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
    }

    @Test
    fun macroExecutesMultipleClicksAndSwipesWithCustomDelaysAndSafeRetrigger() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { 100L }

        val steps = listOf(
            com.example.data.model.MacroStep(
                type = "TAP",
                xRatio = 0.25f,
                yRatio = 0.50f,
                durationMs = 40,
                delayAfterMs = 150
            ),
            com.example.data.model.MacroStep(
                type = "SWIPE",
                xRatio = 0.50f,
                yRatio = 0.50f,
                endXRatio = 0.80f,
                endYRatio = 0.50f,
                durationMs = 100,
                delayAfterMs = 80
            ),
            com.example.data.model.MacroStep(
                type = "TAP",
                xRatio = 0.90f,
                yRatio = 0.75f,
                durationMs = 30,
                delayAfterMs = 0
            )
        )
        val macroNode = KeyNode(
            id = 91L,
            componentType = ComponentType.MACRO,
            label = "Combo",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_SIDE_1,
            hotkeyLabel = "Mouse-4",
            xRatio = 0.50f,
            yRatio = 0.50f,
            macroStepsJson = com.example.data.model.MacroStepCodec.encode(steps)
        ).withControlConfig(
            com.example.data.model.MacroConfig(
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_SIDE_1,
                hotkeyLabel = "Mouse-4",
                xRatio = 0.50f,
                yRatio = 0.50f,
                stepsJson = com.example.data.model.MacroStepCodec.encode(steps)
            )
        )
        bridge.updateMapping(listOf(macroNode), 1000, 1000, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)

        // Trigger macro with Mouse-4
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_SIDE DOWN")
        testDispatcher.scheduler.runCurrent()

        // t=0..40ms: Step 1 TAP is down at (250, 500)
        assertNotNull("Step 1 click must press down immediately", dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_91"))
        val down1 = sink.commands.last { it.startsWith("D ") }
        assertEquals(250f, down1.split(' ')[2].toFloat(), 1f)

        // Advance to t=50ms: Step 1 lifted, now sitting inside 150ms custom delay BEFORE Step 2 swipe
        testDispatcher.scheduler.advanceTimeBy(50L)
        testDispatcher.scheduler.runCurrent()
        assertNull("Step 1 must lift before custom delay completes", dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_91"))
        val downsBeforeSwipe = sink.commands.count { it.startsWith("D ") }
        assertEquals(1, downsBeforeSwipe)

        // Advance another 100ms (total 150ms -> still 40ms short of 40+150=190ms): Step 2 must NOT start early
        testDispatcher.scheduler.advanceTimeBy(100L)
        testDispatcher.scheduler.runCurrent()
        assertEquals("Custom delay between Click and Swipe must be respected", 1, sink.commands.count { it.startsWith("D ") })

        // Advance 50ms (total 200ms -> past 190ms): Step 2 SWIPE starts at (500, 500)
        testDispatcher.scheduler.advanceTimeBy(50L)
        testDispatcher.scheduler.runCurrent()
        assertEquals("Step 2 swipe must start after custom delay", 2, sink.commands.count { it.startsWith("D ") })
        assertNotNull(dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_91"))

        // Finish swipe + 80ms delay + final click (100 + 80 + 30 + buffer = 240ms)
        testDispatcher.scheduler.advanceTimeBy(240L)
        testDispatcher.scheduler.runCurrent()
        assertNull(dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_91"))
        val totalDowns = sink.commands.count { it.startsWith("D ") }
        assertEquals("All 3 macro actions (Click -> Swipe -> Click) must execute", 3, totalDowns)
        val lastDown = sink.commands.last { it.startsWith("D ") }
        assertEquals(900f, lastDown.split(' ')[2].toFloat(), 1f)

        // Release Mouse-4, then verify rapid double-retrigger does NOT orphan or cancel the second run's pointer
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_SIDE UP")
        sink.commands.clear()
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_SIDE DOWN")
        testDispatcher.scheduler.advanceTimeBy(10L)
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_SIDE UP")
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_SIDE DOWN")
        testDispatcher.scheduler.advanceTimeBy(15L)
        testDispatcher.scheduler.runCurrent()
        assertNotNull("Retriggered macro pointer must stay active and not be killed by first run's cancellation", dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_91"))
    }

    @Test
    fun threePlusParallelInputsWasdLoopJump100msAndFireViewNeverStopEachOther() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val wasdNode = KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f)
        val jumpLoopNode = KeyNode(
            id = 2L,
            componentType = ComponentType.TOUCH,
            label = "JumpLoop",
            hotkeyCode = KeyEvent.KEYCODE_SPACE,
            hotkeyLabel = "Space",
            xRatio = 0.90f,
            yRatio = 0.60f
        ).withControlConfig(
            com.example.data.model.RepeatedTapConfig(
                hotkeyCode = KeyEvent.KEYCODE_SPACE,
                hotkeyLabel = "Space",
                xRatio = 0.90f,
                yRatio = 0.60f,
                repeatIntervalMs = 100,
                tapDurationMs = 30,
                activationMode = com.example.data.model.RepeatActivationMode.WHILE_HELD
            )
        )
        val fireViewNode = KeyNode(
            id = 3L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
            hotkeyLabel = "Mouse-L",
            xRatio = 0.85f,
            yRatio = 0.72f
        ).withControlConfig(
            com.example.data.model.FireViewConfig(
                hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
                hotkeyLabel = "Mouse-L",
                xRatio = 0.85f,
                yRatio = 0.72f,
                keepFiringAtEdge = true
            )
        )
        bridge.updateMapping(listOf(wasdNode, jumpLoopNode, fireViewNode), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Start holding D (WASD Slot 0), Space 100ms loop (Slot 2), and Fire + View (Mouse-L on Slot 1) simultaneously
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_D DOWN")
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_SPACE DOWN")
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        testDispatcher.scheduler.runCurrent()

        assertNotNull("D must stay active on Slot 0", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull("Fire + View must stay active on Slot 1", dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))

        // Pump 12 cycles (1200ms) of continuous camera drags while Space jumps every 100ms and D stays held
        var loopDownSeen = 0
        val fireUpBefore = sink.commands.count { it.startsWith("U ${PointerSlotAllocator.SLOT_VIEW} ") }
        val joyUpBefore = sink.commands.count { it.startsWith("U ${PointerSlotAllocator.SLOT_JOYSTICK} ") }

        repeat(12) { cycle ->
            nowMs += 10L
            bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 0000000c")
            bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
            testDispatcher.scheduler.runCurrent()
            if (dispatcher.slotAllocator.get("node_2") != null) {
                loopDownSeen++
            }
            assertNotNull("D must remain down during jump cycle $cycle", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
            assertNotNull("Fire + View must NEVER stop in middle during cycle $cycle", dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
            nowMs += 90L
            testDispatcher.scheduler.advanceTimeBy(100L)
            testDispatcher.scheduler.runCurrent()
        }

        val fireUpAfter = sink.commands.count { it.startsWith("U ${PointerSlotAllocator.SLOT_VIEW} ") }
        val joyUpAfter = sink.commands.count { it.startsWith("U ${PointerSlotAllocator.SLOT_JOYSTICK} ") }
        assertTrue("Space loop must have tapped multiple times across 1200ms (saw $loopDownSeen)", loopDownSeen >= 6)
        assertEquals("Fire + View Slot 1 must have ZERO unexpected UP events while held", fireUpBefore, fireUpAfter)
        assertEquals("WASD Slot 0 must have ZERO unexpected UP events while D held", joyUpBefore, joyUpAfter)

        // Release Space & D; Fire + View STILL stays held until Mouse-L UP!
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_SPACE UP")
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_D UP")
        testDispatcher.scheduler.advanceTimeBy(50L)
        testDispatcher.scheduler.runCurrent()
        assertNotNull("Fire + View must stay held until its own trigger is released", dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
    }

    @Test
    fun macroExecutesConcurrentlyWithWasdAndFireViewWithoutStoppingEither() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        var nowMs = 100L
        val sink = BridgeFakeSink()
        val (bridge, dispatcher) = createBridge(sink, testScope) { nowMs }

        val wasd = KeyNode(id = 1L, componentType = ComponentType.JOYSTICK, label = "WASD", xRatio = 0.16f, yRatio = 0.72f)
        val fireView = KeyNode(
            id = 2L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = KeyLabelMapper.CODE_MOUSE_LEFT,
            hotkeyLabel = "Mouse-L",
            xRatio = 0.85f,
            yRatio = 0.72f
        ).withControlConfig(com.example.data.model.FireViewConfig(keepFiringAtEdge = true))
        val steps = listOf(
            com.example.data.model.MacroStep(type = "TAP", xRatio = 0.30f, yRatio = 0.50f, durationMs = 30, delayAfterMs = 40),
            com.example.data.model.MacroStep(type = "SWIPE", xRatio = 0.45f, yRatio = 0.50f, endXRatio = 0.65f, endYRatio = 0.50f, durationMs = 80, delayAfterMs = 0)
        )
        val macro = KeyNode(
            id = 3L,
            componentType = ComponentType.MACRO,
            label = "Combo",
            hotkeyCode = KeyEvent.KEYCODE_Q,
            hotkeyLabel = "Q",
            macroStepsJson = com.example.data.model.MacroStepCodec.encode(steps)
        ).withControlConfig(
            com.example.data.model.MacroConfig(
                hotkeyCode = KeyEvent.KEYCODE_Q,
                hotkeyLabel = "Q",
                stepsJson = com.example.data.model.MacroStepCodec.encode(steps)
            )
        )

        bridge.updateMapping(listOf(wasd, fireView, macro), 2400, 1080, KeyLabelMapper.CODE_MOUSE_MIDDLE)
        bridge.setGameInForeground(true)
        bridge.setMouseMode(MouseControlMode.VIEW_LOCKED)

        // Hold D + Fire+View + steer mouse, then trigger Q macro mid-spray
        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_D DOWN")
        bridge.processEvdevLine("/dev/input/event2: EV_KEY BTN_LEFT DOWN")
        nowMs = 120L
        bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 00000010")
        bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
        testDispatcher.scheduler.runCurrent()

        bridge.processEvdevLine("/dev/input/event1: EV_KEY KEY_Q DOWN")
        testDispatcher.scheduler.runCurrent()
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        assertNotNull(dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_3"))

        // Advance through entire macro + concurrent camera movement
        repeat(6) {
            nowMs += 35L
            bridge.processEvdevLine("/dev/input/event2: EV_REL REL_X 0000000a")
            bridge.processEvdevLine("/dev/input/event2: EV_SYN SYN_REPORT 00000000")
            testDispatcher.scheduler.advanceTimeBy(35L)
            testDispatcher.scheduler.runCurrent()
            assertNotNull("WASD must stay active throughout concurrent Macro + Fire+View", dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
            assertNotNull("Fire + View must stay active throughout concurrent Macro + WASD", dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW))
        }
        assertNull("Macro slot should finish cleanly after all steps", dispatcher.slotAllocator.get("${InputDispatcher.OWNER_MACRO_PREFIX}node_3"))
    }

    @Test
    fun macroStepDelayDeletionClearsDelayAndUpdatesTotalDuration() {
        val original = listOf(
            com.example.data.model.MacroStep(type = "TAP", xRatio = 0.25f, yRatio = 0.50f, durationMs = 40, delayAfterMs = 120),
            com.example.data.model.MacroStep(type = "SWIPE", xRatio = 0.50f, yRatio = 0.50f, endXRatio = 0.70f, endYRatio = 0.50f, durationMs = 140, delayAfterMs = 80)
        )
        assertEquals(380, com.example.data.model.MacroStepCodec.totalDurationMs(original))

        // Delete delay on the last step
        val updated = original.toMutableList().apply {
            this[1] = this[1].copy(delayAfterMs = 0)
        }
        val roundTripped = com.example.data.model.MacroStepCodec.parse(
            com.example.data.model.MacroStepCodec.encode(updated)
        )
        assertEquals(0, roundTripped[1].delayAfterMs)
        assertEquals(120, roundTripped[0].delayAfterMs)
        assertEquals(300, com.example.data.model.MacroStepCodec.totalDurationMs(roundTripped))
    }
}
