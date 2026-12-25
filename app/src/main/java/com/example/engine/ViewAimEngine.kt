package com.example.engine

import com.example.data.model.KeyNode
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

    private var screenWidth: Int = 2400
    private var screenHeight: Int = 1080
    private var anchorX: Float = 1728f
    private var anchorY: Float = 496f
    private var smoothedDx: Float = 0f
    private var smoothedDy: Float = 0f
    private var pendingRelX: Float = 0f
    private var pendingRelY: Float = 0f
    private var initialized: Boolean = false
    private var viewNode: KeyNode? = null

    fun configure(screenWidth: Int, screenHeight: Int, viewNode: KeyNode?) {
        this.screenWidth = screenWidth.coerceAtLeast(100)
        this.screenHeight = screenHeight.coerceAtLeast(100)
        this.viewNode = viewNode
        resetAnchor()
    }

    fun accumulateDelta(dx: Float, dy: Float) {
        pendingRelX += dx
        pendingRelY += dy
    }

    fun clearPendingDeltas() {
        pendingRelX = 0f
        pendingRelY = 0f
        smoothedDx = 0f
        smoothedDy = 0f
    }

    fun hasPendingDelta(): Boolean = abs(pendingRelX) >= 0.5f || abs(pendingRelY) >= 0.5f

    fun frameBounds(): ViewFrameBounds {
        val node = viewNode
        return if (node != null && node.customViewFrame) {
            val l = node.viewFrameLeft.coerceIn(0.05f, 0.85f)
            val r = node.viewFrameRight.coerceIn(l + 0.10f, 0.98f)
            val t = node.viewFrameTop.coerceIn(0.05f, 0.80f)
            val b = node.viewFrameBottom.coerceIn(t + 0.10f, 0.98f)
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

    fun defaultAnchor(): Pair<Float, Float> {
        val node = viewNode
        val bounds = frameBounds()
        val rawX = node?.xRatio ?: 0.72f
        val safeXRatio = if (node?.customViewFrame == true) {
            rawX.coerceIn((bounds.minX / screenWidth) + 0.02f, (bounds.maxX / screenWidth) - 0.02f)
        } else if (rawX < 0.52f) {
            // Preserve the user's requirement: placing the VIEW badge on the left half still aims on the right half.
            0.72f
        } else {
            rawX.coerceIn(0.55f, 0.88f)
        }
        val safeYRatio = (node?.yRatio ?: 0.46f)
            .coerceIn((bounds.minY / screenHeight) + 0.02f, (bounds.maxY / screenHeight) - 0.02f)
        return (safeXRatio * screenWidth) to (safeYRatio * screenHeight)
    }

    fun resetAnchor() {
        val (ax, ay) = defaultAnchor()
        anchorX = ax
        anchorY = ay
        smoothedDx = 0f
        smoothedDy = 0f
        initialized = true
    }

    /**
     * Consumes accumulated raw deltas and computes the next virtual touch camera move.
     */
    fun consumeStep(sensitivitySwitched: Boolean): ViewStepResult? {
        val rawDx = pendingRelX
        val rawDy = pendingRelY
        if (abs(rawDx) < 0.5f && abs(rawDy) < 0.5f) return null
        pendingRelX = 0f
        pendingRelY = 0f

        if (!initialized) resetAnchor()

        val node = viewNode
        val sensX = if (sensitivitySwitched) {
            node?.switchedSensitivityX ?: 260
        } else {
            node?.sensitivityX ?: 110
        }.coerceIn(1, 1000)
        val sensY = if (sensitivitySwitched) {
            node?.switchedSensitivityY ?: 260
        } else {
            node?.sensitivityY ?: 110
        }.coerceIn(1, 1000)

        // Velocity magnitude for acceleration & counter-acceleration curves
        val mag = sqrt(rawDx * rawDx + rawDy * rawDy)
        val accelSetting = (node?.mouseAcceleration ?: 0f).coerceIn(0f, 3.0f)
        val accelGain = if (accelSetting > 0.01f) {
            1f + (mag / 45f).coerceAtMost(2.5f) * accelSetting * 0.45f
        } else 1f

        val counterAccel = (node?.counterAcceleration ?: 0f).coerceIn(0f, 15f)
        // Higher counterAcceleration makes fast erratic flicks heavier/more controlled (matching UI hint).
        val dampingFactor = 1f / (1f + (counterAccel * 0.035f) * (mag / 40f).coerceAtMost(1.8f))

        val baseScale = 1.45f * accelGain * dampingFactor
        val targetDx = rawDx * (sensX / 100f) * baseScale
        val targetDy = rawDy * (sensY / 100f) * baseScale

        val stepX: Float
        val stepY: Float
        if (node?.smoothAimCurve != false) {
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

        val bounds = frameBounds()
        val preventFreeze = node?.preventViewFreeze == true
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
            if (preventFreeze || node?.onlyReleaseAtEdge != true) {
                val (rx, ry) = defaultAnchor()
                val newEndX = (rx + stepX).coerceIn(bounds.minX, bounds.maxX)
                val newEndY = (ry + stepY).coerceIn(bounds.minY, bounds.maxY)
                anchorX = newEndX
                anchorY = newEndY
                needsReanchor = true
                clamped = newEndX == bounds.minX || newEndX == bounds.maxX ||
                    newEndY == bounds.minY || newEndY == bounds.maxY
                return ViewStepResult(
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
        return ViewStepResult(
            anchorX = startX,
            anchorY = startY,
            endX = endX,
            endY = endY,
            needsReanchor = needsReanchor,
            clampedAtEdge = clamped
        )
    }
}
