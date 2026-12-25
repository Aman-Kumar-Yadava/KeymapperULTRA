package com.example.ui.custom

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import com.example.data.model.CustomCursorStyle

/**
 * Lightweight GPU-accelerated overlay view drawing KeyForge's custom gaming cursor.
 * Positioned solely via [setTranslationX] / [setTranslationY] and toggled via [setVisibility]
 * to eliminate layout passes, flicker, and duplicate cursor rendering.
 */
class CustomCursorOverlayView(context: Context) : View(context) {

    private var cursorStyle: CustomCursorStyle = CustomCursorStyle.ARROW
    private var cursorSizePx: Float = 28f * resources.displayMetrics.density
    private var accentColor: Int = Color.parseColor("#FF38BDF8")

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = accentColor
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E60B0F29")
    }
    private val whiteDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val shapePath = Path()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    fun desiredDimensionPx(): Int = cursorSizePx.toInt().coerceAtLeast(24)

    fun configure(style: CustomCursorStyle, sizeDp: Float, colorHex: String) {
        val density = resources.displayMetrics.density
        cursorStyle = style
        cursorSizePx = sizeDp.coerceIn(18f, 48f) * density
        val parsed = runCatching { Color.parseColor(colorHex) }
            .getOrDefault(Color.parseColor("#FF38BDF8"))
        accentColor = parsed or 0xFF000000.toInt()
        fillPaint.color = accentColor
        outlinePaint.strokeWidth = (1.8f * density).coerceAtLeast(2f)
        val dim = desiredDimensionPx()
        layoutParams?.let { lp ->
            if (lp.width != dim || lp.height != dim) {
                lp.width = dim
                lp.height = dim
                layoutParams = lp
            }
        }
        requestLayout()
        invalidate()
    }

    fun hotspotX(): Float = when (cursorStyle) {
        CustomCursorStyle.ARROW, CustomCursorStyle.GAMING_CHEVRON -> cursorSizePx * 0.14f
        CustomCursorStyle.CROSSHAIR_DOT, CustomCursorStyle.RING -> cursorSizePx * 0.5f
    }

    fun hotspotY(): Float = when (cursorStyle) {
        CustomCursorStyle.ARROW, CustomCursorStyle.GAMING_CHEVRON -> cursorSizePx * 0.10f
        CustomCursorStyle.CROSSHAIR_DOT, CustomCursorStyle.RING -> cursorSizePx * 0.5f
    }

    fun moveTo(xPx: Float, yPx: Float, visible: Boolean) {
        val safeX = if (xPx.isFinite()) xPx else 0f
        val safeY = if (yPx.isFinite()) yPx else 0f
        translationX = safeX - hotspotX()
        translationY = safeY - hotspotY()
        val desired = if (visible) VISIBLE else GONE
        val changed = visibility != desired
        if (changed) {
            visibility = desired
        }
        if (visible) {
            alpha = 1f
            if (changed || width == 0 || height == 0) {
                requestLayout()
                invalidate()
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dim = desiredDimensionPx()
        setMeasuredDimension(dim, dim)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat().coerceAtLeast(cursorSizePx)
        val h = height.toFloat().coerceAtLeast(cursorSizePx)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val pad = outlinePaint.strokeWidth
        fillPaint.style = Paint.Style.FILL
        outlinePaint.strokeWidth = (1.8f * resources.displayMetrics.density).coerceAtLeast(2f)
        outlinePaint.color = Color.parseColor("#E60B0F29")

        when (cursorStyle) {
            CustomCursorStyle.ARROW -> {
                shapePath.reset()
                shapePath.moveTo(w * 0.14f, h * 0.10f)
                shapePath.lineTo(w * 0.14f, h * 0.86f)
                shapePath.lineTo(w * 0.36f, h * 0.66f)
                shapePath.lineTo(w * 0.54f, h * 0.92f)
                shapePath.lineTo(w * 0.66f, h * 0.86f)
                shapePath.lineTo(w * 0.48f, h * 0.60f)
                shapePath.lineTo(w * 0.80f, h * 0.56f)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, outlinePaint)
            }
            CustomCursorStyle.GAMING_CHEVRON -> {
                shapePath.reset()
                shapePath.moveTo(w * 0.14f, h * 0.10f)
                shapePath.lineTo(w * 0.86f, h * 0.44f)
                shapePath.lineTo(w * 0.48f, h * 0.52f)
                shapePath.lineTo(w * 0.40f, h * 0.88f)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, outlinePaint)
            }
            CustomCursorStyle.CROSSHAIR_DOT -> {
                val arm = (w * 0.42f - pad).coerceAtLeast(4f)
                val gap = w * 0.14f
                outlinePaint.strokeWidth = (w * 0.14f).coerceAtLeast(3f)
                outlinePaint.color = Color.parseColor("#E60B0F29")
                canvas.drawLine(cx - arm, cy, cx - gap, cy, outlinePaint)
                canvas.drawLine(cx + gap, cy, cx + arm, cy, outlinePaint)
                canvas.drawLine(cx, cy - arm, cx, cy - gap, outlinePaint)
                canvas.drawLine(cx, cy + gap, cx, cy + arm, outlinePaint)
                fillPaint.strokeWidth = (w * 0.08f).coerceAtLeast(2f)
                fillPaint.style = Paint.Style.STROKE
                canvas.drawLine(cx - arm, cy, cx - gap, cy, fillPaint)
                canvas.drawLine(cx + gap, cy, cx + arm, cy, fillPaint)
                canvas.drawLine(cx, cy - arm, cx, cy - gap, fillPaint)
                canvas.drawLine(cx, cy + gap, cx, cy + arm, fillPaint)
                fillPaint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, (w * 0.10f).coerceAtLeast(2.5f), fillPaint)
                canvas.drawCircle(cx, cy, (w * 0.045f).coerceAtLeast(1.5f), whiteDotPaint)
            }
            CustomCursorStyle.RING -> {
                val radius = (w * 0.36f - pad).coerceAtLeast(4f)
                outlinePaint.strokeWidth = (w * 0.15f).coerceAtLeast(3f)
                canvas.drawCircle(cx, cy, radius, outlinePaint)
                fillPaint.style = Paint.Style.STROKE
                fillPaint.strokeWidth = (w * 0.08f).coerceAtLeast(2f)
                canvas.drawCircle(cx, cy, radius, fillPaint)
                fillPaint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, (w * 0.09f).coerceAtLeast(2f), fillPaint)
                canvas.drawCircle(cx, cy, (w * 0.04f).coerceAtLeast(1.2f), whiteDotPaint)
            }
        }
    }
}
