package com.example.agent

import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.live.LiveMessageSender
import com.example.system.ConsoleEntryKind
import com.example.voice.EpisodicCategory
import com.example.voice.QueryRoute
import com.example.voice.SpeechTextChunker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Executes multi-lane compound plans ([ApiRoutingResult.decisions] with size > 1) and
 * deterministic multi-subtask Android splits across [MultitaskOrchestrator], awaiting all
 * deferred outcomes (including [TaskLane.SCREEN_AGENT]) for final verification reporting.
 */
class VyomCompoundExecutor(
    private val host: VyomTurnHost,
    private val runPcDecision: suspend (ApiRouteDecision, String) -> MultitaskOrchestrator.TaskExecutionResult,
    private val mergedMemoryProvider: () -> List<String>,
    private val mapApiDeviceCommand: (String, String) -> LocalDeviceCommand? = { _, _ -> null },
    private val buildDraftSpec: (ApiRouteDecision, Boolean, String) -> AgentDraftSpec? = { _, _, _ -> null },
) {
    fun executeCompoundRouting(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        effectiveRouting: ApiRoutingResult,
        alreadyLoggedUser: Boolean,
    ) {
        if (!alreadyLoggedUser) {
            host.appendTranscriptLine("You: $rawUtterance")
            host.recordConsoleEntry(inputKind, rawUtterance)
            host.appendLiveMessage(LiveMessageSender.USER, rawUtterance, isVoice)
        }
        val autoResume = host.currentUiState().settings.autoListenAfterReply
        val ack = effectiveRouting.spokenAcknowledgment.ifBlank {
            "Planning ${effectiveRouting.decisions.size} steps across " +
                "${effectiveRouting.decisions.map { it.route.badgeLabel }.distinct().joinToString(" & ")}."
        }
        host.updateUiState { it.copy(lastRouteBadge = "AGENT · PLAN") }
        host.speakLocalReply(ack, autoResume)

        val stepDeferreds = mutableListOf<Pair<String, CompletableDeferred<MultitaskOrchestrator.TaskExecutionResult>>>()
        val sNow = host.currentUiState().settings

        for (decision in effectiveRouting.decisions) {
            when (decision.route) {
                ApiRouteDecisionType.PC_CONTROL -> {
                    val label = "PC: ${decision.intent.ifBlank { decision.pcAction }.take(26)}"
                    val done = CompletableDeferred<MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    host.missionCoordinator.orchestrator.enqueueTask(
                        title = label,
                        originalUtterance = decision.intent.ifBlank { rawUtterance },
                        lane = TaskLane.PC_HUB,
                    ) { _ ->
                        runPcDecision(decision, rawUtterance).also { done.complete(it) }
                    }
                }

                ApiRouteDecisionType.ANDROID_CONTROL -> {
                    val goal = decision.androidGoal.ifBlank { decision.intent.ifBlank { rawUtterance } }
                    val apiDeviceCmd = mapApiDeviceCommand(decision.deviceCommand, decision.deviceParam)
                    val openOnlyAppCmd = if (decision.actionType == "OPEN_APP" &&
                        decision.appName.isNotBlank() &&
                        decision.target.isBlank() &&
                        decision.text.isBlank() &&
                        decision.androidGoal.isBlank() &&
                        !decision.permissionNeeded
                    ) {
                        LocalDeviceCommand.OpenApp(decision.appName)
                    } else null
                    val localParsed = apiDeviceCmd ?: openOnlyAppCmd ?: if (!effectiveRouting.usedApi) {
                        VoiceDeviceCommandHandler.parse(
                            rawUtterance = decision.intent.ifBlank { rawUtterance },
                            whatsappMacroEnabled = sNow.whatsappMacroEnabled,
                            youtubeMacroEnabled = sNow.youtubeMacroEnabled,
                            genericSearchMacroEnabled = sNow.genericAppSearchMacroEnabled,
                        )
                    } else null
                    val label = decision.intent.take(28).ifBlank { decision.appName.ifBlank { "Android Action" } }
                    val done = CompletableDeferred<MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    if (localParsed != null && host.isSkillEnabledForCommand(localParsed) &&
                        decision.androidGoal.isBlank() &&
                        decision.actionType !in setOf("DRAFT_AND_SEND", "UI_AUTOMATION")
                    ) {
                        host.missionCoordinator.orchestrator.enqueueTask(
                            title = label,
                            originalUtterance = decision.intent.ifBlank { rawUtterance },
                            lane = TaskLane.SYSTEM,
                        ) { _ ->
                            host.executeLocalDeviceCommand(localParsed)
                            MultitaskOrchestrator.TaskExecutionResult(true, "Executed ${decision.intent.take(24)}")
                                .also { done.complete(it) }
                        }
                    } else {
                        val draftSpec = buildDraftSpec(decision, effectiveRouting.requiresSendConfirmation, goal)
                        val fastApp = decision.appName.ifBlank {
                            AgentSafetyGuard.extractFastLaunchAppFromGoal(goal).orEmpty()
                        }.ifBlank { null }
                        host.missionCoordinator.startMission(
                            goal = goal,
                            isPcInitiated = false,
                            queueTitle = (fastApp ?: goal).take(30),
                            fallbackAppName = fastApp,
                            fallbackSearchQuery = decision.target.takeIf { it.isNotBlank() },
                            verifyGoal = effectiveRouting.verifyGoal,
                            draftSpec = draftSpec,
                            onCompleted = { done.complete(it) },
                        )
                    }
                }

                ApiRouteDecisionType.MEMORY_RECALL -> {
                    val label = if (decision.memoryAction == "SAVE") "Save memory" else "Recall memory"
                    val done = CompletableDeferred<MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    host.missionCoordinator.orchestrator.enqueueTask(
                        title = label,
                        originalUtterance = decision.intent.ifBlank { rawUtterance },
                        lane = TaskLane.AI,
                    ) { _ ->
                        if (decision.memoryAction == "SAVE") {
                            val fact = decision.memoryContent.ifBlank { decision.intent.ifBlank { rawUtterance } }
                            val ok = host.addManualEpisodicMemory(fact, category = EpisodicCategory.FACT)
                            if (ok) host.saveSharedMemory(fact)
                            MultitaskOrchestrator.TaskExecutionResult(
                                ok,
                                if (ok) "Saved: ${fact.take(40)}" else "Skipped sensitive data",
                            ).also { done.complete(it) }
                        } else {
                            if (host.isHubConfigured()) host.refreshHubContextBeforeOutput()
                            val notes = mergedMemoryProvider()
                            val msg = if (notes.isEmpty()) "Memory bank is empty." else notes.take(5).joinToString("; ")
                            host.speakLocalReply(msg, host.currentUiState().settings.autoListenAfterReply)
                            MultitaskOrchestrator.TaskExecutionResult(true, msg.take(80)).also { done.complete(it) }
                        }
                    }
                }

                ApiRouteDecisionType.BROWSING -> {
                    val query = decision.searchQuery.ifBlank { decision.intent.ifBlank { rawUtterance } }
                    val label = "Browse: ${query.take(24)}"
                    val done = CompletableDeferred<MultitaskOrchestrator.TaskExecutionResult>()
                    stepDeferreds += label to done
                    val taskRoute = if (effectiveRouting.thinkingDepth == ThinkingDepth.DEEP) {
                        QueryRoute.COMPLEX
                    } else {
                        host.buildBrowsingRoutingDecision(query).route
                    }
                    val taskLevel = effectiveRouting.thinkingDepth.thinkingLevelName
                    val taskGround = effectiveRouting.needsSearchGrounding || !effectiveRouting.usedApi
                    host.missionCoordinator.orchestrator.enqueueTask(
                        title = label,
                        originalUtterance = query,
                        lane = TaskLane.AI,
                    ) { _ ->
                        try {
                            val connectorOutcome = host.connectorDispatcher.resolveSuspend(
                                decision = decision,
                                rawUtterance = rawUtterance,
                                fallbackQuery = query,
                                allowDirectSendReply = false,
                            )
                            val connectorContext = when (connectorOutcome) {
                                ConnectorResolution.NotApplicable -> ""
                                is ConnectorResolution.RequiresMcpConfirmation -> ""
                                is ConnectorResolution.Failed -> {
                                    host.speakLocalReply(
                                        connectorOutcome.message,
                                        host.currentUiState().settings.autoListenAfterReply,
                                    )
                                    return@enqueueTask MultitaskOrchestrator.TaskExecutionResult(
                                        false,
                                        connectorOutcome.message,
                                    ).also { done.complete(it) }
                                }
                                is ConnectorResolution.DirectReply ->
                                    "\n\n[Connector Output]\n${connectorOutcome.spokenText}"
                                is ConnectorResolution.GroundedContext ->
                                    "\n\n[${connectorOutcome.contextNote}]"
                            }
                            val res = host.assistantRepo.streamReply(
                                userMessage = query + connectorContext,
                                history = host.conversationHistorySnapshot(),
                                context = host.currentRuntimeContext(query),
                                decision = host.buildBrowsingRoutingDecision(query).copy(
                                    route = taskRoute,
                                    useSearchGrounding = if (connectorContext.isNotBlank()) false else taskGround,
                                    reason = "Thinking Brain: ${effectiveRouting.thinkingDepth.badgeLabel}",
                                    thinkingLevelOverride = taskLevel,
                                ),
                                onAttemptReset = {},
                                onChunk = { _, _ -> },
                            )
                            val reply = res.text.trim('\r', '\n')
                            if (reply.isNotBlank()) {
                                host.speakLocalReply(reply, host.currentUiState().settings.autoListenAfterReply)
                            }
                            MultitaskOrchestrator.TaskExecutionResult(true, reply.take(100).ifBlank { "Done" })
                                .also { done.complete(it) }
                        } catch (e: CancellationException) {
                            done.complete(MultitaskOrchestrator.TaskExecutionResult(false, "Cancelled"))
                            throw e
                        } catch (e: Exception) {
                            MultitaskOrchestrator.TaskExecutionResult(false, e.localizedMessage ?: "Browsing failed.")
                                .also { done.complete(it) }
                        }
                    }
                }
            }
        }

        awaitVerificationSummary(stepDeferreds, effectiveRouting.verifyGoal)
        host.rearmMicIfContinuous()
    }

    fun enqueuePlannedSubtasks(
        subtasks: List<PlannedSubtask>,
        verifyGoal: String,
        thinkingDepth: ThinkingDepth,
        needsSearchGrounding: Boolean,
        acknowledgment: String = "",
    ) {
        val decisions = subtasks.map { sub ->
            when (sub.lane) {
                TaskLane.PC_HUB -> ApiRouteDecision(
                    route = ApiRouteDecisionType.PC_CONTROL,
                    intent = sub.instruction,
                )
                TaskLane.SCREEN_AGENT, TaskLane.SYSTEM -> ApiRouteDecision(
                    route = ApiRouteDecisionType.ANDROID_CONTROL,
                    intent = sub.instruction,
                    androidGoal = if (sub.lane == TaskLane.SCREEN_AGENT) sub.instruction else "",
                )
                TaskLane.AI -> ApiRouteDecision(
                    route = ApiRouteDecisionType.BROWSING,
                    intent = sub.instruction,
                    searchQuery = sub.instruction,
                )
            }
        }
        executeCompoundRouting(
            rawUtterance = subtasks.firstOrNull()?.instruction.orEmpty(),
            isVoice = false,
            inputKind = ConsoleEntryKind.TEXT_INPUT,
            effectiveRouting = ApiRoutingResult(
                primaryRoute = decisions.firstOrNull()?.route ?: ApiRouteDecisionType.ANDROID_CONTROL,
                decisions = decisions,
                reasoning = "Unified compound subtask dispatch.",
                spokenAcknowledgment = acknowledgment,
                usedApi = false,
                thinkingDepth = thinkingDepth,
                needsSearchGrounding = needsSearchGrounding,
                verifyGoal = verifyGoal,
            ),
            alreadyLoggedUser = true,
        )
    }

    private fun awaitVerificationSummary(
        stepDeferreds: List<Pair<String, CompletableDeferred<MultitaskOrchestrator.TaskExecutionResult>>>,
        verifyGoal: String,
    ) {
        if (stepDeferreds.isEmpty()) return
        host.scope.launch {
            val outcomes = stepDeferreds.map { (label, deferred) ->
                val res = withTimeoutOrNull(60_000L) {
                    deferred.await()
                } ?: MultitaskOrchestrator.TaskExecutionResult(
                    ok = false,
                    summary = "Timed out or cancelled before completing.",
                )
                label to res
            }
            val summary = VyomApiIntentRouter.buildVerificationSummary(
                outcomes = outcomes,
                verifyGoal = verifyGoal,
            )
            host.updateUiState { cur ->
                cur.copy(
                    lastRouteBadge = "AGENT · VERIFY",
                    lastPipelineTrace = cur.lastPipelineTrace?.copy(outputSummary = summary),
                )
            }
            host.appendLiveMessage(LiveMessageSender.SYSTEM, summary, viaVoice = false)
        }
    }
}
