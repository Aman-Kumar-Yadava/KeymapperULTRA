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
}
