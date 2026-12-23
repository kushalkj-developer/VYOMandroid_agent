package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AccessibilityNodeMatcher
import com.example.accessibility.AgentCursorController
import com.example.accessibility.NudgeDistance
import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationParser
import com.example.accessibility.ScrollDirection
import com.example.accessibility.UiNodeSnapshot
import com.example.accessibility.VisualAppLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentCursorSpecTest {

    @Test
    fun `ScreenAutomationParser parses cursor visibility, nudging, tap-here, and type-here commands`() {
        assertEquals(
            ScreenAutomationCommand.ShowAgentCursor,
            ScreenAutomationParser.parse("show cursor"),
        )
        assertEquals(
            ScreenAutomationCommand.ShowAgentCursor,
            ScreenAutomationParser.parse("open virtual trackpad"),
        )
        assertEquals(
            ScreenAutomationCommand.ShowAgentCursor,
            ScreenAutomationParser.parse("cursor dikhao"),
        )
        assertEquals(
            ScreenAutomationCommand.HideAgentCursor,
            ScreenAutomationParser.parse("hide cursor"),
        )
        assertEquals(
            ScreenAutomationCommand.HideAgentCursor,
            ScreenAutomationParser.parse("cursor hatao"),
        )
        assertEquals(
            ScreenAutomationCommand.CenterCursor,
            ScreenAutomationParser.parse("center cursor"),
        )

        // English directional nudges
        assertEquals(
            ScreenAutomationCommand.NudgeCursor(ScrollDirection.DOWN, NudgeDistance.NORMAL),
            ScreenAutomationParser.parse("move cursor down"),
        )
        assertEquals(
            ScreenAutomationCommand.NudgeCursor(ScrollDirection.LEFT, NudgeDistance.SHORT),
            ScreenAutomationParser.parse("move cursor left a little"),
        )
        assertEquals(
            ScreenAutomationCommand.NudgeCursor(ScrollDirection.RIGHT, NudgeDistance.FAR),
            ScreenAutomationParser.parse("move right far"),
        )
        assertEquals(
            ScreenAutomationCommand.NudgeCursor(ScrollDirection.UP, NudgeDistance.SHORT),
            ScreenAutomationParser.parse("nudge cursor up slightly"),
        )

        // Hinglish directional nudges
        assertEquals(
            ScreenAutomationCommand.NudgeCursor(ScrollDirection.DOWN, NudgeDistance.NORMAL),
            ScreenAutomationParser.parse("cursor niche lao"),
        )
        assertEquals(
            ScreenAutomationCommand.NudgeCursor(ScrollDirection.RIGHT, NudgeDistance.SHORT),
            ScreenAutomationParser.parse("thoda right karo"),
        )

        // Pointer-targeted taps & typing
        assertEquals(
            ScreenAutomationCommand.TapAtCursor(doubleTap = false, longPress = false),
            ScreenAutomationParser.parse("tap here"),
        )
        assertEquals(
            ScreenAutomationCommand.TapAtCursor(doubleTap = true, longPress = false),
            ScreenAutomationParser.parse("double tap here"),
        )
        assertEquals(
            ScreenAutomationCommand.TapAtCursor(doubleTap = false, longPress = true),
            ScreenAutomationParser.parse("long press here"),
        )
        assertEquals(
            ScreenAutomationCommand.TypeAtCursor(text = "hello world", append = false),
            ScreenAutomationParser.parse("type hello world here"),
        )
        assertEquals(
            ScreenAutomationCommand.TypeAtCursor(text = "meeting at 5 pm", append = false),
            ScreenAutomationParser.parse("write meeting at 5 pm at cursor"),
        )
    }

    @Test
    fun `AgentCursorController clamps bounds and computes directional nudges across phone and tablet screens`() {
        val (clampedX, clampedY) = AgentCursorController.clampToScreen(-50f, 3000f, 1080, 2200)
        assertEquals(14f, clampedX, 0.01f)
        assertEquals(2186f, clampedY, 0.01f)

        val (tabX, tabY) = AgentCursorController.clampToScreen(2800f, -10f, 2560, 1600)
        assertEquals(2546f, tabX, 0.01f)
        assertEquals(14f, tabY, 0.01f)

        val (downX, downY) = AgentCursorController.computeNudgeTarget(
            currentX = 540f,
            currentY = 1000f,
            direction = ScrollDirection.DOWN,
            distance = NudgeDistance.NORMAL,
            width = 1080,
            height = 2000,
        )
        assertEquals(540f, downX, 0.01f)
        assertEquals(1360f, downY, 0.01f)

        val (leftX, leftY) = AgentCursorController.computeNudgeTarget(
            currentX = 500f,
            currentY = 1000f,
            direction = ScrollDirection.LEFT,
            distance = NudgeDistance.SHORT,
            width = 1000,
            height = 2000,
        )
        assertEquals(420f, leftX, 0.01f)
        assertEquals(1000f, leftY, 0.01f)
    }

    @Test
    fun `AgentCursorController persists preferences and coordinates Air Mouse ownership`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        AgentCursorController.setAutoShowEnabled(app, false)
        AgentCursorController.setVisualAppLaunchEnabled(app, false)
        AgentCursorController.setTrackpadSensitivity(app, 2.3f)

        AgentCursorController.loadPrefs(app)
        val loaded = AgentCursorController.state.value
        assertFalse(loaded.autoShowEnabled)
        assertFalse(loaded.visualAppLaunchEnabled)
        assertEquals(2.3f, loaded.trackpadSensitivity, 0.01f)

        AgentCursorController.updateAirMouseOwnership(true)
        assertTrue(AgentCursorController.state.value.airMouseOwnsReticle)
        AgentCursorController.updateAirMouseOwnership(false)
        assertFalse(AgentCursorController.state.value.airMouseOwnsReticle)

        // Restore defaults
        AgentCursorController.setAutoShowEnabled(app, true)
        AgentCursorController.setVisualAppLaunchEnabled(app, true)
        AgentCursorController.setTrackpadSensitivity(app, AgentCursorController.DEFAULT_TRACKPAD_SENSITIVITY)
    }

    @Test
    fun `AccessibilityNodeMatcher findEditableNearPoint selects containing or nearest editable over distant focused node`() {
        val topSearch = UiNodeSnapshot(
            id = "top_search",
            hintText = "Search",
            className = "android.widget.EditText",
            boundsLeft = 40,
            boundsTop = 100,
            boundsRight = 980,
            boundsBottom = 220,
            editable = true,
            focused = true,
        )
        val bottomChatInput = UiNodeSnapshot(
            id = "bottom_msg",
            hintText = "Type a message",
            className = "android.widget.EditText",
            boundsLeft = 80,
            boundsTop = 1850,
            boundsRight = 920,
            boundsBottom = 1970,
            editable = true,
            focused = false,
        )

        val directHit = AccessibilityNodeMatcher.findEditableNearPoint(
            nodes = listOf(topSearch, bottomChatInput),
            x = 300,
            y = 1910,
        )
        assertNotNull(directHit)
        assertEquals("bottom_msg", directHit?.id)

        val nearHit = AccessibilityNodeMatcher.findEditableNearPoint(
            nodes = listOf(topSearch, bottomChatInput),
            x = 500,
            y = 1780,
        )
        assertEquals("bottom_msg", nearHit?.id)
    }

    @Test
    fun `VisualAppLauncher matches app icons accurately and skips drawer search inputs`() {
        val queries = VisualAppLauncher.buildCandidateQueries("chrome", "Chrome")
        assertEquals(listOf("Chrome"), queries)
        assertEquals(
            listOf("YouTube", "yt"),
            VisualAppLauncher.buildCandidateQueries("yt", "YouTube"),
        )

        val drawerSearch = UiNodeSnapshot(
            id = "search_box",
            text = "Chrome",
            className = "android.widget.EditText",
            boundsLeft = 40,
            boundsTop = 80,
            boundsRight = 960,
            boundsBottom = 180,
            editable = true,
            clickable = true,
        )
        val spotifyIcon = UiNodeSnapshot(
            id = "icon_spotify",
            text = "Spotify",
            className = "android.widget.TextView",
            boundsLeft = 100,
            boundsTop = 400,
            boundsRight = 280,
            boundsBottom = 580,
            clickable = true,
        )
        val chromeIcon = UiNodeSnapshot(
            id = "icon_chrome",
            text = "Chrome",
            className = "android.widget.TextView",
            boundsLeft = 320,
            boundsTop = 400,
            boundsRight = 500,
            boundsBottom = 580,
            clickable = true,
        )

        val matched = VisualAppLauncher.findLauncherIconMatch(
            nodes = listOf(drawerSearch, spotifyIcon, chromeIcon),
            candidateQueries = queries,
        )
        assertNotNull(matched)
        assertEquals("icon_chrome", matched?.id)

        val missing = VisualAppLauncher.findLauncherIconMatch(
            nodes = listOf(drawerSearch, spotifyIcon),
            candidateQueries = queries,
        )
        assertNull(missing)
    }
}
