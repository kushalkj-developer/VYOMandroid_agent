package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.launcher.LauncherIconPackInfo
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalettes
import com.example.launcher.theme.PseudoOsVariant
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PseudoOsThemePickerOverlay(
    visible: Boolean,
    config: PseudoOsConfig,
    iconPacks: List<LauncherIconPackInfo>,
    onSelectOs: (PseudoOsId) -> Unit,
    onSelectVariant: (PseudoOsVariant) -> Unit,
    onUpdateConfig: ((PseudoOsConfig) -> PseudoOsConfig) -> Unit,
    onSelectIconPack: (String) -> Unit,
    onScanIconPacks: () -> Unit,
    onPreviewControlCentre: () -> Unit = {},
    onPreviewShade: () -> Unit = {},
    onPreviewLockAod: () -> Unit = {},
    onPreviewPowerSheet: () -> Unit = {},
    onPreviewBootSplash: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(visible = visible) {
        val activePalette = remember(config) { PseudoOsPalettes.resolve(config) }
        val themes = remember { PseudoOsId.entries }
        val initialPage = remember(config.activeOs) { themes.indexOf(config.activeOs).coerceAtLeast(0) }
        val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { themes.size })
        val scope = rememberCoroutineScope()
        var variantsExpanded by remember { mutableStateOf(true) }

        PseudoOsOverlayBackdrop(
            palette = activePalette,
            config = config,
            scrimAlpha = 0.80f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .testTag("pseudo_os_theme_picker_root"),
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "OneOS Theme Engine",
                            color = activePalette.onSurface,
                            fontFamily = activePalette.displayFont,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Active: ${config.activeOs.displayName} • ${config.variant.displayName}",
                            color = activePalette.accent,
                            fontFamily = activePalette.monoFont,
                            fontSize = 11.sp,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("pseudo_os_picker_close_btn"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Theme Picker", tint = activePalette.onSurface)
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Swipeable 6-OS hero carousel
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(end = 26.dp),
                    pageSpacing = 12.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) { pageIndex ->
                    val os = themes[pageIndex]
                    val previewPalette = remember(os, config.variant) { PseudoOsPalettes.resolve(os, config.variant) }
                    val isSelected = config.activeOs == os
                    PseudoOsHeroCard(
                        os = os,
                        isSelected = isSelected,
                        accentColor = previewPalette.accent,
                        primaryColor = previewPalette.primary,
                        onSelect = { onSelectOs(os) },
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Quick Check Tiles row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    themes.forEachIndexed { idx, os ->
                        val selected = config.activeOs == os
                        val p = PseudoOsPalettes.resolve(os, config.variant)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) p.primary.copy(alpha = 0.25f) else activePalette.surface.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, if (selected) p.accent else activePalette.border),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onSelectOs(os)
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                                .testTag("pseudo_os_pick_${os.name.lowercase()}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = p.accent, modifier = Modifier.size(16.dp))
                                } else {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(p.primary))
                                }
                                Text(
                                    text = os.displayName,
                                    color = activePalette.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Expandable Extra Variants
                PseudoOsGlassCard(
                    palette = activePalette,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { variantsExpanded = !variantsExpanded },
                        ) {
                            Column {
                                Text("Style Variants", color = activePalette.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(config.variant.description, color = activePalette.muted, fontSize = 11.sp)
                            }
                            Icon(
                                imageVector = if (variantsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = activePalette.accent,
                            )
                        }
                        AnimatedVisibility(visible = variantsExpanded) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                PseudoOsVariant.entries.forEach { variant ->
                                    val selected = config.variant == variant
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) activePalette.primary.copy(alpha = 0.25f) else Color.Transparent,
                                        border = BorderStroke(1.dp, if (selected) activePalette.accent else activePalette.border),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(CircleShape)
                                            .clickable { onSelectVariant(variant) }
                                            .testTag("pseudo_os_variant_${variant.id}"),
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                            Text(
                                                text = variant.displayName,
                                                color = if (selected) activePalette.onSurface else activePalette.muted,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Icon Pack & Visual toggles
                PseudoOsGlassCard(
                    palette = activePalette,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Icon Pack & Glass", color = activePalette.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            OutlinedButton(
                                onClick = onScanIconPacks,
                                border = BorderStroke(1.dp, activePalette.border),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = activePalette.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Scan", color = activePalette.accent, fontSize = 12.sp)
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val defaultSel = config.iconPackPackage.isBlank()
                            Surface(
                                shape = CircleShape,
                                color = if (defaultSel) activePalette.primary.copy(alpha = 0.25f) else Color.Transparent,
                                border = BorderStroke(1.dp, if (defaultSel) activePalette.accent else activePalette.border),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable { onSelectIconPack("") },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                    Text("System Icons", color = activePalette.onSurface, fontSize = 12.sp)
                                }
                            }
                            iconPacks.forEach { pack ->
                                val selected = config.iconPackPackage == pack.packageName
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) activePalette.primary.copy(alpha = 0.25f) else Color.Transparent,
                                    border = BorderStroke(1.dp, if (selected) activePalette.accent else activePalette.border),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .clickable { onSelectIconPack(pack.packageName) },
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                        Text(pack.label, color = activePalette.onSurface, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = activePalette.border.copy(alpha = 0.5f))
                        PseudoOsToggleRow(
                            title = "Real Frosted Glass Blur (Android 12+)",
                            subtitle = "Blurs the live 3D VYOM Orb behind overlays",
                            checked = config.enableGlassBlur,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(enableGlassBlur = v) } },
                            tag = "pseudo_os_blur_toggle",
                        )
                        PseudoOsToggleRow(
                            title = "Monochrome Icon Tint",
                            subtitle = "Desaturates icons (always on in Nothing OS)",
                            checked = config.monochromeIconsEnabled,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(monochromeIconsEnabled = v) } },
                            tag = "pseudo_os_mono_toggle",
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Opt-in in-app Overlays & Previews
                PseudoOsGlassCard(
                    palette = activePalette,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Text("Optional In-App Overlays", color = activePalette.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "Opt-in overlays inside VYOM Launcher. Default off so your existing experience stays clean.",
                            color = activePalette.muted,
                            fontSize = 11.sp,
                        )
                        PseudoOsToggleRow(
                            title = "Dynamic Island Pill",
                            subtitle = "Shows compact alert & AI Orb pill at top when Pseudo-OS is active",
                            checked = config.showDynamicIsland,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(showDynamicIsland = v) } },
                            tag = "pseudo_os_island_toggle",
                        )
                        PseudoOsToggleRow(
                            title = "Side Edge Panel",
                            subtitle = "Floating right-edge quick app handle",
                            checked = config.showEdgePanel,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(showEdgePanel = v) } },
                            tag = "pseudo_os_edge_toggle",
                        )
                        PseudoOsToggleRow(
                            title = "OS Control Centre",
                            subtitle = "Enable themed Control Centre button & overlay",
                            checked = config.enableCustomControlCentre,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(enableCustomControlCentre = v) } },
                            tag = "pseudo_os_cc_toggle",
                        )
                        PseudoOsToggleRow(
                            title = "OS Notification Shade",
                            subtitle = "Stream live alerts from JarvisNotificationListenerService",
                            checked = config.enableCustomNotificationShade,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(enableCustomNotificationShade = v) } },
                            tag = "pseudo_os_shade_toggle",
                        )
                        PseudoOsToggleRow(
                            title = "OS Lock / AOD Preview",
                            subtitle = "Optional in-app AOD clock & charging ring",
                            checked = config.enableCustomLockAod,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(enableCustomLockAod = v) } },
                            tag = "pseudo_os_aod_toggle",
                        )
                        PseudoOsToggleRow(
                            title = "In-App Boot Splash",
                            subtitle = "Show styled intro splash when switching themes",
                            checked = config.enableBootSplash,
                            accent = activePalette.accent,
                            onCheckedChange = { v -> onUpdateConfig { it.copy(enableBootSplash = v) } },
                            tag = "pseudo_os_boot_toggle",
                        )

                        HorizontalDivider(color = activePalette.border.copy(alpha = 0.5f))
                        Text("Preview Overlays", color = activePalette.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PseudoOsPillChip("Control Centre", Icons.Rounded.Tune, activePalette, onClick = onPreviewControlCentre)
                            PseudoOsPillChip("Alerts", Icons.Rounded.Notifications, activePalette, onClick = onPreviewShade)
                            PseudoOsPillChip("Lock / AOD", Icons.Rounded.Lock, activePalette, onClick = onPreviewLockAod)
                            PseudoOsPillChip("Power Menu", Icons.Rounded.PowerSettingsNew, activePalette, onClick = onPreviewPowerSheet)
                            PseudoOsPillChip("Splash", Icons.Rounded.AutoAwesome, activePalette, onClick = onPreviewBootSplash)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Non-destructive & non-root: switching themes never modifies your apps, folders, orbit pins, widgets, wallpaper, or backups. Does not replace Android SystemUI, Settings app, external lock screen, boot firmware, or keyboard.",
                    color = activePalette.muted.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PseudoOsHeroCard(
    os: PseudoOsId,
    isSelected: Boolean,
    accentColor: Color,
    primaryColor: Color,
    onSelect: () -> Unit,
) {
    val isPreview = LocalInspectionMode.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) accentColor else Color.White.copy(alpha = 0.2f)),
        color = Color(0xFF0E1420),
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onSelect),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = os.heroDrawableRes,
                contentDescription = "${os.displayName} theme artwork",
                contentScale = ContentScale.Crop,
                placeholder = if (isPreview) ColorPainter(Color(0xFF141C2B)) else ColorPainter(Color(0xFF0E1420)),
                error = ColorPainter(Color(0xFF141C2B)),
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.12f),
                                Color.Black.copy(alpha = 0.45f),
                                Color.Black.copy(alpha = 0.88f),
                            ),
                        ),
                    ),
            )
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxSize().padding(16.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                    ) {
                        Text(
                            text = os.shortBadge,
                            color = accentColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    if (isSelected) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Active Theme", tint = accentColor, modifier = Modifier.size(24.dp))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(os.displayName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = os.brandLine,
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = os.subtitle,
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onSelect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) accentColor else primaryColor,
                            contentColor = Color(0xFF0A0F18),
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (isSelected) "Active Theme" else "Apply ${os.displayName}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PseudoOsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    tag: String = "",
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .then(if (tag.isNotBlank()) Modifier.testTag(tag) else Modifier),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF0A0F18),
                checkedTrackColor = accent,
            ),
        )
    }
}
