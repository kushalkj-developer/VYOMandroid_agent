package com.example.chatspace.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.editor.CodeEditorState
import com.example.chatspace.editor.CodeSyntaxHighlighter
import com.example.chatspace.editor.OpenCodeTab
import com.example.chatspace.model.AgentPlanProposal
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatMode
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.PendingFileDiff
import com.example.chatspace.terminal.RuntimeToolStatus
import com.example.chatspace.terminal.TerminalSession
import com.example.chatspace.terminal.TerminalTarget
import com.example.ui.theme.LocalOrbPalette

@Composable
fun CodeIdeScreen(
    editorState: CodeEditorState,
    workspaceName: String,
    activeMessages: List<ChatMessage>,
    activeMode: ChatMode,
    isStreaming: Boolean,
    terminalSessions: List<TerminalSession>,
    activeTerminalSessionId: String,
    runtimeTools: List<RuntimeToolStatus>,
    safeAllowlist: Set<String>,
    pcBridgeConnected: Boolean,
    onToggleExplorer: () -> Unit,
    onRefreshTree: () -> Unit,
    onOpenFile: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onUpdateDraft: (String) -> Unit,
    onSaveFile: () -> Unit,
    onRevertFile: () -> Unit,
    onCreateFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onToggleTerminal: (Boolean) -> Unit,
    onToggleAgentSheet: (Boolean) -> Unit,
    onSelectMode: (ChatMode) -> Unit,
    onSendAgentPrompt: (String) -> Unit,
    onStopAgent: () -> Unit,
    onApprovePlan: (ChatMessage, AgentPlanProposal) -> Unit,
    onRejectPlan: (ChatMessage, AgentPlanProposal) -> Unit,
    onAcceptDiff: (ChatMessage, PendingFileDiff) -> Unit,
    onRejectDiff: (ChatMessage, PendingFileDiff) -> Unit,
    onUndoDiff: (ChatMessage, PendingFileDiff) -> Unit,
    onSelectTerminalSession: (String) -> Unit,
    onNewTerminalSession: () -> Unit,
    onCloseTerminalSession: (String) -> Unit,
    onChangeTerminalTarget: (TerminalTarget) -> Unit,
    onRunTerminalCommand: (String) -> Unit,
    onStopTerminalCommand: () -> Unit,
    onClearTerminalSession: () -> Unit,
    onRemoveSafeCommand: (String) -> Unit,
    onRefreshRuntimeProbe: () -> Unit,
    onSendOutputToChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val activeTab = editorState.activeTab
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFilePath by remember { mutableStateOf("") }
    var deleteCandidatePath by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ChatMinimalColors.IdeCanvas)
            .testTag("code_ide_screen"),
    ) {
        // 1. VS Code Activity & Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatMinimalColors.IdePanel)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggleExplorer,
                modifier = Modifier.testTag("ide_toggle_explorer_btn"),
            ) {
                Icon(
                    imageVector = if (editorState.showExplorer) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                    contentDescription = "Toggle File Explorer",
                    tint = if (editorState.showExplorer) palette.accent else ChatMinimalColors.TextSecondary,
                )
            }

            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(editorState.openTabs, key = { it.relativePath }) { tab ->
                    val isSelected = tab.relativePath == activeTab?.relativePath
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) ChatMinimalColors.IdeTabActive else Color.Transparent,
                        border = if (isSelected) BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)) else null,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onSelectTab(tab.relativePath) }
                            .testTag("ide_tab_${tab.relativePath}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (tab.isDirty) "${tab.displayName} •" else tab.displayName,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = ChatCodeMono,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (isSelected) ChatMinimalColors.TextPrimary else ChatMinimalColors.TextMuted,
                                maxLines = 1,
                            )
                            IconButton(onClick = { onCloseTab(tab.relativePath) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close tab", tint = ChatMinimalColors.TextMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = {
                    newFilePath = ""
                    showNewFileDialog = true
                },
                modifier = Modifier.testTag("ide_new_file_btn"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New workspace file", tint = ChatMinimalColors.TextSecondary)
            }

            if (activeTab != null) {
                IconButton(
                    onClick = onSaveFile,
                    enabled = activeTab.isDirty,
                    modifier = Modifier.testTag("ide_save_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Save active file",
                        tint = if (activeTab.isDirty) palette.accent else ChatMinimalColors.TextMuted,
                    )
                }
            }

            IconButton(
                onClick = { onToggleTerminal(!editorState.showBottomTerminal) },
                modifier = Modifier.testTag("ide_toggle_terminal_btn"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = "Toggle integrated terminal",
                    tint = if (editorState.showBottomTerminal) palette.accent else ChatMinimalColors.TextSecondary,
                )
            }

            IconButton(
                onClick = { onToggleAgentSheet(true) },
                modifier = Modifier.testTag("ide_toggle_agent_btn"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Open Coding Agent",
                    tint = palette.accent,
                )
            }
        }

        HorizontalDivider(color = ChatMinimalColors.Hairline)

        // 2. Main Split Content: Collapsible Explorer + VS Code Canvas
        Row(
            modifier = Modifier
                .weight(if (editorState.showBottomTerminal) 0.56f else 1f)
                .fillMaxWidth(),
        ) {
            AnimatedVisibility(visible = editorState.showExplorer) {
                Column(
                    modifier = Modifier
                        .width(172.dp)
                        .fillMaxHeight()
                        .background(ChatMinimalColors.IdePanel)
                        .testTag("ide_file_explorer"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = workspaceName.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ChatMinimalColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRefreshTree) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh explorer", tint = ChatMinimalColors.TextMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                    HorizontalDivider(color = ChatMinimalColors.Hairline)

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        if (editorState.treeNodes.isEmpty()) {
                            item {
                                Text(
                                    text = "Workspace empty.\nTap + to add a file.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChatMinimalColors.TextMuted,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        items(editorState.treeNodes, key = { it.relativePath }) { node ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = !node.isDirectory) { onOpenFile(node.relativePath) }
                                    .padding(start = (8 + node.depth * 10).dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (node.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (node.isDirectory) palette.accent else ChatMinimalColors.TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = node.name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = ChatCodeMono, fontSize = 11.5.sp),
                                    color = if (node.relativePath == activeTab?.relativePath) Color.White else ChatMinimalColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!node.isDirectory) {
                                    IconButton(onClick = { deleteCandidatePath = node.relativePath }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete file", tint = ChatMinimalColors.TextMuted, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (editorState.showExplorer) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(ChatMinimalColors.Hairline),
                )
            }

            // Active Editor Pane
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(ChatMinimalColors.IdeCanvas),
            ) {
                if (activeTab == null) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, tint = palette.accent, modifier = Modifier.size(42.dp))
                            Text("VS Code Editor", style = MaterialTheme.typography.titleLarge, color = ChatMinimalColors.TextPrimary)
                            Text(
                                text = "Open a file from Explorer, create a new file, or ask the Coding Agent to inspect and edit this workspace.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ChatMinimalColors.TextMuted,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TextButton(onClick = { newFilePath = ""; showNewFileDialog = true }) {
                                    Text("+ New File", color = palette.accent)
                                }
                                TextButton(onClick = { onToggleAgentSheet(true) }) {
                                    Text("Ask Agent", color = ChatMinimalColors.TextPrimary)
                                }
                            }
                        }
                    }
                } else {
                    // Pending Agent Diff banner for this file
                    val matchingDiffPair = activeMessages.asReversed().firstNotNullOfOrNull { msg ->
                        val d = msg.fileDiffs.firstOrNull {
                            it.relativePath == activeTab.relativePath && it.resolution == DiffResolution.PENDING
                        }
                        if (d != null) msg to d else null
                    }
                    if (matchingDiffPair != null) {
                        val (msg, diff) = matchingDiffPair
                        Surface(
                            color = palette.primary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Agent edit pending",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onRejectDiff(msg, diff) }) { Text("Reject", color = Color(0xFFFF8A8A)) }
                                TextButton(onClick = { onAcceptDiff(msg, diff) }) { Text("Accept", color = palette.accent) }
                            }
                        }
                    }

                    // Line-number gutter + syntax-highlighted BasicTextField
                    IdeCodeEditorSurface(
                        tab = activeTab,
                        onUpdateDraft = onUpdateDraft,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )

                    // Quick symbol bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ChatMinimalColors.IdePanel)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("  " to "TAB", "{" to "{", "}" to "}", "(" to "(", ")" to ")", "=" to "=", ";" to ";", ":" to ":", "\"" to "\"").forEach { (ins, label) ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ChatMinimalColors.IdeCanvas,
                                border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable { onUpdateDraft(activeTab.draftContent + ins) },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFamily = ChatCodeMono), color = ChatMinimalColors.TextPrimary)
                                }
                            }
                        }
                        if (activeTab.isDirty) {
                            IconButton(onClick = onRevertFile) {
                                Icon(Icons.Rounded.Undo, contentDescription = "Revert unsaved changes", tint = Color(0xFFFFA657))
                            }
                        }
                    }

                    // VS Code Status Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.primary.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${activeTab.relativePath} · ${activeTab.language.label}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ChatCodeMono),
                            color = ChatMinimalColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${activeTab.draftContent.lines().size} lines · ${if (activeTab.isDirty) "Modified" else "Saved"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ChatCodeMono),
                            color = palette.accent,
                        )
                    }
                }
            }
        }

        // 3. Integrated Docked Bottom Terminal
        AnimatedVisibility(visible = editorState.showBottomTerminal) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 360.dp),
            ) {
                HorizontalDivider(color = palette.accent.copy(alpha = 0.5f))
                ChatTerminalScreen(
                    sessions = terminalSessions,
                    activeSessionId = activeTerminalSessionId,
                    runtimeTools = runtimeTools,
                    safeAllowlist = safeAllowlist,
                    workspaceName = workspaceName,
                    pcBridgeConnected = pcBridgeConnected,
                    onSelectSession = onSelectTerminalSession,
                    onNewSession = onNewTerminalSession,
                    onCloseSession = onCloseTerminalSession,
                    onChangeTarget = onChangeTerminalTarget,
                    onRunCommand = onRunTerminalCommand,
                    onStopCommand = onStopTerminalCommand,
                    onClearSession = onClearTerminalSession,
                    onRemoveSafeCommand = onRemoveSafeCommand,
                    onRefreshRuntimeProbe = onRefreshRuntimeProbe,
                    onSendOutputToChat = onSendOutputToChat,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("New Workspace File") },
            text = {
                OutlinedTextField(
                    value = newFilePath,
                    onValueChange = { newFilePath = it },
                    label = { Text("Relative path (e.g. src/Main.kt)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ide_new_file_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateFile(newFilePath, "")
                        showNewFileDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            },
        )
    }

    deleteCandidatePath?.let { path ->
        AlertDialog(
            onDismissRequest = { deleteCandidatePath = null },
            title = { Text("Delete File?") },
            text = { Text("Delete \"$path\" from this workspace?") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteFile(path)
                    deleteCandidatePath = null
                }) { Text("Delete", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidatePath = null }) { Text("Cancel") }
            },
        )
    }

    if (editorState.showCodingAgentSheet) {
        CodingAgentSheet(
            workspaceName = workspaceName,
            activeFilePath = activeTab?.relativePath,
            activeMessages = activeMessages,
            activeMode = activeMode,
            isStreaming = isStreaming,
            onSelectMode = onSelectMode,
            onSendPrompt = onSendAgentPrompt,
            onStop = onStopAgent,
            onApprovePlan = onApprovePlan,
            onRejectPlan = onRejectPlan,
            onAcceptDiff = onAcceptDiff,
            onRejectDiff = onRejectDiff,
            onUndoDiff = onUndoDiff,
            onDismiss = { onToggleAgentSheet(false) },
        )
    }
}

@Composable
private fun IdeCodeEditorSurface(
    tab: OpenCodeTab,
    onUpdateDraft: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val lineCount = remember(tab.draftContent) { maxOf(1, tab.draftContent.count { it == '\n' } + 1) }
    val gutterText = remember(lineCount) { (1..lineCount).joinToString("\n") }
    val syntaxTransform = remember(tab.language) {
        VisualTransformation { text ->
            TransformedText(
                CodeSyntaxHighlighter.highlight(text.text, tab.language),
                OffsetMapping.Identity,
            )
        }
    }
    val codeStyle = TextStyle(
        fontFamily = ChatCodeMono,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        color = Color(0xFFD4D4D4),
    )

    Row(
        modifier = modifier
            .verticalScroll(vScroll)
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = gutterText,
            style = codeStyle.copy(color = ChatMinimalColors.IdeGutter),
            modifier = Modifier
                .widthIn(min = 38.dp)
                .padding(start = 8.dp, end = 8.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(hScroll)
                .padding(end = 16.dp),
        ) {
            BasicTextField(
                value = tab.draftContent,
                onValueChange = onUpdateDraft,
                textStyle = codeStyle,
                minLines = 18,
                cursorBrush = SolidColor(LocalOrbPalette.current.accent),
                visualTransformation = syntaxTransform,
                modifier = Modifier
                    .widthIn(min = 360.dp)
                    .fillMaxWidth()
                    .testTag("ide_code_text_field"),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CodingAgentSheet(
    workspaceName: String,
    activeFilePath: String?,
    activeMessages: List<ChatMessage>,
    activeMode: ChatMode,
    isStreaming: Boolean,
    onSelectMode: (ChatMode) -> Unit,
    onSendPrompt: (String) -> Unit,
    onStop: () -> Unit,
    onApprovePlan: (ChatMessage, AgentPlanProposal) -> Unit,
    onRejectPlan: (ChatMessage, AgentPlanProposal) -> Unit,
    onAcceptDiff: (ChatMessage, PendingFileDiff) -> Unit,
    onRejectDiff: (ChatMessage, PendingFileDiff) -> Unit,
    onUndoDiff: (ChatMessage, PendingFileDiff) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var promptDraft by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ChatMinimalColors.Drawer,
        contentColor = ChatMinimalColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Coding Agent · $workspaceName", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = activeFilePath?.let { "Focused file: $it" } ?: "Tools: read/write/search files & run terminal",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMinimalColors.TextMuted,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(ChatMode.PLAN, ChatMode.AGENT).forEach { m ->
                        FilterChip(
                            selected = activeMode == m,
                            onClick = { onSelectMode(m) },
                            label = { Text(m.label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(
                    listOf(
                        "List files and summarize workspace",
                        "Review active file for bugs",
                        "Write unit tests and run them",
                    ),
                ) { quick ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ChatMinimalColors.PillSurface,
                        border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onSendPrompt(quick) },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(quick, style = MaterialTheme.typography.labelMedium, color = ChatMinimalColors.TextSecondary)
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(min = 120.dp, max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(activeMessages.takeLast(8), key = { it.id }) { msg ->
                    MinimalChatMessageItem(
                        message = msg,
                        onRetry = {},
                        onApprovePlan = { onApprovePlan(msg, it) },
                        onRejectPlan = { onRejectPlan(msg, it) },
                        onAcceptDiff = { onAcceptDiff(msg, it) },
                        onRejectDiff = { onRejectDiff(msg, it) },
                        onUndoDiff = { onUndoDiff(msg, it) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    placeholder = { Text("Ask Coding Agent to edit or run commands…") },
                    maxLines = 3,
                    modifier = Modifier.weight(1f).testTag("ide_agent_prompt_input"),
                )
                IconButton(
                    onClick = {
                        if (isStreaming) onStop()
                        else if (promptDraft.isNotBlank()) {
                            onSendPrompt(promptDraft)
                            promptDraft = ""
                        }
                    },
                    modifier = Modifier.testTag("ide_agent_send_btn"),
                ) {
                    Icon(
                        imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = if (isStreaming) "Stop agent" else "Run agent task",
                        tint = palette.accent,
                    )
                }
            }
        }
    }
}
