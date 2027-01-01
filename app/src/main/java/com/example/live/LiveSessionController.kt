package com.example.live

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.example.accessibility.AutoWakeForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

enum class LiveSessionPhase(val notifLabel: String) {
    IDLE("IDLE"),
    LISTENING("LIVE: LISTENING"),
    THINKING("LIVE: THINKING"),
    SPEAKING("LIVE: SPEAKING"),
    MUTED("LIVE: MUTED"),
    STOPPED("STOPPED"),
}

enum class FloatingOrbSize(val label: String, val diameterDp: Int) {
    COMPACT("Compact", 56),
    STANDARD("Standard", 72),
    LARGE("Large", 88);

    companion object {
        fun fromName(raw: String?): FloatingOrbSize =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STANDARD
    }
}

data class LiveOverlaySettings(
    val showLowerScreenOrbInBackground: Boolean = true,
    val keepLiveRunningWhenScreenOff: Boolean = true,
    val showLiveSubtitlePill: Boolean = true,
    val floatingOrbSize: FloatingOrbSize = FloatingOrbSize.STANDARD,
    val floatingOrbBottomMarginDp: Int = 24,
)

data class LiveSessionSnapshot(
    val phase: LiveSessionPhase = LiveSessionPhase.IDLE,
    val isServiceRunning: Boolean = false,
    val isAppLiveScreenVisible: Boolean = false,
    val liveCaptionText: String = "",
    val audioLevel: Float = 0f,
    val isWhisperMode: Boolean = false,
    val pausedForCall: Boolean = false,
    val pausedForScreenOff: Boolean = false,
    val controlsExpanded: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val overlaySettings: LiveOverlaySettings = LiveOverlaySettings(),
) {
    val shouldShowOverlay: Boolean
        get() = LiveSessionController.shouldShowOverlay(
            isServiceRunning = isServiceRunning,
            phase = phase,
            showInBackground = overlaySettings.showLowerScreenOrbInBackground,
            hasOverlayPermission = hasOverlayPermission,
            isAppLiveScreenVisible = isAppLiveScreenVisible,
            pausedForScreenOff = pausedForScreenOff,
        )
}

/**
 * Bridge implemented by [com.example.voice.VoiceEngineViewModel] when in memory so the
 * foreground service, notification actions, and floating orb delegate straight into the
 * active ViewModel without duplicate microphone capture or lost chat history.
 */
interface LiveSessionHostBridge {
    fun onHostRequestToggleMute()
    fun onHostRequestBargeIn()
    fun onHostRequestEndLive(reason: String)
    fun onHostRequestPauseForCall()
    fun onHostRequestResumeFromCall()
    fun onHostRequestPauseForScreenOff()
    fun onHostRequestResumeFromScreenOff()
    fun onHostRequestStartLiveFromWake() {}
}

/**
 * App-scoped state owner shared between [LiveVoiceForegroundService], [LowerScreenOrbOverlay],
 * and [com.example.voice.VoiceEngineViewModel] so leaving the app or locking the screen
 * never interrupts an active Live Voice session.
 */
object LiveSessionController {

    const val PREFS_NAME = "jarvis_voice_prefs"
    const val KEY_SHOW_ORB_BACKGROUND = "live_overlay_show_in_background"
    const val KEY_KEEP_LIVE_SCREEN_OFF = "live_overlay_keep_screen_off"
    const val KEY_SHOW_SUBTITLE_PILL = "live_overlay_show_subtitle_pill"
    const val KEY_ORB_SIZE = "live_overlay_orb_size"
    const val KEY_ORB_BOTTOM_MARGIN_DP = "live_overlay_bottom_margin_dp"

    const val ACTION_START_LIVE = "com.example.live.ACTION_LIVE_START"
    const val ACTION_START_FROM_ASSIST = "com.example.live.ACTION_LIVE_START_FROM_ASSIST"
    const val ACTION_TOGGLE_MUTE = "com.example.live.ACTION_LIVE_TOGGLE_MUTE"
    const val ACTION_END_LIVE = "com.example.live.ACTION_LIVE_END"
    const val ACTION_BARGE_IN = "com.example.live.ACTION_LIVE_BARGE_IN"

    private val _snapshot = MutableStateFlow(LiveSessionSnapshot())
    val snapshot: StateFlow<LiveSessionSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var hostBridge: LiveSessionHostBridge? = null

    @Volatile
    private var preCallPhase: LiveSessionPhase? = null

    @Volatile
    private var preScreenOffPhase: LiveSessionPhase? = null

    /**
     * Strict atomic mic gate shared across ViewModel, LiveVoiceForegroundService, and TTS callbacks.
     * Flipped to false FIRST on mute, End Session, switch-off word, or exiting a conversation so stale
     * callbacks can never restart SpeechRecognizer or AudioRecord.
     */
    val isMicSessionActive: AtomicBoolean = AtomicBoolean(false)

    val isUserStopped: AtomicBoolean = AtomicBoolean(true)

    @Volatile
    var onServiceShutdownRequested: (() -> Unit)? = null

    @Volatile
    var onForceStopMicRequested: ((reason: String) -> Unit)? = null

    fun setMicSessionActive(active: Boolean) {
        isMicSessionActive.set(active)
        isUserStopped.set(!active)
    }

    fun isMicAllowed(): Boolean = isMicSessionActive.get() && !isUserStopped.get()

    /**
     * Centralized emergency mic teardown callable from any service, notification action, or screen exit.
     */
    fun forceStopAllMicCapture(context: Context? = null, reason: String = "Mic stopped") {
        setMicSessionActive(false)
        preCallPhase = null
        preScreenOffPhase = null
        onForceStopMicRequested?.invoke(reason)
        if (context != null) {
            val appCtx = context.applicationContext
            try {
                appCtx.stopService(Intent(appCtx, LiveVoiceForegroundService::class.java))
            } catch (_: Throwable) {
            }
            try {
                AutoWakeForegroundService.forceStop(appCtx)
            } catch (_: Throwable) {
            }
        }
        _snapshot.update {
            it.copy(
                phase = LiveSessionPhase.IDLE,
                isServiceRunning = false,
                pausedForCall = false,
                pausedForScreenOff = false,
                controlsExpanded = false,
                audioLevel = 0f,
                liveCaptionText = reason,
            )
        }
        onServiceShutdownRequested?.invoke()
    }

    fun attachHostBridge(bridge: LiveSessionHostBridge) {
        hostBridge = bridge
    }

    fun detachHostBridge(bridge: LiveSessionHostBridge) {
        if (hostBridge === bridge) {
            hostBridge = null
        }
    }

    fun hasAttachedHost(): Boolean = hostBridge != null

    fun notifyHostStartLiveFromWake() {
        hostBridge?.onHostRequestStartLiveFromWake()
    }

    /** Pure visibility policy used by both the overlay manager and unit tests. */
    fun shouldShowOverlay(
        isServiceRunning: Boolean,
        phase: LiveSessionPhase,
        showInBackground: Boolean,
        hasOverlayPermission: Boolean,
        isAppLiveScreenVisible: Boolean,
        pausedForScreenOff: Boolean,
    ): Boolean = isServiceRunning &&
        phase != LiveSessionPhase.IDLE &&
        phase != LiveSessionPhase.STOPPED &&
        showInBackground &&
        hasOverlayPermission &&
        !isAppLiveScreenVisible &&
        !pausedForScreenOff

    fun notificationTitleForPhase(phase: LiveSessionPhase): String = when (phase) {
        LiveSessionPhase.LISTENING -> "LIVE: LISTENING"
        LiveSessionPhase.THINKING -> "LIVE: THINKING"
        LiveSessionPhase.SPEAKING -> "LIVE: SPEAKING"
        LiveSessionPhase.MUTED -> "LIVE: MUTED"
        LiveSessionPhase.IDLE,
        LiveSessionPhase.STOPPED,
        -> "VYOM Live"
    }

    fun loadOverlaySettings(context: Context): LiveOverlaySettings =
        loadOverlaySettings(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    fun loadOverlaySettings(prefs: SharedPreferences): LiveOverlaySettings {
        return LiveOverlaySettings(
            showLowerScreenOrbInBackground = prefs.getBoolean(KEY_SHOW_ORB_BACKGROUND, true),
            keepLiveRunningWhenScreenOff = prefs.getBoolean(KEY_KEEP_LIVE_SCREEN_OFF, true),
            showLiveSubtitlePill = prefs.getBoolean(KEY_SHOW_SUBTITLE_PILL, true),
            floatingOrbSize = FloatingOrbSize.fromName(prefs.getString(KEY_ORB_SIZE, FloatingOrbSize.STANDARD.name)),
            floatingOrbBottomMarginDp = prefs.getInt(KEY_ORB_BOTTOM_MARGIN_DP, 24).coerceIn(0, 120),
        )
    }

    fun saveOverlaySettings(prefs: SharedPreferences, settings: LiveOverlaySettings) {
        prefs.edit()
            .putBoolean(KEY_SHOW_ORB_BACKGROUND, settings.showLowerScreenOrbInBackground)
            .putBoolean(KEY_KEEP_LIVE_SCREEN_OFF, settings.keepLiveRunningWhenScreenOff)
            .putBoolean(KEY_SHOW_SUBTITLE_PILL, settings.showLiveSubtitlePill)
            .putString(KEY_ORB_SIZE, settings.floatingOrbSize.name)
            .putInt(KEY_ORB_BOTTOM_MARGIN_DP, settings.floatingOrbBottomMarginDp.coerceIn(0, 120))
            .apply()
        _snapshot.update { it.copy(overlaySettings = settings) }
    }

    fun setOverlaySettings(settings: LiveOverlaySettings) {
        _snapshot.update { it.copy(overlaySettings = settings) }
    }

    fun startSession(
        hasOverlayPermission: Boolean = _snapshot.value.hasOverlayPermission,
        isWhisperMode: Boolean = _snapshot.value.isWhisperMode,
    ) {
        setMicSessionActive(true)
        preCallPhase = null
        preScreenOffPhase = null
        _snapshot.update {
            it.copy(
                phase = LiveSessionPhase.LISTENING,
                isServiceRunning = true,
                hasOverlayPermission = hasOverlayPermission,
                isWhisperMode = isWhisperMode,
                pausedForCall = false,
                pausedForScreenOff = false,
                controlsExpanded = false,
                liveCaptionText = "Listening…",
            )
        }
    }

    fun transitionTo(phase: LiveSessionPhase, captionText: String? = null) {
        _snapshot.update { current ->
            current.copy(
                phase = phase,
                liveCaptionText = captionText ?: current.liveCaptionText,
                audioLevel = if (phase == LiveSessionPhase.MUTED || phase == LiveSessionPhase.STOPPED || phase == LiveSessionPhase.IDLE) {
                    0f
                } else {
                    current.audioLevel
                },
            )
        }
    }

    fun updateAudioLevel(level: Float) {
        _snapshot.update { it.copy(audioLevel = level.coerceIn(0f, 100f)) }
    }

    fun updateCaption(text: String) {
        _snapshot.update { it.copy(liveCaptionText = text.take(120)) }
    }

    fun setWhisperMode(enabled: Boolean) {
        _snapshot.update { it.copy(isWhisperMode = enabled) }
    }

    fun setServiceRunning(running: Boolean) {
        _snapshot.update {
            it.copy(
                isServiceRunning = running,
                phase = if (!running && it.phase != LiveSessionPhase.STOPPED) LiveSessionPhase.IDLE else it.phase,
            )
        }
    }

    fun setAppLiveScreenVisible(visible: Boolean) {
        _snapshot.update {
            it.copy(
                isAppLiveScreenVisible = visible,
                controlsExpanded = if (visible) false else it.controlsExpanded,
            )
        }
    }

    fun setOverlayPermission(granted: Boolean) {
        _snapshot.update { it.copy(hasOverlayPermission = granted) }
    }

    fun setControlsExpanded(expanded: Boolean) {
        _snapshot.update { it.copy(controlsExpanded = expanded) }
    }

    fun toggleControlsExpanded() {
        _snapshot.update { it.copy(controlsExpanded = !it.controlsExpanded) }
    }

    fun toggleMute() {
        val bridge = hostBridge
        if (bridge != null) {
            bridge.onHostRequestToggleMute()
            return
        }
        val current = _snapshot.value.phase
        if (current == LiveSessionPhase.MUTED) {
            setMicSessionActive(true)
            transitionTo(LiveSessionPhase.LISTENING, "Listening…")
        } else if (current == LiveSessionPhase.LISTENING || current == LiveSessionPhase.THINKING || current == LiveSessionPhase.SPEAKING) {
            setMicSessionActive(false)
            transitionTo(LiveSessionPhase.MUTED, "Mic muted")
        }
    }

    fun bargeInOrToggleMute() {
        val bridge = hostBridge
        val current = _snapshot.value.phase
        if (current == LiveSessionPhase.SPEAKING) {
            if (bridge != null) {
                bridge.onHostRequestBargeIn()
            } else {
                transitionTo(LiveSessionPhase.LISTENING, "Listening…")
            }
        } else {
            toggleMute()
        }
    }

    fun pauseForIncomingCall() {
        val current = _snapshot.value
        if (current.pausedForCall || current.phase == LiveSessionPhase.IDLE || current.phase == LiveSessionPhase.STOPPED) return
        setMicSessionActive(false)
        preCallPhase = current.phase
        hostBridge?.onHostRequestPauseForCall()
        _snapshot.update {
            it.copy(
                pausedForCall = true,
                phase = LiveSessionPhase.MUTED,
                liveCaptionText = "Paused for phone call",
                audioLevel = 0f,
            )
        }
    }

    fun resumeFromCall() {
        val current = _snapshot.value
        if (!current.pausedForCall) return
        val target = preCallPhase ?: LiveSessionPhase.LISTENING
        preCallPhase = null
        setMicSessionActive(target != LiveSessionPhase.MUTED && target != LiveSessionPhase.STOPPED && target != LiveSessionPhase.IDLE)
        hostBridge?.onHostRequestResumeFromCall()
        _snapshot.update {
            it.copy(
                pausedForCall = false,
                phase = if (target == LiveSessionPhase.STOPPED || target == LiveSessionPhase.IDLE) {
                    LiveSessionPhase.LISTENING
                } else {
                    target
                },
                liveCaptionText = "Listening…",
            )
        }
    }

    fun onScreenOff() {
        val current = _snapshot.value
        if (current.overlaySettings.keepLiveRunningWhenScreenOff) return
        if (current.pausedForScreenOff || current.phase == LiveSessionPhase.IDLE || current.phase == LiveSessionPhase.STOPPED) return
        preScreenOffPhase = current.phase
        hostBridge?.onHostRequestPauseForScreenOff()
        _snapshot.update {
            it.copy(
                pausedForScreenOff = true,
                phase = LiveSessionPhase.MUTED,
                liveCaptionText = "Paused while screen is off",
                audioLevel = 0f,
            )
        }
    }

    fun onScreenOn() {
        val current = _snapshot.value
        if (!current.pausedForScreenOff) return
        val target = preScreenOffPhase ?: LiveSessionPhase.LISTENING
        preScreenOffPhase = null
        hostBridge?.onHostRequestResumeFromScreenOff()
        _snapshot.update {
            it.copy(
                pausedForScreenOff = false,
                phase = if (target == LiveSessionPhase.STOPPED || target == LiveSessionPhase.IDLE) {
                    LiveSessionPhase.LISTENING
                } else {
                    target
                },
                liveCaptionText = "Listening…",
            )
        }
    }

    fun handleSwitchOffWord(matchedPhrase: String) {
        val bridge = hostBridge
        if (bridge != null) {
            bridge.onHostRequestEndLive("Switch-off word: \"$matchedPhrase\"")
        } else {
            endSession("Switch-off word: \"$matchedPhrase\"")
        }
    }

    fun endSession(reason: String = "Live session ended") {
        setMicSessionActive(false)
        preCallPhase = null
        preScreenOffPhase = null
        _snapshot.update {
            it.copy(
                phase = LiveSessionPhase.IDLE,
                isServiceRunning = false,
                pausedForCall = false,
                pausedForScreenOff = false,
                controlsExpanded = false,
                audioLevel = 0f,
                liveCaptionText = reason,
            )
        }
        onServiceShutdownRequested?.invoke()
    }

    fun handleNotificationAction(action: String?): Boolean {
        return when (action) {
            ACTION_TOGGLE_MUTE -> {
                toggleMute()
                true
            }
            ACTION_END_LIVE -> {
                val bridge = hostBridge
                if (bridge != null) {
                    bridge.onHostRequestEndLive("Ended from notification")
                } else {
                    endSession("Ended from notification")
                }
                true
            }
            ACTION_BARGE_IN -> {
                bargeInOrToggleMute()
                true
            }
            else -> false
        }
    }

    /** Test-only helper to reset singleton state between Robolectric tests. */
    fun resetForTest() {
        setMicSessionActive(false)
        hostBridge = null
        onServiceShutdownRequested = null
        onForceStopMicRequested = null
        preCallPhase = null
        preScreenOffPhase = null
        _snapshot.value = LiveSessionSnapshot()
    }
}
