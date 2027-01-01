package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.system.WebhookConfig
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.CustomMasterPromptHelper
import com.example.voice.PipelineTrace
import com.example.voice.StandingRule
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomMasterPromptCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
) {
    val palette = LocalOrbPalette.current
    val settings = state.settings
    var promptDraft by remember(settings.customMasterPrompt) {
        mutableStateOf(settings.customMasterPrompt)
    }

    HudSectionLabel("Custom Master Prompt")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HudSettingToggleRow(
                title = "Apply Custom Prompt to Every Reply",
                subtitle = "Inject your standing instructions after Persona/Respect on every Gemini request.",
                checked = settings.applyCustomPromptEnabled,
                onCheckedChange = viewModel::setApplyCustomPromptEnabled,
                tag = "custom_prompt_apply_switch",
            )

            OutlinedTextField(
                value = promptDraft,
                onValueChange = { if (it.length <= CustomMasterPromptHelper.MAX_CHARS) promptDraft = it },
                label = { Text("Standing instructions") },
                placeholder = { Text("e.g., Reply concisely in Hinglish. Always confirm dates.") },
                minLines = 3,
                maxLines = 6,
                colors = hudTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_master_prompt_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${promptDraft.length} / ${CustomMasterPromptHelper.MAX_CHARS}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                Text(
                    text = if (promptDraft == settings.customMasterPrompt) "Saved" else "Unsaved changes",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (promptDraft == settings.customMasterPrompt) palette.accent else palette.primary,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CustomMasterPromptHelper.STARTER_CHIPS.forEachIndexed { idx, chip ->
                    Surface(
                        onClick = { promptDraft = CustomMasterPromptHelper.appendChip(promptDraft, chip) },
                        shape = CircleShape,
                        color = MutedDark,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("custom_prompt_chip_$idx"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = chip.removeSuffix("."),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextBody,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { viewModel.setCustomMasterPrompt(promptDraft) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("custom_prompt_save_btn"),
                ) {
                    Text(
                        text = "SAVE PROMPT",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                    )
                }
                OutlinedButton(
                    onClick = {
                        promptDraft = ""
                        viewModel.resetCustomMasterPrompt()
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("custom_prompt_reset_btn"),
                ) {
                    Text(
                        text = "RESET",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                    )
                }
            }

            HudSettingToggleRow(
                title = "Show Pipeline Trace",
                subtitle = "Display a tappable PIPELINE pill on Home to inspect memories, rules, and chat history sent.",
                checked = settings.showPipelineTrace,
                onCheckedChange = viewModel::setShowPipelineTrace,
                tag = "pipeline_trace_switch",
            )
        }
    }
}

@Composable
fun StandingRulesTabHost(
    rules: List<StandingRule>,
    viewModel: VoiceEngineViewModel,
    memoriesTabContent: @Composable () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var triggerDraft by remember { mutableStateOf("") }
    var actionDraft by remember { mutableStateOf("") }
    var webhookUrlDraft by remember { mutableStateOf("") }
    var webhookSecretDraft by remember { mutableStateOf("") }
    var editingRule by remember { mutableStateOf<StandingRule?>(null) }
    var editTriggerDraft by remember { mutableStateOf("") }
    var editActionDraft by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MutedDark,
            contentColor = palette.primary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp)),
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tab_saved_memories"),
                text = {
                    Text(
                        text = "Memories",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tab_action_rules"),
                text = {
                    Text(
                        text = "Action Rules (${rules.size})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }

        if (selectedTab == 0) {
            memoriesTabContent()
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Define \"Whenever I say [trigger], [action or reply]\" rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedTextField(
                    value = triggerDraft,
                    onValueChange = { triggerDraft = it },
                    label = { Text("When I say...") },
                    placeholder = { Text("e.g., Focus mode on or set my (...)") },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_trigger_input"),
                )
                OutlinedTextField(
                    value = actionDraft,
                    onValueChange = { actionDraft = it },
                    label = { Text("Do / Reply...") },
                    placeholder = { Text("e.g., Turn on busy mode or Reply concisely") },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_action_input"),
                )
                OutlinedTextField(
                    value = webhookUrlDraft,
                    onValueChange = { webhookUrlDraft = it },
                    label = { Text("Optional Webhook URL (HTTPS)") },
                    placeholder = { Text("https://maker.ifttt.com/...") },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rule_webhook_url_input"),
                )
                if (webhookUrlDraft.isNotBlank()) {
                    OutlinedTextField(
                        value = webhookSecretDraft,
                        onValueChange = { webhookSecretDraft = it },
                        label = { Text("Optional X-Zio-Secret") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rule_webhook_secret_input"),
                    )
                    OutlinedButton(
                        onClick = {
                            val headers = webhookSecretDraft.trim()
                                .takeIf { it.isNotEmpty() }
                                ?.let { "{\"X-Zio-Secret\": ${org.json.JSONObject.quote(it)}}" }
                                .orEmpty()
                            viewModel.testWebhookEndpoint(
                                WebhookConfig(
                                    url = webhookUrlDraft.trim(),
                                    headersJson = headers,
                                ),
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("rule_webhook_test_btn"),
                    ) {
                        Text("TEST WEBHOOK NOW", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Button(
                    onClick = {
                        val wh = webhookUrlDraft.trim().takeIf { it.isNotEmpty() }?.let { url ->
                            val headers = webhookSecretDraft.trim()
                                .takeIf { it.isNotEmpty() }
                                ?.let { "{\"X-Zio-Secret\": ${org.json.JSONObject.quote(it)}}" }
                                .orEmpty()
                            WebhookConfig(url = url, headersJson = headers)
                        }
                        if (viewModel.addStandingRule(triggerDraft, actionDraft, wh) != null) {
                            triggerDraft = ""
                            actionDraft = ""
                            webhookUrlDraft = ""
                            webhookSecretDraft = ""
                        }
                    },
                    enabled = triggerDraft.isNotBlank() && (actionDraft.isNotBlank() || webhookUrlDraft.isNotBlank()),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("rule_add_button"),
                ) {
                    Text(
                        text = "+ ADD RULE",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                    )
                }

                if (rules.isEmpty()) {
                    Text(
                        text = "No standing rules saved yet. Say \"If input command: open notes Do: open YouTube\" or add one above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                } else {
                    rules.forEach { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(
                                    1.dp,
                                    if (rule.enabled) palette.accent.copy(alpha = 0.55f) else BorderSubtle,
                                    RoundedCornerShape(10.dp),
                                )
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = if (rule.isDeviceAction || com.example.voice.ZioRequestPipeline.isActionableRuleAction(rule.actionOrReply)) {
                                        "ACTION RULE"
                                    } else {
                                        "CUSTOM REPLY"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 1.1.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (rule.enabled) palette.accent else TextDim,
                                )
                                Text(
                                    text = "\"${rule.trigger}\" -> ${rule.actionOrReply}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (rule.enabled) TextBody else TextDim,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { viewModel.toggleStandingRule(rule.id) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = VoidBlack,
                                        checkedTrackColor = palette.primary,
                                    ),
                                    modifier = Modifier.testTag("toggle_rule_${rule.id}"),
                                )
                                IconButton(
                                    onClick = {
                                        editingRule = rule
                                        editTriggerDraft = rule.trigger
                                        editActionDraft = rule.actionOrReply
                                    },
                                    modifier = Modifier.testTag("edit_rule_${rule.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit rule",
                                        tint = TextDim,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.deleteStandingRule(rule.id) },
                                    modifier = Modifier.testTag("delete_rule_${rule.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = "Delete rule",
                                        tint = TextDim,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingRule?.let { target ->
        AlertDialog(
            onDismissRequest = { editingRule = null },
            containerColor = CardDark,
            titleContentColor = Color.White,
            textContentColor = TextBody,
            title = { Text("Edit Standing Rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editTriggerDraft,
                        onValueChange = { editTriggerDraft = it },
                        label = { Text("Trigger phrase") },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("edit_rule_trigger_input"),
                    )
                    OutlinedTextField(
                        value = editActionDraft,
                        onValueChange = { editActionDraft = it },
                        label = { Text("Action or reply") },
                        singleLine = false,
                        maxLines = 3,
                        colors = hudTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("edit_rule_action_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (viewModel.editStandingRule(target.id, editTriggerDraft, editActionDraft)) {
                            editingRule = null
                        }
                    },
                    modifier = Modifier.testTag("edit_rule_save_btn"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingRule = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
fun PipelineTraceDialog(
    trace: PipelineTrace,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val stagePath = trace.stagesExecuted.joinToString(" -> ") { it.label.uppercase(Locale.US) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        titleContentColor = palette.accent,
        textContentColor = TextBody,
        title = { Text("Last Pipeline Trace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stagePath,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = palette.primary,
                )
                Text("Intent: ${trace.intentLabel}", style = MaterialTheme.typography.bodySmall)
                Text("Engine: ${trace.engineLabel}", style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "Custom Prompt: ${if (trace.customPromptApplied) "ON (${trace.customPromptPreview})" else "OFF"}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "Chat History Sent: ${trace.chatHistoryTurnsSent} turns" +
                        if (trace.rollingSummaryUsed) " (+ rolling summary)" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "Active Rules: ${trace.activeRulesCount}" +
                        if (trace.matchedRuleLabel.isNotBlank()) " · Matched: ${trace.matchedRuleLabel}" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (trace.recalledMemories.isNotEmpty()) {
                    Text(
                        text = "Recalled Memories:\n• " + trace.recalledMemories.joinToString("\n• "),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                if (trace.outputSummary.isNotBlank()) {
                    Text(
                        text = "Output: ${trace.outputSummary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("pipeline_trace_close_btn"),
            ) {
                Text("Close")
            }
        },
    )
}
