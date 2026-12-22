package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.ContextualNavAction
import com.example.accessibility.ForegroundAppContextRouter
import com.example.accessibility.GlobalNavTarget
import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ScrollDistance
import com.example.accessibility.UiNodeSnapshot
import com.example.admin.LocalDeviceCommand
import com.example.macro.AppMacroNodeMatcher
import com.example.voice.JarvisSettings
import com.example.voice.PipelineIntent
import com.example.voice.WakeWordContract
import com.example.voice.ZioRequestPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceNavAndYouTubeAutomationTest {

    @Test
    fun `fast local command interception captures navigation, screen, media, and youtube commands`() {
        fun fast(utterance: String): LocalDeviceCommand {
            val intent = ZioRequestPipeline.parseInputIntent(utterance, emptyList())
            assertTrue("Expected FastLocalCommand for '$utterance' but got $intent", intent is PipelineIntent.FastLocalCommand)
            return (intent as PipelineIntent.FastLocalCommand).command
        }

        // Scroll & swipe
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.Scroll(ScrollDirection.DOWN, null)),
            fast("scroll down"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.Scroll(ScrollDirection.UP, ScrollDistance.FULL)),
            fast("scroll fast up"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.Scroll(ScrollDirection.UP, ScrollDistance.FULL)),
            fast("scroll to top"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.Scroll(ScrollDirection.DOWN, ScrollDistance.FULL)),
            fast("scroll to bottom"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.Scroll(ScrollDirection.LEFT, null)),
            fast("swipe left"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.Scroll(ScrollDirection.RIGHT, null)),
            fast("swipe right"),
        )

        // System navigation
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.BACK)),
            fast("go back"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.HOME)),
            fast("go home"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.RECENTS)),
            fast("recent apps"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.NOTIFICATIONS)),
            fast("open notifications"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.QUICK_SETTINGS)),
            fast("quick settings"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.TAKE_SCREENSHOT)),
            fast("take screenshot"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.GlobalNav(GlobalNavTarget.SPLIT_SCREEN)),
            fast("split screen"),
        )

        // Visible UI targeting
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.ShowTapNumbers),
            fast("show numbers"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.TapBadgeNumber(4)),
            fast("tap 4"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.TapTarget("Settings")),
            fast("tap Settings"),
        )
        assertEquals(
            LocalDeviceCommand.ScreenAutomation(ScreenAutomationCommand.TapTarget("Messages", longPress = true)),
            fast("long press Messages"),
        )

        // YouTube & media controls
        assertEquals(LocalDeviceCommand.SkipAd, fast("skip ad"))
        assertEquals(LocalDeviceCommand.SeekRelative(seconds = 20, forward = true), fast("forward 20 seconds"))
        assertEquals(LocalDeviceCommand.SeekRelative(seconds = 10, forward = false), fast("rewind 10 seconds"))
        // Seek must win over global Back when seconds are specified
        assertEquals(LocalDeviceCommand.SeekRelative(seconds = 10, forward = false), fast("go back 10 seconds"))
        assertEquals(LocalDeviceCommand.LikeVideo, fast("like video"))
        assertEquals(LocalDeviceCommand.ToggleCaptions, fast("toggle captions"))
        assertEquals(LocalDeviceCommand.OpenComments, fast("open comments"))
        assertEquals(LocalDeviceCommand.ExitFullscreen, fast("exit fullscreen"))
        assertEquals(LocalDeviceCommand.VolumeUnmute, fast("unmute"))
        assertEquals(LocalDeviceCommand.VideoPause, fast("pause"))
        assertEquals(LocalDeviceCommand.ContextualNext, fast("next"))
        assertEquals(LocalDeviceCommand.ContextualPrevious, fast("previous"))
    }

    @Test
    fun `foreground app context router maps next and previous per active app`() {
        // YouTube Shorts -> vertical swipe
        assertEquals(
            ContextualNavAction.SWIPE_UP,
            ForegroundAppContextRouter.resolve("com.google.android.youtube", isNext = true, isYouTubeShortsVisible = true),
        )
        assertEquals(
            ContextualNavAction.SWIPE_DOWN,
            ForegroundAppContextRouter.resolve("com.google.android.youtube", isNext = false, isYouTubeShortsVisible = true),
        )
        // YouTube regular video -> media keys
        assertEquals(
            ContextualNavAction.MEDIA_NEXT,
            ForegroundAppContextRouter.resolve("com.google.android.youtube", isNext = true, isYouTubeShortsVisible = false),
        )
        assertEquals(
            ContextualNavAction.MEDIA_PREVIOUS,
            ForegroundAppContextRouter.resolve("com.google.android.youtube", isNext = false, isYouTubeShortsVisible = false),
        )
        // Instagram Reels -> vertical swipe
        assertEquals(
            ContextualNavAction.SWIPE_UP,
            ForegroundAppContextRouter.resolve("com.instagram.android", isNext = true),
        )
        assertEquals(
            ContextualNavAction.SWIPE_DOWN,
            ForegroundAppContextRouter.resolve("com.instagram.android", isNext = false),
        )
        // Spotify & YouTube Music -> media keys
        assertEquals(
            ContextualNavAction.MEDIA_NEXT,
            ForegroundAppContextRouter.resolve("com.spotify.music", isNext = true),
        )
        assertEquals(
            ContextualNavAction.MEDIA_PREVIOUS,
            ForegroundAppContextRouter.resolve("com.google.android.apps.youtube.music", isNext = false),
        )
        // Kindle / reader -> horizontal page turn swipe
        assertEquals(
            ContextualNavAction.SWIPE_LEFT,
            ForegroundAppContextRouter.resolve("com.amazon.kindle", isNext = true),
        )
        assertEquals(
            ContextualNavAction.SWIPE_RIGHT,
            ForegroundAppContextRouter.resolve("com.amazon.kindle", isNext = false),
        )
    }

    @Test
    fun `skip ad matcher matches text labels and prioritizes skip_ad_button view id`() {
        val nodes = listOf(
            UiNodeSnapshot(
                id = "plain_skip",
                text = "Skip",
                boundsLeft = 600,
                boundsTop = 500,
                boundsRight = 800,
                boundsBottom = 580,
                clickable = false,
                parentClickable = true,
            ),
            UiNodeSnapshot(
                id = "skip_ads_text",
                text = "Skip Ads",
                boundsLeft = 600,
                boundsTop = 520,
                boundsRight = 820,
                boundsBottom = 600,
                clickable = true,
            ),
            UiNodeSnapshot(
                id = "skip_id_btn",
                text = "Skip Ad",
                viewIdResourceName = "com.google.android.youtube:id/skip_ad_button",
                boundsLeft = 700,
                boundsTop = 620,
                boundsRight = 960,
                boundsBottom = 710,
                clickable = true,
            ),
        )

        assertEquals("skip_id_btn", AppMacroNodeMatcher.findSkipAdNode(nodes)?.id)
        assertEquals("skip_ads_text", AppMacroNodeMatcher.findSkipAdNode(nodes.take(2))?.id)
        assertEquals("plain_skip", AppMacroNodeMatcher.findSkipAdNode(nodes.take(1))?.id)
    }

    @Test
    fun `youtube player node matchers locate like, captions, comments, exit fullscreen, and shorts`() {
        val dislikeNode = UiNodeSnapshot(
            id = "dislike_btn",
            contentDescription = "Dislike this video",
            viewIdResourceName = "com.google.android.youtube:id/dislike_button",
            boundsLeft = 200,
            boundsTop = 800,
            boundsRight = 320,
            boundsBottom = 900,
            clickable = true,
        )
        val likeNode = UiNodeSnapshot(
            id = "like_btn",
            contentDescription = "Like this video along with 100 others",
            viewIdResourceName = "com.google.android.youtube:id/like_button",
            boundsLeft = 40,
            boundsTop = 800,
            boundsRight = 180,
            boundsBottom = 900,
            clickable = true,
        )
        val captionsNode = UiNodeSnapshot(
            id = "cc_btn",
            text = "CC",
            contentDescription = "Captions",
            viewIdResourceName = "com.google.android.youtube:id/player_overflow_caption",
            boundsLeft = 800,
            boundsTop = 100,
            boundsRight = 900,
            boundsBottom = 180,
            clickable = true,
        )
        val commentsNode = UiNodeSnapshot(
            id = "comments_btn",
            text = "Comments",
            viewIdResourceName = "com.google.android.youtube:id/comment_button",
            boundsLeft = 40,
            boundsTop = 1000,
            boundsRight = 900,
            boundsBottom = 1120,
            clickable = true,
        )
        val exitFsNode = UiNodeSnapshot(
            id = "exit_fs_btn",
            contentDescription = "Exit fullscreen",
            boundsLeft = 900,
            boundsTop = 650,
            boundsRight = 1000,
            boundsBottom = 740,
            clickable = true,
        )
        val shortsNode = UiNodeSnapshot(
            id = "shorts_reel",
            contentDescription = "Remix this Short",
            viewIdResourceName = "com.google.android.youtube:id/reel_player_page_container",
            boundsLeft = 0,
            boundsTop = 0,
            boundsRight = 1080,
            boundsBottom = 1920,
            clickable = false,
        )

        val playerNodes = listOf(dislikeNode, likeNode, captionsNode, commentsNode, exitFsNode)
        assertEquals("like_btn", AppMacroNodeMatcher.findLikeVideoNode(playerNodes)?.id)
        assertEquals("cc_btn", AppMacroNodeMatcher.findCaptionsNode(playerNodes)?.id)
        assertEquals("comments_btn", AppMacroNodeMatcher.findCommentsNode(playerNodes)?.id)
        assertEquals("exit_fs_btn", AppMacroNodeMatcher.findExitFullscreenNode(playerNodes)?.id)
        assertFalse(AppMacroNodeMatcher.isYouTubeShortsVisible(playerNodes))
        assertTrue(AppMacroNodeMatcher.isYouTubeShortsVisible(playerNodes + shortsNode))
        assertNotNull(AppMacroNodeMatcher.findLikeVideoNode(listOf(likeNode)))
        assertEquals(null, AppMacroNodeMatcher.findLikeVideoNode(listOf(dislikeNode)))
    }

    @Test
    fun `default settings and auto skip youtube ads preference loading`() {
        val defaults = JarvisSettings()
        assertFalse(defaults.autoSkipYouTubeAdsEnabled)
        assertTrue(defaults.continuousVoiceNavEnabled)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        ScreenControlBus.loadPrefs(context)
        assertFalse(ScreenControlBus.autoSkipYouTubeAdsEnabled)

        prefs.edit().putBoolean(ScreenControlBus.PREF_AUTO_SKIP_YOUTUBE_ADS, true).commit()
        ScreenControlBus.loadPrefs(context)
        assertTrue(ScreenControlBus.autoSkipYouTubeAdsEnabled)

        // Reset to safe default after test
        prefs.edit().putBoolean(ScreenControlBus.PREF_AUTO_SKIP_YOUTUBE_ADS, false).commit()
        ScreenControlBus.loadPrefs(context)
        assertFalse(ScreenControlBus.autoSkipYouTubeAdsEnabled)
    }
}
