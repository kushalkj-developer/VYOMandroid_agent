package com.example.system

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class BackgroundTaskStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class BackgroundTaskKind(val badgeLabel: String) {
    APP_MACRO("MACRO"),
    DOCUMENT_SUMMARY("DOC"),
    NOTIFICATION_DIGEST("DIGEST"),
    ROUTINE_CHAIN("ROUTINE"),
    WEBHOOK("WEBHOOK"),
    GENERAL("TASK"),
}

data class BackgroundTaskRecord(
    val id: String,
    val title: String,
    val kind: BackgroundTaskKind,
    val totalSteps: Int = 1,
    val completedSteps: Int = 0,
    val currentStepLabel: String = "Queued",
    val status: BackgroundTaskStatus = BackgroundTaskStatus.QUEUED,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val resultSummary: String = "",
    val isDismissed: Boolean = false,
) {
    val progressFraction: Float
        get() = if (totalSteps <= 0) {
            if (status == BackgroundTaskStatus.COMPLETED) 1f else 0f
        } else {
            (completedSteps.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
        }

    val isTerminal: Boolean
        get() = status == BackgroundTaskStatus.COMPLETED ||
            status == BackgroundTaskStatus.FAILED ||
            status == BackgroundTaskStatus.CANCELLED
}

class TaskExecutionContext internal constructor(
    private val taskId: String,
    private val orchestrator: BackgroundTaskOrchestrator,
) {
    suspend fun updateProgress(completedSteps: Int, stepLabel: String) {
        awaitIfPaused()
        orchestrator.updateTaskProgress(taskId, completedSteps, stepLabel)
    }

    suspend fun awaitIfPaused() {
        while (orchestrator.isPaused(taskId) && !isCancelled()) {
            delay(180L)
        }
        if (isCancelled()) {
            throw CancellationException("Task cancelled by user")
        }
    }

    fun isCancelled(): Boolean = orchestrator.isCancelled(taskId)
}

/**
 * Coordinates multi-step Z.I.O background jobs (app macros, document summaries,
 * notification digests, chained routines, webhooks) so they continue cleanly even if
 * Live Voice Mode ends, the user switches apps, or the screen locks.
 */
object BackgroundTaskOrchestrator {

    private const val MAX_RETAINED_TASKS = 25

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<BackgroundTaskRecord>>(emptyList())
    val tasks: StateFlow<List<BackgroundTaskRecord>> = _tasks.asStateFlow()

    private val _latestCompletionEvent = MutableStateFlow<BackgroundTaskRecord?>(null)
    val latestCompletionEvent: StateFlow<BackgroundTaskRecord?> = _latestCompletionEvent.asStateFlow()

    @Volatile
    private var lastAppContext: Context? = null

    fun launchTask(
        appContext: Context?,
        title: String,
        kind: BackgroundTaskKind,
        totalSteps: Int = 1,
        initialStepLabel: String = "Starting...",
        onCompleteCallback: ((BackgroundTaskRecord) -> Unit)? = null,
        block: suspend (TaskExecutionContext) -> String,
    ): String {
        if (appContext != null) {
            lastAppContext = appContext.applicationContext
        }
        val taskId = "bg_${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        val initialRecord = BackgroundTaskRecord(
            id = taskId,
            title = title.trim().ifEmpty { "Background Task" },
            kind = kind,
            totalSteps = totalSteps.coerceAtLeast(1),
            completedSteps = 0,
            currentStepLabel = initialStepLabel,
            status = BackgroundTaskStatus.RUNNING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        upsertRecord(initialRecord)
        if (appContext != null) {
            BackgroundTaskService.startOrUpdate(appContext, initialRecord.title)
            LiveUpdateNotificationManager.publishBackgroundTask(appContext, initialRecord)
        }

        val ctx = TaskExecutionContext(taskId, this)
        val job = scope.launch {
            try {
                val summary = block(ctx).trim().ifEmpty { "Completed." }
                if (!isActive || isCancelled(taskId)) {
                    val cancelled = markTerminal(taskId, BackgroundTaskStatus.CANCELLED, "Cancelled", summary)
                    if (cancelled != null && appContext != null) {
                        LiveUpdateNotificationManager.publishBackgroundTask(appContext, cancelled)
                    }
                } else {
                    val existing = _tasks.value.firstOrNull { it.id == taskId }
                    val finalSteps = existing?.totalSteps ?: totalSteps.coerceAtLeast(1)
                    val done = markTerminal(
                        taskId = taskId,
                        status = BackgroundTaskStatus.COMPLETED,
                        stepLabel = summary.take(80),
                        summary = summary,
                        completedSteps = finalSteps,
                    )
                    if (done != null) {
                        _latestCompletionEvent.value = done
                        if (appContext != null) {
                            BackgroundTaskService.postCompletionAlert(appContext, done)
                            LiveUpdateNotificationManager.publishBackgroundTask(appContext, done)
                        }
                        onCompleteCallback?.invoke(done)
                    }
                }
            } catch (_: CancellationException) {
                val cancelled = markTerminal(taskId, BackgroundTaskStatus.CANCELLED, "Cancelled", "Task cancelled")
                if (cancelled != null) {
                    if (appContext != null) {
                        LiveUpdateNotificationManager.publishBackgroundTask(appContext, cancelled)
                    }
                    onCompleteCallback?.invoke(cancelled)
                }
            } catch (e: Exception) {
                val msg = e.message?.take(120) ?: "Task failed"
                val failed = markTerminal(taskId, BackgroundTaskStatus.FAILED, "Failed: $msg", msg)
                if (failed != null) {
                    _latestCompletionEvent.value = failed
                    if (appContext != null) {
                        BackgroundTaskService.postCompletionAlert(appContext, failed)
                        LiveUpdateNotificationManager.publishBackgroundTask(appContext, failed)
                    }
                    onCompleteCallback?.invoke(failed)
                }
            } finally {
                jobs.remove(taskId)
            }
        }
        jobs[taskId] = job
        return taskId
    }

    /**
     * Records synchronous or external multi-step job status updates (e.g., Accessibility app macro
     * transitions) into the same Activity Manager feed.
     */
    fun upsertExternalProgress(
        taskId: String,
        title: String,
        kind: BackgroundTaskKind,
        completedSteps: Int,
        totalSteps: Int,
        stepLabel: String,
        status: BackgroundTaskStatus,
        summary: String = "",
    ) {
        val now = System.currentTimeMillis()
        var updatedSnapshot: BackgroundTaskRecord? = null
        _tasks.update { current ->
            val existing = current.firstOrNull { it.id == taskId }
            val updated = if (existing == null) {
                BackgroundTaskRecord(
                    id = taskId,
                    title = title,
                    kind = kind,
                    totalSteps = totalSteps.coerceAtLeast(1),
                    completedSteps = completedSteps.coerceIn(0, totalSteps.coerceAtLeast(1)),
                    currentStepLabel = stepLabel,
                    status = status,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                    resultSummary = summary,
                )
            } else {
                existing.copy(
                    title = title,
                    totalSteps = totalSteps.coerceAtLeast(1),
                    completedSteps = completedSteps.coerceIn(0, totalSteps.coerceAtLeast(1)),
                    currentStepLabel = stepLabel,
                    status = status,
                    updatedAtMillis = now,
                    resultSummary = summary.ifEmpty { existing.resultSummary },
                )
            }
            updatedSnapshot = updated
            (listOf(updated) + current.filterNot { it.id == taskId })
                .sortedByDescending { it.updatedAtMillis }
                .take(MAX_RETAINED_TASKS)
        }
        val ctx = lastAppContext
        val rec = updatedSnapshot
        if (ctx != null && rec != null) {
            LiveUpdateNotificationManager.publishBackgroundTask(ctx, rec)
        }
    }

    fun pauseTask(taskId: String) {
        updateStatus(taskId, BackgroundTaskStatus.PAUSED, "Paused")
    }

    fun resumeTask(taskId: String) {
        val target = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (target.status == BackgroundTaskStatus.PAUSED) {
            updateStatus(taskId, BackgroundTaskStatus.RUNNING, "Resuming...")
        }
    }

    fun cancelTask(taskId: String) {
        val cancelled = markTerminal(taskId, BackgroundTaskStatus.CANCELLED, "Cancelled", "Cancelled by user")
        jobs.remove(taskId)?.cancel()
        val ctx = lastAppContext
        if (ctx != null && cancelled != null) {
            LiveUpdateNotificationManager.publishBackgroundTask(ctx, cancelled)
        }
    }

    fun dismissTask(taskId: String) {
        _tasks.update { list ->
            list.map { if (it.id == taskId) it.copy(isDismissed = true) else it }
        }
    }

    fun clearCompleted() {
        _tasks.update { list ->
            list.filterNot { it.isTerminal || it.isDismissed }
        }
    }

    fun clearAllForTest() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        _tasks.value = emptyList()
        _latestCompletionEvent.value = null
    }

    internal fun updateTaskProgress(taskId: String, completedSteps: Int, stepLabel: String) {
        val now = System.currentTimeMillis()
        var snapshot: BackgroundTaskRecord? = null
        _tasks.update { list ->
            list.map { rec ->
                if (rec.id != taskId || rec.isTerminal) rec
                else {
                    val next = rec.copy(
                        completedSteps = completedSteps.coerceIn(0, rec.totalSteps),
                        currentStepLabel = stepLabel,
                        updatedAtMillis = now,
                    )
                    snapshot = next
                    next
                }
            }
        }
        val ctx = lastAppContext
        val rec = snapshot
        if (ctx != null && rec != null) {
            LiveUpdateNotificationManager.publishBackgroundTask(ctx, rec)
        }
    }

    internal fun isPaused(taskId: String): Boolean {
        return _tasks.value.firstOrNull { it.id == taskId }?.status == BackgroundTaskStatus.PAUSED
    }

    internal fun isCancelled(taskId: String): Boolean {
        val status = _tasks.value.firstOrNull { it.id == taskId }?.status
        return status == BackgroundTaskStatus.CANCELLED
    }

    private fun updateStatus(taskId: String, newStatus: BackgroundTaskStatus, stepLabel: String) {
        val now = System.currentTimeMillis()
        _tasks.update { list ->
            list.map { rec ->
                if (rec.id != taskId || rec.isTerminal) rec
                else rec.copy(status = newStatus, currentStepLabel = stepLabel, updatedAtMillis = now)
            }
        }
    }

    private fun markTerminal(
        taskId: String,
        status: BackgroundTaskStatus,
        stepLabel: String,
        summary: String,
        completedSteps: Int? = null,
    ): BackgroundTaskRecord? {
        var result: BackgroundTaskRecord? = null
        val now = System.currentTimeMillis()
        _tasks.update { list ->
            list.map { rec ->
                if (rec.id != taskId) rec
                else {
                    val updated = rec.copy(
                        status = status,
                        completedSteps = completedSteps ?: rec.completedSteps,
                        currentStepLabel = stepLabel,
                        resultSummary = summary,
                        updatedAtMillis = now,
                    )
                    result = updated
                    updated
                }
            }
        }
        return result
    }

    private fun upsertRecord(record: BackgroundTaskRecord) {
        _tasks.update { current ->
            (listOf(record) + current.filterNot { it.id == record.id })
                .sortedByDescending { it.updatedAtMillis }
                .take(MAX_RETAINED_TASKS)
        }
    }
}
