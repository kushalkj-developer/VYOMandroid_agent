package com.example.agent

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AgentStepTimingBreakdown(
    val stepNumber: Int,
    val actionLabel: String,
    val observeMs: Long,
    val planMs: Long,
    val actMs: Long,
    val settleMs: Long,
    val visionUsed: Boolean,
    val recipeHit: Boolean,
) {
    val totalMs: Long
        get() = observeMs + planMs + actMs + settleMs
}

data class AgentLastMissionDiagnostics(
    val goal: String,
    val status: AgentMissionStatus,
    val activePackage: String = "",
    val durationMs: Long = 0L,
    val stepCount: Int = 0,
    val domSteps: Int = 0,
    val visionSteps: Int = 0,
    val recipeSteps: Int = 0,
    val stuckCount: Int = 0,
    val retryCount: Int = 0,
    val avgObserveMs: Long = 0L,
    val avgPlanMs: Long = 0L,
    val avgActMs: Long = 0L,
    val avgSettleMs: Long = 0L,
    val recipeUsed: Boolean = false,
    val verificationNote: String = "",
    val stepBreakdown: List<AgentStepTimingBreakdown> = emptyList(),
)

data class AgentDiagnosticsSnapshot(
    val totalMissions: Int = 0,
    val succeededMissions: Int = 0,
    val failedMissions: Int = 0,
    val abortedMissions: Int = 0,
    val recipeMatchedMissions: Int = 0,
    val totalSteps: Int = 0,
    val domSteps: Int = 0,
    val visionSteps: Int = 0,
    val recipeHitSteps: Int = 0,
    val stuckCount: Int = 0,
    val retryCount: Int = 0,
    val totalObserveMs: Long = 0L,
    val totalPlanMs: Long = 0L,
    val plannedStepSamples: Int = 0,
    val totalActMs: Long = 0L,
    val totalSettleMs: Long = 0L,
    val totalMissionDurationMs: Long = 0L,
    val cachedRecipeCount: Int = 0,
    val lastFailureGoal: String = "",
    val lastFailureCause: String = "",
    val lastFailurePackage: String = "",
    val lastFailureTimestampMs: Long = 0L,
    val lastMission: AgentLastMissionDiagnostics? = null,
) {
    val successRatePercent: Int
        get() = if (totalMissions <= 0) 0 else ((succeededMissions * 100) / totalMissions).coerceIn(0, 100)

    val recipeHitRatePercent: Int
        get() = if (totalMissions <= 0) 0 else ((recipeMatchedMissions * 100) / totalMissions).coerceIn(0, 100)

    val domPercent: Int
        get() {
            val total = domSteps + visionSteps
            return if (total <= 0) 0 else ((domSteps * 100) / total).coerceIn(0, 100)
        }

    val visionPercent: Int
        get() {
            val total = domSteps + visionSteps
            return if (total <= 0) 0 else (100 - domPercent).coerceIn(0, 100)
        }

    val domVisionRatioLabel: String
        get() = if (domSteps + visionSteps <= 0) "--" else "${domPercent}% DOM · ${visionPercent}% VIS"

    val avgObserveMs: Long
        get() = if (totalSteps <= 0) 0L else totalObserveMs / totalSteps

    val avgPlanMs: Long
        get() = if (plannedStepSamples <= 0) 0L else totalPlanMs / plannedStepSamples

    val avgActMs: Long
        get() = if (totalSteps <= 0) 0L else totalActMs / totalSteps

    val avgSettleMs: Long
        get() = if (totalSteps <= 0) 0L else totalSettleMs / totalSteps

    val avgStepLatencyMs: Long
        get() = if (totalSteps <= 0) 0L else (totalObserveMs + totalPlanMs + totalActMs + totalSettleMs) / totalSteps

    val avgMissionDurationMs: Long
        get() = if (totalMissions <= 0) 0L else totalMissionDurationMs / totalMissions
}

interface AgentDiagnosticsStore {
    fun load(): AgentDiagnosticsSnapshot
    fun save(snapshot: AgentDiagnosticsSnapshot)
    fun clear()
}

class InMemoryAgentDiagnosticsStore : AgentDiagnosticsStore {
    private var snapshot = AgentDiagnosticsSnapshot()

    @Synchronized
    override fun load(): AgentDiagnosticsSnapshot = snapshot

    @Synchronized
    override fun save(snapshot: AgentDiagnosticsSnapshot) {
        this.snapshot = snapshot
    }

    @Synchronized
    override fun clear() {
        snapshot = AgentDiagnosticsSnapshot()
    }
}

class FileAgentDiagnosticsStore(context: Context) : AgentDiagnosticsStore {
    private val file = File(context.applicationContext.filesDir, FILE_NAME)

    @Synchronized
    override fun load(): AgentDiagnosticsSnapshot {
        return try {
            if (!file.exists()) return AgentDiagnosticsSnapshot()
            AgentDiagnosticsCodec.decode(file.readText())
        } catch (_: Exception) {
            AgentDiagnosticsSnapshot()
        }
    }

    @Synchronized
    override fun save(snapshot: AgentDiagnosticsSnapshot) {
        try {
            val raw = AgentDiagnosticsCodec.encode(snapshot)
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(raw)
            if (!tmp.renameTo(file)) {
                file.writeText(raw)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best-effort atomic persistence.
        }
    }

    @Synchronized
    override fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Already cleared.
        }
    }

    companion object {
        private const val FILE_NAME = "vyom_agent_diagnostics.json"
    }
}

internal object AgentDiagnosticsCodec {
    fun encode(snapshot: AgentDiagnosticsSnapshot): String {
        val obj = JSONObject().apply {
            put("totalMissions", snapshot.totalMissions)
            put("succeededMissions", snapshot.succeededMissions)
            put("failedMissions", snapshot.failedMissions)
            put("abortedMissions", snapshot.abortedMissions)
            put("recipeMatchedMissions", snapshot.recipeMatchedMissions)
            put("totalSteps", snapshot.totalSteps)
            put("domSteps", snapshot.domSteps)
            put("visionSteps", snapshot.visionSteps)
            put("recipeHitSteps", snapshot.recipeHitSteps)
            put("stuckCount", snapshot.stuckCount)
            put("retryCount", snapshot.retryCount)
            put("totalObserveMs", snapshot.totalObserveMs)
            put("totalPlanMs", snapshot.totalPlanMs)
            put("plannedStepSamples", snapshot.plannedStepSamples)
            put("totalActMs", snapshot.totalActMs)
            put("totalSettleMs", snapshot.totalSettleMs)
            put("totalMissionDurationMs", snapshot.totalMissionDurationMs)
            put("cachedRecipeCount", snapshot.cachedRecipeCount)
            put("lastFailureGoal", snapshot.lastFailureGoal)
            put("lastFailureCause", snapshot.lastFailureCause)
            put("lastFailurePackage", snapshot.lastFailurePackage)
            put("lastFailureTimestampMs", snapshot.lastFailureTimestampMs)
            snapshot.lastMission?.let { m ->
                put(
                    "lastMission",
                    JSONObject().apply {
                        put("goal", m.goal)
                        put("status", m.status.name)
                        put("activePackage", m.activePackage)
                        put("durationMs", m.durationMs)
                        put("stepCount", m.stepCount)
                        put("domSteps", m.domSteps)
                        put("visionSteps", m.visionSteps)
                        put("recipeSteps", m.recipeSteps)
                        put("stuckCount", m.stuckCount)
                        put("retryCount", m.retryCount)
                        put("avgObserveMs", m.avgObserveMs)
                        put("avgPlanMs", m.avgPlanMs)
                        put("avgActMs", m.avgActMs)
                        put("avgSettleMs", m.avgSettleMs)
                        put("recipeUsed", m.recipeUsed)
                        put("verificationNote", m.verificationNote)
                        val arr = JSONArray()
                        m.stepBreakdown.forEach { s ->
                            arr.put(
                                JSONObject().apply {
                                    put("stepNumber", s.stepNumber)
                                    put("actionLabel", s.actionLabel)
                                    put("observeMs", s.observeMs)
                                    put("planMs", s.planMs)
                                    put("actMs", s.actMs)
                                    put("settleMs", s.settleMs)
                                    put("visionUsed", s.visionUsed)
                                    put("recipeHit", s.recipeHit)
                                },
                            )
                        }
                        put("stepBreakdown", arr)
                    },
                )
            }
        }
        return obj.toString()
    }

    fun decode(raw: String?): AgentDiagnosticsSnapshot {
        if (raw.isNullOrBlank()) return AgentDiagnosticsSnapshot()
        return try {
            val obj = JSONObject(raw)
            val lastMissionObj = obj.optJSONObject("lastMission")
            val lastMission = lastMissionObj?.let { m ->
                val status = runCatching {
                    AgentMissionStatus.valueOf(m.optString("status", AgentMissionStatus.IDLE.name))
                }.getOrDefault(AgentMissionStatus.IDLE)
                val arr = m.optJSONArray("stepBreakdown")
                val breakdown = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val st = arr.optJSONObject(i) ?: continue
                            add(
                                AgentStepTimingBreakdown(
                                    stepNumber = st.optInt("stepNumber"),
                                    actionLabel = st.optString("actionLabel"),
                                    observeMs = st.optLong("observeMs"),
                                    planMs = st.optLong("planMs"),
                                    actMs = st.optLong("actMs"),
                                    settleMs = st.optLong("settleMs"),
                                    visionUsed = st.optBoolean("visionUsed", false),
                                    recipeHit = st.optBoolean("recipeHit", false),
                                ),
                            )
                        }
                    }
                }
                AgentLastMissionDiagnostics(
                    goal = m.optString("goal"),
                    status = status,
                    activePackage = m.optString("activePackage"),
                    durationMs = m.optLong("durationMs"),
                    stepCount = m.optInt("stepCount"),
                    domSteps = m.optInt("domSteps"),
                    visionSteps = m.optInt("visionSteps"),
                    recipeSteps = m.optInt("recipeSteps"),
                    stuckCount = m.optInt("stuckCount"),
                    retryCount = m.optInt("retryCount"),
                    avgObserveMs = m.optLong("avgObserveMs"),
                    avgPlanMs = m.optLong("avgPlanMs"),
                    avgActMs = m.optLong("avgActMs"),
                    avgSettleMs = m.optLong("avgSettleMs"),
                    recipeUsed = m.optBoolean("recipeUsed", false),
                    verificationNote = m.optString("verificationNote"),
                    stepBreakdown = breakdown,
                )
            }
            AgentDiagnosticsSnapshot(
                totalMissions = obj.optInt("totalMissions"),
                succeededMissions = obj.optInt("succeededMissions"),
                failedMissions = obj.optInt("failedMissions"),
                abortedMissions = obj.optInt("abortedMissions"),
                recipeMatchedMissions = obj.optInt("recipeMatchedMissions"),
                totalSteps = obj.optInt("totalSteps"),
                domSteps = obj.optInt("domSteps"),
                visionSteps = obj.optInt("visionSteps"),
                recipeHitSteps = obj.optInt("recipeHitSteps"),
                stuckCount = obj.optInt("stuckCount"),
                retryCount = obj.optInt("retryCount"),
                totalObserveMs = obj.optLong("totalObserveMs"),
                totalPlanMs = obj.optLong("totalPlanMs"),
                plannedStepSamples = obj.optInt("plannedStepSamples"),
                totalActMs = obj.optLong("totalActMs"),
                totalSettleMs = obj.optLong("totalSettleMs"),
                totalMissionDurationMs = obj.optLong("totalMissionDurationMs"),
                cachedRecipeCount = obj.optInt("cachedRecipeCount"),
                lastFailureGoal = obj.optString("lastFailureGoal"),
                lastFailureCause = obj.optString("lastFailureCause"),
                lastFailurePackage = obj.optString("lastFailurePackage"),
                lastFailureTimestampMs = obj.optLong("lastFailureTimestampMs"),
                lastMission = lastMission,
            )
        } catch (_: Exception) {
            AgentDiagnosticsSnapshot()
        }
    }
}

class AgentDiagnosticsTracker(
    private var store: AgentDiagnosticsStore = InMemoryAgentDiagnosticsStore(),
) {
    private val _state = MutableStateFlow(store.load())
    val state: StateFlow<AgentDiagnosticsSnapshot> = _state.asStateFlow()

    @Synchronized
    fun attachStore(newStore: AgentDiagnosticsStore) {
        store = newStore
        _state.value = newStore.load()
    }

    @Synchronized
    fun recordMission(
        mission: AgentMissionState,
        cachedRecipeCount: Int = AppRecipeMemory.shared.listRecipes().size,
    ): AgentDiagnosticsSnapshot {
        val actionSteps = mission.stepLog.filterNot { it.actionLabel == "DONE" }
        val stepCount = actionSteps.size
        val visionSteps = actionSteps.count { it.visionUsed }
        val domSteps = (stepCount - visionSteps).coerceAtLeast(0)
        val recipeSteps = actionSteps.count { it.recipeHit }
        val retryEvents = actionSteps.count { it.actionLabel in RETRY_LABELS }
        val stuckEvents = actionSteps.count {
            !it.screenChanged &&
                it.actionLabel != AgentActionType.WAIT.badgeLabel &&
                it.actionLabel !in RETRY_LABELS
        }
        val obsSum = actionSteps.sumOf { it.observeMs.coerceAtLeast(0L) }
        val planSteps = actionSteps.filter { it.planMs > 0L }
        val planSum = planSteps.sumOf { it.planMs }
        val actSum = actionSteps.sumOf { it.actMs.coerceAtLeast(0L) }
        val settleSum = actionSteps.sumOf { it.settleMs.coerceAtLeast(0L) }

        val prev = _state.value
        val isSuccess = mission.status == AgentMissionStatus.COMPLETED
        val isFailed = mission.status == AgentMissionStatus.FAILED
        val isAborted = mission.status == AgentMissionStatus.ABORTED

        val failureCause = if (isFailed || isAborted) {
            mission.lastError
                .ifBlank { mission.verificationNote }
                .ifBlank { mission.lastSummary }
                .ifBlank { "Mission ended with ${mission.status.label}." }
        } else {
            ""
        }

        val lastDiag = AgentLastMissionDiagnostics(
            goal = mission.goal,
            status = mission.status,
            activePackage = mission.activePackage,
            durationMs = mission.totalDurationMs,
            stepCount = stepCount,
            domSteps = domSteps,
            visionSteps = visionSteps,
            recipeSteps = recipeSteps,
            stuckCount = stuckEvents,
            retryCount = retryEvents,
            avgObserveMs = if (stepCount > 0) obsSum / stepCount else 0L,
            avgPlanMs = if (planSteps.isNotEmpty()) planSum / planSteps.size else 0L,
            avgActMs = if (stepCount > 0) actSum / stepCount else 0L,
            avgSettleMs = if (stepCount > 0) settleSum / stepCount else 0L,
            recipeUsed = mission.recipeUsed || recipeSteps > 0,
            verificationNote = mission.verificationNote,
            stepBreakdown = actionSteps.takeLast(8).map {
                AgentStepTimingBreakdown(
                    stepNumber = it.stepNumber,
                    actionLabel = it.actionLabel,
                    observeMs = it.observeMs,
                    planMs = it.planMs,
                    actMs = it.actMs,
                    settleMs = it.settleMs,
                    visionUsed = it.visionUsed,
                    recipeHit = it.recipeHit,
                )
            },
        )

        val updated = prev.copy(
            totalMissions = prev.totalMissions + 1,
            succeededMissions = prev.succeededMissions + if (isSuccess) 1 else 0,
            failedMissions = prev.failedMissions + if (isFailed) 1 else 0,
            abortedMissions = prev.abortedMissions + if (isAborted) 1 else 0,
            recipeMatchedMissions = prev.recipeMatchedMissions + if (mission.recipeUsed) 1 else 0,
            totalSteps = prev.totalSteps + stepCount,
            domSteps = prev.domSteps + domSteps,
            visionSteps = prev.visionSteps + visionSteps,
            recipeHitSteps = prev.recipeHitSteps + recipeSteps,
            stuckCount = prev.stuckCount + stuckEvents,
            retryCount = prev.retryCount + retryEvents,
            totalObserveMs = prev.totalObserveMs + obsSum,
            totalPlanMs = prev.totalPlanMs + planSum,
            plannedStepSamples = prev.plannedStepSamples + planSteps.size,
            totalActMs = prev.totalActMs + actSum,
            totalSettleMs = prev.totalSettleMs + settleSum,
            totalMissionDurationMs = prev.totalMissionDurationMs + mission.totalDurationMs,
            cachedRecipeCount = cachedRecipeCount,
            lastFailureGoal = if (failureCause.isNotEmpty()) mission.goal else prev.lastFailureGoal,
            lastFailureCause = if (failureCause.isNotEmpty()) failureCause else prev.lastFailureCause,
            lastFailurePackage = if (failureCause.isNotEmpty()) mission.activePackage else prev.lastFailurePackage,
            lastFailureTimestampMs = if (failureCause.isNotEmpty()) mission.finishedAtMs else prev.lastFailureTimestampMs,
            lastMission = lastDiag,
        )

        _state.value = updated
        store.save(updated)
        return updated
    }

    @Synchronized
    fun refreshRecipeCount(count: Int) {
        val prev = _state.value
        if (prev.cachedRecipeCount == count) return
        val updated = prev.copy(cachedRecipeCount = count)
        _state.value = updated
        store.save(updated)
    }

    @Synchronized
    fun clear(cachedRecipeCount: Int = AppRecipeMemory.shared.listRecipes().size) {
        store.clear()
        val blank = AgentDiagnosticsSnapshot(cachedRecipeCount = cachedRecipeCount)
        _state.value = blank
    }

    companion object {
        private val RETRY_LABELS = setOf("RETRY PLAN", "VERIFY REJECT", "RECIPE MISS")

        val shared: AgentDiagnosticsTracker by lazy { AgentDiagnosticsTracker(InMemoryAgentDiagnosticsStore()) }

        @Volatile
        private var diskInitialized = false

        fun init(context: Context) {
            if (diskInitialized) return
            synchronized(this) {
                if (diskInitialized) return
                shared.attachStore(FileAgentDiagnosticsStore(context.applicationContext))
                diskInitialized = true
            }
        }
    }
}
