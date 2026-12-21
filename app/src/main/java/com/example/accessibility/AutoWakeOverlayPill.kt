package com.example.accessibility

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Compact amber/gold top-edge floating countdown pill shown during ARMED_WAKE_WINDOW.
 * Uses WRAP_CONTENT + FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL so outside touches pass through.
 */
class AutoWakeOverlayPill(
    private val context: Context,
    private val onWakeNow: () -> Unit,
    private val onDismiss: () -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)

    private var rootView: LinearLayout? = null
    private var statusDot: View? = null
    private var micIcon: ImageView? = null
    private var handBadge: TextView? = null
    private var titleLabel: TextView? = null
    private var wakeNowButton: TextView? = null
    private var dismissButton: TextView? = null
    private var isShowing = false

    fun show(snapshot: AutoWakeSnapshot) {
        mainHandler.post { showInternal(snapshot) }
    }

    fun renderSnapshot(snapshot: AutoWakeSnapshot) {
        mainHandler.post {
            if (isShowing) bindSnapshot(snapshot)
        }
    }

    fun hide() {
        mainHandler.post { hideInternal() }
    }

    private fun canDrawOverlays(): Boolean =
        try {
            Settings.canDrawOverlays(context)
        } catch (_: Throwable) {
            false
        }

    private fun showInternal(snapshot: AutoWakeSnapshot) {
        val wm = windowManager ?: return
        if (isShowing || !canDrawOverlays()) {
            if (isShowing) bindSnapshot(snapshot)
            return
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#EE0B0B10"))
                setStroke(dp(1), Color.parseColor("#CCFFB300"))
            }
            elevation = dp(10).toFloat()
        }

        val dot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FFFFCA28"))
            }
        }
        container.addView(
            dot,
            LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) },
        )
        statusDot = dot

        val mic = ImageView(context).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setColorFilter(Color.parseColor("#FFFFCA28"))
            contentDescription = "Voice wake listening"
        }
        container.addView(
            mic,
            LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(5) },
        )
        micIcon = mic

        val hand = TextView(context).apply {
            text = "HAND"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFFFCA28"))
            setPadding(dp(5), dp(2), dp(5), dp(2))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor("#33FFB300"))
                setStroke(dp(1), Color.parseColor("#88FFB300"))
            }
            contentDescription = "Hand wake watching"
        }
        container.addView(
            hand,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(7) },
        )
        handBadge = hand

        val label = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFF5E6C8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        container.addView(
            label,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(10) },
        )
        titleLabel = label

        val wakeBtn = TextView(context).apply {
            text = "Wake Now"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF0A0A0D"))
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#FFFFB300"))
            }
            setOnClickListener { onWakeNow() }
        }
        container.addView(
            wakeBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(2) },
        )
        wakeNowButton = wakeBtn

        val closeBtn = TextView(context).apply {
            text = "×"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFBCA87C"))
            gravity = Gravity.CENTER
            minWidth = dp(48)
            minHeight = dp(48)
            contentDescription = "Dismiss auto-wake countdown"
            setOnClickListener { onDismiss() }
        }
        container.addView(
            closeBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        dismissButton = closeBtn

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val statusBarRes = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarOffset = if (statusBarRes > 0) {
            context.resources.getDimensionPixelSize(statusBarRes)
        } else {
            dp(28)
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
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = statusBarOffset + dp(10)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            wm.addView(container, params)
            rootView = container
            isShowing = true
            bindSnapshot(snapshot)
        } catch (_: Throwable) {
            rootView = null
            isShowing = false
        }
    }

    private fun bindSnapshot(snapshot: AutoWakeSnapshot) {
        val label = titleLabel ?: return
        val mic = micIcon ?: return
        val hand = handBadge ?: return
        val wakeBtn = wakeNowButton ?: return
        val dot = statusDot ?: return

        when (snapshot.state) {
            AutoWakeState.ACTIVE_LIVE -> {
                label.text = "Z.I.O LIVE"
                label.setTextColor(Color.parseColor("#FFFFD54F"))
                mic.visibility = View.GONE
                hand.visibility = View.GONE
                wakeBtn.visibility = View.GONE
                (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#FF76FF03"))
            }

            AutoWakeState.ARMED_WAKE_WINDOW -> {
                val sec = snapshot.remainingSeconds.coerceAtLeast(1)
                val readyFallback = snapshot.backgroundBlockedNote.isNotBlank() ||
                    (!snapshot.voiceListeningActive && !snapshot.handWatchingActive)
                label.text = if (readyFallback) {
                    "Z.I.O Ready • ${sec}s"
                } else {
                    "Z.I.O • ${sec}s"
                }
                label.setTextColor(Color.parseColor("#FFF5E6C8"))
                mic.visibility = if (snapshot.voiceListeningActive) View.VISIBLE else View.GONE
                hand.visibility = if (snapshot.handWatchingActive) View.VISIBLE else View.GONE
                wakeBtn.visibility = View.VISIBLE
                (dot.background as? GradientDrawable)?.setColor(Color.parseColor("#FFFFCA28"))
            }

            AutoWakeState.IDLE -> Unit
        }
    }

    private fun hideInternal() {
        val wm = windowManager ?: return
        val view = rootView
        if (view != null && isShowing) {
            try {
                wm.removeViewImmediate(view)
            } catch (_: Throwable) {
                try {
                    wm.removeView(view)
                } catch (_: Throwable) {
                }
            }
        }
        isShowing = false
        rootView = null
        statusDot = null
        micIcon = null
        handBadge = null
        titleLabel = null
        wakeNowButton = null
        dismissButton = null
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}
