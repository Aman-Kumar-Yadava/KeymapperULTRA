package com.example.engine

import com.example.data.model.ActiveEngineState
import com.example.data.model.MacroStep
import com.example.data.model.MacroStepCodec
import com.example.data.model.SystemCursorState
import com.example.data.model.TouchRippleEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Low-level command transport interface enabling deterministic unit testing
 * of InputDispatcher without requiring a live root/Shizuku daemon.
 */
interface TouchInjectionSink {
    val isReady: Boolean
    val backendLabel: String
    fun start(): Boolean
    fun send(command: String): Boolean
    fun stop()
}

private class DaemonTouchInjectionSink(
    private val privilegeManager: PrivilegeManager,
    private val appApkPath: String,
    private val onDaemonError: (String) -> Unit,
    private val onCursorState: (SystemCursorState, String?) -> Unit,
    private val onPointersReset: () -> Unit = {}
) : TouchInjectionSink {

    private var serverProcess: Process? = null
    private var serverWriter: OutputStreamWriter? = null
    private var stderrReaderThread: Thread? = null

    @Volatile
    override var isReady: Boolean = false
        private set

    @Volatile
    override var backendLabel: String = "Unavailable"
        private set

    @Synchronized
    override fun start(): Boolean {
        if (isReady && isProcessAlive(serverProcess)) return true
        stop()

        val engine = privilegeManager.status.value.activeEngine
        val engineShort = when (engine) {
            ActiveEngineState.ROOT_READY -> "Root"
            ActiveEngineState.SHIZUKU_READY -> "Shizuku"
            else -> {
                backendLabel = "Unavailable"
                return false
            }
        }

        val apkPath = appApkPath.takeIf { it.isNotBlank() }
        val cmd = if (apkPath != null) {
            "CLASSPATH=\"$apkPath\" exec app_process / com.example.engine.TouchInjectorServer"
        } else {
            "APK=\$(pm path com.aistudio.keyforge.mrxqpv | head -n1 | cut -d: -f2); CLASSPATH=\"\$APK\" exec app_process / com.example.engine.TouchInjectorServer"
        }

        val proc = privilegeManager.openPrivilegedStreamProcess(cmd)
        if (proc == null) {
            backendLabel = "MultiTouch Unavailable ($engineShort)"
            onDaemonError("Could not launch TouchInjectorServer via $engineShort.")
            return false
        }

        return runCatching {
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val deadline = System.currentTimeMillis() + 2800L
            var readyLine: String? = null
            while (System.currentTimeMillis() < deadline) {
                if (reader.ready()) {
                    readyLine = reader.readLine()
                    break
                }
                if (!isProcessAlive(proc)) break
                Thread.sleep(15L)
            }

            if (readyLine?.trim() == "READY") {
                serverProcess = proc
                serverWriter = OutputStreamWriter(proc.outputStream)
                isReady = true
                backendLabel = "MultiTouch ($engineShort)"
                startStatusMonitor(reader)
                true
            } else {
                val reason = readyLine?.trim().orEmpty().ifBlank { "daemon exited before READY" }
                runCatching { proc.destroy() }
                isReady = false
                backendLabel = "MultiTouch Unavailable ($engineShort)"
                onDaemonError("Touch daemon failed ($reason).")
                false
            }
        }.getOrElse { err ->
            runCatching { proc.destroy() }
            isReady = false
            backendLabel = "MultiTouch Unavailable ($engineShort)"
            onDaemonError("Touch daemon error: ${err.message ?: "unknown"}.")
            false
        }
    }

    private fun startStatusMonitor(reader: BufferedReader) {
        stderrReaderThread?.interrupt()
        stderrReaderThread = Thread {
            runCatching {
                while (isReady && !Thread.currentThread().isInterrupted) {
                    val line = reader.readLine() ?: break
                    when {
                        line == "ERR:POINTERS_RESET" -> {
                            onPointersReset()
                            onDaemonError("Injector recovered pointer stream cleanly.")
                        }
                        line.startsWith("ERR:") -> {
                            onDaemonError("Injector reported: $line")
                        }
                        line.startsWith("CURSOR:HIDDEN:") -> {
                            val method = line.removePrefix("CURSOR:HIDDEN:")
                            onCursorState(SystemCursorState.HIDDEN_PRIVILEGED, "OS cursor hidden via $method.")
                        }
                        line.startsWith("CURSOR:BLOCKED:") -> {
                            val reason = line.removePrefix("CURSOR:BLOCKED:")
                            onCursorState(SystemCursorState.HIDE_BLOCKED, "OS cursor hide blocked ($reason).")
                        }
                        line.startsWith("CURSOR:VISIBLE") -> {
                            onCursorState(SystemCursorState.VISIBLE, "OS cursor restored.")
                        }
                    }
                }
            }
            if (isReady) {
                isReady = false
                backendLabel = "Daemon Disconnected"
                onDaemonError("MultiTouch daemon stream closed unexpectedly.")
            }
        }.apply {
            isDaemon = true
            name = "kf-touch-monitor"
            start()
        }
    }

    @Synchronized
    override fun send(command: String): Boolean {
        val w = serverWriter
        if (!isReady || w == null) return false
        return runCatching {
            w.write(command)
            w.write("\n")
            w.flush()
            true
        }.getOrElse { err ->
            onDaemonError("Daemon write failed: ${err.message ?: "pipe broken"}.")
            stop()
            false
        }
    }

    @Synchronized
    override fun stop() {
        val w = serverWriter
        val proc = serverProcess
        isReady = false
        serverWriter = null
        serverProcess = null
        stderrReaderThread?.interrupt()
        stderrReaderThread = null
        runCatching {
            w?.write("Q\n")
            w?.flush()
            w?.close()
        }
        runCatching { proc?.destroy() }
    }

    private fun isProcessAlive(proc: Process?): Boolean {
        if (proc == null) return false
        return runCatching {
            proc.exitValue()
            false
        }.getOrDefault(true)
    }
}

/**
 * Persistent collision-free multitouch dispatcher backed by TouchInjectorServer.
 * Guarantees:
 *   - No shell-spawning `input tap` / `input swipe` fallback during live gameplay.
 *   - Collision-safe 10-slot allocation via PointerSlotAllocator.
 *   - Guaranteed pointer-up cleanup on Loop Tap / Macro cancellation, mode switches, and stopAll().
 *   - Zero competing coroutine joystick ramps — ordered immediate DOWN/MOVE/UP delivery.
 */
class InputDispatcher(
    private val privilegeManager: PrivilegeManager,
    appApkPath: String = "",
    private val customSink: TouchInjectionSink? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    companion object {
        const val OWNER_JOYSTICK = "sys_joystick"
        const val OWNER_VIEW = "sys_view"
        const val OWNER_FIRE_VIEW = "sys_fire_view"
        const val OWNER_CURSOR_CLICK = "sys_cursor_click"
        const val OWNER_SWIPE_PREFIX = "swipe_"
        const val OWNER_MACRO_PREFIX = "macro_"
    }

    val slotAllocator = PointerSlotAllocator()
    private val dispatchLock = Any()
    private val activeLoopJobs = ConcurrentHashMap<String, Job>()
    private val latestLoopRunIdByKey = ConcurrentHashMap<String, Long>()
    private val loopRunSeq = AtomicLong(0L)
    private val activeMacroJobs = ConcurrentHashMap<String, Job>()
    private val latestRunIdByKey = ConcurrentHashMap<String, Long>()
    private val macroRunSeq = AtomicLong(0L)
    private val activeTapJobs = ConcurrentHashMap<String, Job>()
    private val latestTapRunIdByKey = ConcurrentHashMap<String, Long>()
    private val tapRunSeq = AtomicLong(0L)

    @Volatile
    private var isInjectionAllowed: Boolean = true

    @Volatile
    private var lastErrorMessage: String? = null

    @Volatile
    private var onRippleListener: ((TouchRippleEvent) -> Unit)? = null

    @Volatile
    private var onErrorListener: ((String) -> Unit)? = null

    @Volatile
    private var onCursorStateListener: ((SystemCursorState, String?) -> Unit)? = null

    @Volatile
    private var onPointersResetListener: (() -> Unit)? = null

    private val sink: TouchInjectionSink = customSink ?: DaemonTouchInjectionSink(
        privilegeManager = privilegeManager,
        appApkPath = appApkPath,
        onDaemonError = { msg ->
            lastErrorMessage = msg
            onErrorListener?.invoke(msg)
        },
        onCursorState = { state, msg ->
            onCursorStateListener?.invoke(state, msg)
        },
        onPointersReset = {
            synchronized(dispatchLock) {
                slotAllocator.releaseAll()
            }
            onPointersResetListener?.invoke()
        }
    )

    val isServerReady: Boolean
        get() = sink.isReady

    val activeBackendLabel: String
        get() = sink.backendLabel

    val lastError: String?
        get() = lastErrorMessage

    val canInjectLive: Boolean
        get() {
            if (customSink != null) return true
            val engine = privilegeManager.status.value.activeEngine
            return engine == ActiveEngineState.ROOT_READY || engine == ActiveEngineState.SHIZUKU_READY
        }

    fun setRippleListener(listener: ((TouchRippleEvent) -> Unit)?) {
        onRippleListener = listener
    }

    fun setErrorListener(listener: ((String) -> Unit)?) {
        onErrorListener = listener
    }

    fun setCursorStateListener(listener: ((SystemCursorState, String?) -> Unit)?) {
        onCursorStateListener = listener
    }

    fun setPointersResetListener(listener: (() -> Unit)?) {
        onPointersResetListener = listener
    }

    fun setSystemCursorHidden(hidden: Boolean): Boolean {
        if (!sink.isReady) {
            onCursorStateListener?.invoke(
                SystemCursorState.UNAVAILABLE,
                "Privileged injector offline — system cursor visibility unchanged."
            )
            return false
        }
        return sendRaw(if (hidden) "PI 0" else "PI 1")
    }

    @Synchronized
    fun startServer(): Boolean {
        lastErrorMessage = null
        return sink.start()
    }

    @Synchronized
    fun stopServer() {
        isInjectionAllowed = false
        stopAll()
        sink.stop()
    }

    /**
     * Hard safety gate toggled by GameInputBridge whenever the target game leaves the foreground,
     * the screen turns off, or the device locks. Setting false immediately cancels all running
     * loops/macros/taps and releases every active virtual finger.
     */
    fun setInjectionAllowed(allowed: Boolean) {
        isInjectionAllowed = allowed
        if (!allowed) {
            stopAll()
        }
    }

    fun isInjectionCurrentlyAllowed(): Boolean = isInjectionAllowed

    fun activeSlotCount(): Int = slotAllocator.activeCount()

    fun pointerDown(
        ownerKey: String,
        scopeType: PointerScope,
        x: Float,
        y: Float
    ): Boolean = synchronized(dispatchLock) {
        if (!isInjectionAllowed) return false
        val ptr = slotAllocator.acquire(ownerKey, scopeType, x, y) ?: run {
            lastErrorMessage = "All 10 multitouch slots occupied."
            onErrorListener?.invoke(lastErrorMessage!!)
            return false
        }
        val ok = sendRaw("D ${ptr.slot} ${x.toInt()} ${y.toInt()}")
        if (ok) {
            emitRipple(ptr.slot, x, y, true)
        } else {
            slotAllocator.release(ownerKey)
        }
        return ok
    }

    private fun formatCoord(v: Float): String {
        val roundedInt = v.toInt()
        return if (kotlin.math.abs(v - roundedInt.toFloat()) < 0.05f) {
            roundedInt.toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", v)
        }
    }

    fun pointerMove(ownerKey: String, x: Float, y: Float): Boolean = synchronized(dispatchLock) {
        val ptr = slotAllocator.update(ownerKey, x, y) ?: return false
        return sendRaw("M ${ptr.slot} ${formatCoord(x)} ${formatCoord(y)}")
    }

    fun pointerUp(ownerKey: String, x: Float? = null, y: Float? = null): Boolean = synchronized(dispatchLock) {
        val ptr = slotAllocator.release(ownerKey) ?: return true
        val ux = (x ?: ptr.x).toInt()
        val uy = (y ?: ptr.y).toInt()
        emitRipple(ptr.slot, ux.toFloat(), uy.toFloat(), false)
        return sendRaw("U ${ptr.slot} $ux $uy")
    }

    fun releaseScope(scopeType: PointerScope) = synchronized(dispatchLock) {
        val released = slotAllocator.releaseByScope(scopeType)
        released.forEach { ptr ->
            emitRipple(ptr.slot, ptr.x, ptr.y, false)
            sendRaw("U ${ptr.slot} ${ptr.x.toInt()} ${ptr.y.toInt()}")
        }
    }

    fun releaseAllPointers() = synchronized(dispatchLock) {
        val released = slotAllocator.releaseAll()
        if (sink.isReady) {
            released.forEach { ptr ->
                emitRipple(ptr.slot, ptr.x, ptr.y, false)
                sendRaw("U ${ptr.slot} ${ptr.x.toInt()} ${ptr.y.toInt()}")
            }
            sendRaw("R")
        }
    }

    fun dispatchTap(ownerKey: String, xPx: Int, yPx: Int, holdMs: Long = 28L): Boolean {
        if (!sink.isReady || !isInjectionAllowed) return false
        val runId = tapRunSeq.incrementAndGet()
        latestTapRunIdByKey[ownerKey] = runId
        activeTapJobs.remove(ownerKey)?.cancel()
        val downOk = pointerDown(ownerKey, PointerScope.GAME_ACTION, xPx.toFloat(), yPx.toFloat())
        if (downOk) {
            val safeHold = holdMs.coerceIn(10L, 250L)
            activeTapJobs[ownerKey] = scope.launch {
                try {
                    delay(safeHold)
                } finally {
                    withContext(NonCancellable) {
                        if (latestTapRunIdByKey[ownerKey] == runId) {
                            pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                            activeTapJobs.remove(ownerKey)
                        }
                    }
                }
            }
        } else {
            latestTapRunIdByKey.remove(ownerKey, runId)
        }
        return downOk
    }

    fun dispatchSwipe(
        ownerKey: String,
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        durationMs: Int,
        onInjection: () -> Unit = {}
    ): Boolean {
        if (!sink.isReady || !isInjectionAllowed) return false
        val fullKey = "$OWNER_SWIPE_PREFIX$ownerKey"
        val runId = macroRunSeq.incrementAndGet()
        latestRunIdByKey[fullKey] = runId
        activeMacroJobs.remove(fullKey)?.cancel()
        pointerUp(fullKey)
        val dur = durationMs.coerceIn(16, 2000)
        val steps = (dur / 8).coerceIn(3, 32)
        val stepDelay = (dur / steps).toLong().coerceAtLeast(4L)
        activeMacroJobs[fullKey] = scope.launch {
            try {
                if (!isInjectionAllowed || latestRunIdByKey[fullKey] != runId) return@launch
                if (pointerDown(fullKey, PointerScope.SWIPE_MACRO, x1.toFloat(), y1.toFloat())) {
                    onInjection()
                }
                for (i in 1..steps) {
                    if (!isActive || !isInjectionAllowed || latestRunIdByKey[fullKey] != runId) break
                    val t = i.toFloat() / steps.toFloat()
                    val mx = x1 + (x2 - x1) * t
                    val my = y1 + (y2 - y1) * t
                    pointerMove(fullKey, mx, my)
                    delay(stepDelay)
                }
            } finally {
                withContext(NonCancellable) {
                    if (latestRunIdByKey[fullKey] == runId) {
                        pointerUp(fullKey, x2.toFloat(), y2.toFloat())
                        activeMacroJobs.remove(fullKey)
                    }
                }
            }
        }
        return true
    }

    /**
     * Ordered synchronous joystick vector update (no racing coroutine ramps).
     * Guarantees continuous hold with zero lift when shifting WASD directions.
     */
    fun updateJoystickVector(
        cx: Float,
        cy: Float,
        tx: Float,
        ty: Float,
        active: Boolean,
        onInjection: () -> Unit = {}
    ): Boolean {
        val ok = synchronized(dispatchLock) {
            if (!active) {
                pointerUp(OWNER_JOYSTICK)
            } else {
                if (!sink.isReady || !isInjectionAllowed) return@synchronized false
                val existing = slotAllocator.get(OWNER_JOYSTICK)
                if (existing == null) {
                    // Engage at joystick center first, then slide to edge vector immediately.
                    val dOk = pointerDown(OWNER_JOYSTICK, PointerScope.JOYSTICK, cx, cy)
                    val mOk = if (dOk) pointerMove(OWNER_JOYSTICK, tx, ty) else false
                    dOk && mOk
                } else {
                    pointerMove(OWNER_JOYSTICK, tx, ty)
                }
            }
        }
        if (ok) onInjection()
        return ok
    }

    fun resetJoystick() {
        pointerUp(OWNER_JOYSTICK)
    }

    /**
     * Atomically hands off Slot 1 (PointerScope.VIEW_CAMERA) from OWNER_VIEW to OWNER_FIRE_VIEW,
     * pressing down directly at (fireX, fireY) so firing and camera control begin together with
     * zero overlap/double-rotation and without disturbing WASD (Slot 0) or action buttons (Slots 2..8).
     */
    fun switchViewToFireView(
        fireX: Float,
        fireY: Float,
        onInjection: () -> Unit = {}
    ): Boolean {
        val ok = synchronized(dispatchLock) {
            if (!sink.isReady || !isInjectionAllowed) return@synchronized false
            if (slotAllocator.get(OWNER_VIEW) != null) {
                pointerUp(OWNER_VIEW)
            }
            if (slotAllocator.get(OWNER_FIRE_VIEW) != null) {
                pointerMove(OWNER_FIRE_VIEW, fireX, fireY)
            } else {
                pointerDown(OWNER_FIRE_VIEW, PointerScope.VIEW_CAMERA, fireX, fireY)
            }
        }
        if (ok) onInjection()
        return ok
    }

    /**
     * Ordered FPS View camera pointer update using dedicated Slot 1.
     * Fully atomic under dispatchLock so Slot 0 (WASD) is never interrupted or reordered.
     */
    fun updateViewDelta(
        anchorX: Float,
        anchorY: Float,
        endX: Float,
        endY: Float,
        needsReanchor: Boolean,
        onInjection: () -> Unit = {}
    ): Boolean = updateCameraDelta(
        ownerKey = OWNER_VIEW,
        otherOwnerKey = OWNER_FIRE_VIEW,
        anchorX = anchorX,
        anchorY = anchorY,
        endX = endX,
        endY = endY,
        needsReanchor = needsReanchor,
        onInjection = onInjection
    )

    /**
     * Ordered Fire + View camera drag pointer update using dedicated Slot 1.
     * Atomically guarantees OWNER_VIEW is lifted so both can never steer camera simultaneously.
     */
    fun updateFireViewDelta(
        anchorX: Float,
        anchorY: Float,
        endX: Float,
        endY: Float,
        needsReanchor: Boolean,
        onInjection: () -> Unit = {}
    ): Boolean = updateCameraDelta(
        ownerKey = OWNER_FIRE_VIEW,
        otherOwnerKey = OWNER_VIEW,
        anchorX = anchorX,
        anchorY = anchorY,
        endX = endX,
        endY = endY,
        needsReanchor = needsReanchor,
        onInjection = onInjection
    )

    private fun updateCameraDelta(
        ownerKey: String,
        otherOwnerKey: String,
        anchorX: Float,
        anchorY: Float,
        endX: Float,
        endY: Float,
        needsReanchor: Boolean,
        onInjection: () -> Unit
    ): Boolean {
        val ok = synchronized(dispatchLock) {
            if (!sink.isReady || !isInjectionAllowed) return@synchronized false
            if (slotAllocator.get(otherOwnerKey) != null) {
                pointerUp(otherOwnerKey)
            }
            val existing = slotAllocator.get(ownerKey)
            if (existing == null) {
                val dOk = pointerDown(ownerKey, PointerScope.VIEW_CAMERA, anchorX, anchorY)
                val moved = kotlin.math.abs(endX - anchorX) >= 0.05f || kotlin.math.abs(endY - anchorY) >= 0.05f
                val mOk = if (dOk && moved) pointerMove(ownerKey, endX, endY) else dOk
                dOk && mOk
            } else if (needsReanchor) {
                pointerUp(ownerKey)
                val dOk = pointerDown(ownerKey, PointerScope.VIEW_CAMERA, anchorX, anchorY)
                val moved = kotlin.math.abs(endX - anchorX) >= 0.05f || kotlin.math.abs(endY - anchorY) >= 0.05f
                val mOk = if (dOk && moved) pointerMove(ownerKey, endX, endY) else dOk
                dOk && mOk
            } else {
                pointerMove(ownerKey, endX, endY)
            }
        }
        if (ok) onInjection()
        return ok
    }

    fun releaseViewPointer() {
        pointerUp(OWNER_VIEW)
    }

    fun releaseFireView() {
        pointerUp(OWNER_FIRE_VIEW)
    }

    fun stopJoystick() {
        pointerUp(OWNER_JOYSTICK)
    }

    fun startLoopTap(
        ownerKey: String,
        xPx: Int,
        yPx: Int,
        intervalMs: Int,
        tapDurationMs: Int,
        maxDurationMs: Int,
        onInjection: () -> Unit = {}
    ) {
        stopLoopTap(ownerKey)
        if (!sink.isReady || !isInjectionAllowed) return
        val runId = loopRunSeq.incrementAndGet()
        latestLoopRunIdByKey[ownerKey] = runId
        val safeInterval = intervalMs.coerceIn(20, 2000).toLong()
        val safeTapLen = tapDurationMs.coerceIn(10, 500).toLong()
        val startTime = System.currentTimeMillis()
        activeLoopJobs[ownerKey] = scope.launch {
            try {
                while (isActive && isInjectionAllowed && latestLoopRunIdByKey[ownerKey] == runId) {
                    if (maxDurationMs > 0 && System.currentTimeMillis() - startTime >= maxDurationMs) {
                        break
                    }
                    if (!isInjectionAllowed || latestLoopRunIdByKey[ownerKey] != runId) break
                    if (pointerDown(ownerKey, PointerScope.GAME_ACTION, xPx.toFloat(), yPx.toFloat())) {
                        onInjection()
                    } else if (!isInjectionAllowed) {
                        break
                    }
                    try {
                        delay(safeTapLen)
                    } finally {
                        withContext(NonCancellable) {
                            if (latestLoopRunIdByKey[ownerKey] == runId) {
                                pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                            }
                        }
                    }
                    if (!isInjectionAllowed || latestLoopRunIdByKey[ownerKey] != runId) break
                    delay((safeInterval - safeTapLen).coerceAtLeast(10L))
                }
            } finally {
                withContext(NonCancellable) {
                    if (latestLoopRunIdByKey[ownerKey] == runId) {
                        pointerUp(ownerKey, xPx.toFloat(), yPx.toFloat())
                        activeLoopJobs.remove(ownerKey)
                    }
                }
            }
        }
    }

    fun stopLoopTap(ownerKey: String) {
        latestLoopRunIdByKey[ownerKey] = loopRunSeq.incrementAndGet()
        activeLoopJobs.remove(ownerKey)?.cancel()
        pointerUp(ownerKey)
    }

    fun stopMacro(ownerKey: String) {
        val fullKey = "$OWNER_MACRO_PREFIX$ownerKey"
        latestRunIdByKey[fullKey] = macroRunSeq.incrementAndGet()
        activeMacroJobs.remove(fullKey)?.cancel()
        pointerUp(fullKey)
    }

    fun stopAll() {
        macroRunSeq.incrementAndGet()
        latestRunIdByKey.clear()
        loopRunSeq.incrementAndGet()
        latestLoopRunIdByKey.clear()
        tapRunSeq.incrementAndGet()
        latestTapRunIdByKey.clear()
        activeLoopJobs.values.forEach { it.cancel() }
        activeLoopJobs.clear()
        activeMacroJobs.values.forEach { it.cancel() }
        activeMacroJobs.clear()
        activeTapJobs.values.forEach { it.cancel() }
        activeTapJobs.clear()
        releaseAllPointers()
    }

    fun executeMacro(
        ownerKey: String,
        stepsJson: String,
        screenWidth: Int,
        screenHeight: Int,
        onInjection: () -> Unit = {}
    ): Boolean {
        if (!sink.isReady || !isInjectionAllowed) return false
        val steps = parseMacroSteps(stepsJson)
        if (steps.isEmpty()) return false
        val fullKey = "$OWNER_MACRO_PREFIX$ownerKey"
        val runId = macroRunSeq.incrementAndGet()
        latestRunIdByKey[fullKey] = runId
        activeMacroJobs.remove(fullKey)?.cancel()
        pointerUp(fullKey)
        activeMacroJobs[fullKey] = scope.launch {
            try {
                for (step in steps) {
                    if (!isActive || !isInjectionAllowed || latestRunIdByKey[fullKey] != runId) break
                    when (step.type.uppercase()) {
                        "DELAY" -> delay(step.durationMs.toLong().coerceIn(5L, 5000L))
                        "SWIPE" -> {
                            val sx = (step.xRatio * screenWidth)
                            val sy = (step.yRatio * screenHeight)
                            val ex = (step.endXRatio * screenWidth)
                            val ey = (step.endYRatio * screenHeight)
                            val dur = step.durationMs.coerceIn(16, 2000)
                            val segs = (dur / 8).coerceIn(3, 30)
                            val segDelay = (dur / segs).toLong().coerceAtLeast(4L)
                            if (!isInjectionAllowed || latestRunIdByKey[fullKey] != runId) break
                            if (pointerDown(fullKey, PointerScope.SWIPE_MACRO, sx, sy)) onInjection()
                            for (i in 1..segs) {
                                if (!isActive || !isInjectionAllowed || latestRunIdByKey[fullKey] != runId) break
                                val t = i.toFloat() / segs.toFloat()
                                pointerMove(fullKey, sx + (ex - sx) * t, sy + (ey - sy) * t)
                                delay(segDelay)
                            }
                            if (latestRunIdByKey[fullKey] == runId) {
                                pointerUp(fullKey, ex, ey)
                            }
                            if (step.delayAfterMs > 0 && isActive && isInjectionAllowed && latestRunIdByKey[fullKey] == runId) {
                                delay(step.delayAfterMs.toLong().coerceIn(5L, 5000L))
                            }
                        }
                        else -> {
                            val tx = (step.xRatio * screenWidth)
                            val ty = (step.yRatio * screenHeight)
                            if (!isInjectionAllowed || latestRunIdByKey[fullKey] != runId) break
                            if (pointerDown(fullKey, PointerScope.SWIPE_MACRO, tx, ty)) onInjection()
                            delay(step.durationMs.toLong().coerceIn(10L, 500L))
                            if (latestRunIdByKey[fullKey] == runId) {
                                pointerUp(fullKey, tx, ty)
                            }
                            if (step.delayAfterMs > 0 && isActive && isInjectionAllowed && latestRunIdByKey[fullKey] == runId) {
                                delay(step.delayAfterMs.toLong().coerceIn(5L, 5000L))
                            }
                        }
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    if (latestRunIdByKey[fullKey] == runId) {
                        pointerUp(fullKey)
                        activeMacroJobs.remove(fullKey)
                    }
                }
            }
        }
        return true
    }

    fun parseMacroSteps(json: String): List<MacroStep> = MacroStepCodec.parse(json)

    private fun sendRaw(cmd: String): Boolean {
        val ok = sink.send(cmd)
        if (!ok) {
            val msg = lastErrorMessage ?: "Touch injection failed ($cmd)."
            lastErrorMessage = msg
            onErrorListener?.invoke(msg)
        }
        return ok
    }

    private fun emitRipple(slot: Int, x: Float, y: Float, isDown: Boolean) {
        onRippleListener?.invoke(
            TouchRippleEvent(
                slot = slot,
                xPx = x,
                yPx = y,
                isDown = isDown,
                timestampMs = System.currentTimeMillis()
            )
        )
    }
}
