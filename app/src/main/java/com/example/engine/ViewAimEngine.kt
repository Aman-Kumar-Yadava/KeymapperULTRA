package com.example.engine

import com.example.data.model.FpsViewConfig
import com.example.data.model.KeyNode
import com.example.data.model.resolveControlConfig
import kotlin.math.abs
import kotlin.math.sqrt

data class ViewFrameBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float
)

data class ViewStepResult(
    val anchorX: Float,
    val anchorY: Float,
    val endX: Float,
    val endY: Float,
    val needsReanchor: Boolean,
    val clampedAtEdge: Boolean
)

/**
 * Pure-Kotlin FPS camera aim calculation engine.
 * Wires all FPS View settings into deterministic, unit-testable math:
 *   - sensitivityX / sensitivityY & switchedSensitivityX / switchedSensitivityY
 *   - mouseAcceleration (fast flick boost)
 *   - counterAcceleration (heavy/damped tracking curve)
 *   - smoothAimCurve (exponential low-pass smoothing)
 *   - customViewFrame (configurable camera swipe rectangle)
 *   - preventViewFreeze (predictive margin re-anchoring before edge freeze)
 *   - right-half safety routing even when the VIEW badge is positioned on the left half
 */
class ViewAimEngine {

    private val lock = Any()
    private var screenWidth: Int = 2400
    private var screenHeight: Int = 1080
    private var anchorX: Float = 1728f
    private var anchorY: Float = 496f
    private var smoothedDx: Float = 0f
    private var smoothedDy: Float = 0f
    private var pendingRelX: Float = 0f
    private var pendingRelY: Float = 0f
    private var initialized: Boolean = false
    private var viewConfig: FpsViewConfig? = null

    fun configure(screenWidth: Int, screenHeight: Int, viewNode: KeyNode?) {
        val resolved = viewNode?.resolveControlConfig() as? FpsViewConfig
        configureFromConfig(screenWidth, screenHeight, resolved)
    }

    fun configureFromConfig(screenWidth: Int, screenHeight: Int, config: FpsViewConfig?) = synchronized(lock) {
        this.screenWidth = screenWidth.coerceAtLeast(100)
        this.screenHeight = screenHeight.coerceAtLeast(100)
        this.viewConfig = config
        resetAnchorLocked()
    }

    fun accumulateDelta(dx: Float, dy: Float) = synchronized(lock) {
        if (!dx.isFinite() || !dy.isFinite()) return@synchronized
        pendingRelX += dx
        pendingRelY += dy
    }

    fun clearPendingDeltas() = synchronized(lock) {
        pendingRelX = 0f
        pendingRelY = 0f
        smoothedDx = 0f
        smoothedDy = 0f
    }

    fun hasPendingDelta(): Boolean = synchronized(lock) {
        abs(pendingRelX) >= 0.5f || abs(pendingRelY) >= 0.5f
    }

    fun frameBounds(): ViewFrameBounds = synchronized(lock) {
        frameBoundsLocked()
    }

    private fun frameBoundsLocked(): ViewFrameBounds {
        val cfg = viewConfig
        return if (cfg != null && cfg.customViewFrame) {
            val l = cfg.viewFrameLeft.coerceIn(0.05f, 0.85f)
            val r = cfg.viewFrameRight.coerceIn(l + 0.10f, 0.98f)
            val t = cfg.viewFrameTop.coerceIn(0.05f, 0.80f)
            val b = cfg.viewFrameBottom.coerceIn(t + 0.10f, 0.98f)
            ViewFrameBounds(
                minX = l * screenWidth,
                maxX = r * screenWidth,
                minY = t * screenHeight,
                maxY = b * screenHeight
            )
        } else {
            ViewFrameBounds(
                minX = screenWidth * 0.53f,
                maxX = screenWidth * 0.95f,
                minY = screenHeight * 0.14f,
                maxY = screenHeight * 0.86f
            )
        }
    }

    fun defaultAnchor(): Pair<Float, Float> = synchronized(lock) {
        defaultAnchorLocked()
    }

    private fun defaultAnchorLocked(): Pair<Float, Float> {
        val cfg = viewConfig
        val bounds = frameBoundsLocked()
        val rawX = cfg?.anchorXRatio ?: 0.72f
        val safeXRatio = if (cfg?.customViewFrame == true) {
            rawX.coerceIn((bounds.minX / screenWidth) + 0.02f, (bounds.maxX / screenWidth) - 0.02f)
        } else if (rawX < 0.52f) {
            // Preserve the user's requirement: placing the VIEW badge on the left half still aims on the right half.
            0.72f
        } else {
            rawX.coerceIn(0.55f, 0.88f)
        }
        val safeYRatio = (cfg?.anchorYRatio ?: 0.46f)
            .coerceIn((bounds.minY / screenHeight) + 0.02f, (bounds.maxY / screenHeight) - 0.02f)
        return (safeXRatio * screenWidth) to (safeYRatio * screenHeight)
    }

    fun resetAnchor() = synchronized(lock) {
        resetAnchorLocked()
    }

    private fun resetAnchorLocked() {
        val (ax, ay) = defaultAnchorLocked()
        anchorX = ax
        anchorY = ay
        smoothedDx = 0f
        smoothedDy = 0f
        initialized = true
    }

    /**
     * Consumes accumulated raw deltas and computes the next virtual touch camera move.
     */
    fun consumeStep(
        sensitivitySwitched: Boolean,
        overrideSensX: Int? = null,
        overrideSensY: Int? = null
    ): ViewStepResult? = synchronized(lock) {
        val rawDx0 = pendingRelX
        val rawDy0 = pendingRelY
        if (abs(rawDx0) < 0.5f && abs(rawDy0) < 0.5f) return@synchronized null
        pendingRelX = 0f
        pendingRelY = 0f

        if (!initialized) resetAnchorLocked()

        val cfg = viewConfig
        val rawDx = if (cfg?.invertX == true) -rawDx0 else rawDx0
        val rawDy = if (cfg?.invertY == true) -rawDy0 else rawDy0

        val sensX = (overrideSensX ?: if (sensitivitySwitched) {
            cfg?.switchedSensitivityX ?: 260
        } else {
            cfg?.sensitivityX ?: 110
        }).coerceIn(1, 1000)
        val sensY = (overrideSensY ?: if (sensitivitySwitched) {
            cfg?.switchedSensitivityY ?: 260
        } else {
            cfg?.sensitivityY ?: 110
        }).coerceIn(1, 1000)

        // Velocity magnitude for acceleration & counter-acceleration curves
        val mag = sqrt(rawDx * rawDx + rawDy * rawDy)
        val accelSetting = (cfg?.mouseAcceleration ?: 0f).coerceIn(0f, 3.0f)
        val accelGain = if (accelSetting > 0.01f) {
            1f + (mag / 45f).coerceAtMost(2.5f) * accelSetting * 0.45f
        } else 1f

        val counterAccel = (cfg?.counterAcceleration ?: 0f).coerceIn(0f, 15f)
        // Higher counterAcceleration makes fast erratic flicks heavier/more controlled (matching UI hint).
        val dampingFactor = 1f / (1f + (counterAccel * 0.035f) * (mag / 40f).coerceAtMost(1.8f))

        val camSpeed = (cfg?.cameraSpeed ?: 1.0f).coerceIn(0.3f, 2.5f)
        val baseScale = 1.45f * camSpeed * accelGain * dampingFactor
        val targetDx = rawDx * (sensX / 100f) * baseScale
        val targetDy = rawDy * (sensY / 100f) * baseScale

        val stepX: Float
        val stepY: Float
        if (cfg?.smoothAimCurve != false) {
            smoothedDx = smoothedDx * 0.25f + targetDx * 0.75f
            smoothedDy = smoothedDy * 0.25f + targetDy * 0.75f
            stepX = smoothedDx
            stepY = smoothedDy
        } else {
            smoothedDx = targetDx
            smoothedDy = targetDy
            stepX = targetDx
            stepY = targetDy
        }

        val bounds = frameBoundsLocked()
        val preventFreeze = cfg?.preventViewFreeze != false
        val margin = if (preventFreeze) 24f else 0f

        val startX = anchorX
        val startY = anchorY
        var endX = startX + stepX
        var endY = startY + stepY
        var needsReanchor = false
        var clamped = false

        val outOfBounds = endX < bounds.minX + margin ||
            endX > bounds.maxX - margin ||
            endY < bounds.minY + margin ||
            endY > bounds.maxY - margin

        if (outOfBounds) {
            if (preventFreeze || cfg.onlyReleaseAtEdge != true) {
                val (rx, ry) = defaultAnchorLocked()
                val newEndX = (rx + stepX).coerceIn(bounds.minX, bounds.maxX)
                val newEndY = (ry + stepY).coerceIn(bounds.minY, bounds.maxY)
                anchorX = newEndX
                anchorY = newEndY
                needsReanchor = true
                clamped = newEndX == bounds.minX || newEndX == bounds.maxX ||
                    newEndY == bounds.minY || newEndY == bounds.maxY
                return@synchronized ViewStepResult(
                    anchorX = rx,
                    anchorY = ry,
                    endX = newEndX,
                    endY = newEndY,
                    needsReanchor = true,
                    clampedAtEdge = clamped
                )
            } else {
                endX = endX.coerceIn(bounds.minX, bounds.maxX)
                endY = endY.coerceIn(bounds.minY, bounds.maxY)
                clamped = true
            }
        }

        anchorX = endX
        anchorY = endY
        ViewStepResult(
            anchorX = startX,
            anchorY = startY,
            endX = endX,
            endY = endY,
            needsReanchor = needsReanchor,
            clampedAtEdge = clamped
        )
    }
}
