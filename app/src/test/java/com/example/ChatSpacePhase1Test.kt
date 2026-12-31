package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.chatspace.data.ChatSpaceCodec
import com.example.chatspace.data.ChatSpaceStore
import com.example.chatspace.model.ChatGenerationRequest
import com.example.chatspace.model.ChatKeystoreCrypto
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.model.ThinkingLevelOption
import com.example.chatspace.providers.AnthropicAdapter
import com.example.chatspace.providers.ChatProviderRegistry
import com.example.chatspace.providers.ChatStreamEvent
import com.example.chatspace.providers.GeminiByoAdapter
import com.example.chatspace.providers.OpenAiCompatibleAdapter
import com.example.system.ConsoleArchiveStore
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatSpacePhase1Test {

    @Test
    fun providerConfigStartsCompletelyEmpty() {
        val cfg = ModelProviderConfig()
        assertEquals("", cfg.name)
        assertEquals("", cfg.baseUrl)
        assertEquals("", cfg.modelId)
        assertEquals("", cfg.keyPreview)
        assertFalse(cfg.capabilities.tools)
        assertFalse(cfg.capabilities.vision)
        assertFalse(cfg.capabilities.imageGen)
        assertFalse(cfg.capabilities.thinking)
    }

    @Test
    fun keystoreCryptoRoundTripAndMasking() {
        val secret = "sk-test-secret-value-1234567890"
        val enc = ChatKeystoreCrypto.encryptString(secret)
        assertNotEquals(secret, enc)
        assertFalse(enc.contains("secret-value"))
        assertEquals(secret, ChatKeystoreCrypto.decryptString(enc))
        assertEquals("sk-t••••7890", ChatKeystoreCrypto.maskApiKey(secret))
    }

    @Test
    fun storeRoundTripAndIdempotentConsoleMigration() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val consoleStore = ConsoleArchiveStore(app)
        val branch = ConsoleBranch(
            id = "legacy_branch_1",
            title = "Earlier Voice Session",
            entries = listOf(
                ConsoleEntry(
                    id = "e1",
                    kind = ConsoleEntryKind.VOICE_INPUT,
                    text = "Check my battery",
                ),
                ConsoleEntry(
                    id = "e2",
                    kind = ConsoleEntryKind.JARVIS_REPLY,
                    text = "Battery is at 82%.",
                    modelName = "custom-model",
                ),
            ),
        )
        consoleStore.save(listOf(branch))

        val chatStore = ChatSpaceStore(app)
        val firstAdded = chatStore.migrateConsoleArchiveIfNeeded(consoleStore)
        assertEquals(1, firstAdded)

        // Running migration again must be idempotent
        val secondAdded = chatStore.migrateConsoleArchiveIfNeeded(consoleStore)
        assertEquals(0, secondAdded)

        // Original console archive must remain untouched
        val stillThere = consoleStore.load()
        assertEquals(1, stillThere.size)
        assertEquals(2, stillThere.first().entries.size)

        val threads = chatStore.loadThreads()
        assertEquals(1, threads.size)
        assertTrue(threads.first().migratedFromConsole)
        assertEquals(2, threads.first().messages.size)
        assertEquals(ChatRole.USER, threads.first().messages[0].role)
        assertEquals("Check my battery", threads.first().messages[0].text)
        assertEquals(ChatRole.ASSISTANT, threads.first().messages[1].role)
        assertEquals("Battery is at 82%.", threads.first().messages[1].text)

        // Provider metadata & encrypted API key round-trip
        val provider = ModelProviderConfig(
            id = "p_test",
            name = "My Endpoint",
            apiType = ProviderApiType.OPENAI_COMPAT,
            baseUrl = "https://example.invalid/v1",
            modelId = "my-model-id",
            capabilities = ModelCapabilities(tools = true, vision = false, imageGen = false, thinking = true),
            keyPreview = ChatKeystoreCrypto.maskApiKey("test-key-abcdef123456"),
        )
        chatStore.saveProviders(listOf(provider))
        chatStore.saveApiKey(provider.id, "test-key-abcdef123456")

        assertEquals(1, chatStore.loadProviders().size)
        assertEquals("test-key-abcdef123456", chatStore.loadApiKey(provider.id))
        chatStore.deleteApiKey(provider.id)
        assertEquals(null, chatStore.loadApiKey(provider.id))
    }

    @Test
    fun exportBuildersProduceMarkdownAndJson() {
        val thread = ChatThread(
            id = "t1",
            workspaceId = "workspace_default",
            title = "Build Notes",
            messages = listOf(
                ChatMessage(role = ChatRole.USER, text = "Hello"),
                ChatMessage(role = ChatRole.ASSISTANT, text = "Hi there!", reasoningSummary = "Simple greeting"),
            ),
        )
        val md = ChatSpaceCodec.exportThreadMarkdown(thread)
        assertTrue(md.contains("# Build Notes"))
        assertTrue(md.contains("Simple greeting"))
        assertTrue(md.contains("Hi there!"))

        val json = ChatSpaceCodec.exportThreadJson(thread)
        assertTrue(json.contains("\"title\": \"Build Notes\""))
        assertTrue(json.contains("\"Hi there!\""))
    }

    @Test
    fun adaptersMapThinkingAndParseSseStrictlyFromApi() {
        val registry = ChatProviderRegistry()
        ProviderApiType.entries.forEach { type ->
            registry.adapterFor(type)
        }

        val req = ChatGenerationRequest(
            messages = listOf(ChatMessage(role = ChatRole.USER, text = "Test")),
            thinkingLevel = ThinkingLevelOption.HARD,
        )

        // OpenAI-compatible
        val openAi = OpenAiCompatibleAdapter()
        val openAiCfg = ModelProviderConfig(
            modelId = "m1",
            capabilities = ModelCapabilities(thinking = true),
        )
        val openAiBody = openAi.buildRequestBody(req, openAiCfg)
        assertEquals("high", openAiBody.getString("reasoning_effort"))

        val openAiEvents = openAi.parseSseLine(
            """data: {"choices":[{"delta":{"reasoning_content":"step 1","content":"answer"}}],"usage":{"prompt_tokens":10,"completion_tokens":5}}""",
        )
        assertTrue(openAiEvents.contains(ChatStreamEvent.ReasoningDelta("step 1")))
        assertTrue(openAiEvents.contains(ChatStreamEvent.Delta("answer")))
        assertTrue(openAiEvents.contains(ChatStreamEvent.Usage(10, 5)))

        // Without reasoning_content, must NOT fabricate ReasoningDelta
        val openAiPlain = openAi.parseSseLine("""data: {"choices":[{"delta":{"content":"plain"}}]}""")
        assertTrue(openAiPlain.none { it is ChatStreamEvent.ReasoningDelta })

        // Gemini BYO
        val gemini = GeminiByoAdapter()
        val geminiBody = gemini.buildRequestBody(req, openAiCfg)
        assertEquals(
            "HIGH",
            geminiBody.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel"),
        )
        val geminiEvents = gemini.parseSseLine(
            """data: {"candidates":[{"content":{"parts":[{"text":"hmm","thought":true},{"text":"done"}]}}],"usageMetadata":{"promptTokenCount":7,"candidatesTokenCount":3}}""",
        )
        assertTrue(geminiEvents.contains(ChatStreamEvent.ReasoningDelta("hmm")))
        assertTrue(geminiEvents.contains(ChatStreamEvent.Delta("done")))
        assertTrue(geminiEvents.contains(ChatStreamEvent.Usage(7, 3)))

        // Anthropic
        val anthropic = AnthropicAdapter()
        val anthBody = anthropic.buildRequestBody(req, openAiCfg)
        assertEquals(16384, anthBody.getJSONObject("thinking").getInt("budget_tokens"))
        assertTrue(anthBody.getInt("max_tokens") > 16384)
        val anthThought = anthropic.parseSseLine(
            """data: {"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"pondering"}}""",
        )
        assertTrue(anthThought.contains(ChatStreamEvent.ReasoningDelta("pondering")))
        val anthText = anthropic.parseSseLine(
            """data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"result"}}""",
        )
        assertTrue(anthText.contains(ChatStreamEvent.Delta("result")))
    }
}
