package com.example.data.model

import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

/**
 * Classifies each mapping into its dedicated settings interface so the UI never
 * renders irrelevant fields (e.g., Tap/Hold inside WASD or FPS View).
 */
enum class ControlSettingsKind(val title: String) {
    MOVEMENT_WASD("Movement Settings (WASD)"),
    FPS_VIEW("FPS View Settings"),
    FIRE_VIEW("Fire + View Settings"),
    NORMAL_TAP("Tap Settings"),
    HOLD("Hold Settings"),
    REPEATED_TAP("Repeated Tap Settings"),
    MOUSE_PICK("Mouse Pick Settings"),
    AIM_SCOPE("Aim / Scope Settings"),
    SWIPE("Swipe Settings"),
    MACRO("Macro Settings")
}

enum class HoldBehavior(val label: String) {
    HOLD_WHILE_PRESSED("Hold While Key Held"),
    TOGGLE_LATCH("Toggle Down / Up")
}

enum class ReleaseBehavior(val label: String) {
    RELEASE_ON_UP("Release on Key Up"),
    SECOND_PRESS_RELEASE("Release on Next Press")
}

enum class RepeatActivationMode(val label: String) {
    WHILE_HELD("While Key Held"),
    FIXED_DURATION("Fixed Duration")
}

enum class RepeatCancelBehavior(val label: String) {
    IMMEDIATE_STOP("Immediate Stop & Lift"),
    FINISH_CURRENT_TAP("Finish Current Tap")
}

enum class MousePickActivation(val label: String) {
    TOGGLE_MODE("Toggle Cursor Mode"),
    HOLD_CURSOR("Hold to Show Cursor")
}

enum class AimScopeMode(val label: String) {
    HOLD("Hold to Aim"),
    TOGGLE("Toggle Aim")
}

sealed interface ControlConfig {
    val kind: ControlSettingsKind
}

data class MovementConfig(
    val keyUpCode: Int = KeyEvent.KEYCODE_W,
    val keyUpLabel: String = "W",
    val keyLeftCode: Int = KeyEvent.KEYCODE_A,
    val keyLeftLabel: String = "A",
    val keyDownCode: Int = KeyEvent.KEYCODE_S,
    val keyDownLabel: String = "S",
    val keyRightCode: Int = KeyEvent.KEYCODE_D,
    val keyRightLabel: String = "D",
    val centerXRatio: Float = 0.16f,
    val centerYRatio: Float = 0.72f,
    val radiusDp: Float = 52f,
    val movementSensitivity: Float = 1.0f,
    val diagonalScale: Float = 1.0f,
    val deadZone: Float = 0.05f,
    val responseCurve: Float = 1.0f,
    val normalizeDiagonals: Boolean = true,
    val invertHorizontal: Boolean = false,
    val invertVertical: Boolean = false,
    val showVisualization: Boolean = true
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.MOVEMENT_WASD
}

data class FpsViewConfig(
    val sensitivityX: Int = 104,
    val sensitivityY: Int = 118,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val mouseAcceleration: Float = 0.0f,
    val counterAcceleration: Float = 6.0f,
    val smoothAimCurve: Boolean = true,
    val cameraSpeed: Float = 1.0f,
    val preventViewFreeze: Boolean = true,
    val onlyReleaseAtEdge: Boolean = false,
    val customViewFrame: Boolean = false,
    val viewFrameLeft: Float = 0.53f,
    val viewFrameTop: Float = 0.14f,
    val viewFrameRight: Float = 0.95f,
    val viewFrameBottom: Float = 0.86f,
    val anchorXRatio: Float = 0.72f,
    val anchorYRatio: Float = 0.46f,
    val inputBindingCode: Int = -8, // KeyLabelMapper.CODE_MOUSE_MOVE
    val inputBindingLabel: String = "Mouse-Move",
    val switchMouseHotkey: String = "Mouse-M",
    val resetViewHotkey: String = "Return",
    val switchSensitivityHotkey: String = "",
    val switchSensitivityMode: SensitivitySwitchMode = SensitivitySwitchMode.LONG_PRESS,
    val switchedSensitivityX: Int = 260,
    val switchedSensitivityY: Int = 260,
    val hidePointerInViewMode: Boolean = true,
    val mouseDisplayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.FPS_VIEW
}

data class FireViewConfig(
    val viewInputCode: Int = -8, // KeyLabelMapper.CODE_MOUSE_MOVE
    val viewInputLabel: String = "Mouse-Move",
    val hotkeyCode: Int = -1, // KeyLabelMapper.CODE_MOUSE_LEFT
    val hotkeyLabel: String = "Mouse-L",
    val xRatio: Float = 0.85f,
    val yRatio: Float = 0.70f,
    val useViewSensitivity: Boolean = true,
    val sensitivityX: Int = 104,
    val sensitivityY: Int = 118,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val cameraSpeed: Float = 1.0f,
    val mouseAcceleration: Float = 0.0f,
    val counterAcceleration: Float = 6.0f,
    val smoothAimCurve: Boolean = true,
    val preventViewFreeze: Boolean = true,
    val onlyReleaseAtEdge: Boolean = false,
    val switchMouseHotkey: String = "Mouse-M",
    val resetViewHotkey: String = "Return",
    val switchSensitivityHotkey: String = "",
    val switchSensitivityMode: SensitivitySwitchMode = SensitivitySwitchMode.LONG_PRESS,
    val switchedSensitivityX: Int = 260,
    val switchedSensitivityY: Int = 260,
    val hidePointerInViewMode: Boolean = true,
    val mouseDisplayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER,
    val keepFiringAtEdge: Boolean = true,
    val customDragBounds: Boolean = false,
    val boundsLeft: Float = 0.08f,
    val boundsTop: Float = 0.08f,
    val boundsRight: Float = 0.96f,
    val boundsBottom: Float = 0.94f,
    val pressDelayMs: Int = 0,
    val releaseDelayMs: Int = 0
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.FIRE_VIEW
}

data class TapConfig(
    val hotkeyCode: Int = 0,
    val hotkeyLabel: String = "Unset",
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val tapBehavior: TouchBehaviorType = TouchBehaviorType.TAP,
    val pressDelayMs: Int = 0,
    val releaseDelayMs: Int = 28
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.NORMAL_TAP
}

data class HoldConfig(
    val hotkeyCode: Int = 0,
    val hotkeyLabel: String = "Unset",
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val holdBehavior: HoldBehavior = HoldBehavior.HOLD_WHILE_PRESSED,
    val releaseBehavior: ReleaseBehavior = ReleaseBehavior.RELEASE_ON_UP,
    val pressDelayMs: Int = 0,
    val releaseDelayMs: Int = 0
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.HOLD
}

data class RepeatedTapConfig(
    val hotkeyCode: Int = 0,
    val hotkeyLabel: String = "Unset",
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val repeatIntervalMs: Int = 80,
    val tapDurationMs: Int = 35,
    val activationMode: RepeatActivationMode = RepeatActivationMode.WHILE_HELD,
    val maxDurationMs: Int = 0,
    val cancelBehavior: RepeatCancelBehavior = RepeatCancelBehavior.IMMEDIATE_STOP
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.REPEATED_TAP
}

data class MousePickConfig(
    val mouseButtonCode: Int = -3,
    val mouseButtonLabel: String = "Mouse-M",
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val activationBehavior: MousePickActivation = MousePickActivation.TOGGLE_MODE,
    val cursorDisplayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER,
    val restoreCustomCursor: Boolean = true,
    val clickThroughWhenVisible: Boolean = true
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.MOUSE_PICK
}

data class AimScopeConfig(
    val hotkeyCode: Int = -2,
    val hotkeyLabel: String = "Mouse-R",
    val xRatio: Float = 0.84f,
    val yRatio: Float = 0.58f,
    val mode: AimScopeMode = AimScopeMode.HOLD,
    val switchFpsSensitivity: Boolean = true,
    val scopedSensitivityX: Int = 80,
    val scopedSensitivityY: Int = 88,
    val resetViewFingerOnExit: Boolean = false,
    val pressDelayMs: Int = 0,
    val releaseDelayMs: Int = 0
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.AIM_SCOPE
}

data class SwipeConfig(
    val hotkeyCode: Int = 0,
    val hotkeyLabel: String = "Unset",
    val startXRatio: Float = 0.45f,
    val startYRatio: Float = 0.50f,
    val endXRatio: Float = 0.65f,
    val endYRatio: Float = 0.50f,
    val durationMs: Int = 180,
    val speedMultiplier: Float = 1.0f,
    val sensitivity: Float = 1.0f
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.SWIPE
}

data class MacroConfig(
    val hotkeyCode: Int = 0,
    val hotkeyLabel: String = "Unset",
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val stepsJson: String = "[]"
) : ControlConfig {
    override val kind: ControlSettingsKind get() = ControlSettingsKind.MACRO
}

object ControlConfigCodec {

    fun encode(config: ControlConfig): String {
        val o = JSONObject()
        o.put("kind", config.kind.name)
        when (config) {
            is MovementConfig -> {
                o.put("keyUpCode", config.keyUpCode)
                o.put("keyUpLabel", config.keyUpLabel)
                o.put("keyLeftCode", config.keyLeftCode)
                o.put("keyLeftLabel", config.keyLeftLabel)
                o.put("keyDownCode", config.keyDownCode)
                o.put("keyDownLabel", config.keyDownLabel)
                o.put("keyRightCode", config.keyRightCode)
                o.put("keyRightLabel", config.keyRightLabel)
                o.put("centerXRatio", config.centerXRatio.toDouble())
                o.put("centerYRatio", config.centerYRatio.toDouble())
                o.put("radiusDp", config.radiusDp.toDouble())
                o.put("movementSensitivity", config.movementSensitivity.toDouble())
                o.put("diagonalScale", config.diagonalScale.toDouble())
                o.put("deadZone", config.deadZone.toDouble())
                o.put("responseCurve", config.responseCurve.toDouble())
                o.put("normalizeDiagonals", config.normalizeDiagonals)
                o.put("invertHorizontal", config.invertHorizontal)
                o.put("invertVertical", config.invertVertical)
                o.put("showVisualization", config.showVisualization)
            }
            is FpsViewConfig -> {
                o.put("sensitivityX", config.sensitivityX)
                o.put("sensitivityY", config.sensitivityY)
                o.put("invertX", config.invertX)
                o.put("invertY", config.invertY)
                o.put("mouseAcceleration", config.mouseAcceleration.toDouble())
                o.put("counterAcceleration", config.counterAcceleration.toDouble())
                o.put("smoothAimCurve", config.smoothAimCurve)
                o.put("cameraSpeed", config.cameraSpeed.toDouble())
                o.put("preventViewFreeze", config.preventViewFreeze)
                o.put("onlyReleaseAtEdge", config.onlyReleaseAtEdge)
                o.put("customViewFrame", config.customViewFrame)
                o.put("viewFrameLeft", config.viewFrameLeft.toDouble())
                o.put("viewFrameTop", config.viewFrameTop.toDouble())
                o.put("viewFrameRight", config.viewFrameRight.toDouble())
                o.put("viewFrameBottom", config.viewFrameBottom.toDouble())
                o.put("anchorXRatio", config.anchorXRatio.toDouble())
                o.put("anchorYRatio", config.anchorYRatio.toDouble())
                o.put("inputBindingCode", config.inputBindingCode)
                o.put("inputBindingLabel", config.inputBindingLabel)
                o.put("switchMouseHotkey", config.switchMouseHotkey)
                o.put("resetViewHotkey", config.resetViewHotkey)
                o.put("switchSensitivityHotkey", config.switchSensitivityHotkey)
                o.put("switchSensitivityMode", config.switchSensitivityMode.name)
                o.put("switchedSensitivityX", config.switchedSensitivityX)
                o.put("switchedSensitivityY", config.switchedSensitivityY)
                o.put("hidePointerInViewMode", config.hidePointerInViewMode)
                o.put("mouseDisplayPosition", config.mouseDisplayPosition.name)
            }
            is FireViewConfig -> {
                o.put("viewInputCode", config.viewInputCode)
                o.put("viewInputLabel", config.viewInputLabel)
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("useViewSensitivity", config.useViewSensitivity)
                o.put("sensitivityX", config.sensitivityX)
                o.put("sensitivityY", config.sensitivityY)
                o.put("invertX", config.invertX)
                o.put("invertY", config.invertY)
                o.put("cameraSpeed", config.cameraSpeed.toDouble())
                o.put("mouseAcceleration", config.mouseAcceleration.toDouble())
                o.put("counterAcceleration", config.counterAcceleration.toDouble())
                o.put("smoothAimCurve", config.smoothAimCurve)
                o.put("preventViewFreeze", config.preventViewFreeze)
                o.put("onlyReleaseAtEdge", config.onlyReleaseAtEdge)
                o.put("switchMouseHotkey", config.switchMouseHotkey)
                o.put("resetViewHotkey", config.resetViewHotkey)
                o.put("switchSensitivityHotkey", config.switchSensitivityHotkey)
                o.put("switchSensitivityMode", config.switchSensitivityMode.name)
                o.put("switchedSensitivityX", config.switchedSensitivityX)
                o.put("switchedSensitivityY", config.switchedSensitivityY)
                o.put("hidePointerInViewMode", config.hidePointerInViewMode)
                o.put("mouseDisplayPosition", config.mouseDisplayPosition.name)
                o.put("keepFiringAtEdge", config.keepFiringAtEdge)
                o.put("customDragBounds", config.customDragBounds)
                o.put("boundsLeft", config.boundsLeft.toDouble())
                o.put("boundsTop", config.boundsTop.toDouble())
                o.put("boundsRight", config.boundsRight.toDouble())
                o.put("boundsBottom", config.boundsBottom.toDouble())
                o.put("pressDelayMs", config.pressDelayMs)
                o.put("releaseDelayMs", config.releaseDelayMs)
            }
            is TapConfig -> {
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("tapBehavior", config.tapBehavior.name)
                o.put("pressDelayMs", config.pressDelayMs)
                o.put("releaseDelayMs", config.releaseDelayMs)
            }
            is HoldConfig -> {
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("holdBehavior", config.holdBehavior.name)
                o.put("releaseBehavior", config.releaseBehavior.name)
                o.put("pressDelayMs", config.pressDelayMs)
                o.put("releaseDelayMs", config.releaseDelayMs)
            }
            is RepeatedTapConfig -> {
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("repeatIntervalMs", config.repeatIntervalMs)
                o.put("tapDurationMs", config.tapDurationMs)
                o.put("activationMode", config.activationMode.name)
                o.put("maxDurationMs", config.maxDurationMs)
                o.put("cancelBehavior", config.cancelBehavior.name)
            }
            is MousePickConfig -> {
                o.put("mouseButtonCode", config.mouseButtonCode)
                o.put("mouseButtonLabel", config.mouseButtonLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("activationBehavior", config.activationBehavior.name)
                o.put("cursorDisplayPosition", config.cursorDisplayPosition.name)
                o.put("restoreCustomCursor", config.restoreCustomCursor)
                o.put("clickThroughWhenVisible", config.clickThroughWhenVisible)
            }
            is AimScopeConfig -> {
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("mode", config.mode.name)
                o.put("switchFpsSensitivity", config.switchFpsSensitivity)
                o.put("scopedSensitivityX", config.scopedSensitivityX)
                o.put("scopedSensitivityY", config.scopedSensitivityY)
                o.put("resetViewFingerOnExit", config.resetViewFingerOnExit)
                o.put("pressDelayMs", config.pressDelayMs)
                o.put("releaseDelayMs", config.releaseDelayMs)
            }
            is SwipeConfig -> {
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("startXRatio", config.startXRatio.toDouble())
                o.put("startYRatio", config.startYRatio.toDouble())
                o.put("endXRatio", config.endXRatio.toDouble())
                o.put("endYRatio", config.endYRatio.toDouble())
                o.put("durationMs", config.durationMs)
                o.put("speedMultiplier", config.speedMultiplier.toDouble())
                o.put("sensitivity", config.sensitivity.toDouble())
            }
            is MacroConfig -> {
                o.put("hotkeyCode", config.hotkeyCode)
                o.put("hotkeyLabel", config.hotkeyLabel)
                o.put("xRatio", config.xRatio.toDouble())
                o.put("yRatio", config.yRatio.toDouble())
                o.put("stepsJson", config.stepsJson)
            }
        }
        return o.toString()
    }

    fun decode(json: String, fallbackNode: KeyNode): ControlConfig {
        if (json.isBlank()) return synthesizeFromNode(fallbackNode)
        return runCatching {
            val o = JSONObject(json)
            val kind = runCatching {
                ControlSettingsKind.valueOf(o.optString("kind"))
            }.getOrElse { return synthesizeFromNode(fallbackNode) }

            when (kind) {
                ControlSettingsKind.MOVEMENT_WASD -> MovementConfig(
                    keyUpCode = o.optInt("keyUpCode", KeyEvent.KEYCODE_W),
                    keyUpLabel = o.optString("keyUpLabel", "W"),
                    keyLeftCode = o.optInt("keyLeftCode", KeyEvent.KEYCODE_A),
                    keyLeftLabel = o.optString("keyLeftLabel", "A"),
                    keyDownCode = o.optInt("keyDownCode", KeyEvent.KEYCODE_S),
                    keyDownLabel = o.optString("keyDownLabel", "S"),
                    keyRightCode = o.optInt("keyRightCode", KeyEvent.KEYCODE_D),
                    keyRightLabel = o.optString("keyRightLabel", "D"),
                    centerXRatio = o.optDouble("centerXRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.06f, 0.45f),
                    centerYRatio = o.optDouble("centerYRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.20f, 0.90f),
                    radiusDp = o.optDouble("radiusDp", fallbackNode.radiusDp.toDouble()).toFloat().coerceIn(24f, 76f),
                    movementSensitivity = o.optDouble("movementSensitivity", 1.0).toFloat().coerceIn(0.25f, 2.0f),
                    diagonalScale = o.optDouble("diagonalScale", 1.0).toFloat().coerceIn(0.5f, 1.4f),
                    deadZone = o.optDouble("deadZone", 0.05).toFloat().coerceIn(0.0f, 0.45f),
                    responseCurve = o.optDouble("responseCurve", 1.0).toFloat().coerceIn(0.5f, 2.5f),
                    normalizeDiagonals = o.optBoolean("normalizeDiagonals", true),
                    invertHorizontal = o.optBoolean("invertHorizontal", false),
                    invertVertical = o.optBoolean("invertVertical", false),
                    showVisualization = o.optBoolean("showVisualization", true)
                )
                ControlSettingsKind.FPS_VIEW -> FpsViewConfig(
                    sensitivityX = o.optInt("sensitivityX", fallbackNode.sensitivityX).coerceIn(1, 1000),
                    sensitivityY = o.optInt("sensitivityY", fallbackNode.sensitivityY).coerceIn(1, 1000),
                    invertX = o.optBoolean("invertX", false),
                    invertY = o.optBoolean("invertY", false),
                    mouseAcceleration = o.optDouble("mouseAcceleration", fallbackNode.mouseAcceleration.toDouble()).toFloat().coerceIn(0f, 3.0f),
                    counterAcceleration = o.optDouble("counterAcceleration", fallbackNode.counterAcceleration.toDouble()).toFloat().coerceIn(0f, 15f),
                    smoothAimCurve = o.optBoolean("smoothAimCurve", fallbackNode.smoothAimCurve),
                    cameraSpeed = o.optDouble("cameraSpeed", 1.0).toFloat().coerceIn(0.3f, 2.5f),
                    preventViewFreeze = o.optBoolean("preventViewFreeze", fallbackNode.preventViewFreeze),
                    onlyReleaseAtEdge = o.optBoolean("onlyReleaseAtEdge", fallbackNode.onlyReleaseAtEdge),
                    customViewFrame = o.optBoolean("customViewFrame", fallbackNode.customViewFrame),
                    viewFrameLeft = o.optDouble("viewFrameLeft", fallbackNode.viewFrameLeft.toDouble()).toFloat().coerceIn(0.05f, 0.85f),
                    viewFrameTop = o.optDouble("viewFrameTop", fallbackNode.viewFrameTop.toDouble()).toFloat().coerceIn(0.05f, 0.80f),
                    viewFrameRight = o.optDouble("viewFrameRight", fallbackNode.viewFrameRight.toDouble()).toFloat().coerceIn(0.15f, 0.98f),
                    viewFrameBottom = o.optDouble("viewFrameBottom", fallbackNode.viewFrameBottom.toDouble()).toFloat().coerceIn(0.15f, 0.98f),
                    anchorXRatio = o.optDouble("anchorXRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    anchorYRatio = o.optDouble("anchorYRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.08f, 0.92f),
                    inputBindingCode = o.optInt("inputBindingCode", -8),
                    inputBindingLabel = o.optString("inputBindingLabel", "Mouse-Move").ifBlank { "Mouse-Move" },
                    switchMouseHotkey = o.optString("switchMouseHotkey", fallbackNode.switchMouseHotkey),
                    resetViewHotkey = o.optString("resetViewHotkey", fallbackNode.resetViewHotkey),
                    switchSensitivityHotkey = o.optString("switchSensitivityHotkey", fallbackNode.switchSensitivityHotkey),
                    switchSensitivityMode = runCatching {
                        SensitivitySwitchMode.valueOf(o.optString("switchSensitivityMode", fallbackNode.switchSensitivityMode.name))
                    }.getOrDefault(fallbackNode.switchSensitivityMode),
                    switchedSensitivityX = o.optInt("switchedSensitivityX", fallbackNode.switchedSensitivityX).coerceIn(1, 1000),
                    switchedSensitivityY = o.optInt("switchedSensitivityY", fallbackNode.switchedSensitivityY).coerceIn(1, 1000),
                    hidePointerInViewMode = o.optBoolean("hidePointerInViewMode", true),
                    mouseDisplayPosition = runCatching {
                        MouseDisplayPosition.valueOf(o.optString("mouseDisplayPosition", fallbackNode.mouseDisplayPosition.name))
                    }.getOrDefault(fallbackNode.mouseDisplayPosition)
                )
                ControlSettingsKind.FIRE_VIEW -> FireViewConfig(
                    viewInputCode = o.optInt("viewInputCode", -8),
                    viewInputLabel = o.optString("viewInputLabel", "Mouse-Move"),
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel.ifBlank { "Mouse-L" }),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    useViewSensitivity = o.optBoolean("useViewSensitivity", true),
                    sensitivityX = o.optInt("sensitivityX", fallbackNode.sensitivityX).coerceIn(1, 1000),
                    sensitivityY = o.optInt("sensitivityY", fallbackNode.sensitivityY).coerceIn(1, 1000),
                    invertX = o.optBoolean("invertX", false),
                    invertY = o.optBoolean("invertY", false),
                    cameraSpeed = o.optDouble("cameraSpeed", 1.0).toFloat().coerceIn(0.3f, 2.5f),
                    mouseAcceleration = o.optDouble("mouseAcceleration", fallbackNode.mouseAcceleration.toDouble()).toFloat().coerceIn(0f, 3.0f),
                    counterAcceleration = o.optDouble("counterAcceleration", fallbackNode.counterAcceleration.toDouble()).toFloat().coerceIn(0f, 15f),
                    smoothAimCurve = o.optBoolean("smoothAimCurve", fallbackNode.smoothAimCurve),
                    preventViewFreeze = o.optBoolean("preventViewFreeze", fallbackNode.preventViewFreeze),
                    onlyReleaseAtEdge = o.optBoolean("onlyReleaseAtEdge", fallbackNode.onlyReleaseAtEdge),
                    switchMouseHotkey = o.optString("switchMouseHotkey", fallbackNode.switchMouseHotkey),
                    resetViewHotkey = o.optString("resetViewHotkey", fallbackNode.resetViewHotkey),
                    switchSensitivityHotkey = o.optString("switchSensitivityHotkey", fallbackNode.switchSensitivityHotkey),
                    switchSensitivityMode = runCatching {
                        SensitivitySwitchMode.valueOf(o.optString("switchSensitivityMode", fallbackNode.switchSensitivityMode.name))
                    }.getOrDefault(fallbackNode.switchSensitivityMode),
                    switchedSensitivityX = o.optInt("switchedSensitivityX", fallbackNode.switchedSensitivityX).coerceIn(1, 1000),
                    switchedSensitivityY = o.optInt("switchedSensitivityY", fallbackNode.switchedSensitivityY).coerceIn(1, 1000),
                    hidePointerInViewMode = o.optBoolean("hidePointerInViewMode", true),
                    mouseDisplayPosition = runCatching {
                        MouseDisplayPosition.valueOf(o.optString("mouseDisplayPosition", fallbackNode.mouseDisplayPosition.name))
                    }.getOrDefault(fallbackNode.mouseDisplayPosition),
                    keepFiringAtEdge = o.optBoolean("keepFiringAtEdge", true),
                    customDragBounds = o.optBoolean("customDragBounds", fallbackNode.customViewFrame),
                    boundsLeft = o.optDouble("boundsLeft", 0.08).toFloat().coerceIn(0.02f, 0.85f),
                    boundsTop = o.optDouble("boundsTop", 0.08).toFloat().coerceIn(0.02f, 0.80f),
                    boundsRight = o.optDouble("boundsRight", 0.96).toFloat().coerceIn(0.15f, 0.98f),
                    boundsBottom = o.optDouble("boundsBottom", 0.94).toFloat().coerceIn(0.15f, 0.98f),
                    pressDelayMs = o.optInt("pressDelayMs", fallbackNode.pressDelayMs).coerceIn(0, 500),
                    releaseDelayMs = o.optInt("releaseDelayMs", fallbackNode.releaseDelayMs).coerceIn(0, 500)
                )
                ControlSettingsKind.NORMAL_TAP -> TapConfig(
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    tapBehavior = runCatching {
                        TouchBehaviorType.valueOf(o.optString("tapBehavior", TouchBehaviorType.TAP.name))
                    }.getOrDefault(TouchBehaviorType.TAP).takeIf {
                        it == TouchBehaviorType.TAP ||
                            it == TouchBehaviorType.DOWN_UP_TAP ||
                            it == TouchBehaviorType.UP_TRIGGER ||
                            it == TouchBehaviorType.COOLDOWN_06
                    } ?: TouchBehaviorType.TAP,
                    pressDelayMs = o.optInt("pressDelayMs", fallbackNode.pressDelayMs).coerceIn(0, 500),
                    releaseDelayMs = o.optInt("releaseDelayMs", fallbackNode.releaseDelayMs.coerceAtLeast(10)).coerceIn(10, 500)
                )
                ControlSettingsKind.HOLD -> HoldConfig(
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    holdBehavior = runCatching {
                        HoldBehavior.valueOf(o.optString("holdBehavior", HoldBehavior.HOLD_WHILE_PRESSED.name))
                    }.getOrDefault(HoldBehavior.HOLD_WHILE_PRESSED),
                    releaseBehavior = runCatching {
                        ReleaseBehavior.valueOf(o.optString("releaseBehavior", ReleaseBehavior.RELEASE_ON_UP.name))
                    }.getOrDefault(ReleaseBehavior.RELEASE_ON_UP),
                    pressDelayMs = o.optInt("pressDelayMs", fallbackNode.pressDelayMs).coerceIn(0, 500),
                    releaseDelayMs = o.optInt("releaseDelayMs", fallbackNode.releaseDelayMs).coerceIn(0, 500)
                )
                ControlSettingsKind.REPEATED_TAP -> RepeatedTapConfig(
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    repeatIntervalMs = o.optInt("repeatIntervalMs", fallbackNode.loopIntervalMs).coerceIn(20, 1000),
                    tapDurationMs = o.optInt("tapDurationMs", fallbackNode.loopTapDurationMs).coerceIn(10, 250),
                    activationMode = runCatching {
                        RepeatActivationMode.valueOf(o.optString("activationMode", RepeatActivationMode.WHILE_HELD.name))
                    }.getOrDefault(RepeatActivationMode.WHILE_HELD),
                    maxDurationMs = o.optInt("maxDurationMs", fallbackNode.loopMaxDurationMs).coerceIn(0, 5000),
                    cancelBehavior = runCatching {
                        RepeatCancelBehavior.valueOf(o.optString("cancelBehavior", RepeatCancelBehavior.IMMEDIATE_STOP.name))
                    }.getOrDefault(RepeatCancelBehavior.IMMEDIATE_STOP)
                )
                ControlSettingsKind.MOUSE_PICK -> MousePickConfig(
                    mouseButtonCode = o.optInt("mouseButtonCode", fallbackNode.hotkeyCode),
                    mouseButtonLabel = o.optString("mouseButtonLabel", fallbackNode.hotkeyLabel),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    activationBehavior = runCatching {
                        MousePickActivation.valueOf(o.optString("activationBehavior", MousePickActivation.TOGGLE_MODE.name))
                    }.getOrDefault(MousePickActivation.TOGGLE_MODE),
                    cursorDisplayPosition = runCatching {
                        MouseDisplayPosition.valueOf(o.optString("cursorDisplayPosition", fallbackNode.mouseDisplayPosition.name))
                    }.getOrDefault(fallbackNode.mouseDisplayPosition),
                    restoreCustomCursor = o.optBoolean("restoreCustomCursor", true),
                    clickThroughWhenVisible = o.optBoolean("clickThroughWhenVisible", true)
                )
                ControlSettingsKind.AIM_SCOPE -> AimScopeConfig(
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    mode = runCatching {
                        AimScopeMode.valueOf(o.optString("mode", AimScopeMode.HOLD.name))
                    }.getOrDefault(AimScopeMode.HOLD),
                    switchFpsSensitivity = o.optBoolean("switchFpsSensitivity", true),
                    scopedSensitivityX = o.optInt("scopedSensitivityX", fallbackNode.switchedSensitivityX).coerceIn(1, 1000),
                    scopedSensitivityY = o.optInt("scopedSensitivityY", fallbackNode.switchedSensitivityY).coerceIn(1, 1000),
                    resetViewFingerOnExit = o.optBoolean("resetViewFingerOnExit", fallbackNode.resetViewFinger),
                    pressDelayMs = o.optInt("pressDelayMs", fallbackNode.pressDelayMs).coerceIn(0, 500),
                    releaseDelayMs = o.optInt("releaseDelayMs", fallbackNode.releaseDelayMs).coerceIn(0, 500)
                )
                ControlSettingsKind.SWIPE -> SwipeConfig(
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel),
                    startXRatio = o.optDouble("startXRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    startYRatio = o.optDouble("startYRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    endXRatio = o.optDouble("endXRatio", fallbackNode.endXRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    endYRatio = o.optDouble("endYRatio", fallbackNode.endYRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    durationMs = o.optInt("durationMs", fallbackNode.swipeDurationMs).coerceIn(20, 1500),
                    speedMultiplier = o.optDouble("speedMultiplier", fallbackNode.swipeSpeed.toDouble()).toFloat().coerceIn(0.25f, 4.0f),
                    sensitivity = o.optDouble("sensitivity", fallbackNode.swipeSensitivity.toDouble()).toFloat().coerceIn(0.25f, 3.0f)
                )
                ControlSettingsKind.MACRO -> MacroConfig(
                    hotkeyCode = o.optInt("hotkeyCode", fallbackNode.hotkeyCode),
                    hotkeyLabel = o.optString("hotkeyLabel", fallbackNode.hotkeyLabel),
                    xRatio = o.optDouble("xRatio", fallbackNode.xRatio.toDouble()).toFloat().coerceIn(0.03f, 0.97f),
                    yRatio = o.optDouble("yRatio", fallbackNode.yRatio.toDouble()).toFloat().coerceIn(0.05f, 0.95f),
                    stepsJson = o.optString("stepsJson", fallbackNode.macroStepsJson)
                )
            }
        }.getOrElse { synthesizeFromNode(fallbackNode) }
    }

    fun synthesizeFromNode(node: KeyNode): ControlConfig = when (node.componentType) {
        ComponentType.JOYSTICK -> MovementConfig(
            centerXRatio = node.xRatio.coerceIn(0.06f, 0.45f),
            centerYRatio = node.yRatio.coerceIn(0.20f, 0.90f),
            radiusDp = node.radiusDp.coerceIn(24f, 76f)
        )
        ComponentType.FPS_VIEW, ComponentType.FREE_LOOK -> FpsViewConfig(
            sensitivityX = node.sensitivityX.coerceIn(1, 1000),
            sensitivityY = node.sensitivityY.coerceIn(1, 1000),
            mouseAcceleration = node.mouseAcceleration.coerceIn(0f, 3.0f),
            counterAcceleration = node.counterAcceleration.coerceIn(0f, 15f),
            smoothAimCurve = node.smoothAimCurve,
            preventViewFreeze = node.preventViewFreeze,
            onlyReleaseAtEdge = node.onlyReleaseAtEdge,
            customViewFrame = node.customViewFrame,
            viewFrameLeft = node.viewFrameLeft.coerceIn(0.05f, 0.85f),
            viewFrameTop = node.viewFrameTop.coerceIn(0.05f, 0.80f),
            viewFrameRight = node.viewFrameRight.coerceIn(0.15f, 0.98f),
            viewFrameBottom = node.viewFrameBottom.coerceIn(0.15f, 0.98f),
            anchorXRatio = node.xRatio.coerceIn(0.05f, 0.95f),
            anchorYRatio = node.yRatio.coerceIn(0.08f, 0.92f),
            inputBindingCode = -8,
            inputBindingLabel = "Mouse-Move",
            switchMouseHotkey = node.switchMouseHotkey,
            resetViewHotkey = node.resetViewHotkey,
            switchSensitivityHotkey = node.switchSensitivityHotkey,
            switchSensitivityMode = node.switchSensitivityMode,
            switchedSensitivityX = node.switchedSensitivityX.coerceIn(1, 1000),
            switchedSensitivityY = node.switchedSensitivityY.coerceIn(1, 1000),
            hidePointerInViewMode = if (node.configJson.isBlank()) true else node.switchMouseDisplay,
            mouseDisplayPosition = node.mouseDisplayPosition
        )
        ComponentType.FIRE_VIEW -> FireViewConfig(
            viewInputCode = -8,
            viewInputLabel = "Mouse-Move",
            hotkeyCode = if (node.hotkeyCode != 0) node.hotkeyCode else -1,
            hotkeyLabel = node.hotkeyLabel.ifBlank { "Mouse-L" },
            xRatio = node.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = node.yRatio.coerceIn(0.05f, 0.95f),
            sensitivityX = node.sensitivityX.coerceIn(1, 1000),
            sensitivityY = node.sensitivityY.coerceIn(1, 1000),
            mouseAcceleration = node.mouseAcceleration.coerceIn(0f, 3.0f),
            counterAcceleration = node.counterAcceleration.coerceIn(0f, 15f),
            smoothAimCurve = node.smoothAimCurve,
            preventViewFreeze = node.preventViewFreeze,
            onlyReleaseAtEdge = node.onlyReleaseAtEdge,
            switchMouseHotkey = node.switchMouseHotkey,
            resetViewHotkey = node.resetViewHotkey,
            switchSensitivityHotkey = node.switchSensitivityHotkey,
            switchSensitivityMode = node.switchSensitivityMode,
            switchedSensitivityX = node.switchedSensitivityX.coerceIn(1, 1000),
            switchedSensitivityY = node.switchedSensitivityY.coerceIn(1, 1000),
            hidePointerInViewMode = if (node.configJson.isBlank()) true else node.switchMouseDisplay,
            mouseDisplayPosition = node.mouseDisplayPosition,
            customDragBounds = node.customViewFrame,
            boundsLeft = if (node.customViewFrame) node.viewFrameLeft.coerceIn(0.02f, 0.85f) else 0.08f,
            boundsTop = if (node.customViewFrame) node.viewFrameTop.coerceIn(0.02f, 0.80f) else 0.08f,
            boundsRight = if (node.customViewFrame) node.viewFrameRight.coerceIn(0.15f, 0.98f) else 0.96f,
            boundsBottom = if (node.customViewFrame) node.viewFrameBottom.coerceIn(0.15f, 0.98f) else 0.94f,
            pressDelayMs = node.pressDelayMs.coerceIn(0, 500),
            releaseDelayMs = node.releaseDelayMs.coerceIn(0, 500)
        )
        ComponentType.MOUSE_PICK -> MousePickConfig(
            mouseButtonCode = node.hotkeyCode,
            mouseButtonLabel = node.hotkeyLabel,
            xRatio = node.xRatio,
            yRatio = node.yRatio,
            cursorDisplayPosition = node.mouseDisplayPosition
        )
        ComponentType.AIM_SCOPE -> AimScopeConfig(
            hotkeyCode = node.hotkeyCode,
            hotkeyLabel = node.hotkeyLabel,
            xRatio = node.xRatio,
            yRatio = node.yRatio,
            mode = if (node.touchType == TouchBehaviorType.HOLD) AimScopeMode.TOGGLE else AimScopeMode.HOLD,
            switchFpsSensitivity = true,
            scopedSensitivityX = node.switchedSensitivityX.coerceIn(1, 1000),
            scopedSensitivityY = node.switchedSensitivityY.coerceIn(1, 1000),
            resetViewFingerOnExit = node.resetViewFinger,
            pressDelayMs = node.pressDelayMs,
            releaseDelayMs = node.releaseDelayMs
        )
        ComponentType.SWIPE -> SwipeConfig(
            hotkeyCode = node.hotkeyCode,
            hotkeyLabel = node.hotkeyLabel,
            startXRatio = node.xRatio,
            startYRatio = node.yRatio,
            endXRatio = node.endXRatio,
            endYRatio = node.endYRatio,
            durationMs = node.swipeDurationMs.coerceIn(20, 1500),
            speedMultiplier = node.swipeSpeed.coerceIn(0.25f, 4.0f),
            sensitivity = node.swipeSensitivity.coerceIn(0.25f, 3.0f)
        )
        ComponentType.MACRO -> MacroConfig(
            hotkeyCode = node.hotkeyCode,
            hotkeyLabel = node.hotkeyLabel,
            xRatio = node.xRatio,
            yRatio = node.yRatio,
            stepsJson = node.macroStepsJson
        )
        ComponentType.TOUCH, ComponentType.MOUSE_SCROLL -> when (node.touchType) {
            TouchBehaviorType.PRESS -> HoldConfig(
                hotkeyCode = node.hotkeyCode,
                hotkeyLabel = node.hotkeyLabel,
                xRatio = node.xRatio,
                yRatio = node.yRatio,
                holdBehavior = HoldBehavior.HOLD_WHILE_PRESSED,
                releaseBehavior = ReleaseBehavior.RELEASE_ON_UP,
                pressDelayMs = node.pressDelayMs,
                releaseDelayMs = node.releaseDelayMs
            )
            TouchBehaviorType.HOLD -> HoldConfig(
                hotkeyCode = node.hotkeyCode,
                hotkeyLabel = node.hotkeyLabel,
                xRatio = node.xRatio,
                yRatio = node.yRatio,
                holdBehavior = HoldBehavior.TOGGLE_LATCH,
                releaseBehavior = ReleaseBehavior.SECOND_PRESS_RELEASE,
                pressDelayMs = node.pressDelayMs,
                releaseDelayMs = node.releaseDelayMs
            )
            TouchBehaviorType.LOOP_TAP -> RepeatedTapConfig(
                hotkeyCode = node.hotkeyCode,
                hotkeyLabel = node.hotkeyLabel,
                xRatio = node.xRatio,
                yRatio = node.yRatio,
                repeatIntervalMs = node.loopIntervalMs,
                tapDurationMs = node.loopTapDurationMs,
                activationMode = if (node.loopMaxDurationMs > 0) RepeatActivationMode.FIXED_DURATION else RepeatActivationMode.WHILE_HELD,
                maxDurationMs = node.loopMaxDurationMs,
                cancelBehavior = RepeatCancelBehavior.IMMEDIATE_STOP
            )
            TouchBehaviorType.TAP,
            TouchBehaviorType.DOWN_UP_TAP,
            TouchBehaviorType.UP_TRIGGER,
            TouchBehaviorType.COOLDOWN_06 -> TapConfig(
                hotkeyCode = node.hotkeyCode,
                hotkeyLabel = node.hotkeyLabel,
                xRatio = node.xRatio,
                yRatio = node.yRatio,
                tapBehavior = node.touchType,
                pressDelayMs = node.pressDelayMs,
                releaseDelayMs = node.releaseDelayMs.coerceAtLeast(28)
            )
        }
    }
}

fun KeyNode.resolveControlConfig(): ControlConfig =
    ControlConfigCodec.decode(configJson, this)

fun KeyNode.withControlConfig(config: ControlConfig): KeyNode {
    val encoded = ControlConfigCodec.encode(config)
    return when (config) {
        is MovementConfig -> copy(
            xRatio = config.centerXRatio.coerceIn(0.06f, 0.45f),
            yRatio = config.centerYRatio.coerceIn(0.20f, 0.90f),
            radiusDp = config.radiusDp.coerceIn(24f, 76f),
            configJson = encoded
        )
        is FpsViewConfig -> copy(
            hotkeyCode = config.inputBindingCode,
            hotkeyLabel = config.inputBindingLabel,
            xRatio = config.anchorXRatio.coerceIn(0.05f, 0.95f),
            yRatio = config.anchorYRatio.coerceIn(0.08f, 0.92f),
            sensitivityX = config.sensitivityX.coerceIn(1, 1000),
            sensitivityY = config.sensitivityY.coerceIn(1, 1000),
            linkSensitivity = false,
            mouseAcceleration = config.mouseAcceleration.coerceIn(0f, 3.0f),
            counterAcceleration = config.counterAcceleration.coerceIn(0f, 15f),
            smoothAimCurve = config.smoothAimCurve,
            preventViewFreeze = config.preventViewFreeze,
            onlyReleaseAtEdge = config.onlyReleaseAtEdge,
            customViewFrame = config.customViewFrame,
            viewFrameLeft = config.viewFrameLeft.coerceIn(0.05f, 0.85f),
            viewFrameTop = config.viewFrameTop.coerceIn(0.05f, 0.80f),
            viewFrameRight = config.viewFrameRight.coerceIn(0.15f, 0.98f),
            viewFrameBottom = config.viewFrameBottom.coerceIn(0.15f, 0.98f),
            switchMouseHotkey = config.switchMouseHotkey,
            resetViewHotkey = config.resetViewHotkey,
            switchSensitivityHotkey = config.switchSensitivityHotkey,
            switchSensitivityMode = config.switchSensitivityMode,
            switchedSensitivityX = config.switchedSensitivityX.coerceIn(1, 1000),
            switchedSensitivityY = config.switchedSensitivityY.coerceIn(1, 1000),
            switchMouseDisplay = config.hidePointerInViewMode,
            mouseDisplayPosition = config.mouseDisplayPosition,
            configJson = encoded
        )
        is FireViewConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            sensitivityX = config.sensitivityX.coerceIn(1, 1000),
            sensitivityY = config.sensitivityY.coerceIn(1, 1000),
            mouseAcceleration = config.mouseAcceleration.coerceIn(0f, 3.0f),
            counterAcceleration = config.counterAcceleration.coerceIn(0f, 15f),
            smoothAimCurve = config.smoothAimCurve,
            preventViewFreeze = config.preventViewFreeze,
            onlyReleaseAtEdge = config.onlyReleaseAtEdge,
            switchMouseHotkey = config.switchMouseHotkey,
            resetViewHotkey = config.resetViewHotkey,
            switchSensitivityHotkey = config.switchSensitivityHotkey,
            switchSensitivityMode = config.switchSensitivityMode,
            switchedSensitivityX = config.switchedSensitivityX.coerceIn(1, 1000),
            switchedSensitivityY = config.switchedSensitivityY.coerceIn(1, 1000),
            switchMouseDisplay = config.hidePointerInViewMode,
            mouseDisplayPosition = config.mouseDisplayPosition,
            customViewFrame = config.customDragBounds,
            viewFrameLeft = config.boundsLeft.coerceIn(0.02f, 0.85f),
            viewFrameTop = config.boundsTop.coerceIn(0.02f, 0.80f),
            viewFrameRight = config.boundsRight.coerceIn(0.15f, 0.98f),
            viewFrameBottom = config.boundsBottom.coerceIn(0.15f, 0.98f),
            touchType = TouchBehaviorType.PRESS,
            pressDelayMs = config.pressDelayMs.coerceIn(0, 500),
            releaseDelayMs = config.releaseDelayMs.coerceIn(0, 500),
            configJson = encoded
        )
        is TapConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            touchType = config.tapBehavior,
            pressDelayMs = config.pressDelayMs.coerceIn(0, 500),
            releaseDelayMs = config.releaseDelayMs.coerceIn(10, 500),
            configJson = encoded
        )
        is HoldConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            touchType = if (config.holdBehavior == HoldBehavior.TOGGLE_LATCH) TouchBehaviorType.HOLD else TouchBehaviorType.PRESS,
            pressDelayMs = config.pressDelayMs.coerceIn(0, 500),
            releaseDelayMs = config.releaseDelayMs.coerceIn(0, 500),
            configJson = encoded
        )
        is RepeatedTapConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            touchType = TouchBehaviorType.LOOP_TAP,
            loopIntervalMs = config.repeatIntervalMs.coerceIn(20, 1000),
            loopTapDurationMs = config.tapDurationMs.coerceIn(10, 250),
            loopMaxDurationMs = if (config.activationMode == RepeatActivationMode.WHILE_HELD) 0 else config.maxDurationMs.coerceIn(200, 5000),
            crazyTapCps = (1000 / config.repeatIntervalMs.coerceAtLeast(33)).coerceIn(1, 30),
            configJson = encoded
        )
        is MousePickConfig -> copy(
            hotkeyCode = config.mouseButtonCode,
            hotkeyLabel = config.mouseButtonLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            mouseDisplayPosition = config.cursorDisplayPosition,
            switchMouseDisplay = config.restoreCustomCursor,
            configJson = encoded
        )
        is AimScopeConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            touchType = if (config.mode == AimScopeMode.TOGGLE) TouchBehaviorType.HOLD else TouchBehaviorType.PRESS,
            switchedSensitivityX = config.scopedSensitivityX.coerceIn(1, 1000),
            switchedSensitivityY = config.scopedSensitivityY.coerceIn(1, 1000),
            resetViewFinger = config.resetViewFingerOnExit,
            pressDelayMs = config.pressDelayMs.coerceIn(0, 500),
            releaseDelayMs = config.releaseDelayMs.coerceIn(0, 500),
            configJson = encoded
        )
        is SwipeConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.startXRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.startYRatio.coerceIn(0.05f, 0.95f),
            endXRatio = config.endXRatio.coerceIn(0.03f, 0.97f),
            endYRatio = config.endYRatio.coerceIn(0.05f, 0.95f),
            swipeDurationMs = config.durationMs.coerceIn(20, 1500),
            swipeSpeed = config.speedMultiplier.coerceIn(0.25f, 4.0f),
            swipeSensitivity = config.sensitivity.coerceIn(0.25f, 3.0f),
            configJson = encoded
        )
        is MacroConfig -> copy(
            hotkeyCode = config.hotkeyCode,
            hotkeyLabel = config.hotkeyLabel,
            xRatio = config.xRatio.coerceIn(0.03f, 0.97f),
            yRatio = config.yRatio.coerceIn(0.05f, 0.95f),
            macroStepsJson = config.stepsJson,
            configJson = encoded
        )
    }
}

object MacroStepCodec {
    fun parse(json: String): List<MacroStep> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = o.optString("type", "TAP").uppercase()
                    val defaultDur = when (type) {
                        "SWIPE" -> 140
                        "DELAY" -> 60
                        else -> 40
                    }
                    add(
                        MacroStep(
                            type = type,
                            xRatio = o.optDouble("xRatio", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                            yRatio = o.optDouble("yRatio", 0.5).toFloat().coerceIn(0.03f, 0.97f),
                            endXRatio = o.optDouble("endXRatio", 0.64).toFloat().coerceIn(0.02f, 0.98f),
                            endYRatio = o.optDouble("endYRatio", 0.5).toFloat().coerceIn(0.03f, 0.97f),
                            durationMs = o.optInt("durationMs", defaultDur).coerceIn(10, 5000),
                            delayAfterMs = o.optInt("delayAfterMs", 0).coerceIn(0, 5000)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encode(steps: List<MacroStep>): String {
        val arr = JSONArray()
        steps.forEach { s ->
            val o = JSONObject()
            o.put("type", s.type.uppercase())
            when (s.type.uppercase()) {
                "DELAY" -> {
                    o.put("durationMs", s.durationMs.coerceIn(5, 5000))
                }
                "SWIPE" -> {
                    o.put("xRatio", s.xRatio.coerceIn(0.02f, 0.98f).toDouble())
                    o.put("yRatio", s.yRatio.coerceIn(0.03f, 0.97f).toDouble())
                    o.put("endXRatio", s.endXRatio.coerceIn(0.02f, 0.98f).toDouble())
                    o.put("endYRatio", s.endYRatio.coerceIn(0.03f, 0.97f).toDouble())
                    o.put("durationMs", s.durationMs.coerceIn(16, 2000))
                    o.put("delayAfterMs", s.delayAfterMs.coerceIn(0, 5000))
                }
                else -> {
                    o.put("xRatio", s.xRatio.coerceIn(0.02f, 0.98f).toDouble())
                    o.put("yRatio", s.yRatio.coerceIn(0.03f, 0.97f).toDouble())
                    o.put("durationMs", s.durationMs.coerceIn(10, 500))
                    o.put("delayAfterMs", s.delayAfterMs.coerceIn(0, 5000))
                }
            }
            arr.put(o)
        }
        return arr.toString()
    }

    fun totalDurationMs(steps: List<MacroStep>): Int {
        return steps.sumOf { s ->
            when (s.type.uppercase()) {
                "DELAY" -> s.durationMs
                else -> s.durationMs + s.delayAfterMs
            }
        }
    }

    fun defaultStarterMacro(xRatio: Float, yRatio: Float): String {
        val x1 = (xRatio - 0.06f).coerceIn(0.08f, 0.88f)
        val x2 = (xRatio + 0.08f).coerceIn(0.12f, 0.92f)
        return encode(
            listOf(
                MacroStep(type = "TAP", xRatio = x1, yRatio = yRatio, durationMs = 40, delayAfterMs = 80),
                MacroStep(type = "TAP", xRatio = x2, yRatio = yRatio, durationMs = 40, delayAfterMs = 0)
            )
        )
    }
}

fun KeyNode.withSyncedAnchor(
    newXRatio: Float,
    newYRatio: Float,
    shiftSwipeEnd: Boolean = false
): KeyNode {
    val nx = newXRatio.coerceIn(0.03f, 0.97f)
    val ny = newYRatio.coerceIn(0.05f, 0.95f)
    val ex = if (shiftSwipeEnd) (endXRatio + (nx - xRatio)).coerceIn(0.03f, 0.97f) else endXRatio
    val ey = if (shiftSwipeEnd) (endYRatio + (ny - yRatio)).coerceIn(0.05f, 0.95f) else endYRatio
    val base = copy(xRatio = nx, yRatio = ny, endXRatio = ex, endYRatio = ey)
    if (configJson.isBlank()) return base
    val updatedCfg = when (val cfg = base.resolveControlConfig()) {
        is MovementConfig -> cfg.copy(
            centerXRatio = nx.coerceIn(0.06f, 0.45f),
            centerYRatio = ny.coerceIn(0.20f, 0.90f)
        )
        is FpsViewConfig -> cfg.copy(anchorXRatio = nx, anchorYRatio = ny)
        is FireViewConfig -> cfg.copy(xRatio = nx, yRatio = ny)
        is TapConfig -> cfg.copy(xRatio = nx, yRatio = ny)
        is HoldConfig -> cfg.copy(xRatio = nx, yRatio = ny)
        is RepeatedTapConfig -> cfg.copy(xRatio = nx, yRatio = ny)
        is MousePickConfig -> cfg.copy(xRatio = nx, yRatio = ny)
        is AimScopeConfig -> cfg.copy(xRatio = nx, yRatio = ny)
        is SwipeConfig -> cfg.copy(startXRatio = nx, startYRatio = ny, endXRatio = ex, endYRatio = ey)
        is MacroConfig -> cfg.copy(xRatio = nx, yRatio = ny)
    }
    return base.withControlConfig(updatedCfg)
}
