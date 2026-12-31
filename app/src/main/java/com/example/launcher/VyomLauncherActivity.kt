package com.example.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.admin.BiometricCommandGuard
import com.example.launcher.ui.LauncherHomeScreen
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.WakeWordContract

/**
 * Dedicated Android HOME launcher entry point for VYOM.
 * Keeps the standard assistant MainActivity intact while allowing users to set VYOM as their default Home screen.
 */
class VyomLauncherActivity : ComponentActivity() {

    private val launcherViewModel: LauncherViewModel by viewModels()
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private var packageReceiver: BroadcastReceiver? = null
    private var pendingWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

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
        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AppWidgetHost(this, APP_WIDGET_HOST_ID)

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

        setContent {
            val state by launcherViewModel.uiState.collectAsStateWithLifecycle()
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        val nextTheme = readTheme()
                        activeThemeState.value = nextTheme
                        com.example.wallpaper.VyomOrbLiveBridge.refreshPersistedTheme(this@VyomLauncherActivity)
                        launcherViewModel.refreshStatus()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }
            VoiceOrbTheme(orbThemeMode = activeThemeState.value) {
                LauncherHomeScreen(
                    state = state,
                    viewModel = launcherViewModel,
                    onOpenVoiceOrb = { openMainAssistant(extraAction = EXTRA_LIVE_VOICE_AI) },
                    onAskVyom = { query ->
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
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
            }
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { appWidgetHost.startListening() }
    }

    override fun onResume() {
        super.onResume()
        BiometricCommandGuard.attachActivity(this)
        launcherViewModel.refreshAppsOnResume()
    }

    override fun onStop() {
        runCatching { appWidgetHost.stopListening() }
        super.onStop()
    }

    override fun onDestroy() {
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
