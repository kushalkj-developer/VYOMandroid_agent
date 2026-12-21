package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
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
import com.example.R
import com.example.system.ConsoleArchiveCodec
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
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
    var searchQuery by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf<ConsoleEntryKind?>(null) }
    var pendingDeleteBranch by remember { mutableStateOf<ConsoleBranch?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }

    val expandedMap = remember { mutableStateMapOf<String, Boolean>() }
    val firstBranchId = state.consoleBranches.firstOrNull()?.id
    LaunchedEffect(firstBranchId) {
        if (firstBranchId != null && !expandedMap.containsKey(firstBranchId)) {
            expandedMap[firstBranchId] = true
        }
    }

    val filteredBranches = remember(state.consoleBranches, searchQuery, selectedKind) {
        ConsoleArchiveCodec.filterBranches(
            branches = state.consoleBranches,
            query = searchQuery,
            kindFilter = selectedKind,
        )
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
                        Text(
                            text = stringResource(R.string.console_entries_count, totalEntries),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.8.sp,
                            ),
                            color = TextMuted,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val newId = viewModel.startNewConsoleBranch()
                            expandedMap[newId] = true
                        },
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

        // Filter chips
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
                        onDeleteEntry = { entryId -> viewModel.deleteConsoleEntry(branch.id, entryId) },
                    )
                }
            }
        }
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
        ConsoleEntryKind.SYSTEM -> MutedDark to TextMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TinyConsolePill(text = entry.kind.label, bg = badgeBg, fg = badgeFg)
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
                        modifier = Modifier.widthIn(max = 120.dp),
                    )
                }
                if (entry.sourcesCount > 0) {
                    Text(
                        text = "${entry.sourcesCount} src",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = palette.accent.copy(alpha = 0.8f),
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
            Text(
                text = entry.text,
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.kind == ConsoleEntryKind.SYSTEM) TextMuted else TextBody,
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
