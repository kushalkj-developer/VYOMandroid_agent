package com.example.chatspace.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.chatspace.ChatSpaceViewModel
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatSpaceSection
import com.example.chatspace.model.ChatThread
import com.example.ui.theme.LocalOrbPalette
import kotlinx.coroutines.launch

@Composable
fun ChatSpaceScreen(
    chatViewModel: ChatSpaceViewModel,
    onBack: () -> Unit,
    onOpenModelsSettings: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by chatViewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalOrbPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val listState = rememberLazyListState()

    var showModelSheet by remember { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ChatThread?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ChatThread?>(null) }
    var exportTarget by remember { mutableStateOf<ChatThread?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showActionLog by remember { mutableStateOf(false) }
    var showPromptsDialog by remember { mutableStateOf(false) }
    var showCompareDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = drawerState.isOpen || state.activeSection != ChatSpaceSection.CHATS) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            state.activeSection != ChatSpaceSection.CHATS -> chatViewModel.selectChatSpaceSection(ChatSpaceSection.CHATS)
            else -> onBack()
        }
    }

    val messageCount = state.activeThread?.messages?.size ?: 0
    val lastTextLen = state.activeThread?.messages?.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messageCount, lastTextLen) {
        if (messageCount > 0 && state.activeSection == ChatSpaceSection.CHATS) {
            listState.animateScrollToItem(messageCount - 1)
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) chatViewModel.addAttachmentFromUri(uri, AttachmentKind.IMAGE)
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) chatViewModel.addAttachmentFromUri(uri, AttachmentKind.FILE)
    }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (saved && uri != null) chatViewModel.addAttachmentFromUri(uri, AttachmentKind.CAMERA)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val uri = chatViewModel.createCameraCaptureUri()
            if (uri != null) {
                pendingCameraUri = uri
                cameraCaptureLauncher.launch(uri)
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) chatViewModel.toggleDictation()
    }

    ChatSpaceMinimalTheme {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = ChatMinimalColors.Drawer,
                    drawerContentColor = ChatMinimalColors.TextPrimary,
                    modifier = Modifier.widthIn(max = 316.dp),
                ) {
                    ClaudeStyleDrawerContent(
                        activeSection = state.activeSection,
                        threads = state.filteredThreads,
                        activeThreadId = state.activeThreadId,
                        workspaces = state.workspaces,
                        selectedWorkspace = state.selectedWorkspace,
                        selectedWorkspaceFilterId = state.historyWorkspaceFilterId,
                        searchQuery = state.historySearchQuery,
                        onSelectSection = { section ->
                            chatViewModel.selectChatSpaceSection(section)
                            scope.launch { drawerState.close() }
                        },
                        onSearchChanged = { chatViewModel.setHistorySearchQuery(it) },
                        onFilterWorkspace = { chatViewModel.setHistoryWorkspaceFilter(it) },
                        onNewChat = {
                            chatViewModel.startNewChat()
                            chatViewModel.selectChatSpaceSection(ChatSpaceSection.CHATS)
                            scope.launch { drawerState.close() }
                        },
                        onOpenThread = { id ->
                            chatViewModel.openThread(id)
                            chatViewModel.selectChatSpaceSection(ChatSpaceSection.CHATS)
                            scope.launch { drawerState.close() }
                        },
                        onTogglePin = { chatViewModel.togglePinThread(it) },
                        onRename = { thread ->
                            renameTarget = thread
                            renameDraft = thread.title
                        },
                        onExport = { thread -> exportTarget = thread },
                        onDelete = { thread -> deleteTarget = thread },
                    )
                }
            },
            modifier = modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ChatMinimalColors.Canvas)
                    .imePadding(),
            ) {
                MinimalChatTopBar(
                    activeSection = state.activeSection,
                    activeMode = state.activeMode,
                    activeModelLabel = state.activeRoutingModeLabel,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenQuickSheet = { showModelSheet = true },
                    onReturnToChats = { chatViewModel.selectChatSpaceSection(ChatSpaceSection.CHATS) },
                )

                AnimatedVisibility(visible = state.migratedCountBanner > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ChatMinimalColors.PillSurface,
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Migrated ${state.migratedCountBanner} Console Archive session(s).",
                                style = MaterialTheme.typography.bodySmall,
                                color = ChatMinimalColors.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { chatViewModel.dismissMigratedBanner() }) {
                                Text("OK", color = palette.accent)
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = state.errorBanner != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x33FF5252),
                        border = BorderStroke(1.dp, Color(0x66FF5252)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.errorBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFA5A5),
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { chatViewModel.dismissBanners() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color(0xFFFFA5A5))
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = state.statusBanner != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ChatMinimalColors.PillSurface,
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.statusBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = ChatMinimalColors.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { chatViewModel.dismissBanners() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss status", tint = ChatMinimalColors.TextMuted)
                            }
                        }
                    }
                }

                when (state.activeSection) {
                    ChatSpaceSection.CHATS -> {
                        val activeMessages = state.activeThread?.messages.orEmpty()
                        if (activeMessages.isEmpty()) {
                            ClaudeEmptyCenterpiece(
                                selectedProvider = state.selectedProvider,
                                activeMode = state.activeMode,
                                onOpenModelSheet = { showModelSheet = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .testTag("chat_message_list"),
                            ) {
                                items(activeMessages, key = { it.id }) { msg ->
                                    MinimalChatMessageItem(
                                        message = msg,
                                        onRetry = {
                                            val tid = state.activeThreadId ?: return@MinimalChatMessageItem
                                            chatViewModel.retryMessage(tid, msg.id)
                                        },
                                        onApprovePlan = { plan ->
                                            val tid = state.activeThreadId ?: return@MinimalChatMessageItem
                                            chatViewModel.approvePlan(tid, msg.id, plan)
                                        },
                                        onRejectPlan = { plan ->
                                            val tid = state.activeThreadId ?: return@MinimalChatMessageItem
                                            chatViewModel.rejectPlan(tid, msg.id, plan)
                                        },
                                        onAcceptDiff = { diff ->
                                            val tid = state.activeThreadId ?: return@MinimalChatMessageItem
                                            chatViewModel.acceptFileDiff(tid, msg.id, diff)
                                        },
                                        onRejectDiff = { diff ->
                                            val tid = state.activeThreadId ?: return@MinimalChatMessageItem
                                            chatViewModel.rejectFileDiff(tid, msg.id, diff)
                                        },
                                        onUndoDiff = { diff ->
                                            val tid = state.activeThreadId ?: return@MinimalChatMessageItem
                                            chatViewModel.undoFileDiff(tid, msg.id, diff)
                                        },
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = state.pendingAttachments.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                items(state.pendingAttachments, key = { it.id }) { att ->
                                    MinimalAttachmentPreviewChip(
                                        attachment = att,
                                        onRemove = { chatViewModel.removePendingAttachment(att.id) },
                                    )
                                }
                            }
                        }

                        FloatingPillComposer(
                            draftText = state.draftText,
                            isStreaming = state.isStreaming,
                            isDictating = state.isDictating,
                            hasPendingAttachments = state.pendingAttachments.isNotEmpty(),
                            onDraftChange = { chatViewModel.updateDraftText(it) },
                            onOpenPlusSheet = { showPlusSheet = true },
                            onToggleDictation = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) chatViewModel.toggleDictation()
                                else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onOpenLiveVoice = onOpenLiveVoice,
                            onSend = { chatViewModel.sendMessage() },
                            onStop = { chatViewModel.stopStreaming() },
                        )
                    }

                    ChatSpaceSection.PROJECTS -> {
                        ProjectsSpaceScreen(
                            workspaces = state.workspaces,
                            selectedWorkspaceId = state.selectedWorkspaceId,
                            threads = state.threads,
                            workspaceMemory = state.workspaceMemory,
                            savedPrompts = state.savedPrompts,
                            onSelectWorkspace = { chatViewModel.selectWorkspace(it) },
                            onCreateWorkspace = { chatViewModel.createWorkspace(it) },
                            onSaveWorkspaceMemory = { chatViewModel.saveWorkspaceMemory(it) },
                            onAddPrompt = { title, content -> chatViewModel.addSavedPrompt(title, content) },
                            onDeletePrompt = { chatViewModel.deleteSavedPrompt(it) },
                            onUsePromptInChat = { body ->
                                chatViewModel.updateDraftText(body)
                                chatViewModel.selectChatSpaceSection(ChatSpaceSection.CHATS)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }

                    ChatSpaceSection.CODE -> {
                        CodeIdeScreen(
                            editorState = state.codeEditorState,
                            workspaceName = state.selectedWorkspace?.name ?: "Default Workspace",
                            activeMessages = state.activeThread?.messages.orEmpty(),
                            activeMode = state.activeMode,
                            isStreaming = state.isStreaming,
                            terminalSessions = state.terminalSessions,
                            activeTerminalSessionId = state.activeTerminalSessionId,
                            runtimeTools = state.runtimeTools,
                            safeAllowlist = state.safeCommandAllowlist,
                            pcBridgeConnected = state.pcBridgeConnected,
                            onToggleExplorer = { chatViewModel.toggleCodeExplorer() },
                            onRefreshTree = { chatViewModel.refreshCodeWorkspaceTree() },
                            onOpenFile = { chatViewModel.openFileInEditor(it) },
                            onSelectTab = { chatViewModel.selectEditorTab(it) },
                            onCloseTab = { chatViewModel.closeEditorTab(it) },
                            onUpdateDraft = { chatViewModel.updateActiveEditorDraft(it) },
                            onSaveFile = { chatViewModel.saveActiveEditorFile() },
                            onRevertFile = { chatViewModel.revertActiveEditorFile() },
                            onCreateFile = { path, body -> chatViewModel.createWorkspaceFile(path, body) },
                            onDeleteFile = { path -> chatViewModel.deleteWorkspaceFile(path) },
                            onToggleTerminal = { chatViewModel.setCodeBottomTerminalVisible(it) },
                            onToggleAgentSheet = { chatViewModel.setCodeCodingAgentSheetVisible(it) },
                            onSelectMode = { chatViewModel.setChatMode(it) },
                            onSendAgentPrompt = { chatViewModel.sendCodeAgentPrompt(it) },
                            onStopAgent = { chatViewModel.stopStreaming() },
                            onApprovePlan = { msg, plan ->
                                val tid = state.activeThreadId ?: return@CodeIdeScreen
                                chatViewModel.approvePlan(tid, msg.id, plan)
                            },
                            onRejectPlan = { msg, plan ->
                                val tid = state.activeThreadId ?: return@CodeIdeScreen
                                chatViewModel.rejectPlan(tid, msg.id, plan)
                            },
                            onAcceptDiff = { msg, diff ->
                                val tid = state.activeThreadId ?: return@CodeIdeScreen
                                chatViewModel.acceptFileDiff(tid, msg.id, diff)
                            },
                            onRejectDiff = { msg, diff ->
                                val tid = state.activeThreadId ?: return@CodeIdeScreen
                                chatViewModel.rejectFileDiff(tid, msg.id, diff)
                            },
                            onUndoDiff = { msg, diff ->
                                val tid = state.activeThreadId ?: return@CodeIdeScreen
                                chatViewModel.undoFileDiff(tid, msg.id, diff)
                            },
                            onSelectTerminalSession = { chatViewModel.selectTerminalSession(it) },
                            onNewTerminalSession = { chatViewModel.createTerminalSession() },
                            onCloseTerminalSession = { chatViewModel.closeTerminalSession(it) },
                            onChangeTerminalTarget = { chatViewModel.setTerminalTarget(it) },
                            onRunTerminalCommand = { chatViewModel.runTerminalCommand(it) },
                            onStopTerminalCommand = { chatViewModel.stopTerminalCommand() },
                            onClearTerminalSession = { chatViewModel.clearActiveTerminalSession() },
                            onRemoveSafeCommand = { chatViewModel.removeSafeCommand(it) },
                            onRefreshRuntimeProbe = { chatViewModel.refreshRuntimeProbe() },
                            onSendOutputToChat = { snippet ->
                                chatViewModel.sendTerminalOutputToChat(snippet)
                                chatViewModel.selectChatSpaceSection(ChatSpaceSection.CHATS)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }

                    ChatSpaceSection.IMAGE_STUDIO -> {
                        ImageStudioScreen(
                            options = state.imageModelOptions,
                            selectedOption = state.selectedImageOption,
                            threads = state.threads,
                            isGenerating = state.isGeneratingImage,
                            onSelectOption = { chatViewModel.selectImageModelOption(it) },
                            onGenerateImage = { chatViewModel.generateImageFromPrompt(it) },
                            onOpenModelsSettings = onOpenModelsSettings,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }

                    ChatSpaceSection.VIDEO_STUDIO -> {
                        VideoStudioScreen(
                            options = state.videoModelOptions,
                            selectedOption = state.selectedVideoOption,
                            aspectRatio = state.videoAspectRatio,
                            durationSeconds = state.videoDurationSeconds,
                            videoJobProgress = state.videoJobProgress,
                            threads = state.threads,
                            onSelectOption = { chatViewModel.selectVideoModelOption(it) },
                            onSelectAspectRatio = { chatViewModel.setVideoAspectRatio(it) },
                            onSelectDuration = { chatViewModel.setVideoDurationSeconds(it) },
                            onGenerateVideo = { chatViewModel.generateVideoFromPrompt(it) },
                            onCancelVideo = { chatViewModel.cancelVideoGeneration() },
                            onOpenModelsSettings = onOpenModelsSettings,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        }

        if (showModelSheet) {
            ModelAndModeSheet(
                providers = state.providers,
                selectedProvider = state.selectedProvider,
                activeMode = state.activeMode,
                actionLogCount = state.actionLog.size,
                onSelectProvider = { chatViewModel.selectProvider(it) },
                onSelectMode = { chatViewModel.setChatMode(it) },
                onOpenModelsSettings = onOpenModelsSettings,
                onOpenActionLog = { showActionLog = true },
                onDismiss = { showModelSheet = false },
                routingMode = state.routingMode,
                onSelectRoutingMode = { chatViewModel.setRoutingMode(it) },
                poolKeys = state.poolKeys,
                pinnedKeyId = state.pinnedKeyId,
                onSelectPinnedKey = { chatViewModel.setPinnedKeyId(it) },
            )
        }

        if (showPlusSheet) {
            val selectedCaps = state.selectedProvider?.capabilities
            val searchAvailable = selectedCaps?.tools == true && state.webSearchConfig.isReady
            ComposerPlusToolsSheet(
                thinkingLevel = state.thinkingLevel,
                thinkingSupported = selectedCaps?.thinking == true,
                webSearchEnabled = state.webSearchToggleOn,
                webSearchAvailable = searchAvailable,
                onAttachImage = {
                    imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onAttachFile = { filePickerLauncher.launch(arrayOf("*/*")) },
                onCaptureCamera = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        val uri = chatViewModel.createCameraCaptureUri()
                        if (uri != null) {
                            pendingCameraUri = uri
                            cameraCaptureLauncher.launch(uri)
                        }
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                onSelectThinking = { chatViewModel.setThinkingLevel(it) },
                onToggleWebSearch = { chatViewModel.setWebSearchToggle(it) },
                onOpenPrompts = { showPromptsDialog = true },
                onOpenCompare = { showCompareDialog = true },
                onContinueOnPc = {
                    chatViewModel.continueActiveChatOnPc { intent ->
                        runCatching { context.startActivity(Intent.createChooser(intent, "Continue on PC / Share")) }
                    }
                },
                onDismiss = { showPlusSheet = false },
            )
        }

        renameTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text("Rename Chat") },
                text = {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        chatViewModel.renameThread(target.id, renameDraft)
                        renameTarget = null
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
                },
            )
        }

        deleteTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete Chat?") },
                text = { Text("Permanently remove \"${target.title}\" from local encrypted history?") },
                confirmButton = {
                    TextButton(onClick = {
                        chatViewModel.deleteThread(target.id)
                        deleteTarget = null
                    }) { Text("Delete", color = Color(0xFFFF6B6B)) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
                },
            )
        }

        exportTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { exportTarget = null },
                title = { Text("Export Chat") },
                text = { Text("Share \"${target.title}\" as Markdown or JSON.") },
                confirmButton = {
                    TextButton(onClick = {
                        exportTarget = null
                        chatViewModel.buildExportShareIntent(target, asJson = false)?.let { intent ->
                            runCatching { context.startActivity(Intent.createChooser(intent, "Export Markdown")) }
                        }
                    }) { Text("Markdown") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        exportTarget = null
                        chatViewModel.buildExportShareIntent(target, asJson = true)?.let { intent ->
                            runCatching { context.startActivity(Intent.createChooser(intent, "Export JSON")) }
                        }
                    }) { Text("JSON") }
                },
            )
        }

        state.pendingToolApproval?.let { approval ->
            ToolApprovalDialog(
                approval = approval,
                canAlwaysAllowSafe = state.pendingApprovalCanAlwaysAllow,
                onDecision = { decision -> chatViewModel.resolvePendingToolApproval(decision) },
            )
        }

        if (showActionLog) {
            ActionLogDialog(entries = state.actionLog, onDismiss = { showActionLog = false })
        }

        if (showPromptsDialog) {
            SavedPromptsDialog(
                prompts = state.savedPrompts,
                onInsert = { body -> chatViewModel.updateDraftText(body) },
                onAdd = { title, body -> chatViewModel.addSavedPrompt(title, body) },
                onDelete = { id -> chatViewModel.deleteSavedPrompt(id) },
                onDismiss = { showPromptsDialog = false },
            )
        }

        if (showCompareDialog) {
            ModelCompareDialog(
                providers = state.providers,
                result = state.compareResult,
                onRunCompare = { prompt, leftId, rightId ->
                    chatViewModel.runModelCompare(prompt, leftId, rightId)
                },
                onDismiss = { showCompareDialog = false },
            )
        }
    }
}
