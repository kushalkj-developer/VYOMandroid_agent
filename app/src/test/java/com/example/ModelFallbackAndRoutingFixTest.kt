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
import com.example.voice.QueryRoute
import com.example.voice.ResolvedCustomModelPlan
import com.example.voice.RoutingDecision
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelFallbackAndRoutingFixTest {

    @Test
    fun `models list parser and cache decoder block argon, 1_5, 1_0, 2_0, and legacy markers`() {
        val sampleJson = """
            {
              "models": [
                {
                  "name": "models/gemini-4-argon",
                  "displayName": "Gemini 4 Argon",
                  "description": "No longer available to new users",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-1.5-flash",
                  "displayName": "Gemini 1.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-1.0-pro",
                  "displayName": "Gemini 1.0 Pro",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-2.0-flash",
                  "displayName": "Gemini 2.0 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-custom-preview",
                  "displayName": "Deprecated Experimental",
                  "description": "This legacy model is retired",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-4-hydrogen",
                  "displayName": "Gemini 4 Hydrogen",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.8-flash",
                  "displayName": "Gemini 3.8 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.5-flash-lite",
                  "displayName": "Gemini 3.5 Flash Lite",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()

        val parsed = GeminiDirectRestClient.parseAvailableModelsJson(sampleJson)
        val ids = parsed.map { it.id }
        assertEquals(listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"), ids)
        assertFalse(ids.contains("gemini-4-argon"))
        assertFalse(ids.contains("gemini-2.0-flash"))
        assertFalse(ids.contains("gemini-1.5-flash"))

        // Even if an older app version cached gemini-4-argon in SharedPreferences JSON, decodeModelsJson strips it.
        val staleCacheJson = """
            [
              {"id":"gemini-4-argon","displayName":"Gemini 4 Argon"},
              {"id":"gemini-2.0-flash","displayName":"Gemini 2.0 Flash"},
              {"id":"gemini-4-hydrogen","displayName":"Gemini 4 Hydrogen"}
            ]
        """.trimIndent()
        val decoded = GeminiModelSelector.decodeModelsJson(staleCacheJson)
        assertEquals(listOf("gemini-4-hydrogen"), decoded.map { it.id })
    }

    @Test
    fun `fallback chain uses active free tier order and skips 404 fallback without masking primary error`() = runBlocking {
        val available = listOf(
            GeminiAvailableModel("gemini-4-argon", "Gemini 4 Argon"), // blocked even if passed in memory
            GeminiAvailableModel("gemini-4-hydrogen", "Gemini 4 Hydrogen"),
            GeminiAvailableModel("gemini-3.8-flash", "Gemini 3.8 Flash"),
            GeminiAvailableModel("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite"),
        )
        val plan = ModelEscalationPolicy.resolveCustomModels(
            configuredFast = "gemini-4-hydrogen",
            configuredHigh = "gemini-3.8-flash",
            available = available,
        )!!
        assertEquals("gemini-4-hydrogen", plan.fastModel)
        assertEquals("gemini-3.8-flash", plan.highModel)
        assertEquals(listOf("gemini-3.5-flash-lite"), plan.fallbackModels)

        val repo = JarvisAssistantRepository()
        val tried = mutableListOf<String>()
        val decision = RoutingDecision(
            route = QueryRoute.FAST,
            cleanedPrompt = "Check quick status",
            modelName = "gemini-4-hydrogen",
            useSearchGrounding = false,
            forcedByUser = false,
            reason = "Quick conversational query",
        )

        var thrown: GeminiDirectApiException? = null
        try {
            repo.executeCustomModelChain(
                plan = plan,
                decision = decision,
                fastSystemInstruction = "Fast",
                complexSystemInstruction = "Complex",
            ) { attempt ->
                tried.add(attempt.modelName)
                when (attempt.modelName) {
                    "gemini-4-hydrogen" -> throw GeminiDirectApiException(429, "Rate limit or quota reached for this Gemini API key (HTTP 429).")
                    "gemini-3.8-flash" -> throw GeminiDirectApiException(503, "Gemini service is temporarily busy (HTTP 503). Please retry.")
                    "gemini-3.5-flash-lite" -> throw GeminiDirectApiException(404, "This model is no longer available to new users.")
                    else -> DirectStreamResult("Unexpected model")
                }
            }
        } catch (e: GeminiDirectApiException) {
            thrown = e
        }

        // Fast -> High -> active free-tier fallback; never called gemini-4-argon
        assertEquals(listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"), tried)
        val errMsg = thrown?.message.orEmpty()
        assertTrue(errMsg.contains("gemini-4-hydrogen"))
        assertTrue(errMsg.contains("HTTP 429"))
        assertTrue(errMsg.contains("gemini-3.8-flash"))
        assertTrue(errMsg.contains("HTTP 503"))
        assertFalse(errMsg.contains("no longer available"))
        assertFalse(errMsg.contains("gemini-4-argon"))
    }

    @Test
    fun `complex route tries selected high then selected fast before free tier fallback`() = runBlocking {
        val repo = JarvisAssistantRepository()
        val plan = ResolvedCustomModelPlan(
            fastModel = "gemini-4-hydrogen",
            highModel = "gemini-3.8-flash",
            otherAvailableModel = "gemini-3.5-flash-lite",
            fallbackModels = listOf("gemini-3.5-flash-lite"),
        )
        val tried = mutableListOf<String>()
        val res = repo.executeCustomModelChain(
            plan = plan,
            decision = RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = "Explain Kotlin Flow cleanly",
                modelName = "gemini-3.8-flash",
                useSearchGrounding = false,
                forcedByUser = false,
                reason = "Complex task",
            ),
            fastSystemInstruction = "Fast",
            complexSystemInstruction = "Complex",
        ) { attempt ->
            tried.add(attempt.modelName)
            if (attempt.modelName == "gemini-3.8-flash") {
                throw GeminiDirectApiException(429, "Quota exceeded")
            }
            DirectStreamResult("Answered by ${attempt.modelName}")
        }

        assertEquals(listOf("gemini-3.8-flash", "gemini-4-hydrogen"), tried)
        assertEquals("gemini-4-hydrogen", res.modelName)
    }

    @Test
    fun `viewModel rejects blocked legacy model IDs in settings and clears stale prefs on load`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("ai_custom_fast_model", "gemini-4-argon")
            .putString("ai_custom_high_model", "gemini-1.5-pro")
            .apply()

        val vm = VoiceEngineViewModel(app)
        assertEquals("", vm.uiState.value.settings.selectedFastModelId)
        assertEquals("", vm.uiState.value.settings.selectedHighModelId)

        vm.setSelectedFastModelId("gemini-4-argon")
        vm.setSelectedHighModelId("gemini-2.0-flash")
        assertEquals("", vm.uiState.value.settings.selectedFastModelId)
        assertEquals("", vm.uiState.value.settings.selectedHighModelId)

        vm.setSelectedFastModelId("gemini-4-hydrogen")
        vm.setSelectedHighModelId("gemini-3.8-flash")
        assertEquals("gemini-4-hydrogen", vm.uiState.value.settings.selectedFastModelId)
        assertEquals("gemini-3.8-flash", vm.uiState.value.settings.selectedHighModelId)

        vm.setSelectedFastModelId("")
        vm.setSelectedHighModelId("")
    }
}
