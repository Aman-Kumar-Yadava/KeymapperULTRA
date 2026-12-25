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
import kotlinx.coroutines.delay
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
    private var viewIdleJob: Job? = null

    @Volatile
    private var nodes: List<KeyNode> = emptyList()
    @Volatile
    private var screenWidth: Int = 2400
    @Volatile
    private var screenHeight: Int = 1080
    @Volatile
    private var modeToggleKeyCode: Int = KeyLabelMapper.CODE_MOUSE_MIDDLE
    @Volatile
    private var mouseMode: MouseControlMode = MouseControlMode.VIEW_HIDDEN
    @Volatile
    private var isGameInForeground: Boolean = false

    @Volatile
    private var nextInputCaptureListener: ((Int, String) -> Unit)? = null
    private var captureMoveAccum = 0

    private val heldKeys = ConcurrentHashMap.newKeySet<Int>()
    private val activeHoldSlots = ConcurrentHashMap<Int, Int>()
    private val latchedHoldNodes = ConcurrentHashMap.newKeySet<Int>()

    private var pendingRelX = 0
    private var pendingRelY = 0
    private var lastLookFlushMs = 0L
    private var smoothedDx = 0f
    private var smoothedDy = 0f
    private var isScopeSwitched = false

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

    fun setNextInputCaptureListener(listener: ((Int, String) -> Unit)?) {
        captureMoveAccum = 0
        nextInputCaptureListener = listener
        if (listener != null && captureJob == null && dispatcher.canInjectLive) {
            startEvdevReaderOnly()
        }
    }

    fun setGameInForeground(inForeground: Boolean) {
        val prev = isGameInForeground
        isGameInForeground = inForeground
        if (!inForeground && prev) {
            heldKeys.clear()
            activeHoldSlots.clear()
            latchedHoldNodes.clear()
            pendingRelX = 0
            pendingRelY = 0
            smoothedDx = 0f
            smoothedDy = 0f
            isScopeSwitched = false
            viewIdleJob?.cancel()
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
        if (mode != MouseControlMode.VIEW_HIDDEN) {
            viewIdleJob?.cancel()
            dispatcher.releaseViewPointer()
        }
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
        stopCaptureInternal(keepForeground = isGameInForeground)
        val engine = privilegeManager.status.value.activeEngine
        if (engine != ActiveEngineState.ROOT_READY && engine != ActiveEngineState.SHIZUKU_READY) {
            _diagnostics.value = InputBridgeDiagnostics(
                isCapturing = false,
                backendName = "Unavailable",
                mouseMode = mouseMode,
                lastRawEvent = "Engine not active — enable Root or Shizuku",
                lastError = "No privileged backend available."
            )
            return
        }

        captureJob = scope.launch {
            dispatcher.startServer()
            val backend = dispatcher.activeBackendLabel

            val proc = privilegeManager.openPrivilegedStreamProcess("getevent -l")
            if (proc == null) {
                _diagnostics.value = _diagnostics.value.copy(
                    isCapturing = false,
                    backendName = backend,
                    lastError = "Failed to launch getevent stream."
                )
                return@launch
            }
            captureProcess = proc
            _diagnostics.value = InputBridgeDiagnostics(
                isCapturing = true,
                backendName = backend,
                mouseMode = mouseMode,
                lastRawEvent = "Ready on $backend"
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

    private fun startEvdevReaderOnly() {
        captureJob = scope.launch {
            val proc = privilegeManager.openPrivilegedStreamProcess("getevent -l") ?: return@launch
            captureProcess = proc
            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        processEvdevLine(line)
                    }
                }
            }
        }
    }

    fun stopCapture() {
        stopCaptureInternal(keepForeground = false)
        dispatcher.stopServer()
    }

    private fun stopCaptureInternal(keepForeground: Boolean) {
        if (!keepForeground) isGameInForeground = false
        viewIdleJob?.cancel()
        dispatcher.stopAll()
        heldKeys.clear()
        activeHoldSlots.clear()
        latchedHoldNodes.clear()
        pendingRelX = 0
        pendingRelY = 0
        smoothedDx = 0f
        smoothedDy = 0f
        captureJob?.cancel()
        captureJob = null
        runCatching { captureProcess?.destroy() }
        captureProcess = null
        _diagnostics.value = _diagnostics.value.copy(isCapturing = false)
    }

    fun onCapturedMouseDelta(dx: Float, dy: Float) {
        val listener = nextInputCaptureListener
        if (listener != null) {
            captureMoveAccum += (abs(dx) + abs(dy)).toInt()
            if (captureMoveAccum >= 18) {
                nextInputCaptureListener = null
                captureMoveAccum = 0
                listener(KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move")
            }
            return
        }
        if (!isGameInForeground || mouseMode != MouseControlMode.VIEW_HIDDEN) return
        pendingRelX += dx.toInt()
        pendingRelY += dy.toInt()
        flushMouseLookIfReady()
    }

    fun onDirectKeyEvent(keyCode: Int, isDown: Boolean) {
        val listener = nextInputCaptureListener
        if (listener != null && isDown) {
            nextInputCaptureListener = null
            captureMoveAccum = 0
            listener(keyCode, KeyLabelMapper.labelForKeyCode(keyCode))
            return
        }
        if (!isGameInForeground) return
        if (isDown) handleKeyDown(keyCode) else handleKeyUp(keyCode)
    }

    private fun processEvdevLine(line: String) {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 4) return
        val evType = parts[1]
        val evCode = parts[2]
        val evVal = parts[3]

        val captureCb = nextInputCaptureListener
        if (captureCb != null) {
            when (evType) {
                "EV_KEY" -> if (evVal == "DOWN") {
                    val code = EvdevKeyMap.keyCodeFromEvdevName(evCode) ?: return
                    nextInputCaptureListener = null
                    captureMoveAccum = 0
                    captureCb(code, KeyLabelMapper.labelForKeyCode(code))
                }
                "EV_REL" -> {
                    val raw = runCatching { evVal.toLong(16).toInt() }.getOrNull() ?: return
                    when (evCode) {
                        "REL_WHEEL", "REL_WHEEL_HI_RES" -> {
                            if (raw != 0) {
                                val code = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                                nextInputCaptureListener = null
                                captureMoveAccum = 0
                                captureCb(code, KeyLabelMapper.labelForKeyCode(code))
                            }
                        }
                        "REL_X", "REL_Y" -> {
                            captureMoveAccum += abs(raw)
                            if (captureMoveAccum >= 18) {
                                nextInputCaptureListener = null
                                captureMoveAccum = 0
                                captureCb(KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move")
                            }
                        }
                    }
                }
            }
            return
        }

        if (!isGameInForeground) return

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
                if (mouseMode != MouseControlMode.VIEW_HIDDEN &&
                    evCode != "REL_WHEEL" && evCode != "REL_WHEEL_HI_RES"
                ) return
                val raw = runCatching { evVal.toLong(16).toInt() }.getOrNull() ?: return
                when (evCode) {
                    "REL_X" -> pendingRelX += raw
                    "REL_Y" -> pendingRelY += raw
                    "REL_WHEEL", "REL_WHEEL_HI_RES" -> {
                        if (raw != 0) {
                            val scrollCode = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                            recordEvent("WHEEL ${if (raw > 0) "UP" else "DOWN"}")
                            handleKeyDown(scrollCode)
                            handleKeyUp(scrollCode)
                        }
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

    private fun slotForNode(nodeIdx: Int): Int = 2 + (nodeIdx % 7)

    private fun handleKeyDown(keyCode: Int) {
        if (!isGameInForeground) return

        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val viewHotkeyLabel = viewNode?.switchMouseHotkey?.takeIf { it.isNotBlank() }
        val pressedLabel = KeyLabelMapper.labelForKeyCode(keyCode)
        if (keyCode == modeToggleKeyCode ||
            (viewHotkeyLabel != null && viewHotkeyLabel.equals(pressedLabel, ignoreCase = true))
        ) {
            toggleMouseMode()
            return
        }

        if (!heldKeys.add(keyCode)) return

        if (isWasdKey(keyCode)) {
            syncJoystickFromHeldKeys()
            return
        }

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
            val slot = slotForNode(idx)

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
                                if (dispatcher.dispatchTap(xPx, yPx, slot)) recordInjection()
                            }
                        }
                        TouchBehaviorType.PRESS -> {
                            activeHoldSlots[idx] = slot
                            commandScope.launch {
                                if (dispatcher.pointerDown(slot, xPx.toFloat(), yPx.toFloat())) recordInjection()
                            }
                        }
                        TouchBehaviorType.HOLD -> {
                            val latched = if (latchedHoldNodes.contains(idx)) {
                                latchedHoldNodes.remove(idx); false
                            } else {
                                latchedHoldNodes.add(idx); true
                            }
                            commandScope.launch {
                                if (latched) {
                                    activeHoldSlots[idx] = slot
                                    if (dispatcher.pointerDown(slot, xPx.toFloat(), yPx.toFloat())) recordInjection()
                                } else {
                                    activeHoldSlots.remove(idx)
                                    dispatcher.pointerUp(slot, xPx.toFloat(), yPx.toFloat())
                                }
                            }
                        }
                        TouchBehaviorType.LOOP_TAP -> {
                            dispatcher.startLoopTap(
                                nodeKey = idx.toLong(),
                                slot = slot,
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
                                if (dispatcher.dispatchTap(xPx, yPx, slot)) recordInjection()
                            }
                        }
                        TouchBehaviorType.UP_TRIGGER -> { }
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
            val slot = activeHoldSlots[idx] ?: slotForNode(idx)
            val xPx = (node.xRatio * screenWidth).toInt()
            val yPx = (node.yRatio * screenHeight).toInt()

            if (node.touchType == TouchBehaviorType.PRESS) {
                activeHoldSlots.remove(idx)
                commandScope.launch {
                    dispatcher.pointerUp(slot, xPx.toFloat(), yPx.toFloat())
                }
            }
            if (node.touchType == TouchBehaviorType.LOOP_TAP && node.loopMaxDurationMs == 0) {
                dispatcher.stopLoopTap(idx.toLong())
            }
            if (node.touchType == TouchBehaviorType.UP_TRIGGER || node.touchType == TouchBehaviorType.DOWN_UP_TAP) {
                commandScope.launch {
                    if (dispatcher.dispatchTap(xPx, yPx, slot)) recordInjection()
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

        val joy = nodes.firstOrNull { it.componentType == ComponentType.JOYSTICK }
        val centerXRatio = (joy?.xRatio ?: 0.17f).coerceIn(0.06f, 0.45f)
        val centerYRatio = (joy?.yRatio ?: 0.72f).coerceIn(0.20f, 0.90f)
        val cx = centerXRatio * screenWidth
        val cy = centerYRatio * screenHeight
        val throwPx = ((joy?.radiusDp ?: 42f) * 3.0f).coerceIn(95f, 260f)

        val mag = sqrt(vx * vx + vy * vy)
        val tx = (cx + (vx / mag) * throwPx).coerceIn(12f, screenWidth * 0.49f)
        val ty = (cy + (vy / mag) * throwPx).coerceIn(12f, screenHeight - 12f)

        dispatcher.updateJoystickVector(cx, cy, tx, ty, active = true) { recordInjection() }
    }

    private fun rightHalfAnchor(): Pair<Float, Float> {
        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val rawX = viewNode?.xRatio ?: 0.72f
        val safeRightXRatio = if (rawX < 0.52f) 0.72f else rawX.coerceIn(0.55f, 0.88f)
        val safeYRatio = (viewNode?.yRatio ?: 0.46f).coerceIn(0.22f, 0.78f)
        return (safeRightXRatio * screenWidth) to (safeYRatio * screenHeight)
    }

    private fun resetAimAnchor() {
        val (ax, ay) = rightHalfAnchor()
        aimAnchorX = ax
        aimAnchorY = ay
        smoothedDx = 0f
        smoothedDy = 0f
        aimAnchorInitialized = true
    }

    private fun flushMouseLookIfReady() {
        if (!isGameInForeground || mouseMode != MouseControlMode.VIEW_HIDDEN) return
        val now = System.currentTimeMillis()
        if (now - lastLookFlushMs < 4L) return

        val rawDx = pendingRelX.toFloat()
        val rawDy = pendingRelY.toFloat()
        if (abs(rawDx) < 0.5f && abs(rawDy) < 0.5f) return
        pendingRelX = 0
        pendingRelY = 0
        lastLookFlushMs = now

        if (!aimAnchorInitialized) resetAimAnchor()

        val viewNode = nodes.firstOrNull { it.componentType == ComponentType.FPS_VIEW }
        val sensX = if (isScopeSwitched) (viewNode?.switchedSensitivityX ?: 260) else (viewNode?.sensitivityX ?: 110)
        val sensY = if (isScopeSwitched) (viewNode?.switchedSensitivityY ?: 260) else (viewNode?.sensitivityY ?: 110)

        val targetDx = rawDx * (sensX / 100f) * 1.45f
        val targetDy = rawDy * (sensY / 100f) * 1.45f
        val stepX: Float
        val stepY: Float
        if (viewNode?.smoothAimCurve != false) {
            smoothedDx = smoothedDx * 0.25f + targetDx * 0.75f
            smoothedDy = smoothedDy * 0.25f + targetDy * 0.75f
            stepX = smoothedDx
            stepY = smoothedDy
        } else {
            stepX = targetDx
            stepY = targetDy
        }

        val minX = screenWidth * 0.53f
        val maxX = screenWidth * 0.95f
        val minY = screenHeight * 0.14f
        val maxY = screenHeight * 0.86f

        var anchorX = aimAnchorX
        var anchorY = aimAnchorY
        var endX = anchorX + stepX
        var endY = anchorY + stepY
        var needsReanchor = false

        if (endX < minX || endX > maxX || endY < minY || endY > maxY) {
            val (rx, ry) = rightHalfAnchor()
            anchorX = rx
            anchorY = ry
            endX = (anchorX + stepX).coerceIn(minX, maxX)
            endY = (anchorY + stepY).coerceIn(minY, maxY)
            needsReanchor = true
        }

        aimAnchorX = endX
        aimAnchorY = endY

        commandScope.launch {
            dispatcher.updateViewDelta(anchorX, anchorY, endX, endY, needsReanchor) { recordInjection() }
        }

        viewIdleJob?.cancel()
        if (viewNode?.onlyReleaseAtEdge != true) {
            viewIdleJob = scope.launch {
                delay(420L)
                dispatcher.releaseViewPointer()
                resetAimAnchor()
            }
        }
    }

    private fun recordEvent(raw: String) {
        val cur = _diagnostics.value
        _diagnostics.value = cur.copy(
            backendName = dispatcher.activeBackendLabel,
            eventsCaptured = cur.eventsCaptured + 1,
            lastRawEvent = raw
        )
    }

    private fun recordInjection() {
        val cur = _diagnostics.value
        _diagnostics.value = cur.copy(
            backendName = dispatcher.activeBackendLabel,
            injectionsSent = cur.injectionsSent + 1
        )
    }
}
