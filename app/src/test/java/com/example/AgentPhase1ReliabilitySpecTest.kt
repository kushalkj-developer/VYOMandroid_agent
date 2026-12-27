package com.example

import com.example.agent.AgentActionExecResult
import com.example.agent.AgentActionType
import com.example.agent.AgentEnvironmentAdapter
import com.example.agent.AgentMissionStatus
import com.example.agent.AgentObservationNode
import com.example.agent.AgentObservationSnapshot
import com.example.agent.AgentPcDelegateResult
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentRunConfig
import com.example.agent.UniversalVisionAgentEngine
import com.example.voice.GeminiDirectRestClient
import kotlinx.coroutines.test.runTest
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
class AgentPhase1ReliabilitySpecTest {

    @Test
    fun packageRoughlyMatchesApp_handlesCommonAliasesAndPunctuation() {
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.android.vending", "Play Store"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.google.android.gm", "gmail"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.google.android.apps.messaging", "Messages"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.whatsapp", "Whats App"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.zhiliaoapp.musically", "TikTok"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.google.android.apps.bard", "Gemini"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.android.chrome", "Google Chrome"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.google.android.apps.docs", "Google Drive"))
        assertTrue(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.netflix.mediaclient", "netflix"))
        assertFalse(UniversalVisionAgentEngine.packageRoughlyMatchesApp("com.android.chrome", "YouTube"))
        assertFalse(UniversalVisionAgentEngine.packageRoughlyMatchesApp("", "Chrome"))
    }

    @Test
    fun isLikelyTruncatedJson_distinguishesIncompleteObjectFromCompleteOrProse() {
        assertTrue(
            UniversalVisionAgentEngine.isLikelyTruncatedJson(
                """{"actions":[{"action":"tap_node","node_id":"n1","reasoning":"opening sea""",
            ),
        )
        assertTrue(
            UniversalVisionAgentEngine.isLikelyTruncatedJson(
                """```json
                {"action":"type_text","text":"hello""",
            ),
        )
        assertFalse(
            UniversalVisionAgentEngine.isLikelyTruncatedJson(
                """{"action":"done","message":"All set."}""",
            ),
        )
        assertFalse(UniversalVisionAgentEngine.isLikelyTruncatedJson("Sorry, I cannot help with that."))
    }

    @Test
    fun runMission_recoversFromTruncatedJsonAndRecordsTelemetry() = runTest {
        var planCalls = 0
        var lastPromptSeen = ""
        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot = observe(false)
            override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot {
                return AgentObservationSnapshot(
                    packageName = "com.google.android.youtube",
                    screenWidth = 1080,
                    screenHeight = 2400,
                    nodes = listOf(
                        AgentObservationNode("n1", "Search", clickable = true, centerX = 900, centerY = 120),
                        AgentObservationNode("n2", "Home", clickable = true, centerX = 120, centerY = 2300),
                        AgentObservationNode("n3", "Shorts", clickable = true, centerX = 360, centerY = 2300),
                    ),
                    hasScreenshot = includeScreenshot,
                )
            }

            override suspend fun executeAction(
                step: AgentPlannedStep,
                obs: AgentObservationSnapshot,
            ): AgentActionExecResult {
                return AgentActionExecResult(success = true, outcomeSummary = "Tapped ${step.targetLabel}")
            }

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                planCalls++
                lastPromptSeen = prompt
                return if (planCalls == 1) {
                    // Simulate mid-JSON truncation from a tight token cap
                    """{"actions":[{"action":"tap_node","node_id":"n1","reasoning":"tapping sea"""
                } else {
                    """{"action":"done","message":"Verified YouTube screen ready."}"""
                }
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult =
                AgentPcDelegateResult(false, "PC unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val result = UniversalVisionAgentEngine.runMission(
            goal = "Check YouTube home",
            config = AgentRunConfig(enabled = true, maxSteps = 4, stepDelayMs = 0L, dynamicSettle = false),
            adapter = adapter,
        )

        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertEquals(2, planCalls)
        assertTrue(lastPromptSeen.contains("truncated", ignoreCase = true))
        val retryEntry = result.stepLog.first()
        assertEquals("RETRY PLAN", retryEntry.actionLabel)
        assertEquals("Truncated JSON from planner", retryEntry.targetSummary)
        assertTrue(result.totalDurationMs >= 0L)
        assertEquals(0, result.totalVisionSteps)
    }

    @Test
    fun runMission_waitsForColdLaunchSplashToInflateInteractiveNodes() = runTest {
        var pollCount = 0
        var openedApp = false
        val homeObs = AgentObservationSnapshot(
            packageName = "com.android.launcher3",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("h1", "YouTube", clickable = true, centerX = 200, centerY = 500),
                AgentObservationNode("h2", "Chrome", clickable = true, centerX = 400, centerY = 500),
                AgentObservationNode("h3", "Play Store", clickable = true, centerX = 600, centerY = 500),
            ),
        )
        val splashObs = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(AgentObservationNode("s1", "Loading", clickable = false)),
        )
        val readyObs = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("y1", "Search", clickable = true, centerX = 900, centerY = 120),
                AgentObservationNode("y2", "Home", clickable = true, centerX = 120, centerY = 2300),
                AgentObservationNode("y3", "Subscriptions", clickable = true, centerX = 540, centerY = 2300),
            ),
        )

        var sawReadyInPlanner = false
        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot = observe(false)
            override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot {
                if (!openedApp) return homeObs
                pollCount++
                // First 2 polls simulate cold-launch splash screen; 3rd poll inflates full UI
                return if (pollCount <= 2) splashObs else readyObs
            }

            override suspend fun executeAction(
                step: AgentPlannedStep,
                obs: AgentObservationSnapshot,
            ): AgentActionExecResult {
                if (step.action == AgentActionType.OPEN_APP) openedApp = true
                return AgentActionExecResult(true, "Opened ${step.appName}")
            }

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                sawReadyInPlanner = obs.nodes.count { it.clickable } >= 3 && obs.packageName == "com.google.android.youtube"
                return """{"action":"done","message":"YouTube loaded cleanly."}"""
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult =
                AgentPcDelegateResult(false, "PC unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val result = UniversalVisionAgentEngine.runMission(
            goal = "Open YouTube and check search",
            config = AgentRunConfig(
                enabled = true,
                maxSteps = 4,
                stepDelayMs = 120L,
                dynamicSettle = true,
                settlePollMs = 40L,
                maxOpenAppWaitMs = 1_500L,
                fastLaunchTargetApp = "YouTube",
            ),
            adapter = adapter,
        )

        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertTrue("Expected planner to receive inflated YouTube UI instead of blank splash", sawReadyInPlanner)
        assertTrue("Expected at least 3 polls while waiting for splash inflation, got $pollCount", pollCount >= 3)
        assertEquals(1, result.stepLog.first().batchSize)
    }

    @Test
    fun buildAgentJsonPayloadJson_setsJsonMimeTypeAndHighTokenHeadroom() {
        val raw = GeminiDirectRestClient.buildAgentJsonPayloadJson(
            modelName = "api-flash-lite",
            systemInstruction = "Return raw JSON only.",
            prompt = "Tap search",
            attachedBitmap = null,
            maxOutputTokens = 1024,
            thinkingSupported = true,
        )
        val obj = JSONObject(raw)
        val genCfg = obj.getJSONObject("generationConfig")
        assertEquals("application/json", genCfg.getString("responseMimeType"))
        assertEquals(1024, genCfg.getInt("maxOutputTokens"))
        assertEquals("MINIMAL", genCfg.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertTrue(obj.has("systemInstruction"))
        assertEquals(1, obj.getJSONArray("contents").length())
    }
}
