package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.system.ConsoleArchiveCodec
import com.example.system.ConsoleBranch
import com.example.system.ConsoleCategory
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.system.ConsoleTextMetrics
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConsoleArchiveContent(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onContinueBranch: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf<ConsoleEntryKind?>(null) }
    var pendingDeleteBranch by remember { mutableStateOf<ConsoleBranch?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showInputSheet by remember { mutableStateOf(false) }
    var openReaderTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // branchId to entryId
    var largeCopyPayload by remember { mutableStateOf<Triple<String, String, String>?>(null) } // entryId, title, fullText
    var pendingCreateDocEntry by remember { mutableStateOf<Pair<String, String>?>(null) } // entryId to title
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }

    val scratchpadDraft by viewModel.consoleScratchpadState.collectAsStateWithLifecycle()

    val expandedMap = remember { mutableStateMapOf<String, Boolean>() }
    val firstBranchId = state.consoleBranches.firstOrNull()?.id
    LaunchedEffect(firstBranchId) {
        if (firstBranchId != null && !expandedMap.containsKey(firstBranchId)) {
            expandedMap[firstBranchId] = true
        }
    }

    var filteredBranches by remember { mutableStateOf(state.consoleBranches) }
    LaunchedEffect(state.consoleBranches, searchQuery, selectedKind) {
        if (searchQuery.isBlank()) {
            isSearching = false
            filteredBranches = ConsoleArchiveCodec.filterBranches(
                branches = state.consoleBranches,
                query = "",
                kindFilter = selectedKind,
            )
        } else {
            isSearching = true
            delay(180L)
            filteredBranches = viewModel.searchConsoleBranchesStreaming(
                branches = state.consoleBranches,
                query = searchQuery,
                kindFilter = selectedKind,
            )
            isSearching = false
        }
    }

    fun showFeedback(msg: String) {
        statusBanner = msg
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(3_200L)
            statusBanner = null
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importDocumentUriToConsole(context, uri, sourceLabel = "File Import") { _, msg ->
                showFeedback(msg)
            }
        }
    }

    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val pending = pendingCreateDocEntry
        pendingCreateDocEntry = null
        if (uri != null && pending != null) {
            viewModel.writeConsoleEntryToDocumentUri(context, pending.first, uri) { _, msg ->
                showFeedback(msg)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Summary & Actions Header
        HudGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.container)
                            .border(1.dp, palette.borderSoft, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.console_branches_count, state.consoleBranches.size),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color.White,
                        )
                        val totalEntries = remember(state.consoleBranches) {
                            state.consoleBranches.sumOf { it.entries.size }
                        }
                        val totalBytes = remember(state.consoleBranches) {
                            state.consoleBranches.sumOf { b -> b.entries.sumOf { it.byteSize } }
                        }
                        Text(
                            text = "${stringResource(R.string.console_entries_count, totalEntries)} · ${ConsoleTextMetrics.formatByteSize(totalBytes)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.6.sp,
                            ),
                            color = TextMuted,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showInputSheet = true },
                        modifier = Modifier.testTag("console_new_branch_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.console_new_branch_cd),
                            tint = palette.accent,
                        )
                    }
                    IconButton(
                        onClick = { showClearAllDialog = true },
                        enabled = state.consoleBranches.isNotEmpty(),
                        modifier = Modifier.testTag("console_clear_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = stringResource(R.string.console_clear_all_cd),
                            tint = if (state.consoleBranches.isNotEmpty()) DestructiveRed else TextDim,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = statusBanner != null) {
            statusBanner?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.container,
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = palette.accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = stringResource(R.string.console_search_hint),
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = palette.accent.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.console_cancel),
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = BorderSubtle,
                focusedContainerColor = CardDark.copy(alpha = 0.9f),
                unfocusedContainerColor = CardDark.copy(alpha = 0.72f),
                focusedTextColor = TextBody,
                unfocusedTextColor = TextBody,
                cursorColor = palette.accent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("console_search_input"),
        )

        if (isSearching) {
            Text(
                text = stringResource(R.string.console_search_streaming),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = palette.accent,
            )
        }

        // Filter chips (includes Notes!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_all),
                selected = selectedKind == null,
                onClick = { selectedKind = null },
                tag = "console_filter_all",
            )
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_voice),
                selected = selectedKind == ConsoleEntryKind.VOICE_INPUT,
                onClick = { selectedKind = ConsoleEntryKind.VOICE_INPUT },
                tag = "console_filter_voice",
            )
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_chat),
                selected = selectedKind == ConsoleEntryKind.TEXT_INPUT,
                onClick = { selectedKind = ConsoleEntryKind.TEXT_INPUT },
                tag = "console_filter_chat",
            )
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_replies),
                selected = selectedKind == ConsoleEntryKind.JARVIS_REPLY,
                onClick = { selectedKind = ConsoleEntryKind.JARVIS_REPLY },
                tag = "console_filter_replies",
            )
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_vision),
                selected = selectedKind == ConsoleEntryKind.VISION,
                onClick = { selectedKind = ConsoleEntryKind.VISION },
                tag = "console_filter_vision",
            )
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_notes),
                selected = selectedKind == ConsoleEntryKind.NOTE,
                onClick = { selectedKind = ConsoleEntryKind.NOTE },
                tag = "console_filter_notes",
            )
            ConsoleFilterChip(
                label = stringResource(R.string.console_filter_system),
                selected = selectedKind == ConsoleEntryKind.SYSTEM,
                onClick = { selectedKind = ConsoleEntryKind.SYSTEM },
                tag = "console_filter_system",
            )
        }

        // Empty states vs Branch cards
        when {
            state.consoleBranches.isEmpty() -> {
                HudGlassCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(palette.container)
                                .border(1.dp, palette.borderSoft, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.console_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.console_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            filteredBranches.isEmpty() -> {
                HudGlassCard {
                    Text(
                        text = stringResource(R.string.console_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                    )
                }
            }

            else -> {
                filteredBranches.forEach { branch ->
                    val autoExpanded = searchQuery.isNotBlank() || selectedKind != null
                    val expanded = autoExpanded || (expandedMap[branch.id] == true)
                    val isActiveBranch = branch.id == state.activeConsoleBranchId
                    ConsoleBranchCard(
                        branch = branch,
                        expanded = expanded,
                        isActive = isActiveBranch,
                        onToggleExpand = { expandedMap[branch.id] = !(expandedMap[branch.id] == true) },
                        onContinueBranch = {
                            if (viewModel.loadConsoleBranchIntoActiveContext(branch.id)) {
                                onContinueBranch()
                            }
                        },
                        onShareBranch = { viewModel.shareConsoleBranch(context, branch) },
                        onRequestDeleteBranch = { pendingDeleteBranch = branch },
                        onOpenEntry = { entry -> openReaderTarget = branch.id to entry.id },
                        onAppendClipboardToEntry = { entry ->
                            viewModel.appendClipboardToConsoleEntry(entry.id) { _, msg -> showFeedback(msg) }
                        },
                        onCopyEntry = { entry ->
                            scope.launch {
                                val full = viewModel.readConsoleEntryFullText(entry.id)
                                val bytes = ConsoleTextMetrics.utf8ByteLength(full)
                                if (bytes <= ConsoleTextMetrics.SAFE_CLIPBOARD_DIRECT_BYTES) {
                                    val ok = copyTextSafelyToClipboard(context, branch.title, full)
                                    showFeedback(
                                        if (ok) "Copied ${ConsoleTextMetrics.formatByteSize(bytes)}."
                                        else "Copy failed — open reader to export.",
                                    )
                                } else {
                                    largeCopyPayload = Triple(entry.id, branch.title, full)
                                }
                            }
                        },
                        onDeleteEntry = { entryId -> viewModel.deleteConsoleEntry(branch.id, entryId) },
                    )
                }
            }
        }
    }

    if (showInputSheet) {
        ConsoleVaultInputSheet(
            onDismiss = { showInputSheet = false },
            onPasteClipboard = {
                viewModel.pasteClipboardToNewConsoleBranch(context) { _, _, msg ->
                    showFeedback(msg)
                }
            },
            onOpenScratchpad = {
                viewModel.openConsoleScratchpad(category = ConsoleCategory.NOTE)
            },
            onImportFile = {
                openDocLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
            },
            onNewBlankBranch = {
                val newId = viewModel.startNewConsoleBranch()
                expandedMap[newId] = true
            },
        )
    }

    if (scratchpadDraft.isOpen) {
        ConsoleScratchpadDialog(
            draft = scratchpadDraft,
            onTitleChange = viewModel::updateConsoleScratchpadTitle,
            onBodyChange = viewModel::updateConsoleScratchpadBody,
            onCategoryChange = viewModel::updateConsoleScratchpadCategory,
            onPasteFromClipboard = {
                val clip = viewModel.readClipboardText()
                if (clip.isBlank()) {
                    showFeedback("Clipboard is empty.")
                } else {
                    val combined = if (scratchpadDraft.body.isBlank()) clip else "${scratchpadDraft.body}\n\n$clip"
                    viewModel.updateConsoleScratchpadBody(combined)
                }
            },
            onDismiss = viewModel::closeConsoleScratchpad,
            onSave = {
                viewModel.commitConsoleScratchpad {
                    showFeedback("Saved to Unlimited Vault.")
                }
            },
        )
    }

    openReaderTarget?.let { (branchId, entryId) ->
        val branch = state.consoleBranches.firstOrNull { it.id == branchId }
        val entry = branch?.entries?.firstOrNull { it.id == entryId }
        if (branch != null && entry != null) {
            ConsoleLargeDocumentReaderDialog(
                branchTitle = branch.title,
                entry = entry,
                viewModel = viewModel,
                onDismiss = { openReaderTarget = null },
                onEdit = {
                    openReaderTarget = null
                    viewModel.openConsoleEntryForEdit(branch.id, entry)
                },
                onAppendClipboard = {
                    viewModel.appendClipboardToConsoleEntry(entry.id) { _, msg -> showFeedback(msg) }
                },
                onRequestLargeCopy = { fullText ->
                    largeCopyPayload = Triple(entry.id, branch.title, fullText)
                },
                onExportTxt = {
                    viewModel.exportConsoleEntryToFileShare(context, branch.title, entry.id, "txt") { _, msg ->
                        showFeedback(msg)
                    }
                },
                onExportMd = {
                    viewModel.exportConsoleEntryToFileShare(context, branch.title, entry.id, "md") { _, msg ->
                        showFeedback(msg)
                    }
                },
                onSaveToDevice = {
                    val slug = branch.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "zio_vault_note" }
                    pendingCreateDocEntry = entry.id to "$slug.txt"
                    createDocLauncher.launch("$slug.txt")
                },
                onFeedback = ::showFeedback,
            )
        } else {
            LaunchedEffect(Unit) { openReaderTarget = null }
        }
    }

    largeCopyPayload?.let { (entryId, title, fullText) ->
        ConsoleLargeCopyExportDialog(
            title = title,
            fullText = fullText,
            onDismiss = { largeCopyPayload = null },
            onShareTxt = {
                viewModel.exportConsoleEntryToFileShare(context, title, entryId, "txt") { _, msg -> showFeedback(msg) }
            },
            onShareMd = {
                viewModel.exportConsoleEntryToFileShare(context, title, entryId, "md") { _, msg -> showFeedback(msg) }
            },
            onSaveToDevice = {
                val slug = title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "zio_vault_note" }
                pendingCreateDocEntry = entryId to "$slug.txt"
                createDocLauncher.launch("$slug.txt")
            },
            onFeedback = ::showFeedback,
        )
    }

    pendingDeleteBranch?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBranch = null },
            containerColor = CardDark,
            titleContentColor = Color.White,
            textContentColor = TextBody,
            title = { Text(stringResource(R.string.console_delete_branch_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.console_delete_branch_body,
                        target.title,
                        target.entries.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteConsoleBranch(target.id)
                        expandedMap.remove(target.id)
                        pendingDeleteBranch = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = DestructiveRed),
                    modifier = Modifier.testTag("console_confirm_delete_branch"),
                ) {
                    Text(stringResource(R.string.console_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteBranch = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                ) {
                    Text(stringResource(R.string.console_cancel))
                }
            },
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = CardDark,
            titleContentColor = Color.White,
            textContentColor = TextBody,
            title = { Text(stringResource(R.string.console_clear_all_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.console_clear_all_body,
                        state.consoleBranches.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearConsoleArchive()
                        expandedMap.clear()
                        showClearAllDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = DestructiveRed),
                    modifier = Modifier.testTag("console_confirm_clear_all"),
                ) {
                    Text(stringResource(R.string.console_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearAllDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                ) {
                    Text(stringResource(R.string.console_cancel))
                }
            },
        )
    }
}

@Composable
private fun ConsoleFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val palette = LocalOrbPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) palette.container else MutedDark.copy(alpha = 0.7f),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) palette.accent else BorderSubtle,
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) palette.accent else TextBody,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ConsoleBranchCard(
    branch: ConsoleBranch,
    expanded: Boolean,
    isActive: Boolean,
    onToggleExpand: () -> Unit,
    onContinueBranch: () -> Unit,
    onShareBranch: () -> Unit,
    onRequestDeleteBranch: () -> Unit,
    onOpenEntry: (ConsoleEntry) -> Unit,
    onAppendClipboardToEntry: (ConsoleEntry) -> Unit,
    onCopyEntry: (ConsoleEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val branchTime = remember(branch.updatedAtMillis) {
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(branch.updatedAtMillis))
    }

    HudGlassCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggleExpand)
                    .testTag("console_branch_header_${branch.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (branch.isLiveSession) Icons.Rounded.GraphicEq else Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = if (isActive) palette.primary else palette.accent,
                    modifier = Modifier.size(18.dp),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = branch.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isActive) {
                            TinyConsolePill(
                                text = stringResource(R.string.console_active_badge),
                                bg = palette.primary.copy(alpha = 0.2f),
                                fg = palette.primary,
                            )
                        } else if (branch.isLiveSession) {
                            TinyConsolePill(
                                text = stringResource(R.string.console_live_badge),
                                bg = palette.container,
                                fg = palette.accent,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$branchTime · ${stringResource(R.string.console_entries_count, branch.entries.size)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = TextMuted,
                        maxLines = 1,
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(20.dp),
                )
            }

            // Branch quick actions row (continue + share + delete sub-branch)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onContinueBranch,
                    enabled = branch.entries.isNotEmpty(),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("console_continue_branch_${branch.id}"),
                ) {
                    Text(
                        text = if (isActive) "Active Thread" else "Continue Chat",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShareBranch,
                        enabled = branch.entries.isNotEmpty(),
                        modifier = Modifier.testTag("console_share_branch_${branch.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.console_share_branch_cd),
                            tint = if (branch.entries.isNotEmpty()) palette.accent else TextDim,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onRequestDeleteBranch,
                        modifier = Modifier.testTag("console_delete_branch_${branch.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.console_delete_branch_cd),
                            tint = DestructiveRed,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (branch.entries.isEmpty()) {
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                        Text(
                            text = stringResource(R.string.console_no_matches),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextDim,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        branch.entries.forEach { entry ->
                            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                            ConsoleEntryRow(
                                entry = entry,
                                onOpen = { onOpenEntry(entry) },
                                onAppendClipboard = { onAppendClipboardToEntry(entry) },
                                onCopy = { onCopyEntry(entry) },
                                onDelete = { onDeleteEntry(entry.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleEntryRow(
    entry: ConsoleEntry,
    onOpen: () -> Unit,
    onAppendClipboard: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val entryTime = remember(entry.timestampMillis) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMillis))
    }

    val (badgeBg, badgeFg) = when (entry.kind) {
        ConsoleEntryKind.VOICE_INPUT -> palette.primary.copy(alpha = 0.22f) to palette.primary
        ConsoleEntryKind.TEXT_INPUT -> palette.container to palette.accent
        ConsoleEntryKind.JARVIS_REPLY -> palette.accent.copy(alpha = 0.16f) to palette.accent
        ConsoleEntryKind.VISION -> Color(0xFF4F46E5).copy(alpha = 0.28f) to Color(0xFFC7D2FE)
        ConsoleEntryKind.NOTE -> palette.primary.copy(alpha = 0.26f) to palette.accent
        ConsoleEntryKind.SYSTEM -> MutedDark to TextMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 6.dp)
            .testTag("console_entry_row_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TinyConsolePill(text = entry.kind.label, bg = badgeBg, fg = badgeFg)
            if (entry.localOnlyLargeBlob) {
                TinyConsolePill(
                    text = stringResource(R.string.console_local_only_badge),
                    bg = palette.primary.copy(alpha = 0.18f),
                    fg = palette.primary,
                )
            }
            entry.routeLabel?.let { route ->
                val isUpgraded = route.contains("upgraded", ignoreCase = true)
                val isHigh = isUpgraded || route == "DEEP" || route.equals("High", ignoreCase = true)
                TinyConsolePill(
                    text = route,
                    bg = when {
                        isUpgraded -> palette.primary.copy(alpha = 0.24f)
                        isHigh -> palette.container
                        else -> MutedDark
                    },
                    fg = when {
                        isUpgraded -> palette.primary
                        isHigh -> palette.accent
                        else -> TextMuted
                    },
                )
            }
            entry.modelName?.takeIf { it.isNotBlank() }?.let { mdl ->
                Text(
                    text = mdl,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 100.dp),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = entryTime,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                color = TextDim,
            )
        }

        // Only render lightweight 240-char preview snippet inside the list for 60 FPS scrolling!
        Text(
            text = entry.displayPreview,
            style = MaterialTheme.typography.bodySmall,
            color = if (entry.kind == ConsoleEntryKind.SYSTEM) TextMuted else TextBody,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${ConsoleTextMetrics.formatCount(entry.wordCount)} w • ${ConsoleTextMetrics.formatCount(entry.charCount)} ch • ${ConsoleTextMetrics.formatByteSize(entry.byteSize)}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                color = TextDim,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onOpen,
                    modifier = Modifier.testTag("console_open_entry_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = "Open full document reader",
                        tint = palette.accent,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(
                    onClick = onAppendClipboard,
                    modifier = Modifier.testTag("console_append_entry_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryAdd,
                        contentDescription = "Append clipboard",
                        tint = palette.accent,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("console_copy_entry_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy entry",
                        tint = TextMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("console_delete_entry_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.console_delete_entry_cd),
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TinyConsolePill(
    text: String,
    bg: Color,
    fg: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}
