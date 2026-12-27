package com.example.agent

import com.example.accessibility.AgentCursorController
import com.example.admin.VoiceDeviceCommandHandler
import com.example.hub.VyomCommandRegistry
import com.example.live.LiveMessageSender
import com.example.macro.CustomAppMacrosCodec
import com.example.system.ConsoleEntryKind
import com.example.system.JarvisRoutinesCodec
import com.example.system.RespectEtiquetteEngine
import com.example.voice.EpisodicCategory
import com.example.voice.PipelineStage
import com.example.voice.QueryRoute
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/**
 * Single unified Plan -> Execution engine for resolved [ApiRoutingResult] plans.
 * Delegates compound multi-lane plans to [VyomCompoundExecutor] and keeps all single-route
 * execution paths (PC_CONTROL, ANDROID_CONTROL, MEMORY_RECALL, BROWSING) modular and duplicate-free.
 */
class VyomPlanExecutor(
    private val host: VyomTurnHost,
) {
    private val compoundExecutor = VyomCompoundExecutor(
        host = host,
        runPcDecision = ::runPcDecisionSuspend,
        mergedMemoryProvider = ::buildMergedMemoryList,
    )

    fun buildMergedMemoryList(): List<String> {
        val state = host.currentUiState()
        val hubMemories = if (host.isHubConfigured()) host.getSharedMemories() else emptyList()
        return (hubMemories + state.savedNotes + state.episodicMemories.map { it.fact })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun executeRoutingPlan(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        routing: ApiRoutingResult,
        alreadyLoggedUser: Boolean,
        forceMobileLocal: Boolean = false,
        skipSendConfirm: Boolean = false,
    ) {
        if (routing.needsClarification) {
            host.pendingClarificationOriginalInput = rawUtterance
            val question = routing.clarifyingQuestion
            logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
            updateRouteTrace(
                routeBadge = routing.toRouteBadge(),
                rawUtterance = rawUtterance,
                intentLabel = "CLARIFY",
                engineLabel = if (routing.usedApi) "Thinking Brain (${routing.modelUsed.ifBlank { "gemini" }})" else "4-Route Local Fallback",
                outputSummary = question,
            )
            host.speakLocalReply(question, host.currentUiState().settings.autoListenAfterReply)
            return
        }

        if (!skipSendConfirm && routing.requiresSendConfirmation) {
            val verifyPrompt = routing.normalizedConfirmationPrompt(rawUtterance)
            logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
            host.pendingSendConfirmAction = {
                executeRoutingPlan(
                    rawUtterance = rawUtterance,
                    isVoice = isVoice,
                    inputKind = inputKind,
                    routing = routing,
                    alreadyLoggedUser = true,
                    forceMobileLocal = forceMobileLocal,
                    skipSendConfirm = true,
                )
            }
            host.updateUiState { st ->
                st.copy(
                    pendingSendConfirmationPrompt = verifyPrompt,
                    lastRouteBadge = "VERIFY · SEND",
                    lastPipelineTrace = buildTurnTrace(
                        state = st,
                        rawInput = rawUtterance,
                        intentLabel = "VERIFY SEND",
                        engineLabel = if (routing.usedApi) "Thinking Brain Safety Gate" else "Local Safety Gate",
                        outputSummary = verifyPrompt,
                    ),
                )
            }
            host.missionCoordinator.syncCursorPermissionPrompt()
            host.speakLocalReply(verifyPrompt, resumeListeningAfter = true)
            return
        }

        val effectiveDecisions = if (forceMobileLocal) {
            routing.decisions.map { d ->
                if (d.route == ApiRouteDecisionType.PC_CONTROL) d.copy(route = ApiRouteDecisionType.ANDROID_CONTROL, pcAction = "") else d
            }
        } else routing.decisions
        val effectivePrimary = if (forceMobileLocal && routing.primaryRoute == ApiRouteDecisionType.PC_CONTROL) {
            ApiRouteDecisionType.ANDROID_CONTROL
        } else {
            routing.primaryRoute
        }
        val effectiveRouting = routing.copy(primaryRoute = effectivePrimary, decisions = effectiveDecisions)
        val routeBadge = if (forceMobileLocal) "PC CTRL · MOBILE" else effectiveRouting.toRouteBadge()
        val intentLabel = when {
            forceMobileLocal -> "MOBILE OVERRIDE"
            effectiveRouting.primaryRoute == ApiRouteDecisionType.PC_CONTROL -> "PC ROUTE"
            effectiveRouting.primaryRoute == ApiRouteDecisionType.MEMORY_RECALL -> "MEMORY ROUTE"
            effectiveRouting.primaryRoute == ApiRouteDecisionType.ANDROID_CONTROL -> "ANDROID ROUTE"
            else -> "BROWSING ROUTE"
        }
        val isPcConfigured = host.isHubConfigured()
        val isPcOnline = host.isPcOnline()
        val engineDesc = when {
            forceMobileLocal -> "Mobile Override (Backend Bypassed)"
            effectiveRouting.primaryRoute == ApiRouteDecisionType.PC_CONTROL && !isPcConfigured ->
                "VYOM Cloud Hub (Not Configured)"
            effectiveRouting.primaryRoute == ApiRouteDecisionType.PC_CONTROL && !isPcOnline ->
                "VYOM Cloud Hub (PC Offline)"
            effectiveRouting.usedApi -> "API Router (${effectiveRouting.modelUsed.ifBlank { "gemini" }})"
            else -> "4-Route Local Fallback"
        }

        val needsSync = !forceMobileLocal && effectiveRouting.decisions.any {
            it.route == ApiRouteDecisionType.PC_CONTROL ||
                it.route == ApiRouteDecisionType.MEMORY_RECALL
        }
        if (needsSync && !host.activeTurnSyncToBackend) {
            host.activeTurnSyncToBackend = true
            host.recordHubUserInput(rawUtterance)
        }

        updateRouteTrace(
            routeBadge = routeBadge,
            rawUtterance = rawUtterance,
            intentLabel = intentLabel,
            engineLabel = engineDesc,
            outputSummary = if (forceMobileLocal) {
                "Mobile override suffix detected; kept strictly on phone."
            } else {
                effectiveRouting.reasoning.ifBlank { routeBadge }
            },
        )

        if (effectiveRouting.decisions.size == 1) {
            executeSingleRouteDecision(
                single = effectiveRouting.decisions.first(),
                rawUtterance = rawUtterance,
                isVoice = isVoice,
                inputKind = inputKind,
                effectiveRouting = effectiveRouting,
                originalRouting = routing,
                routeBadge = routeBadge,
                alreadyLoggedUser = alreadyLoggedUser,
                forceMobileLocal = forceMobileLocal,
                skipSendConfirm = skipSendConfirm,
            )
            return
        }

        compoundExecutor.executeCompoundRouting(rawUtterance, isVoice, inputKind, effectiveRouting, alreadyLoggedUser)
    }

    private fun executeSingleRouteDecision(
        single: ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        effectiveRouting: ApiRoutingResult,
        originalRouting: ApiRoutingResult,
        routeBadge: String,
        alreadyLoggedUser: Boolean,
        forceMobileLocal: Boolean,
        skipSendConfirm: Boolean,
    ) {
        when (single.route) {
            ApiRouteDecisionType.PC_CONTROL ->
                executeSinglePcDecision(single, rawUtterance, isVoice, inputKind, alreadyLoggedUser)

            ApiRouteDecisionType.MEMORY_RECALL ->
                executeSingleMemoryDecision(single, rawUtterance, isVoice, inputKind, alreadyLoggedUser, routeBadge)

            ApiRouteDecisionType.ANDROID_CONTROL ->
                executeSingleAndroidDecision(single, rawUtterance, isVoice, inputKind, alreadyLoggedUser, effectiveRouting.verifyGoal)

            ApiRouteDecisionType.BROWSING -> {
                val searchPrompt = single.searchQuery.ifBlank { single.intent.ifBlank { rawUtterance } }
                val mcpConfirmPrompt = host.connectorDispatcher.checkSingleRouteMcpConfirmation(single, rawUtterance, skipSendConfirm)
                if (mcpConfirmPrompt != null) {
                    logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
                    host.pendingSendConfirmAction = {
                        executeRoutingPlan(rawUtterance, isVoice, inputKind, originalRouting, true, forceMobileLocal, true)
                    }
                    host.updateUiState { it.copy(pendingSendConfirmationPrompt = mcpConfirmPrompt, lastRouteBadge = "VERIFY · MCP") }
                    host.missionCoordinator.syncCursorPermissionPrompt()
                    host.speakLocalReply(mcpConfirmPrompt, resumeListeningAfter = true)
                    return
                }
                logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
                if (host.connectorDispatcher.dispatchSingleRouteIfApplicable(single, rawUtterance, searchPrompt, effectiveRouting)) return

                val deepOverride = if (effectiveRouting.thinkingDepth == ThinkingDepth.DEEP) QueryRoute.COMPLEX else null
                val useGrounding = if (effectiveRouting.usedApi) effectiveRouting.needsSearchGrounding else effectiveRouting.needsSearchGrounding || effectiveRouting.thinkingDepth == ThinkingDepth.QUICK
                val displayBadge = if (effectiveRouting.usedApi) effectiveRouting.toThinkingBadge() else routeBadge
                host.sendQueryToAi(
                    transcriptDisplay = rawUtterance,
                    aiPrompt = searchPrompt,
                    forceSearchGrounding = useGrounding,
                    routeBadgeOverride = displayBadge,
                    skipUserLog = true,
                    routeTierOverride = deepOverride,
                    thinkingLevelOverride = effectiveRouting.thinkingDepth.thinkingLevelName,
                )
            }
        }
    }

    suspend fun runPcDecisionSuspend(
        decision: ApiRouteDecision,
        rawUtterance: String,
    ): MultitaskOrchestrator.TaskExecutionResult {
        if (!host.isHubConfigured()) {
            return MultitaskOrchestrator.TaskExecutionResult(
                false,
                "To control your PC, add VYOM_SECRET in Settings under VYOM Cloud Hub.",
            )
        }
        if (!host.isPcOnline()) {
            return MultitaskOrchestrator.TaskExecutionResult(
                false,
                "PC is offline. Connect PC VYOM to control your computer.",
            )
        }
        val effectiveIntent = decision.intent.ifBlank { rawUtterance }
        if (decision.pcAction.isNotBlank() && decision.pcAction != "ask_vyom") {
            val paramsObj = runCatching { JSONObject(decision.pcParamsJson) }.getOrDefault(JSONObject())
            val (ok, summary) = host.sendDirectPcCommand(decision.pcAction, paramsObj)
            return MultitaskOrchestrator.TaskExecutionResult(ok, summary.ifBlank { "Executed ${decision.pcAction}" })
        }
        val direct = VyomCommandRegistry.parseDirectPcAction(effectiveIntent)
        if (direct != null) {
            val (ok, summary) = host.sendDirectPcCommand(direct.action, direct.params)
            return MultitaskOrchestrator.TaskExecutionResult(ok, summary.ifBlank { direct.summary })
        }
        val (ok, summary) = host.sendAgentPcCommand(
            "ask_vyom",
            JSONObject().put("prompt", effectiveIntent).toString(),
        )
        return MultitaskOrchestrator.TaskExecutionResult(ok, summary)
    }

    private fun executeSinglePcDecision(
        decision: ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        alreadyLoggedUser: Boolean,
    ) {
        logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
        val effectiveIntent = decision.intent.ifBlank { rawUtterance }
        val directAction = if (decision.pcAction.isNotBlank() && decision.pcAction != "ask_vyom") {
            null
        } else {
            VyomCommandRegistry.parseDirectPcAction(effectiveIntent)
        }
        val hasDirectPc = (decision.pcAction.isNotBlank() && decision.pcAction != "ask_vyom") || directAction != null
        if (hasDirectPc && host.isHubConfigured() && host.isPcOnline()) {
            val badge = directAction?.badge ?: "PC · ${decision.pcAction.uppercase(Locale.US)}"
            AgentCursorController.showTransientAction(badge)
            host.scope.launch {
                val res = runPcDecisionSuspend(decision, rawUtterance)
                val spoken = if (res.ok) res.summary else "Failed to execute on PC: ${res.summary}"
                host.speakLocalReply(spoken, host.currentUiState().settings.autoListenAfterReply)
            }
            return
        }
        if (!host.isHubConfigured() || !host.isPcOnline()) {
            val offlineMsg = if (!host.isHubConfigured()) {
                "To control your PC, add VYOM_SECRET in Settings under VYOM Cloud Hub."
            } else {
                "PC is offline. Connect PC VYOM to control your computer."
            }
            host.speakLocalReply(offlineMsg, host.currentUiState().settings.autoListenAfterReply)
            return
        }
        host.sendQueryToAi(
            transcriptDisplay = rawUtterance,
            aiPrompt = effectiveIntent,
            routeBadgeOverride = "API · PC",
            skipUserLog = true,
        )
    }

    private fun executeSingleAndroidDecision(
        decision: ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        alreadyLoggedUser: Boolean,
        verifyGoal: String,
    ) {
        val state = host.currentUiState()
        val effectiveIntent = decision.intent.ifBlank { rawUtterance }
        if (state.settings.routinesEnabled) {
            val matchedRoutine = JarvisRoutinesCodec.findMatchingRoutine(effectiveIntent, state.routines)
            if (matchedRoutine != null) {
                logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
                host.executeRoutine(matchedRoutine)
                return
            }
            if (state.settings.screenControlEnabled) {
                val customMacro = CustomAppMacrosCodec.findMatchingMacro(effectiveIntent, state.settings.customAppMacros)
                if (customMacro != null) {
                    logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
                    host.executeAppMacro(customMacro)
                    return
                }
            }
        }

        if (decision.androidGoal.isNotBlank() || AgenticTaskPlanner.shouldRouteToMultitaskPlanner(effectiveIntent)) {
            logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
            val resolvedDirectGoal = decision.androidGoal.trim()
            if (resolvedDirectGoal.isNotBlank()) {
                val fastTargetApp = AgentSafetyGuard.extractFastLaunchAppFromGoal(resolvedDirectGoal)
                host.speakLocalReply(
                    "Starting live cursor: ${resolvedDirectGoal.take(40)}",
                    state.settings.autoListenAfterReply,
                )
                host.missionCoordinator.startMission(
                    goal = resolvedDirectGoal,
                    isPcInitiated = false,
                    queueTitle = resolvedDirectGoal.take(30),
                    fallbackAppName = fastTargetApp,
                    verifyGoal = verifyGoal,
                )
                return
            }

            val fastPlan = AgenticTaskPlanner.parseFastCompoundPlan(effectiveIntent)
            val firstSub = fastPlan?.subtasks?.firstOrNull()
            if (fastPlan != null && fastPlan.subtasks.size > 1) {
                compoundExecutor.enqueuePlannedSubtasks(
                    subtasks = fastPlan.subtasks,
                    verifyGoal = verifyGoal,
                    thinkingDepth = ThinkingDepth.QUICK,
                    needsSearchGrounding = false,
                    acknowledgment = fastPlan.acknowledgment,
                )
            } else {
                val goal = firstSub?.instruction ?: effectiveIntent
                host.speakLocalReply(
                    fastPlan?.acknowledgment ?: "Starting live cursor: ${goal.take(40)}",
                    state.settings.autoListenAfterReply,
                )
                host.missionCoordinator.startMission(
                    goal = goal,
                    isPcInitiated = false,
                    queueTitle = firstSub?.title ?: goal.take(30),
                    fallbackAppName = firstSub?.targetApp?.ifBlank { null }
                        ?: AgentSafetyGuard.extractFastLaunchAppFromGoal(goal),
                    fallbackSearchQuery = firstSub?.searchQuery?.ifBlank { null },
                    verifyGoal = verifyGoal,
                )
            }
            return
        }

        val sNow = state.settings
        val localCmd = VoiceDeviceCommandHandler.parse(
            rawUtterance = effectiveIntent,
            whatsappMacroEnabled = sNow.whatsappMacroEnabled,
            youtubeMacroEnabled = sNow.youtubeMacroEnabled,
            genericSearchMacroEnabled = sNow.genericAppSearchMacroEnabled,
        )
        if (localCmd != null && host.isSkillEnabledForCommand(localCmd)) {
            logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
            host.executeLocalDeviceCommand(localCmd)
            return
        }

        logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
        host.sendQueryToAi(
            transcriptDisplay = rawUtterance,
            aiPrompt = effectiveIntent,
            routeBadgeOverride = "API · ANDROID",
            skipUserLog = true,
        )
    }

    private fun executeSingleMemoryDecision(
        decision: ApiRouteDecision,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        alreadyLoggedUser: Boolean,
        routeBadge: String,
    ) {
        val state = host.currentUiState()
        val title = RespectEtiquetteEngine.effectiveHonorific(state.settings.etiquette)
        if (decision.memoryAction == "SAVE") {
            logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
            val fact = decision.memoryContent.ifBlank { decision.intent.ifBlank { rawUtterance } }
            val savedOk = host.addManualEpisodicMemory(fact, category = EpisodicCategory.FACT)
            if (savedOk) host.saveSharedMemory(fact)
            val confirm = if (savedOk) {
                "Got it, $title. I'll remember that $fact."
            } else {
                "For your security, I won't store sensitive credentials or secrets, $title."
            }
            host.speakLocalReply(confirm, state.settings.autoListenAfterReply)
            return
        }

        if (state.isEffectivelyOffline || !VyomApiIntentRouter.isFirebaseReady()) {
            logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
            val notes = buildMergedMemoryList()
            val msg = if (notes.isEmpty()) {
                "Your personal memory bank is currently empty."
            } else {
                "You asked me to remember ${notes.size} " +
                    (if (notes.size == 1) "item: " else "items: ") +
                    notes.joinToString(". ")
            }
            host.speakLocalReply(msg, state.settings.autoListenAfterReply)
            return
        }

        logUserIfNeeded(alreadyLoggedUser, rawUtterance, isVoice, inputKind)
        host.scope.launch {
            if (host.isHubConfigured()) host.refreshHubContextBeforeOutput()
            val merged = buildMergedMemoryList()
            val memoryBlock = if (merged.isEmpty()) {
                "No saved memories found yet on mobile or PC."
            } else {
                "Merged mobile + PC synced memories:\n" + merged.joinToString("\n") { "- $it" }
            }
            host.sendQueryToAi(
                transcriptDisplay = rawUtterance,
                aiPrompt = decision.memoryContent.ifBlank { rawUtterance },
                forceSearchGrounding = false,
                routeBadgeOverride = routeBadge,
                extraContextNote = memoryBlock,
                skipUserLog = true,
            )
        }
    }

    private fun logUserIfNeeded(
        alreadyLoggedUser: Boolean,
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
    ) {
        if (alreadyLoggedUser) return
        host.appendTranscriptLine("You: $rawUtterance")
        host.recordConsoleEntry(inputKind, rawUtterance)
        host.appendLiveMessage(LiveMessageSender.USER, rawUtterance, isVoice)
    }

    private fun updateRouteTrace(
        routeBadge: String,
        rawUtterance: String,
        intentLabel: String,
        engineLabel: String,
        outputSummary: String,
    ) {
        host.updateUiState { st ->
            st.copy(
                lastRouteBadge = routeBadge,
                lastPipelineTrace = buildTurnTrace(
                    state = st,
                    rawInput = rawUtterance,
                    intentLabel = intentLabel,
                    engineLabel = engineLabel,
                    outputSummary = outputSummary,
                    stages = listOf(PipelineStage.INPUT, PipelineStage.MEMORY, PipelineStage.OUTPUT),
                ),
            )
        }
    }
}
