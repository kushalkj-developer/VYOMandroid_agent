package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.hub.VyomCommandRegistry
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VyomHubBridge
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PcControlModeSpecTest {

    private class FakeHubBridge(
        var configured: Boolean = true,
        var online: Boolean = true,
    ) : VyomHubBridge {
        val recordedUsers = mutableListOf<String>()
        val directActions = mutableListOf<Pair<String, String>>()
        val agentCommands = mutableListOf<Pair<String, String>>()

        override fun isConfigured(): Boolean = configured
        override fun shouldHandleViaHub(query: String): Boolean = false
        override fun shouldSyncToBackend(query: String): Boolean = VyomCommandRegistry.shouldSyncToBackend(query)
        override fun shouldCheckBackendBeforeOutput(query: String, useSearchGrounding: Boolean): Boolean = false
        override fun buildSharedContextSnippet(): String = ""
        override fun saveSharedMemory(content: String, key: String?) {}
        override fun recordUserInput(userText: String) {
            recordedUsers += userText
        }
        override fun recordAssistantReply(assistantReply: String) {}
        override suspend fun refreshContextBeforeOutput(): Boolean = false
        override suspend fun runHubTurn(prompt: String, checkBackendFirst: Boolean, userAlreadyRecorded: Boolean): String = ""
        override fun recordStandardTurn(userText: String, assistantReply: String) {}
        override fun isPcOnline(): Boolean = online
        override suspend fun sendDirectPcCommand(action: String, params: JSONObject): Pair<Boolean, String> {
            directActions += action to params.toString()
            return true to "Executed $action"
        }
        override suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String> {
            agentCommands += action to paramsJson
            return true to "PC replied ok"
        }
    }

    @Test
    fun mobileOverrideSuffix_detectsAndStripsAllRequestedPhrases() {
        val samples = listOf(
            "open Chrome on mobile" to "open Chrome",
            "open Chrome in mobile" to "open Chrome",
            "check battery on phone" to "check battery",
            "set timer for 5 minutes in phone" to "set timer for 5 minutes",
            "turn on flashlight on my phone" to "turn on flashlight",
            "open YouTube on android" to "open YouTube",
            "open notes locally" to "open notes",
            "check battery here" to "check battery",
        )
        for ((input, expected) in samples) {
            assertTrue("Expected override for: $input", VyomCommandRegistry.hasMobileOverrideSuffix(input))
            assertEquals("Wrong stripped text for: $input", expected, VyomCommandRegistry.stripMobileOverrideSuffix(input))
        }
        assertFalse(VyomCommandRegistry.hasMobileOverrideSuffix("open Chrome"))
        assertFalse(VyomCommandRegistry.hasMobileOverrideSuffix("where is my meeting"))
        assertFalse(VyomCommandRegistry.hasMobileOverrideSuffix("there is a bug"))
    }

    @Test
    fun pcControlModeToggle_parsesVoiceTriggers() {
        assertEquals(true, VyomCommandRegistry.parsePcControlModeToggle("PC control on"))
        assertEquals(true, VyomCommandRegistry.parsePcControlModeToggle("turn on pc control"))
        assertEquals(true, VyomCommandRegistry.parsePcControlModeToggle("enable pc control mode"))
        assertEquals(false, VyomCommandRegistry.parsePcControlModeToggle("PC control off"))
        assertEquals(false, VyomCommandRegistry.parsePcControlModeToggle("turn off pc control"))
        assertEquals(false, VyomCommandRegistry.parsePcControlModeToggle("disable pc control mode"))
        assertEquals(null, VyomCommandRegistry.parsePcControlModeToggle("open Chrome"))
    }

    @Test
    fun setPcControlMode_blockedWhenOfflineOrUnconfigured_andAutoTurnsOffOnDisconnect() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        // Unconfigured bridge blocks enabling
        val unconfigured = FakeHubBridge(configured = false, online = false)
        vm.vyomHubBridge = unconfigured
        assertFalse(vm.setPcControlMode(true, speakNotice = false))
        assertFalse(vm.uiState.value.pcControlModeEnabled)
        assertTrue(vm.uiState.value.pcControlNoticeMessage.contains("VYOM_SECRET", ignoreCase = true))

        // Offline PC blocks enabling
        val bridge = FakeHubBridge(configured = true, online = false)
        vm.vyomHubBridge = bridge
        assertFalse(vm.setPcControlMode(true, speakNotice = false))
        assertFalse(vm.uiState.value.pcControlModeEnabled)
        assertTrue(vm.uiState.value.pcControlNoticeMessage.contains("offline", ignoreCase = true))

        // Online PC enables cleanly
        bridge.online = true
        assertTrue(vm.setPcControlMode(true, speakNotice = false))
        assertTrue(vm.uiState.value.pcControlModeEnabled)
        assertEquals("PC CTRL · ON", vm.uiState.value.lastRouteBadge)

        // Disconnect auto-turns OFF and notifies user
        bridge.online = false
        vm.onPcOnlineStatusChanged(pcOnline = false)
        assertFalse(vm.uiState.value.pcControlModeEnabled)
        assertTrue(vm.uiState.value.pcControlNoticeMessage.contains("offline", ignoreCase = true))
        assertTrue(vm.uiState.value.pcControlNoticeMessage.contains("off", ignoreCase = true))
    }

    @Test
    fun whenPcControlOn_commandsGoDirectToBackend_unlessMobileSuffixPresent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        val bridge = FakeHubBridge(configured = true, online = true)
        vm.vyomHubBridge = bridge

        assertTrue(vm.setPcControlMode(true, speakNotice = false))

        // 1) Command WITH mobile override suffix must NOT touch backend
        vm.submitTextQuery("check my battery on mobile")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Mobile override must not recordUserInput", bridge.recordedUsers.isEmpty())
        assertTrue("Mobile override must not send direct PC action", bridge.directActions.isEmpty())
        assertTrue("Mobile override must not send ask_vyom", bridge.agentCommands.isEmpty())
        assertEquals("MOBILE OVERRIDE", vm.uiState.value.lastPipelineTrace?.intentLabel)

        // 2) Direct PC command WITHOUT mobile suffix goes straight to PC backend
        vm.submitTextQuery("open chrome")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(bridge.recordedUsers.contains("open chrome"))
        assertTrue(bridge.directActions.any { it.first == "open_app" })

        // 3) Freeform command WITHOUT mobile suffix forwards to ask_vyom on PC
        vm.submitTextQuery("summarize what is open on my screen")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(bridge.recordedUsers.contains("summarize what is open on my screen"))
        assertTrue(bridge.agentCommands.any { it.first == "ask_vyom" })
    }
}
