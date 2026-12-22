package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.system.ConsoleCategory
import com.example.system.ConsoleEntry
import com.example.system.ConsoleTextMetrics
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsoleVaultInputSheet(
    onDismiss: () -> Unit,
    onPasteClipboard: () -> Unit,
    onOpenScratchpad: () -> Unit,
    onImportFile: () -> Unit,
    onNewBlankBranch: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardDark,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.console_vault_add_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.console_vault_add_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Spacer(modifier = Modifier.height(4.dp))

            VaultOptionTile(
                icon = Icons.Rounded.ContentPaste,
                title = stringResource(R.string.console_vault_paste_title),
                subtitle = stringResource(R.string.console_vault_paste_desc),
                accent = palette.accent,
                testTag = "vault_option_paste_clipboard",
                onClick = {
                    onDismiss()
                    onPasteClipboard()
                },
            )
            VaultOptionTile(
                icon = Icons.Rounded.EditNote,
                title = stringResource(R.string.console_vault_editor_title),
                subtitle = stringResource(R.string.console_vault_editor_desc),
                accent = palette.primary,
                testTag = "vault_option_scratchpad",
                onClick = {
                    onDismiss()
                    onOpenScratchpad()
                },
            )
            VaultOptionTile(
                icon = Icons.Rounded.FileUpload,
                title = stringResource(R.string.console_vault_import_title),
                subtitle = stringResource(R.string.console_vault_import_desc),
                accent = palette.accent,
                testTag = "vault_option_import_file",
                onClick = {
                    onDismiss()
                    onImportFile()
                },
            )

            // Share-to-Z.I.O info banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.container.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, palette.borderSoft),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.console_vault_share_tip_title),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                        Text(
                            text = stringResource(R.string.console_vault_share_tip_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onNewBlankBranch()
                },
                border = BorderStroke(1.dp, BorderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("vault_option_blank_branch"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.console_vault_blank_branch))
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun VaultOptionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MutedDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, palette.borderSoft.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.container)
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }
    }
}

/**
 * Full-screen Unlimited Scratchpad Editor backed STRICTLY by ViewModel StateFlow
 * (never rememberSaveable) so huge pastes never crash onSaveInstanceState.
 */
@Composable
fun ConsoleScratchpadDialog(
    draft: VoiceEngineViewModel.ConsoleScratchpadState,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onCategoryChange: (ConsoleCategory) -> Unit,
    onPasteFromClipboard: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val charCount = draft.body.length
    val wordCount = remember(draft.body) { ConsoleTextMetrics.countWords(draft.body) }
    val byteSize = remember(draft.body) { ConsoleTextMetrics.utf8ByteLength(draft.body) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
            color = VoidBlack,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("scratchpad_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = palette.accent,
                            )
                        }
                        Column {
                            Text(
                                text = if (draft.editingEntryId != null) "Edit Vault Entry" else "Unlimited Scratchpad",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                            Text(
                                text = "${ConsoleTextMetrics.formatCount(wordCount)} words • ${ConsoleTextMetrics.formatCount(charCount)} chars • ${ConsoleTextMetrics.formatByteSize(byteSize)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = palette.accent,
                            )
                        }
                    }

                    IconButton(
                        onClick = onPasteFromClipboard,
                        modifier = Modifier.testTag("scratchpad_paste_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = "Paste from clipboard",
                            tint = palette.accent,
                        )
                    }
                }

                // Title input (only when creating a new entry)
                if (draft.editingEntryId == null) {
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = onTitleChange,
                        placeholder = { Text(stringResource(R.string.console_scratchpad_title_hint), color = TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = CardDark,
                            unfocusedContainerColor = CardDark,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = palette.accent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scratchpad_title_input"),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            ConsoleCategory.NOTE,
                            ConsoleCategory.CHAT,
                            ConsoleCategory.REPLY,
                            ConsoleCategory.SYSTEM,
                        ).forEach { cat ->
                            val selected = draft.category == cat
                            Surface(
                                onClick = { onCategoryChange(cat) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) palette.container else MutedDark,
                                border = BorderStroke(1.dp, if (selected) palette.accent else BorderSubtle),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = cat.label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                        color = if (selected) palette.accent else TextBody,
                                    )
                                }
                            }
                        }
                    }
                }

                // Unlimited body text field
                OutlinedTextField(
                    value = draft.body,
                    onValueChange = onBodyChange,
                    placeholder = {
                        Text(stringResource(R.string.console_scratchpad_body_hint), color = TextMuted)
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 20.sp,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = CardDark,
                        unfocusedContainerColor = CardDark,
                        focusedTextColor = TextBody,
                        unfocusedTextColor = TextBody,
                        cursorColor = palette.accent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("scratchpad_body_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.console_cancel))
                    }
                    Button(
                        onClick = onSave,
                        enabled = draft.body.isNotBlank() && !draft.isSaving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("scratchpad_save_button"),
                    ) {
                        if (draft.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = VoidBlack,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.console_scratchpad_save), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Smooth 60 FPS Large-Document Reader.
 * Splits the entry's blob into ~4000-char chunks inside a LazyColumn with stable keys
 * wrapped in SelectionContainer, plus in-document Find-in-text with next/prev jump.
 */
@Composable
fun ConsoleLargeDocumentReaderDialog(
    branchTitle: String,
    entry: ConsoleEntry,
    viewModel: VoiceEngineViewModel,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onAppendClipboard: () -> Unit,
    onRequestLargeCopy: (String) -> Unit,
    onExportTxt: () -> Unit,
    onExportMd: () -> Unit,
    onSaveToDevice: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var chunks by remember(entry.id, entry.byteSize, entry.timestampMillis) { mutableStateOf<List<String>>(emptyList()) }
    var isLoading by remember(entry.id, entry.byteSize, entry.timestampMillis) { mutableStateOf(true) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var activeMatchIdx by remember { mutableIntStateOf(0) }
    var showExportMenu by remember { mutableStateOf(false) }

    LaunchedEffect(entry.id, entry.byteSize, entry.timestampMillis) {
        isLoading = true
        chunks = viewModel.readConsoleEntryChunks(entry.id, ConsoleTextMetrics.DEFAULT_READER_CHUNK_CHARS)
        isLoading = false
    }

    val matches = remember(chunks, findQuery) {
        ConsoleTextMetrics.findMatchesInChunks(chunks, findQuery)
    }

    LaunchedEffect(matches, findQuery) {
        activeMatchIdx = 0
        if (matches.isNotEmpty()) {
            listState.animateScrollToItem(matches[0].chunkIndex)
        }
    }

    fun jumpToMatch(delta: Int) {
        if (matches.isEmpty()) return
        val next = (activeMatchIdx + delta + matches.size) % matches.size
        activeMatchIdx = next
        scope.launch { listState.animateScrollToItem(matches[next].chunkIndex) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack)
                .windowInsetsPadding(WindowInsets.safeDrawing),
            color = VoidBlack,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark.copy(alpha = 0.96f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("reader_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = palette.accent,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = branchTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ReaderBadge(text = entry.category.label, bg = palette.container, fg = palette.accent)
                                if (entry.localOnlyLargeBlob) {
                                    ReaderBadge(
                                        text = stringResource(R.string.console_local_only_badge),
                                        bg = palette.primary.copy(alpha = 0.2f),
                                        fg = palette.primary,
                                    )
                                }
                                Text(
                                    text = "${ConsoleTextMetrics.formatCount(entry.wordCount)} w • ${ConsoleTextMetrics.formatCount(entry.charCount)} ch • ${ConsoleTextMetrics.formatByteSize(entry.byteSize)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                    ),
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            onClick = { showFindBar = !showFindBar },
                            modifier = Modifier.testTag("reader_toggle_find_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Find in text",
                                tint = if (showFindBar) palette.primary else palette.accent,
                            )
                        }
                    }

                    // Action bar: Append, Edit, Copy, Export
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReaderActionPill(
                            icon = Icons.Rounded.LibraryAdd,
                            label = stringResource(R.string.console_reader_append),
                            testTag = "reader_append_button",
                            onClick = onAppendClipboard,
                        )
                        ReaderActionPill(
                            icon = Icons.Rounded.EditNote,
                            label = stringResource(R.string.console_reader_edit),
                            testTag = "reader_edit_button",
                            onClick = onEdit,
                        )
                        ReaderActionPill(
                            icon = Icons.Rounded.ContentCopy,
                            label = stringResource(R.string.console_reader_copy),
                            testTag = "reader_copy_button",
                            onClick = {
                                scope.launch {
                                    val full = viewModel.readConsoleEntryFullText(entry.id)
                                    val bytes = ConsoleTextMetrics.utf8ByteLength(full)
                                    if (bytes <= ConsoleTextMetrics.SAFE_CLIPBOARD_DIRECT_BYTES) {
                                        val ok = copyTextSafelyToClipboard(context, branchTitle, full)
                                        onFeedback(
                                            if (ok) "Copied ${ConsoleTextMetrics.formatByteSize(bytes)} to clipboard."
                                            else "Copy failed — try Export.",
                                        )
                                    } else {
                                        onRequestLargeCopy(full)
                                    }
                                }
                            },
                        )
                        ReaderActionPill(
                            icon = Icons.Rounded.IosShare,
                            label = stringResource(R.string.console_reader_export),
                            testTag = "reader_export_button",
                            onClick = { showExportMenu = !showExportMenu },
                        )
                    }

                    AnimatedVisibility(visible = showExportMenu) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ReaderActionPill(
                                icon = Icons.Rounded.Description,
                                label = ".TXT",
                                testTag = "reader_export_txt",
                                onClick = {
                                    showExportMenu = false
                                    onExportTxt()
                                },
                            )
                            ReaderActionPill(
                                icon = Icons.Rounded.Description,
                                label = ".MD",
                                testTag = "reader_export_md",
                                onClick = {
                                    showExportMenu = false
                                    onExportMd()
                                },
                            )
                            ReaderActionPill(
                                icon = Icons.Rounded.Save,
                                label = "Save File",
                                testTag = "reader_export_save",
                                onClick = {
                                    showExportMenu = false
                                    onSaveToDevice()
                                },
                            )
                        }
                    }

                    AnimatedVisibility(visible = showFindBar) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OutlinedTextField(
                                value = findQuery,
                                onValueChange = { findQuery = it },
                                placeholder = { Text(stringResource(R.string.console_reader_find_hint), color = TextMuted) },
                                singleLine = true,
                                trailingIcon = {
                                    if (findQuery.isNotEmpty()) {
                                        IconButton(onClick = { findQuery = "" }) {
                                            Icon(Icons.Rounded.Clear, contentDescription = "Clear", tint = TextMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.accent,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedContainerColor = VoidBlack,
                                    unfocusedContainerColor = VoidBlack,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = palette.accent,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reader_find_input"),
                            )
                            Text(
                                text = if (matches.isEmpty()) "0/0" else "${activeMatchIdx + 1}/${matches.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = if (matches.isEmpty()) TextDim else palette.accent,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            IconButton(
                                onClick = { jumpToMatch(-1) },
                                enabled = matches.isNotEmpty(),
                                modifier = Modifier.testTag("reader_find_prev"),
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", tint = palette.accent)
                            }
                            IconButton(
                                onClick = { jumpToMatch(1) },
                                enabled = matches.isNotEmpty(),
                                modifier = Modifier.testTag("reader_find_next"),
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", tint = palette.accent)
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.7f))

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = palette.accent)
                            Text(
                                text = "Loading vault chunks…",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = TextMuted,
                            )
                        }
                    }
                } else {
                    val needle = findQuery.trim()
                    val activeMatch = matches.getOrNull(activeMatchIdx)
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("reader_chunk_list"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = chunks,
                                key = { index, _ -> "${entry.id}_chunk_$index" },
                            ) { chunkIndex, chunkText ->
                                val annotated = remember(chunkText, needle, activeMatch, chunkIndex) {
                                    if (needle.isEmpty()) {
                                        null
                                    } else {
                                        buildAnnotatedString {
                                            append(chunkText)
                                            var from = 0
                                            while (from <= chunkText.length - needle.length) {
                                                val found = chunkText.indexOf(needle, startIndex = from, ignoreCase = true)
                                                if (found < 0) break
                                                val isFocused = activeMatch != null &&
                                                    activeMatch.chunkIndex == chunkIndex &&
                                                    activeMatch.startInChunk == found
                                                addStyle(
                                                    style = SpanStyle(
                                                        background = if (isFocused) palette.primary else palette.accent.copy(alpha = 0.35f),
                                                        color = if (isFocused) VoidBlack else Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    start = found,
                                                    end = found + needle.length,
                                                )
                                                from = found + needle.length.coerceAtLeast(1)
                                            }
                                        }
                                    }
                                }
                                if (annotated != null) {
                                    Text(
                                        text = annotated,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 20.sp,
                                        ),
                                        color = TextBody,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    Text(
                                        text = chunkText,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 20.sp,
                                        ),
                                        color = TextBody,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderActionPill(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MutedDark,
        border = BorderStroke(1.dp, palette.borderSoft),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReaderBadge(text: String, bg: Color, fg: Color) {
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
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

/**
 * Smart Large Copy / Export Modal shown when an entry exceeds 200 KB so copying
 * never triggers TransactionTooLargeException.
 */
@Composable
fun ConsoleLargeCopyExportDialog(
    title: String,
    fullText: String,
    onDismiss: () -> Unit,
    onShareTxt: () -> Unit,
    onShareMd: () -> Unit,
    onSaveToDevice: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val safeChunks = remember(fullText) {
        ConsoleTextMetrics.splitIntoChunks(fullText, ConsoleTextMetrics.SAFE_COPY_CHUNK_CHARS)
    }
    var nextPartIndex by remember(fullText) { mutableIntStateOf(0) }
    val totalParts = safeChunks.size.coerceAtLeast(1)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = CardDark,
            border = BorderStroke(1.dp, palette.borderSoft),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.console_copy_modal_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextMuted)
                    }
                }
                Text(
                    text = stringResource(R.string.console_copy_modal_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )

                // Part progress
                val progress = if (totalParts == 0) 0f else (nextPartIndex.toFloat() / totalParts.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Safe Chunk Copy · ${safeChunks.size} parts (~18,000 chars each)",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = palette.accent,
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        color = palette.primary,
                        trackColor = MutedDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }

                Button(
                    onClick = {
                        val idx = nextPartIndex % totalParts
                        val chunk = safeChunks[idx]
                        val ok = copyTextSafelyToClipboard(
                            context = context,
                            label = "$title (Part ${idx + 1}/$totalParts)",
                            text = chunk,
                        )
                        if (ok) {
                            nextPartIndex = (idx + 1).coerceAtMost(totalParts)
                            onFeedback("Copied Part ${idx + 1} / $totalParts (${ConsoleTextMetrics.formatCount(chunk.length)} chars).")
                        } else {
                            onFeedback("Clipboard copy failed — use Export as file.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("large_copy_next_part_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    val displayPart = (nextPartIndex % totalParts) + 1
                    Text(
                        text = stringResource(R.string.console_copy_next_part, displayPart, totalParts),
                        fontWeight = FontWeight.Bold,
                    )
                }

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.6f))

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onShareTxt()
                    },
                    border = BorderStroke(1.dp, palette.borderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("large_export_txt_button"),
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.console_export_txt))
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onShareMd()
                    },
                    border = BorderStroke(1.dp, palette.borderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("large_export_md_button"),
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.console_export_md))
                }

                TextButton(
                    onClick = {
                        onDismiss()
                        onSaveToDevice()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("large_export_device_button"),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.console_export_save_device))
                }
            }
        }
    }
}

fun copyTextSafelyToClipboard(context: Context, label: String, text: String): Boolean {
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    } catch (_: Exception) {
        false
    }
}
