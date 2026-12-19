package com.example.voice

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Locale

object WakeWordContract {
    const val PREFS_NAME = "jarvis_voice_prefs"
    const val KEY_WAKE_ENABLED = "wake_word_enabled"
    const val KEY_WAKE_PHRASE = "wake_word_phrase"
    const val DEFAULT_WAKE_PHRASE = "Hey ZIO"

    const val EXTRA_WAKE_TRIGGERED = "com.example.voice.EXTRA_WAKE_TRIGGERED"
    const val EXTRA_WAKE_PHRASE = "com.example.voice.EXTRA_WAKE_PHRASE"
    const val EXTRA_WAKE_QUERY = "com.example.voice.EXTRA_WAKE_QUERY"

    val PRESETS = listOf("Hey ZIO", "ZIO", "Hey Operator")
}

data class WakeTriggerEvent(
    val phrase: String,
    val followUpQuery: String = "",
)

/**
 * In-process event bus so WakeWordService immediately notifies MainActivity / ViewModel
 * if the app is already alive in memory, avoiding duplicate activity restarts.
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
 * Normalizes ASR transcripts and detects custom wake phrases reliably
 * across capitalization, punctuation, and minor spacing differences.
 */
object WakeWordMatcher {
    private val NON_ALNUM_SPACE = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE = Regex("\\s+")

    private val EXIT_PHRASES = setOf(
        "stop",
        "stop listening",
        "cancel",
        "goodbye",
        "goodbye zio",
        "bye zio",
        "goodbye jarvis",
        "bye jarvis",
        "go to standby",
        "standby",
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
        return normalized in EXIT_PHRASES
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
