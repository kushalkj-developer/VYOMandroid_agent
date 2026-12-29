package com.example

import com.example.agent.ApiRouteDecisionType
import com.example.agent.VyomApiIntentRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VyomApiIntentRouterSpecTest {

    @Test
    fun parseRoutingJson_parsesAllFourSingleRoutesAndBadges() {
        val browsingJson = """
            {
              "primaryRoute": "BROWSING",
              "reasoning": "User asked for live weather.",
              "decisions": [
                {
                  "route": "BROWSING",
                  "intent": "Check weather in Bengaluru today",
                  "searchQuery": "Bengaluru weather today",
                  "memoryAction": "NONE"
                }
              ]
            }
        """.trimIndent()
        val browsing = VyomApiIntentRouter.parseRoutingJson(browsingJson)
        assertNotNull(browsing)
        assertEquals(ApiRouteDecisionType.BROWSING, browsing!!.primaryRoute)
        assertEquals("Bengaluru weather today", browsing.decisions.first().searchQuery)
        assertEquals("API · BROWSING", browsing.toRouteBadge())

        val androidJson = """
            {
              "primaryRoute": "ANDROID_CONTROL",
              "reasoning": "User wants to open YouTube and search inside the app.",
              "decisions": [
                {
                  "route": "ANDROID_CONTROL",
                  "intent": "Open YouTube and search lo-fi beats",
                  "androidGoal": "Open YouTube, tap search, type lo-fi beats, and submit",
                  "memoryAction": "NONE"
                }
              ]
            }
        """.trimIndent()
        val android = VyomApiIntentRouter.parseRoutingJson(androidJson)
        assertNotNull(android)
        assertEquals(ApiRouteDecisionType.ANDROID_CONTROL, android!!.primaryRoute)
        assertTrue(android.decisions.first().androidGoal.contains("YouTube"))
        assertEquals("API · ANDROID", android.toRouteBadge())

        val pcJson = """
            {
              "primaryRoute": "PC_CONTROL",
              "reasoning": "Command explicitly targets the user's PC.",
              "decisions": [
                {
                  "route": "PC_CONTROL",
                  "intent": "Open Chrome on PC",
                  "pcAction": "open_app",
                  "pcParamsJson": "{\"name\":\"chrome\"}",
                  "memoryAction": "NONE"
                }
              ]
            }
        """.trimIndent()
        val pc = VyomApiIntentRouter.parseRoutingJson(pcJson)
        assertNotNull(pc)
        assertEquals(ApiRouteDecisionType.PC_CONTROL, pc!!.primaryRoute)
        assertEquals("open_app", pc.decisions.first().pcAction)
        assertEquals("{\"name\":\"chrome\"}", pc.decisions.first().pcParamsJson)
        assertEquals("API · PC", pc.toRouteBadge())

        val memoryJson = """
            {
              "primaryRoute": "MEMORY_RECALL",
              "reasoning": "User is recalling a memory saved yesterday on PC.",
              "decisions": [
                {
                  "route": "MEMORY_RECALL",
                  "intent": "Recall what user asked to remember yesterday",
                  "memoryAction": "RECALL",
                  "memoryContent": "what user told yesterday"
                }
              ]
            }
        """.trimIndent()
        val memory = VyomApiIntentRouter.parseRoutingJson(memoryJson)
        assertNotNull(memory)
        assertEquals(ApiRouteDecisionType.MEMORY_RECALL, memory!!.primaryRoute)
        assertEquals("RECALL", memory.decisions.first().memoryAction)
        assertEquals("API · MEMORY", memory.toRouteBadge())
    }

    @Test
    fun parseRoutingJson_parsesCompoundMultiRouteDecisionsAndCombinedBadge() {
        val json = """
            {
              "primaryRoute": "PC_CONTROL",
              "reasoning": "User wants to remember a fact and open Chrome on PC while checking news.",
              "spokenAcknowledgment": "Opening Chrome on PC, saving note, and checking news.",
              "decisions": [
                {
                  "route": "PC_CONTROL",
                  "intent": "Open Chrome on PC",
                  "pcAction": "open_app",
                  "pcParamsJson": "{\"name\":\"chrome\"}"
                },
                {
                  "route": "MEMORY_RECALL",
                  "intent": "Save meeting time",
                  "memoryAction": "SAVE",
                  "memoryContent": "Team meeting at 4 PM"
                },
                {
                  "route": "BROWSING",
                  "intent": "Latest tech news",
                  "searchQuery": "latest tech news today"
                }
              ]
            }
        """.trimIndent()

        val result = VyomApiIntentRouter.parseRoutingJson(json)
        assertNotNull(result)
        assertEquals(3, result!!.decisions.size)
        assertEquals("API · PC + MEMORY + BROWSING", result.toRouteBadge())
        assertEquals("SAVE", result.decisions[1].memoryAction)
        assertEquals("Team meeting at 4 PM", result.decisions[1].memoryContent)
    }

    @Test
    fun fallbackClassify_routesAllFourCategoriesAccurately() {
        val browse = VyomApiIntentRouter.fallbackClassify("What is the weather in Mumbai today?", pcOnline = false)
        assertEquals(ApiRouteDecisionType.BROWSING, browse.primaryRoute)
        assertEquals("LOCAL · BROWSING", browse.toRouteBadge())

        val androidCursor = VyomApiIntentRouter.fallbackClassify("open YouTube and search cats", pcOnline = false)
        assertEquals(ApiRouteDecisionType.ANDROID_CONTROL, androidCursor.primaryRoute)
        assertTrue(androidCursor.decisions.first().androidGoal.isNotBlank())

        val androidFlashlight = VyomApiIntentRouter.fallbackClassify("turn on flashlight", pcOnline = false)
        assertEquals(ApiRouteDecisionType.ANDROID_CONTROL, androidFlashlight.primaryRoute)

        val pc = VyomApiIntentRouter.fallbackClassify("open chrome on my PC", pcOnline = true)
        assertEquals(ApiRouteDecisionType.PC_CONTROL, pc.primaryRoute)
        assertEquals("open_app", pc.decisions.first().pcAction)

        val recall = VyomApiIntentRouter.fallbackClassify("what did I tell you to remember yesterday", pcOnline = false)
        assertEquals(ApiRouteDecisionType.MEMORY_RECALL, recall.primaryRoute)
        assertEquals("RECALL", recall.decisions.first().memoryAction)

        val save = VyomApiIntentRouter.fallbackClassify("remember my flight is at 5pm", pcOnline = false)
        assertEquals(ApiRouteDecisionType.MEMORY_RECALL, save.primaryRoute)
        assertEquals("SAVE", save.decisions.first().memoryAction)
        assertTrue(save.decisions.first().memoryContent.contains("flight", ignoreCase = true))
    }

    @Test
    fun fallbackClassify_splitsCompoundCrossRouteCommand() {
        val compound = VyomApiIntentRouter.fallbackClassify(
            "open Chrome on PC and check today's weather",
            pcOnline = true,
        )
        assertEquals(2, compound.decisions.size)
        assertEquals(ApiRouteDecisionType.PC_CONTROL, compound.decisions[0].route)
        assertEquals(ApiRouteDecisionType.BROWSING, compound.decisions[1].route)
        assertEquals("LOCAL · PC + BROWSING", compound.toRouteBadge())
    }

    @Test
    fun classifyWithThinking_withoutRouterConfigUsesLocalFallback() =
        kotlinx.coroutines.runBlocking {
            val prev = VyomApiIntentRouter.routerExecutionProvider
            try {
                VyomApiIntentRouter.routerExecutionProvider = { null }
                val res = VyomApiIntentRouter.classifyWithThinking(
                    rawInput = "What is the weather in Delhi today?",
                    pcOnline = false,
                )
                assertEquals(ApiRouteDecisionType.BROWSING, res.primaryRoute)
                assertEquals("LOCAL · BROWSING", res.toRouteBadge())
            } finally {
                VyomApiIntentRouter.routerExecutionProvider = prev
            }
        }
}
