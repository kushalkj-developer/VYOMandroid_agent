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
    const val KEY_AUTO_WAKE_EXTRA_AIR_GESTURES = "auto_wake_unlock_extra_air_gestures"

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

    @Volatile
    private var startedAirMouseForWakeWindow: Boolean = false

    private var pillOverlay: AutoWakeOverlayPill? = null
    private var countdownRunnable: Runnable? = null
    private var liveBannerDismissRunnable: Runnable? = null

    fun isAirMouseOwnedByWakeWindow(): Boolean = startedAirMouseForWakeWindow

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        loadConfigFromPrefs(ctx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE))
        AirHandMouseController.loadConfigFromPrefs(ctx)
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
            autoWakeExtraAirGestures = prefs.getBoolean(KEY_AUTO_WAKE_EXTRA_AIR_GESTURES, true),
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
            .putBoolean(KEY_AUTO_WAKE_EXTRA_AIR_GESTURES, normalized.autoWakeExtraAirGestures)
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

    /**
     * Called on every AirGestureEvent dispatched by AirCursorOverlayService:
     * TAP, HOLD, GRAB/DRAGGING, SCROLL, SWIPE, BACK, RECENTS, HOME.
     * Immediately promotes ARMED_WAKE_WINDOW -> ACTIVE_LIVE while keeping Air Hand Mouse running seamlessly.
     */
    fun onAirMouseGestureEvent(context: Context, event: AirGestureEvent) {
        if (event is AirGestureEvent.PowerOff) {
            onPowerOffGesture(context)
            return
        }
        if (_snapshot.value.state != AutoWakeState.ARMED_WAKE_WINDOW) return
        val ctx = context.applicationContext
        Log.d(TAG, "Auto-Wake gesture received during countdown: ${event.badgeLabel}")
        mainHandler.post {
            transitionToActiveLive(
                ctx,
                AutoWakeTriggerSource.HAND_GESTURE,
                keepRunningAirMouse = true,
            )
        }
    }

    /**
     * Immediately transitions Auto-Wake back to IDLE and stops AutoWakeForegroundService
     * without restarting camera/mic when the user holds the Power-Off sign (or idle guard fires).
     */
    fun onPowerOffGesture(context: Context) {
        val ctx = context.applicationContext
        mainHandler.post {
            countdownRunnable?.let { mainHandler.removeCallbacks(it) }
            countdownRunnable = null
            liveBannerDismissRunnable?.let { mainHandler.removeCallbacks(it) }
            liveBannerDismissRunnable = null
            startedAirMouseForWakeWindow = false
            stopWakeService(ctx)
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
    }

    /** Test-only helper for deterministic state machine assertions in Robolectric tests. */
    internal fun armForTest(
        context: Context,
        durationSeconds: Int = 10,
        ownedAirMouse: Boolean = true,
    ) {
        appContext = context.applicationContext
        startedAirMouseForWakeWindow = ownedAirMouse
        _snapshot.value = AutoWakeSnapshot(
            state = AutoWakeState.ARMED_WAKE_WINDOW,
            remainingSeconds = durationSeconds,
            totalSeconds = durationSeconds,
            voiceListeningActive = false,
            handWatchingActive = ownedAirMouse,
        )
    }

    /** Test-only helper to reset singleton state between Robolectric tests. */
    internal fun resetForTest() {
        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        countdownRunnable = null
        liveBannerDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        liveBannerDismissRunnable = null
        startedAirMouseForWakeWindow = false
        lastWindowEndedElapsedMs = 0L
        _config.value = AutoWakeConfig()
        _snapshot.value = AutoWakeSnapshot()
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
        val canTrackHand = cfg.handTriggerEnabled &&
            hasCam &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            modelReady &&
            !AirHandMouseController.state.value.running
        val wantOverlayHand = canTrackHand && hasOverlay
        val wantHeadlessHand = canTrackHand && !hasOverlay

        var blockedNote = ""
        if (cfg.handTriggerEnabled && hasCam && !modelReady) {
            blockedNote = "Hand model not cached yet — enable Air Hand Mouse once to download it."
        } else if (wantHeadlessHand) {
            blockedNote = "Headless hand wake active (grant Display Over Other Apps to show wake cursor)."
        }

        // Start full Air Hand Mouse directly when overlay is available, or delegate headless hand wake
        // to AutoWakeForegroundService when overlay permission isn't granted yet.
        var handStarted = false
        startedAirMouseForWakeWindow = false
        if (wantOverlayHand) {
            val forceExtra = cfg.autoWakeExtraAirGestures
            AirHandMouseController.loadConfigFromPrefs(context)
            try {
                handStarted = AirHandMouseController.startAirHandMouse(
                    context = context,
                    forWakeWindow = true,
                    forceExtraGestures = if (forceExtra) true else null,
                )
                startedAirMouseForWakeWindow = handStarted
            } catch (e: SecurityException) {
                Log.w(TAG, "Air Hand Mouse unlock start denied (SecurityException): ${e.message}")
                blockedNote = "Silent camera capture blocked by permission policy — tap Wake Now pill."
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Air Hand Mouse unlock start denied (IllegalStateException): ${e.message}")
                blockedNote = "Android blocked silent camera start — set Battery to Unrestricted or tap pill."
            } catch (t: Throwable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    t is android.app.ForegroundServiceStartNotAllowedException
                ) {
                    Log.w(TAG, "ForegroundServiceStartNotAllowedException starting Air Hand Mouse: ${t.message}")
                    blockedNote = "Android 14+ battery restriction blocked camera — set Battery to Unrestricted or tap pill."
                } else {
                    Log.w(TAG, "Failed to start Air Hand Mouse on unlock: ${t.message}")
                    blockedNote = "Silent hand tracking unavailable — tap Wake Now pill to activate."
                }
            }
        }

        _snapshot.value = AutoWakeSnapshot(
            state = AutoWakeState.ARMED_WAKE_WINDOW,
            remainingSeconds = durationSec,
            totalSeconds = durationSec,
            voiceListeningActive = wantVoice,
            handWatchingActive = handStarted || wantHeadlessHand,
            backgroundBlockedNote = blockedNote,
            lastSkipReason = "",
        )

        if (hasOverlay) {
            val pill = ensureOverlayPill(context)
            pill.show(_snapshot.value)
        }

        val startHeadlessHandInService = wantHeadlessHand && !handStarted
        if (wantVoice || startHeadlessHandInService) {
            val intent = Intent(context, AutoWakeForegroundService::class.java).apply {
                action = AutoWakeForegroundService.ACTION_START_WAKE_WINDOW
                putExtra(AutoWakeForegroundService.EXTRA_WANT_VOICE, wantVoice)
                putExtra(AutoWakeForegroundService.EXTRA_WANT_HAND, startHeadlessHandInService)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: SecurityException) {
                Log.w(TAG, "Background mic FGS blocked (SecurityException): ${e.message}")
                markVoiceStartBlocked(
                    "Silent mic capture blocked by permission policy — tap Wake Now pill.",
                )
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Background mic FGS blocked (IllegalStateException): ${e.message}")
                markVoiceStartBlocked(
                    "Android blocked silent mic capture — set Battery to Unrestricted or tap pill.",
                )
            } catch (t: Throwable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    t is android.app.ForegroundServiceStartNotAllowedException
                ) {
                    Log.w(TAG, "ForegroundServiceStartNotAllowedException on unlock mic: ${t.message}")
                    markVoiceStartBlocked(
                        "Android 14+ battery restriction blocked silent mic — set Battery to Unrestricted or tap pill.",
                    )
                } else {
                    Log.w(TAG, "Failed to start AutoWakeForegroundService: ${t.message}")
                    markVoiceStartBlocked(
                        "Silent mic start unavailable — tap Wake Now pill to activate.",
                    )
                }
            }
        }

        scheduleCountdownTick(context)
    }

    internal fun markVoiceStartBlocked(reason: String) {
        _snapshot.update {
            it.copy(
                voiceListeningActive = false,
                backgroundBlockedNote = reason,
            )
        }
        mainHandler.post {
            pillOverlay?.renderSnapshot(_snapshot.value)
        }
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

    private fun transitionToActiveLive(
        context: Context,
        source: AutoWakeTriggerSource,
        keepRunningAirMouse: Boolean = startedAirMouseForWakeWindow,
    ) {
        val cur = _snapshot.value
        if (cur.state != AutoWakeState.ARMED_WAKE_WINDOW) return

        countdownRunnable?.let { mainHandler.removeCallbacks(it) }
        countdownRunnable = null

        val wasAirMouseWakeOwned = startedAirMouseForWakeWindow
        startedAirMouseForWakeWindow = false

        // Stop temporary wake voice service FIRST so Live Voice gets clean mic hardware.
        stopWakeService(context)

        val liveSnapshot = cur.copy(
            state = AutoWakeState.ACTIVE_LIVE,
            remainingSeconds = 0,
            voiceListeningActive = false,
            handWatchingActive = keepRunningAirMouse || wasAirMouseWakeOwned,
            lastTriggerSource = source,
        )
        _snapshot.value = liveSnapshot
        pillOverlay?.renderSnapshot(liveSnapshot)

        playSubtleWakeFeedback(context)
        launchSelectedWakeAction(
            context = context,
            action = _config.value.actionOnWake,
            source = source,
            keepExistingAirMouse = keepRunningAirMouse || wasAirMouseWakeOwned,
        )

        // Swap pill briefly to "VYOM LIVE", then settle cleanly to IDLE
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

        val shouldStopAirMouse = startedAirMouseForWakeWindow
        startedAirMouseForWakeWindow = false

        stopWakeService(context)
        if (shouldStopAirMouse) {
            AirHandMouseController.stopAirHandMouse(context)
        }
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

    private fun launchSelectedWakeAction(
        context: Context,
        action: AutoWakeAction,
        source: AutoWakeTriggerSource,
        keepExistingAirMouse: Boolean,
    ) {
        when (action) {
            AutoWakeAction.VOICE_LIVE -> {
                if (source == AutoWakeTriggerSource.HAND_GESTURE && keepExistingAirMouse) {
                    // User deliberately triggered a hand gesture during the 10s window; keep Air Hand Mouse live.
                    startAirMouse(context, keepExisting = true)
                } else if (keepExistingAirMouse) {
                    // Stop wake-owned Air Hand Mouse if action is strictly Voice Live.
                    AirHandMouseController.stopAirHandMouse(context)
                }
                startVoiceLive(context)
            }
            AutoWakeAction.AIR_HAND_MOUSE -> startAirMouse(context, keepExisting = keepExistingAirMouse)
            AutoWakeAction.BOTH -> {
                startAirMouse(context, keepExisting = keepExistingAirMouse)
                startVoiceLive(context)
            }
        }
    }

    private fun startVoiceLive(context: Context) {
        _voiceLiveWakeRequests.tryEmit(Unit)
        LiveVoiceForegroundService.start(context, fromAssist = true)
    }

    private fun startAirMouse(context: Context, keepExisting: Boolean = false) {
        val forceExtra = if (_config.value.autoWakeExtraAirGestures) true else null
        if (keepExisting && (AirHandMouseController.state.value.running || AirHandMouseController.state.value.enabled)) {
            // Seamlessly keep the existing AirCursorOverlayService running while enforcing Extra Air Gestures if configured.
            AirHandMouseController.promoteRunningServiceToLive(context, forceExtraGestures = forceExtra)
            return
        }
        if (!AirHandMouseController.state.value.running) {
            AirHandMouseController.startAirHandMouse(
                context = context,
                forWakeWindow = false,
                forceExtraGestures = forceExtra,
            )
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
