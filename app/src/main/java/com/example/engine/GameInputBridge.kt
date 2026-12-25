package com.example.engine

import android.view.KeyEvent
import com.example.data.model.ActiveEngineState
import com.example.data.model.ComponentType
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.TouchBehaviorType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs

/**
 * Live background input bridge that reads physical keyboard/mouse events via `getevent -l`
 * over Root (`su`) or Shizuku (`adb shell`) and translates them into real in-game touch actions:
 * - WASD virtual joystick dragging
 * - FPS View relative mouse-look swipes (active in VIEW_HIDDEN mode)
 * - Mode Changer hotkey switching between VIEW_HIDDEN (pointer hidden) & CURSOR_VISIBLE
 * - Tap, Hold (toggle latch), Press, Loop Tap (interval + tap duration + max duration),
 *   Down/Up Tap, Up Trigger, Swipe, Mouse Scroll, and Macro sequences.
 */
class GameInputBridge(
    private val privilegeManager: PrivilegeManager,
    private val dispatcher: InputDispatcher,
    private val onMouseModeChanged: (MouseControlMode) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _diagnostics = MutableStateFlow(InputBridgeDiagnostics())
    val diagnostics: StateFlow<InputBridgeDiagnostics> = _diagnostics.asStateFlow()

    private var captureProcess: Process? = null
    private var captureJob: Job? = null

    @Volatile
    private var nodes: List<KeyNode> = emptyList()
    @Volatile
    private var screenWidth: Int = 1080
    @Volatile
    private var screenHeight: Int = 2400
    @Volatile
    private var modeToggleKeyCode: Int = KeyLabelMapper.CODE_MOUSE_MIDDLE
    @Volatile
    private var mouseMode: MouseControlMode = MouseControlMode.CURSOR_VISIBLE

    private val heldKeys = mutableSetOf<Int>()
    private val latchedHoldNodes = mutableSetOf<Int>()
    private var pendingRelX = 0
    private var pendingRelY = 0
    private var lastLookFlushMs = 0L
    private var isScopeSwitched = false

    fun updateMapping(
        newNodes: List<KeyNode>,
        width: Int,
        height: Int,
        toggleKeyCode: Int
    ) {
        nodes = newNodes
        screenWidth = width.coerceAtLeast(100)
        screenHeight = height.coerceAtLeast(100)
        modeToggleKeyCode = toggleKeyCode
    }

    fun setMouseMode(mode: MouseControlMode) {
        mouseMode = mode
        _diagnostics.value = _diagnostics.value.copy(mouseMode = mode)
        onMouseModeChanged(mode)
    }

    fun toggleMouseMode() {
        val next = if (mouseMode == MouseControlMode.VIEW_HIDDEN) {
            MouseControlMode.CURSOR_VISIBLE
        } else {
            MouseControlMode.VIEW_HIDDEN
        }
        setMouseMode(next)
    }

    fun startCapture() {
        stopCapture()
        val engine = privilegeManager.status.value.activeEngine
        val backend = when (engine) {
            ActiveEngineState.ROOT_READY -> "Root (su)"
            ActiveEngineState.SHIZUKU_READY -> "Shizuku"
            else -> "Unavailable"
        }

        if (engine != ActiveEngineState.ROOT_READY && engine != ActiveEngineState.SHIZUKU_READY) {
            _diagnostics.value = InputBridgeDiagnostics(
                isCapturing = false,
                backendName = backend,
                mouseMode = mouseMode,
                lastRawEvent = "Engine not active — enable Root or Shizuku",
                lastError = "No privileged backend available to read keyboard/mouse over games."
            )
            return
        }

        captureJob = scope.launch {
            val proc = privilegeManager.openPrivilegedStreamProcess("getevent -l")
            if (proc == null) {
                _diagnostics.value = _diagnostics.value.copy(
                    isCapturing = false,
                    backendName = backend,
                    lastError = "Failed to launch getevent via $backend."
                )
                return@launch
            }
            captureProcess = proc
            _diagnostics.value = InputBridgeDiagnostics(
                isCapturing = true,
                backendName = backend,
                mouseMode = mouseMode,
                lastRawEvent = "Listening on $backend (getevent -l)…"
            )

            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        processEvdevLine(line)
                    }
                }
            }.onFailure { err ->
                _diagnostics.value = _diagnostics.value.copy(
                    isCapturing = false,
                    lastError = err.message ?: "Stream stopped"
                )
            }

            _diagnostics.value = _diagnostics.value.copy(isCapturing = false)
        }
    }

    fun stopCapture() {
        dispatcher.stopAll()
        heldKeys.clear()
        latchedHoldNodes.clear()
        captureJob?.cancel()
        captureJob = null
        runCatching { captureProcess?.destroy() }
        captureProcess = null
        _diagnostics.value = _diagnostics.value.copy(isCapturing = false)
    }

    /**
     * Also accepts relative mouse deltas directly from View.OnCapturedPointerListener
     * when Android 8+ Pointer Capture is active (works even alongside evdev).
     */
    fun onCapturedMouseDelta(dx: Float, dy: Float) {
        if (mouseMode != MouseControlMode.VIEW_HIDDEN) return
        pendingRelX += dx.toInt()
        pendingRelY += dy.toInt()
        flushMouseLookIfReady()
    }

    fun onDirectKeyEvent(keyCode: Int, isDown: Boolean) {
        if (isDown) handleKeyDown(keyCode) else handleKeyUp(keyCode)
    }

    private fun processEvdevLine(line: String) {
        // Typical `getevent -l` line:
        // /dev/input/event4: EV_KEY       KEY_W                DOWN
        // /dev/input/event5: EV_REL       REL_X                00000005
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 4) return
        val evType = parts[1]
        val evCode = parts[2]
        val evVal = parts[3]

        when (evType) {
            "EV_KEY" -> {
                val androidCode = EvdevKeyMap.keyCodeFromEvdevName(evCode) ?: return
                val isDown = evVal == "DOWN"
                val isUp = evVal == "UP"
                if (!isDown && !isUp) return
                recordEvent("$evCode $evVal")
                if (isDown) handleKeyDown(androidCode) else handleKeyUp(androidCode)
            }
            "EV_REL" -> {
                val raw = runCatching { evVal.toLong(16).toInt() }.getOrNull() ?: return
                when (evCode) {
                    "REL_X" -> if (mouseMode == MouseControlMode.VIEW_HIDDEN) {
                        pendingRelX += raw
                        flushMouseLookIfReady()
                    }
                    "REL_Y" -> if (mouseMode == MouseControlMode.VIEW_HIDDEN) {
                        pendingRelY += raw
                        flushMouseLookIfReady()
                    }
                    "REL_WHEEL" -> {
                        val scrollCode = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                        recordEvent("WHEEL ${if (raw > 0) "UP" else "DOWN"}")
                        handleKeyDown(scrollCode)
                    }
                }
            }
        }
    }

    private fun handleKeyDown(keyCode: Int) {
        // Mode Changer hotkey toggles View (Hidden Pointer) <-> Cursor (Visible Pointer)
        if (keyCode == modeToggleKeyCode) {
            toggleMouseMode()
            return
        }

        val wasHeld = !heldKeys.add(keyCode)
        if (wasHeld) return

        // Handle WASD Joystick vector
        if (isWasdKey(keyCode)) {
            dispatchJoystickFromHeldKeys()
            return
        }

        // In CURSOR_VISIBLE mode, ignore mouse clicks so user can freely click menus/loot
        if (mouseMode == MouseControlMode.CURSOR_VISIBLE &&
            (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT || keyCode == KeyLabelMapper.CODE_MOUSE_RIGHT)
        ) {
            return
        }

        // Match mapped nodes
        val currentNodes = nodes
        currentNodes.forEachIndexed { idx, node ->
            val labelMatches = node.hotkeyLabel.equals(KeyLabelMapper.labelForKeyCode(keyCode), ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            // FPS View sensitivity switch check
            if (node.componentType == ComponentType.AIM_SCOPE) {
                isScopeSwitched = true
            }
            if (node.switchMouseDisplay) {
                toggleMouseMode()
            }

            val xPx = (node.xRatio * screenWidth).toInt()
            val yPx = (node.yRatio * screenHeight).toInt()

            when (node.componentType) {
                ComponentType.MOUSE_PICK -> toggleMouseMode()
                ComponentType.SWIPE -> {
                    val ex = (node.endXRatio * screenWidth).toInt()
                    val ey = (node.endYRatio * screenHeight).toInt()
                    if (dispatcher.dispatchSwipe(xPx, yPx, ex, ey, node.swipeDurationMs)) recordInjection()
                }
                ComponentType.MACRO -> {
                    dispatcher.executeMacro(node.macroStepsJson, screenWidth, screenHeight) {
                        recordInjection()
                    }
                }
                ComponentType.FPS_VIEW -> toggleMouseMode()
                else -> {
                    when (node.touchType) {
                        TouchBehaviorType.TAP -> {
                            if (dispatcher.dispatchTap(xPx, yPx)) recordInjection()
                        }
                        TouchBehaviorType.PRESS -> {
                            if (dispatcher.dispatchSwipe(xPx, yPx, xPx, yPx, 180)) recordInjection()
                        }
                        TouchBehaviorType.HOLD -> {
                            val latched = if (latchedHoldNodes.contains(idx)) {
                                latchedHoldNodes.remove(idx); false
                            } else {
                                latchedHoldNodes.add(idx); true
                            }
                            if (latched) {
                                if (dispatcher.dispatchSwipe(xPx, yPx, xPx, yPx, 600)) recordInjection()
                            } else {
                                dispatcher.stopLoopTap(idx.toLong())
                            }
                        }
                        TouchBehaviorType.LOOP_TAP -> {
                            dispatcher.startLoopTap(
                                nodeKey = idx.toLong(),
                                xPx = xPx,
                                yPx = yPx,
                                intervalMs = node.loopIntervalMs,
                                tapDurationMs = node.loopTapDurationMs,
                                maxDurationMs = node.loopMaxDurationMs,
                                onInjection = { recordInjection() }
                            )
                        }
                        TouchBehaviorType.DOWN_UP_TAP -> {
                            if (dispatcher.dispatchTap(xPx, yPx)) recordInjection()
                        }
                        TouchBehaviorType.UP_TRIGGER -> {
                            // Handled strictly on key UP
                        }
                    }
                }
            }
        }
    }

    private fun handleKeyUp(keyCode: Int) {
        heldKeys.remove(keyCode)

        if (isWasdKey(keyCode)) {
            if (heldKeys.any { isWasdKey(it) }) {
                dispatchJoystickFromHeldKeys()
            }
            return
        }

        nodes.forEachIndexed { idx, node ->
            val labelMatches = node.hotkeyLabel.equals(KeyLabelMapper.labelForKeyCode(keyCode), ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            if (node.componentType == ComponentType.AIM_SCOPE) {
                isScopeSwitched = false
            }

            if (node.touchType == TouchBehaviorType.LOOP_TAP && node.loopMaxDurationMs == 0) {
                dispatcher.stopLoopTap(idx.toLong())
            }
            if (node.touchType == TouchBehaviorType.UP_TRIGGER || node.touchType == TouchBehaviorType.DOWN_UP_TAP) {
                val xPx = (node.xRatio * screenWidth).toInt()
                val yPx = (node.yRatio * screenHeight).toInt()
                if (dispatcher.dispatchTap(xPx, yPx)) recordInjection()
            }
        }
    }

    private fun isWasdKey(code: Int): Boolean =
        code == KeyEvent.KEYCODE_W || code == KeyEvent.KEYCODE_A ||
            code == KeyEvent.KEYCODE_S || code == KeyEvent.KEYCODE_D ||
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT

    private fun dispatchJoystickFromHeldKeys() {
        val joy = nodes.firstOrNull { it.componentType == ComponentType.JOYSTICK } ?: return
        var vx = 0f
        var vy = 0f
        if (heldKeys.contains(KeyEvent.KEYCODE_W) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_UP)) vy -= 1f
        if (heldKeys.contains(KeyEvent.KEYCODE_S) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_DOWN)) vy += 1f
        if (heldKeys.contains(KeyEvent.KEYCODE_A) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_LEFT)) vx -= 1f
        if (heldKeys.contains(KeyEvent.KEYCODE_D) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_RIGHT)) vx += 1f
        if (vx == 0f && vy == 0f) return

        val mag = kotlin.math.sqrt(vx * vx + vy * vy)
        val nx = vx / mag
        val ny = vy / mag
        val cx = (joy.xRatio * screenWidth).toInt()
        val cy = (joy.yRatio * screenHeight).toInt()
        val throwPx = (joy.radiusDp * 2.6f).toInt().coerceIn(70, 220)
        val tx = (cx + nx * throwPx).toInt().coerceIn(0, screenWidth)
        val ty = (cy + ny * throwPx).toInt().coerceIn(0, screenHeight)
        if (dispatcher.dispatchSwipe(cx, cy, tx, ty, 240)) {
            recordInjection()
        }
    }

    private fun flushMouseLookIfReady() {
        val now = System.currentTimeMillis()
        if (now - lastLookFlushMs < 24L) return
        if (abs(pendingRelX) < 1 && abs(pendingRelY) < 1) return
        val dx = pendingRelX
        val dy = pendingRelY
        pendingRelX = 0
        pendingRelY = 0
        lastLookFlushMs = now

        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val sensX = if (isScopeSwitched) (viewNode?.switchedSensitivityX ?: 250) else (viewNode?.sensitivityX ?: 110)
        val sensY = if (isScopeSwitched) (viewNode?.switchedSensitivityY ?: 250) else (viewNode?.sensitivityY ?: 110)
        val anchorX = ((viewNode?.xRatio ?: 0.68f) * screenWidth).toInt()
        val anchorY = ((viewNode?.yRatio ?: 0.45f) * screenHeight).toInt()

        val scaleX = sensX / 100f
        val scaleY = sensY / 100f
        val targetX = (anchorX + dx * scaleX).toInt().coerceIn(10, screenWidth - 10)
        val targetY = (anchorY + dy * scaleY).toInt().coerceIn(10, screenHeight - 10)

        if (dispatcher.dispatchSwipe(anchorX, anchorY, targetX, targetY, 20)) {
            recordInjection()
        }
    }

    private fun recordEvent(raw: String) {
        val cur = _diagnostics.value
        _diagnostics.value = cur.copy(
            eventsCaptured = cur.eventsCaptured + 1,
            lastRawEvent = raw
        )
    }

    private fun recordInjection() {
        val cur = _diagnostics.value
        _diagnostics.value = cur.copy(injectionsSent = cur.injectionsSent + 1)
    }
}
