package com.example.engine

import com.example.data.model.MouseControlMode
import com.example.data.model.MouseDisplayPosition

data class ModeTransitionResult(
    val changed: Boolean,
    val previousMode: MouseControlMode,
    val newMode: MouseControlMode,
    val clearPendingDeltas: Boolean,
    val releaseViewPointer: Boolean,
    val resetViewAnchor: Boolean,
    val cursorRestoreXRatio: Float,
    val cursorRestoreYRatio: Float
)

/**
 * Pure-Kotlin state machine governing Cursor Mode, Mouse Pick Mode, and FPS View Mode.
 * Enforces:
 *   - Default launch state: CURSOR_VISIBLE (matches user preference).
 *   - Debounced toggle protection so rapid repeat/bounce events do not double-flip modes.
 *   - Clean transition contract: exiting VIEW_LOCKED clears stale deltas & releases ONLY
 *     the view camera pointer while keeping unrelated controls (WASD / Fire) active.
 *   - Respects MouseDisplayPosition (CENTER, CUSTOMIZED, LAST_HIDDEN).
 */
class MouseModeMachine(
    initialMode: MouseControlMode = MouseControlMode.CURSOR_VISIBLE,
    private val toggleDebounceMs: Long = 160L
) {
    private val lock = Any()
    private var currentMode: MouseControlMode = initialMode
    private var lastToggleTimestampMs: Long = -10_000L
    private var lastHiddenCursorXRatio: Float = 0.5f
    private var lastHiddenCursorYRatio: Float = 0.5f
    private var customCursorXRatio: Float = 0.5f
    private var customCursorYRatio: Float = 0.5f

    val mode: MouseControlMode
        get() = synchronized(lock) { currentMode }

    val isViewAimActive: Boolean
        get() = synchronized(lock) { currentMode == MouseControlMode.VIEW_LOCKED }

    fun updateLastHiddenCursor(xRatio: Float, yRatio: Float) = synchronized(lock) {
        lastHiddenCursorXRatio = xRatio.coerceIn(0.02f, 0.98f)
        lastHiddenCursorYRatio = yRatio.coerceIn(0.02f, 0.98f)
    }

    fun updateCustomCursorPosition(xRatio: Float, yRatio: Float) = synchronized(lock) {
        customCursorXRatio = xRatio.coerceIn(0.02f, 0.98f)
        customCursorYRatio = yRatio.coerceIn(0.02f, 0.98f)
    }

    fun transitionTo(
        target: MouseControlMode,
        displayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER,
        force: Boolean = false
    ): ModeTransitionResult = synchronized(lock) {
        val prev = currentMode
        if (!force && prev == target) {
            return ModeTransitionResult(
                changed = false,
                previousMode = prev,
                newMode = target,
                clearPendingDeltas = false,
                releaseViewPointer = false,
                resetViewAnchor = false,
                cursorRestoreXRatio = restoreX(displayPosition),
                cursorRestoreYRatio = restoreY(displayPosition)
            )
        }
        currentMode = target
        val exitingView = prev == MouseControlMode.VIEW_LOCKED && target != MouseControlMode.VIEW_LOCKED
        val enteringView = prev != MouseControlMode.VIEW_LOCKED && target == MouseControlMode.VIEW_LOCKED
        return ModeTransitionResult(
            changed = true,
            previousMode = prev,
            newMode = target,
            clearPendingDeltas = exitingView || enteringView,
            releaseViewPointer = exitingView,
            resetViewAnchor = enteringView || exitingView,
            cursorRestoreXRatio = restoreX(displayPosition),
            cursorRestoreYRatio = restoreY(displayPosition)
        )
    }

    fun toggleViewAndCursor(
        nowMs: Long,
        displayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER,
        bypassDebounce: Boolean = false
    ): ModeTransitionResult = synchronized(lock) {
        if (!bypassDebounce && nowMs - lastToggleTimestampMs < toggleDebounceMs) {
            return ModeTransitionResult(
                changed = false,
                previousMode = currentMode,
                newMode = currentMode,
                clearPendingDeltas = false,
                releaseViewPointer = false,
                resetViewAnchor = false,
                cursorRestoreXRatio = restoreX(displayPosition),
                cursorRestoreYRatio = restoreY(displayPosition)
            )
        }
        lastToggleTimestampMs = nowMs
        val target = if (currentMode == MouseControlMode.VIEW_LOCKED) {
            MouseControlMode.CURSOR_VISIBLE
        } else {
            MouseControlMode.VIEW_LOCKED
        }
        return transitionTo(target, displayPosition, force = true)
    }

    fun toggleMousePick(
        nowMs: Long,
        displayPosition: MouseDisplayPosition = MouseDisplayPosition.CENTER,
        bypassDebounce: Boolean = false
    ): ModeTransitionResult = synchronized(lock) {
        if (!bypassDebounce && nowMs - lastToggleTimestampMs < toggleDebounceMs) {
            return ModeTransitionResult(
                changed = false,
                previousMode = currentMode,
                newMode = currentMode,
                clearPendingDeltas = false,
                releaseViewPointer = false,
                resetViewAnchor = false,
                cursorRestoreXRatio = restoreX(displayPosition),
                cursorRestoreYRatio = restoreY(displayPosition)
            )
        }
        lastToggleTimestampMs = nowMs
        val target = if (currentMode == MouseControlMode.MOUSE_PICK) {
            MouseControlMode.VIEW_LOCKED
        } else {
            MouseControlMode.MOUSE_PICK
        }
        return transitionTo(target, displayPosition, force = true)
    }

    fun reset(initialMode: MouseControlMode = MouseControlMode.CURSOR_VISIBLE) = synchronized(lock) {
        currentMode = initialMode
        lastToggleTimestampMs = -10_000L
    }

    private fun restoreX(pos: MouseDisplayPosition): Float = when (pos) {
        MouseDisplayPosition.CENTER -> 0.5f
        MouseDisplayPosition.CUSTOMIZED -> customCursorXRatio
        MouseDisplayPosition.LAST_HIDDEN -> lastHiddenCursorXRatio
    }

    private fun restoreY(pos: MouseDisplayPosition): Float = when (pos) {
        MouseDisplayPosition.CENTER -> 0.5f
        MouseDisplayPosition.CUSTOMIZED -> customCursorYRatio
        MouseDisplayPosition.LAST_HIDDEN -> lastHiddenCursorYRatio
    }
}
