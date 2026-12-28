package com.example.accessibility

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Compact touchable TYPE_ACCESSIBILITY_OVERLAY pill anchored directly above the
 * MK.II Agent Cursor reticle. Shown ONLY while VYOM is actively asking permission
 * for a task (agent high-risk confirmation, outbound message/email send check,
 * macro confirmation, or Play Store download offer).
 *
 * Keeps ScreenOverlayHudView completely FLAG_NOT_TOUCHABLE so underlying apps
 * remain responsive everywhere else on screen.
 */
class CursorPermissionOverlayWindow(
    private val service: ZioAccessibilityService,
) {
    private val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? =
        service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var rootView: LinearLayout? = null
    private var titleView: TextView? = null
    private var detailView: TextView? = null
    private var allowButton: Button? = null
    private var denyButton: Button? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var attached = false
    private var lastPromptId: String? = null

    fun sync(cursorState: AgentCursorState) {
        val run = Runnable { syncOnMain(cursorState) }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            run.run()
        } else {
            mainHandler.post(run)
        }
    }

    fun hide() {
        val run = Runnable { detachOnMain() }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            run.run()
        } else {
            mainHandler.post(run)
        }
    }

    fun isShowing(): Boolean = attached

    private fun syncOnMain(cursorState: AgentCursorState) {
        val prompt = cursorState.permissionPrompt
        if (prompt == null || !shouldShowOverlay(prompt = prompt, vyomInForeground = VyomForegroundTracker.isInForeground.value)) {
            detachOnMain()
            return
        }

        val wm = windowManager ?: (service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.also {
            windowManager = it
        } ?: return

        val (screenW, screenH) = service.getScreenSize()
        val view = rootView ?: buildPillView().also { rootView = it }

        if (lastPromptId != prompt.id) {
            titleView?.text = prompt.title
            val previewText = buildString {
                if (prompt.targetLabel.isNotBlank()) append("To: ${prompt.targetLabel}")
                if (prompt.contentPreview.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append("\"${prompt.contentPreview}\"")
                }
            }
            detailView?.let { dv ->
                if (previewText.isNotBlank()) {
                    dv.text = previewText
                    dv.visibility = View.VISIBLE
                } else {
                    dv.text = ""
                    dv.visibility = View.GONE
                }
            }
            allowButton?.text = prompt.allowLabel
            allowButton?.contentDescription = "Allow ${prompt.title}"
            denyButton?.text = prompt.denyLabel
            denyButton?.contentDescription = "Cancel ${prompt.title}"
            lastPromptId = prompt.id
        }

        val estWidth = (224f * density).roundToInt()
        val estHeight = (58f * density).roundToInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec((screenW * 0.88f).roundToInt().coerceAtLeast(estWidth), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST),
        )
        val measuredW = view.measuredWidth.coerceAtLeast(estWidth)
        val measuredH = view.measuredHeight.coerceAtLeast(estHeight)

        val anchor = AgentCursorController.computePermissionBoxAnchor(
            cursorX = cursorState.x,
            cursorY = cursorState.y,
            boxWidthPx = measuredW,
            boxHeightPx = measuredH,
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            density = density,
        )

        val params = layoutParams ?: WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }.also { layoutParams = it }

        params.x = anchor.boxLeft
        params.y = anchor.boxTop

        if (!attached) {
            try {
                wm.addView(view, params)
                attached = true
            } catch (_: Exception) {
                attached = false
            }
        } else {
            try {
                wm.updateViewLayout(view, params)
            } catch (_: Exception) {
                // Re-attach next sync if window token refreshed.
                attached = false
            }
        }
    }

    private fun detachOnMain() {
        val wm = windowManager
        val view = rootView
        if (wm != null && view != null && attached) {
            try {
                wm.removeView(view)
            } catch (_: Exception) {
                // Already detached.
            }
        }
        attached = false
        lastPromptId = null
        rootView = null
        titleView = null
        detailView = null
        allowButton = null
        denyButton = null
        layoutParams = null
    }

    private fun buildPillView(): LinearLayout {
        val minTouchPx = (48f * density).roundToInt()
        val padH = (12f * density).roundToInt()
        val padV = (7f * density).roundToInt()
        val gap = (8f * density).roundToInt()

        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            setPadding(padH, padV, padH, padV)
            elevation = 10f * density
            background = GradientDrawable().apply {
                setColor(Color.argb(245, 16, 14, 10))
                cornerRadius = 16f * density
                setStroke((1.8f * density).roundToInt().coerceAtLeast(1), Color.rgb(255, 193, 7))
            }
        }

        val detail = TextView(service).apply {
            text = ""
            setTextColor(Color.rgb(245, 240, 225))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            visibility = View.GONE
            setPadding(0, 0, 0, (4f * density).roundToInt())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        detailView = detail

        val actionRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val label = TextView(service).apply {
            text = "PERMIT?"
            setTextColor(Color.rgb(255, 224, 130))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
            setPadding(0, 0, gap, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        titleView = label

        val allow = Button(service).apply {
            text = "ALLOW"
            tag = TAG_ALLOW_BUTTON
            minHeight = minTouchPx
            minWidth = (64f * density).roundToInt()
            setMinimumHeight(minTouchPx)
            setMinimumWidth((64f * density).roundToInt())
            isAllCaps = true
            setTextColor(Color.rgb(16, 14, 10))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding((14f * density).roundToInt(), 0, (14f * density).roundToInt(), 0)
            background = GradientDrawable().apply {
                setColor(Color.rgb(255, 193, 7))
                cornerRadius = 12f * density
            }
            contentDescription = "Allow pending VYOM action"
            setOnClickListener {
                AgentCursorController.resolvePermission(allowed = true)
            }
        }
        allowButton = allow

        val deny = Button(service).apply {
            text = "CANCEL"
            tag = TAG_DENY_BUTTON
            minHeight = minTouchPx
            minWidth = minTouchPx
            setMinimumHeight(minTouchPx)
            setMinimumWidth(minTouchPx)
            isAllCaps = true
            setTextColor(Color.rgb(237, 237, 237))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding((10f * density).roundToInt(), 0, (10f * density).roundToInt(), 0)
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 34, 30, 24))
                cornerRadius = 12f * density
                setStroke((1.2f * density).roundToInt().coerceAtLeast(1), Color.rgb(120, 108, 86))
            }
            contentDescription = "Cancel pending VYOM action"
            setOnClickListener {
                AgentCursorController.resolvePermission(allowed = false)
            }
        }
        denyButton = deny

        actionRow.addView(label)
        actionRow.addView(
            allow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                minTouchPx,
            ).apply {
                marginEnd = gap
            },
        )
        actionRow.addView(
            deny,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                minTouchPx,
            ),
        )
        root.addView(detail)
        root.addView(actionRow)
        return root
    }

    companion object {
        const val TAG_ALLOW_BUTTON = "cursor_permission_allow_button"
        const val TAG_DENY_BUTTON = "cursor_permission_deny_button"

        /**
         * Permission confirmation cards must remain visible whenever VYOM is in the background,
         * even if Air Hand Mouse owns the pointer reticle, so the user is never stuck waiting.
         */
        fun shouldShowOverlay(
            prompt: CursorPermissionPrompt?,
            vyomInForeground: Boolean,
        ): Boolean = prompt != null && !vyomInForeground
    }
}
