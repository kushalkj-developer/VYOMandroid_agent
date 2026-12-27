package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.live.VoiceStylePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "JarvisTtsEngine"

/**
 * Pure utility that cleans markdown artifacts and extracts speakable sentence chunks
 * from streaming LLM output so TTS begins speaking with minimal latency.
 */
object SpeechTextChunker {
    private val MARKDOWN_SYMBOLS = Regex("[*_`~#]+")
    private val BULLET_PREFIX = Regex("(?m)^\\s*[-•+]\\s+")
    private val MULTI_SPACE = Regex("\\s+")

    fun cleanForSpeech(raw: String): String {
        val noA2ui = com.example.ui.a2ui.ZioA2uiSchema.sanitizeStreamingPreview(raw)
        return noA2ui
            .replace(BULLET_PREFIX, "")
            .replace(MARKDOWN_SYMBOLS, "")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    /**
     * Extracts complete sentences/clauses from [buffer] (mutating it in place) and
     * returns the list of clean speakable segments. Call [flushRemaining] after stream ends.
     */
    fun drainSpeakableChunks(buffer: StringBuilder): List<String> {
        val out = mutableListOf<String>()
        while (true) {
            val text = buffer.toString()
            val splitIdx = findSplitIndex(text)
            if (splitIdx <= 0) break
            val segment = cleanForSpeech(text.substring(0, splitIdx))
            var consumeEnd = splitIdx
            while (consumeEnd < text.length && text[consumeEnd].isWhitespace()) {
                consumeEnd++
            }
            buffer.delete(0, consumeEnd)
            if (segment.isNotEmpty()) {
                out.add(segment)
            }
        }
        return out
    }

    fun flushRemaining(buffer: StringBuilder): String? {
        if (buffer.isEmpty()) return null
        val cleaned = cleanForSpeech(buffer.toString())
        buffer.setLength(0)
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun findSplitIndex(text: String): Int {
        for (i in text.indices) {
            val ch = text[i]
            val nextIsBoundary = i + 1 >= text.length || text[i + 1].isWhitespace()
            if ((ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == ':') && nextIsBoundary && i >= 4) {
                return i + 1
            }
            if (ch == '\n' && i >= 2) {
                return i + 1
            }
            if (ch == ',' && i >= 22 && nextIsBoundary) {
                return i + 1
            }
        }
        return -1
    }
}

/**
 * Low-latency Android TextToSpeech wrapper supporting streaming sentence queues,
 * adjustable speech speed, voice style/accent presets, barge-in interruption, and orb pulse reactivity.
 */
class JarvisTtsEngine(
    context: Context,
    private val onQueueFinished: () -> Unit,
    private val onWordPulse: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ready = AtomicBoolean(false)
    private val destroyed = AtomicBoolean(false)
    private val turnEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    private val utteranceCounter = AtomicInteger(0)

    private val lock = Any()
    private val pendingBeforeReady = ArrayDeque<String>()
    private val activeUtteranceIds = LinkedHashSet<String>()
    private var streamCompletedForTurn = true
    private var speechRate = 1.08f
    private var voiceStyle = VoiceStylePreset.US_CRISP
    private var focusRequest: AudioFocusRequest? = null
    private var tts: TextToSpeech? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _ttsAvailable = MutableStateFlow(true)
    val ttsAvailable: StateFlow<Boolean> = _ttsAvailable.asStateFlow()

    init {
        try {
            tts = TextToSpeech(appContext) { status ->
                if (destroyed.get()) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine != null) {
                        try {
                            engine.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build(),
                            )
                        } catch (_: Exception) {
                            // Proceed with engine defaults if unsupported.
                        }
                        applyVoiceStyle(engine, voiceStyle)
                        engine.setSpeechRate(speechRate)
                        attachListener(engine)
                        ready.set(true)
                        _ttsAvailable.value = true
                        flushPendingBeforeReady()
                    }
                } else {
                    Log.w(TAG, "TextToSpeech init failed with status=$status")
                    _ttsAvailable.value = false
                    clearAndNotifyDoneIfNeeded()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TextToSpeech unavailable on this device", e)
            _ttsAvailable.value = false
        }
    }

    private fun attachListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
                onWordPulse()
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                onWordPulse()
            }

            override fun onDone(utteranceId: String?) {
                handleUtteranceComplete(utteranceId)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleUtteranceComplete(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.w(TAG, "TTS utterance error code=$errorCode for id=$utteranceId")
                handleUtteranceComplete(utteranceId)
            }
        })
    }

    private fun handleUtteranceComplete(utteranceId: String?) {
        val shouldNotify: Boolean
        val epochAtComplete: Long
        synchronized(lock) {
            if (utteranceId != null) {
                activeUtteranceIds.remove(utteranceId)
            }
            val nowEmpty = activeUtteranceIds.isEmpty() && pendingBeforeReady.isEmpty()
            if (nowEmpty) {
                _isSpeaking.value = false
            }
            epochAtComplete = turnEpoch.get()
            shouldNotify = nowEmpty && streamCompletedForTurn
        }
        if (shouldNotify) {
            abandonFocus()
            mainHandler.post {
                if (!destroyed.get() && epochAtComplete == turnEpoch.get()) {
                    onQueueFinished()
                }
            }
        }
    }

    fun isMediaVolumeMuted(): Boolean {
        val am = audioManager ?: return false
        return try {
            am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        } catch (_: Exception) {
            false
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        speechRate = clamped
        if (ready.get()) {
            try {
                tts?.setSpeechRate(clamped)
            } catch (_: Exception) {
                // Ignored if engine isn't bound yet.
            }
        }
    }

    fun setVoiceStyle(preset: VoiceStylePreset) {
        voiceStyle = preset
        if (customOfflinePitch == null) {
            customOfflinePitch = preset.pitch
        }
        val engine = tts
        if (ready.get() && engine != null) {
            applyVoiceStyle(engine, preset)
        }
    }

    private var selectedOfflineVoiceId: String? = null
    private var customOfflinePitch: Float? = null
    private var customOfflineSpeed: Float? = null
    private var volumeScale: Float = 1.0f

    fun getAvailableOfflineVoices(): List<OfflineVoiceInfo> {
        val engine = tts ?: return emptyList()
        return try {
            val voices = engine.voices ?: return emptyList()
            voices.map { v ->
                val features = v.features.orEmpty()
                val isInstalled = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features
                val label = GeminiVoiceCatalog.formatOfflineVoiceLabel(v.name, v.locale)
                val lower = v.name.lowercase(Locale.US)
                val gender = when {
                    lower.contains("female") || lower.contains("#f") || lower.contains("-f-") -> VoiceGender.FEMALE
                    lower.contains("male") || lower.contains("#m") || lower.contains("-m-") -> VoiceGender.MALE
                    else -> VoiceGender.NEUTRAL
                }
                OfflineVoiceInfo(
                    id = v.name,
                    label = label,
                    localeTag = v.locale.toLanguageTag(),
                    gender = gender,
                    isNetworkRequired = v.isNetworkConnectionRequired,
                    latency = v.latency,
                )
            }.sortedWith(compareBy({ it.isNetworkRequired }, { it.label }))
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setOfflineVoiceParams(voiceId: String?, pitch: Float, speed: Float, volume: Float = 1.0f) {
        selectedOfflineVoiceId = voiceId?.takeIf { it.isNotBlank() }
        customOfflinePitch = pitch.coerceIn(0.5f, 1.5f)
        customOfflineSpeed = speed.coerceIn(0.5f, 2.0f)
        volumeScale = volume.coerceIn(0.1f, 1.0f)
        val engine = tts
        if (ready.get() && engine != null) {
            applyCurrentVoiceAndPitch(engine)
        }
    }

    private fun applyVoiceStyle(engine: TextToSpeech, preset: VoiceStylePreset) {
        applyCurrentVoiceAndPitch(engine)
    }

    private fun applyCurrentVoiceAndPitch(engine: TextToSpeech) {
        try {
            val targetLocale = voiceStyle.toLocale()
            val langResult = engine.setLanguage(targetLocale)
            val resolvedLocale = if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                langResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                val fallbackResult = engine.setLanguage(Locale.US)
                if (fallbackResult == TextToSpeech.LANG_MISSING_DATA ||
                    fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    val sys = Locale.getDefault()
                    engine.language = sys
                    sys
                } else {
                    Locale.US
                }
            } else {
                targetLocale
            }

            val chosenVoice = selectedOfflineVoiceId?.let { id ->
                engine.voices?.firstOrNull { it.name == id }
            } ?: run {
                engine.voices
                    ?.filter { v ->
                        val features = v.features.orEmpty()
                        val installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features
                        installed &&
                            !v.isNetworkConnectionRequired &&
                            v.locale.language.equals(resolvedLocale.language, ignoreCase = true) &&
                            v.locale.country.equals(resolvedLocale.country, ignoreCase = true)
                    }
                    ?.minByOrNull { it.latency }
            }

            if (chosenVoice != null) {
                engine.voice = chosenVoice
            }
            val pitch = customOfflinePitch ?: voiceStyle.pitch
            val rate = customOfflineSpeed ?: speechRate
            engine.setPitch(pitch)
            engine.setSpeechRate(rate)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to apply voice style ${voiceStyle.name}", e)
        }
    }

    fun beginTurnStream() {
        synchronized(lock) {
            turnEpoch.incrementAndGet()
            streamCompletedForTurn = false
        }
    }

    fun markTurnStreamComplete() {
        val shouldNotify: Boolean
        val epochAtComplete: Long
        synchronized(lock) {
            streamCompletedForTurn = true
            val empty = activeUtteranceIds.isEmpty() && pendingBeforeReady.isEmpty()
            if (empty) {
                _isSpeaking.value = false
            }
            epochAtComplete = turnEpoch.get()
            shouldNotify = empty
        }
        if (shouldNotify) {
            mainHandler.post {
                if (!destroyed.get() && epochAtComplete == turnEpoch.get()) {
                    onQueueFinished()
                }
            }
        }
    }

    fun enqueueChunk(rawText: String, flushExisting: Boolean = false) {
        if (destroyed.get()) return
        val clean = SpeechTextChunker.cleanForSpeech(rawText)
        if (clean.isEmpty()) return

        if (!_ttsAvailable.value && !ready.get()) {
            // Device has no TTS engine; let caller proceed without hanging.
            return
        }

        val engine = tts
        if (!ready.get() || engine == null) {
            synchronized(lock) {
                if (flushExisting) {
                    pendingBeforeReady.clear()
                    activeUtteranceIds.clear()
                }
                pendingBeforeReady.addLast(clean)
            }
            _isSpeaking.value = true
            return
        }

        speakChunkInternal(engine, clean, flushExisting)
    }

    private fun flushPendingBeforeReady() {
        val engine = tts ?: return
        val queued = mutableListOf<String>()
        synchronized(lock) {
            while (pendingBeforeReady.isNotEmpty()) {
                queued.add(pendingBeforeReady.removeFirst())
            }
        }
        queued.forEachIndexed { index, text ->
            speakChunkInternal(engine, text, flushExisting = index == 0 && activeUtteranceIds.isEmpty())
        }
    }

    private fun speakChunkInternal(engine: TextToSpeech, text: String, flushExisting: Boolean) {
        requestFocus()
        val id = "jarvis_utt_${utteranceCounter.incrementAndGet()}"
        synchronized(lock) {
            if (flushExisting) {
                activeUtteranceIds.clear()
            }
            activeUtteranceIds.add(id)
            _isSpeaking.value = true
        }
        val mode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        try {
            val params = android.os.Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeScale.coerceIn(0.1f, 1.0f))
            }
            val result = engine.speak(text, mode, params, id)
            if (result == TextToSpeech.ERROR) {
                handleUtteranceComplete(id)
            }
        } catch (e: Exception) {
            Log.w(TAG, "TTS speak failed", e)
            handleUtteranceComplete(id)
        }
    }

    private fun requestFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        } catch (_: Exception) {
            // Ignored.
        }
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
            // Ignored.
        }
    }

    fun stop() {
        synchronized(lock) {
            turnEpoch.incrementAndGet()
            pendingBeforeReady.clear()
            activeUtteranceIds.clear()
            streamCompletedForTurn = true
            _isSpeaking.value = false
        }
        mainHandler.removeCallbacksAndMessages(null)
        abandonFocus()
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Ignored.
        }
    }

    private fun clearAndNotifyDoneIfNeeded() {
        val notify: Boolean
        val epochAtComplete: Long
        synchronized(lock) {
            pendingBeforeReady.clear()
            activeUtteranceIds.clear()
            _isSpeaking.value = false
            epochAtComplete = turnEpoch.get()
            notify = streamCompletedForTurn
        }
        if (notify) {
            mainHandler.post {
                if (!destroyed.get() && epochAtComplete == turnEpoch.get()) {
                    onQueueFinished()
                }
            }
        }
    }

    fun shutdown() {
        destroyed.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
            // Ignored.
        }
        tts = null
    }
}
