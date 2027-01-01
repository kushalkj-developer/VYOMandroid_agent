package com.example.live

import android.Manifest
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
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.system.HudSoundCue
import com.example.system.HudSoundEngine
import com.example.system.SoundPack
import com.example.system.WhisperSfxBehavior
import com.example.voice.EncryptedApiKeyStore
import com.example.voice.JarvisAssistantRepository
import com.example.voice.JarvisNeuralTtsClient
import com.example.voice.JarvisTtsEngine
import com.example.voice.SwitchOffWordContract
import com.example.voice.SwitchOffWordMatcher
import com.example.voice.VoiceStyleDeliveryEngine
import com.example.voice.WakeWordContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Play-policy compliant Android 14+ microphone foreground service keeping VYOM Live Mode
 * alive across app switches and screen lock, driving the ongoing notification and the
 * compact [LowerScreenOrbOverlay].
 *
 * NEVER started from BOOT_COMPLETED — launched exclusively from user actions (Live Mode button,
 * Power-Button Assistant trigger, visible overlay, or Quick Settings tile).
 */
class LiveVoiceForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var snapshotCollectorJob: Job? = null
    private var overlay: LowerScreenOrbOverlay? = null
    private var receiverRegistered = false
    private var modeListener: AudioManager.OnModeChangedListener? = null
    private var lastNotificationPhase: LiveSessionPhase? = null

    private var wakeLock: android.os.PowerManager.WakeLock? = null

    // Standalone engine used only when launched cold (e.g. from Power Button with no ViewModel attached).
    private var standaloneRecognizer: SpeechRecognizer? = null
    private var standaloneTts: JarvisTtsEngine? = null
    private var standaloneNeuralTts: JarvisNeuralTtsClient? = null
    private var standaloneRepo: JarvisAssistantRepository? = null
    private var standaloneTurnJob: Job? = null

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    LiveSessionController.onScreenOff()
                    if (!LiveSessionController.hasAttachedHost() &&
                        !LiveSessionController.snapshot.value.overlaySettings.keepLiveRunningWhenScreenOff
                    ) {
                        stopStandaloneRecognition()
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    LiveSessionController.onScreenOn()
                    com.example.system.UnlockBriefingEngine.onScreenOn(this@LiveVoiceForegroundService)
                    if (!LiveSessionController.hasAttachedHost() &&
                        LiveSessionController.snapshot.value.phase == LiveSessionPhase.LISTENING
                    ) {
                        startStandaloneRecognitionIfNeeded()
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    com.example.system.UnlockBriefingEngine.onUserUnlocked(this@LiveVoiceForegroundService)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            wakeLock = powerManager.newWakeLock(
                android.os.PowerManager.PARTIAL_WAKE_LOCK,
                "VYOM:LiveVoiceWakeLock",
            ).apply {
                acquire(4 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {}

        ensureNotificationChannel()
        val settings = LiveSessionController.loadOverlaySettings(this)
        LiveSessionController.setOverlaySettings(settings)
        LiveSessionController.setOverlayPermission(canDrawOverlaysSafe())
        LiveSessionController.onServiceShutdownRequested = {
            tearDownAndStopSelf()
        }

        overlay = LowerScreenOrbOverlay(
            context = this,
            onOrbTap = {
                LiveSessionController.bargeInOrToggleMute()
                if (!LiveSessionController.hasAttachedHost()) {
                    syncStandaloneAudioToPhase(LiveSessionController.snapshot.value.phase)
                }
            },
            onMuteToggle = {
                LiveSessionController.toggleMute()
                if (!LiveSessionController.hasAttachedHost()) {
                    syncStandaloneAudioToPhase(LiveSessionController.snapshot.value.phase)
                }
            },
            onEndLive = {
                if (!LiveSessionController.handleNotificationAction(LiveSessionController.ACTION_END_LIVE)) {
                    tearDownAndStopSelf()
                }
            },
            onOpenFullApp = {
                openFullLiveApp()
            },
            onOrbLongPress = {
                com.example.system.TactileHapticEngine.perform(
                    this,
                    com.example.system.TactilePattern.ORB_WAKE,
                )
                val dictationIntent = Intent(this, com.example.MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                    )
                    putExtra(com.example.system.JarvisQuickTileService.EXTRA_START_DICTATION, true)
                }
                startActivity(dictationIntent)
            },
        )

        registerSystemHooks()
        snapshotCollectorJob = serviceScope.launch {
            LiveSessionController.snapshot.collectLatest { snap ->
                overlay?.updateSnapshot(snap)
                if (snap.phase != lastNotificationPhase && snap.isServiceRunning) {
                    lastNotificationPhase = snap.phase
                    updateForegroundNotification(snap.phase)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        // Handle quick-action intents directly from notification buttons.
        if (action == LiveSessionController.ACTION_TOGGLE_MUTE) {
            LiveSessionController.handleNotificationAction(action)
            if (!LiveSessionController.hasAttachedHost()) {
                syncStandaloneAudioToPhase(LiveSessionController.snapshot.value.phase)
            }
            return START_NOT_STICKY
        }

        if (action == LiveSessionController.ACTION_END_LIVE) {
            LiveSessionController.setMicSessionActive(false)
            LiveSessionController.handleNotificationAction(action)
            tearDownAndStopSelf(endedByAutoOff = false)
            return START_NOT_STICKY
        }

        // Strict single-mic-owner belt-and-suspenders guard before opening Stage-2 mic.
        com.example.voice.SherpaWakeWordController.onStage2LiveStarting(this)

        // Immediately promote to foreground with microphone type per Android 14+ requirements.
        val initialPhase = if (LiveSessionController.snapshot.value.phase == LiveSessionPhase.IDLE ||
            LiveSessionController.snapshot.value.phase == LiveSessionPhase.STOPPED
        ) {
            LiveSessionPhase.LISTENING
        } else {
            LiveSessionController.snapshot.value.phase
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
                buildNotification(initialPhase),
                fgsType,
            )
        } catch (_: Exception) {
            // If OS denies mic FGS start (e.g. missing permission), fail cleanly.
            tearDownAndStopSelf()
            return START_NOT_STICKY
        }

        LiveSessionController.setOverlaySettings(LiveSessionController.loadOverlaySettings(this))
        LiveSessionController.setOverlayPermission(canDrawOverlaysSafe())

        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val presetId = prefs.getString("voice_active_preset_id", "british_butler").orEmpty()
        val preset = VoiceStyleDeliveryEngine.findPreset(presetId) ?: VoiceStyleDeliveryEngine.defaultPreset()
        LiveSessionController.setWhisperMode(preset.muteHudChimes)

        if (action == LiveSessionController.ACTION_START_FROM_ASSIST) {
            LiveSessionController.setAppLiveScreenVisible(false)
        }
        LiveSessionController.startSession(
            hasOverlayPermission = canDrawOverlaysSafe(),
            isWhisperMode = preset.muteHudChimes,
        )
        overlay?.updateSnapshot(LiveSessionController.snapshot.value)

        // If no ViewModel is currently attached (cold launch from Wake/Power), run standalone loop;
        // otherwise notify attached ViewModel to begin Live listening when launched from Wake/Assist.
        if (!LiveSessionController.hasAttachedHost() && hasRecordAudioPermission()) {
            ensureStandaloneEngineInitialized()
            startStandaloneRecognitionIfNeeded()
        } else if (action == LiveSessionController.ACTION_START_FROM_ASSIST) {
            LiveSessionController.notifyHostStartLiveFromWake()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Exception) {}
        wakeLock = null

        LiveSessionController.onServiceShutdownRequested = null
        unregisterSystemHooks()
        stopStandaloneEngine()
        overlay?.hide()
        overlay = null
        snapshotCollectorJob?.cancel()
        serviceScope.cancel()
        LiveSessionController.setServiceRunning(false)
        super.onDestroy()
    }

    private fun tearDownAndStopSelf(endedByAutoOff: Boolean = false) {
        LiveSessionController.setMicSessionActive(false)
        mainHandler.removeCallbacksAndMessages(null)
        stopStandaloneEngine()
        overlay?.hide()
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
            // Already stopped.
        }
        LiveSessionController.setServiceRunning(false)
        com.example.voice.SherpaWakeWordController.onStage2LiveEnded(
            context = applicationContext,
            endedByAutoOff = endedByAutoOff,
        )
        stopSelf()
    }

    private fun registerSystemHooks() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(this, systemEventReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am != null) {
            val listener = AudioManager.OnModeChangedListener { mode ->
                val ownLiveScreenShareCommunication =
                    mode == AudioManager.MODE_IN_COMMUNICATION && ScreenShareBus.isActive.value
                val inCall = mode == AudioManager.MODE_RINGTONE ||
                    mode == AudioManager.MODE_IN_CALL ||
                    (mode == AudioManager.MODE_IN_COMMUNICATION && !ownLiveScreenShareCommunication)
                if (inCall) {
                    LiveSessionController.pauseForIncomingCall()
                    if (!LiveSessionController.hasAttachedHost()) stopStandaloneRecognition()
                } else if (!ownLiveScreenShareCommunication) {
                    LiveSessionController.resumeFromCall()
                    if (!LiveSessionController.hasAttachedHost() &&
                        LiveSessionController.snapshot.value.phase == LiveSessionPhase.LISTENING
                    ) {
                        startStandaloneRecognitionIfNeeded()
                    }
                }
            }
            modeListener = listener
            try {
                am.addOnModeChangedListener(mainExecutor, listener)
            } catch (_: Exception) {
                modeListener = null
            }
        }
    }

    private fun unregisterSystemHooks() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(systemEventReceiver)
            } catch (_: Exception) {
                // Already unregistered.
            }
            receiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            modeListener?.let {
                try {
                    am?.removeOnModeChangedListener(it)
                } catch (_: Exception) {
                    // Already removed.
                }
            }
            modeListener = null
        }
    }

    private fun ensureStandaloneEngineInitialized() {
        if (standaloneRepo != null) return
        val keyStore = EncryptedApiKeyStore(this)
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        standaloneRepo = JarvisAssistantRepository(
            projectSlotKeyProvider = { slot -> keyStore.loadSlotKey(slot.slotId) },
            projectSlotModelProvider = { slot ->
                val available = com.example.voice.GeminiModelSelector.deduplicateModels(
                    com.example.voice.GeminiModelSelector.decodeModelsJson(
                        prefs.getString("ai_available_gemini_models_json", null),
                    ),
                )
                val saved = prefs.getString("vyom_project_model_${slot.slotId}", "").orEmpty()
                com.example.voice.VyomProjectSlotModelResolver.resolveForSlot(
                    slot = slot,
                    savedSelection = saved,
                    availableModels = available,
                ).effectiveModelId
            },
            slotModelProvider = { slot -> prefs.getString(slot.storageKey, "").orEmpty() },
            availableModelsProvider = {
                com.example.voice.GeminiModelSelector.deduplicateModels(
                    com.example.voice.GeminiModelSelector.decodeModelsJson(
                        prefs.getString("ai_available_gemini_models_json", null),
                    ),
                )
            },
            onModelsFetched = { fetched ->
                val deduped = com.example.voice.GeminiModelSelector.deduplicateModels(fetched)
                prefs.edit()
                    .putString("ai_available_gemini_models_json", com.example.voice.GeminiModelSelector.encodeModelsJson(deduped))
                    .putLong("ai_models_last_refreshed", System.currentTimeMillis())
                    .apply()
            },
        )
        standaloneTts = JarvisTtsEngine(
            context = this,
            onQueueFinished = {
                if (LiveSessionController.isMicAllowed() &&
                    !LiveSessionController.hasAttachedHost() &&
                    LiveSessionController.snapshot.value.phase == LiveSessionPhase.SPEAKING
                ) {
                    LiveSessionController.transitionTo(LiveSessionPhase.LISTENING, "Listening…")
                    startStandaloneRecognitionIfNeeded()
                }
            },
            onWordPulse = {
                LiveSessionController.updateAudioLevel(65f)
            },
        )
        standaloneNeuralTts = JarvisNeuralTtsClient(
            context = this,
            onSpeakingChanged = { speaking ->
                if (speaking && LiveSessionController.isMicAllowed()) {
                    LiveSessionController.transitionTo(LiveSessionPhase.SPEAKING)
                }
            },
            onAudioLevel = { level -> LiveSessionController.updateAudioLevel(level) },
            onQueueFinished = {
                if (LiveSessionController.isMicAllowed() &&
                    !LiveSessionController.hasAttachedHost() &&
                    LiveSessionController.snapshot.value.phase == LiveSessionPhase.SPEAKING
                ) {
                    LiveSessionController.transitionTo(LiveSessionPhase.LISTENING, "Listening…")
                    startStandaloneRecognitionIfNeeded()
                }
            },
            onFallbackSpeak = { fallback ->
                if (LiveSessionController.isMicAllowed()) {
                    standaloneTts?.enqueueChunk(fallback, flushExisting = false)
                }
            },
            api4KeyProvider = { keyStore.loadSlotKey(com.example.vyomcore.VyomApiProjectSlot.CHAT.slotId) },
        )
    }

    private fun syncStandaloneAudioToPhase(phase: LiveSessionPhase) {
        when (phase) {
            LiveSessionPhase.MUTED -> {
                stopStandaloneRecognition()
                standaloneTts?.stop()
                standaloneNeuralTts?.stop()
            }
            LiveSessionPhase.LISTENING -> {
                standaloneTts?.stop()
                standaloneNeuralTts?.stop()
                startStandaloneRecognitionIfNeeded()
            }
            LiveSessionPhase.STOPPED,
            LiveSessionPhase.IDLE,
            -> tearDownAndStopSelf()
            else -> Unit
        }
    }

    private fun startStandaloneRecognitionIfNeeded() {
        if (!LiveSessionController.isMicAllowed()) return
        if (!hasRecordAudioPermission() || !SpeechRecognizer.isRecognitionAvailable(this)) return
        if (LiveSessionController.snapshot.value.phase != LiveSessionPhase.LISTENING) return
        stopStandaloneRecognition()
        mainHandler.post {
            if (!LiveSessionController.isMicAllowed()) return@post
            if (LiveSessionController.snapshot.value.phase != LiveSessionPhase.LISTENING) return@post
            try {
                val rec = SpeechRecognizer.createSpeechRecognizer(this)
                standaloneRecognizer = rec
                rec.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f * 100f).coerceIn(0f, 100f)
                        LiveSessionController.updateAudioLevel(norm)
                    }
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        LiveSessionController.updateAudioLevel(0f)
                    }
                    override fun onError(error: Int) {
                        if (LiveSessionController.isMicAllowed() &&
                            LiveSessionController.snapshot.value.phase == LiveSessionPhase.LISTENING &&
                            !LiveSessionController.hasAttachedHost()
                        ) {
                            mainHandler.postDelayed({ startStandaloneRecognitionIfNeeded() }, 350L)
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        if (!LiveSessionController.isMicAllowed()) return
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        if (partial.isNotBlank()) LiveSessionController.updateCaption(partial)
                    }
                    override fun onResults(results: Bundle?) {
                        if (!LiveSessionController.isMicAllowed()) return
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (text.isEmpty()) {
                            mainHandler.postDelayed({ startStandaloneRecognitionIfNeeded() }, 200L)
                            return
                        }
                        handleStandaloneUtterance(text)
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                rec.startListening(intent)
            } catch (_: Exception) {
                // Retry gracefully on next user trigger.
            }
        }
    }

    private fun handleStandaloneUtterance(text: String) {
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val primaryAutoOff = prefs.getString(
            WakeWordContract.KEY_AUTO_OFF_PRIMARY_PHRASE,
            WakeWordContract.DEFAULT_AUTO_OFF_PHRASE,
        ).orEmpty()
        val disabledDefaults = prefs.getStringSet(SwitchOffWordContract.KEY_DISABLED_DEFAULT_SWITCH_OFF, emptySet()) ?: emptySet()
        val customWords = SwitchOffWordMatcher.decodeCustomWords(prefs.getString(SwitchOffWordContract.KEY_CUSTOM_SWITCH_OFF_JSON, null))
        val matchedOff = SwitchOffWordMatcher.findMatchingSwitchOffWord(
            transcript = text,
            disabledDefaults = disabledDefaults,
            customWords = customWords,
            primaryAutoOffPhrase = primaryAutoOff,
        )
        if (matchedOff != null) {
            LiveSessionController.setMicSessionActive(false)
            standaloneTurnJob?.cancel()
            standaloneTurnJob = null
            standaloneTts?.stop()
            standaloneNeuralTts?.stop()
            overlay?.hide()
            LiveSessionController.endSession("Auto-off word: \"$matchedOff\"")
            tearDownAndStopSelf(endedByAutoOff = true)
            return
        }

        stopStandaloneRecognition()
        LiveSessionController.transitionTo(LiveSessionPhase.THINKING, text)
        standaloneTurnJob?.cancel()
        standaloneTurnJob = serviceScope.launch {
            try {
                val repo = standaloneRepo ?: return@launch
                val presetId = prefs.getString("voice_active_preset_id", "british_butler").orEmpty()
                val preset = VoiceStyleDeliveryEngine.findPreset(presetId) ?: VoiceStyleDeliveryEngine.defaultPreset()
                val voiceName = prefs.getString("voice_active_voice_name", preset.recommendedGeminiVoice).orEmpty()
                    .ifBlank { preset.recommendedGeminiVoice }
                standaloneNeuralTts?.setVoiceName(voiceName)
                standaloneTts?.setOfflineVoiceParams(
                    voiceId = prefs.getString("voice_offline_voice_id", "").orEmpty(),
                    pitch = preset.offlinePitch,
                    speed = preset.offlineSpeed,
                    volume = preset.volumeScale,
                )
                val ctx = com.example.voice.AssistantRuntimeContext(
                    styleDirective = preset.geminiStyleDirective,
                    lowLatencyMode = true,
                )
                val res = repo.streamReply(
                    userMessage = text,
                    history = emptyList(),
                    context = ctx,
                    onAttemptReset = {},
                    onChunk = { _, accumulated ->
                        LiveSessionController.updateCaption(accumulated.takeLast(90))
                    },
                )
                val reply = res.text.trim()
                if (reply.isNotEmpty()) {
                    LiveSessionController.transitionTo(LiveSessionPhase.SPEAKING, reply.take(100))
                    standaloneTts?.beginTurnStream()
                    standaloneTts?.enqueueChunk(reply, flushExisting = true)
                    standaloneTts?.markTurnStreamComplete()
                } else {
                    LiveSessionController.transitionTo(LiveSessionPhase.LISTENING, "Listening…")
                    startStandaloneRecognitionIfNeeded()
                }
            } catch (_: Exception) {
                LiveSessionController.transitionTo(LiveSessionPhase.LISTENING, "Listening…")
                startStandaloneRecognitionIfNeeded()
            }
        }
    }

    private fun playSoftPowerDownCue() {
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val packName = prefs.getString("audio_sound_pack", SoundPack.MK2_JARVIS.name)
        val pack = SoundPack.entries.firstOrNull { it.name == packName } ?: SoundPack.MK2_JARVIS
        val whisperBehaviorName = prefs.getString("audio_whisper_sfx_behavior", WhisperSfxBehavior.MUTE_ALL.name)
        val whisperBehavior = WhisperSfxBehavior.entries.firstOrNull { it.name == whisperBehaviorName } ?: WhisperSfxBehavior.MUTE_ALL
        HudSoundEngine.play(
            context = this,
            cue = HudSoundCue.ERROR_ABORT,
            pack = pack,
            masterVolume = prefs.getFloat("audio_sfx_volume", 0.85f),
            globalFxEnabled = prefs.getBoolean("audio_sound_fx_enabled", true),
            cueToggleEnabled = true,
            isWhisperMode = LiveSessionController.snapshot.value.isWhisperMode,
            whisperBehavior = whisperBehavior,
            respectSilentMode = prefs.getBoolean("audio_respect_phone_silent_mode", true),
            hapticsEnabled = prefs.getBoolean("audio_haptic_feedback_enabled", true),
            isInCallOrCapturing = false,
        )
    }

    private fun stopStandaloneRecognition() {
        mainHandler.removeCallbacksAndMessages(null)
        val rec = standaloneRecognizer
        standaloneRecognizer = null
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
    }

    private fun stopStandaloneEngine() {
        mainHandler.removeCallbacksAndMessages(null)
        standaloneTurnJob?.cancel()
        standaloneTurnJob = null
        stopStandaloneRecognition()
        standaloneNeuralTts?.shutdown()
        standaloneNeuralTts = null
        standaloneTts?.shutdown()
        standaloneTts = null
        standaloneRepo = null
    }

    private fun openFullLiveApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            putExtra(EXTRA_OPEN_LIVE_MODE, true)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // Ignored.
        }
    }

    private fun canDrawOverlaysSafe(): Boolean =
        try {
            Settings.canDrawOverlays(this)
        } catch (_: Exception) {
            false
        }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VYOM Background Live Voice",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Ongoing status and controls while VYOM Live Mode is running in the background."
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun updateForegroundNotification(phase: LiveSessionPhase) {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        try {
            mgr.notify(NOTIF_ID, buildNotification(phase))
        } catch (_: Exception) {
            // Ignored.
        }
    }

    private fun buildNotification(phase: LiveSessionPhase): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(EXTRA_OPEN_LIVE_MODE, true)
        }
        val openPi = PendingIntent.getActivity(
            this,
            7301,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val muteIntent = Intent(this, LiveVoiceForegroundService::class.java).apply {
            action = LiveSessionController.ACTION_TOGGLE_MUTE
        }
        val mutePi = PendingIntent.getService(
            this,
            7302,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val endIntent = Intent(this, LiveVoiceForegroundService::class.java).apply {
            action = LiveSessionController.ACTION_END_LIVE
        }
        val endPi = PendingIntent.getService(
            this,
            7303,
            endIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val muteActionLabel = if (phase == LiveSessionPhase.MUTED) "Resume" else "Mute"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(LiveSessionController.notificationTitleForPhase(phase))
            .setContentText("Tap to open VYOM Live or use quick controls below")
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, muteActionLabel, mutePi)
            .addAction(0, "End Live", endPi)
            .build()
    }

    companion object {
        const val EXTRA_OPEN_LIVE_MODE = "com.example.live.EXTRA_OPEN_LIVE_MODE"
        private const val CHANNEL_ID = "zio_background_live_voice"
        private const val NOTIF_ID = 4208

        fun start(context: Context, fromAssist: Boolean = false) {
            val intent = Intent(context, LiveVoiceForegroundService::class.java).apply {
                action = if (fromAssist) {
                    LiveSessionController.ACTION_START_FROM_ASSIST
                } else {
                    LiveSessionController.ACTION_START_LIVE
                }
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Ignored if restricted by OS state.
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, LiveVoiceForegroundService::class.java))
            } catch (_: Exception) {
                // Already stopped.
            }
            LiveSessionController.setServiceRunning(false)
        }
    }
}
