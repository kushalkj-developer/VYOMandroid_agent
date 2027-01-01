package com.example.voice

import android.graphics.Bitmap
import com.example.accessibility.AgentCursorController
import com.example.accessibility.AgentCursorState
import com.example.accessibility.AirHandMouseConfig
import com.example.accessibility.AirHandMouseStatusSnapshot
import com.example.accessibility.AutoWakeConfig
import com.example.accessibility.AutoWakeSnapshot
import com.example.accessibility.PowerOffSign
import com.example.accessibility.ScrollDistance
import com.example.agent.AgentMissionState
import com.example.agent.AgentDiagnosticsSnapshot
import com.example.agent.MultitaskQueueSnapshot
import com.example.admin.BiometricGuardConfig
import com.example.admin.DeviceSecuritySnapshot
import com.example.live.ArVisionTargetBox
import com.example.live.FloatingOrbSize
import com.example.live.JarvisTask
import com.example.live.LiveChatMessage
import com.example.live.LiveSessionState
import com.example.live.VoiceStylePreset
import com.example.macro.CustomAppMacro
import com.example.macro.MacroStepTimeoutPreset
import com.example.system.ActiveTimerSnapshot
import com.example.system.AmbientContextTriggerRule
import com.example.system.AutoReplyConfig
import com.example.system.BackgroundTaskRecord
import com.example.system.CapturedNotification
import com.example.system.CompanionBridgeState
import com.example.system.ConsoleBranch
import com.example.system.DocumentStudyState
import com.example.system.EarbudReadoutConfig
import com.example.system.FocusGuardState
import com.example.system.HandoffServerState
import com.example.system.HeadsetState
import com.example.system.HudSoundCue
import com.example.system.HudVisualPulse
import com.example.system.JarvisRoutine
import com.example.system.NotificationDigestReport
import com.example.system.PendingMessageDraft
import com.example.system.QuickCallContact
import com.example.system.ReplyHistoryEntry
import com.example.system.RespectEtiquetteConfig
import com.example.system.SoundPack
import com.example.system.WeatherSnapshot
import com.example.system.WebhookExecutionResult
import com.example.system.WhisperSfxBehavior
import com.example.ui.a2ui.A2uiDocument
import com.example.ui.theme.OrbThemeMode

fun defaultHudCueToggles(): Map<HudSoundCue, Boolean> = mapOf(
    HudSoundCue.WAKE_CHIME to true,
    HudSoundCue.LISTENING_PULSE to true,
    HudSoundCue.PROCESSING_TICK to true,
    HudSoundCue.CONFIRM_TONE to true,
    HudSoundCue.ERROR_ABORT to true,
    HudSoundCue.LOCKDOWN_ALERT to true,
)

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
    val neuralVoiceEnabled: Boolean = false,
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
    val uiSurfaceStyle: com.example.ui.theme.UiSurfaceStyle = com.example.ui.theme.UiSurfaceStyle.OBSIDIAN_GLASS,
    val motionAtmosphere: com.example.ui.theme.MotionAtmosphere = com.example.ui.theme.MotionAtmosphere.EXPRESSIVE_LIVING,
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
    val agentCursorAutoShow: Boolean = true,
    val agentCursorVisualAppLaunch: Boolean = true,
    val agentCursorManualEnabled: Boolean = false,
    val agentCursorTrackpadSensitivity: Float = AgentCursorController.DEFAULT_TRACKPAD_SENSITIVITY,
    val whatsappMacroEnabled: Boolean = true,
    val youtubeMacroEnabled: Boolean = true,
    val genericAppSearchMacroEnabled: Boolean = true,
    val macroStepTimeout: MacroStepTimeoutPreset = MacroStepTimeoutPreset.NORMAL,
    val customAppMacros: List<CustomAppMacro> = emptyList(),
    val selectedAudioModelId: String = "",
    val selectedTranscriptionModelId: String = "",
    val projectSlotModels: Map<com.example.vyomcore.VyomApiProjectSlot, String> = emptyMap(),
    val activeVoiceName: String = "Puck",
    val favoriteVoices: Set<String> = emptySet(),
    val selectedOfflineVoiceId: String = "",
    val offlinePitch: Float = 1.0f,
    val offlineSpeed: Float = 1.0f,
    val activePresetId: String = "british_butler",
    val customAccent: String = "Neutral",
    val customEmotion: String = "Normal",
    val customIntensity: String = "Balanced",
    val customFreeformPrompt: String = "",
    val autoWhisperAtNight: Boolean = true,
    val autoWhisperStartHour: Int = 22,
    val autoWhisperEndHour: Int = 7,
    val preWhisperPresetId: String = "",
    val soundPack: SoundPack = SoundPack.MK2_JARVIS,
    val sfxVolume: Float = 0.85f,
    val syncOrbVisualPulses: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val whisperSfxBehavior: WhisperSfxBehavior = WhisperSfxBehavior.MUTE_ALL,
    val respectPhoneSilentMode: Boolean = true,
    val cueToggles: Map<HudSoundCue, Boolean> = defaultHudCueToggles(),
    val customSwitchOffWords: List<CustomSwitchOffWord> = emptyList(),
    val disabledDefaultSwitchOffWords: Set<String> = emptySet(),
    val idleAutoOffSeconds: Int = IdleAutoOffOption.SEC_30.seconds,
    val speakSwitchOffSignOff: Boolean = true,
    val wakeSensitivity: WakeWordSensitivity = WakeWordSensitivity.MEDIUM,
    val afterAutoOffAction: AfterAutoOffAction = AfterAutoOffAction.RESUME_WAKE_WORD,
    val wakeStandbyPolicy: WakeWordStandbyPolicy = WakeWordStandbyPolicy.SCREEN_ON_ONLY,
    val primaryAutoOffPhrase: String = WakeWordContract.DEFAULT_AUTO_OFF_PHRASE,
    val showLowerScreenOrbInBackground: Boolean = true,
    val keepLiveRunningWhenScreenOff: Boolean = true,
    val showLiveSubtitlePill: Boolean = true,
    val floatingOrbSize: FloatingOrbSize = FloatingOrbSize.STANDARD,
    val floatingOrbBottomMarginDp: Int = 24,
    val etiquette: RespectEtiquetteConfig = RespectEtiquetteConfig(),
    val autoReply: AutoReplyConfig = AutoReplyConfig(),
    val earbudReadout: EarbudReadoutConfig = EarbudReadoutConfig(),
    val usePreviousChatsAndMemory: Boolean = true,
    val autoLearnFactsFromChats: Boolean = true,
    val continueLastChatOnOpen: Boolean = true,
    val crossChatMemoryEnabled: Boolean = true,
    val customMasterPrompt: String = "",
    val applyCustomPromptEnabled: Boolean = true,
    val showPipelineTrace: Boolean = false,
    val generativeHudCardsEnabled: Boolean = true,
    val biometricGuardConfig: BiometricGuardConfig = BiometricGuardConfig(),
    val dictationStyle: DictationStyle = DictationStyle.CLEAN_CASUAL,
    val airHandMouseSmoothingAlpha: Float = AirHandMouseConfig.DEFAULT_EMA_ALPHA,
    val airHandMousePinchThreshold: Float = AirHandMouseConfig.DEFAULT_PINCH_THRESHOLD,
    val airHandMouseExtraGesturesEnabled: Boolean = true,
    val airHandMousePowerOffSign: PowerOffSign = PowerOffSign.ROCK_ON,
    val airHandMouseNoHandIdleTimeoutSec: Int = AirHandMouseConfig.DEFAULT_NO_HAND_IDLE_TIMEOUT_SEC,
    val autoSkipYouTubeAdsEnabled: Boolean = false,
    val continuousVoiceNavEnabled: Boolean = true,
    val autoWakeConfig: AutoWakeConfig = AutoWakeConfig(),
    val universalVisionAgentEnabled: Boolean = true,
    val universalVisionAgentMaxSteps: Int = 8,
    val universalVisionAgentConfirmHighRisk: Boolean = true,
    val universalVisionAgentBlockedPackages: Set<String> = DEFAULT_BLOCKED_SENSITIVE_PACKAGES,
    val behavior: com.example.vyomcore.AssistantBehaviorConfig = com.example.vyomcore.AssistantBehaviorConfig(),
) {
    fun selectedModelForSlot(slot: ModelWorkSlot): String = when (slot) {
        ModelWorkSlot.AUDIO -> selectedAudioModelId
        ModelWorkSlot.TRANSCRIPTION -> selectedTranscriptionModelId
    }

    fun withModelForSlot(slot: ModelWorkSlot, modelId: String): JarvisSettings = when (slot) {
        ModelWorkSlot.AUDIO -> copy(selectedAudioModelId = modelId)
        ModelWorkSlot.TRANSCRIPTION -> copy(selectedTranscriptionModelId = modelId)
    }

    fun allSlotSelections(): Map<ModelWorkSlot, String> =
        ModelWorkSlot.entries.associateWith { selectedModelForSlot(it) }

    fun selectedModelForProjectSlot(slot: com.example.vyomcore.VyomApiProjectSlot): String =
        projectSlotModels[slot].orEmpty()

    fun withModelForProjectSlot(
        slot: com.example.vyomcore.VyomApiProjectSlot,
        modelId: String,
    ): JarvisSettings {
        val updated = LinkedHashMap(projectSlotModels)
        if (modelId.isBlank()) {
            updated.remove(slot)
        } else {
            updated[slot] = modelId
        }
        return copy(projectSlotModels = updated)
    }

    fun allProjectSlotSelections(): Map<com.example.vyomcore.VyomApiProjectSlot, String> =
        com.example.vyomcore.VyomApiProjectSlot.entries.associateWith { selectedModelForProjectSlot(it) }
}

val DEFAULT_BLOCKED_SENSITIVE_PACKAGES: Set<String> = setOf(
    "com.google.android.apps.nbu.paisa.user",
    "net.one97.paytm",
    "com.phonepe.app",
    "in.org.npci.upiapp",
    "com.sbi.upi",
    "com.google.android.apps.authenticator2",
    "com.azure.authenticator",
    "com.android.settings",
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
    val callPhonePermissionGranted: Boolean = false,
    val pendingMessageDraft: PendingMessageDraft? = null,
    val shoppingList: List<String> = emptyList(),
    val lastMentionedPlaceOrNumber: String = "",
    val requestContactsPermEventId: Int = 0,
    val requestCallPhonePermEventId: Int = 0,
    val requestScreenShareEventId: Int = 0,
    val requestDrivePickerEventId: Int = 0,
    val accessibilityServiceEnabled: Boolean = false,
    val isAppInForeground: Boolean = true,
    val screenAutomationStepBanner: String = "",
    val pendingSendConfirmationPrompt: String? = null,
    val pendingPlayStoreApp: String? = null,
    val macroRunning: Boolean = false,
    val macroProgressBanner: String = "",
    val projectApiKeyPreviews: Map<com.example.vyomcore.VyomApiProjectSlot, String> = emptyMap(),
    val geminiLiveKeyPreview: String = "",
    val geminiLiveWsTestBusy: Boolean = false,
    val geminiLiveWsTestSuccess: Boolean? = null,
    val geminiLiveWsTestMessage: String = "",
    val availableGeminiModels: List<GeminiAvailableModel> = emptyList(),
    val slotSelectionNotices: Map<ModelWorkSlot, String> = emptyMap(),
    val projectSlotModelNotices: Map<com.example.vyomcore.VyomApiProjectSlot, String> = emptyMap(),
    val modelsRefreshLoading: Boolean = false,
    val modelsRefreshError: String? = null,
    val modelsLastRefreshedMillis: Long = 0L,
    val lastRouteBadge: String = "",
    val lastModelUsed: String = "",
    val lastTurnLatencyMs: Long = 0L,
    val sessionEstimatedTokens: Int = 0,
    val cloudUserEmail: String = "",
    val cloudUserName: String = "",
    val cloudSyncActive: Boolean = false,
    val cloudSyncBusy: Boolean = false,
    val cloudSyncStatusMessage: String = "",
    val cloudLastSyncedMillis: Long = 0L,
    val activeVisualPulse: HudVisualPulse = HudVisualPulse.NONE,
    val isWhisperModeActive: Boolean = false,
    val availableOfflineVoices: List<OfflineVoiceInfo> = emptyList(),
    val extendedGeminiVoices: List<ExtendedGeminiVoice> = emptyList(),
    val extendedVoicesLoading: Boolean = false,
    val extendedVoicesSyncStatus: String = "",
    val replyHistory: List<ReplyHistoryEntry> = emptyList(),
    val headsetState: HeadsetState = HeadsetState(),
    val memoryRecalledBadge: String = "",
    val standingRules: List<StandingRule> = emptyList(),
    val lastPipelineTrace: PipelineTrace? = null,
    val onDeviceAiStatus: OnDeviceAiStatus = OnDeviceAiStatus(OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK),
    val backgroundTasks: List<BackgroundTaskRecord> = emptyList(),
    val notificationDigestReport: NotificationDigestReport? = null,
    val unreadDigestCount: Int = 0,
    val focusGuardState: FocusGuardState = FocusGuardState(),
    val documentStudyState: DocumentStudyState = DocumentStudyState(),
    val quickCallContacts: List<QuickCallContact> = emptyList(),
    val lastWebhookResult: WebhookExecutionResult? = null,
    val latestA2uiCard: A2uiDocument? = null,
    val arVisionBoxes: List<ArVisionTargetBox> = emptyList(),
    val selectedArBoxId: String? = null,
    val isArScanning: Boolean = false,
    val frozenCameraBitmap: Bitmap? = null,
    val rambleDictationState: RambleDictationState = RambleDictationState(),
    val ambientTriggerRules: List<AmbientContextTriggerRule> = emptyList(),
    val companionBridgeState: CompanionBridgeState = CompanionBridgeState(),
    val spatialAudioSupported: Boolean = false,
    val tactilePrimitivesSupported: Boolean = false,
    val pendingNfcWriteUri: String? = null,
    val lastBubbleNotice: String? = null,
    val airHandMouseState: AirHandMouseStatusSnapshot = AirHandMouseStatusSnapshot(),
    val agentCursorState: AgentCursorState = AgentCursorState(),
    val agentMissionState: AgentMissionState = AgentMissionState(),
    val agentDiagnostics: AgentDiagnosticsSnapshot = AgentDiagnosticsSnapshot(),
    val multitaskQueue: MultitaskQueueSnapshot = MultitaskQueueSnapshot(),
    val autoWakeState: AutoWakeSnapshot = AutoWakeSnapshot(),
    val pcControlModeEnabled: Boolean = false,
    val pcControlNoticeEventId: Int = 0,
    val pcControlNoticeMessage: String = "",
    val connectorsSnapshot: com.example.connectors.ConnectorsHubSnapshot = com.example.connectors.ConnectorsHubSnapshot(),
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
