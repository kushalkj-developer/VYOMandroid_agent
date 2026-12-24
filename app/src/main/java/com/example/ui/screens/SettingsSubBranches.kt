package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import android.provider.Settings
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.admin.ProtectedCommandAction
import com.example.system.ZioAppFunctionRegistry
import com.example.ui.components.DeviceAdminCard
import com.example.ui.components.HudTelemetry
import com.example.ui.components.TranscriptPanel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.accessibility.AgentCursorController
import com.example.accessibility.ScrollDistance
import com.example.ui.theme.VoidBlack
import com.example.voice.AssistantTone
import com.example.voice.TargetFps
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

enum class HubSection {
    CONSOLE,
    ACCESSIBILITY,
    CONNECTORS,
    SETTINGS,
}

enum class SettingsSubBranch {
    ROOT,
    CONNECTORS,
    VOICE_OUTPUT,
    WAKE_WORD,
    MOTION_GESTURES,
    PERSONA_MEMORY,
    ROUTINES,
    SKILLS_CONTROLS,
    VISION_MULTIMODAL,
    WEATHER_NAVIGATION,
    NOTIFICATIONS,
    APPEARANCE_AUDIO,
    DESKTOP_HANDOFF,
    WIDGET_EXPORT,
    DEVICE_ADMIN,
    PERFORMANCE_DIAGNOSTICS,
    GEMINI_API_ENGINE,
    CLOUD_SYNC,
    VYOM_HUB,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonaMemorySubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val settings = state.settings
    var nameDraft by remember(settings.userName) { mutableStateOf(settings.userName) }
    var cityDraft by remember(settings.userCity) { mutableStateOf(settings.userCity) }
    var noteDraft by remember { mutableStateOf("") }
    var relationLabelDraft by remember { mutableStateOf("") }
    var relationTargetDraft by remember { mutableStateOf("") }
    var episodicSearch by remember { mutableStateOf("") }
    var episodicManualDraft by remember { mutableStateOf("") }
    var editingMemory by remember { mutableStateOf<com.example.voice.EpisodicMemory?>(null) }
    var editingFactDraft by remember { mutableStateOf("") }
    val filteredEpisodic = remember(state.episodicMemories, episodicSearch) {
        com.example.voice.EpisodicMemoryEngine.search(episodicSearch, state.episodicMemories)
            .sortedWith(compareByDescending<com.example.voice.EpisodicMemory> { it.pinned }.thenByDescending { it.createdAtMillis })
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.branch_persona_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text(stringResource(R.string.persona_name_label)) },
                    placeholder = { Text(stringResource(R.string.persona_name_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("persona_name_input"),
                )

                OutlinedTextField(
                    value = cityDraft,
                    onValueChange = { cityDraft = it },
                    label = { Text(stringResource(R.string.persona_city_label)) },
                    placeholder = { Text(stringResource(R.string.persona_city_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("persona_city_input"),
                )

                Button(
                    onClick = {
                        viewModel.setUserName(nameDraft)
                        viewModel.setUserCity(cityDraft)
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("persona_save_button"),
                ) {
                    Text(
                        text = stringResource(R.string.persona_save_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.5.sp),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.persona_tone_title),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val tones = listOf(
                            Triple(AssistantTone.CONCISE, R.string.persona_tone_concise, "tone_concise_chip"),
                            Triple(AssistantTone.TECHNICAL, R.string.persona_tone_technical, "tone_technical_chip"),
                            Triple(AssistantTone.WITTY, R.string.persona_tone_witty, "tone_witty_chip"),
                        )
                        tones.forEach { (tone, labelRes, tag) ->
                            HudSelectChip(
                                label = stringResource(labelRes),
                                selected = settings.assistantTone == tone,
                                onClick = { viewModel.setAssistantTone(tone) },
                                tag = tag,
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Synced Voice Delivery Style",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = "Shared directly with Accessibility & Voice -> Voice Output & Speech.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        com.example.voice.VoiceStyleDeliveryEngine.BUILTIN_PRESETS.forEach { preset ->
                            HudSelectChip(
                                label = preset.name,
                                selected = settings.activePresetId == preset.id,
                                onClick = { viewModel.setActiveStylePreset(preset.id) },
                                tag = "persona_preset_${preset.id}",
                            )
                        }
                    }
                }
            }
        }

        RespectEtiquetteSettingsCard(state = state, viewModel = viewModel)

        HudSectionLabel(stringResource(R.string.relationships_section_title))
        HudGlassCard {
            val palette = LocalOrbPalette.current
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.relationships_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = relationLabelDraft,
                        onValueChange = { relationLabelDraft = it },
                        placeholder = { Text(stringResource(R.string.relationships_label_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(0.95f).testTag("relationship_label_input"),
                    )
                    OutlinedTextField(
                        value = relationTargetDraft,
                        onValueChange = { relationTargetDraft = it },
                        placeholder = { Text(stringResource(R.string.relationships_target_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1.1f).testTag("relationship_target_input"),
                    )
                    Button(
                        onClick = {
                            if (viewModel.addRelationship(relationLabelDraft, relationTargetDraft)) {
                                relationLabelDraft = ""
                                relationTargetDraft = ""
                            }
                        },
                        enabled = relationLabelDraft.isNotBlank() && relationTargetDraft.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("relationship_add_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.relationships_add_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.1.sp),
                        )
                    }
                }
                if (settings.relationships.isEmpty()) {
                    Text(
                        text = stringResource(R.string.relationships_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    settings.relationships.entries.forEach { (rel, target) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MutedDark)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "$rel -> $target",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextBody,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { viewModel.removeRelationship(rel) },
                                modifier = Modifier.testTag("delete_relationship_$rel"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.relationships_remove_cd),
                                    tint = TextDim,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.memory_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        placeholder = { Text(stringResource(R.string.memory_input_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("memory_note_input"),
                    )
                    Button(
                        onClick = {
                            if (viewModel.addMemoryNote(noteDraft)) noteDraft = ""
                        },
                        enabled = noteDraft.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalOrbPalette.current.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("memory_add_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.memory_add_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                if (state.savedNotes.isEmpty()) {
                    Text(
                        text = stringResource(R.string.memory_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    state.savedNotes.forEachIndexed { index, note ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MutedDark)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextBody,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { viewModel.removeMemoryNote(index) },
                                modifier = Modifier.testTag("delete_note_$index"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.transcript_clear_desc),
                                    tint = TextDim,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.clearMemoryNotes() },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("memory_clear_all_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.memory_clear_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                        )
                    }
                }
            }
        }

        CustomMasterPromptCard(
            state = state,
            viewModel = viewModel,
        )

        HudSectionLabel("Saved Memories & Standing Rules")
        HudGlassCard {
            val palette = LocalOrbPalette.current
            StandingRulesTabHost(
                rules = state.standingRules,
                viewModel = viewModel,
            ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HudSettingToggleRow(
                    title = "Use Previous Chats & Memory",
                    subtitle = "Include saved personal facts and prior context in Gemini replies.",
                    checked = settings.usePreviousChatsAndMemory,
                    onCheckedChange = viewModel::setUsePreviousChatsAndMemory,
                    tag = "episodic_memory_switch",
                )
                HudSettingToggleRow(
                    title = "Auto-Learn Facts From Chats",
                    subtitle = "Automatically extract durable non-sensitive facts after each turn.",
                    checked = settings.autoLearnFactsFromChats,
                    onCheckedChange = viewModel::setAutoLearnFactsFromChats,
                    tag = "memory_auto_learn_switch",
                )
                HudSettingToggleRow(
                    title = "Continue Last Chat on Open",
                    subtitle = "Reload your active conversation thread when opening or waking VYOM.",
                    checked = settings.continueLastChatOnOpen,
                    onCheckedChange = viewModel::setContinueLastChatOnOpen,
                    tag = "memory_continue_last_switch",
                )
                HudSettingToggleRow(
                    title = "Cross-Chat Memory",
                    subtitle = "Reference a short digest of your last 3 archived sessions.",
                    checked = settings.crossChatMemoryEnabled,
                    onCheckedChange = viewModel::setCrossChatMemoryEnabled,
                    tag = "memory_cross_chat_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = episodicManualDraft,
                        onValueChange = { episodicManualDraft = it },
                        placeholder = { Text(stringResource(R.string.episodic_add_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.weight(1f).testTag("episodic_add_input"),
                    )
                    Button(
                        onClick = {
                            if (viewModel.addManualEpisodicMemory(episodicManualDraft)) {
                                episodicManualDraft = ""
                            }
                        },
                        enabled = episodicManualDraft.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("episodic_add_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.episodic_add_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                OutlinedTextField(
                    value = episodicSearch,
                    onValueChange = { episodicSearch = it },
                    placeholder = { Text("Search Memory Vault…") },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    trailingIcon = if (episodicSearch.isNotEmpty()) {
                        {
                            IconButton(onClick = { episodicSearch = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.transcript_clear_desc),
                                    tint = TextDim,
                                )
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth().testTag("episodic_search_input"),
                )

                if (state.episodicMemories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.episodic_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else if (filteredEpisodic.isEmpty()) {
                    Text(
                        text = stringResource(R.string.episodic_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    filteredEpisodic.take(30).forEach { mem ->
                        val vaultLabel = com.example.voice.MemoryContradictionEngine
                            .mapToVaultCategory(mem)
                            .label
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(
                                    1.dp,
                                    if (mem.pinned) palette.accent.copy(alpha = 0.7f) else BorderSubtle,
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = vaultLabel.uppercase(Locale.US),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            letterSpacing = 1.2.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = palette.accent,
                                    )
                                    if (mem.pinned) {
                                        Text(
                                            text = "PINNED",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.sp,
                                                letterSpacing = 1.0.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = palette.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = mem.fact,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBody,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.togglePinEpisodicMemory(mem.id) },
                                    modifier = Modifier.testTag("pin_episodic_${mem.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (mem.pinned) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = if (mem.pinned) "Unpin memory" else "Pin memory",
                                        tint = if (mem.pinned) palette.primary else TextDim,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingMemory = mem
                                        editingFactDraft = mem.fact
                                    },
                                    modifier = Modifier.testTag("edit_episodic_${mem.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit memory",
                                        tint = TextDim,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteEpisodicMemory(mem.id) },
                                    modifier = Modifier.testTag("delete_episodic_${mem.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = stringResource(R.string.episodic_delete_cd),
                                        tint = TextDim,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.clearEpisodicMemories() },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("episodic_clear_all_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.episodic_clear_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                        )
                    }
                }
            }
            }
        }

        editingMemory?.let { target ->
            AlertDialog(
                onDismissRequest = { editingMemory = null },
                containerColor = com.example.ui.theme.CardDark,
                titleContentColor = Color.White,
                textContentColor = TextBody,
                title = { Text("Edit Memory") },
                text = {
                    OutlinedTextField(
                        value = editingFactDraft,
                        onValueChange = { editingFactDraft = it },
                        singleLine = false,
                        maxLines = 4,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("edit_episodic_input"),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (viewModel.editEpisodicMemory(target.id, editingFactDraft)) {
                                editingMemory = null
                            }
                        },
                        modifier = Modifier.testTag("edit_episodic_save_btn"),
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingMemory = null }) {
                        Text("Cancel")
                    }
                },
            )
        }
    }
}

@Composable
fun SkillsControlsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)
    val palette = LocalOrbPalette.current
    val s = state.settings

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.branch_skills_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_launcher_title),
                    subtitle = stringResource(R.string.skill_launcher_desc, state.indexedAppCount),
                    checked = s.appLauncherEnabled,
                    onCheckedChange = viewModel::setAppLauncherEnabled,
                    tag = "skill_launcher_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_timers_title),
                    subtitle = stringResource(R.string.skill_timers_desc),
                    checked = s.alarmsTimersEnabled,
                    onCheckedChange = viewModel::setAlarmsTimersEnabled,
                    tag = "skill_timers_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_media_title),
                    subtitle = stringResource(R.string.skill_media_desc),
                    checked = s.mediaControlsEnabled,
                    onCheckedChange = viewModel::setMediaControlsEnabled,
                    tag = "skill_media_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_briefing_title),
                    subtitle = stringResource(R.string.skill_briefing_desc),
                    checked = s.dailyBriefingEnabled,
                    onCheckedChange = viewModel::setDailyBriefingEnabled,
                    tag = "skill_briefing_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_clipboard_title),
                    subtitle = stringResource(R.string.skill_clipboard_desc),
                    checked = s.smartClipboardEnabled,
                    onCheckedChange = viewModel::setSmartClipboardEnabled,
                    tag = "skill_clipboard_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_calls_messages_title),
                    subtitle = stringResource(R.string.skill_calls_messages_desc),
                    checked = s.callsMessagesEnabled,
                    onCheckedChange = viewModel::setCallsMessagesEnabled,
                    tag = "skill_calls_messages_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.skill_smart_home_title),
                    subtitle = stringResource(R.string.skill_smart_home_desc),
                    checked = s.smartHomeActionsEnabled,
                    onCheckedChange = viewModel::setSmartHomeActionsEnabled,
                    tag = "skill_smart_home_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { viewModel.runClipboardAction("explain") },
                        enabled = s.smartClipboardEnabled,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("clipboard_explain_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.clipboard_explain_btn),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.runClipboardAction("translate") },
                        enabled = s.smartClipboardEnabled,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("clipboard_translate_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.clipboard_translate_btn),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.runClipboardAction("save") },
                        enabled = s.smartClipboardEnabled,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("clipboard_save_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.clipboard_save_btn),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                            maxLines = 1,
                        )
                    }
                }

                Button(
                    onClick = { viewModel.runDailyBriefing() },
                    enabled = s.dailyBriefingEnabled,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("run_briefing_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.WbSunny, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.skill_briefing_run_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.5.sp),
                    )
                }

                if (state.shoppingList.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MutedDark)
                            .border(1.dp, palette.borderSoft, RoundedCornerShape(8.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${stringResource(R.string.shopping_section_title)} (${state.shoppingList.size})",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = palette.accent,
                        )
                        Text(
                            text = state.shoppingList.joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                        )
                        OutlinedButton(
                            onClick = { viewModel.clearShoppingList() },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("shopping_list_clear_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.shopping_clear_btn).uppercase(Locale.US),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MutedDark)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.skill_tile_title),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.accent,
                    )
                    Text(
                        text = stringResource(R.string.skill_tile_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(VoidBlack.copy(alpha = 0.55f))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.skills_guide_title).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primary.copy(alpha = 0.85f),
                    )
                    Text(
                        text = stringResource(R.string.skills_guide_list),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextMuted,
                    )
                }
            }
        }

        val screenContext = LocalContext.current
        HudSectionLabel(stringResource(R.string.default_assistant_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.default_assistant_card_title),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                        Text(
                            text = stringResource(R.string.default_assistant_card_desc),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = TextMuted,
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val intent = try {
                            viewModel.buildDefaultAssistantSettingsIntent()
                        } catch (_: Exception) {
                            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                        }
                        screenContext.startActivity(intent)
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("default_assistant_settings_button"),
                ) {
                    Text(
                        text = stringResource(R.string.default_assistant_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                        ),
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.screen_ctrl_section_title))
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
                            val intent = try {
                                viewModel.buildAccessibilitySettingsIntent()
                            } catch (_: Exception) {
                                android.content.Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            }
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(VoidBlack.copy(alpha = 0.55f))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.screen_ctrl_commands_hint),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextMuted,
                    )
                }

                val builtInActiveCount = listOf(
                    s.whatsappMacroEnabled,
                    s.youtubeMacroEnabled,
                    s.genericAppSearchMacroEnabled,
                ).count { it }
                val customActiveCount = s.customAppMacros.count { it.enabled }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedDark)
                        .border(1.dp, palette.accentBorderSoft, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                        .testTag("skills_app_macros_summary_card"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.macros_skills_link_title),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.accent,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = s.macroStepTimeout.label.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 1.0.sp,
                            ),
                            color = palette.primary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.macros_skills_link_desc),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextMuted,
                    )
                    Text(
                        text = "$builtInActiveCount/3 built-in · $customActiveCount custom macros · Configure in Core Settings -> Custom Voice Routines",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = TextBody,
                    )
                }
            }
        }

        HudSectionLabel("UNIVERSAL VISION AGENT")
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
                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                        modifier = Modifier.fillMaxWidth().testTag("vision_agent_max_steps_slider"),
                    )
                }
                HudSettingToggleRow(
                    title = "Confirm High-Risk Actions",
                    subtitle = "Pause and require confirmation before pay, buy, send, delete, or transfer actions",
                    checked = s.universalVisionAgentConfirmHighRisk,
                    onCheckedChange = viewModel::setUniversalVisionAgentConfirmHighRisk,
                    tag = "universal_vision_agent_confirm_switch",
                )
                Text(
                    text = "Blocked Sensitive Apps: ${s.universalVisionAgentBlockedPackages.size} protected packages (Banking, UPI, Authenticators)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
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

@Composable
fun VisionMultimodalSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val palette = LocalOrbPalette.current
    var visionPrompt by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.analyzePhoto(uri, visionPrompt)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { captured ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (captured && uri != null) {
            viewModel.analyzePhoto(uri, visionPrompt)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.branch_vision_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.vision_toggle_title),
                    subtitle = stringResource(R.string.vision_toggle_desc),
                    checked = state.settings.visionEnabled,
                    onCheckedChange = viewModel::setVisionEnabled,
                    tag = "vision_enabled_switch",
                )

                OutlinedTextField(
                    value = visionPrompt,
                    onValueChange = { visionPrompt = it },
                    label = { Text(stringResource(R.string.vision_prompt_label)) },
                    placeholder = { Text(stringResource(R.string.vision_prompt_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("vision_prompt_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = state.settings.visionEnabled,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("vision_pick_photo_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.vision_pick_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val uri = viewModel.createCameraCaptureUri()
                            if (uri != null) {
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            }
                        },
                        enabled = state.settings.visionEnabled,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, palette.accentBorderSoft),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("vision_camera_scan_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.vision_camera_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.vision_privacy_note),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
fun DeviceAdminSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onActivateAdmin: () -> Unit,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.settings_section_device_admin))
        DeviceAdminCard(
            snapshot = state.securitySnapshot,
            voiceLockEnabled = state.settings.voiceLockEnabled,
            intrusionBriefingEnabled = state.settings.intrusionBriefingEnabled,
            allowOnLockScreen = state.settings.allowOnLockScreen,
            allowCallsMessagesOnLockScreen = state.settings.allowCallsMessagesOnLockScreen,
            onActivateAdmin = onActivateAdmin,
            onDeactivateAdmin = { viewModel.deactivateDeviceAdmin() },
            onOpenSystemSecurity = { runCatching { context.startActivity(viewModel.buildDeviceAdminSettingsIntent()) } },
            onUpgradeLock = { runCatching { context.startActivity(viewModel.buildUpgradeLockIntent()) } },
            onLockNow = { viewModel.lockDeviceManually() },
            onClearIntrusionLog = { viewModel.clearIntrusionLog() },
            onToggleTorch = { viewModel.toggleTorchManually() },
            onVoiceLockChanged = viewModel::setVoiceLockEnabled,
            onIntrusionBriefingChanged = viewModel::setIntrusionBriefingEnabled,
            onAllowOnLockScreenChanged = viewModel::setAllowOnLockScreen,
            onAllowCallsMessagesOnLockScreenChanged = viewModel::setAllowCallsMessagesOnLockScreen,
        )

        HudSectionLabel(stringResource(R.string.settings_biometric_guard_title))
        HudGlassCard {
            val bioConfig = state.settings.biometricGuardConfig
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_biometric_guard_title),
                    subtitle = "Require fingerprint, face, or device PIN before destructive or high-impact voice commands.",
                    checked = bioConfig.masterEnabled,
                    onCheckedChange = viewModel::setBiometricGuardEnabled,
                    tag = "biometric_guard_master_switch",
                )
                ProtectedCommandAction.entries.forEach { action ->
                    HudSettingToggleRow(
                        title = action.label,
                        subtitle = if (bioConfig.isProtected(action)) "Verification required" else "Runs immediately",
                        checked = bioConfig.protectedActions.contains(action),
                        onCheckedChange = { enabled ->
                            viewModel.setBiometricGuardAction(action, enabled)
                        },
                        tag = "biometric_action_${action.name.lowercase(Locale.US)}",
                    )
                }
            }
        }
    }
}

@Composable
fun PerformanceDiagnosticsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)
    val settings = state.settings

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.settings_section_performance))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.settings_fps_label),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextBody,
                    )
                    Text(
                        text = stringResource(R.string.settings_fps_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HudSelectChip(
                        label = stringResource(R.string.settings_fps_60).uppercase(Locale.US),
                        selected = settings.targetFps == TargetFps.FPS_60,
                        onClick = { viewModel.setTargetFps(TargetFps.FPS_60) },
                        tag = "fps_60_chip",
                        modifier = Modifier.weight(1f),
                    )
                    HudSelectChip(
                        label = stringResource(R.string.settings_fps_30).uppercase(Locale.US),
                        selected = settings.targetFps == TargetFps.FPS_30,
                        onClick = { viewModel.setTargetFps(TargetFps.FPS_30) },
                        tag = "fps_30_chip",
                        modifier = Modifier.weight(1f),
                    )
                }

                HudSettingToggleRow(
                    title = stringResource(R.string.settings_high_detail_label),
                    subtitle = stringResource(R.string.settings_high_detail_desc),
                    checked = settings.highDetailOrb,
                    onCheckedChange = viewModel::setHighDetailOrb,
                    tag = "high_detail_switch",
                )
            }
        }

        HudSectionLabel(stringResource(R.string.settings_section_voice))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.settings_demo_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
                OutlinedButton(
                    onClick = {
                        if (state.isSimulating) viewModel.stop() else viewModel.startSimulated()
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, LocalOrbPalette.current.accentBorderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (state.isSimulating) LocalOrbPalette.current.accent.copy(alpha = 0.14f) else Color.Transparent,
                        contentColor = LocalOrbPalette.current.accent,
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("simulate_toggle_button"),
                ) {
                    Icon(imageVector = Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (state.isSimulating) R.string.btn_stop_demo else R.string.btn_demo_signal,
                        ).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.8.sp),
                    )
                }
            }
        }

        HudSectionLabel(stringResource(R.string.settings_section_home_layout))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_show_waveform),
                    subtitle = stringResource(R.string.settings_show_waveform_desc),
                    checked = settings.showWaveformOnHome,
                    onCheckedChange = viewModel::setShowWaveformOnHome,
                    tag = "show_waveform_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_show_telemetry),
                    subtitle = stringResource(R.string.settings_show_telemetry_desc),
                    checked = settings.showTelemetryOnHome,
                    onCheckedChange = viewModel::setShowTelemetryOnHome,
                    tag = "show_telemetry_switch",
                )
                HudSettingToggleRow(
                    title = stringResource(R.string.settings_show_transcript),
                    subtitle = stringResource(R.string.settings_show_transcript_desc),
                    checked = settings.showTranscriptOnHome,
                    onCheckedChange = viewModel::setShowTranscriptOnHome,
                    tag = "show_transcript_switch",
                )
            }
        }

        HudSectionLabel(stringResource(R.string.settings_section_telemetry))
        HudTelemetry(
            status = state.status,
            liveAudioLevel = viewModel.liveAudioLevel,
            isListening = state.isListening,
        )

        HudSectionLabel(stringResource(R.string.settings_section_transcript))
        TranscriptPanel(
            transcript = state.transcript,
            interim = state.interim,
            speechSupported = state.speechSupported,
            onClear = viewModel::clearTranscript,
        )

        HudSectionLabel("On-Device AI & AppFunctions")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Local Engine: ${state.onDeviceAiStatus.availability.name} — ${state.onDeviceAiStatus.detail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalOrbPalette.current.accent,
                    modifier = Modifier.testTag("ondevice_ai_status_text"),
                )
                OutlinedButton(
                    onClick = viewModel::refreshOnDeviceAiStatus,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("refresh_ondevice_ai_button"),
                ) {
                    Text(
                        text = "REFRESH ON-DEVICE AI PROBE",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                    )
                }
                Text(
                    text = "Registered AppFunctions (${ZioAppFunctionRegistry.getSchemas().size}): " +
                        ZioAppFunctionRegistry.getSchemas().joinToString(", ") { it.displayName },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.testTag("appfunctions_list_text"),
                )
                Text(
                    text = stringResource(
                        R.string.app_version_footer,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalOrbPalette.current.accent,
                    modifier = Modifier.testTag("diagnostics_version_tag"),
                )
            }
        }
    }
}
