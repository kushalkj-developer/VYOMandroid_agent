package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudAuthAndVersionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildConfig_exposesUpdatedVersionCodeAndName() {
        assertEquals(2, BuildConfig.VERSION_CODE)
        assertEquals("1.1-20261220-debug", BuildConfig.VERSION_NAME)
    }

    @Test
    fun cloudAuthScreen_showsEmailPasswordGoogleAndVersionFooter() {
        composeRule.setContent {
            VoiceOrbTheme {
                CloudAuthScreen(
                    onAuthSuccess = {},
                    firebaseReady = true,
                    onContinueOffline = {},
                )
            }
        }

        composeRule.onNodeWithTag("auth_mode_sign_in_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_mode_create_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_input").assertIsDisplayed()
        composeRule.onNodeWithTag("email_auth_submit_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_version_footer")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("1.1-20261220-debug", substring = true)
    }

    @Test
    fun cloudAuthScreen_showsContinueOfflineWhenFirebaseUnavailable() {
        var offlineTapped = false
        composeRule.setContent {
            VoiceOrbTheme {
                CloudAuthScreen(
                    onAuthSuccess = {},
                    firebaseReady = false,
                    onContinueOffline = { offlineTapped = true },
                )
            }
        }

        composeRule.onNodeWithTag("auth_error_text").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_continue_offline_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertTrue(offlineTapped)
    }

    @Test
    fun jarvisSettingsScreen_displaysBuildVersionTag() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        composeRule.setContent {
            VoiceOrbTheme {
                JarvisSettingsScreen(
                    viewModel = vm,
                    initialSection = HubSection.SETTINGS,
                    onOpenDeskDock = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_version_tag")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("1.1-20261220-debug", substring = true)
    }

    @Test
    fun geminiApiSettingsSubBranch_rendersRefreshAndModelSelectors() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.setSelectedFastModelId("gemini-2.5-flash-lite")
        vm.setSelectedHighModelId("gemini-2.5-pro")

        composeRule.setContent {
            VoiceOrbTheme {
                com.example.ui.screens.GeminiApiSettingsSubBranch(
                    state = vm.uiState.value,
                    viewModel = vm,
                    onBackToRoot = {},
                )
            }
        }

        composeRule.onNodeWithTag("refresh_models_button").assertExists()
        composeRule.onNodeWithTag("fast_model_dropdown").assertExists()
        composeRule.onNodeWithTag("high_model_dropdown").assertExists()
        composeRule.onNodeWithTag("active_fast_model_label").assertTextEquals("gemini-2.5-flash-lite")
        composeRule.onNodeWithTag("active_high_model_label").assertTextEquals("gemini-2.5-pro")

        vm.setSelectedFastModelId("")
        vm.setSelectedHighModelId("")
    }
}
