package com.example.chatspace.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.media.ComposerMediaMode
import com.example.chatspace.media.MediaModelOption
import com.example.chatspace.media.VideoJobProgress
import com.example.chatspace.model.ChatAttachment
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

/**
 * Separate Text | Image | Video mode toggle row shown directly above the Chat Space composer.
 */
@Composable
fun ComposerMediaModeRow(
    activeMode: ComposerMediaMode,
    onSelectMode: (ComposerMediaMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ComposerMediaMode.entries.forEach { mode ->
            val icon = when (mode) {
                ComposerMediaMode.TEXT -> Icons.Rounded.TextFields
                ComposerMediaMode.IMAGE -> Icons.Rounded.Image
                ComposerMediaMode.VIDEO -> Icons.Rounded.Videocam
            }
            FilterChip(
                selected = activeMode == mode,
                onClick = { onSelectMode(mode) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(mode.label, fontSize = 12.sp, fontWeight = if (activeMode == mode) FontWeight.SemiBold else FontWeight.Normal) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary.copy(alpha = 0.28f),
                    selectedLabelColor = palette.accent,
                    selectedLeadingIconColor = palette.accent,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("composer_mode_${mode.name.lowercase()}"),
            )
        }
    }
}

/**
 * Inline model picker + options bar for Image or Video generation mode.
 * Shows an empty-state Settings shortcut when no compatible API model is configured.
 */
@Composable
fun MediaGenerationOptionsBar(
    isVideoMode: Boolean,
    options: List<MediaModelOption>,
    selectedOption: MediaModelOption?,
    aspectRatio: String,
    durationSeconds: Int,
    onSelectOption: (String) -> Unit,
    onSelectAspectRatio: (String) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onOpenModelsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (options.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = CardDark.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isVideoMode) {
                            "No video model configured yet."
                        } else {
                            "No image model configured yet."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onOpenModelsSettings,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("media_empty_configure_btn"),
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.accent)
                        Spacer(Modifier.width(4.dp))
                        Text("Configure", color = palette.accent)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CardDark.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { menuOpen = true }
                            .testTag(if (isVideoMode) "video_model_picker_chip" else "image_model_picker_chip"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (isVideoMode) Icons.Rounded.Videocam else Icons.Rounded.Image,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = selectedOption?.displayLabel ?: "Select Model",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Choose media model",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        options.forEach { opt ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = opt.displayLabel,
                                            fontWeight = if (opt.selectionKey == selectedOption?.selectionKey) FontWeight.Bold else FontWeight.Normal,
                                        )
                                        Text(
                                            text = opt.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                        )
                                    }
                                },
                                onClick = {
                                    onSelectOption(opt.selectionKey)
                                    menuOpen = false
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accent) },
                            text = { Text("Manage in Settings > Models…") },
                            onClick = {
                                menuOpen = false
                                onOpenModelsSettings()
                            },
                        )
                    }
                }

                if (isVideoMode) {
                    listOf("16:9", "9:16").forEach { ratio ->
                        FilterChip(
                            selected = aspectRatio == ratio,
                            onClick = { onSelectAspectRatio(ratio) },
                            label = { Text(ratio, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accent.copy(alpha = 0.22f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("video_ratio_${ratio.replace(':', 'x')}"),
                        )
                    }
                    listOf(5, 8).forEach { sec ->
                        FilterChip(
                            selected = durationSeconds == sec,
                            onClick = { onSelectDuration(sec) },
                            label = { Text("${sec}s", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accent.copy(alpha = 0.22f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("video_duration_${sec}s"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Live progress banner shown while polling Gemini / Veo long-running video generation.
 */
@Composable
fun VideoJobProgressBanner(
    progress: VideoJobProgress,
    onCancel: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    AnimatedVisibility(visible = progress.isRunning) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.primary.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .testTag("video_job_progress_banner"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = palette.accent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${progress.phaseLabel} (${progress.elapsedSeconds}s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                    Text(
                        text = progress.prompt,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("video_job_cancel_btn"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel video generation", tint = Color(0xFFFFA5A5))
                }
            }
        }
    }
}

/**
 * Playable inline attachment card for generated MP4 videos stored in MediaStore Movies/VYOM.
 */
@Composable
fun VideoAttachmentCard(
    attachment: ChatAttachment,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val uri = remember(attachment.uriString) { Uri.parse(attachment.uriString) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = VoidBlack.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.40f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                runCatching {
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, attachment.mimeType.ifBlank { "video/mp4" })
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(viewIntent)
                }
            }
            .testTag("video_attachment_card_${attachment.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.primary.copy(alpha = 0.28f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play video", tint = palette.accent)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Saved in Movies/VYOM · Tap to play",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
            IconButton(
                onClick = {
                    runCatching {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = attachment.mimeType.ifBlank { "video/mp4" }
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Video"))
                    }
                },
            ) {
                Icon(Icons.Rounded.Share, contentDescription = "Share video", tint = palette.accent)
            }
        }
    }
}
