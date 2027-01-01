package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight Stage-1 on-device Sherpa-ONNX Keyword Spotter service.
 * - Uses 16 kHz PCM AudioRecord ONLY (no Android SpeechRecognizer, no cloud audio, no saved recordings).
 * - Immediately pauses & releases AudioRecord when Screen turns OFF or during phone calls.
 * - Immediately stops & releases AudioRecord BEFORE starting Stage-2 LiveVoiceForegroundService.
 */
class SherpaWakeWordService : Service() {

    private val keepServiceRunning = AtomicBoolean(false)
    private val reloadRequested = AtomicBoolean(false)
    private val generationCounter = AtomicInteger(0)

    @Volatile
    private var workerThread: Thread? = null

    @Volatile
    private var receiverRegistered = false

    @Volatile
    private var audioModeListener: AudioManager.OnModeChangedListener? = null

    @Volatile
    private var handingOffToLive = false

    private val stateBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF,
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_POWER_CONNECTED,
                Intent.ACTION_POWER_DISCONNECTED,
                -> {
                    reloadRequested.set(true)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        registerSystemListeners()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            keepServiceRunning.set(false)
            generationCounter.incrementAndGet()
            SherpaWakeWordController.setWakeWordEnabled(this, false)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val snap = SherpaWakeWordController.loadFromPrefs(this)
        if (!snap.enabled || !hasRecordAudioPermission()) {
            SherpaWakeWordController.reportServiceState(
                state = if (!snap.enabled) SherpaWakeState.OFF else SherpaWakeState.ERROR,
                isMicHardwareOpen = false,
            )
            stopSelf()
            return START_NOT_STICKY
        }

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                buildNotification(snap.wakePhrase, SherpaWakeState.STARTING),
                fgsType,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to enter foreground mic mode: ${t.message}")
            SherpaWakeWordController.reportServiceState(
                state = SherpaWakeState.ERROR,
                isMicHardwareOpen = false,
                errorMessage = t.message ?: "Foreground microphone blocked by Android.",
            )
            stopSelf()
            return START_NOT_STICKY
        }

        handingOffToLive = false
        keepServiceRunning.set(true)

        if (intent?.action == ACTION_RELOAD_CONFIG && workerThread?.isAlive == true) {
            reloadRequested.set(true)
        } else {
            startWorkerLoop()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        keepServiceRunning.set(false)
        generationCounter.incrementAndGet()
        unregisterSystemListeners()
        try {
            workerThread?.join(1200L)
        } catch (_: InterruptedException) {
        }
        workerThread = null
        if (!handingOffToLive) {
            val currentEnabled = SherpaWakeWordController.snapshot.value.enabled
            SherpaWakeWordController.reportServiceState(
                state = if (currentEnabled) SherpaWakeState.OFF else SherpaWakeState.OFF,
                isMicHardwareOpen = false,
            )
        }
        super.onDestroy()
    }

    private fun startWorkerLoop() {
        val myGen = generationCounter.incrementAndGet()
        workerThread?.let { prev ->
            if (prev.isAlive) {
                reloadRequested.set(true)
                return
            }
        }
        val thread = Thread({
            runWakeSpotterLoop(myGen)
        }, "VyomSherpaWakeThread")
        workerThread = thread
        thread.start()
    }

    @SuppressLint("MissingPermission")
    private fun runWakeSpotterLoop(myGen: Int) {
        val modelDir = ensureModelFilesExtracted()
        if (modelDir == null) {
            SherpaWakeWordController.reportServiceState(
                state = SherpaWakeState.ERROR,
                isMicHardwareOpen = false,
                errorMessage = "Sherpa KWS model extraction failed.",
            )
            stopSelfCleanly()
            return
        }

        val tokenizer = try {
            SherpaBpeTokenizer.fromDirectory(modelDir)
        } catch (t: Throwable) {
            SherpaWakeWordController.reportServiceState(
                state = SherpaWakeState.ERROR,
                isMicHardwareOpen = false,
                errorMessage = "BPE tokenizer failed: ${t.message}",
            )
            stopSelfCleanly()
            return
        }

        var spotter: KeywordSpotter? = null
        var stream: OnlineStream? = null
        var audioRecord: AudioRecord? = null

        try {
            while (keepServiceRunning.get() && generationCounter.get() == myGen) {
                val snap = SherpaWakeWordController.loadFromPrefs(this)
                if (!snap.enabled) break

                val gateState = SherpaWakeWordController.evaluateStandbyGate(this, snap.standbyPolicy)
                if (gateState != SherpaWakeState.LISTENING) {
                    // Release mic immediately while screen is OFF, in call, charging required, or Live is active.
                    releaseAudioRecordSafe(audioRecord)
                    audioRecord = null
                    SherpaWakeWordController.reportServiceState(state = gateState, isMicHardwareOpen = false)
                    updateNotification(snap.wakePhrase, gateState)

                    reloadRequested.set(false)
                    try {
                        Thread.sleep(350L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }

                // Ensure KeywordSpotter & runtime keywords.txt match latest Settings without restart.
                if (spotter == null || stream == null || reloadRequested.getAndSet(false)) {
                    releaseStreamAndSpotter(stream, spotter)
                    stream = null
                    spotter = null

                    val keywordsSpec = tokenizer.buildKeywordsFileContent(
                        phrases = listOf(snap.wakePhrase),
                        sensitivity = snap.sensitivity,
                    )
                    if (keywordsSpec.isBlank()) {
                        SherpaWakeWordController.reportServiceState(
                            state = SherpaWakeState.ERROR,
                            isMicHardwareOpen = false,
                            errorMessage = "Wake phrase could not be tokenized into BPE tokens.",
                        )
                        try {
                            Thread.sleep(500L)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }

                    val runtimeKeywordsFile = File(modelDir, "runtime_keywords.txt")
                    runtimeKeywordsFile.writeText(keywordsSpec + "\n", Charsets.UTF_8)

                    val kwsConfig = KeywordSpotterConfig(
                        featConfig = FeatureConfig(sampleRate = SAMPLE_RATE_HZ, featureDim = 80),
                        modelConfig = OnlineModelConfig(
                            transducer = OnlineTransducerModelConfig(
                                encoder = File(modelDir, ENCODER_FILE).absolutePath,
                                decoder = File(modelDir, DECODER_FILE).absolutePath,
                                joiner = File(modelDir, JOINER_FILE).absolutePath,
                            ),
                            tokens = File(modelDir, TOKENS_FILE).absolutePath,
                            numThreads = 2,
                            debug = false,
                            provider = "cpu",
                            modelType = "zipformer2",
                        ),
                        maxActivePaths = 4,
                        keywordsFile = runtimeKeywordsFile.absolutePath,
                        keywordsScore = snap.sensitivity.keywordsScore,
                        keywordsThreshold = snap.sensitivity.keywordsThreshold,
                        numTrailingBlanks = 2,
                    )
                    spotter = KeywordSpotter(assetManager = null, config = kwsConfig)
                    stream = spotter.createStream()
                }

                // Ensure AudioRecord is open at 16 kHz PCM mono.
                if (audioRecord == null) {
                    audioRecord = createAndStartAudioRecord()
                    if (audioRecord == null) {
                        SherpaWakeWordController.reportServiceState(
                            state = SherpaWakeState.ERROR,
                            isMicHardwareOpen = false,
                            errorMessage = "AudioRecord 16kHz initialization failed.",
                        )
                        try {
                            Thread.sleep(600L)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }
                    SherpaWakeWordController.reportServiceState(
                        state = SherpaWakeState.LISTENING,
                        isMicHardwareOpen = true,
                    )
                    updateNotification(snap.wakePhrase, SherpaWakeState.LISTENING)
                }

                val shortBuffer = ShortArray(CHUNK_SAMPLES)
                val floatBuffer = FloatArray(CHUNK_SAMPLES)
                val rec = audioRecord
                val kws = spotter
                val activeStream = stream

                while (keepServiceRunning.get() &&
                    generationCounter.get() == myGen &&
                    !reloadRequested.get()
                ) {
                    val read = rec.read(shortBuffer, 0, shortBuffer.size)
                    if (read < 0) {
                        Log.w(TAG, "AudioRecord read error: $read")
                        break
                    }
                    if (read == 0) continue

                    val samples = if (read == floatBuffer.size) {
                        for (i in 0 until read) {
                            floatBuffer[i] = shortBuffer[i] / 32768.0f
                        }
                        floatBuffer
                    } else {
                        FloatArray(read) { i -> shortBuffer[i] / 32768.0f }
                    }

                    activeStream.acceptWaveform(samples, SAMPLE_RATE_HZ)
                    while (kws.isReady(activeStream)) {
                        kws.decode(activeStream)
                    }
                    val result = kws.getResult(activeStream)
                    if (result.keyword.isNotBlank()) {
                        val matchedPhrase = result.keyword.replace('_', ' ').trim().ifBlank { snap.wakePhrase }
                        kws.reset(activeStream)

                        // STRICT SINGLE MIC OWNER: Stop & release Stage-1 AudioRecord FIRST before starting Stage 2.
                        handingOffToLive = true
                        keepServiceRunning.set(false)
                        releaseAudioRecordSafe(audioRecord)
                        audioRecord = null
                        releaseStreamAndSpotter(stream, spotter)
                        stream = null
                        spotter = null

                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        SherpaWakeWordController.onWakeWordDetectedAndMicReleased(
                            context = applicationContext,
                            detectedPhrase = matchedPhrase,
                        )
                        return
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Sherpa wake loop error: ${t.message}", t)
            SherpaWakeWordController.reportServiceState(
                state = SherpaWakeState.ERROR,
                isMicHardwareOpen = false,
                errorMessage = t.message ?: "Sherpa wake loop error.",
            )
        } finally {
            releaseAudioRecordSafe(audioRecord)
            releaseStreamAndSpotter(stream, spotter)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAndStartAudioRecord(): AudioRecord? {
        if (!hasRecordAudioPermission()) return null
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return null
        val bufferSizeBytes = maxOf(minBuf * 2, CHUNK_SAMPLES * 2 * 4)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            try {
                val rec = AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSizeBytes,
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    rec.startRecording()
                    if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        return rec
                    }
                }
                rec.release()
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun releaseAudioRecordSafe(rec: AudioRecord?) {
        if (rec == null) return
        try {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            rec.release()
        } catch (_: Throwable) {
        }
    }

    private fun releaseStreamAndSpotter(stream: OnlineStream?, spotter: KeywordSpotter?) {
        try {
            stream?.release()
        } catch (_: Throwable) {
        }
        try {
            spotter?.release()
        } catch (_: Throwable) {
        }
    }

    private fun ensureModelFilesExtracted(): File? {
        return try {
            val dir = File(filesDir, ASSET_MODEL_DIR)
            if (!dir.exists()) dir.mkdirs()
            val files = listOf(ENCODER_FILE, DECODER_FILE, JOINER_FILE, TOKENS_FILE, BPE_FILE)
            for (name in files) {
                val target = File(dir, name)
                val assetSize = try {
                    assets.openFd("$ASSET_MODEL_DIR/$name").use { it.length }
                } catch (_: Throwable) {
                    -1L
                }
                val needsCopy = !target.exists() || target.length() <= 0L || (assetSize > 0 && target.length() != assetSize)
                if (needsCopy) {
                    val tmp = File(dir, "$name.tmp")
                    assets.open("$ASSET_MODEL_DIR/$name").use { input ->
                        FileOutputStream(tmp).use { out ->
                            input.copyTo(out)
                        }
                    }
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            }
            dir
        } catch (t: Throwable) {
            Log.e(TAG, "Failed extracting Sherpa KWS assets: ${t.message}", t)
            null
        }
    }

    private fun stopSelfCleanly() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        stopSelf()
    }

    private fun registerSystemListeners() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            ContextCompat.registerReceiver(this, stateBroadcastReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am != null) {
            val listener = AudioManager.OnModeChangedListener {
                reloadRequested.set(true)
            }
            audioModeListener = listener
            try {
                am.addOnModeChangedListener(mainExecutor, listener)
            } catch (_: Throwable) {
                audioModeListener = null
            }
        }
    }

    private fun unregisterSystemListeners() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(stateBroadcastReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioModeListener?.let {
                try {
                    am?.removeOnModeChangedListener(it)
                } catch (_: Throwable) {
                }
            }
            audioModeListener = null
        }
    }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VYOM Sherpa Wake Standby",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "On-device Sherpa keyword listener (16 kHz local, paused on Screen OFF)."
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(wakePhrase: String, state: SherpaWakeState) {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        try {
            mgr.notify(NOTIF_ID, buildNotification(wakePhrase, state))
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(wakePhrase: String, state: SherpaWakeState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        val openPi = PendingIntent.getActivity(
            this,
            7401,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, SherpaWakeWordService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            7402,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = when (state) {
            SherpaWakeState.PAUSED_SCREEN_OFF -> "Wake Paused (Screen OFF)"
            SherpaWakeState.PAUSED_CHARGING_REQUIRED -> "Wake Paused (Connect Charger)"
            SherpaWakeState.PAUSED_CALL -> "Wake Paused (In Call)"
            SherpaWakeState.PAUSED_LIVE_ACTIVE -> "VYOM Live Active"
            else -> "Waiting for \"$wakePhrase\""
        }
        val text = when (state) {
            SherpaWakeState.LISTENING -> "On-device Sherpa KWS · zero cloud audio"
            SherpaWakeState.PAUSED_SCREEN_OFF -> "Mic released completely while screen is off"
            else -> "Stage-1 on-device keyword standby"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, "Turn Off", stopPi)
            .build()
    }

    companion object {
        private const val TAG = "SherpaWakeWordService"
        const val ACTION_START_OR_RELOAD = "com.example.voice.ACTION_SHERPA_WAKE_START"
        const val ACTION_RELOAD_CONFIG = "com.example.voice.ACTION_SHERPA_WAKE_RELOAD"
        const val ACTION_STOP = "com.example.voice.ACTION_SHERPA_WAKE_STOP"

        private const val CHANNEL_ID = "vyom_sherpa_wake_standby"
        private const val NOTIF_ID = 4209
        private const val SAMPLE_RATE_HZ = 16000
        private const val CHUNK_SAMPLES = 1600 // 100ms at 16kHz

        private const val ASSET_MODEL_DIR = "sherpa_kws"
        private const val ENCODER_FILE = "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
        private const val DECODER_FILE = "decoder-epoch-12-avg-2-chunk-16-left-64.onnx"
        private const val JOINER_FILE = "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
        private const val TOKENS_FILE = "tokens.txt"
        private const val BPE_FILE = "bpe.model"
    }
}
