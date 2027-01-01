package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.AppCategory
import com.example.launcher.AppDrawerMode
import com.example.launcher.DrawerSortOrder
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.LauncherRepository
import com.example.launcher.LauncherUiState
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LauncherAppDrawerSheet(
    visible: Boolean,
    autoFocusSearch: Boolean,
    state: LauncherUiState,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onTogglePin: (String) -> Unit,
    onToggleOrbit: (String) -> Unit = {},
    orbitPackages: List<String> = emptyList(),
    onToggleDock: (String) -> Unit,
    onHideInVault: (String) -> Unit,
    onToggleAppLock: (String) -> Unit = {},
    lockedPackages: Set<String> = emptySet(),
    onAddToFolder: (String, String) -> Unit,
    onRenameCategory: (String, String, AppCategory) -> Unit,
    onAskVyom: (String) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenFileVault: () -> Unit = {},
    onSelectDrawerMode: (AppDrawerMode) -> Unit = {},
    onSelectSortOrder: (DrawerSortOrder) -> Unit = {},
    onSendToPc: (String, Boolean) -> Unit = { _, _ -> },
    onStatusMessage: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }

    var searchQuery by remember(visible) { mutableStateOf("") }
    var selectedCategory by remember(visible) { mutableStateOf(AppCategory.ALL) }
    var activeScrubLetter by remember(visible) { mutableStateOf<String?>(null) }
    var contextApp by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var shareTargetApp by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var renameApp by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var folderDialogApp by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var folderNameDraft by remember { mutableStateOf("") }

    val cfg = state.config
    val showCategoryTabs = cfg.drawerMode == AppDrawerMode.COMMAND_DECK ||
        cfg.drawerMode == AppDrawerMode.ALPHA_CATEGORIES ||
        cfg.drawerMode == AppDrawerMode.RADIAL_THUMB

    val showScrubRail = cfg.drawerSortOrder == DrawerSortOrder.ALPHABETICAL &&
        (cfg.drawerMode == AppDrawerMode.COMMAND_DECK || cfg.drawerMode == AppDrawerMode.ALPHA_CATEGORIES)

    val isSecretVaultMatch = remember(searchQuery, cfg.vaultSecretPhrase) {
        val secret = cfg.vaultSecretPhrase.trim()
        secret.isNotEmpty() && searchQuery.trim().equals(secret, ignoreCase = true)
    }

    val filteredApps = remember(
        state.visibleApps,
        state.usageStats,
        cfg.drawerSortOrder,
        searchQuery,
        selectedCategory,
        showCategoryTabs,
    ) {
        val base = state.visibleApps.filter { app ->
            val catOk = !showCategoryTabs || selectedCategory == AppCategory.ALL || app.category == selectedCategory
            catOk && LauncherBackupCodec.fuzzyMatches(searchQuery, app.displayLabel)
        }
        when (cfg.drawerSortOrder) {
            DrawerSortOrder.ALPHABETICAL -> base.sortedBy { it.displayLabel.lowercase(Locale.US) }
            DrawerSortOrder.MOST_USED -> base.sortedWith(
                compareByDescending<LauncherAppEntry> { state.usageStats[it.packageName]?.totalCount ?: 0 }
                    .thenBy { it.displayLabel.lowercase(Locale.US) },
            )
            DrawerSortOrder.RECENT_INSTALL -> base.sortedWith(
                compareByDescending<LauncherAppEntry> { it.installTimeMillis }
                    .thenBy { it.displayLabel.lowercase(Locale.US) },
            )
        }
    }

    val alphabetLetters = remember(filteredApps) {
        filteredApps.map { it.sortLetter }.distinct().sorted()
    }

    LaunchedEffect(visible, autoFocusSearch, cfg.autoOpenSearchKeyboard) {
        if (visible && (autoFocusSearch || cfg.autoOpenSearchKeyboard)) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            VoidBlack.copy(alpha = 0.98f),
                            palette.container.copy(alpha = 0.85f),
                            VoidBlack.copy(alpha = 0.99f),
                        ),
                    ),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .navigationBarsPadding()
                .testTag("launcher_app_drawer"),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = when (cfg.drawerMode) {
                            AppDrawerMode.COMMAND_DECK -> "COMMAND DECK · ${selectedCategory.label.uppercase()}"
                            AppDrawerMode.HOLO_SPHERE -> "3D HOLO SPHERE · ${filteredApps.size}"
                            AppDrawerMode.DNA_HELIX -> "3D DNA HELIX · ${filteredApps.size}"
                            AppDrawerMode.RADIAL_THUMB -> "RADIAL WHEEL · ${filteredApps.size}"
                            AppDrawerMode.TYPOGRAPHIC_GLASS -> "GLASS LIST · ${filteredApps.size}"
                            AppDrawerMode.SWIPE_UP_GRID -> "ALL APPS"
                            AppDrawerMode.ALPHA_CATEGORIES -> "APPS · ${selectedCategory.label.uppercase()}"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.6.sp),
                        color = palette.accent,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = palette.primary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenVault)
                                .testTag("drawer_open_vault_btn"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = "Open Private Space", tint = palette.accent, modifier = Modifier.size(16.dp))
                                Text("Private Space", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("drawer_close_btn"),
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close Drawer", tint = palette.accent)
                        }
                    }
                }

                DrawerModeAndSortStrip(
                    activeMode = cfg.drawerMode,
                    sortOrder = cfg.drawerSortOrder,
                    onSelectMode = onSelectDrawerMode,
                    onCycleSortOrder = {
                        val orders = DrawerSortOrder.entries
                        val next = orders[(orders.indexOf(cfg.drawerSortOrder) + 1) % orders.size]
                        onSelectSortOrder(next)
                    },
                )

                val searchBarBlock: @Composable () -> Unit = {
                    DrawerSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        focusRequester = focusRequester,
                        showVoiceIcon = true,
                        onVoiceClick = {
                            onDismiss()
                            onOpenVoiceOrb()
                        },
                        onSubmit = {
                            when {
                                isSecretVaultMatch -> {
                                    searchQuery = ""
                                    onOpenVault()
                                }
                                filteredApps.isNotEmpty() -> {
                                    val first = filteredApps.first()
                                    onDismiss()
                                    onLaunchApp(first)
                                }
                                searchQuery.isNotBlank() -> {
                                    onDismiss()
                                    onAskVyom(searchQuery)
                                }
                            }
                        },
                    )
                }

                if (!cfg.searchBarAtBottom) {
                    searchBarBlock()
                }

                if (cfg.drawerMode == AppDrawerMode.COMMAND_DECK) {
                    SpecularGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        glassOpacity = cfg.glassOpacity,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onDismiss()
                                onOpenVoiceOrb()
                            }
                            .testTag("drawer_voice_command_bar"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Ask VYOM or speak: \"Open YouTube\", \"Study Guard on\"…",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextBody,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (showCategoryTabs) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(AppCategory.entries) { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label, letterSpacing = 0.2.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                                    selectedLabelColor = palette.accent,
                                ),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("drawer_cat_${cat.name}"),
                            )
                        }
                    }
                }

                if (searchQuery.isBlank() &&
                    selectedCategory == AppCategory.ALL &&
                    state.suggestedApps.isNotEmpty() &&
                    cfg.drawerMode != AppDrawerMode.HOLO_SPHERE &&
                    cfg.drawerMode != AppDrawerMode.DNA_HELIX
                ) {
                    DrawerAiSmartPicksStrip(
                        suggestions = state.suggestedApps,
                        config = cfg,
                        badgeCounts = state.badgeCounts,
                        focusGuardActive = state.focusGuardActive,
                        onLaunchApp = {
                            onDismiss()
                            onLaunchApp(it)
                        },
                        onLongPressApp = { contextApp = it },
                    )
                }

                if (searchQuery.isNotBlank() && !isSecretVaultMatch && filteredApps.isNotEmpty()) {
                    DrawerAgentActionStrip(
                        query = searchQuery,
                        onAskAndroidAgent = { q ->
                            onDismiss()
                            onAskVyom(q)
                        },
                        onRunOnPc = { q -> onSendToPc(q, false) },
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        isSecretVaultMatch -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(40.dp))
                                Text("Private Space phrase matched", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Button(
                                    onClick = {
                                        searchQuery = ""
                                        onOpenVault()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("drawer_secret_vault_btn"),
                                ) {
                                    Text("Open Private Space")
                                }
                            }
                        }

                        filteredApps.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(36.dp))
                                Text(
                                    text = "No matching apps for \"$searchQuery\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                    textAlign = TextAlign.Center,
                                )
                                if (searchQuery.isNotBlank()) {
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onAskVyom(searchQuery)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Ask Android Agent")
                                    }
                                    OutlinedButton(
                                        onClick = { onSendToPc(searchQuery, false) },
                                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f)),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Computer, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Run on PC VYOM", color = palette.accent)
                                    }
                                }
                            }
                        }

                        cfg.drawerMode == AppDrawerMode.HOLO_SPHERE -> {
                            HoloSphereDrawerContent(
                                apps = filteredApps,
                                searchQuery = searchQuery,
                                state = state,
                                lockedPackages = lockedPackages,
                                onLaunchApp = {
                                    onDismiss()
                                    onLaunchApp(it)
                                },
                                onLongPress = { contextApp = it },
                            )
                        }

                        cfg.drawerMode == AppDrawerMode.DNA_HELIX -> {
                            DnaHelixDrawerContent(
                                apps = filteredApps,
                                state = state,
                                lockedPackages = lockedPackages,
                                onLaunchApp = {
                                    onDismiss()
                                    onLaunchApp(it)
                                },
                                onLongPress = { contextApp = it },
                            )
                        }

                        cfg.drawerMode == AppDrawerMode.RADIAL_THUMB -> {
                            RadialThumbWheelDrawerContent(
                                apps = filteredApps,
                                listState = listState,
                                state = state,
                                lockedPackages = lockedPackages,
                                leftHanded = cfg.leftHandedMode,
                                onLaunchApp = {
                                    onDismiss()
                                    onLaunchApp(it)
                                },
                                onLongPress = { contextApp = it },
                            )
                        }

                        cfg.drawerMode == AppDrawerMode.TYPOGRAPHIC_GLASS -> {
                            TypographicGlassDrawerContent(
                                apps = filteredApps,
                                listState = listState,
                                state = state,
                                lockedPackages = lockedPackages,
                                onLaunchApp = {
                                    onDismiss()
                                    onLaunchApp(it)
                                },
                                onLongPress = { contextApp = it },
                            )
                        }

                        else -> {
                            // COMMAND_DECK, SWIPE_UP_GRID, ALPHA_CATEGORIES
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Fixed(cfg.gridColumns.coerceIn(3, 6)),
                                contentPadding = PaddingValues(
                                    start = if (showScrubRail && cfg.leftHandedMode) 38.dp else 12.dp,
                                    end = if (showScrubRail && !cfg.leftHandedMode) 38.dp else 12.dp,
                                    top = 8.dp,
                                    bottom = 16.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(filteredApps, key = { it.packageName }) { app ->
                                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                                    LauncherAppTile(
                                        entry = app,
                                        iconPackPackage = cfg.selectedIconPackPackage,
                                        iconSize = (50f * cfg.iconScale).dp,
                                        showLabel = true,
                                        showNotificationDot = cfg.showNotificationDots && !shielded,
                                        showUnreadCount = cfg.showUnreadCounts,
                                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                                        shieldedByFocus = shielded,
                                        onClick = {
                                            onDismiss()
                                            onLaunchApp(app)
                                        },
                                        onLongClick = { contextApp = app },
                                    )
                                }
                            }

                            if (showScrubRail && alphabetLetters.size > 1) {
                                MagneticAlphabetRail(
                                    letters = alphabetLetters,
                                    leftSide = cfg.leftHandedMode,
                                    onLetterSelected = { letter ->
                                        activeScrubLetter = letter
                                        val idx = filteredApps.indexOfFirst { it.sortLetter == letter }
                                        if (idx >= 0) {
                                            scope.launch { gridState.scrollToItem(idx) }
                                        }
                                    },
                                    onDragEnd = { activeScrubLetter = null },
                                    modifier = Modifier
                                        .align(if (cfg.leftHandedMode) Alignment.CenterStart else Alignment.CenterEnd)
                                        .fillMaxHeight(),
                                )
                            }

                            val letter = activeScrubLetter
                            if (letter != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.primary,
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(72.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = letter,
                                            style = MaterialTheme.typography.displaySmall.copy(
                                                fontFamily = HeadingFontFamily,
                                                fontSize = 32.sp,
                                            ),
                                            color = VoidBlack,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (cfg.searchBarAtBottom) {
                    searchBarBlock()
                }
            }
        }
    }

    val activeContextApp = contextApp
    if (activeContextApp != null) {
        ModalBottomSheet(
            onDismissRequest = { contextApp = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CardDark,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding(),
            ) {
                Text(
                    text = activeContextApp.displayLabel,
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp),
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                HorizontalDivider(color = BorderSubtle)
                val isOnOrbit = activeContextApp.packageName in orbitPackages
                DrawerActionRow(
                    Icons.Rounded.AutoAwesome,
                    if (isOnOrbit) "Remove from Orbit" else "Add to Orbit",
                    modifier = Modifier.testTag("drawer_toggle_orbit_btn"),
                ) {
                    onToggleOrbit(activeContextApp.packageName)
                    contextApp = null
                }
                DrawerActionRow(Icons.Rounded.PushPin, if (activeContextApp.isPinned) "Unpin from Home" else "Pin to Home") {
                    onTogglePin(activeContextApp.packageName)
                    contextApp = null
                }
                DrawerActionRow(Icons.Rounded.ViewAgenda, if (activeContextApp.isDock) "Remove from Dock" else "Add to Dock") {
                    onToggleDock(activeContextApp.packageName)
                    contextApp = null
                }
                DrawerActionRow(Icons.Rounded.CreateNewFolder, "Add to Folder") {
                    folderNameDraft = ""
                    folderDialogApp = activeContextApp
                    contextApp = null
                }
                DrawerActionRow(Icons.Rounded.Edit, "Rename & Category") {
                    renameApp = activeContextApp
                    contextApp = null
                }
                DrawerActionRow(
                    Icons.Rounded.Share,
                    "Share App (APK / Link)",
                    modifier = Modifier.testTag("drawer_share_app_btn"),
                ) {
                    shareTargetApp = activeContextApp
                    contextApp = null
                }
                DrawerActionRow(
                    Icons.Rounded.Computer,
                    "Open on PC VYOM",
                    modifier = Modifier.testTag("drawer_open_pc_btn"),
                ) {
                    val label = activeContextApp.displayLabel
                    contextApp = null
                    onSendToPc(label, true)
                }
                DrawerActionRow(
                    Icons.Rounded.Lock,
                    if (activeContextApp.packageName in lockedPackages) "Remove App Lock" else "Lock App (App Lock)",
                ) {
                    onToggleAppLock(activeContextApp.packageName)
                    contextApp = null
                }
                DrawerActionRow(Icons.Rounded.Shield, "Move to Private Space") {
                    onHideInVault(activeContextApp.packageName)
                    contextApp = null
                }
                DrawerActionRow(Icons.Rounded.Info, "App Info") {
                    val pkg = activeContextApp.packageName
                    contextApp = null
                    LauncherRepository.openAppInfo(context, pkg)
                }
                if (activeContextApp.canUninstall(context.packageName)) {
                    DrawerActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Uninstall",
                        tint = DestructiveRed,
                        modifier = Modifier.testTag("drawer_uninstall_btn"),
                    ) {
                        val pkg = activeContextApp.packageName
                        contextApp = null
                        LauncherRepository.requestUninstall(context, pkg)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    val appToShare = shareTargetApp
    if (appToShare != null) {
        ShareAppChoiceDialog(
            app = appToShare,
            onMessage = onStatusMessage,
            onSendToPc = { target -> onSendToPc(target.displayLabel, true) },
            onDismiss = { shareTargetApp = null },
        )
    }

    val targetRename = renameApp
    if (targetRename != null) {
        RenameCategoryDialog(
            entry = targetRename,
            onSave = { newName, cat -> onRenameCategory(targetRename.packageName, newName, cat) },
            onDismiss = { renameApp = null },
        )
    }

    val targetFolder = folderDialogApp
    if (targetFolder != null) {
        AlertDialog(
            onDismissRequest = { folderDialogApp = null },
            containerColor = CardDark,
            title = { Text("Add to Folder", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = folderNameDraft,
                        onValueChange = { folderNameDraft = it },
                        singleLine = true,
                        label = { Text("Folder name (e.g. Study)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.folders.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.folders) { f ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onAddToFolder(f.title, targetFolder.packageName)
                                        folderDialogApp = null
                                    },
                                    label = { Text(f.title) },
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { folderDialogApp = null }) { Text("Cancel", color = TextMuted) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddToFolder(folderNameDraft.ifBlank { "Folder" }, targetFolder.packageName)
                        folderDialogApp = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                ) {
                    Text("Add")
                }
            },
        )
    }
}

@Composable
private fun RadialThumbWheelDrawerContent(
    apps: List<LauncherAppEntry>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    leftHanded: Boolean,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPress: (LauncherAppEntry) -> Unit,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("drawer_radial_wheel"),
    ) {
        val maxPullDp = (maxWidth * 0.24f).value.coerceIn(40f, 110f)
        val density = LocalDensity.current.density
        val layoutInfo by remember { derivedStateOf { listState.layoutInfo } }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                val unread = state.badgeCounts[app.packageName] ?: 0
                val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                val vpHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
                val centerNorm = if (itemInfo != null) {
                    ((itemInfo.offset + itemInfo.size * 0.5f) / vpHeight.toFloat()).coerceIn(0f, 1f)
                } else {
                    0.5f
                }
                val radialDist = kotlin.math.abs(centerNorm - 0.5f) * 2f
                val arcPull = if (itemInfo != null) {
                    sin(centerNorm * PI.toFloat()) * maxPullDp
                } else {
                    0f
                }
                val barrelScale = (1f - radialDist * 0.14f).coerceIn(0.82f, 1f)
                val barrelRotX = ((centerNorm - 0.5f) * -28f).coerceIn(-22f, 22f)
                val barrelRotY = (if (leftHanded) -radialDist else radialDist) * 11f
                val barrelAlpha = (1f - radialDist * 0.30f).coerceIn(0.62f, 1f)
                val startPad = if (leftHanded) 8.dp else arcPull.dp
                val endPad = if (leftHanded) arcPull.dp else 8.dp

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = startPad, end = endPad)
                        .graphicsLayer {
                            cameraDistance = 14f * density
                            rotationX = barrelRotX
                            rotationY = barrelRotY
                            scaleX = barrelScale
                            scaleY = barrelScale
                            alpha = barrelAlpha
                        },
                ) {
                    SpatialAppCapsule(
                        entry = app,
                        iconPackPackage = cfg.selectedIconPackPackage,
                        unreadCount = unread,
                        showNotificationDot = cfg.showNotificationDots && !shielded,
                        showUnreadCount = cfg.showUnreadCounts,
                        shieldedByFocus = shielded,
                        isAppLocked = app.packageName in lockedPackages,
                        glassOpacity = cfg.glassOpacity,
                        showLabel = true,
                        compactPill = false,
                        baseRotationY = if (leftHanded) -6f else 6f,
                        onLaunchWithBounds = { a, _, _ -> onLaunchApp(a) },
                        onGravitySnap = { a, _ -> onLongPress(a) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = palette.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.3f)),
            modifier = Modifier
                .align(if (leftHanded) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(18.dp),
        ) {
            Text(
                text = "3D WHEEL",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.sp),
                color = palette.accent,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TypographicGlassDrawerContent(
    apps: List<LauncherAppEntry>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPress: (LauncherAppEntry) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val cfg = state.config
    val density = LocalDensity.current.density
    val layoutInfo by remember { derivedStateOf { listState.layoutInfo } }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("drawer_typographic_glass"),
    ) {
        itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
            val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
            val unread = state.badgeCounts[app.packageName] ?: 0
            val locked = app.packageName in lockedPackages
            val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
            val vpHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
            val centerNorm = if (itemInfo != null) {
                ((itemInfo.offset + itemInfo.size * 0.5f) / vpHeight.toFloat()).coerceIn(0f, 1f)
            } else {
                0.5f
            }
            val edgeDist = kotlin.math.abs(centerNorm - 0.5f) * 2f

            SpecularGlassSurface(
                shape = RoundedCornerShape(18.dp),
                glassOpacity = cfg.glassOpacity * 0.85f,
                highlighted = unread > 0 && !shielded,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        rotationX = ((centerNorm - 0.5f) * -18f).coerceIn(-14f, 14f)
                        val s = (1f - edgeDist * 0.08f).coerceIn(0.88f, 1f)
                        scaleX = s
                        scaleY = s
                        alpha = (1f - edgeDist * 0.22f).coerceIn(0.70f, 1f)
                    }
                    .alpha(if (shielded) 0.45f else 1f)
                    .clip(RoundedCornerShape(18.dp))
                    .combinedClickable(
                        onClick = { onLaunchApp(app) },
                        onLongClick = { onLongPress(app) },
                    )
                    .testTag("launcher_app_${app.packageName}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.displayLabel,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = HeadingFontFamily,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = (-0.2).sp,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = app.category.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.sp),
                            color = TextMuted,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (locked) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = palette.accent, modifier = Modifier.size(16.dp))
                        }
                        if (shielded) {
                            Icon(Icons.Rounded.Shield, contentDescription = "Study Guard", tint = palette.accent, modifier = Modifier.size(16.dp))
                        } else if (cfg.showNotificationDots && unread > 0) {
                            Surface(shape = CircleShape, color = palette.primary) {
                                Text(
                                    text = if (cfg.showUnreadCounts) unread.toString() else " ",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                    color = VoidBlack,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MagneticAlphabetRail(
    letters: List<String>,
    leftSide: Boolean,
    onLetterSelected: (String) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    var railHeightPx by remember { mutableFloatStateOf(1f) }
    fun pickForY(y: Float) {
        if (letters.isEmpty() || railHeightPx <= 1f) return
        val idx = ((y / railHeightPx) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        onLetterSelected(letters[idx])
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .padding(
                start = if (leftSide) 4.dp else 0.dp,
                end = if (leftSide) 0.dp else 4.dp,
                top = 8.dp,
                bottom = 8.dp,
            )
            .onSizeChanged { railHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragStart = { offset -> pickForY(offset.y) },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        pickForY(change.position.y)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                )
            },
    ) {
        letters.forEach { letter ->
            Text(
                text = letter,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp,
                ),
                color = palette.accent.copy(alpha = 0.88f),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        onLetterSelected(letter)
                        onDragEnd()
                    }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun DrawerSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    showVoiceIcon: Boolean,
    onVoiceClick: () -> Unit,
    onSubmit: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Search apps, Android/PC Agent, or Private Space…", color = TextMuted) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = TextMuted)
                    }
                }
                if (showVoiceIcon) {
                    IconButton(onClick = onVoiceClick) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Voice search", tint = palette.accent)
                    }
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .focusRequester(focusRequester)
            .testTag("drawer_search_input"),
    )
}

@Composable
private fun DrawerActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = TextBody,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}
