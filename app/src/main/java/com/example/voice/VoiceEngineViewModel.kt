package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationExecutor
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.ScrollDistance
import com.example.admin.DeviceAdminEvents
import com.example.admin.EncryptionState
import com.example.admin.JarvisDeviceAdminManager
import com.example.admin.LocalDeviceCommand
import com.example.admin.LockComplexityLevel
import com.example.admin.VoiceDeviceCommandHandler
import androidx.compose.ui.graphics.toArgb
import com.example.live.JarvisTask
import com.example.live.JarvisTasksCodec
import com.example.live.LiveChatMessage
import com.example.live.LiveIntegrations
import com.example.live.LiveMediaAttachment
import com.example.live.LiveMediaResolver
import com.example.live.LiveMessageSender
import com.example.live.LiveVisualCard
import com.example.live.MediaKind
import com.example.live.ScreenShareBus
import com.example.live.ScreenShareForegroundService
import com.example.live.VoiceStylePreset
import com.example.macro.AppMacroRequest
import com.example.macro.CustomAppMacro
import com.example.macro.CustomAppMacrosCodec
import com.example.macro.MacroStep
import com.example.macro.MacroStepTimeoutPreset
import com.example.macro.MacroStepType
import com.example.macro.ServiceMacroAccessibilityDriver
import com.example.macro.VoiceMacroRunner
import com.example.system.ActiveTimerSnapshot
import com.example.system.CommunicationsManager
import com.example.system.CommunicationsSafety
import com.example.system.ConsoleArchiveCodec
import com.example.system.ConsoleArchiveStore
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.system.DesktopHandoffServer
import com.example.system.EverydayDeviceActions
import com.example.system.HandoffHudSnapshot
import com.example.system.HandoffSnapshotCodec
import com.example.system.JarvisDeviceCapabilities
import com.example.system.JarvisRoutine
import com.example.system.JarvisRoutinesCodec
import com.example.system.JarvisSoundCue
import com.example.system.JarvisSoundFx
import com.example.system.JarvisWidgetProvider
import com.example.system.MotionGestureConfig
import com.example.system.MotionGestureEvent
import com.example.system.MotionGestureSensorDriver
import com.example.system.NetworkConnectivityMonitor
import com.example.system.NotificationContextFilter
import com.example.system.NotificationFeedStore
import com.example.system.OfflineFallbackResponder
import com.example.system.PendingMessageDraft
import com.example.system.PhoneTypeFilter
import com.example.system.ProactiveCommuteHelper
import com.example.system.ProactiveContextSnapshot
import com.example.system.ProactiveContextStore
import com.example.system.RelationshipCodec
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

class VoiceEngineViewModel(application: Application) : AndroidViewModel(application) {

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
    private val apiKeyStore = EncryptedApiKeyStore(application)
    private val initialHasCustomKey = apiKeyStore.hasKey()
    private val initialMaskedKey = if (initialHasCustomKey) apiKeyStore.getMaskedPreview() else ""
    private val assistantRepo = JarvisAssistantRepository(
        customApiKeyProvider = { apiKeyStore.loadKey() },
        engineModeProvider = { _uiState.value.settings.apiEngineMode },
    )
    private var apiKeyTestJob: Job? = null
    private val adminManager = JarvisDeviceAdminManager(application)
    private val capabilities = JarvisDeviceCapabilities(application)
    private val comms = CommunicationsManager(application)
    private val networkMonitor = NetworkConnectivityMonitor(application)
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
    private var stepBannerClearJob: Job? = null
    private val macroDriver by lazy { ServiceMacroAccessibilityDriver(getApplication(), capabilities) }
    private var activeMacroRunner: VoiceMacroRunner? = null
    private var activeMacroJob: Job? = null
    private var macroBannerClearJob: Job? = null

    private val _uiState = MutableStateFlow(
        VoiceUiState(
            status = if (initialSettings.wakeWordEnabled) VoiceEngineStatus.WAKE_STANDBY else VoiceEngineStatus.IDLE,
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
            indexedAppCount = capabilities.getIndexedAppCount(),
            consoleBranches = initialConsoleBranches,
            motionSensorsAvailable = motionDriver.sensorsAvailable,
            accessibilityServiceEnabled = ScreenControlBus.isServiceEnabledInSystem(application),
            hasCustomApiKey = initialHasCustomKey,
            maskedApiKeyPreview = initialMaskedKey,
            apiKeyTestStatus = if (initialHasCustomKey) ApiKeyTestStatus.ReadyUntested else ApiKeyTestStatus.Unset,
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

    private var speechRecognizer: SpeechRecognizer? = null
    private var audioRecord: AudioRecord? = null
    private var levelLoopJob: Job? = null
    private var restartJob: Job? = null
    private var aiTurnJob: Job? = null
    private var proactiveSchedulerJob: Job? = null
    private var cloudObserverJob: Job? = null
    private var cloudProfileSyncJob: Job? = null
    private val cloudRepo: ZioCloudRepository? by lazy {
        if (isFirebaseInitialized()) ZioCloudRepository(getApplication()) else null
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

    private var autoResumeAfterSpeech = true
    private var smoothedLevel = 0f
    private var simStartNanos = 0L
    private var simWordTimerSec = 0.0
    private var phraseIndex = 0
    private var wordIndex = 0
    private var notifiedMicDenied = false
    private var consecutiveSpeechErrors = 0

    init {
        ttsEngine.setSpeechRate(initialSettings.speechRate)
        ttsEngine.setVoiceStyle(initialSettings.voiceStyle)
        neuralTts.setSpeechRate(initialSettings.speechRate)
        neuralTts.setVoiceStyle(initialSettings.voiceStyle)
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
                _uiState.update { it.copy(notifications = list) }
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
        if (initialSettings.wakeWordEnabled && hasRecordAudioPermission()) {
            try {
                WakeWordService.startOrRefresh(application)
            } catch (_: Exception) {
                // Will start once foregrounded or permission granted.
            }
        }
        val savedLastSync = prefs.getLong(KEY_CLOUD_LAST_SYNC, 0L)
        if (savedLastSync > 0L) {
            _uiState.update { it.copy(cloudLastSyncedMillis = savedLastSync) }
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
                } else if (_uiState.value.savedNotes.isNotEmpty() ||
                    _uiState.value.tasks.isNotEmpty() ||
                    _uiState.value.routines.isNotEmpty() ||
                    _uiState.value.settings.userName.isNotBlank()
                ) {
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
        neuralTts.setVoiceStyle(p.voiceStyle)
        _uiState.update { current ->
            current.copy(
                settings = current.settings.copy(
                    userName = p.userName,
                    userCity = p.userCity,
                    assistantTone = p.assistantTone,
                    wakePhrase = p.wakePhrase,
                    voiceStyle = p.voiceStyle,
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
        JarvisSoundFx.play(JarvisSoundCue.LOCK, _uiState.value.settings.soundFxEnabled)
        val locked = adminManager.lockDeviceNow()
        refreshSecuritySnapshot()
        return locked
    }

    fun getBatteryReport(): Pair<Int, Boolean> = adminManager.getBatteryReport()

    fun openDeskDock() {
        _navigateDeskDockEvents.tryEmit(Unit)
    }

    fun previewSoundCue(cue: JarvisSoundCue) {
        JarvisSoundFx.play(cue, enabled = true)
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
        prefs.edit().putString(KEY_VOICE_STYLE, preset.name).apply()
        ttsEngine.setVoiceStyle(preset)
        neuralTts.setVoiceStyle(preset)
        _uiState.update { it.copy(settings = it.settings.copy(voiceStyle = preset)) }
        scheduleCloudProfileSync()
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
                aiError = null,
            )
        }
        return true
    }

    fun clearGeminiApiKey() {
        apiKeyTestJob?.cancel()
        apiKeyStore.clearKey()
        _uiState.update {
            it.copy(
                hasCustomApiKey = false,
                maskedApiKeyPreview = "",
                apiKeyTestStatus = ApiKeyTestStatus.Unset,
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
        _uiState.update { it.copy(apiKeyTestStatus = ApiKeyTestStatus.Testing) }
        apiKeyTestJob = viewModelScope.launch {
            val result = GeminiDirectRestClient.verifyApiKey(candidate)
            _uiState.update { it.copy(apiKeyTestStatus = result) }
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
                status = if (_uiState.value.settings.wakeWordEnabled) VoiceEngineStatus.WAKE_STANDBY else VoiceEngineStatus.IDLE,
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
        prefs.edit().putBoolean(KEY_EPISODIC_MEMORY_ENABLED, enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(episodicMemoryEnabled = enabled)) }
    }

    fun addManualEpisodicMemory(rawFact: String, category: EpisodicCategory = EpisodicCategory.FACT): Boolean {
        val clean = rawFact.trim().take(180)
        if (clean.isEmpty()) return false
        val tokens = EpisodicMemoryEngine.tokenize(clean)
        val created = EpisodicMemory(
            id = java.util.UUID.randomUUID().toString(),
            fact = clean,
            category = category,
            keywords = tokens.ifEmpty { listOf(clean.lowercase(Locale.US)) },
            createdAtMillis = System.currentTimeMillis(),
            importance = 3,
        )
        val updated = EpisodicMemoryEngine.mergeNewMemories(_uiState.value.episodicMemories, listOf(created))
        episodicStore.save(updated)
        _uiState.update { it.copy(episodicMemories = updated) }
        syncCloudAsync { it.upsertEpisodicMemory(created) }
        return true
    }

    fun deleteEpisodicMemory(memoryId: String) {
        val updated = _uiState.value.episodicMemories.filterNot { it.id == memoryId }
        episodicStore.save(updated)
        _uiState.update { it.copy(episodicMemories = updated) }
        syncCloudAsync { it.deleteEpisodicMemory(memoryId) }
    }

    fun clearEpisodicMemories() {
        episodicStore.clear()
        _uiState.update { it.copy(episodicMemories = emptyList()) }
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

    fun buildDefaultAssistantSettingsIntent(): Intent {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = getApplication<Application>().getSystemService(Context.ROLE_SERVICE) as? android.app.role.RoleManager
                if (roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) {
                    roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT)
                } else {
                    Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                }
            } else {
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            }
        } catch (_: Exception) {
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        }
    }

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
        _uiState.update { it.copy(contactsPermissionGranted = comms.hasContactsPermission()) }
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
                        lastFailedPrompt = null,
                    )
                }
                appendTranscriptLine("Z.I.O: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = "SCREEN",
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

    fun addRoutine(title: String, triggerPhrase: String, actions: List<RoutineAction>): JarvisRoutine? {
        val cleanTitle = title.trim().take(60)
        val cleanTrigger = triggerPhrase.trim().take(60)
        if (cleanTitle.isEmpty() || cleanTrigger.isEmpty() || actions.isEmpty()) return null
        val created = JarvisRoutine(
            id = "routine_${System.currentTimeMillis()}",
            title = cleanTitle,
            triggerPhrase = cleanTrigger,
            actions = actions.take(8),
            enabled = true,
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
        return true
    }

    fun removeMemoryNote(index: Int) {
        val current = _uiState.value.savedNotes
        if (index !in current.indices) return
        val updated = current.toMutableList().apply { removeAt(index) }
        saveNotes(updated)
        _uiState.update { it.copy(savedNotes = updated) }
    }

    fun clearMemoryNotes() {
        saveNotes(emptyList())
        _uiState.update { it.copy(savedNotes = emptyList()) }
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
            prepareNewConsoleBranch()
            pausedWakeWordForLive = current.settings.wakeWordEnabled && hasRecordAudioPermission()
            if (pausedWakeWordForLive) {
                try {
                    WakeWordService.pauseForActiveListening(app)
                } catch (_: Exception) {
                    // Service may not be active.
                }
                pausedList.add("Wake Word")
            }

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
        JarvisSoundFx.play(JarvisSoundCue.WAKE, _uiState.value.settings.soundFxEnabled)

        if (!_uiState.value.liveState.micMuted && hasRecordAudioPermission()) {
            startListeningWithPermissionGranted()
        }
    }

    fun exitLiveMode() {
        val app = getApplication<Application>()
        stop()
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

        if (shouldRestoreWake) {
            try {
                WakeWordService.resumeStandby(app)
            } catch (_: Exception) {
                // Ignored.
            }
        }
        if (shouldRestoreHandoff) {
            startDesktopHandoff()
        }
    }

    fun toggleLiveMicMute() {
        val nextMuted = !_uiState.value.liveState.micMuted
        _uiState.update { it.copy(liveState = it.liveState.copy(micMuted = nextMuted)) }
        if (nextMuted) {
            restartJob?.cancel()
            stopSpeechRecognizer()
            stopAudioRecordCapture()
            if (!speakingNow && !thinkingNow) {
                active = false
                targetLevel = 0f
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
            aiTurnJob?.cancel()
            aiTurnJob = null
            restartJob?.cancel()
            stopAllVoiceOutput()
            stopSpeechRecognizer()
            stopAudioRecordCapture()
            speakingNow = false
            thinkingNow = false
            active = false
            targetLevel = 0f
            _liveAudioLevel.value = 0f
            _uiState.update { it.copy(isListening = false, status = VoiceEngineStatus.IDLE, interim = "") }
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
                        lastFailedPrompt = null,
                    )
                }
                conversationHistory.add(content("user") { text("[Analyzed an image] $prompt") })
                conversationHistory.add(content("model") { text(reply) })
                while (conversationHistory.size > MAX_HISTORY_MESSAGES) {
                    conversationHistory.removeAt(0)
                }
                val cleanReply = SpeechTextChunker.cleanForSpeech(reply)
                appendTranscriptLine("Z.I.O: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = if (result.route == QueryRoute.COMPLEX) "DEEP" else "FAST",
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
        prefs.edit().putBoolean(WakeWordContract.KEY_WAKE_ENABLED, enabled).apply()
        _uiState.update { current ->
            val nextStatus = if (!current.isSessionActive) {
                if (enabled) VoiceEngineStatus.WAKE_STANDBY else VoiceEngineStatus.IDLE
            } else {
                current.status
            }
            current.copy(
                status = nextStatus,
                settings = current.settings.copy(wakeWordEnabled = enabled),
            )
        }
        val app = getApplication<Application>()
        if (enabled) {
            if (hasRecordAudioPermission()) {
                try {
                    WakeWordService.startOrRefresh(app)
                } catch (_: Exception) {
                    // Ignored when unable to start in restricted context.
                }
            }
        } else {
            try {
                WakeWordService.stopService(app)
            } catch (_: Exception) {
                // Already stopped.
            }
        }
    }

    fun setWakePhrase(rawPhrase: String): Boolean {
        val sanitized = WakeWordMatcher.sanitizePhraseInput(rawPhrase)
        if (sanitized.isEmpty()) return false
        prefs.edit().putString(WakeWordContract.KEY_WAKE_PHRASE, sanitized).apply()
        _uiState.update { it.copy(settings = it.settings.copy(wakePhrase = sanitized)) }
        scheduleCloudProfileSync()
        JarvisWidgetProvider.refreshAllWidgets(getApplication())
        if (_uiState.value.settings.wakeWordEnabled && hasRecordAudioPermission()) {
            try {
                WakeWordService.startOrRefresh(getApplication())
            } catch (_: Exception) {
                // Service will read latest prefs on next start.
            }
        }
        return true
    }

    fun resetWakePhraseToDefault() {
        setWakePhrase(WakeWordContract.DEFAULT_WAKE_PHRASE)
    }

    fun onWakeWordTriggered(followUpQuery: String = "") {
        _navigateHomeEvents.tryEmit(Unit)
        refreshSecuritySnapshot()

        val trimmedQuery = followUpQuery.trim()
        if (trimmedQuery.isNotEmpty() && !WakeWordMatcher.isExitCommand(trimmedQuery)) {
            if (active) stop()
            submitTextQuery(trimmedQuery)
            return
        }

        val snap = _uiState.value.securitySnapshot
        if (snap.pendingIntrusionAlert && _uiState.value.settings.intrusionBriefingEnabled && snap.failedUnlockCount > 0) {
            JarvisSoundFx.play(JarvisSoundCue.ALERT, _uiState.value.settings.soundFxEnabled)
            adminManager.acknowledgeIntrusionAlert()
            refreshSecuritySnapshot()
            val alertText = "Security notice: ${snap.failedUnlockCount} failed unlock " +
                if (snap.failedUnlockCount == 1) "attempt was recorded." else "attempts were recorded."
            recordConsoleEntry(ConsoleEntryKind.SYSTEM, alertText)
            speakLocalReply(alertText, resumeListeningAfter = true)
            return
        }

        JarvisSoundFx.play(JarvisSoundCue.WAKE, _uiState.value.settings.soundFxEnabled)
        recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Wake word triggered")

        if (active && !simulating && !thinkingNow && !speakingNow) return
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
        if (_uiState.value.settings.wakeWordEnabled) {
            try {
                WakeWordService.pauseForActiveListening(app)
            } catch (_: Exception) {
                // Service not running yet.
            }
        }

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
        if (_uiState.value.settings.wakeWordEnabled) {
            try {
                WakeWordService.pauseForActiveListening(getApplication())
            } catch (_: Exception) {
                // Ignored.
            }
        }
        startSmoothingLoop()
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
        active = false
        simulating = false
        speakingNow = false
        thinkingNow = false
        lockAfterSpeech = false
        autoResumeAfterSpeech = false
        WakeWordBus.isActiveListeningInApp = false

        aiTurnJob?.cancel()
        aiTurnJob = null
        levelLoopJob?.cancel()
        levelLoopJob = null
        restartJob?.cancel()
        restartJob = null

        stopAllVoiceOutput()
        stopSpeechRecognizer()
        stopAudioRecordCapture()

        targetLevel = 0f
        smoothedLevel = 0f
        _liveAudioLevel.value = 0f
        val wakeEnabled = _uiState.value.settings.wakeWordEnabled
        _uiState.update {
            it.copy(
                isListening = false,
                status = if (wakeEnabled) VoiceEngineStatus.WAKE_STANDBY else VoiceEngineStatus.IDLE,
                interim = "",
            )
        }
        if (wakeEnabled && hasRecordAudioPermission()) {
            try {
                WakeWordService.resumeStandby(getApplication())
            } catch (_: Exception) {
                // Ignored.
            }
        }
    }

    fun clearTranscript() {
        conversationHistory.clear()
        rollingSummary.setLength(0)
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
                liveState = it.liveState.copy(rollingSummaryActive = false, turnCount = 0),
            )
        }
    }

    private fun currentRuntimeContext(queryForRecall: String = ""): AssistantRuntimeContext {
        val state = _uiState.value
        val recalled = if (state.settings.episodicMemoryEnabled) {
            EpisodicMemoryEngine.retrieveRelevant(
                query = queryForRecall,
                memories = state.episodicMemories,
                limit = 4,
            ).map { "[${it.category.label}] ${it.fact}" }
        } else {
            emptyList()
        }
        return AssistantRuntimeContext(
            userName = state.settings.userName,
            userCity = state.settings.userCity,
            tone = state.settings.assistantTone,
            savedNotes = state.savedNotes,
            recalledMemories = recalled,
            lowLatencyMode = state.liveState.active && state.settings.lowLatencyLiveMode,
            proModeEnabled = state.settings.proModeEnabled,
            rollingSummary = rollingSummary.toString(),
        )
    }

    private fun captureEpisodicFromTurn(userText: String, replyText: String) {
        if (!_uiState.value.settings.episodicMemoryEnabled) return
        val current = _uiState.value.episodicMemories
        val extracted = EpisodicMemoryEngine.extractFromTurn(
            userText = userText,
            replyText = replyText,
            existing = current,
        )
        if (extracted.isNotEmpty()) {
            val merged = EpisodicMemoryEngine.mergeNewMemories(current, extracted)
            episodicStore.save(merged)
            _uiState.update { it.copy(episodicMemories = merged) }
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

        val inputKind = if (isVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT
        if (WakeWordMatcher.isExitCommand(cleaned)) {
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            if (_uiState.value.settings.ttsEnabled && _uiState.value.ttsSupported) {
                speakClosingPhraseAndStop()
            } else {
                stop()
            }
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

        if (_uiState.value.settings.routinesEnabled) {
            val matchedRoutine = JarvisRoutinesCodec.findMatchingRoutine(cleaned, _uiState.value.routines)
            if (matchedRoutine != null) {
                appendTranscriptLine("You: $cleaned")
                recordConsoleEntry(inputKind, cleaned)
                executeRoutine(matchedRoutine)
                return
            }
            if (_uiState.value.settings.screenControlEnabled) {
                val customMacro = CustomAppMacrosCodec.findMatchingMacro(cleaned, _uiState.value.settings.customAppMacros)
                if (customMacro != null) {
                    appendTranscriptLine("You: $cleaned")
                    recordConsoleEntry(inputKind, cleaned)
                    if (_uiState.value.liveState.active) {
                        appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
                    }
                    executeAppMacro(customMacro)
                    return
                }
            }
        }

        if (pendingSendConfirmAction != null) {
            val confirmNorm = cleaned.lowercase(Locale.US).replace(Regex("""[^\w\s']"""), "").trim()
            when (confirmNorm) {
                "yes", "confirm", "send", "send it", "go ahead", "do it", "ok", "okay", "proceed" -> {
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

        val sNow = _uiState.value.settings
        val localCmd = VoiceDeviceCommandHandler.parse(
            rawUtterance = cleaned,
            whatsappMacroEnabled = sNow.whatsappMacroEnabled,
            youtubeMacroEnabled = sNow.youtubeMacroEnabled,
            genericSearchMacroEnabled = sNow.genericAppSearchMacroEnabled,
        )
        if (localCmd != null && isSkillEnabledForCommand(localCmd)) {
            appendTranscriptLine("You: $cleaned")
            recordConsoleEntry(inputKind, cleaned)
            if (_uiState.value.liveState.active) {
                appendLiveMessage(sender = LiveMessageSender.USER, text = cleaned, viaVoice = lastTurnWasVoice)
            }
            executeLocalDeviceCommand(localCmd)
            return
        }

        sendQueryToAi(transcriptDisplay = cleaned, aiPrompt = cleaned)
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
        appendLiveMessage(sender = LiveMessageSender.USER, text = displayText, viaVoice = viaVoice, card = userCard)
        val streamingId = appendLiveMessage(sender = LiveMessageSender.JARVIS, text = "", isStreaming = true)
        activeLiveStreamingMsgId = streamingId

        val hasMultimodal = attachedBitmap != null || (fileBytes != null && !fileMimeType.isNullOrBlank())
        val decision = SmartPromptRouter.route(
            rawPrompt = aiPrompt,
            proModeEnabled = _uiState.value.settings.proModeEnabled,
            hasMultimodal = hasMultimodal,
        )

        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.THINKING,
                activeQueryRoute = decision.route,
                lastGroundingSources = emptyList(),
                lastFailedPrompt = aiPrompt,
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
                val result = assistantRepo.streamLiveTurn(
                    prompt = aiPrompt,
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
                val reply = result.text

                thinkingNow = false
                finalizeStreamingLiveMessage(streamingId, SpeechTextChunker.cleanForSpeech(reply))
                activeLiveStreamingMsgId = null
                if (reply.isBlank()) {
                    if (useTts) completeVoiceStream()
                    handleAiFailure("No response received from Z.I.O.", aiPrompt)
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        activeQueryRoute = result.route,
                        lastGroundingSources = result.sources,
                        lastFailedPrompt = null,
                    )
                }
                appendHistoryWithRetention(displayText, reply)
                val cleanReply = SpeechTextChunker.cleanForSpeech(reply)
                appendTranscriptLine("Z.I.O: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = if (result.route == QueryRoute.COMPLEX) "DEEP" else "FAST",
                    modelName = result.modelName,
                    sourcesCount = result.sources.size,
                    isLiveSession = true,
                )
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)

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

    private fun sendQueryToAi(transcriptDisplay: String, aiPrompt: String) {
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
            )
            appendTranscriptLine("You: $transcriptDisplay")
            recordConsoleEntry(
                kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
                text = transcriptDisplay,
            )
            speakLocalReply(offlineReply, resumeListeningAfter = s.settings.autoListenAfterReply)
            return
        }
        if (!checkEngineReadyOrReportError(aiPrompt)) return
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

        if (_uiState.value.settings.wakeWordEnabled) {
            try {
                WakeWordService.pauseForActiveListening(getApplication())
            } catch (_: Exception) {
                // Ignored.
            }
        }

        appendTranscriptLine("You: $transcriptDisplay")
        recordConsoleEntry(
            kind = if (lastTurnWasVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT,
            text = transcriptDisplay,
        )
        val inLive = _uiState.value.liveState.active
        val liveStreamingId = if (inLive) {
            appendLiveMessage(sender = LiveMessageSender.USER, text = transcriptDisplay, viaVoice = lastTurnWasVoice)
            appendLiveMessage(sender = LiveMessageSender.JARVIS, text = "", isStreaming = true).also {
                activeLiveStreamingMsgId = it
            }
        } else {
            null
        }
        val decision = SmartPromptRouter.route(
            rawPrompt = aiPrompt,
            proModeEnabled = _uiState.value.settings.proModeEnabled,
        )
        _uiState.update {
            it.copy(
                isListening = false,
                status = VoiceEngineStatus.THINKING,
                activeQueryRoute = decision.route,
                lastGroundingSources = emptyList(),
                lastFailedPrompt = aiPrompt,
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

                val result = relayedResult ?: assistantRepo.streamReply(
                    userMessage = aiPrompt,
                    history = conversationHistory.toList(),
                    context = currentRuntimeContext(aiPrompt),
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
                val reply = result.text

                thinkingNow = false
                if (liveStreamingId != null) {
                    finalizeStreamingLiveMessage(liveStreamingId, SpeechTextChunker.cleanForSpeech(reply))
                    activeLiveStreamingMsgId = null
                }
                if (reply.isBlank()) {
                    if (useTts) completeVoiceStream()
                    handleAiFailure("No response received from Z.I.O.", aiPrompt)
                    return@launch
                }

                val mentionedNumber = CommunicationsSafety.extractPhoneFromContext(reply)
                _uiState.update {
                    it.copy(
                        activeQueryRoute = result.route,
                        lastGroundingSources = result.sources,
                        lastFailedPrompt = null,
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
                appendTranscriptLine("Z.I.O: $cleanReply")
                recordConsoleEntry(
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = cleanReply,
                    routeLabel = when {
                        relayedResult != null -> "LAN-RELAY"
                        result.route == QueryRoute.COMPLEX -> "DEEP"
                        else -> "FAST"
                    },
                    modelName = result.modelName,
                    sourcesCount = result.sources.size,
                )
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)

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
            is LocalDeviceCommand.SetVolumePercent,
            LocalDeviceCommand.MediaPlayPause,
            LocalDeviceCommand.MediaNext,
            LocalDeviceCommand.MediaPrevious,
            -> s.mediaControlsEnabled
            LocalDeviceCommand.MorningBriefing -> s.dailyBriefingEnabled
            is LocalDeviceCommand.CheckWeather -> s.weatherEnabled
            LocalDeviceCommand.ReadNotifications, LocalDeviceCommand.ClearNotifications -> s.notificationReaderEnabled
            LocalDeviceCommand.ExplainClipboard,
            is LocalDeviceCommand.TranslateClipboard,
            LocalDeviceCommand.SaveClipboardToNotes,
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
            is LocalDeviceCommand.ScreenAutomation -> s.screenControlEnabled
            is LocalDeviceCommand.RunAppMacro -> s.screenControlEnabled
            else -> true
        }
    }

    private fun executeLocalDeviceCommand(command: LocalDeviceCommand) {
        refreshSecuritySnapshot()
        val autoResume = _uiState.value.settings.autoListenAfterReply
        when (command) {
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
                    JarvisSoundFx.play(JarvisSoundCue.LOCK, _uiState.value.settings.soundFxEnabled)
                    lockAfterSpeech = true
                    speakLocalReply("Locking your device now.", resumeListeningAfter = false)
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
                    "Intrusion watch requires Z.I.O Device Admin to be enabled in Settings."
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
                val launched = capabilities.findAndLaunchApp(command.appQuery)
                val msg = launched.fold(
                    onSuccess = { appLabel -> "Opening $appLabel." },
                    onFailure = { "I could not find an installed app matching ${command.appQuery}." },
                )
                speakLocalReply(msg, resumeListeningAfter = false)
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
                speakLocalReply("Media volume muted.", resumeListeningAfter = autoResume)
            }

            is LocalDeviceCommand.SetVolumePercent -> {
                val pct = capabilities.setMediaVolumePercent(command.percent)
                speakLocalReply("Media volume set to $pct percent.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.MediaPlayPause -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                speakLocalReply("Toggling media playback.", resumeListeningAfter = false)
            }

            LocalDeviceCommand.MediaNext -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                speakLocalReply("Skipping to next track.", resumeListeningAfter = false)
            }

            LocalDeviceCommand.MediaPrevious -> {
                capabilities.dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                speakLocalReply("Returning to previous track.", resumeListeningAfter = false)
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
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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
                val notes = _uiState.value.savedNotes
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
                clearMemoryNotes()
                speakLocalReply("All personal memory notes have been cleared.", resumeListeningAfter = autoResume)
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

            LocalDeviceCommand.OpenDeskDock -> {
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
                openDeskDock()
                speakLocalReply("Entering Desk Dock nightstand mode.", resumeListeningAfter = false)
            }

            is LocalDeviceCommand.EnableBusyMode -> {
                setBusyModeEnabled(true)
                val ctx = command.context?.trim().orEmpty()
                if (ctx.isNotEmpty()) setBusyContext(ctx)
                val activeCtx = ctx.ifEmpty { _uiState.value.settings.busyContext }
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
                val reply = if (activeCtx.isNotBlank()) {
                    "Busy focus filter enabled for $activeCtx. Non-urgent alerts will be silenced in summaries."
                } else {
                    "Busy focus filter enabled. Non-urgent alerts will be silenced in summaries."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.DisableBusyMode -> {
                setBusyModeEnabled(false)
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
                speakLocalReply("Busy focus filter disabled. All notifications will be included in catch-up summaries.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.EnableOfflineMode -> {
                setManualOfflineMode(true)
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
                speakLocalReply("Offline fallback mode enabled. Core device commands remain active locally.", resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.DisableOfflineMode -> {
                setManualOfflineMode(false)
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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
                    JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
                    "Desktop handoff server is live. Open Desktop Handoff in Settings to copy the companion link for port ${info.port}."
                } else {
                    "Unable to start the desktop handoff server: ${info.error ?: "port unavailable"}."
                }
                speakLocalReply(reply, resumeListeningAfter = autoResume)
            }

            LocalDeviceCommand.StopDesktopHandoff -> {
                stopDesktopHandoff()
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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
                    JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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
                    JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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
                    "For safety, Z.I.O cannot place emergency calls. Please use your device's regular Phone app directly.",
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
                handleSendMessageCommand(command.recipient, command.body, command.appHint)
            }

            is LocalDeviceCommand.DraftAndSendMessage -> {
                handleDraftAndSendMessageCommand(command.recipient, command.instruction, command.appHint)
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
                    JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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
                JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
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

            is LocalDeviceCommand.AskAboutScreen -> {
                requestScreenAwarenessAnalysis(command.instruction)
            }

            is LocalDeviceCommand.ScreenAutomation -> {
                executeScreenAutomation(command.action)
            }

            is LocalDeviceCommand.RunAppMacro -> {
                executeAppMacro(command.request)
            }
        }
    }

    private fun executeAppMacro(request: AppMacroRequest) {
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
        val plan = VoiceMacroRunner.buildPlan(
            request = request,
            confirmBeforeSending = settings.confirmBeforeSending,
        )
        _uiState.update {
            it.copy(
                macroRunning = true,
                macroProgressBanner = "${plan.prefixTag}: STARTING",
                pendingSendConfirmationPrompt = null,
            )
        }

        activeMacroJob = viewModelScope.launch {
            try {
                val outcome = runner.run(
                    plan = plan,
                    stepTimeoutMs = settings.macroStepTimeout.timeoutMs,
                    showHighlight = settings.showTapHighlight,
                    scrollDistance = settings.scrollSpeedDistance,
                    onProgressBanner = { banner ->
                        _uiState.update { it.copy(macroProgressBanner = banner) }
                    },
                    onRequestConfirmation = { prompt ->
                        _uiState.update { it.copy(pendingSendConfirmationPrompt = prompt) }
                        speakLocalReply(prompt, resumeListeningAfter = true)
                    },
                )
                activeMacroRunner = null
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
                    JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
                }
                speakLocalReply(
                    outcome.spokenMessage,
                    resumeListeningAfter = _uiState.value.settings.autoListenAfterReply && !outcome.aborted,
                )
            } catch (e: CancellationException) {
                activeMacroRunner = null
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

    private fun executeScreenAutomation(action: ScreenAutomationCommand) {
        val autoResume = _uiState.value.settings.autoListenAfterReply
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
            val ok = comms.dialVoicemail()
            speakLocalReply(
                if (ok) "Dialing your voicemail." else "No compatible phone dialer app was found.",
                resumeListeningAfter = false,
            )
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
                "For safety, Z.I.O cannot place emergency calls. Please use your device's regular Phone app directly.",
                resumeListeningAfter = false,
            )
            return
        }
        val directNumber = CommunicationsSafety.extractPhoneNumberOrNull(resolved)
        if (directNumber != null) {
            val ok = comms.dialNumber(directNumber)
            speakLocalReply(
                if (ok) "Opening dialer for $directNumber." else "Unable to open your Phone dialer.",
                resumeListeningAfter = false,
            )
            return
        }
        if (!comms.hasContactsPermission()) {
            _uiState.update { it.copy(requestContactsPermEventId = it.requestContactsPermEventId + 1) }
            speakLocalReply(
                "Grant Contacts access on the prompt so I can look up $resolved.",
                resumeListeningAfter = false,
            )
            return
        }
        val match = comms.lookupContact(resolved, typeFilter)
        if (match != null) {
            val ok = comms.dialNumber(match.phoneNumber)
            _uiState.update { it.copy(lastMentionedPlaceOrNumber = match.phoneNumber) }
            speakLocalReply(
                if (ok) "Calling ${match.displayName} (${match.typeLabel})." else "Unable to open Phone dialer.",
                resumeListeningAfter = false,
            )
        } else {
            speakLocalReply(
                "I could not find a saved contact matching $resolved. Try giving their phone number or add a relationship label in Persona & Memory.",
                resumeListeningAfter = state.settings.autoListenAfterReply,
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
            val ok = comms.dialNumber(candidateNumber)
            speakLocalReply(
                if (ok) "Calling $candidateNumber." else "Unable to open Phone dialer.",
                resumeListeningAfter = false,
            )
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
                val decision = SmartPromptRouter.route(prompt, proModeEnabled = false)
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
            JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
            speakLocalReply("Saved your clipboard to memory notes.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
        } else {
            speakLocalReply("Unable to save clipboard content to memory.", resumeListeningAfter = _uiState.value.settings.autoListenAfterReply)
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
            }
        }
        if (shouldLock) {
            lockAfterSpeech = true
            JarvisSoundFx.play(JarvisSoundCue.LOCK, _uiState.value.settings.soundFxEnabled)
        } else {
            JarvisSoundFx.play(JarvisSoundCue.CONFIRM, _uiState.value.settings.soundFxEnabled)
        }
        val summary = "Routine ${routine.title} executed. " + reports.joinToString(" ")
        val resume = _uiState.value.settings.autoListenAfterReply && !shouldLock && !openedExternal
        speakLocalReply(summary, resumeListeningAfter = resume)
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
        return "Good day, $name. It is $time on $day.$weatherStr$commuteStr$batteryStr$securityStr$notesStr All Z.I.O systems are online."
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
        appendTranscriptLine("Z.I.O: $replyText")
        recordConsoleEntry(
            kind = ConsoleEntryKind.JARVIS_REPLY,
            text = replyText,
            routeLabel = "LOCAL",
        )
        if (_uiState.value.liveState.active && !skipLiveAppend) {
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
        if (!active) return

        if (shouldAutoResumeMic()) {
            restartJob?.cancel()
            restartJob = viewModelScope.launch {
                delay(60L)
                if (active && !simulating && !thinkingNow && !speakingNow && !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused) {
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
        val resumeListening = shouldAutoResumeMic() &&
            (_uiState.value.liveState.active || _uiState.value.settings.autoListenAfterReply)

        if (resumeListening) {
            restartJob?.cancel()
            restartJob = viewModelScope.launch {
                delay(50L)
                if (active && !simulating && !thinkingNow && !speakingNow && !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused) {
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
            active = false
            WakeWordBus.isActiveListeningInApp = false
            targetLevel = 0f
            _uiState.update {
                it.copy(
                    isListening = false,
                    status = if (it.liveState.active) VoiceEngineStatus.IDLE else standbyOrIdleStatus(),
                )
            }
            if (!_uiState.value.liveState.active && _uiState.value.settings.wakeWordEnabled && hasRecordAudioPermission()) {
                try {
                    WakeWordService.resumeStandby(getApplication())
                } catch (_: Exception) {
                    // Ignored.
                }
            }
        }
    }

    private fun handleAiFailure(message: String, failedPrompt: String? = null) {
        thinkingNow = false
        speakingNow = false
        lockAfterSpeech = false
        active = false
        WakeWordBus.isActiveListeningInApp = false
        stopAllVoiceOutput()
        targetLevel = 0f
        _uiState.update {
            it.copy(
                isListening = false,
                status = if (it.liveState.active) VoiceEngineStatus.IDLE else standbyOrIdleStatus(),
                aiError = message,
                lastFailedPrompt = failedPrompt ?: it.lastFailedPrompt,
            )
        }
        recordConsoleEntry(ConsoleEntryKind.SYSTEM, "Error: $message")
        if (!_uiState.value.liveState.active && _uiState.value.settings.wakeWordEnabled && hasRecordAudioPermission()) {
            try {
                WakeWordService.resumeStandby(getApplication())
            } catch (_: Exception) {
                // Ignored.
            }
        }
    }

    private fun standbyOrIdleStatus(): VoiceEngineStatus {
        return if (_uiState.value.settings.wakeWordEnabled) {
            VoiceEngineStatus.WAKE_STANDBY
        } else {
            VoiceEngineStatus.IDLE
        }
    }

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

    private fun finalizeStreamingLiveMessage(messageId: String, finalText: String) {
        _uiState.update { current ->
            current.copy(
                liveMessages = current.liveMessages.map { msg ->
                    if (msg.id == messageId) msg.copy(text = finalText, isStreaming = false) else msg
                },
            )
        }
    }

    private fun appendHistoryWithRetention(userPrompt: String, modelReply: String) {
        conversationHistory.add(content("user") { text(userPrompt) })
        conversationHistory.add(content("model") { text(modelReply) })
        val cap = if (_uiState.value.liveState.active) MAX_LIVE_HISTORY_MESSAGES else MAX_HISTORY_MESSAGES
        while (conversationHistory.size > cap) {
            val evicted = conversationHistory.removeAt(0)
            val snippet = evicted.parts
                .filterIsInstance<com.google.firebase.ai.type.TextPart>()
                .joinToString(" ") { it.text }
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(100)
            if (snippet.isNotEmpty()) {
                if (rollingSummary.isNotEmpty()) rollingSummary.append(" | ")
                rollingSummary.append(snippet)
                if (rollingSummary.length > MAX_ROLLING_SUMMARY_CHARS) {
                    val keepFrom = rollingSummary.length - MAX_ROLLING_SUMMARY_CHARS
                    rollingSummary.delete(0, keepFrom)
                }
            }
        }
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
        var savedBranches: List<ConsoleBranch> = emptyList()
        _uiState.update { current ->
            val next = ConsoleArchiveCodec.deleteBranch(current.consoleBranches, branchId)
            savedBranches = next
            current.copy(
                consoleBranches = next,
                activeConsoleBranchId = if (current.activeConsoleBranchId == branchId) null else current.activeConsoleBranchId,
            )
        }
        consoleStore.save(savedBranches)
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
        consoleStore.save(savedBranches)
    }

    fun clearConsoleArchive() {
        _uiState.update {
            it.copy(
                consoleBranches = emptyList(),
                activeConsoleBranchId = null,
            )
        }
        consoleStore.save(emptyList())
    }

    fun shareConsoleBranch(context: Context, branch: ConsoleBranch) {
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
            wakeWordEnabled = prefs.getBoolean(WakeWordContract.KEY_WAKE_ENABLED, false),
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
            whatsappMacroEnabled = prefs.getBoolean(KEY_WA_MACRO_ENABLED, true),
            youtubeMacroEnabled = prefs.getBoolean(KEY_YT_MACRO_ENABLED, true),
            genericAppSearchMacroEnabled = prefs.getBoolean(KEY_GENERIC_SEARCH_MACRO_ENABLED, true),
            macroStepTimeout = macroTimeout,
            customAppMacros = CustomAppMacrosCodec.decodeJson(prefs.getString(KEY_CUSTOM_MACROS_JSON, null)),
            apiEngineMode = apiEngineMode,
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

    private fun startSpeechRecognizer() {
        stopSpeechRecognizer()
        consecutiveSpeechErrors = 0
        val app = getApplication<Application>()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(app)
        } catch (_: Exception) {
            if (!startAudioRecordCapture()) {
                fallbackToSimulated(markMicUnavailable = true)
            }
            return
        }
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f * 100f).coerceIn(0f, 100f)
                targetLevel = normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                targetLevel = 0f
            }

            override fun onError(error: Int) {
                if (!active || simulating || thinkingNow || speakingNow) return
                consecutiveSpeechErrors += 1
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    SpeechRecognizer.ERROR_AUDIO,
                    -> {
                        fallbackToSimulated(markMicUnavailable = true)
                    }

                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER,
                    SpeechRecognizer.ERROR_CLIENT,
                    11, // ERROR_SERVER_DISCONNECTED
                    12, // ERROR_LANGUAGE_NOT_SUPPORTED
                    13, // ERROR_LANGUAGE_UNAVAILABLE
                    14, // ERROR_CANNOT_CHECK_SUPPORT
                    -> {
                        stopSpeechRecognizer()
                        if (!startAudioRecordCapture()) {
                            fallbackToSimulated(markMicUnavailable = true)
                        }
                    }

                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        restartJob?.cancel()
                        restartJob = viewModelScope.launch {
                            delay(150L)
                            if (active && !simulating && !thinkingNow && !speakingNow) startSpeechRecognizer()
                        }
                    }

                    else -> {
                        if (consecutiveSpeechErrors >= 5) {
                            stopSpeechRecognizer()
                            if (!startAudioRecordCapture()) {
                                fallbackToSimulated(markMicUnavailable = true)
                            }
                        } else {
                            scheduleRecognizerRestart()
                        }
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                consecutiveSpeechErrors = 0
                val chunk = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (chunk.isNotEmpty() && active && !simulating) {
                    lastTurnWasVoice = true
                    handleUserUtterance(chunk)
                } else {
                    _uiState.update { it.copy(interim = "") }
                    if (active && !simulating && !thinkingNow && !speakingNow && !_uiState.value.liveState.micMuted && !_uiState.value.liveState.paused) {
                        scheduleRecognizerRestart()
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                consecutiveSpeechErrors = 0
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                val shown = if (partial.isNotEmpty()) previewAutoCorrect(partial).corrected else ""
                _uiState.update { it.copy(interim = shown) }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        try {
            recognizer.startListening(createRecognizerIntent())
        } catch (_: Exception) {
            stopSpeechRecognizer()
            if (!startAudioRecordCapture()) {
                fallbackToSimulated(markMicUnavailable = true)
            }
        }
    }

    private fun scheduleRecognizerRestart() {
        restartJob?.cancel()
        restartJob = viewModelScope.launch {
            delay(100L)
            if (active && !simulating && !thinkingNow && !speakingNow) {
                try {
                    speechRecognizer?.startListening(createRecognizerIntent())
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
        speechRecognizer?.let { rec ->
            try {
                rec.cancel()
                rec.destroy()
            } catch (_: Exception) {
                // Already torn down.
            }
        }
        speechRecognizer = null
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecordCapture(): Boolean {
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

        audioRecord = recorder
        return try {
            recorder.startRecording()
            viewModelScope.launch(Dispatchers.IO) {
                val samples = ShortArray(512)
                while (isActive && active && !simulating && !thinkingNow && !speakingNow) {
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
        audioRecord?.let { rec ->
            try {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            } catch (_: Exception) {
                // Already released.
            }
        }
        audioRecord = null
    }

    override fun onCleared() {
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
        private const val KEY_SMART_CLIPBOARD = "skill_smart_clipboard"
        private const val KEY_DESK_DOCK_DIM = "display_desk_dock_dim"
        private const val KEY_USER_NAME = "persona_user_name"
        private const val KEY_USER_CITY = "persona_user_city"
        private const val KEY_ASSISTANT_TONE = "persona_tone"
        private const val KEY_EPISODIC_MEMORY_ENABLED = "persona_episodic_memory_enabled"
        private const val KEY_AUTO_CORRECT_VOICE = "voice_auto_correct_enabled"
        private const val KEY_CUSTOM_WORD_FIXES = "voice_custom_word_fixes_json"
        private const val KEY_MOTION_FLIP_STANDBY = "motion_flip_standby"
        private const val KEY_MOTION_SHAKE_WAKE = "motion_shake_wake"
        private const val KEY_MOTION_UPRIGHT_DOCK = "motion_upright_dock"
        private const val KEY_MOTION_SENSITIVITY = "motion_sensitivity"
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
    }
}
