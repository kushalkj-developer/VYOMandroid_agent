package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.system.RespectEtiquetteEngine
import com.example.system.RespectLevel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.CustomMasterPromptHelper
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import com.example.vyomcore.BehaviorLanguageMode
import com.example.vyomcore.BehaviorLengthMode
import com.example.vyomcore.BehaviorPersonaPreset
import com.example.vyomcore.VyomBehaviorCompiler
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BehaviorSettingsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onOpenPersonaMemory: () -> Unit,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val palette = LocalOrbPalette.current
    val settings = state.settings
    val behavior = settings.behavior
    val etiquette = settings.etiquette

    var assistantNameDraft by remember(behavior.assistantName) {
        mutableStateOf(behavior.effectiveAssistantName)
    }
    var userNameDraft by remember(settings.userName) { mutableStateOf(settings.userName) }
    var userCityDraft by remember(settings.userCity) { mutableStateOf(settings.userCity) }
    var customTitleDraft by remember(etiquette.honorific) { mutableStateOf(etiquette.honorific) }
    var promptDraft by remember(settings.customMasterPrompt) {
        mutableStateOf(settings.customMasterPrompt)
    }

    val livePreview = remember(
        behavior,
        etiquette.honorific,
        settings.customMasterPrompt,
        settings.applyCustomPromptEnabled,
    ) {
        VyomBehaviorCompiler.buildLivePreview(
            behavior = behavior,
            honorific = RespectEtiquetteEngine.effectiveHonorific(etiquette),
            customBehaviorPrompt = settings.customMasterPrompt,
            applyCustomPrompt = settings.applyCustomPromptEnabled,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.behavior_live_preview_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        text = "${behavior.effectiveAssistantName} · ${behavior.personaPreset.shortBadge} · ${behavior.replyLanguage.shortBadge} · ${behavior.replyLength.shortBadge}",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        color = palette.accent,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.container.copy(alpha = 0.62f))
                        .border(1.dp, palette.accentBorderSoft, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("behavior_preview_banner"),
                ) {
                    Text(
                        text = livePreview,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.accent,
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.behavior_identity_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = assistantNameDraft,
                        onValueChange = { if (it.length <= 24) assistantNameDraft = it },
                        label = { Text(stringResource(R.string.behavior_assistant_name_label)) },
                        placeholder = { Text(stringResource(R.string.behavior_assistant_name_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("behavior_assistant_name_input"),
                    )
                    Button(
                        onClick = { viewModel.setAssistantName(assistantNameDraft) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("behavior_assistant_name_save"),
                    ) {
                        Text(
                            text = stringResource(R.string.behavior_save_short_btn),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = userNameDraft,
                        onValueChange = { userNameDraft = it },
                        label = { Text(stringResource(R.string.persona_name_label)) },
                        placeholder = { Text(stringResource(R.string.persona_name_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("behavior_user_name_input"),
                    )
                    OutlinedTextField(
                        value = userCityDraft,
                        onValueChange = { userCityDraft = it },
                        label = { Text(stringResource(R.string.persona_city_label)) },
                        placeholder = { Text(stringResource(R.string.persona_city_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("behavior_user_city_input"),
                    )
                }

                Button(
                    onClick = {
                        viewModel.setUserName(userNameDraft)
                        viewModel.setUserCity(userCityDraft)
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("behavior_profile_save_btn"),
                ) {
                    Text(
                        text = stringResource(R.string.persona_save_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.3.sp),
                    )
                }

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))

                Text(
                    text = "HOW ${behavior.effectiveAssistantName.uppercase(Locale.US)} ADDRESSES YOU",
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
                            tag = "behavior_honorific_${title.lowercase(Locale.US).replace("'", "")}",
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
                        label = { Text("Custom honorific") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("behavior_custom_honorific_input"),
                    )
                    Button(
                        onClick = { viewModel.setEtiquetteHonorific(customTitleDraft) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("behavior_custom_honorific_save"),
                    ) {
                        Text(
                            text = "SET",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RespectLevel.entries.forEach { level ->
                        HudSelectChip(
                            label = level.label,
                            selected = etiquette.respectLevel == level,
                            onClick = { viewModel.setEtiquetteRespectLevel(level) },
                            tag = "behavior_respect_${level.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.behavior_personality_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BehaviorPersonaPreset.entries.forEach { preset ->
                    val selected = behavior.personaPreset == preset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else BorderSubtle,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { viewModel.setBehaviorPersonaPreset(preset) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("behavior_preset_${preset.name.lowercase(Locale.US)}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) palette.accent else TextBody,
                            )
                            Text(
                                text = preset.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) palette.primary else VoidBlack)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = preset.shortBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                ),
                                color = if (selected) VoidBlack else TextMuted,
                            )
                        }
                    }
                }

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))

                Text(
                    text = stringResource(R.string.behavior_language_title).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BehaviorLanguageMode.entries.forEach { mode ->
                        HudSelectChip(
                            label = mode.label,
                            selected = behavior.replyLanguage == mode,
                            onClick = { viewModel.setBehaviorReplyLanguage(mode) },
                            tag = "behavior_lang_${mode.name.lowercase(Locale.US)}",
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.behavior_length_title).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BehaviorLengthMode.entries.forEach { len ->
                        HudSelectChip(
                            label = len.label,
                            selected = behavior.replyLength == len,
                            onClick = { viewModel.setBehaviorReplyLength(len) },
                            tag = "behavior_length_${len.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.behavior_execution_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.behavior_action_first_title),
                    subtitle = stringResource(R.string.behavior_action_first_desc),
                    checked = behavior.actionFirstEnabled,
                    onCheckedChange = viewModel::setBehaviorActionFirstEnabled,
                    tag = "behavior_action_first_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.behavior_auto_agent_title),
                    subtitle = stringResource(R.string.behavior_auto_agent_desc),
                    checked = behavior.autoExecuteAppTasksViaAgent,
                    onCheckedChange = viewModel::setBehaviorAutoAgentAppTasks,
                    tag = "behavior_auto_agent_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.behavior_silent_alarms_title),
                    subtitle = stringResource(R.string.behavior_silent_alarms_desc),
                    checked = behavior.silentBackgroundAlarms,
                    onCheckedChange = viewModel::setBehaviorSilentBackgroundAlarms,
                    tag = "behavior_silent_alarms_switch",
                )
            }
        }

        HudSectionLabel(stringResource(R.string.behavior_custom_rules_section))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = "Apply Custom Behavior Rules",
                    subtitle = "Inject your custom prompt into every Voice, Chat, Live Screen Share & Agent request.",
                    checked = settings.applyCustomPromptEnabled,
                    onCheckedChange = viewModel::setApplyCustomPromptEnabled,
                    tag = "behavior_prompt_toggle_switch",
                )

                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { if (it.length <= CustomMasterPromptHelper.MAX_CHARS) promptDraft = it },
                    label = { Text("Custom Behavior Instructions") },
                    placeholder = { Text("e.g., Hinglish me bol, hamesha kaam seedha kar, link mat bhej.") },
                    minLines = 3,
                    maxLines = 6,
                    colors = hudTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("behavior_prompt_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${promptDraft.length} / ${CustomMasterPromptHelper.MAX_CHARS}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = if (promptDraft == settings.customMasterPrompt) "Synced" else "Unsaved edits",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (promptDraft == settings.customMasterPrompt) palette.accent else palette.primary,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VyomBehaviorCompiler.STARTER_BEHAVIOR_CHIPS.forEachIndexed { idx, chip ->
                        Surface(
                            onClick = { promptDraft = CustomMasterPromptHelper.appendChip(promptDraft, chip) },
                            shape = CircleShape,
                            color = MutedDark,
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("behavior_chip_$idx"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = chip.removeSuffix("."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextBody,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { viewModel.setCustomMasterPrompt(promptDraft) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("behavior_prompt_save_btn"),
                    ) {
                        Text(
                            text = "SAVE BEHAVIOR",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            promptDraft = ""
                            viewModel.resetCustomMasterPrompt()
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("behavior_prompt_reset_btn"),
                    ) {
                        Text(
                            text = "RESET",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenPersonaMemory,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.borderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("behavior_open_persona_rules_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.behavior_open_persona_rules_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.1.sp),
                    )
                }
            }
        }
    }
}
