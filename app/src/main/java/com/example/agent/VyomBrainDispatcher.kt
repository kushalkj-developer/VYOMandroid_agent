package com.example.agent

import android.util.Log
import com.example.accessibility.AgentCursorController
import com.example.hub.VyomCommandRegistry
import com.example.live.LiveMessageSender
import com.example.system.ConsoleEntryKind
import com.example.voice.VoiceEngineStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Dispatches unresolved turns to either direct PC Control mode or the API-first
 * [VyomApiIntentRouter] Thinking Brain, handing the resolved plan to [VyomPlanExecutor].
 */
class VyomBrainDispatcher(
    private val host: VyomTurnHost,
    private val planExecutor: VyomPlanExecutor,
) {
    fun dispatchDirectPcControl(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
    ) {
        host.appendTranscriptLine("You: $rawUtterance")
        host.recordConsoleEntry(inputKind, rawUtterance)
        host.appendLiveMessage(LiveMessageSender.USER, rawUtterance, isVoice)

        val autoListen = host.currentUiState().settings.autoListenAfterReply
        if (!host.isHubConfigured()) {
            host.updateUiState { it.copy(pcControlModeEnabled = false) }
            val msg = "To control your PC, add VYOM_SECRET in Settings under VYOM Cloud Hub."
            host.emitPcControlNotice(msg)
            host.speakLocalReply(msg, autoListen)
            return
        }
        if (!host.isPcOnline()) {
            host.onPcOnlineStatusChanged(false)
            return
        }

        val direct = VyomCommandRegistry.parseDirectPcAction(rawUtterance, assumePcTarget = true)
        val badge = if (direct != null) "PC CTRL · DIRECT" else "PC CTRL · ASK PC"
        host.updateUiState { st ->
            st.copy(
                lastRouteBadge = badge,
                lastPipelineTrace = buildTurnTrace(
                    state = st,
                    rawInput = rawUtterance,
                    intentLabel = "PC ROUTE",
                    engineLabel = if (direct != null) "PC Control Mode (Direct)" else "PC Control Mode (ask_vyom)",
                    outputSummary = if (direct != null) "Dispatched ${direct.action} directly to PC." else "Forwarded directly to PC VYOM.",
                ),
            )
        }

        if (direct != null) {
            AgentCursorController.showTransientAction(direct.badge)
            host.scope.launch {
                val (ok, summary) = host.sendDirectPcCommand(direct.action, direct.params)
                val spoken = if (ok) summary.ifBlank { direct.summary } else "Failed to execute on PC: $summary"
                host.speakLocalReply(spoken, host.currentUiState().settings.autoListenAfterReply)
            }
        } else {
            AgentCursorController.showTransientAction("PC · ASK VYOM")
            host.scope.launch {
                val (ok, summary) = host.sendAgentPcCommand(
                    "ask_vyom",
                    JSONObject().put("prompt", rawUtterance).toString(),
                )
                val spoken = if (ok) summary.ifBlank { "Sent to PC VYOM." } else "PC VYOM error: $summary"
                host.speakLocalReply(spoken, host.currentUiState().settings.autoListenAfterReply)
            }
        }
    }

    fun dispatchViaThinkingBrain(
        rawUtterance: String,
        isVoice: Boolean,
        inputKind: ConsoleEntryKind,
        forceMobileLocal: Boolean = false,
        skipSendConfirm: Boolean = false,
    ) {
        val state = host.currentUiState()
        val pcOnline = if (forceMobileLocal) false else host.isPcOnline()
        val canCallApiRouter = !state.isEffectivelyOffline && VyomApiIntentRouter.isFirebaseReady()

        if (!canCallApiRouter) {
            val fallbackRouting = VyomApiIntentRouter.fallbackClassify(rawUtterance, pcOnline)
            planExecutor.executeRoutingPlan(
                rawUtterance = rawUtterance,
                isVoice = isVoice,
                inputKind = inputKind,
                routing = fallbackRouting,
                alreadyLoggedUser = false,
                forceMobileLocal = forceMobileLocal,
                skipSendConfirm = skipSendConfirm,
            )
            return
        }

        host.appendTranscriptLine("You: $rawUtterance")
        host.recordConsoleEntry(inputKind, rawUtterance)
        host.appendLiveMessage(LiveMessageSender.USER, rawUtterance, isVoice)
        host.thinkingNow = true
        host.updateUiState {
            it.copy(
                status = VoiceEngineStatus.THINKING,
                lastRouteBadge = "API · THINKING",
            )
        }

        val memoryHints = buildList {
            addAll(state.savedNotes.take(4))
            if (host.isHubConfigured()) addAll(host.getSharedMemories().take(4))
        }.distinct()
        val activeTaskTitles = host.missionCoordinator.activeTaskTitles()
        val recentHistory = host.recentConversationStrings(6)
        val activeConnectors = buildList {
            state.connectorsSnapshot.connectors.filter { it.isActiveForAi }.forEach { add(it.definition.name) }
            state.connectorsSnapshot.appConnectors.filter { it.isActiveForAi }.forEach { add(it.definition.name) }
            state.connectorsSnapshot.mcpServers.filter { it.isActiveForAi }.forEach { srv ->
                val toolNames = srv.tools.take(5).joinToString(",") { t -> t.name }
                add("MCP:${srv.name}${if (toolNames.isNotBlank()) " ($toolNames)" else ""}")
            }
        }

        host.scope.launch {
            val routing = try {
                VyomApiIntentRouter.classifyWithThinking(
                    rawInput = rawUtterance,
                    pcOnline = pcOnline,
                    memoryHints = memoryHints,
                    activeTaskTitles = activeTaskTitles,
                    recentHistory = recentHistory,
                    activeConnectorNames = activeConnectors,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("VyomBrainDispatcher", "Universal thinking brain exception; using 4-route fallback", e)
                VyomApiIntentRouter.fallbackClassify(rawUtterance, pcOnline)
            }
            host.thinkingNow = false
            planExecutor.executeRoutingPlan(
                rawUtterance = rawUtterance,
                isVoice = isVoice,
                inputKind = inputKind,
                routing = routing,
                alreadyLoggedUser = true,
                forceMobileLocal = forceMobileLocal,
                skipSendConfirm = skipSendConfirm,
            )
        }
    }
}
