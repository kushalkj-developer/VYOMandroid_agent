package com.example.accessibility

import com.example.macro.MediaSearchPlayRouter
import java.util.Locale

enum class ContextualNavAction {
    SWIPE_UP,
    SWIPE_DOWN,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
}

/**
 * Pure Kotlin router mapping generic voice commands ("next" / "previous") to the most
 * natural gesture or media key for the active foreground app package.
 */
object ForegroundAppContextRouter {

    private val VERTICAL_FEED_PACKAGES = setOf(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.google.android.apps.youtube.kids",
    )

    private val AUDIO_PACKAGES = setOf(
        "com.spotify.music",
        MediaSearchPlayRouter.YOUTUBE_MUSIC_PACKAGE,
        "com.apple.android.music",
        "com.amazon.mp3",
        "com.soundcloud.android",
        "com.aspiro.tidal",
        "com.jio.media.jiobeats",
        "com.gaana",
    )

    private val READER_PACKAGES = setOf(
        "com.amazon.kindle",
        "com.google.android.apps.books",
        "com.kobo.android",
        "org.koreader.launcher",
        "com.adobe.reader",
        "com.google.android.apps.docs",
        "com.google.android.apps.docs.editors.docs",
    )

    fun resolve(
        packageName: String,
        isNext: Boolean,
        isYouTubeShortsVisible: Boolean = true,
    ): ContextualNavAction {
        val pkg = packageName.lowercase(Locale.US).trim()
        return when {
            pkg == MediaSearchPlayRouter.YOUTUBE_PACKAGE -> {
                if (isYouTubeShortsVisible) {
                    if (isNext) ContextualNavAction.SWIPE_UP else ContextualNavAction.SWIPE_DOWN
                } else {
                    if (isNext) ContextualNavAction.MEDIA_NEXT else ContextualNavAction.MEDIA_PREVIOUS
                }
            }
            pkg in VERTICAL_FEED_PACKAGES -> {
                if (isNext) ContextualNavAction.SWIPE_UP else ContextualNavAction.SWIPE_DOWN
            }
            pkg in AUDIO_PACKAGES -> {
                if (isNext) ContextualNavAction.MEDIA_NEXT else ContextualNavAction.MEDIA_PREVIOUS
            }
            pkg in READER_PACKAGES ||
                pkg.contains("kindle") ||
                pkg.contains("reader") ||
                pkg.contains("ebook") ||
                pkg.contains("book") ||
                pkg.contains("pdf") -> {
                if (isNext) ContextualNavAction.SWIPE_LEFT else ContextualNavAction.SWIPE_RIGHT
            }
            else -> {
                if (isNext) ContextualNavAction.MEDIA_NEXT else ContextualNavAction.MEDIA_PREVIOUS
            }
        }
    }
}
