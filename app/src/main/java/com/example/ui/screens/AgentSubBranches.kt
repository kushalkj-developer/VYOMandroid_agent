package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.AgentDiagnosticsCard
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.accessibility.ScrollDistance
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

/**
 * Dedicated sub-branch for Universal Vision Agent & Screen Automation controls.
 */
@Composable
fun AgentVisionSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)
    val palette = LocalOrbPalette.current
    val s = state.settings
    val screenContext = LocalContext.current
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            initialOffsetY = { 30 },
        ) + fadeIn(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HudSectionLabel(stringResource(R.string.branch_agent_vision_title))

            // Accessibility Engine & Service Status
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val serviceOn = state.accessibilityServiceEnabled
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(
                                width = 1.dp,
                                color = if (serviceOn) palette.borderSoft else palette.accentBorderSoft,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(12.dp)
                            .testTag("accessibility_service_status_card"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccessibilityNew,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.screen_ctrl_perm_title),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextBody,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (serviceOn) palette.primary.copy(alpha = 0.2f)
                                        else palette.container,
                                    )
                                    .border(
                                        1.dp,
                                        if (serviceOn) palette.primary else palette.accentBorderSoft,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("accessibility_service_status_badge"),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (serviceOn) R.string.screen_ctrl_status_active
                                        else R.string.screen_ctrl_status_disabled,
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 1.0.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = if (serviceOn) palette.accent else palette.primary,
                                )
                            }
                        }

                        Text(
                            text = stringResource(
                                if (serviceOn) R.string.screen_ctrl_perm_desc_on
                                else R.string.screen_ctrl_perm_desc_off,
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = TextMuted,
                        )

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                screenContext.startActivity(intent)
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, palette.accentBorderSoft),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("accessibility_open_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp).size(16.dp),
                                tint = palette.accent,
                            )
                            Text(
                                text = stringResource(R.string.screen_ctrl_open_settings_btn).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 11.sp,
                                    letterSpacing = 1.2.sp,
                                ),
                            )
                        }
                    }

                    HudSettingToggleRow(
                        title = stringResource(R.string.screen_ctrl_master_title),
                        subtitle = stringResource(R.string.screen_ctrl_master_desc),
                        checked = s.screenControlEnabled,
                        onCheckedChange = viewModel::setScreenControlEnabled,
                        tag = "screen_control_master_switch",
                    )

                    HudSettingToggleRow(
                        title = stringResource(R.string.screen_ctrl_confirm_send_title),
                        subtitle = stringResource(R.string.screen_ctrl_confirm_send_desc),
                        checked = s.confirmBeforeSending,
                        onCheckedChange = viewModel::setConfirmBeforeSending,
                        tag = "screen_confirm_send_switch",
                    )

                    HudSettingToggleRow(
                        title = stringResource(R.string.screen_ctrl_highlight_title),
                        subtitle = stringResource(R.string.screen_ctrl_highlight_desc),
                        checked = s.showTapHighlight,
                        onCheckedChange = viewModel::setShowTapHighlight,
                        tag = "screen_tap_highlight_switch",
                    )

                    HudSettingToggleRow(
                        title = stringResource(R.string.screen_ctrl_autohide_badges_title),
                        subtitle = stringResource(R.string.screen_ctrl_autohide_badges_desc),
                        checked = s.autoHideNumberBadges,
                        onCheckedChange = viewModel::setAutoHideNumberBadges,
                        tag = "screen_autohide_badges_switch",
                    )

                    HudSettingToggleRow(
                        title = stringResource(R.string.agent_cursor_auto_show_title),
                        subtitle = stringResource(R.string.agent_cursor_auto_show_desc),
                        checked = s.agentCursorAutoShow,
                        onCheckedChange = viewModel::setAgentCursorAutoShow,
                        tag = "agent_cursor_auto_show_switch",
                    )

                    HudSettingToggleRow(
                        title = stringResource(R.string.agent_cursor_visual_launch_title),
                        subtitle = stringResource(R.string.agent_cursor_visual_launch_desc),
                        checked = s.agentCursorVisualAppLaunch,
                        onCheckedChange = viewModel::setAgentCursorVisualAppLaunch,
                        tag = "agent_cursor_visual_launch_switch",
                    )

                    HudSettingToggleRow(
                        title = stringResource(R.string.agent_cursor_manual_hud_title),
                        subtitle = stringResource(R.string.agent_cursor_manual_hud_desc),
                        checked = s.agentCursorManualEnabled,
                        onCheckedChange = { enabled ->
                            if (!viewModel.setAgentCursorManualEnabled(enabled) && enabled) {
                                screenContext.startActivity(viewModel.buildAccessibilitySettingsIntent())
                            }
                        },
                        tag = "agent_cursor_manual_hud_switch",
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.agent_cursor_sensitivity_label),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = TextBody,
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", s.agentCursorTrackpadSensitivity),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent,
                            )
                        }
                        Slider(
                            value = s.agentCursorTrackpadSensitivity,
                            onValueChange = viewModel::setAgentCursorTrackpadSensitivity,
                            valueRange = 0.8f..3.0f,
                            steps = 10,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.primary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_cursor_sensitivity_slider"),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.screen_ctrl_scroll_speed_label),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = TextBody,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HudSelectChip(
                                label = ScrollDistance.SHORT.label.uppercase(Locale.US),
                                selected = s.scrollSpeedDistance == ScrollDistance.SHORT,
                                onClick = { viewModel.setScrollSpeedDistance(ScrollDistance.SHORT) },
                                tag = "scroll_distance_short_chip",
                                modifier = Modifier.weight(1f),
                            )
                            HudSelectChip(
                                label = ScrollDistance.NORMAL.label.uppercase(Locale.US),
                                selected = s.scrollSpeedDistance == ScrollDistance.NORMAL,
                                onClick = { viewModel.setScrollSpeedDistance(ScrollDistance.NORMAL) },
                                tag = "scroll_distance_normal_chip",
                                modifier = Modifier.weight(1f),
                            )
                            HudSelectChip(
                                label = ScrollDistance.FULL.label.uppercase(Locale.US),
                                selected = s.scrollSpeedDistance == ScrollDistance.FULL,
                                onClick = { viewModel.setScrollSpeedDistance(ScrollDistance.FULL) },
                                tag = "scroll_distance_full_chip",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Universal Vision Agent Configuration
            HudSectionLabel("AUTONOMOUS VISION AGENT")
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HudSettingToggleRow(
                        title = "Universal Vision Agent",
                        subtitle = "Allow Gemini Vision to operate any Android app using screen observations",
                        checked = s.universalVisionAgentEnabled,
                        onCheckedChange = viewModel::setUniversalVisionAgentEnabled,
                        tag = "universal_vision_agent_switch",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Max Steps per Goal",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = TextBody,
                            )
                            Text(
                                text = "${s.universalVisionAgentMaxSteps} steps",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent,
                            )
                        }
                        Slider(
                            value = s.universalVisionAgentMaxSteps.toFloat(),
                            onValueChange = { viewModel.setUniversalVisionAgentMaxSteps(it.toInt()) },
                            valueRange = 3f..10f,
                            steps = 6,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.primary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vision_agent_max_steps_slider"),
                        )
                    }
                    HudSettingToggleRow(
                        title = "Confirm High-Risk Actions",
                        subtitle = "Pause and require confirmation before pay, buy, send, delete, or transfer actions",
                        checked = s.universalVisionAgentConfirmHighRisk,
                        onCheckedChange = viewModel::setUniversalVisionAgentConfirmHighRisk,
                        tag = "universal_vision_agent_confirm_switch",
                    )

                    // Safety Card: Blocked Apps
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(VoidBlack.copy(alpha = 0.55f))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Protected Sensitive Packages",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.accent,
                            )
                        }
                        Text(
                            text = "${s.universalVisionAgentBlockedPackages.size} protected packages: Banking, Google Pay, PhonePe, Paytm, Authenticators, and Keychains are hard-blocked from autonomous touch execution.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = TextMuted,
                        )
                    }

                    // Live Status Indicator
                    val agentState = state.agentMissionState
                    val statusText = if (agentState.status == com.example.agent.AgentMissionStatus.IDLE) {
                        stringResource(R.string.agent_settings_status_idle)
                    } else {
                        stringResource(
                            R.string.agent_settings_status_fmt,
                            agentState.status.label,
                            agentState.currentStep,
                            agentState.maxSteps,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(MutedDark)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoMode,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            modifier = Modifier.testTag("vision_agent_live_status"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dedicated sub-branch for Agent HUD Diagnostics, Recipe Metrics & Benchmark Harness.
 */
@Composable
fun AgentDiagnosticsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)
    val palette = LocalOrbPalette.current
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            initialOffsetY = { 30 },
        ) + fadeIn(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HudSectionLabel(stringResource(R.string.branch_agent_diagnostics_title))

            // Information & Overview Card
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Analytics,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "RSI Performance Telemetry",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextBody,
                        )
                    }
                    Text(
                        text = "Tracks autonomous execution reliability, zero-latency DOM recipe replaying, and latency bottlenecks across observe, plan, act, and settle phases.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextMuted,
                    )
                }
            }

            // Real-Time Diagnostic HUD Card
            AgentDiagnosticsCard(
                diagnostics = state.agentDiagnostics,
                onClearDiagnostics = { viewModel.clearAgentDiagnostics() },
                onClearRecipes = { viewModel.clearAppRecipes() },
            )
        }
    }
}
