package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
import com.example.agent.AgentScreenKind
import com.example.agent.AppRecipeMemory
import com.example.agent.FileAppRecipeStore
import com.example.agent.InMemoryAppRecipeStore
import com.example.agent.RecordedMissionStep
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
class AgentPhase5RecipeMemorySpecTest {

    @Test
    fun recordsVerifiedFlowAndReplaysWithZeroLlmAndDynamicQuerySubstitution() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val diskStore = FileAppRecipeStore(context).also { it.clear() }
        val recipeMem = AppRecipeMemory(diskStore)

        try {
            var phase = "launcher"
            var lastTypedText = ""
            var planCallsMission1 = 0

            val launcherObs = AgentObservationSnapshot(
                packageName = "com.android.launcher3",
                screenWidth = 1080,
                screenHeight = 2400,
                nodes = listOf(
                    AgentObservationNode("yt_icon", "YouTube", clickable = true),
                ),
            )
            val ytHomeObs = AgentObservationSnapshot(
                packageName = "com.google.android.youtube",
                screenWidth = 1080,
                screenHeight = 2400,
                nodes = listOf(
                    AgentObservationNode(
                        id = "n_search_btn",
                        label = "Search",
                        resourceId = "com.google.android.youtube:id/menu_item_search",
                        clickable = true,
                        nearSearchIcon = true,
                    ),
                    AgentObservationNode("n_home", "Home", clickable = true),
                    AgentObservationNode("n_shorts", "Shorts", clickable = true),
                ),
            )
            val ytSearchFocusedObs = AgentObservationSnapshot(
                packageName = "com.google.android.youtube",
                screenWidth = 1080,
                screenHeight = 2400,
                nodes = listOf(
                    AgentObservationNode(
                        id = "n_search_box",
                        label = "Search YouTube",
                        resourceId = "com.google.android.youtube:id/search_edit_text",
                        editable = true,
                        focused = true,
                    ),
                ),
            )
            fun resultsObsFor(query: String) = AgentObservationSnapshot(
                packageName = "com.google.android.youtube",
                screenWidth = 1080,
                screenHeight = 2400,
                nodes = listOf(
                    AgentObservationNode(
                        id = "n_query_chip",
                        label = query,
                        clickable = true,
                    ),
                    AgentObservationNode(
                        id = "n_video_1",
                        label = "Top result for $query",
                        clickable = true,
                    ),
                ),
            )

            fun currentObs(): AgentObservationSnapshot = when (phase) {
                "launcher" -> launcherObs
                "yt_home" -> ytHomeObs
                "yt_search_box" -> ytSearchFocusedObs
                else -> resultsObsFor(lastTypedText)
            }

            val firstAdapter = object : AgentEnvironmentAdapter {
                override suspend fun observe(): AgentObservationSnapshot = currentObs()
                override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot = currentObs()
                override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot): AgentActionExecResult {
                    when (step.action) {
                        AgentActionType.OPEN_APP -> phase = "yt_home"
                        AgentActionType.TAP_NODE -> phase = "yt_search_box"
                        AgentActionType.TYPE_TEXT -> {
                            lastTypedText = step.text
                            phase = "yt_results"
                        }
                        else -> Unit
                    }
                    return AgentActionExecResult(true, "Executed ${step.action.wireName}")
                }

                override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                    planCallsMission1++
                    return when (phase) {
                        "launcher" -> """{"action":"open_app","app":"YouTube"}"""
                        "yt_home" -> """{"action":"tap_node","node_id":"n_search_btn","target_label":"Search"}"""
                        "yt_search_box" -> """{"action":"type_text","node_id":"n_search_box","target_label":"Search YouTube","text":"AI news","submit":true}"""
                        else -> """{"action":"done","message":"Searched AI news on YouTube."}"""
                    }
                }

                override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                    AgentPcDelegateResult(false, "unused")

                override fun isAbortRequested(): Boolean = false
                override fun resetAbort() = Unit
            }

            val mission1 = UniversalVisionAgentEngine.runMission(
                goal = "Open YouTube and search AI news",
                config = AgentRunConfig(
                    enabled = true,
                    maxSteps = 8,
                    stepDelayMs = 0L,
                    dynamicSettle = false,
                    useRecipeMemory = true,
                    recipeMemory = recipeMem,
                ),
                adapter = firstAdapter,
            )

            assertEquals(AgentMissionStatus.COMPLETED, mission1.status)
            assertTrue(mission1.verifiedSuccess)
            assertFalse(mission1.recipeUsed)
            assertEquals(4, planCallsMission1)

            // Verify persisted on disk and reloaded cleanly into a fresh AppRecipeMemory instance.
            val reloadedMem = AppRecipeMemory(FileAppRecipeStore(context))
            val storedMatch = reloadedMem.findMatch("Open YouTube and search lo-fi music")
            assertNotNull(storedMatch)
            assertEquals("lo-fi music", storedMatch!!.dynamicQuery)
            assertEquals("com.google.android.youtube", storedMatch.recipe.primaryPackage)
            assertEquals(1, storedMatch.recipe.successCount)
            assertTrue(storedMatch.recipe.hasDynamicQuery)
            assertEquals(
                listOf(AgentActionType.OPEN_APP, AgentActionType.TAP_NODE, AgentActionType.TYPE_TEXT),
                storedMatch.recipe.steps.map { it.action },
            )
            assertEquals(AppRecipeMemory.QUERY_PLACEHOLDER, storedMatch.recipe.steps.last().textTemplate)

            // Reset environment to launcher and execute a DIFFERENT search query with 0 LLM calls.
            phase = "launcher"
            lastTypedText = ""
            var planCallsMission2 = 0
            var screenshotRequestsMission2 = 0

            val replayAdapter = object : AgentEnvironmentAdapter {
                override suspend fun observe(): AgentObservationSnapshot = observe(false)
                override suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot {
                    if (includeScreenshot) screenshotRequestsMission2++
                    return currentObs().copy(hasScreenshot = includeScreenshot)
                }

                override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot): AgentActionExecResult {
                    when (step.action) {
                        AgentActionType.OPEN_APP -> phase = "yt_home"
                        AgentActionType.TAP_NODE -> phase = "yt_search_box"
                        AgentActionType.TYPE_TEXT -> {
                            lastTypedText = step.text
                            phase = "yt_results"
                        }
                        else -> Unit
                    }
                    return AgentActionExecResult(true, "Replayed ${step.action.wireName}")
                }

                override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                    planCallsMission2++
                    return """{"action":"fail","message":"Planner should not be called during recipe hit"}"""
                }

                override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                    AgentPcDelegateResult(false, "unused")

                override fun isAbortRequested(): Boolean = false
                override fun resetAbort() = Unit
            }

            val mission2 = UniversalVisionAgentEngine.runMission(
                goal = "Open YouTube and search lo-fi music",
                config = AgentRunConfig(
                    enabled = true,
                    maxSteps = 8,
                    stepDelayMs = 0L,
                    dynamicSettle = false,
                    useRecipeMemory = true,
                    recipeMemory = reloadedMem,
                ),
                adapter = replayAdapter,
            )

            assertEquals(AgentMissionStatus.COMPLETED, mission2.status)
            assertTrue(mission2.verifiedSuccess)
            assertTrue(mission2.recipeUsed)
            assertEquals("lo-fi music", lastTypedText)
            assertEquals(0, planCallsMission2)
            assertEquals(0, screenshotRequestsMission2)
            assertTrue(mission2.zeroLlmSteps >= 3)

            val afterReuse = reloadedMem.findMatch("Open YouTube and search jazz")
            assertNotNull(afterReuse)
            assertEquals(2, afterReuse!!.recipe.successCount)
        } finally {
            diskStore.clear()
        }
    }

    @Test
    fun recipeAutoInvalidatesOnUiMismatchOrRuntimeFailureAndHandsOffToLivePlanner() = runTest {
        val recipeMem = AppRecipeMemory(InMemoryAppRecipeStore())
        val cachedHome = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode(
                    id = "old_search",
                    label = "Search",
                    resourceId = "com.google.android.youtube:id/old_search_btn",
                    clickable = true,
                ),
            ),
        )
        recipeMem.recordVerifiedMission(
            goal = "Open YouTube search tab",
            recordedSteps = listOf(
                RecordedMissionStep(
                    plannedStep = AgentPlannedStep(
                        action = AgentActionType.TAP_NODE,
                        nodeId = "old_search",
                        targetLabel = "Search",
                    ),
                    beforeObs = cachedHome,
                    riskLevel = AgentRiskLevel.LOW,
                ),
            ),
        )
        val initialYtRecipe = recipeMem.findMatch("Open YouTube search tab")?.recipe
        assertNotNull(initialYtRecipe)

        // Scenario A: UI changed completely -> node mismatch -> invalidates recipe immediately and hands off to live planner.
        var clickedNewSearch = false
        var seenInvalidatedBeforeHandoffA = false
        val redesignedHome = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode(
                    id = "new_find",
                    label = "Find Videos",
                    resourceId = "com.google.android.youtube:id/find_v2",
                    clickable = true,
                ),
            ),
        )
        val afterTapScreen = AgentObservationSnapshot(
            packageName = "com.google.android.youtube",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("input_v2", "Type query", editable = true, focused = true),
            ),
        )
        var fallbackPlanCalls = 0
        val handoffAdapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot =
                if (clickedNewSearch) afterTapScreen else redesignedHome

            override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot): AgentActionExecResult {
                if (step.nodeId == "new_find") clickedNewSearch = true
                return AgentActionExecResult(true, "Clicked ${step.targetLabel}")
            }

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                fallbackPlanCalls++
                if (fallbackPlanCalls == 1) {
                    seenInvalidatedBeforeHandoffA = recipeMem.findMatch("Open YouTube search tab") == null
                }
                return if (!clickedNewSearch) {
                    """{"action":"tap_node","node_id":"new_find","target_label":"Find Videos"}"""
                } else {
                    """{"action":"done","message":"Recovered via live planner."}"""
                }
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                AgentPcDelegateResult(false, "unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val stateA = UniversalVisionAgentEngine.runMission(
            goal = "Open YouTube search tab",
            config = AgentRunConfig(
                enabled = true,
                maxSteps = 6,
                stepDelayMs = 0L,
                dynamicSettle = false,
                useRecipeMemory = true,
                recipeMemory = recipeMem,
            ),
            adapter = handoffAdapter,
        )

        assertEquals(AgentMissionStatus.COMPLETED, stateA.status)
        assertTrue(clickedNewSearch)
        assertEquals(2, fallbackPlanCalls)
        assertTrue(stateA.stepLog.any { it.actionLabel == "RECIPE MISS" })
        assertTrue("Stale recipe must be invalidated before live planner handoff", seenInvalidatedBeforeHandoffA)
        assertFalse(recipeMem.listRecipes().any { it.id == initialYtRecipe!!.id })
        val healedYtRecipe = recipeMem.findMatch("Open YouTube search tab")?.recipe
        assertNotNull(healedYtRecipe)
        assertEquals("com.google.android.youtube:id/find_v2", healedYtRecipe!!.steps.first().resourceId)

        // Scenario B: Cached node exists in DOM, but execution fails at runtime -> invalidates and hands off.
        val initialChromeRecipe = recipeMem.recordVerifiedMission(
            goal = "Open Chrome downloads",
            recordedSteps = listOf(
                RecordedMissionStep(
                    plannedStep = AgentPlannedStep(
                        action = AgentActionType.TAP_NODE,
                        nodeId = "dl_btn",
                        targetLabel = "Downloads",
                    ),
                    beforeObs = AgentObservationSnapshot(
                        packageName = "com.android.chrome",
                        screenWidth = 1080,
                        screenHeight = 2400,
                        nodes = listOf(
                            AgentObservationNode("dl_btn", "Downloads", "com.android.chrome:id/dl", clickable = true),
                        ),
                    ),
                    riskLevel = AgentRiskLevel.LOW,
                ),
            ),
        )
        assertNotNull(initialChromeRecipe)

        var recoveredRuntimeFailure = false
        var seenInvalidatedBeforeHandoffB = false
        val chromeObs = AgentObservationSnapshot(
            packageName = "com.android.chrome",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("dl_btn", "Downloads", "com.android.chrome:id/dl", clickable = true),
                AgentObservationNode("menu_btn", "More options", "com.android.chrome:id/menu", clickable = true),
            ),
        )
        val chromeDownloadsObs = AgentObservationSnapshot(
            packageName = "com.android.chrome",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("dl_header", "Your Downloads", clickable = false),
            ),
        )
        val runtimeFailAdapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot =
                if (recoveredRuntimeFailure) chromeDownloadsObs else chromeObs

            override suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot): AgentActionExecResult {
                return if (step.nodeId == "dl_btn") {
                    AgentActionExecResult(false, "Stale node detached")
                } else {
                    recoveredRuntimeFailure = true
                    AgentActionExecResult(true, "Opened Downloads via menu")
                }
            }

            override suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String {
                if (!recoveredRuntimeFailure) {
                    seenInvalidatedBeforeHandoffB = recipeMem.findMatch("Open Chrome downloads") == null
                }
                return if (!recoveredRuntimeFailure) {
                    """{"action":"tap_node","node_id":"menu_btn","target_label":"More options"}"""
                } else {
                    """{"action":"done","message":"Downloads open."}"""
                }
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String) =
                AgentPcDelegateResult(false, "unused")

            override fun isAbortRequested(): Boolean = false
            override fun resetAbort() = Unit
        }

        val stateB = UniversalVisionAgentEngine.runMission(
            goal = "Open Chrome downloads",
            config = AgentRunConfig(
                enabled = true,
                maxSteps = 6,
                stepDelayMs = 0L,
                dynamicSettle = false,
                useRecipeMemory = true,
                recipeMemory = recipeMem,
            ),
            adapter = runtimeFailAdapter,
        )

        assertEquals(AgentMissionStatus.COMPLETED, stateB.status)
        assertTrue(recoveredRuntimeFailure)
        assertTrue("Recipe must be invalidated on runtime action failure before live planner runs", seenInvalidatedBeforeHandoffB)
        assertFalse(recipeMem.listRecipes().any { it.id == initialChromeRecipe!!.id })
    }

    @Test
    fun securityFilterBlocksPasswordsOtpsPaymentsOutboundSendsAndRestrictedScreens() {
        val recipeMem = AppRecipeMemory(InMemoryAppRecipeStore())
        val safeObs = AgentObservationSnapshot(
            packageName = "com.example.shop",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("b1", "Proceed", "com.example.shop:id/proceed", clickable = true),
            ),
        )

        // 1. Payment / order / UPI goals never cache
        assertNull(
            recipeMem.recordVerifiedMission(
                goal = "Open Amazon and pay for order",
                recordedSteps = listOf(
                    RecordedMissionStep(
                        plannedStep = AgentPlannedStep(AgentActionType.TAP_NODE, nodeId = "b1", targetLabel = "Proceed"),
                        beforeObs = safeObs,
                        riskLevel = AgentRiskLevel.LOW,
                    ),
                ),
            ),
        )
        assertFalse(AppRecipeMemory.isGoalSafeToCache("Send UPI payment to Rahul"))
        assertFalse(AppRecipeMemory.isGoalSafeToCache("Open Swiggy and pay karo"))

        // 2. Outbound sends / HIGH_RISK steps never cache
        assertNull(
            recipeMem.recordVerifiedMission(
                goal = "Open WhatsApp and send message to Mom",
                recordedSteps = listOf(
                    RecordedMissionStep(
                        plannedStep = AgentPlannedStep(
                            action = AgentActionType.TYPE_TEXT,
                            nodeId = "wa_msg",
                            text = "Hello",
                            submit = true,
                        ),
                        beforeObs = safeObs.copy(packageName = "com.whatsapp"),
                        riskLevel = AgentRiskLevel.HIGH_RISK,
                    ),
                ),
            ),
        )

        // 3. Password fields & OTP code entry never cache
        val passwordObs = AgentObservationSnapshot(
            packageName = "com.example.app",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("pwd", "Password", editable = true, isPassword = true),
            ),
        )
        assertNull(
            recipeMem.recordVerifiedMission(
                goal = "Open Example App and sign in",
                recordedSteps = listOf(
                    RecordedMissionStep(
                        plannedStep = AgentPlannedStep(AgentActionType.TYPE_TEXT, nodeId = "pwd", text = "s3cr3t"),
                        beforeObs = passwordObs,
                        riskLevel = AgentRiskLevel.LOW,
                    ),
                ),
            ),
        )

        val otpObs = AgentObservationSnapshot(
            packageName = "com.example.auth",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(
                AgentObservationNode("otp_box", "Enter OTP code", "com.example.auth:id/otp_input", editable = true),
            ),
        )
        assertNull(
            recipeMem.recordVerifiedMission(
                goal = "Verify account",
                recordedSteps = listOf(
                    RecordedMissionStep(
                        plannedStep = AgentPlannedStep(AgentActionType.TYPE_TEXT, nodeId = "otp_box", text = "482910"),
                        beforeObs = otpObs,
                        riskLevel = AgentRiskLevel.LOW,
                    ),
                ),
            ),
        )

        // 4. Sensitive banking/wallet packages & restricted screens never cache or replay
        val bankObs = safeObs.copy(packageName = "com.phonepe.app")
        assertNull(
            recipeMem.recordVerifiedMission(
                goal = "Open PhonePe history",
                recordedSteps = listOf(
                    RecordedMissionStep(
                        plannedStep = AgentPlannedStep(AgentActionType.TAP_NODE, nodeId = "b1", targetLabel = "History"),
                        beforeObs = bankObs,
                        riskLevel = AgentRiskLevel.LOW,
                    ),
                ),
            ),
        )
        assertNull(
            recipeMem.recordVerifiedMission(
                goal = "Open Settings permissions",
                recordedSteps = listOf(
                    RecordedMissionStep(
                        plannedStep = AgentPlannedStep(AgentActionType.TAP_NODE, nodeId = "b1", targetLabel = "Allow"),
                        beforeObs = safeObs.copy(screenKind = AgentScreenKind.PERMISSION_DIALOG),
                        riskLevel = AgentRiskLevel.LOW,
                    ),
                ),
            ),
        )

        assertTrue(recipeMem.listRecipes().isEmpty())
    }
}
