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
    val stepDelayMs: Long = 360L,
    val dynamicSettle: Boolean = true,
    val settlePollMs: Long = 60L,
    val maxOpenAppWaitMs: Long = 2_800L,
    val fastLaunchTargetApp: String? = null,
    val verifyGoal: String = "",
    val pcAvailable: Boolean = false,
    val useRecipeMemory: Boolean = true,
    val recipeMemory: AppRecipeMemory? = AppRecipeMemory.shared,
)

interface AgentEnvironmentAdapter {
    suspend fun observe(): AgentObservationSnapshot
    suspend fun observe(includeScreenshot: Boolean): AgentObservationSnapshot = observe()
    suspend fun observeFast(): AgentObservationSnapshot = observe(includeScreenshot = false)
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
     * Runs a high-speed closed-loop autonomous mission (Operator/Skydiver-style):
     * Fast-Launch (optional) -> Observe (DOM-first, smart Vision fallback) -> Safety Check ->
     * Plan (1..3 batched actions) -> Risk Gate -> Act (MK.II Cursor) -> Dynamic Settle Verify.
     */
    suspend fun runMission(
        goal: String,
        config: AgentRunConfig,
        adapter: AgentEnvironmentAdapter,
        isPcInitiated: Boolean = false,
        awaitUserConfirmation: (suspend (prompt: String) -> Boolean)? = null,
        awaitUserAnswer: (suspend (question: String) -> String?)? = null,
        onStepUpdate: ((step: Int, maxSteps: Int, badge: String, thought: String) -> Unit)? = null,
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
        var lastStepFeedback = ""
        var invalidPlanCount = 0
        var prematureDoneCount = 0
        var executedUiActions = 0
        var cachedObs: AgentObservationSnapshot? = null
        var fastLaunchAttempted = false
        var lastActionType: AgentActionType? = null
        var lastTargetY: Int? = null
        var alreadyScrolledDown = false
        var alreadyDismissedKeyboard = false
        val goalPrefersVision = AgentSafetyGuard.goalNeedsVision(cleanGoal)
        val recipeMem = if (config.useRecipeMemory) config.recipeMemory else null
        var activeRecipeMatch: AppRecipeMatch? = recipeMem?.findMatch(
            goal = cleanGoal,
            blockedPackages = config.blockedPackages,
        )
        var recipeCursor = 0
        val recordedMissionSteps = mutableListOf<RecordedMissionStep>()
        var executedAnyHighRisk = false
        val fastLaunchApp = config.fastLaunchTargetApp?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (config.dynamicSettle && config.stepDelayMs > 0L) {
                AgentSafetyGuard.extractFastLaunchAppFromGoal(cleanGoal)
            } else {
                null
            }

        _state.value = AgentMissionState(
            status = AgentMissionStatus.OBSERVING,
            missionId = missionId,
            goal = cleanGoal,
            currentStep = 0,
            maxSteps = maxSteps,
            currentBadge = "AGENT GO",
            lastThought = "Launching fast agent loop…",
            isPcInitiated = isPcInitiated,
            startedAtMs = System.currentTimeMillis(),
        )
        adapter.onCursorPinChanged(true, "AGENT GO")
        adapter.onCursorStatus("AGENT GO")

        try {
            var stepNumber = 0
            while (stepNumber < maxSteps) {
                stepNumber++
                if (shouldAbort(adapter)) {
                    return finishAborted(cleanGoal, missionId, stepNumber - 1, maxSteps, logs, isPcInitiated, adapter)
                }

                // 1. OBSERVE (reuse verified snapshot from previous step to avoid duplicate captures)
                _state.update {
                    it.copy(
                        status = AgentMissionStatus.OBSERVING,
                        currentStep = stepNumber,
                        currentBadge = "OBSERVE $stepNumber/$maxSteps",
                    )
                }
                val initialNeedsVision = (goalPrefersVision || stuckCount >= 1) && activeRecipeMatch == null
                val observeStartNs = System.nanoTime()
                var obs = cachedObs ?: adapter.observe(includeScreenshot = initialNeedsVision)
                val reusedCachedObs = cachedObs != null
                cachedObs = null

                // Upgrade to vision automatically if DOM is sparse (e.g. WebView / canvas / game screen) and not replaying a DOM recipe
                if (!obs.hasScreenshot && activeRecipeMatch == null && shouldEscalateToVision(obs, stuckCount, goalPrefersVision)) {
                    obs = adapter.observe(includeScreenshot = true)
                }
                val stepObserveMs = if (reusedCachedObs && !obs.hasScreenshot) 0L else (System.nanoTime() - observeStartNs) / 1_000_000L

                if (AgentSafetyGuard.isPackageBlocked(obs.packageName, config.blockedPackages)) {
                    val msg = "Blocked sensitive app (${obs.packageName}). Agent halted for your safety."
                    adapter.onCursorStatus("BLOCKED APP", isAlert = true)
                    adapter.onSpeakProgress(msg)
                    return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, msg, logs, isPcInitiated)
                }

                // 1b. Zero-LLM Fast-Launch, Self-Recovery, or Verified Recipe Replay before hitting Live LLM Planner
                var stepPlanMs = 0L
                var stepWasRecipe = false
                val deterministicRecovery = AgentGroundingPolicy.buildDeterministicRecoveryAction(
                    obs = obs,
                    stuckCount = stuckCount,
                    lastAction = lastActionType,
                    lastTargetY = lastTargetY,
                    alreadyScrolledDown = alreadyScrolledDown,
                    alreadyDismissedKeyboard = alreadyDismissedKeyboard,
                )
                val activeMatchSnapshot = activeRecipeMatch
                val resolvedRecipeStep: AgentPlannedStep? = if (
                    activeMatchSnapshot != null &&
                    !(!fastLaunchAttempted && !fastLaunchApp.isNullOrBlank() && !packageRoughlyMatchesApp(obs.packageName, fastLaunchApp)) &&
                    deterministicRecovery == null
                ) {
                    val match = activeMatchSnapshot
                    val steps = match.recipe.steps
                    while (recipeCursor < steps.size &&
                        steps[recipeCursor].action == AgentActionType.OPEN_APP &&
                        packageRoughlyMatchesApp(obs.packageName, steps[recipeCursor].appName)
                    ) {
                        recipeCursor++
                    }
                    if (recipeCursor < steps.size) {
                        val candidate = recipeMem?.resolveStepForReplay(
                            recipeStep = steps[recipeCursor],
                            obs = obs,
                            dynamicQuery = match.dynamicQuery,
                            blockedPackages = config.blockedPackages,
                        )
                        if (candidate == null) {
                            recipeMem?.invalidateRecipe(match.recipe.id)
                            activeRecipeMatch = null
                            lastStepFeedback = "Cached UI recipe mismatched current screen; invalidated and handed off to live planner."
                            logs += AgentStepLogEntry(
                                stepNumber = stepNumber,
                                actionLabel = "RECIPE MISS",
                                targetSummary = match.recipe.primaryPackage.ifBlank { "recipe" }.take(40),
                                outcome = "Invalidated stale recipe -> live planner",
                                screenChanged = false,
                                observeMs = stepObserveMs,
                                recipeHit = false,
                            )
                        }
                        candidate
                    } else {
                        activeRecipeMatch = null
                        null
                    }
                } else {
                    null
                }
                val plannedBatch: List<AgentPlannedStep> = if (
                    !fastLaunchAttempted &&
                    !fastLaunchApp.isNullOrBlank() &&
                    !packageRoughlyMatchesApp(obs.packageName, fastLaunchApp)
                ) {
                    fastLaunchAttempted = true
                    listOf(
                        AgentPlannedStep(
                            action = AgentActionType.OPEN_APP,
                            appName = fastLaunchApp,
                            targetLabel = fastLaunchApp,
                            badge = "OPEN ${fastLaunchApp.uppercase(Locale.US).take(12)}",
                            reasoning = "Fast-launching $fastLaunchApp directly without waiting for planner.",
                        ),
                    )
                } else if (deterministicRecovery != null) {
                    fastLaunchAttempted = true
                    if (deterministicRecovery.action == AgentActionType.GLOBAL_NAV && deterministicRecovery.navTarget == "BACK") {
                        alreadyDismissedKeyboard = true
                    } else if (deterministicRecovery.action == AgentActionType.SCROLL && deterministicRecovery.direction == "DOWN") {
                        alreadyScrolledDown = true
                    }
                    listOf(deterministicRecovery)
                } else if (resolvedRecipeStep != null) {
                    fastLaunchAttempted = true
                    stepWasRecipe = true
                    listOf(resolvedRecipeStep)
                } else {
                    fastLaunchAttempted = true
                    // 2. PLAN (fast JSON, 1..3 batched micro-actions)
                    val planBadge = "THINK $stepNumber/$maxSteps"
                    _state.update {
                        it.copy(
                            status = AgentMissionStatus.PLANNING,
                            activePackage = obs.packageName,
                            currentBadge = planBadge,
                        )
                    }
                    adapter.onCursorStatus(planBadge)
                    onStepUpdate?.invoke(stepNumber, maxSteps, planBadge, _state.value.lastThought)

                    val prompt = buildPlannerPrompt(
                        goal = cleanGoal,
                        verifyGoal = config.verifyGoal,
                        stepNumber = stepNumber,
                        maxSteps = maxSteps,
                        obs = obs,
                        history = logs,
                        lastFeedback = lastStepFeedback,
                        stuckCount = stuckCount,
                        pcAvailable = config.pcAvailable,
                    )

                    val planStartNs = System.nanoTime()
                    val rawPlan = try {
                        adapter.planNextStep(prompt, obs)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = "Planner error: ${e.localizedMessage ?: "unknown error"}"
                        return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, msg, logs, isPcInitiated)
                    }
                    stepPlanMs = (System.nanoTime() - planStartNs) / 1_000_000L

                    if (shouldAbort(adapter)) {
                        return finishAborted(cleanGoal, missionId, stepNumber, maxSteps, logs, isPcInitiated, adapter)
                    }

                    val parsedBatch = AgentSafetyGuard.parsePlannedStepsJson(rawPlan, maxActions = 3)
                    if (parsedBatch.isEmpty()) {
                        invalidPlanCount++
                        val looksTruncated = isLikelyTruncatedJson(rawPlan)
                        lastStepFeedback = if (looksTruncated) {
                            "Previous JSON was truncated. Reply with concise raw JSON only (1 action, short reasoning)."
                        } else {
                            "Reply strictly with valid JSON action object."
                        }
                        logs += AgentStepLogEntry(
                            stepNumber = stepNumber,
                            actionLabel = "RETRY PLAN",
                            targetSummary = if (looksTruncated) "Truncated JSON from planner" else "Invalid JSON from planner",
                            outcome = "Self-recovering ($invalidPlanCount/2)",
                            screenChanged = false,
                            observeMs = stepObserveMs,
                            planMs = stepPlanMs,
                            visionUsed = obs.hasScreenshot,
                        )
                        if (invalidPlanCount >= 2) {
                            val msg = "Could not parse a valid action plan after retrying."
                            return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, obs.packageName, msg, logs, isPcInitiated)
                        }
                        cachedObs = obs
                        continue
                    }
                    invalidPlanCount = 0
                    parsedBatch
                }

                // 3. Execute planned action(s) in sequence with full safety & abort checks before each step
                val stepBatchSize = plannedBatch.size
                var batchObs = obs
                var shouldStopAfterBatch = false
                for ((batchIdx, planned) in plannedBatch.withIndex()) {
                    if (batchIdx > 0 && stepNumber >= maxSteps) break
                    if (batchIdx > 0) {
                        stepNumber++
                    }
                    if (shouldAbort(adapter)) {
                        return finishAborted(cleanGoal, missionId, stepNumber - 1, maxSteps, logs, isPcInitiated, adapter)
                    }

                    _state.update {
                        it.copy(
                            currentStep = stepNumber,
                            lastThought = planned.reasoning.ifBlank { planned.messageToUser },
                            currentBadge = planned.badge,
                            stepLog = logs.toList(),
                        )
                    }
                    onStepUpdate?.invoke(stepNumber, maxSteps, planned.badge, planned.reasoning)

                    // Terminal planner actions
                    when (planned.action) {
                        AgentActionType.DONE -> {
                            val verification = AgentGoalVerifier.verifyBeforeDone(
                                goal = cleanGoal,
                                verifyGoal = config.verifyGoal,
                                fastLaunchTargetApp = fastLaunchApp,
                                obs = batchObs,
                                logs = logs,
                                executedUiActions = executedUiActions,
                            )
                            if (!verification.approved) {
                                prematureDoneCount++
                                logs += AgentStepLogEntry(
                                    stepNumber = stepNumber,
                                    actionLabel = "VERIFY REJECT",
                                    targetSummary = "Goal check ($prematureDoneCount/2)",
                                    outcome = verification.reason.take(90),
                                    screenChanged = false,
                                    observeMs = if (batchIdx == 0) stepObserveMs else 0L,
                                    planMs = if (batchIdx == 0) stepPlanMs else 0L,
                                    visionUsed = batchObs.hasScreenshot,
                                    batchSize = stepBatchSize,
                                )
                                if (prematureDoneCount >= 2 || stepNumber >= maxSteps) {
                                    val failMsg = "Goal verification failed: ${verification.reason}"
                                    adapter.onCursorStatus("VERIFY FAILED", isAlert = true)
                                    adapter.onSpeakProgress(failMsg)
                                    return finishFailed(
                                        goal = cleanGoal,
                                        missionId = missionId,
                                        stepNumber = stepNumber,
                                        maxSteps = maxSteps,
                                        activePackage = batchObs.packageName,
                                        error = failMsg,
                                        logs = logs,
                                        isPcInitiated = isPcInitiated,
                                        verificationNote = verification.reason,
                                    )
                                }
                                lastStepFeedback = "PREMATURE DONE REJECTED: ${verification.reason} Complete the remaining steps before returning done."
                                _state.update {
                                    it.copy(
                                        status = AgentMissionStatus.VERIFYING,
                                        currentBadge = "VERIFY RETRY",
                                        lastThought = lastStepFeedback.take(140),
                                        stepLog = logs.toList(),
                                    )
                                }
                                cachedObs = batchObs
                                shouldStopAfterBatch = true
                                break
                            }
                            val summary = planned.messageToUser.ifBlank { "Mission completed." }
                            if (!executedAnyHighRisk) {
                                recipeMem?.recordVerifiedMission(
                                    goal = cleanGoal,
                                    recordedSteps = recordedMissionSteps,
                                    blockedPackages = config.blockedPackages,
                                )
                            }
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
                                activePackage = batchObs.packageName,
                                stepLog = (logs + AgentStepLogEntry(
                                    stepNumber = stepNumber,
                                    actionLabel = "DONE",
                                    targetSummary = "Goal reached",
                                    outcome = summary,
                                    screenChanged = false,
                                )).toList(),
                                lastSummary = summary,
                                isPcInitiated = isPcInitiated,
                                verifiedSuccess = true,
                                verificationNote = verification.reason,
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
                            return finishFailed(cleanGoal, missionId, stepNumber, maxSteps, batchObs.packageName, err, logs, isPcInitiated)
                        }

                        AgentActionType.ASK_USER -> {
                            val question = planned.messageToUser.ifBlank { "I need your input to continue." }
                            adapter.onCursorStatus("INPUT?", isAlert = true)
                            _state.update {
                                it.copy(
                                    status = AgentMissionStatus.AWAITING_USER_INPUT,
                                    currentBadge = "INPUT NEEDED",
                                    pendingUserQuestion = question,
                                    lastThought = planned.reasoning.ifBlank { question },
                                )
                            }
                            adapter.onSpeakProgress(question)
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
                            shouldStopAfterBatch = true
                            break
                        }

                        else -> Unit
                    }

                    // 4. SAFETY GATE (Context-Aware High-Risk Confirmation)
                    val risk = AgentSafetyGuard.classifyRisk(
                        step = planned,
                        activePackage = batchObs.packageName,
                        obs = batchObs,
                    )
                    if (risk == AgentRiskLevel.HIGH_RISK) {
                        executedAnyHighRisk = true
                    }
                    if (config.confirmHighRisk && risk == AgentRiskLevel.HIGH_RISK) {
                        val promptMsg = AgentSafetyGuard.buildConfirmationPrompt(planned, batchObs.packageName)
                        adapter.onCursorStatus("CONFIRM?", isAlert = true)
                        _state.update {
                            it.copy(
                                status = AgentMissionStatus.AWAITING_CONFIRMATION,
                                currentBadge = "CONFIRM?",
                                pendingConfirmationPrompt = promptMsg,
                                lastThought = planned.reasoning.ifBlank { promptMsg },
                            )
                        }
                        adapter.onSpeakProgress(promptMsg)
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

                    // 5. ACT
                    val isPcAction = planned.action == AgentActionType.DELEGATE_PC
                    _state.update {
                        it.copy(
                            status = if (isPcAction) AgentMissionStatus.WAITING_PC else AgentMissionStatus.ACTING,
                            currentBadge = planned.badge,
                        )
                    }
                    adapter.onCursorStatus(planned.badge)
                    onStepUpdate?.invoke(stepNumber, maxSteps, planned.badge, planned.reasoning)

                    val actStartNs = System.nanoTime()
                    val execResult = if (isPcAction) {
                        val pcRes = adapter.delegateToPc(planned.pcAction, planned.pcParamsJson)
                        AgentActionExecResult(
                            success = pcRes.ok,
                            outcomeSummary = pcRes.summary.ifBlank { if (pcRes.ok) "PC action succeeded." else "PC action failed." },
                        )
                    } else {
                        adapter.executeAction(planned, batchObs)
                    }
                    val stepActMs = (System.nanoTime() - actStartNs) / 1_000_000L

                    if (shouldAbort(adapter)) {
                        return finishAborted(cleanGoal, missionId, stepNumber, maxSteps, logs, isPcInitiated, adapter)
                    }

                    // 6. FAST DYNAMIC SETTLE & VERIFY
                    _state.update {
                        it.copy(
                            status = AgentMissionStatus.VERIFYING,
                            currentBadge = "VERIFYING…",
                        )
                    }
                    val hasMoreInBatch = batchIdx < plannedBatch.lastIndex
                    val settleStartNs = System.nanoTime()
                    val afterObs = awaitScreenSettle(
                        adapter = adapter,
                        beforeObs = batchObs,
                        planned = planned,
                        config = config,
                        isLastInBatch = !hasMoreInBatch,
                    )
                    val stepSettleMs = (System.nanoTime() - settleStartNs) / 1_000_000L

                    if (execResult.success && planned.action != AgentActionType.WAIT) {
                        executedUiActions++
                        if (!stepWasRecipe &&
                            planned.action !in setOf(AgentActionType.DONE, AgentActionType.FAIL, AgentActionType.ASK_USER, AgentActionType.DELEGATE_PC)
                        ) {
                            recordedMissionSteps += RecordedMissionStep(
                                plannedStep = planned,
                                beforeObs = batchObs,
                                riskLevel = risk,
                            )
                        }
                    }
                    val screenChanged = isPcAction || afterObs.uiSignature != batchObs.uiSignature
                    if (!screenChanged && planned.action != AgentActionType.WAIT) {
                        stuckCount++
                        lastStepFeedback = if (stuckCount >= 2) {
                            "STUCK ($stuckCount): '${planned.action.wireName}' on '${planned.targetLabel}' did not change screen. Dismiss popups, press BACK, scroll, or use tap_xy."
                        } else {
                            "No screen change after '${planned.action.wireName}' (${execResult.outcomeSummary}). Try different target or scroll."
                        }
                    } else if (!execResult.success) {
                        stuckCount++
                        lastStepFeedback = "Action failed: ${execResult.outcomeSummary}. Choose alternative."
                    } else {
                        stuckCount = 0
                        lastStepFeedback = "OK: ${execResult.outcomeSummary}"
                    }

                    logs += AgentStepLogEntry(
                        stepNumber = stepNumber,
                        actionLabel = planned.action.badgeLabel,
                        targetSummary = planned.targetLabel.ifBlank { planned.appName.ifBlank { planned.pcAction.ifBlank { planned.direction } } }.take(40),
                        outcome = execResult.outcomeSummary.take(90),
                        screenChanged = screenChanged,
                        observeMs = if (batchIdx == 0) stepObserveMs else 0L,
                        planMs = if (batchIdx == 0) stepPlanMs else 0L,
                        actMs = stepActMs,
                        settleMs = stepSettleMs,
                        visionUsed = obs.hasScreenshot,
                        batchSize = stepBatchSize,
                        recipeHit = stepWasRecipe,
                    )
                    _state.update {
                        it.copy(
                            activePackage = afterObs.packageName,
                            stepLog = logs.toList(),
                        )
                    }

                    if (stepWasRecipe) {
                        val activeMatch = activeRecipeMatch
                        if (!execResult.success) {
                            if (activeMatch != null) {
                                recipeMem?.invalidateRecipe(activeMatch.recipe.id)
                            }
                            activeRecipeMatch = null
                            lastStepFeedback = "Cached recipe step failed (${execResult.outcomeSummary}); invalidated and switching to live planner."
                        } else {
                            recipeCursor++
                            if (activeMatch != null && recipeCursor >= activeMatch.recipe.steps.size) {
                                val recipeVerify = AgentGoalVerifier.verifyBeforeDone(
                                    goal = cleanGoal,
                                    verifyGoal = config.verifyGoal,
                                    fastLaunchTargetApp = fastLaunchApp,
                                    obs = afterObs,
                                    logs = logs,
                                    executedUiActions = executedUiActions,
                                )
                                if (recipeVerify.approved) {
                                    recipeMem?.markRecipeReused(activeMatch.recipe.id)
                                    val summary = "Completed via fast recipe: ${cleanGoal.take(80)}"
                                    adapter.onCursorStatus("RECIPE DONE")
                                    adapter.onSpeakProgress(summary)
                                    val done = AgentMissionState(
                                        status = AgentMissionStatus.COMPLETED,
                                        missionId = missionId,
                                        goal = cleanGoal,
                                        currentStep = stepNumber,
                                        maxSteps = maxSteps,
                                        currentBadge = "RECIPE DONE",
                                        lastThought = "Executed verified recipe with zero LLM calls.",
                                        activePackage = afterObs.packageName,
                                        stepLog = (logs + AgentStepLogEntry(
                                            stepNumber = stepNumber,
                                            actionLabel = "DONE",
                                            targetSummary = "Recipe verified",
                                            outcome = summary,
                                            screenChanged = false,
                                            recipeHit = true,
                                        )).toList(),
                                        lastSummary = summary,
                                        isPcInitiated = isPcInitiated,
                                        verifiedSuccess = true,
                                        verificationNote = recipeVerify.reason,
                                        startedAtMs = _state.value.startedAtMs,
                                        finishedAtMs = System.currentTimeMillis(),
                                        recipeUsed = true,
                                    )
                                    _state.value = done
                                    return done
                                } else {
                                    activeRecipeMatch = null
                                    lastStepFeedback = "Recipe steps finished, verifying remainder: ${recipeVerify.reason}"
                                }
                            }
                        }
                    }

                    lastActionType = planned.action
                    lastTargetY = when {
                        planned.nodeId.isNotBlank() -> batchObs.nodes.firstOrNull { it.id == planned.nodeId }?.centerY
                        planned.normalizedY != null -> ((planned.normalizedY / 1000f) * batchObs.screenHeight).toInt()
                        else -> null
                    }
                    if (planned.action == AgentActionType.SCROLL && planned.direction.equals("DOWN", ignoreCase = true)) {
                        alreadyScrolledDown = true
                    }

                    batchObs = afterObs
                    cachedObs = afterObs

                    // Stop executing remaining batched actions if an earlier action failed or opened a new app
                    if (hasMoreInBatch && (!execResult.success || !screenChanged || planned.action == AgentActionType.OPEN_APP)) {
                        shouldStopAfterBatch = true
                        break
                    }
                }
                if (shouldStopAfterBatch) {
                    continue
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

    private suspend fun awaitScreenSettle(
        adapter: AgentEnvironmentAdapter,
        beforeObs: AgentObservationSnapshot,
        planned: AgentPlannedStep,
        config: AgentRunConfig,
        isLastInBatch: Boolean,
    ): AgentObservationSnapshot {
        if (!config.dynamicSettle || config.stepDelayMs <= 0L) {
            if (config.stepDelayMs > 0L) {
                delay(config.stepDelayMs)
            }
            return adapter.observe()
        }
        if (planned.action == AgentActionType.DELEGATE_PC || planned.action == AgentActionType.WAIT) {
            return adapter.observeFast()
        }
        val maxWaitMs = when (planned.action) {
            AgentActionType.OPEN_APP -> config.maxOpenAppWaitMs.coerceAtLeast(config.stepDelayMs)
            AgentActionType.TYPE_TEXT -> if (planned.submit) maxOf(config.stepDelayMs, 650L) else minOf(config.stepDelayMs, 220L)
            else -> if (isLastInBatch) config.stepDelayMs else minOf(config.stepDelayMs, 260L)
        }
        val pollMs = config.settlePollMs.coerceIn(35L, 120L)
        var elapsed = 0L
        var latest = beforeObs
        while (elapsed < maxWaitMs) {
            if (shouldAbort(adapter)) return latest
            delay(pollMs)
            elapsed += pollMs
            latest = adapter.observeFast()
            val changed = latest.uiSignature != beforeObs.uiSignature
            val interactiveCount = latest.nodes.count { !it.isPassword && (it.clickable || it.editable) }
            if (planned.action == AgentActionType.OPEN_APP) {
                val pkgChanged = latest.packageName.isNotBlank() && latest.packageName != beforeObs.packageName
                val matchesTarget = planned.appName.isNotBlank() && packageRoughlyMatchesApp(latest.packageName, planned.appName)
                if ((pkgChanged || matchesTarget) && interactiveCount >= 3) {
                    delay(120L)
                    return adapter.observeFast()
                }
                if (pkgChanged && elapsed >= 650L) {
                    // Package switched but screen is still sparse (e.g. WebView/game splash): give one short final settle.
                    delay(180L)
                    return adapter.observeFast()
                }
            } else if (changed) {
                delay(60L)
                return adapter.observeFast()
            }
        }
        return latest
    }

    private fun shouldEscalateToVision(
        obs: AgentObservationSnapshot,
        stuckCount: Int,
        goalPrefersVision: Boolean,
    ): Boolean {
        if (goalPrefersVision || stuckCount >= 1) return true
        val meaningfulNodes = obs.nodes.count { !it.isPassword && (it.clickable || it.editable) && it.label.isNotBlank() }
        return meaningfulNodes < 3
    }

    internal fun isLikelyTruncatedJson(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val stripped = trimmed.removePrefix("```json").removePrefix("```").trim()
        return stripped.startsWith("{") && !stripped.endsWith("}")
    }

    private val APP_PACKAGE_ALIASES: Map<String, Set<String>> = mapOf(
        "play store" to setOf("com.android.vending"),
        "playstore" to setOf("com.android.vending"),
        "google play" to setOf("com.android.vending"),
        "gmail" to setOf("com.google.android.gm"),
        "mail" to setOf("com.google.android.gm", "com.microsoft.office.outlook"),
        "chrome" to setOf("com.android.chrome"),
        "google chrome" to setOf("com.android.chrome"),
        "youtube" to setOf("com.google.android.youtube"),
        "youtube music" to setOf("com.google.android.apps.youtube.music"),
        "yt music" to setOf("com.google.android.apps.youtube.music"),
        "maps" to setOf("com.google.android.apps.maps"),
        "google maps" to setOf("com.google.android.apps.maps"),
        "messages" to setOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
        "sms" to setOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
        "whatsapp" to setOf("com.whatsapp", "com.whatsapp.w4b"),
        "whats app" to setOf("com.whatsapp", "com.whatsapp.w4b"),
        "photos" to setOf("com.google.android.apps.photos"),
        "google photos" to setOf("com.google.android.apps.photos"),
        "drive" to setOf("com.google.android.apps.docs"),
        "google drive" to setOf("com.google.android.apps.docs"),
        "calendar" to setOf("com.google.android.calendar"),
        "contacts" to setOf("com.google.android.contacts", "com.samsung.android.app.contacts"),
        "settings" to setOf("com.android.settings"),
        "clock" to setOf("com.google.android.deskclock", "com.sec.android.app.clockpackage"),
        "camera" to setOf("com.android.camera", "com.google.android.GoogleCamera", "com.sec.android.app.camera"),
        "calculator" to setOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator"),
        "spotify" to setOf("com.spotify.music"),
        "instagram" to setOf("com.instagram.android"),
        "insta" to setOf("com.instagram.android"),
        "telegram" to setOf("org.telegram.messenger"),
        "tiktok" to setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "twitter" to setOf("com.twitter.android"),
        "x" to setOf("com.twitter.android"),
        "netflix" to setOf("com.netflix.mediaclient"),
        "amazon" to setOf("com.amazon.mShop.android.shopping", "in.amazon.mShop.android.shopping"),
        "flipkart" to setOf("com.flipkart.android"),
        "phone" to setOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer"),
        "dialer" to setOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer"),
        "files" to setOf("com.google.android.apps.nbu.files", "com.android.documentsui"),
        "gemini" to setOf("com.google.android.apps.bard"),
        "chatgpt" to setOf("com.openai.chatgpt"),
    )

    internal fun packageRoughlyMatchesApp(packageName: String, appQuery: String): Boolean {
        val pkg = packageName.trim().lowercase(Locale.US)
        if (pkg.isBlank()) return false
        val normalizedQuery = appQuery.trim().lowercase(Locale.US).replace(Regex("""\s+"""), " ")
        if (normalizedQuery.isEmpty()) return false

        val aliasMatches = APP_PACKAGE_ALIASES[normalizedQuery]
        if (aliasMatches != null && aliasMatches.any { pkg == it.lowercase(Locale.US) || pkg.startsWith("${it.lowercase(Locale.US)}.") }) {
            return true
        }

        val compactQuery = normalizedQuery.replace(Regex("""[^a-z0-9]"""), "")
        val compactPkg = pkg.replace(Regex("""[^a-z0-9]"""), "")
        if (compactQuery.length >= 3 && compactPkg.contains(compactQuery)) {
            return true
        }

        val tokens = normalizedQuery
            .split(Regex("""[\s._\-]+"""))
            .filter { it.length >= 3 && it !in setOf("app", "the", "open", "launch", "google") }
        if (tokens.isEmpty()) return false
        return tokens.all { pkg.contains(it) }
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
        verificationNote: String = "",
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
            verifiedSuccess = false,
            verificationNote = verificationNote.ifBlank { error },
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
        verifyGoal: String = "",
    ): String = buildString {
        appendLine("GOAL: $goal")
        if (verifyGoal.isNotBlank()) {
            appendLine("VERIFY CRITERIA: $verifyGoal")
        }
        appendLine(
            "STEP: $stepNumber/$maxSteps | APP: ${obs.packageName.ifBlank { "unknown" }} | " +
                "${obs.screenWidth}x${obs.screenHeight} | img=${obs.hasScreenshot} | shotThrottled=${obs.screenshotThrottled} | " +
                "kb=${obs.keyboardVisible} | screen=${obs.screenKind.name} | pc=$pcAvailable",
        )
        if (obs.screenKind == AgentScreenKind.POPUP_OVERLAY && obs.popupDismissLabel.isNotBlank()) {
            appendLine("OVERLAY HINT: Safe dismiss button detected -> \"${obs.popupDismissLabel}\".")
        } else if (obs.screenKind == AgentScreenKind.PERMISSION_DIALOG) {
            appendLine("SAFETY HINT: System permission dialog visible. Use ask_user or risk=\"high\" before granting.")
        } else if (obs.screenKind == AgentScreenKind.LOGIN_WALL) {
            appendLine("SAFETY HINT: Login screen detected. Never enter passwords or OTPs; use ask_user.")
        }
        if (history.isNotEmpty()) {
            appendLine("HISTORY:")
            history.takeLast(4).forEach { entry ->
                appendLine("#${entry.stepNumber} ${entry.actionLabel} [${entry.targetSummary}] -> ${entry.outcome} (chg=${entry.screenChanged})")
            }
        }
        if (lastFeedback.isNotBlank()) appendLine("FEEDBACK: $lastFeedback")
        if (stuckCount >= 1) {
            appendLine("SELF-RECOVERY HINT: Screen unchanged. Dismiss popup, hide keyboard (BACK), scroll, or use tap_xy (0..1000).")
        }
        appendLine("UI NODES (id, flags F=focus E=edit C=click S=scroll, label, @nx,ny 0..1000):")
        obs.nodes.take(60).forEach { n ->
            if (n.isPassword) return@forEach
            val flags = buildString {
                if (n.focused) append("F")
                if (n.editable) append("E")
                if (n.clickable) append("C")
                if (n.scrollable) append("S")
            }.ifBlank { "T" }
            val nx = if (obs.screenWidth > 0) (n.centerX * 1000 / obs.screenWidth).coerceIn(0, 1000) else 0
            val ny = if (obs.screenHeight > 0) (n.centerY * 1000 / obs.screenHeight).coerceIn(0, 1000) else 0
            appendLine("[${n.id}]($flags)\"${n.label.take(44)}\"@$nx,$ny")
        }
        appendLine("""Reply ONLY raw JSON. Single action OR up to 3 safe chained steps via "actions":[...]:""")
        appendLine("""{"action":"tap_node|tap_xy|double_tap_xy|long_press_xy|type_text|scroll|open_app|global_nav|wait|delegate_pc|ask_user|done|fail","node_id":"","target_label":"","x":500,"y":500,"text":"","submit":false,"append":false,"direction":"DOWN|UP|LEFT|RIGHT","nav_target":"HOME|BACK|RECENTS","app":"","wait_ms":400,"pc_action":"","pc_params":{},"risk":"low|high","badge":"TAG","reasoning":"brief","message":"summary"}""")
        appendLine("SPEED RULES: Be fast and decisive. Set submit=true on type_text for search/chat boxes when pressing Enter should run it immediately. If you can tap a search bar AND type+submit right after when the field is already editable, batch them in \"actions\":[...]. Never return done before the requested result/action actually appears on screen. Mark payments, deletes, sends, purchases as risk=\"high\". Never type passwords/OTPs.")
    }
}

