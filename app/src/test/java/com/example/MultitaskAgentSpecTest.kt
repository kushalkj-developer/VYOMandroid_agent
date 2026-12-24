package com.example

import android.speech.SpeechRecognizer
import com.example.accessibility.AgentCursorController
import com.example.agent.AgenticTaskPlanner
import com.example.agent.MultitaskOrchestrator
import com.example.agent.TaskItemStatus
import com.example.agent.TaskLane
import com.example.voice.LiveVoiceRecoveryPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultitaskAgentSpecTest {

    @Test
    fun planner_splitsAppAndSearchIntoScreenAgentMission() {
        assertTrue(AgenticTaskPlanner.shouldRouteToMultitaskPlanner("open YouTube and search lo-fi beats"))
        val plan = AgenticTaskPlanner.parseFastCompoundPlan("open YouTube and search lo-fi beats")
        assertNotNull(plan)
        assertEquals(1, plan!!.subtasks.size)
        val task = plan.subtasks.first()
        assertEquals(TaskLane.SCREEN_AGENT, task.lane)
        assertEquals("YouTube", task.targetApp)
        assertEquals("lo-fi beats", task.searchQuery)
        assertTrue(task.needsDeepAgent)
    }

    @Test
    fun planner_splitsCompoundMixedDeviceRequestAcrossLanes() {
        val plan = AgenticTaskPlanner.parseFastCompoundPlan("open Chrome and search weather and mute my PC")
        assertNotNull(plan)
        assertEquals(2, plan!!.subtasks.size)
        assertEquals(TaskLane.SCREEN_AGENT, plan.subtasks[0].lane)
        assertEquals("Chrome", plan.subtasks[0].targetApp)
        assertEquals("weather", plan.subtasks[0].searchQuery)
        assertEquals(TaskLane.PC_HUB, plan.subtasks[1].lane)
    }

    @Test
    fun planner_parsesSearchOnAppPattern() {
        val plan = AgenticTaskPlanner.parseFastCompoundPlan("search Kotlin coroutines on YouTube")
        assertNotNull(plan)
        assertEquals(1, plan!!.subtasks.size)
        assertEquals(TaskLane.SCREEN_AGENT, plan.subtasks[0].lane)
        assertEquals("YouTube", plan.subtasks[0].targetApp)
        assertEquals("Kotlin coroutines", plan.subtasks[0].searchQuery)
    }

    @Test
    fun planner_parsesValidStructuredJson() {
        val json = """
            {
              "acknowledgment": "Opening YouTube and muting PC.",
              "reasoning": "User requested both phone search and PC mute.",
              "subtasks": [
                {"title": "YouTube search", "instruction": "Open YouTube and search news", "lane": "SCREEN_AGENT", "targetApp": "YouTube", "searchQuery": "news"},
                {"title": "Mute PC", "instruction": "mute my PC", "lane": "PC_HUB"}
              ]
            }
        """.trimIndent()
        val parsed = AgenticTaskPlanner.parsePlannerJson(json)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.subtasks.size)
        assertEquals(TaskLane.SCREEN_AGENT, parsed.subtasks[0].lane)
        assertEquals(TaskLane.PC_HUB, parsed.subtasks[1].lane)
    }

    @Test
    fun orchestrator_runsParallelLanesAndSerializesScreenQueueWithCursorPin() = runTest(UnconfinedTestDispatcher()) {
        val pinEvents = mutableListOf<Boolean>()
        val executionOrder = mutableListOf<String>()
        val screen1Gate = CompletableDeferred<Unit>()
        val screen2Gate = CompletableDeferred<Unit>()
        val pcGate = CompletableDeferred<Unit>()

        val orchestrator = MultitaskOrchestrator(
            scope = backgroundScope,
            onCursorPinChanged = { pinned, _ -> pinEvents += pinned },
        )

        val s1 = orchestrator.enqueueTask("YouTube search", "open YouTube and search A", TaskLane.SCREEN_AGENT) {
            executionOrder += "s1_start"
            screen1Gate.await()
            executionOrder += "s1_end"
            MultitaskOrchestrator.TaskExecutionResult(true, "Done 1")
        }
        val s2 = orchestrator.enqueueTask("Chrome search", "open Chrome and search B", TaskLane.SCREEN_AGENT) {
            executionOrder += "s2_start"
            screen2Gate.await()
            executionOrder += "s2_end"
            MultitaskOrchestrator.TaskExecutionResult(true, "Done 2")
        }
        val pcTask = orchestrator.enqueueTask("Mute PC", "mute my PC", TaskLane.PC_HUB) {
            executionOrder += "pc_start"
            pcGate.await()
            executionOrder += "pc_end"
            MultitaskOrchestrator.TaskExecutionResult(true, "Muted")
        }

        advanceUntilIdle()
        // s1 and pcTask run in parallel while s2 waits in FIFO queue
        assertTrue(executionOrder.contains("s1_start"))
        assertTrue(executionOrder.contains("pc_start"))
        assertFalse(executionOrder.contains("s2_start"))
        assertTrue(orchestrator.snapshot.value.isCursorPinned)
        assertEquals(1, orchestrator.snapshot.value.queuedTasks.size)
        assertEquals(s2, orchestrator.snapshot.value.queuedTasks.first().id)

        // Finish PC task while s1 is still active -> cursor remains pinned
        pcGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(orchestrator.snapshot.value.isCursorPinned)

        // Finish s1 -> s2 starts automatically
        screen1Gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(executionOrder.contains("s2_start"))
        assertTrue(orchestrator.snapshot.value.isCursorPinned)

        // Finish s2 -> cursor unpins cleanly
        screen2Gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(orchestrator.snapshot.value.isCursorPinned)
        assertEquals(0, orchestrator.snapshot.value.totalPendingOrRunning)
        assertTrue(pinEvents.first())
        assertFalse(pinEvents.last())
        assertTrue(orchestrator.snapshot.value.recentCompleted.any { it.id == s1 && it.status == TaskItemStatus.COMPLETED })
        assertTrue(orchestrator.snapshot.value.recentCompleted.any { it.id == pcTask && it.status == TaskItemStatus.COMPLETED })
    }

    @Test
    fun orchestrator_cancelQueuedTaskAndPromoteWorks() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val orchestrator = MultitaskOrchestrator(scope = backgroundScope)

        orchestrator.enqueueTask("First", "first", TaskLane.SCREEN_AGENT) {
            gate.await()
            MultitaskOrchestrator.TaskExecutionResult(true, "ok")
        }
        val second = orchestrator.enqueueTask("Second", "second", TaskLane.SCREEN_AGENT) {
            MultitaskOrchestrator.TaskExecutionResult(true, "ok")
        }
        val third = orchestrator.enqueueTask("Third", "third", TaskLane.SCREEN_AGENT) {
            MultitaskOrchestrator.TaskExecutionResult(true, "ok")
        }
        advanceUntilIdle()

        orchestrator.promoteQueuedTask(third)
        assertEquals(third, orchestrator.snapshot.value.queuedTasks.first().id)

        orchestrator.cancelTask(second)
        assertEquals(1, orchestrator.snapshot.value.queuedTasks.size)
        assertEquals(TaskItemStatus.CANCELLED, orchestrator.snapshot.value.recentCompleted.first().status)

        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun liveVoiceRecoveryPolicy_handlesErrorsWatchdogAndBargeIn() {
        assertTrue(LiveVoiceRecoveryPolicy.isTransientRecoverableError(SpeechRecognizer.ERROR_NETWORK))
        assertTrue(LiveVoiceRecoveryPolicy.isTransientRecoverableError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertTrue(LiveVoiceRecoveryPolicy.isTransientRecoverableError(SpeechRecognizer.ERROR_NO_MATCH))
        assertFalse(LiveVoiceRecoveryPolicy.isTransientRecoverableError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertTrue(LiveVoiceRecoveryPolicy.isHardUnavailableError(SpeechRecognizer.ERROR_AUDIO))

        assertTrue(
            LiveVoiceRecoveryPolicy.computeRestartDelayMs(SpeechRecognizer.ERROR_NETWORK, 3) >
                LiveVoiceRecoveryPolicy.computeRestartDelayMs(SpeechRecognizer.ERROR_NETWORK, 1),
        )
        assertEquals(90L, LiveVoiceRecoveryPolicy.computeRestartDelayMs(SpeechRecognizer.ERROR_NO_MATCH, 2))

        assertTrue(
            LiveVoiceRecoveryPolicy.shouldWatchdogRearm(
                liveActive = true,
                micAllowed = true,
                simulating = false,
                micMuted = false,
                paused = false,
                thinkingNow = false,
                speakingNow = false,
                isRecognizerActive = false,
                msSinceLastActivity = 4_000L,
            ),
        )
        assertFalse(
            LiveVoiceRecoveryPolicy.shouldWatchdogRearm(
                liveActive = true,
                micAllowed = true,
                simulating = false,
                micMuted = true,
                paused = false,
                thinkingNow = false,
                speakingNow = false,
                isRecognizerActive = false,
                msSinceLastActivity = 9_000L,
            ),
        )
        assertTrue(
            LiveVoiceRecoveryPolicy.shouldForceClearStuckTurnFlags(
                thinkingNow = false,
                speakingNow = true,
                msSinceTurnStarted = 12_000L,
                msSinceTtsPulse = 12_000L,
            ),
        )
        assertTrue(LiveVoiceRecoveryPolicy.isBargeInStopPhrase("Stop"))
        assertTrue(LiveVoiceRecoveryPolicy.isBargeInStopPhrase("Wait!"))
        assertTrue(LiveVoiceRecoveryPolicy.isBargeInStopPhrase("vyom stop"))
        assertFalse(LiveVoiceRecoveryPolicy.isBargeInStopPhrase("open YouTube and search stop motion"))
    }

    @Test
    fun agentCursorController_pinnedCursorSurvivesHideReticleOnly() {
        AgentCursorController.setAgentCursorPinned(true, "SEARCHING")
        assertTrue(AgentCursorController.state.value.isPinnedByAgent)
        assertTrue(AgentCursorController.state.value.isReticleVisible)

        AgentCursorController.hideReticleOnly()
        assertTrue(AgentCursorController.state.value.isReticleVisible)

        AgentCursorController.setAgentCursorPinned(false)
        assertFalse(AgentCursorController.state.value.isPinnedByAgent)
    }
}
