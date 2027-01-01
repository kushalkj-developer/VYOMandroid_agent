package com.example.launcher.ui

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.launcher.AppIntentSatelliteEngine
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherRepository
import com.example.launcher.LauncherUiState
import com.example.launcher.UsageBucket
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Home World 1: 3D Fibonacci App Globe
 * Projects pinned/orbit apps onto an interactive 360° 3D sphere surrounding the Hero VYOM Orb.
 */
@Composable
fun SpatialGlobeHomeLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    touchSingularity: Offset?,
    touchStrength: Float,
    callbacks: LauncherHomeCallbacks,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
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

    val globeApps = remember(state.orbitApps, state.pinnedApps, state.visibleApps) {
        (state.orbitApps + state.pinnedApps + state.visibleApps)
            .distinctBy { it.packageName }
            .take(18)
    }

    var yawRad by remember { mutableFloatStateOf(0.35f) }
    var pitchRad by remember { mutableFloatStateOf(-0.18f) }
    var velYaw by remember { mutableFloatStateOf(0f) }
    var velPitch by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    LaunchedEffect(isResumed, cfg.orbitRotationPaused) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    if (!dragging) {
                        yawRad += velYaw * dt
                        pitchRad = (pitchRad + velPitch * dt).coerceIn(-1.1f, 1.1f)
                        velYaw *= 0.93f
                        velPitch *= 0.93f
                        if (abs(velYaw) < 0.04f && !cfg.orbitRotationPaused) {
                            yawRad += dt * 0.16f
                        }
                    }
                }
                lastNanos = now
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("concept_spatial_globe"),
    ) {
        HolographicClockDisplay(
            timeText = timeText,
            dateText = dateText,
            clockStyle = cfg.clockStyle,
            batteryPct = batteryPct,
            focusActive = state.focusGuardActive,
            focusRemainingText = focusRemainingText,
            tilt = tilt,
        )

        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    val edgeGutterPx = 30.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.position.x < edgeGutterPx || down.position.x > size.width - edgeGutterPx) {
                            return@awaitEachGesture
                        }
                        var totalMove = 0f
                        var isSpinning = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                dragging = false
                                break
                            }
                            val delta = change.positionChange()
                            totalMove += hypot(delta.x, delta.y)
                            if (!isSpinning && totalMove > 14f) {
                                isSpinning = true
                                dragging = true
                            }
                            if (isSpinning) {
                                change.consume()
                                val dYaw = (delta.x / size.width.coerceAtLeast(1)) * 3.4f
                                val dPitch = (-delta.y / size.height.coerceAtLeast(1)) * 2.8f
                                yawRad += dYaw
                                pitchRad = (pitchRad + dPitch).coerceIn(-1.15f, 1.15f)
                                velYaw = dYaw * 24f
                                velPitch = dPitch * 20f
                            }
                        }
                    }
                },
        ) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val cx = wPx * 0.5f
            val cy = hPx * 0.5f
            val globeRadius = min(wPx, hPx) * 0.38f
            val effYaw = yawRad + tilt.second * 0.30f
            val effPitch = pitchRad + tilt.first * 0.28f

            val projectedNodes = globeApps.mapIndexed { idx, app ->
                val baseVec = Launcher3DMath.fibonacciSpherePoint(idx, globeApps.size)
                val rotVec = Launcher3DMath.rotatePitchYaw(baseVec, effPitch, effYaw)
                val proj = Launcher3DMath.project(rotVec, cx, cy, globeRadius, focalDist = 2.75f)
                val warped = if (cfg.spacetimeWarpEnabled) {
                    Launcher3DMath.warpByGravity(Offset(proj.x, proj.y), touchSingularity, touchStrength, 240f)
                } else {
                    Offset(proj.x, proj.y)
                }
                Triple(app, proj.copy(x = warped.x, y = warped.y), idx)
            }

            // Spherical wireframe meridians + depth constellation lines behind Orb
            Canvas(modifier = Modifier.fillMaxSize().zIndex(0.2f)) {
                val latLevels = floatArrayOf(-0.6f, 0f, 0.6f)
                latLevels.forEach { ly ->
                    val rLat = kotlin.math.sqrt((1f - ly * ly).coerceAtLeast(0f))
                    val path = Path()
                    val steps = 36
                    for (s in 0..steps) {
                        val a = (s / steps.toFloat()) * 2f * PI.toFloat()
                        val v = Launcher3DMath.rotatePitchYaw(
                            Launcher3DMath.Vec3(cos(a) * rLat, ly * 0.92f, sin(a) * rLat),
                            effPitch,
                            effYaw,
                        )
                        val p = Launcher3DMath.project(v, cx, cy, globeRadius, 2.75f)
                        if (s == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    drawPath(
                        path = path,
                        color = palette.accent.copy(alpha = 0.14f),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }

                // Tethers from Orb core to front-hemisphere unread apps
                projectedNodes.forEach { (app, proj, _) ->
                    val unread = state.badgeCounts[app.packageName] ?: 0
                    if (proj.zNorm > 0.1f && unread > 0) {
                        drawLine(
                            color = palette.accent.copy(alpha = 0.34f * proj.zNorm),
                            start = Offset(cx, cy),
                            end = Offset(proj.x, proj.y),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            // Central 3D Hero Orb at Z = 0
            LauncherHero3DOrb(
                orbSize = 112.dp,
                tilt = tilt,
                focusGuardActive = state.focusGuardActive,
                statusBadge = "3D GLOBE",
                onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                onClick = callbacks.onOpenVoiceOrb,
                modifier = Modifier.zIndex(2f),
            )

            val nodeHalfPx = (32f * density).roundToInt()
            projectedNodes.forEach { (app, proj, _) ->
                val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                val unread = state.badgeCounts[app.packageName] ?: 0
                val locked = app.packageName in lockedPackages
                val nodeZ = if (proj.zNorm >= 0f) 2.5f + proj.zNorm else 0.5f + (proj.zNorm + 1f) * 0.5f
                Orbital3DNodeTile(
                    entry = app,
                    iconPackPackage = cfg.selectedIconPackPackage,
                    unreadCount = unread,
                    showLabel = cfg.showLabels && proj.zNorm > -0.2f,
                    showNotificationDot = cfg.showNotificationDots && !shielded,
                    showUnreadCount = cfg.showUnreadCounts,
                    shieldedByFocus = shielded,
                    isAppLocked = locked,
                    depthScale = proj.scale,
                    depthAlpha = proj.alpha,
                    tilt = tilt,
                    onLaunchWithBounds = callbacks.onLaunchWithBounds,
                    onGravitySnap = callbacks.onGravitySnap,
                    modifier = Modifier
                        .zIndex(nodeZ)
                        .offset {
                            IntOffset(
                                (proj.x - nodeHalfPx).roundToInt(),
                                (proj.y - nodeHalfPx).roundToInt(),
                            )
                        },
                )
            }

            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .zIndex(5f),
            ) {
                Text(
                    text = "DRAG TO SPIN 360°",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 9.sp, letterSpacing = 0.8.sp),
                    color = palette.accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        if (cfg.aiContextDockEnabled) {
            LiveAiContextDock(
                state = state,
                tilt = tilt,
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Home World 2: Atomic Multi-Plane 3D Orbits with Orbiting Micro-Moons
 * Projects apps along 3 tilted Keplerian rings and spawns clickable action moons around apps.
 */
@Composable
fun AtomicMultiPlaneOrbitsLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    touchSingularity: Offset?,
    touchStrength: Float,
    callbacks: LauncherHomeCallbacks,
) {
    val cfg = state.config
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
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

    val atomicApps = remember(state.orbitApps, state.pinnedApps, state.visibleApps) {
        (state.orbitApps + state.pinnedApps + state.visibleApps)
            .distinctBy { it.packageName }
            .take(12)
    }

    var orbitalPhase by remember { mutableFloatStateOf(0f) }
    var userYaw by remember { mutableFloatStateOf(0f) }
    var userPitch by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isResumed, cfg.orbitRotationPaused) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L && !cfg.orbitRotationPaused) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    orbitalPhase = (orbitalPhase + dt * 0.24f) % (2f * PI.toFloat())
                }
                lastNanos = now
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("concept_atomic_orbits"),
    ) {
        HolographicClockDisplay(
            timeText = timeText,
            dateText = dateText,
            clockStyle = cfg.clockStyle,
            batteryPct = batteryPct,
            focusActive = state.focusGuardActive,
            focusRemainingText = focusRemainingText,
            tilt = tilt,
        )

        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    val edgeGutterPx = 30.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.position.x < edgeGutterPx || down.position.x > size.width - edgeGutterPx) {
                            return@awaitEachGesture
                        }
                        var moved = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val d = change.positionChange()
                            moved += hypot(d.x, d.y)
                            if (moved > 14f) {
                                change.consume()
                                userYaw += (d.x / size.width.coerceAtLeast(1)) * 2.4f
                                userPitch = (userPitch - (d.y / size.height.coerceAtLeast(1)) * 2.0f).coerceIn(-0.9f, 0.9f)
                            }
                        }
                    }
                },
        ) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val cx = wPx * 0.5f
            val cy = hPx * 0.5f
            val ringRadius = min(wPx, hPx) * 0.38f
            val tiltPitch = userPitch + tilt.first * 0.25f
            val tiltYaw = userYaw + tilt.second * 0.25f

            val rings = 3
            val nodesPerRing = (atomicApps.size + rings - 1) / rings

            // Draw the 3 inclined 3D Keplerian orbital tracks
            Canvas(modifier = Modifier.fillMaxSize().zIndex(0.3f)) {
                for (ringIdx in 0 until rings) {
                    val radiusNorm = when (ringIdx) {
                        0 -> 0.84f
                        1 -> 0.98f
                        else -> 1.08f
                    }
                    val steps = 48
                    var prevPt: Launcher3DMath.ProjectedPoint? = null
                    for (s in 0..steps) {
                        val a = (s / steps.toFloat()) * 2f * PI.toFloat()
                        val v = Launcher3DMath.rotatePitchYaw(
                            Launcher3DMath.keplerOrbitPoint(ringIdx, a, radiusNorm),
                            tiltPitch,
                            tiltYaw,
                        )
                        val pt = Launcher3DMath.project(v, cx, cy, ringRadius)
                        if (prevPt != null) {
                            val front = (prevPt.zNorm + pt.zNorm) * 0.5f > 0f
                            drawLine(
                                color = (if (ringIdx == 1) palette.accent else palette.primary)
                                    .copy(alpha = if (front) 0.42f else 0.14f),
                                start = Offset(prevPt.x, prevPt.y),
                                end = Offset(pt.x, pt.y),
                                strokeWidth = (if (front) 1.6f else 0.9f).dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                        prevPt = pt
                    }
                }
            }

            LauncherHero3DOrb(
                orbSize = 110.dp,
                tilt = tilt,
                focusGuardActive = state.focusGuardActive,
                statusBadge = "ATOMIC 3D",
                onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                onClick = callbacks.onOpenVoiceOrb,
                modifier = Modifier.zIndex(2f),
            )

            val nodeHalfPx = (32f * density).roundToInt()
            atomicApps.forEachIndexed { idx, app ->
                val ringIdx = idx % rings
                val slotInRing = idx / rings
                val dir = if (ringIdx % 2 == 0) 1f else -1f
                val angle = orbitalPhase * dir * (1f + ringIdx * 0.18f) +
                    (slotInRing.toFloat() / nodesPerRing.coerceAtLeast(1)) * 2f * PI.toFloat()
                val radiusNorm = when (ringIdx) {
                    0 -> 0.84f
                    1 -> 0.98f
                    else -> 1.08f
                }
                val baseVec = Launcher3DMath.keplerOrbitPoint(ringIdx, angle, radiusNorm)
                val rotVec = Launcher3DMath.rotatePitchYaw(baseVec, tiltPitch, tiltYaw)
                val proj = Launcher3DMath.project(rotVec, cx, cy, ringRadius)
                val warped = if (cfg.spacetimeWarpEnabled) {
                    Launcher3DMath.warpByGravity(Offset(proj.x, proj.y), touchSingularity, touchStrength, 230f)
                } else {
                    Offset(proj.x, proj.y)
                }
                val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                val unread = state.badgeCounts[app.packageName] ?: 0
                val locked = app.packageName in lockedPackages
                val nodeZ = if (proj.zNorm >= 0f) 2.5f + proj.zNorm else 0.5f + (proj.zNorm + 1f) * 0.5f

                Orbital3DNodeTile(
                    entry = app,
                    iconPackPackage = cfg.selectedIconPackPackage,
                    unreadCount = unread,
                    showLabel = cfg.showLabels && proj.zNorm > -0.15f,
                    showNotificationDot = cfg.showNotificationDots && !shielded,
                    showUnreadCount = cfg.showUnreadCounts,
                    shieldedByFocus = shielded,
                    isAppLocked = locked,
                    depthScale = proj.scale,
                    depthAlpha = proj.alpha,
                    tilt = tilt,
                    onLaunchWithBounds = callbacks.onLaunchWithBounds,
                    onGravitySnap = callbacks.onGravitySnap,
                    modifier = Modifier
                        .zIndex(nodeZ)
                        .offset {
                            IntOffset(
                                (warped.x - nodeHalfPx).roundToInt(),
                                (warped.y - nodeHalfPx).roundToInt(),
                            )
                        },
                )

                // Orbiting Micro-Moon (Quick Intent Satellite or Unread Spark)
                if (cfg.intentSatellitesEnabled && proj.zNorm > -0.15f && !shielded) {
                    val moonSat = remember(app.packageName) { AppIntentSatelliteEngine.resolveSatellites(app).firstOrNull() }
                    if (moonSat != null) {
                        val moonAngle = orbitalPhase * 2.6f + idx * 1.3f
                        val moonOrbitR = 34f * density * proj.scale
                        val mx = warped.x + cos(moonAngle) * moonOrbitR
                        val my = warped.y + sin(moonAngle) * moonOrbitR * 0.78f
                        val moonHalfPx = (24f * density).roundToInt()
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .zIndex(nodeZ + 0.3f)
                                .offset { IntOffset((mx - moonHalfPx).roundToInt(), (my - moonHalfPx).roundToInt()) }
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { UsageBucket.current().launchSatellite(context, app, moonSat) }
                                .testTag("atomic_moon_${app.packageName}"),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = palette.primary,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                                shadowElevation = 4.dp,
                            ) {
                                Text(
                                    text = moonSat.label.take(3).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.sp,
                                    ),
                                    color = VoidBlack,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (cfg.aiContextDockEnabled) {
            LiveAiContextDock(
                state = state,
                tilt = tilt,
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Home World 3: Sci-Fi Stark Holo Deck
 * Multi-Z volumetric HUD layers with dual angled 3D HUD wings, telemetry reticle, and live AI dock.
 */
@Composable
fun StarkHoloDeckLayout(
    timeText: String,
    dateText: String,
    batteryPct: Int,
    focusRemainingText: String,
    tilt: Pair<Float, Float>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    callbacks: LauncherHomeCallbacks,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val leftWingApps = remember(state.pinnedApps, state.visibleApps) {
        (state.pinnedApps + state.visibleApps).distinctBy { it.packageName }.take(3)
    }
    val rightWingApps = remember(state.orbitApps, state.visibleApps, leftWingApps) {
        val used = leftWingApps.map { it.packageName }.toSet()
        (state.orbitApps + state.visibleApps).filterNot { it.packageName in used }.distinctBy { it.packageName }.take(3)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("concept_stark_holo_deck"),
    ) {
        // Z-Plane Foreground Header Telemetry
        SpecularGlassSurface(
            shape = RoundedCornerShape(22.dp),
            glassOpacity = cfg.glassOpacity * 0.85f,
            highlighted = true,
            tilt = tilt,
            modifier = Modifier
                .fillMaxWidth()
                .spatial3DDepth(tilt = tilt, depthLayer = 1.05f, maxTiltDeg = 10f, parallaxDp = 10f),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                HolographicClockDisplay(
                    timeText = timeText,
                    dateText = dateText,
                    clockStyle = cfg.clockStyle,
                    batteryPct = batteryPct,
                    focusActive = state.focusGuardActive,
                    focusRemainingText = focusRemainingText,
                    tilt = tilt,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { callbacks.onOpenStudyGuard() },
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (state.focusGuardActive) "SHIELD ACTIVE" else "CORE NOMINAL",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                            color = palette.accent,
                        )
                        Text(
                            text = if (state.focusGuardActive) focusRemainingText else state.effectiveConstellation.shortBadge,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = Color.White,
                        )
                    }
                }
            }
        }

        // Multi-Z Winged Holographic Stage
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            // Left Wing (Z-angled inward +18°)
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .spatial3DDepth(
                        tilt = tilt,
                        depthLayer = 0.65f,
                        maxTiltDeg = 9f,
                        parallaxDp = 8f,
                        baseRotationY = 18f,
                    ),
            ) {
                Text(
                    text = "WING · ALPHA",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 9.sp, letterSpacing = 1.sp),
                    color = palette.accent,
                )
                leftWingApps.forEach { app ->
                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                    SpatialAppCapsule(
                        entry = app,
                        iconPackPackage = cfg.selectedIconPackPackage,
                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                        showNotificationDot = cfg.showNotificationDots && !shielded,
                        showUnreadCount = cfg.showUnreadCounts,
                        shieldedByFocus = shielded,
                        isAppLocked = app.packageName in lockedPackages,
                        glassOpacity = cfg.glassOpacity,
                        showLabel = cfg.showLabels,
                        compactPill = true,
                        baseRotationY = 10f,
                        tilt = tilt,
                        onLaunchWithBounds = callbacks.onLaunchWithBounds,
                        onGravitySnap = callbacks.onGravitySnap,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Center Foreground Core Orb
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .zIndex(3f),
            ) {
                LauncherHero3DOrb(
                    orbSize = 114.dp,
                    tilt = tilt,
                    focusGuardActive = state.focusGuardActive,
                    statusBadge = "HOLO CORE",
                    onOrbBoundsChanged = callbacks.onOrbBoundsChanged,
                    onClick = callbacks.onOpenVoiceOrb,
                )
            }

            // Right Wing (Z-angled inward -18°)
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .spatial3DDepth(
                        tilt = tilt,
                        depthLayer = 0.65f,
                        maxTiltDeg = 9f,
                        parallaxDp = 8f,
                        baseRotationY = -18f,
                    ),
            ) {
                Text(
                    text = "WING · BETA",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 9.sp, letterSpacing = 1.sp),
                    color = palette.accent,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
                rightWingApps.forEach { app ->
                    val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                    SpatialAppCapsule(
                        entry = app,
                        iconPackPackage = cfg.selectedIconPackPackage,
                        unreadCount = state.badgeCounts[app.packageName] ?: 0,
                        showNotificationDot = cfg.showNotificationDots && !shielded,
                        showUnreadCount = cfg.showUnreadCounts,
                        shieldedByFocus = shielded,
                        isAppLocked = app.packageName in lockedPackages,
                        glassOpacity = cfg.glassOpacity,
                        showLabel = cfg.showLabels,
                        compactPill = true,
                        baseRotationY = -10f,
                        tilt = tilt,
                        onLaunchWithBounds = callbacks.onLaunchWithBounds,
                        onGravitySnap = callbacks.onGravitySnap,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (cfg.aiContextDockEnabled) {
            LiveAiContextDock(
                state = state,
                tilt = tilt,
                callbacks = callbacks,
            )
        }
    }
}

/**
 * Floating AI Context Dock showing smart time-bucket suggestions & instant drawer trigger.
 */
@Composable
fun LiveAiContextDock(
    state: LauncherUiState,
    tilt: Pair<Float, Float>,
    callbacks: LauncherHomeCallbacks,
    modifier: Modifier = Modifier,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val contextApps = remember(state.suggestedApps, state.dockApps, state.visibleApps) {
        (state.suggestedApps + state.dockApps + state.visibleApps)
            .distinctBy { it.packageName }
            .take(4)
    }

    SpecularGlassSurface(
        shape = RoundedCornerShape(24.dp),
        glassOpacity = cfg.glassOpacity,
        highlighted = state.focusGuardActive,
        tilt = tilt,
        modifier = modifier
            .fillMaxWidth()
            .spatial3DDepth(tilt = tilt, depthLayer = 0.85f, maxTiltDeg = 8f, parallaxDp = 7f)
            .testTag("live_ai_context_dock"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            IconButton(
                onClick = { callbacks.onOpenStudyGuard() },
                modifier = Modifier.testTag("ai_dock_focus_btn"),
            ) {
                Icon(
                    imageVector = if (state.focusGuardActive) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                    contentDescription = "AI Context & Focus",
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp),
                )
            }

            contextApps.forEach { app ->
                val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
                LauncherAppTile(
                    entry = app,
                    iconPackPackage = cfg.selectedIconPackPackage,
                    iconSize = (40f * cfg.iconScale).dp,
                    showLabel = false,
                    showNotificationDot = cfg.showNotificationDots && !shielded,
                    showUnreadCount = cfg.showUnreadCounts,
                    unreadCount = state.badgeCounts[app.packageName] ?: 0,
                    shieldedByFocus = shielded,
                    onClick = { callbacks.onLaunchWithBounds(app, Rect(), Offset.Zero) },
                    onLongClick = { callbacks.onGravitySnap(app, Offset.Zero) },
                    modifier = Modifier.weight(1f),
                )
            }

            IconButton(
                onClick = { callbacks.onOpenDrawer(false) },
                modifier = Modifier.testTag("ai_dock_drawer_btn"),
            ) {
                Icon(Icons.Rounded.Apps, contentDescription = "Open 3D Drawer", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/**
 * Shared 3D perspective app node used inside SpatialGlobeHomeLayout and AtomicMultiPlaneOrbitsLayout.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Orbital3DNodeTile(
    entry: LauncherAppEntry,
    iconPackPackage: String,
    unreadCount: Int,
    showLabel: Boolean,
    showNotificationDot: Boolean,
    showUnreadCount: Boolean,
    shieldedByFocus: Boolean,
    isAppLocked: Boolean,
    depthScale: Float,
    depthAlpha: Float,
    tilt: Pair<Float, Float>,
    onLaunchWithBounds: (LauncherAppEntry, Rect, Offset) -> Unit,
    onGravitySnap: (LauncherAppEntry, Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current.density
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "node_3d_press",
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(min = 56.dp, max = 76.dp)
            .heightIn(min = 48.dp)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                latestRect = Rect(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt())
                latestCenter = b.center
            }
            .graphicsLayer {
                cameraDistance = 12f * density
                val s = (depthScale * pressScale).coerceIn(0.55f, 1.25f)
                scaleX = s
                scaleY = s
                rotationX = (-tilt.first * 7f).coerceIn(-12f, 12f)
                rotationY = (tilt.second * 7f).coerceIn(-12f, 12f)
                alpha = if (shieldedByFocus) depthAlpha * 0.45f else depthAlpha
            }
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = palette.accent),
                onClick = { onLaunchWithBounds(entry, latestRect, latestCenter) },
                onLongClick = { onGravitySnap(entry, latestCenter) },
            )
            .padding(4.dp)
            .testTag("launcher_3d_node_${entry.packageName}"),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                shape = RoundedCornerShape(15.dp),
                color = CardDark.copy(alpha = 0.72f),
                border = BorderStroke(
                    width = if (unreadCount > 0) 1.3.dp else 0.8.dp,
                    color = if (unreadCount > 0) palette.accent.copy(alpha = 0.78f) else BorderSubtle,
                ),
                shadowElevation = (depthScale * 6f).dp,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.displayLabel,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp)),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(38.dp)
                            .background(MutedDark, RoundedCornerShape(11.dp)),
                    ) {
                        Text(
                            text = entry.displayLabel.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.accent,
                        )
                    }
                }
            }

            if (isAppLocked) {
                Surface(shape = CircleShape, color = VoidBlack, modifier = Modifier.size(14.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = palette.accent, modifier = Modifier.size(9.dp))
                    }
                }
            } else if (showNotificationDot && unreadCount > 0) {
                Surface(shape = CircleShape, color = palette.primary) {
                    if (showUnreadCount) {
                        Text(
                            text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            color = VoidBlack,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    } else {
                        Box(modifier = Modifier.size(7.dp))
                    }
                }
            }
        }

        if (showLabel) {
            Text(
                text = entry.displayLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = BodyFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 0.sp,
                ),
                color = TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
