package com.example.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import androidx.compose.ui.unit.sp

/**
 * Built-in VYOM Holo-Widgets for Home screen:
 * 1. Audio / Music Visualizer Dial
 * 2. Study Guard / Focus Timer Capsule
 * 3. Smart Clipboard Quick-Note Capsule
 */
@Composable
fun MusicHoloWidget(
    onTogglePlay: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    SpecularGlassSurface(
        shape = RoundedCornerShape(20.dp),
        glassOpacity = 0.78f,
        highlighted = true,
        modifier = modifier.fillMaxWidth().testTag("widget_music_holo"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = palette.primary.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "VYOM Audio Stream",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp),
                    color = palette.accent,
                )
                Text(
                    text = "Acoustic neural reactive loop active",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onTogglePlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = palette.accent)
            }
        }
    }
}

@Composable
fun StudyTimerHoloWidget(
    active: Boolean,
    remainingSeconds: Int,
    sessionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val min = remainingSeconds / 60
    val sec = remainingSeconds % 60
    val timeStr = String.format(java.util.Locale.US, "%d:%02d", min, sec)

    SpecularGlassSurface(
        shape = RoundedCornerShape(20.dp),
        glassOpacity = 0.78f,
        highlighted = active,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("widget_study_timer_holo"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (active) palette.primary else MutedDark,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = if (active) VoidBlack else palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (active) "STUDY GUARD · $timeStr" else "Study Guard Shield",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp),
                    color = if (active) palette.accent else Color.White,
                )
                Text(
                    text = if (active) sessionLabel.ifBlank { "Distracting apps muted" } else "Tap to start focus session",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun ClipboardHoloWidget(
    latestSnippet: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    if (latestSnippet.isBlank()) return

    SpecularGlassSurface(
        shape = RoundedCornerShape(20.dp),
        glassOpacity = 0.78f,
        modifier = modifier.fillMaxWidth().testTag("widget_clipboard_holo"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = palette.primary.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Smart Clipboard",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp),
                    color = palette.accent,
                )
                Text(
                    text = latestSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = "Use snippet", tint = palette.accent)
            }
        }
    }
}
