package com.example

import android.view.KeyEvent
import com.example.data.model.AimScopeConfig
import com.example.data.model.AimScopeMode
import com.example.data.model.ComponentType
import com.example.data.model.ControlConfigCodec
import com.example.data.model.ControlSettingsKind
import com.example.data.model.FpsViewConfig
import com.example.data.model.HoldBehavior
import com.example.data.model.HoldConfig
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.MousePickActivation
import com.example.data.model.MousePickConfig
import com.example.data.model.MovementConfig
import com.example.data.model.ReleaseBehavior
import com.example.data.model.RepeatActivationMode
import com.example.data.model.RepeatCancelBehavior
import com.example.data.model.RepeatedTapConfig
import com.example.data.model.SystemCursorState
import com.example.data.model.TapConfig
import com.example.data.model.TouchBehaviorType
import com.example.data.model.resolveControlConfig
import com.example.data.model.withControlConfig
import com.example.data.model.withSyncedAnchor
import com.example.engine.CustomCursorEngine
import com.example.engine.KeyLabelMapper
import com.example.engine.KeyboardStateManager
import com.example.engine.ViewAimEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ControlConfigsAndCursorTest {

    @Test
    fun wasdConfigContainsNoTapOrHoldFieldsAndRoundTripsJson() {
        val node = KeyNode(
            id = 1L,
            componentType = ComponentType.JOYSTICK,
            label = "WASD",
            xRatio = 0.18f,
            yRatio = 0.72f,
            radiusDp = 54f
        )
        val initial = node.resolveControlConfig() as MovementConfig
        assertEquals(ControlSettingsKind.MOVEMENT_WASD, initial.kind)

        val customized = initial.copy(
            keyUpCode = KeyEvent.KEYCODE_I,
            keyUpLabel = "I",
            deadZone = 0.15f,
            diagonalScale = 0.9f,
            normalizeDiagonals = false,
            invertHorizontal = true
        )
        val encoded = ControlConfigCodec.encode(customized)
        val json = JSONObject(encoded)
        val forbiddenKeys = listOf(
            "tapBehavior",
            "holdBehavior",
            "releaseBehavior",
            "repeatIntervalMs",
            "loopIntervalMs",
            "pressDelayMs",
            "releaseDelayMs"
        )
        forbiddenKeys.forEach { bad ->
            assertFalse("WASD config JSON must NOT contain '$bad'", json.has(bad))
        }

        val updatedNode = node.withControlConfig(customized)
        val roundTripped = updatedNode.resolveControlConfig() as MovementConfig
        assertEquals(KeyEvent.KEYCODE_I, roundTripped.keyUpCode)
        assertEquals("I", roundTripped.keyUpLabel)
        assertEquals(0.15f, roundTripped.deadZone, 0.001f)
        assertEquals(0.9f, roundTripped.diagonalScale, 0.001f)
        assertFalse(roundTripped.normalizeDiagonals)
        assertTrue(roundTripped.invertHorizontal)
    }

    @Test
    fun fpsViewSensitivityXAndYAreStrictlyIndependent() {
        val node = KeyNode(
            id = 2L,
            componentType = ComponentType.FPS_VIEW,
            label = "VIEW",
            sensitivityX = 80,
            sensitivityY = 120
        )
        val cfg = node.resolveControlConfig() as FpsViewConfig
        val encoded = ControlConfigCodec.encode(cfg)
        val json = JSONObject(encoded)
        assertFalse(json.has("tapBehavior"))
        assertFalse(json.has("holdBehavior"))
        assertFalse(json.has("repeatIntervalMs"))

        // Changing H (X) sensitivity must NOT mutate V (Y) sensitivity
        val modified = cfg.copy(sensitivityX = 200)
        assertEquals(200, modified.sensitivityX)
        assertEquals(120, modified.sensitivityY)

        // Verify ViewAimEngine uses X and Y independently + respects inversion
        val engineA = ViewAimEngine()
        engineA.configureFromConfig(2400, 1080, cfg.copy(sensitivityX = 100, sensitivityY = 100, smoothAimCurve = false, counterAcceleration = 0f))
        engineA.accumulateDelta(10f, 10f)
        val stepA = engineA.consumeStep(false)!!
        val dxA = stepA.endX - stepA.anchorX
        val dyA = stepA.endY - stepA.anchorY

        val engineB = ViewAimEngine()
        engineB.configureFromConfig(2400, 1080, cfg.copy(sensitivityX = 200, sensitivityY = 100, smoothAimCurve = false, counterAcceleration = 0f))
        engineB.accumulateDelta(10f, 10f)
        val stepB = engineB.consumeStep(false)!!
        val dxB = stepB.endX - stepB.anchorX
        val dyB = stepB.endY - stepB.anchorY

        assertTrue("Doubling X sens must significantly increase horizontal delta", dxB > dxA * 1.5f)
        assertEquals("Doubling X sens must NOT change vertical delta", dyA, dyB, 0.5f)

        val engineInv = ViewAimEngine()
        engineInv.configureFromConfig(2400, 1080, cfg.copy(sensitivityX = 100, sensitivityY = 100, invertX = true, invertY = true, smoothAimCurve = false, counterAcceleration = 0f))
        engineInv.accumulateDelta(10f, 10f)
        val stepInv = engineInv.consumeStep(false)!!
        assertTrue("invertX must flip horizontal sign", (stepInv.endX - stepInv.anchorX) < 0f)
        assertTrue("invertY must flip vertical sign", (stepInv.endY - stepInv.anchorY) < 0f)
    }

    @Test
    fun distinctControlConfigsRoundTripAndNeverMutateUnrelatedNodes() {
        val tapNode = KeyNode(id = 10L, componentType = ComponentType.TOUCH, label = "Jump", touchType = TouchBehaviorType.TAP)
        val holdNode = KeyNode(id = 11L, componentType = ComponentType.TOUCH, label = "Crouch", touchType = TouchBehaviorType.HOLD)
        val repeatNode = KeyNode(id = 12L, componentType = ComponentType.TOUCH, label = "Fire", touchType = TouchBehaviorType.LOOP_TAP)
        val pickNode = KeyNode(id = 13L, componentType = ComponentType.MOUSE_PICK, label = "Pick")
        val scopeNode = KeyNode(id = 14L, componentType = ComponentType.AIM_SCOPE, label = "Scope")

        val nodes = listOf(tapNode, holdNode, repeatNode, pickNode, scopeNode)

        val updatedTap = (tapNode.resolveControlConfig() as TapConfig).copy(
            tapBehavior = TouchBehaviorType.DOWN_UP_TAP,
            pressDelayMs = 20,
            releaseDelayMs = 45
        )
        val updatedHold = (holdNode.resolveControlConfig() as HoldConfig).copy(
            holdBehavior = HoldBehavior.TOGGLE_LATCH,
            releaseBehavior = ReleaseBehavior.SECOND_PRESS_RELEASE
        )
        val updatedRepeat = (repeatNode.resolveControlConfig() as RepeatedTapConfig).copy(
            repeatIntervalMs = 60,
            tapDurationMs = 25,
            activationMode = RepeatActivationMode.FIXED_DURATION,
            maxDurationMs = 1200,
            cancelBehavior = RepeatCancelBehavior.FINISH_CURRENT_TAP
        )
        val updatedPick = (pickNode.resolveControlConfig() as MousePickConfig).copy(
            activationBehavior = MousePickActivation.HOLD_CURSOR,
            cursorDisplayPosition = MouseDisplayPosition.CUSTOMIZED
        )
        val updatedScope = (scopeNode.resolveControlConfig() as AimScopeConfig).copy(
            mode = AimScopeMode.TOGGLE,
            switchFpsSensitivity = true,
            scopedSensitivityX = 65,
            scopedSensitivityY = 85
        )

        val newList = nodes.map { if (it.id == 10L) it.withControlConfig(updatedTap) else it }
        // Ensure unrelated nodes are completely untouched
        assertEquals(holdNode, newList[1])
        assertEquals(repeatNode, newList[2])
        assertEquals(pickNode, newList[3])
        assertEquals(scopeNode, newList[4])

        assertEquals(updatedTap, newList[0].resolveControlConfig())
        assertEquals(updatedHold, holdNode.withControlConfig(updatedHold).resolveControlConfig())
        assertEquals(updatedRepeat, repeatNode.withControlConfig(updatedRepeat).resolveControlConfig())
        assertEquals(updatedPick, pickNode.withControlConfig(updatedPick).resolveControlConfig())
        assertEquals(updatedScope, scopeNode.withControlConfig(updatedScope).resolveControlConfig())
    }

    @Test
    fun customCursorHidesInFpsViewAndRestoresOnExit() {
        val engine = CustomCursorEngine()
        engine.configure(
            screenWidth = 2400,
            screenHeight = 1080,
            customCursorEnabled = true,
            preventDuplicateCursors = true,
            cursorSpeed = 1.0f,
            customStartXRatio = 0.25f,
            customStartYRatio = 0.75f
        )
        val ready = engine.updateSystemCursorState(SystemCursorState.HIDDEN_PRIVILEGED, "Hidden via InputManager")
        assertTrue(ready.shouldShowCustomCursor)
        assertFalse(ready.duplicateSuppressed)

        val moved = engine.applyDelta(100f, 50f)
        assertTrue(moved.xPx > ready.xPx)
        assertTrue(moved.yPx > ready.yPx)

        val clamped = engine.applyDelta(10000f, -10000f)
        assertEquals(2400f, clamped.xPx, 0.01f)
        assertEquals(0f, clamped.yPx, 0.01f)

        // Entering FPS View Mode MUST hide the custom cursor
        val inView = engine.onModeChanged(MouseControlMode.VIEW_LOCKED, MouseDisplayPosition.CUSTOMIZED)
        assertFalse(inView.shouldShowCustomCursor)

        // Exiting FPS View Mode restores custom cursor at configured position
        val restoredCustom = engine.onModeChanged(MouseControlMode.MOUSE_PICK, MouseDisplayPosition.CUSTOMIZED)
        assertTrue(restoredCustom.shouldShowCustomCursor)
        assertEquals(600f, restoredCustom.xPx, 1f)
        assertEquals(810f, restoredCustom.yPx, 1f)

        // Exiting with CENTER restores screen center
        engine.onModeChanged(MouseControlMode.VIEW_LOCKED, MouseDisplayPosition.CENTER)
        val restoredCenter = engine.onModeChanged(MouseControlMode.CURSOR_VISIBLE, MouseDisplayPosition.CENTER)
        assertTrue(restoredCenter.shouldShowCustomCursor)
        assertEquals(1200f, restoredCenter.xPx, 1f)
        assertEquals(540f, restoredCenter.yPx, 1f)
    }

    @Test
    fun customCursorPreventsDuplicatesWhenOsCursorHideBlocked() {
        val engine = CustomCursorEngine()
        engine.configure(
            screenWidth = 2400,
            screenHeight = 1080,
            customCursorEnabled = true,
            preventDuplicateCursors = true,
            cursorSpeed = 1.0f,
            customStartXRatio = 0.5f,
            customStartYRatio = 0.5f
        )
        val blocked = engine.updateSystemCursorState(SystemCursorState.HIDE_BLOCKED, "Blocked by ROM")
        assertFalse("Must suppress custom cursor to prevent duplicates", blocked.shouldShowCustomCursor)
        assertTrue(blocked.duplicateSuppressed)
        assertEquals(SystemCursorState.HIDE_BLOCKED, blocked.systemCursorState)

        // When user explicitly disables duplicate prevention, custom cursor preview is allowed
        engine.configure(
            screenWidth = 2400,
            screenHeight = 1080,
            customCursorEnabled = true,
            preventDuplicateCursors = false,
            cursorSpeed = 1.0f,
            customStartXRatio = 0.5f,
            customStartYRatio = 0.5f
        )
        val dualPreview = engine.snapshot()
        assertTrue(dualPreview.shouldShowCustomCursor)
        assertFalse(dualPreview.duplicateSuppressed)
    }

    @Test
    fun movementConfigDrivesKeyboardStateVectors() {
        val mgr = KeyboardStateManager()
        mgr.configureMovement(
            MovementConfig(
                keyUpCode = KeyEvent.KEYCODE_I,
                keyLeftCode = KeyEvent.KEYCODE_J,
                keyDownCode = KeyEvent.KEYCODE_K,
                keyRightCode = KeyEvent.KEYCODE_L,
                normalizeDiagonals = true,
                invertHorizontal = true,
                invertVertical = false
            )
        )
        val up = mgr.onKeyDown(KeyEvent.KEYCODE_I)
        assertTrue(up.isWasd)
        assertTrue(up.joystickVector.active)
        assertEquals(-1f, up.joystickVector.unitY, 0.01f)

        val diag = mgr.onKeyDown(KeyEvent.KEYCODE_L)
        // invertHorizontal flips +X right to negative
        assertTrue(diag.joystickVector.unitX < 0f)
        assertTrue(abs(diag.joystickVector.unitX - (-0.707f)) < 0.05f)
        assertNotEquals(0f, diag.joystickVector.unitY)
    }

    @Test
    fun fpsViewInputBindingRoundTripsAndSupportsManualCapture() {
        val node = KeyNode(
            id = 20L,
            componentType = ComponentType.FPS_VIEW,
            label = "VIEW",
            sensitivityX = 95,
            sensitivityY = 110
        )
        val initial = node.resolveControlConfig() as FpsViewConfig
        assertEquals("Mouse-Move", initial.inputBindingLabel)

        val boundMouseBtn = initial.copy(
            inputBindingCode = com.example.engine.KeyLabelMapper.CODE_MOUSE_RIGHT,
            inputBindingLabel = "Mouse-R"
        )
        val updatedNode = node.withControlConfig(boundMouseBtn)
        assertEquals(com.example.engine.KeyLabelMapper.CODE_MOUSE_RIGHT, updatedNode.hotkeyCode)
        assertEquals("Mouse-R", updatedNode.hotkeyLabel)

        val decoded = updatedNode.resolveControlConfig() as FpsViewConfig
        assertEquals(com.example.engine.KeyLabelMapper.CODE_MOUSE_RIGHT, decoded.inputBindingCode)
        assertEquals("Mouse-R", decoded.inputBindingLabel)
        assertEquals(95, decoded.sensitivityX)
        assertEquals(110, decoded.sensitivityY)

        // Manual mouse-move capture persists cleanly too
        val boundMove = decoded.copy(
            inputBindingCode = com.example.engine.KeyLabelMapper.CODE_MOUSE_MOVE,
            inputBindingLabel = "Mouse-Move"
        )
        val moveNode = updatedNode.withControlConfig(boundMove)
        val decodedMove = moveNode.resolveControlConfig() as FpsViewConfig
        assertEquals(com.example.engine.KeyLabelMapper.CODE_MOUSE_MOVE, decodedMove.inputBindingCode)
        assertEquals("Mouse-Move", decodedMove.inputBindingLabel)
    }

    @Test
    fun viewAimEngineReversesDirectionCrisplyAndCustomCursorShowsByDefault() {
        assertFalse(
            "AppPreferences must default preventDuplicateCursors to false so KeyForge's native cursor renders immediately",
            com.example.data.model.AppPreferences().preventDuplicateCursors
        )
        val defaultEngine = CustomCursorEngine()
        defaultEngine.configure(
            screenWidth = 2400,
            screenHeight = 1080,
            customCursorEnabled = true,
            preventDuplicateCursors = com.example.data.model.AppPreferences().preventDuplicateCursors,
            cursorSpeed = 1.0f,
            customStartXRatio = 0.5f,
            customStartYRatio = 0.5f
        )
        val snap = defaultEngine.updateSystemCursorState(SystemCursorState.HIDE_BLOCKED, "Blocked by ROM")
        assertTrue("Native custom cursor must stay visible by default even if OS hide is blocked", snap.shouldShowCustomCursor)
        assertFalse(snap.duplicateSuppressed)

        val engine = ViewAimEngine()
        engine.configureFromConfig(
            2400,
            1080,
            FpsViewConfig(
                sensitivityX = 100,
                sensitivityY = 100,
                smoothAimCurve = true,
                counterAcceleration = 0f
            )
        )
        // Strong move right
        engine.accumulateDelta(40f, 0f)
        val right = engine.consumeStep(false, nowMs = 100L)!!
        assertTrue(right.endX > right.anchorX)

        // Immediate sharp reversal left must move left immediately (no positive drag)
        engine.accumulateDelta(-4f, 0f)
        val left = engine.consumeStep(false, nowMs = 108L)!!
        assertTrue("Reversing aim direction must immediately move negative X", left.endX < left.anchorX)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun customCursorOverlayViewMeasuresPositionsAndDrawsSafely() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val view = com.example.ui.custom.CustomCursorOverlayView(context)
        view.layoutParams = android.widget.FrameLayout.LayoutParams(1, 1)
        view.configure(
            style = com.example.data.model.CustomCursorStyle.ARROW,
            sizeDp = 32f,
            colorHex = "#0038BDF8" // zero-alpha hex must be coerced opaque
        )
        val dim = view.desiredDimensionPx()
        assertTrue("Cursor dimension must be >= 24px (got $dim)", dim >= 24)
        assertEquals(dim, view.layoutParams.width)
        assertEquals(dim, view.layoutParams.height)

        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(dim, android.view.View.MeasureSpec.AT_MOST),
            android.view.View.MeasureSpec.makeMeasureSpec(dim, android.view.View.MeasureSpec.AT_MOST)
        )
        assertEquals(dim, view.measuredWidth)
        assertEquals(dim, view.measuredHeight)
        view.layout(0, 0, dim, dim)

        view.moveTo(640f, 360f, visible = true)
        assertEquals(android.view.View.VISIBLE, view.visibility)
        assertEquals(1f, view.alpha, 0.001f)
        assertEquals(640f - view.hotspotX(), view.translationX, 0.01f)
        assertEquals(360f - view.hotspotY(), view.translationY, 0.01f)

        // NaN inputs must clamp safely instead of pushing cursor off-screen
        view.moveTo(Float.NaN, Float.POSITIVE_INFINITY, visible = true)
        assertTrue(view.translationX.isFinite())
        assertTrue(view.translationY.isFinite())

        // Draw every cursor style into a bitmap and confirm pixels were actually rendered
        val bmp = android.graphics.Bitmap.createBitmap(dim, dim, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        com.example.data.model.CustomCursorStyle.entries.forEach { style ->
            bmp.eraseColor(android.graphics.Color.TRANSPARENT)
            view.configure(style, 32f, "#38BDF8")
            view.draw(canvas)
            var nonTransparent = 0
            for (y in 0 until dim) {
                for (x in 0 until dim) {
                    if (android.graphics.Color.alpha(bmp.getPixel(x, y)) > 0) {
                        nonTransparent++
                    }
                }
            }
            assertTrue("Cursor style $style must draw visible pixels (got $nonTransparent)", nonTransparent > 10)
        }
        bmp.recycle()

        view.moveTo(640f, 360f, visible = false)
        assertEquals(android.view.View.GONE, view.visibility)
    }

    @Test
    fun fireViewConfigRoundTripsJsonAndPreservesDeltaAcrossHandoff() {
        val node = KeyNode(
            id = 42L,
            componentType = ComponentType.FIRE_VIEW,
            label = "Fire + View",
            hotkeyCode = -1,
            hotkeyLabel = "Mouse-L",
            xRatio = 0.16f,
            yRatio = 0.44f
        )
        val initial = node.resolveControlConfig() as com.example.data.model.FireViewConfig
        assertEquals(ControlSettingsKind.FIRE_VIEW, initial.kind)
        assertTrue(initial.useViewSensitivity)
        assertTrue(initial.keepFiringAtEdge)

        val custom = initial.copy(
            viewInputCode = KeyLabelMapper.CODE_MOUSE_RIGHT,
            viewInputLabel = "Mouse-R",
            useViewSensitivity = false,
            sensitivityX = 180,
            sensitivityY = 95,
            invertX = true,
            invertY = false,
            cameraSpeed = 1.25f,
            mouseAcceleration = 0.8f,
            counterAcceleration = 4.5f,
            smoothAimCurve = false,
            preventViewFreeze = false,
            onlyReleaseAtEdge = true,
            switchMouseHotkey = "F1",
            resetViewHotkey = "R",
            hidePointerInViewMode = false,
            mouseDisplayPosition = MouseDisplayPosition.LAST_HIDDEN,
            keepFiringAtEdge = true,
            customDragBounds = true,
            boundsLeft = 0.05f,
            boundsTop = 0.10f,
            boundsRight = 0.90f,
            boundsBottom = 0.88f,
            pressDelayMs = 10,
            releaseDelayMs = 15
        )
        val roundTripped = node.withControlConfig(custom).resolveControlConfig() as com.example.data.model.FireViewConfig
        assertEquals(custom, roundTripped)

        // Verify ViewAimEngine preserves pending delta across beginFireViewHandoff -> endFireViewHandoff
        val engine = ViewAimEngine()
        engine.configureFromConfig(2400, 1080, FpsViewConfig(sensitivityX = 100, sensitivityY = 100, smoothAimCurve = false))
        engine.accumulateDelta(12f, 4f)
        val (fx, fy) = engine.beginFireViewHandoff(
            fireXRatio = 0.16f,
            fireYRatio = 0.44f,
            useViewSensitivity = true,
            sensitivityX = 200,
            sensitivityY = 200,
            invertX = false,
            invertY = false,
            cameraSpeed = 1.0f,
            smoothAimCurve = false,
            keepFiringAtEdge = true,
            customDragBounds = false,
            boundsLeft = 0.08f,
            boundsTop = 0.08f,
            boundsRight = 0.96f,
            boundsBottom = 0.94f
        )
        assertEquals(0.16f * 2400f, fx, 0.5f)
        assertEquals(0.44f * 1080f, fy, 0.5f)
        assertTrue(engine.isFireViewHandoffActive())
        assertTrue("Pending delta must survive handoff into Fire + View", engine.hasPendingDelta())

        val stepFire = engine.consumeStep(false)!!
        assertEquals(fx, stepFire.anchorX, 0.5f)
        assertEquals(fy, stepFire.anchorY, 0.5f)
        assertTrue("Positive X delta must drag fire finger right", stepFire.endX > fx)

        // Edge push while keepFiringAtEdge=true must clamp without lifting (needsReanchor == false)
        engine.accumulateDelta(5000f, 0f)
        val edgeStep = engine.consumeStep(false)!!
        assertTrue(edgeStep.clampedAtEdge)
        assertFalse("keepFiringAtEdge must prevent lifting finger at edge", edgeStep.needsReanchor)

        // Queue delta right before release and confirm it survives endFireViewHandoff
        engine.accumulateDelta(10f, 0f)
        engine.endFireViewHandoff()
        assertFalse(engine.isFireViewHandoffActive())
        assertTrue("Pending delta must survive release back to VIEW", engine.hasPendingDelta())
        val stepView = engine.consumeStep(false)!!
        assertTrue("After release, anchor must restore to right-side VIEW zone", stepView.anchorX >= 0.52f * 2400f)
    }

    @Test
    fun cooldown06ConfigRoundTripsJsonAndPreservesBehaviorLabel() {
        val node = KeyNode(
            id = 55L,
            componentType = ComponentType.TOUCH,
            label = "Sprint",
            hotkeyCode = KeyLabelMapper.CODE_SCROLL_UP,
            hotkeyLabel = "Scroll-Up",
            touchType = TouchBehaviorType.COOLDOWN_06,
            xRatio = 0.80f,
            yRatio = 0.35f
        )
        assertEquals("0.6 mode", TouchBehaviorType.COOLDOWN_06.label)
        val cfg = node.resolveControlConfig() as TapConfig
        assertEquals(TouchBehaviorType.COOLDOWN_06, cfg.tapBehavior)

        val encoded = ControlConfigCodec.encode(cfg)
        val updated = node.withControlConfig(cfg.copy(tapBehavior = TouchBehaviorType.COOLDOWN_06))
        assertEquals(TouchBehaviorType.COOLDOWN_06, updated.touchType)
        val decoded = ControlConfigCodec.decode(encoded, updated) as TapConfig
        assertEquals(TouchBehaviorType.COOLDOWN_06, decoded.tapBehavior)
        assertEquals(KeyLabelMapper.CODE_SCROLL_UP, decoded.hotkeyCode)
    }

    @Test
    fun customCursorRemainsVisibleInEditOverlayEvenFromViewLockedOrDuplicateGuard() {
        val engine = CustomCursorEngine()
        engine.configure(
            screenWidth = 2400,
            screenHeight = 1080,
            customCursorEnabled = true,
            preventDuplicateCursors = true,
            cursorSpeed = 1.0f,
            customStartXRatio = 0.5f,
            customStartYRatio = 0.5f
        )
        engine.updateSystemCursorState(SystemCursorState.HIDE_BLOCKED, "Blocked by ROM")
        engine.onModeChanged(MouseControlMode.VIEW_LOCKED, MouseDisplayPosition.CENTER)
        assertFalse(engine.snapshot().shouldShowCustomCursor)

        val inEdit = engine.setEditOverlayActive(true)
        assertTrue("Custom cursor must force-show during Edit Mapping overlay", inEdit.shouldShowCustomCursor)
        assertFalse("Duplicate guard must not hide custom cursor inside Edit Mapping", inEdit.duplicateSuppressed)
        assertTrue("OS cursor hide should stay requested in Edit Mapping", engine.shouldHideSystemCursor(false))

        val moved = engine.applyDelta(50f, -20f)
        assertTrue("Mouse delta must move cursor during Edit Mapping", moved.xPx > 1200f && moved.yPx < 540f)

        val exited = engine.setEditOverlayActive(false)
        assertFalse("After leaving Edit Mapping with HIDE_BLOCKED + duplicate guard, normal suppression resumes", exited.shouldShowCustomCursor)
    }

    @Test
    fun swipeConfigSpeedSensitivityAndWithSyncedAnchorRoundTrip() {
        val node = KeyNode(
            id = 60L,
            componentType = ComponentType.SWIPE,
            label = "Swipe",
            hotkeyCode = KeyEvent.KEYCODE_G,
            hotkeyLabel = "G",
            xRatio = 0.40f,
            yRatio = 0.50f,
            endXRatio = 0.60f,
            endYRatio = 0.50f,
            swipeDurationMs = 180
        )
        val initial = node.resolveControlConfig() as com.example.data.model.SwipeConfig
        assertEquals(1.0f, initial.speedMultiplier, 0.001f)
        assertEquals(1.0f, initial.sensitivity, 0.001f)

        val customized = initial.copy(
            hotkeyCode = KeyLabelMapper.CODE_SCROLL_DOWN,
            hotkeyLabel = "Scroll-D",
            startXRatio = 0.35f,
            startYRatio = 0.45f,
            endXRatio = 0.72f,
            endYRatio = 0.62f,
            durationMs = 200,
            speedMultiplier = 2.0f,
            sensitivity = 1.5f
        )
        val saved = node.withControlConfig(customized)
        assertEquals(KeyLabelMapper.CODE_SCROLL_DOWN, saved.hotkeyCode)
        assertEquals(2.0f, saved.swipeSpeed, 0.001f)
        assertEquals(1.5f, saved.swipeSensitivity, 0.001f)

        // Dragging Start independently must sync Start inside SwipeConfig without shifting End
        val movedStart = saved.withSyncedAnchor(0.25f, 0.40f, shiftSwipeEnd = false)
        val decoded = movedStart.resolveControlConfig() as com.example.data.model.SwipeConfig
        assertEquals(0.25f, decoded.startXRatio, 0.001f)
        assertEquals(0.40f, decoded.startYRatio, 0.001f)
        assertEquals(0.72f, decoded.endXRatio, 0.001f)
        assertEquals(0.62f, decoded.endYRatio, 0.001f)
        assertEquals(2.0f, decoded.speedMultiplier, 0.001f)
        assertEquals(1.5f, decoded.sensitivity, 0.001f)
    }

    @Test
    fun macroStepCodecEncodesMultipleClicksSwipesDelaysAndPreservesLegacyDelaySteps() {
        val steps = listOf(
            com.example.data.model.MacroStep(
                type = "TAP",
                xRatio = 0.30f,
                yRatio = 0.60f,
                durationMs = 35,
                delayAfterMs = 120
            ),
            com.example.data.model.MacroStep(
                type = "SWIPE",
                xRatio = 0.40f,
                yRatio = 0.50f,
                endXRatio = 0.70f,
                endYRatio = 0.50f,
                durationMs = 150,
                delayAfterMs = 250
            ),
            com.example.data.model.MacroStep(
                type = "DELAY",
                durationMs = 90
            ),
            com.example.data.model.MacroStep(
                type = "TAP",
                xRatio = 0.80f,
                yRatio = 0.70f,
                durationMs = 45,
                delayAfterMs = 0
            )
        )
        val json = com.example.data.model.MacroStepCodec.encode(steps)
        val parsed = com.example.data.model.MacroStepCodec.parse(json)
        assertEquals(4, parsed.size)
        assertEquals("TAP", parsed[0].type)
        assertEquals(120, parsed[0].delayAfterMs)
        assertEquals("SWIPE", parsed[1].type)
        assertEquals(0.70f, parsed[1].endXRatio, 0.001f)
        assertEquals(250, parsed[1].delayAfterMs)
        assertEquals("DELAY", parsed[2].type)
        assertEquals(90, parsed[2].durationMs)
        assertEquals(35 + 120 + 150 + 250 + 90 + 45, com.example.data.model.MacroStepCodec.totalDurationMs(parsed))

        // Legacy step without delayAfterMs must still parse with delayAfterMs = 0
        val legacyJson = """[{"type":"TAP","xRatio":0.5,"yRatio":0.5,"durationMs":40},{"type":"DELAY","durationMs":110}]"""
        val legacyParsed = com.example.data.model.MacroStepCodec.parse(legacyJson)
        assertEquals(2, legacyParsed.size)
        assertEquals(0, legacyParsed[0].delayAfterMs)
        assertEquals(110, legacyParsed[1].durationMs)

        // Starter macro provides actionable multi-click steps rather than empty list
        val starter = com.example.data.model.MacroStepCodec.parse(
            com.example.data.model.MacroStepCodec.defaultStarterMacro(0.5f, 0.5f)
        )
        assertEquals(2, starter.size)
    }
}

