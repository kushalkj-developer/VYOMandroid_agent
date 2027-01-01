package com.example.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.graphics.Rect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.launcher.LauncherConstellation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherClockStyle
import com.example.launcher.LauncherFolder
import com.example.launcher.LauncherUiState
import com.example.launcher.UsageBucket
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class LauncherHomeCallbacks(
    val onLaunchWithBounds: (LauncherAppEntry, Rect, Offset) -> Unit,
    val onGravitySnap: (LauncherAppEntry, Offset) -> Unit,
    val onOrbBoundsChanged: (Offset) -> Unit,
    val onOpenVoiceOrb: () -> Unit,
    val onOpenDrawer: (autoSearch: Boolean) -> Unit,
    val onOpenFolder: (LauncherFolder) -> Unit,
    val onOpenStudyGuard: () -> Unit,
    val onOpenVault: () -> Unit,
    val onOpenFileVault: () -> Unit,
    val onOpenLauncherSettings: () -> Unit,
    val onOpenWidgetsSheet: () -> Unit,
    val onOpenOrbitPicker: () -> Unit = {},
    val onOrbitFullNotice: () -> Unit = {},
    val onRemoveFromOrbit: (String) -> Unit = {},
    val onReorderOrbit: (Int, Int) -> Unit = { _, _ -> },
    val onSelectConstellation: (LauncherConstellation) -> Unit = {},
    val onToggleAutoConstellation: () -> Unit = {},
    val onReplyNotification: (key: String, replyText: String) -> Unit = { _, _ -> },
    val onCyclePhysicsMode: () -> Unit = {},
)

@Composable
fun OrbitalGravityDeckLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    callbacks: LauncherHomeCallbacks,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    var showConstellationDialog by remember { mutableStateOf(false) }

    val pool = remember(state.pinnedApps, state.suggestedApps, state.visibleApps) {
        (state.pinnedApps + state.suggestedApps + state.visibleApps).distinctBy { it.packageName }
    }
    val dock = remember(state.dockApps, pool, cfg.dockCapacity) {
        state.dockApps.ifEmpty { pool.take(cfg.dockCapacity) }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("concept_orbital_gravity"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            HolographicClockDisplay(
                timeText = timeText,
                dateText = dateText,
                clockStyle = cfg.clockStyle,
                batteryPct = batteryPct,
                focusActive = state.focusGuardActive,
                focusRemainingText = focusRemainingText,
                tilt = tilt,
                modifier = Modifier.padding(top = 4.dp),
            )

            // Floating Auto Context Constellation Pill
            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .spatial3DDepth(tilt = tilt, depthLayer = 0.7f, maxTiltDeg = 6f, parallaxDp = 5f)
                    .clip(CircleShape)
                    .clickable { showConstellationDialog = true }
                    .testTag("launcher_constellation_pill"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = if (cfg.autoConstellationEnabled) "AUTO ✦ ${state.effectiveConstellation.shortBadge}" else "✦ ${state.effectiveConstellation.shortBadge}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold),
                        color = palette.accent,
                    )
                    Text(
                        text = state.effectiveConstellation.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }

        // Middle dynamic 3D orbit loop around the center 3D VYOM Orb
        OrbitalAppLoopStage(
            apps = state.orbitApps,
            tilt = tilt,
            state = state,
            callbacks = callbacks,
            onOpenOrbitPicker = callbacks.onOpenOrbitPicker,
            onOrbitFullNotice = callbacks.onOrbitFullNotice,
            onRemoveFromOrbit = callbacks.onRemoveFromOrbit,
            onReorderOrbit = callbacks.onReorderOrbit,
            onCyclePhysicsMode = callbacks.onCyclePhysicsMode,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        )

        // Live Notification Spark HUD Quick-Reply Capsule (respects Notification Peek Shield)
        val activeNotif = state.recentNotifications.firstOrNull()
        val privacyModeNow = state.privacyMode
        if (activeNotif != null && privacyModeNow != com.example.launcher.security.PrivacyMode.DECOY) {
            val redacted = com.example.launcher.security.VyomPrivacyEngine.shouldRedactNotification(activeNotif.packageName)
            val capsuleTitle = if (redacted) {
                "✦ Protected notification"
            } else {
                "✦ ${activeNotif.appLabel}: ${activeNotif.title}"
            }
            val capsuleBody = if (redacted) {
                "Preview hidden by Peek Shield · Unlock Vault to view"
            } else {
                activeNotif.body
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CardDark.copy(alpha = 0.90f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 3.dp)
                    .testTag("launcher_quick_reply_capsule"),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = capsuleTitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (redacted) "SHIELDED" else "QUICK-REPLY",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 8.sp),
                            color = palette.accent,
                        )
                    }
                    if (capsuleBody.isNotEmpty()) {
                        Text(
                            text = capsuleBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        listOf("OK 👍", "On my way 🚗", "Will reply soon").forEach { replyText ->
                            Surface(
                                shape = CircleShape,
                                color = MutedDark.copy(alpha = 0.82f),
                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .clickable {
                                        callbacks.onReplyNotification(activeNotif.key, replyText)
                                    }
                                    .testTag("quick_reply_${replyText.take(2)}"),
                            ) {
                                Text(
                                    text = replyText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Frosted Horizon Dock in 3D foreground layer
        SpecularGlassSurface(
            shape = RoundedCornerShape(26.dp),
            glassOpacity = cfg.glassOpacity,
            tilt = tilt,
            modifier = Modifier
                .fillMaxWidth()
                .spatial3DDepth(tilt = tilt, depthLayer = 0.75f, maxTiltDeg = 7f, parallaxDp = 7f),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                dock.forEach { app ->
                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                    LauncherAppTile(
                        entry = app,
                        iconPackPackage = cfg.selectedIconPackPackage,
                        iconSize = (42f * cfg.iconScale).dp,
                        showLabel = false,
                        showNotificationDot = cfg.showNotificationDots && !shielded,
                        showUnreadCount = cfg.showUnreadCounts,
                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                        shieldedByFocus = shielded,
                        onClick = { callbacks.onLaunchWithBounds(app, Rect(), Offset.Zero) },
                        onLongClick = { callbacks.onGravitySnap(app, Offset.Zero) },
                        modifier = Modifier.weight(1f),
                    )
                }
                IconButton(
                    onClick = { callbacks.onOpenDrawer(false) },
                    modifier = Modifier.testTag("launcher_dock_drawer_btn"),
                ) {
                    Icon(Icons.Rounded.Apps, contentDescription = "All Apps", tint = palette.accent)
                }
            }
        }
    }

    if (showConstellationDialog) {
        AlertDialog(
            onDismissRequest = { showConstellationDialog = false },
            containerColor = CardDark,
            title = {
                Text(
                    text = "Orbit Context Constellations",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Dynamic context filter grouping relevant apps into the center orbit track.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MutedDark.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto Context Detection", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                Text("Adapts automatically by time of day & focus guard", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(
                                checked = cfg.autoConstellationEnabled,
                                onCheckedChange = { callbacks.onToggleAutoConstellation() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primary,
                                    checkedTrackColor = palette.primary.copy(alpha = 0.35f),
                                ),
                                modifier = Modifier.testTag("auto_constellation_toggle"),
                            )
                        }
                    }

                    LauncherConstellation.entries.forEach { constellation ->
                        val isSelected = state.effectiveConstellation == constellation
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) palette.primary.copy(alpha = 0.16f) else MutedDark.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, if (isSelected) palette.accent else BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    callbacks.onSelectConstellation(constellation)
                                    showConstellationDialog = false
                                }
                                .testTag("constellation_choice_${constellation.name.lowercase(Locale.US)}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = constellation.displayName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal),
                                        color = if (isSelected) palette.accent else Color.White,
                                    )
                                    Text(
                                        text = constellation.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                    )
                                }
                                if (isSelected) {
                                    Text("✦ ACTIVE", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = palette.accent)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showConstellationDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Done")
                }
            },
        )
    }
}

@Composable
fun NeuralBladeHudLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    callbacks: LauncherHomeCallbacks,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val leftHanded = cfg.leftHandedMode
    val blades = remember(state.pinnedApps, state.suggestedApps, state.visibleApps) {
        (state.pinnedApps + state.suggestedApps + state.visibleApps).distinctBy { it.packageName }.take(7)
    }
    val unreadTotal = remember(state.badgeCounts) { state.badgeCounts.values.sum() }

    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("concept_neural_blade"),
    ) {
        val spineBlock: @Composable () -> Unit = {
            SpecularGlassSurface(
                shape = RoundedCornerShape(22.dp),
                glassOpacity = cfg.glassOpacity,
                tilt = tilt,
                modifier = Modifier
                    .width(66.dp)
                    .fillMaxHeight()
                    .spatial3DDepth(
                        tilt = tilt,
                        depthLayer = 0.85f,
                        maxTiltDeg = 10f,
                        parallaxDp = 7f,
                        baseRotationY = if (leftHanded) -12f else 12f,
                    ),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Millimeter precision ruler ticks
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val tickCount = 34
                        val step = size.height / tickCount
                        val xEdge = if (leftHanded) 6.dp.toPx() else size.width - 6.dp.toPx()
                        for (i in 2 until tickCount - 2) {
                            val major = i % 5 == 0
                            val len = if (major) 14.dp.toPx() else 6.dp.toPx()
                            val startX = if (leftHanded) xEdge else xEdge - len
                            val endX = if (leftHanded) xEdge + len else xEdge
                            drawLine(
                                color = palette.accent.copy(alpha = if (major) 0.65f else 0.24f),
                                start = Offset(startX, i * step),
                                end = Offset(endX, i * step),
                                strokeWidth = if (major) 1.6.dp.toPx() else 0.9.dp.toPx(),
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 14.dp, horizontal = 6.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("BAT", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(
                                text = if (batteryPct >= 0) "$batteryPct%" else "--",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    letterSpacing = 0.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = palette.accent,
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = callbacks.onOpenStudyGuard)
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = "Study Guard", tint = palette.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (state.focusGuardActive) focusRemainingText.ifBlank { "ON" } else "GUARD",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.5.sp),
                                color = TextBody,
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = palette.primary, modifier = Modifier.size(16.dp))
                            Text(
                                text = unreadTotal.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                        }

                        IconButton(onClick = callbacks.onOpenWidgetsSheet) {
                            Icon(Icons.Rounded.Widgets, contentDescription = "Widgets Sheet", tint = palette.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        val bladesColumn: @Composable () -> Unit = {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                HolographicClockDisplay(
                    timeText = timeText,
                    dateText = dateText,
                    clockStyle = LauncherClockStyle.TELEMETRY_MONO,
                    batteryPct = -1,
                    focusActive = state.focusGuardActive,
                    focusRemainingText = focusRemainingText,
                    tilt = tilt,
                    modifier = Modifier.align(if (leftHanded) Alignment.Start else Alignment.End),
                )

                val bladeListState = rememberLazyListState()
                val bladeLayoutInfo by remember { derivedStateOf { bladeListState.layoutInfo } }

                LazyColumn(
                    state = bladeListState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    itemsIndexed(blades, key = { _, app -> app.packageName }) { idx, app ->
                        val stagger = ((idx % 3) * 8).dp
                        val itemInfo = bladeLayoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                        val vpH = (bladeLayoutInfo.viewportEndOffset - bladeLayoutInfo.viewportStartOffset).coerceAtLeast(1)
                        val relY = if (itemInfo != null) {
                            (((itemInfo.offset + itemInfo.size * 0.5f) / vpH.toFloat()) - 0.5f).coerceIn(-1f, 1f)
                        } else {
                            0f
                        }
                        OrbitalCapsuleCell(
                            app = app,
                            state = state,
                            lockedPackages = lockedPackages,
                            compact = false,
                            angledTiltDeg = if (leftHanded) 1.5f else -1.5f,
                            baseRotationY = (if (leftHanded) 10f else -10f) + relY * 4f,
                            tilt = tilt,
                            callbacks = callbacks,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = if (leftHanded) 0.dp else stagger, end = if (leftHanded) stagger else 0.dp)
                                .graphicsLayer {
                                    rotationX = (-relY * 14f).coerceIn(-18f, 18f)
                                    val s = (1f - abs(relY) * 0.08f).coerceIn(0.88f, 1f)
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (leftHanded) {
                        LauncherHero3DOrb(
                            orbSize = 118.dp,
                            tilt = tilt,
                            focusGuardActive = state.focusGuardActive,
                            onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                            onClick = callbacks.onOpenVoiceOrb,
                        )
                        BladeActionCluster(callbacks)
                    } else {
                        BladeActionCluster(callbacks)
                        LauncherHero3DOrb(
                            orbSize = 118.dp,
                            tilt = tilt,
                            focusGuardActive = state.focusGuardActive,
                            onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                            onClick = callbacks.onOpenVoiceOrb,
                        )
                    }
                }
            }
        }

        if (!leftHanded) {
            spineBlock()
            bladesColumn()
        } else {
            bladesColumn()
            spineBlock()
        }
    }
}

@Composable
private fun BladeActionCluster(callbacks: LauncherHomeCallbacks) {
    val palette = LocalOrbPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { callbacks.onOpenDrawer(true) },
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Search", color = TextBody, letterSpacing = 0.2.sp)
        }
        OutlinedButton(
            onClick = { callbacks.onOpenDrawer(false) },
            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f)),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Rounded.Apps, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun ChronoHorizonStreamLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    callbacks: LauncherHomeCallbacks,
) {
    val palette = LocalOrbPalette.current
    val cfg = state.config
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val bucket = remember(hour) { UsageBucket.fromHour(hour) }
    val circadianPhase = remember(hour) {
        when (bucket) {
            UsageBucket.MORNING -> "DAWN STREAM"
            UsageBucket.AFTERNOON -> "SOLAR ZENITH"
            UsageBucket.EVENING -> "DUSK HORIZON"
            UsageBucket.NIGHT -> "NIGHT ORBIT"
        }
    }
    val horizonColor = remember(bucket, palette) {
        when (bucket) {
            UsageBucket.MORNING -> palette.accent.copy(alpha = 0.22f)
            UsageBucket.AFTERNOON -> palette.primary.copy(alpha = 0.20f)
            UsageBucket.EVENING -> palette.deep.copy(alpha = 0.28f)
            UsageBucket.NIGHT -> palette.container.copy(alpha = 0.35f)
        }
    }
    val streamApps = remember(state.suggestedApps, state.pinnedApps, state.visibleApps) {
        (state.suggestedApps + state.pinnedApps + state.visibleApps).distinctBy { it.packageName }.take(8)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(horizonColor, Color.Transparent, palette.primary.copy(alpha = 0.08f)),
                ),
            )
            .testTag("concept_chrono_horizon"),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            // Circadian Arc + Clock
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = circadianPhase,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.8.sp),
                    color = palette.accent,
                )
                Spacer(Modifier.height(4.dp))
                Box(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val p = (hour.coerceIn(0, 23) / 23f)
                        val arcPath = Path().apply {
                            moveTo(size.width * 0.08f, size.height * 0.9f)
                            quadraticTo(size.width * 0.5f, -size.height * 0.4f, size.width * 0.92f, size.height * 0.9f)
                        }
                        drawPath(arcPath, color = palette.primary.copy(alpha = 0.35f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
                        val t = p
                        val u = 1f - t
                        val sx = u * u * (size.width * 0.08f) + 2 * u * t * (size.width * 0.5f) + t * t * (size.width * 0.92f)
                        val sy = u * u * (size.height * 0.9f) + 2 * u * t * (-size.height * 0.4f) + t * t * (size.height * 0.9f)
                        drawCircle(color = palette.coreHot, radius = 5.dp.toPx(), center = Offset(sx, sy))
                    }
                }
                HolographicClockDisplay(
                    timeText = timeText,
                    dateText = dateText,
                    clockStyle = cfg.clockStyle,
                    batteryPct = batteryPct,
                    focusActive = state.focusGuardActive,
                    focusRemainingText = focusRemainingText,
                    tilt = tilt,
                )
            }

            // Horizon Hero Orb + 3D Tilted Context Cards
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                LauncherHero3DOrb(
                    orbSize = 132.dp,
                    tilt = tilt,
                    focusGuardActive = state.focusGuardActive,
                    statusBadge = bucket.name,
                    onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                    onClick = callbacks.onOpenVoiceOrb,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    SpecularGlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        glassOpacity = cfg.glassOpacity,
                        tilt = tilt,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .spatial3DDepth(tilt = tilt, depthLayer = 0.8f, maxTiltDeg = 9f, parallaxDp = 8f, baseRotationY = -6f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = callbacks.onOpenStudyGuard),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Column {
                                Text(
                                    text = if (state.focusGuardActive) "Study Guard Active" else "Study Guard Ready",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                )
                                Text(
                                    text = if (state.focusGuardActive) "$focusRemainingText remaining" else "Tap to start focus block",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
                                    color = TextMuted,
                                )
                            }
                        }
                    }

                    SpecularGlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        glassOpacity = cfg.glassOpacity,
                        tilt = tilt,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .spatial3DDepth(tilt = tilt, depthLayer = 0.65f, maxTiltDeg = 9f, parallaxDp = 6f, baseRotationY = -4f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = callbacks.onOpenWidgetsSheet),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Widget Horizon (${state.widgetIds.size})",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = TextBody,
                            )
                        }
                    }
                }
            }

            // 3D Perspective Circadian Routine Carousel Stream
            val streamRowState = rememberLazyListState()
            val streamLayoutInfo by remember { derivedStateOf { streamRowState.layoutInfo } }
            val densityVal = LocalDensity.current.density
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "RIGHT NOW STREAM",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.4.sp),
                    color = palette.accent,
                )
                LazyRow(
                    state = streamRowState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(streamApps, key = { _, app -> app.packageName }) { idx, app ->
                        val itemInfo = streamLayoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                        val vpW = (streamLayoutInfo.viewportEndOffset - streamLayoutInfo.viewportStartOffset).coerceAtLeast(1)
                        val relX = if (itemInfo != null) {
                            (((itemInfo.offset + itemInfo.size * 0.5f) / vpW.toFloat()) - 0.5f) * 2f
                        } else {
                            0f
                        }
                        OrbitalCapsuleCell(
                            app = app,
                            state = state,
                            lockedPackages = lockedPackages,
                            compact = false,
                            tilt = tilt,
                            callbacks = callbacks,
                            modifier = Modifier.graphicsLayer {
                                cameraDistance = 14f * densityVal
                                rotationY = (-relX * 20f).coerceIn(-26f, 26f)
                                val s = (1f - abs(relX) * 0.12f).coerceIn(0.84f, 1.04f)
                                scaleX = s
                                scaleY = s
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ZenithMonolithLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    callbacks: LauncherHomeCallbacks,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val focusedApps = remember(state.pinnedApps, state.visibleApps) {
        state.pinnedApps.ifEmpty { state.visibleApps }.take(6)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("concept_zenith_monolith"),
    ) {
        SpecularGlassSurface(
            shape = RoundedCornerShape(30.dp),
            glassOpacity = (cfg.glassOpacity + 0.12f).coerceAtMost(0.94f),
            highlighted = true,
            tilt = tilt,
            modifier = Modifier
                .fillMaxWidth()
                .spatial3DDepth(tilt = tilt, depthLayer = 1.0f, maxTiltDeg = 12f, parallaxDp = 11f),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
            ) {
                HolographicClockDisplay(
                    timeText = timeText,
                    dateText = dateText,
                    clockStyle = LauncherClockStyle.ARCHITECTURAL_SANS,
                    batteryPct = batteryPct,
                    focusActive = state.focusGuardActive,
                    focusRemainingText = focusRemainingText,
                    tilt = tilt,
                )

                Surface(
                    shape = CircleShape,
                    color = VoidBlack.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable { callbacks.onOpenDrawer(true) },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Text("Search apps or ask VYOM…", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            focusedApps.chunked(2).forEachIndexed { rowIdx, pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEachIndexed { colIdx, app ->
                        OrbitalCapsuleCell(
                            app = app,
                            state = state,
                            lockedPackages = lockedPackages,
                            compact = false,
                            baseRotationY = if (colIdx == 0) 5f else -5f,
                            tilt = tilt,
                            callbacks = callbacks,
                            modifier = Modifier
                                .weight(1f)
                                .spatial3DDepth(tilt = tilt, depthLayer = 0.55f + rowIdx * 0.1f, maxTiltDeg = 7f, parallaxDp = 6f),
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        LauncherHero3DOrb(
            orbSize = 112.dp,
            tilt = tilt,
            focusGuardActive = state.focusGuardActive,
            statusBadge = "MONOLITH",
            onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
            onClick = callbacks.onOpenVoiceOrb,
        )
    }
}

@Composable
fun TesseractSpatialVaultLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    appWidgetHost: AppWidgetHost?,
    appWidgetManager: AppWidgetManager?,
    onRequestAddWidget: (() -> Unit)?,
    onRemoveWidget: (Int) -> Unit,
    callbacks: LauncherHomeCallbacks,
) {
    val palette = LocalOrbPalette.current
    val cfg = state.config
    val density = LocalDensity.current.density
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
    val faceTitles = listOf("WIDGETS", "ORB CORE", "VAULT SHIELD")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("concept_tesseract_spatial"),
    ) {
        // Spatial Cube Face Breadcrumb Bar
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            faceTitles.forEachIndexed { idx, title ->
                val selected = pagerState.currentPage == idx
                Surface(
                    shape = CircleShape,
                    color = if (selected) palette.primary.copy(alpha = 0.22f) else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)) else null,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = 1.sp,
                        ),
                        color = if (selected) palette.accent else TextMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val pageMod = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    cameraDistance = 12f * density
                    transformOrigin = TransformOrigin(
                        pivotFractionX = if (pageOffset > 0f) 0f else 1f,
                        pivotFractionY = 0.5f,
                    )
                    rotationY = (pageOffset * -64f).coerceIn(-85f, 85f)
                    val s = (1f - abs(pageOffset) * 0.10f).coerceIn(0.84f, 1f)
                    scaleX = s
                    scaleY = s
                    alpha = (1f - abs(pageOffset) * 0.35f).coerceIn(0.45f, 1f)
                }
                .spatial3DDepth(tilt = tilt, depthLayer = 0.55f, maxTiltDeg = 7f, parallaxDp = 6f)
                .padding(horizontal = 16.dp, vertical = 6.dp)

            when (page) {
                0 -> {
                    // Face 0: Live Android Widgets + Routine Suggestions
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = pageMod.verticalScroll(rememberScrollState()),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("SPATIAL WIDGETS", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                            if (onRequestAddWidget != null) {
                                OutlinedButton(
                                    onClick = onRequestAddWidget,
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_add_widget_btn"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Widget", color = palette.accent)
                                }
                            }
                        }

                        if (appWidgetHost != null && appWidgetManager != null && state.widgetIds.isNotEmpty()) {
                            state.widgetIds.forEach { id ->
                                HostedAndroidWidgetCard(
                                    widgetId = id,
                                    appWidgetHost = appWidgetHost,
                                    appWidgetManager = appWidgetManager,
                                    onRemove = { onRemoveWidget(id) },
                                )
                            }
                        } else {
                            SpecularGlassSurface(glassOpacity = cfg.glassOpacity, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Pin any live Android clock, calendar, or music widget to this spatial cube face.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }

                        if (state.suggestedApps.isNotEmpty()) {
                            Text("AI SUGGESTIONS", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.suggestedApps.forEach { app ->
                                    OrbitalCapsuleCell(
                                        app = app,
                                        state = state,
                                        lockedPackages = lockedPackages,
                                        compact = false,
                                        callbacks = callbacks,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Face 1: Core Hero 3D Orb & Quick Launch Capsules
                    val coreApps = remember(state.pinnedApps, state.visibleApps) {
                        state.pinnedApps.ifEmpty { state.visibleApps }.take(6)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = pageMod,
                    ) {
                        HolographicClockDisplay(
                            timeText = timeText,
                            dateText = dateText,
                            clockStyle = cfg.clockStyle,
                            batteryPct = batteryPct,
                            focusActive = state.focusGuardActive,
                            focusRemainingText = focusRemainingText,
                        )
                        LauncherHero3DOrb(
                            orbSize = 158.dp,
                            tilt = tilt,
                            focusGuardActive = state.focusGuardActive,
                            onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                            onClick = callbacks.onOpenVoiceOrb,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            coreApps.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    pair.forEach { app ->
                                        OrbitalCapsuleCell(
                                            app = app,
                                            state = state,
                                            lockedPackages = lockedPackages,
                                            compact = true,
                                            callbacks = callbacks,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                else -> {
                    // Face 2: Security Vault Shield (Study Guard, App Lock, Hidden Apps, Encrypted Files)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = pageMod.verticalScroll(rememberScrollState()),
                    ) {
                        Text("SECURITY & PRIVACY CORE", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                        SpatialSecurityTile(
                            icon = Icons.Rounded.Shield,
                            title = if (state.focusGuardActive) "Study Guard · Active ($focusRemainingText)" else "Study Guard Shield",
                            subtitle = "Dim distracting apps and mute non-urgent alerts",
                            onClick = callbacks.onOpenStudyGuard,
                            glassOpacity = cfg.glassOpacity,
                        )
                        SpatialSecurityTile(
                            icon = Icons.Rounded.Lock,
                            title = "Private Space · Apps (${state.hiddenApps.size})",
                            subtitle = "Hidden apps, APK sharing & biometric lock",
                            onClick = callbacks.onOpenVault,
                            glassOpacity = cfg.glassOpacity,
                        )
                        SpatialSecurityTile(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Private Space · Media, Files & Notes",
                            subtitle = "AES-256-GCM encrypted vault with zero-permission share",
                            onClick = callbacks.onOpenFileVault,
                            glassOpacity = cfg.glassOpacity,
                        )
                        SpatialSecurityTile(
                            icon = Icons.Rounded.Tune,
                            title = "App Lock (${lockedPackages.size} locked) & Launcher Hub",
                            subtitle = "Configure locked apps, themes & 3D Orb wallpaper",
                            onClick = callbacks.onOpenLauncherSettings,
                            glassOpacity = cfg.glassOpacity,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialSecurityTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    glassOpacity: Float,
    onClick: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    SpecularGlassSurface(
        shape = RoundedCornerShape(20.dp),
        glassOpacity = glassOpacity,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = palette.primary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = HeadingFontFamily,
                        fontSize = 15.sp,
                        letterSpacing = 0.sp,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun ClassicGridLayout(
    state: LauncherUiState,
    callbacks: LauncherHomeCallbacks,
    tilt: Pair<Float, Float> = 0f to 0f,
) {
    val palette = LocalOrbPalette.current
    val cfg = state.config
    val density = LocalDensity.current.density
    val perPage = (cfg.gridColumns * cfg.gridRows).coerceAtLeast(12)
    val itemsPool = remember(state.visibleApps, state.pinnedApps) {
        val pinned = state.pinnedApps
        if (pinned.isNotEmpty()) (pinned + state.visibleApps).distinctBy { it.packageName } else state.visibleApps
    }
    val pageCount = ((itemsPool.size + state.folders.size).coerceAtLeast(1) + perPage - 1) / perPage
    val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })
    val dock = state.dockApps.ifEmpty { itemsPool.take(cfg.dockCapacity) }

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("concept_classic_grid"),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            val start = page * perPage
            val combinedFolders = if (page == 0) state.folders else emptyList()
            val appSlots = (perPage - combinedFolders.size).coerceAtLeast(0)
            val pageApps = if (start < itemsPool.size) itemsPool.drop(start).take(appSlots) else emptyList()

            LazyVerticalGrid(
                columns = GridCells.Fixed(cfg.gridColumns.coerceIn(3, 6)),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                        cameraDistance = 14f * density
                        rotationY = (pageOffset * -28f).coerceIn(-45f, 45f)
                        val s = (1f - abs(pageOffset) * 0.10f).coerceIn(0.84f, 1f)
                        scaleX = s
                        scaleY = s
                        alpha = (1f - abs(pageOffset) * 0.35f).coerceIn(0.4f, 1f)
                    }
                    .spatial3DDepth(tilt = tilt, depthLayer = 0.45f, maxTiltDeg = 6f, parallaxDp = 5f),
            ) {
                items(combinedFolders, key = { "folder_${it.id}" }) { folder ->
                    LauncherFolderTile(
                        folder = folder,
                        iconSize = (50f * cfg.iconScale).dp,
                        showLabel = cfg.showLabels,
                        onClick = { callbacks.onOpenFolder(folder) },
                    )
                }
                items(pageApps, key = { "app_${it.packageName}" }) { app ->
                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                    LauncherAppTile(
                        entry = app,
                        iconPackPackage = cfg.selectedIconPackPackage,
                        iconSize = (50f * cfg.iconScale).dp,
                        showLabel = cfg.showLabels,
                        showNotificationDot = cfg.showNotificationDots && !shielded,
                        showUnreadCount = cfg.showUnreadCounts,
                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                        shieldedByFocus = shielded,
                        onClick = { callbacks.onLaunchWithBounds(app, Rect(), Offset.Zero) },
                        onLongClick = { callbacks.onGravitySnap(app, Offset.Zero) },
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        ) {
            repeat(pageCount) { idx ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (pagerState.currentPage == idx) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (pagerState.currentPage == idx) palette.accent else TextMuted.copy(alpha = 0.45f)),
                )
            }
        }

        SpecularGlassSurface(
            shape = RoundedCornerShape(24.dp),
            glassOpacity = cfg.glassOpacity,
            tilt = tilt,
            modifier = Modifier
                .fillMaxWidth()
                .spatial3DDepth(tilt = tilt, depthLayer = 0.7f, maxTiltDeg = 7f, parallaxDp = 6f),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                dock.forEach { app ->
                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                    LauncherAppTile(
                        entry = app,
                        iconPackPackage = cfg.selectedIconPackPackage,
                        iconSize = (46f * cfg.iconScale).dp,
                        showLabel = false,
                        showNotificationDot = cfg.showNotificationDots && !shielded,
                        showUnreadCount = cfg.showUnreadCounts,
                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                        shieldedByFocus = shielded,
                        onClick = { callbacks.onLaunchWithBounds(app, Rect(), Offset.Zero) },
                        onLongClick = { callbacks.onGravitySnap(app, Offset.Zero) },
                        modifier = Modifier.weight(1f),
                    )
                }
                IconButton(
                    onClick = { callbacks.onOpenDrawer(false) },
                    modifier = Modifier.testTag("launcher_dock_drawer_btn"),
                ) {
                    Icon(Icons.Rounded.Apps, contentDescription = "All Apps", tint = palette.accent)
                }
            }
        }
    }
}

@Composable
private fun OrbitalCapsuleCell(
    app: LauncherAppEntry,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    compact: Boolean,
    angledTiltDeg: Float = 0f,
    baseRotationY: Float = 0f,
    tilt: Pair<Float, Float> = 0f to 0f,
    callbacks: LauncherHomeCallbacks,
    modifier: Modifier = Modifier,
) {
    val cfg = state.config
    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
    SpatialAppCapsule(
        entry = app,
        iconPackPackage = cfg.selectedIconPackPackage,
        unreadCount = state.badgeCounts[app.packageName] ?: 0,
        showNotificationDot = cfg.showNotificationDots && !shielded,
        showUnreadCount = cfg.showUnreadCounts,
        shieldedByFocus = shielded,
        isAppLocked = app.packageName in lockedPackages,
        glassOpacity = cfg.glassOpacity,
        showLabel = cfg.showLabels,
        compactPill = compact,
        angledTiltDeg = angledTiltDeg,
        baseRotationY = baseRotationY,
        tilt = tilt,
        onLaunchWithBounds = callbacks.onLaunchWithBounds,
        onGravitySnap = callbacks.onGravitySnap,
        modifier = modifier,
    )
}

/**
 * Slide-up Android Widget Horizon sheet accessible from any futuristic home layout.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetHorizonSheet(
    visible: Boolean,
    widgetIds: List<Int>,
    appWidgetHost: AppWidgetHost?,
    appWidgetManager: AppWidgetManager?,
    onRequestAddWidget: (() -> Unit)?,
    onRemoveWidget: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val palette = LocalOrbPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardDark,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .navigationBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Widget Horizon",
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = HeadingFontFamily, letterSpacing = 0.sp),
                    color = Color.White,
                )
                if (onRequestAddWidget != null) {
                    OutlinedButton(
                        onClick = onRequestAddWidget,
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("widget_horizon_add_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Widget", color = palette.accent)
                    }
                }
            }

            if (appWidgetHost == null || appWidgetManager == null || widgetIds.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MutedDark.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No Android widgets pinned yet. Tap Add Widget to embed live calendar, clock, or media widgets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                ) {
                    items(widgetIds, key = { it }) { id ->
                        HostedAndroidWidgetCard(
                            widgetId = id,
                            appWidgetHost = appWidgetHost,
                            appWidgetManager = appWidgetManager,
                            onRemove = { onRemoveWidget(id) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
