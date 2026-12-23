package com.example.voice

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min

enum class IdleAutoOffOption(val seconds: Int, val label: String) {
    SEC_15(15, "15 sec"),
    SEC_30(30, "30 sec"),
    SEC_60(60, "60 sec"),
    MANUAL(0, "Manual Only");

    companion object {
        fun fromSeconds(seconds: Int): IdleAutoOffOption {
            return entries.firstOrNull { it.seconds == seconds } ?: SEC_30
        }
    }
}

data class CustomSwitchOffWord(
    val id: String = UUID.randomUUID().toString(),
    val phrase: String,
    val enabled: Boolean = true,
)

object SwitchOffWordContract {
    const val KEY_CUSTOM_SWITCH_OFF_JSON = "voice_custom_switch_off_words_json"
    const val KEY_DISABLED_DEFAULT_SWITCH_OFF = "voice_disabled_default_switch_off_set"
    const val KEY_IDLE_AUTO_OFF_SECONDS = "voice_idle_auto_off_seconds"
    const val KEY_SPEAK_SIGN_OFF = "voice_speak_switch_off_sign_off"
    const val EXTRA_ASSIST_TRIGGERED = "com.example.voice.EXTRA_ASSIST_TRIGGERED"

    val DEFAULT_PHRASES: List<String> = listOf(
        "Power off",
        "Switch off",
        "Sleep VYOM",
        "Go to sleep",
        "Goodbye VYOM",
        "Stop listening",
        "Standby",
    )
}

/**
 * Case-insensitive and fuzzy matcher for Switch-Off Words so minor ASR slips
 * (e.g. "sleep viom", "power of", "go to slep") still cleanly power down the mic.
 */
object SwitchOffWordMatcher {
    private val NON_ALNUM_SPACE = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE = Regex("\\s+")

    fun sanitizePhrase(raw: String): String {
        return raw.trim().replace(MULTI_SPACE, " ")
    }

    fun normalize(text: String): String {
        return text
            .lowercase(Locale.US)
            .replace(NON_ALNUM_SPACE, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun matches(transcript: String, switchOffPhrase: String): Boolean {
        val target = normalize(switchOffPhrase)
        if (target.isEmpty()) return false

        val normalized = normalize(transcript)
        if (normalized.isEmpty()) return false

        // Exact match
        if (normalized == target) return true

        // Whole-phrase boundary match (e.g. "okay power off now")
        if (" $normalized ".contains(" $target ")) return true

        // Compact match (e.g. "switch off" vs "switchoff")
        val compactTarget = target.replace(" ", "")
        val compactText = normalized.replace(" ", "")
        if (compactTarget.length >= 5 && compactText == compactTarget) return true

        // Common phonetic alias: ASR often transcribes "VYOM" as "viom", "vyoom", or "biyom"
        val phoneticNormalized = normalized.replace(Regex("\\b(?:viom|vyoom|biyom|vyome)\\b"), "vyom")
        if (phoneticNormalized == target || " $phoneticNormalized ".contains(" $target ")) return true

        // Fuzzy edit-distance match against full utterance when lengths are comparable
        if (target.length >= 5 && abs(phoneticNormalized.length - target.length) <= 2) {
            val dist = levenshtein(phoneticNormalized, target)
            val maxAllowed = if (target.length >= 10) 2 else 1
            if (dist <= maxAllowed) return true
        }

        // Check sliding word window for short fuzzy embeds
        val targetWords = target.split(' ')
        val inputWords = phoneticNormalized.split(' ')
        if (targetWords.size <= inputWords.size && target.length >= 6) {
            val maxAllowed = if (target.length >= 10) 2 else 1
            for (i in 0..(inputWords.size - targetWords.size)) {
                val window = inputWords.subList(i, i + targetWords.size).joinToString(" ")
                if (abs(window.length - target.length) <= maxAllowed && levenshtein(window, target) <= maxAllowed) {
                    return true
                }
            }
        }

        return false
    }

    fun findMatchingSwitchOffWord(
        transcript: String,
        disabledDefaults: Set<String> = emptySet(),
        customWords: List<CustomSwitchOffWord> = emptyList(),
    ): String? {
        if (transcript.isBlank()) return null

        val disabledNormalized = disabledDefaults.map { normalize(it) }.toSet()
        for (phrase in SwitchOffWordContract.DEFAULT_PHRASES) {
            if (normalize(phrase) in disabledNormalized) continue
            if (matches(transcript, phrase)) return phrase
        }
        for (custom in customWords) {
            if (!custom.enabled) continue
            if (matches(transcript, custom.phrase)) return custom.phrase
        }
        return null
    }

    fun encodeCustomWords(words: List<CustomSwitchOffWord>): String {
        val arr = JSONArray()
        words.forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("phrase", w.phrase)
                    .put("enabled", w.enabled),
            )
        }
        return arr.toString()
    }

    fun decodeCustomWords(raw: String?): List<CustomSwitchOffWord> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val phrase = sanitizePhrase(obj.optString("phrase", ""))
                    if (phrase.isEmpty()) continue
                    add(
                        CustomSwitchOffWord(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            phrase = phrase,
                            enabled = obj.optBoolean("enabled", true),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost,
                )
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }
}
