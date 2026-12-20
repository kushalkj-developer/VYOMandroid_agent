package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.voice.ActiveChatSession
import com.example.voice.ChatHistoryCodec
import com.example.voice.ChatHistoryNormalizer
import com.example.voice.ChatTurn
import com.example.voice.EpisodicCategory
import com.example.voice.EpisodicMemory
import com.example.voice.EpisodicMemoryEngine
import com.example.voice.GeminiDirectRestClient
import com.example.voice.MemoryContradictionEngine
import com.example.voice.MemoryVaultCategory
import com.example.voice.PersistentChatHistoryStore
import com.example.voice.RollingSummaryEngine
import com.example.voice.SensitiveDataFilter
import com.example.voice.VoiceEngineViewModel
import com.example.voice.ZioMemoryContextAssembler
import com.google.firebase.ai.type.content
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
class LongTermMemoryAndHistoryTest {

    @Test
    fun persistentChatHistoryStore_roundTripsSession() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = PersistentChatHistoryStore(app)
        store.clear()

        val original = ActiveChatSession(
            sessionId = "session-123",
            rollingSummary = "User: Hi | Z.I.O: Hello, Sir.",
            turns = listOf(
                ChatTurn(id = "t1", sessionId = "session-123", role = "user", text = "What is Kotlin?", timestampMillis = 100L),
                ChatTurn(id = "t2", sessionId = "session-123", role = "model", text = "A modern JVM and Android language.", timestampMillis = 101L),
            ),
            updatedAtMillis = 101L,
        )
        store.save(original)
        val loaded = store.load()

        assertEquals("session-123", loaded.sessionId)
        assertEquals(original.rollingSummary, loaded.rollingSummary)
        assertEquals(2, loaded.turns.size)
        assertEquals("user", loaded.turns[0].role)
        assertEquals("model", loaded.turns[1].role)
        store.clear()
    }

    @Test
    fun chatHistoryNormalizer_enforcesStrictAlternationAnd16TurnCap() {
        val messy = buildList {
            add(ChatTurn(sessionId = "s", role = "model", text = "Orphan model first"))
            add(ChatTurn(sessionId = "s", role = "user", text = "   "))
            add(ChatTurn(sessionId = "s", role = "model", text = "[Offline] Failed"))
            for (i in 1..12) {
                add(ChatTurn(sessionId = "s", role = "user", text = "User $i"))
                if (i == 3) {
                    add(ChatTurn(sessionId = "s", role = "user", text = "User $i duplicate"))
                }
                add(ChatTurn(sessionId = "s", role = "model", text = "Model $i"))
                if (i == 5) {
                    add(ChatTurn(sessionId = "s", role = "model", text = "Error: transient"))
                }
            }
            add(ChatTurn(sessionId = "s", role = "user", text = "Dangling user"))
        }

        val normalized = ChatHistoryNormalizer.normalizeAlternating(
            turns = messy,
            maxTurns = ChatHistoryNormalizer.DEFAULT_MAX_TURNS,
            mustEndWithModel = true,
        )

        assertTrue(normalized.isNotEmpty())
        assertTrue(normalized.size <= 16)
        assertEquals("user", normalized.first().role)
        assertEquals("model", normalized.last().role)
        for (i in 1 until normalized.size) {
            assertTrue(normalized[i].role != normalized[i - 1].role)
        }
        assertTrue(normalized.none { it.text.contains("Error:") || it.text.contains("[Offline]") })
    }

    @Test
    fun rollingSummaryEngine_trimsPast20TurnsAndCapsDigest() {
        val turns = (1..26).map { i ->
            ChatTurn(
                sessionId = "s1",
                role = if (i % 2 == 1) "user" else "model",
                text = "Turn message number $i about Android architecture and memory.",
                timestampMillis = i.toLong(),
            )
        }
        val trimmed = RollingSummaryEngine.trimIfNeeded(
            turns = turns,
            existingSummary = "",
            maxRawTurns = 20,
            maxSummaryChars = 220,
        )
        assertEquals(20, trimmed.keptTurns.size)
        assertEquals(6, trimmed.trimmedCount)
        assertTrue(trimmed.rollingSummary.isNotBlank())
        assertTrue(trimmed.rollingSummary.length <= 220)

        val branches = listOf(
            ConsoleBranch(
                id = "active",
                title = "Active Chat",
                updatedAtMillis = 500L,
                entries = listOf(ConsoleEntry(kind = ConsoleEntryKind.TEXT_INPUT, text = "Should be skipped")),
            ),
            ConsoleBranch(
                id = "b1",
                title = "Trip",
                updatedAtMillis = 400L,
                entries = listOf(
                    ConsoleEntry(kind = ConsoleEntryKind.TEXT_INPUT, text = "Plan Kyoto trip"),
                    ConsoleEntry(kind = ConsoleEntryKind.JARVIS_REPLY, text = "Start with Fushimi Inari"),
                ),
            ),
            ConsoleBranch(
                id = "b2",
                title = "Gym",
                updatedAtMillis = 300L,
                entries = listOf(ConsoleEntry(kind = ConsoleEntryKind.TEXT_INPUT, text = "Leg day split")),
            ),
            ConsoleBranch(
                id = "b3",
                title = "Books",
                updatedAtMillis = 200L,
                entries = listOf(ConsoleEntry(kind = ConsoleEntryKind.TEXT_INPUT, text = "Recommend sci-fi")),
            ),
            ConsoleBranch(
                id = "b4",
                title = "Oldest",
                updatedAtMillis = 100L,
                entries = listOf(ConsoleEntry(kind = ConsoleEntryKind.TEXT_INPUT, text = "Very old")),
            ),
        )
        val digest = RollingSummaryEngine.buildCrossChatDigest(branches, activeBranchId = "active", maxSessions = 3)
        assertFalse(digest.contains("Active Chat"))
        assertTrue(digest.contains("Trip"))
        assertTrue(digest.contains("Gym"))
        assertTrue(digest.contains("Books"))
        assertFalse(digest.contains("Oldest"))
    }

    @Test
    fun sensitiveDataFilter_blocksSecretsFromMemory() {
        assertTrue(SensitiveDataFilter.containsSensitiveSecret("My OTP is 482910"))
        assertTrue(SensitiveDataFilter.containsSensitiveSecret("Remember my password is hunter2"))
        assertTrue(SensitiveDataFilter.containsSensitiveSecret("My PIN code is 7391"))
        assertTrue(SensitiveDataFilter.containsSensitiveSecret("Card number 4111 1111 1111 1111"))
        assertTrue(SensitiveDataFilter.containsSensitiveSecret("API key AIzaSyD1234567890abcdefghij123456"))
        assertTrue(SensitiveDataFilter.containsSensitiveSecret("Token sk-1234567890abcdefghijklmnop"))
        assertFalse(SensitiveDataFilter.containsSensitiveSecret("My favorite color is electric blue"))
        assertFalse(SensitiveDataFilter.containsSensitiveSecret("My exam date is May 14"))
    }

    @Test
    fun memoryContradictionEngine_replacesContradictionsDeduplicatesAndForgets() {
        val existing = listOf(
            EpisodicMemory(
                id = "m1",
                fact = "My favorite voice is Charon",
                category = EpisodicCategory.PREFERENCE,
                keywords = EpisodicMemoryEngine.tokenize("My favorite voice is Charon"),
                createdAtMillis = 100L,
                pinned = true,
            ),
            EpisodicMemory(
                id = "m2",
                fact = "My exam date is April 10",
                category = EpisodicCategory.FACT,
                keywords = EpisodicMemoryEngine.tokenize("My exam date is April 10"),
                createdAtMillis = 100L,
            ),
        )
        val incoming = listOf(
            EpisodicMemory(
                id = "m3",
                fact = "My favorite voice is Kore",
                category = EpisodicCategory.PREFERENCE,
                keywords = EpisodicMemoryEngine.tokenize("My favorite voice is Kore"),
                createdAtMillis = 200L,
            ),
            EpisodicMemory(
                id = "m4",
                fact = "My exam date is May 22",
                category = EpisodicCategory.FACT,
                keywords = EpisodicMemoryEngine.tokenize("My exam date is May 22"),
                createdAtMillis = 200L,
            ),
            EpisodicMemory(
                id = "m5",
                fact = "My password is secret123",
                category = EpisodicCategory.FACT,
                keywords = listOf("password", "secret123"),
                createdAtMillis = 200L,
            ),
        )
        val merged = MemoryContradictionEngine.upsertWithDeduplication(existing, incoming)
        assertEquals(2, merged.size)
        val voice = merged.first { it.id == "m1" }
        assertTrue(voice.fact.contains("Kore"))
        assertTrue(voice.pinned)
        val exam = merged.first { it.id == "m2" }
        assertTrue(exam.fact.contains("May 22"))

        val (afterForget, removed) = MemoryContradictionEngine.forgetMatching(merged, "exam date")
        assertEquals(1, removed)
        assertEquals(1, afterForget.size)
    }

    @Test
    fun contextAssembler_prioritizesPinnedAndRelevantFacts() {
        val memories = listOf(
            EpisodicMemory(
                id = "pin",
                fact = "User's sister is Maya",
                category = EpisodicCategory.FACT,
                keywords = EpisodicMemoryEngine.tokenize("sister Maya"),
                createdAtMillis = 100L,
                pinned = true,
                vaultCategory = MemoryVaultCategory.PEOPLE.name,
            ),
            EpisodicMemory(
                id = "rel",
                fact = "Working on VoiceOrb Android project",
                category = EpisodicCategory.CONTEXT,
                keywords = EpisodicMemoryEngine.tokenize("VoiceOrb Android project"),
                createdAtMillis = 200L,
            ),
        )
        val assembled = ZioMemoryContextAssembler.assemble(
            usePreviousChatsAndMemory = true,
            crossChatEnabled = false,
            memories = memories,
            query = "How should I improve my Android project?",
            rollingSummary = "Discussed Jetpack Compose.",
            consoleBranches = emptyList(),
            activeBranchId = null,
        )
        assertEquals("MEMORY RECALLED", assembled.recalledBadge)
        assertTrue(assembled.memoryBlock.contains("Maya"))
        assertTrue(assembled.memoryBlock.contains("VoiceOrb"))
        assertTrue(assembled.memoryBlock.contains("Jetpack Compose"))

        val disabled = ZioMemoryContextAssembler.assemble(
            usePreviousChatsAndMemory = false,
            crossChatEnabled = true,
            memories = memories,
            query = "Android project",
            rollingSummary = "Old",
            consoleBranches = emptyList(),
            activeBranchId = null,
        )
        assertEquals("", disabled.memoryBlock)
        assertEquals("", disabled.recalledBadge)
    }

    @Test
    fun geminiDirectRestClient_buildChatPayloadNormalizesAlternatingHistory() {
        val rawHistory = buildList {
            add(content("model") { text("Leading model ignored") })
            for (i in 1..10) {
                add(content("user") { text("Q$i") })
                add(content("model") { text("A$i") })
            }
            add(content("user") { text("Unanswered user ignored") })
        }
        val payload = GeminiDirectRestClient.buildChatPayloadJson(
            modelName = "gemini-3.5-flash-lite",
            thinkingLevel = "MINIMAL",
            systemInstruction = "System rules here",
            history = rawHistory,
            userPrompt = "Final question",
        )
        val json = JSONObject(payload)
        val contents = json.getJSONArray("contents")
        // Max 16 history turns + 1 current user prompt = 17 entries.
        assertTrue(contents.length() <= 17)
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("user", contents.getJSONObject(contents.length() - 1).getString("role"))
        for (i in 1 until contents.length()) {
            val prev = contents.getJSONObject(i - 1).getString("role")
            val curr = contents.getJSONObject(i).getString("role")
            assertTrue("Expected alternating roles at $i", prev != curr)
        }
    }

    @Test
    fun voiceCommands_parseMemoryAndChatContinuityCommands() {
        assertEquals(
            LocalDeviceCommand.WhatDoYouRemember,
            VoiceDeviceCommandHandler.parse("What do you remember about me?"),
        )
        assertEquals(
            LocalDeviceCommand.ForgetMemory("my old exam date"),
            VoiceDeviceCommandHandler.parse("Forget that my old exam date"),
        )
        assertEquals(
            LocalDeviceCommand.StartFreshChat,
            VoiceDeviceCommandHandler.parse("Start a fresh chat"),
        )
        assertEquals(
            LocalDeviceCommand.ContinueLastChat,
            VoiceDeviceCommandHandler.parse("Continue our last chat"),
        )
    }

    @Test
    fun viewModel_persistsMemoryTogglesPinEditAndRejectsSecrets() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.clearEpisodicMemories()

        vm.setUsePreviousChatsAndMemory(false)
        vm.setAutoLearnFactsFromChats(false)
        vm.setContinueLastChatOnOpen(false)
        vm.setCrossChatMemoryEnabled(false)

        val reloaded = VoiceEngineViewModel(app)
        assertFalse(reloaded.uiState.value.settings.usePreviousChatsAndMemory)
        assertFalse(reloaded.uiState.value.settings.autoLearnFactsFromChats)
        assertFalse(reloaded.uiState.value.settings.continueLastChatOnOpen)
        assertFalse(reloaded.uiState.value.settings.crossChatMemoryEnabled)

        assertFalse(reloaded.addManualEpisodicMemory("My OTP code is 991122"))
        assertTrue(reloaded.addManualEpisodicMemory("I live in Tokyo", vaultCategory = MemoryVaultCategory.PROFILE))
        val id = reloaded.uiState.value.episodicMemories.first().id
        reloaded.togglePinEpisodicMemory(id)
        assertTrue(reloaded.uiState.value.episodicMemories.first().pinned)
        assertTrue(reloaded.editEpisodicMemory(id, "I live in Osaka"))
        assertEquals("I live in Osaka", reloaded.uiState.value.episodicMemories.first().fact)

        // Restore defaults cleanly.
        reloaded.setUsePreviousChatsAndMemory(true)
        reloaded.setAutoLearnFactsFromChats(true)
        reloaded.setContinueLastChatOnOpen(true)
        reloaded.setCrossChatMemoryEnabled(true)
        reloaded.clearEpisodicMemories()
    }
}
