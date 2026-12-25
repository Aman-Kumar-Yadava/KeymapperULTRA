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
import java.util.concurrent.ConcurrentHashMap

class InputDispatcher(
    private val privilegeManager: PrivilegeManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
    private val activeLoopJobs = ConcurrentHashMap<Long, Job>()
    @Volatile
    private var joystickLoopJob: Job? = null

    val canInjectLive: Boolean
        get() {
            val engine = privilegeManager.status.value.activeEngine
            return engine == ActiveEngineState.ROOT_READY || engine == ActiveEngineState.SHIZUKU_READY
        }

    fun dispatchTap(xPx: Int, yPx: Int): Boolean {
        return privilegeManager.executePrivilegedCommand("input tap $xPx $yPx")
    }

    fun dispatchSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean {
        val dur = durationMs.coerceIn(10, 2000)
        return privilegeManager.executePrivilegedCommand("input swipe $x1 $y1 $x2 $y2 $dur")
    }

    /**
     * Smooth non-blocking virtual WASD joystick loop.
     * Holds the virtual finger deflected from (cx, cy) -> (tx, ty) continuously while WASD is held,
     * canceling cleanly and pivoting immediately when direction keys change or all keys are released.
     */
    fun updateJoystickVector(
        cx: Int,
        cy: Int,
        tx: Int,
        ty: Int,
        active: Boolean,
        onInjection: () -> Unit = {}
    ) {
        joystickLoopJob?.cancel()
        joystickLoopJob = null
        if (!active) return

        joystickLoopJob = scope.launch {
            // Initial fast throw to start moving immediately
            if (dispatchSwipe(cx, cy, tx, ty, 65)) onInjection()
            // Keep deflected continuously in smooth overlapping segments while keys remain held
            while (isActive) {
                if (dispatchSwipe(tx, ty, tx, ty, 190)) onInjection()
                delay(175L)
            }
        }
    }

    fun stopJoystick() {
        joystickLoopJob?.cancel()
        joystickLoopJob = null
    }

    /**
     * Loop Tap: continuously taps while held using configurable tap press length,
     * interval between taps, and optional max loop duration (0 = infinite while held).
     */
    fun startLoopTap(
        nodeKey: Long,
        xPx: Int,
        yPx: Int,
        intervalMs: Int,
        tapDurationMs: Int,
        maxDurationMs: Int,
        onInjection: () -> Unit = {}
    ) {
        stopLoopTap(nodeKey)
        val safeInterval = intervalMs.coerceIn(20, 2000).toLong()
        val safeTapLen = tapDurationMs.coerceIn(10, 500)
        val startTime = System.currentTimeMillis()
        activeLoopJobs[nodeKey] = scope.launch {
            while (isActive) {
                if (maxDurationMs > 0 && System.currentTimeMillis() - startTime >= maxDurationMs) {
                    break
                }
                val ok = if (safeTapLen > 25) {
                    dispatchSwipe(xPx, yPx, xPx, yPx, safeTapLen)
                } else {
                    dispatchTap(xPx, yPx)
                }
                if (ok) onInjection()
                delay(safeInterval)
            }
        }
    }

    fun stopLoopTap(nodeKey: Long) {
        activeLoopJobs.remove(nodeKey)?.cancel()
    }

    fun stopAll() {
        stopJoystick()
        activeLoopJobs.values.forEach { it.cancel() }
        activeLoopJobs.clear()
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
