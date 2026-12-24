package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.bluetooth.BluetoothDevice
import android.provider.OpenableColumns
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.accessibility.AgentCursorController
import com.example.accessibility.AirHandMouseConfig
import com.example.accessibility.AirHandMouseController
import com.example.accessibility.HandLandmarkerModelManager
import com.example.accessibility.AirHandNoHandIdleOption
import com.example.accessibility.AutoWakeAction
import com.example.accessibility.AutoWakeConfig
import com.example.accessibility.AutoWakeController
import com.example.accessibility.AutoWakeForegroundService
import com.example.accessibility.ContextualNavAction
import com.example.accessibility.ForegroundAppContextRouter
import com.example.accessibility.PowerOffSign
import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationExecutor
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ScrollDistance
import com.example.accessibility.VisualAppLauncher
import com.example.accessibility.ZioAccessibilityService
import com.example.accessibility.ZioGestureAccessibilityService
import com.example.admin.BiometricCommandGuard
import com.example.admin.BiometricGuardConfig
import com.example.admin.DeviceAdminEvents
import com.example.admin.EncryptionState
import com.example.admin.JarvisDeviceAdminManager
import com.example.admin.LocalDeviceCommand
import com.example.admin.LockComplexityLevel
import com.example.admin.ProtectedCommandAction
import com.example.admin.VoiceDeviceCommandHandler
import androidx.compose.ui.graphics.toArgb
import com.example.live.ArCameraVisionEngine
import com.example.live.ArVisionTargetBox
import com.example.live.FloatingOrbSize
import com.example.live.JarvisTask
import com.example.live.JarvisTasksCodec
import com.example.live.LiveChatMessage
import com.example.live.LiveIntegrations
import com.example.live.LiveInterpreterEngine
import com.example.live.LiveInterpreterState
import com.example.live.LiveMediaAttachment
import com.example.live.LiveMediaResolver
import com.example.live.LiveMessageSender
import com.example.live.LiveOverlaySettings
import com.example.live.LiveSessionController
import com.example.live.LiveSessionHostBridge
import com.example.live.LiveSessionPhase
import com.example.live.LiveVisualCard
import com.example.live.LiveVoiceForegroundService
import com.example.live.MediaKind
import com.example.live.ScreenShareBus
import com.example.live.ScreenShareForegroundService
import com.example.live.SpeakerSide
import com.example.live.VoiceStylePreset
import com.example.live.ZioBubbleHelper
import com.example.macro.AppMacroRequest
import com.example.macro.CustomAppMacro
import com.example.macro.CustomAppMacrosCodec
import com.example.macro.MacroStep
import com.example.macro.MacroStepTimeoutPreset
import com.example.macro.MacroStepType
import com.example.macro.ServiceMacroAccessibilityDriver
import com.example.macro.VoiceMacroRunner
import com.example.system.ActiveTimerSnapshot
import com.example.system.AmbientContextTriggerRule
import com.example.system.AmbientTriggerType
import com.example.system.AppFunctionCallResult
import com.example.system.BackgroundTaskKind
import com.example.system.BackgroundTaskOrchestrator
import com.example.system.BackgroundTaskStatus
import com.example.system.CallOutcome
import com.example.system.CommunicationsManager
import com.example.system.CommunicationsSafety
import com.example.system.CompanionBridgeState
import com.example.system.CompanionCommandPacket
import com.example.system.CompanionCommandType
import com.example.system.ConsoleArchiveCodec
import com.example.system.ConsoleArchiveStore
import com.example.system.ConsoleBranch
import com.example.system.ConsoleCategory
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.system.ConsoleTextMetrics
import com.example.system.DesktopHandoffServer
import com.example.system.DistractingAppOption
import com.example.system.DocumentStudyEngine
import com.example.system.EverydayDeviceActions
import com.example.system.FocusGuardEngine
import com.example.system.HandoffHudSnapshot
import com.example.system.HandoffSnapshotCodec
import com.example.system.HudSoundCue
import com.example.system.HudSoundEngine
import com.example.system.HudVisualPulse
import com.example.system.JarvisDeviceCapabilities
import com.example.system.JarvisRoutine
import com.example.system.JarvisRoutinesCodec
import com.example.system.JarvisSoundCue
import com.example.system.JarvisSoundFx
import com.example.system.JarvisWidgetProvider
import com.example.system.NfcContextTriggerEngine
import com.example.system.NotificationDigestEngine
import com.example.system.PcRemoteCommandType
import com.example.system.QuickCallContact
import com.example.system.QuickCallContactsStore
import com.example.system.SoundPack
import com.example.system.TactileHapticEngine
import com.example.system.TactilePattern
import com.example.system.WebhookBridgeEngine
import com.example.system.WebhookConfig
import com.example.system.WhisperSfxBehavior
import com.example.system.WidgetSyncBus
import com.example.system.WidgetSyncCommand
import com.example.system.ZioAppFunctionHost
import com.example.system.ZioAppFunctionRegistry
import com.example.system.ZioCompanionBridge
import com.example.system.ZioControlDeckWidgetProvider
import com.example.system.ZioHudSnapshotPacket
import com.example.system.ZioNfcPayload
import com.example.ui.a2ui.A2uiDocument
import com.example.ui.a2ui.ZioA2uiSchema
import org.json.JSONArray
import org.json.JSONObject
import com.example.system.MotionGestureConfig
import com.example.system.MotionGestureEvent
import com.example.system.MotionGestureSensorDriver
import com.example.system.NetworkConnectivityMonitor
import com.example.system.AudioOutputMonitor
import com.example.system.AutoReplyApp
import com.example.system.AutoReplyConfig
import com.example.system.AutoReplyEngine
import com.example.system.AutoReplyMode
import com.example.system.EarbudReadoutConfig
import com.example.system.EarbudReadoutCoordinator
import com.example.system.EarbudReadoutMode
import com.example.system.EarbudVoiceReplyIntent
import com.example.system.IncomingMessageBus
import com.example.system.IncomingReplyableMessage
import com.example.system.NotificationContextFilter
import com.example.system.NotificationFeedStore
import com.example.system.OfflineFallbackResponder
import com.example.system.PendingMessageDraft
import com.example.system.PhoneTypeFilter
import com.example.system.ProactiveCommuteHelper
import com.example.system.ProactiveContextSnapshot
import com.example.system.ProactiveContextStore
import com.example.system.RelationshipCodec
import com.example.system.RemoteInputDispatcher
import com.example.system.ReplyHistoryEntry
import com.example.system.ReplyHistoryStore
import com.example.system.ReplySource
import com.example.system.RespectEtiquetteConfig
import com.example.system.RespectEtiquetteEngine
import com.example.system.RespectLevel
import com.example.system.RoutineAction
import com.example.system.SettingsPanelTarget
import com.example.system.TravelSearchKind
import com.example.system.WeatherNavigationClient
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.toPalette
import com.example.firebase.CloudProfilePayload
import com.example.firebase.ZioCloudRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "VoiceEngineViewModel"

interface VyomHubBridge {
    fun isConfigured(): Boolean
    fun shouldHandleViaHub(query: String): Boolean
    fun shouldSyncToBackend(query: String): Boolean
    fun shouldCheckBackendBeforeOutput(query: String, useSearchGrounding: Boolean): Boolean
    fun buildSharedContextSnippet(): String
    fun saveSharedMemory(content: String, key: String? = null)
    fun recordUserInput(userText: String)
    fun recordAssistantReply(assistantReply: String)
    suspend fun refreshContextBeforeOutput(): Boolean
    suspend fun runHubTurn(
        prompt: String,
        checkBackendFirst: Boolean,
        userAlreadyRecorded: Boolean,
    ): String
    fun recordStandardTurn(userText: String, assistantReply: String)
    suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String> =
        false to "PC Hub bridge not connected."
    fun isPcOnline(): Boolean = false
    suspend fun sendDirectPcCommand(action: String, params: org.json.JSONObject): Pair<Boolean, String> =
        sendAgentPcCommand(action, params.toString())
    fun getSharedMemories(): List<String> = emptyList()
}

class VoiceEngineViewModel(application: Application) : AndroidViewModel(application) {

    @Volatile
    var vyomHubBridge: VyomHubBridge? = null

    @Volatile
    private var activeTurnSyncToBackend: Boolean = false

    private val prefs = application.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
    private val initialSettings = loadSettings()
    private val initialNotes = loadSavedNotes()
    private val initialTasks = loadTasks()
    private val initialShoppingList = loadShoppingList()
    private val initialRoutines = loadRoutines()
    private val consoleStore = ConsoleArchiveStore(application)
    private val initialConsoleBranches = consoleStore.load()
    private val proactiveStore = ProactiveContextStore(application)
    private val initialProactive = proactiveStore.load()
    private val episodicStore = EpisodicMemoryStore(application)
    private val initialEpisodicMemories = episodicStore.load()
    private val chatHistoryStore = PersistentChatHistoryStore(application)
    private var activeChatSession = ActiveChatSession()
    private val standingRuleStore = StandingRuleStore(application)
    private val initialStandingRules = standingRuleStore.load()
    private val apiKeyStore = EncryptedApiKeyStore(application)
    private val initialHasCustomKey = apiKeyStore.hasKey()
    private val initialMaskedKey = if (initialHasCustomKey) apiKeyStore.getMaskedPreview() else ""
    private val initialAvailableModels = GeminiModelSelector.decodeModelsJson(
        prefs.getString(KEY_AVAILABLE_GEMINI_MODELS_JSON, null),
    )
    private val initialModelsLastRefreshed = prefs.getLong(KEY_MODELS_LAST_REFRESHED, 0L)
    private val assistantRepo = JarvisAssistantRepository(
        customApiKeyProvider = { apiKeyStore.loadKey() },
        engineModeProvider = { _uiState.value.settings.apiEngineMode },
        fastModelProvider = { _uiState.value.settings.selectedFastModelId },
        highModelProvider = { _uiState.value.settings.selectedHighModelId },
        availableModelsProvider = { _uiState.value.availableGeminiModels },
        onModelsFetched = { fetched ->
            viewModelScope.launch(Dispatchers.Main.immediate) {
                applyFetchedModels(fetched)
            }
        },
    )
    private var apiKeyTestJob: Job? = null
    private var modelRefreshJob: Job? = null
    private val adminManager = JarvisDeviceAdminManager(application)
    private val capabilities = JarvisDeviceCapabilities(application)
    private val comms = CommunicationsManager(application)
    private data class PendingDirectCall(val phoneNumber: String, val displayLabel: String)
    private var pendingDirectCall: PendingDirectCall? = null
    private var pendingCallTargetAfterContacts: Pair<String, PhoneTypeFilter>? = null
    private val networkMonitor = NetworkConnectivityMonitor(application)
    private val audioOutputMonitor = AudioOutputMonitor(application)
    private var earbudReadoutJob: Job? = null
    private val handoffServer = DesktopHandoffServer(
        snapshotProvider = { buildHandoffSnapshot() },
        onRemoteCommand = { cmd ->
            viewModelScope.launch(Dispatchers.Main) {
                submitTextQuery(cmd)
            }
        },
    )
    private val motionDriver = MotionGestureSensorDriver(
        context = application,
        onGestureDetected = { gesture ->
            viewModelScope.launch(Dispatchers.Main) {
                handleMotionGesture(gesture)
            }
        },
    )

    private val screenExecutor = ScreenAutomationExecutor(application, assistantRepo)
    private var pendingSendConfirmAction: (() -> Unit)? = null
    private var pendingClarificationOriginalInput: String? = null
    private var stepBannerClearJob: Job? = null
    private val macroDriver by lazy {
        ServiceMacroAccessibilityDriver(
            context = getApplication(),
            capabilities = capabilities,
            onSaveAiToConsole = { appName, prompt, response ->
                try {
                    val promptPreview = prompt
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                        .take(44)
                        .ifEmpty { "Prompt" }
                    val branchTitle = "$appName: $promptPreview"
                    val formattedBody = buildString {
                        append("# ").append(appName).append(" Harvest\n\n")
                        append("**Prompt:** ").append(prompt.trim()).append("\n\n")
                        append("---\n\n")
                        append(response.trim())
                    }
                    val entryId = saveUnlimitedTextToConsole(
                        branchId = null,
                        title = branchTitle,
                        category = ConsoleCategory.NOTE,
                        content = formattedBody,
                        sourceLabel = appName,
                    )
                    entryId.isNotBlank()
                } catch (_: Exception) {
                    false
                }
            },
            onBringZioForeground = {
                try {
                    val appCtx = getApplication<Application>()
                    val launchIntent = appCtx.packageManager.getLaunchIntentForPackage(appCtx.packageName)?.apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                        )
                    }
                    if (launchIntent != null) {
                        appCtx.startActivity(launchIntent)
                    }
                } catch (_: Exception) {
                    // Best-effort foreground return
                }
            },
        )
    }
    private var activeMacroRunner: VoiceMacroRunner? = null
    private var activeMacroJob: Job? = null
    private var macroBannerClearJob: Job? = null
    private var ambientContextReceiver: BroadcastReceiver? = null
    private var awaitingRambleSpeech: Boolean = false
    private var lastCompanionSnapshotSignature: String = ""

    private val _uiState = MutableStateFlow(
        VoiceUiState(
            status = VoiceEngineStatus.IDLE,
            speechSupported = SpeechRecognizer.isRecognitionAvailable(application),
            securitySnapshot = adminManager.getSecuritySnapshot(),
            savedNotes = initialNotes,
            episodicMemories = initialEpisodicMemories,
            tasks = initialTasks,
            shoppingList = initialShoppingList,
            routines = initialRoutines,
            weatherSnapshot = initialProactive.weather,
            lastProactiveSyncMillis = initialProactive.lastSyncMillis,
            cachedDailyBriefing = initialProactive.cachedBriefing,
            commuteStatusSummary = initialProactive.commuteStatus.ifBlank {
                ProactiveCommuteHelper.buildCommuteStatus(
                    destination = initialSettings.commuteDestination,
                    weather = initialProactive.weather,
                )
            },
            notificationAccessEnabled = NotificationFeedStore.isListenerEnabled(application),
            contactsPermissionGranted = comms.hasContactsPermission(),
            callPhonePermissionGranted = comms.hasCallPhonePermission(),
            indexedAppCount = capabilities.getIndexedAppCount(),
            consoleBranches = initialConsoleBranches,
            motionSensorsAvailable = motionDriver.sensorsAvailable,
            accessibilityServiceEnabled = ScreenControlBus.isServiceEnabledInSystem(application),
            hasCustomApiKey = initialHasCustomKey,
            maskedApiKeyPreview = initialMaskedKey,
            apiKeyTestStatus = if (initialHasCustomKey) ApiKeyTestStatus.ReadyUntested else ApiKeyTestStatus.Unset,
            availableGeminiModels = initialAvailableModels,
            modelsLastRefreshedMillis = initialModelsLastRefreshed,
            settings = initialSettings,
        ),
    )
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    /**
     * Separate high-frequency audio stream (0..100) so canvas animations and telemetry
     * read live audio without triggering recompositions across the Home screen.
     */
    private val _liveAudioLevel = MutableStateFlow(0f)
    val liveAudioLevel: StateFlow<Float> = _liveAudioLevel.asStateFlow()

    private val _navigateHomeEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateHomeEvents: SharedFlow<Unit> = _navigateHomeEvents.asSharedFlow()

    private val _navigateDeskDockEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateDeskDockEvents: SharedFlow<Unit> = _navigateDeskDockEvents.asSharedFlow()

    private val _navigateLiveEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateLiveEvents: SharedFlow<Unit> = _navigateLiveEvents.asSharedFlow()

    private val _navigateFocusGuardEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateFocusGuardEvents: SharedFlow<Unit> = _navigateFocusGuardEvents.asSharedFlow()

    private val _navigateInterpreterEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateInterpreterEvents: SharedFlow<Unit> = _navigateInterpreterEvents.asSharedFlow()

    private val _navigateDocBuddyEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val navigateDocBuddyEvents: SharedFlow<Unit> = _navigateDocBuddyEvents.asSharedFlow()

    private val _dismissToPreviousAppEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val dismissToPreviousAppEvents: SharedFlow<Unit> = _dismissToPreviousAppEvents.asSharedFlow()

    private val liveInterpreterEngine = LiveInterpreterEngine(
        context = application,
        assistantRepository = assistantRepo,
        etiquetteProvider = { _uiState.value.settings.etiquette },
        isOnlineProvider = { !_uiState.value.isEffectivelyOffline },
    )
    val interpreterState: StateFlow<LiveInterpreterState>
        get() = liveInterpreterEngine.state

    private val appFunctionHost = object : ZioAppFunctionHost {
        override fun onCreateNote(text: String): AppFunctionCallResult {
            viewModelScope.launch(Dispatchers.Main.immediate) { addMemoryNote(text) }
            return AppFunctionCallResult(true, "zio.createNote", "Saved note: $text")
        }

        override fun onAddTask(title: String, kind: String): AppFunctionCallResult {
            val created = addTask(title)
            return if (created != null) {
                AppFunctionCallResult(
                    true,
                    "zio.addTask",
                    "Added $kind: ${created.title}",
                    JSONObject().put("id", created.id).put("title", created.title).toString(),
                )
            } else {
                AppFunctionCallResult(false, "zio.addTask", "Task title was empty.")
            }
        }

        override fun onListTasks(): AppFunctionCallResult {
            val tasks = _uiState.value.tasks
            val arr = JSONArray()
            tasks.forEach { t ->
                arr.put(JSONObject().put("id", t.id).put("title", t.title).put("completed", t.completed))
            }
            return AppFunctionCallResult(
                true,
                "zio.listTasks",
                "${tasks.size} task(s) available.",
                JSONObject().put("tasks", arr).toString(),
            )
        }

        override fun onRunCustomRoutine(routineNameOrId: String): AppFunctionCallResult {
            val match = _uiState.value.routines.firstOrNull {
                it.id.equals(routineNameOrId, ignoreCase = true) ||
                    it.title.equals(routineNameOrId, ignoreCase = true) ||
                    it.triggerPhrase.equals(routineNameOrId, ignoreCase = true)
            } ?: return AppFunctionCallResult(false, "zio.runCustomRoutine", "Routine '$routineNameOrId' not found.")
            viewModelScope.launch(Dispatchers.Main.immediate) { executeRoutine(match) }
            return AppFunctionCallResult(true, "zio.runCustomRoutine", "Running routine '${match.title}'.")
        }

        override fun onToggleWhisperMode(enabled: Boolean?): AppFunctionCallResult {
            val curWhisper = _uiState.value.isWhisperModeActive
            val target = enabled ?: !curWhisper
            val presetId = if (target) "whisper_mode" else "british_butler"
            viewModelScope.launch(Dispatchers.Main.immediate) { setActiveStylePreset(presetId) }
            return AppFunctionCallResult(
                true,
                "zio.toggleWhisperMode",
                if (target) "Whisper mode enabled." else "Whisper mode disabled.",
                JSONObject().put("whisperEnabled", target).toString(),
            )
        }
    }

    private var idleAutoOffJob: Job? = null
    private var followUpNavJob: Job? = null

    @Volatile
    private var dismissAfterSpeech: Boolean = false

    private val ttsEngine = JarvisTtsEngine(
        context = application,
        onQueueFinished = { onTtsPlaybackFinished() },
        onWordPulse = { lastTtsPulseMs = System.currentTimeMillis() },
    )

    @Volatile
    private var voiceTurnEpoch = 0L

    @Volatile
    private var neuralTurnFellBack = false

    @Volatile
    private var activeTurnUsesNeural = false

    @Volatile
    private var activeTurnStreamClosed = true

    private val neuralTts = JarvisNeuralTtsClient(
        context = application,
        onSpeakingChanged = { speaking ->
            if (speaking) {
                lastTtsPulseMs = System.currentTimeMillis()
            }
        },
        onAudioLevel = { level ->
            if (speakingNow && activeTurnUsesNeural && !neuralTurnFellBack) {
                targetLevel = level
                if (level > 4f) {
                    lastTtsPulseMs = System.currentTimeMillis()
                }
            }
        },
        onQueueFinished = {
            val epoch = voiceTurnEpoch
            viewModelScope.launch(Dispatchers.Main) {
                if (epoch == voiceTurnEpoch && !neuralTurnFellBack) {
                    onTtsPlaybackFinished()
                }
            }
        },
        onFallbackSpeak = { fallbackText ->
            val epoch = voiceTurnEpoch
            val firstFallback = !neuralTurnFellBack
            neuralTurnFellBack = true
            viewModelScope.launch(Dispatchers.Main) {
                if (epoch != voiceTurnEpoch) return@launch
                if (firstFallback) {
                    ttsEngine.beginTurnStream()
                }
                ttsEngine.enqueueChunk(fallbackText, flushExisting = false)
                if (activeTurnStreamClosed) {
                    ttsEngine.markTurnStreamComplete()
                }
            }
        },
        customApiKeyProvider = { apiKeyStore.loadKey() },
        engineModeProvider = { _uiState.value.settings.apiEngineMode },
    )

    private val conversationHistory = mutableListOf<Content>()
    private val rollingSummary = StringBuilder()
    private var latestCameraFrame: Bitmap? = null
    private var pendingScreenPrompt: String? = null
    private var pausedWakeWordForLive = false
    private var pausedHandoffForLive = false
    private var activeLiveStreamingMsgId: String? = null
    private var lastTurnWasVoice = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var audioRecord: AudioRecord? = null
    private var audioRecordJob: Job? = null
    private var levelLoopJob: Job? = null
    private var restartJob: Job? = null
    private var liveVoiceWatchdogJob: Job? = null
    private var aiTurnJob: Job? = null
    private var proactiveSchedulerJob: Job? = null
    private var cloudObserverJob: Job? = null
    private var cloudProfileSyncJob: Job? = null
    private val cloudRepo: ZioCloudRepository? by lazy {
        if (isFirebaseInitialized()) ZioCloudRepository(getApplication()) else null
    }
    private val connectorsPrefs by lazy {
        com.example.connectors.ConnectorsPreferenceStore(getApplication())
    }
    private val appConnectorsPrefs by lazy {
        com.example.connectors.AppConnectorsPreferenceStore(getApplication())
    }
    private val mcpPrefs by lazy {
        com.example.connectors.McpPreferenceStore(getApplication())
    }
    private val multitaskOrchestrator by lazy {
        com.example.agent.MultitaskOrchestrator(
            scope = viewModelScope,
            onCursorPinChanged = { pinned, badge ->
                AgentCursorController.setAgentCursorPinned(pinned, badge)
            },
        )
    }

    @Volatile
    private var active = false

    @Volatile
    private var simulating = false

    @Volatile
    private var speakingNow = false

    @Volatile
    private var thinkingNow = false

    @Volatile
    private var lockAfterSpeech = false

    @Volatile
    private var targetLevel = 0f

    @Volatile
    private var lastTtsPulseMs = 0L

    @Volatile
    private var lastRecognizerActivityMs = 0L

    @Volatile
    private var lastTurnStartMs = 0L

    private var autoResumeAfterSpeech = true
    private var smoothedLevel = 0f
    private var simStartNanos = 0L
    private var simWordTimerSec = 0.0
    private var phraseIndex = 0
    private var wordIndex = 0
    private var notifiedMicDenied = false
    private var consecutiveSpeechErrors = 0

    private val liveHostBridge = object : LiveSessionHostBridge {
        override fun onHostRequestToggleMute() {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                toggleLiveMicMute()
            }
        }

        override fun onHostRequestBargeIn() {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                bargeInLiveTurn()
            }
        }

        override fun onHostRequestEndLive(reason: String) {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                performSwitchOff(reason = reason, speakSignOff = false)
            }
        }

        override fun onHostRequestPauseForCall() {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                pauseLiveHardwareOnly()
            }
        }

        override fun onHostRequestResumeFromCall() {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                resumeLiveHardwareIfEligible()
            }
        }

        override fun onHostRequestPauseForScreenOff() {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                pauseLiveHardwareOnly()
            }
        }

        override fun onHostRequestResumeFromScreenOff() {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                resumeLiveHardwareIfEligible()
            }
        }
    }

    init {
        LiveSessionController.setOverlaySettings(
            LiveOverlaySettings(
                showLowerScreenOrbInBackground = initialSettings.showLowerScreenOrbInBackground,
                keepLiveRunningWhenScreenOff = initialSettings.keepLiveRunningWhenScreenOff,
                showLiveSubtitlePill = initialSettings.showLiveSubtitlePill,
                floatingOrbSize = initialSettings.floatingOrbSize,
                floatingOrbBottomMarginDp = initialSettings.floatingOrbBottomMarginDp,
            ),
        )
        LiveSessionController.attachHostBridge(liveHostBridge)
        LiveSessionController.onForceStopMicRequested = { reason ->
            mainHandler.post {
                stopMicHardwareOnly(reason)
            }
        }
        viewModelScope.launch {
            _uiState.collect { st ->
                if (!st.liveState.active) return@collect
                val snap = LiveSessionController.snapshot.value
                LiveSessionController.setWhisperMode(st.isWhisperModeActive)
                if (snap.pausedForCall || snap.pausedForScreenOff) return@collect
                val nextPhase = when {
                    st.liveState.micMuted || st.liveState.paused -> LiveSessionPhase.MUTED
                    st.status == VoiceEngineStatus.SPEAKING -> LiveSessionPhase.SPEAKING
                    st.status == VoiceEngineStatus.THINKING -> LiveSessionPhase.THINKING
                    st.isListening -> LiveSessionPhase.LISTENING
                    else -> LiveSessionPhase.LISTENING
                }
                val caption = when {
                    st.liveState.micMuted -> "Mic muted"
                    st.liveState.paused -> "Paused"
                    st.status == VoiceEngineStatus.SPEAKING -> st.assistantReply.ifBlank { "Speaking…" }
                    st.status == VoiceEngineStatus.THINKING -> st.interim.ifBlank { st.lastUserCommand.ifBlank { "Thinking…" } }
                    st.interim.isNotBlank() -> st.interim
                    else -> "Listening…"
                }
                if (snap.phase != nextPhase || snap.liveCaptionText != caption.take(120)) {
                    LiveSessionController.transitionTo(nextPhase, caption.take(120))
                }
            }
        }
        ttsEngine.setSpeechRate(initialSettings.speechRate)
        ttsEngine.setVoiceStyle(initialSettings.voiceStyle)
        neuralTts.setSpeechRate(initialSettings.speechRate)
        neuralTts.setVoiceStyle(initialSettings.voiceStyle)
        neuralTts.setVoiceName(initialSettings.activeVoiceName)
        val initialPreset = VoiceStyleDeliveryEngine.findPreset(initialSettings.activePresetId)
            ?: VoiceStyleDeliveryEngine.defaultPreset()
        ttsEngine.setOfflineVoiceParams(
            voiceId = initialSettings.selectedOfflineVoiceId,
            pitch = initialPreset.offlinePitch,
            speed = initialPreset.offlineSpeed,
            volume = initialPreset.volumeScale,
        )
        val offlineList = ttsEngine.getAvailableOfflineVoices()
        val cachedExtendedVoices = decodeExtendedVoices(prefs.getString(KEY_EXTENDED_GEMINI_VOICES_JSON, null))
        _uiState.update {
            it.copy(
                availableOfflineVoices = offlineList,
                extendedGeminiVoices = cachedExtendedVoices,
                isWhisperModeActive = initialPreset.muteHudChimes,
            )
        }
        checkNightAutoWhisperWindow()
        if (initialSettings.continueLastChatOnOpen) {
            restorePersistedChatSession()
        }
        ReplyHistoryStore.loadFromPrefs(prefs)
        FocusGuardEngine.loadFromPrefs(prefs)
        ZioAppFunctionRegistry.registerHost(appFunctionHost)
        val initialOnDeviceAi = OnDeviceAiProvider.probeStatus(application)
        val initialQuickCall = QuickCallContactsStore.load(application)
        val initialBiometricConfig = BiometricCommandGuard.loadConfig(application)
        val initialAmbientRules = NfcContextTriggerEngine.loadRules(prefs)
        val spatialSupported = HudSoundEngine.isSpatialAudioActive(application)
        val tactileSupported = TactileHapticEngine.supportsRichPrimitives(application)
        _uiState.update {
            it.copy(
                replyHistory = ReplyHistoryStore.entries.value,
                headsetState = audioOutputMonitor.headsetState.value,
                standingRules = initialStandingRules,
                onDeviceAiStatus = initialOnDeviceAi,
                focusGuardState = FocusGuardEngine.state.value,
                backgroundTasks = BackgroundTaskOrchestrator.tasks.value,
                documentStudyState = DocumentStudyEngine.state.value,
                quickCallContacts = initialQuickCall,
                unreadDigestCount = NotificationDigestEngine.snapshotUnread().size,
                ambientTriggerRules = initialAmbientRules,
                companionBridgeState = ZioCompanionBridge.state.value,
                spatialAudioSupported = spatialSupported,
                tactilePrimitivesSupported = tactileSupported,
                settings = it.settings.copy(biometricGuardConfig = initialBiometricConfig),
            )
        }
        refreshConnectorsState()
        ZioCompanionBridge.setCommandHandler { pkt ->
            viewModelScope.launch(Dispatchers.Main) {
                handleCompanionCommand(pkt)
            }
        }
        viewModelScope.launch {
            ZioCompanionBridge.state.collect { cb ->
                _uiState.update { it.copy(companionBridgeState = cb) }
            }
        }
        viewModelScope.launch {
            _uiState.collect { st ->
                publishCompanionSnapshot(st)
            }
        }
        registerAmbientContextReceiver(application)
        viewModelScope.launch {
            BackgroundTaskOrchestrator.tasks.collect { list ->
                _uiState.update { it.copy(backgroundTasks = list) }
            }
        }
        viewModelScope.launch {
            FocusGuardEngine.state.collect { fg ->
                _uiState.update { it.copy(focusGuardState = fg) }
            }
        }
        viewModelScope.launch {
            DocumentStudyEngine.state.collect { ds ->
                _uiState.update { it.copy(documentStudyState = ds) }
            }
        }
        viewModelScope.launch {
            WebhookBridgeEngine.lastResult.collect { wr ->
                _uiState.update { it.copy(lastWebhookResult = wr) }
            }
        }
        viewModelScope.launch {
            QuickCallContactsStore.contacts.collect { qc ->
                _uiState.update { it.copy(quickCallContacts = qc) }
            }
        }
        viewModelScope.launch {
            WidgetSyncBus.events.collect { ev ->
                when (ev) {
                    WidgetSyncCommand.WHISPER_TOGGLED -> {
                        val presetId = prefs.getString(KEY_ACTIVE_PRESET_ID, "british_butler").orEmpty()
                        val preset = VoiceStyleDeliveryEngine.findPreset(presetId) ?: VoiceStyleDeliveryEngine.defaultPreset()
                        _uiState.update {
                            it.copy(
                                isWhisperModeActive = preset.muteHudChimes,
                                settings = it.settings.copy(activePresetId = preset.id),
                            )
                        }
                    }
                    WidgetSyncCommand.AUTO_REPLY_TOGGLED -> {
                        val loaded = AutoReplyEngine.loadConfig(prefs)
                        _uiState.update { it.copy(settings = it.settings.copy(autoReply = loaded)) }
                    }
                    WidgetSyncCommand.TORCH_TOGGLED -> refreshSecuritySnapshot()
                }
            }
        }
        viewModelScope.launch {
            ReplyHistoryStore.entries.collect { history ->
                _uiState.update { it.copy(replyHistory = history) }
            }
        }
        viewModelScope.launch {
            audioOutputMonitor.headsetState.collect { headset ->
                _uiState.update { it.copy(headsetState = headset) }
            }
        }
        viewModelScope.launch {
            IncomingMessageBus.events.collect { incoming ->
                handleIncomingEarbudMessage(incoming)
            }
        }
        viewModelScope.launch {
            ttsEngine.ttsAvailable.collect { available ->
                _uiState.update { it.copy(ttsSupported = available) }
            }
        }
        viewModelScope.launch {
            WakeWordBus.wakeEvents.collect { event ->
                onWakeWordTriggered(event.followUpQuery)
            }
        }
        viewModelScope.launch {
            DeviceAdminEvents.changes.collect {
                refreshSecuritySnapshot()
            }
        }
        viewModelScope.launch {
            NotificationFeedStore.items.collect { list ->
                _uiState.update {
                    it.copy(
                        notifications = list,
                        unreadDigestCount = NotificationDigestEngine.snapshotUnread().size,
                    )
                }
            }
        }
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isNetworkOnline = online) }
            }
        }
        viewModelScope.launch {
            handoffServer.state.collect { serverState ->
                _uiState.update { it.copy(handoffState = serverState) }
            }
        }
        viewModelScope.launch {
            ScreenControlBus.serviceConnected.collect { connected ->
                val enabled = connected || ScreenControlBus.isServiceEnabledInSystem(getApplication())
                _uiState.update { it.copy(accessibilityServiceEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            ScreenControlBus.stepBanner.collect { banner ->
                _uiState.update { it.copy(screenAutomationStepBanner = banner) }
                stepBannerClearJob?.cancel()
                if (banner.isNotBlank()) {
                    stepBannerClearJob = viewModelScope.launch {
                        delay(4500L)
                        ScreenControlBus.clearStep()
                        _uiState.update { it.copy(screenAutomationStepBanner = "") }
                    }
                }
            }
        }
        viewModelScope.launch {
            com.example.agent.UniversalVisionAgentEngine.state.collect { mission ->
                _uiState.update { it.copy(agentMissionState = mission) }
                if (mission.isRunning) {
                    val activeScreen = multitaskOrchestrator.snapshot.value.activeTasks
                        .firstOrNull { it.lane == com.example.agent.TaskLane.SCREEN_AGENT }
                    if (activeScreen != null) {
                        multitaskOrchestrator.updateTaskProgress(
                            taskId = activeScreen.id,
                            step = mission.currentStep,
                            maxSteps = mission.maxSteps,
                            badge = mission.currentBadge,
                            thought = mission.lastThought,
                            status = if (mission.status == com.example.agent.AgentMissionStatus.AWAITING_CONFIRMATION) {
                                com.example.agent.TaskItemStatus.AWAITING_CONFIRM
                            } else {
                                com.example.agent.TaskItemStatus.RUNNING
                            },
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            multitaskOrchestrator.snapshot.collect { queue ->
                _uiState.update { it.copy(multitaskQueue = queue) }
            }
        }
        viewModelScope.launch {
            ScreenShareBus.isActive.collect { sharing ->
                _uiState.update { current ->
                    current.copy(liveState = current.liveState.copy(screenSharing = sharing))
                }
                if (sharing) {
                    val promptToRun = pendingScreenPrompt
                    if (promptToRun != null) {
                        pendingScreenPrompt = null
                        delay(450L)
                        analyzeCapturedScreenWithPrompt(promptToRun)
                    }
                }
            }
        }
        if (initialSettings.weatherEnabled && initialSettings.userCity.isNotBlank() && networkMonitor.isOnline.value && !initialSettings.manualOfflineMode) {
            refreshWeather(speakResult = false)
        }
        if (initialSettings.proactiveContextEnabled) {
            startProactiveContextScheduler()
        }
        syncMotionDriver()
        AirHandMouseController.refreshModelState(application)
        val persistedAirCfg = AirHandMouseController.loadConfigFromPrefs(application)
        val persistedAirIdle = AirHandMouseController.state.value.noHandIdleTimeoutSeconds
        _uiState.update { cur ->
            cur.copy(
                settings = cur.settings.copy(
                    airHandMouseSmoothingAlpha = persistedAirCfg.emaAlpha,
                    airHandMousePinchThreshold = persistedAirCfg.pinchThreshold,
                    airHandMouseExtraGesturesEnabled = persistedAirCfg.extraGesturesEnabled,
                    airHandMousePowerOffSign = persistedAirCfg.powerOffSign,
                    airHandMouseNoHandIdleTimeoutSec = persistedAirIdle,
                ),
            )
        }
        ScreenControlBus.autoSkipYouTubeAdsEnabled = initialSettings.autoSkipYouTubeAdsEnabled
        AgentCursorController.loadPrefs(application)
        viewModelScope.launch {
            AgentCursorController.state.collect { cursorState ->
                _uiState.update { cur ->
                    cur.copy(
                        agentCursorState = cursorState,
                        settings = cur.settings.copy(
                            agentCursorAutoShow = cursorState.autoShowEnabled,
                            agentCursorVisualAppLaunch = cursorState.visualAppLaunchEnabled,
                            agentCursorManualEnabled = cursorState.manualCursorEnabled,
                            agentCursorTrackpadSensitivity = cursorState.trackpadSensitivity,
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            AirHandMouseController.state.collect { airState ->
                _uiState.update { cur ->
                    cur.copy(
                        airHandMouseState = airState,
                        settings = cur.settings.copy(
                            airHandMouseExtraGesturesEnabled = airState.extraGesturesEnabled,
                            airHandMouseSmoothingAlpha = airState.smoothingAlpha,
                            airHandMousePinchThreshold = airState.pinchThreshold,
                            airHandMousePowerOffSign = airState.powerOffSign,
                            airHandMouseNoHandIdleTimeoutSec = airState.noHandIdleTimeoutSeconds,
                        ),
                    )
                }
            }
        }
        AutoWakeController.init(application)
        viewModelScope.launch {
            AutoWakeController.snapshot.collect { wakeState ->
                _uiState.update { it.copy(autoWakeState = wakeState) }
            }
        }
        viewModelScope.launch {
            AutoWakeController.voiceLiveWakeRequests.collect {
                if (!_uiState.value.liveState.active) {
                    enterLiveMode()
                }
            }
        }
        val savedLastSync = prefs.getLong(KEY_CLOUD_LAST_SYNC, 0L)
        if (savedLastSync > 0L) {
            _uiState.update { it.copy(cloudLastSyncedMillis = savedLastSync) }
        }
        if (initialHasCustomKey && initialAvailableModels.isEmpty() && networkMonitor.isOnline.value && !initialSettings.manualOfflineMode) {
            refreshGeminiModels()
        }
    }

    private fun isFirebaseInitialized(): Boolean = try {
        FirebaseApp.getApps(getApplication()).isNotEmpty()
    } catch (_: Exception) {
        false
    }

    private fun currentSignedInUid(): String? = try {
        if (isFirebaseInitialized()) Firebase.auth.currentUser?.uid else null
    } catch (_: Exception) {
        null
    }

    fun attachCloudSyncSession() {
        val user = try {
            if (isFirebaseInitialized()) Firebase.auth.currentUser else null
        } catch (_: Exception) {
            null
        }
        if (user == null) {
            detachCloudSyncListeners()
            return
        }
        val repo = cloudRepo ?: return
        val uid = user.uid
        _uiState.update {
            it.copy(
                cloudUserEmail = user.email.orEmpty(),
                cloudUserName = user.displayName.orEmpty(),
                cloudSyncActive = true,
                cloudSyncStatusMessage = "",
            )
        }
        cloudObserverJob?.cancel()
        cloudObserverJob = viewModelScope.launch {
            try {
                repo.observeMemories(uid).collect { remoteNotes ->
                    if (remoteNotes.isNotEmpty()) {
                        val merged = (_uiState.value.savedNotes + remoteNotes)
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinctBy { it.lowercase(Locale.US) }
                            .takeLast(MAX_NOTES)
                        if (merged != _uiState.value.savedNotes) {
                            saveNotes(merged)
                            _uiState.update { it.copy(savedNotes = merged) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Structured error already logged inside ZioCloudRepository.
            }
        }
        // Pull once when session attaches so cross-device updates appear automatically.
        viewModelScope.launch {
            val result = repo.fetchAllFromCloud()
            result.onSuccess { snap ->
                val hasCloudData = snap.profile != null ||
                    snap.memories.isNotEmpty() ||
                    snap.tasks.isNotEmpty() ||
                    snap.routines.isNotEmpty() ||
                    snap.episodicMemories.isNotEmpty() ||
                    snap.customMacros.isNotEmpty() ||
                    snap.consoleBranches.isNotEmpty()
                if (hasCloudData) {
                    applyCloudSnapshot(snap)
                } else {
                    syncAllDataToCloud()
                }
            }
        }
    }

    fun detachCloudSyncListeners() {
        cloudObserverJob?.cancel()
        cloudObserverJob = null
        cloudProfileSyncJob?.cancel()
        cloudProfileSyncJob = null
        _uiState.update {
            it.copy(
                cloudUserEmail = "",
                cloudUserName = "",
                cloudSyncActive = false,
                cloudSyncBusy = false,
                cloudSyncStatusMessage = "",
            )
        }
    }

    fun syncAllDataToCloud() {
        val repo = cloudRepo ?: return
        if (currentSignedInUid().isNullOrBlank()) return
        val snapshotState = _uiState.value
        _uiState.update {
            it.copy(
                cloudSyncBusy = true,
                cloudSyncStatusMessage = "Backing up vault to Cloud Firestore…",
            )
        }
        viewModelScope.launch {
            val result = repo.syncAllLocalToCloud(
                settings = snapshotState.settings,
                notes = snapshotState.savedNotes,
                routines = snapshotState.routines,
                tasks = snapshotState.tasks,
                shoppingList = snapshotState.shoppingList,
                episodicMemories = snapshotState.episodicMemories,
                customMacros = snapshotState.settings.customAppMacros,
                consoleBranches = snapshotState.consoleBranches,
            )
            result.onSuccess { count ->
                val now = System.currentTimeMillis()
                prefs.edit().putLong(KEY_CLOUD_LAST_SYNC, now).apply()
                _uiState.update {
                    it.copy(
                        cloudSyncBusy = false,
                        cloudLastSyncedMillis = now,
                        cloudSyncStatusMessage = "Backup complete ($count items synced).",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        cloudSyncBusy = false,
                        cloudSyncStatusMessage = "Backup failed: ${err.message ?: "check connection"}",
                    )
                }
            }
        }
    }

    fun pullLatestFromCloud() {
        val repo = cloudRepo ?: return
        if (currentSignedInUid().isNullOrBlank()) return
        _uiState.update {
            it.copy(
                cloudSyncBusy = true,
                cloudSyncStatusMessage = "Restoring vault from Cloud Firestore…",
            )
        }
        viewModelScope.launch {
            val result = repo.fetchAllFromCloud()
            result.onSuccess { snap ->
                applyCloudSnapshot(snap)
                val now = System.currentTimeMillis()
                prefs.edit().putLong(KEY_CLOUD_LAST_SYNC, now).apply()
                val restoredCount = snap.memories.size + snap.tasks.size + snap.routines.size +
                    snap.shopping.size + snap.episodicMemories.size + snap.customMacros.size +
                    snap.consoleBranches.size + (if (snap.profile != null) 1 else 0)
                _uiState.update {
                    it.copy(
                        cloudSyncBusy = false,
                        cloudLastSyncedMillis = now,
                        cloudSyncStatusMessage = "Restored $restoredCount items from cloud.",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        cloudSyncBusy = false,
                        cloudSyncStatusMessage = "Restore failed: ${err.message ?: "check connection"}",
                    )
                }
            }
        }
    }

    private fun applyCloudSnapshot(snap: com.example.firebase.CloudRestoreSnapshot) {
        snap.profile?.let { applyCloudProfile(it) }
        if (snap.memories.isNotEmpty()) {
            val merged = (_uiState.value.savedNotes + snap.memories)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.US) }
                .takeLast(MAX_NOTES)
            saveNotes(merged)
            _uiState.update { it.copy(savedNotes = merged) }
        }
        if (snap.routines.isNotEmpty()) {
            val merged = (_uiState.value.routines + snap.routines).distinctBy { it.id }.take(25)
            saveRoutines(merged)
            _uiState.update { it.copy(routines = merged) }
        }
        if (snap.tasks.isNotEmpty()) {
            val merged = (_uiState.value.tasks + snap.tasks).distinctBy { it.id }.takeLast(MAX_TASKS)
            saveTasks(merged)
            _uiState.update { it.copy(tasks = merged) }
        }
        if (snap.shopping.isNotEmpty()) {
            val merged = (_uiState.value.shoppingList + snap.shopping)
                .distinctBy { it.lowercase(Locale.US) }
                .take(50)
            saveShoppingList(merged)
            _uiState.update { it.copy(shoppingList = merged) }
        }
        if (snap.episodicMemories.isNotEmpty()) {
            val merged = EpisodicMemoryEngine.mergeNewMemories(_uiState.value.episodicMemories, snap.episodicMemories)
            episodicStore.save(merged)
            _uiState.update { it.copy(episodicMemories = merged) }
        }
        if (snap.customMacros.isNotEmpty()) {
            val merged = (_uiState.value.settings.customAppMacros + snap.customMacros)
                .distinctBy { it.id }
                .take(30)
            prefs.edit().putString(KEY_CUSTOM_MACROS_JSON, CustomAppMacrosCodec.encodeJson(merged)).apply()
            _uiState.update { it.copy(settings = it.settings.copy(customAppMacros = merged)) }
        }
        if (snap.consoleBranches.isNotEmpty()) {
            val merged = (_uiState.value.consoleBranches + snap.consoleBranches)
                .distinctBy { it.id }
                .sortedByDescending { it.updatedAtMillis }
                .take(60)
            consoleStore.save(merged)
            _uiState.update { it.copy(consoleBranches = merged) }
        }
    }

    private fun applyCloudProfile(p: CloudProfilePayload) {
        prefs.edit()
            .putString(KEY_USER_NAME, p.userName)
            .putString(KEY_USER_CITY, p.userCity)
            .putString(KEY_ASSISTANT_TONE, p.assistantTone.name)
            .putString(WakeWordContract.KEY_WAKE_PHRASE, p.wakePhrase)
            .putString(KEY_VOICE_STYLE, p.voiceStyle.name)
            .putString(KEY_ACTIVE_VOICE_NAME, p.voiceStyle.geminiVoiceName)
            .putFloat(KEY_SPEECH_RATE, p.speechRate)
            .putString(KEY_ORB_THEME, p.orbTheme.name)
            .putString(KEY_API_ENGINE_MODE, p.apiEngineMode.name)
            .putString(KEY_COMMUTE_DESTINATION, p.commuteDestination)
            .putBoolean(KEY_BUSY_MODE, p.busyModeEnabled)
            .putString(KEY_BUSY_CONTEXT, p.busyContext)
            .putString(KEY_URGENT_KEYWORDS, p.urgentKeywords)
            .putBoolean(KEY_TTS_ENABLED, p.ttsEnabled)
            .putBoolean(KEY_NEURAL_VOICE_ENABLED, p.neuralVoiceEnabled)
            .putBoolean(KEY_AUTO_LISTEN, p.autoListenAfterReply)
            .putBoolean(KEY_PRO_MODE_ENABLED, p.proModeEnabled)
            .putBoolean(KEY_LOW_LATENCY_LIVE, p.lowLatencyLiveMode)
            .putBoolean(KEY_SCREEN_CONTROL_ENABLED, p.screenControlEnabled)
            .putBoolean(KEY_CONFIRM_BEFORE_SENDING, p.confirmBeforeSending)
            .putString(KEY_MACRO_TIMEOUT_PRESET, p.macroStepTimeout.name)
            .putBoolean(KEY_WA_MACRO_ENABLED, p.whatsappMacroEnabled)
            .putBoolean(KEY_YT_MACRO_ENABLED, p.youtubeMacroEnabled)
            .putBoolean(KEY_GENERIC_SEARCH_MACRO_ENABLED, p.genericAppSearchMacroEnabled)
            .putString(KEY_RELATIONSHIPS_JSON, RelationshipCodec.encodeJson(p.relationships))
            .putString(KEY_CUSTOM_WORD_FIXES, VoiceAutoCorrector.encodeCustomFixes(p.customWordFixes))
            .apply()
        ttsEngine.setSpeechRate(p.speechRate)
        ttsEngine.setVoiceStyle(p.voiceStyle)
        neuralTts.setSpeechRate(p.speechRate)
        neuralTts.setVoiceName(p.voiceStyle.geminiVoiceName)
        neuralTts.setVoiceStyle(p.voiceStyle)
        _uiState.update { current ->
            current.copy(
                settings = current.settings.copy(
                    userName = p.userName,
                    userCity = p.userCity,
                    assistantTone = p.assistantTone,
                    wakePhrase = p.wakePhrase,
                    voiceStyle = p.voiceStyle,
                    activeVoiceName = p.voiceStyle.geminiVoiceName,
                    speechRate = p.speechRate,
                    orbTheme = p.orbTheme,
                    apiEngineMode = p.apiEngineMode,
                    commuteDestination = p.commuteDestination,
                    busyModeEnabled = p.busyModeEnabled,
                    busyContext = p.busyContext,
                    urgentKeywords = p.urgentKeywords,
                    ttsEnabled = p.ttsEnabled,
                    neuralVoiceEnabled = p.neuralVoiceEnabled,
                    autoListenAfterReply = p.autoListenAfterReply,
                    proModeEnabled = p.proModeEnabled,
                    lowLatencyLiveMode = p.lowLatencyLiveMode,
                    screenControlEnabled = p.screenControlEnabled,
                    confirmBeforeSending = p.confirmBeforeSending,
                    macroStepTimeout = p.macroStepTimeout,
                    whatsappMacroEnabled = p.whatsappMacroEnabled,
                    youtubeMacroEnabled = p.youtubeMacroEnabled,
                    genericAppSearchMacroEnabled = p.genericAppSearchMacroEnabled,
                    relationships = p.relationships,
                    customWordFixes = p.customWordFixes,
                ),
            )
        }
    }

    private fun scheduleCloudProfileSync() {
        val repo = cloudRepo ?: return
        if (currentSignedInUid().isNullOrBlank()) return
        cloudProfileSyncJob?.cancel()
        cloudProfileSyncJob = viewModelScope.launch {
            delay(800L)
            repo.saveProfileSettings(_uiState.value.settings)
        }
    }

    private fun syncCloudAsync(action: suspend (ZioCloudRepository) -> Unit) {
        val repo = cloudRepo ?: return
        if (currentSignedInUid().isNullOrBlank()) return
        viewModelScope.launch {
            action(repo)
        }
    }

    fun refreshSecuritySnapshot() {
        val snap = adminManager.getSecuritySnapshot()
        _uiState.update { it.copy(securitySnapshot = snap) }
    }

    fun buildDeviceAdminActivationIntent(): Intent = adminManager.buildActivationIntent()

    fun buildUpgradeLockIntent(): Intent = adminManager.buildUpgradeLockIntent()

    fun buildDeviceAdminSettingsIntent(): Intent = adminManager.buildDeviceAdminSettingsIntent()

    fun deactivateDeviceAdmin(): Boolean {
        val removed = adminManager.deactivateAdmin()
        refreshSecuritySnapshot()
        return removed
    }

    fun lockDeviceManually(): Boolean {
        playHudSound(HudSoundCue.LOCKDOWN_ALERT)
        val locked = adminManager.lockDeviceNow()
        refreshSecuritySnapshot()
        return locked
    }

    fun getBatteryReport(): Pair<Int, Boolean> = adminManager.getBatteryReport()

    fun openDeskDock() {
        _navigateDeskDockEvents.tryEmit(Unit)
    }

    fun previewSoundCue(cue: JarvisSoundCue) {
        val mapped = when (cue) {
            JarvisSoundCue.WAKE -> HudSoundCue.WAKE_CHIME
            JarvisSoundCue.CONFIRM -> HudSoundCue.CONFIRM_TONE
            JarvisSoundCue.LOCK -> HudSoundCue.LOCKDOWN_ALERT
            JarvisSoundCue.ALERT -> HudSoundCue.LOCKDOWN_ALERT
        }
        playHudSound(mapped)
    }

    fun readClipboardText(): String {
        return try {
            val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(getApplication()).toString().trim()
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun runClipboardAction(action: String, targetLanguage: String? = null) {
        _navigateHomeEvents.tryEmit(Unit)
        when (action) {
            "save" -> executeClipboardSave()
            "translate" -> executeClipboardTranslate(targetLanguage)
            else -> executeClipboardExplain()
        }
    }

    fun toggleTorchManually() {
        val currentOn = _uiState.value.securitySnapshot.torchOn
        adminManager.setTorchEnabled(!currentOn)
        refreshSecuritySnapshot()
    }

    fun clearIntrusionLog() {
        adminManager.clearFailedAttemptLog()
        refreshSecuritySnapshot()
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasOverlayPermission(): Boolean {
        return Settings.canDrawOverlays(getApplication())
    }

    fun hasGestureAccessibilityEnabled(): Boolean {
        return ZioGestureAccessibilityService.isAvailable(getApplication())
    }

    fun refreshAirHandMouseState() {
        val app = getApplication<Application>()
        AirHandMouseController.refreshModelState(app)
        refreshAccessibilityServiceStatus()
    }

    fun setAirHandMouseEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        if (enabled) {
            val loaded = AirHandMouseController.loadConfigFromPrefs(app)
            val s = _uiState.value.settings
            AirHandMouseController.updateConfig(
                smoothingAlpha = s.airHandMouseSmoothingAlpha,
                pinchThreshold = s.airHandMousePinchThreshold,
                extraGesturesEnabled = loaded.extraGesturesEnabled,
                powerOffSign = s.airHandMousePowerOffSign,
                noHandIdleTimeoutSeconds = s.airHandMouseNoHandIdleTimeoutSec,
                context = app,
            )
            AirHandMouseController.startAirHandMouse(app)
        } else {
            AirHandMouseController.stopAirHandMouse(app)
        }
    }

    fun setAirHandMouseExtraGesturesEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        prefs.edit().putBoolean(KEY_AIR_MOUSE_EXTRA_GESTURES, enabled).apply()
        _uiState.update {
            it.copy(settings = it.settings.copy(airHandMouseExtraGesturesEnabled = enabled))
        }
        val s = _uiState.value.settings
        AirHandMouseController.updateConfig(
            smoothingAlpha = s.airHandMouseSmoothingAlpha,
            pinchThreshold = s.airHandMousePinchThreshold,
            extraGesturesEnabled = enabled,
            powerOffSign = s.airHandMousePowerOffSign,
            noHandIdleTimeoutSeconds = s.airHandMouseNoHandIdleTimeoutSec,
            context = app,
        )
    }

    fun setAutoSkipYouTubeAdsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(ScreenControlBus.PREF_AUTO_SKIP_YOUTUBE_ADS, enabled).apply()
        ScreenControlBus.autoSkipYouTubeAdsEnabled = enabled
        _uiState.update {
            it.copy(settings = it.settings.copy(autoSkipYouTubeAdsEnabled = enabled))
        }
    }

    fun setContinuousVoiceNavEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_VOICE_NAV, enabled).apply()
        _uiState.update {
            it.copy(settings = it.settings.copy(continuousVoiceNavEnabled = enabled))
        }
        if (!enabled) {
            cancelFollowUpNavTimer()
        }
    }

    fun setUniversalVisionAgentEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("universal_vision_agent_enabled", enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(universalVisionAgentEnabled = enabled)) }
    }

    fun setUniversalVisionAgentMaxSteps(steps: Int) {
        val clamped = steps.coerceIn(3, 10)
        prefs.edit().putInt("universal_vision_agent_max_steps", clamped).apply()
        _uiState.update { it.copy(settings = it.settings.copy(universalVisionAgentMaxSteps = clamped)) }
    }

    fun setUniversalVisionAgentConfirmHighRisk(confirm: Boolean) {
        prefs.edit().putBoolean("universal_vision_agent_confirm_high_risk", confirm).apply()
        _uiState.update { it.copy(settings = it.settings.copy(universalVisionAgentConfirmHighRisk = confirm)) }
    }

    fun setAirHandMousePowerOffSign(sign: PowerOffSign) {
        val app = getApplication<Application>()
        prefs.edit().putString(KEY_AIR_MOUSE_POWER_OFF_SIGN, sign.name).apply()
        _uiState.update {
            it.copy(settings = it.settings.copy(airHandMousePowerOffSign = sign))
        }
        val s = _uiState.value.settings
        AirHandMouseController.updateConfig(
            smoothingAlpha = s.airHandMouseSmoothingAlpha,
            pinchThreshold = s.airHandMousePinchThreshold,
            extraGesturesEnabled = s.airHandMouseExtraGesturesEnabled,
            powerOffSign = sign,
            noHandIdleTimeoutSeconds = s.airHandMouseNoHandIdleTimeoutSec,
            context = app,
        )
    }

    fun setAirHandMouseNoHandIdleTimeout(seconds: Int) {
        val app = getApplication<Application>()
        val normalized = AirHandNoHandIdleOption.fromSeconds(seconds).seconds
        prefs.edit().putInt(KEY_AIR_MOUSE_NO_HAND_IDLE_TIMEOUT_SEC, normalized).apply()
        _uiState.update {
            it.copy(settings = it.settings.copy(airHandMouseNoHandIdleTimeoutSec = normalized))
        }
        val s = _uiState.value.settings
        AirHandMouseController.updateConfig(
            smoothingAlpha = s.airHandMouseSmoothingAlpha,
            pinchThreshold = s.airHandMousePinchThreshold,
            extraGesturesEnabled = s.airHandMouseExtraGesturesEnabled,
            powerOffSign = s.airHandMousePowerOffSign,
            noHandIdleTimeoutSeconds = normalized,
            context = app,
        )
    }

    fun setAirHandMouseSmoothing(alpha: Float) {
        val app = getApplication<Application>()
        val clamped = alpha.coerceIn(0.10f, 0.45f)
        prefs.edit().putFloat(KEY_AIR_MOUSE_SMOOTHING, clamped).apply()
        _uiState.update { it.copy(settings = it.settings.copy(airHandMouseSmoothingAlpha = clamped)) }
        val s = _uiState.value.settings
        AirHandMouseController.updateConfig(
            smoothingAlpha = clamped,
            pinchThreshold = s.airHandMousePinchThreshold,
            extraGesturesEnabled = s.airHandMouseExtraGesturesEnabled,
            powerOffSign = s.airHandMousePowerOffSign,
            noHandIdleTimeoutSeconds = s.airHandMouseNoHandIdleTimeoutSec,
            context = app,
        )
    }

    fun setAirHandMousePinchThreshold(threshold: Float) {
        val app = getApplication<Application>()
        val clamped = threshold.coerceIn(0.030f, 0.095f)
        prefs.edit().putFloat(KEY_AIR_MOUSE_PINCH_THRESHOLD, clamped).apply()
        _uiState.update { it.copy(settings = it.settings.copy(airHandMousePinchThreshold = clamped)) }
        val s = _uiState.value.settings
        AirHandMouseController.updateConfig(
            smoothingAlpha = s.airHandMouseSmoothingAlpha,
            pinchThreshold = clamped,
            extraGesturesEnabled = s.airHandMouseExtraGesturesEnabled,
            powerOffSign = s.airHandMousePowerOffSign,
            noHandIdleTimeoutSeconds = s.airHandMouseNoHandIdleTimeoutSec,
            context = app,
        )
    }

    private fun updateAutoWakeConfig(transform: (AutoWakeConfig) -> AutoWakeConfig) {
        val next = transform(_uiState.value.settings.autoWakeConfig).let { cfg ->
            cfg.copy(
                windowDurationSeconds = cfg.windowDurationSeconds.coerceIn(
                    AutoWakeConfig.MIN_WINDOW_SECONDS,
                    AutoWakeConfig.MAX_WINDOW_SECONDS,
                ),
            )
        }
        AutoWakeController.saveConfigToPrefs(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoWakeConfig = next)) }
    }

    fun setAutoWakeEnabled(enabled: Boolean) {
        updateAutoWakeConfig { it.copy(enabled = enabled) }
        if (!enabled) {
            AutoWakeController.dismissWakeWindow(getApplication())
        }
    }

    fun setAutoWakeDurationSeconds(seconds: Int) {
        updateAutoWakeConfig { it.copy(windowDurationSeconds = seconds) }
    }

    fun setAutoWakeVoiceTrigger(enabled: Boolean) {
        updateAutoWakeConfig { it.copy(voiceTriggerEnabled = enabled) }
    }

    fun setAutoWakeHandTrigger(enabled: Boolean) {
        updateAutoWakeConfig { it.copy(handTriggerEnabled = enabled) }
    }

    fun setAutoWakeAction(action: AutoWakeAction) {
        updateAutoWakeConfig { it.copy(actionOnWake = action) }
    }

    fun setAutoWakeExtraAirGestures(enabled: Boolean) {
        updateAutoWakeConfig { it.copy(autoWakeExtraAirGestures = enabled) }
    }

    fun setAutoWakeSkipLowBattery(skip: Boolean) {
        updateAutoWakeConfig { it.copy(skipWhenLowBattery = skip) }
    }

    fun buildAppBatterySettingsIntent(): Intent {
        val pkg = getApplication<Application>().packageName
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:$pkg"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun setTargetFps(targetFps: TargetFps) {
        prefs.edit().putInt(KEY_TARGET_FPS, targetFps.fps).apply()
        _uiState.update { it.copy(settings = it.settings.copy(targetFps = targetFps)) }
    }

    fun setHighDetailOrb(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIGH_DETAIL, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(highDetailOrb = enabled)) }
    }

    fun setShowWaveformOnHome(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_WAVEFORM, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(showWaveformOnHome = enabled)) }
    }

    fun setShowTelemetryOnHome(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_TELEMETRY, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(showTelemetryOnHome = enabled)) }
    }

    fun setShowTranscriptOnHome(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_TRANSCRIPT, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(showTranscriptOnHome = enabled)) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(ttsEnabled = enabled)) }
        scheduleCloudProfileSync()
        if (!enabled && speakingNow) {
            stopAllVoiceOutput()
            speakingNow = false
            onTtsPlaybackFinished()
        }
    }

    fun setNeuralVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NEURAL_VOICE_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(neuralVoiceEnabled = enabled)) }
        scheduleCloudProfileSync()
        if (!enabled) {
            neuralTts.stop()
        }
    }

    fun speakTestVoice() {
        val sample = "Online and at your service. All voice channels are operational."
        val muted = ttsEngine.isMediaVolumeMuted()
        if (muted) {
            setLiveNotice(getApplication<Application>().getString(R.string.voice_volume_muted_notice))
        }
        speakLocalReply(
            replyText = sample,
            resumeListeningAfter = false,
            skipLiveAppend = !_uiState.value.liveState.active,
            forceSpeak = true,
        )
        if (muted && !_uiState.value.liveState.active) {
            _uiState.update {
                it.copy(assistantReply = getApplication<Application>().getString(R.string.voice_volume_muted_notice))
            }
        }
    }

    fun speakTestVoice(voiceName: String, testLine: String = "VYOM online. Voice module calibrated.") {
        neuralTts.setVoiceName(voiceName)
        val muted = ttsEngine.isMediaVolumeMuted()
        if (muted) {
            setLiveNotice(getApplication<Application>().getString(R.string.voice_volume_muted_notice))
        }
        speakLocalReply(
            replyText = testLine,
            resumeListeningAfter = false,
            skipLiveAppend = !_uiState.value.liveState.active,
            forceSpeak = true,
        )
    }

    fun stopVoicePreview() {
        ttsEngine.stop()
        neuralTts.stop()
    }

    fun refreshOfflineVoices() {
        val list = ttsEngine.getAvailableOfflineVoices()
        _uiState.update { it.copy(availableOfflineVoices = list) }
    }

    fun setAutoListenAfterReply(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LISTEN, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(autoListenAfterReply = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        prefs.edit().putFloat(KEY_SPEECH_RATE, clamped).apply()
        ttsEngine.setSpeechRate(clamped)
        neuralTts.setSpeechRate(clamped)
        _uiState.update { it.copy(settings = it.settings.copy(speechRate = clamped)) }
        scheduleCloudProfileSync()
    }

    fun setVoiceStyle(preset: VoiceStylePreset) {
        val deliveryPreset = VoiceStyleDeliveryEngine.findPresetForVoiceStyle(preset)
        prefs.edit()
            .putString(KEY_VOICE_STYLE, preset.name)
            .putString(KEY_ACTIVE_VOICE_NAME, preset.geminiVoiceName)
            .putString(KEY_ACTIVE_PRESET_ID, deliveryPreset.id)
            .apply()
        neuralTts.setVoiceName(preset.geminiVoiceName)
        neuralTts.setVoiceStyle(preset)
        ttsEngine.setVoiceStyle(preset)
        ttsEngine.setOfflineVoiceParams(
            voiceId = _uiState.value.settings.selectedOfflineVoiceId,
            pitch = deliveryPreset.offlinePitch,
            speed = deliveryPreset.offlineSpeed,
            volume = deliveryPreset.volumeScale,
        )
        _uiState.update {
            it.copy(
                isWhisperModeActive = deliveryPreset.muteHudChimes,
                settings = it.settings.copy(
                    voiceStyle = preset,
                    activeVoiceName = preset.geminiVoiceName,
                    activePresetId = deliveryPreset.id,
                ),
            )
        }
        playHudSound(HudSoundCue.CONFIRM_TONE)
        scheduleCloudProfileSync()
    }

    fun setActiveVoiceName(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        prefs.edit().putString(KEY_ACTIVE_VOICE_NAME, clean).apply()
        neuralTts.setVoiceName(clean)
        _uiState.update { it.copy(settings = it.settings.copy(activeVoiceName = clean)) }
        playHudSound(HudSoundCue.CONFIRM_TONE)
        scheduleCloudProfileSync()
    }

    fun toggleFavoriteVoice(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val currentFavs = _uiState.value.settings.favoriteVoices.toMutableSet()
        if (currentFavs.contains(clean)) {
            currentFavs.remove(clean)
        } else {
            currentFavs.add(clean)
        }
        prefs.edit().putStringSet(KEY_FAVORITE_VOICES, currentFavs).apply()
        _uiState.update { it.copy(settings = it.settings.copy(favoriteVoices = currentFavs)) }
        scheduleCloudProfileSync()
    }

    fun setSelectedOfflineVoiceId(voiceId: String) {
        prefs.edit().putString(KEY_OFFLINE_VOICE_ID, voiceId).apply()
        val s = _uiState.value.settings
        ttsEngine.setOfflineVoiceParams(
            voiceId = voiceId,
            pitch = s.offlinePitch,
            speed = s.offlineSpeed,
        )
        _uiState.update { it.copy(settings = it.settings.copy(selectedOfflineVoiceId = voiceId)) }
        scheduleCloudProfileSync()
    }

    fun setOfflinePitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 1.5f)
        prefs.edit().putFloat(KEY_OFFLINE_PITCH, clamped).apply()
        val s = _uiState.value.settings
        ttsEngine.setOfflineVoiceParams(
            voiceId = s.selectedOfflineVoiceId,
            pitch = clamped,
            speed = s.offlineSpeed,
        )
        _uiState.update { it.copy(settings = it.settings.copy(offlinePitch = clamped)) }
        scheduleCloudProfileSync()
    }

    fun setOfflineSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        prefs.edit().putFloat(KEY_OFFLINE_SPEED, clamped).apply()
        val s = _uiState.value.settings
        ttsEngine.setOfflineVoiceParams(
            voiceId = s.selectedOfflineVoiceId,
            pitch = s.offlinePitch,
            speed = clamped,
        )
        _uiState.update { it.copy(settings = it.settings.copy(offlineSpeed = clamped)) }
        scheduleCloudProfileSync()
    }

    fun syncExtendedGeminiVoices() {
        val apiKey = apiKeyStore.loadKey()
        _uiState.update {
            it.copy(
                extendedVoicesLoading = true,
                extendedVoicesSyncStatus = "Querying Gemini voices catalog…",
            )
        }
        viewModelScope.launch {
            val voices = if (!apiKey.isNullOrBlank()) {
                GeminiDirectRestClient.fetchExtendedVoices(apiKey)
            } else {
                emptyList()
            }
            if (voices.isNotEmpty()) {
                prefs.edit().putString(KEY_EXTENDED_GEMINI_VOICES_JSON, encodeExtendedVoices(voices)).apply()
            }
            val effectiveVoices = if (voices.isNotEmpty()) voices else _uiState.value.extendedGeminiVoices
            _uiState.update {
                it.copy(
                    extendedVoicesLoading = false,
                    extendedGeminiVoices = effectiveVoices,
                    extendedVoicesSyncStatus = if (voices.isNotEmpty()) {
                        "Discovered ${voices.size} extended Gemini voices (cached locally)."
                    } else if (apiKey.isNullOrBlank()) {
                        "Configure a Gemini API key to sync extra live voices."
                    } else {
                        "All standard prebuilt voices are active and synchronized."
                    },
                )
            }
        }
    }

    fun previewVoice(voiceName: String, testLine: String = "VYOM online. Voice module calibrated.") {
        speakTestVoice(voiceName, testLine)
    }

    fun previewPreset(preset: com.example.voice.VoiceStylePreset) {
        val sample = when (preset.id) {
            "us_crisp" -> "Good day. US Crisp voice channel online and calibrated."
            "british_butler", "uk_butler" -> "Good day. All systems calibrated, sir."
            "australian_calm", "au_calm" -> "G'day. Australian Calm voice profile ready."
            "indian_english", "in_clear" -> "Namaste. Voice calibrated and ready to help."
            "deep_tactical" -> "Tactical command audio active. Standing by."
            "aoede_breezy" -> "Greetings! Aoede breezy voice profile calibrated."
            "kore_firm" -> "Kore firm voice ready. Ready for your directive."
            "excited_hype", "puck_upbeat" -> "Systems primed! Ready to launch at maximum power!"
            "leda_youthful" -> "Hello! Leda youthful voice module active and ready."
            "zephyr_bright" -> "Hi there! Zephyr bright voice synthesized and ready."
            "despina_smooth" -> "Good day. Despina smooth voice channel active."
            "calm_focus", "sulafat_warm" -> "Deep focus initiated. Ready for instructions."
            "whisper_mode", "enceladus_breathy" -> "Systems silent. Standing by in stealth mode."
            "gacrux_mature", "sarcastic_scifi" -> "Oh wonderful. Another routine diagnostic passed."
            else -> "VYOM online. Voice module calibrated."
        }
        val livePreset = VoiceStyleDeliveryEngine.mapToLiveVoicePreset(preset)
        neuralTts.setVoiceName(preset.recommendedGeminiVoice)
        neuralTts.setVoiceStyle(livePreset)
        ttsEngine.setVoiceStyle(livePreset)
        ttsEngine.setOfflineVoiceParams(
            voiceId = _uiState.value.settings.selectedOfflineVoiceId,
            pitch = preset.offlinePitch,
            speed = preset.offlineSpeed,
            volume = preset.volumeScale,
        )
        speakLocalReply(
            replyText = sample,
            resumeListeningAfter = false,
            skipLiveAppend = !_uiState.value.liveState.active,
            forceSpeak = true,
        )
    }

    fun setActiveStylePreset(presetId: String) {
        val clean = presetId.trim()
        val preset = VoiceStyleDeliveryEngine.findPreset(clean) ?: VoiceStyleDeliveryEngine.defaultPreset()
        val livePreset = VoiceStyleDeliveryEngine.mapToLiveVoicePreset(preset)
        prefs.edit()
            .putString(KEY_ACTIVE_PRESET_ID, preset.id)
            .putString(KEY_ACTIVE_VOICE_NAME, preset.recommendedGeminiVoice)
            .putString(KEY_VOICE_STYLE, livePreset.name)
            .putString(KEY_PRE_WHISPER_PRESET, "")
            .apply()
        val isWhisper = preset.muteHudChimes
        neuralTts.setVoiceName(preset.recommendedGeminiVoice)
        neuralTts.setVoiceStyle(livePreset)
        ttsEngine.setVoiceStyle(livePreset)
        ttsEngine.setOfflineVoiceParams(
            voiceId = _uiState.value.settings.selectedOfflineVoiceId,
            pitch = preset.offlinePitch,
            speed = preset.offlineSpeed,
            volume = preset.volumeScale,
        )
        _uiState.update {
            it.copy(
                isWhisperModeActive = isWhisper,
                settings = it.settings.copy(
                    activePresetId = preset.id,
                    activeVoiceName = preset.recommendedGeminiVoice,
                    voiceStyle = livePreset,
                    preWhisperPresetId = "",
                ),
            )
        }
        ZioControlDeckWidgetProvider.refreshAllWidgets(getApplication())
        playHudSound(HudSoundCue.CONFIRM_TONE)
        scheduleCloudProfileSync()
    }

    fun setCustomStyle(accent: String, emotion: String, intensity: String, freeform: String) {
        prefs.edit()
            .putString(KEY_CUSTOM_ACCENT, accent)
            .putString(KEY_CUSTOM_EMOTION, emotion)
            .putString(KEY_CUSTOM_INTENSITY, intensity)
            .putString(KEY_CUSTOM_FREEFORM, freeform)
            .apply()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    customAccent = accent,
                    customEmotion = emotion,
                    customIntensity = intensity,
                    customFreeformPrompt = freeform,
                ),
            )
        }
        scheduleCloudProfileSync()
    }

    fun setAutoWhisperAtNight(enabled: Boolean, startHour: Int = 22, endHour: Int = 7) {
        prefs.edit()
            .putBoolean(KEY_AUTO_WHISPER, enabled)
            .putInt(KEY_AUTO_WHISPER_START, startHour)
            .putInt(KEY_AUTO_WHISPER_END, endHour)
            .apply()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    autoWhisperAtNight = enabled,
                    autoWhisperStartHour = startHour,
                    autoWhisperEndHour = endHour,
                ),
            )
        }
        checkNightAutoWhisperWindow()
        scheduleCloudProfileSync()
    }

    fun checkNightAutoWhisperWindow() {
        val s = _uiState.value.settings
        if (!s.autoWhisperAtNight) {
            if (_uiState.value.isWhisperModeActive && s.activePresetId != "whisper_mode") {
                _uiState.update { it.copy(isWhisperModeActive = false) }
            }
            return
        }
        val cal = java.util.Calendar.getInstance()
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val m = cal.get(java.util.Calendar.MINUTE)
        val inNight = VoiceStyleDeliveryEngine.isWithinNightWindow(
            currentHour = h,
            currentMinute = m,
            startHour = s.autoWhisperStartHour,
            endHour = s.autoWhisperEndHour,
        )
        if (inNight) {
            if (s.activePresetId != "whisper_mode") {
                prefs.edit().putString(KEY_PRE_WHISPER_PRESET, s.activePresetId).apply()
                _uiState.update {
                    it.copy(
                        isWhisperModeActive = true,
                        settings = it.settings.copy(preWhisperPresetId = s.activePresetId),
                    )
                }
            } else {
                _uiState.update { it.copy(isWhisperModeActive = true) }
            }
        } else {
            if (s.preWhisperPresetId.isNotBlank() && s.preWhisperPresetId != "whisper_mode" && _uiState.value.isWhisperModeActive) {
                val restoreId = s.preWhisperPresetId
                prefs.edit().putString(KEY_PRE_WHISPER_PRESET, "").apply()
                _uiState.update {
                    it.copy(
                        isWhisperModeActive = false,
                        settings = it.settings.copy(preWhisperPresetId = ""),
                    )
                }
                setActiveStylePreset(restoreId)
            } else {
                val preset = VoiceStyleDeliveryEngine.findPreset(s.activePresetId)
                _uiState.update { it.copy(isWhisperModeActive = preset?.muteHudChimes == true) }
            }
        }
    }

    fun resetVoiceStyleToDefault() {
        setActiveStylePreset("british_butler")
    }

    fun setSoundPack(pack: SoundPack) {
        prefs.edit().putString(KEY_SOUND_PACK, pack.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(soundPack = pack)) }
        playHudSound(HudSoundCue.CONFIRM_TONE)
        scheduleCloudProfileSync()
    }

    fun setSfxVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_SFX_VOLUME, clamped).apply()
        _uiState.update { it.copy(settings = it.settings.copy(sfxVolume = clamped)) }
        scheduleCloudProfileSync()
    }

    fun setSyncOrbVisualPulses(sync: Boolean) {
        prefs.edit().putBoolean(KEY_SYNC_PULSES, sync).apply()
        _uiState.update { it.copy(settings = it.settings.copy(syncOrbVisualPulses = sync)) }
        scheduleCloudProfileSync()
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(hapticFeedbackEnabled = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setWhisperSfxBehavior(behavior: WhisperSfxBehavior) {
        prefs.edit().putString(KEY_WHISPER_SFX_BEHAVIOR, behavior.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(whisperSfxBehavior = behavior)) }
        scheduleCloudProfileSync()
    }

    fun setRespectPhoneSilentMode(respect: Boolean) {
        prefs.edit().putBoolean(KEY_RESPECT_SILENT_MODE, respect).apply()
        _uiState.update { it.copy(settings = it.settings.copy(respectPhoneSilentMode = respect)) }
        scheduleCloudProfileSync()
    }

    private fun currentLiveOverlaySettings(): LiveOverlaySettings {
        val s = _uiState.value.settings
        return LiveOverlaySettings(
            showLowerScreenOrbInBackground = s.showLowerScreenOrbInBackground,
            keepLiveRunningWhenScreenOff = s.keepLiveRunningWhenScreenOff,
            showLiveSubtitlePill = s.showLiveSubtitlePill,
            floatingOrbSize = s.floatingOrbSize,
            floatingOrbBottomMarginDp = s.floatingOrbBottomMarginDp,
        )
    }

    fun setShowLowerScreenOrbInBackground(enabled: Boolean) {
        val next = currentLiveOverlaySettings().copy(showLowerScreenOrbInBackground = enabled)
        LiveSessionController.saveOverlaySettings(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(showLowerScreenOrbInBackground = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setKeepLiveRunningWhenScreenOff(enabled: Boolean) {
        val next = currentLiveOverlaySettings().copy(keepLiveRunningWhenScreenOff = enabled)
        LiveSessionController.saveOverlaySettings(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(keepLiveRunningWhenScreenOff = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setShowLiveSubtitlePill(enabled: Boolean) {
        val next = currentLiveOverlaySettings().copy(showLiveSubtitlePill = enabled)
        LiveSessionController.saveOverlaySettings(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(showLiveSubtitlePill = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setFloatingOrbSize(size: FloatingOrbSize) {
        val next = currentLiveOverlaySettings().copy(floatingOrbSize = size)
        LiveSessionController.saveOverlaySettings(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(floatingOrbSize = size)) }
        scheduleCloudProfileSync()
    }

    fun setFloatingOrbBottomMarginDp(marginDp: Int) {
        val clamped = marginDp.coerceIn(0, 120)
        val next = currentLiveOverlaySettings().copy(floatingOrbBottomMarginDp = clamped)
        LiveSessionController.saveOverlaySettings(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(floatingOrbBottomMarginDp = clamped)) }
        scheduleCloudProfileSync()
    }

    private fun pauseLiveHardwareOnly() {
        LiveSessionController.setMicSessionActive(false)
        autoResumeAfterSpeech = false
        restartJob?.cancel()
        restartJob = null
        mainHandler.removeCallbacksAndMessages(null)
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        if (speakingNow) {
            stopAllVoiceOutput()
            speakingNow = false
        }
        targetLevel = 0f
        _liveAudioLevel.value = 0f
    }

    private fun resumeLiveHardwareIfEligible() {
        val st = _uiState.value
        if (st.liveState.active && !st.liveState.micMuted && !st.liveState.paused &&
            !speakingNow && !thinkingNow && hasRecordAudioPermission()
        ) {
            startListeningWithPermissionGranted()
        }
    }

    fun setIndividualCueToggle(cue: HudSoundCue, enabled: Boolean) {
        val updated = _uiState.value.settings.cueToggles.toMutableMap()
        updated[cue] = enabled
        prefs.edit().putString(KEY_CUE_TOGGLES_JSON, encodeCueToggles(updated)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(cueToggles = updated)) }
        scheduleCloudProfileSync()
    }

    fun playHudSound(cue: HudSoundCue) {
        val s = _uiState.value.settings
        val preset = VoiceStyleDeliveryEngine.findPreset(s.activePresetId) ?: VoiceStyleDeliveryEngine.defaultPreset()
        val isWhisper = preset.muteHudChimes || _uiState.value.isWhisperModeActive
        val cueToggle = s.cueToggles[cue] ?: true

        HudSoundEngine.play(
            context = getApplication(),
            cue = cue,
            pack = s.soundPack,
            masterVolume = s.sfxVolume,
            globalFxEnabled = s.soundFxEnabled,
            cueToggleEnabled = cueToggle,
            isWhisperMode = isWhisper,
            whisperBehavior = s.whisperSfxBehavior,
            respectSilentMode = s.respectPhoneSilentMode,
            hapticsEnabled = s.hapticFeedbackEnabled,
            isInCallOrCapturing = _uiState.value.isListening,
            onVisualPulse = { pulse ->
                if (s.syncOrbVisualPulses) {
                    triggerVisualPulse(pulse)
                }
            },
        )
    }

    fun previewSoundCue(cue: HudSoundCue) {
        playHudSound(cue)
    }

    fun triggerVisualPulse(pulse: HudVisualPulse) {
        _uiState.update { it.copy(activeVisualPulse = pulse) }
        viewModelScope.launch {
            kotlinx.coroutines.delay(650L)
            if (_uiState.value.activeVisualPulse == pulse) {
                _uiState.update { it.copy(activeVisualPulse = HudVisualPulse.NONE) }
            }
        }
    }

    fun setLowLatencyLiveMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOW_LATENCY_LIVE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(lowLatencyLiveMode = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setProModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PRO_MODE_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(proModeEnabled = enabled)) }
        scheduleCloudProfileSync()
    }

    fun toggleProMode() {
        setProModeEnabled(!_uiState.value.settings.proModeEnabled)
    }

    fun setApiEngineMode(mode: ApiEngineMode) {
        prefs.edit().putString(KEY_API_ENGINE_MODE, mode.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(apiEngineMode = mode)) }
        scheduleCloudProfileSync()
    }

    fun setSelectedFastModelId(modelId: String) {
        val clean = modelId.removePrefix("models/").trim()
        if (clean.isNotEmpty() && GeminiModelSelector.isBlockedOrLegacyModel(clean)) return
        prefs.edit().putString(KEY_CUSTOM_FAST_MODEL, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(selectedFastModelId = clean)) }
    }

    fun setSelectedHighModelId(modelId: String) {
        val clean = modelId.removePrefix("models/").trim()
        if (clean.isNotEmpty() && GeminiModelSelector.isBlockedOrLegacyModel(clean)) return
        prefs.edit().putString(KEY_CUSTOM_HIGH_MODEL, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(selectedHighModelId = clean)) }
    }

    fun saveGeminiApiKey(rawKey: String): Boolean {
        val clean = GeminiApiKeyHelper.sanitizeInput(rawKey)
        if (!GeminiApiKeyHelper.isPlausibleKey(clean)) return false
        val saved = apiKeyStore.saveKey(clean)
        if (!saved) return false
        val masked = apiKeyStore.getMaskedPreview()
        _uiState.update {
            it.copy(
                hasCustomApiKey = true,
                maskedApiKeyPreview = masked,
                apiKeyTestStatus = ApiKeyTestStatus.ReadyUntested,
                modelsRefreshError = null,
                aiError = null,
            )
        }
        refreshGeminiModels(clean)
        return true
    }

    fun clearGeminiApiKey() {
        apiKeyTestJob?.cancel()
        modelRefreshJob?.cancel()
        apiKeyStore.clearKey()
        prefs.edit()
            .remove(KEY_AVAILABLE_GEMINI_MODELS_JSON)
            .remove(KEY_MODELS_LAST_REFRESHED)
            .remove(KEY_CUSTOM_FAST_MODEL)
            .remove(KEY_CUSTOM_HIGH_MODEL)
            .apply()
        _uiState.update {
            it.copy(
                hasCustomApiKey = false,
                maskedApiKeyPreview = "",
                apiKeyTestStatus = ApiKeyTestStatus.Unset,
                availableGeminiModels = emptyList(),
                modelsRefreshLoading = false,
                modelsRefreshError = null,
                modelsLastRefreshedMillis = 0L,
                settings = it.settings.copy(
                    selectedFastModelId = "",
                    selectedHighModelId = "",
                ),
            )
        }
    }

    fun refreshGeminiModels(overrideDraft: String? = null) {
        val candidate = overrideDraft?.let { GeminiApiKeyHelper.sanitizeInput(it) }?.takeIf { it.isNotEmpty() }
            ?: apiKeyStore.loadKey()
        if (candidate.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    modelsRefreshLoading = false,
                    modelsRefreshError = "Enter or save a Gemini API key first.",
                )
            }
            return
        }
        modelRefreshJob?.cancel()
        _uiState.update { it.copy(modelsRefreshLoading = true, modelsRefreshError = null) }
        modelRefreshJob = viewModelScope.launch {
            GeminiDirectRestClient.fetchAvailableModels(candidate).fold(
                onSuccess = { models ->
                    applyFetchedModels(models)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            modelsRefreshLoading = false,
                            modelsRefreshError = err.message?.take(140) ?: "Unable to fetch Gemini models.",
                        )
                    }
                },
            )
        }
    }

    private fun applyFetchedModels(models: List<GeminiAvailableModel>) {
        val now = System.currentTimeMillis()
        val encoded = GeminiModelSelector.encodeModelsJson(models)
        val currentSettings = _uiState.value.settings
        val currentFast = currentSettings.selectedFastModelId
        val currentHigh = currentSettings.selectedHighModelId
        val resolvedFast = if (currentFast.isNotBlank() && models.any { it.id == currentFast }) {
            currentFast
        } else {
            GeminiModelSelector.pickDefaultFastModel(models).orEmpty()
        }
        val resolvedHigh = if (currentHigh.isNotBlank() && models.any { it.id == currentHigh }) {
            currentHigh
        } else {
            GeminiModelSelector.pickDefaultHighModel(models).orEmpty()
        }
        prefs.edit()
            .putString(KEY_AVAILABLE_GEMINI_MODELS_JSON, encoded)
            .putLong(KEY_MODELS_LAST_REFRESHED, now)
            .putString(KEY_CUSTOM_FAST_MODEL, resolvedFast)
            .putString(KEY_CUSTOM_HIGH_MODEL, resolvedHigh)
            .apply()
        _uiState.update {
            it.copy(
                availableGeminiModels = models,
                modelsRefreshLoading = false,
                modelsRefreshError = if (models.isEmpty()) "No compatible generateContent models returned for this key." else null,
                modelsLastRefreshedMillis = now,
                settings = it.settings.copy(
                    selectedFastModelId = resolvedFast,
                    selectedHighModelId = resolvedHigh,
                ),
            )
        }
    }

    fun testGeminiApiKey(overrideDraft: String? = null) {
        val candidate = overrideDraft?.let { GeminiApiKeyHelper.sanitizeInput(it) }?.takeIf { it.isNotEmpty() }
            ?: apiKeyStore.loadKey()
        if (candidate.isNullOrBlank()) {
            _uiState.update {
                it.copy(apiKeyTestStatus = ApiKeyTestStatus.Error("Enter or save a Gemini API key first."))
            }
            return
        }
        apiKeyTestJob?.cancel()
        _uiState.update {
            it.copy(
                apiKeyTestStatus = ApiKeyTestStatus.Testing,
                modelsRefreshLoading = true,
                modelsRefreshError = null,
            )
        }
        apiKeyTestJob = viewModelScope.launch {
            GeminiDirectRestClient.fetchAvailableModels(candidate).fold(
                onSuccess = { models ->
                    applyFetchedModels(models)
                    val summary = if (models.isNotEmpty()) {
                        "Key verified · ${models.size} generateContent models available"
                    } else {
                        "Key verified · no compatible generateContent models returned"
                    }
                    _uiState.update { it.copy(apiKeyTestStatus = ApiKeyTestStatus.Valid(summary)) }
                },
                onFailure = { err ->
                    val msg = err.message?.take(140) ?: "Unable to verify Gemini API key."
                    _uiState.update {
                        it.copy(
                            apiKeyTestStatus = ApiKeyTestStatus.Error(msg),
                            modelsRefreshLoading = false,
                            modelsRefreshError = msg,
                        )
                    }
                },
            )
        }
    }

    private fun checkEngineReadyOrReportError(promptForRetry: String? = null): Boolean {
        val resolved = GeminiApiKeyHelper.resolveEngine(
            mode = _uiState.value.settings.apiEngineMode,
            hasCustomKey = _uiState.value.hasCustomApiKey,
        )
        val err = resolved.errorMessage ?: return true
        _uiState.update {
            it.copy(
                aiError = err,
                lastFailedPrompt = promptForRetry,
                status = VoiceEngineStatus.IDLE,
            )
        }
        speakLocalReply(err, resumeListeningAfter = false)
        return false
    }

    fun setAutoCorrectVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CORRECT_VOICE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(autoCorrectVoiceEnabled = enabled)) }
    }

    fun addCustomWordFix(misheard: String, corrected: String): Boolean {
        val from = misheard.trim()
        val to = corrected.trim()
        if (from.isEmpty() || to.isEmpty()) return false
        val current = _uiState.value.settings.customWordFixes
        val updated = (current - current.keys.filter { it.equals(from, ignoreCase = true) }.toSet()) + (from to to)
        val capped = updated.entries.toList().takeLast(50).associate { it.key to it.value }
        prefs.edit().putString(KEY_CUSTOM_WORD_FIXES, VoiceAutoCorrector.encodeCustomFixes(capped)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customWordFixes = capped)) }
        scheduleCloudProfileSync()
        return true
    }

    fun removeCustomWordFix(misheard: String) {
        val updated = _uiState.value.settings.customWordFixes.filterKeys { !it.equals(misheard, ignoreCase = true) }
        prefs.edit().putString(KEY_CUSTOM_WORD_FIXES, VoiceAutoCorrector.encodeCustomFixes(updated)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customWordFixes = updated)) }
        scheduleCloudProfileSync()
    }

    fun previewAutoCorrect(raw: String): AutoCorrectResult {
        val settings = _uiState.value.settings
        return if (settings.autoCorrectVoiceEnabled) {
            VoiceAutoCorrector.correct(raw, settings.customWordFixes)
        } else {
            val clean = raw.trim()
            AutoCorrectResult(original = clean, corrected = clean, changed = false)
        }
    }

    fun dismissAiError() {
        _uiState.update { it.copy(aiError = null) }
    }

    fun retryLastAiQuery() {
        val last = _uiState.value.lastFailedPrompt?.trim().orEmpty()
        if (last.isEmpty()) {
            dismissAiError()
            return
        }
        _uiState.update { it.copy(aiError = null) }
        sendQueryToAi(transcriptDisplay = last, aiPrompt = last)
    }

    fun openInGeminiApp(context: Context) {
        val promptText = _uiState.value.lastFailedPrompt?.takeIf { it.isNotBlank() }
            ?: _uiState.value.assistantReply.takeIf { it.isNotBlank() }
            ?: _uiState.value.interim.takeIf { it.isNotBlank() }
            ?: return
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, promptText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val geminiPackage = "com.google.android.apps.bard"
        val targeted = Intent(baseIntent).apply { setPackage(geminiPackage) }
        val launchIntent = if (targeted.resolveActivity(context.packageManager) != null) {
            targeted
        } else {
            Intent.createChooser(baseIntent, context.getString(R.string.error_open_gemini_btn)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch Gemini share intent", e)
        }
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun setVoiceLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOICE_LOCK_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(voiceLockEnabled = enabled)) }
    }

    fun setIntrusionBriefingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_INTRUSION_BRIEFING, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(intrusionBriefingEnabled = enabled)) }
    }

    fun setAppLauncherEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LAUNCHER, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(appLauncherEnabled = enabled)) }
    }

    fun setAlarmsTimersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALARMS_TIMERS, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(alarmsTimersEnabled = enabled)) }
    }

    fun setMediaControlsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MEDIA_CONTROLS, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(mediaControlsEnabled = enabled)) }
    }

    fun setDailyBriefingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DAILY_BRIEFING, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(dailyBriefingEnabled = enabled)) }
    }

    fun setVisionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VISION_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(visionEnabled = enabled)) }
    }

    fun setRoutinesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ROUTINES_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(routinesEnabled = enabled)) }
    }

    fun setWeatherEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEATHER_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(weatherEnabled = enabled)) }
    }

    fun setNotificationReaderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_READER_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(notificationReaderEnabled = enabled)) }
    }

    fun setOrbTheme(theme: OrbThemeMode) {
        prefs.edit().putString(KEY_ORB_THEME, theme.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(orbTheme = theme)) }
        scheduleCloudProfileSync()
    }

    fun setAutoLockdownAlert(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOCKDOWN_ALERT, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(autoLockdownAlert = enabled)) }
    }

    fun setSoundFxEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOUND_FX_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(soundFxEnabled = enabled)) }
        if (enabled) JarvisSoundFx.play(JarvisSoundCue.CONFIRM, enabled = true)
    }

    fun setSmartClipboardEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_CLIPBOARD, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(smartClipboardEnabled = enabled)) }
    }

    fun setDeskDockDimEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DESK_DOCK_DIM, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(deskDockDimEnabled = enabled)) }
    }

    fun setBusyModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUSY_MODE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(busyModeEnabled = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setBusyContext(rawContext: String) {
        val clean = rawContext.trim().take(80)
        prefs.edit().putString(KEY_BUSY_CONTEXT, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(busyContext = clean)) }
        scheduleCloudProfileSync()
    }

    fun setUrgentKeywords(rawKeywords: String) {
        val clean = rawKeywords.trim().take(180)
        prefs.edit().putString(KEY_URGENT_KEYWORDS, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(urgentKeywords = clean)) }
        scheduleCloudProfileSync()
    }

    // --- Respect & Etiquette ---

    fun setEtiquetteHonorific(rawHonorific: String) {
        val clean = RespectEtiquetteEngine.sanitizeHonorific(rawHonorific)
        val next = _uiState.value.settings.etiquette.copy(honorific = clean)
        RespectEtiquetteEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(etiquette = next)) }
        scheduleCloudProfileSync()
    }

    fun setEtiquetteRespectLevel(level: RespectLevel) {
        val next = _uiState.value.settings.etiquette.copy(respectLevel = level)
        RespectEtiquetteEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(etiquette = next)) }
        scheduleCloudProfileSync()
    }

    fun setEtiquetteTimeAwareGreetings(enabled: Boolean) {
        val next = _uiState.value.settings.etiquette.copy(timeAwareGreetings = enabled)
        RespectEtiquetteEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(etiquette = next)) }
    }

    fun setEtiquetteNeverRudeOrSlang(enabled: Boolean) {
        val next = _uiState.value.settings.etiquette.copy(neverRudeOrSlang = enabled)
        RespectEtiquetteEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(etiquette = next)) }
    }

    fun setEtiquetteRespectfulSignOffs(enabled: Boolean) {
        val next = _uiState.value.settings.etiquette.copy(respectfulSignOffs = enabled)
        RespectEtiquetteEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(etiquette = next)) }
    }

    // --- Smart Silent Auto-Reply ---

    fun setAutoReplyMode(mode: AutoReplyMode) {
        val next = _uiState.value.settings.autoReply.copy(mode = mode)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
        ZioControlDeckWidgetProvider.refreshAllWidgets(getApplication())
    }

    fun setAutoReplyTemplate(template: String) {
        val clean = template.trim().ifBlank { AutoReplyConfig.DEFAULT_TEMPLATE }.take(280)
        val next = _uiState.value.settings.autoReply.copy(customTemplate = clean)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
    }

    fun setAutoReplyCooldownMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 240)
        val next = _uiState.value.settings.autoReply.copy(cooldownMinutes = clamped)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
    }

    fun setAutoReplyIgnoreGroupChats(ignore: Boolean) {
        val next = _uiState.value.settings.autoReply.copy(ignoreGroupChats = ignore)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
    }

    fun setAutoReplyOnlyWhenBusyMode(onlyBusy: Boolean) {
        val next = _uiState.value.settings.autoReply.copy(onlyWhenBusyMode = onlyBusy)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
    }

    fun toggleAutoReplyApp(app: AutoReplyApp) {
        val current = _uiState.value.settings.autoReply.allowedApps
        val nextSet = if (app in current) current - app else current + app
        val next = _uiState.value.settings.autoReply.copy(allowedApps = nextSet)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
    }

    fun addExcludedAutoReplyContact(rawName: String): Boolean {
        val clean = rawName.trim().take(60)
        if (clean.isEmpty()) return false
        val current = _uiState.value.settings.autoReply.excludedContacts
        if (current.any { it.equals(clean, ignoreCase = true) }) return false
        val next = _uiState.value.settings.autoReply.copy(excludedContacts = current + clean)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
        return true
    }

    fun removeExcludedAutoReplyContact(name: String) {
        val nextSet = _uiState.value.settings.autoReply.excludedContacts.filterNot { it.equals(name, ignoreCase = true) }.toSet()
        val next = _uiState.value.settings.autoReply.copy(excludedContacts = nextSet)
        AutoReplyEngine.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(autoReply = next)) }
    }

    fun clearReplyHistory() {
        ReplyHistoryStore.clear(prefs)
    }

    // --- Earbud Hands-Free Message Readout ---

    fun setEarbudReadoutEnabled(enabled: Boolean) {
        val next = _uiState.value.settings.earbudReadout.copy(enabled = enabled)
        EarbudReadoutCoordinator.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(earbudReadout = next)) }
    }

    fun setEarbudReadoutMode(mode: EarbudReadoutMode) {
        val next = _uiState.value.settings.earbudReadout.copy(mode = mode)
        EarbudReadoutCoordinator.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(earbudReadout = next)) }
    }

    fun setEarbudConfirmBeforeSend(enabled: Boolean) {
        val next = _uiState.value.settings.earbudReadout.copy(confirmBeforeSend = enabled)
        EarbudReadoutCoordinator.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(earbudReadout = next)) }
    }

    fun setEarbudAllowInWhisperMode(enabled: Boolean) {
        val next = _uiState.value.settings.earbudReadout.copy(allowInWhisperMode = enabled)
        EarbudReadoutCoordinator.saveConfig(prefs, next)
        _uiState.update { it.copy(settings = it.settings.copy(earbudReadout = next)) }
    }

    private fun handleIncomingEarbudMessage(incoming: IncomingReplyableMessage) {
        val st = _uiState.value
        val earbudCfg = st.settings.earbudReadout
        if (!earbudCfg.enabled || earbudCfg.mode == EarbudReadoutMode.SILENT_AUTO_REPLY_ONLY) return
        if (st.isWhisperModeActive && !earbudCfg.allowInWhisperMode) return
        if (active || speakingNow || thinkingNow) return

        val askToReply = earbudCfg.mode == EarbudReadoutMode.ASK_TO_REPLY
        val announcement = EarbudReadoutCoordinator.buildAnnouncement(
            etiquette = st.settings.etiquette,
            appLabel = incoming.appLabel,
            sender = incoming.sender,
            messageText = incoming.text,
            askToReply = askToReply,
        )

        earbudReadoutJob?.cancel()
        earbudReadoutJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val focusReq = EarbudReadoutCoordinator.requestDuckFocus(app)
            try {
                speakLocalReply(announcement, resumeListeningAfter = false, skipLiveAppend = true, forceSpeak = true)
                if (!askToReply || !hasRecordAudioPermission() || !SpeechRecognizer.isRecognitionAvailable(app)) {
                    delay(2600L)
                    return@launch
                }
                delay(2400L)
                val spoken = listenBrieflyForEarbudReply(EarbudReadoutCoordinator.REPLY_LISTEN_TIMEOUT_MS)
                when (val intent = EarbudReadoutCoordinator.parseSpokenReplyResponse(spoken)) {
                    is EarbudVoiceReplyIntent.SendReply -> {
                        val sent = RemoteInputDispatcher.sendReply(app, incoming.key, intent.text)
                        if (sent) {
                            ReplyHistoryStore.record(
                                prefs = prefs,
                                entry = ReplyHistoryEntry(
                                    sender = incoming.sender,
                                    appLabel = incoming.appLabel,
                                    incomingPreview = incoming.text.take(90),
                                    replyText = intent.text,
                                    source = ReplySource.EARBUD_VOICE_REPLY,
                                ),
                                cooldownKey = AutoReplyEngine.senderCooldownKey(incoming.packageName, incoming.sender),
                            )
                            speakLocalReply(
                                EarbudReadoutCoordinator.buildReplySentConfirmation(st.settings.etiquette),
                                resumeListeningAfter = false,
                                skipLiveAppend = true,
                                forceSpeak = true,
                            )
                        }
                    }
                    EarbudVoiceReplyIntent.SendAutoReply -> {
                        val tier = AutoReplyEngine.classifyRelationship(incoming.sender, st.settings.relationships)
                        val replyText = AutoReplyEngine.buildSmartTemplateReply(
                            userName = st.settings.userName,
                            busyContext = st.settings.busyContext,
                            config = st.settings.autoReply,
                            tier = tier,
                            etiquette = st.settings.etiquette,
                        )
                        val sent = RemoteInputDispatcher.sendReply(app, incoming.key, replyText)
                        if (sent) {
                            ReplyHistoryStore.record(
                                prefs = prefs,
                                entry = ReplyHistoryEntry(
                                    sender = incoming.sender,
                                    appLabel = incoming.appLabel,
                                    incomingPreview = incoming.text.take(90),
                                    replyText = replyText,
                                    source = ReplySource.SILENT_AUTO_REPLY,
                                ),
                                cooldownKey = AutoReplyEngine.senderCooldownKey(incoming.packageName, incoming.sender),
                            )
                            speakLocalReply(
                                EarbudReadoutCoordinator.buildReplySentConfirmation(st.settings.etiquette),
                                resumeListeningAfter = false,
                                skipLiveAppend = true,
                                forceSpeak = true,
                            )
                        }
                    }
                    EarbudVoiceReplyIntent.Dismiss -> Unit
                }
            } finally {
                EarbudReadoutCoordinator.abandonFocus(app, focusReq)
            }
        }
    }

    private suspend fun listenBrieflyForEarbudReply(timeoutMs: Long): String {
        val app = getApplication<Application>()
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                val handler = android.os.Handler(android.os.Looper.getMainLooper())
                handler.post {
                    val rec = try {
                        SpeechRecognizer.createSpeechRecognizer(app)
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resumeWith(Result.success(""))
                        return@post
                    }
                    rec.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) = Unit
                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit
                        override fun onError(error: Int) {
                            try { rec.destroy() } catch (_: Exception) {}
                            if (cont.isActive) cont.resumeWith(Result.success(""))
                        }
                        override fun onResults(results: Bundle?) {
                            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            try { rec.destroy() } catch (_: Exception) {}
                            if (cont.isActive) cont.resumeWith(Result.success(heard))
                        }
                        override fun onPartialResults(partialResults: Bundle?) = Unit
                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    })
                    cont.invokeOnCancellation {
                        handler.post {
                            try { rec.cancel(); rec.destroy() } catch (_: Exception) {}
                        }
                    }
                    try {
                        rec.startListening(createRecognizerIntent())
                    } catch (_: Exception) {
                        try { rec.destroy() } catch (_: Exception) {}
                        if (cont.isActive) cont.resumeWith(Result.success(""))
                    }
                }
            }
        }.orEmpty()
    }

    fun setManualOfflineMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MANUAL_OFFLINE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(manualOfflineMode = enabled)) }
    }

    fun setHeavyReasoningRelayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HEAVY_REASONING_RELAY, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(heavyReasoningRelayEnabled = enabled)) }
    }

    fun setProactiveContextEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROACTIVE_CONTEXT, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(proactiveContextEnabled = enabled)) }
        if (enabled) {
            startProactiveContextScheduler()
            triggerProactivePrefetchNow()
        } else {
            proactiveSchedulerJob?.cancel()
            proactiveSchedulerJob = null
        }
    }

    fun setCommuteDestination(rawDestination: String) {
        val clean = rawDestination.trim().take(100)
        prefs.edit().putString(KEY_COMMUTE_DESTINATION, clean).apply()
        val updatedStatus = ProactiveCommuteHelper.buildCommuteStatus(clean, _uiState.value.weatherSnapshot)
        val updatedBriefing = buildDailyBriefingText(includeCacheBypass = true)
        _uiState.update {
            it.copy(
                commuteStatusSummary = updatedStatus,
                cachedDailyBriefing = updatedBriefing,
                settings = it.settings.copy(commuteDestination = clean),
            )
        }
        persistProactiveSnapshot(commuteDest = clean, commuteStatus = updatedStatus, briefing = updatedBriefing)
        scheduleCloudProfileSync()
    }

    fun triggerProactivePrefetchNow() {
        val s = _uiState.value
        val commuteStatus = ProactiveCommuteHelper.buildCommuteStatus(s.settings.commuteDestination, s.weatherSnapshot)
        val briefing = buildDailyBriefingText(includeCacheBypass = true)
        val now = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                lastProactiveSyncMillis = now,
                cachedDailyBriefing = briefing,
                commuteStatusSummary = commuteStatus,
            )
        }
        persistProactiveSnapshot(commuteStatus = commuteStatus, briefing = briefing, syncMillis = now)
        if (s.settings.weatherEnabled && s.settings.userCity.isNotBlank() && !s.isEffectivelyOffline) {
            refreshWeather(speakResult = false)
        }
    }

    fun setEpisodicMemoryEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_EPISODIC_MEMORY_ENABLED, enabled)
            .putBoolean(KEY_USE_PREV_CHATS_MEMORY, enabled)
            .apply()
        _uiState.update {
            it.copy(
                memoryRecalledBadge = if (enabled) it.memoryRecalledBadge else "",
                settings = it.settings.copy(
                    episodicMemoryEnabled = enabled,
                    usePreviousChatsAndMemory = enabled,
                ),
            )
        }
    }

    fun setUsePreviousChatsAndMemory(enabled: Boolean) {
        setEpisodicMemoryEnabled(enabled)
    }

    fun setAutoLearnFactsFromChats(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LEARN_FACTS, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(autoLearnFactsFromChats = enabled)) }
    }

    fun setContinueLastChatOnOpen(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUE_LAST_CHAT, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(continueLastChatOnOpen = enabled)) }
    }

    fun setCrossChatMemoryEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CROSS_CHAT_MEMORY, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(crossChatMemoryEnabled = enabled)) }
    }

    fun setCustomMasterPrompt(rawPrompt: String) {
        val clean = CustomMasterPromptHelper.sanitize(rawPrompt)
        prefs.edit().putString(KEY_CUSTOM_MASTER_PROMPT, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customMasterPrompt = clean)) }
    }

    fun resetCustomMasterPrompt() {
        prefs.edit().remove(KEY_CUSTOM_MASTER_PROMPT).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customMasterPrompt = "")) }
    }

    fun setApplyCustomPromptEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APPLY_CUSTOM_PROMPT, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(applyCustomPromptEnabled = enabled)) }
    }

    fun setShowPipelineTrace(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_PIPELINE_TRACE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(showPipelineTrace = enabled)) }
    }

    fun addStandingRule(
        trigger: String,
        actionOrReply: String,
        webhookConfig: WebhookConfig? = null,
    ): StandingRule? {
        val cleanTrigger = trigger.trim().trim('"', '\'')
        val cleanAction = actionOrReply.trim().trim('"', '\'')
        if (cleanTrigger.length < 2 || (cleanAction.length < 2 && webhookConfig == null)) return null
        if (SensitiveDataFilter.containsSensitiveSecret(cleanAction)) return null
        val newRule = ZioRequestPipeline.buildStandingRule(
            cleanTrigger,
            cleanAction.ifBlank { "Trigger webhook ${webhookConfig?.url.orEmpty()}" },
        ).copy(
            isDeviceAction = VoiceDeviceCommandHandler.parse(cleanAction) != null || webhookConfig != null,
            webhookConfig = webhookConfig,
        )
        val normNew = ZioRequestPipeline.normalizeTrigger(newRule.trigger)
        val current = _uiState.value.standingRules
        val updated = buildList {
            add(newRule)
            current.forEach { existing ->
                if (ZioRequestPipeline.normalizeTrigger(existing.trigger) != normNew) {
                    add(existing)
                }
            }
        }
        standingRuleStore.save(updated)
        _uiState.update { it.copy(standingRules = updated) }
        return newRule
    }

    fun toggleStandingRule(ruleId: String) {
        val updated = _uiState.value.standingRules.map { r ->
            if (r.id == ruleId) r.copy(enabled = !r.enabled) else r
        }
        standingRuleStore.save(updated)
        _uiState.update { it.copy(standingRules = updated) }
    }

    fun editStandingRule(
        ruleId: String,
        newTrigger: String,
        newActionOrReply: String,
        webhookConfig: WebhookConfig? = null,
    ): Boolean {
        val cleanTrigger = newTrigger.trim().trim('"', '\'')
        val cleanAction = newActionOrReply.trim().trim('"', '\'')
        if (cleanTrigger.length < 2 || (cleanAction.length < 2 && webhookConfig == null)) return false
        if (SensitiveDataFilter.containsSensitiveSecret(cleanAction)) return false
        val isDevice = VoiceDeviceCommandHandler.parse(cleanAction) != null || webhookConfig != null
        var changed = false
        val updated = _uiState.value.standingRules.map { r ->
            if (r.id == ruleId) {
                changed = true
                r.copy(
                    trigger = cleanTrigger,
                    actionOrReply = cleanAction.ifBlank { r.actionOrReply },
                    isDeviceAction = isDevice,
                    webhookConfig = webhookConfig ?: r.webhookConfig,
                )
            } else {
                r
            }
        }
        if (changed) {
            standingRuleStore.save(updated)
            _uiState.update { it.copy(standingRules = updated) }
        }
        return changed
    }

    fun deleteStandingRule(ruleId: String) {
        val updated = _uiState.value.standingRules.filterNot { it.id == ruleId }
        standingRuleStore.save(updated)
        _uiState.update { it.copy(standingRules = updated) }
    }

    fun deleteStandingRuleByTrigger(triggerQuery: String): Int {
        val normQuery = ZioRequestPipeline.normalizeTrigger(triggerQuery)
        if (normQuery.isEmpty()) return 0
        val current = _uiState.value.standingRules
        val remaining = current.filterNot { r ->
            val normTrig = ZioRequestPipeline.normalizeTrigger(r.trigger)
            normTrig == normQuery || normQuery in normTrig || normTrig in normQuery
        }
        val removed = current.size - remaining.size
        if (removed > 0) {
            standingRuleStore.save(remaining)
            _uiState.update { it.copy(standingRules = remaining) }
        }
        return removed
    }

    /**
     * Clears only chat history and rolling summary while keeping Custom Master Prompt,
     * Saved Memories, and Standing Rules completely intact.
     */
    fun clearChatHistoryKeepMemory() {
        startFreshChat()
    }

    fun addManualEpisodicMemory(
        rawFact: String,
        category: EpisodicCategory = EpisodicCategory.FACT,
        vaultCategory: MemoryVaultCategory? = null,
    ): Boolean {
        val clean = rawFact.trim().take(180)
        if (clean.isEmpty() || SensitiveDataFilter.containsSensitiveSecret(clean)) return false
        val tokens = EpisodicMemoryEngine.tokenize(clean)
        val created = EpisodicMemory(
            id = java.util.UUID.randomUUID().toString(),
            fact = clean,
            category = category,
            keywords = tokens.ifEmpty { listOf(clean.lowercase(Locale.US)) },
            createdAtMillis = System.currentTimeMillis(),
            importance = 3,
            vaultCategory = vaultCategory?.name.orEmpty(),
        )
        val updated = EpisodicMemoryEngine.mergeNewMemories(_uiState.value.episodicMemories, listOf(created))
        episodicStore.save(updated)
        _uiState.update { it.copy(episodicMemories = updated) }
        syncCloudAsync { it.upsertEpisodicMemory(created) }
        return true
    }

    fun togglePinEpisodicMemory(memoryId: String) {
        var changed: EpisodicMemory? = null
        val updated = _uiState.value.episodicMemories.map { mem ->
            if (mem.id == memoryId) {
                mem.copy(pinned = !mem.pinned).also { changed = it }
            } else {
                mem
            }
        }
        if (changed != null) {
            episodicStore.save(updated)
            _uiState.update { it.copy(episodicMemories = updated) }
            syncCloudAsync { it.upsertEpisodicMemory(changed!!) }
        }
    }

    fun editEpisodicMemory(
        memoryId: String,
        newFact: String,
        vaultCategory: MemoryVaultCategory? = null,
    ): Boolean {
        val clean = newFact.trim().take(180)
        if (clean.isEmpty() || SensitiveDataFilter.containsSensitiveSecret(clean)) return false
        var changed: EpisodicMemory? = null
        val updated = _uiState.value.episodicMemories.map { mem ->
            if (mem.id == memoryId) {
                mem.copy(
                    fact = clean,
                    keywords = EpisodicMemoryEngine.tokenize(clean).ifEmpty { listOf(clean.lowercase(Locale.US)) },
                    vaultCategory = vaultCategory?.name ?: mem.vaultCategory,
                    lastRecalledAtMillis = System.currentTimeMillis(),
                ).also { changed = it }
            } else {
                mem
            }
        }
        if (changed == null) return false
        episodicStore.save(updated)
        _uiState.update { it.copy(episodicMemories = updated) }
        syncCloudAsync { it.upsertEpisodicMemory(changed!!) }
        return true
    }

    fun forgetMemoriesMatching(topic: String): Int {
        val current = _uiState.value.episodicMemories
        val (remaining, removedCount) = MemoryContradictionEngine.forgetMatching(current, topic)
        if (removedCount > 0) {
            val removedIds = current.map { it.id }.toSet() - remaining.map { it.id }.toSet()
            episodicStore.save(remaining)
            _uiState.update { it.copy(episodicMemories = remaining) }
            removedIds.forEach { id -> syncCloudAsync { it.deleteEpisodicMemory(id) } }
        }
        return removedCount
    }

    fun deleteEpisodicMemory(memoryId: String) {
        val updated = _uiState.value.episodicMemories.filterNot { it.id == memoryId }
        episodicStore.save(updated)
        _uiState.update { it.copy(episodicMemories = updated) }
        syncCloudAsync { it.deleteEpisodicMemory(memoryId) }
    }

    fun clearEpisodicMemories() {
        episodicStore.clear()
        _uiState.update { it.copy(episodicMemories = emptyList(), memoryRecalledBadge = "") }
        syncCloudAsync { it.clearUserCollection("episodic") }
    }

    private fun restorePersistedChatSession() {
        val loaded = chatHistoryStore.load()
        if (loaded.turns.isEmpty() && loaded.rollingSummary.isBlank()) return
        activeChatSession = loaded
        conversationHistory.clear()
        conversationHistory.addAll(
            ChatHistoryNormalizer.toContentList(
                loaded.turns,
                maxTurns = ChatHistoryNormalizer.DEFAULT_MAX_TURNS,
            ),
        )
        rollingSummary.setLength(0)
        rollingSummary.append(loaded.rollingSummary)
        val restoredMessages = loaded.turns.takeLast(MAX_LIVE_MESSAGES_UI).map { turn ->
            LiveChatMessage(
                id = turn.id,
                sender = if (turn.role == "user") LiveMessageSender.USER else LiveMessageSender.JARVIS,
                text = turn.text,
                timestampMillis = turn.timestampMillis,
                isStreaming = false,
            )
        }
        _uiState.update { st ->
            st.copy(
                liveMessages = if (st.liveMessages.isEmpty()) restoredMessages else st.liveMessages,
                liveState = st.liveState.copy(
                    rollingSummaryActive = loaded.rollingSummary.isNotBlank(),
                    turnCount = loaded.turns.size / 2,
                ),
            )
        }
    }

    fun startFreshChat() {
        activeChatSession = ActiveChatSession()
        conversationHistory.clear()
        rollingSummary.setLength(0)
        chatHistoryStore.clear()
        prepareNewConsoleBranch()
        _uiState.update {
            it.copy(
                transcript = "",
                interim = "",
                lastUserCommand = "",
                assistantReply = "",
                aiError = null,
                liveMessages = emptyList(),
                memoryRecalledBadge = "",
                liveState = it.liveState.copy(rollingSummaryActive = false, turnCount = 0),
            )
        }
    }

    fun continueLastArchivedChat(): Boolean {
        val current = _uiState.value
        val candidate = current.consoleBranches
            .filter { it.entries.any { e -> e.kind != ConsoleEntryKind.SYSTEM } }
            .maxByOrNull { it.updatedAtMillis }
            ?: return false
        return loadConsoleBranchIntoActiveContext(candidate.id)
    }

    fun loadConsoleBranchIntoActiveContext(branchId: String): Boolean {
        val branch = _uiState.value.consoleBranches.firstOrNull { it.id == branchId } ?: return false
        val turns = ChatHistoryNormalizer.fromConsoleBranch(branch)
        val trimmed = RollingSummaryEngine.trimIfNeeded(
            turns = turns,
            existingSummary = "",
            maxRawTurns = RollingSummaryEngine.MAX_RAW_TURNS_BEFORE_SUMMARIZE,
            maxSummaryChars = RollingSummaryEngine.MAX_ROLLING_SUMMARY_CHARS,
        )
        activeChatSession = ActiveChatSession(
            sessionId = branch.id,
            rollingSummary = trimmed.rollingSummary,
            turns = trimmed.keptTurns,
            updatedAtMillis = System.currentTimeMillis(),
        )
        chatHistoryStore.save(activeChatSession)
        conversationHistory.clear()
        conversationHistory.addAll(
            ChatHistoryNormalizer.toContentList(
                activeChatSession.turns,
                maxTurns = ChatHistoryNormalizer.DEFAULT_MAX_TURNS,
            ),
        )
        rollingSummary.setLength(0)
        rollingSummary.append(activeChatSession.rollingSummary)
        val loadedMessages = activeChatSession.turns.map { turn ->
            LiveChatMessage(
                id = turn.id,
                sender = if (turn.role == "user") LiveMessageSender.USER else LiveMessageSender.JARVIS,
                text = turn.text,
                timestampMillis = turn.timestampMillis,
                isStreaming = false,
            )
        }
        val transcriptLines = activeChatSession.turns.takeLast(12).joinToString("\n") { t ->
            if (t.role == "user") "You: ${t.text}" else "VYOM: ${t.text}"
        }
        _uiState.update { st ->
            st.copy(
                activeConsoleBranchId = branch.id,
                liveMessages = loadedMessages,
                transcript = capTranscript(transcriptLines),
                memoryRecalledBadge = "MEMORY RECALLED",
                liveState = st.liveState.copy(
                    rollingSummaryActive = activeChatSession.rollingSummary.isNotBlank(),
                    turnCount = activeChatSession.turns.size / 2,
                ),
            )
        }
        return true
    }

    fun setMotionFlipStandbyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MOTION_FLIP_STANDBY, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(motionFlipStandbyEnabled = enabled)) }
        syncMotionDriver()
    }

    fun setMotionShakeWakeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MOTION_SHAKE_WAKE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(motionShakeWakeEnabled = enabled)) }
        syncMotionDriver()
    }

    fun setMotionUprightDockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MOTION_UPRIGHT_DOCK, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(motionUprightDockEnabled = enabled)) }
        syncMotionDriver()
    }

    fun setMotionSensitivity(value: Float) {
        val clamped = value.coerceIn(0.1f, 1.0f)
        prefs.edit().putFloat(KEY_MOTION_SENSITIVITY, clamped).apply()
        _uiState.update { it.copy(settings = it.settings.copy(motionSensitivity = clamped)) }
        syncMotionDriver()
    }

    fun setCallsMessagesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CALLS_MESSAGES, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(callsMessagesEnabled = enabled)) }
    }

    fun setAllowOnLockScreen(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_LOCK_SCREEN, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(allowOnLockScreen = enabled)) }
    }

    fun setAllowCallsMessagesOnLockScreen(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_LOCK_SCREEN_COMMS, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(allowCallsMessagesOnLockScreen = enabled)) }
    }

    fun setSmartHomeActionsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_HOME_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(smartHomeActionsEnabled = enabled)) }
    }

    fun refreshAccessibilityServiceStatus() {
        val enabled = ScreenControlBus.currentService() != null ||
            ScreenControlBus.isServiceEnabledInSystem(getApplication())
        _uiState.update { it.copy(accessibilityServiceEnabled = enabled) }
    }

    fun buildAccessibilitySettingsIntent(): Intent = screenExecutor.openAccessibilitySettingsIntent()

    fun buildDefaultAssistantSettingsIntent(): Intent =
        AssistSettingsHelper.buildDefaultAssistantSettingsIntent()

    fun setScreenControlEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCREEN_CONTROL_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(screenControlEnabled = enabled)) }
        scheduleCloudProfileSync()
        if (!enabled) {
            ScreenControlBus.currentService()?.hideNumberBadges()
            dismissPendingSendConfirmation(speakNotice = false)
            abortActiveMacro(speakNotice = false)
        }
    }

    fun setConfirmBeforeSending(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONFIRM_BEFORE_SENDING, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(confirmBeforeSending = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setShowTapHighlight(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_TAP_HIGHLIGHT, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(showTapHighlight = enabled)) }
    }

    fun setScrollSpeedDistance(distance: ScrollDistance) {
        prefs.edit().putString(KEY_SCROLL_SPEED_DISTANCE, distance.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(scrollSpeedDistance = distance)) }
    }

    fun setAutoHideNumberBadges(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_HIDE_BADGES, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(autoHideNumberBadges = enabled)) }
    }

    fun setAgentCursorAutoShow(enabled: Boolean) {
        AgentCursorController.setAutoShowEnabled(getApplication(), enabled)
    }

    fun setAgentCursorVisualAppLaunch(enabled: Boolean) {
        AgentCursorController.setVisualAppLaunchEnabled(getApplication(), enabled)
    }

    fun setAgentCursorManualEnabled(enabled: Boolean): Boolean {
        val service = ScreenControlBus.currentService()
        if (enabled && service == null) {
            AgentCursorController.setManualCursorEnabled(getApplication(), false)
            _uiState.update { it.copy(screenAutomationStepBanner = "ENABLE VYOM ACCESSIBILITY FOR CURSOR") }
            return false
        }
        AgentCursorController.setManualCursorEnabled(getApplication(), enabled)
        return true
    }

    fun toggleAgentCursorManual(): Boolean {
        val next = !_uiState.value.settings.agentCursorManualEnabled
        return setAgentCursorManualEnabled(next)
    }

    fun setAgentCursorTrackpadSensitivity(sensitivity: Float) {
        AgentCursorController.setTrackpadSensitivity(getApplication(), sensitivity)
    }

    fun confirmPendingSendAction() {
        val macroRunner = activeMacroRunner
        if (macroRunner != null && _uiState.value.macroRunning && pendingSendConfirmAction == null) {
            _uiState.update { it.copy(pendingSendConfirmationPrompt = null) }
            macroRunner.resolveConfirmation(true)
            return
        }
        val action = pendingSendConfirmAction ?: return
        pendingSendConfirmAction = null
        _uiState.update { it.copy(pendingSendConfirmationPrompt = null) }
        action.invoke()
    }

    fun dismissPendingSendConfirmation(speakNotice: Boolean = true) {
        if (activeMacroRunner != null && _uiState.value.macroRunning && pendingSendConfirmAction == null) {
            _uiState.update { it.copy(pendingSendConfirmationPrompt = null) }
            abortActiveMacro(speakNotice = speakNotice)
            return
        }
        val hadPending = pendingSendConfirmAction != null || _uiState.value.pendingSendConfirmationPrompt != null
        pendingSendConfirmAction = null
        _uiState.update { it.copy(pendingSendConfirmationPrompt = null) }
        ScreenControlBus.clearStep()
        if (hadPending && speakNotice) {
            speakLocalReply("Send cancelled.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
        }
    }

    fun clearScreenStepBanner() {
        stepBannerClearJob?.cancel()
        ScreenControlBus.clearStep()
        _uiState.update { it.copy(screenAutomationStepBanner = "") }
    }

    fun setWhatsappMacroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WA_MACRO_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(whatsappMacroEnabled = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setYoutubeMacroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_YT_MACRO_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(youtubeMacroEnabled = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setGenericAppSearchMacroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GENERIC_SEARCH_MACRO_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(genericAppSearchMacroEnabled = enabled)) }
        scheduleCloudProfileSync()
    }

    fun setMacroStepTimeout(preset: MacroStepTimeoutPreset) {
        prefs.edit().putString(KEY_MACRO_TIMEOUT_PRESET, preset.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(macroStepTimeout = preset)) }
        scheduleCloudProfileSync()
    }

    fun addCustomAppMacro(
        title: String,
        triggerPhrase: String,
        targetAppName: String,
        steps: List<MacroStep>,
    ): CustomAppMacro? {
        val cleanTitle = title.trim().take(60)
        val cleanTrigger = triggerPhrase.trim().take(80)
        val cleanApp = targetAppName.trim().take(50)
        if (cleanTitle.isEmpty() || cleanTrigger.isEmpty() || steps.isEmpty()) return null
        val finalSteps = if (cleanApp.isNotEmpty() && steps.none { it.type == MacroStepType.LAUNCH_APP }) {
            listOf(
                MacroStep(type = MacroStepType.LAUNCH_APP, target = cleanApp, stageLabel = "OPENING"),
                MacroStep(type = MacroStepType.WAIT_FOR_WINDOW, target = "", stageLabel = "WAITING"),
            ) + steps
        } else {
            steps
        }
        val created = CustomAppMacro(
            id = "macro_${System.currentTimeMillis()}",
            title = cleanTitle,
            triggerPhrase = cleanTrigger,
            targetAppName = cleanApp,
            steps = finalSteps.take(16),
            enabled = true,
        )
        val updated = (_uiState.value.settings.customAppMacros + created).take(30)
        prefs.edit().putString(KEY_CUSTOM_MACROS_JSON, CustomAppMacrosCodec.encodeJson(updated)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customAppMacros = updated)) }
        syncCloudAsync { it.upsertAppMacro(created) }
        return created
    }

    fun toggleCustomAppMacro(macroId: String, enabled: Boolean) {
        val updated = _uiState.value.settings.customAppMacros.map {
            if (it.id == macroId) it.copy(enabled = enabled) else it
        }
        prefs.edit().putString(KEY_CUSTOM_MACROS_JSON, CustomAppMacrosCodec.encodeJson(updated)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customAppMacros = updated)) }
        updated.firstOrNull { it.id == macroId }?.let { macro ->
            syncCloudAsync { it.upsertAppMacro(macro) }
        }
    }

    fun deleteCustomAppMacro(macroId: String) {
        val updated = _uiState.value.settings.customAppMacros.filterNot { it.id == macroId }
        prefs.edit().putString(KEY_CUSTOM_MACROS_JSON, CustomAppMacrosCodec.encodeJson(updated)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customAppMacros = updated)) }
        syncCloudAsync { it.deleteAppMacro(macroId) }
    }

    fun runCustomAppMacroById(macroId: String) {
        val macro = _uiState.value.settings.customAppMacros.firstOrNull { it.id == macroId } ?: return
        _navigateHomeEvents.tryEmit(Unit)
        executeAppMacro(AppMacroRequest.CustomMacro(macro))
    }

    fun abortActiveMacro(speakNotice: Boolean = true) {
        val wasRunning = activeMacroRunner != null || _uiState.value.macroRunning
        activeMacroRunner?.abort()
        activeMacroRunner = null
        activeMacroJob?.cancel()
        activeMacroJob = null
        macroBannerClearJob?.cancel()
        _uiState.update {
            it.copy(
                macroRunning = false,
                macroProgressBanner = if (wasRunning) "MACRO ABORTED" else "",
                pendingSendConfirmationPrompt = if (pendingSendConfirmAction == null) null else it.pendingSendConfirmationPrompt,
            )
        }
        if (wasRunning) {
            macroBannerClearJob = viewModelScope.launch {
                delay(3500L)
                _uiState.update { if (!it.macroRunning) it.copy(macroProgressBanner = "") else it }
            }
            if (speakNotice) {
                speakLocalReply("Macro cancelled.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            }
        }
    }

    fun cancelMultitaskItem(taskId: String) {
        multitaskOrchestrator.cancelTask(taskId)
    }

    fun promoteMultitaskItem(taskId: String) {
        multitaskOrchestrator.promoteQueuedTask(taskId)
    }

    fun cancelAllMultitasks(speakNotice: Boolean = false) {
        ScreenControlBus.abortAll()
        multitaskOrchestrator.cancelAll()
        if (speakNotice) {
            speakLocalReply("Stopped all active and queued tasks.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
        }
    }

    fun clearCompletedMultitasks() {
        multitaskOrchestrator.clearCompleted()
    }

    fun startAgentMission(
        goal: String,
        maxStepsOverride: Int? = null,
        confirmHighRiskOverride: Boolean? = null,
        isPcInitiated: Boolean = false,
        queueTitle: String? = null,
        fallbackAppName: String? = null,
        fallbackSearchQuery: String? = null,
    ) {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) return
        val settings = _uiState.value.settings
        if (!settings.universalVisionAgentEnabled) {
            speakLocalReply(
                "Universal Vision Agent is disabled in Settings under Voice Skills and Controls.",
                resumeListeningAfter = settings.autoListenAfterReply,
            )
            return
        }
        val alreadyRunningScreen = multitaskOrchestrator.hasActiveScreenTask() ||
            com.example.agent.UniversalVisionAgentEngine.state.value.isRunning
        val label = queueTitle?.trim()?.takeIf { it.isNotEmpty() } ?: cleanGoal.take(36)
        multitaskOrchestrator.enqueueTask(
            title = label,
            originalUtterance = cleanGoal,
            lane = com.example.agent.TaskLane.SCREEN_AGENT,
            maxSteps = (maxStepsOverride ?: settings.universalVisionAgentMaxSteps).coerceIn(1, 12),
        ) { onStep ->
            if (ScreenControlBus.currentService() == null) {
                if (!fallbackAppName.isNullOrBlank()) {
                    val launched = capabilities.findAndLaunchApp(fallbackAppName)
                    val summary = launched.fold(
                        onSuccess = { app ->
                            if (!fallbackSearchQuery.isNullOrBlank()) {
                                "Opened $app. Enable VYOM Screen Control in Accessibility so the live cursor can search \"$fallbackSearchQuery\" inside it."
                            } else {
                                "Opened $app."
                            }
                        },
                        onFailure = { "Enable VYOM Screen Control in Android Accessibility Settings to run the live cursor agent." },
                    )
                    com.example.agent.MultitaskOrchestrator.TaskExecutionResult(launched.isSuccess, summary)
                } else {
                    com.example.agent.MultitaskOrchestrator.TaskExecutionResult(
                        ok = false,
                        summary = "Enable VYOM Screen Control in Android Accessibility Settings to run the live cursor agent.",
                    )
                }
            } else {
                onStep(0, (maxStepsOverride ?: settings.universalVisionAgentMaxSteps).coerceIn(1, 12), "STARTING CURSOR", cleanGoal)
                val finalState = runAgentMissionBlocking(
                    goal = cleanGoal,
                    maxStepsOverride = maxStepsOverride,
                    confirmHighRiskOverride = confirmHighRiskOverride,
                    isPcInitiated = isPcInitiated,
                )
                val ok = finalState.status == com.example.agent.AgentMissionStatus.COMPLETED
                val summary = finalState.lastSummary.ifBlank { finalState.lastError.ifBlank { finalState.toStatusSummary() } }
                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, summary)
            }
        }
        if (alreadyRunningScreen) {
            speakLocalReply(
                "Queued behind the current cursor task: $label.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
        } else {
            rearmMicIfContinuous()
        }
    }

    suspend fun runAgentMissionBlocking(
        goal: String,
        maxStepsOverride: Int? = null,
        confirmHighRiskOverride: Boolean? = null,
        isPcInitiated: Boolean = false,
    ): com.example.agent.AgentMissionState {
        val s = _uiState.value.settings
        val config = com.example.agent.AgentRunConfig(
            enabled = s.universalVisionAgentEnabled,
            maxSteps = (maxStepsOverride ?: s.universalVisionAgentMaxSteps).coerceIn(1, 12),
            confirmHighRisk = confirmHighRiskOverride ?: s.universalVisionAgentConfirmHighRisk,
            blockedPackages = s.universalVisionAgentBlockedPackages,
            stepDelayMs = 550L,
            pcAvailable = vyomHubBridge?.isConfigured() == true,
        )
        val adapter = com.example.agent.AndroidAgentEnvironmentAdapter(
            context = getApplication(),
            assistantRepo = assistantRepo,
            runtimeContextProvider = { currentRuntimeContext(goal) },
            showTapHighlight = s.showTapHighlight,
            visualAppLaunchEnabled = s.agentCursorVisualAppLaunch,
            onPcDelegate = { action, paramsJson ->
                val bridge = vyomHubBridge
                if (bridge == null || !bridge.isConfigured()) {
                    com.example.agent.AgentPcDelegateResult(false, "PC VYOM Hub is not connected.")
                } else {
                    val (ok, summary) = bridge.sendAgentPcCommand(action, paramsJson)
                    com.example.agent.AgentPcDelegateResult(ok, summary)
                }
            },
            onSpeak = { msg ->
                speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            },
        )
        return com.example.agent.UniversalVisionAgentEngine.runMission(
            goal = goal,
            config = config,
            adapter = adapter,
            isPcInitiated = isPcInitiated,
        )
    }

    fun confirmAgentHighRiskAction() {
        com.example.agent.UniversalVisionAgentEngine.resolveConfirmation(true)
    }

    fun rejectAgentHighRiskAction() {
        com.example.agent.UniversalVisionAgentEngine.resolveConfirmation(false)
    }

    fun answerAgentQuestion(answer: String) {
        val clean = answer.trim()
        if (clean.isEmpty()) return
        appendTranscriptLine("You (Agent Reply): $clean")
        com.example.agent.UniversalVisionAgentEngine.resolveUserQuestion(clean)
    }

    fun cancelAgentMission(speakNotice: Boolean = true) {
        val wasRunning = com.example.agent.UniversalVisionAgentEngine.state.value.isRunning ||
            multitaskOrchestrator.hasActiveScreenTask()
        ScreenControlBus.abortAll()
        com.example.agent.UniversalVisionAgentEngine.requestCancel()
        multitaskOrchestrator.cancelScreenTasks()
        if (wasRunning && speakNotice) {
            speakLocalReply("Vision agent stopped.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
        }
    }

    fun dismissAgentMissionCard() {
        com.example.agent.UniversalVisionAgentEngine.clearCompletedState()
    }

    private fun startMultitaskCommand(rawUtterance: String, isVoice: Boolean) {
        val inputKind = if (isVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT
        appendTranscriptLine("You: $rawUtterance")
        recordConsoleEntry(inputKind, rawUtterance)
        appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)

        val pcOnline = vyomHubBridge?.isPcOnline() == true
        val activeTitles = multitaskOrchestrator.activeTaskTitles()
        viewModelScope.launch {
            val plan = com.example.agent.AgenticTaskPlanner.planWithReasoning(
                rawUtterance = rawUtterance,
                pcOnline = pcOnline,
                activeTaskTitles = activeTitles,
            )
            if (plan.acknowledgment.isNotBlank()) {
                speakLocalReply(
                    plan.acknowledgment,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
            }
            for (subtask in plan.subtasks) {
                when (subtask.lane) {
                    com.example.agent.TaskLane.SCREEN_AGENT -> {
                        startAgentMission(
                            goal = subtask.instruction,
                            isPcInitiated = false,
                            queueTitle = subtask.title,
                            fallbackAppName = subtask.targetApp.ifBlank { null },
                            fallbackSearchQuery = subtask.searchQuery.ifBlank { null },
                        )
                    }

                    com.example.agent.TaskLane.PC_HUB -> {
                        multitaskOrchestrator.enqueueTask(
                            title = subtask.title,
                            originalUtterance = subtask.instruction,
                            lane = com.example.agent.TaskLane.PC_HUB,
                        ) { _ ->
                            val bridge = vyomHubBridge
                            if (bridge == null || !bridge.isConfigured()) {
                                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, "VYOM_SECRET not configured.")
                            } else if (!bridge.isPcOnline()) {
                                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, "PC is offline.")
                            } else {
                                val direct = com.example.hub.VyomCommandRegistry.parseDirectPcAction(subtask.instruction)
                                if (direct != null) {
                                    val (ok, summary) = bridge.sendDirectPcCommand(direct.action, direct.params)
                                    com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, summary.ifBlank { direct.summary })
                                } else {
                                    val (ok, summary) = bridge.sendAgentPcCommand(
                                        "ask_vyom",
                                        org.json.JSONObject().put("prompt", subtask.instruction).toString(),
                                    )
                                    com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, summary)
                                }
                            }
                        }
                    }

                    com.example.agent.TaskLane.SYSTEM -> {
                        multitaskOrchestrator.enqueueTask(
                            title = subtask.title,
                            originalUtterance = subtask.instruction,
                            lane = com.example.agent.TaskLane.SYSTEM,
                        ) { _ ->
                            val sNow = _uiState.value.settings
                            val parsed = VoiceDeviceCommandHandler.parse(
                                rawUtterance = subtask.instruction,
                                whatsappMacroEnabled = sNow.whatsappMacroEnabled,
                                youtubeMacroEnabled = sNow.youtubeMacroEnabled,
                                genericSearchMacroEnabled = sNow.genericAppSearchMacroEnabled,
                            )
                            if (parsed != null && isSkillEnabledForCommand(parsed)) {
                                executeLocalDeviceCommand(parsed)
                                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(true, "Executed ${subtask.title}")
                            } else {
                                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, "No local handler matched '${subtask.title}'.")
                            }
                        }
                    }

                    com.example.agent.TaskLane.AI -> {
                        multitaskOrchestrator.enqueueTask(
                            title = subtask.title,
                            originalUtterance = subtask.instruction,
                            lane = com.example.agent.TaskLane.AI,
                        ) { _ ->
                            try {
                                val res = assistantRepo.streamReply(
                                    userMessage = subtask.instruction,
                                    history = emptyList(),
                                    context = currentRuntimeContext(subtask.instruction),
                                    onAttemptReset = {},
                                    onChunk = { _, _ -> },
                                )
                                val reply = res.text.trim()
                                if (reply.isNotBlank()) {
                                    speakLocalReply(reply, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                                }
                                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(true, reply.take(120).ifBlank { "Completed." })
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, e.localizedMessage ?: "AI request failed.")
                            }
                        }
                    }
                }
            }
            rearmMicIfContinuous()
        }
    }

    fun addRelationship(rawRelation: String, rawContactOrNumber: String): Boolean {
        val key = RelationshipCodec.normalizeRelationKey(rawRelation)
        val value = rawContactOrNumber.trim().take(60)
        if (key.isEmpty() || value.isEmpty()) return false
        val updated = _uiState.value.settings.relationships.toMutableMap()
        updated[key] = value
        prefs.edit().putString(KEY_RELATIONSHIPS_JSON, RelationshipCodec.encodeJson(updated)).apply()
        _uiState.update { it.copy(settings = it.settings.copy(relationships = updated)) }
        scheduleCloudProfileSync()
        return true
    }

    fun removeRelationship(rawRelation: String) {
        val key = RelationshipCodec.normalizeRelationKey(rawRelation)
        val updated = _uiState.value.settings.relationships.toMutableMap()
        if (updated.remove(key) != null) {
            prefs.edit().putString(KEY_RELATIONSHIPS_JSON, RelationshipCodec.encodeJson(updated)).apply()
            _uiState.update { it.copy(settings = it.settings.copy(relationships = updated)) }
            scheduleCloudProfileSync()
        }
    }

    fun refreshContactsPermission() {
        val granted = comms.hasContactsPermission()
        _uiState.update { it.copy(contactsPermissionGranted = granted) }
        val pendingTarget = pendingCallTargetAfterContacts
        if (granted && pendingTarget != null) {
            pendingCallTargetAfterContacts = null
            handleVoiceCallCommand(
                target = pendingTarget.first,
                typeFilter = pendingTarget.second,
                isVoicemail = false,
            )
        }
    }

    fun refreshCallPhonePermission() {
        _uiState.update { it.copy(callPhonePermissionGranted = comms.hasCallPhonePermission()) }
    }

    fun onCallPhonePermissionResult(granted: Boolean) {
        val hasPerm = granted || comms.hasCallPhonePermission()
        _uiState.update { it.copy(callPhonePermissionGranted = hasPerm) }
        val pending = pendingDirectCall ?: return
        pendingDirectCall = null
        when (comms.callNumber(pending.phoneNumber, allowDirectCall = hasPerm)) {
            CallOutcome.PLACED_DIRECT -> speakLocalReply(
                "Calling ${pending.displayLabel}.",
                resumeListeningAfter = false,
            )
            CallOutcome.OPENED_DIALER -> speakLocalReply(
                "Phone call permission wasn't granted. Opening dialer for ${pending.displayLabel}.",
                resumeListeningAfter = false,
            )
            CallOutcome.BLOCKED_EMERGENCY -> speakLocalReply(
                "For safety, VYOM cannot place emergency calls. Please use your device's regular Phone app directly.",
                resumeListeningAfter = false,
            )
            CallOutcome.FAILED -> speakLocalReply(
                "Unable to place call to ${pending.displayLabel}.",
                resumeListeningAfter = false,
            )
        }
    }

    fun updatePendingDraftBody(body: String) {
        val current = _uiState.value.pendingMessageDraft ?: return
        _uiState.update { it.copy(pendingMessageDraft = current.copy(body = body.take(1000))) }
    }

    fun dismissPendingMessageDraft() {
        _uiState.update { it.copy(pendingMessageDraft = null) }
    }

    fun sendPendingDraftViaSms(): Boolean {
        val draft = _uiState.value.pendingMessageDraft ?: return false
        val ok = comms.openSmsComposer(draft.recipientNumber, draft.body)
        _uiState.update { it.copy(pendingMessageDraft = null) }
        speakLocalReply(
            if (ok) "Opening Messages to send to ${draft.recipientName}." else "Unable to open your messaging app.",
            resumeListeningAfter = false,
        )
        return ok
    }

    fun sendPendingDraftViaWhatsApp(): Boolean {
        val draft = _uiState.value.pendingMessageDraft ?: return false
        val ok = comms.openWhatsAppComposer(draft.recipientNumber, draft.body)
        _uiState.update { it.copy(pendingMessageDraft = null) }
        speakLocalReply(
            if (ok) "Opening WhatsApp for ${draft.recipientName}." else "Unable to open WhatsApp or SMS composer.",
            resumeListeningAfter = false,
        )
        return ok
    }

    fun addShoppingItems(items: List<String>) {
        val cleanNew = items.map { it.trim().take(60) }.filter { it.isNotEmpty() }
        if (cleanNew.isEmpty()) return
        val merged = (_uiState.value.shoppingList + cleanNew).distinctBy { it.lowercase(Locale.US) }.take(50)
        saveShoppingList(merged)
        _uiState.update { it.copy(shoppingList = merged) }
        syncCloudAsync { repo ->
            cleanNew.forEach { item ->
                repo.upsertShoppingItem("shop_${item.lowercase(Locale.US).hashCode().toUInt()}", item)
            }
        }
    }

    fun clearShoppingList() {
        saveShoppingList(emptyList())
        _uiState.update { it.copy(shoppingList = emptyList()) }
    }

    fun onDriveDocumentPicked(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val mime = resolver.getType(uri).orEmpty()
        if (mime.startsWith("image/")) {
            analyzePhoto(uri, "Summarize and read any key information in this Drive image.")
            return
        }
        val snippet = try {
            resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(3500) }.orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (snippet.isNotBlank() && !_uiState.value.isEffectivelyOffline) {
            sendQueryToAi(
                transcriptDisplay = "[Drive File] Summarize selected document",
                aiPrompt = "Summarize the key points from this Google Drive file excerpt:\n\n\"\"\"\n$snippet\n\"\"\"",
            )
        } else {
            val label = uri.lastPathSegment ?: "document"
            speakLocalReply(
                if (snippet.isNotBlank()) "Loaded $label from Drive (${snippet.take(160)}...)"
                else "Selected Drive file: $label.",
                resumeListeningAfter = false,
            )
        }
    }

    fun requestScreenAwarenessAnalysis(instruction: String = "Summarize what is on my screen clearly and concisely.") {
        val clean = instruction.trim().ifEmpty {
            "Summarize what is on my screen clearly and concisely."
        }
        val frame = ScreenShareBus.snapshotFrame()
        if (frame != null) {
            analyzeCapturedScreenWithPrompt(clean)
        } else {
            pendingScreenPrompt = clean
            _uiState.update { it.copy(requestScreenShareEventId = it.requestScreenShareEventId + 1) }
            speakLocalReply(
                "Tap Start now on the screen capture prompt so I can read your screen.",
                resumeListeningAfter = false,
            )
        }
    }

    fun analyzeCapturedScreenWithPrompt(instruction: String) {
        val bitmap = ScreenShareBus.snapshotFrame()
        if (bitmap == null) {
            requestScreenAwarenessAnalysis(instruction)
            return
        }
        if (!_uiState.value.settings.visionEnabled) {
            speakLocalReply("Vision and screen awareness is disabled in Core Settings.", resumeListeningAfter = false)
            return
        }
        if (_uiState.value.isEffectivelyOffline) {
            speakLocalReply("Offline mode is active, so screen analysis is paused.", resumeListeningAfter = false)
            return
        }
        if (!checkEngineReadyOrReportError(instruction)) return
        _navigateHomeEvents.tryEmit(Unit)
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        active = true
        simulating = false
        thinkingNow = true
        speakingNow = false
        lockAfterSpeech = false
        autoResumeAfterSpeech = _uiState.value.settings.autoListenAfterReply

        val prompt = "The user is asking about their current Android device screen. " +
            "Instruction: $instruction\nProvide a clear, accurate, concise answer."
        appendTranscriptLine("You: [Screen] $instruction")
        recordConsoleEntry(ConsoleEntryKind.VISION, "[Screen] $instruction")
        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.THINKING,
                activeQueryRoute = QueryRoute.COMPLEX,
                lastFailedPrompt = instruction,
                interim = "",
                assistantReply = "",
                aiError = null,
            )
        }
        startSmoothingLoop()

        aiTurnJob?.cancel()
        aiTurnJob = viewModelScope.launch {
            val useTts = canUseVoiceOutput()
            val speechBuffer = StringBuilder()
            var anyChunkSpoken = false
            if (useTts) beginVoiceStream()
            try {
                val result = assistantRepo.streamVisionReply(
                    bitmap = bitmap,
                    prompt = prompt,
                    context = currentRuntimeContext(),
                    onAttemptReset = {
                        speechBuffer.setLength(0)
                        anyChunkSpoken = false
                        if (useTts) {
                            stopAllVoiceOutput()
                            beginVoiceStream()
                        }
                        _uiState.update { it.copy(assistantReply = "") }
                    },
                    onChunk = { delta, accumulated ->
                        _uiState.update { it.copy(assistantReply = accumulated) }
                        if (useTts) {
                            speechBuffer.append(delta)
                            val ready = SpeechTextChunker.drainSpeakableChunks(speechBuffer)
                            if (ready.isNotEmpty()) {
                                transitionToSpeaking()
                                ready.forEach { sentence ->
                                    enqueueVoiceChunk(sentence, flushExisting = !anyChunkSpoken)
                                    anyChunkSpoken = true
                                }
                            }
                        }
                    },
                )
                thinkingNow = false
                val reply = result.text
                if (reply.isBlank()) {
                    if (useTts) completeVoiceStream()
                    handleAiFailure("Screen analysis returned an empty response.", instruction)
                    return@launch
                }
                val cleanReply = SpeechTextChunker.cleanForSpeech(reply)
                _uiState.update {
                    it.copy(
                        activeQueryRoute = result.route,
                        lastGroundingSources = result.sources,
                        lastRouteBadge = result.routeBadge,
                        lastModelUsed = result.modelName,
                        lastFailedPrompt = null,
                    )
                }
                appendTranscriptLine("VYOM: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = result.routeBadge,
                    modelName = result.modelName,
                    sourcesCount = result.sources.size,
                )
                if (useTts) {
                    val tail = SpeechTextChunker.flushRemaining(speechBuffer)
                    if (tail != null) {
                        transitionToSpeaking()
                        enqueueVoiceChunk(tail, flushExisting = !anyChunkSpoken)
                    }
                    completeVoiceStream()
                } else {
                    finishTurnWithoutTts()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleAiFailure(e.localizedMessage ?: "Unable to analyze the screen right now.", instruction)
            }
        }
    }

    private fun syncMotionDriver() {
        val s = _uiState.value.settings
        motionDriver.updateConfig(
            MotionGestureConfig(
                flipStandbyEnabled = s.motionFlipStandbyEnabled,
                shakeWakeEnabled = s.motionShakeWakeEnabled,
                uprightDockEnabled = s.motionUprightDockEnabled,
                sensitivity = s.motionSensitivity,
            ),
        )
    }

    private fun handleMotionGesture(event: MotionGestureEvent) {
        when (event) {
            MotionGestureEvent.FLIP_FACE_DOWN_STANDBY -> {
                _uiState.update { it.copy(lastGestureLabel = "Flip face-down -> Standby") }
                recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Motion trigger: Flip face-down -> Standby")
                if (_uiState.value.liveState.active) {
                    if (!_uiState.value.liveState.micMuted) toggleLiveMicMute()
                    stopAllVoiceOutput()
                } else if (_uiState.value.isSessionActive) {
                    stop()
                }
            }

            MotionGestureEvent.DOUBLE_SHAKE_WAKE -> {
                _uiState.update { it.copy(lastGestureLabel = "Double-shake -> Wake listening") }
                recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Motion trigger: Double-shake -> Wake")
                onWakeWordTriggered()
            }

            MotionGestureEvent.UPRIGHT_DESK_DOCK -> {
                _uiState.update { it.copy(lastGestureLabel = "Upright stationary -> Desk Dock") }
                recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Motion trigger: Upright posture -> Desk Dock")
                openDeskDock()
            }
        }
    }

    private fun startProactiveContextScheduler() {
        proactiveSchedulerJob?.cancel()
        proactiveSchedulerJob = viewModelScope.launch {
            while (isActive && _uiState.value.settings.proactiveContextEnabled) {
                delay(20 * 60 * 1000L)
                if (_uiState.value.settings.proactiveContextEnabled) {
                    triggerProactivePrefetchNow()
                }
            }
        }
    }

    private fun persistProactiveSnapshot(
        weather: com.example.system.WeatherSnapshot? = _uiState.value.weatherSnapshot,
        briefing: String = _uiState.value.cachedDailyBriefing,
        commuteDest: String = _uiState.value.settings.commuteDestination,
        commuteStatus: String = _uiState.value.commuteStatusSummary,
        syncMillis: Long = _uiState.value.lastProactiveSyncMillis,
    ) {
        proactiveStore.save(
            ProactiveContextSnapshot(
                weather = weather,
                cachedBriefing = briefing,
                commuteDestination = commuteDest,
                commuteStatus = commuteStatus,
                lastSyncMillis = syncMillis,
            ),
        )
    }

    fun setAutoDockOnCharge(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOCK_ON_CHARGE, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(autoDockOnCharge = enabled)) }
    }

    fun startDesktopHandoff(): Boolean {
        val started = handoffServer.start()
        _uiState.update { it.copy(handoffState = started) }
        return started.running
    }

    fun stopDesktopHandoff() {
        handoffServer.stop()
        _uiState.update { it.copy(handoffState = handoffServer.state.value) }
    }

    fun buildHandoffSnapshot(): HandoffHudSnapshot {
        val s = _uiState.value
        val activeTheme = if (s.isLockdownAlertActive) OrbThemeMode.CRIMSON_LOCKDOWN else s.settings.orbTheme
        val palette = activeTheme.toPalette()
        val (pct, charging) = adminManager.getBatteryReport()
        val weatherSummary = s.weatherSnapshot?.let { "${it.cityDisplay} ${it.temperatureC}°C · ${it.conditionText}" }.orEmpty()
        val now = System.currentTimeMillis()
        val liveTimers = s.activeTimers.filter { it.endsAtMillis > now }
        return HandoffHudSnapshot(
            status = s.status.name,
            orbThemeName = activeTheme.displayName,
            orbPrimaryHex = String.format(Locale.US, "#%06X", 0xFFFFFF and palette.primary.toArgb()),
            orbAccentHex = String.format(Locale.US, "#%06X", 0xFFFFFF and palette.accent.toArgb()),
            alertActive = s.isLockdownAlertActive,
            offlineMode = s.isEffectivelyOffline,
            busyMode = s.settings.busyModeEnabled,
            busyContext = s.settings.busyContext,
            transcript = s.transcript,
            assistantReply = s.assistantReply,
            weatherSummary = weatherSummary,
            batteryPercent = pct,
            batteryCharging = charging,
            failedUnlockCount = s.securitySnapshot.failedUnlockCount,
            noteCount = s.savedNotes.size,
            liveSessionActive = s.liveState.active,
            lockdownActive = s.isLockdownAlertActive,
            heavyRelayEnabled = s.settings.heavyReasoningRelayEnabled,
            activeRelayCount = s.handoffState.pendingRelayCount,
            activeTimers = liveTimers,
        )
    }

    fun exportHandoffSnapshotJson(): String {
        return HandoffSnapshotCodec.encodeJson(buildHandoffSnapshot())
    }

    fun importHandoffSnapshotJson(rawJson: String): Boolean {
        val decoded = HandoffSnapshotCodec.decodeThemeAndBusy(rawJson) ?: return false
        val (themeName, busyFlag, busyCtx) = decoded
        if (!themeName.isNullOrBlank()) {
            OrbThemeMode.entries.firstOrNull {
                it.displayName.equals(themeName, ignoreCase = true) || it.name.equals(themeName, ignoreCase = true)
            }?.let { setOrbTheme(it) }
        }
        if (busyFlag != null) setBusyModeEnabled(busyFlag)
        if (busyCtx != null) setBusyContext(busyCtx)
        return true
    }

    fun copyTextToClipboard(label: String, text: String): Boolean {
        return try {
            val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
            cm != null
        } catch (_: Exception) {
            false
        }
    }

    fun createCameraCaptureUri(): Uri? = capabilities.createCameraCaptureUri()

    fun refreshNotificationAccess() {
        val granted = NotificationFeedStore.isListenerEnabled(getApplication())
        _uiState.update { it.copy(notificationAccessEnabled = granted) }
    }

    fun buildNotificationAccessIntent(): Intent = NotificationFeedStore.buildListenerSettingsIntent()

    fun clearNotificationsFeed() {
        NotificationFeedStore.clear()
    }

    fun readNotificationsCatchUp() {
        _navigateHomeEvents.tryEmit(Unit)
        speakLocalReply(buildNotificationCatchUpText(), resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
    }

    fun refreshWeather(cityOverride: String? = null, speakResult: Boolean = false) {
        if (_uiState.value.isEffectivelyOffline) {
            val cached = _uiState.value.weatherSnapshot
            val msg = if (cached != null) {
                "Offline mode active. Last cached weather: ${cached.toSpokenSummary()}"
            } else {
                "Offline mode active. Live weather requires a network connection."
            }
            _uiState.update { it.copy(weatherLoading = false, weatherError = if (cached == null) msg else null) }
            if (speakResult) speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }
        val targetCity = (cityOverride ?: _uiState.value.settings.userCity).trim()
        if (targetCity.isEmpty()) {
            val msg = "Set your city in Persona & Memory first, or ask for weather in a specific city."
            _uiState.update { it.copy(weatherError = msg, weatherLoading = false) }
            if (speakResult) speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(weatherLoading = true, weatherError = null) }
            val result = WeatherNavigationClient.fetchWeather(targetCity)
            result.fold(
                onSuccess = { snap ->
                    val now = System.currentTimeMillis()
                    val commuteStatus = ProactiveCommuteHelper.buildCommuteStatus(
                        destination = _uiState.value.settings.commuteDestination,
                        weather = snap,
                    )
                    _uiState.update {
                        it.copy(
                            weatherSnapshot = snap,
                            weatherLoading = false,
                            weatherError = null,
                            lastProactiveSyncMillis = now,
                            commuteStatusSummary = commuteStatus,
                        )
                    }
                    val freshBriefing = buildDailyBriefingText(includeCacheBypass = true)
                    _uiState.update { it.copy(cachedDailyBriefing = freshBriefing) }
                    persistProactiveSnapshot(
                        weather = snap,
                        briefing = freshBriefing,
                        commuteStatus = commuteStatus,
                        syncMillis = now,
                    )
                    if (_uiState.value.liveState.active && speakResult) {
                        appendLiveMessage(
                            sender = LiveMessageSender.JARVIS,
                            text = snap.toSpokenSummary(),
                            card = LiveVisualCard.WeatherCard(
                                city = snap.cityDisplay,
                                temperatureC = snap.temperatureC,
                                condition = snap.conditionText,
                                highC = snap.highC,
                                lowC = snap.lowC,
                                windKmh = snap.windKmh,
                            ),
                        )
                    }
                    if (speakResult) {
                        speakLocalReply(
                            snap.toSpokenSummary(),
                            resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                            skipLiveAppend = _uiState.value.liveState.active,
                        )
                    }
                },
                onFailure = { err ->
                    val errMsg = err.localizedMessage ?: "Unable to fetch live weather for $targetCity."
                    _uiState.update { it.copy(weatherLoading = false, weatherError = errMsg) }
                    if (speakResult) {
                        speakLocalReply(errMsg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                    }
                },
            )
        }
    }

    fun openMapsNavigation(destination: String): Boolean {
        return WeatherNavigationClient.launchMapsNavigation(getApplication(), destination)
    }

    fun addRoutine(
        title: String,
        triggerPhrase: String,
        actions: List<RoutineAction>,
        webhookConfig: WebhookConfig? = null,
    ): JarvisRoutine? {
        val cleanTitle = title.trim().take(60)
        val cleanTrigger = triggerPhrase.trim().take(60)
        if (cleanTitle.isEmpty() || cleanTrigger.isEmpty() || actions.isEmpty()) return null
        val created = JarvisRoutine(
            id = "routine_${System.currentTimeMillis()}",
            title = cleanTitle,
            triggerPhrase = cleanTrigger,
            actions = actions.take(8),
            enabled = true,
            webhookConfig = webhookConfig,
        )
        val updated = (_uiState.value.routines + created).take(25)
        saveRoutines(updated)
        _uiState.update { it.copy(routines = updated) }
        syncCloudAsync { it.upsertRoutine(created) }
        return created
    }

    fun toggleRoutineEnabled(routineId: String, enabled: Boolean) {
        val updated = _uiState.value.routines.map {
            if (it.id == routineId) it.copy(enabled = enabled) else it
        }
        saveRoutines(updated)
        _uiState.update { it.copy(routines = updated) }
        updated.firstOrNull { it.id == routineId }?.let { routine ->
            syncCloudAsync { it.upsertRoutine(routine) }
        }
    }

    fun deleteRoutine(routineId: String) {
        val updated = _uiState.value.routines.filterNot { it.id == routineId }
        saveRoutines(updated)
        _uiState.update { it.copy(routines = updated) }
        syncCloudAsync { it.deleteRoutine(routineId) }
    }

    fun runRoutineById(routineId: String) {
        val routine = _uiState.value.routines.firstOrNull { it.id == routineId } ?: return
        _navigateHomeEvents.tryEmit(Unit)
        executeRoutine(routine)
    }

    fun setUserName(name: String) {
        val clean = name.trim().take(40)
        prefs.edit().putString(KEY_USER_NAME, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(userName = clean)) }
        scheduleCloudProfileSync()
    }

    fun setUserCity(city: String) {
        val clean = city.trim().take(60)
        prefs.edit().putString(KEY_USER_CITY, clean).apply()
        _uiState.update { it.copy(settings = it.settings.copy(userCity = clean)) }
        scheduleCloudProfileSync()
        if (clean.isNotEmpty() && _uiState.value.settings.weatherEnabled) {
            refreshWeather(clean, speakResult = false)
        }
    }

    fun setAssistantTone(tone: AssistantTone) {
        prefs.edit().putString(KEY_ASSISTANT_TONE, tone.name).apply()
        _uiState.update { it.copy(settings = it.settings.copy(assistantTone = tone)) }
        scheduleCloudProfileSync()
    }

    fun addMemoryNote(rawNote: String): Boolean {
        val clean = rawNote.trim().replace("\n", " ")
        if (clean.isEmpty()) return false
        val updated = (_uiState.value.savedNotes + clean).takeLast(MAX_NOTES)
        saveNotes(updated)
        _uiState.update { it.copy(savedNotes = updated) }
        syncCloudAsync { it.upsertMemory("note_${clean.lowercase(Locale.US).hashCode().toUInt()}", clean) }
        vyomHubBridge?.takeIf { it.isConfigured() }?.saveSharedMemory(clean)
        return true
    }

    fun removeMemoryNote(index: Int) {
        val current = _uiState.value.savedNotes
        if (index !in current.indices) return
        val removed = current[index]
        val updated = current.toMutableList().apply { removeAt(index) }
        saveNotes(updated)
        _uiState.update { it.copy(savedNotes = updated) }
        syncCloudAsync { it.deleteMemoryByContent(removed) }
    }

    fun clearMemoryNotes() {
        saveNotes(emptyList())
        _uiState.update { it.copy(savedNotes = emptyList()) }
        syncCloudAsync { it.clearUserCollection("memories") }
    }

    fun addTask(rawTitle: String): JarvisTask? {
        val clean = rawTitle.trim().replace("\n", " ").take(120)
        if (clean.isEmpty()) return null
        val created = JarvisTask(
            id = "task_${System.currentTimeMillis()}_${_uiState.value.tasks.size}",
            title = clean,
        )
        val updated = (_uiState.value.tasks + created).takeLast(MAX_TASKS)
        saveTasks(updated)
        _uiState.update { it.copy(tasks = updated) }
        syncCloudAsync { it.upsertTask(created) }
        return created
    }

    fun toggleTaskDone(taskId: String) {
        val updated = _uiState.value.tasks.map { task ->
            if (task.id == taskId) task.copy(completed = !task.completed) else task
        }
        saveTasks(updated)
        updated.firstOrNull { it.id == taskId }?.let { task ->
            syncCloudAsync { it.upsertTask(task) }
        }
        _uiState.update { current ->
            val nextMsgs = current.liveMessages.map { msg ->
                val card = msg.card
                if (card is LiveVisualCard.TaskCard && card.taskId == taskId) {
                    val toggled = updated.firstOrNull { it.id == taskId }?.completed ?: !card.completed
                    msg.copy(card = card.copy(completed = toggled))
                } else {
                    msg
                }
            }
            current.copy(tasks = updated, liveMessages = nextMsgs)
        }
    }

    fun removeTask(taskId: String) {
        val updated = _uiState.value.tasks.filterNot { it.id == taskId }
        saveTasks(updated)
        _uiState.update { it.copy(tasks = updated) }
        syncCloudAsync { it.deleteTask(taskId) }
    }

    fun clearTasks() {
        saveTasks(emptyList())
        _uiState.update { it.copy(tasks = emptyList()) }
        syncCloudAsync { it.clearUserCollection("tasks") }
    }

    fun openCalendarEvent(title: String, startMillis: Long? = null): Boolean {
        return LiveIntegrations.openCalendarInsertEvent(
            context = getApplication(),
            title = title,
            startMillis = startMillis,
        )
    }

    fun enterLiveMode() {
        val app = getApplication<Application>()
        val current = _uiState.value
        val pausedList = mutableListOf<String>()

        if (!current.liveState.active) {
            if (current.settings.continueLastChatOnOpen && conversationHistory.isEmpty()) {
                restorePersistedChatSession()
            }
            if (!current.settings.continueLastChatOnOpen || current.activeConsoleBranchId == null) {
                prepareNewConsoleBranch()
            }
            pausedWakeWordForLive = false

            pausedHandoffForLive = current.handoffState.running
            if (pausedHandoffForLive) {
                handoffServer.stop()
                _uiState.update { it.copy(handoffState = handoffServer.state.value) }
                pausedList.add("Desktop Handoff")
            }
        }

        _uiState.update { st ->
            st.copy(
                liveState = st.liveState.copy(
                    active = true,
                    paused = false,
                    heavyToolsPaused = pausedList.isNotEmpty() || st.liveState.heavyToolsPaused,
                    pausedToolNames = if (pausedList.isNotEmpty()) pausedList else st.liveState.pausedToolNames,
                    noticeMessage = if (pausedList.isNotEmpty()) {
                        "Paused ${pausedList.joinToString(" & ")} for smooth live voice."
                    } else {
                        null
                    },
                ),
            )
        }
        _navigateLiveEvents.tryEmit(Unit)
        playHudSound(HudSoundCue.WAKE_CHIME)

        val overlayGranted = try {
            Settings.canDrawOverlays(app)
        } catch (_: Exception) {
            false
        }
        LiveSessionController.setOverlaySettings(currentLiveOverlaySettings())
        LiveSessionController.startSession(
            hasOverlayPermission = overlayGranted,
            isWhisperMode = _uiState.value.isWhisperModeActive,
        )
        if (hasRecordAudioPermission()) {
            LiveVoiceForegroundService.start(app, fromAssist = false)
            if (!_uiState.value.liveState.micMuted) {
                startListeningWithPermissionGranted()
            }
        }
    }

    fun exitLiveMode() {
        val app = getApplication<Application>()
        forceStopAllMicCapture(reason = "Live session ended", stopLiveService = true)
        latestCameraFrame = null
        ScreenShareForegroundService.stop(app)

        val shouldRestoreWake = pausedWakeWordForLive && _uiState.value.settings.wakeWordEnabled && hasRecordAudioPermission()
        val shouldRestoreHandoff = pausedHandoffForLive
        pausedWakeWordForLive = false
        pausedHandoffForLive = false

        _uiState.update { st ->
            st.copy(
                liveState = st.liveState.copy(
                    active = false,
                    paused = false,
                    cameraSharing = false,
                    screenSharing = false,
                    pendingAttachment = null,
                    heavyToolsPaused = false,
                    pausedToolNames = emptyList(),
                    noticeMessage = null,
                ),
            )
        }

        if (shouldRestoreHandoff) {
            startDesktopHandoff()
        }
    }

    /**
     * One-tap unified switch from Live Voice Mode back to Home/Text Chat preserving the exact
     * same activeChatSession.sessionId, activeConsoleBranchId, and liveMessages history.
     */
    fun switchFromLiveVoiceToText() {
        if (_uiState.value.liveState.active) {
            exitLiveMode()
        } else {
            forceStopAllMicCapture(reason = "Switched to text", stopLiveService = true)
        }
        _navigateHomeEvents.tryEmit(Unit)
    }

    /**
     * One-tap unified switch from Home/Console Text Chat into Live Voice Mode preserving the exact
     * activeChatSession.sessionId, activeConsoleBranchId, and message timeline.
     */
    fun switchFromTextToLiveVoice() {
        enterLiveMode()
    }

    fun toggleLiveMicMute() {
        val nextMuted = !_uiState.value.liveState.micMuted
        _uiState.update { it.copy(liveState = it.liveState.copy(micMuted = nextMuted)) }
        if (nextMuted) {
            // Immediately flip hard mic gate FIRST so no stale TTS/onError/onResults callbacks can re-enable mic.
            LiveSessionController.setMicSessionActive(false)
            autoResumeAfterSpeech = false
            cancelFollowUpNavTimer()
            restartJob?.cancel()
            restartJob = null
            mainHandler.removeCallbacksAndMessages(null)
            stopSpeechRecognizer()
            stopAudioRecordCapture()
            liveInterpreterEngine.stopListeningOnly()
            LiveSessionController.transitionTo(LiveSessionPhase.MUTED, "Mic muted")
            if (!speakingNow && !thinkingNow) {
                active = false
                WakeWordBus.isActiveListeningInApp = false
                targetLevel = 0f
                smoothedLevel = 0f
                _liveAudioLevel.value = 0f
                _uiState.update { it.copy(isListening = false, status = VoiceEngineStatus.IDLE, interim = "") }
            }
        } else if (_uiState.value.liveState.active && !_uiState.value.liveState.paused && !speakingNow && !thinkingNow) {
            if (hasRecordAudioPermission()) startListeningWithPermissionGranted()
        }
    }

    fun toggleLivePause() {
        val nextPaused = !_uiState.value.liveState.paused
        _uiState.update { it.copy(liveState = it.liveState.copy(paused = nextPaused)) }
        if (nextPaused) {
            LiveSessionController.setMicSessionActive(false)
            autoResumeAfterSpeech = false
            cancelFollowUpNavTimer()
            aiTurnJob?.cancel()
            aiTurnJob = null
            restartJob?.cancel()
            restartJob = null
            mainHandler.removeCallbacksAndMessages(null)
            stopAllVoiceOutput()
            stopSpeechRecognizer()
            stopAudioRecordCapture()
            liveInterpreterEngine.stopListeningOnly()
            speakingNow = false
            thinkingNow = false
            active = false
            WakeWordBus.isActiveListeningInApp = false
            targetLevel = 0f
            smoothedLevel = 0f
            _liveAudioLevel.value = 0f
            _uiState.update { it.copy(isListening = false, status = VoiceEngineStatus.IDLE, interim = "") }
            LiveSessionController.transitionTo(LiveSessionPhase.MUTED, "Live paused")
        } else if (_uiState.value.liveState.active && !_uiState.value.liveState.micMuted) {
            if (hasRecordAudioPermission()) startListeningWithPermissionGranted()
        }
    }

    fun bargeInLiveTurn() {
        if (!_uiState.value.liveState.active) {
            interruptToListen()
            return
        }
        activeLiveStreamingMsgId?.let { id ->
            val currentText = _uiState.value.liveMessages.firstOrNull { it.id == id }?.text.orEmpty()
            finalizeStreamingLiveMessage(id, currentText.ifBlank { "(Interrupted)" })
        }
        activeLiveStreamingMsgId = null
        aiTurnJob?.cancel()
        aiTurnJob = null
        stopAllVoiceOutput()
        speakingNow = false
        thinkingNow = false
        simulating = false
        active = false
        if (!_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused && hasRecordAudioPermission()) {
            startListeningWithPermissionGranted()
        } else {
            _uiState.update { it.copy(isListening = false, status = VoiceEngineStatus.IDLE, interim = "") }
        }
    }

    fun setLiveCameraSharing(enabled: Boolean) {
        if (!enabled) latestCameraFrame = null
        _uiState.update { it.copy(liveState = it.liveState.copy(cameraSharing = enabled)) }
    }

    fun flipLiveCamera() {
        _uiState.update { st ->
            st.copy(liveState = st.liveState.copy(useFrontCamera = !st.liveState.useFrontCamera))
        }
    }

    fun updateLatestCameraFrame(bitmap: Bitmap) {
        latestCameraFrame = bitmap
    }

    fun clearLiveNotice() {
        _uiState.update { it.copy(liveState = it.liveState.copy(noticeMessage = null)) }
    }

    fun setLiveNotice(message: String) {
        _uiState.update { it.copy(liveState = it.liveState.copy(noticeMessage = message)) }
    }

    fun clearPendingAttachment() {
        _uiState.update { it.copy(liveState = it.liveState.copy(pendingAttachment = null)) }
    }

    fun attachMediaUri(uri: Uri) {
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                LiveMediaResolver.resolveDocumentOrImage(getApplication(), uri, capabilities)
            }
            resolved.fold(
                onSuccess = { attachment ->
                    _uiState.update {
                        it.copy(
                            liveState = it.liveState.copy(
                                pendingAttachment = attachment,
                                noticeMessage = "Attached ${attachment.label}. Ask a question or press Send.",
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    setLiveNotice(err.localizedMessage ?: "Unable to read the selected file.")
                },
            )
        }
    }

    fun attachYouTubeUrl(url: String) {
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                LiveMediaResolver.resolveYouTubeLink(url)
            }
            resolved.fold(
                onSuccess = { yt ->
                    _uiState.update {
                        it.copy(
                            liveState = it.liveState.copy(
                                pendingAttachment = yt,
                                noticeMessage = "Attached YouTube: ${yt.title}.",
                            ),
                        )
                    }
                },
                onFailure = { err ->
                    setLiveNotice(err.localizedMessage ?: "Invalid YouTube link.")
                },
            )
        }
    }

    fun analyzeLiveFrameNow(kind: MediaKind) {
        val frame = when (kind) {
            MediaKind.SCREEN -> ScreenShareBus.snapshotFrame()
            else -> latestCameraFrame
        }
        if (frame == null) {
            setLiveNotice(
                if (kind == MediaKind.SCREEN) {
                    "No screen frame captured yet. Try again in a moment."
                } else {
                    "Camera feed is warming up. Try again in a moment."
                },
            )
            return
        }
        val label = if (kind == MediaKind.SCREEN) "Screen snapshot" else "Live camera view"
        val prompt = if (kind == MediaKind.SCREEN) {
            "Look at my current Android screen and give me concise, helpful assistance."
        } else {
            "Describe what you see in front of the camera right now concisely and helpfully."
        }
        sendLiveMultimodalTurn(
            displayText = prompt,
            aiPrompt = prompt,
            viaVoice = false,
            attachedBitmap = frame,
            fileBytes = null,
            fileMimeType = null,
            userCard = LiveVisualCard.PhotoCard(label = label, preview = frame),
        )
    }

    fun sendLiveTypedOrVoiceQuery(rawText: String, viaVoice: Boolean) {
        val pending = _uiState.value.liveState.pendingAttachment
        val clean = rawText.trim()
        if (clean.isEmpty() && pending == null) return

        if (pending != null) {
            _uiState.update { it.copy(liveState = it.liveState.copy(pendingAttachment = null)) }
            val prompt = clean.ifEmpty {
                when (pending) {
                    is LiveMediaAttachment.ImageAttachment -> "Describe this image clearly and concisely."
                    is LiveMediaAttachment.FileAttachment -> "Summarize the key points from ${pending.label}."
                    is LiveMediaAttachment.YouTubeAttachment -> "Let's discuss this YouTube video: ${pending.title} by ${pending.author}."
                }
            }
            when (pending) {
                is LiveMediaAttachment.ImageAttachment -> sendLiveMultimodalTurn(
                    displayText = prompt,
                    aiPrompt = prompt,
                    viaVoice = viaVoice,
                    attachedBitmap = pending.bitmap,
                    fileBytes = null,
                    fileMimeType = null,
                    userCard = LiveVisualCard.PhotoCard(label = pending.label, preview = pending.bitmap),
                )

                is LiveMediaAttachment.FileAttachment -> {
                    val mergedPrompt = if (!pending.textPreview.isNullOrBlank()) {
                        "File '${pending.label}' (${pending.mimeType}) excerpt:\n\"\"\"\n${pending.textPreview}\n\"\"\"\n\nUser request: $prompt"
                    } else {
                        "Analyze attached file '${pending.label}' (${pending.mimeType}). User request: $prompt"
                    }
                    sendLiveMultimodalTurn(
                        displayText = prompt,
                        aiPrompt = mergedPrompt,
                        viaVoice = viaVoice,
                        attachedBitmap = null,
                        fileBytes = pending.inlineBytes,
                        fileMimeType = pending.mimeType.takeIf { pending.inlineBytes != null },
                        userCard = LiveVisualCard.MediaCard(
                            title = pending.label,
                            subtitle = pending.mimeType,
                            kind = MediaKind.FILE,
                        ),
                    )
                }

                is LiveMediaAttachment.YouTubeAttachment -> {
                    val ytPrompt = "YouTube video attached: '${pending.title}' by ${pending.author} (${pending.url}). " +
                        "Note: you only have the video metadata (title, author, URL) unless the user shares details. " +
                        "Respond concisely to: $prompt"
                    sendLiveMultimodalTurn(
                        displayText = prompt,
                        aiPrompt = ytPrompt,
                        viaVoice = viaVoice,
                        attachedBitmap = null,
                        fileBytes = null,
                        fileMimeType = null,
                        userCard = LiveVisualCard.MediaCard(
                            title = pending.title,
                            subtitle = pending.author,
                            kind = MediaKind.YOUTUBE,
                            url = pending.url,
                        ),
                    )
                }
            }
            return
        }

        // If camera is live and user asks a visual question without manually tapping Analyze
        val visualHint = clean.lowercase()
        val liveCam = _uiState.value.liveState.cameraSharing
        val liveScreen = _uiState.value.liveState.screenSharing
        val asksAboutView = listOf("what do you see", "look at", "this camera", "in front of me", "read this", "what's this", "whats this", "my screen", "on screen").any { it in visualHint }
        val activeFrame = when {
            asksAboutView && liveScreen -> ScreenShareBus.snapshotFrame()
            asksAboutView && liveCam -> latestCameraFrame
            else -> null
        }
        if (activeFrame != null) {
            val label = if (liveScreen && "screen" in visualHint) "Screen context" else "Camera context"
            sendLiveMultimodalTurn(
                displayText = clean,
                aiPrompt = clean,
                viaVoice = viaVoice,
                attachedBitmap = activeFrame,
                fileBytes = null,
                fileMimeType = null,
                userCard = LiveVisualCard.PhotoCard(label = label, preview = activeFrame),
            )
            return
        }

        lastTurnWasVoice = viaVoice
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        handleUserUtterance(clean)
    }

    fun runDailyBriefing() {
        _navigateHomeEvents.tryEmit(Unit)
        speakLocalReply(
            buildDailyBriefingText(),
            resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
        )
    }

    fun analyzePhoto(uri: Uri, customPrompt: String = "") {
        if (!_uiState.value.settings.visionEnabled) {
            speakLocalReply("Vision analysis is currently disabled in Core Settings.", resumeListeningAfter = false)
            return
        }
        if (_uiState.value.isEffectivelyOffline) {
            speakLocalReply(
                "Offline mode is active, so cloud photo analysis is paused until you reconnect.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        _navigateHomeEvents.tryEmit(Unit)
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()

        val prompt = customPrompt.trim().ifEmpty {
            "Describe what you see in this image clearly and concisely, noting any important details or text."
        }
        active = true
        simulating = false
        thinkingNow = true
        speakingNow = false
        lockAfterSpeech = false
        autoResumeAfterSpeech = _uiState.value.settings.autoListenAfterReply
        WakeWordBus.isActiveListeningInApp = true

        appendTranscriptLine("You: [Photo] $prompt")
        recordConsoleEntry(ConsoleEntryKind.VISION, prompt)
        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.THINKING,
                interim = "",
                assistantReply = "",
                aiError = null,
            )
        }
        startSmoothingLoop()

        aiTurnJob?.cancel()
        aiTurnJob = viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                capabilities.loadScaledBitmap(uri, maxDim = 1280)
            }
            if (bitmap == null) {
                handleAiFailure("Unable to decode the selected image.")
                return@launch
            }

            _uiState.update {
                it.copy(
                    activeQueryRoute = QueryRoute.COMPLEX,
                    lastGroundingSources = emptyList(),
                    lastFailedPrompt = prompt,
                    aiError = null,
                )
            }
            val useTts = canUseVoiceOutput()
            val speechBuffer = StringBuilder()
            var anyChunkSpoken = false
            if (useTts) beginVoiceStream()

            try {
                val result = assistantRepo.streamVisionReply(
                    bitmap = bitmap,
                    prompt = prompt,
                    context = currentRuntimeContext(),
                    onAttemptReset = {
                        speechBuffer.setLength(0)
                        anyChunkSpoken = false
                        if (useTts) {
                            stopAllVoiceOutput()
                            beginVoiceStream()
                        }
                        _uiState.update { it.copy(assistantReply = "") }
                    },
                    onChunk = { delta, accumulated ->
                        _uiState.update { it.copy(assistantReply = accumulated) }
                        if (useTts) {
                            speechBuffer.append(delta)
                            val readyChunks = SpeechTextChunker.drainSpeakableChunks(speechBuffer)
                            if (readyChunks.isNotEmpty()) {
                                transitionToSpeaking()
                                readyChunks.forEach { sentence ->
                                    enqueueVoiceChunk(sentence, flushExisting = !anyChunkSpoken)
                                    anyChunkSpoken = true
                                }
                            }
                        }
                    },
                )
                val reply = result.text

                thinkingNow = false
                if (reply.isBlank()) {
                    if (useTts) completeVoiceStream()
                    handleAiFailure("Vision analysis returned an empty response.", prompt)
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        activeQueryRoute = result.route,
                        lastGroundingSources = result.sources,
                        lastRouteBadge = result.routeBadge,
                        lastModelUsed = result.modelName,
                        lastFailedPrompt = null,
                    )
                }
                appendHistoryWithRetention("[Analyzed an image] $prompt", reply)
                val cleanReply = SpeechTextChunker.cleanForSpeech(reply)
                appendTranscriptLine("VYOM: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = result.routeBadge,
                    modelName = result.modelName,
                    sourcesCount = result.sources.size,
                )

                if (useTts) {
                    val tail = SpeechTextChunker.flushRemaining(speechBuffer)
                    if (tail != null) {
                        transitionToSpeaking()
                        enqueueVoiceChunk(tail, flushExisting = !anyChunkSpoken)
                    }
                    completeVoiceStream()
                } else {
                    finishTurnWithoutTts()
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Vision analysis timed out", e)
                handleAiFailure("Vision analysis timed out. Please try again.", prompt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision analysis failed", e)
                handleAiFailure(e.localizedMessage ?: "Unable to analyze image right now.", prompt)
            }
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        // Continuous background wake-word listening is disabled; standby never holds the mic open.
        prefs.edit().putBoolean(WakeWordContract.KEY_WAKE_ENABLED, false).apply()
        _uiState.update { current ->
            current.copy(
                status = if (!current.isSessionActive) VoiceEngineStatus.IDLE else current.status,
                settings = current.settings.copy(wakeWordEnabled = false),
            )
        }
    }

    fun setWakePhrase(rawPhrase: String): Boolean {
        val sanitized = WakeWordMatcher.sanitizePhraseInput(rawPhrase)
        if (sanitized.isEmpty()) return false
        prefs.edit().putString(WakeWordContract.KEY_WAKE_PHRASE, sanitized).apply()
        _uiState.update { it.copy(settings = it.settings.copy(wakePhrase = sanitized)) }
        scheduleCloudProfileSync()
        JarvisWidgetProvider.refreshAllWidgets(getApplication())
        return true
    }

    fun resetWakePhraseToDefault() {
        setWakePhrase(WakeWordContract.DEFAULT_WAKE_PHRASE)
    }

    fun addCustomSwitchOffWord(rawPhrase: String): Boolean {
        val clean = SwitchOffWordMatcher.sanitizePhrase(rawPhrase)
        if (clean.isEmpty()) return false
        val norm = SwitchOffWordMatcher.normalize(clean)
        val current = _uiState.value.settings.customSwitchOffWords
        if (current.any { SwitchOffWordMatcher.normalize(it.phrase) == norm }) return false
        if (SwitchOffWordContract.DEFAULT_PHRASES.any { SwitchOffWordMatcher.normalize(it) == norm }) return false
        val updated = current + CustomSwitchOffWord(phrase = clean, enabled = true)
        prefs.edit().putString(
            SwitchOffWordContract.KEY_CUSTOM_SWITCH_OFF_JSON,
            SwitchOffWordMatcher.encodeCustomWords(updated),
        ).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customSwitchOffWords = updated)) }
        scheduleCloudProfileSync()
        return true
    }

    fun toggleCustomSwitchOffWord(id: String) {
        val updated = _uiState.value.settings.customSwitchOffWords.map { word ->
            if (word.id == id) word.copy(enabled = !word.enabled) else word
        }
        prefs.edit().putString(
            SwitchOffWordContract.KEY_CUSTOM_SWITCH_OFF_JSON,
            SwitchOffWordMatcher.encodeCustomWords(updated),
        ).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customSwitchOffWords = updated)) }
        scheduleCloudProfileSync()
    }

    fun deleteCustomSwitchOffWord(id: String) {
        val updated = _uiState.value.settings.customSwitchOffWords.filterNot { it.id == id }
        prefs.edit().putString(
            SwitchOffWordContract.KEY_CUSTOM_SWITCH_OFF_JSON,
            SwitchOffWordMatcher.encodeCustomWords(updated),
        ).apply()
        _uiState.update { it.copy(settings = it.settings.copy(customSwitchOffWords = updated)) }
        scheduleCloudProfileSync()
    }

    fun toggleDefaultSwitchOffWord(phrase: String) {
        val norm = SwitchOffWordMatcher.normalize(phrase)
        val currentDisabled = _uiState.value.settings.disabledDefaultSwitchOffWords.toMutableSet()
        if (currentDisabled.any { SwitchOffWordMatcher.normalize(it) == norm }) {
            currentDisabled.removeAll { SwitchOffWordMatcher.normalize(it) == norm }
        } else {
            currentDisabled.add(phrase)
        }
        prefs.edit().putStringSet(SwitchOffWordContract.KEY_DISABLED_DEFAULT_SWITCH_OFF, currentDisabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(disabledDefaultSwitchOffWords = currentDisabled)) }
        scheduleCloudProfileSync()
    }

    fun setIdleAutoOffOption(option: IdleAutoOffOption) {
        prefs.edit().putInt(SwitchOffWordContract.KEY_IDLE_AUTO_OFF_SECONDS, option.seconds).apply()
        _uiState.update { it.copy(settings = it.settings.copy(idleAutoOffSeconds = option.seconds)) }
        if (active && !thinkingNow && !speakingNow) {
            resetIdleAutoOffTimer()
        } else {
            cancelIdleAutoOffTimer()
        }
        scheduleCloudProfileSync()
    }

    fun setSpeakSwitchOffSignOff(enabled: Boolean) {
        prefs.edit().putBoolean(SwitchOffWordContract.KEY_SPEAK_SIGN_OFF, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(speakSwitchOffSignOff = enabled)) }
        scheduleCloudProfileSync()
    }

    fun matchesActiveSwitchOffWord(transcript: String): String? {
        val s = _uiState.value.settings
        return SwitchOffWordMatcher.findMatchingSwitchOffWord(
            transcript = transcript,
            disabledDefaults = s.disabledDefaultSwitchOffWords,
            customWords = s.customSwitchOffWords,
        )
    }

    fun resetIdleAutoOffTimer() {
        cancelIdleAutoOffTimer()
        val seconds = _uiState.value.settings.idleAutoOffSeconds
        if (seconds <= 0) return
        idleAutoOffJob = viewModelScope.launch {
            delay(seconds * 1000L)
            if (active && !thinkingNow && !speakingNow) {
                performSwitchOff(
                    reason = "Idle auto-switch-off (${seconds}s)",
                    speakSignOff = false,
                )
            }
        }
    }

    fun cancelIdleAutoOffTimer() {
        idleAutoOffJob?.cancel()
        idleAutoOffJob = null
    }

    private fun cancelFollowUpNavTimer() {
        followUpNavJob?.cancel()
        followUpNavJob = null
    }

    private fun startFollowUpNavWindowIfAllowed() {
        cancelFollowUpNavTimer()
        if (!_uiState.value.settings.continuousVoiceNavEnabled) return
        if (!LiveSessionController.isMicAllowed()) return
        if (_uiState.value.liveState.micMuted || _uiState.value.liveState.paused) return
        followUpNavJob = viewModelScope.launch {
            delay(CONTINUOUS_NAV_FOLLOW_UP_MS)
            if (!LiveSessionController.isMicAllowed()) return@launch
            if (!_uiState.value.liveState.active && !thinkingNow && !speakingNow && active) {
                stopMicHardwareOnly("Follow-up window ended")
            }
        }
    }

    private fun isContinuousNavCommand(cmd: LocalDeviceCommand): Boolean = when (cmd) {
        is LocalDeviceCommand.ScreenAutomation,
        LocalDeviceCommand.SkipAd,
        LocalDeviceCommand.ToggleFullscreen,
        LocalDeviceCommand.ExitFullscreen,
        LocalDeviceCommand.LikeVideo,
        LocalDeviceCommand.ToggleCaptions,
        LocalDeviceCommand.OpenComments,
        is LocalDeviceCommand.SeekRelative,
        LocalDeviceCommand.VideoPause,
        LocalDeviceCommand.VideoResume,
        LocalDeviceCommand.VideoNext,
        LocalDeviceCommand.VideoPrevious,
        LocalDeviceCommand.NextShort,
        LocalDeviceCommand.PreviousShort,
        LocalDeviceCommand.ContextualNext,
        LocalDeviceCommand.ContextualPrevious,
        LocalDeviceCommand.MediaPlayPause,
        LocalDeviceCommand.MediaNext,
        LocalDeviceCommand.MediaPrevious,
        LocalDeviceCommand.VolumeUp,
        LocalDeviceCommand.VolumeDown,
        LocalDeviceCommand.VolumeMute,
        LocalDeviceCommand.VolumeUnmute,
        -> true
        else -> false
    }

    fun performSwitchOff(
        reason: String = "Switch-off word detected",
        speakSignOff: Boolean = _uiState.value.settings.speakSwitchOffSignOff,
    ) {
        // Flip hard mic gate FIRST so nothing can restart listening during switch-off.
        LiveSessionController.setMicSessionActive(false)
        autoResumeAfterSpeech = false
        cancelIdleAutoOffTimer()
        cancelFollowUpNavTimer()
        val wasLive = _uiState.value.liveState.active
        // Immediately stop active recognition & live session and release mic hardware.
        restartJob?.cancel()
        restartJob = null
        mainHandler.removeCallbacksAndMessages(null)
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        liveInterpreterEngine.stopListeningOnly()
        AutoWakeForegroundService.forceStop(getApplication())
        if (wasLive) {
            latestCameraFrame = null
            ScreenShareForegroundService.stop(getApplication())
            LiveSessionController.endSession(reason)
            LiveVoiceForegroundService.stop(getApplication())
            _uiState.update { st ->
                st.copy(
                    liveState = st.liveState.copy(
                        active = false,
                        paused = false,
                        cameraSharing = false,
                        screenSharing = false,
                        pendingAttachment = null,
                    ),
                )
            }
        }
        // Soft power-down cue (respects Whisper Mode / Silent Mode via HudSoundEngine).
        playHudSound(HudSoundCue.ERROR_ABORT)
        recordConsoleEntry(ConsoleEntryKind.SYSTEM, reason)

        val shouldSpeak = speakSignOff &&
            _uiState.value.settings.speakSwitchOffSignOff &&
            _uiState.value.settings.ttsEnabled &&
            _uiState.value.ttsSupported

        if (shouldSpeak) {
            dismissAfterSpeech = true
            speakClosingPhraseAndStop()
        } else {
            dismissAfterSpeech = false
            forceStopAllMicCapture(reason = reason, stopLiveService = true)
            _dismissToPreviousAppEvents.tryEmit(Unit)
        }
    }

    private fun releaseAllAudioFocus() {
        try {
            val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            @Suppress("DEPRECATION")
            am?.abandonAudioFocus(null)
        } catch (_: Exception) {
            // AudioManager unavailable in some test environments.
        }
    }

    fun onAssistTriggered(followUpQuery: String = "") {
        onWakeWordTriggered(followUpQuery)
    }

    fun onWakeWordTriggered(followUpQuery: String = "") {
        _navigateHomeEvents.tryEmit(Unit)
        refreshSecuritySnapshot()
        if (_uiState.value.settings.continueLastChatOnOpen && conversationHistory.isEmpty()) {
            restorePersistedChatSession()
        }

        val trimmedQuery = followUpQuery.trim()
        if (trimmedQuery.isNotEmpty() && matchesActiveSwitchOffWord(trimmedQuery) == null && !WakeWordMatcher.isExitCommand(trimmedQuery)) {
            if (active) stop()
            submitTextQuery(trimmedQuery)
            return
        }

        val snap = _uiState.value.securitySnapshot
        if (snap.pendingIntrusionAlert && _uiState.value.settings.intrusionBriefingEnabled && snap.failedUnlockCount > 0) {
            playHudSound(HudSoundCue.LOCKDOWN_ALERT)
            adminManager.acknowledgeIntrusionAlert()
            refreshSecuritySnapshot()
            val alertText = "Security notice: ${snap.failedUnlockCount} failed unlock " +
                if (snap.failedUnlockCount == 1) "attempt was recorded." else "attempts were recorded."
            recordConsoleEntry(ConsoleEntryKind.SYSTEM, alertText)
            speakLocalReply(alertText, resumeListeningAfter = true)
            return
        }

        playHudSound(HudSoundCue.WAKE_CHIME)
        recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Power-button assistant triggered")

        if (active && !simulating && !thinkingNow && !speakingNow) {
            resetIdleAutoOffTimer()
            return
        }
        if (active && (simulating || speakingNow)) {
            interruptToListen()
            return
        }

        if (hasRecordAudioPermission()) {
            startListeningWithPermissionGranted()
        } else {
            startSimulated()
        }
    }

    fun interruptToListen() {
        aiTurnJob?.cancel()
        aiTurnJob = null
        lockAfterSpeech = false
        stopAllVoiceOutput()
        speakingNow = false
        thinkingNow = false
        simulating = false
        active = false
        if (hasRecordAudioPermission()) {
            startListeningWithPermissionGranted()
        } else {
            stop()
        }
    }

    fun startListeningWithPermissionGranted() {
        if (active && !thinkingNow && !speakingNow && !simulating) return
        aiTurnJob?.cancel()
        aiTurnJob = null
        lockAfterSpeech = false
        stopAllVoiceOutput()
        speakingNow = false
        thinkingNow = false
        active = true
        simulating = false
        LiveSessionController.setMicSessionActive(true)
        WakeWordBus.isActiveListeningInApp = true
        targetLevel = 0f
        smoothedLevel = 0f
        _liveAudioLevel.value = 0f
        _uiState.update {
            it.copy(
                status = VoiceEngineStatus.REQUESTING,
                interim = "",
                aiError = null,
                micDenied = false,
            )
        }

        val app = getApplication<Application>()

        val speechAvailable = SpeechRecognizer.isRecognitionAvailable(app)
        if (speechAvailable) {
            startSpeechRecognizer()
        } else {
            val started = startAudioRecordCapture()
            if (!started) {
                fallbackToSimulated(markMicUnavailable = true)
                return
            }
        }

        _uiState.update {
            it.copy(
                isListening = true,
                status = VoiceEngineStatus.LISTENING,
                speechSupported = speechAvailable,
            )
        }
        startSmoothingLoop()
        resetIdleAutoOffTimer()
    }

    fun onMicPermissionDenied() {
        fallbackToSimulated(markMicUnavailable = true)
    }

    fun startSimulated() {
        if (active) stop()
        active = true
        simulating = true
        speakingNow = false
        thinkingNow = false
        lockAfterSpeech = false
        WakeWordBus.isActiveListeningInApp = true
        smoothedLevel = 0f
        targetLevel = 0f
        _liveAudioLevel.value = 0f
        simStartNanos = System.nanoTime()
        simWordTimerSec = 0.0
        phraseIndex = 0
        wordIndex = 0
        _uiState.update {
            it.copy(
                isListening = true,
                status = VoiceEngineStatus.SIMULATED,
                interim = "",
                aiError = null,
            )
        }
        startSmoothingLoop()
        resetIdleAutoOffTimer()
    }

    fun submitTextQuery(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return
        if (simulating) {
            simulating = false
        }
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        lastTurnWasVoice = false
        handleUserUtterance(clean)
    }

    fun stop() {
        forceStopAllMicCapture(reason = "Stopped", stopLiveService = true)
    }

    /**
     * Centralized hard teardown guaranteed to extinguish Android's green mic privacy indicator:
     * 1. Flips atomic mic gate false FIRST
     * 2. Cancels all pending coroutines & Handler callbacks
     * 3. Cancels & destroys SpeechRecognizer on the Main Thread and nulls it out
     * 4. Stops & releases AudioRecord buffers and cancels its IO reader job
     * 5. Stops LiveVoiceForegroundService & AutoWakeForegroundService
     * 6. Stops TTS playback & abandons audio focus
     * 7. Resets UI & LiveSessionController phase immediately to IDLE
     */
    fun forceStopAllMicCapture(
        reason: String = "Mic stopped",
        stopLiveService: Boolean = true,
    ) {
        LiveSessionController.setMicSessionActive(false)
        stopMicHardwareOnly(reason)
        val app = getApplication<Application>()
        if (stopLiveService) {
            LiveSessionController.endSession(reason)
            LiveVoiceForegroundService.stop(app)
            AutoWakeForegroundService.forceStop(app)
        }
    }

    private fun stopMicHardwareOnly(reason: String = "Mic stopped") {
        LiveSessionController.setMicSessionActive(false)
        active = false
        simulating = false
        speakingNow = false
        thinkingNow = false
        lockAfterSpeech = false
        autoResumeAfterSpeech = false
        dismissAfterSpeech = false
        WakeWordBus.isActiveListeningInApp = false

        aiTurnJob?.cancel()
        aiTurnJob = null
        levelLoopJob?.cancel()
        levelLoopJob = null
        restartJob?.cancel()
        restartJob = null
        liveVoiceWatchdogJob?.cancel()
        liveVoiceWatchdogJob = null
        audioRecordJob?.cancel()
        audioRecordJob = null
        mainHandler.removeCallbacksAndMessages(null)

        cancelIdleAutoOffTimer()
        cancelFollowUpNavTimer()
        stopAllVoiceOutput()
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        liveInterpreterEngine.stopListeningOnly()
        releaseAllAudioFocus()

        targetLevel = 0f
        smoothedLevel = 0f
        _liveAudioLevel.value = 0f
        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.IDLE,
                interim = "",
            )
        }
    }

    fun clearTranscript() {
        conversationHistory.clear()
        rollingSummary.setLength(0)
        activeChatSession = ActiveChatSession()
        chatHistoryStore.clear()
        _uiState.update {
            it.copy(
                transcript = "",
                interim = "",
                lastUserCommand = "",
                lastRawVoiceCommand = "",
                lastCommandWasCorrected = false,
                lastCommandWasVoice = false,
                assistantReply = "",
                aiError = null,
                liveMessages = emptyList(),
                memoryRecalledBadge = "",
                liveState = it.liveState.copy(rollingSummaryActive = false, turnCount = 0),
            )
        }
    }

    private fun currentRuntimeContext(
        queryForRecall: String = "",
        matchedRule: StandingRule? = null,
    ): AssistantRuntimeContext {
        val state = _uiState.value
        val useMemory = state.settings.usePreviousChatsAndMemory && state.settings.episodicMemoryEnabled
        val engineLabel = when {
            state.isEffectivelyOffline -> "Offline"
            state.hasCustomApiKey && state.settings.apiEngineMode != ApiEngineMode.BUILTIN_ONLY -> "Gemini REST (Key)"
            else -> "Firebase AI Logic"
        }
        val activePreset = VoiceStyleDeliveryEngine.findPreset(state.settings.activePresetId)
            ?: VoiceStyleDeliveryEngine.defaultPreset()
        val effectiveDirective = if (state.settings.customFreeformPrompt.isNotBlank() ||
            state.settings.customAccent != "Neutral" ||
            state.settings.customEmotion != "Normal"
        ) {
            VoiceStyleDeliveryEngine.buildCustomDirective(
                accent = state.settings.customAccent,
                emotion = state.settings.customEmotion,
                intensity = state.settings.customIntensity,
                freeformPrompt = state.settings.customFreeformPrompt,
            )
        } else {
            activePreset.geminiStyleDirective
        }
        val etiquetteDirective = RespectEtiquetteEngine.buildPromptDirective(state.settings.etiquette)
        val prepared = ZioRequestPipeline.prepareRequest(
            userInput = queryForRecall,
            respectAndPersonaBlock = etiquetteDirective,
            customMasterPrompt = state.settings.customMasterPrompt,
            applyCustomPrompt = state.settings.applyCustomPromptEnabled,
            usePreviousChatsAndMemory = useMemory,
            crossChatEnabled = state.settings.crossChatMemoryEnabled,
            memories = state.episodicMemories,
            standingRules = state.standingRules,
            chatTurns = activeChatSession.turns,
            rollingSummary = rollingSummary.toString(),
            consoleBranches = state.consoleBranches,
            activeBranchId = state.activeConsoleBranchId,
            engineLabel = engineLabel,
            intentOverride = matchedRule?.let { PipelineIntent.MatchedStandingRule(rule = it) },
            whatsappMacroEnabled = state.settings.whatsappMacroEnabled,
            youtubeMacroEnabled = state.settings.youtubeMacroEnabled,
            genericSearchMacroEnabled = state.settings.genericAppSearchMacroEnabled,
        )
        val badge = if (useMemory && (prepared.recalledMemoryFacts.isNotEmpty() || prepared.rollingSummaryActive || prepared.assembledMemoryContext.isNotBlank())) {
            "MEMORY RECALLED"
        } else {
            ""
        }
        _uiState.update {
            it.copy(
                memoryRecalledBadge = badge,
                lastPipelineTrace = prepared.trace,
            )
        }
        val activeCustomPrompt = if (state.settings.applyCustomPromptEnabled) {
            CustomMasterPromptHelper.sanitize(state.settings.customMasterPrompt)
        } else {
            ""
        }
        val docBlock = DocumentStudyEngine.buildActiveContextBlock(queryForRecall)
        val hubBlock = vyomHubBridge?.takeIf { it.isConfigured() }?.buildSharedContextSnippet().orEmpty()
        val mergedMemoryBlock = buildString {
            if (prepared.assembledMemoryContext.isNotBlank()) append(prepared.assembledMemoryContext)
            if (hubBlock.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(hubBlock)
            }
            if (docBlock.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(docBlock)
            }
        }
        return AssistantRuntimeContext(
            userName = state.settings.userName,
            userCity = state.settings.userCity,
            tone = state.settings.assistantTone,
            savedNotes = state.savedNotes,
            lowLatencyMode = state.liveState.active && state.settings.lowLatencyLiveMode,
            proModeEnabled = state.settings.proModeEnabled,
            rollingSummary = rollingSummary.toString(),
            styleDirective = effectiveDirective,
            etiquetteDirective = etiquetteDirective,
            memoryContextBlock = mergedMemoryBlock,
            customMasterPrompt = activeCustomPrompt,
            activeRulesBlock = prepared.assembledRulesContext,
            generativeHudCardsEnabled = state.settings.generativeHudCardsEnabled,
        )
    }

    private fun captureEpisodicFromTurn(userText: String, replyText: String) {
        val state = _uiState.value
        if (!state.settings.usePreviousChatsAndMemory || !state.settings.episodicMemoryEnabled || !state.settings.autoLearnFactsFromChats) {
            return
        }
        if (SensitiveDataFilter.containsSensitiveSecret(userText)) return
        val current = state.episodicMemories
        val extracted = EpisodicMemoryEngine.extractFromTurn(
            userText = userText,
            replyText = replyText,
            existing = current,
        )
        if (extracted.isNotEmpty()) {
            val merged = EpisodicMemoryEngine.mergeNewMemories(current, extracted)
            episodicStore.save(merged)
            _uiState.update { it.copy(episodicMemories = merged) }
            extracted.forEach { mem -> syncCloudAsync { it.upsertEpisodicMemory(mem) } }
        }
        // Optional low-cost Gemini structured memory extraction pass when online.
        if (!state.isEffectivelyOffline && userText.length >= 16) {
            viewModelScope.launch(Dispatchers.IO) {
                val aiFacts = assistantRepo.extractStructuredMemoryFacts(userText, replyText)
                if (aiFacts.isEmpty()) return@launch
                val incoming = aiFacts.mapNotNull { (fact, vaultCat) ->
                    if (SensitiveDataFilter.containsSensitiveSecret(fact)) return@mapNotNull null
                    val cat = when (vaultCat) {
                        MemoryVaultCategory.PREFERENCE -> EpisodicCategory.PREFERENCE
                        MemoryVaultCategory.PROFILE, MemoryVaultCategory.PEOPLE -> EpisodicCategory.FACT
                        MemoryVaultCategory.PROJECT -> EpisodicCategory.CONTEXT
                        MemoryVaultCategory.NOTE -> EpisodicCategory.INTERACTION
                    }
                    val tokens = EpisodicMemoryEngine.tokenize(fact)
                    if (tokens.isEmpty()) return@mapNotNull null
                    EpisodicMemory(
                        id = java.util.UUID.randomUUID().toString(),
                        fact = fact,
                        category = cat,
                        keywords = tokens,
                        createdAtMillis = System.currentTimeMillis(),
                        importance = 2,
                        vaultCategory = vaultCat.name,
                    )
                }
                if (incoming.isEmpty()) return@launch
                val merged = MemoryContradictionEngine.upsertWithDeduplication(
                    existing = _uiState.value.episodicMemories,
                    incoming = incoming,
                )
                episodicStore.save(merged)
                _uiState.update { it.copy(episodicMemories = merged) }
                incoming.forEach { mem -> syncCloudAsync { it.upsertEpisodicMemory(mem) } }
            }
        }
    }

    private fun handleUserUtterance(rawUtterance: String) {
        val isVoice = lastTurnWasVoice
        val autoResult = if (isVoice) {
            previewAutoCorrect(rawUtterance)
        } else {
            val clean = rawUtterance.trim()
            AutoCorrectResult(original = clean, corrected = clean, changed = false)
        }
        val effectiveUtterance = autoResult.corrected.ifBlank { rawUtterance.trim() }
        val wakePhrase = _uiState.value.settings.wakePhrase
        val cleaned = WakeWordMatcher.stripWakePhrase(effectiveUtterance, wakePhrase)
            .ifBlank { effectiveUtterance }

        _uiState.update {
            it.copy(
                interim = "",
                lastUserCommand = cleaned,
                lastRawVoiceCommand = if (autoResult.changed) autoResult.original else "",
                lastCommandWasCorrected = autoResult.changed,
                lastCommandWasVoice = isVoice,
            )
        }
        val pcControlModeOn = _uiState.value.pcControlModeEnabled
        val pcModeVoiceToggle = com.example.hub.VyomCommandRegistry.parsePcControlModeToggle(cleaned)
        val isMobileOverride = pcControlModeOn &&
            pcModeVoiceToggle == null &&
            com.example.hub.VyomCommandRegistry.hasMobileOverrideSuffix(cleaned)
        val effectiveCleaned = if (isMobileOverride) {
            com.example.hub.VyomCommandRegistry.stripMobileOverrideSuffix(cleaned)
        } else {
            cleaned
        }

        // Selectively record user input to vyom-hub:
        // - If PC Control is ON and command has a mobile-override suffix -> NEVER sync to backend.
        // - If PC Control is ON and NO mobile suffix -> handled by direct PC backend dispatch below.
        // - Otherwise follow standard selective PC/memory sync policy.
        val shouldSyncThisTurn = when {
            isMobileOverride -> false
            pcModeVoiceToggle != null -> false
            pcControlModeOn -> true
            else -> vyomHubBridge?.shouldSyncToBackend(cleaned)
                ?: com.example.hub.VyomCommandRegistry.shouldSyncToBackend(cleaned)
        }
        activeTurnSyncToBackend = shouldSyncThisTurn
        if (shouldSyncThisTurn) {
            vyomHubBridge?.recordUserInput(cleaned)
        }

        if (awaitingRambleSpeech) {
            awaitingRambleSpeech = false
            processRambleText(cleaned)
            return
        }

        // Instant voice barge-in stop phrase while speaking or thinking
        if (speakingNow && LiveVoiceRecoveryPolicy.isBargeInStopPhrase(cleaned)) {
            bargeInLiveTurn()
            return
        }

        val inputKind = if (isVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT
        val matchedSwitchOff = matchesActiveSwitchOffWord(cleaned)
        if (matchedSwitchOff != null || WakeWordMatcher.isExitCommand(cleaned)) {
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            val label = matchedSwitchOff ?: cleaned
            performSwitchOff(
                reason = "Switch-off word: \"$label\"",
                speakSignOff = _uiState.value.settings.speakSwitchOffSignOff,
            )
            return
        }

        if (activeMacroRunner != null && _uiState.value.macroRunning) {
            val macroNorm = cleaned.lowercase(Locale.US).replace(Regex("""[^\w\s']"""), "").trim()
            val waitingConfirm = _uiState.value.pendingSendConfirmationPrompt != null && pendingSendConfirmAction == null
            if (waitingConfirm && macroNorm in setOf("yes", "confirm", "send", "send it", "go ahead", "do it", "ok", "okay", "proceed")) {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                confirmPendingSendAction()
                return
            }
            if (macroNorm in setOf("cancel", "stop", "abort", "halt") ||
                (waitingConfirm && macroNorm in setOf("no", "don't", "dont", "never mind", "nevermind"))
            ) {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                abortActiveMacro(speakNotice = true)
                return
            }
        }

        // Autonomous Universal Vision Agent confirmation & cancellation controls.
        val liveMission = com.example.agent.UniversalVisionAgentEngine.state.value
        if (liveMission.isRunning) {
            val agentNorm = cleaned.lowercase(Locale.US).replace(Regex("""[^\w\s']"""), "").trim()
            if (liveMission.status == com.example.agent.AgentMissionStatus.AWAITING_CONFIRMATION) {
                if (agentNorm in setOf("yes", "allow", "confirm", "proceed", "go ahead", "do it", "approve", "ok", "okay")) {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    confirmAgentHighRiskAction()
                    return
                }
                if (agentNorm in setOf("no", "deny", "reject", "cancel", "stop", "abort", "don't", "dont")) {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    rejectAgentHighRiskAction()
                    return
                }
            } else if (liveMission.status == com.example.agent.AgentMissionStatus.AWAITING_USER_INPUT) {
                if (com.example.agent.AgentSafetyGuard.isAgentCancelCommand(cleaned) ||
                    agentNorm in setOf("stop", "cancel", "abort", "halt")
                ) {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    cancelAgentMission(speakNotice = true)
                } else {
                    recordConsoleEntry(inputKind, cleaned)
                    appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = isVoice)
                    answerAgentQuestion(cleaned)
                }
                return
            }
            if (com.example.agent.AgentSafetyGuard.isAgentCancelCommand(cleaned) ||
                agentNorm in setOf("stop", "cancel", "abort", "halt")
            ) {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                cancelAgentMission(speakNotice = true)
                return
            }
        }

        if (com.example.agent.AgentSafetyGuard.isAgentCancelCommand(cleaned)) {
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            speakLocalReply(
                "No autonomous agent mission is running right now.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }

        // Voice trigger: "PC control on" / "PC control off" (always intercepted locally)
        if (pcModeVoiceToggle != null) {
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = isVoice)
            setPcControlMode(enabled = pcModeVoiceToggle, speakNotice = true)
            return
        }

        // When PC Control Mode is ON:
        // - Commands WITH a mobile suffix ("on mobile", "in mobile", "on phone", "in phone", "on my phone",
        //   "on android", "locally", "here") strip the suffix and stay strictly on MOBILE (never sent to backend).
        // - Commands WITHOUT a mobile suffix go straight to the PC backend (direct PC action first, else ask_vyom).
        // Safety rule: ALWAYS ask to verify ("Can I send?") before sending any message or email.
        val activeUtterance = if (isMobileOverride) effectiveCleaned else cleaned

        if (pendingSendConfirmAction != null) {
            val confirmNorm = cleaned.lowercase(Locale.US).replace(Regex("""[^\w\s']"""), "").trim()
            when (confirmNorm) {
                "yes", "confirm", "send", "send it", "go ahead", "do it", "ok", "okay", "proceed", "yes send", "yes please" -> {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    confirmPendingSendAction()
                    return
                }
                "no", "cancel", "stop", "don't", "dont", "abort", "never mind", "nevermind" -> {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    dismissPendingSendConfirmation(speakNotice = true)
                    return
                }
                else -> {
                    pendingSendConfirmAction = null
                    _uiState.update { it.copy(pendingSendConfirmationPrompt = null) }
                }
            }
        }

        if (com.example.agent.AgentSafetyGuard.isOutboundMessageOrEmailCommand(activeUtterance)) {
            val verifyPrompt = com.example.agent.AgentSafetyGuard.buildSendVerificationPrompt(activeUtterance)
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = isVoice)
            pendingSendConfirmAction = {
                if (pcControlModeOn && !isMobileOverride) {
                    dispatchDirectToPcControlBackend(
                        rawUtterance = cleaned,
                        isVoice = isVoice,
                        inputKind = inputKind,
                    )
                } else {
                    dispatchViaApiRouter(
                        rawUtterance = activeUtterance,
                        isVoice = isVoice,
                        inputKind = inputKind,
                        forceMobileLocal = isMobileOverride,
                        skipSendConfirm = true,
                    )
                }
            }
            _uiState.update {
                it.copy(
                    pendingSendConfirmationPrompt = verifyPrompt,
                    lastRouteBadge = "VERIFY · SEND",
                )
            }
            speakLocalReply(
                verifyPrompt,
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }

        if (pcControlModeOn && !isMobileOverride) {
            dispatchDirectToPcControlBackend(
                rawUtterance = cleaned,
                isVoice = isVoice,
                inputKind = inputKind,
            )
            return
        }

        val requestedAgentGoal = com.example.agent.AgentSafetyGuard.extractAgentGoalFromUtterance(activeUtterance)
        if (requestedAgentGoal != null) {
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
            speakLocalReply(
                "Starting live cursor agent: $requestedAgentGoal",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            startAgentMission(goal = requestedAgentGoal, isPcInitiated = false)
            return
        }

        val routedUtterance = pendingClarificationOriginalInput?.let { orig ->
            pendingClarificationOriginalInput = null
            "$orig (clarified: $activeUtterance)"
        } ?: activeUtterance

        // Document Study Quiz voice answer check when quiz is actively waiting for answer
        if (DocumentStudyEngine.state.value.quizQuestions.isNotEmpty()) {
            DocumentStudyEngine.tryEvaluateVoiceQuizAnswer(cleaned)?.let { quizFeedback ->
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
                speakLocalReply(quizFeedback, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                return
            }
        }

        // Stage 1 — API-first 4-route Thinking Router:
        // Keep instant rule saves / matched standing rules zero-latency, then let VyomApiIntentRouter
        // analyze every remaining input into BROWSING, ANDROID_CONTROL, PC_CONTROL, and/or MEMORY_RECALL.
        val sFast = _uiState.value.settings
        val pipelineIntent = ZioRequestPipeline.parseInputIntent(
            rawText = cleaned,
            activeRules = _uiState.value.standingRules,
            whatsappMacroEnabled = sFast.whatsappMacroEnabled,
            youtubeMacroEnabled = sFast.youtubeMacroEnabled,
            genericSearchMacroEnabled = sFast.genericAppSearchMacroEnabled,
        )
        val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
        when (pipelineIntent) {
            is PipelineIntent.ExplicitRuleSave -> {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
                val saved = addStandingRule(pipelineIntent.trigger, pipelineIntent.actionOrReply)
                val confirm = if (saved != null) {
                    "Rule saved, $title. Whenever you say ${saved.trigger}, I will ${saved.actionOrReply}."
                } else {
                    "I couldn't save that rule because it looked empty or sensitive, $title."
                }
                _uiState.update {
                    it.copy(
                        lastPipelineTrace = PipelineTrace(
                            stagesExecuted = listOf(PipelineStage.INPUT, PipelineStage.MEMORY, PipelineStage.OUTPUT),
                            userInputPreview = cleaned.take(100),
                            intentLabel = "SAVE RULE",
                            customPromptApplied = false,
                            customPromptPreview = "",
                            recalledMemories = emptyList(),
                            matchedRuleLabel = saved?.let { r -> "${r.trigger} -> ${r.actionOrReply}" }.orEmpty(),
                            activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                            chatHistoryTurnsSent = 0,
                            rollingSummaryUsed = false,
                            engineLabel = "Local Pipeline",
                            outputSummary = confirm,
                        ),
                    )
                }
                speakLocalReply(confirm, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                return
            }

            is PipelineIntent.MatchedStandingRule -> {
                val webhook = pipelineIntent.rule.webhookConfig
                if (webhook != null) {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
                    triggerRuleWebhook(pipelineIntent.rule, cleaned, webhook)
                    return
                }
                val cmd = pipelineIntent.deviceCommand
                if (cmd != null && isSkillEnabledForCommand(cmd)) {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
                    _uiState.update {
                        it.copy(
                            lastPipelineTrace = PipelineTrace(
                                stagesExecuted = PipelineStage.entries,
                                userInputPreview = cleaned.take(100),
                                intentLabel = "RULE ACTION",
                                customPromptApplied = _uiState.value.settings.applyCustomPromptEnabled && _uiState.value.settings.customMasterPrompt.isNotBlank(),
                                customPromptPreview = _uiState.value.settings.customMasterPrompt.take(120),
                                recalledMemories = emptyList(),
                                matchedRuleLabel = "${pipelineIntent.rule.trigger} -> ${pipelineIntent.rule.actionOrReply}",
                                activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                                chatHistoryTurnsSent = 0,
                                rollingSummaryUsed = false,
                                engineLabel = "Local Device Action",
                                outputSummary = "Executed rule action: ${pipelineIntent.rule.actionOrReply}",
                            ),
                        )
                    }
                    executeLocalDeviceCommand(cmd)
                    return
                }
                // Response/instruction rule continues through Stages 2 -> 3 -> 4 -> 5 via Gemini.
                sendQueryToAi(transcriptDisplay = cleaned, aiPrompt = cleaned, matchedRule = pipelineIntent.rule)
                return
            }

            is PipelineIntent.ExplicitMemorySave -> {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
                val savedOk = addManualEpisodicMemory(pipelineIntent.fact, category = EpisodicCategory.FACT)
                val confirm = if (savedOk) {
                    "Got it, $title. I'll remember: ${pipelineIntent.fact}."
                } else {
                    "For your security, I won't store sensitive credentials or secrets, $title."
                }
                speakLocalReply(confirm, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                return
            }

            is PipelineIntent.FastLocalCommand,
            PipelineIntent.StandardQuery,
            -> Unit
        }

        // Minimal zero-latency gate: ONLY 1-word / instant atomic device controls (mute/home/back/pause/flashlight/volume)
        // bypass the Universal Thinking Brain. Everything else goes through dynamic AI reasoning.
        if (com.example.agent.VyomApiIntentRouter.isAtomicLocalControl(routedUtterance)) {
            val sNow = _uiState.value.settings
            val fastCmd = VoiceDeviceCommandHandler.parse(
                rawUtterance = routedUtterance,
                whatsappMacroEnabled = sNow.whatsappMacroEnabled,
                youtubeMacroEnabled = sNow.youtubeMacroEnabled,
                genericSearchMacroEnabled = sNow.genericAppSearchMacroEnabled,
            )
            if (fastCmd != null && isSkillEnabledForCommand(fastCmd)) {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = isVoice)
                _uiState.update {
                    it.copy(
                        lastRouteBadge = if (isMobileOverride) "PC CTRL · MOBILE" else "ATOMIC",
                        lastPipelineTrace = PipelineTrace(
                            stagesExecuted = listOf(PipelineStage.INPUT, PipelineStage.OUTPUT),
                            userInputPreview = routedUtterance.take(100),
                            intentLabel = if (isMobileOverride) "MOBILE OVERRIDE" else "ATOMIC CONTROL",
                            customPromptApplied = false,
                            customPromptPreview = "",
                            recalledMemories = emptyList(),
                            matchedRuleLabel = "",
                            activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                            chatHistoryTurnsSent = 0,
                            rollingSummaryUsed = false,
                            engineLabel = "Atomic 1-Word Device Control",
                            outputSummary = fastCmd::class.simpleName.orEmpty(),
                        ),
                    )
                }
                executeLocalDeviceCommand(fastCmd)
                return
            }
        }

        dispatchViaApiRouter(
            rawUtterance = routedUtterance,
            isVoice = isVoice,
            inputKind = inputKind,
            forceMobileLocal = isMobileOverride,
        )
    }

    /**
     * Turns PC Control mode ON or OFF. Turning ON requires VYOM Cloud Hub to be configured
     * and PC VYOM to be online.
     */
    fun setPcControlMode(enabled: Boolean, speakNotice: Boolean = true): Boolean {
        if (!enabled) {
            if (_uiState.value.pcControlModeEnabled) {
                emitPcControlNotice("PC Control OFF — back to normal smart routing.")
            } else {
                emitPcControlNotice("PC Control is already OFF.")
            }
            _uiState.update { cur ->
                cur.copy(
                    pcControlModeEnabled = false,
                    lastRouteBadge = if (cur.lastRouteBadge.startsWith("PC CTRL")) "" else cur.lastRouteBadge,
                )
            }
            if (speakNotice) {
                speakLocalReply(
                    "PC Control is now off.",
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
            }
            return true
        }

        val bridge = vyomHubBridge
        if (bridge == null || !bridge.isConfigured()) {
            val msg = "To turn on PC Control, add VYOM_SECRET in Settings under VYOM Cloud Hub."
            _uiState.update { it.copy(pcControlModeEnabled = false) }
            emitPcControlNotice(msg)
            if (speakNotice) {
                speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            }
            return false
        }

        if (!bridge.isPcOnline()) {
            val msg = "PC is offline. Connect PC VYOM to turn on PC Control."
            _uiState.update { it.copy(pcControlModeEnabled = false) }
            emitPcControlNotice(msg)
            if (speakNotice) {
                speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            }
            return false
        }

        val msg = "PC Control ON — commands go to your PC unless you say 'on mobile'."
        _uiState.update {
            it.copy(
                pcControlModeEnabled = true,
                lastRouteBadge = "PC CTRL · ON",
            )
        }
        emitPcControlNotice(msg)
        if (speakNotice) {
            speakLocalReply(
                "PC Control is now on. Commands will go to your PC unless you say on mobile.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
        }
        return true
    }

    fun togglePcControlMode() {
        setPcControlMode(!_uiState.value.pcControlModeEnabled, speakNotice = true)
    }

    fun clearPcControlNotice() {
        _uiState.update { it.copy(pcControlNoticeMessage = "") }
    }

    /**
     * Watches live PC online transitions; if the PC goes offline while PC Control mode is ON,
     * automatically turns PC Control OFF and notifies the user.
     */
    fun onPcOnlineStatusChanged(pcOnline: Boolean) {
        if (!pcOnline && _uiState.value.pcControlModeEnabled) {
            val msg = "PC went offline — PC Control turned off."
            _uiState.update { cur ->
                cur.copy(
                    pcControlModeEnabled = false,
                    lastRouteBadge = if (cur.lastRouteBadge.startsWith("PC CTRL")) "" else cur.lastRouteBadge,
                    lastPipelineTrace = cur.lastPipelineTrace?.copy(
                        engineLabel = "VYOM Cloud Hub (PC Offline)",
                        outputSummary = msg,
                    ),
                )
            }
            emitPcControlNotice(msg)
            appendTranscriptLine("VYOM: $msg")
            appendLiveMessage(sender = LiveMessageSender.SYSTEM, text = msg)
            speakLocalReply(
                "PC went offline. PC Control has been turned off.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
        }
    }

    private fun emitPcControlNotice(message: String) {
        _uiState.update {
            it.copy(
                pcControlNoticeEventId = it.pcControlNoticeEventId + 1,
                pcControlNoticeMessage = message,
            )
        }
    }

    private fun dispatchDirectToPcControlBackend(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
    ) {
        appendTranscriptLine("You: $rawUtterance")
        recordConsoleEntry(inputKind, rawUtterance)
        appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)

        val bridge = vyomHubBridge
        if (bridge == null || !bridge.isConfigured()) {
            _uiState.update { it.copy(pcControlModeEnabled = false) }
            val msg = "To control your PC, add VYOM_SECRET in Settings under VYOM Cloud Hub."
            emitPcControlNotice(msg)
            speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }
        if (!bridge.isPcOnline()) {
            onPcOnlineStatusChanged(pcOnline = false)
            return
        }

        val direct = com.example.hub.VyomCommandRegistry.parseDirectPcAction(
            rawQuery = rawUtterance,
            assumePcTarget = true,
        )
        val badge = if (direct != null) "PC CTRL · DIRECT" else "PC CTRL · ASK PC"
        _uiState.update {
            it.copy(
                lastRouteBadge = badge,
                lastPipelineTrace = PipelineTrace(
                    stagesExecuted = listOf(PipelineStage.INPUT, PipelineStage.OUTPUT),
                    userInputPreview = rawUtterance.take(100),
                    intentLabel = "PC ROUTE",
                    customPromptApplied = false,
                    customPromptPreview = "",
                    recalledMemories = emptyList(),
                    matchedRuleLabel = "",
                    activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                    chatHistoryTurnsSent = 0,
                    rollingSummaryUsed = false,
                    engineLabel = if (direct != null) "PC Control Mode (Direct)" else "PC Control Mode (ask_vyom)",
                    outputSummary = if (direct != null) "Dispatched ${direct.action} directly to PC." else "Forwarded directly to PC VYOM.",
                ),
            )
        }

        if (direct != null) {
            com.example.accessibility.AgentCursorController.showTransientAction(direct.badge)
            viewModelScope.launch {
                val (ok, summary) = bridge.sendDirectPcCommand(direct.action, direct.params)
                val spoken = if (ok) {
                    summary.ifBlank { direct.summary }
                } else {
                    "Failed to execute on PC: $summary"
                }
                speakLocalReply(spoken, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            }
        } else {
            com.example.accessibility.AgentCursorController.showTransientAction("PC · ASK VYOM")
            viewModelScope.launch {
                val (ok, summary) = bridge.sendAgentPcCommand(
                    "ask_vyom",
                    org.json.JSONObject().put("prompt", rawUtterance).toString(),
                )
                val spoken = if (ok) {
                    summary.ifBlank { "Sent to PC VYOM." }
                } else {
                    "PC VYOM error: $summary"
                }
                speakLocalReply(spoken, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            }
        }
    }

    private fun dispatchViaApiRouter(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        forceMobileLocal: Boolean = false,
        skipSendConfirm: Boolean = false,
    ) {
        val pcOnline = if (forceMobileLocal) false else vyomHubBridge?.isPcOnline() == true
        val canCallApiRouter = !_uiState.value.isEffectivelyOffline &&
            com.example.agent.VyomApiIntentRouter.isFirebaseReady()

        if (!canCallApiRouter) {
            val fallbackRouting = com.example.agent.VyomApiIntentRouter.fallbackClassify(rawUtterance, pcOnline)
            executeApiRoutingResult(
                rawUtterance = rawUtterance,
                isVoice = isVoice,
                inputKind = inputKind,
                routing = fallbackRouting,
                alreadyLoggedUser = false,
                forceMobileLocal = forceMobileLocal,
                skipSendConfirm = skipSendConfirm,
            )
            return
        }

        appendTranscriptLine("You: $rawUtterance")
        recordConsoleEntry(inputKind, rawUtterance)
        appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
        thinkingNow = true
        _uiState.update {
            it.copy(
                status = VoiceEngineStatus.THINKING,
                lastRouteBadge = "API · THINKING",
            )
        }

        val memoryHints = buildList {
            addAll(_uiState.value.savedNotes.take(4))
            addAll(vyomHubBridge?.takeIf { it.isConfigured() }?.getSharedMemories().orEmpty().take(4))
        }.distinct()
        val activeTaskTitles = multitaskOrchestrator.activeTaskTitles()
        val recentHistory = conversationHistory.takeLast(6).mapNotNull { turn ->
            val role = if (turn.role.equals("model", ignoreCase = true)) "VYOM" else "User"
            val text = turn.parts.filterIsInstance<com.google.firebase.ai.type.TextPart>()
                .joinToString(" ") { it.text }.trim()
            if (text.isBlank()) null else "$role: ${text.take(200)}"
        }

        val activeConnectors = buildList {
            _uiState.value.connectorsSnapshot.connectors
                .filter { it.isActiveForAi }
                .forEach { add(it.definition.name) }
            _uiState.value.connectorsSnapshot.appConnectors
                .filter { it.isActiveForAi }
                .forEach { add(it.definition.name) }
            _uiState.value.connectorsSnapshot.mcpServers
                .filter { it.isActiveForAi }
                .forEach { srv ->
                    val toolNames = srv.tools.take(5).joinToString(",") { t -> t.name }
                    add("MCP:${srv.name}${if (toolNames.isNotBlank()) " ($toolNames)" else ""}")
                }
        }

        viewModelScope.launch {
            val routing = try {
                com.example.agent.VyomApiIntentRouter.classifyWithThinking(
                    rawInput = rawUtterance,
                    pcOnline = pcOnline,
                    memoryHints = memoryHints,
                    activeTaskTitles = activeTaskTitles,
                    recentHistory = recentHistory,
                    activeConnectorNames = activeConnectors,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Universal thinking brain exception; using 4-route fallback", e)
                com.example.agent.VyomApiIntentRouter.fallbackClassify(rawUtterance, pcOnline)
            }
            thinkingNow = false
            executeApiRoutingResult(
                rawUtterance = rawUtterance,
                isVoice = isVoice,
                inputKind = inputKind,
                routing = routing,
                alreadyLoggedUser = true,
                forceMobileLocal = forceMobileLocal,
                skipSendConfirm = skipSendConfirm,
            )
        }
    }

    private fun executeApiRoutingResult(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        routing: com.example.agent.ApiRoutingResult,
        alreadyLoggedUser: Boolean,
        forceMobileLocal: Boolean = false,
        skipSendConfirm: Boolean = false,
    ) {
        if (routing.needsClarification) {
            pendingClarificationOriginalInput = rawUtterance
            val question = routing.clarifyingQuestion
            if (!alreadyLoggedUser) {
                appendTranscriptLine("You: $rawUtterance")
                recordConsoleEntry(inputKind, rawUtterance)
                appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
            }
            _uiState.update {
                it.copy(
                    lastRouteBadge = routing.toRouteBadge(),
                    lastPipelineTrace = PipelineTrace(
                        stagesExecuted = listOf(PipelineStage.INPUT, PipelineStage.OUTPUT),
                        userInputPreview = rawUtterance.take(100),
                        intentLabel = "CLARIFY",
                        customPromptApplied = false,
                        customPromptPreview = "",
                        recalledMemories = emptyList(),
                        matchedRuleLabel = "",
                        activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                        chatHistoryTurnsSent = 0,
                        rollingSummaryUsed = false,
                        engineLabel = if (routing.usedApi) "Thinking Brain (${routing.modelUsed.ifBlank { "gemini" }})" else "4-Route Local Fallback",
                        outputSummary = question,
                    ),
                )
            }
            speakLocalReply(
                question,
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        // Semantic safety guard: ANY outbound message, email, post, or destructive action
        // flagged by the AI thinking brain (English or Hinglish) pauses for explicit verification.
        if (!skipSendConfirm && routing.requiresSendConfirmation) {
            val verifyPrompt = routing.normalizedConfirmationPrompt(rawUtterance)
            if (!alreadyLoggedUser) {
                appendTranscriptLine("You: $rawUtterance")
                recordConsoleEntry(inputKind, rawUtterance)
                appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
            }
            pendingSendConfirmAction = {
                executeApiRoutingResult(
                    rawUtterance = rawUtterance,
                    isVoice = isVoice,
                    inputKind = inputKind,
                    routing = routing,
                    alreadyLoggedUser = true,
                    forceMobileLocal = forceMobileLocal,
                    skipSendConfirm = true,
                )
            }
            _uiState.update {
                it.copy(
                    pendingSendConfirmationPrompt = verifyPrompt,
                    lastRouteBadge = "VERIFY · SEND",
                    lastPipelineTrace = PipelineTrace(
                        stagesExecuted = listOf(PipelineStage.INPUT, PipelineStage.OUTPUT),
                        userInputPreview = rawUtterance.take(100),
                        intentLabel = "VERIFY SEND",
                        customPromptApplied = false,
                        customPromptPreview = "",
                        recalledMemories = emptyList(),
                        matchedRuleLabel = "",
                        activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                        chatHistoryTurnsSent = 0,
                        rollingSummaryUsed = false,
                        engineLabel = if (routing.usedApi) "Thinking Brain Safety Gate" else "Local Safety Gate",
                        outputSummary = verifyPrompt,
                    ),
                )
            }
            speakLocalReply(
                verifyPrompt,
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        val effectiveDecisions = if (forceMobileLocal) {
            routing.decisions.map { d ->
                if (d.route == com.example.agent.ApiRouteDecisionType.PC_CONTROL) {
                    d.copy(route = com.example.agent.ApiRouteDecisionType.ANDROID_CONTROL, pcAction = "")
                } else {
                    d
                }
            }
        } else {
            routing.decisions
        }
        val effectivePrimary = if (forceMobileLocal && routing.primaryRoute == com.example.agent.ApiRouteDecisionType.PC_CONTROL) {
            com.example.agent.ApiRouteDecisionType.ANDROID_CONTROL
        } else {
            routing.primaryRoute
        }
        val effectiveRouting = routing.copy(primaryRoute = effectivePrimary, decisions = effectiveDecisions)
        val routeBadge = if (forceMobileLocal) {
            "PC CTRL · MOBILE"
        } else {
            effectiveRouting.toRouteBadge()
        }
        val intentLabel = when {
            forceMobileLocal -> "MOBILE OVERRIDE"
            effectiveRouting.primaryRoute == com.example.agent.ApiRouteDecisionType.PC_CONTROL -> "PC ROUTE"
            effectiveRouting.primaryRoute == com.example.agent.ApiRouteDecisionType.MEMORY_RECALL -> "MEMORY ROUTE"
            effectiveRouting.primaryRoute == com.example.agent.ApiRouteDecisionType.ANDROID_CONTROL -> "ANDROID ROUTE"
            else -> "BROWSING ROUTE"
        }
        val bridge = vyomHubBridge
        val isPcConfigured = bridge?.isConfigured() == true
        val isPcOnline = bridge?.isPcOnline() == true
        val engineDesc = when {
            forceMobileLocal -> "Mobile Override (Backend Bypassed)"
            effectiveRouting.primaryRoute == com.example.agent.ApiRouteDecisionType.PC_CONTROL && !isPcConfigured ->
                "VYOM Cloud Hub (Not Configured)"
            effectiveRouting.primaryRoute == com.example.agent.ApiRouteDecisionType.PC_CONTROL && !isPcOnline ->
                "VYOM Cloud Hub (PC Offline)"
            effectiveRouting.usedApi -> "API Router (${effectiveRouting.modelUsed.ifBlank { "gemini" }})"
            else -> "4-Route Local Fallback"
        }

        // Sync turns that the API classified as PC_CONTROL or MEMORY_RECALL,
        // EXCEPT when a mobile-override suffix bypassed the backend during PC Control mode.
        val needsSync = !forceMobileLocal && effectiveRouting.decisions.any {
            it.route == com.example.agent.ApiRouteDecisionType.PC_CONTROL ||
                it.route == com.example.agent.ApiRouteDecisionType.MEMORY_RECALL
        }
        if (needsSync && !activeTurnSyncToBackend) {
            activeTurnSyncToBackend = true
            vyomHubBridge?.recordUserInput(rawUtterance)
        }

        _uiState.update {
            it.copy(
                lastRouteBadge = routeBadge,
                lastPipelineTrace = PipelineTrace(
                    stagesExecuted = listOf(PipelineStage.INPUT, PipelineStage.MEMORY, PipelineStage.OUTPUT),
                    userInputPreview = rawUtterance.take(100),
                    intentLabel = intentLabel,
                    customPromptApplied = false,
                    customPromptPreview = "",
                    recalledMemories = emptyList(),
                    matchedRuleLabel = "",
                    activeRulesCount = _uiState.value.standingRules.count { r -> r.enabled },
                    chatHistoryTurnsSent = 0,
                    rollingSummaryUsed = false,
                    engineLabel = engineDesc,
                    outputSummary = if (forceMobileLocal) {
                        "Mobile override suffix detected; kept strictly on phone."
                    } else {
                        effectiveRouting.reasoning.ifBlank { routeBadge }
                    },
                ),
            )
        }

        if (effectiveRouting.decisions.size == 1) {
            val single = effectiveRouting.decisions.first()
            when (single.route) {
                com.example.agent.ApiRouteDecisionType.PC_CONTROL ->
                    executeApiPcDecision(single, rawUtterance, isVoice, inputKind, alreadyLoggedUser)

                com.example.agent.ApiRouteDecisionType.MEMORY_RECALL ->
                    executeApiMemoryDecision(single, rawUtterance, isVoice, inputKind, alreadyLoggedUser, routeBadge)

                com.example.agent.ApiRouteDecisionType.ANDROID_CONTROL ->
                    executeApiAndroidDecision(single, rawUtterance, isVoice, inputKind, alreadyLoggedUser)

                com.example.agent.ApiRouteDecisionType.BROWSING -> {
                    val searchPrompt = single.searchQuery.ifBlank { single.intent.ifBlank { rawUtterance } }
                    val connectorId = com.example.connectors.GoogleConnectorId.fromWireKey(single.connectorId)
                    if (connectorId != null) {
                        executeGoogleConnectorAndReply(
                            connectorId = connectorId,
                            operation = com.example.connectors.ConnectorOperation.fromWireKey(single.connectorOperation),
                            connectorQuery = single.connectorQuery.ifBlank { searchPrompt },
                            rawUtterance = rawUtterance,
                            aiPrompt = searchPrompt,
                            effectiveRouting = effectiveRouting,
                            alreadyLoggedUser = alreadyLoggedUser,
                        )
                        return
                    }
                    val appConnectorId = com.example.connectors.AppConnectorId.fromWireKey(single.connectorId)
                    if (appConnectorId != null) {
                        executeAppConnectorAndReply(
                            connectorId = appConnectorId,
                            operation = com.example.connectors.ConnectorOperation.fromWireKey(single.connectorOperation),
                            connectorQuery = single.connectorQuery.ifBlank { searchPrompt },
                            rawUtterance = rawUtterance,
                            aiPrompt = searchPrompt,
                            effectiveRouting = effectiveRouting,
                            alreadyLoggedUser = alreadyLoggedUser,
                        )
                        return
                    }
                    val mcpServers = _uiState.value.connectorsSnapshot.mcpServers
                    val mcpMatch = com.example.connectors.McpPreferenceStore.findMentionedServer(
                        query = single.connectorQuery.ifBlank { rawUtterance },
                        servers = mcpServers,
                    )
                    if (single.connectorId.equals("MCP", ignoreCase = true) || mcpMatch != null) {
                        val targetTool = mcpMatch?.second
                        if (!skipSendConfirm && targetTool?.isLikelyMutating == true) {
                            val srvName = mcpMatch.first.name
                            val verifyPrompt = "MCP tool ${targetTool.name} on $srvName can modify external data. Shall I proceed?"
                            pendingSendConfirmAction = {
                                executeApiRoutingResult(
                                    rawUtterance = rawUtterance,
                                    isVoice = isVoice,
                                    inputKind = inputKind,
                                    routing = routing,
                                    alreadyLoggedUser = true,
                                    forceMobileLocal = forceMobileLocal,
                                    skipSendConfirm = true,
                                )
                            }
                            _uiState.update {
                                it.copy(
                                    pendingSendConfirmationPrompt = verifyPrompt,
                                    lastRouteBadge = "VERIFY · MCP",
                                )
                            }
                            speakLocalReply(
                                verifyPrompt,
                                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                            )
                            return
                        }
                        executeMcpConnectorAndReply(
                            connectorQuery = single.connectorQuery.ifBlank { searchPrompt },
                            rawUtterance = rawUtterance,
                            aiPrompt = searchPrompt,
                            effectiveRouting = effectiveRouting,
                            alreadyLoggedUser = alreadyLoggedUser,
                        )
                        return
                    }
                    val deepOverride = if (effectiveRouting.thinkingDepth == com.example.agent.ThinkingDepth.DEEP) {
                        QueryRoute.COMPLEX
                    } else {
                        null
                    }
                    val levelOverride = effectiveRouting.thinkingDepth.thinkingLevelName
                    val useGrounding = if (effectiveRouting.usedApi) {
                        effectiveRouting.needsSearchGrounding
                    } else {
                        effectiveRouting.needsSearchGrounding ||
                            effectiveRouting.thinkingDepth == com.example.agent.ThinkingDepth.QUICK
                    }
                    val displayBadge = if (effectiveRouting.usedApi) {
                        effectiveRouting.toThinkingBadge()
                    } else {
                        routeBadge
                    }
                    sendQueryToAi(
                        transcriptDisplay = rawUtterance,
                        aiPrompt = searchPrompt,
                        forceSearchGrounding = useGrounding,
                        routeBadgeOverride = displayBadge,
                        skipUserLog = alreadyLoggedUser,
                        routeTierOverride = deepOverride,
                        thinkingLevelOverride = levelOverride,
                    )
                }
            }
            return
        }

        // Compound multi-route decision from the thinking API: run lanes in parallel with live cursor queue.
        if (!alreadyLoggedUser) {
            appendTranscriptLine("You: $rawUtterance")
            recordConsoleEntry(inputKind, rawUtterance)
            appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
        }
        val ack = effectiveRouting.spokenAcknowledgment.ifBlank {
            "Planning ${effectiveRouting.decisions.size} steps across ${effectiveRouting.decisions.map { it.route.badgeLabel }.distinct().joinToString(" & ")}."
        }
        _uiState.update { it.copy(lastRouteBadge = "AGENT · PLAN") }
        speakLocalReply(ack, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)

        val stepDeferreds = mutableListOf<Pair<String, kotlinx.coroutines.CompletableDeferred<com.example.agent.MultitaskOrchestrator.TaskExecutionResult>>>()

        for (decision in effectiveRouting.decisions) {
            when (decision.route) {
                com.example.agent.ApiRouteDecisionType.PC_CONTROL -> {
                    val label = "PC: ${decision.intent.ifBlank { decision.pcAction }.take(26)}"
                    val done = kotlinx.coroutines.CompletableDeferred<com.example.agent.MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    multitaskOrchestrator.enqueueTask(
                        title = label,
                        originalUtterance = decision.intent.ifBlank { rawUtterance },
                        lane = com.example.agent.TaskLane.PC_HUB,
                    ) { _ ->
                        runPcDecisionSuspend(decision, rawUtterance).also { done.complete(it) }
                    }
                }

                com.example.agent.ApiRouteDecisionType.ANDROID_CONTROL -> {
                    val goal = decision.androidGoal.ifBlank { decision.intent.ifBlank { rawUtterance } }
                    val localParsed = VoiceDeviceCommandHandler.parse(
                        rawUtterance = decision.intent.ifBlank { rawUtterance },
                        whatsappMacroEnabled = _uiState.value.settings.whatsappMacroEnabled,
                        youtubeMacroEnabled = _uiState.value.settings.youtubeMacroEnabled,
                        genericSearchMacroEnabled = _uiState.value.settings.genericAppSearchMacroEnabled,
                    )
                    if (localParsed != null && isSkillEnabledForCommand(localParsed) && decision.androidGoal.isBlank()) {
                        val label = decision.intent.take(28).ifBlank { "Android Action" }
                        val done = kotlinx.coroutines.CompletableDeferred<com.example.agent.MultitaskOrchestrator.TaskExecutionResult>()
                        stepDeferreds += label to done
                        multitaskOrchestrator.enqueueTask(
                            title = label,
                            originalUtterance = decision.intent.ifBlank { rawUtterance },
                            lane = com.example.agent.TaskLane.SYSTEM,
                        ) { _ ->
                            executeLocalDeviceCommand(localParsed)
                            com.example.agent.MultitaskOrchestrator.TaskExecutionResult(true, "Executed ${decision.intent.take(24)}")
                                .also { done.complete(it) }
                        }
                    } else {
                        startAgentMission(
                            goal = goal,
                            isPcInitiated = false,
                            queueTitle = goal.take(30),
                        )
                    }
                }

                com.example.agent.ApiRouteDecisionType.MEMORY_RECALL -> {
                    val label = if (decision.memoryAction == "SAVE") "Save memory" else "Recall memory"
                    val done = kotlinx.coroutines.CompletableDeferred<com.example.agent.MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    multitaskOrchestrator.enqueueTask(
                        title = label,
                        originalUtterance = decision.intent.ifBlank { rawUtterance },
                        lane = com.example.agent.TaskLane.AI,
                    ) { _ ->
                        if (decision.memoryAction == "SAVE") {
                            val fact = decision.memoryContent.ifBlank { decision.intent.ifBlank { rawUtterance } }
                            val ok = addManualEpisodicMemory(fact, category = EpisodicCategory.FACT)
                            if (ok) vyomHubBridge?.saveSharedMemory(fact)
                            com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, if (ok) "Saved: ${fact.take(40)}" else "Skipped sensitive data")
                                .also { done.complete(it) }
                        } else {
                            vyomHubBridge?.takeIf { it.isConfigured() }?.refreshContextBeforeOutput()
                            val notes = buildMergedMemoryList()
                            val msg = if (notes.isEmpty()) "Memory bank is empty." else notes.take(5).joinToString("; ")
                            speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                            com.example.agent.MultitaskOrchestrator.TaskExecutionResult(true, msg.take(80))
                                .also { done.complete(it) }
                        }
                    }
                }

                com.example.agent.ApiRouteDecisionType.BROWSING -> {
                    val query = decision.searchQuery.ifBlank { decision.intent.ifBlank { rawUtterance } }
                    val label = "Browse: ${query.take(24)}"
                    val done = kotlinx.coroutines.CompletableDeferred<com.example.agent.MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    val taskRoute = if (effectiveRouting.thinkingDepth == com.example.agent.ThinkingDepth.DEEP) {
                        QueryRoute.COMPLEX
                    } else {
                        buildRoutingDecision(rawPrompt = query).route
                    }
                    val taskLevel = effectiveRouting.thinkingDepth.thinkingLevelName
                    val taskGround = effectiveRouting.needsSearchGrounding || !effectiveRouting.usedApi
                    multitaskOrchestrator.enqueueTask(
                        title = label,
                        originalUtterance = query,
                        lane = com.example.agent.TaskLane.AI,
                    ) { _ ->
                        try {
                            val googleConnectorId = com.example.connectors.GoogleConnectorId.fromWireKey(decision.connectorId)
                            val appConnectorId = com.example.connectors.AppConnectorId.fromWireKey(decision.connectorId)
                            val connectorContext = when {
                                googleConnectorId != null -> {
                                    val item = _uiState.value.connectorsSnapshot.itemFor(googleConnectorId)
                                    if (item != null) {
                                        val outcome = com.example.connectors.GoogleConnectorExecutor.execute(
                                            context = getApplication(),
                                            plan = com.example.connectors.ConnectorPlanRequest(
                                                connectorId = googleConnectorId,
                                                operation = com.example.connectors.ConnectorOperation.fromWireKey(decision.connectorOperation),
                                                query = decision.connectorQuery.ifBlank { query },
                                            ),
                                            connectorItem = item,
                                            prefsStore = connectorsPrefs,
                                        )
                                        refreshConnectorsState()
                                        if (!outcome.ok) {
                                            speakLocalReply(outcome.userMessage, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                                            return@enqueueTask com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, outcome.summary)
                                                .also { done.complete(it) }
                                        }
                                        "\n\n[Google ${item.definition.name} Connector Data]\n${outcome.groundedContext}"
                                    } else ""
                                }
                                appConnectorId != null -> {
                                    val item = _uiState.value.connectorsSnapshot.appItemFor(appConnectorId)
                                    if (item != null) {
                                        val outcome = com.example.connectors.AppConnectorApiClient.execute(
                                            context = getApplication(),
                                            plan = com.example.connectors.AppConnectorPlanRequest(
                                                connectorId = appConnectorId,
                                                operation = com.example.connectors.ConnectorOperation.fromWireKey(decision.connectorOperation),
                                                query = decision.connectorQuery.ifBlank { query },
                                            ),
                                            item = item,
                                            store = appConnectorsPrefs,
                                        )
                                        refreshConnectorsState()
                                        if (!outcome.ok) {
                                            speakLocalReply(outcome.userMessage, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                                            return@enqueueTask com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, outcome.summary)
                                                .also { done.complete(it) }
                                        }
                                        "\n\n[${item.definition.name} Connector Data]\n${outcome.groundedContext}"
                                    } else ""
                                }
                                decision.connectorId.equals("MCP", ignoreCase = true) ||
                                    com.example.connectors.McpPreferenceStore.findMentionedServer(
                                        decision.connectorQuery.ifBlank { query },
                                        _uiState.value.connectorsSnapshot.mcpServers,
                                    ) != null -> {
                                    val match = com.example.connectors.McpPreferenceStore.findMentionedServer(
                                        decision.connectorQuery.ifBlank { query },
                                        _uiState.value.connectorsSnapshot.mcpServers,
                                    )
                                    val srv = match?.first
                                    val tool = match?.second
                                    if (srv != null && srv.enabled && tool != null) {
                                        val token = mcpPrefs.getAuthToken(srv.id)
                                        val mcpRes = com.example.connectors.McpClientEngine.callTool(
                                            config = srv,
                                            authToken = token,
                                            tool = tool,
                                            userPrompt = decision.connectorQuery.ifBlank { query },
                                        )
                                        if (!mcpRes.ok) {
                                            val errText = mcpRes.errorMessage ?: "MCP tool ${tool.name} failed."
                                            speakLocalReply(errText, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                                            return@enqueueTask com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, errText)
                                                .also { done.complete(it) }
                                        }
                                        "\n\n[MCP ${srv.name} · ${tool.name} Data]\n${mcpRes.outputText}"
                                    } else ""
                                }
                                else -> ""
                            }
                            val res = assistantRepo.streamReply(
                                userMessage = query + connectorContext,
                                history = conversationHistory.toList(),
                                context = currentRuntimeContext(query),
                                decision = buildRoutingDecision(rawPrompt = query).copy(
                                    route = taskRoute,
                                    useSearchGrounding = if (connectorContext.isNotBlank()) false else taskGround,
                                    reason = "Thinking Brain: ${effectiveRouting.thinkingDepth.badgeLabel}",
                                    thinkingLevelOverride = taskLevel,
                                ),
                                onAttemptReset = {},
                                onChunk = { _, _ -> },
                            )
                            val reply = SpeechTextChunker.cleanForSpeech(res.text.trim())
                            if (reply.isNotBlank()) {
                                speakLocalReply(reply, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                            }
                            com.example.agent.MultitaskOrchestrator.TaskExecutionResult(true, reply.take(100).ifBlank { "Done" })
                                .also { done.complete(it) }
                        } catch (e: CancellationException) {
                            done.complete(com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, "Cancelled"))
                            throw e
                        } catch (e: Exception) {
                            com.example.agent.MultitaskOrchestrator.TaskExecutionResult(false, e.localizedMessage ?: "Browsing failed.")
                                .also { done.complete(it) }
                        }
                    }
                }
            }
        }
        if (stepDeferreds.isNotEmpty()) {
            viewModelScope.launch {
                val outcomes = stepDeferreds.map { (label, deferred) ->
                    val res = kotlinx.coroutines.withTimeoutOrNull(60_000L) {
                        deferred.await()
                    } ?: com.example.agent.MultitaskOrchestrator.TaskExecutionResult(
                        ok = false,
                        summary = "Timed out or cancelled before completing.",
                    )
                    label to res
                }
                val summary = com.example.agent.VyomApiIntentRouter.buildVerificationSummary(
                    outcomes = outcomes,
                    verifyGoal = effectiveRouting.verifyGoal,
                )
                _uiState.update { cur ->
                    cur.copy(
                        lastRouteBadge = "AGENT · VERIFY",
                        lastPipelineTrace = cur.lastPipelineTrace?.copy(
                            outputSummary = summary,
                        ),
                    )
                }
                appendLiveMessage(sender = LiveMessageSender.SYSTEM, text = summary)
            }
        }
        rearmMicIfContinuous()
    }

    private suspend fun runPcDecisionSuspend(
        decision: com.example.agent.ApiRouteDecision,
        rawUtterance: String,
    ): com.example.agent.MultitaskOrchestrator.TaskExecutionResult {
        val bridge = vyomHubBridge
        if (bridge == null || !bridge.isConfigured()) {
            return com.example.agent.MultitaskOrchestrator.TaskExecutionResult(
                false,
                "To control your PC, add VYOM_SECRET in Settings under VYOM Cloud Hub.",
            )
        }
        if (!bridge.isPcOnline()) {
            return com.example.agent.MultitaskOrchestrator.TaskExecutionResult(
                false,
                "PC is offline. Connect PC VYOM to control your computer.",
            )
        }
        val effectiveIntent = decision.intent.ifBlank { rawUtterance }
        if (decision.pcAction.isNotBlank() && decision.pcAction != "ask_vyom") {
            val paramsObj = runCatching { org.json.JSONObject(decision.pcParamsJson) }.getOrDefault(org.json.JSONObject())
            val (ok, summary) = bridge.sendDirectPcCommand(decision.pcAction, paramsObj)
            return com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, summary.ifBlank { "Executed ${decision.pcAction}" })
        }
        val direct = com.example.hub.VyomCommandRegistry.parseDirectPcAction(effectiveIntent)
        if (direct != null) {
            val (ok, summary) = bridge.sendDirectPcCommand(direct.action, direct.params)
            return com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, summary.ifBlank { direct.summary })
        }
        val (ok, summary) = bridge.sendAgentPcCommand(
            "ask_vyom",
            org.json.JSONObject().put("prompt", effectiveIntent).toString(),
        )
        return com.example.agent.MultitaskOrchestrator.TaskExecutionResult(ok, summary)
    }

    private fun executeApiPcDecision(
        decision: com.example.agent.ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        alreadyLoggedUser: Boolean,
    ) {
        if (!alreadyLoggedUser) {
            appendTranscriptLine("You: $rawUtterance")
            recordConsoleEntry(inputKind, rawUtterance)
            appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
        }
        val bridge = vyomHubBridge
        if (bridge == null || !bridge.isConfigured()) {
            speakLocalReply(
                "To control your PC, add VYOM_SECRET in Settings under VYOM Cloud Hub.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        if (!bridge.isPcOnline()) {
            speakLocalReply(
                "PC is offline. Connect PC VYOM to control your computer.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }

        val effectiveIntent = decision.intent.ifBlank { rawUtterance }
        val directAction = if (decision.pcAction.isNotBlank() && decision.pcAction != "ask_vyom") {
            null
        } else {
            com.example.hub.VyomCommandRegistry.parseDirectPcAction(effectiveIntent)
        }
        if ((decision.pcAction.isNotBlank() && decision.pcAction != "ask_vyom") || directAction != null) {
            val actionName = if (directAction != null) directAction.action else decision.pcAction
            val paramsObj = if (directAction != null) {
                directAction.params
            } else {
                runCatching { org.json.JSONObject(decision.pcParamsJson) }.getOrDefault(org.json.JSONObject())
            }
            val badge = directAction?.badge ?: "PC · ${actionName.uppercase(Locale.US)}"
            val okSummary = directAction?.summary ?: "Executed $actionName on your PC."
            com.example.accessibility.AgentCursorController.showTransientAction(badge)
            viewModelScope.launch {
                val (ok, summary) = bridge.sendDirectPcCommand(actionName, paramsObj)
                if (ok) {
                    speakLocalReply(summary.ifBlank { okSummary }, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                } else {
                    speakLocalReply("Failed to execute on PC: $summary", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                }
            }
            return
        }

        sendQueryToAi(
            transcriptDisplay = rawUtterance,
            aiPrompt = effectiveIntent,
            routeBadgeOverride = "API · PC",
            skipUserLog = alreadyLoggedUser,
        )
    }

    private fun executeApiAndroidDecision(
        decision: com.example.agent.ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        alreadyLoggedUser: Boolean,
    ) {
        val effectiveIntent = decision.intent.ifBlank { rawUtterance }
        if (_uiState.value.settings.routinesEnabled) {
            val matchedRoutine = JarvisRoutinesCodec.findMatchingRoutine(effectiveIntent, _uiState.value.routines)
            if (matchedRoutine != null) {
                if (!alreadyLoggedUser) {
                    appendTranscriptLine("You: $rawUtterance")
                    recordConsoleEntry(inputKind, rawUtterance)
                }
                executeRoutine(matchedRoutine)
                return
            }
            if (_uiState.value.settings.screenControlEnabled) {
                val customMacro = CustomAppMacrosCodec.findMatchingMacro(effectiveIntent, _uiState.value.settings.customAppMacros)
                if (customMacro != null) {
                    if (!alreadyLoggedUser) {
                        appendTranscriptLine("You: $rawUtterance")
                        recordConsoleEntry(inputKind, rawUtterance)
                        if (_uiState.value.liveState.active) {
                            appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
                        }
                    }
                    executeAppMacro(customMacro)
                    return
                }
            }
        }

        // If the API router identified a multi-step visual cursor goal (e.g., "open YouTube and search ..."), launch cursor mission.
        if (decision.androidGoal.isNotBlank() || com.example.agent.AgenticTaskPlanner.shouldRouteToMultitaskPlanner(effectiveIntent)) {
            if (!alreadyLoggedUser) {
                appendTranscriptLine("You: $rawUtterance")
                recordConsoleEntry(inputKind, rawUtterance)
                appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
            }
            val fastPlan = com.example.agent.AgenticTaskPlanner.parseFastCompoundPlan(effectiveIntent)
            val firstSub = fastPlan?.subtasks?.firstOrNull()
            if (fastPlan != null && fastPlan.subtasks.size > 1) {
                startMultitaskCommand(rawUtterance = effectiveIntent, isVoice = isVoice)
            } else {
                val goal = firstSub?.instruction ?: decision.androidGoal.ifBlank { effectiveIntent }
                speakLocalReply(
                    fastPlan?.acknowledgment ?: "Starting live cursor: ${goal.take(40)}",
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
                startAgentMission(
                    goal = goal,
                    isPcInitiated = false,
                    queueTitle = firstSub?.title ?: goal.take(30),
                    fallbackAppName = firstSub?.targetApp?.ifBlank { null },
                    fallbackSearchQuery = firstSub?.searchQuery?.ifBlank { null },
                )
            }
            return
        }

        val sNow = _uiState.value.settings
        val localCmd = VoiceDeviceCommandHandler.parse(
            rawUtterance = effectiveIntent,
            whatsappMacroEnabled = sNow.whatsappMacroEnabled,
            youtubeMacroEnabled = sNow.youtubeMacroEnabled,
            genericSearchMacroEnabled = sNow.genericAppSearchMacroEnabled,
        )
        if (localCmd != null && isSkillEnabledForCommand(localCmd)) {
            if (!alreadyLoggedUser) {
                appendTranscriptLine("You: $rawUtterance")
                recordConsoleEntry(inputKind, rawUtterance)
                appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
            }
            executeLocalDeviceCommand(localCmd)
            return
        }

        sendQueryToAi(
            transcriptDisplay = rawUtterance,
            aiPrompt = effectiveIntent,
            routeBadgeOverride = "API · ANDROID",
            skipUserLog = alreadyLoggedUser,
        )
    }

    private fun executeApiMemoryDecision(
        decision: com.example.agent.ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        alreadyLoggedUser: Boolean,
        routeBadge: String,
    ) {
        val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
        if (decision.memoryAction == "SAVE") {
            if (!alreadyLoggedUser) {
                appendTranscriptLine("You: $rawUtterance")
                recordConsoleEntry(inputKind, rawUtterance)
                appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
            }
            val fact = decision.memoryContent.ifBlank { decision.intent.ifBlank { rawUtterance } }
            val savedOk = addManualEpisodicMemory(fact, category = EpisodicCategory.FACT)
            if (savedOk) {
                vyomHubBridge?.saveSharedMemory(fact)
            }
            val confirm = if (savedOk) {
                "Got it, $title. I'll remember that $fact."
            } else {
                "For your security, I won't store sensitive credentials or secrets, $title."
            }
            speakLocalReply(confirm, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }

        // RECALL: refresh Cloudflare vyom-hub context first so memories saved on PC yesterday are included.
        if (_uiState.value.isEffectivelyOffline || !com.example.agent.VyomApiIntentRouter.isFirebaseReady()) {
            if (!alreadyLoggedUser) {
                appendTranscriptLine("You: $rawUtterance")
                recordConsoleEntry(inputKind, rawUtterance)
                appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = isVoice)
            }
            val notes = buildMergedMemoryList()
            val msg = if (notes.isEmpty()) {
                "Your personal memory bank is currently empty."
            } else {
                "You asked me to remember ${notes.size} " +
                    (if (notes.size == 1) "item: " else "items: ") +
                    notes.joinToString(". ")
            }
            speakLocalReply(msg, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }

        viewModelScope.launch {
            vyomHubBridge?.takeIf { it.isConfigured() }?.refreshContextBeforeOutput()
            val merged = buildMergedMemoryList()
            val memoryBlock = if (merged.isEmpty()) {
                "No saved memories found yet on mobile or PC."
            } else {
                "Merged mobile + PC synced memories:\n" + merged.joinToString("\n") { "- $it" }
            }
            sendQueryToAi(
                transcriptDisplay = rawUtterance,
                aiPrompt = decision.memoryContent.ifBlank { rawUtterance },
                forceSearchGrounding = false,
                routeBadgeOverride = routeBadge,
                extraContextNote = memoryBlock,
                skipUserLog = alreadyLoggedUser,
            )
        }
    }

    private fun buildMergedMemoryList(): List<String> {
        val localNotes = _uiState.value.savedNotes
        val episodic = _uiState.value.episodicMemories.map { it.fact }
        val hubMemories = vyomHubBridge?.takeIf { it.isConfigured() }?.getSharedMemories().orEmpty()
        return (hubMemories + localNotes + episodic).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    private fun sendLiveMultimodalTurn(
        displayText: String,
        aiPrompt: String,
        viaVoice: Boolean,
        attachedBitmap: Bitmap?,
        fileBytes: ByteArray?,
        fileMimeType: String?,
        userCard: LiveVisualCard?,
    ) {
        if (_uiState.value.isEffectivelyOffline) {
            appendLiveMessage(sender = LiveMessageSender.USER, text = displayText, viaVoice = viaVoice, card = userCard)
            speakLocalReply(
                "Offline mode is active. Connect to the internet to analyze images, files, or live video.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        if (!checkEngineReadyOrReportError(aiPrompt)) {
            appendLiveMessage(
                sender = LiveMessageSender.SYSTEM,
                text = _uiState.value.aiError ?: "Gemini API key required.",
            )
            return
        }
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        active = true
        simulating = false
        thinkingNow = true
        speakingNow = false
        lockAfterSpeech = false
        autoResumeAfterSpeech = _uiState.value.settings.autoListenAfterReply
        WakeWordBus.isActiveListeningInApp = true

        val liveInputKind = when {
            userCard != null -> ConsoleEntryKind.VISION
            viaVoice -> ConsoleEntryKind.VOICE_INPUT
            else -> ConsoleEntryKind.TEXT_INPUT
        }
        appendTranscriptLine("You: $displayText")
        recordConsoleEntry(liveInputKind, displayText, isLiveSession = true)
        val syncLiveTurn = vyomHubBridge?.shouldSyncToBackend(displayText)
            ?: com.example.hub.VyomCommandRegistry.shouldSyncToBackend(displayText)
        activeTurnSyncToBackend = syncLiveTurn
        if (syncLiveTurn) {
            vyomHubBridge?.recordUserInput(displayText)
        }
        appendLiveMessage(sender = LiveMessageSender.USER, text = displayText, viaVoice = viaVoice, card = userCard)
        val streamingId = appendLiveMessage(sender = LiveMessageSender.JARVIS, text = "", isStreaming = true)
        activeLiveStreamingMsgId = streamingId

        val hasMultimodal = attachedBitmap != null
        val hasFileAttachment = fileBytes != null && !fileMimeType.isNullOrBlank()
        val decision = buildRoutingDecision(
            rawPrompt = aiPrompt,
            proModeEnabled = _uiState.value.settings.proModeEnabled,
            hasMultimodal = hasMultimodal,
            hasFileAttachment = hasFileAttachment,
            includeHistory = true,
        )

        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.THINKING,
                activeQueryRoute = decision.route,
                lastGroundingSources = emptyList(),
                lastRouteBadge = "",
                lastModelUsed = "",
                lastFailedPrompt = aiPrompt,
                interim = "",
                assistantReply = "",
                aiError = null,
            )
        }
        startSmoothingLoop()

        val isArTurn = attachedBitmap != null && ArCameraVisionEngine.isArScanPrompt(aiPrompt)
        val effectiveAiPrompt = if (isArTurn) {
            ArCameraVisionEngine.buildArVisionPrompt(aiPrompt)
        } else {
            aiPrompt
        }
        if (isArTurn) {
            _uiState.update { it.copy(isArScanning = true, arVisionBoxes = emptyList(), selectedArBoxId = null) }
        }

        aiTurnJob?.cancel()
        aiTurnJob = viewModelScope.launch {
            val useTts = canUseVoiceOutput()
            val speechBuffer = StringBuilder()
            var anyChunkSpoken = false
            if (useTts) beginVoiceStream()

            try {
                if (vyomHubBridge?.shouldCheckBackendBeforeOutput(aiPrompt, decision.useSearchGrounding) == true &&
                    vyomHubBridge?.isConfigured() == true
                ) {
                    vyomHubBridge?.refreshContextBeforeOutput()
                }
                val result = assistantRepo.streamLiveTurn(
                    prompt = effectiveAiPrompt,
                    history = conversationHistory.toList(),
                    context = currentRuntimeContext(),
                    attachedBitmap = attachedBitmap,
                    fileBytes = fileBytes,
                    fileMimeType = fileMimeType,
                    decision = decision,
                    onAttemptReset = {
                        speechBuffer.setLength(0)
                        anyChunkSpoken = false
                        if (useTts) {
                            stopAllVoiceOutput()
                            beginVoiceStream()
                        }
                        updateStreamingLiveMessage(streamingId, "")
                        _uiState.update { it.copy(assistantReply = "") }
                    },
                    onChunk = { delta, accumulated ->
                        updateStreamingLiveMessage(streamingId, accumulated)
                        _uiState.update { it.copy(assistantReply = accumulated) }
                        if (useTts) {
                            speechBuffer.append(delta)
                            val readyChunks = SpeechTextChunker.drainSpeakableChunks(speechBuffer)
                            if (readyChunks.isNotEmpty()) {
                                transitionToSpeaking()
                                readyChunks.forEach { sentence ->
                                    enqueueVoiceChunk(sentence, flushExisting = !anyChunkSpoken)
                                    anyChunkSpoken = true
                                }
                            }
                        }
                    },
                )
                val rawReply = result.text

                thinkingNow = false
                val arExtracted = if (isArTurn) ArCameraVisionEngine.extractFromResponse(rawReply) else null
                val afterArText = arExtracted?.spokenText ?: rawReply
                val a2uiExtracted = if (_uiState.value.settings.generativeHudCardsEnabled) {
                    ZioA2uiSchema.extractFromResponse(afterArText)
                } else {
                    null
                }
                val reply = a2uiExtracted?.spokenText ?: afterArText
                val a2uiDoc = a2uiExtracted?.document
                finalizeStreamingLiveMessage(
                    messageId = streamingId,
                    finalText = SpeechTextChunker.cleanForSpeech(reply),
                    card = a2uiDoc?.let { LiveVisualCard.DynamicHudCard(it) },
                    routeBadge = result.routeBadge,
                    modelName = result.modelName,
                )
                activeLiveStreamingMsgId = null
                if (rawReply.isBlank()) {
                    _uiState.update { it.copy(isArScanning = false) }
                    if (useTts) completeVoiceStream()
                    handleAiFailure("No response received from VYOM.", aiPrompt)
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        activeQueryRoute = result.route,
                        lastGroundingSources = result.sources,
                        lastRouteBadge = result.routeBadge,
                        lastModelUsed = result.modelName,
                        lastFailedPrompt = null,
                        latestA2uiCard = a2uiDoc ?: it.latestA2uiCard,
                        isArScanning = false,
                        arVisionBoxes = arExtracted?.boxes ?: it.arVisionBoxes,
                        selectedArBoxId = arExtracted?.boxes?.firstOrNull()?.id ?: it.selectedArBoxId,
                    )
                }
                appendHistoryWithRetention(displayText, reply)
                val cleanReply = SpeechTextChunker.cleanForSpeech(reply)
                if (syncLiveTurn) {
                    vyomHubBridge?.recordAssistantReply(cleanReply)
                    activeTurnSyncToBackend = false
                }
                appendTranscriptLine("VYOM: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = result.routeBadge,
                    modelName = result.modelName,
                    sourcesCount = result.sources.size,
                    isLiveSession = true,
                )
                playHudSound(HudSoundCue.CONFIRM_TONE)

                if (useTts) {
                    val tail = SpeechTextChunker.flushRemaining(speechBuffer)
                    if (tail != null) {
                        transitionToSpeaking()
                        enqueueVoiceChunk(tail, flushExisting = !anyChunkSpoken)
                    }
                    completeVoiceStream()
                } else {
                    finishTurnWithoutTts()
                }
            } catch (e: TimeoutCancellationException) {
                finalizeStreamingLiveMessage(streamingId, "Timed out waiting for response.")
                activeLiveStreamingMsgId = null
                handleAiFailure("Connection timed out. Please try again.", aiPrompt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finalizeStreamingLiveMessage(streamingId, e.localizedMessage ?: "Unable to reach Gemini right now.")
                activeLiveStreamingMsgId = null
                handleAiFailure(e.localizedMessage ?: "Unable to reach Gemini right now.", aiPrompt)
            }
        }
    }

    private fun sendQueryToAi(
        transcriptDisplay: String,
        aiPrompt: String,
        matchedRule: StandingRule? = null,
        forceSearchGrounding: Boolean = false,
        routeBadgeOverride: String? = null,
        extraContextNote: String? = null,
        skipUserLog: Boolean = false,
        routeTierOverride: QueryRoute? = null,
        thinkingLevelOverride: String? = null,
    ) {
        if (_uiState.value.isEffectivelyOffline) {
            val s = _uiState.value
            val (pct, charging) = adminManager.getBatteryReport()
            val offlineReply = OfflineFallbackResponder.buildReply(
                query = transcriptDisplay,
                batteryPercent = pct,
                charging = charging,
                noteCount = s.savedNotes.size,
                failedUnlockCount = s.securitySnapshot.failedUnlockCount,
                cachedWeatherSummary = s.weatherSnapshot?.toSpokenSummary(),
                manualOfflineForced = s.settings.manualOfflineMode,
                etiquetteConfig = s.settings.etiquette,
            )
            if (!skipUserLog) {
                appendTranscriptLine("You: $transcriptDisplay")
                recordConsoleEntry(
                    kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
                    text = transcriptDisplay,
                )
            }
            speakLocalReply(offlineReply, resumeListeningAfter = s.settings.autoListenAfterReply)
            return
        }
        val effectiveAiPrompt = if (!extraContextNote.isNullOrBlank()) {
            "$aiPrompt\n\n[Refreshed Context]\n$extraContextNote"
        } else {
            aiPrompt
        }
        if (!checkEngineReadyOrReportError(effectiveAiPrompt)) return
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()

        active = true
        simulating = false
        thinkingNow = true
        speakingNow = false
        lockAfterSpeech = false
        autoResumeAfterSpeech = _uiState.value.settings.autoListenAfterReply
        WakeWordBus.isActiveListeningInApp = true
        cancelIdleAutoOffTimer()

        if (!skipUserLog) {
            appendTranscriptLine("You: $transcriptDisplay")
            recordConsoleEntry(
                kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
                text = transcriptDisplay,
            )
            appendLiveMessage(sender = LiveMessageSender.USER, text = transcriptDisplay, viaVoice = lastTurnWasVoice)
        }
        val liveStreamingId = appendLiveMessage(sender = LiveMessageSender.JARVIS, text = "", isStreaming = true).also {
            activeLiveStreamingMsgId = it
        }
        val baseDecision = buildRoutingDecision(
            rawPrompt = effectiveAiPrompt,
            proModeEnabled = _uiState.value.settings.proModeEnabled,
            includeHistory = true,
        )
        val decision = baseDecision.copy(
            route = routeTierOverride ?: baseDecision.route,
            useSearchGrounding = if (forceSearchGrounding) true else baseDecision.useSearchGrounding,
            thinkingLevelOverride = thinkingLevelOverride ?: baseDecision.thinkingLevelOverride,
            reason = when {
                routeTierOverride == QueryRoute.COMPLEX && thinkingLevelOverride == "HIGH" -> "Thinking Brain: DEEP (HIGH)"
                forceSearchGrounding -> "Thinking Brain: BROWSING"
                else -> baseDecision.reason
            },
        )
        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.THINKING,
                activeQueryRoute = decision.route,
                lastGroundingSources = emptyList(),
                lastRouteBadge = routeBadgeOverride.orEmpty(),
                lastModelUsed = "",
                lastFailedPrompt = effectiveAiPrompt,
                interim = "",
                assistantReply = "",
                aiError = null,
            )
        }
        startSmoothingLoop()

        aiTurnJob?.cancel()
        aiTurnJob = viewModelScope.launch {
            val turnStartMs = android.os.SystemClock.elapsedRealtime()
            val useTts = canUseVoiceOutput()
            val speechBuffer = StringBuilder()
            var anyChunkSpoken = false

            if (useTts) {
                beginVoiceStream()
            }

            try {
                val shouldRelay = LanRelayRouter.shouldRelayToDesktop(
                    decision = decision,
                    relayEnabled = _uiState.value.settings.heavyReasoningRelayEnabled,
                    serverRunning = _uiState.value.handoffState.running,
                )
                val relayedResult = if (shouldRelay) {
                    val runtimeCtx = currentRuntimeContext(aiPrompt)
                    val jobId = handoffServer.submitRelayJob(
                        prompt = decision.cleanedPrompt,
                        systemContext = runtimeCtx.recalledMemories.joinToString("; "),
                    )
                    handoffServer.awaitRelayResult(jobId)?.let { r ->
                        _uiState.update { it.copy(assistantReply = r.response) }
                        if (liveStreamingId != null) updateStreamingLiveMessage(liveStreamingId, r.response)
                        StreamedAiResult(
                            text = r.response,
                            route = decision.route,
                            modelName = r.modelLabel,
                        )
                    }
                } else {
                    null
                }

                val checkBackendFirst = vyomHubBridge?.shouldCheckBackendBeforeOutput(
                    aiPrompt,
                    decision.useSearchGrounding,
                ) == true
                val shouldRunViaHub = vyomHubBridge?.isConfigured() == true &&
                    vyomHubBridge?.shouldHandleViaHub(aiPrompt) == true
                val hubResult = if (shouldRunViaHub && relayedResult == null) {
                    try {
                        val hubText = vyomHubBridge!!.runHubTurn(
                            prompt = aiPrompt,
                            checkBackendFirst = checkBackendFirst,
                            userAlreadyRecorded = activeTurnSyncToBackend,
                        )
                        activeTurnSyncToBackend = false
                        _uiState.update { it.copy(assistantReply = hubText) }
                        if (liveStreamingId != null) updateStreamingLiveMessage(liveStreamingId, hubText)
                        StreamedAiResult(
                            text = hubText,
                            route = QueryRoute.FAST,
                            modelName = "vyom-hub · gemini-4-hydrogen",
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Hub turn failed; falling back to direct reply", e)
                        null
                    }
                } else {
                    null
                }

                val result = relayedResult ?: hubResult ?: assistantRepo.streamReply(
                    userMessage = effectiveAiPrompt,
                    history = conversationHistory.toList(),
                    context = currentRuntimeContext(aiPrompt, matchedRule = matchedRule),
                    decision = decision,
                    onAttemptReset = {
                        speechBuffer.setLength(0)
                        anyChunkSpoken = false
                        if (useTts) {
                            stopAllVoiceOutput()
                            beginVoiceStream()
                        }
                        if (liveStreamingId != null) updateStreamingLiveMessage(liveStreamingId, "")
                        _uiState.update { it.copy(assistantReply = "") }
                    },
                    onChunk = { delta, accumulated ->
                        if (liveStreamingId != null) updateStreamingLiveMessage(liveStreamingId, accumulated)
                        _uiState.update { it.copy(assistantReply = accumulated) }
                        if (useTts) {
                            speechBuffer.append(delta)
                            val readyChunks = SpeechTextChunker.drainSpeakableChunks(speechBuffer)
                            if (readyChunks.isNotEmpty()) {
                                transitionToSpeaking()
                                readyChunks.forEach { sentence ->
                                    enqueueVoiceChunk(sentence, flushExisting = !anyChunkSpoken)
                                    anyChunkSpoken = true
                                }
                            }
                        }
                    },
                )
                val rawReply = result.text
                val a2uiExtracted = if (_uiState.value.settings.generativeHudCardsEnabled) {
                    ZioA2uiSchema.extractFromResponse(rawReply)
                } else {
                    null
                }
                val reply = a2uiExtracted?.spokenText ?: rawReply
                val a2uiDoc = a2uiExtracted?.document

                thinkingNow = false
                if (liveStreamingId != null) {
                    finalizeStreamingLiveMessage(
                        messageId = liveStreamingId,
                        finalText = SpeechTextChunker.cleanForSpeech(reply),
                        card = a2uiDoc?.let { LiveVisualCard.DynamicHudCard(it) },
                        routeBadge = if (relayedResult != null) "LAN-RELAY" else result.routeBadge,
                        modelName = result.modelName,
                    )
                    activeLiveStreamingMsgId = null
                }
                if (rawReply.isBlank()) {
                    if (useTts) completeVoiceStream()
                    handleAiFailure("No response received from VYOM.", aiPrompt)
                    return@launch
                }

                val turnLatencyMs = if (result.latencyMs > 0L) {
                    result.latencyMs
                } else {
                    (android.os.SystemClock.elapsedRealtime() - turnStartMs).coerceAtLeast(1L)
                }
                val turnTokens = if (result.totalTokens > 0) {
                    result.totalTokens
                } else {
                    ((effectiveAiPrompt.length + reply.length) / 4).coerceAtLeast(1)
                }
                val mentionedNumber = CommunicationsSafety.extractPhoneFromContext(reply)
                val finalBadge = routeBadgeOverride?.takeIf { it.isNotBlank() }
                    ?: if (relayedResult != null) "LAN-RELAY" else result.routeBadge
                _uiState.update {
                    it.copy(
                        activeQueryRoute = result.route,
                        lastGroundingSources = result.sources,
                        lastRouteBadge = finalBadge,
                        lastModelUsed = result.modelName,
                        lastTurnLatencyMs = turnLatencyMs,
                        sessionEstimatedTokens = it.sessionEstimatedTokens + turnTokens,
                        lastFailedPrompt = null,
                        latestA2uiCard = a2uiDoc ?: it.latestA2uiCard,
                        lastMentionedPlaceOrNumber = mentionedNumber
                            ?: if (decision.cleanedPrompt.contains("restaurant", ignoreCase = true) ||
                                decision.cleanedPrompt.contains("near", ignoreCase = true) ||
                                decision.cleanedPrompt.contains("place", ignoreCase = true)
                            ) {
                                result.sources.firstOrNull()?.title ?: decision.cleanedPrompt
                            } else {
                                it.lastMentionedPlaceOrNumber
                            },
                    )
                }
                appendHistoryWithRetention(decision.cleanedPrompt, reply)

                val cleanReply = SpeechTextChunker.cleanForSpeech(reply)
                captureEpisodicFromTurn(transcriptDisplay, cleanReply)
                if (hubResult == null && activeTurnSyncToBackend) {
                    vyomHubBridge?.recordAssistantReply(cleanReply)
                    activeTurnSyncToBackend = false
                }
                appendTranscriptLine("VYOM: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = finalBadge,
                    modelName = result.modelName,
                    sourcesCount = result.sources.size,
                )
                playHudSound(HudSoundCue.CONFIRM_TONE)

                if (useTts) {
                    val tail = SpeechTextChunker.flushRemaining(speechBuffer)
                    if (tail != null) {
                        transitionToSpeaking()
                        enqueueVoiceChunk(tail, flushExisting = !anyChunkSpoken)
                    } else if (!anyChunkSpoken && cleanReply.isNotBlank()) {
                        transitionToSpeaking()
                        enqueueVoiceChunk(cleanReply, flushExisting = true)
                    }
                    completeVoiceStream()
                } else {
                    finishTurnWithoutTts()
                }
            } catch (e: TimeoutCancellationException) {
                if (liveStreamingId != null) finalizeStreamingLiveMessage(liveStreamingId, "Timed out.")
                activeLiveStreamingMsgId = null
                Log.e(TAG, "Gemini voice turn timed out", e)
                handleAiFailure("Connection timed out. Please try again.", aiPrompt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (liveStreamingId != null) finalizeStreamingLiveMessage(liveStreamingId, e.localizedMessage ?: "Error")
                activeLiveStreamingMsgId = null
                Log.e(TAG, "Gemini voice turn failed", e)
                handleAiFailure(e.localizedMessage ?: "Unable to reach Gemini right now.", aiPrompt)
            }
        }
    }

    private fun isSkillEnabledForCommand(cmd: LocalDeviceCommand): Boolean {
        val s = _uiState.value.settings
        return when (cmd) {
            is LocalDeviceCommand.OpenApp -> s.appLauncherEnabled
            is LocalDeviceCommand.SetTimer, is LocalDeviceCommand.SetAlarm -> s.alarmsTimersEnabled
            LocalDeviceCommand.VolumeUp,
            LocalDeviceCommand.VolumeDown,
            LocalDeviceCommand.VolumeMute,
            LocalDeviceCommand.VolumeUnmute,
            is LocalDeviceCommand.SetVolumePercent,
            LocalDeviceCommand.MediaPlayPause,
            LocalDeviceCommand.MediaNext,
            LocalDeviceCommand.MediaPrevious,
            LocalDeviceCommand.VideoPause,
            LocalDeviceCommand.VideoResume,
            LocalDeviceCommand.VideoNext,
            LocalDeviceCommand.VideoPrevious,
            LocalDeviceCommand.NextShort,
            LocalDeviceCommand.PreviousShort,
            LocalDeviceCommand.ContextualNext,
            LocalDeviceCommand.ContextualPrevious,
            is LocalDeviceCommand.SeekRelative,
            is LocalDeviceCommand.PlayNativeAudio,
            -> s.mediaControlsEnabled
            LocalDeviceCommand.SkipAd,
            LocalDeviceCommand.ToggleFullscreen,
            LocalDeviceCommand.ExitFullscreen,
            LocalDeviceCommand.LikeVideo,
            LocalDeviceCommand.ToggleCaptions,
            LocalDeviceCommand.OpenComments,
            -> s.screenControlEnabled || s.mediaControlsEnabled
            LocalDeviceCommand.MorningBriefing -> s.dailyBriefingEnabled
            is LocalDeviceCommand.CheckWeather -> s.weatherEnabled
            LocalDeviceCommand.ReadNotifications, LocalDeviceCommand.ClearNotifications -> s.notificationReaderEnabled
            LocalDeviceCommand.ExplainClipboard,
            is LocalDeviceCommand.TranslateClipboard,
            LocalDeviceCommand.SaveClipboardToNotes,
            LocalDeviceCommand.SaveClipboardToConsole,
            -> s.smartClipboardEnabled
            LocalDeviceCommand.CallEmergencyBlocked,
            LocalDeviceCommand.CallVoicemail,
            LocalDeviceCommand.CallContextPlace,
            is LocalDeviceCommand.CallBusiness,
            is LocalDeviceCommand.CallContact,
            is LocalDeviceCommand.SendMessage,
            is LocalDeviceCommand.DraftAndSendMessage,
            -> s.callsMessagesEnabled
            is LocalDeviceCommand.SmartHomeControl -> s.smartHomeActionsEnabled
            is LocalDeviceCommand.ScreenAutomation ->
                cmd.action is ScreenAutomationCommand.SearchAndSubmit || s.screenControlEnabled
            is LocalDeviceCommand.RunAppMacro -> s.screenControlEnabled
            else -> true
        }
    }

    private fun executeLocalDeviceCommand(command: LocalDeviceCommand) {
        refreshSecuritySnapshot()
        val autoResume = _uiState.value.settings.autoListenAfterReply
        when (command) {
            is LocalDeviceCommand.CompoundChain -> {
                viewModelScope.launch {
                    ScreenControlBus.resetAbort()
                    for ((index, subCmd) in command.commands.withIndex()) {
                        if (!isActive || ScreenControlBus.abortAllRequested) break
                        executeLocalDeviceCommand(subCmd)
                        if (index < command.commands.size - 1) {
                            delay(650L)
                        }
                    }
                }
            }

            LocalDeviceCommand.LockDevice -> {
                if (!_uiState.value.settings.voiceLockEnabled) {
                    speakLocalReply("Voice screen lock is disabled in Settings.", resumeListeningAfter = autoResume)
                } else if (!adminManager.isAdminActive()) {
                    _uiState.update { it.copy(requestAdminEventId = it.requestAdminEventId + 1) }
                    speakLocalReply(
                        "Device Admin is not active yet. Please tap Activate on the Device Admin prompt.",
                        resumeListeningAfter = false,
                    )
                } else {
                    BiometricCommandGuard.authenticate(
                        context = getApplication(),
                        action = ProtectedCommandAction.DEVICE_ADMIN_LOCKDOWN,
                        config = _uiState.value.settings.biometricGuardConfig,
                        reasonTitle = "Verify to Lock Device",
                        subtitle = "Biometric Command Guard",
                        onAuthorized = {
                            playHudSound(HudSoundCue.LOCKDOWN_ALERT)
                            lockAfterSpeech = true
                            speakLocalReply("Locking your device now.", resumeListeningAfter = false)
                        },
                        onDenied = { msg ->
                            speakLocalReply(msg, resumeListeningAfter = false)
                        },
                    )
                }
            }

            LocalDeviceCommand.OpenAdminSettings -> {
                _uiState.update { it.copy(requestAdminEventId = it.requestAdminEventId + 1) }
                val activeStatus = if (adminManager.isAdminActive()) {
                    "Device Admin is already active."
                } else {
                    "Opening Device Admin activation prompt."
                }
                speakLocalReply(activeStatus, resumeListeningAfter = false)
            }

            LocalDeviceCommand.SecurityAudit -> {
                val snap = adminManager.getSecuritySnapshot()
                adminManager.acknowledgeIntrusionAlert()
                refreshSecuritySnapshot()
                val adminDesc = if (snap.isAdminActive) "active" else "inactive"
                val lockDesc = when (snap.lockComplexity) {
                    LockComplexityLevel.HIGH -> "high strength"
                    LockComplexityLevel.MEDIUM -> "medium strength"
                    LockComplexityLevel.LOW -> "low strength"
                    LockComplexityLevel.SECURED_LEGACY -> "secured"
                    LockComplexityLevel.NONE -> "unsecured"
                }
                val encDesc = when (snap.encryptionState) {
                    EncryptionState.ACTIVE, EncryptionState.PER_USER -> "encrypted"
                    EncryptionState.INACTIVE -> "not encrypted"
                    EncryptionState.UNSUPPORTED -> "standard storage"
                }
                val failDesc = if (snap.failedUnlockCount == 0) {
                    "no failed unlock attempts logged"
                } else {
                    "${snap.failedUnlockCount} failed unlock attempts logged"
                }
                speakLocalReply(
                    "Security diagnostic complete. Device Admin is $adminDesc, screen lock is $lockDesc, storage is $encDesc, and $failDesc.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.IntruderCheck -> {
                val snap = adminManager.getSecuritySnapshot()
                adminManager.acknowledgeIntrusionAlert()
                refreshSecuritySnapshot()
                val text = if (!snap.isAdminActive) {
                    "Intrusion watch requires VYOM Device Admin to be enabled in Settings."
                } else if (snap.failedUnlockCount == 0) {
                    "All clear. Zero failed unlock attempts have been recorded."
                } else {
                    "Alert: ${snap.failedUnlockCount} failed unlock attempts have been logged since your last reset."
                }
                speakLocalReply(text, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ClearIntrusionLog -> {
                adminManager.clearFailedAttemptLog()
                refreshSecuritySnapshot()
                speakLocalReply("Intrusion log cleared.", resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.SetTorch -> {
                val res = adminManager.setTorchEnabled(command.enabled)
                refreshSecuritySnapshot()
                prefs.edit().putBoolean(QuickCallContactsStore.KEY_WIDGET_TORCH_ON, command.enabled).apply()
                ZioControlDeckWidgetProvider.refreshAllWidgets(getApplication())
                val text = if (res.isSuccess) {
                    if (command.enabled) "Flashlight activated." else "Flashlight deactivated."
                } else {
                    "Flashlight hardware is unavailable on this device."
                }
                speakLocalReply(text, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ToggleTorch -> {
                val next = !_uiState.value.securitySnapshot.torchOn
                val res = adminManager.setTorchEnabled(next)
                refreshSecuritySnapshot()
                prefs.edit().putBoolean(QuickCallContactsStore.KEY_WIDGET_TORCH_ON, next).apply()
                ZioControlDeckWidgetProvider.refreshAllWidgets(getApplication())
                val text = if (res.isSuccess) {
                    if (next) "Flashlight activated." else "Flashlight deactivated."
                } else {
                    "Flashlight hardware is unavailable on this device."
                }
                speakLocalReply(text, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.BatteryStatus -> {
                val (pct, charging) = adminManager.getBatteryReport()
                val text = if (pct >= 0) {
                    val stateWord = if (charging) "and currently charging" else "on battery power"
                    "Battery level is at $pct percent, $stateWord."
                } else {
                    "Battery telemetry is unavailable on this device."
                }
                speakLocalReply(text, resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.OpenApp -> {
                if (com.example.hub.VyomHubViewModel.isPcTargetQuery(_uiState.value.lastUserCommand)) {
                    Log.w(TAG, "Blocked local OpenApp(${command.appQuery}) because active command targets PC")
                    speakLocalReply(
                        "I won't open ${command.appQuery} on your phone for a PC command. Make sure PC VYOM is online and VYOM_SECRET is saved in Settings.",
                        resumeListeningAfter = false,
                    )
                    return
                }
                val service = ScreenControlBus.currentService()
                val visualEnabled = _uiState.value.settings.screenControlEnabled &&
                    _uiState.value.settings.agentCursorVisualAppLaunch
                if (service != null && visualEnabled) {
                    val resolvedLabel = capabilities.resolveAppLabel(command.appQuery)
                    if (resolvedLabel == null) {
                        speakLocalReply(
                            "I could not find an installed app matching ${command.appQuery}.",
                            resumeListeningAfter = false,
                        )
                        return
                    }
                    viewModelScope.launch {
                        val result = VisualAppLauncher.launchAppVisually(
                            service = service,
                            rawQuery = command.appQuery,
                            resolvedLabel = resolvedLabel,
                        )
                        _uiState.update { it.copy(screenAutomationStepBanner = result.stepTag) }
                        val spoken = if (result.success) {
                            "Opening ${result.appLabel}."
                        } else {
                            result.message
                        }
                        speakLocalReply(spoken, resumeListeningAfter = false)
                    }
                } else {
                    val launched = capabilities.findAndLaunchApp(command.appQuery)
                    val msg = launched.fold(
                        onSuccess = { appLabel ->
                            AgentCursorController.showTransientAction(
                                badge = "OPENING $appLabel",
                                clickRipple = true,
                            )
                            "Opening $appLabel."
                        },
                        onFailure = { "I could not find an installed app matching ${command.appQuery}." },
                    )
                    speakLocalReply(msg, resumeListeningAfter = false)
                }
            }

            is LocalDeviceCommand.SetTimer -> {
                val ok = capabilities.setTimer(command.durationSeconds, command.label)
                val now = System.currentTimeMillis()
                val timerItem = ActiveTimerSnapshot(
                    id = "timer_$now",
                    label = command.label ?: "Timer",
                    totalSeconds = command.durationSeconds,
                    endsAtMillis = now + command.durationSeconds * 1000L,
                )
                _uiState.update { current ->
                    val pruned = current.activeTimers.filter { it.endsAtMillis > now }
                    current.copy(activeTimers = (pruned + timerItem).takeLast(6))
                }
                val msg = if (ok) {
                    "Timer set for ${formatDuration(command.durationSeconds)}."
                } else {
                    "Timer tracking set for ${formatDuration(command.durationSeconds)}."
                }
                if (_uiState.value.liveState.active && ok) {
                    appendLiveMessage(
                        sender = LiveMessageSender.JARVIS,
                        text = msg,
                        card = LiveVisualCard.TimerCard(
                            label = command.label ?: "Timer",
                            durationSeconds = command.durationSeconds,
                        ),
                    )
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume, skipLiveAppend = _uiState.value.liveState.active && ok)
            }

            is LocalDeviceCommand.SetAlarm -> {
                val ok = capabilities.setAlarm(command.hour24, command.minute)
                val msg = if (ok) {
                    val timeStr = String.format(Locale.US, "%02d:%02d", command.hour24, command.minute)
                    "Alarm configured for $timeStr."
                } else {
                    "No compatible clock app was found to set an alarm."
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.VolumeUp -> {
                val pct = capabilities.adjustMediaVolume(AudioManager.ADJUST_RAISE)
                speakLocalReply("Media volume increased to $pct percent.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.VolumeDown -> {
                val pct = capabilities.adjustMediaVolume(AudioManager.ADJUST_LOWER)
                speakLocalReply("Media volume lowered to $pct percent.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.VolumeMute -> {
                capabilities.setMediaVolumePercent(0)
                speakLocalReply("Media volume muted.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.VolumeUnmute -> {
                val pct = capabilities.unmuteMediaVolume()
                speakLocalReply("Unmuted to $pct percent.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            is LocalDeviceCommand.SetVolumePercent -> {
                val pct = capabilities.setMediaVolumePercent(command.percent)
                speakLocalReply("Media volume set to $pct percent.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.MediaPlayPause -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                speakLocalReply("Toggling media playback.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.MediaNext -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                speakLocalReply("Skipping to next track.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.MediaPrevious -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                speakLocalReply("Returning to previous track.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.VideoPause -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                speakLocalReply("Paused.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.VideoResume -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                speakLocalReply("Resumed.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.VideoNext -> {
                val service = ScreenControlBus.currentService()
                val clicked = service?.tapNextOrPrevVideo(next = true, showHighlight = _uiState.value.settings.showTapHighlight)
                if (clicked?.success != true) {
                    capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                }
                speakLocalReply("Next video.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.VideoPrevious -> {
                val service = ScreenControlBus.currentService()
                val clicked = service?.tapNextOrPrevVideo(next = false, showHighlight = _uiState.value.settings.showTapHighlight)
                if (clicked?.success != true) {
                    capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
                speakLocalReply("Previous video.", resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.NextShort -> {
                val ok = ZioGestureAccessibilityService.performScroll(ScrollDirection.UP, ScrollDistance.FULL)
                speakLocalReply(
                    if (ok) "Next short." else "Enable Accessibility to swipe shorts.",
                    resumeListeningAfter = shouldChainNavFollowUp(command),
                )
            }

            LocalDeviceCommand.PreviousShort -> {
                val ok = ZioGestureAccessibilityService.performScroll(ScrollDirection.DOWN, ScrollDistance.FULL)
                speakLocalReply(
                    if (ok) "Previous short." else "Enable Accessibility to swipe shorts.",
                    resumeListeningAfter = shouldChainNavFollowUp(command),
                )
            }

            LocalDeviceCommand.ContextualNext -> handleContextualNextOrPrevious(isNext = true, command = command)
            LocalDeviceCommand.ContextualPrevious -> handleContextualNextOrPrevious(isNext = false, command = command)

            LocalDeviceCommand.LikeVideo -> {
                val service = ScreenControlBus.currentService()
                val msg = if (service == null) {
                    "Enable VYOM Screen Control to like videos."
                } else {
                    val out = service.tapLikeVideo(_uiState.value.settings.showTapHighlight)
                    if (out.success) "Liked." else out.message
                }
                speakLocalReply(msg, resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.ToggleCaptions -> {
                val service = ScreenControlBus.currentService()
                val msg = if (service == null) {
                    "Enable VYOM Screen Control to toggle captions."
                } else {
                    val out = service.tapToggleCaptions(_uiState.value.settings.showTapHighlight)
                    if (out.success) "Toggled captions." else out.message
                }
                speakLocalReply(msg, resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.OpenComments -> {
                val service = ScreenControlBus.currentService()
                val msg = if (service == null) {
                    "Enable VYOM Screen Control to open comments."
                } else {
                    val out = service.tapOpenComments(_uiState.value.settings.showTapHighlight)
                    if (out.success) "Opened comments." else out.message
                }
                speakLocalReply(msg, resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            is LocalDeviceCommand.SeekRelative -> {
                val service = ScreenControlBus.currentService()
                val activePkg = service?.currentActivePackage().orEmpty()
                val msg = if (service != null && activePkg == com.example.macro.MediaSearchPlayRouter.YOUTUBE_PACKAGE) {
                    val out = service.seekPlayerByDoubleTap(
                        forward = command.forward,
                        seconds = command.seconds,
                        showHighlight = _uiState.value.settings.showTapHighlight,
                    )
                    out.message
                } else {
                    val key = if (command.forward) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND
                    capabilities.dispatchMediaKey(key)
                    if (command.forward) "Skipped forward ${command.seconds} seconds." else "Rewound ${command.seconds} seconds."
                }
                speakLocalReply(msg, resumeListeningAfter = shouldChainNavFollowUp(command))
            }

            LocalDeviceCommand.SkipAd -> {
                val service = ScreenControlBus.currentService()
                if (service == null) {
                    speakLocalReply(
                        "Enable VYOM Screen Control in Accessibility Settings to skip ads automatically.",
                        resumeListeningAfter = shouldChainNavFollowUp(command),
                    )
                } else {
                    val outcome = service.tapSkipAd(_uiState.value.settings.showTapHighlight)
                    speakLocalReply(
                        if (outcome.success) "Skipped the ad." else outcome.message,
                        resumeListeningAfter = shouldChainNavFollowUp(command),
                    )
                }
            }

            LocalDeviceCommand.ToggleFullscreen -> {
                val service = ScreenControlBus.currentService()
                if (service == null) {
                    speakLocalReply(
                        "Enable VYOM Screen Control in Accessibility Settings to toggle fullscreen.",
                        resumeListeningAfter = shouldChainNavFollowUp(command),
                    )
                } else {
                    val outcome = service.tapFullscreen(_uiState.value.settings.showTapHighlight)
                    speakLocalReply(
                        if (outcome.success) "Toggling fullscreen." else outcome.message,
                        resumeListeningAfter = shouldChainNavFollowUp(command),
                    )
                }
            }

            LocalDeviceCommand.ExitFullscreen -> {
                val service = ScreenControlBus.currentService()
                if (service == null) {
                    speakLocalReply(
                        "Enable VYOM Screen Control in Accessibility Settings to exit fullscreen.",
                        resumeListeningAfter = shouldChainNavFollowUp(command),
                    )
                } else {
                    val outcome = service.tapExitFullscreen(_uiState.value.settings.showTapHighlight)
                    speakLocalReply(
                        if (outcome.success) "Exiting fullscreen." else outcome.message,
                        resumeListeningAfter = shouldChainNavFollowUp(command),
                    )
                }
            }

            is LocalDeviceCommand.PlayNativeAudio -> {
                val ok = EverydayDeviceActions.playNativeAudioOnApp(
                    context = getApplication(),
                    query = command.query,
                    targetPackage = command.targetPackage,
                )
                speakLocalReply(
                    if (ok) "Playing ${command.query} on ${command.appName}." else "Unable to start ${command.appName}.",
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.OpenWifiSettings -> {
                val ok = capabilities.openWifiPanel()
                speakLocalReply(
                    if (ok) "Opening internet and Wi-Fi panel." else "Unable to open Wi-Fi panel.",
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.OpenBluetoothSettings -> {
                val ok = capabilities.openBluetoothSettings()
                speakLocalReply(
                    if (ok) "Opening Bluetooth settings." else "Unable to open Bluetooth settings.",
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.TimeNow -> {
                val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
                speakLocalReply("It is currently $time.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.DateNow -> {
                val date = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US).format(Date())
                speakLocalReply("Today is $date.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.MorningBriefing -> {
                speakLocalReply(buildDailyBriefingText(), resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.RememberNote -> {
                addMemoryNote(command.note)
                playHudSound(HudSoundCue.CONFIRM_TONE)
                val msg = "Saved to memory: ${command.note}"
                if (_uiState.value.liveState.active) {
                    appendLiveMessage(
                        sender = LiveMessageSender.JARVIS,
                        text = msg,
                        card = LiveVisualCard.NoteCard(content = command.note),
                    )
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume, skipLiveAppend = _uiState.value.liveState.active)
            }

            LocalDeviceCommand.RecallNotes -> {
                val localNotes = _uiState.value.savedNotes
                val hubMemories = vyomHubBridge?.takeIf { it.isConfigured() }?.getSharedMemories().orEmpty()
                val notes = (localNotes + hubMemories).distinct()
                val msg = if (notes.isEmpty()) {
                    "Your personal memory bank is currently empty."
                } else {
                    "You asked me to remember ${notes.size} " +
                        (if (notes.size == 1) "item: " else "items: ") +
                        notes.joinToString(". ")
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ClearNotes -> {
                BiometricCommandGuard.authenticate(
                    context = getApplication(),
                    action = ProtectedCommandAction.WIPE_MEMORY_VAULT,
                    config = _uiState.value.settings.biometricGuardConfig,
                    reasonTitle = "Verify to Wipe Memory Notes",
                    subtitle = "Clears saved notes vault",
                    onAuthorized = {
                        clearMemoryNotes()
                        speakLocalReply("All personal memory notes have been cleared.", resumeListeningAfter = autoResume)
                    },
                    onDenied = { msg ->
                        speakLocalReply(msg, resumeListeningAfter = false)
                    },
                )
            }

            is LocalDeviceCommand.CheckWeather -> {
                refreshWeather(cityOverride = command.cityQuery, speakResult = true)
            }

            is LocalDeviceCommand.NavigateTo -> {
                val ok = openMapsNavigation(command.destination)
                val msg = if (ok) "Launching navigation to ${command.destination}." else "No compatible maps app was found."
                if (_uiState.value.liveState.active) {
                    appendLiveMessage(
                        sender = LiveMessageSender.JARVIS,
                        text = msg,
                        card = if (ok) LiveVisualCard.MapCard(destination = command.destination) else null,
                    )
                }
                speakLocalReply(msg, resumeListeningAfter = false, skipLiveAppend = _uiState.value.liveState.active)
            }

            LocalDeviceCommand.ReadNotifications -> {
                speakLocalReply(buildNotificationCatchUpText(), resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ClearNotifications -> {
                clearNotificationsFeed()
                speakLocalReply("Cleared the captured notification feed.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ExplainClipboard -> {
                executeClipboardExplain()
            }

            is LocalDeviceCommand.TranslateClipboard -> {
                executeClipboardTranslate(command.targetLanguage)
            }

            LocalDeviceCommand.SaveClipboardToNotes -> {
                executeClipboardSave()
            }

            LocalDeviceCommand.SaveClipboardToConsole -> {
                executeClipboardSaveToConsole()
            }

            LocalDeviceCommand.OpenDeskDock -> {
                playHudSound(HudSoundCue.CONFIRM_TONE)
                openDeskDock()
                speakLocalReply("Entering Desk Dock nightstand mode.", resumeListeningAfter = false)
            }

            is LocalDeviceCommand.EnableBusyMode -> {
                setBusyModeEnabled(true)
                val ctx = command.context?.trim().orEmpty()
                if (ctx.isNotEmpty()) setBusyContext(ctx)
                val activeCtx = ctx.ifEmpty { _uiState.value.settings.busyContext }
                playHudSound(HudSoundCue.CONFIRM_TONE)
                val reply = if (activeCtx.isNotBlank()) {
                    "Busy focus filter enabled for $activeCtx. Non-urgent alerts will be silenced in summaries."
                } else {
                    "Busy focus filter enabled. Non-urgent alerts will be silenced in summaries."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.DisableBusyMode -> {
                setBusyModeEnabled(false)
                playHudSound(HudSoundCue.CONFIRM_TONE)
                speakLocalReply("Busy focus filter disabled. All notifications will be included in catch-up summaries.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.EnableOfflineMode -> {
                setManualOfflineMode(true)
                playHudSound(HudSoundCue.CONFIRM_TONE)
                speakLocalReply("Offline fallback mode enabled. Core device commands remain active locally.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.DisableOfflineMode -> {
                setManualOfflineMode(false)
                playHudSound(HudSoundCue.CONFIRM_TONE)
                val statusMsg = if (_uiState.value.isNetworkOnline) {
                    "Online mode restored. Cloud AI responses are active again."
                } else {
                    "Manual offline override cleared, though no internet connection is currently detected."
                }
                speakLocalReply(statusMsg, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.StartDesktopHandoff -> {
                val ok = startDesktopHandoff()
                val info = _uiState.value.handoffState
                val reply = if (ok) {
                    playHudSound(HudSoundCue.CONFIRM_TONE)
                    "Desktop handoff server is live. Open Desktop Handoff in Settings to copy the companion link for port ${info.port}."
                } else {
                    "Unable to start the desktop handoff server: ${info.error ?: "port unavailable"}."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.StopDesktopHandoff -> {
                stopDesktopHandoff()
                playHudSound(HudSoundCue.CONFIRM_TONE)
                speakLocalReply("Desktop handoff server stopped.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.OpenLiveMode -> {
                enterLiveMode()
                speakLocalReply("Live voice mode engaged.", resumeListeningAfter = true, skipLiveAppend = true)
            }

            LocalDeviceCommand.CloseLiveMode -> {
                exitLiveMode()
                speakLocalReply("Exiting live voice mode.", resumeListeningAfter = false, skipLiveAppend = true)
            }

            LocalDeviceCommand.StartHandsFreeMode -> {
                val app = getApplication<Application>()
                // Always enable & persist Extra Air Gestures alongside Air Hand Mouse.
                prefs.edit().putBoolean(KEY_AIR_MOUSE_EXTRA_GESTURES, true).apply()
                _uiState.update {
                    it.copy(settings = it.settings.copy(airHandMouseExtraGesturesEnabled = true))
                }
                val s = _uiState.value.settings
                AirHandMouseController.updateConfig(
                    smoothingAlpha = s.airHandMouseSmoothingAlpha,
                    pinchThreshold = s.airHandMousePinchThreshold,
                    extraGesturesEnabled = true,
                    powerOffSign = s.airHandMousePowerOffSign,
                    noHandIdleTimeoutSeconds = s.airHandMouseNoHandIdleTimeoutSec,
                    context = app,
                )
                val hasCam = hasCameraPermission()
                val hasOverlay = hasOverlayPermission()
                if (!hasCam && !hasOverlay) {
                    speakLocalReply(
                        "Hands-free mode needs Camera and Display over other apps permissions in Settings.",
                        resumeListeningAfter = autoResume,
                    )
                } else if (!hasCam) {
                    speakLocalReply(
                        "Hands-free mode needs Camera permission to track your hand gestures.",
                        resumeListeningAfter = autoResume,
                    )
                } else if (!hasOverlay) {
                    speakLocalReply(
                        "Hands-free mode needs Display over other apps permission to show the air cursor.",
                        resumeListeningAfter = autoResume,
                    )
                } else if (AirHandMouseController.state.value.running && AirHandMouseController.state.value.extraGesturesEnabled) {
                    AirHandMouseController.promoteRunningServiceToLive(app, forceExtraGestures = true)
                    playHudSound(HudSoundCue.CONFIRM_TONE)
                    speakLocalReply(
                        "Hands-free mode is already active with Air Hand Mouse and Extra Air Gestures.",
                        resumeListeningAfter = autoResume,
                    )
                } else {
                    val started = AirHandMouseController.startAirHandMouse(
                        context = app,
                        forWakeWindow = false,
                        forceExtraGestures = true,
                    )
                    if (started) {
                        playHudSound(HudSoundCue.CONFIRM_TONE)
                        val msg = if (HandLandmarkerModelManager.isModelReady(app)) {
                            "Hands-free mode engaged. Air Hand Mouse and Extra Air Gestures are now active."
                        } else {
                            "Hands-free mode enabled with both hand gesture sets. Downloading the hand tracking model now."
                        }
                        speakLocalReply(msg, resumeListeningAfter = autoResume)
                    } else {
                        val reason = AirHandMouseController.state.value.statusText.ifBlank {
                            "Unable to start hands-free mode on this device."
                        }
                        speakLocalReply(reason, resumeListeningAfter = autoResume)
                    }
                }
            }

            LocalDeviceCommand.StopHandsFreeMode -> {
                val app = getApplication<Application>()
                AirHandMouseController.stopAirHandMouse(app)
                playHudSound(HudSoundCue.CONFIRM_TONE)
                speakLocalReply("Hands-free mode stopped.", resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.AddCalendarEvent -> {
                val ok = openCalendarEvent(command.title)
                val msg = if (ok) {
                    "Opening Calendar to schedule: ${command.title}."
                } else {
                    "Unable to open Calendar app on this device."
                }
                if (_uiState.value.liveState.active) {
                    appendLiveMessage(
                        sender = LiveMessageSender.JARVIS,
                        text = msg,
                        card = LiveVisualCard.CalendarCard(title = command.title),
                    )
                }
                speakLocalReply(msg, resumeListeningAfter = false, skipLiveAppend = _uiState.value.liveState.active)
            }

            is LocalDeviceCommand.AddTask -> {
                val created = addTask(command.title)
                val msg = if (created != null) {
                    playHudSound(HudSoundCue.CONFIRM_TONE)
                    "Task added: ${created.title}."
                } else {
                    "Unable to add an empty task."
                }
                if (_uiState.value.liveState.active && created != null) {
                    appendLiveMessage(
                        sender = LiveMessageSender.JARVIS,
                        text = msg,
                        card = LiveVisualCard.TaskCard(
                            taskId = created.id,
                            title = created.title,
                            completed = created.completed,
                        ),
                    )
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume, skipLiveAppend = _uiState.value.liveState.active && created != null)
            }

            LocalDeviceCommand.ListTasks -> {
                val tasks = _uiState.value.tasks
                val open = tasks.filterNot { it.completed }
                val msg = if (tasks.isEmpty()) {
                    "Your task list is empty."
                } else if (open.isEmpty()) {
                    "All ${tasks.size} tasks are complete."
                } else {
                    "You have ${open.size} open " + (if (open.size == 1) "task: " else "tasks: ") +
                        open.joinToString(". ") { it.title }
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.CompleteTask -> {
                val target = _uiState.value.tasks.firstOrNull {
                    !it.completed && it.title.contains(command.query, ignoreCase = true)
                }
                val msg = if (target != null) {
                    toggleTaskDone(target.id)
                    playHudSound(HudSoundCue.CONFIRM_TONE)
                    "Marked done: ${target.title}."
                } else {
                    "I could not find an open task matching ${command.query}."
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ClearTasks -> {
                clearTasks()
                speakLocalReply("All tasks have been cleared.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.CallEmergencyBlocked -> {
                speakLocalReply(
                    "For safety, VYOM cannot place emergency calls. Please use your device's regular Phone app directly.",
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.CallVoicemail -> {
                handleVoiceCallCommand(target = null, typeFilter = PhoneTypeFilter.ANY, isVoicemail = true)
            }

            LocalDeviceCommand.CallContextPlace -> {
                handleContextCallCommand()
            }

            is LocalDeviceCommand.CallBusiness -> {
                handleBusinessCallCommand(command.query)
            }

            is LocalDeviceCommand.CallContact -> {
                handleVoiceCallCommand(target = command.target, typeFilter = command.typeFilter, isVoicemail = false)
            }

            is LocalDeviceCommand.SendMessage -> {
                val isVip = isVipRecipient(command.recipient)
                if (isVip) {
                    BiometricCommandGuard.authenticate(
                        context = getApplication(),
                        action = ProtectedCommandAction.MESSAGE_VIP_CONTACT,
                        config = _uiState.value.settings.biometricGuardConfig,
                        reasonTitle = "Verify VIP Message",
                        subtitle = "Sending to ${command.recipient}",
                        onAuthorized = { handleSendMessageCommand(command.recipient, command.body, command.appHint) },
                        onDenied = { msg -> speakLocalReply(msg, resumeListeningAfter = false) },
                    )
                } else {
                    handleSendMessageCommand(command.recipient, command.body, command.appHint)
                }
            }

            is LocalDeviceCommand.DraftAndSendMessage -> {
                val isVip = isVipRecipient(command.recipient)
                if (isVip) {
                    BiometricCommandGuard.authenticate(
                        context = getApplication(),
                        action = ProtectedCommandAction.MESSAGE_VIP_CONTACT,
                        config = _uiState.value.settings.biometricGuardConfig,
                        reasonTitle = "Verify VIP Message Draft",
                        subtitle = "Composing to ${command.recipient}",
                        onAuthorized = { handleDraftAndSendMessageCommand(command.recipient, command.instruction, command.appHint) },
                        onDenied = { msg -> speakLocalReply(msg, resumeListeningAfter = false) },
                    )
                } else {
                    handleDraftAndSendMessageCommand(command.recipient, command.instruction, command.appHint)
                }
            }

            is LocalDeviceCommand.OpenAndroidSettings -> {
                val ok = EverydayDeviceActions.openSystemSettings(getApplication(), command.target)
                speakLocalReply(
                    if (ok) "Opening ${command.target.label}." else "Unable to open ${command.target.label}.",
                    resumeListeningAfter = false,
                )
            }

            is LocalDeviceCommand.TravelTimeTo -> {
                val commuteHint = ProactiveCommuteHelper.buildCommuteStatus(
                    destination = command.destination,
                    weather = _uiState.value.weatherSnapshot,
                )
                val launched = openMapsNavigation(command.destination)
                val msg = if (launched) {
                    "$commuteHint Opening Maps to check live travel time."
                } else {
                    commuteHint
                }
                speakLocalReply(msg, resumeListeningAfter = false)
            }

            is LocalDeviceCommand.AddReminder -> {
                val created = addTask(command.title)
                if (created != null) {
                    playHudSound(HudSoundCue.CONFIRM_TONE)
                    if (_uiState.value.liveState.active) {
                        appendLiveMessage(
                            sender = LiveMessageSender.JARVIS,
                            text = "Reminder saved: ${created.title}.",
                            card = LiveVisualCard.TaskCard(created.id, created.title, created.completed),
                        )
                    }
                    speakLocalReply(
                        "Reminder set: ${created.title}.",
                        resumeListeningAfter = autoResume,
                        skipLiveAppend = _uiState.value.liveState.active,
                    )
                } else {
                    speakLocalReply("Tell me what you want to be reminded about.", resumeListeningAfter = autoResume)
                }
            }

            is LocalDeviceCommand.TakePhoto -> {
                val ok = EverydayDeviceActions.openCameraCapture(getApplication(), command.isSelfie)
                speakLocalReply(
                    if (ok) {
                        if (command.isSelfie) "Opening front camera for a selfie." else "Opening Camera."
                    } else {
                        "No compatible Camera app was found on this device."
                    },
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.IdentifySong -> {
                val fromNotif = EverydayDeviceActions.findPlayingMediaFromNotifications(_uiState.value.notifications)
                if (fromNotif != null) {
                    speakLocalReply(fromNotif, resumeListeningAfter = autoResume)
                } else {
                    val launched = EverydayDeviceActions.launchSongRecognition(getApplication())
                    speakLocalReply(
                        if (launched) "Opening song recognition." else "Unable to launch song recognition on this device.",
                        resumeListeningAfter = false,
                    )
                }
            }

            is LocalDeviceCommand.SmartHomeControl -> {
                val launched = EverydayDeviceActions.launchSmartHomeApp(getApplication())
                val msg = if (launched) {
                    "Opening Google Home to run: ${command.rawCommand}."
                } else {
                    "Smart home device control requires the Google Home app or linked smart home integration."
                }
                speakLocalReply(msg, resumeListeningAfter = false)
            }

            is LocalDeviceCommand.SearchEmails -> {
                val emailAlerts = EverydayDeviceActions.findEmailNotifications(_uiState.value.notifications, command.query)
                val launched = EverydayDeviceActions.openGmailAppOrSearch(getApplication(), command.query)
                val msg = if (emailAlerts.isNotEmpty()) {
                    val preview = emailAlerts.take(3).joinToString("; ") {
                        "${it.title}: ${it.body}".take(90)
                    }
                    "Found ${emailAlerts.size} recent email alerts: $preview. Opening Gmail."
                } else if (launched) {
                    if (!command.query.isNullOrBlank()) {
                        "Searching Gmail for ${command.query}."
                    } else {
                        "Opening Gmail."
                    }
                } else {
                    "No compatible email app was found."
                }
                speakLocalReply(msg, resumeListeningAfter = false)
            }

            is LocalDeviceCommand.DriveAction -> {
                if (command.pickFromDrive) {
                    _uiState.update { it.copy(requestDrivePickerEventId = it.requestDrivePickerEventId + 1) }
                    speakLocalReply("Opening file picker for Google Drive.", resumeListeningAfter = false)
                } else {
                    val ok = EverydayDeviceActions.openGoogleDriveOrSearch(getApplication(), command.query)
                    val msg = if (ok) {
                        if (!command.query.isNullOrBlank()) "Searching Google Drive for ${command.query}." else "Opening Google Drive."
                    } else {
                        "Unable to open Google Drive."
                    }
                    speakLocalReply(msg, resumeListeningAfter = false)
                }
            }

            is LocalDeviceCommand.AddShoppingItems -> {
                addShoppingItems(command.items)
                playHudSound(HudSoundCue.CONFIRM_TONE)
                speakLocalReply(
                    "Added ${command.items.joinToString(", ")} to your shopping list.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.ReadShoppingList -> {
                val list = _uiState.value.shoppingList
                val msg = if (list.isEmpty()) {
                    "Your shopping list is currently empty."
                } else {
                    "On your shopping list: ${list.joinToString(", ")}."
                }
                speakLocalReply(msg, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ClearShoppingList -> {
                clearShoppingList()
                speakLocalReply("Cleared your shopping list.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.OpenKeep -> {
                val ok = EverydayDeviceActions.openGoogleKeep(getApplication())
                speakLocalReply(
                    if (ok) "Opening Google Keep." else "Unable to open Google Keep.",
                    resumeListeningAfter = false,
                )
            }

            is LocalDeviceCommand.PlayYouTubeMusic -> {
                val ok = EverydayDeviceActions.playMusicOnYouTubeMusic(getApplication(), command.query)
                speakLocalReply(
                    if (ok) "Playing ${command.query} on YouTube Music." else "Unable to open YouTube Music.",
                    resumeListeningAfter = false,
                )
            }

            is LocalDeviceCommand.SearchTravel -> {
                val url = EverydayDeviceActions.openTravelSearch(getApplication(), command.kind, command.query)
                if (_uiState.value.liveState.active) {
                    appendLiveMessage(
                        sender = LiveMessageSender.JARVIS,
                        text = "Searching Google ${command.kind.label} for ${command.query}.",
                        card = LiveVisualCard.MediaCard(
                            title = "${command.kind.label}: ${command.query}",
                            subtitle = "Google Travel",
                            url = url,
                            kind = MediaKind.FILE,
                        ),
                    )
                }
                speakLocalReply(
                    "Searching Google ${command.kind.label} for ${command.query}.",
                    resumeListeningAfter = false,
                    skipLiveAppend = _uiState.value.liveState.active,
                )
            }

            is LocalDeviceCommand.SearchYouTube -> {
                val ok = EverydayDeviceActions.openYouTubeQuery(getApplication(), command.query)
                speakLocalReply(
                    if (ok) "Searching YouTube for ${command.query}." else "Unable to open YouTube.",
                    resumeListeningAfter = false,
                )
            }

            is LocalDeviceCommand.SearchWeb -> {
                val ok = EverydayDeviceActions.openWebSearch(getApplication(), command.query)
                speakLocalReply(
                    if (ok) "Searching the web for ${command.query}." else "Unable to open web search.",
                    resumeListeningAfter = false,
                )
            }

            is LocalDeviceCommand.AskAboutScreen -> {
                requestScreenAwarenessAnalysis(command.instruction)
            }

            is LocalDeviceCommand.ScreenAutomation -> {
                executeScreenAutomation(command.action)
            }

            is LocalDeviceCommand.RunAppMacro -> {
                executeAppMacro(command.request)
            }

            is LocalDeviceCommand.ChangeVoiceTo -> {
                val matched = GeminiVoiceCatalog.findVoice(command.voiceName)
                val voiceToSet = matched?.name ?: command.voiceName
                setActiveVoiceName(voiceToSet)
                val reply = if (matched != null) {
                    "Voice changed to ${matched.name}, ${matched.styleTag} delivery."
                } else {
                    "Voice set to $voiceToSet."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.SwitchToMaleVoice -> {
                val male = GeminiVoiceCatalog.randomVoice(VoiceGender.MALE)
                setActiveVoiceName(male.name)
                speakLocalReply(
                    "Switched to male voice: ${male.name}, ${male.styleTag}.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.SwitchToFemaleVoice -> {
                val female = GeminiVoiceCatalog.randomVoice(VoiceGender.FEMALE)
                setActiveVoiceName(female.name)
                speakLocalReply(
                    "Switched to female voice: ${female.name}, ${female.styleTag}.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.SwitchToRandomVoice -> {
                val rand = GeminiVoiceCatalog.randomVoice()
                setActiveVoiceName(rand.name)
                speakLocalReply(
                    "Switched to ${rand.name} (${rand.gender.label}, ${rand.styleTag}).",
                    resumeListeningAfter = autoResume,
                )
            }

            is LocalDeviceCommand.SwitchVoiceStyleTo -> {
                val preset = VoiceStyleDeliveryEngine.findPreset(command.styleNameOrPreset)
                    ?: VoiceStyleDeliveryEngine.defaultPreset()
                setActiveStylePreset(preset.id)
                speakLocalReply(
                    "Switched to ${preset.name} mode.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.ResetVoiceStyle -> {
                resetVoiceStyleToDefault()
                speakLocalReply(
                    "Voice style reset to default British Butler mode.",
                    resumeListeningAfter = autoResume,
                )
            }

            is LocalDeviceCommand.SetAutoReplyEnabled -> {
                val targetMode = if (command.enabled) {
                    val cur = _uiState.value.settings.autoReply.mode
                    if (cur == AutoReplyMode.OFF) AutoReplyMode.SMART_TEMPLATE else cur
                } else {
                    AutoReplyMode.OFF
                }
                setAutoReplyMode(targetMode)
                val ack = RespectEtiquetteEngine.acknowledgment(_uiState.value.settings.etiquette)
                speakLocalReply(
                    if (command.enabled) "$ack Smart auto-reply is now active." else "$ack Smart auto-reply is turned off.",
                    resumeListeningAfter = autoResume,
                )
            }

            is LocalDeviceCommand.SetAutoReplyTemplate -> {
                setAutoReplyTemplate(command.template)
                val ack = RespectEtiquetteEngine.acknowledgment(_uiState.value.settings.etiquette)
                speakLocalReply(
                    "$ack Auto-reply message updated to: ${command.template}",
                    resumeListeningAfter = autoResume,
                )
            }

            is LocalDeviceCommand.SetEarbudReadoutEnabled -> {
                setEarbudReadoutEnabled(command.enabled)
                val ack = RespectEtiquetteEngine.acknowledgment(_uiState.value.settings.etiquette)
                speakLocalReply(
                    if (command.enabled) "$ack Earbud message readout is now enabled." else "$ack Earbud message readout is turned off.",
                    resumeListeningAfter = autoResume,
                )
            }

            is LocalDeviceCommand.SetUserHonorific -> {
                setEtiquetteHonorific(command.honorific)
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                speakLocalReply(
                    "Right away. I will address you as $title from now on.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.SetRespectfulMode -> {
                setEtiquetteRespectLevel(RespectLevel.ULTRA_RESPECTFUL)
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                speakLocalReply(
                    "At your service, $title. Ultra-respectful loyal butler mode is now engaged.",
                    resumeListeningAfter = autoResume,
                )
            }

            LocalDeviceCommand.ReadAutoReplyHistory -> {
                val summary = AutoReplyEngine.formatReplyHistorySpeech(
                    entries = _uiState.value.replyHistory,
                    etiquette = _uiState.value.settings.etiquette,
                )
                speakLocalReply(summary, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.WhatDoYouRemember -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                val facts = _uiState.value.episodicMemories
                    .sortedWith(compareByDescending<EpisodicMemory> { it.pinned }.thenByDescending { it.importance })
                    .take(5)
                val reply = if (facts.isEmpty()) {
                    "I haven't saved any long-term memories about you yet, $title."
                } else {
                    "Here is what I remember about you, $title: " + facts.joinToString(". ") { it.fact } + "."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.ForgetMemory -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                val normTopic = command.topic.trim().lowercase(Locale.US)
                val runForget = {
                    val removed = forgetMemoriesMatching(command.topic)
                    val reply = if (removed > 0) {
                        "Done, $title. I forgot $removed saved ${if (removed == 1) "fact" else "facts"} about ${command.topic}."
                    } else {
                        "I couldn't find any saved memory about ${command.topic}, $title."
                    }
                    speakLocalReply(reply, resumeListeningAfter = autoResume)
                }
                if (normTopic in setOf("all", "everything", "all memories", "memory vault")) {
                    BiometricCommandGuard.authenticate(
                        context = getApplication(),
                        action = ProtectedCommandAction.WIPE_MEMORY_VAULT,
                        config = _uiState.value.settings.biometricGuardConfig,
                        reasonTitle = "Verify Memory Wipe",
                        subtitle = "Clears saved VYOM memories",
                        onAuthorized = runForget,
                        onDenied = { msg -> speakLocalReply(msg, resumeListeningAfter = false) },
                    )
                } else {
                    runForget()
                }
            }

            LocalDeviceCommand.StartFreshChat -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                startFreshChat()
                speakLocalReply("Fresh conversation started, $title. Your long-term memory remains intact.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ContinueLastChat -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                val loaded = continueLastArchivedChat()
                val reply = if (loaded) {
                    "Resuming our last conversation now, $title."
                } else {
                    "There is no previous conversation to continue yet, $title."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ReadCustomPrompt -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                val custom = _uiState.value.settings.customMasterPrompt.trim()
                val enabled = _uiState.value.settings.applyCustomPromptEnabled
                val reply = when {
                    custom.isEmpty() -> "You haven't set a Custom Master Prompt yet, $title."
                    !enabled -> "Your Custom Master Prompt is saved but currently paused, $title. It says: $custom"
                    else -> "Your active Custom Master Prompt says, $title: $custom"
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ListSavedRules -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                val rules = _uiState.value.standingRules
                val reply = if (rules.isEmpty()) {
                    "You don't have any standing rules saved yet, $title."
                } else {
                    val activeRules = rules.filter { it.enabled }.take(6)
                    if (activeRules.isEmpty()) {
                        "You have ${rules.size} saved rules, all currently turned off, $title."
                    } else {
                        "Your active rules, $title: " + activeRules.joinToString(". ") { r ->
                            "Whenever you say ${r.trigger}, I will ${r.actionOrReply}"
                        } + "."
                    }
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.DeleteRule -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                val removed = deleteStandingRuleByTrigger(command.trigger)
                val reply = if (removed > 0) {
                    "Done, $title. I removed the rule for ${command.trigger}."
                } else {
                    "I couldn't find a saved rule matching ${command.trigger}, $title."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.ClearChatHistoryKeepMemory -> {
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                clearChatHistoryKeepMemory()
                speakLocalReply(
                    "Chat history cleared, $title. Your Custom Master Prompt, saved memories, and standing rules are all safe.",
                    resumeListeningAfter = autoResume,
                )
            }

            is LocalDeviceCommand.SummarizeUnreadNotifications -> {
                runNotificationDigest(appFilter = command.appFilter, speakAloud = true)
            }

            is LocalDeviceCommand.StartFocusGuard -> {
                startFocusGuardSession(minutes = command.minutes)
                _navigateFocusGuardEvents.tryEmit(Unit)
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                speakLocalReply(
                    "Study Guard active for ${command.minutes} minutes, $title. Distracting apps will be paused.",
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.StopFocusGuard -> {
                stopFocusGuardSession()
                val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
                speakLocalReply("Study Guard stopped, $title.", resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.StartInterpreterMode -> {
                liveInterpreterEngine.configureLanguages(command.sourceLanguage, command.targetLanguage)
                _navigateInterpreterEvents.tryEmit(Unit)
                val st = liveInterpreterEngine.state.value
                speakLocalReply(
                    "Live Interpreter ready: ${st.userLanguage.displayName} and ${st.partnerLanguage.displayName}.",
                    resumeListeningAfter = false,
                )
            }

            LocalDeviceCommand.OpenDocumentStudyBuddy -> {
                _navigateDocBuddyEvents.tryEmit(Unit)
                speakLocalReply("Opening Document Study Buddy.", resumeListeningAfter = false)
            }

            LocalDeviceCommand.SummarizeDocument -> {
                if (!DocumentStudyEngine.state.value.loaded) {
                    _navigateDocBuddyEvents.tryEmit(Unit)
                    speakLocalReply("Please select a PDF or text file in Document Study Buddy first.", resumeListeningAfter = false)
                } else {
                    summarizeActiveDocument(speakResult = true)
                }
            }

            is LocalDeviceCommand.ExplainDocumentPage -> {
                if (!DocumentStudyEngine.state.value.loaded) {
                    _navigateDocBuddyEvents.tryEmit(Unit)
                    speakLocalReply("Please open a document first so I can explain page ${command.pageNumber}.", resumeListeningAfter = false)
                } else {
                    explainDocumentPage(command.pageNumber, speakResult = true)
                }
            }

            is LocalDeviceCommand.ReadDocumentAloud -> {
                if (!DocumentStudyEngine.state.value.loaded) {
                    _navigateDocBuddyEvents.tryEmit(Unit)
                    speakLocalReply("No document loaded yet.", resumeListeningAfter = false)
                } else {
                    val passage = DocumentStudyEngine.getReadAloudText(command.pageNumber)
                    speakLocalReply(passage, resumeListeningAfter = autoResume)
                }
            }

            LocalDeviceCommand.QuizDocument -> {
                if (!DocumentStudyEngine.state.value.loaded) {
                    _navigateDocBuddyEvents.tryEmit(Unit)
                    speakLocalReply("Open a study document first to begin a quiz.", resumeListeningAfter = false)
                } else {
                    _navigateDocBuddyEvents.tryEmit(Unit)
                    startDocumentQuiz(speakFirstQuestion = true)
                }
            }

            is LocalDeviceCommand.SendPcRemote -> {
                if (command.type == PcRemoteCommandType.LOCK_PC) {
                    BiometricCommandGuard.authenticate(
                        context = getApplication(),
                        action = ProtectedCommandAction.LOCK_PC_HANDOFF,
                        config = _uiState.value.settings.biometricGuardConfig,
                        reasonTitle = "Verify to Lock Remote PC",
                        subtitle = "Biometric Command Guard",
                        onAuthorized = {
                            val msg = dispatchPcRemoteCommand(command.type, command.payload)
                            speakLocalReply(msg, resumeListeningAfter = autoResume)
                        },
                        onDenied = { msg -> speakLocalReply(msg, resumeListeningAfter = false) },
                    )
                } else {
                    val msg = dispatchPcRemoteCommand(command.type, command.payload)
                    speakLocalReply(msg, resumeListeningAfter = autoResume)
                }
            }

            is LocalDeviceCommand.StartRambleDictation -> {
                startRambleDictation(command.style)
            }

            is LocalDeviceCommand.ScanCameraAr -> {
                startArCameraScan(command.prompt)
            }

            LocalDeviceCommand.OpenFloatingBubble -> {
                dockAsFloatingBubble()
            }
        }
    }

    private fun executeAppMacro(request: AppMacroRequest) {
        if (com.example.hub.VyomHubViewModel.isPcTargetQuery(_uiState.value.lastUserCommand)) {
            Log.w(TAG, "Blocked local app macro because active command targets PC: ${_uiState.value.lastUserCommand}")
            speakLocalReply(
                "I won't run a mobile app macro for a PC command. Make sure PC VYOM is online and VYOM_SECRET is saved in Settings.",
                resumeListeningAfter = false,
            )
            return
        }
        val settings = _uiState.value.settings
        if (!settings.screenControlEnabled) {
            speakLocalReply(
                "Hands-free screen control is disabled in Settings.",
                resumeListeningAfter = settings.autoListenAfterReply,
            )
            return
        }
        activeMacroRunner?.abort()
        activeMacroJob?.cancel()
        macroBannerClearJob?.cancel()

        val runner = VoiceMacroRunner(macroDriver)
        activeMacroRunner = runner
        val plan = if (request is AppMacroRequest.YouTubePlay) {
            // 1. First try Android's native MEDIA_PLAY_FROM_SEARCH for YouTube.
            val nativeLaunched = EverydayDeviceActions.tryMediaPlayFromSearchYouTube(
                context = getApplication(),
                query = request.query,
            )
            if (nativeLaunched) {
                playHudSound(HudSoundCue.CONFIRM_TONE)
                speakLocalReply(
                    "Playing ${request.query} on YouTube.",
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
                return
            }
            // 2. Reliable Accessibility fallback: deep-link or full search macro skipping Ads/Sponsored/Shorts.
            val deepLinkLaunched = EverydayDeviceActions.openYouTubeSearchDeepLink(
                context = getApplication(),
                query = request.query,
            )
            if (deepLinkLaunched) {
                VoiceMacroRunner.buildYouTubeAutoPlayAfterDeepLinkPlan(
                    query = request.query,
                    allowShorts = request.allowShorts,
                )
            } else {
                VoiceMacroRunner.buildPlan(
                    request = request,
                    confirmBeforeSending = settings.confirmBeforeSending,
                )
            }
        } else {
            VoiceMacroRunner.buildPlan(
                request = request,
                confirmBeforeSending = settings.confirmBeforeSending,
            )
        }
        _uiState.update {
            it.copy(
                macroRunning = true,
                macroProgressBanner = "${plan.prefixTag}: STARTING",
                pendingSendConfirmationPrompt = null,
            )
        }

        val macroTaskId = "macro_${System.currentTimeMillis()}"
        BackgroundTaskOrchestrator.upsertExternalProgress(
            taskId = macroTaskId,
            title = plan.title,
            kind = BackgroundTaskKind.APP_MACRO,
            completedSteps = 0,
            totalSteps = plan.steps.size.coerceAtLeast(1),
            stepLabel = "Starting...",
            status = BackgroundTaskStatus.RUNNING,
        )

        activeMacroJob = viewModelScope.launch {
            try {
                var stepCounter = 0
                val outcome = runner.run(
                    plan = plan,
                    stepTimeoutMs = settings.macroStepTimeout.timeoutMs,
                    showHighlight = settings.showTapHighlight,
                    scrollDistance = settings.scrollSpeedDistance,
                    onProgressBanner = { banner ->
                        stepCounter = (stepCounter + 1).coerceAtMost(plan.steps.size.coerceAtLeast(1))
                        ScreenControlBus.publishStep(banner)
                        BackgroundTaskOrchestrator.upsertExternalProgress(
                            taskId = macroTaskId,
                            title = plan.title,
                            kind = BackgroundTaskKind.APP_MACRO,
                            completedSteps = stepCounter,
                            totalSteps = plan.steps.size.coerceAtLeast(1),
                            stepLabel = banner,
                            status = BackgroundTaskStatus.RUNNING,
                        )
                        _uiState.update { it.copy(macroProgressBanner = banner) }
                    },
                    onRequestConfirmation = { prompt ->
                        _uiState.update { it.copy(pendingSendConfirmationPrompt = prompt) }
                        speakLocalReply(prompt, resumeListeningAfter = true)
                    },
                )
                activeMacroRunner = null
                BackgroundTaskOrchestrator.upsertExternalProgress(
                    taskId = macroTaskId,
                    title = plan.title,
                    kind = BackgroundTaskKind.APP_MACRO,
                    completedSteps = plan.steps.size.coerceAtLeast(1),
                    totalSteps = plan.steps.size.coerceAtLeast(1),
                    stepLabel = outcome.finalBanner,
                    status = when {
                        outcome.aborted -> BackgroundTaskStatus.CANCELLED
                        outcome.success -> BackgroundTaskStatus.COMPLETED
                        else -> BackgroundTaskStatus.FAILED
                    },
                    summary = outcome.spokenMessage,
                )
                _uiState.update {
                    it.copy(
                        macroRunning = false,
                        macroProgressBanner = outcome.finalBanner,
                        pendingSendConfirmationPrompt = null,
                    )
                }
                macroBannerClearJob = viewModelScope.launch {
                    delay(5000L)
                    _uiState.update { if (!it.macroRunning) it.copy(macroProgressBanner = "") else it }
                }
                if (outcome.success) {
                    playHudSound(HudSoundCue.CONFIRM_TONE)
                }
                speakLocalReply(
                    outcome.spokenMessage,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply &&
                        outcome.success &&
                        !outcome.aborted,
                )
            } catch (e: CancellationException) {
                activeMacroRunner = null
                BackgroundTaskOrchestrator.upsertExternalProgress(
                    taskId = macroTaskId,
                    title = plan.title,
                    kind = BackgroundTaskKind.APP_MACRO,
                    completedSteps = 0,
                    totalSteps = plan.steps.size.coerceAtLeast(1),
                    stepLabel = "Cancelled",
                    status = BackgroundTaskStatus.CANCELLED,
                )
                _uiState.update {
                    it.copy(
                        macroRunning = false,
                        pendingSendConfirmationPrompt = null,
                    )
                }
                throw e
            }
        }
    }

    private fun shouldChainNavFollowUp(cmd: LocalDeviceCommand): Boolean {
        val st = _uiState.value
        if (!LiveSessionController.isMicAllowed() || st.liveState.micMuted || st.liveState.paused) return false
        val chain = isContinuousNavCommand(cmd) && st.settings.continuousVoiceNavEnabled
        if (chain) {
            startFollowUpNavWindowIfAllowed()
            return true
        }
        return st.settings.autoListenAfterReply
    }

    private fun handleContextualNextOrPrevious(isNext: Boolean, command: LocalDeviceCommand) {
        val service = ScreenControlBus.currentService()
        val activePkg = service?.currentActivePackage().orEmpty().ifBlank { ScreenControlBus.lastWindowPackage }
        val shortsVisible = if (activePkg == com.example.macro.MediaSearchPlayRouter.YOUTUBE_PACKAGE) {
            service?.isYouTubeShortsCurrentlyVisible() ?: true
        } else {
            false
        }
        val action = ForegroundAppContextRouter.resolve(
            packageName = activePkg,
            isNext = isNext,
            isYouTubeShortsVisible = shortsVisible,
        )
        val msg = when (action) {
            ContextualNavAction.SWIPE_UP -> {
                ZioGestureAccessibilityService.performScroll(ScrollDirection.UP, ScrollDistance.FULL)
                "Next."
            }
            ContextualNavAction.SWIPE_DOWN -> {
                ZioGestureAccessibilityService.performScroll(ScrollDirection.DOWN, ScrollDistance.FULL)
                "Previous."
            }
            ContextualNavAction.SWIPE_LEFT -> {
                ZioGestureAccessibilityService.performScroll(ScrollDirection.LEFT, ScrollDistance.FULL)
                "Next page."
            }
            ContextualNavAction.SWIPE_RIGHT -> {
                ZioGestureAccessibilityService.performScroll(ScrollDirection.RIGHT, ScrollDistance.FULL)
                "Previous page."
            }
            ContextualNavAction.MEDIA_NEXT -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                "Next track."
            }
            ContextualNavAction.MEDIA_PREVIOUS -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                "Previous track."
            }
        }
        speakLocalReply(msg, resumeListeningAfter = shouldChainNavFollowUp(command))
    }

    private fun executeScreenAutomation(action: ScreenAutomationCommand) {
        val st = _uiState.value
        val chainFollowUp = st.settings.continuousVoiceNavEnabled &&
            LiveSessionController.isMicAllowed() &&
            !st.liveState.micMuted &&
            !st.liveState.paused
        val autoResume = chainFollowUp || st.settings.autoListenAfterReply
        if (chainFollowUp) startFollowUpNavWindowIfAllowed()
        val ctx = currentRuntimeContext()
        viewModelScope.launch {
            val res = screenExecutor.execute(
                command = action,
                settings = _uiState.value.settings,
                isEffectivelyOffline = _uiState.value.isEffectivelyOffline,
                runtimeContext = ctx,
                onConfirmedSendFinished = { finalRes ->
                    viewModelScope.launch(Dispatchers.Main) {
                        if (finalRes.stepBanner.isNotBlank()) {
                            ScreenControlBus.publishStep(finalRes.stepBanner)
                        }
                        speakLocalReply(
                            finalRes.spokenMessage,
                            resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                        )
                    }
                },
            )
            if (res.requiresSendConfirmation && res.pendingConfirmAction != null) {
                pendingSendConfirmAction = res.pendingConfirmAction
                _uiState.update {
                    it.copy(
                        pendingSendConfirmationPrompt = res.pendingConfirmMessage ?: "Send this message?",
                        screenAutomationStepBanner = res.stepBanner,
                    )
                }
                speakLocalReply(res.spokenMessage, resumeListeningAfter = true)
            } else {
                pendingSendConfirmAction = null
                _uiState.update {
                    it.copy(
                        pendingSendConfirmationPrompt = null,
                        screenAutomationStepBanner = res.stepBanner.ifBlank { it.screenAutomationStepBanner },
                    )
                }
                speakLocalReply(res.spokenMessage, resumeListeningAfter = autoResume)
            }
        }
    }

    private fun handleVoiceCallCommand(
        target: String?,
        typeFilter: PhoneTypeFilter,
        isVoicemail: Boolean,
    ) {
        val state = _uiState.value
        if (state.liveState.active) {
            speakLocalReply(
                "Placing phone calls is not supported inside Live voice chat. Exit Live mode or use your Phone dialer.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
            )
            return
        }
        if (comms.isDeviceLocked() && !state.settings.allowCallsMessagesOnLockScreen) {
            speakLocalReply(
                "Your device is locked. Unlock it or enable Lock Screen Calls and Messages in Device Admin settings.",
                resumeListeningAfter = false,
            )
            return
        }
        if (isVoicemail) {
            val outcome = comms.callVoicemail()
            val msg = when (outcome) {
                CallOutcome.PLACED_DIRECT -> "Calling your voicemail."
                CallOutcome.OPENED_DIALER -> "Opening your voicemail in the dialer."
                CallOutcome.BLOCKED_EMERGENCY -> "For safety, VYOM cannot place emergency calls."
                CallOutcome.FAILED -> "No compatible phone dialer app was found."
            }
            speakLocalReply(msg, resumeListeningAfter = false)
            return
        }
        val raw = target?.trim().orEmpty()
        val resolved = RelationshipCodec.resolveTargetAlias(
            rawTarget = raw,
            relationships = state.settings.relationships,
            savedNotes = state.savedNotes,
            episodicMemories = state.episodicMemories,
        )
        if (CommunicationsSafety.isEmergencyQueryOrNumber(resolved)) {
            speakLocalReply(
                "For safety, VYOM cannot place emergency calls. Please use your device's regular Phone app directly.",
                resumeListeningAfter = false,
            )
            return
        }
        val directNumber = CommunicationsSafety.extractPhoneNumberOrNull(resolved)
        if (directNumber != null) {
            placeCallWithPermissionFlow(directNumber, directNumber)
            return
        }
        val quickCallMatch = findQuickCallMatch(resolved, state.quickCallContacts)
        if (!comms.hasContactsPermission()) {
            if (quickCallMatch != null) {
                _uiState.update { it.copy(lastMentionedPlaceOrNumber = quickCallMatch.phoneNumber) }
                placeCallWithPermissionFlow(quickCallMatch.phoneNumber, quickCallMatch.name)
                return
            }
            pendingCallTargetAfterContacts = resolved to typeFilter
            _uiState.update { it.copy(requestContactsPermEventId = it.requestContactsPermEventId + 1) }
            speakLocalReply(
                "Grant Contacts access on the prompt so I can look up $resolved.",
                resumeListeningAfter = false,
            )
            return
        }
        val match = comms.lookupContact(resolved, typeFilter)
        if (match != null) {
            _uiState.update { it.copy(lastMentionedPlaceOrNumber = match.phoneNumber) }
            placeCallWithPermissionFlow(match.phoneNumber, "${match.displayName} (${match.typeLabel})")
        } else if (quickCallMatch != null) {
            _uiState.update { it.copy(lastMentionedPlaceOrNumber = quickCallMatch.phoneNumber) }
            placeCallWithPermissionFlow(quickCallMatch.phoneNumber, quickCallMatch.name)
        } else {
            speakLocalReply(
                "I could not find a saved contact matching $resolved. Try giving their phone number or add a relationship label in Persona & Memory.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
            )
        }
    }

    private fun findQuickCallMatch(
        query: String,
        contacts: List<QuickCallContact>,
    ): QuickCallContact? {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return null
        return contacts.firstOrNull { it.name.trim().lowercase(Locale.US) == clean }
            ?: contacts.firstOrNull {
                val lower = it.name.trim().lowercase(Locale.US)
                lower.contains(clean) || (lower.length >= 2 && clean.contains(lower))
            }
    }

    private fun placeCallWithPermissionFlow(phoneNumber: String, displayLabel: String) {
        if (CommunicationsSafety.isEmergencyQueryOrNumber(phoneNumber)) {
            speakLocalReply(
                "For safety, VYOM cannot place emergency calls. Please use your device's regular Phone app directly.",
                resumeListeningAfter = false,
            )
            return
        }
        if (!comms.hasCallPhonePermission()) {
            pendingDirectCall = PendingDirectCall(phoneNumber = phoneNumber, displayLabel = displayLabel)
            _uiState.update {
                it.copy(
                    callPhonePermissionGranted = false,
                    requestCallPhonePermEventId = it.requestCallPhonePermEventId + 1,
                )
            }
            speakLocalReply(
                "Allow Phone Call permission on the prompt so I can call $displayLabel directly.",
                resumeListeningAfter = false,
            )
            return
        }
        when (comms.callNumber(phoneNumber, allowDirectCall = true)) {
            CallOutcome.PLACED_DIRECT -> speakLocalReply(
                "Calling $displayLabel.",
                resumeListeningAfter = false,
            )
            CallOutcome.OPENED_DIALER -> speakLocalReply(
                "Opening dialer for $displayLabel.",
                resumeListeningAfter = false,
            )
            CallOutcome.BLOCKED_EMERGENCY -> speakLocalReply(
                "For safety, VYOM cannot place emergency calls. Please use your device's regular Phone app directly.",
                resumeListeningAfter = false,
            )
            CallOutcome.FAILED -> speakLocalReply(
                "Unable to place call to $displayLabel.",
                resumeListeningAfter = false,
            )
        }
    }

    private fun handleBusinessCallCommand(businessQuery: String) {
        val state = _uiState.value
        if (state.liveState.active) {
            speakLocalReply(
                "Placing phone calls is not supported inside Live voice chat. Exit Live mode first.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
            )
            return
        }
        if (comms.isDeviceLocked() && !state.settings.allowCallsMessagesOnLockScreen) {
            speakLocalReply(
                "Your device is locked. Unlock it or enable Lock Screen Calls and Messages in Settings.",
                resumeListeningAfter = false,
            )
            return
        }
        val openedMaps = openMapsNavigation(businessQuery)
        if (!state.isEffectivelyOffline) {
            val city = state.settings.userCity.takeIf { it.isNotBlank() }?.let { " near $it" }.orEmpty()
            sendQueryToAi(
                transcriptDisplay = "Find & call $businessQuery",
                aiPrompt = "Find the phone number and address for: $businessQuery$city. Keep it to one short sentence with the phone number clearly written.",
            )
        } else {
            speakLocalReply(
                if (openedMaps) "Searching Google Maps for $businessQuery so you can call directly."
                else "Unable to search for $businessQuery offline.",
                resumeListeningAfter = false,
            )
        }
    }

    private fun handleContextCallCommand() {
        val state = _uiState.value
        if (state.liveState.active) {
            speakLocalReply(
                "Placing phone calls is not supported inside Live voice chat. Exit Live mode first.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
            )
            return
        }
        if (comms.isDeviceLocked() && !state.settings.allowCallsMessagesOnLockScreen) {
            speakLocalReply(
                "Your device is locked. Unlock it or enable Lock Screen Calls and Messages in Settings.",
                resumeListeningAfter = false,
            )
            return
        }
        val candidateNumber = CommunicationsSafety.extractPhoneFromContext(state.lastMentionedPlaceOrNumber)
            ?: CommunicationsSafety.extractPhoneFromContext(state.assistantReply)
        if (candidateNumber != null && !CommunicationsSafety.isEmergencyQueryOrNumber(candidateNumber)) {
            placeCallWithPermissionFlow(candidateNumber, candidateNumber)
            return
        }
        val placeFallback = state.lastMentionedPlaceOrNumber.trim()
        if (placeFallback.isNotEmpty()) {
            val ok = openMapsNavigation(placeFallback)
            speakLocalReply(
                if (ok) "Opening $placeFallback in Maps so you can tap Call."
                else "I do not have a phone number for $placeFallback yet.",
                resumeListeningAfter = false,
            )
        } else {
            speakLocalReply(
                "Ask about a place or number first, then say Call this place.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
            )
        }
    }

    private fun resolveRecipientForMessage(rawRecipient: String): Pair<String, String?>? {
        val state = _uiState.value
        val resolved = RelationshipCodec.resolveTargetAlias(
            rawTarget = rawRecipient,
            relationships = state.settings.relationships,
            savedNotes = state.savedNotes,
            episodicMemories = state.episodicMemories,
        )
        val direct = CommunicationsSafety.extractPhoneNumberOrNull(resolved)
        if (direct != null) return resolved to direct
        if (comms.hasContactsPermission()) {
            val match = comms.lookupContact(resolved, PhoneTypeFilter.ANY)
            if (match != null) return match.displayName to match.phoneNumber
        }
        return resolved to null
    }

    private fun handleSendMessageCommand(rawRecipient: String, body: String?, appHint: String?) {
        val state = _uiState.value
        if (comms.isDeviceLocked() && !state.settings.allowCallsMessagesOnLockScreen) {
            speakLocalReply(
                "Your device is locked. Unlock it or enable Lock Screen Calls and Messages in Settings.",
                resumeListeningAfter = false,
            )
            return
        }
        val (displayName, phone) = resolveRecipientForMessage(rawRecipient) ?: (rawRecipient to null)
        if (phone == null && !comms.hasContactsPermission()) {
            _uiState.update { it.copy(requestContactsPermEventId = it.requestContactsPermEventId + 1) }
        }
        val messageText = body?.trim().orEmpty()
        val draft = PendingMessageDraft(
            recipientName = displayName,
            recipientNumber = phone,
            body = messageText,
            appHint = appHint,
        )
        _uiState.update { it.copy(pendingMessageDraft = draft) }
        if (messageText.isNotEmpty()) {
            val opened = if (appHint.equals("whatsapp", ignoreCase = true)) {
                comms.openWhatsAppComposer(phone, messageText)
            } else {
                comms.openSmsComposer(phone, messageText)
            }
            speakLocalReply(
                if (opened) "Prepared message to $displayName." else "Draft ready on screen for $displayName.",
                resumeListeningAfter = false,
            )
        } else {
            speakLocalReply(
                "Message card ready for $displayName. Edit and tap Send.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
            )
        }
    }

    private fun handleDraftAndSendMessageCommand(rawRecipient: String, instruction: String, appHint: String?) {
        val state = _uiState.value
        if (comms.isDeviceLocked() && !state.settings.allowCallsMessagesOnLockScreen) {
            speakLocalReply(
                "Your device is locked. Unlock it or enable Lock Screen Calls and Messages in Settings.",
                resumeListeningAfter = false,
            )
            return
        }
        val (displayName, phone) = resolveRecipientForMessage(rawRecipient) ?: (rawRecipient to null)
        if (phone == null && !comms.hasContactsPermission()) {
            _uiState.update { it.copy(requestContactsPermEventId = it.requestContactsPermEventId + 1) }
        }
        if (state.isEffectivelyOffline) {
            val fallbackBody = "Hi $displayName, ${instruction.trim()}."
            _uiState.update {
                it.copy(
                    pendingMessageDraft = PendingMessageDraft(
                        recipientName = displayName,
                        recipientNumber = phone,
                        body = fallbackBody,
                        appHint = appHint,
                    ),
                )
            }
            speakLocalReply("Here is an offline draft for $displayName. Review and tap Send.", resumeListeningAfter = false)
            return
        }
        thinkingNow = true
        _uiState.update { it.copy(status = VoiceEngineStatus.THINKING, assistantReply = "") }
        aiTurnJob?.cancel()
        aiTurnJob = viewModelScope.launch {
            try {
                val prompt = "Write a natural, polite, ready-to-send SMS text message to $displayName " +
                    "with the following intent: $instruction. Return ONLY the message body text without quotes or extra commentary."
                val decision = buildRoutingDecision(prompt, proModeEnabled = false)
                val res = assistantRepo.streamReply(
                    userMessage = prompt,
                    history = emptyList(),
                    context = currentRuntimeContext(prompt),
                    decision = decision,
                    onAttemptReset = {},
                    onChunk = { _, acc -> _uiState.update { it.copy(assistantReply = acc) } },
                )
                thinkingNow = false
                val drafted = res.text.trim().trim('"')
                _uiState.update {
                    it.copy(
                        pendingMessageDraft = PendingMessageDraft(
                            recipientName = displayName,
                            recipientNumber = phone,
                            body = drafted.ifEmpty { instruction },
                            appHint = appHint,
                        ),
                    )
                }
                speakLocalReply(
                    "Drafted message for $displayName: $drafted. Tap Send SMS or WhatsApp on the screen.",
                    resumeListeningAfter = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                thinkingNow = false
                val fallbackBody = "Hi $displayName, $instruction"
                _uiState.update {
                    it.copy(
                        pendingMessageDraft = PendingMessageDraft(
                            recipientName = displayName,
                            recipientNumber = phone,
                            body = fallbackBody,
                            appHint = appHint,
                        ),
                    )
                }
                speakLocalReply("Draft ready on screen for $displayName.", resumeListeningAfter = false)
            }
        }
    }

    private fun executeClipboardExplain() {
        val text = readClipboardText()
        if (text.isEmpty()) {
            speakLocalReply("Your clipboard is currently empty.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }
        val clipped = text.take(1500)
        sendQueryToAi(
            transcriptDisplay = "[Clipboard] Explain copied text",
            aiPrompt = "Explain the following copied clipboard text clearly and concisely:\n\n\"\"\"\n$clipped\n\"\"\"",
        )
    }

    private fun executeClipboardTranslate(targetLanguage: String?) {
        val text = readClipboardText()
        if (text.isEmpty()) {
            speakLocalReply("Your clipboard is currently empty.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }
        val clipped = text.take(1500)
        val lang = targetLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: "English"
        sendQueryToAi(
            transcriptDisplay = "[Clipboard] Translate to $lang",
            aiPrompt = "Translate the following copied clipboard text into $lang. Return the translation cleanly and concisely:\n\n\"\"\"\n$clipped\n\"\"\"",
        )
    }

    private fun executeClipboardSave() {
        val text = readClipboardText()
        if (text.isEmpty()) {
            speakLocalReply("Your clipboard is currently empty, so nothing was saved.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
            return
        }
        val saved = addMemoryNote(text.take(220))
        if (saved) {
            playHudSound(HudSoundCue.CONFIRM_TONE)
            speakLocalReply("Saved your clipboard to memory notes.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
        } else {
            speakLocalReply("Unable to save clipboard content to memory.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
        }
    }

    private fun executeClipboardSaveToConsole() {
        val text = readClipboardText()
        if (text.isEmpty()) {
            speakLocalReply(
                "Your clipboard is currently empty, so nothing was saved to Console.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        val wordCount = ConsoleTextMetrics.countWords(text)
        viewModelScope.launch {
            saveUnlimitedTextToConsole(
                title = ConsoleArchiveCodec.deriveBranchTitle(text, "Clipboard Note"),
                category = ConsoleCategory.NOTE,
                content = text,
                sourceLabel = "Voice Clipboard",
            )
            playHudSound(HudSoundCue.CONFIRM_TONE)
            val formattedWords = ConsoleTextMetrics.formatCount(wordCount)
            speakLocalReply(
                "Saved $formattedWords words to Console.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
        }
    }

    private fun executeRoutine(routine: JarvisRoutine) {
        val reports = mutableListOf<String>()
        var shouldLock = false
        var openedExternal = false
        routine.actions.forEach { action ->
            when (action) {
                RoutineAction.DAILY_BRIEFING -> reports.add(buildDailyBriefingText())
                RoutineAction.WEATHER_REPORT -> {
                    val cached = _uiState.value.weatherSnapshot
                    if (cached != null) {
                        reports.add(cached.toSpokenSummary())
                    } else if (_uiState.value.settings.userCity.isNotBlank()) {
                        refreshWeather(speakResult = false)
                        reports.add("Fetching weather for ${_uiState.value.settings.userCity}.")
                    }
                }
                RoutineAction.MUTE_MEDIA -> {
                    capabilities.setMediaVolumePercent(0)
                    reports.add("Media muted.")
                }
                RoutineAction.VOLUME_LOW -> {
                    capabilities.setMediaVolumePercent(25)
                    reports.add("Volume set to 25 percent.")
                }
                RoutineAction.TORCH_OFF -> {
                    adminManager.setTorchEnabled(false)
                    refreshSecuritySnapshot()
                    reports.add("Flashlight off.")
                }
                RoutineAction.TORCH_ON -> {
                    adminManager.setTorchEnabled(true)
                    refreshSecuritySnapshot()
                    reports.add("Flashlight on.")
                }
                RoutineAction.OPEN_WIFI -> {
                    capabilities.openWifiPanel()
                    openedExternal = true
                    reports.add("Opened Wi-Fi panel.")
                }
                RoutineAction.LOCK_DEVICE -> {
                    if (adminManager.isAdminActive() && _uiState.value.settings.voiceLockEnabled) {
                        shouldLock = true
                        reports.add("Locking screen.")
                    } else {
                        reports.add("Screen lock skipped because Device Admin is inactive.")
                    }
                }
                RoutineAction.HTTP_WEBHOOK -> {
                    val cfg = routine.webhookConfig
                    if (cfg != null && cfg.url.isNotBlank()) {
                        BackgroundTaskOrchestrator.launchTask(
                            appContext = getApplication(),
                            title = "Webhook: ${routine.title}",
                            kind = BackgroundTaskKind.WEBHOOK,
                            totalSteps = 1,
                            initialStepLabel = cfg.url.take(40),
                        ) { ctx ->
                            val res = WebhookBridgeEngine.execute(cfg, routine.triggerPhrase, routine.triggerPhrase)
                            ctx.updateProgress(1, res.message)
                            res.message
                        }
                        reports.add("Triggered webhook.")
                    } else {
                        reports.add("Webhook skipped (no URL configured).")
                    }
                }
            }
        }
        if (shouldLock) {
            lockAfterSpeech = true
            playHudSound(HudSoundCue.LOCKDOWN_ALERT)
        } else {
            playHudSound(HudSoundCue.CONFIRM_TONE)
        }
        val summary = "Routine ${routine.title} executed. " + reports.joinToString(" ")
        val resume = _uiState.value.settings.autoListenAfterReply && !shouldLock && !openedExternal
        speakLocalReply(summary, resumeListeningAfter = resume)
    }

    // --- Next-Gen Upgrade Actions (Background Tasks, Digest, Focus Guard, Interpreter, Docs, PC Remote, Webhooks, Quick-Call Widget) ---

    fun pauseBackgroundTask(taskId: String) = BackgroundTaskOrchestrator.pauseTask(taskId)
    fun resumeBackgroundTask(taskId: String) = BackgroundTaskOrchestrator.resumeTask(taskId)
    fun cancelBackgroundTask(taskId: String) = BackgroundTaskOrchestrator.cancelTask(taskId)
    fun dismissBackgroundTask(taskId: String) = BackgroundTaskOrchestrator.dismissTask(taskId)
    fun clearCompletedBackgroundTasks() = BackgroundTaskOrchestrator.clearCompleted()

    fun runNotificationDigest(appFilter: String? = null, speakAloud: Boolean = true) {
        val app = getApplication<Application>()
        BackgroundTaskOrchestrator.launchTask(
            appContext = app,
            title = if (appFilter.isNullOrBlank()) "Catch-Up Notification Digest" else "$appFilter Digest",
            kind = BackgroundTaskKind.NOTIFICATION_DIGEST,
            totalSteps = 2,
            initialStepLabel = "Grouping unread alerts...",
        ) { ctx ->
            ctx.updateProgress(1, "Summarizing notifications...")
            val onlineSummarizer: (suspend (String) -> String?)? = if (!_uiState.value.isEffectivelyOffline) {
                { prompt -> assistantRepo.draftAutoReply(prompt) }
            } else {
                null
            }
            val report = NotificationDigestEngine.generateDigest(
                context = app,
                appFilter = appFilter,
                onlineSummarizer = onlineSummarizer,
            )
            ctx.updateProgress(2, "${report.totalUnread} unread processed")
            viewModelScope.launch(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        notificationDigestReport = report,
                        unreadDigestCount = NotificationDigestEngine.snapshotUnread().size,
                    )
                }
                if (speakAloud) {
                    speakLocalReply(report.summaryText, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                }
            }
            report.summaryText
        }
    }

    fun markNotificationsDigested(appFilter: String? = null) {
        NotificationDigestEngine.markDigested(appFilter)
        _uiState.update {
            it.copy(
                notificationDigestReport = null,
                unreadDigestCount = NotificationDigestEngine.snapshotUnread().size,
            )
        }
    }

    fun openFocusGuardScreen() = _navigateFocusGuardEvents.tryEmit(Unit)
    fun openInterpreterScreen() = _navigateInterpreterEvents.tryEmit(Unit)
    fun openDocumentStudyBuddyScreen() = _navigateDocBuddyEvents.tryEmit(Unit)

    fun startFocusGuardSession(minutes: Int) {
        val app = getApplication<Application>()
        FocusGuardEngine.startSession(app, minutes = minutes, enableDnd = _uiState.value.focusGuardState.dndEnabled)
    }

    fun stopFocusGuardSession() {
        FocusGuardEngine.stopSession(getApplication())
    }

    fun toggleFocusGuardApp(packageName: String, blocked: Boolean) {
        FocusGuardEngine.setPackageBlocked(prefs, packageName, blocked)
    }

    fun setFocusGuardDndEnabled(enabled: Boolean) {
        FocusGuardEngine.setDndPreference(prefs, enabled)
    }

    fun setFocusGuardDefaultMinutes(minutes: Int) {
        FocusGuardEngine.setDefaultMinutes(prefs, minutes)
    }

    fun loadSelectableAppsForFocusGuard(): List<DistractingAppOption> =
        FocusGuardEngine.getSelectableApps(getApplication())

    fun setInterpreterUserLanguage(lang: com.example.live.InterpreterLanguage) =
        liveInterpreterEngine.setUserLanguage(lang)

    fun setInterpreterPartnerLanguage(lang: com.example.live.InterpreterLanguage) =
        liveInterpreterEngine.setPartnerLanguage(lang)

    fun swapInterpreterLanguages() = liveInterpreterEngine.swapLanguages()
    fun startInterpreterListening(side: SpeakerSide) = liveInterpreterEngine.startListening(side)
    fun stopInterpreterListening() = liveInterpreterEngine.stopListeningOnly()
    fun submitInterpreterText(side: SpeakerSide, text: String) = liveInterpreterEngine.submitTextUtterance(side, text)
    fun clearInterpreterTranscript() = liveInterpreterEngine.clearTranscript()
    fun buildInterpreterExportText(): String = liveInterpreterEngine.buildExportTranscriptText()

    fun loadStudyDocument(uri: Uri) {
        val app = getApplication<Application>()
        BackgroundTaskOrchestrator.launchTask(
            appContext = app,
            title = "Load Study Document",
            kind = BackgroundTaskKind.DOCUMENT_SUMMARY,
            totalSteps = 1,
            initialStepLabel = "Extracting document pages...",
        ) { ctx ->
            val st = DocumentStudyEngine.loadDocumentFromUri(app, uri)
            ctx.updateProgress(1, st.statusBanner)
            st.statusBanner
        }
    }

    fun summarizeActiveDocument(speakResult: Boolean = false) {
        val app = getApplication<Application>()
        BackgroundTaskOrchestrator.launchTask(
            appContext = app,
            title = "Summarize Document",
            kind = BackgroundTaskKind.DOCUMENT_SUMMARY,
            totalSteps = 2,
            initialStepLabel = "Analyzing document...",
        ) { ctx ->
            ctx.updateProgress(1, "Building summary...")
            val summarizer: (suspend (String) -> String?)? = if (!_uiState.value.isEffectivelyOffline) {
                { prompt -> assistantRepo.draftAutoReply(prompt) }
            } else {
                null
            }
            val summary = DocumentStudyEngine.summarizeActiveDocument(app, summarizer)
            ctx.updateProgress(2, "Summary ready")
            if (speakResult) {
                viewModelScope.launch(Dispatchers.Main) {
                    speakLocalReply(summary, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                }
            }
            summary
        }
    }

    fun explainDocumentPage(pageNumber: Int, speakResult: Boolean = false) {
        val app = getApplication<Application>()
        BackgroundTaskOrchestrator.launchTask(
            appContext = app,
            title = "Explain Page $pageNumber",
            kind = BackgroundTaskKind.DOCUMENT_SUMMARY,
            totalSteps = 1,
            initialStepLabel = "Simplifying page $pageNumber...",
        ) { ctx ->
            val explainer: (suspend (String) -> String?)? = if (!_uiState.value.isEffectivelyOffline) {
                { prompt -> assistantRepo.draftAutoReply(prompt) }
            } else {
                null
            }
            val out = DocumentStudyEngine.explainPageSimply(app, pageNumber, explainer)
            ctx.updateProgress(1, "Page $pageNumber explained")
            if (speakResult) {
                viewModelScope.launch(Dispatchers.Main) {
                    speakLocalReply(out, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                }
            }
            out
        }
    }

    fun startDocumentQuiz(speakFirstQuestion: Boolean = false) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val gen: (suspend (String) -> String?)? = if (!_uiState.value.isEffectivelyOffline) {
                { prompt -> assistantRepo.draftAutoReply(prompt) }
            } else {
                null
            }
            val firstQ = DocumentStudyEngine.startQuiz(gen)
            if (speakFirstQuestion) {
                val prompt = if (firstQ != null) {
                    "Quiz Question 1: ${firstQ.question}. Options: " +
                        firstQ.options.mapIndexed { idx, opt -> "${listOf("A", "B", "C", "D").getOrElse(idx) { "" }}: $opt" }
                            .joinToString("; ")
                } else {
                    "Unable to generate quiz questions from this document."
                }
                speakLocalReply(prompt, resumeListeningAfter = true)
            }
        }
    }

    fun submitDocumentQuizOption(index: Int): String = DocumentStudyEngine.submitQuizAnswer(index)

    fun readActiveDocumentAloud(pageNumber: Int? = null) {
        val text = DocumentStudyEngine.getReadAloudText(pageNumber)
        speakLocalReply(text, resumeListeningAfter = false)
    }

    fun dispatchPcRemoteCommand(type: PcRemoteCommandType, payload: String = ""): String {
        if (!handoffServer.state.value.running) {
            startDesktopHandoff()
        }
        val app = getApplication<Application>()
        val resolvedPayload = when (type) {
            PcRemoteCommandType.PUSH_CLIPBOARD -> readClipboardPlainText(app)
            PcRemoteCommandType.OPEN_URL -> payload.trim().ifEmpty {
                val clip = readClipboardPlainText(app)
                if (clip.startsWith("http://") || clip.startsWith("https://")) clip else ""
            }
            else -> payload.trim()
        }
        if ((type == PcRemoteCommandType.PUSH_CLIPBOARD || type == PcRemoteCommandType.OPEN_URL) && resolvedPayload.isEmpty()) {
            return if (type == PcRemoteCommandType.PUSH_CLIPBOARD) {
                "Your phone clipboard is empty."
            } else {
                "Copy a link or specify a URL to open it on your PC."
            }
        }
        handoffServer.enqueuePcCommand(type, resolvedPayload)
        playHudSound(HudSoundCue.CONFIRM_TONE)
        return when (type) {
            PcRemoteCommandType.MEDIA_PLAY_PAUSE -> "Queued Play/Pause command for your connected PC."
            PcRemoteCommandType.MEDIA_NEXT -> "Queued Next Track command for your PC."
            PcRemoteCommandType.VOLUME_UP -> "Queued PC volume up."
            PcRemoteCommandType.VOLUME_DOWN -> "Queued PC volume down."
            PcRemoteCommandType.LOCK_PC -> "Queued Lock PC command for your paired computer."
            PcRemoteCommandType.OPEN_URL -> "Queued URL to open on your PC: ${resolvedPayload.take(60)}."
            PcRemoteCommandType.PUSH_CLIPBOARD -> "Sent clipboard snippet (${resolvedPayload.length} chars) to your PC."
        }
    }

    private fun readClipboardPlainText(context: Context): String {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun triggerRuleWebhook(rule: StandingRule, commandText: String, config: WebhookConfig) {
        val title = RespectEtiquetteEngine.effectiveHonorific(_uiState.value.settings.etiquette)
        BiometricCommandGuard.authenticate(
            context = getApplication(),
            action = ProtectedCommandAction.FIRE_HTTP_WEBHOOK,
            config = _uiState.value.settings.biometricGuardConfig,
            reasonTitle = "Verify Webhook Execution",
            subtitle = rule.trigger,
            onAuthorized = {
                BackgroundTaskOrchestrator.launchTask(
                    appContext = getApplication(),
                    title = "Rule Webhook: ${rule.trigger}",
                    kind = BackgroundTaskKind.WEBHOOK,
                    totalSteps = 1,
                    initialStepLabel = config.url.take(40),
                ) { ctx ->
                    val res = WebhookBridgeEngine.execute(config, commandText = commandText, ruleTrigger = rule.trigger)
                    ctx.updateProgress(1, res.message)
                    val reply = if (res.ok) {
                        "Done, $title. Webhook responded with ${res.message}."
                    } else {
                        "Webhook failed, $title: ${res.message}"
                    }
                    viewModelScope.launch(Dispatchers.Main) {
                        speakLocalReply(reply, resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
                    }
                    res.message
                }
            },
            onDenied = { msg ->
                speakLocalReply(msg, resumeListeningAfter = false)
            },
        )
    }

    fun testWebhookEndpoint(config: WebhookConfig) {
        BackgroundTaskOrchestrator.launchTask(
            appContext = getApplication(),
            title = "Test Webhook",
            kind = BackgroundTaskKind.WEBHOOK,
            totalSteps = 1,
            initialStepLabel = config.url.take(40),
        ) { ctx ->
            val res = WebhookBridgeEngine.execute(config, commandText = "test ping", ruleTrigger = "manual_test")
            ctx.updateProgress(1, res.message)
            res.message
        }
    }

    fun addQuickCallContactFromUri(uri: Uri): Boolean {
        val app = getApplication<Application>()
        val contact = QuickCallContactsStore.resolvePickedContact(app, uri) ?: return false
        QuickCallContactsStore.addOrUpdate(app, contact)
        return true
    }

    fun addManualQuickCallContact(name: String, phoneNumber: String): Boolean {
        if (phoneNumber.isBlank()) return false
        QuickCallContactsStore.addOrUpdate(
            getApplication(),
            QuickCallContact(name = name.ifBlank { phoneNumber }, phoneNumber = phoneNumber),
        )
        return true
    }

    fun removeQuickCallContact(contactId: String) {
        QuickCallContactsStore.remove(getApplication(), contactId)
    }

    fun toggleQuickCallShowNumber(contactId: String) {
        QuickCallContactsStore.toggleShowNumber(getApplication(), contactId)
    }

    fun requestPinControlDeckWidget(): Boolean =
        ZioControlDeckWidgetProvider.requestPinWidget(getApplication())

    fun refreshOnDeviceAiStatus() {
        val status = OnDeviceAiProvider.probeStatus(getApplication())
        _uiState.update { it.copy(onDeviceAiStatus = status) }
    }

    fun setGenerativeHudCardsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GENERATIVE_HUD_CARDS, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(generativeHudCardsEnabled = enabled)) }
    }

    fun dismissLatestA2uiCard() {
        _uiState.update { it.copy(latestA2uiCard = null) }
    }

    fun dockAsFloatingBubble() {
        val app = getApplication<Application>()
        val res = ZioBubbleHelper.dockAsFloatingBubble(app)
        _uiState.update { it.copy(lastBubbleNotice = res.message) }
        speakLocalReply(res.message, resumeListeningAfter = false)
    }

    fun clearBubbleNotice() {
        _uiState.update { it.copy(lastBubbleNotice = null) }
    }

    fun setDictationStyle(style: DictationStyle) {
        prefs.edit().putString(KEY_DICTATION_STYLE, style.name).apply()
        _uiState.update {
            it.copy(
                settings = it.settings.copy(dictationStyle = style),
                rambleDictationState = it.rambleDictationState.copy(style = style),
            )
        }
    }

    fun startRambleDictation(style: DictationStyle = _uiState.value.settings.dictationStyle) {
        awaitingRambleSpeech = true
        _uiState.update {
            it.copy(
                rambleDictationState = RambleDictationState(
                    active = true,
                    style = style,
                    statusBanner = "Listening for dictation (${style.label})…",
                ),
            )
        }
        TactileHapticEngine.perform(getApplication(), TactilePattern.LISTENING_PULSE, _uiState.value.settings.hapticFeedbackEnabled)
        speakLocalReply("Go ahead, I am ready to clean up your dictation.", resumeListeningAfter = true)
    }

    fun processRambleText(rawRamble: String) {
        val style = _uiState.value.rambleDictationState.style
        val clean = rawRamble.trim()
        if (clean.isEmpty()) return
        awaitingRambleSpeech = false
        _uiState.update {
            it.copy(
                rambleDictationState = it.rambleDictationState.copy(
                    active = true,
                    rawTranscript = clean,
                    isCleaning = true,
                    statusBanner = "Polishing dictation…",
                ),
            )
        }
        viewModelScope.launch {
            val cleaned = if (!_uiState.value.isEffectivelyOffline && checkEngineReadyOrReportError(clean)) {
                runCatching {
                    val prompt = RambleDictationEngine.buildGeminiCleanupPrompt(clean, style)
                    val decision = buildRoutingDecision(prompt, proModeEnabled = false)
                    val res = assistantRepo.streamReply(
                        userMessage = prompt,
                        history = emptyList(),
                        context = currentRuntimeContext(prompt),
                        decision = decision,
                        onAttemptReset = {},
                        onChunk = { _, _ -> },
                    )
                    res.text.trim().ifBlank { RambleDictationEngine.cleanLocally(clean, style) }
                }.getOrElse { RambleDictationEngine.cleanLocally(clean, style) }
            } else {
                RambleDictationEngine.cleanLocally(clean, style)
            }

            val app = getApplication<Application>()
            val a11yService = com.example.accessibility.ScreenControlBus.currentService()
            val injection = a11yService?.injectDictationText(cleaned, showToastFallback = true)
            val outcome = when {
                injection?.injectedIntoField == true -> DictationInjectionOutcome.ACCESSIBILITY_INJECTED
                injection?.copiedToClipboard == true || RambleDictationEngine.copyToClipboardFallback(app, cleaned) ->
                    DictationInjectionOutcome.CLIPBOARD_COPIED
                else -> DictationInjectionOutcome.READY_IN_APP
            }
            val banner = when (outcome) {
                DictationInjectionOutcome.ACCESSIBILITY_INJECTED -> "Injected cleaned dictation into active field."
                DictationInjectionOutcome.CLIPBOARD_COPIED -> "Copied cleaned dictation to clipboard."
                DictationInjectionOutcome.READY_IN_APP -> "Cleaned dictation ready."
            }
            _uiState.update {
                it.copy(
                    rambleDictationState = it.rambleDictationState.copy(
                        active = true,
                        rawTranscript = clean,
                        cleanedText = cleaned,
                        isCleaning = false,
                        lastOutcome = outcome,
                        statusBanner = banner,
                    ),
                )
            }
            TactileHapticEngine.perform(app, TactilePattern.ACTION_CONFIRM, _uiState.value.settings.hapticFeedbackEnabled)
            speakLocalReply(banner, resumeListeningAfter = false)
        }
    }

    fun reinjectRambleDictation() {
        val text = _uiState.value.rambleDictationState.cleanedText
        if (text.isBlank()) return
        val app = getApplication<Application>()
        val a11yService = com.example.accessibility.ScreenControlBus.currentService()
        val injection = a11yService?.injectDictationText(text, showToastFallback = true)
        val injected = injection?.injectedIntoField == true
        val copied = injection?.copiedToClipboard == true || (!injected && RambleDictationEngine.copyToClipboardFallback(app, text))
        val banner = when {
            injected -> "Re-injected into active input."
            copied -> "Copied to clipboard."
            else -> "Ready."
        }
        _uiState.update {
            it.copy(
                rambleDictationState = it.rambleDictationState.copy(
                    statusBanner = banner,
                    lastOutcome = if (injected) DictationInjectionOutcome.ACCESSIBILITY_INJECTED else DictationInjectionOutcome.CLIPBOARD_COPIED,
                ),
            )
        }
    }

    fun cancelRambleDictation() {
        awaitingRambleSpeech = false
        _uiState.update {
            it.copy(rambleDictationState = RambleDictationState(style = it.settings.dictationStyle))
        }
    }

    fun toggleFreezeCameraFrame() {
        val currentFrozen = _uiState.value.frozenCameraBitmap
        if (currentFrozen != null) {
            _uiState.update {
                it.copy(
                    frozenCameraBitmap = null,
                    arVisionBoxes = emptyList(),
                    selectedArBoxId = null,
                )
            }
        } else {
            val snap = latestCameraFrame
            if (snap == null) {
                setLiveNotice("Camera feed is warming up. Try freezing in a moment.")
                return
            }
            _uiState.update { it.copy(frozenCameraBitmap = snap) }
            startArCameraScan("Scan and label the key parts in this frame.")
        }
    }

    fun selectArBox(box: ArVisionTargetBox) {
        _uiState.update { it.copy(selectedArBoxId = box.id) }
        TactileHapticEngine.perform(getApplication(), TactilePattern.LISTENING_PULSE, _uiState.value.settings.hapticFeedbackEnabled)
        if (box.summary.isNotBlank()) {
            setLiveNotice("${box.label}: ${box.summary}")
        }
    }

    fun startArCameraScan(prompt: String) {
        val live = _uiState.value.liveState
        if (!live.active) {
            enterLiveMode()
        }
        if (!live.cameraSharing) {
            setLiveCameraSharing(true)
        }
        val frame = _uiState.value.frozenCameraBitmap ?: latestCameraFrame
        if (frame == null) {
            setLiveNotice("Camera warming up for AR Vision HUD…")
            return
        }
        val scanPrompt = prompt.trim().ifEmpty { "Scan this and highlight key parts" }
        sendLiveMultimodalTurn(
            displayText = scanPrompt,
            aiPrompt = scanPrompt,
            viaVoice = false,
            attachedBitmap = frame,
            fileBytes = null,
            fileMimeType = null,
            userCard = LiveVisualCard.PhotoCard(label = "AR Vision Scan", preview = frame),
        )
    }

    fun setBiometricGuardEnabled(enabled: Boolean) {
        val updated = _uiState.value.settings.biometricGuardConfig.copy(masterEnabled = enabled)
        BiometricCommandGuard.saveConfig(getApplication(), updated)
        _uiState.update { it.copy(settings = it.settings.copy(biometricGuardConfig = updated)) }
    }

    fun setBiometricGuardAction(action: ProtectedCommandAction, protected: Boolean) {
        val updated = _uiState.value.settings.biometricGuardConfig.withActionToggled(action, protected)
        BiometricCommandGuard.saveConfig(getApplication(), updated)
        _uiState.update { it.copy(settings = it.settings.copy(biometricGuardConfig = updated)) }
    }

    fun testSpatialHaptics() {
        val app = getApplication<Application>()
        TactileHapticEngine.perform(app, TactilePattern.ORB_WAKE, enabled = true)
        playHudSound(HudSoundCue.CONFIRM_TONE)
        _uiState.update {
            it.copy(
                spatialAudioSupported = HudSoundEngine.isSpatialAudioActive(app),
                tactilePrimitivesSupported = TactileHapticEngine.supportsRichPrimitives(app),
            )
        }
    }

    fun addAmbientTriggerRule(rule: AmbientContextTriggerRule) {
        val current = _uiState.value.ambientTriggerRules
        val updated = (listOf(rule) + current.filterNot { it.id == rule.id }).take(25)
        NfcContextTriggerEngine.saveRules(prefs, updated)
        _uiState.update { it.copy(ambientTriggerRules = updated) }
    }

    fun toggleAmbientTriggerRule(ruleId: String) {
        val updated = _uiState.value.ambientTriggerRules.map {
            if (it.id == ruleId) it.copy(enabled = !it.enabled) else it
        }
        NfcContextTriggerEngine.saveRules(prefs, updated)
        _uiState.update { it.copy(ambientTriggerRules = updated) }
    }

    fun deleteAmbientTriggerRule(ruleId: String) {
        val updated = _uiState.value.ambientTriggerRules.filterNot { it.id == ruleId }
        NfcContextTriggerEngine.saveRules(prefs, updated)
        _uiState.update { it.copy(ambientTriggerRules = updated) }
    }

    fun prepareNfcWrite(uri: String?) {
        _uiState.update { it.copy(pendingNfcWriteUri = uri) }
    }

    fun handleNfcPayloadUri(rawUri: String?) {
        val payload = NfcContextTriggerEngine.parseNfcUri(rawUri) ?: return
        TactileHapticEngine.perform(getApplication(), TactilePattern.ORB_WAKE, _uiState.value.settings.hapticFeedbackEnabled)
        when (payload) {
            is ZioNfcPayload.RunRoutine -> {
                val found = _uiState.value.routines.firstOrNull {
                    it.id == payload.routineId || it.title.equals(payload.routineId, ignoreCase = true)
                }
                if (found != null) {
                    executeRoutine(found)
                } else {
                    submitTextQuery("Run routine ${payload.routineId}")
                }
            }
            ZioNfcPayload.StartStudyGuard -> {
                val mins = _uiState.value.focusGuardState.totalMinutes.coerceAtLeast(15)
                startFocusGuardSession(mins)
                openFocusGuardScreen()
                speakLocalReply("Study Guard started via NFC tag for $mins minutes.", resumeListeningAfter = false)
            }
            is ZioNfcPayload.RunCommand -> {
                submitTextQuery(payload.command)
            }
        }
    }

    fun setCompanionLoopbackEnabled(enabled: Boolean) {
        ZioCompanionBridge.setLoopbackEnabled(enabled)
        publishCompanionSnapshot(_uiState.value)
    }

    fun simulateCompanionCommand(type: CompanionCommandType, argument: String = "") {
        ZioCompanionBridge.simulateInboundCommand(type, argument)
    }

    private fun handleCompanionCommand(packet: CompanionCommandPacket) {
        when (packet.type) {
            CompanionCommandType.TRIGGER_VOICE -> onAssistTriggered(packet.argument)
            CompanionCommandType.TOGGLE_WHISPER -> {
                val target = !_uiState.value.isWhisperModeActive
                setActiveStylePreset(if (target) "whisper_mode" else "british_butler")
            }
            CompanionCommandType.RUN_ROUTINE -> {
                val found = _uiState.value.routines.firstOrNull {
                    it.id == packet.argument || it.title.equals(packet.argument, ignoreCase = true)
                }
                if (found != null) executeRoutine(found)
                else if (packet.argument.isNotBlank()) submitTextQuery(packet.argument)
            }
            CompanionCommandType.STOP_LIVE -> {
                if (_uiState.value.liveState.active) exitLiveMode() else stop()
            }
        }
    }

    private fun publishCompanionSnapshot(st: VoiceUiState) {
        val statusLabel = when {
            st.liveState.active -> "LIVE"
            st.isListening -> "LISTENING"
            st.status == VoiceEngineStatus.THINKING -> "THINKING"
            st.status == VoiceEngineStatus.SPEAKING -> "SPEAKING"
            else -> "STANDBY"
        }
        val shortReply = st.assistantReply.ifBlank { st.lastUserCommand }.take(120)
        val a2uiTitle = st.latestA2uiCard?.title.orEmpty()
        val a2uiCount = st.latestA2uiCard?.blocks?.size ?: 0
        val timerLabel = if (st.focusGuardState.active) {
            val mins = (st.focusGuardState.remainingSeconds / 60).coerceAtLeast(0)
            "Focus ${mins}m"
        } else {
            st.activeTimers.firstOrNull()?.label.orEmpty()
        }
        val sig = "$statusLabel|${st.isListening}|${st.isWhisperModeActive}|$shortReply|$a2uiTitle|$a2uiCount|$timerLabel"
        if (sig == lastCompanionSnapshotSignature) return
        lastCompanionSnapshotSignature = sig
        ZioCompanionBridge.publishSnapshot(
            ZioHudSnapshotPacket(
                statusLabel = statusLabel,
                isListening = st.isListening,
                isWhisperMode = st.isWhisperModeActive,
                shortReply = shortReply,
                a2uiTitle = a2uiTitle.ifBlank { null },
                a2uiBlockCount = a2uiCount,
                activeTimerLabel = timerLabel.ifBlank { null },
            ),
        )
    }

    private fun isVipRecipient(rawRecipient: String): Boolean {
        val norm = rawRecipient.trim().lowercase(Locale.US)
        if (norm.isEmpty()) return false
        val quickCallMatch = _uiState.value.quickCallContacts.any {
            it.name.lowercase(Locale.US).contains(norm) || norm.contains(it.name.lowercase(Locale.US))
        }
        val relMatch = _uiState.value.settings.relationships.keys.any {
            it.lowercase(Locale.US) == norm || norm.contains(it.lowercase(Locale.US))
        }
        return quickCallMatch || relMatch || norm in setOf("boss", "mom", "dad", "wife", "husband")
    }

    private fun registerAmbientContextReceiver(app: Application) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val act = intent?.action ?: return
                val (type, desc) = when (act) {
                    Intent.ACTION_POWER_CONNECTED -> AmbientTriggerType.CHARGER_CONNECTED to "charger plugged"
                    Intent.ACTION_HEADSET_PLUG -> {
                        val state = intent.getIntExtra("state", 0)
                        if (state != 1) return
                        AmbientTriggerType.BLUETOOTH_AUDIO_CONNECTED to "wired headset"
                    }
                    BluetoothDevice.ACTION_ACL_CONNECTED -> AmbientTriggerType.BLUETOOTH_AUDIO_CONNECTED to "bluetooth audio"
                    else -> return
                }
                viewModelScope.launch(Dispatchers.Main) {
                    val current = _uiState.value.ambientTriggerRules
                    val (updated, fired) = NfcContextTriggerEngine.evaluateAmbientRules(current, type, desc)
                    if (fired.isNotEmpty()) {
                        NfcContextTriggerEngine.saveRules(prefs, updated)
                        _uiState.update { it.copy(ambientTriggerRules = updated) }
                        fired.forEach { rule ->
                            val routine = _uiState.value.routines.firstOrNull {
                                it.id.equals(rule.routineOrCommand, ignoreCase = true) ||
                                    it.title.equals(rule.routineOrCommand, ignoreCase = true)
                            }
                            if (routine != null) {
                                executeRoutine(routine)
                            } else {
                                submitTextQuery(rule.routineOrCommand)
                            }
                        }
                    }
                }
            }
        }
        ambientContextReceiver = receiver
        runCatching {
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
    }

    private fun buildNotificationCatchUpText(): String {
        val app = getApplication<Application>()
        if (!NotificationFeedStore.isListenerEnabled(app)) {
            return "Notification access is not enabled yet. Open Notifications & Catch-Up in Settings to grant access."
        }
        val s = _uiState.value.settings
        return NotificationContextFilter.summarize(
            notifications = _uiState.value.notifications,
            busyModeEnabled = s.busyModeEnabled,
            busyContext = s.busyContext,
            customUrgentKeywords = s.urgentKeywords,
        ).spokenText
    }

    private fun buildDailyBriefingText(includeCacheBypass: Boolean = false): String {
        val state = _uiState.value
        if (!includeCacheBypass &&
            state.settings.proactiveContextEnabled &&
            state.cachedDailyBriefing.isNotBlank() &&
            ProactiveCommuteHelper.isSnapshotFresh(state.lastProactiveSyncMillis)
        ) {
            return state.cachedDailyBriefing
        }
        val name = state.settings.userName.ifBlank { "there" }
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val day = SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date())
        val (pct, charging) = adminManager.getBatteryReport()
        val snap = adminManager.getSecuritySnapshot()
        val weatherStr = state.weatherSnapshot?.let { w ->
            " Current weather in ${w.cityDisplay} is ${w.conditionText}, ${w.temperatureC} degrees Celsius."
        }.orEmpty()
        val commuteStr = if (state.settings.commuteDestination.isNotBlank()) {
            " ${ProactiveCommuteHelper.buildCommuteStatus(state.settings.commuteDestination, state.weatherSnapshot)}."
        } else {
            ""
        }
        val batteryStr = if (pct >= 0) {
            " Battery is at $pct percent" + if (charging) " and charging." else "."
        } else {
            ""
        }
        val securityStr = if (snap.failedUnlockCount > 0) {
            " Security note: ${snap.failedUnlockCount} failed unlock attempts logged."
        } else if (snap.isAdminActive) {
            " Security perimeter nominal with zero failed unlocks."
        } else {
            ""
        }
        val notesStr = if (state.savedNotes.isNotEmpty()) {
            " You have ${state.savedNotes.size} saved memory notes."
        } else {
            ""
        }
        return "Good day, $name. It is $time on $day.$weatherStr$commuteStr$batteryStr$securityStr$notesStr All VYOM systems are online."
    }

    private fun formatDuration(totalSeconds: Int): String {
        val hrs = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return buildList {
            if (hrs > 0) add("$hrs ${if (hrs == 1) "hour" else "hours"}")
            if (mins > 0) add("$mins ${if (mins == 1) "minute" else "minutes"}")
            if (secs > 0) add("$secs ${if (secs == 1) "second" else "seconds"}")
        }.joinToString(" ").ifEmpty { "$totalSeconds seconds" }
    }

    private fun shouldUseNeuralVoice(): Boolean {
        return _uiState.value.settings.neuralVoiceEnabled && !_uiState.value.isEffectivelyOffline
    }

    private fun canUseVoiceOutput(): Boolean {
        val s = _uiState.value
        return s.settings.ttsEnabled && !s.liveState.paused && (s.ttsSupported || shouldUseNeuralVoice())
    }

    private fun beginVoiceStream() {
        voiceTurnEpoch++
        neuralTurnFellBack = false
        activeTurnStreamClosed = false
        activeTurnUsesNeural = shouldUseNeuralVoice()
        if (ttsEngine.isMediaVolumeMuted()) {
            setLiveNotice(getApplication<Application>().getString(R.string.voice_volume_muted_notice))
        }
        if (activeTurnUsesNeural) {
            ttsEngine.stop()
            neuralTts.beginTurnStream()
        } else {
            neuralTts.stop()
            ttsEngine.beginTurnStream()
        }
    }

    private fun enqueueVoiceChunk(text: String, flushExisting: Boolean) {
        if (activeTurnUsesNeural && !neuralTurnFellBack) {
            neuralTts.enqueue(text, flushExisting = flushExisting)
        } else {
            ttsEngine.enqueueChunk(text, flushExisting = flushExisting)
        }
    }

    private fun completeVoiceStream() {
        activeTurnStreamClosed = true
        if (activeTurnUsesNeural && !neuralTurnFellBack) {
            neuralTts.markTurnStreamComplete()
        } else {
            ttsEngine.markTurnStreamComplete()
        }
    }

    private fun stopAllVoiceOutput() {
        voiceTurnEpoch++
        neuralTurnFellBack = false
        activeTurnStreamClosed = true
        activeTurnUsesNeural = false
        neuralTts.stop()
        ttsEngine.stop()
    }

    private fun speakLocalReply(
        replyText: String,
        resumeListeningAfter: Boolean,
        skipLiveAppend: Boolean = false,
        forceSpeak: Boolean = false,
    ) {
        restartJob?.cancel()
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        autoResumeAfterSpeech = resumeListeningAfter
        active = true
        simulating = false
        thinkingNow = false
        appendTranscriptLine("VYOM: $replyText")
        if (activeTurnSyncToBackend) {
            vyomHubBridge?.recordAssistantReply(replyText)
            activeTurnSyncToBackend = false
        }
        recordConsoleEntry(
            kind = ConsoleEntryKind.JARVIS_REPLY,
            text = replyText,
            routeLabel = "LOCAL",
        )
        if (!skipLiveAppend) {
            appendLiveMessage(sender = LiveMessageSender.JARVIS, text = replyText)
        }
        _uiState.update {
            it.copy(
                assistantReply = replyText,
                interim = "",
                aiError = null,
            )
        }
        startSmoothingLoop()

        val useTts = forceSpeak || canUseVoiceOutput()
        if (useTts) {
            transitionToSpeaking()
            beginVoiceStream()
            enqueueVoiceChunk(replyText, flushExisting = true)
            completeVoiceStream()
        } else {
            if (lockAfterSpeech) {
                lockAfterSpeech = false
                adminManager.lockDeviceNow()
                refreshSecuritySnapshot()
            }
            finishTurnWithoutTts()
        }
    }

    private fun speakClosingPhraseAndStop() {
        lockAfterSpeech = false
        speakLocalReply("Standing by.", resumeListeningAfter = false)
    }

    private fun transitionToSpeaking() {
        if (!speakingNow) {
            speakingNow = true
            thinkingNow = false
            lastTtsPulseMs = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    isListening = false,
                    status = VoiceEngineStatus.SPEAKING,
                )
            }
        }
    }

    private fun shouldAutoResumeMic(): Boolean {
        if (!LiveSessionController.isMicAllowed()) return false
        val st = _uiState.value
        val micReady = hasRecordAudioPermission() && SpeechRecognizer.isRecognitionAvailable(getApplication())
        return if (st.liveState.active) {
            !st.liveState.micMuted && !st.liveState.paused && micReady
        } else {
            autoResumeAfterSpeech && micReady
        }
    }

    private fun onTtsPlaybackFinished() {
        if (lockAfterSpeech) {
            lockAfterSpeech = false
            adminManager.lockDeviceNow()
            refreshSecuritySnapshot()
            stop()
            return
        }

        if (!speakingNow && !active) return
        speakingNow = false
        if (!active || !LiveSessionController.isMicAllowed()) {
            val shouldDismiss = dismissAfterSpeech
            dismissAfterSpeech = false
            if (shouldDismiss) {
                forceStopAllMicCapture(reason = "Standing by.", stopLiveService = true)
                _dismissToPreviousAppEvents.tryEmit(Unit)
            }
            return
        }

        if (shouldAutoResumeMic()) {
            restartJob?.cancel()
            restartJob = viewModelScope.launch {
                delay(60L)
                if (LiveSessionController.isMicAllowed() &&
                    active && !simulating && !thinkingNow && !speakingNow &&
                    !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused
                ) {
                    _uiState.update {
                        it.copy(
                            isListening = true,
                            status = VoiceEngineStatus.LISTENING,
                            interim = "",
                        )
                    }
                    startSpeechRecognizer()
                }
            }
        } else {
            finishTurnWithoutTts()
        }
    }

    private fun finishTurnWithoutTts() {
        speakingNow = false
        thinkingNow = false
        val resumeListening = LiveSessionController.isMicAllowed() &&
            shouldAutoResumeMic() &&
            (_uiState.value.liveState.active || _uiState.value.settings.autoListenAfterReply)

        if (resumeListening) {
            restartJob?.cancel()
            restartJob = viewModelScope.launch {
                delay(50L)
                if (LiveSessionController.isMicAllowed() &&
                    active && !simulating && !thinkingNow && !speakingNow &&
                    !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused
                ) {
                    _uiState.update {
                        it.copy(
                            isListening = true,
                            status = VoiceEngineStatus.LISTENING,
                            interim = "",
                        )
                    }
                    startSpeechRecognizer()
                }
            }
        } else {
            LiveSessionController.setMicSessionActive(false)
            active = false
            WakeWordBus.isActiveListeningInApp = false
            cancelIdleAutoOffTimer()
            targetLevel = 0f
            val shouldDismiss = dismissAfterSpeech
            dismissAfterSpeech = false
            _uiState.update {
                it.copy(
                    isListening = false,
                    status = VoiceEngineStatus.IDLE,
                )
            }
            if (shouldDismiss) {
                releaseAllAudioFocus()
                _dismissToPreviousAppEvents.tryEmit(Unit)
            }
        }
    }

    private fun handleAiFailure(message: String, failedPrompt: String? = null) {
        thinkingNow = false
        speakingNow = false
        lockAfterSpeech = false
        active = false
        WakeWordBus.isActiveListeningInApp = false
        cancelIdleAutoOffTimer()
        stopAllVoiceOutput()
        targetLevel = 0f
        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.IDLE,
                aiError = message,
                lastFailedPrompt = failedPrompt ?: it.lastFailedPrompt,
            )
        }
        recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Error: $message")
    }

    private fun standbyOrIdleStatus(): VoiceEngineStatus = VoiceEngineStatus.IDLE

    private fun appendLiveMessage(
        sender: LiveMessageSender,
        text: String,
        viaVoice: Boolean = false,
        card: LiveVisualCard? = null,
        isStreaming: Boolean = false,
    ): String {
        val msg = LiveChatMessage(
            sender = sender,
            text = text,
            viaVoice = viaVoice,
            card = card,
            isStreaming = isStreaming,
        )
        _uiState.update { current ->
            val updated = (current.liveMessages + msg).takeLast(MAX_LIVE_MESSAGES_UI)
            current.copy(liveMessages = updated)
        }
        return msg.id
    }

    private fun updateStreamingLiveMessage(messageId: String, accumulated: String) {
        _uiState.update { current ->
            current.copy(
                liveMessages = current.liveMessages.map { msg ->
                    if (msg.id == messageId) msg.copy(text = accumulated, isStreaming = true) else msg
                },
            )
        }
    }

    private fun buildRoutingDecision(
        rawPrompt: String,
        proModeEnabled: Boolean = _uiState.value.settings.proModeEnabled,
        hasMultimodal: Boolean = false,
        hasFileAttachment: Boolean = false,
        includeHistory: Boolean = false,
    ): RoutingDecision {
        val state = _uiState.value
        val useCustom = GeminiApiKeyHelper.resolveEngine(
            mode = state.settings.apiEngineMode,
            hasCustomKey = state.hasCustomApiKey,
        ).useCustomKey
        val activeModels = GeminiModelSelector.filterActiveModels(state.availableGeminiModels)
        val savedFast = state.settings.selectedFastModelId.trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
        val savedHigh = state.settings.selectedHighModelId.trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
        val fastModel = if (useCustom) {
            savedFast
                ?: GeminiModelSelector.pickDefaultFastModel(activeModels).orEmpty()
        } else {
            savedFast ?: SmartPromptRouter.FAST_MODEL
        }
        val highModel = if (useCustom) {
            savedHigh
                ?: GeminiModelSelector.pickDefaultHighModel(activeModels).orEmpty()
        } else {
            savedHigh ?: SmartPromptRouter.COMPLEX_MODEL
        }
        val historyChars = if (includeHistory) {
            conversationHistory.sumOf { content ->
                content.parts.filterIsInstance<com.google.firebase.ai.type.TextPart>().sumOf { it.text.length }
            }
        } else {
            0
        }
        return SmartPromptRouter.route(
            rawPrompt = rawPrompt,
            proModeEnabled = proModeEnabled,
            hasMultimodal = hasMultimodal,
            fastModelName = fastModel,
            complexModelName = highModel,
            historyCharCount = historyChars,
            hasFileAttachment = hasFileAttachment,
        )
    }

    private fun finalizeStreamingLiveMessage(
        messageId: String,
        finalText: String,
        card: LiveVisualCard? = null,
        routeBadge: String? = null,
        modelName: String? = null,
    ) {
        _uiState.update { current ->
            current.copy(
                liveMessages = current.liveMessages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(
                            text = finalText,
                            card = card ?: msg.card,
                            isStreaming = false,
                            routeBadge = routeBadge ?: msg.routeBadge,
                            modelName = modelName ?: msg.modelName,
                        )
                    } else {
                        msg
                    }
                },
            )
        }
    }

    private fun appendHistoryWithRetention(userPrompt: String, modelReply: String) {
        val cleanUser = userPrompt.trim()
        val cleanReply = modelReply.trim()
        if (!ChatHistoryNormalizer.isUsableTurn("user", cleanUser) ||
            !ChatHistoryNormalizer.isUsableTurn("model", cleanReply)
        ) {
            return
        }
        val now = System.currentTimeMillis()
        val sessionId = activeChatSession.sessionId
        val updatedTurns = activeChatSession.turns + listOf(
            ChatTurn(sessionId = sessionId, role = "user", text = cleanUser, timestampMillis = now),
            ChatTurn(sessionId = sessionId, role = "model", text = cleanReply, timestampMillis = now + 1L),
        )
        val trimmed = RollingSummaryEngine.trimIfNeeded(
            turns = updatedTurns,
            existingSummary = rollingSummary.toString(),
            maxRawTurns = RollingSummaryEngine.MAX_RAW_TURNS_BEFORE_SUMMARIZE,
            maxSummaryChars = RollingSummaryEngine.MAX_ROLLING_SUMMARY_CHARS,
        )
        activeChatSession = activeChatSession.copy(
            turns = trimmed.keptTurns,
            rollingSummary = trimmed.rollingSummary,
            updatedAtMillis = now + 1L,
        )
        rollingSummary.setLength(0)
        rollingSummary.append(trimmed.rollingSummary)
        conversationHistory.clear()
        conversationHistory.addAll(
            ChatHistoryNormalizer.toContentList(
                activeChatSession.turns,
                maxTurns = ChatHistoryNormalizer.DEFAULT_MAX_TURNS,
            ),
        )
        chatHistoryStore.save(activeChatSession)
        _uiState.update { current ->
            current.copy(
                liveState = current.liveState.copy(
                    turnCount = current.liveState.turnCount + 1,
                    rollingSummaryActive = rollingSummary.isNotEmpty(),
                ),
            )
        }
    }

    private fun appendTranscriptLine(line: String) {
        _uiState.update { current ->
            val combined = if (current.transcript.isEmpty()) line else "${current.transcript}\n$line"
            current.copy(transcript = capTranscript(combined), interim = "")
        }
    }

    private fun prepareNewConsoleBranch() {
        _uiState.update { it.copy(activeConsoleBranchId = null) }
    }

    fun startNewConsoleBranch(isLiveSession: Boolean = false): String {
        val now = System.currentTimeMillis()
        val newBranch = ConsoleBranch(
            title = if (isLiveSession) "Live Session" else "New Session",
            createdAtMillis = now,
            updatedAtMillis = now,
            entries = emptyList(),
            isLiveSession = isLiveSession,
        )
        val updated = (listOf(newBranch) + _uiState.value.consoleBranches).take(60)
        _uiState.update {
            it.copy(
                consoleBranches = updated,
                activeConsoleBranchId = newBranch.id,
            )
        }
        consoleStore.save(updated)
        syncCloudAsync { it.upsertConsoleBranch(newBranch) }
        return newBranch.id
    }

    private fun recordConsoleEntry(
        kind: ConsoleEntryKind,
        text: String,
        routeLabel: String? = null,
        modelName: String? = null,
        sourcesCount: Int = 0,
        isLiveSession: Boolean = _uiState.value.liveState.active,
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val entry = ConsoleEntry(
            kind = kind,
            text = clean,
            routeLabel = routeLabel,
            modelName = modelName,
            sourcesCount = sourcesCount,
        )
        var savedBranches: List<ConsoleBranch> = emptyList()
        var targetBranchId = ""
        _uiState.update { current ->
            val (nextBranches, nextActiveId) = ConsoleArchiveCodec.appendEntry(
                branches = current.consoleBranches,
                activeBranchId = current.activeConsoleBranchId,
                entry = entry,
                isLiveSession = isLiveSession,
            )
            savedBranches = nextBranches
            targetBranchId = nextActiveId.ifBlank { current.activeConsoleBranchId.orEmpty() }
            current.copy(
                consoleBranches = nextBranches,
                activeConsoleBranchId = nextActiveId.ifBlank { current.activeConsoleBranchId },
            )
        }
        consoleStore.save(savedBranches)
        val branchToSync = savedBranches.firstOrNull { it.id == targetBranchId }
        if (branchToSync != null) {
            syncCloudAsync { repo ->
                repo.upsertConsoleBranch(branchToSync)
                repo.addConsoleEntry(branchToSync.id, entry)
            }
        }
    }

    fun deleteConsoleBranch(branchId: String) {
        val removedBranch = _uiState.value.consoleBranches.firstOrNull { it.id == branchId }
        var savedBranches: List<ConsoleBranch> = emptyList()
        _uiState.update { current ->
            val next = ConsoleArchiveCodec.deleteBranch(current.consoleBranches, branchId)
            savedBranches = next
            current.copy(
                consoleBranches = next,
                activeConsoleBranchId = if (current.activeConsoleBranchId == branchId) null else current.activeConsoleBranchId,
            )
        }
        consoleStore.deleteBranchBlobs(removedBranch)
        consoleStore.save(savedBranches)
        syncCloudAsync { it.deleteConsoleBranch(branchId) }
    }

    fun deleteConsoleEntry(branchId: String, entryId: String) {
        var savedBranches: List<ConsoleBranch> = emptyList()
        _uiState.update { current ->
            val next = ConsoleArchiveCodec.deleteEntry(current.consoleBranches, branchId, entryId)
            savedBranches = next
            val stillExists = current.activeConsoleBranchId?.let { id -> next.any { it.id == id } } ?: false
            current.copy(
                consoleBranches = next,
                activeConsoleBranchId = if (stillExists) current.activeConsoleBranchId else null,
            )
        }
        consoleStore.deleteEntryBlob(entryId)
        consoleStore.save(savedBranches)
        syncCloudAsync { it.deleteConsoleEntry(branchId, entryId) }
    }

    fun clearConsoleArchive() {
        _uiState.update {
            it.copy(
                consoleBranches = emptyList(),
                activeConsoleBranchId = null,
            )
        }
        consoleStore.clearAllBlobs()
        consoleStore.save(emptyList())
        syncCloudAsync { it.clearConsoleArchive() }
    }

    // --- Unlimited Text Vault APIs (file-backed blobs on Dispatchers.IO) ---

    data class ConsoleScratchpadState(
        val isOpen: Boolean = false,
        val editingEntryId: String? = null,
        val targetBranchId: String? = null,
        val title: String = "",
        val body: String = "",
        val category: ConsoleCategory = ConsoleCategory.NOTE,
        val isSaving: Boolean = false,
    )

    private val _consoleScratchpadState = MutableStateFlow(ConsoleScratchpadState())
    val consoleScratchpadState: StateFlow<ConsoleScratchpadState> = _consoleScratchpadState.asStateFlow()

    fun openConsoleScratchpad(
        title: String = "",
        body: String = "",
        category: ConsoleCategory = ConsoleCategory.NOTE,
        editingEntryId: String? = null,
        targetBranchId: String? = null,
    ) {
        _consoleScratchpadState.value = ConsoleScratchpadState(
            isOpen = true,
            editingEntryId = editingEntryId,
            targetBranchId = targetBranchId,
            title = title,
            body = body,
            category = category,
        )
    }

    fun openConsoleEntryForEdit(branchId: String, entry: ConsoleEntry) {
        viewModelScope.launch {
            val fullText = consoleStore.readFullText(entry.id)
            _consoleScratchpadState.value = ConsoleScratchpadState(
                isOpen = true,
                editingEntryId = entry.id,
                targetBranchId = branchId,
                title = entry.displayPreview.take(40),
                body = fullText,
                category = entry.category,
            )
        }
    }

    fun updateConsoleScratchpadTitle(title: String) {
        _consoleScratchpadState.update { it.copy(title = title) }
    }

    fun updateConsoleScratchpadBody(body: String) {
        _consoleScratchpadState.update { it.copy(body = body) }
    }

    fun updateConsoleScratchpadCategory(category: ConsoleCategory) {
        _consoleScratchpadState.update { it.copy(category = category) }
    }

    fun closeConsoleScratchpad() {
        _consoleScratchpadState.value = ConsoleScratchpadState()
    }

    fun commitConsoleScratchpad(onSaved: (String) -> Unit = {}) {
        val draft = _consoleScratchpadState.value
        val content = draft.body
        if (content.isBlank()) return
        _consoleScratchpadState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val entryId = if (draft.editingEntryId != null) {
                replaceConsoleEntryText(draft.editingEntryId, content)
                draft.editingEntryId
            } else {
                saveUnlimitedTextToConsole(
                    branchId = draft.targetBranchId,
                    title = draft.title.ifBlank { ConsoleArchiveCodec.deriveBranchTitle(content, "Unlimited Note") },
                    category = draft.category,
                    content = content,
                    sourceLabel = "Scratchpad",
                )
            }
            _consoleScratchpadState.value = ConsoleScratchpadState()
            onSaved(entryId)
        }
    }

    suspend fun saveUnlimitedTextToConsole(
        branchId: String? = null,
        title: String,
        category: ConsoleCategory = ConsoleCategory.NOTE,
        content: String,
        sourceLabel: String = "Manual Paste",
    ): String {
        val entryId = consoleStore.saveUnlimitedText(
            branchId = branchId,
            title = title,
            category = category,
            content = content,
            sourceLabel = sourceLabel,
        )
        val reloaded = consoleStore.load()
        val owningBranch = reloaded.firstOrNull { b -> b.entries.any { it.id == entryId } }
        _uiState.update {
            it.copy(
                consoleBranches = reloaded,
                activeConsoleBranchId = owningBranch?.id ?: it.activeConsoleBranchId,
            )
        }
        val savedEntry = owningBranch?.entries?.firstOrNull { it.id == entryId }
        if (owningBranch != null && savedEntry != null) {
            syncCloudAsync { repo ->
                repo.upsertConsoleBranch(owningBranch)
                repo.addConsoleEntry(owningBranch.id, savedEntry)
            }
        }
        return entryId
    }

    fun saveSharedTextToConsole(content: String, title: String = "Shared Text") {
        if (content.isBlank()) return
        viewModelScope.launch {
            val resolvedTitle = title.ifBlank { ConsoleArchiveCodec.deriveBranchTitle(content, "Shared Text") }
            saveUnlimitedTextToConsole(
                title = resolvedTitle,
                category = ConsoleCategory.NOTE,
                content = content,
                sourceLabel = "Share Sheet",
            )
        }
    }

    fun pasteClipboardToNewConsoleBranch(
        context: Context,
        onResult: (saved: Boolean, entryId: String?, summary: String) -> Unit = { _, _, _ -> },
    ) {
        val text = readClipboardText()
        if (text.isBlank()) {
            onResult(false, null, "Clipboard is empty.")
            return
        }
        viewModelScope.launch {
            val entryId = saveUnlimitedTextToConsole(
                title = ConsoleArchiveCodec.deriveBranchTitle(text, "Clipboard Note"),
                category = ConsoleCategory.NOTE,
                content = text,
                sourceLabel = "Clipboard",
            )
            val words = ConsoleTextMetrics.formatCount(ConsoleTextMetrics.countWords(text))
            val size = ConsoleTextMetrics.formatByteSize(ConsoleTextMetrics.utf8ByteLength(text))
            onResult(true, entryId, "Saved $words words ($size) to Console.")
        }
    }

    fun appendClipboardToConsoleEntry(
        entryId: String,
        onResult: (ok: Boolean, message: String) -> Unit = { _, _ -> },
    ) {
        val extra = readClipboardText()
        if (extra.isBlank()) {
            onResult(false, "Clipboard is empty.")
            return
        }
        appendUnlimitedTextToConsoleEntry(entryId, extra) { updated ->
            if (updated != null) {
                val words = ConsoleTextMetrics.formatCount(updated.wordCount)
                onResult(true, "Appended clipboard · $words words total.")
            } else {
                onResult(false, "Failed to append clipboard.")
            }
        }
    }

    fun appendUnlimitedTextToConsoleEntry(
        entryId: String,
        extraText: String,
        separator: String = "\n\n",
        onComplete: (ConsoleEntry?) -> Unit = {},
    ) {
        if (extraText.isBlank()) {
            onComplete(null)
            return
        }
        viewModelScope.launch {
            val updatedEntry = consoleStore.appendUnlimitedText(entryId, extraText, separator)
            val reloaded = consoleStore.load()
            _uiState.update { it.copy(consoleBranches = reloaded) }
            val owningBranch = reloaded.firstOrNull { b -> b.entries.any { it.id == entryId } }
            if (owningBranch != null && updatedEntry != null) {
                syncCloudAsync { repo ->
                    repo.upsertConsoleBranch(owningBranch)
                    repo.addConsoleEntry(owningBranch.id, updatedEntry)
                }
            }
            onComplete(updatedEntry)
        }
    }

    suspend fun replaceConsoleEntryText(entryId: String, newContent: String): ConsoleEntry? {
        val updatedEntry = consoleStore.replaceEntryText(entryId, newContent)
        val reloaded = consoleStore.load()
        _uiState.update { it.copy(consoleBranches = reloaded) }
        val owningBranch = reloaded.firstOrNull { b -> b.entries.any { it.id == entryId } }
        if (owningBranch != null && updatedEntry != null) {
            syncCloudAsync { repo ->
                repo.upsertConsoleBranch(owningBranch)
                repo.addConsoleEntry(owningBranch.id, updatedEntry)
            }
        }
        return updatedEntry
    }

    fun importDocumentUriToConsole(
        context: Context,
        uri: Uri,
        sourceLabel: String = "File Import",
        fallbackTitle: String = "Imported File",
        onResult: (ok: Boolean, message: String) -> Unit = { _, _ -> },
    ) {
        viewModelScope.launch {
            try {
                val displayName = resolveUriDisplayName(context, uri).ifBlank { fallbackTitle }
                val stream = context.contentResolver.openInputStream(uri)
                if (stream == null) {
                    onResult(false, "Unable to open selected file.")
                    return@launch
                }
                val entryId = consoleStore.saveUnlimitedStream(
                    title = displayName,
                    category = ConsoleCategory.NOTE,
                    inputStream = stream,
                    sourceLabel = sourceLabel,
                )
                val reloaded = consoleStore.load()
                val owningBranch = reloaded.firstOrNull { b -> b.entries.any { it.id == entryId } }
                _uiState.update {
                    it.copy(
                        consoleBranches = reloaded,
                        activeConsoleBranchId = owningBranch?.id ?: it.activeConsoleBranchId,
                    )
                }
                val savedEntry = owningBranch?.entries?.firstOrNull { it.id == entryId }
                if (owningBranch != null && savedEntry != null) {
                    syncCloudAsync { repo ->
                        repo.upsertConsoleBranch(owningBranch)
                        repo.addConsoleEntry(owningBranch.id, savedEntry)
                    }
                    val size = ConsoleTextMetrics.formatByteSize(savedEntry.byteSize)
                    val words = ConsoleTextMetrics.formatCount(savedEntry.wordCount)
                    onResult(true, "Imported $displayName ($words words • $size).")
                } else {
                    onResult(true, "Imported $displayName.")
                }
            } catch (e: Exception) {
                onResult(false, "Import failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    private fun resolveUriDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        } catch (_: Exception) {
            uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        }
    }

    suspend fun readConsoleEntryChunks(
        entryId: String,
        chunkSizeChars: Int = ConsoleTextMetrics.DEFAULT_READER_CHUNK_CHARS,
    ): List<String> = consoleStore.readEntryChunks(entryId, chunkSizeChars)

    suspend fun readConsoleEntryFullText(entryId: String): String = consoleStore.readFullText(entryId)

    suspend fun searchConsoleBranchesStreaming(
        branches: List<ConsoleBranch>,
        query: String,
        kindFilter: ConsoleEntryKind?,
    ): List<ConsoleBranch> = consoleStore.searchBranchesStreaming(branches, query, kindFilter)

    fun exportConsoleEntryToFileShare(
        context: Context,
        title: String,
        entryId: String,
        extension: String = "txt",
        onResult: (ok: Boolean, message: String) -> Unit = { _, _ -> },
    ) {
        viewModelScope.launch {
            try {
                val file = consoleStore.writeEntryExportFile(title, entryId, extension)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val mime = if (extension.equals("md", ignoreCase = true)) "text/markdown" else "text/plain"
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, title).apply {
                    if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                onResult(true, "Exported ${file.name}")
            } catch (e: Exception) {
                onResult(false, "Export failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    fun writeConsoleEntryToDocumentUri(
        context: Context,
        entryId: String,
        uri: Uri,
        onResult: (ok: Boolean, message: String) -> Unit = { _, _ -> },
    ) {
        viewModelScope.launch {
            try {
                val out = context.contentResolver.openOutputStream(uri)
                if (out == null) {
                    onResult(false, "Unable to write destination file.")
                    return@launch
                }
                consoleStore.copyEntryToOutputStream(entryId, out)
                onResult(true, "Saved document successfully.")
            } catch (e: Exception) {
                onResult(false, "Save failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    fun shareConsoleBranch(context: Context, branch: ConsoleBranch) {
        val totalBytes = branch.entries.sumOf { it.byteSize }
        if (totalBytes > ConsoleTextMetrics.SAFE_CLIPBOARD_DIRECT_BYTES) {
            viewModelScope.launch {
                try {
                    val file = consoleStore.writeBranchExportFile(branch, "txt")
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, branch.title)
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(sendIntent, branch.title).apply {
                        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                } catch (_: Exception) {
                    // Ignored if no share target available.
                }
            }
            return
        }
        viewModelScope.launch {
            val file = try {
                consoleStore.writeBranchExportFile(branch, "txt")
            } catch (_: Exception) {
                null
            }
            if (file != null) {
                try {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, branch.title)
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(sendIntent, branch.title).apply {
                        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                    return@launch
                } catch (_: Exception) {
                    // Fall through to plain text share.
                }
            }
            val text = ConsoleArchiveCodec.formatBranchForExport(branch)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, branch.title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, branch.title).apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(chooser)
            } catch (_: Exception) {
                // Ignored if no share target available.
            }
        }
    }

    private fun loadSavedNotes(): List<String> {
        val raw = prefs.getString(KEY_SAVED_NOTES, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(NOTE_DELIM).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun saveNotes(notes: List<String>) {
        prefs.edit().putString(KEY_SAVED_NOTES, notes.joinToString(NOTE_DELIM)).apply()
    }

    private fun loadRoutines(): List<JarvisRoutine> {
        return JarvisRoutinesCodec.decodeJson(prefs.getString(KEY_ROUTINES_JSON, null))
    }

    private fun saveRoutines(routines: List<JarvisRoutine>) {
        prefs.edit().putString(KEY_ROUTINES_JSON, JarvisRoutinesCodec.encodeJson(routines)).apply()
    }

    private fun loadTasks(): List<JarvisTask> {
        return JarvisTasksCodec.decodeJson(prefs.getString(KEY_TASKS_JSON, null))
    }

    private fun saveTasks(tasks: List<JarvisTask>) {
        prefs.edit().putString(KEY_TASKS_JSON, JarvisTasksCodec.encodeJson(tasks)).apply()
    }

    private fun loadShoppingList(): List<String> {
        val raw = prefs.getString(KEY_SHOPPING_LIST, "").orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(NOTE_DELIM).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun saveShoppingList(items: List<String>) {
        prefs.edit().putString(KEY_SHOPPING_LIST, items.joinToString(NOTE_DELIM)).apply()
    }

    private fun loadSettings(): JarvisSettings {
        val fpsVal = prefs.getInt(KEY_TARGET_FPS, 60)
        val rawPhrase = prefs.getString(WakeWordContract.KEY_WAKE_PHRASE, WakeWordContract.DEFAULT_WAKE_PHRASE)
            ?: WakeWordContract.DEFAULT_WAKE_PHRASE
        val wakePhrase = WakeWordMatcher.sanitizePhraseInput(rawPhrase)
            .ifEmpty { WakeWordContract.DEFAULT_WAKE_PHRASE }
        val toneName = prefs.getString(KEY_ASSISTANT_TONE, AssistantTone.CONCISE.name)
        val tone = AssistantTone.entries.firstOrNull { it.name == toneName } ?: AssistantTone.CONCISE
        val orbThemeName = prefs.getString(KEY_ORB_THEME, OrbThemeMode.AMBER_MK2.name)
        val orbTheme = OrbThemeMode.entries.firstOrNull { it.name == orbThemeName } ?: OrbThemeMode.AMBER_MK2
        val voiceStyleName = prefs.getString(KEY_VOICE_STYLE, VoiceStylePreset.US_CRISP.name)
        val voiceStyle = VoiceStylePreset.entries.firstOrNull { it.name == voiceStyleName } ?: VoiceStylePreset.US_CRISP
        val scrollDistName = prefs.getString(KEY_SCROLL_SPEED_DISTANCE, ScrollDistance.NORMAL.name)
        val scrollDist = ScrollDistance.entries.firstOrNull { it.name == scrollDistName } ?: ScrollDistance.NORMAL
        val macroTimeoutName = prefs.getString(KEY_MACRO_TIMEOUT_PRESET, MacroStepTimeoutPreset.NORMAL.name)
        val macroTimeout = MacroStepTimeoutPreset.entries.firstOrNull { it.name == macroTimeoutName }
            ?: MacroStepTimeoutPreset.NORMAL
        val apiEngineModeName = prefs.getString(KEY_API_ENGINE_MODE, ApiEngineMode.AUTO_PREFER_KEY.name)
        val apiEngineMode = ApiEngineMode.entries.firstOrNull { it.name == apiEngineModeName }
            ?: ApiEngineMode.AUTO_PREFER_KEY
        return JarvisSettings(
            targetFps = if (fpsVal == 30) TargetFps.FPS_30 else TargetFps.FPS_60,
            highDetailOrb = prefs.getBoolean(KEY_HIGH_DETAIL, true),
            showWaveformOnHome = prefs.getBoolean(KEY_SHOW_WAVEFORM, true),
            showTelemetryOnHome = prefs.getBoolean(KEY_SHOW_TELEMETRY, false),
            showTranscriptOnHome = prefs.getBoolean(KEY_SHOW_TRANSCRIPT, false),
            wakeWordEnabled = false,
            wakePhrase = wakePhrase,
            ttsEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
            neuralVoiceEnabled = prefs.getBoolean(KEY_NEURAL_VOICE_ENABLED, true),
            autoListenAfterReply = prefs.getBoolean(KEY_AUTO_LISTEN, true),
            speechRate = prefs.getFloat(KEY_SPEECH_RATE, SpeechRatePreset.CRISP.rate).coerceIn(0.75f, 1.5f),
            voiceStyle = voiceStyle,
            lowLatencyLiveMode = prefs.getBoolean(KEY_LOW_LATENCY_LIVE, true),
            proModeEnabled = prefs.getBoolean(KEY_PRO_MODE_ENABLED, false),
            voiceLockEnabled = prefs.getBoolean(KEY_VOICE_LOCK_ENABLED, true),
            intrusionBriefingEnabled = prefs.getBoolean(KEY_INTRUSION_BRIEFING, true),
            appLauncherEnabled = prefs.getBoolean(KEY_APP_LAUNCHER, true),
            alarmsTimersEnabled = prefs.getBoolean(KEY_ALARMS_TIMERS, true),
            mediaControlsEnabled = prefs.getBoolean(KEY_MEDIA_CONTROLS, true),
            dailyBriefingEnabled = prefs.getBoolean(KEY_DAILY_BRIEFING, true),
            visionEnabled = prefs.getBoolean(KEY_VISION_ENABLED, true),
            routinesEnabled = prefs.getBoolean(KEY_ROUTINES_ENABLED, true),
            weatherEnabled = prefs.getBoolean(KEY_WEATHER_ENABLED, true),
            proactiveContextEnabled = prefs.getBoolean(KEY_PROACTIVE_CONTEXT, true),
            commuteDestination = prefs.getString(KEY_COMMUTE_DESTINATION, "").orEmpty(),
            notificationReaderEnabled = prefs.getBoolean(KEY_NOTIF_READER_ENABLED, true),
            busyModeEnabled = prefs.getBoolean(KEY_BUSY_MODE, false),
            busyContext = prefs.getString(KEY_BUSY_CONTEXT, "").orEmpty(),
            urgentKeywords = prefs.getString(KEY_URGENT_KEYWORDS, "").orEmpty(),
            manualOfflineMode = prefs.getBoolean(KEY_MANUAL_OFFLINE, false),
            heavyReasoningRelayEnabled = prefs.getBoolean(KEY_HEAVY_REASONING_RELAY, false),
            autoDockOnCharge = prefs.getBoolean(KEY_AUTO_DOCK_ON_CHARGE, true),
            orbTheme = orbTheme,
            autoLockdownAlert = prefs.getBoolean(KEY_AUTO_LOCKDOWN_ALERT, true),
            soundFxEnabled = prefs.getBoolean(KEY_SOUND_FX_ENABLED, true),
            smartClipboardEnabled = prefs.getBoolean(KEY_SMART_CLIPBOARD, true),
            deskDockDimEnabled = prefs.getBoolean(KEY_DESK_DOCK_DIM, true),
            userName = prefs.getString(KEY_USER_NAME, "").orEmpty(),
            userCity = prefs.getString(KEY_USER_CITY, "").orEmpty(),
            assistantTone = tone,
            episodicMemoryEnabled = prefs.getBoolean(KEY_EPISODIC_MEMORY_ENABLED, true),
            autoCorrectVoiceEnabled = prefs.getBoolean(KEY_AUTO_CORRECT_VOICE, true),
            customWordFixes = VoiceAutoCorrector.decodeCustomFixes(prefs.getString(KEY_CUSTOM_WORD_FIXES, null)),
            motionFlipStandbyEnabled = prefs.getBoolean(KEY_MOTION_FLIP_STANDBY, false),
            motionShakeWakeEnabled = prefs.getBoolean(KEY_MOTION_SHAKE_WAKE, false),
            motionUprightDockEnabled = prefs.getBoolean(KEY_MOTION_UPRIGHT_DOCK, false),
            motionSensitivity = prefs.getFloat(KEY_MOTION_SENSITIVITY, 0.6f).coerceIn(0.1f, 1.0f),
            callsMessagesEnabled = prefs.getBoolean(KEY_CALLS_MESSAGES, true),
            allowOnLockScreen = prefs.getBoolean(KEY_ALLOW_LOCK_SCREEN, false),
            allowCallsMessagesOnLockScreen = prefs.getBoolean(KEY_ALLOW_LOCK_SCREEN_COMMS, false),
            smartHomeActionsEnabled = prefs.getBoolean(KEY_SMART_HOME_ENABLED, true),
            relationships = RelationshipCodec.decodeJson(prefs.getString(KEY_RELATIONSHIPS_JSON, null)),
            screenControlEnabled = prefs.getBoolean(KEY_SCREEN_CONTROL_ENABLED, true),
            confirmBeforeSending = prefs.getBoolean(KEY_CONFIRM_BEFORE_SENDING, true),
            showTapHighlight = prefs.getBoolean(KEY_SHOW_TAP_HIGHLIGHT, true),
            scrollSpeedDistance = scrollDist,
            autoHideNumberBadges = prefs.getBoolean(KEY_AUTO_HIDE_BADGES, true),
            agentCursorAutoShow = prefs.getBoolean(AgentCursorController.PREF_CURSOR_AUTO_SHOW, true),
            agentCursorVisualAppLaunch = prefs.getBoolean(AgentCursorController.PREF_CURSOR_VISUAL_APP_LAUNCH, true),
            agentCursorManualEnabled = prefs.getBoolean(AgentCursorController.PREF_CURSOR_MANUAL_HUD, false),
            agentCursorTrackpadSensitivity = prefs.getFloat(
                AgentCursorController.PREF_CURSOR_TRACKPAD_SENSITIVITY,
                AgentCursorController.DEFAULT_TRACKPAD_SENSITIVITY,
            ).coerceIn(0.8f, 3.0f),
            whatsappMacroEnabled = prefs.getBoolean(KEY_WA_MACRO_ENABLED, true),
            youtubeMacroEnabled = prefs.getBoolean(KEY_YT_MACRO_ENABLED, true),
            genericAppSearchMacroEnabled = prefs.getBoolean(KEY_GENERIC_SEARCH_MACRO_ENABLED, true),
            macroStepTimeout = macroTimeout,
            customAppMacros = CustomAppMacrosCodec.decodeJson(prefs.getString(KEY_CUSTOM_MACROS_JSON, null)),
            apiEngineMode = apiEngineMode,
            selectedFastModelId = prefs.getString(KEY_CUSTOM_FAST_MODEL, "").orEmpty().trim()
                .takeUnless { GeminiModelSelector.isBlockedOrLegacyModel(it) }.orEmpty(),
            selectedHighModelId = prefs.getString(KEY_CUSTOM_HIGH_MODEL, "").orEmpty().trim()
                .takeUnless { GeminiModelSelector.isBlockedOrLegacyModel(it) }.orEmpty(),
            activeVoiceName = prefs.getString(KEY_ACTIVE_VOICE_NAME, "Charon").orEmpty().ifBlank { "Charon" },
            favoriteVoices = prefs.getStringSet(KEY_FAVORITE_VOICES, emptySet()) ?: emptySet(),
            selectedOfflineVoiceId = prefs.getString(KEY_OFFLINE_VOICE_ID, "").orEmpty(),
            offlinePitch = prefs.getFloat(KEY_OFFLINE_PITCH, 1.0f).coerceIn(0.5f, 1.5f),
            offlineSpeed = prefs.getFloat(KEY_OFFLINE_SPEED, 1.0f).coerceIn(0.5f, 2.0f),
            activePresetId = prefs.getString(KEY_ACTIVE_PRESET_ID, "british_butler").orEmpty().ifBlank { "british_butler" },
            customAccent = prefs.getString(KEY_CUSTOM_ACCENT, "Neutral").orEmpty(),
            customEmotion = prefs.getString(KEY_CUSTOM_EMOTION, "Normal").orEmpty(),
            customIntensity = prefs.getString(KEY_CUSTOM_INTENSITY, "Balanced").orEmpty(),
            customFreeformPrompt = prefs.getString(KEY_CUSTOM_FREEFORM, "").orEmpty(),
            autoWhisperAtNight = prefs.getBoolean(KEY_AUTO_WHISPER, true),
            autoWhisperStartHour = prefs.getInt(KEY_AUTO_WHISPER_START, 22),
            autoWhisperEndHour = prefs.getInt(KEY_AUTO_WHISPER_END, 7),
            preWhisperPresetId = prefs.getString(KEY_PRE_WHISPER_PRESET, "").orEmpty(),
            soundPack = SoundPack.entries.firstOrNull { it.name == prefs.getString(KEY_SOUND_PACK, SoundPack.MK2_JARVIS.name) } ?: SoundPack.MK2_JARVIS,
            sfxVolume = prefs.getFloat(KEY_SFX_VOLUME, 0.85f).coerceIn(0f, 1f),
            syncOrbVisualPulses = prefs.getBoolean(KEY_SYNC_PULSES, true),
            hapticFeedbackEnabled = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true),
            whisperSfxBehavior = WhisperSfxBehavior.entries.firstOrNull { it.name == prefs.getString(KEY_WHISPER_SFX_BEHAVIOR, WhisperSfxBehavior.MUTE_ALL.name) } ?: WhisperSfxBehavior.MUTE_ALL,
            respectPhoneSilentMode = prefs.getBoolean(KEY_RESPECT_SILENT_MODE, true),
            cueToggles = decodeCueToggles(prefs.getString(KEY_CUE_TOGGLES_JSON, null)),
            customSwitchOffWords = SwitchOffWordMatcher.decodeCustomWords(
                prefs.getString(SwitchOffWordContract.KEY_CUSTOM_SWITCH_OFF_JSON, null),
            ),
            disabledDefaultSwitchOffWords = prefs.getStringSet(
                SwitchOffWordContract.KEY_DISABLED_DEFAULT_SWITCH_OFF,
                emptySet(),
            )?.toSet() ?: emptySet(),
            idleAutoOffSeconds = prefs.getInt(
                SwitchOffWordContract.KEY_IDLE_AUTO_OFF_SECONDS,
                IdleAutoOffOption.SEC_30.seconds,
            ),
            speakSwitchOffSignOff = prefs.getBoolean(SwitchOffWordContract.KEY_SPEAK_SIGN_OFF, true),
            showLowerScreenOrbInBackground = prefs.getBoolean(LiveSessionController.KEY_SHOW_ORB_BACKGROUND, true),
            keepLiveRunningWhenScreenOff = prefs.getBoolean(LiveSessionController.KEY_KEEP_LIVE_SCREEN_OFF, true),
            showLiveSubtitlePill = prefs.getBoolean(LiveSessionController.KEY_SHOW_SUBTITLE_PILL, true),
            floatingOrbSize = FloatingOrbSize.fromName(
                prefs.getString(LiveSessionController.KEY_ORB_SIZE, FloatingOrbSize.STANDARD.name),
            ),
            floatingOrbBottomMarginDp = prefs.getInt(LiveSessionController.KEY_ORB_BOTTOM_MARGIN_DP, 24).coerceIn(0, 120),
            etiquette = RespectEtiquetteEngine.loadConfig(prefs),
            autoReply = AutoReplyEngine.loadConfig(prefs),
            earbudReadout = EarbudReadoutCoordinator.loadConfig(prefs),
            usePreviousChatsAndMemory = prefs.getBoolean(KEY_USE_PREV_CHATS_MEMORY, prefs.getBoolean(KEY_EPISODIC_MEMORY_ENABLED, true)),
            autoLearnFactsFromChats = prefs.getBoolean(KEY_AUTO_LEARN_FACTS, true),
            continueLastChatOnOpen = prefs.getBoolean(KEY_CONTINUE_LAST_CHAT, true),
            crossChatMemoryEnabled = prefs.getBoolean(KEY_CROSS_CHAT_MEMORY, true),
            customMasterPrompt = prefs.getString(KEY_CUSTOM_MASTER_PROMPT, "").orEmpty(),
            applyCustomPromptEnabled = prefs.getBoolean(KEY_APPLY_CUSTOM_PROMPT, true),
            showPipelineTrace = prefs.getBoolean(KEY_SHOW_PIPELINE_TRACE, false),
            generativeHudCardsEnabled = prefs.getBoolean(KEY_GENERATIVE_HUD_CARDS, true),
            dictationStyle = DictationStyle.entries.firstOrNull {
                it.name == prefs.getString(KEY_DICTATION_STYLE, DictationStyle.CLEAN_CASUAL.name)
            } ?: DictationStyle.CLEAN_CASUAL,
            airHandMouseSmoothingAlpha = prefs.getFloat(
                KEY_AIR_MOUSE_SMOOTHING,
                AirHandMouseConfig.DEFAULT_EMA_ALPHA,
            ).coerceIn(0.10f, 0.45f),
            airHandMousePinchThreshold = prefs.getFloat(
                KEY_AIR_MOUSE_PINCH_THRESHOLD,
                AirHandMouseConfig.DEFAULT_PINCH_THRESHOLD,
            ).coerceIn(0.030f, 0.095f),
            airHandMouseExtraGesturesEnabled = prefs.getBoolean(
                KEY_AIR_MOUSE_EXTRA_GESTURES,
                true,
            ),
            airHandMousePowerOffSign = PowerOffSign.fromName(
                prefs.getString(KEY_AIR_MOUSE_POWER_OFF_SIGN, PowerOffSign.ROCK_ON.name),
            ),
            airHandMouseNoHandIdleTimeoutSec = AirHandNoHandIdleOption.fromSeconds(
                prefs.getInt(
                    KEY_AIR_MOUSE_NO_HAND_IDLE_TIMEOUT_SEC,
                    AirHandMouseConfig.DEFAULT_NO_HAND_IDLE_TIMEOUT_SEC,
                ),
            ).seconds,
            autoSkipYouTubeAdsEnabled = prefs.getBoolean(
                ScreenControlBus.PREF_AUTO_SKIP_YOUTUBE_ADS,
                false,
            ),
            continuousVoiceNavEnabled = prefs.getBoolean(
                KEY_CONTINUOUS_VOICE_NAV,
                true,
            ),
            autoWakeConfig = AutoWakeController.loadConfigFromPrefs(prefs),
            universalVisionAgentEnabled = prefs.getBoolean("universal_vision_agent_enabled", true),
            universalVisionAgentMaxSteps = prefs.getInt("universal_vision_agent_max_steps", 8).coerceIn(3, 10),
            universalVisionAgentConfirmHighRisk = prefs.getBoolean("universal_vision_agent_confirm_high_risk", true),
        )
    }

    private fun fallbackToSimulated(markMicUnavailable: Boolean) {
        stopSpeechRecognizer()
        stopAudioRecordCapture()
        active = true
        simulating = true
        speakingNow = false
        thinkingNow = false
        WakeWordBus.isActiveListeningInApp = true
        smoothedLevel = 0f
        targetLevel = 0f
        _liveAudioLevel.value = 0f
        simStartNanos = System.nanoTime()
        simWordTimerSec = 0.0
        phraseIndex = 0
        wordIndex = 0
        val shouldNotify = markMicUnavailable && !notifiedMicDenied
        if (shouldNotify) notifiedMicDenied = true

        _uiState.update {
            it.copy(
                isListening = true,
                status = VoiceEngineStatus.SIMULATED,
                micDenied = it.micDenied || markMicUnavailable,
                micNoticeEventId = if (shouldNotify) it.micNoticeEventId + 1 else it.micNoticeEventId,
                interim = "",
            )
        }
        levelLoopJob?.cancel()
        startSmoothingLoop()
    }

    private fun startSmoothingLoop() {
        levelLoopJob?.cancel()
        levelLoopJob = viewModelScope.launch {
            while (isActive && (active || thinkingNow || speakingNow)) {
                val target = when {
                    simulating -> {
                        val elapsedSec = (System.nanoTime() - simStartNanos) / 1_000_000_000.0
                        advanceSimulatedTranscript(elapsedSec)
                        synthLevel(elapsedSec)
                    }

                    speakingNow -> {
                        val nowSec = System.nanoTime() / 1_000_000_000.0
                        val ageMs = System.currentTimeMillis() - lastTtsPulseMs
                        val wordBoost = if (ageMs < 180L) 22f else 8f
                        (synthLevel(nowSec) * 0.8f + wordBoost).coerceIn(18f, 92f)
                    }

                    thinkingNow -> {
                        val nowSec = System.nanoTime() / 1_000_000_000.0
                        (18f + 14f * (0.5f + 0.5f * sin(nowSec * 6.0).toFloat()))
                    }

                    else -> targetLevel
                }

                val prev = smoothedLevel
                val factor = if (target > prev) 0.45f else 0.16f
                val next = (prev + (target - prev) * factor).coerceIn(0f, 100f)
                smoothedLevel = next
                _liveAudioLevel.value = next
                if (_uiState.value.liveState.active) {
                    LiveSessionController.updateAudioLevel(next)
                }

                val stepMs = if (_uiState.value.settings.targetFps == TargetFps.FPS_30) 32L else 16L
                delay(stepMs)
            }
        }
    }

    private fun advanceSimulatedTranscript(elapsedSec: Double) {
        if (elapsedSec - simWordTimerSec <= 0.42) return
        val phrase = SIM_PHRASES[phraseIndex % SIM_PHRASES.size]
        val words = phrase.split(' ')
        if (wordIndex >= words.size) {
            phraseIndex += 1
            wordIndex = 0
            simWordTimerSec = elapsedSec + 0.9
            appendTranscriptLine(phrase)
        } else {
            val nextWord = words[wordIndex]
            wordIndex += 1
            simWordTimerSec = elapsedSec
            _uiState.update {
                val nextInterim = if (it.interim.isEmpty()) nextWord else "${it.interim} $nextWord"
                it.copy(interim = nextInterim)
            }
        }
    }

    private fun startSpeechRecognizer(resetErrorCounter: Boolean = true) {
        if (!LiveSessionController.isMicAllowed() || !active || simulating ||
            _uiState.value.liveState.micMuted || _uiState.value.liveState.paused
        ) {
            return
        }
        stopSpeechRecognizer()
        if (resetErrorCounter) {
            consecutiveSpeechErrors = 0
        }
        val app = getApplication<Application>()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(app)
        } catch (_: Exception) {
            if (LiveSessionController.isMicAllowed() && !startAudioRecordCapture()) {
                fallbackToSimulated(markMicUnavailable = true)
            }
            return
        }
        speechRecognizer = recognizer
        lastRecognizerActivityMs = System.currentTimeMillis()
        ensureLiveVoiceWatchdog()
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                lastRecognizerActivityMs = System.currentTimeMillis()
            }

            override fun onBeginningOfSpeech() {
                lastRecognizerActivityMs = System.currentTimeMillis()
            }

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f * 100f).coerceIn(0f, 100f)
                targetLevel = normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                targetLevel = 0f
                lastRecognizerActivityMs = System.currentTimeMillis()
            }

            override fun onError(error: Int) {
                lastRecognizerActivityMs = System.currentTimeMillis()
                if (!LiveSessionController.isMicAllowed() || !active || simulating ||
                    _uiState.value.liveState.micMuted || _uiState.value.liveState.paused
                ) {
                    return
                }
                if (thinkingNow || speakingNow) {
                    return
                }
                consecutiveSpeechErrors += 1
                when {
                    LiveVoiceRecoveryPolicy.isHardUnavailableError(error) -> {
                        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || error == SpeechRecognizer.ERROR_AUDIO) {
                            fallbackToSimulated(markMicUnavailable = true)
                        } else {
                            stopSpeechRecognizer()
                            if (LiveSessionController.isMicAllowed() && !startAudioRecordCapture()) {
                                fallbackToSimulated(markMicUnavailable = true)
                            }
                        }
                    }

                    LiveVoiceRecoveryPolicy.isTransientRecoverableError(error) -> {
                        val backoffMs = LiveVoiceRecoveryPolicy.computeRestartDelayMs(error, consecutiveSpeechErrors)
                        val shouldRecreate = consecutiveSpeechErrors >= LiveVoiceRecoveryPolicy.MAX_TRANSIENT_RETRIES_BEFORE_RECREATE ||
                            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                            error == SpeechRecognizer.ERROR_CLIENT
                        if (shouldRecreate) {
                            restartJob?.cancel()
                            restartJob = viewModelScope.launch {
                                delay(backoffMs)
                                if (LiveSessionController.isMicAllowed() &&
                                    active && !simulating && !thinkingNow && !speakingNow &&
                                    !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused
                                ) {
                                    startSpeechRecognizer(resetErrorCounter = false)
                                }
                            }
                        } else {
                            scheduleRecognizerRestart(backoffMs)
                        }
                    }

                    else -> {
                        val backoffMs = LiveVoiceRecoveryPolicy.computeRestartDelayMs(error, consecutiveSpeechErrors)
                        scheduleRecognizerRestart(backoffMs)
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                lastRecognizerActivityMs = System.currentTimeMillis()
                if (!LiveSessionController.isMicAllowed()) return
                consecutiveSpeechErrors = 0
                val chunk = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (chunk.isNotEmpty() && active && !simulating) {
                    lastTurnWasVoice = true
                    lastTurnStartMs = System.currentTimeMillis()
                    handleUserUtterance(chunk)
                    // Ensure continuous hands-free mic always re-arms only if command didn't start thinking/TTS.
                    if (!thinkingNow && !speakingNow) {
                        rearmMicIfContinuous(delayMs = 220L)
                    }
                } else {
                    _uiState.update { it.copy(interim = "") }
                    rearmMicIfContinuous(delayMs = 120L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                lastRecognizerActivityMs = System.currentTimeMillis()
                if (!LiveSessionController.isMicAllowed()) return
                consecutiveSpeechErrors = 0
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty() && speakingNow && LiveVoiceRecoveryPolicy.isBargeInStopPhrase(partial)) {
                    bargeInLiveTurn()
                    return
                }
                val shown = if (partial.isNotEmpty()) previewAutoCorrect(partial).corrected else ""
                if (partial.isNotEmpty()) resetIdleAutoOffTimer()
                _uiState.update { it.copy(interim = shown) }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        try {
            if (LiveSessionController.isMicAllowed()) {
                recognizer.startListening(createRecognizerIntent())
            } else {
                stopSpeechRecognizer()
            }
        } catch (_: Exception) {
            stopSpeechRecognizer()
            if (LiveSessionController.isMicAllowed()) {
                scheduleRecognizerRestart(320L)
            }
        }
    }

    private fun rearmMicIfContinuous(delayMs: Long = 160L) {
        val wantContinuous = _uiState.value.liveState.active || _uiState.value.settings.autoListenAfterReply
        if (!wantContinuous || !LiveSessionController.isMicAllowed() || !active || simulating ||
            _uiState.value.liveState.micMuted || _uiState.value.liveState.paused
        ) {
            return
        }
        if (thinkingNow || speakingNow) return
        scheduleRecognizerRestart(delayMs)
    }

    private fun ensureLiveVoiceWatchdog() {
        if (liveVoiceWatchdogJob?.isActive == true) return
        liveVoiceWatchdogJob = viewModelScope.launch {
            while (active) {
                delay(LiveVoiceRecoveryPolicy.WATCHDOG_INTERVAL_MS)
                val now = System.currentTimeMillis()
                val live = _uiState.value.liveState
                if (LiveVoiceRecoveryPolicy.shouldForceClearStuckTurnFlags(
                        thinkingNow = thinkingNow,
                        speakingNow = speakingNow,
                        msSinceTurnStarted = now - lastTurnStartMs,
                        msSinceTtsPulse = now - lastTtsPulseMs,
                    )
                ) {
                    Log.w(TAG, "Watchdog cleared stuck turn flags (thinking=$thinkingNow, speaking=$speakingNow)")
                    thinkingNow = false
                    speakingNow = false
                }
                if (LiveVoiceRecoveryPolicy.shouldWatchdogRearm(
                        liveActive = live.active || _uiState.value.settings.autoListenAfterReply,
                        micAllowed = LiveSessionController.isMicAllowed(),
                        simulating = simulating,
                        micMuted = live.micMuted,
                        paused = live.paused,
                        thinkingNow = thinkingNow,
                        speakingNow = speakingNow,
                        isRecognizerActive = speechRecognizer != null,
                        msSinceLastActivity = now - lastRecognizerActivityMs,
                    )
                ) {
                    Log.i(TAG, "Live voice watchdog re-arming SpeechRecognizer")
                    _uiState.update {
                        it.copy(
                            isListening = true,
                            status = VoiceEngineStatus.LISTENING,
                        )
                    }
                    startSpeechRecognizer()
                }
            }
        }
    }

    private fun scheduleRecognizerRestart(delayMs: Long = 100L) {
        if (!LiveSessionController.isMicAllowed()) return
        restartJob?.cancel()
        restartJob = viewModelScope.launch {
            delay(delayMs.coerceAtLeast(60L))
            if (LiveSessionController.isMicAllowed() &&
                active && !simulating && !thinkingNow && !speakingNow &&
                !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused
            ) {
                try {
                    val rec = speechRecognizer
                    if (rec != null) {
                        rec.startListening(createRecognizerIntent())
                    } else {
                        startSpeechRecognizer()
                    }
                } catch (_: Exception) {
                    startSpeechRecognizer()
                }
            }
        }
    }

    private fun createRecognizerIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 350L)
        }
    }

    private fun stopSpeechRecognizer() {
        val rec = speechRecognizer
        speechRecognizer = null
        if (rec != null) {
            val teardown = {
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
                teardown()
            } else {
                mainHandler.post(teardown)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecordCapture(): Boolean {
        if (!LiveSessionController.isMicAllowed() || !active || simulating ||
            _uiState.value.liveState.micMuted || _uiState.value.liveState.paused
        ) {
            return false
        }
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false
        val bufferSize = max(minBuf, 2048)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (_: Exception) {
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        if (!LiveSessionController.isMicAllowed()) {
            recorder.release()
            return false
        }

        audioRecord = recorder
        return try {
            recorder.startRecording()
            audioRecordJob?.cancel()
            audioRecordJob = viewModelScope.launch(Dispatchers.IO) {
                val samples = ShortArray(512)
                while (isActive && LiveSessionController.isMicAllowed() &&
                    active && !simulating && !thinkingNow && !speakingNow &&
                    !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused
                ) {
                    val read = recorder.read(samples, 0, samples.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            val v = samples[i] / 32768.0
                            sum += v * v
                        }
                        val rms = sqrt(sum / read)
                        val level = min(100.0, rms * 340.0).toFloat()
                        withContext(Dispatchers.Main.immediate) {
                            targetLevel = level
                        }
                    }
                }
            }
            true
        } catch (_: Exception) {
            stopAudioRecordCapture()
            false
        }
    }

    private fun stopAudioRecordCapture() {
        audioRecordJob?.cancel()
        audioRecordJob = null
        val rec = audioRecord
        audioRecord = null
        rec?.let {
            try {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
            } catch (_: Exception) {
            }
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
    }

    fun refreshConnectorsState() {
        val email = runCatching {
            if (isFirebaseInitialized()) com.google.firebase.Firebase.auth.currentUser?.email.orEmpty() else ""
        }.getOrDefault("")
        val googleItems = connectorsPrefs.loadItems()
        val appItems = appConnectorsPrefs.loadItems()
        val mcpServers = mcpPrefs.loadServers()
        _uiState.update { cur ->
            cur.copy(
                connectorsSnapshot = cur.connectorsSnapshot.copy(
                    googleAccountEmail = email,
                    googleAccountSignedIn = email.isNotBlank(),
                    connectors = googleItems,
                    appConnectors = appItems,
                    mcpServers = mcpServers,
                ),
            )
        }
    }

    fun setAppConnectorEnabled(id: com.example.connectors.AppConnectorId, enabled: Boolean) {
        appConnectorsPrefs.setEnabled(id, enabled)
        refreshConnectorsState()
        val def = com.example.connectors.AppConnectorRegistry.definitionFor(id)
        setConnectorStatusMessage(
            if (enabled) "${def.name} connector enabled." else "${def.name} connector paused.",
            null,
        )
    }

    suspend fun verifyAndConnectAppToken(
        id: com.example.connectors.AppConnectorId,
        rawToken: String,
    ): Result<String> {
        val def = com.example.connectors.AppConnectorRegistry.definitionFor(id)
        val res = com.example.connectors.AppConnectorApiClient.verifyAndConnectToken(id, rawToken)
        return res.onSuccess { accountLabel ->
            appConnectorsPrefs.connectApp(
                id = id,
                accountLabel = accountLabel,
                token = rawToken.trim(),
            )
            refreshConnectorsState()
            setConnectorStatusMessage("Connected ${def.name} ($accountLabel).", null)
        }.onFailure { err ->
            setConnectorStatusMessage("", "${def.name} connection failed: ${err.message}")
        }
    }

    fun startSpotifyOAuthPkce(clientId: String, context: Context) {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isEmpty()) {
            setConnectorStatusMessage("", "Spotify Client ID is required for OAuth login.")
            return
        }
        val (verifier, challenge) = com.example.connectors.AppConnectorRegistry.generatePkcePair()
        appConnectorsPrefs.savePendingSpotifyPkce(verifier, cleanClientId)
        val authUri = com.example.connectors.AppConnectorApiClient.buildSpotifyAuthUrl(cleanClientId, challenge)
        val launchIntent = Intent(Intent.ACTION_VIEW, authUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(launchIntent)
        }.onFailure { err ->
            setConnectorStatusMessage("", "Unable to open Spotify login browser: ${err.localizedMessage}")
        }
    }

    fun completeSpotifyOAuthCallback(uri: Uri) {
        val errParam = uri.getQueryParameter("error")
        if (!errParam.isNullOrBlank()) {
            setConnectorStatusMessage("", "Spotify login cancelled or denied ($errParam).")
            return
        }
        val code = uri.getQueryParameter("code").orEmpty().trim()
        if (code.isBlank()) return
        val pending = appConnectorsPrefs.consumePendingSpotifyPkce() ?: run {
            setConnectorStatusMessage("", "Spotify OAuth session expired. Try Connect Spotify again.")
            return
        }
        val (verifier, clientId) = pending
        viewModelScope.launch {
            val res = com.example.connectors.AppConnectorApiClient.exchangeSpotifyPkceCode(
                clientId = clientId,
                code = code,
                codeVerifier = verifier,
            )
            res.onSuccess { exchanged ->
                appConnectorsPrefs.connectApp(
                    id = com.example.connectors.AppConnectorId.SPOTIFY,
                    accountLabel = exchanged.displayName,
                    token = exchanged.accessToken,
                    refreshToken = exchanged.refreshToken,
                    clientId = clientId,
                )
                refreshConnectorsState()
                setConnectorStatusMessage("Connected Spotify (${exchanged.displayName}).", null)
            }.onFailure { err ->
                setConnectorStatusMessage("", "Spotify OAuth exchange failed: ${err.message}")
            }
        }
    }

    fun connectWhatsAppBridge() {
        val installed = com.example.connectors.AppConnectorApiClient.isWhatsAppInstalled(getApplication())
        val notifOk = _uiState.value.notificationAccessEnabled
        val label = when {
            installed && notifOk -> "Ready (Device + Notif)"
            installed -> "WhatsApp App Linked"
            else -> "Notification Bridge"
        }
        appConnectorsPrefs.connectApp(
            id = com.example.connectors.AppConnectorId.WHATSAPP,
            accountLabel = label,
        )
        refreshConnectorsState()
        setConnectorStatusMessage("Connected WhatsApp ($label).", null)
    }

    fun disconnectAppConnector(id: com.example.connectors.AppConnectorId) {
        val def = com.example.connectors.AppConnectorRegistry.definitionFor(id)
        appConnectorsPrefs.disconnectApp(id)
        refreshConnectorsState()
        setConnectorStatusMessage("Disconnected ${def.name}.", null)
    }

    private fun executeAppConnectorAndReply(
        connectorId: com.example.connectors.AppConnectorId,
        operation: com.example.connectors.ConnectorOperation,
        connectorQuery: String,
        rawUtterance: String,
        aiPrompt: String,
        effectiveRouting: com.example.agent.ApiRoutingResult,
        alreadyLoggedUser: Boolean,
    ) {
        val item = _uiState.value.connectorsSnapshot.appItemFor(connectorId)
            ?: com.example.connectors.AppConnectorUiItem(
                definition = com.example.connectors.AppConnectorRegistry.definitionFor(connectorId),
            )
        val badge = "CONNECTOR · ${connectorId.badgeCode}"
        if (!alreadyLoggedUser) {
            appendTranscriptLine("You: $rawUtterance")
            recordConsoleEntry(
                kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
                text = rawUtterance,
            )
            appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = lastTurnWasVoice)
        }
        thinkingNow = true
        _uiState.update {
            it.copy(
                status = VoiceEngineStatus.THINKING,
                lastRouteBadge = badge,
            )
        }
        viewModelScope.launch {
            val outcome = com.example.connectors.AppConnectorApiClient.execute(
                context = getApplication(),
                plan = com.example.connectors.AppConnectorPlanRequest(
                    connectorId = connectorId,
                    operation = operation,
                    query = connectorQuery,
                ),
                item = item,
                store = appConnectorsPrefs,
            )
            refreshConnectorsState()
            if (!outcome.ok) {
                _uiState.update { cur ->
                    cur.copy(
                        lastRouteBadge = badge,
                        lastPipelineTrace = cur.lastPipelineTrace?.copy(
                            engineLabel = "Connector (${item.definition.name})",
                            outputSummary = outcome.userMessage,
                        ),
                    )
                }
                speakLocalReply(
                    outcome.userMessage,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
                return@launch
            }
            val deepOverride = if (effectiveRouting.thinkingDepth == com.example.agent.ThinkingDepth.DEEP) {
                QueryRoute.COMPLEX
            } else {
                null
            }
            sendQueryToAi(
                transcriptDisplay = rawUtterance,
                aiPrompt = aiPrompt,
                forceSearchGrounding = false,
                routeBadgeOverride = badge,
                extraContextNote = "${item.definition.name} Connector Live Data:\n${outcome.groundedContext}",
                skipUserLog = true,
                routeTierOverride = deepOverride,
                thinkingLevelOverride = effectiveRouting.thinkingDepth.thinkingLevelName,
            )
        }
    }

    fun setConnectorEnabled(id: com.example.connectors.GoogleConnectorId, enabled: Boolean) {
        connectorsPrefs.setEnabled(id, enabled)
        refreshConnectorsState()
        val def = com.example.connectors.GoogleConnectorRegistry.definitionFor(id)
        setConnectorStatusMessage(
            if (enabled) "${def.name} connector enabled." else "${def.name} connector turned off.",
            null,
        )
    }

    fun markConnectorsAuthorized(ids: List<com.example.connectors.GoogleConnectorId>) {
        connectorsPrefs.markAuthorizedAll(ids, true)
        refreshConnectorsState()
    }

    fun setConnectorStatusMessage(status: String, error: String? = null) {
        _uiState.update { cur ->
            cur.copy(
                connectorsSnapshot = cur.connectorsSnapshot.copy(
                    statusMessage = status,
                    errorMessage = error,
                ),
            )
        }
    }

    suspend fun revokeAllConnectors(activity: android.app.Activity?) {
        val email = _uiState.value.connectorsSnapshot.googleAccountEmail
        if (activity != null && email.isNotBlank()) {
            val res = com.example.connectors.GoogleWorkspaceOAuthManager.revokeAllWorkspaceAccess(activity, email)
            res.onFailure { err ->
                setConnectorStatusMessage("", err.message ?: "Failed to revoke Google Workspace permissions.")
                return
            }
        }
        connectorsPrefs.clearAllAuthorizations()
        refreshConnectorsState()
        setConnectorStatusMessage("Revoked Google Workspace connector permissions.", null)
    }

    private fun executeGoogleConnectorAndReply(
        connectorId: com.example.connectors.GoogleConnectorId,
        operation: com.example.connectors.ConnectorOperation,
        connectorQuery: String,
        rawUtterance: String,
        aiPrompt: String,
        effectiveRouting: com.example.agent.ApiRoutingResult,
        alreadyLoggedUser: Boolean,
    ) {
        val item = _uiState.value.connectorsSnapshot.itemFor(connectorId)
            ?: com.example.connectors.GoogleConnectorUiItem(
                definition = com.example.connectors.GoogleConnectorRegistry.definitionFor(connectorId),
                enabled = true,
                oauthAuthorized = false,
            )
        val badge = "CONNECTOR · ${connectorId.badgeCode}"
        if (!alreadyLoggedUser) {
            appendTranscriptLine("You: $rawUtterance")
            recordConsoleEntry(
                kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
                text = rawUtterance,
            )
            appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = lastTurnWasVoice)
        }
        thinkingNow = true
        _uiState.update {
            it.copy(
                status = VoiceEngineStatus.THINKING,
                lastRouteBadge = badge,
            )
        }
        viewModelScope.launch {
            val outcome = com.example.connectors.GoogleConnectorExecutor.execute(
                context = getApplication(),
                plan = com.example.connectors.ConnectorPlanRequest(
                    connectorId = connectorId,
                    operation = operation,
                    query = connectorQuery,
                ),
                connectorItem = item,
                prefsStore = connectorsPrefs,
            )
            refreshConnectorsState()
            if (!outcome.ok) {
                _uiState.update { cur ->
                    cur.copy(
                        lastRouteBadge = badge,
                        lastPipelineTrace = cur.lastPipelineTrace?.copy(
                            engineLabel = "Connector (${item.definition.name})",
                            outputSummary = outcome.userMessage,
                        ),
                    )
                }
                speakLocalReply(
                    outcome.userMessage,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
                return@launch
            }
            if (operation == com.example.connectors.ConnectorOperation.SEND) {
                _uiState.update { cur ->
                    cur.copy(
                        lastRouteBadge = badge,
                        lastPipelineTrace = cur.lastPipelineTrace?.copy(
                            engineLabel = "Connector (${item.definition.name})",
                            outputSummary = outcome.groundedContext,
                        ),
                    )
                }
                speakLocalReply(
                    outcome.groundedContext,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
                return@launch
            }
            val deepOverride = if (effectiveRouting.thinkingDepth == com.example.agent.ThinkingDepth.DEEP) {
                QueryRoute.COMPLEX
            } else {
                null
            }
            sendQueryToAi(
                transcriptDisplay = rawUtterance,
                aiPrompt = aiPrompt,
                forceSearchGrounding = false,
                routeBadgeOverride = badge,
                extraContextNote = "Google ${item.definition.name} Connector Live Data:\n${outcome.groundedContext}",
                skipUserLog = true,
                routeTierOverride = deepOverride,
                thinkingLevelOverride = effectiveRouting.thinkingDepth.thinkingLevelName,
            )
        }
    }

    suspend fun addAndTestMcpServer(
        name: String,
        endpointUrl: String,
        authHeaderName: String,
        authToken: String,
    ): Result<com.example.connectors.McpServerConfig> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            val err = IllegalArgumentException("Server name is required.")
            setConnectorStatusMessage("", err.message)
            return Result.failure(err)
        }
        val draft = com.example.connectors.McpServerConfig(
            name = cleanName,
            endpointUrl = endpointUrl.trim(),
            enabled = true,
            authHeaderName = authHeaderName.trim().ifBlank { "Authorization" },
            hasAuthToken = authToken.trim().isNotEmpty(),
        )
        val res = com.example.connectors.McpClientEngine.initializeAndDiscoverTools(
            config = draft,
            authToken = authToken.trim(),
        )
        return res.onSuccess { discovered ->
            mcpPrefs.upsertServer(discovered, authToken.trim())
            refreshConnectorsState()
            setConnectorStatusMessage(
                "Connected MCP \"${discovered.name}\" (${discovered.tools.size} tool${if (discovered.tools.size == 1) "" else "s"}).",
                null,
            )
        }.onFailure { err ->
            setConnectorStatusMessage("", "MCP setup failed: ${err.message}")
        }
    }

    suspend fun testMcpServer(serverId: String): Result<com.example.connectors.McpServerConfig> {
        val existing = mcpPrefs.loadServers().firstOrNull { it.id == serverId }
            ?: return Result.failure(IllegalArgumentException("MCP server not found."))
        val token = mcpPrefs.getAuthToken(existing.id)
        val res = com.example.connectors.McpClientEngine.initializeAndDiscoverTools(existing, token)
        return res.onSuccess { discovered ->
            mcpPrefs.upsertServer(discovered)
            refreshConnectorsState()
            setConnectorStatusMessage(
                "Refreshed MCP \"${discovered.name}\" (${discovered.tools.size} tool(s)).",
                null,
            )
        }.onFailure { err ->
            val withError = existing.copy(
                lastError = err.message ?: "Connection failed",
                lastCheckedMillis = System.currentTimeMillis(),
            )
            mcpPrefs.upsertServer(withError)
            refreshConnectorsState()
            setConnectorStatusMessage("", "MCP refresh failed (${existing.name}): ${err.message}")
        }
    }

    fun toggleMcpServer(serverId: String, enabled: Boolean) {
        val existing = mcpPrefs.loadServers().firstOrNull { it.id == serverId }
        mcpPrefs.setEnabled(serverId, enabled)
        refreshConnectorsState()
        val label = existing?.name ?: "MCP server"
        setConnectorStatusMessage(
            if (enabled) "MCP \"$label\" enabled." else "MCP \"$label\" paused.",
            null,
        )
    }

    fun removeMcpServer(serverId: String) {
        val existing = mcpPrefs.loadServers().firstOrNull { it.id == serverId }
        mcpPrefs.removeServer(serverId)
        refreshConnectorsState()
        setConnectorStatusMessage("Removed MCP \"${existing?.name ?: serverId}\".", null)
    }

    private fun executeMcpConnectorAndReply(
        connectorQuery: String,
        rawUtterance: String,
        aiPrompt: String,
        effectiveRouting: com.example.agent.ApiRoutingResult,
        alreadyLoggedUser: Boolean,
    ) {
        val servers = _uiState.value.connectorsSnapshot.mcpServers
        val match = com.example.connectors.McpPreferenceStore.findMentionedServer(connectorQuery, servers)
            ?: com.example.connectors.McpPreferenceStore.findMentionedServer(rawUtterance, servers)
            ?: servers.firstOrNull { it.isActiveForAi }?.let { srv ->
                srv to com.example.connectors.McpPreferenceStore.bestToolInServer(connectorQuery, srv)
            }
        val badge = "CONNECTOR · MCP"
        if (!alreadyLoggedUser) {
            appendTranscriptLine("You: $rawUtterance")
            recordConsoleEntry(
                kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
                text = rawUtterance,
            )
            appendLiveMessage(sender = LiveMessageSender.USER, text = rawUtterance, viaVoice = lastTurnWasVoice)
        }
        val server = match?.first
        val tool = match?.second
        if (server == null) {
            speakLocalReply(
                "No Custom MCP Plug server is connected yet. Add one under Connectors > MCP Plugs.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        if (!server.enabled) {
            speakLocalReply(
                "MCP server ${server.name} is paused. Enable it in Connectors first.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }
        if (tool == null) {
            speakLocalReply(
                "MCP server ${server.name} has no discovered tools yet. Tap Retest in Connectors.",
                resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
            )
            return
        }

        thinkingNow = true
        _uiState.update {
            it.copy(
                status = VoiceEngineStatus.THINKING,
                lastRouteBadge = "MCP · ${server.name.take(12).uppercase(java.util.Locale.US)}",
            )
        }
        viewModelScope.launch {
            val token = mcpPrefs.getAuthToken(server.id)
            val mcpRes = com.example.connectors.McpClientEngine.callTool(
                config = server,
                authToken = token,
                tool = tool,
                userPrompt = connectorQuery.ifBlank { rawUtterance },
            )
            if (!mcpRes.ok) {
                val errMsg = mcpRes.errorMessage ?: "MCP tool ${tool.name} failed."
                _uiState.update { cur ->
                    cur.copy(
                        lastRouteBadge = badge,
                        lastPipelineTrace = cur.lastPipelineTrace?.copy(
                            engineLabel = "MCP (${server.name} · ${tool.name})",
                            outputSummary = errMsg,
                        ),
                    )
                }
                speakLocalReply(
                    errMsg,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply,
                )
                return@launch
            }
            val deepOverride = if (effectiveRouting.thinkingDepth == com.example.agent.ThinkingDepth.DEEP) {
                QueryRoute.COMPLEX
            } else {
                null
            }
            sendQueryToAi(
                transcriptDisplay = rawUtterance,
                aiPrompt = aiPrompt,
                forceSearchGrounding = false,
                routeBadgeOverride = "MCP · ${server.name.take(12).uppercase(java.util.Locale.US)}",
                extraContextNote = "Custom MCP Plug Live Output (${server.name} -> ${tool.name}):\n${mcpRes.outputText}",
                skipUserLog = true,
                routeTierOverride = deepOverride,
                thinkingLevelOverride = effectiveRouting.thinkingDepth.thinkingLevelName,
            )
        }
    }

    override fun onCleared() {
        LiveSessionController.onForceStopMicRequested = null
        ambientContextReceiver?.let { r ->
            runCatching { getApplication<Application>().unregisterReceiver(r) }
        }
        ambientContextReceiver = null
        ZioAppFunctionRegistry.unregisterHost(appFunctionHost)
        LiveSessionController.detachHostBridge(liveHostBridge)
        liveInterpreterEngine.release()
        earbudReadoutJob?.cancel()
        audioOutputMonitor.release()
        cloudObserverJob?.cancel()
        cloudProfileSyncJob?.cancel()
        activeMacroRunner?.abort()
        activeMacroJob?.cancel()
        macroBannerClearJob?.cancel()
        proactiveSchedulerJob?.cancel()
        motionDriver.release()
        stop()
        handoffServer.stop()
        networkMonitor.release()
        neuralTts.shutdown()
        ttsEngine.shutdown()
        super.onCleared()
    }

    companion object {
        private const val KEY_TARGET_FPS = "target_fps"
        private const val KEY_HIGH_DETAIL = "high_detail_orb"
        private const val KEY_SHOW_WAVEFORM = "show_waveform_home"
        private const val KEY_SHOW_TELEMETRY = "show_telemetry_home"
        private const val KEY_SHOW_TRANSCRIPT = "show_transcript_home"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_NEURAL_VOICE_ENABLED = "tts_neural_voice_enabled"
        private const val KEY_AUTO_LISTEN = "auto_listen_after_reply"
        private const val KEY_SPEECH_RATE = "tts_speech_rate"
        private const val KEY_VOICE_STYLE = "tts_voice_style"
        private const val KEY_LOW_LATENCY_LIVE = "live_low_latency_mode"
        private const val KEY_PRO_MODE_ENABLED = "ai_pro_mode_enabled"
        private const val KEY_VOICE_LOCK_ENABLED = "voice_lock_enabled"
        private const val KEY_INTRUSION_BRIEFING = "intrusion_briefing_enabled"
        private const val KEY_APP_LAUNCHER = "skill_app_launcher"
        private const val KEY_ALARMS_TIMERS = "skill_alarms_timers"
        private const val KEY_MEDIA_CONTROLS = "skill_media_controls"
        private const val KEY_DAILY_BRIEFING = "skill_daily_briefing"
        private const val KEY_VISION_ENABLED = "skill_vision_enabled"
        private const val KEY_ROUTINES_ENABLED = "skill_routines_enabled"
        private const val KEY_WEATHER_ENABLED = "skill_weather_enabled"
        private const val KEY_PROACTIVE_CONTEXT = "proactive_context_enabled"
        private const val KEY_COMMUTE_DESTINATION = "proactive_commute_destination"
        private const val KEY_NOTIF_READER_ENABLED = "skill_notif_reader_enabled"
        private const val KEY_BUSY_MODE = "notif_busy_mode_enabled"
        private const val KEY_BUSY_CONTEXT = "notif_busy_context"
        private const val KEY_URGENT_KEYWORDS = "notif_urgent_keywords"
        private const val KEY_MANUAL_OFFLINE = "system_manual_offline_mode"
        private const val KEY_HEAVY_REASONING_RELAY = "handoff_heavy_reasoning_relay"
        private const val KEY_AUTO_DOCK_ON_CHARGE = "display_auto_dock_on_charge"
        private const val KEY_ORB_THEME = "appearance_orb_theme"
        private const val KEY_AUTO_LOCKDOWN_ALERT = "appearance_auto_lockdown_alert"
        private const val KEY_SOUND_FX_ENABLED = "audio_sound_fx_enabled"
        private const val KEY_ACTIVE_VOICE_NAME = "voice_active_voice_name"
        private const val KEY_FAVORITE_VOICES = "voice_favorite_voices_set"
        private const val KEY_OFFLINE_VOICE_ID = "voice_offline_voice_id"
        private const val KEY_OFFLINE_PITCH = "voice_offline_pitch"
        private const val KEY_OFFLINE_SPEED = "voice_offline_speed"
        private const val KEY_ACTIVE_PRESET_ID = "voice_active_preset_id"
        private const val KEY_CUSTOM_ACCENT = "voice_custom_accent"
        private const val KEY_CUSTOM_EMOTION = "voice_custom_emotion"
        private const val KEY_CUSTOM_INTENSITY = "voice_custom_intensity"
        private const val KEY_CUSTOM_FREEFORM = "voice_custom_freeform"
        private const val KEY_AUTO_WHISPER = "voice_auto_whisper_at_night"
        private const val KEY_AUTO_WHISPER_START = "voice_auto_whisper_start_hour"
        private const val KEY_AUTO_WHISPER_END = "voice_auto_whisper_end_hour"
        private const val KEY_PRE_WHISPER_PRESET = "voice_pre_whisper_preset_id"
        private const val KEY_SOUND_PACK = "audio_sound_pack"
        private const val KEY_SFX_VOLUME = "audio_sfx_volume"
        private const val KEY_SYNC_PULSES = "audio_sync_visual_pulses"
        private const val KEY_HAPTIC_FEEDBACK = "audio_haptic_feedback_enabled"
        private const val KEY_WHISPER_SFX_BEHAVIOR = "audio_whisper_sfx_behavior"
        private const val KEY_RESPECT_SILENT_MODE = "audio_respect_phone_silent_mode"
        private const val KEY_CUE_TOGGLES_JSON = "audio_cue_toggles_json"
        private const val KEY_EXTENDED_GEMINI_VOICES_JSON = "voice_extended_gemini_voices_json"
        private const val KEY_SMART_CLIPBOARD = "skill_smart_clipboard"
        private const val KEY_DESK_DOCK_DIM = "display_desk_dock_dim"
        private const val KEY_USER_NAME = "persona_user_name"
        private const val KEY_USER_CITY = "persona_user_city"
        private const val KEY_ASSISTANT_TONE = "persona_tone"
        private const val KEY_EPISODIC_MEMORY_ENABLED = "persona_episodic_memory_enabled"
        private const val KEY_USE_PREV_CHATS_MEMORY = "memory_use_previous_chats"
        private const val KEY_AUTO_LEARN_FACTS = "memory_auto_learn_facts"
        private const val KEY_CONTINUE_LAST_CHAT = "memory_continue_last_chat"
        private const val KEY_CROSS_CHAT_MEMORY = "memory_cross_chat_enabled"
        private const val KEY_CUSTOM_MASTER_PROMPT = "pipeline_custom_master_prompt"
        private const val KEY_APPLY_CUSTOM_PROMPT = "pipeline_apply_custom_prompt"
        private const val KEY_SHOW_PIPELINE_TRACE = "pipeline_show_pipeline_trace"
        private const val KEY_GENERATIVE_HUD_CARDS = "ui_generative_hud_cards_enabled"
        private const val KEY_DICTATION_STYLE = "voice_dictation_style"
        private const val KEY_AUTO_CORRECT_VOICE = "voice_auto_correct_enabled"
        private const val KEY_CUSTOM_WORD_FIXES = "voice_custom_word_fixes_json"
        private const val KEY_MOTION_FLIP_STANDBY = "motion_flip_standby"
        private const val KEY_MOTION_SHAKE_WAKE = "motion_shake_wake"
        private const val KEY_MOTION_UPRIGHT_DOCK = "motion_upright_dock"
        private const val KEY_MOTION_SENSITIVITY = "motion_sensitivity"
        private const val KEY_AIR_MOUSE_SMOOTHING = "air_hand_mouse_smoothing_alpha"
        private const val KEY_AIR_MOUSE_PINCH_THRESHOLD = "air_hand_mouse_pinch_threshold"
        private const val KEY_AIR_MOUSE_EXTRA_GESTURES = "air_hand_mouse_extra_gestures"
        private const val KEY_AIR_MOUSE_POWER_OFF_SIGN = "air_hand_mouse_power_off_sign"
        private const val KEY_AIR_MOUSE_NO_HAND_IDLE_TIMEOUT_SEC = "air_hand_mouse_no_hand_idle_timeout_sec"
        private const val KEY_CONTINUOUS_VOICE_NAV = "a11y_continuous_voice_nav_enabled"
        private const val CONTINUOUS_NAV_FOLLOW_UP_MS = 6_000L
        private const val KEY_CALLS_MESSAGES = "skill_calls_messages_enabled"
        private const val KEY_ALLOW_LOCK_SCREEN = "security_allow_on_lock_screen"
        private const val KEY_ALLOW_LOCK_SCREEN_COMMS = "security_allow_calls_messages_on_lock_screen"
        private const val KEY_SMART_HOME_ENABLED = "skill_smart_home_enabled"
        private const val KEY_RELATIONSHIPS_JSON = "persona_relationships_json"
        private const val KEY_SCREEN_CONTROL_ENABLED = "screen_control_enabled"
        private const val KEY_CONFIRM_BEFORE_SENDING = "screen_confirm_before_sending"
        private const val KEY_SHOW_TAP_HIGHLIGHT = "screen_show_tap_highlight"
        private const val KEY_SCROLL_SPEED_DISTANCE = "screen_scroll_speed_distance"
        private const val KEY_AUTO_HIDE_BADGES = "screen_auto_hide_badges"
        private const val KEY_WA_MACRO_ENABLED = "macro_whatsapp_enabled"
        private const val KEY_YT_MACRO_ENABLED = "macro_youtube_enabled"
        private const val KEY_GENERIC_SEARCH_MACRO_ENABLED = "macro_generic_search_enabled"
        private const val KEY_MACRO_TIMEOUT_PRESET = "macro_step_timeout_preset"
        private const val KEY_CUSTOM_MACROS_JSON = "macro_custom_app_macros_json"
        private const val KEY_API_ENGINE_MODE = "ai_api_engine_mode"
        private const val KEY_CUSTOM_FAST_MODEL = "ai_custom_fast_model"
        private const val KEY_CUSTOM_HIGH_MODEL = "ai_custom_high_model"
        private const val KEY_AVAILABLE_GEMINI_MODELS_JSON = "ai_available_gemini_models_json"
        private const val KEY_MODELS_LAST_REFRESHED = "ai_models_last_refreshed"
        private const val KEY_CLOUD_LAST_SYNC = "cloud_last_synced_millis"
        private const val KEY_SHOPPING_LIST = "jarvis_shopping_list"
        private const val KEY_SAVED_NOTES = "jarvis_memory_notes"
        private const val KEY_TASKS_JSON = "jarvis_tasks_json"
        private const val KEY_ROUTINES_JSON = "jarvis_routines_json"
        private const val NOTE_DELIM = "\u001E"
        private const val MAX_NOTES = 25
        private const val MAX_TASKS = 60
        private const val MAX_TRANSCRIPT = 1400
        private const val MAX_HISTORY_MESSAGES = 24
        private const val MAX_LIVE_HISTORY_MESSAGES = 48
        private const val MAX_LIVE_MESSAGES_UI = 80
        private const val MAX_ROLLING_SUMMARY_CHARS = 900

        private val SIM_PHRASES = listOf(
            "System diagnostics complete. All channels nominal.",
            "Voice interface calibrated and ready, sir.",
            "Core temperature stable. Output at ninety eight percent.",
            "Processing your next command.",
            "Audio spectrum analysis running in real time.",
        )

        private fun capTranscript(text: String): String {
            return if (text.length > MAX_TRANSCRIPT) text.takeLast(MAX_TRANSCRIPT) else text
        }

        private fun synthLevel(t: Double): Float {
            val phrase = max(0.0, sin(t * 0.42) * 0.7 + sin(t * 0.19 + 1.3) * 0.3)
            val envelope = phrase.pow(1.3)
            val syllable = abs(sin(t * 10.7)) * (0.55 + 0.45 * abs(sin(t * 2.9)))
            val shimmer = 0.8 + 0.2 * sin(t * 23.3) * sin(t * 11.7)
            return min(100.0, envelope * syllable * shimmer * 120.0 + 4.0 * envelope).toFloat()
        }

        private fun encodeCueToggles(map: Map<HudSoundCue, Boolean>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k.name, v) }
            return obj.toString()
        }

        private fun decodeCueToggles(raw: String?): Map<HudSoundCue, Boolean> {
            val base = defaultHudCueToggles().toMutableMap()
            if (raw.isNullOrBlank()) return base
            return try {
                val obj = JSONObject(raw)
                HudSoundCue.entries.forEach { cue ->
                    if (obj.has(cue.name)) {
                        base[cue] = obj.optBoolean(cue.name, true)
                    }
                }
                base
            } catch (_: Exception) {
                base
            }
        }

        private fun encodeExtendedVoices(voices: List<ExtendedGeminiVoice>): String {
            val arr = JSONArray()
            voices.forEach { v ->
                arr.put(
                    JSONObject()
                        .put("name", v.name)
                        .put("gender", v.gender)
                        .put("accent", v.accent)
                        .put("pitch", v.pitch)
                        .put("languageCode", v.languageCode),
                )
            }
            return arr.toString()
        }

        private fun decodeExtendedVoices(raw: String?): List<ExtendedGeminiVoice> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name", "").trim()
                        if (name.isEmpty()) continue
                        add(
                            ExtendedGeminiVoice(
                                name = name,
                                gender = obj.optString("gender", "neutral"),
                                accent = obj.optString("accent", "standard"),
                                pitch = obj.optString("pitch", "balanced"),
                                languageCode = obj.optString("languageCode", "en-US"),
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
