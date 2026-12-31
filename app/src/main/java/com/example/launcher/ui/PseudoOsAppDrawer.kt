package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.AppCategory
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.LauncherUiState
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalette

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PseudoOsAppDrawerOverlay(
    visible: Boolean,
    autoFocusSearch: Boolean,
    palette: PseudoOsPalette,
    pseudoConfig: PseudoOsConfig,
    state: LauncherUiState,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenVault: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 5 },
        exit = fadeOut() + slideOutVertically { it / 5 },
    ) {
        var query by remember { mutableStateOf("") }
        var selectedCategory by remember { mutableStateOf(AppCategory.ALL) }
        val focusRequester = remember { FocusRequester() }
        val monochrome = pseudoConfig.monochromeIconsEnabled || palette.defaultMonochromeIcons
        val iconPack = pseudoConfig.iconPackPackage.ifBlank { state.config.selectedIconPackPackage }

        LaunchedEffect(visible, autoFocusSearch) {
            if (visible && autoFocusSearch) {
                runCatching { focusRequester.requestFocus() }
            }
        }

        val secretPhrase = state.config.vaultSecretPhrase.trim()
        LaunchedEffect(query, secretPhrase) {
            if (secretPhrase.isNotEmpty() && query.trim().equals(secretPhrase, ignoreCase = true)) {
                query = ""
                onDismiss()
                onOpenVault()
            }
        }

        val filteredApps = remember(state.visibleApps, query, selectedCategory) {
            state.visibleApps.filter { app ->
                val catOk = selectedCategory == AppCategory.ALL || app.category == selectedCategory
                catOk && LauncherBackupCodec.fuzzyMatches(query, app.displayLabel)
            }.sortedBy { it.displayLabel.lowercase() }
        }

        PseudoOsOverlayBackdrop(
            palette = palette,
            config = pseudoConfig,
            scrimAlpha = if (palette.id == PseudoOsId.NOTHING_OS) 0.80f else 0.64f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("pseudo_os_drawer_root"),
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Text(
                            text = when (palette.id) {
                                PseudoOsId.ONE_UI -> "Apps"
                                PseudoOsId.HYPER_OS -> "HyperOS Drawer"
                                PseudoOsId.COLOR_OS -> "All Apps"
                                PseudoOsId.NOTHING_OS -> "APP DRAWER"
                                else -> "Apps & Suggestions"
                            },
                            color = palette.onSurface,
                            fontFamily = palette.displayFont,
                            fontSize = if (palette.id == PseudoOsId.NOTHING_OS) 18.sp else 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = if (palette.id == PseudoOsId.NOTHING_OS) 2.sp else 0.sp,
                        )
                        Text(
                            text = "${filteredApps.size} installed",
                            color = palette.muted,
                            fontFamily = palette.monoFont,
                            fontSize = 11.sp,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            onDismiss()
                            onOpenVoiceOrb()
                        }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "VYOM Voice Orb", tint = palette.accent)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("pseudo_os_drawer_close_btn"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Drawer", tint = palette.onSurface)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Top Search bar (except Pixel puts it optionally at bottom if user prefers)
                val searchBar: @Composable () -> Unit = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent)
                        },
                        placeholder = {
                            Text(
                                text = if (palette.id == PseudoOsId.NOTHING_OS) "SEARCH APPS..." else "Search apps",
                                color = palette.muted,
                            )
                        },
                        shape = CircleShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.border,
                            focusedTextColor = palette.onSurface,
                            unfocusedTextColor = palette.onSurface,
                            focusedContainerColor = palette.surfaceElevated.copy(alpha = 0.85f),
                            unfocusedContainerColor = palette.surface.copy(alpha = 0.72f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("pseudo_os_drawer_search"),
                    )
                }

                if (palette.id != PseudoOsId.PIXEL) {
                    searchBar()
                    Spacer(Modifier.height(10.dp))
                }

                // HyperOS & ColorOS category tabs
                if (palette.id == PseudoOsId.HYPER_OS || palette.id == PseudoOsId.COLOR_OS) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        AppCategory.entries.forEach { category ->
                            val selected = selectedCategory == category
                            Surface(
                                shape = CircleShape,
                                color = if (selected) palette.primary.copy(alpha = 0.25f) else palette.surface.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, if (selected) palette.accent else palette.border),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedCategory = category },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                ) {
                                    Text(
                                        text = category.label,
                                        color = if (selected) palette.onSurface else palette.muted,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // Pixel & ColorOS Suggested/Recent row
                if ((palette.id == PseudoOsId.PIXEL || palette.id == PseudoOsId.COLOR_OS) && query.isBlank() && state.suggestedApps.isNotEmpty()) {
                    PseudoOsGlassCard(
                        palette = palette,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
                            Text(
                                text = if (palette.id == PseudoOsId.PIXEL) "Suggested" else "Recent & Smart",
                                color = palette.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                state.suggestedApps.take(4).forEach { app ->
                                    PseudoOsAppTile(
                                        entry = app,
                                        palette = palette,
                                        iconPackPackage = iconPack,
                                        monochrome = monochrome,
                                        showLabel = true,
                                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                                        showDots = state.config.showNotificationDots,
                                        showCounts = state.config.showUnreadCounts,
                                        iconSize = 48.dp,
                                        onClick = {
                                            onDismiss()
                                            onLaunchApp(app)
                                        },
                                        onLongClick = { onLongPressApp(app) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // Main OS-authentic Drawer Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (palette.id == PseudoOsId.ONE_UI) {
                        // Authentic One UI Horizontal Paged Drawer
                        val pages = remember(filteredApps) { filteredApps.chunked(20).ifEmpty { listOf(emptyList()) } }
                        val pagerState = rememberPagerState(pageCount = { pages.size })
                        Column(modifier = Modifier.fillMaxSize()) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            ) { pageIndex ->
                                val pageApps = pages[pageIndex]
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize().padding(top = 6.dp),
                                ) {
                                    pageApps.chunked(4).forEach { rowApps ->
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            rowApps.forEach { app ->
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
                                                    PseudoOsAppTile(
                                                        entry = app,
                                                        palette = palette,
                                                        iconPackPackage = iconPack,
                                                        monochrome = monochrome,
                                                        showLabel = true,
                                                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                                                        showDots = state.config.showNotificationDots,
                                                        showCounts = state.config.showUnreadCounts,
                                                        iconSize = 54.dp,
                                                        onClick = {
                                                            onDismiss()
                                                            onLaunchApp(app)
                                                        },
                                                        onLongClick = { onLongPressApp(app) },
                                                    )
                                                }
                                            }
                                            repeat((4 - rowApps.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                            if (pages.size > 1) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                ) {
                                    repeat(pages.size) { idx ->
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 4.dp)
                                                .size(if (idx == pagerState.currentPage) 9.dp else 6.dp)
                                                .clip(CircleShape)
                                                .background(if (idx == pagerState.currentPage) palette.accent else palette.muted.copy(alpha = 0.45f)),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // HyperOS / ColorOS / Nothing OS / Pixel Vertical Grid
                        val rows = remember(filteredApps) { filteredApps.chunked(4) }
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(rows) { rowApps ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    rowApps.forEach { app ->
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
                                            PseudoOsAppTile(
                                                entry = app,
                                                palette = palette,
                                                iconPackPackage = iconPack,
                                                monochrome = monochrome,
                                                showLabel = true,
                                                unreadCount = state.badgeCounts[app.packageName] ?: 0,
                                                showDots = state.config.showNotificationDots,
                                                showCounts = state.config.showUnreadCounts,
                                                iconSize = 52.dp,
                                                onClick = {
                                                    onDismiss()
                                                    onLaunchApp(app)
                                                },
                                                onLongClick = { onLongPressApp(app) },
                                            )
                                        }
                                    }
                                    repeat((4 - rowApps.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }

                if (palette.id == PseudoOsId.PIXEL) {
                    Spacer(Modifier.height(10.dp))
                    searchBar()
                }
            }
        }
    }
}
