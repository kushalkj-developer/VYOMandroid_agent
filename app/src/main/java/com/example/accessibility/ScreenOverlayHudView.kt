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
 * Renders crisp numbered amber/gold badges, tap/swipe target highlight ripples,
 * and the gliding VYOM MK.II Agent Cursor reticle with action telemetry pills.
 */
class ScreenOverlayHudView(context: Context) : View(context) {

    private var badges: List<NumberedOverlayBadge> = emptyList()
    private var activePulse: TapHighlightPulse? = null
    private var pulseStartElapsedMs: Long = 0L

    private var cursorState: AgentCursorState = AgentCursorState()
    private var displayCursorX: Float = 540f
    private var displayCursorY: Float = 1100f
    private var glideStartX: Float = 540f
    private var glideStartY: Float = 1100f
    private var glideTargetX: Float = 540f
    private var glideTargetY: Float = 1100f
    private var glideStartElapsedMs: Long = 0L
    private var glideDurationMs: Long = 0L
    private var lastPulseToken: Long = 0L
    private var cursorClickPulseStartMs: Long = 0L
    private var cursorInitialized: Boolean = false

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

    private val reticleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val reticleRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }
    private val reticleTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val reticleCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val cursorBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(236, 15, 13, 10)
        style = Paint.Style.FILL
    }
    private val cursorBadgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val cursorBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10.5f * density
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val stemGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(120, 255, 193, 7)
        strokeWidth = 5.5f * density
    }
    private val stemCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(245, 255, 213, 79)
        strokeWidth = 2.4f * density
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

    fun updateAgentCursor(next: AgentCursorState) {
        val nowUptime = SystemClock.uptimeMillis()
        if (!cursorInitialized) {
            cursorInitialized = true
            displayCursorX = next.x
            displayCursorY = next.y
            glideStartX = next.x
            glideStartY = next.y
            glideTargetX = next.x
            glideTargetY = next.y
            glideDurationMs = 0L
        } else if (next.glideDurationMs > 0L && (next.x != glideTargetX || next.y != glideTargetY)) {
            glideStartX = displayCursorX
            glideStartY = displayCursorY
            glideTargetX = next.x
            glideTargetY = next.y
            glideStartElapsedMs = nowUptime
            glideDurationMs = next.glideDurationMs
        } else if (next.glideDurationMs <= 0L) {
            displayCursorX = next.x
            displayCursorY = next.y
            glideStartX = next.x
            glideStartY = next.y
            glideTargetX = next.x
            glideTargetY = next.y
            glideDurationMs = 0L
        }

        if (next.pulseToken != lastPulseToken) {
            lastPulseToken = next.pulseToken
            cursorClickPulseStartMs = nowUptime
        }
        cursorState = next
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()
        val nowUptime = SystemClock.uptimeMillis()
        var needsNextFrame = false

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

        val pulse = activePulse
        if (pulse != null) {
            val elapsed = nowUptime - pulseStartElapsedMs
            val durationMs = 550L
            if (elapsed > durationMs) {
                activePulse = null
            } else {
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
                needsNextFrame = true
            }
        }

        // Render MK.II Agent Cursor Reticle when visible & not owned by Air Hand Mouse
        val cs = cursorState
        if (cs.isReticleVisible && !cs.airMouseOwnsReticle) {
            if (glideDurationMs > 0L) {
                val rawT = ((nowUptime - glideStartElapsedMs).toFloat() / glideDurationMs.toFloat()).coerceIn(0f, 1f)
                val eased = 1f - (1f - rawT) * (1f - rawT) * (1f - rawT) // cubic-out
                displayCursorX = glideStartX + (glideTargetX - glideStartX) * eased
                displayCursorY = glideStartY + (glideTargetY - glideStartY) * eased
                if (rawT < 1f) {
                    needsNextFrame = true
                } else {
                    glideDurationMs = 0L
                }
            }

            val cx = displayCursorX - offsetX
            val cy = displayCursorY - offsetY
            val primaryRgb = if (cs.isAlertTone) Triple(255, 82, 82) else Triple(255, 193, 7)
            val accentRgb = if (cs.isAlertTone) Triple(255, 160, 160) else Triple(255, 224, 130)

            // Soft outer halo
            val baseRadius = when {
                cs.isClicking -> 15f * density
                cs.isDraggingOrScrolling -> 24f * density
                else -> 18f * density
            }
            reticleGlowPaint.color = Color.argb(
                if (cs.isDraggingOrScrolling) 62 else 40,
                primaryRgb.first,
                primaryRgb.second,
                primaryRgb.third,
            )
            canvas.drawCircle(cx, cy, baseRadius + 9f * density, reticleGlowPaint)

            // Click pulse wave
            val clickElapsed = nowUptime - cursorClickPulseStartMs
            if (cursorClickPulseStartMs > 0L && clickElapsed in 0L..420L) {
                val ct = clickElapsed / 420f
                val alpha = ((1f - ct) * 230).toInt().coerceIn(0, 255)
                rippleStrokePaint.color = Color.argb(alpha, primaryRgb.first, primaryRgb.second, primaryRgb.third)
                canvas.drawCircle(cx, cy, (14f + 30f * ct) * density, rippleStrokePaint)
                needsNextFrame = true
            }

            // Outer ring
            reticleRingPaint.color = Color.argb(235, primaryRgb.first, primaryRgb.second, primaryRgb.third)
            canvas.drawCircle(cx, cy, baseRadius, reticleRingPaint)

            // Crosshair ticks
            reticleTickPaint.color = Color.argb(230, accentRgb.first, accentRgb.second, accentRgb.third)
            val innerGap = baseRadius * 0.56f
            val outerTick = baseRadius + 6f * density
            canvas.drawLine(cx - outerTick, cy, cx - innerGap, cy, reticleTickPaint)
            canvas.drawLine(cx + innerGap, cy, cx + outerTick, cy, reticleTickPaint)
            canvas.drawLine(cx, cy - outerTick, cx, cy - innerGap, reticleTickPaint)
            canvas.drawLine(cx, cy + innerGap, cx, cy + outerTick, reticleTickPaint)

            // Typing caret or center dot
            if (cs.isTyping) {
                val blinkOn = ((nowUptime / 350L) % 2L) == 0L
                if (blinkOn) {
                    val halfCaret = 9f * density
                    canvas.drawLine(cx, cy - halfCaret, cx, cy + halfCaret, reticleTickPaint)
                }
                needsNextFrame = true
            } else {
                reticleCorePaint.color = Color.argb(245, accentRgb.first, accentRgb.second, accentRgb.third)
                canvas.drawCircle(cx, cy, 3.6f * density, reticleCorePaint)
            }

            // Connected permission stem OR edge-aware action badge pill
            val activePermission = cs.permissionPrompt
            if (activePermission != null) {
                val estBoxW = (196f * density).toInt()
                val estBoxH = (56f * density).toInt()
                val anchor = AgentCursorController.computePermissionBoxAnchor(
                    cursorX = displayCursorX,
                    cursorY = displayCursorY,
                    boxWidthPx = estBoxW,
                    boxHeightPx = estBoxH,
                    screenWidthPx = (if (width > 0) width else cs.screenWidth),
                    screenHeightPx = (if (height > 0) height else cs.screenHeight),
                    density = density,
                )
                val sx = anchor.connectorStartX - offsetX
                val sy = anchor.connectorStartY - offsetY
                val ex = anchor.connectorEndX - offsetX
                val ey = anchor.connectorEndY - offsetY
                canvas.drawLine(sx, sy, ex, ey, stemGlowPaint)
                canvas.drawLine(sx, sy, ex, ey, stemCorePaint)
                reticleCorePaint.color = Color.argb(255, 255, 224, 130)
                canvas.drawCircle(sx, sy, 3.2f * density, reticleCorePaint)
                canvas.drawCircle(ex, ey, 4.0f * density, reticleCorePaint)
            } else {
                val badgeText = cs.actionBadge
                val showBadge = badgeText.isNotEmpty() &&
                    (cs.badgeExpiresAtMs <= 0L || System.currentTimeMillis() < cs.badgeExpiresAtMs)
                if (showBadge) {
                    cursorBadgeTextPaint.color = Color.rgb(accentRgb.first, accentRgb.second, accentRgb.third)
                    cursorBadgeBorderPaint.color = Color.argb(220, primaryRgb.first, primaryRgb.second, primaryRgb.third)
                    val bw = (cursorBadgeTextPaint.measureText(badgeText) + 18f * density).coerceAtLeast(52f * density)
                    val bh = 22f * density
                    val left = (cx - bw / 2f).coerceIn(6f * density, (width - bw - 6f * density).coerceAtLeast(6f * density))
                    val placeAbove = cy > height * 0.16f
                    val top = if (placeAbove) {
                        (cy - baseRadius - bh - 12f * density).coerceAtLeast(6f * density)
                    } else {
                        (cy + baseRadius + 12f * density).coerceAtMost((height - bh - 6f * density).coerceAtLeast(6f * density))
                    }
                    val bRect = RectF(left, top, left + bw, top + bh)
                    canvas.drawRoundRect(bRect, 11f * density, 11f * density, cursorBadgeBgPaint)
                    canvas.drawRoundRect(bRect, 11f * density, 11f * density, cursorBadgeBorderPaint)
                    val fm = cursorBadgeTextPaint.fontMetrics
                    val baseline = bRect.centerY() - (fm.ascent + fm.descent) / 2f
                    canvas.drawText(badgeText, bRect.centerX(), baseline, cursorBadgeTextPaint)
                }
            }
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }
}
