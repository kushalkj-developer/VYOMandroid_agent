package com.example.accessibility

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

data class VisualLaunchResult(
    val success: Boolean,
    val appLabel: String,
    val message: String,
    val stepTag: String,
)

/**
 * Orchestrates strict visual app launching via Accessibility + Agent Cursor:
 * Home screen -> scan & swipe Home pages -> open App Drawer & scroll/search ->
 * glide cursor to app icon -> animate tap ripple -> tap icon.
 */
object VisualAppLauncher {

    private const val MAX_HOME_PAGE_SWIPES = 4
    private const val MAX_DRAWER_SCROLLS = 6

    suspend fun launchAppVisually(
        service: ZioAccessibilityService,
        rawQuery: String,
        resolvedLabel: String? = null,
        badgePrefix: String = "",
        ownPackageName: String = service.packageName,
    ): VisualLaunchResult {
        val cleanedRaw = com.example.hub.VyomCommandRegistry.cleanAppQuery(rawQuery)
        val cleanedResolved = resolvedLabel?.let { com.example.hub.VyomCommandRegistry.cleanAppQuery(it) }
        val displayLabel = (cleanedResolved?.takeIf { it.isNotBlank() }
            ?: resolvedLabel?.trim()?.takeIf { it.isNotBlank() }
            ?: cleanedRaw).ifBlank { rawQuery.trim() }
        val candidateQueries = buildCandidateQueries(rawQuery, resolvedLabel)
        if (candidateQueries.isEmpty()) {
            return VisualLaunchResult(false, displayLabel, "No app name provided.", "EMPTY APP NAME")
        }

        ScreenControlBus.resetAbort()
        val (w, h) = service.getScreenSize()
        AgentCursorController.updateScreenBounds(w, h)

        val homeBadge = "${badgePrefix}GOING HOME"
        ScreenControlBus.publishStep(homeBadge)
        AgentCursorController.glideTo(
            targetX = w * 0.5f,
            targetY = h * 0.90f,
            badge = homeBadge,
            durationMs = 100L,
        )
        val seqBeforeHome = ScreenControlBus.currentEventSeq()
        val wentHome = service.runGlobalShortcut(GlobalNavTarget.HOME).success
        if (!wentHome) {
            AgentCursorController.showTransientAction(
                badge = "HOME FAILED",
                isAlert = true,
                autoHideMs = 2000L,
            )
            return VisualLaunchResult(
                success = false,
                appLabel = displayLabel,
                message = "Unable to navigate to the Home screen.",
                stepTag = "HOME FAILED",
            )
        }
        ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeHome, timeoutMs = 400L)

        // Ensure launcher settled
        if (ScreenControlBus.abortAllRequested) return abortedResult(displayLabel)

        // Step 1: Scan current Home page + swipe across Home pages
        var prevSignature = ""
        for (pageIdx in 0..MAX_HOME_PAGE_SWIPES) {
            if (ScreenControlBus.abortAllRequested) return abortedResult(displayLabel)

            val tree = service.snapshotUiTree().filter { it.width > 0 && it.height > 0 }
            findLauncherIconMatch(tree, candidateQueries)?.let { iconNode ->
                return tapFoundAppIcon(service, iconNode, displayLabel, badgePrefix)
            }

            val sig = treeSignature(tree)
            if (pageIdx > 0 && sig == prevSignature) {
                break // Reached end of Home pages
            }
            prevSignature = sig

            if (pageIdx < MAX_HOME_PAGE_SWIPES) {
                val pageBadge = "${badgePrefix}PAGE ${pageIdx + 2}"
                ScreenControlBus.publishStep(pageBadge)
                val sx = w * 0.82f
                val ex = w * 0.18f
                val sy = h * 0.48f
                val seqBeforeSwipe = ScreenControlBus.currentEventSeq()
                coroutineScope {
                    launch { service.performRawSwipe(sx, sy, ex, sy, durationMs = 150L) }
                    launch {
                        AgentCursorController.swipeVisual(
                            startX = sx,
                            startY = sy,
                            endX = ex,
                            endY = sy,
                            badge = pageBadge,
                            durationMs = 150L,
                        )
                    }
                }
                ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeSwipe, timeoutMs = 350L)
            }
        }

        if (ScreenControlBus.abortAllRequested) return abortedResult(displayLabel)

        // Step 2: Swipe up to open the App Drawer
        val drawerBadge = "${badgePrefix}APP DRAWER"
        ScreenControlBus.publishStep(drawerBadge)
        val seqBeforeDrawer = ScreenControlBus.currentEventSeq()
        coroutineScope {
            launch {
                service.performRawSwipe(
                    startX = w * 0.5f,
                    startY = h * 0.78f,
                    endX = w * 0.5f,
                    endY = h * 0.24f,
                    durationMs = 170L,
                )
            }
            launch {
                AgentCursorController.swipeVisual(
                    startX = w * 0.5f,
                    startY = h * 0.78f,
                    endX = w * 0.5f,
                    endY = h * 0.24f,
                    badge = drawerBadge,
                    durationMs = 170L,
                )
            }
        }
        ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeDrawer, timeoutMs = 400L)

        // Step 3: Search / scroll down through the App Drawer
        var prevDrawerSig = ""
        for (scrollIdx in 0..MAX_DRAWER_SCROLLS) {
            if (ScreenControlBus.abortAllRequested) return abortedResult(displayLabel)

            val drawerTree = service.snapshotUiTree().filter { it.width > 0 && it.height > 0 }
            findLauncherIconMatch(drawerTree, candidateQueries)?.let { iconNode ->
                return tapFoundAppIcon(service, iconNode, displayLabel, badgePrefix)
            }

            val sig = treeSignature(drawerTree)
            if (scrollIdx > 0 && sig == prevDrawerSig) {
                break // Reached bottom of drawer
            }
            prevDrawerSig = sig

            if (scrollIdx < MAX_DRAWER_SCROLLS) {
                val scanBadge = "${badgePrefix}FINDING ${displayLabel.uppercase(Locale.US).take(12)}"
                ScreenControlBus.publishStep(scanBadge)
                val seqBeforeScroll = ScreenControlBus.currentEventSeq()
                coroutineScope {
                    launch {
                        service.performRawSwipe(
                            startX = w * 0.5f,
                            startY = h * 0.72f,
                            endX = w * 0.5f,
                            endY = h * 0.28f,
                            durationMs = 150L,
                        )
                    }
                    launch {
                        AgentCursorController.swipeVisual(
                            startX = w * 0.5f,
                            startY = h * 0.72f,
                            endX = w * 0.5f,
                            endY = h * 0.28f,
                            badge = scanBadge,
                            durationMs = 150L,
                        )
                    }
                }
                ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeScroll, timeoutMs = 350L)
            }
        }

        // Step 4: If launcher exposes a drawer search bar, use it visually
        if (ScreenControlBus.abortAllRequested) return abortedResult(displayLabel)
        val postDrawerTree = service.snapshotUiTree().filter { it.width > 0 && it.height > 0 }
        val drawerSearch = AccessibilityNodeMatcher.findSearchInput(postDrawerTree)
        if (drawerSearch != null) {
            val searchBadge = "${badgePrefix}SEARCH DRAWER"
            ScreenControlBus.publishStep(searchBadge)
            AgentCursorController.glideTo(
                targetX = drawerSearch.centerX.toFloat(),
                targetY = drawerSearch.centerY.toFloat(),
                badge = searchBadge,
                durationMs = 110L,
                clickRipple = true,
                typing = true,
            )
            val seqTap = ScreenControlBus.currentEventSeq()
            service.tapSnapshotNode(drawerSearch, showHighlight = true)
            ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqTap, timeoutMs = 250L)
            val seqType = ScreenControlBus.currentEventSeq()
            service.typeText(
                text = displayLabel,
                append = false,
                preferSearchBox = true,
                showHighlight = false,
            )
            ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqType, timeoutMs = 400L)

            val searchResults = service.snapshotUiTree().filter { it.width > 0 && it.height > 0 }
            // Avoid tapping the search EditText itself when matching icon labels
            val nonSearchNodes = searchResults.filter { !it.editable && it.id != drawerSearch.id }
            findLauncherIconMatch(nonSearchNodes, candidateQueries)?.let { iconNode ->
                return tapFoundAppIcon(service, iconNode, displayLabel, badgePrefix)
            }
        }

        AgentCursorController.showTransientAction(
            badge = "ICON NOT FOUND",
            isAlert = true,
            autoHideMs = 2200L,
        )
        return VisualLaunchResult(
            success = false,
            appLabel = displayLabel,
            message = "Checked Home screen and App Drawer, but could not find the $displayLabel icon.",
            stepTag = "APP ICON NOT FOUND",
        )
    }

    private suspend fun tapFoundAppIcon(
        service: ZioAccessibilityService,
        iconNode: UiNodeSnapshot,
        displayLabel: String,
        badgePrefix: String,
    ): VisualLaunchResult {
        val openBadge = "${badgePrefix}OPENING ${displayLabel.uppercase(Locale.US).take(14)}"
        ScreenControlBus.publishStep(openBadge)
        AgentCursorController.glideTo(
            targetX = iconNode.centerX.toFloat(),
            targetY = iconNode.centerY.toFloat(),
            badge = openBadge,
            durationMs = 110L,
            clickRipple = true,
        )
        val tapped = service.tapSnapshotNode(iconNode, showHighlight = true)
        return VisualLaunchResult(
            success = tapped.success,
            appLabel = displayLabel,
            message = if (tapped.success) "Opened $displayLabel visually." else tapped.message,
            stepTag = openBadge,
        )
    }

    private fun abortedResult(displayLabel: String): VisualLaunchResult {
        AgentCursorController.showTransientAction(
            badge = "ABORTED",
            isAlert = true,
            autoHideMs = 1800L,
        )
        return VisualLaunchResult(false, displayLabel, "Visual launch aborted.", "ABORTED")
    }

    fun buildCandidateQueries(rawQuery: String, resolvedLabel: String?): List<String> {
        val cleanedCandidates = com.example.hub.VyomCommandRegistry.cleanAppQueryCandidates(rawQuery)
        return buildList {
            resolvedLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            cleanedCandidates.forEach { q ->
                if (q.isNotBlank() && none { it.equals(q, ignoreCase = true) }) add(q)
            }
            if (isEmpty()) {
                rawQuery.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }
    }

    fun findLauncherIconMatch(
        nodes: List<UiNodeSnapshot>,
        candidateQueries: List<String>,
    ): UiNodeSnapshot? {
        for (query in candidateQueries) {
            val cleanQuery = AccessibilityNodeMatcher.normalize(query)
            if (cleanQuery.isEmpty()) continue
            val candidates = nodes.filter { node ->
                node.width in 24..600 &&
                    node.height in 24..600 &&
                    !node.editable &&
                    !node.scrollable &&
                    (node.clickable || node.parentClickable ||
                        node.className.contains("TextView", ignoreCase = true) ||
                        node.className.contains("Bubble", ignoreCase = true) ||
                        node.className.contains("ImageView", ignoreCase = true))
            }
            // Prefer exact normalized label matches first
            val exact = candidates.firstOrNull { node ->
                val t = AccessibilityNodeMatcher.normalize(node.text)
                val d = AccessibilityNodeMatcher.normalize(node.contentDescription)
                t == cleanQuery || d == cleanQuery
            }
            if (exact != null) return exact

            val fuzzy = AccessibilityNodeMatcher.findClickableMatch(candidates, query)
            if (fuzzy != null) return fuzzy
        }
        return null
    }

    private fun treeSignature(nodes: List<UiNodeSnapshot>): String {
        return nodes.take(30).joinToString("|") { "${it.primaryLabel}@${it.centerX},${it.centerY}" }
    }
}
