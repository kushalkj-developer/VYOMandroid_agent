package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.voice.GeminiAvailableModel
import com.example.voice.GeminiModelSelector
import com.example.voice.GeminiModelTier
import com.example.voice.VyomProjectSlotModelResolver
import com.example.vyomcore.VyomApiProjectSlot
import java.util.Locale

@Composable
fun FiveProjectApiKeysCard(
    savedPreviews: Map<VyomApiProjectSlot, String>,
    availableModels: List<GeminiAvailableModel>,
    selectedSlotModels: Map<VyomApiProjectSlot, String>,
    slotModelNotices: Map<VyomApiProjectSlot, String>,
    modelsRefreshLoading: Boolean = false,
    modelsRefreshError: String? = null,
    onRefreshModels: () -> Unit = {},
    onSaveSlotKey: (VyomApiProjectSlot, String) -> Boolean,
    onClearSlotKey: (VyomApiProjectSlot) -> Unit,
    onSelectSlotModel: (VyomApiProjectSlot, String) -> Unit,
    onDismissSlotModelNotice: (VyomApiProjectSlot) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val drafts = remember { mutableStateMapOf<VyomApiProjectSlot, String>() }
    val showFlags = remember { mutableStateMapOf<VyomApiProjectSlot, Boolean>() }
    val feedback = remember { mutableStateMapOf<VyomApiProjectSlot, Pair<Boolean, String>>() }
    val textModels = remember(availableModels) {
        VyomProjectSlotModelResolver.availableTextModels(availableModels)
    }

    HudSectionLabel(stringResource(R.string.api_engine_section_five_projects))
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.api_engine_five_projects_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                        Text(
                            text = if (availableModels.isNotEmpty()) {
                                "${availableModels.size} API models loaded"
                            } else {
                                "No live models fetched yet"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.6.sp,
                            ),
                            color = if (availableModels.isNotEmpty()) palette.accent else TextMuted,
                            modifier = Modifier.testTag("five_api_models_status_summary"),
                        )
                    }
                }

                val hasAnyKey = savedPreviews.values.any { it.isNotBlank() }
                OutlinedButton(
                    onClick = onRefreshModels,
                    enabled = !modelsRefreshLoading && hasAnyKey,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("five_api_refresh_models_button"),
                ) {
                    if (modelsRefreshLoading) {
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
                            if (modelsRefreshLoading) R.string.api_engine_refreshing_models_btn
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
                text = stringResource(R.string.api_engine_five_projects_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )
            Text(
                text = stringResource(R.string.api_engine_tier_note),
                style = MaterialTheme.typography.labelSmall,
                color = TextDim,
            )

            if (!modelsRefreshError.isNullOrBlank()) {
                Text(
                    text = modelsRefreshError,
                    style = MaterialTheme.typography.bodySmall,
                    color = DestructiveRed,
                    modifier = Modifier.testTag("five_api_models_refresh_error"),
                )
            }

            VyomApiProjectSlot.entries.forEachIndexed { index, slot ->
                if (index > 0) {
                    HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f))
                }
                val preview = savedPreviews[slot].orEmpty()
                val isSaved = preview.isNotBlank()
                val draft = drafts[slot].orEmpty()
                val isVisible = showFlags[slot] == true
                val statusMsg = feedback[slot]
                val explicitModelId = selectedSlotModels[slot].orEmpty()
                val resolution = remember(slot, explicitModelId, availableModels) {
                    VyomProjectSlotModelResolver.resolveForSlot(
                        slot = slot,
                        savedSelection = explicitModelId,
                        availableModels = availableModels,
                    )
                }
                val noticeText = slotModelNotices[slot] ?: resolution.notice

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("five_api_slot_${slot.slotId}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                color = palette.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = slot.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = slot.title,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = TextBody,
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
                                    if (isSaved) Color(0xFF4ADE80).copy(alpha = 0.45f)
                                    else BorderSubtle,
                                    CircleShape,
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp),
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
                                text = if (isSaved) "SAVED" else "EMPTY",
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
                        text = slot.roleSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )

                    Text(
                        text = if (isSaved) {
                            stringResource(R.string.api_engine_project_saved, preview)
                        } else {
                            stringResource(R.string.api_engine_project_not_set)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (isSaved) palette.accent else TextMuted,
                        modifier = Modifier.testTag("five_api_preview_${slot.slotId}"),
                    )

                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            drafts[slot] = it
                            feedback.remove(slot)
                        },
                        singleLine = true,
                        label = { Text("${slot.badge} · ${slot.title}") },
                        placeholder = {
                            Text(stringResource(R.string.api_engine_project_key_hint, slot.badge))
                        },
                        visualTransformation = if (isVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showFlags[slot] = !isVisible },
                                modifier = Modifier.testTag("five_api_toggle_${slot.slotId}"),
                            ) {
                                Icon(
                                    imageVector = if (isVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (isVisible) R.string.api_engine_hide_key_cd
                                        else R.string.api_engine_show_key_cd,
                                    ),
                                    tint = palette.accent,
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("five_api_input_${slot.slotId}"),
                    )

                    if (statusMsg != null) {
                        Text(
                            text = statusMsg.second,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusMsg.first) Color(0xFF4ADE80) else DestructiveRed,
                            modifier = Modifier.testTag("five_api_feedback_${slot.slotId}"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val ok = onSaveSlotKey(slot, draft)
                                if (ok) {
                                    drafts[slot] = ""
                                    showFlags[slot] = false
                                    feedback[slot] = true to "${slot.badge} key encrypted & saved."
                                } else {
                                    feedback[slot] = false to "Enter a valid ${slot.badge} API key (20+ characters)."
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
                                .testTag("five_api_save_${slot.slotId}"),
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
                                    onClearSlotKey(slot)
                                    drafts[slot] = ""
                                    showFlags[slot] = false
                                    feedback[slot] = true to "${slot.badge} key cleared."
                                },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = DestructiveRed),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("five_api_clear_${slot.slotId}"),
                            ) {
                                Text(
                                    text = stringResource(R.string.api_engine_project_clear).uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.sp,
                                        letterSpacing = 1.2.sp,
                                    ),
                                )
                            }
                        }
                    }

                    ProjectSlotModelSelector(
                        slot = slot,
                        explicitModelId = explicitModelId,
                        resolution = resolution,
                        models = textModels,
                        hasStoredNotice = slotModelNotices.containsKey(slot),
                        noticeText = noticeText,
                        accentColor = palette.accent,
                        onSelectModel = { modelId -> onSelectSlotModel(slot, modelId) },
                        onDismissNotice = { onDismissSlotModelNotice(slot) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectSlotModelSelector(
    slot: VyomApiProjectSlot,
    explicitModelId: String,
    resolution: com.example.voice.ProjectSlotModelResolution,
    models: List<GeminiAvailableModel>,
    hasStoredNotice: Boolean,
    noticeText: String?,
    accentColor: Color,
    onSelectModel: (String) -> Unit,
    onDismissNotice: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val activeModelId = resolution.effectiveModelId
    val activeObj = remember(models, activeModelId) {
        models.firstOrNull { it.id.equals(activeModelId, ignoreCase = true) }
    }
    val primaryLabel = when {
        explicitModelId.isNotBlank() -> activeObj?.displayName ?: explicitModelId
        resolution.isDefaultResolved -> stringResource(
            R.string.api_engine_project_model_auto_prefix,
            activeObj?.displayName ?: activeModelId,
        )
        models.isEmpty() -> stringResource(R.string.api_engine_project_model_fetch_first)
        else -> stringResource(R.string.api_engine_project_model_unresolved)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.api_engine_project_model_label, slot.defaultModelHint),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextMuted,
        )

        if (!noticeText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DestructiveRed.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("five_api_model_notice_${slot.slotId}"),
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
                        text = noticeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasStoredNotice) {
                        IconButton(
                            onClick = onDismissNotice,
                            modifier = Modifier.testTag("five_api_model_notice_dismiss_${slot.slotId}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.error_dismiss_cd),
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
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
                    if (activeModelId.isNotBlank()) accentColor.copy(alpha = 0.55f) else BorderSubtle,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = models.isNotEmpty() || explicitModelId.isNotBlank()) {
                        expanded = true
                    }
                    .testTag("five_api_model_dropdown_${slot.slotId}"),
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
                            text = primaryLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = if (activeModelId.isNotBlank()) TextBody else TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("five_api_model_title_${slot.slotId}"),
                        )
                        if (activeModelId.isNotBlank()) {
                            val selectedTier = activeObj?.let { GeminiModelSelector.classifyBillingTier(it) }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = activeModelId,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = accentColor.copy(alpha = 0.9f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("five_api_model_id_${slot.slotId}"),
                                )
                                if (selectedTier != null) {
                                    ModelTierPill(tier = selectedTier)
                                }
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = stringResource(R.string.api_engine_project_model_label, slot.defaultModelHint),
                        tint = if (models.isNotEmpty()) accentColor else TextDim,
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = CardDark,
            ) {
                if (explicitModelId.isNotBlank()) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.api_engine_project_model_use_default, slot.defaultModelHint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelectModel("")
                        },
                        modifier = Modifier.testTag("five_api_model_clear_${slot.slotId}"),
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
                            .testTag("five_api_tier_free_header_${slot.slotId}"),
                    )
                    freeModels.forEach { model ->
                        val isSelected = model.id.equals(explicitModelId, ignoreCase = true)
                        ModelDropdownItem(
                            model = model,
                            tier = GeminiModelTier.FREE,
                            isSelected = isSelected,
                            accentColor = accentColor,
                            testTag = "five_api_model_option_${slot.slotId}_${model.id}",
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
                            .testTag("five_api_tier_billing_header_${slot.slotId}"),
                    )
                    billingModels.forEach { model ->
                        val isSelected = model.id.equals(explicitModelId, ignoreCase = true)
                        ModelDropdownItem(
                            model = model,
                            tier = GeminiModelTier.BILLING,
                            isSelected = isSelected,
                            accentColor = accentColor,
                            testTag = "five_api_model_option_${slot.slotId}_${model.id}",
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
