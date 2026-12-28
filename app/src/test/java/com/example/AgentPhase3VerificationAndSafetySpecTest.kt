package com.example

import com.example.agent.AgentActionExecResult
import com.example.agent.AgentActionType
import com.example.agent.AgentEnvironmentAdapter
import com.example.agent.AgentGoalVerifier
import com.example.agent.AgentMissionStatus
import com.example.agent.AgentObservationNode
import com.example.agent.AgentObservationSnapshot
import com.example.agent.AgentPcDelegateResult
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentRiskLevel
import com.example.agent.AgentRunConfig
import com.example.agent.AgentSafetyGuard
import com.example.agent.AgentScreenKind
import com.example.agent.UniversalVisionAgentEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentPhase3VerificationAndSafetySpecTest {

    @Test
    fun classifyRisk_eliminatesFalsePositivesFromReasoningAndSearchQueries() {
        val ytObs = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode(
                    id = "search_box",
                    label = "Search YouTube",
                    resourceId = "com.google.android.youtube:id/search_edit_text",
                    editable = true,
                    focused = true,
                    nearSearchIcon = true,
                ),
                AgentObservationNode(
                    id = "call_tab",
                    label = "Call History",
                    clickable = true,
                ),
            ),
        )

        // Searching queries containing words like "call", "send", "buy", "delete" must be LOW risk
        val searchType = AgentPlannedStep(
            action = AgentActionType.TYPE_TEXT,
            nodeId = "search_box",
            targetLabel = "Search YouTube",
            text = "how to call REST API and send email without deleting data",
            submit = true,
            reasoning = "Search tutorial query so we don't buy or pay for anything.",
        )
        assertEquals(
            AgentRiskLevel.LOW,
            AgentSafetyGuard.classifyRisk(searchType, activePackage = ytObs.packageName, obs = ytObs),
        )

        // Model narration mentioning risk words must NOT flag an innocent tap
        val tapHomeWithCautionReasoning = AgentPlannedStep(
            action = AgentActionType.TAP_NODE,
            nodeId = "n_home",
            targetLabel = "Home",
            badge = "HOME",
            reasoning = "Navigate to Home screen so we do not send, pay, buy, delete, or call by mistake.",
        )
        assertEquals(
            AgentRiskLevel.LOW,
            AgentSafetyGuard.classifyRisk(tapHomeWithCautionReasoning, activePackage = ytObs.packageName, obs = ytObs),
        )

        // Read-only navigation tab "Call History" is safe
        val callHistoryTap = AgentPlannedStep(
            action = AgentActionType.TAP_NODE,
            nodeId = "call_tab",
            targetLabel = "Call History",
        )
        assertEquals(
            AgentRiskLevel.LOW,
            AgentSafetyGuard.classifyRisk(callHistoryTap, activePackage = "com.google.android.dialer", obs = ytObs),
        )
    }

    @Test
    fun classifyRisk_catchesRealCommitsHinglishTargetsAndOutboundChatSubmits() {
        val whatsappObs = AgentObservationSnapshot(
            packageName = "com.whatsapp",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode(
                    id = "wa_search",
                    label = "Search",
                    resourceId = "com.whatsapp:id/search_src_text",
                    editable = true,
                    nearSearchIcon = true,
                ),
                AgentObservationNode(
                    id = "wa_entry",
                    label = "Type a message",
                    resourceId = "com.whatsapp:id/entry",
                    editable = true,
                ),
            ),
        )

        // Searching inside WhatsApp is LOW risk, even if searching someone's name
        val waSearch = AgentPlannedStep(
            action = AgentActionType.TYPE_TEXT,
            nodeId = "wa_search",
            targetLabel = "Search",
            text = "Mom call",
            submit = true,
        )
        assertEquals(
            AgentRiskLevel.LOW,
            AgentSafetyGuard.classifyRisk(waSearch, activePackage = "com.whatsapp", obs = whatsappObs),
        )

        // Submitting text inside an outbound chat composer on WhatsApp MUST require confirmation
        val waSend = AgentPlannedStep(
            action = AgentActionType.TYPE_TEXT,
            nodeId = "wa_entry",
            targetLabel = "Type a message",
            text = "On my way",
            submit = true,
        )
        assertEquals(
            AgentRiskLevel.HIGH_RISK,
            AgentSafetyGuard.classifyRisk(waSend, activePackage = "com.whatsapp", obs = whatsappObs),
        )

        // Hinglish commit buttons must trigger HIGH_RISK
        val hinglishTargets = listOf("Bhej Do", "Pay Karo", "Confirm Order", "Delete Karo", "Order Karo")
        for (lbl in hinglishTargets) {
            val step = AgentPlannedStep(action = AgentActionType.TAP_NODE, targetLabel = lbl)
            assertEquals("Expected HIGH_RISK for '$lbl'", AgentRiskLevel.HIGH_RISK, AgentSafetyGuard.classifyRisk(step))
        }

        // Hinglish vs Q&A outbound detection
        assertTrue(AgentSafetyGuard.isOutboundMessageOrEmailCommand("Mom ko whatsapp msg bhej do"))
        assertFalse(AgentSafetyGuard.isOutboundMessageOrEmailCommand("How to send WhatsApp message in Kotlin"))
    }

    @Test
    fun runMission_rejectsPrematureDoneThenRecoversAndCompletesWhenVerified() = runTest {
        var searched = false
        var planCalls = 0
        val ytHome = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("s1", "Search", clickable = true, editable = true, nearSearchIcon = true),
                AgentObservationNode("h1", "Home", clickable = true),
                AgentObservationNode("s2", "Shorts", clickable = true),
            ),
            screenKind = AgentScreenKind.APP,
        )
        val ytResults = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("q1", "lofi beats", clickable = true, editable = true),
                AgentObservationNode("v1", "Lofi Hip Hop Radio - Beats to Relax", clickable = true),
                AgentObservationNode("v2", "Chill Lofi Beats Mix", clickable = true),
            ),
            screenKind = AgentScreenKind.APP,
        )

        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot = observe(false)
            override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot =
                if (searched) ytResults else ytHome

            override suspend fun executeAction(
                step: AgentPlannedStep,
                obs: AgentObservationSnapshot,
            ): AgentActionExecResult {
                if (step.action == AgentActionType.TYPE_TEXT && step.text.contains("lofi", ignoreCase = true)) {
                    searched = true
                }
                return AgentActionExecResult(true, "Executed ${step.action.wireName}")
            }

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                planCalls++
                return when (planCalls) {
                    // Planner prematurely tries to say DONE before actually searching "lofi beats"
                    1 -> """{"action":"done","message":"YouTube is open."}"""
                    // After verifier rejects premature DONE, planner sees feedback + VERIFY CRITERIA and performs TYPE_TEXT
                    2 -> {
                        assertTrue("Expected VERIFY CRITERIA in prompt", prompt.contains("VERIFY CRITERIA:"))
                        assertTrue("Expected PREMATURE DONE REJECTED feedback", prompt.contains("PREMATURE DONE REJECTED"))
                        """{"action":"type_text","node_id":"s1","target_label":"Search","text":"lofi beats","submit":true}"""
                    }
                    else -> """{"action":"done","message":"Showing lofi beats search results."}"""
                }
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult =
                AgentPcDelegateResult(false, "PC unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val state = UniversalVisionAgentEngine.runMission(
            goal = "Open YouTube and search lofi beats",
            config = AgentRunConfig(
                enabled = true,
                maxSteps = 6,
                stepDelayMs = 0L,
                dynamicSettle = false,
                verifyGoal = "YouTube search results for lofi beats are visible",
            ),
            adapter = adapter,
        )

        assertEquals(AgentMissionStatus.COMPLETED, state.status)
        assertTrue(state.verifiedSuccess)
        assertTrue(searched)
        assertTrue(state.stepLog.any { it.actionLabel == "VERIFY REJECT" })
        assertTrue(state.stepLog.any { it.actionLabel == "TYPE TEXT" })
    }

    @Test
    fun verifyBeforeDone_blocksSplashPermissionAndZeroActionLies() {
        val splashObs = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = emptyList(),
            screenKind = AgentScreenKind.EMPTY_SPLASH,
        )
        val splashCheck = AgentGoalVerifier.verifyBeforeDone(
            goal = "Open YouTube",
            verifyGoal = "",
            fastLaunchTargetApp = "YouTube",
            obs = splashObs,
            logs = emptyList(),
            executedUiActions = 1,
        )
        assertFalse(splashCheck.approved)

        val permObs = AgentObservationSnapshot(
            packageName = "com.google.android.permissioncontroller",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(AgentObservationNode("p1", "Allow", clickable = true)),
            screenKind = AgentScreenKind.PERMISSION_DIALOG,
        )
        val permCheck = AgentGoalVerifier.verifyBeforeDone(
            goal = "Take a photo",
            verifyGoal = "",
            fastLaunchTargetApp = null,
            obs = permObs,
            logs = emptyList(),
            executedUiActions = 1,
        )
        assertFalse(permCheck.approved)

        // Passive read-only goal on the right screen is allowed without fake actions
        val readyAppObs = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("n1", "Search", clickable = true),
                AgentObservationNode("n2", "Home", clickable = true),
            ),
            screenKind = AgentScreenKind.APP,
        )
        val passiveCheck = AgentGoalVerifier.verifyBeforeDone(
            goal = "Check YouTube home",
            verifyGoal = "",
            fastLaunchTargetApp = null,
            obs = readyAppObs,
            logs = emptyList(),
            executedUiActions = 0,
        )
        assertTrue(passiveCheck.approved)
    }

    @Test
    fun runMission_failsCleanlyIfPlannerRepeatedlyReturnsPrematureDoneWithoutActing() = runTest {
        val launcherObs = AgentObservationSnapshot(
            packageName = "com.android.launcher3",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(AgentObservationNode("a1", "Settings", clickable = true)),
            screenKind = AgentScreenKind.APP,
        )
        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot = launcherObs
            override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot) =
                AgentActionExecResult(true, "Executed")
            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String =
                """{"action":"done","message":"Already done!"}"""
            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                AgentPcDelegateResult(false, "PC unused")
            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val state = UniversalVisionAgentEngine.runMission(
            goal = "Turn on Wi-Fi in Settings",
            config = AgentRunConfig(enabled = true, maxSteps = 5, stepDelayMs = 0L, dynamicSettle = false),
            adapter = adapter,
        )

        assertEquals(AgentMissionStatus.FAILED, state.status)
        assertFalse(state.verifiedSuccess)
        assertTrue(state.lastError.contains("Goal verification failed", ignoreCase = true))
        assertEquals(2, state.stepLog.count { it.actionLabel == "VERIFY REJECT" })
    }

    @Test
    fun verifyBeforeDone_blocksPrematureDoneWhileStillInRealVyomHostPackage() {
        val selfObs = AgentObservationSnapshot(
            packageName = "com.aistudio.jarvisvoice.kjrvsx",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("n1", "Speak", clickable = true),
                AgentObservationNode("n2", "Settings", clickable = true),
            ),
            screenKind = AgentScreenKind.APP,
        )
        val result = AgentGoalVerifier.verifyBeforeDone(
            goal = "Open YouTube",
            verifyGoal = "",
            fastLaunchTargetApp = "YouTube",
            obs = selfObs,
            logs = emptyList(),
            executedUiActions = 1,
        )
        assertFalse(result.approved)
        assertTrue(result.reason.contains("com.aistudio.jarvisvoice.kjrvsx"))
    }

    @Test
    fun resolveVerifiedNodeForTap_rejectsShiftedOrMutatedNodeWithSameSequentialId() {
        val originalHash = com.example.accessibility.UiNodeSnapshot.computeHash(
            id = "n_2",
            res = "com.example.app:id/btn_ok",
            bounds = "100,200,400,300",
            flags = "true,false,false,false",
            label = "Confirm",
        )
        val target = com.example.accessibility.UiNodeSnapshot(
            id = "n_2",
            text = "Confirm",
            viewIdResourceName = "com.example.app:id/btn_ok",
            boundsLeft = 100,
            boundsTop = 200,
            boundsRight = 400,
            boundsBottom = 300,
            clickable = true,
            nodeHash = originalHash,
        )
        val sameFresh = target.copy()
        val resolved = com.example.accessibility.UiNodeSnapshot.resolveVerifiedNodeForTap(
            target = target,
            freshSnapshots = listOf(sameFresh),
        )
        assertEquals("Confirm", resolved?.primaryLabel)

        val shiftedHash = com.example.accessibility.UiNodeSnapshot.computeHash(
            id = "n_2",
            res = "com.example.app:id/btn_delete",
            bounds = "100,200,400,300",
            flags = "true,false,false,false",
            label = "Delete Account",
        )
        val shiftedFresh = target.copy(
            text = "Delete Account",
            viewIdResourceName = "com.example.app:id/btn_delete",
            nodeHash = shiftedHash,
        )
        val rejected = com.example.accessibility.UiNodeSnapshot.resolveVerifiedNodeForTap(
            target = target,
            freshSnapshots = listOf(shiftedFresh),
        )
        assertEquals(null, rejected)

        val unhashedTarget = target.copy(nodeHash = "")
        val rejectedUnhashed = com.example.accessibility.UiNodeSnapshot.resolveVerifiedNodeForTap(
            target = unhashedTarget,
            freshSnapshots = listOf(shiftedFresh.copy(nodeHash = "")),
        )
        assertEquals(null, rejectedUnhashed)
    }
}
