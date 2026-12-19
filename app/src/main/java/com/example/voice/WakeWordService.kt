package com.example.voice

import android.media.AudioManager
import android.Manifest
import android.app.ActivityOptions
import android.app.KeyguardManager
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
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Locale

class WakeWordService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var receiverRegistered = false
    private var pausedForActiveListening = false
    private var consecutiveErrors = 0
    private var lastTriggerMs = 0L

    private val restartRunnable = Runnable {
        if (shouldListenNow()) {
            startStandbyRecognizer()
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    stopStandbyRecognizer()
                    updateStandbyNotification()
                }

                Intent.ACTION_USER_PRESENT,
                Intent.ACTION_SCREEN_ON,
                -> {
                    if (shouldListenNow()) {
                        scheduleRecognizerStart(200L)
                    } else {
                        stopStandbyRecognizer()
                    }
                    updateStandbyNotification()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
        registerScreenReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isWakeWordEnabled()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = buildStandbyNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID_STANDBY, notif, fgsType)

        when (intent?.action) {
            ACTION_STOP -> {
                stopStandbyRecognizer()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PAUSE_FOR_ACTIVE -> {
                pausedForActiveListening = true
                stopStandbyRecognizer()
            }

            ACTION_RESUME_STANDBY -> {
                pausedForActiveListening = false
                if (shouldListenNow()) {
                    scheduleRecognizerStart(250L)
                }
            }

            ACTION_REFRESH_CONFIG -> {
                pausedForActiveListening = WakeWordBus.isActiveListeningInApp
                if (shouldListenNow()) {
                    scheduleRecognizerStart(150L)
                } else {
                    stopStandbyRecognizer()
                }
            }

            else -> {
                pausedForActiveListening = WakeWordBus.isActiveListeningInApp
                if (shouldListenNow()) {
                    scheduleRecognizerStart(150L)
                }
            }
        }

        updateStandbyNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        stopStandbyRecognizer()
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenStateReceiver)
            } catch (_: Exception) {
                // Already unregistered.
            }
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun isWakeWordEnabled(): Boolean {
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        return prefs.getBoolean(WakeWordContract.KEY_WAKE_ENABLED, false)
    }

    private fun currentWakePhrase(): String {
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val raw = prefs.getString(WakeWordContract.KEY_WAKE_PHRASE, WakeWordContract.DEFAULT_WAKE_PHRASE)
            ?: WakeWordContract.DEFAULT_WAKE_PHRASE
        val clean = WakeWordMatcher.sanitizePhraseInput(raw)
        return clean.ifEmpty { WakeWordContract.DEFAULT_WAKE_PHRASE }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun isDeviceUnlocked(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        return interactive && !locked
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                stopStandbyRecognizer()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (shouldListenNow()) {
                    scheduleRecognizerStart(200L)
                }
            }
        }
    }

    private fun requestAudioFocusForStandby() {
        try {
            val am = getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build()
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(audioFocusChangeListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        } catch (_: Exception) {}
    }

    private fun abandonAudioFocusForStandby() {
        try {
            val am = getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build()
                am.abandonAudioFocusRequest(req)
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusChangeListener)
            }
        } catch (_: Exception) {}
    }

    private fun isPluggedIn(): Boolean {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = registerReceiver(null, filter)
            val status = batteryStatus?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                status == android.os.BatteryManager.BATTERY_STATUS_FULL
        } catch (_: Exception) {
            false
        }
    }

    private fun shouldListenNow(): Boolean {
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val autoDockOnCharge = prefs.getBoolean("display_auto_dock_on_charge", true)
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        val plugged = isPluggedIn()

        val screenOk = if (locked) (autoDockOnCharge && plugged) else interactive

        return isWakeWordEnabled() &&
            !pausedForActiveListening &&
            !WakeWordBus.isActiveListeningInApp &&
            hasMicPermission() &&
            screenOk &&
            SpeechRecognizer.isRecognitionAvailable(this)
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun scheduleRecognizerStart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun startStandbyRecognizer() {
        if (!shouldListenNow()) {
            stopStandbyRecognizer()
            return
        }
        stopStandbyRecognizer()
        requestAudioFocusForStandby()

        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(this)
        } catch (_: Exception) {
            abandonAudioFocusForStandby()
            return
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                if (!shouldListenNow()) return
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        stopStandbyRecognizer()
                    }

                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        scheduleRecognizerStart(250L)
                    }

                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    -> {
                        consecutiveErrors = 0
                        scheduleRecognizerStart(120L)
                    }

                    else -> {
                        consecutiveErrors += 1
                        val backoff = (600L * consecutiveErrors.coerceAtMost(5))
                        scheduleRecognizerStart(backoff)
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                consecutiveErrors = 0
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                checkForWakePhrase(text, allowFollowUpQuery = false)
            }

            override fun onResults(results: Bundle?) {
                consecutiveErrors = 0
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                val triggered = checkForWakePhrase(text, allowFollowUpQuery = true)
                if (!triggered && shouldListenNow()) {
                    scheduleRecognizerStart(300L)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            recognizer.startListening(intent)
        } catch (_: Exception) {
            abandonAudioFocusForStandby()
            scheduleRecognizerStart(1200L)
        }
    }

    private fun stopStandbyRecognizer() {
        mainHandler.removeCallbacks(restartRunnable)
        abandonAudioFocusForStandby()
        speechRecognizer?.let { rec ->
            try {
                rec.cancel()
                rec.destroy()
            } catch (_: Exception) {
                // Already destroyed.
            }
        }
        speechRecognizer = null
    }

    private fun checkForWakePhrase(transcript: String, allowFollowUpQuery: Boolean): Boolean {
        if (transcript.isBlank()) return false
        val phrase = currentWakePhrase()
        if (!WakeWordMatcher.matches(transcript, phrase)) return false

        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerMs < 2500L) return true
        lastTriggerMs = now

        val followUp = if (allowFollowUpQuery) {
            WakeWordMatcher.stripWakePhrase(transcript, phrase)
        } else {
            ""
        }
        onWakePhraseDetected(phrase, followUp)
        return true
    }

    private fun onWakePhraseDetected(phrase: String, followUpQuery: String) {
        // Yield the microphone immediately so MainActivity can start active listening cleanly.
        pausedForActiveListening = true
        stopStandbyRecognizer()
        updateStandbyNotification()

        WakeWordBus.emitWakeTriggered(phrase, followUpQuery)
        openVoiceOrbApp(phrase, followUpQuery)
    }

    private fun openVoiceOrbApp(phrase: String, followUpQuery: String) {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            putExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED, true)
            putExtra(WakeWordContract.EXTRA_WAKE_PHRASE, phrase)
            if (followUpQuery.isNotBlank()) {
                putExtra(WakeWordContract.EXTRA_WAKE_QUERY, followUpQuery)
            }
        }

        val hasOverlay = Settings.canDrawOverlays(this)
        if (hasOverlay) {
            try {
                startActivity(launchIntent)
                return
            } catch (_: Exception) {
                // Fall through to PendingIntent / heads-up alert.
            }
        }

        // Try direct start if app is currently foreground/exempt; also post heads-up action alert if blocked by OS BAL.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val opts = ActivityOptions.makeBasic().apply {
                    pendingIntentBackgroundActivityStartMode =
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
                val pi = PendingIntent.getActivity(
                    this,
                    REQUEST_CODE_WAKE_LAUNCH,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    opts.toBundle(),
                )
                pi.send()
            } else {
                startActivity(launchIntent)
            }
        } catch (_: Exception) {
            // OS blocked silent background launch; post heads-up notification below.
        }

        if (!hasOverlay) {
            postWakeDetectedNotification(launchIntent, phrase)
        }
    }

    private fun ensureNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val standbyChannel = NotificationChannel(
                CHANNEL_STANDBY,
                getString(R.string.wake_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                CHANNEL_ALERT,
                getString(R.string.wake_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            )
            manager.createNotificationChannel(standbyChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    private fun buildStandbyNotification(): Notification {
        val phrase = currentWakePhrase()
        val body = when {
            pausedForActiveListening -> getString(R.string.wake_notif_paused_body)
            !isDeviceUnlocked() -> getString(R.string.wake_notif_locked_body)
            else -> getString(R.string.wake_notif_listening_body, phrase)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_STANDBY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.wake_notif_listening_title))
            .setContentText(body)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(contentPi)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun updateStandbyNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIF_ID_STANDBY, buildStandbyNotification())
    }

    private fun postWakeDetectedNotification(launchIntent: Intent, phrase: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val pendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_WAKE_LAUNCH,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.wake_notif_detected_title, phrase))
            .setContentText(getString(R.string.wake_notif_detected_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        manager.notify(NOTIF_ID_DETECTED, notification)
    }

    companion object {
        const val ACTION_START = "com.example.voice.ACTION_WAKE_START"
        const val ACTION_STOP = "com.example.voice.ACTION_WAKE_STOP"
        const val ACTION_REFRESH_CONFIG = "com.example.voice.ACTION_WAKE_REFRESH"
        const val ACTION_PAUSE_FOR_ACTIVE = "com.example.voice.ACTION_WAKE_PAUSE"
        const val ACTION_RESUME_STANDBY = "com.example.voice.ACTION_WAKE_RESUME"

        private const val CHANNEL_STANDBY = "jarvis_wake_standby"
        private const val CHANNEL_ALERT = "jarvis_wake_alert"
        private const val NOTIF_ID_STANDBY = 4101
        private const val NOTIF_ID_DETECTED = 4102
        private const val REQUEST_CODE_OPEN = 5101
        private const val REQUEST_CODE_WAKE_LAUNCH = 5102

        fun startOrRefresh(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_REFRESH_CONFIG
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            context.stopService(intent)
        }

        fun pauseForActiveListening(context: Context) {
            val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
            if (!prefs.getBoolean(WakeWordContract.KEY_WAKE_ENABLED, false)) return
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_PAUSE_FOR_ACTIVE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun resumeStandby(context: Context) {
            val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
            if (!prefs.getBoolean(WakeWordContract.KEY_WAKE_ENABLED, false)) return
            val intent = Intent(context, WakeWordService::class.java).apply {
                action = ACTION_RESUME_STANDBY
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
