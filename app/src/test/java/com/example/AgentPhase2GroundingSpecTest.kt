package com.example

import com.example.accessibility.UiNodeSnapshot
import com.example.agent.AgentActionExecResult
import com.example.agent.AgentActionType
import com.example.agent.AgentEnvironmentAdapter
import com.example.agent.AgentGroundingPolicy
import com.example.agent.AgentMissionStatus
import com.example.agent.AgentObservationNode
import com.example.agent.AgentObservationSnapshot
import com.example.agent.AgentPcDelegateResult
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentRunConfig
import com.example.agent.AgentScreenKind
import com.example.agent.UniversalVisionAgentEngine
import kotlinx.coroutines.test.runTest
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
@Config(sdk = [36])
class AgentPhase2GroundingSpecTest {

    @Test
    fun decideScreenshotAction_reusesSameFrameAndThrottlesRapidLiveCaptures() {
        // 1. Same screen with cached frame -> REUSE_CACHED even within cooldown
        val reuse = AgentGroundingPolicy.decideScreenshotAction(
            includeScreenshot = true,
            nowMs = 1_300L,
            lastCaptureAtMs = 1_000L,
            currentUiSignature = "pkg::sigA",
            lastCapturedSignature = "pkg::sigA",
            hasCachedBitmap = true,
        )
        assertEquals(AgentGroundingPolicy.ScreenshotDecision.REUSE_CACHED, reuse)

        // 2. Different screen within 1100ms OS cooldown -> SKIP_THROTTLED
        val throttled = AgentGroundingPolicy.decideScreenshotAction(
            includeScreenshot = true,
            nowMs = 1_600L,
            lastCaptureAtMs = 1_000L,
            currentUiSignature = "pkg::sigB",
            lastCapturedSignature = "pkg::sigA",
            hasCachedBitmap = true,
        )
        assertEquals(AgentGroundingPolicy.ScreenshotDecision.SKIP_THROTTLED, throttled)

        // 3. Different screen after cooldown -> CAPTURE_LIVE
        val live = AgentGroundingPolicy.decideScreenshotAction(
            includeScreenshot = true,
            nowMs = 2_250L,
            lastCaptureAtMs = 1_000L,
            currentUiSignature = "pkg::sigB",
            lastCapturedSignature = "pkg::sigA",
            hasCachedBitmap = true,
        )
        assertEquals(AgentGroundingPolicy.ScreenshotDecision.CAPTURE_LIVE, live)
    }

    @Test
    fun rankAndSelectNodes_prioritizesFocusedAndOnScreenAndSynthesizesIconLabels() {
        val raw = listOf(
            UiNodeSnapshot(
                id = "offscreen",
                text = "Hidden Item",
                clickable = true,
                boundsLeft = 0, boundsTop = 3200, boundsRight = 200, boundsBottom = 3400,
            ),
            UiNodeSnapshot(
                id = "icon_search",
                viewIdResourceName = "com.example:id/action_search_btn",
                clickable = true,
                boundsLeft = 880, boundsTop = 80, boundsRight = 1020, boundsBottom = 200,
            ),
            UiNodeSnapshot(
                id = "focused_edit",
                hintText = "Search videos",
                editable = true,
                focused = true,
                boundsLeft = 100, boundsTop = 90, boundsRight = 850, boundsBottom = 190,
            ),
            UiNodeSnapshot(
                id = "pw",
                text = "secret123",
                editable = true,
                isPassword = true,
                boundsLeft = 100, boundsTop = 600, boundsRight = 850, boundsBottom = 700,
            ),
        )

        val ranked = AgentGroundingPolicy.rankAndSelectNodes(raw, screenWidth = 1080, screenHeight = 2400, limit = 10)
        assertEquals("focused_edit", ranked.first().id)
        assertTrue(ranked.first().focused)
        val iconNode = ranked.first { it.id == "icon_search" }
        assertTrue(iconNode.label.contains("search", ignoreCase = true))
        val pwNode = ranked.first { it.id == "pw" }
        assertEquals("", pwNode.label) // Password contents must never leak into prompt
        assertFalse(ranked.first { it.id == "offscreen" }.inViewport)
    }

    @Test
    fun classifyScreenContext_detectsPermissionPopupAndLoginSafely() {
        val permKind = AgentGroundingPolicy.classifyScreenContext(
            packageName = "com.google.android.permissioncontroller",
            nodes = listOf(AgentObservationNode("p1", "While using the app", clickable = true)),
        )
        assertEquals(AgentScreenKind.PERMISSION_DIALOG, permKind.kind)

        val safePopup = AgentGroundingPolicy.classifyScreenContext(
            packageName = "com.example.shop",
            nodes = listOf(
                AgentObservationNode("d1", "Try Premium Free"),
                AgentObservationNode("d2", "Not now", clickable = true),
            ),
        )
        assertEquals(AgentScreenKind.POPUP_OVERLAY, safePopup.kind)
        assertEquals("Not now", safePopup.dismissLabel)

        // Sensitive delete/pay dialogs must NEVER be classified as auto-dismissable popups
        val sensitive = AgentGroundingPolicy.classifyScreenContext(
            packageName = "com.example.bank",
            nodes = listOf(
                AgentObservationNode("s1", "Confirm payment of $50"),
                AgentObservationNode("s2", "Close", clickable = true),
            ),
        )
        assertEquals(AgentScreenKind.APP, sensitive.kind)

        val login = AgentGroundingPolicy.classifyScreenContext(
            packageName = "com.example.app",
            nodes = listOf(
                AgentObservationNode("l1", "Sign in"),
                AgentObservationNode("l2", "Continue with Google", clickable = true),
            ),
        )
        assertEquals(AgentScreenKind.LOGIN_WALL, login.kind)
    }

    @Test
    fun deterministicRecovery_dismissesSafePopupOrHidesKeyboardButNeverGrantsPermissions() {
        val popupObs = AgentObservationSnapshot(
            packageName = "com.example.app",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("x1", "Not now", clickable = true, centerX = 500, centerY = 1200),
            ),
            screenKind = AgentScreenKind.POPUP_OVERLAY,
            popupDismissLabel = "Not now",
        )
        val dismiss = AgentGroundingPolicy.buildDeterministicRecoveryAction(
            obs = popupObs,
            stuckCount = 2,
            lastAction = AgentActionType.TAP_NODE,
            lastTargetY = 800,
            alreadyScrolledDown = false,
            alreadyDismissedKeyboard = false,
        )
        assertNotNull(dismiss)
        assertEquals(AgentActionType.TAP_NODE, dismiss!!.action)
        assertEquals("x1", dismiss.nodeId)

        val kbObs = AgentObservationSnapshot(
            packageName = "com.example.app",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(AgentObservationNode("b1", "Next", clickable = true, centerX = 500, centerY = 1900)),
            keyboardVisible = true,
            screenKind = AgentScreenKind.APP,
        )
        val hideKb = AgentGroundingPolicy.buildDeterministicRecoveryAction(
            obs = kbObs,
            stuckCount = 2,
            lastAction = AgentActionType.TAP_NODE,
            lastTargetY = 1900,
            alreadyScrolledDown = false,
            alreadyDismissedKeyboard = false,
        )
        assertNotNull(hideKb)
        assertEquals(AgentActionType.GLOBAL_NAV, hideKb!!.action)
        assertEquals("BACK", hideKb.navTarget)

        val permObs = AgentObservationSnapshot(
            packageName = "com.google.android.permissioncontroller",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(AgentObservationNode("p1", "Allow", clickable = true, centerX = 500, centerY = 1500)),
            screenKind = AgentScreenKind.PERMISSION_DIALOG,
        )
        assertNull(
            AgentGroundingPolicy.buildDeterministicRecoveryAction(
                obs = permObs,
                stuckCount = 3,
                lastAction = AgentActionType.TAP_NODE,
                lastTargetY = 1500,
                alreadyScrolledDown = false,
                alreadyDismissedKeyboard = false,
            ),
        )
    }

    @Test
    fun runMission_autoDismissesBlockingPopupWithZeroExtraLlmCallWhenStuck() = runTest {
        var popupDismissed = false
        var llmCalls = 0
        val popupObs = AgentObservationSnapshot(
            packageName = "com.example.reader",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("p_btn", "Not now", clickable = true, centerX = 500, centerY = 1200),
                AgentObservationNode("p_title", "Enable tips", clickable = true, centerX = 500, centerY = 900),
                AgentObservationNode("p_body", "Get daily alerts", clickable = true, centerX = 500, centerY = 1050),
            ),
            screenKind = AgentScreenKind.POPUP_OVERLAY,
            popupDismissLabel = "Not now",
        )
        val cleanObs = AgentObservationSnapshot(
            packageName = "com.example.reader",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("r1", "Article", clickable = true, centerX = 500, centerY = 500),
                AgentObservationNode("r2", "Bookmark", clickable = true, centerX = 900, centerY = 120),
                AgentObservationNode("r3", "Share", clickable = true, centerX = 800, centerY = 120),
            ),
            screenKind = AgentScreenKind.APP,
        )

        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot = observe(false)
            override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot =
                if (popupDismissed) cleanObs else popupObs

            override suspend fun executeAction(
                step: AgentPlannedStep,
                obs: AgentObservationSnapshot,
            ): AgentActionExecResult {
                if (step.nodeId == "p_btn") popupDismissed = true
                return AgentActionExecResult(true, "Tapped ${step.targetLabel}")
            }

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                llmCalls++
                return if (!popupDismissed) {
                    // Simulate stuck attempts on a blocked element
                    """{"action":"tap_node","node_id":"p_body","target_label":"Get daily alerts","reasoning":"trying item"}"""
                } else {
                    """{"action":"done","message":"Popup dismissed and article opened."}"""
                }
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult =
                AgentPcDelegateResult(false, "PC unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val mission = UniversalVisionAgentEngine.runMission(
            goal = "Open the article",
            config = AgentRunConfig(enabled = true, maxSteps = 6, stepDelayMs = 0L, dynamicSettle = false),
            adapter = adapter,
        )

        assertEquals(AgentMissionStatus.COMPLETED, mission.status)
        assertTrue(popupDismissed)
        assertTrue("Expected zero-LLM recovery step logged", mission.stepLog.any { it.targetSummary == "Not now" && it.planMs == 0L })
        assertEquals(3, llmCalls) // 2 stuck taps + 1 final DONE (dismissal itself used 0 LLM calls!)
    }

    @Test
    fun buildPlannerPrompt_includesFocusFlagKeyboardAndScreenKind() {
        val obs = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("e1", "Search YouTube", editable = true, focused = true, centerX = 540, centerY = 120),
            ),
            keyboardVisible = true,
            screenKind = AgentScreenKind.POPUP_OVERLAY,
            popupDismissLabel = "Got it",
            screenshotThrottled = true,
        )
        val prompt = UniversalVisionAgentEngine.buildPlannerPrompt(
            goal = "Search music",
            stepNumber = 2,
            maxSteps = 8,
            obs = obs,
            history = emptyList(),
            lastFeedback = "",
            stuckCount = 0,
            pcAvailable = false,
        )
        assertTrue(prompt.contains("kb=true"))
        assertTrue(prompt.contains("shotThrottled=true"))
        assertTrue(prompt.contains("screen=POPUP_OVERLAY"))
        assertTrue(prompt.contains("[e1](FE)"))
        assertTrue(prompt.contains("OVERLAY HINT"))
    }
}
