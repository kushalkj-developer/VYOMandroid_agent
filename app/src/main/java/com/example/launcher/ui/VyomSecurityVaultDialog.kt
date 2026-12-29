package com.example.launcher.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.security.EncryptedFileVault
import com.example.launcher.security.VaultFileEntry
import com.example.launcher.security.VaultFileType
import com.example.launcher.security.VyomSecurityVault
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun SecurityLockGateContent(
    title: String,
    subtitle: String,
    hasCustomPin: Boolean,
    allowBiometric: Boolean,
    errorMessage: String?,
    onPinSubmit: (String) -> Unit,
    onBiometricClick: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var pin by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = CardDark.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(22.dp),
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent, modifier = Modifier.size(36.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White, textAlign = TextAlign.Center)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted, textAlign = TextAlign.Center)

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = DestructiveRed, textAlign = TextAlign.Center)
            }

            if (hasCustomPin) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    repeat(6) { idx ->
                        val filled = idx < pin.length
                        Box(
                            modifier = Modifier
                                .size(if (filled) 14.dp else 12.dp)
                                .clip(CircleShape)
                                .background(if (filled) palette.accent else MutedDark),
                        )
                    }
                }

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { key ->
                                Surface(
                                    shape = CircleShape,
                                    color = MutedDark.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            when (key) {
                                                "CLR" -> pin = ""
                                                "DEL" -> pin = pin.dropLast(1)
                                                else -> if (pin.length < 6) pin += key
                                            }
                                        }
                                        .testTag("security_keypad_$key"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") {
                                            Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete", tint = TextBody, modifier = Modifier.size(20.dp))
                                        } else {
                                            Text(
                                                text = key,
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontSize = if (key == "CLR") 11.sp else 18.sp,
                                                    letterSpacing = 0.sp,
                                                ),
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val candidate = pin
                        pin = ""
                        onPinSubmit(candidate)
                    },
                    enabled = pin.length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("security_pin_unlock_btn"),
                ) {
                    Text("Unlock with PIN")
                }
            }

            if (allowBiometric || !hasCustomPin) {
                OutlinedButton(
                    onClick = onBiometricClick,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("security_bio_unlock_btn"),
                ) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Use Biometric / Device PIN", color = palette.accent)
                }
            }

            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", color = TextMuted)
            }
        }
    }
}

@Composable
fun PinSetupDialog(
    hasExistingPin: Boolean,
    onSavePin: (String) -> Unit,
    onClearPin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text(if (hasExistingPin) "Change Vault PIN" else "Set Hide & App Lock PIN", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter a 4–6 digit PIN. Stored only as a salted SHA-256 hash—never plaintext.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                OutlinedTextField(
                    value = pin1,
                    onValueChange = { pin1 = it.filter(Char::isDigit).take(6); error = null },
                    singleLine = true,
                    label = { Text("New PIN (4–6 digits)") },
                    modifier = Modifier.fillMaxWidth().testTag("pin_setup_first"),
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = { pin2 = it.filter(Char::isDigit).take(6); error = null },
                    singleLine = true,
                    label = { Text("Confirm PIN") },
                    modifier = Modifier.fillMaxWidth().testTag("pin_setup_confirm"),
                )
                if (!error.isNullOrBlank()) {
                    Text(error.orEmpty(), color = DestructiveRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = {
            Row {
                if (hasExistingPin) {
                    TextButton(onClick = { onClearPin(); onDismiss() }) {
                        Text("Remove PIN", color = DestructiveRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin1.length !in 4..6 -> error = "PIN must be 4 to 6 digits."
                        pin1 != pin2 -> error = "PINs do not match."
                        else -> {
                            onSavePin(pin1)
                            onDismiss()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier.testTag("pin_setup_save_btn"),
            ) {
                Text("Save PIN")
            }
        },
    )
}

@Composable
fun AppLockManagerDialog(
    allApps: List<LauncherAppEntry>,
    lockedPackages: Set<String>,
    onToggleLock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(allApps, query) {
        allApps.filter { LauncherBackupCodec.fuzzyMatches(query, it.displayLabel) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent)
                Text("App Lock (${lockedPackages.size})", color = Color.White, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextMuted) }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search apps to lock…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val isLocked = app.packageName in lockedPackages
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleLock(app.packageName) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.displayLabel, style = MaterialTheme.typography.bodyMedium, color = TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.category.label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(
                                checked = isLocked,
                                onCheckedChange = { onToggleLock(app.packageName) },
                                colors = SwitchDefaults.colors(checkedTrackColor = palette.primary, checkedThumbColor = VoidBlack),
                            )
                        }
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.35f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = palette.accent) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivateFileVaultDialog(
    vaultUnlocked: Boolean,
    hasCustomPin: Boolean,
    allowBiometric: Boolean,
    onUnlockWithPin: (String) -> Boolean,
    onUnlockWithBiometric: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val scope = rememberCoroutineScope()
    val entries by EncryptedFileVault.entries.collectAsStateWithLifecycle()

    var filterType by remember { mutableStateOf<VaultFileType?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var pendingExportEntry by remember { mutableStateOf<VaultFileEntry?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { EncryptedFileVault.loadEntries(context) }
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
                    "Encrypted $okCount item(s). Delete the original from Gallery if you want it completely hidden."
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
                    "Encrypted $okCount file(s). Delete the original copy if you want it hidden from file managers."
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

    val filtered = remember(entries, filterType) {
        if (filterType == null) entries else entries.filter { it.fileType == filterType }
    }

    if (!vaultUnlocked) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            SecurityLockGateContent(
                title = "Unlock File Vault",
                subtitle = "AES-256-GCM encrypted photos, videos & documents",
                hasCustomPin = hasCustomPin,
                allowBiometric = allowBiometric,
                errorMessage = authError,
                onPinSubmit = { pin ->
                    if (onUnlockWithPin(pin)) authError = null else authError = "Incorrect PIN."
                },
                onBiometricClick = onUnlockWithBiometric,
                onCancel = onDismiss,
            )
        }
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent)
                Text("Private File Vault", color = Color.White, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close Vault", tint = TextMuted) }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("vault_hide_media_btn"),
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Photos/Videos")
                        }
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("vault_hide_file_btn"),
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Any File", color = palette.accent)
                        }
                    }

                    Text(
                        text = "Files are AES-256 encrypted inside VYOM private storage. Because Android's picker keeps originals safe, delete originals from Gallery/Files after encrypting if needed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )

                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = palette.accent, modifier = Modifier.size(16.dp))
                            Text("Encrypting / decrypting…", color = palette.accent, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (!message.isNullOrBlank()) {
                        Text(message.orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.accent)
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = filterType == null,
                                onClick = { filterType = null },
                                label = { Text("All (${entries.size})") },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.primary.copy(alpha = 0.24f), selectedLabelColor = palette.accent),
                            )
                        }
                        items(VaultFileType.entries) { type ->
                            val count = entries.count { it.fileType == type }
                            FilterChip(
                                selected = filterType == type,
                                onClick = { filterType = type },
                                label = { Text("${type.label} ($count)") },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.primary.copy(alpha = 0.24f), selectedLabelColor = palette.accent),
                            )
                        }
                    }

                    if (filtered.isEmpty()) {
                        Text(
                            text = "Vault is empty. Tap Photos/Videos or Any File to encrypt items here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        ) {
                            items(filtered, key = { it.id }) { entry ->
                                VaultFileRow(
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
                                    onExport = {
                                        pendingExportEntry = entry
                                        exportLauncher.launch(entry.displayName)
                                    },
                                    onDelete = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { EncryptedFileVault.deleteEntry(context, entry.id) }
                                            message = "Permanently deleted ${entry.displayName}."
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close & Lock", color = palette.accent) }
        },
    )
}

@Composable
private fun VaultFileRow(
    entry: VaultFileEntry,
    onOpen: () -> Unit,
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
        shape = RoundedCornerShape(12.dp),
        color = MutedDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                val icon = when (entry.fileType) {
                    VaultFileType.VIDEO -> Icons.Rounded.Movie
                    VaultFileType.AUDIO -> Icons.Rounded.MusicNote
                    VaultFileType.DOCUMENT -> Icons.Rounded.Description
                    else -> Icons.Rounded.FolderOpen
                }
                Surface(shape = RoundedCornerShape(8.dp), color = CardDark, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(entry.displayName, style = MaterialTheme.typography.bodyMedium, color = TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entry.fileType.label} · ${formatSize(entry.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            IconButton(onClick = onExport) {
                Icon(Icons.Rounded.Download, contentDescription = "Restore file", tint = palette.accent, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete permanently", tint = DestructiveRed, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
