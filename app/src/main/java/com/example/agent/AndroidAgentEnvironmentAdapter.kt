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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Hardware adapter connecting UniversalVisionAgentEngine to Android Accessibility,
 * MK.II Agent Cursor, direct fast app launching, DOM-first + smart Vision planning,
 * and PC Hub delegation.
 */
class AndroidAgentEnvironmentAdapter(
    private val context: Context,
    private val assistantRepo: JarvisAssistantRepository,
    private val runtimeContextProvider: () -> AssistantRuntimeContext,
    private val showTapHighlight: Boolean,
    private val visualAppLaunchEnabled: Boolean,
    private val fastDirectAppLaunch: Boolean = true,
    private val keepCursorPinnedOnExit: () -> Boolean = { false },
    private val onPcDelegate: suspend (action: String, paramsJson: String) -> AgentPcDelegateResult,
    private val onSpeak: (String) -> Unit,
) : AgentEnvironmentAdapter {

    private val capabilities = JarvisDeviceCapabilities(context.applicationContext)

    @Volatile
    private var latestNodes: List<UiNodeSnapshot> = emptyList()

    @Volatile
    private var latestBitmap: Bitmap? = null

    @Volatile
    private var lastScreenshotAtMs: Long = 0L

    @Volatile
    private var lastScreenshotSignature: String = ""

    override suspend fun observe(): AgentObservationSnapshot = observe(includeScreenshot = true)

    override suspend fun observeFast(): AgentObservationSnapshot = observe(includeScreenshot = false)

    override suspend fun awaitScreenChange(
        beforeObs: AgentObservationSnapshot,
        planned: AgentPlannedStep,
        maxWaitMs: Long,
    ): AgentObservationSnapshot {
        val deadlineMs = System.currentTimeMillis() + maxWaitMs.coerceAtLeast(150L)
        var latest = observeFast()
        fun isReady(snap: AgentObservationSnapshot): Boolean {
            if (planned.action == AgentActionType.OPEN_APP) {
                val pkgChanged = snap.packageName.isNotBlank() && snap.packageName != beforeObs.packageName
                val matchesTarget = planned.appName.isNotBlank() &&
                    UniversalVisionAgentEngine.packageRoughlyMatchesApp(snap.packageName, planned.appName)
                val interactiveCount = snap.nodes.count { !it.isPassword && (it.clickable || it.editable) }
                return (pkgChanged || matchesTarget) && interactiveCount >= 3
            }
            return snap.uiSignature != beforeObs.uiSignature
        }
        if (isReady(latest)) return latest

        var seq = ScreenControlBus.currentEventSeq()
        while (true) {
            if (ScreenControlBus.abortAllRequested) return latest
            val remaining = deadlineMs - System.currentTimeMillis()
            if (remaining <= 0L) return latest
            val ev = ScreenControlBus.awaitNextWindowEvent(sinceSeq = seq, timeoutMs = remaining) ?: return latest
            seq = ev.seq
            latest = observeFast()
            if (isReady(latest)) return latest
        }
    }

    override suspend fun clearStagedDraftInPlace(): Boolean {
        val service = ScreenControlBus.currentService() ?: return false
        return service.typeText(
            text = "",
            append = false,
            clearOnly = true,
            preferSearchBox = false,
            showHighlight = false,
        ).success
    }

    override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot {
        val service = ScreenControlBus.currentService()
            ?: return AgentObservationSnapshot(
                packageName = "",
                screenWidth = 1080,
                screenHeight = 2400,
                nodes = emptyList(),
                hasScreenshot = false,
            )

        val (w, h) = service.getScreenSize()
        val safeW = w.coerceAtLeast(1)
        val safeH = h.coerceAtLeast(1)
        AgentCursorController.updateScreenBounds(safeW, safeH)
        val pkg = service.currentActivePackage()
        val rawNodes = service.snapshotUiTree()
        latestNodes = rawNodes

        val mapped = AgentGroundingPolicy.rankAndSelectNodes(
            rawNodes = rawNodes,
            screenWidth = safeW,
            screenHeight = safeH,
            limit = AgentGroundingPolicy.DEFAULT_NODE_LIMIT,
        )
        val keyboardVisible = service.isKeyboardVisible()
        val classification = AgentGroundingPolicy.classifyScreenContext(pkg, mapped)
        val uiSig = AgentSafetyGuard.buildUiSignature(pkg, mapped)

        val decision = AgentGroundingPolicy.decideScreenshotAction(
            includeScreenshot = includeScreenshot,
            nowMs = System.currentTimeMillis(),
            lastCaptureAtMs = lastScreenshotAtMs,
            currentUiSignature = uiSig,
            lastCapturedSignature = lastScreenshotSignature,
            hasCachedBitmap = latestBitmap != null,
        )

        var screenshotThrottled = false
        val activeBitmap: Bitmap? = when (decision) {
            AgentGroundingPolicy.ScreenshotDecision.REUSE_CACHED -> latestBitmap
            AgentGroundingPolicy.ScreenshotDecision.SKIP_THROTTLED -> {
                if (includeScreenshot) screenshotThrottled = true
                null
            }
            AgentGroundingPolicy.ScreenshotDecision.CAPTURE_LIVE -> {
                val rawBmp = try {
                    service.takeScreenshotBitmapCompat()
                } catch (_: Exception) {
                    null
                }
                val scaled = rawBmp?.let { scaleForVision(it, maxWidth = 512) }
                if (scaled != null) {
                    latestBitmap = scaled
                    lastScreenshotAtMs = System.currentTimeMillis()
                    lastScreenshotSignature = uiSig
                } else {
                    screenshotThrottled = true
                }
                scaled
            }
        }

        return AgentObservationSnapshot(
            packageName = pkg,
            screenWidth = safeW,
            screenHeight = safeH,
            nodes = mapped,
            hasScreenshot = activeBitmap != null,
            keyboardVisible = keyboardVisible,
            screenKind = classification.kind,
            popupDismissLabel = classification.dismissLabel,
            screenshotThrottled = screenshotThrottled,
        )
    }

    override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
        val bmp = if (obs.hasScreenshot) latestBitmap else null
        val fastReply = assistantRepo.planAgentStepFast(prompt = prompt, bitmap = bmp)
        if (!fastReply.isNullOrBlank()) {
            return fastReply
        }

        val strictJsonPrompt = "Reply ONLY with a single raw JSON action object (or {\"actions\":[...]}). No prose, no markdown.\n\n$prompt"
        val runtimeCtx = runtimeContextProvider()
        return if (bmp != null) {
            val res = assistantRepo.streamVisionReply(
                bitmap = bmp,
                prompt = strictJsonPrompt,
                context = runtimeCtx,
                onAttemptReset = {},
                onChunk = { _, _ -> },
            )
            res.text
        } else {
            val res = assistantRepo.streamReply(
                userMessage = strictJsonPrompt,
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
                val boundedWait = step.waitMs.coerceIn(120L, 1800L)
                AgentCursorController.showTransientAction("WAIT", autoHideMs = boundedWait + 300L)
                val seq = ScreenControlBus.currentEventSeq()
                val event = ScreenControlBus.awaitNextWindowEvent(sinceSeq = seq, timeoutMs = boundedWait)
                val msg = if (event != null) "Screen updated during wait (${event.packageName})" else "Waited ${boundedWait}ms"
                AgentActionExecResult(true, msg)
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
        AgentCursorController.showTransientAction("PC · ${pcAction.uppercase(Locale.US).take(12)}", autoHideMs = 2000L)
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
            autoHideMs = 2200L,
        )
        ScreenControlBus.publishStep(badge.uppercase(Locale.US))
    }

    override fun onCursorPinChanged(pinned: Boolean, badge: String) {
        if (!pinned && keepCursorPinnedOnExit()) return
        AgentCursorController.setAgentCursorPinned(pinned, badge)
    }

    override fun shouldKeepCursorPinnedOnExit(): Boolean = keepCursorPinnedOnExit()

    override fun onSpeakProgress(message: String) {
        if (message.isNotBlank()) onSpeak(message)
    }

    private suspend fun executeTapNode(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
        obs: AgentObservationSnapshot,
    ): AgentActionExecResult {
        val currentPkg = service.currentActivePackage()
        val freshNodes = service.snapshotUiTree()
        latestNodes = freshNodes

        if (currentPkg.isNotBlank() && obs.packageName.isNotBlank() && currentPkg != obs.packageName) {
            return AgentActionExecResult(
                success = false,
                outcomeSummary = "App switched ($currentPkg != ${obs.packageName}) before tap; stopping to re-read and re-plan. No blind clicks.",
                usedFallback = false,
            )
        }

        val targetNode = freshNodes.firstOrNull { step.nodeId.isNotBlank() && it.id == step.nodeId }
            ?: if (step.targetLabel.isNotBlank()) {
                val needle = step.targetLabel.lowercase(Locale.US)
                freshNodes.firstOrNull { it.primaryLabel.lowercase(Locale.US) == needle }
                    ?: freshNodes.firstOrNull { it.primaryLabel.lowercase(Locale.US).contains(needle) }
            } else {
                null
            }

        // Before every click or action: verify target node is still the same node that was planned
        if (targetNode == null) {
            return AgentActionExecResult(
                success = false,
                outcomeSummary = "Target node '${step.targetLabel.ifBlank { step.nodeId }}' disappeared from screen; stopping to re-read and re-plan. No blind clicks.",
                usedFallback = false,
            )
        }

        if (step.expectedNodeHash.isNotBlank() && targetNode.effectiveHash != step.expectedNodeHash) {
            return AgentActionExecResult(
                success = false,
                outcomeSummary = "Target node '${step.targetLabel.ifBlank { step.nodeId }}' changed dynamically (hash mismatch); stopping to re-read and re-plan. No blind clicks.",
                usedFallback = false,
            )
        }

        AgentCursorController.glideTo(
            targetX = targetNode.centerX.toFloat(),
            targetY = targetNode.centerY.toFloat(),
            badge = step.badge.ifBlank { "TAP" },
            durationMs = 0L,
            clickRipple = true,
        )
        val outcome = service.tapSnapshotNode(targetNode, showHighlight = showTapHighlight)
        return AgentActionExecResult(outcome.success, outcome.message)
    }

    private suspend fun executeTapCoords(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
        obs: AgentObservationSnapshot,
        doubleTap: Boolean,
        longPress: Boolean,
    ): AgentActionExecResult {
        val currentPkg = service.currentActivePackage()
        val freshNodes = service.snapshotUiTree()
        latestNodes = freshNodes

        val freshMapped = AgentGroundingPolicy.rankAndSelectNodes(
            rawNodes = freshNodes,
            screenWidth = obs.screenWidth,
            screenHeight = obs.screenHeight,
            limit = AgentGroundingPolicy.DEFAULT_NODE_LIMIT,
        )
        val freshSig = AgentSafetyGuard.buildUiSignature(currentPkg, freshMapped)
        if ((currentPkg.isNotBlank() && obs.packageName.isNotBlank() && currentPkg != obs.packageName) ||
            (freshSig != obs.uiSignature && obs.uiSignature.isNotBlank())
        ) {
            return AgentActionExecResult(
                success = false,
                outcomeSummary = "Screen state changed before coordinate click; stopping to re-read and re-plan. No blind clicks.",
                usedFallback = false,
            )
        }

        val nx = step.normalizedX ?: return AgentActionExecResult(false, "Missing x coordinate.")
        val ny = step.normalizedY ?: return AgentActionExecResult(false, "Missing y coordinate.")
        val px = ((nx / 1000f) * obs.screenWidth).toInt().coerceIn(1, obs.screenWidth - 1)
        val py = ((ny / 1000f) * obs.screenHeight).toInt().coerceIn(1, obs.screenHeight - 1)
        AgentCursorController.glideTo(
            targetX = px.toFloat(),
            targetY = py.toFloat(),
            badge = step.badge.ifBlank { "TAP" },
            durationMs = 0L,
            clickRipple = true,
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

        val freshNodes = service.snapshotUiTree()
        latestNodes = freshNodes
        val targetNode = freshNodes.firstOrNull { step.nodeId.isNotBlank() && it.id == step.nodeId }
            ?: if (step.targetLabel.isNotBlank()) {
                val needle = step.targetLabel.lowercase(Locale.US)
                freshNodes.firstOrNull { it.primaryLabel.lowercase(Locale.US) == needle }
                    ?: freshNodes.firstOrNull { it.primaryLabel.lowercase(Locale.US).contains(needle) }
            } else {
                freshNodes.firstOrNull { it.editable && !it.isPassword }
            }

        if (targetNode == null && (step.nodeId.isNotBlank() || step.targetLabel.isNotBlank())) {
            return AgentActionExecResult(
                success = false,
                outcomeSummary = "Target input field '${step.targetLabel.ifBlank { step.nodeId }}' disappeared from screen; stopping to re-read and re-plan. No blind typing.",
                usedFallback = false,
            )
        }

        if (targetNode != null && step.expectedNodeHash.isNotBlank() && targetNode.effectiveHash != step.expectedNodeHash) {
            return AgentActionExecResult(
                success = false,
                outcomeSummary = "Target input field '${step.targetLabel.ifBlank { step.nodeId }}' changed dynamically (hash mismatch); stopping to re-read and re-plan. No blind typing.",
                usedFallback = false,
            )
        }
        if (targetNode != null) {
            AgentCursorController.glideTo(
                targetX = targetNode.centerX.toFloat(),
                targetY = targetNode.centerY.toFloat(),
                badge = "TYPE",
                durationMs = 0L,
                typing = true,
            )
            if (!(targetNode.editable && targetNode.focused)) {
                val seqBeforeTap = ScreenControlBus.currentEventSeq()
                service.tapSnapshotNode(targetNode, showHighlight = showTapHighlight)
                waitForEditableReady(
                    service = service,
                    preferredNodeId = targetNode.id,
                    sinceSeq = seqBeforeTap,
                    timeoutMs = 300L,
                )
            }
        }
        val preferSearch = step.targetLabel.contains("search", ignoreCase = true) || step.submit
        val seqBeforeType = ScreenControlBus.currentEventSeq()
        val out = service.typeText(
            text = text,
            append = step.appendText,
            clearOnly = false,
            preferSearchBox = preferSearch,
            showHighlight = showTapHighlight,
        )
        var typedOk = out.success
        var summary = out.message
        var usedFallback = false
        if (!typedOk) {
            val cur = AgentCursorController.state.value
            val fallback = service.typeTextAtCursor(
                text = text,
                cursorX = cur.x.toInt(),
                cursorY = cur.y.toInt(),
                append = step.appendText,
                showHighlight = showTapHighlight,
            )
            typedOk = fallback.success
            summary = fallback.message
            usedFallback = true
        }
        if (typedOk && step.submit) {
            ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeType, timeoutMs = 150L)
            AgentCursorController.showTransientAction("SUBMIT", typing = true, autoHideMs = 1400L)
            val submitOut = service.submitOrSend(showHighlight = showTapHighlight)
            summary = if (submitOut.success) {
                "$summary + submitted"
            } else {
                "$summary (submit skipped: ${submitOut.message})"
            }
        }
        return AgentActionExecResult(typedOk, summary, usedFallback = usedFallback)
    }

    private suspend fun waitForEditableReady(
        service: ZioAccessibilityService,
        preferredNodeId: String?,
        sinceSeq: Long,
        timeoutMs: Long,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var seq = sinceSeq
        while (true) {
            val fresh = service.snapshotUiTree()
            if (fresh.isNotEmpty()) {
                latestNodes = fresh
                val ready = fresh.any { !it.isPassword && it.editable && (preferredNodeId == null || it.id == preferredNodeId) } ||
                    fresh.any { !it.isPassword && it.editable }
                if (ready) return
            }
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0L) return
            val ev = ScreenControlBus.awaitNextWindowEvent(sinceSeq = seq, timeoutMs = remaining) ?: return
            seq = ev.seq
        }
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
        // Run cursor drag animation and actual gesture concurrently for instant response
        var outcomeMessage = "Scrolled ${dir.label}."
        var outcomeOk = false
        coroutineScope {
            launch {
                AgentCursorController.swipeVisual(
                    startX,
                    startY,
                    endX,
                    endY,
                    badge = "SCROLL ${dir.label}",
                    durationMs = 110L,
                )
            }
            val out = service.scrollScreen(dir, ScrollDistance.NORMAL, showHighlight = showTapHighlight)
            outcomeOk = out.success
            outcomeMessage = out.message
        }
        return AgentActionExecResult(outcomeOk, outcomeMessage)
    }

    private suspend fun executeOpenApp(
        service: ZioAccessibilityService,
        step: AgentPlannedStep,
    ): AgentActionExecResult {
        val rawQuery = step.appName.ifBlank { step.targetLabel }.trim()
        val query = com.example.hub.VyomCommandRegistry.cleanAppQuery(rawQuery).ifBlank { rawQuery }
        if (query.isEmpty()) return AgentActionExecResult(false, "Missing app name.")
        val label = capabilities.resolveAppLabel(query) ?: query

        // Operator-speed direct launch (<150ms) with crisp MK.II cursor feedback
        if (fastDirectAppLaunch) {
            AgentCursorController.showTransientAction(
                badge = "OPEN ${label.uppercase(Locale.US).take(14)}",
                clickRipple = true,
                glideDurationMs = 0L,
                autoHideMs = 1800L,
            )
            val direct = capabilities.findAndLaunchApp(query)
            if (direct.isSuccess) {
                return AgentActionExecResult(true, direct.getOrDefault("Opened $label."))
            }
        }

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
            usedFallback = true,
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

