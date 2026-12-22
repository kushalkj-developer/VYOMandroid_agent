package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.live.VoiceStylePreset
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.AssistSettingsHelper
import com.example.voice.GeminiApiKeyHelper
import com.example.voice.IdleAutoOffOption
import com.example.voice.SpeechRatePreset
import com.example.voice.SwitchOffWordContract
import com.example.voice.SwitchOffWordMatcher
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import com.example.voice.WakeWordContract
import com.example.voice.WakeWordMatcher
import java.util.Locale
import kotlin.math.abs

@Composable
fun QuickAccessStatusRow(
    micGranted: Boolean,
    overlayGranted: Boolean,
    notifAccessGranted: Boolean,
    adminActive: Boolean,
    contactsGranted: Boolean = false,
    onMicClick: () -> Unit,
    onOverlayClick: () -> Unit,
    onNotifClick: () -> Unit,
    onAdminClick: () -> Unit,
    onContactsClick: () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HudSectionLabel(stringResource(R.string.access_quick_status_label))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PermissionStatusChip(
                label = stringResource(R.string.access_chip_mic),
                granted = micGranted,
                onClick = onMicClick,
                tag = "access_chip_mic",
                modifier = Modifier.weight(1f),
            )
            PermissionStatusChip(
                label = stringResource(R.string.access_chip_contacts),
                granted = contactsGranted,
                onClick = onContactsClick,
                tag = "access_chip_contacts",
                modifier = Modifier.weight(1f),
            )
            PermissionStatusChip(
                label = stringResource(R.string.access_chip_overlay),
                granted = overlayGranted,
                onClick = onOverlayClick,
                tag = "access_chip_overlay",
                modifier = Modifier.weight(1f),
            )
            PermissionStatusChip(
                label = stringResource(R.string.access_chip_alerts),
                granted = notifAccessGranted,
                onClick = onNotifClick,
                tag = "access_chip_alerts",
                modifier = Modifier.weight(1f),
            )
            PermissionStatusChip(
                label = stringResource(R.string.access_chip_admin),
                granted = adminActive,
                onClick = onAdminClick,
                tag = "access_chip_admin",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PermissionStatusChip(
    label: String,
    granted: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val shape = RoundedCornerShape(10.dp)
    val tint = if (granted) palette.accent else TextMuted
    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (granted) palette.container else MutedDark)
            .border(1.dp, if (granted) palette.borderSoft else BorderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = "$label ${if (granted) "ready" else "needs setup"}",
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = if (granted) palette.accent else TextBody,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceOutputSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
    onOpenApiEngine: () -> Unit = {},
) {
    BackHandler(onBack = onBackToRoot)

    val settings = state.settings
    val palette = LocalOrbPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        VoiceStylePresetsCard(state = state, viewModel = viewModel)
        CustomStyleBuilderCard(state = state, viewModel = viewModel)
        VoiceStudioLibraryCard(state = state, viewModel = viewModel)

        HudSectionLabel(stringResource(R.string.settings_section_conversation))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_tts_toggle),
                    subtitle = stringResource(R.string.settings_tts_toggle_desc),
                    checked = settings.ttsEnabled,
                    onCheckedChange = viewModel::setTtsEnabled,
                    tag = "tts_enabled_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.neural_voice_title),
                    subtitle = stringResource(R.string.neural_voice_desc),
                    checked = settings.neuralVoiceEnabled,
                    onCheckedChange = viewModel::setNeuralVoiceEnabled,
                    tag = "settings_neural_voice_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_auto_listen),
                    subtitle = stringResource(R.string.settings_auto_listen_desc),
                    checked = settings.autoListenAfterReply,
                    onCheckedChange = viewModel::setAutoListenAfterReply,
                    tag = "auto_listen_switch",
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_speech_rate),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = stringResource(R.string.settings_speech_rate_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            Triple(SpeechRatePreset.CALM.rate, R.string.speed_calm, "speed_calm_chip"),
                            Triple(SpeechRatePreset.NORMAL.rate, R.string.speed_normal, "speed_normal_chip"),
                            Triple(SpeechRatePreset.CRISP.rate, R.string.speed_crisp, "speed_crisp_chip"),
                            Triple(SpeechRatePreset.RAPID.rate, R.string.speed_rapid, "speed_rapid_chip"),
                        ).forEach { (rate, labelRes, tag) ->
                            HudSelectChip(
                                label = stringResource(labelRes),
                                selected = abs(settings.speechRate - rate) < 0.04f,
                                onClick = { viewModel.setSpeechRate(rate) },
                                tag = tag,
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.live_voice_style_label),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = "Legacy Quick Profiles (synced with Gemini TTS)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoiceStylePreset.entries.forEach { preset ->
                            HudSelectChip(
                                label = "${preset.displayName} · ${preset.toneTag}",
                                selected = settings.voiceStyle == preset,
                                onClick = { viewModel.setVoiceStyle(preset) },
                                tag = "settings_voice_style_${preset.name.lowercase(Locale.US)}",
                            )
                        }
                    }
                }
                SubBranchNavRow(
                    icon = Icons.Rounded.Key,
                    title = stringResource(R.string.api_engine_voice_link_title),
                    subtitle = stringResource(R.string.api_engine_voice_link_desc),
                    badge = GeminiApiKeyHelper.engineBadge(settings.apiEngineMode, state.hasCustomApiKey),
                    onClick = onOpenApiEngine,
                    tag = "voice_output_api_engine_link",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.pro_mode_title),
                    subtitle = stringResource(R.string.pro_mode_desc),
                    checked = settings.proModeEnabled,
                    onCheckedChange = viewModel::setProModeEnabled,
                    tag = "settings_pro_mode_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.live_low_latency_title),
                    subtitle = stringResource(R.string.live_low_latency_desc),
                    checked = settings.lowLatencyLiveMode,
                    onCheckedChange = viewModel::setLowLatencyLiveMode,
                    tag = "settings_low_latency_switch",
                )
                OutlinedButton(
                    onClick = { viewModel.speakTestVoice() },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_test_voice_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.test_voice_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.6.sp),
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.clearTranscript() },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("clear_memory_button"),
                ) {
                    Text(
                        text = stringResource(R.string.btn_clear_memory).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.6.sp),
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.autocorrect_section_title))
        HudGlassCard {
            var wrongDraft by remember { mutableStateOf("") }
            var rightDraft by remember { mutableStateOf("") }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.autocorrect_toggle_title),
                    subtitle = stringResource(R.string.autocorrect_toggle_desc),
                    checked = settings.autoCorrectVoiceEnabled,
                    onCheckedChange = viewModel::setAutoCorrectVoiceEnabled,
                    tag = "auto_correct_voice_switch",
                )
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.autocorrect_custom_title),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = stringResource(R.string.autocorrect_custom_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = wrongDraft,
                        onValueChange = { wrongDraft = it },
                        placeholder = { Text(stringResource(R.string.autocorrect_heard_hint), maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("autocorrect_wrong_input"),
                    )
                    OutlinedTextField(
                        value = rightDraft,
                        onValueChange = { rightDraft = it },
                        placeholder = { Text(stringResource(R.string.autocorrect_fix_hint), maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("autocorrect_right_input"),
                    )
                }
                Button(
                    onClick = {
                        if (viewModel.addCustomWordFix(wrongDraft, rightDraft)) {
                            wrongDraft = ""
                            rightDraft = ""
                        }
                    },
                    enabled = wrongDraft.isNotBlank() && rightDraft.isNotBlank(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("autocorrect_add_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.autocorrect_add_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }
                if (settings.customWordFixes.isEmpty()) {
                    Text(
                        text = stringResource(R.string.autocorrect_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        settings.customWordFixes.entries.forEach { (from, to) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MutedDark.copy(alpha = 0.7f))
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "$from  →  $to",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.accent,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { viewModel.removeCustomWordFix(from) },
                                    modifier = Modifier.testTag("autocorrect_remove_${from.lowercase(Locale.US)}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.autocorrect_remove_cd),
                                        tint = DestructiveRed,
                                        modifier = Modifier.size(18.dp),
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
fun WakeWordSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    phraseDraft: String,
    phraseError: Boolean,
    overlayGranted: Boolean,
    onPhraseDraftChange: (String) -> Unit,
    onPhraseErrorChange: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val context = LocalContext.current
    val settings = state.settings
    val palette = LocalOrbPalette.current
    val isDefaultAssistant = remember(context, state.status) {
        AssistSettingsHelper.isDefaultAssistant(context)
    }
    var customWordDraft by remember { mutableStateOf("") }
    var customWordError by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Default Digital Assistant (Power Button) status card
        HudSectionLabel("DEFAULT DIGITAL ASSISTANT (POWER BUTTON)")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (isDefaultAssistant) Icons.Rounded.CheckCircle else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (isDefaultAssistant) palette.accent else palette.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = "Power-Button Activation",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextBody,
                            )
                            Text(
                                text = if (isDefaultAssistant) {
                                    "Z.I.O is your Default Digital Assistant"
                                } else {
                                    "Not yet selected in Android Settings"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDefaultAssistant) palette.accent else TextMuted,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isDefaultAssistant) palette.accent.copy(alpha = 0.16f) else MutedDark,
                        border = BorderStroke(
                            1.dp,
                            if (isDefaultAssistant) palette.accent.copy(alpha = 0.55f) else BorderSubtle,
                        ),
                    ) {
                        Text(
                            text = if (isDefaultAssistant) "ACTIVE" else "NOT SET",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = if (isDefaultAssistant) palette.accent else TextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.wake_default_assistant_desc),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                    color = TextMuted,
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.primary.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "ZERO STANDBY MIC · The microphone never stays open in the background. It starts only when you press the Power button, swipe from a corner, or trigger a Motion Gesture.",
                        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp, letterSpacing = 0.3.sp),
                        color = palette.primary.copy(alpha = 0.92f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }

                Button(
                    onClick = {
                        context.startActivity(AssistSettingsHelper.buildDefaultAssistantSettingsIntent())
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wake_default_assistant_button"),
                ) {
                    Icon(imageVector = Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.wake_default_assistant_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.onAssistTriggered() },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("simulate_assist_trigger_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Hearing, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SIMULATE POWER-BUTTON TRIGGER",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedDark)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .clickable {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("wake_overlay_permission_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Display Over Other Apps",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                        Text(
                            text = "Allows VoiceOrb HUD to appear cleanly over active apps",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = TextMuted,
                        )
                    }
                    Text(
                        text = if (overlayGranted) "GRANTED" else "ENABLE",
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                        color = if (overlayGranted) palette.accent else palette.primary,
                    )
                }
            }
        }

        // 2. Idle Auto-Switch-Off Safety Timer & Sign-Off
        HudSectionLabel("IDLE AUTO-SWITCH-OFF SAFETY TIMER")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "If you wake Z.I.O and forget to say a switch-off word, the microphone closes and releases automatically after:",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                val selectedOption = IdleAutoOffOption.fromSeconds(settings.idleAutoOffSeconds)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IdleAutoOffOption.entries.forEach { option ->
                        HudSelectChip(
                            label = option.label,
                            selected = selectedOption == option,
                            onClick = { viewModel.setIdleAutoOffOption(option) },
                            tag = "idle_auto_off_${option.name.lowercase(Locale.US)}",
                        )
                    }
                }
                HorizontalDivider(color = BorderSubtle)
                HudSettingToggleRow(
                    title = "Speak Brief Sign-Off",
                    subtitle = "Say \"Standing by.\" when a switch-off word is heard (respects Whisper Mode)",
                    checked = settings.speakSwitchOffSignOff,
                    onCheckedChange = { viewModel.setSpeakSwitchOffSignOff(it) },
                    tag = "switch_off_signoff_toggle",
                )
            }
        }

        // 3. Default Switch-Off Words
        HudSectionLabel("DEFAULT SWITCH-OFF WORDS")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Tap any built-in phrase to enable or disable it. Matching is case-insensitive and fuzzy for minor speech typos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SwitchOffWordContract.DEFAULT_PHRASES.forEachIndexed { idx, phrase ->
                        val norm = SwitchOffWordMatcher.normalize(phrase)
                        val isEnabled = settings.disabledDefaultSwitchOffWords.none {
                            SwitchOffWordMatcher.normalize(it) == norm
                        }
                        HudSelectChip(
                            label = phrase,
                            selected = isEnabled,
                            onClick = { viewModel.toggleDefaultSwitchOffWord(phrase) },
                            tag = "default_switch_off_$idx",
                        )
                    }
                }
            }
        }

        // 4. Custom Switch-Off Words
        HudSectionLabel("CUSTOM SWITCH-OFF WORDS")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = customWordDraft,
                    onValueChange = {
                        customWordDraft = it
                        customWordError = null
                    },
                    label = { Text("Add Custom Switch-Off Phrase") },
                    placeholder = { Text("e.g., Rest now, Dismiss, Lights out") },
                    singleLine = true,
                    isError = customWordError != null,
                    supportingText = customWordError?.let { err ->
                        { Text(err, color = DestructiveRed) }
                    },
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_switch_off_input"),
                )
                Button(
                    onClick = {
                        val added = viewModel.addCustomSwitchOffWord(customWordDraft)
                        if (added) {
                            customWordDraft = ""
                            customWordError = null
                        } else {
                            customWordError = if (customWordDraft.isBlank()) {
                                "Enter a phrase first."
                            } else {
                                "That switch-off phrase already exists."
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("add_custom_switch_off_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ADD PHRASE",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }

                if (settings.customSwitchOffWords.isEmpty()) {
                    Text(
                        text = "No custom switch-off phrases added yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                } else {
                    settings.customSwitchOffWords.forEach { word ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(
                                    1.dp,
                                    if (word.enabled) palette.borderMed else BorderSubtle,
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable { viewModel.toggleCustomSwitchOffWord(word.id) }
                                    .testTag("toggle_custom_switch_off_${word.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (word.enabled) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = if (word.enabled) "Enabled" else "Disabled",
                                    tint = if (word.enabled) palette.accent else TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = word.phrase,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (word.enabled) TextBody else TextMuted,
                                )
                            }
                            IconButton(
                                onClick = { viewModel.deleteCustomSwitchOffWord(word.id) },
                                modifier = Modifier.testTag("delete_custom_switch_off_${word.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete ${word.phrase}",
                                    tint = DestructiveRed,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MotionGestureSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val settings = state.settings
    val palette = LocalOrbPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.voice_nav_automation_section_title))
        HudGlassCard(modifier = Modifier.testTag("voice_nav_automation_card")) {
            val a11yReady = viewModel.hasGestureAccessibilityEnabled()
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.voice_nav_automation_card_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TextBody,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (a11yReady) palette.accent.copy(alpha = 0.16f) else MutedDark,
                        border = BorderStroke(
                            1.dp,
                            if (a11yReady) palette.accent.copy(alpha = 0.55f) else BorderSubtle,
                        ),
                    ) {
                        Text(
                            text = if (a11yReady) "A11Y ACTIVE" else "A11Y SETUP",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                            color = if (a11yReady) palette.accent else TextMuted,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("voice_nav_a11y_status_badge"),
                        )
                    }
                }

                HudSettingToggleRow(
                    title = stringResource(R.string.voice_nav_auto_skip_ads_title),
                    subtitle = stringResource(R.string.voice_nav_auto_skip_ads_desc),
                    checked = settings.autoSkipYouTubeAdsEnabled,
                    onCheckedChange = viewModel::setAutoSkipYouTubeAdsEnabled,
                    tag = "auto_skip_yt_ads_switch",
                )

                Text(
                    text = if (settings.autoSkipYouTubeAdsEnabled) {
                        "Status: Active — watches com.google.android.youtube only (1.5s debounce)"
                    } else {
                        "Status: Off — say \"skip ad\" manually whenever you want"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (settings.autoSkipYouTubeAdsEnabled) palette.accent else TextMuted,
                    modifier = Modifier.testTag("auto_skip_yt_ads_status"),
                )

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                HudSettingToggleRow(
                    title = stringResource(R.string.voice_nav_continuous_title),
                    subtitle = stringResource(R.string.voice_nav_continuous_desc),
                    checked = settings.continuousVoiceNavEnabled,
                    onCheckedChange = viewModel::setContinuousVoiceNavEnabled,
                    tag = "continuous_voice_nav_switch",
                )

                Text(
                    text = if (settings.continuousVoiceNavEnabled) {
                        "Status: 6s rapid chaining enabled (respects Mute & End Session)"
                    } else {
                        "Status: Single command mode"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (settings.continuousVoiceNavEnabled) palette.accent else TextMuted,
                    modifier = Modifier.testTag("continuous_voice_nav_status"),
                )
            }
        }

        HudSectionLabel(stringResource(R.string.air_mouse_section_title))
        AirHandMouseCard(state = state, viewModel = viewModel)

        HudSectionLabel(stringResource(R.string.auto_wake_section_title))
        AutoWakeOnUnlockCard(state = state, viewModel = viewModel)

        HudSectionLabel(stringResource(R.string.motion_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedDark)
                        .border(1.dp, if (state.motionSensorsAvailable) palette.borderSoft else BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            if (state.motionSensorsAvailable) R.string.motion_sensor_ready
                            else R.string.motion_sensor_unavailable,
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.1.sp),
                        color = if (state.motionSensorsAvailable) palette.accent else TextMuted,
                        modifier = Modifier.testTag("motion_sensor_status_badge"),
                    )
                    if (state.lastGestureLabel.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.motion_last_trigger_prefix, state.lastGestureLabel),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextBody,
                        )
                    }
                }

                HudSettingToggleRow(
                    title = stringResource(R.string.motion_flip_title),
                    subtitle = stringResource(R.string.motion_flip_desc),
                    checked = settings.motionFlipStandbyEnabled,
                    onCheckedChange = viewModel::setMotionFlipStandbyEnabled,
                    tag = "motion_flip_standby_switch",
                )

                HudSettingToggleRow(
                    title = stringResource(R.string.motion_shake_title),
                    subtitle = stringResource(R.string.motion_shake_desc),
                    checked = settings.motionShakeWakeEnabled,
                    onCheckedChange = viewModel::setMotionShakeWakeEnabled,
                    tag = "motion_shake_wake_switch",
                )

                HudSettingToggleRow(
                    title = stringResource(R.string.motion_dock_title),
                    subtitle = stringResource(R.string.motion_dock_desc),
                    checked = settings.motionUprightDockEnabled,
                    onCheckedChange = viewModel::setMotionUprightDockEnabled,
                    tag = "motion_upright_dock_switch",
                )

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.motion_sensitivity_label),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = TextBody,
                        )
                        Text(
                            text = "${(settings.motionSensitivity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                            modifier = Modifier.testTag("motion_sensitivity_value"),
                        )
                    }
                    Slider(
                        value = settings.motionSensitivity,
                        onValueChange = viewModel::setMotionSensitivity,
                        valueRange = 0.1f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.primary,
                            inactiveTrackColor = MutedDark,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("motion_sensitivity_slider"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.motion_sensitivity_low),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        Text(
                            text = stringResource(R.string.motion_sensitivity_high),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }
            }
        }
    }
}
