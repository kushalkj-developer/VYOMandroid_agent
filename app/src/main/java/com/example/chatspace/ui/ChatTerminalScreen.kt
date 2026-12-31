package com.example.chatspace.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.terminal.RuntimeToolStatus
import com.example.chatspace.terminal.TerminalLineKind
import com.example.chatspace.terminal.TerminalSession
import com.example.chatspace.terminal.TerminalTarget
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

@Composable
fun ChatTerminalScreen(
    sessions: List<TerminalSession>,
    activeSessionId: String,
    runtimeTools: List<RuntimeToolStatus>,
    safeAllowlist: Set<String>,
    workspaceName: String,
    pcBridgeConnected: Boolean,
    onSelectSession: (String) -> Unit,
    onNewSession: () -> Unit,
    onCloseSession: (String) -> Unit,
    onChangeTarget: (TerminalTarget) -> Unit,
    onRunCommand: (String) -> Unit,
    onStopCommand: () -> Unit,
    onClearSession: () -> Unit,
    onRemoveSafeCommand: (String) -> Unit,
    onRefreshRuntimeProbe: () -> Unit,
    onSendOutputToChat: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val context = LocalContext.current
    val active = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    val listState = rememberLazyListState()

    var commandDraft by remember { mutableStateOf("") }
    var ctrlActive by remember { mutableStateOf(false) }
    var historyCursor by remember(active?.id) { mutableIntStateOf(-1) }
    var showInfoDialog by remember { mutableStateOf(false) }

    val lineCount = active?.lines?.size ?: 0
    LaunchedEffect(lineCount) {
        if (lineCount > 0) {
            listState.animateScrollToItem(lineCount - 1)
        }
    }

    fun submitDraft() {
        val cmd = commandDraft.trim()
        if (cmd.isEmpty() || active?.isRunning == true) return
        onRunCommand(cmd)
        commandDraft = ""
        historyCursor = -1
        ctrlActive = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(Color(0xFF06090D)),
    ) {
        // Session tab bar + Target toggle + Runtime info
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardDark.copy(alpha = 0.92f))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(sessions, key = { it.id }) { session ->
                    val selected = session.id == active?.id
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) palette.primary.copy(alpha = 0.24f) else VoidBlack.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, if (selected) palette.accent.copy(alpha = 0.6f) else BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onSelectSession(session.id) }
                            .testTag("terminal_tab_${session.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = if (sessions.size > 1) 2.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = session.title,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                ),
                                color = if (selected) palette.accent else TextMuted,
                            )
                            if (sessions.size > 1) {
                                IconButton(
                                    onClick = { onCloseSession(session.id) },
                                    modifier = Modifier.testTag("terminal_close_${session.id}"),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Close session",
                                        tint = TextMuted,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    IconButton(
                        onClick = onNewSession,
                        modifier = Modifier.testTag("terminal_new_session_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "New terminal session", tint = palette.accent)
                    }
                }
            }
            IconButton(
                onClick = {
                    onRefreshRuntimeProbe()
                    showInfoDialog = true
                },
                modifier = Modifier.testTag("terminal_info_btn"),
            ) {
                Icon(Icons.Rounded.Info, contentDescription = "Runtime and licenses info", tint = TextMuted)
            }
        }

        // Target switcher + Utility bar (Copy / Paste / Clear)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0A0F16))
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TerminalTarget.entries.forEach { target ->
                val selected = active?.target == target
                FilterChip(
                    selected = selected,
                    onClick = { onChangeTarget(target) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (target == TerminalTarget.PHONE_WORKSPACE) {
                                Icons.Rounded.PhoneAndroid
                            } else {
                                Icons.Rounded.Computer
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(target.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.primary.copy(alpha = 0.24f),
                        selectedLabelColor = palette.accent,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("terminal_target_${target.name.lowercase()}"),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = {
                    val text = active?.lines.orEmpty().joinToString("\n") { it.text }
                    if (text.isNotEmpty()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("terminal_output", text))
                    }
                },
                modifier = Modifier.testTag("terminal_copy_btn"),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy scrollback", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val pasted = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (pasted.isNotEmpty()) {
                        commandDraft += pasted
                    }
                },
                modifier = Modifier.testTag("terminal_paste_btn"),
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste command", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = onClearSession,
                modifier = Modifier.testTag("terminal_clear_btn"),
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear screen", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }

        // Scrollback output buffer
        SelectionContainer(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("terminal_scrollback"),
            ) {
                if (active == null || active.lines.isEmpty()) {
                    item {
                        Text(
                            text = "VYOM Terminal · Workspace: $workspaceName\nTarget: ${active?.target?.label ?: "Phone"}" +
                                if (active?.target == TerminalTarget.VYOM_PC && !pcBridgeConnected) {
                                    " (Pair PC in Settings > VYOM Hub)"
                                } else "" +
                                "\nType a command below or tap (i) to inspect available binaries.",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            color = TextDim,
                        )
                    }
                }
                items(active?.lines.orEmpty(), key = { it.id }) { line ->
                    val fg = when (line.kind) {
                        TerminalLineKind.COMMAND -> palette.accent
                        TerminalLineKind.STDOUT -> Color(0xFFE6EDF3)
                        TerminalLineKind.STDERR -> Color(0xFFFF8A8A)
                        TerminalLineKind.SYSTEM -> TextDim
                        TerminalLineKind.EXIT -> if (line.text.contains("code 0")) Color(0xFF7EE787) else Color(0xFFFFA657)
                    }
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        ),
                        color = fg,
                    )
                }
            }
        }

        // Antigravity-style Quick Command Chips + Send output to Chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0A0F16))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("help", "ls -la", "pwd", "tools", "git status", "node -v", "python3 --version").forEach { quick ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = VoidBlack.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { onRunCommand(quick) },
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(quick, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = TextBody)
                    }
                }
            }
            if (!active?.lastOutputSnippet.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primary.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable {
                            onSendOutputToChat("Explain this terminal output:\n```\n${active?.lastOutputSnippet.orEmpty()}\n```")
                        }
                        .testTag("terminal_send_to_chat_btn"),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text("Ask AI", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
                    }
                }
            }
        }

        // Termux-style Extra Key Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardDark.copy(alpha = 0.96f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ExtraKeyButton("ESC", false) {
                commandDraft = ""
                ctrlActive = false
            }
            ExtraKeyButton("TAB", false) {
                commandDraft += "  "
            }
            ExtraKeyButton("CTRL", ctrlActive) {
                ctrlActive = !ctrlActive
            }
            ExtraKeyButton("↑", false) {
                val hist = active?.commandHistory.orEmpty()
                if (hist.isNotEmpty()) {
                    val next = (historyCursor + 1).coerceAtMost(hist.lastIndex)
                    historyCursor = next
                    commandDraft = hist[hist.lastIndex - next]
                }
            }
            ExtraKeyButton("↓", false) {
                val hist = active?.commandHistory.orEmpty()
                if (historyCursor <= 0) {
                    historyCursor = -1
                    commandDraft = ""
                } else {
                    historyCursor--
                    commandDraft = hist[hist.lastIndex - historyCursor]
                }
            }
            ExtraKeyButton("C", false) {
                if (ctrlActive) {
                    onStopCommand()
                    ctrlActive = false
                } else {
                    commandDraft += "c"
                }
            }
            ExtraKeyButton("L", false) {
                if (ctrlActive) {
                    onClearSession()
                    ctrlActive = false
                } else {
                    commandDraft += "l"
                }
            }
            listOf("/", "-", "|", "~", ".", "*").forEach { sym ->
                ExtraKeyButton(sym, false) {
                    commandDraft += sym
                    ctrlActive = false
                }
            }
        }

        // Command Input Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardDark)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (active?.target == TerminalTarget.VYOM_PC) {
                    "pc$"
                } else {
                    val sub = active?.cwdRelative?.takeIf { it != "." }?.let { "/$it" }.orEmpty()
                    "ws$sub $"
                },
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                color = palette.accent,
            )
            OutlinedTextField(
                value = commandDraft,
                onValueChange = { commandDraft = it },
                placeholder = {
                    Text(
                        text = if (active?.target == TerminalTarget.VYOM_PC) "Run command on VYOM PC…" else "Enter shell command…",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = TextDim,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitDraft() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent.copy(alpha = 0.6f),
                    unfocusedBorderColor = BorderSubtle,
                    focusedContainerColor = VoidBlack,
                    unfocusedContainerColor = VoidBlack,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input"),
            )
            if (active?.isRunning == true) {
                IconButton(
                    onClick = onStopCommand,
                    modifier = Modifier.testTag("terminal_stop_btn"),
                ) {
                    Surface(shape = CircleShape, color = Color(0xFFFF5252), modifier = Modifier.size(36.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop command", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            } else {
                val canRun = commandDraft.isNotBlank()
                IconButton(
                    onClick = { submitDraft() },
                    enabled = canRun,
                    modifier = Modifier.testTag("terminal_run_btn"),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (canRun) palette.primary else BorderSubtle,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Run command",
                                tint = if (canRun) VoidBlack else TextDim,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("Runtime & Safety Info") },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Text(
                            text = "Phone Shell Binaries (probed live):",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent,
                        )
                    }
                    items(runtimeTools) { tool ->
                        Text(
                            text = if (tool.available) "✓ ${tool.name} (${tool.path})" else "✗ ${tool.name} (not installed on stock Android)",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                            color = if (tool.available) Color(0xFF7EE787) else TextMuted,
                        )
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Android targetSdk = 37 & Licenses:",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent,
                        )
                        Text(
                            text = "Android 10+ W^X blocks execve() on binaries downloaded into writable app storage, and Google Play prohibits Dynamic Code Loading of external native runtimes. " +
                                "Use VYOM PC target above for full git, node, and python execution.\n" +
                                "• termux-app: GPLv3\n• terminal-view / terminal-emulator: Apache 2.0\n• PRoot: GPLv2+ (copyleft)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                    }
                    if (safeAllowlist.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Always-allowed safe commands:",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accent,
                            )
                        }
                        items(safeAllowlist.toList()) { cmd ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = cmd,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = Color.White,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { onRemoveSafeCommand(cmd) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Revoke command", tint = Color(0xFFFF6B6B))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun ExtraKeyButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) palette.primary.copy(alpha = 0.35f) else VoidBlack.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, if (active) palette.accent else BorderSubtle),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (active) palette.accent else TextBody,
            )
        }
    }
}
