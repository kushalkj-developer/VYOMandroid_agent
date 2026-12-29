package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.a2ui.ZioA2uiSchema
import com.example.ui.components.FormattedReplyContent
import com.example.ui.components.ReplyFormatParser
import com.example.ui.components.ReplySegment
import com.example.ui.screens.GeminiApiSettingsSubBranch
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.GeminiAvailableModel
import com.example.voice.GeminiModelSelector
import com.example.voice.ModelWorkSlot
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReplyFormattingAndSlotsSpecTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a2ui sanitizer preserves code blocks, indentation, line breaks, and user JSON examples`() {
        val raw = """
            Here is your structured answer:

              1. First indented item
                 - Sub-bullet item

            ```python
            def greet(name):
                if name:
                    print(f"Hello, {name}")
            ```

            Sample user JSON:
            ```json
            {
              "user": "Kushal",
              "roles": ["builder", "owner"]
            }
            ```

            ```a2ui
            {"title":"Quick Check","blocks":[{"type":"STAT_GRID","heading":"Status","stats":[{"label":"OK","value":"Yes"}]}]}
            ```
        """.trimIndent()

        val result = ZioA2uiSchema.extractAndSanitize(rawResponse = raw, allowCard = true)
        assertTrue(result.document != null)
        assertTrue(result.cleanText.contains("  1. First indented item\n     - Sub-bullet item"))
        assertTrue(result.cleanText.contains("```python\ndef greet(name):\n    if name:\n        print(f\"Hello, {name}\")\n```"))
        assertTrue(result.cleanText.contains("\"roles\": [\"builder\", \"owner\"]"))
        assertFalse(result.cleanText.contains("a2ui"))
        assertFalse(result.cleanText.contains("STAT_GRID"))
    }

    @Test
    fun `reply format parser splits prose and code blocks while preserving tabs and indentation`() {
        val input = "Steps:\n  - Step A\n\n```kotlin\nfun demo() {\n\tval x = 1\n    println(x)\n}\n```\n\nDone."
        val segments = ReplyFormatParser.parse(input)

        assertEquals(3, segments.size)
        val first = segments[0] as ReplySegment.TextBlock
        val code = segments[1] as ReplySegment.CodeBlock
        val last = segments[2] as ReplySegment.TextBlock

        assertEquals("Steps:\n  - Step A", first.text)
        assertEquals("kotlin", code.language)
        assertEquals("fun demo() {\n\tval x = 1\n    println(x)\n}", code.code)
        assertEquals("Done.", last.text)
    }

    @Test
    fun `formatted reply copy button copies exact original code block text`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val originalCode = "fun factorial(n: Int): Int {\n    if (n <= 1) return 1\n    return n * factorial(n - 1)\n}"
        val reply = "Here is the recursive function:\n\n```kotlin\n$originalCode\n```"

        composeRule.setContent {
            VoiceOrbTheme {
                FormattedReplyContent(
                    text = reply,
                    testTagPrefix = "test_reply",
                )
            }
        }

        composeRule.onNodeWithTag("test_reply_code_text_0").assertIsDisplayed()
        composeRule.onNodeWithTag("test_reply_copy_code_0").performClick()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals(originalCode, copied)
    }

    @Test
    fun `settings renders strictly filtered dropdown per slot and shows stale-model prompt`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        val apiModels = listOf(
            GeminiAvailableModel(
                id = "api-chat-1",
                displayName = "API Chat 1",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("TEXT"),
            ),
            GeminiAvailableModel(
                id = "api-imagen-1",
                displayName = "API Imagen 1",
                supportedMethods = listOf("predict"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("IMAGE"),
            ),
            GeminiAvailableModel(
                id = "api-veo-1",
                displayName = "API Veo 1",
                supportedMethods = listOf("predictLongRunning"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("VIDEO"),
            ),
            GeminiAvailableModel(
                id = "api-tts-1",
                displayName = "API TTS 1",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("AUDIO"),
            ),
            GeminiAvailableModel(
                id = "api-stt-1",
                displayName = "API STT 1",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("AUDIO"),
                outputModalities = listOf("TEXT"),
            ),
        )
        prefs.edit()
            .putString("ai_available_gemini_models_json", GeminiModelSelector.encodeModelsJson(apiModels))
            .putString(ModelWorkSlot.AUDIO.storageKey, "deleted-audio-model")
            .apply()

        val vm = VoiceEngineViewModel(app)
        vm.setSelectedModelForProjectSlot(com.example.vyomcore.VyomApiProjectSlot.ROUTER, "api-chat-1")

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            VoiceOrbTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GeminiApiSettingsSubBranch(
                        state = state,
                        viewModel = vm,
                        onBackToRoot = {},
                    )
                }
            }
        }

        // Stale AUDIO selection was cleared and displays user prompt notice.
        composeRule.onNodeWithTag("slot_notice_audio").performScrollTo().assertExists()

        // Open ROUTER dropdown: must contain api-chat-1 and NEVER api-imagen-1 / api-veo-1 / api-tts-1 / api-stt-1.
        composeRule.onNodeWithTag("five_api_model_dropdown_api_1_router").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("five_api_model_option_api_1_router_api-chat-1", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithTag("five_api_model_option_api_1_router_api-imagen-1", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("five_api_model_option_api_1_router_api-veo-1", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("five_api_model_option_api_1_router_api-tts-1", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("five_api_model_option_api_1_router_api-stt-1", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("five_api_model_option_api_1_router_api-chat-1", useUnmergedTree = true).assertCountEquals(1)

        vm.setSelectedModelForProjectSlot(com.example.vyomcore.VyomApiProjectSlot.ROUTER, "")
        prefs.edit()
            .remove("ai_available_gemini_models_json")
            .remove(ModelWorkSlot.AUDIO.storageKey)
            .apply()
    }
}
