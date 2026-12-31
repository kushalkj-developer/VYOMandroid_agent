package com.example.chatspace.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.chatspace.ChatSpaceViewModel
import com.example.chatspace.media.ComposerMediaMode
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatAttachment
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ProviderApiType
import com.example.ui.components.FormattedReplyContent
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.TargetFps
import kotlinx.coroutines.launch
import java.util.Locale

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

    var showModelMenu by remember { mutableStateOf(false) }
    var showWorkspaceMenu by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showNewWorkspaceDialog by remember { mutableStateOf(false) }
    var newWorkspaceName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<ChatThread?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ChatThread?>(null) }
    var exportTarget by remember { mutableStateOf<ChatThread?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showActionLog by remember { mutableStateOf(false) }
    var showPromptsDialog by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showCompareDialog by remember { mutableStateOf(false) }
    var showImageGenDialog by remember { mutableStateOf(false) }

    // Close drawer first on back press
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    // Auto-scroll to latest message while streaming
    val messageCount = state.activeThread?.messages?.size ?: 0
    val lastTextLen = state.activeThread?.messages?.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messageCount, lastTextLen) {
        if (messageCount > 0) {
            listState.animateScrollToItem(messageCount - 1)
        }
    }

    // Zero-permission Photo Picker
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            chatViewModel.addAttachmentFromUri(uri, AttachmentKind.IMAGE)
        }
    }

    // System file picker (SAF)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            chatViewModel.addAttachmentFromUri(uri, AttachmentKind.FILE)
        }
    }

    // Camera capture
    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (saved && uri != null) {
            chatViewModel.addAttachmentFromUri(uri, AttachmentKind.CAMERA)
        }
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
        if (granted) {
            chatViewModel.toggleDictation()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = CardDark,
                drawerContentColor = Color.White,
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                ChatHistoryDrawerContent(
                    threads = state.filteredThreads,
                    activeThreadId = state.activeThreadId,
                    workspaces = state.workspaces,
                    selectedWorkspaceFilterId = state.historyWorkspaceFilterId,
                    searchQuery = state.historySearchQuery,
                    onSearchChanged = { chatViewModel.setHistorySearchQuery(it) },
                    onFilterWorkspace = { chatViewModel.setHistoryWorkspaceFilter(it) },
                    onNewChat = {
                        chatViewModel.startNewChat()
                        scope.launch { drawerState.close() }
                    },
                    onOpenThread = { id ->
                        chatViewModel.openThread(id)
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
                .imePadding(),
        ) {
            // Top bar: Back, History Drawer, Model Selector, Workspace Selector, New Chat
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("chat_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = palette.accent,
                    )
                }
                IconButton(
                    onClick = { scope.launch { drawerState.open() } },
                    modifier = Modifier.testTag("chat_history_drawer_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open chat history",
                        tint = Color.White,
                    )
                }

                // Model Selector Pill
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = CardDark.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { showModelMenu = true }
                            .testTag("chat_model_selector"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = state.selectedProvider?.displayLabel ?: "Select Model",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Choose model",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showModelMenu,
                        onDismissRequest = { showModelMenu = false },
                    ) {
                        val enabledProviders = state.providers.filter { it.enabled }
                        if (enabledProviders.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("No models configured yet") },
                                onClick = {
                                    showModelMenu = false
                                    onOpenModelsSettings()
                                },
                            )
                        } else {
                            enabledProviders.forEach { cfg ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = cfg.displayLabel,
                                                fontWeight = if (cfg.id == state.selectedProvider?.id) FontWeight.Bold else FontWeight.Normal,
                                            )
                                            Text(
                                                text = cfg.modelId.ifBlank { cfg.apiType.displayName },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextMuted,
                                            )
                                        }
                                    },
                                    onClick = {
                                        chatViewModel.selectProvider(cfg.id)
                                        showModelMenu = false
                                    },
                                )
                            }
                        }
                        HorizontalDivider()
                        listOf(
                            ProviderApiType.OPENROUTER,
                            ProviderApiType.NVIDIA,
                            ProviderApiType.GROQ,
                            ProviderApiType.GEMINI,
                        ).forEach { apiType ->
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accent) },
                                text = {
                                    Column {
                                        Text("Add ${apiType.displayName}")
                                        Text(
                                            text = apiType.baseUrlHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextDim,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                onClick = {
                                    showModelMenu = false
                                    chatViewModel.requestAddProviderInSettings(apiType)
                                    onOpenModelsSettings()
                                },
                                modifier = Modifier.testTag("model_selector_add_${apiType.name.lowercase()}"),
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            text = { Text("Manage Models…") },
                            onClick = {
                                showModelMenu = false
                                onOpenModelsSettings()
                            },
                        )
                    }
                }

                // Workspace Selector
                Box {
                    IconButton(
                        onClick = { showWorkspaceMenu = true },
                        modifier = Modifier.testTag("chat_workspace_selector"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = "Select workspace",
                            tint = palette.accent,
                        )
                    }
                    DropdownMenu(
                        expanded = showWorkspaceMenu,
                        onDismissRequest = { showWorkspaceMenu = false },
                    ) {
                        state.workspaces.forEach { ws ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = if (ws.id == state.selectedWorkspaceId) palette.accent else TextMuted,
                                    )
                                },
                                text = {
                                    Text(
                                        text = ws.name,
                                        fontWeight = if (ws.id == state.selectedWorkspaceId) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    chatViewModel.selectWorkspace(ws.id)
                                    showWorkspaceMenu = false
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            text = { Text("New Workspace…") },
                            onClick = {
                                showWorkspaceMenu = false
                                newWorkspaceName = ""
                                showNewWorkspaceDialog = true
                            },
                        )
                    }
                }

                IconButton(
                    onClick = { chatViewModel.startNewChat() },
                    modifier = Modifier.testTag("chat_new_chat_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = "New chat",
                        tint = Color.White,
                    )
                }
            }

            // One-time migration banner
            AnimatedVisibility(visible = state.migratedCountBanner > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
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
                            text = "Migrated ${state.migratedCountBanner} Console Archive session(s) into Chat history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { chatViewModel.dismissMigratedBanner() }) {
                            Text("OK", color = palette.accent)
                        }
                    }
                }
            }

            // Error banner
            AnimatedVisibility(visible = state.errorBanner != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x33FF5252),
                    border = BorderStroke(1.dp, Color(0x66FF5252)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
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

            // Chat | Terminal Switcher Tab Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = !state.showTerminalTab,
                    onClick = { chatViewModel.setShowTerminalTab(false) },
                    label = { Text("Chat") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary.copy(alpha = 0.28f),
                        selectedLabelColor = palette.accent,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chatspace_tab_chat"),
                )
                FilterChip(
                    selected = state.showTerminalTab,
                    onClick = { chatViewModel.setShowTerminalTab(true) },
                    label = { Text("Terminal") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary.copy(alpha = 0.28f),
                        selectedLabelColor = palette.accent,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chatspace_tab_terminal"),
                )
            }

            if (state.showTerminalTab) {
                ChatTerminalScreen(
                    sessions = state.terminalSessions,
                    activeSessionId = state.activeTerminalSessionId,
                    runtimeTools = state.runtimeTools,
                    safeAllowlist = state.safeCommandAllowlist,
                    workspaceName = state.selectedWorkspace?.name ?: "Default Workspace",
                    pcBridgeConnected = state.pcBridgeConnected,
                    onSelectSession = { chatViewModel.selectTerminalSession(it) },
                    onNewSession = { chatViewModel.createTerminalSession() },
                    onCloseSession = { chatViewModel.closeTerminalSession(it) },
                    onChangeTarget = { chatViewModel.setTerminalTarget(it) },
                    onRunCommand = { chatViewModel.runTerminalCommand(it) },
                    onStopCommand = { chatViewModel.stopTerminalCommand() },
                    onClearSession = { chatViewModel.clearActiveTerminalSession() },
                    onRemoveSafeCommand = { chatViewModel.removeSafeCommand(it) },
                    onRefreshRuntimeProbe = { chatViewModel.refreshRuntimeProbe() },
                    onSendOutputToChat = { chatViewModel.sendTerminalOutputToChat(it) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
            // Phase 2 Mode Selector Strip (Chat / Plan / Agent) + Action Log button
            ChatModeStrip(
                activeMode = state.activeMode,
                toolsSupported = state.selectedProvider?.capabilities?.tools == true,
                actionLogCount = state.actionLog.size,
                onModeSelected = { chatViewModel.setChatMode(it) },
                onOpenActionLog = { showActionLog = true },
            )

            // Main message canvas or Empty State
            val activeMessages = state.activeThread?.messages.orEmpty()
            if (activeMessages.isEmpty()) {
                ChatEmptyState(
                    hasProviderConfigured = state.selectedProvider != null,
                    workspaceName = state.selectedWorkspace?.name ?: "Default Workspace",
                    onConfigureModels = onOpenModelsSettings,
                    onStarterClick = { prompt ->
                        chatViewModel.updateDraftText(prompt)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("chat_message_list"),
                ) {
                    items(activeMessages, key = { it.id }) { msg ->
                        ChatMessageBubble(
                            message = msg,
                            onRetry = {
                                val tid = state.activeThreadId ?: return@ChatMessageBubble
                                chatViewModel.retryMessage(tid, msg.id)
                            },
                            onApprovePlan = { plan ->
                                val tid = state.activeThreadId ?: return@ChatMessageBubble
                                chatViewModel.approvePlan(tid, msg.id, plan)
                            },
                            onRejectPlan = { plan ->
                                val tid = state.activeThreadId ?: return@ChatMessageBubble
                                chatViewModel.rejectPlan(tid, msg.id, plan)
                            },
                            onAcceptDiff = { diff ->
                                val tid = state.activeThreadId ?: return@ChatMessageBubble
                                chatViewModel.acceptFileDiff(tid, msg.id, diff)
                            },
                            onRejectDiff = { diff ->
                                val tid = state.activeThreadId ?: return@ChatMessageBubble
                                chatViewModel.rejectFileDiff(tid, msg.id, diff)
                            },
                            onUndoDiff = { diff ->
                                val tid = state.activeThreadId ?: return@ChatMessageBubble
                                chatViewModel.undoFileDiff(tid, msg.id, diff)
                            },
                        )
                    }
                }
            }

            // Pending attachment strip
            AnimatedVisibility(visible = state.pendingAttachments.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(state.pendingAttachments, key = { it.id }) { att ->
                        AttachmentPreviewChip(
                            attachment = att,
                            onRemove = { chatViewModel.removePendingAttachment(att.id) },
                        )
                    }
                }
            }

            // Live Video Generation Polling Banner
            VideoJobProgressBanner(
                progress = state.videoJobProgress,
                onCancel = { chatViewModel.cancelVideoGeneration() },
            )

            // Separate Text | Image | Video composer mode toggle chips
            ComposerMediaModeRow(
                activeMode = state.composerMediaMode,
                onSelectMode = { chatViewModel.setComposerMediaMode(it) },
            )

            if (state.composerMediaMode == ComposerMediaMode.TEXT) {
                // Phase 4 & 5 Per-message options & quick extras strip
                val selectedCaps = state.selectedProvider?.capabilities
                val searchAvailable = selectedCaps?.tools == true && state.webSearchConfig.isReady
                val searchDisabledReason = when {
                    selectedCaps?.tools != true -> "Search disabled (model has Tools off)"
                    !state.webSearchConfig.isReady -> "Search disabled (configure in Settings > Models)"
                    else -> ""
                }
                ComposerOptionsStrip(
                    thinkingLevel = state.thinkingLevel,
                    thinkingSupported = selectedCaps?.thinking == true,
                    webSearchEnabled = state.webSearchToggleOn,
                    webSearchAvailable = searchAvailable,
                    webSearchDisabledReason = searchDisabledReason,
                    imageGenSupported = state.imageModelOptions.isNotEmpty(),
                    onSelectThinking = { chatViewModel.setThinkingLevel(it) },
                    onToggleWebSearch = { chatViewModel.setWebSearchToggle(it) },
                    onOpenPrompts = { showPromptsDialog = true },
                    onOpenMemory = { showMemoryDialog = true },
                    onOpenCompare = { showCompareDialog = true },
                    onOpenImageGen = { chatViewModel.setComposerMediaMode(ComposerMediaMode.IMAGE) },
                    onContinueOnPc = {
                        chatViewModel.continueActiveChatOnPc { intent ->
                            runCatching {
                                context.startActivity(android.content.Intent.createChooser(intent, "Continue on PC / Share"))
                            }
                        }
                    },
                )
            } else {
                val isVideo = state.composerMediaMode == ComposerMediaMode.VIDEO
                MediaGenerationOptionsBar(
                    isVideoMode = isVideo,
                    options = if (isVideo) state.videoModelOptions else state.imageModelOptions,
                    selectedOption = if (isVideo) state.selectedVideoOption else state.selectedImageOption,
                    aspectRatio = state.videoAspectRatio,
                    durationSeconds = state.videoDurationSeconds,
                    onSelectOption = { key ->
                        if (isVideo) chatViewModel.selectVideoModelOption(key)
                        else chatViewModel.selectImageModelOption(key)
                    },
                    onSelectAspectRatio = { chatViewModel.setVideoAspectRatio(it) },
                    onSelectDuration = { chatViewModel.setVideoDurationSeconds(it) },
                    onOpenModelsSettings = onOpenModelsSettings,
                )
            }

            // Gemini-style dark Composer bar
            Surface(
                color = CardDark.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, BorderSubtle.copy(alpha = 0.8f)),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box {
                        IconButton(
                            onClick = { showAttachMenu = true },
                            modifier = Modifier.testTag("chat_attach_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Attach file, image, or camera photo",
                                tint = palette.accent,
                            )
                        }
                        DropdownMenu(
                            expanded = showAttachMenu,
                            onDismissRequest = { showAttachMenu = false },
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                text = { Text("Image") },
                                onClick = {
                                    showAttachMenu = false
                                    imagePickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                                text = { Text("File") },
                                onClick = {
                                    showAttachMenu = false
                                    filePickerLauncher.launch(arrayOf("*/*"))
                                },
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                                text = { Text("Camera") },
                                onClick = {
                                    showAttachMenu = false
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA,
                                    ) == PackageManager.PERMISSION_GRANTED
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
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.draftText,
                        onValueChange = { chatViewModel.updateDraftText(it) },
                        placeholder = {
                            Text(
                                text = when {
                                    state.isDictating -> "Listening…"
                                    state.composerMediaMode == ComposerMediaMode.IMAGE -> "Describe the image to generate…"
                                    state.composerMediaMode == ComposerMediaMode.VIDEO -> "Describe the video scene…"
                                    else -> "Ask anything…"
                                },
                                color = if (state.isDictating) palette.accent else TextDim,
                            )
                        },
                        maxLines = 5,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent.copy(alpha = 0.65f),
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = VoidBlack.copy(alpha = 0.65f),
                            unfocusedContainerColor = VoidBlack.copy(alpha = 0.55f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_composer_input"),
                    )

                    IconButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) chatViewModel.toggleDictation()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.testTag("chat_mic_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = if (state.isDictating) "Stop dictation" else "Voice dictation",
                            tint = if (state.isDictating) Color(0xFFFF6B6B) else TextBody,
                        )
                    }

                    IconButton(
                        onClick = onOpenLiveVoice,
                        modifier = Modifier.testTag("chat_live_voice_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Open live voice mode",
                            tint = palette.accent,
                        )
                    }

                    if (state.isStreaming) {
                        IconButton(
                            onClick = { chatViewModel.stopStreaming() },
                            modifier = Modifier.testTag("chat_stop_button"),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFFF5252),
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "Stop response",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        val busyMedia = when (state.composerMediaMode) {
                            ComposerMediaMode.IMAGE -> state.isGeneratingImage
                            ComposerMediaMode.VIDEO -> state.videoJobProgress.isRunning
                            ComposerMediaMode.TEXT -> false
                        }
                        val canSend = !busyMedia && when (state.composerMediaMode) {
                            ComposerMediaMode.TEXT -> state.draftText.isNotBlank() || state.pendingAttachments.isNotEmpty()
                            ComposerMediaMode.IMAGE -> state.draftText.isNotBlank()
                            ComposerMediaMode.VIDEO -> state.draftText.isNotBlank()
                        }
                        IconButton(
                            onClick = { chatViewModel.submitComposerForActiveMode() },
                            enabled = canSend,
                            modifier = Modifier.testTag("chat_send_button"),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (canSend) palette.primary else BorderSubtle,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (busyMedia) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = VoidBlack,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Send",
                                            tint = if (canSend) VoidBlack else TextDim,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            } // end Chat tab else branch
        }
    }

    // New Workspace Dialog
    if (showNewWorkspaceDialog) {
        AlertDialog(
            onDismissRequest = { showNewWorkspaceDialog = false },
            title = { Text("New Workspace") },
            text = {
                OutlinedTextField(
                    value = newWorkspaceName,
                    onValueChange = { newWorkspaceName = it },
                    label = { Text("Workspace name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatViewModel.createWorkspace(newWorkspaceName)
                        showNewWorkspaceDialog = false
                    },
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewWorkspaceDialog = false }) { Text("Cancel") }
            },
        )
    }

    // Rename Thread Dialog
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
                TextButton(
                    onClick = {
                        chatViewModel.renameThread(target.id, renameDraft)
                        renameTarget = null
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    // Delete Thread Dialog
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Chat?") },
            text = { Text("Permanently remove \"${target.title}\" from local encrypted history?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatViewModel.deleteThread(target.id)
                        deleteTarget = null
                    },
                ) {
                    Text("Delete", color = Color(0xFFFF6B6B))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    // Export Thread Format Dialog
    exportTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { exportTarget = null },
            title = { Text("Export Chat") },
            text = { Text("Share \"${target.title}\" as Markdown or JSON.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        exportTarget = null
                        chatViewModel.buildExportShareIntent(target, asJson = false)?.let { intent ->
                            runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Export Markdown")) }
                        }
                    },
                ) { Text("Markdown") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        exportTarget = null
                        chatViewModel.buildExportShareIntent(target, asJson = true)?.let { intent ->
                            runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Export JSON")) }
                        }
                    },
                ) { Text("JSON") }
            },
        )
    }

    // Phase 2/3 Sensitive Action & Command Approval Gate
    state.pendingToolApproval?.let { approval ->
        ToolApprovalDialog(
            approval = approval,
            canAlwaysAllowSafe = state.pendingApprovalCanAlwaysAllow,
            onDecision = { decision -> chatViewModel.resolvePendingToolApproval(decision) },
        )
    }

    // Phase 2 Action Log Dialog
    if (showActionLog) {
        ActionLogDialog(
            entries = state.actionLog,
            onDismiss = { showActionLog = false },
        )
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

    if (showMemoryDialog) {
        ProjectMemoryDialog(
            workspaceName = state.selectedWorkspace?.name ?: "Default Workspace",
            initialMemory = state.workspaceMemory,
            onSave = { mem -> chatViewModel.saveWorkspaceMemory(mem) },
            onDismiss = { showMemoryDialog = false },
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

    if (showImageGenDialog) {
        ImageGenDialog(
            isGenerating = state.isGeneratingImage,
            onGenerate = { prompt ->
                showImageGenDialog = false
                chatViewModel.generateImageFromPrompt(prompt)
            },
            onDismiss = { showImageGenDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatEmptyState(
    hasProviderConfigured: Boolean,
    workspaceName: String,
    onConfigureModels: () -> Unit,
    onStarterClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val starters = remember {
        listOf(
            "Summarize this code snippet",
            "Draft a Kotlin Compose screen",
            "Explain an Android error",
        )
    }
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(modifier = Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            VoiceOrb(
                isListening = false,
                audioLevelProvider = { 0.08f },
                targetFps = TargetFps.FPS_30,
                highDetail = false,
                calmMode = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Where should we start?",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Workspace: $workspaceName",
            style = MaterialTheme.typography.labelMedium,
            color = TextDim,
        )
        Spacer(Modifier.height(18.dp))

        if (!hasProviderConfigured) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CardDark.copy(alpha = 0.90f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Add a model provider in Settings > Models to start chatting (or opt in to reuse your existing VYOM Gemini key).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                    )
                    Button(
                        onClick = onConfigureModels,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chat_empty_configure_models_btn"),
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Settings > Models")
                    }
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                starters.forEachIndexed { idx, text ->
                    OutlinedButton(
                        onClick = { onStarterClick(text) },
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chat_starter_chip_$idx"),
                    ) {
                        Text(text, color = TextBody)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    onRetry: () -> Unit,
    onApprovePlan: (com.example.chatspace.model.AgentPlanProposal) -> Unit = {},
    onRejectPlan: (com.example.chatspace.model.AgentPlanProposal) -> Unit = {},
    onAcceptDiff: (com.example.chatspace.model.PendingFileDiff) -> Unit = {},
    onRejectDiff: (com.example.chatspace.model.PendingFileDiff) -> Unit = {},
    onUndoDiff: (com.example.chatspace.model.PendingFileDiff) -> Unit = {},
) {
    val palette = LocalOrbPalette.current
    val isUser = message.role == ChatRole.USER
    val isSystem = message.role == ChatRole.SYSTEM
    var showReasoning by remember(message.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = when {
            isUser -> Alignment.End
            isSystem -> Alignment.CenterHorizontally
            else -> Alignment.Start
        },
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp,
            ),
            color = when {
                isUser -> palette.primary.copy(alpha = 0.22f)
                isSystem -> CardDark.copy(alpha = 0.65f)
                else -> CardDark.copy(alpha = 0.90f)
            },
            border = BorderStroke(
                1.dp,
                when {
                    isUser -> palette.accent.copy(alpha = 0.45f)
                    else -> BorderSubtle
                },
            ),
            modifier = Modifier.widthIn(max = 560.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!isUser && !message.providerLabel.isNullOrBlank()) {
                    Text(
                        text = buildString {
                            append(message.providerLabel)
                            if (!message.modelId.isNullOrBlank()) append(" · ${message.modelId}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                    )
                }

                // Real API-returned reasoning block ONLY (never faked)
                if (!message.reasoningSummary.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VoidBlack.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showReasoning = !showReasoning },
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Reasoning (from API)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                )
                                Icon(
                                    imageVector = if (showReasoning) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showReasoning) "Collapse reasoning" else "Expand reasoning",
                                    tint = TextMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            AnimatedVisibility(visible = showReasoning) {
                                Text(
                                    text = message.reasoningSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextDim,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }

                // Attachments / image preview
                if (message.attachments.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        message.attachments.forEach { att ->
                            if (att.kind == AttachmentKind.VIDEO) {
                                VideoAttachmentCard(attachment = att)
                            } else if (att.kind == AttachmentKind.IMAGE || att.kind == AttachmentKind.CAMERA) {
                                val imgContext = LocalContext.current
                                if (!LocalInspectionMode.current) {
                                    AsyncImage(
                                        model = Uri.parse(att.uriString),
                                        contentDescription = att.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(120.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                runCatching {
                                                    val view = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                                        setDataAndType(Uri.parse(att.uriString), att.mimeType.ifBlank { "image/*" })
                                                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    imgContext.startActivity(view)
                                                }
                                            },
                                    )
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = VoidBlack.copy(alpha = 0.6f),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.accent)
                                        Text(att.displayName, style = MaterialTheme.typography.labelSmall, color = TextBody, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isUser && message.timelineSteps.isNotEmpty()) {
                    AgentTimelineSection(steps = message.timelineSteps)
                }

                if (!isUser && message.checklist.isNotEmpty()) {
                    AgentChecklistCard(items = message.checklist)
                }

                if (!isUser && message.planProposal != null) {
                    PlanProposalCard(
                        plan = message.planProposal,
                        onApprove = { onApprovePlan(message.planProposal) },
                        onReject = { onRejectPlan(message.planProposal) },
                    )
                }

                if (!isUser && message.fileDiffs.isNotEmpty()) {
                    message.fileDiffs.forEach { diff ->
                        FileDiffCard(
                            diff = diff,
                            onAccept = { onAcceptDiff(diff) },
                            onReject = { onRejectDiff(diff) },
                            onUndo = { onUndoDiff(diff) },
                        )
                    }
                }

                if (message.text.isNotEmpty()) {
                    if (isUser) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                        )
                    } else {
                        FormattedReplyContent(
                            text = message.text,
                            textColor = TextBody,
                            testTagPrefix = "chat_msg_${message.id}",
                        )
                    }
                } else if (message.isStreaming) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                        Text("Streaming…", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }

                if (!isUser && message.searchSources.isNotEmpty()) {
                    SearchSourcesRow(sources = message.searchSources)
                }

                if (!message.errorMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x33FF5252), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = message.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFA5A5),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry message", tint = Color.White)
                        }
                    }
                }

                if (!isUser && !message.isStreaming && (message.inputTokens > 0 || message.outputTokens > 0)) {
                    val costStr = if (message.costEstimateUsd > 0.0) {
                        " · ~$${String.format(Locale.US, "%.4f", message.costEstimateUsd)}"
                    } else ""
                    Text(
                        text = "${message.inputTokens} in / ${message.outputTokens} out tokens$costStr",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextDim,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentPreviewChip(
    attachment: ChatAttachment,
    onRemove: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = CardDark,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if ((attachment.kind == AttachmentKind.IMAGE || attachment.kind == AttachmentKind.CAMERA) &&
                !LocalInspectionMode.current
            ) {
                AsyncImage(
                    model = Uri.parse(attachment.uriString),
                    contentDescription = attachment.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            } else {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
            }
            Text(
                text = attachment.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", tint = TextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ChatHistoryDrawerContent(
    threads: List<ChatThread>,
    activeThreadId: String?,
    workspaces: List<com.example.chatspace.model.ChatWorkspace>,
    selectedWorkspaceFilterId: String?,
    searchQuery: String,
    onSearchChanged: (String) -> Unit,
    onFilterWorkspace: (String?) -> Unit,
    onNewChat: () -> Unit,
    onOpenThread: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onRename: (ChatThread) -> Unit,
    onExport: (ChatThread) -> Unit,
    onDelete: (ChatThread) -> Unit,
) {
    val palette = LocalOrbPalette.current
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Chat History",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
            TextButton(
                onClick = onNewChat,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("drawer_new_chat_btn"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("New", color = palette.accent)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChanged,
            placeholder = { Text("Search chats…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drawer_search_input"),
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(
                    selected = selectedWorkspaceFilterId == null,
                    onClick = { onFilterWorkspace(null) },
                    label = { Text("All") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                        selectedLabelColor = palette.accent,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            items(workspaces, key = { it.id }) { ws ->
                FilterChip(
                    selected = selectedWorkspaceFilterId == ws.id,
                    onClick = { onFilterWorkspace(ws.id) },
                    label = { Text(ws.name, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                        selectedLabelColor = palette.accent,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (threads.isEmpty()) {
                item {
                    Text(
                        text = "No conversations found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextDim,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            items(threads, key = { it.id }) { thread ->
                var menuOpen by remember(thread.id) { mutableStateOf(false) }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (thread.id == activeThreadId) palette.primary.copy(alpha = 0.2f) else VoidBlack.copy(alpha = 0.45f),
                    border = BorderStroke(
                        1.dp,
                        if (thread.id == activeThreadId) palette.accent.copy(alpha = 0.45f) else BorderSubtle.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenThread(thread.id) }
                        .testTag("drawer_thread_${thread.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (thread.pinned) {
                                    Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = palette.accent, modifier = Modifier.size(13.dp))
                                }
                                Text(
                                    text = thread.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = buildString {
                                    append("${thread.messages.size} msg")
                                    if (thread.migratedFromConsole) append(" · Console")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextDim,
                            )
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Chat actions", tint = TextMuted)
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                    text = { Text(if (thread.pinned) "Unpin" else "Pin") },
                                    onClick = {
                                        menuOpen = false
                                        onTogglePin(thread.id)
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    text = { Text("Rename") },
                                    onClick = {
                                        menuOpen = false
                                        onRename(thread)
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    text = { Text("Export") },
                                    onClick = {
                                        menuOpen = false
                                        onExport(thread)
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = Color(0xFFFF6B6B)) },
                                    text = { Text("Delete", color = Color(0xFFFF6B6B)) },
                                    onClick = {
                                        menuOpen = false
                                        onDelete(thread)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
