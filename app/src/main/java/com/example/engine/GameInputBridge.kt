package com.example.engine

import android.view.KeyEvent
import com.example.data.model.ActiveEngineState
import com.example.data.model.ComponentType
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.InputDeviceInfo
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.PointerGrabStatus
import com.example.data.model.SensitivitySwitchMode
import com.example.data.model.TouchBehaviorType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs

/**
 * Orchestrates physical keyboard/mouse input -> pure-Kotlin state machines -> persistent
 * multitouch injection via InputDispatcher.
 *
 * Key upgrades:
 *   - Default launch mode: CURSOR_VISIBLE (pointer visible, mouse-look paused).
 *   - 3-state MouseModeMachine (CURSOR_VISIBLE <-> MOUSE_PICK <-> VIEW_LOCKED) with debounced toggles.
 *   - Centralized KeyboardStateManager with SYN_DROPPED recovery & per-device disconnect cleanup.
 *   - ViewAimEngine wiring ALL FPS View settings (X/Y sens, ADS switch, accel, counter-accel,
 *     smoothing, custom view frame, preventViewFreeze, resetViewHotkey, press/release delay).
 *   - Node settings wired: enabled, resetViewFinger, resetJoystick, switchMouseDisplay,
 *     switchSensitivityHotkey + mode (LONG_PRESS / CLICK).
 *   - Device filtering by preferred evdev paths when configured (Auto = all connected).
 */
class GameInputBridge(
    private val privilegeManager: PrivilegeManager,
    private val dispatcher: InputDispatcher,
    private val onMouseModeChanged: (MouseControlMode) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val commandScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    val keyboardState = KeyboardStateManager()
    val mouseModeMachine = MouseModeMachine(initialMode = MouseControlMode.CURSOR_VISIBLE)
    val viewAimEngine = ViewAimEngine()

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
    private var hidePointerInViewMode: Boolean = true
    @Volatile
    private var highPollingMode: Boolean = true
    @Volatile
    private var isGameInForeground: Boolean = false
    @Volatile
    private var preferredKeyboardPath: String? = null
    @Volatile
    private var preferredMousePath: String? = null

    @Volatile
    private var nextInputCaptureListener: ((Int, String) -> Unit)? = null
    private var captureMoveAccum = 0

    private var lastLookFlushMs = 0L
    private var isScopeSwitched = false
    private var scopeToggleLatched = false
    private var viewPressDelaySatisfied = false
    private var viewPressDownAtMs = 0L

    init {
        dispatcher.setErrorListener { errMsg ->
            updateDiagnostics {
                it.copy(
                    isMultiTouchReady = dispatcher.isServerReady,
                    backendName = dispatcher.activeBackendLabel,
                    failedInjections = it.failedInjections + 1,
                    lastError = errMsg
                )
            }
        }
    }

    fun updateMapping(
        newNodes: List<KeyNode>,
        width: Int,
        height: Int,
        toggleKeyCode: Int,
        hidePointerInViewMode: Boolean = this.hidePointerInViewMode,
        highPollingMode: Boolean = this.highPollingMode
    ) {
        nodes = newNodes
        screenWidth = width.coerceAtLeast(100)
        screenHeight = height.coerceAtLeast(100)
        modeToggleKeyCode = toggleKeyCode
        this.hidePointerInViewMode = hidePointerInViewMode
        this.highPollingMode = highPollingMode

        val viewNode = activeViewNode()
        viewAimEngine.configure(screenWidth, screenHeight, viewNode)
        refreshGrabDiagnostics()
    }

    fun updateDeviceFilters(keyboardEvdevPath: String?, mouseEvdevPath: String?) {
        preferredKeyboardPath = keyboardEvdevPath?.takeIf { it.isNotBlank() }
        preferredMousePath = mouseEvdevPath?.takeIf { it.isNotBlank() }
    }

    fun updateConnectionStatus(keyboardConnected: Boolean, mouseConnected: Boolean) {
        updateDiagnostics {
            it.copy(
                keyboardConnected = keyboardConnected,
                mouseConnected = mouseConnected
            )
        }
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
            keyboardState.clearAll()
            viewAimEngine.clearPendingDeltas()
            isScopeSwitched = false
            scopeToggleLatched = false
            viewPressDelaySatisfied = false
            viewIdleJob?.cancel()
            dispatcher.stopAll()
            viewAimEngine.resetAnchor()
            updateDiagnostics {
                it.copy(
                    activeSlots = dispatcher.activeSlotCount(),
                    heldKeyCount = 0,
                    lastRawEvent = "Paused — outside selected game"
                )
            }
        } else if (inForeground && !prev) {
            viewAimEngine.resetAnchor()
            refreshGrabDiagnostics()
            updateDiagnostics {
                it.copy(lastRawEvent = "Active — selected game in foreground")
            }
        }
    }

    fun onDeviceDisconnected(device: InputDeviceInfo) {
        val devKey = device.evdevPath ?: device.descriptor
        val (releasedKeys, joyVec) = keyboardState.onDeviceDisconnected(devKey)
        // Also clear default bucket if key events came without device path (direct KeyEvent path)
        val (defaultReleased, finalVec) = if (releasedKeys.isEmpty()) {
            keyboardState.onDeviceDisconnected(KeyboardStateManager.DEFAULT_DEVICE_ID)
        } else {
            emptyList<Int>() to joyVec
        }
        val allReleased = releasedKeys + defaultReleased
        allReleased.forEach { code ->
            releaseMappingsForKeyCode(code)
        }
        if (device.isKeyboard) {
            applyJoystickVector(finalVec)
        }
        if (device.isMouse) {
            viewAimEngine.clearPendingDeltas()
            dispatcher.releaseViewPointer()
            viewPressDelaySatisfied = false
        }
        updateDiagnostics {
            it.copy(
                activeSlots = dispatcher.activeSlotCount(),
                heldKeyCount = keyboardState.heldCount(),
                lastRawEvent = "Device disconnected: ${device.name} (released ${allReleased.size} keys)"
            )
        }
    }

    fun onDeviceConnected(device: InputDeviceInfo) {
        updateDiagnostics {
            it.copy(
                keyboardConnected = it.keyboardConnected || device.isKeyboard,
                mouseConnected = it.mouseConnected || device.isMouse,
                lastRawEvent = "Device connected: ${device.name}"
            )
        }
    }

    fun safeReleaseAllPointers() {
        keyboardState.clearAll()
        viewAimEngine.clearPendingDeltas()
        isScopeSwitched = false
        scopeToggleLatched = false
        viewPressDelaySatisfied = false
        viewIdleJob?.cancel()
        dispatcher.stopAll()
        viewAimEngine.resetAnchor()
        updateDiagnostics {
            it.copy(
                activeSlots = 0,
                heldKeyCount = 0,
                lastRawEvent = "All virtual pointers safely released"
            )
        }
    }

    fun setMouseMode(mode: MouseControlMode) {
        val viewNode = activeViewNode()
        val displayPos = viewNode?.mouseDisplayPosition ?: MouseDisplayPosition.CENTER
        val res = mouseModeMachine.transitionTo(mode, displayPos)
        applyModeTransition(res)
    }

    fun toggleMouseMode(bypassDebounce: Boolean = false) {
        val viewNode = activeViewNode()
        val displayPos = viewNode?.mouseDisplayPosition ?: MouseDisplayPosition.CENTER
        val res = mouseModeMachine.toggleViewAndCursor(clockMs(), displayPos, bypassDebounce)
        applyModeTransition(res)
    }

    fun toggleMousePickMode(bypassDebounce: Boolean = false) {
        val viewNode = activeViewNode()
        val displayPos = viewNode?.mouseDisplayPosition ?: MouseDisplayPosition.CENTER
        val res = mouseModeMachine.toggleMousePick(clockMs(), displayPos, bypassDebounce)
        applyModeTransition(res)
    }

    private fun applyModeTransition(res: ModeTransitionResult) {
        if (res.clearPendingDeltas) {
            viewAimEngine.clearPendingDeltas()
            viewPressDelaySatisfied = false
        }
        if (res.releaseViewPointer) {
            viewIdleJob?.cancel()
            dispatcher.releaseViewPointer()
        }
        if (res.resetViewAnchor) {
            viewAimEngine.resetAnchor()
        }
        refreshGrabDiagnostics(res)
        if (res.changed) {
            onMouseModeChanged(res.newMode)
        }
    }

    private fun refreshGrabDiagnostics(transition: ModeTransitionResult? = null) {
        val mode = mouseModeMachine.mode
        val grabStatus = if (mode == MouseControlMode.VIEW_LOCKED) {
            privilegeManager.evaluatePointerGrabStatus(hidePointerInViewMode)
        } else {
            PointerGrabStatus.IDLE
        }
        val warning = if (mode == MouseControlMode.VIEW_LOCKED && grabStatus.isWarning) {
            when (grabStatus) {
                PointerGrabStatus.UNAVAILABLE_SHIZUKU ->
                    "Cursor hiding blocked under Shizuku — game stays focused."
                PointerGrabStatus.UNAVAILABLE_PERMISSION ->
                    "Exclusive grab unavailable — game stays focused."
                else -> null
            }
        } else {
            null
        }
        updateDiagnostics { cur ->
            cur.copy(
                mouseMode = mode,
                grabStatus = grabStatus,
                grabWarning = warning,
                isMultiTouchReady = dispatcher.isServerReady,
                backendName = dispatcher.activeBackendLabel,
                activeSlots = dispatcher.activeSlotCount(),
                heldKeyCount = keyboardState.heldCount(),
                lastCursorXRatio = transition?.cursorRestoreXRatio ?: cur.lastCursorXRatio,
                lastCursorYRatio = transition?.cursorRestoreYRatio ?: cur.lastCursorYRatio
            )
        }
    }

    fun startCapture() {
        stopCaptureInternal(keepForeground = isGameInForeground)
        val engine = privilegeManager.status.value.activeEngine
        if (engine != ActiveEngineState.ROOT_READY && engine != ActiveEngineState.SHIZUKU_READY) {
            updateDiagnostics {
                InputBridgeDiagnostics(
                    isCapturing = false,
                    isMultiTouchReady = false,
                    backendName = "Unavailable",
                    mouseMode = mouseModeMachine.mode,
                    grabStatus = PointerGrabStatus.UNAVAILABLE_PERMISSION,
                    grabWarning = "Enable Root or Shizuku for live input injection.",
                    keyboardConnected = it.keyboardConnected,
                    mouseConnected = it.mouseConnected,
                    lastRawEvent = "Engine not active — enable Root or Shizuku",
                    lastError = "No privileged backend available."
                )
            }
            return
        }

        captureJob = scope.launch {
            val serverOk = dispatcher.startServer()
            val backend = dispatcher.activeBackendLabel
            if (!serverOk) {
                updateDiagnostics {
                    it.copy(
                        isCapturing = false,
                        isMultiTouchReady = false,
                        backendName = backend,
                        lastError = dispatcher.lastError ?: "MultiTouch daemon failed to start."
                    )
                }
                return@launch
            }

            val proc = privilegeManager.openPrivilegedStreamProcess("getevent -l")
            if (proc == null) {
                updateDiagnostics {
                    it.copy(
                        isCapturing = false,
                        isMultiTouchReady = true,
                        backendName = backend,
                        lastError = "Failed to launch getevent stream."
                    )
                }
                return@launch
            }
            captureProcess = proc
            refreshGrabDiagnostics()
            updateDiagnostics {
                it.copy(
                    isCapturing = true,
                    isMultiTouchReady = true,
                    backendName = backend,
                    lastRawEvent = "Ready on $backend",
                    lastError = null
                )
            }

            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        processEvdevLine(line)
                    }
                }
            }.onFailure { err ->
                updateDiagnostics {
                    it.copy(
                        isCapturing = false,
                        lastError = err.message ?: "Stream stopped"
                    )
                }
            }
            updateDiagnostics { it.copy(isCapturing = false) }
        }
    }

    private fun startEvdevReaderOnly() {
        captureJob = scope.launch {
            val proc = privilegeManager.openPrivilegedStreamProcess("getevent -l") ?: return@launch
            captureProcess = proc
            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (true) {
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
        updateDiagnostics {
            it.copy(
                isCapturing = false,
                isMultiTouchReady = false,
                activeSlots = 0,
                heldKeyCount = 0
            )
        }
    }

    private fun stopCaptureInternal(keepForeground: Boolean) {
        if (!keepForeground) isGameInForeground = false
        viewIdleJob?.cancel()
        dispatcher.stopAll()
        keyboardState.clearAll()
        viewAimEngine.clearPendingDeltas()
        isScopeSwitched = false
        scopeToggleLatched = false
        viewPressDelaySatisfied = false
        captureJob?.cancel()
        captureJob = null
        runCatching { captureProcess?.destroy() }
        captureProcess = null
        updateDiagnostics { it.copy(isCapturing = false, activeSlots = 0, heldKeyCount = 0) }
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
        if (!isGameInForeground || !mouseModeMachine.isViewAimActive) return
        viewAimEngine.accumulateDelta(dx, dy)
        flushMouseLookIfReady()
    }

    fun onDirectKeyEvent(
        keyCode: Int,
        isDown: Boolean,
        deviceId: String = KeyboardStateManager.DEFAULT_DEVICE_ID
    ) {
        val listener = nextInputCaptureListener
        if (listener != null && isDown) {
            nextInputCaptureListener = null
            captureMoveAccum = 0
            listener(keyCode, KeyLabelMapper.labelForKeyCode(keyCode))
            return
        }
        if (!isGameInForeground) return
        if (isDown) handleKeyDown(keyCode, deviceId) else handleKeyUp(keyCode, deviceId)
    }

    fun processEvdevLine(line: String) {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 4) return
        val devicePath = parts[0].removeSuffix(":")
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
                        "REL_WHEEL", "REL_WHEEL_HI_RES" -> if (raw != 0) {
                            val code = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                            nextInputCaptureListener = null
                            captureMoveAccum = 0
                            captureCb(code, KeyLabelMapper.labelForKeyCode(code))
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
                val isMouseBtn = evCode.startsWith("BTN_")
                if (isMouseBtn && preferredMousePath != null && devicePath != preferredMousePath) return
                if (!isMouseBtn && preferredKeyboardPath != null && devicePath != preferredKeyboardPath) return

                val androidCode = EvdevKeyMap.keyCodeFromEvdevName(evCode) ?: return
                // Explicitly ignore kernel key-repeat events (REPEAT / 00000002)
                val isDown = evVal == "DOWN"
                val isUp = evVal == "UP"
                if (!isDown && !isUp) return
                recordEvent("$evCode $evVal")
                if (isDown) handleKeyDown(androidCode, devicePath) else handleKeyUp(androidCode, devicePath)
            }
            "EV_REL" -> {
                if (preferredMousePath != null && devicePath != preferredMousePath) return
                if (!mouseModeMachine.isViewAimActive &&
                    evCode != "REL_WHEEL" && evCode != "REL_WHEEL_HI_RES"
                ) return
                val raw = runCatching { evVal.toLong(16).toInt() }.getOrNull() ?: return
                when (evCode) {
                    "REL_X" -> viewAimEngine.accumulateDelta(raw.toFloat(), 0f)
                    "REL_Y" -> viewAimEngine.accumulateDelta(0f, raw.toFloat())
                    "REL_WHEEL", "REL_WHEEL_HI_RES" -> if (raw != 0) {
                        val scrollCode = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                        recordEvent("WHEEL ${if (raw > 0) "UP" else "DOWN"}")
                        handleKeyDown(scrollCode, devicePath)
                        handleKeyUp(scrollCode, devicePath)
                    }
                }
            }
            "EV_SYN" -> {
                when (evCode) {
                    "SYN_DROPPED" -> handleSynDropped()
                    "SYN_REPORT" -> if (viewAimEngine.hasPendingDelta()) {
                        flushMouseLookIfReady()
                    }
                }
            }
        }
    }

    private fun handleSynDropped() {
        val (clearedKeys, zeroVec) = keyboardState.onSynDropped()
        clearedKeys.forEach { releaseMappingsForKeyCode(it) }
        applyJoystickVector(zeroVec)
        viewAimEngine.clearPendingDeltas()
        dispatcher.releaseViewPointer()
        viewAimEngine.resetAnchor()
        updateDiagnostics {
            it.copy(
                synDroppedCount = keyboardState.synDroppedCount(),
                activeSlots = dispatcher.activeSlotCount(),
                heldKeyCount = 0,
                lastRawEvent = "SYN_DROPPED recovered (${clearedKeys.size} keys reset)"
            )
        }
    }

    private fun activeViewNode(): KeyNode? =
        nodes.firstOrNull { it.enabled && it.componentType == ComponentType.FPS_VIEW }

    private fun activeJoystickNode(): KeyNode? =
        nodes.firstOrNull { it.enabled && it.componentType == ComponentType.JOYSTICK }

    private fun ownerKeyForNode(idx: Int, node: KeyNode): String =
        if (node.id != 0L) "node_${node.id}" else "idx_$idx"

    private fun handleKeyDown(keyCode: Int, deviceId: String) {
        if (!isGameInForeground) return

        val viewNode = activeViewNode()
        val pressedLabel = KeyLabelMapper.labelForKeyCode(keyCode)

        // Check keyboard state first so held repeat events never re-trigger mode/reset hotkeys!
        val keyChange = keyboardState.onKeyDown(keyCode, deviceId)
        if (!keyChange.accepted) return

        // Global / FPS View mode toggle hotkey (debounced)
        val viewToggleLabel = viewNode?.switchMouseHotkey?.takeIf { it.isNotBlank() }
        if (keyCode == modeToggleKeyCode ||
            (viewToggleLabel != null && viewToggleLabel.equals(pressedLabel, ignoreCase = true))
        ) {
            toggleMouseMode()
            return
        }

        // Reset View Anchor hotkey
        val resetViewLabel = viewNode?.resetViewHotkey?.takeIf { it.isNotBlank() }
        if (resetViewLabel != null && resetViewLabel.equals(pressedLabel, ignoreCase = true)) {
            viewIdleJob?.cancel()
            dispatcher.releaseViewPointer()
            viewAimEngine.resetAnchor()
            viewPressDelaySatisfied = false
            recordEvent("RESET_VIEW ($pressedLabel)")
            return
        }

        // Dedicated Switch Sensitivity hotkey (supports LONG_PRESS and CLICK)
        val switchSensLabel = viewNode?.switchSensitivityHotkey?.takeIf { it.isNotBlank() }
        if (switchSensLabel != null && switchSensLabel.equals(pressedLabel, ignoreCase = true)) {
            if (viewNode.switchSensitivityMode == SensitivitySwitchMode.CLICK) {
                scopeToggleLatched = !scopeToggleLatched
                isScopeSwitched = scopeToggleLatched
            } else {
                isScopeSwitched = true
            }
            recordEvent("SENS_SWITCH=${if (isScopeSwitched) "HIGH" else "BASE"}")
        }

        // WASD Joystick movement
        if (keyChange.isWasd && activeJoystickNode() != null) {
            applyJoystickVector(keyChange.joystickVector)
            return
        }

        // In visible cursor / mouse pick mode, let left/right mouse clicks act naturally on UI
        if (mouseModeMachine.mode != MouseControlMode.VIEW_LOCKED &&
            (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT || keyCode == KeyLabelMapper.CODE_MOUSE_RIGHT)
        ) {
            return
        }

        nodes.forEachIndexed { idx, node ->
            if (!node.enabled) return@forEachIndexed
            if (node.componentType == ComponentType.JOYSTICK || node.componentType == ComponentType.FPS_VIEW) {
                return@forEachIndexed
            }
            val labelMatches = node.hotkeyLabel.equals(pressedLabel, ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            val ownerKey = ownerKeyForNode(idx, node)
            if (node.componentType == ComponentType.AIM_SCOPE) {
                isScopeSwitched = true
            }
            if (node.resetViewFinger) {
                viewIdleJob?.cancel()
                dispatcher.releaseViewPointer()
                viewAimEngine.resetAnchor()
                viewPressDelaySatisfied = false
            }
            if (node.resetJoystick) {
                dispatcher.resetJoystick()
            }
            if (node.switchMouseDisplay) {
                toggleMouseMode()
            }

            val xPx = (node.xRatio * screenWidth).toInt()
            val yPx = (node.yRatio * screenHeight).toInt()

            when (node.componentType) {
                ComponentType.MOUSE_PICK -> toggleMousePickMode()
                ComponentType.SWIPE -> {
                    val ex = (node.endXRatio * screenWidth).toInt()
                    val ey = (node.endYRatio * screenHeight).toInt()
                    if (dispatcher.dispatchSwipe(ownerKey, xPx, yPx, ex, ey, node.swipeDurationMs)) {
                        recordInjection()
                    }
                }
                ComponentType.MACRO -> {
                    if (dispatcher.executeMacro(ownerKey, node.macroStepsJson, screenWidth, screenHeight) { recordInjection() }) {
                        recordInjection()
                    }
                }
                else -> {
                    when (node.touchType) {
                        TouchBehaviorType.TAP, TouchBehaviorType.DOWN_UP_TAP -> {
                            commandScope.launch {
                                if (dispatcher.dispatchTap(ownerKey, xPx, yPx)) recordInjection()
                            }
                        }
                        TouchBehaviorType.PRESS -> {
                            commandScope.launch {
                                if (dispatcher.pointerDown(ownerKey, PointerScope.GAME_ACTION, xPx.toFloat(), yPx.toFloat())) {
                                    recordInjection()
                                }
                            }
                        }
                        TouchBehaviorType.HOLD -> {
                            val latched = keyboardState.toggleLatch(ownerKey)
                            commandScope.launch {
                                if (latched) {
                                    if (dispatcher.pointerDown(ownerKey, PointerScope.GAME_ACTION, xPx.toFloat(), yPx.toFloat())) {
                                        recordInjection()
                                    }
                                } else {
                                    dispatcher.pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                                }
                            }
                        }
                        TouchBehaviorType.LOOP_TAP -> {
                            dispatcher.startLoopTap(
                                ownerKey = ownerKey,
                                xPx = xPx,
                                yPx = yPx,
                                intervalMs = node.loopIntervalMs,
                                tapDurationMs = node.loopTapDurationMs,
                                maxDurationMs = node.loopMaxDurationMs,
                                onInjection = { recordInjection() }
                            )
                        }
                        TouchBehaviorType.UP_TRIGGER -> { }
                    }
                }
            }
        }
        updateDiagnostics {
            it.copy(activeSlots = dispatcher.activeSlotCount(), heldKeyCount = keyboardState.heldCount())
        }
    }

    private fun handleKeyUp(keyCode: Int, deviceId: String) {
        val keyChange = keyboardState.onKeyUp(keyCode, deviceId)
        val viewNode = activeViewNode()
        val upLabel = KeyLabelMapper.labelForKeyCode(keyCode)

        val switchSensLabel = viewNode?.switchSensitivityHotkey?.takeIf { it.isNotBlank() }
        if (switchSensLabel != null &&
            switchSensLabel.equals(upLabel, ignoreCase = true) &&
            viewNode.switchSensitivityMode == SensitivitySwitchMode.LONG_PRESS
        ) {
            isScopeSwitched = false
        }

        if (keyChange.isWasd && activeJoystickNode() != null) {
            applyJoystickVector(keyChange.joystickVector)
            return
        }

        if (!keyChange.accepted) return
        releaseMappingsForKeyCode(keyCode)
        updateDiagnostics {
            it.copy(activeSlots = dispatcher.activeSlotCount(), heldKeyCount = keyboardState.heldCount())
        }
    }

    private fun releaseMappingsForKeyCode(keyCode: Int) {
        val upLabel = KeyLabelMapper.labelForKeyCode(keyCode)
        nodes.forEachIndexed { idx, node ->
            if (!node.enabled) return@forEachIndexed
            val labelMatches = node.hotkeyLabel.equals(upLabel, ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            val ownerKey = ownerKeyForNode(idx, node)
            if (node.componentType == ComponentType.AIM_SCOPE && !scopeToggleLatched) {
                isScopeSwitched = false
            }

            val xPx = (node.xRatio * screenWidth).toInt()
            val yPx = (node.yRatio * screenHeight).toInt()

            if (node.touchType == TouchBehaviorType.PRESS) {
                commandScope.launch {
                    dispatcher.pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                }
            }
            if (node.touchType == TouchBehaviorType.LOOP_TAP && node.loopMaxDurationMs == 0) {
                dispatcher.stopLoopTap(ownerKey)
            }
            if (node.touchType == TouchBehaviorType.UP_TRIGGER || node.touchType == TouchBehaviorType.DOWN_UP_TAP) {
                commandScope.launch {
                    if (dispatcher.dispatchTap(ownerKey, xPx, yPx)) recordInjection()
                }
            }
        }
    }

    private fun applyJoystickVector(vec: JoystickVector) {
        if (!vec.active) {
            commandScope.launch {
                dispatcher.stopJoystick()
            }
            return
        }
        val joy = activeJoystickNode() ?: return
        val centerXRatio = joy.xRatio.coerceIn(0.06f, 0.45f)
        val centerYRatio = joy.yRatio.coerceIn(0.20f, 0.90f)
        val cx = centerXRatio * screenWidth
        val cy = centerYRatio * screenHeight
        val throwPx = (joy.radiusDp * 3.0f).coerceIn(95f, 260f)
        val tx = (cx + vec.unitX * throwPx).coerceIn(12f, screenWidth * 0.49f)
        val ty = (cy + vec.unitY * throwPx).coerceIn(12f, screenHeight - 12f)

        commandScope.launch {
            dispatcher.updateJoystickVector(cx, cy, tx, ty, active = true) { recordInjection() }
        }
    }

    private fun flushMouseLookIfReady() {
        if (!isGameInForeground || !mouseModeMachine.isViewAimActive) return
        val now = clockMs()
        val minIntervalMs = if (highPollingMode) 4L else 8L
        if (now - lastLookFlushMs < minIntervalMs) return

        val viewNode = activeViewNode()
        val pressDelay = (viewNode?.pressDelayMs ?: 0).coerceIn(0, 200).toLong()
        if (!viewPressDelaySatisfied && pressDelay > 0L) {
            if (viewPressDownAtMs == 0L) {
                viewPressDownAtMs = now
                return
            } else if (now - viewPressDownAtMs < pressDelay) {
                return
            } else {
                viewPressDelaySatisfied = true
                viewPressDownAtMs = 0L
            }
        }

        val step = viewAimEngine.consumeStep(isScopeSwitched) ?: return
        lastLookFlushMs = now

        mouseModeMachine.updateLastHiddenCursor(
            step.endX / screenWidth.toFloat(),
            step.endY / screenHeight.toFloat()
        )

        commandScope.launch {
            dispatcher.updateViewDelta(
                anchorX = step.anchorX,
                anchorY = step.anchorY,
                endX = step.endX,
                endY = step.endY,
                needsReanchor = step.needsReanchor
            ) { recordInjection() }
        }

        viewIdleJob?.cancel()
        if (viewNode?.onlyReleaseAtEdge != true) {
            val releaseDelay = ((viewNode?.releaseDelayMs ?: 0) + 420).coerceIn(120, 1200).toLong()
            viewIdleJob = scope.launch {
                delay(releaseDelay)
                dispatcher.releaseViewPointer()
                viewAimEngine.resetAnchor()
                viewPressDelaySatisfied = false
            }
        }
    }

    private fun recordEvent(raw: String) {
        updateDiagnostics { cur ->
            cur.copy(
                backendName = dispatcher.activeBackendLabel,
                eventsCaptured = cur.eventsCaptured + 1,
                heldKeyCount = keyboardState.heldCount(),
                lastRawEvent = raw
            )
        }
    }

    private fun recordInjection() {
        updateDiagnostics { cur ->
            cur.copy(
                backendName = dispatcher.activeBackendLabel,
                activeSlots = dispatcher.activeSlotCount(),
                injectionsSent = cur.injectionsSent + 1
            )
        }
    }

    private inline fun updateDiagnostics(transform: (InputBridgeDiagnostics) -> InputBridgeDiagnostics) {
        _diagnostics.value = transform(_diagnostics.value)
    }
}
