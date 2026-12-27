package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Build
import android.util.Log
import com.example.live.VoiceStylePreset
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min
import kotlin.math.sqrt

private const val TAG = "JarvisNeuralTts"
private const val TTS_REQUEST_TIMEOUT_MS = 7_500L
private const val DEFAULT_PCM_RATE_HZ = 24_000

/**
 * Pure audio helpers exposed for unit testing.
 */
object NeuralAudioCodec {
    private val RATE_REGEX = Regex("""rate=(\d+)""", RegexOption.IGNORE_CASE)

    fun parseSampleRate(mimeType: String?): Int {
        if (mimeType.isNullOrBlank()) return DEFAULT_PCM_RATE_HZ
        val parsed = RATE_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return if (parsed != null && parsed in 8_000..48_000) parsed else DEFAULT_PCM_RATE_HZ
    }

    /**
     * Strips a RIFF/WAV container header if present so AudioTrack receives raw 16-bit PCM.
     */
    fun extractPcm16(bytes: ByteArray, mimeType: String?): ByteArray {
        val isWavHeader = bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        if (!isWavHeader && mimeType?.contains("wav", ignoreCase = true) != true) {
            return bytes
        }
        // Scan for "data" subchunk safely instead of blindly assuming 44 bytes.
        var idx = 12
        while (idx + 8 <= bytes.size) {
            val isData = bytes[idx] == 'd'.code.toByte() &&
                bytes[idx + 1] == 'a'.code.toByte() &&
                bytes[idx + 2] == 't'.code.toByte() &&
                bytes[idx + 3] == 'a'.code.toByte()
            val subchunkSize = ByteBuffer.wrap(bytes, idx + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (isData) {
                val start = idx + 8
                val end = if (subchunkSize > 0 && start + subchunkSize <= bytes.size) {
                    start + subchunkSize
                } else {
                    bytes.size
                }
                return bytes.copyOfRange(start, end)
            }
            if (subchunkSize <= 0 || idx + 8 + subchunkSize > bytes.size) break
            idx += 8 + subchunkSize
        }
        return if (bytes.size > 44) bytes.copyOfRange(44, bytes.size) else bytes
    }

    fun voiceNameForStyle(preset: VoiceStylePreset): String = preset.geminiVoiceName

    fun computeRmsLevel(pcm16: ByteArray, offset: Int, length: Int): Float {
        if (length < 2) return 0f
        var sum = 0.0
        var samples = 0
        var i = offset
        val limit = (offset + length) - 1
        while (i < limit) {
            val lo = pcm16[i].toInt() and 0xFF
            val hi = pcm16[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sum += norm * norm
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sum / samples)
        return min(100.0, rms * 260.0).toFloat()
    }
}

/**
 * Natural cloud TTS powered by the user's selected [ModelWorkSlot.AUDIO] model.
 * Synthesizes 24kHz PCM speech, plays via AudioTrack with explicit USAGE_MEDIA + transient audio
 * focus, and delegates cleanly to [onFallbackSpeak] (device TTS) if no Audio slot model is
 * assigned/available in the API list or if synthesis fails.
 */
class JarvisNeuralTtsClient(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onQueueFinished: () -> Unit,
    private val onFallbackSpeak: (String) -> Unit,
    private val customApiKeyProvider: () -> String? = { null },
    private val engineModeProvider: () -> ApiEngineMode = { ApiEngineMode.AUTO_PREFER_KEY },
    private val audioSlotPlanProvider: () -> SlotExecutionPlan? = { null },
) {
    private data class QueuedSentence(val text: String, val epoch: Int)

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var cachedStyle: VoiceStylePreset? = null
    private var cachedModel: GenerativeModel? = null
    private var voiceStyle: VoiceStylePreset = VoiceStylePreset.US_CRISP

    @Volatile
    private var speechRate: Float = 1.05f

    private val epochCounter = AtomicInteger(0)
    private val streamComplete = AtomicBoolean(true)
    private val queue = Channel<QueuedSentence>(Channel.UNLIMITED)
    private val activeTrack = AtomicReference<AudioTrack?>(null)
    private var currentSynthesisJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var workerJob: Job? = null

    init {
        startWorker()
    }

    private fun startWorker() {
        workerJob = scope.launch {
            for (item in queue) {
                if (item.epoch != epochCounter.get()) continue
                try {
                    val spoke = coroutineScope {
                        val job = launch {
                            val ok = synthesizeAndPlay(item)
                            if (!ok && item.epoch == epochCounter.get()) {
                                onFallbackSpeak(item.text)
                            }
                        }
                        currentSynthesisJob = job
                        try {
                            job.join()
                            true
                        } finally {
                            if (currentSynthesisJob === job) {
                                currentSynthesisJob = null
                            }
                        }
                    }
                    if (!spoke && item.epoch == epochCounter.get()) {
                        onFallbackSpeak(item.text)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Gemini Neural TTS unavailable; falling back to device TTS", e)
                    if (item.epoch == epochCounter.get()) {
                        onFallbackSpeak(item.text)
                    }
                } finally {
                    if (item.epoch == epochCounter.get() && queue.isEmpty && streamComplete.get()) {
                        releaseAudioFocus()
                        onSpeakingChanged(false)
                        onAudioLevel(0f)
                        if (turnActive.compareAndSet(true, false)) {
                            onQueueFinished()
                        }
                    }
                }
            }
        }
    }

    private var customVoiceName: String? = null
    private var cachedModelName: String? = null

    @OptIn(PublicPreviewAPI::class)
    private fun modelFor(preset: VoiceStylePreset, modelName: String): GenerativeModel {
        val existing = cachedModel
        val currentVoice = customVoiceName ?: NeuralAudioCodec.voiceNameForStyle(preset)
        if (cachedStyle == preset && existing != null && cachedVoiceName == currentVoice && cachedModelName == modelName) {
            return existing
        }
        val model = Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(voice = Voice(currentVoice))
            },
        )
        cachedStyle = preset
        cachedVoiceName = currentVoice
        cachedModelName = modelName
        cachedModel = model
        return model
    }

    private var cachedVoiceName: String? = null

    fun setVoiceName(name: String?) {
        val clean = name?.trim()?.takeIf { it.isNotBlank() }
        if (customVoiceName != clean) {
            customVoiceName = clean
            cachedModel = null
            cachedStyle = null
        }
    }

    fun setVoiceStyle(preset: VoiceStylePreset) {
        voiceStyle = preset
        customVoiceName = preset.geminiVoiceName
        cachedModel = null
        cachedStyle = null
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.75f, 1.5f)
    }

    private val turnActive = AtomicBoolean(false)

    fun beginTurnStream() {
        turnActive.set(true)
        streamComplete.set(false)
    }

    fun enqueue(rawText: String, flushExisting: Boolean = false) {
        val clean = SpeechTextChunker.cleanForSpeech(rawText)
        if (clean.isEmpty()) return
        if (flushExisting) {
            stopInternal(resetStreamFlag = false)
        }
        turnActive.set(true)
        onSpeakingChanged(true)
        queue.trySend(QueuedSentence(clean, epochCounter.get()))
    }

    fun markTurnStreamComplete() {
        streamComplete.set(true)
        if (queue.isEmpty && activeTrack.get() == null && currentSynthesisJob == null) {
            releaseAudioFocus()
            onSpeakingChanged(false)
            onAudioLevel(0f)
            if (turnActive.compareAndSet(true, false)) {
                onQueueFinished()
            }
        }
    }

    fun stop() {
        stopInternal(resetStreamFlag = true)
    }

    private fun stopInternal(resetStreamFlag: Boolean) {
        epochCounter.incrementAndGet()
        if (resetStreamFlag) {
            turnActive.set(false)
            streamComplete.set(true)
        }
        while (queue.tryReceive().isSuccess) {
            // Drain stale sentences.
        }
        currentSynthesisJob?.cancel()
        currentSynthesisJob = null
        activeTrack.getAndSet(null)?.let { track ->
            try {
                track.pause()
                track.flush()
                track.release()
            } catch (_: Exception) {
                // Already released.
            }
        }
        releaseAudioFocus()
        onSpeakingChanged(false)
        onAudioLevel(0f)
    }

    private suspend fun synthesizeAndPlay(item: QueuedSentence): Boolean {
        val customKey = customApiKeyProvider()?.takeIf { it.isNotBlank() }
        val resolved = GeminiApiKeyHelper.resolveEngine(
            mode = engineModeProvider(),
            hasCustomKey = customKey != null,
        )
        if (resolved.errorMessage != null) {
            // Strict custom-key mode with no key saved: do not hit built-in Firebase AI Logic.
            Log.w(TAG, "Skipping built-in neural TTS because custom key mode requires a saved key")
            return false
        }

        val audioPlan = audioSlotPlanProvider()
        if (audioPlan == null) {
            // No valid Audio-slot model returned by the API is currently assigned; fall back to device TTS.
            return false
        }
        val audioCandidates = listOf(audioPlan.primaryModelId) + audioPlan.sameSlotFallbackIds

        if (resolved.useCustomKey && customKey != null) {
            for (modelId in audioCandidates) {
                if (item.epoch != epochCounter.get()) return true
                val audio = runCatching {
                    withTimeout(TTS_REQUEST_TIMEOUT_MS + 3_000L) {
                        GeminiDirectRestClient.synthesizeSpeechAudio(
                            apiKey = customKey,
                            modelName = modelId,
                            text = item.text,
                            voiceName = customVoiceName ?: NeuralAudioCodec.voiceNameForStyle(voiceStyle),
                            timeoutMs = (TTS_REQUEST_TIMEOUT_MS + 2_500L).toInt(),
                        )
                    }
                }.getOrNull() ?: continue
                if (item.epoch != epochCounter.get()) return true
                val sampleRate = NeuralAudioCodec.parseSampleRate(audio.mimeType)
                val pcmBytes = NeuralAudioCodec.extractPcm16(audio.bytes, audio.mimeType)
                if (pcmBytes.isNotEmpty()) {
                    playPcm(pcmBytes, sampleRate, item.epoch)
                    return true
                }
            }
            return false
        }

        for (modelId in audioCandidates) {
            if (item.epoch != epochCounter.get()) return true
            val played = runCatching {
                val model = modelFor(voiceStyle, modelId)
                val response = withTimeout(TTS_REQUEST_TIMEOUT_MS) {
                    model.generateContent(item.text)
                }
                if (item.epoch != epochCounter.get()) return true
                val audioPart = response.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.filterIsInstance<InlineDataPart>()
                    ?.firstOrNull { part -> part.mimeType.startsWith("audio/", ignoreCase = true) || part.inlineData.isNotEmpty() }
                    ?: return@runCatching false
                val sampleRate = NeuralAudioCodec.parseSampleRate(audioPart.mimeType)
                val pcmBytes = NeuralAudioCodec.extractPcm16(audioPart.inlineData, audioPart.mimeType)
                if (pcmBytes.isEmpty()) return@runCatching false
                playPcm(pcmBytes, sampleRate, item.epoch)
                true
            }.getOrDefault(false)
            if (played) return true
        }
        return false
    }

    private suspend fun playPcm(pcmBytes: ByteArray, sampleRate: Int, epoch: Int) {
        requestAudioFocus()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferSize = maxOf(minBuf, 4096)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        try {
            val rate = speechRate.coerceIn(0.75f, 1.5f)
            if (rate != 1.0f) {
                track.playbackParams = PlaybackParams().setSpeed(rate)
            }
        } catch (_: Exception) {
            // Some emulators/devices ignore PlaybackParams on AudioTrack.
        }

        if (epoch != epochCounter.get()) {
            track.release()
            return
        }
        activeTrack.set(track)
        try {
            onSpeakingChanged(true)
            track.play()
            var offset = 0
            val chunkSize = 2048
            while (offset < pcmBytes.size && epoch == epochCounter.get() && scope.isActive) {
                val len = minOf(chunkSize, pcmBytes.size - offset)
                val written = track.write(pcmBytes, offset, len)
                if (written <= 0) break
                onAudioLevel(NeuralAudioCodec.computeRmsLevel(pcmBytes, offset, written))
                offset += written
            }
            if (epoch == epochCounter.get()) {
                // Allow buffered tail audio to drain cleanly without blocking IO thread on barge-in.
                val tailMs = ((bufferSize / 2.0) / sampleRate * 1000.0).toLong().coerceIn(80L, 450L)
                delay(tailMs)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: InterruptedException) {
            // Interrupted by barge-in.
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack playback failed", e)
        } finally {
            if (activeTrack.compareAndSet(track, null)) {
                try {
                    track.stop()
                } catch (_: Exception) {
                }
                try {
                    track.release()
                } catch (_: Exception) {
                }
            }
            onAudioLevel(0f)
        }
    }

    private fun requestAudioFocus() {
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
            // Proceed even if focus request is unavailable.
        }
    }

    private fun releaseAudioFocus() {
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

    fun shutdown() {
        stop()
        workerJob?.cancel()
        queue.close()
        scope.cancel()
    }
}
