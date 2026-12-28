package com.example.accessibility

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import kotlin.math.roundToInt

enum class NudgeDistance(val label: String, val screenFraction: Float) {
    SHORT("Short", 0.08f),
    NORMAL("Normal", 0.18f),
    FAR("Far", 0.38f),
}

data class CursorPermissionPrompt(
    val id: String,
    val title: String = "PERMIT?",
    val allowLabel: String = "YES",
    val denyLabel: String = "NO",
    val targetLabel: String = "",
    val contentPreview: String = "",
)

data class CursorPermissionAnchor(
    val boxLeft: Int,
    val boxTop: Int,
    val placedAbove: Boolean,
    val connectorStartX: Float,
    val connectorStartY: Float,
    val connectorEndX: Float,
    val connectorEndY: Float,
)

data class AgentCursorState(
    val x: Float = 540f,
    val y: Float = 1100f,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2200,
    val autoShowEnabled: Boolean = true,
    val manualCursorEnabled: Boolean = false,
    val visualAppLaunchEnabled: Boolean = true,
    val isReticleVisible: Boolean = false,
    val isPinnedByAgent: Boolean = false,
    val airMouseOwnsReticle: Boolean = false,
    val actionBadge: String = "",
    val badgeExpiresAtMs: Long = 0L,
    val isDraggingOrScrolling: Boolean = false,
    val isTyping: Boolean = false,
    val isClicking: Boolean = false,
    val isAlertTone: Boolean = false,
    val pulseToken: Long = 0L,
    val glideDurationMs: Long = 0L,
    val trackpadSensitivity: Float = AgentCursorController.DEFAULT_TRACKPAD_SENSITIVITY,
    val permissionPrompt: CursorPermissionPrompt? = null,
)

/**
 * Unified state + smooth glide choreography controller for the VYOM MK.II Agent Cursor.
 * Drives the reticle on ZioAccessibilityService's full-screen overlay for:
 * 1) Autonomous voice actions & visual Home-to-drawer app launching
 * 2) Manual Virtual Trackpad & Quick Type HUD
 * 3) Voice cursor nudging & pointer-targeted commands
 * 4) Synced PC Hub remote mobile commands
 */
object AgentCursorController {

    const val PREF_CURSOR_AUTO_SHOW = "agent_cursor_auto_show"
    const val PREF_CURSOR_MANUAL_HUD = "agent_cursor_manual_hud"
    const val PREF_CURSOR_VISUAL_APP_LAUNCH = "agent_cursor_visual_app_launch"
    const val PREF_CURSOR_TRACKPAD_SENSITIVITY = "agent_cursor_trackpad_sensitivity"
    const val DEFAULT_TRACKPAD_SENSITIVITY = 1.65f
    private const val AUTO_HIDE_DELAY_MS = 2800L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var autoHideRunnable: Runnable? = null
    private var clickResetRunnable: Runnable? = null

    private data class PermissionCallbacks(
        val id: String,
        val onAllow: () -> Unit,
        val onDeny: () -> Unit,
    )

    private val activePermissionCallbacks =
        java.util.concurrent.atomic.AtomicReference<PermissionCallbacks?>(null)

    private val _state = MutableStateFlow(AgentCursorState())
    val state: StateFlow<AgentCursorState> = _state.asStateFlow()

    fun loadPrefs(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(
            com.example.voice.WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val autoShow = prefs.getBoolean(PREF_CURSOR_AUTO_SHOW, true)
        val visualApp = prefs.getBoolean(PREF_CURSOR_VISUAL_APP_LAUNCH, true)
        val manualHud = prefs.getBoolean(PREF_CURSOR_MANUAL_HUD, false)
        val sens = prefs.getFloat(PREF_CURSOR_TRACKPAD_SENSITIVITY, DEFAULT_TRACKPAD_SENSITIVITY)
            .coerceIn(0.8f, 3.0f)
        _state.update {
            it.copy(
                autoShowEnabled = autoShow,
                visualAppLaunchEnabled = visualApp,
                manualCursorEnabled = manualHud,
                trackpadSensitivity = sens,
                isReticleVisible = manualHud,
            )
        }
    }

    fun setAutoShowEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(
            com.example.voice.WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit().putBoolean(PREF_CURSOR_AUTO_SHOW, enabled).apply()
        _state.update { st ->
            st.copy(
                autoShowEnabled = enabled,
                isReticleVisible = st.manualCursorEnabled || (enabled && st.isReticleVisible),
            )
        }
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    fun setVisualAppLaunchEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(
            com.example.voice.WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit().putBoolean(PREF_CURSOR_VISUAL_APP_LAUNCH, enabled).apply()
        _state.update { it.copy(visualAppLaunchEnabled = enabled) }
    }

    fun setManualCursorEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(
            com.example.voice.WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit().putBoolean(PREF_CURSOR_MANUAL_HUD, enabled).apply()

        cancelAutoHide()
        _state.update { st ->
            val w = st.screenWidth.coerceAtLeast(100)
            val h = st.screenHeight.coerceAtLeast(100)
            val cx = if (st.x <= 1f || st.x >= w - 1f) w * 0.5f else st.x
            val cy = if (st.y <= 1f || st.y >= h - 1f) h * 0.45f else st.y
            st.copy(
                x = cx,
                y = cy,
                manualCursorEnabled = enabled,
                isReticleVisible = enabled,
                actionBadge = if (enabled) "MANUAL CURSOR" else "",
                badgeExpiresAtMs = if (enabled) System.currentTimeMillis() + 1800L else 0L,
                isDraggingOrScrolling = false,
                isTyping = false,
                isClicking = false,
                isAlertTone = false,
                glideDurationMs = if (enabled) 180L else 0L,
            )
        }
        ScreenControlBus.currentService()?.refreshAgentCursor()
        ScreenControlBus.currentService()?.syncManualTrackpadWindow(enabled)
    }

    fun setTrackpadSensitivity(context: Context, sensitivity: Float) {
        val clamped = sensitivity.coerceIn(0.8f, 3.0f)
        context.applicationContext.getSharedPreferences(
            com.example.voice.WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit().putFloat(PREF_CURSOR_TRACKPAD_SENSITIVITY, clamped).apply()
        _state.update { it.copy(trackpadSensitivity = clamped) }
    }

    fun setAgentCursorPinned(pinned: Boolean, badge: String = "") {
        val cleanBadge = badge.trim().uppercase(Locale.US).take(26)
        if (pinned) {
            cancelAutoHide()
            _state.update { st ->
                val w = st.screenWidth.coerceAtLeast(100)
                val h = st.screenHeight.coerceAtLeast(100)
                val cx = if (st.x <= 1f || st.x >= w - 1f) w * 0.5f else st.x
                val cy = if (st.y <= 1f || st.y >= h - 1f) h * 0.48f else st.y
                st.copy(
                    x = cx,
                    y = cy,
                    isPinnedByAgent = true,
                    isReticleVisible = true,
                    actionBadge = cleanBadge.ifBlank { st.actionBadge.ifBlank { "AGENT ACTIVE" } },
                    badgeExpiresAtMs = System.currentTimeMillis() + 60_000L,
                    isAlertTone = false,
                )
            }
            ScreenControlBus.currentService()?.refreshAgentCursor()
        } else {
            var shouldLinger = false
            _state.update { st ->
                val pinnedStay = st.manualCursorEnabled || st.permissionPrompt != null
                val lingerVisible = !pinnedStay && st.autoShowEnabled && st.isReticleVisible
                shouldLinger = lingerVisible
                val keepVisible = pinnedStay || lingerVisible
                st.copy(
                    isPinnedByAgent = false,
                    isReticleVisible = keepVisible,
                    isDraggingOrScrolling = false,
                    isTyping = false,
                    isClicking = false,
                    actionBadge = if (keepVisible) st.actionBadge else "",
                )
            }
            if (shouldLinger) {
                scheduleAutoHide(AUTO_HIDE_DELAY_MS)
            }
            ScreenControlBus.currentService()?.refreshAgentCursor()
        }
    }

    /**
     * Shows a touchable Allow/Cancel permission box physically connected above the MK.II Agent Cursor.
     * Auto-shows and pins the reticle until resolved or cleared.
     */
    fun showPermissionPrompt(
        id: String,
        title: String = "PERMIT?",
        allowLabel: String = "YES",
        denyLabel: String = "NO",
        targetLabel: String = "",
        contentPreview: String = "",
        onAllow: () -> Unit,
        onDeny: () -> Unit,
    ) {
        val cleanId = id.trim().ifBlank { "default_permission" }
        val cleanTitle = title.trim().uppercase(Locale.US).take(26).ifBlank { "PERMIT?" }
        val cleanAllow = allowLabel.trim().uppercase(Locale.US).take(10).ifBlank { "YES" }
        val cleanDeny = denyLabel.trim().uppercase(Locale.US).take(10).ifBlank { "NO" }
        val cleanTarget = targetLabel.trim().take(60)
        val cleanContent = contentPreview.trim().take(120)
        activePermissionCallbacks.set(
            PermissionCallbacks(id = cleanId, onAllow = onAllow, onDeny = onDeny),
        )
        cancelAutoHide()
        _state.update { st ->
            val w = st.screenWidth.coerceAtLeast(100)
            val h = st.screenHeight.coerceAtLeast(100)
            val cx = if (st.x <= 1f || st.x >= w - 1f) w * 0.5f else st.x
            val cy = if (st.y <= 1f || st.y >= h - 1f) h * 0.52f else st.y
            val (clampedX, clampedY) = clampToScreen(cx, cy, w, h)
            st.copy(
                x = clampedX,
                y = clampedY,
                isReticleVisible = true,
                actionBadge = cleanTitle,
                badgeExpiresAtMs = 0L,
                isAlertTone = true,
                isClicking = false,
                isDraggingOrScrolling = false,
                isTyping = false,
                permissionPrompt = CursorPermissionPrompt(
                    id = cleanId,
                    title = cleanTitle,
                    allowLabel = cleanAllow,
                    denyLabel = cleanDeny,
                    targetLabel = cleanTarget,
                    contentPreview = cleanContent,
                ),
            )
        }
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    private val permissionAllowMicStopListeners =
        java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun registerPermissionAllowMicStopListener(listener: () -> Unit) {
        permissionAllowMicStopListeners.addIfAbsent(listener)
    }

    fun unregisterPermissionAllowMicStopListener(listener: () -> Unit) {
        permissionAllowMicStopListeners.remove(listener)
    }

    /**
     * Resolves and dismisses the active permission box (invoked by overlay button tap or voice).
     * Guarantees the callback fires at most once. When allowed, auto-stops any mic that was
     * opened to listen for the permission decision.
     */
    fun resolvePermission(allowed: Boolean): Boolean {
        val callbacks = activePermissionCallbacks.getAndSet(null)
        val currentPrompt = _state.value.permissionPrompt
        if (callbacks == null && currentPrompt == null) return false
        clearPermissionPromptStateOnly()
        ScreenControlBus.currentService()?.refreshAgentCursor()
        if (allowed) {
            permissionAllowMicStopListeners.forEach { listener ->
                runCatching { listener() }
            }
        }
        if (callbacks != null) {
            if (allowed) callbacks.onAllow() else callbacks.onDeny()
        }
        return true
    }

    fun clearPermissionPrompt(id: String? = null) {
        val currentPrompt = _state.value.permissionPrompt
        val currentCb = activePermissionCallbacks.get()
        if (id != null && currentPrompt?.id != id && currentCb?.id != id) return
        if (currentPrompt == null && currentCb == null) return
        activePermissionCallbacks.set(null)
        clearPermissionPromptStateOnly()
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    private fun clearPermissionPromptStateOnly() {
        _state.update { st ->
            val keepVisible = st.manualCursorEnabled || st.isPinnedByAgent
            st.copy(
                permissionPrompt = null,
                isAlertTone = false,
                isReticleVisible = keepVisible,
                actionBadge = if (keepVisible && st.actionBadge == st.permissionPrompt?.title) "" else if (keepVisible) st.actionBadge else "",
            )
        }
    }

    fun updateAirMouseOwnership(airMouseRunning: Boolean) {
        if (_state.value.airMouseOwnsReticle == airMouseRunning) return
        _state.update { it.copy(airMouseOwnsReticle = airMouseRunning) }
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    fun updateScreenBounds(width: Int, height: Int) {
        val w = width.coerceAtLeast(100)
        val h = height.coerceAtLeast(100)
        _state.update { st ->
            val (cx, cy) = clampToScreen(st.x, st.y, w, h)
            st.copy(screenWidth = w, screenHeight = h, x = cx, y = cy)
        }
    }

    fun centerCursor(badge: String = "CENTER CURSOR") {
        val st = _state.value
        val (w, h) = st.screenWidth to st.screenHeight
        val cx = w * 0.5f
        val cy = h * 0.48f
        showTransientAction(
            badge = badge,
            targetX = cx,
            targetY = cy,
            glideDurationMs = 220L,
            autoHideMs = 2800L,
        )
    }

    fun moveByDelta(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        cancelAutoHide()
        _state.update { st ->
            val gain = st.trackpadSensitivity
            val (nx, ny) = clampToScreen(
                st.x + dx * gain,
                st.y + dy * gain,
                st.screenWidth,
                st.screenHeight,
            )
            st.copy(
                x = nx,
                y = ny,
                isReticleVisible = true,
                glideDurationMs = 0L,
                isDraggingOrScrolling = false,
                isTyping = false,
                isAlertTone = false,
            )
        }
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    fun nudge(direction: ScrollDirection, distance: NudgeDistance): Pair<Float, Float> {
        val st = _state.value
        val (nx, ny) = computeNudgeTarget(
            currentX = st.x,
            currentY = st.y,
            direction = direction,
            distance = distance,
            width = st.screenWidth,
            height = st.screenHeight,
        )
        showTransientAction(
            badge = "NUDGE ${direction.label}",
            targetX = nx,
            targetY = ny,
            glideDurationMs = 200L,
            autoHideMs = 3500L,
        )
        return nx to ny
    }

    suspend fun glideTo(
        targetX: Float,
        targetY: Float,
        badge: String = "",
        durationMs: Long = 120L,
        clickRipple: Boolean = false,
        typing: Boolean = false,
        dragging: Boolean = false,
        isAlert: Boolean = false,
        autoHideMs: Long = AUTO_HIDE_DELAY_MS,
    ) {
        val st = _state.value
        if (!st.autoShowEnabled && !st.manualCursorEnabled && !st.isPinnedByAgent) return

        val actualDuration = durationMs.coerceIn(0L, 900L)
        showTransientAction(
            badge = badge,
            targetX = targetX,
            targetY = targetY,
            clickRipple = false,
            typing = typing,
            dragging = dragging,
            isAlert = isAlert,
            glideDurationMs = actualDuration,
            autoHideMs = autoHideMs + actualDuration,
        )
        if (actualDuration > 0L) {
            delay(actualDuration)
        }
        if (clickRipple) {
            triggerClickPulse(badge = badge, isAlert = isAlert, autoHideMs = autoHideMs)
        }
    }

    suspend fun swipeVisual(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        badge: String,
        durationMs: Long = 300L,
        autoHideMs: Long = AUTO_HIDE_DELAY_MS,
    ) {
        val st = _state.value
        if (!st.autoShowEnabled && !st.manualCursorEnabled && !st.isPinnedByAgent) return

        glideTo(
            targetX = startX,
            targetY = startY,
            badge = badge,
            durationMs = 70L,
            dragging = true,
            autoHideMs = autoHideMs + durationMs,
        )
        showTransientAction(
            badge = badge,
            targetX = endX,
            targetY = endY,
            dragging = true,
            glideDurationMs = durationMs.coerceIn(140L, 700L),
            autoHideMs = autoHideMs,
        )
        delay(durationMs.coerceIn(140L, 700L))
        _state.update { it.copy(isDraggingOrScrolling = false) }
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    fun triggerClickPulse(
        badge: String = "",
        x: Float? = null,
        y: Float? = null,
        isAlert: Boolean = false,
        autoHideMs: Long = AUTO_HIDE_DELAY_MS,
    ) {
        val st = _state.value
        if (!st.autoShowEnabled && !st.manualCursorEnabled && !st.isPinnedByAgent) return
        showTransientAction(
            badge = badge.ifBlank { st.actionBadge },
            targetX = x,
            targetY = y,
            clickRipple = true,
            isAlert = isAlert,
            glideDurationMs = 0L,
            autoHideMs = autoHideMs,
        )
    }

    fun showTransientAction(
        badge: String,
        targetX: Float? = null,
        targetY: Float? = null,
        clickRipple: Boolean = false,
        typing: Boolean = false,
        dragging: Boolean = false,
        isAlert: Boolean = false,
        glideDurationMs: Long = 160L,
        autoHideMs: Long = AUTO_HIDE_DELAY_MS,
    ) {
        val cur = _state.value
        if (!cur.autoShowEnabled && !cur.manualCursorEnabled && !cur.isPinnedByAgent) return

        val cleanBadge = badge.trim().uppercase(Locale.US).take(26)
        val now = System.currentTimeMillis()
        cancelAutoHide()

        _state.update { st ->
            val (nx, ny) = if (targetX != null && targetY != null) {
                clampToScreen(targetX, targetY, st.screenWidth, st.screenHeight)
            } else {
                clampToScreen(st.x, st.y, st.screenWidth, st.screenHeight)
            }
            st.copy(
                x = nx,
                y = ny,
                isReticleVisible = true,
                actionBadge = cleanBadge,
                badgeExpiresAtMs = if (cleanBadge.isNotEmpty()) now + maxOf(autoHideMs, 1800L) else 0L,
                isDraggingOrScrolling = dragging,
                isTyping = typing,
                isClicking = clickRipple,
                isAlertTone = isAlert,
                pulseToken = if (clickRipple) st.pulseToken + 1L else st.pulseToken,
                glideDurationMs = glideDurationMs,
            )
        }
        ScreenControlBus.currentService()?.refreshAgentCursor()

        if (clickRipple) {
            clickResetRunnable?.let { mainHandler.removeCallbacks(it) }
            val resetTask = Runnable {
                _state.update { it.copy(isClicking = false) }
                ScreenControlBus.currentService()?.refreshAgentCursor()
            }
            clickResetRunnable = resetTask
            mainHandler.postDelayed(resetTask, 210L)
        }

        if (!_state.value.manualCursorEnabled &&
            !_state.value.isPinnedByAgent &&
            _state.value.permissionPrompt == null &&
            autoHideMs > 0L
        ) {
            scheduleAutoHide(autoHideMs)
        }
    }

    fun hideReticleOnly() {
        cancelAutoHide()
        _state.update { st ->
            val keep = st.manualCursorEnabled || st.isPinnedByAgent || st.permissionPrompt != null
            st.copy(
                isReticleVisible = keep,
                isDraggingOrScrolling = false,
                isTyping = false,
                isClicking = false,
                actionBadge = if (keep) st.actionBadge else "",
            )
        }
        ScreenControlBus.currentService()?.refreshAgentCursor()
    }

    private fun scheduleAutoHide(delayMs: Long) {
        cancelAutoHide()
        val task = Runnable {
            _state.update { st ->
                if (st.manualCursorEnabled || st.isPinnedByAgent || st.permissionPrompt != null) {
                    st.copy(
                        isDraggingOrScrolling = false,
                        isTyping = false,
                        isClicking = false,
                    )
                } else {
                    st.copy(
                        isReticleVisible = false,
                        actionBadge = "",
                        isDraggingOrScrolling = false,
                        isTyping = false,
                        isClicking = false,
                    )
                }
            }
            ScreenControlBus.currentService()?.refreshAgentCursor()
        }
        autoHideRunnable = task
        mainHandler.postDelayed(task, delayMs.coerceAtLeast(600L))
    }

    private fun cancelAutoHide() {
        autoHideRunnable?.let { mainHandler.removeCallbacks(it) }
        autoHideRunnable = null
    }

    fun clampToScreen(x: Float, y: Float, width: Int, height: Int): Pair<Float, Float> {
        val w = width.coerceAtLeast(100)
        val h = height.coerceAtLeast(100)
        val margin = 14f
        val maxX = (w - margin).coerceAtLeast(margin)
        val maxY = (h - margin).coerceAtLeast(margin)
        return x.coerceIn(margin, maxX) to y.coerceIn(margin, maxY)
    }

    fun computeNudgeTarget(
        currentX: Float,
        currentY: Float,
        direction: ScrollDirection,
        distance: NudgeDistance,
        width: Int,
        height: Int,
    ): Pair<Float, Float> {
        val w = width.coerceAtLeast(100)
        val h = height.coerceAtLeast(100)
        val dx = (w * distance.screenFraction).roundToInt().toFloat()
        val dy = (h * distance.screenFraction).roundToInt().toFloat()
        val targetX = when (direction) {
            ScrollDirection.LEFT -> currentX - dx
            ScrollDirection.RIGHT -> currentX + dx
            else -> currentX
        }
        val targetY = when (direction) {
            ScrollDirection.UP -> currentY - dy
            ScrollDirection.DOWN -> currentY + dy
            else -> currentY
        }
        return clampToScreen(targetX, targetY, w, h)
    }

    /**
     * Pure geometry helper anchoring the floating permission YES/NO box directly above
     * the MK.II cursor reticle (flipping below if near the top edge) and computing the
     * connector stem endpoints drawn on ScreenOverlayHudView.
     */
    fun computePermissionBoxAnchor(
        cursorX: Float,
        cursorY: Float,
        boxWidthPx: Int,
        boxHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float = 1f,
    ): CursorPermissionAnchor {
        val d = density.coerceAtLeast(1f)
        val sw = screenWidthPx.coerceAtLeast(100)
        val sh = screenHeightPx.coerceAtLeast(100)
        val bw = boxWidthPx.coerceAtLeast((96f * d).roundToInt())
        val bh = boxHeightPx.coerceAtLeast((48f * d).roundToInt())
        val edgeMargin = (8f * d).roundToInt()
        val topSafeMargin = (36f * d).roundToInt()
        val stemGap = (40f * d).roundToInt()
        val reticleOffset = 22f * d

        val desiredLeft = (cursorX - bw / 2f).roundToInt()
        val maxLeft = (sw - bw - edgeMargin).coerceAtLeast(edgeMargin)
        val clampedLeft = desiredLeft.coerceIn(edgeMargin, maxLeft)

        val aboveTop = (cursorY - stemGap - bh).roundToInt()
        val placeAbove = aboveTop >= topSafeMargin
        val maxTop = (sh - bh - edgeMargin).coerceAtLeast(edgeMargin)
        val clampedTop = if (placeAbove) {
            aboveTop.coerceIn(edgeMargin, maxTop)
        } else {
            (cursorY + stemGap).roundToInt().coerceIn(edgeMargin, maxTop)
        }

        val boxAnchorX = cursorX.coerceIn(
            (clampedLeft + (16f * d)).coerceAtMost(clampedLeft + bw - (16f * d)),
            (clampedLeft + bw - (16f * d)).coerceAtLeast(clampedLeft + (16f * d)),
        )
        val connectorStartY = if (placeAbove) {
            (cursorY - reticleOffset).coerceAtLeast(0f)
        } else {
            (cursorY + reticleOffset).coerceAtMost(sh.toFloat())
        }
        val connectorEndY = if (placeAbove) {
            (clampedTop + bh).toFloat()
        } else {
            clampedTop.toFloat()
        }
        return CursorPermissionAnchor(
            boxLeft = clampedLeft,
            boxTop = clampedTop,
            placedAbove = placeAbove,
            connectorStartX = cursorX.coerceIn(0f, sw.toFloat()),
            connectorStartY = connectorStartY,
            connectorEndX = boxAnchorX,
            connectorEndY = connectorEndY,
        )
    }
}
