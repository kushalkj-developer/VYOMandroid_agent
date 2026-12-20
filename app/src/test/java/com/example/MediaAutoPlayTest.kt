package com.example

import com.example.accessibility.AccessibilityActionOutcome
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ScrollDistance
import com.example.accessibility.UiNodeSnapshot
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.macro.AppMacroNodeMatcher
import com.example.macro.AppMacroRequest
import com.example.macro.MacroAccessibilityDriver
import com.example.macro.MediaRouteMode
import com.example.macro.MediaSearchPlayRouter
import com.example.macro.VoiceMacroRunner
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAutoPlayTest {

    @Test
    fun `media router differentiates play, search-and-play, native audio, and search-only intents`() {
        val ytPlay = MediaSearchPlayRouter.route("Play lofi coding beats on YouTube")
        assertNotNull(ytPlay)
        assertEquals(MediaRouteMode.YOUTUBE_AUTO_PLAY, ytPlay!!.mode)
        assertEquals("lofi coding beats", ytPlay.query)
        assertEquals("com.google.android.youtube", ytPlay.targetPackage)
        assertFalse(ytPlay.includeShorts)

        val ytVideo = MediaSearchPlayRouter.route("Play funny cats video")
        assertNotNull(ytVideo)
        assertEquals(MediaRouteMode.YOUTUBE_AUTO_PLAY, ytVideo!!.mode)
        assertEquals("funny cats", ytVideo.query)

        val ytShorts = MediaSearchPlayRouter.route("Play kotlin shorts on YouTube")
        assertNotNull(ytShorts)
        assertEquals(MediaRouteMode.YOUTUBE_AUTO_PLAY, ytShorts!!.mode)
        assertTrue(ytShorts.includeShorts)

        val ytSearchOnly = MediaSearchPlayRouter.route("Search lofi coding beats on YouTube")
        assertNotNull(ytSearchOnly)
        assertEquals(MediaRouteMode.SEARCH_ONLY, ytSearchOnly!!.mode)
        assertEquals("lofi coding beats", ytSearchOnly.query)

        val spotifyPlay = MediaSearchPlayRouter.route("Play Kesariya on Spotify")
        assertNotNull(spotifyPlay)
        assertEquals(MediaRouteMode.AUDIO_NATIVE_PLAY, spotifyPlay!!.mode)
        assertEquals("Kesariya", spotifyPlay.query)
        assertEquals("com.spotify.music", spotifyPlay.targetPackage)

        val primePlay = MediaSearchPlayRouter.route("Play Mirzapur on Prime Video")
        assertNotNull(primePlay)
        assertEquals(MediaRouteMode.UNIVERSAL_SEARCH_AND_PLAY, primePlay!!.mode)
        assertEquals("Mirzapur", primePlay.query)
        assertEquals("com.amazon.avod.thirdpartyclient", primePlay.targetPackage)

        val igSearchAndPlay = MediaSearchPlayRouter.route("Search and play cooking on Instagram")
        assertNotNull(igSearchAndPlay)
        assertEquals(MediaRouteMode.UNIVERSAL_SEARCH_AND_PLAY, igSearchAndPlay!!.mode)
        assertEquals("cooking", igSearchAndPlay.query)
        assertEquals("com.instagram.android", igSearchAndPlay.targetPackage)

        assertNull(MediaSearchPlayRouter.route("Search flight receipt on Gmail"))
    }

    @Test
    fun `youtube matcher strictly skips ad, sponsored, filter chips, and shorts shelf`() {
        val nodes = listOf(
            UiNodeSnapshot(
                id = "chip_filter",
                text = "Recently uploaded",
                viewIdResourceName = "com.google.android.youtube:id/chip_cloud_chip_modern",
                boundsLeft = 24,
                boundsTop = 200,
                boundsRight = 320,
                boundsBottom = 270,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "ad_badge_row",
                text = "Ad · Wireless Earbuds Sale",
                contentDescription = "Ad - Buy now",
                boundsLeft = 24,
                boundsTop = 290,
                boundsRight = 980,
                boundsBottom = 460,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "sponsored_row",
                text = "Sponsored Deal",
                contentDescription = "Sponsored by Store",
                boundsLeft = 24,
                boundsTop = 470,
                boundsRight = 980,
                boundsBottom = 640,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "shorts_shelf",
                text = "Shorts shelf",
                contentDescription = "YouTube Shorts reel",
                viewIdResourceName = "com.google.android.youtube:id/shorts_shelf",
                boundsLeft = 24,
                boundsTop = 650,
                boundsRight = 980,
                boundsBottom = 860,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "real_video",
                text = "Adele - Bad Road Trip Live Session",
                contentDescription = "Adele - Bad Road Trip Live Session - 5 minutes",
                viewIdResourceName = "com.google.android.youtube:id/title",
                boundsLeft = 24,
                boundsTop = 900,
                boundsRight = 980,
                boundsBottom = 1120,
                clickable = true,
            ),
        )

        assertEquals(
            "real_video",
            AppMacroNodeMatcher.findFirstNonAdYouTubeResult(nodes, allowShorts = false)?.id,
        )
        assertEquals(
            "shorts_shelf",
            AppMacroNodeMatcher.findFirstNonAdYouTubeResult(nodes, allowShorts = true)?.id,
        )
    }

    @Test
    fun `universal playable matcher, skip ad matcher, and fullscreen matcher work accurately`() {
        val nodes = listOf(
            UiNodeSnapshot(
                id = "sponsored_play",
                text = "Play",
                contentDescription = "Sponsored Ad Play",
                boundsLeft = 24,
                boundsTop = 220,
                boundsRight = 240,
                boundsBottom = 300,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "play_store_chip",
                text = "Google Play",
                boundsLeft = 260,
                boundsTop = 220,
                boundsRight = 500,
                boundsBottom = 300,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "real_play_btn",
                text = "Play",
                contentDescription = "Play Mirzapur Season 1",
                boundsLeft = 40,
                boundsTop = 420,
                boundsRight = 260,
                boundsBottom = 500,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "skip_ad_btn",
                text = "Skip Ad",
                viewIdResourceName = "com.google.android.youtube:id/skip_ad_button",
                boundsLeft = 720,
                boundsTop = 620,
                boundsRight = 960,
                boundsBottom = 710,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "fullscreen_btn",
                contentDescription = "Enter fullscreen",
                viewIdResourceName = "com.google.android.youtube:id/fullscreen_button",
                boundsLeft = 900,
                boundsTop = 740,
                boundsRight = 1000,
                boundsBottom = 830,
                clickable = true,
            ),
        )

        assertEquals("real_play_btn", AppMacroNodeMatcher.findFirstPlayableAppResult(nodes, "Mirzapur")?.id)
        assertEquals("skip_ad_btn", AppMacroNodeMatcher.findSkipAdNode(nodes)?.id)
        assertEquals("fullscreen_btn", AppMacroNodeMatcher.findFullscreenNode(nodes)?.id)
    }

    @Test
    fun `macro runner falls back to tap badges when auto-play finds no valid result or times out`() = runBlocking {
        var badgesShown = 0
        val emptyDriver = object : MacroAccessibilityDriver {
            override fun isReady(): Boolean = true
            override fun launchApp(target: String, fallbackPackages: List<String>): Result<String> = Result.success(target)
            override fun currentPackageName(): String = "com.google.android.youtube"
            override suspend fun awaitWindowChange(
                packageHints: List<String>,
                timeoutMs: Long,
                requireTransition: Boolean,
            ): Boolean = true

            override suspend fun awaitContentChangeOrDelay(delayMs: Long) {
                delay(10L)
            }

            override fun snapshotNodes(): List<UiNodeSnapshot> = listOf(
                UiNodeSnapshot(
                    id = "only_ad",
                    text = "Sponsored Deal",
                    boundsLeft = 24,
                    boundsTop = 260,
                    boundsRight = 980,
                    boundsBottom = 420,
                    clickable = true,
                ),
            )

            override fun tapSnapshot(snapshot: UiNodeSnapshot, showHighlight: Boolean) =
                AccessibilityActionOutcome(true, "Tapped ${snapshot.id}")

            override fun tapNodeLabel(label: String, showHighlight: Boolean) =
                AccessibilityActionOutcome(false, "Missing")

            override fun typeText(text: String, preferSearchBox: Boolean, showHighlight: Boolean) =
                AccessibilityActionOutcome(true, "Typed")

            override fun scroll(direction: ScrollDirection, distance: ScrollDistance, showHighlight: Boolean) =
                AccessibilityActionOutcome(true, "Scrolled")

            override fun submitOrSend(showHighlight: Boolean) =
                AccessibilityActionOutcome(true, "Submitted")

            override fun showNumberBadges(): AccessibilityActionOutcome {
                badgesShown++
                return AccessibilityActionOutcome(true, "Shown")
            }
        }

        val runner = VoiceMacroRunner(emptyDriver)
        val plan = VoiceMacroRunner.buildYouTubeAutoPlayAfterDeepLinkPlan("lofi beats")
        val outcome = runner.run(
            plan = plan,
            stepTimeoutMs = 2000L,
            onProgressBanner = {},
            onRequestConfirmation = {},
        )

        assertFalse(outcome.success)
        assertEquals(1, badgesShown)
        assertTrue(outcome.spokenMessage.contains("Tap 1", ignoreCase = true))
        assertEquals("YOUTUBE: CHOOSE TAP #", outcome.finalBanner)
    }

    @Test
    fun `voice command handler parses live playback controls and preserves existing media commands`() {
        assertEquals(LocalDeviceCommand.VideoPause, VoiceDeviceCommandHandler.parse("Pause video"))
        assertEquals(LocalDeviceCommand.VideoResume, VoiceDeviceCommandHandler.parse("Resume"))
        assertEquals(LocalDeviceCommand.VideoNext, VoiceDeviceCommandHandler.parse("Next video"))
        assertEquals(LocalDeviceCommand.SkipAd, VoiceDeviceCommandHandler.parse("Skip ad"))
        assertEquals(LocalDeviceCommand.ToggleFullscreen, VoiceDeviceCommandHandler.parse("Fullscreen"))
        assertEquals(
            LocalDeviceCommand.PlayNativeAudio("Kesariya", "Spotify", "com.spotify.music"),
            VoiceDeviceCommandHandler.parse("Play Kesariya on Spotify"),
        )
        assertEquals(
            LocalDeviceCommand.PlayYouTubeMusic("lo-fi beats"),
            VoiceDeviceCommandHandler.parse("Play lo-fi beats on YouTube Music"),
        )
        assertEquals(
            LocalDeviceCommand.RunAppMacro(AppMacroRequest.GenericAppSearch("Prime Video", "Mirzapur", autoPlay = true)),
            VoiceDeviceCommandHandler.parse("Play Mirzapur on Prime Video"),
        )
        assertEquals(
            LocalDeviceCommand.RunAppMacro(AppMacroRequest.GenericAppSearch("YouTube", "cats", autoPlay = false)),
            VoiceDeviceCommandHandler.parse("Search cats on YouTube"),
        )
    }
}
