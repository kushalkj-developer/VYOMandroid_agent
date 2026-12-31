package com.example.launcher.theme

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import com.example.accessibility.ZioGestureAccessibilityService
import com.example.admin.JarvisDeviceAdminManager
import com.example.system.EverydayDeviceActions
import com.example.system.JarvisDeviceCapabilities
import com.example.system.SettingsPanelTarget

data class PseudoOsBatteryInfo(
    val percent: Int,
    val isCharging: Boolean,
)

/**
 * Clean adapter connecting Pseudo-OS Control Centre, Notification Shade, Power Menu, and
 * Edge Panel directly to VYOM's existing platform services without duplicating services or
 * faking root capabilities.
 */
object PseudoOsPlatformBridge {

    fun readBattery(context: Context): PseudoOsBatteryInfo {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return PseudoOsBatteryInfo(percent = pct, isCharging = charging)
    }

    fun readMediaVolumePercent(context: Context): Int =
        runCatching { JarvisDeviceCapabilities(context).currentVolumePercent() }.getOrDefault(50)

    fun setMediaVolumePercent(context: Context, percent: Int): Int =
        runCatching { JarvisDeviceCapabilities(context).setMediaVolumePercent(percent.coerceIn(0, 100)) }
            .getOrDefault(percent.coerceIn(0, 100))

    fun readRingMode(context: Context): Int = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
    }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)

    fun readBrightnessFraction(context: Context): Float {
        return runCatching {
            val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 140)
            (raw / 255f).coerceIn(0.05f, 1f)
        }.getOrDefault(0.55f)
    }

    fun isTorchAvailable(context: Context): Boolean =
        runCatching { JarvisDeviceAdminManager(context).isTorchHardwareAvailable() }.getOrDefault(false)

    fun toggleTorch(context: Context, enable: Boolean): Result<Boolean> =
        JarvisDeviceAdminManager(context).setTorchEnabled(enable)

    fun lockDeviceNow(context: Context): Boolean =
        JarvisDeviceAdminManager(context).lockDeviceNow()

    fun openDeviceAdminSettings(context: Context): Boolean =
        startSafely(context, JarvisDeviceAdminManager(context).buildActivationIntent())

    fun openWifiPanel(context: Context): Boolean =
        runCatching { JarvisDeviceCapabilities(context).openWifiPanel() }.getOrDefault(false)

    fun openBluetoothSettings(context: Context): Boolean =
        runCatching { JarvisDeviceCapabilities(context).openBluetoothSettings() }.getOrDefault(false)

    fun openMobileDataSettings(context: Context): Boolean =
        startSafely(context, Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) ||
            startSafely(context, Intent(Settings.ACTION_WIRELESS_SETTINGS))

    fun openAirplaneSettings(context: Context): Boolean =
        startSafely(context, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))

    fun openDndSettings(context: Context): Boolean =
        startSafely(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) ||
            EverydayDeviceActions.openSystemSettings(context, SettingsPanelTarget.SOUND)

    fun openDisplaySettings(context: Context): Boolean =
        EverydayDeviceActions.openSystemSettings(context, SettingsPanelTarget.DISPLAY)

    fun openSoundSettings(context: Context): Boolean =
        EverydayDeviceActions.openSystemSettings(context, SettingsPanelTarget.SOUND)

    fun openBatterySettings(context: Context): Boolean =
        EverydayDeviceActions.openSystemSettings(context, SettingsPanelTarget.BATTERY)

    fun openSystemSettings(context: Context): Boolean =
        EverydayDeviceActions.openSystemSettings(context, SettingsPanelTarget.MAIN)

    fun openLocationSettings(context: Context): Boolean =
        startSafely(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

    fun openCamera(context: Context, selfie: Boolean = false): Boolean =
        EverydayDeviceActions.openCameraCapture(context, selfie)

    fun performBack(): Boolean = ZioGestureAccessibilityService.performBack()

    fun performHome(): Boolean = ZioGestureAccessibilityService.performHome()

    fun performRecents(): Boolean = ZioGestureAccessibilityService.performRecents()

    fun performSystemNotifications(): Boolean = ZioGestureAccessibilityService.performNotifications()

    fun performSystemQuickSettings(): Boolean = ZioGestureAccessibilityService.performQuickSettings()

    fun performTakeScreenshot(): Boolean = ZioGestureAccessibilityService.performTakeScreenshot()

    fun performPowerDialog(): Boolean = ZioGestureAccessibilityService.performPowerDialog()

    private fun startSafely(context: Context, intent: Intent): Boolean = runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
