package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.admin.BiometricCommandGuard
import com.example.firebase.OwnerFeatureAccess
import com.example.firebase.configureAppCheck
import com.example.live.LiveVoiceForegroundService
import com.example.system.JarvisQuickTileService
import com.example.system.JarvisWidgetProvider
import com.example.system.NfcContextTriggerEngine
import com.example.system.ZioControlDeckWidgetProvider
import com.example.system.ZioNfcDispatchActivity
import com.example.hub.VyomHubViewModel
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.DeskDockScreen
import com.example.ui.screens.DocumentStudyBuddyScreen
import com.example.ui.screens.FocusStudyGuardScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.screens.LiveInterpreterScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.screens.VyomHubScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.AssistSettingsHelper
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VyomHubBridge
import com.example.voice.WakeWordContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.dualstorage.LocalRoomStorageRepository
import com.example.dualstorage.StorageChoiceScreen
import com.example.dualstorage.StorageMode
import com.example.dualstorage.StorageRepositoryProvider
import com.example.dualstorage.UserConfigStore
import com.example.dualstorage.UserFirebaseConfig
import com.example.dualstorage.UserFirebaseSetupScreen
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.VoidBlack
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var pendingWakeQuery by mutableStateOf<String?>(null)
    private var pendingRunBriefing by mutableStateOf(false)
    private var pendingAssistTrigger by mutableStateOf(false)
    private var pendingOpenLiveMode by mutableStateOf(false)
    private var pendingStartDictation by mutableStateOf(false)
    private var pendingNfcUri by mutableStateOf<String?>(null)
    private var pendingNfcTagForWrite by mutableStateOf<Tag?>(null)
    private var pendingSharedText by mutableStateOf<String?>(null)
    private var pendingSharedStreamUri by mutableStateOf<Uri?>(null)
    private var pendingSharedSubject by mutableStateOf<String?>(null)
    private var pendingSpotifyCallbackUri by mutableStateOf<Uri?>(null)
    private var pendingOpenLauncherSettings by mutableStateOf(false)
    private var pendingOpenStudyGuard by mutableStateOf(false)
    private var pendingOpenChatSpace by mutableStateOf(false)
    private var pendingOpenMainApp by mutableStateOf(false)
    private var launchedFromAssist by mutableStateOf(false)

    override fun onStart() {
        super.onStart()
        com.example.accessibility.VyomForegroundTracker.setForeground(true)
    }

    override fun onStop() {
        com.example.accessibility.VyomForegroundTracker.setForeground(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.firebase.FirebaseInitializer.ensureInitialized(this)
        // Configure App Check with launch intent before any UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        captureLaunchIntent(intent)

        setContent {
            val firebaseReady = remember {
                com.example.firebase.FirebaseInitializer.ensureInitialized(this@MainActivity) &&
                    FirebaseApp.getApps(this@MainActivity).isNotEmpty()
            }
            val scope = rememberCoroutineScope()
            val configStore = remember(applicationContext) { UserConfigStore(applicationContext) }
            var currentUser by remember {
                mutableStateOf<FirebaseUser?>(
                    if (firebaseReady) {
                        try {
                            Firebase.auth.currentUser
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    },
                )
            }
            val storageProvider = remember(applicationContext, configStore) {
                StorageRepositoryProvider(
                    context = applicationContext,
                    configStore = configStore,
                    userIdProvider = {
                        currentUser?.uid ?: LocalRoomStorageRepository.GUEST_LOCAL_USER_ID
                    },
                )
            }
            var allowOfflineBypass by rememberSaveable { mutableStateOf(false) }
            var dualStorageInitialized by remember { mutableStateOf(false) }
            var storageMode by remember { mutableStateOf(StorageMode.UNSET) }
            var savedUserFirebaseConfig by remember { mutableStateOf<UserFirebaseConfig?>(null) }
            var showOnboardingFirebaseSetup by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(configStore, storageProvider, currentUser) {
                val persistedGuest = configStore.isGuestModeActive()
                val persistedMode = configStore.getStorageMode()
                val persistedConfig = configStore.getFirebaseConfig()
                if (persistedGuest && currentUser == null) {
                    allowOfflineBypass = true
                }
                val isDev = OwnerFeatureAccess.isOwnerEmail(currentUser?.email)
                if (isDev) {
                    configStore.setStorageMode(StorageMode.USER_FIREBASE)
                    storageMode = StorageMode.USER_FIREBASE
                } else if (persistedMode == StorageMode.USER_FIREBASE) {
                    storageProvider.refreshActiveMode()
                    storageMode = persistedMode
                } else {
                    storageMode = persistedMode
                }
                savedUserFirebaseConfig = persistedConfig
                dualStorageInitialized = true
            }

            DisposableEffect(firebaseReady) {
                if (!firebaseReady) {
                    onDispose { }
                } else {
                    val auth = Firebase.auth
                    val listener = FirebaseAuth.AuthStateListener { updated ->
                        currentUser = updated.currentUser
                        if (updated.currentUser != null) {
                            allowOfflineBypass = false
                            scope.launch { configStore.setGuestModeActive(false) }
                            if (OwnerFeatureAccess.isOwnerEmail(updated.currentUser?.email)) {
                                scope.launch {
                                    configStore.setStorageMode(StorageMode.USER_FIREBASE)
                                }
                                storageMode = StorageMode.USER_FIREBASE
                            }
                        }
                    }
                    auth.addAuthStateListener(listener)
                    onDispose { auth.removeAuthStateListener(listener) }
                }
            }

            val isOwnerAccount = remember(currentUser?.email) {
                OwnerFeatureAccess.isOwnerEmail(currentUser?.email)
            }
            val vyomHubViewModel: VyomHubViewModel = viewModel()
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, vyomHubViewModel, isOwnerAccount) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && isOwnerAccount) {
                        vyomHubViewModel.ensureSocketConnected()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val preAuthPrefs = remember(applicationContext) {
                applicationContext.getSharedPreferences(com.example.voice.WakeWordContract.PREFS_NAME, MODE_PRIVATE)
            }
            val preAuthOrbTheme = remember(preAuthPrefs) {
                runCatching {
                    com.example.ui.theme.OrbThemeMode.valueOf(
                        preAuthPrefs.getString("appearance_orb_theme", com.example.ui.theme.OrbThemeMode.AMBER_MK2.name).orEmpty(),
                    )
                }.getOrDefault(com.example.ui.theme.OrbThemeMode.AMBER_MK2)
            }
            val preAuthSurfaceStyle = remember(preAuthPrefs) {
                com.example.ui.theme.UiSurfaceStyle.fromStored(
                    preAuthPrefs.getString("appearance_ui_surface_style", null),
                )
            }
            val preAuthMotion = remember(preAuthPrefs) {
                com.example.ui.theme.MotionAtmosphere.fromStored(
                    preAuthPrefs.getString("appearance_motion_atmosphere", null),
                )
            }

            if (!dualStorageInitialized) {
                VoiceOrbTheme(
                    orbThemeMode = preAuthOrbTheme,
                    uiSurfaceStyle = preAuthSurfaceStyle,
                    motionAtmosphere = preAuthMotion,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(VoidBlack),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = LocalOrbPalette.current.primary)
                    }
                }
            } else if (currentUser == null && !allowOfflineBypass) {
                VoiceOrbTheme(
                    orbThemeMode = preAuthOrbTheme,
                    uiSurfaceStyle = preAuthSurfaceStyle,
                    motionAtmosphere = preAuthMotion,
                ) {
                    CloudAuthScreen(
                        onAuthSuccess = {
                            currentUser = try {
                                if (firebaseReady) Firebase.auth.currentUser else null
                            } catch (_: Exception) {
                                null
                            }
                            allowOfflineBypass = false
                            scope.launch { configStore.setGuestModeActive(false) }
                        },
                        firebaseReady = firebaseReady,
                        onContinueOffline = {
                            allowOfflineBypass = true
                            scope.launch { configStore.setGuestModeActive(true) }
                        },
                    )
                }
            } else if (storageMode == StorageMode.UNSET) {
                VoiceOrbTheme(
                    orbThemeMode = preAuthOrbTheme,
                    uiSurfaceStyle = preAuthSurfaceStyle,
                    motionAtmosphere = preAuthMotion,
                ) {
                    if (showOnboardingFirebaseSetup) {
                        UserFirebaseSetupScreen(
                            initialConfig = savedUserFirebaseConfig,
                            isCurrentlyActive = false,
                            onBack = { showOnboardingFirebaseSetup = false },
                            onVerifiedAndActivated = { verifiedConfig ->
                                storageProvider.activateUserFirebase(verifiedConfig)
                                savedUserFirebaseConfig = verifiedConfig
                                storageMode = StorageMode.USER_FIREBASE
                                showOnboardingFirebaseSetup = false
                            },
                            onDisconnect = {
                                storageProvider.switchToLocalRoom(disconnectUserFirebase = true)
                                savedUserFirebaseConfig = null
                                showOnboardingFirebaseSetup = false
                            },
                        )
                    } else {
                        StorageChoiceScreen(
                            currentMode = storageMode,
                            connectedProjectId = savedUserFirebaseConfig?.projectId,
                            connectedUserEmail = savedUserFirebaseConfig?.userEmail,
                            canGoBack = false,
                            onBack = {},
                            onChooseLocalRoom = {
                                scope.launch {
                                    storageProvider.switchToLocalRoom(disconnectUserFirebase = false)
                                    storageMode = StorageMode.LOCAL_ROOM
                                }
                            },
                            onOpenUserFirebaseSetup = {
                                showOnboardingFirebaseSetup = true
                            },
                        )
                    }
                }
            } else {
                val sessionKey = currentUser?.uid ?: LocalRoomStorageRepository.GUEST_LOCAL_USER_ID
                key(sessionKey) {
                    val voiceViewModel: VoiceEngineViewModel = viewModel(key = "voice_vm_$sessionKey")
                    LaunchedEffect(currentUser?.uid) {
                        if (currentUser != null) {
                            voiceViewModel.attachCloudSyncSession()
                        } else {
                            voiceViewModel.detachCloudSyncListeners()
                        }
                    }
                    AuthenticatedZioApp(
                        voiceViewModel = voiceViewModel,
                        vyomHubViewModel = vyomHubViewModel,
                        isOwnerAccount = isOwnerAccount,
                    )
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun AuthenticatedZioApp(
        voiceViewModel: VoiceEngineViewModel,
        vyomHubViewModel: VyomHubViewModel,
        isOwnerAccount: Boolean,
    ) {
        val state by voiceViewModel.uiState.collectAsStateWithLifecycle()
        val vyomHubState by vyomHubViewModel.uiState.collectAsStateWithLifecycle()

        DisposableEffect(voiceViewModel, vyomHubViewModel, isOwnerAccount) {
            val bridge = object : VyomHubBridge {
                override fun isConfigured(): Boolean = isOwnerAccount && vyomHubViewModel.isConfigured()
                override fun shouldHandleViaHub(query: String): Boolean =
                    isOwnerAccount && vyomHubViewModel.shouldHandleViaHub(query)
                override fun shouldSyncToBackend(query: String): Boolean =
                    isOwnerAccount && vyomHubViewModel.shouldSyncToBackend(query)
                override fun shouldCheckBackendBeforeOutput(query: String, useSearchGrounding: Boolean): Boolean =
                    isOwnerAccount && vyomHubViewModel.shouldCheckBackendBeforeOutput(query, useSearchGrounding)
                override fun buildSharedContextSnippet(): String =
                    if (isOwnerAccount) vyomHubViewModel.buildSharedContextSnippet() else ""
                override fun saveSharedMemory(content: String, key: String?) {
                    if (isOwnerAccount) vyomHubViewModel.saveSharedMemoryFromVoice(content, key)
                }
                override fun recordUserInput(userText: String) {
                    if (isOwnerAccount) vyomHubViewModel.recordUserInput(userText)
                }
                override fun recordAssistantReply(assistantReply: String) {
                    if (isOwnerAccount) vyomHubViewModel.recordAssistantReply(assistantReply)
                }
                override suspend fun refreshContextBeforeOutput(): Boolean =
                    isOwnerAccount && vyomHubViewModel.refreshContextBeforeOutput()
                override suspend fun runHubTurn(
                    prompt: String,
                    checkBackendFirst: Boolean,
                    userAlreadyRecorded: Boolean,
                ): String = if (isOwnerAccount) {
                    vyomHubViewModel.runVoiceOrbHubTurn(
                        prompt = prompt,
                        checkBackendFirst = checkBackendFirst,
                        userAlreadyRecorded = userAlreadyRecorded,
                    )
                } else {
                    "VYOM Cloud Hub is coming soon."
                }
                override fun recordStandardTurn(userText: String, assistantReply: String) {
                    if (isOwnerAccount) vyomHubViewModel.recordExternalVoiceTurn(userText, assistantReply)
                }
                override fun isPcOnline(): Boolean = isOwnerAccount && vyomHubViewModel.isPcOnline()
                override fun getSharedMemories(): List<String> =
                    if (isOwnerAccount) vyomHubViewModel.uiState.value.memories.map { it.content } else emptyList()
                override suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String> {
                    if (!isOwnerAccount) return false to "VYOM Cloud Hub is coming soon."
                    val resp = vyomHubViewModel.sendAgentPcCommand(action, paramsJson)
                    return resp.ok to resp.summary
                }
            }
            val pcAgentRunner: suspend (String, Int?, Boolean?) -> com.example.hub.VyomLocalCommandExecutor.ExecutionOutcome = { goal, maxSteps, confirmHighRisk ->
                if (!isOwnerAccount) {
                    com.example.hub.VyomLocalCommandExecutor.ExecutionOutcome(
                        ok = false,
                        result = org.json.JSONObject(),
                        error = "VYOM Cloud Hub is coming soon.",
                        summary = "VYOM Cloud Hub is coming soon.",
                    )
                } else {
                    val result = voiceViewModel.runAgentMissionBlocking(
                        goal = goal,
                        maxStepsOverride = maxSteps,
                        confirmHighRiskOverride = confirmHighRisk,
                        isPcInitiated = true,
                    )
                val payload = org.json.JSONObject().apply {
                    put("mission_id", result.missionId)
                    put("status", result.status.name)
                    put("steps_executed", result.currentStep)
                    put("max_steps", result.maxSteps)
                    put("summary", result.toStatusSummary())
                    put("active_package", result.activePackage)
                }
                    val ok = result.status == com.example.agent.AgentMissionStatus.COMPLETED
                    com.example.hub.VyomLocalCommandExecutor.ExecutionOutcome(
                        ok = ok,
                        result = payload,
                        error = if (ok) null else result.lastError.ifBlank { result.toStatusSummary() },
                        summary = result.toStatusSummary(),
                    )
                }
            }
            val playStoreOfferHandler: (String) -> Unit = { cleanAppName ->
                voiceViewModel.offerPlayStoreDownload(cleanAppName)
            }
            voiceViewModel.vyomHubBridge = bridge
            vyomHubViewModel.chatExecutionProvider = { voiceViewModel.resolveHubChatExecutionConfig() }
            vyomHubViewModel.onRunAgentGoalFromPc = pcAgentRunner
            vyomHubViewModel.onOfferPlayStoreFromPc = playStoreOfferHandler
            onDispose {
                if (voiceViewModel.vyomHubBridge === bridge) {
                    voiceViewModel.vyomHubBridge = null
                }
                vyomHubViewModel.chatExecutionProvider = null
                if (vyomHubViewModel.onRunAgentGoalFromPc === pcAgentRunner) {
                    vyomHubViewModel.onRunAgentGoalFromPc = null
                }
                if (vyomHubViewModel.onOfferPlayStoreFromPc === playStoreOfferHandler) {
                    vyomHubViewModel.onOfferPlayStoreFromPc = null
                }
            }
        }

        LaunchedEffect(vyomHubState.deviceStatus.pcOnline) {
            voiceViewModel.onPcOnlineStatusChanged(vyomHubState.deviceStatus.pcOnline)
        }

        LaunchedEffect(state.settings.allowOnLockScreen) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(state.settings.allowOnLockScreen)
            }
        }

        LaunchedEffect(
            pendingWakeQuery,
            pendingRunBriefing,
            pendingAssistTrigger,
            pendingStartDictation,
            pendingNfcUri,
            voiceViewModel,
        ) {
            val wake = pendingWakeQuery
            val nfcUri = pendingNfcUri
            if (wake != null) {
                pendingWakeQuery = null
                voiceViewModel.onAssistTriggered(wake)
            } else if (pendingRunBriefing) {
                pendingRunBriefing = false
                voiceViewModel.runDailyBriefing()
            } else if (pendingAssistTrigger) {
                pendingAssistTrigger = false
                voiceViewModel.onAssistTriggered("")
            } else if (pendingStartDictation) {
                pendingStartDictation = false
                voiceViewModel.startRambleDictation()
            } else if (nfcUri != null) {
                pendingNfcUri = null
                voiceViewModel.handleNfcPayloadUri(nfcUri)
            }
        }

        LaunchedEffect(pendingSpotifyCallbackUri, voiceViewModel) {
            val cb = pendingSpotifyCallbackUri
            if (cb != null) {
                pendingSpotifyCallbackUri = null
                voiceViewModel.completeSpotifyOAuthCallback(cb)
            }
        }

        LaunchedEffect(pendingNfcTagForWrite, state.pendingNfcWriteUri) {
            val tag = pendingNfcTagForWrite
            val writeUri = state.pendingNfcWriteUri
            if (tag != null && !writeUri.isNullOrBlank()) {
                pendingNfcTagForWrite = null
                val res = NfcContextTriggerEngine.writeUriToNfcTag(tag, writeUri)
                voiceViewModel.prepareNfcWrite(null)
                voiceViewModel.submitTextQuery(
                    if (res.isSuccess) "Confirm NFC tag written: ${res.getOrNull()}" else "Report NFC write error: ${res.exceptionOrNull()?.message}",
                )
            }
        }

        VoiceOrbTheme(
            orbThemeMode = state.settings.orbTheme,
            alertOverride = state.isLockdownAlertActive,
            uiSurfaceStyle = state.settings.uiSurfaceStyle,
            motionAtmosphere = state.settings.motionAtmosphere,
        ) {
            var activeHubSection by rememberSaveable { mutableStateOf<HubSection?>(null) }
            var activeSettingsBranch by rememberSaveable { mutableStateOf(com.example.ui.screens.SettingsSubBranch.ROOT) }
            var showDeskDock by rememberSaveable { mutableStateOf(false) }
            var showLiveMode by rememberSaveable { mutableStateOf(false) }
            var showFocusGuard by rememberSaveable { mutableStateOf(false) }
            var showInterpreter by rememberSaveable { mutableStateOf(false) }
            var showDocBuddy by rememberSaveable { mutableStateOf(false) }
            var showVyomHub by rememberSaveable { mutableStateOf(false) }
            val autoDockEnabled by rememberUpdatedState(state.settings.autoDockOnCharge)

            LaunchedEffect(pendingSharedText, pendingSharedStreamUri, voiceViewModel) {
                val sharedText = pendingSharedText
                val sharedUri = pendingSharedStreamUri
                val sharedTitle = pendingSharedSubject.orEmpty()
                if (sharedText != null) {
                    pendingSharedText = null
                    pendingSharedSubject = null
                    voiceViewModel.saveSharedTextToConsole(
                        content = sharedText,
                        title = sharedTitle.ifBlank { "Shared Text" },
                    )
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    activeHubSection = HubSection.CONSOLE
                } else if (sharedUri != null) {
                    pendingSharedStreamUri = null
                    pendingSharedSubject = null
                    voiceViewModel.importDocumentUriToConsole(
                        context = this@MainActivity,
                        uri = sharedUri,
                        sourceLabel = "Shared File",
                        fallbackTitle = sharedTitle.ifBlank { "Shared File" },
                    )
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    activeHubSection = HubSection.CONSOLE
                }
            }

            DisposableEffect(this) {
                val powerReceiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        if (intent?.action == Intent.ACTION_POWER_CONNECTED && autoDockEnabled) {
                            activeHubSection = null
                            showLiveMode = false
                            showFocusGuard = false
                            showInterpreter = false
                            showDocBuddy = false
                            showVyomHub = false
                            showDeskDock = true
                        }
                    }
                }
                ContextCompat.registerReceiver(
                    this@MainActivity,
                    powerReceiver,
                    IntentFilter(Intent.ACTION_POWER_CONNECTED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                onDispose {
                    try {
                        unregisterReceiver(powerReceiver)
                    } catch (_: IllegalArgumentException) {
                        // Already unregistered.
                    }
                }
            }

            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateHomeEvents.collect {
                    activeHubSection = null
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateDeskDockEvents.collect {
                    activeHubSection = null
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    showDeskDock = true
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateLiveEvents.collect {
                    activeHubSection = null
                    showDeskDock = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    showLiveMode = true
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateFocusGuardEvents.collect {
                    activeHubSection = null
                    showDeskDock = false
                    showLiveMode = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    showFocusGuard = true
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateInterpreterEvents.collect {
                    activeHubSection = null
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showDocBuddy = false
                    showVyomHub = false
                    showInterpreter = true
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateDocBuddyEvents.collect {
                    activeHubSection = null
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showVyomHub = false
                    showDocBuddy = true
                }
            }
            LaunchedEffect(pendingOpenLiveMode) {
                if (pendingOpenLiveMode) {
                    pendingOpenLiveMode = false
                    activeHubSection = null
                    showDeskDock = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    showLiveMode = true
                }
            }
            LaunchedEffect(pendingOpenLauncherSettings, pendingOpenStudyGuard, pendingOpenChatSpace, pendingOpenMainApp) {
                if (pendingOpenLauncherSettings) {
                    pendingOpenLauncherSettings = false
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.LAUNCHER_HUB
                    activeHubSection = HubSection.SETTINGS
                } else if (pendingOpenStudyGuard) {
                    pendingOpenStudyGuard = false
                    activeHubSection = null
                    showDeskDock = false
                    showLiveMode = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    showFocusGuard = true
                } else if (pendingOpenChatSpace) {
                    pendingOpenChatSpace = false
                    activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.ROOT
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                    activeHubSection = HubSection.CONSOLE
                } else if (pendingOpenMainApp) {
                    pendingOpenMainApp = false
                    activeHubSection = null
                    activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.ROOT
                    showDeskDock = false
                    showLiveMode = false
                    showFocusGuard = false
                    showInterpreter = false
                    showDocBuddy = false
                    showVyomHub = false
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.dismissToPreviousAppEvents.collect {
                    if (launchedFromAssist) {
                        launchedFromAssist = false
                        activeHubSection = null
                        showDeskDock = false
                        showLiveMode = false
                        showFocusGuard = false
                        showInterpreter = false
                        showDocBuddy = false
                        showVyomHub = false
                        moveTaskToBack(true)
                    }
                }
            }

            when {
                showLiveMode -> {
                    LiveVoiceScreen(
                        viewModel = voiceViewModel,
                        onExit = { showLiveMode = false },
                    )
                }

                showFocusGuard -> {
                    FocusStudyGuardScreen(
                        state = state,
                        viewModel = voiceViewModel,
                        onBack = { showFocusGuard = false },
                    )
                }

                showInterpreter -> {
                    LiveInterpreterScreen(
                        viewModel = voiceViewModel,
                        onBack = { showInterpreter = false },
                    )
                }

                showDocBuddy -> {
                    DocumentStudyBuddyScreen(
                        state = state,
                        viewModel = voiceViewModel,
                        onBack = { showDocBuddy = false },
                    )
                }

                showDeskDock -> {
                    DeskDockScreen(
                        viewModel = voiceViewModel,
                        onExit = { showDeskDock = false },
                    )
                }

                showVyomHub -> {
                    BackHandler { showVyomHub = false }
                    VyomHubScreen(
                        viewModel = vyomHubViewModel,
                        onOpenClassicOrb = { showVyomHub = false },
                        isOwnerAccessEnabled = isOwnerAccount,
                    )
                }

                activeHubSection != null -> {
                    JarvisSettingsScreen(
                        viewModel = voiceViewModel,
                        initialSection = activeHubSection ?: HubSection.SETTINGS,
                        initialBranch = activeSettingsBranch,
                        onOpenDeskDock = {
                            activeHubSection = null
                            activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.ROOT
                            showDeskDock = true
                        },
                        onBack = {
                            activeHubSection = null
                            activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.ROOT
                        },
                        vyomHubViewModel = vyomHubViewModel,
                        onOpenVyomHub = { tab ->
                            vyomHubViewModel.selectTab(tab)
                            activeHubSection = null
                            activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.ROOT
                            showVyomHub = true
                        },
                        isOwnerAccessEnabled = isOwnerAccount,
                        onOpenLiveVoice = {
                            activeHubSection = null
                            activeSettingsBranch = com.example.ui.screens.SettingsSubBranch.ROOT
                            voiceViewModel.enterLiveMode()
                        },
                    )
                }

                else -> {
                    JarvisHomeScreen(
                        viewModel = voiceViewModel,
                        onOpenAccessibility = { activeHubSection = HubSection.ACCESSIBILITY },
                        onOpenSettings = { activeHubSection = HubSection.SETTINGS },
                        onOpenDeskDock = { showDeskDock = true },
                        onOpenLiveMode = { voiceViewModel.enterLiveMode() },
                        onOpenConsole = { activeHubSection = HubSection.CONSOLE },
                        vyomHubState = vyomHubState,
                        onOpenVyomHub = { tab ->
                            vyomHubViewModel.selectTab(tab)
                            showVyomHub = true
                        },
                        onDismissVyomToast = { vyomHubViewModel.dismissToast() },
                        onOpenConnectors = { activeHubSection = HubSection.CONNECTORS },
                        isOwnerAccessEnabled = isOwnerAccount,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        BiometricCommandGuard.attachActivity(this)
        NfcContextTriggerEngine.enableForegroundDispatch(this)
        com.example.system.UnlockBriefingEngine.onAppOpenedOrResumed(this)
    }

    override fun onPause() {
        NfcContextTriggerEngine.disableForegroundDispatch(this)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureLaunchIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun captureLaunchIntent(launchIntent: Intent?) {
        if (launchIntent == null) return
        val dataUri = launchIntent.data
        if (dataUri != null && dataUri.scheme == "vyom" && dataUri.host == "spotify-callback") {
            pendingSpotifyCallbackUri = dataUri
            launchIntent.data = null
            return
        }
        val nfcTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            launchIntent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            launchIntent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        if (nfcTag != null) {
            pendingNfcTagForWrite = nfcTag
        }
        val extraNfcUri = launchIntent.getStringExtra(ZioNfcDispatchActivity.EXTRA_NFC_URI)
        if (!extraNfcUri.isNullOrBlank()) {
            launchIntent.removeExtra(ZioNfcDispatchActivity.EXTRA_NFC_URI)
            pendingNfcUri = extraNfcUri
            return
        }
        if (launchIntent.action == NfcAdapter.ACTION_NDEF_DISCOVERED && launchIntent.dataString != null && nfcTag == null) {
            pendingNfcUri = launchIntent.dataString
            return
        }
        if (AssistSettingsHelper.shouldRouteAsAssistTrigger(launchIntent)) {
            val followUpQuery = launchIntent.getStringExtra(WakeWordContract.EXTRA_WAKE_QUERY).orEmpty()
            launchIntent.removeExtra(com.example.voice.SwitchOffWordContract.EXTRA_ASSIST_TRIGGERED)
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_QUERY)
            launchedFromAssist = true
            if (followUpQuery.isNotBlank()) {
                pendingWakeQuery = followUpQuery
            } else {
                pendingAssistTrigger = true
            }
        } else if (launchIntent.getBooleanExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED, false)) {
            val followUpQuery = launchIntent.getStringExtra(WakeWordContract.EXTRA_WAKE_QUERY).orEmpty()
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED)
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_QUERY)
            pendingWakeQuery = followUpQuery
        } else if (launchIntent.getBooleanExtra(JarvisWidgetProvider.EXTRA_RUN_BRIEFING, false)) {
            launchIntent.removeExtra(JarvisWidgetProvider.EXTRA_RUN_BRIEFING)
            pendingRunBriefing = true
        } else if (launchIntent.getBooleanExtra(LiveVoiceForegroundService.EXTRA_OPEN_LIVE_MODE, false) ||
            launchIntent.getBooleanExtra(ZioControlDeckWidgetProvider.EXTRA_OPEN_LIVE_MODE, false)
        ) {
            launchIntent.removeExtra(LiveVoiceForegroundService.EXTRA_OPEN_LIVE_MODE)
            launchIntent.removeExtra(ZioControlDeckWidgetProvider.EXTRA_OPEN_LIVE_MODE)
            pendingOpenLiveMode = true
        } else if (launchIntent.getBooleanExtra(JarvisQuickTileService.EXTRA_START_DICTATION, false)) {
            launchIntent.removeExtra(JarvisQuickTileService.EXTRA_START_DICTATION)
            pendingStartDictation = true
        } else if (launchIntent.getBooleanExtra(com.example.launcher.VyomLauncherActivity.EXTRA_LIVE_VOICE_AI, false)) {
            launchIntent.removeExtra(com.example.launcher.VyomLauncherActivity.EXTRA_LIVE_VOICE_AI)
            pendingOpenLiveMode = true
        } else if (launchIntent.getBooleanExtra(com.example.launcher.LauncherRepository.EXTRA_OPEN_MAIN_APP, false)) {
            launchIntent.removeExtra(com.example.launcher.LauncherRepository.EXTRA_OPEN_MAIN_APP)
            pendingOpenMainApp = true
        } else if (launchIntent.getBooleanExtra(com.example.launcher.VyomLauncherActivity.EXTRA_ASSIST, false)) {
            launchIntent.removeExtra(com.example.launcher.VyomLauncherActivity.EXTRA_ASSIST)
            pendingAssistTrigger = true
        } else if (launchIntent.getBooleanExtra(com.example.launcher.VyomLauncherActivity.EXTRA_OPEN_LAUNCHER_SETTINGS, false)) {
            launchIntent.removeExtra(com.example.launcher.VyomLauncherActivity.EXTRA_OPEN_LAUNCHER_SETTINGS)
            pendingOpenLauncherSettings = true
        } else if (launchIntent.getBooleanExtra(com.example.launcher.VyomLauncherActivity.EXTRA_OPEN_STUDY_GUARD, false)) {
            launchIntent.removeExtra(com.example.launcher.VyomLauncherActivity.EXTRA_OPEN_STUDY_GUARD)
            pendingOpenStudyGuard = true
        } else if (launchIntent.getBooleanExtra(com.example.launcher.VyomLauncherActivity.EXTRA_OPEN_CHAT_SPACE, false)) {
            launchIntent.removeExtra(com.example.launcher.VyomLauncherActivity.EXTRA_OPEN_CHAT_SPACE)
            pendingOpenChatSpace = true
        } else if (launchIntent.action == Intent.ACTION_SEND) {
            val subject = launchIntent.getStringExtra(Intent.EXTRA_SUBJECT)
                ?: launchIntent.getStringExtra(Intent.EXTRA_TITLE)
                ?: ""
            val sharedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                launchIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                launchIntent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            val sharedText = launchIntent.getStringExtra(Intent.EXTRA_TEXT)
                ?: launchIntent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            if (sharedUri != null) {
                pendingSharedSubject = subject
                pendingSharedStreamUri = sharedUri
                launchIntent.action = Intent.ACTION_MAIN
                launchIntent.removeExtra(Intent.EXTRA_STREAM)
            } else if (!sharedText.isNullOrBlank()) {
                pendingSharedSubject = subject
                pendingSharedText = sharedText
                launchIntent.action = Intent.ACTION_MAIN
                launchIntent.removeExtra(Intent.EXTRA_TEXT)
            }
        }
    }
}
