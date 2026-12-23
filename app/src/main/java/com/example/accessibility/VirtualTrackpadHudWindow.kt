package com.example.accessibility

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Draggable floating MK.II Amber/Gold Virtual Trackpad & Quick Type Bar
 * hosted by ZioAccessibilityService via TYPE_ACCESSIBILITY_OVERLAY.
 *
 * - Drag trackpad pad to steer the screen reticle smoothly anywhere
 * - Quick-tap inside pad OR press dedicated Tap / Long Press / Scroll ^ / Scroll v buttons
 * - Type text inside Quick Type Bar and inject straight into the active/target input under cursor
 * - Dynamically toggles FLAG_NOT_FOCUSABLE only while editing in Quick Type Bar
 */
class VirtualTrackpadHudWindow(
    private val service: ZioAccessibilityService,
) {
    private val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? =
        service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var attached = false
    private var collapsed = false
    private var hasTextFocus = false

    private var bodyContainer: LinearLayout? = null
    private var headerTitle: TextView? = null
    private var collapseButton: Button? = null
    private var quickTypeInput: EditText? = null

    fun show() {
        if (attached) return
        val wm = windowManager ?: (service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.also {
            windowManager = it
        } ?: return

        val (screenW, screenH) = service.getScreenSize()
        val hudWidth = minOf((screenW * 0.90f).roundToInt(), (390 * density).roundToInt())

        val root = buildHudView()
        val params = WindowManager.LayoutParams(
            hudWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((screenW - hudWidth) / 2).coerceAtLeast(0)
            y = (screenH * 0.62f).roundToInt().coerceAtLeast((80 * density).roundToInt())
        }

        try {
            wm.addView(root, params)
            rootView = root
            layoutParams = params
            attached = true
            collapsed = false
            hasTextFocus = false
        } catch (_: Exception) {
            attached = false
            rootView = null
            layoutParams = null
        }
    }

    fun hide() {
        val wm = windowManager
        val view = rootView
        if (wm != null && view != null && attached) {
            try {
                wm.removeView(view)
            } catch (_: Exception) {
            }
        }
        attached = false
        hasTextFocus = false
        rootView = null
        layoutParams = null
        bodyContainer = null
        quickTypeInput = null
    }

    fun isShowing(): Boolean = attached

    @SuppressLint("ClickableViewAccessibility")
    private fun buildHudView(): LinearLayout {
        val containerPad = (10 * density).roundToInt()
        val minTapPx = (48 * density).roundToInt()

        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(containerPad, (8 * density).roundToInt(), containerPad, containerPad)
            background = GradientDrawable().apply {
                setColor(Color.argb(236, 15, 13, 10))
                cornerRadius = 16f * density
                setStroke((1.3f * density).roundToInt(), Color.argb(180, 255, 193, 7))
            }
        }

        // Top draggable header row
        val header = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = minTapPx
        }

        val title = TextView(service).apply {
            text = ":: VYOM CURSOR"
            setTextColor(Color.rgb(255, 224, 130))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = (4 * density).roundToInt()
            }
        }.also { headerTitle = it }

        // Make header drag the floating HUD window cleanly
        var dragStartRawX = 0f
        var dragStartRawY = 0f
        var startWinX = 0
        var startWinY = 0
        title.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            val wm = windowManager ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartRawX = event.rawX
                    dragStartRawY = event.rawY
                    startWinX = lp.x
                    startWinY = lp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val (sw, sh) = service.getScreenSize()
                    lp.x = (startWinX + (event.rawX - dragStartRawX).roundToInt())
                        .coerceIn(0, (sw - lp.width).coerceAtLeast(0))
                    lp.y = (startWinY + (event.rawY - dragStartRawY).roundToInt())
                        .coerceIn((24 * density).roundToInt(), (sh - minTapPx * 2).coerceAtLeast(60))
                    try {
                        wm.updateViewLayout(root, lp)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }

        val homeBtn = makeMiniButton("HOME", minTapPx) {
            releaseTextFocus()
            AgentCursorController.showTransientAction("HOME", autoHideMs = 1500L)
            service.runGlobalShortcut(GlobalNavTarget.HOME)
        }
        val backBtn = makeMiniButton("BACK", minTapPx) {
            releaseTextFocus()
            AgentCursorController.showTransientAction("BACK", autoHideMs = 1500L)
            service.runGlobalShortcut(GlobalNavTarget.BACK)
        }
        val minBtn = makeMiniButton("–", minTapPx) {
            toggleCollapsed()
        }.also { collapseButton = it }
        val closeBtn = makeMiniButton("×", minTapPx, isDanger = true) {
            releaseTextFocus()
            AgentCursorController.setManualCursorEnabled(service, false)
        }

        header.addView(title)
        header.addView(homeBtn)
        header.addView(backBtn)
        header.addView(minBtn)
        header.addView(closeBtn)
        root.addView(header)

        val body = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (6 * density).roundToInt()
            }
        }.also { bodyContainer = it }

        // Middle row: Virtual Trackpad Surface + Tactile Action Grid
        val controlRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val trackpad = TrackpadSurfaceView(service).apply {
            layoutParams = LinearLayout.LayoutParams(0, (124 * density).roundToInt(), 1.2f).apply {
                marginEnd = (8 * density).roundToInt()
            }
        }

        val actionGrid = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val row1 = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        val tapBtn = makeGridButton("TAP", minTapPx, primary = true) {
            releaseTextFocus()
            dispatchTapAtCursor(longPress = false)
        }
        val holdBtn = makeGridButton("HOLD", minTapPx) {
            releaseTextFocus()
            dispatchTapAtCursor(longPress = true)
        }
        row1.addView(tapBtn, weightedCellParams(endMarginDp = 4))
        row1.addView(holdBtn, weightedCellParams(startMarginDp = 4))

        val row2 = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (6 * density).roundToInt()
            }
        }
        val scrollUpBtn = makeGridButton("SCROLL ↑", minTapPx) {
            releaseTextFocus()
            dispatchScrollFromTrackpad(ScrollDirection.UP)
        }
        val scrollDownBtn = makeGridButton("SCROLL ↓", minTapPx) {
            releaseTextFocus()
            dispatchScrollFromTrackpad(ScrollDirection.DOWN)
        }
        row2.addView(scrollUpBtn, weightedCellParams(endMarginDp = 4))
        row2.addView(scrollDownBtn, weightedCellParams(startMarginDp = 4))

        actionGrid.addView(row1)
        actionGrid.addView(row2)
        controlRow.addView(trackpad)
        controlRow.addView(actionGrid)
        body.addView(controlRow)

        // Bottom row: Quick Type Bar
        val typeRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (8 * density).roundToInt()
            }
        }

        val input = EditText(service).apply {
            hint = "Type text at cursor..."
            setHintTextColor(Color.argb(145, 224, 210, 180))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minHeight = minTapPx
            setPadding((12 * density).roundToInt(), (8 * density).roundToInt(), (12 * density).roundToInt(), (8 * density).roundToInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 24, 22, 18))
                cornerRadius = 10f * density
                setStroke((1f * density).roundToInt(), Color.argb(130, 255, 193, 7))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * density).roundToInt()
            }
            setOnClickListener {
                enableTextFocusAndShowIme()
            }
            setOnFocusChangeListener { _, focused ->
                if (!focused && hasTextFocus) {
                    releaseTextFocus()
                }
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                    submitQuickType()
                    true
                } else {
                    false
                }
            }
        }.also { quickTypeInput = it }

        val sendBtn = makeGridButton("SEND", minTapPx, primary = true) {
            submitQuickType()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                minTapPx,
            )
            minimumWidth = (64 * density).roundToInt()
        }

        typeRow.addView(input)
        typeRow.addView(sendBtn)
        body.addView(typeRow)

        root.addView(body)
        return root
    }

    private fun toggleCollapsed() {
        collapsed = !collapsed
        if (collapsed) {
            releaseTextFocus()
        }
        bodyContainer?.visibility = if (collapsed) View.GONE else View.VISIBLE
        collapseButton?.text = if (collapsed) "+" else "–"
    }

    private fun enableTextFocusAndShowIme() {
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        val root = rootView ?: return
        val input = quickTypeInput ?: return
        if (!hasTextFocus) {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            hasTextFocus = true
            try {
                wm.updateViewLayout(root, lp)
            } catch (_: Exception) {
            }
        }
        input.requestFocus()
        mainHandler.postDelayed({
            val imm = service.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 60L)
    }

    private fun releaseTextFocus() {
        val lp = layoutParams ?: return
        val wm = windowManager ?: return
        val root = rootView ?: return
        val input = quickTypeInput
        if (input != null) {
            val imm = service.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(input.windowToken, 0)
            input.clearFocus()
        }
        if (hasTextFocus) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            hasTextFocus = false
            try {
                wm.updateViewLayout(root, lp)
            } catch (_: Exception) {
            }
        }
    }

    private fun submitQuickType() {
        val input = quickTypeInput ?: return
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            releaseTextFocus()
            return
        }
        input.setText("")
        releaseTextFocus()

        val cur = AgentCursorController.state.value
        val cx = cur.x.roundToInt()
        val cy = cur.y.roundToInt()

        AgentCursorController.showTransientAction(
            badge = "TYPING…",
            typing = true,
            autoHideMs = 1800L,
        )
        mainHandler.postDelayed({
            val out = service.typeTextAtCursor(
                text = text,
                cursorX = cx,
                cursorY = cy,
                append = false,
                showHighlight = true,
            )
            AgentCursorController.showTransientAction(
                badge = out.stepTag.ifBlank { if (out.success) "TYPED" else "NO FIELD" },
                clickRipple = out.success,
                isAlert = !out.success,
                autoHideMs = 1800L,
            )
        }, 90L)
    }

    private fun dispatchTapAtCursor(longPress: Boolean) {
        val cur = AgentCursorController.state.value
        val cx = cur.x.roundToInt()
        val cy = cur.y.roundToInt()
        val label = if (longPress) "LONG PRESS" else "TAP"
        AgentCursorController.triggerClickPulse(badge = label, x = cur.x, y = cur.y)
        service.tapAt(cx, cy, doubleTap = false, longPress = longPress, showHighlight = true)
    }

    private fun dispatchScrollFromTrackpad(direction: ScrollDirection) {
        AgentCursorController.showTransientAction(
            badge = "SCROLL ${direction.label}",
            dragging = true,
            autoHideMs = 1400L,
        )
        service.scrollScreen(direction, ScrollDistance.NORMAL, showHighlight = true)
    }

    private fun weightedCellParams(startMarginDp: Int = 0, endMarginDp: Int = 0): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = (startMarginDp * density).roundToInt()
            marginEnd = (endMarginDp * density).roundToInt()
        }
    }

    private fun makeMiniButton(
        label: String,
        minSizePx: Int,
        isDanger: Boolean = false,
        onClick: () -> Unit,
    ): Button {
        return Button(service).apply {
            text = label
            minHeight = minSizePx
            minWidth = minSizePx
            setPadding((8 * density).roundToInt(), 0, (8 * density).roundToInt(), 0)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(
                if (isDanger) Color.rgb(255, 110, 100) else Color.rgb(255, 224, 130),
            )
            background = GradientDrawable().apply {
                setColor(Color.argb(185, 28, 25, 20))
                cornerRadius = 10f * density
                setStroke(
                    (1f * density).roundToInt(),
                    if (isDanger) Color.argb(150, 255, 69, 58) else Color.argb(110, 255, 193, 7),
                )
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                minSizePx,
            ).apply {
                marginStart = (4 * density).roundToInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeGridButton(
        label: String,
        minHeightPx: Int,
        primary: Boolean = false,
        onClick: () -> Unit,
    ): Button {
        return Button(service).apply {
            text = label
            minHeight = minHeightPx
            setPadding((8 * density).roundToInt(), (6 * density).roundToInt(), (8 * density).roundToInt(), (6 * density).roundToInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(if (primary) Color.BLACK else Color.rgb(255, 224, 130))
            background = GradientDrawable().apply {
                setColor(if (primary) Color.rgb(255, 193, 7) else Color.argb(215, 28, 24, 18))
                cornerRadius = 10f * density
                setStroke((1f * density).roundToInt(), Color.argb(160, 255, 193, 7))
            }
            setOnClickListener { onClick() }
        }
    }

    private inner class TrackpadSurfaceView(context: Context) : View(context) {
        private var lastX = 0f
        private var lastY = 0f
        private var totalTravel = 0f

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 20, 18, 14)
            style = Paint.Style.FILL
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 255, 193, 7)
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * density
        }
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 255, 193, 7)
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
        private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(155, 255, 224, 130)
            textSize = 10f * density
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val r = 12f * density
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, bgPaint)
            canvas.drawRoundRect(0.5f, 0.5f, width - 0.5f, height - 0.5f, r, r, borderPaint)

            val cx = width * 0.5f
            val cy = height * 0.5f
            canvas.drawLine(cx, 10f * density, cx, height - 10f * density, gridPaint)
            canvas.drawLine(10f * density, cy, width - 10f * density, cy, gridPaint)

            val fm = hintPaint.fontMetrics
            val baseline = cy - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText("TOUCHPAD · DRAG / TAP", cx, baseline, hintPaint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    releaseTextFocus()
                    lastX = event.rawX
                    lastY = event.rawY
                    totalTravel = 0f
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - lastX
                    val dy = event.rawY - lastY
                    lastX = event.rawX
                    lastY = event.rawY
                    totalTravel += abs(dx) + abs(dy)
                    AgentCursorController.moveByDelta(dx, dy)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (totalTravel < 8f * density) {
                        dispatchTapAtCursor(longPress = false)
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}
