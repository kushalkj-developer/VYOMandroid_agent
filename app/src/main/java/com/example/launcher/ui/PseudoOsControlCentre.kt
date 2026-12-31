package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalette
import com.example.launcher.theme.PseudoOsPlatformBridge

private data class QuickTileSpec(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val active: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun PseudoOsControlCentreOverlay(
    visible: Boolean,
    palette: PseudoOsPalette,
    pseudoConfig: PseudoOsConfig,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    onStatusMessage: (String) -> Unit,
    onOpenShade: () -> Unit,
    onOpenPowerSheet: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it / 4 },
        exit = fadeOut() + slideOutVertically { -it / 4 },
    ) {
        val context = LocalContext.current
        var torchOn by remember { mutableStateOf(false) }
        var volumePct by remember { mutableFloatStateOf(0.5f) }
        var brightnessPct by remember { mutableFloatStateOf(0.6f) }

        LaunchedEffect(visible) {
            if (visible) {
                volumePct = PseudoOsPlatformBridge.readMediaVolumePercent(context) / 100f
                brightnessPct = PseudoOsPlatformBridge.readBrightnessFraction(context)
            }
        }

        val tiles = listOf(
            QuickTileSpec("wifi", "Wi-Fi", Icons.Rounded.Wifi, active = true) {
                PseudoOsPlatformBridge.openWifiPanel(context)
            },
            QuickTileSpec("bt", "Bluetooth", Icons.Rounded.Bluetooth) {
                PseudoOsPlatformBridge.openBluetoothSettings(context)
            },
            QuickTileSpec("data", "Mobile Data", Icons.Rounded.SignalCellularAlt) {
                PseudoOsPlatformBridge.openMobileDataSettings(context)
            },
            QuickTileSpec("torch", if (torchOn) "Torch On" else "Flashlight", Icons.Rounded.FlashlightOn, active = torchOn) {
                val next = !torchOn
                PseudoOsPlatformBridge.toggleTorch(context, next)
                    .onSuccess {
                        torchOn = it
                        onStatusMessage(if (it) "Flashlight on" else "Flashlight off")
                    }
                    .onFailure { err ->
                        onStatusMessage(err.message ?: "Flashlight unavailable")
                    }
            },
            QuickTileSpec("dnd", "Do Not Disturb", Icons.Rounded.DoNotDisturbOn) {
                PseudoOsPlatformBridge.openDndSettings(context)
            },
            QuickTileSpec("plane", "Airplane", Icons.Rounded.AirplanemodeActive) {
                PseudoOsPlatformBridge.openAirplaneSettings(context)
            },
            QuickTileSpec("loc", "Location", Icons.Rounded.LocationOn) {
                PseudoOsPlatformBridge.openLocationSettings(context)
            },
            QuickTileSpec("shot", "Screenshot", Icons.Rounded.Screenshot) {
                if (!PseudoOsPlatformBridge.performTakeScreenshot()) {
                    onStatusMessage("Enable VYOM Accessibility for screenshots.")
                }
            },
        )

        PseudoOsOverlayBackdrop(
            palette = palette,
            config = pseudoConfig,
            scrimAlpha = 0.68f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .testTag("pseudo_os_control_centre_root"),
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        if (palette.id == PseudoOsId.NOTHING_OS) {
                            DotMatrixClockDisplay(timeText = timeText, activeColor = Color.White, dotAccentColor = palette.accent, dotSizeDp = 3.2.dp)
                        } else {
                            Text(timeText, color = palette.onSurface, fontFamily = palette.displayFont, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "$dateText  •  ${if (batteryPct >= 0) "$batteryPct%" else "—"}",
                            color = palette.muted,
                            fontSize = 12.sp,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { PseudoOsPlatformBridge.openSystemSettings(context) }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "System Settings", tint = palette.onSurface)
                        }
                        IconButton(onClick = onOpenPowerSheet) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Power Menu", tint = palette.accent)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("pseudo_os_cc_close_btn"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Control Centre", tint = palette.onSurface)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                when (palette.id) {
                    PseudoOsId.PIXEL -> {
                        // Pixel puts brightness slider right at the TOP
                        PseudoOsHorizontalSliderCard(
                            label = "Display Brightness",
                            value = brightnessPct,
                            icon = Icons.Rounded.BrightnessHigh,
                            palette = palette,
                            onChange = { brightnessPct = it },
                            onFinished = {
                                onStatusMessage("Opening Display settings to adjust system brightness")
                                PseudoOsPlatformBridge.openDisplaySettings(context)
                            },
                        )
                        Spacer(Modifier.height(12.dp))
                        // 2-column Material You stadium pill tiles
                        tiles.chunked(2).forEach { pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            ) {
                                pair.forEach { tile ->
                                    PseudoOsWidePillTile(tile, palette, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        PseudoOsHorizontalSliderCard(
                            label = "Media Volume (${(volumePct * 100).toInt()}%)",
                            value = volumePct,
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            palette = palette,
                            onChange = {
                                volumePct = it
                                PseudoOsPlatformBridge.setMediaVolumePercent(context, (it * 100).toInt())
                            },
                            onFinished = {},
                        )
                    }

                    PseudoOsId.HYPER_OS -> {
                        // Signature HyperOS layout: big connectivity pair + side-by-side VERTICAL thick pill sliders
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            tiles.take(2).forEach { tile ->
                                PseudoOsWidePillTile(tile, palette, modifier = Modifier.weight(1f), minHeight = 76.dp)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().height(210.dp),
                        ) {
                            HyperOsVerticalSlider(
                                label = "BRIGHT",
                                value = brightnessPct,
                                icon = Icons.Rounded.BrightnessHigh,
                                palette = palette,
                                onValueChange = { brightnessPct = it },
                                onRelease = {
                                    onStatusMessage("Tap Display settings for system brightness")
                                    PseudoOsPlatformBridge.openDisplaySettings(context)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            HyperOsVerticalSlider(
                                label = "VOLUME",
                                value = volumePct,
                                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                                palette = palette,
                                onValueChange = {
                                    volumePct = it
                                    PseudoOsPlatformBridge.setMediaVolumePercent(context, (it * 100).toInt())
                                },
                                onRelease = {},
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        tiles.drop(2).chunked(3).forEach { rowTiles ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            ) {
                                rowTiles.forEach { tile ->
                                    PseudoOsSquareTile(tile, palette, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    PseudoOsId.NOTHING_OS -> {
                        // Nothing OS GIANT circular toggles + crimson active dot
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            tiles.take(2).forEach { tile ->
                                NothingGiantCircleToggle(tile, palette, modifier = Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        tiles.drop(2).chunked(3).forEach { rowTiles ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            ) {
                                rowTiles.forEach { tile ->
                                    NothingSmallCircleToggle(tile, palette, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        PseudoOsHorizontalSliderCard(
                            label = "MEDIA VOL ${(volumePct * 100).toInt()}%",
                            value = volumePct,
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            palette = palette,
                            onChange = {
                                volumePct = it
                                PseudoOsPlatformBridge.setMediaVolumePercent(context, (it * 100).toInt())
                            },
                            onFinished = {},
                        )
                    }

                    PseudoOsId.ONE_UI, PseudoOsId.COLOR_OS, PseudoOsId.VYOM_DEFAULT -> {
                        // One UI / ColorOS grouped glass card matrix
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            tiles.take(2).forEach { tile ->
                                PseudoOsWidePillTile(tile, palette, modifier = Modifier.weight(1f), minHeight = 70.dp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        PseudoOsGlassCard(
                            palette = palette,
                            modifier = Modifier.fillMaxWidth().padding(0.dp),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                tiles.drop(2).chunked(3).forEach { rowTiles ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        rowTiles.forEach { tile ->
                                            PseudoOsSquareTile(tile, palette, modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        PseudoOsHorizontalSliderCard(
                            label = "Brightness (opens Display Settings)",
                            value = brightnessPct,
                            icon = Icons.Rounded.BrightnessHigh,
                            palette = palette,
                            onChange = { brightnessPct = it },
                            onFinished = { PseudoOsPlatformBridge.openDisplaySettings(context) },
                        )
                        Spacer(Modifier.height(10.dp))
                        PseudoOsHorizontalSliderCard(
                            label = "Media Volume (${(volumePct * 100).toInt()}%)",
                            value = volumePct,
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            palette = palette,
                            onChange = {
                                volumePct = it
                                PseudoOsPlatformBridge.setMediaVolumePercent(context, (it * 100).toInt())
                            },
                            onFinished = {},
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Quick footer actions wired to real VYOM services
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PseudoOsPillChip(
                        label = "Alerts",
                        icon = Icons.Rounded.Notifications,
                        palette = palette,
                        onClick = onOpenShade,
                        modifier = Modifier.weight(1f),
                    )
                    PseudoOsPillChip(
                        label = "Lock",
                        icon = Icons.Rounded.Lock,
                        palette = palette,
                        onClick = {
                            if (!PseudoOsPlatformBridge.lockDeviceNow(context)) {
                                onStatusMessage("Enable VYOM Device Admin to lock instantly.")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PseudoOsPillChip(
                        label = "Camera",
                        icon = Icons.Rounded.CameraAlt,
                        palette = palette,
                        onClick = { PseudoOsPlatformBridge.openCamera(context) },
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Non-root overlay: connectivity & brightness toggles open official Android system panels. Torch, volume, lock & screenshot use real VYOM permissions.",
                    color = palette.muted.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun PseudoOsWidePillTile(
    tile: QuickTileSpec,
    palette: PseudoOsPalette,
    modifier: Modifier = Modifier,
    minHeight: androidx.compose.ui.unit.Dp = 64.dp,
) {
    Surface(
        shape = RoundedCornerShape(palette.tileRadiusDp),
        color = if (tile.active) palette.primary.copy(alpha = 0.30f) else palette.surfaceElevated.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, if (tile.active) palette.accent else palette.border),
        modifier = modifier
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(palette.tileRadiusDp))
            .clickable(onClick = tile.onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = tile.label,
                tint = if (tile.active) palette.accent else palette.onSurface,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = tile.label,
                color = palette.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PseudoOsSquareTile(
    tile: QuickTileSpec,
    palette: PseudoOsPalette,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (tile.active) palette.primary.copy(alpha = 0.28f) else palette.surfaceElevated.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, if (tile.active) palette.accent else palette.border),
        modifier = modifier
            .heightIn(min = 78.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = tile.onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(8.dp),
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = tile.label,
                tint = if (tile.active) palette.accent else palette.onSurface,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tile.label,
                color = palette.onSurface,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HyperOsVerticalSlider(
    label: String,
    value: Float,
    icon: ImageVector,
    palette: PseudoOsPalette,
    onValueChange: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(32.dp))
            .background(palette.surfaceElevated.copy(alpha = 0.72f))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { onRelease() },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / size.height.coerceAtLeast(1)
                        onValueChange((value + delta).coerceIn(0.05f, 1f))
                    },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(value.coerceIn(0.06f, 1f))
                .background(
                    Brush.verticalGradient(
                        listOf(palette.accent, palette.primary),
                    ),
                ),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize().padding(vertical = 16.dp),
        ) {
            Text(
                text = "${(value * 100).toInt()}%",
                color = Color.White,
                fontFamily = palette.monoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, contentDescription = label, tint = Color(0xFF0B0E14), modifier = Modifier.size(26.dp))
                Spacer(Modifier.height(4.dp))
                Text(label, color = Color(0xFF0B0E14), fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun NothingGiantCircleToggle(
    tile: QuickTileSpec,
    palette: PseudoOsPalette,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = if (tile.active) Color.White else Color(0xE61B1B1B),
        border = BorderStroke(1.dp, if (tile.active) Color.White else Color.White.copy(alpha = 0.28f)),
        modifier = modifier
            .height(92.dp)
            .clip(CircleShape)
            .clickable(onClick = tile.onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = tile.label,
                tint = if (tile.active) Color.Black else Color.White,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = tile.label.uppercase(),
                    color = if (tile.active) Color.Black else Color.White,
                    fontFamily = palette.monoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
                if (tile.active) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(palette.accent))
                }
            }
        }
    }
}

@Composable
private fun NothingSmallCircleToggle(
    tile: QuickTileSpec,
    palette: PseudoOsPalette,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = if (tile.active) Color.White else Color(0xE61B1B1B),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .clickable(onClick = tile.onClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = tile.label,
                    tint = if (tile.active) Color.Black else Color.White,
                    modifier = Modifier.size(24.dp),
                )
                if (tile.active) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(palette.accent),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = tile.label.uppercase(),
            color = palette.muted,
            fontFamily = palette.monoFont,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PseudoOsHorizontalSliderCard(
    label: String,
    value: Float,
    icon: ImageVector,
    palette: PseudoOsPalette,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    PseudoOsGlassCard(
        palette = palette,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(label, color = palette.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Slider(
                value = value,
                onValueChange = onChange,
                onValueChangeFinished = onFinished,
                colors = SliderDefaults.colors(
                    thumbColor = palette.accent,
                    activeTrackColor = palette.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                ),
            )
        }
    }
}
