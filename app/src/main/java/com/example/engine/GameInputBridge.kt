package com.example.engine

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import com.example.data.model.ActiveEngineState
import com.example.data.model.AimScopeConfig
import com.example.data.model.AimScopeMode
import com.example.data.model.ComponentType
import com.example.data.model.FireViewConfig
import com.example.data.model.FpsViewConfig
import com.example.data.model.HoldBehavior
import com.example.data.model.HoldConfig
import com.example.data.model.InputBridgeDiagnostics
import com.example.data.model.InputDeviceInfo
import com.example.data.model.KeyNode
import com.example.data.model.MouseControlMode
import com.example.data.model.MouseDisplayPosition
import com.example.data.model.MousePickActivation
import com.example.data.model.MousePickConfig
import com.example.data.model.MovementConfig
import com.example.data.model.PointerGrabStatus
import com.example.data.model.ReleaseBehavior
import com.example.data.model.RepeatActivationMode
import com.example.data.model.RepeatCancelBehavior
import com.example.data.model.RepeatedTapConfig
import com.example.data.model.SensitivitySwitchMode
import com.example.data.model.SystemCursorState
import com.example.data.model.TapConfig
import com.example.data.model.TouchBehaviorType
import com.example.data.model.resolveControlConfig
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
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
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
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val appContext: Context? = null,
    private val autoMousePathProvider: (() -> String?)? = null
) {
    val keyboardState = KeyboardStateManager()
    val mouseModeMachine = MouseModeMachine(initialMode = MouseControlMode.CURSOR_VISIBLE)
    val viewAimEngine = ViewAimEngine()
    val customCursorEngine = CustomCursorEngine()

    private val _diagnostics = MutableStateFlow(InputBridgeDiagnostics())
    val diagnostics: StateFlow<InputBridgeDiagnostics> = _diagnostics.asStateFlow()

    private var captureProcess: Process? = null
    private var captureJob: Job? = null
    private var grabProcess: Process? = null
    private var grabJob: Job? = null
    private val evdevLock = Any()
    @Volatile
    private var activeGrabbedPath: String? = null
    @Volatile
    private var isCaptureRunning: Boolean = false
    private var viewIdleJob: Job? = null
    private var viewTrailingFlushJob: Job? = null
    private val lastAbsXByDevice = ConcurrentHashMap<String, Int>()
    private val lastAbsYByDevice = ConcurrentHashMap<String, Int>()

    @Volatile
    private var nodes: List<KeyNode> = emptyList()
    @Volatile
    private var screenWidth: Int = 2400
    @Volatile
    private var screenHeight: Int = 1080
    @Volatile
    private var screenDensity: Float = 0f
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
    @Volatile
    private var captureAllowMouseMove: Boolean = true
    @Volatile
    private var isEditOverlayActive: Boolean = false
    private var captureMoveAccum = 0

    private val lastCooldownTriggerMsByOwner = ConcurrentHashMap<String, Long>()

    private var lastLookFlushMs = 0L
    private var isScopeSwitched = false
    private var scopeToggleLatched = false
    private var viewPressDelaySatisfied = false
    private var viewPressDownAtMs = 0L

    @Volatile
    private var customCursorListener: ((CursorSnapshot) -> Unit)? = null
    @Volatile
    private var activeScopedOverrideX: Int? = null
    @Volatile
    private var activeScopedOverrideY: Int? = null
    @Volatile
    private var customCursorEnabledPref: Boolean = true
    @Volatile
    private var preventDuplicateCursorsPref: Boolean = false
    @Volatile
    private var customCursorSpeedPref: Float = 1.0f
    @Volatile
    private var customCursorStartXRatioPref: Float = 0.5f
    @Volatile
    private var customCursorStartYRatioPref: Float = 0.5f
    @Volatile
    private var activeMovementConfig: MovementConfig? = null
    private val mouseDevicePaths = ConcurrentHashMap.newKeySet<String>()
    private val viewMoveSeq = AtomicLong(0L)
    private val lookFlushLock = Any()
    private val viewDispatchInFlight = AtomicBoolean(false)
    @Volatile
    private var viewHoldKeyActive: Boolean = false
    @Volatile
    private var fireViewActive: Boolean = false
    @Volatile
    private var fireViewTriggerCode: Int = 0
    @Volatile
    private var fireViewTriggerLabel: String = ""
    @Volatile
    private var fireViewOwnerNode: KeyNode? = null
    private val fireViewSeq = AtomicLong(0L)

    init {
        dispatcher.setInjectionAllowed(false)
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
        dispatcher.setCursorStateListener { state, msg ->
            val snap = customCursorEngine.updateSystemCursorState(state, msg)
            customCursorListener?.invoke(snap)
            updateDiagnostics {
                it.copy(
                    systemCursorState = snap.systemCursorState,
                    customCursorVisible = snap.shouldShowCustomCursor,
                    cursorStatusMessage = snap.statusMessage,
                    lastCursorXRatio = snap.xRatio,
                    lastCursorYRatio = snap.yRatio
                )
            }
        }
        dispatcher.setPointersResetListener {
            if (!isGameInForeground) return@setPointersResetListener
            commandScope.launch {
                if (!isGameInForeground) return@launch
                val vec = keyboardState.currentJoystickVector()
                if (vec.active && activeJoystickNode() != null) {
                    applyJoystickVector(vec)
                }
                val fvNode = fireViewOwnerNode
                if (fireViewActive && fvNode != null) {
                    val (fx, fy) = viewAimEngine.defaultAnchor()
                    dispatcher.switchViewToFireView(fx, fy) { recordInjection() }
                }
            }
        }
    }

    fun setCustomCursorListener(listener: ((CursorSnapshot) -> Unit)?) {
        customCursorListener = listener
        if (listener != null) {
            listener(customCursorEngine.snapshot())
        }
    }

    fun updateCursorPreferences(
        customCursorEnabled: Boolean,
        preventDuplicateCursors: Boolean,
        cursorSpeed: Float,
        startXRatio: Float,
        startYRatio: Float
    ) {
        customCursorEnabledPref = customCursorEnabled
        preventDuplicateCursorsPref = preventDuplicateCursors
        customCursorSpeedPref = cursorSpeed
        customCursorStartXRatioPref = startXRatio
        customCursorStartYRatioPref = startYRatio
        mouseModeMachine.updateCustomCursorPosition(startXRatio, startYRatio)
        customCursorEngine.configure(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            customCursorEnabled = customCursorEnabled,
            preventDuplicateCursors = preventDuplicateCursors,
            cursorSpeed = cursorSpeed,
            customStartXRatio = startXRatio,
            customStartYRatio = startYRatio
        )
        syncSystemCursorVisibility()
        emitCursorSnapshot()
    }

    private fun emitCursorSnapshot() {
        val snap = customCursorEngine.snapshot()
        customCursorListener?.invoke(snap)
        updateDiagnostics {
            it.copy(
                systemCursorState = snap.systemCursorState,
                customCursorVisible = snap.shouldShowCustomCursor,
                cursorStatusMessage = snap.statusMessage,
                lastCursorXRatio = snap.xRatio,
                lastCursorYRatio = snap.yRatio
            )
        }
    }

    private fun syncSystemCursorVisibility() {
        val viewCfg = activeViewConfig()
        val effectiveHideInView = hidePointerInViewMode && (viewCfg?.hidePointerInViewMode ?: true)
        val shouldHide = isGameInForeground && customCursorEngine.shouldHideSystemCursor(effectiveHideInView)
        if (dispatcher.isServerReady) {
            dispatcher.setSystemCursorHidden(shouldHide)
        } else {
            val fallbackState = if (shouldHide) SystemCursorState.UNAVAILABLE else SystemCursorState.VISIBLE
            customCursorEngine.updateSystemCursorState(fallbackState, null)
        }
    }

    fun updateMapping(
        newNodes: List<KeyNode>,
        width: Int,
        height: Int,
        toggleKeyCode: Int,
        hidePointerInViewMode: Boolean = this.hidePointerInViewMode,
        highPollingMode: Boolean = this.highPollingMode,
        density: Float = this.screenDensity
    ) {
        nodes = newNodes
        synchronized(lastCooldownTriggerMsByOwner) {
            lastCooldownTriggerMsByOwner.clear()
        }
        screenWidth = width.coerceAtLeast(100)
        screenHeight = height.coerceAtLeast(100)
        screenDensity = density
        modeToggleKeyCode = toggleKeyCode
        this.hidePointerInViewMode = hidePointerInViewMode
        this.highPollingMode = highPollingMode

        val viewCfg = activeViewConfig()
        viewAimEngine.configureFromConfig(screenWidth, screenHeight, viewCfg)
        val moveCfg = activeMovementNode()?.resolveControlConfig() as? MovementConfig
        activeMovementConfig = moveCfg
        keyboardState.configureMovement(moveCfg)
        customCursorEngine.configure(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            customCursorEnabled = customCursorEnabledPref,
            preventDuplicateCursors = preventDuplicateCursorsPref,
            cursorSpeed = customCursorSpeedPref,
            customStartXRatio = customCursorStartXRatioPref,
            customStartYRatio = customCursorStartYRatioPref
        )
        syncSystemCursorVisibility()
        refreshGrabDiagnostics()
        emitCursorSnapshot()
    }

    fun setHidePointerInViewMode(enabled: Boolean) {
        hidePointerInViewMode = enabled
        syncSystemCursorVisibility()
        refreshGrabDiagnostics()
        emitCursorSnapshot()
    }

    fun updateDeviceFilters(keyboardEvdevPath: String?, mouseEvdevPath: String?) {
        val prevMouse = preferredMousePath
        preferredKeyboardPath = keyboardEvdevPath?.takeIf { it.isNotBlank() }
        preferredMousePath = mouseEvdevPath?.takeIf { it.isNotBlank() }
        if (prevMouse != preferredMousePath && isCaptureRunning && isGameInForeground) {
            updateMouseGrab(true)
        }
    }

    fun updateConnectionStatus(keyboardConnected: Boolean, mouseConnected: Boolean) {
        updateDiagnostics {
            it.copy(
                keyboardConnected = keyboardConnected,
                mouseConnected = mouseConnected
            )
        }
    }

    fun setNextInputCaptureListener(
        listener: ((Int, String) -> Unit)?,
        allowMouseMove: Boolean = true
    ) {
        captureMoveAccum = 0
        captureAllowMouseMove = allowMouseMove
        nextInputCaptureListener = listener
        if (listener != null) {
            keyboardState.clearAll()
            commandScope.launch {
                dispatcher.pointerUp(InputDispatcher.OWNER_CURSOR_CLICK)
            }
            if (captureJob == null && dispatcher.canInjectLive) {
                startEvdevReaderOnly()
            }
        }
    }

    fun setEditOverlayActive(active: Boolean) {
        isEditOverlayActive = active
        if (active) {
            safeReleaseAllPointers()
            customCursorEngine.setEditOverlayActive(true)
            setMouseMode(MouseControlMode.CURSOR_VISIBLE)
        } else {
            captureAllowMouseMove = true
            nextInputCaptureListener = null
            commandScope.launch {
                dispatcher.pointerUp(InputDispatcher.OWNER_CURSOR_CLICK)
            }
            customCursorEngine.setEditOverlayActive(false)
            syncSystemCursorVisibility()
            emitCursorSnapshot()
        }
    }

    fun setGameInForeground(inForeground: Boolean) {
        val prev = isGameInForeground
        isGameInForeground = inForeground
        // Flip the hard safety gate FIRST so no queued coroutine or active loop can fire another tap.
        dispatcher.setInjectionAllowed(inForeground)
        if (!inForeground && prev) {
            updateMouseGrab(false)
            keyboardState.clearAll()
            synchronized(lastCooldownTriggerMsByOwner) { lastCooldownTriggerMsByOwner.clear() }
            viewAimEngine.clearPendingDeltas()
            isScopeSwitched = false
            scopeToggleLatched = false
            viewPressDelaySatisfied = false
            viewHoldKeyActive = false
            clearFireViewStateLocked()
            viewMoveSeq.incrementAndGet()
            viewIdleJob?.cancel()
            viewTrailingFlushJob?.cancel()
            dispatcher.stopAll()
            viewAimEngine.resetAnchor()
            syncSystemCursorVisibility()
            emitCursorSnapshot()
            updateDiagnostics {
                it.copy(
                    activeSlots = dispatcher.activeSlotCount(),
                    heldKeyCount = 0,
                    lastRawEvent = "Paused — outside selected game"
                )
            }
        } else if (!inForeground) {
            // Even on repeated false calls (e.g., screen off while already transitioning), ensure all loops are stopped.
            updateMouseGrab(false)
            viewIdleJob?.cancel()
            viewTrailingFlushJob?.cancel()
            viewHoldKeyActive = false
            clearFireViewStateLocked()
            viewMoveSeq.incrementAndGet()
            keyboardState.clearAll()
            dispatcher.stopAll()
        } else if (inForeground && !prev) {
            viewAimEngine.resetAnchor()
            if (isCaptureRunning) {
                updateMouseGrab(true)
            }
            syncSystemCursorVisibility()
            refreshGrabDiagnostics()
            emitCursorSnapshot()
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
        val viewCfgDisc = activeViewConfig()
        val viewBindCodeDisc = viewCfgDisc?.inputBindingCode ?: KeyLabelMapper.CODE_MOUSE_MOVE
        val fireViewCodeDisc = fireViewTriggerCode
        if (fireViewActive && (device.isMouse || (fireViewCodeDisc != 0 && allReleased.contains(fireViewCodeDisc)))) {
            deactivateFireView(resumeView = false)
        }
        if (device.isMouse || (viewBindCodeDisc != 0 && viewBindCodeDisc != KeyLabelMapper.CODE_MOUSE_MOVE && allReleased.contains(viewBindCodeDisc))) {
            viewHoldKeyActive = false
            viewMoveSeq.incrementAndGet()
            viewIdleJob?.cancel()
            viewTrailingFlushJob?.cancel()
            viewAimEngine.clearPendingDeltas()
            commandScope.launch {
                dispatcher.releaseViewPointer()
            }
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
        if (device.isMouse && isGameInForeground) {
            syncSystemCursorVisibility()
        }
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
        synchronized(lastCooldownTriggerMsByOwner) { lastCooldownTriggerMsByOwner.clear() }
        viewAimEngine.clearPendingDeltas()
        isScopeSwitched = false
        scopeToggleLatched = false
        viewPressDelaySatisfied = false
        viewHoldKeyActive = false
        clearFireViewStateLocked()
        viewMoveSeq.incrementAndGet()
        viewIdleJob?.cancel()
        viewTrailingFlushJob?.cancel()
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
            clearFireViewStateLocked()
            viewAimEngine.clearPendingDeltas()
            viewPressDelaySatisfied = false
        }
        if (res.releaseViewPointer) {
            viewIdleJob?.cancel()
            clearFireViewStateLocked()
            dispatcher.releaseFireView()
            dispatcher.releaseViewPointer()
        }
        if (res.resetViewAnchor) {
            viewAimEngine.resetAnchor()
        }
        val viewCfg = activeViewConfig()
        val displayPos = viewCfg?.mouseDisplayPosition ?: MouseDisplayPosition.CENTER
        val snap = customCursorEngine.onModeChanged(
            newMode = res.newMode,
            restorePosition = displayPos,
            lastHiddenX = res.cursorRestoreXRatio,
            lastHiddenY = res.cursorRestoreYRatio
        )
        syncSystemCursorVisibility()
        customCursorListener?.invoke(snap)
        refreshGrabDiagnostics(res)
        if (res.changed) {
            onMouseModeChanged(res.newMode)
        }
    }

    private fun refreshGrabDiagnostics(transition: ModeTransitionResult? = null) {
        val mode = mouseModeMachine.mode
        val osCursorHidden = customCursorEngine.snapshot().systemCursorState.isHiddenConfirmed
        val grabStatus = if (mode == MouseControlMode.VIEW_LOCKED) {
            if (!hidePointerInViewMode) {
                PointerGrabStatus.DISABLED_BY_USER
            } else if (osCursorHidden) {
                PointerGrabStatus.ACTIVE_ROOT_GRAB
            } else {
                privilegeManager.evaluatePointerGrabStatus(hidePointerInViewMode)
            }
        } else {
            PointerGrabStatus.IDLE
        }
        val ctx = appContext
        val missingMouseGrabBinary = ctx != null && mode == MouseControlMode.VIEW_LOCKED &&
            activeGrabbedPath == null &&
            hidePointerInViewMode &&
            !File(ctx.applicationInfo?.nativeLibraryDir.orEmpty(), "libmousegrab.so").let { it.exists() && it.canExecute() }
        val warning = if (mode == MouseControlMode.VIEW_LOCKED && grabStatus.isWarning) {
            when (grabStatus) {
                PointerGrabStatus.UNAVAILABLE_SHIZUKU ->
                    "Cursor hiding blocked under Shizuku — game stays focused."
                PointerGrabStatus.UNAVAILABLE_PERMISSION ->
                    "Exclusive grab unavailable — game stays focused."
                else -> null
            }
        } else if (missingMouseGrabBinary) {
            "Exclusive mouse grab binary (libmousegrab.so) not bundled — build with NDK/CMake if physical mouse cancels >2 touches."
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
            isCaptureRunning = true
            if (isGameInForeground) {
                updateMouseGrab(true)
            }
            syncSystemCursorVisibility()
            refreshGrabDiagnostics()
            emitCursorSnapshot()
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
                        synchronized(evdevLock) {
                            if (!shouldSkipObservedLine(line)) {
                                processEvdevLine(line)
                            }
                        }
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
            if (captureProcess === proc) {
                isCaptureRunning = false
                updateMouseGrab(false)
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
                        synchronized(evdevLock) {
                            if (!shouldSkipObservedLine(line)) {
                                processEvdevLine(line)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun shouldSkipObservedLine(line: String): Boolean {
        val grabbed = activeGrabbedPath ?: return false
        return line.startsWith("$grabbed:")
    }

    internal fun updateMouseGrab(grab: Boolean) {
        grabJob?.cancel()
        grabJob = null
        runCatching { grabProcess?.destroy() }
        grabProcess = null
        val wasGrabbed = activeGrabbedPath != null
        activeGrabbedPath = null

        if (!grab) {
            if (wasGrabbed && isGameInForeground) {
                syncSystemCursorVisibility()
                refreshGrabDiagnostics()
                emitCursorSnapshot()
            }
            return
        }

        val mouse = preferredMousePath?.takeIf { it.isNotBlank() }
            ?: autoMousePathProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (mouse == null) {
            Log.w(TAG, "mousegrab skipped: no mouse evdev path resolved")
            updateDiagnostics {
                it.copy(lastError = "No mouse evdev device selected for exclusive grab.")
            }
            return
        }
        if (!isValidEvdevPath(mouse)) {
            Log.w(TAG, "mousegrab skipped: invalid evdev path '$mouse'")
            return
        }
        val ctx = appContext ?: return
        val nativeDir = ctx.applicationInfo?.nativeLibraryDir ?: return
        val binFile = File(nativeDir, "libmousegrab.so")
        if (!binFile.exists() || !binFile.canExecute()) {
            Log.i(TAG, "libmousegrab.so not bundled at ${binFile.absolutePath}; using getevent observer")
            updateDiagnostics {
                it.copy(cursorStatusMessage = "libmousegrab.so not bundled in this build — build with NDK/CMake for EVIOCGRAB.")
            }
            return
        }

        val binPath = binFile.absolutePath
        val proc = privilegeManager.openPrivilegedStreamProcess("exec '$binPath' '$mouse'")
        if (proc == null) {
            Log.w(TAG, "mousegrab failed to launch privileged process")
            updateDiagnostics {
                it.copy(lastError = "Failed to launch mousegrab process.")
            }
            return
        }
        grabProcess = proc
        grabJob = scope.launch(Dispatchers.IO) {
            val errReaderJob = launch(Dispatchers.IO) {
                runCatching {
                    BufferedReader(InputStreamReader(proc.errorStream)).use { errReader ->
                        while (true) {
                            val errLine = errReader.readLine() ?: break
                            if (errLine.isNotBlank()) {
                                Log.w(TAG, "mousegrab stderr: $errLine")
                            }
                        }
                    }
                }
            }
            var grabError: String? = null
            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("GRABBED:") -> {
                                val confirmed = line.removePrefix("GRABBED:").trim()
                                if (confirmed == mouse) {
                                    activeGrabbedPath = confirmed
                                    Log.i(TAG, "Exclusive EVIOCGRAB active on $confirmed")
                                    customCursorEngine.updateSystemCursorState(
                                        SystemCursorState.HIDDEN_PRIVILEGED,
                                        "OS mouse grabbed via EVIOCGRAB ($confirmed)"
                                    )
                                    refreshGrabDiagnostics()
                                    emitCursorSnapshot()
                                }
                            }
                            line.startsWith("open:") || line.startsWith("grab:") -> {
                                grabError = line.trim()
                                Log.w(TAG, "mousegrab error: $grabError")
                                activeGrabbedPath = null
                                updateDiagnostics {
                                    it.copy(
                                        lastError = "mousegrab $grabError",
                                        cursorStatusMessage = "Mouse grab failed ($grabError)"
                                    )
                                }
                            }
                            else -> {
                                synchronized(evdevLock) {
                                    processEvdevLine(line)
                                }
                            }
                        }
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "mousegrab stream ended: ${err.message}")
            }
            errReaderJob.cancel()
            if (grabProcess === proc) {
                grabProcess = null
                if (activeGrabbedPath == mouse) {
                    activeGrabbedPath = null
                    if (isGameInForeground) {
                        syncSystemCursorVisibility()
                        refreshGrabDiagnostics()
                        emitCursorSnapshot()
                    }
                } else if (grabError != null) {
                    refreshGrabDiagnostics()
                }
            }
        }
    }

    fun stopCapture() {
        stopCaptureInternal(keepForeground = false)
        dispatcher.setInjectionAllowed(false)
        dispatcher.setSystemCursorHidden(false)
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
        isCaptureRunning = false
        updateMouseGrab(false)
        if (!keepForeground) {
            isGameInForeground = false
            dispatcher.setInjectionAllowed(false)
        }
        viewIdleJob?.cancel()
        viewTrailingFlushJob?.cancel()
        dispatcher.stopAll()
        keyboardState.clearAll()
        viewAimEngine.clearPendingDeltas()
        isScopeSwitched = false
        scopeToggleLatched = false
        viewPressDelaySatisfied = false
        viewHoldKeyActive = false
        clearFireViewStateLocked()
        viewMoveSeq.incrementAndGet()
        captureJob?.cancel()
        captureJob = null
        runCatching { captureProcess?.destroy() }
        captureProcess = null
        updateDiagnostics { it.copy(isCapturing = false, activeSlots = 0, heldKeyCount = 0) }
    }

    fun onCapturedMouseDelta(dx: Float, dy: Float) {
        synchronized(evdevLock) {
            val listener = nextInputCaptureListener
            if (listener != null) {
                if (captureAllowMouseMove) {
                    captureMoveAccum += (abs(dx) + abs(dy)).toInt()
                    if (captureMoveAccum >= 18) {
                        nextInputCaptureListener = null
                        captureMoveAccum = 0
                        listener(KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move")
                    }
                } else {
                    val snap = customCursorEngine.applyDelta(dx, dy)
                    customCursorListener?.invoke(snap)
                }
                return
            }
            if (!isGameInForeground) return
            if (isViewAimTriggeredNow()) {
                viewAimEngine.accumulateDelta(dx, dy)
                flushMouseLookIfReady()
            } else {
                val snap = customCursorEngine.applyDelta(dx, dy)
                customCursorListener?.invoke(snap)
            }
        }
    }

    fun onDirectKeyEvent(
        keyCode: Int,
        isDown: Boolean,
        deviceId: String = KeyboardStateManager.DEFAULT_DEVICE_ID
    ) {
        synchronized(evdevLock) {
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
                "EV_KEY" -> if (isEvKeyDown(evVal)) {
                    val code = EvdevKeyMap.keyCodeFromEvdevName(evCode) ?: return
                    nextInputCaptureListener = null
                    captureMoveAccum = 0
                    captureCb(code, KeyLabelMapper.labelForKeyCode(code))
                } else if (isEvKeyUp(evVal)) {
                    val code = EvdevKeyMap.keyCodeFromEvdevName(evCode)
                    if (code == KeyLabelMapper.CODE_MOUSE_LEFT) {
                        val snap = customCursorEngine.snapshot()
                        commandScope.launch {
                            dispatcher.pointerUp(InputDispatcher.OWNER_CURSOR_CLICK, snap.xPx, snap.yPx)
                        }
                    }
                }
                "EV_REL" -> {
                    val raw = parseEvdevValue(evVal) ?: return
                    when (evCode) {
                        "REL_WHEEL", "REL_WHEEL_HI_RES" -> if (raw != 0) {
                            val code = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                            nextInputCaptureListener = null
                            captureMoveAccum = 0
                            captureCb(code, KeyLabelMapper.labelForKeyCode(code))
                        }
                        "REL_X", "REL_Y" -> {
                            if (captureAllowMouseMove) {
                                captureMoveAccum += abs(raw)
                                if (captureMoveAccum >= 18) {
                                    nextInputCaptureListener = null
                                    captureMoveAccum = 0
                                    captureCb(KeyLabelMapper.CODE_MOUSE_MOVE, "Mouse-Move")
                                }
                            } else {
                                val dx = if (evCode == "REL_X") raw.toFloat() else 0f
                                val dy = if (evCode == "REL_Y") raw.toFloat() else 0f
                                val snap = customCursorEngine.applyDelta(dx, dy)
                                customCursorListener?.invoke(snap)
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
                // Explicitly ignore kernel key-repeat events (REPEAT / 00000002 / 2)
                val isDown = isEvKeyDown(evVal)
                val isUp = isEvKeyUp(evVal)
                if (!isDown && !isUp) return
                recordEvent("$evCode ${if (isDown) "DOWN" else "UP"}")
                if (isDown) handleKeyDown(androidCode, devicePath) else handleKeyUp(androidCode, devicePath)
            }
            "EV_REL" -> {
                mouseDevicePaths.add(devicePath)
                if (preferredMousePath != null && devicePath != preferredMousePath) return
                val raw = parseEvdevValue(evVal) ?: return
                when (evCode) {
                    "REL_X" -> {
                        handleRelativeMouseDelta(raw.toFloat(), 0f)
                    }
                    "REL_Y" -> {
                        handleRelativeMouseDelta(0f, raw.toFloat())
                    }
                    "REL_WHEEL", "REL_WHEEL_HI_RES" -> if (raw != 0) {
                        val scrollCode = if (raw > 0) KeyLabelMapper.CODE_SCROLL_UP else KeyLabelMapper.CODE_SCROLL_DOWN
                        recordEvent("WHEEL ${if (raw > 0) "UP" else "DOWN"}")
                        handleKeyDown(scrollCode, devicePath)
                        handleKeyUp(scrollCode, devicePath)
                    }
                }
            }
            "EV_ABS" -> {
                // Support virtualized/tablet/OTG mice that report ABS_X / ABS_Y instead of EV_REL.
                if (evCode != "ABS_X" && evCode != "ABS_Y") return
                if (preferredMousePath != null && devicePath != preferredMousePath) return
                val absVal = parseEvdevValue(evVal) ?: return
                mouseDevicePaths.add(devicePath)
                if (evCode == "ABS_X") {
                    val prev = lastAbsXByDevice.put(devicePath, absVal)
                    if (prev != null) {
                        val dx = (absVal - prev).coerceIn(-250, 250)
                        if (dx != 0) handleRelativeMouseDelta(dx.toFloat(), 0f)
                    }
                } else {
                    val prev = lastAbsYByDevice.put(devicePath, absVal)
                    if (prev != null) {
                        val dy = (absVal - prev).coerceIn(-250, 250)
                        if (dy != 0) handleRelativeMouseDelta(0f, dy.toFloat())
                    }
                }
            }
            "EV_SYN" -> {
                when (evCode) {
                    "SYN_DROPPED" -> handleSynDropped(devicePath)
                    "SYN_REPORT" -> if (viewAimEngine.hasPendingDelta()) {
                        flushMouseLookIfReady()
                    }
                }
            }
        }
    }

    private fun isEvKeyDown(rawVal: String): Boolean =
        rawVal == "DOWN" || rawVal == "1" || rawVal == "00000001"

    private fun isEvKeyUp(rawVal: String): Boolean =
        rawVal == "UP" || rawVal == "0" || rawVal == "00000000"

    private fun parseEvdevValue(rawText: String): Int? {
        return runCatching { rawText.toLong(16).toInt() }.getOrNull()
            ?: rawText.toIntOrNull()
    }

    private fun handleRelativeMouseDelta(dx: Float, dy: Float) {
        if (isViewAimTriggeredNow()) {
            viewAimEngine.accumulateDelta(dx, dy)
            // Always invoke flushMouseLookIfReady() so either it flushes immediately or schedules the trailing timer.
            flushMouseLookIfReady()
        } else {
            val snap = customCursorEngine.applyDelta(dx, dy)
            customCursorListener?.invoke(snap)
            if (dispatcher.slotAllocator.get(InputDispatcher.OWNER_CURSOR_CLICK) != null) {
                commandScope.launch {
                    if (!isGameInForeground) return@launch
                    dispatcher.pointerMove(InputDispatcher.OWNER_CURSOR_CLICK, snap.xPx, snap.yPx)
                }
            }
        }
    }

    /**
     * Checks whether mouse movement should drive FPS View camera right now.
     * Supports default continuous Mouse-Move in VIEW_LOCKED mode as well as
     * manually captured button/key bindings (hold that button/key to steer View
     * while keeping WASD on Slot 0 completely uninterrupted).
     * Automatically guards legacy nodes where the mode-toggle hotkey was mistakenly
     * copied into inputBindingCode/inputBindingLabel.
     */
    private fun isViewAimTriggeredNow(): Boolean {
        if (isEditOverlayActive) return false
        if (fireViewActive) return true
        if (!mouseModeMachine.isViewAimActive) return false
        val cfg = activeViewConfig() ?: return true
        val bindCode = cfg.inputBindingCode
        val bindLabel = cfg.inputBindingLabel
        val toggleLabel = activeViewNode()?.switchMouseHotkey.orEmpty()
        val isUnboundOrLegacyToggle = bindCode == 0 ||
            bindCode == KeyLabelMapper.CODE_MOUSE_MOVE ||
            bindCode == modeToggleKeyCode ||
            (toggleLabel.isNotBlank() && bindLabel.equals(toggleLabel, ignoreCase = true))
        return if (isUnboundOrLegacyToggle) true else viewHoldKeyActive
    }

    /**
     * Per-device SYN_DROPPED recovery:
     *   - If a high-polling mouse overflows its evdev ring buffer, ONLY clear pending mouse
     *     deltas and re-anchor Slot 1 (VIEW) — NEVER interrupt or release held WASD keys on Slot 0!
     *   - If a keyboard overflows, release ONLY keys owned by that specific device path.
     */
    private fun handleSynDropped(devicePath: String? = null) {
        val isMouseRelated = devicePath != null &&
            (mouseDevicePaths.contains(devicePath) || (preferredMousePath != null && devicePath == preferredMousePath))
        val isMouseOnlyDrop = isMouseRelated &&
            (!keyboardState.hasKeysForDevice(devicePath) || mouseModeMachine.isViewAimActive)

        if (isMouseOnlyDrop) {
            val keepFiring = synchronized(lookFlushLock) {
                viewMoveSeq.incrementAndGet()
                viewIdleJob?.cancel()
                viewTrailingFlushJob?.cancel()
                viewAimEngine.clearPendingDeltas()
                if (!fireViewActive) {
                    viewAimEngine.resetAnchor()
                }
                fireViewActive
            }
            commandScope.launch {
                if (keepFiring && isGameInForeground) {
                    if (dispatcher.slotAllocator.get(InputDispatcher.OWNER_FIRE_VIEW) == null) {
                        val (fx, fy) = viewAimEngine.defaultAnchor()
                        dispatcher.switchViewToFireView(fx, fy)
                    }
                } else {
                    dispatcher.releaseFireView()
                    dispatcher.releaseViewPointer()
                }
            }
            updateDiagnostics {
                it.copy(
                    synDroppedCount = it.synDroppedCount + 1,
                    activeSlots = dispatcher.activeSlotCount(),
                    heldKeyCount = keyboardState.heldCount(),
                    lastRawEvent = "SYN_DROPPED on mouse ($devicePath) — WASD preserved"
                )
            }
            return
        }

        val (clearedKeys, updatedVec) = if (devicePath != null && keyboardState.hasKeysForDevice(devicePath)) {
            keyboardState.onDeviceDisconnected(devicePath)
        } else {
            keyboardState.onSynDropped()
        }
        clearedKeys.forEach { releaseMappingsForKeyCode(it) }
        applyJoystickVector(updatedVec)
        if (devicePath == null || mouseDevicePaths.contains(devicePath)) {
            viewMoveSeq.incrementAndGet()
            viewIdleJob?.cancel()
            viewAimEngine.clearPendingDeltas()
            commandScope.launch {
                dispatcher.releaseViewPointer()
            }
            viewAimEngine.resetAnchor()
        }
        updateDiagnostics {
            it.copy(
                synDroppedCount = it.synDroppedCount + 1,
                activeSlots = dispatcher.activeSlotCount(),
                heldKeyCount = keyboardState.heldCount(),
                lastRawEvent = "SYN_DROPPED recovered (${clearedKeys.size} keys reset)"
            )
        }
    }

    private fun activeFpsViewNode(): KeyNode? =
        nodes.firstOrNull { it.enabled && it.componentType == ComponentType.FPS_VIEW }

    private fun activeFireViewNode(): KeyNode? =
        nodes.firstOrNull { it.enabled && it.componentType == ComponentType.FIRE_VIEW }

    private fun activeViewNode(): KeyNode? =
        activeFpsViewNode() ?: activeFireViewNode()

    private fun safeViewAnchorAvoidingFire(fireX: Float, fireY: Float): Pair<Float, Float> {
        val candidateX = 0.72f
        val candidateY = 0.44f
        val dx = candidateX - fireX
        val dy = candidateY - fireY
        return if ((dx * dx + dy * dy) < 0.015f) {
            val altY = if (fireY > 0.48f) 0.28f else 0.72f
            candidateX to altY
        } else {
            candidateX to candidateY
        }
    }

    private fun activeViewConfig(): FpsViewConfig? {
        val fpsNode = activeFpsViewNode()
        if (fpsNode != null) {
            return fpsNode.resolveControlConfig() as? FpsViewConfig
        }
        val fvNode = activeFireViewNode() ?: return null
        val fv = (fvNode.resolveControlConfig() as? FireViewConfig) ?: return null
        val (safeAnchorX, safeAnchorY) = safeViewAnchorAvoidingFire(fv.xRatio, fv.yRatio)
        return FpsViewConfig(
            sensitivityX = fv.sensitivityX,
            sensitivityY = fv.sensitivityY,
            invertX = fv.invertX,
            invertY = fv.invertY,
            mouseAcceleration = fv.mouseAcceleration,
            counterAcceleration = fv.counterAcceleration,
            smoothAimCurve = fv.smoothAimCurve,
            cameraSpeed = fv.cameraSpeed,
            preventViewFreeze = fv.preventViewFreeze,
            onlyReleaseAtEdge = fv.onlyReleaseAtEdge,
            customViewFrame = false,
            anchorXRatio = safeAnchorX,
            anchorYRatio = safeAnchorY,
            inputBindingCode = fv.viewInputCode,
            inputBindingLabel = fv.viewInputLabel,
            switchMouseHotkey = fv.switchMouseHotkey,
            resetViewHotkey = fv.resetViewHotkey,
            switchSensitivityHotkey = fv.switchSensitivityHotkey,
            switchSensitivityMode = fv.switchSensitivityMode,
            switchedSensitivityX = fv.switchedSensitivityX,
            switchedSensitivityY = fv.switchedSensitivityY,
            hidePointerInViewMode = fv.hidePointerInViewMode,
            mouseDisplayPosition = fv.mouseDisplayPosition
        )
    }

    private fun activeMovementNode(): KeyNode? =
        nodes.firstOrNull { it.enabled && it.componentType == ComponentType.JOYSTICK }

    private fun activeJoystickNode(): KeyNode? = activeMovementNode()

    private fun findFireViewNodeForKey(keyCode: Int, label: String): KeyNode? =
        nodes.firstOrNull { node ->
            if (!node.enabled || node.componentType != ComponentType.FIRE_VIEW) return@firstOrNull false
            val cfg = node.resolveControlConfig() as? FireViewConfig
            val targetCode = cfg?.hotkeyCode ?: node.hotkeyCode
            val targetLabel = cfg?.hotkeyLabel ?: node.hotkeyLabel
            (targetCode != 0 && targetCode == keyCode) ||
                (targetLabel.isNotBlank() && targetLabel.equals(label, ignoreCase = true))
        }

    private fun clearFireViewStateLocked() {
        synchronized(lookFlushLock) {
            fireViewSeq.incrementAndGet()
            fireViewActive = false
            fireViewTriggerCode = 0
            fireViewTriggerLabel = ""
            fireViewOwnerNode = null
            viewAimEngine.endFireViewHandoff()
        }
    }

    private fun activateFireView(node: KeyNode, triggerCode: Int, triggerLabel: String) {
        val cfg = (node.resolveControlConfig() as? FireViewConfig)
            ?: FireViewConfig(
                hotkeyCode = triggerCode,
                hotkeyLabel = triggerLabel,
                xRatio = node.xRatio,
                yRatio = node.yRatio
            )
        val seq = fireViewSeq.incrementAndGet()
        fireViewTriggerCode = triggerCode
        fireViewTriggerLabel = triggerLabel
        fireViewOwnerNode = node
        if (node.resetJoystick) {
            dispatcher.resetJoystick()
        }
        recordEvent("FIRE_VIEW DOWN ($triggerLabel)")

        val hasSeparateView = activeFpsViewNode() != null
        val effectiveUseViewSens = cfg.useViewSensitivity && hasSeparateView
        val delayMs = cfg.pressDelayMs.coerceIn(0, 500).toLong()

        val engageNow = {
            val (fireX, fireY) = synchronized(lookFlushLock) {
                viewIdleJob?.cancel()
                viewTrailingFlushJob?.cancel()
                viewMoveSeq.incrementAndGet()
                fireViewActive = true
                viewAimEngine.beginFireViewHandoff(
                    fireXRatio = cfg.xRatio,
                    fireYRatio = cfg.yRatio,
                    useViewSensitivity = effectiveUseViewSens,
                    sensitivityX = cfg.sensitivityX,
                    sensitivityY = cfg.sensitivityY,
                    invertX = cfg.invertX,
                    invertY = cfg.invertY,
                    cameraSpeed = cfg.cameraSpeed,
                    smoothAimCurve = cfg.smoothAimCurve,
                    keepFiringAtEdge = cfg.keepFiringAtEdge,
                    customDragBounds = cfg.customDragBounds,
                    boundsLeft = cfg.boundsLeft,
                    boundsTop = cfg.boundsTop,
                    boundsRight = cfg.boundsRight,
                    boundsBottom = cfg.boundsBottom
                )
            }
            commandScope.launch {
                if (!isGameInForeground || !fireViewActive) return@launch
                if (dispatcher.switchViewToFireView(fireX, fireY) { recordInjection() }) {
                    if (viewAimEngine.hasPendingDelta()) {
                        flushMouseLookIfReady()
                    }
                }
            }
        }

        if (delayMs <= 0L) {
            engageNow()
        } else {
            scope.launch {
                delay(delayMs)
                if (fireViewSeq.get() != seq || !isGameInForeground) return@launch
                engageNow()
            }
        }
    }

    private fun deactivateFireView(resumeView: Boolean) {
        val seq = fireViewSeq.incrementAndGet()
        val prevCfg = fireViewOwnerNode?.resolveControlConfig() as? FireViewConfig
        val prevLabel = fireViewTriggerLabel
        val releaseDelay = if (resumeView && fireViewActive) {
            (prevCfg?.releaseDelayMs ?: 0).coerceIn(0, 500).toLong()
        } else {
            0L
        }

        if (!fireViewActive && releaseDelay <= 0L) {
            fireViewTriggerCode = 0
            fireViewTriggerLabel = ""
            fireViewOwnerNode = null
            return
        }

        val finishRelease = {
            synchronized(lookFlushLock) {
                fireViewActive = false
                fireViewTriggerCode = 0
                fireViewTriggerLabel = ""
                fireViewOwnerNode = null

                viewIdleJob?.cancel()
                viewMoveSeq.incrementAndGet()

                // Restore the View anchor WITHOUT dropping accumulated mouse deltas or smoothing momentum.
                viewAimEngine.endFireViewHandoff()
                if (!resumeView) {
                    viewAimEngine.clearPendingDeltas()
                    viewAimEngine.resetAnchor()
                }
            }
            recordEvent("FIRE_VIEW UP ($prevLabel)")

            commandScope.launch {
                if (!fireViewActive) {
                    dispatcher.releaseFireView()
                    if (resumeView && isGameInForeground && isViewAimTriggeredNow() && viewAimEngine.hasPendingDelta()) {
                        flushMouseLookIfReady()
                    }
                }
            }
        }

        if (releaseDelay <= 0L) {
            finishRelease()
        } else {
            scope.launch {
                delay(releaseDelay)
                if (fireViewSeq.get() != seq) return@launch
                finishRelease()
            }
        }
    }

    private fun ownerKeyForNode(idx: Int, node: KeyNode): String =
        if (node.id != 0L) "node_${node.id}" else "idx_$idx"

    private fun handleKeyDown(keyCode: Int, deviceId: String) {
        if (!isGameInForeground) return

        // While the in-game Edit Mapping Overlay is open, route ONLY left clicks/drags through
        // the native custom cursor so the player can interact with UI, drag/hold buttons, and save.
        if (isEditOverlayActive) {
            if (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT) {
                val snap = customCursorEngine.snapshot()
                commandScope.launch {
                    if (!isGameInForeground) return@launch
                    if (dispatcher.pointerDown(
                            InputDispatcher.OWNER_CURSOR_CLICK,
                            PointerScope.GAME_ACTION,
                            snap.xPx,
                            snap.yPx
                        )
                    ) {
                        recordInjection()
                    }
                }
            }
            return
        }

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

        // Reset View Anchor hotkey (ignored while actively firing with Fire + View)
        val resetViewLabel = viewNode?.resetViewHotkey?.takeIf { it.isNotBlank() }
        if (!fireViewActive && resetViewLabel != null && resetViewLabel.equals(pressedLabel, ignoreCase = true)) {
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

        // Manually captured View hold button/key (supports both FPS View and Fire + View's Camera View binding)
        val viewCfg = activeViewConfig()
        val viewBindCode = viewCfg?.inputBindingCode ?: KeyLabelMapper.CODE_MOUSE_MOVE
        val viewBindLabel = viewCfg?.inputBindingLabel.orEmpty()
        val fvCfgDown = activeFireViewNode()?.resolveControlConfig() as? FireViewConfig
        val fvViewCodeDown = fvCfgDown?.viewInputCode ?: KeyLabelMapper.CODE_MOUSE_MOVE
        val fvViewLabelDown = fvCfgDown?.viewInputLabel.orEmpty()
        val matchesViewBind = viewBindCode != 0 && viewBindCode != KeyLabelMapper.CODE_MOUSE_MOVE &&
            (keyCode == viewBindCode || (viewBindLabel.isNotBlank() && viewBindLabel.equals(pressedLabel, ignoreCase = true)))
        val matchesFvViewBind = fvViewCodeDown != 0 && fvViewCodeDown != KeyLabelMapper.CODE_MOUSE_MOVE &&
            (keyCode == fvViewCodeDown || (fvViewLabelDown.isNotBlank() && fvViewLabelDown.equals(pressedLabel, ignoreCase = true)))
        if (matchesViewBind || matchesFvViewBind) {
            viewHoldKeyActive = true
            recordEvent("VIEW_INPUT DOWN ($pressedLabel)")
        }

        // WASD Joystick movement
        if (keyChange.isWasd && activeJoystickNode() != null) {
            applyJoystickVector(keyChange.joystickVector)
            return
        }

        // In visible cursor / mouse pick mode, route left click through KeyForge's custom cursor
        // whenever our custom cursor is active (especially when the OS cursor is hidden).
        if (mouseModeMachine.mode != MouseControlMode.VIEW_LOCKED &&
            (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT || keyCode == KeyLabelMapper.CODE_MOUSE_RIGHT)
        ) {
            if (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT) {
                val snap = customCursorEngine.snapshot()
                if (snap.shouldShowCustomCursor) {
                    commandScope.launch {
                        if (!isGameInForeground) return@launch
                        if (dispatcher.pointerDown(
                                InputDispatcher.OWNER_CURSOR_CLICK,
                                PointerScope.GAME_ACTION,
                                snap.xPx,
                                snap.yPx
                            )
                        ) {
                            recordInjection()
                        }
                    }
                }
            }
            return
        }

        // Fire + View dual-action button: holds fire at its placed position AND smoothly takes over
        // camera control on Slot 1 while pausing the separate VIEW pointer.
        val allowFireViewTrigger = mouseModeMachine.mode == MouseControlMode.VIEW_LOCKED ||
            keyCode != KeyLabelMapper.CODE_MOUSE_LEFT
        if (allowFireViewTrigger) {
            val fireViewNode = findFireViewNodeForKey(keyCode, pressedLabel)
            if (fireViewNode != null) {
                activateFireView(fireViewNode, keyCode, pressedLabel)
                updateDiagnostics {
                    it.copy(activeSlots = dispatcher.activeSlotCount(), heldKeyCount = keyboardState.heldCount())
                }
                return
            }
        }

        nodes.forEachIndexed { idx, node ->
            if (!node.enabled) return@forEachIndexed
            if (node.componentType == ComponentType.JOYSTICK ||
                node.componentType == ComponentType.FPS_VIEW ||
                node.componentType == ComponentType.FIRE_VIEW
            ) {
                return@forEachIndexed
            }
            val labelMatches = node.hotkeyLabel.equals(pressedLabel, ignoreCase = true)
            val codeMatches = node.hotkeyCode != 0 && node.hotkeyCode == keyCode
            if (!codeMatches && !labelMatches) return@forEachIndexed

            val ownerKey = ownerKeyForNode(idx, node)
            if (node.componentType == ComponentType.AIM_SCOPE) {
                isScopeSwitched = true
            }
            if (node.resetViewFinger && !fireViewActive) {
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
            val cfg = node.resolveControlConfig()

            when (cfg) {
                is MousePickConfig -> {
                    when (cfg.activationBehavior) {
                        MousePickActivation.HOLD_CURSOR -> setMouseMode(MouseControlMode.MOUSE_PICK)
                        MousePickActivation.TOGGLE_MODE -> toggleMousePickMode()
                    }
                }
                is AimScopeConfig -> {
                    val active = if (cfg.mode == AimScopeMode.TOGGLE) {
                        keyboardState.toggleLatch(ownerKey)
                    } else true
                    if (active) {
                        if (cfg.switchFpsSensitivity) {
                            isScopeSwitched = true
                            activeScopedOverrideX = cfg.scopedSensitivityX
                            activeScopedOverrideY = cfg.scopedSensitivityY
                        }
                        runAfterDelay(cfg.pressDelayMs.toLong()) {
                            if (!isGameInForeground) return@runAfterDelay
                            if (dispatcher.pointerDown(ownerKey, PointerScope.GAME_ACTION, xPx.toFloat(), yPx.toFloat())) {
                                recordInjection()
                            }
                        }
                    } else {
                        isScopeSwitched = false
                        activeScopedOverrideX = null
                        activeScopedOverrideY = null
                        runAfterDelay(cfg.releaseDelayMs.toLong()) {
                            dispatcher.pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                            if (cfg.resetViewFingerOnExit) {
                                dispatcher.releaseViewPointer()
                                viewAimEngine.resetAnchor()
                            }
                        }
                    }
                }
                is TapConfig -> {
                    when (cfg.tapBehavior) {
                        TouchBehaviorType.COOLDOWN_06 -> {
                            var allowedNow = false
                            synchronized(lastCooldownTriggerMsByOwner) {
                                val now = clockMs()
                                val prev = lastCooldownTriggerMsByOwner[ownerKey]
                                if (prev == null || (now - prev) >= COOLDOWN_06_MS) {
                                    lastCooldownTriggerMsByOwner[ownerKey] = now
                                    allowedNow = true
                                }
                            }
                            if (allowedNow) {
                                runAfterDelay(cfg.pressDelayMs.toLong()) {
                                    if (!isGameInForeground) return@runAfterDelay
                                    if (dispatcher.dispatchTap(ownerKey, xPx, yPx, holdMs = cfg.releaseDelayMs.toLong())) {
                                        recordInjection()
                                    }
                                }
                            }
                        }
                        TouchBehaviorType.UP_TRIGGER -> Unit
                        else -> {
                            runAfterDelay(cfg.pressDelayMs.toLong()) {
                                if (!isGameInForeground) return@runAfterDelay
                                if (dispatcher.dispatchTap(ownerKey, xPx, yPx, holdMs = cfg.releaseDelayMs.toLong())) {
                                    recordInjection()
                                }
                            }
                        }
                    }
                }
                is HoldConfig -> {
                    val shouldPressDown = if (cfg.holdBehavior == HoldBehavior.TOGGLE_LATCH ||
                        cfg.releaseBehavior == ReleaseBehavior.SECOND_PRESS_RELEASE
                    ) {
                        keyboardState.toggleLatch(ownerKey)
                    } else true
                    if (shouldPressDown) {
                        runAfterDelay(cfg.pressDelayMs.toLong()) {
                            if (!isGameInForeground) return@runAfterDelay
                            if (dispatcher.pointerDown(ownerKey, PointerScope.GAME_ACTION, xPx.toFloat(), yPx.toFloat())) {
                                recordInjection()
                            }
                        }
                    } else {
                        runAfterDelay(cfg.releaseDelayMs.toLong()) {
                            dispatcher.pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                        }
                    }
                }
                is RepeatedTapConfig -> {
                    if (!isGameInForeground) return@forEachIndexed
                    val maxDur = if (cfg.activationMode == RepeatActivationMode.WHILE_HELD) 0 else cfg.maxDurationMs
                    dispatcher.startLoopTap(
                        ownerKey = ownerKey,
                        xPx = xPx,
                        yPx = yPx,
                        intervalMs = cfg.repeatIntervalMs,
                        tapDurationMs = cfg.tapDurationMs,
                        maxDurationMs = maxDur,
                        onInjection = { recordInjection() }
                    )
                }
                is com.example.data.model.SwipeConfig -> {
                    if (!isGameInForeground) return@forEachIndexed
                    val sx = (cfg.startXRatio.coerceIn(0.01f, 0.99f) * screenWidth).toInt()
                    val sy = (cfg.startYRatio.coerceIn(0.01f, 0.99f) * screenHeight).toInt()
                    val scaledEx = cfg.startXRatio + (cfg.endXRatio - cfg.startXRatio) * cfg.sensitivity.coerceIn(0.25f, 3.0f)
                    val scaledEy = cfg.startYRatio + (cfg.endYRatio - cfg.startYRatio) * cfg.sensitivity.coerceIn(0.25f, 3.0f)
                    val ex = (scaledEx.coerceIn(0.01f, 0.99f) * screenWidth).toInt()
                    val ey = (scaledEy.coerceIn(0.01f, 0.99f) * screenHeight).toInt()
                    val effectiveDurMs = (cfg.durationMs / cfg.speedMultiplier.coerceIn(0.25f, 4.0f))
                        .toInt()
                        .coerceIn(16, 2000)
                    dispatcher.dispatchSwipe(ownerKey, sx, sy, ex, ey, effectiveDurMs) {
                        recordInjection()
                    }
                }
                is com.example.data.model.MacroConfig -> {
                    if (!isGameInForeground) return@forEachIndexed
                    dispatcher.executeMacro(ownerKey, cfg.stepsJson, screenWidth, screenHeight) {
                        recordInjection()
                    }
                }
                else -> Unit
            }
        }
        updateDiagnostics {
            it.copy(activeSlots = dispatcher.activeSlotCount(), heldKeyCount = keyboardState.heldCount())
        }
    }

    private fun handleKeyUp(keyCode: Int, deviceId: String) {
        if (isEditOverlayActive) {
            keyboardState.onKeyUp(keyCode, deviceId)
            if (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT) {
                val snap = customCursorEngine.snapshot()
                commandScope.launch {
                    dispatcher.pointerUp(InputDispatcher.OWNER_CURSOR_CLICK, snap.xPx, snap.yPx)
                }
            }
            return
        }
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

        val viewCfgUp = activeViewConfig()
        val viewBindCodeUp = viewCfgUp?.inputBindingCode ?: KeyLabelMapper.CODE_MOUSE_MOVE
        val viewBindLabelUp = viewCfgUp?.inputBindingLabel.orEmpty()
        val fvCfgUp = activeFireViewNode()?.resolveControlConfig() as? FireViewConfig
        val fvViewCodeUp = fvCfgUp?.viewInputCode ?: KeyLabelMapper.CODE_MOUSE_MOVE
        val fvViewLabelUp = fvCfgUp?.viewInputLabel.orEmpty()
        val matchesViewBindUp = viewBindCodeUp != 0 && viewBindCodeUp != KeyLabelMapper.CODE_MOUSE_MOVE &&
            (keyCode == viewBindCodeUp || (viewBindLabelUp.isNotBlank() && viewBindLabelUp.equals(upLabel, ignoreCase = true)))
        val matchesFvViewBindUp = fvViewCodeUp != 0 && fvViewCodeUp != KeyLabelMapper.CODE_MOUSE_MOVE &&
            (keyCode == fvViewCodeUp || (fvViewLabelUp.isNotBlank() && fvViewLabelUp.equals(upLabel, ignoreCase = true)))
        if (matchesViewBindUp || matchesFvViewBindUp) {
            viewHoldKeyActive = false
            if (!fireViewActive) {
                viewMoveSeq.incrementAndGet()
                viewIdleJob?.cancel()
                viewAimEngine.clearPendingDeltas()
                commandScope.launch {
                    dispatcher.releaseViewPointer()
                }
                viewAimEngine.resetAnchor()
            }
            recordEvent("VIEW_INPUT UP ($upLabel)")
        }

        if (keyChange.isWasd && activeJoystickNode() != null) {
            applyJoystickVector(keyChange.joystickVector)
            return
        }

        val wasFireViewTrigger = (fireViewActive || fireViewOwnerNode != null) && (
            (fireViewTriggerCode != 0 && keyCode == fireViewTriggerCode) ||
                (fireViewTriggerLabel.isNotBlank() && fireViewTriggerLabel.equals(upLabel, ignoreCase = true))
            )
        if (wasFireViewTrigger) {
            deactivateFireView(resumeView = isGameInForeground && mouseModeMachine.isViewAimActive)
            updateDiagnostics {
                it.copy(activeSlots = dispatcher.activeSlotCount(), heldKeyCount = keyboardState.heldCount())
            }
            return
        }

        if (keyCode == KeyLabelMapper.CODE_MOUSE_LEFT) {
            val snap = customCursorEngine.snapshot()
            commandScope.launch {
                dispatcher.pointerUp(InputDispatcher.OWNER_CURSOR_CLICK, snap.xPx, snap.yPx)
            }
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
            val cfg = node.resolveControlConfig()

            when (cfg) {
                is MousePickConfig -> {
                    if (cfg.activationBehavior == MousePickActivation.HOLD_CURSOR) {
                        setMouseMode(MouseControlMode.VIEW_LOCKED)
                    }
                }
                is AimScopeConfig -> {
                    if (cfg.mode == AimScopeMode.HOLD) {
                        isScopeSwitched = false
                        activeScopedOverrideX = null
                        activeScopedOverrideY = null
                        runAfterDelay(cfg.releaseDelayMs.toLong()) {
                            dispatcher.pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                            if (cfg.resetViewFingerOnExit) {
                                dispatcher.releaseViewPointer()
                                viewAimEngine.resetAnchor()
                            }
                        }
                    }
                }
                is HoldConfig -> {
                    if (cfg.holdBehavior == HoldBehavior.HOLD_WHILE_PRESSED &&
                        cfg.releaseBehavior == ReleaseBehavior.RELEASE_ON_UP
                    ) {
                        runAfterDelay(cfg.releaseDelayMs.toLong()) {
                            dispatcher.pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                        }
                    }
                }
                is RepeatedTapConfig -> {
                    if (cfg.activationMode == RepeatActivationMode.WHILE_HELD) {
                        if (cfg.cancelBehavior == RepeatCancelBehavior.IMMEDIATE_STOP) {
                            dispatcher.stopLoopTap(ownerKey)
                        } else {
                            commandScope.launch {
                                delay(cfg.tapDurationMs.coerceIn(10, 120).toLong())
                                dispatcher.stopLoopTap(ownerKey)
                            }
                        }
                    }
                }
                is TapConfig -> {
                    if (cfg.tapBehavior == TouchBehaviorType.UP_TRIGGER || cfg.tapBehavior == TouchBehaviorType.DOWN_UP_TAP) {
                        commandScope.launch {
                            if (dispatcher.dispatchTap(ownerKey, xPx, yPx, holdMs = cfg.releaseDelayMs.toLong())) {
                                recordInjection()
                            }
                        }
                    }
                }
                else -> Unit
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
        val cfg = activeMovementConfig ?: (joy.resolveControlConfig() as? MovementConfig)
        val centerXRatio = (cfg?.centerXRatio ?: joy.xRatio).coerceIn(0.06f, 0.45f)
        val centerYRatio = (cfg?.centerYRatio ?: joy.yRatio).coerceIn(0.20f, 0.90f)
        val cx = centerXRatio * screenWidth
        val cy = centerYRatio * screenHeight
        val densityScale = if (screenDensity > 0.5f) screenDensity else (screenWidth / 800f).coerceIn(1.5f, 4.0f)
        val radiusDp = (cfg?.radiusDp ?: joy.radiusDp).coerceIn(24f, 76f)
        val sens = (cfg?.movementSensitivity ?: 1.0f).coerceIn(0.25f, 2.0f)
        val throwPx = (radiusDp * densityScale * 1.15f * sens).coerceIn(72f, 420f)
        val tx = (cx + vec.unitX * throwPx).coerceIn(12f, screenWidth * 0.49f)
        val ty = (cy + vec.unitY * throwPx).coerceIn(12f, screenHeight - 12f)

        commandScope.launch {
            if (!isGameInForeground) return@launch
            dispatcher.updateJoystickVector(cx, cy, tx, ty, active = true) { recordInjection() }
        }
    }

    private fun flushMouseLookIfReady() {
        val stepToSend: ViewStepResult
        val viewNode: KeyNode?
        val seq: Long
        val useFireView: Boolean
        synchronized(lookFlushLock) {
            if (!isGameInForeground || !isViewAimTriggeredNow()) return
            val now = clockMs()
            val minIntervalMs = if (highPollingMode) 4L else 8L
            val elapsed = now - lastLookFlushMs
            if (elapsed < minIntervalMs || viewDispatchInFlight.get()) {
                // Coalesce high-frequency mouse bursts into a single trailing flush so
                // queued camera moves NEVER starve WASD or button presses on commandScope.
                if (viewTrailingFlushJob?.isActive != true) {
                    val waitMs = (minIntervalMs - elapsed).coerceIn(1L, 12L)
                    viewTrailingFlushJob = scope.launch {
                        delay(waitMs)
                        if (viewAimEngine.hasPendingDelta()) {
                            flushMouseLookIfReady()
                        }
                    }
                }
                return
            }
            viewTrailingFlushJob?.cancel()
            viewTrailingFlushJob = null

            useFireView = fireViewActive
            viewNode = activeViewNode()
            val step = viewAimEngine.consumeStep(
                sensitivitySwitched = isScopeSwitched,
                overrideSensX = if (isScopeSwitched) activeScopedOverrideX else null,
                overrideSensY = if (isScopeSwitched) activeScopedOverrideY else null,
                nowMs = now
            ) ?: return
            lastLookFlushMs = now
            seq = viewMoveSeq.incrementAndGet()
            viewDispatchInFlight.set(true)
            stepToSend = step
        }

        mouseModeMachine.updateLastHiddenCursor(
            stepToSend.endX / screenWidth.toFloat(),
            stepToSend.endY / screenHeight.toFloat()
        )

        commandScope.launch {
            try {
                if (!isGameInForeground) return@launch
                if (useFireView) {
                    // Guard against stale queued fire-drag steps firing after release.
                    if (!fireViewActive) return@launch
                    dispatcher.updateFireViewDelta(
                        anchorX = stepToSend.anchorX,
                        anchorY = stepToSend.anchorY,
                        endX = stepToSend.endX,
                        endY = stepToSend.endY,
                        needsReanchor = stepToSend.needsReanchor
                    ) { recordInjection() }
                } else {
                    // Guard against stale queued view steps interrupting an active Fire + View hold.
                    if (fireViewActive) return@launch
                    dispatcher.updateViewDelta(
                        anchorX = stepToSend.anchorX,
                        anchorY = stepToSend.anchorY,
                        endX = stepToSend.endX,
                        endY = stepToSend.endY,
                        needsReanchor = stepToSend.needsReanchor
                    ) { recordInjection() }
                }
            } finally {
                viewDispatchInFlight.set(false)
                if (isGameInForeground && isViewAimTriggeredNow() && viewAimEngine.hasPendingDelta()) {
                    flushMouseLookIfReady()
                }
            }
        }

        viewIdleJob?.cancel()
        // Never idle-lift the firing finger while Fire + View trigger is held down.
        if (!useFireView && viewNode?.onlyReleaseAtEdge != true) {
            val releaseDelay = ((viewNode?.releaseDelayMs ?: 0) + 750).coerceIn(180, 1500).toLong()
            viewIdleJob = scope.launch {
                delay(releaseDelay)
                commandScope.launch {
                    // Only release Slot 1 if no newer mouse movement arrived while waiting;
                    // NEVER touch Slot 0 (WASD) or an active Fire + View hold.
                    if (viewMoveSeq.get() == seq && !fireViewActive) {
                        dispatcher.releaseViewPointer()
                        viewAimEngine.resetAnchor()
                        viewPressDelaySatisfied = false
                    }
                }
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

    private inline fun runAfterDelay(delayMs: Long, crossinline block: () -> Unit) {
        if (delayMs <= 0L) {
            commandScope.launch { block() }
        } else {
            scope.launch {
                delay(delayMs)
                commandScope.launch { block() }
            }
        }
    }

    private inline fun updateDiagnostics(transform: (InputBridgeDiagnostics) -> InputBridgeDiagnostics) {
        _diagnostics.value = transform(_diagnostics.value)
    }

    companion object {
        private const val TAG = "GameInputBridge"
        private const val COOLDOWN_06_MS = 600L
        private val EVDEV_PATH_REGEX = Regex("^/dev/input/event\\d+$")

        fun isValidEvdevPath(path: String?): Boolean =
            path != null && EVDEV_PATH_REGEX.matches(path)
    }
}
