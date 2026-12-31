package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.live.ScreenShareBus
import com.example.system.FocusGuardEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

data class AccessibilityActionOutcome(
    val success: Boolean,
    val message: String,
    val stepTag: String = "",
    val blockedReason: String? = null,
    val needsVisionFallback: Boolean = false,
)

class ZioAccessibilityService : AccessibilityService() {

    private var windowManager: WindowManager? = null
    private var overlayView: ScreenOverlayHudView? = null
    private var overlayAttached = false
    private var trackpadHudWindow: VirtualTrackpadHudWindow? = null
    private var permissionOverlayWindow: CursorPermissionOverlayWindow? = null

    private var lastContentEventMs = 0L
    private var focusOverlayView: LinearLayout? = null
    private var focusOverlayAttached = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var focusObserveJob: Job? = null
    private var foregroundObserveJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        ScreenControlBus.loadPrefs(this)
        val (sw, sh) = getScreenSize()
        AgentCursorController.updateScreenBounds(sw, sh)
        ScreenControlBus.attachService(this)
        if (AgentCursorController.state.value.manualCursorEnabled) {
            syncManualTrackpadWindow(true)
            refreshAgentCursor()
        } else if (AgentCursorController.state.value.permissionPrompt != null) {
            refreshAgentCursor()
        }
        focusObserveJob?.cancel()
        focusObserveJob = serviceScope.launch {
            FocusGuardEngine.state.collectLatest { st ->
                if (!st.active || st.blockedOverlayPackage == null) {
                    detachFocusGuardOverlay()
                }
            }
        }
        foregroundObserveJob?.cancel()
        foregroundObserveJob = serviceScope.launch {
            VyomForegroundTracker.isInForeground.collectLatest {
                refreshAgentCursor()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            ScreenControlBus.emitWindowChange(
                WindowChangeSnapshot(
                    packageName = pkg,
                    className = event.className?.toString().orEmpty(),
                    eventType = type,
                ),
            )
            val blockedLabel = FocusGuardEngine.evaluateForegroundPackage(pkg, this)
            if (blockedLabel != null) {
                showFocusGuardOverlay(blockedLabel)
            } else if (!FocusGuardEngine.state.value.active ||
                pkg == packageName ||
                FocusGuardEngine.state.value.isOnTemporaryBreak
            ) {
                detachFocusGuardOverlay()
            }
            val vaultCfg = com.example.launcher.security.VyomSecurityVault.ensureLoaded(this)
            if (com.example.launcher.security.VyomSecurityVault.shouldInterceptApp(pkg, packageName, vaultCfg)) {
                runCatching {
                    val lockIntent = android.content.Intent(
                        this,
                        com.example.launcher.security.VyomAppLockActivity::class.java,
                    ).apply {
                        addFlags(
                            android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP,
                        )
                        putExtra(com.example.launcher.security.VyomAppLockActivity.EXTRA_LOCKED_PACKAGE, pkg)
                    }
                    startActivity(lockIntent)
                }
            }
            maybeAutoSkipYouTubeAd(pkg)
        } else if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastContentEventMs < 90L) return
            lastContentEventMs = now
            val pkg = event.packageName?.toString().orEmpty()
            val wallNow = System.currentTimeMillis()
            ScreenControlBus.emitWindowChange(
                WindowChangeSnapshot(
                    packageName = pkg,
                    className = event.className?.toString().orEmpty(),
                    eventType = type,
                    timestampMillis = wallNow,
                ),
            )
            if (ScreenControlBus.autoSkipYouTubeAdsEnabled) {
                maybeAutoSkipYouTubeAd(pkg, wallNow)
            }
        } else if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastContentEventMs < 90L) return
            lastContentEventMs = now
            val pkg = event.packageName?.toString().orEmpty()
            ScreenControlBus.emitWindowChange(
                WindowChangeSnapshot(
                    packageName = pkg,
                    className = event.className?.toString().orEmpty(),
                    eventType = type,
                    timestampMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    internal fun maybeAutoSkipYouTubeAd(
        eventPackage: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!ScreenControlBus.autoSkipYouTubeAdsEnabled) return false
        val pkg = eventPackage.ifBlank { currentActivePackage() }
        if (pkg != com.example.macro.MediaSearchPlayRouter.YOUTUBE_PACKAGE) return false
        if (nowMs - ScreenControlBus.lastAutoSkipYouTubeAdMs < ScreenControlBus.AUTO_SKIP_DEBOUNCE_MS) {
            return false
        }
        val (snapshots, nodeMap) = collectTree()
        val skipNode = com.example.macro.AppMacroNodeMatcher.findSkipAdNode(snapshots) ?: return false
        val info = nodeMap[skipNode.id]
        val clicked = (info != null && performClickOnSelfOrAncestor(info, AccessibilityNodeInfo.ACTION_CLICK)) ||
            tapAt(skipNode.centerX, skipNode.centerY, showHighlight = false)
        if (clicked) {
            ScreenControlBus.lastAutoSkipYouTubeAdMs = nowMs
            ScreenControlBus.publishStep("AUTO-SKIPPED AD")
        }
        return clicked
    }

    override fun onInterrupt() {
        ScreenControlBus.clearBadges()
        detachFocusGuardOverlay()
        permissionOverlayWindow?.hide()
    }

    override fun onDestroy() {
        detachFocusGuardOverlay()
        syncManualTrackpadWindow(false)
        permissionOverlayWindow?.hide()
        permissionOverlayWindow = null
        focusObserveJob?.cancel()
        foregroundObserveJob?.cancel()
        serviceScope.cancel()
        detachOverlayView()
        ScreenControlBus.detachService(this)
        super.onDestroy()
    }

    fun getScreenSize(): Pair<Int, Int> {
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)
        return dm.widthPixels.coerceAtLeast(resources.displayMetrics.widthPixels.coerceAtLeast(1080)) to
            dm.heightPixels.coerceAtLeast(resources.displayMetrics.heightPixels.coerceAtLeast(2200))
    }

    fun refreshOverlay() {
        val badges = ScreenControlBus.numberedBadges.value
        val activePulse = ScreenControlBus.tapHighlight.value
        val cursorVisible = AgentCursorController.state.value.let {
            it.isReticleVisible && !it.airMouseOwnsReticle
        }
        val needsWindow = badges.isNotEmpty() || activePulse != null || cursorVisible
        if (!needsWindow && !overlayAttached) return
        ensureOverlayAttached()
        overlayView?.post {
            overlayView?.updateBadges(badges)
        }
    }

    fun refreshAgentCursor() {
        val cursorState = AgentCursorController.state.value
        syncPermissionOverlay(cursorState)
        val visible = cursorState.isReticleVisible && !cursorState.airMouseOwnsReticle
        if (!visible && !overlayAttached) return
        ensureOverlayAttached()
        overlayView?.post {
            overlayView?.updateAgentCursor(cursorState)
        }
    }

    private fun syncPermissionOverlay(cursorState: AgentCursorState) {
        if (CursorPermissionOverlayWindow.shouldShowOverlay(
                prompt = cursorState.permissionPrompt,
                vyomInForeground = VyomForegroundTracker.isInForeground.value,
            )
        ) {
            val win = permissionOverlayWindow
                ?: CursorPermissionOverlayWindow(this).also { permissionOverlayWindow = it }
            win.sync(cursorState)
        } else {
            permissionOverlayWindow?.hide()
        }
    }

    fun syncManualTrackpadWindow(show: Boolean) {
        if (show) {
            val hud = trackpadHudWindow ?: VirtualTrackpadHudWindow(this).also { trackpadHudWindow = it }
            val run = Runnable { hud.show() }
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                run.run()
            } else {
                android.os.Handler(android.os.Looper.getMainLooper()).post(run)
            }
        } else {
            val hud = trackpadHudWindow
            val run = Runnable { hud?.hide() }
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                run.run()
            } else {
                android.os.Handler(android.os.Looper.getMainLooper()).post(run)
            }
        }
    }

    fun showTapHighlight(pulse: TapHighlightPulse) {
        ensureOverlayAttached()
        overlayView?.post {
            overlayView?.triggerPulse(pulse)
        }
    }

    private fun ensureOverlayAttached() {
        if (overlayAttached) return
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        val view = overlayView ?: ScreenOverlayHudView(this).also { overlayView = it }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        try {
            wm.addView(view, params)
            overlayAttached = true
        } catch (_: Exception) {
            // Ignored if overlay window cannot attach in headless/test environments.
        }
    }

    private fun detachOverlayView() {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        if (overlayAttached) {
            try {
                wm.removeView(view)
            } catch (_: Exception) {
                // Already removed.
            }
        }
        overlayAttached = false
        overlayView = null
    }

    private fun showFocusGuardOverlay(blockedAppLabel: String) {
        detachFocusGuardOverlay()
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        val density = resources.displayMetrics.density
        val pad = (22 * density).toInt()
        val btnMinHeight = (48 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#EB060606"))
            setPadding(pad, pad, pad, pad)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111111"))
                cornerRadius = 18 * density
                setStroke((1.5f * density).toInt(), Color.parseColor("#FF8C00"))
            }
        }

        val badge = TextView(this).apply {
            text = "VYOM STUDY GUARD ACTIVE"
            setTextColor(Color.parseColor("#FFD700"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            letterSpacing = 0.14f
        }
        val title = TextView(this).apply {
            text = "$blockedAppLabel paused"
            setTextColor(Color.parseColor("#EDEDED"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(0, (8 * density).toInt(), 0, (6 * density).toInt())
        }
        val rem = FocusGuardEngine.formatRemaining(FocusGuardEngine.state.value.remainingSeconds)
        val subtitle = TextView(this).apply {
            text = "Deep Study session in progress ($rem remaining). Stay locked in or take a quick 2-minute breather."
            setTextColor(Color.parseColor("#AAAAAA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, 0, 0, (16 * density).toInt())
        }

        fun makeActionBtn(label: String, bgHex: String, fgHex: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                minHeight = btnMinHeight
                setTextColor(Color.parseColor(fgHex))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadius = 12 * density
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = (10 * density).toInt()
                }
                setOnClickListener { onClick() }
            }
        }

        val backBtn = makeActionBtn("Back to Focus", "#FF8C00", "#060606") {
            FocusGuardEngine.clearOverlayPrompt()
            detachFocusGuardOverlay()
            performGlobalAction(GLOBAL_ACTION_HOME)
            try {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    },
                )
            } catch (_: Exception) {
            }
        }
        val breakBtn = makeActionBtn("Allow 2 Min Break", "#1C1C1C", "#FFD700") {
            FocusGuardEngine.allowTemporaryBreak(120_000L)
            detachFocusGuardOverlay()
        }
        val endBtn = makeActionBtn("End Session", "#221010", "#FF6B6B") {
            FocusGuardEngine.stopSession(this)
            detachFocusGuardOverlay()
        }

        card.addView(badge)
        card.addView(title)
        card.addView(subtitle)
        card.addView(backBtn)
        card.addView(breakBtn)
        card.addView(endBtn)
        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
        }
        try {
            wm.addView(root, params)
            focusOverlayView = root
            focusOverlayAttached = true
        } catch (_: Exception) {
        }
    }

    private fun detachFocusGuardOverlay() {
        val wm = windowManager
        val view = focusOverlayView
        if (wm != null && view != null && focusOverlayAttached) {
            try {
                wm.removeView(view)
            } catch (_: Exception) {
            }
        }
        focusOverlayAttached = false
        focusOverlayView = null
    }

    private fun collectTree(): Pair<List<UiNodeSnapshot>, Map<String, AccessibilityNodeInfo>> {
        val snapshots = mutableListOf<UiNodeSnapshot>()
        val nodeMap = HashMap<String, AccessibilityNodeInfo>()
        val roots = buildList {
            rootInActiveWindow?.let { add(it) }
            windows?.forEach { w ->
                if (w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    return@forEach
                }
                w.root?.let { r -> if (r != rootInActiveWindow) add(r) }
            }
        }
        var seq = 0
        fun traverse(node: AccessibilityNodeInfo?, parentClickable: Boolean, siblingSearchHint: Boolean) {
            if (node == null || !node.isVisibleToUser) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val idKey = "n_${seq++}"
            val viewId = node.viewIdResourceName.orEmpty()
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString().orEmpty()
            } else {
                ""
            }
            val combinedLower = "$viewId $desc $text $hint".lowercase(Locale.US)
            val isSearchMarker = combinedLower.contains("search") || combinedLower.contains("find")

            nodeMap[idKey] = node
            snapshots.add(
                UiNodeSnapshot(
                    id = idKey,
                    text = text,
                    contentDescription = desc,
                    viewIdResourceName = viewId,
                    className = node.className?.toString().orEmpty(),
                    hintText = hint,
                    boundsLeft = rect.left,
                    boundsTop = rect.top,
                    boundsRight = rect.right,
                    boundsBottom = rect.bottom,
                    clickable = node.isClickable,
                    editable = node.isEditable,
                    scrollable = node.isScrollable,
                    isPassword = node.isPassword,
                    focused = node.isFocused,
                    parentClickable = parentClickable,
                    nearSearchIcon = siblingSearchHint,
                    nodeHash = UiNodeSnapshot.computeHash(
                        id = idKey,
                        res = viewId,
                        bounds = "${rect.left},${rect.top},${rect.right},${rect.bottom}",
                        flags = "${node.isClickable || parentClickable},${node.isEditable},${node.isScrollable},${node.isFocused}",
                        label = text.ifEmpty { desc }.ifEmpty { hint }.trim(),
                    ),
                ),
            )

            var childHasSearch = isSearchMarker
            for (i in 0 until node.childCount) {
                val c = node.getChild(i)
                val cId = c?.viewIdResourceName.orEmpty().lowercase(Locale.US)
                val cDesc = c?.contentDescription?.toString().orEmpty().lowercase(Locale.US)
                if (cId.contains("search") || cDesc.contains("search")) {
                    childHasSearch = true
                    break
                }
            }
            val nextParentClickable = parentClickable || node.isClickable
            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), nextParentClickable, childHasSearch)
            }
        }

        roots.forEach { traverse(it, false, false) }
        return snapshots to nodeMap
    }

    fun showNumberBadges(): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val (w, h) = getScreenSize()
        val badges = AccessibilityNodeMatcher.collectNumberedBadges(snapshots, w, h)
        ScreenControlBus.publishBadges(badges)
        return if (badges.isEmpty()) {
            AccessibilityActionOutcome(false, "No clickable elements found on the current screen.", "NO TARGETS")
        } else {
            AccessibilityActionOutcome(true, "Showing ${badges.size} tap targets. Say Tap and a number.", "NUMBERS READY (${badges.size})")
        }
    }

    fun hideNumberBadges(): AccessibilityActionOutcome {
        ScreenControlBus.clearBadges()
        return AccessibilityActionOutcome(true, "Tap numbers hidden.", "NUMBERS HIDDEN")
    }

    fun tapNumberBadge(
        number: Int,
        longPress: Boolean,
        autoHide: Boolean,
        showHighlight: Boolean,
    ): AccessibilityActionOutcome {
        val badge = ScreenControlBus.numberedBadges.value.firstOrNull { it.number == number }
            ?: return AccessibilityActionOutcome(false, "Badge number $number is not on screen.", "BADGE #$number MISSING")
        val ok = tapAt(badge.centerX, badge.centerY, doubleTap = false, longPress = longPress, showHighlight = showHighlight)
        if (autoHide) ScreenControlBus.clearBadges()
        val verb = if (longPress) "LONG PRESSING #$number" else "TAPPING #$number"
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "${if (longPress) "Long pressed" else "Tapped"} number $number." else "Could not dispatch tap for number $number.",
            stepTag = verb,
        )
    }

    fun snapshotUiTree(): List<UiNodeSnapshot> = collectTree().first

    fun isKeyboardVisible(): Boolean {
        return try {
            windows?.any { w ->
                if (w.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) return@any false
                val rect = Rect()
                w.getBoundsInScreen(rect)
                rect.height() > 60
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun currentActivePackage(): String {
        return rootInActiveWindow?.packageName?.toString().orEmpty()
    }

    fun tapSnapshotNode(
        target: UiNodeSnapshot,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (freshSnapshots, nodeMap) = collectTree()
        val verified = UiNodeSnapshot.resolveVerifiedNodeForTap(target, freshSnapshots)
        val node = verified?.let { nodeMap[it.id] }
        if (verified == null || node == null) {
            val lbl = target.primaryLabel.ifEmpty { target.id }
            return AccessibilityActionOutcome(
                success = false,
                message = "Target node '$lbl' changed or disappeared before tap; refusing blind click.",
                stepTag = "NODE CHANGED",
            )
        }
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(verified.centerX, verified.centerY), showHighlight)
        val lbl = verified.primaryLabel.ifEmpty { "target" }
        if (performClickOnSelfOrAncestor(node, AccessibilityNodeInfo.ACTION_CLICK)) {
            AgentCursorController.triggerClickPulse(
                badge = "TAP ${lbl.uppercase(Locale.US).take(14)}",
                x = verified.centerX.toFloat(),
                y = verified.centerY.toFloat(),
                autoHideMs = 1800L,
            )
            return AccessibilityActionOutcome(
                success = true,
                message = "Tapped $lbl.",
                stepTag = "TAPPING ${lbl.uppercase(Locale.US)}",
            )
        }
        val gestured = tapAt(
            x = verified.centerX,
            y = verified.centerY,
            doubleTap = false,
            longPress = false,
            showHighlight = showHighlight,
        )
        return AccessibilityActionOutcome(
            success = gestured,
            message = if (gestured) "Tapped $lbl." else "Tap gesture failed for $lbl.",
            stepTag = "TAPPING ${lbl.uppercase(Locale.US)}",
        )
    }

    fun tapSkipAd(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = com.example.macro.AppMacroNodeMatcher.findSkipAdNode(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "No Skip Ad button is visible on screen right now.",
                stepTag = "NO SKIP AD",
            )
        return tapSnapshotNode(match, showHighlight)
    }

    fun tapFullscreen(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = com.example.macro.AppMacroNodeMatcher.findFullscreenNode(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "No fullscreen button is visible on screen right now.",
                stepTag = "NO FULLSCREEN",
            )
        return tapSnapshotNode(match, showHighlight)
    }

    fun tapExitFullscreen(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = com.example.macro.AppMacroNodeMatcher.findExitFullscreenNode(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "No exit fullscreen control is visible right now.",
                stepTag = "NO EXIT FULLSCREEN",
            )
        return tapSnapshotNode(match, showHighlight)
    }

    fun tapLikeVideo(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = com.example.macro.AppMacroNodeMatcher.findLikeVideoNode(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "Couldn't find the Like button on screen.",
                stepTag = "NO LIKE BUTTON",
            )
        return tapSnapshotNode(match, showHighlight)
    }

    fun tapToggleCaptions(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = com.example.macro.AppMacroNodeMatcher.findCaptionsNode(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "Couldn't find a captions button on screen.",
                stepTag = "NO CAPTIONS",
            )
        return tapSnapshotNode(match, showHighlight)
    }

    fun tapOpenComments(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = com.example.macro.AppMacroNodeMatcher.findCommentsNode(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "Couldn't find a comments button on screen.",
                stepTag = "NO COMMENTS",
            )
        return tapSnapshotNode(match, showHighlight)
    }

    fun tapNextOrPrevVideo(next: Boolean, showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val match = if (next) {
            com.example.macro.AppMacroNodeMatcher.findNextVideoNode(snapshots)
        } else {
            com.example.macro.AppMacroNodeMatcher.findPreviousVideoNode(snapshots)
        } ?: return AccessibilityActionOutcome(
            success = false,
            message = if (next) "No next video button visible." else "No previous video button visible.",
            stepTag = if (next) "NO NEXT" else "NO PREV",
        )
        return tapSnapshotNode(match, showHighlight)
    }

    fun isYouTubeShortsCurrentlyVisible(): Boolean {
        val (snapshots, _) = collectTree()
        return com.example.macro.AppMacroNodeMatcher.isYouTubeShortsVisible(snapshots)
    }

    fun seekPlayerByDoubleTap(
        forward: Boolean,
        seconds: Int,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (w, h) = getScreenSize()
        val targetX = if (forward) (w * 0.78f).toInt() else (w * 0.22f).toInt()
        val targetY = (h * 0.24f).toInt()
        val tapBursts = (seconds / 10).coerceIn(1, 3)
        var ok = true
        for (i in 0 until tapBursts) {
            val dispatched = tapAt(
                x = targetX,
                y = targetY,
                doubleTap = true,
                longPress = false,
                showHighlight = showHighlight,
            )
            ok = ok && dispatched
        }
        val dirWord = if (forward) "forward" else "back"
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "Skipped $dirWord $seconds seconds." else "Couldn't seek $dirWord.",
            stepTag = if (forward) "SEEK +${seconds}S" else "SEEK -${seconds}S",
        )
    }

    fun tapSearchTriggerOrBox(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, _) = collectTree()
        val searchBox = AccessibilityNodeMatcher.findSearchInput(snapshots)
        if (searchBox != null) {
            return tapSnapshotNode(searchBox, showHighlight)
        }
        val searchBtn = AccessibilityNodeMatcher.findClickableMatch(snapshots, "search")
            ?: AccessibilityNodeMatcher.findClickableMatch(snapshots, "find")
        if (searchBtn != null) {
            return tapSnapshotNode(searchBtn, showHighlight)
        }
        return AccessibilityActionOutcome(
            success = false,
            message = "Could not find a search button or input on screen.",
            needsVisionFallback = true,
        )
    }

    fun tapNode(
        targetLabel: String,
        longPress: Boolean = false,
        doubleTap: Boolean = false,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (snapshots, nodeMap) = collectTree()
        val match = AccessibilityNodeMatcher.findClickableMatch(snapshots, targetLabel)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "Could not find $targetLabel in the current screen tree.",
                needsVisionFallback = true,
            )

        val node = nodeMap[match.id]
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(match.centerX, match.centerY), showHighlight)
        if (!doubleTap && node != null) {
            val action = if (longPress) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
            if (performClickOnSelfOrAncestor(node, action)) {
                val lbl = match.primaryLabel.ifEmpty { targetLabel }
                AgentCursorController.triggerClickPulse(
                    badge = if (longPress) "HOLD ${lbl.uppercase(Locale.US).take(12)}" else "TAP ${lbl.uppercase(Locale.US).take(14)}",
                    x = match.centerX.toFloat(),
                    y = match.centerY.toFloat(),
                    autoHideMs = 1800L,
                )
                return AccessibilityActionOutcome(
                    success = true,
                    message = "${if (longPress) "Long pressed" else "Tapped"} $lbl.",
                    stepTag = "${if (longPress) "LONG PRESS" else "TAPPING"} ${lbl.uppercase(Locale.US)}",
                )
            }
        }
        val gestured = tapAt(
            x = match.centerX,
            y = match.centerY,
            doubleTap = doubleTap,
            longPress = longPress,
            showHighlight = showHighlight,
        )
        return AccessibilityActionOutcome(
            success = gestured,
            message = if (gestured) "Tapped ${match.primaryLabel.ifEmpty { targetLabel }}." else "Tap gesture failed for $targetLabel.",
            stepTag = "TAPPING ${targetLabel.uppercase(Locale.US)}",
        )
    }

    private fun performClickOnSelfOrAncestor(start: AccessibilityNodeInfo, action: Int): Boolean {
        var cur: AccessibilityNodeInfo? = start
        var hops = 0
        while (cur != null && hops < 5) {
            val supportsAction = (action == AccessibilityNodeInfo.ACTION_CLICK && cur.isClickable) ||
                (action == AccessibilityNodeInfo.ACTION_LONG_CLICK && cur.isLongClickable)
            if (supportsAction && cur.performAction(action)) {
                return true
            }
            cur = cur.parent
            hops++
        }
        return false
    }

    fun tapPosition(
        pos: ScreenPosition,
        doubleTap: Boolean = false,
        longPress: Boolean = false,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (w, h) = getScreenSize()
        val (x, y) = pos.resolveCoordinates(w, h)
        val ok = tapAt(x, y, doubleTap = doubleTap, longPress = longPress, showHighlight = showHighlight)
        val verb = when {
            doubleTap -> "DOUBLE TAPPING ${pos.label}"
            longPress -> "LONG PRESSING ${pos.label}"
            else -> "TAPPING ${pos.label}"
        }
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "Tapped ${pos.label.lowercase(Locale.US)}." else "Unable to tap ${pos.label.lowercase(Locale.US)}.",
            stepTag = verb,
        )
    }

    fun tapAt(
        x: Int,
        y: Int,
        doubleTap: Boolean = false,
        longPress: Boolean = false,
        showHighlight: Boolean = true,
    ): Boolean {
        val (w, h) = getScreenSize()
        val cx = x.coerceIn(1, w - 1).toFloat()
        val cy = y.coerceIn(1, h - 1).toFloat()
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(cx.toInt(), cy.toInt()), showHighlight)
        AgentCursorController.triggerClickPulse(
            badge = when {
                doubleTap -> "DOUBLE TAP"
                longPress -> "LONG PRESS"
                else -> "TAPPING"
            },
            x = cx,
            y = cy,
            autoHideMs = 1800L,
        )

        val builder = GestureDescription.Builder()
        if (doubleTap) {
            val p1 = Path().apply { moveTo(cx, cy) }
            val p2 = Path().apply { moveTo(cx, cy) }
            builder.addStroke(GestureDescription.StrokeDescription(p1, 0L, 45L))
            builder.addStroke(GestureDescription.StrokeDescription(p2, 115L, 45L))
        } else {
            val duration = if (longPress) 650L else 55L
            val path = Path().apply { moveTo(cx, cy) }
            builder.addStroke(GestureDescription.StrokeDescription(path, 0L, duration))
        }
        return try {
            dispatchGesture(builder.build(), null, null)
        } catch (_: Exception) {
            false
        }
    }

    fun performRawSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 280L,
    ): Boolean {
        val (w, h) = getScreenSize()
        val sx = startX.coerceIn(1f, (w - 1).toFloat())
        val sy = startY.coerceIn(1f, (h - 1).toFloat())
        val ex = endX.coerceIn(1f, (w - 1).toFloat())
        val ey = endY.coerceIn(1f, (h - 1).toFloat())
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        return try {
            dispatchGesture(
                GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(80L, 1200L)))
                    .build(),
                null,
                null,
            )
        } catch (_: Exception) {
            false
        }
    }

    internal fun dispatchStrokeOnMain(path: Path, durationMs: Long, label: String) {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L)))
            .build()
        val cb = object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription?) {
                android.util.Log.w("ZioAccessibility", "$label gesture cancelled")
            }
        }
        try {
            val ok = dispatchGesture(gesture, cb, android.os.Handler(android.os.Looper.getMainLooper()))
            if (!ok) {
                android.util.Log.w("ZioAccessibility", "$label dispatchGesture returned false")
            }
        } catch (t: Throwable) {
            android.util.Log.e("ZioAccessibility", "$label gesture error: ${t.message}", t)
        }
    }

    fun scrollScreen(
        direction: ScrollDirection,
        distance: ScrollDistance,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (snapshots, nodeMap) = collectTree()
        // For vertical normal scroll, try native container scroll first, then gesture stroke fallback
        if (distance == ScrollDistance.NORMAL && (direction == ScrollDirection.DOWN || direction == ScrollDirection.UP)) {
            val scrollAction = if (direction == ScrollDirection.DOWN) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            val scrollable = snapshots.firstOrNull { it.scrollable }?.let { nodeMap[it.id] }
            if (scrollable != null && scrollable.performAction(scrollAction)) {
                AgentCursorController.showTransientAction(
                    badge = "SCROLLING ${direction.label}",
                    dragging = true,
                    autoHideMs = 1800L,
                )
                return AccessibilityActionOutcome(
                    success = true,
                    message = "Scrolled ${direction.label.lowercase(Locale.US)}.",
                    stepTag = "SCROLLING ${direction.label}",
                )
            }
        }

        val (w, h) = getScreenSize()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val vSpan = h * distance.sweepFraction * 0.5f
        val hSpan = w * distance.sweepFraction * 0.5f

        val (sx, sy, ex, ey) = when (direction) {
            ScrollDirection.DOWN -> listOf(cx, (cy + vSpan).coerceAtMost(h * 0.88f), cx, (cy - vSpan).coerceAtLeast(h * 0.14f))
            ScrollDirection.UP -> listOf(cx, (cy - vSpan).coerceAtLeast(h * 0.14f), cx, (cy + vSpan).coerceAtMost(h * 0.88f))
            ScrollDirection.RIGHT -> listOf((cx - hSpan).coerceAtLeast(w * 0.10f), cy, (cx + hSpan).coerceAtMost(w * 0.90f), cy)
            ScrollDirection.LEFT -> listOf((cx + hSpan).coerceAtMost(w * 0.90f), cy, (cx - hSpan).coerceAtLeast(w * 0.10f), cy)
        }
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(sx.toInt(), sy.toInt(), ex.toInt(), ey.toInt()), showHighlight)

        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val durationMs = when (distance) {
            ScrollDistance.SHORT -> 220L
            ScrollDistance.NORMAL -> 340L
            ScrollDistance.FULL -> 440L
        }
        val ok = try {
            dispatchGesture(
                GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
                    .build(),
                null,
                null,
            )
        } catch (_: Exception) {
            false
        }
        if (ok) {
            AgentCursorController.showTransientAction(
                badge = "SCROLLING ${direction.label}",
                targetX = ex,
                targetY = ey,
                dragging = true,
                glideDurationMs = durationMs,
                autoHideMs = 1800L,
            )
        }
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "Scrolled ${direction.label.lowercase(Locale.US)}." else "Unable to scroll screen.",
            stepTag = "SCROLLING ${direction.label}",
        )
    }

    fun typeTextAtCursor(
        text: String,
        cursorX: Int,
        cursorY: Int,
        append: Boolean = false,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (snapshots, nodeMap) = collectTree()
        val targetSnapshot = AccessibilityNodeMatcher.findEditableNearPoint(snapshots, cursorX, cursorY)
            ?: AccessibilityNodeMatcher.findEditableInput(snapshots, preferFocused = true)
            ?: AccessibilityNodeMatcher.findSearchInput(snapshots)
            ?: return AccessibilityActionOutcome(
                success = false,
                message = "No editable text field found near the cursor.",
                stepTag = "NO TEXT FIELD",
            )
        val node = nodeMap[targetSnapshot.id]
            ?: return AccessibilityActionOutcome(false, "Text field disappeared.", "NO TEXT FIELD")
        return applyTextToNode(targetSnapshot, node, text, append, clearOnly = false, showHighlight = showHighlight)
    }

    fun typeText(
        text: String,
        append: Boolean,
        clearOnly: Boolean = false,
        preferSearchBox: Boolean = false,
        showHighlight: Boolean = true,
    ): AccessibilityActionOutcome {
        val (snapshots, nodeMap) = collectTree()
        val targetSnapshot = if (preferSearchBox) {
            AccessibilityNodeMatcher.findSearchInput(snapshots) ?: AccessibilityNodeMatcher.findEditableInput(snapshots)
        } else {
            AccessibilityNodeMatcher.findEditableInput(snapshots) ?: AccessibilityNodeMatcher.findSearchInput(snapshots)
        } ?: return AccessibilityActionOutcome(
            success = false,
            message = "No editable text field is visible on the current screen.",
            stepTag = "NO TEXT FIELD",
        )

        val node = nodeMap[targetSnapshot.id] ?: return AccessibilityActionOutcome(false, "Text field disappeared.")
        return applyTextToNode(targetSnapshot, node, text, append, clearOnly = clearOnly, showHighlight = showHighlight)
    }

    private fun applyTextToNode(
        targetSnapshot: UiNodeSnapshot,
        node: AccessibilityNodeInfo,
        text: String,
        append: Boolean,
        clearOnly: Boolean,
        showHighlight: Boolean,
    ): AccessibilityActionOutcome {
        if (AccessibilityNodeMatcher.isSensitivePasswordField(targetSnapshot) || node.isPassword) {
            AgentCursorController.showTransientAction(
                badge = "PASSWORD BLOCKED",
                targetX = targetSnapshot.centerX.toFloat(),
                targetY = targetSnapshot.centerY.toFloat(),
                isAlert = true,
                autoHideMs = 2000L,
            )
            return AccessibilityActionOutcome(
                success = false,
                message = "Safety block: VYOM will not voice-type into password or sensitive fields.",
                stepTag = "BLOCKED PASSWORD FIELD",
                blockedReason = "password",
            )
        }

        ScreenControlBus.emitTapHighlight(TapHighlightPulse(targetSnapshot.centerX, targetSnapshot.centerY), showHighlight)
        AgentCursorController.showTransientAction(
            badge = if (clearOnly) "CLEARING TEXT" else "TYPING…",
            targetX = targetSnapshot.centerX.toFloat(),
            targetY = targetSnapshot.centerY.toFloat(),
            typing = !clearOnly,
            glideDurationMs = 160L,
            autoHideMs = 1800L,
        )
        if (!targetSnapshot.focused) {
            if (!node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
                tapAt(targetSnapshot.centerX, targetSnapshot.centerY, showHighlight = false)
            }
        }

        val currentText = node.text?.toString().orEmpty()
        val needsSpace = append && currentText.isNotEmpty() && !currentText.last().isWhitespace() && !text.startsWith(" ")
        val appendChunk = if (needsSpace) " $text" else text
        val nextText = when {
            clearOnly -> ""
            append && currentText.isNotEmpty() -> "$currentText$appendChunk"
            else -> text
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, nextText)
        }
        val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (setOk) {
            val endPos = nextText.length
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, endPos)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, endPos)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            val step = if (clearOnly) "CLEARED TEXT" else if (append && currentText.isNotEmpty()) "APPENDED" else "TYPED"
            val msg = if (clearOnly) "Text cleared." else "Typed: $text"
            return AccessibilityActionOutcome(true, msg, step)
        }

        // Clipboard + ACTION_PASTE fallback (avoid duplicating existing text when appending)
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = when {
                clearOnly -> ""
                append && currentText.isNotEmpty() -> appendChunk
                else -> text
            }
            cm?.setPrimaryClip(ClipData.newPlainText("VYOM Input", clipText))
            if (!append || clearOnly) {
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, currentText.length)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            } else {
                val endPos = currentText.length
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, endPos)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, endPos)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            }
            val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            AccessibilityActionOutcome(
                success = pasted,
                message = if (pasted) (if (clearOnly) "Text cleared." else "Typed via paste: $text") else "The active app rejected text injection.",
                stepTag = if (pasted) "TYPED (PASTE)" else "INPUT REJECTED",
            )
        } catch (_: Exception) {
            AccessibilityActionOutcome(false, "Unable to inject text into this field.", "INPUT ERROR")
        }
    }

    private fun resolveEditableNode(preferFocused: Boolean = true): Pair<UiNodeSnapshot, AccessibilityNodeInfo>? {
        val (snapshots, nodeMap) = collectTree()
        val target = AccessibilityNodeMatcher.findEditableInput(snapshots, preferFocused = preferFocused)
            ?: AccessibilityNodeMatcher.findSearchInput(snapshots)
            ?: return null
        val node = nodeMap[target.id] ?: return null
        return target to node
    }

    fun selectAllInFocusedField(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (target, node) = resolveEditableNode()
            ?: return AccessibilityActionOutcome(false, "No active text box to select.", "NO TEXT FIELD")
        if (AccessibilityNodeMatcher.isSensitivePasswordField(target) || node.isPassword) {
            return AccessibilityActionOutcome(false, "Safety block: won't select inside password fields.", "BLOCKED PASSWORD FIELD", blockedReason = "password")
        }
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(target.centerX, target.centerY), showHighlight)
        val len = node.text?.length ?: 0
        val selArgs = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "Selected all text." else "Unable to select text in this app.",
            stepTag = if (ok) "SELECTED ALL" else "SELECT FAILED",
        )
    }

    fun copyFocusedText(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (target, node) = resolveEditableNode()
            ?: return AccessibilityActionOutcome(false, "No active text box to copy from.", "NO TEXT FIELD")
        if (AccessibilityNodeMatcher.isSensitivePasswordField(target) || node.isPassword) {
            return AccessibilityActionOutcome(false, "Safety block: won't copy password fields.", "BLOCKED PASSWORD FIELD", blockedReason = "password")
        }
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(target.centerX, target.centerY), showHighlight)
        val copiedByAction = node.performAction(AccessibilityNodeInfo.ACTION_COPY)
        if (copiedByAction) {
            return AccessibilityActionOutcome(true, "Copied text.", "COPIED")
        }
        val rawText = node.text?.toString().orEmpty()
        if (rawText.isEmpty()) {
            return AccessibilityActionOutcome(false, "The text box is empty.", "EMPTY FIELD")
        }
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("VYOM Copy", rawText))
            AccessibilityActionOutcome(true, "Copied text to clipboard.", "COPIED")
        } catch (_: Exception) {
            AccessibilityActionOutcome(false, "Unable to copy text.", "COPY FAILED")
        }
    }

    fun pasteIntoFocusedField(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (target, node) = resolveEditableNode()
            ?: return AccessibilityActionOutcome(false, "No active text box to paste into.", "NO TEXT FIELD")
        if (AccessibilityNodeMatcher.isSensitivePasswordField(target) || node.isPassword) {
            return AccessibilityActionOutcome(false, "Safety block: won't paste into password fields.", "BLOCKED PASSWORD FIELD", blockedReason = "password")
        }
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(target.centerX, target.centerY), showHighlight)
        if (!target.focused) {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (pasted) {
            return AccessibilityActionOutcome(true, "Pasted clipboard text.", "PASTED")
        }
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (clipText.isEmpty()) {
                AccessibilityActionOutcome(false, "Clipboard is empty.", "CLIPBOARD EMPTY")
            } else {
                typeText(clipText, append = true, showHighlight = false)
            }
        } catch (_: Exception) {
            AccessibilityActionOutcome(false, "Unable to paste into this field.", "PASTE FAILED")
        }
    }

    fun deleteLastSentenceInFocusedField(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (target, node) = resolveEditableNode()
            ?: return AccessibilityActionOutcome(false, "No active text box to edit.", "NO TEXT FIELD")
        if (AccessibilityNodeMatcher.isSensitivePasswordField(target) || node.isPassword) {
            return AccessibilityActionOutcome(false, "Safety block: won't edit password fields.", "BLOCKED PASSWORD FIELD", blockedReason = "password")
        }
        val existing = node.text?.toString().orEmpty()
        if (existing.isBlank()) {
            return AccessibilityActionOutcome(false, "The text box is already empty.", "EMPTY FIELD")
        }
        val updated = com.example.voice.RambleDictationEngine.deleteLastSentence(existing)
        ScreenControlBus.emitTapHighlight(TapHighlightPulse(target.centerX, target.centerY), showHighlight)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "Deleted the last sentence." else "This app blocked editing the text box.",
            stepTag = if (ok) "DELETED SENTENCE" else "EDIT FAILED",
        )
    }

    fun injectDictationText(
        text: String,
        append: Boolean = false,
        showToastFallback: Boolean = true,
    ): com.example.voice.DictationInjectionResult {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return com.example.voice.DictationInjectionResult(
                injectedIntoField = false,
                copiedToClipboard = false,
                message = "Nothing to dictate.",
            )
        }
        val (snapshots, nodeMap) = collectTree()
        val focusedTarget = AccessibilityNodeMatcher.findEditableInput(snapshots, preferFocused = true)
        if (focusedTarget != null) {
            if (focusedTarget.isPassword) {
                return com.example.voice.DictationInjectionResult(
                    injectedIntoField = false,
                    copiedToClipboard = false,
                    message = "Skipped password field for security.",
                )
            }
            val node = nodeMap[focusedTarget.id]
            if (node != null && !node.isPassword) {
                val existing = node.text?.toString().orEmpty()
                val nextText = if (append && existing.isNotBlank()) "$existing $clean" else clean
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, nextText)
                }
                if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    ScreenControlBus.emitTapHighlight(
                        TapHighlightPulse(focusedTarget.centerX, focusedTarget.centerY),
                        true,
                    )
                    return com.example.voice.DictationInjectionResult(
                        injectedIntoField = true,
                        copiedToClipboard = false,
                        message = "Injected dictated text into active field.",
                    )
                }
            }
        }

        val copied = com.example.voice.RambleDictationEngine.copyToClipboardFallback(this, clean)
        if (showToastFallback) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(
                    this,
                    if (copied) "No active text field — copied clean dictation to clipboard" else "Could not paste dictation",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
        return com.example.voice.DictationInjectionResult(
            injectedIntoField = false,
            copiedToClipboard = copied,
            message = if (copied) {
                "No focused input found; copied clean dictation to clipboard."
            } else {
                "No focused input found and clipboard access failed."
            },
        )
    }

    fun submitOrSend(showHighlight: Boolean = true): AccessibilityActionOutcome {
        val (snapshots, nodeMap) = collectTree()
        val focusedEdit = AccessibilityNodeMatcher.findEditableInput(snapshots, preferFocused = true)?.let { nodeMap[it.id] }
        if (focusedEdit != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (focusedEdit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                return AccessibilityActionOutcome(true, "Submitted via keyboard action.", "SENT")
            }
        }
        val submitBtn = AccessibilityNodeMatcher.findSubmitButton(snapshots)
        if (submitBtn != null) {
            val btnNode = nodeMap[submitBtn.id]
            ScreenControlBus.emitTapHighlight(TapHighlightPulse(submitBtn.centerX, submitBtn.centerY), showHighlight)
            val clicked = btnNode != null && performClickOnSelfOrAncestor(btnNode, AccessibilityNodeInfo.ACTION_CLICK)
            val tapped = clicked || tapAt(submitBtn.centerX, submitBtn.centerY, showHighlight = showHighlight)
            return AccessibilityActionOutcome(
                success = tapped,
                message = if (tapped) "Pressed ${submitBtn.primaryLabel.ifEmpty { "Send" }}." else "Unable to tap Submit.",
                stepTag = "SENT",
            )
        }
        return AccessibilityActionOutcome(false, "Could not find a Send or Search button on screen.", "SEND NOT FOUND")
    }

    fun runGlobalShortcut(target: GlobalNavTarget): AccessibilityActionOutcome {
        val actionId = when (target) {
            GlobalNavTarget.BACK -> GLOBAL_ACTION_BACK
            GlobalNavTarget.HOME -> GLOBAL_ACTION_HOME
            GlobalNavTarget.RECENTS -> GLOBAL_ACTION_RECENTS
            GlobalNavTarget.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            GlobalNavTarget.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            GlobalNavTarget.SPLIT_SCREEN -> GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
            GlobalNavTarget.POWER_DIALOG -> GLOBAL_ACTION_POWER_DIALOG
            GlobalNavTarget.TAKE_SCREENSHOT -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                    return AccessibilityActionOutcome(
                        success = false,
                        message = "Screenshots via Accessibility require Android 9 or newer.",
                        stepTag = "UNSUPPORTED",
                    )
                }
                GLOBAL_ACTION_TAKE_SCREENSHOT
            }
        }
        val ok = performGlobalAction(actionId)
        if (ok) {
            AgentCursorController.showTransientAction(
                badge = target.label,
                isAlert = false,
                autoHideMs = 1800L,
            )
        }
        return AccessibilityActionOutcome(
            success = ok,
            message = if (ok) "Executed ${target.label.lowercase(Locale.US)}." else "Unable to perform ${target.label}.",
            stepTag = target.label,
        )
    }

    suspend fun takeScreenshotBitmapCompat(): Bitmap? {
        ScreenShareBus.snapshotFrame()?.let { return it }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val bmp = try {
                                val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                                hw?.copy(Bitmap.Config.ARGB_8888, false)
                            } catch (_: Exception) {
                                null
                            } finally {
                                screenshot.hardwareBuffer.close()
                            }
                            if (cont.isActive) cont.resume(bmp)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN && event.action == android.view.KeyEvent.ACTION_DOWN) {
            ScreenControlBus.abortAll()
            try {
                com.example.system.TactileHapticEngine.perform(this, com.example.system.TactilePattern.ERROR_THUD, enabled = true)
            } catch (_: Exception) {}
        }
        return super.onKeyEvent(event)
    }
}
