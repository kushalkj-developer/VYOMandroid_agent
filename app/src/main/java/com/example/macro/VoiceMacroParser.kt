package com.example.macro

import java.util.Locale

/**
 * Parses natural spoken commands for built-in app macros:
 * - WhatsApp Messaging Macro
 * - YouTube Play Macro
 * - Generic App Search Macro
 */
object VoiceMacroParser {

    private val WA_MESSAGE_SAYING_REGEX = Regex(
        """^(?:please\s+)?(?:message|msg|text)\s+(.+?)\s+on\s+whatsapp\s+(?:saying|that|:)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val WA_SEND_TO_REGEX = Regex(
        """^(?:please\s+)?send\s+(.+?)\s+to\s+(.+?)\s+on\s+whatsapp[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val WA_SEND_SAYING_REGEX = Regex(
        """^(?:please\s+)?send\s+(?:a\s+)?whatsapp(?:\s+message)?\s+to\s+(.+?)\s+(?:saying|that|:)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val WA_DIRECT_SAYING_REGEX = Regex(
        """^(?:please\s+)?whatsapp\s+(.+?)\s+(?:saying|that|:)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val WA_DIRECT_SHORT_REGEX = Regex(
        """^(?:please\s+)?whatsapp\s+([a-z0-9'.\-]+)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val YOUTUBE_PLAY_REGEX = Regex(
        """^(?:please\s+)?(?:play|watch)(?:\s+(?:video|the\s+video))?\s+(.+?)\s+on\s+youtube(?:\s+app)?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val GENERIC_APP_SEARCH_REGEX = Regex(
        """^(?:please\s+)?search(?:\s+(?:for|about))?\s+(.+?)\s+(?:on|in)\s+([a-z0-9\s.&'\-]+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val AI_SAVE_SUFFIX_REGEX = Regex(
        """\s+(?:and\s+)?save(?:\s+(?:it|the\s+(?:response|answer|result)))?\s+(?:to|in|into)\s+(?:the\s+)?(?:console(?:\s+archive)?|vault|archive)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val ASK_AI_APP_REGEX = Regex(
        """^(?:please\s+)?ask\s+(gemini|chatgpt|chat\s+gpt|perplexity)(?:\s+app)?(?:\s+to|\s*:|\s+about)?\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val OPEN_AI_AND_ASK_REGEX = Regex(
        """^(?:please\s+)?open\s+(gemini|chatgpt|chat\s+gpt|perplexity)(?:\s+app)?\s+(?:and\s+)?(?:ask|prompt)(?:\s+it)?(?:\s+to|\s*:)?\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    fun parseBuiltIn(
        rawInput: String,
        whatsappEnabled: Boolean = true,
        youtubeEnabled: Boolean = true,
        genericSearchEnabled: Boolean = true,
    ): AppMacroRequest? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)

        parseCrossAppAiPrompt(trimmed)?.let { return it }

        if (whatsappEnabled) {
            parseWhatsApp(trimmed, lower)?.let { return it }
        }
        if (youtubeEnabled) {
            parseYouTube(trimmed, lower)?.let { return it }
        }
        if (genericSearchEnabled) {
            parseGenericSearch(trimmed)?.let { return it }
        }
        return null
    }

    fun parseCrossAppAiPrompt(rawInput: String): AppMacroRequest.CrossAppAiPrompt? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val match = OPEN_AI_AND_ASK_REGEX.find(trimmed) ?: ASK_AI_APP_REGEX.find(trimmed) ?: return null
        val target = ExternalAiTarget.fromSpokenName(match.groupValues[1]) ?: return null
        var promptBody = match.groupValues[2].trim()
        val explicitSave = AI_SAVE_SUFFIX_REGEX.containsMatchIn(promptBody)
        if (explicitSave) {
            promptBody = promptBody.replace(AI_SAVE_SUFFIX_REGEX, "").trim()
        }
        promptBody = promptBody.trimEnd('.', '!', '?').trim()
        if (promptBody.isEmpty()) return null
        return AppMacroRequest.CrossAppAiPrompt(
            target = target,
            prompt = promptBody,
            saveToConsole = true,
            returnToZio = true,
        )
    }

    private fun parseWhatsApp(trimmed: String, lower: String): AppMacroRequest.WhatsAppMessage? {
        WA_MESSAGE_SAYING_REGEX.find(trimmed)?.let { m ->
            val contact = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (contact.isNotEmpty() && body.isNotEmpty()) {
                return AppMacroRequest.WhatsAppMessage(contact = contact, message = body)
            }
        }
        WA_SEND_SAYING_REGEX.find(trimmed)?.let { m ->
            val contact = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (contact.isNotEmpty() && body.isNotEmpty()) {
                return AppMacroRequest.WhatsAppMessage(contact = contact, message = body)
            }
        }
        WA_SEND_TO_REGEX.find(trimmed)?.let { m ->
            val body = m.groupValues[1].trim()
            val contact = m.groupValues[2].trim()
            val bodyLower = body.lowercase(Locale.US)
            // Keep bodyless "Send a message to Priya on WhatsApp" on the existing composer path
            val isGenericPlaceholder = bodyLower in setOf(
                "a message",
                "message",
                "a text",
                "text",
                "a text message",
                "an sms",
                "sms",
                "a whatsapp message",
            )
            if (!isGenericPlaceholder && body.isNotEmpty() && contact.isNotEmpty()) {
                return AppMacroRequest.WhatsAppMessage(contact = contact, message = body)
            }
        }
        WA_DIRECT_SAYING_REGEX.find(trimmed)?.let { m ->
            val contact = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (contact.isNotEmpty() && body.isNotEmpty()) {
                return AppMacroRequest.WhatsAppMessage(contact = contact, message = body)
            }
        }
        if (lower.startsWith("whatsapp ")) {
            // Never hijack "whatsapp in mobile", "whatsapp mobile me kholo", "whatsapp open karo", etc.
            if (com.example.hub.VyomCommandRegistry.cleanAppQuery(trimmed).equals("whatsapp", ignoreCase = true)) {
                return null
            }
            WA_DIRECT_SHORT_REGEX.find(trimmed)?.let { m ->
                val contact = m.groupValues[1].trim()
                val contactLower = contact.lowercase(Locale.US)
                val body = m.groupValues[2].trim()
                val bodyLower = body.lowercase(Locale.US)
                val isTargetOrVerb = contactLower in setOf(
                    "in", "on", "to", "for", "via", "from", "inside", "using", "at",
                    "mobile", "mob", "phone", "android", "smartphone", "tablet", "device",
                    "pc", "laptop", "desktop", "computer", "windows",
                    "mere", "mera", "meri", "apne", "apna", "is", "iss",
                    "open", "launch", "start", "kholo", "khol", "chalu", "locally", "here",
                )
                if (!isTargetOrVerb &&
                    contact.isNotEmpty() &&
                    body.isNotEmpty() &&
                    bodyLower != "settings" &&
                    bodyLower != "app"
                ) {
                    return AppMacroRequest.WhatsAppMessage(contact = contact, message = body)
                }
            }
        }
        return null
    }

    private fun parseYouTube(trimmed: String, lower: String): AppMacroRequest.YouTubePlay? {
        // Do not hijack "Play lo-fi beats on YouTube Music"
        if (lower.contains("youtube music") || lower.contains("yt music")) return null
        val routed = MediaSearchPlayRouter.route(trimmed)
        if (routed != null && routed.mode == MediaRouteMode.YOUTUBE_AUTO_PLAY) {
            return AppMacroRequest.YouTubePlay(
                query = routed.query,
                allowShorts = routed.includeShorts,
            )
        }
        YOUTUBE_PLAY_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            if (query.isNotEmpty()) {
                return AppMacroRequest.YouTubePlay(
                    query = query,
                    allowShorts = Regex("""\bshorts?\b""", RegexOption.IGNORE_CASE).containsMatchIn(query),
                )
            }
        }
        return null
    }

    private fun parseGenericSearch(trimmed: String): AppMacroRequest.GenericAppSearch? {
        val routed = MediaSearchPlayRouter.route(trimmed)
        if (routed != null) {
            when (routed.mode) {
                MediaRouteMode.UNIVERSAL_SEARCH_AND_PLAY -> {
                    return AppMacroRequest.GenericAppSearch(
                        appName = routed.appName,
                        query = routed.query,
                        autoPlay = true,
                        allowShorts = routed.includeShorts,
                    )
                }

                MediaRouteMode.SEARCH_ONLY -> {
                    return AppMacroRequest.GenericAppSearch(
                        appName = routed.appName,
                        query = routed.query,
                        autoPlay = false,
                        allowShorts = routed.includeShorts,
                    )
                }

                MediaRouteMode.AUDIO_NATIVE_PLAY,
                MediaRouteMode.YOUTUBE_AUTO_PLAY,
                -> return null
            }
        }
        GENERIC_APP_SEARCH_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            val appName = m.groupValues[2].trim()
            val qLower = query.lowercase(Locale.US)
            val appLower = appName.lowercase(Locale.US)
            if (query.isEmpty() || appName.isEmpty()) return null
            // Preserve dedicated Drive / Gmail / Travel / Settings voice handlers
            if (qLower.startsWith("my email") ||
                qLower.startsWith("emails") ||
                qLower.startsWith("gmail") ||
                qLower.startsWith("my drive") ||
                qLower.startsWith("drive") ||
                appLower == "google drive" ||
                appLower == "drive" ||
                appLower == "gmail" ||
                appLower == "my inbox"
            ) {
                return null
            }
            return AppMacroRequest.GenericAppSearch(appName = appName, query = query, autoPlay = false)
        }
        return null
    }
}
