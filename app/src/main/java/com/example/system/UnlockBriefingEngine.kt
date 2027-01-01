package com.example.system

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.admin.JarvisAdminPrefs
import com.example.launcher.security.IntruderAuditVault
import com.example.launcher.security.PrivacyMode
import com.example.launcher.security.VyomPrivacyEngine
import com.example.voice.JarvisTtsEngine
import com.example.voice.WakeWordContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

enum class BriefingWindowSlot(
    val id: String,
    val label: String,
    val defaultStartHour: Int,
    val defaultEndHour: Int,
    val greeting: String,
) {
    MORNING("morning", "Morning", 5, 6, "Good morning"),
    AFTERNOON("afternoon", "Afternoon", 12, 14, "Good afternoon"),
    EVENING("evening", "Evening", 17, 18, "Good evening"),
    NIGHT("night", "Night", 21, 22, "Good night"),
}

enum class UnlockTriggerMode(val label: String) {
    SCREEN_ON_OR_UNLOCK("Screen-on or unlock"),
    UNLOCK_ONLY("Unlock only"),
    SCREEN_ON_ONLY("Screen-on only"),
    ;

    companion object {
        fun fromName(name: String?): UnlockTriggerMode =
            entries.firstOrNull { it.name == name } ?: SCREEN_ON_OR_UNLOCK
    }
}

data class BriefingWindowConfig(
    val enabled: Boolean = true,
    val startHour: Int,
    val startMinute: Int = 0,
    val endHour: Int,
    val endMinute: Int = 0,
) {
    fun containsMinuteOfDay(minuteOfDay: Int): Boolean {
        val start = startHour.coerceIn(0, 23) * 60 + startMinute.coerceIn(0, 59)
        val end = endHour.coerceIn(0, 23) * 60 + endMinute.coerceIn(0, 59)
        return when {
            start == end -> false
            start < end -> minuteOfDay in start until end
            else -> minuteOfDay >= start || minuteOfDay < end
        }
    }

    fun formattedRange(): String =
        "${formatClock(startHour, startMinute)} – ${formatClock(endHour, endMinute)}"

    companion object {
        fun formatClock(hour24: Int, minute: Int): String {
            val h = hour24.coerceIn(0, 23)
            val m = minute.coerceIn(0, 59)
            val amPm = if (h < 12) "AM" else "PM"
            val h12 = when {
                h == 0 -> 12
                h > 12 -> h - 12
                else -> h
            }
            return if (m == 0) "$h12 $amPm" else String.format(Locale.US, "%d:%02d %s", h12, m, amPm)
        }
    }
}

data class UnlockBriefingConfig(
    val masterEnabled: Boolean = true,
    val triggerMode: UnlockTriggerMode = UnlockTriggerMode.SCREEN_ON_OR_UNLOCK,
    val windows: Map<BriefingWindowSlot, BriefingWindowConfig> = defaultWindows(),
    val includeNotifications: Boolean = true,
    val includeSecurityAlerts: Boolean = true,
    val includeWeather: Boolean = true,
    val includePhoneStatus: Boolean = true,
    val skipSpeechInSilentMode: Boolean = true,
    val respectPrivacyShield: Boolean = true,
) {
    companion object {
        fun defaultWindows(): Map<BriefingWindowSlot, BriefingWindowConfig> =
            BriefingWindowSlot.entries.associateWith { slot ->
                BriefingWindowConfig(
                    enabled = true,
                    startHour = slot.defaultStartHour,
                    startMinute = 0,
                    endHour = slot.defaultEndHour,
                    endMinute = 0,
                )
            }
    }
}

data class UnlockBriefingState(
    val config: UnlockBriefingConfig = UnlockBriefingConfig(),
    val firedTodaySlots: Set<BriefingWindowSlot> = emptySet(),
    val activeSlotNow: BriefingWindowSlot? = null,
    val lastBriefingSlot: BriefingWindowSlot? = null,
    val lastBriefingText: String = "",
    val lastBriefingTimestampMs: Long = 0L,
    val userCity: String = "",
    val isSpeaking: Boolean = false,
)

private enum class TriggerKind { SCREEN_ON, USER_UNLOCK, APP_OPEN }

/**
 * Delivers a spoken + readable briefing strictly ONCE per day on the user's first screen-on
 * or unlock inside each customizable time window (default: Morning 5–6, Afternoon 12–2,
 * Evening 5–6, Night 9–10).
 *
 * Uses strictly real on-device state (notifications, Device Admin + Vault wrong-password counts,
 * live Open-Meteo weather with cached fallback, battery, network, ringer/DND, storage).
 */
object UnlockBriefingEngine {
    private const val TAG = "UnlockBriefingEngine"
    private const val PREFS_NAME = "vyom_unlock_briefing_prefs"
    private const val CHANNEL_ID = "vyom_unlock_briefing"
    private const val NOTIFICATION_ID = 4109

    private const val KEY_MASTER_ENABLED = "master_enabled"
    private const val KEY_TRIGGER_MODE = "trigger_mode"
    private const val KEY_INC_NOTIFS = "inc_notifs"
    private const val KEY_INC_SECURITY = "inc_security"
    private const val KEY_INC_WEATHER = "inc_weather"
    private const val KEY_INC_PHONE_STATUS = "inc_phone_status"
    private const val KEY_SKIP_SILENT = "skip_silent"
    private const val KEY_RESPECT_PRIVACY = "respect_privacy"

    private const val KEY_LAST_BRIEFING_TEXT = "last_briefing_text"
    private const val KEY_LAST_BRIEFING_SLOT = "last_briefing_slot"
    private const val KEY_LAST_BRIEFING_TS = "last_briefing_ts"

    private const val KEY_WEATHER_CACHE_CITY = "weather_cache_city"
    private const val KEY_WEATHER_CACHE_DESC = "weather_cache_desc"
    private const val KEY_WEATHER_CACHE_TEMP = "weather_cache_temp"
    private const val KEY_WEATHER_CACHE_HIGH = "weather_cache_high"
    private const val KEY_WEATHER_CACHE_LOW = "weather_cache_low"
    private const val KEY_WEATHER_CACHE_TS = "weather_cache_ts"
    private const val WEATHER_CACHE_MAX_AGE_MS = 6L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val inFlight = AtomicBoolean(false)

    @Volatile
    private var loaded = false

    @Volatile
    private var activeTts: JarvisTtsEngine? = null

    @Volatile
    private var ttsTimeoutRunnable: Runnable? = null

    private val _state = MutableStateFlow(UnlockBriefingState())
    val state: StateFlow<UnlockBriefingState> = _state.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun appPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)

    private fun todayKey(now: Calendar = Calendar.getInstance()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.time)

    fun ensureLoaded(context: Context): UnlockBriefingConfig {
        val ctx = context.applicationContext
        val p = prefs(ctx)
        val windows = BriefingWindowSlot.entries.associateWith { slot ->
            BriefingWindowConfig(
                enabled = p.getBoolean("win_${slot.id}_enabled", true),
                startHour = p.getInt("win_${slot.id}_sh", slot.defaultStartHour).coerceIn(0, 23),
                startMinute = p.getInt("win_${slot.id}_sm", 0).coerceIn(0, 59),
                endHour = p.getInt("win_${slot.id}_eh", slot.defaultEndHour).coerceIn(0, 23),
                endMinute = p.getInt("win_${slot.id}_em", 0).coerceIn(0, 59),
            )
        }
        val cfg = UnlockBriefingConfig(
            masterEnabled = p.getBoolean(KEY_MASTER_ENABLED, true),
            triggerMode = UnlockTriggerMode.fromName(p.getString(KEY_TRIGGER_MODE, null)),
            windows = windows,
            includeNotifications = p.getBoolean(KEY_INC_NOTIFS, true),
            includeSecurityAlerts = p.getBoolean(KEY_INC_SECURITY, true),
            includeWeather = p.getBoolean(KEY_INC_WEATHER, true),
            includePhoneStatus = p.getBoolean(KEY_INC_PHONE_STATUS, true),
            skipSpeechInSilentMode = p.getBoolean(KEY_SKIP_SILENT, true),
            respectPrivacyShield = p.getBoolean(KEY_RESPECT_PRIVACY, true),
        )
        val today = todayKey()
        val fired = BriefingWindowSlot.entries
            .filter { p.getString("last_fired_${it.id}", "") == today }
            .toSet()
        val lastSlot = p.getString(KEY_LAST_BRIEFING_SLOT, null)
            ?.let { id -> BriefingWindowSlot.entries.firstOrNull { it.id == id } }
        val city = appPrefs(ctx).getString("persona_user_city", "").orEmpty().trim()
        loaded = true
        _state.update {
            it.copy(
                config = cfg,
                firedTodaySlots = fired,
                activeSlotNow = findMatchingSlot(cfg),
                lastBriefingSlot = lastSlot,
                lastBriefingText = p.getString(KEY_LAST_BRIEFING_TEXT, "").orEmpty(),
                lastBriefingTimestampMs = p.getLong(KEY_LAST_BRIEFING_TS, 0L),
                userCity = city,
            )
        }
        return cfg
    }

    fun refreshStatus(context: Context) {
        ensureLoaded(context)
    }

    fun updateConfig(context: Context, transform: (UnlockBriefingConfig) -> UnlockBriefingConfig) {
        val ctx = context.applicationContext
        val current = if (loaded) _state.value.config else ensureLoaded(ctx)
        val next = transform(current)
        val editor = prefs(ctx).edit()
            .putBoolean(KEY_MASTER_ENABLED, next.masterEnabled)
            .putString(KEY_TRIGGER_MODE, next.triggerMode.name)
            .putBoolean(KEY_INC_NOTIFS, next.includeNotifications)
            .putBoolean(KEY_INC_SECURITY, next.includeSecurityAlerts)
            .putBoolean(KEY_INC_WEATHER, next.includeWeather)
            .putBoolean(KEY_INC_PHONE_STATUS, next.includePhoneStatus)
            .putBoolean(KEY_SKIP_SILENT, next.skipSpeechInSilentMode)
            .putBoolean(KEY_RESPECT_PRIVACY, next.respectPrivacyShield)
        BriefingWindowSlot.entries.forEach { slot ->
            val w = next.windows[slot] ?: BriefingWindowConfig(
                enabled = true,
                startHour = slot.defaultStartHour,
                startMinute = 0,
                endHour = slot.defaultEndHour,
                endMinute = 0,
            )
            editor
                .putBoolean("win_${slot.id}_enabled", w.enabled)
                .putInt("win_${slot.id}_sh", w.startHour.coerceIn(0, 23))
                .putInt("win_${slot.id}_sm", w.startMinute.coerceIn(0, 59))
                .putInt("win_${slot.id}_eh", w.endHour.coerceIn(0, 23))
                .putInt("win_${slot.id}_em", w.endMinute.coerceIn(0, 59))
        }
        editor.apply()
        _state.update {
            it.copy(
                config = next,
                activeSlotNow = findMatchingSlot(next),
            )
        }
    }

    fun updateUserCity(context: Context, rawCity: String) {
        val ctx = context.applicationContext
        val clean = rawCity.trim()
        appPrefs(ctx).edit().putString("persona_user_city", clean).apply()
        _state.update { it.copy(userCity = clean) }
    }

    fun resetTodayLocks(context: Context) {
        val ctx = context.applicationContext
        val editor = prefs(ctx).edit()
        BriefingWindowSlot.entries.forEach { slot ->
            editor.remove("last_fired_${slot.id}")
        }
        editor.apply()
        _state.update { it.copy(firedTodaySlots = emptySet()) }
    }

    fun onScreenOn(context: Context) {
        handleTrigger(context.applicationContext, TriggerKind.SCREEN_ON)
    }

    fun onUserUnlocked(context: Context) {
        handleTrigger(context.applicationContext, TriggerKind.USER_UNLOCK)
    }

    fun onAppOpenedOrResumed(context: Context) {
        val ctx = context.applicationContext
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isKeyguardLocked == true) return
        handleTrigger(ctx, TriggerKind.APP_OPEN)
    }

    /**
     * Immediately builds, displays, and speaks a preview briefing for [slot] without
     * marking that window as consumed for today.
     */
    fun testSpeakBriefing(context: Context, slot: BriefingWindowSlot, onDone: ((String) -> Unit)? = null) {
        val ctx = context.applicationContext
        val cfg = ensureLoaded(ctx)
        scope.launch {
            val text = buildBriefingReport(ctx, slot, cfg)
            val nowMs = System.currentTimeMillis()
            saveLastPreview(ctx, slot, text, nowMs)
            postBriefingNotification(ctx, slot, text)
            if (!shouldMuteSpeech(ctx, cfg)) {
                speakOut(ctx, text)
            }
            mainHandler.post { onDone?.invoke(text) }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            ttsTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            ttsTimeoutRunnable = null
            activeTts?.stop()
            activeTts?.shutdown()
            activeTts = null
            _state.update { it.copy(isSpeaking = false) }
        }
    }

    fun findMatchingSlot(
        config: UnlockBriefingConfig,
        now: Calendar = Calendar.getInstance(),
    ): BriefingWindowSlot? {
        val minuteOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return BriefingWindowSlot.entries.firstOrNull { slot ->
            val win = config.windows[slot] ?: return@firstOrNull false
            win.enabled && win.containsMinuteOfDay(minuteOfDay)
        }
    }

    private fun handleTrigger(ctx: Context, kind: TriggerKind) {
        val cfg = ensureLoaded(ctx)
        if (!cfg.masterEnabled) return

        val allowedByMode = when (cfg.triggerMode) {
            UnlockTriggerMode.SCREEN_ON_OR_UNLOCK -> true
            UnlockTriggerMode.UNLOCK_ONLY -> kind == TriggerKind.USER_UNLOCK || kind == TriggerKind.APP_OPEN
            UnlockTriggerMode.SCREEN_ON_ONLY -> kind == TriggerKind.SCREEN_ON || kind == TriggerKind.APP_OPEN
        }
        if (!allowedByMode) return

        val now = Calendar.getInstance()
        val slot = findMatchingSlot(cfg, now) ?: return
        val today = todayKey(now)
        val p = prefs(ctx)
        if (p.getString("last_fired_${slot.id}", "") == today) {
            return
        }

        if (!inFlight.compareAndSet(false, true)) return
        // Reserve this slot immediately so rapid SCREEN_ON + USER_PRESENT pairs never double-fire.
        p.edit().putString("last_fired_${slot.id}", today).apply()
        _state.update { it.copy(firedTodaySlots = it.firedTodaySlots + slot, activeSlotNow = slot) }

        scope.launch {
            try {
                val report = buildBriefingReport(ctx, slot, cfg)
                val nowMs = System.currentTimeMillis()
                saveLastPreview(ctx, slot, report, nowMs)
                postBriefingNotification(ctx, slot, report)
                if (!shouldMuteSpeech(ctx, cfg)) {
                    speakOut(ctx, report)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unlock briefing failed: ${t.message}")
            } finally {
                inFlight.set(false)
            }
        }
    }

    private fun saveLastPreview(ctx: Context, slot: BriefingWindowSlot, text: String, nowMs: Long) {
        prefs(ctx).edit()
            .putString(KEY_LAST_BRIEFING_SLOT, slot.id)
            .putString(KEY_LAST_BRIEFING_TEXT, text)
            .putLong(KEY_LAST_BRIEFING_TS, nowMs)
            .apply()
        _state.update {
            it.copy(
                lastBriefingSlot = slot,
                lastBriefingText = text,
                lastBriefingTimestampMs = nowMs,
            )
        }
    }

    private suspend fun buildBriefingReport(
        ctx: Context,
        slot: BriefingWindowSlot,
        cfg: UnlockBriefingConfig,
    ): String {
        VyomPrivacyEngine.ensureLoaded(ctx)
        val privacyMode = VyomPrivacyEngine.activeMode.value
        val isDecoy = privacyMode == PrivacyMode.DECOY
        val p = appPrefs(ctx)
        val etiquette = RespectEtiquetteEngine.loadConfig(p)
        val userName = p.getString("persona_user_name", "").orEmpty().trim()
        val honorific = RespectEtiquetteEngine.effectiveHonorific(etiquette)
        val address = when {
            userName.isNotBlank() -> userName
            honorific.isNotBlank() -> honorific
            else -> ""
        }

        val now = Date()
        val timeText = SimpleDateFormat("h:mm a", Locale.US).format(now)
        val dayText = SimpleDateFormat("EEEE", Locale.US).format(now)
        val parts = mutableListOf<String>()

        parts.add(
            if (address.isNotEmpty()) {
                "${slot.greeting}, $address. It is $timeText on $dayText."
            } else {
                "${slot.greeting}. It is $timeText on $dayText."
            },
        )

        if (cfg.includeSecurityAlerts && !isDecoy) {
            parts.add(buildSecuritySummary(ctx))
        }

        if (cfg.includeNotifications) {
            parts.add(buildNotificationSummary(cfg, isDecoy))
        }

        if (cfg.includeWeather) {
            buildWeatherSummary(ctx)?.let { parts.add(it) }
        }

        if (cfg.includePhoneStatus) {
            parts.add(buildPhoneStatusSummary(ctx))
        }

        return parts.joinToString(" ")
    }

    private suspend fun buildSecuritySummary(ctx: Context): String {
        val deviceFailed = JarvisAdminPrefs.getFailedCount(ctx)
        val deviceLastMs = JarvisAdminPrefs.getLastFailedMs(ctx)
        val vaultEntries = runCatching { IntruderAuditVault.loadEntries(ctx) }.getOrDefault(emptyList())
        val unreadVaultCount = VyomPrivacyEngine.unreadIntruderCount.value

        val totalAlerts = deviceFailed + unreadVaultCount
        if (totalAlerts == 0) {
            val allVaultCount = vaultEntries.size
            return if (allVaultCount > 0) {
                "Security is clear right now, with $allVaultCount older vault alert${if (allVaultCount == 1) "" else "s"} in history."
            } else {
                "Security is clear with zero wrong password attempts."
            }
        }

        val details = mutableListOf<String>()
        if (deviceFailed > 0) {
            val timeNote = if (deviceLastMs > 0L) {
                " (last at ${SimpleDateFormat("h:mm a", Locale.US).format(Date(deviceLastMs))})"
            } else {
                ""
            }
            details.add("$deviceFailed wrong device password attempt${if (deviceFailed == 1) "" else "s"}$timeNote")
        }
        if (unreadVaultCount > 0) {
            val latest = vaultEntries.firstOrNull()
            val surface = latest?.surfaceLabel?.takeIf { it.isNotBlank() }?.let { " on $it" }.orEmpty()
            val selfieNote = if (latest?.hasEncryptedPhoto == true) " with intruder selfie captured" else ""
            details.add("$unreadVaultCount failed Vault or App Lock attempt${if (unreadVaultCount == 1) "" else "s"}$surface$selfieNote")
        }
        return "Security alert: ${details.joinToString(" and ")}."
    }

    private fun buildNotificationSummary(cfg: UnlockBriefingConfig, isDecoy: Boolean): String {
        if (isDecoy) {
            return "No new notifications."
        }
        val items = NotificationFeedStore.items.value
        if (items.isEmpty()) {
            return "You have no unread notifications."
        }
        val count = items.size
        val anyRedacted = cfg.respectPrivacyShield &&
            items.any { VyomPrivacyEngine.shouldRedactNotification(it.packageName) }
        if (anyRedacted) {
            return "You have $count protected notification${if (count == 1) "" else "s"}. Previews are hidden by Peek Shield."
        }
        val urgentCount = items.count { NotificationContextFilter.isUrgent(it) }
        val topLabels = items.map { it.appLabel.ifBlank { "App" } }.distinct().take(2)
        val fromStr = if (topLabels.isNotEmpty()) " from ${topLabels.joinToString(" and ")}" else ""
        val urgentStr = if (urgentCount > 0) ", including $urgentCount urgent" else ""
        return "You have $count notification${if (count == 1) "" else "s"}$fromStr$urgentStr."
    }

    private suspend fun buildWeatherSummary(ctx: Context): String? {
        val city = appPrefs(ctx).getString("persona_user_city", "").orEmpty().trim()
        if (city.isEmpty()) return null

        val liveResult = withTimeoutOrNull(3_500L) {
            WeatherNavigationClient.fetchWeather(city)
        }
        val liveSnap = liveResult?.getOrNull()
        val p = prefs(ctx)
        if (liveSnap != null) {
            p.edit()
                .putString(KEY_WEATHER_CACHE_CITY, liveSnap.cityDisplay)
                .putString(KEY_WEATHER_CACHE_DESC, liveSnap.conditionText)
                .putInt(KEY_WEATHER_CACHE_TEMP, liveSnap.temperatureC)
                .putInt(KEY_WEATHER_CACHE_HIGH, liveSnap.highC)
                .putInt(KEY_WEATHER_CACHE_LOW, liveSnap.lowC)
                .putLong(KEY_WEATHER_CACHE_TS, liveSnap.fetchedAtMillis)
                .apply()
            return "Weather in ${liveSnap.cityDisplay}: ${liveSnap.conditionText}, ${liveSnap.temperatureC} degrees, high ${liveSnap.highC}, low ${liveSnap.lowC}."
        }

        val cachedTs = p.getLong(KEY_WEATHER_CACHE_TS, 0L)
        if (cachedTs > 0L && (System.currentTimeMillis() - cachedTs) <= WEATHER_CACHE_MAX_AGE_MS) {
            val cCity = p.getString(KEY_WEATHER_CACHE_CITY, city).orEmpty()
            val cDesc = p.getString(KEY_WEATHER_CACHE_DESC, "").orEmpty()
            val cTemp = p.getInt(KEY_WEATHER_CACHE_TEMP, 0)
            if (cDesc.isNotBlank()) {
                return "Last saved weather in $cCity: $cDesc, $cTemp degrees."
            }
        }
        return null
    }

    private fun buildPhoneStatusSummary(ctx: Context): String {
        val batteryIntent = runCatching {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val batteryPct = if (batteryIntent != null) {
            val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) (level * 100) / scale else -1
        } else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val networkLabel = readNetworkLabel(ctx)
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerLabel = when (audio?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "ringing"
        }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndOn = nm != null &&
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN

        val freeGb = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes / (1024L * 1024L * 1024L)
        }.getOrDefault(-1L)

        val segments = mutableListOf<String>()
        if (batteryPct >= 0) {
            segments.add("battery at $batteryPct percent${if (charging) " and charging" else ""}")
        }
        segments.add(networkLabel)
        segments.add(if (dndOn) "Do Not Disturb is on" else "ringer on $ringerLabel")
        if (freeGb >= 0L) {
            segments.add("$freeGb gigabytes storage free")
        }
        return "Phone status: ${segments.joinToString(", ")}."
    }

    private fun readNetworkLabel(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "network unavailable"
        val net = cm.activeNetwork ?: return "offline"
        val caps = cm.getNetworkCapabilities(net) ?: return "offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "connected to Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "on mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "on Ethernet"
            else -> "online"
        }
    }

    private fun shouldMuteSpeech(ctx: Context, cfg: UnlockBriefingConfig): Boolean {
        if (!cfg.skipSpeechInSilentMode) return false
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        if (audio.ringerMode == AudioManager.RINGER_MODE_SILENT) return true
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return nm != null &&
            nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
    }

    private fun speakOut(ctx: Context, text: String) {
        mainHandler.post {
            ttsTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            activeTts?.stop()
            activeTts?.shutdown()
            _state.update { it.copy(isSpeaking = true) }

            lateinit var engine: JarvisTtsEngine
            engine = JarvisTtsEngine(
                context = ctx,
                onQueueFinished = {
                    if (activeTts === engine) {
                        ttsTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                        ttsTimeoutRunnable = null
                        engine.shutdown()
                        activeTts = null
                        _state.update { it.copy(isSpeaking = false) }
                    }
                },
            )
            activeTts = engine
            engine.beginTurnStream()
            engine.enqueueChunk(text, flushExisting = true)
            engine.markTurnStreamComplete()

            val safetyTimeout = Runnable {
                if (activeTts === engine) {
                    engine.stop()
                    engine.shutdown()
                    activeTts = null
                    _state.update { it.copy(isSpeaking = false) }
                }
            }
            ttsTimeoutRunnable = safetyTimeout
            mainHandler.postDelayed(safetyTimeout, 45_000L)
        }
    }

    private fun postBriefingNotification(ctx: Context, slot: BriefingWindowSlot, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Scheduled Unlock Briefings",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "First screen-on and unlock briefings for Morning, Afternoon, Evening, and Night windows"
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
        val tapIntent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            ctx,
            NOTIFICATION_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("${slot.greeting} · VYOM Briefing")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
        runCatching {
            NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, notification)
        }
    }
}
