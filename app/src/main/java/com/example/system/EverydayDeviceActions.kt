package com.example.system

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import com.example.macro.MediaSearchPlayRouter
import java.util.Locale

enum class TravelSearchKind(val label: String) {
    FLIGHTS("Flights"),
    HOTELS("Hotels"),
}

enum class SettingsPanelTarget(val label: String) {
    MAIN("System Settings"),
    SOUND("Sound Settings"),
    DISPLAY("Display Settings"),
    APPS("App Settings"),
    BATTERY("Battery Settings"),
}

/**
 * Real Android intent & system helpers for everyday device, media, smart home, and Workspace actions.
 */
object EverydayDeviceActions {

    fun openCameraCapture(context: Context, isSelfie: Boolean): Boolean {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isSelfie) {
                putExtra("android.intent.extras.CAMERA_FACING", 1)
                putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            }
        }
        return startSafely(context, intent)
    }

    fun openSystemSettings(context: Context, target: SettingsPanelTarget): Boolean {
        val action = when (target) {
            SettingsPanelTarget.MAIN -> Settings.ACTION_SETTINGS
            SettingsPanelTarget.SOUND -> Settings.ACTION_SOUND_SETTINGS
            SettingsPanelTarget.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            SettingsPanelTarget.APPS -> Settings.ACTION_APPLICATION_SETTINGS
            SettingsPanelTarget.BATTERY -> Settings.ACTION_BATTERY_SAVER_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return startSafely(context, intent)
    }

    fun findPlayingMediaFromNotifications(notifications: List<CapturedNotification>): String? {
        val mediaApps = listOf("spotify", "youtube music", "yt music", "apple music", "soundcloud", "amazon music", "tidal", "music", "podcast")
        val match = notifications.firstOrNull { item ->
            val app = item.appLabel.lowercase(Locale.US)
            val keyLower = item.key.lowercase(Locale.US)
            mediaApps.any { app.contains(it) || keyLower.contains(it.replace(" ", "")) } && item.title.isNotBlank()
        } ?: return null
        return if (match.body.isNotBlank()) {
            "Currently playing from ${match.appLabel}: ${match.title} by ${match.body}."
        } else {
            "Currently playing from ${match.appLabel}: ${match.title}."
        }
    }

    fun launchSongRecognition(context: Context): Boolean {
        val musicSearch = Intent("android.intent.action.MUSIC_SEARCH").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, musicSearch)) return true

        val googleSoundSearch = Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH").apply {
            setPackage("com.google.android.googlequicksearchbox")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, googleSoundSearch)) return true

        val assistantVoice = Intent(Intent.ACTION_VOICE_COMMAND).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafely(context, assistantVoice)
    }

    fun launchSmartHomeApp(context: Context): Boolean {
        val pm = context.applicationContext.packageManager
        val homePkg = "com.google.android.apps.chromecast.app"
        pm.getLaunchIntentForPackage(homePkg)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (startSafely(context, launch)) return true
        }
        return false
    }

    fun playMusicOnYouTubeMusic(context: Context, query: String, preferYouTubeMusic: Boolean = true): Boolean {
        val clean = query.trim()
        val ytmPkg = "com.google.android.apps.youtube.music"
        if (preferYouTubeMusic) {
            val ytmIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(ytmPkg)
                putExtra(SearchManager.QUERY, clean)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(context, ytmIntent)) return true
        }
        val genericMedia = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, clean)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, genericMedia)) return true

        val webUri = if (clean.isNotEmpty()) {
            "https://music.youtube.com/search?q=${Uri.encode(clean)}"
        } else {
            "https://music.youtube.com/"
        }
        return startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(webUri)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )
    }

    fun playNativeAudioOnApp(context: Context, query: String, targetPackage: String?): Boolean {
        val clean = query.trim()
        if (!targetPackage.isNullOrBlank()) {
            val targeted = MediaSearchPlayRouter.buildNativeAudioPlayIntent(clean, targetPackage)
            if (startSafely(context, targeted)) return true
        }
        val genericMedia = MediaSearchPlayRouter.buildNativeAudioPlayIntent(clean, null)
        return startSafely(context, genericMedia)
    }

    fun tryMediaPlayFromSearchYouTube(context: Context, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val targeted = MediaSearchPlayRouter.buildNativeAudioPlayIntent(
            query = clean,
            targetPackage = MediaSearchPlayRouter.YOUTUBE_PACKAGE,
        )
        return startSafely(context, targeted)
    }

    fun openYouTubeSearchDeepLink(context: Context, query: String): Boolean {
        val clean = query.trim()
        val deepLinkTargeted = MediaSearchPlayRouter.buildYouTubeSearchDeepLinkIntent(
            query = clean,
            targetPackage = MediaSearchPlayRouter.YOUTUBE_PACKAGE,
        )
        if (startSafely(context, deepLinkTargeted)) return true

        val browserFallback = MediaSearchPlayRouter.buildYouTubeSearchDeepLinkIntent(
            query = clean,
            targetPackage = null,
        )
        return startSafely(context, browserFallback)
    }

    fun openYouTubeQuery(context: Context, query: String): Boolean {
        val clean = query.trim()
        val ytAppSearch = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra(SearchManager.QUERY, clean)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, ytAppSearch)) return true
        val url = "https://www.youtube.com/results?search_query=${Uri.encode(clean)}"
        return startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )
    }

    fun openWebSearch(context: Context, query: String): Boolean {
        val clean = query.trim()
        if (clean.isEmpty()) return false
        val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, clean)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startSafely(context, webSearchIntent)) return true
        val browserUrl = "https://www.google.com/search?q=${Uri.encode(clean)}"
        return startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    fun openTravelSearch(context: Context, kind: TravelSearchKind, query: String): String {
        val clean = query.trim()
        val url = when (kind) {
            TravelSearchKind.FLIGHTS -> "https://www.google.com/travel/flights?q=${Uri.encode(clean)}"
            TravelSearchKind.HOTELS -> "https://www.google.com/travel/hotels?q=${Uri.encode(clean)}"
        }
        startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )
        return url
    }

    fun findEmailNotifications(notifications: List<CapturedNotification>, query: String?): List<CapturedNotification> {
        val emails = notifications.filter { item ->
            val app = item.appLabel.lowercase(Locale.US)
            val keyLower = item.key.lowercase(Locale.US)
            app.contains("gmail") || app.contains("mail") || keyLower.contains("com.google.android.gm") || keyLower.contains("outlook")
        }
        val cleanQuery = query?.trim()?.lowercase(Locale.US).orEmpty()
        if (cleanQuery.isEmpty()) return emails
        return emails.filter { item ->
            item.title.lowercase(Locale.US).contains(cleanQuery) ||
                item.body.lowercase(Locale.US).contains(cleanQuery)
        }
    }

    fun openGmailAppOrSearch(context: Context, query: String?): Boolean {
        val gmPkg = "com.google.android.gm"
        val clean = query?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(gmPkg)
                putExtra(SearchManager.QUERY, clean)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(context, searchIntent)) return true
        }
        context.applicationContext.packageManager.getLaunchIntentForPackage(gmPkg)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (startSafely(context, launch)) return true
        }
        val webUrl = if (clean.isNotEmpty()) {
            "https://mail.google.com/mail/u/0/#search/${Uri.encode(clean)}"
        } else {
            "https://mail.google.com/"
        }
        return startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )
    }

    fun openGoogleDriveOrSearch(context: Context, query: String?): Boolean {
        val drivePkg = "com.google.android.apps.docs"
        val clean = query?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(drivePkg)
                putExtra(SearchManager.QUERY, clean)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (startSafely(context, searchIntent)) return true
        }
        context.applicationContext.packageManager.getLaunchIntentForPackage(drivePkg)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (startSafely(context, launch)) return true
        }
        val webUrl = if (clean.isNotEmpty()) {
            "https://drive.google.com/drive/search?q=${Uri.encode(clean)}"
        } else {
            "https://drive.google.com/"
        }
        return startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )
    }

    fun openGoogleKeep(context: Context): Boolean {
        val keepPkg = "com.google.android.keep"
        context.applicationContext.packageManager.getLaunchIntentForPackage(keepPkg)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (startSafely(context, launch)) return true
        }
        return startSafely(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse("https://keep.google.com/")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    private fun startSafely(context: Context, intent: Intent): Boolean {
        return try {
            context.applicationContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
