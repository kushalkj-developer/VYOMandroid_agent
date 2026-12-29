package com.example.launcher.security

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.admin.BiometricCommandGuard
import com.example.admin.ProtectedCommandAction
import com.example.launcher.ui.SecurityLockGateContent
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.WakeWordContract

/**
 * Full-screen system App Lock gate launched by ZioAccessibilityService when a locked app opens.
 * Supports Biometric / Device Credential AND custom salted SHA-256 PIN.
 */
class VyomAppLockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val lockedPkg = intent.getStringExtra(EXTRA_LOCKED_PACKAGE).orEmpty()
        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(lockedPkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(lockedPkg.substringAfterLast('.').ifBlank { "App" })

        val cfg = VyomSecurityVault.ensureLoaded(this)
        val prefs = getSharedPreferences(WakeWordContract.PREFS_NAME, MODE_PRIVATE)
        val orbTheme = runCatching {
            OrbThemeMode.valueOf(prefs.getString("appearance_orb_theme", OrbThemeMode.AMBER_MK2.name).orEmpty())
        }.getOrDefault(OrbThemeMode.AMBER_MK2)

        setContent {
            var errorMsg by remember { mutableStateOf<String?>(null) }
            BackHandler { goHomeAndFinish() }

            VoiceOrbTheme(orbThemeMode = orbTheme) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().background(VoidBlack),
                ) {
                    SecurityLockGateContent(
                        title = "Unlock $appLabel",
                        subtitle = "Protected by VYOM App Lock",
                        hasCustomPin = cfg.hasCustomPin,
                        allowBiometric = cfg.biometricAllowed,
                        errorMessage = errorMsg,
                        onPinSubmit = { pin ->
                            if (VyomSecurityVault.verifyPin(pin, cfg)) {
                                unlockAndReturn(lockedPkg)
                            } else {
                                errorMsg = "Incorrect PIN. Try again."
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
                                onAuthorized = { unlockAndReturn(lockedPkg) },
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
