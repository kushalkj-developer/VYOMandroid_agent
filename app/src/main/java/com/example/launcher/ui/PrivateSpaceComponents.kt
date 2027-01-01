package com.example.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.security.EncryptedFileVault
import com.example.launcher.security.PrivateNoteEntry
import com.example.launcher.security.PrivateSpaceShareHelper
import com.example.launcher.security.VaultFileEntry
import com.example.launcher.security.VaultFileType
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ShareAppChoiceDialog(
    app: LauncherAppEntry,
    onMessage: (String) -> Unit = {},
    onSendToPc: ((LauncherAppEntry) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Share, contentDescription = null, tint = palette.accent)
                Text("Share ${app.displayLabel}", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val res = PrivateSpaceShareHelper.shareAppApk(context, app)
                        if (res.isFailure) {
                            PrivateSpaceShareHelper.shareAppPlayLink(context, app)
                            onMessage("Split APK protected by Android—shared Play Store link instead.")
                        }
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_app_apk_btn"),
                ) {
                    Icon(Icons.Rounded.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share APK File")
                }
                OutlinedButton(
                    onClick = {
                        PrivateSpaceShareHelper.shareAppPlayLink(context, app)
                        onDismiss()
                    },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_app_link_btn"),
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share Play Store Link", color = palette.accent)
                }
                if (onSendToPc != null) {
                    OutlinedButton(
                        onClick = {
                            onSendToPc(app)
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_app_pc_btn"),
                    ) {
                        Icon(Icons.Rounded.Computer, contentDescription = null, tint = TextBody, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open / Send to PC VYOM", color = TextBody)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = TextMuted) }
        },
    )
}

@Composable
internal fun PrivateSpaceAppRow(
    app: LauncherAppEntry,
    iconPackPackage: String,
    isAppLocked: Boolean,
    onLaunch: () -> Unit,
    onShare: () -> Unit,
    onToggleLock: () -> Unit,
    onUnhide: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MutedDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clickable(onClick = onLaunch)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            LauncherAppTile(
                entry = app,
                iconPackPackage = iconPackPackage,
                iconSize = 36.dp,
                showLabel = false,
                showNotificationDot = false,
                showUnreadCount = false,
                unreadCount = 0,
                shieldedByFocus = false,
                onClick = onLaunch,
                onLongClick = {},
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(app.displayLabel, style = MaterialTheme.typography.bodyMedium, color = TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (isAppLocked) "${app.category.label} · App Locked" else app.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isAppLocked) palette.accent else TextMuted,
                )
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share ${app.displayLabel}", tint = palette.accent, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onToggleLock) {
                Icon(
                    imageVector = if (isAppLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = if (isAppLocked) "Remove App Lock" else "Add App Lock",
                    tint = if (isAppLocked) palette.accent else TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onUnhide) {
                Icon(Icons.Rounded.Visibility, contentDescription = "Move back to Drawer", tint = TextBody, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun PrivateSpaceFileRow(
    entry: VaultFileEntry,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    var thumb by remember(entry.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.id, entry.hasThumbnail) {
        if (entry.hasThumbnail) {
            thumb = withContext(Dispatchers.IO) { EncryptedFileVault.decryptThumbnail(context, entry) }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MutedDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clickable(onClick = onOpen)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                val icon = when (entry.fileType) {
                    VaultFileType.VIDEO -> Icons.Rounded.Movie
                    VaultFileType.AUDIO -> Icons.Rounded.MusicNote
                    VaultFileType.DOCUMENT -> Icons.Rounded.Description
                    else -> Icons.Rounded.FolderOpen
                }
                Surface(shape = RoundedCornerShape(8.dp), color = CardDark, modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.displayName, style = MaterialTheme.typography.bodyMedium, color = TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entry.fileType.label} · ${formatVaultSize(entry.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share ${entry.displayName}", tint = palette.accent, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onExport) {
                Icon(Icons.Rounded.Download, contentDescription = "Restore ${entry.displayName}", tint = TextBody, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete permanently", tint = DestructiveRed, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun PrivateSpaceNoteCard(
    note: PrivateNoteEntry,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSendToPc: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MutedDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, if (note.pinned) palette.primary.copy(alpha = 0.55f) else BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onEdit),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (note.pinned) {
                    Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = palette.accent, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(note.tag.uppercase(Locale.US), style = MaterialTheme.typography.labelSmall, color = palette.accent)
            }
            if (note.preview.isNotBlank()) {
                Text(
                    text = note.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = onTogglePin) {
                    Icon(Icons.Rounded.PushPin, contentDescription = "Pin Note", tint = if (note.pinned) palette.accent else TextMuted, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit Note", tint = TextBody, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Note", tint = TextBody, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share Note", tint = palette.accent, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onSendToPc) {
                    Icon(Icons.Rounded.Computer, contentDescription = "Send Note to PC Clipboard", tint = palette.accent, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Note", tint = DestructiveRed, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrivateNoteEditorDialog(
    initialNote: PrivateNoteEntry?,
    onSave: (title: String, body: String, tag: String, pinned: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var title by remember(initialNote?.id) { mutableStateOf(initialNote?.title.orEmpty()) }
    var body by remember(initialNote?.id) { mutableStateOf(initialNote?.body.orEmpty()) }
    var tag by remember(initialNote?.id) { mutableStateOf(initialNote?.tag ?: "Personal") }
    var pinned by remember(initialNote?.id) { mutableStateOf(initialNote?.pinned ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text(if (initialNote == null) "New Encrypted Note" else "Edit Encrypted Note", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth().testTag("private_note_title_input"),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    minLines = 4,
                    maxLines = 8,
                    label = { Text("Encrypted note content…") },
                    modifier = Modifier.fillMaxWidth().testTag("private_note_body_input"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Personal", "Passcode", "Study", "PC Prompt").forEach { candidate ->
                        FilterChip(
                            selected = tag == candidate,
                            onClick = { tag = candidate },
                            label = { Text(candidate) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary.copy(alpha = 0.24f),
                                selectedLabelColor = palette.accent,
                            ),
                        )
                    }
                    FilterChip(
                        selected = pinned,
                        onClick = { pinned = !pinned },
                        label = { Text(if (pinned) "Pinned" else "Pin") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary.copy(alpha = 0.24f),
                            selectedLabelColor = palette.accent,
                        ),
                    )
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) } },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() || body.isNotBlank()) {
                        onSave(title, body, tag, pinned)
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier.testTag("private_note_save_btn"),
            ) {
                Text("Encrypt & Save")
            }
        },
    )
}

@Composable
internal fun AddAppToPrivateSpaceDialog(
    visibleApps: List<LauncherAppEntry>,
    hiddenPackages: Set<String>,
    onMoveToPrivateSpace: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(visibleApps, query) {
        visibleApps.filter { LauncherBackupCodec.fuzzyMatches(query, it.displayLabel) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text("Add Apps to Private Space", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search installed apps…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        val alreadyHidden = app.packageName in hiddenPackages
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onMoveToPrivateSpace(app.packageName) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.displayLabel, style = MaterialTheme.typography.bodyMedium, color = TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.category.label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            if (alreadyHidden) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "In Private Space", tint = palette.accent)
                            } else {
                                Text("Add", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                            }
                        }
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.35f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = palette.accent) } },
    )
}

internal fun formatVaultSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
