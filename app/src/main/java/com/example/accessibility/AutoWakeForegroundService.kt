package com.example.accessibility

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Temporary Android 14+ camera/microphone foreground service active ONLY during the
 * unlock wake window (default 10s). Shuts down cleanly on trigger, timeout, dismiss, or screen off.
 */
class AutoWakeForegroundService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val landmarkerLock = Any()
    private val poseDetector = AutoWakeHandPoseDetector()

    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceRestartRunnable: Runnable? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraExecutor: ExecutorService? = null
    private var handLandmarker: HandLandmarker? = null

    @Volatile
    private var isShuttingDown = false
    private val isVoiceWakeAllowed = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastFrameTimestampMs = 0L

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override fun onBind(intent: Intent?): IBinder? = null

    private val stopMicOnPermissionAllow: () -> Unit = {
        stopSpeechRecognizer(keepAllowed = false)
        AutoWakeController.reportSensorState(voiceListening = false)
    }

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        ensureNotificationChannel()
        AgentCursorController.registerPermissionAllowMicStopListener(stopMicOnPermissionAllow)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_WAKE_WINDOW) {
            tearDownAndStop()
            return START_NOT_STICKY
        }

        if (AutoWakeController.snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW) {
            stopSelf()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED

        val wantVoice = intent?.getBooleanExtra(EXTRA_WANT_VOICE, false) == true &&
            hasMic &&
            isSpeechAvailable()
        val wantHand = intent?.getBooleanExtra(EXTRA_WANT_HAND, false) == true &&
            hasCam &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            HandLandmarkerModelManager.isModelReady(this) &&
            !AutoWakeController.isAirMouseOwnedByWakeWindow() &&
            !AirHandMouseController.state.value.running &&
            !AirHandMouseController.state.value.enabled

        if (!wantVoice && !wantHand) {
            AutoWakeController.reportSensorState(voiceListening = false)
            stopSelf()
            return START_NOT_STICKY
        }

        var fgType = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (wantCameraType(wantHand)) {
                fgType = fgType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (wantVoice) {
                fgType = fgType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        }

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgType)
        } catch (e: SecurityException) {
            Log.w(TAG, "AutoWake FGS denied (SecurityException): ${e.message}")
            AutoWakeController.markBackgroundStartBlocked(
                "Background mic/camera start denied — tap Wake Now pill or set Battery Unrestricted.",
            )
            stopSelf()
            return START_NOT_STICKY
        } catch (e: IllegalStateException) {
            Log.w(TAG, "AutoWake FGS denied (IllegalStateException): ${e.message}")
            AutoWakeController.markBackgroundStartBlocked(
                "Android blocked silent wake sensors — set Battery to Unrestricted or tap pill.",
            )
            stopSelf()
            return START_NOT_STICKY
        } catch (t: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                t is android.app.ForegroundServiceStartNotAllowedException
            ) {
                Log.w(TAG, "ForegroundServiceStartNotAllowedException: ${t.message}")
                AutoWakeController.markBackgroundStartBlocked(
                    "Android 14+ background restriction blocked sensors — set Battery Unrestricted.",
                )
            } else {
                Log.w(TAG, "AutoWake FGS failed: ${t.message}")
                AutoWakeController.markBackgroundStartBlocked(
                    "Silent wake capture unavailable — tap Wake Now pill to open VYOM.",
                )
            }
            stopSelf()
            return START_NOT_STICKY
        }

        isShuttingDown = false
        isVoiceWakeAllowed.set(wantVoice)
        poseDetector.reset()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        var voiceStarted = false
        var handStarted = false

        if (wantVoice) {
            voiceStarted = startSilentVoiceWakeListener()
        }
        if (wantHand) {
            AirHandMouseController.applyIntentOverridesAndLoadPrefs(this, intent)
            val modelFile = HandLandmarkerModelManager.modelFile(this)
            if (initHandLandmarker(modelFile)) {
                handStarted = startFrontCameraWakeWatcher()
            }
        }

        AutoWakeController.reportSensorState(
            voiceListening = voiceStarted,
            handWatching = handStarted,
        )

        if (!voiceStarted && !handStarted) {
            AutoWakeController.markBackgroundStartBlocked(
                "Silent camera/mic unavailable — tap Wake Now pill to activate.",
            )
            tearDownAndStop()
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        AgentCursorController.unregisterPermissionAllowMicStopListener(stopMicOnPermissionAllow)
        releaseAllResources()
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        super.onDestroy()
    }

    private fun wantCameraType(wantHand: Boolean): Boolean =
        wantHand && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    private fun isSpeechAvailable(): Boolean =
        try {
            SpeechRecognizer.isRecognitionAvailable(this)
        } catch (_: Throwable) {
            false
        }

    private fun startSilentVoiceWakeListener(): Boolean {
        if (isShuttingDown || !isVoiceWakeAllowed.get()) return false
        return try {
            stopSpeechRecognizer(keepAllowed = true)
            if (isShuttingDown || !isVoiceWakeAllowed.get()) return false
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    handleTranscriptMatches(
                        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION),
                    )
                }

                override fun onResults(results: Bundle?) {
                    val matched = handleTranscriptMatches(
                        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION),
                    )
                    if (!matched) {
                        scheduleVoiceRestart()
                    }
                }

                override fun onError(error: Int) {
                    if (isShuttingDown ||
                        AutoWakeController.snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW
                    ) {
                        return
                    }
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        -> scheduleVoiceRestart()

                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                        SpeechRecognizer.ERROR_AUDIO,
                        -> {
                            stopSpeechRecognizer()
                            AutoWakeController.reportSensorState(voiceListening = false)
                        }

                        else -> scheduleVoiceRestart()
                    }
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    1400L,
                )
            }
            recognizer.startListening(intent)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Silent SpeechRecognizer failed: ${t.message}")
            stopSpeechRecognizer()
            false
        }
    }

    private fun handleTranscriptMatches(candidates: ArrayList<String>?): Boolean {
        if (isShuttingDown ||
            AutoWakeController.snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW
        ) {
            return false
        }
        val list = candidates ?: return false
        val hasPermissionPrompt = AgentCursorController.state.value.permissionPrompt != null
        for (text in list) {
            if (hasPermissionPrompt) {
                when {
                    com.example.voice.PermissionVoicePolicy.isAllowUtterance(text) -> {
                        AgentCursorController.resolvePermission(allowed = true)
                        return true
                    }
                    com.example.voice.PermissionVoicePolicy.isDenyUtterance(text) -> {
                        AgentCursorController.resolvePermission(allowed = false)
                        return true
                    }
                }
            }
            if (AutoWakePolicy.matchesWakeKeyword(text)) {
                isShuttingDown = true
                AutoWakeController.triggerWakeNow(
                    this,
                    AutoWakeTriggerSource.VOICE_KEYWORD,
                )
                return true
            }
        }
        return false
    }

    private fun scheduleVoiceRestart() {
        if (isShuttingDown ||
            !isVoiceWakeAllowed.get() ||
            AutoWakeController.snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW ||
            AutoWakeController.snapshot.value.remainingSeconds < 2
        ) {
            return
        }
        voiceRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            if (!isShuttingDown &&
                isVoiceWakeAllowed.get() &&
                AutoWakeController.snapshot.value.state == AutoWakeState.ARMED_WAKE_WINDOW &&
                AutoWakeController.snapshot.value.remainingSeconds >= 2
            ) {
                startSilentVoiceWakeListener()
            }
        }
        voiceRestartRunnable = r
        mainHandler.postDelayed(r, 350L)
    }

    private fun initHandLandmarker(modelFile: File): Boolean {
        return try {
            val modelBuffer: ByteBuffer = FileInputStream(modelFile).use { fis ->
                fis.channel.use { ch ->
                    ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                }
            }
            val baseOptions = BaseOptions.builder()
                .setModelAssetBuffer(modelBuffer)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.7f)
                .setMinTrackingConfidence(0.7f)
                .setResultListener { result, _ -> onHandWakeResult(result) }
                .setErrorListener { err -> Log.w(TAG, "Wake hand tracker warning: ${err.message}") }
                .build()

            synchronized(landmarkerLock) {
                handLandmarker?.close()
                handLandmarker = HandLandmarker.createFromOptions(this, options)
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Wake HandLandmarker init failed: ${t.message}")
            false
        }
    }

    private fun startFrontCameraWakeWatcher(): Boolean {
        return try {
            val executor = cameraExecutor
                ?: Executors.newSingleThreadExecutor().also { cameraExecutor = it }
            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener(
                {
                    if (isShuttingDown ||
                        AirHandMouseController.state.value.running ||
                        AutoWakeController.snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW
                    ) {
                        return@addListener
                    }
                    try {
                        val provider = providerFuture.get()
                        cameraProvider = provider
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build()
                            .also { useCase ->
                                useCase.setAnalyzer(executor) { imageProxy ->
                                    if (isShuttingDown) {
                                        imageProxy.close()
                                        return@setAnalyzer
                                    }
                                    try {
                                        val raw = imageProxy.toBitmap()
                                        val upright = rotateAndScaleIfNeeded(
                                            raw,
                                            imageProxy.imageInfo.rotationDegrees,
                                            maxDim = 480,
                                        )
                                        val mpImage = BitmapImageBuilder(upright).build()
                                        val nowMs = SystemClock.uptimeMillis()
                                        val ts = maxOf(nowMs, lastFrameTimestampMs + 1L)
                                        lastFrameTimestampMs = ts
                                        synchronized(landmarkerLock) {
                                            if (!isShuttingDown) {
                                                handLandmarker?.detectAsync(mpImage, ts)
                                            }
                                        }
                                        if (upright !== raw && !upright.isRecycled) upright.recycle()
                                        if (!raw.isRecycled) raw.recycle()
                                    } catch (_: Throwable) {
                                    } finally {
                                        imageProxy.close()
                                    }
                                }
                            }
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            this,
                            CameraSelector.DEFAULT_FRONT_CAMERA,
                            analysis,
                        )
                    } catch (t: Throwable) {
                        Log.w(TAG, "Wake CameraX bind failed: ${t.message}")
                        AutoWakeController.reportSensorState(handWatching = false)
                    }
                },
                ContextCompat.getMainExecutor(this),
            )
            true
        } catch (t: Throwable) {
            Log.w(TAG, "startFrontCameraWakeWatcher failed: ${t.message}")
            false
        }
    }

    private fun onHandWakeResult(result: HandLandmarkerResult) {
        if (isShuttingDown ||
            AutoWakeController.snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW
        ) {
            return
        }
        val firstHand = result.landmarks().firstOrNull()
        val nowMs = SystemClock.uptimeMillis()
        if (firstHand == null || firstHand.size < AirHandMouseTracker.MIN_LANDMARK_COUNT) {
            poseDetector.onNoHand(nowMs)
            return
        }
        val points = firstHand.map { lm ->
            HandLandmarkPoint(x = lm.x(), y = lm.y(), z = lm.z())
        }
        if (poseDetector.onLandmarks(points, nowMs)) {
            isShuttingDown = true
            AutoWakeController.triggerWakeNow(
                this,
                AutoWakeTriggerSource.HAND_GESTURE,
            )
        }
    }

    private fun rotateAndScaleIfNeeded(source: Bitmap, rotationDegrees: Int, maxDim: Int): Bitmap {
        val largest = maxOf(source.width, source.height).coerceAtLeast(1)
        val scale = if (largest > maxDim) maxDim.toFloat() / largest.toFloat() else 1f
        if (rotationDegrees == 0 && scale >= 0.99f) return source

        val matrix = Matrix()
        if (scale < 0.99f) matrix.postScale(scale, scale)
        if (rotationDegrees != 0) matrix.postRotate(rotationDegrees.toFloat())
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun stopSpeechRecognizer(keepAllowed: Boolean = false) {
        if (!keepAllowed) {
            isVoiceWakeAllowed.set(false)
        }
        voiceRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        voiceRestartRunnable = null
        val rec = speechRecognizer
        speechRecognizer = null
        if (rec != null) {
            val destroyAction = {
                try {
                    rec.cancel()
                } catch (_: Throwable) {
                }
                try {
                    rec.destroy()
                } catch (_: Throwable) {
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                destroyAction()
            } else {
                mainHandler.post(destroyAction)
            }
        }
    }

    private fun tearDownAndStop() {
        isVoiceWakeAllowed.set(false)
        releaseAllResources()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
        stopSelf()
    }

    private fun releaseAllResources() {
        isShuttingDown = true
        isVoiceWakeAllowed.set(false)
        mainHandler.removeCallbacksAndMessages(null)
        stopSpeechRecognizer(keepAllowed = false)

        try {
            cameraProvider?.unbindAll()
        } catch (_: Throwable) {
        }
        cameraProvider = null

        try {
            cameraExecutor?.shutdownNow()
        } catch (_: Throwable) {
        }
        cameraExecutor = null

        synchronized(landmarkerLock) {
            try {
                handLandmarker?.close()
            } catch (_: Throwable) {
            }
            handLandmarker = null
        }
        poseDetector.reset()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "VYOM Unlock Wake Window",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Temporary 10-second wake listener after unlocking your device."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openPi = PendingIntent.getActivity(
            this,
            5101,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            5102,
            Intent(this, AutoWakeForegroundService::class.java).apply {
                action = ACTION_STOP_WAKE_WINDOW
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("VYOM Wake Window Active")
            .setContentText("Listening briefly for “VYOM” or hand wake gesture")
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Dismiss",
                stopPi,
            )
            .build()
    }

    companion object {
        private const val TAG = "AutoWakeService"
        const val ACTION_START_WAKE_WINDOW = "com.example.accessibility.ACTION_START_WAKE_WINDOW"
        const val ACTION_STOP_WAKE_WINDOW = "com.example.accessibility.ACTION_STOP_WAKE_WINDOW"
        const val EXTRA_WANT_VOICE = "extra_want_voice"
        const val EXTRA_WANT_HAND = "extra_want_hand"
        private const val CHANNEL_ID = "zio_auto_wake_unlock_channel"
        private const val NOTIFICATION_ID = 4215

        @JvmStatic
        fun forceStop(context: android.content.Context) {
            try {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, AutoWakeForegroundService::class.java),
                )
            } catch (_: Throwable) {
            }
        }
    }
}
