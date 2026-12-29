package com.example.wallpaper

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.HudGlassCard
import com.example.ui.screens.HudSectionLabel
import com.example.ui.screens.HudSelectChip
import com.example.ui.screens.HudSettingToggleRow
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

/**
 * Interactive Launcher Hub card for configuring and applying the VYOM Orb 3D Live Wallpaper.
 * Includes a live touch-reactive preview powered by the exact VyomOrb3DRenderer used on Home & Lock screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VyomOrbWallpaperCard(
    onStatusMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current.density
    val cfg by VyomOrbLiveBridge.config.collectAsStateWithLifecycle()

    val isWallpaperActiveState = remember { androidx.compose.runtime.mutableStateOf(VyomOrbLiveBridge.isVyomWallpaperActive(context)) }
    val renderer = remember(density) { VyomOrb3DRenderer(density = density, starCount = 38, dustCount = 44, spikeCount = 20) }
    val frameTick = remember { mutableLongStateOf(0L) }

    val batteryPct = remember {
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (lvl >= 0 && scale > 0) (lvl * 100 / scale) else 85
        }.getOrDefault(85)
    }

    LaunchedEffect(Unit) {
        VyomOrbLiveBridge.ensureLoaded(context)
        isWallpaperActiveState.value = VyomOrbLiveBridge.isVyomWallpaperActive(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isWallpaperActiveState.value = VyomOrbLiveBridge.isVyomWallpaperActive(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderer.release()
        }
    }

    LaunchedEffect(renderer) {
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                val snap = VyomOrbLiveBridge.currentSnapshot(context)
                renderer.step(dt, 0f, 0f, VyomOrbLiveBridge.config.value, snap)
                frameTick.longValue = now
            }
        }
    }

    HudSectionLabel("VYOM Orb 3D Live Wallpaper")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Pure passive 3D wallpaper preview window (zero touch response)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VoidBlack,
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("orb_wallpaper_preview_canvas"),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        @Suppress("UNUSED_EXPRESSION")
                        frameTick.longValue
                        val snap = VyomOrbLiveBridge.currentSnapshot(context)
                        renderer.draw(
                            canvas = drawContext.canvas.nativeCanvas,
                            width = size.width,
                            height = size.height,
                            config = cfg.copy(verticalOffsetFraction = 0f),
                            snapshot = snap,
                            batteryPercent = batteryPct,
                            ambientMode = false,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = VoidBlack.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                    ) {
                        Text(
                            text = "Passive 3D Motion · Zero Touch Reaction · Battery Safe",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Button(
                onClick = {
                    runCatching {
                        context.startActivity(VyomOrbLiveBridge.buildApplyIntent(context))
                    }.onFailure {
                        onStatusMessage("Live wallpaper picker is unavailable on this device.")
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("orb_wallpaper_apply_btn"),
            ) {
                Icon(
                    imageVector = if (isWallpaperActiveState.value) Icons.Rounded.CheckCircle else Icons.Rounded.Wallpaper,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(if (isWallpaperActiveState.value) "Active — Customize / Re-apply" else "Set as Home & Lock Live Wallpaper")
            }

            Text(
                text = "In Android's preview, tap \"Set wallpaper\" → choose \"Home screen and lock screen\" to run the 3D Orb on both.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )

            // State Preview Chips
            Text("Preview Assistant State", style = MaterialTheme.typography.labelMedium, color = TextBody)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HudSelectChip(
                    label = "Auto (Live)",
                    selected = cfg.previewStateOverride == null,
                    onClick = { VyomOrbLiveBridge.updateConfig(context) { it.copy(previewStateOverride = null) } },
                    tag = "orb_wp_state_auto",
                )
                listOf(
                    OrbAnimState.IDLE,
                    OrbAnimState.LISTENING,
                    OrbAnimState.THINKING,
                    OrbAnimState.SPEAKING,
                ).forEach { st ->
                    HudSelectChip(
                        label = st.label,
                        selected = cfg.previewStateOverride == st,
                        onClick = { VyomOrbLiveBridge.updateConfig(context) { it.copy(previewStateOverride = st) } },
                        tag = "orb_wp_state_${st.name.lowercase(Locale.US)}",
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            HudSettingToggleRow(
                title = "Gyroscope 3D Tilt & Parallax",
                subtitle = "Orb, rings & starfield shift smoothly in 3D as you tilt your phone (passive wallpaper only — zero touch response)",
                checked = cfg.gyroParallaxEnabled,
                onCheckedChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(gyroParallaxEnabled = v, touchReactive = false) } },
                tag = "orb_wp_gyro_toggle",
            )
            HudSettingToggleRow(
                title = "Chrono-Constellation Halo (Unique)",
                subtitle = "Dynamic particle filaments + subtle 24h time, battery, focus & notification arc",
                checked = cfg.signatureChronoHalo,
                onCheckedChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(signatureChronoHalo = v) } },
                tag = "orb_wp_chrono_toggle",
            )
            HudSettingToggleRow(
                title = "Parallax Starfield",
                subtitle = "3-layer floating cosmic dust drifting behind the Orb",
                checked = cfg.showAmbientStars,
                onCheckedChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(showAmbientStars = v) } },
                tag = "orb_wp_stars_toggle",
            )
            HudSettingToggleRow(
                title = "Battery-Saver Adaptive FPS",
                subtitle = "60 FPS when active/touching, 24 FPS idle, 15 FPS low battery, 0% screen off",
                checked = cfg.batterySaverCap,
                onCheckedChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(batterySaverCap = v) } },
                tag = "orb_wp_battery_toggle",
            )

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            Text("3D Tilt Depth: ${String.format(Locale.US, "%.1fx", cfg.tiltStrength)}", style = MaterialTheme.typography.bodyMedium, color = TextBody)
            Slider(
                value = cfg.tiltStrength,
                onValueChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(tiltStrength = v.coerceIn(0.3f, 1.6f)) } },
                valueRange = 0.3f..1.6f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
            )

            Text("Orb Scale: ${String.format(Locale.US, "%.2fx", cfg.orbScale)}", style = MaterialTheme.typography.bodyMedium, color = TextBody)
            Slider(
                value = cfg.orbScale,
                onValueChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(orbScale = v.coerceIn(0.65f, 1.35f)) } },
                valueRange = 0.65f..1.35f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
            )

            Text("Vertical Position: ${String.format(Locale.US, "%+d%%", (cfg.verticalOffsetFraction * 100).toInt())}", style = MaterialTheme.typography.bodyMedium, color = TextBody)
            Slider(
                value = cfg.verticalOffsetFraction,
                onValueChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(verticalOffsetFraction = v.coerceIn(-0.25f, 0.25f)) } },
                valueRange = -0.25f..0.25f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
            )

            Text("Icon Readability Dim: ${cfg.dimPercent}%", style = MaterialTheme.typography.bodyMedium, color = TextBody)
            Slider(
                value = cfg.dimPercent.toFloat(),
                onValueChange = { v -> VyomOrbLiveBridge.updateConfig(context) { it.copy(dimPercent = v.toInt().coerceIn(0, 70)) } },
                valueRange = 0f..70f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.primary),
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Tip: Change Orb Theme in Appearance anytime — the live wallpaper updates automatically.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent.copy(alpha = 0.85f),
                )
            }
        }
    }
}
