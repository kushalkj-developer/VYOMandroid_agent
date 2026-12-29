package com.example

import com.example.voice.GeminiAvailableModel
import com.example.voice.JarvisSettings
import com.example.voice.VyomProjectSlotModelResolver
import com.example.vyomcore.HttpPostResult
import com.example.vyomcore.VyomApiClient
import com.example.vyomcore.VyomApiProjectSlot
import com.example.vyomcore.VyomCoreOrchestrator
import com.example.vyomcore.VyomErrorHumanizer
import com.example.vyomcore.VyomRoute
import com.example.vyomcore.VyomRouter
import com.example.vyomcore.VyomTurnOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class VyomThreeFixesSpecTest {

    private fun textModel(id: String) = GeminiAvailableModel(
        id = id,
        displayName = id,
        supportedMethods = listOf("generateContent"),
        inputModalities = listOf("TEXT"),
        outputModalities = listOf("TEXT"),
    )

    @Test
    fun fix1_defaultsResolveFromFetchedList_independentlyFromTextSlot() {
        val fetched = listOf(
            textModel("gemini-3.5-flash-lite"),
            textModel("gemini-2.5-flash"),
            textModel("gemini-2.5-pro"),
        )
        val settings = JarvisSettings()

        val routerRes = VyomProjectSlotModelResolver.resolveForSlot(
            VyomApiProjectSlot.ROUTER,
            settings.selectedModelForProjectSlot(VyomApiProjectSlot.ROUTER),
            fetched,
        )
        val deviceRes = VyomProjectSlotModelResolver.resolveForSlot(
            VyomApiProjectSlot.DEVICE,
            settings.selectedModelForProjectSlot(VyomApiProjectSlot.DEVICE),
            fetched,
        )
        val chatRes = VyomProjectSlotModelResolver.resolveForSlot(
            VyomApiProjectSlot.CHAT,
            settings.selectedModelForProjectSlot(VyomApiProjectSlot.CHAT),
            fetched,
        )
        val researchRes = VyomProjectSlotModelResolver.resolveForSlot(
            VyomApiProjectSlot.RESEARCH,
            settings.selectedModelForProjectSlot(VyomApiProjectSlot.RESEARCH),
            fetched,
        )
        val agentRes = VyomProjectSlotModelResolver.resolveForSlot(
            VyomApiProjectSlot.AGENT,
            settings.selectedModelForProjectSlot(VyomApiProjectSlot.AGENT),
            fetched,
        )

        assertEquals("gemini-3.5-flash-lite", routerRes.effectiveModelId)
        assertEquals("gemini-3.5-flash-lite", deviceRes.effectiveModelId)
        assertEquals("gemini-3.5-flash-lite", chatRes.effectiveModelId)
        assertEquals("gemini-2.5-flash", researchRes.effectiveModelId)
        assertEquals("gemini-2.5-flash", agentRes.effectiveModelId)
        assertNull(routerRes.notice)
        assertNull(researchRes.notice)
    }

    @Test
    fun fix1_missingDefaultInFetchedList_doesNotSilentlyInventModelAndReportsNotice() {
        val withoutLite = listOf(
            textModel("gemini-2.5-flash"),
            textModel("gemini-2.5-pro"),
        )
        for (slot in listOf(
            VyomApiProjectSlot.ROUTER,
            VyomApiProjectSlot.DEVICE,
            VyomApiProjectSlot.CHAT,
        )) {
            val res = VyomProjectSlotModelResolver.resolveForSlot(slot, "", withoutLite)
            assertEquals("Must not silently invent replacement for ${slot.badge}", "", res.effectiveModelId)
            assertFalse(res.isDefaultResolved)
            assertNotNull(res.notice)
            assertTrue(res.notice!!.contains("gemini-3.5-flash-lite"))
        }

        val proOnly = listOf(textModel("gemini-2.5-pro"))
        for (slot in listOf(VyomApiProjectSlot.RESEARCH, VyomApiProjectSlot.AGENT)) {
            val res = VyomProjectSlotModelResolver.resolveForSlot(slot, "", proOnly)
            assertEquals("Must not silently invent Flash model for ${slot.badge}", "", res.effectiveModelId)
            assertNotNull(res.notice)
            assertTrue(res.notice!!.contains("Flash", ignoreCase = true))
        }
    }

    @Test
    fun fix1_perSlotSelectionOverridesDefaultAndNeverCrossContaminates() {
        val fetched = listOf(
            textModel("gemini-3.5-flash-lite"),
            textModel("gemini-2.5-flash"),
            textModel("gemini-2.5-pro"),
        )
        val settings = JarvisSettings()
            .withModelForProjectSlot(VyomApiProjectSlot.CHAT, "gemini-2.5-flash")
            .withModelForProjectSlot(VyomApiProjectSlot.AGENT, "gemini-2.5-pro")

        assertEquals(
            "gemini-3.5-flash-lite",
            VyomProjectSlotModelResolver.resolveForSlot(
                VyomApiProjectSlot.ROUTER,
                settings.selectedModelForProjectSlot(VyomApiProjectSlot.ROUTER),
                fetched,
            ).effectiveModelId,
        )
        assertEquals(
            "gemini-2.5-flash",
            VyomProjectSlotModelResolver.resolveForSlot(
                VyomApiProjectSlot.CHAT,
                settings.selectedModelForProjectSlot(VyomApiProjectSlot.CHAT),
                fetched,
            ).effectiveModelId,
        )
        assertEquals(
            "gemini-2.5-pro",
            VyomProjectSlotModelResolver.resolveForSlot(
                VyomApiProjectSlot.AGENT,
                settings.selectedModelForProjectSlot(VyomApiProjectSlot.AGENT),
                fetched,
            ).effectiveModelId,
        )
    }

    @Test
    fun fix1_apiClientRefusesToInventModelWhenSlotModelIsBlank() = runBlocking {
        var httpCalls = 0
        val client = VyomApiClient(
            slotKeyProvider = { "AIzaSyFakeKeyForTest1234567890" },
            modelForSlot = { "" },
        ) { _, _, _ ->
            httpCalls++
            HttpPostResult(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}""")
        }
        val res = client.generate(VyomApiProjectSlot.CHAT, "sys", "hello")
        assertFalse(res.ok)
        assertEquals(0, httpCalls)
        assertTrue(res.errorMessage.contains("no valid model"))
    }

    @Test
    fun fix2_humanErrorMapper_producesExactAutoReplyMessages() {
        val m429 = VyomErrorHumanizer.toSpokenMessage(httpStatus = 429, rawError = "API-4 hit rate limit (HTTP 429).")
        assertEquals("api rate limit ended", m429)
        assertEquals("api rate limit ended", VyomErrorHumanizer.SPOKEN_QUOTA_429)
        assertEquals("device is offline", VyomErrorHumanizer.DEVICE_OFFLINE_MESSAGE)
        assertFalse(m429.contains("429"))
        assertFalse(m429.contains("HTTP"))

        val m401 = VyomErrorHumanizer.toSpokenMessage(httpStatus = 401, rawError = "HTTP 401 invalid")
        val m403 = VyomErrorHumanizer.toSpokenMessage(httpStatus = 403, rawError = "HTTP 403 forbidden")
        assertEquals("API key galat lag rahi hai, Settings me check karo.", m401)
        assertEquals("API key galat lag rahi hai, Settings me check karo.", m403)
        assertFalse(m401.contains("401"))
        assertFalse(m403.contains("403"))

        val mTimeout = VyomErrorHumanizer.toSpokenMessage(throwable = SocketTimeoutException("Read timed out"))
        val mNet = VyomErrorHumanizer.toSpokenMessage(throwable = UnknownHostException("generativelanguage.googleapis.com"))
        val m408 = VyomErrorHumanizer.toSpokenMessage(httpStatus = 408, rawError = "HTTP 408 timeout", isTimeoutOrNetwork = true)
        assertEquals("net nahi mil raha, connection check karo.", mTimeout)
        assertEquals("net nahi mil raha, connection check karo.", mNet)
        assertEquals("net nahi mil raha, connection check karo.", m408)
        assertFalse(m408.contains("408"))
    }

    @Test
    fun fix2_orchestratorFailedOutcome_keepsHttpCodeForScreen_speaksHumanLineOnly() = runBlocking {
        val client = VyomApiClient(
            slotKeyProvider = { "KEY_${it.slotId}" },
            modelForSlot = { "gemini-3.5-flash-lite" },
        ) { _, _, _ ->
            HttpPostResult(429, "", "quota exceeded")
        }
        val router = VyomRouter { _, _ ->
            """{"route":"research","task":"compare phones","needs_confirmation":false}"""
        }
        val orchestrator = VyomCoreOrchestrator(router, client)

        val outcome = orchestrator.handleTurn("compare best phones with sources")
        assertTrue(outcome is VyomTurnOutcome.Failed)
        val failed = outcome as VyomTurnOutcome.Failed
        assertEquals(VyomRoute.RESEARCH, failed.decision.route)
        assertEquals(429, failed.httpStatus)
        assertTrue("Screen error must retain HTTP 429", failed.reason.contains("429"))
        assertEquals("api rate limit ended", failed.reply.voiceLine)
        assertFalse(failed.reply.voiceLine.contains("429"))
    }

    @Test
    fun fix3_onlyReadOnlyRoutesChatAndResearchAreFallbackEligible() {
        assertTrue(VyomRoute.CHAT.isReadOnlyFallbackEligible)
        assertTrue(VyomRoute.RESEARCH.isReadOnlyFallbackEligible)
        assertFalse("DEVICE actions must NEVER run twice via old fallback", VyomRoute.DEVICE.isReadOnlyFallbackEligible)
        assertFalse("AGENT actions must NEVER run twice via old fallback", VyomRoute.AGENT.isReadOnlyFallbackEligible)
    }

    @Test
    fun offline_and_rate_limit_constants_match_spec() {
        assertEquals("device is offline", VyomErrorHumanizer.DEVICE_OFFLINE_MESSAGE)
        assertEquals("api rate limit ended", VyomErrorHumanizer.SPOKEN_QUOTA_429)
        assertTrue(VyomErrorHumanizer.isRateLimitOrQuota(httpStatus = 429))
        assertTrue(VyomErrorHumanizer.isRateLimitOrQuota(rawError = "Resource has been exhausted (e.g. check quota)"))
        assertFalse(VyomErrorHumanizer.isRateLimitOrQuota(httpStatus = 500, rawError = "Internal Server Error"))
    }
}
