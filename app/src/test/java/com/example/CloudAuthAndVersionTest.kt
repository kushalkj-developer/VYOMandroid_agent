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
import com.example.firebase.mapFirebaseAuthConfigError
import com.example.firebase.mapGoogleSignInError
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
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
    fun cloudAuthScreen_showsGoogleSignInButton_andVersionFooter() {
        composeRule.setContent {
            VoiceOrbTheme {
                CloudAuthScreen(
                    onAuthSuccess = {},
                    firebaseReady = true,
                    onContinueOffline = {},
                )
            }
        }

        // Top bar displays Google Sign-In only (Developer Login removed)
        composeRule.onNodeWithTag("auth_top_button_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("developer_login_button").assertDoesNotExist()
        composeRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_version_footer")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("1.1-20261220-debug", substring = true)

        // Inline email & password controls must remain absent on the main sign-in screen
        composeRule.onNodeWithTag("auth_email_input").assertDoesNotExist()
        composeRule.onNodeWithTag("auth_password_input").assertDoesNotExist()
        composeRule.onNodeWithTag("email_auth_submit_button").assertDoesNotExist()
        composeRule.onNodeWithTag("auth_forgot_password_button").assertDoesNotExist()
    }

    @Test
    fun mapGoogleSignInError_returnsActionableDiagnostics() {
        val devErr = mapGoogleSignInError(
            Exception("[28444] Developer console is not set up correctly."),
        )
        assertTrue(devErr.contains("SHA-1"))
        assertTrue(devErr.contains("Support Email"))

        val noCred = mapGoogleSignInError(
            androidx.credentials.exceptions.NoCredentialException("No credentials"),
        )
        assertTrue(noCred.contains("No Google account"))

        val differentCred = mapGoogleSignInError(
            FirebaseAuthException("ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL", "Exists"),
        )
        assertTrue(differentCred.contains("another sign-in provider"))

        val disabled = mapGoogleSignInError(
            FirebaseAuthException("ERROR_OPERATION_NOT_ALLOWED", "Disabled"),
        )
        assertTrue(disabled.contains("Sign-in method"))

        val disabledUserMsg = mapFirebaseAuthConfigError(
            FirebaseAuthException("ERROR_USER_DISABLED", "The user account has been disabled."),
        )
        assertTrue(disabledUserMsg.contains("account has been disabled"))

        val rateLimitMsg = mapFirebaseAuthConfigError(
            FirebaseTooManyRequestsException("Too many requests"),
        )
        assertTrue(rateLimitMsg.contains("Too many"))

        val networkMsg = mapFirebaseAuthConfigError(
            FirebaseNetworkException("No network"),
        )
        assertTrue(networkMsg.contains("Network error"))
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
        val prefs = app.getSharedPreferences(com.example.voice.WakeWordContract.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val sampleModels = listOf(
            com.example.voice.GeminiAvailableModel(
                id = "api-text-alpha",
                displayName = "API Text Alpha",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("TEXT"),
            ),
            com.example.voice.GeminiAvailableModel(
                id = "api-imagen-one",
                displayName = "API Imagen One",
                supportedMethods = listOf("predict"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("IMAGE"),
            ),
        )
        prefs.edit().putString(
            "ai_available_gemini_models_json",
            com.example.voice.GeminiModelSelector.encodeModelsJson(sampleModels),
        ).apply()

        val vm = VoiceEngineViewModel(app)
        vm.setSelectedModelForProjectSlot(com.example.vyomcore.VyomApiProjectSlot.ROUTER, "api-text-alpha")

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
        composeRule.onNodeWithTag("five_api_model_dropdown_api_1_router").assertExists()
        composeRule.onNodeWithTag("slot_dropdown_image_generation").assertDoesNotExist()
        composeRule.onNodeWithTag("slot_dropdown_video_generation").assertDoesNotExist()
        composeRule.onNodeWithTag("slot_dropdown_audio").assertExists()
        composeRule.onNodeWithTag("slot_dropdown_transcription").assertExists()
        composeRule.onNodeWithTag("five_api_model_id_api_1_router", useUnmergedTree = true)
            .assertTextEquals("api-text-alpha")

        vm.setSelectedModelForProjectSlot(com.example.vyomcore.VyomApiProjectSlot.ROUTER, "")
        prefs.edit().remove("ai_available_gemini_models_json").apply()
    }
}
