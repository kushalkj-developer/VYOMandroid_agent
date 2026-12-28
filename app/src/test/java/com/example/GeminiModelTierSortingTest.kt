package com.example

import com.example.voice.GeminiAvailableModel
import com.example.voice.GeminiModelSelector
import com.example.voice.GeminiModelTier
import com.example.voice.ModelWorkSlot
import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiModelTierSortingTest {

    @Test
    fun classifyBillingTier_identifiesFreeAndPaidModelsConservatively() {
        val flash = GeminiAvailableModel(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            supportedMethods = listOf("generateContent"),
        )
        val flashLite = GeminiAvailableModel(
            id = "gemini-2.5-flash-lite",
            displayName = "Gemini 2.5 Flash-Lite",
            supportedMethods = listOf("generateContent"),
        )
        val gemma = GeminiAvailableModel(
            id = "gemma-3-27b-it",
            displayName = "Gemma 3 27B",
            supportedMethods = listOf("generateContent"),
        )
        val pro = GeminiAvailableModel(
            id = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            supportedMethods = listOf("generateContent"),
        )
        val imagen = GeminiAvailableModel(
            id = "imagen-3.0-generate-002",
            displayName = "Imagen 3",
            supportedMethods = listOf("predict"),
        )
        val unknown = GeminiAvailableModel(
            id = "custom-mystery-model",
            displayName = "Mystery Model",
            supportedMethods = listOf("generateContent"),
        )

        assertEquals(GeminiModelTier.FREE, GeminiModelSelector.classifyBillingTier(flash))
        assertEquals(GeminiModelTier.FREE, GeminiModelSelector.classifyBillingTier(flashLite))
        assertEquals(GeminiModelTier.FREE, GeminiModelSelector.classifyBillingTier(gemma))
        assertEquals(GeminiModelTier.BILLING, GeminiModelSelector.classifyBillingTier(pro))
        assertEquals(GeminiModelTier.BILLING, GeminiModelSelector.classifyBillingTier(imagen))
        assertEquals(GeminiModelTier.BILLING, GeminiModelSelector.classifyBillingTier(unknown))
    }

    @Test
    fun modelsForSlot_alwaysPlacesFreeTierModelsAboveBillingModels() {
        val mixed = listOf(
            GeminiAvailableModel(
                id = "gemini-2.5-pro",
                displayName = "Gemini 2.5 Pro",
                supportedMethods = listOf("generateContent"),
            ),
            GeminiAvailableModel(
                id = "custom-paid-x",
                displayName = "Custom Model X",
                supportedMethods = listOf("generateContent"),
            ),
            GeminiAvailableModel(
                id = "gemini-2.5-flash",
                displayName = "Gemini 2.5 Flash",
                supportedMethods = listOf("generateContent"),
            ),
            GeminiAvailableModel(
                id = "gemini-2.5-flash-lite",
                displayName = "Gemini 2.5 Flash-Lite",
                supportedMethods = listOf("generateContent"),
            ),
        )

        val orderedIds = GeminiModelSelector.modelsForSlot(mixed, ModelWorkSlot.TEXT).map { it.id }
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro", "custom-paid-x"),
            orderedIds,
        )
    }
}
