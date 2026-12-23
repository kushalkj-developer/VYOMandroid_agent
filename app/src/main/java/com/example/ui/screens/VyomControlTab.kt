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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hub.VyomCommandExecution
import com.example.hub.VyomCommandPhase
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
    var textPayloadDraft by rememberSaveable { mutableStateOf("") }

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
                        "PC VYOM is online and ready for commands"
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
                        PcQuickActionChip(
                            label = "System Status",
                            icon = Icons.Rounded.Computer,
                            onClick = { onSendPcCommand("system_status", JSONObject()) },
                            tag = "pc_cmd_system_status",
                        )
                        PcQuickActionChip(
                            label = "Play / Pause",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = {
                                onSendPcCommand("media_control", JSONObject().put("command", "play_pause"))
                            },
                            tag = "pc_cmd_play_pause",
                        )
                        PcQuickActionChip(
                            label = "Prev",
                            icon = Icons.Rounded.SkipPrevious,
                            onClick = {
                                onSendPcCommand("media_control", JSONObject().put("command", "prev"))
                            },
                            tag = "pc_cmd_prev",
                        )
                        PcQuickActionChip(
                            label = "Next",
                            icon = Icons.Rounded.SkipNext,
                            onClick = {
                                onSendPcCommand("media_control", JSONObject().put("command", "next"))
                            },
                            tag = "pc_cmd_next",
                        )
                        PcQuickActionChip(
                            label = "Vol +",
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            onClick = {
                                onSendPcCommand("media_control", JSONObject().put("command", "volume_up"))
                            },
                            tag = "pc_cmd_vol_up",
                        )
                        PcQuickActionChip(
                            label = "Vol -",
                            icon = Icons.Rounded.VolumeDown,
                            onClick = {
                                onSendPcCommand("media_control", JSONObject().put("command", "volume_down"))
                            },
                            tag = "pc_cmd_vol_down",
                        )
                        PcQuickActionChip(
                            label = "Mute",
                            icon = Icons.Rounded.VolumeOff,
                            onClick = {
                                onSendPcCommand("media_control", JSONObject().put("command", "mute"))
                            },
                            tag = "pc_cmd_mute",
                        )
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudSectionLabel("Launch App or URL on PC")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                    onSendPcCommand("open_app", JSONObject().put("name", name))
                                    appNameDraft = ""
                                }
                            },
                            enabled = appNameDraft.isNotBlank() && state.hasSecret,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.DesktopWindows, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open")
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                    onSendPcCommand("open_url", JSONObject().put("url", url))
                                    urlDraft = ""
                                }
                            },
                            enabled = urlDraft.isNotBlank() && state.hasSecret,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open")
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
                        PcQuickActionChip(
                            label = "Speak on PC",
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            onClick = {
                                val t = textPayloadDraft.trim()
                                if (t.isNotEmpty()) onSendPcCommand("speak", JSONObject().put("text", t))
                            },
                            tag = "pc_cmd_speak",
                        )
                        PcQuickActionChip(
                            label = "Notify PC",
                            icon = Icons.Rounded.NotificationsActive,
                            onClick = {
                                val t = textPayloadDraft.trim()
                                if (t.isNotEmpty()) {
                                    onSendPcCommand(
                                        "show_notification",
                                        JSONObject().put("title", "From Mobile VYOM").put("message", t),
                                    )
                                }
                            },
                            tag = "pc_cmd_notify",
                        )
                        PcQuickActionChip(
                            label = "Copy to PC",
                            icon = Icons.Rounded.ContentPaste,
                            onClick = {
                                val t = textPayloadDraft.trim()
                                if (t.isNotEmpty()) onSendPcCommand("copy_clipboard", JSONObject().put("text", t))
                            },
                            tag = "pc_cmd_clipboard",
                        )
                        PcQuickActionChip(
                            label = "Ask PC VYOM",
                            icon = Icons.Rounded.QuestionAnswer,
                            onClick = {
                                val t = textPayloadDraft.trim()
                                if (t.isNotEmpty()) onSendPcCommand("ask_vyom", JSONObject().put("prompt", t))
                            },
                            tag = "pc_cmd_ask",
                        )
                    }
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
    onClick: () -> Unit,
    tag: String,
) {
    val palette = LocalOrbPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(MutedDark)
            .border(1.dp, palette.borderSoft, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
            color = TextBody,
        )
    }
}
