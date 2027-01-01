package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.launcher.BackdropAtmosphereMode
import com.example.system.CapturedNotification
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin 3D projection, spherical Fibonacci lattice, Keplerian multi-plane rings,
 * and geodesic dome geometry powering VYOM's realistic 3D spatial worlds.
 */
object Launcher3DMath {
    data class Vec3(val x: Float, val y: Float, val z: Float)

    data class ProjectedPoint(
        val x: Float,
        val y: Float,
        val zNorm: Float,
        val scale: Float,
        val alpha: Float,
    )

    private const val GOLDEN_ANGLE = 2.3999632f

    fun rotatePitchYaw(v: Vec3, pitchRad: Float, yawRad: Float): Vec3 {
        val cy = cos(yawRad)
        val sy = sin(yawRad)
        val x1 = v.x * cy + v.z * sy
        val z1 = -v.x * sy + v.z * cy

        val cp = cos(pitchRad)
        val sp = sin(pitchRad)
        val y2 = v.y * cp - z1 * sp
        val z2 = v.y * sp + z1 * cp
        return Vec3(x1, y2, z2)
    }

    fun project(
        v: Vec3,
        cx: Float,
        cy: Float,
        radiusPx: Float,
        focalDist: Float = 2.85f,
    ): ProjectedPoint {
        val denom = (focalDist - v.z).coerceAtLeast(0.55f)
        val persp = focalDist / denom
        val px = cx + v.x * radiusPx * persp
        val py = cy + v.y * radiusPx * persp
        val zNorm = v.z.coerceIn(-1f, 1f)
        val scale = (0.62f + ((zNorm + 1f) * 0.5f) * 0.56f).coerceIn(0.56f, 1.22f)
        val alpha = (0.38f + ((zNorm + 1f) * 0.5f) * 0.62f).coerceIn(0.35f, 1f)
        return ProjectedPoint(px, py, zNorm, scale, alpha)
    }

    fun fibonacciSpherePoint(index: Int, total: Int): Vec3 {
        if (total <= 1) return Vec3(0f, 0f, 1f)
        val y = 1f - (index.toFloat() / (total - 1).toFloat()) * 2f
        val r = sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = GOLDEN_ANGLE * index
        return Vec3(cos(theta) * r, y * 0.92f, sin(theta) * r)
    }

    /**
     * Computes a 3D point on one of 3 inclined Keplerian atomic orbital planes.
     */
    fun keplerOrbitPoint(ringIndex: Int, angleRad: Float, radiusNorm: Float = 1f): Vec3 {
        val local = Vec3(cos(angleRad) * radiusNorm, 0f, sin(angleRad) * radiusNorm)
        return when (ringIndex % 3) {
            0 -> rotatePitchYaw(local, pitchRad = 0.56f, yawRad = 0.34f)
            1 -> rotatePitchYaw(local, pitchRad = -0.58f, yawRad = -0.42f)
            else -> rotatePitchYaw(local, pitchRad = 0.16f, yawRad = 0.85f)
        }
    }

    val icosahedronVertices: List<Vec3> by lazy {
        val phi = ((1f + sqrt(5f)) * 0.5f)
        val raw = listOf(
            Vec3(-1f, phi, 0f), Vec3(1f, phi, 0f), Vec3(-1f, -phi, 0f), Vec3(1f, -phi, 0f),
            Vec3(0f, -1f, phi), Vec3(0f, 1f, phi), Vec3(0f, -1f, -phi), Vec3(0f, 1f, -phi),
            Vec3(phi, 0f, -1f), Vec3(phi, 0f, 1f), Vec3(-phi, 0f, -1f), Vec3(-phi, 0f, 1f),
        )
        raw.map { v ->
            val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-4f)
            Vec3(v.x / len, v.y / len, v.z / len)
        }
    }

    val icosahedronEdges: List<Pair<Int, Int>> by lazy {
        val verts = icosahedronVertices
        buildList {
            for (i in verts.indices) {
                for (j in i + 1 until verts.size) {
                    val a = verts[i]
                    val b = verts[j]
                    val d = hypot((a.x - b.x).toDouble(), hypot((a.y - b.y).toDouble(), (a.z - b.z).toDouble())).toFloat()
                    if (d < 1.15f) add(i to j)
                }
            }
        }
    }

    /**
     * Gravity-warped coordinate displacement when the user drags across spacetime.
     */
    fun warpByGravity(
        pt: Offset,
        singularity: Offset?,
        strength: Float,
        radiusPx: Float = 260f,
    ): Offset {
        if (singularity == null || strength <= 0.01f) return pt
        val dx = singularity.x - pt.x
        val dy = singularity.y - pt.y
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        if (dist > radiusPx) return pt
        val falloff = (1f - dist / radiusPx)
        val pull = falloff * falloff * 38f * strength
        return Offset(pt.x + (dx / dist) * pull, pt.y + (dy / dist) * pull)
    }
}

private data class StarSeed(
    val vec: Launcher3DMath.Vec3,
    val sizeDp: Float,
    val phase: Float,
)

@Composable
fun SpatialAtmosphereCanvas(
    atmosphere: BackdropAtmosphereMode,
    tilt: Pair<Float, Float>,
    touchPoint: Offset?,
    touchIntensity: Float,
    spacetimeWarpEnabled: Boolean,
    focusGuardActive: Boolean,
    batteryPercent: Int,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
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

    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase = (phase + dt) % 628.318f
                }
                lastNanos = now
            }
        }
    }

    val stars = remember {
        val rng = Random(4207)
        List(70) {
            val theta = rng.nextFloat() * 2f * PI.toFloat()
            val phi = acos(1f - 2f * rng.nextFloat())
            val r = 0.45f + rng.nextFloat() * 0.65f
            StarSeed(
                vec = Launcher3DMath.Vec3(
                    x = sin(phi) * cos(theta) * r,
                    y = cos(phi) * r,
                    z = sin(phi) * sin(theta) * r,
                ),
                sizeDp = 1.2f + rng.nextFloat() * 2.2f,
                phase = rng.nextFloat() * 6.28f,
            )
        }
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val pitchRad = tilt.first * 0.28f
        val yawRad = tilt.second * 0.34f + phase * 0.055f

        when (atmosphere) {
            BackdropAtmosphereMode.NEURAL_STARFIELD -> {
                val projected = ArrayList<Offset>(stars.size)
                val zNorms = FloatArray(stars.size)
                val radiusPx = size.minDimension * 0.62f
                stars.forEachIndexed { idx, s ->
                    val rot = Launcher3DMath.rotatePitchYaw(s.vec, pitchRad, yawRad)
                    val p = Launcher3DMath.project(rot, cx, cy, radiusPx, focalDist = 2.4f)
                    val warped = if (spacetimeWarpEnabled) {
                        Launcher3DMath.warpByGravity(Offset(p.x, p.y), touchPoint, touchIntensity, radiusPx = 300f)
                    } else {
                        Offset(p.x, p.y)
                    }
                    projected.add(warped)
                    zNorms[idx] = p.zNorm
                }

                // Synaptic neural mesh lines between nearby projected stars in front hemisphere
                val linkDist = size.minDimension * 0.21f
                for (i in projected.indices) {
                    if (zNorms[i] < -0.25f) continue
                    val a = projected[i]
                    for (j in i + 1 until projected.size) {
                        if (zNorms[j] < -0.25f) continue
                        val b = projected[j]
                        val d = hypot(a.x - b.x, a.y - b.y)
                        if (d < linkDist) {
                            val linkAlpha = ((1f - d / linkDist) * 0.22f * ((zNorms[i] + 1f) * 0.5f)).coerceIn(0f, 0.28f)
                            drawLine(
                                color = palette.accent.copy(alpha = linkAlpha),
                                start = a,
                                end = b,
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }
                }

                stars.forEachIndexed { idx, s ->
                    val pt = projected[idx]
                    val zFactor = ((zNorms[idx] + 1f) * 0.5f).coerceIn(0.15f, 1f)
                    val twinkle = 0.65f + 0.35f * sin(phase * 1.8f + s.phase)
                    drawCircle(
                        color = if (idx % 3 == 0) palette.accent.copy(alpha = 0.72f * zFactor * twinkle)
                        else Color.White.copy(alpha = 0.55f * zFactor * twinkle),
                        radius = (s.sizeDp * (0.6f + zFactor * 0.8f)).dp.toPx(),
                        center = pt,
                    )
                }
            }

            BackdropAtmosphereMode.CYBER_HORIZON_GRID -> {
                val horizonY = h * (0.44f + tilt.first * 0.08f)
                val horizonTiltPx = tilt.second * 64f
                // Horizon glow
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.primary.copy(alpha = 0.16f),
                            palette.accent.copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                        startY = horizonY - h * 0.18f,
                        endY = h,
                    ),
                )

                val cols = 10
                val vanishX = cx + tilt.second * w * 0.16f
                // Radiating perspective meridian lines
                for (i in -cols..cols) {
                    val bottomX = cx + i * (w * 0.14f)
                    val startPt = Offset(vanishX + i * 6f, horizonY - horizonTiltPx * (i / cols.toFloat()) * 0.35f)
                    val endPt = if (spacetimeWarpEnabled) {
                        Launcher3DMath.warpByGravity(Offset(bottomX, h), touchPoint, touchIntensity, 340f)
                    } else {
                        Offset(bottomX, h)
                    }
                    drawLine(
                        color = palette.accent.copy(alpha = 0.24f),
                        start = startPt,
                        end = endPt,
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                // Perspective horizon depth rings moving forward in Z
                val rows = 12
                val zScroll = (phase * 0.45f) % 1f
                for (r in 0 until rows) {
                    val norm = ((r + zScroll) / rows.toFloat()).coerceIn(0.02f, 1f)
                    val expZ = norm * norm
                    val y = horizonY + expZ * (h - horizonY)
                    val path = Path()
                    val steps = 22
                    for (s in 0..steps) {
                        val u = s / steps.toFloat()
                        val rawX = u * w
                        val wave = sin(u * 8f + phase * 1.4f + r * 0.6f) * (10f * expZ)
                        val pt = if (spacetimeWarpEnabled) {
                            Launcher3DMath.warpByGravity(Offset(rawX, y + wave), touchPoint, touchIntensity, 280f)
                        } else {
                            Offset(rawX, y + wave)
                        }
                        if (s == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    drawPath(
                        path = path,
                        color = palette.primary.copy(alpha = (0.10f + expZ * 0.32f).coerceIn(0.06f, 0.42f)),
                        style = Stroke(width = (0.8f + expZ * 1.1f).dp.toPx()),
                    )
                }
            }

            BackdropAtmosphereMode.OBSIDIAN_VOLUMETRIC -> {
                val beamApex = Offset(cx + tilt.second * w * 0.25f, -h * 0.08f)
                val beamRight = Offset(cx + w * (0.28f - tilt.second * 0.14f), h * 0.92f)
                val beamLeft = Offset(cx - w * (0.24f + tilt.second * 0.14f), h * 0.88f)
                val cone = Path().apply {
                    moveTo(beamApex.x, beamApex.y)
                    lineTo(beamRight.x, beamRight.y)
                    lineTo(beamLeft.x, beamLeft.y)
                    close()
                }
                drawPath(
                    path = cone,
                    brush = Brush.verticalGradient(
                        listOf(
                            palette.accent.copy(alpha = 0.16f),
                            palette.primary.copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            palette.primary.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        center = Offset(cx + tilt.second * 90f, cy * 0.82f + tilt.first * 70f),
                        radius = size.minDimension * 0.65f,
                    ),
                    radius = size.minDimension * 0.65f,
                    center = Offset(cx + tilt.second * 90f, cy * 0.82f + tilt.first * 70f),
                )
            }

            BackdropAtmosphereMode.DYNAMIC_AURORA -> {
                val batFactor = if (batteryPercent >= 0) (batteryPercent / 100f).coerceIn(0.25f, 1f) else 0.7f
                val circadianHueShift = when (hour) {
                    in 5..11 -> palette.accent
                    in 12..17 -> palette.primary
                    else -> palette.mid
                }
                val speed = if (focusGuardActive) 0.55f else (0.85f + batFactor * 0.45f)
                for (band in 0 until 3) {
                    val baseY = h * (0.24f + band * 0.16f) + tilt.first * 38f * (band + 1)
                    val auroraPath = Path()
                    val steps = 28
                    for (i in 0..steps) {
                        val u = i / steps.toFloat()
                        val x = u * w
                        val y = baseY +
                            sin(u * 4.5f + phase * speed + band * 1.4f) * (36.dp.toPx() * (1f + band * 0.18f)) +
                            cos(u * 2.2f - phase * speed * 0.7f) * 18.dp.toPx()
                        val pt = if (spacetimeWarpEnabled) {
                            Launcher3DMath.warpByGravity(Offset(x, y), touchPoint, touchIntensity, 260f)
                        } else {
                            Offset(x, y)
                        }
                        if (i == 0) auroraPath.moveTo(pt.x, pt.y) else auroraPath.lineTo(pt.x, pt.y)
                    }
                    val ribbonColor = when (band) {
                        0 -> circadianHueShift.copy(alpha = 0.28f)
                        1 -> palette.accent.copy(alpha = 0.22f)
                        else -> palette.primary.copy(alpha = 0.18f)
                    }
                    drawPath(
                        path = auroraPath,
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, ribbonColor, Color.Transparent),
                        ),
                        style = Stroke(width = (34f - band * 6f).dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // Interactive Spacetime Gravity Lattice near active finger
        if (spacetimeWarpEnabled && touchPoint != null && touchIntensity > 0.04f) {
            val gridR = 230.dp.toPx()
            val step = 34.dp.toPx()
            val minX = (touchPoint.x - gridR).coerceAtLeast(0f)
            val maxX = (touchPoint.x + gridR).coerceAtMost(w)
            val minY = (touchPoint.y - gridR).coerceAtLeast(0f)
            val maxY = (touchPoint.y + gridR).coerceAtMost(h)

            var gx = minX
            while (gx <= maxX) {
                val p1 = Launcher3DMath.warpByGravity(Offset(gx, minY), touchPoint, touchIntensity, gridR)
                val pMid = Launcher3DMath.warpByGravity(Offset(gx, touchPoint.y), touchPoint, touchIntensity, gridR)
                val p2 = Launcher3DMath.warpByGravity(Offset(gx, maxY), touchPoint, touchIntensity, gridR)
                val vPath = Path().apply {
                    moveTo(p1.x, p1.y)
                    quadraticTo(pMid.x, pMid.y, p2.x, p2.y)
                }
                drawPath(
                    path = vPath,
                    color = palette.accent.copy(alpha = 0.22f * touchIntensity),
                    style = Stroke(width = 1.dp.toPx()),
                )
                gx += step
            }
            var gy = minY
            while (gy <= maxY) {
                val p1 = Launcher3DMath.warpByGravity(Offset(minX, gy), touchPoint, touchIntensity, gridR)
                val pMid = Launcher3DMath.warpByGravity(Offset(touchPoint.x, gy), touchPoint, touchIntensity, gridR)
                val p2 = Launcher3DMath.warpByGravity(Offset(maxX, gy), touchPoint, touchIntensity, gridR)
                val hPath = Path().apply {
                    moveTo(p1.x, p1.y)
                    quadraticTo(pMid.x, pMid.y, p2.x, p2.y)
                }
                drawPath(
                    path = hPath,
                    color = palette.primary.copy(alpha = 0.22f * touchIntensity),
                    style = Stroke(width = 1.dp.toPx()),
                )
                gy += step
            }
        }
    }
}

/**
 * 3D Geodesic Focus Shield Dome enclosing the central workspace when Study Guard is active.
 */
@Composable
fun FocusShieldDomeOverlay(
    active: Boolean,
    enabled: Boolean,
    tilt: Pair<Float, Float>,
    modifier: Modifier = Modifier,
) {
    if (!active || !enabled) return
    val palette = LocalOrbPalette.current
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

    var rotAngle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    rotAngle = (rotAngle + dt * 0.24f) % (2f * PI.toFloat())
                }
                lastNanos = now
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.49f
        val domeRadius = size.minDimension * 0.44f
        val pitch = 0.25f + tilt.first * 0.25f
        val yaw = rotAngle + tilt.second * 0.35f

        val projected = Launcher3DMath.icosahedronVertices.map { v ->
            val rotated = Launcher3DMath.rotatePitchYaw(v, pitch, yaw)
            Launcher3DMath.project(rotated, cx, cy, domeRadius, focalDist = 3.2f)
        }

        Launcher3DMath.icosahedronEdges.forEach { (i, j) ->
            val a = projected[i]
            val b = projected[j]
            val avgZ = (a.zNorm + b.zNorm) * 0.5f
            val front = avgZ > 0f
            drawLine(
                color = (if (front) palette.accent else palette.primary).copy(alpha = if (front) 0.30f else 0.10f),
                start = Offset(a.x, a.y),
                end = Offset(b.x, b.y),
                strokeWidth = if (front) 1.3.dp.toPx() else 0.8.dp.toPx(),
                pathEffect = if (front) null else PathEffect.dashPathEffect(floatArrayOf(6f, 8f)),
            )
        }

        projected.forEach { pt ->
            if (pt.zNorm > 0.05f) {
                drawCircle(
                    color = palette.accent.copy(alpha = 0.45f * pt.zNorm),
                    radius = 2.6.dp.toPx(),
                    center = Offset(pt.x, pt.y),
                )
            }
        }
    }
}

/**
 * Interactive 3D Orbiting Notification Comets: live alerts race along inclined orbital paths with
 * glowing photon tails. Tap a comet to preview/reply or flick outward to dismiss it in 3D space.
 */
@Composable
fun NotificationCometsOverlay(
    notifications: List<CapturedNotification>,
    enabled: Boolean,
    tilt: Pair<Float, Float>,
    onTapNotification: (CapturedNotification) -> Unit,
    onDismissNotification: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = remember(notifications) { notifications.take(3) }
    if (!enabled || active.isEmpty()) return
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

    var orbitPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    orbitPhase = (orbitPhase + dt * 0.42f) % (2f * PI.toFloat())
                }
                lastNanos = now
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("notification_comets_overlay"),
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val cx = wPx * 0.5f
        val cy = hPx * 0.48f
        val orbitRadius = kotlin.math.min(wPx, hPx) * 0.36f

        val cometPositions = active.mapIndexed { idx, notif ->
            val angle = orbitPhase * (if (idx % 2 == 0) 1f else -0.82f) + idx * 2.09f
            val vec = Launcher3DMath.keplerOrbitPoint(idx, angle, radiusNorm = 0.96f)
            val tilted = Launcher3DMath.rotatePitchYaw(vec, tilt.first * 0.25f, tilt.second * 0.25f)
            val proj = Launcher3DMath.project(tilted, cx, cy, orbitRadius)
            Triple(notif, angle, proj)
        }

        // Photon comet tails Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            cometPositions.forEachIndexed { idx, (_, baseAngle, head) ->
                val dir = if (idx % 2 == 0) 1f else -1f
                var prev = Offset(head.x, head.y)
                for (step in 1..10) {
                    val tAngle = baseAngle - dir * step * 0.09f
                    val tVec = Launcher3DMath.keplerOrbitPoint(idx, tAngle, radiusNorm = 0.96f)
                    val tTilted = Launcher3DMath.rotatePitchYaw(tVec, tilt.first * 0.25f, tilt.second * 0.25f)
                    val tProj = Launcher3DMath.project(tTilted, cx, cy, orbitRadius)
                    val cur = Offset(tProj.x, tProj.y)
                    val tailAlpha = ((1f - step / 11f) * 0.58f * head.alpha).coerceIn(0.04f, 0.65f)
                    drawLine(
                        color = palette.accent.copy(alpha = tailAlpha),
                        start = prev,
                        end = cur,
                        strokeWidth = ((1f - step / 11f) * 4.5f * head.scale).dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    prev = cur
                }
            }
        }

        // Interactive comet head pills
        cometPositions.forEach { (notif, _, proj) ->
            var flickAccum by remember(notif.key) { mutableStateOf(Offset.Zero) }
            val pillHalfW = (76f * density).roundToInt()
            val pillHalfH = (24f * density).roundToInt()
            Surface(
                shape = CircleShape,
                color = CardDark.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                shadowElevation = (6f * proj.scale).dp,
                modifier = Modifier
                    .zIndex(if (proj.zNorm > 0f) 4f else 0.6f)
                    .offset {
                        IntOffset(
                            (proj.x - pillHalfW).roundToInt().coerceIn(8, (wPx - pillHalfW * 2 - 8).toInt().coerceAtLeast(8)),
                            (proj.y - pillHalfH).roundToInt().coerceIn(8, (hPx - pillHalfH * 2 - 8).toInt().coerceAtLeast(8)),
                        )
                    }
                    .graphicsLayer {
                        cameraDistance = 12f * density
                        scaleX = proj.scale.coerceIn(0.75f, 1.08f)
                        scaleY = proj.scale.coerceIn(0.75f, 1.08f)
                        alpha = proj.alpha.coerceIn(0.48f, 1f)
                    }
                    .widthIn(max = 152.dp)
                    .heightIn(min = 48.dp)
                    .pointerInput(notif.key) {
                        detectDragGestures(
                            onDragStart = { flickAccum = Offset.Zero },
                            onDragEnd = {
                                if (hypot(flickAccum.x, flickAccum.y) > 65f) {
                                    onDismissNotification(notif.key)
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                flickAccum += dragAmount
                            },
                        )
                    }
                    .clip(CircleShape)
                    .clickable { onTapNotification(notif) }
                    .testTag("notification_comet_${notif.key}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = notif.title.ifBlank { notif.appLabel },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss comet",
                        tint = TextMuted,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}
