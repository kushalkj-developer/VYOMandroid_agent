package com.example.launcher.security

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.admin.BiometricCommandGuard
import com.example.admin.ProtectedCommandAction
import com.example.launcher.ui.SecurityLockGateContent
import com.example.ui.theme.MotionAtmosphere
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.UiSurfaceStyle
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.WakeWordContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Full-screen system App Lock gate launched by ZioAccessibilityService when a locked app opens.
 * Supports Biometric / Device Credential, Master PIN, silent Decoy PIN, FLAG_SECURE screenshot
 * blocking, Panic Lock gesture, Disguised App labels, and encrypted Intruder Selfie logging.
 */
class VyomAppLockActivity : ComponentActivity() {

    private var panicSensor: PanicLockSensorController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val privacyCfg = VyomPrivacyEngine.ensureLoaded(this)
        if (privacyCfg.flagSecureVault) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        val lockedPkg = intent.getStringExtra(EXTRA_LOCKED_PACKAGE).orEmpty()
        val rawLabel = runCatching {
            val ai = packageManager.getApplicationInfo(lockedPkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(lockedPkg.substringAfterLast('.').ifBlank { "App" })
        val appLabel = VyomPrivacyEngine.resolveDisplayLabel(lockedPkg, rawLabel, privacyCfg)

        val cfg = VyomSecurityVault.ensureLoaded(this)
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val orbTheme = runCatching {
            OrbThemeMode.valueOf(prefs.getString("appearance_orb_theme", OrbThemeMode.AMBER_MK2.name).orEmpty())
        }.getOrDefault(OrbThemeMode.AMBER_MK2)
        val surfaceStyle = UiSurfaceStyle.fromStored(prefs.getString("appearance_ui_surface_style", null))
        val motion = MotionAtmosphere.fromStored(prefs.getString("appearance_motion_atmosphere", null))

        panicSensor = PanicLockSensorController(this) {
            VyomPrivacyEngine.triggerPanicLock(this)
            goHomeAndFinish()
        }

        setContent {
            val scope = rememberCoroutineScope()
            val livePrivacyCfg by VyomPrivacyEngine.config.collectAsStateWithLifecycle()
            var errorMsg by remember { mutableStateOf<String?>(null) }
            var failedAttempts by remember { mutableIntStateOf(0) }

            LaunchedEffect(livePrivacyCfg.flagSecureVault) {
                if (livePrivacyCfg.flagSecureVault) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            BackHandler { goHomeAndFinish() }

            VoiceOrbTheme(
                orbThemeMode = orbTheme,
                uiSurfaceStyle = surfaceStyle,
                motionAtmosphere = motion,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().background(VoidBlack),
                ) {
                    SecurityLockGateContent(
                        title = "Unlock $appLabel",
                        subtitle = "Protected by VYOM App Lock",
                        hasCustomPin = cfg.hasCustomPin || livePrivacyCfg.hasDecoyPin,
                        allowBiometric = cfg.biometricAllowed,
                        errorMessage = errorMsg,
                        onPinSubmit = { pin ->
                            when {
                                VyomSecurityVault.verifyPin(pin, cfg) -> {
                                    failedAttempts = 0
                                    VyomPrivacyEngine.exitDecoyMode()
                                    unlockAndReturn(lockedPkg)
                                }
                                VyomPrivacyEngine.verifyDecoyPin(pin, livePrivacyCfg) -> {
                                    failedAttempts = 0
                                    VyomPrivacyEngine.activateDecoyMode()
                                    goHomeAndFinish()
                                }
                                else -> {
                                    failedAttempts += 1
                                    errorMsg = "Incorrect PIN. Try again."
                                    val shouldCaptureSelfie = failedAttempts >= livePrivacyCfg.intruderAttemptThreshold
                                    val attemptsSnapshot = failedAttempts
                                    scope.launch(Dispatchers.IO) {
                                        IntruderAuditVault.recordFailedUnlock(
                                            context = this@VyomAppLockActivity,
                                            targetPackage = lockedPkg,
                                            surfaceLabel = appLabel,
                                            failedAttempts = attemptsSnapshot,
                                            attemptSelfie = shouldCaptureSelfie,
                                        )
                                    }
                                }
                            }
                        },
                        onBiometricClick = {
                            BiometricCommandGuard.attachActivity(this@VyomAppLockActivity)
                            val guardCfg = BiometricCommandGuard.loadConfig(this@VyomAppLockActivity)
                                .copy(masterEnabled = true)
                            BiometricCommandGuard.authenticate(
                                context = this@VyomAppLockActivity,
                                action = ProtectedCommandAction.DEVICE_ADMIN_LOCKDOWN,
                                config = guardCfg,
                                reasonTitle = "Unlock $appLabel",
                                subtitle = "Verify identity to continue",
                                onAuthorized = {
                                    VyomPrivacyEngine.exitDecoyMode()
                                    unlockAndReturn(lockedPkg)
                                },
                                onDenied = { reason -> errorMsg = reason },
                            )
                        },
                        onCancel = { goHomeAndFinish() },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        BiometricCommandGuard.attachActivity(this)
        panicSensor?.start()
    }

    override fun onPause() {
        panicSensor?.stop()
        super.onPause()
    }

    private fun unlockAndReturn(pkg: String) {
        if (pkg.isNotBlank()) {
            VyomSecurityVault.markAppTemporarilyUnlocked(pkg)
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                startActivity(launch)
            }
        }
        finish()
    }

    private fun goHomeAndFinish() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(home)
        finish()
    }

    companion object {
        const val EXTRA_LOCKED_PACKAGE = "vyom_locked_package"
    }
}
