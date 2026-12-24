package com.example.live

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.voice.JarvisAssistantRepository
import com.example.voice.OnDeviceAiProvider
import com.example.system.RespectEtiquetteConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class InterpreterLanguage(
    val code: String,
    val displayName: String,
    val nativeLabel: String,
    val bcp47Tag: String,
    val ttsLocale: Locale,
)

enum class SpeakerSide {
    USER,
    PARTNER,
}

data class InterpreterTurn(
    val id: String = UUID.randomUUID().toString(),
    val speakerSide: SpeakerSide,
    val sourceLangName: String,
    val targetLangName: String,
    val originalText: String,
    val translatedText: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class LiveInterpreterState(
    val userLanguage: InterpreterLanguage = LiveInterpreterEngine.SUPPORTED_LANGUAGES[0],
    val partnerLanguage: InterpreterLanguage = LiveInterpreterEngine.SUPPORTED_LANGUAGES[1],
    val listeningSide: SpeakerSide? = null,
    val isTranslating: Boolean = false,
    val isSpeakingTts: Boolean = false,
    val liveSubtitleUser: String = "",
    val liveSubtitlePartner: String = "",
    val turns: List<InterpreterTurn> = emptyList(),
    val statusText: String = "Tap Speak on either side to translate live",
)

/**
 * Coordinates Two-Way Live Interpreter Mode: bilingual speech recognition ->
 * Gemini/offline translation respecting active VYOM etiquette -> spoken TTS
 * in the listener's target locale.
 */
class LiveInterpreterEngine(
    private val context: Context,
    private val assistantRepository: JarvisAssistantRepository,
    private val etiquetteProvider: () -> RespectEtiquetteConfig,
    private val isOnlineProvider: () -> Boolean,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeningAllowed = AtomicBoolean(false)
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var translationJob: Job? = null

    private val _state = MutableStateFlow(LiveInterpreterState())
    val state: StateFlow<LiveInterpreterState> = _state.asStateFlow()

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                _state.update { it.copy(isSpeakingTts = true) }
                            }

                            override fun onDone(utteranceId: String?) {
                                _state.update { it.copy(isSpeakingTts = false) }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                _state.update { it.copy(isSpeakingTts = false) }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                _state.update { it.copy(isSpeakingTts = false) }
                            }
                        },
                    )
                }
            }
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    fun configureLanguages(userQuery: String?, partnerQuery: String?) {
        val u = userQuery?.let { findLanguage(it) }
        val p = partnerQuery?.let { findLanguage(it) }
        _state.update { cur ->
            val nextUser = u ?: cur.userLanguage
            val nextPartner = p ?: cur.partnerLanguage
            cur.copy(
                userLanguage = nextUser,
                partnerLanguage = nextPartner,
                statusText = "${nextUser.displayName} <-> ${nextPartner.displayName} ready",
            )
        }
    }

    fun setUserLanguage(lang: InterpreterLanguage) {
        _state.update {
            it.copy(
                userLanguage = lang,
                statusText = "${lang.displayName} <-> ${it.partnerLanguage.displayName} ready",
            )
        }
    }

    fun setPartnerLanguage(lang: InterpreterLanguage) {
        _state.update {
            it.copy(
                partnerLanguage = lang,
                statusText = "${it.userLanguage.displayName} <-> ${lang.displayName} ready",
            )
        }
    }

    fun swapLanguages() {
        _state.update { cur ->
            cur.copy(
                userLanguage = cur.partnerLanguage,
                partnerLanguage = cur.userLanguage,
                statusText = "Swapped: ${cur.partnerLanguage.displayName} <-> ${cur.userLanguage.displayName}",
            )
        }
    }

    fun startListening(side: SpeakerSide) {
        stopListeningOnly()
        listeningAllowed.set(true)
        val cur = _state.value
        val sourceLang = if (side == SpeakerSide.USER) cur.userLanguage else cur.partnerLanguage
        val targetLang = if (side == SpeakerSide.USER) cur.partnerLanguage else cur.userLanguage

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listeningAllowed.set(false)
            _state.update {
                it.copy(statusText = "Speech recognition unavailable; use text input below.")
            }
            return
        }

        _state.update {
            it.copy(
                listeningSide = side,
                statusText = "Listening (${sourceLang.displayName})...",
                liveSubtitleUser = if (side == SpeakerSide.USER) "Listening..." else it.liveSubtitleUser,
                liveSubtitlePartner = if (side == SpeakerSide.PARTNER) "Listening..." else it.liveSubtitlePartner,
            )
        }

        try {
            if (!listeningAllowed.get()) return
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        _state.update { it.copy(listeningSide = null) }
                    }

                    override fun onError(error: Int) {
                        _state.update {
                            it.copy(
                                listeningSide = null,
                                statusText = "Tap Speak to try again (${sourceLang.displayName})",
                            )
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty()) {
                            _state.update {
                                if (side == SpeakerSide.USER) {
                                    it.copy(liveSubtitleUser = partial)
                                } else {
                                    it.copy(liveSubtitlePartner = partial)
                                }
                            }
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        _state.update { it.copy(listeningSide = null) }
                        if (text.isNotEmpty()) {
                            translateAndSpeak(side, text, sourceLang, targetLang)
                        } else {
                            _state.update { it.copy(statusText = "No speech detected.") }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                },
            )

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, sourceLang.bcp47Tag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    listeningSide = null,
                    statusText = "Microphone error: ${e.message ?: "unavailable"}",
                )
            }
        }
    }

    fun submitTextUtterance(side: SpeakerSide, rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val cur = _state.value
        val sourceLang = if (side == SpeakerSide.USER) cur.userLanguage else cur.partnerLanguage
        val targetLang = if (side == SpeakerSide.USER) cur.partnerLanguage else cur.userLanguage
        translateAndSpeak(side, clean, sourceLang, targetLang)
    }

    fun stopListeningOnly() {
        listeningAllowed.set(false)
        mainHandler.removeCallbacksAndMessages(null)
        val rec = speechRecognizer
        speechRecognizer = null
        if (rec != null) {
            val destroyAction = {
                try {
                    rec.cancel()
                } catch (_: Exception) {
                }
                try {
                    rec.destroy()
                } catch (_: Exception) {
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                destroyAction()
            } else {
                mainHandler.post(destroyAction)
            }
        }
        _state.update { it.copy(listeningSide = null) }
    }

    private fun translateAndSpeak(
        side: SpeakerSide,
        originalText: String,
        sourceLang: InterpreterLanguage,
        targetLang: InterpreterLanguage,
    ) {
        translationJob?.cancel()
        translationJob = scope.launch {
            _state.update {
                it.copy(
                    isTranslating = true,
                    statusText = "Translating ${sourceLang.displayName} -> ${targetLang.displayName}...",
                    liveSubtitleUser = if (side == SpeakerSide.USER) originalText else it.liveSubtitleUser,
                    liveSubtitlePartner = if (side == SpeakerSide.PARTNER) originalText else it.liveSubtitlePartner,
                )
            }

            val etiquette = etiquetteProvider()
            val translated = if (isOnlineProvider()) {
                val prompt = buildString {
                    append("Translate this spoken phrase strictly from ${sourceLang.displayName} into ${targetLang.displayName}. ")
                    append("Preserve respectful tone (${etiquette.respectLevel.label}). ")
                    append("Return ONLY the translated sentence with zero quotes or explanation:\n")
                    append(originalText)
                }
                val viaCloud = try {
                    assistantRepository.draftAutoReply(prompt)?.trim()
                } catch (_: Exception) {
                    null
                }
                viaCloud?.takeIf { it.isNotEmpty() }
                    ?: OnDeviceAiProvider.translateOfflineFallback(
                        context = context,
                        text = originalText,
                        sourceLanguage = sourceLang.displayName,
                        targetLanguage = targetLang.displayName,
                    )
            } else {
                OnDeviceAiProvider.translateOfflineFallback(
                    context = context,
                    text = originalText,
                    sourceLanguage = sourceLang.displayName,
                    targetLanguage = targetLang.displayName,
                )
            }

            val turn = InterpreterTurn(
                speakerSide = side,
                sourceLangName = sourceLang.displayName,
                targetLangName = targetLang.displayName,
                originalText = originalText,
                translatedText = translated,
            )

            _state.update { cur ->
                cur.copy(
                    isTranslating = false,
                    turns = (cur.turns + turn).takeLast(40),
                    liveSubtitleUser = if (side == SpeakerSide.PARTNER) translated else originalText,
                    liveSubtitlePartner = if (side == SpeakerSide.USER) translated else originalText,
                    statusText = "${targetLang.displayName}: $translated",
                )
            }

            speakInLocale(translated, targetLang.ttsLocale)
        }
    }

    private fun speakInLocale(text: String, locale: Locale) {
        val engine = tts ?: return
        if (!ttsReady || text.isBlank()) return
        try {
            engine.language = locale
            _state.update { it.copy(isSpeakingTts = true) }
            val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "zio_interp_${System.currentTimeMillis()}")
            if (result != TextToSpeech.SUCCESS) {
                _state.update { it.copy(isSpeakingTts = false) }
            }
        } catch (_: Exception) {
            _state.update { it.copy(isSpeakingTts = false) }
        }
    }

    fun clearTranscript() {
        _state.update {
            it.copy(
                turns = emptyList(),
                liveSubtitleUser = "",
                liveSubtitlePartner = "",
                statusText = "Transcript cleared",
            )
        }
    }

    fun buildExportTranscriptText(): String {
        val cur = _state.value
        if (cur.turns.isEmpty()) return "VYOM Live Interpreter Transcript (empty)"
        return buildString {
            appendLine("VYOM Live Interpreter Transcript")
            appendLine("Languages: ${cur.userLanguage.displayName} <-> ${cur.partnerLanguage.displayName}")
            appendLine("---")
            cur.turns.forEach { t ->
                val who = if (t.speakerSide == SpeakerSide.USER) "User" else "Partner"
                appendLine("[$who · ${t.sourceLangName}]: ${t.originalText}")
                appendLine("[-> ${t.targetLangName}]: ${t.translatedText}")
                appendLine()
            }
        }
    }

    fun release() {
        stopListeningOnly()
        translationJob?.cancel()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        scope.cancel()
    }

    companion object {
        val SUPPORTED_LANGUAGES: List<InterpreterLanguage> = listOf(
            InterpreterLanguage("en", "English", "English", "en-US", Locale.US),
            InterpreterLanguage("hi", "Hindi", "हिन्दी", "hi-IN", Locale("hi", "IN")),
            InterpreterLanguage("kn", "Kannada", "ಕನ್ನಡ", "kn-IN", Locale("kn", "IN")),
            InterpreterLanguage("ta", "Tamil", "தமிழ்", "ta-IN", Locale("ta", "IN")),
            InterpreterLanguage("te", "Telugu", "తెలుగు", "te-IN", Locale("te", "IN")),
            InterpreterLanguage("es", "Spanish", "Español", "es-ES", Locale("es", "ES")),
            InterpreterLanguage("fr", "French", "Français", "fr-FR", Locale.FRENCH),
            InterpreterLanguage("de", "German", "Deutsch", "de-DE", Locale.GERMAN),
            InterpreterLanguage("ja", "Japanese", "日本語", "ja-JP", Locale.JAPANESE),
            InterpreterLanguage("ar", "Arabic", "العربية", "ar-SA", Locale("ar", "SA")),
        )

        fun findLanguage(query: String): InterpreterLanguage? {
            val q = query.trim().lowercase(Locale.US)
            if (q.isEmpty()) return null
            return SUPPORTED_LANGUAGES.firstOrNull {
                it.displayName.lowercase(Locale.US) == q ||
                    it.code == q ||
                    it.nativeLabel.lowercase(Locale.US) == q ||
                    it.displayName.lowercase(Locale.US).contains(q)
            }
        }
    }
}
