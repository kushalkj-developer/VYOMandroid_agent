package com.example.hub

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

private const val TAG = "VyomHubViewModel"
private val HUB_MEMORY_INTENT_REGEX = Regex("\\b(remember|remembering|memory|memories|save|store|forget|delete|remove|recall)\\b", RegexOption.IGNORE_CASE)
private val HUB_EXPLICIT_MEMORY_REGEX = Regex("\\b(remember|save|store|forget|delete|remove|recall)\\b.*\\b(memory|memories)\\b", RegexOption.IGNORE_CASE)
private val WEB_BROWSING_REGEX = Regex(
    "\\b(search\\s+for|look\\s+up|google|browse|browsing|website|web\\s+search|latest\\s+news|news\\s+about|headlines|weather\\s+in|forecast|stock\\s+price|price\\s+of|who\\s+won|live\\s+score|release\\s+date|trending|live\\s+status|current\\s+price)\\b|https?://|www\\.",
    RegexOption.IGNORE_CASE,
)

class VyomHubViewModel(application: Application) : AndroidViewModel(application) {

    private val secretStore = VyomSecretStore(application)
    private val pendingQueue = VyomPendingQueueStore(application)
    private val queueFlushMutex = Mutex()
    @Volatile
    var textSlotPlanProvider: (() -> com.example.voice.SlotExecutionPlan?)? = null
    private val aiEngine = VyomHubAssistantEngine(
        textSlotPlanProvider = { textSlotPlanProvider?.invoke() },
    )
    private val client = VyomHubClient(
        scope = viewModelScope,
        baseUrlProvider = { _uiState.value.baseUrl },
        secretProvider = { secretStore.loadSecret() },
    )

    private val _uiState = MutableStateFlow(
        VyomHubUiState(
            baseUrl = secretStore.loadBaseUrl(),
            hasSecret = secretStore.hasSecret(),
            maskedSecretPreview = secretStore.getMaskedPreview(),
            speakRepliesAloud = secretStore.isSpeakRepliesEnabled(),
            vibrateOnIncomingCommand = secretStore.isVibrateOnCommandEnabled(),
            pendingSyncCount = pendingQueue.count(),
        ),
    )
    val uiState: StateFlow<VyomHubUiState> = _uiState.asStateFlow()

    @Volatile
    var onRunAgentGoalFromPc: (suspend (goal: String, maxSteps: Int?, confirmHighRisk: Boolean?) -> VyomLocalCommandExecutor.ExecutionOutcome)? = null

    @Volatile
    var onOfferPlayStoreFromPc: ((cleanAppName: String) -> Unit)? = null

    private val localExecutor = VyomLocalCommandExecutor(
        context = application,
        shouldVibrate = { _uiState.value.vibrateOnIncomingCommand },
        onToastBanner = { title, msg, isErr -> showToast(title, msg, isErr) },
        onAskVyomPrompt = { prompt -> runAskVyomForRemote(prompt) },
        onSaveNote = { key, content -> saveMemoryFromRemote(key, content) },
        onRunAgentGoal = { goal, maxSteps, confirmHighRisk ->
            val handler = onRunAgentGoalFromPc
            if (handler != null) {
                handler(goal, maxSteps, confirmHighRisk)
            } else {
                VyomLocalCommandExecutor.ExecutionOutcome(
                    ok = false,
                    error = "Mobile agent runner not ready. Open VYOM on phone.",
                    summary = "Mobile agent runner not attached.",
                )
            }
        },
        onGetAgentStatus = {
            val s = com.example.agent.UniversalVisionAgentEngine.state.value
            val obj = JSONObject().apply {
                put("mission_id", s.missionId)
                put("status", s.status.name)
                put("goal", s.goal)
                put("step", s.currentStep)
                put("max_steps", s.maxSteps)
                put("badge", s.currentBadge)
                put("thought", s.lastThought)
                put("active_package", s.activePackage)
                put("pending_confirmation", s.pendingConfirmationPrompt ?: JSONObject.NULL)
                put("summary", s.toStatusSummary())
            }
            VyomLocalCommandExecutor.ExecutionOutcome(
                ok = true,
                result = obj,
                summary = s.toStatusSummary(),
            )
        },
        onCancelAgentGoal = {
            com.example.accessibility.ScreenControlBus.abortAll()
            com.example.agent.UniversalVisionAgentEngine.requestCancel()
            VyomLocalCommandExecutor.ExecutionOutcome(
                ok = true,
                result = JSONObject().put("cancelled", true),
                summary = "Cancelled mobile agent mission.",
            )
        },
        onOfferPlayStoreDownload = { cleanAppName ->
            onOfferPlayStoreFromPc?.invoke(cleanAppName)
        },
    )

    private var toastClearJob: Job? = null
    private var hasSeenInitialSocketOpen = false
    @Volatile
    private var lastTurnQualifiedForSync = false

    @Volatile
    internal var ownerAccessChecker: () -> Boolean = {
        com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser()
    }

    internal fun installTestSecretKeyForRobolectric(key: javax.crypto.SecretKey) {
        secretStore.testSecretKeyOverride = key
    }

    init {
        observeSocketEvents()
        bootstrapConnection()
    }

    private fun bootstrapConnection() {
        viewModelScope.launch {
            val baseUrl = secretStore.loadBaseUrl()
            when {
                baseUrl.isBlank() -> {
                    _uiState.update {
                        it.copy(statusBanner = "Set Worker Base URL and VYOM_SECRET in Settings to connect.")
                    }
                }
                secretStore.hasSecret() -> {
                    refreshHealth()
                    syncContext(showSpinner = true)
                    client.connectWebSocket()
                }
                else -> {
                    refreshHealth()
                    _uiState.update {
                        it.copy(statusBanner = "Set VYOM_SECRET in Settings to connect.")
                    }
                }
            }
        }
    }

    private fun observeSocketEvents() {
        viewModelScope.launch {
            client.events.collect { event ->
                when (event) {
                    is VyomSocketEvent.StateChanged -> {
                        val wasConnected = hasSeenInitialSocketOpen
                        if (event.state == VyomSocketState.CONNECTED) {
                            hasSeenInitialSocketOpen = true
                        }
                        _uiState.update { cur ->
                            cur.copy(
                                socketState = event.state,
                                socketDetail = event.detail,
                                isUnauthorized = event.state == VyomSocketState.UNAUTHORIZED || cur.isUnauthorized,
                                authErrorMessage = if (event.state == VyomSocketState.UNAUTHORIZED) {
                                    event.detail.ifBlank { "401 Unauthorized — update VYOM_SECRET in Settings." }
                                } else {
                                    cur.authErrorMessage
                                },
                                deviceStatus = if (event.state == VyomSocketState.CONNECTED) {
                                    cur.deviceStatus.copy(mobileOnline = true)
                                } else {
                                    cur.deviceStatus
                                },
                            )
                        }
                        if (event.state == VyomSocketState.CONNECTED) {
                            // Confirm server-side mobileOnline=true immediately after socket opens.
                            refreshHealth()
                            // Flush any queued offline inputs/confirmations once WS is live.
                            if (pendingQueue.count() > 0) {
                                flushPendingQueue(showToastOnSuccess = true)
                            }
                            if (wasConnected) {
                                // Re-sync context after WS reconnect so missed PC messages & memories appear.
                                syncContext(showSpinner = false)
                            }
                        }
                    }

                    is VyomSocketEvent.PongReceived -> {
                        _uiState.update { it.copy(lastPongMillis = event.timestampMillis) }
                    }

                    is VyomSocketEvent.DeviceStatusUpdated -> {
                        _uiState.update {
                            it.copy(
                                deviceStatus = event.status,
                                health = it.health.copy(
                                    pcOnline = event.status.pcOnline,
                                    mobileOnline = event.status.mobileOnline,
                                ),
                            )
                        }
                    }

                    is VyomSocketEvent.NewMessageReceived -> {
                        appendSyncedMessageIfNew(event.message)
                    }

                    is VyomSocketEvent.IncomingCommand -> {
                        handleIncomingPcCommand(event)
                    }
                }
            }
        }
    }

    fun selectTab(tab: VyomHubTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == VyomHubTab.MEMORIES && _uiState.value.hasSecret) {
            refreshMemories()
        }
    }

    fun dismissToast() {
        toastClearJob?.cancel()
        _uiState.update { it.copy(toastBanner = null) }
    }

    fun dismissChatError() {
        _uiState.update { it.copy(chatError = null) }
    }

    fun refreshHealth() {
        if (secretStore.loadBaseUrl().isBlank()) return
        viewModelScope.launch {
            val health = client.fetchHealth()
            _uiState.update { cur ->
                cur.copy(
                    health = health,
                    deviceStatus = cur.deviceStatus.copy(
                        pcOnline = health.pcOnline,
                        mobileOnline = health.mobileOnline,
                    ),
                )
            }
        }
    }

    fun syncContext(showSpinner: Boolean = true) {
        if (!secretStore.hasSecret() || secretStore.loadBaseUrl().isBlank()) return
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isSyncing = true, chatError = null) }
            }
            when (val res = client.fetchContext(VyomHubDefaults.CONTEXT_LIMIT)) {
                is VyomHttpResult.Success -> {
                    val payload = res.data
                    _uiState.update { cur ->
                        val commandCards = cur.messages.filter { it.commandCard != null }
                        val merged = (payload.messages + commandCards)
                            .distinctBy { it.id }
                            .sortedBy { it.timestamp }
                        cur.copy(
                            isSyncing = false,
                            isUnauthorized = false,
                            authErrorMessage = "",
                            messages = merged,
                            memories = payload.memories,
                            deviceStatus = payload.status,
                            health = cur.health.copy(
                                pcOnline = payload.status.pcOnline,
                                mobileOnline = payload.status.mobileOnline,
                            ),
                            lastSyncMillis = System.currentTimeMillis(),
                            statusBanner = "",
                        )
                    }
                    if (pendingQueue.count() > 0) {
                        flushPendingQueue(showToastOnSuccess = true)
                    }
                }

                is VyomHttpResult.Error -> {
                    handleHttpError(res, contextLabel = "Sync context")
                    _uiState.update { it.copy(isSyncing = false) }
                }
            }
        }
    }

    fun refreshMemories() {
        if (!secretStore.hasSecret()) return
        viewModelScope.launch {
            _uiState.update { it.copy(memoriesLoading = true, memoryError = null) }
            when (val res = client.fetchMemories()) {
                is VyomHttpResult.Success -> {
                    _uiState.update {
                        it.copy(
                            memoriesLoading = false,
                            memories = res.data,
                            isUnauthorized = false,
                            authErrorMessage = "",
                        )
                    }
                }
                is VyomHttpResult.Error -> {
                    handleHttpError(res, contextLabel = "Load memories")
                    _uiState.update {
                        it.copy(memoriesLoading = false, memoryError = res.message)
                    }
                }
            }
        }
    }

    fun addMemory(key: String, content: String) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(memoriesLoading = true, memoryError = null) }
            when (val res = client.saveMemory(key = key.trim().ifEmpty { null }, content = clean, source = VyomHubDefaults.DEVICE_ID)) {
                is VyomHttpResult.Success -> {
                    val saved = res.data
                    _uiState.update { cur ->
                        val updated = cur.memories.filterNot {
                            it.id == saved.id || (saved.key.isNotBlank() && it.key == saved.key)
                        } + saved
                        cur.copy(memoriesLoading = false, memories = updated)
                    }
                    showToast("Memory Saved", saved.content, false)
                }
                is VyomHttpResult.Error -> {
                    handleHttpError(res, contextLabel = "Save memory")
                    _uiState.update { it.copy(memoriesLoading = false, memoryError = res.message) }
                }
            }
        }
    }

    fun deleteMemory(memory: VyomMemory) {
        val target = memory.deleteIdentifier
        if (target.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(memoriesLoading = true, memoryError = null) }
            when (val res = client.deleteMemory(target)) {
                is VyomHttpResult.Success -> {
                    _uiState.update { cur ->
                        cur.copy(
                            memoriesLoading = false,
                            memories = cur.memories.filterNot { it.id == memory.id || (memory.key.isNotBlank() && it.key == memory.key) },
                        )
                    }
                    showToast("Memory Deleted", memory.key.ifBlank { memory.content.take(48) }, false)
                }
                is VyomHttpResult.Error -> {
                    handleHttpError(res, contextLabel = "Delete memory")
                    _uiState.update { it.copy(memoriesLoading = false, memoryError = res.message) }
                }
            }
        }
    }

    fun sendChatMessage(rawText: String) {
        val prompt = rawText.trim()
        if (prompt.isEmpty() || _uiState.value.isSendingMessage) return
        if (!secretStore.hasSecret()) {
            _uiState.update {
                it.copy(
                    chatError = "Set VYOM_SECRET in Settings first.",
                    activeTab = VyomHubTab.SETTINGS,
                )
            }
            return
        }

        viewModelScope.launch {
            val localUserMsg = VyomMessage(
                id = "local_u_${UUID.randomUUID().toString().take(8)}",
                role = "user",
                content = prompt,
                device = VyomHubDefaults.DEVICE_ID,
                timestamp = System.currentTimeMillis(),
            )
            _uiState.update { cur ->
                cur.copy(
                    isSendingMessage = true,
                    chatError = null,
                    activeAiToolBanner = "Thinking…",
                    messages = cur.messages + localUserMsg,
                )
            }

            // Persist user turn to vyom-hub (or queue offline if unreachable)
            val userPosted = postOrQueueMessage(
                role = "user",
                content = prompt,
                localId = localUserMsg.id,
                contextLabel = "Post user message",
            )
            if (userPosted == PostOutcome.UNAUTHORIZED) {
                _uiState.update { it.copy(isSendingMessage = false, activeAiToolBanner = "") }
                return@launch
            }

            // Refresh latest Cloudflare context before replying for all non-browsing queries.
            if (shouldCheckBackendBeforeOutput(prompt)) {
                val refreshed = refreshContextBeforeOutput(localUserId = localUserMsg.id, promptText = prompt)
                if (!refreshed && _uiState.value.isUnauthorized) {
                    _uiState.update { it.copy(isSendingMessage = false, activeAiToolBanner = "") }
                    return@launch
                }
            }

            // Check for direct, low-latency PC command (open app, url, scroll, media, lock, status, etc.)
            val directPcAction = VyomCommandRegistry.parseDirectPcAction(prompt)
            if (directPcAction != null) {
                val isPcOnline = _uiState.value.deviceStatus.pcOnline
                if (!isPcOnline) {
                    val offlineReply = "PC is offline. Connect PC VYOM to control your computer."
                    val localReplyMsg = VyomMessage(
                        id = "local_a_${UUID.randomUUID().toString().take(8)}",
                        role = "assistant",
                        content = offlineReply,
                        device = VyomHubDefaults.DEVICE_ID,
                        timestamp = System.currentTimeMillis(),
                    )
                    _uiState.update { cur ->
                        cur.copy(
                            isSendingMessage = false,
                            activeAiToolBanner = "",
                            messages = cur.messages + localReplyMsg,
                        )
                    }
                    if (_uiState.value.speakRepliesAloud) {
                        localExecutor.speakLocal(offlineReply)
                    }
                    postOrQueueMessage(
                        role = "assistant",
                        content = offlineReply,
                        localId = localReplyMsg.id,
                        contextLabel = "Post PC offline reply",
                    )
                    return@launch
                }

                _uiState.update { it.copy(activeAiToolBanner = directPcAction.badge) }
                val resp = executeOutgoingPcCommand(directPcAction.action, directPcAction.params, addChatCard = true)
                val replyText = if (resp.ok) {
                    directPcAction.summary
                } else {
                    "PC command '${directPcAction.action}' failed: ${resp.summary}"
                }
                val localReplyMsg = VyomMessage(
                    id = "local_a_${UUID.randomUUID().toString().take(8)}",
                    role = "assistant",
                    content = replyText,
                    device = VyomHubDefaults.DEVICE_ID,
                    timestamp = System.currentTimeMillis(),
                )
                _uiState.update { cur ->
                    cur.copy(
                        isSendingMessage = false,
                        activeAiToolBanner = "",
                        messages = cur.messages + localReplyMsg,
                    )
                }
                if (_uiState.value.speakRepliesAloud) {
                    localExecutor.speakLocal(replyText)
                }
                postOrQueueMessage(
                    role = "assistant",
                    content = replyText,
                    localId = localReplyMsg.id,
                    contextLabel = "Post direct PC assistant reply",
                )
                return@launch
            }

            try {
                val snapshot = _uiState.value
                val replyText = aiEngine.generateReplyWithTools(
                    prompt = prompt,
                    history = snapshot.messages.filterNot { it.id == localUserMsg.id && it.content == prompt },
                    memories = snapshot.memories,
                    pcOnline = snapshot.deviceStatus.pcOnline,
                    onSaveMemory = { key, content ->
                        val res = client.saveMemory(key, content, VyomHubDefaults.DEVICE_ID)
                        if (res is VyomHttpResult.Success) {
                            val saved = res.data
                            _uiState.update { cur ->
                                val next = cur.memories.filterNot {
                                     it.id == saved.id || (saved.key.isNotBlank() && it.key == saved.key)
                                } + saved
                                cur.copy(memories = next)
                            }
                        } else if (res is VyomHttpResult.Error) {
                            handleHttpError(res, "save_memory")
                        }
                        res
                    },
                    onDeleteMemory = { idOrKey ->
                        val res = client.deleteMemory(idOrKey)
                        if (res is VyomHttpResult.Success) {
                            _uiState.update { cur ->
                                cur.copy(
                                    memories = cur.memories.filterNot {
                                        it.id == idOrKey || it.key == idOrKey
                                    },
                                )
                            }
                        } else if (res is VyomHttpResult.Error) {
                            handleHttpError(res, "delete_memory")
                        }
                        res
                    },
                    onControlPc = { action, params ->
                        executeOutgoingPcCommand(action, params, addChatCard = true)
                    },
                    onToolStatus = { status ->
                        _uiState.update { it.copy(activeAiToolBanner = status) }
                    },
                )

                val localReplyMsg = VyomMessage(
                    id = "local_a_${UUID.randomUUID().toString().take(8)}",
                    role = "assistant",
                    content = replyText,
                    device = VyomHubDefaults.DEVICE_ID,
                    timestamp = System.currentTimeMillis(),
                )
                _uiState.update { cur ->
                    cur.copy(
                        isSendingMessage = false,
                        activeAiToolBanner = "",
                        messages = cur.messages + localReplyMsg,
                    )
                }

                if (_uiState.value.speakRepliesAloud) {
                    localExecutor.speakLocal(replyText)
                }

                postOrQueueMessage(
                    role = "assistant",
                    content = replyText,
                    localId = localReplyMsg.id,
                    contextLabel = "Post assistant reply",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini timed out", e)
                _uiState.update {
                    it.copy(
                        isSendingMessage = false,
                        activeAiToolBanner = "",
                        chatError = "Gemini response timed out. Please try again.",
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gemini generation failed", e)
                val isPcOnline = _uiState.value.deviceStatus.pcOnline
                var fallbackReply: String? = null
                if (isPcOnline) {
                    try {
                        _uiState.update { it.copy(activeAiToolBanner = "Asking PC VYOM…") }
                        val pcResp = withTimeoutOrNull(8_000L) {
                            client.sendPcCommand("ask_vyom", JSONObject().put("prompt", prompt))
                        }
                        if (pcResp != null && pcResp.ok) {
                            fallbackReply = pcResp.summary.ifBlank { "PC VYOM answered your query." }
                        }
                    } catch (_: Exception) {
                    }
                }
                val finalReply = fallbackReply ?: run {
                    val err = e.localizedMessage.orEmpty()
                    if (err.contains("App Check", ignoreCase = true)) {
                        "Assistant currently unavailable via mobile AI Logic (App Check). Direct PC commands (e.g. 'open chrome on pc', 'scroll up on pc', 'play on pc') execute directly."
                    } else {
                        "Assistant error: ${err.ifBlank { "Failed to generate reply" }}."
                    }
                }
                val localReplyMsg = VyomMessage(
                    id = "local_a_${UUID.randomUUID().toString().take(8)}",
                    role = "assistant",
                    content = finalReply,
                    device = VyomHubDefaults.DEVICE_ID,
                    timestamp = System.currentTimeMillis(),
                )
                _uiState.update { cur ->
                    cur.copy(
                        isSendingMessage = false,
                        activeAiToolBanner = "",
                        chatError = if (fallbackReply == null) e.localizedMessage else null,
                        messages = cur.messages + localReplyMsg,
                    )
                }
                if (_uiState.value.speakRepliesAloud) {
                    localExecutor.speakLocal(finalReply)
                }
                postOrQueueMessage(
                    role = "assistant",
                    content = finalReply,
                    localId = localReplyMsg.id,
                    contextLabel = "Post fallback reply",
                )
            }
        }
    }

    fun runManualPcCommand(action: String, params: JSONObject = JSONObject()) {
        if (!secretStore.hasSecret()) {
            _uiState.update { it.copy(activeTab = VyomHubTab.SETTINGS, authErrorMessage = "Enter VYOM_SECRET first.") }
            return
        }
        viewModelScope.launch {
            executeOutgoingPcCommand(action, params, addChatCard = true)
        }
    }

    private suspend fun executeOutgoingPcCommand(
        action: String,
        params: JSONObject,
        addChatCard: Boolean,
    ): VyomCommandResponse {
        val cmdId = "cmd_${UUID.randomUUID().toString().take(8)}"
        val paramsSummary = params.toString().takeIf { it != "{}" }.orEmpty()
        val runningCard = VyomCommandExecution(
            id = cmdId,
            direction = "outgoing",
            action = action,
            paramsSummary = paramsSummary,
            phase = VyomCommandPhase.RUNNING,
            resultSummary = "Dispatching to PC…",
        )
        val msgId = "cmd_msg_$cmdId"
        if (addChatCard) {
            _uiState.update { cur ->
                cur.copy(
                    commandLog = (listOf(runningCard) + cur.commandLog).take(30),
                    messages = cur.messages + VyomMessage(
                        id = msgId,
                        role = "system",
                        content = "PC Command: $action",
                        device = VyomHubDefaults.DEVICE_ID,
                        commandCard = runningCard,
                    ),
                )
            }
        }

        val resp = client.sendPcCommand(action, params)
        val finalPhase = when {
            resp.httpCode == 401 -> VyomCommandPhase.UNAUTHORIZED
            resp.httpCode == 503 -> VyomCommandPhase.OFFLINE
            resp.httpCode == 504 -> VyomCommandPhase.TIMEOUT
            resp.ok -> VyomCommandPhase.SUCCESS
            else -> VyomCommandPhase.FAILED
        }
        val completedCard = runningCard.copy(
            phase = finalPhase,
            statusCode = resp.httpCode.takeIf { it > 0 },
            resultSummary = resp.summary,
        )

        _uiState.update { cur ->
            val nextLog = cur.commandLog.map { if (it.id == cmdId) completedCard else it }
            val nextMsgs = cur.messages.map {
                if (it.id == msgId) it.copy(commandCard = completedCard, content = resp.summary) else it
            }
            cur.copy(
                commandLog = nextLog,
                messages = nextMsgs,
                isUnauthorized = resp.httpCode == 401 || cur.isUnauthorized,
                authErrorMessage = if (resp.httpCode == 401) resp.summary else cur.authErrorMessage,
                deviceStatus = if (resp.httpCode == 503) {
                    cur.deviceStatus.copy(pcOnline = false)
                } else {
                    cur.deviceStatus
                },
            )
        }
        return resp
    }

    private fun handleIncomingPcCommand(event: VyomSocketEvent.IncomingCommand) {
        viewModelScope.launch {
            val execId = event.commandId
            val runningEntry = VyomCommandExecution(
                id = execId,
                direction = "incoming",
                action = event.action,
                paramsSummary = event.params.toString().takeIf { it != "{}" }.orEmpty(),
                phase = VyomCommandPhase.RUNNING,
                resultSummary = "Running on Mobile…",
            )
            _uiState.update { cur ->
                cur.copy(commandLog = (listOf(runningEntry) + cur.commandLog).take(30))
            }

            val outcome = try {
                withTimeout(VyomHubDefaults.COMMAND_TIMEOUT_MS - 1000L) {
                    localExecutor.execute(event.action, event.params)
                }
            } catch (e: TimeoutCancellationException) {
                VyomLocalCommandExecutor.ExecutionOutcome(
                    ok = false,
                    error = "Mobile execution timed out",
                    summary = "Timed out running ${event.action}",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                VyomLocalCommandExecutor.ExecutionOutcome(
                    ok = false,
                    error = e.localizedMessage ?: "Execution error",
                    summary = "Failed: ${e.localizedMessage}",
                )
            }

            client.sendCommandResult(
                commandId = event.commandId,
                ok = outcome.ok,
                result = outcome.result,
                error = outcome.error,
            )

            val doneEntry = runningEntry.copy(
                phase = if (outcome.ok) VyomCommandPhase.SUCCESS else VyomCommandPhase.FAILED,
                resultSummary = outcome.summary,
            )
            _uiState.update { cur ->
                cur.copy(commandLog = cur.commandLog.map { if (it.id == execId) doneEntry else it })
            }
        }
    }

    private suspend fun saveMemoryFromRemote(key: String?, content: String): VyomHttpResult<VyomMemory> {
        val res = client.saveMemory(key = key, content = content, source = VyomHubDefaults.DEVICE_ID)
        if (res is VyomHttpResult.Success) {
            val saved = res.data
            _uiState.update { cur ->
                val updated = cur.memories.filterNot {
                    it.id == saved.id || (saved.key.isNotBlank() && it.key == saved.key)
                } + saved
                cur.copy(memories = updated)
            }
        }
        return res
    }

    private suspend fun runAskVyomForRemote(prompt: String): String {
        val snapshot = _uiState.value
        val reply = aiEngine.generateReplyWithTools(
            prompt = prompt,
            history = snapshot.messages,
            memories = snapshot.memories,
            pcOnline = snapshot.deviceStatus.pcOnline,
            onSaveMemory = { key, content -> client.saveMemory(key, content, VyomHubDefaults.DEVICE_ID) },
            onDeleteMemory = { idOrKey -> client.deleteMemory(idOrKey) },
            onControlPc = { action, params -> client.sendPcCommand(action, params) },
            onToolStatus = {},
        )
        client.postMessage("user", "[PC ask_vyom] $prompt", VyomHubDefaults.DEVICE_ID)
        client.postMessage("assistant", reply, VyomHubDefaults.DEVICE_ID)
        syncContext(showSpinner = false)
        return reply
    }

    fun isConfigured(): Boolean = secretStore.hasSecret() && secretStore.loadBaseUrl().isNotBlank()

    fun isPcOnline(): Boolean = _uiState.value.deviceStatus.pcOnline

    fun shouldSyncToBackend(query: String): Boolean = Companion.shouldSyncToBackend(query)

    fun saveSharedMemoryFromVoice(content: String, key: String? = null) {
        val clean = content.trim()
        if (clean.isEmpty() || !isConfigured()) return
        viewModelScope.launch {
            saveMemoryFromRemote(key = key, content = clean)
        }
    }

    fun shouldHandleViaHub(query: String): Boolean {
        if (!ownerAccessChecker()) return false
        if (!isConfigured()) return false
        return isHubRouteQuery(query)
    }

    fun shouldCheckBackendBeforeOutput(query: String, useSearchGrounding: Boolean = false): Boolean =
        Companion.shouldCheckBackendBeforeOutput(query, useSearchGrounding)

    companion object {
        fun isPcTargetQuery(query: String): Boolean {
            val target = VyomCommandRegistry.parseCommandTarget(query)
            return target == VyomCommandTarget.PC || target == VyomCommandTarget.BOTH
        }

        fun shouldSyncToBackend(query: String): Boolean =
            VyomCommandRegistry.shouldSyncToBackend(query)

        fun isHubRouteQuery(query: String): Boolean {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return false
            return isPcTargetQuery(trimmed) ||
                VyomCommandRegistry.isMemoryOrImportantTrigger(trimmed) ||
                HUB_EXPLICIT_MEMORY_REGEX.containsMatchIn(trimmed)
        }

        /**
         * Returns true ONLY for pure web-browsing/search lookups that do NOT mention
         * PC/desktop or remembering/memory.
         */
        fun isWebBrowsingQuery(query: String, useSearchGrounding: Boolean = false): Boolean {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return false
            if (isPcTargetQuery(trimmed) ||
                VyomCommandRegistry.isMemoryOrImportantTrigger(trimmed) ||
                HUB_MEMORY_INTENT_REGEX.containsMatchIn(trimmed)
            ) {
                return false
            }
            return WEB_BROWSING_REGEX.containsMatchIn(trimmed) || (useSearchGrounding && trimmed.contains("?"))
        }

        /**
         * Checks Cloudflare vyom-hub before output for PC mentions, remembering/memory,
         * and all general non-browsing queries. Only skips pure browsing lookups.
         */
        fun shouldCheckBackendBeforeOutput(query: String, useSearchGrounding: Boolean = false): Boolean {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return false
            return !isWebBrowsingQuery(trimmed, useSearchGrounding)
        }
    }

    fun buildSharedContextSnippet(maxMessages: Int = 10): String {
        if (!secretStore.hasSecret()) return ""
        val snap = _uiState.value
        val mems = snap.memories
        val msgs = snap.messages.filter { it.commandCard == null && it.content.isNotBlank() }.takeLast(maxMessages)
        if (mems.isEmpty() && msgs.isEmpty()) return ""
        return buildString {
            appendLine("[VYOM-HUB SHARED CLOUD CONTEXT]")
            appendLine("PC VYOM status: ${if (snap.deviceStatus.pcOnline) "ONLINE" else "OFFLINE"}")
            if (mems.isNotEmpty()) {
                appendLine("Synced memories:")
                mems.forEach { m ->
                    val prefix = m.key.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: ""
                    appendLine("- $prefix${m.content}")
                }
            }
            if (msgs.isNotEmpty()) {
                appendLine("Recent cross-device messages (mobile & pc):")
                msgs.forEach { m ->
                    appendLine("- [${m.device}/${m.role}] ${m.content.take(240)}")
                }
            }
        }.trim()
    }

    suspend fun refreshContextBeforeOutput(
        timeoutMs: Long = VyomHubDefaults.PRE_REPLY_CONTEXT_TIMEOUT_MS,
        localUserId: String? = null,
        promptText: String? = null,
    ): Boolean {
        if (!secretStore.hasSecret()) return false
        val result = withTimeoutOrNull(timeoutMs) {
            client.fetchContext(VyomHubDefaults.CONTEXT_LIMIT)
        } ?: run {
            Log.w(TAG, "Pre-reply GET /context timed out after ${timeoutMs}ms; using cached context")
            return false
        }
        return when (result) {
            is VyomHttpResult.Success -> {
                val payload = result.data
                _uiState.update { cur ->
                    val preservedLocal = cur.messages.filter {
                        it.commandCard != null ||
                            (localUserId != null && it.id == localUserId) ||
                            (promptText != null && it.id.startsWith("local_") && it.content == promptText)
                    }
                    val merged = (payload.messages + preservedLocal)
                        .distinctBy { it.id }
                        .sortedBy { it.timestamp }
                    cur.copy(
                        isUnauthorized = false,
                        authErrorMessage = "",
                        messages = merged,
                        memories = payload.memories,
                        deviceStatus = payload.status,
                        health = cur.health.copy(
                            pcOnline = payload.status.pcOnline,
                            mobileOnline = payload.status.mobileOnline,
                        ),
                        lastSyncMillis = System.currentTimeMillis(),
                    )
                }
                if (pendingQueue.count() > 0) {
                    flushPendingQueue(showToastOnSuccess = true)
                }
                true
            }
            is VyomHttpResult.Error -> {
                if (result.isUnauthorized) {
                    handleHttpError(result, "Pre-reply context check")
                } else {
                    Log.w(TAG, "Pre-reply GET /context failed (${result.code}): ${result.message}")
                }
                false
            }
        }
    }

    suspend fun runVoiceOrbHubTurn(
        prompt: String,
        checkBackendFirst: Boolean = true,
        userAlreadyRecorded: Boolean = false,
    ): String {
        val clean = prompt.trim()
        if (clean.isEmpty() || !secretStore.hasSecret()) {
            return "VYOM Cloud Hub secret is not configured yet. Open Settings -> VYOM Cloud Hub to add VYOM_SECRET."
        }
        val localUserMsg = if (!userAlreadyRecorded) {
            VyomMessage(
                id = "local_u_${UUID.randomUUID().toString().take(8)}",
                role = "user",
                content = clean,
                device = VyomHubDefaults.DEVICE_ID,
                timestamp = System.currentTimeMillis(),
            ).also { msg ->
                _uiState.update { cur -> cur.copy(messages = cur.messages + msg) }
                postOrQueueMessage("user", clean, msg.id, "Voice Orb user message")
            }
        } else {
            null
        }

        if (checkBackendFirst) {
            refreshContextBeforeOutput(localUserId = localUserMsg?.id, promptText = clean)
        }

        val snapshot = _uiState.value
        val reply = aiEngine.generateReplyWithTools(
            prompt = clean,
            history = snapshot.messages.filterNot {
                (localUserMsg != null && it.id == localUserMsg.id) ||
                    (it.id.startsWith("local_u_") && it.content == clean)
            },
            memories = snapshot.memories,
            pcOnline = snapshot.deviceStatus.pcOnline,
            onSaveMemory = { key, content ->
                val res = client.saveMemory(key, content, VyomHubDefaults.DEVICE_ID)
                if (res is VyomHttpResult.Success) {
                    val saved = res.data
                    _uiState.update { cur ->
                        cur.copy(
                            memories = cur.memories.filterNot {
                                it.id == saved.id || (saved.key.isNotBlank() && it.key == saved.key)
                            } + saved,
                        )
                    }
                } else if (res is VyomHttpResult.Error) {
                    handleHttpError(res, "save_memory")
                }
                res
            },
            onDeleteMemory = { idOrKey ->
                val res = client.deleteMemory(idOrKey)
                if (res is VyomHttpResult.Success) {
                    _uiState.update { cur ->
                        cur.copy(memories = cur.memories.filterNot { it.id == idOrKey || it.key == idOrKey })
                    }
                } else if (res is VyomHttpResult.Error) {
                    handleHttpError(res, "delete_memory")
                }
                res
            },
            onControlPc = { action, params ->
                executeOutgoingPcCommand(action, params, addChatCard = true)
            },
            onToolStatus = {},
        )

        val localReplyMsg = VyomMessage(
            id = "local_a_${UUID.randomUUID().toString().take(8)}",
            role = "assistant",
            content = reply,
            device = VyomHubDefaults.DEVICE_ID,
            timestamp = System.currentTimeMillis(),
        )
        _uiState.update { cur -> cur.copy(messages = cur.messages + localReplyMsg) }
        postOrQueueMessage("assistant", reply, localReplyMsg.id, "Voice Orb assistant reply")
        lastTurnQualifiedForSync = false
        return reply
    }

    /**
     * Records user inputs selectively to Cloudflare vyom-hub:
     * only PC-targeted commands and explicit memory/importance triggers
     * ("remember", "yaad rakhna", "its important", etc.) are persisted.
     */
    fun recordUserInput(userText: String) {
        val clean = userText.trim()
        if (clean.isEmpty()) return
        val shouldSync = shouldSyncToBackend(clean)
        lastTurnQualifiedForSync = shouldSync
        if (!shouldSync) return

        val localMsg = VyomMessage(
            id = "local_u_${UUID.randomUUID().toString().take(8)}",
            role = "user",
            content = clean,
            device = VyomHubDefaults.DEVICE_ID,
            timestamp = System.currentTimeMillis(),
        )
        _uiState.update { cur ->
            val duplicate = cur.messages.any {
                it.role == "user" && it.device == VyomHubDefaults.DEVICE_ID &&
                    it.content == clean && kotlin.math.abs(it.timestamp - localMsg.timestamp) < 2_000L
            }
            if (duplicate) cur else cur.copy(messages = cur.messages + localMsg)
        }
        viewModelScope.launch {
            postOrQueueMessage("user", clean, localMsg.id, "Sync user input")
        }
    }

    /**
     * Records assistant replies selectively when the active user turn qualified
     * for backend sync (PC control or memory/important input).
     */
    fun recordAssistantReply(assistantReply: String) {
        val qualified = lastTurnQualifiedForSync
        lastTurnQualifiedForSync = false
        if (!qualified) return
        val clean = assistantReply.trim()
        if (clean.isEmpty()) return
        val localMsg = VyomMessage(
            id = "local_a_${UUID.randomUUID().toString().take(8)}",
            role = "assistant",
            content = clean,
            device = VyomHubDefaults.DEVICE_ID,
            timestamp = System.currentTimeMillis(),
        )
        _uiState.update { cur ->
            val duplicate = cur.messages.any {
                it.role == "assistant" && it.device == VyomHubDefaults.DEVICE_ID &&
                    it.content == clean && kotlin.math.abs(it.timestamp - localMsg.timestamp) < 2_000L
            }
            if (duplicate) cur else cur.copy(messages = cur.messages + localMsg)
        }
        viewModelScope.launch {
            postOrQueueMessage("assistant", clean, localMsg.id, "Sync assistant reply")
        }
    }

    fun recordExternalVoiceTurn(userText: String, assistantReply: String) {
        if (!shouldSyncToBackend(userText)) return
        if (userText.isNotBlank()) recordUserInput(userText)
        if (assistantReply.isNotBlank()) recordAssistantReply(assistantReply)
    }

    fun syncPendingQueueNow() {
        flushPendingQueue(showToastOnSuccess = true)
    }

    private enum class PostOutcome {
        POSTED,
        QUEUED,
        UNAUTHORIZED,
    }

    private suspend fun postOrQueueMessage(
        role: String,
        content: String,
        localId: String,
        contextLabel: String,
    ): PostOutcome {
        val clean = content.trim()
        if (clean.isEmpty()) return PostOutcome.POSTED
        if (!secretStore.hasSecret() || _uiState.value.isUnauthorized) {
            val next = pendingQueue.enqueue(
                role = role,
                content = clean,
                device = VyomHubDefaults.DEVICE_ID,
                createdAtMillis = System.currentTimeMillis(),
                id = localId,
            )
            _uiState.update { it.copy(pendingSyncCount = next.size) }
            return if (_uiState.value.isUnauthorized) PostOutcome.UNAUTHORIZED else PostOutcome.QUEUED
        }
        return when (val res = client.postMessage(role, clean, VyomHubDefaults.DEVICE_ID)) {
            is VyomHttpResult.Success -> {
                replaceTempMessage(localId, res.data)
                PostOutcome.POSTED
            }
            is VyomHttpResult.Error -> {
                val next = pendingQueue.enqueue(
                    role = role,
                    content = clean,
                    device = VyomHubDefaults.DEVICE_ID,
                    createdAtMillis = System.currentTimeMillis(),
                    id = localId,
                )
                _uiState.update { it.copy(pendingSyncCount = next.size) }
                if (res.isUnauthorized) {
                    handleHttpError(res, contextLabel)
                    PostOutcome.UNAUTHORIZED
                } else {
                    Log.w(TAG, "$contextLabel queued offline (${res.code}): ${res.message}")
                    PostOutcome.QUEUED
                }
            }
        }
    }

    private fun flushPendingQueue(showToastOnSuccess: Boolean) {
        if (!secretStore.hasSecret() || _uiState.value.isUnauthorized) {
            _uiState.update { it.copy(pendingSyncCount = pendingQueue.count()) }
            return
        }
        if (pendingQueue.count() == 0) {
            _uiState.update { it.copy(pendingSyncCount = 0) }
            return
        }
        viewModelScope.launch {
            if (!queueFlushMutex.tryLock()) return@launch
            try {
                _uiState.update { it.copy(isFlushingQueue = true) }
                var flushed = 0
                val snapshot = pendingQueue.loadAll().sortedBy { it.createdAtMillis }
                for (item in snapshot) {
                    if (!secretStore.hasSecret() || _uiState.value.isUnauthorized) break
                    when (val res = client.postMessage(item.role, item.content, item.device)) {
                        is VyomHttpResult.Success -> {
                            val remaining = pendingQueue.removeById(item.id)
                            replaceTempMessage(item.id, res.data)
                            flushed++
                            _uiState.update { it.copy(pendingSyncCount = remaining.size) }
                        }
                        is VyomHttpResult.Error -> {
                            if (res.isUnauthorized) {
                                handleHttpError(res, "Queue sync")
                            } else {
                                pendingQueue.incrementAttempt(item.id)
                                Log.w(TAG, "Queue flush paused (${res.code}): ${res.message}")
                            }
                            break
                        }
                    }
                }
                val left = pendingQueue.count()
                val summary = when {
                    flushed > 0 && left == 0 -> "Synced $flushed queued message${if (flushed == 1) "" else "s"}."
                    flushed > 0 -> "Synced $flushed, $left still pending."
                    left > 0 -> "$left message${if (left == 1) "" else "s"} waiting to sync."
                    else -> ""
                }
                _uiState.update {
                    it.copy(
                        isFlushingQueue = false,
                        pendingSyncCount = left,
                        lastQueueFlushSummary = summary,
                    )
                }
                if (showToastOnSuccess && flushed > 0) {
                    showToast("Cloud Sync Complete", summary, false)
                }
            } finally {
                queueFlushMutex.unlock()
            }
        }
    }

    /**
     * Re-establishes the live mobile WebSocket when returning to foreground or after a drop.
     * Cloudflare Worker /health reports mobileOnline strictly based on an active /ws socket.
     */
    fun ensureSocketConnected() {
        if (!ownerAccessChecker()) return
        if (!secretStore.hasSecret() || secretStore.loadBaseUrl().isBlank() || _uiState.value.isUnauthorized) return
        if (!client.isSocketActive() && _uiState.value.socketState != VyomSocketState.CONNECTING) {
            client.connectWebSocket()
        }
    }

    fun saveSettings(secretInput: String, baseUrlInput: String) {
        if (!ownerAccessChecker()) return
        if (!secretStore.isUrlInputValidOrEmpty(baseUrlInput)) {
            val urlErr = "Invalid Worker Base URL. Enter an http:// or https:// URL."
            _uiState.update {
                it.copy(
                    authErrorMessage = urlErr,
                    testConnectionResult = urlErr,
                    statusBanner = urlErr,
                )
            }
            return
        }

        val savedUrl = secretStore.saveBaseUrl(baseUrlInput)
        val cleanSecret = secretInput.trim()
        val attemptedNewSecret = cleanSecret.isNotEmpty()
        val secretSaved = if (attemptedNewSecret) {
            secretStore.saveSecret(cleanSecret)
        } else {
            secretStore.hasSecret()
        }

        val errorMsg = if (attemptedNewSecret && !secretSaved) {
            "Could not save VYOM_SECRET securely on this device. Please try again."
        } else {
            ""
        }

        _uiState.update {
            it.copy(
                baseUrl = savedUrl,
                hasSecret = secretStore.hasSecret(),
                maskedSecretPreview = secretStore.getMaskedPreview(),
                isUnauthorized = false,
                authErrorMessage = errorMsg,
                testConnectionResult = if (errorMsg.isNotEmpty()) errorMsg else "",
                statusBanner = when {
                    errorMsg.isNotEmpty() -> errorMsg
                    savedUrl.isBlank() -> "Enter Worker Base URL in Settings to connect."
                    secretSaved -> "Connecting to vyom-hub…"
                    else -> "Enter VYOM_SECRET to connect."
                },
            )
        }

        if (savedUrl.isBlank()) {
            client.disconnectWebSocket()
            return
        }

        if (secretStore.hasSecret()) {
            syncContext(showSpinner = true)
            client.connectWebSocket()
            flushPendingQueue(showToastOnSuccess = true)
        }
    }

    fun clearSecret() {
        secretStore.clearSecret()
        client.disconnectWebSocket()
        _uiState.update {
            it.copy(
                hasSecret = false,
                maskedSecretPreview = "",
                isUnauthorized = false,
                authErrorMessage = "",
                socketState = VyomSocketState.DISCONNECTED,
                testConnectionResult = "",
            )
        }
    }

    fun testConnection(probeTimeoutMs: Long? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(testConnectionInProgress = true, testConnectionResult = "") }
            val health = client.fetchHealth(sendSecret = true, timeoutMs = probeTimeoutMs)
            val resultMessage = when {
                health.ok -> {
                    if (!client.isSocketActive() && secretStore.hasSecret() && secretStore.loadBaseUrl().isNotBlank()) {
                        client.connectWebSocket()
                    }
                    val secretNote = if (secretStore.hasSecret()) "" else " · Secret not saved"
                    "OK · /health reachable (${health.service.ifBlank { "vyom-hub" }}) · Mobile ${if (health.mobileOnline || client.isSocketActive()) "ONLINE" else "OFFLINE"} · PC ${if (health.pcOnline) "ONLINE" else "OFFLINE"}$secretNote"
                }
                health.errorKind == VyomHealthErrorKind.MISSING_URL ->
                    "Missing URL — enter your PC Hub Base URL in Settings first."
                health.errorKind == VyomHealthErrorKind.UNAUTHORIZED ->
                    "Wrong secret (HTTP 401/403) — VYOM_SECRET rejected by PC Hub."
                health.errorKind == VyomHealthErrorKind.TIMEOUT ->
                    "Timed out — PC Hub /health did not respond in time."
                health.errorKind == VyomHealthErrorKind.UNREACHABLE_HOST ->
                    "Host unreachable — ${VyomHubClient.redactSecrets(health.error ?: "check URL or network")}"
                else ->
                    "Hub error — ${VyomHubClient.redactSecrets(health.error ?: "HTTP or network failure")}"
            }
            _uiState.update { cur ->
                val isUnauth = health.errorKind == VyomHealthErrorKind.UNAUTHORIZED
                cur.copy(
                    testConnectionInProgress = false,
                    health = health,
                    deviceStatus = if (health.ok) {
                        cur.deviceStatus.copy(
                            pcOnline = health.pcOnline,
                            mobileOnline = health.mobileOnline,
                        )
                    } else {
                        cur.deviceStatus
                    },
                    isUnauthorized = if (health.ok) false else isUnauth || cur.isUnauthorized,
                    authErrorMessage = when {
                        health.ok -> ""
                        isUnauth -> "401 Unauthorized — check VYOM_SECRET in Settings."
                        else -> cur.authErrorMessage
                    },
                    socketState = if (isUnauth) VyomSocketState.UNAUTHORIZED else cur.socketState,
                    testConnectionResult = resultMessage,
                )
            }
        }
    }

    fun setSpeakRepliesAloud(enabled: Boolean) {
        secretStore.setSpeakRepliesEnabled(enabled)
        _uiState.update { it.copy(speakRepliesAloud = enabled) }
    }

    fun setVibrateOnIncomingCommand(enabled: Boolean) {
        secretStore.setVibrateOnCommandEnabled(enabled)
        _uiState.update { it.copy(vibrateOnIncomingCommand = enabled) }
    }

    private fun appendSyncedMessageIfNew(msg: VyomMessage) {
        _uiState.update { cur ->
            val duplicate = cur.messages.any { existing ->
                val windowMs = if (existing.id.startsWith("local_") && existing.device == msg.device) 15_000L else 3_000L
                existing.id == msg.id ||
                    (existing.role == msg.role &&
                        existing.content == msg.content &&
                        kotlin.math.abs(existing.timestamp - msg.timestamp) < windowMs)
            }
            if (duplicate) cur else cur.copy(messages = (cur.messages + msg).sortedBy { it.timestamp })
        }
    }

    private fun replaceTempMessage(tempId: String, serverMsg: VyomMessage) {
        _uiState.update { cur ->
            val replaced = cur.messages.map { if (it.id == tempId) serverMsg else it }
            cur.copy(messages = replaced.distinctBy { it.id })
        }
    }

    private fun handleHttpError(error: VyomHttpResult.Error, contextLabel: String) {
        if (error.isUnauthorized) {
            client.disconnectWebSocket()
            _uiState.update {
                it.copy(
                    isUnauthorized = true,
                    authErrorMessage = "401 Unauthorized during $contextLabel — re-enter VYOM_SECRET in Settings.",
                    socketState = VyomSocketState.UNAUTHORIZED,
                )
            }
            showToast("401 Unauthorized", "Check VYOM_SECRET in Settings.", true)
        } else {
            _uiState.update { it.copy(chatError = "$contextLabel failed: ${error.message}") }
        }
    }

    private fun showToast(title: String, message: String, isError: Boolean) {
        val toastId = System.currentTimeMillis()
        _uiState.update {
            it.copy(toastBanner = VyomToastBanner(toastId, title, message, isError))
        }
        toastClearJob?.cancel()
        toastClearJob = viewModelScope.launch(Dispatchers.Main) {
            delay(4_500L)
            if (_uiState.value.toastBanner?.id == toastId) {
                _uiState.update { it.copy(toastBanner = null) }
            }
        }
    }

    suspend fun sendAgentPcCommand(action: String, paramsJson: String): VyomCommandResponse {
        val params = try {
            if (paramsJson.isNotBlank()) JSONObject(paramsJson) else JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }
        return client.sendPcCommand(action = action, params = params)
    }

    override fun onCleared() {
        localExecutor.shutdown()
        client.release()
        super.onCleared()
    }
}
