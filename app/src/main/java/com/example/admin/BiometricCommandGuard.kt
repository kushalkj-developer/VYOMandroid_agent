package com.example.admin

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.lang.ref.WeakReference

enum class ProtectedCommandAction(val label: String, val defaultProtected: Boolean) {
    WIPE_MEMORY_VAULT("Wipe Memory Vault", defaultProtected = true),
    LOCK_PC_HANDOFF("Lock Remote PC", defaultProtected = true),
    FIRE_HTTP_WEBHOOK("Fire Standing Rule Webhook", defaultProtected = true),
    MESSAGE_VIP_CONTACT("Message VIP Contact", defaultProtected = false),
    DEVICE_ADMIN_LOCKDOWN("Lock Device Screen", defaultProtected = true)
}

data class BiometricGuardConfig(
    val masterEnabled: Boolean = true,
    val protectedActions: Set<ProtectedCommandAction> = ProtectedCommandAction.entries
        .filter { it.defaultProtected }
        .toSet()
) {
    fun isProtected(action: ProtectedCommandAction): Boolean =
        masterEnabled && protectedActions.contains(action)

    fun withActionToggled(action: ProtectedCommandAction, enabled: Boolean): BiometricGuardConfig {
        val next = protectedActions.toMutableSet()
        if (enabled) next.add(action) else next.remove(action)
        return copy(protectedActions = next)
    }

    fun toJson(): String = JSONObject().apply {
        put("masterEnabled", masterEnabled)
        put("actions", org.json.JSONArray(protectedActions.map { it.name }))
    }.toString()

    companion object {
        fun fromJson(raw: String?): BiometricGuardConfig {
            if (raw.isNullOrBlank()) return BiometricGuardConfig()
            return runCatching {
                val obj = JSONObject(raw)
                val master = obj.optBoolean("masterEnabled", true)
                val arr = obj.optJSONArray("actions")
                val set = if (arr != null) {
                    (0 until arr.length()).mapNotNull { idx ->
                        runCatching { ProtectedCommandAction.valueOf(arr.getString(idx)) }.getOrNull()
                    }.toSet()
                } else {
                    ProtectedCommandAction.entries.filter { it.defaultProtected }.toSet()
                }
                BiometricGuardConfig(masterEnabled = master, protectedActions = set)
            }.getOrDefault(BiometricGuardConfig())
        }
    }
}

object BiometricCommandGuard {

    private const val TAG = "BiometricCommandGuard"
    private const val PREFS_NAME = "zio_biometric_guard"
    private const val KEY_CONFIG = "config_json"

    private var activityRef: WeakReference<Activity>? = null

    fun attachActivity(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    fun loadConfig(context: Context): BiometricGuardConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BiometricGuardConfig.fromJson(prefs.getString(KEY_CONFIG, null))
    }

    fun saveConfig(context: Context, config: BiometricGuardConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, config.toJson())
            .apply()
    }

    fun isProtected(config: BiometricGuardConfig, action: ProtectedCommandAction): Boolean =
        config.isProtected(action)

    fun canUseStrongOrDeviceCredential(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val hasDeviceLock = keyguard?.isDeviceSecure == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            if (bm != null) {
                val result = bm.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                if (result == BiometricManager.BIOMETRIC_SUCCESS) return true
            }
        }
        return hasDeviceLock && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    }

    fun authenticate(
        context: Context,
        action: ProtectedCommandAction,
        config: BiometricGuardConfig,
        reasonTitle: String,
        subtitle: String,
        onAuthorized: () -> Unit,
        onDenied: (String) -> Unit
    ) {
        if (!config.isProtected(action)) {
            onAuthorized()
            return
        }

        val activity = activityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        if (activity == null) {
            // Headless background or quick-service invocations cannot show a system biometric dialog
            if (!canUseStrongOrDeviceCredential(context)) {
                onAuthorized()
            } else {
                onDenied("Verification required on screen before running ${action.label}.")
            }
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !canUseStrongOrDeviceCredential(activity)) {
            // No device credential or biometric hardware enrolled -> allow graceful fallback
            onAuthorized()
            return
        }

        runCatching {
            val executor = ContextCompat.getMainExecutor(activity)
            val cancellationSignal = CancellationSignal()
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(reasonTitle)
                .setSubtitle(subtitle)
                .setDescription("Z.I.O Biometric Command Guard protects high-impact actions.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }

            val prompt = builder.build()
            prompt.authenticate(
                cancellationSignal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onAuthorized()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onDenied(errString?.toString().orEmpty().ifBlank { "Biometric verification cancelled." })
                    }

                    override fun onAuthenticationFailed() {
                        Log.w(TAG, "Biometric mismatch for ${action.name}")
                    }
                }
            )
        }.onFailure { err ->
            Log.w(TAG, "BiometricPrompt fallback: ${err.message}")
            onDenied("Unable to display biometric verification prompt.")
        }
    }
}
