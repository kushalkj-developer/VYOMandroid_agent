package com.example.launcher.ui

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberCoroutineScope
import com.example.R
import com.example.launcher.AppIntentSatellite
import com.example.launcher.AppIntentSatelliteEngine
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherRepository
import com.example.launcher.LauncherUiState
import com.example.launcher.MAX_ORBIT_APPS
import com.example.launcher.OrbitExtraLoopsStyle
import com.example.launcher.OrbitGeometryEngine
import com.example.launcher.OrbitLoopShape
import com.example.launcher.OrbitMetrics
import com.example.launcher.OrbitPhysicsMode
import com.example.launcher.OrbitPoint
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ORBIT_ROTATION_SECONDS = 60f

private data class OrbitShockwave(
    val x: Float,
    val y: Float,
    val ageSec: Float,
    val maxRadius: Float,
)

@Composable
fun OrbitalAppLoopStage(
    apps: List<LauncherAppEntry>,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    callbacks: LauncherHomeCallbacks,
    onOpenOrbitPicker: () -> Unit,
    onOrbitFullNotice: () -> Unit,
    onRemoveFromOrbit: (String) -> Unit,
    onReorderOrbit: (fromIndex: Int, toIndex: Int) -> Unit,
    onCyclePhysicsMode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val displayedApps = remember(apps) { apps.take(MAX_ORBIT_APPS) }
    val count = displayedApps.size

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var tooltipAppPkg by remember { mutableStateOf<String?>(null) }
    var draggingPkg by remember { mutableStateOf<String?>(null) }
    var dragFingerOffset by remember { mutableStateOf(Offset.Zero) }
    var lastReorderTargetSlot by remember { mutableIntStateOf(-1) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isResumed = false
                    draggingPkg = null
                    tooltipAppPkg = null
                    lastReorderTargetSlot = -1
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Stateful smooth 60-second clockwise phase + interactive Watch-Dial inertial velocity.
    // Read ONLY inside layout/draw/pointer lambdas — never in composition.
    val rotationPhaseState = remember { mutableFloatStateOf(0f) }
    val dialVelocityState = remember { mutableFloatStateOf(0f) }
    val pulsePhaseState = remember { mutableFloatStateOf(0f) }
    val autoWaveTimerState = remember { mutableFloatStateOf(0f) }
    val shockwaves = remember { androidx.compose.runtime.mutableStateListOf<OrbitShockwave>() }
    val shockwaveTick = remember { mutableFloatStateOf(0f) }
    var lastApexSlot by remember { mutableIntStateOf(-1) }

    LaunchedEffect(cfg.orbitRotationPaused, isResumed, cfg.orbitPhysicsMode, count) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { nowNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    val baseRate = if (cfg.orbitRotationPaused) 0f else (1f / ORBIT_ROTATION_SECONDS)
                    val vel = dialVelocityState.floatValue
                    if (abs(vel) > 0.0005f) {
                        rotationPhaseState.floatValue =
                            ((rotationPhaseState.floatValue + (baseRate + vel) * dtSec) % 1f + 1f) % 1f
                        dialVelocityState.floatValue = vel * kotlin.math.exp(-dtSec * 2.8f)
                        if (count > 1) {
                            val apexSlot = (((1f - rotationPhaseState.floatValue) * count).roundToInt() % count + count) % count
                            if (apexSlot != lastApexSlot) {
                                lastApexSlot = apexSlot
                                if (abs(vel) > 0.05f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    } else {
                        dialVelocityState.floatValue = 0f
                        if (!cfg.orbitRotationPaused) {
                            rotationPhaseState.floatValue = (rotationPhaseState.floatValue + baseRate * dtSec) % 1f
                        }
                    }

                    pulsePhaseState.floatValue = (pulsePhaseState.floatValue + dtSec / 4.2f) % 1f

                    if (cfg.orbitPhysicsMode == OrbitPhysicsMode.REACTIVE_PULSE) {
                        autoWaveTimerState.floatValue += dtSec
                        if (autoWaveTimerState.floatValue >= 2.1f) {
                            autoWaveTimerState.floatValue = 0f
                            shockwaves.add(OrbitShockwave(x = -1f, y = -1f, ageSec = 0f, maxRadius = 0f))
                            if (shockwaves.size > 10) shockwaves.removeAt(0)
                        }
                    }
                    if (shockwaves.isNotEmpty()) {
                        var idx = shockwaves.lastIndex
                        while (idx >= 0) {
                            val cur = shockwaves[idx]
                            val nextAge = cur.ageSec + dtSec
                            if (nextAge >= 0.95f) {
                                shockwaves.removeAt(idx)
                            } else {
                                shockwaves[idx] = cur.copy(ageSec = nextAge)
                            }
                            idx--
                        }
                        shockwaveTick.floatValue = (shockwaveTick.floatValue + dtSec) % 10f
                    }
                }
                lastNanos = nowNanos
            }
        }
    }

    LaunchedEffect(displayedApps) {
        val activeSet = displayedApps.map { it.packageName }.toSet()
        if (tooltipAppPkg != null && tooltipAppPkg !in activeSet) {
            tooltipAppPkg = null
        }
        if (draggingPkg != null && draggingPkg !in activeSet) {
            draggingPkg = null
            lastReorderTargetSlot = -1
        }
    }

    var stageOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    val latestTilt = rememberUpdatedState(tilt)
    val latestPhysicsMode = rememberUpdatedState(cfg.orbitPhysicsMode)
    val latestShockwavesEnabled = rememberUpdatedState(cfg.touchShockwavesEnabled)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                stageOriginInRoot = coords.positionInRoot()
            }
            .testTag("orbital_app_loop_stage"),
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val orbSizeDp = (minOf(maxWidth, maxHeight) * 0.34f).coerceIn(112.dp, 168.dp)
        val orbDiameterPx = with(density) { orbSizeDp.toPx() }
        val baseIconPx = with(density) { (46f * cfg.iconScale).dp.toPx() }
        val safeMarginPx = with(density) { 10.dp.toPx() }

        val targetMetrics = remember(
            widthPx,
            heightPx,
            orbDiameterPx,
            baseIconPx,
            safeMarginPx,
            count,
            cfg.orbitLoopShape,
        ) {
            OrbitGeometryEngine.computeMetrics(
                canvasWidth = widthPx,
                canvasHeight = heightPx,
                orbDiameterPx = orbDiameterPx,
                baseIconSizePx = baseIconPx,
                marginPx = safeMarginPx,
                appCount = count.coerceAtLeast(1),
                shape = cfg.orbitLoopShape,
            )
        }

        // Smoothly animate radius changes when apps are added/removed or shape changes
        val animRx by animateFloatAsState(
            targetValue = targetMetrics.radiusX,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 260f),
            label = "orbit_rx",
        )
        val animRy by animateFloatAsState(
            targetValue = targetMetrics.radiusY,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 260f),
            label = "orbit_ry",
        )
        val animIconPx by animateFloatAsState(
            targetValue = targetMetrics.iconSizePx,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 300f),
            label = "orbit_icon_px",
        )

        val liveMetrics = OrbitMetrics(
            centerX = targetMetrics.centerX,
            centerY = targetMetrics.centerY,
            radiusX = animRx,
            radiusY = animRy,
            iconSizePx = animIconPx,
            angleStepDegrees = targetMetrics.angleStepDegrees,
        )

        val primaryContour = remember(
            liveMetrics.centerX,
            liveMetrics.centerY,
            liveMetrics.radiusX,
            liveMetrics.radiusY,
            cfg.orbitLoopShape,
        ) {
            OrbitGeometryEngine.buildContour(
                centerX = liveMetrics.centerX,
                centerY = liveMetrics.centerY,
                radiusX = liveMetrics.radiusX,
                radiusY = liveMetrics.radiusY,
                shape = cfg.orbitLoopShape,
            )
        }

        val visualIconDp = with(density) { liveMetrics.iconSizePx.toDp() }
        val touchBoxSizeDp = maxOf(48.dp, visualIconDp + 6.dp)
        val touchBoxPx = with(density) { touchBoxSizeDp.toPx() }

        val liveMetricsState = rememberUpdatedState(liveMetrics)
        val primaryContourState = rememberUpdatedState(primaryContour)
        val shapeState = rememberUpdatedState(cfg.orbitLoopShape)

        // Non-consuming touch shockwave observer + selective tangential Watch-Dial rotary gesture
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(widthPx, heightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (latestShockwavesEnabled.value || latestPhysicsMode.value == OrbitPhysicsMode.REACTIVE_PULSE) {
                            shockwaves.add(
                                OrbitShockwave(
                                    x = down.position.x,
                                    y = down.position.y,
                                    ageSec = 0f,
                                    maxRadius = minOf(widthPx, heightPx) * 0.56f,
                                ),
                            )
                            if (shockwaves.size > 10) shockwaves.removeAt(0)
                        }
                        if (latestPhysicsMode.value == OrbitPhysicsMode.WATCH_DIAL) {
                            val m = liveMetricsState.value
                            val dx0 = down.position.x - m.centerX
                            val dy0 = down.position.y - m.centerY
                            val dist0 = kotlin.math.hypot(dx0, dy0)
                            val ringAvg = (m.radiusX + m.radiusY) * 0.5f
                            if (dist0 in (ringAvg * 0.45f)..(ringAvg * 1.38f)) {
                                var prevPos = down.position
                                var rotaryLocked = false
                                var accumDist = 0f
                                var lastTimeNanos = System.nanoTime()
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val curPos = change.position
                                    val d = curPos - prevPos
                                    val stepDist = d.getDistance()
                                    if (stepDist > 0.5f) {
                                        accumDist += stepDist
                                        val rx = curPos.x - m.centerX
                                        val ry = curPos.y - m.centerY
                                        val rMag = kotlin.math.hypot(rx, ry).coerceAtLeast(1f)
                                        // Tangential unit vector (-ry, rx) / rMag
                                        val tangDot = abs((-ry / rMag) * d.x + (rx / rMag) * d.y)
                                        if (!rotaryLocked && accumDist > 18f) {
                                            if (tangDot > stepDist * 0.62f) {
                                                rotaryLocked = true
                                            } else {
                                                // Straight radial/edge swipe — yield cleanly to Home gestures!
                                                break
                                            }
                                        }
                                        if (rotaryLocked) {
                                            change.consume()
                                            val aPrev = atan2((prevPos.y - m.centerY).toDouble(), (prevPos.x - m.centerX).toDouble())
                                            val aCur = atan2((curPos.y - m.centerY).toDouble(), (curPos.x - m.centerX).toDouble())
                                            var dAngle = aCur - aPrev
                                            if (dAngle > PI) dAngle -= 2 * PI
                                            if (dAngle < -PI) dAngle += 2 * PI
                                            val dFrac = (dAngle / (2 * PI)).toFloat()
                                            rotationPhaseState.floatValue = ((rotationPhaseState.floatValue + dFrac) % 1f + 1f) % 1f
                                            val nowNs = System.nanoTime()
                                            val dt = ((nowNs - lastTimeNanos) / 1_000_000_000f).coerceIn(0.004f, 0.08f)
                                            dialVelocityState.floatValue = (dFrac / dt).coerceIn(-2.4f, 2.4f)
                                            lastTimeNanos = nowNs
                                        }
                                        prevPos = curPos
                                    }
                                }
                            }
                        }
                    }
                },
        )

        // Background 3D tilted orbit track, dual-ring galaxy tracks, notification photon sparks & shockwaves
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("orbit_loop_canvas"),
        ) {
            @Suppress("UNUSED_EXPRESSION")
            shockwaveTick.floatValue
            val curTilt = latestTilt.value
            val pitchTilt = (0.14f + curTilt.first * 0.14f).coerceIn(-0.28f, 0.34f)
            val rollTiltDeg = (curTilt.second * 11f).coerceIn(-14f, 14f)
            val primaryPath = primaryContour.points.toClosedPath()
            val centerPt = Offset(liveMetrics.centerX, liveMetrics.centerY)

            // 3D depth-tilted outer shadow halo & crisp primary sweep track
            rotate(degrees = rollTiltDeg * 0.35f, pivot = centerPt) {
                drawPath(
                    path = primaryPath,
                    color = palette.primary.copy(alpha = 0.18f),
                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round),
                )
                drawPath(
                    path = primaryPath,
                    brush = Brush.sweepGradient(
                        0.0f to palette.primary.copy(alpha = 0.88f),
                        0.28f to palette.accent.copy(alpha = 0.65f),
                        0.55f to palette.coreHot.copy(alpha = 0.42f),
                        0.80f to palette.primary.copy(alpha = 0.86f),
                        1.0f to palette.primary.copy(alpha = 0.88f),
                        center = centerPt,
                    ),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            val pulsePhase = pulsePhaseState.floatValue

            // Dual-Ring Galaxy 3D tilted counter-rotating rings
            if (cfg.orbitPhysicsMode == OrbitPhysicsMode.DUAL_RING_GALAXY) {
                val galaxyA = OrbitGeometryEngine.buildContour(
                    centerX = liveMetrics.centerX,
                    centerY = liveMetrics.centerY,
                    radiusX = (liveMetrics.radiusX * 1.10f).coerceAtMost(widthPx * 0.49f),
                    radiusY = (liveMetrics.radiusY * 0.72f).coerceAtLeast(orbDiameterPx * 0.50f),
                    shape = OrbitLoopShape.ELLIPSE,
                )
                val galaxyB = OrbitGeometryEngine.buildContour(
                    centerX = liveMetrics.centerX,
                    centerY = liveMetrics.centerY,
                    radiusX = (liveMetrics.radiusX * 0.86f).coerceAtLeast(orbDiameterPx * 0.54f),
                    radiusY = (liveMetrics.radiusY * 1.08f).coerceAtMost(heightPx * 0.48f),
                    shape = OrbitLoopShape.ELLIPSE,
                )
                rotate(degrees = 18f + rollTiltDeg, pivot = centerPt) {
                    drawPath(
                        path = galaxyA.points.toClosedPath(),
                        color = palette.accent.copy(alpha = 0.34f),
                        style = Stroke(
                            width = 1.4.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(22f, 12f), phase = -pulsePhase * 80f),
                        ),
                    )
                }
                rotate(degrees = -22f - rollTiltDeg, pivot = centerPt) {
                    drawPath(
                        path = galaxyB.points.toClosedPath(),
                        color = palette.primary.copy(alpha = 0.34f),
                        style = Stroke(
                            width = 1.3.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 14f), phase = pulsePhase * 80f),
                        ),
                    )
                }
            }

            // Extra selectable decorative loops matching active Orb palette
            when (cfg.orbitExtraLoopsStyle) {
                OrbitExtraLoopsStyle.CONCENTRIC_TELEMETRY -> {
                    val pulseBreath = 0.5f - 0.5f * cos(pulsePhase * 2f * PI.toFloat())
                    val innerContour = OrbitGeometryEngine.buildContour(
                        centerX = liveMetrics.centerX,
                        centerY = liveMetrics.centerY,
                        radiusX = (liveMetrics.radiusX * 0.80f).coerceAtLeast(orbDiameterPx * 0.54f),
                        radiusY = (liveMetrics.radiusY * 0.80f * (1f - abs(pitchTilt) * 0.2f)).coerceAtLeast(orbDiameterPx * 0.54f),
                        shape = cfg.orbitLoopShape,
                    )
                    drawPath(
                        path = innerContour.points.toClosedPath(),
                        color = palette.accent.copy(alpha = 0.18f + 0.20f * pulseBreath),
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                    val outerContour = OrbitGeometryEngine.buildContour(
                        centerX = liveMetrics.centerX,
                        centerY = liveMetrics.centerY,
                        radiusX = (liveMetrics.radiusX * 1.13f).coerceAtMost(widthPx * 0.49f),
                        radiusY = (liveMetrics.radiusY * 1.13f).coerceAtMost(heightPx * 0.49f),
                        shape = cfg.orbitLoopShape,
                    )
                    drawPath(
                        path = outerContour.points.toClosedPath(),
                        color = palette.primary.copy(alpha = 0.26f),
                        style = Stroke(
                            width = 1.1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 14f), phase = -pulsePhase * 52f),
                        ),
                    )
                }

                OrbitExtraLoopsStyle.RADAR_TICKS -> {
                    val innerR = (minOf(liveMetrics.radiusX, liveMetrics.radiusY) * 0.78f)
                        .coerceAtLeast(orbDiameterPx * 0.54f)
                    val tickCount = 36
                    for (t in 0 until tickCount) {
                        val a = (t.toFloat() / tickCount.toFloat()) * 2f * PI.toFloat()
                        val major = t % 3 == 0
                        val tickLen = if (major) 7.dp.toPx() else 3.5.dp.toPx()
                        val r0 = innerR - tickLen * 0.5f
                        val r1 = innerR + tickLen * 0.5f
                        drawLine(
                            color = palette.accent.copy(alpha = if (major) 0.46f else 0.22f),
                            start = Offset(liveMetrics.centerX + r0 * cos(a), liveMetrics.centerY + r0 * sin(a)),
                            end = Offset(liveMetrics.centerX + r1 * cos(a), liveMetrics.centerY + r1 * sin(a)),
                            strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    val outerContour = OrbitGeometryEngine.buildContour(
                        centerX = liveMetrics.centerX,
                        centerY = liveMetrics.centerY,
                        radiusX = (liveMetrics.radiusX * 1.12f).coerceAtMost(widthPx * 0.49f),
                        radiusY = (liveMetrics.radiusY * 1.12f).coerceAtMost(heightPx * 0.49f),
                        shape = cfg.orbitLoopShape,
                    )
                    drawPath(
                        path = outerContour.points.toClosedPath(),
                        color = palette.primary.copy(alpha = 0.32f),
                        style = Stroke(
                            width = 1.4.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(28f, 22f), phase = pulsePhase * 100f),
                            cap = StrokeCap.Round,
                        ),
                    )
                }

                OrbitExtraLoopsStyle.DUAL_PHOTON_NODES -> {
                    val innerContour = OrbitGeometryEngine.buildContour(
                        centerX = liveMetrics.centerX,
                        centerY = liveMetrics.centerY,
                        radiusX = (liveMetrics.radiusX * 0.84f).coerceAtLeast(orbDiameterPx * 0.55f),
                        radiusY = (liveMetrics.radiusY * 0.84f).coerceAtLeast(orbDiameterPx * 0.55f),
                        shape = cfg.orbitLoopShape,
                    )
                    val outerContour = OrbitGeometryEngine.buildContour(
                        centerX = liveMetrics.centerX,
                        centerY = liveMetrics.centerY,
                        radiusX = (liveMetrics.radiusX * 1.11f).coerceAtMost(widthPx * 0.49f),
                        radiusY = (liveMetrics.radiusY * 1.11f).coerceAtMost(heightPx * 0.49f),
                        shape = cfg.orbitLoopShape,
                    )
                    val innerM = liveMetrics.copy(
                        radiusX = (liveMetrics.radiusX * 0.84f).coerceAtLeast(orbDiameterPx * 0.55f),
                        radiusY = (liveMetrics.radiusY * 0.84f).coerceAtLeast(orbDiameterPx * 0.55f),
                    )
                    val outerM = liveMetrics.copy(
                        radiusX = (liveMetrics.radiusX * 1.11f).coerceAtMost(widthPx * 0.49f),
                        radiusY = (liveMetrics.radiusY * 1.11f).coerceAtMost(heightPx * 0.49f),
                    )
                    drawPath(
                        path = innerContour.points.toClosedPath(),
                        color = palette.accent.copy(alpha = 0.24f),
                        style = Stroke(width = 0.9.dp.toPx()),
                    )
                    drawPath(
                        path = outerContour.points.toClosedPath(),
                        color = palette.primary.copy(alpha = 0.24f),
                        style = Stroke(width = 0.9.dp.toPx()),
                    )
                    val nodeA = OrbitGeometryEngine.pointAt(innerM, cfg.orbitLoopShape, innerContour, pulsePhase)
                    val nodeB = OrbitGeometryEngine.pointAt(outerM, cfg.orbitLoopShape, outerContour, 1f - ((pulsePhase + 0.5f) % 1f))
                    listOf(nodeA, nodeB).forEach { pt ->
                        drawCircle(
                            color = palette.primary.copy(alpha = 0.35f),
                            radius = 7.dp.toPx(),
                            center = Offset(pt.x, pt.y),
                        )
                        drawCircle(
                            color = palette.coreHot,
                            radius = 2.6.dp.toPx(),
                            center = Offset(pt.x, pt.y),
                        )
                    }
                }

                OrbitExtraLoopsStyle.NONE -> Unit
            }

            // Live Radar Notification Sparks racing along the orbit toward unread app slots
            if (cfg.notificationSparksEnabled && count > 0) {
                displayedApps.forEachIndexed { idx, app ->
                    val unread = state.badgeCounts[app.packageName] ?: 0
                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                    if (unread > 0 && !shielded) {
                        val slotFrac = rotationPhaseState.floatValue + idx.toFloat() / count.toFloat()
                        for (sparkIdx in 0..1) {
                            val trail = ((pulsePhase * 2.2f + sparkIdx * 0.5f) % 1f) * 0.16f
                            val sparkPt = OrbitGeometryEngine.pointAt(
                                metrics = liveMetrics,
                                shape = cfg.orbitLoopShape,
                                contour = primaryContour,
                                fraction = slotFrac - trail,
                            )
                            val sparkAlpha = (1f - trail / 0.16f).coerceIn(0.25f, 1f)
                            drawCircle(
                                color = palette.coreHot.copy(alpha = sparkAlpha * 0.45f),
                                radius = 6.dp.toPx(),
                                center = Offset(sparkPt.x, sparkPt.y),
                            )
                            drawCircle(
                                color = palette.coreWhite.copy(alpha = sparkAlpha),
                                radius = 2.3.dp.toPx(),
                                center = Offset(sparkPt.x, sparkPt.y),
                            )
                        }
                    }
                }
            }

            // Touch & Reactive-Pulse Radial Acoustic Shockwaves
            if (cfg.touchShockwavesEnabled || cfg.orbitPhysicsMode == OrbitPhysicsMode.REACTIVE_PULSE) {
                shockwaves.forEach { wave ->
                    val p = (wave.ageSec / 0.95f).coerceIn(0f, 1f)
                    val cx = if (wave.x >= 0f) wave.x else liveMetrics.centerX
                    val cy = if (wave.y >= 0f) wave.y else liveMetrics.centerY
                    val maxR = if (wave.maxRadius > 0f) wave.maxRadius else minOf(widthPx, heightPx) * 0.58f
                    val curR = 14f + maxR * p
                    val alpha = (1f - p) * (1f - p)
                    drawCircle(
                        color = palette.accent.copy(alpha = alpha * 0.55f),
                        radius = curR,
                        center = Offset(cx, cy),
                        style = Stroke(width = (2.4f * (1f - p * 0.6f)).dp.toPx()),
                    )
                    if (p > 0.15f) {
                        drawCircle(
                            color = palette.primary.copy(alpha = alpha * 0.34f),
                            radius = curR * 0.72f,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }
                }
            }
        }

        // Center Hero 3D VYOM Orb — sits at zIndex 2f so back orbit nodes pass behind & front nodes pass in front!
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .zIndex(2f)
                .offset {
                    IntOffset(
                        x = (liveMetrics.centerX - orbDiameterPx * 0.5f).roundToInt(),
                        y = (liveMetrics.centerY - orbDiameterPx * 0.5f).roundToInt(),
                    )
                }
                .size(orbSizeDp),
        ) {
            LauncherHero3DOrb(
                orbSize = orbSizeDp,
                tilt = tilt,
                focusGuardActive = state.focusGuardActive,
                onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                onClick = {
                    tooltipAppPkg = null
                    callbacks.onOpenVoiceOrb()
                },
                onLongClick = callbacks.onOpenStudyGuard,
            )
        }

        // Quick 3D Physics Mode Badge anchored top-left of the orbital stage (1-tap cycle)
        Surface(
            shape = CircleShape,
            color = CardDark.copy(alpha = 0.76f),
            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 4.dp)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCyclePhysicsMode()
                }
                .testTag("orbit_physics_cycle_pill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "3D · ${cfg.orbitPhysicsMode.shortBadge}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = palette.accent,
                )
            }
        }

        // Empty-orbit prompt cue when user removes all apps
        if (count == 0) {
            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .clickable(onClick = onOpenOrbitPicker),
            ) {
                Text(
                    text = "Tap + to pin apps onto the orbit",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        val densityVal = density.density
        val physicsModeState = rememberUpdatedState(cfg.orbitPhysicsMode)

        displayedApps.forEachIndexed { index, app ->
            androidx.compose.runtime.key(app.packageName) {
                val baseSlotFraction = index.toFloat() / count.coerceAtLeast(1).toFloat()
                val lastRenderedCenter = remember { FloatArray(2) { Float.NaN } }
                val lastDepthZ = remember { mutableFloatStateOf(0f) }

                // Smooth position transition whenever shape, count, or index changes (no rotation recomposition)
                val transitionKey = Triple(cfg.orbitLoopShape, count, index)
                var prevKey by remember { mutableStateOf(transitionKey) }
                var glideFrom by remember { mutableStateOf<Offset?>(null) }
                val glideProgress = remember { Animatable(1f) }

                LaunchedEffect(transitionKey) {
                    if (prevKey != transitionKey) {
                        glideFrom = if (lastRenderedCenter[0].isFinite() && lastRenderedCenter[1].isFinite()) {
                            Offset(lastRenderedCenter[0], lastRenderedCenter[1])
                        } else {
                            null
                        }
                        prevKey = transitionKey
                        glideProgress.snapTo(0f)
                        glideProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                        )
                    }
                }

                val isDraggingThis = draggingPkg == app.packageName
                val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                val unread = state.badgeCounts[app.packageName] ?: 0
                val isTooltipTarget = tooltipAppPkg == app.packageName
                val hasSatellites = remember(app.packageName, cfg.intentSatellitesEnabled) {
                    cfg.intentSatellitesEnabled && AppIntentSatelliteEngine.resolveSatellites(app).isNotEmpty()
                }

                OrbitCircularAppNode(
                    entry = app,
                    iconPackPackage = cfg.selectedIconPackPackage,
                    visualSize = visualIconDp,
                    touchSize = touchBoxSizeDp,
                    unreadCount = unread,
                    showNotificationDot = cfg.showNotificationDots && !shielded,
                    showUnreadCount = cfg.showUnreadCounts,
                    shieldedByFocus = shielded,
                    highlighted = isDraggingThis || isTooltipTarget,
                    hasIntentSatellite = hasSatellites,
                    onClick = {
                        tooltipAppPkg = null
                        val m = liveMetricsState.value
                        val localX = if (lastRenderedCenter[0].isFinite()) lastRenderedCenter[0] else m.centerX
                        val localY = if (lastRenderedCenter[1].isFinite()) lastRenderedCenter[1] else m.centerY
                        val rootCenter = Offset(stageOriginInRoot.x + localX, stageOriginInRoot.y + localY)
                        val half = touchBoxPx * 0.5f
                        val nodeBounds = Rect(
                            (rootCenter.x - half).roundToInt(),
                            (rootCenter.y - half).roundToInt(),
                            (rootCenter.x + half).roundToInt(),
                            (rootCenter.y + half).roundToInt(),
                        )
                        callbacks.onLaunchWithBounds(app, nodeBounds, rootCenter)
                    },
                    modifier = Modifier
                        .offset {
                            val m = liveMetricsState.value
                            val c = primaryContourState.value
                            val s = shapeState.value
                            val mode = physicsModeState.value
                            val curTilt = latestTilt.value
                            val pPhase = pulsePhaseState.floatValue

                            // Dual-Ring Galaxy splits alternate nodes into counter-rotating inner/outer inclined tracks
                            val effectiveFrac = if (mode == OrbitPhysicsMode.DUAL_RING_GALAXY && index % 2 == 1) {
                                1f - ((rotationPhaseState.floatValue * 1.35f + baseSlotFraction) % 1f)
                            } else {
                                rotationPhaseState.floatValue + baseSlotFraction
                            }
                            val livePt = OrbitGeometryEngine.pointAt(
                                metrics = m,
                                shape = s,
                                contour = c,
                                fraction = effectiveFrac,
                            )

                            var targetX = livePt.x
                            var targetY = livePt.y

                            // Physics-mode 3D spatial displacements (zero-recomposition)
                            when (mode) {
                                OrbitPhysicsMode.ZERO_GRAVITY_TILT -> {
                                    val bobAngle = pPhase * 2f * PI.toFloat() + index * 1.15f
                                    targetX += sin(bobAngle) * 7f + curTilt.second * 18f
                                    targetY += cos(bobAngle * 0.85f) * 7f + curTilt.first * 14f
                                }
                                OrbitPhysicsMode.DUAL_RING_GALAXY -> {
                                    val ringScale = if (index % 2 == 1) 0.86f else 1.04f
                                    targetX = m.centerX + (targetX - m.centerX) * ringScale + curTilt.second * 12f
                                    targetY = m.centerY + (targetY - m.centerY) * (ringScale * 0.90f) + curTilt.first * 10f
                                }
                                OrbitPhysicsMode.REACTIVE_PULSE -> {
                                    val waveBoost = shockwaves.maxOfOrNull { w ->
                                        val wp = (w.ageSec / 0.95f).coerceIn(0f, 1f)
                                        val wCx = if (w.x >= 0f) w.x else m.centerX
                                        val wCy = if (w.y >= 0f) w.y else m.centerY
                                        val wMax = if (w.maxRadius > 0f) w.maxRadius else minOf(widthPx, heightPx) * 0.58f
                                        val wR = 14f + wMax * wp
                                        val dist = kotlin.math.hypot(targetX - wCx, targetY - wCy)
                                        val band = (1f - (abs(dist - wR) / 72f)).coerceIn(0f, 1f)
                                        band * (1f - wp)
                                    } ?: 0f
                                    val dx = targetX - m.centerX
                                    val dy = targetY - m.centerY
                                    val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
                                    targetX += (dx / len) * waveBoost * 18f
                                    targetY += (dy / len) * waveBoost * 18f
                                }
                                OrbitPhysicsMode.WATCH_DIAL -> {
                                    targetX += curTilt.second * 10f
                                    targetY += curTilt.first * 8f
                                }
                            }

                            val from = glideFrom
                            val t = glideProgress.value
                            val cx = if (isDraggingThis) {
                                dragFingerOffset.x
                            } else if (from != null && t < 1f) {
                                from.x + (targetX - from.x) * t
                            } else {
                                targetX
                            }
                            val cy = if (isDraggingThis) {
                                dragFingerOffset.y
                            } else if (from != null && t < 1f) {
                                from.y + (targetY - from.y) * t
                            } else {
                                targetY
                            }
                            lastRenderedCenter[0] = cx
                            lastRenderedCenter[1] = cy
                            lastDepthZ.floatValue = ((cy - m.centerY) / m.radiusY.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                            IntOffset(
                                x = (cx - touchBoxPx * 0.5f).roundToInt(),
                                y = (cy - touchBoxPx * 0.5f).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            val zNorm = lastDepthZ.floatValue
                            val curTilt = latestTilt.value
                            val depthScale = (1f + zNorm * 0.14f).coerceIn(0.84f, 1.15f)
                            cameraDistance = 14f * densityVal
                            scaleX = depthScale
                            scaleY = depthScale
                            rotationX = (-zNorm * 14f + curTilt.first * 10f).coerceIn(-22f, 22f)
                            rotationY = (curTilt.second * 12f).coerceIn(-20f, 20f)
                            alpha = if (shielded) 0.44f else (0.82f + (zNorm + 1f) * 0.09f).coerceIn(0.76f, 1f)
                        }
                        .zIndex(
                            when {
                                isDraggingThis -> 10f
                                isTooltipTarget -> 6f
                                lastDepthZ.floatValue >= 0f -> 3.2f
                                else -> 0.8f
                            },
                        )
                        .pointerInput(app.packageName, count) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val m = liveMetricsState.value
                                    val startX = if (lastRenderedCenter[0].isFinite()) lastRenderedCenter[0] else m.centerX
                                    val startY = if (lastRenderedCenter[1].isFinite()) lastRenderedCenter[1] else m.centerY
                                    tooltipAppPkg = app.packageName
                                    draggingPkg = app.packageName
                                    dragFingerOffset = Offset(startX, startY)
                                    lastReorderTargetSlot = index
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragFingerOffset += dragAmount
                                    val m = liveMetricsState.value
                                    val targetSlot = OrbitGeometryEngine.nearestSlotForPointer(
                                        pointerX = dragFingerOffset.x,
                                        pointerY = dragFingerOffset.y,
                                        centerX = m.centerX,
                                        centerY = m.centerY,
                                        rotationFraction = rotationPhaseState.floatValue,
                                        appCount = count,
                                    )
                                    if (targetSlot != lastReorderTargetSlot && targetSlot in 0 until count) {
                                        onReorderOrbit(lastReorderTargetSlot, targetSlot)
                                        lastReorderTargetSlot = targetSlot
                                    }
                                },
                                onDragEnd = {
                                    draggingPkg = null
                                    lastReorderTargetSlot = -1
                                },
                                onDragCancel = {
                                    draggingPkg = null
                                    lastReorderTargetSlot = -1
                                },
                            )
                        },
                )
            }
        }

        // "+" Add App button anchored cleanly on the lower-right edge of the orbit stage
        val addBtnRadius = with(density) { 24.dp.toPx() }
        val addBtnOffset = Offset(
            x = (widthPx - addBtnRadius * 2f - with(density) { 8.dp.toPx() }).coerceAtLeast(0f),
            y = (heightPx - addBtnRadius * 2f - with(density) { 8.dp.toPx() }).coerceAtLeast(0f),
        )
        Surface(
            shape = CircleShape,
            color = CardDark.copy(alpha = 0.86f),
            border = BorderStroke(
                1.dp,
                if (count >= MAX_ORBIT_APPS) TextMuted.copy(alpha = 0.45f) else palette.primary.copy(alpha = 0.72f),
            ),
            shadowElevation = 6.dp,
            modifier = Modifier
                .offset { IntOffset(addBtnOffset.x.roundToInt(), addBtnOffset.y.roundToInt()) }
                .size(48.dp)
                .clip(CircleShape)
                .clickable {
                    tooltipAppPkg = null
                    if (count >= MAX_ORBIT_APPS) {
                        onOrbitFullNotice()
                    } else {
                        onOpenOrbitPicker()
                    }
                }
                .testTag("orbit_add_app_btn"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.launcher_orbit_add_app),
                    tint = if (count >= MAX_ORBIT_APPS) TextMuted else palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Long-press Tooltip HUD showing app name, Remove from Orbit, More (Aura), & Edit Orbit
        val tooltipApp = displayedApps.firstOrNull { it.packageName == tooltipAppPkg }
        AnimatedVisibility(
            visible = tooltipApp != null && draggingPkg == null,
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.94f, animationSpec = tween(160)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.94f, animationSpec = tween(120)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .zIndex(12f),
        ) {
            val selected = tooltipApp ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CardDark.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                shadowElevation = 12.dp,
                modifier = Modifier.testTag("orbit_long_press_tooltip"),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = selected.displayLabel,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = HeadingFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "HOLD & DRAG TO REORDER",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                            ),
                            color = palette.accent.copy(alpha = 0.8f),
                        )
                        IconButton(onClick = { tooltipAppPkg = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss tooltip", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = {
                                tooltipAppPkg = null
                                onRemoveFromOrbit(selected.packageName)
                            },
                            border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("orbit_tooltip_remove_btn"),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = DestructiveRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.launcher_orbit_remove_action), color = DestructiveRed, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                tooltipAppPkg = null
                                callbacks.onGravitySnap(selected, Offset.Zero)
                            },
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("orbit_tooltip_aura_btn"),
                        ) {
                            Text("Options", color = palette.accent, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                tooltipAppPkg = null
                                onOpenOrbitPicker()
                            },
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("orbit_tooltip_edit_btn"),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = TextBody, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit", color = TextBody, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrbitCircularAppNode(
    entry: LauncherAppEntry,
    iconPackPackage: String,
    visualSize: androidx.compose.ui.unit.Dp,
    touchSize: androidx.compose.ui.unit.Dp,
    unreadCount: Int,
    showNotificationDot: Boolean,
    showUnreadCount: Boolean,
    shieldedByFocus: Boolean,
    highlighted: Boolean,
    hasIntentSatellite: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    var bitmap by remember(entry.packageName, entry.activityClassName, iconPackPackage) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(entry.packageName, entry.activityClassName, iconPackPackage) {
        bitmap = withContext(Dispatchers.IO) {
            LauncherRepository.loadAppIconBitmap(context, entry, iconPackPackage)
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (highlighted) 1.16f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "orbit_node_scale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(touchSize)
            .scale(scale)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .alpha(if (shieldedByFocus) 0.44f else 1f)
            .testTag("orbit_app_${entry.packageName}"),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.88f),
                border = BorderStroke(
                    width = if (highlighted) 2.dp else 1.3.dp,
                    color = if (highlighted) palette.coreHot else palette.primary.copy(alpha = 0.62f),
                ),
                shadowElevation = if (highlighted) 10.dp else 5.dp,
                modifier = Modifier.size(visualSize),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    val bmp = bitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = entry.displayLabel,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(3.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        Text(
                            text = entry.displayLabel.take(1).uppercase(),
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.accent,
                        )
                    }
                }
            }

            if (shieldedByFocus) {
                Surface(
                    shape = CircleShape,
                    color = CardDark,
                    border = BorderStroke(1.dp, palette.primary),
                    modifier = Modifier.size(16.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Shielded",
                            tint = palette.accent,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }
            } else if (showNotificationDot && unreadCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = palette.primary,
                    border = BorderStroke(1.dp, VoidBlack),
                    modifier = Modifier.offset(x = 2.dp, y = (-2).dp),
                ) {
                    if (showUnreadCount) {
                        Text(
                            text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.sp,
                            ),
                            color = VoidBlack,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    } else {
                        Box(modifier = Modifier.size(8.dp))
                    }
                }
            } else if (hasIntentSatellite && !showNotificationDot) {
                Box(
                    modifier = Modifier
                        .offset(x = 1.dp, y = (-1).dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.85f)),
                )
            }
        }
        if (hasIntentSatellite) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(3.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = 0.85f)),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrbitAppPickerDialog(
    orbitApps: List<LauncherAppEntry>,
    allApps: List<LauncherAppEntry>,
    onAddOrToggle: (String) -> Boolean,
    onMoveStep: (packageName: String, delta: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var search by remember { mutableStateOf("") }
    var fullWarningVisible by remember { mutableStateOf(false) }

    val orbitSet = remember(orbitApps) { orbitApps.map { it.packageName }.toSet() }
    val filteredAll = remember(allApps, search) {
        val q = search.trim()
        allApps
            .filterNot { it.isHidden }
            .filter { q.isEmpty() || it.displayLabel.contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.launcher_orbit_edit_title),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                )
                Surface(
                    shape = CircleShape,
                    color = if (orbitApps.size >= MAX_ORBIT_APPS) DestructiveRed.copy(alpha = 0.18f) else palette.primary.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, if (orbitApps.size >= MAX_ORBIT_APPS) DestructiveRed else palette.primary),
                ) {
                    Text(
                        text = "${orbitApps.size} / $MAX_ORBIT_APPS",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = if (orbitApps.size >= MAX_ORBIT_APPS) DestructiveRed else palette.accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (fullWarningVisible || orbitApps.size >= MAX_ORBIT_APPS) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (fullWarningVisible) DestructiveRed.copy(alpha = 0.16f) else MutedDark,
                        border = BorderStroke(1.dp, if (fullWarningVisible) DestructiveRed else BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (fullWarningVisible) stringResource(R.string.launcher_orbit_full_error) else "Max 15 apps on the orbit. Remove one to swap.",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (fullWarningVisible) DestructiveRed else TextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    singleLine = true,
                    placeholder = { Text("Filter apps…", color = TextMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
                    modifier = Modifier.fillMaxWidth().testTag("orbit_picker_search"),
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                ) {
                    if (orbitApps.isNotEmpty() && search.isBlank()) {
                        item {
                            Text(
                                text = "ON ORBIT (TAP ARROWS TO REORDER)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = palette.accent,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                        itemsIndexed(orbitApps, key = { _, a -> "active_${a.packageName}" }) { idx, app ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MutedDark.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${app.displayLabel}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onMoveStep(app.packageName, -1) },
                                        enabled = idx > 0,
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = if (idx > 0) palette.accent else TextMuted.copy(alpha = 0.35f), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onMoveStep(app.packageName, 1) },
                                        enabled = idx < orbitApps.lastIndex,
                                    ) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = if (idx < orbitApps.lastIndex) palette.accent else TextMuted.copy(alpha = 0.35f), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            fullWarningVisible = false
                                            onAddOrToggle(app.packageName)
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove from orbit", tint = DestructiveRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        item {
                            HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                text = "ALL APPS",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = TextMuted,
                            )
                        }
                    }

                    items(filteredAll, key = { "all_${it.packageName}" }) { app ->
                        val selected = app.packageName in orbitSet
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.primary.copy(alpha = 0.14f) else MutedDark.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, if (selected) palette.primary else BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val ok = onAddOrToggle(app.packageName)
                                    fullWarningVisible = !ok
                                }
                                .testTag("orbit_picker_item_${app.packageName}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = app.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) Color.White else TextBody,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Add,
                                    contentDescription = if (selected) "Selected" else "Add",
                                    tint = if (selected) palette.accent else TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Done")
            }
        },
    )
}

private fun List<OrbitPoint>.toClosedPath(): Path {
    val path = Path()
    if (isEmpty()) return path
    path.moveTo(first().x, first().y)
    for (i in 1 until size) {
        path.lineTo(this[i].x, this[i].y)
    }
    path.close()
    return path
}
