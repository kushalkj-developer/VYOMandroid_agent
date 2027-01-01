package com.example.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.AppDrawerMode
import com.example.launcher.DrawerSortOrder
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherConfig
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import java.util.Locale

private fun AppDrawerMode.shortPillLabel(): String = when (this) {
    AppDrawerMode.COMMAND_DECK -> "Deck"
    AppDrawerMode.HOLO_SPHERE -> "3D Sphere"
    AppDrawerMode.DNA_HELIX -> "3D Helix"
    AppDrawerMode.RADIAL_THUMB -> "3D Wheel"
    AppDrawerMode.TYPOGRAPHIC_GLASS -> "Glass List"
    AppDrawerMode.SWIPE_UP_GRID -> "Grid"
    AppDrawerMode.ALPHA_CATEGORIES -> "A–Z"
}

@Composable
internal fun DrawerModeAndSortStrip(
    activeMode: AppDrawerMode,
    sortOrder: DrawerSortOrder,
    onSelectMode: (AppDrawerMode) -> Unit,
    onCycleSortOrder: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "sort_cycle") {
            Surface(
                shape = CircleShape,
                color = palette.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.48f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onCycleSortOrder)
                    .testTag("drawer_sort_cycle_btn"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Sort, contentDescription = "Sort order", tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = sortOrder.displayName,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                        color = palette.accent,
                    )
                }
            }
        }
        items(AppDrawerMode.entries, key = { it.name }) { mode ->
            val selected = activeMode == mode
            FilterChip(
                selected = selected,
                onClick = { onSelectMode(mode) },
                label = { Text(mode.shortPillLabel()) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                    selectedLabelColor = palette.accent,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("drawer_mode_chip_${mode.name.lowercase(Locale.US)}"),
            )
        }
    }
}

@Composable
internal fun DrawerAiSmartPicksStrip(
    suggestions: List<LauncherAppEntry>,
    config: LauncherConfig,
    badgeCounts: Map<String, Int>,
    focusGuardActive: Boolean,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
) {
    if (suggestions.isEmpty()) return
    val palette = LocalOrbPalette.current
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("drawer_ai_smart_picks"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
            Text(
                text = "AI ROUTINE PICKS",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.1.sp),
                color = palette.accent,
            )
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.56f),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(suggestions, key = { "ai_pick_${it.packageName}" }) { app ->
                    val shielded = focusGuardActive && config.focusShieldEnabled && app.isDistracting
                    LauncherAppTile(
                        entry = app,
                        iconPackPackage = config.selectedIconPackPackage,
                        iconSize = 42.dp,
                        showLabel = true,
                        showNotificationDot = config.showNotificationDots && !shielded,
                        showUnreadCount = config.showUnreadCounts,
                        unreadCount = badgeCounts[app.packageName] ?: 0,
                        shieldedByFocus = shielded,
                        iconShape = config.iconShape,
                        neonFramesEnabled = config.neonFramesEnabled,
                        onClick = { onLaunchApp(app) },
                        onLongClick = { onLongPressApp(app) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DrawerAgentActionStrip(
    query: String,
    onAskAndroidAgent: (String) -> Unit,
    onRunOnPc: (String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val clean = query.trim()
    if (clean.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag("drawer_agent_action_strip"),
    ) {
        item(key = "android_agent") {
            Surface(
                shape = CircleShape,
                color = palette.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable { onAskAndroidAgent(clean) }
                    .testTag("drawer_ask_android_agent_btn"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Android Agent: \"$clean\"",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item(key = "pc_agent") {
            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable { onRunOnPc(clean) }
                    .testTag("drawer_run_pc_agent_btn"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Rounded.Computer, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Run on PC VYOM",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextBody,
                    )
                }
            }
        }
    }
}
