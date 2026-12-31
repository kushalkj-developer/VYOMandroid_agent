package com.example.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherUiState
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PseudoOsHomeScreenHost(
    palette: PseudoOsPalette,
    pseudoConfig: PseudoOsConfig,
    state: LauncherUiState,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    isCharging: Boolean,
    appWidgetHost: AppWidgetHost?,
    appWidgetManager: AppWidgetManager?,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenDrawer: (Boolean) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenControlCentre: () -> Unit,
    onOpenNotificationShade: () -> Unit,
    onOpenWidgetsSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridApps = remember(state.pinnedApps, state.visibleApps) {
        val pool = if (state.pinnedApps.size >= 8) state.pinnedApps else (state.pinnedApps + state.visibleApps).distinctBy { it.packageName }
        pool.take(12)
    }
    val dockApps = remember(state.dockApps, state.visibleApps, state.config.dockCapacity) {
        state.dockApps.ifEmpty { state.visibleApps.take(state.config.dockCapacity) }
    }
    val useMono = pseudoConfig.monochromeIconsEnabled || palette.defaultMonochromeIcons
    val effectiveIconPack = pseudoConfig.iconPackPackage.ifBlank { state.config.selectedIconPackPackage }

    when (palette.id) {
        PseudoOsId.ONE_UI -> OneUiHomeLayout(
            palette = palette,
            state = state,
            gridApps = gridApps,
            dockApps = dockApps,
            monochrome = useMono,
            iconPackPackage = effectiveIconPack,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
            onOpenDrawer = onOpenDrawer,
            onOpenVoiceOrb = onOpenVoiceOrb,
            onOpenThemePicker = onOpenThemePicker,
            onOpenControlCentre = onOpenControlCentre,
            onOpenNotificationShade = onOpenNotificationShade,
            modifier = modifier,
        )

        PseudoOsId.HYPER_OS -> HyperOsHomeLayout(
            palette = palette,
            state = state,
            gridApps = gridApps,
            dockApps = dockApps,
            monochrome = useMono,
            iconPackPackage = effectiveIconPack,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            isCharging = isCharging,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
            onOpenDrawer = onOpenDrawer,
            onOpenVoiceOrb = onOpenVoiceOrb,
            onOpenControlCentre = onOpenControlCentre,
            onOpenWidgetsSheet = onOpenWidgetsSheet,
            modifier = modifier,
        )

        PseudoOsId.COLOR_OS -> ColorOsHomeLayout(
            palette = palette,
            state = state,
            gridApps = gridApps,
            dockApps = dockApps,
            monochrome = useMono,
            iconPackPackage = effectiveIconPack,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
            onOpenDrawer = onOpenDrawer,
            onOpenVoiceOrb = onOpenVoiceOrb,
            onOpenThemePicker = onOpenThemePicker,
            onOpenNotificationShade = onOpenNotificationShade,
            modifier = modifier,
        )

        PseudoOsId.NOTHING_OS -> NothingOsHomeLayout(
            palette = palette,
            state = state,
            gridApps = gridApps,
            dockApps = dockApps,
            monochrome = true,
            iconPackPackage = effectiveIconPack,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            isCharging = isCharging,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
            onOpenDrawer = onOpenDrawer,
            onOpenVoiceOrb = onOpenVoiceOrb,
            onOpenControlCentre = onOpenControlCentre,
            onOpenNotificationShade = onOpenNotificationShade,
            modifier = modifier,
        )

        PseudoOsId.PIXEL, PseudoOsId.VYOM_DEFAULT -> PixelHomeLayout(
            palette = palette,
            state = state,
            gridApps = gridApps,
            dockApps = dockApps,
            monochrome = useMono,
            iconPackPackage = effectiveIconPack,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            isCharging = isCharging,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
            onOpenDrawer = onOpenDrawer,
            onOpenVoiceOrb = onOpenVoiceOrb,
            onOpenNotificationShade = onOpenNotificationShade,
            onOpenWidgetsSheet = onOpenWidgetsSheet,
            modifier = modifier,
        )
    }
}

@Composable
private fun OneUiHomeLayout(
    palette: PseudoOsPalette,
    state: LauncherUiState,
    gridApps: List<LauncherAppEntry>,
    dockApps: List<LauncherAppEntry>,
    monochrome: Boolean,
    iconPackPackage: String,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenDrawer: (Boolean) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenControlCentre: () -> Unit,
    onOpenNotificationShade: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unread = state.badgeCounts.values.sum()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
    ) {
        // One UI signature generous top reach space + bold rounded header
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
        ) {
            Text(
                text = timeText,
                color = palette.onSurface,
                fontFamily = palette.displayFont,
                fontSize = 60.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-1.5).sp,
            )
            Text(
                text = "$dateText  •  ${if (batteryPct >= 0) "$batteryPct%" else "—"}",
                color = palette.muted,
                fontFamily = palette.bodyFont,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PseudoOsPillChip(
                    label = "VYOM AI",
                    icon = Icons.Rounded.AutoAwesome,
                    palette = palette,
                    highlighted = true,
                    tag = "oneui_ai_orb_chip",
                    onClick = onOpenVoiceOrb,
                )
                PseudoOsPillChip(
                    label = if (unread > 0) "$unread alerts" else "Alerts",
                    icon = Icons.Rounded.Notifications,
                    palette = palette,
                    tag = "oneui_alerts_chip",
                    onClick = onOpenNotificationShade,
                )
                PseudoOsPillChip(
                    label = "Quick",
                    icon = Icons.Rounded.Tune,
                    palette = palette,
                    tag = "oneui_cc_chip",
                    onClick = onOpenControlCentre,
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // One UI rounded squircle 4-col grid resting in lower comfortable thumb zone
        PseudoOsAppGrid(
            apps = gridApps.take(12),
            columns = 4,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            iconSize = 56.dp,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )

        Spacer(Modifier.height(12.dp))

        // One UI capsule search + themes micro strip
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        ) {
            PseudoOsPillChip(
                label = "Apps",
                icon = Icons.Rounded.GridView,
                palette = palette,
                tag = "oneui_drawer_chip",
                onClick = { onOpenDrawer(false) },
            )
            PseudoOsPillChip(
                label = "Finder",
                icon = Icons.Rounded.Search,
                palette = palette,
                tag = "oneui_search_chip",
                onClick = { onOpenDrawer(true) },
            )
            PseudoOsPillChip(
                label = "Theme",
                icon = Icons.Rounded.Palette,
                palette = palette,
                tag = "oneui_theme_chip",
                onClick = onOpenThemePicker,
            )
        }

        Spacer(Modifier.height(10.dp))

        // Floating One UI dock capsule
        PseudoOsDockBar(
            dockApps = dockApps,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun HyperOsHomeLayout(
    palette: PseudoOsPalette,
    state: LauncherUiState,
    gridApps: List<LauncherAppEntry>,
    dockApps: List<LauncherAppEntry>,
    monochrome: Boolean,
    iconPackPackage: String,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    isCharging: Boolean,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenDrawer: (Boolean) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenControlCentre: () -> Unit,
    onOpenWidgetsSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unread = state.badgeCounts.values.sum()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        // HyperOS editorial frosted twin-card header
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            PseudoOsGlassCard(
                palette = palette,
                modifier = Modifier
                    .weight(1.35f)
                    .heightIn(min = 122.dp)
                    .clickable(onClick = onOpenControlCentre),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    palette.primary.copy(alpha = 0.24f),
                                    palette.secondaryAccent.copy(alpha = 0.16f),
                                ),
                            ),
                        )
                        .padding(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = dateText.uppercase(),
                            color = palette.accent,
                            fontFamily = palette.monoFont,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = timeText,
                            color = palette.onSurface,
                            fontFamily = palette.displayFont,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Tap for Control Centre",
                            color = palette.muted,
                            fontSize = 11.sp,
                            fontFamily = palette.bodyFont,
                        )
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(0.9f),
            ) {
                PseudoOsGlassCard(
                    palette = palette,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClick = onOpenVoiceOrb)
                        .testTag("hyperos_ai_orb_card"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "VYOM AI", tint = palette.primary, modifier = Modifier.size(20.dp))
                        Column {
                            Text("VYOM", color = palette.onSurface, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Voice Orb", color = palette.muted, fontSize = 10.sp)
                        }
                    }
                }
                PseudoOsGlassCard(
                    palette = palette,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClick = onOpenWidgetsSheet),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Icon(
                            if (isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(if (batteryPct >= 0) "$batteryPct%" else "—", color = palette.onSurface, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("$unread alerts", color = palette.muted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        PseudoOsAppGrid(
            apps = gridApps.take(12),
            columns = 4,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            iconSize = 54.dp,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )

        Spacer(Modifier.height(12.dp))

        // HyperOS floating glass search pill above dock
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.surface.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable { onOpenDrawer(true) }
                .testTag("hyperos_search_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.muted, modifier = Modifier.size(18.dp))
                    Text("Search apps & HyperOS actions", color = palette.muted, fontSize = 13.sp, fontFamily = palette.bodyFont)
                }
                Icon(Icons.Rounded.Mic, contentDescription = "Voice Orb", tint = palette.primary, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(10.dp))

        PseudoOsDockBar(
            dockApps = dockApps,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ColorOsHomeLayout(
    palette: PseudoOsPalette,
    state: LauncherUiState,
    gridApps: List<LauncherAppEntry>,
    dockApps: List<LauncherAppEntry>,
    monochrome: Boolean,
    iconPackPackage: String,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenDrawer: (Boolean) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenNotificationShade: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        // Aquamorphic fluid pill clock header
        PseudoOsGlassCard(
            palette = palette,
            shape = RoundedCornerShape(30.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                palette.primary.copy(alpha = 0.22f),
                                palette.secondaryAccent.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Column {
                    Text(
                        text = timeText,
                        color = palette.onSurface,
                        fontFamily = palette.displayFont,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "$dateText  •  Aquamorphic",
                        color = palette.accent,
                        fontFamily = palette.bodyFont,
                        fontSize = 12.sp,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PseudoOsPillChip(
                        label = "VYOM",
                        icon = Icons.Rounded.AutoAwesome,
                        palette = palette,
                        highlighted = true,
                        tag = "coloros_ai_orb_chip",
                        onClick = onOpenVoiceOrb,
                    )
                    Text(
                        text = if (batteryPct >= 0) "$batteryPct% power" else "—",
                        color = palette.muted,
                        fontSize = 11.sp,
                        fontFamily = palette.monoFont,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            PseudoOsPillChip(
                label = "Shelf",
                icon = Icons.Rounded.Notifications,
                palette = palette,
                tag = "coloros_shelf_chip",
                onClick = onOpenNotificationShade,
                modifier = Modifier.weight(1f),
            )
            PseudoOsPillChip(
                label = "Drawer",
                icon = Icons.Rounded.GridView,
                palette = palette,
                tag = "coloros_drawer_chip",
                onClick = { onOpenDrawer(false) },
                modifier = Modifier.weight(1f),
            )
            PseudoOsPillChip(
                label = "Style",
                icon = Icons.Rounded.Palette,
                palette = palette,
                tag = "coloros_theme_chip",
                onClick = onOpenThemePicker,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.weight(1f))

        PseudoOsAppGrid(
            apps = gridApps.take(12),
            columns = 4,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            iconSize = 54.dp,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )

        Spacer(Modifier.height(14.dp))

        PseudoOsDockBar(
            dockApps = dockApps,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NothingOsHomeLayout(
    palette: PseudoOsPalette,
    state: LauncherUiState,
    gridApps: List<LauncherAppEntry>,
    dockApps: List<LauncherAppEntry>,
    monochrome: Boolean,
    iconPackPackage: String,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    isCharging: Boolean,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenDrawer: (Boolean) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenControlCentre: () -> Unit,
    onOpenNotificationShade: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unread = state.badgeCounts.values.sum()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        // Dot-matrix clock hero + iconic red live dot
        PseudoOsGlassCard(
            palette = palette,
            shape = RoundedCornerShape(24.dp),
            color = Color(0xD80B0B0B),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(palette.accent))
                    Text(
                        text = dateText.uppercase(),
                        color = palette.muted,
                        fontFamily = palette.monoFont,
                        fontSize = 10.sp,
                        letterSpacing = 2.2.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                DotMatrixClockDisplay(
                    timeText = timeText,
                    activeColor = Color.White,
                    dotAccentColor = palette.accent,
                    dotSizeDp = 5.2.dp,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Signature Nothing circular mini-widgets row
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth(),
        ) {
            NothingAnalogClockWidget(timeText = timeText, accentRed = palette.accent)
            NothingCircleStatWidget(
                title = "PWR",
                value = if (batteryPct >= 0) "$batteryPct%" else "—",
                accent = if (isCharging) palette.accent else Color.White,
                onClick = onOpenControlCentre,
            )
            NothingCircleStatWidget(
                title = "ALRT",
                value = unread.toString(),
                accent = if (unread > 0) palette.accent else Color.White,
                onClick = onOpenNotificationShade,
            )
            Surface(
                shape = CircleShape,
                color = Color(0xE0161616),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.7f)),
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenVoiceOrb)
                    .testTag("nothing_ai_orb_widget"),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "VYOM AI Orb", tint = palette.accent, modifier = Modifier.size(22.dp))
                    Text("ORB", color = Color.White, fontFamily = palette.monoFont, fontSize = 9.sp, letterSpacing = 1.5.sp)
                }
            }
        }

        Spacer(Modifier.weight(1f))

        PseudoOsAppGrid(
            apps = gridApps.take(12),
            columns = 4,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            iconSize = 54.dp,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )

        Spacer(Modifier.height(10.dp))

        // Minimal monochrome search strip
        Surface(
            shape = CircleShape,
            color = Color(0xD8121212),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable { onOpenDrawer(true) }
                .testTag("nothing_search_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 18.dp),
            ) {
                Text("SEARCH APPS", color = palette.muted, fontFamily = palette.monoFont, fontSize = 11.sp, letterSpacing = 2.sp)
                Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accent))
            }
        }

        Spacer(Modifier.height(10.dp))

        PseudoOsDockBar(
            dockApps = dockApps,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PixelHomeLayout(
    palette: PseudoOsPalette,
    state: LauncherUiState,
    gridApps: List<LauncherAppEntry>,
    dockApps: List<LauncherAppEntry>,
    monochrome: Boolean,
    iconPackPackage: String,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    isCharging: Boolean,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    onOpenDrawer: (Boolean) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    onOpenNotificationShade: () -> Unit,
    onOpenWidgetsSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestAlert = state.recentNotifications.firstOrNull()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        // Pixel iconic "At a Glance" header (clean, borderless over wallpaper)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onOpenNotificationShade)
                .padding(horizontal = 6.dp, vertical = 10.dp),
        ) {
            Text(
                text = dateText,
                color = palette.onSurface,
                fontFamily = palette.displayFont,
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = buildString {
                        append(timeText)
                        if (batteryPct >= 0) append("  •  $batteryPct%")
                        if (latestAlert != null) append("  •  ${latestAlert.appLabel}")
                    },
                    color = palette.muted,
                    fontFamily = palette.bodyFont,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (latestAlert != null && latestAlert.title.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = CircleShape,
                    color = palette.surfaceElevated.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, palette.border),
                ) {
                    Text(
                        text = "${latestAlert.title}${if (latestAlert.body.isNotBlank()) " — ${latestAlert.body}" else ""}",
                        color = palette.onSurface,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PseudoOsPillChip(
                label = "Ask VYOM",
                icon = Icons.Rounded.AutoAwesome,
                palette = palette,
                highlighted = true,
                tag = "pixel_ai_orb_chip",
                onClick = onOpenVoiceOrb,
            )
            PseudoOsPillChip(
                label = "Widgets",
                icon = Icons.Rounded.Explore,
                palette = palette,
                tag = "pixel_widgets_chip",
                onClick = onOpenWidgetsSheet,
            )
        }

        Spacer(Modifier.weight(1f))

        PseudoOsAppGrid(
            apps = gridApps.take(12),
            columns = 4,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            iconSize = 54.dp,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )

        Spacer(Modifier.height(14.dp))

        // Pixel dock sits right ABOVE the iconic bottom search pill
        PseudoOsDockBar(
            dockApps = dockApps,
            palette = palette,
            state = state,
            monochrome = monochrome,
            iconPackPackage = iconPackPackage,
            backgroundColor = Color.Transparent,
            border = null,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
        )

        Spacer(Modifier.height(10.dp))

        // Iconic Pixel bottom Material You search pill
        Surface(
            shape = CircleShape,
            color = palette.surfaceElevated.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(CircleShape)
                .clickable { onOpenDrawer(true) }
                .testTag("pixel_bottom_search_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(horizontal = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search apps", tint = palette.primary, modifier = Modifier.size(20.dp))
                    Text("Search apps & phone", color = palette.muted, fontSize = 14.sp, fontFamily = palette.bodyFont)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Voice Orb",
                        tint = palette.accent,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable(onClick = onOpenVoiceOrb),
                    )
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = "Open App Drawer",
                        tint = palette.secondaryAccent,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onOpenDrawer(false) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NothingAnalogClockWidget(
    timeText: String,
    accentRed: Color,
) {
    val parts = timeText.split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 12
    val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
    Surface(
        shape = CircleShape,
        color = Color(0xE0161616),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
        modifier = Modifier.size(74.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = minOf(size.width, size.height) / 2f
            for (i in 0 until 12) {
                val a = (i * 30.0 - 90.0) * PI / 180.0
                drawCircle(
                    color = Color.White.copy(alpha = if (i % 3 == 0) 0.9f else 0.35f),
                    radius = if (i % 3 == 0) 2.2f else 1.4f,
                    center = Offset(c.x + (r * 0.85f * cos(a)).toFloat(), c.y + (r * 0.85f * sin(a)).toFloat()),
                )
            }
            val hrAngle = (((hour % 12) + minute / 60f) * 30f - 90f) * PI / 180.0
            val minAngle = (minute * 6f - 90f) * PI / 180.0
            drawLine(
                color = Color.White,
                start = c,
                end = Offset(c.x + (r * 0.48f * cos(hrAngle)).toFloat(), c.y + (r * 0.48f * sin(hrAngle)).toFloat()),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = c,
                end = Offset(c.x + (r * 0.7f * cos(minAngle)).toFloat(), c.y + (r * 0.7f * sin(minAngle)).toFloat()),
                strokeWidth = 3f,
                cap = StrokeCap.Round,
            )
            drawCircle(color = accentRed, radius = 4f, center = c)
        }
    }
}

@Composable
private fun NothingCircleStatWidget(
    title: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xE0161616),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
        modifier = Modifier
            .size(74.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(title, color = Color(0xFF9E9E9E), fontSize = 9.sp, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(2.dp))
            Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun PseudoOsAppGrid(
    apps: List<LauncherAppEntry>,
    columns: Int,
    palette: PseudoOsPalette,
    state: LauncherUiState,
    monochrome: Boolean,
    iconPackPackage: String,
    iconSize: androidx.compose.ui.unit.Dp,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cols = columns.coerceIn(3, 5)
    val rows = remember(apps, cols) { apps.chunked(cols) }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        rows.forEach { rowApps ->
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowApps.forEach { app ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f),
                    ) {
                        PseudoOsAppTile(
                            entry = app,
                            palette = palette,
                            iconPackPackage = iconPackPackage,
                            monochrome = monochrome,
                            showLabel = state.config.showLabels,
                            unreadCount = state.badgeCounts[app.packageName] ?: 0,
                            showDots = state.config.showNotificationDots,
                            showCounts = state.config.showUnreadCounts,
                            dimmedByFocus = state.focusGuardActive && state.config.focusShieldEnabled && app.isDistracting,
                            iconSize = iconSize,
                            onClick = { onLaunchApp(app) },
                            onLongClick = { onLongPressApp(app) },
                        )
                    }
                }
                repeat((cols - rowApps.size).coerceAtLeast(0)) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PseudoOsDockBar(
    dockApps: List<LauncherAppEntry>,
    palette: PseudoOsPalette,
    state: LauncherUiState,
    monochrome: Boolean,
    iconPackPackage: String,
    backgroundColor: Color = palette.dockSurface,
    border: BorderStroke? = BorderStroke(1.dp, palette.border),
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPressApp: (LauncherAppEntry) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(palette.dockRadiusDp),
        color = backgroundColor,
        border = border,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            dockApps.forEach { app ->
                PseudoOsAppTile(
                    entry = app,
                    palette = palette,
                    iconPackPackage = iconPackPackage,
                    monochrome = monochrome,
                    showLabel = false,
                    unreadCount = state.badgeCounts[app.packageName] ?: 0,
                    showDots = state.config.showNotificationDots,
                    showCounts = state.config.showUnreadCounts,
                    dimmedByFocus = state.focusGuardActive && state.config.focusShieldEnabled && app.isDistracting,
                    iconSize = 50.dp,
                    onClick = { onLaunchApp(app) },
                    onLongClick = { onLongPressApp(app) },
                )
            }
        }
    }
}

@Composable
fun PseudoOsPillChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    palette: PseudoOsPalette,
    highlighted: Boolean = false,
    tag: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) palette.primary.copy(alpha = 0.24f) else palette.surface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, if (highlighted) palette.accent.copy(alpha = 0.65f) else palette.border),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .then(if (tag.isNotBlank()) Modifier.testTag(tag) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) palette.accent else palette.onSurface,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (highlighted) palette.onSurface else palette.onSurface.copy(alpha = 0.9f),
                fontFamily = palette.bodyFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
