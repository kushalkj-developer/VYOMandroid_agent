package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.voice.ChatTurn
import com.example.voice.CustomMasterPromptHelper
import com.example.voice.EpisodicCategory
import com.example.voice.EpisodicMemory
import com.example.voice.EpisodicMemoryEngine
import com.example.voice.PipelineIntent
import com.example.voice.PipelineStage
import com.example.voice.StandingRuleStore
import com.example.voice.VoiceEngineViewModel
import com.example.voice.ZioRequestPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZioRequestPipelineTest {

    @Test
    fun prepareRequest_executesStrict5StageOrderAndOrdersSystemInstruction() {
        val memory = EpisodicMemory(
            id = "m1",
            fact = "I study computer science",
            category = EpisodicCategory.FACT,
            keywords = EpisodicMemoryEngine.tokenize("study computer science"),
            createdAtMillis = 100L,
            pinned = true,
        )
        val rule = ZioRequestPipeline.buildStandingRule(
            trigger = "study check",
            actionOrReply = "Remind me to take a 5-minute break",
        )
        val turns = listOf(
            ChatTurn(sessionId = "s1", role = "user", text = "Let's plan today", timestampMillis = 1L),
            ChatTurn(sessionId = "s1", role = "model", text = "Certainly, Sir.", timestampMillis = 2L),
        )

        val prepared = ZioRequestPipeline.prepareRequest(
            userInput = "study check please",
            respectAndPersonaBlock = "Always be courteous and address user as Sir.",
            customMasterPrompt = "Reply in Hinglish and keep answers crisp.",
            applyCustomPrompt = true,
            usePreviousChatsAndMemory = true,
            crossChatEnabled = false,
            memories = listOf(memory),
            standingRules = listOf(rule),
            chatTurns = turns,
            rollingSummary = "Earlier we planned morning study.",
            consoleBranches = emptyList(),
            activeBranchId = null,
            engineLabel = "Gemini REST (Key)",
        )

        assertEquals(
            listOf(
                PipelineStage.INPUT,
                PipelineStage.MEMORY,
                PipelineStage.CHAT_HISTORY,
                PipelineStage.API,
                PipelineStage.OUTPUT,
            ),
            prepared.trace.stagesExecuted,
        )
        assertTrue(prepared.customMasterPromptApplied)
        assertEquals(2, prepared.chatHistoryTurnCount)
        assertTrue(prepared.rollingSummaryActive)

        val sys = prepared.assembledSystemInstruction
        val personaIdx = sys.indexOf("Always be courteous")
        val promptIdx = sys.indexOf("[Custom Master Prompt:")
        val memIdx = sys.indexOf("I study computer science")
        val ruleIdx = sys.indexOf("MATCHED STANDING RULE")
        assertTrue("Persona must appear first", personaIdx >= 0)
        assertTrue("Custom Master Prompt must follow Persona", promptIdx > personaIdx)
        assertTrue("Saved Memories must follow Custom Master Prompt", memIdx > promptIdx)
        assertTrue("Active/Matched Rules must follow Saved Memories", ruleIdx > memIdx)
    }

    @Test
    fun parseInputIntent_detectsExplicitMemoryAndStandingRuleSaves() {
        val mem1 = ZioRequestPipeline.parseInputIntent("Remember this: my bike is parked near gate 2", emptyList())
        assertTrue(mem1 is PipelineIntent.ExplicitMemorySave)
        assertEquals("my bike is parked near gate 2", (mem1 as PipelineIntent.ExplicitMemorySave).fact)

        val mem2 = ZioRequestPipeline.parseInputIntent("Remember that my dentist is Dr. Rao", emptyList())
        assertTrue(mem2 is PipelineIntent.ExplicitMemorySave)
        assertEquals("my dentist is Dr. Rao", (mem2 as PipelineIntent.ExplicitMemorySave).fact)

        val mem3 = ZioRequestPipeline.parseInputIntent("Save to memory my flight leaves at 6 AM", emptyList())
        assertTrue(mem3 is PipelineIntent.ExplicitMemorySave)
        assertEquals("my flight leaves at 6 AM", (mem3 as PipelineIntent.ExplicitMemorySave).fact)

        val rule1 = ZioRequestPipeline.parseInputIntent("Remember whenever I say night mode, turn on flashlight", emptyList())
        assertTrue(rule1 is PipelineIntent.ExplicitRuleSave)
        assertEquals("night mode", (rule1 as PipelineIntent.ExplicitRuleSave).trigger)
        assertEquals("turn on flashlight", (rule1 as PipelineIntent.ExplicitRuleSave).actionOrReply)

        val rule2 = ZioRequestPipeline.parseInputIntent("Whenever I say coffee break, reply Enjoy your espresso Sir", emptyList())
        assertTrue(rule2 is PipelineIntent.ExplicitRuleSave)
        assertEquals("coffee break", (rule2 as PipelineIntent.ExplicitRuleSave).trigger)
        assertEquals("Enjoy your espresso Sir", (rule2 as PipelineIntent.ExplicitRuleSave).actionOrReply)
    }

    @Test
    fun standingRules_matchBothDeviceActionsAndCustomReplyRules() {
        val flashlightRule = ZioRequestPipeline.buildStandingRule("dark room", "turn on flashlight")
        val replyRule = ZioRequestPipeline.buildStandingRule("pep talk", "Give me a short motivating quote")
        val disabledRule = ZioRequestPipeline.buildStandingRule("secret word", "turn off flashlight").copy(enabled = false)
        val rules = listOf(flashlightRule, replyRule, disabledRule)

        assertTrue(flashlightRule.isDeviceAction)
        assertFalse(replyRule.isDeviceAction)

        val deviceIntent = ZioRequestPipeline.parseInputIntent("dark room", rules)
        assertTrue(deviceIntent is PipelineIntent.MatchedStandingRule)
        assertEquals(LocalDeviceCommand.SetTorch(true), (deviceIntent as PipelineIntent.MatchedStandingRule).deviceCommand)

        val replyIntent = ZioRequestPipeline.parseInputIntent("give me a pep talk", rules)
        assertTrue(replyIntent is PipelineIntent.MatchedStandingRule)
        assertEquals(replyRule.id, (replyIntent as PipelineIntent.MatchedStandingRule).rule.id)

        val ignoredIntent = ZioRequestPipeline.parseInputIntent("secret word", rules)
        assertEquals(PipelineIntent.StandardQuery, ignoredIntent)
    }

    @Test
    fun voiceCommands_parsePromptRulesDeleteAndClearChatKeepMemory() {
        assertEquals(LocalDeviceCommand.ReadCustomPrompt, VoiceDeviceCommandHandler.parse("Read my custom prompt"))
        assertEquals(LocalDeviceCommand.ListSavedRules, VoiceDeviceCommandHandler.parse("List my saved rules"))
        assertEquals(LocalDeviceCommand.DeleteRule("dark room"), VoiceDeviceCommandHandler.parse("Delete rule dark room"))
        assertEquals(
            LocalDeviceCommand.ClearChatHistoryKeepMemory,
            VoiceDeviceCommandHandler.parse("Clear chat history (keep memory)"),
        )
    }

    @Test
    fun clearChatHistoryKeepMemory_preservesPromptMemoriesAndRules() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val ruleStore = StandingRuleStore(app)
        ruleStore.clear()

        val vm = VoiceEngineViewModel(app)
        vm.clearEpisodicMemories()
        vm.setCustomMasterPrompt("Always reply in 2 sentences.")
        vm.setApplyCustomPromptEnabled(true)
        vm.setShowPipelineTrace(true)
        assertTrue(vm.addManualEpisodicMemory("My favorite team is Arsenal"))
        val rule = vm.addStandingRule("focus check", "turn on busy mode")
        assertTrue(rule != null)

        vm.clearChatHistoryKeepMemory()

        val reloaded = VoiceEngineViewModel(app)
        assertEquals("Always reply in 2 sentences.", reloaded.uiState.value.settings.customMasterPrompt)
        assertTrue(reloaded.uiState.value.settings.applyCustomPromptEnabled)
        assertTrue(reloaded.uiState.value.settings.showPipelineTrace)
        assertTrue(reloaded.uiState.value.episodicMemories.any { it.fact.contains("Arsenal") })
        assertTrue(reloaded.uiState.value.standingRules.any { it.trigger == "focus check" })
        assertTrue(reloaded.uiState.value.liveMessages.isEmpty())

        val appended = CustomMasterPromptHelper.appendChip("Base", "Reply in Hinglish using Latin script.")
        assertTrue(appended.contains("Hinglish"))

        // Clean up test state.
        reloaded.resetCustomMasterPrompt()
        reloaded.setShowPipelineTrace(false)
        reloaded.clearEpisodicMemories()
        ruleStore.clear()
    }

    @Test
    fun memorySavedConditionalRules_parseQuotedAndMultilineAndWildcardTriggersAsExecutableActions() {
        val rawNote = """
            If input command : "open notes"
            Do : open "Google Keep"
        """.trimIndent()
        val pair = ZioRequestPipeline.extractRulePair(rawNote)
        assertEquals("open notes" to "open Google Keep", pair)
        assertTrue(ZioRequestPipeline.isActionableRuleAction("Do: open \"YouTube\""))

        val wildcardRuleNote = """If input command: "set my (...)" Do: open "Clock""""
        val matched = ZioRequestPipeline.parseInputIntent(
            rawText = "set my alarm",
            activeRules = emptyList(),
            savedNotes = listOf(rawNote, wildcardRuleNote),
        )
        assertTrue(matched is PipelineIntent.MatchedStandingRule)
        val ruleHit = matched as PipelineIntent.MatchedStandingRule
        assertEquals("open Clock", ruleHit.rule.actionOrReply)
        assertTrue(ZioRequestPipeline.isActionableRuleAction(ruleHit.rule.actionOrReply))

        val secondMatch = ZioRequestPipeline.parseInputIntent(
            rawText = "open notes",
            activeRules = emptyList(),
            episodicFacts = listOf(rawNote),
        )
        assertTrue(secondMatch is PipelineIntent.MatchedStandingRule)
        assertEquals(
            LocalDeviceCommand.OpenKeep,
            (secondMatch as PipelineIntent.MatchedStandingRule).deviceCommand,
        )

        val notionMatch = ZioRequestPipeline.parseInputIntent(
            rawText = "open brain",
            activeRules = emptyList(),
            savedNotes = listOf("""If input command: "open brain" Do: open "Notion""""),
        )
        assertTrue(notionMatch is PipelineIntent.MatchedStandingRule)
        assertEquals(
            LocalDeviceCommand.OpenApp("notion"),
            (notionMatch as PipelineIntent.MatchedStandingRule).deviceCommand,
        )
    }
}
