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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.example.voice.ApiEngineMode
import com.example.voice.ApiKeyTestStatus
import com.example.voice.GeminiApiKeyHelper
import com.example.voice.GeminiAvailableModel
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
    var keyDraft by remember { mutableStateOf("") }
    var showDraft by remember { mutableStateOf(false) }
    var localFeedback by remember { mutableStateOf<String?>(null) }

    val statusColor = when (state.apiKeyTestStatus) {
        is ApiKeyTestStatus.Valid -> Color(0xFF4ADE80)
        is ApiKeyTestStatus.Error -> DestructiveRed
        is ApiKeyTestStatus.Testing -> palette.primary
        is ApiKeyTestStatus.ReadyUntested -> palette.accent
        is ApiKeyTestStatus.Unset -> TextMuted
    }
    val statusBadgeLabel = when (state.apiKeyTestStatus) {
        is ApiKeyTestStatus.Valid -> stringResource(R.string.api_engine_status_valid)
        is ApiKeyTestStatus.Error -> stringResource(R.string.api_engine_status_error)
        is ApiKeyTestStatus.Testing -> stringResource(R.string.api_engine_status_testing)
        is ApiKeyTestStatus.ReadyUntested -> stringResource(R.string.api_engine_status_ready)
        is ApiKeyTestStatus.Unset -> stringResource(R.string.api_engine_status_unset)
    }
    val activeBadge = GeminiApiKeyHelper.engineBadge(settings.apiEngineMode, state.hasCustomApiKey)
    val isTesting = state.apiKeyTestStatus is ApiKeyTestStatus.Testing

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.api_engine_section_mode))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.branch_api_engine_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Text(
                        text = activeBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (activeBadge == "KEY REQ") DestructiveRed else palette.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (activeBadge == "KEY REQ") DestructiveRed.copy(alpha = 0.16f)
                                else palette.primary.copy(alpha = 0.15f),
                            )
                            .border(
                                1.dp,
                                if (activeBadge == "KEY REQ") DestructiveRed.copy(alpha = 0.45f)
                                else palette.primary.copy(alpha = 0.4f),
                                CircleShape,
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("api_engine_active_badge"),
                    )
                }

                Text(
                    text = stringResource(R.string.api_engine_mode_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )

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

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ApiEngineMode.entries.forEach { mode ->
                        HudSelectChip(
                            label = mode.displayName,
                            selected = settings.apiEngineMode == mode,
                            onClick = { viewModel.setApiEngineMode(mode) },
                            tag = "api_engine_mode_${mode.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.api_engine_section_key))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.api_engine_key_label),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.14f))
                            .border(1.dp, statusColor.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                            .testTag("api_key_status_pill"),
                    ) {
                        when (state.apiKeyTestStatus) {
                            is ApiKeyTestStatus.Valid -> Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(13.dp),
                            )
                            is ApiKeyTestStatus.Error -> Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(13.dp),
                            )
                            is ApiKeyTestStatus.Testing -> CircularProgressIndicator(
                                strokeWidth = 1.5.dp,
                                color = statusColor,
                                modifier = Modifier.size(11.dp),
                            )
                            else -> Unit
                        }
                        Text(
                            text = statusBadgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 1.1.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = statusColor,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.api_engine_key_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )

                Text(
                    text = if (state.hasCustomApiKey && state.maskedApiKeyPreview.isNotBlank()) {
                        stringResource(R.string.api_engine_saved_label, state.maskedApiKeyPreview)
                    } else {
                        stringResource(R.string.api_engine_no_key_saved)
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (state.hasCustomApiKey) palette.accent else TextMuted,
                    modifier = Modifier.testTag("api_key_saved_preview"),
                )

                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = {
                        keyDraft = it
                        localFeedback = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.api_engine_key_label)) },
                    placeholder = { Text(stringResource(R.string.api_engine_key_hint)) },
                    visualTransformation = if (showDraft) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showDraft = !showDraft },
                            modifier = Modifier.testTag("api_key_visibility_toggle"),
                        ) {
                            Icon(
                                imageVector = if (showDraft) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(
                                    if (showDraft) R.string.api_engine_hide_key_cd
                                    else R.string.api_engine_show_key_cd,
                                ),
                                tint = palette.accent,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_key_input"),
                )

                val detailMessage = when (val status = state.apiKeyTestStatus) {
                    is ApiKeyTestStatus.Valid -> status.summary
                    is ApiKeyTestStatus.Error -> status.message
                    else -> localFeedback
                }
                if (!detailMessage.isNullOrBlank()) {
                    Text(
                        text = detailMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.apiKeyTestStatus is ApiKeyTestStatus.Error) {
                            DestructiveRed
                        } else if (state.apiKeyTestStatus is ApiKeyTestStatus.Valid) {
                            Color(0xFF4ADE80)
                        } else {
                            palette.accent
                        },
                        modifier = Modifier.testTag("api_key_feedback_text"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            val ok = viewModel.saveGeminiApiKey(keyDraft)
                            if (ok) {
                                keyDraft = ""
                                showDraft = false
                                localFeedback = "Key encrypted and saved on this device."
                            } else {
                                localFeedback = "Enter a valid Gemini API key (8+ characters)."
                            }
                        },
                        enabled = keyDraft.isNotBlank() && !isTesting,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                            disabledContainerColor = MutedDark,
                            disabledContentColor = TextMuted,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("api_key_save_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.api_engine_save_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.4.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            localFeedback = null
                            viewModel.testGeminiApiKey(keyDraft.takeIf { it.isNotBlank() })
                        },
                        enabled = !isTesting && (state.hasCustomApiKey || keyDraft.isNotBlank()),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("api_key_test_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiTethering,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isTesting) R.string.api_engine_testing_btn
                                else R.string.api_engine_test_btn,
                            ).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.2.sp,
                            ),
                        )
                    }
                }

                if (state.hasCustomApiKey) {
                    OutlinedButton(
                        onClick = {
                            viewModel.clearGeminiApiKey()
                            keyDraft = ""
                            showDraft = false
                            localFeedback = "Custom key removed from encrypted storage."
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DestructiveRed),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("api_key_clear_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.api_engine_clear_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.4.sp,
                            ),
                        )
                    }
                }
            }
        }

        HudSectionLabel(stringResource(R.string.api_engine_section_models))
        LiveModelSelectionCard(
            state = state,
            keyDraft = keyDraft,
            onRefreshModels = { viewModel.refreshGeminiModels(keyDraft.takeIf { it.isNotBlank() }) },
            onSelectFastModel = viewModel::setSelectedFastModelId,
            onSelectHighModel = viewModel::setSelectedHighModelId,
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
private fun LiveModelSelectionCard(
    state: VoiceUiState,
    keyDraft: String,
    onRefreshModels: () -> Unit,
    onSelectFastModel: (String) -> Unit,
    onSelectHighModel: (String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val models = state.availableGeminiModels
    val fastId = state.settings.selectedFastModelId
    val highId = state.settings.selectedHighModelId
    val canRefresh = !state.modelsRefreshLoading && (state.hasCustomApiKey || keyDraft.isNotBlank())

    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                            "${models.size} generateContent models loaded"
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

            // Active selection summary badges displayed on the settings card
            if (fastId.isNotBlank() || highId.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VoidBlack.copy(alpha = 0.55f))
                        .border(1.dp, BorderSubtle.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ACTIVE FAST",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                letterSpacing = 1.1.sp,
                            ),
                            color = TextMuted,
                        )
                        Text(
                            text = fastId.ifBlank { "Auto" },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = palette.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("active_fast_model_label"),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ACTIVE HIGH",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                letterSpacing = 1.1.sp,
                            ),
                            color = TextMuted,
                        )
                        Text(
                            text = highId.ifBlank { "Auto" },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("active_high_model_label"),
                        )
                    }
                }
            }

            ModelDropdownSelector(
                label = stringResource(R.string.api_engine_fast_model_label),
                description = stringResource(R.string.api_engine_fast_model_desc),
                icon = Icons.Rounded.Bolt,
                selectedModelId = fastId,
                models = models,
                accentColor = palette.accent,
                dropdownTag = "fast_model_dropdown",
                optionTagPrefix = "fast_model_option_",
                onSelectModel = onSelectFastModel,
            )

            ModelDropdownSelector(
                label = stringResource(R.string.api_engine_high_model_label),
                description = stringResource(R.string.api_engine_high_model_desc),
                icon = Icons.Rounded.AutoAwesome,
                selectedModelId = highId,
                models = models,
                accentColor = palette.primary,
                dropdownTag = "high_model_dropdown",
                optionTagPrefix = "high_model_option_",
                onSelectModel = onSelectHighModel,
            )
        }
    }
}

@Composable
private fun ModelDropdownSelector(
    label: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selectedModelId: String,
    models: List<GeminiAvailableModel>,
    accentColor: Color,
    dropdownTag: String,
    optionTagPrefix: String,
    onSelectModel: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedObj = remember(models, selectedModelId) {
        models.firstOrNull { it.id == selectedModelId }
    }
    val displayTitle = selectedObj?.displayName ?: selectedModelId.ifBlank {
        stringResource(R.string.api_engine_model_unselected)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )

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
                    .clickable(enabled = models.isNotEmpty()) { expanded = true }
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
                        )
                        if (selectedModelId.isNotBlank()) {
                            Text(
                                text = selectedModelId,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = accentColor.copy(alpha = 0.9f),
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
                models.forEach { model ->
                    val isSelected = model.id == selectedModelId
                    DropdownMenuItem(
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (isSelected) accentColor else TextBody,
                                )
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
                        onClick = {
                            expanded = false
                            onSelectModel(model.id)
                        },
                        modifier = Modifier.testTag("$optionTagPrefix${model.id}"),
                    )
                }
            }
        }
    }
}
