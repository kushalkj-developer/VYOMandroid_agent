package com.example.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.admin.BiometricCommandGuard
import com.example.launcher.security.PanicLockSensorController
import com.example.launcher.security.VyomPrivacyEngine
import com.example.launcher.ui.LauncherHomeScreen
import com.example.ui.theme.MotionAtmosphere
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.TextMuted
import com.example.ui.theme.UiSurfaceStyle
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.WakeWordContract

/**
 * Dedicated Android HOME launcher entry point for VYOM.
 * Applies optional FLAG_SECURE anti-screenshot shield, background Recents blur curtain,
 * and foreground Panic Lock sensor without affecting the assistant MainActivity.
 */
class VyomLauncherActivity : ComponentActivity() {

    private val launcherViewModel: LauncherViewModel by viewModels()
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private var packageReceiver: BroadcastReceiver? = null
    private var pendingWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var panicSensor: PanicLockSensorController? = null
    private var showRecentsCurtain by mutableStateOf(false)

    private val pickWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val widgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
        if (result.resultCode == RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val info = appWidgetManager.getAppWidgetInfo(widgetId)
            if (info?.configure != null) {
                val cfgIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = info.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                configureWidgetLauncher.launch(cfgIntent)
            } else {
                launcherViewModel.addWidgetId(widgetId)
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            }
        } else if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetHost.deleteAppWidgetId(widgetId)
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }

    private val configureWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val widgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
        if (result.resultCode == RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            launcherViewModel.addWidgetId(widgetId)
        } else if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetHost.deleteAppWidgetId(widgetId)
        }
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        VyomPrivacyEngine.ensureLoaded(this)
        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AppWidgetHost(this, APP_WIDGET_HOST_ID)

        panicSensor = PanicLockSensorController(this) {
            VyomPrivacyEngine.triggerPanicLock(this)
        }

        packageReceiver = LauncherRepository.registerPackageChangeReceiver(this) { removedPackage ->
            launcherViewModel.refreshApps(removedPackage = removedPackage, debounceMs = 220L)
        }

        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val readTheme: () -> OrbThemeMode = {
            val orbThemeName = prefs.getString("appearance_orb_theme", OrbThemeMode.AMBER_MK2.name)
            runCatching { OrbThemeMode.valueOf(orbThemeName.orEmpty()) }
                .getOrDefault(OrbThemeMode.AMBER_MK2)
        }
        val activeThemeState = androidx.compose.runtime.mutableStateOf(readTheme())
        val activeSurfaceState = androidx.compose.runtime.mutableStateOf(
            UiSurfaceStyle.fromStored(prefs.getString("appearance_ui_surface_style", null)),
        )
        val activeMotionState = androidx.compose.runtime.mutableStateOf(
            MotionAtmosphere.fromStored(prefs.getString("appearance_motion_atmosphere", null)),
        )

        setContent {
            val state by launcherViewModel.uiState.collectAsStateWithLifecycle()
            val privacyCfg by VyomPrivacyEngine.config.collectAsStateWithLifecycle()
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

            LaunchedEffect(privacyCfg.flagSecureLauncher) {
                if (privacyCfg.flagSecureLauncher) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            DisposableEffect(lifecycleOwner) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    when (event) {
                        androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                            showRecentsCurtain = false
                            activeThemeState.value = readTheme()
                            activeSurfaceState.value = UiSurfaceStyle.fromStored(
                                prefs.getString("appearance_ui_surface_style", null),
                            )
                            activeMotionState.value = MotionAtmosphere.fromStored(
                                prefs.getString("appearance_motion_atmosphere", null),
                            )
                            com.example.wallpaper.VyomOrbLiveBridge.refreshPersistedTheme(this@VyomLauncherActivity)
                            launcherViewModel.refreshStatus()
                        }
                        androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                            if (VyomPrivacyEngine.config.value.recentsBlurCurtain) {
                                showRecentsCurtain = true
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            VoiceOrbTheme(
                orbThemeMode = activeThemeState.value,
                uiSurfaceStyle = activeSurfaceState.value,
                motionAtmosphere = activeMotionState.value,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    LauncherHomeScreen(
                        state = state,
                        viewModel = launcherViewModel,
                        onOpenVoiceOrb = { openMainAssistant(extraAction = EXTRA_LIVE_VOICE_AI) },
                        onAskVyom = { query ->
                            startActivity(
                                Intent(this@VyomLauncherActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra(WakeWordContract.EXTRA_WAKE_QUERY, query)
                                },
                            )
                        },
                        onOpenLauncherSettings = { openMainAssistant(extraAction = EXTRA_OPEN_LAUNCHER_SETTINGS) },
                        onOpenStudyGuard = { openMainAssistant(extraAction = EXTRA_OPEN_STUDY_GUARD) },
                        onOpenChatSpace = { openMainAssistant(extraAction = EXTRA_OPEN_CHAT_SPACE) },
                        appWidgetHost = appWidgetHost,
                        appWidgetManager = appWidgetManager,
                        onRequestAddWidget = { launchWidgetPicker() },
                    )

                    if (showRecentsCurtain) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(VoidBlack.copy(alpha = 0.98f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "VYOM Privacy Curtain",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(44.dp),
                                )
                                Text(
                                    text = "VYOM",
                                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 4.sp),
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                                Text(
                                    text = "Screen Shield Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { appWidgetHost.startListening() }
    }

    override fun onResume() {
        super.onResume()
        showRecentsCurtain = false
        BiometricCommandGuard.attachActivity(this)
        panicSensor?.start()
        launcherViewModel.refreshAppsOnResume()
        com.example.system.UnlockBriefingEngine.onAppOpenedOrResumed(this)
    }

    override fun onPause() {
        panicSensor?.stop()
        if (VyomPrivacyEngine.config.value.recentsBlurCurtain) {
            showRecentsCurtain = true
        }
        super.onPause()
    }

    override fun onStop() {
        runCatching { appWidgetHost.stopListening() }
        super.onStop()
    }

    override fun onDestroy() {
        panicSensor?.stop()
        packageReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        packageReceiver = null
        super.onDestroy()
    }

    private fun launchWidgetPicker() {
        val id = appWidgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        }
        pickWidgetLauncher.launch(pickIntent)
    }

    private fun openMainAssistant(extraAction: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(extraAction, true)
        }
        startActivity(intent)
    }

    companion object {
        private const val APP_WIDGET_HOST_ID = 0x5659 // "VY"
        const val EXTRA_ASSIST = "vyom_launcher_open_assist"
        const val EXTRA_LIVE_VOICE_AI = "vyom_launcher_open_live_voice_ai"
        const val EXTRA_OPEN_LAUNCHER_SETTINGS = "vyom_launcher_open_settings"
        const val EXTRA_OPEN_STUDY_GUARD = "vyom_launcher_open_study_guard"
        const val EXTRA_OPEN_CHAT_SPACE = "vyom_launcher_open_chat_space"
    }
}
