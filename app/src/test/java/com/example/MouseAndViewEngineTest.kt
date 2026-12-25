package com.example

import com.example.data.model.ComponentType
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.MouseDisplayPosition
import com.example.engine.DeviceRegistry
import com.example.engine.MouseModeMachine
import com.example.engine.ViewAimEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MouseAndViewEngineTest {

    private fun baseViewNode(
        xRatio: Float = 0.72f,
        yRatio: Float = 0.46f,
        sensX: Int = 100,
        sensY: Int = 100,
        switchedX: Int = 250,
        switchedY: Int = 250,
        mouseAccel: Float = 0f,
        counterAccel: Float = 0f,
        smooth: Boolean = false,
        customFrame: Boolean = false,
        preventFreeze: Boolean = false,
        onlyReleaseAtEdge: Boolean = false
    ) = KeyNode(
        componentType = ComponentType.FPS_VIEW,
        label = "VIEW",
        xRatio = xRatio,
        yRatio = yRatio,
        sensitivityX = sensX,
        sensitivityY = sensY,
        switchedSensitivityX = switchedX,
        switchedSensitivityY = switchedY,
        mouseAcceleration = mouseAccel,
        counterAcceleration = counterAccel,
        smoothAimCurve = smooth,
        customViewFrame = customFrame,
        viewFrameLeft = 0.55f,
        viewFrameTop = 0.20f,
        viewFrameRight = 0.90f,
        viewFrameBottom = 0.80f,
        preventViewFreeze = preventFreeze,
        onlyReleaseAtEdge = onlyReleaseAtEdge
    )

    @Test
    fun sensitivityAndSwitchedSensitivityScaleDeltas() {
        val engine = ViewAimEngine()
        engine.configure(2400, 1080, baseViewNode(sensX = 100, sensY = 50, switchedX = 200, switchedY = 200))

        engine.accumulateDelta(10f, 10f)
        val normal = engine.consumeStep(sensitivitySwitched = false)
        assertNotNull(normal)
        val dxNormal = normal!!.endX - normal.anchorX
        val dyNormal = normal.endY - normal.anchorY
        assertEquals(dxNormal * 0.5f, dyNormal, 0.05f)

        engine.accumulateDelta(10f, 10f)
        val switched = engine.consumeStep(sensitivitySwitched = true)
        assertNotNull(switched)
        val dxSwitched = switched!!.endX - switched.anchorX
        assertEquals(dxNormal * 2.0f, dxSwitched, 0.05f)
    }

    @Test
    fun mouseAccelerationBoostsAndCounterAccelerationDampsFastFlicks() {
        val flat = ViewAimEngine().apply {
            configure(2400, 1080, baseViewNode(mouseAccel = 0f, counterAccel = 0f))
            accumulateDelta(90f, 0f)
        }
        val flatDx = flat.consumeStep(false)!!.let { it.endX - it.anchorX }

        val boosted = ViewAimEngine().apply {
            configure(2400, 1080, baseViewNode(mouseAccel = 2.0f, counterAccel = 0f))
            accumulateDelta(90f, 0f)
        }
        val boostedDx = boosted.consumeStep(false)!!.let { it.endX - it.anchorX }

        val damped = ViewAimEngine().apply {
            configure(2400, 1080, baseViewNode(mouseAccel = 0f, counterAccel = 12f))
            accumulateDelta(90f, 0f)
        }
        val dampedDx = damped.consumeStep(false)!!.let { it.endX - it.anchorX }

        assertTrue("Acceleration must increase fast flick delta", boostedDx > flatDx)
        assertTrue("Counter-acceleration must damp fast flick delta", dampedDx < flatDx)
    }

    @Test
    fun smoothingAttenuatesFirstStepComparedToRaw() {
        val raw = ViewAimEngine().apply {
            configure(2400, 1080, baseViewNode(smooth = false))
            accumulateDelta(40f, 0f)
        }
        val rawStep = raw.consumeStep(false)!!.let { it.endX - it.anchorX }

        val smooth = ViewAimEngine().apply {
            configure(2400, 1080, baseViewNode(smooth = true))
            accumulateDelta(40f, 0f)
        }
        val smoothStep = smooth.consumeStep(false)!!.let { it.endX - it.anchorX }

        assertEquals(rawStep * 0.75f, smoothStep, 0.05f)
    }

    @Test
    fun leftHalfViewBadgeStillRoutesAnchorToRightHalf() {
        val engine = ViewAimEngine()
        engine.configure(2400, 1080, baseViewNode(xRatio = 0.25f, yRatio = 0.50f, customFrame = false))

        val (ax, _) = engine.defaultAnchor()
        assertTrue("VIEW anchor must stay safely on right half ($ax)", ax >= 2400f * 0.53f)
    }

    @Test
    fun customViewFrameAndPreventViewFreezeTriggerPredictiveReanchor() {
        val engine = ViewAimEngine()
        engine.configure(
            2400,
            1080,
            baseViewNode(
                xRatio = 0.80f,
                yRatio = 0.50f,
                sensX = 180,
                customFrame = true,
                preventFreeze = true
            )
        )
        val bounds = engine.frameBounds()
        assertEquals(2400f * 0.55f, bounds.minX, 1f)
        assertEquals(2400f * 0.90f, bounds.maxX, 1f)

        // Large horizontal flick drives beyond right edge margin -> must re-anchor cleanly
        engine.accumulateDelta(180f, 0f)
        val step = engine.consumeStep(false)
        assertNotNull(step)
        assertTrue("Expected predictive re-anchor near edge", step!!.needsReanchor)
        assertTrue(step.endX <= bounds.maxX)
        assertTrue(step.endX >= bounds.minX)
    }

    @Test
    fun pauseAndResumeProducesNoGhostDeltaAfterClear() {
        val engine = ViewAimEngine()
        engine.configure(2400, 1080, baseViewNode(smooth = true))
        engine.accumulateDelta(25f, 15f)
        assertNotNull(engine.consumeStep(false))

        engine.accumulateDelta(50f, 50f)
        engine.clearPendingDeltas()
        assertFalse(engine.hasPendingDelta())
        assertNull(engine.consumeStep(false))
    }

    @Test
    fun mouseModeMachineDefaultsToCursorAndEnforcesDebounceAndTransitions() {
        val machine = MouseModeMachine(initialMode = MouseControlMode.CURSOR_VISIBLE, toggleDebounceMs = 160L)
        assertEquals(MouseControlMode.CURSOR_VISIBLE, machine.mode)
        assertFalse(machine.isViewAimActive)

        machine.updateLastHiddenCursor(0.32f, 0.64f)
        machine.updateCustomCursorPosition(0.70f, 0.25f)

        val enterView = machine.toggleViewAndCursor(nowMs = 1000L, displayPosition = MouseDisplayPosition.LAST_HIDDEN)
        assertTrue(enterView.changed)
        assertEquals(MouseControlMode.VIEW_LOCKED, enterView.newMode)
        assertTrue(enterView.clearPendingDeltas)
        assertFalse(enterView.releaseViewPointer)

        // Duplicate toggle inside 160ms debounce window is ignored
        val bounce = machine.toggleViewAndCursor(nowMs = 1080L, displayPosition = MouseDisplayPosition.LAST_HIDDEN)
        assertFalse(bounce.changed)
        assertEquals(MouseControlMode.VIEW_LOCKED, bounce.newMode)

        // After debounce -> exits to CURSOR_VISIBLE, clears deltas, releases view pointer ONLY, restores last-hidden cursor
        val exitView = machine.toggleViewAndCursor(nowMs = 1250L, displayPosition = MouseDisplayPosition.LAST_HIDDEN)
        assertTrue(exitView.changed)
        assertEquals(MouseControlMode.CURSOR_VISIBLE, exitView.newMode)
        assertTrue(exitView.clearPendingDeltas)
        assertTrue(exitView.releaseViewPointer)
        assertEquals(0.32f, exitView.cursorRestoreXRatio, 0.001f)
        assertEquals(0.64f, exitView.cursorRestoreYRatio, 0.001f)

        // Mouse pick transition honors CUSTOMIZED cursor restore position
        val pick = machine.toggleMousePick(nowMs = 1600L, displayPosition = MouseDisplayPosition.CUSTOMIZED)
        assertTrue(pick.changed)
        assertEquals(MouseControlMode.MOUSE_PICK, pick.newMode)
        assertEquals(0.70f, pick.cursorRestoreXRatio, 0.001f)
        assertEquals(0.25f, pick.cursorRestoreYRatio, 0.001f)
    }

    @Test
    fun parseGeteventPDiscoversDynamicEvdevPaths() {
        val sample = """
            add device 1: /dev/input/event7
              name:     "Logitech G304 Lightspeed"
            add device 2: /dev/input/event9
              name:     "Keychron K6 Keyboard"
            add device 3: /dev/input/event3
              name:     "Virtual Touch"
        """.trimIndent()

        val map = DeviceRegistry.parseGeteventP(sample)
        assertEquals("/dev/input/event7", map["Logitech G304 Lightspeed"])
        assertEquals("/dev/input/event9", map["Keychron K6 Keyboard"])
        assertEquals("/dev/input/event3", map["Virtual Touch"])
        assertTrue(abs(map.size - 3) == 0)
    }

    @Test
    fun parseGeteventPPrefersRelNodeForMultiInterfaceMouse() {
        val sample = """
            add device 1: /dev/input/event4
              name:     "USB Gaming Receiver"
              events:
                KEY (0001): 0001 0002
            add device 2: /dev/input/event5
              name:     "USB Gaming Receiver"
              events:
                REL (0002): 0000 0001
                REL_X
                REL_Y
            add device 3: /dev/input/event6
              name:     "USB Gaming Receiver"
              events:
                KEY (0001): 0073 0074
        """.trimIndent()

        val map = DeviceRegistry.parseGeteventP(sample)
        assertEquals("/dev/input/event5", map["USB Gaming Receiver"])
    }
}
