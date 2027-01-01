package com.example.agent

import com.example.admin.VoiceDeviceCommandHandler
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomHubViewModel
import com.example.live.LiveMessageSender
import com.example.system.ConsoleEntryKind
import com.example.system.DocumentStudyEngine
import com.example.system.RespectEtiquetteEngine
import com.example.voice.AutoCorrectResult
import com.example.voice.EpisodicCategory
import com.example.voice.LiveVoiceRecoveryPolicy
import com.example.voice.PermissionVoicePolicy
import com.example.voice.PipelineIntent
import com.example.voice.PipelineStage
import com.example.voice.WakeWordMatcher
import com.example.voice.ZioRequestPipeline

enum class UnifiedTurnPath {
    SESSION_INTERCEPT,
    SAFETY_CONFIRM_GATE,
    DIRECT_PC,
    CURSOR_AGENT,
    STANDING_RULE,
    ATOMIC_LOCAL,
    THINKING_BRAIN,
}

/**
 * Single authoritative `Intent -> Plan -> Mission` coordinator for every user utterance
 * (voice or typed) across VYOM. Replaces overlapping ViewModel routing branches.
 */
class VyomTurnCoordinator(
    private val host: VyomTurnHost,
    planExecutor: VyomPlanExecutor,
) {
    private val brainDispatcher = VyomBrainDispatcher(host, planExecutor)

    @Volatile
    var lastResolvedPath: UnifiedTurnPath = UnifiedTurnPath.THINKING_BRAIN
        private set

    fun processUtterance(
        rawUtterance: String,
        isVoice: Boolean,
    ) {
        val autoResult = if (isVoice) {
            host.previewAutoCorrect(rawUtterance)
        } else {
            val clean = rawUtterance.trim()
            AutoCorrectResult(original = clean, corrected = clean, changed = false)
        }
        val effectiveUtterance = autoResult.corrected.ifBlank { rawUtterance.trim() }
        val uiBefore = host.currentUiState()
        val cleaned = WakeWordMatcher.stripWakePhrase(effectiveUtterance, uiBefore.settings.wakePhrase)
            .ifBlank { effectiveUtterance }

        host.updateUiState {
            it.copy(
                interim = "",
                lastUserCommand = cleaned,
                lastRawVoiceCommand = if (autoResult.changed) autoResult.original else "",
                lastCommandWasCorrected = autoResult.changed,
                lastCommandWasVoice = isVoice,
            )
        }

        val pcControlModeOn = uiBefore.pcControlModeEnabled
        val pcModeVoiceToggle = VyomCommandRegistry.parsePcControlModeToggle(cleaned)
        val isMobileOverride = pcControlModeOn &&
            pcModeVoiceToggle == null &&
            VyomCommandRegistry.hasMobileOverrideSuffix(cleaned)
        val effectiveCleaned = when {
            isMobileOverride -> VyomCommandRegistry.stripMobileOverrideSuffix(cleaned)
            pcModeVoiceToggle == null && !VyomHubViewModel.isPcTargetQuery(cleaned) ->
                VyomCommandRegistry.stripMobileTargetPhrasesFromSentence(cleaned)
            else -> cleaned
        }

        val shouldSyncThisTurn = when {
            isMobileOverride -> false
            pcModeVoiceToggle != null -> false
            pcControlModeOn -> true
            else -> host.shouldSyncToBackend(cleaned)
        }
        host.activeTurnSyncToBackend = shouldSyncThisTurn
        if (shouldSyncThisTurn) {
            host.recordHubUserInput(cleaned)
        }

        if (host.awaitingRambleSpeech) {
            host.awaitingRambleSpeech = false
            lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
            host.processRambleText(cleaned)
            return
        }

        if (host.speakingNow && LiveVoiceRecoveryPolicy.isBargeInStopPhrase(cleaned)) {
            lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
            host.bargeInLiveTurn()
            return
        }

        val inputKind = if (isVoice) ConsoleEntryKind.VOICE_INPUT else ConsoleEntryKind.TEXT_INPUT
        val matchedSwitchOff = host.matchesActiveSwitchOffWord(cleaned)
        if (matchedSwitchOff != null || WakeWordMatcher.isExitCommand(cleaned)) {
            lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
            host.appendTranscriptLine("You: $cleaned")
            host.recordConsoleEntry(inputKind, cleaned)
            val label = matchedSwitchOff ?: cleaned
            host.performSwitchOff(
                reason = "Switch-off word: \"$label\"",
                speakSignOff = uiBefore.settings.speakSwitchOffSignOff,
            )
            return
        }

        if (host.isMacroRunning()) {
            val macroNorm = PermissionVoicePolicy.normalize(cleaned)
            val waitingConfirm = uiBefore.pendingSendConfirmationPrompt != null && host.pendingSendConfirmAction == null
            if (waitingConfirm && PermissionVoicePolicy.isAllowUtterance(cleaned)) {
                lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                host.appendTranscriptLine("You: $cleaned")
                host.recordConsoleEntry(inputKind, cleaned)
                host.confirmPendingSendAction()
                return
            }
            if (macroNorm in setOf("cancel", "stop", "abort", "halt") ||
                (waitingConfirm && PermissionVoicePolicy.isDenyUtterance(cleaned))
            ) {
                lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                host.appendTranscriptLine("You: $cleaned")
                host.recordConsoleEntry(inputKind, cleaned)
                host.abortActiveMacro(true)
                return
            }
        }

        val liveMission = UniversalVisionAgentEngine.state.value
        if (liveMission.isRunning) {
            val agentNorm = PermissionVoicePolicy.normalize(cleaned)
            if (liveMission.status == AgentMissionStatus.AWAITING_CONFIRMATION) {
                if (PermissionVoicePolicy.isAllowUtterance(cleaned)) {
                    lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.missionCoordinator.confirmHighRiskAction()
                    return
                }
                if (PermissionVoicePolicy.isDenyUtterance(cleaned)) {
                    lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.missionCoordinator.rejectHighRiskAction()
                    return
                }
            } else if (liveMission.status == AgentMissionStatus.AWAITING_USER_INPUT) {
                lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                if (AgentSafetyGuard.isAgentCancelCommand(cleaned) ||
                    agentNorm in setOf("stop", "cancel", "abort", "halt")
                ) {
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.missionCoordinator.cancelMission(true)
                } else {
                    host.recordConsoleEntry(inputKind, cleaned)
                    host.appendLiveMessage(LiveMessageSender.USER, cleaned, isVoice)
                    host.missionCoordinator.answerQuestion(cleaned)
                }
                return
            }
            if (AgentSafetyGuard.isAgentCancelCommand(cleaned) ||
                agentNorm in setOf("stop", "cancel", "abort", "halt")
            ) {
                lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                logUserTranscriptOnly(inputKind, cleaned)
                host.missionCoordinator.cancelMission(true)
                return
            }
        }

        if (AgentSafetyGuard.isAgentCancelCommand(cleaned)) {
            lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
            logUserTranscriptOnly(inputKind, cleaned)
            host.speakLocalReply(
                "No autonomous agent mission is running right now.",
                uiBefore.settings.autoListenAfterReply,
            )
            return
        }

        if (pcModeVoiceToggle != null) {
            lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
            logFullUserTurn(inputKind, cleaned, isVoice)
            host.setPcControlMode(pcModeVoiceToggle, true)
            return
        }

        val activeUtterance = effectiveCleaned

        if (uiBefore.pendingPlayStoreApp != null && host.pendingSendConfirmAction == null) {
            when {
                PermissionVoicePolicy.isAllowUtterance(cleaned) -> {
                    lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.confirmPendingPlayStoreDownload()
                    return
                }
                PermissionVoicePolicy.isDenyUtterance(cleaned) -> {
                    lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.dismissPendingPlayStoreDownload(true)
                    return
                }
                else -> {
                    host.updateUiState { it.copy(pendingPlayStoreApp = null) }
                    host.missionCoordinator.syncCursorPermissionPrompt()
                }
            }
        }

        if (host.pendingSendConfirmAction != null) {
            when {
                PermissionVoicePolicy.isAllowUtterance(cleaned) -> {
                    lastResolvedPath = UnifiedTurnPath.SAFETY_CONFIRM_GATE
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.confirmPendingSendAction()
                    return
                }
                PermissionVoicePolicy.isDenyUtterance(cleaned) -> {
                    lastResolvedPath = UnifiedTurnPath.SAFETY_CONFIRM_GATE
                    logUserTranscriptOnly(inputKind, cleaned)
                    host.dismissPendingSendConfirmation(true)
                    return
                }
                else -> {
                    host.pendingSendConfirmAction = null
                    host.updateUiState { it.copy(pendingSendConfirmationPrompt = null) }
                    host.missionCoordinator.syncCursorPermissionPrompt()
                }
            }
        }

        if (AgentSafetyGuard.isOutboundMessageOrEmailCommand(activeUtterance)) {
            lastResolvedPath = UnifiedTurnPath.SAFETY_CONFIRM_GATE
            val verifyPrompt = AgentSafetyGuard.buildSendVerificationPrompt(activeUtterance)
            logFullUserTurn(inputKind, cleaned, isVoice)
            host.pendingSendConfirmAction = {
                if (pcControlModeOn && !isMobileOverride) {
                    brainDispatcher.dispatchDirectPcControl(
                        rawUtterance = cleaned,
                        isVoice = isVoice,
                        inputKind = inputKind,
                    )
                } else {
                    brainDispatcher.dispatchViaThinkingBrain(
                        rawUtterance = activeUtterance,
                        isVoice = isVoice,
                        inputKind = inputKind,
                        forceMobileLocal = isMobileOverride,
                        skipSendConfirm = true,
                    )
                }
            }
            host.updateUiState {
                it.copy(
                    pendingSendConfirmationPrompt = verifyPrompt,
                    lastRouteBadge = "VERIFY · SEND",
                )
            }
            host.missionCoordinator.syncCursorPermissionPrompt()
            host.speakLocalReply(verifyPrompt, resumeListeningAfter = true)
            return
        }

        val onlineAiFirst = !uiBefore.isEffectivelyOffline && VyomApiIntentRouter.isRouterReady()
        if (!onlineAiFirst) {
            if (pcControlModeOn && !isMobileOverride) {
                lastResolvedPath = UnifiedTurnPath.DIRECT_PC
                brainDispatcher.dispatchDirectPcControl(
                    rawUtterance = cleaned,
                    isVoice = isVoice,
                    inputKind = inputKind,
                )
                return
            }

            val requestedAgentGoal = AgentSafetyGuard.extractAgentGoalFromUtterance(activeUtterance)
            if (requestedAgentGoal != null) {
                lastResolvedPath = UnifiedTurnPath.CURSOR_AGENT
                logFullUserTurn(inputKind, cleaned, isVoice)
                host.speakLocalReply(
                    "Starting live cursor agent: $requestedAgentGoal",
                    uiBefore.settings.autoListenAfterReply,
                )
                host.missionCoordinator.startMission(goal = requestedAgentGoal, isPcInitiated = false)
                return
            }
        } else if (pcControlModeOn && !isMobileOverride) {
            lastResolvedPath = UnifiedTurnPath.DIRECT_PC
            brainDispatcher.dispatchDirectPcControl(
                rawUtterance = cleaned,
                isVoice = isVoice,
                inputKind = inputKind,
            )
            return
        }

        val routedUtterance = host.pendingClarificationOriginalInput?.let { orig ->
            host.pendingClarificationOriginalInput = null
            "$orig (clarified: $activeUtterance)"
        } ?: activeUtterance

        if (DocumentStudyEngine.state.value.quizQuestions.isNotEmpty()) {
            DocumentStudyEngine.tryEvaluateVoiceQuizAnswer(cleaned)?.let { quizFeedback ->
                lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
                logFullUserTurn(inputKind, cleaned, isVoice)
                host.speakLocalReply(quizFeedback, uiBefore.settings.autoListenAfterReply)
                return
            }
        }

        if (com.example.vyomcore.VyomDeveloperInfo.isDeveloperQuery(cleaned)) {
            lastResolvedPath = UnifiedTurnPath.SESSION_INTERCEPT
            logFullUserTurn(inputKind, cleaned, isVoice)
            host.speakLocalReply(
                com.example.vyomcore.VyomDeveloperInfo.buildDeveloperReply(cleaned),
                uiBefore.settings.autoListenAfterReply,
            )
            return
        }

        val sFast = uiBefore.settings
        val pipelineIntent = ZioRequestPipeline.parseInputIntent(
            rawText = cleaned,
            activeRules = uiBefore.standingRules,
            whatsappMacroEnabled = sFast.whatsappMacroEnabled,
            youtubeMacroEnabled = sFast.youtubeMacroEnabled,
            genericSearchMacroEnabled = sFast.genericAppSearchMacroEnabled,
            savedNotes = uiBefore.savedNotes,
            episodicFacts = uiBefore.episodicMemories.map { it.fact },
        )
        val honorific = RespectEtiquetteEngine.effectiveHonorific(sFast.etiquette)
        when (pipelineIntent) {
            is PipelineIntent.ExplicitRuleSave -> {
                lastResolvedPath = UnifiedTurnPath.STANDING_RULE
                logFullUserTurn(inputKind, cleaned, isVoice)
                val saved = host.addStandingRule(pipelineIntent.trigger, pipelineIntent.actionOrReply)
                val confirm = if (saved != null) {
                    "Rule saved${if (honorific.isNotBlank()) ", $honorific" else ""}. Whenever you say ${saved.trigger}, I will ${saved.actionOrReply}."
                } else {
                    "I couldn't save that rule because it looked empty or sensitive${if (honorific.isNotBlank()) ", $honorific" else ""}."
                }
                host.updateUiState { st ->
                    st.copy(
                        lastPipelineTrace = buildTurnTrace(
                            state = st,
                            rawInput = cleaned,
                            intentLabel = "SAVE RULE",
                            engineLabel = "Local Pipeline",
                            outputSummary = confirm,
                            stages = listOf(PipelineStage.INPUT, PipelineStage.MEMORY, PipelineStage.OUTPUT),
                            matchedRuleLabel = saved?.let { r -> "${r.trigger} -> ${r.actionOrReply}" }.orEmpty(),
                        ),
                    )
                }
                host.speakLocalReply(confirm, sFast.autoListenAfterReply)
                return
            }

            is PipelineIntent.MatchedStandingRule -> {
                lastResolvedPath = UnifiedTurnPath.STANDING_RULE
                val webhook = pipelineIntent.rule.webhookConfig
                if (webhook != null) {
                    logFullUserTurn(inputKind, cleaned, isVoice)
                    host.triggerRuleWebhook(pipelineIntent.rule, cleaned, webhook)
                    return
                }
                val cmd = pipelineIntent.deviceCommand
                if (cmd != null && host.isSkillEnabledForCommand(cmd)) {
                    logFullUserTurn(inputKind, cleaned, isVoice)
                    host.updateUiState { st ->
                        st.copy(
                            lastPipelineTrace = buildTurnTrace(
                                state = st,
                                rawInput = cleaned,
                                intentLabel = "RULE ACTION",
                                engineLabel = "Local Device Action",
                                outputSummary = "Executed rule action: ${pipelineIntent.rule.actionOrReply}",
                                stages = PipelineStage.entries,
                                customPromptApplied = sFast.applyCustomPromptEnabled && sFast.customMasterPrompt.isNotBlank(),
                                matchedRuleLabel = "${pipelineIntent.rule.trigger} -> ${pipelineIntent.rule.actionOrReply}",
                            ),
                        )
                    }
                    host.executeLocalDeviceCommand(cmd)
                    return
                }
                if (ZioRequestPipeline.isActionableRuleAction(
                        actionOrReply = pipelineIntent.rule.actionOrReply,
                        whatsappMacroEnabled = sFast.whatsappMacroEnabled,
                        youtubeMacroEnabled = sFast.youtubeMacroEnabled,
                        genericSearchMacroEnabled = sFast.genericAppSearchMacroEnabled,
                    )
                ) {
                    logFullUserTurn(inputKind, cleaned, isVoice)
                    host.updateUiState { st ->
                        st.copy(
                            lastRouteBadge = "RULE · EXEC",
                            lastPipelineTrace = buildTurnTrace(
                                state = st,
                                rawInput = cleaned,
                                intentLabel = "RULE ACTION",
                                engineLabel = "Rule Action Execution",
                                outputSummary = "Executed rule action: ${pipelineIntent.rule.actionOrReply}",
                                stages = PipelineStage.entries,
                                customPromptApplied = sFast.applyCustomPromptEnabled && sFast.customMasterPrompt.isNotBlank(),
                                matchedRuleLabel = "${pipelineIntent.rule.trigger} -> ${pipelineIntent.rule.actionOrReply}",
                            ),
                        )
                    }
                    host.executeMatchedRuleAction(pipelineIntent.rule, cleaned)
                    return
                }
                host.sendQueryToAi(transcriptDisplay = cleaned, aiPrompt = cleaned, matchedRule = pipelineIntent.rule)
                return
            }

            is PipelineIntent.ExplicitMemorySave -> {
                lastResolvedPath = UnifiedTurnPath.STANDING_RULE
                logFullUserTurn(inputKind, cleaned, isVoice)
                val savedOk = host.addManualEpisodicMemory(pipelineIntent.fact, category = EpisodicCategory.FACT)
                val confirm = if (savedOk) {
                    "Got it${if (honorific.isNotBlank()) ", $honorific" else ""}. I'll remember: ${pipelineIntent.fact}."
                } else {
                    "For your security, I won't store sensitive credentials or secrets${if (honorific.isNotBlank()) ", $honorific" else ""}."
                }
                host.speakLocalReply(confirm, sFast.autoListenAfterReply)
                return
            }

            is PipelineIntent.FastLocalCommand,
            PipelineIntent.StandardQuery,
            -> Unit
        }

        // Pure built-in commands bypass API-1 completely for instant direct execution.
        // Compound requests (built-in command + extra task) ALWAYS continue to API-1 Router.
        val hasCompoundTask = com.example.vyomcore.VyomSpeedGate.hasCompoundTask(routedUtterance)
        val isPureBuiltinDirect = !hasCompoundTask && (
            pipelineIntent is PipelineIntent.FastLocalCommand ||
                VyomApiIntentRouter.isAtomicLocalControl(routedUtterance) ||
                VyomApiIntentRouter.isSimpleDefaultCommand(routedUtterance)
            )
        if (isPureBuiltinDirect) {
            val fastCmd = (pipelineIntent as? PipelineIntent.FastLocalCommand)?.command
                ?: VoiceDeviceCommandHandler.parse(
                    rawUtterance = routedUtterance,
                    whatsappMacroEnabled = sFast.whatsappMacroEnabled,
                    youtubeMacroEnabled = sFast.youtubeMacroEnabled,
                    genericSearchMacroEnabled = sFast.genericAppSearchMacroEnabled,
                )
            if (fastCmd != null && host.isSkillEnabledForCommand(fastCmd)) {
                lastResolvedPath = UnifiedTurnPath.ATOMIC_LOCAL
                logFullUserTurn(inputKind, cleaned, isVoice)
                host.updateUiState { st ->
                    st.copy(
                        lastRouteBadge = if (isMobileOverride) "PC CTRL · MOBILE" else "FAST · BUILT-IN",
                        lastPipelineTrace = buildTurnTrace(
                            state = st,
                            rawInput = routedUtterance,
                            intentLabel = if (isMobileOverride) "MOBILE OVERRIDE" else "BUILT-IN BYPASS",
                            engineLabel = "Direct Built-In Control (No API-1)",
                            outputSummary = fastCmd::class.simpleName.orEmpty(),
                        ),
                    )
                }
                host.executeLocalDeviceCommand(fastCmd)
                return
            }
        }

        lastResolvedPath = UnifiedTurnPath.THINKING_BRAIN
        brainDispatcher.dispatchViaThinkingBrain(
            rawUtterance = routedUtterance,
            isVoice = isVoice,
            inputKind = inputKind,
            forceMobileLocal = isMobileOverride,
        )
    }

    fun dispatchDirectPcControl(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
    ) = brainDispatcher.dispatchDirectPcControl(rawUtterance, isVoice, inputKind)

    fun dispatchViaThinkingBrain(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        forceMobileLocal: Boolean = false,
        skipSendConfirm: Boolean = false,
    ) = brainDispatcher.dispatchViaThinkingBrain(
        rawUtterance = rawUtterance,
        isVoice = isVoice,
        inputKind = inputKind,
        forceMobileLocal = forceMobileLocal,
        skipSendConfirm = skipSendConfirm,
    )

    private fun logUserTranscriptOnly(inputKind: ConsoleEntryKind, cleaned: String) {
        host.appendTranscriptLine("You: $cleaned")
        host.recordConsoleEntry(inputKind, cleaned)
    }

    private fun logFullUserTurn(inputKind: ConsoleEntryKind, text: String, isVoice: Boolean) {
        host.appendTranscriptLine("You: $text")
        host.recordConsoleEntry(inputKind, text)
        host.appendLiveMessage(LiveMessageSender.USER, text, isVoice)
    }
}
