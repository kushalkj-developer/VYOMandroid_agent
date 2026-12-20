package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Switch
import com.example.R
import com.example.system.CompanionCommandType
import com.example.system.PcRemoteCommandType
import com.example.system.WeatherNavigationClient
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@Composable
fun DesktopHandoffSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val settings = state.settings
    val handoff = state.handoffState

    var noticeText by remember { mutableStateOf<String?>(null) }
    val copiedLabel = stringResource(R.string.handoff_copied_notice)
    val restoredLabel = stringResource(R.string.handoff_restored_notice)
    val restoreErrLabel = stringResource(R.string.handoff_restore_error)

    val networkStatusText = when {
        settings.manualOfflineMode -> stringResource(R.string.offline_status_forced)
        !state.isNetworkOnline -> stringResource(R.string.offline_status_no_network)
        else -> stringResource(R.string.offline_status_online)
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Offline Fallback Mode
        HudSectionLabel(stringResource(R.string.offline_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = if (state.isEffectivelyOffline) palette.primary else palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = networkStatusText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoFontFamily,
                                letterSpacing = 1.2.sp,
                            ),
                            color = if (state.isEffectivelyOffline) palette.primary else palette.accent,
                            modifier = Modifier.testTag("offline_status_badge"),
                        )
                    }
                }

                HudSettingToggleRow(
                    title = stringResource(R.string.offline_toggle_title),
                    subtitle = stringResource(R.string.offline_toggle_desc),
                    checked = settings.manualOfflineMode,
                    onCheckedChange = viewModel::setManualOfflineMode,
                    tag = "manual_offline_switch",
                )

                Text(
                    text = stringResource(R.string.offline_commands_hint),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = TextMuted,
                )
            }
        }

        // Embedded LAN Desktop HUD Handoff Server
        HudSectionLabel(stringResource(R.string.handoff_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.handoff_server_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )

                Button(
                    onClick = {
                        noticeText = null
                        if (handoff.running) viewModel.stopDesktopHandoff()
                        else viewModel.startDesktopHandoff()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (handoff.running) MutedDark else palette.primary,
                        contentColor = if (handoff.running) palette.accent else VoidBlack,
                    ),
                    border = if (handoff.running) BorderStroke(1.dp, palette.accentBorderSoft) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("handoff_server_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (handoff.running) Icons.Rounded.PowerSettingsNew else Icons.Rounded.DesktopWindows,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (handoff.running) R.string.handoff_stop_btn else R.string.handoff_start_btn,
                        ).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }

                if (!handoff.error.isNullOrBlank()) {
                    Text(
                        text = handoff.error.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = palette.primary,
                    )
                }

                if (handoff.running && handoff.url.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, palette.borderMed, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = handoff.url,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = palette.accent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("handoff_url_text"),
                        )
                        Text(
                            text = stringResource(R.string.handoff_clients_label, handoff.clientCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextDim,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (viewModel.copyTextToClipboard("Z.I.O Desktop Link", handoff.url)) {
                                    noticeText = copiedLabel
                                }
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, palette.accentBorderSoft),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("handoff_copy_link_button"),
                        ) {
                            Icon(imageVector = Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.handoff_copy_link_btn).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                maxLines = 1,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                WeatherNavigationClient.shareText(
                                    context,
                                    "Z.I.O Desktop HUD",
                                    handoff.url,
                                )
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("handoff_share_link_button"),
                        ) {
                            Icon(imageVector = Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.handoff_share_link_btn).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Local LAN Heavy Reasoning Relay & Live State Sync
        HudSectionLabel(stringResource(R.string.relay_section_title))
        HudGlassCard {
            val activeTimerCount = remember(state.activeTimers) {
                val now = System.currentTimeMillis()
                state.activeTimers.count { it.endsAtMillis > now }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.relay_toggle_title),
                    subtitle = stringResource(R.string.relay_toggle_desc),
                    checked = settings.heavyReasoningRelayEnabled,
                    onCheckedChange = viewModel::setHeavyReasoningRelayEnabled,
                    tag = "heavy_reasoning_relay_switch",
                )
                Text(
                    text = stringResource(R.string.relay_live_sync_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.relay_pending_label, handoff.pendingRelayCount),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = palette.accent,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.relay_timers_label, activeTimerCount),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = palette.accent,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Manual Snapshot Handoff
        HudSectionLabel(stringResource(R.string.handoff_snapshot_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.handoff_snapshot_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val json = viewModel.exportHandoffSnapshotJson()
                            if (viewModel.copyTextToClipboard("Z.I.O HUD State", json)) {
                                noticeText = copiedLabel
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("handoff_copy_json_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.handoff_copy_json_btn),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val raw = viewModel.readClipboardText()
                            noticeText = if (viewModel.importHandoffSnapshotJson(raw)) restoredLabel else restoreErrLabel
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("handoff_paste_json_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.handoff_paste_json_btn),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!noticeText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MutedDark)
                            .border(1.dp, palette.borderSoft, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = noticeText.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = palette.accent,
                        )
                    }
                }
            }
        }

        // Companion & XR Devices Bridge (ZioCompanionBridge)
        HudSectionLabel(stringResource(R.string.settings_companion_xr_title))
        HudGlassCard {
            val cb = state.companionBridgeState
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${cb.transportName} · ${if (cb.isConnected) "ONLINE" else "PAUSED"}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (cb.isConnected) palette.accent else TextMuted,
                        )
                        Text(
                            text = "Packets Synced: ${cb.packetCount} · Last Cmd: ${cb.lastInboundCommandLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    Switch(
                        checked = cb.loopbackEnabled,
                        onCheckedChange = viewModel::setCompanionLoopbackEnabled,
                        modifier = Modifier.testTag("companion_loopback_switch"),
                    )
                }

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { viewModel.simulateCompanionCommand(CompanionCommandType.TOGGLE_WHISPER) },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("companion_sim_whisper_btn"),
                    ) {
                        Text("TEST WHISPER SYNC", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { viewModel.simulateCompanionCommand(CompanionCommandType.TRIGGER_VOICE, "status report") },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("companion_sim_voice_btn"),
                    ) {
                        Text("TEST WATCH TRIGGER", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = {
                            noticeText = viewModel.dispatchPcRemoteCommand(PcRemoteCommandType.MEDIA_PLAY_PAUSE)
                        },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("pc_remote_play_pause_btn"),
                    ) {
                        Text("PC PLAY / PAUSE", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
