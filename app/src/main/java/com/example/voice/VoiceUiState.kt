package com.example.voice

import com.example.accessibility.ScrollDistance
import com.example.admin.DeviceSecuritySnapshot
import com.example.live.JarvisTask
import com.example.live.LiveChatMessage
import com.example.live.LiveSessionState
import com.example.live.VoiceStylePreset
import com.example.macro.CustomAppMacro
import com.example.macro.MacroStepTimeoutPreset
import com.example.system.ActiveTimerSnapshot
import com.example.system.CapturedNotification
import com.example.system.ConsoleBranch
import com.example.system.HandoffServerState
import com.example.system.JarvisRoutine
import com.example.system.PendingMessageDraft
import com.example.system.WeatherSnapshot
import com.example.ui.theme.OrbThemeMode

enum class VoiceEngineStatus {
    IDLE,
    WAKE_STANDBY,
    REQUESTING,
    LISTENING,
    THINKING,
    SPEAKING,
    SIMULATED,
}

enum class TargetFps(val fps: Int) {
    FPS_60(60),
    FPS_30(30),
}

enum class SpeechRatePreset(val rate: Float) {
    CALM(0.92f),
    NORMAL(1.0f),
    CRISP(1.10f),
    RAPID(1.25f),
}

enum class AssistantTone {
    CONCISE,
    TECHNICAL,
    WITTY,
}

data class GroundingSource(
    val title: String,
    val uri: String,
)

data class JarvisSettings(
    val targetFps: TargetFps = TargetFps.FPS_60,
    val highDetailOrb: Boolean = true,
    val showWaveformOnHome: Boolean = true,
    val showTelemetryOnHome: Boolean = false,
    val showTranscriptOnHome: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val wakePhrase: String = WakeWordContract.DEFAULT_WAKE_PHRASE,
    val ttsEnabled: Boolean = true,
    val neuralVoiceEnabled: Boolean = true,
    val autoListenAfterReply: Boolean = true,
    val speechRate: Float = SpeechRatePreset.CRISP.rate,
    val voiceStyle: VoiceStylePreset = VoiceStylePreset.US_CRISP,
    val lowLatencyLiveMode: Boolean = true,
    val proModeEnabled: Boolean = false,
    val voiceLockEnabled: Boolean = true,
    val intrusionBriefingEnabled: Boolean = true,
    val appLauncherEnabled: Boolean = true,
    val alarmsTimersEnabled: Boolean = true,
    val mediaControlsEnabled: Boolean = true,
    val dailyBriefingEnabled: Boolean = true,
    val visionEnabled: Boolean = true,
    val routinesEnabled: Boolean = true,
    val weatherEnabled: Boolean = true,
    val proactiveContextEnabled: Boolean = true,
    val commuteDestination: String = "",
    val notificationReaderEnabled: Boolean = true,
    val busyModeEnabled: Boolean = false,
    val busyContext: String = "",
    val urgentKeywords: String = "",
    val manualOfflineMode: Boolean = false,
    val heavyReasoningRelayEnabled: Boolean = false,
    val autoDockOnCharge: Boolean = true,
    val orbTheme: OrbThemeMode = OrbThemeMode.AMBER_MK2,
    val autoLockdownAlert: Boolean = true,
    val soundFxEnabled: Boolean = true,
    val smartClipboardEnabled: Boolean = true,
    val deskDockDimEnabled: Boolean = true,
    val userName: String = "",
    val userCity: String = "",
    val assistantTone: AssistantTone = AssistantTone.CONCISE,
    val episodicMemoryEnabled: Boolean = true,
    val autoCorrectVoiceEnabled: Boolean = true,
    val customWordFixes: Map<String, String> = emptyMap(),
    val motionFlipStandbyEnabled: Boolean = false,
    val motionShakeWakeEnabled: Boolean = false,
    val motionUprightDockEnabled: Boolean = false,
    val motionSensitivity: Float = 0.6f,
    val callsMessagesEnabled: Boolean = true,
    val allowOnLockScreen: Boolean = false,
    val allowCallsMessagesOnLockScreen: Boolean = false,
    val smartHomeActionsEnabled: Boolean = true,
    val relationships: Map<String, String> = emptyMap(),
    val screenControlEnabled: Boolean = true,
    val confirmBeforeSending: Boolean = true,
    val showTapHighlight: Boolean = true,
    val scrollSpeedDistance: ScrollDistance = ScrollDistance.NORMAL,
    val autoHideNumberBadges: Boolean = true,
    val whatsappMacroEnabled: Boolean = true,
    val youtubeMacroEnabled: Boolean = true,
    val genericAppSearchMacroEnabled: Boolean = true,
    val macroStepTimeout: MacroStepTimeoutPreset = MacroStepTimeoutPreset.NORMAL,
    val customAppMacros: List<CustomAppMacro> = emptyList(),
    val apiEngineMode: ApiEngineMode = ApiEngineMode.AUTO_PREFER_KEY,
)

data class VoiceUiState(
    val isListening: Boolean = false,
    val status: VoiceEngineStatus = VoiceEngineStatus.IDLE,
    val transcript: String = "",
    val interim: String = "",
    val lastUserCommand: String = "",
    val lastRawVoiceCommand: String = "",
    val lastCommandWasCorrected: Boolean = false,
    val lastCommandWasVoice: Boolean = false,
    val assistantReply: String = "",
    val aiError: String? = null,
    val activeQueryRoute: QueryRoute = QueryRoute.FAST,
    val lastGroundingSources: List<GroundingSource> = emptyList(),
    val lastFailedPrompt: String? = null,
    val micDenied: Boolean = false,
    val speechSupported: Boolean = false,
    val ttsSupported: Boolean = true,
    val micNoticeEventId: Int = 0,
    val requestAdminEventId: Int = 0,
    val securitySnapshot: DeviceSecuritySnapshot = DeviceSecuritySnapshot(),
    val savedNotes: List<String> = emptyList(),
    val episodicMemories: List<EpisodicMemory> = emptyList(),
    val tasks: List<JarvisTask> = emptyList(),
    val routines: List<JarvisRoutine> = emptyList(),
    val weatherSnapshot: WeatherSnapshot? = null,
    val weatherLoading: Boolean = false,
    val weatherError: String? = null,
    val lastProactiveSyncMillis: Long = 0L,
    val cachedDailyBriefing: String = "",
    val commuteStatusSummary: String = "",
    val activeTimers: List<ActiveTimerSnapshot> = emptyList(),
    val notifications: List<CapturedNotification> = emptyList(),
    val notificationAccessEnabled: Boolean = false,
    val indexedAppCount: Int = 0,
    val isNetworkOnline: Boolean = true,
    val handoffState: HandoffServerState = HandoffServerState(),
    val liveState: LiveSessionState = LiveSessionState(),
    val liveMessages: List<LiveChatMessage> = emptyList(),
    val consoleBranches: List<ConsoleBranch> = emptyList(),
    val activeConsoleBranchId: String? = null,
    val motionSensorsAvailable: Boolean = false,
    val lastGestureLabel: String = "",
    val contactsPermissionGranted: Boolean = false,
    val pendingMessageDraft: PendingMessageDraft? = null,
    val shoppingList: List<String> = emptyList(),
    val lastMentionedPlaceOrNumber: String = "",
    val requestContactsPermEventId: Int = 0,
    val requestScreenShareEventId: Int = 0,
    val requestDrivePickerEventId: Int = 0,
    val accessibilityServiceEnabled: Boolean = false,
    val screenAutomationStepBanner: String = "",
    val pendingSendConfirmationPrompt: String? = null,
    val macroRunning: Boolean = false,
    val macroProgressBanner: String = "",
    val hasCustomApiKey: Boolean = false,
    val maskedApiKeyPreview: String = "",
    val apiKeyTestStatus: ApiKeyTestStatus = ApiKeyTestStatus.Unset,
    val cloudUserEmail: String = "",
    val cloudUserName: String = "",
    val cloudSyncActive: Boolean = false,
    val cloudSyncBusy: Boolean = false,
    val cloudSyncStatusMessage: String = "",
    val cloudLastSyncedMillis: Long = 0L,
    val settings: JarvisSettings = JarvisSettings(),
) {
    val isSimulating: Boolean
        get() = isListening && status == VoiceEngineStatus.SIMULATED

    val isSessionActive: Boolean
        get() = isListening ||
            status == VoiceEngineStatus.REQUESTING ||
            status == VoiceEngineStatus.THINKING ||
            status == VoiceEngineStatus.SPEAKING

    val isLockdownAlertActive: Boolean
        get() = settings.autoLockdownAlert &&
            securitySnapshot.pendingIntrusionAlert &&
            securitySnapshot.failedUnlockCount > 0

    val isEffectivelyOffline: Boolean
        get() = settings.manualOfflineMode || !isNetworkOnline
}
