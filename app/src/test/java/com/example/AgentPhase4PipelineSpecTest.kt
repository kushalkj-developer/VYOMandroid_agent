package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.agent.AgentMissionCoordinator
import com.example.agent.AgentMissionHost
import com.example.agent.AgentMissionState
import com.example.agent.ApiRouteDecision
import com.example.agent.ApiRouteDecisionType
import com.example.agent.ApiRoutingResult
import com.example.agent.MultitaskQueueSnapshot
import com.example.agent.UnifiedTurnPath
import com.example.agent.VyomConnectorDispatcher
import com.example.agent.VyomPlanExecutor
import com.example.agent.VyomTurnHost
import com.example.connectors.AppConnectorsPreferenceStore
import com.example.connectors.ConnectorsPreferenceStore
import com.example.connectors.McpPreferenceStore
import com.example.live.LiveMessageSender
import com.example.macro.AppMacroRequest
import com.example.system.ConsoleEntryKind
import com.example.system.JarvisRoutine
import com.example.system.WebhookConfig
import com.example.voice.AssistantRuntimeContext
import com.example.voice.AutoCorrectResult
import com.example.voice.EpisodicCategory
import com.example.voice.JarvisAssistantRepository
import com.example.voice.JarvisSettings
import com.example.voice.QueryRoute
import com.example.voice.RoutingDecision
import com.example.voice.StandingRule
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import com.google.firebase.ai.type.Content
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentPhase4PipelineSpecTest {

    @Test
    fun turnCoordinator_routesRuleSaveAtomicAndCursorThroughSingleEntryPoint() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.submitTextQuery("when I say morning briefing, reply Ready for duty")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.STANDING_RULE, vm.turnCoordinator.lastResolvedPath)
        assertTrue(vm.uiState.value.standingRules.any { it.trigger.contains("morning briefing", ignoreCase = true) })

        vm.submitTextQuery("go home")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.ATOMIC_LOCAL, vm.turnCoordinator.lastResolvedPath)
        assertEquals("FAST · BUILT-IN", vm.uiState.value.lastRouteBadge)

        vm.submitTextQuery("cancel agent")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SESSION_INTERCEPT, vm.turnCoordinator.lastResolvedPath)

        vm.cancelAllMultitasks(speakNotice = false)
    }

    @Test
    fun turnCoordinator_safetyConfirmGateHoldsSendAndResolvesCleanlyOnDenyOrAllow() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.setManualOfflineMode(true)

        vm.submitTextQuery("send an email to alex@example.com saying project is ready")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SAFETY_CONFIRM_GATE, vm.turnCoordinator.lastResolvedPath)
        assertNotNull(vm.uiState.value.pendingSendConfirmationPrompt)
        assertEquals("VERIFY · SEND", vm.uiState.value.lastRouteBadge)

        vm.submitTextQuery("no")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SAFETY_CONFIRM_GATE, vm.turnCoordinator.lastResolvedPath)
        assertNull(vm.uiState.value.pendingSendConfirmationPrompt)

        vm.submitTextQuery("send a whatsapp message to Mom saying reached safely")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SAFETY_CONFIRM_GATE, vm.turnCoordinator.lastResolvedPath)
        assertNotNull(vm.uiState.value.pendingSendConfirmationPrompt)

        vm.submitTextQuery("yes")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SAFETY_CONFIRM_GATE, vm.turnCoordinator.lastResolvedPath)
        assertNull(vm.uiState.value.pendingSendConfirmationPrompt)

        vm.cancelAllMultitasks(speakNotice = false)
    }

    @Test
    fun turnCoordinator_playStoreOfferAndCursorAgentGoalWorkViaCoordinators() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.offerPlayStoreDownload("Notion")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Notion", vm.uiState.value.pendingPlayStoreApp)
        assertTrue(vm.isAwaitingAnyPermission())

        vm.submitTextQuery("no")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SESSION_INTERCEPT, vm.turnCoordinator.lastResolvedPath)
        assertNull(vm.uiState.value.pendingPlayStoreApp)
        assertFalse(vm.isAwaitingAnyPermission())

        vm.setUniversalVisionAgentEnabled(false)
        vm.submitTextQuery("start agent to open Settings")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.CURSOR_AGENT, vm.turnCoordinator.lastResolvedPath)
        assertTrue(
            vm.uiState.value.assistantReply.contains("disabled", ignoreCase = true),
        )

        vm.cancelAllMultitasks(speakNotice = false)
    }

    @Test
    fun planExecutor_compoundPlanCompletesAllLanesAndEmitsVerifySummaryWithoutDuplicateLogs() =
        runTest(UnconfinedTestDispatcher()) {
            val app = ApplicationProvider.getApplicationContext<Application>()
            var state = VoiceUiState(
                settings = JarvisSettings(universalVisionAgentEnabled = true),
            )
            val userConsoleLogs = mutableListOf<String>()
            val pcCommandsSent = mutableListOf<Pair<String, String>>()
            val systemMessages = mutableListOf<String>()

            val missionHost = object : AgentMissionHost {
                override val application: Application = app
                override val scope: CoroutineScope = backgroundScope
                override val assistantRepo: JarvisAssistantRepository = JarvisAssistantRepository()
                override fun currentSettings(): JarvisSettings = state.settings
                override fun currentUiState(): VoiceUiState = state
                override fun currentRuntimeContext(query: String): AssistantRuntimeContext =
                    AssistantRuntimeContext()

                override fun isHubConfigured(): Boolean = true
                override suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String> {
                    pcCommandsSent += action to paramsJson
                    return true to "Muted PC volume"
                }

                override fun launchFallbackApp(cleanAppName: String): Result<String> = Result.success(cleanAppName)
                override fun speak(message: String, resumeListeningAfter: Boolean) {}
                override fun appendTranscript(line: String) {}
                override fun rearmMicIfContinuous() {}
                override fun onEnsureListeningForPermission() {}
                override fun onAgentMissionStateChanged(mission: AgentMissionState) {
                    state = state.copy(agentMissionState = mission)
                }

                override fun onMultitaskSnapshotChanged(snapshot: MultitaskQueueSnapshot) {
                    state = state.copy(multitaskQueue = snapshot)
                }

                override fun onCursorPinChanged(pinned: Boolean, badge: String) {}
                override fun confirmPendingSendAction() {}
                override fun dismissPendingSendConfirmation(speakNotice: Boolean) {}
                override fun confirmPendingPlayStoreDownload() {}
                override fun dismissPendingPlayStoreDownload(speakNotice: Boolean) {}
            }

            val coordinator = AgentMissionCoordinator(missionHost)
            val connectors = VyomConnectorDispatcher(
                application = app,
                scope = backgroundScope,
                connectorsPrefs = ConnectorsPreferenceStore(app),
                appConnectorsPrefs = AppConnectorsPreferenceStore(app),
                mcpPrefs = McpPreferenceStore(app),
                uiStateProvider = { state },
                refreshConnectorsState = {},
                onStatusThinking = {},
                onUpdateTrace = { _, _, _ -> },
                onSpeak = { _, _ -> },
                onSendGroundedAi = { _, _, _, _, _, _ -> },
            )

            val turnHost = object : VyomTurnHost {
                override val scope: CoroutineScope = backgroundScope
                override val missionCoordinator: AgentMissionCoordinator = coordinator
                override val connectorDispatcher: VyomConnectorDispatcher = connectors
                override val assistantRepo: JarvisAssistantRepository = JarvisAssistantRepository()
                override var thinkingNow: Boolean = false
                override val speakingNow: Boolean = false
                override var awaitingRambleSpeech: Boolean = false
                override var activeTurnSyncToBackend: Boolean = false
                override var pendingSendConfirmAction: (() -> Unit)? = null
                override var pendingClarificationOriginalInput: String? = null

                override fun currentUiState(): VoiceUiState = state
                override fun updateUiState(transform: (VoiceUiState) -> VoiceUiState) {
                    state = transform(state)
                }

                override fun isMacroRunning(): Boolean = false
                override fun abortActiveMacro(speakNotice: Boolean) {}
                override fun previewAutoCorrect(raw: String): AutoCorrectResult =
                    AutoCorrectResult(raw, raw, changed = false)

                override fun matchesActiveSwitchOffWord(transcript: String): String? = null
                override fun performSwitchOff(reason: String, speakSignOff: Boolean) {}
                override fun bargeInLiveTurn() {}
                override fun processRambleText(cleaned: String) {}
                override fun setPcControlMode(enabled: Boolean, speakNotice: Boolean): Boolean = false
                override fun emitPcControlNotice(message: String) {}
                override fun onPcOnlineStatusChanged(pcOnline: Boolean) {}
                override fun isHubConfigured(): Boolean = true
                override fun isPcOnline(): Boolean = true
                override fun shouldSyncToBackend(rawUtterance: String): Boolean = true
                override fun getSharedMemories(): List<String> = emptyList()
                override fun saveSharedMemory(fact: String) {}
                override suspend fun refreshHubContextBeforeOutput(): Boolean = true
                override fun recordHubUserInput(raw: String) {}
                override suspend fun sendDirectPcCommand(action: String, params: JSONObject): Pair<Boolean, String> {
                    pcCommandsSent += action to params.toString()
                    return true to "Executed $action"
                }

                override suspend fun sendAgentPcCommand(action: String, paramsJson: String): Pair<Boolean, String> {
                    pcCommandsSent += action to paramsJson
                    return true to "Done $action"
                }

                override fun appendTranscriptLine(line: String) {}
                override fun recordConsoleEntry(kind: ConsoleEntryKind, text: String) {
                    if (kind == ConsoleEntryKind.TEXT_INPUT) userConsoleLogs += text
                }

                override fun appendLiveMessage(sender: LiveMessageSender, text: String, viaVoice: Boolean) {
                    if (sender == LiveMessageSender.SYSTEM) systemMessages += text
                }

                override fun speakLocalReply(message: String, resumeListeningAfter: Boolean) {}
                override fun rearmMicIfContinuous() {}
                override fun confirmPendingSendAction() {}
                override fun dismissPendingSendConfirmation(speakNotice: Boolean) {}
                override fun confirmPendingPlayStoreDownload() {}
                override fun dismissPendingPlayStoreDownload(speakNotice: Boolean) {}
                override fun addStandingRule(trigger: String, actionOrReply: String): StandingRule? = null
                override fun triggerRuleWebhook(rule: StandingRule, commandText: String, config: WebhookConfig) {}
                override fun addManualEpisodicMemory(fact: String, category: EpisodicCategory): Boolean = false
                override fun isSkillEnabledForCommand(cmd: LocalDeviceCommand): Boolean = false
                override fun executeLocalDeviceCommand(command: LocalDeviceCommand) {}
                override fun executeMatchedRuleAction(rule: StandingRule, cleanedInput: String) {}
                override fun executeRoutine(routine: JarvisRoutine) {}
                override fun executeAppMacro(macro: AppMacroRequest.CustomMacro) {}
                override fun recentConversationStrings(limit: Int): List<String> = emptyList()
                override fun conversationHistorySnapshot(): List<Content> = emptyList()
                override fun buildBrowsingRoutingDecision(rawPrompt: String): RoutingDecision =
                    RoutingDecision(
                        route = QueryRoute.FAST,
                        cleanedPrompt = rawPrompt,
                        modelName = "gemini-2.5-flash-lite",
                        useSearchGrounding = false,
                        forcedByUser = false,
                        reason = "test",
                    )

                override fun currentRuntimeContext(query: String): AssistantRuntimeContext =
                    AssistantRuntimeContext()

                override fun sendQueryToAi(
                    transcriptDisplay: String,
                    aiPrompt: String,
                    matchedRule: StandingRule?,
                    forceSearchGrounding: Boolean,
                    routeBadgeOverride: String?,
                    extraContextNote: String?,
                    skipUserLog: Boolean,
                    routeTierOverride: QueryRoute?,
                    thinkingLevelOverride: String?,
                ) {}
            }

            val executor = VyomPlanExecutor(turnHost)
            val routing = ApiRoutingResult(
                primaryRoute = ApiRouteDecisionType.PC_CONTROL,
                decisions = listOf(
                    ApiRouteDecision(
                        route = ApiRouteDecisionType.PC_CONTROL,
                        intent = "mute my PC",
                    ),
                    ApiRouteDecision(
                        route = ApiRouteDecisionType.ANDROID_CONTROL,
                        intent = "open Chrome and search kotlin",
                        androidGoal = "open Chrome and search kotlin",
                    ),
                ),
                reasoning = "Compound PC mute + Chrome search plan",
                verifyGoal = "Confirm PC muted and Chrome searched",
            )

            executor.executeRoutingPlan(
                rawUtterance = "mute my PC and open Chrome to search kotlin",
                isVoice = false,
                inputKind = ConsoleEntryKind.TEXT_INPUT,
                routing = routing,
                alreadyLoggedUser = true,
            )
            advanceUntilIdle()

            // Zero duplicate user logs when alreadyLoggedUser=true
            assertTrue(userConsoleLogs.isEmpty())
            // PC command ran through unified PC dispatcher
            assertTrue(pcCommandsSent.isNotEmpty())
            // Verification gate received completion callbacks from both PC_HUB and SCREEN_AGENT lanes
            assertEquals("AGENT · VERIFY", state.lastRouteBadge)
            assertTrue(systemMessages.isNotEmpty())
            assertTrue(systemMessages.last().contains("Confirm PC muted and Chrome searched"))
        }

    @Test
    fun turnCoordinator_onlineModeStillEnforcesSendConfirmRuleAndMemorySave() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.setManualOfflineMode(false)

        vm.submitTextQuery("send an email to bob@example.com saying invoice attached")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.SAFETY_CONFIRM_GATE, vm.turnCoordinator.lastResolvedPath)
        assertNotNull(vm.uiState.value.pendingSendConfirmationPrompt)
        assertEquals("VERIFY · SEND", vm.uiState.value.lastRouteBadge)

        vm.submitTextQuery("no")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(vm.uiState.value.pendingSendConfirmationPrompt)

        vm.submitTextQuery("when I say evening recap, reply Checking your tasks")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.STANDING_RULE, vm.turnCoordinator.lastResolvedPath)
        assertTrue(vm.uiState.value.standingRules.any { it.trigger.contains("evening recap", ignoreCase = true) })

        vm.submitTextQuery("remember that my desk lamp color is blue")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(UnifiedTurnPath.STANDING_RULE, vm.turnCoordinator.lastResolvedPath)
        assertTrue(vm.uiState.value.episodicMemories.any { it.fact.contains("desk lamp", ignoreCase = true) })

        vm.cancelAllMultitasks(speakNotice = false)
    }
}
