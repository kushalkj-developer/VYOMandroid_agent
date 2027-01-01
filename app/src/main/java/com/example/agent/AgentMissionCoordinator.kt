package com.example.agent

import android.app.Application
import com.example.accessibility.AgentCursorController
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.VyomForegroundTracker
import com.example.hub.VyomCommandRegistry
import com.example.voice.AssistantRuntimeContext
import com.example.voice.JarvisAssistantRepository
import com.example.voice.JarvisSettings
import com.example.voice.VoiceUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Host contract bridging [AgentMissionCoordinator] to ViewModel state, speech, and PC hub.
 */
interface AgentMissionHost {
    val application: Application
    val scope: CoroutineScope
    val assistantRepo: JarvisAssistantRepository

    fun currentSettings(): JarvisSettings
    fun currentUiState(): VoiceUiState
    fun currentRuntimeContext(query: String): AssistantRuntimeContext
    fun isHubConfigured(): Boolean
    suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String>
    fun launchFallbackApp(cleanAppName: String): Result<String>
    fun speak(message: String, resumeListeningAfter: Boolean)
    fun appendTranscript(line: String)
    fun rearmMicIfContinuous()
    fun onEnsureListeningForPermission()
    fun onAgentMissionStateChanged(mission: AgentMissionState)
    fun onMultitaskSnapshotChanged(snapshot: MultitaskQueueSnapshot)
    fun onCursorPinChanged(pinned: Boolean, badge: String)
    fun confirmPendingSendAction()
    fun dismissPendingSendConfirmation(speakNotice: Boolean)
    fun confirmPendingPlayStoreDownload()
    fun dismissPendingPlayStoreDownload(speakNotice: Boolean)
}

/**
 * Single owner for autonomous Vision Agent missions, multitask FIFO screen queueing,
 * cursor permission prompts, and agent confirmation/cancel/answer lifecycle.
 */
class AgentMissionCoordinator(
    private val host: AgentMissionHost,
) {
    val orchestrator: MultitaskOrchestrator by lazy {
        MultitaskOrchestrator(
            scope = host.scope,
            onCursorPinChanged = { pinned, badge ->
                host.onCursorPinChanged(pinned, badge)
            },
        )
    }

    val snapshot: StateFlow<MultitaskQueueSnapshot>
        get() = orchestrator.snapshot

    init {
        AppRecipeMemory.init(host.application)
    }

    fun attachObservers() {
        host.scope.launch {
            UniversalVisionAgentEngine.state.collect { mission ->
                host.onAgentMissionStateChanged(mission)
                if (mission.isRunning) {
                    val activeScreen = orchestrator.snapshot.value.activeTasks
                        .firstOrNull { it.lane == TaskLane.SCREEN_AGENT }
                    if (activeScreen != null) {
                        orchestrator.updateTaskProgress(
                            taskId = activeScreen.id,
                            step = mission.currentStep,
                            maxSteps = mission.maxSteps,
                            badge = mission.currentBadge,
                            thought = mission.lastThought,
                            status = if (mission.status == AgentMissionStatus.AWAITING_CONFIRMATION) {
                                TaskItemStatus.AWAITING_CONFIRM
                            } else {
                                TaskItemStatus.RUNNING
                            },
                        )
                    }
                }
                syncCursorPermissionPrompt()
                if (mission.isRunning &&
                    (mission.status == AgentMissionStatus.AWAITING_CONFIRMATION ||
                        mission.status == AgentMissionStatus.AWAITING_USER_INPUT)
                ) {
                    host.onEnsureListeningForPermission()
                }
            }
        }
        host.scope.launch {
            orchestrator.snapshot.collect { queue ->
                host.onMultitaskSnapshotChanged(queue)
            }
        }
    }

    fun clearAgentDiagnostics() {
        AgentDiagnosticsTracker.shared.clear(AppRecipeMemory.shared.listRecipes().size)
    }

    fun clearAppRecipes() {
        AppRecipeMemory.shared.clearAll()
        AgentDiagnosticsTracker.shared.refreshRecipeCount(0)
    }

    fun activeTaskTitles(): List<String> = orchestrator.activeTaskTitles()

    fun hasActiveScreenTask(): Boolean = orchestrator.hasActiveScreenTask()

    fun cancelMultitaskItem(taskId: String) {
        orchestrator.cancelTask(taskId)
    }

    fun promoteMultitaskItem(taskId: String) {
        orchestrator.promoteQueuedTask(taskId)
    }

    fun cancelAllMultitasks(speakNotice: Boolean = false) {
        ScreenControlBus.abortAll()
        orchestrator.cancelAll()
        if (speakNotice) {
            host.speak("Stopped all active and queued tasks.", host.currentSettings().autoListenAfterReply)
        }
    }

    fun clearCompletedMultitasks() {
        orchestrator.clearCompleted()
    }

    fun preLaunchTargetApp(appName: String): Result<String> =
        host.launchFallbackApp(appName)

    fun startMission(
        goal: String,
        maxStepsOverride: Int? = null,
        confirmHighRiskOverride: Boolean? = null,
        isPcInitiated: Boolean = false,
        queueTitle: String? = null,
        fallbackAppName: String? = null,
        fallbackSearchQuery: String? = null,
        verifyGoal: String = "",
        draftSpec: AgentDraftSpec? = null,
        onCompleted: ((MultitaskOrchestrator.TaskExecutionResult) -> Unit)? = null,
    ) {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) {
            onCompleted?.invoke(MultitaskOrchestrator.TaskExecutionResult(false, "Empty agent goal."))
            return
        }
        val settings = host.currentSettings()
        if (!settings.universalVisionAgentEnabled) {
            val disabledMsg = "Universal Vision Agent is disabled in Settings under Voice Skills and Controls."
            host.speak(disabledMsg, settings.autoListenAfterReply)
            onCompleted?.invoke(MultitaskOrchestrator.TaskExecutionResult(false, disabledMsg))
            return
        }
        val alreadyRunningScreen = orchestrator.hasActiveScreenTask() ||
            UniversalVisionAgentEngine.state.value.isRunning
        val isCompoundGoal = cleanGoal.contains(" and ", ignoreCase = true) ||
            cleanGoal.contains(" then ", ignoreCase = true)
        val effectiveMaxSteps = (maxStepsOverride ?: if (isCompoundGoal) {
            maxOf(settings.universalVisionAgentMaxSteps, 10)
        } else {
            settings.universalVisionAgentMaxSteps
        }).coerceIn(1, 12)
        val label = queueTitle?.trim()?.takeIf { it.isNotEmpty() } ?: cleanGoal.take(36)
        orchestrator.enqueueTask(
            title = label,
            originalUtterance = cleanGoal,
            lane = TaskLane.SCREEN_AGENT,
            maxSteps = effectiveMaxSteps,
        ) { onStep ->
            val result = if (ScreenControlBus.currentService() == null) {
                val cleanFallbackApp = (fallbackAppName ?: draftSpec?.appName)?.let {
                    VyomCommandRegistry.cleanAppQuery(it).ifBlank { it.trim() }
                }
                if (!cleanFallbackApp.isNullOrBlank()) {
                    val launched = host.launchFallbackApp(cleanFallbackApp)
                    val summary = launched.fold(
                        onSuccess = { app ->
                            if (!fallbackSearchQuery.isNullOrBlank()) {
                                "Opened $app. Enable VYOM Screen Control in Accessibility so the live cursor can search \"$fallbackSearchQuery\" inside it."
                            } else {
                                "Opened $app."
                            }
                        },
                        onFailure = { "Enable VYOM Screen Control in Android Accessibility Settings to run the live cursor agent." },
                    )
                    MultitaskOrchestrator.TaskExecutionResult(launched.isSuccess, summary)
                } else {
                    MultitaskOrchestrator.TaskExecutionResult(
                        ok = false,
                        summary = "Enable VYOM Screen Control in Android Accessibility Settings to run the live cursor agent.",
                    )
                }
            } else {
                onStep(0, effectiveMaxSteps, "STARTING CURSOR", cleanGoal)
                val finalState = runMissionBlocking(
                    goal = cleanGoal,
                    maxStepsOverride = maxStepsOverride ?: effectiveMaxSteps,
                    confirmHighRiskOverride = confirmHighRiskOverride,
                    isPcInitiated = isPcInitiated,
                    initialTargetApp = fallbackAppName ?: draftSpec?.appName?.takeIf { it.isNotBlank() },
                    verifyGoal = verifyGoal,
                    draftSpec = draftSpec,
                    onStepUpdate = onStep,
                )
                val ok = finalState.status == AgentMissionStatus.COMPLETED
                val summary = finalState.lastSummary.ifBlank { finalState.lastError.ifBlank { finalState.toStatusSummary() } }
                MultitaskOrchestrator.TaskExecutionResult(ok, summary)
            }
            onCompleted?.invoke(result)
            result
        }
        if (alreadyRunningScreen) {
            host.speak(
                "Queued behind the current cursor task: $label.",
                host.currentSettings().autoListenAfterReply,
            )
        } else {
            host.rearmMicIfContinuous()
        }
    }

    suspend fun runMissionBlocking(
        goal: String,
        maxStepsOverride: Int? = null,
        confirmHighRiskOverride: Boolean? = null,
        isPcInitiated: Boolean = false,
        initialTargetApp: String? = null,
        verifyGoal: String = "",
        draftSpec: AgentDraftSpec? = null,
        onStepUpdate: ((step: Int, maxSteps: Int, badge: String, thought: String) -> Unit)? = null,
    ): AgentMissionState {
        val s = host.currentSettings()
        val effectiveTargetApp = initialTargetApp?.takeIf { it.isNotBlank() }
            ?: draftSpec?.appName?.takeIf { it.isNotBlank() }
        val config = AgentRunConfig(
            enabled = s.universalVisionAgentEnabled,
            maxSteps = (maxStepsOverride ?: s.universalVisionAgentMaxSteps).coerceIn(1, 12),
            confirmHighRisk = confirmHighRiskOverride ?: s.universalVisionAgentConfirmHighRisk,
            blockedPackages = s.universalVisionAgentBlockedPackages,
            stepDelayMs = 0L,
            dynamicSettle = true,
            settlePollMs = 0L,
            maxOpenAppWaitMs = 2_200L,
            fastLaunchTargetApp = effectiveTargetApp,
            verifyGoal = verifyGoal,
            draftSpec = draftSpec,
            pcAvailable = host.isHubConfigured(),
        )
        val adapter = AndroidAgentEnvironmentAdapter(
            context = host.application,
            assistantRepo = host.assistantRepo,
            runtimeContextProvider = { host.currentRuntimeContext(goal) },
            showTapHighlight = s.showTapHighlight,
            visualAppLaunchEnabled = s.agentCursorVisualAppLaunch,
            fastDirectAppLaunch = true,
            keepCursorPinnedOnExit = { orchestrator.hasQueuedScreenTask() },
            onPcDelegate = { action, paramsJson ->
                if (!host.isHubConfigured()) {
                    AgentPcDelegateResult(false, "PC VYOM Hub is not connected.")
                } else {
                    val (ok, summary) = host.sendAgentPcCommand(action, paramsJson)
                    AgentPcDelegateResult(ok, summary)
                }
            },
            onSpeak = { msg ->
                val needsReply = isAwaitingAnyPermission()
                host.speak(msg, needsReply || host.currentSettings().autoListenAfterReply)
            },
        )
        return UniversalVisionAgentEngine.runMission(
            goal = goal,
            config = config,
            adapter = adapter,
            isPcInitiated = isPcInitiated,
            onStepUpdate = onStepUpdate,
        )
    }

    fun confirmHighRiskAction() {
        AgentCursorController.clearPermissionPrompt()
        UniversalVisionAgentEngine.resolveConfirmation(true)
    }

    fun rejectHighRiskAction() {
        AgentCursorController.clearPermissionPrompt()
        UniversalVisionAgentEngine.resolveConfirmation(false)
    }

    fun answerQuestion(answer: String) {
        val clean = answer.trim()
        if (clean.isEmpty()) return
        host.appendTranscript("You (Agent Reply): $clean")
        UniversalVisionAgentEngine.resolveUserQuestion(clean)
    }

    fun cancelMission(speakNotice: Boolean = true) {
        val wasRunning = UniversalVisionAgentEngine.state.value.isRunning ||
            orchestrator.hasActiveScreenTask()
        ScreenControlBus.abortAll()
        AgentCursorController.clearPermissionPrompt()
        UniversalVisionAgentEngine.requestCancel()
        orchestrator.cancelScreenTasks()
        if (wasRunning && speakNotice) {
            host.speak("Vision agent stopped.", host.currentSettings().autoListenAfterReply)
        }
    }

    fun dismissMissionCard() {
        UniversalVisionAgentEngine.clearCompletedState()
    }

    fun isAwaitingAnyPermission(): Boolean {
        val st = host.currentUiState()
        val mission = UniversalVisionAgentEngine.state.value
        return (mission.isRunning &&
            (mission.status == AgentMissionStatus.AWAITING_CONFIRMATION ||
                mission.status == AgentMissionStatus.AWAITING_USER_INPUT)) ||
            st.pendingSendConfirmationPrompt != null ||
            st.pendingPlayStoreApp != null
    }

    fun syncCursorPermissionPrompt() {
        val st = host.currentUiState()
        val mission = UniversalVisionAgentEngine.state.value
        val activeCursorId = AgentCursorController.state.value.permissionPrompt?.id
        val showFloatingOnlyOutsideVyom =
            !VyomForegroundTracker.isInForeground.value && ScreenControlBus.currentService() != null
        if (!showFloatingOnlyOutsideVyom) {
            AgentCursorController.clearPermissionPrompt()
            return
        }
        when {
            mission.isRunning && mission.status == AgentMissionStatus.AWAITING_CONFIRMATION -> {
                val id = "agent_${mission.missionId}_${mission.currentStep}"
                if (activeCursorId != id) {
                    val title = if (mission.pendingPermissionApp.isNotBlank()) {
                        "ALLOW · ${mission.pendingPermissionApp.uppercase(Locale.US)}"
                    } else {
                        "PERMIT?"
                    }
                    AgentCursorController.showPermissionPrompt(
                        id = id,
                        title = title,
                        allowLabel = "ALLOW",
                        denyLabel = "CANCEL",
                        targetLabel = mission.pendingPermissionTarget,
                        contentPreview = mission.pendingPermissionContent,
                        onAllow = { confirmHighRiskAction() },
                        onDeny = { rejectHighRiskAction() },
                    )
                }
            }
            st.pendingSendConfirmationPrompt != null -> {
                val id = "send_${st.pendingSendConfirmationPrompt.hashCode()}"
                if (activeCursorId != id) {
                    AgentCursorController.showPermissionPrompt(
                        id = id,
                        title = "ALLOW SEND?",
                        allowLabel = "ALLOW",
                        denyLabel = "CANCEL",
                        targetLabel = "",
                        contentPreview = st.pendingSendConfirmationPrompt,
                        onAllow = { host.confirmPendingSendAction() },
                        onDeny = { host.dismissPendingSendConfirmation(true) },
                    )
                }
            }
            st.pendingPlayStoreApp != null -> {
                val app = st.pendingPlayStoreApp
                val id = "playstore_${app.lowercase(Locale.US)}"
                if (activeCursorId != id) {
                    AgentCursorController.showPermissionPrompt(
                        id = id,
                        title = "PLAY STORE?",
                        allowLabel = "ALLOW",
                        denyLabel = "CANCEL",
                        targetLabel = app,
                        contentPreview = "",
                        onAllow = { host.confirmPendingPlayStoreDownload() },
                        onDeny = { host.dismissPendingPlayStoreDownload(true) },
                    )
                }
            }
            else -> {
                AgentCursorController.clearPermissionPrompt()
            }
        }
    }
}
