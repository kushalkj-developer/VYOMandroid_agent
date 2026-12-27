package com.example.agent

import com.example.accessibility.UiNodeSnapshot
import java.util.Locale

/**
 * Pure, unit-testable grounding, screenshot throttling, screen-context classification,
 * and deterministic self-recovery policy for VYOM's mobile operator agent.
 */
object AgentGroundingPolicy {

    const val MIN_SCREENSHOT_INTERVAL_MS: Long = 1_100L
    const val DEFAULT_NODE_LIMIT: Int = 60

    enum class ScreenshotDecision {
        CAPTURE_LIVE,
        REUSE_CACHED,
        SKIP_THROTTLED,
    }

    data class ScreenClassification(
        val kind: AgentScreenKind,
        val dismissLabel: String = "",
    )

    private val PERMISSION_PACKAGE_PREFIXES = listOf(
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

    private val PERMISSION_PROMPT_KEYWORDS = listOf(
        "while using the app",
        "only this time",
        "don't allow",
        "allow all the time",
        "allow notifications",
        "access your location",
        "access your camera",
        "record audio",
    )

    private val SAFE_POPUP_DISMISS_LABELS = listOf(
        "not now",
        "no thanks",
        "no, thanks",
        "maybe later",
        "skip",
        "skip for now",
        "got it",
        "dismiss",
        "close",
        "continue without",
        "accept all",
        "reject all",
        "decline optional",
        "i understand",
    )

    private val LOGIN_WALL_KEYWORDS = listOf(
        "sign in",
        "log in",
        "login",
        "create account",
        "continue with google",
        "enter your password",
        "forgot password",
    )

    private val BLOCKED_RESOURCE_TAIL_TOKENS = setOf(
        "root", "container", "layout", "frame", "content", "wrapper", "parent",
        "main", "view", "group", "linear", "relative", "constraint", "recycler",
    )

    /**
     * Decides whether to invoke Android's rate-limited Accessibility screenshot API,
     * reuse the previous scaled bitmap (same screen), or skip cleanly on DOM.
     */
    fun decideScreenshotAction(
        includeScreenshot: Boolean,
        nowMs: Long,
        lastCaptureAtMs: Long,
        currentUiSignature: String,
        lastCapturedSignature: String,
        hasCachedBitmap: Boolean,
        minIntervalMs: Long = MIN_SCREENSHOT_INTERVAL_MS,
    ): ScreenshotDecision {
        if (!includeScreenshot) return ScreenshotDecision.SKIP_THROTTLED
        if (hasCachedBitmap && currentUiSignature.isNotBlank() && currentUiSignature == lastCapturedSignature) {
            return ScreenshotDecision.REUSE_CACHED
        }
        val elapsed = nowMs - lastCaptureAtMs
        if (lastCaptureAtMs > 0L && elapsed in 0L until minIntervalMs) {
            return ScreenshotDecision.SKIP_THROTTLED
        }
        return ScreenshotDecision.CAPTURE_LIVE
    }

    /**
     * Synthesizes a human-readable label for icon-only buttons using text, description,
     * hint, sibling search-icon context, or clean resource-id tail words.
     */
    fun deriveReadableLabel(node: UiNodeSnapshot): String {
        val primary = node.primaryLabel.trim()
        if (primary.isNotEmpty()) return primary
        if (node.nearSearchIcon && node.isInteractive) return "Search"
        val rawTail = node.viewIdResourceName.substringAfterLast('/').trim()
        if (rawTail.isNotEmpty()) {
            val cleaned = rawTail
                .replace(Regex("""([a-z])([A-Z])"""), "$1 $2")
                .replace(Regex("""[_.\-]+"""), " ")
                .trim()
                .lowercase(Locale.US)
            val meaningfulTokens = cleaned.split(' ')
                .filter { it.length >= 2 && it !in BLOCKED_RESOURCE_TAIL_TOKENS }
            if (meaningfulTokens.isNotEmpty()) {
                return meaningfulTokens.joinToString(" ")
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                    .take(40)
            }
        }
        return ""
    }

    /**
     * True when the node's center lies inside the visible screen bounds.
     */
    fun isNodeInViewport(node: UiNodeSnapshot, screenWidth: Int, screenHeight: Int): Boolean {
        if (screenWidth <= 0 || screenHeight <= 0) return true
        val cx = node.centerX
        val cy = node.centerY
        return cx in 0..screenWidth && cy in 0..screenHeight && node.width > 0 && node.height > 0
    }

    /**
     * High-signal ranking that keeps focused inputs, editable boxes, search icons,
     * on-screen interactive targets, scrollable containers, and key labels inside the
     * planner's token budget instead of dumping empty or off-screen wrappers.
     */
    fun rankAndSelectNodes(
        rawNodes: List<UiNodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int,
        limit: Int = DEFAULT_NODE_LIMIT,
    ): List<AgentObservationNode> {
        val safeLimit = limit.coerceIn(10, 100)
        return rawNodes
            .mapNotNull { n ->
                val derivedLabel = deriveReadableLabel(n)
                val keep = n.isInteractive || n.scrollable || derivedLabel.isNotBlank()
                if (!keep) return@mapNotNull null
                val inViewport = isNodeInViewport(n, screenWidth, screenHeight)
                val priority = computeNodePriority(n, derivedLabel, inViewport)
                Triple(n, derivedLabel, Pair(inViewport, priority))
            }
            .sortedWith(
                compareByDescending<Triple<UiNodeSnapshot, String, Pair<Boolean, Int>>> { it.third.second }
                    .thenBy { it.first.centerY }
                    .thenBy { it.first.centerX },
            )
            .take(safeLimit)
            .map { (n, label, meta) ->
                AgentObservationNode(
                    id = n.id,
                    label = if (n.isPassword) "" else label,
                    resourceId = n.viewIdResourceName,
                    className = n.className,
                    centerX = n.centerX,
                    centerY = n.centerY,
                    clickable = n.clickable || n.parentClickable,
                    editable = n.editable,
                    scrollable = n.scrollable,
                    isPassword = n.isPassword,
                    focused = n.focused,
                    inViewport = meta.first,
                    nearSearchIcon = n.nearSearchIcon,
                    nodeHash = n.effectiveHash,
                )
            }
    }

    private fun computeNodePriority(
        node: UiNodeSnapshot,
        label: String,
        inViewport: Boolean,
    ): Int {
        var score = 0
        if (inViewport) score += 100
        if (node.focused && !node.isPassword) score += 80
        if (node.editable && !node.isPassword) score += 55
        if (node.nearSearchIcon && node.isInteractive) score += 45
        if (node.isInteractive) score += 35
        if (node.scrollable) score += 20
        if (label.isNotBlank()) score += 18
        if (node.isPassword) score -= 40
        val lowerLabel = label.lowercase(Locale.US)
        if (lowerLabel.contains("search") || lowerLabel.contains("submit") || lowerLabel.contains("send") || lowerLabel.contains("allow")) {
            score += 12
        }
        return score
    }

    /**
     * Classifies the active screen so the planner and recovery engine know immediately
     * when a system permission prompt, safe promo/cookie popup, login wall, or blank splash is showing.
     */
    fun classifyScreenContext(
        packageName: String,
        nodes: List<AgentObservationNode>,
    ): ScreenClassification {
        val pkgLower = packageName.trim().lowercase(Locale.US)
        val combinedLabels = nodes
            .filterNot { it.isPassword }
            .map { it.label.trim() }
            .filter { it.isNotEmpty() }
        val combinedLower = combinedLabels.joinToString(" | ").lowercase(Locale.US)

        if (PERMISSION_PACKAGE_PREFIXES.any { pkgLower.startsWith(it) } ||
            PERMISSION_PROMPT_KEYWORDS.any { combinedLower.contains(it) }
        ) {
            return ScreenClassification(kind = AgentScreenKind.PERMISSION_DIALOG)
        }

        // Only detect safe non-destructive popups/banners; never auto-dismiss delete/pay/send dialogs.
        val hasSensitiveAction = Regex("""\b(pay|payment|payments|purchase|buy|checkout|order|billing|upi|delete|remove|uninstall|transfer|send money|otp|password)\b""")
            .containsMatchIn(combinedLower)
        if (!hasSensitiveAction) {
            val safeDismissNode = nodes.firstOrNull { n ->
                if (!n.clickable || n.isPassword) return@firstOrNull false
                val lbl = n.label.trim().lowercase(Locale.US)
                lbl.isNotEmpty() && SAFE_POPUP_DISMISS_LABELS.any { candidate -> lbl == candidate || lbl.startsWith("$candidate ") }
            }
            if (safeDismissNode != null && nodes.size <= 24) {
                return ScreenClassification(
                    kind = AgentScreenKind.POPUP_OVERLAY,
                    dismissLabel = safeDismissNode.label.trim(),
                )
            }
        }

        val hasPasswordField = nodes.any { it.isPassword }
        val loginSignals = LOGIN_WALL_KEYWORDS.count { combinedLower.contains(it) }
        if (hasPasswordField || loginSignals >= 2) {
            return ScreenClassification(kind = AgentScreenKind.LOGIN_WALL)
        }

        val interactiveCount = nodes.count { !it.isPassword && (it.clickable || it.editable) }
        if (!hasSensitiveAction && interactiveCount == 0 && combinedLabels.sumOf { it.length } <= 48) {
            return ScreenClassification(kind = AgentScreenKind.EMPTY_SPLASH)
        }
        if (!hasSensitiveAction && interactiveCount == 1 && nodes.size <= 2 &&
            (combinedLower.contains("loading") || combinedLower.contains("please wait"))
        ) {
            return ScreenClassification(kind = AgentScreenKind.EMPTY_SPLASH)
        }

        return ScreenClassification(kind = AgentScreenKind.APP)
    }

    /**
     * Returns true when the soft keyboard (IME) is open and likely covering a lower-screen target.
     */
    fun isKeyboardObstructingTarget(obs: AgentObservationSnapshot, targetY: Int): Boolean {
        if (!obs.keyboardVisible || obs.screenHeight <= 0) return false
        return targetY >= (obs.screenHeight * 0.58f).toInt()
    }

    /**
     * Produces a safe, zero-LLM deterministic recovery action when the agent gets stuck
     * or hits a benign dismissible overlay. Returns null if escalation to Vision LLM is better.
     *
     * Safety invariant: NEVER auto-taps permission grants, payments, sends, deletes, or login buttons.
     */
    fun buildDeterministicRecoveryAction(
        obs: AgentObservationSnapshot,
        stuckCount: Int,
        lastAction: AgentActionType?,
        lastTargetY: Int?,
        alreadyScrolledDown: Boolean,
        alreadyDismissedKeyboard: Boolean,
    ): AgentPlannedStep? {
        if (stuckCount < 2) return null
        if (obs.screenKind == AgentScreenKind.PERMISSION_DIALOG || obs.screenKind == AgentScreenKind.LOGIN_WALL) {
            return null
        }

        // 1. Dismiss safe non-destructive popup/cookie/promo overlay
        if (obs.screenKind == AgentScreenKind.POPUP_OVERLAY && obs.popupDismissLabel.isNotBlank()) {
            val target = obs.nodes.firstOrNull {
                it.clickable && !it.isPassword && it.label.equals(obs.popupDismissLabel, ignoreCase = true)
            }
            if (target != null) {
                return AgentPlannedStep(
                    action = AgentActionType.TAP_NODE,
                    nodeId = target.id,
                    targetLabel = target.label,
                    badge = "DISMISS POPUP",
                    reasoning = "Auto-dismissing blocking '${target.label}' overlay after stuck steps.",
                    declaredRisk = AgentRiskLevel.LOW,
                )
            }
        }

        // 2. Hide soft keyboard if it is likely obstructing a lower-screen tap target
        if (obs.keyboardVisible &&
            !alreadyDismissedKeyboard &&
            lastAction in setOf(AgentActionType.TAP_NODE, AgentActionType.TAP_XY) &&
            lastTargetY != null &&
            isKeyboardObstructingTarget(obs, lastTargetY)
        ) {
            return AgentPlannedStep(
                action = AgentActionType.GLOBAL_NAV,
                navTarget = "BACK",
                badge = "HIDE KB",
                reasoning = "Keyboard appears to cover lower-screen target; pressing BACK to reveal it.",
                declaredRisk = AgentRiskLevel.LOW,
            )
        }

        // 3. Scroll-to-discover on scrollable screens
        val hasScrollable = obs.nodes.any { it.scrollable }
        if (hasScrollable && lastAction != AgentActionType.SCROLL) {
            val dir = if (alreadyScrolledDown) "UP" else "DOWN"
            return AgentPlannedStep(
                action = AgentActionType.SCROLL,
                direction = dir,
                badge = "RECOVER $dir",
                reasoning = "Screen unchanged after $stuckCount attempts; scrolling $dir to reveal targets.",
                declaredRisk = AgentRiskLevel.LOW,
            )
        }

        return null
    }
}
