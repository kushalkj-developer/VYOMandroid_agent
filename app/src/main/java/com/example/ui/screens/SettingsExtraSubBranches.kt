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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.R
import com.example.macro.MacroSpecialMatcher
import com.example.macro.MacroStep
import com.example.macro.MacroStepTimeoutPreset
import com.example.macro.MacroStepType
import com.example.system.AmbientContextTriggerRule
import com.example.system.AmbientTriggerType
import com.example.system.JarvisWidgetProvider
import com.example.system.NfcContextTriggerEngine
import com.example.system.NotificationContextFilter
import com.example.system.RoutineAction
import com.example.system.WeatherNavigationClient
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutinesSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    var titleDraft by remember { mutableStateOf("") }
    var triggerDraft by remember { mutableStateOf("") }
    var selectedActions by remember { mutableStateOf(setOf(RoutineAction.DAILY_BRIEFING)) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.branch_routines_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.routines_toggle_title),
                    subtitle = stringResource(R.string.routines_toggle_desc),
                    checked = state.settings.routinesEnabled,
                    onCheckedChange = viewModel::setRoutinesEnabled,
                    tag = "routines_enabled_switch",
                )

                if (state.routines.isEmpty()) {
                    Text(
                        text = stringResource(R.string.routines_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    state.routines.forEachIndexed { idx, routine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = routine.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextBody,
                                )
                                Text(
                                    text = "Say “${routine.triggerPhrase}” · " +
                                        routine.actions.joinToString(", ") { it.shortTag },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    color = TextMuted,
                                )
                            }

                            IconButton(
                                onClick = { viewModel.runRoutineById(routine.id) },
                                modifier = Modifier.testTag("run_routine_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.routines_run_btn),
                                    tint = LocalOrbPalette.current.accent,
                                )
                            }

                            Switch(
                                checked = routine.enabled,
                                onCheckedChange = { enabled ->
                                    viewModel.toggleRoutineEnabled(routine.id, enabled)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VoidBlack,
                                    checkedTrackColor = LocalOrbPalette.current.primary,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = VoidBlack,
                                ),
                                modifier = Modifier.testTag("toggle_routine_$idx"),
                            )

                            IconButton(
                                onClick = { viewModel.deleteRoutine(routine.id) },
                                modifier = Modifier.testTag("delete_routine_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.transcript_clear_desc),
                                    tint = TextDim,
                                )
                            }
                        }
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.routines_builder_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    placeholder = { Text(stringResource(R.string.routines_title_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("routine_title_input"),
                )
                OutlinedTextField(
                    value = triggerDraft,
                    onValueChange = { triggerDraft = it },
                    placeholder = { Text(stringResource(R.string.routines_trigger_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("routine_trigger_input"),
                )
                Text(
                    text = stringResource(R.string.routines_actions_label).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextDim,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RoutineAction.entries.forEach { action ->
                        val selected = action in selectedActions
                        HudSelectChip(
                            label = action.shortTag,
                            selected = selected,
                            onClick = {
                                selectedActions = if (selected && selectedActions.size > 1) {
                                    selectedActions - action
                                } else {
                                    selectedActions + action
                                }
                            },
                            tag = "routine_action_${action.name}",
                        )
                    }
                }

                Button(
                    onClick = {
                        val created = viewModel.addRoutine(titleDraft, triggerDraft, selectedActions.toList())
                        if (created != null) {
                            titleDraft = ""
                            triggerDraft = ""
                        }
                    },
                    enabled = titleDraft.isNotBlank() && triggerDraft.isNotBlank() && selectedActions.isNotEmpty(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("routine_save_button"),
                ) {
                    Text(
                        text = stringResource(R.string.routines_create_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.5.sp),
                    )
                }
            }
        }

        val palette = LocalOrbPalette.current
        val settings = state.settings
        var macroTitleDraft by remember { mutableStateOf("") }
        var macroTriggerDraft by remember { mutableStateOf("") }
        var macroAppDraft by remember { mutableStateOf("") }
        var stepTypeDraft by remember { mutableStateOf(MacroStepType.TAP_NODE) }
        var stepTargetDraft by remember { mutableStateOf("") }
        var stepValueDraft by remember { mutableStateOf("") }
        var draftSteps by remember { mutableStateOf<List<MacroStep>>(emptyList()) }

        HudSectionLabel(stringResource(R.string.macros_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.macros_whatsapp_title),
                    subtitle = stringResource(R.string.macros_whatsapp_desc),
                    checked = settings.whatsappMacroEnabled,
                    onCheckedChange = viewModel::setWhatsappMacroEnabled,
                    tag = "macro_whatsapp_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.macros_youtube_title),
                    subtitle = stringResource(R.string.macros_youtube_desc),
                    checked = settings.youtubeMacroEnabled,
                    onCheckedChange = viewModel::setYoutubeMacroEnabled,
                    tag = "macro_youtube_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.macros_generic_title),
                    subtitle = stringResource(R.string.macros_generic_desc),
                    checked = settings.genericAppSearchMacroEnabled,
                    onCheckedChange = viewModel::setGenericAppSearchMacroEnabled,
                    tag = "macro_generic_search_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.screen_ctrl_confirm_send_title),
                    subtitle = stringResource(R.string.screen_ctrl_confirm_send_desc),
                    checked = settings.confirmBeforeSending,
                    onCheckedChange = viewModel::setConfirmBeforeSending,
                    tag = "macro_confirm_send_switch",
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.macros_timeout_label),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val timeouts = listOf(
                            Triple(MacroStepTimeoutPreset.FAST, "Fast 4s", "macro_timeout_fast_chip"),
                            Triple(MacroStepTimeoutPreset.NORMAL, "Normal 6s", "macro_timeout_normal_chip"),
                            Triple(MacroStepTimeoutPreset.PATIENT, "Patient 10s", "macro_timeout_patient_chip"),
                        )
                        timeouts.forEach { (preset, label, tag) ->
                            HudSelectChip(
                                label = label,
                                selected = settings.macroStepTimeout == preset,
                                onClick = { viewModel.setMacroStepTimeout(preset) },
                                tag = tag,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (settings.customAppMacros.isEmpty()) {
                    Text(
                        text = stringResource(R.string.macros_custom_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    settings.customAppMacros.forEachIndexed { idx, macro ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = macro.title,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextBody,
                                )
                                Text(
                                    text = "“${macro.triggerPhrase}” · ${macro.targetAppName.ifBlank { "Any App" }} · ${macro.steps.size} steps",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    color = TextMuted,
                                )
                            }
                            IconButton(
                                onClick = { viewModel.runCustomAppMacroById(macro.id) },
                                modifier = Modifier.testTag("run_custom_macro_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.routines_run_btn),
                                    tint = palette.accent,
                                )
                            }
                            Switch(
                                checked = macro.enabled,
                                onCheckedChange = { enabled -> viewModel.toggleCustomAppMacro(macro.id, enabled) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VoidBlack,
                                    checkedTrackColor = palette.primary,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = VoidBlack,
                                ),
                                modifier = Modifier.testTag("toggle_custom_macro_$idx"),
                            )
                            IconButton(
                                onClick = { viewModel.deleteCustomAppMacro(macro.id) },
                                modifier = Modifier.testTag("delete_custom_macro_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.transcript_clear_desc),
                                    tint = TextDim,
                                )
                            }
                        }
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.macros_builder_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = macroTitleDraft,
                    onValueChange = { macroTitleDraft = it },
                    placeholder = { Text(stringResource(R.string.macros_title_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_macro_title_input"),
                )
                OutlinedTextField(
                    value = macroTriggerDraft,
                    onValueChange = { macroTriggerDraft = it },
                    placeholder = { Text(stringResource(R.string.macros_trigger_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_macro_trigger_input"),
                )
                OutlinedTextField(
                    value = macroAppDraft,
                    onValueChange = { macroAppDraft = it },
                    placeholder = { Text(stringResource(R.string.macros_app_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("custom_macro_app_input"),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val allowedStepTypes = listOf(
                        MacroStepType.TAP_NODE,
                        MacroStepType.TYPE_TEXT,
                        MacroStepType.SUBMIT_OR_SEND,
                        MacroStepType.SCROLL,
                        MacroStepType.CONFIRM_VOICE,
                        MacroStepType.DELAY,
                    )
                    allowedStepTypes.forEach { stepType ->
                        HudSelectChip(
                            label = stepType.shortLabel,
                            selected = stepTypeDraft == stepType,
                            onClick = { stepTypeDraft = stepType },
                            tag = "custom_macro_type_${stepType.name}",
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = stepTargetDraft,
                        onValueChange = { stepTargetDraft = it },
                        placeholder = { Text(stringResource(R.string.macros_step_target_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("custom_macro_step_target_input"),
                    )
                    OutlinedTextField(
                        value = stepValueDraft,
                        onValueChange = { stepValueDraft = it },
                        placeholder = { Text(stringResource(R.string.macros_step_value_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("custom_macro_step_value_input"),
                    )
                }

                OutlinedButton(
                    onClick = {
                        val special = if (stepTypeDraft == MacroStepType.TAP_NODE &&
                            stepTargetDraft.trim().equals("search", ignoreCase = true)
                        ) {
                            MacroSpecialMatcher.SEARCH_TRIGGER
                        } else {
                            MacroSpecialMatcher.NONE
                        }
                        val nextStep = MacroStep(
                            type = stepTypeDraft,
                            target = stepTargetDraft.trim(),
                            value = stepValueDraft.trim(),
                            stageLabel = stepTypeDraft.shortLabel,
                            specialMatcher = special,
                        )
                        draftSteps = draftSteps + nextStep
                        stepTargetDraft = ""
                        stepValueDraft = ""
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("custom_macro_add_step_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.macros_add_step_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                    )
                }

                if (draftSteps.isNotEmpty()) {
                    draftSteps.forEachIndexed { idx, step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MutedDark)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("custom_macro_step_$idx"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val detail = listOf(step.target, step.value).filter { it.isNotBlank() }.joinToString(" -> ")
                            Text(
                                text = "${idx + 1}. ${step.type.shortLabel}" + if (detail.isNotBlank()) " ($detail)" else "",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = TextBody,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val mutable = draftSteps.toMutableList()
                                        val tmp = mutable[idx - 1]
                                        mutable[idx - 1] = mutable[idx]
                                        mutable[idx] = tmp
                                        draftSteps = mutable
                                    }
                                },
                                enabled = idx > 0,
                                modifier = Modifier.testTag("custom_macro_step_up_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Move step up",
                                    tint = if (idx > 0) palette.accent else TextDim,
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (idx < draftSteps.lastIndex) {
                                        val mutable = draftSteps.toMutableList()
                                        val tmp = mutable[idx + 1]
                                        mutable[idx + 1] = mutable[idx]
                                        mutable[idx] = tmp
                                        draftSteps = mutable
                                    }
                                },
                                enabled = idx < draftSteps.lastIndex,
                                modifier = Modifier.testTag("custom_macro_step_down_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Move step down",
                                    tint = if (idx < draftSteps.lastIndex) palette.accent else TextDim,
                                )
                            }
                            IconButton(
                                onClick = { draftSteps = draftSteps.filterIndexed { i, _ -> i != idx } },
                                modifier = Modifier.testTag("custom_macro_step_remove_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.transcript_clear_desc),
                                    tint = TextDim,
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val created = viewModel.addCustomAppMacro(
                            title = macroTitleDraft,
                            triggerPhrase = macroTriggerDraft,
                            targetAppName = macroAppDraft,
                            steps = draftSteps,
                        )
                        if (created != null) {
                            macroTitleDraft = ""
                            macroTriggerDraft = ""
                            macroAppDraft = ""
                            draftSteps = emptyList()
                        }
                    },
                    enabled = macroTitleDraft.isNotBlank() && macroTriggerDraft.isNotBlank() && draftSteps.isNotEmpty(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("custom_macro_save_button"),
                ) {
                    Text(
                        text = stringResource(R.string.macros_save_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.5.sp),
                    )
                }
            }
        }

        val nfcContext = LocalContext.current
        val nfcAvailable = remember(nfcContext) { NfcContextTriggerEngine.isNfcHardwareAvailable(nfcContext) }
        var ambTitleDraft by remember { mutableStateOf("") }
        var ambTypeDraft by remember { mutableStateOf(AmbientTriggerType.CHARGER_CONNECTED) }
        var ambCommandDraft by remember { mutableStateOf("") }

        HudSectionLabel(stringResource(R.string.settings_nfc_triggers_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (nfcAvailable) {
                        "NFC Hardware Detected · Ready to read/write zio:// routine tags."
                    } else {
                        "NFC hardware unavailable on this device · Ambient Context triggers active."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent,
                )
                if (nfcAvailable) {
                    OutlinedButton(
                        onClick = {
                            viewModel.prepareNfcWrite(NfcContextTriggerEngine.buildStudyModeTagUri())
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, palette.accentBorderSoft),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("nfc_arm_study_tag_btn"),
                    ) {
                        Text(
                            text = if (state.pendingNfcWriteUri != null) {
                                "TAP NFC TAG NOW TO ARM (${state.pendingNfcWriteUri})"
                            } else {
                                "ARM STUDY GUARD NFC TAG (zio://mode/study)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AmbientTriggerType.entries.forEach { t ->
                        HudSelectChip(
                            label = t.label,
                            selected = ambTypeDraft == t,
                            onClick = { ambTypeDraft = t },
                            tag = "ambient_type_${t.name.lowercase(Locale.US)}",
                        )
                    }
                }
                OutlinedTextField(
                    value = ambTitleDraft,
                    onValueChange = { ambTitleDraft = it },
                    label = { Text("Trigger Name") },
                    placeholder = { Text("e.g., Car Bluetooth Briefing") },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("ambient_rule_title_input"),
                )
                OutlinedTextField(
                    value = ambCommandDraft,
                    onValueChange = { ambCommandDraft = it },
                    label = { Text("Routine or Command") },
                    placeholder = { Text("e.g., morning briefing or start study guard") },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("ambient_rule_command_input"),
                )
                Button(
                    onClick = {
                        viewModel.addAmbientTriggerRule(
                            AmbientContextTriggerRule(
                                title = ambTitleDraft.trim(),
                                triggerType = ambTypeDraft,
                                routineOrCommand = ambCommandDraft.trim(),
                            ),
                        )
                        ambTitleDraft = ""
                        ambCommandDraft = ""
                    },
                    enabled = ambTitleDraft.isNotBlank() && ambCommandDraft.isNotBlank(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ambient_rule_save_btn"),
                ) {
                    Text(
                        text = "ADD AMBIENT TRIGGER",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }
                state.ambientTriggerRules.forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.title, style = MaterialTheme.typography.bodyMedium, color = TextBody)
                            Text(
                                "${rule.triggerType.label} -> ${rule.routineOrCommand}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { viewModel.toggleAmbientTriggerRule(rule.id) },
                        )
                        IconButton(onClick = { viewModel.deleteAmbientTriggerRule(rule.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ambient trigger", tint = TextDim)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WeatherNavigationSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    var cityDraft by remember(state.settings.userCity) { mutableStateOf(state.settings.userCity) }
    var destDraft by remember { mutableStateOf("") }
    var commuteDraft by remember(state.settings.commuteDestination) { mutableStateOf(state.settings.commuteDestination) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.proactive_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.proactive_toggle_title),
                    subtitle = stringResource(R.string.proactive_toggle_desc),
                    checked = state.settings.proactiveContextEnabled,
                    onCheckedChange = viewModel::setProactiveContextEnabled,
                    tag = "proactive_context_switch",
                )

                OutlinedTextField(
                    value = commuteDraft,
                    onValueChange = { commuteDraft = it },
                    label = { Text(stringResource(R.string.proactive_commute_label)) },
                    placeholder = { Text(stringResource(R.string.proactive_commute_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("proactive_commute_input"),
                )

                val syncLabel = if (state.lastProactiveSyncMillis > 0L) {
                    val timeFmt = java.text.SimpleDateFormat("h:mm a", Locale.US)
                        .format(java.util.Date(state.lastProactiveSyncMillis))
                    stringResource(R.string.proactive_last_sync_fmt, timeFmt)
                } else {
                    stringResource(R.string.proactive_never_synced)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedDark)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = syncLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalOrbPalette.current.accent,
                        modifier = Modifier.testTag("proactive_sync_status"),
                    )
                    if (state.commuteStatusSummary.isNotBlank()) {
                        Text(
                            text = state.commuteStatusSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                        )
                    }
                    if (state.cachedDailyBriefing.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.proactive_cached_briefing_label)}: ${state.cachedDailyBriefing}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }

                Button(
                    onClick = {
                        viewModel.setUserCity(cityDraft)
                        viewModel.setCommuteDestination(commuteDraft)
                        viewModel.triggerProactivePrefetchNow()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("proactive_prefetch_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.proactive_save_sync_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.branch_weather_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.weather_toggle_title),
                    subtitle = stringResource(R.string.weather_toggle_desc),
                    checked = state.settings.weatherEnabled,
                    onCheckedChange = viewModel::setWeatherEnabled,
                    tag = "weather_enabled_switch",
                )

                OutlinedTextField(
                    value = cityDraft,
                    onValueChange = { cityDraft = it },
                    label = { Text(stringResource(R.string.persona_city_label)) },
                    placeholder = { Text(stringResource(R.string.persona_city_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("weather_city_input"),
                )

                val snap = state.weatherSnapshot
                if (snap != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${snap.cityDisplay} · ${snap.temperatureC}°C",
                            style = MaterialTheme.typography.titleMedium,
                            color = LocalOrbPalette.current.accent,
                        )
                        Text(
                            text = "${snap.conditionText} · Feels ${snap.feelsLikeC}°C · " +
                                "H ${snap.highC}° / L ${snap.lowC}° · Wind ${snap.windKmh} km/h",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                        )
                    }
                } else if (!state.weatherError.isNullOrBlank()) {
                    Text(
                        text = state.weatherError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DestructiveRed,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.weather_city_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }

                Button(
                    onClick = {
                        viewModel.setUserCity(cityDraft)
                        viewModel.refreshWeather(cityDraft, speakResult = false)
                    },
                    enabled = !state.weatherLoading && cityDraft.isNotBlank(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("weather_refresh_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.weather_refresh_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.nav_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = destDraft,
                    onValueChange = { destDraft = it },
                    placeholder = { Text(stringResource(R.string.nav_dest_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("nav_destination_input"),
                )
                OutlinedButton(
                    onClick = { viewModel.openMapsNavigation(destDraft) },
                    enabled = destDraft.isNotBlank(),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, LocalOrbPalette.current.accentBorderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalOrbPalette.current.accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("nav_launch_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.nav_go_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }
            }
        }
    }
}

@Composable
fun NotificationsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNotificationAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val settings = state.settings
    val palette = LocalOrbPalette.current
    var busyContextDraft by remember(settings.busyContext) { mutableStateOf(settings.busyContext) }
    var urgentKeywordsDraft by remember(settings.urgentKeywords) { mutableStateOf(settings.urgentKeywords) }
    val digestSummary = remember(state.notifications, settings.busyModeEnabled, settings.busyContext, settings.urgentKeywords) {
        NotificationContextFilter.summarize(
            notifications = state.notifications,
            busyModeEnabled = settings.busyModeEnabled,
            busyContext = settings.busyContext,
            customUrgentKeywords = settings.urgentKeywords,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.notif_busy_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.notif_busy_toggle_title),
                    subtitle = stringResource(R.string.notif_busy_toggle_desc),
                    checked = settings.busyModeEnabled,
                    onCheckedChange = viewModel::setBusyModeEnabled,
                    tag = "notif_busy_mode_switch",
                )

                OutlinedTextField(
                    value = busyContextDraft,
                    onValueChange = { busyContextDraft = it },
                    label = { Text(stringResource(R.string.notif_busy_context_label)) },
                    placeholder = { Text(stringResource(R.string.notif_busy_context_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("notif_busy_context_input"),
                )

                OutlinedTextField(
                    value = urgentKeywordsDraft,
                    onValueChange = { urgentKeywordsDraft = it },
                    label = { Text(stringResource(R.string.notif_urgent_keywords_label)) },
                    placeholder = { Text(stringResource(R.string.notif_urgent_keywords_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("notif_urgent_keywords_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Button(
                        onClick = {
                            viewModel.setBusyContext(busyContextDraft)
                            viewModel.setUrgentKeywords(urgentKeywordsDraft)
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("notif_busy_save_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.notif_busy_save_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }

                    if (settings.busyModeEnabled && state.notifications.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.notif_digest_counts,
                                digestSummary.urgent.size,
                                digestSummary.silenced.size,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                            modifier = Modifier.testTag("notif_digest_counts_text"),
                        )
                    }
                }
            }
        }

        SmartAutoReplySettingsSection(state = state, viewModel = viewModel)

        EarbudReadoutSettingsSection(state = state, viewModel = viewModel)

        ReplyHistorySection(state = state, viewModel = viewModel)

        HudSectionLabel(stringResource(R.string.branch_notifications_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.notif_toggle_title),
                    subtitle = stringResource(R.string.notif_toggle_desc),
                    checked = state.settings.notificationReaderEnabled,
                    onCheckedChange = viewModel::setNotificationReaderEnabled,
                    tag = "notif_reader_switch",
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedDark)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .clickable { runCatching { context.startActivity(viewModel.buildNotificationAccessIntent()) } }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("notif_access_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = stringResource(R.string.notif_access_title),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = TextBody,
                        )
                        Text(
                            text = stringResource(R.string.notif_access_desc),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = TextMuted,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(
                                if (state.notificationAccessEnabled) R.string.notif_access_granted
                                else R.string.notif_access_enable,
                            ).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                            color = if (state.notificationAccessEnabled) LocalOrbPalette.current.accent else LocalOrbPalette.current.primary,
                        )
                        if (!state.notificationAccessEnabled) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = LocalOrbPalette.current.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { viewModel.readNotificationsCatchUp() },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("notif_read_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.notif_read_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.clearNotificationsFeed() },
                        enabled = state.notifications.isNotEmpty(),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("notif_clear_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.notif_clear_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                if (state.notifications.isEmpty()) {
                    Text(
                        text = stringResource(R.string.notif_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    state.notifications.take(8).forEach { item ->
                        val isUrgent = !settings.busyModeEnabled ||
                            NotificationContextFilter.isUrgent(item, settings.urgentKeywords)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MutedDark)
                                .border(
                                    width = 1.dp,
                                    color = if (settings.busyModeEnabled && isUrgent) palette.accentBorderSoft else BorderSubtle,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${item.appLabel} · ${item.title}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isUrgent) palette.accent else TextMuted,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                                )
                                if (settings.busyModeEnabled) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (isUrgent) palette.container else VoidBlack)
                                            .border(
                                                width = 1.dp,
                                                color = if (isUrgent) palette.primary else BorderSubtle,
                                                shape = RoundedCornerShape(4.dp),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (isUrgent) R.string.notif_badge_urgent else R.string.notif_badge_silenced,
                                            ),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                                            color = if (isUrgent) palette.primary else TextDim,
                                        )
                                    }
                                }
                            }
                            if (item.body.isNotBlank()) {
                                Text(
                                    text = item.body,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    color = if (isUrgent) TextBody else TextDim,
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
fun WidgetExportSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val context = LocalContext.current
    var widgetNotice by remember { mutableStateOf<String?>(null) }
    var exportNotice by remember { mutableStateOf<String?>(null) }
    var qcNameDraft by remember { mutableStateOf("") }
    var qcPhoneDraft by remember { mutableStateOf("") }
    val sentText = stringResource(R.string.widget_pin_sent)
    val unsupportedText = stringResource(R.string.widget_pin_unsupported)
    val emptyText = stringResource(R.string.export_empty_notice)

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact(),
    ) { uri ->
        if (uri != null) {
            val added = viewModel.addQuickCallContactFromUri(uri)
            widgetNotice = if (added) "Quick-Call contact added to Control Deck." else "Selected contact has no phone number."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.control_deck_widget_label))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.control_deck_widget_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
                Button(
                    onClick = {
                        val pinned = viewModel.requestPinControlDeckWidget()
                        widgetNotice = if (pinned) sentText else unsupportedText
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pin_control_deck_widget_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "PIN CONTROL DECK WIDGET",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }

                OutlinedButton(
                    onClick = { contactPickerLauncher.launch(null) },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, LocalOrbPalette.current.accentBorderSoft),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pick_quick_call_contact_btn"),
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("PICK QUICK-CALL CONTACT", style = MaterialTheme.typography.labelSmall)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qcNameDraft,
                        onValueChange = { qcNameDraft = it },
                        label = { Text("Name") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("qc_name_input"),
                    )
                    OutlinedTextField(
                        value = qcPhoneDraft,
                        onValueChange = { qcPhoneDraft = it },
                        label = { Text("Phone") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("qc_phone_input"),
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (viewModel.addManualQuickCallContact(qcNameDraft, qcPhoneDraft)) {
                            qcNameDraft = ""
                            qcPhoneDraft = ""
                        }
                    },
                    enabled = qcPhoneDraft.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("qc_add_manual_btn"),
                ) {
                    Text("ADD SPEED-DIAL CONTACT (${state.quickCallContacts.size}/6)", style = MaterialTheme.typography.labelSmall)
                }
                state.quickCallContacts.forEach { contact ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.name, style = MaterialTheme.typography.bodyMedium, color = TextBody)
                            Text(contact.phoneNumber, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        IconButton(onClick = { viewModel.removeQuickCallContact(contact.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove speed dial", tint = TextDim)
                        }
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.widget_pin_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.widget_pin_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
                Button(
                    onClick = {
                        val pinned = JarvisWidgetProvider.requestPinWidget(context)
                        widgetNotice = if (pinned) sentText else unsupportedText
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pin_widget_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Widgets, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.widget_pin_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }
                if (!widgetNotice.isNullOrBlank()) {
                    Text(
                        text = widgetNotice.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = LocalOrbPalette.current.accent,
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.export_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val text = state.savedNotes.joinToString("\n• ", prefix = "• ")
                        if (state.savedNotes.isEmpty()) {
                            exportNotice = emptyText
                        } else {
                            exportNotice = null
                            WeatherNavigationClient.shareText(context, "VYOM Memory Notes", text)
                        }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, LocalOrbPalette.current.accentBorderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalOrbPalette.current.accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_notes_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.export_notes_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (state.transcript.isBlank()) {
                            exportNotice = emptyText
                        } else {
                            exportNotice = null
                            WeatherNavigationClient.shareText(context, "VYOM Transcript", state.transcript)
                        }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_transcript_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.export_transcript_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                    )
                }

                if (!exportNotice.isNullOrBlank()) {
                    Text(
                        text = exportNotice.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = LocalOrbPalette.current.primary,
                    )
                }
            }
        }
    }
}
