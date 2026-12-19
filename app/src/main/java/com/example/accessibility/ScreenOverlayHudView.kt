package com.example.accessibility

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View

/**
 * Lightweight HUD overlay drawn over any app via TYPE_ACCESSIBILITY_OVERLAY.
 * Renders crisp numbered amber/gold badges and tap/swipe target highlight ripples.
 */
class ScreenOverlayHudView(context: Context) : View(context) {

    private var badges: List<NumberedOverlayBadge> = emptyList()
    private var activePulse: TapHighlightPulse? = null
    private var pulseStartElapsedMs: Long = 0L

    private val density = resources.displayMetrics.density

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(232, 16, 14, 10)
        style = Paint.Style.FILL
    }
    private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 193, 7)
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 224, 130)
        textSize = 13f * density
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val targetOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 255, 160, 0)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val rippleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val rippleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun updateBadges(newBadges: List<NumberedOverlayBadge>) {
        badges = newBadges
        invalidate()
    }

    fun triggerPulse(pulse: TapHighlightPulse) {
        activePulse = pulse
        pulseStartElapsedMs = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()

        val pillRadius = 11f * density
        val minPillW = 24f * density
        val pillH = 22f * density

        for (badge in badges) {
            val cx = badge.centerX - offsetX
            val cy = badge.centerY - offsetY
            val boxW = badge.width.toFloat().coerceAtLeast(24f * density)
            val boxH = badge.height.toFloat().coerceAtLeast(24f * density)
            val boxRect = RectF(cx - boxW / 2f, cy - boxH / 2f, cx + boxW / 2f, cy + boxH / 2f)
            canvas.drawRoundRect(boxRect, 8f * density, 8f * density, targetOutlinePaint)

            val numStr = badge.number.toString()
            val textW = badgeTextPaint.measureText(numStr) + 12f * density
            val pillW = maxOf(minPillW, textW)
            val pillLeft = (cx - pillW / 2f).coerceIn(4f * density, (width - pillW - 4f * density).coerceAtLeast(4f * density))
            val pillTop = (cy - pillH / 2f).coerceIn(4f * density, (height - pillH - 4f * density).coerceAtLeast(4f * density))
            val pillRect = RectF(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH)

            canvas.drawRoundRect(pillRect, pillRadius, pillRadius, badgeBgPaint)
            canvas.drawRoundRect(pillRect, pillRadius, pillRadius, badgeBorderPaint)

            val fm = badgeTextPaint.fontMetrics
            val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(numStr, pillRect.centerX(), baseline, badgeTextPaint)
        }

        val pulse = activePulse ?: return
        val elapsed = SystemClock.uptimeMillis() - pulseStartElapsedMs
        val durationMs = 550L
        if (elapsed > durationMs) {
            activePulse = null
            return
        }
        val t = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val alpha = ((1f - t) * 235).toInt().coerceIn(0, 255)
        val sx = pulse.x - offsetX
        val sy = pulse.y - offsetY

        rippleStrokePaint.color = Color.argb(alpha, 255, 202, 40)
        rippleFillPaint.color = Color.argb((alpha * 0.25f).toInt(), 255, 160, 0)

        if (pulse.endX != null && pulse.endY != null) {
            val ex = pulse.endX - offsetX
            val ey = pulse.endY - offsetY
            canvas.drawLine(sx, sy, ex, ey, rippleStrokePaint)
            val rEnd = (10f + 22f * t) * density
            canvas.drawCircle(ex, ey, rEnd, rippleFillPaint)
            canvas.drawCircle(ex, ey, rEnd, rippleStrokePaint)
        } else {
            val radius = (12f + 34f * t) * density
            canvas.drawCircle(sx, sy, radius, rippleFillPaint)
            canvas.drawCircle(sx, sy, radius, rippleStrokePaint)
        }

        postInvalidateOnAnimation()
    }
}
