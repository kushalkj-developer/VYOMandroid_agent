package com.example

import com.example.agent.AgentActionExecResult
import com.example.agent.AgentActionType
import com.example.agent.AgentEnvironmentAdapter
import com.example.agent.AgentMissionStatus
import com.example.agent.AgentObservationNode
import com.example.agent.AgentObservationSnapshot
import com.example.agent.AgentPcDelegateResult
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentRiskLevel
import com.example.agent.AgentRunConfig
import com.example.agent.AgentSafetyGuard
import com.example.agent.UniversalVisionAgentEngine
import com.example.hub.VyomCommandRegistry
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
@Config(sdk = [34])
class UniversalVisionAgentSpecTest {

    private class FakeAgentAdapter(
        private val observations: List<AgentObservationSnapshot>,
        private val plans: List<String>,
        private val abortOnStep: Int? = null,
        private val pcHandler: (String, String) -> AgentPcDelegateResult = { act, _ ->
            AgentPcDelegateResult(true, "PC executed $act")
        },
    ) : AgentEnvironmentAdapter {
        var observeIdx = 0
        var planIdx = 0
        var aborted = false
        val executedActions = mutableListOf<AgentPlannedStep>()
        val plannerPrompts = mutableListOf<String>()
        val delegatedPc = mutableListOf<Pair<String, String>>()
        val spoken = mutableListOf<String>()

        override suspend fun observe(): AgentObservationSnapshot {
            val snap = observations[observeIdx.coerceAtMost(observations.lastIndex)]
            observeIdx++
            return snap
        }

        override suspend fun executeAction(
            step: AgentPlannedStep,
            obs: AgentObservationSnapshot,
        ): AgentActionExecResult {
            executedActions += step
            return AgentActionExecResult(true, "Executed ${step.action.wireName}")
        }

        override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
            plannerPrompts += prompt
            val reply = plans[planIdx.coerceAtMost(plans.lastIndex)]
            planIdx++
            if (abortOnStep != null && planIdx >= abortOnStep) {
                aborted = true
            }
            return reply
        }

        override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult {
            delegatedPc += pcAction to pcParamsJson
            return pcHandler(pcAction, pcParamsJson)
        }

        override fun isAbortRequested(): Boolean = aborted
        override fun resetAbort() {
            aborted = false
        }

        override fun onSpeakProgress(message: String) {
            spoken += message
        }
    }

    private fun screen(pkg: String, label: String, id: String = "n1"): AgentObservationSnapshot =
        AgentObservationSnapshot(
            packageName = pkg,
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode(
                    id = id,
                    label = label,
                    centerX = 540,
                    centerY = 1200,
                    clickable = true,
                ),
            ),
            hasScreenshot = true,
        )

    @Test
    fun safetyGuardBlocksSensitivePackagesAndClassifiesHighRisk() {
        val blocked = setOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app")
        assertTrue(AgentSafetyGuard.isPackageBlocked("com.phonepe.app", blocked))
        assertTrue(AgentSafetyGuard.isPackageBlocked("com.phonepe.app.sub", blocked))
        assertFalse(AgentSafetyGuard.isPackageBlocked("com.google.android.youtube", blocked))

        val payStep = AgentPlannedStep(action = AgentActionType.TAP_NODE, targetLabel = "Pay Now ₹500")
        assertEquals(AgentRiskLevel.HIGH_RISK, AgentSafetyGuard.classifyRisk(payStep))

        val deleteStep = AgentPlannedStep(action = AgentActionType.TAP_XY, targetLabel = "Delete chat")
        assertEquals(AgentRiskLevel.HIGH_RISK, AgentSafetyGuard.classifyRisk(deleteStep))

        val safeScroll = AgentPlannedStep(action = AgentActionType.SCROLL, direction = "DOWN")
        assertEquals(AgentRiskLevel.LOW, AgentSafetyGuard.classifyRisk(safeScroll))

        val pcShutdown = AgentPlannedStep(action = AgentActionType.DELEGATE_PC, pcAction = "shutdown")
        assertEquals(AgentRiskLevel.HIGH_RISK, AgentSafetyGuard.classifyRisk(pcShutdown))
    }

    @Test
    fun parsePlannedStepHandlesFencedJsonAndNormalizedCoords() {
        val fenced = """
            Sure, here is the next step:
            ```json
            {"action":"tap_xy","target_label":"Search","x":0.5,"y":0.25,"risk":"low","badge":"TAP SEARCH","reasoning":"Open search"}
            ```
        """.trimIndent()
        val parsed = AgentSafetyGuard.parsePlannedStepJson(fenced)
        assertNotNull(parsed)
        assertEquals(AgentActionType.TAP_XY, parsed?.action)
        assertEquals(500, parsed?.normalizedX)
        assertEquals(250, parsed?.normalizedY)
        assertEquals("TAP SEARCH", parsed?.badge)

        assertNull(AgentSafetyGuard.parsePlannedStepJson("not json at all"))
        assertNull(AgentSafetyGuard.parsePlannedStepJson("""{"action":"invented_action"}"""))
    }

    @Test
    fun voiceGoalExtractionAndCancelCommandMatching() {
        assertEquals(
            "open YouTube and play lofi beats",
            AgentSafetyGuard.extractAgentGoalFromUtterance("Run agent to open YouTube and play lofi beats"),
        )
        assertEquals(
            "search headphones on Amazon",
            AgentSafetyGuard.extractAgentGoalFromUtterance("Hey VYOM, autonomously search headphones on Amazon"),
        )
        assertNull(AgentSafetyGuard.extractAgentGoalFromUtterance("What is the weather today?"))
        assertTrue(AgentSafetyGuard.isAgentCancelCommand("stop agent"))
        assertTrue(AgentSafetyGuard.isAgentCancelCommand("Cancel mission"))
        assertFalse(AgentSafetyGuard.isAgentCancelCommand("play music"))
    }

    @Test
    fun happyPathLoopReachesDoneWithCursorLog() = runBlocking {
        val adapter = FakeAgentAdapter(
            observations = listOf(
                screen("com.android.launcher", "YouTube"),
                screen("com.google.android.youtube", "Search"),
                screen("com.google.android.youtube", "Results"),
            ),
            plans = listOf(
                """{"action":"tap_node","node_id":"n1","target_label":"YouTube","badge":"OPEN YT"}""",
                """{"action":"done","message":"YouTube is open and ready."}""",
            ),
        )
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Open YouTube",
            config = AgentRunConfig(maxSteps = 5, stepDelayMs = 0L),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertEquals(1, adapter.executedActions.size)
        assertEquals("YouTube is open and ready.", result.lastSummary)
    }

    @Test
    fun blockedPackageHaltsImmediatelyWithoutActing() = runBlocking {
        val adapter = FakeAgentAdapter(
            observations = listOf(screen("com.phonepe.app", "Pay")),
            plans = listOf("""{"action":"tap_node","target_label":"Pay"}"""),
        )
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Check PhonePe",
            config = AgentRunConfig(
                maxSteps = 5,
                stepDelayMs = 0L,
                blockedPackages = setOf("com.phonepe.app"),
            ),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.FAILED, result.status)
        assertTrue(result.lastError.contains("Blocked sensitive app"))
        assertTrue(adapter.executedActions.isEmpty())
    }

    @Test
    fun highRiskActionPausesAndAbortsWhenDenied() = runBlocking {
        val adapter = FakeAgentAdapter(
            observations = listOf(screen("com.example.shop", "Place Order")),
            plans = listOf("""{"action":"tap_node","target_label":"Place Order","risk":"high"}"""),
        )
        var prompted = ""
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Buy item",
            config = AgentRunConfig(maxSteps = 4, confirmHighRisk = true, stepDelayMs = 0L),
            adapter = adapter,
            awaitUserConfirmation = { p ->
                prompted = p
                false
            },
        )
        assertTrue(prompted.contains("Place Order"))
        assertEquals(AgentMissionStatus.ABORTED, result.status)
        assertTrue(adapter.executedActions.isEmpty())
    }

    @Test
    fun stuckScreenInjectsSelfRecoveryFeedbackIntoNextPrompt() = runBlocking {
        val sameScreen = screen("com.example.app", "Retry")
        val adapter = FakeAgentAdapter(
            observations = listOf(sameScreen, sameScreen, sameScreen, sameScreen),
            plans = listOf(
                """{"action":"tap_node","target_label":"Retry"}""",
                """{"action":"done","message":"Recovered"}""",
            ),
        )
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Tap retry",
            config = AgentRunConfig(maxSteps = 5, stepDelayMs = 0L),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertTrue(adapter.plannerPrompts.size >= 2)
        assertTrue(adapter.plannerPrompts[1].contains("SELF-RECOVERY HINT"))
    }

    @Test
    fun delegatePcAndAbortWorkCleanly() = runBlocking {
        val adapter = FakeAgentAdapter(
            observations = listOf(screen("com.example.vyom", "Home"), screen("com.example.vyom", "Home")),
            plans = listOf(
                """{"action":"delegate_pc","pc_action":"open_url","pc_params":{"url":"https://github.com"}}""",
                """{"action":"done","message":"Opened on PC."}""",
            ),
        )
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Open GitHub on PC",
            config = AgentRunConfig(maxSteps = 4, stepDelayMs = 0L, pcAvailable = true),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertEquals(1, adapter.delegatedPc.size)
        assertEquals("open_url", adapter.delegatedPc[0].first)

        val abortAdapter = FakeAgentAdapter(
            observations = listOf(screen("com.example.vyom", "Home")),
            plans = listOf("""{"action":"scroll","direction":"DOWN"}"""),
            abortOnStep = 1,
        )
        val aborted = UniversalVisionAgentEngine.runMission(
            goal = "Keep scrolling",
            config = AgentRunConfig(maxSteps = 4, stepDelayMs = 0L),
            adapter = abortAdapter,
        )
        assertEquals(AgentMissionStatus.ABORTED, aborted.status)
    }

    @Test
    fun hubCommandRegistryIncludesSharedAgentActions() {
        assertTrue(VyomCommandRegistry.PC_ACTIONS.contains("agent_task"))
        assertTrue(VyomCommandRegistry.PC_ACTIONS.contains("agent_status"))
        assertTrue(VyomCommandRegistry.PC_ACTIONS.contains("cancel_agent_task"))
        assertTrue(VyomCommandRegistry.MOBILE_ACTIONS.contains("run_agent_goal"))
        assertTrue(VyomCommandRegistry.MOBILE_ACTIONS.contains("agent_mission_status"))
        assertTrue(VyomCommandRegistry.MOBILE_ACTIONS.contains("cancel_agent_goal"))
    }

    @Test
    fun parsePlannedStepsJsonSupportsBatchedActionsAndSubmitFlag() {
        val batchJson = """
            {
              "reasoning": "Search immediately",
              "actions": [
                {"action":"tap_node","node_id":"n1","target_label":"Search","badge":"TAP SEARCH"},
                {"action":"type_text","node_id":"n2","text":"lofi beats","submit":true,"badge":"SEARCH"},
                {"action":"scroll","direction":"DOWN"},
                {"action":"scroll","direction":"UP"}
              ]
            }
        """.trimIndent()
        val steps = AgentSafetyGuard.parsePlannedStepsJson(batchJson, maxActions = 3)
        assertEquals(3, steps.size)
        assertEquals(AgentActionType.TAP_NODE, steps[0].action)
        assertEquals(AgentActionType.TYPE_TEXT, steps[1].action)
        assertTrue(steps[1].submit)
        assertEquals("lofi beats", steps[1].text)
        assertEquals(AgentActionType.SCROLL, steps[2].action)
    }

    @Test
    fun fastLaunchSkipsInitialLlmRoundTripAndBatchesNextActions() = runBlocking {
        val adapter = FakeAgentAdapter(
            observations = listOf(
                screen("com.android.launcher", "Home"),
                screen("com.google.android.youtube", "Search", id = "s1"),
                screen("com.google.android.youtube", "Search box", id = "s2"),
                screen("com.google.android.youtube", "Results lofi", id = "r1"),
            ),
            plans = listOf(
                """{"actions":[{"action":"tap_node","node_id":"s1","target_label":"Search"},{"action":"type_text","node_id":"s2","text":"lofi","submit":true}]}""",
                """{"action":"done","message":"Showing lofi results."}""",
            ),
        )
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Open YouTube, search lofi",
            config = AgentRunConfig(
                maxSteps = 6,
                stepDelayMs = 0L,
                dynamicSettle = false,
                fastLaunchTargetApp = "YouTube",
            ),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        // Step 1 fast-launched YouTube with zero LLM calls; only 2 planner turns were needed total
        assertEquals(2, adapter.plannerPrompts.size)
        assertEquals(AgentActionType.OPEN_APP, adapter.executedActions[0].action)
        assertEquals("YouTube", adapter.executedActions[0].appName)
        assertEquals(AgentActionType.TAP_NODE, adapter.executedActions[1].action)
        assertEquals(AgentActionType.TYPE_TEXT, adapter.executedActions[2].action)
        assertTrue(adapter.executedActions[2].submit)
    }

    @Test
    fun batchExecutionStillHaltsOnHighRiskStep() = runBlocking {
        val adapter = FakeAgentAdapter(
            observations = listOf(
                screen("com.example.shop", "Cart", id = "c1"),
                screen("com.example.shop", "Checkout", id = "c2"),
            ),
            plans = listOf(
                """{"actions":[{"action":"tap_node","node_id":"c1","target_label":"Cart"},{"action":"tap_node","node_id":"c2","target_label":"Pay Now","risk":"high"}]}""",
            ),
        )
        var confirmedPrompt = ""
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Checkout cart",
            config = AgentRunConfig(maxSteps = 5, confirmHighRisk = true, stepDelayMs = 0L),
            adapter = adapter,
            awaitUserConfirmation = { prompt ->
                confirmedPrompt = prompt
                false
            },
        )
        assertEquals(AgentMissionStatus.ABORTED, result.status)
        assertTrue(confirmedPrompt.contains("Pay Now"))
        // Safe first step executed, high-risk second step was blocked before running
        assertEquals(1, adapter.executedActions.size)
        assertEquals("Cart", adapter.executedActions[0].targetLabel)
    }

    @Test
    fun cursorRemainsPinnedOnExitWhenMoreScreenTasksQueued() = runBlocking {
        val pinCalls = mutableListOf<Boolean>()
        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot =
                screen("com.google.android.youtube", "Search", id = "s1")

            override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot) =
                AgentActionExecResult(true, "ok")

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String =
                """{"action":"done","message":"Task 1 done."}"""

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                AgentPcDelegateResult(false, "unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
            override fun onCursorPinChanged(pinned: Boolean, badge: String) {
                pinCalls += pinned
            }

            override fun shouldKeepCursorPinnedOnExit(): Boolean = true
        }
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Check YouTube",
            config = AgentRunConfig(maxSteps = 4, stepDelayMs = 0L, dynamicSettle = false),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertTrue(pinCalls.contains(true))
        assertFalse(pinCalls.contains(false))
    }

    @Test
    fun plannerRetriesUpToThreeInvalidRepliesBeforeFailing() = runBlocking {
        var calls = 0
        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot =
                screen("com.google.android.youtube", "Search", id = "s1")

            override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot) =
                AgentActionExecResult(true, "ok")

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                calls++
                return if (calls <= 2) "thinking..." else """{"action":"done","message":"Recovered on attempt 3."}"""
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                AgentPcDelegateResult(false, "unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }
        val result = UniversalVisionAgentEngine.runMission(
            goal = "Check YouTube",
            config = AgentRunConfig(maxSteps = 5, stepDelayMs = 0L, dynamicSettle = false),
            adapter = adapter,
        )
        assertEquals(AgentMissionStatus.COMPLETED, result.status)
        assertEquals(3, calls)
    }
}

