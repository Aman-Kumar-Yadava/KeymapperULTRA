package com.example

import android.view.KeyEvent
import com.example.engine.KeyboardStateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeyboardStateManagerTest {

    @Test
    fun continuousWHoldIgnoresRepeatsAndRemainsUninterrupted() {
        val manager = KeyboardStateManager()

        val initial = manager.onKeyDown(KeyEvent.KEYCODE_W, "kb1")
        assertTrue(initial.accepted)
        assertTrue(initial.joystickVector.active)
        assertEquals(0f, initial.joystickVector.unitX, 0.001f)
        assertEquals(-1f, initial.joystickVector.unitY, 0.001f)

        // Simulate 30 seconds of OS/evdev repeat events (e.g., 30 Hz = 900 repeats)
        repeat(900) {
            val rep = manager.onKeyDown(KeyEvent.KEYCODE_W, "kb1")
            assertFalse("Repeat keyDown should be deduplicated", rep.accepted)
            assertTrue(rep.joystickVector.active)
            assertEquals(0f, rep.joystickVector.unitX, 0.001f)
            assertEquals(-1f, rep.joystickVector.unitY, 0.001f)
        }

        assertEquals(1, manager.heldCount())
        val release = manager.onKeyUp(KeyEvent.KEYCODE_W, "kb1")
        assertTrue(release.accepted)
        assertFalse(release.joystickVector.active)
        assertEquals(0, manager.heldCount())
    }

    @Test
    fun diagonalVectorsAreNormalized() {
        val manager = KeyboardStateManager()
        val expected = 1f / sqrt(2f)

        manager.onKeyDown(KeyEvent.KEYCODE_W)
        val wa = manager.onKeyDown(KeyEvent.KEYCODE_A).joystickVector
        assertTrue(wa.active)
        assertEquals(-expected, wa.unitX, 0.001f)
        assertEquals(-expected, wa.unitY, 0.001f)

        manager.onKeyUp(KeyEvent.KEYCODE_A)
        val wd = manager.onKeyDown(KeyEvent.KEYCODE_D).joystickVector
        assertEquals(expected, wd.unitX, 0.001f)
        assertEquals(-expected, wd.unitY, 0.001f)

        manager.onKeyUp(KeyEvent.KEYCODE_W)
        val sd = manager.onKeyDown(KeyEvent.KEYCODE_S).joystickVector
        assertEquals(expected, sd.unitX, 0.001f)
        assertEquals(expected, sd.unitY, 0.001f)

        manager.onKeyUp(KeyEvent.KEYCODE_D)
        val sa = manager.onKeyDown(KeyEvent.KEYCODE_A).joystickVector
        assertEquals(-expected, sa.unitX, 0.001f)
        assertEquals(expected, sa.unitY, 0.001f)
    }

    @Test
    fun oppositeKeyCancellationAndPartialRelease() {
        val manager = KeyboardStateManager()

        // W + S cancels vertically to neutral
        manager.onKeyDown(KeyEvent.KEYCODE_W)
        val ws = manager.onKeyDown(KeyEvent.KEYCODE_S).joystickVector
        assertFalse(ws.active)
        assertEquals(0f, ws.unitX, 0.001f)
        assertEquals(0f, ws.unitY, 0.001f)

        // W + A + S results in pure left
        val was = manager.onKeyDown(KeyEvent.KEYCODE_A).joystickVector
        assertTrue(was.active)
        assertEquals(-1f, was.unitX, 0.001f)
        assertEquals(0f, was.unitY, 0.001f)

        // Releasing A leaves W + S neutral
        val afterA = manager.onKeyUp(KeyEvent.KEYCODE_A).joystickVector
        assertFalse(afterA.active)

        // Releasing S while holding W resumes forward movement
        val afterS = manager.onKeyUp(KeyEvent.KEYCODE_S).joystickVector
        assertTrue(afterS.active)
        assertEquals(0f, afterS.unitX, 0.001f)
        assertEquals(-1f, afterS.unitY, 0.001f)
    }

    @Test
    fun rapidDirectionTransitionsLeaveZeroStuckKeys() {
        val manager = KeyboardStateManager()
        val seq = listOf(
            KeyEvent.KEYCODE_W,
            KeyEvent.KEYCODE_A,
            KeyEvent.KEYCODE_S,
            KeyEvent.KEYCODE_D
        )
        repeat(20) {
            for (code in seq) {
                val down = manager.onKeyDown(code)
                assertTrue(down.joystickVector.active)
                val up = manager.onKeyUp(code)
                assertFalse(up.joystickVector.active)
            }
        }
        assertEquals(0, manager.heldCount())
    }

    @Test
    fun deviceDisconnectReleasesOnlyThatDevicesKeys() {
        val manager = KeyboardStateManager()

        manager.onKeyDown(KeyEvent.KEYCODE_W, "kb_usb")
        manager.onKeyDown(KeyEvent.KEYCODE_SPACE, "kb_usb")
        manager.onKeyDown(KeyEvent.KEYCODE_W, "kb_bt")
        manager.onKeyDown(KeyEvent.KEYCODE_D, "kb_bt")

        val (released, vectorAfter) = manager.onDeviceDisconnected("kb_usb")
        // SPACE was owned solely by kb_usb -> released; W is still held by kb_bt -> kept
        assertTrue(released.contains(KeyEvent.KEYCODE_SPACE))
        assertFalse(released.contains(KeyEvent.KEYCODE_W))
        assertTrue(manager.isHeld(KeyEvent.KEYCODE_W))
        assertTrue(manager.isHeld(KeyEvent.KEYCODE_D))
        assertFalse(manager.isHeld(KeyEvent.KEYCODE_SPACE))

        val expected = 1f / sqrt(2f)
        assertTrue(vectorAfter.active)
        assertEquals(expected, vectorAfter.unitX, 0.001f)
        assertEquals(-expected, vectorAfter.unitY, 0.001f)
    }

    @Test
    fun synDroppedClearsAllHeldKeysAndIncrementsCounter() {
        val manager = KeyboardStateManager()
        manager.onKeyDown(KeyEvent.KEYCODE_W, "kb1")
        manager.onKeyDown(KeyEvent.KEYCODE_SHIFT_LEFT, "kb1")
        manager.onKeyDown(KeyEvent.KEYCODE_R, "kb1")

        val (cleared, vec) = manager.onSynDropped()
        assertEquals(3, cleared.size)
        assertFalse(vec.active)
        assertEquals(0, manager.heldCount())
        assertEquals(1, manager.synDroppedCount())
    }

    @Test
    fun toggleLatchTracksIndependentOwners() {
        val manager = KeyboardStateManager()
        assertFalse(manager.isLatched("node_sprint"))
        assertTrue(manager.toggleLatch("node_sprint"))
        assertTrue(manager.isLatched("node_sprint"))
        assertFalse(manager.toggleLatch("node_sprint"))
        assertFalse(manager.isLatched("node_sprint"))

        assertTrue(manager.toggleLatch("node_crouch"))
        assertTrue(manager.clearLatch("node_crouch"))
        assertFalse(manager.isLatched("node_crouch"))
    }
}
