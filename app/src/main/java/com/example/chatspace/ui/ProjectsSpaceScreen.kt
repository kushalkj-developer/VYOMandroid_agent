package com.example.chatspace.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chatspace.extras.SavedPromptItem
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ChatWorkspace
import com.example.ui.theme.LocalOrbPalette

@Composable
fun ProjectsSpaceScreen(
    workspaces: List<ChatWorkspace>,
    selectedWorkspaceId: String,
    threads: List<ChatThread>,
    workspaceMemory: String,
    savedPrompts: List<SavedPromptItem>,
    onSelectWorkspace: (String) -> Unit,
    onCreateWorkspace: (String) -> Unit,
    onSaveWorkspaceMemory: (String) -> Unit,
    onAddPrompt: (title: String, content: String) -> Unit,
    onDeletePrompt: (String) -> Unit,
    onUsePromptInChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    var showCreateWsDialog by remember { mutableStateOf(false) }
    var newWsName by remember { mutableStateOf("") }
    var memoryDraft by remember(selectedWorkspaceId, workspaceMemory) { mutableStateOf(workspaceMemory) }
    var promptTitle by remember { mutableStateOf("") }
    var promptBody by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ChatMinimalColors.Canvas)
            .testTag("projects_space_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Section 1: Workspaces
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Workspaces",
                    style = MaterialTheme.typography.titleLarge,
                    color = ChatMinimalColors.TextPrimary,
                )
                OutlinedButton(
                    onClick = {
                        newWsName = ""
                        showCreateWsDialog = true
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("projects_new_workspace_btn"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Project")
                }
            }
        }

        items(workspaces, key = { it.id }) { ws ->
            val selected = ws.id == selectedWorkspaceId
            val count = threads.count { it.workspaceId == ws.id }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selected) ChatMinimalColors.PillSurface else ChatMinimalColors.SurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (selected) palette.accent.copy(alpha = 0.65f) else ChatMinimalColors.Hairline,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { onSelectWorkspace(ws.id) }
                    .testTag("project_workspace_card_${ws.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (selected) palette.accent else ChatMinimalColors.TextSecondary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ws.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ChatMinimalColors.TextPrimary,
                        )
                        Text(
                            text = "$count chat(s) · ${ws.rootPath.substringAfterLast('/')}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMinimalColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Section 2: Project Memory
        item {
            HorizontalDivider(color = ChatMinimalColors.Hairline)
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ChatMinimalColors.SurfaceElevated,
                border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = palette.accent)
                        Text(
                            text = "Encrypted Project Memory",
                            style = MaterialTheme.typography.titleMedium,
                            color = ChatMinimalColors.TextPrimary,
                        )
                    }
                    Text(
                        text = "Conventions, architecture notes, and goals injected into Chats and Code Agent turns for this workspace.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatMinimalColors.TextMuted,
                    )
                    OutlinedTextField(
                        value = memoryDraft,
                        onValueChange = { memoryDraft = it },
                        placeholder = { Text("Add workspace rules or notes…", color = ChatMinimalColors.TextMuted) },
                        minLines = 3,
                        maxLines = 7,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent.copy(alpha = 0.6f),
                            unfocusedBorderColor = ChatMinimalColors.Hairline,
                            focusedContainerColor = ChatMinimalColors.Canvas,
                            unfocusedContainerColor = ChatMinimalColors.Canvas,
                            focusedTextColor = ChatMinimalColors.TextPrimary,
                            unfocusedTextColor = ChatMinimalColors.TextPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("project_memory_input"),
                    )
                    Button(
                        onClick = { onSaveWorkspaceMemory(memoryDraft) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChatMinimalColors.WhiteActionBg,
                            contentColor = ChatMinimalColors.WhiteActionFg,
                        ),
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                            .testTag("project_memory_save_btn"),
                    ) {
                        Text("Save Memory", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Section 3: Saved Prompts & Skills
        item {
            HorizontalDivider(color = ChatMinimalColors.Hairline)
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = palette.accent)
                Text(
                    text = "Saved Prompts & Skills",
                    style = MaterialTheme.typography.titleLarge,
                    color = ChatMinimalColors.TextPrimary,
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ChatMinimalColors.SurfaceElevated,
                border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = promptTitle,
                        onValueChange = { promptTitle = it },
                        label = { Text("Prompt title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = promptBody,
                        onValueChange = { promptBody = it },
                        label = { Text("Reusable instruction") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (promptTitle.isNotBlank() && promptBody.isNotBlank()) {
                                onAddPrompt(promptTitle, promptBody)
                                promptTitle = ""
                                promptBody = ""
                            }
                        },
                        enabled = promptTitle.isNotBlank() && promptBody.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("projects_save_prompt_btn"),
                    ) {
                        Text("Save Prompt")
                    }
                }
            }
        }

        items(savedPrompts, key = { it.id }) { p ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ChatMinimalColors.PillSurface,
                border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onUsePromptInChat(p.content) },
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.title, style = MaterialTheme.typography.titleSmall, color = ChatMinimalColors.TextPrimary)
                        Text(
                            text = p.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChatMinimalColors.TextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onDeletePrompt(p.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete saved prompt", tint = Color(0xFFFF7A7A))
                    }
                }
            }
        }
    }

    if (showCreateWsDialog) {
        AlertDialog(
            onDismissRequest = { showCreateWsDialog = false },
            title = { Text("New Project Workspace") },
            text = {
                OutlinedTextField(
                    value = newWsName,
                    onValueChange = { newWsName = it },
                    label = { Text("Workspace name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateWorkspace(newWsName)
                        showCreateWsDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateWsDialog = false }) { Text("Cancel") }
            },
        )
    }
}
