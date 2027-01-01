package com.example.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.VyomLauncherAgentBridge
import com.example.launcher.security.EncryptedFileVault
import com.example.launcher.security.IntruderAuditVault
import com.example.launcher.security.PrivateNoteEntry
import com.example.launcher.security.PrivateNoteVault
import com.example.launcher.security.PrivateSpaceShareHelper
import com.example.launcher.security.PrivateSpaceTab
import com.example.launcher.security.VaultFileEntry
import com.example.launcher.security.VaultFileType
import com.example.launcher.security.VyomPrivacyEngine
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified VYOM Private Space:
 * Combines Hidden Apps, AES-256 Encrypted Photos & Videos, Encrypted Files, and Encrypted Private Notes
 * with zero-permission import, App Sharing (APK / Play Link), File/Media/Note Sharing, and PC VYOM handoff.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivateSpaceDialog(
    initialTab: PrivateSpaceTab = PrivateSpaceTab.ALL,
    hiddenApps: List<LauncherAppEntry>,
    visibleApps: List<LauncherAppEntry>,
    lockedPackages: Set<String>,
    vaultUnlocked: Boolean,
    iconPackPackage: String,
    hasCustomPin: Boolean,
    allowBiometric: Boolean,
    onUnlockWithPin: (String) -> Boolean,
    onUnlockWithBiometric: () -> Unit,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onHideApp: (String) -> Unit,
    onUnhideApp: (String) -> Unit,
    onToggleAppLock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val scope = rememberCoroutineScope()
    val fileEntries by EncryptedFileVault.entries.collectAsStateWithLifecycle()
    val noteEntries by PrivateNoteVault.notes.collectAsStateWithLifecycle()
    val privacyCfg by VyomPrivacyEngine.config.collectAsStateWithLifecycle()
    val unreadIntruderCount by VyomPrivacyEngine.unreadIntruderCount.collectAsStateWithLifecycle()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var authError by remember(vaultUnlocked) { mutableStateOf<String?>(null) }
    var failedPinAttempts by remember(vaultUnlocked) { mutableStateOf(0) }
    var pendingExportEntry by remember { mutableStateOf<VaultFileEntry?>(null) }
    var shareTargetApp by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var editingNote by remember { mutableStateOf<PrivateNoteEntry?>(null) }
    var showNewNoteEditor by remember { mutableStateOf(false) }
    var showAddAppsPicker by remember { mutableStateOf(false) }
    var showPrivacySuite by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        VyomPrivacyEngine.ensureLoaded(context)
    }

    LaunchedEffect(vaultUnlocked) {
        if (vaultUnlocked) {
            withContext(Dispatchers.IO) {
                EncryptedFileVault.loadEntries(context)
                PrivateNoteVault.loadNotes(context)
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris ->
        if (uris.isNotEmpty()) {
            busy = true
            scope.launch {
                var okCount = 0
                var lastErr: String? = null
                withContext(Dispatchers.IO) {
                    uris.forEach { uri ->
                        val res = EncryptedFileVault.importFromUri(context, uri)
                        if (res.isSuccess) okCount++ else lastErr = res.exceptionOrNull()?.message
                    }
                }
                busy = false
                message = if (okCount > 0) {
                    "Encrypted $okCount media item(s) in Private Space."
                } else {
                    lastErr ?: "Import failed."
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            busy = true
            scope.launch {
                var okCount = 0
                var lastErr: String? = null
                withContext(Dispatchers.IO) {
                    uris.forEach { uri ->
                        val res = EncryptedFileVault.importFromUri(context, uri)
                        if (res.isSuccess) okCount++ else lastErr = res.exceptionOrNull()?.message
                    }
                }
                busy = false
                message = if (okCount > 0) {
                    "Encrypted $okCount file(s) in Private Space."
                } else {
                    lastErr ?: "Import failed."
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { destUri ->
        val entry = pendingExportEntry
        pendingExportEntry = null
        if (destUri != null && entry != null) {
            busy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) { EncryptedFileVault.exportToUri(context, entry, destUri) }
                busy = false
                message = if (res.isSuccess) "Restored ${entry.displayName}." else (res.exceptionOrNull()?.message ?: "Export failed.")
            }
        }
    }

    if (!vaultUnlocked) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            SecurityLockGateContent(
                title = "Unlock Private Space",
                subtitle = "Hidden Apps · Photos · Videos · Files · Encrypted Notes",
                hasCustomPin = hasCustomPin,
                allowBiometric = allowBiometric,
                errorMessage = authError,
                onPinSubmit = { pin ->
                    if (onUnlockWithPin(pin)) {
                        authError = null
                        failedPinAttempts = 0
                    } else if (VyomPrivacyEngine.verifyDecoyPin(pin)) {
                        authError = null
                        failedPinAttempts = 0
                        VyomPrivacyEngine.activateDecoyMode()
                        onDismiss()
                    } else {
                        failedPinAttempts += 1
                        authError = "Incorrect PIN. Try again."
                        val attemptNum = failedPinAttempts
                        val takeSelfie = attemptNum >= privacyCfg.intruderAttemptThreshold
                        scope.launch(Dispatchers.IO) {
                            IntruderAuditVault.recordFailedUnlock(
                                context = context,
                                targetPackage = "vyom_private_space",
                                surfaceLabel = "Private Space Vault",
                                failedAttempts = attemptNum,
                                attemptSelfie = takeSelfie,
                            )
                        }
                    }
                },
                onBiometricClick = onUnlockWithBiometric,
                onCancel = onDismiss,
            )
        }
        return
    }

    val filteredApps = remember(hiddenApps, searchQuery) {
        hiddenApps.filter { LauncherBackupCodec.fuzzyMatches(searchQuery, it.displayLabel) }
    }
    val mediaFiles = remember(fileEntries, searchQuery) {
        fileEntries.filter {
            (it.fileType == VaultFileType.PHOTO || it.fileType == VaultFileType.VIDEO) &&
                LauncherBackupCodec.fuzzyMatches(searchQuery, it.displayName)
        }
    }
    val docFiles = remember(fileEntries, searchQuery) {
        fileEntries.filter {
            it.fileType != VaultFileType.PHOTO && it.fileType != VaultFileType.VIDEO &&
                LauncherBackupCodec.fuzzyMatches(searchQuery, it.displayName)
        }
    }
    val filteredNotes = remember(noteEntries, searchQuery) {
        noteEntries.filter {
            searchQuery.isBlank() ||
                LauncherBackupCodec.fuzzyMatches(searchQuery, it.title) ||
                it.body.contains(searchQuery.trim(), ignoreCase = true) ||
                it.tag.contains(searchQuery.trim(), ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag("private_space_dialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Private Space", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${hiddenApps.size} apps · ${fileEntries.size} files · ${noteEntries.size} notes",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                    )
                }
                IconButton(
                    onClick = { showPrivacySuite = true },
                    modifier = Modifier.testTag("vault_open_privacy_suite_btn"),
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadIntruderCount > 0) {
                                Badge {
                                    Text(unreadIntruderCount.coerceAtMost(99).toString())
                                }
                            }
                        },
                    ) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = "Open Privacy Suite",
                            tint = palette.accent,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Lock & Close Private Space", tint = palette.accent)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("vault_hide_media_btn"),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Media")
                    }
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("vault_hide_file_btn"),
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("File", color = palette.accent)
                    }
                    OutlinedButton(
                        onClick = { showNewNoteEditor = true },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("private_space_add_note_btn"),
                    ) {
                        Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Note", color = palette.accent)
                    }
                    OutlinedButton(
                        onClick = { showAddAppsPicker = true },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("private_space_add_app_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("App", color = palette.accent)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("Search private apps, media, files, or notes…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = TextMuted)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("private_space_search_input"),
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PrivateSpaceTab.entries) { tab ->
                        val count = when (tab) {
                            PrivateSpaceTab.ALL -> hiddenApps.size + fileEntries.size + noteEntries.size
                            PrivateSpaceTab.APPS -> hiddenApps.size
                            PrivateSpaceTab.MEDIA -> fileEntries.count { it.fileType == VaultFileType.PHOTO || it.fileType == VaultFileType.VIDEO }
                            PrivateSpaceTab.FILES -> fileEntries.count { it.fileType != VaultFileType.PHOTO && it.fileType != VaultFileType.VIDEO }
                            PrivateSpaceTab.NOTES -> noteEntries.size
                        }
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text("${tab.label} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary.copy(alpha = 0.24f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("private_space_tab_${tab.name}"),
                        )
                    }
                }

                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = palette.accent, modifier = Modifier.size(16.dp))
                        Text("Processing encrypted vault…", color = palette.accent, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!message.isNullOrBlank()) {
                    Text(message.orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.accent)
                }

                val showApps = activeTab == PrivateSpaceTab.ALL || activeTab == PrivateSpaceTab.APPS
                val showMedia = activeTab == PrivateSpaceTab.ALL || activeTab == PrivateSpaceTab.MEDIA
                val showFiles = activeTab == PrivateSpaceTab.ALL || activeTab == PrivateSpaceTab.FILES
                val showNotes = activeTab == PrivateSpaceTab.ALL || activeTab == PrivateSpaceTab.NOTES

                val nothingShown = (!showApps || filteredApps.isEmpty()) &&
                    (!showMedia || mediaFiles.isEmpty()) &&
                    (!showFiles || docFiles.isEmpty()) &&
                    (!showNotes || filteredNotes.isEmpty())

                if (nothingShown) {
                    Text(
                        text = "Private Space is ready. Add apps, photos, videos, files, or encrypted notes above—and share any item safely anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    ) {
                        if (showApps && filteredApps.isNotEmpty()) {
                            item {
                                Text("PRIVATE APPS", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                            }
                            items(filteredApps, key = { "app_${it.packageName}" }) { app ->
                                PrivateSpaceAppRow(
                                    app = app,
                                    iconPackPackage = iconPackPackage,
                                    isAppLocked = app.packageName in lockedPackages,
                                    onLaunch = {
                                        onDismiss()
                                        onLaunchApp(app)
                                    },
                                    onShare = { shareTargetApp = app },
                                    onToggleLock = { onToggleAppLock(app.packageName) },
                                    onUnhide = { onUnhideApp(app.packageName) },
                                )
                            }
                        }

                        if (showNotes && filteredNotes.isNotEmpty()) {
                            item {
                                Text("ENCRYPTED NOTES", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                            }
                            items(filteredNotes, key = { "note_${it.id}" }) { note ->
                                PrivateSpaceNoteCard(
                                    note = note,
                                    onEdit = { editingNote = note },
                                    onTogglePin = {
                                        scope.launch(Dispatchers.IO) { PrivateNoteVault.togglePinned(context, note.id) }
                                    },
                                    onCopy = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText(note.title, "${note.title}\n${note.body}".trim()))
                                        message = "Copied \"${note.title}\" to clipboard."
                                    },
                                    onShare = {
                                        PrivateSpaceShareHelper.sharePrivateNote(context, note)
                                            .onFailure { message = it.message ?: "Unable to share note." }
                                    },
                                    onSendToPc = {
                                        scope.launch {
                                            val resp = VyomLauncherAgentBridge.sendClipboardToPc(
                                                context = context,
                                                text = "${note.title}\n${note.body}".trim(),
                                                title = note.title,
                                            )
                                            message = if (resp.ok) "Sent note to PC clipboard." else resp.summary
                                        }
                                    },
                                    onDelete = {
                                        scope.launch(Dispatchers.IO) { PrivateNoteVault.deleteNote(context, note.id) }
                                        message = "Deleted note \"${note.title}\"."
                                    },
                                )
                            }
                        }

                        val activeFiles = buildList {
                            if (showMedia) addAll(mediaFiles)
                            if (showFiles) addAll(docFiles)
                        }
                        if (activeFiles.isNotEmpty()) {
                            item {
                                Text("ENCRYPTED MEDIA & FILES", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                            }
                            items(activeFiles, key = { "file_${it.id}" }) { entry ->
                                PrivateSpaceFileRow(
                                    entry = entry,
                                    onOpen = {
                                        scope.launch {
                                            val fileRes = withContext(Dispatchers.IO) {
                                                EncryptedFileVault.decryptToPreviewFile(context, entry)
                                            }
                                            fileRes.onSuccess { file ->
                                                runCatching {
                                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(uri, entry.mimeType)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    context.startActivity(viewIntent)
                                                }.onFailure {
                                                    message = "No viewer app found for ${entry.displayName}."
                                                }
                                            }.onFailure {
                                                message = it.message ?: "Unable to open file."
                                            }
                                        }
                                    },
                                    onShare = {
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                PrivateSpaceShareHelper.shareVaultFile(context, entry)
                                            }
                                            if (res.isFailure) {
                                                message = res.exceptionOrNull()?.message ?: "Share failed."
                                            }
                                        }
                                    },
                                    onExport = {
                                        pendingExportEntry = entry
                                        exportLauncher.launch(entry.displayName)
                                    },
                                    onDelete = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { EncryptedFileVault.deleteEntry(context, entry.id) }
                                            message = "Deleted ${entry.displayName}."
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Lock & Close", color = palette.accent) }
        },
    )

    val appToShare = shareTargetApp
    if (appToShare != null) {
        ShareAppChoiceDialog(
            app = appToShare,
            onMessage = { message = it },
            onSendToPc = { target ->
                scope.launch {
                    val resp = VyomLauncherAgentBridge.openAppOnPc(context, target.displayLabel)
                    message = if (resp.ok) "Opened ${target.displayLabel} on PC." else resp.summary
                }
            },
            onDismiss = { shareTargetApp = null },
        )
    }

    if (showNewNoteEditor || editingNote != null) {
        PrivateNoteEditorDialog(
            initialNote = editingNote,
            onSave = { title, body, tag, pinned ->
                val targetId = editingNote?.id
                scope.launch(Dispatchers.IO) {
                    PrivateNoteVault.upsertNote(
                        context = context,
                        id = targetId,
                        title = title,
                        body = body,
                        tag = tag,
                        pinned = pinned,
                    )
                }
                message = "Note encrypted inside Private Space."
            },
            onDismiss = {
                showNewNoteEditor = false
                editingNote = null
            },
        )
    }

    if (showAddAppsPicker) {
        AddAppToPrivateSpaceDialog(
            visibleApps = visibleApps,
            hiddenPackages = hiddenApps.map { it.packageName }.toSet(),
            onMoveToPrivateSpace = { pkg ->
                onHideApp(pkg)
                message = "App moved to Private Space."
            },
            onDismiss = { showAddAppsPicker = false },
        )
    }

    if (showPrivacySuite) {
        val allKnownApps = remember(visibleApps, hiddenApps) {
            (visibleApps + hiddenApps).distinctBy { it.packageName }
        }
        VyomPrivacySuiteDialog(
            allApps = allKnownApps,
            onStatusMessage = { message = it },
            onDismiss = { showPrivacySuite = false },
        )
    }
}
