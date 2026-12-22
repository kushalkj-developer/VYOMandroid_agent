package com.example.voice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import java.util.Locale

enum class DictationStyle(val label: String, val instructionHint: String) {
    CLEAN_CASUAL("Clean Casual", "Clean up fillers, false starts, and punctuation into natural casual text."),
    FORMAL_EMAIL("Formal Email", "Rewrite into a polished, concise, courteous email body with clear structure."),
    BULLET_NOTES("Bullet Notes", "Convert the spoken ramble into tight, crisp bullet points starting with '- '."),
}

enum class DictationInjectionOutcome {
    ACCESSIBILITY_INJECTED,
    CLIPBOARD_COPIED,
    READY_IN_APP,
}

data class DictationInjectionResult(
    val injectedIntoField: Boolean,
    val copiedToClipboard: Boolean,
    val message: String,
)

data class RambleDictationState(
    val active: Boolean = false,
    val style: DictationStyle = DictationStyle.CLEAN_CASUAL,
    val rawTranscript: String = "",
    val cleanedText: String = "",
    val isCleaning: Boolean = false,
    val lastOutcome: DictationInjectionOutcome? = null,
    val statusBanner: String = "",
)

/**
 * Ramble-to-Clean Voice Dictation engine.
 * Strips vocal fillers ("um", "uh", "like", "you know"), resolves self-corrections
 * ("wait no", "actually", "sorry I meant", "scratch that"), applies punctuation &
 * style formatting offline or via Gemini cleanup, and targets Accessibility injection.
 */
object RambleDictationEngine {

    private val FILLER_REGEX = Regex(
        """\b(?:um+|uh+|er+|ah+|you\s+know|i\s+mean|sort\s+of|kind\s+of|basically|literally)\b[,\s]*""",
        RegexOption.IGNORE_CASE,
    )
    private val REPEATED_LIKE_REGEX = Regex("""\b(?:uh|um)?\s*,?\s*like\s*,\s*""", RegexOption.IGNORE_CASE)
    private val CORRECTION_CUE_REGEX = Regex(
        """(?:,?\s*\b(?:wait\s+no|no\s+wait|actually\s+no|scratch\s+that|sorry\s+i\s+meant|make\s+that|no\s+make\s+it)\b[,:\s]*)""",
        RegexOption.IGNORE_CASE,
    )

    fun buildGeminiCleanupPrompt(rawRamble: String, style: DictationStyle): String {
        return buildString {
            append("Clean up this messy voice dictation without adding commentary or preamble. ")
            append("Resolve any self-corrections (only keep the corrected intent), remove filler words, fix grammar and punctuation. ")
            append("Output style: ${style.label} — ${style.instructionHint}\n")
            append("Return ONLY the final ready-to-paste text.\n\n")
            append("Dictation:\n")
            append(rawRamble.trim())
        }
    }

    fun cleanLocally(rawRamble: String, style: DictationStyle): String {
        var working = rawRamble.trim()
        if (working.isEmpty()) return ""

        // Resolve self-corrections clause by clause: drop the trailing phrase before the cue.
        while (CORRECTION_CUE_REGEX.containsMatchIn(working)) {
            val match = CORRECTION_CUE_REGEX.find(working) ?: break
            val before = working.substring(0, match.range.first).trim()
            val after = working.substring(match.range.last + 1).trim()
            if (after.isEmpty()) {
                working = before
                break
            }
            val lastBoundary = maxOf(
                before.lastIndexOf('.'),
                before.lastIndexOf(','),
                before.lastIndexOf(';'),
                before.lastIndexOf(" to "),
                before.lastIndexOf(" at "),
            )
            working = if (lastBoundary >= 0 && lastBoundary < before.length - 1) {
                val keptPrefix = before.substring(0, lastBoundary + 1).trim()
                "$keptPrefix $after".trim()
            } else {
                // Keep at most early lead words if single clause replacement (e.g. "Meet Bob wait no Alice")
                val beforeWords = before.split(Regex("\\s+")).filter { it.isNotBlank() }
                val afterWords = after.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (beforeWords.size > afterWords.size && afterWords.size in 1..3) {
                    (beforeWords.dropLast(afterWords.size) + afterWords).joinToString(" ")
                } else {
                    after
                }
            }
        }

        working = working
            .replace(REPEATED_LIKE_REGEX, " ")
            .replace(FILLER_REGEX, " ")
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("""\s+([,.!?;:])"""), "$1")
            .trim()
            .trimStart(',', ';', ':')
            .trim()

        if (working.isEmpty()) return ""

        // Deduplicate stuttered adjacent identical words ("the the" -> "the")
        working = working.replace(Regex("""\b([a-zA-Z]+)\s+\1\b""", RegexOption.IGNORE_CASE), "$1")

        return when (style) {
            DictationStyle.BULLET_NOTES -> formatBulletNotes(working)
            DictationStyle.FORMAL_EMAIL -> formatFormalEmail(working)
            DictationStyle.CLEAN_CASUAL -> finalizeSentence(working)
        }
    }

    private fun finalizeSentence(text: String): String {
        val capped = text.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
        }
        val hasTerminal = capped.lastOrNull()?.let { it in charArrayOf('.', '!', '?') } == true
        return if (hasTerminal) capped else "$capped."
    }

    private fun formatFormalEmail(text: String): String {
        val body = finalizeSentence(text)
        return "Hello,\n\n$body\n\nBest regards,"
    }

    private fun formatBulletNotes(text: String): String {
        val parts = text
            .split(Regex("""\s*(?:\band\s+also\b|\balso\b|\bnext\b|\bthen\b|[.;])\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val lines = if (parts.isEmpty()) listOf(text) else parts
        return lines.joinToString("\n") { line ->
            "- " + line.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase(Locale.US) else c.toString() }
        }
    }

    fun deleteLastSentence(existingText: String): String {
        val trimmed = existingText.trimEnd()
        if (trimmed.isEmpty()) return ""

        // Strip trailing terminal punctuation on the final sentence so we search for the previous boundary.
        val bodyWithoutTrailingPunct = trimmed.trimEnd('.', '!', '?')
        if (bodyWithoutTrailingPunct.isEmpty()) return ""

        val prevBoundary = maxOf(
            bodyWithoutTrailingPunct.lastIndexOf('.'),
            bodyWithoutTrailingPunct.lastIndexOf('!'),
            bodyWithoutTrailingPunct.lastIndexOf('?'),
            bodyWithoutTrailingPunct.lastIndexOf('\n'),
        )
        return if (prevBoundary >= 0) {
            bodyWithoutTrailingPunct.substring(0, prevBoundary + 1).trimEnd()
        } else {
            ""
        }
    }

    fun copyToClipboardFallback(context: Context, cleanedText: String): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
            cm.setPrimaryClip(ClipData.newPlainText("Z.I.O Dictation", cleanedText))
            true
        } catch (_: Exception) {
            false
        }
    }
}
