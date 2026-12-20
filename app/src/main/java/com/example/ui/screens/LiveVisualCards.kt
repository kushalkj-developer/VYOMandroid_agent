package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.live.LiveVisualCard
import com.example.live.MediaKind
import com.example.ui.a2ui.ZioDynamicHudCard
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted

@Composable
fun LiveVisualCardView(
    card: LiveVisualCard,
    onOpenMap: (String) -> Unit,
    onOpenCalendar: (String, Long?) -> Unit,
    onToggleTask: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    onExecuteCommand: (String) -> Unit = {},
) {
    val palette = LocalOrbPalette.current
    if (card is LiveVisualCard.DynamicHudCard) {
        ZioDynamicHudCard(
            document = card.document,
            onExecuteCommand = onExecuteCommand,
            modifier = modifier,
        )
        return
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark.copy(alpha = 0.92f))
            .border(1.dp, palette.borderSoft, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        when (card) {
            is LiveVisualCard.WeatherCard -> WeatherCardBody(card)
            is LiveVisualCard.MapCard -> MapCardBody(card, onOpenMap)
            is LiveVisualCard.TimerCard -> TimerCardBody(card)
            is LiveVisualCard.PhotoCard -> PhotoCardBody(card)
            is LiveVisualCard.CalendarCard -> CalendarCardBody(card, onOpenCalendar)
            is LiveVisualCard.TaskCard -> TaskCardBody(card, onToggleTask)
            is LiveVisualCard.NoteCard -> NoteCardBody(card)
            is LiveVisualCard.MediaCard -> MediaCardBody(card, onOpenUrl)
            is LiveVisualCard.DynamicHudCard -> Unit
        }
    }
}

@Composable
private fun CardHeaderRow(icon: ImageVector, label: String, trailing: String? = null) {
    val palette = LocalOrbPalette.current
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
                tint = palette.accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                ),
                color = palette.accent,
            )
        }
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun WeatherCardBody(card: LiveVisualCard.WeatherCard) {
    Column(
        modifier = Modifier.testTag("live_card_weather"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CardHeaderRow(
            icon = Icons.Rounded.WbSunny,
            label = stringResource(R.string.live_card_weather),
            trailing = "${card.windKmh} km/h",
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.city,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = card.condition,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${card.temperatureC}°C",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = LocalOrbPalette.current.accent,
                )
                Text(
                    text = "H ${card.highC}° · L ${card.lowC}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }
    }
}

@Composable
private fun MapCardBody(card: LiveVisualCard.MapCard, onOpenMap: (String) -> Unit) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().testTag("live_card_map"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CardHeaderRow(icon = Icons.Rounded.Map, label = stringResource(R.string.live_card_map))
            Text(
                text = card.destination,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        TextButton(
            onClick = { onOpenMap(card.destination) },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("live_card_open_map_button"),
        ) {
            Text(
                text = stringResource(R.string.live_card_open_maps),
                style = MaterialTheme.typography.labelMedium,
                color = palette.primary,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun TimerCardBody(card: LiveVisualCard.TimerCard) {
    val formatted = remember(card.durationSeconds) {
        val h = card.durationSeconds / 3600
        val m = (card.durationSeconds % 3600) / 60
        val s = card.durationSeconds % 60
        when {
            h > 0 -> String.format("%dh %02dm %02ds", h, m, s)
            m > 0 -> String.format("%dm %02ds", m, s)
            else -> "${s}s"
        }
    }
    Column(
        modifier = Modifier.testTag("live_card_timer"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CardHeaderRow(icon = Icons.Rounded.Timer, label = stringResource(R.string.live_card_timer))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = card.label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LocalOrbPalette.current.accent,
            )
        }
    }
}

@Composable
private fun PhotoCardBody(card: LiveVisualCard.PhotoCard) {
    val imageBitmap = remember(card.preview) { card.preview?.asImageBitmap() }
    Column(
        modifier = Modifier.testTag("live_card_photo"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CardHeaderRow(icon = Icons.Rounded.PhotoCamera, label = card.label)
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = card.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp)),
            )
        }
    }
}

@Composable
private fun CalendarCardBody(
    card: LiveVisualCard.CalendarCard,
    onOpenCalendar: (String, Long?) -> Unit,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().testTag("live_card_calendar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CardHeaderRow(icon = Icons.Rounded.CalendarMonth, label = stringResource(R.string.live_card_calendar))
            Text(
                text = card.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        TextButton(
            onClick = { onOpenCalendar(card.title, card.startMillis) },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("live_card_open_calendar_button"),
        ) {
            Text(
                text = stringResource(R.string.live_card_open_calendar),
                style = MaterialTheme.typography.labelMedium,
                color = palette.primary,
            )
        }
    }
}

@Composable
private fun TaskCardBody(
    card: LiveVisualCard.TaskCard,
    onToggleTask: (String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    Column(
        modifier = Modifier.testTag("live_card_task"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        CardHeaderRow(
            icon = if (card.completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            label = stringResource(R.string.live_card_task),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = card.completed,
                onCheckedChange = { onToggleTask(card.taskId) },
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.primary,
                    uncheckedColor = palette.accent,
                    checkmarkColor = Color.Black,
                ),
                modifier = Modifier.testTag("live_card_task_checkbox"),
            )
            Text(
                text = card.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDecoration = if (card.completed) TextDecoration.LineThrough else TextDecoration.None,
                ),
                color = if (card.completed) TextMuted else Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NoteCardBody(card: LiveVisualCard.NoteCard) {
    Column(
        modifier = Modifier.testTag("live_card_note"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CardHeaderRow(icon = Icons.Rounded.NoteAlt, label = stringResource(R.string.live_card_note))
        Text(
            text = card.content,
            style = MaterialTheme.typography.bodyMedium,
            color = TextBody,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MediaCardBody(card: LiveVisualCard.MediaCard, onOpenUrl: (String) -> Unit) {
    val palette = LocalOrbPalette.current
    val icon = when (card.kind) {
        MediaKind.YOUTUBE -> Icons.Rounded.PlayArrow
        else -> Icons.Rounded.Description
    }
    Row(
        modifier = Modifier.fillMaxWidth().testTag("live_card_media"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CardHeaderRow(icon = icon, label = card.kind.badge)
            Text(
                text = card.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.subtitle.isNotBlank()) {
                Text(
                    text = card.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!card.url.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MutedDark),
            ) {
                TextButton(
                    onClick = { onOpenUrl(card.url) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("live_card_open_url_button"),
                ) {
                    Text(
                        text = stringResource(R.string.live_card_open_link),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.primary,
                    )
                }
            }
        }
    }
}
