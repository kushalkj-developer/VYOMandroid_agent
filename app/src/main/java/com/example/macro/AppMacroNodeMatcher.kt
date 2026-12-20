package com.example.macro

import com.example.accessibility.AccessibilityNodeMatcher
import com.example.accessibility.UiNodeSnapshot
import java.util.Locale

/**
 * Pure JVM smart node matchers for built-in App Macros (WhatsApp contact verification,
 * YouTube first non-ad result selection, and search button/box discovery).
 */
object AppMacroNodeMatcher {

    private val UI_CHROME_EXACT = setOf(
        "search",
        "find",
        "back",
        "navigate up",
        "clear",
        "close",
        "chats",
        "updates",
        "communities",
        "calls",
        "status",
        "ask meta ai or search",
        "meta ai",
        "new chat",
        "camera",
        "more options",
        "home",
        "shorts",
        "subscriptions",
        "you",
        "library",
        "voice search",
        "cast",
        "filter",
        "all",
    )

    private val AD_KEYWORDS = listOf(
        "sponsored",
        "visit advertiser",
        "shop now",
        "install now",
        "why this ad",
        "google ad",
        "promoted",
        "advertisement",
        "ad badge",
    )

    private val AD_BADGE_REGEX = Regex("""(?:^|[\s·•|:\-\[\(])ad(?:$|[\s·•|:\-\]\)])""")

    private val FILTER_CHIP_LABELS = setOf(
        "filter",
        "filters",
        "all",
        "recently uploaded",
        "watched",
        "unwatched",
        "under 4 minutes",
        "over 20 minutes",
        "4 to 20 minutes",
        "channels",
        "playlists",
        "videos",
        "live",
        "new to you",
        "movies",
        "music",
        "gaming",
    )

    private val SHORTS_SHELF_KEYWORDS = listOf(
        "shorts shelf",
        "youtube shorts",
        "#shorts",
        "shorts_shelf",
        "reel_shelf",
        "reel_item",
    )

    private val EXCLUDED_PLAY_BUTTON_LABELS = setOf(
        "playlist",
        "playlists",
        "google play",
        "play store",
        "play next",
        "play games",
        "play books",
    )

    fun isAdOrSponsoredNode(node: UiNodeSnapshot): Boolean {
        val lowerText = node.text.lowercase(Locale.US).trim()
        val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
        val lowerId = node.viewIdResourceName.lowercase(Locale.US)
        val lowerCombined = "$lowerText $lowerDesc $lowerId"

        if (AD_KEYWORDS.any { lowerCombined.contains(it) }) return true
        if (AD_BADGE_REGEX.containsMatchIn(lowerText) || AD_BADGE_REGEX.containsMatchIn(lowerDesc)) return true
        if (lowerText.startsWith("ad·") || lowerDesc.startsWith("ad·")) return true
        if (lowerId.contains("ad_badge") || lowerId.contains("promoted") || lowerId.contains("sponsored")) return true
        return false
    }

    fun isShortsShelfNode(node: UiNodeSnapshot): Boolean {
        val lowerText = node.text.lowercase(Locale.US).trim()
        val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
        val lowerId = node.viewIdResourceName.lowercase(Locale.US)
        val lowerCombined = "$lowerText $lowerDesc $lowerId"
        val normLabel = AccessibilityNodeMatcher.normalize(node.primaryLabel)

        if (SHORTS_SHELF_KEYWORDS.any { lowerCombined.contains(it) }) return true
        if (normLabel == "shorts" || lowerText.startsWith("shorts ") || lowerDesc.startsWith("shorts ")) return true
        return false
    }

    fun isFilterChipNode(node: UiNodeSnapshot): Boolean {
        val normLabel = AccessibilityNodeMatcher.normalize(node.primaryLabel)
        val lowerId = node.viewIdResourceName.lowercase(Locale.US)
        val lowerCombined = "${node.text} ${node.contentDescription}".lowercase(Locale.US)
        if (normLabel in FILTER_CHIP_LABELS) return true
        if (lowerId.contains("filter_chip") || lowerId.contains("chip_cloud") || lowerId.contains("search_filter")) {
            return true
        }
        if (node.className.contains("Chip", ignoreCase = true) && node.height <= 140) return true
        if (lowerCombined.contains("filter") && node.height <= 120 && node.width <= 360) return true
        return false
    }

    fun findSearchTrigger(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return AccessibilityNodeMatcher.findSearchInput(nodes)
            ?: AccessibilityNodeMatcher.findClickableMatch(nodes, "search")
            ?: AccessibilityNodeMatcher.findClickableMatch(nodes, "find")
    }

    /**
     * Strictly matches a WhatsApp chat/contact row against [contactQuery] case-insensitively.
     * Never falls back to tapping a random row if no confident match exists.
     */
    fun findBestWhatsAppChatMatch(
        nodes: List<UiNodeSnapshot>,
        contactQuery: String,
    ): UiNodeSnapshot? {
        val normQuery = AccessibilityNodeMatcher.normalize(contactQuery)
        if (normQuery.isEmpty()) return null
        val queryTokens = normQuery.split(' ').filter { it.isNotEmpty() }

        var bestNode: UiNodeSnapshot? = null
        var bestScore = 0

        for (node in nodes) {
            if (node.width <= 0 || node.height <= 0) continue
            // Never pick the search EditText itself as a chat row
            if (node.editable || node.className.contains("EditText", ignoreCase = true)) continue
            if (!(node.clickable || node.parentClickable || node.height >= 36)) continue

            val candidates = listOf(
                AccessibilityNodeMatcher.normalize(node.text),
                AccessibilityNodeMatcher.normalize(node.contentDescription),
            ).filter { it.isNotEmpty() }
            if (candidates.isEmpty()) continue

            var rowScore = 0
            for (cand in candidates) {
                if (cand in UI_CHROME_EXACT || cand.startsWith("search ")) continue
                val candTokens = cand.split(' ').filter { it.isNotEmpty() }
                val score = when {
                    cand == normQuery -> 150
                    cand.startsWith("$normQuery ") -> 130
                    queryTokens.size > 1 && candTokens.containsAll(queryTokens) -> 115
                    normQuery.length >= 3 && Regex("""\b${Regex.escape(normQuery)}\b""").containsMatchIn(cand) -> 100
                    cand.startsWith(normQuery) && normQuery.length >= 3 -> 90
                    else -> 0
                }
                if (score > rowScore) rowScore = score
            }
            if (rowScore == 0) continue

            val interactiveBoost = when {
                node.clickable -> 15
                node.parentClickable -> 10
                else -> 0
            }
            val total = rowScore + interactiveBoost
            if (total > bestScore) {
                bestScore = total
                bestNode = node
            }
        }
        return if (bestScore >= 90) bestNode else null
    }

    /**
     * Picks the first real, non-ad YouTube video result row from the visible accessibility tree.
     * Strictly skips Ads, Sponsored items, Filter chips, and Shorts shelves (unless [allowShorts]).
     */
    fun findFirstNonAdYouTubeResult(
        nodes: List<UiNodeSnapshot>,
        allowShorts: Boolean = false,
    ): UiNodeSnapshot? {
        val candidates = nodes.asSequence()
            .filter { node ->
                node.width >= 160 &&
                    node.height >= 36 &&
                    !node.editable &&
                    !node.className.contains("EditText", ignoreCase = true) &&
                    (node.clickable || node.parentClickable) &&
                    node.boundsTop >= 180
            }
            .sortedBy { it.boundsTop }
            .toList()

        for (node in candidates) {
            val normLabel = AccessibilityNodeMatcher.normalize(node.primaryLabel)
            if (normLabel.length < 4 || normLabel in UI_CHROME_EXACT) continue
            if (isAdOrSponsoredNode(node)) continue
            if (isFilterChipNode(node)) continue
            if (!allowShorts && isShortsShelfNode(node)) continue
            return node
        }
        return null
    }

    /**
     * Finds the first playable result or explicit "Play" action button in any app after search.
     * Strictly skips ads/sponsored items, filter chips, and Shorts shelves (unless [allowShorts]).
     */
    fun findFirstPlayableAppResult(
        nodes: List<UiNodeSnapshot>,
        query: String = "",
        allowShorts: Boolean = false,
    ): UiNodeSnapshot? {
        val interactive = nodes.asSequence()
            .filter { node ->
                node.width > 0 &&
                    node.height > 0 &&
                    !node.editable &&
                    !node.className.contains("EditText", ignoreCase = true) &&
                    (node.clickable || node.parentClickable)
            }
            .sortedBy { it.boundsTop }
            .toList()

        // 1. Prefer an explicit non-ad "Play" / "Watch" button on the results page
        for (node in interactive) {
            val norm = AccessibilityNodeMatcher.normalize(node.primaryLabel)
            if (norm in EXCLUDED_PLAY_BUTTON_LABELS) continue
            if (isAdOrSponsoredNode(node) || isFilterChipNode(node)) continue
            if (!allowShorts && isShortsShelfNode(node)) continue
            if (norm == "play" || norm == "watch" || norm == "watch now" || norm == "play now" || norm == "play video") {
                return node
            }
        }

        // 2. Otherwise pick the first non-ad content result card/row below the search bar
        val queryTokens = AccessibilityNodeMatcher.normalize(query)
            .split(' ')
            .filter { it.length >= 3 }
        val contentCandidates = interactive.filter { node ->
            val normLabel = AccessibilityNodeMatcher.normalize(node.primaryLabel)
            node.width >= 160 &&
                node.height >= 36 &&
                node.boundsTop >= 180 &&
                normLabel.length >= 4 &&
                normLabel !in UI_CHROME_EXACT &&
                !isAdOrSponsoredNode(node) &&
                !isFilterChipNode(node) &&
                (allowShorts || !isShortsShelfNode(node))
        }
        if (queryTokens.isNotEmpty()) {
            contentCandidates.firstOrNull { node ->
                val norm = AccessibilityNodeMatcher.normalize(node.primaryLabel)
                queryTokens.any { token -> norm.contains(token) }
            }?.let { return it }
        }
        return contentCandidates.firstOrNull()
    }

    /**
     * Finds a visible "Skip" / "Skip Ad" button for live playback voice control.
     */
    fun findSkipAdNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lowerText = node.text.lowercase(Locale.US).trim()
            val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            lowerText.contains("skip ad") ||
                lowerDesc.contains("skip ad") ||
                lowerText == "skip" ||
                lowerDesc == "skip" ||
                lowerId.contains("skip_ad")
        }
    }

    /**
     * Finds a visible fullscreen toggle button for live playback voice control.
     */
    fun findFullscreenNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lowerText = node.text.lowercase(Locale.US).trim()
            val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            lowerText.contains("fullscreen") ||
                lowerText.contains("full screen") ||
                lowerDesc.contains("fullscreen") ||
                lowerDesc.contains("full screen") ||
                lowerId.contains("fullscreen")
        }
    }
}
