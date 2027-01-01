package com.example.chatspace.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.model.ChatMode
import com.example.chatspace.model.ChatSpaceSection
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ChatWorkspace
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ThinkingLevelOption
import com.example.ui.theme.LocalOrbPalette

@Composable
fun MinimalChatTopBar(
    activeSection: ChatSpaceSection,
    activeMode: ChatMode,
    activeModelLabel: String?,
    onOpenDrawer: () -> Unit,
    onOpenQuickSheet: () -> Unit,
    onReturnToChats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.testTag("chat_history_drawer_button"),
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val stroke = 2.dp.toPx()
                drawLine(
                    color = ChatMinimalColors.TextPrimary,
                    start = Offset(0f, size.height * 0.32f),
                    end = Offset(size.width * 0.92f, size.height * 0.32f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = ChatMinimalColors.TextPrimary,
                    start = Offset(0f, size.height * 0.68f),
                    end = Offset(size.width * 0.56f, size.height * 0.68f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }

        if (activeSection == ChatSpaceSection.CHATS && !activeModelLabel.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ChatMinimalColors.PillSurface,
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenQuickSheet),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (activeMode != ChatMode.CHAT) "${activeModelLabel} · ${activeMode.label}" else activeModelLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else if (activeSection != ChatSpaceSection.CHATS) {
            Text(
                text = activeSection.label,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                color = ChatMinimalColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(
            onClick = {
                if (activeSection == ChatSpaceSection.CHATS) onOpenQuickSheet()
                else onReturnToChats()
            },
            modifier = Modifier.testTag("chat_top_right_action_button"),
        ) {
            Icon(
                imageVector = if (activeSection == ChatSpaceSection.CHATS) {
                    Icons.Rounded.Tune
                } else {
                    Icons.Outlined.ChatBubbleOutline
                },
                contentDescription = if (activeSection == ChatSpaceSection.CHATS) {
                    "Model and mode options"
                } else {
                    "Return to Chats"
                },
                tint = if (activeSection == ChatSpaceSection.CHATS) {
                    ChatMinimalColors.TextPrimary
                } else {
                    palette.accent
                },
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun ClaudeStyleDrawerContent(
    activeSection: ChatSpaceSection,
    threads: List<ChatThread>,
    activeThreadId: String?,
    workspaces: List<ChatWorkspace>,
    selectedWorkspace: ChatWorkspace?,
    selectedWorkspaceFilterId: String?,
    searchQuery: String,
    onSelectSection: (ChatSpaceSection) -> Unit,
    onSearchChanged: (String) -> Unit,
    onFilterWorkspace: (String?) -> Unit,
    onNewChat: () -> Unit,
    onOpenThread: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onRename: (ChatThread) -> Unit,
    onExport: (ChatThread) -> Unit,
    onDelete: (ChatThread) -> Unit,
) {
    val palette = LocalOrbPalette.current
    var searchExpanded by remember { mutableStateOf(searchQuery.isNotBlank()) }
    var filterMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .background(ChatMinimalColors.Drawer)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // Brand Header: VYOM + Search icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "VYOM",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = ChatMinimalColors.TextPrimary,
                modifier = Modifier.padding(start = 6.dp),
            )
            IconButton(
                onClick = {
                    if (searchExpanded && searchQuery.isNotBlank()) {
                        onSearchChanged("")
                    }
                    searchExpanded = !searchExpanded
                },
                modifier = Modifier.testTag("drawer_search_toggle_btn"),
            ) {
                Icon(
                    imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (searchExpanded) "Close search" else "Search chats",
                    tint = ChatMinimalColors.TextPrimary,
                )
            }
        }

        AnimatedVisibility(visible = searchExpanded) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChanged,
                placeholder = { Text("Search chats…", color = ChatMinimalColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent.copy(alpha = 0.6f),
                    unfocusedBorderColor = ChatMinimalColors.Hairline,
                    focusedContainerColor = ChatMinimalColors.PillSurface,
                    unfocusedContainerColor = ChatMinimalColors.PillSurface,
                    focusedTextColor = ChatMinimalColors.TextPrimary,
                    unfocusedTextColor = ChatMinimalColors.TextPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 6.dp)
                    .testTag("drawer_search_input"),
            )
        }

        Spacer(Modifier.height(6.dp))

        // Primary Spaces
        DrawerSpaceRow(
            icon = Icons.Outlined.ChatBubbleOutline,
            label = "Chats",
            selected = activeSection == ChatSpaceSection.CHATS,
            testTag = "drawer_space_chats",
            onClick = { onSelectSection(ChatSpaceSection.CHATS) },
        )
        DrawerSpaceRow(
            icon = Icons.Outlined.Folder,
            label = "Projects",
            selected = activeSection == ChatSpaceSection.PROJECTS,
            testTag = "drawer_space_projects",
            onClick = { onSelectSection(ChatSpaceSection.PROJECTS) },
        )
        DrawerSpaceRow(
            icon = Icons.Rounded.Code,
            label = "Code",
            selected = activeSection == ChatSpaceSection.CODE,
            testTag = "drawer_space_code",
            onClick = { onSelectSection(ChatSpaceSection.CODE) },
        )
        DrawerSpaceRow(
            icon = Icons.Outlined.Image,
            label = "Image Studio",
            selected = activeSection == ChatSpaceSection.IMAGE_STUDIO,
            testTag = "drawer_space_image_studio",
            onClick = { onSelectSection(ChatSpaceSection.IMAGE_STUDIO) },
        )
        DrawerSpaceRow(
            icon = Icons.Outlined.Videocam,
            label = "Video Studio",
            selected = activeSection == ChatSpaceSection.VIDEO_STUDIO,
            testTag = "drawer_space_video_studio",
            onClick = { onSelectSection(ChatSpaceSection.VIDEO_STUDIO) },
        )

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = ChatMinimalColors.Hairline)
        Spacer(Modifier.height(8.dp))

        // Recents header + workspace filter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Recents",
                style = MaterialTheme.typography.labelLarge,
                color = ChatMinimalColors.TextSecondary,
                modifier = Modifier.padding(start = 6.dp),
            )
            Box {
                IconButton(
                    onClick = { filterMenuOpen = true },
                    modifier = Modifier.testTag("drawer_workspace_filter_btn"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = "Filter by project workspace",
                        tint = if (selectedWorkspaceFilterId != null) palette.accent else ChatMinimalColors.TextSecondary,
                        modifier = Modifier.size(19.dp),
                    )
                }
                DropdownMenu(expanded = filterMenuOpen, onDismissRequest = { filterMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("All workspaces") },
                        onClick = {
                            onFilterWorkspace(null)
                            filterMenuOpen = false
                        },
                    )
                    workspaces.forEach { ws ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = ws.name,
                                    fontWeight = if (selectedWorkspaceFilterId == ws.id) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                onFilterWorkspace(ws.id)
                                filterMenuOpen = false
                            },
                        )
                    }
                }
            }
        }

        // Recent conversation list
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (threads.isEmpty()) {
                item {
                    Text(
                        text = "No recent chats yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatMinimalColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }
            items(threads, key = { it.id }) { thread ->
                var menuOpen by remember(thread.id) { mutableStateOf(false) }
                val isCurrent = thread.id == activeThreadId && activeSection == ChatSpaceSection.CHATS
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCurrent) ChatMinimalColors.PillSurface else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onOpenThread(thread.id) }
                        .testTag("drawer_thread_${thread.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (thread.pinned) Icons.Rounded.PushPin else Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = if (thread.pinned) palette.accent else ChatMinimalColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = thread.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                            ),
                            color = if (isCurrent) ChatMinimalColors.TextPrimary else ChatMinimalColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Chat actions",
                                    tint = ChatMinimalColors.TextMuted,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                    text = { Text(if (thread.pinned) "Unpin" else "Pin") },
                                    onClick = { menuOpen = false; onTogglePin(thread.id) },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    text = { Text("Rename") },
                                    onClick = { menuOpen = false; onRename(thread) },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                    text = { Text("Export") },
                                    onClick = { menuOpen = false; onExport(thread) },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = Color(0xFFFF6B6B)) },
                                    text = { Text("Delete", color = Color(0xFFFF6B6B)) },
                                    onClick = { menuOpen = false; onDelete(thread) },
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Sticky Bottom Bar: Workspace Badge + High-contrast white "+ New chat" pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable { onSelectSection(ChatSpaceSection.PROJECTS) },
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.primary,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = selectedWorkspace?.name?.firstOrNull()?.uppercase() ?: "V",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFF141413),
                        )
                    }
                }
                Text(
                    text = selectedWorkspace?.name ?: "Default",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChatMinimalColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = onNewChat,
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ChatMinimalColors.WhiteActionBg,
                    contentColor = ChatMinimalColors.WhiteActionFg,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("drawer_new_chat_btn"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New chat", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DrawerSpaceRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) ChatMinimalColors.PillSurface else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) palette.accent else ChatMinimalColors.TextPrimary,
                modifier = Modifier.size(21.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = ChatMinimalColors.TextPrimary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelAndModeSheet(
    providers: List<ModelProviderConfig>,
    selectedProvider: ModelProviderConfig?,
    activeMode: ChatMode,
    actionLogCount: Int,
    onSelectProvider: (String) -> Unit,
    onSelectMode: (ChatMode) -> Unit,
    onOpenModelsSettings: () -> Unit,
    onOpenActionLog: () -> Unit,
    onDismiss: () -> Unit,
    routingMode: com.example.chatspace.router.RoutingMode = com.example.chatspace.router.RoutingMode.BALANCED,
    onSelectRoutingMode: (com.example.chatspace.router.RoutingMode) -> Unit = {},
    poolKeys: List<com.example.chatspace.router.PoolKeyConfig> = emptyList(),
    pinnedKeyId: String? = null,
    onSelectPinnedKey: (String?) -> Unit = {},
) {
    val palette = LocalOrbPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ChatMinimalColors.Drawer,
        contentColor = ChatMinimalColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Model & Mode",
                style = MaterialTheme.typography.titleLarge,
                color = ChatMinimalColors.TextPrimary,
            )

            // Smart Router Routing Mode Selector
            Text(
                text = "Smart Router Routing Mode",
                style = MaterialTheme.typography.labelLarge,
                color = ChatMinimalColors.TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.example.chatspace.router.RoutingMode.entries.forEach { rm ->
                    val isSel = routingMode == rm
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSel) palette.accent.copy(alpha = 0.22f) else ChatMinimalColors.PillSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isSel) palette.accent else ChatMinimalColors.Hairline,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { onSelectRoutingMode(rm) }
                            .testTag("routing_mode_${rm.name.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                            Text(
                                text = rm.shortBadge,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isSel) palette.accent else ChatMinimalColors.TextPrimary,
                            )
                        }
                    }
                }
            }
            Text(
                text = routingMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = ChatMinimalColors.TextMuted,
            )

            HorizontalDivider(color = ChatMinimalColors.Hairline)

            // Mode selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChatMode.entries.forEach { mode ->
                    val selected = activeMode == mode
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) palette.primary.copy(alpha = 0.22f) else ChatMinimalColors.PillSurface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) palette.accent.copy(alpha = 0.7f) else ChatMinimalColors.Hairline,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { onSelectMode(mode) }
                            .testTag("chat_mode_${mode.name.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) palette.accent else ChatMinimalColors.TextPrimary,
                            )
                        }
                    }
                }
            }
            Text(
                text = activeMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = ChatMinimalColors.TextMuted,
            )

            HorizontalDivider(color = ChatMinimalColors.Hairline)

            // Multi-Key Pool or Legacy Providers
            val activeKeys = poolKeys.filter { it.isEnabled }
            if (activeKeys.isNotEmpty()) {
                Text(
                    text = "FreeLLM Key Pool (${activeKeys.size} active)",
                    style = MaterialTheme.typography.labelLarge,
                    color = ChatMinimalColors.TextSecondary,
                )
                LazyColumn(
                    modifier = Modifier.heightIn(max = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(activeKeys, key = { it.id }) { k ->
                        val isPinned = k.id == pinnedKeyId
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPinned) ChatMinimalColors.PillSurface else ChatMinimalColors.Canvas,
                            border = BorderStroke(
                                1.dp,
                                if (isPinned) palette.accent.copy(alpha = 0.65f) else ChatMinimalColors.Hairline,
                            ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onSelectPinnedKey(if (isPinned) null else k.id)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = k.displayTitle,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = ChatMinimalColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            ProviderTierBadge(k.tier)
                                        }
                                        val liveCount = k.effectiveModels.size
                                        Text(
                                            text = "${k.modelId} · $liveCount models" + if (k.isInCooldown) " · Cooldown (${k.cooldownRemainingSeconds}s)" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (k.isInCooldown) Color(0xFFFFB74D) else ChatMinimalColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isPinned) {
                                        Text("PINNED", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = palette.accent)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Chat Space Models (Separate BYO APIs)",
                        style = MaterialTheme.typography.labelLarge,
                        color = ChatMinimalColors.TextSecondary,
                    )

                    val enabled = providers.filter { it.enabled }
                    if (enabled.isEmpty()) {
                        Text(
                            text = "No models or pool keys added yet. Tap Add / Manage Providers below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChatMinimalColors.TextMuted,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 200.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(enabled, key = { it.id }) { cfg ->
                                val isSel = cfg.id == selectedProvider?.id
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) ChatMinimalColors.PillSurface else ChatMinimalColors.Canvas,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) palette.accent.copy(alpha = 0.65f) else ChatMinimalColors.Hairline,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            onSelectProvider(cfg.id)
                                            onDismiss()
                                        }
                                        .testTag("sheet_model_${cfg.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(cfg.displayLabel, style = MaterialTheme.typography.labelLarge, color = ChatMinimalColors.TextPrimary)
                                            Text(
                                                text = cfg.modelId.ifBlank { cfg.apiType.displayName },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ChatMinimalColors.TextMuted,
                                            )
                                        }
                                        if (isSel) {
                                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = palette.accent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenModelsSettings()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("sheet_manage_models_btn"),
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add / Manage Providers")
                    }
                if (actionLogCount > 0) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenActionLog()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chat_action_log_btn"),
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Log ($actionLogCount)")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposerPlusToolsSheet(
    thinkingLevel: ThinkingLevelOption,
    thinkingSupported: Boolean,
    webSearchEnabled: Boolean,
    webSearchAvailable: Boolean,
    onAttachImage: () -> Unit,
    onAttachFile: () -> Unit,
    onCaptureCamera: () -> Unit,
    onSelectThinking: (ThinkingLevelOption) -> Unit,
    onToggleWebSearch: (Boolean) -> Unit,
    onOpenPrompts: () -> Unit,
    onOpenCompare: () -> Unit,
    onContinueOnPc: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ChatMinimalColors.Drawer,
        contentColor = ChatMinimalColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Add & Tools", style = MaterialTheme.typography.titleLarge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SheetSquareAction(Icons.Rounded.Image, "Image", Modifier.weight(1f)) {
                    onDismiss(); onAttachImage()
                }
                SheetSquareAction(Icons.Rounded.AttachFile, "File", Modifier.weight(1f)) {
                    onDismiss(); onAttachFile()
                }
                SheetSquareAction(Icons.Rounded.CameraAlt, "Camera", Modifier.weight(1f)) {
                    onDismiss(); onCaptureCamera()
                }
            }

            HorizontalDivider(color = ChatMinimalColors.Hairline)

            // Thinking row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Psychology, contentDescription = null, tint = palette.accent)
                    Column {
                        Text("Thinking", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = if (thinkingSupported) "Depth: ${thinkingLevel.label}" else "Enable Thinking in Settings > Models",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMinimalColors.TextMuted,
                        )
                    }
                }
                if (thinkingSupported) {
                    TextButton(
                        onClick = {
                            val entries = ThinkingLevelOption.entries
                            onSelectThinking(entries[(entries.indexOf(thinkingLevel) + 1) % entries.size])
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(thinkingLevel.label, color = palette.accent)
                    }
                }
            }

            // Web Search toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = palette.accent)
                    Column {
                        Text("Web Search", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = if (webSearchAvailable) "Search before replying" else "Configure Search & Tools in Settings",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChatMinimalColors.TextMuted,
                        )
                    }
                }
                Switch(
                    checked = webSearchEnabled && webSearchAvailable,
                    enabled = webSearchAvailable,
                    onCheckedChange = { onToggleWebSearch(it) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { onDismiss(); onOpenPrompts() },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Prompts")
                }
                OutlinedButton(
                    onClick = { onDismiss(); onOpenCompare() },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Compare")
                }
                OutlinedButton(
                    onClick = { onDismiss(); onContinueOnPc() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.DesktopWindows, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PC")
                }
            }
        }
    }
}

@Composable
private fun SheetSquareAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ChatMinimalColors.PillSurface,
        border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
        modifier = modifier
            .heightIn(min = 68.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = label, tint = ChatMinimalColors.TextPrimary, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = ChatMinimalColors.TextSecondary)
        }
    }
}
