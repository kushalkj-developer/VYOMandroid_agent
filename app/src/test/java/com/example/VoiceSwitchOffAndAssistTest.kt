package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.voice.AssistSettingsHelper
import com.example.voice.IdleAutoOffOption
import com.example.voice.SwitchOffWordContract
import com.example.voice.SwitchOffWordMatcher
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel
import com.example.voice.ZioRecognitionService
import com.example.voice.ZioVoiceInteractionService
import com.example.voice.ZioVoiceInteractionSessionService
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
class VoiceSwitchOffAndAssistTest {

    @Test
    fun `default switch off words match case-insensitively, with punctuation, and fuzzy typos`() {
        val defaults = SwitchOffWordContract.DEFAULT_PHRASES
        assertEquals(
            listOf("Power off", "Switch off", "Sleep VYOM", "Go to sleep", "Goodbye VYOM", "Stop listening", "Standby"),
            defaults,
        )

        // Exact & case-insensitive + punctuation
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("power off!"))
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("SWITCH OFF"))
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("Sleep VYOM, please."))
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("Go to sleep"))
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("goodbye vyom"))
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("Stop listening."))
        assertNotNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("standby"))

        // Strict full-phrase matching: half phrases and casual sentences must NOT trigger
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("sleep"))
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("go to"))
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("I will go to sleep soon"))
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("power"))

        // Disabling a default phrase stops matching it
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("Standby", disabledDefaults = setOf("Standby")))

        // Unrelated queries must NOT trigger switch-off
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("What is the weather in Tokyo?"))
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("Set a timer for 5 minutes"))
        assertNull(SwitchOffWordMatcher.findMatchingSwitchOffWord("Open YouTube"))
    }

    @Test
    fun `custom switch off words persist add, toggle, delete, idle timer, and sign-off preference`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences("jarvis_voice_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        try {
            val vm = VoiceEngineViewModel(app)
            assertFalse(vm.addCustomSwitchOffWord("   "))
            assertFalse(vm.addCustomSwitchOffWord("power off")) // duplicate of default
            assertTrue(vm.addCustomSwitchOffWord("Rest now"))
            assertFalse(vm.addCustomSwitchOffWord("rest   now")) // duplicate custom
            assertTrue(vm.addCustomSwitchOffWord("Lights out"))

            assertEquals("Rest now", vm.matchesActiveSwitchOffWord("rest now please"))

            val lightsOutId = vm.uiState.value.settings.customSwitchOffWords
                .first { it.phrase == "Lights out" }.id
            vm.toggleCustomSwitchOffWord(lightsOutId)
            assertNull(vm.matchesActiveSwitchOffWord("Lights out"))

            vm.toggleDefaultSwitchOffWord("Standby")
            assertNull(vm.matchesActiveSwitchOffWord("Standby"))

            vm.setIdleAutoOffOption(IdleAutoOffOption.SEC_15)
            vm.setSpeakSwitchOffSignOff(false)

            // Recreate ViewModel to verify persistence
            val restored = VoiceEngineViewModel(app)
            val s = restored.uiState.value.settings
            assertEquals(IdleAutoOffOption.SEC_15.seconds, s.idleAutoOffSeconds)
            assertFalse(s.speakSwitchOffSignOff)
            assertTrue(s.disabledDefaultSwitchOffWords.contains("Standby"))
            assertEquals(2, s.customSwitchOffWords.size)
            assertTrue(s.customSwitchOffWords.first { it.phrase == "Rest now" }.enabled)
            assertFalse(s.customSwitchOffWords.first { it.phrase == "Lights out" }.enabled)

            // Delete custom phrase and verify persistence
            restored.deleteCustomSwitchOffWord(lightsOutId)
            val afterDelete = VoiceEngineViewModel(app)
            assertEquals(1, afterDelete.uiState.value.settings.customSwitchOffWords.size)
            assertEquals("Rest now", afterDelete.uiState.value.settings.customSwitchOffWords.first().phrase)
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun `assist trigger starts listening and performSwitchOff releases mic and emits dismiss event`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences("jarvis_voice_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        try {
            val vm = VoiceEngineViewModel(app)
            vm.setSpeakSwitchOffSignOff(false)
            assertFalse(vm.uiState.value.isListening)
            assertEquals(VoiceEngineStatus.IDLE, vm.uiState.value.status)

            val dismissDeferred = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(2000L) {
                    vm.dismissToPreviousAppEvents.first()
                }
            }

            vm.onAssistTriggered()
            assertTrue(vm.uiState.value.isListening)

            vm.performSwitchOff(reason = "Test switch-off", speakSignOff = false)
            assertFalse(vm.uiState.value.isListening)
            assertEquals(VoiceEngineStatus.IDLE, vm.uiState.value.status)
            assertNotNull("Expected dismissToPreviousAppEvents emission", dismissDeferred.await())
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun `assist helper routes ACTION_ASSIST and EXTRA_ASSIST_TRIGGERED and exposes default assistant settings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val settingsIntent = AssistSettingsHelper.buildDefaultAssistantSettingsIntent()
        assertEquals(Settings.ACTION_VOICE_INPUT_SETTINGS, settingsIntent.action)

        val assistLaunch = AssistSettingsHelper.buildAssistLaunchIntent(context, followUpQuery = "Check battery")
        assertEquals(Intent.ACTION_ASSIST, assistLaunch.action)
        assertTrue(assistLaunch.getBooleanExtra(SwitchOffWordContract.EXTRA_ASSIST_TRIGGERED, false))
        assertTrue(AssistSettingsHelper.shouldRouteAsAssistTrigger(assistLaunch))

        val plainMain = Intent(Intent.ACTION_MAIN)
        assertFalse(AssistSettingsHelper.shouldRouteAsAssistTrigger(plainMain))
        assertFalse(AssistSettingsHelper.shouldRouteAsAssistTrigger(null))

        val extraOnly = Intent().apply {
            putExtra(SwitchOffWordContract.EXTRA_ASSIST_TRIGGERED, true)
        }
        assertTrue(AssistSettingsHelper.shouldRouteAsAssistTrigger(extraOnly))
    }

    @Test
    fun `manifest declares VoiceInteractionService, SessionService, and RecognitionService properly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val interactionInfo = pm.getServiceInfo(
            ComponentName(context, ZioVoiceInteractionService::class.java),
            PackageManager.GET_META_DATA,
        )
        assertEquals("android.permission.BIND_VOICE_INTERACTION", interactionInfo.permission)
        assertTrue(interactionInfo.exported)
        assertNotNull(interactionInfo.metaData?.getInt("android.voice_interaction"))

        val sessionInfo = pm.getServiceInfo(
            ComponentName(context, ZioVoiceInteractionSessionService::class.java),
            0,
        )
        assertEquals("android.permission.BIND_VOICE_INTERACTION", sessionInfo.permission)
        assertTrue(sessionInfo.exported)

        val recInfo = pm.getServiceInfo(
            ComponentName(context, ZioRecognitionService::class.java),
            0,
        )
        assertTrue(recInfo.exported)
    }
}
