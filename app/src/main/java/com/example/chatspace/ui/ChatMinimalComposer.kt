package com.example.chatspace.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.chatspace.model.AgentPlanProposal
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatAttachment
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatMode
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.PendingFileDiff
import com.example.ui.components.FormattedReplyContent
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.LocalOrbPalette
import com.example.voice.TargetFps
import java.util.Locale

@Composable
fun ClaudeEmptyCenterpiece(
    selectedProvider: ModelProviderConfig?,
    activeMode: ChatMode,
    onOpenModelSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Column(
        modifier = modifier.padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(136.dp),
            contentAlignment = Alignment.Center,
        ) {
            VoiceOrb(
                isListening = false,
                audioLevelProvider = { 0.06f },
                targetFps = TargetFps.FPS_30,
                highDetail = false,
                calmMode = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Where should we start?",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 27.sp,
                fontWeight = FontWeight.Normal,
            ),
            color = ChatMinimalColors.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))

        // Single clean Model · Mode status pill (mirrors screenshot's calm centerpiece)
        val modelText = selectedProvider?.displayLabel ?: "Select Model"
        val actionHint = if (selectedProvider == null) "Setup" else activeMode.label
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ChatMinimalColors.PillSurface,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onOpenModelSheet)
                .testTag("chat_empty_status_pill"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = modelText,
                    style = MaterialTheme.typography.labelLarge,
                    color = ChatMinimalColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChatMinimalColors.TextMuted,
                )
                Text(
                    text = actionHint,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selectedProvider == null) palette.accent else ChatMinimalColors.TextPrimary,
                )
            }
        }
    }
}

@Composable
fun FloatingPillComposer(
    draftText: String,
    isStreaming: Boolean,
    isDictating: Boolean,
    hasPendingAttachments: Boolean,
    onDraftChange: (String) -> Unit,
    onOpenPlusSheet: () -> Unit,
    onToggleDictation: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasDraft = draftText.isNotBlank() || hasPendingAttachments
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = ChatMinimalColors.PillSurface,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Circular "+" button
            IconButton(
                onClick = onOpenPlusSheet,
                modifier = Modifier.testTag("chat_attach_button"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = ChatMinimalColors.PillIconBg,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Attach or open chat tools",
                            tint = ChatMinimalColors.TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Borderless text input
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draftText.isEmpty()) {
                    Text(
                        text = if (isDictating) "Listening…" else "Chat with VYOM",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isDictating) LocalOrbPalette.current.accent else ChatMinimalColors.TextMuted,
                    )
                }
                BasicTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ChatMinimalColors.TextPrimary),
                    cursorBrush = SolidColor(LocalOrbPalette.current.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_composer_input"),
                )
            }

            // Circular Mic dictation button
            IconButton(
                onClick = onToggleDictation,
                modifier = Modifier.testTag("chat_mic_button"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isDictating) Color(0x44FF5252) else ChatMinimalColors.PillIconBg,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = if (isDictating) "Stop dictation" else "Voice dictation",
                            tint = if (isDictating) Color(0xFFFF6B6B) else ChatMinimalColors.TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            // High-contrast white circular action button: Stop / Send / Live Voice
            when {
                isStreaming -> {
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier.testTag("chat_stop_button"),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFFFF5252),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Stop, contentDescription = "Stop response", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
                hasDraft -> {
                    IconButton(
                        onClick = onSend,
                        modifier = Modifier.testTag("chat_send_button"),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = ChatMinimalColors.WhiteActionBg,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send",
                                    tint = ChatMinimalColors.WhiteActionFg,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                else -> {
                    IconButton(
                        onClick = onOpenLiveVoice,
                        modifier = Modifier.testTag("chat_live_voice_button"),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = ChatMinimalColors.WhiteActionBg,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Open live voice mode",
                                    tint = ChatMinimalColors.WhiteActionFg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MinimalChatMessageItem(
    message: ChatMessage,
    onRetry: () -> Unit,
    onApprovePlan: (AgentPlanProposal) -> Unit,
    onRejectPlan: (AgentPlanProposal) -> Unit,
    onAcceptDiff: (PendingFileDiff) -> Unit,
    onRejectDiff: (PendingFileDiff) -> Unit,
    onUndoDiff: (PendingFileDiff) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val isUser = message.role == ChatRole.USER
    var showReasoning by remember(message.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        if (isUser) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ChatMinimalColors.PillSurface,
                modifier = Modifier.widthIn(max = 520.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AttachmentRowBlock(message.attachments)
                    if (message.text.isNotEmpty()) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = ChatMinimalColors.TextPrimary,
                        )
                    }
                }
            }
        } else {
            // Editorial clean assistant output (no heavy box around standard text)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!message.providerLabel.isNullOrBlank()) {
                    Text(
                        text = buildString {
                            append(message.providerLabel)
                            if (!message.modelId.isNullOrBlank()) append(" · ${message.modelId}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMinimalColors.TextMuted,
                    )
                }

                if (!message.reasoningSummary.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ChatMinimalColors.SurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showReasoning = !showReasoning },
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Reasoning", style = MaterialTheme.typography.labelMedium, color = ChatMinimalColors.TextSecondary)
                                Icon(
                                    imageVector = if (showReasoning) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showReasoning) "Collapse reasoning" else "Expand reasoning",
                                    tint = ChatMinimalColors.TextMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            AnimatedVisibility(visible = showReasoning) {
                                Text(
                                    text = message.reasoningSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ChatMinimalColors.TextMuted,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }

                AttachmentRowBlock(message.attachments)

                if (message.timelineSteps.isNotEmpty()) {
                    AgentTimelineSection(steps = message.timelineSteps)
                }
                if (message.checklist.isNotEmpty()) {
                    AgentChecklistCard(items = message.checklist)
                }
                if (message.planProposal != null) {
                    PlanProposalCard(
                        plan = message.planProposal,
                        onApprove = { onApprovePlan(message.planProposal) },
                        onReject = { onRejectPlan(message.planProposal) },
                    )
                }
                message.fileDiffs.forEach { diff ->
                    FileDiffCard(
                        diff = diff,
                        onAccept = { onAcceptDiff(diff) },
                        onReject = { onRejectDiff(diff) },
                        onUndo = { onUndoDiff(diff) },
                    )
                }

                if (message.text.isNotEmpty()) {
                    FormattedReplyContent(
                        text = message.text,
                        textColor = ChatMinimalColors.TextPrimary,
                        testTagPrefix = "chat_msg_${message.id}",
                    )
                } else if (message.isStreaming) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                        Text("Thinking…", style = MaterialTheme.typography.bodySmall, color = ChatMinimalColors.TextMuted)
                    }
                }

                if (message.searchSources.isNotEmpty()) {
                    SearchSourcesRow(sources = message.searchSources)
                }

                if (!message.errorMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x33FF5252), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = message.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFA5A5),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry message", tint = Color.White)
                        }
                    }
                }

                if (!message.isStreaming && (message.inputTokens > 0 || message.outputTokens > 0)) {
                    val costStr = if (message.costEstimateUsd > 0.0) {
                        " · ~$${String.format(Locale.US, "%.4f", message.costEstimateUsd)}"
                    } else ""
                    Text(
                        text = "${message.inputTokens} in / ${message.outputTokens} out$costStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChatMinimalColors.TextMuted,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentRowBlock(attachments: List<ChatAttachment>) {
    if (attachments.isEmpty()) return
    val context = LocalContext.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEach { att ->
            when (att.kind) {
                AttachmentKind.VIDEO -> VideoAttachmentCard(attachment = att)
                AttachmentKind.IMAGE, AttachmentKind.CAMERA -> {
                    if (!LocalInspectionMode.current) {
                        AsyncImage(
                            model = Uri.parse(att.uriString),
                            contentDescription = att.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(140.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    runCatching {
                                        val view = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(Uri.parse(att.uriString), att.mimeType.ifBlank { "image/*" })
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(view)
                                    }
                                },
                        )
                    }
                }
                AttachmentKind.FILE -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ChatMinimalColors.SurfaceElevated,
                        border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(15.dp), tint = LocalOrbPalette.current.accent)
                            Text(att.displayName, style = MaterialTheme.typography.labelSmall, color = ChatMinimalColors.TextPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MinimalAttachmentPreviewChip(
    attachment: ChatAttachment,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ChatMinimalColors.PillSurface,
        border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Description, contentDescription = null, tint = LocalOrbPalette.current.accent, modifier = Modifier.size(16.dp))
            Text(
                text = attachment.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = ChatMinimalColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", tint = ChatMinimalColors.TextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}
