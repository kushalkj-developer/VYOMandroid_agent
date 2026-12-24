package com.example.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID

/**
 * Config & callbacks injected into UniversalVisionAgentEngine so the closed-loop
 * state machine runs identically on Android hardware and inside fast JVM unit tests.
 */
data class AgentRunConfig(
    val enabled: Boolean = true,
    val maxSteps: Int = 8,
    val confirmHighRisk: Boolean = true,
    val blockedPackages: Set<String> = emptySet(),
    val stepDelayMs: Long = 550L,
    val pcAvailable: Boolean = false,
)

interface AgentEnvironmentAdapter {
    suspend fun observe(): AgentObservationSnapshot
    suspend fun executeAction(step: AgentPlannedStep, obs: AgentObservationSnapshot): AgentActionExecResult
    suspend fun planNextStep(prompt: String, obs: AgentObservationSnapshot): String
    suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult
    fun isAbortRequested(): Boolean
    fun resetAbort()
    fun onCursorStatus(badge: String, isAlert: Boolean = false) {}
    fun onCursorPinChanged(pinned: Boolean, badge: String = "") {}
    fun onSpeakProgress(message: String) {}
}

/**
 * Singleton coordinator holding live Universal Vision Agent mission state shared across
 * VoiceEngineViewModel, JarvisHomeScreen, Settings, and PC VYOM Hub handoffs.
 */
object UniversalVisionAgentEngine {

    private val _state = MutableStateFlow(AgentMissionState())
    val state: StateFlow<AgentMissionState> = _state.asStateFlow()

    @Volatile
    private var pendingConfirmationDeferred: CompletableDeferred<Boolean>? = null

    @Volatile
    private var pendingUserQuestionDeferred: CompletableDeferred<String?>? = null

    @Volatile
    private var localCancelRequested: Boolean = false

    fun resolveConfirmation(approved: Boolean) {
        pendingConfirmationDeferred?.complete(approved)
        pendingConfirmationDeferred = null
    }

    fun resolveUserQuestion(answer: String?) {
        pendingUserQuestionDeferred?.complete(answer?.trim()?.takeIf { it.isNotEmpty() })
        pendingUserQuestionDeferred = null
    }

    fun requestCancel() {
        localCancelRequested = true
        pendingConfirmationDeferred?.complete(false)
        pendingConfirmationDeferred = null
        pendingUserQuestionDeferred?.complete(null)
        pendingUserQuestionDeferred = null
    }

    fun clearCompletedState() {
        if (!_state.value.isRunning) {
            _state.value = AgentMissionState()
        }
    }

    /**
     * Runs a closed-loop autonomous mission:
     * Observe -> Safety Check -> Plan (LLM) -> Risk Gate -> Act (MK.II Cursor) -> Verify & Self-Recover.
     */
    suspend fun runMission(
        goal: String,
        config: AgentRunConfig,
        adapter: AgentEnvironmentAdapter,
        isPcInitiated: Boolean = false,
        awaitUserConfirmation: (suspend (prompt: String) -> Boolean)? = null,
        awaitUserAnswer: (suspend (question: String) -> String?)? = null,
    ): AgentMissionState {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) {
            val failed = AgentMissionState(
                status = AgentMissionStatus.FAILED,
                goal = goal,
                lastError = "Agent goal was empty.",
                finishedAtMs = System.currentTimeMillis(),
            )
            _state.value = failed
            return failed
        }
        if (!config.enabled) {
            val failed = AgentMissionState(
                status = AgentMissionStatus.FAILED,
                goal = cleanGoal,
                lastError = "Universal Vision Agent is disabled in Settings.",
                finishedAtMs = System.currentTimeMillis(),
            )
            _state.value = failed
            return failed
        }
        if (_state.value.isRunning) {
            return _state.value
        }

        val missionId = "agent_${UUID.randomUUID().toString().take(8)}"
        val maxSteps = config.maxSteps.coerceIn(1, 15)
        localCancelRequested = false
        adapter.resetAbort()

        val logs = mutableListOf<AgentStepLogEntry>()
        var stuckCount = 0
        var lastUiSignature = ""
        var lastStepFeedback = ""
        var invalidPlanCount = 0

        _state.value = AgentMissionState(
            status = AgentMissionStatus.OBSERVING,
            missionId = missionId,
            goal = cleanGoal,
            currentStep = 0,
            maxSteps = maxSteps,
            currentBadge = "OBSERVING",
            lastThought = "Starting autonomous mission…",
            isPcInitiated = isPcInitiated,
            startedAtMs = System.currentTimeMillis(),
        )
        adapter.onCursorPinChanged(true, "AGENT START")
        adapter.onCursorStatus("AGENT START")

        try {
        for (stepNumber in 1..maxSteps) {
            if (shouldAbort(adapter)) {
                return finishAborted(cleanGoal, missionId, stepNumber - 1, maxSteps, logs, isPcInitiated, adapter)
            }

            // 1. OBSERVE
            _state.update {
                it.copy(
                    status = AgentMissionStatus.OBSERVING,
                    currentStep = stepNumber,
                    currentBadge = "OBSERVE $stepNumber/$maxSteps",
                )
            }
            val obs = adapter.observe()
            if (AgentSafetyGuard.isPackageBlocked(obs.packageName, config.blockedPackages)) {
                val msg = "Blocked sensitive app (${obs.packageName}). Agent halted for your safety."
                adapter.onCursorStatus("BLOCKED APP", isAlert = true)
                adapter.onSpeakProgress(msg)
                return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, msg, logs, isPcInitiated)
            }

            // 2. PLAN
            _state.update {
                it.copy(
                    status = AgentMissionStatus.PLANNING,
                    activePackage = obs.packageName,
                    currentBadge = "PLANNING…",
                )
            }
            adapter.onCursorStatus("PLANNING $stepNumber/$maxSteps")

            val prompt = buildPlannerPrompt(
                goal = cleanGoal,
                stepNumber = stepNumber,
                maxSteps = maxSteps,
                obs = obs,
                history = logs,
                lastFeedback = lastStepFeedback,
                stuckCount = stuckCount,
                pcAvailable = config.pcAvailable,
            )

            val rawPlan = try {
                adapter.planNextStep(prompt, obs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Planner error: ${e.localizedMessage ?: "unknown error"}"
                return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, msg, logs, isPcInitiated)
            }

            if (shouldAbort(adapter)) {
                return finishAborted(cleanGoal, missionId, stepNumber, maxSteps, logs, isPcInitiated, adapter)
            }

            val planned = AgentSafetyGuard.parsePlannedStepJson(rawPlan)
            if (planned == null) {
                invalidPlanCount++
                lastStepFeedback = "Your last reply was not valid JSON. Reply strictly with one JSON action object."
                logs += AgentStepLogEntry(
                    stepNumber = stepNumber,
                    actionLabel = "RETRY PLAN",
                    targetSummary = "Invalid JSON from planner",
                    outcome = "Self-recovering ($invalidPlanCount/2)",
                    screenChanged = false,
                )
                if (invalidPlanCount >= 2) {
                    val msg = "Could not parse a valid action plan after retrying."
                    return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, msg, logs, isPcInitiated)
                }
                continue
            }
            invalidPlanCount = 0

            _state.update {
                it.copy(
                    lastThought = planned.reasoning.ifBlank { planned.messageToUser },
                    currentBadge = planned.badge,
                    stepLog = logs.toList(),
                )
            }

            // Terminal planner actions
            when (planned.action) {
                AgentActionType.DONE -> {
                    val summary = planned.messageToUser.ifBlank { "Mission completed." }
                    adapter.onCursorStatus("AGENT DONE")
                    adapter.onSpeakProgress(summary)
                    val done = AgentMissionState(
                        status = AgentMissionStatus.COMPLETED,
                        missionId = missionId,
                        goal = cleanGoal,
                        currentStep = stepNumber,
                        maxSteps = maxSteps,
                        currentBadge = "COMPLETE",
                        lastThought = planned.reasoning,
                        activePackage = obs.packageName,
                        stepLog = (logs + AgentStepLogEntry(
                            stepNumber = stepNumber,
                            actionLabel = "DONE",
                            targetSummary = "Goal reached",
                            outcome = summary,
                            screenChanged = false,
                        )).toList(),
                        lastSummary = summary,
                        isPcInitiated = isPcInitiated,
                        startedAtMs = _state.value.startedAtMs,
                        finishedAtMs = System.currentTimeMillis(),
                    )
                    _state.value = done
                    return done
                }

                AgentActionType.FAIL -> {
                    val err = planned.messageToUser.ifBlank { "Agent stopped because the goal could not be completed." }
                    adapter.onCursorStatus("AGENT FAILED", isAlert = true)
                    adapter.onSpeakProgress(err)
                    return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, err, logs, isPcInitiated)
                }

                AgentActionType.ASK_USER -> {
                    val question = planned.messageToUser.ifBlank { "I need your input to continue." }
                    adapter.onCursorStatus("INPUT?", isAlert = true)
                    adapter.onSpeakProgress(question)
                    _state.update {
                        it.copy(
                            status = AgentMissionStatus.AWAITING_USER_INPUT,
                            currentBadge = "INPUT NEEDED",
                            pendingUserQuestion = question,
                            lastThought = planned.reasoning.ifBlank { question },
                        )
                    }
                    val answer = if (awaitUserAnswer != null) {
                        awaitUserAnswer(question)
                    } else {
                        val deferred = CompletableDeferred<String?>()
                        pendingUserQuestionDeferred = deferred
                        deferred.await()
                    }?.trim()
                    pendingUserQuestionDeferred = null
                    _state.update { it.copy(pendingUserQuestion = null) }
                    if (answer.isNullOrEmpty() || shouldAbort(adapter)) {
                        val msg = "Mission stopped while waiting for input."
                        logs += AgentStepLogEntry(
                            stepNumber = stepNumber,
                            actionLabel = "ASK USER",
                            targetSummary = question.take(48),
                            outcome = msg,
                            screenChanged = false,
                        )
                        return finishAborted(cleanGoal, missionId, stepNumber, maxSteps, logs, isPcInitiated, adapter, reason = msg)
                    }
                    lastStepFeedback = "User answered \"$question\" with: \"$answer\"."
                    logs += AgentStepLogEntry(
                        stepNumber = stepNumber,
                        actionLabel = "ASK USER",
                        targetSummary = question.take(48),
                        outcome = "User replied: ${answer.take(64)}",
                        screenChanged = false,
                    )
                    _state.update { it.copy(stepLog = logs.toList()) }
                    continue
                }

                else -> Unit
            }

            // 3. SAFETY GATE (High-Risk Confirmation)
            val risk = AgentSafetyGuard.classifyRisk(planned)
            if (config.confirmHighRisk && risk == AgentRiskLevel.HIGH_RISK) {
                val promptMsg = AgentSafetyGuard.buildConfirmationPrompt(planned, obs.packageName)
                adapter.onCursorStatus("CONFIRM?", isAlert = true)
                adapter.onSpeakProgress(promptMsg)
                _state.update {
                    it.copy(
                        status = AgentMissionStatus.AWAITING_CONFIRMATION,
                        currentBadge = "CONFIRM?",
                        pendingConfirmationPrompt = promptMsg,
                        lastThought = planned.reasoning.ifBlank { promptMsg },
                    )
                }
                val approved = if (awaitUserConfirmation != null) {
                    awaitUserConfirmation(promptMsg)
                } else {
                    val deferred = CompletableDeferred<Boolean>()
                    pendingConfirmationDeferred = deferred
                    deferred.await()
                }
                pendingConfirmationDeferred = null
                _state.update { it.copy(pendingConfirmationPrompt = null) }
                if (!approved || shouldAbort(adapter)) {
                    val msg = "High-risk action cancelled by user."
                    logs += AgentStepLogEntry(
                        stepNumber = stepNumber,
                        actionLabel = planned.action.badgeLabel,
                        targetSummary = planned.targetLabel.ifBlank { planned.pcAction },
                        outcome = msg,
                        screenChanged = false,
                    )
                    return finishAborted(cleanGoal, missionId, stepNumber, maxSteps, logs, isPcInitiated, adapter, reason = msg)
                }
            }

            // 4. ACT
            val isPcAction = planned.action == AgentActionType.DELEGATE_PC
            _state.update {
                it.copy(
                    status = if (isPcAction) AgentMissionStatus.WAITING_PC else AgentMissionStatus.ACTING,
                    currentBadge = planned.badge,
                )
            }
            adapter.onCursorStatus(planned.badge)

            val execResult = if (isPcAction) {
                val pcRes = adapter.delegateToPc(planned.pcAction, planned.pcParamsJson)
                AgentActionExecResult(
                    success = pcRes.ok,
                    outcomeSummary = pcRes.summary.ifBlank { if (pcRes.ok) "PC action succeeded." else "PC action failed." },
                )
            } else {
                adapter.executeAction(planned, obs)
            }

            if (config.stepDelayMs > 0L) {
                delay(config.stepDelayMs)
            }
            if (shouldAbort(adapter)) {
                return finishAborted(cleanGoal, missionId, stepNumber, maxSteps, logs, isPcInitiated, adapter)
            }

            // 5. VERIFY & SELF-RECOVER
            _state.update {
                it.copy(
                    status = AgentMissionStatus.VERIFYING,
                    currentBadge = "VERIFYING…",
                )
            }
            val afterObs = adapter.observe()
            val screenChanged = isPcAction || afterObs.uiSignature != obs.uiSignature
            if (!screenChanged && planned.action != AgentActionType.WAIT) {
                stuckCount++
                lastStepFeedback = if (stuckCount >= 2) {
                    "STUCK ($stuckCount times): Previous action '${planned.action.wireName}' on '${planned.targetLabel}' did not change the screen. Try dismissing popups, pressing BACK, scrolling ${if (planned.direction == "DOWN") "UP" else "DOWN"}, or using tap_xy coordinates."
                } else {
                    "Action '${planned.action.wireName}' (${execResult.outcomeSummary}) did not change the screen. Retry with a different target or scroll to reveal it."
                }
            } else if (!execResult.success) {
                stuckCount++
                lastStepFeedback = "Action failed: ${execResult.outcomeSummary}. Choose an alternative approach."
            } else {
                stuckCount = 0
                lastStepFeedback = "Last action succeeded: ${execResult.outcomeSummary}"
            }
            lastUiSignature = afterObs.uiSignature

            logs += AgentStepLogEntry(
                stepNumber = stepNumber,
                actionLabel = planned.action.badgeLabel,
                targetSummary = planned.targetLabel.ifBlank { planned.appName.ifBlank { planned.pcAction.ifBlank { planned.direction } } }.take(40),
                outcome = execResult.outcomeSummary.take(90),
                screenChanged = screenChanged,
            )
            _state.update {
                it.copy(
                    activePackage = afterObs.packageName,
                    stepLog = logs.toList(),
                )
            }
        }

        val capMsg = "Reached max step limit ($maxSteps) before finishing \"$cleanGoal\"."
        adapter.onCursorStatus("STEP LIMIT", isAlert = true)
        adapter.onSpeakProgress(capMsg)
        return finishFailed(
            goal = cleanGoal,
            missionId = missionId,
            stepNumber = maxSteps,
            maxSteps = maxSteps,
            activePackage = _state.value.activePackage,
            error = capMsg,
            logs = logs,
            isPcInitiated = isPcInitiated,
        )
        } finally {
            adapter.onCursorPinChanged(false, "")
        }
    }

    private fun shouldAbort(adapter: AgentEnvironmentAdapter): Boolean =
        localCancelRequested || adapter.isAbortRequested()

    private fun finishAborted(
        goal: String,
        missionId: String,
        stepNumber: Int,
        maxSteps: Int,
        logs: List<AgentStepLogEntry>,
        isPcInitiated: Boolean,
        adapter: AgentEnvironmentAdapter,
        reason: String = "Agent mission aborted.",
    ): AgentMissionState {
        pendingConfirmationDeferred?.complete(false)
        pendingConfirmationDeferred = null
        pendingUserQuestionDeferred?.complete(null)
        pendingUserQuestionDeferred = null
        adapter.onCursorStatus("ABORTED", isAlert = true)
        val aborted = AgentMissionState(
            status = AgentMissionStatus.ABORTED,
            missionId = missionId,
            goal = goal,
            currentStep = stepNumber,
            maxSteps = maxSteps,
            currentBadge = "ABORTED",
            lastSummary = reason,
            stepLog = logs.toList(),
            isPcInitiated = isPcInitiated,
            startedAtMs = _state.value.startedAtMs,
            finishedAtMs = System.currentTimeMillis(),
        )
        _state.value = aborted
        return aborted
    }

    private fun finishFailed(
        goal: String,
        missionId: String,
        stepNumber: Int,
        maxSteps: Int,
        activePackage: String,
        error: String,
        logs: List<AgentStepLogEntry>,
        isPcInitiated: Boolean,
    ): AgentMissionState {
        pendingConfirmationDeferred?.complete(false)
        pendingConfirmationDeferred = null
        pendingUserQuestionDeferred?.complete(null)
        pendingUserQuestionDeferred = null
        val failed = AgentMissionState(
            status = AgentMissionStatus.FAILED,
            missionId = missionId,
            goal = goal,
            currentStep = stepNumber,
            maxSteps = maxSteps,
            currentBadge = "FAILED",
            activePackage = activePackage,
            lastError = error,
            lastSummary = error,
            stepLog = logs.toList(),
            isPcInitiated = isPcInitiated,
            startedAtMs = _state.value.startedAtMs,
            finishedAtMs = System.currentTimeMillis(),
        )
        _state.value = failed
        return failed
    }

    fun buildPlannerPrompt(
        goal: String,
        stepNumber: Int,
        maxSteps: Int,
        obs: AgentObservationSnapshot,
        history: List<AgentStepLogEntry>,
        lastFeedback: String,
        stuckCount: Int,
        pcAvailable: Boolean,
    ): String = buildString {
        appendLine("You are VYOM Universal Vision Agent controlling an Android phone autonomously.")
        appendLine("USER GOAL: $goal")
        appendLine("STEP: $stepNumber / $maxSteps")
        appendLine("ACTIVE APP PACKAGE: ${obs.packageName.ifBlank { "unknown" }}")
        appendLine("SCREEN SIZE: ${obs.screenWidth}x${obs.screenHeight} (screenshot_attached=${obs.hasScreenshot})")
        appendLine("PC VYOM HUB AVAILABLE: $pcAvailable")
        if (history.isNotEmpty()) {
            appendLine("RECENT STEPS:")
            history.takeLast(5).forEach { entry ->
                appendLine("  #${entry.stepNumber} ${entry.actionLabel} [${entry.targetSummary}] -> ${entry.outcome} (changed=${entry.screenChanged})")
            }
        }
        if (lastFeedback.isNotBlank()) {
            appendLine("FEEDBACK: $lastFeedback")
        }
        if (stuckCount >= 1) {
            appendLine("SELF-RECOVERY HINT: Screen did not change. Dismiss popups/ads, scroll to reveal the target, go BACK, or switch to tap_xy normalized coordinates (0..1000).")
        }
        appendLine("VISIBLE INTERACTIVE ELEMENTS (max 55):")
        obs.nodes.take(55).forEach { n ->
            if (n.isPassword) return@forEach
            val flags = buildString {
                if (n.editable) append("E")
                if (n.clickable) append("C")
                if (n.scrollable) append("S")
            }.ifBlank { "T" }
            val nx = if (obs.screenWidth > 0) (n.centerX * 1000 / obs.screenWidth).coerceIn(0, 1000) else 0
            val ny = if (obs.screenHeight > 0) (n.centerY * 1000 / obs.screenHeight).coerceIn(0, 1000) else 0
            appendLine("  [${n.id}] ($flags) \"${n.label.take(40)}\" @($nx,$ny)")
        }
        appendLine()
        appendLine("Respond with ONLY ONE raw JSON object (no markdown, no explanation):")
        appendLine("""{"action":"tap_node|tap_xy|double_tap_xy|long_press_xy|type_text|scroll|open_app|global_nav|wait|delegate_pc|ask_user|done|fail","node_id":"","target_label":"","x":500,"y":500,"text":"","append":false,"direction":"DOWN|UP|LEFT|RIGHT","nav_target":"HOME|BACK|RECENTS","app":"","wait_ms":700,"pc_action":"","pc_params":{},"risk":"low|high","badge":"SHORT TAG","reasoning":"why","message":"spoken summary"}""")
        appendLine("THINKING & VERIFICATION RULES:")
        appendLine("- First analyze what app/screen you are on vs. the USER GOAL, and choose the shortest reliable next step.")
        appendLine("- For app + search goals (e.g. YouTube/Chrome/Spotify): open_app -> tap the search icon/bar -> type_text with the exact query -> verify results actually appear before returning action=\"done\".")
        appendLine("- Never return action=\"done\" right after opening an app if the goal also asks to search, play, compare, read, or check something inside it.")
        appendLine("- Provide a helpful, grounded 'message' summarizing what you actually found or completed on screen when returning done.")
        appendLine("- Mark payments, purchases, transfers, deletes, sends, and uninstalls as risk=\"high\". Never enter passwords/OTPs. Use delegate_pc only if PC VYOM Hub is available and the goal needs Windows/PC.")
    }
}
