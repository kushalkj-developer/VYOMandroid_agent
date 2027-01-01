package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.live.LiveSessionController
import com.example.live.LiveVoiceForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class SherpaWakeState(val label: String) {
    OFF("OFF (Mic Closed)"),
    STARTING("STARTING SHERPA…"),
    LISTENING("LISTENING (16kHz ON-DEVICE)"),
    PAUSED_SCREEN_OFF("PAUSED (SCREEN OFF — MIC RELEASED)"),
    PAUSED_CHARGING_REQUIRED("PAUSED (WAITING FOR CHARGER)"),
    PAUSED_CALL("PAUSED (IN CALL)"),
    PAUSED_LIVE_ACTIVE("PAUSED (LIVE ACTIVE)"),
    ERROR("MODEL / MIC ERROR"),
}

data class SherpaWakeSnapshot(
    val enabled: Boolean = false,
    val state: SherpaWakeState = SherpaWakeState.OFF,
    val wakePhrase: String = WakeWordContract.DEFAULT_WAKE_PHRASE,
    val bpeTokensPreview: String = "",
    val bpeValid: Boolean = true,
    val sensitivity: WakeWordSensitivity = WakeWordSensitivity.MEDIUM,
    val afterAutoOffAction: AfterAutoOffAction = AfterAutoOffAction.RESUME_WAKE_WORD,
    val standbyPolicy: WakeWordStandbyPolicy = WakeWordStandbyPolicy.SCREEN_ON_ONLY,
    val isMicHardwareOpen: Boolean = false,
    val lastWakeDetectedAtMs: Long = 0L,
    val lastWakePhraseDetected: String = "",
    val wakeCount: Int = 0,
    val errorMessage: String = "",
)

/**
 * Coordinates Stage-1 on-device Sherpa-ONNX Keyword Spotting and strictly enforces
 * single-owner microphone handoff to Stage-2 [LiveVoiceForegroundService].
 */
object SherpaWakeWordController {

    private const val TAG = "SherpaWakeWordCtrl"
    private const val REARM_DELAY_MS = 450L

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingRearmRunnable: Runnable? = null

    private val _snapshot = MutableStateFlow(SherpaWakeSnapshot())
    val snapshot: StateFlow<SherpaWakeSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var cachedTokenizer: SherpaBpeTokenizer? = null

    @Volatile
    var onStage1EnabledChangedFromAutoOff: ((Boolean) -> Unit)? = null

    fun loadFromPrefs(context: Context): SherpaWakeSnapshot {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(WakeWordContract.KEY_WAKE_ENABLED, false)
        val phrase = WakeWordMatcher.sanitizePhraseInput(
            prefs.getString(WakeWordContract.KEY_WAKE_PHRASE, WakeWordContract.DEFAULT_WAKE_PHRASE)
                .orEmpty()
                .ifBlank { WakeWordContract.DEFAULT_WAKE_PHRASE },
        )
        val sensitivity = WakeWordSensitivity.fromName(
            prefs.getString(WakeWordContract.KEY_WAKE_SENSITIVITY, WakeWordSensitivity.MEDIUM.name),
        )
        val afterAutoOff = AfterAutoOffAction.fromName(
            prefs.getString(WakeWordContract.KEY_AFTER_AUTO_OFF, AfterAutoOffAction.RESUME_WAKE_WORD.name),
        )
        val policy = WakeWordStandbyPolicy.fromName(
            prefs.getString(WakeWordContract.KEY_WAKE_STANDBY_POLICY, WakeWordStandbyPolicy.SCREEN_ON_ONLY.name),
        )
        val tokenized = previewTokenization(appCtx, phrase, sensitivity)
        val updated = _snapshot.value.copy(
            enabled = enabled,
            wakePhrase = phrase,
            bpeTokensPreview = tokenized?.tokensLine.orEmpty(),
            bpeValid = tokenized?.isValid ?: true,
            sensitivity = sensitivity,
            afterAutoOffAction = afterAutoOff,
            standbyPolicy = policy,
            state = if (!enabled) SherpaWakeState.OFF else _snapshot.value.state,
            isMicHardwareOpen = if (!enabled) false else _snapshot.value.isMicHardwareOpen,
        )
        _snapshot.value = updated
        return updated
    }

    fun previewTokenization(
        context: Context,
        phrase: String,
        sensitivity: WakeWordSensitivity = _snapshot.value.sensitivity,
    ): SherpaBpeTokenizer.TokenizedKeyword? {
        val tokenizer = getOrLoadTokenizer(context) ?: return null
        return tokenizer.tokenizePhrase(phrase, sensitivity)
    }

    fun setWakeWordEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        cancelPendingRearm()
        val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(WakeWordContract.KEY_WAKE_ENABLED, enabled).apply()
        loadFromPrefs(appCtx)

        if (!enabled) {
            stopWakeService(appCtx)
            _snapshot.update {
                it.copy(
                    enabled = false,
                    state = SherpaWakeState.OFF,
                    isMicHardwareOpen = false,
                    errorMessage = "",
                )
            }
            return
        }

        if (!hasRecordAudioPermission(appCtx)) {
            _snapshot.update {
                it.copy(
                    enabled = false,
                    state = SherpaWakeState.ERROR,
                    isMicHardwareOpen = false,
                    errorMessage = "Microphone permission is required for Wake Word.",
                )
            }
            prefs.edit().putBoolean(WakeWordContract.KEY_WAKE_ENABLED, false).apply()
            return
        }

        if (isStage2LiveActive()) {
            _snapshot.update {
                it.copy(
                    enabled = true,
                    state = SherpaWakeState.PAUSED_LIVE_ACTIVE,
                    isMicHardwareOpen = false,
                    errorMessage = "",
                )
            }
            return
        }

        startOrReloadWakeService(appCtx)
    }

    fun updateWakePhrase(context: Context, rawPhrase: String): Boolean {
        val appCtx = context.applicationContext
        val clean = WakeWordMatcher.sanitizePhraseInput(rawPhrase)
        if (clean.isEmpty()) return false
        val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(WakeWordContract.KEY_WAKE_PHRASE, clean).apply()

        val tokenized = previewTokenization(appCtx, clean, _snapshot.value.sensitivity)
        _snapshot.update {
            it.copy(
                wakePhrase = clean,
                bpeTokensPreview = tokenized?.tokensLine.orEmpty(),
                bpeValid = tokenized?.isValid ?: true,
                errorMessage = if (tokenized?.isValid == false) {
                    "Unsupported characters in wake phrase."
                } else {
                    ""
                },
            )
        }

        if (_snapshot.value.enabled && !isStage2LiveActive()) {
            reloadWakeServiceConfig(appCtx)
        }
        return true
    }

    fun updateSensitivity(context: Context, sensitivity: WakeWordSensitivity) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(WakeWordContract.KEY_WAKE_SENSITIVITY, sensitivity.name).apply()
        val tokenized = previewTokenization(appCtx, _snapshot.value.wakePhrase, sensitivity)
        _snapshot.update {
            it.copy(
                sensitivity = sensitivity,
                bpeTokensPreview = tokenized?.tokensLine.orEmpty(),
            )
        }
        if (_snapshot.value.enabled && !isStage2LiveActive()) {
            reloadWakeServiceConfig(appCtx)
        }
    }

    fun updateAfterAutoOffAction(context: Context, action: AfterAutoOffAction) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(WakeWordContract.KEY_AFTER_AUTO_OFF, action.name).apply()
        _snapshot.update { it.copy(afterAutoOffAction = action) }
    }

    fun updateStandbyPolicy(context: Context, policy: WakeWordStandbyPolicy) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(WakeWordContract.KEY_WAKE_STANDBY_POLICY, policy.name).apply()
        _snapshot.update { it.copy(standbyPolicy = policy) }
        if (_snapshot.value.enabled && !isStage2LiveActive()) {
            reloadWakeServiceConfig(appCtx)
        }
    }

    /** Called before Stage-2 starts listening so Stage-1 never holds the mic simultaneously. */
    fun onStage2LiveStarting(context: Context) {
        val appCtx = context.applicationContext
        cancelPendingRearm()
        stopWakeService(appCtx)
        if (_snapshot.value.enabled) {
            _snapshot.update {
                it.copy(
                    state = SherpaWakeState.PAUSED_LIVE_ACTIVE,
                    isMicHardwareOpen = false,
                )
            }
        }
    }

    /**
     * Called when Stage-2 Live shuts down.
     * Applies [AfterAutoOffAction] when terminated by the Auto-Off phrase.
     */
    fun onStage2LiveEnded(context: Context, endedByAutoOff: Boolean) {
        val appCtx = context.applicationContext
        val current = loadFromPrefs(appCtx)
        cancelPendingRearm()

        if (endedByAutoOff && current.afterAutoOffAction == AfterAutoOffAction.FULL_OFF) {
            val prefs = appCtx.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(WakeWordContract.KEY_WAKE_ENABLED, false).apply()
            stopWakeService(appCtx)
            _snapshot.update {
                it.copy(
                    enabled = false,
                    state = SherpaWakeState.OFF,
                    isMicHardwareOpen = false,
                )
            }
            onStage1EnabledChangedFromAutoOff?.invoke(false)
            return
        }

        if (!current.enabled || !hasRecordAudioPermission(appCtx)) {
            stopWakeService(appCtx)
            _snapshot.update {
                it.copy(
                    state = SherpaWakeState.OFF,
                    isMicHardwareOpen = false,
                )
            }
            return
        }

        val runnable = Runnable {
            if (_snapshot.value.enabled && !isStage2LiveActive()) {
                startOrReloadWakeService(appCtx)
            }
        }
        pendingRearmRunnable = runnable
        mainHandler.postDelayed(runnable, REARM_DELAY_MS)
    }

    /**
     * Invoked by [SherpaWakeWordService] ONLY AFTER AudioRecord & KeywordSpotter
     * are fully stopped and released, guaranteeing single mic ownership before Stage 2 opens.
     */
    internal fun onWakeWordDetectedAndMicReleased(
        context: Context,
        detectedPhrase: String,
    ) {
        val appCtx = context.applicationContext
        cancelPendingRearm()
        _snapshot.update {
            it.copy(
                state = SherpaWakeState.PAUSED_LIVE_ACTIVE,
                isMicHardwareOpen = false,
                lastWakeDetectedAtMs = System.currentTimeMillis(),
                lastWakePhraseDetected = detectedPhrase,
                wakeCount = it.wakeCount + 1,
                errorMessage = "",
            )
        }
        mainHandler.post {
            LiveVoiceForegroundService.start(appCtx, fromAssist = true)
        }
    }

    internal fun reportServiceState(
        state: SherpaWakeState,
        isMicHardwareOpen: Boolean,
        errorMessage: String = "",
    ) {
        _snapshot.update {
            it.copy(
                state = if (!it.enabled && state != SherpaWakeState.ERROR) SherpaWakeState.OFF else state,
                isMicHardwareOpen = if (!it.enabled) false else isMicHardwareOpen,
                errorMessage = errorMessage,
            )
        }
    }

    fun evaluateStandbyGate(
        context: Context,
        policy: WakeWordStandbyPolicy = _snapshot.value.standbyPolicy,
    ): SherpaWakeState {
        val appCtx = context.applicationContext
        if (isStage2LiveActive()) return SherpaWakeState.PAUSED_LIVE_ACTIVE
        if (!isScreenInteractive(appCtx)) return SherpaWakeState.PAUSED_SCREEN_OFF
        if (isInPhoneCall(appCtx)) return SherpaWakeState.PAUSED_CALL
        if (policy == WakeWordStandbyPolicy.SCREEN_ON_OR_CHARGING && !isDeviceCharging(appCtx)) {
            return SherpaWakeState.PAUSED_CHARGING_REQUIRED
        }
        return SherpaWakeState.LISTENING
    }

    private fun startOrReloadWakeService(context: Context) {
        val intent = Intent(context, SherpaWakeWordService::class.java).apply {
            action = SherpaWakeWordService.ACTION_START_OR_RELOAD
        }
        _snapshot.update { it.copy(state = SherpaWakeState.STARTING, errorMessage = "") }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to start SherpaWakeWordService: ${t.message}")
            _snapshot.update {
                it.copy(
                    state = SherpaWakeState.ERROR,
                    isMicHardwareOpen = false,
                    errorMessage = t.message ?: "Unable to start Wake Word service.",
                )
            }
        }
    }

    private fun reloadWakeServiceConfig(context: Context) {
        val intent = Intent(context, SherpaWakeWordService::class.java).apply {
            action = SherpaWakeWordService.ACTION_RELOAD_CONFIG
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to reload SherpaWakeWordService: ${t.message}")
        }
    }

    fun stopWakeService(context: Context) {
        try {
            context.stopService(Intent(context, SherpaWakeWordService::class.java))
        } catch (_: Throwable) {
        }
    }

    private fun cancelPendingRearm() {
        pendingRearmRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRearmRunnable = null
    }

    private fun isStage2LiveActive(): Boolean =
        LiveSessionController.snapshot.value.isServiceRunning ||
            WakeWordBus.isActiveListeningInApp

    private fun hasRecordAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    private fun isScreenInteractive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            pm.isInteractive
        } else {
            @Suppress("DEPRECATION")
            pm.isScreenOn
        }
    }

    private fun isInPhoneCall(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return am.mode == AudioManager.MODE_RINGTONE ||
            am.mode == AudioManager.MODE_IN_CALL ||
            am.mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun isDeviceCharging(context: Context): Boolean {
        val batteryStatus = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun getOrLoadTokenizer(context: Context): SherpaBpeTokenizer? {
        cachedTokenizer?.let { return it }
        return try {
            val dir = File(context.filesDir, "sherpa_kws")
            val loaded = if (File(dir, "bpe.model").exists() && File(dir, "tokens.txt").exists()) {
                SherpaBpeTokenizer.fromDirectory(dir)
            } else {
                SherpaBpeTokenizer.fromAssets(context)
            }
            cachedTokenizer = loaded
            loaded
        } catch (_: Throwable) {
            null
        }
    }
}
