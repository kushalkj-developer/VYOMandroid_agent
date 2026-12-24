package com.example.voice

import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Pure policy helpers governing VYOM's continuous hands-free live voice loop:
 * - Exponential backoff for transient SpeechRecognizer errors (never silently dies)
 * - Watchdog stall detection when Live Mode is ON but the mic stopped listening
 * - Instant barge-in phrase recognition while TTS is speaking
 */
object LiveVoiceRecoveryPolicy {

    const val WATCHDOG_INTERVAL_MS = 1_500L
    const val WATCHDOG_STALL_THRESHOLD_MS = 2_800L
    const val MAX_TRANSIENT_RETRIES_BEFORE_RECREATE = 4

    private val BARGE_IN_STOP_PHRASES = setOf(
        "stop",
        "wait",
        "hold on",
        "quiet",
        "silence",
        "enough",
        "be quiet",
        "pause",
        "shut up",
        "okay stop",
        "hey stop",
        "cancel",
        "never mind",
        "nevermind",
    )

    fun isTransientRecoverableError(errorCode: Int): Boolean {
        return when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            11, // ERROR_SERVER_DISCONNECTED
            -> true
            else -> false
        }
    }

    fun isHardUnavailableError(errorCode: Int): Boolean {
        return when (errorCode) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            SpeechRecognizer.ERROR_AUDIO,
            12, // ERROR_LANGUAGE_NOT_SUPPORTED
            13, // ERROR_LANGUAGE_UNAVAILABLE
            14, // ERROR_CANNOT_CHECK_SUPPORT
            -> true
            else -> false
        }
    }

    fun computeRestartDelayMs(errorCode: Int, consecutiveErrors: Int): Long {
        val attempt = consecutiveErrors.coerceIn(1, 6)
        return when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            -> 90L
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> (180L * attempt).coerceAtMost(900L)
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            11,
            -> (250L * (1 shl (attempt - 1).coerceAtMost(3))).coerceAtMost(2_000L)
            else -> (160L * attempt).coerceAtMost(1_200L)
        }
    }

    fun shouldWatchdogRearm(
        liveActive: Boolean,
        micAllowed: Boolean,
        simulating: Boolean,
        micMuted: Boolean,
        paused: Boolean,
        thinkingNow: Boolean,
        speakingNow: Boolean,
        isRecognizerActive: Boolean,
        msSinceLastActivity: Long,
    ): Boolean {
        if (!liveActive || !micAllowed || simulating || micMuted || paused) return false
        if (thinkingNow || speakingNow) return false
        if (isRecognizerActive && msSinceLastActivity < WATCHDOG_STALL_THRESHOLD_MS) return false
        return msSinceLastActivity >= WATCHDOG_STALL_THRESHOLD_MS
    }

    fun shouldForceClearStuckTurnFlags(
        thinkingNow: Boolean,
        speakingNow: Boolean,
        msSinceTurnStarted: Long,
        msSinceTtsPulse: Long,
        maxThinkingMs: Long = 35_000L,
        maxSilentTtsMs: Long = 10_000L,
    ): Boolean {
        if (thinkingNow && msSinceTurnStarted >= maxThinkingMs) return true
        if (speakingNow && msSinceTtsPulse >= maxSilentTtsMs) return true
        return false
    }

    fun isBargeInStopPhrase(utterance: String): Boolean {
        val norm = utterance.lowercase(Locale.US)
            .replace(Regex("""[^\w\s']"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (norm.isEmpty()) return false
        return norm in BARGE_IN_STOP_PHRASES ||
            norm.startsWith("vyom stop") ||
            norm.startsWith("jarvis stop") ||
            norm.startsWith("stop ") && norm.length <= 18
    }
}
