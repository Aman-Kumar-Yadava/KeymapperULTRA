package com.example.engine

import com.example.data.model.ActiveEngineState
import com.example.data.model.MacroStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap

class InputDispatcher(
    private val privilegeManager: PrivilegeManager,
    private val appApkPath: String = ""
) {
    companion object {
        const val SLOT_JOYSTICK = 0
        const val SLOT_VIEW = 1
        const val SLOT_SWIPE = 9
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(3))
    private val activeLoopJobs = ConcurrentHashMap<Long, Job>()

    private var serverProcess: Process? = null
    private var serverWriter: OutputStreamWriter? = null

    @Volatile
    var isServerReady: Boolean = false
        private set

    @Volatile
    var activeBackendLabel: String = "Unavailable"
        private set

    @Volatile
    private var joyIsDown = false
    @Volatile
    private var lastJoyX = 0f
    @Volatile
    private var lastJoyY = 0f
    @Volatile
    private var joyRampJob: Job? = null

    @Volatile
    private var viewIsDown = false
    @Volatile
    private var lastViewX = 0f
    @Volatile
    private var lastViewY = 0f

    @Volatile
    private var fallbackJoyJob: Job? = null

    val canInjectLive: Boolean
        get() {
            val engine = privilegeManager.status.value.activeEngine
            return engine == ActiveEngineState.ROOT_READY || engine == ActiveEngineState.SHIZUKU_READY
        }

    @Synchronized
    fun startServer(): Boolean {
        if (isServerReady && isProcessAlive(serverProcess)) return true
        stopServer()

        val engine = privilegeManager.status.value.activeEngine
        val engineShort = when (engine) {
            ActiveEngineState.ROOT_READY -> "Root"
            ActiveEngineState.SHIZUKU_READY -> "Shizuku"
            else -> {
                activeBackendLabel = "Unavailable"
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
            activeBackendLabel = "Fallback ($engineShort input)"
            return false
        }

        return runCatching {
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            val deadline = System.currentTimeMillis() + 2500L
            var readyLine: String? = null
            while (System.currentTimeMillis() < deadline) {
                if (reader.ready()) {
                    readyLine = reader.readLine()
                    break
                }
                if (!isProcessAlive(proc)) break
                Thread.sleep(20L)
            }

            if (readyLine?.trim() == "READY") {
                serverProcess = proc
                serverWriter = OutputStreamWriter(proc.outputStream)
                isServerReady = true
                activeBackendLabel = "MultiTouch ($engineShort)"
                true
            } else {
                runCatching { proc.destroy() }
                isServerReady = false
                activeBackendLabel = "Fallback ($engineShort input)"
                false
            }
        }.getOrElse {
            runCatching { proc.destroy() }
            isServerReady = false
            activeBackendLabel = "Fallback ($engineShort input)"
            false
        }
    }

    @Synchronized
    fun stopServer() {
        runCatching {
            serverWriter?.write("Q\n")
            serverWriter?.flush()
            serverWriter?.close()
        }
        runCatching { serverProcess?.destroy() }
        serverWriter = null
        serverProcess = null
        isServerReady = false
        joyIsDown = false
        viewIsDown = false
    }

    @Synchronized
    private fun sendCmd(line: String): Boolean {
        val w = serverWriter
        if (!isServerReady || w == null) return false
        return runCatching {
            w.write(line)
            w.write("\n")
            w.flush()
            true
        }.getOrElse {
            stopServer()
            false
        }
    }

    private fun isProcessAlive(proc: Process?): Boolean {
        if (proc == null) return false
        return runCatching {
            proc.exitValue()
            false
        }.getOrDefault(true)
    }

    fun pointerDown(slot: Int, x: Float, y: Float): Boolean {
        return if (isServerReady) {
            sendCmd("D $slot ${x.toInt()} ${y.toInt()}")
        } else {
            privilegeManager.executePrivilegedCommand("input tap ${x.toInt()} ${y.toInt()}")
        }
    }

    fun pointerMove(slot: Int, x: Float, y: Float): Boolean {
        return if (isServerReady) {
            sendCmd("M $slot ${x.toInt()} ${y.toInt()}")
        } else {
            false
        }
    }

    fun pointerUp(slot: Int, x: Float, y: Float): Boolean {
        return if (isServerReady) {
            sendCmd("U $slot ${x.toInt()} ${y.toInt()}")
        } else {
            true
        }
    }

    fun releaseAllPointers() {
        joyIsDown = false
        viewIsDown = false
        joyRampJob?.cancel()
        joyRampJob = null
        if (isServerReady) {
            sendCmd("R")
        }
    }

    fun dispatchTap(xPx: Int, yPx: Int, slot: Int = 2): Boolean {
        if (!isServerReady) {
            return privilegeManager.executePrivilegedCommand("input tap $xPx $yPx")
        }
        val downOk = sendCmd("D $slot $xPx $yPx")
        if (downOk) {
            scope.launch {
                delay(24L)
                sendCmd("U $slot $xPx $yPx")
            }
        }
        return downOk
    }

    fun dispatchSwipe(
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        durationMs: Int,
        slot: Int = SLOT_SWIPE
    ): Boolean {
        val dur = durationMs.coerceIn(10, 2000)
        if (!isServerReady) {
            return privilegeManager.executePrivilegedCommand("input swipe $x1 $y1 $x2 $y2 $dur")
        }
        val steps = (dur / 10).coerceIn(2, 24)
        val stepDelay = (dur / steps).toLong().coerceAtLeast(4L)
        scope.launch {
            sendCmd("D $slot $x1 $y1")
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                val mx = (x1 + (x2 - x1) * t).toInt()
                val my = (y1 + (y2 - y1) * t).toInt()
                sendCmd("M $slot $mx $my")
                delay(stepDelay)
            }
            sendCmd("U $slot $x2 $y2")
        }
        return true
    }

    fun updateJoystickVector(
        cx: Float,
        cy: Float,
        tx: Float,
        ty: Float,
        active: Boolean,
        onInjection: () -> Unit = {}
    ) {
        joyRampJob?.cancel()
        joyRampJob = null
        fallbackJoyJob?.cancel()
        fallbackJoyJob = null

        if (!active) {
            if (isServerReady && joyIsDown) {
                val ux = lastJoyX
                val uy = lastJoyY
                joyIsDown = false
                sendCmd("U $SLOT_JOYSTICK ${ux.toInt()} ${uy.toInt()}")
                onInjection()
            } else {
                joyIsDown = false
            }
            return
        }

        if (isServerReady) {
            joyRampJob = scope.launch {
                if (!joyIsDown) {
                    joyIsDown = true
                    lastJoyX = cx
                    lastJoyY = cy
                    if (sendCmd("D $SLOT_JOYSTICK ${cx.toInt()} ${cy.toInt()}")) onInjection()
                    val midX = cx + (tx - cx) * 0.5f
                    val midY = cy + (ty - cy) * 0.5f
                    delay(6L)
                    if (isActive && sendCmd("M $SLOT_JOYSTICK ${midX.toInt()} ${midY.toInt()}")) {
                        lastJoyX = midX
                        lastJoyY = midY
                        onInjection()
                    }
                    delay(6L)
                    if (isActive && sendCmd("M $SLOT_JOYSTICK ${tx.toInt()} ${ty.toInt()}")) {
                        lastJoyX = tx
                        lastJoyY = ty
                        onInjection()
                    }
                } else {
                    val sx = lastJoyX
                    val sy = lastJoyY
                    val midX = sx + (tx - sx) * 0.55f
                    val midY = sy + (ty - sy) * 0.55f
                    if (sendCmd("M $SLOT_JOYSTICK ${midX.toInt()} ${midY.toInt()}")) {
                        lastJoyX = midX
                        lastJoyY = midY
                    }
                    delay(5L)
                    if (isActive && sendCmd("M $SLOT_JOYSTICK ${tx.toInt()} ${ty.toInt()}")) {
                        lastJoyX = tx
                        lastJoyY = ty
                        onInjection()
                    }
                }
            }
        } else {
            fallbackJoyJob = scope.launch {
                privilegeManager.executePrivilegedCommand(
                    "input swipe ${cx.toInt()} ${cy.toInt()} ${tx.toInt()} ${ty.toInt()} 65"
                )
                onInjection()
                while (isActive) {
                    privilegeManager.executePrivilegedCommand(
                        "input swipe ${tx.toInt()} ${ty.toInt()} ${tx.toInt()} ${ty.toInt()} 190"
                    )
                    onInjection()
                    delay(175L)
                }
            }
        }
    }

    fun updateViewDelta(
        anchorX: Float,
        anchorY: Float,
        endX: Float,
        endY: Float,
        needsReanchor: Boolean,
        onInjection: () -> Unit = {}
    ) {
        if (isServerReady) {
            var ok = false
            if (!viewIsDown) {
                viewIsDown = true
                sendCmd("D $SLOT_VIEW ${anchorX.toInt()} ${anchorY.toInt()}")
                ok = sendCmd("M $SLOT_VIEW ${endX.toInt()} ${endY.toInt()}")
            } else if (needsReanchor) {
                sendCmd("U $SLOT_VIEW ${lastViewX.toInt()} ${lastViewY.toInt()}")
                sendCmd("D $SLOT_VIEW ${anchorX.toInt()} ${anchorY.toInt()}")
                ok = sendCmd("M $SLOT_VIEW ${endX.toInt()} ${endY.toInt()}")
            } else {
                ok = sendCmd("M $SLOT_VIEW ${endX.toInt()} ${endY.toInt()}")
            }
            lastViewX = endX
            lastViewY = endY
            if (ok) onInjection()
        } else {
            val sx = if (needsReanchor) anchorX.toInt() else lastViewX.toInt().takeIf { it > 0 } ?: anchorX.toInt()
            val sy = if (needsReanchor) anchorY.toInt() else lastViewY.toInt().takeIf { it > 0 } ?: anchorY.toInt()
            lastViewX = endX
            lastViewY = endY
            if (privilegeManager.executePrivilegedCommand("input swipe $sx $sy ${endX.toInt()} ${endY.toInt()} 14")) {
                onInjection()
            }
        }
    }

    fun releaseViewPointer() {
        if (viewIsDown) {
            val ux = lastViewX
            val uy = lastViewY
            viewIsDown = false
            if (isServerReady) {
                sendCmd("U $SLOT_VIEW ${ux.toInt()} ${uy.toInt()}")
            }
        }
    }

    fun stopJoystick() {
        updateJoystickVector(0f, 0f, 0f, 0f, active = false)
    }

    fun startLoopTap(
        nodeKey: Long,
        slot: Int,
        xPx: Int,
        yPx: Int,
        intervalMs: Int,
        tapDurationMs: Int,
        maxDurationMs: Int,
        onInjection: () -> Unit = {}
    ) {
        stopLoopTap(nodeKey)
        val safeInterval = intervalMs.coerceIn(20, 2000).toLong()
        val safeTapLen = tapDurationMs.coerceIn(10, 500).toLong()
        val startTime = System.currentTimeMillis()
        activeLoopJobs[nodeKey] = scope.launch {
            while (isActive) {
                if (maxDurationMs > 0 && System.currentTimeMillis() - startTime >= maxDurationMs) {
                    break
                }
                if (isServerReady) {
                    if (sendCmd("D $slot $xPx $yPx")) onInjection()
                    delay(safeTapLen)
                    sendCmd("U $slot $xPx $yPx")
                } else {
                    val ok = if (safeTapLen > 25) {
                        privilegeManager.executePrivilegedCommand("input swipe $xPx $yPx $xPx $yPx $safeTapLen")
                    } else {
                        privilegeManager.executePrivilegedCommand("input tap $xPx $yPx")
                    }
                    if (ok) onInjection()
                }
                delay((safeInterval - safeTapLen).coerceAtLeast(10L))
            }
        }
    }

    fun stopLoopTap(nodeKey: Long) {
        activeLoopJobs.remove(nodeKey)?.cancel()
    }

    fun stopAll() {
        joyRampJob?.cancel()
        joyRampJob = null
        fallbackJoyJob?.cancel()
        fallbackJoyJob = null
        activeLoopJobs.values.forEach { it.cancel() }
        activeLoopJobs.clear()
        releaseAllPointers()
    }

    fun executeMacro(
        stepsJson: String,
        screenWidth: Int,
        screenHeight: Int,
        onInjection: () -> Unit = {}
    ) {
        val steps = parseMacroSteps(stepsJson)
        if (steps.isEmpty()) return
        scope.launch {
            for (step in steps) {
                when (step.type.uppercase()) {
                    "DELAY" -> delay(step.durationMs.toLong().coerceIn(5L, 5000L))
                    "SWIPE" -> {
                        if (dispatchSwipe(
                                (step.xRatio * screenWidth).toInt(),
                                (step.yRatio * screenHeight).toInt(),
                                (step.endXRatio * screenWidth).toInt(),
                                (step.endYRatio * screenHeight).toInt(),
                                step.durationMs
                            )
                        ) onInjection()
                    }
                    else -> {
                        if (dispatchTap(
                                (step.xRatio * screenWidth).toInt(),
                                (step.yRatio * screenHeight).toInt()
                            )
                        ) onInjection()
                        if (step.durationMs > 0) delay(step.durationMs.toLong().coerceAtMost(300L))
                    }
                }
            }
        }
    }

    fun parseMacroSteps(json: String): List<MacroStep> {
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        MacroStep(
                            type = o.optString("type", "TAP"),
                            xRatio = o.optDouble("xRatio", 0.5).toFloat(),
                            yRatio = o.optDouble("yRatio", 0.5).toFloat(),
                            endXRatio = o.optDouble("endXRatio", 0.5).toFloat(),
                            endYRatio = o.optDouble("endYRatio", 0.5).toFloat(),
                            durationMs = o.optInt("durationMs", 60)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
