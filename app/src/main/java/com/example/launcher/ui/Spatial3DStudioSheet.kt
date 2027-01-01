package com.example.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.AppDrawerMode
import com.example.launcher.BackdropAtmosphereMode
import com.example.launcher.HomeLayoutPreset
import com.example.launcher.LauncherConfig
import com.example.launcher.OrbitLoopShape
import com.example.launcher.OrbitPhysicsMode
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlin.math.roundToInt

/**
 * In-place 3D Spatial Studio sheet accessible directly from the Launcher Home HUD.
 * Lets users switch 3D Home Concepts, Orbit Physics Modes, Ring Geometry, Drawer 3D Wheels,
 * and live 3D depth/motion FX without navigating deep into sub-settings.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Spatial3DStudioSheet(
    visible: Boolean,
    config: LauncherConfig,
    onSelectLayout: (HomeLayoutPreset) -> Unit,
    onSelectPhysicsMode: (OrbitPhysicsMode) -> Unit,
    onSelectAtmosphere: (BackdropAtmosphereMode) -> Unit,
    onSelectOrbitShape: (OrbitLoopShape) -> Unit,
    onSelectDrawerMode: (AppDrawerMode) -> Unit,
    onGyroDepthChange: (Float) -> Unit,
    onToggleWarpLaunch: (Boolean) -> Unit,
    onToggleTouchShockwaves: (Boolean) -> Unit,
    onToggleNotificationSparks: (Boolean) -> Unit,
    onToggleIntentSatellites: (Boolean) -> Unit,
    onToggleSpacetimeWarp: (Boolean) -> Unit,
    onToggleNotificationComets: (Boolean) -> Unit,
    onToggleFocusDome: (Boolean) -> Unit,
    onToggleAiContextDock: (Boolean) -> Unit,
    onToggleOrbitPaused: (Boolean) -> Unit,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val palette = LocalOrbPalette.current
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = palette.primary.copy(alpha = 0.22f),
        selectedLabelColor = palette.accent,
        containerColor = MutedDark.copy(alpha = 0.55f),
        labelColor = TextBody,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardDark,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("spatial_3d_studio_sheet"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Column {
                        Text(
                            text = "VYOM 3D Studio",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = HeadingFontFamily, letterSpacing = 0.sp),
                            color = Color.White,
                        )
                        Text(
                            text = "Live 3D perspective, orbital physics & motion FX",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenFullSettings()
                    },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text(" All", color = palette.accent)
                }
            }

            HorizontalDivider(color = BorderSubtle)

            StudioSectionLabel("3D HOME EXPERIENCE")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HomeLayoutPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = config.layoutPreset == preset,
                        onClick = { onSelectLayout(preset) },
                        label = { Text(preset.displayName, fontSize = 12.sp) },
                        colors = chipColors,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("studio_layout_${preset.name}"),
                    )
                }
            }

            StudioSectionLabel("3D VISUAL ATMOSPHERE")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BackdropAtmosphereMode.entries.forEach { atmo ->
                    FilterChip(
                        selected = config.backdropAtmosphere == atmo,
                        onClick = { onSelectAtmosphere(atmo) },
                        label = { Text(atmo.displayName, fontSize = 12.sp) },
                        colors = chipColors,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("studio_atmosphere_${atmo.name}"),
                    )
                }
            }

            StudioSectionLabel("3D ORBIT PHYSICS")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OrbitPhysicsMode.entries.forEach { mode ->
                    FilterChip(
                        selected = config.orbitPhysicsMode == mode,
                        onClick = { onSelectPhysicsMode(mode) },
                        label = { Text(mode.displayName, fontSize = 12.sp) },
                        colors = chipColors,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("studio_physics_${mode.name}"),
                    )
                }
            }

            StudioSectionLabel("ORBIT RING GEOMETRY")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OrbitLoopShape.entries.forEach { shape ->
                    FilterChip(
                        selected = config.orbitLoopShape == shape,
                        onClick = { onSelectOrbitShape(shape) },
                        label = { Text(shape.displayName, fontSize = 12.sp) },
                        colors = chipColors,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("studio_shape_${shape.name}"),
                    )
                }
            }

            StudioSectionLabel("APP DRAWER 3D MODE")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AppDrawerMode.entries.forEach { mode ->
                    FilterChip(
                        selected = config.drawerMode == mode,
                        onClick = { onSelectDrawerMode(mode) },
                        label = { Text(mode.displayName, fontSize = 12.sp) },
                        colors = chipColors,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("studio_drawer_${mode.name}"),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MutedDark.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("3D Parallax & Motion Depth", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        Text(
                            text = "${(config.gyroDepthMultiplier * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                            color = palette.accent,
                        )
                    }
                    Slider(
                        value = config.gyroDepthMultiplier.coerceIn(0f, 2f),
                        onValueChange = onGyroDepthChange,
                        valueRange = 0f..2f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.primary,
                        ),
                    )
                    StudioSwitchRow("Touch Spacetime Grid Warp", config.spacetimeWarpEnabled, onToggleSpacetimeWarp)
                    StudioSwitchRow("3D Orbiting Notification Comets", config.notificationCometsEnabled, onToggleNotificationComets)
                    StudioSwitchRow("3D Geodesic Focus Shield Dome", config.focusDomeEnabled, onToggleFocusDome)
                    StudioSwitchRow("Live AI Context Dock", config.aiContextDockEnabled, onToggleAiContextDock)
                    StudioSwitchRow("Hyper-Drive 3D Launch Warp", config.warpLaunchEnabled, onToggleWarpLaunch)
                    StudioSwitchRow("Touch Ripples & Shockwaves", config.touchShockwavesEnabled, onToggleTouchShockwaves)
                    StudioSwitchRow("Notification Photon Sparks", config.notificationSparksEnabled, onToggleNotificationSparks)
                    StudioSwitchRow("Gravity Aura Micro-Moons & Actions", config.intentSatellitesEnabled, onToggleIntentSatellites)
                    StudioSwitchRow("Pause Continuous Orbit Drift", config.orbitRotationPaused, onToggleOrbitPaused)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StudioSectionLabel(text: String) {
    val palette = LocalOrbPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = MonoFontFamily,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.Bold,
        ),
        color = palette.accent,
    )
}

@Composable
private fun StudioSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalOrbPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = TextBody,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = VoidBlack,
                checkedTrackColor = palette.accent,
            ),
        )
    }
}
