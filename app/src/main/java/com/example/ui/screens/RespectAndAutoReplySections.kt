package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.system.AutoReplyApp
import com.example.system.AutoReplyMode
import com.example.system.EarbudReadoutMode
import com.example.system.ReplySource
import com.example.system.RespectEtiquetteEngine
import com.example.system.RespectLevel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RespectEtiquetteSettingsCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val etiquette = state.settings.etiquette
    var customTitleDraft by remember(etiquette.honorific) { mutableStateOf(etiquette.honorific) }

    HudSectionLabel("Respect & Etiquette")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Synced across Gemini prompts, offline replies, earbuds & auto-replies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }

            // Live preview banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.container.copy(alpha = 0.65f))
                    .border(1.dp, palette.accentBorderSoft, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("etiquette_preview_banner"),
            ) {
                Text(
                    text = "\"${RespectEtiquetteEngine.timeGreeting(etiquette)}. ${RespectEtiquetteEngine.acknowledgment(etiquette)}\"",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = palette.accent,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "USER TITLE / HONORIFIC",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RespectEtiquetteEngine.PRESET_HONORIFICS.forEach { title ->
                        HudSelectChip(
                            label = title,
                            selected = etiquette.honorific.equals(title, ignoreCase = true),
                            onClick = { viewModel.setEtiquetteHonorific(title) },
                            tag = "etiquette_title_${title.lowercase(Locale.US).replace("'", "")}",
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customTitleDraft,
                        onValueChange = { customTitleDraft = it },
                        label = { Text("Custom title") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("etiquette_custom_title_input"),
                    )
                    Button(
                        onClick = { viewModel.setEtiquetteHonorific(customTitleDraft) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("etiquette_custom_title_save"),
                    ) {
                        Text(
                            text = "SET",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "RESPECT LEVEL",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                RespectLevel.entries.forEach { level ->
                    val selected = etiquette.respectLevel == level
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else BorderSubtle,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { viewModel.setEtiquetteRespectLevel(level) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("etiquette_level_${level.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = level.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) palette.accent else TextBody,
                            )
                            Text(
                                text = level.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            HudSettingToggleRow(
                title = "Time-Aware Respectful Greetings",
                subtitle = "Greet politely based on time of day (e.g. \"Good morning, ${etiquette.honorific}\")",
                checked = etiquette.timeAwareGreetings,
                onCheckedChange = viewModel::setEtiquetteTimeAwareGreetings,
                tag = "etiquette_time_greetings_switch",
            )
            HudSettingToggleRow(
                title = "Never Use Rude Phrasing or Slang",
                subtitle = "Keep replies courteous, respectful, and free of dismissive wording",
                checked = etiquette.neverRudeOrSlang,
                onCheckedChange = viewModel::setEtiquetteNeverRudeOrSlang,
                tag = "etiquette_no_slang_switch",
            )
            HudSettingToggleRow(
                title = "Respectful Task Sign-Offs",
                subtitle = "Close completed actions politely (e.g. \"Done, ${etiquette.honorific}. Anything else?\")",
                checked = etiquette.respectfulSignOffs,
                onCheckedChange = viewModel::setEtiquetteRespectfulSignOffs,
                tag = "etiquette_signoffs_switch",
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartAutoReplySettingsSection(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val cfg = state.settings.autoReply
    var templateDraft by remember(cfg.customTemplate) { mutableStateOf(cfg.customTemplate) }
    var excludedDraft by remember { mutableStateOf("") }

    HudSectionLabel("Smart Silent Auto-Reply")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Reply,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Relationship-aware replies sent via Notification RemoteInput (never duplicates Earbud replies).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AutoReplyMode.entries.forEach { mode ->
                    HudSelectChip(
                        label = mode.label,
                        selected = cfg.mode == mode,
                        onClick = { viewModel.setAutoReplyMode(mode) },
                        tag = "auto_reply_mode_${mode.name.lowercase(Locale.US)}",
                    )
                }
            }

            OutlinedTextField(
                value = templateDraft,
                onValueChange = { templateDraft = it },
                label = { Text("Smart Template ({user}, {context})") },
                minLines = 2,
                colors = hudTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("auto_reply_template_input"),
            )
            Button(
                onClick = { viewModel.setAutoReplyTemplate(templateDraft) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier.heightIn(min = 48.dp).testTag("auto_reply_template_save"),
            ) {
                Text(
                    text = "SAVE TEMPLATE",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                )
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            HudSettingToggleRow(
                title = "Only Reply When Busy Mode Is ON",
                subtitle = "Safety guard so Z.I.O only replies automatically when Focus / Busy Mode is active",
                checked = cfg.onlyWhenBusyMode,
                onCheckedChange = viewModel::setAutoReplyOnlyWhenBusyMode,
                tag = "auto_reply_only_busy_switch",
            )
            HudSettingToggleRow(
                title = "Ignore Group Chats",
                subtitle = "Skip group conversations to avoid spamming multiple people",
                checked = cfg.ignoreGroupChats,
                onCheckedChange = viewModel::setAutoReplyIgnoreGroupChats,
                tag = "auto_reply_ignore_groups_switch",
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PER-SENDER COOLDOWN",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(5, 15, 30, 60).forEach { mins ->
                        HudSelectChip(
                            label = "$mins min",
                            selected = cfg.cooldownMinutes == mins,
                            onClick = { viewModel.setAutoReplyCooldownMinutes(mins) },
                            tag = "auto_reply_cooldown_$mins",
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ALLOWED APPS",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AutoReplyApp.entries.forEach { app ->
                        HudSelectChip(
                            label = app.label,
                            selected = app in cfg.allowedApps,
                            onClick = { viewModel.toggleAutoReplyApp(app) },
                            tag = "auto_reply_app_${app.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "EXCLUDED CONTACTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = excludedDraft,
                        onValueChange = { excludedDraft = it },
                        placeholder = { Text("Contact name to skip") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("auto_reply_excluded_input"),
                    )
                    Button(
                        onClick = {
                            if (viewModel.addExcludedAutoReplyContact(excludedDraft)) excludedDraft = ""
                        },
                        enabled = excludedDraft.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("auto_reply_excluded_add"),
                    ) {
                        Text(
                            text = "ADD",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.1.sp),
                        )
                    }
                }
                if (cfg.excludedContacts.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        cfg.excludedContacts.forEach { name ->
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MutedDark)
                                    .border(1.dp, BorderSubtle, CircleShape)
                                    .padding(start = 12.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextBody,
                                )
                                IconButton(
                                    onClick = { viewModel.removeExcludedAutoReplyContact(name) },
                                    modifier = Modifier.testTag("auto_reply_excluded_remove_${name.lowercase(Locale.US)}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove $name",
                                        tint = TextMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EarbudReadoutSettingsSection(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val cfg = state.settings.earbudReadout
    val headset = state.headsetState

    HudSectionLabel("Earbud Hands-Free Message Readout")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (headset.connected) palette.container.copy(alpha = 0.7f) else MutedDark)
                    .border(
                        1.dp,
                        if (headset.connected) palette.accent else BorderSubtle,
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("earbud_connection_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (headset.connected) Icons.Rounded.Headset else Icons.Rounded.HeadsetOff,
                    contentDescription = null,
                    tint = if (headset.connected) palette.accent else TextMuted,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (headset.connected) "HEADSET CONNECTED" else "NO HEADSET DETECTED",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        color = if (headset.connected) palette.accent else TextDim,
                    )
                    Text(
                        text = if (headset.connected) "${headset.deviceName} (${headset.deviceType})" else "Connect Bluetooth, BLE, USB, or wired earbuds",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }

            HudSettingToggleRow(
                title = "Read Incoming Messages on Earbuds & Ask to Reply",
                subtitle = "Ducks media audio, reads messages politely, and listens 8s for your reply",
                checked = cfg.enabled,
                onCheckedChange = viewModel::setEarbudReadoutEnabled,
                tag = "earbud_readout_switch",
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "BEHAVIOR WHEN EARBUDS CONNECTED",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                EarbudReadoutMode.entries.forEach { mode ->
                    val selected = cfg.mode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else BorderSubtle,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { viewModel.setEarbudReadoutMode(mode) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("earbud_mode_${mode.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) palette.accent else TextBody,
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            }

            HudSettingToggleRow(
                title = "Confirm Spoken Reply Before Sending",
                subtitle = "Briefly read back your spoken reply before dispatching it via RemoteInput",
                checked = cfg.confirmBeforeSend,
                onCheckedChange = viewModel::setEarbudConfirmBeforeSend,
                tag = "earbud_confirm_switch",
            )
            HudSettingToggleRow(
                title = "Allow Soft Earbud Readout in Whisper Mode",
                subtitle = "Keep gentle earbud announcements enabled even during quiet Whisper stealth mode",
                checked = cfg.allowInWhisperMode,
                onCheckedChange = viewModel::setEarbudAllowInWhisperMode,
                tag = "earbud_whisper_switch",
            )
        }
    }
}

@Composable
fun ReplyHistorySection(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }

    HudSectionLabel("Reply History")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "${state.replyHistory.size} sent ${if (state.replyHistory.size == 1) "reply" else "replies"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                OutlinedButton(
                    onClick = viewModel::clearReplyHistory,
                    enabled = state.replyHistory.isNotEmpty(),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("reply_history_clear_button"),
                ) {
                    Text(
                        text = "CLEAR",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    )
                }
            }

            if (state.replyHistory.isEmpty()) {
                Text(
                    text = "No automatic or earbud replies sent yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            } else {
                state.replyHistory.take(10).forEach { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                            .testTag("reply_history_item"),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${entry.sender} · ${entry.appLabel}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (entry.source == ReplySource.EARBUD_VOICE_REPLY) palette.container else VoidBlack)
                                    .border(1.dp, palette.borderSoft, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "${entry.source.label} · ${timeFmt.format(Date(entry.timestampMillis))}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = palette.accent,
                                )
                            }
                        }
                        if (entry.incomingPreview.isNotBlank()) {
                            Text(
                                text = "In: ${entry.incomingPreview}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Sent: ${entry.replyText}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = TextBody,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
