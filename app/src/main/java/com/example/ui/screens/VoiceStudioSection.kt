package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VolumeMute
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.GeminiVoiceCatalog
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceGender
import com.example.voice.VoiceStyleDeliveryEngine
import com.example.voice.VoiceStylePreset
import com.example.voice.VoiceUiState
import java.util.Locale

private enum class StudioFilterChip(val label: String) {
    ALL("All"),
    FEMALE("Female"),
    MALE("Male"),
    GEMINI("Gemini Neural"),
    OFFLINE("Offline Phone"),
    FAVORITES("Favorites"),
}

private data class StudioVoiceCardModel(
    val id: String,
    val name: String,
    val gender: VoiceGender,
    val badgeTag: String,
    val subTag: String,
    val isOffline: Boolean,
    val isExtended: Boolean = false,
)

@Composable
fun VoiceStylePresetsCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val settings = state.settings
    val activePreset = VoiceStyleDeliveryEngine.findPreset(settings.activePresetId)
        ?: VoiceStyleDeliveryEngine.defaultPreset()

    HudSectionLabel("Tone, Emotion & Accent")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Active Delivery: ${activePreset.name}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent,
                    )
                    Text(
                        text = if (state.isWhisperModeActive) {
                            "Whisper stealth active · chimes silenced"
                        } else {
                            "Synced with Persona & Memory · Gemini voice: ${activePreset.recommendedGeminiVoice}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                if (state.isWhisperModeActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.container)
                            .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeMute,
                                contentDescription = "Whisper Mode active",
                                tint = palette.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "WHISPER",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VoiceStyleDeliveryEngine.BUILTIN_PRESETS.forEach { preset ->
                    val selected = settings.activePresetId == preset.id
                    Column(
                        modifier = Modifier
                            .width(214.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.container else MutedDark)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else BorderSubtle,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable { viewModel.setActiveStylePreset(preset.id) }
                            .padding(12.dp)
                            .testTag("style_preset_${preset.id}"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = preset.category.label.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 1.2.sp,
                                ),
                                color = if (selected) palette.accent else TextDim,
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Active preset",
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }

                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) palette.accent else TextBody,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Voice: ${preset.recommendedGeminiVoice} · ${preset.offlineLocale}",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = TextMuted,
                            maxLines = 1,
                        )
                        if (preset.muteHudChimes) {
                            Text(
                                text = "Vol ${(preset.volumeScale * 100).toInt()}% · Mutes SFX",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = palette.primary,
                            )
                        } else {
                            Text(
                                text = "Pitch ${String.format(Locale.US, "%.2fx", preset.offlinePitch)} · Speed ${String.format(Locale.US, "%.2fx", preset.offlineSpeed)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = TextDim,
                            )
                        }

                        OutlinedButton(
                            onClick = { viewModel.previewPreset(preset) },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (selected) palette.accent else BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = if (selected) palette.accent else TextBody),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("test_preset_${preset.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = "Test ${preset.name}",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "TEST PRESET",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                            )
                        }
                    }
                }
            }

            if (settings.activePresetId != VoiceStyleDeliveryEngine.defaultPreset().id) {
                TextButton(
                    onClick = viewModel::resetVoiceStyleToDefault,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("reset_voice_style_btn"),
                ) {
                    Text(
                        text = "RESET TO BRITISH BUTLER (DEFAULT)",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        color = palette.accent,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomStyleBuilderCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val settings = state.settings
    var accent by remember(settings.customAccent) { mutableStateOf(settings.customAccent) }
    var emotion by remember(settings.customEmotion) { mutableStateOf(settings.customEmotion) }
    var intensity by remember(settings.customIntensity) { mutableStateOf(settings.customIntensity) }
    var freeform by remember(settings.customFreeformPrompt) { mutableStateOf(settings.customFreeformPrompt) }

    val accents = listOf("Neutral", "British", "American", "Indian", "Australian", "Custom")
    val emotions = listOf("Normal", "Whisper", "Excited", "Calm", "Serious", "Playful")
    val intensityIndex = when (intensity) {
        "Subtle" -> 0f
        "Expressive" -> 2f
        else -> 1f
    }

    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    text = "Custom Tone & Accent Builder",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextBody,
                )
            }

            Text(text = "Accent", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accents.forEach { item ->
                    HudSelectChip(
                        label = item,
                        selected = accent.equals(item, ignoreCase = true),
                        onClick = { accent = item },
                        tag = "custom_accent_${item.lowercase(Locale.US)}",
                    )
                }
            }

            Text(text = "Emotion", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                emotions.forEach { item ->
                    HudSelectChip(
                        label = item,
                        selected = emotion.equals(item, ignoreCase = true),
                        onClick = { emotion = item },
                        tag = "custom_emotion_${item.lowercase(Locale.US)}",
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(text = "Delivery Intensity", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(text = intensity, style = MaterialTheme.typography.labelSmall, color = palette.accent)
                }
                Slider(
                    value = intensityIndex,
                    onValueChange = { v ->
                        intensity = when {
                            v < 0.5f -> "Subtle"
                            v > 1.5f -> "Expressive"
                            else -> "Balanced"
                        }
                    },
                    valueRange = 0f..2f,
                    steps = 1,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.primary,
                    ),
                    modifier = Modifier.testTag("custom_style_intensity_slider"),
                )
            }

            OutlinedTextField(
                value = freeform,
                onValueChange = { freeform = it },
                label = { Text("Freeform style prompt (optional)") },
                placeholder = { Text("e.g. Speak like a dramatic movie trailer narrator") },
                maxLines = 2,
                colors = hudTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("custom_style_freeform_input"),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.setCustomStyle(accent, emotion, intensity, freeform)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("apply_custom_style_btn"),
                ) {
                    Text(
                        text = "APPLY STYLE",
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                    )
                }
                OutlinedButton(
                    onClick = {
                        accent = "Neutral"
                        emotion = "Normal"
                        intensity = "Balanced"
                        freeform = ""
                        viewModel.setCustomStyle("Neutral", "Normal", "Balanced", "")
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("clear_custom_style_btn"),
                ) {
                    Text("CLEAR", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp))
                }
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            HudSettingToggleRow(
                title = "Auto-Whisper at Night",
                subtitle = "Quiet hours ${formatHour12(settings.autoWhisperStartHour)} – ${formatHour12(settings.autoWhisperEndHour)}. Automatically restores your preset in the morning.",
                checked = settings.autoWhisperAtNight,
                onCheckedChange = { enabled ->
                    viewModel.setAutoWhisperAtNight(enabled, settings.autoWhisperStartHour, settings.autoWhisperEndHour)
                },
                tag = "auto_whisper_night_switch",
            )

            if (settings.autoWhisperAtNight) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    NightHourStepper(
                        label = "Start",
                        hour = settings.autoWhisperStartHour,
                        onHourChange = { newH ->
                            viewModel.setAutoWhisperAtNight(true, newH, settings.autoWhisperEndHour)
                        },
                        modifier = Modifier.weight(1f),
                        tagPrefix = "whisper_start",
                    )
                    NightHourStepper(
                        label = "End",
                        hour = settings.autoWhisperEndHour,
                        onHourChange = { newH ->
                            viewModel.setAutoWhisperAtNight(true, settings.autoWhisperStartHour, newH)
                        },
                        modifier = Modifier.weight(1f),
                        tagPrefix = "whisper_end",
                    )
                }
            }
        }
    }
}

@Composable
private fun NightHourStepper(
    label: String,
    hour: Int,
    onHourChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MutedDark)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = { onHourChange((hour + 23) % 24) },
            modifier = Modifier.testTag("${tagPrefix}_minus"),
        ) {
            Text("-", style = MaterialTheme.typography.titleMedium, color = palette.accent)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextDim)
            Text(text = formatHour12(hour), style = MaterialTheme.typography.labelMedium, color = TextBody)
        }
        IconButton(
            onClick = { onHourChange((hour + 1) % 24) },
            modifier = Modifier.testTag("${tagPrefix}_plus"),
        ) {
            Text("+", style = MaterialTheme.typography.titleMedium, color = palette.accent)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceStudioLibraryCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val settings = state.settings
    var searchQuery by remember { mutableStateOf("") }
    var selectedChip by remember { mutableStateOf(StudioFilterChip.ALL) }
    var selectedAccentFilter by remember { mutableStateOf("All") }
    var previewingVoiceId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.status) {
        if (state.status != VoiceEngineStatus.SPEAKING && state.status != VoiceEngineStatus.THINKING) {
            previewingVoiceId = null
        }
    }

    val allVoices = remember(state.availableOfflineVoices, state.extendedGeminiVoices) {
        val prebuilt = GeminiVoiceCatalog.ALL_PREBUILT_VOICES.map {
            StudioVoiceCardModel(
                id = it.name,
                name = it.name,
                gender = it.gender,
                badgeTag = it.styleTag,
                subTag = "Gemini · ${it.pitchTag}",
                isOffline = false,
            )
        }
        val extended = state.extendedGeminiVoices.map {
            val g = when (it.gender.lowercase(Locale.US)) {
                "female" -> VoiceGender.FEMALE
                "male" -> VoiceGender.MALE
                else -> VoiceGender.NEUTRAL
            }
            StudioVoiceCardModel(
                id = it.name,
                name = it.name,
                gender = g,
                badgeTag = it.accent,
                subTag = "${it.languageCode} · Extended",
                isOffline = false,
                isExtended = true,
            )
        }
        val offline = state.availableOfflineVoices.map {
            StudioVoiceCardModel(
                id = it.id,
                name = it.label,
                gender = it.gender,
                badgeTag = it.localeTag,
                subTag = if (it.isNetworkRequired) "Phone TTS · Network" else "Phone TTS · Offline",
                isOffline = true,
            )
        }
        prebuilt + extended + offline
    }

    val accentFilters = remember(state.availableOfflineVoices, state.extendedGeminiVoices) {
        buildSet {
            add("All")
            add("Gemini")
            state.availableOfflineVoices.forEach { add(it.localeTag) }
            state.extendedGeminiVoices.forEach { add(it.languageCode) }
        }.toList().take(8)
    }

    val filteredVoices = remember(allVoices, searchQuery, selectedChip, selectedAccentFilter, settings.favoriteVoices) {
        val q = searchQuery.trim().lowercase(Locale.US)
        allVoices.filter { item ->
            val matchesChip = when (selectedChip) {
                StudioFilterChip.ALL -> true
                StudioFilterChip.FEMALE -> item.gender == VoiceGender.FEMALE
                StudioFilterChip.MALE -> item.gender == VoiceGender.MALE
                StudioFilterChip.GEMINI -> !item.isOffline
                StudioFilterChip.OFFLINE -> item.isOffline
                StudioFilterChip.FAVORITES -> settings.favoriteVoices.contains(item.id)
            }
            val matchesAccent = when (selectedAccentFilter) {
                "All" -> true
                "Gemini" -> !item.isOffline
                else -> item.badgeTag.equals(selectedAccentFilter, ignoreCase = true) ||
                    item.subTag.contains(selectedAccentFilter, ignoreCase = true)
            }
            val matchesQuery = q.isEmpty() ||
                item.name.lowercase(Locale.US).contains(q) ||
                item.badgeTag.lowercase(Locale.US).contains(q) ||
                item.gender.label.lowercase(Locale.US).contains(q) ||
                item.subTag.lowercase(Locale.US).contains(q)
            matchesChip && matchesAccent && matchesQuery
        }
    }

    HudSectionLabel("Voice Library · 30 Gemini + Offline TTS")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Active Voice: ${settings.activeVoiceName} · 13 Female & 17 Male Gemini Neural voices + device offline TTS fallback.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
                placeholder = { Text("Search voice, style, gender, or locale…") },
                singleLine = true,
                colors = hudTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("voice_studio_search_input"),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StudioFilterChip.entries.forEach { chip ->
                    HudSelectChip(
                        label = chip.label,
                        selected = selectedChip == chip,
                        onClick = { selectedChip = chip },
                        tag = "voice_filter_${chip.name.lowercase(Locale.US)}",
                    )
                }
            }

            if (accentFilters.size > 2) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    accentFilters.forEach { acc ->
                        HudSelectChip(
                            label = acc,
                            selected = selectedAccentFilter == acc,
                            onClick = { selectedAccentFilter = acc },
                            tag = "voice_accent_${acc.lowercase(Locale.US)}",
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { viewModel.syncExtendedGeminiVoices() },
                    enabled = !state.extendedVoicesLoading,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sync_extended_voices_btn"),
                ) {
                    if (state.extendedVoicesLoading) {
                        CircularProgressIndicator(
                            color = palette.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "SYNC EXTENDED VOICES",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = { viewModel.refreshOfflineVoices() },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MutedDark)
                        .border(1.dp, BorderSubtle, CircleShape)
                        .testTag("refresh_offline_voices_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Rescan offline phone voices",
                        tint = palette.accent,
                    )
                }
            }

            if (state.extendedVoicesSyncStatus.isNotBlank()) {
                Text(
                    text = state.extendedVoicesSyncStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent,
                )
            }

            if (selectedChip == StudioFilterChip.OFFLINE) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Offline Pitch", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text(
                            String.format(Locale.US, "%.2fx", settings.offlinePitch),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                        )
                    }
                    Slider(
                        value = settings.offlinePitch,
                        onValueChange = { viewModel.setOfflinePitch(it) },
                        valueRange = 0.5f..1.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.primary,
                        ),
                        modifier = Modifier.testTag("offline_pitch_slider"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Offline Speech Speed", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text(
                            String.format(Locale.US, "%.2fx", settings.offlineSpeed),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                        )
                    }
                    Slider(
                        value = settings.offlineSpeed,
                        onValueChange = { viewModel.setOfflineSpeed(it) },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.primary,
                        ),
                        modifier = Modifier.testTag("offline_speed_slider"),
                    )
                }
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
            }

            Text(
                text = "Showing ${filteredVoices.size} voices",
                style = MaterialTheme.typography.labelSmall,
                color = TextDim,
            )

            if (filteredVoices.isEmpty()) {
                Text(
                    text = if (selectedChip == StudioFilterChip.OFFLINE) {
                        "No local voices discovered yet. Tap the refresh icon above to scan Android TextToSpeech."
                    } else {
                        "No voices match your current filter."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredVoices.forEach { voice ->
                        val isActive = if (voice.isOffline) {
                            settings.selectedOfflineVoiceId == voice.id
                        } else {
                            settings.activeVoiceName.equals(voice.id, ignoreCase = true)
                        }
                        val isFavorite = settings.favoriteVoices.contains(voice.id)
                        val isPreviewing = previewingVoiceId == voice.id

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isActive) palette.container else MutedDark)
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) palette.accent else BorderSubtle,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    if (voice.isOffline) {
                                        viewModel.setSelectedOfflineVoiceId(voice.id)
                                    } else {
                                        viewModel.setActiveVoiceName(voice.id)
                                    }
                                }
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
                                .testTag("voice_card_${voice.id.lowercase(Locale.US)}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = voice.name,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isActive) palette.accent else TextBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(palette.primary.copy(alpha = 0.14f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = voice.gender.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = palette.accent,
                                        )
                                    }
                                }
                                Text(
                                    text = "${voice.badgeTag} · ${voice.subTag}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            IconButton(
                                onClick = { viewModel.toggleFavoriteVoice(voice.id) },
                                modifier = Modifier.testTag("fav_voice_${voice.id.lowercase(Locale.US)}"),
                            ) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    contentDescription = if (isFavorite) "Remove ${voice.name} from favorites" else "Favorite ${voice.name}",
                                    tint = if (isFavorite) palette.accent else TextDim,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            IconButton(
                                onClick = {
                                    if (isPreviewing) {
                                        viewModel.stopVoicePreview()
                                        previewingVoiceId = null
                                    } else {
                                        previewingVoiceId = voice.id
                                        if (voice.isOffline) {
                                            viewModel.setSelectedOfflineVoiceId(voice.id)
                                            viewModel.speakTestVoice()
                                        } else {
                                            viewModel.previewVoice(voice.id)
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("preview_voice_${voice.id.lowercase(Locale.US)}"),
                            ) {
                                Icon(
                                    imageVector = if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPreviewing) "Stop preview" else "Preview ${voice.name}",
                                    tint = palette.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatHour12(hour24: Int): String {
    val normalized = ((hour24 % 24) + 24) % 24
    val amPm = if (normalized < 12) "AM" else "PM"
    val hour12 = when {
        normalized == 0 -> 12
        normalized > 12 -> normalized - 12
        else -> normalized
    }
    return "$hour12:00 $amPm"
}
