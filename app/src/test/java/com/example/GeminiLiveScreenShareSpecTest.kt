package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.live.GeminiLiveProtocol
import com.example.live.GeminiLiveServerEvent
import com.example.live.LiveAccessibilityToolExecutor
import com.example.voice.EncryptedApiKeyStore
import com.example.voice.VoiceEngineViewModel
import com.example.vyomcore.VyomApiProjectSlot
import com.example.vyomcore.VyomLiveScreenShareKeyContract
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiLiveScreenShareSpecTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("zio_secure_key_vault", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `key resolution order prefers Slot 6 then API-5 Agent then API-4 Chat`() {
        assertEquals(
            "AIzaSlot6Key1234567890",
            VyomLiveScreenShareKeyContract.resolveLiveScreenShareApiKey(
                liveSlotKey = "AIzaSlot6Key1234567890",
                api5AgentKey = "AIzaAgent5Key1234567890",
                api4ChatKey = "AIzaChat4Key1234567890",
            ),
        )
        assertEquals(
            "AIzaAgent5Key1234567890",
            VyomLiveScreenShareKeyContract.resolveLiveScreenShareApiKey(
                liveSlotKey = "   ",
                api5AgentKey = "AIzaAgent5Key1234567890",
                api4ChatKey = "AIzaChat4Key1234567890",
            ),
        )
        assertEquals(
            "AIzaChat4Key1234567890",
            VyomLiveScreenShareKeyContract.resolveLiveScreenShareApiKey(
                liveSlotKey = null,
                api5AgentKey = "",
                api4ChatKey = "AIzaChat4Key1234567890",
            ),
        )
        assertNull(
            VyomLiveScreenShareKeyContract.resolveLiveScreenShareApiKey(
                liveSlotKey = "",
                api5AgentKey = null,
                api4ChatKey = "  ",
            ),
        )
    }

    @Test
    fun `viewModel Slot 6 preview and resolution fallback work cleanly`() {
        val vm = VoiceEngineViewModel(app)
        assertEquals("", vm.uiState.value.geminiLiveKeyPreview)
        assertNull(vm.resolveGeminiLiveScreenShareApiKey())
        assertFalse(vm.saveGeminiLiveScreenShareKey("too_short"))

        assertTrue(vm.seedApiKeyForJvmTest(VyomApiProjectSlot.CHAT.slotId, "AIzaChatProjectKey_123456789012345"))
        assertEquals("AIzaChatProjectKey_123456789012345", vm.resolveGeminiLiveScreenShareApiKey())

        assertTrue(vm.seedApiKeyForJvmTest(VyomApiProjectSlot.AGENT.slotId, "AIzaAgentProjectKey_123456789012345"))
        assertEquals("AIzaAgentProjectKey_123456789012345", vm.resolveGeminiLiveScreenShareApiKey())

        assertTrue(
            vm.seedApiKeyForJvmTest(
                VyomLiveScreenShareKeyContract.SLOT_6_GEMINI_LIVE_SCREEN_SHARE,
                "AIzaLiveScreenShareKey_123456789012",
            ),
        )
        assertTrue(vm.uiState.value.geminiLiveKeyPreview.isNotBlank())
        assertEquals("AIzaLiveScreenShareKey_123456789012", vm.resolveGeminiLiveScreenShareApiKey())

        vm.clearGeminiLiveScreenShareKey()
        assertEquals("", vm.uiState.value.geminiLiveKeyPreview)
        assertEquals("AIzaAgentProjectKey_123456789012345", vm.resolveGeminiLiveScreenShareApiKey())
    }

    @Test
    fun `setup JSON includes gemini-live-1 audio voice preset safety guard and all 6 tools`() {
        val raw = GeminiLiveProtocol.buildSetupPayloadJson(voiceName = "Orus")
        val root = JSONObject(raw)
        val setup = root.getJSONObject("setup")

        assertEquals("models/gemini-live-1", setup.getString("model"))
        val genCfg = setup.getJSONObject("generationConfig")
        assertEquals("AUDIO", genCfg.getJSONArray("responseModalities").getString(0))
        val voiceName = genCfg
            .getJSONObject("speechConfig")
            .getJSONObject("voiceConfig")
            .getJSONObject("prebuiltVoiceConfig")
            .getString("voiceName")
        assertEquals("Orus", voiceName)

        val sysPrompt = setup
            .getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        assertTrue(sysPrompt.contains("Kushal"))
        assertTrue(sysPrompt.contains("UPI", ignoreCase = true))
        assertTrue(sysPrompt.contains("Settings", ignoreCase = true))

        val decls = setup
            .getJSONArray("tools")
            .getJSONObject(0)
            .getJSONArray("functionDeclarations")
        val declaredNames = buildSet {
            for (i in 0 until decls.length()) {
                add(decls.getJSONObject(i).getString("name"))
            }
        }
        assertEquals(
            setOf("tap_screen", "swipe_screen", "type_text", "press_back", "press_home", "open_app"),
            declaredNames,
        )
    }

    @Test
    fun `frame throttle enforces 1 FPS and skips static frames when user is silent`() {
        val gridA = IntArray(16) { 100 }
        val gridAlmostSame = IntArray(16) { 101 }
        val gridChanged = IntArray(16) { 210 }

        // First frame sends immediately
        assertTrue(
            GeminiLiveProtocol.shouldTransmitFrame(
                nowMs = 1000L,
                lastSentMs = 0L,
                previousGrid = null,
                currentGrid = gridA,
                isUserSpeaking = false,
            ),
        )
        // Below 1 FPS interval (999ms) -> blocked even if changed or speaking
        assertFalse(
            GeminiLiveProtocol.shouldTransmitFrame(
                nowMs = 1999L,
                lastSentMs = 1000L,
                previousGrid = gridA,
                currentGrid = gridChanged,
                isUserSpeaking = true,
            ),
        )
        // After 1s, identical frame with silent user -> skipped
        assertFalse(
            GeminiLiveProtocol.shouldTransmitFrame(
                nowMs = 2100L,
                lastSentMs = 1000L,
                previousGrid = gridA,
                currentGrid = gridAlmostSame,
                isUserSpeaking = false,
            ),
        )
        // After 1s, identical frame while user is speaking -> transmitted
        assertTrue(
            GeminiLiveProtocol.shouldTransmitFrame(
                nowMs = 2100L,
                lastSentMs = 1000L,
                previousGrid = gridA,
                currentGrid = gridAlmostSame,
                isUserSpeaking = true,
            ),
        )
        // After 1s, visual delta exceeds threshold -> transmitted
        assertTrue(
            GeminiLiveProtocol.shouldTransmitFrame(
                nowMs = 2100L,
                lastSentMs = 1000L,
                previousGrid = gridA,
                currentGrid = gridChanged,
                isUserSpeaking = false,
            ),
        )
    }

    @Test
    fun `server parser detects interrupted audio turnComplete toolCalls and 429 or 1008 quota`() {
        val msg = """
            {
              "serverContent": {
                "interrupted": true,
                "turnComplete": true,
                "outputTranscription": { "text": "Opening YouTube now." }
              },
              "toolCall": {
                "functionCalls": [
                  { "id": "c1", "name": "open_app", "args": { "app_name": "YouTube" } }
                ]
              }
            }
        """.trimIndent()
        val events = GeminiLiveProtocol.parseServerMessages(msg)
        assertTrue(events.any { it is GeminiLiveServerEvent.Interrupted })
        assertTrue(events.any { it is GeminiLiveServerEvent.TurnComplete })
        assertTrue(events.any { it is GeminiLiveServerEvent.AssistantTranscript && it.text == "Opening YouTube now." })
        val calls = events.filterIsInstance<GeminiLiveServerEvent.ToolCalls>().first().calls
        assertEquals(1, calls.size)
        assertEquals("open_app", calls.first().name)
        assertEquals("YouTube", calls.first().args.getString("app_name"))

        assertTrue(GeminiLiveProtocol.isQuotaOrRateLimitFailure(httpStatusCode = 429))
        assertTrue(GeminiLiveProtocol.isQuotaOrRateLimitFailure(wsCloseCode = 1008))
        assertFalse(GeminiLiveProtocol.isQuotaOrRateLimitFailure(httpStatusCode = 200, wsCloseCode = 1000, reason = "Normal closure"))
    }

    @Test
    fun `accessibility tool executor blocks sensitive apps and resolves normalized coordinates`() {
        val executor = LiveAccessibilityToolExecutor(app)
        val blockedResult = executor.execute(
            com.example.live.GeminiLiveFunctionCall(
                id = "c_settings",
                name = "open_app",
                args = JSONObject().put("app_name", "Android Settings"),
            ),
        )
        assertFalse(blockedResult.success)
        assertTrue(blockedResult.blockedBySafetyGuard)

        val blockedUpi = executor.execute(
            com.example.live.GeminiLiveFunctionCall(
                id = "c_upi",
                name = "open_app",
                args = JSONObject().put("app_name", "PhonePe"),
            ),
        )
        assertFalse(blockedUpi.success)
        assertTrue(blockedUpi.blockedBySafetyGuard)

        val (px, py) = LiveAccessibilityToolExecutor.resolveScreenCoordinates(
            rawX = 500.0,
            rawY = 250.0,
            screenW = 1080,
            screenH = 2400,
        )
        assertEquals(540f, px, 0.5f)
        assertEquals(600f, py, 0.5f)
    }
}
