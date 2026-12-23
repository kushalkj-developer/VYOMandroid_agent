package com.example.accessibility

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.system.HudSoundCue
import com.example.system.HudSoundEngine
import com.example.system.SoundPack
import com.example.system.TactileHapticEngine
import com.example.system.TactilePattern
import com.example.system.WhisperSfxBehavior
import com.example.voice.WakeWordContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AirHandMouseStatusSnapshot(
    val enabled: Boolean = false,
    val running: Boolean = false,
    val handDetected: Boolean = false,
    val isPinched: Boolean = false,
    val mode: AirHandMode = AirHandMode.CURSOR,
    val lastGestureLabel: String = "",
    val statusText: String = "Off",
    val modelState: HandLandmarkerModelState = HandLandmarkerModelState.NotDownloaded,
    val smoothingAlpha: Float = AirHandMouseConfig.DEFAULT_EMA_ALPHA,
    val pinchThreshold: Float = AirHandMouseConfig.DEFAULT_PINCH_THRESHOLD,
    val extraGesturesEnabled: Boolean = true,
    val powerOffSign: PowerOffSign = PowerOffSign.ROCK_ON,
    val powerOffProgress: Float = 0f,
    val noHandIdleTimeoutSeconds: Int = AirHandMouseConfig.DEFAULT_NO_HAND_IDLE_TIMEOUT_SEC,
)

/**
 * Shared state bus coordinating AirCursorOverlayService, HandLandmarkerModelManager,
 * AutoWakeController, and VoiceEngineViewModel / Access UI controls.
 */
object AirHandMouseController {

    const val PREF_SMOOTHING_ALPHA = "air_hand_mouse_smoothing_alpha"
    const val PREF_PINCH_THRESHOLD = "air_hand_mouse_pinch_threshold"
    const val PREF_EXTRA_GESTURES_ENABLED = "air_hand_mouse_extra_gestures"
    const val PREF_POWER_OFF_SIGN = "air_hand_mouse_power_off_sign"
    const val PREF_NO_HAND_IDLE_TIMEOUT_SEC = "air_hand_mouse_no_hand_idle_timeout_sec"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var downloadJob: Job? = null
    private var noHandIdleRunnable: Runnable? = null

    @Volatile
    private var hostContext: Context? = null

    @Volatile
    private var noHandSinceElapsedMs: Long = -1L

    private val _state = MutableStateFlow(AirHandMouseStatusSnapshot())
    val state: StateFlow<AirHandMouseStatusSnapshot> = _state.asStateFlow()

    fun loadConfigFromPrefs(context: Context): AirHandMouseConfig {
        val appContext = context.applicationContext
        hostContext = appContext
        val prefs = appContext.getSharedPreferences(
            WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return loadConfigFromPrefs(prefs)
    }

    fun loadConfigFromPrefs(prefs: SharedPreferences): AirHandMouseConfig {
        val alpha = prefs.getFloat(PREF_SMOOTHING_ALPHA, AirHandMouseConfig.DEFAULT_EMA_ALPHA)
            .coerceIn(0.10f, 0.45f)
        val threshold = prefs.getFloat(PREF_PINCH_THRESHOLD, AirHandMouseConfig.DEFAULT_PINCH_THRESHOLD)
            .coerceIn(0.030f, 0.095f)
        val extraEnabled = prefs.getBoolean(PREF_EXTRA_GESTURES_ENABLED, true)
        val powerOffSign = PowerOffSign.fromName(
            prefs.getString(PREF_POWER_OFF_SIGN, PowerOffSign.ROCK_ON.name),
        )
        val noHandIdleSec = AirHandNoHandIdleOption.fromSeconds(
            prefs.getInt(
                PREF_NO_HAND_IDLE_TIMEOUT_SEC,
                AirHandMouseConfig.DEFAULT_NO_HAND_IDLE_TIMEOUT_SEC,
            ),
        ).seconds
        _state.update {
            it.copy(
                smoothingAlpha = alpha,
                pinchThreshold = threshold,
                extraGesturesEnabled = extraEnabled,
                powerOffSign = powerOffSign,
                noHandIdleTimeoutSeconds = noHandIdleSec,
            )
        }
        return AirHandMouseConfig(
            margin = AirHandMouseConfig.DEFAULT_MARGIN,
            emaAlpha = alpha,
            deadzoneDp = AirHandMouseConfig.DEFAULT_DEADZONE_DP,
            pinchThreshold = threshold,
            extraGesturesEnabled = extraEnabled,
            powerOffSign = powerOffSign,
        )
    }

    fun saveConfigToPrefs(
        context: Context,
        smoothingAlpha: Float,
        pinchThreshold: Float,
        extraGesturesEnabled: Boolean,
        powerOffSign: PowerOffSign = _state.value.powerOffSign,
        noHandIdleTimeoutSeconds: Int = _state.value.noHandIdleTimeoutSeconds,
    ) {
        val appContext = context.applicationContext
        hostContext = appContext
        val prefs = appContext.getSharedPreferences(
            WakeWordContract.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        saveConfigToPrefs(
            prefs = prefs,
            smoothingAlpha = smoothingAlpha,
            pinchThreshold = pinchThreshold,
            extraGesturesEnabled = extraGesturesEnabled,
            powerOffSign = powerOffSign,
            noHandIdleTimeoutSeconds = noHandIdleTimeoutSeconds,
        )
    }

    fun saveConfigToPrefs(
        prefs: SharedPreferences,
        smoothingAlpha: Float,
        pinchThreshold: Float,
        extraGesturesEnabled: Boolean,
        powerOffSign: PowerOffSign = _state.value.powerOffSign,
        noHandIdleTimeoutSeconds: Int = _state.value.noHandIdleTimeoutSeconds,
    ) {
        val normalizedIdle = AirHandNoHandIdleOption.fromSeconds(noHandIdleTimeoutSeconds).seconds
        prefs.edit()
            .putFloat(PREF_SMOOTHING_ALPHA, smoothingAlpha.coerceIn(0.10f, 0.45f))
            .putFloat(PREF_PINCH_THRESHOLD, pinchThreshold.coerceIn(0.030f, 0.095f))
            .putBoolean(PREF_EXTRA_GESTURES_ENABLED, extraGesturesEnabled)
            .putString(PREF_POWER_OFF_SIGN, powerOffSign.name)
            .putInt(PREF_NO_HAND_IDLE_TIMEOUT_SEC, normalizedIdle)
            .apply()
    }

    /**
     * Always reloads persisted prefs first, then applies any explicit Intent extras.
     * Ensures background launches (e.g. Auto-Wake on Unlock) never lose extraGesturesEnabled,
     * powerOffSign, or noHandIdleTimeoutSeconds.
     */
    fun applyIntentOverridesAndLoadPrefs(context: Context, intent: Intent?): AirHandMouseConfig {
        val saved = loadConfigFromPrefs(context)
        val savedIdle = _state.value.noHandIdleTimeoutSeconds
        val alpha = if (intent != null && intent.hasExtra(AirCursorOverlayService.EXTRA_SMOOTHING_ALPHA)) {
            intent.getFloatExtra(AirCursorOverlayService.EXTRA_SMOOTHING_ALPHA, saved.emaAlpha)
                .coerceIn(0.10f, 0.45f)
        } else {
            saved.emaAlpha
        }
        val threshold = if (intent != null && intent.hasExtra(AirCursorOverlayService.EXTRA_PINCH_THRESHOLD)) {
            intent.getFloatExtra(AirCursorOverlayService.EXTRA_PINCH_THRESHOLD, saved.pinchThreshold)
                .coerceIn(0.030f, 0.095f)
        } else {
            saved.pinchThreshold
        }
        val extraEnabled = when {
            intent != null && intent.hasExtra(AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES) ->
                intent.getBooleanExtra(
                    AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES,
                    saved.extraGesturesEnabled,
                )
            intent != null && intent.hasExtra(AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED) ->
                intent.getBooleanExtra(
                    AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED,
                    saved.extraGesturesEnabled,
                )
            else -> saved.extraGesturesEnabled
        }
        val powerOffSign = if (intent != null && intent.hasExtra(AirCursorOverlayService.EXTRA_POWER_OFF_SIGN)) {
            PowerOffSign.fromName(intent.getStringExtra(AirCursorOverlayService.EXTRA_POWER_OFF_SIGN))
        } else {
            saved.powerOffSign
        }
        val noHandIdleSec = if (intent != null && intent.hasExtra(AirCursorOverlayService.EXTRA_NO_HAND_IDLE_TIMEOUT_SEC)) {
            AirHandNoHandIdleOption.fromSeconds(
                intent.getIntExtra(AirCursorOverlayService.EXTRA_NO_HAND_IDLE_TIMEOUT_SEC, savedIdle),
            ).seconds
        } else {
            savedIdle
        }
        val explicitEnableTrue = intent != null && (
            (intent.hasExtra(AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES) &&
                intent.getBooleanExtra(AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES, false)) ||
                (intent.hasExtra(AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED) &&
                    intent.getBooleanExtra(AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED, false))
            )
        if (explicitEnableTrue && !saved.extraGesturesEnabled) {
            saveConfigToPrefs(
                context = context,
                smoothingAlpha = alpha,
                pinchThreshold = threshold,
                extraGesturesEnabled = true,
                powerOffSign = powerOffSign,
                noHandIdleTimeoutSeconds = noHandIdleSec,
            )
        }
        _state.update {
            it.copy(
                smoothingAlpha = alpha,
                pinchThreshold = threshold,
                extraGesturesEnabled = extraEnabled,
                powerOffSign = powerOffSign,
                noHandIdleTimeoutSeconds = noHandIdleSec,
            )
        }
        if (_state.value.running && !_state.value.handDetected) {
            scheduleNoHandIdleTimerIfNeeded()
        }
        return AirHandMouseConfig(
            margin = AirHandMouseConfig.DEFAULT_MARGIN,
            emaAlpha = alpha,
            deadzoneDp = AirHandMouseConfig.DEFAULT_DEADZONE_DP,
            pinchThreshold = threshold,
            extraGesturesEnabled = extraEnabled,
            powerOffSign = powerOffSign,
        )
    }

    fun refreshModelState(context: Context) {
        hostContext = context.applicationContext
        if (downloadJob?.isActive == true) return
        val nextModelState = if (HandLandmarkerModelManager.isModelReady(context)) {
            HandLandmarkerModelState.Ready(HandLandmarkerModelManager.modelFile(context).absolutePath)
        } else {
            HandLandmarkerModelState.NotDownloaded
        }
        _state.update { it.copy(modelState = nextModelState) }
    }

    fun updateConfig(
        smoothingAlpha: Float,
        pinchThreshold: Float,
        extraGesturesEnabled: Boolean = _state.value.extraGesturesEnabled,
        powerOffSign: PowerOffSign = _state.value.powerOffSign,
        noHandIdleTimeoutSeconds: Int = _state.value.noHandIdleTimeoutSeconds,
        context: Context? = null,
    ) {
        val alpha = smoothingAlpha.coerceIn(0.10f, 0.45f)
        val threshold = pinchThreshold.coerceIn(0.030f, 0.095f)
        val normalizedIdle = AirHandNoHandIdleOption.fromSeconds(noHandIdleTimeoutSeconds).seconds
        _state.update {
            it.copy(
                smoothingAlpha = alpha,
                pinchThreshold = threshold,
                extraGesturesEnabled = extraGesturesEnabled,
                powerOffSign = powerOffSign,
                noHandIdleTimeoutSeconds = normalizedIdle,
            )
        }
        if (context != null) {
            saveConfigToPrefs(
                context = context,
                smoothingAlpha = alpha,
                pinchThreshold = threshold,
                extraGesturesEnabled = extraEnabledOrCurrent(extraGesturesEnabled),
                powerOffSign = powerOffSign,
                noHandIdleTimeoutSeconds = normalizedIdle,
            )
        }
        if (_state.value.running && !_state.value.handDetected) {
            scheduleNoHandIdleTimerIfNeeded()
        }
    }

    private fun extraEnabledOrCurrent(value: Boolean): Boolean = value

    fun currentConfig(): AirHandMouseConfig {
        val st = _state.value
        return AirHandMouseConfig(
            margin = AirHandMouseConfig.DEFAULT_MARGIN,
            emaAlpha = st.smoothingAlpha,
            deadzoneDp = AirHandMouseConfig.DEFAULT_DEADZONE_DP,
            pinchThreshold = st.pinchThreshold,
            extraGesturesEnabled = st.extraGesturesEnabled,
            powerOffSign = st.powerOffSign,
        )
    }

    fun startAirHandMouse(
        context: Context,
        forWakeWindow: Boolean = false,
        forceExtraGestures: Boolean? = null,
    ): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
            _state.update {
                it.copy(
                    enabled = false,
                    running = false,
                    powerOffProgress = 0f,
                    statusText = "Requires Android 9 (API 28) or higher.",
                )
            }
            return false
        }
        val appContext = context.applicationContext
        hostContext = appContext
        ZioGestureAccessibilityService.setHostContext(appContext)
        // Always hydrate from SharedPreferences before launching (especially from background unlock).
        val loaded = loadConfigFromPrefs(appContext)
        val idleSec = _state.value.noHandIdleTimeoutSeconds
        val cfg = if (forceExtraGestures == true) {
            saveConfigToPrefs(
                context = appContext,
                smoothingAlpha = loaded.emaAlpha,
                pinchThreshold = loaded.pinchThreshold,
                extraGesturesEnabled = true,
                powerOffSign = loaded.powerOffSign,
                noHandIdleTimeoutSeconds = idleSec,
            )
            loaded.copy(extraGesturesEnabled = true)
        } else {
            loaded
        }
        _state.update {
            it.copy(
                enabled = true,
                powerOffProgress = 0f,
                extraGesturesEnabled = cfg.extraGesturesEnabled,
            )
        }

        if (HandLandmarkerModelManager.isModelReady(appContext)) {
            _state.update {
                it.copy(
                    modelState = HandLandmarkerModelState.Ready(
                        HandLandmarkerModelManager.modelFile(appContext).absolutePath,
                    ),
                    statusText = if (forWakeWindow) "Wake window hand tracker armed…" else "Starting camera & reticle…",
                )
            }
            launchService(appContext, cfg, idleSec, forWakeWindow = forWakeWindow)
            return true
        }

        if (forWakeWindow) {
            _state.update {
                it.copy(
                    enabled = false,
                    statusText = "Hand model not cached yet.",
                )
            }
            return false
        }

        if (downloadJob?.isActive == true) return true
        downloadJob = scope.launch {
            _state.update {
                it.copy(
                    modelState = HandLandmarkerModelState.Downloading(0, 0L, -1L),
                    statusText = "Downloading Hand Landmarker model…",
                )
            }
            val result = HandLandmarkerModelManager.ensureModelDownloaded(appContext) { pct, down, total ->
                _state.update {
                    it.copy(
                        modelState = HandLandmarkerModelState.Downloading(pct, down, total),
                        statusText = "Downloading model… $pct%",
                    )
                }
            }
            result.fold(
                onSuccess = { file ->
                    _state.update {
                        it.copy(
                            modelState = HandLandmarkerModelState.Ready(file.absolutePath),
                            statusText = "Starting Air Hand Mouse…",
                        )
                    }
                    if (_state.value.enabled) {
                        val latestCfg = loadConfigFromPrefs(appContext)
                        launchService(
                            context = appContext,
                            config = latestCfg,
                            noHandIdleTimeoutSeconds = _state.value.noHandIdleTimeoutSeconds,
                            forWakeWindow = false,
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            enabled = false,
                            running = false,
                            powerOffProgress = 0f,
                            modelState = HandLandmarkerModelState.Error(
                                err.message ?: "Failed to download hand_landmarker.task",
                            ),
                            statusText = err.message ?: "Model download failed",
                        )
                    }
                },
            )
        }
        return true
    }

    fun stopAirHandMouse(context: Context, statusText: String = "Off") {
        cancelNoHandIdleTimer()
        downloadJob?.cancel()
        downloadJob = null
        val appContext = context.applicationContext
        hostContext = appContext
        _state.update {
            it.copy(
                enabled = false,
                running = false,
                handDetected = false,
                isPinched = false,
                powerOffProgress = 0f,
                mode = AirHandMode.CURSOR,
                statusText = statusText,
            )
        }
        AgentCursorController.updateAirMouseOwnership(false)
        val intent = Intent(appContext, AirCursorOverlayService::class.java).apply {
            action = AirCursorOverlayService.ACTION_STOP
        }
        try {
            appContext.stopService(intent)
        } catch (_: Exception) {
        }
    }

    /**
     * Complete battery-safe shutdown triggered by holding the selected Power-Off sign
     * (Rock-On / Peace for 1.2s) or by the no-hand idle auto-off guard.
     * Leaves `extraGesturesEnabled`, `powerOffSign`, and `noHandIdleTimeoutSeconds` persisted.
     */
    fun onPowerOffGesture(
        context: Context,
        reason: String = "Powered off",
        playFeedback: Boolean = true,
        stopOverlayService: Boolean = true,
    ) {
        cancelNoHandIdleTimer()
        downloadJob?.cancel()
        downloadJob = null
        val appContext = context.applicationContext
        hostContext = appContext

        if (playFeedback) {
            playPowerOffFeedback(appContext)
        }

        // Transition Auto-Wake back to IDLE and stop AutoWakeForegroundService if active.
        AutoWakeController.onPowerOffGesture(appContext)

        _state.update {
            it.copy(
                enabled = false,
                running = false,
                handDetected = false,
                isPinched = false,
                powerOffProgress = 0f,
                mode = AirHandMode.CURSOR,
                lastGestureLabel = AirGestureEvent.PowerOff.badgeLabel,
                statusText = reason,
            )
        }
        AgentCursorController.updateAirMouseOwnership(false)

        if (stopOverlayService) {
            val intent = Intent(appContext, AirCursorOverlayService::class.java).apply {
                action = AirCursorOverlayService.ACTION_POWER_OFF
            }
            try {
                appContext.stopService(intent)
            } catch (_: Exception) {
            }
        }
    }

    private fun playPowerOffFeedback(context: Context) {
        try {
            TactileHapticEngine.perform(context, TactilePattern.ACTION_CONFIRM, enabled = true)
            val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            val sfxEnabled = prefs.getBoolean("audio_sound_fx_enabled", true)
            val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inCall = (audioMgr?.mode ?: AudioManager.MODE_NORMAL) != AudioManager.MODE_NORMAL
            if (sfxEnabled && !inCall) {
                HudSoundEngine.play(
                    context = context,
                    cue = HudSoundCue.ERROR_ABORT,
                    pack = SoundPack.MK2_JARVIS,
                    masterVolume = 0.55f,
                    globalFxEnabled = true,
                    cueToggleEnabled = true,
                    isWhisperMode = false,
                    whisperBehavior = WhisperSfxBehavior.MUTE_ALL,
                    respectSilentMode = true,
                    hapticsEnabled = false,
                    isInCallOrCapturing = false,
                )
            }
        } catch (_: Throwable) {
        }
    }

    internal fun onServiceRunningChanged(running: Boolean, statusText: String) {
        _state.update {
            it.copy(
                enabled = running,
                running = running,
                handDetected = if (running) it.handDetected else false,
                isPinched = if (running) it.isPinched else false,
                powerOffProgress = if (running) it.powerOffProgress else 0f,
                mode = if (running) it.mode else AirHandMode.CURSOR,
                statusText = statusText,
            )
        }
        if (running && !_state.value.handDetected) {
            scheduleNoHandIdleTimerIfNeeded()
        } else if (!running) {
            cancelNoHandIdleTimer()
        }
        AgentCursorController.updateAirMouseOwnership(running)
    }

    internal fun onHandStateUpdated(
        handDetected: Boolean,
        isPinched: Boolean,
        mode: AirHandMode = AirHandMode.CURSOR,
        gestureLabel: String? = null,
        powerOffProgress: Float = 0f,
    ) {
        if (handDetected) {
            cancelNoHandIdleTimer()
        } else if (_state.value.running && noHandSinceElapsedMs < 0L) {
            scheduleNoHandIdleTimerIfNeeded()
        }
        _state.update {
            val nextBadge = gestureLabel ?: it.lastGestureLabel
            val clampedProgress = powerOffProgress.coerceIn(0f, 1f)
            if (it.handDetected == handDetected &&
                it.isPinched == isPinched &&
                it.mode == mode &&
                it.lastGestureLabel == nextBadge &&
                kotlin.math.abs(it.powerOffProgress - clampedProgress) < 0.01f
            ) {
                it
            } else {
                it.copy(
                    handDetected = handDetected,
                    isPinched = isPinched,
                    mode = mode,
                    lastGestureLabel = nextBadge,
                    powerOffProgress = clampedProgress,
                )
            }
        }
    }

    private fun scheduleNoHandIdleTimerIfNeeded() {
        val timeoutSec = _state.value.noHandIdleTimeoutSeconds
        cancelNoHandIdleTimer()
        if (timeoutSec <= 0 || !_state.value.running) return
        noHandSinceElapsedMs = SystemClock.elapsedRealtime()
        val runnable = Runnable {
            val st = _state.value
            val ctx = hostContext ?: return@Runnable
            if (st.running && !st.handDetected && st.noHandIdleTimeoutSeconds > 0) {
                onPowerOffGesture(
                    context = ctx,
                    reason = "Auto-off (no hand for ${st.noHandIdleTimeoutSeconds}s)",
                    playFeedback = true,
                    stopOverlayService = true,
                )
            }
        }
        noHandIdleRunnable = runnable
        mainHandler.postDelayed(runnable, timeoutSec * 1_000L)
    }

    private fun cancelNoHandIdleTimer() {
        noHandIdleRunnable?.let { mainHandler.removeCallbacks(it) }
        noHandIdleRunnable = null
        noHandSinceElapsedMs = -1L
    }

    internal fun resetForTest() {
        cancelNoHandIdleTimer()
        downloadJob?.cancel()
        downloadJob = null
        _state.value = AirHandMouseStatusSnapshot()
    }

    fun promoteRunningServiceToLive(context: Context, forceExtraGestures: Boolean? = null) {
        val appContext = context.applicationContext
        hostContext = appContext
        val loaded = loadConfigFromPrefs(appContext)
        val idleSec = _state.value.noHandIdleTimeoutSeconds
        val effectiveExtra = if (forceExtraGestures == true) true else loaded.extraGesturesEnabled
        if (forceExtraGestures == true) {
            saveConfigToPrefs(
                context = appContext,
                smoothingAlpha = loaded.emaAlpha,
                pinchThreshold = loaded.pinchThreshold,
                extraGesturesEnabled = true,
                powerOffSign = loaded.powerOffSign,
                noHandIdleTimeoutSeconds = idleSec,
            )
            _state.update { it.copy(extraGesturesEnabled = true) }
        }
        val intent = Intent(appContext, AirCursorOverlayService::class.java).apply {
            action = AirCursorOverlayService.ACTION_PROMOTE_LIVE
            putExtra(AirCursorOverlayService.EXTRA_SMOOTHING_ALPHA, loaded.emaAlpha)
            putExtra(AirCursorOverlayService.EXTRA_PINCH_THRESHOLD, loaded.pinchThreshold)
            putExtra(AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED, effectiveExtra)
            putExtra(AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES, effectiveExtra)
            putExtra(AirCursorOverlayService.EXTRA_POWER_OFF_SIGN, loaded.powerOffSign.name)
            putExtra(AirCursorOverlayService.EXTRA_NO_HAND_IDLE_TIMEOUT_SEC, idleSec)
            putExtra(AirCursorOverlayService.EXTRA_STARTED_FOR_WAKE_WINDOW, false)
        }
        try {
            ContextCompat.startForegroundService(appContext, intent)
        } catch (_: Throwable) {
        }
    }

    private fun launchService(
        context: Context,
        config: AirHandMouseConfig,
        noHandIdleTimeoutSeconds: Int,
        forWakeWindow: Boolean,
    ) {
        val intent = Intent(context, AirCursorOverlayService::class.java).apply {
            action = AirCursorOverlayService.ACTION_START
            putExtra(AirCursorOverlayService.EXTRA_SMOOTHING_ALPHA, config.emaAlpha)
            putExtra(AirCursorOverlayService.EXTRA_PINCH_THRESHOLD, config.pinchThreshold)
            putExtra(AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED, config.extraGesturesEnabled)
            putExtra(AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES, config.extraGesturesEnabled)
            putExtra(AirCursorOverlayService.EXTRA_POWER_OFF_SIGN, config.powerOffSign.name)
            putExtra(AirCursorOverlayService.EXTRA_NO_HAND_IDLE_TIMEOUT_SEC, noHandIdleTimeoutSeconds)
            putExtra(AirCursorOverlayService.EXTRA_STARTED_FOR_WAKE_WINDOW, forWakeWindow)
        }
        ContextCompat.startForegroundService(context, intent)
    }
}
