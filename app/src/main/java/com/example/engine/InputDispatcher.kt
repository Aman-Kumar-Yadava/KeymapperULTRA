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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeRapidJobs = ConcurrentHashMap<Long, Job>()

    val canInjectLive: Boolean
        get() = privilegeManager.status.value.activeEngine == ActiveEngineState.ROOT_READY

    fun dispatchTap(xPx: Int, yPx: Int): Boolean {
        return privilegeManager.executeRootCommand("input tap $xPx $yPx")
    }

    fun dispatchSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean {
        val dur = durationMs.coerceIn(10, 2000)
        return privilegeManager.executeRootCommand("input swipe $x1 $y1 $x2 $y2 $dur")
    }

    fun startCrazyTap(nodeId: Long, xPx: Int, yPx: Int, cps: Int) {
        stopCrazyTap(nodeId)
        val intervalMs = (1000L / cps.coerceIn(2, 30)).coerceAtLeast(30L)
        activeRapidJobs[nodeId] = scope.launch {
            while (isActive) {
                dispatchTap(xPx, yPx)
                delay(intervalMs)
            }
        }
    }

    fun stopCrazyTap(nodeId: Long) {
        activeRapidJobs.remove(nodeId)?.cancel()
    }

    fun stopAll() {
        activeRapidJobs.values.forEach { it.cancel() }
        activeRapidJobs.clear()
    }

    fun executeMacro(stepsJson: String, screenWidth: Int, screenHeight: Int) {
        val steps = parseMacroSteps(stepsJson)
        if (steps.isEmpty()) return
        scope.launch {
            for (step in steps) {
                when (step.type.uppercase()) {
                    "DELAY" -> delay(step.durationMs.toLong().coerceIn(5L, 5000L))
                    "SWIPE" -> dispatchSwipe(
                        (step.xRatio * screenWidth).toInt(),
                        (step.yRatio * screenHeight).toInt(),
                        (step.endXRatio * screenWidth).toInt(),
                        (step.endYRatio * screenHeight).toInt(),
                        step.durationMs
                    )
                    else -> {
                        dispatchTap(
                            (step.xRatio * screenWidth).toInt(),
                            (step.yRatio * screenHeight).toInt()
                        )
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
