package com.example.launcher.security

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

enum class PrivacyMode {
    NORMAL,
    DECOY,
}

enum class DisguiseIconPreset(
    val id: String,
    val label: String,
    val defaultName: String,
    val icon: ImageVector,
) {
    CALCULATOR("calc", "Calculator", "Calculator", Icons.Rounded.Calculate),
    NOTES("notes", "Notes", "Field Notes", Icons.Rounded.Description),
    CALENDAR("calendar", "Calendar", "Calendar", Icons.Rounded.CalendarToday),
    COMPASS("compass", "Compass", "Compass", Icons.Rounded.Explore),
    CLOCK("clock", "Clock", "Clock", Icons.Rounded.Schedule),
    FOLDER("folder", "Folder", "Utilities", Icons.Rounded.Folder),
    ;

    companion object {
        fun fromId(id: String?): DisguiseIconPreset =
            entries.firstOrNull { it.id == id } ?: CALCULATOR
    }
}

data class AppDisguise(
    val packageName: String,
    val customLabel: String,
    val iconPresetId: String = DisguiseIconPreset.CALCULATOR.id,
) {
    val preset: DisguiseIconPreset get() = DisguiseIconPreset.fromId(iconPresetId)
}

data class PrivacySuiteConfig(
    val decoyEnabled: Boolean = false,
    val decoyPinSaltBase64: String = "",
    val decoyPinHashBase64: String = "",
    val decoyAllowedPackages: Set<String> = emptySet(),
    val disguises: Map<String, AppDisguise> = emptyMap(),
    val notifPeekShieldEnabled: Boolean = false,
    val notifShieldPackages: Set<String> = emptySet(), // empty = shield ALL apps when enabled
    val flagSecureVault: Boolean = true,
    val flagSecureLauncher: Boolean = false,
    val recentsBlurCurtain: Boolean = true,
    val panicFlipEnabled: Boolean = false,
    val panicShakeEnabled: Boolean = false,
    val panicSensitivity: Float = 0.65f,
    val panicOpensDecoy: Boolean = false,
    val intruderLogEnabled: Boolean = true,
    val intruderSelfieEnabled: Boolean = false,
    val intruderAttemptThreshold: Int = 2,
) {
    val hasDecoyPin: Boolean
        get() = decoyPinSaltBase64.isNotBlank() && decoyPinHashBase64.isNotBlank()
}

/**
 * Strictly on-device Privacy Suite engine for VYOM Launcher.
 * Zero cloud uploads, zero network calls — excluded from Android auto-backup.
 */
object VyomPrivacyEngine {
    const val PREFS_NAME = "vyom_privacy_suite_prefs"

    private const val KEY_DECOY_ENABLED = "decoy_enabled"
    private const val KEY_DECOY_SALT = "decoy_pin_salt_b64"
    private const val KEY_DECOY_HASH = "decoy_pin_hash_b64"
    private const val KEY_DECOY_ALLOWED = "decoy_allowed_packages_json"
    private const val KEY_DISGUISES = "app_disguises_json"
    private const val KEY_NOTIF_SHIELD = "notif_peek_shield_enabled"
    private const val KEY_NOTIF_PACKAGES = "notif_shield_packages_json"
    private const val KEY_FLAG_SECURE_VAULT = "flag_secure_vault"
    private const val KEY_FLAG_SECURE_LAUNCHER = "flag_secure_launcher"
    private const val KEY_RECENTS_CURTAIN = "recents_blur_curtain"
    private const val KEY_PANIC_FLIP = "panic_flip_enabled"
    private const val KEY_PANIC_SHAKE = "panic_shake_enabled"
    private const val KEY_PANIC_SENSITIVITY = "panic_sensitivity"
    private const val KEY_PANIC_OPENS_DECOY = "panic_opens_decoy"
    private const val KEY_INTRUDER_LOG = "intruder_log_enabled"
    private const val KEY_INTRUDER_SELFIE = "intruder_selfie_enabled"
    private const val KEY_INTRUDER_THRESHOLD = "intruder_attempt_threshold"
    private const val KEY_UNREAD_INTRUDERS = "intruder_unread_count"

    private val _config = MutableStateFlow(PrivacySuiteConfig())
    val config: StateFlow<PrivacySuiteConfig> = _config.asStateFlow()

    private val _activeMode = MutableStateFlow(PrivacyMode.NORMAL)
    val activeMode: StateFlow<PrivacyMode> = _activeMode.asStateFlow()

    private val _panicEventCount = MutableStateFlow(0)
    val panicEventCount: StateFlow<Int> = _panicEventCount.asStateFlow()

    private val _unreadIntruderCount = MutableStateFlow(0)
    val unreadIntruderCount: StateFlow<Int> = _unreadIntruderCount.asStateFlow()

    private var loaded = false

    fun ensureLoaded(context: Context): PrivacySuiteConfig {
        if (loaded) return _config.value
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val decoyAllowed = decodeStringSet(prefs.getString(KEY_DECOY_ALLOWED, null))
        val notifPkgs = decodeStringSet(prefs.getString(KEY_NOTIF_PACKAGES, null))
        val disguises = decodeDisguises(prefs.getString(KEY_DISGUISES, null))

        val loadedConfig = PrivacySuiteConfig(
            decoyEnabled = prefs.getBoolean(KEY_DECOY_ENABLED, false),
            decoyPinSaltBase64 = prefs.getString(KEY_DECOY_SALT, "").orEmpty(),
            decoyPinHashBase64 = prefs.getString(KEY_DECOY_HASH, "").orEmpty(),
            decoyAllowedPackages = decoyAllowed,
            disguises = disguises,
            notifPeekShieldEnabled = prefs.getBoolean(KEY_NOTIF_SHIELD, false),
            notifShieldPackages = notifPkgs,
            flagSecureVault = prefs.getBoolean(KEY_FLAG_SECURE_VAULT, true),
            flagSecureLauncher = prefs.getBoolean(KEY_FLAG_SECURE_LAUNCHER, false),
            recentsBlurCurtain = prefs.getBoolean(KEY_RECENTS_CURTAIN, true),
            panicFlipEnabled = prefs.getBoolean(KEY_PANIC_FLIP, false),
            panicShakeEnabled = prefs.getBoolean(KEY_PANIC_SHAKE, false),
            panicSensitivity = prefs.getFloat(KEY_PANIC_SENSITIVITY, 0.65f).coerceIn(0.25f, 1.0f),
            panicOpensDecoy = prefs.getBoolean(KEY_PANIC_OPENS_DECOY, false),
            intruderLogEnabled = prefs.getBoolean(KEY_INTRUDER_LOG, true),
            intruderSelfieEnabled = prefs.getBoolean(KEY_INTRUDER_SELFIE, false),
            intruderAttemptThreshold = prefs.getInt(KEY_INTRUDER_THRESHOLD, 2).coerceIn(1, 5),
        )
        _config.value = loadedConfig
        _unreadIntruderCount.value = prefs.getInt(KEY_UNREAD_INTRUDERS, 0).coerceAtLeast(0)
        loaded = true
        return loadedConfig
    }

    private fun updateAndPersist(context: Context, transform: (PrivacySuiteConfig) -> PrivacySuiteConfig) {
        val next = transform(ensureLoaded(context))
        _config.value = next
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_DECOY_ENABLED, next.decoyEnabled)
            .putString(KEY_DECOY_SALT, next.decoyPinSaltBase64)
            .putString(KEY_DECOY_HASH, next.decoyPinHashBase64)
            .putString(KEY_DECOY_ALLOWED, encodeStringSet(next.decoyAllowedPackages))
            .putString(KEY_DISGUISES, encodeDisguises(next.disguises))
            .putBoolean(KEY_NOTIF_SHIELD, next.notifPeekShieldEnabled)
            .putString(KEY_NOTIF_PACKAGES, encodeStringSet(next.notifShieldPackages))
            .putBoolean(KEY_FLAG_SECURE_VAULT, next.flagSecureVault)
            .putBoolean(KEY_FLAG_SECURE_LAUNCHER, next.flagSecureLauncher)
            .putBoolean(KEY_RECENTS_CURTAIN, next.recentsBlurCurtain)
            .putBoolean(KEY_PANIC_FLIP, next.panicFlipEnabled)
            .putBoolean(KEY_PANIC_SHAKE, next.panicShakeEnabled)
            .putFloat(KEY_PANIC_SENSITIVITY, next.panicSensitivity)
            .putBoolean(KEY_PANIC_OPENS_DECOY, next.panicOpensDecoy)
            .putBoolean(KEY_INTRUDER_LOG, next.intruderLogEnabled)
            .putBoolean(KEY_INTRUDER_SELFIE, next.intruderSelfieEnabled)
            .putInt(KEY_INTRUDER_THRESHOLD, next.intruderAttemptThreshold)
            .apply()
    }

    // ── Decoy Guest Mode & Secret PIN ────────────────────────────────────────────────────────

    fun setDecoyPin(context: Context, rawPin: String): Boolean {
        val pin = rawPin.trim()
        if (pin.length < 4 || pin.length > 8 || !pin.all { it.isDigit() }) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        updateAndPersist(context) {
            it.copy(
                decoyEnabled = true,
                decoyPinSaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                decoyPinHashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
            )
        }
        return true
    }

    fun clearDecoyPin(context: Context) {
        updateAndPersist(context) {
            it.copy(
                decoyEnabled = false,
                decoyPinSaltBase64 = "",
                decoyPinHashBase64 = "",
            )
        }
        if (_activeMode.value == PrivacyMode.DECOY) {
            _activeMode.value = PrivacyMode.NORMAL
        }
    }

    fun verifyDecoyPin(rawPin: String, cfg: PrivacySuiteConfig = _config.value): Boolean {
        if (!cfg.decoyEnabled || !cfg.hasDecoyPin) return false
        val pin = rawPin.trim()
        if (pin.isEmpty()) return false
        return runCatching {
            val salt = Base64.decode(cfg.decoyPinSaltBase64, Base64.NO_WRAP)
            val expected = Base64.decode(cfg.decoyPinHashBase64, Base64.NO_WRAP)
            val actual = hashPin(pin, salt)
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    fun setDecoyEnabled(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(decoyEnabled = enabled) }
        if (!enabled && _activeMode.value == PrivacyMode.DECOY) {
            _activeMode.value = PrivacyMode.NORMAL
        }
    }

    fun toggleDecoyAllowedPackage(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        updateAndPersist(context) { cfg ->
            val next = if (packageName in cfg.decoyAllowedPackages) {
                cfg.decoyAllowedPackages - packageName
            } else {
                cfg.decoyAllowedPackages + packageName
            }
            cfg.copy(decoyAllowedPackages = next)
        }
    }

    fun activateDecoyMode() {
        VyomSecurityVault.clearAllUnlockSessions()
        VyomSecurityVault.lockVaultSession()
        _activeMode.value = PrivacyMode.DECOY
    }

    fun exitDecoyMode() {
        _activeMode.value = PrivacyMode.NORMAL
    }

    fun toggleDecoyMode() {
        if (_activeMode.value == PrivacyMode.DECOY) {
            exitDecoyMode()
        } else {
            activateDecoyMode()
        }
    }

    // ── Disguised App Icons & Labels ─────────────────────────────────────────────────────────

    fun setAppDisguise(context: Context, packageName: String, customLabel: String, preset: DisguiseIconPreset) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        val label = customLabel.trim().take(28).ifBlank { preset.defaultName }
        updateAndPersist(context) { cfg ->
            val next = cfg.disguises.toMutableMap()
            next[cleanPkg] = AppDisguise(cleanPkg, label, preset.id)
            cfg.copy(disguises = next)
        }
    }

    fun removeAppDisguise(context: Context, packageName: String) {
        updateAndPersist(context) { cfg ->
            cfg.copy(disguises = cfg.disguises - packageName)
        }
    }

    fun resolveDisguise(packageName: String, cfg: PrivacySuiteConfig = _config.value): AppDisguise? =
        if (_activeMode.value == PrivacyMode.DECOY) null else cfg.disguises[packageName]

    fun resolveDisplayLabel(packageName: String, fallbackLabel: String, cfg: PrivacySuiteConfig = _config.value): String =
        resolveDisguise(packageName, cfg)?.customLabel?.takeIf { it.isNotBlank() } ?: fallbackLabel

    // ── Notification Peek Shield ─────────────────────────────────────────────────────────────

    fun setNotifPeekShieldEnabled(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(notifPeekShieldEnabled = enabled) }
    }

    fun toggleNotifShieldPackage(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        updateAndPersist(context) { cfg ->
            val next = if (packageName in cfg.notifShieldPackages) {
                cfg.notifShieldPackages - packageName
            } else {
                cfg.notifShieldPackages + packageName
            }
            cfg.copy(notifShieldPackages = next)
        }
    }

    fun shouldRedactNotification(packageName: String, cfg: PrivacySuiteConfig = _config.value): Boolean {
        if (_activeMode.value == PrivacyMode.DECOY) return true
        if (!cfg.notifPeekShieldEnabled) return false
        return cfg.notifShieldPackages.isEmpty() || packageName in cfg.notifShieldPackages
    }

    // ── Anti-Screenshot & Recents Blur ───────────────────────────────────────────────────────

    fun setFlagSecureVault(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(flagSecureVault = enabled) }
    }

    fun setFlagSecureLauncher(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(flagSecureLauncher = enabled) }
    }

    fun setRecentsBlurCurtain(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(recentsBlurCurtain = enabled) }
    }

    // ── Panic Lock Gesture ───────────────────────────────────────────────────────────────────

    fun setPanicFlipEnabled(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(panicFlipEnabled = enabled) }
    }

    fun setPanicShakeEnabled(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(panicShakeEnabled = enabled) }
    }

    fun setPanicSensitivity(context: Context, sensitivity: Float) {
        updateAndPersist(context) { it.copy(panicSensitivity = sensitivity.coerceIn(0.25f, 1.0f)) }
    }

    fun setPanicOpensDecoy(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(panicOpensDecoy = enabled) }
    }

    fun triggerPanicLock(context: Context) {
        val cfg = ensureLoaded(context)
        VyomSecurityVault.clearAllUnlockSessions()
        VyomSecurityVault.lockVaultSession(context)
        if (cfg.panicOpensDecoy && cfg.decoyEnabled) {
            _activeMode.value = PrivacyMode.DECOY
        }
        _panicEventCount.value = _panicEventCount.value + 1
        triggerSubtleHaptic(context)
    }

    // ── Intruder Audit Settings & Unread Counter ─────────────────────────────────────────────

    fun setIntruderLogEnabled(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(intruderLogEnabled = enabled) }
    }

    fun setIntruderSelfieEnabled(context: Context, enabled: Boolean) {
        updateAndPersist(context) { it.copy(intruderSelfieEnabled = enabled) }
    }

    fun setIntruderAttemptThreshold(context: Context, threshold: Int) {
        updateAndPersist(context) { it.copy(intruderAttemptThreshold = threshold.coerceIn(1, 5)) }
    }

    fun incrementUnreadIntruders(context: Context) {
        val next = (_unreadIntruderCount.value + 1).coerceAtMost(99)
        _unreadIntruderCount.value = next
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_UNREAD_INTRUDERS, next)
            .apply()
    }

    fun markIntrudersRead(context: Context) {
        _unreadIntruderCount.value = 0
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_UNREAD_INTRUDERS, 0)
            .apply()
    }

    // ── Internal Helpers ─────────────────────────────────────────────────────────────────────

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(pin.toByteArray(StandardCharsets.UTF_8))
        return digest.digest()
    }

    private fun triggerSubtleHaptic(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(45L)
            }
        }
    }

    private fun encodeStringSet(values: Set<String>): String =
        JSONArray().apply { values.sorted().forEach { put(it) } }.toString()

    private fun decodeStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptySet())
    }

    private fun encodeDisguises(map: Map<String, AppDisguise>): String {
        val arr = JSONArray()
        map.values.sortedBy { it.packageName }.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("pkg", d.packageName)
                    put("label", d.customLabel)
                    put("icon", d.iconPresetId)
                },
            )
        }
        return arr.toString()
    }

    private fun decodeDisguises(raw: String?): Map<String, AppDisguise> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("pkg").trim()
                    if (pkg.isEmpty()) continue
                    val label = obj.optString("label").trim()
                    val icon = obj.optString("icon", DisguiseIconPreset.CALCULATOR.id)
                    put(pkg, AppDisguise(pkg, label.ifBlank { DisguiseIconPreset.fromId(icon).defaultName }, icon))
                }
            }
        }.getOrDefault(emptyMap())
    }
}
