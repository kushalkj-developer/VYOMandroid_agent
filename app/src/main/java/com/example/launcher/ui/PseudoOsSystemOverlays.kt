package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.LauncherAppEntry
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalette
import com.example.launcher.theme.PseudoOsPlatformBridge
import kotlinx.coroutines.delay

@Composable
fun PseudoOsLockAndAodOverlay(
    visible: Boolean,
    palette: PseudoOsPalette,
    pseudoConfig: PseudoOsConfig,
    timeText: String,
    dateText: String,
    batteryPct: Int,
    isCharging: Boolean,
    unreadCount: Int,
    onUnlock: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)),
        exit = fadeOut(tween(220)),
    ) {
        val pulseTransition = rememberInfiniteTransition(label = "aod_charge_pulse")
        val chargeScale by pulseTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
            label = "charge_scale",
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (palette.id == PseudoOsId.NOTHING_OS) {
                        Brush.verticalGradient(listOf(Color.Black, Color(0xFF0A0A0A), Color.Black))
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color(0xE605080F),
                                palette.glassTint.copy(alpha = 0.90f),
                                Color(0xF5030509),
                            ),
                        )
                    },
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .navigationBarsPadding()
                .clickable(onClick = onUnlock)
                .testTag("pseudo_os_lock_aod_root"),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = dateText.uppercase(),
                        color = palette.muted,
                        fontFamily = palette.monoFont,
                        fontSize = 12.sp,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    if (palette.id == PseudoOsId.NOTHING_OS) {
                        DotMatrixClockDisplay(
                            timeText = timeText,
                            activeColor = Color.White,
                            dotAccentColor = palette.accent,
                            dotSizeDp = 6.2.dp,
                        )
                    } else {
                        Text(
                            text = timeText,
                            color = palette.onSurface,
                            fontFamily = palette.displayFont,
                            fontSize = if (palette.id == PseudoOsId.HYPER_OS) 78.sp else 72.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-2).sp,
                        )
                    }
                    if (unreadCount > 0) {
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = CircleShape,
                            color = palette.surfaceElevated.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, palette.border),
                        ) {
                            Text(
                                text = "$unreadCount unread notifications",
                                color = palette.onSurface,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // Live battery & charging ring
                Surface(
                    shape = CircleShape,
                    color = palette.surface.copy(alpha = 0.6f),
                    border = BorderStroke(
                        width = if (isCharging) 2.dp else 1.dp,
                        color = if (isCharging) palette.accent else palette.border,
                    ),
                    modifier = Modifier
                        .size(116.dp)
                        .scale(if (isCharging) chargeScale else 1f),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = null,
                            tint = if (isCharging) palette.accent else palette.onSurface,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = if (batteryPct >= 0) "$batteryPct%" else "—",
                            color = palette.onSurface,
                            fontFamily = palette.monoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                        Text(
                            text = if (isCharging) "CHARGING" else "IN-APP AOD",
                            color = palette.muted,
                            fontFamily = palette.monoFont,
                            fontSize = 9.sp,
                            letterSpacing = 1.4.sp,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onUnlock,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color(0xFF0A0F18)),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("pseudo_os_lock_unlock_btn"),
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Return to ${pseudoConfig.activeOs.displayName}")
                    }
                    Text(
                        text = "In-app preview only (does not replace Android's system lock screen).",
                        color = palette.muted.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun PseudoOsPowerSheetOverlay(
    visible: Boolean,
    palette: PseudoOsPalette,
    pseudoConfig: PseudoOsConfig,
    onStatusMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        val context = LocalContext.current
        PseudoOsOverlayBackdrop(
            palette = palette,
            config = pseudoConfig,
            scrimAlpha = 0.78f,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onDismiss)
                    .padding(24.dp)
                    .testTag("pseudo_os_power_sheet_root"),
            ) {
                PseudoOsGlassCard(
                    palette = palette,
                    shape = RoundedCornerShape(30.dp),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = false) {},
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(20.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "${palette.id.displayName} System Menu",
                                color = palette.onSurface,
                                fontFamily = palette.displayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            )
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.onSurface)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            PseudoOsPillChip(
                                label = "Power Dialog",
                                icon = Icons.Rounded.PowerSettingsNew,
                                palette = palette,
                                highlighted = true,
                                onClick = {
                                    onDismiss()
                                    if (!PseudoOsPlatformBridge.performPowerDialog()) {
                                        onStatusMessage("Enable VYOM Accessibility for Power Menu.")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            PseudoOsPillChip(
                                label = "Lock Device",
                                icon = Icons.Rounded.Lock,
                                palette = palette,
                                onClick = {
                                    onDismiss()
                                    if (!PseudoOsPlatformBridge.lockDeviceNow(context)) {
                                        onStatusMessage("Enable VYOM Device Admin to lock screen.")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            PseudoOsPillChip(
                                label = "Screenshot",
                                icon = Icons.Rounded.Screenshot,
                                palette = palette,
                                onClick = {
                                    onDismiss()
                                    if (!PseudoOsPlatformBridge.performTakeScreenshot()) {
                                        onStatusMessage("Enable VYOM Accessibility for screenshots.")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            PseudoOsPillChip(
                                label = "Recents",
                                icon = Icons.Rounded.ViewCarousel,
                                palette = palette,
                                onClick = {
                                    onDismiss()
                                    if (!PseudoOsPlatformBridge.performRecents()) {
                                        onStatusMessage("Enable VYOM Accessibility for Recents.")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PseudoOsDynamicIsland(
    palette: PseudoOsPalette,
    timeText: String,
    unreadCount: Int,
    onTapOrb: () -> Unit,
    onTapShade: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xEC05070B),
        border = BorderStroke(1.dp, if (unreadCount > 0) palette.accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.2f)),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = if (unreadCount > 0) onTapShade else onTapOrb)
            .testTag("pseudo_os_dynamic_island"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = "VYOM", tint = palette.accent, modifier = Modifier.size(16.dp))
            Text(
                text = if (unreadCount > 0) "$unreadCount alerts" else timeText,
                color = Color.White,
                fontFamily = palette.monoFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (unreadCount > 0) palette.accent else palette.primary))
        }
    }
}

@Composable
fun PseudoOsEdgePanelHost(
    palette: PseudoOsPalette,
    apps: List<LauncherAppEntry>,
    iconPackPackage: String,
    monochrome: Boolean,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onOpenVoiceOrb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        // Discrete right-edge handle tab
        Surface(
            shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
            color = palette.accent.copy(alpha = 0.72f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(12.dp)
                .height(86.dp)
                .clickable { expanded = !expanded }
                .testTag("pseudo_os_edge_handle"),
        ) {}

        AnimatedVisibility(
            visible = expanded,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            PseudoOsGlassCard(
                palette = palette,
                shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                modifier = Modifier
                    .width(96.dp)
                    .padding(vertical = 12.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
                ) {
                    IconButton(onClick = { expanded = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Edge Panel", tint = palette.onSurface)
                    }
                    IconButton(onClick = {
                        expanded = false
                        onOpenVoiceOrb()
                    }) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "VYOM AI", tint = palette.accent)
                    }
                    apps.take(4).forEach { app ->
                        PseudoOsAppTile(
                            entry = app,
                            palette = palette,
                            iconPackPackage = iconPackPackage,
                            monochrome = monochrome,
                            showLabel = false,
                            unreadCount = 0,
                            showDots = false,
                            showCounts = false,
                            iconSize = 44.dp,
                            onClick = {
                                expanded = false
                                onLaunchApp(app)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PseudoOsBootSplashOverlay(
    visible: Boolean,
    palette: PseudoOsPalette,
    onFinished: () -> Unit,
) {
    LaunchedEffect(visible) {
        if (visible) {
            delay(1300L)
            onFinished()
        }
    }
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(tween(350))) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onFinished)
                .testTag("pseudo_os_boot_splash"),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = palette.id.shortBadge,
                    color = palette.accent,
                    fontFamily = palette.monoFont,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                )
                Text(
                    text = palette.id.brandLine.uppercase(),
                    color = Color.White.copy(alpha = 0.65f),
                    fontFamily = palette.monoFont,
                    fontSize = 11.sp,
                    letterSpacing = 2.4.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "In-app theme splash preview",
                    color = Color.White.copy(alpha = 0.35f),
                    fontSize = 10.sp,
                )
            }
        }
    }
}
