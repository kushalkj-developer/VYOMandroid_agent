package com.example.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherFolder
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

@Composable
fun SpatialFolderDialog(
    folder: LauncherFolder,
    allApps: List<LauncherAppEntry>,
    iconPackPackage: String,
    badgeCounts: Map<String, Int>,
    showNotificationDots: Boolean,
    showUnreadCounts: Boolean,
    onLaunch: (LauncherAppEntry) -> Unit,
    onRemoveApp: (String) -> Unit,
    onRenameFolder: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var editingTitle by remember(folder.title) { mutableStateOf(false) }
    var titleDraft by remember(folder.title) { mutableStateOf(folder.title) }

    val byPkg = remember(allApps) { allApps.associateBy { it.packageName } }
    val folderApps = remember(folder, byPkg) { folder.packageNames.mapNotNull { byPkg[it] } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("spatial_folder_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = palette.accent)
                if (editingTitle) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            if (titleDraft.isNotBlank()) {
                                onRenameFolder(titleDraft.trim())
                            }
                            editingTitle = false
                        },
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Save title", tint = palette.accent)
                    }
                } else {
                    Text(
                        text = folder.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        modifier = Modifier.weight(1f).clickable { editingTitle = true },
                    )
                    IconButton(onClick = { editingTitle = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename folder", tint = TextMuted)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close folder", tint = palette.accent)
                }
            }
        },
        text = {
            if (folderApps.isEmpty()) {
                Text(
                    text = "This folder is empty. Long press any app in the drawer to add it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                ) {
                    items(folderApps, key = { "folder_app_${it.packageName}" }) { app ->
                        Box {
                            LauncherAppTile(
                                entry = app,
                                iconPackPackage = iconPackPackage,
                                iconSize = 48.dp,
                                showLabel = true,
                                showNotificationDot = showNotificationDots,
                                showUnreadCount = showUnreadCounts,
                                unreadCount = badgeCounts[app.packageName] ?: 0,
                                shieldedByFocus = false,
                                onClick = {
                                    onDismiss()
                                    onLaunch(app)
                                },
                                onLongClick = { onRemoveApp(app.packageName) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = palette.accent)
            }
        },
    )
}
