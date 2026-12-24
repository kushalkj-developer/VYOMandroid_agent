package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.agent.AgentTaskItem
import com.example.agent.MultitaskQueueSnapshot
import com.example.agent.TaskItemStatus
import com.example.agent.TaskLane
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted

@Composable
fun MultitaskQueueStrip(
    queue: MultitaskQueueSnapshot,
    onCancelTask: (String) -> Unit,
    onPromoteTask: (String) -> Unit,
    onStopAll: () -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = queue.hasAnyContent,
        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        val palette = LocalOrbPalette.current
        var expanded by remember { mutableStateOf(true) }

        val borderColor = if (queue.isCursorPinned) palette.primary else palette.accentBorderSoft
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CardDark.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                .testTag("multitask_queue_strip"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { expanded = !expanded }
                        .testTag("multitask_queue_header"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (queue.activeTasks.isNotEmpty()) palette.primary else TextMuted),
                        )
                        Text(
                            text = stringResource(R.string.multitask_queue_title),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                            ),
                            color = palette.primary,
                            maxLines = 1,
                        )
                        if (queue.isCursorPinned) {
                            Surface(
                                shape = CircleShape,
                                color = palette.primary.copy(alpha = 0.16f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mouse,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.multitask_queue_cursor_live),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                        color = palette.primary,
                                    )
                                }
                            }
                        }
                        if (queue.activeTasks.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.multitask_queue_active_fmt, queue.activeTasks.size),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = TextBody,
                            )
                        }
                        if (queue.queuedTasks.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.multitask_queue_queued_fmt, queue.queuedTasks.size),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = TextMuted,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (queue.totalPendingOrRunning > 0) {
                            Button(
                                onClick = onStopAll,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DestructiveRed,
                                    contentColor = Color.White,
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("multitask_stop_all_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.multitask_queue_stop_all),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                )
                            }
                        } else if (queue.recentCompleted.isNotEmpty()) {
                            TextButton(
                                onClick = onClearCompleted,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("multitask_clear_completed_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.multitask_queue_clear),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = TextMuted,
                                )
                            }
                        }
                        IconButton(
                            onClick = { expanded = !expanded },
                            modifier = Modifier.testTag("multitask_expand_button"),
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = stringResource(R.string.multitask_queue_expand_cd),
                                tint = TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        queue.activeTasks.forEach { task ->
                            TaskQueueRow(
                                task = task,
                                canPromote = false,
                                onCancel = { onCancelTask(task.id) },
                                onPromote = {},
                            )
                        }
                        queue.queuedTasks.forEachIndexed { idx, task ->
                            TaskQueueRow(
                                task = task,
                                canPromote = idx > 0 && task.lane == TaskLane.SCREEN_AGENT,
                                onCancel = { onCancelTask(task.id) },
                                onPromote = { onPromoteTask(task.id) },
                            )
                        }
                        queue.recentCompleted.take(3).forEach { task ->
                            TaskQueueRow(
                                task = task,
                                canPromote = false,
                                onCancel = null,
                                onPromote = {},
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskQueueRow(
    task: AgentTaskItem,
    canPromote: Boolean,
    onCancel: (() -> Unit)?,
    onPromote: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val laneColor = when (task.status) {
        TaskItemStatus.FAILED, TaskItemStatus.CANCELLED -> DestructiveRed
        TaskItemStatus.AWAITING_CONFIRM -> Color(0xFFFFB74D)
        TaskItemStatus.COMPLETED -> palette.primary.copy(alpha = 0.72f)
        else -> when (task.lane) {
            TaskLane.SCREEN_AGENT -> palette.primary
            TaskLane.PC_HUB -> Color(0xFF4FC3F7)
            TaskLane.SYSTEM -> Color(0xFF81C784)
            TaskLane.AI -> Color(0xFFBA68C8)
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.White.copy(alpha = 0.04f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("multitask_item_${task.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = laneColor.copy(alpha = 0.16f),
            ) {
                Text(
                    text = task.lane.badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = laneColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = if (task.isTerminal) TextMuted else TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when {
                    task.status == TaskItemStatus.FAILED && task.errorMessage.isNotBlank() -> task.errorMessage
                    task.status == TaskItemStatus.COMPLETED && task.resultSummary.isNotBlank() -> task.resultSummary
                    task.lane == TaskLane.SCREEN_AGENT && task.currentStep > 0 ->
                        "Step ${task.currentStep}/${task.maxSteps} · ${task.stepLabel}"
                    else -> task.stepLabel
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canPromote) {
                IconButton(
                    onClick = onPromote,
                    modifier = Modifier.testTag("multitask_promote_${task.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = stringResource(R.string.multitask_queue_run_next),
                        tint = palette.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (onCancel != null) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("multitask_cancel_${task.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.multitask_queue_cancel_cd),
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
