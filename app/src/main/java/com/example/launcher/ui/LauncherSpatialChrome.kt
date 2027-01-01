package com.example.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.launcher.AppIntentSatelliteEngine
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherClockStyle
import com.example.launcher.LauncherRepository
import com.example.launcher.UsageBucket
import com.example.system.CapturedNotification
import com.example.system.HudVisualPulse
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.TargetFps
import com.example.wallpaper.OrbAnimState
import com.example.wallpaper.OrbGyroPhysics
import com.example.wallpaper.VyomOrbLiveBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lifecycle-aware gyroscope/tilt tracker returning smoothed (pitch, roll) in [-1f..1f].
 * Stops all sensor hardware callbacks automatically whenever the launcher leaves the foreground.
 */
@Composable
fun rememberLauncherGyroTilt(
    enabled: Boolean,
    strength: Float,
): State<Pair<Float, Float>> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tiltState = remember { mutableStateOf(0f to 0f) }

    DisposableEffect(context, lifecycleOwner, enabled, strength) {
        if (!enabled || strength <= 0.05f) {
            tiltState.value = 0f to 0f
            return@DisposableEffect onDispose {}
        }

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val rotSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || rotSensor == null) {
            return@DisposableEffect onDispose {}
        }

        var baselinePitch: Float? = null
        var baselineRoll: Float? = null
        var smoothPitch = 0f
        var smoothRoll = 0f
        val rotMatrix = FloatArray(9)
        val orient = FloatArray(3)
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (rawPitch, rawRoll) = if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    val ax = (event.values.getOrNull(0) ?: 0f) / 9.81f
                    val ay = (event.values.getOrNull(1) ?: 0f) / 9.81f
                    ay.coerceIn(-1f, 1f) * 0.7f to ax.coerceIn(-1f, 1f) * 0.7f
                } else {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    SensorManager.getOrientation(rotMatrix, orient)
                    orient[1] to orient[2]
                }

                if (baselinePitch == null || baselineRoll == null) {
                    baselinePitch = rawPitch
                    baselineRoll = rawRoll
                }
                val dPitch = rawPitch - (baselinePitch ?: rawPitch)
                val dRoll = rawRoll - (baselineRoll ?: rawRoll)
                // Slowly recenter baseline so holding phone at a new angle never pins at edge.
                baselinePitch = (baselinePitch ?: rawPitch) + dPitch * 0.012f
                baselineRoll = (baselineRoll ?: rawRoll) + dRoll * 0.012f

                val surfaceRot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                val (remappedPitch, remappedRoll) = OrbGyroPhysics.remapForDisplayRotation(dPitch, dRoll, surfaceRot)
                val clampedPitch = OrbGyroPhysics.applyDeadZoneAndClamp(remappedPitch * strength) / OrbGyroPhysics.DEFAULT_MAX_TILT_RAD
                val clampedRoll = OrbGyroPhysics.applyDeadZoneAndClamp(remappedRoll * strength) / OrbGyroPhysics.DEFAULT_MAX_TILT_RAD

                smoothPitch += (clampedPitch - smoothPitch) * 0.14f
                smoothRoll += (clampedRoll - smoothRoll) * 0.14f
                tiltState.value = smoothPitch.coerceIn(-1f, 1f) to smoothRoll.coerceIn(-1f, 1f)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            if (!registered) {
                registered = sensorManager.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }

        fun unregister() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    return tiltState
}

/**
 * Blends hardware gyroscope tilt with a gentle continuous 3D figure-8 spatial sway
 * so 3D parallax remains visibly alive even when the phone rests flat on a desk.
 */
@Composable
fun rememberSpatialMotionTilt(
    gyroTilt: Pair<Float, Float>,
    strength: Float = 1.0f,
): State<Pair<Float, Float>> {
    val lifecycleOwner = LocalLifecycleOwner.current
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

    val combinedState = remember { mutableStateOf(gyroTilt) }
    val latestGyro = androidx.compose.runtime.rememberUpdatedState(gyroTilt)
    val latestStrength = androidx.compose.runtime.rememberUpdatedState(strength)

    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var phase = 0f
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                    phase = (phase + dt * 0.85f) % (2f * PI.toFloat())
                }
                lastNanos = now
                val s = latestStrength.value.coerceIn(0f, 1.8f)
                val ambientPitch = sin(phase) * 0.16f * s
                val ambientRoll = cos(phase * 0.7f) * 0.18f * s
                val g = latestGyro.value
                combinedState.value =
                    (g.first + ambientPitch).coerceIn(-1.2f, 1.2f) to
                        (g.second + ambientRoll).coerceIn(-1.2f, 1.2f)
            }
        }
    }
    return combinedState
}

/**
 * Applies true 3D perspective rotation & depth-layer parallax translation to any Composable.
 * Positive [depthLayer] floats closer to the viewer; negative [depthLayer] recedes deeper.
 */
fun Modifier.spatial3DDepth(
    tilt: Pair<Float, Float>,
    depthLayer: Float = 1f,
    maxTiltDeg: Float = 9f,
    parallaxDp: Float = 10f,
    baseRotationX: Float = 0f,
    baseRotationY: Float = 0f,
): Modifier = composed {
    val density = LocalDensity.current.density
    val pxPerDp = density
    this.graphicsLayer {
        cameraDistance = 15f * density
        rotationX = (baseRotationX - tilt.first * maxTiltDeg * depthLayer).coerceIn(-28f, 28f)
        rotationY = (baseRotationY + tilt.second * maxTiltDeg * depthLayer).coerceIn(-28f, 28f)
        translationX = tilt.second * parallaxDp * pxPerDp * depthLayer
        translationY = tilt.first * parallaxDp * 0.75f * pxPerDp * depthLayer
    }
}

/**
 * Layered specular glass surface with dynamic tilt-reactive highlight rim tuned to LocalOrbPalette.
 */
@Composable
fun SpecularGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    glassOpacity: Float = 0.68f,
    highlighted: Boolean = false,
    tilt: Pair<Float, Float> = 0f to 0f,
    content: @Composable () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val alpha = glassOpacity.coerceIn(0.28f, 0.94f)
    val rimBrush = remember(palette, highlighted, tilt.first, tilt.second) {
        val sx = 0.5f + tilt.second * 0.4f
        val sy = 0.5f + tilt.first * 0.4f
        Brush.linearGradient(
            colors = listOf(
                palette.accent.copy(alpha = if (highlighted) 0.80f else 0.42f),
                BorderSubtle,
                palette.primary.copy(alpha = if (highlighted) 0.52f else 0.24f),
            ),
            start = Offset(0f, 0f),
            end = Offset(320f * sx.coerceIn(0.2f, 1.8f), 220f * sy.coerceIn(0.2f, 1.8f)),
        )
    }
    Surface(
        shape = shape,
        color = CardDark.copy(alpha = alpha),
        border = BorderStroke(if (highlighted) 1.4.dp else 1.dp, rimBrush),
        shadowElevation = if (highlighted) 14.dp else 4.dp,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier.background(
                Brush.verticalGradient(
                    listOf(
                        palette.primary.copy(alpha = if (highlighted) 0.15f else 0.07f),
                        Color.Transparent,
                        VoidBlack.copy(alpha = 0.24f),
                    ),
                ),
            ),
        ) {
            content()
        }
    }
}

/**
 * Real VYOM 3D VoiceOrb embedded as the spatial centerpiece of the launcher.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherHero3DOrb(
    orbSize: Dp,
    tilt: Pair<Float, Float>,
    focusGuardActive: Boolean,
    statusBadge: String? = null,
    onOrbBoundsChanged: (Offset) -> Unit = {},
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current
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

    val snapshot = remember(focusGuardActive, isResumed) { VyomOrbLiveBridge.currentSnapshot(context) }
    val isLiveVoice = snapshot.state == OrbAnimState.LISTENING || snapshot.state == OrbAnimState.SPEAKING

    val sweepAngleState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed, focusGuardActive) {
        if (!isResumed) return@LaunchedEffect
        val durationSec = if (focusGuardActive) 22f else 14f
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    sweepAngleState.floatValue = (sweepAngleState.floatValue + (360f / durationSec) * dtSec) % 360f
                }
                lastNanos = now
            }
        }
    }

    val (pitch, roll) = tilt
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                onOrbBoundsChanged(bounds.center)
            }
            .graphicsLayer {
                cameraDistance = 14f * density
                rotationX = (-pitch * 15f).coerceIn(-16f, 16f)
                rotationY = (roll * 15f).coerceIn(-16f, 16f)
                translationX = roll * 16f
                translationY = pitch * 12f
            }
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("launcher_voice_orb_button"),
    ) {
        // Outer precision HUD compass bezel
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sweepAngle = sweepAngleState.floatValue
            val r = size.minDimension * 0.48f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = palette.primary.copy(alpha = 0.18f),
                radius = r,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawArc(
                color = palette.accent.copy(alpha = 0.65f),
                startAngle = sweepAngle,
                sweepAngle = 64f,
                useCenter = false,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = palette.primary.copy(alpha = 0.45f),
                startAngle = sweepAngle + 180f,
                sweepAngle = 42f,
                useCenter = false,
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
            )
            for (i in 0 until 24) {
                val deg = i * 15f
                val rad = deg * (PI.toFloat() / 180f)
                val inner = r * if (i % 6 == 0) 0.90f else 0.94f
                val outer = r * 0.99f
                drawLine(
                    color = palette.accent.copy(alpha = if (i % 6 == 0) 0.55f else 0.22f),
                    start = Offset(center.x + cos(rad) * inner, center.y + sin(rad) * inner),
                    end = Offset(center.x + cos(rad) * outer, center.y + sin(rad) * outer),
                    strokeWidth = if (i % 6 == 0) 1.5.dp.toPx() else 0.8.dp.toPx(),
                )
            }
        }

        VoiceOrb(
            isListening = isLiveVoice,
            audioLevelProvider = { VyomOrbLiveBridge.currentSnapshot(context).audioLevel },
            targetFps = TargetFps.FPS_60,
            highDetail = true,
            calmMode = !isLiveVoice && !focusGuardActive,
            visualPulse = if (focusGuardActive) HudVisualPulse.LISTENING_BREATH else HudVisualPulse.NONE,
            modifier = Modifier.size(orbSize * 0.88f),
        )

        val pillLabel = statusBadge ?: if (focusGuardActive) "SHIELD ON" else "ASK VYOM"
        Surface(
            shape = CircleShape,
            color = VoidBlack.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp),
        ) {
            Text(
                text = pillLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = palette.accent,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
fun HolographicClockDisplay(
    timeText: String,
    dateText: String,
    clockStyle: LauncherClockStyle,
    batteryPct: Int,
    focusActive: Boolean,
    focusRemainingText: String,
    tilt: Pair<Float, Float> = 0f to 0f,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current.density
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.graphicsLayer {
            cameraDistance = 16f * density
            rotationX = (-tilt.first * 7f).coerceIn(-10f, 10f)
            rotationY = (tilt.second * 8f).coerceIn(-10f, 10f)
            translationX = tilt.second * 10f
            translationY = tilt.first * 6f
        },
    ) {
        when (clockStyle) {
            LauncherClockStyle.HOLOGRAPHIC_CURVE -> {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = HeadingFontFamily,
                            fontSize = 54.sp,
                            lineHeight = 56.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.2).sp,
                        ),
                        color = palette.primary.copy(alpha = 0.34f),
                        modifier = Modifier.graphicsLayer {
                            translationX = 4.5f - tilt.second * 12f
                            translationY = 4.5f - tilt.first * 9f
                        },
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = HeadingFontFamily,
                            fontSize = 54.sp,
                            lineHeight = 56.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.2).sp,
                        ),
                        color = Color.White,
                    )
                }
                Canvas(
                    modifier = Modifier
                        .width(196.dp)
                        .height(10.dp),
                ) {
                    drawArc(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, palette.accent.copy(alpha = 0.78f), Color.Transparent),
                        ),
                        startAngle = 195f,
                        sweepAngle = 150f,
                        useCenter = false,
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            LauncherClockStyle.TELEMETRY_MONO -> {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = MonoFontFamily,
                        fontSize = 48.sp,
                        lineHeight = 52.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                    ),
                    color = Color.White,
                )
            }

            LauncherClockStyle.ARCHITECTURAL_SANS -> {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = HeadingFontFamily,
                        fontSize = 64.sp,
                        lineHeight = 66.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-2.2).sp,
                    ),
                    color = Color.White.copy(alpha = 0.96f),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = dateText.uppercase(Locale.US),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily,
                    letterSpacing = 1.6.sp,
                    fontSize = 11.sp,
                ),
                color = palette.accent,
            )
            if (batteryPct >= 0) {
                Text(
                    text = "• $batteryPct%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.8.sp,
                        fontSize = 10.sp,
                    ),
                    color = TextMuted,
                )
            }
            if (focusActive && focusRemainingText.isNotBlank()) {
                Text(
                    text = "• FOCUS $focusRemainingText",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.8.sp,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = palette.primary,
                )
            }
        }
    }
}

/**
 * Floating frosted-glass app capsule / angled blade with screen-bounds reporting for
 * Quantum Portal launch animation and long-press Gravity Intent Snap.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpatialAppCapsule(
    entry: LauncherAppEntry,
    iconPackPackage: String,
    unreadCount: Int,
    showNotificationDot: Boolean,
    showUnreadCount: Boolean,
    shieldedByFocus: Boolean,
    isAppLocked: Boolean,
    glassOpacity: Float,
    showLabel: Boolean = true,
    compactPill: Boolean = false,
    angledTiltDeg: Float = 0f,
    baseRotationY: Float = 0f,
    tilt: Pair<Float, Float> = 0f to 0f,
    onLaunchWithBounds: (LauncherAppEntry, Rect, Offset) -> Unit,
    onGravitySnap: (LauncherAppEntry, Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current.density
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "capsule_press",
    )
    val pressTiltX by animateFloatAsState(
        targetValue = if (pressed) -9f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "capsule_press_tilt",
    )

    var bitmap by remember(entry.packageName, entry.activityClassName, iconPackPackage) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(entry.packageName, entry.activityClassName, iconPackPackage) {
        bitmap = withContext(Dispatchers.IO) {
            LauncherRepository.loadAppIconBitmap(context, entry, iconPackPackage)
        }
    }

    var latestRect by remember { mutableStateOf(Rect()) }
    var latestCenter by remember { mutableStateOf(Offset.Zero) }

    val capsuleShape = RoundedCornerShape(if (compactPill) 99.dp else 20.dp)

    SpecularGlassSurface(
        shape = capsuleShape,
        glassOpacity = glassOpacity,
        highlighted = unreadCount > 0 && showNotificationDot && !shieldedByFocus,
        tilt = tilt,
        modifier = modifier
            .heightIn(min = 48.dp)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                latestRect = Rect(
                    b.left.roundToInt(),
                    b.top.roundToInt(),
                    b.right.roundToInt(),
                    b.bottom.roundToInt(),
                )
                latestCenter = b.center
            }
            .graphicsLayer {
                cameraDistance = 14f * density
                scaleX = scale
                scaleY = scale
                rotationZ = angledTiltDeg
                rotationX = (pressTiltX - tilt.first * 5f).coerceIn(-20f, 20f)
                rotationY = (baseRotationY + tilt.second * 6f).coerceIn(-24f, 24f)
            }
            .alpha(if (shieldedByFocus) 0.44f else 1f)
            .clip(capsuleShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = palette.accent),
                onClick = { onLaunchWithBounds(entry, latestRect, latestCenter) },
                onLongClick = { onGravitySnap(entry, latestCenter) },
            )
            .testTag("launcher_app_${entry.packageName}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactPill) 8.dp else 10.dp),
            modifier = Modifier.padding(
                horizontal = if (compactPill) 10.dp else 12.dp,
                vertical = if (compactPill) 7.dp else 9.dp,
            ),
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                val bmp = bitmap
                val iconSz = if (compactPill) 30.dp else 36.dp
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.displayLabel,
                        modifier = Modifier
                            .size(iconSz)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MutedDark,
                        modifier = Modifier.size(iconSz),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = entry.displayLabel.take(1).uppercase(),
                                style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp),
                                color = palette.accent,
                            )
                        }
                    }
                }

                if (isAppLocked) {
                    Surface(
                        shape = CircleShape,
                        color = VoidBlack.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.7f)),
                        modifier = Modifier.size(14.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = palette.accent, modifier = Modifier.size(9.dp))
                        }
                    }
                }
            }

            if (showLabel) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = entry.displayLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = BodyFontFamily,
                            fontSize = if (compactPill) 12.sp else 13.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.1.sp,
                        ),
                        color = TextBody,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (shieldedByFocus) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = "Study Guard active",
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp),
                )
            } else if (showNotificationDot && unreadCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = palette.primary,
                ) {
                    if (showUnreadCount) {
                        Text(
                            text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.sp,
                            ),
                            color = VoidBlack,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    } else {
                        Box(modifier = Modifier.size(8.dp))
                    }
                }
            }
        }
    }
}

/**
 * Signature Never-Done-Before Feature:
 * Gravity Intent Snap & App Aura — renders an animated Gravity Tether energy beam connecting the held
 * app to the Hero 3D Orb and surfaces live unread notification snippets + instant Orbit actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GravityIntentAuraOverlay(
    targetApp: LauncherAppEntry?,
    anchorCenter: Offset,
    orbCenter: Offset,
    iconPackPackage: String,
    alerts: List<CapturedNotification>,
    unreadCount: Int,
    isAppLocked: Boolean,
    shieldedByFocus: Boolean,
    intentSatellitesEnabled: Boolean = true,
    onOpen: (LauncherAppEntry) -> Unit,
    onToggleAppLock: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onToggleDock: (String) -> Unit,
    onHideInVault: (String) -> Unit,
    onShareApp: (LauncherAppEntry) -> Unit = {},
    onOpenOnPc: (LauncherAppEntry) -> Unit = {},
    onCustomize: (LauncherAppEntry) -> Unit,
    onAppInfo: (LauncherAppEntry) -> Unit = {},
    onUninstall: (LauncherAppEntry) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val context = LocalContext.current

    AnimatedVisibility(
        visible = targetApp != null,
        enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
        exit = fadeOut(tween(140)),
    ) {
        val app = targetApp ?: return@AnimatedVisibility
        val pulsePhase by rememberInfiniteTransition(label = "tether_beam").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "photon_travel",
        )
        var bitmap by remember(app.packageName, iconPackPackage) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(app.packageName, iconPackPackage) {
            bitmap = withContext(Dispatchers.IO) {
                LauncherRepository.loadAppIconBitmap(context, app, iconPackPackage)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack.copy(alpha = 0.72f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .testTag("gravity_intent_aura_overlay"),
        ) {
            // 1. Live Gravity Tether Energy Beam Canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                val start = if (anchorCenter != Offset.Zero) anchorCenter else Offset(size.width * 0.5f, size.height * 0.65f)
                val end = if (orbCenter != Offset.Zero) orbCenter else Offset(size.width * 0.5f, size.height * 0.30f)
                val ctrl = Offset(
                    x = (start.x + end.x) * 0.5f + (start.y - end.y) * 0.14f,
                    y = (start.y + end.y) * 0.5f - 48f,
                )
                val beamPath = Path().apply {
                    moveTo(start.x, start.y)
                    quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
                }

                // Soft outer aura
                drawPath(
                    path = beamPath,
                    brush = Brush.linearGradient(
                        listOf(palette.primary.copy(alpha = 0.34f), palette.accent.copy(alpha = 0.55f)),
                        start = start,
                        end = end,
                    ),
                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round),
                    blendMode = BlendMode.Plus,
                )
                // Crisp inner dashed core
                drawPath(
                    path = beamPath,
                    color = palette.coreHot.copy(alpha = 0.90f),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), phase = -pulsePhase * 64f),
                    ),
                )
                // Anchor + Orb nodes
                drawCircle(color = palette.accent.copy(alpha = 0.45f), radius = 16.dp.toPx(), center = start)
                drawCircle(color = palette.coreWhite, radius = 5.dp.toPx(), center = start)
                drawCircle(color = palette.primary.copy(alpha = 0.40f), radius = 22.dp.toPx(), center = end)
            }

            // 2. Inline App Aura Floating HUD Card
            SpecularGlassSurface(
                shape = RoundedCornerShape(26.dp),
                glassOpacity = 0.90f,
                highlighted = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(18.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val bmp = bitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = app.displayLabel,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(13.dp)),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.displayLabel,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = HeadingFontFamily,
                                    fontSize = 19.sp,
                                    letterSpacing = 0.sp,
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = app.category.label.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        letterSpacing = 1.sp,
                                    ),
                                    color = palette.accent,
                                )
                                if (isAppLocked) {
                                    Text("• LOCKED", style = MaterialTheme.typography.labelSmall, color = palette.primary)
                                }
                                if (shieldedByFocus) {
                                    Text("• FOCUS SHIELDED", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                                }
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Aura", tint = TextMuted)
                        }
                    }

                    HorizontalDivider(color = BorderSubtle.copy(alpha = 0.55f))

                    // Live App Aura Notification Feed
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = if (alerts.isNotEmpty()) {
                                    "LIVE AURA · ${alerts.size} PREVIEW${if (alerts.size == 1) "" else "S"}"
                                } else if (unreadCount > 0) {
                                    "LIVE AURA · $unreadCount UNREAD"
                                } else {
                                    "APP AURA · ZERO UNREAD ALERTS"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    letterSpacing = 1.1.sp,
                                ),
                                color = palette.accent,
                            )
                        }

                        if (alerts.isEmpty()) {
                            Text(
                                text = "Tethered to VYOM Orb. Tap an orbit action below or open directly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        } else {
                            alerts.forEach { n ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MutedDark.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(
                                            text = n.title,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (n.body.isNotBlank()) {
                                            Text(
                                                text = n.body,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextBody,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2nd-Ring App Intent Satellites
                    val satellites = remember(app.packageName, intentSatellitesEnabled) {
                        if (intentSatellitesEnabled) AppIntentSatelliteEngine.resolveSatellites(app) else emptyList()
                    }
                    if (satellites.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "INTENT SATELLITES",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 1.1.sp),
                                color = palette.accent,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                satellites.forEach { sat ->
                                    Surface(
                                        shape = CircleShape,
                                        color = palette.primary.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                onDismiss()
                                                UsageBucket.current().launchSatellite(context, app, sat)
                                            }
                                            .testTag("aura_satellite_${sat.id}"),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        ) {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                                            Text(sat.label, style = MaterialTheme.typography.labelMedium, color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Instant Orbit Action Pills (all >= 48dp touch target)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                onDismiss()
                                onOpen(app)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("aura_open_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open", letterSpacing = 0.3.sp)
                        }
                        OutlinedButton(
                            onClick = { onToggleAppLock(app.packageName) },
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("aura_lock_btn"),
                        ) {
                            Icon(
                                if (isAppLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAppLocked) "Unlock" else "App Lock", color = palette.accent, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = { onTogglePin(app.packageName) },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = TextBody, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (app.isPinned) "Unpin" else "Pin", color = TextBody, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = { onToggleDock(app.packageName) },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.ViewAgenda, contentDescription = null, tint = TextBody, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (app.isDock) "Undock" else "Dock", color = TextBody, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onShareApp(app)
                            },
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("aura_share_btn"),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share", color = palette.accent, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenOnPc(app)
                            },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("aura_pc_btn"),
                        ) {
                            Icon(Icons.Rounded.Computer, contentDescription = null, tint = TextBody, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("On PC", color = TextBody, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onHideInVault(app.packageName)
                            },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = TextBody, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Private Space", color = TextBody, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onCustomize(app)
                            },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit", color = TextMuted, letterSpacing = 0.2.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onAppInfo(app)
                            },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("aura_app_info_btn"),
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.launcher_action_app_info), color = TextMuted, letterSpacing = 0.2.sp)
                        }
                        if (app.canUninstall(context.packageName)) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onUninstall(app)
                                },
                                border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("aura_uninstall_btn"),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = DestructiveRed, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.launcher_action_uninstall), color = DestructiveRed, letterSpacing = 0.2.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Radial Quantum Portal & 3D Hyper-Drive Warp flash triggered when launching an app.
 */
@Composable
fun QuantumPortalLaunchOverlay(
    portalOrigin: Offset?,
    enabled: Boolean,
    warpEnabled: Boolean = true,
    onFinished: () -> Unit,
) {
    if (!enabled || portalOrigin == null) return
    val palette = LocalOrbPalette.current
    val progress = remember(portalOrigin) { Animatable(0f) }

    LaunchedEffect(portalOrigin) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(durationMillis = if (warpEnabled) 260 else 210, easing = FastOutSlowInEasing))
        onFinished()
    }

    val p = progress.value
    Canvas(modifier = Modifier.fillMaxSize()) {
        val maxR = size.maxDimension * 0.80f
        val curR = 24f + maxR * p
        val alpha = (1f - p).coerceIn(0f, 1f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(
                    palette.coreHot.copy(alpha = alpha * 0.48f),
                    palette.primary.copy(alpha = alpha * 0.26f),
                    Color.Transparent,
                ),
                center = portalOrigin,
                radius = curR,
            ),
            radius = curR,
            center = portalOrigin,
        )
        drawCircle(
            color = palette.accent.copy(alpha = alpha * 0.85f),
            radius = curR * 0.65f,
            center = portalOrigin,
            style = Stroke(width = (3.2f * (1f - p * 0.5f)).dp.toPx()),
        )
        if (warpEnabled) {
            drawCircle(
                color = palette.primary.copy(alpha = alpha * 0.62f),
                radius = curR * 0.38f,
                center = portalOrigin,
                style = Stroke(width = 2.dp.toPx()),
            )
            val streakCount = 18
            for (i in 0 until streakCount) {
                val angle = (i.toFloat() / streakCount) * 2f * PI.toFloat() + p * 0.35f
                val rInner = curR * (0.24f + 0.12f * (i % 3))
                val rOuter = curR * (0.72f + 0.26f * ((i + 1) % 2))
                drawLine(
                    color = (if (i % 2 == 0) palette.accent else palette.coreHot).copy(alpha = alpha * 0.72f),
                    start = Offset(portalOrigin.x + cos(angle) * rInner, portalOrigin.y + sin(angle) * rInner),
                    end = Offset(portalOrigin.x + cos(angle) * rOuter, portalOrigin.y + sin(angle) * rOuter),
                    strokeWidth = (1.8f + (i % 2) * 0.8f).dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
