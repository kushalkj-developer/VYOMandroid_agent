package com.example.voice

import java.util.Locale

/**
 * Pure, locale-friendly classifier for verbal permission/confirmation replies
 * ("yes", "allow", "permit", "ok", "haan", "no", "deny", "cancel", etc.).
 * Shared across UniversalVisionAgentEngine, outbound send/email safety gates,
 * VoiceMacroRunner send confirmations, Play Store download offers, and
 * background wake-word interception while a permission prompt is active.
 */
object PermissionVoicePolicy {

    private val ALLOW_EXACT = setOf(
        "yes",
        "yeah",
        "yep",
        "yup",
        "ok",
        "okay",
        "sure",
        "allow",
        "allow it",
        "permit",
        "permit it",
        "permitted",
        "permission granted",
        "grant",
        "grant it",
        "grant permission",
        "accept",
        "approve",
        "approved",
        "confirm",
        "confirmed",
        "proceed",
        "continue",
        "go ahead",
        "do it",
        "send",
        "send it",
        "yes send",
        "yes send it",
        "yes allow",
        "yes allow it",
        "yes permit",
        "yes permit it",
        "yes please",
        "yes ok",
        "yes okay",
        "yes confirm",
        "yes proceed",
        "yes go ahead",
        "yes do it",
        "ok allow",
        "okay allow",
        "ok permit",
        "okay permit",
        "open",
        "open it",
        "open play store",
        "search play store",
        "play store",
        "download",
        "download it",
        "install",
        "install it",
        // Hinglish / Hindi phonetic confirmations
        "ha",
        "haan",
        "han",
        "haa",
        "ji",
        "ji haan",
        "haan ji",
        "haan karo",
        "kar do",
        "kardo",
        "bhej do",
        "bhejdo",
        "theek hai",
        "thik hai",
        "chalo",
    )

    private val DENY_EXACT = setOf(
        "no",
        "nope",
        "nah",
        "deny",
        "deny it",
        "reject",
        "refuse",
        "decline",
        "disallow",
        "dont allow",
        "do not allow",
        "cancel",
        "cancel it",
        "stop",
        "stop it",
        "abort",
        "halt",
        "skip",
        "skip it",
        "dismiss",
        "dont",
        "do not",
        "dont send",
        "do not send",
        "never mind",
        "nevermind",
        "no thanks",
        "no thank you",
        "no cancel",
        "no stop",
        // Hinglish / Hindi phonetic denials
        "nahi",
        "na",
        "mat karo",
        "mat bhejo",
        "ruko",
        "band karo",
        "rehne do",
    )

    private val ALLOW_PREFIXES = listOf(
        "yes ",
        "yeah ",
        "yep ",
        "okay ",
        "ok ",
        "allow ",
        "permit ",
        "haan ",
        "confirm ",
        "proceed ",
    )

    private val DENY_PREFIXES = listOf(
        "no ",
        "nope ",
        "deny ",
        "cancel ",
        "stop ",
        "don't ",
        "dont ",
        "do not ",
        "nahi ",
    )

    private val FILLER_TOKENS = setOf("vyom", "jarvis", "hey", "hi", "please", "pls", "bro", "yaar")

    fun normalize(raw: String): String {
        val cleaned = raw.lowercase(Locale.US)
            .replace(Regex("""[^\w\s']"""), " ")
            .replace("'", "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return ""
        val tokens = cleaned.split(" ").filter { it.isNotBlank() }
        val trimmed = tokens.dropWhile { it in FILLER_TOKENS }
            .dropLastWhile { it in FILLER_TOKENS }
        return trimmed.joinToString(" ").ifBlank { cleaned }
    }

    fun isAllowUtterance(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        if (norm in DENY_EXACT || DENY_PREFIXES.any { norm.startsWith(it) && norm.length <= 24 }) {
            return false
        }
        if (norm in ALLOW_EXACT) return true
        // Accept short natural phrases like "yes vyom do it", "permit this action", "allow now"
        val words = norm.split(" ")
        if (words.size <= 4 && ALLOW_PREFIXES.any { norm.startsWith(it) }) {
            val remainder = words.drop(1).joinToString(" ")
            if (remainder in setOf(
                    "allow", "permit", "send", "send it", "do it", "go", "go ahead", "now",
                    "proceed", "confirm", "continue", "this", "that", "action", "task", "it",
                    "karo", "kar do", "kardo", "bhej do", "open", "download", "install",
                    "this action", "that action", "the task", "you can", "i allow", "i permit",
                )
            ) {
                return true
            }
        }
        return norm.contains("you can proceed") ||
            norm.contains("i allow") ||
            norm.contains("i permit") ||
            norm.contains("permission granted")
    }

    fun isDenyUtterance(raw: String): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        if (norm in DENY_EXACT) return true
        val words = norm.split(" ")
        if (words.size <= 4 && DENY_PREFIXES.any { norm.startsWith(it) }) {
            val remainder = words.drop(1).joinToString(" ")
            return remainder in setOf(
                "dont", "do not", "allow", "permit", "send", "send it", "do it", "now",
                "cancel", "stop", "abort", "skip", "dismiss", "thanks", "thank you",
                "karo", "mat karo", "mat bhejo", "this", "that", "it",
            )
        }
        return false
    }
}
