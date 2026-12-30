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
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.GeminiApiKeyHelper
import com.example.voice.GeminiAvailableModel
import com.example.voice.GeminiModelSelector
import com.example.voice.GeminiModelTier
import com.example.voice.ModelWorkSlot
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeminiApiSettingsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val palette = LocalOrbPalette.current
    val settings = state.settings

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.lastTurnLatencyMs > 0L || state.sessionEstimatedTokens > 0) {
            val tokText = if (state.sessionEstimatedTokens >= 1000) {
                String.format(Locale.US, "%.1fk", state.sessionEstimatedTokens / 1000f)
            } else {
                state.sessionEstimatedTokens.toString()
            }
            Surface(
                color = MutedDark.copy(alpha = 0.72f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.testTag("api_engine_telemetry_card"),
            ) {
                Text(
                    text = "Last turn: ${state.lastTurnLatencyMs} ms · Session tokens: ~$tokText",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = palette.accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        FiveProjectApiKeysCard(
            savedPreviews = state.projectApiKeyPreviews,
            availableModels = state.availableGeminiModels,
            selectedSlotModels = settings.projectSlotModels,
            slotModelNotices = state.projectSlotModelNotices,
            modelsRefreshLoading = state.modelsRefreshLoading,
            modelsRefreshError = state.modelsRefreshError,
            onRefreshModels = { viewModel.refreshGeminiModels() },
            onSaveSlotKey = viewModel::saveProjectApiKey,
            onClearSlotKey = viewModel::clearProjectApiKey,
            onSelectSlotModel = viewModel::setSelectedModelForProjectSlot,
            onDismissSlotModelNotice = viewModel::clearProjectSlotModelNotice,
        )

        HudSectionLabel(stringResource(R.string.api_engine_live_screen_share_section))
        GeminiLiveScreenShareKeyCard(
            savedPreview = state.geminiLiveKeyPreview,
            hasFallbackAgentOrChatKey = !state.projectApiKeyPreviews[com.example.vyomcore.VyomApiProjectSlot.AGENT].isNullOrBlank() ||
                !state.projectApiKeyPreviews[com.example.vyomcore.VyomApiProjectSlot.CHAT].isNullOrBlank(),
            wsTestBusy = state.geminiLiveWsTestBusy,
            wsTestSuccess = state.geminiLiveWsTestSuccess,
            wsTestMessage = state.geminiLiveWsTestMessage,
            onSaveKey = viewModel::saveGeminiLiveScreenShareKey,
            onClearKey = viewModel::clearGeminiLiveScreenShareKey,
            onTestWebSocket = viewModel::testGeminiLiveWebSocket,
        )

        HudSectionLabel(stringResource(R.string.api_engine_section_models))
        LiveModelSelectionCard(
            state = state,
            onRefreshModels = { viewModel.refreshGeminiModels() },
            onSelectModelForSlot = viewModel::setSelectedModelForSlot,
            onDismissSlotNotice = viewModel::clearSlotSelectionNotice,
        )

        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.api_engine_multivoice_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextBody,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VoidBlack.copy(alpha = 0.55f))
                        .border(1.dp, BorderSubtle.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.api_engine_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun GeminiLiveScreenShareKeyCard(
    savedPreview: String,
    hasFallbackAgentOrChatKey: Boolean,
    wsTestBusy: Boolean,
    wsTestSuccess: Boolean?,
    wsTestMessage: String,
    onSaveKey: (String) -> Boolean,
    onClearKey: () -> Unit,
    onTestWebSocket: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val clipboard = LocalClipboardManager.current
    var draft by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var localFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val isSaved = savedPreview.isNotBlank()
    val canTestWs = !wsTestBusy && (isSaved || hasFallbackAgentOrChatKey)

    HudGlassCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gemini_live_screen_share_key_card"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.api_engine_live_screen_share_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isSaved) Color(0xFF4ADE80).copy(alpha = 0.14f)
                            else MutedDark.copy(alpha = 0.7f),
                        )
                        .border(
                            1.dp,
                            if (isSaved) Color(0xFF4ADE80).copy(alpha = 0.45f) else BorderSubtle,
                            CircleShape,
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("live_slot_6_status_badge"),
                ) {
                    if (isSaved) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Text(
                        text = if (isSaved) "SAVED" else "OPTIONAL",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        ),
                        color = if (isSaved) Color(0xFF4ADE80) else TextMuted,
                    )
                }
            }

            Text(
                text = stringResource(R.string.api_engine_live_screen_share_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )

            Text(
                text = when {
                    isSaved -> stringResource(R.string.api_engine_project_saved, savedPreview)
                    hasFallbackAgentOrChatKey -> stringResource(R.string.api_engine_live_screen_share_fallback_note)
                    else -> stringResource(R.string.api_engine_project_not_set)
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = if (isSaved) palette.accent else TextMuted,
                modifier = Modifier.testTag("live_slot_6_preview"),
            )

            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    localFeedback = null
                },
                singleLine = true,
                label = { Text(stringResource(R.string.api_engine_live_screen_share_label)) },
                placeholder = { Text(stringResource(R.string.api_engine_live_screen_share_hint)) },
                visualTransformation = if (showKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showKey = !showKey },
                        modifier = Modifier.testTag("live_slot_6_visibility_toggle"),
                    ) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(
                                if (showKey) R.string.api_engine_hide_key_cd
                                else R.string.api_engine_show_key_cd,
                            ),
                            tint = palette.accent,
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_slot_6_input"),
            )

            localFeedback?.let { (ok, msg) ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ok) Color(0xFF4ADE80) else DestructiveRed,
                    modifier = Modifier.testTag("live_slot_6_feedback"),
                )
            }

            if (wsTestMessage.isNotBlank()) {
                val color = when (wsTestSuccess) {
                    true -> Color(0xFF4ADE80)
                    false -> DestructiveRed
                    null -> palette.accent
                }
                Text(
                    text = wsTestMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                    modifier = Modifier.testTag("live_slot_6_ws_test_result"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotEmpty()) {
                            draft = pasted
                            localFeedback = null
                        } else {
                            localFeedback = false to "Clipboard is empty."
                        }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("live_slot_6_paste_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.api_engine_project_paste).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.0.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }

                Button(
                    onClick = {
                        val ok = onSaveKey(draft)
                        if (ok) {
                            draft = ""
                            showKey = false
                            localFeedback = true to "Gemini Live key encrypted & saved."
                        } else {
                            localFeedback = false to "Enter a valid Gemini API key (20+ characters)."
                        }
                    },
                    enabled = draft.isNotBlank(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                        disabledContainerColor = MutedDark,
                        disabledContentColor = TextMuted,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("live_slot_6_save_btn"),
                ) {
                    Text(
                        text = stringResource(R.string.api_engine_project_save).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }

                if (isSaved) {
                    OutlinedButton(
                        onClick = {
                            onClearKey()
                            draft = ""
                            showKey = false
                            localFeedback = true to "Gemini Live key cleared."
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DestructiveRed),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_slot_6_clear_btn"),
                    ) {
                        Text(
                            text = stringResource(R.string.api_engine_project_clear).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.0.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onTestWebSocket,
                enabled = canTestWs,
                shape = CircleShape,
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("live_slot_6_test_ws_btn"),
            ) {
                if (wsTestBusy) {
                    CircularProgressIndicator(
                        strokeWidth = 1.8.dp,
                        color = palette.accent,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (wsTestBusy) R.string.api_engine_live_testing_ws_btn
                        else R.string.api_engine_live_test_ws_btn,
                    ).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        letterSpacing = 1.0.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

@Composable
private fun LiveModelSelectionCard(
    state: VoiceUiState,
    onRefreshModels: () -> Unit,
    onSelectModelForSlot: (ModelWorkSlot, String) -> Unit,
    onDismissSlotNotice: (ModelWorkSlot) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val models = state.availableGeminiModels
    val hasAnyProjectKey = state.projectApiKeyPreviews.values.any { it.isNotBlank() }
    val canRefresh = !state.modelsRefreshLoading && hasAnyProjectKey

    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.api_engine_models_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Text(
                        text = if (models.isNotEmpty()) {
                            "${models.size} API models loaded"
                        } else {
                            "No live models fetched yet"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.6.sp,
                        ),
                        color = if (models.isNotEmpty()) palette.accent else TextMuted,
                        modifier = Modifier.testTag("models_status_summary"),
                    )
                }

                OutlinedButton(
                    onClick = onRefreshModels,
                    enabled = canRefresh,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("refresh_models_button"),
                ) {
                    if (state.modelsRefreshLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = palette.accent,
                            modifier = Modifier.size(15.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (state.modelsRefreshLoading) R.string.api_engine_refreshing_models_btn
                            else R.string.api_engine_refresh_models_btn,
                        ).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.0.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }

            Text(
                text = stringResource(R.string.api_engine_models_desc),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Text(
                text = stringResource(R.string.api_engine_tier_note),
                style = MaterialTheme.typography.labelSmall,
                color = TextDim,
            )

            if (!state.modelsRefreshError.isNullOrBlank()) {
                Text(
                    text = state.modelsRefreshError,
                    style = MaterialTheme.typography.bodySmall,
                    color = DestructiveRed,
                    modifier = Modifier.testTag("models_refresh_error"),
                )
            } else if (models.isEmpty()) {
                Text(
                    text = stringResource(R.string.api_engine_models_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextDim,
                )
            }

            ModelWorkSlot.entries.forEachIndexed { index, slot ->
                if (index > 0) {
                    HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                }
                val slotModels = remember(models, slot) {
                    GeminiModelSelector.modelsForSlot(models, slot)
                }
                val selectedId = state.settings.selectedModelForSlot(slot)
                val notice = state.slotSelectionNotices[slot]
                val (slotLabel, slotDesc, slotIcon, slotAccent) = when (slot) {
                    ModelWorkSlot.AUDIO -> SlotPresentation(
                        label = stringResource(R.string.api_engine_slot_audio_label),
                        desc = stringResource(R.string.api_engine_slot_audio_desc),
                        icon = Icons.Rounded.GraphicEq,
                        accent = palette.primary,
                    )
                    ModelWorkSlot.TRANSCRIPTION -> SlotPresentation(
                        label = stringResource(R.string.api_engine_slot_transcription_label),
                        desc = stringResource(R.string.api_engine_slot_transcription_desc),
                        icon = Icons.Rounded.Mic,
                        accent = palette.accent,
                    )
                }
                val slotKey = slot.name.lowercase(Locale.US)
                ModelSlotDropdownSelector(
                    slot = slot,
                    label = slotLabel,
                    description = slotDesc,
                    icon = slotIcon,
                    selectedModelId = selectedId,
                    models = slotModels,
                    hasAnyApiModels = models.isNotEmpty(),
                    staleNotice = notice,
                    accentColor = slotAccent,
                    dropdownTag = "slot_dropdown_$slotKey",
                    optionTagPrefix = "slot_option_${slotKey}_",
                    onSelectModel = { modelId -> onSelectModelForSlot(slot, modelId) },
                    onDismissNotice = { onDismissSlotNotice(slot) },
                )
            }
        }
    }
}

private data class SlotPresentation(
    val label: String,
    val desc: String,
    val icon: ImageVector,
    val accent: Color,
)

@Composable
private fun ModelSlotDropdownSelector(
    slot: ModelWorkSlot,
    label: String,
    description: String,
    icon: ImageVector,
    selectedModelId: String,
    models: List<GeminiAvailableModel>,
    hasAnyApiModels: Boolean,
    staleNotice: String?,
    accentColor: Color,
    dropdownTag: String,
    optionTagPrefix: String,
    onSelectModel: (String) -> Unit,
    onDismissNotice: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val slotKey = slot.name.lowercase(Locale.US)
    val selectedObj = remember(models, selectedModelId) {
        models.firstOrNull { it.id.equals(selectedModelId, ignoreCase = true) }
    }
    val displayTitle = selectedObj?.displayName ?: selectedModelId.ifBlank {
        stringResource(R.string.api_engine_model_unselected)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
            Text(
                text = "${models.size} compatible",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = if (models.isNotEmpty()) accentColor.copy(alpha = 0.85f) else TextDim,
                modifier = Modifier.testTag("slot_count_$slotKey"),
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

        if (!staleNotice.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DestructiveRed.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("slot_notice_$slotKey"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = DestructiveRed,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = staleNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismissNotice,
                        modifier = Modifier.testTag("slot_notice_dismiss_$slotKey"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss notice",
                            tint = TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = VoidBlack.copy(alpha = 0.65f),
                border = BorderStroke(
                    1.dp,
                    if (selectedModelId.isNotBlank()) accentColor.copy(alpha = 0.55f) else BorderSubtle,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = models.isNotEmpty() || selectedModelId.isNotBlank()) {
                        expanded = true
                    }
                    .testTag(dropdownTag),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = if (selectedModelId.isNotBlank()) TextBody else TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("slot_selected_title_$slotKey"),
                        )
                        if (selectedModelId.isNotBlank()) {
                            val selectedTier = selectedObj?.let { GeminiModelSelector.classifyBillingTier(it) }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = selectedModelId,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = accentColor.copy(alpha = 0.9f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("slot_selected_id_$slotKey"),
                                )
                                if (selectedTier != null) {
                                    ModelTierPill(tier = selectedTier)
                                }
                            }
                        } else if (hasAnyApiModels && models.isEmpty()) {
                            Text(
                                text = stringResource(R.string.api_engine_slot_no_capable_models, label),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = label,
                        tint = if (models.isNotEmpty()) accentColor else TextDim,
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = CardDark,
            ) {
                if (selectedModelId.isNotBlank()) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.api_engine_slot_clear_selection),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelectModel("")
                        },
                        modifier = Modifier.testTag("slot_clear_$slotKey"),
                    )
                }
                val freeModels = remember(models) {
                    models.filter { GeminiModelSelector.classifyBillingTier(it) == GeminiModelTier.FREE }
                }
                val billingModels = remember(models) {
                    models.filter { GeminiModelSelector.classifyBillingTier(it) == GeminiModelTier.BILLING }
                }
                if (freeModels.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.api_engine_tier_free_header).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 1.1.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color(0xFF4ADE80),
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("slot_tier_free_header_$slotKey"),
                    )
                    freeModels.forEach { model ->
                        val isSelected = model.id.equals(selectedModelId, ignoreCase = true)
                        ModelDropdownItem(
                            model = model,
                            tier = GeminiModelTier.FREE,
                            isSelected = isSelected,
                            accentColor = accentColor,
                            testTag = "$optionTagPrefix${model.id}",
                            onClick = {
                                expanded = false
                                onSelectModel(model.id)
                            },
                        )
                    }
                }
                if (billingModels.isNotEmpty()) {
                    if (freeModels.isNotEmpty()) {
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.6f))
                    }
                    Text(
                        text = stringResource(R.string.api_engine_tier_billing_header).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 1.1.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color(0xFFFBBF24),
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("slot_tier_billing_header_$slotKey"),
                    )
                    billingModels.forEach { model ->
                        val isSelected = model.id.equals(selectedModelId, ignoreCase = true)
                        ModelDropdownItem(
                            model = model,
                            tier = GeminiModelTier.BILLING,
                            isSelected = isSelected,
                            accentColor = accentColor,
                            testTag = "$optionTagPrefix${model.id}",
                            onClick = {
                                expanded = false
                                onSelectModel(model.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModelTierPill(tier: GeminiModelTier) {
    val tint = if (tier == GeminiModelTier.FREE) Color(0xFF4ADE80) else Color(0xFFFBBF24)
    Text(
        text = tier.badge,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        ),
        color = tint,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
internal fun ModelDropdownItem(
    model: GeminiAvailableModel,
    tier: GeminiModelTier,
    isSelected: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = model.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (isSelected) accentColor else TextBody,
                    )
                    ModelTierPill(tier = tier)
                }
                val ctxLabel = if (model.inputTokenLimit > 0) {
                    " · ${model.inputTokenLimit / 1000}K ctx"
                } else {
                    ""
                }
                Text(
                    text = "${model.id}$ctxLabel",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = TextMuted,
                )
            }
        },
        trailingIcon = if (isSelected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
    )
}

