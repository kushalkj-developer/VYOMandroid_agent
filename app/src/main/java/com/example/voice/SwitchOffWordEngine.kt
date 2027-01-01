package com.example.voice

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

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
 * Strict full-phrase matcher for Auto-Off / Switch-Off Words.
 * Prevents accidental shutdown during normal conversation or when only half a phrase is spoken:
 * - Never matches partial/half phrases (e.g. "band ho ja" never matches "Vyom band ho ja").
 * - Never triggers inside long normal sentences (e.g. "I will go to sleep at 11" does not trigger "Go to sleep").
 */
object SwitchOffWordMatcher {
    private val NON_ALNUM_SPACE = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE = Regex("\\s+")
    private val EDGE_FILLERS = setOf("ok", "okay", "hey", "please", "now", "vyom", "jarvis")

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

        // 1. Exact full utterance match
        if (normalized == target) return true

        val targetWords = target.split(' ').filter { it.isNotEmpty() }
        val inputWords = normalized.split(' ').filter { it.isNotEmpty() }

        // Require all words of the target phrase — never a subset / half phrase
        if (inputWords.size < targetWords.size) return false

        // Single-word target (e.g., "Standby"): must be the exact standalone word (never embedded in a sentence)
        if (targetWords.size == 1) {
            return normalized == target
        }

        // Multi-word target: allow exact ordered sequence, with at most 1 politeness/filler word at start OR end
        if (inputWords.size == targetWords.size) {
            return inputWords == targetWords
        }
        if (inputWords.size == targetWords.size + 1) {
            val startsWithTarget = inputWords.subList(0, targetWords.size) == targetWords &&
                inputWords.last() in EDGE_FILLERS
            val endsWithTarget = inputWords.subList(1, inputWords.size) == targetWords &&
                inputWords.first() in EDGE_FILLERS
            return startsWithTarget || endsWithTarget
        }

        return false
    }

    fun findMatchingSwitchOffWord(
        transcript: String,
        disabledDefaults: Set<String> = emptySet(),
        customWords: List<CustomSwitchOffWord> = emptyList(),
        primaryAutoOffPhrase: String = "",
    ): String? {
        if (transcript.isBlank()) return null

        val cleanPrimary = sanitizePhrase(primaryAutoOffPhrase)
        if (cleanPrimary.isNotEmpty() && matches(transcript, cleanPrimary)) {
            return cleanPrimary
        }

        for (custom in customWords) {
            if (!custom.enabled) continue
            if (matches(transcript, custom.phrase)) return custom.phrase
        }

        val disabledNormalized = disabledDefaults.map { normalize(it) }.toSet()
        for (phrase in SwitchOffWordContract.DEFAULT_PHRASES) {
            if (normalize(phrase) in disabledNormalized) continue
            if (matches(transcript, phrase)) return phrase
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
}
