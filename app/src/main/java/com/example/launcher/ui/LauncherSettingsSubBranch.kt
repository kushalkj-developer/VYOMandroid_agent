package com.example.launcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.launcher.AppDrawerMode
import com.example.launcher.BackdropAtmosphereMode
import com.example.launcher.DrawerSortOrder
import com.example.launcher.HomeLayoutPreset
import com.example.launcher.LauncherClockStyle
import com.example.launcher.LauncherConstellation
import com.example.launcher.LauncherGestureAction
import com.example.launcher.LauncherGestureSlot
import com.example.launcher.LauncherIconShape
import com.example.launcher.LauncherViewModel
import com.example.launcher.MAX_ORBIT_APPS
import com.example.launcher.OrbitExtraLoopsStyle
import com.example.launcher.OrbitLoopShape
import com.example.launcher.OrbitPhysicsMode
import com.example.launcher.VyomLauncherActivity
import com.example.launcher.security.EncryptedFileVault
import com.example.launcher.security.PrivateNoteVault
import com.example.launcher.security.PrivateSpaceTab
import com.example.launcher.security.VyomSecurityVault
import com.example.wallpaper.VyomOrbWallpaperCard
import com.example.system.NotificationFeedStore
import com.example.ui.screens.HudGlassCard
import com.example.ui.screens.HudSectionLabel
import com.example.ui.screens.HudSelectChip
import com.example.ui.screens.HudSettingToggleRow
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LauncherSettingsSubBranch(
    onBackToRoot: () -> Unit,
    launcherViewModel: LauncherViewModel = viewModel(),
) {
    BackHandler(onBack = onBackToRoot)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalOrbPalette.current
    val state by launcherViewModel.uiState.collectAsStateWithLifecycle()
    val cfg = state.config

    val vaultConfig by VyomSecurityVault.config.collectAsStateWithLifecycle()
    val vaultFiles by EncryptedFileVault.entries.collectAsStateWithLifecycle()
    val privateNotes by PrivateNoteVault.notes.collectAsStateWithLifecycle()

    var secretDraft by remember(cfg.vaultSecretPhrase) { mutableStateOf(cfg.vaultSecretPhrase) }
    var showPrivateSpaceDialog by remember { mutableStateOf(false) }
    var privateSpaceInitialTab by remember { mutableStateOf(PrivateSpaceTab.ALL) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showAppLockDialog by remember { mutableStateOf(false) }
    var showOrbitPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        VyomSecurityVault.ensureLoaded(context)
        withContext(Dispatchers.IO) {
            EncryptedFileVault.loadEntries(context)
            PrivateNoteVault.loadNotes(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                launcherViewModel.refreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val homeRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        launcherViewModel.refreshStatus()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            launcherViewModel.applyPickedWallpaper(uri, context)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(launcherViewModel.exportBackupJson().toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                launcherViewModel.showStatus("Launcher backup exported.")
            }.onFailure {
                launcherViewModel.showStatus("Failed to export backup.")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                launcherViewModel.importBackupJson(raw)
            } else {
                launcherViewModel.showStatus("Could not read backup file.")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!state.statusMessage.isNullOrBlank()) {
            HudGlassCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.accent, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = launcherViewModel::clearStatus, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("OK", color = TextBody)
                    }
                }
            }
        }

        // Default Home Status & Preview
        HudSectionLabel("Default Home Role")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (state.isDefaultHome) {
                        "VYOM Launcher is active as your default Home screen."
                    } else {
                        "Preview VYOM Launcher anytime or set it as your phone's default Home app."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextBody,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            homeRoleLauncher.launch(launcherViewModel.buildOpenSelfSettingsIntent(context))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_set_default_btn"),
                    ) {
                        Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isDefaultHome) "Default Active" else "Set as Default")
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(context, VyomLauncherActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_preview_btn"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Launcher", color = palette.accent)
                    }
                }
            }
        }

        // Home Layout Presets
        HudSectionLabel("Home Screen Concept")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HomeLayoutPreset.entries.forEach { preset ->
                        HudSelectChip(
                            label = preset.displayName,
                            selected = cfg.layoutPreset == preset,
                            onClick = { launcherViewModel.updateConfig { it.copy(layoutPreset = preset) } },
                            tag = "launcher_preset_${preset.name.lowercase(Locale.US)}",
                        )
                    }
                }
                Text(cfg.layoutPreset.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                Text("Clock & Telemetry Style", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LauncherClockStyle.entries.forEach { style ->
                        HudSelectChip(
                            label = style.displayName,
                            selected = cfg.clockStyle == style,
                            onClick = { launcherViewModel.updateConfig { it.copy(clockStyle = style) } },
                            tag = "launcher_clock_style_${style.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }
        }

        // Orbit Loop Shape, Decorative Rings & Rotation
        HudSectionLabel("Orbit Loop & Rotation")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Orbit Loop Shape", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrbitLoopShape.entries.forEach { shape ->
                        HudSelectChip(
                            label = shape.displayName,
                            selected = cfg.orbitLoopShape == shape,
                            onClick = { launcherViewModel.updateConfig { it.copy(orbitLoopShape = shape) } },
                            tag = "launcher_orbit_shape_${shape.name.lowercase(Locale.US)}",
                        )
                    }
                }
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                Text("Extra Decorative Loops", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrbitExtraLoopsStyle.entries.forEach { style ->
                        HudSelectChip(
                            label = style.displayName,
                            selected = cfg.orbitExtraLoopsStyle == style,
                            onClick = { launcherViewModel.updateConfig { it.copy(orbitExtraLoopsStyle = style) } },
                            tag = "launcher_orbit_extra_${style.name.lowercase(Locale.US)}",
                        )
                    }
                }
                Text(cfg.orbitExtraLoopsStyle.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                HudSettingToggleRow(
                    title = "Pause Orbit Rotation",
                    subtitle = "Hold orbital icons stationary instead of rotating 360° every 60 seconds",
                    checked = cfg.orbitRotationPaused,
                    onCheckedChange = { paused -> launcherViewModel.updateConfig { it.copy(orbitRotationPaused = paused) } },
                    tag = "launcher_orbit_pause_toggle",
                )
                OutlinedButton(
                    onClick = { showOrbitPicker = true },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_edit_orbit_apps_btn"),
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit Orbit Apps (${state.orbitApps.size} / $MAX_ORBIT_APPS)", color = palette.accent)
                }
            }
        }

        // Orbit Physics & Live Intelligence
        HudSectionLabel("Orbit Physics & Live Intelligence")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Orbit Physical Dynamic Mode", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrbitPhysicsMode.entries.forEach { mode ->
                        HudSelectChip(
                            label = mode.displayName,
                            selected = cfg.orbitPhysicsMode == mode,
                            onClick = { launcherViewModel.setOrbitPhysicsMode(mode) },
                            tag = "launcher_orbit_physics_${mode.name.lowercase(Locale.US)}",
                        )
                    }
                }
                Text(cfg.orbitPhysicsMode.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                Text("Active Context Constellation", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LauncherConstellation.entries.forEach { constellation ->
                        HudSelectChip(
                            label = constellation.displayName,
                            selected = state.effectiveConstellation == constellation,
                            onClick = { launcherViewModel.setActiveConstellation(constellation) },
                            tag = "launcher_constellation_${constellation.name.lowercase(Locale.US)}",
                        )
                    }
                }
                Text(state.effectiveConstellation.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                HudSettingToggleRow(
                    title = "Auto Context Constellations",
                    subtitle = "Automatically adapts the orbit based on time of day (Commute, Work/Study, Media, Night) and Focus Guard",
                    checked = cfg.autoConstellationEnabled,
                    onCheckedChange = { launcherViewModel.setAutoConstellationEnabled(it) },
                    tag = "launcher_auto_constellation_toggle",
                )

                HudSettingToggleRow(
                    title = "Touch Shockwaves",
                    subtitle = "Radial acoustic wavefront shockwave ripples emanate from touches and motion across the canvas",
                    checked = cfg.touchShockwavesEnabled,
                    onCheckedChange = { launcherViewModel.setTouchShockwavesEnabled(it) },
                    tag = "launcher_touch_shockwaves_toggle",
                )

                HudSettingToggleRow(
                    title = "Warp Launch Hyper-drive",
                    subtitle = "High-speed radial warp streaks and hyper-space rings when launching an app node",
                    checked = cfg.warpLaunchEnabled,
                    onCheckedChange = { launcherViewModel.setWarpLaunchEnabled(it) },
                    tag = "launcher_warp_launch_toggle",
                )

                HudSettingToggleRow(
                    title = "2nd-Ring App Intent Satellites",
                    subtitle = "Micro satellite badge quick actions (Selfie, Search, Alarm, Chat) orbiting around apps",
                    checked = cfg.intentSatellitesEnabled,
                    onCheckedChange = { launcherViewModel.setIntentSatellitesEnabled(it) },
                    tag = "launcher_intent_satellites_toggle",
                )

                HudSettingToggleRow(
                    title = "Live Radar Notification Sparks",
                    subtitle = "Luminous photon sparks traveling along orbit tracks toward apps with unread notifications",
                    checked = cfg.notificationSparksEnabled,
                    onCheckedChange = { launcherViewModel.setNotificationSparksEnabled(it) },
                    tag = "launcher_notification_sparks_toggle",
                )

                HudSettingToggleRow(
                    title = "Touch Spacetime Grid Warp",
                    subtitle = "Dragging bends an interactive gravitational lattice and warps nearby 3D particles",
                    checked = cfg.spacetimeWarpEnabled,
                    onCheckedChange = { launcherViewModel.setSpacetimeWarpEnabled(it) },
                    tag = "launcher_spacetime_warp_toggle",
                )

                HudSettingToggleRow(
                    title = "3D Orbiting Notification Comets",
                    subtitle = "Live notifications orbit the core Orb as glowing comets—tap to reply or flick to dismiss",
                    checked = cfg.notificationCometsEnabled,
                    onCheckedChange = { launcherViewModel.setNotificationCometsEnabled(it) },
                    tag = "launcher_notification_comets_toggle",
                )

                HudSettingToggleRow(
                    title = "3D Geodesic Focus Shield Dome",
                    subtitle = "Projects a rotating 3D wireframe containment dome around your workspace during Study Guard",
                    checked = cfg.focusDomeEnabled,
                    onCheckedChange = { launcherViewModel.setFocusDomeEnabled(it) },
                    tag = "launcher_focus_dome_toggle",
                )

                HudSettingToggleRow(
                    title = "Live AI Context Dock",
                    subtitle = "Floating 3D glass dock highlighting time-of-day AI app picks on spatial layouts",
                    checked = cfg.aiContextDockEnabled,
                    onCheckedChange = { launcherViewModel.setAiContextDockEnabled(it) },
                    tag = "launcher_ai_context_dock_toggle",
                )
            }
        }

        // 3D Visual Atmosphere
        HudSectionLabel("3D Visual Atmosphere")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BackdropAtmosphereMode.entries.forEach { atmo ->
                        HudSelectChip(
                            label = atmo.displayName,
                            selected = cfg.backdropAtmosphere == atmo,
                            onClick = { launcherViewModel.setBackdropAtmosphere(atmo) },
                            tag = "launcher_atmosphere_${atmo.name.lowercase(Locale.US)}",
                        )
                    }
                }
                Text(cfg.backdropAtmosphere.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }

        // Spatial Glass, 3D Tilt & Portal Motion
        HudSectionLabel("Spatial Glass, 3D Tilt & Portal")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Hero Orb 3D Gyro Depth: ${String.format(Locale.US, "%.1fx", cfg.gyroDepthMultiplier)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextBody,
                )
                Slider(
                    value = cfg.gyroDepthMultiplier,
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(gyroDepthMultiplier = v.coerceIn(0f, 1.8f)) } },
                    valueRange = 0f..1.8f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                Text(
                    text = "Frosted Glass Opacity: ${(cfg.glassOpacity * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextBody,
                )
                Slider(
                    value = cfg.glassOpacity,
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(glassOpacity = v.coerceIn(0.30f, 0.95f)) } },
                    valueRange = 0.30f..0.95f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                HudSettingToggleRow(
                    title = "Quantum Portal Launch Motion",
                    subtitle = "Radial energy portal burst & clip-reveal zoom when launching apps",
                    checked = cfg.portalAnimationsEnabled,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(portalAnimationsEnabled = v) } },
                    tag = "launcher_portal_motion_toggle",
                )
                HudSettingToggleRow(
                    title = "Left-Handed Spine & Thumb Arc",
                    subtitle = "Mirror Neural Blade HUD spine, A–Z rail & Radial Wheel to the left thumb",
                    checked = cfg.leftHandedMode,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(leftHandedMode = v) } },
                    tag = "launcher_left_handed_toggle",
                )
            }
        }

        // App Drawer Modes & Search
        HudSectionLabel("App Drawer & Search")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppDrawerMode.entries.forEach { mode ->
                        HudSelectChip(
                            label = mode.displayName,
                            selected = cfg.drawerMode == mode,
                            onClick = { launcherViewModel.updateConfig { it.copy(drawerMode = mode) } },
                            tag = "launcher_drawer_mode_${mode.name.lowercase(Locale.US)}",
                        )
                    }
                }
                Text(cfg.drawerMode.subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                Text("Default Sort Order", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DrawerSortOrder.entries.forEach { order ->
                        HudSelectChip(
                            label = order.displayName,
                            selected = cfg.drawerSortOrder == order,
                            onClick = { launcherViewModel.setDrawerSortOrder(order) },
                            tag = "launcher_drawer_sort_${order.name.lowercase(Locale.US)}",
                        )
                    }
                }
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                HudSettingToggleRow(
                    title = "Search Bar at Bottom",
                    subtitle = "Easier one-handed thumb reach inside the app drawer",
                    checked = cfg.searchBarAtBottom,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(searchBarAtBottom = v) } },
                    tag = "launcher_search_bottom_toggle",
                )
                HudSettingToggleRow(
                    title = "Auto-Open Keyboard",
                    subtitle = "Immediately focus the search box when opening the drawer",
                    checked = cfg.autoOpenSearchKeyboard,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(autoOpenSearchKeyboard = v) } },
                    tag = "launcher_auto_keyboard_toggle",
                )
            }
        }

        // Grid, Dock & Icons
        HudSectionLabel("Grid, Dock & Icons")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Grid Columns: ${cfg.gridColumns}", style = MaterialTheme.typography.bodyMedium, color = TextBody)
                Slider(
                    value = cfg.gridColumns.toFloat(),
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(gridColumns = v.toInt().coerceIn(3, 6)) } },
                    valueRange = 3f..6f,
                    steps = 2,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                Text("Dock Capacity: ${cfg.dockCapacity}", style = MaterialTheme.typography.bodyMedium, color = TextBody)
                Slider(
                    value = cfg.dockCapacity.toFloat(),
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(dockCapacity = v.toInt().coerceIn(3, 5)) } },
                    valueRange = 3f..5f,
                    steps = 1,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                Text("Icon Scale: ${String.format(Locale.US, "%.2fx", cfg.iconScale)}", style = MaterialTheme.typography.bodyMedium, color = TextBody)
                Slider(
                    value = cfg.iconScale,
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(iconScale = v.coerceIn(0.75f, 1.35f)) } },
                    valueRange = 0.75f..1.35f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                HudSettingToggleRow(
                    title = "Show App Labels",
                    subtitle = "Display app names underneath icons on the home screen",
                    checked = cfg.showLabels,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(showLabels = v) } },
                    tag = "launcher_show_labels_toggle",
                )
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                Text("Icon Shape", style = MaterialTheme.typography.labelLarge, color = Color.White)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LauncherIconShape.entries.forEach { shape ->
                        HudSelectChip(
                            label = shape.displayName,
                            selected = cfg.iconShape == shape,
                            onClick = { launcherViewModel.updateConfig { it.copy(iconShape = shape) } },
                            tag = "launcher_icon_shape_${shape.name.lowercase(Locale.US)}",
                        )
                    }
                }
                HudSettingToggleRow(
                    title = "Neon Glass Frames",
                    subtitle = "Add glowing accent neon borders around app icons",
                    checked = cfg.neonFramesEnabled,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(neonFramesEnabled = v) } },
                    tag = "launcher_neon_frames_toggle",
                )
            }
        }

        // Wallpaper & Icon Packs
        HudSectionLabel("Wallpaper & Icon Packs")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (cfg.customWallpaperUri.isBlank()) {
                        "Active Backdrop: VYOM 3D Orb Wallpaper (Default)"
                    } else {
                        "Active Backdrop: Custom Gallery Wallpaper"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                )
                Text("Wallpaper Dimming: ${cfg.wallpaperDimPercent}%", style = MaterialTheme.typography.bodyMedium, color = TextBody)
                Slider(
                    value = cfg.wallpaperDimPercent.toFloat(),
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(wallpaperDimPercent = v.toInt().coerceIn(0, 90)) } },
                    valueRange = 0f..90f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                Text("Wallpaper Blur (Custom Photo): ${cfg.wallpaperBlurDp} dp", style = MaterialTheme.typography.bodyMedium, color = TextBody)
                Slider(
                    value = cfg.wallpaperBlurDp.toFloat(),
                    onValueChange = { v -> launcherViewModel.updateConfig { it.copy(wallpaperBlurDp = v.toInt().coerceIn(0, 24)) } },
                    valueRange = 0f..24f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_pick_wallpaper_btn"),
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Choose from Gallery", color = palette.accent)
                    }
                    if (cfg.customWallpaperUri.isNotBlank()) {
                        OutlinedButton(
                            onClick = { launcherViewModel.resetToDefaultOrbWallpaper(context) },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_reset_orb_wallpaper_btn"),
                        ) {
                            Text("Use Default VYOM Orb", color = TextBody)
                        }
                    }
                }

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Icon Pack", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    OutlinedButton(
                        onClick = { launcherViewModel.refreshApps() },
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Scan", color = palette.accent)
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HudSelectChip(
                        label = "System Default",
                        selected = cfg.selectedIconPackPackage.isBlank(),
                        onClick = { launcherViewModel.updateConfig { it.copy(selectedIconPackPackage = "") } },
                        tag = "launcher_icon_pack_default",
                    )
                    state.iconPacks.forEach { pack ->
                        HudSelectChip(
                            label = pack.label,
                            selected = cfg.selectedIconPackPackage == pack.packageName,
                            onClick = { launcherViewModel.updateConfig { it.copy(selectedIconPackPackage = pack.packageName) } },
                            tag = "launcher_icon_pack_${pack.packageName}",
                        )
                    }
                }
                if (state.iconPacks.isEmpty()) {
                    Text("Install any ADW/Nova-compatible icon pack to theme icons automatically.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }

        // VYOM Orb 3D Live Wallpaper (Home + Lock Screen)
        VyomOrbWallpaperCard(onStatusMessage = { launcherViewModel.showStatus(it) })

        // Notifications, AI Suggestions & Study Shield
        HudSectionLabel("Intelligence, Badges & Focus")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HudSettingToggleRow(
                    title = "Notification Dots",
                    subtitle = "Show unread indicator dots on launcher and drawer icons",
                    checked = cfg.showNotificationDots,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(showNotificationDots = v) } },
                    tag = "launcher_notif_dots_toggle",
                )
                HudSettingToggleRow(
                    title = "Unread Count Numbers",
                    subtitle = "Show exact notification count inside badges (e.g. 3, 9+)",
                    checked = cfg.showUnreadCounts,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(showUnreadCounts = v) } },
                    tag = "launcher_notif_counts_toggle",
                )
                if (!state.notificationAccessEnabled) {
                    OutlinedButton(
                        onClick = { context.startActivity(NotificationFeedStore.buildListenerSettingsIntent()) },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Grant Notification Access", color = palette.accent)
                    }
                }
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                HudSettingToggleRow(
                    title = "AI Routine Suggestions",
                    subtitle = "Locally suggest apps based on morning/afternoon/evening/night habits",
                    checked = cfg.showAiSuggestions,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(showAiSuggestions = v) } },
                    tag = "launcher_ai_suggest_toggle",
                )
                HudSettingToggleRow(
                    title = "Study Guard Shield",
                    subtitle = "Dim distracting apps and hide their badges during Study Guard sessions",
                    checked = cfg.focusShieldEnabled,
                    onCheckedChange = { v -> launcherViewModel.updateConfig { it.copy(focusShieldEnabled = v) } },
                    tag = "launcher_focus_shield_toggle",
                )
            }
        }

        // Gestures
        HudSectionLabel("Gesture Shortcuts")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LauncherGestureSlot.entries.forEach { slot ->
                    GestureBindingRow(
                        slot = slot,
                        selected = cfg.actionFor(slot),
                        onSelect = { action ->
                            launcherViewModel.updateConfig { it.copy(gestures = it.gestures + (slot to action)) }
                        },
                    )
                }
            }
        }

        // Private Space, Hide Lock & App Lock
        HudSectionLabel("Private Space, Hide Lock & App Lock")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HudSettingToggleRow(
                    title = "Private Space Lock",
                    subtitle = "Lock Private Space (Apps, Photos, Videos, Files & Notes) behind PIN or biometric",
                    checked = vaultConfig.hideLockEnabled,
                    onCheckedChange = { v -> VyomSecurityVault.updateConfig(context) { it.copy(hideLockEnabled = v) } },
                    tag = "security_hide_lock_toggle",
                )
                HudSettingToggleRow(
                    title = "Require Biometric / Device PIN",
                    subtitle = "Allow fingerprint, face, or screen lock credential to unlock vaults and apps",
                    checked = vaultConfig.biometricAllowed,
                    onCheckedChange = { v ->
                        VyomSecurityVault.updateConfig(context) { it.copy(biometricAllowed = v) }
                        launcherViewModel.updateConfig { it.copy(vaultBiometricEnabled = v) }
                    },
                    tag = "launcher_vault_bio_toggle",
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { showPinSetupDialog = true },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("security_set_pin_btn"),
                    ) {
                        Icon(Icons.Rounded.Password, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (vaultConfig.hasCustomPin) "Change Custom PIN" else "Set Custom PIN", color = palette.accent)
                    }
                }
                Text("Re-Lock Timeout", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0L to "Instant", 60_000L to "1 min", 300_000L to "5 min").forEach { (ms, label) ->
                        HudSelectChip(
                            label = label,
                            selected = vaultConfig.relockTimeoutMillis == ms,
                            onClick = { VyomSecurityVault.updateConfig(context) { it.copy(relockTimeoutMillis = ms) } },
                            tag = "security_relock_${ms}",
                        )
                    }
                }
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                HudSettingToggleRow(
                    title = "App Lock",
                    subtitle = "Require PIN or biometric before opening locked apps (system-wide via VYOM Accessibility Service)",
                    checked = vaultConfig.appLockEnabled,
                    onCheckedChange = { v -> VyomSecurityVault.updateConfig(context) { it.copy(appLockEnabled = v) } },
                    tag = "security_app_lock_toggle",
                )
                OutlinedButton(
                    onClick = { showAppLockDialog = true },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("security_manage_app_lock_btn"),
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manage Locked Apps (${vaultConfig.lockedPackages.size})", color = palette.accent)
                }
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                OutlinedTextField(
                    value = secretDraft,
                    onValueChange = { secretDraft = it },
                    singleLine = true,
                    label = { Text("Secret Drawer Search Phrase") },
                    supportingText = { Text("Typing this in drawer search opens Private Space", color = TextMuted) },
                    modifier = Modifier.fillMaxWidth().testTag("launcher_vault_phrase_input"),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            launcherViewModel.updateConfig {
                                it.copy(vaultSecretPhrase = secretDraft.trim().ifEmpty { "vault" })
                            }
                            launcherViewModel.showStatus("Secret phrase saved.")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Save Phrase")
                    }
                    OutlinedButton(
                        onClick = {
                            privateSpaceInitialTab = PrivateSpaceTab.ALL
                            showPrivateSpaceDialog = true
                        },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_settings_open_vault_btn"),
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Open Private Space (${state.hiddenApps.size} apps · ${vaultFiles.size} files · ${privateNotes.size} notes)",
                            color = palette.accent,
                        )
                    }
                }
            }
        }

        // VYOM Launcher Privacy Suite (100% On-Device)
        VyomPrivacySuiteSettingsSection(
            allApps = state.allApps,
            onStatusMessage = launcherViewModel::showStatus,
        )

        // Backup & Reset
        HudSectionLabel("Backup & Reset")
        HudGlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { exportBackupLauncher.launch("vyom_launcher_backup.json") },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_export_btn"),
                ) {
                    Icon(Icons.Rounded.Upload, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON", color = palette.accent)
                }
                OutlinedButton(
                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/plain")) },
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_import_btn"),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = TextBody, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import JSON", color = TextBody)
                }
                OutlinedButton(
                    onClick = { launcherViewModel.resetLayout() },
                    border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.6f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_reset_btn"),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = DestructiveRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset", color = DestructiveRed)
                }
            }
        }
    }

    val isVaultOpen = state.vaultUnlocked || !vaultConfig.hideLockEnabled

    if (showPrivateSpaceDialog) {
        PrivateSpaceDialog(
            initialTab = privateSpaceInitialTab,
            hiddenApps = state.hiddenApps,
            visibleApps = state.visibleApps,
            lockedPackages = vaultConfig.lockedPackages,
            vaultUnlocked = isVaultOpen,
            iconPackPackage = cfg.selectedIconPackPackage,
            hasCustomPin = vaultConfig.hasCustomPin,
            allowBiometric = vaultConfig.biometricAllowed,
            onUnlockWithPin = { pin -> launcherViewModel.unlockVaultWithPin(pin) },
            onUnlockWithBiometric = { launcherViewModel.unlockVault(context) },
            onLaunchApp = { launcherViewModel.launchApp(it, context) },
            onHideApp = { pkg -> launcherViewModel.setHidden(pkg, true) },
            onUnhideApp = { pkg -> launcherViewModel.setHidden(pkg, false) },
            onToggleAppLock = { pkg -> launcherViewModel.toggleAppLock(pkg) },
            onDismiss = {
                showPrivateSpaceDialog = false
                launcherViewModel.lockVault()
            },
        )
    }

    if (showPinSetupDialog) {
        PinSetupDialog(
            hasExistingPin = vaultConfig.hasCustomPin,
            onSavePin = { pin ->
                if (VyomSecurityVault.setPin(context, pin)) {
                    launcherViewModel.showStatus("Custom Vault & App Lock PIN saved.")
                }
            },
            onClearPin = {
                VyomSecurityVault.clearPin(context)
                launcherViewModel.showStatus("Custom PIN removed.")
            },
            onDismiss = { showPinSetupDialog = false },
        )
    }

    if (showAppLockDialog) {
        AppLockManagerDialog(
            allApps = state.allApps,
            lockedPackages = vaultConfig.lockedPackages,
            onToggleLock = { pkg -> VyomSecurityVault.toggleLockedPackage(context, pkg) },
            onDismiss = { showAppLockDialog = false },
        )
    }

    if (showOrbitPicker) {
        OrbitAppPickerDialog(
            orbitApps = state.orbitApps,
            allApps = state.visibleApps,
            onAddOrToggle = launcherViewModel::toggleOrbitApp,
            onMoveStep = launcherViewModel::moveOrbitAppByStep,
            onDismiss = { showOrbitPicker = false },
        )
    }
}

@Composable
private fun GestureBindingRow(
    slot: LauncherGestureSlot,
    selected: LauncherGestureAction,
    onSelect: (LauncherGestureAction) -> Unit,
) {
    val palette = LocalOrbPalette.current
    var expanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(slot.displayName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = TextBody)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.heightIn(min = 48.dp).testTag("launcher_gesture_${slot.name.lowercase(Locale.US)}"),
            ) {
                Text(selected.label, color = palette.accent)
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = palette.accent)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = CardDark,
            ) {
                LauncherGestureAction.entries.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label, color = if (action == selected) palette.accent else TextBody) },
                        onClick = {
                            expanded = false
                            onSelect(action)
                        },
                    )
                }
            }
        }
    }
}
