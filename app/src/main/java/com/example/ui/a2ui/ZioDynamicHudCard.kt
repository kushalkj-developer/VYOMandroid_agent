package com.example.ui.a2ui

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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

/**
 * Interactive dark-obsidian + amber/gold A2UI card renderer for checklists,
 * telemetry grids, multi-step workflows, comparison tables, and safe Z.I.O action triggers.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZioDynamicHudCard(
    document: A2uiDocument,
    onExecuteCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val checkState = remember(document) {
        mutableStateMapOf<String, Boolean>().apply {
            document.blocks.filterIsInstance<A2uiBlock.Checklist>().forEach { blk ->
                blk.items.forEach { put(it.id, it.checked) }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark.copy(alpha = 0.94f))
            .border(1.dp, palette.borderMed, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("zio_dynamic_hud_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.title.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 1.1.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = palette.accent,
                )
                if (document.subtitle.isNotBlank()) {
                    Text(
                        text = document.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        document.blocks.forEach { block ->
            when (block) {
                is A2uiBlock.Checklist -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (block.heading.isNotBlank()) {
                            BlockHeading(block.heading)
                        }
                        block.items.forEach { item ->
                            val isChecked = checkState[item.id] ?: item.checked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MutedDark)
                                    .clickable { checkState[item.id] = !isChecked }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("a2ui_check_${item.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checkState[item.id] = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = palette.primary,
                                        uncheckedColor = palette.accent,
                                        checkmarkColor = VoidBlack,
                                    ),
                                )
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = if (isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                    ),
                                    color = if (isChecked) TextMuted else TextBody,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                is A2uiBlock.StatGrid -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (block.heading.isNotBlank()) BlockHeading(block.heading)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            block.stats.forEach { stat ->
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MutedDark)
                                        .border(
                                            1.dp,
                                            if (stat.highlight) palette.accent else BorderSubtle,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stat.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = TextMuted,
                                    )
                                    Text(
                                        text = stat.value,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (stat.highlight) palette.primary else Color.White,
                                    )
                                }
                            }
                        }
                    }
                }

                is A2uiBlock.Stepper -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (block.heading.isNotBlank()) BlockHeading(block.heading)
                        block.steps.forEachIndexed { idx, step ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MutedDark)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (step.completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (step.completed) palette.primary else palette.accent,
                                    modifier = Modifier.padding(top = 2.dp).size(16.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${step.title}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                    )
                                    if (step.detail.isNotBlank()) {
                                        Text(
                                            text = step.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is A2uiBlock.ComparisonTable -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (block.heading.isNotBlank()) BlockHeading(block.heading)
                        if (block.headers.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                block.headers.forEach { header ->
                                    Text(
                                        text = header.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = palette.accent,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            HorizontalDivider(color = BorderSubtle)
                        }
                        block.rows.forEach { cells ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                cells.forEach { cell ->
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextBody,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                is A2uiBlock.ActionBar -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (block.heading.isNotBlank()) BlockHeading(block.heading)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            block.actions.forEachIndexed { idx, act ->
                                OutlinedButton(
                                    onClick = { onExecuteCommand(act.command) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("a2ui_action_$idx"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = act.label,
                                        style = MaterialTheme.typography.labelSmall,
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

@Composable
private fun BlockHeading(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = MonoFontFamily,
            letterSpacing = 0.9.sp,
        ),
        color = TextMuted,
    )
}
