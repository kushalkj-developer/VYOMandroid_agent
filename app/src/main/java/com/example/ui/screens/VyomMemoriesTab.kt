package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.hub.VyomHubUiState
import com.example.hub.VyomMemory
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

@Composable
fun VyomMemoriesTab(
    state: VyomHubUiState,
    onRefresh: () -> Unit,
    onAddMemory: (key: String, content: String) -> Unit,
    onDeleteMemory: (VyomMemory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    var keyDraft by rememberSaveable { mutableStateOf("") }
    var contentDraft by rememberSaveable { mutableStateOf("") }
    var filterDraft by rememberSaveable { mutableStateOf("") }

    val filteredMemories = remember(state.memories, filterDraft) {
        val q = filterDraft.trim()
        if (q.isEmpty()) state.memories
        else state.memories.filter {
            it.key.contains(q, ignoreCase = true) ||
                it.content.contains(q, ignoreCase = true) ||
                it.source.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .padding(horizontal = 16.dp)
            .testTag("memories_lazy_list"),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.vyom_hub_memories_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextBody,
                    )
                    Text(
                        text = "${state.memories.size} synced across Mobile & PC",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("memories_refresh_btn"),
                ) {
                    if (state.memoriesLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.vyom_hub_cd_refresh),
                            tint = palette.accent,
                        )
                    }
                }
            }
        }

        item {
            HudGlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text(stringResource(R.string.vyom_hub_memory_key_hint)) },
                        singleLine = true,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("memory_key_input"),
                    )
                    OutlinedTextField(
                        value = contentDraft,
                        onValueChange = { contentDraft = it },
                        label = { Text(stringResource(R.string.vyom_hub_memory_content_hint)) },
                        minLines = 2,
                        maxLines = 4,
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("memory_content_input"),
                    )
                    Button(
                        onClick = {
                            if (contentDraft.isNotBlank()) {
                                onAddMemory(keyDraft, contentDraft)
                                keyDraft = ""
                                contentDraft = ""
                            }
                        },
                        enabled = contentDraft.isNotBlank() && state.hasSecret && !state.memoriesLoading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("memory_save_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.vyom_hub_memory_add_btn), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (state.memoryError != null) {
            item {
                Surface(
                    color = DestructiveRed.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.memoryError,
                        color = DestructiveRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        if (state.memories.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = filterDraft,
                    onValueChange = { filterDraft = it },
                    label = { Text(stringResource(R.string.vyom_hub_memory_search_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("memory_filter_input"),
                )
            }
        }

        if (filteredMemories.isEmpty()) {
            item {
                HudGlassCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = palette.accent.copy(alpha = 0.7f),
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            text = stringResource(R.string.vyom_hub_memories_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                    }
                }
            }
        } else {
            items(filteredMemories, key = { it.id + "_" + it.key }) { memory ->
                HudGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (memory.key.isNotBlank()) {
                                    Surface(
                                        color = palette.container,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = memory.key,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                Surface(
                                    color = MutedDark,
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = memory.source.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextDim,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            Text(
                                text = memory.content,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextBody,
                            )
                        }
                        IconButton(
                            onClick = { onDeleteMemory(memory) },
                            modifier = Modifier.testTag("delete_memory_${memory.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.vyom_hub_cd_delete_memory),
                                tint = DestructiveRed,
                            )
                        }
                    }
                }
            }
        }
    }
}
