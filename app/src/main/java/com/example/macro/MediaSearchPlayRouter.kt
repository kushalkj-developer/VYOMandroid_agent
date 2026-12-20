package com.example.macro

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import java.util.Locale

enum class MediaRouteMode {
    AUDIO_NATIVE_PLAY,
    YOUTUBE_AUTO_PLAY,
    UNIVERSAL_SEARCH_AND_PLAY,
    SEARCH_ONLY,
}

data class MediaRoutingDecision(
    val mode: MediaRouteMode,
    val query: String,
    val appName: String,
    val targetPackage: String?,
    val includeShorts: Boolean = false,
)

/**
 * Smart intent router for voice media commands:
 * - "Play [query] on YouTube" / "Play [query] video" -> YouTube search deep link + Accessibility auto-play
 * - "Play [query] on [audio app]" (Spotify, YouTube Music, Apple Music, etc.) -> native MEDIA_PLAY_FROM_SEARCH
 * - "Search and play [query] on [app]" / "Play [query] on [video app]" -> Universal macro auto-play
 * - "Search [query] on [app]" -> Search-only (never auto-taps first result)
 */
object MediaSearchPlayRouter {

    const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

    private val AUDIO_APP_PACKAGES: Map<String, Pair<String, String>> = linkedMapOf(
        "spotify" to ("Spotify" to "com.spotify.music"),
        "youtube music" to ("YouTube Music" to YOUTUBE_MUSIC_PACKAGE),
        "yt music" to ("YouTube Music" to YOUTUBE_MUSIC_PACKAGE),
        "apple music" to ("Apple Music" to "com.apple.android.music"),
        "amazon music" to ("Amazon Music" to "com.amazon.mp3"),
        "soundcloud" to ("SoundCloud" to "com.soundcloud.android"),
        "sound cloud" to ("SoundCloud" to "com.soundcloud.android"),
        "tidal" to ("Tidal" to "com.aspiro.tidal"),
        "jiosaavn" to ("JioSaavn" to "com.jio.media.jiobeats"),
        "jio saavn" to ("JioSaavn" to "com.jio.media.jiobeats"),
        "saavn" to ("JioSaavn" to "com.jio.media.jiobeats"),
        "gaana" to ("Gaana" to "com.gaana"),
    )

    private val VIDEO_AND_GENERAL_APP_PACKAGES: Map<String, Pair<String, String>> = linkedMapOf(
        "youtube" to ("YouTube" to YOUTUBE_PACKAGE),
        "you tube" to ("YouTube" to YOUTUBE_PACKAGE),
        "youtube app" to ("YouTube" to YOUTUBE_PACKAGE),
        "prime video" to ("Prime Video" to "com.amazon.avod.thirdpartyclient"),
        "amazon prime video" to ("Prime Video" to "com.amazon.avod.thirdpartyclient"),
        "amazon prime" to ("Prime Video" to "com.amazon.avod.thirdpartyclient"),
        "hotstar" to ("Hotstar" to "in.startv.hotstar"),
        "jiohotstar" to ("Hotstar" to "in.startv.hotstar"),
        "disney hotstar" to ("Hotstar" to "in.startv.hotstar"),
        "disney plus hotstar" to ("Hotstar" to "in.startv.hotstar"),
        "disney+ hotstar" to ("Hotstar" to "in.startv.hotstar"),
        "netflix" to ("Netflix" to "com.netflix.mediaclient"),
        "instagram" to ("Instagram" to "com.instagram.android"),
        "insta" to ("Instagram" to "com.instagram.android"),
        "chrome" to ("Chrome" to "com.android.chrome"),
        "google chrome" to ("Chrome" to "com.android.chrome"),
    )

    private val SEARCH_AND_PLAY_REGEX = Regex(
        """^(?:please\s+)?search\s+(?:and|&)\s+(?:play|watch)\s+(.+?)\s+(?:on|in)\s+([a-z0-9\s.+&'\-]+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val PLAY_ON_APP_REGEX = Regex(
        """^(?:please\s+)?(?:play|watch)(?:\s+(?:the\s+video|video|song|track|music))?\s+(.+?)\s+(?:on|in)\s+([a-z0-9\s.+&'\-]+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val PLAY_VIDEO_REGEX = Regex(
        """^(?:please\s+)?(?:play|watch)\s+(.+?)\s+video[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val PLAY_VIDEO_PREFIX_REGEX = Regex(
        """^(?:please\s+)?(?:play|watch)\s+(?:the\s+)?video\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val SEARCH_ONLY_REGEX = Regex(
        """^(?:please\s+)?search(?:\s+(?:for|about))?\s+(.+?)\s+(?:on|in)\s+([a-z0-9\s.+&'\-]+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val SHORTS_HINT_REGEX = Regex("""\bshorts?\b""", RegexOption.IGNORE_CASE)

    private val EXCLUDED_SEARCH_APPS = setOf(
        "google drive",
        "drive",
        "gmail",
        "my inbox",
        "email",
        "emails",
    )

    private val EXCLUDED_PLAY_TARGETS = setOf(
        "music",
        "song",
        "video",
        "pause",
        "next",
        "previous",
        "the music",
        "a song",
        "the song",
        "the video",
    )

    fun isAudioApp(appName: String): Boolean {
        val key = normalizeAppKey(appName)
        return AUDIO_APP_PACKAGES.containsKey(key)
    }

    fun resolvePackage(appName: String): String? {
        val key = normalizeAppKey(appName)
        return AUDIO_APP_PACKAGES[key]?.second ?: VIDEO_AND_GENERAL_APP_PACKAGES[key]?.second
    }

    fun canonicalAppName(appName: String): String {
        val key = normalizeAppKey(appName)
        return AUDIO_APP_PACKAGES[key]?.first
            ?: VIDEO_AND_GENERAL_APP_PACKAGES[key]?.first
            ?: appName.trim()
    }

    fun route(rawInput: String): MediaRoutingDecision? {
        val trimmed = rawInput.trim().replace(Regex("""\s+"""), " ")
        if (trimmed.isEmpty()) return null

        // 1. "Search and play [query] on [app]"
        SEARCH_AND_PLAY_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            val rawApp = m.groupValues[2].trim()
            if (query.isNotEmpty() && rawApp.isNotEmpty()) {
                return buildPlayDecision(query = query, rawApp = rawApp)
            }
        }

        // 2. "Play [query] on [app]"
        PLAY_ON_APP_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            val rawApp = m.groupValues[2].trim()
            val qLower = query.lowercase(Locale.US)
            if (query.isNotEmpty() && rawApp.isNotEmpty() && qLower !in EXCLUDED_PLAY_TARGETS) {
                return buildPlayDecision(query = query, rawApp = rawApp)
            }
        }

        // 3. "Play [query] video" / "Play video [query]" -> YouTube auto-play
        PLAY_VIDEO_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            if (query.isNotEmpty() && query.lowercase(Locale.US) !in setOf("a", "the", "this", "that", "next", "previous")) {
                return MediaRoutingDecision(
                    mode = MediaRouteMode.YOUTUBE_AUTO_PLAY,
                    query = query,
                    appName = "YouTube",
                    targetPackage = YOUTUBE_PACKAGE,
                    includeShorts = SHORTS_HINT_REGEX.containsMatchIn(query),
                )
            }
        }
        PLAY_VIDEO_PREFIX_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            if (query.isNotEmpty() && !query.lowercase(Locale.US).contains(" on ")) {
                return MediaRoutingDecision(
                    mode = MediaRouteMode.YOUTUBE_AUTO_PLAY,
                    query = query,
                    appName = "YouTube",
                    targetPackage = YOUTUBE_PACKAGE,
                    includeShorts = SHORTS_HINT_REGEX.containsMatchIn(query),
                )
            }
        }

        // 4. "Search [query] on [app]" (search only, NEVER auto-tap first result)
        SEARCH_ONLY_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim()
            val rawApp = m.groupValues[2].trim()
            val qLower = query.lowercase(Locale.US)
            val appLower = normalizeAppKey(rawApp)
            if (query.isEmpty() || rawApp.isEmpty()) return null
            if (qLower.startsWith("my email") ||
                qLower.startsWith("emails") ||
                qLower.startsWith("gmail") ||
                qLower.startsWith("my drive") ||
                qLower.startsWith("drive") ||
                appLower in EXCLUDED_SEARCH_APPS
            ) {
                return null
            }
            return MediaRoutingDecision(
                mode = MediaRouteMode.SEARCH_ONLY,
                query = query,
                appName = canonicalAppName(rawApp),
                targetPackage = resolvePackage(rawApp),
                includeShorts = SHORTS_HINT_REGEX.containsMatchIn(query),
            )
        }

        return null
    }

    private fun buildPlayDecision(query: String, rawApp: String): MediaRoutingDecision {
        val key = normalizeAppKey(rawApp)
        val includeShorts = SHORTS_HINT_REGEX.containsMatchIn(query)
        val audioEntry = AUDIO_APP_PACKAGES[key]
        if (audioEntry != null) {
            return MediaRoutingDecision(
                mode = MediaRouteMode.AUDIO_NATIVE_PLAY,
                query = query,
                appName = audioEntry.first,
                targetPackage = audioEntry.second,
                includeShorts = includeShorts,
            )
        }
        val pkg = resolvePackage(rawApp)
        val appName = canonicalAppName(rawApp)
        val mode = if (pkg == YOUTUBE_PACKAGE) {
            MediaRouteMode.YOUTUBE_AUTO_PLAY
        } else {
            MediaRouteMode.UNIVERSAL_SEARCH_AND_PLAY
        }
        return MediaRoutingDecision(
            mode = mode,
            query = query,
            appName = appName,
            targetPackage = pkg,
            includeShorts = includeShorts,
        )
    }

    fun buildNativeAudioPlayIntent(query: String, targetPackage: String?): Intent {
        return Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
            putExtra(SearchManager.QUERY, query.trim())
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildYouTubeSearchDeepLinkIntent(
        query: String,
        targetPackage: String? = YOUTUBE_PACKAGE,
    ): Intent {
        val url = "https://www.youtube.com/results?search_query=${Uri.encode(query.trim())}"
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun normalizeAppKey(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("""\s+app$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
