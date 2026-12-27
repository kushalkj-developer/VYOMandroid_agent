package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.voice.DirectStreamResult
import com.example.voice.GeminiAvailableModel
import com.example.voice.GeminiDirectApiException
import com.example.voice.GeminiDirectRestClient
import com.example.voice.GeminiModelSelector
import com.example.voice.JarvisAssistantRepository
import com.example.voice.ModelEscalationPolicy
import com.example.voice.ModelWorkSlot
import com.example.voice.QueryRoute
import com.example.voice.RoutingDecision
import com.example.voice.SlotExecutionPlan
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelFallbackAndRoutingFixTest {

    @Test
    fun `models list parser deduplicates API models, strips utility or deprecated entries, and categorizes strictly by slot`() {
        val sampleJson = """
            {
              "models": [
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Text Embedding",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/legacy-model-001",
                  "displayName": "Retired Model",
                  "description": "This deprecated model is no longer available",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/chat-primary",
                  "displayName": "Chat Primary",
                  "supportedGenerationMethods": ["generateContent"],
                  "inputModalities": ["TEXT"],
                  "outputModalities": ["TEXT"]
                },
                {
                  "name": "models/chat-primary",
                  "displayName": "Chat Primary",
                  "supportedGenerationMethods": ["generateContent"],
                  "inputModalities": ["TEXT", "IMAGE"],
                  "outputModalities": ["TEXT"]
                },
                {
                  "name": "models/imagen-studio",
                  "displayName": "Imagen Studio",
                  "supportedGenerationMethods": ["predict"],
                  "inputModalities": ["TEXT"],
                  "outputModalities": ["IMAGE"]
                },
                {
                  "name": "models/veo-cinema",
                  "displayName": "Veo Cinema",
                  "supportedGenerationMethods": ["predictLongRunning"],
                  "inputModalities": ["TEXT"],
                  "outputModalities": ["VIDEO"]
                },
                {
                  "name": "models/voice-tts-pro",
                  "displayName": "Voice TTS Pro",
                  "supportedGenerationMethods": ["generateContent"],
                  "inputModalities": ["TEXT"],
                  "outputModalities": ["AUDIO"]
                },
                {
                  "name": "models/asr-transcribe",
                  "displayName": "ASR Transcribe",
                  "supportedGenerationMethods": ["generateContent"],
                  "inputModalities": ["AUDIO"],
                  "outputModalities": ["TEXT"]
                }
              ]
            }
        """.trimIndent()

        val parsed = GeminiDirectRestClient.parseAvailableModelsJson(sampleJson)
        val ids = parsed.map { it.id }
        assertEquals(
            listOf("chat-primary", "imagen-studio", "veo-cinema", "voice-tts-pro", "asr-transcribe"),
            ids,
        )

        val textSlot = GeminiModelSelector.modelsForSlot(parsed, ModelWorkSlot.TEXT).map { it.id }
        val imageSlot = GeminiModelSelector.modelsForSlot(parsed, ModelWorkSlot.IMAGE_GENERATION).map { it.id }
        val videoSlot = GeminiModelSelector.modelsForSlot(parsed, ModelWorkSlot.VIDEO_GENERATION).map { it.id }
        val audioSlot = GeminiModelSelector.modelsForSlot(parsed, ModelWorkSlot.AUDIO).map { it.id }
        val transcriptionSlot = GeminiModelSelector.modelsForSlot(parsed, ModelWorkSlot.TRANSCRIPTION).map { it.id }

        assertTrue(textSlot.contains("chat-primary"))
        assertFalse(textSlot.contains("imagen-studio"))
        assertFalse(textSlot.contains("veo-cinema"))
        assertFalse(textSlot.contains("voice-tts-pro"))
        assertFalse(textSlot.contains("asr-transcribe"))

        assertEquals(listOf("imagen-studio"), imageSlot)
        assertEquals(listOf("veo-cinema"), videoSlot)
        assertEquals(listOf("voice-tts-pro"), audioSlot)
        assertEquals(listOf("asr-transcribe"), transcriptionSlot)
    }

    @Test
    fun `fallback chain uses only same-slot models and never crosses into image or video models`() = runBlocking {
        val available = listOf(
            GeminiAvailableModel(
                id = "text-alpha",
                displayName = "Text Alpha",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("TEXT"),
            ),
            GeminiAvailableModel(
                id = "text-beta",
                displayName = "Text Beta",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("TEXT"),
            ),
            GeminiAvailableModel(
                id = "imagen-studio",
                displayName = "Imagen Studio",
                supportedMethods = listOf("predict"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("IMAGE"),
            ),
            GeminiAvailableModel(
                id = "veo-cinema",
                displayName = "Veo Cinema",
                supportedMethods = listOf("predictLongRunning"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("VIDEO"),
            ),
        )
        val slotPlan = ModelEscalationPolicy.resolveSlotPlan(
            slot = ModelWorkSlot.TEXT,
            configuredModelId = "text-alpha",
            available = available,
        )!!
        assertEquals("text-alpha", slotPlan.primaryModelId)
        assertEquals(listOf("text-beta"), slotPlan.sameSlotFallbackIds)
        assertFalse(slotPlan.sameSlotFallbackIds.contains("imagen-studio"))
        assertFalse(slotPlan.sameSlotFallbackIds.contains("veo-cinema"))

        val customPlan = ModelEscalationPolicy.resolveCustomModels(
            configuredText = "text-alpha",
            available = available,
        )!!

        val repo = JarvisAssistantRepository()
        val tried = mutableListOf<String>()
        val res = repo.executeCustomModelChain(
            plan = customPlan,
            decision = RoutingDecision(
                route = QueryRoute.FAST,
                cleanedPrompt = "Explain Kotlin channels",
                modelName = "text-alpha",
                useSearchGrounding = false,
                forcedByUser = false,
                reason = "Text slot",
            ),
            fastSystemInstruction = "Helpful assistant fast",
            complexSystemInstruction = "Helpful assistant complex",
        ) { attempt ->
            tried.add(attempt.modelName)
            if (attempt.modelName == "text-alpha") {
                throw GeminiDirectApiException(429, "Quota exceeded")
            }
            DirectStreamResult("Answered cleanly by ${attempt.modelName}")
        }

        assertEquals(listOf("text-alpha", "text-beta"), tried)
        assertEquals("text-beta", res.modelName)
    }

    @Test
    fun `stale or missing saved selection is cleared and returns prompt instead of silent replacement`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        val initialApiModels = listOf(
            GeminiAvailableModel(
                id = "text-old",
                displayName = "Text Old",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("TEXT"),
            ),
            GeminiAvailableModel(
                id = "text-new",
                displayName = "Text New",
                supportedMethods = listOf("generateContent"),
                inputModalities = listOf("TEXT"),
                outputModalities = listOf("TEXT"),
            ),
        )
        prefs.edit()
            .putString("ai_available_gemini_models_json", GeminiModelSelector.encodeModelsJson(initialApiModels))
            .putString(ModelWorkSlot.TEXT.storageKey, "removed-api-model")
            .putString(ModelWorkSlot.IMAGE_GENERATION.storageKey, "text-new") // wrong slot capability
            .apply()

        val vm = VoiceEngineViewModel(app)
        assertEquals("", vm.uiState.value.settings.selectedTextModelId)
        assertEquals("", vm.uiState.value.settings.selectedImageModelId)
        assertTrue(vm.uiState.value.slotSelectionNotices.containsKey(ModelWorkSlot.TEXT))
        assertTrue(vm.uiState.value.slotSelectionNotices[ModelWorkSlot.TEXT].orEmpty().contains("pick another model", ignoreCase = true))

        // Attempting to assign an incompatible model to TEXT must be rejected.
        vm.setSelectedModelForSlot(ModelWorkSlot.TEXT, "missing-fake-model")
        assertEquals("", vm.uiState.value.settings.selectedTextModelId)

        // Assigning an API-valid model clears only that slot's notice and stores independently.
        vm.setSelectedModelForSlot(ModelWorkSlot.TEXT, "text-new")
        assertEquals("text-new", vm.uiState.value.settings.selectedTextModelId)
        assertNull(vm.uiState.value.slotSelectionNotices[ModelWorkSlot.TEXT])

        vm.setSelectedModelForSlot(ModelWorkSlot.TEXT, "")
        prefs.edit().remove("ai_available_gemini_models_json").apply()
    }
}
