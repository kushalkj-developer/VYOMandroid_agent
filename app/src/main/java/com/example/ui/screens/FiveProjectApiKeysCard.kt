package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.vyomcore.VyomApiProjectSlot
import java.util.Locale

@Composable
fun FiveProjectApiKeysCard(
    savedPreviews: Map<VyomApiProjectSlot, String>,
    onSaveSlotKey: (VyomApiProjectSlot, String) -> Boolean,
    onClearSlotKey: (VyomApiProjectSlot) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val drafts = remember { mutableStateMapOf<VyomApiProjectSlot, String>() }
    val showFlags = remember { mutableStateMapOf<VyomApiProjectSlot, Boolean>() }
    val feedback = remember { mutableStateMapOf<VyomApiProjectSlot, Pair<Boolean, String>>() }

    HudSectionLabel(stringResource(R.string.api_engine_section_five_projects))
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                    text = stringResource(R.string.api_engine_five_projects_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }

            Text(
                text = stringResource(R.string.api_engine_five_projects_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )

            VyomApiProjectSlot.entries.forEachIndexed { index, slot ->
                if (index > 0) {
                    HorizontalDivider(color = BorderSubtle.copy(alpha = 0.65f))
                }
                val preview = savedPreviews[slot].orEmpty()
                val isSaved = preview.isNotBlank()
                val draft = drafts[slot].orEmpty()
                val isVisible = showFlags[slot] == true
                val statusMsg = feedback[slot]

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
                                    feedback[slot] = false to "Enter a valid ${slot.badge} API key (8+ characters)."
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
                }
            }
        }
    }
}
