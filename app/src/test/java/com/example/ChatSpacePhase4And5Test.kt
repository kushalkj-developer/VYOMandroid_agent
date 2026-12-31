package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.chatspace.data.ChatSpaceCodec
import com.example.chatspace.extras.ChatExtrasStore
import com.example.chatspace.extras.SavedPromptItem
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatThread
import com.example.chatspace.search.SearchProviderType
import com.example.chatspace.search.SearchSource
import com.example.chatspace.search.WebSearchClient
import com.example.chatspace.search.WebSearchConfig
import com.example.chatspace.terminal.AnsiEscapeCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatSpacePhase4And5Test {

    @Test
    fun parseResults_handlesAllFiveSearchProviders() {
        val client = WebSearchClient()

        val tavilyJson = """{"results":[{"title":"T1","url":"https://t.example/1","content":"Hello Tavily"}]}"""
        val tavily = client.parseResults(SearchProviderType.TAVILY, tavilyJson, 5)
        assertEquals(1, tavily.size)
        assertEquals("T1", tavily[0].title)
        assertEquals("Hello Tavily", tavily[0].snippet)

        val serperJson = """{"organic":[{"title":"S1","link":"https://s.example/1","snippet":"Hello Serper"}]}"""
        val serper = client.parseResults(SearchProviderType.SERPER, serperJson, 5)
        assertEquals(1, serper.size)
        assertEquals("https://s.example/1", serper[0].url)

        val braveJson = """{"web":{"results":[{"title":"B1","url":"https://b.example/1","description":"Hello Brave"}]}}"""
        val brave = client.parseResults(SearchProviderType.BRAVE, braveJson, 5)
        assertEquals(1, brave.size)
        assertEquals("Hello Brave", brave[0].snippet)

        val searxJson = """{"results":[{"title":"X1","url":"https://x.example/1","content":"Hello SearXNG"}]}"""
        val searx = client.parseResults(SearchProviderType.SEARXNG, searxJson, 5)
        assertEquals(1, searx.size)
        assertEquals("X1", searx[0].title)

        val customJson = """{"items":[{"title":"C1","link":"https://c.example/1","snippet":"Custom item"}]}"""
        val custom = client.parseResults(SearchProviderType.CUSTOM_REST, customJson, 5)
        assertEquals(1, custom.size)
        assertEquals("Custom item", custom[0].snippet)
    }

    @Test
    fun ansiCleaner_stripsColorAndCursorSequences() {
        val raw = "\u001B[32mPASS\u001B[0m \u001B[1;34mfile.kt\u001B[0m\u001B[2K"
        assertEquals("PASS file.kt", AnsiEscapeCleaner.strip(raw))
    }

    @Test
    fun codec_roundTripsSearchSources() {
        val thread = ChatThread(
            id = "t_sources",
            workspaceId = "ws_1",
            title = "Search Test",
            messages = listOf(
                ChatMessage(
                    id = "m1",
                    role = ChatRole.ASSISTANT,
                    text = "Here is what I found.",
                    searchSources = listOf(
                        SearchSource(title = "Android Docs", url = "https://developer.android.com", snippet = "Official docs"),
                        SearchSource(title = "Kotlin", url = "https://kotlinlang.org", snippet = "Kotlin lang"),
                    ),
                ),
            ),
        )
        val encoded = ChatSpaceCodec.encodeThreads(listOf(thread))
        val decoded = ChatSpaceCodec.decodeThreads(encoded)
        assertEquals(1, decoded.size)
        val sources = decoded[0].messages[0].searchSources
        assertEquals(2, sources.size)
        assertEquals("Android Docs", sources[0].title)
        assertEquals("https://kotlinlang.org", sources[1].url)
        assertEquals("Official docs", sources[0].snippet)
    }

    @Test
    fun extrasStore_roundTripsPromptsMemorySearchConfigAndFallback() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = ChatExtrasStore(ctx)

        val prompts = listOf(
            SavedPromptItem(id = "p1", title = "Code Review", content = "Review this diff carefully.", isSkill = true),
            SavedPromptItem(id = "p2", title = "Summarize", content = "Give 3 bullet points.", isSkill = false),
        )
        store.savePrompts(prompts)
        val loadedPrompts = store.loadPrompts()
        assertEquals(2, loadedPrompts.size)
        assertEquals("Code Review", loadedPrompts[0].title)
        assertTrue(loadedPrompts[0].isSkill)

        store.saveWorkspaceMemory("ws_demo", "Use Jetpack Compose and Material 3.")
        assertEquals("Use Jetpack Compose and Material 3.", store.loadWorkspaceMemory("ws_demo"))
        assertEquals("", store.loadWorkspaceMemory("ws_other"))

        val cfg = WebSearchConfig(
            provider = SearchProviderType.BRAVE,
            endpointUrl = "https://api.search.brave.com/res/v1/web/search",
            enabled = true,
        )
        store.saveSearchConfig(cfg, "brv_secret_key_123456")
        val loadedCfg = store.loadSearchConfig()
        assertEquals(SearchProviderType.BRAVE, loadedCfg.provider)
        assertTrue(loadedCfg.enabled)
        assertTrue(loadedCfg.isReady)
        assertEquals("brv_secret_key_123456", store.loadSearchApiKey())

        store.setAutoFallbackEnabled(false)
        assertFalse(store.isAutoFallbackEnabled())
        store.setAutoFallbackEnabled(true)
        assertTrue(store.isAutoFallbackEnabled())
    }
}
