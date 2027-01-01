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
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.VolumeMute
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.live.FloatingOrbSize
import com.example.system.HudSoundCue
import com.example.system.SoundPack
import com.example.system.WhisperSfxBehavior
import com.example.ui.components.OrbitalHeroHalo
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MotionAtmosphere
import com.example.ui.theme.MutedDark
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.UiSurfaceStyle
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
                OrbitalHeroHalo(
                    modifier = Modifier.size(116.dp),
                    isActive = state.isListening,
                ) {
                    VoiceOrb(
                        isListening = state.isListening,
                        audioLevelProvider = { viewModel.liveAudioLevel.value },
                        targetFps = TargetFps.FPS_30,
                        highDetail = false,
                        visualPulse = state.activeVisualPulse,
                        stealthWhisperMode = state.isWhisperModeActive,
                        modifier = Modifier.size(96.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.primary.copy(alpha = 0.14f))
                                .border(1.dp, palette.borderSoft, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = settings.uiSurfaceStyle.shortCode,
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.primary.copy(alpha = 0.10f))
                                .border(1.dp, palette.borderSoft.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = settings.motionAtmosphere.shortCode,
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = palette.primary,
                            )
                        }
                    }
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

        // Cockpit Surface Style Picker (4 futuristic styles tinted by active Orb color)
        HudSectionLabel("COCKPIT SURFACE STYLE")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                UiSurfaceStyle.entries.forEach { surfaceStyle ->
                    val selected = settings.uiSurfaceStyle == surfaceStyle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else BorderSubtle,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable { viewModel.setUiSurfaceStyle(surfaceStyle) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("ui_surface_style_${surfaceStyle.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when (surfaceStyle) {
                                        UiSurfaceStyle.OBSIDIAN_GLASS -> Brush.verticalGradient(
                                            listOf(palette.primary.copy(alpha = 0.28f), VoidBlack),
                                        )
                                        UiSurfaceStyle.MINIMAL_CONSOLE -> Brush.verticalGradient(
                                            listOf(VoidBlack, VoidBlack),
                                        )
                                        UiSurfaceStyle.DEEP_HOLO_VOID -> Brush.radialGradient(
                                            listOf(palette.accent.copy(alpha = 0.45f), palette.container, VoidBlack),
                                        )
                                        UiSurfaceStyle.TACTILE_HARDWARE -> Brush.verticalGradient(
                                            listOf(androidx.compose.ui.graphics.Color(0xFF262A34), androidx.compose.ui.graphics.Color(0xFF0E1015)),
                                        )
                                    },
                                )
                                .border(
                                    1.dp,
                                    if (selected) palette.accent else palette.borderSoft,
                                    RoundedCornerShape(8.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = surfaceStyle.shortCode.take(2),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.accent,
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = surfaceStyle.displayName,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) palette.accent else TextBody,
                            )
                            Text(
                                text = surfaceStyle.description,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = TextMuted,
                            )
                        }

                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        // Motion & Atmosphere Energy Picker
        HudSectionLabel("MOTION & ATMOSPHERE")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MotionAtmosphere.entries.forEach { mode ->
                    val selected = settings.motionAtmosphere == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else BorderSubtle,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable { viewModel.setMotionAtmosphere(mode) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("motion_atmosphere_${mode.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.primary.copy(alpha = if (selected) 0.24f else 0.12f))
                                .border(1.dp, if (selected) palette.accent else palette.borderSoft, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = mode.shortCode,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) palette.accent else palette.primary,
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) palette.accent else TextBody,
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = TextMuted,
                            )
                        }

                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        // Procedural Sci-Fi Sound FX & Visual Pulses
        HudSectionLabel(stringResource(R.string.audio_fx_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.audio_fx_toggle_title),
                    subtitle = stringResource(R.string.audio_fx_toggle_desc),
                    checked = settings.soundFxEnabled,
                    onCheckedChange = viewModel::setSoundFxEnabled,
                    tag = "sound_fx_enabled_switch",
                )

                // Sound Pack selector chips
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SOUND PACK",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextDim,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SoundPack.entries.forEach { pack ->
                            HudSelectChip(
                                label = when (pack) {
                                    SoundPack.MK2_JARVIS -> "MK.II Sci-Fi"
                                    SoundPack.MINIMAL_SOFT -> "Minimal Soft"
                                    SoundPack.TACTICAL_HUD -> "Tactical HUD"
                                    SoundPack.HAPTICS_ONLY -> "Haptics Only"
                                },
                                selected = settings.soundPack == pack,
                                onClick = { viewModel.setSoundPack(pack) },
                                tag = "sound_pack_${pack.name.lowercase(Locale.US)}",
                            )
                        }
                    }
                }

                // Independent SFX Volume slider
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "SFX Volume",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextBody,
                        )
                        Text(
                            text = "${(settings.sfxVolume * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                        )
                    }
                    Slider(
                        value = settings.sfxVolume,
                        onValueChange = viewModel::setSfxVolume,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.primary,
                        ),
                        modifier = Modifier.testTag("sfx_volume_slider"),
                    )
                }

                HudSettingToggleRow(
                    title = "Sync Orb Visual Pulses",
                    subtitle = "Trigger shockwave rings, breathing glow, confirm flashes, and crimson lockdown pulse with SFX",
                    checked = settings.syncOrbVisualPulses,
                    onCheckedChange = viewModel::setSyncOrbVisualPulses,
                    tag = "sync_orb_pulses_switch",
                )

                HudSettingToggleRow(
                    title = "Haptic Feedback",
                    subtitle = "Subtle tactile micro-taps synced to HUD cues and silent/whisper fallbacks",
                    checked = settings.hapticFeedbackEnabled,
                    onCheckedChange = viewModel::setHapticFeedbackEnabled,
                    tag = "haptic_feedback_switch",
                )

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                // Whisper Mode & Silent Mode Integration
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VolumeMute,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "WHISPER SFX BEHAVIOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextDim,
                        )
                    }
                    if (state.isWhisperModeActive) {
                        Text(
                            text = "Whisper stealth is currently active.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.accent,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WhisperSfxBehavior.entries.forEach { behavior ->
                            HudSelectChip(
                                label = when (behavior) {
                                    WhisperSfxBehavior.MUTE_ALL -> "Mute All"
                                    WhisperSfxBehavior.HAPTICS_ONLY -> "Haptics Only"
                                    WhisperSfxBehavior.ULTRA_QUIET -> "Ultra-Quiet 15%"
                                },
                                selected = settings.whisperSfxBehavior == behavior,
                                onClick = { viewModel.setWhisperSfxBehavior(behavior) },
                                tag = "whisper_sfx_${behavior.name.lowercase(Locale.US)}",
                            )
                        }
                    }
                }

                HudSettingToggleRow(
                    title = "Respect Phone Silent Mode",
                    subtitle = "Automatically silence audio chimes or use haptics when your phone ringer is Silent or Vibrate",
                    checked = settings.respectPhoneSilentMode,
                    onCheckedChange = viewModel::setRespectPhoneSilentMode,
                    tag = "respect_silent_mode_switch",
                )

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                // Individual cue toggles with inline Test buttons
                Text(
                    text = "INDIVIDUAL HUD CUES & TEST",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudSoundCue.entries.forEach { cue ->
                        val cueEnabled = settings.cueToggles[cue] ?: true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(1.dp, if (cueEnabled) palette.borderSoft else BorderSubtle, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("cue_row_${cue.name.lowercase(Locale.US)}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = if (cueEnabled) palette.accent else TextDim,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = cue.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (cueEnabled) TextBody else TextMuted,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { viewModel.previewSoundCue(cue) },
                                shape = CircleShape,
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("test_sound_${cue.name.lowercase(Locale.US)}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Test ${cue.label}",
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Test",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                )
                            }
                            Switch(
                                checked = cueEnabled,
                                onCheckedChange = { viewModel.setIndividualCueToggle(cue, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VoidBlack,
                                    checkedTrackColor = palette.accent,
                                ),
                                modifier = Modifier.testTag("cue_switch_${cue.name.lowercase(Locale.US)}"),
                            )
                        }
                    }
                }
            }
        }

        // Floating Lower-Screen Live Orb (Background Overlay)
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var canDrawOverlays by remember {
            mutableStateOf(
                try {
                    Settings.canDrawOverlays(context)
                } catch (_: Exception) {
                    false
                },
            )
        }
        DisposableEffect(lifecycleOwner, context) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    canDrawOverlays = try {
                        Settings.canDrawOverlays(context)
                    } catch (_: Exception) {
                        false
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        HudSectionLabel("Floating Lower-Screen Live Orb")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedDark)
                        .border(
                            1.dp,
                            if (canDrawOverlays) palette.accent else BorderSubtle,
                            RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("overlay_permission_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = if (canDrawOverlays) palette.accent else TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Display Over Other Apps",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                        Text(
                            text = if (canDrawOverlays) {
                                "Granted — floating orb renders smoothly over active apps"
                            } else {
                                "Required to show the compact lower-screen orb over other apps"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    if (canDrawOverlays) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.container)
                                .border(1.dp, palette.accent, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("overlay_permission_status_granted"),
                        ) {
                            Text(
                                text = "GRANTED",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    // Host may block settings intent.
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("overlay_permission_enable_button"),
                        ) {
                            Text(
                                text = "ENABLE",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                        }
                    }
                }

                HudSettingToggleRow(
                    title = "Show Lower-Screen Orb in Background Live Mode",
                    subtitle = "Float a compact glowing orb above the navigation bar while you switch apps",
                    checked = settings.showLowerScreenOrbInBackground,
                    onCheckedChange = viewModel::setShowLowerScreenOrbInBackground,
                    tag = "floating_orb_background_switch",
                )

                HudSettingToggleRow(
                    title = "Keep Live Running When Screen Is Off",
                    subtitle = "Continue live voice conversation with the screen locked until you mute or switch off",
                    checked = settings.keepLiveRunningWhenScreenOff,
                    onCheckedChange = viewModel::setKeepLiveRunningWhenScreenOff,
                    tag = "keep_live_screen_off_switch",
                )

                HudSettingToggleRow(
                    title = "Show Live Subtitle Pill Above Orb",
                    subtitle = "Display a compact 1-line translucent caption of what VYOM hears or is saying",
                    checked = settings.showLiveSubtitlePill,
                    onCheckedChange = viewModel::setShowLiveSubtitlePill,
                    tag = "floating_orb_subtitle_switch",
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ORB SIZE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextDim,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FloatingOrbSize.entries.forEach { size ->
                            HudSelectChip(
                                label = "${size.label} (${size.diameterDp}dp)",
                                selected = settings.floatingOrbSize == size,
                                onClick = { viewModel.setFloatingOrbSize(size) },
                                tag = "floating_orb_size_${size.name.lowercase(Locale.US)}",
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Bottom Margin Offset",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextBody,
                        )
                        Text(
                            text = "${settings.floatingOrbBottomMarginDp} dp",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                        )
                    }
                    Slider(
                        value = settings.floatingOrbBottomMarginDp.toFloat(),
                        onValueChange = { viewModel.setFloatingOrbBottomMarginDp(it.toInt()) },
                        valueRange = 0f..120f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.primary,
                        ),
                        modifier = Modifier.testTag("floating_orb_margin_slider"),
                    )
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

        // Generative HUD Cards (A2UI) & Floating Bubble
        HudSectionLabel(stringResource(R.string.settings_a2ui_cards_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_a2ui_cards_title),
                    subtitle = stringResource(R.string.settings_a2ui_cards_desc),
                    checked = settings.generativeHudCardsEnabled,
                    onCheckedChange = viewModel::setGenerativeHudCardsEnabled,
                    tag = "generative_a2ui_switch",
                )
                Button(
                    onClick = { viewModel.dockAsFloatingBubble() },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dock_floating_bubble_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BubbleChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_dock_bubble_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.4.sp,
                        ),
                    )
                }
                if (!state.lastBubbleNotice.isNullOrBlank()) {
                    Text(
                        text = state.lastBubbleNotice.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent,
                    )
                }
            }
        }

        // Spatial 3D Audio & Tactile Haptic Primitives
        HudSectionLabel(stringResource(R.string.settings_spatial_haptics_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Spatial Audio: ${if (state.spatialAudioSupported) "ACTIVE" else "STEREO PAN FALLBACK"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                )
                Text(
                    text = "Tactile Haptics: ${if (state.tactilePrimitivesSupported) "RICH PRIMITIVES" else "WAVEFORM FALLBACK"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextBody,
                )
                OutlinedButton(
                    onClick = { viewModel.testSpatialHaptics() },
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("test_spatial_haptics_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SpatialAudio,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_test_spatial_haptics_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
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
    OrbThemeMode.TITANIUM_CYBERPUNK -> R.string.appearance_theme_cyberpunk_desc
    OrbThemeMode.DEEP_SPACE_MIDNIGHT -> R.string.appearance_theme_deep_space_desc
    OrbThemeMode.STUDIO_SLATE -> R.string.appearance_theme_slate_desc
}
