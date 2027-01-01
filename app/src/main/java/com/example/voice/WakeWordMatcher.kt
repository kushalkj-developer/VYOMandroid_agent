package com.example.voice

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Locale

enum class WakeWordSensitivity(
    val label: String,
    val keywordsScore: Float,
    val keywordsThreshold: Float,
) {
    LOW("Low (Strict)", keywordsScore = 1.0f, keywordsThreshold = 0.40f),
    MEDIUM("Medium (Balanced)", keywordsScore = 1.5f, keywordsThreshold = 0.25f),
    HIGH("High (Sensitive)", keywordsScore = 2.0f, keywordsThreshold = 0.15f);

    companion object {
        fun fromName(raw: String?): WakeWordSensitivity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

enum class AfterAutoOffAction(val label: String, val subtitle: String) {
    RESUME_WAKE_WORD(
        label = "Resume Wake Word",
        subtitle = "Go back to Sherpa Stage-1 standby listening for your wake phrase",
    ),
    FULL_OFF(
        label = "Turn Completely OFF",
        subtitle = "Shut down Live Assistant and Wake Word — zero mic active",
    );

    companion object {
        fun fromName(raw: String?): AfterAutoOffAction =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RESUME_WAKE_WORD
    }
}

enum class WakeWordStandbyPolicy(val label: String) {
    SCREEN_ON_ONLY("Screen On Only"),
    SCREEN_ON_OR_CHARGING("Screen On + Charging");

    companion object {
        fun fromName(raw: String?): WakeWordStandbyPolicy =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SCREEN_ON_ONLY
    }
}

object WakeWordContract {
    const val PREFS_NAME = "jarvis_voice_prefs"
    const val KEY_WAKE_ENABLED = "wake_word_enabled"
    const val KEY_WAKE_PHRASE = "wake_word_phrase"
    const val KEY_WAKE_SENSITIVITY = "wake_word_sensitivity"
    const val KEY_AFTER_AUTO_OFF = "wake_word_after_auto_off"
    const val KEY_WAKE_STANDBY_POLICY = "wake_word_standby_policy"
    const val KEY_AUTO_OFF_PRIMARY_PHRASE = "auto_off_primary_phrase"

    const val DEFAULT_WAKE_PHRASE = "Hey Vyom"
    const val DEFAULT_AUTO_OFF_PHRASE = "Vyom band ho ja"

    const val EXTRA_WAKE_TRIGGERED = "com.example.voice.EXTRA_WAKE_TRIGGERED"
    const val EXTRA_WAKE_PHRASE = "com.example.voice.EXTRA_WAKE_PHRASE"
    const val EXTRA_WAKE_QUERY = "com.example.voice.EXTRA_WAKE_QUERY"

    val PRESETS = listOf("Hey Vyom", "Hey Jarvis", "Go VYOM")
}

data class WakeTriggerEvent(
    val phrase: String,
    val followUpQuery: String = "",
)

/**
 * In-process event bus used for manual / OS-assist / Sherpa wake trigger handoff.
 */
object WakeWordBus {
    private val _wakeEvents = MutableSharedFlow<WakeTriggerEvent>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<WakeTriggerEvent> = _wakeEvents.asSharedFlow()

    @Volatile
    var isActiveListeningInApp: Boolean = false

    fun emitWakeTriggered(phrase: String, followUpQuery: String = "") {
        _wakeEvents.tryEmit(WakeTriggerEvent(phrase = phrase, followUpQuery = followUpQuery))
    }
}

/**
 * Normalizes phrases and delegates exit/switch-off detection to strict [SwitchOffWordMatcher].
 */
object WakeWordMatcher {
    private val NON_ALNUM_SPACE = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE = Regex("\\s+")

    private val EXTRA_EXIT_PHRASES = setOf(
        "goodbye",
        "bye vyom",
        "goodbye jarvis",
        "bye jarvis",
        "go to standby",
        "that s all",
        "thats all",
    )

    fun sanitizePhraseInput(raw: String): String {
        return raw.trim().replace(MULTI_SPACE, " ")
    }

    fun normalizeForMatch(text: String): String {
        return text
            .lowercase(Locale.US)
            .replace(NON_ALNUM_SPACE, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun matches(transcript: String, wakePhrase: String): Boolean {
        val target = normalizeForMatch(wakePhrase)
        if (target.isEmpty()) return false

        val normalized = normalizeForMatch(transcript)
        if (normalized.isEmpty()) return false

        if (normalized == target) return true
        val paddedText = " $normalized "
        val paddedTarget = " $target "
        if (paddedText.contains(paddedTarget)) return true

        val compactTarget = target.replace(" ", "")
        val compactText = normalized.replace(" ", "")
        if (compactTarget.length >= 4 && compactText.contains(compactTarget)) return true

        return false
    }

    fun isExitCommand(transcript: String): Boolean {
        val normalized = normalizeForMatch(transcript)
        if (normalized in EXTRA_EXIT_PHRASES) return true
        return SwitchOffWordMatcher.findMatchingSwitchOffWord(transcript) != null
    }

    /** Strips the leading/matched wake phrase so follow-up words stay clean in the transcript. */
    fun stripWakePhrase(transcript: String, wakePhrase: String): String {
        val target = normalizeForMatch(wakePhrase)
        if (target.isEmpty()) return transcript.trim()
        val words = target.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return transcript.trim()
        val pattern = words.joinToString("[\\s,.;:!?-]*") { Regex.escape(it) }
        val regex = Regex("(?i)\\b$pattern\\b[\\s,.;:!?-]*")
        return regex.replaceFirst(transcript, "").trim()
    }
}
