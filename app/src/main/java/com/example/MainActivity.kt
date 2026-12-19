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
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.firebase.configureAppCheck
import com.example.system.JarvisWidgetProvider
import com.example.ui.screens.DeskDockScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract

class MainActivity : ComponentActivity() {
    private val voiceViewModel: VoiceEngineViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        handleLaunchIntent(intent)

        setContent {
            val state by voiceViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.settings.allowOnLockScreen) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    setShowWhenLocked(state.settings.allowOnLockScreen)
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(launchIntent: Intent?) {
        if (launchIntent == null) return
        if (launchIntent.getBooleanExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED, false)) {
            val followUpQuery = launchIntent.getStringExtra(WakeWordContract.EXTRA_WAKE_QUERY).orEmpty()
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_TRIGGERED)
            launchIntent.removeExtra(WakeWordContract.EXTRA_WAKE_QUERY)
            voiceViewModel.onWakeWordTriggered(followUpQuery)
        } else if (launchIntent.getBooleanExtra(JarvisWidgetProvider.EXTRA_RUN_BRIEFING, false)) {
            launchIntent.removeExtra(JarvisWidgetProvider.EXTRA_RUN_BRIEFING)
            voiceViewModel.runDailyBriefing()
        }
    }
}
