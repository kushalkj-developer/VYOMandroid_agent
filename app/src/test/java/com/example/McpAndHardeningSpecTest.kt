package com.example

import com.example.agent.AgentMissionState
import com.example.agent.AgentMissionStatus
import com.example.connectors.AppConnectorId
import com.example.connectors.AppConnectorRegistry
import com.example.connectors.ConnectorOperation
import com.example.connectors.GoogleConnectorId
import com.example.connectors.GoogleConnectorRegistry
import com.example.connectors.McpClientEngine
import com.example.connectors.McpPreferenceStore
import com.example.connectors.McpServerConfig
import com.example.connectors.McpToolSpec
import com.example.system.WebhookBridgeEngine
import com.example.ui.a2ui.ZioA2uiSchema
import com.example.voice.GeminiDirectRestClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class McpAndHardeningSpecTest {

    @Test
    fun mcpClientEngine_parsesJsonAndSseEnvelopes() {
        val plain = McpClientEngine.parseJsonRpcEnvelope(
            contentType = "application/json",
            rawBody = """{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"search_docs"}]}}""",
        )
        assertEquals(2, plain.getInt("id"))
        assertEquals("search_docs", plain.getJSONObject("result").getJSONArray("tools").getJSONObject(0).getString("name"))

        val sseBody = """
            event: message
            data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"p":50}}

            event: message
            data: {"jsonrpc":"2.0","id":9,"result":{"content":[{"type":"text","text":"42 results"}]}}
        """.trimIndent()
        val sse = McpClientEngine.parseJsonRpcEnvelope("text/event-stream", sseBody)
        assertEquals(9, sse.getInt("id"))
        assertEquals("42 results", McpClientEngine.formatToolResult(sse.getJSONObject("result")))
    }

    @Test
    fun mcpClientEngine_buildsToolArgumentsAndFlagsMutatingTools() {
        val tool = McpToolSpec(
            name = "search_notes",
            description = "Search user knowledge base",
            inputSchemaJson = """{"type":"object","properties":{"q":{"type":"string"},"limit":{"type":"integer"}}}""",
        )
        val args = McpClientEngine.buildToolArguments(tool, "@mcp HomeTools quarterly budget")
        assertEquals("HomeTools quarterly budget", args.getString("q"))
        assertFalse(McpToolSpec.inferMutating(tool.name, tool.description))
        assertTrue(McpToolSpec.inferMutating("delete_record", "Remove a record from storage"))

        val srv = McpServerConfig(
            id = "mcp_home",
            name = "HomeTools",
            endpointUrl = "https://mcp.example.com/mcp",
            enabled = true,
            tools = listOf(tool),
        )
        val match = McpPreferenceStore.findMentionedServer("@mcp HomeTools search_notes roadmap", listOf(srv))
        assertNotNull(match)
        assertEquals("HomeTools", match?.first?.name)
        assertEquals("search_notes", match?.second?.name)
    }

    @Test
    fun webhookBridge_escapesTemplateVarsAsValidJson() {
        val template = """{"source":"VYOM","command":"{{input}}","trigger":"{{trigger}}"}"""
        val rendered = WebhookBridgeEngine.renderBodyTemplate(
            template = template,
            commandText = "say \"hello\"\nline2",
            triggerText = "rule\\1",
        )
        val obj = JSONObject(rendered)
        assertEquals("say \"hello\"\nline2", obj.getString("command"))
        assertEquals("rule\\1", obj.getString("trigger"))
    }

    @Test
    fun connectorMentionPrefixes_andWriteIntents_resolveAccurately() {
        val draftMail = GoogleConnectorRegistry.inferPlanFromQuery("@gmail draft a reply to Alex")
        assertEquals(GoogleConnectorId.GMAIL, draftMail?.connectorId)
        assertEquals(ConnectorOperation.WRITE, draftMail?.operation)

        val appendSheet = GoogleConnectorRegistry.inferPlanFromQuery("@sheets append coffee 5 dollars")
        assertEquals(GoogleConnectorId.SHEETS, appendSheet?.connectorId)
        assertEquals(ConnectorOperation.WRITE, appendSheet?.operation)

        val waMention = AppConnectorRegistry.inferPlanFromQuery("@whatsapp")
        assertEquals(AppConnectorId.WHATSAPP, waMention?.connectorId)
        assertEquals(ConnectorOperation.READ, waMention?.operation)
    }

    @Test
    fun geminiSseChunk_parsesUsageMetadataTokens() {
        val line = """{"candidates":[{"content":{"parts":[{"text":"Hello"}]}}],"usageMetadata":{"totalTokenCount":128}}"""
        val parsed = GeminiDirectRestClient.parseSseChunkJson(line)
        assertEquals("Hello", parsed.textDelta)
        assertEquals(128, parsed.totalTokens)
    }

    @Test
    fun a2uiSafety_andVisionAgentAwaitUserInput_behaveProperly() {
        assertTrue(ZioA2uiSchema.isSafeActionCommand("open gmail"))
        assertFalse(ZioA2uiSchema.isSafeActionCommand("open gmail && rm -rf /"))
        assertFalse(ZioA2uiSchema.isSafeActionCommand("https://evil.example.com"))

        val awaiting = AgentMissionState(
            status = AgentMissionStatus.AWAITING_USER_INPUT,
            pendingUserQuestion = "Which contact should I pick?",
        )
        assertTrue(awaiting.isRunning)
        assertTrue(awaiting.status.isActive)
    }
}
