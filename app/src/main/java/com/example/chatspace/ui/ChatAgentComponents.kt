package com.example.chatspace.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.model.AgentActionLogEntry
import com.example.chatspace.model.AgentChecklistItem
import com.example.chatspace.model.AgentPlanProposal
import com.example.chatspace.model.AgentStepStatus
import com.example.chatspace.model.AgentTimelineStep
import com.example.chatspace.model.ChatMode
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.PendingFileDiff
import com.example.chatspace.model.PendingToolApproval
import com.example.chatspace.terminal.TerminalApprovalDecision
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatModeStrip(
    activeMode: ChatMode,
    toolsSupported: Boolean,
    actionLogCount: Int,
    onModeSelected: (ChatMode) -> Unit,
    onOpenActionLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatMode.entries.forEach { mode ->
            val selected = activeMode == mode
            FilterChip(
                selected = selected,
                onClick = { onModeSelected(mode) },
                label = {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                    selectedLabelColor = palette.accent,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_mode_${mode.name.lowercase()}"),
            )
        }
        Spacer(Modifier.weight(1f))
        if (actionLogCount > 0) {
            TextButton(
                onClick = onOpenActionLog,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_action_log_btn"),
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextMuted)
                Spacer(Modifier.width(4.dp))
                Text("Log ($actionLogCount)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
    }
    if (activeMode == ChatMode.AGENT && !toolsSupported) {
        Text(
            text = "Tools capability is off for this model — enable it in Settings > Models for workspace actions.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFFC107),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun AgentTimelineSection(
    steps: List<AgentTimelineStep>,
    modifier: Modifier = Modifier,
) {
    if (steps.isEmpty()) return
    val palette = LocalOrbPalette.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = VoidBlack.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val runningCount = steps.count { it.status == AgentStepStatus.RUNNING }
                Text(
                    text = if (runningCount > 0) {
                        "Agent timeline (${steps.size} steps · working…)"
                    } else {
                        "Agent timeline (${steps.size} steps)"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.accent,
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse timeline" else "Expand timeline",
                    tint = TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
            AnimatedVisibility(visible = expanded || steps.any { it.status == AgentStepStatus.RUNNING || it.status == AgentStepStatus.WAITING }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.forEach { step ->
                        TimelineStepRow(step)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineStepRow(step: AgentTimelineStep) {
    val palette = LocalOrbPalette.current
    var showDetail by remember(step.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = step.detail.isNotBlank()) { showDetail = !showDetail },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (step.status) {
                AgentStepStatus.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                    color = palette.accent,
                )
                AgentStepStatus.WAITING -> Icon(
                    Icons.Rounded.HourglassTop,
                    contentDescription = null,
                    tint = Color(0xFFFFC107),
                    modifier = Modifier.size(14.dp),
                )
                AgentStepStatus.SUCCEEDED -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp),
                )
                AgentStepStatus.DENIED,
                AgentStepStatus.FAILED,
                -> Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color(0xFFFF6B6B),
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = "${step.kind.label}: ${step.title}",
                style = MaterialTheme.typography.bodySmall,
                color = TextBody,
                modifier = Modifier.weight(1f),
            )
            if (step.durationMs > 0L) {
                Text(
                    text = "${step.durationMs}ms",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextDim,
                )
            }
        }
        AnimatedVisibility(visible = showDetail && step.detail.isNotBlank()) {
            Text(
                text = step.detail,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                color = TextDim,
                modifier = Modifier
                    .padding(start = 22.dp, top = 4.dp)
                    .background(CardDark.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(6.dp),
            )
        }
    }
}

@Composable
fun AgentChecklistCard(items: List<AgentChecklistItem>) {
    if (items.isEmpty()) return
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = VoidBlack.copy(alpha = 0.50f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Tasks", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            items.forEach { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (item.completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (item.completed) palette.accent else TextDim,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(item.label, style = MaterialTheme.typography.bodySmall, color = TextBody)
                }
            }
        }
    }
}

@Composable
fun PlanProposalCard(
    plan: AgentPlanProposal,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VoidBlack.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Execution Plan",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.accent,
            )
            Text(plan.summary, style = MaterialTheme.typography.bodySmall, color = Color.White)
            plan.steps.forEachIndexed { idx, step ->
                Text(
                    text = "${idx + 1}. $step",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                )
            }
            when {
                plan.approved -> Text("Approved — running in Agent mode.", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                plan.rejected -> Text("Plan cancelled.", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFF8A8A))
                else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("plan_reject_btn"),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onApprove,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("plan_approve_btn"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Approve")
                    }
                }
            }
        }
    }
}

@Composable
fun FileDiffCard(
    diff: PendingFileDiff,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onUndo: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = VoidBlack.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text(diff.relativePath, style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
                Text(
                    text = diff.resolution.name,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = when (diff.resolution) {
                        DiffResolution.ACCEPTED -> palette.accent
                        DiffResolution.REJECTED -> Color(0xFFFF7A7A)
                        DiffResolution.UNDONE -> TextMuted
                        DiffResolution.PENDING -> Color(0xFFFFC107)
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardDark.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(8.dp),
            ) {
                diff.unifiedDiff.lines().forEach { line ->
                    val bg = when {
                        line.startsWith("+") && !line.startsWith("+++") -> Color(0x334CAF50)
                        line.startsWith("-") && !line.startsWith("---") -> Color(0x33F44336)
                        else -> Color.Transparent
                    }
                    val fg = when {
                        line.startsWith("+") && !line.startsWith("+++") -> Color(0xFFA5F3AC)
                        line.startsWith("-") && !line.startsWith("---") -> Color(0xFFFFA5A5)
                        line.startsWith("@@") -> palette.accent
                        else -> TextDim
                    }
                    Text(
                        text = line.ifEmpty { " " },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = fg,
                        modifier = Modifier.background(bg),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (diff.resolution) {
                    DiffResolution.PENDING -> {
                        OutlinedButton(
                            onClick = onReject,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("diff_reject_btn"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reject")
                        }
                        Button(
                            onClick = onAccept,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("diff_accept_btn"),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Accept")
                        }
                    }
                    DiffResolution.ACCEPTED -> {
                        OutlinedButton(
                            onClick = onUndo,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("diff_undo_btn"),
                        ) {
                            Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Undo Edit")
                        }
                    }
                    DiffResolution.REJECTED, DiffResolution.UNDONE -> Unit
                }
            }
        }
    }
}

@Composable
fun ToolApprovalDialog(
    approval: PendingToolApproval,
    canAlwaysAllowSafe: Boolean = false,
    onDecision: (TerminalApprovalDecision) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onDecision(TerminalApprovalDecision.DENY) },
        icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = Color(0xFFFFC107)) },
        title = { Text("Confirm Sensitive Action") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tool: ${approval.toolName}", style = MaterialTheme.typography.labelLarge)
                Text(approval.summary, style = MaterialTheme.typography.bodySmall)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = VoidBlack.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = approval.targetPathOrUrl,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = Color.White,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                if (approval.riskReason.isNotBlank()) {
                    Text(approval.riskReason, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFC107))
                }
                if (canAlwaysAllowSafe) {
                    OutlinedButton(
                        onClick = { onDecision(TerminalApprovalDecision.ALWAYS_ALLOW_SAFE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("tool_approval_always_allow_btn"),
                    ) {
                        Text("Always allow this safe command")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onDecision(TerminalApprovalDecision.ALLOW_ONCE) },
                modifier = Modifier.testTag("tool_approval_allow_btn"),
            ) {
                Text("Allow once")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onDecision(TerminalApprovalDecision.DENY) },
                modifier = Modifier.testTag("tool_approval_deny_btn"),
            ) {
                Text("Deny", color = Color(0xFFFF6B6B))
            }
        },
    )
}

@Composable
fun ActionLogDialog(
    entries: List<AgentActionLogEntry>,
    onDismiss: () -> Unit,
) {
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Action Log (${entries.size})") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(entries, key = { it.id }) { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VoidBlack.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                    ) {
                        Text(
                            text = "${fmt.format(Date(entry.timestampMillis))} · ${entry.toolName} (${entry.outcome})",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalOrbPalette.current.accent,
                        )
                        Text(entry.target, style = MaterialTheme.typography.bodySmall, color = TextBody)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
