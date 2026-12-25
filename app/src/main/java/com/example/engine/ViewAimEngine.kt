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
    private var lastConsumeMs: Long = 0L

    // Seamless Fire + View handoff overrides (while active, deltas & smoothing stay continuous).
    private var fireViewOverrideActive: Boolean = false
    private var overrideAnchorX: Float? = null
    private var overrideAnchorY: Float? = null
    private var overrideBounds: ViewFrameBounds? = null
    private var overrideSensX: Int? = null
    private var overrideSensY: Int? = null
    private var overrideInvertX: Boolean? = null
    private var overrideInvertY: Boolean? = null
    private var overrideCameraSpeed: Float? = null
    private var overrideSmoothAim: Boolean? = null
    private var overridePreventLiftAtEdge: Boolean = false

    fun configure(screenWidth: Int, screenHeight: Int, viewNode: KeyNode?) {
        val resolved = viewNode?.resolveControlConfig() as? FpsViewConfig
        configureFromConfig(screenWidth, screenHeight, resolved)
    }

    fun configureFromConfig(screenWidth: Int, screenHeight: Int, config: FpsViewConfig?) = synchronized(lock) {
        this.screenWidth = screenWidth.coerceAtLeast(100)
        this.screenHeight = screenHeight.coerceAtLeast(100)
        this.viewConfig = config
        if (!fireViewOverrideActive) {
            resetAnchorLocked()
        }
    }

    /**
     * Switches camera steering from the FPS View anchor to a Fire + View button anchor
     * WITHOUT clearing pending mouse deltas or smoothing velocity, guaranteeing a seamless transition.
     */
    fun beginFireViewHandoff(
        fireXRatio: Float,
        fireYRatio: Float,
        useViewSensitivity: Boolean,
        sensitivityX: Int,
        sensitivityY: Int,
        invertX: Boolean,
        invertY: Boolean,
        cameraSpeed: Float,
        smoothAimCurve: Boolean,
        keepFiringAtEdge: Boolean,
        customDragBounds: Boolean,
        boundsLeft: Float,
        boundsTop: Float,
        boundsRight: Float,
        boundsBottom: Float
    ): Pair<Float, Float> = synchronized(lock) {
        val ax = fireXRatio.coerceIn(0.03f, 0.97f) * screenWidth
        val ay = fireYRatio.coerceIn(0.05f, 0.95f) * screenHeight

        val rawMinX: Float
        val rawMaxX: Float
        val rawMinY: Float
        val rawMaxY: Float
        if (customDragBounds) {
            val l = boundsLeft.coerceIn(0.02f, 0.85f)
            val r = boundsRight.coerceIn(l + 0.10f, 0.98f)
            val t = boundsTop.coerceIn(0.02f, 0.80f)
            val b = boundsBottom.coerceIn(t + 0.10f, 0.98f)
            rawMinX = l * screenWidth
            rawMaxX = r * screenWidth
            rawMinY = t * screenHeight
            rawMaxY = b * screenHeight
        } else {
            rawMinX = screenWidth * 0.06f
            rawMaxX = screenWidth * 0.96f
            rawMinY = screenHeight * 0.06f
            rawMaxY = screenHeight * 0.94f
        }

        // Guarantee the placed fire button is always inside the active drag bounds.
        val bounds = ViewFrameBounds(
            minX = minOf(rawMinX, ax - 8f).coerceAtLeast(4f),
            maxX = maxOf(rawMaxX, ax + 8f).coerceAtMost(screenWidth - 4f),
            minY = minOf(rawMinY, ay - 8f).coerceAtLeast(4f),
            maxY = maxOf(rawMaxY, ay + 8f).coerceAtMost(screenHeight - 4f)
        )

        fireViewOverrideActive = true
        overrideAnchorX = ax
        overrideAnchorY = ay
        overrideBounds = bounds
        if (useViewSensitivity) {
            overrideSensX = null
            overrideSensY = null
            overrideInvertX = null
            overrideInvertY = null
            overrideCameraSpeed = null
            overrideSmoothAim = null
        } else {
            overrideSensX = sensitivityX.coerceIn(1, 1000)
            overrideSensY = sensitivityY.coerceIn(1, 1000)
            overrideInvertX = invertX
            overrideInvertY = invertY
            overrideCameraSpeed = cameraSpeed.coerceIn(0.3f, 2.5f)
            overrideSmoothAim = smoothAimCurve
        }
        overridePreventLiftAtEdge = keepFiringAtEdge

        // Move anchor immediately to (ax, ay) while preserving pendingRelX/Y, smoothedDx/Y, and lastConsumeMs.
        anchorX = ax
        anchorY = ay
        initialized = true
        ax to ay
    }

    /**
     * Ends Fire + View steering and restores the normal FPS View anchor WITHOUT clearing
     * pending mouse deltas or smoothing velocity, so camera tracking resumes with zero hitch.
     */
    fun endFireViewHandoff() = synchronized(lock) {
        if (!fireViewOverrideActive) return@synchronized
        fireViewOverrideActive = false
        overrideAnchorX = null
        overrideAnchorY = null
        overrideBounds = null
        overrideSensX = null
        overrideSensY = null
        overrideInvertX = null
        overrideInvertY = null
        overrideCameraSpeed = null
        overrideSmoothAim = null
        overridePreventLiftAtEdge = false
        val (ax, ay) = defaultAnchorLocked()
        anchorX = ax
        anchorY = ay
        initialized = true
    }

    fun isFireViewHandoffActive(): Boolean = synchronized(lock) {
        fireViewOverrideActive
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
        lastConsumeMs = 0L
    }

    fun hasPendingDelta(): Boolean = synchronized(lock) {
        abs(pendingRelX) >= 0.5f || abs(pendingRelY) >= 0.5f
    }

    fun frameBounds(): ViewFrameBounds = synchronized(lock) {
        frameBoundsLocked()
    }

    private fun frameBoundsLocked(): ViewFrameBounds {
        overrideBounds?.let { return it }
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
                minX = screenWidth * 0.52f,
                maxX = screenWidth * 0.96f,
                minY = screenHeight * 0.12f,
                maxY = screenHeight * 0.88f
            )
        }
    }

    fun defaultAnchor(): Pair<Float, Float> = synchronized(lock) {
        defaultAnchorLocked()
    }

    private fun defaultAnchorLocked(): Pair<Float, Float> {
        val ox = overrideAnchorX
        val oy = overrideAnchorY
        if (fireViewOverrideActive && ox != null && oy != null) {
            return ox to oy
        }
        val cfg = viewConfig
        val bounds = frameBoundsLocked()
        val rawX = cfg?.anchorXRatio ?: 0.74f
        val safeXRatio = if (cfg?.customViewFrame == true) {
            rawX.coerceIn((bounds.minX / screenWidth) + 0.02f, (bounds.maxX / screenWidth) - 0.02f)
        } else if (rawX < 0.52f) {
            // Preserve the user's requirement: placing the VIEW badge on the left half still aims on the right half.
            0.74f
        } else {
            rawX.coerceIn(0.55f, 0.88f)
        }
        val safeYRatio = (cfg?.anchorYRatio ?: 0.48f)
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
        lastConsumeMs = 0L
        initialized = true
    }

    /**
     * Consumes accumulated raw deltas and computes the next virtual touch camera move.
     */
    fun consumeStep(
        sensitivitySwitched: Boolean,
        overrideSensX: Int? = null,
        overrideSensY: Int? = null,
        nowMs: Long = 0L
    ): ViewStepResult? = synchronized(lock) {
        val rawDx0 = pendingRelX
        val rawDy0 = pendingRelY
        if (abs(rawDx0) < 0.5f && abs(rawDy0) < 0.5f) return@synchronized null
        pendingRelX = 0f
        pendingRelY = 0f

        if (!initialized) resetAnchorLocked()

        // Reset stale smoothing momentum after an idle pause so the next flick starts crisp.
        if (nowMs > 0L && lastConsumeMs > 0L && (nowMs - lastConsumeMs) >= 80L) {
            smoothedDx = 0f
            smoothedDy = 0f
        }
        if (nowMs > 0L) lastConsumeMs = nowMs

        val cfg = viewConfig
        val effInvertX = this.overrideInvertX ?: (cfg?.invertX == true)
        val effInvertY = this.overrideInvertY ?: (cfg?.invertY == true)
        val rawDx = if (effInvertX) -rawDx0 else rawDx0
        val rawDy = if (effInvertY) -rawDy0 else rawDy0

        val baseSensX = this.overrideSensX ?: (overrideSensX ?: if (sensitivitySwitched) {
            cfg?.switchedSensitivityX ?: 260
        } else {
            cfg?.sensitivityX ?: 110
        })
        val baseSensY = this.overrideSensY ?: (overrideSensY ?: if (sensitivitySwitched) {
            cfg?.switchedSensitivityY ?: 260
        } else {
            cfg?.sensitivityY ?: 110
        })
        val sensX = baseSensX.coerceIn(1, 1000)
        val sensY = baseSensY.coerceIn(1, 1000)

        // Velocity magnitude for acceleration & counter-acceleration curves
        val mag = sqrt(rawDx * rawDx + rawDy * rawDy)
        val accelSetting = (cfg?.mouseAcceleration ?: 0f).coerceIn(0f, 3.0f)
        val accelGain = if (accelSetting > 0.01f) {
            1f + (mag / 45f).coerceAtMost(2.5f) * accelSetting * 0.45f
        } else 1f

        val counterAccel = (cfg?.counterAcceleration ?: 0f).coerceIn(0f, 15f)
        // Mild damping so fast flicks stay controlled without feeling sluggish or rubbery.
        val dampingFactor = 1f / (1f + (counterAccel * 0.02f) * (mag / 48f).coerceAtMost(1.5f))

        val camSpeed = (this.overrideCameraSpeed ?: (cfg?.cameraSpeed ?: 1.0f)).coerceIn(0.3f, 2.5f)
        val baseScale = 1.45f * camSpeed * accelGain * dampingFactor
        val targetDx = rawDx * (sensX / 100f) * baseScale
        val targetDy = rawDy * (sensY / 100f) * baseScale

        val effSmooth = this.overrideSmoothAim ?: (cfg?.smoothAimCurve != false)
        val stepX: Float
        val stepY: Float
        if (effSmooth) {
            // Reset per-axis accumulator immediately on direction reversal so left/right snaps feel instant.
            val prevX = if (targetDx * smoothedDx < 0f) 0f else smoothedDx
            val prevY = if (targetDy * smoothedDy < 0f) 0f else smoothedDy
            smoothedDx = prevX * 0.18f + targetDx * 0.82f
            smoothedDy = prevY * 0.18f + targetDy * 0.82f
            stepX = smoothedDx
            stepY = smoothedDy
        } else {
            smoothedDx = targetDx
            smoothedDy = targetDy
            stepX = targetDx
            stepY = targetDy
        }

        val bounds = frameBoundsLocked()
        val preventFreeze = !fireViewOverrideActive && (cfg?.preventViewFreeze != false)
        val margin = if (preventFreeze) 28f else 0f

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
            if (fireViewOverrideActive && overridePreventLiftAtEdge) {
                // Keep firing continuously without lifting the virtual finger at the screen edge.
                endX = endX.coerceIn(bounds.minX, bounds.maxX)
                endY = endY.coerceIn(bounds.minY, bounds.maxY)
                clamped = true
            } else if (fireViewOverrideActive || preventFreeze || cfg?.onlyReleaseAtEdge != true) {
                val (rx, ry) = defaultAnchorLocked()
                val maxStepX = ((bounds.maxX - bounds.minX) * 0.42f).coerceAtLeast(32f)
                val maxStepY = ((bounds.maxY - bounds.minY) * 0.42f).coerceAtLeast(32f)
                val safeStepX = stepX.coerceIn(-maxStepX, maxStepX)
                val safeStepY = stepY.coerceIn(-maxStepY, maxStepY)
                val newEndX = (rx + safeStepX).coerceIn(bounds.minX, bounds.maxX)
                val newEndY = (ry + safeStepY).coerceIn(bounds.minY, bounds.maxY)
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
