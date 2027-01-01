package com.example.launcher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherUiState
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Interactive 3D Holo Sphere App Drawer view.
 * Clusters apps into clean 24-node interactive 3D Fibonacci spheres and auto-rotates the top
 * fuzzy search result toward the front focal plane.
 */
@Composable
fun HoloSphereDrawerContent(
    apps: List<LauncherAppEntry>,
    searchQuery: String,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPress: (LauncherAppEntry) -> Unit,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current.density

    val clusterSize = 24
    val clusterCount = ((apps.size + clusterSize - 1) / clusterSize).coerceAtLeast(1)
    var clusterIndex by remember(apps.size, searchQuery) { mutableIntStateOf(0) }
    val safeCluster = clusterIndex.coerceIn(0, clusterCount - 1)
    val clusterApps = remember(apps, safeCluster) {
        apps.drop(safeCluster * clusterSize).take(clusterSize)
    }

    var targetYaw by remember { mutableFloatStateOf(0f) }
    var targetPitch by remember { mutableFloatStateOf(0f) }
    var manualSpinning by remember { mutableStateOf(false) }

    // Smoothly bring the first filtered match toward the front when searching
    LaunchedEffect(searchQuery, clusterApps.firstOrNull()?.packageName) {
        if (searchQuery.isNotBlank() && clusterApps.isNotEmpty()) {
            val pt = Launcher3DMath.fibonacciSpherePoint(0, clusterApps.size)
            targetYaw = -atan2(pt.x, pt.z)
            targetPitch = pt.y * 0.6f
        }
    }

    val yawAnim by animateFloatAsState(
        targetValue = targetYaw,
        animationSpec = spring(stiffness = 180f, dampingRatio = 0.78f),
        label = "drawer_sphere_yaw",
    )
    val pitchAnim by animateFloatAsState(
        targetValue = targetPitch,
        animationSpec = spring(stiffness = 180f, dampingRatio = 0.78f),
        label = "drawer_sphere_pitch",
    )

    var idleYaw by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(manualSpinning, searchQuery) {
        if (manualSpinning || searchQuery.isNotBlank()) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    idleYaw = (idleYaw + dt * 0.16f) % (2f * PI.toFloat())
                }
                lastNanos = now
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { manualSpinning = true },
                    onDragEnd = { manualSpinning = false },
                    onDragCancel = { manualSpinning = false },
                    onDrag = { change, drag ->
                        change.consume()
                        targetYaw += (drag.x / size.width.coerceAtLeast(1)) * 3.2f
                        targetPitch = (targetPitch - (drag.y / size.height.coerceAtLeast(1)) * 2.5f).coerceIn(-1.1f, 1.1f)
                    },
                )
            }
            .testTag("drawer_holo_sphere"),
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val cx = wPx * 0.5f
        val cy = hPx * 0.48f
        val sphereRadius = min(wPx, hPx) * 0.39f
        val effYaw = yawAnim + if (searchQuery.isBlank()) idleYaw else 0f
        val effPitch = pitchAnim

        // Wireframe meridians
        Canvas(modifier = Modifier.fillMaxSize().zIndex(0.2f)) {
            listOf(-0.55f, 0f, 0.55f).forEach { ly ->
                val rLat = kotlin.math.sqrt((1f - ly * ly).coerceAtLeast(0f))
                val path = Path()
                val steps = 32
                for (s in 0..steps) {
                    val a = (s / steps.toFloat()) * 2f * PI.toFloat()
                    val rot = Launcher3DMath.rotatePitchYaw(
                        Launcher3DMath.Vec3(cos(a) * rLat, ly * 0.92f, sin(a) * rLat),
                        effPitch,
                        effYaw,
                    )
                    val pt = Launcher3DMath.project(rot, cx, cy, sphereRadius, 2.75f)
                    if (s == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                drawPath(path, palette.accent.copy(alpha = 0.16f), style = Stroke(width = 1.dp.toPx()))
            }
        }

        val nodeHalfPx = (32f * density).roundToInt()
        clusterApps.forEachIndexed { idx, app ->
            val vec = Launcher3DMath.fibonacciSpherePoint(idx, clusterApps.size)
            val rot = Launcher3DMath.rotatePitchYaw(vec, effPitch, effYaw)
            val proj = Launcher3DMath.project(rot, cx, cy, sphereRadius, 2.75f)
            val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
            val unread = state.badgeCounts[app.packageName] ?: 0
            Orbital3DNodeTile(
                entry = app,
                iconPackPackage = cfg.selectedIconPackPackage,
                unreadCount = unread,
                showLabel = proj.zNorm > -0.15f,
                showNotificationDot = cfg.showNotificationDots && !shielded,
                showUnreadCount = cfg.showUnreadCounts,
                shieldedByFocus = shielded,
                isAppLocked = app.packageName in lockedPackages,
                depthScale = proj.scale,
                depthAlpha = proj.alpha,
                tilt = 0f to 0f,
                onLaunchWithBounds = { a, _, _ -> onLaunchApp(a) },
                onGravitySnap = { a, _ -> onLongPress(a) },
                modifier = Modifier
                    .zIndex(if (proj.zNorm >= 0f) 2.5f + proj.zNorm else 0.5f + (proj.zNorm + 1f) * 0.5f)
                    .offset {
                        IntOffset((proj.x - nodeHalfPx).roundToInt(), (proj.y - nodeHalfPx).roundToInt())
                    },
            )
        }

        if (clusterCount > 1) {
            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .zIndex(5f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { clusterIndex = (safeCluster - 1 + clusterCount) % clusterCount }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous Sphere", tint = palette.accent)
                    }
                    Text(
                        text = "SPHERE ${safeCluster + 1}/$clusterCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                        color = palette.accent,
                    )
                    IconButton(onClick = { clusterIndex = (safeCluster + 1) % clusterCount }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next Sphere", tint = palette.accent)
                    }
                }
            }
        }
    }
}

/**
 * Interactive 3D Twin DNA Helix App Drawer view.
 * Vertical drag twists and scrolls the 3D double-helix strand with base-pair energy rungs.
 */
@Composable
fun DnaHelixDrawerContent(
    apps: List<LauncherAppEntry>,
    state: LauncherUiState,
    lockedPackages: Set<String>,
    onLaunchApp: (LauncherAppEntry) -> Unit,
    onLongPress: (LauncherAppEntry) -> Unit,
) {
    val cfg = state.config
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current.density

    var scrollIndexOffset by remember(apps.size) { mutableFloatStateOf(0f) }
    var velScroll by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    val maxScroll = (apps.size - 4).coerceAtLeast(0).toFloat()
    LaunchedEffect(dragging, maxScroll) {
        if (dragging) return@LaunchedEffect
        var lastNanos = 0L
        while (abs(velScroll) > 0.02f) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    scrollIndexOffset = (scrollIndexOffset + velScroll * dt).coerceIn(0f, maxScroll)
                    velScroll *= 0.92f
                }
                lastNanos = now
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(maxScroll) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onDrag = { change, drag ->
                        change.consume()
                        val deltaIdx = (-drag.y / (62f * density))
                        scrollIndexOffset = (scrollIndexOffset + deltaIdx).coerceIn(0f, maxScroll)
                        velScroll = deltaIdx * 16f
                    },
                )
            }
            .testTag("drawer_dna_helix"),
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val cx = wPx * 0.5f
        val cy = hPx * 0.5f
        val helixRadius = min(wPx, hPx) * 0.34f
        val verticalPitchPx = 58f * density

        val visibleIndices = apps.indices.filter { idx ->
            val relY = (idx - scrollIndexOffset - 3.5f) * verticalPitchPx
            abs(relY) <= hPx * 0.58f
        }

        val projectedMap = visibleIndices.associateWith { idx ->
            val relIdx = idx - scrollIndexOffset - 3.5f
            val theta = idx * 0.62f + scrollIndexOffset * 0.42f + (if (idx % 2 == 1) PI.toFloat() else 0f)
            val vx = cos(theta) * 0.85f
            val vz = sin(theta) * 0.85f
            val vy = (relIdx * verticalPitchPx) / helixRadius.coerceAtLeast(1f)
            Launcher3DMath.project(
                v = Launcher3DMath.Vec3(vx, vy, vz),
                cx = cx,
                cy = cy,
                radiusPx = helixRadius,
                focalDist = 2.9f,
            )
        }

        // Draw DNA backbone curves & paired rungs
        Canvas(modifier = Modifier.fillMaxSize().zIndex(0.3f)) {
            for (i in visibleIndices) {
                val pA = projectedMap[i] ?: continue
                val pB = projectedMap[i + 1]
                if (pB != null && i % 2 == 0) {
                    drawLine(
                        color = palette.primary.copy(alpha = 0.24f),
                        start = Offset(pA.x, pA.y),
                        end = Offset(pB.x, pB.y),
                        strokeWidth = 1.4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                val pNextSameStrand = projectedMap[i + 2]
                if (pNextSameStrand != null) {
                    drawLine(
                        color = palette.accent.copy(alpha = 0.30f * ((pA.alpha + pNextSameStrand.alpha) * 0.5f)),
                        start = Offset(pA.x, pA.y),
                        end = Offset(pNextSameStrand.x, pNextSameStrand.y),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        val nodeHalfPx = (32f * density).roundToInt()
        visibleIndices.forEach { idx ->
            val app = apps[idx]
            val proj = projectedMap[idx] ?: return@forEach
            val shielded = state.focusGuardActive && cfg.focusShieldEnabled && app.isDistracting
            val unread = state.badgeCounts[app.packageName] ?: 0
            Orbital3DNodeTile(
                entry = app,
                iconPackPackage = cfg.selectedIconPackPackage,
                unreadCount = unread,
                showLabel = proj.zNorm > -0.25f,
                showNotificationDot = cfg.showNotificationDots && !shielded,
                showUnreadCount = cfg.showUnreadCounts,
                shieldedByFocus = shielded,
                isAppLocked = app.packageName in lockedPackages,
                depthScale = proj.scale,
                depthAlpha = proj.alpha,
                tilt = 0f to 0f,
                onLaunchWithBounds = { a, _, _ -> onLaunchApp(a) },
                onGravitySnap = { a, _ -> onLongPress(a) },
                modifier = Modifier
                    .zIndex(if (proj.zNorm >= 0f) 2.5f + proj.zNorm else 0.5f + (proj.zNorm + 1f) * 0.5f)
                    .offset {
                        IntOffset((proj.x - nodeHalfPx).roundToInt(), (proj.y - nodeHalfPx).roundToInt())
                    },
            )
        }

        Surface(
            shape = CircleShape,
            color = palette.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.32f)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .heightIn(min = 24.dp)
                .zIndex(5f),
        ) {
            Text(
                text = "3D DNA HELIX · SCROLL",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp),
                color = palette.accent,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
