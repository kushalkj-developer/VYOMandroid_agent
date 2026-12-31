package com.example.chatspace.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.chatspace.extras.SavedPromptItem
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ThinkingLevelOption
import com.example.chatspace.search.SearchSource
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

@Composable
fun ComposerOptionsStrip(
    thinkingLevel: ThinkingLevelOption,
    thinkingSupported: Boolean,
    webSearchEnabled: Boolean,
    webSearchAvailable: Boolean,
    webSearchDisabledReason: String,
    imageGenSupported: Boolean,
    onSelectThinking: (ThinkingLevelOption) -> Unit,
    onToggleWebSearch: (Boolean) -> Unit,
    onOpenPrompts: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenImageGen: () -> Unit,
    onContinueOnPc: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Thinking Level Cycle Chip
            FilterChip(
                selected = thinkingSupported,
                enabled = thinkingSupported,
                onClick = {
                    val entries = ThinkingLevelOption.entries
                    val next = entries[(entries.indexOf(thinkingLevel) + 1) % entries.size]
                    onSelectThinking(next)
                },
                leadingIcon = { Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text(if (thinkingSupported) "Think: ${thinkingLevel.label}" else "Think (off)", fontSize = 11.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary.copy(alpha = 0.22f),
                    selectedLabelColor = palette.accent,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_thinking_level_chip"),
            )

            // Web Search Toggle Chip
            FilterChip(
                selected = webSearchEnabled && webSearchAvailable,
                enabled = webSearchAvailable,
                onClick = { onToggleWebSearch(!webSearchEnabled) },
                leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text(if (webSearchAvailable) "Search" else "Search (off)", fontSize = 11.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.accent.copy(alpha = 0.22f),
                    selectedLabelColor = palette.accent,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_web_search_chip"),
            )

            if (imageGenSupported) {
                FilterChip(
                    selected = false,
                    onClick = onOpenImageGen,
                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Image", fontSize = 11.sp) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("chat_image_gen_chip"),
                )
            }

            FilterChip(
                selected = false,
                onClick = onOpenPrompts,
                leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("Prompts", fontSize = 11.sp) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_prompts_chip"),
            )

            FilterChip(
                selected = false,
                onClick = onOpenMemory,
                leadingIcon = { Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("Memory", fontSize = 11.sp) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_memory_chip"),
            )

            FilterChip(
                selected = false,
                onClick = onOpenCompare,
                leadingIcon = { Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("Compare", fontSize = 11.sp) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_compare_chip"),
            )

            FilterChip(
                selected = false,
                onClick = onContinueOnPc,
                leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("PC", fontSize = 11.sp) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat_continue_pc_chip"),
            )
        }

        if (!thinkingSupported || !webSearchAvailable) {
            val reasons = buildList {
                if (!thinkingSupported) add("Thinking disabled (enable in Settings > Models)")
                if (!webSearchAvailable && webSearchDisabledReason.isNotBlank()) add(webSearchDisabledReason)
            }
            if (reasons.isNotEmpty()) {
                Text(
                    text = reasons.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchSourcesRow(sources: List<SearchSource>) {
    if (sources.isEmpty()) return
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Sources", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            sources.forEach { src ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = VoidBlack.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = src.title.take(28),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open source", tint = palette.accent, modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun SavedPromptsDialog(
    prompts: List<SavedPromptItem>,
    onInsert: (String) -> Unit,
    onAdd: (title: String, content: String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var titleDraft by remember { mutableStateOf("") }
    var bodyDraft by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Saved Prompts & Skills") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bodyDraft,
                    onValueChange = { bodyDraft = it },
                    label = { Text("Prompt text") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (titleDraft.isNotBlank() && bodyDraft.isNotBlank()) {
                            onAdd(titleDraft, bodyDraft)
                            titleDraft = ""
                            bodyDraft = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Save Prompt")
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(prompts, key = { it.id }) { p ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = VoidBlack.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth().clickable {
                                onInsert(p.content)
                                onDismiss()
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.title, style = MaterialTheme.typography.labelMedium, color = Color.White)
                                    Text(p.content, style = MaterialTheme.typography.labelSmall, color = TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onDelete(p.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete prompt", tint = Color(0xFFFF7A7A))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
fun ProjectMemoryDialog(
    workspaceName: String,
    initialMemory: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(initialMemory) { mutableStateOf(initialMemory) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Project Memory · $workspaceName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Saved locally and encrypted. Added to system context for this workspace.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Conventions, goals, key file notes…") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(draft)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

data class CompareResultUi(
    val leftLabel: String = "",
    val leftText: String = "",
    val leftLoading: Boolean = false,
    val rightLabel: String = "",
    val rightText: String = "",
    val rightLoading: Boolean = false,
)

@Composable
fun ModelCompareDialog(
    providers: List<ModelProviderConfig>,
    result: CompareResultUi,
    onRunCompare: (prompt: String, leftId: String, rightId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val enabled = remember(providers) { providers.filter { it.enabled } }
    var promptDraft by remember { mutableStateOf("") }
    var leftId by remember { mutableStateOf(enabled.firstOrNull()?.id.orEmpty()) }
    var rightId by remember { mutableStateOf(enabled.getOrNull(1)?.id ?: enabled.firstOrNull()?.id.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compare Models") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (enabled.size < 2) {
                    Text(
                        text = "Add at least 2 enabled providers in Settings > Models to compare side-by-side.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                } else {
                    OutlinedTextField(
                        value = promptDraft,
                        onValueChange = { promptDraft = it },
                        label = { Text("Prompt to compare") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        enabled.forEach { p ->
                            FilterChip(
                                selected = p.id == leftId,
                                onClick = { leftId = p.id },
                                label = { Text("A: ${p.displayLabel}", fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        enabled.forEach { p ->
                            FilterChip(
                                selected = p.id == rightId,
                                onClick = { rightId = p.id },
                                label = { Text("B: ${p.displayLabel}", fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Button(
                        onClick = { onRunCompare(promptDraft, leftId, rightId) },
                        enabled = promptDraft.isNotBlank() && !result.leftLoading && !result.rightLoading,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Side-by-Side")
                    }
                    if (result.leftLabel.isNotBlank() || result.rightLabel.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CompareColumnCard(result.leftLabel, result.leftText, result.leftLoading, Modifier.weight(1f))
                            CompareColumnCard(result.rightLabel, result.rightText, result.rightLoading, Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun CompareColumnCard(label: String, text: String, loading: Boolean, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = VoidBlack.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier,
    ) {
        LazyColumn(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = LocalOrbPalette.current.accent, maxLines = 1)
                    if (loading) CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp)
                }
            }
            item {
                Text(text.ifBlank { if (loading) "Streaming…" else "" }, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = TextBody)
            }
        }
    }
}

@Composable
fun ImageGenDialog(
    isGenerating: Boolean,
    onGenerate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var prompt by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generate Image") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Generated images are saved straight to your Pictures/VYOM gallery.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Describe the image") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = prompt.isNotBlank() && !isGenerating,
                onClick = { onGenerate(prompt) },
            ) {
                Text(if (isGenerating) "Generating…" else "Generate")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
