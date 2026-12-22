package com.example

import com.example.accessibility.AccessibilityActionOutcome
import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationParser
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ScrollDistance
import com.example.accessibility.UiNodeSnapshot
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.macro.AppMacroNodeMatcher
import com.example.macro.AppMacroRequest
import com.example.macro.ExternalAiTarget
import com.example.macro.MacroAccessibilityDriver
import com.example.macro.VoiceMacroParser
import com.example.macro.VoiceMacroRunner
import com.example.voice.DictationStyle
import com.example.voice.RambleDictationEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
class CrossAppAiBridgeAndDictationTest {

    // -------------------------------------------------------------------------
    // 1. VoiceMacroParser — Cross-App AI Bridge phrasings
    // -------------------------------------------------------------------------

    @Test
    fun parseCrossAppAiPrompt_matchesGeminiChatGptAndPerplexity() {
        val r1 = VoiceMacroParser.parseBuiltIn("ask Gemini app explain Kotlin flows and save to console")
        assertEquals(
            AppMacroRequest.CrossAppAiPrompt(
                target = ExternalAiTarget.GEMINI,
                prompt = "explain Kotlin flows",
                saveToConsole = true,
                returnToZio = true,
            ),
            r1,
        )

        val r2 = VoiceMacroParser.parseBuiltIn("open Gemini and ask summarize the Apollo 11 mission")
        assertEquals(
            AppMacroRequest.CrossAppAiPrompt(
                target = ExternalAiTarget.GEMINI,
                prompt = "summarize the Apollo 11 mission",
                saveToConsole = true,
                returnToZio = true,
            ),
            r2,
        )

        val r3 = VoiceMacroParser.parseBuiltIn("open ChatGPT and ask write a haiku about rain")
        assertEquals(
            AppMacroRequest.CrossAppAiPrompt(
                target = ExternalAiTarget.CHATGPT,
                prompt = "write a haiku about rain",
                saveToConsole = true,
                returnToZio = true,
            ),
            r3,
        )

        val r4 = VoiceMacroParser.parseBuiltIn("open Perplexity and ask latest Mars rover discoveries and save to vault")
        assertEquals(
            AppMacroRequest.CrossAppAiPrompt(
                target = ExternalAiTarget.PERPLEXITY,
                prompt = "latest Mars rover discoveries",
                saveToConsole = true,
                returnToZio = true,
            ),
            r4,
        )

        // Ensure VoiceDeviceCommandHandler routes these directly to RunAppMacro
        val routed = VoiceDeviceCommandHandler.parse("ask Gemini app explain quantum tunneling and save to console")
        assertTrue(routed is LocalDeviceCommand.RunAppMacro)
        val macroReq = (routed as LocalDeviceCommand.RunAppMacro).request
        assertTrue(macroReq is AppMacroRequest.CrossAppAiPrompt)
        assertEquals(ExternalAiTarget.GEMINI, (macroReq as AppMacroRequest.CrossAppAiPrompt).target)
        assertEquals("explain quantum tunneling", macroReq.prompt)
    }

    // -------------------------------------------------------------------------
    // 2. AppMacroNodeMatcher — AI App UI element matchers
    // -------------------------------------------------------------------------

    @Test
    fun aiNodeMatchers_locateInputSendStopCopyAndResponseText() {
        val inputNode = UiNodeSnapshot(
            id = "prompt_box",
            hintText = "Ask Gemini",
            className = "android.widget.EditText",
            boundsLeft = 40,
            boundsTop = 1900,
            boundsRight = 880,
            boundsBottom = 2040,
            editable = true,
            clickable = true,
        )
        val micNode = UiNodeSnapshot(
            id = "mic_btn",
            contentDescription = "Voice input",
            boundsLeft = 890,
            boundsTop = 1910,
            boundsRight = 970,
            boundsBottom = 2020,
            clickable = true,
        )
        val unlabeledSendIcon = UiNodeSnapshot(
            id = "right_icon_btn",
            contentDescription = "",
            boundsLeft = 975,
            boundsTop = 1910,
            boundsRight = 1055,
            boundsBottom = 2020,
            clickable = true,
        )
        val promptDisplay = UiNodeSnapshot(
            id = "user_prompt",
            text = "Explain Kotlin coroutines briefly",
            boundsLeft = 100,
            boundsTop = 300,
            boundsRight = 980,
            boundsBottom = 380,
        )
        val responseBody = UiNodeSnapshot(
            id = "ai_response",
            text = "Kotlin coroutines let you write asynchronous non-blocking code sequentially using suspend functions.",
            boundsLeft = 40,
            boundsTop = 440,
            boundsRight = 1040,
            boundsBottom = 720,
        )
        val footerNoise = UiNodeSnapshot(
            id = "footer",
            text = "Gemini can make mistakes, so double-check it.",
            boundsLeft = 40,
            boundsTop = 1800,
            boundsRight = 1040,
            boundsBottom = 1860,
        )
        val copyBtn = UiNodeSnapshot(
            id = "copy_btn",
            contentDescription = "Copy response",
            boundsLeft = 60,
            boundsTop = 740,
            boundsRight = 150,
            boundsBottom = 820,
            clickable = true,
        )
        val stopBtn = UiNodeSnapshot(
            id = "stop_btn",
            contentDescription = "Stop generating",
            boundsLeft = 900,
            boundsTop = 1910,
            boundsRight = 1020,
            boundsBottom = 2020,
            clickable = true,
        )

        val finishedNodes = listOf(inputNode, micNode, unlabeledSendIcon, promptDisplay, responseBody, footerNoise, copyBtn)
        assertEquals("prompt_box", AppMacroNodeMatcher.findAiPromptInput(finishedNodes)?.id)
        assertEquals("right_icon_btn", AppMacroNodeMatcher.findAiSendButton(finishedNodes, inputNode)?.id)
        assertNull(AppMacroNodeMatcher.findStopGeneratingButton(finishedNodes))
        assertEquals("copy_btn", AppMacroNodeMatcher.findCopyResponseButton(finishedNodes)?.id)
        assertEquals(
            responseBody.text,
            AppMacroNodeMatcher.extractAiResponseText(finishedNodes, "Explain Kotlin coroutines briefly"),
        )
        assertEquals(
            responseBody.text,
            AppMacroNodeMatcher.largestAiResponseBlock(finishedNodes, "Explain Kotlin coroutines briefly"),
        )

        val streamingNodes = finishedNodes + stopBtn
        assertNotNull(AppMacroNodeMatcher.findStopGeneratingButton(streamingNodes))
    }

    // -------------------------------------------------------------------------
    // 3. VoiceMacroRunner — Cross-App AI Bridge State Machine
    // -------------------------------------------------------------------------

    private class FakeAiDriver(
        private val onSnapshot: () -> List<UiNodeSnapshot>,
        private val onTapCopy: () -> Unit = {},
    ) : MacroAccessibilityDriver {
        var ready = true
        var activePkg = "com.google.android.apps.bard"
        var clipboard = "user_prior_note"
        var savedAppName = ""
        var savedPrompt = ""
        var savedResponse = ""
        var returnedToZio = false
        var fakeNowMs = 0L
        val banners = mutableListOf<String>()

        override fun isReady(): Boolean = ready
        override fun launchApp(target: String, fallbackPackages: List<String>): Result<String> = Result.success(target)
        override fun currentPackageName(): String = activePkg
        override suspend fun awaitWindowChange(packageHints: List<String>, timeoutMs: Long, requireTransition: Boolean): Boolean = true
        override suspend fun awaitContentChangeOrDelay(delayMs: Long) {}
        override fun snapshotNodes(): List<UiNodeSnapshot> = onSnapshot()
        override fun tapSnapshot(snapshot: UiNodeSnapshot, showHighlight: Boolean): AccessibilityActionOutcome {
            if (snapshot.contentDescription.contains("Copy", ignoreCase = true)) {
                onTapCopy()
            }
            return AccessibilityActionOutcome(true, "Tapped ${snapshot.id}.")
        }
        override fun tapNodeLabel(label: String, showHighlight: Boolean): AccessibilityActionOutcome =
            AccessibilityActionOutcome(true, "Tapped $label.")
        override fun typeText(text: String, preferSearchBox: Boolean, showHighlight: Boolean): AccessibilityActionOutcome =
            AccessibilityActionOutcome(true, "Typed $text.")
        override fun scroll(direction: ScrollDirection, distance: ScrollDistance, showHighlight: Boolean): AccessibilityActionOutcome =
            AccessibilityActionOutcome(true, "Scrolled.")
        override fun submitOrSend(showHighlight: Boolean): AccessibilityActionOutcome =
            AccessibilityActionOutcome(true, "Sent.")
        override fun readClipboardText(): String = clipboard
        override fun writeClipboardText(label: String, text: String): Boolean {
            clipboard = text
            return true
        }
        override suspend fun saveAiResponseToConsole(appName: String, prompt: String, response: String): Boolean {
            savedAppName = appName
            savedPrompt = prompt
            savedResponse = response
            return true
        }
        override fun bringZioToForeground() {
            returnedToZio = true
        }
        override fun publishStepBanner(banner: String) {
            banners.add(banner)
        }
        override fun clockMs(): Long = fakeNowMs
    }

    @Test
    fun runner_crossAppAi_harvestsViaCopyButton_restoresClipboard_andSavesToConsole() = runBlocking {
        val promptInput = UiNodeSnapshot(
            id = "prompt",
            hintText = "Ask Gemini",
            className = "android.widget.EditText",
            boundsLeft = 20,
            boundsTop = 1800,
            boundsRight = 850,
            boundsBottom = 1950,
            editable = true,
            clickable = true,
        )
        val sendBtn = UiNodeSnapshot(
            id = "send",
            contentDescription = "Send",
            boundsLeft = 870,
            boundsTop = 1800,
            boundsRight = 1020,
            boundsBottom = 1950,
            clickable = true,
        )
        val copyBtn = UiNodeSnapshot(
            id = "copy",
            contentDescription = "Copy response",
            boundsLeft = 40,
            boundsTop = 900,
            boundsRight = 140,
            boundsBottom = 980,
            clickable = true,
        )
        val responseNode = UiNodeSnapshot(
            id = "resp",
            text = "Visible fallback answer about Kotlin coroutines.",
            boundsLeft = 40,
            boundsTop = 400,
            boundsRight = 1000,
            boundsBottom = 800,
        )

        val expectedFullClipboard = "Full copied Gemini answer with markdown details about Kotlin coroutines."
        var driverRef: FakeAiDriver? = null
        val driver = FakeAiDriver(
            onSnapshot = { listOf(promptInput, sendBtn, responseNode, copyBtn) },
            onTapCopy = { driverRef?.clipboard = expectedFullClipboard },
        )
        driverRef = driver

        val runner = VoiceMacroRunner(
            driver = driver,
            aiPollIntervalMs = 20L,
            aiWaitTimeoutMs = 2_000L,
            aiStabilityMs = 100L,
            aiCopySettleMs = 20L,
            aiWindowSettleTimeoutMs = 500L,
        )
        val request = AppMacroRequest.CrossAppAiPrompt(
            target = ExternalAiTarget.GEMINI,
            prompt = "Explain coroutines",
            saveToConsole = true,
            returnToZio = true,
        )
        val plan = VoiceMacroRunner.buildPlan(request, confirmBeforeSending = false)
        val progress = mutableListOf<String>()

        val outcome = runner.run(
            plan = plan,
            stepTimeoutMs = 2_000L,
            showHighlight = false,
            onProgressBanner = { progress.add(it) },
            onRequestConfirmation = {},
        )

        assertTrue(outcome.success)
        assertFalse(outcome.aborted)
        assertEquals("Gemini", driver.savedAppName)
        assertEquals("Explain coroutines", driver.savedPrompt)
        assertEquals(expectedFullClipboard, driver.savedResponse)
        // Original clipboard preserved after harvesting!
        assertEquals("user_prior_note", driver.clipboard)
        assertTrue(driver.returnedToZio)
        assertTrue(progress.contains("Opening Gemini..."))
        assertTrue(progress.contains("Entering prompt..."))
        assertTrue(progress.contains("Waiting for response..."))
        assertEquals("Saved to Console", outcome.finalBanner)
    }

    @Test
    fun runner_crossAppAi_fallsBackToStableNodeTextWhenCopyButtonMissing() = runBlocking {
        val promptInput = UiNodeSnapshot(
            id = "prompt",
            hintText = "Ask ChatGPT",
            className = "android.widget.EditText",
            boundsLeft = 20,
            boundsTop = 1800,
            boundsRight = 850,
            boundsBottom = 1950,
            editable = true,
            clickable = true,
        )
        val sendBtn = UiNodeSnapshot(
            id = "send",
            contentDescription = "Send message",
            boundsLeft = 870,
            boundsTop = 1800,
            boundsRight = 1020,
            boundsBottom = 1950,
            clickable = true,
        )
        val stableResponse = UiNodeSnapshot(
            id = "resp_text",
            text = "Soft rain falls gently upon quiet green leaves tonight.",
            boundsLeft = 40,
            boundsTop = 420,
            boundsRight = 1000,
            boundsBottom = 720,
        )

        var ticks = 0
        var driverRef: FakeAiDriver? = null
        val driver = FakeAiDriver(
            onSnapshot = {
                ticks++
                driverRef?.fakeNowMs = ticks * 1_000L
                listOf(promptInput, sendBtn, stableResponse)
            },
        )
        driver.activePkg = "com.openai.chatgpt"
        driverRef = driver

        val runner = VoiceMacroRunner(
            driver = driver,
            aiPollIntervalMs = 15L,
            aiWaitTimeoutMs = 10_000L,
            aiStabilityMs = 2_500L,
            aiCopySettleMs = 15L,
            aiWindowSettleTimeoutMs = 500L,
        )
        val plan = VoiceMacroRunner.buildPlan(
            AppMacroRequest.CrossAppAiPrompt(ExternalAiTarget.CHATGPT, "haiku about rain"),
            confirmBeforeSending = false,
        )

        val outcome = runner.run(
            plan = plan,
            stepTimeoutMs = 3_000L,
            showHighlight = false,
            onProgressBanner = {},
            onRequestConfirmation = {},
        )

        assertTrue(outcome.success)
        assertEquals("ChatGPT", driver.savedAppName)
        assertEquals(stableResponse.text, driver.savedResponse)
    }

    @Test
    fun runner_crossAppAi_abortsCleanlyOnTimeoutWithoutHanging() = runBlocking {
        val promptInput = UiNodeSnapshot(
            id = "prompt",
            hintText = "Ask Perplexity",
            className = "android.widget.EditText",
            boundsLeft = 20,
            boundsTop = 1800,
            boundsRight = 850,
            boundsBottom = 1950,
            editable = true,
            clickable = true,
        )
        val sendBtn = UiNodeSnapshot(
            id = "send",
            contentDescription = "Submit",
            boundsLeft = 870,
            boundsTop = 1800,
            boundsRight = 1020,
            boundsBottom = 1950,
            clickable = true,
        )
        val stopBtn = UiNodeSnapshot(
            id = "stop",
            contentDescription = "Stop generating",
            boundsLeft = 880,
            boundsTop = 1800,
            boundsRight = 1020,
            boundsBottom = 1950,
            clickable = true,
        )

        var ticks = 0
        var driverRef: FakeAiDriver? = null
        val driver = FakeAiDriver(
            onSnapshot = {
                ticks++
                driverRef?.fakeNowMs = ticks * 500L
                listOf(promptInput, sendBtn, stopBtn)
            },
        )
        driver.activePkg = "ai.perplexity.app.android"
        driverRef = driver

        val runner = VoiceMacroRunner(
            driver = driver,
            aiPollIntervalMs = 15L,
            aiWaitTimeoutMs = 1_500L,
            aiStabilityMs = 2_500L,
            aiCopySettleMs = 15L,
            aiWindowSettleTimeoutMs = 500L,
        )
        val plan = VoiceMacroRunner.buildPlan(
            AppMacroRequest.CrossAppAiPrompt(ExternalAiTarget.PERPLEXITY, "mars discoveries"),
            confirmBeforeSending = false,
        )

        val outcome = runner.run(
            plan = plan,
            stepTimeoutMs = 2_000L,
            showHighlight = false,
            onProgressBanner = {},
            onRequestConfirmation = {},
        )

        assertFalse(outcome.success)
        assertTrue(outcome.spokenMessage.contains("Timed out", ignoreCase = true))
    }

    @Test
    fun runner_crossAppAi_stopsWhenUserAbortsMidPoll() = runBlocking {
        val promptInput = UiNodeSnapshot(
            id = "prompt",
            hintText = "Ask Gemini",
            className = "android.widget.EditText",
            boundsLeft = 20,
            boundsTop = 1800,
            boundsRight = 850,
            boundsBottom = 1950,
            editable = true,
            clickable = true,
        )
        val sendBtn = UiNodeSnapshot(
            id = "send",
            contentDescription = "Send",
            boundsLeft = 870,
            boundsTop = 1800,
            boundsRight = 1020,
            boundsBottom = 1950,
            clickable = true,
        )
        val stopBtn = UiNodeSnapshot(
            id = "stop",
            contentDescription = "Stop generating",
            boundsLeft = 880,
            boundsTop = 1800,
            boundsRight = 1020,
            boundsBottom = 1950,
            clickable = true,
        )
        val driver = FakeAiDriver(onSnapshot = { listOf(promptInput, sendBtn, stopBtn) })
        val runner = VoiceMacroRunner(
            driver = driver,
            aiPollIntervalMs = 25L,
            aiWaitTimeoutMs = 10_000L,
            aiStabilityMs = 2_500L,
            aiCopySettleMs = 20L,
            aiWindowSettleTimeoutMs = 500L,
        )
        val plan = VoiceMacroRunner.buildPlan(
            AppMacroRequest.CrossAppAiPrompt(ExternalAiTarget.GEMINI, "long essay"),
            confirmBeforeSending = false,
        )

        val job = async {
            runner.run(
                plan = plan,
                stepTimeoutMs = 3_000L,
                showHighlight = false,
                onProgressBanner = {},
                onRequestConfirmation = {},
            )
        }
        delay(80L)
        runner.abort()
        val outcome = job.await()
        assertFalse(outcome.success)
        assertTrue(outcome.aborted)
    }

    // -------------------------------------------------------------------------
    // 4. Universal Voice Dictation & In-App Editing
    // -------------------------------------------------------------------------

    @Test
    fun screenAutomationParser_parsesUniversalDictationAndEditingCommands() {
        assertEquals(
            ScreenAutomationCommand.TypeText("hello world", append = true),
            ScreenAutomationParser.parse("type hello world"),
        )
        assertEquals(
            ScreenAutomationCommand.TypeText("brand new text", append = false),
            ScreenAutomationParser.parse("replace with brand new text"),
        )
        assertEquals(
            ScreenAutomationCommand.CleanDictate("um so I will uh arrive tomorrow wait no Friday", append = true),
            ScreenAutomationParser.parse("clean dictate um so I will uh arrive tomorrow wait no Friday"),
        )
        assertEquals(ScreenAutomationCommand.SelectAll, ScreenAutomationParser.parse("select all"))
        assertEquals(ScreenAutomationCommand.CopyText, ScreenAutomationParser.parse("copy text"))
        assertEquals(ScreenAutomationCommand.PasteText, ScreenAutomationParser.parse("paste"))
        assertEquals(ScreenAutomationCommand.ClearText, ScreenAutomationParser.parse("clear box"))
        assertEquals(ScreenAutomationCommand.DeleteLastSentence, ScreenAutomationParser.parse("delete last sentence"))
        assertEquals(ScreenAutomationCommand.SubmitOrSend, ScreenAutomationParser.parse("press enter"))
    }

    @Test
    fun rambleDictationEngine_deleteLastSentenceAndCleanLocally() {
        assertEquals(
            "Hello team.",
            RambleDictationEngine.deleteLastSentence("Hello team. I will be late tomorrow."),
        )
        assertEquals(
            "First line!",
            RambleDictationEngine.deleteLastSentence("First line! Second sentence without period"),
        )
        assertEquals(
            "",
            RambleDictationEngine.deleteLastSentence("Only one sentence."),
        )
        val cleaned = RambleDictationEngine.cleanLocally(
            "um, uh, meet me at 5 wait no 6 pm basically",
            DictationStyle.CLEAN_CASUAL,
        )
        assertTrue(cleaned.contains("6 pm"))
        assertFalse(cleaned.contains("um", ignoreCase = true))
        assertFalse(cleaned.contains("basically", ignoreCase = true))
        assertTrue(cleaned.endsWith("."))
    }
}
