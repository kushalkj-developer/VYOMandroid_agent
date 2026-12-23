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
import com.example.firebase.mapEmailAuthError
import com.example.firebase.mapFirebaseAuthConfigError
import com.example.ui.screens.CloudAuthScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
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
        composeRule.onNodeWithTag("auth_forgot_password_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("email_auth_submit_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_version_footer")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("1.1-20261220-debug", substring = true)

        composeRule.onNodeWithTag("auth_mode_create_chip").performScrollTo().performClick()
        composeRule.onNodeWithTag("auth_forgot_password_button").assertDoesNotExist()
    }

    @Test
    fun mapEmailAuthError_returnsFriendlyMessagesForCommonFailures() {
        val invalidCredMsg = mapEmailAuthError(
            FirebaseAuthInvalidCredentialsException(
                "ERROR_INVALID_CREDENTIAL",
                "The supplied auth credential is incorrect, malformed or has expired.",
            ),
            isCreateAccount = false,
        )
        assertTrue(invalidCredMsg.contains("Forgot password"))
        assertTrue(invalidCredMsg.contains("Create Account"))
        assertTrue(invalidCredMsg.contains("Google"))

        val invalidEmailCreateMsg = mapEmailAuthError(
            FirebaseAuthInvalidCredentialsException("ERROR_INVALID_EMAIL", "Badly formatted"),
            isCreateAccount = true,
        )
        assertTrue(invalidEmailCreateMsg.contains("valid email"))

        val userNotFoundMsg = mapEmailAuthError(
            FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "No user record"),
            isCreateAccount = false,
        )
        assertTrue(userNotFoundMsg.contains("Create Account"))

        val collisionMsg = mapEmailAuthError(
            FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "Already exists"),
            isCreateAccount = true,
        )
        assertTrue(collisionMsg.contains("Sign In"))

        val weakPassMsg = mapEmailAuthError(
            FirebaseAuthWeakPasswordException("ERROR_WEAK_PASSWORD", "Weak", "Use 6+ chars"),
            isCreateAccount = true,
        )
        assertTrue(weakPassMsg.contains("6 characters"))

        val disabledUserMsg = mapFirebaseAuthConfigError(
            FirebaseAuthException("ERROR_USER_DISABLED", "The user account has been disabled."),
        )
        assertTrue(disabledUserMsg.contains("account has been disabled"))

        val disabledProviderMsg = mapFirebaseAuthConfigError(
            FirebaseAuthException("ERROR_OPERATION_NOT_ALLOWED", "Operation not allowed."),
        )
        assertTrue(disabledProviderMsg.contains("Sign-in method"))

        val rateLimitMsg = mapEmailAuthError(
            FirebaseTooManyRequestsException("Too many requests"),
            isCreateAccount = false,
        )
        assertTrue(rateLimitMsg.contains("Too many"))

        val networkMsg = mapEmailAuthError(
            FirebaseNetworkException("No network"),
            isCreateAccount = false,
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
