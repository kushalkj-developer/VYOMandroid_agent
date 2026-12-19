package com.example.admin

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class LockComplexityLevel {
    HIGH,
    MEDIUM,
    LOW,
    NONE,
    SECURED_LEGACY,
}

enum class EncryptionState {
    ACTIVE,
    PER_USER,
    INACTIVE,
    UNSUPPORTED,
}

data class DeviceSecuritySnapshot(
    val isAdminActive: Boolean = false,
    val failedUnlockCount: Int = 0,
    val lastFailedAttemptMs: Long = 0L,
    val pendingIntrusionAlert: Boolean = false,
    val lockComplexity: LockComplexityLevel = LockComplexityLevel.NONE,
    val encryptionState: EncryptionState = EncryptionState.UNSUPPORTED,
    val adminActivatedAtMs: Long = 0L,
    val lastLockedAtMs: Long = 0L,
    val torchAvailable: Boolean = false,
    val torchOn: Boolean = false,
)

object DeviceAdminEvents {
    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    fun notifyChanged() {
        _changes.tryEmit(Unit)
    }
}

object JarvisAdminPrefs {
    private const val PREFS_NAME = "jarvis_admin_security_prefs"
    private const val KEY_FAILED_COUNT = "failed_unlock_count"
    private const val KEY_LAST_FAILED_MS = "last_failed_unlock_ms"
    private const val KEY_PENDING_INTRUSION = "pending_intrusion_alert"
    private const val KEY_ADMIN_ENABLED_MS = "admin_enabled_ms"
    private const val KEY_LAST_LOCKED_MS = "last_locked_ms"
    private const val KEY_LAST_UNLOCK_MS = "last_unlock_ms"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun recordFailedAttempt(context: Context, timestampMs: Long) {
        val p = prefs(context)
        val count = p.getInt(KEY_FAILED_COUNT, 0) + 1
        p.edit()
            .putInt(KEY_FAILED_COUNT, count)
            .putLong(KEY_LAST_FAILED_MS, timestampMs)
            .putBoolean(KEY_PENDING_INTRUSION, true)
            .apply()
    }

    fun recordSuccessfulUnlock(context: Context, timestampMs: Long) {
        prefs(context).edit()
            .putLong(KEY_LAST_UNLOCK_MS, timestampMs)
            .apply()
    }

    fun acknowledgeIntrusionBriefing(context: Context) {
        prefs(context).edit().putBoolean(KEY_PENDING_INTRUSION, false).apply()
    }

    fun clearFailedLog(context: Context) {
        prefs(context).edit()
            .putInt(KEY_FAILED_COUNT, 0)
            .putLong(KEY_LAST_FAILED_MS, 0L)
            .putBoolean(KEY_PENDING_INTRUSION, false)
            .apply()
    }

    fun setAdminEnabledTimestamp(context: Context, timestampMs: Long) {
        prefs(context).edit().putLong(KEY_ADMIN_ENABLED_MS, timestampMs).apply()
    }

    fun setLastLockedTimestamp(context: Context, timestampMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_LOCKED_MS, timestampMs).apply()
    }

    fun clearOnDeactivate(context: Context) {
        prefs(context).edit()
            .putLong(KEY_ADMIN_ENABLED_MS, 0L)
            .apply()
    }

    fun getFailedCount(context: Context): Int = prefs(context).getInt(KEY_FAILED_COUNT, 0)
    fun getLastFailedMs(context: Context): Long = prefs(context).getLong(KEY_LAST_FAILED_MS, 0L)
    fun hasPendingIntrusionAlert(context: Context): Boolean = prefs(context).getBoolean(KEY_PENDING_INTRUSION, false)
    fun getAdminEnabledMs(context: Context): Long = prefs(context).getLong(KEY_ADMIN_ENABLED_MS, 0L)
    fun getLastLockedMs(context: Context): Long = prefs(context).getLong(KEY_LAST_LOCKED_MS, 0L)
}

/**
 * Coordinates Android DevicePolicyManager capabilities, security audits,
 * battery telemetry, and safe hardware torch utilities for J.A.R.V.I.S.
 */
class JarvisDeviceAdminManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val dpm: DevicePolicyManager? =
        appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    private val adminComponent = ComponentName(appContext, JarvisDeviceAdminReceiver::class.java)

    @Volatile
    private var torchEnabled: Boolean = false

    fun isAdminActive(): Boolean {
        return try {
            dpm?.isAdminActive(adminComponent) == true
        } catch (_: Exception) {
            false
        }
    }

    fun buildActivationIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                appContext.getString(R.string.device_admin_explanation),
            )
        }
    }

    fun buildUpgradeLockIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                putExtra(
                    DevicePolicyManager.EXTRA_PASSWORD_COMPLEXITY,
                    DevicePolicyManager.PASSWORD_COMPLEXITY_MEDIUM,
                )
            }
        }
    }

    fun buildDeviceAdminSettingsIntent(): Intent {
        return Intent(Settings.ACTION_SECURITY_SETTINGS)
    }

    fun deactivateAdmin(): Boolean {
        if (!isAdminActive()) return false
        return try {
            dpm?.removeActiveAdmin(adminComponent)
            JarvisAdminPrefs.clearOnDeactivate(appContext)
            DeviceAdminEvents.notifyChanged()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun lockDeviceNow(): Boolean {
        if (!isAdminActive()) return false
        return try {
            dpm?.lockNow()
            JarvisAdminPrefs.setLastLockedTimestamp(appContext, System.currentTimeMillis())
            DeviceAdminEvents.notifyChanged()
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun clearFailedAttemptLog() {
        JarvisAdminPrefs.clearFailedLog(appContext)
        DeviceAdminEvents.notifyChanged()
    }

    fun acknowledgeIntrusionAlert() {
        JarvisAdminPrefs.acknowledgeIntrusionBriefing(appContext)
        DeviceAdminEvents.notifyChanged()
    }

    fun setTorchEnabled(enable: Boolean): Result<Boolean> {
        val camManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return Result.failure(IllegalStateException("Camera service unavailable"))
        return try {
            val flashCameraId = camManager.cameraIdList.firstOrNull { id ->
                val chars = camManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return Result.failure(IllegalStateException("No flashlight hardware detected"))

            camManager.setTorchMode(flashCameraId, enable)
            torchEnabled = enable
            DeviceAdminEvents.notifyChanged()
            Result.success(enable)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun isTorchHardwareAvailable(): Boolean {
        val camManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        return try {
            camManager.cameraIdList.any { id ->
                camManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun getBatteryReport(): Pair<Int, Boolean> {
        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: -1
        val charging = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            bm?.isCharging == true
        } else {
            false
        }
        return pct to charging
    }

    fun getSecuritySnapshot(): DeviceSecuritySnapshot {
        val adminActive = isAdminActive()
        val complexity = readLockComplexity()
        val encryption = readEncryptionState()
        return DeviceSecuritySnapshot(
            isAdminActive = adminActive,
            failedUnlockCount = JarvisAdminPrefs.getFailedCount(appContext),
            lastFailedAttemptMs = JarvisAdminPrefs.getLastFailedMs(appContext),
            pendingIntrusionAlert = JarvisAdminPrefs.hasPendingIntrusionAlert(appContext),
            lockComplexity = complexity,
            encryptionState = encryption,
            adminActivatedAtMs = JarvisAdminPrefs.getAdminEnabledMs(appContext),
            lastLockedAtMs = JarvisAdminPrefs.getLastLockedMs(appContext),
            torchAvailable = isTorchHardwareAvailable(),
            torchOn = torchEnabled,
        )
    }

    private fun readLockComplexity(): LockComplexityLevel {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && dpm != null) {
            return try {
                when (dpm.passwordComplexity) {
                    DevicePolicyManager.PASSWORD_COMPLEXITY_HIGH -> LockComplexityLevel.HIGH
                    DevicePolicyManager.PASSWORD_COMPLEXITY_MEDIUM -> LockComplexityLevel.MEDIUM
                    DevicePolicyManager.PASSWORD_COMPLEXITY_LOW -> LockComplexityLevel.LOW
                    else -> LockComplexityLevel.NONE
                }
            } catch (_: SecurityException) {
                readKeyguardFallback()
            } catch (_: Exception) {
                readKeyguardFallback()
            }
        }
        return readKeyguardFallback()
    }

    private fun readKeyguardFallback(): LockComplexityLevel {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return if (km?.isDeviceSecure == true) {
            LockComplexityLevel.SECURED_LEGACY
        } else {
            LockComplexityLevel.NONE
        }
    }

    @Suppress("DEPRECATION")
    private fun readEncryptionState(): EncryptionState {
        val status = try {
            dpm?.storageEncryptionStatus ?: DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED
        } catch (_: Exception) {
            DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED
        }
        return when (status) {
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> EncryptionState.ACTIVE
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> EncryptionState.PER_USER
            DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE,
            DevicePolicyManager.ENCRYPTION_STATUS_ACTIVATING,
            -> EncryptionState.INACTIVE
            else -> EncryptionState.UNSUPPORTED
        }
    }
}
