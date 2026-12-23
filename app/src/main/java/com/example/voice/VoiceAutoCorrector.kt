package com.example.voice

import org.json.JSONObject
import java.util.Locale

data class AutoCorrectResult(
    val original: String,
    val corrected: String,
    val changed: Boolean,
    val fixes: List<String> = emptyList(),
)

/**
 * Fast on-device voice transcript auto-corrector that fixes common speech-to-text
 * mishearings, contractions, stuttered duplicate words, and user-defined replacements
 * before executing commands, logging to Console, or sending prompts to Gemini.
 */
object VoiceAutoCorrector {

    private val MULTI_SPACE = Regex("""\s+""")
    private val DUPLICATE_WORD = Regex("""\b([A-Za-z0-9]+)\s+\1\b""", RegexOption.IGNORE_CASE)

    private val PHRASE_REPLACEMENTS: List<Pair<String, String>> = listOf(
        "good morning viom" to "good morning VYOM",
        "good morning vyoom" to "good morning VYOM",
        "good bye vyom" to "goodbye VYOM",
        "good bye viom" to "goodbye VYOM",
        "goodbye viom" to "goodbye VYOM",
        "hey v.y.o.m." to "Hey VYOM",
        "hey v.y.o.m" to "Hey VYOM",
        "hey v y o m" to "Hey VYOM",
        "hey v yom" to "Hey VYOM",
        "hey viom" to "Hey VYOM",
        "hey vyoom" to "Hey VYOM",
        "hey biyom" to "Hey VYOM",
        "hey vyome" to "Hey VYOM",
        "hay vyom" to "Hey VYOM",
        "notifi cations" to "notifications",
        "spot a fly" to "Spotify",
        "spot if i" to "Spotify",
        "what's app" to "WhatsApp",
        "whats app" to "WhatsApp",
        "insta gram" to "Instagram",
        "you tube" to "YouTube",
        "blue tooth" to "Bluetooth",
        "flash light" to "flashlight",
        "clip board" to "clipboard",
        "lock down" to "lockdown",
        "night stand" to "nightstand",
        "deep sink" to "deep think",
        "deep thing" to "deep think",
        "desk doc" to "desk dock",
        "why fi" to "Wi-Fi",
        "wife i" to "Wi-Fi",
        "wi fi" to "Wi-Fi",
        "bye viom" to "bye VYOM",
        "bye vyoom" to "bye VYOM",
    ).sortedByDescending { it.first.length }

    private val CONTEXT_REGEX_RULES: List<Triple<Regex, String, String>> = listOf(
        Triple(
            Regex("""\bfor\s+(?:to|too)\s+(seconds?|minutes?|hours?)\b""", RegexOption.IGNORE_CASE),
            "for 2 $1",
            "too→2",
        ),
        Triple(
            Regex("""\bfor\s+won\s+(second|minute|hour)s?\b""", RegexOption.IGNORE_CASE),
            "for 1 $1",
            "won→1",
        ),
        Triple(
            Regex("""\bfor\s+tree\s+(seconds?|minutes?|hours?)\b""", RegexOption.IGNORE_CASE),
            "for 3 $1",
            "tree→3",
        ),
        Triple(
            Regex("""\bate\s+(am|pm)\b""", RegexOption.IGNORE_CASE),
            "8 $1",
            "ate→8",
        ),
        Triple(
            Regex("""\b(check|the|whats|what's|how's|hows|is)\s+(the\s+)?whether\b""", RegexOption.IGNORE_CASE),
            "$1 $2weather",
            "whether→weather",
        ),
    )

    private val WORD_REPLACEMENTS: Map<String, String> = mapOf(
        // Contractions
        "dont" to "don't",
        "cant" to "can't",
        "wont" to "won't",
        "didnt" to "didn't",
        "doesnt" to "doesn't",
        "isnt" to "isn't",
        "arent" to "aren't",
        "wasnt" to "wasn't",
        "werent" to "weren't",
        "whats" to "what's",
        "wheres" to "where's",
        "theres" to "there's",
        "thats" to "that's",
        "youre" to "you're",
        "im" to "I'm",
        // Common typos & ASR slips
        "calender" to "calendar",
        "battry" to "battery",
        "batteri" to "battery",
        "skreen" to "screen",
        "volum" to "volume",
        "alram" to "alarm",
        "timmer" to "timer",
        "notifcation" to "notification",
        "notificaton" to "notification",
        "recieve" to "receive",
        "teh" to "the",
        "adn" to "and",
        "yutube" to "YouTube",
        "youtub" to "YouTube",
        "spotfy" to "Spotify",
        "watsapp" to "WhatsApp",
        "flaslight" to "flashlight",
        "bluetooh" to "Bluetooth",
        "cliboard" to "clipboard",
        "weathr" to "weather",
        "wether" to "weather",
        "navigat" to "navigate",
        "remeber" to "remember",
        "translat" to "translate",
        "remider" to "reminder",
    )

    fun correct(
        raw: String,
        customFixes: Map<String, String> = emptyMap(),
    ): AutoCorrectResult {
        val normalizedOriginal = raw.trim().replace(MULTI_SPACE, " ")
        if (normalizedOriginal.isEmpty()) {
            return AutoCorrectResult(original = "", corrected = "", changed = false)
        }

        var working = normalizedOriginal
        val fixes = mutableListOf<String>()

        // 1. Remove accidental consecutive stuttered words (e.g., "open open youtube")
        val deduped = DUPLICATE_WORD.replace(working) { match ->
            val word = match.groupValues[1]
            fixes.add("${match.value}→$word")
            word
        }
        working = deduped

        // 2. Apply user-defined custom word/phrase fixes first (longest match first)
        customFixes.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .sortedByDescending { it.key.length }
            .forEach { (fromRaw, toRaw) ->
                val from = fromRaw.trim()
                val to = toRaw.trim()
                if (from.equals(to, ignoreCase = false)) return@forEach
                val pattern = buildBoundaryRegex(from)
                if (pattern.containsMatchIn(working)) {
                    working = pattern.replace(working) { to }
                    fixes.add("$from→$to")
                }
            }

        // 3. Multi-word ASR phrase fixes
        PHRASE_REPLACEMENTS.forEach { (from, to) ->
            val pattern = buildBoundaryRegex(from)
            if (pattern.containsMatchIn(working)) {
                working = pattern.replace(working) { to }
                fixes.add("$from→$to")
            }
        }

        // 4. Contextual homophone fixes
        CONTEXT_REGEX_RULES.forEach { (regex, replacement, label) ->
            if (regex.containsMatchIn(working)) {
                val updated = regex.replace(working, replacement)
                if (updated != working) {
                    working = updated
                    fixes.add(label)
                }
            }
        }

        // 5. Single-word typo & contraction fixes
        val wordPattern = Regex("""\b([A-Za-z]+)\b""")
        working = wordPattern.replace(working) { match ->
            val originalWord = match.value
            val replacement = WORD_REPLACEMENTS[originalWord.lowercase(Locale.US)]
            if (replacement != null && replacement != originalWord) {
                if (replacement.equals(originalWord, ignoreCase = true) && !originalWord.equals("im", ignoreCase = true)) {
                    replacement
                } else {
                    fixes.add("$originalWord→$replacement")
                    replacement
                }
            } else {
                originalWord
            }
        }

        val cleanedFinal = working
            .replace(MULTI_SPACE, " ")
            .trim()
            .let(::capitalizeFirstLetter)

        val changed = fixes.isNotEmpty() && !cleanedFinal.equals(normalizedOriginal, ignoreCase = false)
        return AutoCorrectResult(
            original = normalizedOriginal,
            corrected = cleanedFinal,
            changed = changed,
            fixes = fixes.distinct(),
        )
    }

    fun encodeCustomFixes(fixes: Map<String, String>): String {
        val obj = JSONObject()
        fixes.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .take(50)
            .forEach { (k, v) -> obj.put(k.trim(), v.trim()) }
        return obj.toString()
    }

    fun decodeCustomFixes(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val v = obj.optString(k).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) {
                        put(k, v)
                    }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun buildBoundaryRegex(phrase: String): Regex {
        val escaped = Regex.escape(phrase)
        val prefix = if (phrase.firstOrNull()?.isLetterOrDigit() == true) """\b""" else ""
        val suffix = if (phrase.lastOrNull()?.isLetterOrDigit() == true) """\b""" else ""
        return Regex("$prefix$escaped$suffix", RegexOption.IGNORE_CASE)
    }

    private fun capitalizeFirstLetter(text: String): String {
        val idx = text.indexOfFirst { it.isLetter() }
        if (idx < 0) return text
        val ch = text[idx]
        if (ch.isUpperCase()) return text
        return text.substring(0, idx) + ch.uppercaseChar() + text.substring(idx + 1)
    }
}
