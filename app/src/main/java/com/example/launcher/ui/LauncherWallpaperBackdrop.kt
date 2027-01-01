package com.example.launcher.ui

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.launcher.BackdropAtmosphereMode
import com.example.launcher.LauncherConfig
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.wallpaper.OrbAnimState
import com.example.wallpaper.VyomOrb3DRenderer
import com.example.wallpaper.VyomOrbLiveBridge
import com.example.wallpaper.VyomOrbLiveSnapshot
import com.example.wallpaper.VyomOrbWallpaperConfig

/**
 * Default VYOM Launcher backdrop rendering the signature 3D VYOM Orb passively
 * with smooth gyro parallax and zero touch reaction.
 */
@Composable
fun DefaultOrbWallpaperBackdrop(
    tilt: Pair<Float, Float>,
    dimPercent: Int,
    focusGuardActive: Boolean,
    unreadCount: Int,
    backdropAtmosphere: BackdropAtmosphereMode = BackdropAtmosphereMode.NEURAL_STARFIELD,
    spacetimeWarpEnabled: Boolean = true,
    touchSingularity: Offset? = null,
    touchStrength: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val palette = LocalOrbPalette.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestTilt = rememberUpdatedState(tilt)
    val latestFocusGuard = rememberUpdatedState(focusGuardActive)
    val latestUnread = rememberUpdatedState(unreadCount)
    val latestPaletteMode = rememberUpdatedState(palette.mode)

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val renderer = remember(density) {
        VyomOrb3DRenderer(
            density = density,
            starCount = 54,
            dustCount = 48,
            spikeCount = 20,
        )
    }
    DisposableEffect(renderer) {
        onDispose { renderer.release() }
    }

    val batteryPct = remember { readBackdropBatteryPercent(context) }
    val frameTick = remember { mutableLongStateOf(0L) }
    val frameSnapshotState = remember {
        mutableStateOf(
            VyomOrbLiveSnapshot(
                themeMode = palette.mode,
                focusGuardActive = focusGuardActive,
                unreadCount = unreadCount,
            ),
        )
    }

    val passiveConfig = remember(dimPercent, backdropAtmosphere) {
        VyomOrbWallpaperConfig(
            gyroParallaxEnabled = true,
            tiltStrength = 1.0f,
            touchReactive = false,
            showAmbientStars = backdropAtmosphere == BackdropAtmosphereMode.NEURAL_STARFIELD,
            signatureChronoHalo = true,
            batterySaverCap = true,
            dimPercent = dimPercent.coerceIn(0, 85),
            orbScale = 0.98f,
            verticalOffsetFraction = -0.02f,
        )
    }

    LaunchedEffect(renderer, passiveConfig, isResumed) {
        if (!isResumed) return@LaunchedEffect
        var lastTick = withFrameNanos { it }
        var lastDraw = 0L
        val frameIntervalNs = 33_333_333L // ~30fps battery-safe idle backdrop
        while (true) {
            withFrameNanos { now ->
                if (now - lastDraw < frameIntervalNs) return@withFrameNanos
                val dt = ((now - lastTick) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastTick = now
                lastDraw = now
                val bridgeSnap = VyomOrbLiveBridge.currentSnapshot(context)
                val focusOn = latestFocusGuard.value
                val snap = VyomOrbLiveSnapshot(
                    state = if (focusOn) OrbAnimState.IDLE else bridgeSnap.state,
                    audioLevel = bridgeSnap.audioLevel,
                    themeMode = latestPaletteMode.value,
                    focusGuardActive = focusOn,
                    unreadCount = latestUnread.value,
                    updatedAtMillis = System.currentTimeMillis(),
                )
                frameSnapshotState.value = snap
                val curTilt = latestTilt.value
                renderer.step(
                    dtSec = dt,
                    rawTiltX = curTilt.first * 0.48f,
                    rawTiltY = curTilt.second * 0.48f,
                    config = passiveConfig,
                    snapshot = snap,
                )
                frameTick.longValue = now
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick.longValue
            val snap = frameSnapshotState.value
            drawIntoCanvas { canvas ->
                renderer.draw(
                    canvas = canvas.nativeCanvas,
                    width = size.width,
                    height = size.height,
                    config = passiveConfig,
                    snapshot = snap,
                    batteryPercent = batteryPct,
                    ambientMode = false,
                )
            }
        }
        SpatialAtmosphereCanvas(
            atmosphere = backdropAtmosphere,
            tilt = tilt,
            touchPoint = touchSingularity,
            touchIntensity = touchStrength,
            spacetimeWarpEnabled = spacetimeWarpEnabled,
            focusGuardActive = focusGuardActive,
            batteryPercent = batteryPct,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LauncherWallpaperSheet(
    visible: Boolean,
    config: LauncherConfig,
    onPickFromGallery: () -> Unit,
    onUseDefaultOrb: () -> Unit,
    onDimChange: (Int) -> Unit,
    onBlurChange: (Int) -> Unit,
    onApplySystemLiveWallpaper: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val palette = LocalOrbPalette.current
    val isDefaultOrb = config.customWallpaperUri.isBlank()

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
                .navigationBarsPadding()
                .testTag("launcher_wallpaper_sheet"),
        ) {
            Text(
                text = "Launcher Wallpaper",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = HeadingFontFamily, letterSpacing = 0.sp),
                color = Color.White,
            )

            // Option 1: Default VYOM Orb Wallpaper
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isDefaultOrb) palette.primary.copy(alpha = 0.14f) else MutedDark.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, if (isDefaultOrb) palette.accent.copy(alpha = 0.65f) else BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        onUseDefaultOrb()
                        onDismiss()
                    }
                    .testTag("launcher_wallpaper_use_orb_btn"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VYOM Orb Default Wallpaper",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                        Text(
                            text = "Passive 3D gyro Orb motion · zero touch distraction",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    if (isDefaultOrb) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = palette.accent)
                    }
                }
            }

            // Option 2: Gallery Photo Picker
            Button(
                onClick = {
                    onDismiss()
                    onPickFromGallery()
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("launcher_wallpaper_gallery_btn"),
            ) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (isDefaultOrb) "Choose Wallpaper from Gallery" else "Change Gallery Wallpaper")
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            Text("Dimming: ${config.wallpaperDimPercent}%", style = MaterialTheme.typography.bodyMedium, color = TextBody)
            Slider(
                value = config.wallpaperDimPercent.toFloat(),
                onValueChange = { onDimChange(it.toInt().coerceIn(0, 90)) },
                valueRange = 0f..90f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
            )

            if (!isDefaultOrb) {
                Text("Gallery Photo Blur: ${config.wallpaperBlurDp} dp", style = MaterialTheme.typography.bodyMedium, color = TextBody)
                Slider(
                    value = config.wallpaperBlurDp.toFloat(),
                    onValueChange = { onBlurChange(it.toInt().coerceIn(0, 24)) },
                    valueRange = 0f..24f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
                )
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onApplySystemLiveWallpaper()
                },
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply Orb to Lock & Home Screen", color = palette.accent)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun readBackdropBatteryPercent(context: Context): Int {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return -1
    return (level * 100) / scale
}
