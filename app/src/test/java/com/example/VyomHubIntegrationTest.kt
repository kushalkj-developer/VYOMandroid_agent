package com.example

import com.example.hub.VyomHubProtocol
import com.example.hub.VyomHubWsEvent
import com.example.voice.GeminiDirectRestClient
import com.example.voice.SmartPromptRouter
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VyomHubIntegrationTest {

    @Test
    fun `parseContextJson extracts cross-device messages, memories, and pc online status`() {
        val raw = """
            {
              "pc_online": true,
              "messages": [
                {"id":"m1","role":"user","content":"Check CPU","device":"pc","timestamp":1700000001},
                {"id":"m2","role":"assistant","content":"CPU is at 24%","device":"mobile","timestamp":1700000002}
              ],
              "memories": [
                "User prefers dark amber HUD",
                {"content":"Main PC runs Windows 11"}
              ]
            }
        """.trimIndent()

        val snap = VyomHubProtocol.parseContextJson(raw)
        assertTrue(snap.pcOnline)
        assertEquals(2, snap.messages.size)
        assertEquals("pc", snap.messages[0].device)
        assertEquals("Check CPU", snap.messages[0].content)
        assertEquals(2, snap.memories.size)
        assertEquals("User prefers dark amber HUD", snap.memories[0])
        assertEquals("Main PC runs Windows 11", snap.memories[1])

        val promptBlock = VyomHubProtocol.formatContextForPrompt(snap)
        assertTrue(promptBlock.contains("PC Status: ONLINE"))
        assertTrue(promptBlock.contains("User prefers dark amber HUD"))
        assertTrue(promptBlock.contains("[PC User]: Check CPU"))
    }

    @Test
    fun `validatePcCommand allows safe actions and rejects unsafe urls or unknown actions`() {
        assertTrue(VyomHubProtocol.validatePcCommand("get_system_status", emptyMap()).first)
        assertTrue(VyomHubProtocol.validatePcCommand("toggle_trinetra", emptyMap()).first)
        assertTrue(VyomHubProtocol.validatePcCommand("lock_pc", emptyMap()).first)
        assertTrue(VyomHubProtocol.validatePcCommand("mute_volume", emptyMap()).first)
        assertTrue(VyomHubProtocol.validatePcCommand("open_app", mapOf("name" to "Chrome")).first)
        assertTrue(VyomHubProtocol.validatePcCommand("open_url", mapOf("url" to "https://example.com")).first)

        assertFalse(VyomHubProtocol.validatePcCommand("rm_rf", emptyMap()).first)
        assertFalse(VyomHubProtocol.validatePcCommand("open_app", emptyMap()).first)
        assertFalse(VyomHubProtocol.validatePcCommand("open_url", mapOf("url" to "javascript:alert(1)")).first)
        assertFalse(VyomHubProtocol.validatePcCommand("open_url", mapOf("url" to "file:///etc/passwd")).first)
    }

    @Test
    fun `outgoing payloads match vyom-hub contract`() {
        val msgJson = JSONObject(VyomHubProtocol.buildPostMessageJson("model", "Hello from phone"))
        assertEquals("assistant", msgJson.getString("role"))
        assertEquals("Hello from phone", msgJson.getString("content"))
        assertEquals("mobile", msgJson.getString("device"))

        val cmdJson = JSONObject(VyomHubProtocol.buildCommandJson("open_app", mapOf("name" to "Spotify")))
        assertEquals("mobile", cmdJson.getString("from"))
        assertEquals("pc", cmdJson.getString("to"))
        assertEquals("open_app", cmdJson.getString("action"))
        assertEquals("Spotify", cmdJson.getJSONObject("params").getString("name"))

        val resJson = JSONObject(VyomHubProtocol.buildCommandResultJson("cmd-9", "pc", true, result = "Alert shown"))
        assertEquals("command_result", resJson.getString("type"))
        assertEquals("cmd-9", resJson.getString("id"))
        assertEquals("mobile", resJson.getString("from"))
        assertEquals("pc", resJson.getString("to"))
        assertTrue(resJson.getBoolean("ok"))
        assertEquals("Alert shown", resJson.getString("result"))

        val pingJson = JSONObject(VyomHubProtocol.buildPingJson())
        assertEquals("ping", pingJson.getString("type"))
    }

    @Test
    fun `parseIncomingWsFrame handles pc messages, mobile commands, presence, and pong`() {
        val chat = VyomHubProtocol.parseIncomingWsFrame(
            """{"type":"message","role":"assistant","content":"Done locking","device":"pc"}""",
        )
        assertTrue(chat is VyomHubWsEvent.ChatMessage)
        assertEquals("Done locking", (chat as VyomHubWsEvent.ChatMessage).message.content)

        val mobileCmd = VyomHubProtocol.parseIncomingWsFrame(
            """{"type":"command","id":"c1","from":"pc","to":"mobile","action":"show_alert","params":{"message":"Build finished"}}""",
        )
        assertTrue(mobileCmd is VyomHubWsEvent.MobileCommand)
        assertEquals("show_alert", (mobileCmd as VyomHubWsEvent.MobileCommand).command.action)
        assertEquals("Build finished", mobileCmd.command.params["message"])

        val presence = VyomHubProtocol.parseIncomingWsFrame(
            """{"type":"presence","pc_online":false}""",
        )
        assertTrue(presence is VyomHubWsEvent.PcPresence)
        assertFalse((presence as VyomHubWsEvent.PcPresence).online)

        val pong = VyomHubProtocol.parseIncomingWsFrame("""{"type":"pong"}""")
        assertTrue(pong is VyomHubWsEvent.Pong)
    }

    @Test
    fun `SmartPromptRouter routes PC commands without search grounding and direct rest parses functionCall`() {
        val decision = SmartPromptRouter.route("Check my PC CPU and RAM status", proModeEnabled = true)
        assertFalse(decision.useSearchGrounding)

        val trinetraDecision = SmartPromptRouter.route("Toggle trinetra mode")
        assertFalse(trinetraDecision.useSearchGrounding)

        val sse = """
            {"candidates":[{"content":{"parts":[{"functionCall":{"name":"control_pc","args":{"action":"open_app","params":{"name":"Notepad"}}}}]}}]}
        """.trimIndent()
        val parsed = GeminiDirectRestClient.parseSseChunkJson(sse)
        assertEquals(1, parsed.functionCalls.size)
        assertEquals("control_pc", parsed.functionCalls[0].name)
        assertEquals("open_app", parsed.functionCalls[0].args["action"])

        val payload = GeminiDirectRestClient.buildChatPayloadJson(
            modelName = "gemini-3.5-flash-lite",
            thinkingLevel = "MINIMAL",
            systemInstruction = "sys",
            history = emptyList(),
            userPrompt = "Lock my PC",
            useSearchGrounding = false,
            functionDeclarationsJson = JSONArray().put(JSONObject().put("name", "control_pc")),
        )
        assertTrue(payload.contains("functionDeclarations"))
        assertTrue(payload.contains("control_pc"))
    }
}
