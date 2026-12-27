package com.example.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Coordinates parallel execution across SYSTEM, AI, and PC_HUB lanes while
 * strictly serializing SCREEN_AGENT missions inside a live FIFO queue so multiple
 * background cursor tasks never collide.
 */
class MultitaskOrchestrator(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val onCursorPinChanged: (pinned: Boolean, badge: String) -> Unit = { _, _ -> },
    private val maxRecentCompleted: Int = 6,
) {
    data class TaskExecutionResult(
        val ok: Boolean,
        val summary: String,
    )

    private val _snapshot = MutableStateFlow(MultitaskQueueSnapshot())
    val snapshot: StateFlow<MultitaskQueueSnapshot> = _snapshot.asStateFlow()

    private val runningJobs = mutableMapOf<String, Job>()
    private val pendingScreenRunners = mutableMapOf<String, suspend (onStep: (step: Int, maxSteps: Int, badge: String, thought: String) -> Unit) -> TaskExecutionResult>()
    private var screenQueueJob: Job? = null

    fun enqueueTask(
        title: String,
        originalUtterance: String,
        lane: TaskLane,
        maxSteps: Int = if (lane == TaskLane.SCREEN_AGENT) 8 else 1,
        runner: suspend (onStep: (step: Int, maxSteps: Int, badge: String, thought: String) -> Unit) -> TaskExecutionResult,
    ): String {
        val taskId = "task_${UUID.randomUUID().toString().take(8)}"
        val item = AgentTaskItem(
            id = taskId,
            title = title.trim().ifBlank { lane.badgeLabel },
            originalUtterance = originalUtterance,
            lane = lane,
            status = TaskItemStatus.QUEUED,
            stepLabel = if (lane == TaskLane.SCREEN_AGENT) "Queued for cursor" else "Starting…",
            maxSteps = maxSteps.coerceAtLeast(1),
        )

        if (lane == TaskLane.SCREEN_AGENT) {
            pendingScreenRunners[taskId] = runner
            _snapshot.update { cur ->
                cur.copy(queuedTasks = cur.queuedTasks + item)
            }
            ensureScreenQueueConsumer()
        } else {
            _snapshot.update { cur ->
                cur.copy(activeTasks = cur.activeTasks + item.copy(status = TaskItemStatus.RUNNING, startedAtMs = System.currentTimeMillis()))
            }
            launchParallelTask(taskId, runner)
        }
        return taskId
    }

    fun updateTaskProgress(
        taskId: String,
        step: Int,
        maxSteps: Int,
        badge: String,
        thought: String = "",
        status: TaskItemStatus = TaskItemStatus.RUNNING,
    ) {
        _snapshot.update { cur ->
            val updated = cur.activeTasks.map { item ->
                if (item.id == taskId) {
                    item.copy(
                        currentStep = step.coerceAtLeast(0),
                        maxSteps = maxSteps.coerceAtLeast(1),
                        stepLabel = badge.ifBlank { item.stepLabel },
                        thoughtSummary = thought.ifBlank { item.thoughtSummary },
                        status = status,
                    )
                } else {
                    item
                }
            }
            val screenBadge = updated.firstOrNull { it.lane == TaskLane.SCREEN_AGENT }?.stepLabel.orEmpty()
            cur.copy(activeTasks = updated, activeScreenBadge = screenBadge)
        }
    }

    fun promoteQueuedTask(taskId: String) {
        _snapshot.update { cur ->
            val target = cur.queuedTasks.firstOrNull { it.id == taskId } ?: return@update cur
            cur.copy(queuedTasks = listOf(target) + cur.queuedTasks.filterNot { it.id == taskId })
        }
    }

    fun cancelTask(taskId: String) {
        val removedFromQueue = _snapshot.value.queuedTasks.firstOrNull { it.id == taskId }
        if (removedFromQueue != null) {
            pendingScreenRunners.remove(taskId)
            val cancelled = removedFromQueue.copy(
                status = TaskItemStatus.CANCELLED,
                stepLabel = "Cancelled",
                resultSummary = "Cancelled before starting.",
                finishedAtMs = System.currentTimeMillis(),
            )
            _snapshot.update { cur ->
                cur.copy(
                    queuedTasks = cur.queuedTasks.filterNot { it.id == taskId },
                    recentCompleted = (listOf(cancelled) + cur.recentCompleted).take(maxRecentCompleted),
                )
            }
            return
        }

        val active = _snapshot.value.activeTasks.firstOrNull { it.id == taskId }
        if (active != null) {
            runningJobs.remove(taskId)?.cancel()
            if (active.lane == TaskLane.SCREEN_AGENT) {
                UniversalVisionAgentEngine.requestCancel()
            }
            finishTask(
                taskId = taskId,
                status = TaskItemStatus.CANCELLED,
                summary = "Cancelled by user.",
            )
            syncCursorPinState()
        }
    }

    fun cancelScreenTasks() {
        val activeScreenIds = _snapshot.value.activeTasks
            .filter { it.lane == TaskLane.SCREEN_AGENT }
            .map { it.id }
        val queuedScreenIds = _snapshot.value.queuedTasks
            .filter { it.lane == TaskLane.SCREEN_AGENT }
            .map { it.id }
        (queuedScreenIds + activeScreenIds).forEach { cancelTask(it) }
    }

    fun cancelAll() {
        val allIds = (_snapshot.value.queuedTasks + _snapshot.value.activeTasks).map { it.id }
        allIds.forEach { cancelTask(it) }
    }

    fun clearCompleted() {
        _snapshot.update { it.copy(recentCompleted = emptyList()) }
    }

    fun hasActiveScreenTask(): Boolean =
        _snapshot.value.activeTasks.any { it.lane == TaskLane.SCREEN_AGENT && it.isActive }

    fun hasQueuedScreenTask(): Boolean =
        _snapshot.value.queuedTasks.any { it.lane == TaskLane.SCREEN_AGENT && it.status == TaskItemStatus.QUEUED }

    fun activeTaskTitles(): List<String> =
        (_snapshot.value.activeTasks + _snapshot.value.queuedTasks).map { "${it.lane.badgeLabel}: ${it.title}" }

    private fun launchParallelTask(
        taskId: String,
        runner: suspend (onStep: (step: Int, maxSteps: Int, badge: String, thought: String) -> Unit) -> TaskExecutionResult,
    ) {
        val job = scope.launch {
            try {
                val res = runner { step, maxSteps, badge, thought ->
                    updateTaskProgress(taskId, step, maxSteps, badge, thought)
                }
                finishTask(
                    taskId = taskId,
                    status = if (res.ok) TaskItemStatus.COMPLETED else TaskItemStatus.FAILED,
                    summary = res.summary,
                )
            } catch (ce: CancellationException) {
                finishTask(taskId, TaskItemStatus.CANCELLED, "Cancelled.")
                throw ce
            } catch (e: Exception) {
                finishTask(taskId, TaskItemStatus.FAILED, e.localizedMessage ?: "Task error.")
            } finally {
                runningJobs.remove(taskId)
            }
        }
        runningJobs[taskId] = job
    }

    private fun ensureScreenQueueConsumer() {
        if (screenQueueJob?.isActive == true) return
        screenQueueJob = scope.launch {
            while (true) {
                val next = _snapshot.value.queuedTasks.firstOrNull { it.lane == TaskLane.SCREEN_AGENT } ?: break
                val runner = pendingScreenRunners.remove(next.id) ?: run {
                    _snapshot.update { cur -> cur.copy(queuedTasks = cur.queuedTasks.filterNot { it.id == next.id }) }
                    continue
                }

                val started = next.copy(
                    status = TaskItemStatus.RUNNING,
                    stepLabel = "Cursor active",
                    startedAtMs = System.currentTimeMillis(),
                )
                _snapshot.update { cur ->
                    cur.copy(
                        queuedTasks = cur.queuedTasks.filterNot { it.id == next.id },
                        activeTasks = cur.activeTasks + started,
                        isCursorPinned = true,
                        activeScreenBadge = next.title.uppercase().take(20),
                    )
                }
                onCursorPinChanged(true, next.title.uppercase().take(20))

                val taskJob = scope.launch {
                    try {
                        val res = runner { step, maxSteps, badge, thought ->
                            updateTaskProgress(next.id, step, maxSteps, badge, thought)
                            onCursorPinChanged(true, badge)
                        }
                        finishTask(
                            taskId = next.id,
                            status = if (res.ok) TaskItemStatus.COMPLETED else TaskItemStatus.FAILED,
                            summary = res.summary,
                        )
                    } catch (ce: CancellationException) {
                        finishTask(next.id, TaskItemStatus.CANCELLED, "Cancelled.")
                        throw ce
                    } catch (e: Exception) {
                        finishTask(next.id, TaskItemStatus.FAILED, e.localizedMessage ?: "Cursor agent failed.")
                    } finally {
                        runningJobs.remove(next.id)
                    }
                }
                runningJobs[next.id] = taskJob
                taskJob.join()
            }
            syncCursorPinState()
        }
    }

    private fun finishTask(
        taskId: String,
        status: TaskItemStatus,
        summary: String,
    ) {
        _snapshot.update { cur ->
            val target = cur.activeTasks.firstOrNull { it.id == taskId } ?: return@update cur
            val done = target.copy(
                status = status,
                stepLabel = when (status) {
                    TaskItemStatus.COMPLETED -> "Done"
                    TaskItemStatus.FAILED -> "Failed"
                    TaskItemStatus.CANCELLED -> "Cancelled"
                    else -> target.stepLabel
                },
                resultSummary = if (status == TaskItemStatus.COMPLETED) summary else target.resultSummary,
                errorMessage = if (status == TaskItemStatus.FAILED) summary else target.errorMessage,
                finishedAtMs = System.currentTimeMillis(),
            )
            val remainingActive = cur.activeTasks.filterNot { it.id == taskId }
            val stillRunningScreen = remainingActive.any { it.lane == TaskLane.SCREEN_AGENT }
            val hasMoreQueuedScreen = cur.queuedTasks.any { it.lane == TaskLane.SCREEN_AGENT }
            val keepPinned = stillRunningScreen || hasMoreQueuedScreen
            cur.copy(
                activeTasks = remainingActive,
                recentCompleted = (listOf(done) + cur.recentCompleted).take(maxRecentCompleted),
                isCursorPinned = keepPinned,
                activeScreenBadge = if (keepPinned) cur.activeScreenBadge else "",
            )
        }
    }

    private fun syncCursorPinState() {
        val screenActive = _snapshot.value.activeTasks.firstOrNull { it.lane == TaskLane.SCREEN_AGENT }
        if (screenActive != null) {
            onCursorPinChanged(true, screenActive.stepLabel)
        } else {
            _snapshot.update { it.copy(isCursorPinned = false, activeScreenBadge = "") }
            onCursorPinChanged(false, "")
        }
    }
}
