package com.example

import com.example.vyomcore.HttpPostResult
import com.example.vyomcore.VyomApiClient
import com.example.vyomcore.VyomApiProjectSlot
import com.example.vyomcore.VyomCoreOrchestrator
import com.example.vyomcore.VyomResponseFormatter
import com.example.vyomcore.VyomRouter
import com.example.vyomcore.VyomTurnOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VyomCoreFullPipelineSpecTest {

    private fun fakeGeminiJson(text: String): String {
        val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        return """{"candidates":[{"content":{"parts":[{"text":"$escaped"}]}}]}"""
    }

    private fun fiveProjectKeys(slot: VyomApiProjectSlot): String = "KEY_${slot.slotId}"

    @Test
    fun simpleOpenApp_executesDirectWithoutCallingAnyApi() = runBlocking {
        var httpCalls = 0
        val stages = mutableListOf<String>()
        val client = VyomApiClient(
            slotKeyProvider = ::fiveProjectKeys,
            onWorkflowStage = { b, _ -> stages.add(b) },
        ) { _, _, _ ->
            httpCalls++
            HttpPostResult(200, fakeGeminiJson("unused"))
        }
        val router = VyomRouter(onWorkflowStage = { b, _ -> stages.add(b) }) { _, _ ->
            httpCalls++
            """{"route":"device","task":"unused","needs_confirmation":false}"""
        }
        val orchestrator = VyomCoreOrchestrator(router, client) { b, _ -> stages.add(b) }

        val outcome = orchestrator.handleTurn("open whatsapp")
        assertTrue(outcome is VyomTurnOutcome.DirectDeviceOpen)
        assertEquals("whatsapp", (outcome as VyomTurnOutcome.DirectDeviceOpen).appTarget)
        assertEquals(0, httpCalls)
        assertEquals("FAST → OPEN APP", stages.first())
    }

    @Test
    fun compoundRiskyCommand_routesViaApi1_blocksUntilConfirmed_thenUsesApi2Key() = runBlocking {
        val usedKeys = mutableListOf<String>()
        val client = VyomApiClient(slotKeyProvider = ::fiveProjectKeys) { _, apiKey, _ ->
            usedKeys.add(apiKey)
            if (apiKey == "KEY_api_1_router") {
                HttpPostResult(200, fakeGeminiJson("""{"route":"device","task":"send hi to rahul","needs_confirmation":false}"""))
            } else {
                HttpPostResult(200, fakeGeminiJson("Rahul ko hi bhej diya.\nSab done hai."))
            }
        }
        val router = VyomRouter { sys, msg ->
            val res = client.generate(VyomApiProjectSlot.ROUTER, sys, msg, useCache = false)
            res.text
        }
        val orchestrator = VyomCoreOrchestrator(router, client)

        val first = orchestrator.handleTurn("open whatsapp and send hi to rahul", confirmed = false)
        assertTrue("Risky action must pause for confirmation first", first is VyomTurnOutcome.ConfirmationRequired)
        assertEquals(listOf("KEY_api_1_router"), usedKeys)

        val second = orchestrator.handleTurn("open whatsapp and send hi to rahul", confirmed = true)
        assertTrue(second is VyomTurnOutcome.Completed)
        val completed = second as VyomTurnOutcome.Completed
        assertEquals(VyomApiProjectSlot.DEVICE, completed.usedSlot)
        assertTrue("API-2 project key must be used after confirmation", usedKeys.contains("KEY_api_2_device"))
    }

    @Test
    fun rateLimit429_switchesToFallbackKey_andCachesRepeatQuery() = runBlocking {
        val calls = mutableListOf<String>()
        val stages = mutableListOf<String>()
        val client = VyomApiClient(
            slotKeyProvider = ::fiveProjectKeys,
            fallbackKeyProvider = { "FALLBACK_KEY" },
            onWorkflowStage = { b, _ -> stages.add(b) },
        ) { _, apiKey, _ ->
            calls.add(apiKey)
            if (apiKey == "KEY_api_4_chat") {
                HttpPostResult(429, "", "quota exceeded")
            } else {
                HttpPostResult(200, fakeGeminiJson("Main bilkul mast hoon bhai!"))
            }
        }

        val first = client.generate(VyomApiProjectSlot.CHAT, "sys", "kaisa hai bhai")
        assertTrue(first.ok)
        assertTrue(first.usedFallbackKey)
        assertFalse(first.fromCache)
        assertEquals(listOf("KEY_api_4_chat", "FALLBACK_KEY"), calls)
        assertTrue(stages.contains("API-4 429 → FALLBACK"))

        val second = client.generate(VyomApiProjectSlot.CHAT, "sys", "kaisa hai bhai")
        assertTrue(second.ok)
        assertTrue(second.fromCache)
        assertEquals("Repeat query must hit cache with zero extra HTTP calls", 2, calls.size)
        assertTrue(stages.contains("CACHE → API-4"))
    }

    @Test
    fun eachRouteUsesItsOwnDedicatedProjectKey() = runBlocking {
        val keysSeen = mutableListOf<String>()
        val client = VyomApiClient(slotKeyProvider = ::fiveProjectKeys) { _, apiKey, _ ->
            keysSeen.add(apiKey)
            HttpPostResult(200, fakeGeminiJson("ok"))
        }

        client.generate(VyomApiProjectSlot.CHAT, "s", "chat q")
        client.generate(VyomApiProjectSlot.DEVICE, "s", "device q")
        client.generate(VyomApiProjectSlot.RESEARCH, "s", "research q")
        client.generate(VyomApiProjectSlot.AGENT, "s", "agent q")

        assertEquals(
            listOf("KEY_api_4_chat", "KEY_api_2_device", "KEY_api_3_research", "KEY_api_5_agent"),
            keysSeen,
        )
    }

    @Test
    fun outputRule_capsScreenReplyTo3Lines_cleans1LineVoice_andShowsDetailOnlyWhenAsked() {
        val longRaw = """
            - **Step 1:** Check battery https://example.com
            - **Step 2:** Close heavy background apps
            - **Step 3:** Enable saver mode
            - **Step 4:** Restart if needed
        """.trimIndent()

        val shortReply = VyomResponseFormatter.format(longRaw, userMessage = "battery fix bata")
        assertTrue(shortReply.shortText.lines().size <= 3)
        assertFalse(shortReply.voiceLine.contains("\n"))
        assertFalse(shortReply.voiceLine.contains("*"))
        assertFalse(shortReply.voiceLine.contains("https://"))
        assertFalse(shortReply.voiceLine.contains("•"))

        val detailReply = VyomResponseFormatter.format(longRaw, userMessage = "battery fix detail me bata")
        assertTrue("Detail mode must return all lines", detailReply.shortText.contains("Step 4"))
    }

    @Test
    fun transcribeRoutesToApi4AndFallsBackToApi2On429() = runBlocking {
        val usedKeys = mutableListOf<String>()
        val repo = com.example.voice.JarvisAssistantRepository(
            projectSlotKeyProvider = ::fiveProjectKeys,
        )

        val (routeUsed, text) = repo.transcribeAudioForSlot(
            audioBytes = byteArrayOf(1, 2, 3),
            audioMimeType = "audio/wav",
            transcribeCall = { key, _, _, _, _ ->
                usedKeys.add(key)
                if (key == "KEY_api_4_chat") {
                    throw com.example.voice.GeminiDirectApiException(429, "Rate limited")
                }
                "hello from api 2"
            },
        )

        assertEquals(listOf("KEY_api_4_chat", "KEY_api_2_device"), usedKeys)
        assertTrue(routeUsed.startsWith("API-2:"))
        assertEquals("hello from api 2", text)
    }

    @Test
    fun compoundYouTubeAndTask_rescuesMisroutedChatOrResearch_andExtractsNativeYouTubeApp() = runBlocking {
        val client = VyomApiClient(slotKeyProvider = ::fiveProjectKeys) { _, _, _ ->
            HttpPostResult(200, fakeGeminiJson("unused"))
        }
        val router = VyomRouter { _, _ ->
            """{"route":"research","task":"open www.youtube.com and check trending videos","needs_confirmation":false}"""
        }
        val orchestrator = VyomCoreOrchestrator(
            router = router,
            apiClient = client,
            enableAndroidActionHandoff = true,
        )

        val outcome = orchestrator.handleTurn("open www.youtube.com and check trending videos")
        assertTrue("Compound YouTube task must rescue to AndroidActionRequired", outcome is VyomTurnOutcome.AndroidActionRequired)
        assertTrue((outcome as VyomTurnOutcome.AndroidActionRequired).rescuedFromNonDeviceRoute)

        val fallback = com.example.agent.VyomApiIntentRouter.fallbackClassify("open YouTube and check latest tech videos")
        assertEquals(1, fallback.decisions.size)
        val decision = fallback.decisions.first()
        assertEquals(com.example.agent.ApiRouteDecisionType.ANDROID_CONTROL, decision.route)
        assertEquals("UI_AUTOMATION", decision.actionType)
        assertEquals("YouTube", decision.appName)
    }
}
