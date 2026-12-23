package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hub.PendingPcConfirmation
import com.example.hub.VyomCommandExecution
import com.example.hub.VyomCommandPhase
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomHubUiState
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VyomControlTab(
    state: VyomHubUiState,
    onSendPcCommand: (action: String, params: JSONObject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    var appNameDraft by rememberSaveable { mutableStateOf("") }
    var urlDraft by rememberSaveable { mutableStateOf("") }
    var folderDraft by rememberSaveable { mutableStateOf("") }
    var searchDraft by rememberSaveable { mutableStateOf("") }
    var typeDraft by rememberSaveable { mutableStateOf("") }
    var textPayloadDraft by rememberSaveable { mutableStateOf("") }
    var pendingConfirm by remember { mutableStateOf<PendingPcConfirmation?>(null) }

    val requestPcCommand: (String, JSONObject) -> Unit = { action, params ->
        val confirmation = VyomCommandRegistry.buildConfirmation(action, params)
        if (confirmation != null) {
            pendingConfirm = confirmation
        } else {
            onSendPcCommand(action, params)
        }
    }

    pendingConfirm?.let { confirm ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            containerColor = CardDark,
            titleContentColor = TextBody,
            textContentColor = TextMuted,
            title = { Text(confirm.title) },
            text = { Text(confirm.message) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirm = null
                        onSendPcCommand(confirm.action, confirm.params)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (confirm.isDestructive) DestructiveRed else palette.primary,
                        contentColor = if (confirm.isDestructive) TextBody else VoidBlack,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_confirm_dialog_confirm"),
                ) {
                    Text(confirm.confirmLabel)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingConfirm = null },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_confirm_dialog_cancel"),
                ) {
                    Text("Cancel", color = TextMuted)
                }
            },
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .padding(horizontal = 16.dp)
            .testTag("control_lazy_list"),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.vyom_hub_control_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextBody,
                )
                Text(
                    text = if (state.deviceStatus.pcOnline) {
                        "PC VYOM is online · ${VyomCommandRegistry.PC_ACTIONS.size} PC & ${VyomCommandRegistry.MOBILE_ACTIONS.size} Mobile commands ready"
                    } else {
                        "PC VYOM is offline (commands will report 503)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.deviceStatus.pcOnline) SuccessGreen else TextMuted,
                )
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudSectionLabel("Quick PC Actions")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PcQuickActionChip("System Status", Icons.Rounded.Computer, "pc_cmd_system_status") {
                            requestPcCommand("system_status", JSONObject())
                        }
                        PcQuickActionChip("Screenshot", Icons.Rounded.Screenshot, "pc_cmd_screenshot") {
                            requestPcCommand("screenshot", JSONObject())
                        }
                        PcQuickActionChip("Running Apps", Icons.Rounded.Apps, "pc_cmd_list_running_apps") {
                            requestPcCommand("list_running_apps", JSONObject())
                        }
                        PcQuickActionChip("Play / Pause", Icons.Rounded.PlayArrow, "pc_cmd_play_pause") {
                            requestPcCommand("media_control", JSONObject().put("command", "play_pause"))
                        }
                        PcQuickActionChip("Prev", Icons.Rounded.SkipPrevious, "pc_cmd_prev") {
                            requestPcCommand("media_control", JSONObject().put("command", "prev"))
                        }
                        PcQuickActionChip("Next", Icons.Rounded.SkipNext, "pc_cmd_next") {
                            requestPcCommand("media_control", JSONObject().put("command", "next"))
                        }
                        PcQuickActionChip("Vol +", Icons.AutoMirrored.Rounded.VolumeUp, "pc_cmd_vol_up") {
                            requestPcCommand("media_control", JSONObject().put("command", "volume_up"))
                        }
                        PcQuickActionChip("Vol -", Icons.AutoMirrored.Rounded.VolumeDown, "pc_cmd_vol_down") {
                            requestPcCommand("media_control", JSONObject().put("command", "volume_down"))
                        }
                        PcQuickActionChip("Mute", Icons.AutoMirrored.Rounded.VolumeOff, "pc_cmd_mute") {
                            requestPcCommand("media_control", JSONObject().put("command", "mute"))
                        }
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudSectionLabel("Apps, Folders & URLs on PC")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = appNameDraft,
                            onValueChange = { appNameDraft = it },
                            label = { Text("App name (e.g. Spotify)") },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val name = appNameDraft.trim()
                                if (name.isNotEmpty()) {
                                    requestPcCommand("open_app", JSONObject().put("name", name))
                                    appNameDraft = ""
                                }
                            },
                            enabled = appNameDraft.isNotBlank() && state.hasSecret,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("pc_cmd_open_app_btn"),
                        ) {
                            Icon(Icons.Rounded.DesktopWindows, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                        OutlinedButton(
                            onClick = {
                                val name = appNameDraft.trim()
                                if (name.isNotEmpty()) {
                                    requestPcCommand("close_app", JSONObject().put("name", name))
                                }
                            },
                            enabled = appNameDraft.isNotBlank() && state.hasSecret,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("pc_cmd_close_app_btn"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close app", tint = DestructiveRed, modifier = Modifier.size(18.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = folderDraft,
                            onValueChange = { folderDraft = it },
                            label = { Text("Folder (e.g. Downloads, Desktop)") },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val path = folderDraft.trim()
                                if (path.isNotEmpty()) {
                                    requestPcCommand("open_folder", JSONObject().put("path", path))
                                    folderDraft = ""
                                }
                            },
                            enabled = folderDraft.isNotBlank() && state.hasSecret,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("pc_cmd_open_folder_btn"),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            label = { Text("URL (https://...)") },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val url = urlDraft.trim()
                                if (url.isNotEmpty()) {
                                    requestPcCommand("open_url", JSONObject().put("url", url))
                                    urlDraft = ""
                                }
                            },
                            enabled = urlDraft.isNotBlank() && state.hasSecret,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudSectionLabel("Search & Keyboard on PC")
                    OutlinedTextField(
                        value = searchDraft,
                        onValueChange = { searchDraft = it },
                        label = { Text("Search files or the web on PC") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("pc_search_input"),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PcQuickActionChip("Search Files", Icons.Rounded.Search, "pc_cmd_search_files") {
                            val q = searchDraft.trim()
                            if (q.isNotEmpty()) requestPcCommand("search_files", JSONObject().put("query", q))
                        }
                        PcQuickActionChip("Search Web", Icons.Rounded.Language, "pc_cmd_search_web") {
                            val q = searchDraft.trim()
                            if (q.isNotEmpty()) requestPcCommand("search_web", JSONObject().put("query", q))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = typeDraft,
                            onValueChange = { typeDraft = it },
                            label = { Text("Type text into active PC window") },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            modifier = Modifier.weight(1f).testTag("pc_type_input"),
                        )
                        Button(
                            onClick = {
                                val t = typeDraft
                                if (t.isNotBlank()) {
                                    requestPcCommand("type_text", JSONObject().put("text", t))
                                    typeDraft = ""
                                }
                            },
                            enabled = typeDraft.isNotBlank() && state.hasSecret,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("pc_cmd_type_text"),
                        ) {
                            Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Type")
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PcQuickActionChip("Alt+Tab", Icons.Rounded.Keyboard, "pc_hotkey_alt_tab") {
                            requestPcCommand("hotkey", JSONObject().put("keys", "alt+tab"))
                        }
                        PcQuickActionChip("Copy", Icons.Rounded.ContentPaste, "pc_hotkey_copy") {
                            requestPcCommand("hotkey", JSONObject().put("keys", "ctrl+c"))
                        }
                        PcQuickActionChip("Paste", Icons.Rounded.ContentPaste, "pc_hotkey_paste") {
                            requestPcCommand("hotkey", JSONObject().put("keys", "ctrl+v"))
                        }
                        PcQuickActionChip("New Tab", Icons.Rounded.Link, "pc_hotkey_new_tab") {
                            requestPcCommand("hotkey", JSONObject().put("keys", "ctrl+t"))
                        }
                        PcQuickActionChip("Desktop", Icons.Rounded.DesktopWindows, "pc_hotkey_desktop") {
                            requestPcCommand("hotkey", JSONObject().put("keys", "win+d"))
                        }
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudSectionLabel("Speak, Notify, Clipboard & Ask PC VYOM")
                    OutlinedTextField(
                        value = textPayloadDraft,
                        onValueChange = { textPayloadDraft = it },
                        label = { Text("Text, notification body, or PC prompt") },
                        minLines = 2,
                        maxLines = 4,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PcQuickActionChip("Speak on PC", Icons.AutoMirrored.Rounded.VolumeUp, "pc_cmd_speak") {
                            val t = textPayloadDraft.trim()
                            if (t.isNotEmpty()) requestPcCommand("speak", JSONObject().put("text", t))
                        }
                        PcQuickActionChip("Notify PC", Icons.Rounded.NotificationsActive, "pc_cmd_notify") {
                            val t = textPayloadDraft.trim()
                            if (t.isNotEmpty()) {
                                requestPcCommand(
                                    "show_notification",
                                    JSONObject().put("title", "From Mobile VYOM").put("message", t),
                                )
                            }
                        }
                        PcQuickActionChip("Copy to PC", Icons.Rounded.ContentPaste, "pc_cmd_clipboard") {
                            val t = textPayloadDraft.trim()
                            if (t.isNotEmpty()) requestPcCommand("copy_clipboard", JSONObject().put("text", t))
                        }
                        PcQuickActionChip("Ask PC VYOM", Icons.Rounded.QuestionAnswer, "pc_cmd_ask") {
                            val t = textPayloadDraft.trim()
                            if (t.isNotEmpty()) requestPcCommand("ask_vyom", JSONObject().put("prompt", t))
                        }
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudSectionLabel("Power & Safety (Confirmation Required)")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PcQuickActionChip("Lock PC", Icons.Rounded.Lock, "pc_cmd_lock_pc", accentTint = palette.accent) {
                            requestPcCommand("lock_pc", JSONObject())
                        }
                        PcQuickActionChip("Sleep PC", Icons.Rounded.Bedtime, "pc_cmd_sleep", accentTint = DestructiveRed) {
                            requestPcCommand("sleep", JSONObject())
                        }
                        PcQuickActionChip("Shutdown PC", Icons.Rounded.PowerSettingsNew, "pc_cmd_shutdown", accentTint = DestructiveRed) {
                            requestPcCommand("shutdown", JSONObject())
                        }
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Smartphone, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        HudSectionLabel("PC → Mobile Commands Supported (${VyomCommandRegistry.MOBILE_ACTIONS.size})")
                    }
                    Text(
                        text = VyomCommandRegistry.MOBILE_ACTIONS.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }

        if (state.commandLog.isNotEmpty()) {
            item {
                HudSectionLabel("Two-Way Command Log")
            }
            items(state.commandLog, key = { it.id }) { cmd ->
                CommandExecutionCard(cmd)
            }
        }
    }
}

@Composable
fun CommandExecutionCard(cmd: VyomCommandExecution, modifier: Modifier = Modifier) {
    val palette = LocalOrbPalette.current
    val accent = when (cmd.phase) {
        VyomCommandPhase.RUNNING -> palette.accent
        VyomCommandPhase.SUCCESS -> SuccessGreen
        VyomCommandPhase.OFFLINE, VyomCommandPhase.TIMEOUT, VyomCommandPhase.UNAUTHORIZED, VyomCommandPhase.FAILED -> DestructiveRed
    }
    val dirLabel = if (cmd.direction == "outgoing") "MOBILE → PC" else "PC → MOBILE"
    Surface(
        color = CardDark.copy(alpha = 0.9f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (cmd.phase == VyomCommandPhase.RUNNING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accent,
                )
            } else {
                Icon(
                    imageVector = if (cmd.phase == VyomCommandPhase.SUCCESS) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dirLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                    Text(
                        text = cmd.action,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, letterSpacing = 0.6.sp),
                        color = TextBody,
                    )
                    cmd.statusCode?.let { code ->
                        Text(
                            text = "HTTP $code",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextDim,
                        )
                    }
                }
                if (cmd.resultSummary.isNotBlank()) {
                    Text(
                        text = cmd.resultSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PcQuickActionChip(
    label: String,
    icon: ImageVector,
    tag: String,
    accentTint: Color? = null,
    onClick: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val resolvedTint = accentTint ?: palette.accent
    val borderColor = if (accentTint == DestructiveRed) DestructiveRed.copy(alpha = 0.5f) else palette.borderSoft
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(MutedDark)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = resolvedTint, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
            color = TextBody,
        )
    }
}
