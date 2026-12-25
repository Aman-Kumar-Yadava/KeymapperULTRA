package com.example.engine

import com.example.data.model.MouseControlMode
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.SystemCursorState

data class CursorSnapshot(
    val xPx: Float,
    val yPx: Float,
    val xRatio: Float,
    val yRatio: Float,
    val shouldShowCustomCursor: Boolean,
    val systemCursorState: SystemCursorState,
    val duplicateSuppressed: Boolean,
    val statusMessage: String?
)

/**
 * Pure-Kotlin state engine managing KeyForge's application-controlled custom cursor.
 *
 * Key guarantees:
 *   - FPS View Mode (VIEW_LOCKED) ALWAYS hides the custom cursor.
 *   - Normal Cursor Mode (CURSOR_VISIBLE) and Mouse Pick Mode (MOUSE_PICK) show the
 *     custom cursor when enabled, while guarding against duplicate cursors if the OS
 *     system cursor could not be confirmed hidden.
 *   - Smoothly clamps coordinates inside screen bounds and supports configurable speed
 *     and CENTER / CUSTOMIZED / LAST_HIDDEN position restore.
 */
class CustomCursorEngine {

    private val lock = Any()
    private var screenWidth: Int = 2400
    private var screenHeight: Int = 1080
    private var xPx: Float = 1200f
    private var yPx: Float = 540f
    private var customCursorEnabled: Boolean = true
    private var preventDuplicateCursors: Boolean = false
    private var cursorSpeed: Float = 1.0f
    private var systemCursorState: SystemCursorState = SystemCursorState.VISIBLE
    private var lastSystemMessage: String? = null
    private var currentMode: MouseControlMode = MouseControlMode.CURSOR_VISIBLE
    private var customStartXRatio: Float = 0.5f
    private var customStartYRatio: Float = 0.5f
    private var lastHiddenXRatio: Float = 0.5f
    private var lastHiddenYRatio: Float = 0.5f
    private var editOverlayActive: Boolean = false

    fun setEditOverlayActive(active: Boolean): CursorSnapshot = synchronized(lock) {
        editOverlayActive = active
        if (active && currentMode == MouseControlMode.VIEW_LOCKED) {
            currentMode = MouseControlMode.CURSOR_VISIBLE
        }
        buildSnapshotLocked()
    }

    fun configure(
        screenWidth: Int,
        screenHeight: Int,
        customCursorEnabled: Boolean,
        preventDuplicateCursors: Boolean,
        cursorSpeed: Float,
        customStartXRatio: Float,
        customStartYRatio: Float
    ) = synchronized(lock) {
        this.screenWidth = screenWidth.coerceAtLeast(100)
        this.screenHeight = screenHeight.coerceAtLeast(100)
        this.customCursorEnabled = customCursorEnabled
        this.preventDuplicateCursors = preventDuplicateCursors
        this.cursorSpeed = cursorSpeed.coerceIn(0.4f, 2.5f)
        this.customStartXRatio = customStartXRatio.coerceIn(0.05f, 0.95f)
        this.customStartYRatio = customStartYRatio.coerceIn(0.05f, 0.95f)
        xPx = xPx.coerceIn(0f, this.screenWidth.toFloat())
        yPx = yPx.coerceIn(0f, this.screenHeight.toFloat())
    }

    fun updateSystemCursorState(state: SystemCursorState, message: String? = null): CursorSnapshot = synchronized(lock) {
        systemCursorState = state
        lastSystemMessage = message
        buildSnapshotLocked()
    }

    fun onModeChanged(
        newMode: MouseControlMode,
        restorePosition: MouseDisplayPosition,
        lastHiddenX: Float = lastHiddenXRatio,
        lastHiddenY: Float = lastHiddenYRatio
    ): CursorSnapshot = synchronized(lock) {
        val wasView = currentMode == MouseControlMode.VIEW_LOCKED
        currentMode = newMode
        lastHiddenXRatio = lastHiddenX.coerceIn(0.02f, 0.98f)
        lastHiddenYRatio = lastHiddenY.coerceIn(0.02f, 0.98f)
        if (wasView && newMode != MouseControlMode.VIEW_LOCKED) {
            when (restorePosition) {
                MouseDisplayPosition.CENTER -> {
                    xPx = screenWidth * 0.5f
                    yPx = screenHeight * 0.5f
                }
                MouseDisplayPosition.CUSTOMIZED -> {
                    xPx = screenWidth * customStartXRatio
                    yPx = screenHeight * customStartYRatio
                }
                MouseDisplayPosition.LAST_HIDDEN -> {
                    xPx = screenWidth * lastHiddenXRatio
                    yPx = screenHeight * lastHiddenYRatio
                }
            }
        }
        buildSnapshotLocked()
    }

    fun applyDelta(dx: Float, dy: Float): CursorSnapshot = synchronized(lock) {
        if (editOverlayActive || currentMode != MouseControlMode.VIEW_LOCKED) {
            val scale = cursorSpeed * 1.15f
            xPx = (xPx + dx * scale).coerceIn(0f, screenWidth.toFloat())
            yPx = (yPx + dy * scale).coerceIn(0f, screenHeight.toFloat())
            lastHiddenXRatio = (xPx / screenWidth.toFloat()).coerceIn(0.02f, 0.98f)
            lastHiddenYRatio = (yPx / screenHeight.toFloat()).coerceIn(0.02f, 0.98f)
        }
        buildSnapshotLocked()
    }

    fun setAbsolutePosition(x: Float, y: Float): CursorSnapshot = synchronized(lock) {
        xPx = x.coerceIn(0f, screenWidth.toFloat())
        yPx = y.coerceIn(0f, screenHeight.toFloat())
        lastHiddenXRatio = (xPx / screenWidth.toFloat()).coerceIn(0.02f, 0.98f)
        lastHiddenYRatio = (yPx / screenHeight.toFloat()).coerceIn(0.02f, 0.98f)
        buildSnapshotLocked()
    }

    fun snapshot(): CursorSnapshot = synchronized(lock) {
        buildSnapshotLocked()
    }

    /**
     * Determines whether privileged system cursor hiding should currently be requested.
     * Returns true whenever gaming mouse mode is active (CURSOR_VISIBLE/MOUSE_PICK with
     * custom cursor enabled) OR inside FPS View Mode (VIEW_LOCKED) to keep the OS arrow hidden.
     */
    fun shouldHideSystemCursor(hidePointerInViewMode: Boolean): Boolean = synchronized(lock) {
        if (editOverlayActive) return@synchronized true
        when (currentMode) {
            MouseControlMode.VIEW_LOCKED -> hidePointerInViewMode
            MouseControlMode.CURSOR_VISIBLE, MouseControlMode.MOUSE_PICK -> customCursorEnabled
        }
    }

    private fun buildSnapshotLocked(): CursorSnapshot {
        val isPointerMode = editOverlayActive ||
            currentMode == MouseControlMode.CURSOR_VISIBLE ||
            currentMode == MouseControlMode.MOUSE_PICK
        val duplicateSuppressed = !editOverlayActive &&
            isPointerMode &&
            customCursorEnabled &&
            !systemCursorState.isHiddenConfirmed &&
            preventDuplicateCursors

        val showCustom = when {
            editOverlayActive -> true
            else -> isPointerMode &&
                customCursorEnabled &&
                (!preventDuplicateCursors || systemCursorState.isHiddenConfirmed)
        }

        val message = when {
            editOverlayActive -> "Edit mapping cursor active."
            lastSystemMessage != null -> lastSystemMessage
            currentMode == MouseControlMode.VIEW_LOCKED ->
                if (systemCursorState.isHiddenConfirmed) "System & custom cursors hidden for FPS View."
                else "FPS View active — custom cursor hidden. OS cursor hide blocked."
            duplicateSuppressed ->
                "Duplicate cursor prevented: OS cursor still visible. Enable Root/Shizuku or allow Dual Preview."
            showCustom && systemCursorState.isHiddenConfirmed ->
                "Custom cursor active (system cursor hidden)."
            showCustom ->
                "Custom cursor overlay active (OS cursor may still appear on this ROM)."
            else -> null
        }

        return CursorSnapshot(
            xPx = xPx,
            yPx = yPx,
            xRatio = (xPx / screenWidth.toFloat()).coerceIn(0f, 1f),
            yRatio = (yPx / screenHeight.toFloat()).coerceIn(0f, 1f),
            shouldShowCustomCursor = showCustom,
            systemCursorState = systemCursorState,
            duplicateSuppressed = duplicateSuppressed,
            statusMessage = message
        )
    }
}
