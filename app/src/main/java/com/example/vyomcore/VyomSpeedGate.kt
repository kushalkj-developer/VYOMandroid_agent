package com.example.vyomcore

import java.util.Locale

/**
 * Speed & built-in bypass gate that runs BEFORE API-1 (Router).
 *
 * Rules:
 * 1. Simple built-in single app open ("open whatsapp", "whatsapp khol", "open play store")
 *    bypasses API-1 directly (<1 ms, 0 network calls).
 * 2. Compound commands ("open whatsapp and send hi", "open youtube to search x",
 *    "whatsapp khol aur message bhej") MUST go to API-1 (Router).
 * 3. Short casual chat ("hi", "kaisa hai", "thanks") bypasses API-1 straight to CHAT.
 * 4. Risky/device/research/agent keywords ALWAYS go to API-1 (Router).
 */
object VyomSpeedGate {

    private val WHITESPACE = Regex("\\s+")

    private val COMPOUND_CONNECTORS = listOf(
        " and ", " aur ", " phir ", " fir ", " then ", " after ", " uske baad ", " ke baad ",
        " also ", " plus ", " bhi ",
        " to ", " ke liye ", " karke ", " kar ke ", " pe ", " par ", " mein ", " me ",
        ",", ";", "&", "+", "->",
    )

    private val PURE_COMPOUND_TASK_CONNECTORS = listOf(
        " and ", " aur ", " phir ", " fir ", " then ", " after ", " uske baad ", " ke baad ",
        " saath me ", " saath mein ", " sath me ", " sath mein ",
        " also ", " plus ", " bhi ", " karke ", " kar ke ", " ke liye ",
        ",", ";", "&", "+", "->",
    )

    private val SIMPLE_OPEN_ENGLISH = Regex(
        "^(?:please\\s+|plz\\s+|hey\\s+vyom\\s+|vyom\\s+)?(?:open|launch|start)\\s+(?:the\\s+)?([a-z0-9][a-z0-9\\s._-]{0,30}?)(?:\\s+app)?[.!?]*$",
        RegexOption.IGNORE_CASE,
    )

    private val SIMPLE_OPEN_HINGLISH = Regex(
        "^(?:please\\s+|vyom\\s+|zara\\s+)?([a-z0-9][a-z0-9\\s._-]{0,30}?)\\s+(?:app\\s+)?(?:khol|kholo|khol\\s+do|khol\\s+de|open\\s+kar|open\\s+karo|launch\\s+kar|chalu\\s+kar|chalu\\s+karo)[.!?]*$",
        RegexOption.IGNORE_CASE,
    )

    // Words indicating a task AFTER app name (must go to API-1, NOT simple open).
    // Note: "play" alone is kept out when part of "play store"; handled cleanly below.
    private val FOLLOWUP_ACTION_WORDS = setOf(
        "send", "bhej", "message", "msg", "call", "search", "dhund", "find",
        "bajao", "check", "read", "padh", "write", "likh", "create", "bana", "delete",
        "hata", "remove", "pay", "transfer", "change", "badal", "turn", "off", "on",
        "set", "alarm", "reminder", "note", "photo", "selfie", "video", "scroll",
        "click", "tap", "type", "post", "upload", "download", "compare", "research",
    )

    private val ALLOWED_MULTI_WORD_APP_NAMES = setOf(
        "play store", "google play", "google maps", "google chrome", "google pay",
        "youtube music", "file manager", "my files", "clock app", "play music",
    )

    private val NON_CHAT_HINTS = listOf(
        "open", "khol", "launch", "start", "reminder", "alarm", "file", "pdf", "dhund",
        "find", "setting", "wifi", "bluetooth", "volume", "brightness", "battery",
        "flashlight", "torch", "camera", "mute", "unmute", "silent", "dnd", "hotspot",
        "airplane", "timer", "screenshot", "home", "back", "recent", "lock", "sleep",
        "pause", "resume", "next", "previous", "skip", "song", "music", "play", "ring",
        "delete", "hata", "remove", "erase", "uninstall", "send", "bhej", "message", "msg",
        "call", "pay", "payment", "transfer", "upi", "research", "compare", "source",
        "sources", "detail", "plan", "code", "script", "step", "multi", "agent",
        "build", "debug", "fix", "search", "turn off", "turn on", "band kar", "chalu kar",
        "write", "likh", "schedule",
    )

    private val CASUAL_PREFIXES = listOf(
        "hi", "hii", "hiii", "hello", "hey", "namaste", "yo",
        "kaisa hai", "kaise ho", "kya haal", "good morning", "good evening",
        "good night", "thanks", "thank you", "shukriya", "bye", "ok", "okay", "theek hai",
    )

    /**
     * Returns true when the utterance combines a built-in command with any extra task/clause
     * (e.g., "flashlight on aur weather batao", "open youtube and search coding").
     * Compound utterances must ALWAYS go through API-1 Router.
     */
    fun hasCompoundTask(rawMessage: String): Boolean {
        val clean = rawMessage.trim()
        if (clean.isEmpty()) return false
        val padded = " ${clean.lowercase(Locale.US).replace(WHITESPACE, " ")} "
        return PURE_COMPOUND_TASK_CONNECTORS.any { padded.contains(it) }
    }

    fun tryFastRoute(rawMessage: String): RouteDecision? {
        val clean = rawMessage.trim()
        if (clean.isEmpty()) {
            return RouteDecision(
                route = VyomRoute.CHAT,
                task = "",
                needsConfirmation = false,
                bypassedRouter = true,
                bypassReason = RouterBypassReason.EMPTY_INPUT,
            )
        }

        val normalized = " ${clean.lowercase(Locale.US).replace(WHITESPACE, " ")} "
        val hasCompoundConnector = COMPOUND_CONNECTORS.any { normalized.contains(it) }

        if (!hasCompoundConnector) {
            extractSimpleAppOpenTarget(clean)?.let { appTarget ->
                return RouteDecision(
                    route = VyomRoute.DEVICE,
                    task = "open $appTarget",
                    needsConfirmation = false,
                    bypassedRouter = true,
                    bypassReason = RouterBypassReason.BUILTIN_SIMPLE_OPEN_APP,
                )
            }
        }

        if (isSimpleCasualChat(clean, normalized, hasCompoundConnector)) {
            return RouteDecision(
                route = VyomRoute.CHAT,
                task = clean.take(60),
                needsConfirmation = false,
                bypassedRouter = true,
                bypassReason = RouterBypassReason.FAST_CHAT,
            )
        }

        return null
    }

    internal fun extractSimpleAppOpenTarget(clean: String): String? {
        val match = SIMPLE_OPEN_ENGLISH.matchEntire(clean)
            ?: SIMPLE_OPEN_HINGLISH.matchEntire(clean)
            ?: return null
        val candidate = match.groupValues[1].trim()
        if (candidate.isEmpty()) return null
        val lowerCandidate = candidate.lowercase(Locale.US).replace(WHITESPACE, " ")
        if (lowerCandidate in ALLOWED_MULTI_WORD_APP_NAMES) return candidate
        val tokens = lowerCandidate.split(' ').filter { it.isNotBlank() }
        // Keep built-in fast path strictly to simple app names (1..3 words, no extra task verbs).
        if (tokens.isEmpty() || tokens.size > 3) return null
        if (tokens.any { it in FOLLOWUP_ACTION_WORDS }) return null
        // Avoid treating "open song play x" as a simple app open.
        if (tokens.contains("play") && lowerCandidate != "play store" && lowerCandidate != "google play") {
            return null
        }
        return candidate
    }

    private fun isSimpleCasualChat(
        clean: String,
        paddedLower: String,
        hasCompoundConnector: Boolean,
    ): Boolean {
        if (hasCompoundConnector) return false
        val lower = clean.lowercase(Locale.US)
        if (NON_CHAT_HINTS.any { lower.contains(it) }) return false
        val words = lower.split(WHITESPACE).filter { it.isNotBlank() }
        if (words.size <= 5) return true
        return CASUAL_PREFIXES.any { paddedLower.startsWith(" $it ") }
    }
}
