package com.example.live

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Gemini / ChatGPT-style Lower-Screen Floating Live Orb overlay rendered via WindowManager.
 *
 * Uses compact WRAP_CONTENT bounds with FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL so all
 * touches, scrolling, and keyboard input outside the orb dock pass straight through to apps
 * underneath. NEVER covers the screen with a full-screen invisible layer.
 */
class LowerScreenOrbOverlay(
    private val context: Context,
    private val onOrbTap: () -> Unit,
    private val onMuteToggle: () -> Unit,
    private val onEndLive: () -> Unit,
    private val onOpenFullApp: () -> Unit,
    private val onOrbLongPress: () -> Unit = {},
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var rootView: LinearLayout? = null
    private var captionView: TextView? = null
    private var dockRow: LinearLayout? = null
    private var orbView: FloatingOrbCanvasView? = null
    private var muteBtn: ImageButton? = null
    private var endBtn: ImageButton? = null
    private var openAppBtn: ImageButton? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isShowing = false
    private var currentSnapshot = LiveSessionSnapshot()
    private var controlsExpanded = false
    private var currentOrbDiameterDp = FloatingOrbSize.STANDARD.diameterDp

    private val autoCollapseRunnable = Runnable {
        if (controlsExpanded) {
            controlsExpanded = false
            LiveSessionController.setControlsExpanded(false)
            applyControlsVisibility()
        }
    }

    fun updateSnapshot(snapshot: LiveSessionSnapshot) {
        currentSnapshot = snapshot
        mainHandler.post {
            if (!snapshot.shouldShowOverlay || !canDrawOverlays()) {
                hideInternal()
                return@post
            }
            if (!isShowing) {
                showInternal(snapshot)
            } else {
                bindSnapshot(snapshot)
            }
        }
    }

    fun hide() {
        mainHandler.post { hideInternal() }
    }

    fun isVisible(): Boolean = isShowing

    private fun canDrawOverlays(): Boolean =
        try {
            Settings.canDrawOverlays(context)
        } catch (_: Exception) {
            false
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun showInternal(snapshot: LiveSessionSnapshot) {
        if (isShowing || !canDrawOverlays()) return

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        val caption = TextView(context).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Color.parseColor("#F5E6C8"))
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#E60D0D10"))
                setStroke(dp(1), Color.parseColor("#55FFB300"))
            }
            maxWidth = (context.resources.displayMetrics.widthPixels * 0.78f).roundToInt()
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        val captionLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = dp(8)
        }
        root.addView(caption, captionLp)

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(48).toFloat()
                setColor(Color.parseColor("#CC0A0A0D"))
                setStroke(dp(1), Color.parseColor("#44FFB300"))
            }
        }

        val mute = createMiniButton(
            iconRes = android.R.drawable.ic_btn_speak_now,
            contentDesc = "Mute or unmute microphone",
            bgColor = Color.parseColor("#2A2210"),
            tintColor = Color.parseColor("#FFCA28"),
        ) {
            scheduleAutoCollapse()
            onMuteToggle()
        }

        val end = createMiniButton(
            iconRes = android.R.drawable.ic_menu_close_clear_cancel,
            contentDesc = "End live session",
            bgColor = Color.parseColor("#381214"),
            tintColor = Color.parseColor("#FF5252"),
        ) {
            mainHandler.removeCallbacks(autoCollapseRunnable)
            onEndLive()
        }

        val openApp = createMiniButton(
            iconRes = android.R.drawable.ic_menu_view,
            contentDesc = "Open full Z.I.O app",
            bgColor = Color.parseColor("#1D1D22"),
            tintColor = Color.parseColor("#F5E6C8"),
        ) {
            mainHandler.removeCallbacks(autoCollapseRunnable)
            onOpenFullApp()
        }

        val diameterPx = dp(snapshot.overlaySettings.floatingOrbSize.diameterDp)
        val orb = FloatingOrbCanvasView(context)
        val orbContainer = FrameLayout(context).apply {
            contentDescription = "Z.I.O Live Orb. Tap to toggle mute and controls, drag to move, swipe down to end."
            addView(orb, FrameLayout.LayoutParams(diameterPx, diameterPx, Gravity.CENTER))
        }

        val leftLp = LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(8) }
        val rightLp = LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(8) }
        val endLp = LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(6) }

        row.addView(mute, leftLp)
        row.addView(
            orbContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        row.addView(openApp, rightLp)
        row.addView(end, endLp)

        root.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(snapshot.overlaySettings.floatingOrbBottomMarginDp + 24)
        }

        attachOrbGestures(orbContainer, params)

        rootView = root
        captionView = caption
        dockRow = row
        orbView = orb
        muteBtn = mute
        endBtn = end
        openAppBtn = openApp
        layoutParams = params
        controlsExpanded = snapshot.controlsExpanded
        currentOrbDiameterDp = snapshot.overlaySettings.floatingOrbSize.diameterDp

        try {
            windowManager.addView(root, params)
            isShowing = true
            bindSnapshot(snapshot)
        } catch (_: Exception) {
            rootView = null
            layoutParams = null
            isShowing = false
        }
    }

    private fun hideInternal() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        orbView?.stopAnimation()
        val view = rootView
        if (view != null && isShowing) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
                try {
                    windowManager.removeView(view)
                } catch (_: Exception) {
                    // Already detached.
                }
            }
        }
        rootView = null
        captionView = null
        dockRow = null
        orbView = null
        muteBtn = null
        endBtn = null
        openAppBtn = null
        layoutParams = null
        isShowing = false
    }

    private fun bindSnapshot(snapshot: LiveSessionSnapshot) {
        controlsExpanded = snapshot.controlsExpanded

        // Caption pill
        val showCaption = snapshot.overlaySettings.showLiveSubtitlePill &&
            snapshot.liveCaptionText.isNotBlank()
        captionView?.apply {
            visibility = if (showCaption) View.VISIBLE else View.GONE
            if (showCaption) {
                text = snapshot.liveCaptionText
                alpha = if (snapshot.isWhisperMode) 0.72f else 0.96f
            }
            (background as? GradientDrawable)?.setStroke(
                dp(1),
                if (snapshot.isWhisperMode) Color.parseColor("#33B27A00") else Color.parseColor("#55FFB300"),
            )
        }

        // Orb size update
        val desiredDp = snapshot.overlaySettings.floatingOrbSize.diameterDp
        if (desiredDp != currentOrbDiameterDp) {
            currentOrbDiameterDp = desiredDp
            orbView?.layoutParams = FrameLayout.LayoutParams(dp(desiredDp), dp(desiredDp), Gravity.CENTER)
            orbView?.requestLayout()
        }

        // Dock styling
        (dockRow?.background as? GradientDrawable)?.apply {
            setColor(
                if (snapshot.isWhisperMode) Color.parseColor("#A60A0A0D")
                else if (controlsExpanded) Color.parseColor("#E60A0A0D")
                else Color.parseColor("#990A0A0D"),
            )
            setStroke(
                dp(1),
                when {
                    !controlsExpanded -> Color.TRANSPARENT
                    snapshot.isWhisperMode -> Color.parseColor("#33B27A00")
                    else -> Color.parseColor("#55FFB300")
                },
            )
        }

        // Mute button icon tint
        muteBtn?.setColorFilter(
            if (snapshot.phase == LiveSessionPhase.MUTED) Color.parseColor("#FF5252")
            else if (snapshot.isWhisperMode) Color.parseColor("#C9972C")
            else Color.parseColor("#FFCA28"),
        )

        orbView?.updateState(
            phase = snapshot.phase,
            audioLevel = snapshot.audioLevel,
            whisperMode = snapshot.isWhisperMode,
        )
        applyControlsVisibility()
    }

    private fun applyControlsVisibility() {
        val vis = if (controlsExpanded) View.VISIBLE else View.GONE
        muteBtn?.visibility = vis
        endBtn?.visibility = vis
        openAppBtn?.visibility = vis
        if (controlsExpanded) {
            scheduleAutoCollapse()
        } else {
            mainHandler.removeCallbacks(autoCollapseRunnable)
        }
    }

    private fun scheduleAutoCollapse() {
        mainHandler.removeCallbacks(autoCollapseRunnable)
        mainHandler.postDelayed(autoCollapseRunnable, 5500L)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOrbGestures(target: View, params: WindowManager.LayoutParams) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var longPressFired = false
        val dismissThresholdPx = dp(85).toFloat()
        val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong().coerceAtLeast(450L)
        val longPressRunnable = Runnable {
            if (!dragging) {
                longPressFired = true
                onOrbLongPress()
            }
        }

        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    longPressFired = false
                    mainHandler.removeCallbacks(longPressRunnable)
                    mainHandler.postDelayed(longPressRunnable, longPressTimeoutMs)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (dragging) {
                        val metrics = context.resources.displayMetrics
                        val maxX = (metrics.widthPixels / 2) - dp(40)
                        val maxY = metrics.heightPixels - dp(160)
                        params.x = (startX + dx).roundToInt().coerceIn(-maxX, maxX)
                        params.y = (startY - dy).roundToInt().coerceIn(0, maxY)
                        rootView?.let { v ->
                            if (isShowing) {
                                try {
                                    windowManager.updateViewLayout(v, params)
                                } catch (_: Exception) {
                                    // Ignored during detach.
                                }
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    val dyDown = event.rawY - downRawY
                    if (longPressFired) {
                        return@setOnTouchListener true
                    } else if (dragging && dyDown >= dismissThresholdPx) {
                        // Swipe down toward bottom edge dismisses overlay and releases mic.
                        mainHandler.removeCallbacks(autoCollapseRunnable)
                        onEndLive()
                    } else if (!dragging) {
                        // Single tap: toggle controls reveal + immediate mute/barge-in action.
                        controlsExpanded = !controlsExpanded
                        LiveSessionController.setControlsExpanded(controlsExpanded)
                        applyControlsVisibility()
                        onOrbTap()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
        }
    }

    private fun createMiniButton(
        iconRes: Int,
        contentDesc: String,
        bgColor: Int,
        tintColor: Int,
        onClick: () -> Unit,
    ): ImageButton {
        return ImageButton(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = contentDesc
            setColorFilter(tintColor)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
                setStroke(dp(1), Color.parseColor("#44FFB300"))
            }
            visibility = View.GONE
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}

/**
 * Lightweight 60fps native Canvas orb matching Z.I.O's dark obsidian + amber/gold aesthetic
 * (and dimmed stealth amber when Whisper Mode is active).
 */
private class FloatingOrbCanvasView(context: Context) : View(context) {
    private var phase: LiveSessionPhase = LiveSessionPhase.LISTENING
    private var targetLevel: Float = 0f
    private var smoothedLevel: Float = 0f
    private var whisperMode: Boolean = false
    private var animTime = 0f
    private var running = false

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            animTime += 0.045f
            smoothedLevel += (targetLevel - smoothedLevel) * 0.22f
            invalidate()
            postDelayed(this, 32L)
        }
    }

    fun updateState(phase: LiveSessionPhase, audioLevel: Float, whisperMode: Boolean) {
        this.phase = phase
        this.targetLevel = audioLevel.coerceIn(0f, 100f)
        this.whisperMode = whisperMode
        if (!running) {
            running = true
            post(frameRunnable)
        }
        invalidate()
    }

    fun stopAnimation() {
        running = false
        removeCallbacks(frameRunnable)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!running) {
            running = true
            post(frameRunnable)
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val baseRadius = (minOf(w, h) * 0.34f)
        val levelFactor = smoothedLevel / 100f
        val alphaScale = if (whisperMode) 0.45f else 1.0f

        val pulse = when (phase) {
            LiveSessionPhase.LISTENING -> 0.06f * sin(animTime * 2.2f) + levelFactor * 0.16f
            LiveSessionPhase.SPEAKING -> 0.08f * sin(animTime * 4.5f) + levelFactor * 0.20f
            LiveSessionPhase.THINKING -> 0.04f * sin(animTime * 3.0f)
            else -> 0f
        }
        val radius = baseRadius * (1f + pulse)

        val primaryColor = when {
            phase == LiveSessionPhase.MUTED -> Color.parseColor("#8A4E4E")
            whisperMode -> Color.parseColor("#B27A00")
            else -> Color.parseColor("#FFB300")
        }
        val brightColor = when {
            phase == LiveSessionPhase.MUTED -> Color.parseColor("#B87070")
            whisperMode -> Color.parseColor("#D49B2A")
            else -> Color.parseColor("#FFE082")
        }

        // Ambient halo glow
        val glowAlpha = ((if (phase == LiveSessionPhase.MUTED) 45 else 110) * alphaScale).roundToInt()
        glowPaint.shader = RadialGradient(
            cx,
            cy,
            radius * 1.95f,
            intArrayOf(
                Color.argb(glowAlpha, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                Color.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius * 1.95f, glowPaint)

        // Obsidian sphere with amber rim
        corePaint.shader = RadialGradient(
            cx - radius * 0.25f,
            cy - radius * 0.25f,
            radius * 1.2f,
            intArrayOf(
                brightColor,
                primaryColor,
                Color.parseColor("#2A1D04"),
                Color.parseColor("#0C0C0F"),
            ),
            floatArrayOf(0f, 0.35f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius, corePaint)

        // Outer state ring
        val ringR = radius * 1.24f
        arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        ringPaint.strokeWidth = baseRadius * 0.14f

        when (phase) {
            LiveSessionPhase.THINKING -> {
                ringPaint.shader = SweepGradient(
                    cx,
                    cy,
                    intArrayOf(Color.TRANSPARENT, primaryColor, brightColor, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 0.7f, 1f),
                )
                val startDeg = (animTime * 95f) % 360f
                canvas.drawArc(arcRect, startDeg, 220f, false, ringPaint)
                ringPaint.shader = null
            }

            LiveSessionPhase.SPEAKING -> {
                ringPaint.shader = null
                ringPaint.color = Color.argb((190 * alphaScale).roundToInt(), Color.red(brightColor), Color.green(brightColor), Color.blue(brightColor))
                val waveCount = 3
                for (i in 0 until waveCount) {
                    val angle = animTime * 2.5f + i * (Math.PI.toFloat() * 2f / waveCount)
                    val offset = ringR + (baseRadius * 0.12f * sin(animTime * 5f + i))
                    val px = cx + cos(angle) * offset
                    val py = cy + sin(angle) * offset
                    canvas.drawCircle(px, py, baseRadius * 0.12f, ringPaint)
                }
                canvas.drawCircle(cx, cy, ringR, ringPaint)
            }

            LiveSessionPhase.MUTED -> {
                ringPaint.shader = null
                ringPaint.color = Color.parseColor("#88FF5252")
                canvas.drawCircle(cx, cy, ringR, ringPaint)
                slashPaint.color = Color.parseColor("#EEFF5252")
                slashPaint.strokeWidth = baseRadius * 0.16f
                val d = radius * 0.45f
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, slashPaint)
            }

            else -> {
                ringPaint.shader = LinearGradient(
                    cx - ringR,
                    cy - ringR,
                    cx + ringR,
                    cy + ringR,
                    intArrayOf(brightColor, primaryColor, Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(cx, cy, ringR, ringPaint)
                ringPaint.shader = null
            }
        }
    }
}
