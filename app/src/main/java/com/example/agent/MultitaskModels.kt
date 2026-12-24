package com.example.agent

/**
 * Execution lanes for VYOM's multitasking orchestrator.
 * - SYSTEM, AI, and PC_HUB run concurrently in parallel.
 * - SCREEN_AGENT is serialized via a FIFO queue so only one mission controls the cursor at a time.
 */
enum class TaskLane(val badgeLabel: String) {
    SYSTEM("SYSTEM"),
    AI("AI"),
    PC_HUB("PC"),
    SCREEN_AGENT("CURSOR"),
}

enum class TaskItemStatus {
    QUEUED,
    RUNNING,
    AWAITING_CONFIRM,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class AgentTaskItem(
    val id: String,
    val title: String,
    val originalUtterance: String,
    val lane: TaskLane,
    val status: TaskItemStatus = TaskItemStatus.QUEUED,
    val stepLabel: String = "Queued",
    val currentStep: Int = 0,
    val maxSteps: Int = 1,
    val thoughtSummary: String = "",
    val resultSummary: String = "",
    val errorMessage: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L,
) {
    val isActive: Boolean
        get() = status == TaskItemStatus.RUNNING || status == TaskItemStatus.AWAITING_CONFIRM

    val isQueued: Boolean
        get() = status == TaskItemStatus.QUEUED

    val isTerminal: Boolean
        get() = status == TaskItemStatus.COMPLETED ||
            status == TaskItemStatus.FAILED ||
            status == TaskItemStatus.CANCELLED
}

data class PlannedSubtask(
    val title: String,
    val instruction: String,
    val lane: TaskLane,
    val targetApp: String = "",
    val searchQuery: String = "",
    val needsDeepAgent: Boolean = false,
)

data class AgenticTaskPlan(
    val acknowledgment: String,
    val reasoning: String,
    val subtasks: List<PlannedSubtask>,
    val usedCloudPlanner: Boolean = false,
)

data class MultitaskQueueSnapshot(
    val activeTasks: List<AgentTaskItem> = emptyList(),
    val queuedTasks: List<AgentTaskItem> = emptyList(),
    val recentCompleted: List<AgentTaskItem> = emptyList(),
    val isCursorPinned: Boolean = false,
    val activeScreenBadge: String = "",
) {
    val totalPendingOrRunning: Int
        get() = activeTasks.size + queuedTasks.size

    val hasAnyContent: Boolean
        get() = activeTasks.isNotEmpty() || queuedTasks.isNotEmpty() || recentCompleted.isNotEmpty()
}
