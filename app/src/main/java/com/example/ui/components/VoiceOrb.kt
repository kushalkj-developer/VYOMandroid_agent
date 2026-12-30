package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min as minDp
import com.example.R
import com.example.system.HudVisualPulse
import com.example.ui.theme.LocalOrbPalette
import com.example.voice.TargetFps
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val PERSPECTIVE_F = 3.2f
private val LATITUDES = floatArrayOf(-75f, -50f, -25f, 0f, 25f, 50f, 75f)
private const val MERIDIAN_COUNT = 8
private const val MAX_SPARKS = 72
private const val RING_SEGMENTS = 64

private data class EnergySpike(
    val angle: Float,
    val phase: Float,
    val speed: Float,
    val width: Float,
)

private class DustParticle(
    val ux: Float,
    val uz: Float,
    val vx: Float,
    val vy: Float,
    val vz: Float,
    val radius: Float,
    var angle: Float,
    val speed: Float,
    val size: Float,
    val phase: Float,
    val twinkle: Float,
)

private class SparkParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
)

private data class OrbitRingSpec(
    val radiusFactor: Float,
    val tiltXDeg: Float,
    val tiltYDeg: Float,
    val baseDurationSec: Float,
    val reverse: Boolean,
    val strokeDp: Float,
    val dashed: Boolean,
    val styleIndex: Int,
)

private val ORBIT_RINGS = listOf(
    OrbitRingSpec(0.34f, 65f, 15f, 18f, false, 2.6f, false, 0),
    OrbitRingSpec(0.40f, -45f, 30f, 12f, true, 1.8f, true, 1),
    OrbitRingSpec(0.46f, 10f, 80f, 24f, false, 1.2f, false, 2),
)

private fun createSpikes(count: Int, seed: Int = 42): List<EnergySpike> {
    val rng = Random(seed)
    return List(count) { i ->
        EnergySpike(
            angle = (i.toFloat() / count) * (2f * PI.toFloat()) + (rng.nextFloat() - 0.5f) * 0.24f,
            phase = rng.nextFloat() * 2f * PI.toFloat(),
            speed = 0.5f + rng.nextFloat() * 1.1f,
            width = 0.8f + rng.nextFloat() * 1.8f,
        )
    }
}

private fun createDust(count: Int, seed: Int = 108): List<DustParticle> {
    val rng = Random(seed)
    return List(count) {
        val a = rng.nextFloat() * 2f * PI.toFloat()
        val b = (rng.nextFloat() - 0.5f) * 1.4f
        val nb = sin(b)
        val ux = -sin(a)
        val uz = cos(a)
        val vx = nb * uz
        val vy = -cos(b)
        val vz = nb * ux
        val extraRadius = if (rng.nextFloat() < 0.15f) 0.4f else 0f
        DustParticle(
            ux = ux,
            uz = uz,
            vx = vx,
            vy = vy,
            vz = vz,
            radius = 0.6f + rng.nextFloat() * 0.9f + extraRadius,
            angle = rng.nextFloat() * 2f * PI.toFloat(),
            speed = 0.15f + rng.nextFloat() * 0.45f,
            size = 3.2f + rng.nextFloat() * 4.5f,
            phase = rng.nextFloat() * 2f * PI.toFloat(),
            twinkle = 1.5f + rng.nextFloat() * 3.5f,
        )
    }
}

/** Pre-rendered 48x48 radial glow sprite tinted to the active OrbPalette. */
private fun createGlowSprite(
    innerArgb: Int,
    midArgb: Int,
    outerArgb: Int,
    sizePx: Int = 48,
): ImageBitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val r = sizePx / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            r,
            r,
            r,
            intArrayOf(
                innerArgb,
                midArgb,
                outerArgb,
                outerArgb and 0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.30f, 0.70f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(r, r, r, paint)
    return bmp.asImageBitmap()
}

private fun argbWithAlpha(rgb: Int, alpha: Float): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt() shl 24
    return a or (rgb and 0x00FFFFFF)
}

/**
 * High-performance J.A.R.V.I.S VoiceOrb Canvas stack:
 * - Responsive BoxWithConstraints sizing so it never overflows vertically or horizontally
 * - Zero per-frame Brush/Offset/Triple allocations in particle, wireframe, spike, and ring loops
 * - Pre-rendered ImageBitmap glow sprite blitted with Compose BlendMode.Plus
 * - Supports 60 FPS native vsync and 30 FPS power-saving cadence + High/Lite detail mode
 */
@Composable
fun VoiceOrb(
    isListening: Boolean,
    audioLevelProvider: () -> Float,
    targetFps: TargetFps,
    highDetail: Boolean,
    modifier: Modifier = Modifier,
    calmMode: Boolean = false,
    visualPulse: HudVisualPulse = HudVisualPulse.NONE,
    stealthWhisperMode: Boolean = false,
) {
    val palette = LocalOrbPalette.current
    val latestPalette = rememberUpdatedState(palette)
    val latestListening = rememberUpdatedState(isListening)
    val latestAudioProvider = rememberUpdatedState(audioLevelProvider)
    val latestTargetFps = rememberUpdatedState(targetFps)
    val latestHighDetail = rememberUpdatedState(highDetail)
    val latestCalmMode = rememberUpdatedState(calmMode)
    val latestVisualPulse = rememberUpdatedState(visualPulse)
    val latestWhisperMode = rememberUpdatedState(stealthWhisperMode)
    val pulseStartTime = remember { mutableFloatStateOf(0f) }
    val lastPulseKind = remember { androidx.compose.runtime.mutableStateOf(HudVisualPulse.NONE) }
    val cdOrb = stringResource(R.string.cd_voice_orb)

    val dustCount = if (highDetail) 72 else 38
    val spikeCount = if (highDetail) 26 else 14
    val sphereSegments = if (highDetail) 36 else 24

    val spikes = remember(spikeCount) { createSpikes(spikeCount) }
    val dust = remember(dustCount) { createDust(dustCount) }
    val sparks = remember { ArrayList<SparkParticle>(MAX_SPARKS) }
    val sparkRng = remember { Random(777) }

    val glowSprite = remember(
        palette.spriteInnerArgb,
        palette.spriteMidArgb,
        palette.spriteOuterArgb,
    ) {
        createGlowSprite(
            innerArgb = palette.spriteInnerArgb,
            midArgb = palette.spriteMidArgb,
            outerArgb = palette.spriteOuterArgb,
            sizePx = 48,
        )
    }
    val spriteSize = remember { IntSize(48, 48) }

    val linePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }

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

    val ringAngles = remember { FloatArray(ORBIT_RINGS.size) { i -> i * 2.1f } }
    val sphereRy = remember { mutableFloatStateOf(0.6f) }
    val coreScale = remember { mutableFloatStateOf(1f) }
    val elapsedTime = remember { mutableFloatStateOf(0f) }
    val lastBaseSize = remember { mutableFloatStateOf(500f) }
    val frameTick = remember { mutableLongStateOf(0L) }

    LaunchedEffect(dust, isResumed) {
        if (!isResumed) return@LaunchedEffect
        val startNanos = withFrameNanos { it }
        var lastTickNanos = startNanos
        var lastDrawNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val minInterval = if (latestTargetFps.value == TargetFps.FPS_30) 31_000_000L else 0L
                if (minInterval > 0L && now - lastDrawNanos < minInterval) {
                    return@withFrameNanos
                }
                lastDrawNanos = now

                val dt = min(0.05f, (now - lastTickNanos) / 1_000_000_000f).coerceAtLeast(0f)
                lastTickNanos = now
                val t = (now - startNanos) / 1_000_000_000f
                val listening = latestListening.value
                val lvl = latestAudioProvider.value().coerceIn(0f, 100f) / 100f

                val calm = latestCalmMode.value && !listening
                val sphereSpeed = when {
                    listening -> 0.9f + lvl * 1.8f
                    calm -> 0.14f
                    else -> 0.35f
                }
                sphereRy.floatValue += dt * sphereSpeed

                val targetScale = if (listening) 1f + lvl else 1f
                coreScale.floatValue += (targetScale - coreScale.floatValue) * min(1f, dt * 7f)

                val speedMult = when {
                    listening -> 3f
                    calm -> 0.38f
                    else -> 1f
                }
                for (i in ORBIT_RINGS.indices) {
                    val spec = ORBIT_RINGS[i]
                    val dir = if (spec.reverse) -1f else 1f
                    ringAngles[i] += dt * (2f * PI.toFloat() / spec.baseDurationSec) * speedMult * dir
                }

                val dustMult = when {
                    listening -> 2f
                    calm -> 0.4f
                    else -> 1f
                }
                for (i in dust.indices) {
                    dust[i].angle += dt * dust[i].speed * dustMult
                }

                val base = lastBaseSize.floatValue
                if (listening && lvl > 0.55f) {
                    val prob = (lvl - 0.55f) * 1.2f
                    val spawn = if (sparkRng.nextFloat() < prob) 1 + floor(sparkRng.nextFloat() * 2f).toInt() else 0
                    for (s in 0 until spawn) {
                        if (sparks.size >= MAX_SPARKS) break
                        val a = sparkRng.nextFloat() * 2f * PI.toFloat()
                        val v = base * (0.3f + sparkRng.nextFloat() * 0.5f)
                        sparks.add(
                            SparkParticle(
                                x = cos(a) * base * 0.04f,
                                y = sin(a) * base * 0.04f,
                                vx = cos(a) * v,
                                vy = sin(a) * v,
                                life = 0.5f + sparkRng.nextFloat() * 0.4f,
                                maxLife = 0.9f,
                            ),
                        )
                    }
                }
                var idx = sparks.size - 1
                while (idx >= 0) {
                    val sp = sparks[idx]
                    sp.life -= dt
                    if (sp.life <= 0f) {
                        sparks.removeAt(idx)
                    } else {
                        sp.x += sp.vx * dt
                        sp.y += sp.vy * dt
                        sp.vx *= 0.985f
                        sp.vy *= 0.985f
                    }
                    idx -= 1
                }

                elapsedTime.floatValue = t
                frameTick.longValue = now
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .testTag("voice_orb_stage")
            .semantics { contentDescription = cdOrb },
        contentAlignment = Alignment.Center,
    ) {
        val boundedSide = minDp(maxWidth, maxHeight).coerceIn(120.dp, 420.dp)

        Canvas(modifier = Modifier.size(boundedSide)) {
            @Suppress("UNUSED_EXPRESSION")
            frameTick.longValue

            val t = elapsedTime.floatValue
            val pal = latestPalette.value
            val listening = latestListening.value
            val calm = latestCalmMode.value && !listening
            val lvl = latestAudioProvider.value().coerceIn(0f, 100f) / 100f
            val detail = latestHighDetail.value

            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val base = min(size.width, size.height)
            if (base <= 2f) return@Canvas
            lastBaseSize.floatValue = base
            val sphereR = base * 0.23f

            val whisper = latestWhisperMode.value
            val glowFactor = if (whisper) 0.42f else 1.0f
            val pulseKind = latestVisualPulse.value
            if (pulseKind != lastPulseKind.value) {
                lastPulseKind.value = pulseKind
                pulseStartTime.floatValue = t
            }
            val pulseAge = (t - pulseStartTime.floatValue).coerceIn(0f, 1.0f)

            // 1. Ambient pulsing halo
            val haloPulse = (when {
                listening -> 0.85f + 0.15f * sin(t * (2f * PI.toFloat() / 1.6f))
                calm -> 0.34f + 0.12f * sin(t * 0.65f)
                else -> 0.55f
            }) * glowFactor
            val haloScale = when {
                listening -> 1.0f + 0.04f * (0.5f + 0.5f * sin(t * 3.9f))
                calm -> 0.96f + 0.05f * sin(t * 0.65f)
                else -> 1.0f
            }
            val haloR = (base * 0.54f * haloScale).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to pal.primary.copy(alpha = 0.22f * haloPulse),
                        0.45f to pal.accent.copy(alpha = 0.06f * haloPulse),
                        0.75f to Color.Transparent,
                        1.0f to Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(cx, cy),
            )

            // 2. Wireframe sphere & Orbit rings via zero-allocation nativeCanvas
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val densityScale = density.coerceAtLeast(1f) * 0.72f

                drawWireframeSphereNative(
                    nc = nc,
                    paint = linePaint,
                    cx = cx,
                    cy = cy,
                    radius = sphereR,
                    t = t,
                    ry = sphereRy.floatValue,
                    listening = listening,
                    lvl = lvl,
                    segments = sphereSegments,
                    densityScale = densityScale,
                    accentRgb = pal.wireAccentRgb,
                    primaryRgb = pal.wirePrimaryRgb,
                )

                val ringSegs = if (detail) RING_SEGMENTS else 44
                for (i in ORBIT_RINGS.indices) {
                    drawOrbitRingNative(
                        nc = nc,
                        paint = linePaint,
                        cx = cx,
                        cy = cy,
                        base = base,
                        spec = ORBIT_RINGS[i],
                        spinAngle = ringAngles[i],
                        segments = ringSegs,
                        strokePx = ORBIT_RINGS[i].strokeDp.dp.toPx(),
                        accentRgb = pal.wireAccentRgb,
                        primaryRgb = pal.wirePrimaryRgb,
                    )
                }
            }

            // 3. Dust particles & sparks via Compose DrawScope BlendMode.Plus
            val gy = t * 0.03f
            val cgy = cos(gy)
            val sgy = sin(gy)
            val sizeScale = (base / 240f).coerceAtLeast(0.85f)

            for (i in dust.indices) {
                val d = dust[i]
                val c = cos(d.angle) * d.radius
                val s = sin(d.angle) * d.radius
                val x0 = d.ux * c + d.vx * s
                val y0 = d.vy * s
                val z0 = d.uz * c + d.vz * s
                val x = x0 * cgy + z0 * sgy
                val z = -x0 * sgy + z0 * cgy
                val persp = PERSPECTIVE_F / (PERSPECTIVE_F - z)
                val sx = cx + x * sphereR * persp
                val sy = cy + y0 * sphereR * persp
                val tw = 0.6f + 0.4f * sin(t * d.twinkle + d.phase)
                val depth = ((z + 1.4f) / 2.4f).coerceIn(0f, 1f)
                val alpha = ((0.22f + 0.6f * depth) * tw).coerceIn(0f, 1f)
                val glowR = (d.size * persp * sizeScale * (if (listening) 1f + lvl * 0.5f else 1f)).roundToInt().coerceAtLeast(2)
                val diam = glowR * 2

                drawImage(
                    image = glowSprite,
                    srcOffset = IntOffset.Zero,
                    srcSize = spriteSize,
                    dstOffset = IntOffset(sx.roundToInt() - glowR, sy.roundToInt() - glowR),
                    dstSize = IntSize(diam, diam),
                    alpha = alpha,
                    blendMode = BlendMode.Plus,
                )
            }

            for (i in sparks.indices) {
                val sp = sparks[i]
                val f = (sp.life / sp.maxLife).coerceIn(0f, 1f)
                val sparkR = (base * 0.018f * (0.5f + f)).roundToInt().coerceAtLeast(2)
                val diam = sparkR * 2
                drawImage(
                    image = glowSprite,
                    srcOffset = IntOffset.Zero,
                    srcSize = spriteSize,
                    dstOffset = IntOffset((cx + sp.x).roundToInt() - sparkR, (cy + sp.y).roundToInt() - sparkR),
                    dstSize = IntSize(diam, diam),
                    alpha = (f * 0.94f).coerceIn(0f, 1f),
                    blendMode = BlendMode.Plus,
                )
            }

            // 4a. Energy spikes (Compose DrawScope BlendMode.Plus, 0 shader allocations)
            val coreR = base * 0.082f * coreScale.floatValue
            val spikeStrokeScale = density.coerceAtLeast(1f) * 0.58f
            for (i in spikes.indices) {
                val spike = spikes[i]
                val flicker = 0.55f + 0.45f * sin(t * spike.speed * (if (listening) 2.4f else 1f) + spike.phase)
                val len = base * (0.14f + 0.12f * flicker + (if (listening) 0.14f * lvl else 0f))
                val a = spike.angle + t * 0.02f
                val dx = cos(a)
                val dy = sin(a)
                val r0 = coreR * 0.55f
                val rMid = r0 + len * 0.45f
                val r1 = r0 + len
                val sw = spike.width * (1f + lvl * 0.8f) * spikeStrokeScale

                drawLine(
                    color = pal.accent.copy(alpha = (0.5f + 0.4f * flicker).coerceIn(0f, 1f)),
                    start = Offset(cx + dx * r0, cy + dy * r0),
                    end = Offset(cx + dx * rMid, cy + dy * rMid),
                    strokeWidth = sw,
                    blendMode = BlendMode.Plus,
                )
                drawLine(
                    color = pal.primary.copy(alpha = (0.30f * flicker).coerceIn(0f, 1f)),
                    start = Offset(cx + dx * rMid, cy + dy * rMid),
                    end = Offset(cx + dx * r1, cy + dy * r1),
                    strokeWidth = sw,
                    blendMode = BlendMode.Plus,
                )
            }

            // 4b. Core glow body + bloom + white-hot center
            val breathe = when {
                listening -> 1f
                calm -> 0.88f + 0.12f * sin(t * 0.65f)
                else -> 0.92f + 0.08f * sin(t * 1.1f)
            }
            val energy = when {
                listening -> 0.75f + 0.45f * lvl
                calm -> 0.42f
                else -> 0.55f
            }
            val center = Offset(cx, cy)

            val bloomR = (coreR * 4.6f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to pal.primary.copy(alpha = (0.24f * energy * breathe).coerceIn(0f, 1f)),
                        0.45f to pal.accent.copy(alpha = (0.075f * energy).coerceIn(0f, 1f)),
                        1.0f to Color.Transparent,
                    ),
                    center = center,
                    radius = bloomR,
                ),
                radius = bloomR,
                center = center,
            )

            val bodyR = (coreR * breathe).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to pal.coreWhite,
                        0.30f to pal.coreHot,
                        0.62f to pal.accent,
                        0.88f to pal.primary,
                        1.0f to Color.Transparent,
                    ),
                    center = center,
                    radius = bodyR,
                ),
                radius = bodyR,
                center = center,
            )

            val hotR = (bodyR * 0.52f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = ((0.85f + 0.15f * lvl) * glowFactor).coerceIn(0f, 1f)),
                        1.0f to pal.coreHot.copy(alpha = 0f),
                    ),
                    center = center,
                    radius = hotR,
                ),
                radius = hotR,
                center = center,
            )

            // 5. Synced SFX visual pulse overlays
            when (pulseKind) {
                HudVisualPulse.WAKE_SHOCKWAVE -> {
                    val progress = (pulseAge / 0.65f).coerceIn(0f, 1f)
                    val ringR = sphereR + base * 0.26f * progress
                    val alpha = (1f - progress) * 0.85f * glowFactor
                    drawCircle(
                        color = pal.accent.copy(alpha = alpha),
                        radius = ringR,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = (6f * (1f - progress * 0.5f)).dp.toPx()),
                    )
                }
                HudVisualPulse.LISTENING_BREATH -> {
                    val breathAlpha = (0.35f + 0.25f * sin(t * 7.5f)) * glowFactor
                    drawCircle(
                        color = pal.primary.copy(alpha = breathAlpha.coerceIn(0f, 1f)),
                        radius = sphereR * (1.28f + 0.08f * sin(t * 5.0f)),
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx()),
                    )
                }
                HudVisualPulse.CONFIRM_FLASH -> {
                    val progress = (pulseAge / 0.55f).coerceIn(0f, 1f)
                    val alpha = (1f - progress) * 0.50f * glowFactor
                    drawCircle(
                        color = pal.coreHot.copy(alpha = alpha),
                        radius = sphereR * (1.15f + 0.55f * progress),
                        center = center,
                        blendMode = BlendMode.Plus,
                    )
                }
                HudVisualPulse.LOCKDOWN_CRIMSON -> {
                    val progress = (pulseAge / 0.65f).coerceIn(0f, 1f)
                    val crimsonAlpha = ((1f - progress) * 0.85f).coerceIn(0f, 1f)
                    drawCircle(
                        color = Color(0xFFFF2B3A).copy(alpha = crimsonAlpha),
                        radius = sphereR * (1.1f + 0.7f * progress),
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5.dp.toPx()),
                    )
                }
                HudVisualPulse.NONE -> Unit
            }
        }
    }
}

private fun drawWireframeSphereNative(
    nc: android.graphics.Canvas,
    paint: Paint,
    cx: Float,
    cy: Float,
    radius: Float,
    t: Float,
    ry: Float,
    listening: Boolean,
    lvl: Float,
    segments: Int,
    densityScale: Float,
    accentRgb: Int,
    primaryRgb: Int,
) {
    val rx = -0.42f + 0.05f * sin(t * 0.4f)
    val cosRx = cos(rx)
    val sinRx = sin(rx)
    val cosRy = cos(ry)
    val sinRy = sin(ry)
    val jitterAmp = if (listening) lvl * 0.05f else 0f

    for (latDeg in LATITUDES) {
        val lat = latDeg * (PI.toFloat() / 180f)
        val cl = cos(lat)
        val sl = sin(lat)
        val alphaBase = if (latDeg == 0f) 0.62f else 0.42f

        var px = 0f
        var py = 0f
        var pz = 0f
        for (i in 0..segments) {
            val a = (i.toFloat() / segments) * (2f * PI.toFloat())
            var x = cl * cos(a)
            var y = sl
            var z = cl * sin(a)
            if (jitterAmp > 0f) {
                val d = 1f + jitterAmp * sin(t * 9f + a * 5f + latDeg)
                x *= d
                y *= d
                z *= d
            }
            val x1 = x * cosRy + z * sinRy
            val z1 = -x * sinRy + z * cosRy
            val y2 = y * cosRx - z1 * sinRx
            val z2 = y * sinRx + z1 * cosRx
            val persp = PERSPECTIVE_F / (PERSPECTIVE_F - z2)
            val sx = cx + x1 * radius * persp
            val sy = cy + y2 * radius * persp
            if (i > 0) {
                val zm = (z2 + pz) * 0.5f
                val alpha = alphaBase * (0.3f + 0.7f * ((zm + 1f) * 0.5f).coerceIn(0f, 1f))
                paint.color = argbWithAlpha(accentRgb, alpha)
                paint.strokeWidth = (if (zm > 0f) 1.25f else 0.75f) * densityScale
                nc.drawLine(px, py, sx, sy, paint)
            }
            px = sx
            py = sy
            pz = z2
        }
    }

    for (m in 0 until MERIDIAN_COUNT) {
        val lon = (m.toFloat() / MERIDIAN_COUNT) * PI.toFloat()
        val cosLon = cos(lon)
        val sinLon = sin(lon)
        val seed = m * 1.7f

        var px = 0f
        var py = 0f
        var pz = 0f
        for (i in 0..segments) {
            val a = (i.toFloat() / segments) * (2f * PI.toFloat())
            val sa = sin(a)
            var x = sa * cosLon
            var y = cos(a)
            var z = sa * sinLon
            if (jitterAmp > 0f) {
                val d = 1f + jitterAmp * sin(t * 9f + a * 5f + seed)
                x *= d
                y *= d
                z *= d
            }
            val x1 = x * cosRy + z * sinRy
            val z1 = -x * sinRy + z * cosRy
            val y2 = y * cosRx - z1 * sinRx
            val z2 = y * sinRx + z1 * cosRx
            val persp = PERSPECTIVE_F / (PERSPECTIVE_F - z2)
            val sx = cx + x1 * radius * persp
            val sy = cy + y2 * radius * persp
            if (i > 0) {
                val zm = (z2 + pz) * 0.5f
                val alpha = 0.42f * (0.3f + 0.7f * ((zm + 1f) * 0.5f).coerceIn(0f, 1f))
                paint.color = argbWithAlpha(primaryRgb, alpha)
                paint.strokeWidth = (if (zm > 0f) 1.25f else 0.75f) * densityScale
                nc.drawLine(px, py, sx, sy, paint)
            }
            px = sx
            py = sy
            pz = z2
        }
    }
}

private fun drawOrbitRingNative(
    nc: android.graphics.Canvas,
    paint: Paint,
    cx: Float,
    cy: Float,
    base: Float,
    spec: OrbitRingSpec,
    spinAngle: Float,
    segments: Int,
    strokePx: Float,
    accentRgb: Int,
    primaryRgb: Int,
) {
    val r = base * spec.radiusFactor
    val tiltX = spec.tiltXDeg * (PI.toFloat() / 180f)
    val tiltY = spec.tiltYDeg * (PI.toFloat() / 180f)
    val cosX = cos(tiltX)
    val sinX = sin(tiltX)
    val cosY = cos(tiltY)
    val sinY = sin(tiltY)

    var px = 0f
    var py = 0f
    var pz = 0f

    for (i in 0..segments) {
        val localAngle = (i.toFloat() / segments) * (2f * PI.toFloat())
        val a = localAngle + spinAngle
        val x0 = cos(a)
        val y0 = sin(a)

        val y1 = y0 * cosX
        val z1 = y0 * sinX
        val x2 = x0 * cosY + z1 * sinY
        val z2 = -x0 * sinY + z1 * cosY

        val persp = 4.2f / (4.2f - z2)
        val sx = cx + x2 * r * persp
        val sy = cy + y1 * r * persp

        if (i > 0) {
            if (spec.dashed && i % 2 == 1) {
                px = sx
                py = sy
                pz = z2
                continue
            }

            val depthAlpha = (0.45f + 0.55f * ((z2 + pz) * 0.25f + 0.5f)).coerceIn(0.35f, 1f)
            val normLocal = localAngle / (2f * PI.toFloat())
            val colorInt = when (spec.styleIndex) {
                0 -> when {
                    normLocal in 0.62f..0.88f -> argbWithAlpha(accentRgb, 0.9f * depthAlpha)
                    normLocal in 0.16f..0.34f -> argbWithAlpha(primaryRgb, 0.08f * depthAlpha)
                    else -> argbWithAlpha(primaryRgb, 0.42f * depthAlpha)
                }

                1 -> argbWithAlpha(accentRgb, 0.38f * depthAlpha)

                else -> when {
                    normLocal in 0.38f..0.62f -> argbWithAlpha(primaryRgb, 0.78f * depthAlpha)
                    normLocal in 0.14f..0.36f -> argbWithAlpha(accentRgb, 0.58f * depthAlpha)
                    else -> argbWithAlpha(primaryRgb, 0.28f * depthAlpha)
                }
            }

            paint.color = colorInt
            paint.strokeWidth = strokePx * (0.7f + 0.3f * depthAlpha)
            nc.drawLine(px, py, sx, sy, paint)
        }
        px = sx
        py = sy
        pz = z2
    }
}
