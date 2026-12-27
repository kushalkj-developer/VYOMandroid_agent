package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.firebase.OwnerFeatureAccess
import com.example.hub.VyomHubViewModel
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.screens.VyomHubScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OwnerFeatureAccessSpecTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun isOwnerEmail_allowsOnlyOwnerEmailCaseInsensitiveAndTrimmed() {
        assertTrue(OwnerFeatureAccess.isOwnerEmail("kushalkj98@gmail.com"))
        assertTrue(OwnerFeatureAccess.isOwnerEmail("  KushalKJ98@Gmail.COM  "))
        assertFalse(OwnerFeatureAccess.isOwnerEmail("other@gmail.com"))
        assertFalse(OwnerFeatureAccess.isOwnerEmail(""))
        assertFalse(OwnerFeatureAccess.isOwnerEmail(null))
        assertFalse(OwnerFeatureAccess.isOwnerCurrentUser())
    }

    @Test
    fun vyomHubScreen_showsComingSoonWhenLocked() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val hubVm = VyomHubViewModel(app)
        var backCalled = false

        composeRule.setContent {
            VoiceOrbTheme {
                VyomHubScreen(
                    viewModel = hubVm,
                    onOpenClassicOrb = { backCalled = true },
                    isOwnerAccessEnabled = false,
                )
            }
        }

        composeRule.onNodeWithTag("vyom_hub_coming_soon_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("vyom_hub_coming_soon_screen_card").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_chat").assertDoesNotExist()
        composeRule.onNodeWithTag("vyom_hub_coming_soon_screen_return_btn").performClick()
        assertTrue(backCalled)
    }

    @Test
    fun settingsScreen_gatesConnectorsAndVyomHubAndPcControlWhenLocked() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        val hubVm = VyomHubViewModel(app)

        composeRule.setContent {
            VoiceOrbTheme {
                JarvisSettingsScreen(
                    viewModel = vm,
                    vyomHubViewModel = hubVm,
                    initialSection = HubSection.CONNECTORS,
                    onOpenDeskDock = {},
                    onBack = {},
                    isOwnerAccessEnabled = false,
                )
            }
        }

        composeRule.onNodeWithTag("connectors_coming_soon_card").assertIsDisplayed()
        composeRule.onNodeWithTag("connectors_connect_all_btn").assertDoesNotExist()

        composeRule.onNodeWithTag("hub_tab_settings").performClick()
        composeRule.onNodeWithTag("settings_pc_control_toggle")
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithTag("branch_vyom_hub_button")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("vyom_hub_coming_soon_card").assertIsDisplayed()
    }

    @Test
    fun homeScreen_showsComingSoonLabelsAndDisablesPcControlWhenLocked() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        val hubVm = VyomHubViewModel(app)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            VoiceOrbTheme {
                JarvisHomeScreen(
                    viewModel = vm,
                    onOpenAccessibility = {},
                    onOpenSettings = {},
                    onOpenDeskDock = {},
                    onOpenLiveMode = {},
                    onOpenConsole = {},
                    vyomHubState = hubVm.uiState.value,
                    isOwnerAccessEnabled = false,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("home_connectors_pill")
            .assertIsDisplayed()
            .assertTextContains("SOON", substring = true)
        composeRule.onNodeWithTag("home_pc_hub_pill")
            .assertIsDisplayed()
            .assertTextContains("SOON", substring = true)
        composeRule.onNodeWithTag("home_pc_control_toggle")
            .assertIsNotEnabled()
    }
}
