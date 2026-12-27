package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.agent.AgentActionType
import com.example.agent.AgentDiagnosticsSnapshot
import com.example.agent.AgentDiagnosticsTracker
import com.example.agent.AgentMissionState
import com.example.agent.AgentMissionStatus
import com.example.agent.AgentStepLogEntry
import com.example.agent.InMemoryAgentDiagnosticsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentPhase6BenchmarkSpecTest {

    @Test
    fun diagnosticsTracker_computesMetricsAndPercentilesCorrectly() {
        val tracker = AgentDiagnosticsTracker(InMemoryAgentDiagnosticsStore())

        val successMission = AgentMissionState(
            status = AgentMissionStatus.COMPLETED,
            goal = "Open YouTube and search kotlin",
            currentStep = 3,
            maxSteps = 8,
            activePackage = "com.google.android.youtube",
            stepLog = listOf(
                AgentStepLogEntry(1, "OPEN APP", "YouTube", "Opened", true, observeMs = 120L, planMs = 300L, actMs = 150L, settleMs = 200L, visionUsed = false, recipeHit = false),
                AgentStepLogEntry(2, "TAP NODE", "Search", "Tapped", true, observeMs = 90L, planMs = 250L, actMs = 100L, settleMs = 110L, visionUsed = false, recipeHit = false),
                AgentStepLogEntry(3, "TYPE TEXT", "Search YouTube", "Typed", true, observeMs = 80L, planMs = 220L, actMs = 120L, settleMs = 150L, visionUsed = false, recipeHit = true),
                AgentStepLogEntry(4, "DONE", "Goal reached", "Done", false),
            ),
            startedAtMs = 1000L,
            finishedAtMs = 2500L,
            recipeUsed = true,
        )

        val failedMission = AgentMissionState(
            status = AgentMissionStatus.FAILED,
            goal = "Open Settings and change Wi-Fi",
            currentStep = 2,
            maxSteps = 6,
            activePackage = "com.android.settings",
            stepLog = listOf(
                AgentStepLogEntry(1, "OPEN APP", "Settings", "Opened", true, observeMs = 200L, planMs = 400L, actMs = 180L, settleMs = 300L, visionUsed = true, recipeHit = false),
                AgentStepLogEntry(2, "TAP NODE", "Wi-Fi", "Failed", false, observeMs = 150L, planMs = 350L, actMs = 100L, settleMs = 100L, visionUsed = true, recipeHit = false),
            ),
            lastError = "Target node not found on screen.",
            startedAtMs = 5000L,
            finishedAtMs = 7000L,
        )

        tracker.recordMission(successMission, cachedRecipeCount = 5)
        tracker.recordMission(failedMission, cachedRecipeCount = 5)

        val snap = tracker.state.value
        assertEquals(2, snap.totalMissions)
        assertEquals(1, snap.succeededMissions)
        assertEquals(1, snap.failedMissions)
        assertEquals(50, snap.successRatePercent)
        assertEquals(50, snap.recipeHitRatePercent)
        assertEquals(5, snap.cachedRecipeCount)
        assertEquals("Open Settings and change Wi-Fi", snap.lastFailureGoal)
        assertEquals("Target node not found on screen.", snap.lastFailureCause)
        assertTrue(snap.avgObserveMs > 0L)
        assertTrue(snap.avgPlanMs > 0L)
        assertTrue(snap.avgActMs > 0L)
        assertTrue(snap.avgSettleMs > 0L)
    }

    @Test
    fun agentBenchmarkHarness_runsRepeatableSimulationsAndMeasuresReliability() {
        val tracker = AgentDiagnosticsTracker(InMemoryAgentDiagnosticsStore())

        // Simulate 10 benchmark runs (8 successes, 2 recipe hits, 2 failures)
        for (i in 1..10) {
            val isSuccess = i <= 8
            val mission = AgentMissionState(
                status = if (isSuccess) AgentMissionStatus.COMPLETED else AgentMissionStatus.FAILED,
                goal = "Benchmark goal $i",
                currentStep = if (isSuccess) 3 else 2,
                maxSteps = 8,
                activePackage = "com.google.android.youtube",
                stepLog = listOf(
                    AgentStepLogEntry(1, "OPEN APP", "YouTube", "Opened", true, observeMs = 100L, planMs = 200L, actMs = 100L, settleMs = 100L, visionUsed = i % 2 == 0, recipeHit = i <= 2),
                    AgentStepLogEntry(2, "TAP NODE", "Search", "Tapped", true, observeMs = 80L, planMs = 180L, actMs = 90L, settleMs = 90L, visionUsed = i % 2 == 1, recipeHit = i <= 2),
                ),
                lastError = if (isSuccess) "" else "Simulation timeout on run $i",
                startedAtMs = 1000L * i,
                finishedAtMs = 1000L * i + 1500L,
                recipeUsed = i <= 2,
            )
            tracker.recordMission(mission, cachedRecipeCount = 10)
        }

        val bench = tracker.state.value
        assertEquals(10, bench.totalMissions)
        assertEquals(8, bench.succeededMissions)
        assertEquals(2, bench.failedMissions)
        assertEquals(80, bench.successRatePercent)
        assertEquals(20, bench.recipeHitRatePercent)
        assertTrue(bench.avgStepLatencyMs > 0L)
        assertTrue(bench.domPercent >= 0 && bench.domPercent <= 100)
    }
}
