package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import com.example.accessibility.AgentCursorController
import com.example.accessibility.GlobalNavTarget
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ScrollDistance
import com.example.accessibility.UiNodeSnapshot
import com.example.accessibility.VisualAppLauncher
import com.example.accessibility.ZioAccessibilityService
import com.example.system.JarvisDeviceCapabilities
import com.example.voice.AssistantRuntimeContext
import com.example.voice.JarvisAssistantRepository
import java.util.Locale

/**
 * Hardware adapter connecting UniversalVisionAgentEngine to Android Accessibility,
 * MK.II Agent Cursor, VisualAppLauncher, Gemini Vision planning, and PC Hub delegation.
 */
class AndroidAgentEnvironmentAdapter(
    private val context: Context,
    private val assistantRepo: JarvisAssistantRepository,
    private val runtimeContextProvider: () -> AssistantRuntimeContext,
    private val showTapHighlight: Boolean,
    private val visualAppLaunchEnabled: Boolean,
    private val onPcDelegate: suspend (action: String, paramsJson: String) -> AgentPcDelegateResult,
    private val onSpeak: (String) -> Unit,
) : AgentEnvironmentAdapter {

    private val capabilities = JarvisDeviceCapabilities(context.applicationContext)

    @Volatile
    private var latestNodes: List<UiNodeSnapshot> = emptyList()

    @Volatile
    private var latestBitmap: Bitmap? = null

    override suspend fun observe(): AgentObservationSnapshot {
        val service = ScreenControlBus.currentService()
            ?: return AgentObservationSnapshot(
                packageName = "",
                screenWidth = 1080,
                screenHeight = 2400,
                nodes = emptyList(),
                hasScreenshot = false,
            )

        val (w, h) = service.getScreenSize()
        AgentCursorController.updateScreenBounds(w, h)
        val pkg = service.currentActivePackage()
        val rawNodes = service.snapshotUiTree()
        latestNodes = rawNodes

        val mapped = rawNodes
            .filter { it.isInteractive || it.scrollable || it.primaryLabel.isNotBlank() }
            .sortedWith(
                compareByDescending<UiNodeSnapshot> { it.editable }
                    .thenByDescending { it.isInteractive }
                    .thenByDescending { it.primaryLabel.isNotBlank() }
                    .thenBy { it.centerY },
            )
            .take(65)
            .map { n ->
                AgentObservationNode(
                    id = n.id,
                    label = n.primaryLabel,
                    resourceId = n.viewIdResourceName,
                    className = n.className,
                    centerX = n.centerX,
                    centerY = n.centerY,
                    clickable = n.clickable || n.parentClickable,
                    editable = n.editable,
                    scrollable = n.scrollable,
                    isPassword = n.isPassword,
                )
            }

        val rawBmp = try {
            service.takeScreenshotBitmapCompat()
        } catch (_: Exception) {
            null
        }
        val scaledBmp = rawBmp?.let { scaleForVision(it, maxWidth = 768) }
        latestBitmap = scaledBmp

        return AgentObservationSnapshot(
            packageName = pkg,
            screenWidth = w.coerceAtLeast(1),
            screenHeight = h.coerceAtLeast(1),
            nodes = mapped,
            hasScreenshot = scaledBmp != null,
        )
    }

    override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
        val runtimeCtx = runtimeContextProvider()
        val bmp = latestBitmap
        return if (bmp != null) {
            try {
                val res = assistantRepo.streamVisionReply(
                    bitmap = bmp,
                    prompt = prompt,
                    context = runtimeCtx,
                    onAttemptReset = {},
                    onChunk = { _, _ -> },
                )
                res.text
            } finally {
                latestBitmap = null
            }
        } else {
            val res = assistantRepo.streamReply(
                userMessage = prompt,
                history = emptyList(),
                context = runtimeCtx,
                onAttemptReset = {},
                onChunk = { _, _ -> },
            )
            res.text
        }
    }

    override suspend fun executeAction(
        step: AgentPlannedStep,
        obs: AgentObservationSnapshot,
    ): AgentActionExecResult {
        val service = ScreenControlBus.currentService()
            ?: return AgentActionExecResult(false, "Accessibility service disconnected.")

        return when (step.action) {
            AgentActionType.TAP_NODE -> executeTapNode(service, step, obs)
            AgentActionType.TAP_XY -> executeTapCoords(service, step, obs, doubleTap = false, longPress = false)
            AgentActionType.DOUBLE_TAP_XY -> executeTapCoords(service, step, obs, doubleTap = true, longPress = false)
            AgentActionType.LONG_PRESS_XY -> executeTapCoords(service, step, obs, doubleTap = false, longPress = true)
            AgentActionType.TYPE_TEXT -> executeTypeText(service, step)
            AgentActionType.SCROLL -> executeScroll(service, step)
            AgentActionType.OPEN_APP -> executeOpenApp(service, step)
            AgentActionType.GLOBAL_NAV -> executeGlobalNav(service, step)
            AgentActionType.WAIT -> {
                AgentCursorController.showTransientAction("WAITING", autoHideMs = step.waitMs + 400L)
                kotlinx.coroutines.delay(step.waitMs)
                AgentActionExecResult(true, "Waited ${step.waitMs}ms")
            }
            AgentActionType.DELEGATE_PC,
            AgentActionType.ASK_USER,
            AgentActionType.DONE,
            AgentActionType.FAIL -> AgentActionExecResult(false, "Handled by mission loop")
        }
    }

    override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult {
        if (pcAction.isBlank()) {
            return AgentPcDelegateResult(false, "Missing pc_action for delegation.")
        }
        AgentCursorController.showTransientAction("PC · ${pcAction.uppercase(Locale.US).take(12)}", autoHideMs = 2400L)
        return onPcDelegate(pcAction, pcParamsJson)
    }

    override fun isAbortRequested(): Boolean = ScreenControlBus.abortAllRequested

    override fun resetAbort() {
        ScreenControlBus.resetAbort()
    }

    override fun onCursorStatus(badge: String, isAlert: Boolean) {
        AgentCursorController.showTransientAction(
            badge = badge.uppercase(Locale.US).take(22),
            isAlert = isAlert,
            autoHideMs = 2800L,
        )
        ScreenControlBus.publishStep(badge.uppercase(Locale.US))
    }

    override fun onCursorPinChanged(pinned: Boolean, badge: String) {
        AgentCursorController.setAgentCursorPinned(pinned, badge)
    }

    override fun onSpeakProgress(message: String) {
        if (message.isNotBlank()) onSpeak(message)
    }

    private suspend fun executeTapNode(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
        obs: AgentObservationSnapshot,
    ): AgentActionExecResult {
        val snapshot = latestNodes.firstOrNull { step.nodeId.isNotBlank() && it.id == step.nodeId }
            ?: if (step.targetLabel.isNotBlank()) {
                val needle = step.targetLabel.lowercase(Locale.US)
                latestNodes.firstOrNull { it.primaryLabel.lowercase(Locale.US) == needle }
                    ?: latestNodes.firstOrNull { it.primaryLabel.lowercase(Locale.US).contains(needle) }
            } else {
                null
            }

        if (snapshot != null) {
            AgentCursorController.glideTo(
                targetX = snapshot.centerX.toFloat(),
                targetY = snapshot.centerY.toFloat(),
                badge = step.badge.ifBlank { "TAP" },
                durationMs = 260L,
            )
            val outcome = service.tapSnapshotNode(snapshot, showHighlight = showTapHighlight)
            return AgentActionExecResult(outcome.success, outcome.message)
        }

        // Coordinate fallback when node IDs shift between observe and act
        if (step.normalizedX != null && step.normalizedY != null) {
            val res = executeTapCoords(service, step, obs, doubleTap = false, longPress = false)
            return res.copy(usedFallback = true)
        }
        return AgentActionExecResult(false, "Target node '${step.targetLabel.ifBlank { step.nodeId }}' not found.")
    }

    private suspend fun executeTapCoords(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
        obs: AgentObservationSnapshot,
        doubleTap: Boolean,
        longPress: Boolean,
    ): AgentActionExecResult {
        val nx = step.normalizedX ?: return AgentActionExecResult(false, "Missing x coordinate.")
        val ny = step.normalizedY ?: return AgentActionExecResult(false, "Missing y coordinate.")
        val px = ((nx / 1000f) * obs.screenWidth).toInt().coerceIn(1, obs.screenWidth - 1)
        val py = ((ny / 1000f) * obs.screenHeight).toInt().coerceIn(1, obs.screenHeight - 1)
        AgentCursorController.glideTo(
            targetX = px.toFloat(),
            targetY = py.toFloat(),
            badge = step.badge.ifBlank { "TAP" },
            durationMs = 260L,
        )
        val ok = service.tapAt(px, py, doubleTap = doubleTap, longPress = longPress, showHighlight = showTapHighlight)
        return AgentActionExecResult(
            success = ok,
            outcomeSummary = if (ok) "Tapped ($nx,$ny)" else "Tap gesture failed at ($nx,$ny)",
        )
    }

    private suspend fun executeTypeText(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
    ): AgentActionExecResult {
        val text = step.text
        if (text.isBlank()) return AgentActionExecResult(false, "No text provided to type.")
        val targetNode = latestNodes.firstOrNull { step.nodeId.isNotBlank() && it.id == step.nodeId }
            ?: latestNodes.firstOrNull { it.editable && !it.isPassword }
        if (targetNode != null) {
            AgentCursorController.glideTo(
                targetX = targetNode.centerX.toFloat(),
                targetY = targetNode.centerY.toFloat(),
                badge = "TYPING",
                durationMs = 220L,
            )
            service.tapSnapshotNode(targetNode, showHighlight = showTapHighlight)
            kotlinx.coroutines.delay(140L)
        }
        val out = service.typeText(
            text = text,
            append = step.appendText,
            clearOnly = false,
            preferSearchBox = step.targetLabel.contains("search", ignoreCase = true),
            showHighlight = showTapHighlight,
        )
        if (!out.success) {
            val cur = AgentCursorController.state.value
            val fallback = service.typeTextAtCursor(
                text = text,
                cursorX = cur.x.toInt(),
                cursorY = cur.y.toInt(),
                append = step.appendText,
                showHighlight = showTapHighlight,
            )
            return AgentActionExecResult(fallback.success, fallback.message, usedFallback = true)
        }
        return AgentActionExecResult(out.success, out.message)
    }

    private suspend fun executeScroll(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
    ): AgentActionExecResult {
        val dir = when (step.direction.uppercase(Locale.US)) {
            "UP" -> ScrollDirection.UP
            "LEFT" -> ScrollDirection.LEFT
            "RIGHT" -> ScrollDirection.RIGHT
            else -> ScrollDirection.DOWN
        }
        val (w, h) = service.getScreenSize()
        val startX = w * 0.5f
        val startY = when (dir) {
            ScrollDirection.DOWN -> h * 0.72f
            ScrollDirection.UP -> h * 0.28f
            else -> h * 0.5f
        }
        val endX = when (dir) {
            ScrollDirection.LEFT -> w * 0.20f
            ScrollDirection.RIGHT -> w * 0.80f
            else -> startX
        }
        val endY = when (dir) {
            ScrollDirection.DOWN -> h * 0.28f
            ScrollDirection.UP -> h * 0.72f
            else -> startY
        }
        AgentCursorController.swipeVisual(startX, startY, endX, endY, badge = "SCROLL ${dir.label}")
        val out = service.scrollScreen(dir, ScrollDistance.NORMAL, showHighlight = showTapHighlight)
        return AgentActionExecResult(out.success, out.message)
    }

    private suspend fun executeOpenApp(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
    ): AgentActionExecResult {
        val query = step.appName.ifBlank { step.targetLabel }.trim()
        if (query.isEmpty()) return AgentActionExecResult(false, "Missing app name.")
        val label = capabilities.resolveAppLabel(query) ?: query
        if (visualAppLaunchEnabled) {
            val res = VisualAppLauncher.launchAppVisually(
                service = service,
                rawQuery = query,
                resolvedLabel = label,
                badgePrefix = "AGENT · ",
            )
            if (res.success) {
                return AgentActionExecResult(true, res.message)
            }
        }
        val fallback = capabilities.findAndLaunchApp(query)
        return AgentActionExecResult(
            success = fallback.isSuccess,
            outcomeSummary = fallback.getOrElse { "Could not open $label." },
            usedFallback = visualAppLaunchEnabled,
        )
    }

    private fun executeGlobalNav(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
    ): AgentActionExecResult {
        val target = when (step.navTarget.uppercase(Locale.US)) {
            "HOME" -> GlobalNavTarget.HOME
            "RECENTS" -> GlobalNavTarget.RECENTS
            "NOTIFICATIONS" -> GlobalNavTarget.NOTIFICATIONS
            "QUICK_SETTINGS" -> GlobalNavTarget.QUICK_SETTINGS
            else -> GlobalNavTarget.BACK
        }
        val out = service.runGlobalShortcut(target)
        return AgentActionExecResult(out.success, out.message)
    }

    private fun scaleForVision(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth) return source
        val ratio = maxWidth.toFloat() / source.width.toFloat()
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return try {
            Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
        } catch (_: Exception) {
            source
        }
    }
}
