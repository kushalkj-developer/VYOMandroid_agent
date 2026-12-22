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
     * Finds a visible "Skip" / "Skip Ad" / "Skip Ads" button (or `skip_ad_button` view ID)
     * for live playback voice control & Auto-Skip YouTube Ads watcher.
     */
    fun findSkipAdNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        val matches = nodes.filter { node ->
            if (node.width <= 0 || node.height <= 0) return@filter false
            if (!(node.clickable || node.parentClickable)) return@filter false
            val lowerText = node.text.lowercase(Locale.US).trim()
            val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            lowerId.contains("skip_ad_button") ||
                lowerId.contains("skip_ad") ||
                lowerText == "skip" ||
                lowerText == "skip ad" ||
                lowerText == "skip ads" ||
                lowerText.startsWith("skip ad") ||
                lowerDesc == "skip" ||
                lowerDesc == "skip ad" ||
                lowerDesc == "skip ads" ||
                lowerDesc.contains("skip ad")
        }
        return matches.maxByOrNull { node ->
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            val lowerText = node.text.lowercase(Locale.US).trim()
            val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
            var score = if (node.clickable) 20 else 10
            if (lowerId.contains("skip_ad_button")) score += 50
            else if (lowerId.contains("skip_ad")) score += 35
            if (lowerText == "skip ad" || lowerText == "skip ads" || lowerDesc == "skip ad" || lowerDesc == "skip ads") score += 40
            else if (lowerText == "skip" || lowerDesc == "skip") score += 25
            score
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

    fun findExitFullscreenNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lower = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            lower.contains("exit fullscreen") ||
                lower.contains("exit full screen") ||
                lower.contains("leave fullscreen") ||
                lower.contains("collapse") ||
                lower.contains("fullscreen_button")
        } ?: findFullscreenNode(nodes)
    }

    fun findLikeVideoNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lowerText = node.text.lowercase(Locale.US).trim()
            val lowerDesc = node.contentDescription.lowercase(Locale.US).trim()
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            if (lowerText.contains("dislike") || lowerDesc.contains("dislike") || lowerId.contains("dislike")) {
                return@firstOrNull false
            }
            lowerId.contains("like_button") ||
                lowerDesc.startsWith("like this video") ||
                lowerDesc == "like" ||
                lowerText == "like" ||
                lowerDesc.contains("like video")
        }
    }

    fun findCaptionsNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lower = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            lower.contains("caption") ||
                lower.contains("subtitle") ||
                lower.contains("player_overflow_caption") ||
                lower.contains("cc_button") ||
                node.text.trim().equals("CC", ignoreCase = true)
        }
    }

    fun findCommentsNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lower = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            lower.contains("comment_button") ||
                lower.contains("comments") ||
                lower == "comment" ||
                node.text.trim().equals("Comments", ignoreCase = true) ||
                node.contentDescription.trim().lowercase(Locale.US).startsWith("view ") && lower.contains("comment")
        }
    }

    fun findNextVideoNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lower = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            lower.contains("next video") || lower.contains("player_control_next") || lower.contains("skip_next")
        }
    }

    fun findPreviousVideoNode(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val lower = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            lower.contains("previous video") || lower.contains("player_control_previous") || lower.contains("skip_previous")
        }
    }

    fun isYouTubeShortsVisible(nodes: List<UiNodeSnapshot>): Boolean {
        return nodes.any { node ->
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            val lowerDesc = node.contentDescription.lowercase(Locale.US)
            lowerId.contains("reel_player") ||
                lowerId.contains("shorts_player") ||
                lowerDesc.contains("remix this short") ||
                lowerDesc.contains("subscribe to") && lowerId.contains("reel")
        }
    }

    // -------------------------------------------------------------------------
    // Cross-App AI Prompt Bridge Matchers (Gemini, ChatGPT, Perplexity)
    // -------------------------------------------------------------------------

    private val AI_PROMPT_HINTS = listOf(
        "ask gemini",
        "message",
        "ask anything",
        "ask follow-up",
        "ask a follow",
        "enter a prompt",
        "type a prompt",
        "type a message",
        "prompt",
        "ask",
    )

    private val AI_SEND_LABELS = setOf(
        "send",
        "send message",
        "send prompt",
        "submit",
        "submit prompt",
        "ask",
        "ask gemini",
        "ask perplexity",
        "send to gemini",
    )

    private val AI_STOP_KEYWORDS = listOf(
        "stop generating",
        "stop response",
        "stop responding",
        "cancel response",
        "stop answer",
    )

    private val AI_COPY_EXACT = setOf(
        "copy",
        "copy response",
        "copy text",
        "copy answer",
        "copy message",
    )

    private val AI_CHROME_NOISE = setOf(
        "send",
        "submit",
        "ask",
        "copy",
        "copy response",
        "copy text",
        "share",
        "like",
        "dislike",
        "good response",
        "bad response",
        "regenerate",
        "retry",
        "stop",
        "stop generating",
        "read aloud",
        "listen",
        "voice",
        "microphone",
        "mic",
        "attach",
        "add",
        "new chat",
        "menu",
        "settings",
        "more",
        "more options",
        "back",
        "navigate up",
        "gemini",
        "chatgpt",
        "perplexity",
        "sources",
        "pro",
        "flash",
        "thinking",
        "search",
        "camera",
        "gallery",
        "upload",
        "model",
        "ask anything",
        "ask gemini",
        "enter a prompt",
        "message chatgpt",
        "type a message",
        "ask follow-up",
        "gemini can make mistakes",
        "chatgpt can make mistakes",
    )

    fun findAiPromptInput(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        val candidates = nodes.filter { node ->
            !node.isPassword &&
                node.width >= 40 &&
                node.height >= 24 &&
                (node.editable || node.className.contains("EditText", ignoreCase = true))
        }
        if (candidates.isEmpty()) {
            return nodes.filter { node ->
                if (node.isPassword || node.width < 120 || node.height < 36) return@filter false
                val hintLower = "${node.hintText} ${node.contentDescription} ${node.text}".lowercase(Locale.US)
                AI_PROMPT_HINTS.any { hintLower.contains(it) } && (node.clickable || node.parentClickable || node.focused)
            }.maxByOrNull { it.boundsBottom }
        }
        return candidates.maxByOrNull { node ->
            var score = 0
            if (node.focused) score += 25
            val combined = "${node.hintText} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            if (AI_PROMPT_HINTS.any { combined.contains(it) }) score += 40
            // External AI prompt boxes sit toward the bottom of the screen.
            score += (node.centerY / 40).coerceIn(0, 60)
            score
        }
    }

    fun findAiSendButton(
        nodes: List<UiNodeSnapshot>,
        inputNode: UiNodeSnapshot? = null,
    ): UiNodeSnapshot? {
        val interactive = nodes.filter { node ->
            node.width > 0 &&
                node.height > 0 &&
                !node.editable &&
                !node.className.contains("EditText", ignoreCase = true) &&
                (node.clickable || node.parentClickable)
        }
        // 1. Explicit Send/Submit/Ask label match (preferring lower/rightmost button when duplicated)
        val labeled = interactive.filter { node ->
            val desc = AccessibilityNodeMatcher.normalize(node.contentDescription)
            val txt = AccessibilityNodeMatcher.normalize(node.text)
            val id = node.viewIdResourceName.lowercase(Locale.US)
            if (desc in AI_SEND_LABELS || txt in AI_SEND_LABELS) return@filter true
            if (desc.startsWith("send ") || txt.startsWith("send ")) return@filter true
            if (id.contains("send_button") || id.contains("submit_button") || id.endsWith("/send") || id.endsWith("_send")) {
                return@filter true
            }
            false
        }
        if (labeled.isNotEmpty()) {
            return labeled.maxByOrNull { node ->
                var score = 0
                if (inputNode != null) {
                    val yDiff = kotlin.math.abs(node.centerY - inputNode.centerY)
                    if (yDiff <= 180) score += 50
                    if (node.centerX >= inputNode.boundsRight - 60) score += 30
                }
                score += (node.centerY / 50).coerceIn(0, 40)
                score += (node.centerX / 100).coerceIn(0, 20)
                score
            }
        }
        // 2. Fallback: rightmost compact clickable icon aligned vertically with the input box
        if (inputNode != null) {
            return interactive
                .filter { node ->
                    val desc = AccessibilityNodeMatcher.normalize(node.primaryLabel)
                    val isMicOrAttach = desc.contains("mic") ||
                        desc.contains("voice") ||
                        desc.contains("attach") ||
                        desc.contains("camera") ||
                        desc.contains("gallery") ||
                        desc.contains("plus") ||
                        desc.contains("add") ||
                        desc.contains("stop")
                    val yDiff = kotlin.math.abs(node.centerY - inputNode.centerY)
                    !isMicOrAttach &&
                        node.centerX > inputNode.centerX &&
                        node.boundsLeft >= inputNode.boundsRight - 140 &&
                        yDiff <= 160 &&
                        node.width <= 220 &&
                        node.height <= 220
                }
                .maxByOrNull { it.centerX }
        }
        return null
    }

    fun findStopGeneratingButton(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        return nodes.firstOrNull { node ->
            if (node.width <= 0 || node.height <= 0) return@firstOrNull false
            if (!(node.clickable || node.parentClickable)) return@firstOrNull false
            val combined = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
            val normDesc = AccessibilityNodeMatcher.normalize(node.contentDescription)
            val normText = AccessibilityNodeMatcher.normalize(node.text)
            AI_STOP_KEYWORDS.any { combined.contains(it) } ||
                normDesc == "stop" ||
                normText == "stop" ||
                combined.contains("stop_button") ||
                combined.contains("stop_generating")
        }
    }

    fun findCopyResponseButton(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        val matches = nodes.filter { node ->
            if (node.width <= 0 || node.height <= 0) return@filter false
            if (!(node.clickable || node.parentClickable)) return@filter false
            val normText = AccessibilityNodeMatcher.normalize(node.text)
            val normDesc = AccessibilityNodeMatcher.normalize(node.contentDescription)
            val lowerId = node.viewIdResourceName.lowercase(Locale.US)
            normText in AI_COPY_EXACT ||
                normDesc in AI_COPY_EXACT ||
                normDesc.startsWith("copy response") ||
                normDesc.startsWith("copy message") ||
                lowerId.contains("copy_button") ||
                lowerId.endsWith("/copy") ||
                lowerId.endsWith("_copy")
        }
        // Pick the bottom-most copy button (corresponding to the newest AI response)
        return matches.maxByOrNull { it.boundsTop }
    }

    private fun collectCandidateResponseBlocks(
        nodes: List<UiNodeSnapshot>,
        promptText: String,
    ): List<UiNodeSnapshot> {
        val normPrompt = AccessibilityNodeMatcher.normalize(promptText)
        val promptNodeBottom = nodes.firstOrNull { n ->
            !n.editable &&
                normPrompt.length >= 6 &&
                AccessibilityNodeMatcher.normalize(n.text).contains(normPrompt.take(36))
        }?.boundsBottom

        return nodes.filter { node ->
            if (node.editable || node.className.contains("EditText", ignoreCase = true)) return@filter false
            val raw = node.text.trim()
            if (raw.length < 18) return@filter false
            if (promptNodeBottom != null && node.boundsTop < promptNodeBottom - 8) return@filter false
            val norm = AccessibilityNodeMatcher.normalize(raw)
            if (norm.isEmpty() || norm in AI_CHROME_NOISE) return@filter false
            if (norm == normPrompt) return@filter false
            if (norm.startsWith("gemini can make mistakes") ||
                norm.startsWith("chatgpt can make mistakes") ||
                norm.startsWith("ai-generated")
            ) {
                return@filter false
            }
            true
        }.sortedBy { it.boundsTop }
    }

    fun largestAiResponseBlock(
        nodes: List<UiNodeSnapshot>,
        promptText: String,
    ): String {
        val blocks = collectCandidateResponseBlocks(nodes, promptText)
        return blocks.maxByOrNull { it.text.trim().length }?.text?.trim().orEmpty()
    }

    fun extractAiResponseText(
        nodes: List<UiNodeSnapshot>,
        promptText: String,
    ): String {
        val blocks = collectCandidateResponseBlocks(nodes, promptText)
        if (blocks.isEmpty()) return ""
        val seen = LinkedHashSet<String>()
        for (block in blocks) {
            val cleaned = block.text.trim()
            if (cleaned.isNotEmpty()) {
                seen.add(cleaned)
            }
        }
        return seen.joinToString("\n\n")
    }
}
