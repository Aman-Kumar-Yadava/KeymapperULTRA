package com.example.data.model

import android.graphics.drawable.Drawable

enum class ButtonCategory(val displayName: String) {
    MOVEMENT("Movement"),
    AIM_CAMERA("Aim & View"),
    COMBAT("Combat"),
    LOOT_UTILITY("Loot & Utility"),
    ADVANCED("Advanced")
}

enum class ComponentType(val displayName: String, val shortDesc: String, val category: ButtonCategory) {
    JOYSTICK("WASD Joystick", "Maps W/A/S/D or Arrow keys to smooth virtual analog joystick movement.", ButtonCategory.MOVEMENT),
    TOUCH("Touch", "Simulates screen touching with Tap, Hold, Press, Loop Tap, Down/Up, or Up Trigger.", ButtonCategory.COMBAT),
    FPS_VIEW("FPS View", "Hides/locks mouse pointer and converts mouse movement into 360-degree camera aim.", ButtonCategory.AIM_CAMERA),
    FIRE_VIEW("Fire + View", "Holds the fire button down and smoothly drags that finger to aim the camera (hands off cleanly from View).", ButtonCategory.COMBAT),
    FREE_LOOK("Free Look (Eye)", "Simulates the eye-button drag to look around without changing move direction.", ButtonCategory.AIM_CAMERA),
    AIM_SCOPE("Aim / Scope", "Specialized ADS trigger that can switch FPS sensitivity while aiming down sights.", ButtonCategory.AIM_CAMERA),
    MOUSE_PICK("Mouse Pick", "Toggles hidden/visible cursor mode to click loot boxes, map markers, or inventory.", ButtonCategory.AIM_CAMERA),
    MOUSE_SCROLL("Mouse Scroll", "Maps mouse wheel up/down to weapon cycling, zooming, or list scrolling.", ButtonCategory.COMBAT),
    SWIPE("Swipe", "Performs a directional finger swipe from start to end point with configurable duration.", ButtonCategory.ADVANCED),
    MACRO("Macro", "Executes a timed sequence of taps, swipes, and delays from a single hotkey.", ButtonCategory.ADVANCED)
}

enum class TouchBehaviorType(val label: String, val help: String) {
    TAP("Tap", "Sends a quick single tap each time the hotkey is pressed down."),
    HOLD("Hold", "Toggles the virtual touch down on first press and up on second press."),
    PRESS("Press", "Holds the screen touch down for as long as the key is pressed."),
    LOOP_TAP("Loop Tap", "Continuously taps while held with customizable interval, tap length, and loop duration."),
    DOWN_UP_TAP("Down/Up Tap", "Sends one tap on key down and another tap on key release."),
    UP_TRIGGER("Up Trigger", "Triggers a tap strictly when the hotkey is released."),
    COOLDOWN_06("0.6 mode", "Pressed once per 0.6 seconds — ignores extra triggers like multi-tick mouse wheel scrolls within 600ms.")
}

enum class MouseDisplayPosition(val label: String) {
    CENTER("Center"),
    CUSTOMIZED("Customized"),
    LAST_HIDDEN("Last-Hidden")
}

enum class SensitivitySwitchMode(val label: String) {
    LONG_PRESS("Long Press"),
    CLICK("Click")
}

enum class NodeColorTag {
    CYAN,
    INDIGO,
    MAGENTA,
    EMERALD,
    AMBER
}

enum class EnginePreference(val label: String) {
    AUTO("Auto"),
    SHIZUKU("Shizuku"),
    ROOT("Root (su)"),
    LAYOUT_ONLY("Layout Only")
}

enum class ActiveEngineState(val label: String) {
    ROOT_READY("Root Active"),
    SHIZUKU_READY("Shizuku Active"),
    SHIZUKU_PERMISSION_NEEDED("Shizuku Permission Needed"),
    SHIZUKU_NOT_RUNNING("Shizuku Installed (Not Running)"),
    LAYOUT_ONLY("Layout Mode"),
    UNAVAILABLE("No Engine Detected")
}

enum class MouseControlMode(val label: String) {
    CURSOR_VISIBLE("Cursor Mode (Visible)"),
    MOUSE_PICK("Mouse Pick Mode"),
    VIEW_LOCKED("FPS View Mode (Aim Lock)")
}

enum class PointerGrabStatus(val label: String, val isWarning: Boolean) {
    IDLE("Inactive", false),
    ACTIVE_ROOT_GRAB("Exclusive Grab Active", false),
    UNAVAILABLE_SHIZUKU("Grab Blocked (Shizuku — Game Focused)", true),
    UNAVAILABLE_PERMISSION("Grab Unavailable — Game Focused", true),
    DISABLED_BY_USER("Cursor Hiding Disabled", false)
}

enum class CustomCursorStyle(val label: String) {
    ARROW("Cyber Arrow"),
    CROSSHAIR_DOT("Crosshair Dot"),
    GAMING_CHEVRON("Chevron"),
    RING("Target Ring")
}

enum class SystemCursorState(val label: String, val isHiddenConfirmed: Boolean) {
    VISIBLE("System Cursor Visible", false),
    HIDDEN_PRIVILEGED("System Cursor Hidden (Privileged)", true),
    HIDE_BLOCKED("System Cursor Hide Blocked by OS", false),
    UNAVAILABLE("No Privileged Backend", false)
}

data class InputDeviceInfo(
    val id: Int,
    val descriptor: String,
    val name: String,
    val vendorId: Int,
    val productId: Int,
    val isExternal: Boolean,
    val isKeyboard: Boolean,
    val isMouse: Boolean,
    val hasRelativeMotion: Boolean,
    val isVirtual: Boolean,
    val evdevPath: String? = null,
    val supportsGrabProbe: Boolean = false
)

data class TouchRippleEvent(
    val slot: Int,
    val xPx: Float,
    val yPx: Float,
    val isDown: Boolean,
    val timestampMs: Long
)

data class BattlegroundButtonTemplate(
    val id: String,
    val label: String,
    val category: ButtonCategory,
    val componentType: ComponentType,
    val defaultHotkeyCode: Int = 0,
    val defaultHotkeyLabel: String = "Unset",
    val defaultTouchType: TouchBehaviorType = TouchBehaviorType.TAP,
    val defaultColor: NodeColorTag = NodeColorTag.INDIGO,
    val defaultRadiusDp: Float = 24f,
    val defaultX: Float = 0.5f,
    val defaultY: Float = 0.5f,
    val description: String = ""
)

data class MacroStep(
    val type: String = "TAP", // TAP, SWIPE, DELAY
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val endXRatio: Float = 0.64f,
    val endYRatio: Float = 0.5f,
    val durationMs: Int = 60,
    val delayAfterMs: Int = 0
)

data class KeyNode(
    val id: Long = 0L,
    val profileId: Long = 0L,
    val componentType: ComponentType = ComponentType.TOUCH,
    val label: String = "K",
    val hotkeyCode: Int = 0,
    val hotkeyLabel: String = "Unset",
    val xRatio: Float = 0.5f,
    val yRatio: Float = 0.5f,
    val endXRatio: Float = 0.62f,
    val endYRatio: Float = 0.5f,
    val radiusDp: Float = 26f,
    val enabled: Boolean = true,
    val nodeOpacity: Float = 1.0f,
    val touchType: TouchBehaviorType = TouchBehaviorType.TAP,
    // Loop Tap customization fields
    val crazyTapCps: Int = 10,
    val loopIntervalMs: Int = 80,
    val loopTapDurationMs: Int = 35,
    val loopMaxDurationMs: Int = 0, // 0 = loop continuously while key is held
    val resetViewFinger: Boolean = false,
    val resetJoystick: Boolean = false,
    val switchMouseDisplay: Boolean = false,
    val colorTag: NodeColorTag = NodeColorTag.INDIGO,
    // FPS View / Sensitivity settings
    val switchMouseHotkey: String = "Mouse-M",
    val resetViewHotkey: String = "Return",
    val mouseDisplayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER,
    val customViewFrame: Boolean = false,
    val viewFrameLeft: Float = 0.53f,
    val viewFrameTop: Float = 0.14f,
    val viewFrameRight: Float = 0.95f,
    val viewFrameBottom: Float = 0.86f,
    val sensitivityX: Int = 104,
    val sensitivityY: Int = 118,
    val linkSensitivity: Boolean = false,
    val switchSensitivityHotkey: String = "",
    val switchSensitivityMode: SensitivitySwitchMode = SensitivitySwitchMode.LONG_PRESS,
    val switchedSensitivityX: Int = 411,
    val switchedSensitivityY: Int = 412,
    val onlyReleaseAtEdge: Boolean = false,
    val releaseDelayMs: Int = 0,
    val pressDelayMs: Int = 0,
    val mouseAcceleration: Float = 0.0f,
    val counterAcceleration: Float = 6.0f,
    val preventViewFreeze: Boolean = true,
    val smoothAimCurve: Boolean = true,
    val swipeDurationMs: Int = 180,
    val swipeSpeed: Float = 1.0f,
    val swipeSensitivity: Float = 1.0f,
    val macroStepsJson: String = "[]",
    val configJson: String = ""
)

data class KeymapProfile(
    val id: Long = 0L,
    val gamePackageName: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val overlayOpacity: Float = 0.72f,
    val showKeyLabels: Boolean = true,
    val isActive: Boolean = false,
    val nodes: List<KeyNode> = emptyList()
)

data class GameEntry(
    val packageName: String,
    val displayName: String,
    val category: String = "Action / Shooter",
    val lastPlayedAt: Long = 0L,
    val activeProfileId: Long = 0L,
    val isFavorite: Boolean = false
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isKnownGame: Boolean,
    val categoryHint: String
)

data class PresetTemplate(
    val id: String,
    val title: String,
    val gameLabel: String,
    val description: String,
    val keyCount: Int,
    val recommendedFor: List<String>,
    val accentTag: NodeColorTag,
    val nodes: List<KeyNode>
)

data class SystemStatusSnapshot(
    val rootAvailable: Boolean = false,
    val rootGranted: Boolean = false,
    val shizukuInstalled: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val connectedKeyboardName: String? = null,
    val connectedMouseName: String? = null,
    val activeEngine: ActiveEngineState = ActiveEngineState.UNAVAILABLE,
    val lastCheckMessage: String = "Tap Recheck to probe Root and Shizuku."
)

data class InputBridgeDiagnostics(
    val isCapturing: Boolean = false,
    val isMultiTouchReady: Boolean = false,
    val backendName: String = "Idle",
    val mouseMode: MouseControlMode = MouseControlMode.CURSOR_VISIBLE,
    val grabStatus: PointerGrabStatus = PointerGrabStatus.IDLE,
    val grabWarning: String? = null,
    val eventsCaptured: Int = 0,
    val injectionsSent: Int = 0,
    val failedInjections: Int = 0,
    val activeSlots: Int = 0,
    val heldKeyCount: Int = 0,
    val synDroppedCount: Int = 0,
    val keyboardConnected: Boolean = false,
    val mouseConnected: Boolean = false,
    val lastCursorXRatio: Float = 0.5f,
    val lastCursorYRatio: Float = 0.5f,
    val systemCursorState: SystemCursorState = SystemCursorState.VISIBLE,
    val customCursorVisible: Boolean = false,
    val cursorStatusMessage: String? = null,
    val lastRawEvent: String = "No input captured yet",
    val lastError: String? = null
)

data class AppPreferences(
    val setupCompleted: Boolean = false,
    val enginePreference: EnginePreference = EnginePreference.AUTO,
    val defaultOverlayOpacity: Float = 0.72f,
    val bubbleSizeDp: Float = 48f,
    val hapticsEnabled: Boolean = true,
    val showTouchRipples: Boolean = true,
    val autoStartOverlayOnLaunch: Boolean = true,
    val highPollingMode: Boolean = true,
    val hideMousePointerInViewMode: Boolean = true,
    val customCursorEnabled: Boolean = true,
    val customCursorStyle: CustomCursorStyle = CustomCursorStyle.ARROW,
    val customCursorSizeDp: Float = 28f,
    val customCursorColorHex: String = "#38BDF8",
    val preventDuplicateCursors: Boolean = false,
    val customCursorSpeed: Float = 1.0f,
    val customCursorStartXRatio: Float = 0.5f,
    val customCursorStartYRatio: Float = 0.5f,
    val mouseModeToggleHotkeyCode: Int = -3, // CODE_MOUSE_MIDDLE
    val mouseModeToggleHotkeyLabel: String = "Mouse-M",
    val enableEvdevCapture: Boolean = true,
    val preferredKeyboardDescriptor: String = "",
    val preferredMouseDescriptor: String = ""
)
