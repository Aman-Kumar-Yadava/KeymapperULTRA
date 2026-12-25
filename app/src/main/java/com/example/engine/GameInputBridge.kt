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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Live background input bridge that reads physical keyboard/mouse events via `getevent -l`
 * over Root (`su`) or Shizuku (`adb shell`).
 *
 * Key guarantees:
 * - Strictly paused when foreground app != selected game (`isGameInForeground == false`)
 * - Thread-safe held key tracking + continuous non-blocking WASD virtual joystick loop
 * - Half-screen layout rule: Left half drives WASD joystick, Right half drives View camera aim.
 *   Even if the VIEW button badge is placed on the LEFT half, its touch-drag anchor automatically
 *   targets the safe RIGHT half camera zone so it works reliably anywhere!
 * - EV_SYN (SYN_REPORT) batching for smooth diagonal mouse-look deltas with cumulative anchor.
 */
class GameInputBridge(
    private val privilegeManager: PrivilegeManager,
    private val dispatcher: InputDispatcher,
    private val onMouseModeChanged: (MouseControlMode) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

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
    private var mouseMode: MouseControlMode = MouseControlMode.VIEW_HIDDEN
    @Volatile
    private var isGameInForeground: Boolean = false

    private val heldKeys = ConcurrentHashMap.newKeySet<Int>()
    private val latchedHoldNodes = ConcurrentHashMap.newKeySet<Int>()

    private var pendingRelX = 0
    private var pendingRelY = 0
    private var lastLookFlushMs = 0L
    private var isScopeSwitched = false

    // Cumulative right-half camera anchor so consecutive drags glide smoothly instead of jumping
    private var aimAnchorX = 0f
    private var aimAnchorY = 0f
    private var aimAnchorInitialized = false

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
        resetAimAnchor()
    }

    /**
     * Enables or pauses input injection strictly based on whether the selected game is in foreground.
     */
    fun setGameInForeground(inForeground: Boolean) {
        val prev = isGameInForeground
        isGameInForeground = inForeground
        if (!inForeground && prev) {
            // Immediately release all held keys, stop loops, and stop joystick when leaving the game
            heldKeys.clear()
            latchedHoldNodes.clear()
            pendingRelX = 0
            pendingRelY = 0
            isScopeSwitched = false
            dispatcher.stopAll()
            resetAimAnchor()
            _diagnostics.value = _diagnostics.value.copy(
                lastRawEvent = "Paused — outside selected game"
            )
        } else if (inForeground && !prev) {
            resetAimAnchor()
            _diagnostics.value = _diagnostics.value.copy(
                lastRawEvent = "Active — selected game in foreground"
            )
        }
    }

    fun setMouseMode(mode: MouseControlMode) {
        mouseMode = mode
        resetAimAnchor()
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
        isGameInForeground = false
        dispatcher.stopAll()
        heldKeys.clear()
        latchedHoldNodes.clear()
        pendingRelX = 0
        pendingRelY = 0
        captureJob?.cancel()
        captureJob = null
        runCatching { captureProcess?.destroy() }
        captureProcess = null
        _diagnostics.value = _diagnostics.value.copy(isCapturing = false)
    }

    fun onCapturedMouseDelta(dx: Float, dy: Float) {
        if (!isGameInForeground || mouseMode != MouseControlMode.VIEW_HIDDEN) return
        pendingRelX += dx.toInt()
        pendingRelY += dy.toInt()
        flushMouseLookIfReady()
    }

    fun onDirectKeyEvent(keyCode: Int, isDown: Boolean) {
        if (!isGameInForeground) return
        if (isDown) handleKeyDown(keyCode) else handleKeyUp(keyCode)
    }

    private fun processEvdevLine(line: String) {
        // Strictly ignore ALL input when outside the selected game!
        if (!isGameInForeground) return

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
                if (!isDown && !isUp) return // Ignore REPEAT spam
                recordEvent("$evCode $evVal")
                if (isDown) handleKeyDown(androidCode) else handleKeyUp(androidCode)
            }
            "EV_REL" -> {
                if (mouseMode != MouseControlMode.VIEW_HIDDEN && evCode != "REL_WHEEL") return
                val raw = runCatching { evVal.toLong(16).toInt() }.getOrNull() ?: return
                when (evCode) {
                    "REL_X" -> pendingRelX += raw
                    "REL_Y" -> pendingRelY += raw
                    "REL_WHEEL" -> {
                        val scrollCode = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                        recordEvent("WHEEL ${if (raw > 0) "UP" else "DOWN"}")
                        handleKeyDown(scrollCode)
                    }
                }
            }
            "EV_SYN" -> {
                if (evCode == "SYN_REPORT" && (pendingRelX != 0 || pendingRelY != 0)) {
                    flushMouseLookIfReady()
                }
            }
        }
    }

    private fun handleKeyDown(keyCode: Int) {
        if (!isGameInForeground) return

        // Mode Changer hotkey (global OR FPS_VIEW hotkey) toggles VIEW_HIDDEN <-> CURSOR_VISIBLE
        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val viewHotkeyLabel = viewNode?.switchMouseHotkey?.takeIf { it.isNotBlank() }
        val pressedLabel = KeyLabelMapper.labelForKeyCode(keyCode)
        if (keyCode == modeToggleKeyCode ||
            (viewHotkeyLabel != null && viewHotkeyLabel.equals(pressedLabel, ignoreCase = true))
        ) {
            toggleMouseMode()
            return
        }

        val added = heldKeys.add(keyCode)
        if (!added) return

        // Left half dedicated to WASD Movement Joystick
        if (isWasdKey(keyCode)) {
            syncJoystickFromHeldKeys()
            return
        }

        // Ignore mouse fire/ADS while in Cursor Mode so user can tap bags/menus
        if (mouseMode == MouseControlMode.CURSOR_VISIBLE &&
            (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT || keyCode == KeyLabelMapper.CODE_MOUSE_RIGHT)
        ) {
            return
        }

        nodes.forEachIndexed { idx, node ->
            if (node.componentType == ComponentType.JOYSTICK || node.componentType == ComponentType.FPS_VIEW) {
                return@forEachIndexed
            }
            val labelMatches = node.hotkeyLabel.equals(pressedLabel, ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            if (node.componentType == ComponentType.AIM_SCOPE) isScopeSwitched = true
            if (node.switchMouseDisplay) toggleMouseMode()

            val xPx = (node.xRatio * screenWidth).toInt()
            val yPx = (node.yRatio * screenHeight).toInt()

            when (node.componentType) {
                ComponentType.MOUSE_PICK -> toggleMouseMode()
                ComponentType.SWIPE -> {
                    val ex = (node.endXRatio * screenWidth).toInt()
                    val ey = (node.endYRatio * screenHeight).toInt()
                    commandScope.launch {
                        if (dispatcher.dispatchSwipe(xPx, yPx, ex, ey, node.swipeDurationMs)) recordInjection()
                    }
                }
                ComponentType.MACRO -> {
                    dispatcher.executeMacro(node.macroStepsJson, screenWidth, screenHeight) { recordInjection() }
                }
                else -> {
                    when (node.touchType) {
                        TouchBehaviorType.TAP -> {
                            commandScope.launch {
                                if (dispatcher.dispatchTap(xPx, yPx)) recordInjection()
                            }
                        }
                        TouchBehaviorType.PRESS -> {
                            commandScope.launch {
                                if (dispatcher.dispatchSwipe(xPx, yPx, xPx, yPx, 180)) recordInjection()
                            }
                        }
                        TouchBehaviorType.HOLD -> {
                            val latched = if (latchedHoldNodes.contains(idx)) {
                                latchedHoldNodes.remove(idx); false
                            } else {
                                latchedHoldNodes.add(idx); true
                            }
                            if (latched) {
                                dispatcher.startLoopTap(
                                    nodeKey = 10_000L + idx,
                                    xPx = xPx,
                                    yPx = yPx,
                                    intervalMs = 190,
                                    tapDurationMs = 180,
                                    maxDurationMs = 0,
                                    onInjection = { recordInjection() }
                                )
                            } else {
                                dispatcher.stopLoopTap(10_000L + idx)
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
                            commandScope.launch {
                                if (dispatcher.dispatchTap(xPx, yPx)) recordInjection()
                            }
                        }
                        TouchBehaviorType.UP_TRIGGER -> { /* Strictly on key up */ }
                    }
                }
            }
        }
    }

    private fun handleKeyUp(keyCode: Int) {
        heldKeys.remove(keyCode)

        if (isWasdKey(keyCode)) {
            syncJoystickFromHeldKeys()
            return
        }

        val upLabel = KeyLabelMapper.labelForKeyCode(keyCode)
        nodes.forEachIndexed { idx, node ->
            val labelMatches = node.hotkeyLabel.equals(upLabel, ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            if (node.componentType == ComponentType.AIM_SCOPE) isScopeSwitched = false
            if (node.touchType == TouchBehaviorType.LOOP_TAP && node.loopMaxDurationMs == 0) {
                dispatcher.stopLoopTap(idx.toLong())
            }
            if (node.touchType == TouchBehaviorType.UP_TRIGGER || node.touchType == TouchBehaviorType.DOWN_UP_TAP) {
                val xPx = (node.xRatio * screenWidth).toInt()
                val yPx = (node.yRatio * screenHeight).toInt()
                commandScope.launch {
                    if (dispatcher.dispatchTap(xPx, yPx)) recordInjection()
                }
            }
        }
    }

    private fun isWasdKey(code: Int): Boolean =
        code == KeyEvent.KEYCODE_W || code == KeyEvent.KEYCODE_A ||
            code == KeyEvent.KEYCODE_S || code == KeyEvent.KEYCODE_D ||
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT

    private fun syncJoystickFromHeldKeys() {
        var vx = 0f
        var vy = 0f
        if (heldKeys.contains(KeyEvent.KEYCODE_W) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_UP)) vy -= 1f
        if (heldKeys.contains(KeyEvent.KEYCODE_S) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_DOWN)) vy += 1f
        if (heldKeys.contains(KeyEvent.KEYCODE_A) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_LEFT)) vx -= 1f
        if (heldKeys.contains(KeyEvent.KEYCODE_D) || heldKeys.contains(KeyEvent.KEYCODE_DPAD_RIGHT)) vx += 1f

        if (vx == 0f && vy == 0f) {
            dispatcher.stopJoystick()
            return
        }

        // Left half of the screen is dedicated to WASD Joystick
        val joy = nodes.firstOrNull { it.componentType == ComponentType.JOYSTICK }
        val centerXRatio = (joy?.xRatio ?: 0.17f).coerceIn(0.06f, 0.45f)
        val centerYRatio = (joy?.yRatio ?: 0.72f).coerceIn(0.20f, 0.90f)
        val cx = (centerXRatio * screenWidth).toInt()
        val cy = (centerYRatio * screenHeight).toInt()
        val throwPx = ((joy?.radiusDp ?: 42f) * 2.8f).toInt().coerceIn(85, 240)

        val mag = sqrt(vx * vx + vy * vy)
        val tx = (cx + (vx / mag) * throwPx).toInt().coerceIn(10, (screenWidth * 0.49f).toInt())
        val ty = (cy + (vy / mag) * throwPx).toInt().coerceIn(10, screenHeight - 10)

        dispatcher.updateJoystickVector(cx, cy, tx, ty, active = true) { recordInjection() }
    }

    /**
     * Right half of the screen is strictly used for camera look/aim!
     * Even if the user places the "VIEW" icon on the LEFT half of the screen,
     * its simulated camera drag anchor automatically routes to the safe RIGHT half zone.
     */
    private fun rightHalfAnchor(): Pair<Float, Float> {
        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val rawX = viewNode?.xRatio ?: 0.72f
        val safeRightXRatio = if (rawX < 0.52f) 0.72f else rawX.coerceIn(0.54f, 0.88f)
        val safeYRatio = (viewNode?.yRatio ?: 0.46f).coerceIn(0.22f, 0.78f)
        return (safeRightXRatio * screenWidth) to (safeYRatio * screenHeight)
    }

    private fun resetAimAnchor() {
        val (ax, ay) = rightHalfAnchor()
        aimAnchorX = ax
        aimAnchorY = ay
        aimAnchorInitialized = true
    }

    private fun flushMouseLookIfReady() {
        if (!isGameInForeground || mouseMode != MouseControlMode.VIEW_HIDDEN) return
        val now = System.currentTimeMillis()
        if (now - lastLookFlushMs < 18L) return
        val dx = pendingRelX
        val dy = pendingRelY
        if (abs(dx) < 1 && abs(dy) < 1) return
        pendingRelX = 0
        pendingRelY = 0
        lastLookFlushMs = now

        if (!aimAnchorInitialized) resetAimAnchor()

        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val sensX = if (isScopeSwitched) (viewNode?.switchedSensitivityX ?: 260) else (viewNode?.sensitivityX ?: 110)
        val sensY = if (isScopeSwitched) (viewNode?.switchedSensitivityY ?: 260) else (viewNode?.sensitivityY ?: 110)

        val stepX = dx * (sensX / 100f) * 1.6f
        val stepY = dy * (sensY / 100f) * 1.6f

        val minX = screenWidth * 0.52f
        val maxX = screenWidth * 0.96f
        val minY = screenHeight * 0.12f
        val maxY = screenHeight * 0.88f

        var startX = aimAnchorX
        var startY = aimAnchorY
        var endX = startX + stepX
        var endY = startY + stepY

        // Soft re-center inside right-half zone before hitting edges so camera never freezes
        if (endX < minX || endX > maxX || endY < minY || endY > maxY) {
            val (rx, ry) = rightHalfAnchor()
            startX = rx
            startY = ry
            endX = (startX + stepX).coerceIn(minX, maxX)
            endY = (startY + stepY).coerceIn(minY, maxY)
        }

        aimAnchorX = endX
        aimAnchorY = endY

        val sx = startX.toInt()
        val sy = startY.toInt()
        val ex = endX.toInt()
        val ey = endY.toInt()
        commandScope.launch {
            if (dispatcher.dispatchSwipe(sx, sy, ex, ey, 16)) {
                recordInjection()
            }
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
