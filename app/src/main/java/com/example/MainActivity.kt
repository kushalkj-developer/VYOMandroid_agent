package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firebase.configureAppCheck
import com.example.system.JarvisWidgetProvider
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.DeskDockScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    private var pendingWakeQuery by mutableStateOf<String?>(null)
    private var pendingRunBriefing by mutableStateOf(false)
    private var pendingAssistTrigger by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        captureLaunchIntent(intent)

        setContent {
            val firebaseReady = remember {
                try {
                    FirebaseApp.getApps(this@MainActivity).isNotEmpty()
                } catch (_: Exception) {
                    false
                }
            }

            if (firebaseReady) {
                val auth = remember { Firebase.auth }
                var currentUser by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }

                DisposableEffect(auth) {
                    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                        currentUser = firebaseAuth.currentUser
                    }
                    auth.addAuthStateListener(listener)
                    onDispose { auth.removeAuthStateListener(listener) }
                }

                val activeUser = currentUser
                if (activeUser == null) {
                    VoiceOrbTheme {
                        CloudAuthScreen(
                            onAuthSuccess = {
                                currentUser = auth.currentUser
                            },
                        )
                    }
                } else {
                    val uid = activeUser.uid
                    key(uid) {
                        val voiceViewModel: VoiceEngineViewModel = viewModel(key = uid)
                        LaunchedEffect(uid) {
                            voiceViewModel.attachCloudSyncSession()
                        }
                        AuthenticatedZioApp(voiceViewModel = voiceViewModel)
                    }
                }
            } else {
                val voiceViewModel: VoiceEngineViewModel = viewModel()
                AuthenticatedZioApp(voiceViewModel = voiceViewModel)
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun AuthenticatedZioApp(voiceViewModel: VoiceEngineViewModel) {
        val state by voiceViewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(state.settings.allowOnLockScreen) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(state.settings.allowOnLockScreen)
            }
        }

        LaunchedEffect(pendingWakeQuery, pendingRunBriefing, pendingAssistTrigger, voiceViewModel) {
            val wake = pendingWakeQuery
            if (wake != null) {
                pendingWakeQuery = null
                voiceViewModel.onWakeWordTriggered(wake)
            } else if (pendingRunBriefing) {
                pendingRunBriefing = false
                voiceViewModel.runDailyBriefing()
            } else if (pendingAssistTrigger) {
                pendingAssistTrigger = false
                voiceViewModel.onWakeWordTriggered("")
            }
        }

        VoiceOrbTheme(
            orbThemeMode = state.settings.orbTheme,
            alertOverride = state.isLockdownAlertActive,
        ) {
            var activeHubSection by rememberSaveable { mutableStateOf<HubSection?>(null) }
            var showDeskDock by rememberSaveable { mutableStateOf(false) }
            var showLiveMode by rememberSaveable { mutableStateOf(false) }
            val autoDockEnabled by rememberUpdatedState(state.settings.autoDockOnCharge)

            DisposableEffect(this) {
                val powerReceiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        if (intent?.action == Intent.ACTION_POWER_CONNECTED && autoDockEnabled) {
                            activeHubSection = null
                            showLiveMode = false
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
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateDeskDockEvents.collect {
                    activeHubSection = null
                    showLiveMode = false
                    showDeskDock = true
                }
            }
            LaunchedEffect(voiceViewModel) {
                voiceViewModel.navigateLiveEvents.collect {
                    activeHubSection = null
                    showDeskDock = false
                    showLiveMode = true
                }
            }

            when {
                showLiveMode -> {
                    LiveVoiceScreen(
                        viewModel = voiceViewModel,
                        onExit = { showLiveMode = false },
                    )
                }

                showDeskDock -> {
                    DeskDockScreen(
                        viewModel = voiceViewModel,
                        onExit = { showDeskDock = false },
                    )
                }

                activeHubSection != null -> {
                    JarvisSettingsScreen(
                        viewModel = voiceViewModel,
                        initialSection = activeHubSection ?: HubSection.SETTINGS,
                        onOpenDeskDock = {
                            activeHubSection = null
                            showDeskDock = true
                        },
                        onBack = { activeHubSection = null },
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
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureLaunchIntent(intent)
    }

    private fun captureLaunchIntent(launchIntent: Intent?) {
        if (launchIntent == null) return
        if (launchIntent.action == Intent.ACTION_ASSIST) {
            pendingAssistTrigger = true
        } else if (launchIntent.getBooleanExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED, false)) {
            val followUpQuery = launchIntent.getStringExtra(WakeWordContract.EXTRA_WAKE_QUERY).orEmpty()
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED)
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_QUERY)
            pendingWakeQuery = followUpQuery
        } else if (launchIntent.getBooleanExtra(JarvisWidgetProvider.EXTRA_RUN_BRIEFING, false)) {
            launchIntent.removeExtra(JarvisWidgetProvider.EXTRA_RUN_BRIEFING)
            pendingRunBriefing = true
        }
    }
}
