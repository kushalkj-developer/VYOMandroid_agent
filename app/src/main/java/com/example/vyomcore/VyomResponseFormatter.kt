package com.example.vyomcore

import java.util.Locale

/**
 * Enforces VYOM's strict Output Rule:
 * - Normal screen reply: max 2-3 short lines.
 * - Voice reply: separate 1-line natural Hinglish version with zero bullets, markdown, symbols, or URLs.
 * - Full detail: shown only when the user explicitly asks ("detail me bata" etc.).
 */
object VyomResponseFormatter {

    private val DETAIL_REQUEST_HINTS = listOf(
        "detail me bata", "detail mein bata", "detail me", "details",
        "explain in detail", "poora bata", "pura bata", "full detail", "lamba bata",
    )

    private val MARKDOWN_SYMBOLS = Regex("[*#`_~>\\[\\]{}|•▪▸➜→]+")
    private val URL_REGEX = Regex("https?://\\S+")
    private val BULLET_PREFIX = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+")
    private val MULTI_SPACE = Regex("\\s+")

    fun wantsFullDetail(userMessage: String): Boolean {
        val lower = userMessage.lowercase(Locale.US)
        return DETAIL_REQUEST_HINTS.any { lower.contains(it) }
    }

    fun format(
        rawAnswer: String,
        userMessage: String = "",
        maxLines: Int = 3,
        maxShortChars: Int = 260,
    ): VyomReply {
        val full = rawAnswer.trim()
        if (full.isEmpty()) {
            return VyomReply(
                shortText = "Done.",
                voiceLine = "Kaam ho gaya.",
                fullDetail = "",
            )
        }

        val cleanedLines = full.lines()
            .map { it.replace(BULLET_PREFIX, "").trim() }
            .filter { it.isNotEmpty() }

        val shortText = if (wantsFullDetail(userMessage)) {
            full
        } else {
            val capped = cleanedLines.take(maxLines.coerceIn(2, 3)).joinToString("\n")
            if (capped.length > maxShortChars) {
                capped.take(maxShortChars - 1).trimEnd() + "…"
            } else {
                capped
            }
        }

        val voiceSource = cleanedLines.firstOrNull().orEmpty()
        val voiceClean = voiceSource
            .replace(URL_REGEX, "")
            .replace(MARKDOWN_SYMBOLS, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
            .trimEnd('.', '!', '?')
            .take(140)
            .let { if (it.isBlank()) "Kaam ho gaya" else "$it." }

        return VyomReply(
            shortText = shortText,
            voiceLine = voiceClean,
            fullDetail = full,
        )
    }
}
