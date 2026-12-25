package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.InputDispatcher
import com.example.engine.PointerScope
import com.example.engine.PointerSlotAllocator
import com.example.engine.PrivilegeManager
import com.example.engine.TouchInjectionSink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeTouchSink(var shouldStart: Boolean = true) : TouchInjectionSink {
    val commands = mutableListOf<String>()
    override var isReady: Boolean = false
    override var backendLabel: String = "FakeMultiTouch"

    override fun start(): Boolean {
        isReady = shouldStart
        return shouldStart
    }

    override fun send(command: String): Boolean {
        if (!isReady) return false
        synchronized(commands) {
            commands.add(command)
        }
        return true
    }

    override fun stop() {
        isReady = false
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InputDispatcherTest {

    private fun createDispatcher(
        sink: FakeTouchSink,
        scope: TestScope
    ): InputDispatcher {
        val context: Context = ApplicationProvider.getApplicationContext()
        val pm = PrivilegeManager(context)
        return InputDispatcher(
            privilegeManager = pm,
            customSink = sink,
            scope = scope
        )
    }

    @Test
    fun simultaneousMultiPointerAllocationHasZeroCollisions() = runTest {
        val sink = FakeTouchSink()
        val dispatcher = createDispatcher(sink, this)
        assertTrue(dispatcher.startServer())

        assertTrue(dispatcher.pointerDown(InputDispatcher.OWNER_JOYSTICK, PointerScope.JOYSTICK, 300f, 700f))
        assertTrue(dispatcher.pointerDown(InputDispatcher.OWNER_VIEW, PointerScope.VIEW_CAMERA, 1700f, 500f))
        assertTrue(dispatcher.pointerDown("fire", PointerScope.GAME_ACTION, 1900f, 720f))
        assertTrue(dispatcher.pointerDown("scope", PointerScope.GAME_ACTION, 2000f, 450f))
        assertTrue(dispatcher.pointerDown("jump", PointerScope.GAME_ACTION, 2100f, 650f))
        assertTrue(dispatcher.pointerDown("crouch", PointerScope.GAME_ACTION, 2050f, 820f))

        assertEquals(6, dispatcher.activeSlotCount())
        val slots = dispatcher.slotAllocator.snapshot().map { it.slot }
        assertEquals(slots.size, slots.toSet().size)
        assertEquals(PointerSlotAllocator.SLOT_JOYSTICK, dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK)?.slot)
        assertEquals(PointerSlotAllocator.SLOT_VIEW, dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW)?.slot)
    }

    @Test
    fun releaseScopeReleasesOnlyViewPointerWhilePreservingJoystickAndFire() = runTest {
        val sink = FakeTouchSink()
        val dispatcher = createDispatcher(sink, this)
        dispatcher.startServer()

        dispatcher.pointerDown(InputDispatcher.OWNER_JOYSTICK, PointerScope.JOYSTICK, 300f, 700f)
        dispatcher.pointerDown(InputDispatcher.OWNER_VIEW, PointerScope.VIEW_CAMERA, 1700f, 500f)
        dispatcher.pointerDown("fire", PointerScope.GAME_ACTION, 1900f, 720f)

        dispatcher.releaseScope(PointerScope.VIEW_CAMERA)

        assertEquals(2, dispatcher.activeSlotCount())
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get("fire"))
        assertTrue(sink.commands.any { it.startsWith("U ${PointerSlotAllocator.SLOT_VIEW} ") })
    }

    @Test
    fun joystickDispatchIsSynchronouslyOrderedWithCenterDownThenEdgeMoves() = runTest {
        val sink = FakeTouchSink()
        val dispatcher = createDispatcher(sink, this)
        dispatcher.startServer()

        dispatcher.updateJoystickVector(300f, 700f, 300f, 560f, active = true)
        dispatcher.updateJoystickVector(300f, 700f, 400f, 600f, active = true)
        dispatcher.updateJoystickVector(300f, 700f, 300f, 700f, active = false)

        assertEquals(
            listOf(
                "D 0 300 700",
                "M 0 300 560",
                "M 0 400 600",
                "U 0 400 600"
            ),
            sink.commands
        )
        assertEquals(0, dispatcher.activeSlotCount())
    }

    @Test
    fun loopTapCancellationGuaranteesPointerUpCleanup() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val sink = FakeTouchSink()
        val context: Context = ApplicationProvider.getApplicationContext()
        val dispatcher = InputDispatcher(
            privilegeManager = PrivilegeManager(context),
            customSink = sink,
            scope = TestScope(testDispatcher)
        )
        dispatcher.startServer()

        dispatcher.startLoopTap(
            ownerKey = "rapid_fire",
            xPx = 1900,
            yPx = 720,
            intervalMs = 80,
            tapDurationMs = 30,
            maxDurationMs = 0
        )
        testDispatcher.scheduler.runCurrent()
        // Inside first tap hold while pointer is DOWN
        assertTrue(dispatcher.activeSlotCount() >= 1)

        // Cancel mid-tap and flush NonCancellable cleanup
        dispatcher.stopLoopTap("rapid_fire")
        testDispatcher.scheduler.advanceTimeBy(100)
        testDispatcher.scheduler.runCurrent()

        assertEquals(0, dispatcher.activeSlotCount())
        assertTrue(sink.commands.any { it.startsWith("D ") })
        assertTrue(sink.commands.last().startsWith("U "))
    }

    @Test
    fun macroCancellationGuaranteesPointerUpCleanup() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val sink = FakeTouchSink()
        val context: Context = ApplicationProvider.getApplicationContext()
        val dispatcher = InputDispatcher(
            privilegeManager = PrivilegeManager(context),
            customSink = sink,
            scope = TestScope(testDispatcher)
        )
        dispatcher.startServer()

        val macroJson = """
            [
              {"type":"SWIPE","xRatio":0.4,"yRatio":0.5,"endXRatio":0.8,"endYRatio":0.5,"durationMs":160},
              {"type":"DELAY","durationMs":100}
            ]
        """.trimIndent()
        assertTrue(dispatcher.executeMacro("combo", macroJson, 2000, 1000))
        testDispatcher.scheduler.advanceTimeBy(30)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, dispatcher.activeSlotCount())

        dispatcher.stopMacro("combo")
        testDispatcher.scheduler.advanceTimeBy(200)
        testDispatcher.scheduler.runCurrent()

        assertEquals(0, dispatcher.activeSlotCount())
        assertTrue(sink.commands.any { it.startsWith("U ") })
    }

    @Test
    fun failedStartAndStopAllLeaveZeroActivePointersAndReportErrors() = runTest {
        val sink = FakeTouchSink(shouldStart = false)
        val dispatcher = createDispatcher(sink, this)
        var capturedError: String? = null
        dispatcher.setErrorListener { capturedError = it }

        assertFalse(dispatcher.startServer())
        assertFalse(dispatcher.isServerReady)
        assertFalse(dispatcher.pointerDown("a", PointerScope.GAME_ACTION, 100f, 100f))
        assertNotNull(capturedError)
        assertEquals(0, dispatcher.activeSlotCount())

        // Now start properly, allocate multiple pointers, and verify stopAll clears all cleanly
        sink.shouldStart = true
        assertTrue(dispatcher.startServer())
        dispatcher.pointerDown("p1", PointerScope.GAME_ACTION, 100f, 100f)
        dispatcher.pointerDown("p2", PointerScope.GAME_ACTION, 200f, 200f)
        assertEquals(2, dispatcher.activeSlotCount())

        dispatcher.stopAll()
        assertEquals(0, dispatcher.activeSlotCount())
        assertTrue(sink.commands.contains("R"))
    }

    @Test
    fun setSystemCursorHiddenEmitsPrivilegedPointerCommands() = runTest {
        val sink = FakeTouchSink()
        val dispatcher = createDispatcher(sink, this)
        assertTrue(dispatcher.startServer())

        dispatcher.setSystemCursorHidden(true)
        dispatcher.setSystemCursorHidden(false)

        assertTrue(sink.commands.contains("PI 0"))
        assertTrue(sink.commands.contains("PI 1"))
    }

    @Test
    fun wasdAndViewOperateSimultaneouslyWithoutInterruptingJoystick() = runTest {
        val sink = FakeTouchSink()
        val dispatcher = createDispatcher(sink, this)
        assertTrue(dispatcher.startServer())

        // Hold W on Slot 0
        dispatcher.updateJoystickVector(300f, 700f, 300f, 560f, active = true)
        assertEquals(PointerSlotAllocator.SLOT_JOYSTICK, dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK)?.slot)

        // Move camera and trigger edge re-anchor on Slot 1 while W remains held
        dispatcher.updateViewDelta(1700f, 500f, 1780f, 510f, needsReanchor = false)
        dispatcher.updateViewDelta(1700f, 500f, 1860f, 520f, needsReanchor = true)
        dispatcher.updateJoystickVector(300f, 700f, 400f, 600f, active = true) // add D (diagonal)
        dispatcher.updateViewDelta(1700f, 500f, 1750f, 490f, needsReanchor = false)

        // Slot 0 MUST NEVER be lifted during any camera move or re-anchor
        assertFalse(
            "Joystick Slot 0 must never receive UP while WASD is held",
            sink.commands.any { it.startsWith("U ${PointerSlotAllocator.SLOT_JOYSTICK} ") }
        )
        assertTrue(
            "View Slot 1 must re-anchor cleanly",
            sink.commands.any { it.startsWith("U ${PointerSlotAllocator.SLOT_VIEW} ") }
        )
        assertEquals(2, dispatcher.activeSlotCount())
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_JOYSTICK))
        assertNotNull(dispatcher.slotAllocator.get(InputDispatcher.OWNER_VIEW))
    }

    @Test
    fun setInjectionAllowedFalseImmediatelyStopsLoopAndPreventsNewTaps() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val sink = FakeTouchSink()
        val context: Context = ApplicationProvider.getApplicationContext()
        val dispatcher = InputDispatcher(
            privilegeManager = PrivilegeManager(context),
            customSink = sink,
            scope = TestScope(testDispatcher)
        )
        assertTrue(dispatcher.startServer())

        // Start continuous loop tap
        dispatcher.startLoopTap(
            ownerKey = "loop_btn",
            xPx = 1800,
            yPx = 700,
            intervalMs = 40,
            tapDurationMs = 15,
            maxDurationMs = 0
        )
        testDispatcher.scheduler.advanceTimeBy(100)
        testDispatcher.scheduler.runCurrent()
        val downsBeforePause = sink.commands.count { it.startsWith("D ") }
        assertTrue("Loop should have tapped before pausing", downsBeforePause >= 2)

        // Simulate lock screen / leaving target app
        dispatcher.setInjectionAllowed(false)
        testDispatcher.scheduler.advanceTimeBy(2000)
        testDispatcher.scheduler.runCurrent()

        val downsAfterPause = sink.commands.count { it.startsWith("D ") }
        assertEquals("Zero new taps may fire after injection is blocked", downsBeforePause, downsAfterPause)
        assertEquals(0, dispatcher.activeSlotCount())
        assertFalse(dispatcher.dispatchTap("extra_tap", 500, 500))
        assertFalse(dispatcher.pointerDown("extra_down", PointerScope.GAME_ACTION, 500f, 500f))
        assertEquals(downsBeforePause, sink.commands.count { it.startsWith("D ") })
    }
}
