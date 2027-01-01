package com.example.hub

import org.json.JSONObject
import java.util.Locale

enum class VyomCommandTarget {
    MOBILE,
    PC,
    BOTH,
}

data class PendingPcConfirmation(
    val action: String,
    val params: JSONObject,
    val title: String,
    val message: String,
    val confirmLabel: String = "Confirm",
    val isDestructive: Boolean = false,
)

/**
 * Shared command registry for Mobile VYOM <-> PC VYOM routing, supported actions,
 * and safety confirmation metadata.
 */
object VyomCommandRegistry {

    private val BOTH_TARGET_REGEX = Regex(
        "\\b(?:on\\s+both|both\\s+devices|both\\s+pc\\s+and\\s+(?:phone|mobile)|both\\s+(?:phone|mobile)\\s+and\\s+pc|" +
            "(?:phone|mobile)\\s+and\\s+(?:my\\s+|the\\s+)?(?:pc|p\\.c\\.|computer|laptop|desktop)|" +
            "(?:pc|p\\.c\\.|computer|laptop|desktop)\\s+and\\s+(?:my\\s+|the\\s+)?(?:phone|mobile)|everywhere)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val PC_TARGET_REGEX = Regex(
        "\\b(pc|p\\.c\\.|computer|laptop|desktop|windows|trinetra|vyom\\s*hub)(?!\\w)",
        RegexOption.IGNORE_CASE,
    )

    private const val EN_MOBILE_DEVICE_PATTERN =
        "(?:mobile(?:\\s+(?:phone|device|app|screen))?|phone(?:\\s+(?:device|app|screen))?|smartphone(?:\\s+(?:device|app|screen))?|handset|cell(?:\\s*phone)?|android(?:\\s+(?:phone|device|mobile|app|screen))?|tablet(?:\\s+(?:device|app|screen))?)"

    private const val EN_PC_DEVICE_PATTERN =
        "(?:pc|p\\.c\\.|computer|laptop|desktop|windows(?:\\s+(?:pc|laptop|desktop|computer))?)"

    private const val EN_ANY_DEVICE_PATTERN =
        "(?:$EN_MOBILE_DEVICE_PATTERN|device|$EN_PC_DEVICE_PATTERN)"

    private const val EN_PREP_PATTERN =
        "(?:in|on|to|for|via|from|inside|using|at)"

    private const val EN_DET_PATTERN =
        "(?:the|my|this|that|our)"

    private const val HI_DET_PATTERN =
        "(?:mere|mera|meri|apne|apna|is|iss|us)"

    private const val HI_MOBILE_DEVICE_PATTERN =
        "(?:mobile|mob|phone|android|smartphone|tablet)"

    private const val HI_ANY_DEVICE_PATTERN =
        "(?:$HI_MOBILE_DEVICE_PATTERN|device|pc|p\\.c\\.|laptop|desktop|computer|windows)"

    private const val HI_POSTPOS_PATTERN =
        "(?:me|mein|pe|par|per|pr)"

    private const val HI_LAUNCH_VERB_SUFFIX_PATTERN =
        "(?:khol\\s+dena|khol\\s+do|khol\\s+de|kholo|open\\s+kar\\s+do|open\\s+kar\\s+de|open\\s+karo|launch\\s+karo|chalu\\s+karo|start\\s+karo|chalao)"

    private const val FILLER_SUFFIX_PATTERN =
        "(?:right\\s+now|for\\s+me|please|pls|plz|kindly|now|fast|quickly|asap|immediately|yaar|bhai|bro|sir)"

    private val MOBILE_OVERRIDE_REGEX = Regex(
        "(?i)(?:^|[\\s,.;:!?\"'])(?:" +
            "$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_MOBILE_DEVICE_PATTERN|" +
            "(?:$HI_DET_PATTERN\\s+)?$HI_MOBILE_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN|" +
            "locally|here" +
            ")(?:[\\s,.;:!?\"']|$)",
    )

    private val MOBILE_OVERRIDE_STRIP_REGEX = Regex(
        "(?i)\\s*(?:,\\s*)?(?:" +
            "$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_MOBILE_DEVICE_PATTERN|" +
            "(?:$HI_DET_PATTERN\\s+)?$HI_MOBILE_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN|" +
            "locally|here" +
            ")\\s*[.!?\"']*\\s*$",
    )

    private val MOBILE_OVERRIDE_INLINE_STRIP_REGEX = Regex(
        "(?i)(?:^|(?<=[\\s,;:]))(?:" +
            "$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_MOBILE_DEVICE_PATTERN|" +
            "(?:$HI_DET_PATTERN\\s+)?$HI_MOBILE_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN|" +
            "locally" +
            ")(?:(?=[\\s,.;:!?\"'])|$)",
    )

    private val PC_CONTROL_ON_REGEX = Regex(
        "(?i)^(?:please\\s+)?(?:turn\\s+on\\s+pc\\s+control(?:\\s+mode)?|enable\\s+pc\\s+control(?:\\s+mode)?|pc\\s+control(?:\\s+mode)?\\s+on|switch\\s+(?:on\\s+pc\\s+control|to\\s+pc\\s+control(?:\\s+mode)?)|activate\\s+pc\\s+control(?:\\s+mode)?)$",
    )

    private val PC_CONTROL_OFF_REGEX = Regex(
        "(?i)^(?:please\\s+)?(?:turn\\s+off\\s+pc\\s+control(?:\\s+mode)?|disable\\s+pc\\s+control(?:\\s+mode)?|pc\\s+control(?:\\s+mode)?\\s+off|switch\\s+off\\s+pc\\s+control|deactivate\\s+pc\\s+control(?:\\s+mode)?|exit\\s+pc\\s+control(?:\\s+mode)?)$",
    )

    private val MEMORY_OR_IMPORTANT_SYNC_REGEX = Regex(
        "\\b(?:" +
            "remember(?:ing)?|" +
            "y+a+d\\s*r(?:a|e)?kh(?:na|o)?|" +
            "(?:it'?s|this\\s+is|very|super|really|quite)\\s+important|" +
            "important\\s+(?:note|info|information|hai|baat|task|thing|reminder)|" +
            "mark\\s+(?:this\\s+|it\\s+)?(?:as\\s+)?important|" +
            "(?:don'?t|never)\\s+forget|" +
            "bh+o+lna\\s+mat|" +
            "keep\\s+(?:this\\s+|that\\s+|it\\s+)?in\\s+mind|" +
            "note\\s+(?:this|that|it|down|kar\\s*lo)|" +
            "(?:take|make)\\s+a\\s+note|" +
            "(?:save|store)\\s+(?:this|that|it)(?:\\s+(?:to|in)\\s+memory)?|" +
            "(?:save|store)\\s+(?:to|in)\\s+memory|" +
            "(?:save|delete|remove|forget)\\s+(?:that\\s+|this\\s+)?memor(?:y|ies)|" +
            "(?:save|likh|rakh)\\s+kar\\s*lo|" +
            "memorize\\s+(?:this|that|it)|" +
            "recall(?:\\s+(?:memory|memories|what))?" +
            ")(?!\\w)",
        RegexOption.IGNORE_CASE,
    )

    val PC_ACTIONS: List<String> = listOf(
        "open_app",
        "open_url",
        "close_app",
        "media_control",
        "system_status",
        "show_notification",
        "speak",
        "copy_clipboard",
        "type_text",
        "hotkey",
        "screenshot",
        "list_running_apps",
        "open_folder",
        "search_files",
        "search_web",
        "lock_pc",
        "sleep",
        "shutdown",
        "ask_vyom",
        "agent_task",
        "agent_status",
        "cancel_agent_task",
        "scroll_mouse",
        "click_mouse",
        "move_mouse",
        "press_hotkey",
    )

    val MOBILE_ACTIONS: List<String> = listOf(
        "open_url",
        "open_app",
        "media_control",
        "set_timer",
        "set_alarm",
        "toggle_flashlight",
        "ring_phone",
        "take_note",
        "notify",
        "speak",
        "vibrate",
        "copy_clipboard",
        "open_intent",
        "device_status",
        "ask_vyom",
        "run_agent_goal",
        "agent_mission_status",
        "cancel_agent_goal",
    )

    val SENSITIVE_PC_ACTIONS: Set<String> = setOf(
        "lock_pc",
        "sleep",
        "shutdown",
        "restart",
        "close_app",
    )

    private val LEADING_WAKE_OR_POLITE_REGEX = Regex(
        "(?i)^(?:(?:hey|hi|ok|okay)\\s+vyom[,:\\s]+|vyom[,:\\s]+|(?:can|could|would)\\s+you\\s+(?:please\\s+)?|please\\s+|kindly\\s+|pls\\s+|plz\\s+)",
    )

    private val TARGET_DEVICE_SUFFIX_REGEX = Regex(
        "(?i)\\s+(?:" +
            "$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_ANY_DEVICE_PATTERN|" +
            "(?:$HI_DET_PATTERN\\s+)?$HI_ANY_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN|" +
            "locally|here" +
            ")$",
    )

    private val LEADING_DEVICE_PREFIX_REGEX = Regex(
        "(?i)^(?:" +
            "$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_ANY_DEVICE_PATTERN|" +
            "(?:$HI_DET_PATTERN\\s+)?$HI_ANY_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN" +
            ")[,:\\s]+",
    )

    private val LEADING_ACTION_VERB_REGEX = Regex(
        "(?i)^(?:open|launch|start|run|switch\\s+to|go\\s+to|kholo|khol\\s+do)\\s+(?:(?:the\\s+)?(?:app|application)\\s+|the\\s+)?",
    )

    private val TRAILING_HI_VERB_REGEX = Regex(
        "(?i)\\s+$HI_LAUNCH_VERB_SUFFIX_PATTERN$",
    )

    private val TRAILING_FILLER_REGEX = Regex(
        "(?i)\\s+$FILLER_SUFFIX_PATTERN$",
    )

    private val TRAILING_APP_WORD_REGEX = Regex(
        "(?i)\\s+(?:application|app)$",
    )

    private val OUTER_PUNCT_AND_QUOTES_CHARS = charArrayOf(
        ' ', '\t', '\n', '\r', '.', '!', '?', ',', ';', ':',
        '"', '\'', '\u201C', '\u201D', '\u2018', '\u2019', '`',
    )

    private fun trimOuterNoise(text: String): String {
        return text.trim(*OUTER_PUNCT_AND_QUOTES_CHARS)
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    /**
     * Extracts a clean app name from raw voice, text, PC command, or agent inputs.
     * Iteratively strips outer quotes/punctuation, politeness/wake words, action verbs,
     * English mobile/phone/Android/PC/device phrases, Hinglish phrases/verbs, and
     * trailing filler words while preserving legitimate app names like "T-Mobile",
     * "Mobile Legends", "PhonePe", and "Google Phone".
     */
    fun cleanAppQuery(raw: String, stripTrailingAppWord: Boolean = true): String {
        var clean = trimOuterNoise(raw)
        if (clean.isEmpty()) return ""

        repeat(6) {
            val prev = clean
            clean = trimOuterNoise(clean)
            clean = LEADING_WAKE_OR_POLITE_REGEX.replace(clean, "")
            clean = trimOuterNoise(clean)
            clean = LEADING_DEVICE_PREFIX_REGEX.replace(clean, "")
            clean = trimOuterNoise(clean)
            clean = LEADING_ACTION_VERB_REGEX.replace(clean, "")
            clean = trimOuterNoise(clean)
            clean = TRAILING_FILLER_REGEX.replace(clean, "")
            clean = trimOuterNoise(clean)
            clean = TRAILING_HI_VERB_REGEX.replace(clean, "")
            clean = trimOuterNoise(clean)
            clean = TARGET_DEVICE_SUFFIX_REGEX.replace(clean, "")
            clean = trimOuterNoise(clean)
            if (stripTrailingAppWord) {
                clean = TRAILING_APP_WORD_REGEX.replace(clean, "")
                clean = trimOuterNoise(clean)
            }
            if (clean == prev) return@repeat
        }

        return clean.trim(*OUTER_PUNCT_AND_QUOTES_CHARS)
    }

    /**
     * Returns deduplicated sanitized candidates for installed-app lookup so names like
     * "Cash App" match intact while "settings app on my phone" still resolves to "settings".
     */
    fun cleanAppQueryCandidates(raw: String): List<String> {
        val preserveAppWord = cleanAppQuery(raw, stripTrailingAppWord = false)
        val stripped = cleanAppQuery(raw, stripTrailingAppWord = true)
        return buildList {
            if (preserveAppWord.isNotBlank()) add(preserveAppWord)
            if (stripped.isNotBlank() && none { it.equals(stripped, ignoreCase = true) }) {
                add(stripped)
            }
        }
    }

    private val PC_SUFFIX_REGEX = Regex(
        "(?i)\\s+(?:$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_PC_DEVICE_PATTERN|(?:$HI_DET_PATTERN\\s+)?$EN_PC_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN)\\s*[.!?\"']*\\s*$",
    )

    private val PC_PREFIX_REGEX = Regex(
        "(?i)^(?:$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_PC_DEVICE_PATTERN|(?:$HI_DET_PATTERN\\s+)?$EN_PC_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN)[,:\\s]+",
    )

    private val MOBILE_LEADING_PREFIX_REGEX = Regex(
        "(?i)^(?:$EN_PREP_PATTERN\\s+(?:$EN_DET_PATTERN\\s+)?$EN_MOBILE_DEVICE_PATTERN|(?:$HI_DET_PATTERN\\s+)?$HI_MOBILE_DEVICE_PATTERN\\s+$HI_POSTPOS_PATTERN)[,:\\s]+",
    )

    fun stripPcTargetAffixes(query: String): String {
        var clean = query.trim()
        repeat(3) {
            val prev = clean
            clean = PC_SUFFIX_REGEX.replace(clean, "").trim()
            clean = PC_PREFIX_REGEX.replace(clean, "").trim()
            if (clean == prev) return@repeat
        }
        return clean
    }

    /**
     * Strips English and Hinglish mobile-target phrases (e.g. "in mobile", "on my phone",
     * "in mobile app", "mobile me", "phone par", "locally") from full sentences, goals,
     * and compound commands without altering bare words inside real app names or "here"
     * inside conversational sentences.
     */
    fun stripMobileTargetPhrasesFromSentence(query: String): String {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return ""
        var clean = MOBILE_LEADING_PREFIX_REGEX.replace(trimmed, "")
        clean = MOBILE_OVERRIDE_INLINE_STRIP_REGEX.replace(clean, " ")
            .replace(Regex("\\s{2,}"), " ")
            .replace(Regex("\\s+([,.!?;:])"), "$1")
            .trim()
            .trimEnd(',', ';')
            .trim()
        return clean.ifBlank { trimmed }
    }

    private val KNOWN_WEB_URLS = mapOf(
        "youtube" to "https://www.youtube.com",
        "google" to "https://www.google.com",
        "github" to "https://github.com",
        "reddit" to "https://www.reddit.com",
        "twitter" to "https://x.com",
        "x" to "https://x.com",
        "netflix" to "https://www.netflix.com",
        "gmail" to "https://mail.google.com",
        "chatgpt" to "https://chatgpt.com",
        "gemini" to "https://gemini.google.com",
        "wikipedia" to "https://www.wikipedia.org",
        "amazon" to "https://www.amazon.com",
        "linkedin" to "https://www.linkedin.com",
        "instagram" to "https://www.instagram.com",
        "facebook" to "https://www.facebook.com",
        "spotify web" to "https://open.spotify.com",
    )

    fun resolveWebUrl(target: String): String? {
        val lower = target.lowercase(Locale.US).trim()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return lower
        if (lower.startsWith("www.")) return "https://$lower"
        KNOWN_WEB_URLS[lower]?.let { return it }
        val domainCandidate = lower.removePrefix("www.").substringBefore("/")
        if (domainCandidate.endsWith(".com") || domainCandidate.endsWith(".org") ||
            domainCandidate.endsWith(".net") || domainCandidate.endsWith(".io") ||
            domainCandidate.endsWith(".in") || domainCandidate.endsWith(".dev") ||
            domainCandidate.endsWith(".app") || domainCandidate.endsWith(".ai")
        ) {
            return "https://$lower"
        }
        return null
    }

    private fun formatNameForDisplay(name: String): String {
        return when (name.lowercase(Locale.US)) {
            "youtube" -> "YouTube"
            "google" -> "Google"
            "github" -> "GitHub"
            "reddit" -> "Reddit"
            "gmail" -> "Gmail"
            "chatgpt" -> "ChatGPT"
            "gemini" -> "Gemini"
            "vs code", "vscode" -> "VS Code"
            "chrome" -> "Chrome"
            "spotify" -> "Spotify"
            else -> name.split(" ").joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            }
        }
    }

    data class DirectPcAction(
        val action: String,
        val params: JSONObject,
        val summary: String,
        val badge: String,
    )

    /**
     * Parses direct, low-latency PC commands like:
     * - "scroll up on pc", "scroll down in pc", "scroll 5 down on pc"
     * - "click on pc", "left click on pc", "right click on pc", "double click on pc"
     * - "move mouse up on pc", "move cursor down on pc"
     * - "press enter on pc", "press alt tab on pc"
     * - "open chrome on pc", "open youtube on my pc", "close chrome on pc"
     * - "play on pc", "pause on pc", "mute on pc", "volume up on pc"
     * - "pc status", "lock pc", "screenshot on pc"
     */
    fun parseDirectPcAction(
        rawQuery: String,
        assumePcTarget: Boolean = false,
    ): DirectPcAction? {
        val trimmed = rawQuery.trim()
        if (!assumePcTarget) {
            val target = parseCommandTarget(trimmed)
            if (target != VyomCommandTarget.PC && target != VyomCommandTarget.BOTH) {
                return null
            }
        }
        val command = stripPcTargetAffixes(trimmed).lowercase(Locale.US).trim()
        if (command.isEmpty()) return null

        // 1. Scroll commands
        val scrollMatch = Regex("""^(?:mouse\s+)?scroll(?:\s+page)?\s+(up|down|left|right)(?:\s+(\d+))?""").find(command)
            ?: Regex("""^scroll(?:\s+the\s+screen)?\s+(up|down|left|right)(?:\s+(\d+))?""").find(command)
        if (scrollMatch != null) {
            val dir = scrollMatch.groupValues[1]
            val count = scrollMatch.groupValues.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 20) ?: 5
            val params = JSONObject().apply {
                put("direction", dir)
                put("amount", count)
            }
            return DirectPcAction(
                action = "scroll_mouse",
                params = params,
                summary = "Scrolled PC $dir.",
                badge = "PC · SCROLL ${dir.uppercase(Locale.US)}",
            )
        }

        // 2. Mouse Click commands
        if (command in setOf("click", "left click", "tap", "click mouse", "mouse click", "tap mouse")) {
            return DirectPcAction(
                action = "click_mouse",
                params = JSONObject().put("button", "left"),
                summary = "Clicked on PC.",
                badge = "PC · CLICK",
            )
        }
        if (command in setOf("right click", "right click mouse", "mouse right click")) {
            return DirectPcAction(
                action = "click_mouse",
                params = JSONObject().put("button", "right"),
                summary = "Right clicked on PC.",
                badge = "PC · RIGHT CLICK",
            )
        }
        if (command in setOf("double click", "double click mouse", "double tap")) {
            return DirectPcAction(
                action = "click_mouse",
                params = JSONObject().put("button", "double"),
                summary = "Double clicked on PC.",
                badge = "PC · DOUBLE CLICK",
            )
        }

        // 3. Mouse Movement commands
        val moveMatch = Regex("""^(?:move\s+(?:the\s+)?(?:mouse|cursor)\s+)(up|down|left|right)(?:\s+(\d+))?""").find(command)
        if (moveMatch != null) {
            val dir = moveMatch.groupValues[1]
            val distance = moveMatch.groupValues.getOrNull(2)?.toIntOrNull()?.coerceIn(10, 1000) ?: 100
            val (dx, dy) = when (dir) {
                "up" -> 0 to -distance
                "down" -> 0 to distance
                "left" -> -distance to 0
                "right" -> distance to 0
                else -> 0 to 0
            }
            val params = JSONObject().apply {
                put("dx", dx)
                put("dy", dy)
            }
            return DirectPcAction(
                action = "move_mouse",
                params = params,
                summary = "Moved mouse $dir on PC.",
                badge = "PC · MOVE ${dir.uppercase(Locale.US)}",
            )
        }

        // 4. Hotkeys
        val hotkeyMatch = Regex("""^(?:press|hit|type\s+hotkey)\s+(.+)""").find(command)
        if (hotkeyMatch != null) {
            val combo = hotkeyMatch.groupValues[1].trim().replace(" ", "+")
            return DirectPcAction(
                action = "hotkey",
                params = JSONObject().put("keys", combo),
                summary = "Pressed $combo on PC.",
                badge = "PC · $combo",
            )
        }

        // 4b. Running Apps List (must precede generic open_app so "open apps" isn't treated as an app name)
        if (command in setOf("list running apps", "running apps", "open apps", "active windows", "list apps")) {
            return DirectPcAction(
                action = "list_running_apps",
                params = JSONObject(),
                summary = "Listed running apps on PC.",
                badge = "PC · RUNNING APPS",
            )
        }

        // 4c. Open Folder / Search Files / Search Web (must precede generic open_app)
        val folderMatch = Regex("""^(?:open\s+folder|show\s+folder)\s+(.+)""").find(command)
        if (folderMatch != null) {
            val path = folderMatch.groupValues[1].trim()
            return DirectPcAction(
                action = "open_folder",
                params = JSONObject().put("path", path),
                summary = "Opened folder $path on PC.",
                badge = "PC · FOLDER",
            )
        }

        val searchFilesMatch = Regex("""^(?:search\s+files?|find\s+files?)\s+(?:for\s+)?(.+)""").find(command)
        if (searchFilesMatch != null) {
            val q = searchFilesMatch.groupValues[1].trim()
            return DirectPcAction(
                action = "search_files",
                params = JSONObject().put("query", q),
                summary = "Searching PC files for \"$q\".",
                badge = "PC · FIND FILES",
            )
        }

        val searchWebMatch = Regex("""^(?:search\s+(?:the\s+)?web|google|web\s+search)\s+(?:for\s+)?(.+)""").find(command)
        if (searchWebMatch != null) {
            val q = searchWebMatch.groupValues[1].trim()
            return DirectPcAction(
                action = "search_web",
                params = JSONObject().put("query", q),
                summary = "Searching web on PC for \"$q\".",
                badge = "PC · WEB SEARCH",
            )
        }

        // 5. Open App or Web URL
        val openMatch = Regex("""^(?:open|launch|start|visit|browse|go\s+to)\s+(.+)""").find(command)
        if (openMatch != null) {
            val rawTarget = openMatch.groupValues[1].trim()
            val cleanTarget = cleanAppQuery(rawTarget).ifBlank { rawTarget }
            val url = resolveWebUrl(cleanTarget)
            return if (url != null) {
                DirectPcAction(
                    action = "open_url",
                    params = JSONObject().put("url", url),
                    summary = "Opened ${formatNameForDisplay(cleanTarget)} on PC.",
                    badge = "PC · OPEN URL",
                )
            } else {
                DirectPcAction(
                    action = "open_app",
                    params = JSONObject().put("name", cleanTarget),
                    summary = "Opened ${formatNameForDisplay(cleanTarget)} on PC.",
                    badge = "PC · OPEN APP",
                )
            }
        }

        // 6. Close App
        val closeMatch = Regex("""^(?:close|quit|exit|kill|terminate)\s+(.+)""").find(command)
        if (closeMatch != null) {
            val rawTarget = closeMatch.groupValues[1].trim()
            val cleanTarget = cleanAppQuery(rawTarget).ifBlank { rawTarget }
            return DirectPcAction(
                action = "close_app",
                params = JSONObject().put("name", cleanTarget).put("confirmed", true),
                summary = "Closed ${formatNameForDisplay(cleanTarget)} on PC.",
                badge = "PC · CLOSE APP",
            )
        }

        // 7. Media Controls
        if (command in setOf("play", "resume", "play music", "start music", "play media", "unpause")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "play"),
                summary = "Resumed media playback on PC.",
                badge = "PC · PLAY",
            )
        }
        if (command in setOf("pause", "pause music", "stop music", "pause media", "stop playback")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "pause"),
                summary = "Paused media playback on PC.",
                badge = "PC · PAUSE",
            )
        }
        if (command in setOf("play pause", "play/pause", "toggle playback", "toggle music", "toggle media")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "play_pause"),
                summary = "Toggled media playback on PC.",
                badge = "PC · PLAY/PAUSE",
            )
        }
        if (command in setOf("next", "next track", "next song", "skip", "skip song", "skip track")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "next"),
                summary = "Skipped to next track on PC.",
                badge = "PC · NEXT",
            )
        }
        if (command in setOf("prev", "previous", "previous track", "previous song", "back song")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "prev"),
                summary = "Returned to previous track on PC.",
                badge = "PC · PREVIOUS",
            )
        }
        if (command in setOf("mute", "mute pc", "mute audio", "mute sound", "mute volume")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "mute"),
                summary = "Muted audio on PC.",
                badge = "PC · MUTE",
            )
        }
        if (command in setOf("unmute", "unmute pc", "unmute audio", "unmute sound")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "unmute"),
                summary = "Unmuted audio on PC.",
                badge = "PC · UNMUTE",
            )
        }
        if (command in setOf("volume up", "increase volume", "raise volume", "louder", "vol up")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "volume_up"),
                summary = "Increased PC volume.",
                badge = "PC · VOL UP",
            )
        }
        if (command in setOf("volume down", "decrease volume", "lower volume", "quieter", "vol down")) {
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "volume_down"),
                summary = "Decreased PC volume.",
                badge = "PC · VOL DOWN",
            )
        }
        val volPercentMatch = Regex("""^(?:set\s+)?volume\s+(?:to\s+)?(\d{1,3})(?:%| percent)?""").find(command)
        if (volPercentMatch != null) {
            val level = volPercentMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 50
            return DirectPcAction(
                action = "media_control",
                params = JSONObject().put("command", "volume").put("level", level),
                summary = "Set PC volume to $level%.",
                badge = "PC · VOL $level%",
            )
        }

        // 8. System Status
        if (command in setOf("status", "system status", "pc status", "battery", "pc battery", "cpu", "pc cpu", "device status", "specs")) {
            return DirectPcAction(
                action = "system_status",
                params = JSONObject(),
                summary = "Checked PC system status.",
                badge = "PC · STATUS",
            )
        }

        // 9. Lock PC
        if (command in setOf("lock", "lock pc", "lock my pc", "lock screen", "lock session", "lock desktop")) {
            return DirectPcAction(
                action = "lock_pc",
                params = JSONObject().put("confirmed", true),
                summary = "Locked PC desktop.",
                badge = "PC · LOCK",
            )
        }

        // 10. Screenshot
        if (command in setOf("screenshot", "take screenshot", "capture screen", "screen capture", "desktop screenshot")) {
            return DirectPcAction(
                action = "screenshot",
                params = JSONObject(),
                summary = "Captured PC screenshot.",
                badge = "PC · SCREENSHOT",
            )
        }


        // 13. Copy to PC Clipboard or Type on PC
        val clipMatch = Regex("""^(?:copy\s+to\s+clipboard|copy|clipboard|send\s+to\s+clipboard)\s+(.+)""").find(command)
        if (clipMatch != null) {
            val txt = clipMatch.groupValues[1].trim()
            return DirectPcAction(
                action = "copy_clipboard",
                params = JSONObject().put("text", txt),
                summary = "Copied text to PC clipboard.",
                badge = "PC · CLIPBOARD",
            )
        }

        val typeMatch = Regex("""^(?:type\s+text|type|write)\s+(.+)""").find(command)
        if (typeMatch != null) {
            val txt = typeMatch.groupValues[1].trim()
            return DirectPcAction(
                action = "type_text",
                params = JSONObject().put("text", txt),
                summary = "Typed text on PC.",
                badge = "PC · TYPE",
            )
        }

        // 14. Autonomous PC Agent Task
        val agentMatch = Regex("""^(?:agent\s+task|run\s+agent(?:\s+to)?|automate(?:\s+to)?)\s+(.+)""").find(command)
        if (agentMatch != null) {
            val goal = agentMatch.groupValues[1].trim()
            return DirectPcAction(
                action = "agent_task",
                params = JSONObject().put("prompt", goal),
                summary = "Started autonomous PC agent: $goal",
                badge = "PC · AGENT",
            )
        }

        return null
    }

    fun parseCommandTarget(query: String): VyomCommandTarget {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return VyomCommandTarget.MOBILE
        if (BOTH_TARGET_REGEX.containsMatchIn(trimmed)) return VyomCommandTarget.BOTH
        if (PC_TARGET_REGEX.containsMatchIn(trimmed)) return VyomCommandTarget.PC
        return VyomCommandTarget.MOBILE
    }

    /**
     * Returns true when a command carries a mobile-override suffix/phrase
     * ("on mobile", "in mobile", "on phone", "in phone", "on my phone",
     * "on android", "locally", or "here").
     */
    fun hasMobileOverrideSuffix(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false
        return MOBILE_OVERRIDE_REGEX.containsMatchIn(trimmed)
    }

    /**
     * Strips trailing (or inline) mobile-override phrases so local Android handlers
     * receive clean app/action queries (e.g., "open Chrome on mobile" -> "open Chrome").
     */
    fun stripMobileOverrideSuffix(query: String): String {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return ""
        var cleaned = MOBILE_LEADING_PREFIX_REGEX.replace(trimmed, "").trim()
        cleaned = MOBILE_OVERRIDE_STRIP_REGEX.replace(cleaned, "").trim()
        cleaned = MOBILE_OVERRIDE_INLINE_STRIP_REGEX.replace(cleaned, " ")
            .replace(Regex("\\s{2,}"), " ")
            .replace(Regex("\\s+([,.!?;:])"), "$1")
            .trim()
            .trimEnd(',', '.', ';')
            .trim()
        return cleaned.ifBlank { trimmed }
    }

    /**
     * Parses explicit voice triggers for toggling PC Control mode ON or OFF.
     * Returns true for ON, false for OFF, or null if not a toggle phrase.
     */
    fun parsePcControlModeToggle(query: String): Boolean? {
        val norm = query.trim().trimEnd('.', '!', '?').trim()
        if (norm.isEmpty()) return null
        if (PC_CONTROL_ON_REGEX.matches(norm)) return true
        if (PC_CONTROL_OFF_REGEX.matches(norm)) return false
        return null
    }

    fun isMemoryOrImportantTrigger(query: String): Boolean {
        val normalized = query.trim().replace('\u2019', '\'')
        if (normalized.isEmpty()) return false
        return MEMORY_OR_IMPORTANT_SYNC_REGEX.containsMatchIn(normalized)
    }

    /**
     * Selective backend sync policy:
     * Save/sync to Cloudflare vyom-hub ONLY for PC/both-device commands or
     * inputs carrying explicit memory/importance cues ("remember", "yaad rakhna",
     * "its important", "don't forget", "keep in mind", "note this", "save this", etc.).
     */
    fun shouldSyncToBackend(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false
        val target = parseCommandTarget(trimmed)
        if (target == VyomCommandTarget.PC || target == VyomCommandTarget.BOTH) return true
        return isMemoryOrImportantTrigger(trimmed)
    }

    fun isSensitiveAction(action: String): Boolean =
        action.trim().lowercase(Locale.US) in SENSITIVE_PC_ACTIONS

    fun buildConfirmation(action: String, params: JSONObject = JSONObject()): PendingPcConfirmation? {
        return when (action.trim().lowercase(Locale.US)) {
            "lock_pc" -> PendingPcConfirmation(
                action = "lock_pc",
                params = params,
                title = "Lock your PC?",
                message = "This will immediately lock your Windows desktop session.",
                confirmLabel = "Lock PC",
                isDestructive = false,
            )
            "sleep" -> PendingPcConfirmation(
                action = "sleep",
                params = params,
                title = "Put PC to sleep?",
                message = "This will suspend your PC and disconnect PC VYOM until it wakes up.",
                confirmLabel = "Sleep PC",
                isDestructive = true,
            )
            "shutdown" -> PendingPcConfirmation(
                action = "shutdown",
                params = params,
                title = "Shut down your PC?",
                message = "This will power off your PC. Any unsaved work on desktop apps may be lost.",
                confirmLabel = "Shut Down",
                isDestructive = true,
            )
            "restart" -> PendingPcConfirmation(
                action = "restart",
                params = params,
                title = "Restart your PC?",
                message = "This will reboot your PC. Any unsaved work on desktop apps may be lost.",
                confirmLabel = "Restart",
                isDestructive = true,
            )
            "close_app" -> {
                val appName = params.optString("name").trim().ifBlank { "this app" }
                PendingPcConfirmation(
                    action = "close_app",
                    params = params,
                    title = "Close $appName on PC?",
                    message = "This will close $appName on your PC. Unsaved changes inside it could be lost.",
                    confirmLabel = "Close App",
                    isDestructive = true,
                )
            }
            else -> null
        }
    }
}
