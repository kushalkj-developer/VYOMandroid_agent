package com.example.chatspace

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatspace.agent.AgentProtocolParser
import com.example.chatspace.agent.AgentSafetyPolicy
import com.example.chatspace.agent.AgentToolExecutor
import com.example.chatspace.data.ChatSpaceStorageMapper
import com.example.chatspace.data.ChatSpaceStore
import com.example.dualstorage.LocalRoomStorageRepository
import com.example.dualstorage.StorageMode
import com.example.dualstorage.StorageRepositoryProvider
import com.example.dualstorage.UserConfigStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.chatspace.extras.ChatExtrasStore
import com.example.chatspace.extras.ChatTaskNotifier
import com.example.chatspace.extras.SavedPromptItem
import com.example.chatspace.editor.CodeEditorState
import com.example.chatspace.editor.CodeWorkspaceManager
import com.example.chatspace.media.ComposerMediaMode
import com.example.chatspace.media.ImageGenerationClient
import com.example.chatspace.media.MediaApiFormat
import com.example.chatspace.media.MediaGenerationProfile
import com.example.chatspace.media.MediaModelOption
import com.example.chatspace.media.MediaModelResolver
import com.example.chatspace.media.MediaProfileKind
import com.example.chatspace.media.MediaProfilesStore
import com.example.chatspace.media.VideoGenerationClient
import com.example.chatspace.media.VideoJobProgress
import com.example.chatspace.model.AgentActionLogEntry
import com.example.chatspace.model.AgentChecklistItem
import com.example.chatspace.model.AgentPlanProposal
import com.example.chatspace.model.AgentStepKind
import com.example.chatspace.model.AgentStepStatus
import com.example.chatspace.model.AgentTimelineStep
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatAttachment
import com.example.chatspace.model.ChatGenerationRequest
import com.example.chatspace.model.ChatKeystoreCrypto
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatMode
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatSpaceSection
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ChatWorkspace
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.PendingFileDiff
import com.example.chatspace.model.PendingToolApproval
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.model.ThinkingLevelOption
import org.json.JSONObject
import com.example.chatspace.providers.ChatHttpErrorFormatter
import com.example.chatspace.providers.ChatProviderRegistry
import com.example.chatspace.providers.ChatStreamEvent
import com.example.chatspace.search.SearchProviderType
import com.example.chatspace.search.SearchSource
import com.example.chatspace.search.WebSearchClient
import com.example.chatspace.search.WebSearchConfig
import com.example.chatspace.router.CatalogDiscoveryState
import com.example.chatspace.router.CatalogSyncResult
import com.example.chatspace.router.KeyUsageMetrics
import com.example.chatspace.router.ModelDiscoveryResult
import com.example.chatspace.router.PoolKeyConfig
import com.example.chatspace.router.ProviderPreset
import com.example.chatspace.router.RoutingMode
import com.example.chatspace.router.SyncedProviderOverlay
import com.example.chatspace.router.UnifiedAiRequest
import com.example.chatspace.router.UnifiedAiStreamEvent
import com.example.chatspace.router.UnifiedChatMessage
import com.example.chatspace.router.VyomKeyPoolStore
import com.example.chatspace.router.VyomModelDiscovery
import com.example.chatspace.router.VyomSmartRouter
import com.example.chatspace.terminal.RuntimeToolStatus
import com.example.chatspace.ui.CompareResultUi
import com.example.chatspace.terminal.TerminalApprovalDecision
import com.example.chatspace.terminal.TerminalApprovalPolicy
import com.example.chatspace.terminal.TerminalCommandEngine
import com.example.chatspace.terminal.TerminalLine
import com.example.chatspace.terminal.TerminalLineKind
import com.example.chatspace.terminal.TerminalSession
import com.example.chatspace.terminal.TerminalStreamEvent
import com.example.chatspace.terminal.TerminalTarget
import com.example.hub.VyomCommandResponse
import com.example.voice.EncryptedApiKeyStore
import com.example.vyomcore.VyomApiProjectSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class TestConnectionState(
    val providerId: String? = null,
    val isTesting: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

data class ChatSpaceUiState(
    val workspaces: List<ChatWorkspace> = emptyList(),
    val selectedWorkspaceId: String = ChatSpaceStore.DEFAULT_WORKSPACE_ID,
    val threads: List<ChatThread> = emptyList(),
    val activeThreadId: String? = null,
    val providers: List<ModelProviderConfig> = emptyList(),
    val selectedProviderId: String? = null,
    val activeMode: ChatMode = ChatMode.CHAT,
    val thinkingLevel: ThinkingLevelOption = ThinkingLevelOption.MEDIUM,
    val draftText: String = "",
    val pendingAttachments: List<ChatAttachment> = emptyList(),
    val isStreaming: Boolean = false,
    val isDictating: Boolean = false,
    val historySearchQuery: String = "",
    val historyWorkspaceFilterId: String? = null,
    val migratedCountBanner: Int = 0,
    val testConnectionState: TestConnectionState = TestConnectionState(),
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val reuseExistingGeminiEnabled: Boolean = false,
    val existingGeminiAvailable: Boolean = false,
    val pendingToolApproval: PendingToolApproval? = null,
    val pendingApprovalCanAlwaysAllow: Boolean = false,
    val actionLog: List<AgentActionLogEntry> = emptyList(),
    val pendingSettingsApiType: ProviderApiType? = null,
    val showTerminalTab: Boolean = false,
    val terminalSessions: List<TerminalSession> = listOf(TerminalSession(id = "term_1", title = "sh-1")),
    val activeTerminalSessionId: String = "term_1",
    val runtimeTools: List<RuntimeToolStatus> = emptyList(),
    val safeCommandAllowlist: Set<String> = emptySet(),
    val pcBridgeConnected: Boolean = false,
    val webSearchConfig: WebSearchConfig = WebSearchConfig(),
    val webSearchToggleOn: Boolean = false,
    val savedPrompts: List<SavedPromptItem> = emptyList(),
    val workspaceMemory: String = "",
    val autoFallbackEnabled: Boolean = true,
    val isGeneratingImage: Boolean = false,
    val compareResult: CompareResultUi = CompareResultUi(),
    val composerMediaMode: ComposerMediaMode = ComposerMediaMode.TEXT,
    val mediaProfiles: List<MediaGenerationProfile> = emptyList(),
    val selectedImageModelKey: String? = null,
    val selectedVideoModelKey: String? = null,
    val videoAspectRatio: String = "16:9",
    val videoDurationSeconds: Int = 8,
    val videoJobProgress: VideoJobProgress = VideoJobProgress(),
    val activeSection: ChatSpaceSection = ChatSpaceSection.CHATS,
    val codeEditorState: CodeEditorState = CodeEditorState(),
    val poolKeys: List<PoolKeyConfig> = emptyList(),
    val routingMode: RoutingMode = RoutingMode.BALANCED,
    val pinnedKeyId: String? = null,
    val poolMetrics: Map<String, KeyUsageMetrics> = emptyMap(),
    val catalogDiscoveryState: CatalogDiscoveryState = CatalogDiscoveryState.Idle,
    val syncedCatalogOverlays: List<SyncedProviderOverlay> = emptyList(),
    val lastCatalogSyncMs: Long = 0L,
    val catalogFeedUrl: String = VyomModelDiscovery.DEFAULT_CATALOG_FEED_URL,
    val isCatalogSyncing: Boolean = false,
    val catalogSyncMessage: String? = null,
) {
    val activeRoutingModeLabel: String
        get() = if (poolKeys.any { it.isEnabled }) {
            "${routingMode.shortBadge} (${poolKeys.count { it.isEnabled && !it.isInCooldown }}/${poolKeys.size})"
        } else {
            selectedProvider?.displayLabel ?: "No Model"
        }

    val imageModelOptions: List<MediaModelOption>
        get() = MediaModelResolver.buildImageOptions(mediaProfiles, providers)

    val selectedImageOption: MediaModelOption?
        get() = imageModelOptions.firstOrNull { it.selectionKey == selectedImageModelKey }
            ?: imageModelOptions.firstOrNull()

    val videoModelOptions: List<MediaModelOption>
        get() = MediaModelResolver.buildVideoOptions(mediaProfiles, providers)

    val selectedVideoOption: MediaModelOption?
        get() = videoModelOptions.firstOrNull { it.selectionKey == selectedVideoModelKey }
            ?: videoModelOptions.firstOrNull()

    val activeThread: ChatThread?
        get() = threads.firstOrNull { it.id == activeThreadId }

    val selectedProvider: ModelProviderConfig?
        get() = providers.firstOrNull { it.id == selectedProviderId && it.enabled }
            ?: providers.firstOrNull { it.isDefault && it.enabled }
            ?: providers.firstOrNull { it.enabled }

    val selectedWorkspace: ChatWorkspace?
        get() = workspaces.firstOrNull { it.id == selectedWorkspaceId }
            ?: workspaces.firstOrNull()

    val filteredThreads: List<ChatThread>
        get() {
            val q = historySearchQuery.trim()
            return threads
                .filter { historyWorkspaceFilterId == null || it.workspaceId == historyWorkspaceFilterId }
                .filter { thread ->
                    if (q.isEmpty()) true
                    else thread.title.contains(q, ignoreCase = true) ||
                        thread.messages.any { it.text.contains(q, ignoreCase = true) }
                }
                .sortedWith(
                    compareByDescending<ChatThread> { it.pinned }
                        .thenByDescending { it.updatedAtMillis },
                )
        }
}

class ChatSpaceViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val store = ChatSpaceStore(application)
    private val userConfigStore = UserConfigStore(application)
    private val storageProvider = StorageRepositoryProvider(
        context = application,
        configStore = userConfigStore,
        userIdProvider = {
            runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                ?: LocalRoomStorageRepository.GUEST_LOCAL_USER_ID
        },
    )
    private val persistMutex = Mutex()
    private val lastPersistedThreadHashes = mutableMapOf<String, Int>()
    private val lastPersistedMessageHashes = mutableMapOf<String, Int>()
    private val extrasStore = ChatExtrasStore(application)
    private val webSearchClient = WebSearchClient()
    private val imageGenClient = ImageGenerationClient()
    private val videoGenClient = VideoGenerationClient()
    private val mediaProfilesStore = MediaProfilesStore(application)
    val keyPoolStore = VyomKeyPoolStore(application)
    val smartRouter = VyomSmartRouter(keyPoolStore)
    private var videoJob: Job? = null
    private val existingKeyStore = EncryptedApiKeyStore(application)
    private val toolExecutor = AgentToolExecutor()
    private var pcDispatcher: (suspend (String, String) -> VyomCommandResponse)? = null
    private var terminalEngine = TerminalCommandEngine(pcCommandDispatcher = null)
    private var terminalJob: Job? = null
    private var compareLeftJob: Job? = null
    private var compareRightJob: Job? = null

    private var pendingApprovalContext: PendingApprovalContext? = null

    private data class PendingApprovalContext(
        val threadId: String,
        val assistantMessageId: String,
        val workspaceRoot: File,
        val provider: ModelProviderConfig,
        val apiKey: String,
        val toolName: String,
        val args: JSONObject,
        val summary: String,
        val historyMessages: List<ChatMessage>,
        val stepIndex: Int,
        val accumulatedCostUsd: Double,
    )

    private var existingVyomKeyGetter: () -> String? = {
        resolveExistingVyomKey()
    }
    private var existingVyomModelGetter: () -> String? = {
        resolveExistingVyomModel()
    }

    private val registry = ChatProviderRegistry(
        existingVyomKeyProvider = { existingVyomKeyGetter() },
        existingVyomModelProvider = { existingVyomModelGetter() },
    )

    private val _uiState = MutableStateFlow(ChatSpaceUiState())
    val uiState: StateFlow<ChatSpaceUiState> = _uiState.asStateFlow()

    private var streamingJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null

    init {
        loadInitialState()
    }

    /**
     * Allows host screen to supply live access to VYOM's existing configured Gemini key & model
     * without duplicating API key storage.
     */
    fun bindExistingVyomGeminiSource(
        keyProvider: () -> String?,
        modelProvider: () -> String?,
    ) {
        existingVyomKeyGetter = {
            keyProvider()?.takeIf { it.isNotBlank() } ?: resolveExistingVyomKey()
        }
        existingVyomModelGetter = {
            modelProvider()?.takeIf { it.isNotBlank() } ?: resolveExistingVyomModel()
        }
        refreshExistingGeminiAvailability()
    }

    fun bindPcCommandDispatcher(
        dispatcher: suspend (action: String, paramsJson: String) -> VyomCommandResponse,
    ) {
        pcDispatcher = dispatcher
        terminalEngine = TerminalCommandEngine(pcCommandDispatcher = dispatcher)
        _uiState.update { it.copy(pcBridgeConnected = true) }
    }

    fun setShowTerminalTab(show: Boolean) {
        _uiState.update {
            it.copy(
                showTerminalTab = show,
                activeSection = if (show) ChatSpaceSection.CODE else ChatSpaceSection.CHATS,
                codeEditorState = it.codeEditorState.copy(showBottomTerminal = show),
            )
        }
        if (show && _uiState.value.runtimeTools.isEmpty()) {
            refreshRuntimeProbe()
        }
    }

    fun selectChatSpaceSection(section: ChatSpaceSection) {
        _uiState.update { state ->
            val mediaMode = when (section) {
                ChatSpaceSection.IMAGE_STUDIO -> ComposerMediaMode.IMAGE
                ChatSpaceSection.VIDEO_STUDIO -> ComposerMediaMode.VIDEO
                else -> ComposerMediaMode.TEXT
            }
            state.copy(
                activeSection = section,
                showTerminalTab = section == ChatSpaceSection.CODE && state.codeEditorState.showBottomTerminal,
                composerMediaMode = mediaMode,
                errorBanner = null,
            )
        }
        if (section == ChatSpaceSection.CODE) {
            refreshCodeWorkspaceTree()
            if (_uiState.value.runtimeTools.isEmpty()) {
                refreshRuntimeProbe()
            }
        }
    }

    fun toggleCodeExplorer() {
        _uiState.update {
            it.copy(codeEditorState = it.codeEditorState.copy(showExplorer = !it.codeEditorState.showExplorer))
        }
    }

    fun setCodeBottomTerminalVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                codeEditorState = it.codeEditorState.copy(showBottomTerminal = visible),
                showTerminalTab = visible && it.activeSection == ChatSpaceSection.CODE,
            )
        }
        if (visible && _uiState.value.runtimeTools.isEmpty()) {
            refreshRuntimeProbe()
        }
    }

    fun setCodeCodingAgentSheetVisible(visible: Boolean) {
        _uiState.update {
            it.copy(codeEditorState = it.codeEditorState.copy(showCodingAgentSheet = visible))
        }
    }

    fun refreshCodeWorkspaceTree() {
        val wsRoot = resolveActiveWorkspaceDir()
        viewModelScope.launch(Dispatchers.IO) {
            val nodes = CodeWorkspaceManager.loadTree(wsRoot)
            _uiState.update {
                it.copy(codeEditorState = it.codeEditorState.copy(treeNodes = nodes))
            }
        }
    }

    fun openFileInEditor(relativePath: String) {
        val clean = relativePath.trim().removePrefix("/")
        val existing = _uiState.value.codeEditorState.openTabs.firstOrNull { it.relativePath == clean }
        if (existing != null) {
            _uiState.update {
                it.copy(codeEditorState = it.codeEditorState.copy(activeTabPath = existing.relativePath))
            }
            return
        }
        val wsRoot = resolveActiveWorkspaceDir()
        viewModelScope.launch(Dispatchers.IO) {
            CodeWorkspaceManager.readFile(wsRoot, clean)
                .onSuccess { tab ->
                    _uiState.update { st ->
                        val ed = st.codeEditorState
                        val updatedTabs = ed.openTabs.filterNot { it.relativePath == tab.relativePath } + tab
                        st.copy(
                            codeEditorState = ed.copy(
                                openTabs = updatedTabs,
                                activeTabPath = tab.relativePath,
                                statusMessage = null,
                            ),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(errorBanner = err.message ?: "Could not open $clean")
                    }
                }
        }
    }

    fun selectEditorTab(relativePath: String) {
        _uiState.update {
            it.copy(codeEditorState = it.codeEditorState.copy(activeTabPath = relativePath))
        }
    }

    fun closeEditorTab(relativePath: String) {
        _uiState.update { st ->
            val ed = st.codeEditorState
            val remaining = ed.openTabs.filterNot { it.relativePath == relativePath }
            val nextActive = if (ed.activeTabPath == relativePath) remaining.lastOrNull()?.relativePath else ed.activeTabPath
            st.copy(codeEditorState = ed.copy(openTabs = remaining, activeTabPath = nextActive))
        }
    }

    fun updateActiveEditorDraft(newContent: String) {
        _uiState.update { st ->
            val ed = st.codeEditorState
            val activePath = ed.activeTab?.relativePath ?: return@update st
            st.copy(
                codeEditorState = ed.copy(
                    openTabs = ed.openTabs.map { tab ->
                        if (tab.relativePath == activePath) tab.copy(draftContent = newContent) else tab
                    },
                ),
            )
        }
    }

    fun saveActiveEditorFile() {
        val activeTab = _uiState.value.codeEditorState.activeTab ?: return
        val wsRoot = resolveActiveWorkspaceDir()
        viewModelScope.launch(Dispatchers.IO) {
            CodeWorkspaceManager.saveFile(wsRoot, activeTab.relativePath, activeTab.draftContent)
                .onSuccess { savedTab ->
                    val nodes = CodeWorkspaceManager.loadTree(wsRoot)
                    _uiState.update { st ->
                        val ed = st.codeEditorState
                        st.copy(
                            codeEditorState = ed.copy(
                                treeNodes = nodes,
                                openTabs = ed.openTabs.map { if (it.relativePath == savedTab.relativePath) savedTab else it },
                                statusMessage = "Saved ${savedTab.displayName}",
                            ),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorBanner = err.message ?: "Save failed.") }
                }
        }
    }

    fun revertActiveEditorFile() {
        _uiState.update { st ->
            val ed = st.codeEditorState
            val activePath = ed.activeTab?.relativePath ?: return@update st
            st.copy(
                codeEditorState = ed.copy(
                    openTabs = ed.openTabs.map { tab ->
                        if (tab.relativePath == activePath) tab.copy(draftContent = tab.savedContent) else tab
                    },
                    statusMessage = "Reverted unsaved changes",
                ),
            )
        }
    }

    fun createWorkspaceFile(relativePath: String, initialContent: String = "") {
        val clean = relativePath.trim().removePrefix("/")
        if (clean.isEmpty()) return
        val wsRoot = resolveActiveWorkspaceDir()
        viewModelScope.launch(Dispatchers.IO) {
            CodeWorkspaceManager.createFile(wsRoot, clean, initialContent)
                .onSuccess { newTab ->
                    val nodes = CodeWorkspaceManager.loadTree(wsRoot)
                    _uiState.update { st ->
                        val ed = st.codeEditorState
                        val tabs = ed.openTabs.filterNot { it.relativePath == newTab.relativePath } + newTab
                        st.copy(
                            codeEditorState = ed.copy(
                                treeNodes = nodes,
                                openTabs = tabs,
                                activeTabPath = newTab.relativePath,
                                statusMessage = "Created ${newTab.displayName}",
                            ),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorBanner = err.message ?: "Could not create file.") }
                }
        }
    }

    fun deleteWorkspaceFile(relativePath: String) {
        val wsRoot = resolveActiveWorkspaceDir()
        viewModelScope.launch(Dispatchers.IO) {
            CodeWorkspaceManager.deleteFile(wsRoot, relativePath)
                .onSuccess {
                    val nodes = CodeWorkspaceManager.loadTree(wsRoot)
                    _uiState.update { st ->
                        val ed = st.codeEditorState
                        val remaining = ed.openTabs.filterNot { it.relativePath == relativePath }
                        val nextActive = if (ed.activeTabPath == relativePath) remaining.lastOrNull()?.relativePath else ed.activeTabPath
                        st.copy(
                            codeEditorState = ed.copy(
                                treeNodes = nodes,
                                openTabs = remaining,
                                activeTabPath = nextActive,
                                statusMessage = "Deleted $relativePath",
                            ),
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorBanner = err.message ?: "Delete failed.") }
                }
        }
    }

    fun sendCodeAgentPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        if (_uiState.value.activeMode == ChatMode.CHAT) {
            _uiState.update { it.copy(activeMode = ChatMode.AGENT) }
        }
        val activeFile = _uiState.value.codeEditorState.activeTab
        val fullPrompt = if (activeFile != null) {
            "Active editor file: `${activeFile.relativePath}` (${activeFile.language.label})\n\n$clean"
        } else {
            clean
        }
        sendMessage(overridePrompt = fullPrompt)
    }

    private fun syncEditorAfterWorkspaceMutation(workspaceRoot: File, relPath: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val nodes = CodeWorkspaceManager.loadTree(workspaceRoot)
            val reopened = relPath?.takeIf { it.isNotBlank() }?.let { path ->
                CodeWorkspaceManager.readFile(workspaceRoot, path).getOrNull()
            }
            _uiState.update { st ->
                val ed = st.codeEditorState
                val nextTabs = if (reopened != null) {
                    val filtered = ed.openTabs.filterNot { it.relativePath == reopened.relativePath }
                    filtered + reopened
                } else {
                    ed.openTabs
                }
                st.copy(
                    codeEditorState = ed.copy(
                        treeNodes = nodes,
                        openTabs = nextTabs,
                        activeTabPath = reopened?.relativePath ?: ed.activeTabPath,
                    ),
                )
            }
        }
    }

    fun refreshRuntimeProbe() {
        viewModelScope.launch {
            val probed = terminalEngine.probePhoneBinaries()
            _uiState.update {
                it.copy(
                    runtimeTools = probed,
                    safeCommandAllowlist = TerminalApprovalPolicy.loadAllowlist(getApplication()),
                )
            }
        }
    }

    fun selectTerminalSession(sessionId: String) {
        _uiState.update { it.copy(activeTerminalSessionId = sessionId) }
    }

    fun createTerminalSession() {
        val nextNum = _uiState.value.terminalSessions.size + 1
        val session = TerminalSession(
            id = "term_${System.currentTimeMillis() % 100000}_$nextNum",
            title = "sh-$nextNum",
            target = _uiState.value.terminalSessions
                .firstOrNull { it.id == _uiState.value.activeTerminalSessionId }
                ?.target ?: TerminalTarget.PHONE_WORKSPACE,
        )
        _uiState.update {
            it.copy(
                terminalSessions = it.terminalSessions + session,
                activeTerminalSessionId = session.id,
            )
        }
    }

    fun closeTerminalSession(sessionId: String) {
        val current = _uiState.value.terminalSessions
        if (current.size <= 1) return
        val remaining = current.filterNot { it.id == sessionId }
        val nextActive = if (_uiState.value.activeTerminalSessionId == sessionId) {
            remaining.first().id
        } else {
            _uiState.value.activeTerminalSessionId
        }
        _uiState.update { it.copy(terminalSessions = remaining, activeTerminalSessionId = nextActive) }
    }

    fun setTerminalTarget(target: TerminalTarget) {
        val activeId = _uiState.value.activeTerminalSessionId
        _uiState.update { state ->
            state.copy(
                terminalSessions = state.terminalSessions.map { s ->
                    if (s.id == activeId) s.copy(target = target) else s
                },
            )
        }
    }

    fun clearActiveTerminalSession() {
        val activeId = _uiState.value.activeTerminalSessionId
        _uiState.update { state ->
            state.copy(
                terminalSessions = state.terminalSessions.map { s ->
                    if (s.id == activeId) s.copy(lines = emptyList()) else s
                },
            )
        }
    }

    fun removeSafeCommand(command: String) {
        val updated = TerminalApprovalPolicy.removeSafeCommand(getApplication(), command)
        _uiState.update { it.copy(safeCommandAllowlist = updated) }
    }

    fun stopTerminalCommand() {
        terminalJob?.cancel()
        terminalJob = null
        val activeId = _uiState.value.activeTerminalSessionId
        appendTerminalLine(activeId, TerminalLineKind.SYSTEM, "^C (stopped)")
        setTerminalRunning(activeId, false, exitCode = -1)
    }

    fun runTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val session = _uiState.value.terminalSessions
            .firstOrNull { it.id == _uiState.value.activeTerminalSessionId } ?: return
        if (session.isRunning) return

        val workspaceRoot = resolveActiveWorkspaceDir()
        terminalJob?.cancel()
        terminalJob = viewModelScope.launch {
            executeVisibleTerminalCommand(session.id, cmd, session.target, workspaceRoot)
        }
    }

    private suspend fun executeVisibleTerminalCommand(
        sessionId: String,
        command: String,
        target: TerminalTarget,
        workspaceDir: File,
    ): Pair<Int, String> {
        val currentSession = _uiState.value.terminalSessions.firstOrNull { it.id == sessionId }
        val cwdRel = currentSession?.cwdRelative ?: "."
        val promptLabel = if (target == TerminalTarget.VYOM_PC) {
            "pc$"
        } else {
            if (cwdRel == ".") "ws $" else "ws/$cwdRel $"
        }
        appendTerminalLine(sessionId, TerminalLineKind.COMMAND, "$promptLabel $command")

        // Record history
        _uiState.update { state ->
            state.copy(
                terminalSessions = state.terminalSessions.map { s ->
                    if (s.id == sessionId) {
                        s.copy(commandHistory = (s.commandHistory + command).takeLast(50))
                    } else s
                },
            )
        }

        // Antigravity-style built-in commands
        val lower = command.lowercase(Locale.US)
        when {
            lower == "clear" -> {
                clearActiveTerminalSession()
                return 0 to ""
            }
            lower == "help" -> {
                val helpText = buildString {
                    appendLine("VYOM Terminal · Target: ${target.label}")
                    appendLine("Built-ins: help, clear, pwd, tools, cd <dir>")
                    appendLine("Phone shell runs /system/bin/sh clamped to workspace.")
                    appendLine("Switch target to VYOM PC for git, node, python3, and full shell.")
                }.trimEnd()
                appendTerminalLine(sessionId, TerminalLineKind.SYSTEM, helpText)
                setTerminalOutputSnippet(sessionId, helpText)
                return 0 to helpText
            }
            lower == "pwd" -> {
                val out = if (target == TerminalTarget.VYOM_PC) {
                    "VYOM PC remote shell (working dir managed on PC)"
                } else {
                    File(workspaceDir, cwdRel).canonicalPath
                }
                appendTerminalLine(sessionId, TerminalLineKind.STDOUT, out)
                setTerminalOutputSnippet(sessionId, out)
                return 0 to out
            }
            lower == "tools" -> {
                val toolsList = _uiState.value.runtimeTools.ifEmpty { terminalEngine.probePhoneBinaries() }
                if (_uiState.value.runtimeTools.isEmpty()) {
                    _uiState.update { it.copy(runtimeTools = toolsList) }
                }
                val out = toolsList.joinToString("\n") { t ->
                    if (t.available) "OK  ${t.name} -> ${t.path}" else "--  ${t.name} (use VYOM PC target)"
                }
                appendTerminalLine(sessionId, TerminalLineKind.SYSTEM, out)
                setTerminalOutputSnippet(sessionId, out)
                return 0 to out
            }
            command == "cd" || command.startsWith("cd ") -> {
                if (target == TerminalTarget.VYOM_PC) {
                    appendTerminalLine(sessionId, TerminalLineKind.SYSTEM, "Note: remote PC commands run statelessly; chain `cd dir && cmd`.")
                    return 0 to "stateless PC cd"
                }
                val rawArg = command.removePrefix("cd").trim().ifEmpty { "." }
                val baseDir = File(workspaceDir, cwdRel)
                val resolved = runCatching {
                    val candidate = if (rawArg == ".") workspaceDir else File(baseDir, rawArg).canonicalFile
                    val rootCanon = workspaceDir.canonicalFile
                    if (candidate.path != rootCanon.path && !candidate.path.startsWith(rootCanon.path + File.separator)) {
                        error("Blocked: cannot leave workspace root.")
                    }
                    if (!candidate.exists() || !candidate.isDirectory) {
                        error("No such directory: $rawArg")
                    }
                    candidate
                }
                return resolved.fold(
                    onSuccess = { dir ->
                        val rootCanon = workspaceDir.canonicalFile
                        val rel = dir.toRelativeString(rootCanon).ifBlank { "." }
                        _uiState.update { state ->
                            state.copy(
                                terminalSessions = state.terminalSessions.map { s ->
                                    if (s.id == sessionId) s.copy(cwdRelative = rel) else s
                                },
                            )
                        }
                        appendTerminalLine(sessionId, TerminalLineKind.STDOUT, "cwd: $rel")
                        0 to rel
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "cd failed"
                        appendTerminalLine(sessionId, TerminalLineKind.STDERR, msg)
                        1 to msg
                    },
                )
            }
        }

        val effectiveDir = if (target == TerminalTarget.PHONE_WORKSPACE) {
            File(workspaceDir, cwdRel).takeIf { it.exists() && it.isDirectory } ?: workspaceDir
        } else {
            workspaceDir
        }

        setTerminalRunning(sessionId, true, exitCode = null)
        val collected = StringBuilder()
        var exitCode = 0
        try {
            terminalEngine.runCommand(command, target, effectiveDir).collect { event ->
                when (event) {
                    is TerminalStreamEvent.Output -> {
                        val kind = if (event.isError) TerminalLineKind.STDERR else TerminalLineKind.STDOUT
                        appendTerminalLine(sessionId, kind, event.text)
                        if (collected.length < 8_000) {
                            collected.appendLine(event.text)
                        }
                    }
                    is TerminalStreamEvent.Finished -> {
                        exitCode = event.exitCode
                        val msg = if (event.timedOut) {
                            "[timed out]"
                        } else {
                            "[exit code ${event.exitCode}]"
                        }
                        appendTerminalLine(sessionId, TerminalLineKind.EXIT, msg)
                    }
                    is TerminalStreamEvent.Failed -> {
                        exitCode = -1
                        appendTerminalLine(sessionId, TerminalLineKind.STDERR, event.message)
                        collected.appendLine(event.message)
                    }
                }
            }
        } finally {
            setTerminalOutputSnippet(sessionId, collected.toString().trim().takeLast(600))
            setTerminalRunning(sessionId, false, exitCode = exitCode)
        }
        return exitCode to collected.toString().trim()
    }

    private fun setTerminalOutputSnippet(sessionId: String, snippet: String) {
        if (snippet.isBlank()) return
        _uiState.update { state ->
            state.copy(
                terminalSessions = state.terminalSessions.map { s ->
                    if (s.id == sessionId) s.copy(lastOutputSnippet = snippet) else s
                },
            )
        }
    }

    private fun appendTerminalLine(sessionId: String, kind: TerminalLineKind, text: String) {
        _uiState.update { state ->
            state.copy(
                terminalSessions = state.terminalSessions.map { s ->
                    if (s.id == sessionId) {
                        s.copy(lines = (s.lines + TerminalLine(kind = kind, text = text)).takeLast(500))
                    } else s
                },
            )
        }
    }

    private fun setTerminalRunning(sessionId: String, running: Boolean, exitCode: Int?) {
        _uiState.update { state ->
            state.copy(
                terminalSessions = state.terminalSessions.map { s ->
                    if (s.id == sessionId) s.copy(isRunning = running, lastExitCode = exitCode ?: s.lastExitCode) else s
                },
            )
        }
    }

    private fun resolveActiveWorkspaceDir(): File {
        val ws = _uiState.value.selectedWorkspace
        return File(
            ws?.rootPath?.takeIf { it.isNotBlank() }
                ?: File(getApplication<Application>().filesDir, "vyom_workspaces/default").absolutePath,
        ).apply { mkdirs() }
    }

    fun refreshExistingGeminiAvailability() {
        val available = !existingVyomKeyGetter().isNullOrBlank()
        _uiState.update { it.copy(existingGeminiAvailable = available) }
    }

    fun refreshKeyPool() {
        viewModelScope.launch(Dispatchers.IO) {
            val poolKeys = keyPoolStore.loadKeys()
            val routingMode = keyPoolStore.getRoutingMode()
            val pinnedKeyId = keyPoolStore.getPinnedKeyId()
            val poolMetrics = poolKeys.associate { it.id to keyPoolStore.getMetrics(it.id) }
            val overlays = keyPoolStore.loadSyncedCatalog()
            val lastSync = keyPoolStore.getLastCatalogSyncMs()
            val feedUrl = keyPoolStore.getCatalogFeedUrl()
            _uiState.update {
                it.copy(
                    poolKeys = poolKeys,
                    routingMode = routingMode,
                    pinnedKeyId = pinnedKeyId,
                    poolMetrics = poolMetrics,
                    syncedCatalogOverlays = overlays,
                    lastCatalogSyncMs = lastSync,
                    catalogFeedUrl = feedUrl,
                )
            }
        }
    }

    fun setRoutingMode(mode: RoutingMode) {
        keyPoolStore.setRoutingMode(mode)
        refreshKeyPool()
    }

    fun setPinnedKeyId(id: String?) {
        keyPoolStore.setPinnedKeyId(id)
        refreshKeyPool()
    }

    fun addPoolKey(
        provider: ProviderPreset,
        label: String,
        rawApiKey: String,
        customBaseUrl: String? = null,
        customModelId: String? = null,
        customRpm: Int? = null,
        customRpd: Int? = null,
    ): Boolean {
        if (rawApiKey.isBlank()) return false
        keyPoolStore.saveKey(
            provider = provider,
            label = label,
            rawApiKey = rawApiKey,
            customBaseUrl = customBaseUrl,
            customModelId = customModelId,
            customRpm = customRpm,
            customRpd = customRpd,
        )
        refreshKeyPool()
        return true
    }

    fun deletePoolKey(id: String) {
        keyPoolStore.deleteKey(id)
        refreshKeyPool()
    }

    fun togglePoolKey(id: String, enabled: Boolean) {
        keyPoolStore.toggleKey(id, enabled)
        refreshKeyPool()
    }

    fun clearPoolKeyCooldown(id: String) {
        keyPoolStore.setKeyCooldown(id, 0L, null, null)
        refreshKeyPool()
    }

    fun clearCatalogDiscoveryState() {
        _uiState.update { it.copy(catalogDiscoveryState = CatalogDiscoveryState.Idle) }
    }

    fun updatePoolKeyModel(id: String, modelId: String) {
        keyPoolStore.updateKeyModel(id, modelId)
        refreshKeyPool()
    }

    fun pasteAndActivatePoolKey(
        provider: ProviderPreset,
        rawApiKey: String,
        customBaseUrl: String? = null,
        customModelId: String? = null,
        customLabel: String? = null,
        customRpm: Int? = null,
        customRpd: Int? = null,
        saveDefaultsIfUnavailable: Boolean = true,
    ) {
        val cleanKey = rawApiKey.trim()
        if (cleanKey.isBlank()) {
            _uiState.update {
                it.copy(
                    catalogDiscoveryState = CatalogDiscoveryState.Error(
                        message = "Paste an API key first.",
                        provider = provider,
                        canSaveWithDefaults = false,
                    ),
                )
            }
            return
        }
        val resolvedBaseUrl = customBaseUrl?.trim()?.ifBlank { null } ?: provider.defaultBaseUrl
        if (resolvedBaseUrl.contains("{ACCOUNT_ID}")) {
            _uiState.update {
                it.copy(
                    catalogDiscoveryState = CatalogDiscoveryState.Error(
                        message = "Open Advanced and enter your Cloudflare Account ID in Base URL.",
                        provider = provider,
                        canSaveWithDefaults = false,
                    ),
                )
            }
            return
        }

        _uiState.update {
            it.copy(catalogDiscoveryState = CatalogDiscoveryState.Fetching(provider.displayName))
        }

        viewModelScope.launch {
            val result = VyomModelDiscovery.discoverModels(
                provider = provider,
                baseUrl = resolvedBaseUrl,
                rawApiKey = cleanKey,
                isKeyless = false,
            )
            when (result) {
                is ModelDiscoveryResult.Discovered -> {
                    val chosenModel = customModelId?.trim()?.ifBlank { null } ?: result.recommendedModel
                    keyPoolStore.saveKey(
                        provider = provider,
                        label = customLabel?.trim().orEmpty().ifBlank { "${provider.displayName} Key" },
                        rawApiKey = cleanKey,
                        customBaseUrl = resolvedBaseUrl,
                        customModelId = chosenModel,
                        customRpm = customRpm ?: provider.defaultRpm,
                        customRpd = customRpd ?: provider.defaultRpd,
                        cachedLiveModels = result.models,
                        lastSyncedMs = System.currentTimeMillis(),
                    )
                    refreshKeyPool()
                    _uiState.update {
                        it.copy(
                            catalogDiscoveryState = CatalogDiscoveryState.Success(
                                providerName = provider.displayName,
                                modelCount = result.models.size,
                                usedFallback = false,
                                activeModel = chosenModel,
                            ),
                            statusBanner = "${provider.displayName} active · ${result.models.size} live models found",
                        )
                    }
                }
                is ModelDiscoveryResult.AuthFailed -> {
                    _uiState.update {
                        it.copy(
                            catalogDiscoveryState = CatalogDiscoveryState.Error(
                                message = result.message,
                                provider = provider,
                                canSaveWithDefaults = false,
                            ),
                        )
                    }
                }
                is ModelDiscoveryResult.FallbackToPreset -> {
                    if (saveDefaultsIfUnavailable) {
                        val chosenModel = customModelId?.trim()?.ifBlank { null } ?: result.recommendedModel
                        keyPoolStore.saveKey(
                            provider = provider,
                            label = customLabel?.trim().orEmpty().ifBlank { "${provider.displayName} Key" },
                            rawApiKey = cleanKey,
                            customBaseUrl = resolvedBaseUrl,
                            customModelId = chosenModel,
                            customRpm = customRpm ?: provider.defaultRpm,
                            customRpd = customRpd ?: provider.defaultRpd,
                            cachedLiveModels = result.models,
                            lastSyncedMs = System.currentTimeMillis(),
                        )
                        refreshKeyPool()
                        _uiState.update {
                            it.copy(
                                catalogDiscoveryState = CatalogDiscoveryState.Success(
                                    providerName = provider.displayName,
                                    modelCount = result.models.size,
                                    usedFallback = true,
                                    activeModel = chosenModel,
                                ),
                                statusBanner = "${provider.displayName} saved with preset defaults",
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                catalogDiscoveryState = CatalogDiscoveryState.Error(
                                    message = result.reason,
                                    provider = provider,
                                    canSaveWithDefaults = true,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    fun enableKeylessProvider(provider: ProviderPreset) {
        if (!provider.isKeyless) return
        _uiState.update {
            it.copy(catalogDiscoveryState = CatalogDiscoveryState.Fetching(provider.displayName))
        }
        viewModelScope.launch {
            val result = VyomModelDiscovery.discoverModels(
                provider = provider,
                baseUrl = provider.defaultBaseUrl,
                rawApiKey = null,
                isKeyless = true,
            )
            val (models, recommended, usedFallback) = when (result) {
                is ModelDiscoveryResult.Discovered -> Triple(result.models, result.recommendedModel, false)
                is ModelDiscoveryResult.FallbackToPreset -> Triple(result.models, result.recommendedModel, true)
                is ModelDiscoveryResult.AuthFailed -> Triple(provider.defaultModels, provider.defaultModels.firstOrNull().orEmpty(), true)
            }
            keyPoolStore.saveKeylessEntry(
                provider = provider,
                cachedLiveModels = models,
                recommendedModel = recommended,
                lastSyncedMs = System.currentTimeMillis(),
            )
            refreshKeyPool()
            _uiState.update {
                it.copy(
                    catalogDiscoveryState = CatalogDiscoveryState.Success(
                        providerName = provider.displayName,
                        modelCount = models.size,
                        usedFallback = usedFallback,
                        activeModel = recommended,
                    ),
                    statusBanner = "${provider.displayName} enabled (no key needed)",
                )
            }
        }
    }

    fun syncProviderCatalog(customUrl: String? = null) {
        val targetUrl = customUrl?.trim()?.ifBlank { null } ?: _uiState.value.catalogFeedUrl
        keyPoolStore.setCatalogFeedUrl(targetUrl)
        _uiState.update {
            it.copy(
                isCatalogSyncing = true,
                catalogFeedUrl = targetUrl,
                catalogSyncMessage = null,
            )
        }
        viewModelScope.launch {
            when (val res = VyomModelDiscovery.syncRemoteCatalog(targetUrl)) {
                is CatalogSyncResult.Synced -> {
                    keyPoolStore.saveSyncedCatalog(res.entries, res.syncedAtMs)
                    _uiState.update {
                        it.copy(
                            isCatalogSyncing = false,
                            syncedCatalogOverlays = res.entries,
                            lastCatalogSyncMs = res.syncedAtMs,
                            catalogSyncMessage = "Synced ${res.entries.size} provider entries.",
                        )
                    }
                }
                is CatalogSyncResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            isCatalogSyncing = false,
                            catalogSyncMessage = res.message,
                        )
                    }
                }
            }
        }
    }

    fun executeUnifiedAi(request: UnifiedAiRequest): Flow<UnifiedAiStreamEvent> =
        smartRouter.execute(request)

    private fun resolveExistingVyomKey(): String? {
        val preferred = listOf(
            VyomApiProjectSlot.CHAT,
            VyomApiProjectSlot.AGENT,
            VyomApiProjectSlot.RESEARCH,
            VyomApiProjectSlot.DEVICE,
            VyomApiProjectSlot.ROUTER,
        )
        for (slot in preferred) {
            val k = existingKeyStore.loadSlotKey(slot.slotId)
            if (!k.isNullOrBlank()) return k
        }
        return null
    }

    private fun resolveExistingVyomModel(): String? {
        val prefs = getApplication<Application>().getSharedPreferences("jarvis_voice_prefs", 0)
        val preferred = listOf(
            VyomApiProjectSlot.CHAT,
            VyomApiProjectSlot.AGENT,
            VyomApiProjectSlot.RESEARCH,
            VyomApiProjectSlot.DEVICE,
            VyomApiProjectSlot.ROUTER,
        )
        for (slot in preferred) {
            val model = prefs.getString(slot.modelStorageKey, null)?.trim()
            if (!model.isNullOrBlank()) return model
        }
        return null
    }

    private fun loadInitialState() {
        viewModelScope.launch(Dispatchers.IO) {
            val workspaces = store.loadWorkspaces()
            val providers = store.loadProviders()
            val threads = loadThreadsFromActiveStorage(allowLegacyLocalImport = true)
            val selectedProviderId = store.getSelectedProviderId()
            val selectedWorkspaceId = store.getSelectedWorkspaceId()
                .takeIf { id -> workspaces.any { it.id == id } }
                ?: workspaces.firstOrNull()?.id
                ?: ChatSpaceStore.DEFAULT_WORKSPACE_ID
            val reuseEnabled = providers.any { it.apiType == ProviderApiType.VYOM_GEMINI_REUSE && it.enabled }
            val existingAvailable = !existingVyomKeyGetter().isNullOrBlank()
            val searchCfg = extrasStore.loadSearchConfig()
            val prompts = extrasStore.loadPrompts()
            val wsMemory = extrasStore.loadWorkspaceMemory(selectedWorkspaceId)
            val fallbackEnabled = extrasStore.isAutoFallbackEnabled()
            val mediaProfiles = mediaProfilesStore.loadProfiles()
            val selImgKey = mediaProfilesStore.getSelectedImageKey()
            val selVidKey = mediaProfilesStore.getSelectedVideoKey()
            val vidRatio = mediaProfilesStore.getVideoAspectRatio()
            val vidDuration = mediaProfilesStore.getVideoDurationSeconds()

            val poolKeys = keyPoolStore.loadKeys()
            val routingMode = keyPoolStore.getRoutingMode()
            val pinnedKeyId = keyPoolStore.getPinnedKeyId()
            val poolMetrics = poolKeys.associate { it.id to keyPoolStore.getMetrics(it.id) }

            val initialWsRoot = File(
                workspaces.firstOrNull { it.id == selectedWorkspaceId }?.rootPath?.takeIf { it.isNotBlank() }
                    ?: File(getApplication<Application>().filesDir, "vyom_workspaces/default").absolutePath,
            ).apply { mkdirs() }
            val initialTree = CodeWorkspaceManager.loadTree(initialWsRoot)

            _uiState.update {
                it.copy(
                    workspaces = workspaces,
                    selectedWorkspaceId = selectedWorkspaceId,
                    providers = providers,
                    selectedProviderId = selectedProviderId,
                    threads = threads,
                    activeThreadId = null, // Empty state ("Where should we start?") by default
                    reuseExistingGeminiEnabled = reuseEnabled,
                    existingGeminiAvailable = existingAvailable,
                    webSearchConfig = searchCfg,
                    savedPrompts = prompts,
                    workspaceMemory = wsMemory,
                    autoFallbackEnabled = fallbackEnabled,
                    mediaProfiles = mediaProfiles,
                    selectedImageModelKey = selImgKey,
                    selectedVideoModelKey = selVidKey,
                    videoAspectRatio = vidRatio,
                    videoDurationSeconds = vidDuration,
                    codeEditorState = it.codeEditorState.copy(treeNodes = initialTree),
                    poolKeys = poolKeys,
                    routingMode = routingMode,
                    pinnedKeyId = pinnedKeyId,
                    poolMetrics = poolMetrics,
                )
            }

            // One-time idempotent Console Archive migration (kept strictly local)
            val migrated = store.migrateConsoleArchiveIfNeeded()
            if (migrated > 0) {
                val updatedWorkspaces = store.loadWorkspaces()
                val legacyThreads = store.loadThreads()
                val activeMode = storageProvider.refreshActiveMode()
                val updatedThreads = if (activeMode == StorageMode.LOCAL_ROOM) {
                    persistThreadsToRepository(legacyThreads, forceLocalOnly = true)
                    loadThreadsFromActiveStorage(allowLegacyLocalImport = false)
                } else {
                    loadThreadsFromActiveStorage(allowLegacyLocalImport = false)
                }
                _uiState.update {
                    it.copy(
                        workspaces = updatedWorkspaces,
                        threads = updatedThreads,
                        migratedCountBanner = migrated,
                    )
                }
            }

            // Reload Chat Space threads whenever the user switches Local Room <-> User Firebase in Settings.
            viewModelScope.launch(Dispatchers.IO) {
                userConfigStore.storageModeFlow
                    .distinctUntilChanged()
                    .drop(1)
                    .collect {
                        val reloaded = loadThreadsFromActiveStorage(allowLegacyLocalImport = false)
                        _uiState.update { state ->
                            val keepActive = state.activeThreadId?.takeIf { id -> reloaded.any { it.id == id } }
                            state.copy(
                                threads = reloaded,
                                activeThreadId = keepActive,
                            )
                        }
                    }
            }
        }
    }

    fun dismissMigratedBanner() {
        _uiState.update { it.copy(migratedCountBanner = 0) }
    }

    fun dismissBanners() {
        _uiState.update { it.copy(statusBanner = null, errorBanner = null) }
    }

    fun updateDraftText(text: String) {
        _uiState.update { it.copy(draftText = text) }
    }

    fun setHistorySearchQuery(query: String) {
        _uiState.update { it.copy(historySearchQuery = query) }
    }

    fun setHistoryWorkspaceFilter(workspaceId: String?) {
        _uiState.update { it.copy(historyWorkspaceFilterId = workspaceId) }
    }

    fun selectWorkspace(workspaceId: String) {
        store.setSelectedWorkspaceId(workspaceId)
        val mem = extrasStore.loadWorkspaceMemory(workspaceId)
        _uiState.update {
            it.copy(
                selectedWorkspaceId = workspaceId,
                workspaceMemory = mem,
                codeEditorState = it.codeEditorState.copy(openTabs = emptyList(), activeTabPath = null),
            )
        }
        refreshCodeWorkspaceTree()
    }

    fun createWorkspace(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val slug = clean.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "ws" }
        val dir = File(getApplication<Application>().filesDir, "vyom_workspaces/${slug}_${System.currentTimeMillis() % 10000}").apply {
            mkdirs()
        }
        val ws = ChatWorkspace(
            name = clean,
            rootPath = dir.absolutePath,
        )
        val updated = _uiState.value.workspaces + ws
        _uiState.update {
            it.copy(
                workspaces = updated,
                selectedWorkspaceId = ws.id,
                workspaceMemory = "",
                codeEditorState = it.codeEditorState.copy(openTabs = emptyList(), activeTabPath = null),
            )
        }
        refreshCodeWorkspaceTree()
        viewModelScope.launch(Dispatchers.IO) {
            store.saveWorkspaces(updated)
            store.setSelectedWorkspaceId(ws.id)
        }
    }

    fun selectProvider(providerId: String) {
        store.setSelectedProviderId(providerId)
        _uiState.update { it.copy(selectedProviderId = providerId, errorBanner = null) }
    }

    fun setThinkingLevel(level: ThinkingLevelOption) {
        _uiState.update { it.copy(thinkingLevel = level) }
    }

    fun setChatMode(mode: ChatMode) {
        _uiState.update { it.copy(activeMode = mode) }
    }

    // ---- Phase 4 & 5 Controls ----

    fun setWebSearchToggle(enabled: Boolean) {
        _uiState.update { it.copy(webSearchToggleOn = enabled) }
    }

    fun saveWebSearchConfig(
        provider: SearchProviderType,
        endpointUrl: String,
        rawApiKey: String,
        enabled: Boolean,
    ) {
        val current = _uiState.value.webSearchConfig
        val next = WebSearchConfig(
            provider = provider,
            endpointUrl = endpointUrl.trim(),
            keyPreview = if (rawApiKey.isNotBlank()) ChatKeystoreCrypto.maskApiKey(rawApiKey) else current.keyPreview,
            enabled = enabled,
        )
        extrasStore.saveSearchConfig(next, rawApiKey)
        _uiState.update {
            it.copy(
                webSearchConfig = extrasStore.loadSearchConfig(),
                statusBanner = "Saved ${provider.displayName} search settings.",
            )
        }
    }

    fun setAutoFallbackEnabled(enabled: Boolean) {
        extrasStore.setAutoFallbackEnabled(enabled)
        _uiState.update { it.copy(autoFallbackEnabled = enabled) }
    }

    fun addSavedPrompt(title: String, content: String) {
        val cleanTitle = title.trim()
        val cleanBody = content.trim()
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) return
        val updated = listOf(SavedPromptItem(title = cleanTitle, content = cleanBody)) + _uiState.value.savedPrompts
        extrasStore.savePrompts(updated)
        _uiState.update { it.copy(savedPrompts = updated) }
    }

    fun deleteSavedPrompt(id: String) {
        val updated = _uiState.value.savedPrompts.filterNot { it.id == id }
        extrasStore.savePrompts(updated)
        _uiState.update { it.copy(savedPrompts = updated) }
    }

    fun saveWorkspaceMemory(text: String) {
        val wsId = _uiState.value.selectedWorkspaceId
        extrasStore.saveWorkspaceMemory(wsId, text)
        _uiState.update {
            it.copy(
                workspaceMemory = text.trim(),
                statusBanner = "Saved project memory for ${_uiState.value.selectedWorkspace?.name ?: "workspace"}.",
            )
        }
    }

    fun sendTerminalOutputToChat(snippet: String) {
        val clean = snippet.trim()
        if (clean.isEmpty()) return
        _uiState.update {
            it.copy(
                showTerminalTab = false,
                draftText = "Explain this terminal output:\n```\n$clean\n```",
            )
        }
    }

    // ---- Separate Image & Video Studio Controls ----

    fun setComposerMediaMode(mode: ComposerMediaMode) {
        _uiState.update { it.copy(composerMediaMode = mode, errorBanner = null) }
    }

    fun selectImageModelOption(selectionKey: String) {
        mediaProfilesStore.setSelectedImageKey(selectionKey)
        _uiState.update { it.copy(selectedImageModelKey = selectionKey, errorBanner = null) }
    }

    fun selectVideoModelOption(selectionKey: String) {
        mediaProfilesStore.setSelectedVideoKey(selectionKey)
        _uiState.update { it.copy(selectedVideoModelKey = selectionKey, errorBanner = null) }
    }

    fun setVideoAspectRatio(ratio: String) {
        mediaProfilesStore.setVideoAspectRatio(ratio)
        _uiState.update { it.copy(videoAspectRatio = ratio) }
    }

    fun setVideoDurationSeconds(seconds: Int) {
        mediaProfilesStore.setVideoDurationSeconds(seconds)
        _uiState.update { it.copy(videoDurationSeconds = seconds) }
    }

    fun saveMediaProfile(
        existingId: String?,
        kind: MediaProfileKind,
        name: String,
        apiFormat: MediaApiFormat,
        baseUrl: String,
        modelId: String,
        rawApiKey: String,
    ): Result<MediaGenerationProfile> {
        val cleanBase = ChatHttpErrorFormatter.normalizeBaseUrl(baseUrl)
        val cleanModel = modelId.trim()
        val cleanKey = rawApiKey.trim()
        if (cleanBase.isBlank()) return Result.failure(IllegalArgumentException("Base URL is required."))
        if (cleanModel.isBlank()) return Result.failure(IllegalArgumentException("Model ID is required."))
        if (existingId == null && cleanKey.isBlank()) {
            return Result.failure(IllegalArgumentException("API key is required."))
        }
        val id = existingId ?: UUID.randomUUID().toString()
        val prev = _uiState.value.mediaProfiles.firstOrNull { it.id == id }
        val preview = if (cleanKey.isNotEmpty()) {
            mediaProfilesStore.saveApiKey(id, cleanKey)
            ChatKeystoreCrypto.maskApiKey(cleanKey)
        } else {
            prev?.keyPreview.orEmpty()
        }
        val profile = MediaGenerationProfile(
            id = id,
            kind = kind,
            name = name.trim(),
            apiFormat = apiFormat,
            baseUrl = cleanBase,
            modelId = cleanModel,
            keyPreview = preview,
            enabled = prev?.enabled ?: true,
            updatedAtMillis = System.currentTimeMillis(),
        )
        val updated = _uiState.value.mediaProfiles.filterNot { it.id == id } + profile
        mediaProfilesStore.saveProfiles(updated)
        val selKey = "profile:$id"
        if (kind == MediaProfileKind.IMAGE && _uiState.value.selectedImageModelKey == null) {
            mediaProfilesStore.setSelectedImageKey(selKey)
        }
        if (kind == MediaProfileKind.VIDEO && _uiState.value.selectedVideoModelKey == null) {
            mediaProfilesStore.setSelectedVideoKey(selKey)
        }
        _uiState.update {
            it.copy(
                mediaProfiles = updated,
                selectedImageModelKey = if (kind == MediaProfileKind.IMAGE && it.selectedImageModelKey == null) selKey else it.selectedImageModelKey,
                selectedVideoModelKey = if (kind == MediaProfileKind.VIDEO && it.selectedVideoModelKey == null) selKey else it.selectedVideoModelKey,
                statusBanner = "Saved ${kind.label} profile ${profile.displayLabel} (key encrypted).",
                errorBanner = null,
            )
        }
        return Result.success(profile)
    }

    fun toggleMediaProfileEnabled(profileId: String, enabled: Boolean) {
        val updated = _uiState.value.mediaProfiles.map {
            if (it.id == profileId) it.copy(enabled = enabled) else it
        }
        mediaProfilesStore.saveProfiles(updated)
        _uiState.update { it.copy(mediaProfiles = updated) }
    }

    fun deleteMediaProfile(profileId: String) {
        val updated = _uiState.value.mediaProfiles.filterNot { it.id == profileId }
        mediaProfilesStore.deleteApiKey(profileId)
        mediaProfilesStore.saveProfiles(updated)
        val targetKey = "profile:$profileId"
        val nextImgKey = if (_uiState.value.selectedImageModelKey == targetKey) null else _uiState.value.selectedImageModelKey
        val nextVidKey = if (_uiState.value.selectedVideoModelKey == targetKey) null else _uiState.value.selectedVideoModelKey
        if (nextImgKey == null) mediaProfilesStore.setSelectedImageKey(null)
        if (nextVidKey == null) mediaProfilesStore.setSelectedVideoKey(null)
        _uiState.update {
            it.copy(
                mediaProfiles = updated,
                selectedImageModelKey = nextImgKey,
                selectedVideoModelKey = nextVidKey,
            )
        }
    }

    fun submitComposerForActiveMode() {
        when (_uiState.value.composerMediaMode) {
            ComposerMediaMode.TEXT -> sendMessage()
            ComposerMediaMode.IMAGE -> {
                val prompt = _uiState.value.draftText.trim()
                if (prompt.isNotEmpty()) {
                    _uiState.update { it.copy(draftText = "") }
                    generateImageFromPrompt(prompt)
                }
            }
            ComposerMediaMode.VIDEO -> {
                val prompt = _uiState.value.draftText.trim()
                if (prompt.isNotEmpty()) {
                    _uiState.update { it.copy(draftText = "") }
                    generateVideoFromPrompt(prompt)
                }
            }
        }
    }

    private fun resolveMediaOptionApiKey(option: MediaModelOption): String {
        return if (option.isDedicatedProfile) {
            mediaProfilesStore.loadApiKey(option.sourceId)
        } else if (option.config.apiType == ProviderApiType.VYOM_GEMINI_REUSE) {
            existingVyomKeyGetter().orEmpty()
        } else {
            store.loadApiKey(option.sourceId).orEmpty()
        }
    }

    fun generateImageFromPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.isGeneratingImage) return
        val option = _uiState.value.selectedImageOption
        if (option == null) {
            _uiState.update { it.copy(errorBanner = "Configure an Image model in Settings > Models first.") }
            return
        }
        val apiKey = resolveMediaOptionApiKey(option)
        val config = option.config.copy(
            capabilities = option.config.capabilities.copy(imageGen = true),
            modelId = if (option.config.apiType == ProviderApiType.VYOM_GEMINI_REUSE && option.config.modelId.isBlank()) {
                existingVyomModelGetter().orEmpty()
            } else {
                option.config.modelId
            },
        )
        _uiState.update { it.copy(isGeneratingImage = true, errorBanner = null) }
        viewModelScope.launch {
            val result = imageGenClient.generateAndSaveToGallery(
                context = getApplication(),
                prompt = clean,
                config = config,
                apiKey = apiKey,
            )
            result.onSuccess { generated ->
                val userMsg = ChatMessage(role = ChatRole.USER, text = "Generate image: $clean")
                val att = ChatAttachment(
                    kind = AttachmentKind.IMAGE,
                    displayName = generated.displayName,
                    mimeType = generated.mimeType,
                    uriString = generated.uriString,
                )
                val assistantMsg = ChatMessage(
                    role = ChatRole.ASSISTANT,
                    text = "Saved to Pictures/VYOM (${generated.displayName}).",
                    attachments = listOf(att),
                    providerLabel = option.displayLabel,
                    modelId = config.modelId.ifBlank { null },
                )
                val current = _uiState.value.activeThread
                val threadId = current?.id ?: UUID.randomUUID().toString()
                val updatedThread = if (current == null) {
                    ChatThread(
                        id = threadId,
                        workspaceId = _uiState.value.selectedWorkspaceId,
                        title = buildThreadTitle("Image: $clean"),
                        messages = listOf(userMsg, assistantMsg),
                    )
                } else {
                    current.copy(
                        messages = current.messages + userMsg + assistantMsg,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                }
                updateThreads { list -> list.filterNot { it.id == threadId } + updatedThread }
                _uiState.update {
                    it.copy(
                        activeThreadId = threadId,
                        isGeneratingImage = false,
                        statusBanner = "Image saved to gallery.",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingImage = false,
                        errorBanner = err.message ?: "Image generation failed.",
                    )
                }
            }
        }
    }

    fun generateVideoFromPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.videoJobProgress.isRunning) return
        val option = _uiState.value.selectedVideoOption
        if (option == null) {
            _uiState.update { it.copy(errorBanner = "Configure a Video model in Settings > Models first.") }
            return
        }
        val apiKey = resolveMediaOptionApiKey(option)
        val config = option.config.copy(
            capabilities = option.config.capabilities.copy(videoGen = true),
            modelId = if (option.config.apiType == ProviderApiType.VYOM_GEMINI_REUSE && option.config.modelId.isBlank()) {
                existingVyomModelGetter().orEmpty()
            } else {
                option.config.modelId
            },
        )
        val ratio = _uiState.value.videoAspectRatio
        val duration = _uiState.value.videoDurationSeconds
        _uiState.update {
            it.copy(
                errorBanner = null,
                videoJobProgress = VideoJobProgress(
                    isRunning = true,
                    phaseLabel = "Submitting video job…",
                    elapsedSeconds = 0,
                    prompt = clean,
                ),
            )
        }
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            val result = videoGenClient.generateAndSaveToGallery(
                context = getApplication(),
                prompt = clean,
                config = config,
                apiKey = apiKey,
                aspectRatio = ratio,
                durationSeconds = duration,
                onProgress = { label, sec ->
                    _uiState.update { st ->
                        st.copy(
                            videoJobProgress = st.videoJobProgress.copy(
                                isRunning = true,
                                phaseLabel = label,
                                elapsedSeconds = sec,
                            ),
                        )
                    }
                },
            )
            result.onSuccess { generated ->
                val userMsg = ChatMessage(role = ChatRole.USER, text = "Generate video ($ratio · ${duration}s): $clean")
                val att = ChatAttachment(
                    kind = AttachmentKind.VIDEO,
                    displayName = generated.displayName,
                    mimeType = generated.mimeType,
                    uriString = generated.uriString,
                )
                val assistantMsg = ChatMessage(
                    role = ChatRole.ASSISTANT,
                    text = "Video saved to Movies/VYOM (${generated.displayName}).",
                    attachments = listOf(att),
                    providerLabel = option.displayLabel,
                    modelId = config.modelId.ifBlank { null },
                )
                val current = _uiState.value.activeThread
                val threadId = current?.id ?: UUID.randomUUID().toString()
                val updatedThread = if (current == null) {
                    ChatThread(
                        id = threadId,
                        workspaceId = _uiState.value.selectedWorkspaceId,
                        title = buildThreadTitle("Video: $clean"),
                        messages = listOf(userMsg, assistantMsg),
                    )
                } else {
                    current.copy(
                        messages = current.messages + userMsg + assistantMsg,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                }
                updateThreads { list -> list.filterNot { it.id == threadId } + updatedThread }
                _uiState.update {
                    it.copy(
                        activeThreadId = threadId,
                        videoJobProgress = VideoJobProgress(),
                        statusBanner = "Video saved to Movies/VYOM.",
                    )
                }
                ChatTaskNotifier.notifyTaskComplete(getApplication(), "VYOM Video Ready", generated.displayName)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) {
                    _uiState.update { it.copy(videoJobProgress = VideoJobProgress()) }
                } else {
                    _uiState.update {
                        it.copy(
                            videoJobProgress = VideoJobProgress(),
                            errorBanner = err.message ?: "Video generation failed.",
                        )
                    }
                }
            }
        }
    }

    fun cancelVideoGeneration() {
        videoJob?.cancel()
        videoJob = null
        _uiState.update {
            it.copy(
                videoJobProgress = VideoJobProgress(),
                statusBanner = "Video generation cancelled.",
            )
        }
    }

    fun runModelCompare(prompt: String, leftProviderId: String, rightProviderId: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val left = _uiState.value.providers.firstOrNull { it.id == leftProviderId } ?: return
        val right = _uiState.value.providers.firstOrNull { it.id == rightProviderId } ?: return
        compareLeftJob?.cancel()
        compareRightJob?.cancel()
        _uiState.update {
            it.copy(
                compareResult = CompareResultUi(
                    leftLabel = left.displayLabel,
                    leftLoading = true,
                    rightLabel = right.displayLabel,
                    rightLoading = true,
                ),
            )
        }
        val req = ChatGenerationRequest(
            messages = listOf(ChatMessage(role = ChatRole.USER, text = clean)),
            systemPrompt = "Answer clearly and concisely.",
            thinkingLevel = _uiState.value.thinkingLevel,
        )
        compareLeftJob = viewModelScope.launch {
            val key = if (left.apiType == ProviderApiType.VYOM_GEMINI_REUSE) "" else store.loadApiKey(left.id).orEmpty()
            val buf = StringBuilder()
            registry.adapterFor(left.apiType).streamChat(req, left, key).collect { ev ->
                when (ev) {
                    is ChatStreamEvent.Delta -> {
                        buf.append(ev.text)
                        _uiState.update { s -> s.copy(compareResult = s.compareResult.copy(leftText = buf.toString())) }
                    }
                    is ChatStreamEvent.Failed -> {
                        _uiState.update { s -> s.copy(compareResult = s.compareResult.copy(leftText = "Error: ${ev.message}", leftLoading = false)) }
                    }
                    else -> Unit
                }
            }
            _uiState.update { s -> s.copy(compareResult = s.compareResult.copy(leftLoading = false)) }
        }
        compareRightJob = viewModelScope.launch {
            val key = if (right.apiType == ProviderApiType.VYOM_GEMINI_REUSE) "" else store.loadApiKey(right.id).orEmpty()
            val buf = StringBuilder()
            registry.adapterFor(right.apiType).streamChat(req, right, key).collect { ev ->
                when (ev) {
                    is ChatStreamEvent.Delta -> {
                        buf.append(ev.text)
                        _uiState.update { s -> s.copy(compareResult = s.compareResult.copy(rightText = buf.toString())) }
                    }
                    is ChatStreamEvent.Failed -> {
                        _uiState.update { s -> s.copy(compareResult = s.compareResult.copy(rightText = "Error: ${ev.message}", rightLoading = false)) }
                    }
                    else -> Unit
                }
            }
            _uiState.update { s -> s.copy(compareResult = s.compareResult.copy(rightLoading = false)) }
        }
    }

    fun continueActiveChatOnPc(onFallbackShareIntent: (Intent) -> Unit) {
        val thread = _uiState.value.activeThread
        if (thread == null || thread.messages.isEmpty()) {
            _uiState.update { it.copy(errorBanner = "Open a conversation with messages first.") }
            return
        }
        val dispatcher = pcDispatcher
        val markdown = com.example.chatspace.data.ChatSpaceCodec.exportThreadMarkdown(thread)
        if (dispatcher == null) {
            buildExportShareIntent(thread, asJson = false)?.let(onFallbackShareIntent)
            return
        }
        viewModelScope.launch {
            val payload = JSONObject().apply {
                put("title", thread.title)
                put("markdown", markdown.take(40_000))
            }.toString()
            val resp = runCatching { dispatcher("continue_chat", payload) }.getOrNull()
            if (resp != null && resp.ok) {
                _uiState.update { it.copy(statusBanner = "Sent chat to VYOM PC.") }
            } else {
                _uiState.update { it.copy(statusBanner = "PC offline — opening Android share sheet instead.") }
                buildExportShareIntent(thread, asJson = false)?.let(onFallbackShareIntent)
            }
        }
    }

    fun requestAddProviderInSettings(apiType: ProviderApiType) {
        _uiState.update { it.copy(pendingSettingsApiType = apiType) }
    }

    fun consumePendingSettingsApiType(): ProviderApiType? {
        val value = _uiState.value.pendingSettingsApiType
        if (value != null) {
            _uiState.update { it.copy(pendingSettingsApiType = null) }
        }
        return value
    }

    fun approvePlan(threadId: String, messageId: String, plan: AgentPlanProposal) {
        patchMessage(threadId, messageId) { msg ->
            msg.copy(
                planProposal = plan.copy(approved = true, rejected = false),
                checklist = plan.steps.map { AgentChecklistItem(label = it, completed = false) },
            )
        }
        _uiState.update { it.copy(activeMode = ChatMode.AGENT) }
        val numbered = plan.steps.mapIndexed { idx, s -> "${idx + 1}. $s" }.joinToString("\n")
        sendMessage(overridePrompt = "Plan approved. Execute these steps carefully using workspace tools:\n$numbered")
    }

    fun rejectPlan(threadId: String, messageId: String, plan: AgentPlanProposal) {
        patchMessage(threadId, messageId) { msg ->
            msg.copy(planProposal = plan.copy(approved = false, rejected = true))
        }
        appendActionLog("plan", plan.summary, "Rejected by user")
    }

    fun acceptFileDiff(threadId: String, messageId: String, diff: PendingFileDiff) {
        val ws = _uiState.value.selectedWorkspace ?: return
        val wsRoot = File(ws.rootPath)
        val res = toolExecutor.applyAcceptedDiff(wsRoot, diff)
        res.onSuccess {
            patchMessage(threadId, messageId) { msg ->
                msg.copy(
                    fileDiffs = msg.fileDiffs.map {
                        if (it.id == diff.id) it.copy(resolution = DiffResolution.ACCEPTED) else it
                    },
                )
            }
            appendActionLog("write_file", diff.relativePath, "Accepted and written")
            _uiState.update { it.copy(statusBanner = "Applied edit to ${diff.relativePath}") }
            syncEditorAfterWorkspaceMutation(wsRoot, diff.relativePath)
        }.onFailure { err ->
            _uiState.update { it.copy(errorBanner = "Failed to write ${diff.relativePath}: ${err.message}") }
        }
    }

    fun rejectFileDiff(threadId: String, messageId: String, diff: PendingFileDiff) {
        patchMessage(threadId, messageId) { msg ->
            msg.copy(
                fileDiffs = msg.fileDiffs.map {
                    if (it.id == diff.id) it.copy(resolution = DiffResolution.REJECTED) else it
                },
            )
        }
        appendActionLog("write_file", diff.relativePath, "Rejected by user")
    }

    fun undoFileDiff(threadId: String, messageId: String, diff: PendingFileDiff) {
        val ws = _uiState.value.selectedWorkspace ?: return
        val wsRoot = File(ws.rootPath)
        val res = toolExecutor.undoAcceptedDiff(wsRoot, diff)
        res.onSuccess {
            patchMessage(threadId, messageId) { msg ->
                msg.copy(
                    fileDiffs = msg.fileDiffs.map {
                        if (it.id == diff.id) it.copy(resolution = DiffResolution.UNDONE) else it
                    },
                )
            }
            appendActionLog("undo_write", diff.relativePath, "Reverted to previous content")
            _uiState.update { it.copy(statusBanner = "Undid edit to ${diff.relativePath}") }
            syncEditorAfterWorkspaceMutation(wsRoot, diff.relativePath)
        }.onFailure { err ->
            _uiState.update { it.copy(errorBanner = "Undo failed: ${err.message}") }
        }
    }

    fun resolvePendingToolApproval(decision: TerminalApprovalDecision) {
        val ctx = pendingApprovalContext ?: return
        pendingApprovalContext = null
        _uiState.update { it.copy(pendingToolApproval = null, pendingApprovalCanAlwaysAllow = false) }

        if (decision == TerminalApprovalDecision.DENY) {
            appendActionLog(ctx.toolName, ctx.summary, "Denied by user")
            patchMessage(ctx.threadId, ctx.assistantMessageId) { msg ->
                msg.copy(
                    isStreaming = false,
                    timelineSteps = msg.timelineSteps + AgentTimelineStep(
                        kind = AgentStepKind.APPROVAL,
                        title = "Denied: ${ctx.toolName}",
                        detail = ctx.summary,
                        status = AgentStepStatus.DENIED,
                    ),
                )
            }
            _uiState.update { it.copy(isStreaming = false) }
            persistThreadsAsync()
            return
        }

        if (ctx.toolName.equals("run_command", ignoreCase = true)) {
            val cmd = ctx.args.optString("command", "").trim()
            val targetStr = ctx.args.optString("target", "phone").lowercase(Locale.US)
            val target = if (targetStr == "pc" || targetStr == "vyom_pc") {
                TerminalTarget.VYOM_PC
            } else {
                TerminalTarget.PHONE_WORKSPACE
            }
            if (decision == TerminalApprovalDecision.ALWAYS_ALLOW_SAFE &&
                TerminalApprovalPolicy.assess(cmd).canAlwaysAllow
            ) {
                val updated = TerminalApprovalPolicy.addSafeCommand(getApplication(), cmd)
                _uiState.update { it.copy(safeCommandAllowlist = updated) }
            }
            val sessionId = _uiState.value.activeTerminalSessionId
            streamingJob?.cancel()
            streamingJob = viewModelScope.launch {
                val startMs = System.currentTimeMillis()
                _uiState.update { it.copy(isStreaming = true) }
                val (exitCode, output) = executeVisibleTerminalCommand(sessionId, cmd, target, ctx.workspaceRoot)
                val durationMs = System.currentTimeMillis() - startMs
                appendActionLog("run_command", "$cmd (${target.label})", "Exit $exitCode")
                patchMessage(ctx.threadId, ctx.assistantMessageId) { msg ->
                    msg.copy(
                        timelineSteps = msg.timelineSteps + AgentTimelineStep(
                            kind = AgentStepKind.DONE,
                            title = "Ran on ${target.label}: $cmd (exit $exitCode)",
                            detail = output.take(400),
                            status = if (exitCode == 0) AgentStepStatus.SUCCEEDED else AgentStepStatus.FAILED,
                            durationMs = durationMs,
                        ),
                    )
                }
                val framed = AgentSafetyPolicy.frameUntrustedData("command:$cmd", output)
                val toolResultMsg = ChatMessage(
                    role = ChatRole.USER,
                    text = "Tool result for run_command (exit $exitCode):\n$framed",
                )
                runAgentTurn(
                    threadId = ctx.threadId,
                    assistantMessageId = ctx.assistantMessageId,
                    workspaceRoot = ctx.workspaceRoot,
                    provider = ctx.provider,
                    apiKey = ctx.apiKey,
                    historyForRequest = ctx.historyMessages + toolResultMsg,
                    stepIndex = ctx.stepIndex + 1,
                    accumulatedCostUsd = ctx.accumulatedCostUsd,
                )
            }
            return
        }

        streamingJob?.cancel()
        streamingJob = viewModelScope.launch {
            _uiState.update { it.copy(isStreaming = true) }
            val result = toolExecutor.execute(ctx.workspaceRoot, ctx.toolName, ctx.args)
            appendActionLog(ctx.toolName, ctx.summary, if (result.isError) "Error" else "Allowed once")
            if (!result.isError && ctx.toolName.equals("delete_file", ignoreCase = true)) {
                syncEditorAfterWorkspaceMutation(ctx.workspaceRoot, null)
            }
            patchMessage(ctx.threadId, ctx.assistantMessageId) { msg ->
                msg.copy(
                    timelineSteps = msg.timelineSteps + AgentTimelineStep(
                        kind = result.stepKind,
                        title = result.title,
                        detail = result.detailPreview,
                        status = if (result.isError) AgentStepStatus.FAILED else AgentStepStatus.SUCCEEDED,
                        durationMs = result.durationMs,
                    ),
                    fileDiffs = if (result.proposedDiff != null) msg.fileDiffs + result.proposedDiff else msg.fileDiffs,
                )
            }
            val toolResultMsg = ChatMessage(
                role = ChatRole.USER,
                text = "Tool result for ${ctx.toolName}:\n${result.outputForModel}",
            )
            runAgentTurn(
                threadId = ctx.threadId,
                assistantMessageId = ctx.assistantMessageId,
                workspaceRoot = ctx.workspaceRoot,
                provider = ctx.provider,
                apiKey = ctx.apiKey,
                historyForRequest = ctx.historyMessages + toolResultMsg,
                stepIndex = ctx.stepIndex + 1,
                accumulatedCostUsd = ctx.accumulatedCostUsd,
            )
        }
    }

    private fun appendActionLog(toolName: String, target: String, outcome: String) {
        val entry = AgentActionLogEntry(
            toolName = toolName,
            target = target,
            outcome = outcome,
        )
        _uiState.update { it.copy(actionLog = (listOf(entry) + it.actionLog).take(100)) }
    }

    fun startNewChat() {
        stopStreaming()
        _uiState.update {
            it.copy(
                activeThreadId = null,
                draftText = "",
                pendingAttachments = emptyList(),
                errorBanner = null,
            )
        }
    }

    fun openThread(threadId: String) {
        stopStreaming()
        _uiState.update {
            it.copy(
                activeThreadId = threadId,
                errorBanner = null,
            )
        }
    }

    fun renameThread(threadId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        updateThreads { list ->
            list.map { if (it.id == threadId) it.copy(title = clean, updatedAtMillis = System.currentTimeMillis()) else it }
        }
    }

    fun togglePinThread(threadId: String) {
        updateThreads { list ->
            list.map { if (it.id == threadId) it.copy(pinned = !it.pinned) else it }
        }
    }

    fun deleteThread(threadId: String) {
        if (_uiState.value.activeThreadId == threadId) {
            stopStreaming()
        }
        val safeId = ChatSpaceStorageMapper.toSafeDocId(threadId, "thread")
        _uiState.update { state ->
            state.copy(
                threads = state.threads.filterNot { it.id == threadId },
                activeThreadId = if (state.activeThreadId == threadId) null else state.activeThreadId,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            persistMutex.withLock {
                storageProvider.refreshActiveMode()
                storageProvider.getActiveRepository().deleteThread(safeId)
                lastPersistedThreadHashes.remove(safeId)
                val prefix = "$safeId::"
                lastPersistedMessageHashes.keys.removeAll { it.startsWith(prefix) }
            }
        }
    }

    fun buildExportShareIntent(thread: ChatThread, asJson: Boolean): Intent? {
        return runCatching {
            val ctx = getApplication<Application>()
            val file = store.writeExportFile(thread, asJson)
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            Intent(Intent.ACTION_SEND).apply {
                type = if (asJson) "application/json" else "text/markdown"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, thread.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.onFailure { err ->
            _uiState.update { it.copy(errorBanner = "Export failed: ${err.message}") }
        }.getOrNull()
    }

    fun addAttachmentFromUri(uri: Uri, kind: AttachmentKind) {
        val resolver = getApplication<Application>().contentResolver
        var displayName = if (kind == AttachmentKind.IMAGE || kind == AttachmentKind.CAMERA) "image.jpg" else "file"
        var byteSize = 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0) byteSize = c.getLong(sizeIdx)
                }
            }
        }
        val mime = resolver.getType(uri) ?: if (kind == AttachmentKind.FILE) "application/octet-stream" else "image/jpeg"
        val attachment = ChatAttachment(
            kind = kind,
            displayName = displayName,
            mimeType = mime,
            uriString = uri.toString(),
            byteSize = byteSize,
        )
        _uiState.update { it.copy(pendingAttachments = it.pendingAttachments + attachment) }
    }

    fun createCameraCaptureUri(): Uri? {
        return runCatching {
            val ctx = getApplication<Application>()
            val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "chat_cam_${System.currentTimeMillis()}.jpg")
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun removePendingAttachment(attachmentId: String) {
        _uiState.update { it.copy(pendingAttachments = it.pendingAttachments.filterNot { a -> a.id == attachmentId }) }
    }

    fun saveProvider(
        existingId: String?,
        name: String,
        apiType: ProviderApiType,
        baseUrl: String,
        rawApiKey: String,
        modelId: String,
        capabilities: ModelCapabilities,
        inputCostPer1k: Double,
        outputCostPer1k: Double,
        setAsDefault: Boolean,
    ): Result<ModelProviderConfig> {
        val cleanName = name.trim()
        val cleanBaseUrl = ChatHttpErrorFormatter.normalizeBaseUrl(baseUrl)
        val cleanModel = modelId.trim()
        val cleanKey = rawApiKey.trim()

        if (apiType != ProviderApiType.VYOM_GEMINI_REUSE) {
            if (cleanBaseUrl.isBlank()) return Result.failure(IllegalArgumentException("Base URL is required."))
            if (cleanModel.isBlank()) return Result.failure(IllegalArgumentException("Model ID is required."))
            if (existingId == null && cleanKey.isBlank()) {
                return Result.failure(IllegalArgumentException("API key is required."))
            }
        }

        val id = existingId ?: UUID.randomUUID().toString()
        val existing = _uiState.value.providers.firstOrNull { it.id == id }
        val keyPreview = if (cleanKey.isNotEmpty()) {
            ChatKeystoreCrypto.maskApiKey(cleanKey)
        } else {
            existing?.keyPreview.orEmpty()
        }

        if (cleanKey.isNotEmpty()) {
            store.saveApiKey(id, cleanKey)
        }

        val newConfig = ModelProviderConfig(
            id = id,
            name = cleanName,
            apiType = apiType,
            baseUrl = cleanBaseUrl,
            modelId = cleanModel,
            capabilities = capabilities,
            enabled = existing?.enabled ?: true,
            isDefault = setAsDefault || _uiState.value.providers.isEmpty() || existing?.isDefault == true,
            inputCostPer1kUsd = inputCostPer1k.coerceAtLeast(0.0),
            outputCostPer1kUsd = outputCostPer1k.coerceAtLeast(0.0),
            keyPreview = keyPreview,
            updatedAtMillis = System.currentTimeMillis(),
        )

        val updatedList = _uiState.value.providers
            .filterNot { it.id == id }
            .map { if (newConfig.isDefault) it.copy(isDefault = false) else it } + newConfig

        val selectedId = if (newConfig.isDefault || _uiState.value.selectedProviderId == null) {
            newConfig.id
        } else {
            _uiState.value.selectedProviderId
        }

        _uiState.update {
            it.copy(
                providers = updatedList,
                selectedProviderId = selectedId,
                statusBanner = "Saved ${newConfig.displayLabel} (key encrypted).",
                errorBanner = null,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            store.saveProviders(updatedList)
            store.setSelectedProviderId(selectedId)
        }
        return Result.success(newConfig)
    }

    fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        val updated = _uiState.value.providers.map {
            if (it.id == providerId) it.copy(enabled = enabled) else it
        }
        _uiState.update {
            it.copy(
                providers = updated,
                reuseExistingGeminiEnabled = updated.any { p -> p.apiType == ProviderApiType.VYOM_GEMINI_REUSE && p.enabled },
            )
        }
        viewModelScope.launch(Dispatchers.IO) { store.saveProviders(updated) }
    }

    fun setDefaultProvider(providerId: String) {
        val updated = _uiState.value.providers.map {
            it.copy(isDefault = it.id == providerId)
        }
        store.setSelectedProviderId(providerId)
        _uiState.update { it.copy(providers = updated, selectedProviderId = providerId) }
        viewModelScope.launch(Dispatchers.IO) { store.saveProviders(updated) }
    }

    fun deleteProvider(providerId: String) {
        val updated = _uiState.value.providers.filterNot { it.id == providerId }
        val normalized = if (updated.isNotEmpty() && updated.none { it.isDefault }) {
            updated.mapIndexed { idx, p -> p.copy(isDefault = idx == 0) }
        } else {
            updated
        }
        val nextSelected = if (_uiState.value.selectedProviderId == providerId) {
            normalized.firstOrNull { it.isDefault }?.id ?: normalized.firstOrNull()?.id
        } else {
            _uiState.value.selectedProviderId
        }
        store.deleteApiKey(providerId)
        store.setSelectedProviderId(nextSelected)
        _uiState.update {
            it.copy(
                providers = normalized,
                selectedProviderId = nextSelected,
                reuseExistingGeminiEnabled = normalized.any { p -> p.apiType == ProviderApiType.VYOM_GEMINI_REUSE && p.enabled },
            )
        }
        viewModelScope.launch(Dispatchers.IO) { store.saveProviders(normalized) }
    }

    fun toggleReuseExistingVyomGemini(enabled: Boolean) {
        val existing = _uiState.value.providers.firstOrNull { it.apiType == ProviderApiType.VYOM_GEMINI_REUSE }
        if (enabled) {
            val activeModel = existingVyomModelGetter().orEmpty()
            if (existing != null) {
                toggleProviderEnabled(existing.id, true)
                selectProvider(existing.id)
            } else {
                val cfg = ModelProviderConfig(
                    id = VYOM_REUSE_PROVIDER_ID,
                    name = "VYOM Gemini (Reused)",
                    apiType = ProviderApiType.VYOM_GEMINI_REUSE,
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                    modelId = activeModel,
                    capabilities = ModelCapabilities(tools = true, vision = true, imageGen = false, thinking = true),
                    enabled = true,
                    isDefault = _uiState.value.providers.isEmpty(),
                    keyPreview = if (!existingVyomKeyGetter().isNullOrBlank()) "VYOM Key" else "",
                )
                val updated = _uiState.value.providers + cfg
                val nextSelected = _uiState.value.selectedProviderId ?: cfg.id
                _uiState.update {
                    it.copy(
                        providers = updated,
                        selectedProviderId = nextSelected,
                        reuseExistingGeminiEnabled = true,
                        existingGeminiAvailable = !existingVyomKeyGetter().isNullOrBlank(),
                    )
                }
                viewModelScope.launch(Dispatchers.IO) {
                    store.saveProviders(updated)
                    store.setSelectedProviderId(nextSelected)
                }
            }
        } else if (existing != null) {
            toggleProviderEnabled(existing.id, false)
        }
    }

    fun testProviderConnection(
        config: ModelProviderConfig,
        draftApiKey: String? = null,
    ) {
        _uiState.update {
            it.copy(
                testConnectionState = TestConnectionState(
                    providerId = config.id,
                    isTesting = true,
                    message = "Testing connection…",
                    isError = false,
                ),
            )
        }
        viewModelScope.launch {
            val key = draftApiKey?.trim()?.takeIf { it.isNotEmpty() }
                ?: store.loadApiKey(config.id).orEmpty()
            val adapter = registry.adapterFor(config.apiType)
            val result = adapter.testConnection(config, key)
            _uiState.update {
                it.copy(
                    testConnectionState = TestConnectionState(
                        providerId = config.id,
                        isTesting = false,
                        message = result.getOrElse { err -> err.message ?: "Connection failed." },
                        isError = result.isFailure,
                    ),
                )
            }
        }
    }

    fun clearTestConnectionStatus() {
        _uiState.update { it.copy(testConnectionState = TestConnectionState()) }
    }

    fun sendMessage(overridePrompt: String? = null) {
        if (_uiState.value.isStreaming) return
        val prompt = (overridePrompt ?: _uiState.value.draftText).trim()
        val attachments = if (overridePrompt == null) _uiState.value.pendingAttachments else emptyList()
        if (prompt.isEmpty() && attachments.isEmpty()) return

        val hasPoolKeys = _uiState.value.poolKeys.any { it.isEnabled }
        val configuredProvider = _uiState.value.selectedProvider
        if (configuredProvider == null && !hasPoolKeys) {
            _uiState.update {
                it.copy(errorBanner = "No model or API key configured. Tap the model selector or open Settings > Models to add one.")
            }
            return
        }

        val provider = configuredProvider ?: ModelProviderConfig(
            id = "freellm_pool_virtual",
            name = "Smart Router (${_uiState.value.routingMode.label})",
            apiType = ProviderApiType.OPENAI_COMPAT,
            modelId = _uiState.value.routingMode.shortBadge,
            capabilities = ModelCapabilities(tools = true, vision = true, thinking = true),
        )

        val apiKey = if (hasPoolKeys || provider.apiType == ProviderApiType.VYOM_GEMINI_REUSE) {
            ""
        } else {
            store.loadApiKey(provider.id).orEmpty()
        }
        if (!hasPoolKeys && provider.apiType != ProviderApiType.VYOM_GEMINI_REUSE && apiKey.isBlank()) {
            _uiState.update {
                it.copy(errorBanner = "API key missing for ${provider.displayLabel}. Re-save it in Settings > Models.")
            }
            return
        }

        val userMsg = ChatMessage(
            role = ChatRole.USER,
            text = prompt,
            attachments = attachments,
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val placeholderAssistant = ChatMessage(
            id = assistantMsgId,
            role = ChatRole.ASSISTANT,
            text = "",
            isStreaming = true,
            providerLabel = if (hasPoolKeys) "Smart Router (${_uiState.value.routingMode.label})" else provider.displayLabel,
            modelId = if (hasPoolKeys) null else provider.modelId.ifBlank { null },
        )

        val currentThread = _uiState.value.activeThread
        val threadId = currentThread?.id ?: UUID.randomUUID().toString()
        val updatedThread = if (currentThread == null) {
            ChatThread(
                id = threadId,
                workspaceId = _uiState.value.selectedWorkspaceId,
                title = buildThreadTitle(prompt),
                messages = listOf(userMsg, placeholderAssistant),
                updatedAtMillis = System.currentTimeMillis(),
            )
        } else {
            currentThread.copy(
                messages = currentThread.messages + userMsg + placeholderAssistant,
                updatedAtMillis = System.currentTimeMillis(),
            )
        }

        val historyForRequest = updatedThread.messages.dropLast(1) // exclude empty streaming placeholder
        updateThreads { list ->
            list.filterNot { it.id == threadId } + updatedThread
        }
        _uiState.update {
            it.copy(
                activeThreadId = threadId,
                draftText = if (overridePrompt == null) "" else it.draftText,
                pendingAttachments = if (overridePrompt == null) emptyList() else it.pendingAttachments,
                isStreaming = true,
                errorBanner = null,
            )
        }

        val workspace = _uiState.value.selectedWorkspace
        val workspaceRoot = File(
            workspace?.rootPath?.takeIf { it.isNotBlank() }
                ?: File(getApplication<Application>().filesDir, "vyom_workspaces/default").absolutePath,
        ).apply { mkdirs() }

        streamingJob?.cancel()
        streamingJob = viewModelScope.launch {
            runAgentTurn(
                threadId = threadId,
                assistantMessageId = assistantMsgId,
                workspaceRoot = workspaceRoot,
                provider = provider,
                apiKey = apiKey,
                historyForRequest = historyForRequest,
                stepIndex = 0,
                accumulatedCostUsd = 0.0,
            )
        }
    }

    private suspend fun runAgentTurn(
        threadId: String,
        assistantMessageId: String,
        workspaceRoot: File,
        provider: ModelProviderConfig,
        apiKey: String,
        historyForRequest: List<ChatMessage>,
        stepIndex: Int,
        accumulatedCostUsd: Double,
        allowFallback: Boolean = true,
    ) {
        val mode = _uiState.value.activeMode
        val limitError = AgentSafetyPolicy.checkLimits(
            stepCount = stepIndex,
            accumulatedCostUsd = accumulatedCostUsd,
        )
        if (limitError != null) {
            patchMessage(threadId, assistantMessageId) { msg ->
                msg.copy(
                    isStreaming = false,
                    errorMessage = limitError,
                    timelineSteps = msg.timelineSteps + AgentTimelineStep(
                        kind = AgentStepKind.DONE,
                        title = "Safety limit reached",
                        detail = limitError,
                        status = AgentStepStatus.FAILED,
                    ),
                )
            }
            _uiState.update { it.copy(isStreaming = false) }
            persistThreadsAsync()
            return
        }

        val workspaceName = _uiState.value.selectedWorkspace?.name ?: "Default Workspace"
        val baseSystemPrompt = AgentProtocolParser.buildSystemPrompt(
            mode = mode,
            toolsEnabled = provider.capabilities.tools,
            workspaceName = workspaceName,
        )
        val wsMemory = _uiState.value.workspaceMemory
        val systemPrompt = if (wsMemory.isNotBlank()) {
            "$baseSystemPrompt\n\nProject Memory (user notes):\n$wsMemory"
        } else {
            baseSystemPrompt
        }

        // Phase 4: Optional pluggable Web Search on step 0 for tool-capable models
        var effectiveHistory = historyForRequest
        if (stepIndex == 0 && _uiState.value.webSearchToggleOn && provider.capabilities.tools &&
            _uiState.value.webSearchConfig.isReady
        ) {
            val query = historyForRequest.lastOrNull { it.role == ChatRole.USER }?.text?.take(200).orEmpty()
            if (query.isNotBlank()) {
                val searchStepId = UUID.randomUUID().toString()
                val sStart = System.currentTimeMillis()
                patchMessage(threadId, assistantMessageId) { msg ->
                    msg.copy(
                        timelineSteps = msg.timelineSteps + AgentTimelineStep(
                            id = searchStepId,
                            kind = AgentStepKind.SEARCHING,
                            title = "Searching web…",
                            detail = query,
                            status = AgentStepStatus.RUNNING,
                        ),
                    )
                }
                val sRes = webSearchClient.search(
                    query = query,
                    config = _uiState.value.webSearchConfig,
                    apiKey = extrasStore.loadSearchApiKey(),
                )
                val sDur = System.currentTimeMillis() - sStart
                sRes.onSuccess { sources ->
                    patchMessage(threadId, assistantMessageId) { msg ->
                        msg.copy(
                            searchSources = sources,
                            timelineSteps = msg.timelineSteps.map { st ->
                                if (st.id == searchStepId) {
                                    st.copy(
                                        title = "Web search (${sources.size} source${if (sources.size == 1) "" else "s"})",
                                        status = AgentStepStatus.SUCCEEDED,
                                        durationMs = sDur,
                                    )
                                } else st
                            },
                        )
                    }
                    if (sources.isNotEmpty()) {
                        val formatted = sources.mapIndexed { i, src ->
                            "[${i + 1}] ${src.title}\n${src.url}\n${src.snippet}"
                        }.joinToString("\n\n")
                        effectiveHistory = historyForRequest + ChatMessage(
                            role = ChatRole.USER,
                            text = "Web search results:\n${AgentSafetyPolicy.frameUntrustedData("web_search:$query", formatted)}",
                        )
                    }
                }.onFailure { err ->
                    patchMessage(threadId, assistantMessageId) { msg ->
                        msg.copy(
                            timelineSteps = msg.timelineSteps.map { st ->
                                if (st.id == searchStepId) {
                                    st.copy(
                                        title = "Web search failed",
                                        detail = err.message.orEmpty(),
                                        status = AgentStepStatus.FAILED,
                                        durationMs = sDur,
                                    )
                                } else st
                            },
                        )
                    }
                }
            }
        }

        val adapter = registry.adapterFor(provider.apiType)
        val req = ChatGenerationRequest(
            messages = effectiveHistory,
            systemPrompt = systemPrompt,
            thinkingLevel = _uiState.value.thinkingLevel,
        )

        val turnStart = System.currentTimeMillis()
        val thinkingStepId = UUID.randomUUID().toString()
        if (mode != ChatMode.CHAT) {
            patchMessage(threadId, assistantMessageId) { msg ->
                msg.copy(
                    timelineSteps = msg.timelineSteps + AgentTimelineStep(
                        id = thinkingStepId,
                        kind = if (mode == ChatMode.PLAN) AgentStepKind.PLAN else AgentStepKind.THINKING,
                        title = if (mode == ChatMode.PLAN) "Drafting plan…" else "Thinking (step ${stepIndex + 1})…",
                        status = AgentStepStatus.RUNNING,
                    ),
                )
            }
        }

        var rawAccumulated = ""
        var accumulatedReasoning = ""
        var inTokens = 0
        var outTokens = 0
        var errorMsg: String? = null

        val activePool = _uiState.value.poolKeys.filter { it.isEnabled }
        val usePoolRouter = activePool.isNotEmpty()

        try {
            if (usePoolRouter) {
                val unifiedMsgs = effectiveHistory.map { m ->
                    val images = m.attachments
                        .filter { it.kind == AttachmentKind.IMAGE || it.kind == AttachmentKind.CAMERA }
                        .mapNotNull { att -> encodeAttachmentBase64(att) }
                    UnifiedChatMessage(
                        role = when (m.role) {
                            ChatRole.USER -> "user"
                            ChatRole.ASSISTANT -> "assistant"
                            ChatRole.SYSTEM -> "system"
                        },
                        content = m.text,
                        imageBase64List = images,
                    )
                }
                val requiresVision = unifiedMsgs.any { it.imageBase64List.isNotEmpty() }
                val unifiedReq = UnifiedAiRequest(
                    messages = unifiedMsgs,
                    systemPrompt = systemPrompt,
                    temperature = 0.7f,
                    requiredVision = requiresVision,
                    requiredTools = (mode == ChatMode.AGENT),
                    stream = true,
                )
                smartRouter.execute(unifiedReq).collect { event ->
                    when (event) {
                        is UnifiedAiStreamEvent.Selected -> {
                            patchMessage(threadId, assistantMessageId) {
                                it.copy(
                                    providerLabel = event.keyLabel,
                                    modelId = event.modelId,
                                )
                            }
                        }
                        is UnifiedAiStreamEvent.Delta -> {
                            rawAccumulated += event.text
                            val display = AgentProtocolParser.stripProtocolBlocks(rawAccumulated)
                            patchMessage(threadId, assistantMessageId) {
                                it.copy(text = display.ifEmpty { rawAccumulated }, isStreaming = true)
                            }
                        }
                        is UnifiedAiStreamEvent.ReasoningDelta -> {
                            accumulatedReasoning += event.text
                            patchMessage(threadId, assistantMessageId) {
                                it.copy(
                                    reasoningSummary = accumulatedReasoning,
                                    isStreaming = true,
                                )
                            }
                        }
                        is UnifiedAiStreamEvent.Failover -> {
                            _uiState.update {
                                it.copy(statusBanner = "Switched to ${event.toKeyLabel} (${event.fromKeyLabel}: ${event.reason})")
                            }
                        }
                        is UnifiedAiStreamEvent.Usage -> {
                            inTokens = event.promptTokens
                            outTokens = event.completionTokens
                        }
                        is UnifiedAiStreamEvent.Error -> {
                            errorMsg = event.message
                        }
                        UnifiedAiStreamEvent.Completed -> Unit
                    }
                }
            } else {
                adapter.streamChat(req, provider, apiKey).collect { event ->
                    when (event) {
                        is ChatStreamEvent.Delta -> {
                            rawAccumulated += event.text
                            val display = AgentProtocolParser.stripProtocolBlocks(rawAccumulated)
                            patchMessage(threadId, assistantMessageId) {
                                it.copy(text = display.ifEmpty { rawAccumulated }, isStreaming = true)
                            }
                        }
                        is ChatStreamEvent.ReasoningDelta -> {
                            accumulatedReasoning += event.text
                            patchMessage(threadId, assistantMessageId) {
                                it.copy(
                                    reasoningSummary = accumulatedReasoning,
                                    isStreaming = true,
                                )
                            }
                        }
                        is ChatStreamEvent.Usage -> {
                            if (event.inputTokens > 0) inTokens = event.inputTokens
                            if (event.outputTokens > 0) outTokens = event.outputTokens
                        }
                        is ChatStreamEvent.Failed -> {
                            errorMsg = event.message
                        }
                        ChatStreamEvent.Completed -> Unit
                    }
                }
            }
        } finally {
            if (usePoolRouter) {
                refreshKeyPool()
            }
            val turnDuration = System.currentTimeMillis() - turnStart
            val stepCost = if (usePoolRouter) 0.0 else ChatHttpErrorFormatter.estimateCostUsd(inTokens, outTokens, provider)
            val totalCost = accumulatedCostUsd + stepCost

            if (mode != ChatMode.CHAT) {
                patchMessage(threadId, assistantMessageId) { msg ->
                    msg.copy(
                        timelineSteps = msg.timelineSteps.map { s ->
                            if (s.id == thinkingStepId) {
                                s.copy(
                                    title = if (mode == ChatMode.PLAN) "Plan ready" else "Step ${stepIndex + 1} complete",
                                    status = if (errorMsg != null) AgentStepStatus.FAILED else AgentStepStatus.SUCCEEDED,
                                    durationMs = turnDuration,
                                )
                            } else s
                        },
                    )
                }
            }

            if (errorMsg != null) {
                // Phase 5: Auto-fallback to next enabled legacy provider once on step 0 (pool router already handles failover)
                if (!usePoolRouter && stepIndex == 0 && allowFallback && _uiState.value.autoFallbackEnabled) {
                    val fallback = _uiState.value.providers.firstOrNull {
                        it.enabled && it.id != provider.id
                    }
                    if (fallback != null) {
                        val fbKey = if (fallback.apiType == ProviderApiType.VYOM_GEMINI_REUSE) {
                            ""
                        } else {
                            store.loadApiKey(fallback.id).orEmpty()
                        }
                        if (fallback.apiType == ProviderApiType.VYOM_GEMINI_REUSE || fbKey.isNotBlank()) {
                            patchMessage(threadId, assistantMessageId) {
                                it.copy(
                                    text = "",
                                    errorMessage = null,
                                    providerLabel = "${fallback.displayLabel} (fallback)",
                                    modelId = fallback.modelId.ifBlank { null },
                                )
                            }
                            runAgentTurn(
                                threadId = threadId,
                                assistantMessageId = assistantMessageId,
                                workspaceRoot = workspaceRoot,
                                provider = fallback,
                                apiKey = fbKey,
                                historyForRequest = historyForRequest,
                                stepIndex = 0,
                                accumulatedCostUsd = totalCost,
                                allowFallback = false,
                            )
                            return
                        }
                    }
                }
                patchMessage(threadId, assistantMessageId) {
                    it.copy(
                        text = AgentProtocolParser.stripProtocolBlocks(rawAccumulated),
                        reasoningSummary = accumulatedReasoning.takeIf { r -> r.isNotEmpty() },
                        isStreaming = false,
                        errorMessage = errorMsg,
                        inputTokens = it.inputTokens + inTokens,
                        outputTokens = it.outputTokens + outTokens,
                        costEstimateUsd = totalCost,
                    )
                }
                _uiState.update { it.copy(isStreaming = false) }
                if (turnDuration >= 6_000L && mode != ChatMode.CHAT) {
                    ChatTaskNotifier.notifyTaskComplete(getApplication(), "VYOM Task Failed", errorMsg.orEmpty())
                }
                persistThreadsAsync()
                return
            }

            // Plan Mode: show plan card and wait for user approval
            if (mode == ChatMode.PLAN) {
                val proposal = AgentProtocolParser.parsePlanProposal(rawAccumulated)
                val cleanText = AgentProtocolParser.stripProtocolBlocks(rawAccumulated)
                patchMessage(threadId, assistantMessageId) {
                    it.copy(
                        text = cleanText.ifBlank { proposal?.summary.orEmpty() },
                        reasoningSummary = accumulatedReasoning.takeIf { r -> r.isNotEmpty() },
                        isStreaming = false,
                        planProposal = proposal,
                        inputTokens = it.inputTokens + inTokens,
                        outputTokens = it.outputTokens + outTokens,
                        costEstimateUsd = totalCost,
                    )
                }
                _uiState.update { it.copy(isStreaming = false) }
                persistThreadsAsync()
                return
            }

            // Agent Mode: execute structured tool call if emitted and model has Tools enabled
            val toolCall = if (mode == ChatMode.AGENT && (usePoolRouter || provider.capabilities.tools)) {
                AgentProtocolParser.parseToolCall(rawAccumulated)
            } else {
                null
            }

            if (toolCall == null) {
                val cleanText = AgentProtocolParser.stripProtocolBlocks(rawAccumulated)
                patchMessage(threadId, assistantMessageId) {
                    it.copy(
                        text = cleanText.ifBlank { rawAccumulated },
                        reasoningSummary = accumulatedReasoning.takeIf { r -> r.isNotEmpty() },
                        isStreaming = false,
                        inputTokens = it.inputTokens + inTokens,
                        outputTokens = it.outputTokens + outTokens,
                        costEstimateUsd = totalCost,
                        timelineSteps = if (mode == ChatMode.AGENT && it.timelineSteps.isNotEmpty()) {
                            it.timelineSteps + AgentTimelineStep(
                                kind = AgentStepKind.DONE,
                                title = "Done",
                                status = AgentStepStatus.SUCCEEDED,
                            )
                        } else {
                            it.timelineSteps
                        },
                    )
                }
                _uiState.update { it.copy(isStreaming = false) }
                if (turnDuration >= 6_000L && mode != ChatMode.CHAT) {
                    ChatTaskNotifier.notifyTaskComplete(getApplication(), "VYOM Task Complete", cleanText.ifBlank { "Finished." })
                }
                persistThreadsAsync()
                return
            }

            val isRunCommand = toolCall.toolName.equals("run_command", ignoreCase = true)
            val cmdText = toolCall.args.optString("command", "").trim()
            val risk = AgentSafetyPolicy.evaluateToolRisk(toolCall.toolName, toolCall.summary)
            val targetStr = if (isRunCommand) {
                cmdText.ifBlank { workspaceName }
            } else {
                toolCall.args.optString("path")
                    .ifBlank { toolCall.args.optString("url") }
                    .ifBlank { toolCall.args.optString("query") }
                    .ifBlank { workspaceName }
            }
            val allowlist = if (isRunCommand) TerminalApprovalPolicy.loadAllowlist(getApplication()) else emptySet()
            val cmdAssessment = if (isRunCommand) TerminalApprovalPolicy.assess(cmdText) else null
            val needsPrompt = if (isRunCommand) {
                TerminalApprovalPolicy.shouldPromptUser(cmdText, allowlist)
            } else {
                risk.requiresConfirmation
            }

            if (needsPrompt) {
                pendingApprovalContext = PendingApprovalContext(
                    threadId = threadId,
                    assistantMessageId = assistantMessageId,
                    workspaceRoot = workspaceRoot,
                    provider = provider,
                    apiKey = apiKey,
                    toolName = toolCall.toolName,
                    args = toolCall.args,
                    summary = toolCall.summary,
                    historyMessages = historyForRequest + ChatMessage(role = ChatRole.ASSISTANT, text = rawAccumulated),
                    stepIndex = stepIndex,
                    accumulatedCostUsd = totalCost,
                )
                val reason = cmdAssessment?.reason?.takeIf { it.isNotBlank() } ?: risk.reason
                patchMessage(threadId, assistantMessageId) { msg ->
                    msg.copy(
                        isStreaming = false,
                        inputTokens = msg.inputTokens + inTokens,
                        outputTokens = msg.outputTokens + outTokens,
                        costEstimateUsd = totalCost,
                        timelineSteps = msg.timelineSteps + AgentTimelineStep(
                            kind = AgentStepKind.APPROVAL,
                            title = "Awaiting approval: ${toolCall.toolName}",
                            detail = "${toolCall.summary}\nTarget: $targetStr",
                            status = AgentStepStatus.WAITING,
                        ),
                    )
                }
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        pendingApprovalCanAlwaysAllow = cmdAssessment?.canAlwaysAllow == true,
                        pendingToolApproval = PendingToolApproval(
                            toolName = toolCall.toolName,
                            summary = toolCall.summary,
                            targetPathOrUrl = targetStr,
                            isRisky = true,
                            riskReason = reason,
                            rawArgsJson = toolCall.args.toString(),
                        ),
                    )
                }
                persistThreadsAsync()
                return
            }

            if (isRunCommand) {
                val targetArg = toolCall.args.optString("target", "phone").lowercase(Locale.US)
                val execTarget = if (targetArg == "pc" || targetArg == "vyom_pc") {
                    TerminalTarget.VYOM_PC
                } else {
                    TerminalTarget.PHONE_WORKSPACE
                }
                val startMs = System.currentTimeMillis()
                val (exitCode, output) = executeVisibleTerminalCommand(
                    _uiState.value.activeTerminalSessionId,
                    cmdText,
                    execTarget,
                    workspaceRoot,
                )
                val durationMs = System.currentTimeMillis() - startMs
                appendActionLog("run_command", "$cmdText (${execTarget.label})", "Exit $exitCode")
                patchMessage(threadId, assistantMessageId) { msg ->
                    msg.copy(
                        inputTokens = msg.inputTokens + inTokens,
                        outputTokens = msg.outputTokens + outTokens,
                        costEstimateUsd = totalCost,
                        timelineSteps = msg.timelineSteps + AgentTimelineStep(
                            kind = AgentStepKind.DONE,
                            title = "Ran on ${execTarget.label}: $cmdText (exit $exitCode)",
                            detail = output.take(400),
                            status = if (exitCode == 0) AgentStepStatus.SUCCEEDED else AgentStepStatus.FAILED,
                            durationMs = durationMs,
                        ),
                    )
                }
                val followUpHistory = historyForRequest +
                    ChatMessage(role = ChatRole.ASSISTANT, text = rawAccumulated) +
                    ChatMessage(
                        role = ChatRole.USER,
                        text = "Tool result for run_command (exit $exitCode):\n${AgentSafetyPolicy.frameUntrustedData("command:$cmdText", output)}",
                    )
                runAgentTurn(
                    threadId = threadId,
                    assistantMessageId = assistantMessageId,
                    workspaceRoot = workspaceRoot,
                    provider = provider,
                    apiKey = apiKey,
                    historyForRequest = followUpHistory,
                    stepIndex = stepIndex + 1,
                    accumulatedCostUsd = totalCost,
                )
                return
            }

            val execResult = toolExecutor.execute(workspaceRoot, toolCall.toolName, toolCall.args)
            appendActionLog(toolCall.toolName, targetStr, if (execResult.isError) "Error" else "Executed")
            if (!execResult.isError && (toolCall.toolName.equals("read_file", ignoreCase = true) || toolCall.toolName.equals("write_file", ignoreCase = true))) {
                val relTarget = toolCall.args.optString("path", "").trim().removePrefix("/")
                if (relTarget.isNotBlank()) {
                    syncEditorAfterWorkspaceMutation(workspaceRoot, relTarget)
                }
            }
            patchMessage(threadId, assistantMessageId) { msg ->
                msg.copy(
                    inputTokens = msg.inputTokens + inTokens,
                    outputTokens = msg.outputTokens + outTokens,
                    costEstimateUsd = totalCost,
                    timelineSteps = msg.timelineSteps + AgentTimelineStep(
                        kind = execResult.stepKind,
                        title = execResult.title,
                        detail = execResult.detailPreview,
                        status = if (execResult.isError) AgentStepStatus.FAILED else AgentStepStatus.SUCCEEDED,
                        durationMs = execResult.durationMs,
                    ),
                    fileDiffs = if (execResult.proposedDiff != null) {
                        msg.fileDiffs + execResult.proposedDiff
                    } else {
                        msg.fileDiffs
                    },
                )
            }

            val followUpHistory = historyForRequest +
                ChatMessage(role = ChatRole.ASSISTANT, text = rawAccumulated) +
                ChatMessage(role = ChatRole.USER, text = "Tool result for ${toolCall.toolName}:\n${execResult.outputForModel}")

            runAgentTurn(
                threadId = threadId,
                assistantMessageId = assistantMessageId,
                workspaceRoot = workspaceRoot,
                provider = provider,
                apiKey = apiKey,
                historyForRequest = followUpHistory,
                stepIndex = stepIndex + 1,
                accumulatedCostUsd = totalCost,
            )
        }
    }

    fun retryMessage(threadId: String, assistantMessageId: String) {
        val thread = _uiState.value.threads.firstOrNull { it.id == threadId } ?: return
        val idx = thread.messages.indexOfFirst { it.id == assistantMessageId }
        if (idx <= 0) return
        val prevUser = thread.messages.subList(0, idx).lastOrNull { it.role == ChatRole.USER } ?: return
        updateThreads { list ->
            list.map {
                if (it.id == threadId) it.copy(messages = it.messages.filterNot { m -> m.id == assistantMessageId })
                else it
            }
        }
        sendMessage(overridePrompt = prevUser.text)
    }

    fun stopStreaming() {
        streamingJob?.cancel()
        streamingJob = null
        val threadId = _uiState.value.activeThreadId
        if (threadId != null) {
            updateThreads { list ->
                list.map { t ->
                    if (t.id == threadId) {
                        t.copy(messages = t.messages.map { m -> if (m.isStreaming) m.copy(isStreaming = false) else m })
                    } else {
                        t
                    }
                }
            }
        }
        _uiState.update { it.copy(isStreaming = false) }
    }

    fun toggleDictation() {
        if (_uiState.value.isDictating) {
            stopDictation()
            return
        }
        val ctx = getApplication<Application>()
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            _uiState.update { it.copy(errorBanner = "Speech recognition service is unavailable on this device.") }
            return
        }
        val baseDraft = _uiState.value.draftText
        runCatching {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _uiState.update { it.copy(isDictating = true, errorBanner = null) }
                    }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        _uiState.update { it.copy(isDictating = false) }
                    }
                    override fun onError(error: Int) {
                        _uiState.update { it.copy(isDictating = false) }
                    }
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty().trim()
                        if (spoken.isNotEmpty()) {
                            val combined = if (baseDraft.isBlank()) spoken else "${baseDraft.trimEnd()} $spoken"
                            _uiState.update { it.copy(draftText = combined, isDictating = false) }
                        } else {
                            _uiState.update { it.copy(isDictating = false) }
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val spoken = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty().trim()
                        if (spoken.isNotEmpty()) {
                            val combined = if (baseDraft.isBlank()) spoken else "${baseDraft.trimEnd()} $spoken"
                            _uiState.update { it.copy(draftText = combined) }
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                }
                startListening(intent)
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isDictating = false, errorBanner = err.message ?: "Mic dictation failed.") }
        }
    }

    fun stopDictation() {
        runCatching { speechRecognizer?.stopListening() }
        _uiState.update { it.copy(isDictating = false) }
    }

    private fun patchMessage(
        threadId: String,
        messageId: String,
        transform: (ChatMessage) -> ChatMessage,
    ) {
        _uiState.update { state ->
            state.copy(
                threads = state.threads.map { t ->
                    if (t.id != threadId) t
                    else t.copy(
                        updatedAtMillis = System.currentTimeMillis(),
                        messages = t.messages.map { m -> if (m.id == messageId) transform(m) else m },
                    )
                },
            )
        }
    }

    private fun updateThreads(transform: (List<ChatThread>) -> List<ChatThread>) {
        val next = transform(_uiState.value.threads)
        _uiState.update { it.copy(threads = next) }
        persistThreadsAsync(next)
    }

    private fun persistThreadsAsync(snapshot: List<ChatThread> = _uiState.value.threads) {
        viewModelScope.launch(Dispatchers.IO) {
            persistThreadsToRepository(snapshot, forceLocalOnly = false)
        }
    }

    private suspend fun loadThreadsFromActiveStorage(allowLegacyLocalImport: Boolean): List<ChatThread> {
        val activeMode = storageProvider.refreshActiveMode()
        val repo = storageProvider.getActiveRepository()
        val storageThreads = runCatching { repo.getThreads().first() }.getOrDefault(emptyList())

        // Safe one-time import from legacy encrypted threads.enc into Local Room DB only.
        // Never deletes threads.enc and never auto-uploads local chats to User Firebase.
        if (allowLegacyLocalImport && activeMode == StorageMode.LOCAL_ROOM && storageThreads.isEmpty()) {
            val legacy = runCatching { store.loadThreads() }.getOrDefault(emptyList())
            if (legacy.isNotEmpty()) {
                persistThreadsToRepository(legacy, forceLocalOnly = true)
                return loadThreadsFromActiveStorage(allowLegacyLocalImport = false)
            }
        }

        val loaded = storageThreads.map { st ->
            val msgs = runCatching { repo.getMessages(st.id).first() }.getOrDefault(emptyList())
            ChatSpaceStorageMapper.toChatThread(st, msgs)
        }.sortedWith(compareByDescending<ChatThread> { it.pinned }.thenByDescending { it.updatedAtMillis })

        persistMutex.withLock {
            lastPersistedThreadHashes.clear()
            lastPersistedMessageHashes.clear()
            loaded.forEach { t ->
                val st = ChatSpaceStorageMapper.toStorageThread(t, "")
                lastPersistedThreadHashes[st.id] = threadMetaSignature(st)
                t.messages.forEach { m ->
                    val sm = ChatSpaceStorageMapper.toStorageMessage(t, m, "")
                    lastPersistedMessageHashes["${st.id}::${sm.id}"] = messageSignature(sm)
                }
            }
        }
        return loaded
    }

    private suspend fun persistThreadsToRepository(
        snapshot: List<ChatThread>,
        forceLocalOnly: Boolean,
    ) {
        persistMutex.withLock {
            val repo = if (forceLocalOnly) {
                storageProvider.localRepository
            } else {
                storageProvider.refreshActiveMode()
                storageProvider.getActiveRepository()
            }
            snapshot.forEach { thread ->
                val st = ChatSpaceStorageMapper.toStorageThread(thread, "")
                val tHash = threadMetaSignature(st)
                if (lastPersistedThreadHashes[st.id] != tHash) {
                    if (repo.saveThread(st).isSuccess) {
                        lastPersistedThreadHashes[st.id] = tHash
                    }
                }
                thread.messages.forEach { msg ->
                    val sm = ChatSpaceStorageMapper.toStorageMessage(thread, msg, "")
                    val mKey = "${st.id}::${sm.id}"
                    val mHash = messageSignature(sm)
                    if (lastPersistedMessageHashes[mKey] != mHash) {
                        if (repo.saveMessage(sm).isSuccess) {
                            lastPersistedMessageHashes[mKey] = mHash
                        }
                    }
                }
            }
        }
    }

    private fun threadMetaSignature(st: com.example.dualstorage.StorageChatThread): Int {
        var r = st.title.hashCode()
        r = 31 * r + st.pinned.hashCode()
        r = 31 * r + st.archived.hashCode()
        r = 31 * r + st.workspaceId.hashCode()
        r = 31 * r + st.updatedAtMs.hashCode()
        return r
    }

    private fun messageSignature(sm: com.example.dualstorage.StorageChatMessage): Int {
        var r = sm.role.hashCode()
        r = 31 * r + sm.content.hashCode()
        r = 31 * r + sm.createdAtMs.hashCode()
        r = 31 * r + sm.metadataJson.hashCode()
        return r
    }

    private fun buildThreadTitle(prompt: String): String {
        val compact = prompt.replace(Regex("\\s+"), " ").trim()
        if (compact.isEmpty()) return "New Chat"
        return if (compact.length <= 44) compact else compact.take(44).trimEnd() + "…"
    }

    private fun encodeAttachmentBase64(att: ChatAttachment): String? {
        return runCatching {
            val maxBytes = 4 * 1024 * 1024
            val bytes = when {
                !att.localPath.isNullOrBlank() -> {
                    val file = File(att.localPath)
                    if (!file.exists() || !file.canRead() || file.length() > maxBytes) return null
                    file.readBytes()
                }
                att.uriString.isNotBlank() -> {
                    getApplication<Application>().contentResolver
                        .openInputStream(Uri.parse(att.uriString))
                        ?.use { input ->
                            val buffer = ByteArray(maxBytes + 1)
                            var total = 0
                            while (total < buffer.size) {
                                val read = input.read(buffer, total, buffer.size - total)
                                if (read <= 0) break
                                total += read
                            }
                            if (total <= 0 || total > maxBytes) return null
                            buffer.copyOf(total)
                        } ?: return null
                }
                else -> return null
            }
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        streamingJob?.cancel()
        videoJob?.cancel()
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    companion object {
        const val VYOM_REUSE_PROVIDER_ID = "provider_vyom_gemini_reuse"
    }
}
