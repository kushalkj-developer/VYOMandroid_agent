package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.system.JarvisSoundCue
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.toPalette
import com.example.voice.TargetFps
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceAudioSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onOpenDeskDock: () -> Unit,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val settings = state.settings
    val palette = LocalOrbPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Live Orb Theme Preview
        HudGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier.size(116.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VoiceOrb(
                        isListening = state.isListening,
                        audioLevelProvider = { viewModel.liveAudioLevel.value },
                        targetFps = TargetFps.FPS_30,
                        highDetail = false,
                        modifier = Modifier.size(116.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = palette.mode.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.accent,
                    )
                    Text(
                        text = stringResource(themeDescriptionRes(palette.mode)),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextMuted,
                    )
                    if (state.isLockdownAlertActive) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.container)
                                .border(1.dp, palette.primary, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.alert_mode_badge),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                                color = palette.primary,
                            )
                        }
                    }
                }
            }
        }

        // Theme Selector Cards
        HudSectionLabel(stringResource(R.string.appearance_themes_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OrbThemeMode.entries.forEach { mode ->
                    val modePalette = mode.toPalette()
                    val selected = settings.orbTheme == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) modePalette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) modePalette.accent else BorderSubtle,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { viewModel.setOrbTheme(mode) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("orb_theme_${mode.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            modePalette.coreHot,
                                            modePalette.accent,
                                            modePalette.primary,
                                        ),
                                    ),
                                )
                                .border(1.dp, modePalette.accentBorderMed, CircleShape),
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) modePalette.accent else TextBody,
                            )
                            Text(
                                text = stringResource(themeDescriptionRes(mode)),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = TextMuted,
                            )
                        }

                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = modePalette.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                HudSettingToggleRow(
                    title = stringResource(R.string.appearance_auto_lockdown_title),
                    subtitle = stringResource(R.string.appearance_auto_lockdown_desc),
                    checked = settings.autoLockdownAlert,
                    onCheckedChange = viewModel::setAutoLockdownAlert,
                    tag = "auto_lockdown_alert_switch",
                )
            }
        }

        // Sci-Fi Sound FX & Chimes
        HudSectionLabel(stringResource(R.string.audio_fx_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.audio_fx_toggle_title),
                    subtitle = stringResource(R.string.audio_fx_toggle_desc),
                    checked = settings.soundFxEnabled,
                    onCheckedChange = viewModel::setSoundFxEnabled,
                    tag = "sound_fx_enabled_switch",
                )

                Text(
                    text = stringResource(R.string.audio_fx_preview_label).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    JarvisSoundCue.entries.forEach { cue ->
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(1.dp, palette.borderSoft, RoundedCornerShape(10.dp))
                                .clickable { viewModel.previewSoundCue(cue) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("test_sound_${cue.name.lowercase(Locale.US)}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = cue.label,
                                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp),
                                color = TextBody,
                            )
                        }
                    }
                }
            }
        }

        // Desk Dock / Nightstand HUD Controls
        HudSectionLabel(stringResource(R.string.desk_dock_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.desk_dock_dim_title),
                    subtitle = stringResource(R.string.desk_dock_dim_desc),
                    checked = settings.deskDockDimEnabled,
                    onCheckedChange = viewModel::setDeskDockDimEnabled,
                    tag = "desk_dock_dim_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.desk_dock_auto_charge_title),
                    subtitle = stringResource(R.string.desk_dock_auto_charge_desc),
                    checked = settings.autoDockOnCharge,
                    onCheckedChange = viewModel::setAutoDockOnCharge,
                    tag = "desk_dock_auto_charge_switch",
                )

                Button(
                    onClick = onOpenDeskDock,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("launch_desk_dock_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NightsStay,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.desk_dock_launch_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.5.sp,
                        ),
                    )
                }
            }
        }
    }
}

private fun themeDescriptionRes(mode: OrbThemeMode): Int = when (mode) {
    OrbThemeMode.AMBER_MK2 -> R.string.appearance_theme_amber_desc
    OrbThemeMode.ARC_CYAN -> R.string.appearance_theme_cyan_desc
    OrbThemeMode.STEALTH_EMERALD -> R.string.appearance_theme_emerald_desc
    OrbThemeMode.CRIMSON_LOCKDOWN -> R.string.appearance_theme_crimson_desc
}
