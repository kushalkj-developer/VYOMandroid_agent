package com.example.agent

import com.example.admin.LocalDeviceCommand
import com.example.live.LiveMessageSender
import com.example.macro.AppMacroRequest
import com.example.system.ConsoleEntryKind
import com.example.system.JarvisRoutine
import com.example.voice.AssistantRuntimeContext
import com.example.voice.AutoCorrectResult
import com.example.voice.EpisodicCategory
import com.example.voice.JarvisAssistantRepository
import com.example.voice.PipelineStage
import com.example.voice.PipelineTrace
import com.example.voice.QueryRoute
import com.example.voice.RoutingDecision
import com.example.voice.StandingRule
import com.example.voice.VoiceUiState
import com.google.firebase.ai.type.Content
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

/**
 * Shared host interface consumed by [VyomTurnCoordinator], [VyomPlanExecutor], and [VyomCompoundExecutor].
 */
interface VyomTurnHost {
    val scope: CoroutineScope
    val missionCoordinator: AgentMissionCoordinator
    val connectorDispatcher: VyomConnectorDispatcher
    val assistantRepo: JarvisAssistantRepository

    var thinkingNow: Boolean
    val speakingNow: Boolean
    var awaitingRambleSpeech: Boolean
    var activeTurnSyncToBackend: Boolean
    var pendingSendConfirmAction: (() -> Unit)?
    var pendingClarificationOriginalInput: String?

    fun currentUiState(): VoiceUiState
    fun updateUiState(transform: (VoiceUiState) -> VoiceUiState)
    fun isMacroRunning(): Boolean
    fun abortActiveMacro(speakNotice: Boolean)
    fun previewAutoCorrect(raw: String): AutoCorrectResult
    fun matchesActiveSwitchOffWord(transcript: String): String?
    fun performSwitchOff(reason: String, speakSignOff: Boolean)
    fun bargeInLiveTurn()
    fun processRambleText(cleaned: String)
    fun setPcControlMode(enabled: Boolean, speakNotice: Boolean): Boolean
    fun emitPcControlNotice(message: String)
    fun onPcOnlineStatusChanged(pcOnline: Boolean)
    fun isHubConfigured(): Boolean
    fun isPcOnline(): Boolean
    fun shouldSyncToBackend(rawUtterance: String): Boolean
    fun getSharedMemories(): List<String>
    fun saveSharedMemory(fact: String)
    suspend fun refreshHubContextBeforeOutput(): Boolean
    fun recordHubUserInput(raw: String)
    suspend fun sendDirectPcCommand(action: String, params: JSONObject): Pair<Boolean, String>
    suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String>
    fun appendTranscriptLine(line: String)
    fun recordConsoleEntry(kind: ConsoleEntryKind, text: String)
    fun appendLiveMessage(sender: LiveMessageSender, text: String, viaVoice: Boolean)
    fun speakLocalReply(message: String, resumeListeningAfter: Boolean)
    fun rearmMicIfContinuous()
    fun confirmPendingSendAction()
    fun dismissPendingSendConfirmation(speakNotice: Boolean)
    fun confirmPendingPlayStoreDownload()
    fun dismissPendingPlayStoreDownload(speakNotice: Boolean)
    fun addStandingRule(trigger: String, actionOrReply: String): StandingRule?
    fun triggerRuleWebhook(rule: StandingRule, commandText: String, config: com.example.system.WebhookConfig)
    fun addManualEpisodicMemory(fact: String, category: EpisodicCategory): Boolean
    fun isSkillEnabledForCommand(cmd: LocalDeviceCommand): Boolean
    fun executeLocalDeviceCommand(command: LocalDeviceCommand)
    fun executeMatchedRuleAction(rule: StandingRule, cleanedInput: String)
    fun executeRoutine(routine: JarvisRoutine)
    fun executeAppMacro(macro: AppMacroRequest.CustomMacro)
    fun recentConversationStrings(limit: Int): List<String>
    fun conversationHistorySnapshot(): List<Content>
    fun buildBrowsingRoutingDecision(rawPrompt: String): RoutingDecision
    fun currentRuntimeContext(query: String): AssistantRuntimeContext
    fun sendQueryToAi(
        transcriptDisplay: String,
        aiPrompt: String,
        matchedRule: StandingRule? = null,
        forceSearchGrounding: Boolean = false,
        routeBadgeOverride: String? = null,
        extraContextNote: String? = null,
        skipUserLog: Boolean = false,
        routeTierOverride: QueryRoute? = null,
        thinkingLevelOverride: String? = null,
    )
}

internal fun buildTurnTrace(
    state: VoiceUiState,
    rawInput: String,
    intentLabel: String,
    engineLabel: String,
    outputSummary: String,
    stages: List<PipelineStage> = listOf(PipelineStage.INPUT, PipelineStage.OUTPUT),
    customPromptApplied: Boolean = false,
    matchedRuleLabel: String = "",
): PipelineTrace = PipelineTrace(
    stagesExecuted = stages,
    userInputPreview = rawInput.take(100),
    intentLabel = intentLabel,
    customPromptApplied = customPromptApplied,
    customPromptPreview = if (customPromptApplied) state.settings.customMasterPrompt.take(120) else "",
    recalledMemories = emptyList(),
    matchedRuleLabel = matchedRuleLabel,
    activeRulesCount = state.standingRules.count { it.enabled },
    chatHistoryTurnsSent = 0,
    rollingSummaryUsed = false,
    engineLabel = engineLabel,
    outputSummary = outputSummary,
)
