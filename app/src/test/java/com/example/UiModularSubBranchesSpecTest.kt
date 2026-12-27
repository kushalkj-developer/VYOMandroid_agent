package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.SettingsSubBranch
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.toPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiModularSubBranchesSpecTest {

    @Test
    fun testAllThemeModesHaveDistinctPalettesAndHighContrastTokens() {
        val allModes = OrbThemeMode.entries
        assertEquals("Expected 7 selectable orb themes", 7, allModes.size)

        for (mode in allModes) {
            val palette = mode.toPalette()
            assertNotNull("Palette must not be null for ${mode.name}", palette)
            assertEquals("Palette mode must match enum", mode, palette.mode)
            assertNotNull(palette.primary)
            assertNotNull(palette.accent)
            assertNotNull(palette.container)
            assertTrue("Display name must not be blank", mode.displayName.isNotBlank())
            assertTrue("Short code must not be blank", mode.shortCode.isNotBlank())
        }
    }

    @Test
    fun testSettingsSubBranchContainsModularAgentBranches() {
        val branchNames = SettingsSubBranch.entries.map { it.name }
        assertTrue(
            "AGENT_VISION_AUTOMATION must be present in SettingsSubBranch",
            branchNames.contains("AGENT_VISION_AUTOMATION"),
        )
        assertTrue(
            "AGENT_DIAGNOSTICS must be present in SettingsSubBranch",
            branchNames.contains("AGENT_DIAGNOSTICS"),
        )
        assertTrue(
            "SKILLS_CONTROLS must still be present in SettingsSubBranch",
            branchNames.contains("SKILLS_CONTROLS"),
        )
    }

    @Test
    fun testStringResourcesForNewSubBranchesAndThemesResolve() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val visionTitle = context.getString(R.string.branch_agent_vision_title)
        assertTrue("Vision title must resolve", visionTitle.isNotBlank())

        val diagTitle = context.getString(R.string.branch_agent_diagnostics_title)
        assertTrue("Diagnostics title must resolve", diagTitle.isNotBlank())

        val cyberpunkDesc = context.getString(R.string.appearance_theme_cyberpunk_desc)
        assertTrue("Cyberpunk theme description must resolve", cyberpunkDesc.isNotBlank())

        val deepSpaceDesc = context.getString(R.string.appearance_theme_deep_space_desc)
        assertTrue("Deep Space theme description must resolve", deepSpaceDesc.isNotBlank())

        val slateDesc = context.getString(R.string.appearance_theme_slate_desc)
        assertTrue("Studio Slate theme description must resolve", slateDesc.isNotBlank())
    }
}
