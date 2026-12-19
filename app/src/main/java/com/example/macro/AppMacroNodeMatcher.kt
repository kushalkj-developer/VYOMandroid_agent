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
    )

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
     * Picks the first non-ad YouTube video result row from the visible accessibility tree.
     */
    fun findFirstNonAdYouTubeResult(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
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
            val rawLabel = node.primaryLabel
            val normLabel = AccessibilityNodeMatcher.normalize(rawLabel)
            if (normLabel.length < 4 || normLabel in UI_CHROME_EXACT) continue

            val lowerCombined = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            val isAd = AD_KEYWORDS.any { lowerCombined.contains(it) } ||
                lowerCombined.startsWith("ad ") ||
                lowerCombined.startsWith("ad·") ||
                lowerCombined.contains(" ad ·") ||
                node.viewIdResourceName.lowercase(Locale.US).contains("ad_badge")
            if (isAd) continue

            return node
        }
        return null
    }
}
