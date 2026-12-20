package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.system.BackgroundTaskRecord
import com.example.system.BackgroundTaskStatus
import com.example.system.NotificationDigestReport
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

/**
 * Sleek collapsible Activity Manager bar docked at the top of the main VoiceOrb HUD
 * displaying active background handoffs, live step progress, Pause/Resume/Cancel controls,
 * and recent completions.
 */
@Composable
fun ActivityManagerBar(
    tasks: List<BackgroundTaskRecord>,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleTasks = remember(tasks) { tasks.filterNot { it.isDismissed } }
    if (visibleTasks.isEmpty()) return

    val palette = LocalOrbPalette.current
    var expanded by remember { mutableStateOf(false) }
    val activeCount = remember(visibleTasks) {
        visibleTasks.count { it.status == BackgroundTaskStatus.RUNNING || it.status == BackgroundTaskStatus.PAUSED || it.status == BackgroundTaskStatus.QUEUED }
    }
    val head = visibleTasks.first()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark.copy(alpha = 0.92f))
            .border(1.dp, if (activeCount > 0) palette.borderMed else BorderSubtle, RoundedCornerShape(12.dp))
            .testTag("activity_manager_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (activeCount > 0) palette.container else MutedDark)
                    .border(1.dp, if (activeCount > 0) palette.accent else BorderSubtle, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (activeCount > 0) "$activeCount ACTIVE" else head.kind.badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 0.8.sp,
                    ),
                    color = if (activeCount > 0) palette.accent else TextMuted,
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = head.title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = head.currentStepLabel,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse Activity Manager" else "Expand Activity Manager",
                tint = palette.accent,
                modifier = Modifier.size(20.dp),
            )
        }

        if (activeCount > 0) {
            LinearProgressIndicator(
                progress = { head.progressFraction.coerceIn(0.08f, 1f) },
                color = palette.accent,
                trackColor = MutedDark,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                visibleTasks.take(5).forEach { task ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("activity_task_item_${task.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = when (task.status) {
                                BackgroundTaskStatus.COMPLETED -> Icons.Rounded.CheckCircle
                                BackgroundTaskStatus.FAILED, BackgroundTaskStatus.CANCELLED -> Icons.Rounded.ErrorOutline
                                BackgroundTaskStatus.PAUSED -> Icons.Rounded.Pause
                                else -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = when (task.status) {
                                BackgroundTaskStatus.COMPLETED -> palette.accent
                                BackgroundTaskStatus.FAILED -> DestructiveRed
                                else -> palette.primary
                            },
                            modifier = Modifier.size(18.dp),
                        )

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${task.title} (${task.completedSteps}/${task.totalSteps})",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                ),
                                color = TextBody,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = task.resultSummary.ifBlank { task.currentStepLabel },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = TextMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (!task.isTerminal) {
                            IconButton(
                                onClick = {
                                    if (task.status == BackgroundTaskStatus.PAUSED) {
                                        onResume(task.id)
                                    } else {
                                        onPause(task.id)
                                    }
                                },
                                modifier = Modifier.testTag("task_pause_resume_${task.id}"),
                            ) {
                                Icon(
                                    imageVector = if (task.status == BackgroundTaskStatus.PAUSED) {
                                        Icons.Rounded.PlayArrow
                                    } else {
                                        Icons.Rounded.Pause
                                    },
                                    contentDescription = if (task.status == BackgroundTaskStatus.PAUSED) "Resume task" else "Pause task",
                                    tint = palette.accent,
                                )
                            }
                            IconButton(
                                onClick = { onCancel(task.id) },
                                modifier = Modifier.testTag("task_cancel_${task.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cancel,
                                    contentDescription = "Cancel task",
                                    tint = DestructiveRed,
                                )
                            }
                        } else {
                            IconButton(
                                onClick = { onDismiss(task.id) },
                                modifier = Modifier.testTag("task_dismiss_${task.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss task",
                                    tint = TextDim,
                                )
                            }
                        }
                    }
                }

                if (visibleTasks.any { it.isTerminal }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onClearCompleted,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("activity_clear_completed_btn"),
                        ) {
                            Text(
                                text = "CLEAR FINISHED",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Expandable Smart Notification Digest HUD card grouped by app & sender,
 * with spoken summary trigger and quick Mark Digested action.
 */
@Composable
fun NotificationDigestHudCard(
    report: NotificationDigestReport?,
    unreadCount: Int,
    onSummarizeNow: () -> Unit,
    onMarkDigested: () -> Unit,
    onQuickReplyPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (report == null && unreadCount <= 0) return

    val palette = LocalOrbPalette.current
    var expanded by remember(report) { mutableStateOf(report != null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark.copy(alpha = 0.90f))
            .border(1.dp, palette.borderSoft, RoundedCornerShape(12.dp))
            .padding(12.dp)
            .testTag("notification_digest_hud_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CATCH-UP DIGEST · ${report?.totalUnread ?: unreadCount} UNREAD",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.9.sp,
                    ),
                    color = palette.accent,
                )
                if (report != null) {
                    Text(
                        text = report.summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                        maxLines = if (expanded) 4 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "Toggle digest details",
                tint = palette.accent,
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                report?.groups?.take(4)?.forEach { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MutedDark)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${group.appLabel} · ${group.senderLabel} (${group.count})",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val preview = group.previews.firstOrNull().orEmpty()
                            if (preview.isNotBlank()) {
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(
                            onClick = { onQuickReplyPrompt("Reply to ${group.senderLabel} saying I saw your message and will follow up shortly.") },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("digest_quick_reply_${group.senderLabel.take(12).lowercase(Locale.US)}"),
                        ) {
                            Text(
                                text = "REPLY",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                color = palette.primary,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onSummarizeNow,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("digest_speak_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SPEAK DIGEST",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        )
                    }
                    OutlinedButton(
                        onClick = onMarkDigested,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("digest_mark_read_button"),
                    ) {
                        Icon(imageVector = Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "MARK DIGESTED",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        )
                    }
                }
            }
        }
    }
}
