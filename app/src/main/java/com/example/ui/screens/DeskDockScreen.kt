package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.StatusBadge
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.TargetFps
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BURN_IN_OFFSETS = listOf(
    IntOffset(0, 0),
    IntOffset(4, 3),
    IntOffset(-4, 5),
    IntOffset(3, -4),
    IntOffset(-3, -3),
)

/**
 * Full-screen OLED-friendly Desk Dock / Workspace HUD mode.
 * Keeps the screen awake while open, shifts content slightly every minute to prevent burn-in,
 * and automatically adapts between a landscape split-pane workspace layout and a portrait nightstand layout.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeskDockScreen(
    viewModel: VoiceEngineViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onExit)

    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalOrbPalette.current
    val settings = state.settings

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var battery by remember { mutableStateOf(viewModel.getBatteryReport()) }
    var shiftIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            nowMs = System.currentTimeMillis()
            if (tick % 10 == 0) {
                battery = viewModel.getBatteryReport()
            }
            if (tick % 60 == 0 && tick > 0) {
                shiftIdx = (shiftIdx + 1) % BURN_IN_OFFSETS.size
            }
            tick += 1
            delay(1000L)
        }
    }

    val timeMain = remember(nowMs) { SimpleDateFormat("h:mm", Locale.US).format(Date(nowMs)) }
    val timeSec = remember(nowMs) { SimpleDateFormat("ss", Locale.US).format(Date(nowMs)) }
    val timeAmPm = remember(nowMs) { SimpleDateFormat("a", Locale.US).format(Date(nowMs)) }
    val dateLabel = remember(nowMs) { SimpleDateFormat("EEEE · MMMM d", Locale.US).format(Date(nowMs)) }
    val pixelShift = BURN_IN_OFFSETS[shiftIdx]

    val orbActive = state.isListening ||
        state.status == VoiceEngineStatus.SPEAKING ||
        state.status == VoiceEngineStatus.THINKING

    val contentAlpha = if (settings.deskDockDimEnabled && !orbActive) 0.80f else 1f
    val caption = when {
        state.interim.isNotBlank() -> state.interim
        orbActive && state.assistantReply.isNotBlank() -> state.assistantReply
        else -> null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .testTag("desk_dock_screen"),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .offset { pixelShift }
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .alpha(contentAlpha),
        ) {
            val isWorkspaceLandscape = maxWidth > maxHeight

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top minimal row: Status + Active Mode Pills + Weather + Battery + Exit
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusBadge(status = state.status)

                        val weather = state.weatherSnapshot
                        if (settings.weatherEnabled && weather != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.container.copy(alpha = 0.55f))
                                    .border(1.dp, palette.borderSoft, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("desk_dock_weather_pill"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "${weather.temperatureC}°C",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        letterSpacing = 0.8.sp,
                                    ),
                                    color = palette.accent,
                                )
                            }
                        }

                        val (pct, charging) = battery
                        if (pct >= 0) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.04f))
                                    .border(
                                        width = 1.dp,
                                        color = if (charging) palette.borderMed else BorderSubtle,
                                        shape = RoundedCornerShape(6.dp),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("desk_dock_battery_pill"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                    contentDescription = null,
                                    tint = if (charging) palette.accent else TextMuted,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (charging) "$pct% · ${stringResource(R.string.desk_dock_charging)}" else "$pct%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        letterSpacing = 0.8.sp,
                                    ),
                                    color = if (charging) palette.accent else TextMuted,
                                )
                            }
                        }

                        if (state.isEffectivelyOffline) {
                            DockModePill(text = stringResource(R.string.pill_offline), tag = "desk_dock_offline_pill")
                        }
                        if (settings.busyModeEnabled) {
                            DockModePill(text = stringResource(R.string.pill_busy), tag = "desk_dock_busy_pill")
                        }
                        if (state.handoffState.running) {
                            DockModePill(text = stringResource(R.string.pill_desktop), tag = "desk_dock_desktop_pill")
                        }
                    }

                    IconButton(
                        onClick = onExit,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, BorderSubtle, CircleShape)
                            .testTag("desk_dock_exit_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_desk_dock_exit),
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Adaptive centerpiece: Landscape Split Workspace vs Portrait Stacked Nightstand
                if (isWorkspaceLandscape) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 16.dp),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.desk_dock_workspace_label),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.0.sp),
                                color = palette.primary.copy(alpha = 0.72f),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            DockClockReadout(
                                timeMain = timeMain,
                                timeAmPm = timeAmPm,
                                timeSec = timeSec,
                                fontSizeSp = 84f,
                            )
                            Text(
                                text = dateLabel.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    letterSpacing = 2.4.sp,
                                    fontSize = 12.sp,
                                ),
                                color = palette.primary.copy(alpha = 0.78f),
                            )
                            if (settings.busyModeEnabled && settings.busyContext.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "${stringResource(R.string.pill_busy)} · ${settings.busyContext}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.accent.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            DockOrbButton(
                                orbActive = orbActive,
                                viewModel = viewModel,
                                targetFps = settings.targetFps,
                                orbSizeDp = 220,
                            )
                            if (!caption.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = caption,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.accent.copy(alpha = 0.88f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        DockClockReadout(
                            timeMain = timeMain,
                            timeAmPm = timeAmPm,
                            timeSec = timeSec,
                            fontSizeSp = 76f,
                        )
                        Text(
                            text = dateLabel.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(
                                letterSpacing = 2.4.sp,
                                fontSize = 12.sp,
                            ),
                            color = palette.primary.copy(alpha = 0.78f),
                        )
                        if (settings.busyModeEnabled && settings.busyContext.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "${stringResource(R.string.pill_busy)} · ${settings.busyContext}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = palette.accent.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        DockOrbButton(
                            orbActive = orbActive,
                            viewModel = viewModel,
                            targetFps = settings.targetFps,
                            orbSizeDp = 210,
                        )

                        if (!caption.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = caption,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.accent.copy(alpha = 0.88f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            )
                        }
                    }
                }

                // Quiet bottom hint
                Text(
                    text = stringResource(R.string.desk_dock_hint),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                    color = TextDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }

        if (settings.deskDockDimEnabled && !orbActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.24f)),
            )
        }
    }
}

@Composable
private fun DockClockReadout(
    timeMain: String,
    timeAmPm: String,
    timeSec: String,
    fontSizeSp: Float,
) {
    val palette = LocalOrbPalette.current
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = timeMain,
            fontFamily = HeadingFontFamily,
            fontWeight = FontWeight.Light,
            fontSize = fontSizeSp.sp,
            letterSpacing = (-1.5).sp,
            color = palette.coreWhite.copy(alpha = 0.92f),
            modifier = Modifier.testTag("desk_dock_clock_text"),
        )
        Column(
            modifier = Modifier.padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = timeAmPm,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = palette.accent.copy(alpha = 0.85f),
            )
            Text(
                text = ":$timeSec",
                fontFamily = MonoFontFamily,
                fontSize = 14.sp,
                color = TextDim,
            )
        }
    }
}

@Composable
private fun DockOrbButton(
    orbActive: Boolean,
    viewModel: VoiceEngineViewModel,
    targetFps: TargetFps,
    orbSizeDp: Int,
) {
    Box(
        modifier = Modifier
            .size(orbSizeDp.dp)
            .clickable {
                if (orbActive) viewModel.interruptToListen()
                else viewModel.onWakeWordTriggered()
            }
            .testTag("desk_dock_orb_button"),
        contentAlignment = Alignment.Center,
    ) {
        VoiceOrb(
            isListening = orbActive,
            audioLevelProvider = { viewModel.liveAudioLevel.value },
            targetFps = if (orbActive) targetFps else TargetFps.FPS_30,
            highDetail = false,
            calmMode = !orbActive,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun DockModePill(text: String, tag: String) {
    val palette = LocalOrbPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.container.copy(alpha = 0.65f))
            .border(1.dp, palette.borderSoft, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag(tag),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                letterSpacing = 1.0.sp,
            ),
            color = palette.accent,
        )
    }
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
