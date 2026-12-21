package com.example.accessibility

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.live.LiveSessionController
import com.example.live.LiveVoiceForegroundService
import com.example.system.HudSoundCue
import com.example.system.JarvisSoundCue
import com.example.system.JarvisSoundFx
import com.example.system.TactileHapticEngine
import com.example.system.TactilePattern
import com.example.voice.WakeWordBus
import com.example.voice.WakeWordContract
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Coordinates the optional "Auto-Wake on Unlock (10s Window)" state machine:
 * IDLE -> ARMED_WAKE_WINDOW -> ACTIVE_LIVE -> IDLE
 */
object AutoWakeController {

    private const val TAG = "AutoWakeController"

    const val KEY_AUTO_WAKE_ENABLED = "auto_wake_unlock_enabled"
    const val KEY_AUTO_WAKE_DURATION_SEC = "auto_wake_unlock_duration_sec"
    const val KEY_AUTO_WAKE_VOICE_TRIGGER = "auto_wake_unlock_voice_trigger"
    const val KEY_AUTO_WAKE_HAND_TRIGGER = "auto_wake_unlock_hand_trigger"
    const val KEY_AUTO_WAKE_ACTION = "auto_wake_unlock_action"
    const val KEY_AUTO_WAKE_SKIP_LOW_BATTERY = "auto_wake_unlock_skip_low_battery"

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _config = MutableStateFlow(AutoWakeConfig())
    val config: StateFlow<AutoWakeConfig> = _config.asStateFlow()

    private val _snapshot = MutableStateFlow(AutoWakeSnapshot())
    val snapshot: StateFlow<AutoWakeSnapshot> = _snapshot.asStateFlow()

    private val _voiceLiveWakeRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val voiceLiveWakeRequests: SharedFlow<Unit> = _voiceLiveWakeRequests.asSharedFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastWindowEndedElapsedMs: Long = 0L

    private var pillOverlay: AutoWakeOverlayPill? = null
    private var countdownRunnable: Runnable? = null
    private var liveBannerDismissRunnable: Runnable? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        loadConfigFromPrefs(ctx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE))
    }

    fun loadConfigFromPrefs(prefs: SharedPreferences): AutoWakeConfig {
        val loaded = AutoWakeConfig(
            enabled = prefs.getBoolean(KEY_AUTO_WAKE_ENABLED, false),
            windowDurationSeconds = prefs.getInt(
                KEY_AUTO_WAKE_DURATION_SEC,
                AutoWakeConfig.DEFAULT_WINDOW_SECONDS,
            ).coerceIn(AutoWakeConfig.MIN_WINDOW_SECONDS, AutoWakeConfig.MAX_WINDOW_SECONDS),
            voiceTriggerEnabled = prefs.getBoolean(KEY_AUTO_WAKE_VOICE_TRIGGER, true),
            handTriggerEnabled = prefs.getBoolean(KEY_AUTO_WAKE_HAND_TRIGGER, true),
            actionOnWake = AutoWakeAction.fromName(
                prefs.getString(KEY_AUTO_WAKE_ACTION, AutoWakeAction.BOTH.name),
            ),
            skipWhenLowBattery = prefs.getBoolean(KEY_AUTO_WAKE_SKIP_LOW_BATTERY, true),
        )
        _config.value = loaded
        return loaded
    }

    fun saveConfigToPrefs(prefs: SharedPreferences, next: AutoWakeConfig) {
        val normalized = next.copy(
            windowDurationSeconds = next.windowDurationSeconds.coerceIn(
                AutoWakeConfig.MIN_WINDOW_SECONDS,
                AutoWakeConfig.MAX_WINDOW_SECONDS,
            ),
        )
        prefs.edit()
            .putBoolean(KEY_AUTO_WAKE_ENABLED, normalized.enabled)
            .putInt(KEY_AUTO_WAKE_DURATION_SEC, normalized.windowDurationSeconds)
            .putBoolean(KEY_AUTO_WAKE_VOICE_TRIGGER, normalized.voiceTriggerEnabled)
            .putBoolean(KEY_AUTO_WAKE_HAND_TRIGGER, normalized.handTriggerEnabled)
            .putString(KEY_AUTO_WAKE_ACTION, normalized.actionOnWake.name)
            .putBoolean(KEY_AUTO_WAKE_SKIP_LOW_BATTERY, normalized.skipWhenLowBattery)
            .apply()
        _config.value = normalized
    }

    fun updateConfig(next: AutoWakeConfig) {
        _config.value = next.copy(
            windowDurationSeconds = next.windowDurationSeconds.coerceIn(
                AutoWakeConfig.MIN_WINDOW_SECONDS,
                AutoWakeConfig.MAX_WINDOW_SECONDS,
            ),
        )
        appContext?.let { ctx ->
            saveConfigToPrefs(
                ctx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE),
                _config.value,
            )
            if (!_config.value.enabled && _snapshot.value.state == AutoWakeState.ARMED_WAKE_WINDOW) {
                cancelWakeWindow(ctx, reason = "Auto-Wake disabled")
            }
        }
    }

    fun onUserUnlocked(context: Context) {
        val ctx = context.applicationContext
        init(ctx)

        val cfg = _config.value
        val curSnapshot = _snapshot.value
        val isVoiceActive = LiveSessionController.snapshot.value.isServiceRunning ||
            WakeWordBus.isActiveListeningInApp
        val isAirMouseActive = AirHandMouseController.state.value.running ||
            AirHandMouseController.state.value.enabled
        val audioMode = try {
            (ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode
                ?: AudioManager.MODE_NORMAL
        } catch (_: Throwable) {
            AudioManager.MODE_NORMAL
        }
        val batteryPct = readBatteryPercent(ctx)
        val nowMs = SystemClock.elapsedRealtime()

        val skip = AutoWakePolicy.evaluateUnlockEligibility(
            config = cfg,
            currentState = curSnapshot.state,
            isVoiceLiveActive = isVoiceActive,
            isAirHandMouseActive = isAirMouseActive,
            audioMode = audioMode,
            nowElapsedMs = nowMs,
            lastWindowEndedElapsedMs = lastWindowEndedElapsedMs,
            batteryPercent = batteryPct,
        )

        if (skip != AutoWakePolicy.SkipReason.NONE) {
            Log.d(TAG, "Unlock wake skipped: ${skip.label}")
            _snapshot.update { it.copy(lastSkipReason = skip.label) }
            return
        }

        mainHandler.post {
            enterArmedWakeWindow(ctx, cfg)
        }
    }

    fun onScreenOff(context: Context) {
        val ctx = context.applicationContext
        if (_snapshot.value.state == AutoWakeState.ARMED_WAKE_WINDOW) {
            mainHandler.post {
                cancelWakeWindow(ctx, reason = "Screen off")
            }
        }
    }

    fun dismissWakeWindow(context: Context) {
        val ctx = context.applicationContext
        mainHandler.post {
            cancelWakeWindow(ctx, reason = "Dismissed")
        }
    }

    fun triggerWakeNow(
        context: Context,
        source: AutoWakeTriggerSource,
    ) {
        val ctx = context.applicationContext
        mainHandler.post {
            transitionToActiveLive(ctx, source)
        }
    }

    fun reportSensorState(
        voiceListening: Boolean? = null,
        handWatching: Boolean? = null,
        blockedNote: String? = null,
    ) {
        _snapshot.update { cur ->
            cur.copy(
                voiceListeningActive = voiceListening ?: cur.voiceListeningActive,
                handWatchingActive = handWatching ?: cur.handWatchingActive,
                backgroundBlockedNote = blockedNote ?: cur.backgroundBlockedNote,
            )
        }
        val pill = pillOverlay
        if (pill != null) {
            mainHandler.post {
                pill.renderSnapshot(_snapshot.value)
            }
        }
    }

    private fun enterArmedWakeWindow(context: Context, cfg: AutoWakeConfig) {
        if (_snapshot.value.state != AutoWakeState.IDLE) return

        liveBannerDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        liveBannerDismissRunnable = null
        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        countdownRunnable = null

        val durationSec = cfg.windowDurationSeconds.coerceIn(
            AutoWakeConfig.MIN_WINDOW_SECONDS,
            AutoWakeConfig.MAX_WINDOW_SECONDS,
        )

        val hasOverlay = canDrawOverlays(context)
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        val speechAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Throwable) {
            false
        }
        val modelReady = HandLandmarkerModelManager.isModelReady(context)
        val wantVoice = cfg.voiceTriggerEnabled && hasMic && speechAvailable
        val wantHand = cfg.handTriggerEnabled &&
            hasCam &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            modelReady &&
            !AirHandMouseController.state.value.running

        var blockedNote = ""
        if (cfg.handTriggerEnabled && hasCam && !modelReady) {
            blockedNote = "Hand model not cached yet — enable Air Hand Mouse once to download it."
        }

        _snapshot.value = AutoWakeSnapshot(
            state = AutoWakeState.ARMED_WAKE_WINDOW,
            remainingSeconds = durationSec,
            totalSeconds = durationSec,
            voiceListeningActive = wantVoice,
            handWatchingActive = wantHand,
            backgroundBlockedNote = blockedNote,
            lastSkipReason = "",
        )

        if (hasOverlay) {
            val pill = ensureOverlayPill(context)
            pill.show(_snapshot.value)
        }

        // Start temporary wake foreground service when voice or hand capture is requested.
        if (wantVoice || wantHand) {
            val intent = Intent(context, AutoWakeForegroundService::class.java).apply {
                action = AutoWakeForegroundService.ACTION_START_WAKE_WINDOW
                putExtra(AutoWakeForegroundService.EXTRA_WANT_VOICE, wantVoice)
                putExtra(AutoWakeForegroundService.EXTRA_WANT_HAND, wantHand)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: SecurityException) {
                Log.w(TAG, "Background mic/camera FGS blocked (SecurityException): ${e.message}")
                markBackgroundStartBlocked(
                    "Silent background capture blocked by permission policy — tap Wake Now pill.",
                )
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Background mic/camera FGS blocked (IllegalStateException): ${e.message}")
                markBackgroundStartBlocked(
                    "Android blocked silent background capture — set Battery to Unrestricted or tap pill.",
                )
            } catch (t: Throwable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    t is android.app.ForegroundServiceStartNotAllowedException
                ) {
                    Log.w(TAG, "ForegroundServiceStartNotAllowedException on unlock: ${t.message}")
                    markBackgroundStartBlocked(
                        "Android 14+ battery restriction blocked silent capture — set Battery to Unrestricted or tap pill.",
                    )
                } else {
                    Log.w(TAG, "Failed to start AutoWakeForegroundService: ${t.message}")
                    markBackgroundStartBlocked(
                        "Silent sensor start unavailable — tap Wake Now pill to activate.",
                    )
                }
            }
        }

        scheduleCountdownTick(context)
    }

    internal fun markBackgroundStartBlocked(reason: String) {
        _snapshot.update {
            it.copy(
                voiceListeningActive = false,
                handWatchingActive = false,
                backgroundBlockedNote = reason,
            )
        }
        mainHandler.post {
            pillOverlay?.renderSnapshot(_snapshot.value)
        }
    }

    private fun scheduleCountdownTick(context: Context) {
        val tick = object : Runnable {
            override fun run() {
                val cur = _snapshot.value
                if (cur.state != AutoWakeState.ARMED_WAKE_WINDOW) return
                val nextSec = cur.remainingSeconds - 1
                if (nextSec <= 0) {
                    cancelWakeWindow(context, reason = "Window timed out")
                } else {
                    val updated = cur.copy(remainingSeconds = nextSec)
                    _snapshot.value = updated
                    pillOverlay?.renderSnapshot(updated)
                    mainHandler.postDelayed(this, 1_000L)
                }
            }
        }
        countdownRunnable = tick
        mainHandler.postDelayed(tick, 1_000L)
    }

    private fun transitionToActiveLive(context: Context, source: AutoWakeTriggerSource) {
        val cur = _snapshot.value
        if (cur.state != AutoWakeState.ARMED_WAKE_WINDOW) return

        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        countdownRunnable = null

        // Stop temporary wake service and sensors FIRST so Live Voice / Air Mouse get clean hardware.
        stopWakeService(context)

        val liveSnapshot = cur.copy(
            state = AutoWakeState.ACTIVE_LIVE,
            remainingSeconds = 0,
            voiceListeningActive = false,
            handWatchingActive = false,
            lastTriggerSource = source,
        )
        _snapshot.value = liveSnapshot
        pillOverlay?.renderSnapshot(liveSnapshot)

        playSubtleWakeFeedback(context)
        launchSelectedWakeAction(context, _config.value.actionOnWake)

        // Swap pill briefly to "Z.I.O LIVE", then settle cleanly to IDLE
        val dismiss = Runnable {
            pillOverlay?.hide()
            lastWindowEndedElapsedMs = SystemClock.elapsedRealtime()
            _snapshot.update {
                it.copy(
                    state = AutoWakeState.IDLE,
                    remainingSeconds = 0,
                    voiceListeningActive = false,
                    handWatchingActive = false,
                )
            }
        }
        liveBannerDismissRunnable = dismiss
        mainHandler.postDelayed(dismiss, 900L)
    }

    private fun cancelWakeWindow(context: Context, reason: String) {
        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        countdownRunnable = null
        liveBannerDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        liveBannerDismissRunnable = null

        stopWakeService(context)
        pillOverlay?.hide()
        lastWindowEndedElapsedMs = SystemClock.elapsedRealtime()

        Log.d(TAG, "Auto-Wake window closed ($reason)")
        _snapshot.update {
            it.copy(
                state = AutoWakeState.IDLE,
                remainingSeconds = 0,
                voiceListeningActive = false,
                handWatchingActive = false,
            )
        }
    }

    private fun launchSelectedWakeAction(context: Context, action: AutoWakeAction) {
        when (action) {
            AutoWakeAction.VOICE_LIVE -> startVoiceLive(context)
            AutoWakeAction.AIR_HAND_MOUSE -> startAirMouse(context)
            AutoWakeAction.BOTH -> {
                startAirMouse(context)
                startVoiceLive(context)
            }
        }
    }

    private fun startVoiceLive(context: Context) {
        _voiceLiveWakeRequests.tryEmit(Unit)
        LiveVoiceForegroundService.start(context, fromAssist = true)
    }

    private fun startAirMouse(context: Context) {
        if (!AirHandMouseController.state.value.running) {
            AirHandMouseController.startAirHandMouse(context)
        }
    }

    private fun stopWakeService(context: Context) {
        try {
            context.stopService(Intent(context, AutoWakeForegroundService::class.java))
        } catch (_: Throwable) {
        }
    }

    private fun playSubtleWakeFeedback(context: Context) {
        try {
            TactileHapticEngine.perform(context, TactilePattern.ORB_WAKE, enabled = true)
            val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            val sfxEnabled = prefs.getBoolean("audio_sound_fx_enabled", true)
            val hudPack = HudSoundCue.WAKE_CHIME
            val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inCall = (audioMgr?.mode ?: AudioManager.MODE_NORMAL) != AudioManager.MODE_NORMAL
            if (sfxEnabled && !inCall) {
                JarvisSoundFx.play(JarvisSoundCue.WAKE, enabled = true)
            } else {
                // Keep subtle fallback cue harmless
                Log.d(TAG, "Wake chime skipped ($hudPack, inCall=$inCall)")
            }
        } catch (_: Throwable) {
        }
    }

    private fun ensureOverlayPill(context: Context): AutoWakeOverlayPill {
        return pillOverlay ?: AutoWakeOverlayPill(
            context = context,
            onWakeNow = { triggerWakeNow(context, AutoWakeTriggerSource.MANUAL_TAP) },
            onDismiss = { dismissWakeWindow(context) },
        ).also { pillOverlay = it }
    }

    private fun canDrawOverlays(context: Context): Boolean =
        try {
            Settings.canDrawOverlays(context)
        } catch (_: Throwable) {
            false
        }

    private fun readBatteryPercent(context: Context): Int {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (cap in 0..100) return cap
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100) / scale else 100
        } catch (_: Throwable) {
            100
        }
    }
}
