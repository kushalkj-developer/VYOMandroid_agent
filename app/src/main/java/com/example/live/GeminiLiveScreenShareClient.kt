package com.example.live

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Bidirectional WebSocket client for Gemini Live (`models/gemini-live-1`).
 *
 * Strictly scoped to active Screen Share (`ScreenShareForegroundService`):
 * - Zero sockets are opened when Screen Share is OFF.
 * - Configures echo-free `AudioManager.MODE_IN_COMMUNICATION` and restores `MODE_NORMAL` on stop.
 * - Streams 16kHz mono PCM mic input and plays 24kHz mono PCM audio output with instant barge-in flush.
 * - Streams 1 FPS max-720px JPEG 60% screen frames only when frame delta exceeds threshold or user speaks.
 * - Dispatches accessibility tool calls (`tap_screen`, `swipe_screen`, `type_text`, `press_back`,
 *   `press_home`, `open_app`) with sensitive-package Safety Guard checks.
 * - Detects HTTP 429 / WS 1008 quota errors and invokes [onQuotaFallback] cleanly.
 */
class GeminiLiveScreenShareClient(
    private val context: Context,
    private val toolExecutor: LiveAccessibilityToolExecutor,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val running = AtomicBoolean(false)
    private val setupReady = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)
    private val assistantSpeaking = AtomicBoolean(false)
    private val lastUserSpeechMs = AtomicLong(0L)
    private val quotaFallbackTriggered = AtomicBoolean(false)

    @Volatile
    private var sessionScope: CoroutineScope? = null

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var audioPlaybackChannel: Channel<ByteArray>? = null

    @Volatile
    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioTrackLock = Any()

    @Volatile
    private var onPhaseChangedCb: ((LiveSessionPhase, String?) -> Unit)? = null

    @Volatile
    private var onAudioLevelCb: ((Float) -> Unit)? = null

    @Volatile
    private var onAssistantTranscriptCb: ((String) -> Unit)? = null

    @Volatile
    private var onUserTranscriptCb: ((String) -> Unit)? = null

    @Volatile
    private var onQuotaFallbackCb: ((String) -> Unit)? = null

    @Volatile
    private var onConnectionClosedCb: ((String?) -> Unit)? = null

    fun isRunning(): Boolean = running.get()

    fun start(
        apiKey: String,
        voiceName: String,
        systemDirective: String = "",
        initiallyMuted: Boolean = false,
        onPhaseChanged: (LiveSessionPhase, String?) -> Unit,
        onAudioLevel: (Float) -> Unit,
        onAssistantTranscript: (String) -> Unit,
        onUserTranscript: (String) -> Unit,
        onQuotaFallback: (String) -> Unit,
        onConnectionClosed: (String?) -> Unit = {},
    ): Boolean {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return false

        stop()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionScope = scope
        running.set(true)
        setupReady.set(false)
        muted.set(initiallyMuted)
        assistantSpeaking.set(false)
        quotaFallbackTriggered.set(false)
        lastUserSpeechMs.set(0L)

        onPhaseChangedCb = onPhaseChanged
        onAudioLevelCb = onAudioLevel
        onAssistantTranscriptCb = onAssistantTranscript
        onUserTranscriptCb = onUserTranscript
        onQuotaFallbackCb = onQuotaFallback
        onConnectionClosedCb = onConnectionClosed

        configureCommunicationAudioMode()
        initAudioTrack()
        val channel = Channel<ByteArray>(capacity = Channel.UNLIMITED)
        audioPlaybackChannel = channel
        startAudioPlaybackLoop(scope, channel)

        onPhaseChanged(
            if (initiallyMuted) LiveSessionPhase.MUTED else LiveSessionPhase.THINKING,
            "Connecting Gemini Live Screen Share…",
        )

        val systemPrompt = GeminiLiveProtocol.buildBilingualScreenShareSystemPrompt(systemDirective)
        val setupPayload = GeminiLiveProtocol.buildSetupPayloadJson(
            voiceName = voiceName,
            systemPrompt = systemPrompt,
        )
        val request = Request.Builder()
            .url(GeminiLiveProtocol.buildWebSocketUrl(cleanKey))
            .build()

        val socket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (!running.get()) {
                        webSocket.close(1000, "Client stopped")
                        return
                    }
                    webSocket.send(setupPayload)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (!running.get()) return
                    handleServerJson(text, scope, webSocket)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (GeminiLiveProtocol.isQuotaOrRateLimitFailure(wsCloseCode = code, reason = reason)) {
                        triggerQuotaFallback(
                            "Gemini Live daily quota reached ($code) — switching to standard VYOM.",
                        )
                    } else {
                        webSocket.close(code, reason)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (!running.get()) return
                    if (GeminiLiveProtocol.isQuotaOrRateLimitFailure(wsCloseCode = code, reason = reason)) {
                        triggerQuotaFallback(
                            "Gemini Live daily quota reached ($code) — switching to standard VYOM.",
                        )
                    } else {
                        val msg = reason.takeIf { it.isNotBlank() }
                        stopInternal(restoreNormalAudio = true, notifyClosedReason = msg)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (!running.get()) return
                    val httpCode = response?.code
                    val errDetail = response?.message?.ifBlank { t.message } ?: t.message
                    Log.w(TAG, "WebSocket failure http=$httpCode msg=$errDetail")
                    if (GeminiLiveProtocol.isQuotaOrRateLimitFailure(httpStatusCode = httpCode, reason = errDetail)) {
                        triggerQuotaFallback(
                            "Gemini Live daily limit reached (${httpCode ?: 429}) — switched to standard VYOM.",
                        )
                    } else {
                        val label = errDetail?.take(90) ?: "Live Screen Share connection interrupted"
                        stopInternal(restoreNormalAudio = true, notifyClosedReason = label)
                    }
                }
            },
        )
        webSocket = socket

        startMicStreamingLoop(scope)
        startScreenFrameLoop(scope)
        return true
    }

    fun setMuted(isMuted: Boolean) {
        muted.set(isMuted)
        if (!running.get()) return
        if (isMuted) {
            onAudioLevelCb?.invoke(0f)
            onPhaseChangedCb?.invoke(LiveSessionPhase.MUTED, "Mic muted (Screen Share live)")
        } else {
            val phase = if (assistantSpeaking.get()) LiveSessionPhase.SPEAKING else LiveSessionPhase.LISTENING
            onPhaseChangedCb?.invoke(phase, if (phase == LiveSessionPhase.SPEAKING) "Speaking…" else "Live Screen Share listening…")
        }
    }

    fun bargeInInterrupt() {
        flushAudioTrackImmediate()
        assistantSpeaking.set(false)
        if (running.get() && !muted.get()) {
            onPhaseChangedCb?.invoke(LiveSessionPhase.LISTENING, "Live Screen Share listening…")
        }
    }

    fun stop() {
        stopInternal(restoreNormalAudio = true, notifyClosedReason = null)
    }

    private fun stopInternal(restoreNormalAudio: Boolean, notifyClosedReason: String?) {
        val wasRunning = running.getAndSet(false)
        setupReady.set(false)
        assistantSpeaking.set(false)

        val closedCb = onConnectionClosedCb
        onPhaseChangedCb = null
        onAudioLevelCb = null
        onAssistantTranscriptCb = null
        onUserTranscriptCb = null
        onQuotaFallbackCb = null
        onConnectionClosedCb = null

        val sock = webSocket
        webSocket = null
        runCatching { sock?.close(1000, "Screen Share ended") }

        audioPlaybackChannel?.close()
        audioPlaybackChannel = null

        sessionScope?.cancel()
        sessionScope = null

        releaseAudioRecord()
        releaseAudioTrack()
        if (restoreNormalAudio) {
            restoreNormalAudioMode()
        }

        if (wasRunning && notifyClosedReason != null) {
            closedCb?.invoke(notifyClosedReason)
        }
    }

    private fun triggerQuotaFallback(message: String) {
        if (!quotaFallbackTriggered.compareAndSet(false, true)) return
        val fallbackCb = onQuotaFallbackCb
        stopInternal(restoreNormalAudio = true, notifyClosedReason = null)
        fallbackCb?.invoke(message)
    }

    private fun handleServerJson(
        rawJson: String,
        scope: CoroutineScope,
        socket: WebSocket,
    ) {
        val events = GeminiLiveProtocol.parseServerMessages(rawJson)
        for (event in events) {
            when (event) {
                GeminiLiveServerEvent.SetupComplete -> {
                    setupReady.set(true)
                    if (!muted.get()) {
                        onPhaseChangedCb?.invoke(LiveSessionPhase.LISTENING, "Live Screen Share active")
                    } else {
                        onPhaseChangedCb?.invoke(LiveSessionPhase.MUTED, "Mic muted (Screen Share live)")
                    }
                }

                GeminiLiveServerEvent.Interrupted -> {
                    flushAudioTrackImmediate()
                    assistantSpeaking.set(false)
                    if (!muted.get()) {
                        onPhaseChangedCb?.invoke(LiveSessionPhase.LISTENING, "Listening…")
                    }
                }

                is GeminiLiveServerEvent.AudioChunk -> {
                    if (!assistantSpeaking.getAndSet(true)) {
                        onPhaseChangedCb?.invoke(LiveSessionPhase.SPEAKING, "Speaking…")
                    }
                    audioPlaybackChannel?.trySend(event.pcm24kBytes)
                }

                is GeminiLiveServerEvent.AssistantTranscript -> {
                    onAssistantTranscriptCb?.invoke(event.text)
                    onPhaseChangedCb?.invoke(
                        if (assistantSpeaking.get()) LiveSessionPhase.SPEAKING else LiveSessionPhase.THINKING,
                        event.text.take(120),
                    )
                }

                is GeminiLiveServerEvent.UserTranscript -> {
                    onUserTranscriptCb?.invoke(event.text)
                }

                GeminiLiveServerEvent.TurnComplete -> {
                    assistantSpeaking.set(false)
                    if (running.get()) {
                        if (muted.get()) {
                            onPhaseChangedCb?.invoke(LiveSessionPhase.MUTED, "Mic muted")
                        } else {
                            onPhaseChangedCb?.invoke(LiveSessionPhase.LISTENING, "Live Screen Share listening…")
                        }
                    }
                }

                is GeminiLiveServerEvent.ToolCalls -> {
                    onPhaseChangedCb?.invoke(LiveSessionPhase.THINKING, "Running screen action…")
                    scope.launch {
                        for (call in event.calls) {
                            val execResult = toolExecutor.execute(call)
                            val responseJson = GeminiLiveProtocol.buildToolResponseJson(
                                callId = call.id,
                                name = call.name,
                                responsePayload = execResult.toToolResponseJson(),
                            )
                            if (running.get()) {
                                socket.send(responseJson)
                            }
                        }
                    }
                }

                is GeminiLiveServerEvent.ServerError -> {
                    if (GeminiLiveProtocol.isQuotaOrRateLimitFailure(
                            httpStatusCode = event.code,
                            reason = event.message,
                        )
                    ) {
                        triggerQuotaFallback(
                            "Gemini Live daily limit reached (${event.code ?: 429}) — switched to standard VYOM.",
                        )
                        return
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicStreamingLoop(scope: CoroutineScope): Job = scope.launch {
        val sampleRate = INPUT_SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return@launch
        val bufferSize = maxOf(minBuf, INPUT_CHUNK_BYTES * 4)
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED } ?: runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED } ?: return@launch

        audioRecord = recorder
        attachVoiceEffects(recorder.audioSessionId)

        try {
            recorder.startRecording()
            val byteBuf = ByteArray(INPUT_CHUNK_BYTES)
            while (isActive && running.get()) {
                val read = recorder.read(byteBuf, 0, byteBuf.size)
                if (read <= 0) continue

                if (muted.get()) {
                    onAudioLevelCb?.invoke(0f)
                    continue
                }

                val level = computeRmsLevel(byteBuf, read)
                onAudioLevelCb?.invoke(level)
                if (level >= SPEECH_ACTIVITY_THRESHOLD) {
                    lastUserSpeechMs.set(System.currentTimeMillis())
                }

                if (setupReady.get()) {
                    val sock = webSocket ?: continue
                    val chunkJson = GeminiLiveProtocol.buildAudioChunkJson(byteBuf, read)
                    sock.send(chunkJson)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Mic streaming ended: ${t.message}")
        } finally {
            releaseAudioRecord()
        }
    }

    private fun startScreenFrameLoop(scope: CoroutineScope): Job = scope.launch {
        var lastSentMs = 0L
        var lastLumaGrid: IntArray? = null

        while (isActive && running.get()) {
            delay(FRAME_POLL_INTERVAL_MS)
            if (!setupReady.get() || !ScreenShareBus.isActive.value) continue
            val sock = webSocket ?: continue
            val rawFrame = ScreenShareBus.snapshotFrame() ?: continue

            val nowMs = System.currentTimeMillis()
            val isSpeakingNow = nowMs - lastUserSpeechMs.get() <= RECENT_SPEECH_WINDOW_MS

            var scaled: Bitmap? = null
            try {
                scaled = GeminiLiveProtocol.downscaleBitmapToMaxWidth(
                    bitmap = rawFrame,
                    maxWidthPx = GeminiLiveProtocol.MAX_FRAME_WIDTH_PX,
                )
                val grid = GeminiLiveProtocol.computeLumaGrid(scaled)
                val shouldSend = GeminiLiveProtocol.shouldTransmitFrame(
                    nowMs = nowMs,
                    lastSentMs = lastSentMs,
                    previousGrid = lastLumaGrid,
                    currentGrid = grid,
                    isUserSpeaking = isSpeakingNow,
                )
                if (shouldSend) {
                    val jpeg = GeminiLiveProtocol.encodeJpeg(
                        bitmap = scaled,
                        quality = GeminiLiveProtocol.FRAME_JPEG_QUALITY,
                    )
                    if (jpeg.isNotEmpty() && running.get()) {
                        sock.send(GeminiLiveProtocol.buildImageChunkJson(jpeg))
                        lastSentMs = nowMs
                        lastLumaGrid = grid
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Frame encode/send error: ${t.message}")
            } finally {
                if (scaled != null && scaled !== rawFrame && !scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        }
    }

    private fun startAudioPlaybackLoop(scope: CoroutineScope, channel: Channel<ByteArray>): Job = scope.launch {
        for (pcm in channel) {
            if (!running.get()) break
            val track = synchronized(audioTrackLock) { audioTrack } ?: continue
            runCatching {
                var offset = 0
                while (offset < pcm.size && running.get()) {
                    val written = synchronized(audioTrackLock) {
                        val t = audioTrack
                        if (t != null && t.state == AudioTrack.STATE_INITIALIZED) {
                            t.write(pcm, offset, pcm.size - offset)
                        } else {
                            -1
                        }
                    }
                    if (written <= 0) break
                    offset += written
                }
            }
        }
    }

    private fun initAudioTrack() {
        val sampleRate = OUTPUT_SAMPLE_RATE_HZ
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(OUTPUT_MIN_BUFFER_BYTES)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        if (track.state == AudioTrack.STATE_INITIALIZED) {
            synchronized(audioTrackLock) {
                audioTrack = track
            }
            runCatching { track.play() }
        } else {
            runCatching { track.release() }
        }
    }

    private fun flushAudioTrackImmediate() {
        val ch = audioPlaybackChannel
        if (ch != null) {
            while (ch.tryReceive().isSuccess) {
                // Drain queued output audio on barge-in.
            }
        }
        synchronized(audioTrackLock) {
            val t = audioTrack ?: return
            if (t.state == AudioTrack.STATE_INITIALIZED) {
                runCatching {
                    t.pause()
                    t.flush()
                    t.play()
                }
            }
        }
    }

    private fun releaseAudioTrack() {
        synchronized(audioTrackLock) {
            val t = audioTrack
            audioTrack = null
            if (t != null) {
                runCatching {
                    t.pause()
                    t.flush()
                }
                runCatching { t.release() }
            }
        }
    }

    private fun attachVoiceEffects(audioSessionId: Int) {
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }
    }

    private fun releaseAudioRecord() {
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null

        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
            runCatching { rec.release() }
        }
    }

    private fun configureCommunicationAudioMode() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE,
                )
            }
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        }
    }

    private fun restoreNormalAudioMode() {
        val am = audioManager ?: return
        runCatching {
            am.mode = AudioManager.MODE_NORMAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
        audioFocusRequest = null
    }

    companion object {
        private const val TAG = "GeminiLiveScreenShare"
        private const val INPUT_SAMPLE_RATE_HZ = 16000
        private const val INPUT_CHUNK_BYTES = 1280 // 40ms of 16kHz 16-bit mono PCM
        private const val OUTPUT_SAMPLE_RATE_HZ = 24000
        private const val OUTPUT_MIN_BUFFER_BYTES = 4800
        private const val FRAME_POLL_INTERVAL_MS = 250L
        private const val RECENT_SPEECH_WINDOW_MS = 2500L
        private const val SPEECH_ACTIVITY_THRESHOLD = 10f

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()

        fun computeRmsLevel(pcmLittleEndian: ByteArray, byteCount: Int): Float {
            val usable = byteCount - (byteCount % 2)
            if (usable <= 0) return 0f
            var sum = 0.0
            var i = 0
            while (i < usable) {
                val lo = pcmLittleEndian[i].toInt() and 0xFF
                val hi = pcmLittleEndian[i + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort()
                val norm = sample / 32768.0
                sum += norm * norm
                i += 2
            }
            val rms = sqrt(sum / (usable / 2))
            return min(100.0, rms * 340.0).toFloat()
        }

        /**
         * Explicit one-shot WebSocket handshake verification invoked ONLY when the user taps
         * "Test Live WebSocket" in Settings. Connects, sends `setup`, awaits `setupComplete`,
         * and closes cleanly with 1000.
         */
        suspend fun verifyWebSocketConnection(
            apiKey: String,
            voiceName: String = "Puck",
            client: OkHttpClient = defaultOkHttpClient(),
        ): Pair<Boolean, String> {
            val clean = apiKey.trim()
            if (clean.isBlank()) {
                return false to "No API key available (Slot 6, API-5 Agent, or API-4 Chat)."
            }
            val deferred = CompletableDeferred<Pair<Boolean, String>>()
            val request = Request.Builder()
                .url(GeminiLiveProtocol.buildWebSocketUrl(clean))
                .build()
            val setupJson = GeminiLiveProtocol.buildSetupPayloadJson(voiceName = voiceName)
            var activeWs: WebSocket? = null

            val ws = client.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(setupJson)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val events = GeminiLiveProtocol.parseServerMessages(text)
                        if (events.any { it is GeminiLiveServerEvent.SetupComplete }) {
                            webSocket.close(1000, "Settings verification OK")
                            deferred.complete(true to "Connected & verified models/gemini-live-1 WebSocket.")
                            return
                        }
                        val err = events.filterIsInstance<GeminiLiveServerEvent.ServerError>().firstOrNull()
                        if (err != null) {
                            webSocket.close(1000, "Error received")
                            deferred.complete(false to "Server error (${err.code ?: "?"}): ${err.message}")
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (!deferred.isCompleted) {
                            if (GeminiLiveProtocol.isQuotaOrRateLimitFailure(wsCloseCode = code, reason = reason)) {
                                deferred.complete(false to "Daily limit / policy close ($code): ${reason.ifBlank { "Quota reached" }}")
                            } else {
                                deferred.complete(false to "WebSocket closed ($code): ${reason.ifBlank { "Handshake incomplete" }}")
                            }
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (!deferred.isCompleted) {
                            val httpCode = response?.code
                            val msg = response?.message?.ifBlank { t.message } ?: t.message ?: "Connection failed"
                            deferred.complete(
                                false to if (httpCode != null) "HTTP $httpCode: $msg" else msg,
                            )
                        }
                    }
                },
            )
            activeWs = ws

            val outcome = withTimeoutOrNull(9000L) {
                deferred.await()
            }
            if (outcome == null) {
                runCatching { activeWs.close(1000, "Verification timeout") }
                return false to "Timed out waiting for gemini-live-1 setupComplete."
            }
            return outcome
        }
    }
}
