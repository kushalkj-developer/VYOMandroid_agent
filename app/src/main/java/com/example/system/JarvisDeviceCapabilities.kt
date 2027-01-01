package com.example.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Provides native Android device skills for J.A.R.V.I.S:
 * - Voice App Launcher
 * - Timers & Alarms via AlarmClock intents
 * - Media playback & volume controls
 * - Quick System Connectivity panels
 * - Memory-safe Bitmap loading for Gemini Vision analysis
 */
class JarvisDeviceCapabilities(private val context: Context) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private data class CachedApp(val label: String, val normalizedLabel: String, val packageName: String)

    @Volatile
    private var cachedApps: List<CachedApp>? = null

    fun getIndexedAppCount(): Int = loadLauncherApps().size

    fun resolveAppLabel(query: String): String? {
        val candidates = com.example.hub.VyomCommandRegistry.cleanAppQueryCandidates(query)
            .map { normalizeLabelOnly(it) }
            .filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return null
        val match = matchAppFromCandidates(loadLauncherApps(), candidates) ?: run {
            cachedApps = null
            matchAppFromCandidates(loadLauncherApps(), candidates)
        }
        return match?.label
    }

    fun resolveAppPackageName(query: String): String? {
        val candidates = com.example.hub.VyomCommandRegistry.cleanAppQueryCandidates(query)
            .map { normalizeLabelOnly(it) }
            .filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return null
        val match = matchAppFromCandidates(loadLauncherApps(), candidates) ?: run {
            cachedApps = null
            matchAppFromCandidates(loadLauncherApps(), candidates)
        }
        return match?.packageName
    }

    fun resolvePackageLabel(packageName: String): String? {
        return try {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info)?.toString()?.trim()?.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    fun launchNativeYouTubeIntent(): Result<String> {
        val packages = listOf(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.music",
        )
        for (pkg in packages) {
            val res = launchPackage(pkg)
            if (res.isSuccess) return res
        }
        val match = matchAppFromCandidates(loadLauncherApps(), listOf("youtube")) ?: run {
            cachedApps = null
            matchAppFromCandidates(loadLauncherApps(), listOf("youtube"))
        }
        if (match != null) {
            val launchIntent = pm.getLaunchIntentForPackage(match.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null && startIntentSafely(launchIntent)) {
                return Result.success(match.label)
            }
        }
        return Result.failure(NoSuchElementException("App 'YouTube' not found"))
    }

    fun findAndLaunchApp(query: String): Result<String> {
        val normalizedDomainQuery = normalizeWebAppAlias(query)
        if (normalizedDomainQuery.equals("YouTube", ignoreCase = true)) {
            return launchNativeYouTubeIntent()
        }
        val cleanQuery = com.example.hub.VyomCommandRegistry.cleanAppQuery(normalizedDomainQuery)
            .ifBlank { normalizedDomainQuery.trim() }
        val candidates = com.example.hub.VyomCommandRegistry.cleanAppQueryCandidates(normalizedDomainQuery)
            .map { normalizeLabelOnly(it) }
            .filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return Result.failure(IllegalArgumentException("Empty app name"))

        val match = matchAppFromCandidates(loadLauncherApps(), candidates) ?: run {
            cachedApps = null
            matchAppFromCandidates(loadLauncherApps(), candidates)
        }

        if (match == null) {
            return Result.failure(NoSuchElementException("App '$cleanQuery' not found"))
        }

        val launchIntent = pm.getLaunchIntentForPackage(match.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return Result.failure(IllegalStateException("Unable to launch ${match.label}"))

        return try {
            appContext.startActivity(launchIntent)
            Result.success(match.label)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun normalizeWebAppAlias(raw: String): String {
        val trimmed = raw.trim().trim('"', '“', '”', '\'')
        val stripped = trimmed
            .replace(Regex("(?i)^https?://"), "")
            .replace(Regex("(?i)^(?:www\\.|m\\.)"), "")
            .trimEnd('/')
        return when (stripped.lowercase(java.util.Locale.US)) {
            "youtube.com", "youtu.be", "yt", "youtube" -> "YouTube"
            "instagram.com", "ig" -> "Instagram"
            "spotify.com", "open.spotify.com" -> "Spotify"
            "whatsapp.com", "web.whatsapp.com" -> "WhatsApp"
            "x.com", "twitter.com" -> "X"
            "reddit.com" -> "Reddit"
            "chatgpt.com", "chat.openai.com" -> "ChatGPT"
            "gemini.google.com" -> "Gemini"
            "mail.google.com" -> "Gmail"
            "maps.google.com" -> "Maps"
            else -> trimmed
        }
    }

    fun openPlayStoreSearch(rawQuery: String): Result<String> {
        val cleanQuery = com.example.hub.VyomCommandRegistry.cleanAppQuery(rawQuery)
        if (cleanQuery.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty app name"))
        }
        val (marketUri, webUri) = buildPlayStoreSearchUrls(cleanQuery)
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse(marketUri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(marketIntent)
            Result.success(cleanQuery)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(webIntent)
                Result.success(cleanQuery)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    fun launchPackage(packageName: String): Result<String> {
        val launchIntent = pm.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return Result.failure(NoSuchElementException("Package '$packageName' not installed"))
        return try {
            val appLabel = try {
                val info = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(info).toString().ifBlank { packageName }
            } catch (_: Exception) {
                packageName
            }
            appContext.startActivity(launchIntent)
            Result.success(appLabel)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun launchFirstAvailablePackage(packages: List<String>, fallbackAppQuery: String? = null): Result<String> {
        for (pkg in packages) {
            val res = launchPackage(pkg)
            if (res.isSuccess) return res
        }
        if (!fallbackAppQuery.isNullOrBlank()) {
            return findAndLaunchApp(fallbackAppQuery)
        }
        return Result.failure(NoSuchElementException("Requested app is not installed"))
    }

    data class AlarmSetResult(
        val success: Boolean,
        val silentApplied: Boolean,
        val clockAppLabel: String = "Clock",
    )

    fun resolveClockPackageName(): String? {
        val probe = Intent(AlarmClock.ACTION_SET_ALARM)
        val candidates = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(probe, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }
        } catch (_: Exception) {
            emptyList()
        }
        val preferredOrder = listOf(
            "com.google.android.deskclock",
            "com.sec.android.app.clockpackage",
            "com.android.deskclock",
            "com.oneplus.deskclock",
            "com.coloros.alarmclock",
            "com.miui.clock",
            "com.vivo.alarmclock",
            "com.asus.deskclock",
        )
        val resolvedPkgs = candidates.mapNotNull { it.activityInfo?.packageName }.distinct()
        for (pref in preferredOrder) {
            if (pref in resolvedPkgs) return pref
        }
        resolvedPkgs.firstOrNull()?.let { return it }
        // Direct package fallback check if implicit query was restricted
        for (pref in preferredOrder) {
            if (pm.getLaunchIntentForPackage(pref) != null) return pref
        }
        return null
    }

    fun setTimer(seconds: Int, label: String? = null): Boolean {
        val safeSeconds = seconds.coerceIn(1, 24 * 3600)
        val clockPkg = resolveClockPackageName()
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (clockPkg != null) setPackage(clockPkg)
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
        }
        if (startIntentSafely(intent)) return true
        // Retry without package pin or skipUi if OEM Clock rejects background intent
        val fallbackIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
        }
        return startIntentSafely(fallbackIntent)
    }

    fun setAlarm(hour24: Int, minute: Int, label: String? = null, skipUi: Boolean = true): Boolean =
        setAlarmDetailed(hour24, minute, label, skipUi).success

    fun setAlarmDetailed(
        hour24: Int,
        minute: Int,
        label: String? = null,
        skipUi: Boolean = true,
    ): AlarmSetResult {
        val h = hour24.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val clockPkg = resolveClockPackageName()
        val clockLabel = clockPkg?.let { resolvePackageLabel(it) }.orEmpty().ifBlank { "Clock" }

        fun buildAlarmIntent(targetPkg: String?, silent: Boolean): Intent =
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (targetPkg != null) setPackage(targetPkg)
                putExtra(AlarmClock.EXTRA_HOUR, h)
                putExtra(AlarmClock.EXTRA_MINUTES, m)
                putExtra(AlarmClock.EXTRA_SKIP_UI, silent)
                if (!label.isNullOrBlank()) {
                    putExtra(AlarmClock.EXTRA_MESSAGE, label)
                }
            }

        if (skipUi) {
            if (clockPkg != null && startIntentSafely(buildAlarmIntent(clockPkg, silent = true))) {
                return AlarmSetResult(success = true, silentApplied = true, clockAppLabel = clockLabel)
            }
            if (startIntentSafely(buildAlarmIntent(targetPkg = null, silent = true))) {
                return AlarmSetResult(success = true, silentApplied = true, clockAppLabel = clockLabel)
            }
        }
        // Fallback: pre-fill in Clock app UI if silent background alarm creation is blocked by OEM/OS
        if (clockPkg != null && startIntentSafely(buildAlarmIntent(clockPkg, silent = false))) {
            return AlarmSetResult(success = true, silentApplied = false, clockAppLabel = clockLabel)
        }
        if (startIntentSafely(buildAlarmIntent(targetPkg = null, silent = false))) {
            return AlarmSetResult(success = true, silentApplied = false, clockAppLabel = clockLabel)
        }
        return AlarmSetResult(success = false, silentApplied = false, clockAppLabel = clockLabel)
    }

    @Volatile
    private var lastNonZeroVolumePercent: Int = 60

    fun adjustMediaVolume(direction: Int): Int {
        val am = audioManager ?: return -1
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val pct = currentVolumePercent()
        if (pct > 0) lastNonZeroVolumePercent = pct
        return pct
    }

    fun setMediaVolumePercent(percent: Int): Int {
        val am = audioManager ?: return -1
        val cur = currentVolumePercent()
        if (percent <= 0 && cur > 0) {
            lastNonZeroVolumePercent = cur
        } else if (percent > 0) {
            lastNonZeroVolumePercent = percent.coerceIn(1, 100)
        }
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIdx = ((percent.coerceIn(0, 100) / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, targetIdx, AudioManager.FLAG_SHOW_UI)
        return currentVolumePercent()
    }

    fun unmuteMediaVolume(): Int {
        val restore = lastNonZeroVolumePercent.coerceIn(25, 100)
        return setMediaVolumePercent(restore)
    }

    fun currentVolumePercent(): Int {
        val am = audioManager ?: return -1
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((cur.toFloat() / maxVol) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun dispatchMediaKey(keyCode: Int): Boolean {
        val am = audioManager ?: return false
        return try {
            val eventTime = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openWifiPanel(): Boolean {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent)
    }

    fun openBluetoothSettings(): Boolean {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent)
    }

    fun loadScaledBitmap(uri: Uri, maxDim: Int = 1280): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val largest = max(w, h)
                    if (largest > maxDim) {
                        val scale = maxDim.toFloat() / largest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                val largest = max(bounds.outWidth, bounds.outHeight)
                while (largest / sample > maxDim) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun createCameraCaptureUri(): Uri? {
        return try {
            val dir = java.io.File(appContext.cacheDir, "camera").apply { mkdirs() }
            dir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 30 * 60 * 1000L) {
                    old.delete()
                }
            }
            val photoFile = java.io.File(dir, "jarvis_scan_${System.currentTimeMillis()}.jpg")
            androidx.core.content.FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                photoFile,
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun startIntentSafely(intent: Intent): Boolean {
        return try {
            appContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun matchAppFromCandidates(apps: List<CachedApp>, candidates: List<String>): CachedApp? {
        // Prefer exact matches across all candidates first (so "Cash App" matches "Cash App" directly)
        for (target in candidates) {
            apps.firstOrNull { it.normalizedLabel == target }?.let { return it }
        }
        for (target in candidates) {
            apps.firstOrNull { it.normalizedLabel.startsWith(target) }?.let { return it }
        }
        for (target in candidates) {
            apps.firstOrNull { it.normalizedLabel.contains(target) }?.let { return it }
        }
        for (target in candidates) {
            apps.firstOrNull { target.contains(it.normalizedLabel) && it.normalizedLabel.length >= 3 }?.let { return it }
        }
        return null
    }

    private fun loadLauncherApps(): List<CachedApp> {
        cachedApps?.let { return it }
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val list = resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == appContext.packageName) return@mapNotNull null
            val rawLabel = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (rawLabel.isEmpty()) return@mapNotNull null
            CachedApp(
                label = rawLabel,
                normalizedLabel = normalizeLabelOnly(rawLabel),
                packageName = pkg,
            )
        }.distinctBy { it.packageName }

        cachedApps = list
        return list
    }

    companion object {
        fun normalizeLabelOnly(raw: String): String {
            return raw.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun normalizeAppName(raw: String): String {
            val cleaned = com.example.hub.VyomCommandRegistry.cleanAppQuery(raw).ifBlank { raw }
            return normalizeLabelOnly(cleaned)
        }

        fun buildPlayStoreSearchUrls(rawQuery: String): Pair<String, String> {
            val clean = com.example.hub.VyomCommandRegistry.cleanAppQuery(rawQuery)
                .ifBlank { rawQuery.trim() }
            val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
            return "market://search?q=$encoded&c=apps" to "https://play.google.com/store/search?q=$encoded&c=apps"
        }
    }
}
