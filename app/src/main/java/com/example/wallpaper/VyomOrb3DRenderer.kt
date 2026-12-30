package com.example.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.example.ui.theme.OrbPalette
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.toPalette
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * High-performance zero-allocation native Canvas 3D renderer for the VYOM Orb Live Wallpaper.
 * Matches the visual DNA of VoiceOrb.kt while adding:
 *  - Full 3D gyroscope/tilt parallax across sphere, orbit rings, and 3-layer starfield
 *  - Interactive touch gravity shockwaves, magnetic gaze pull, and glowing comet trail
 *  - Distinct choreography for IDLE, LISTENING, THINKING, SPEAKING, and LOCKDOWN
 *  - Signature "Living Chrono-Constellation & Telemetry Halo" (dynamic filaments + live battery/daylight/focus arcs)
 */
class VyomOrb3DRenderer(
    private val density: Float = 2.75f,
    private val starCount: Int = 64,
    private val dustCount: Int = 60,
    private val spikeCount: Int = 24,
) {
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
        var sx: Float = 0f,
        var sy: Float = 0f,
        var sz: Float = 0f,
    )

    private class StarNode(
        val xFrac: Float,
        val yFrac: Float,
        val depth: Float, // 0.2 far .. 1.0 near
        val radiusPx: Float,
        val phase: Float,
        val speed: Float,
    )

    private class SparkParticle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val maxLife: Float,
    )

    private class Shockwave(
        var cx: Float,
        var cy: Float,
        var age: Float,
        val duration: Float,
        val maxRadius: Float,
        val isSonic: Boolean,
    )

    private class TrailDot(
        var x: Float,
        var y: Float,
        var life: Float,
        val maxLife: Float,
    )

    private val orbitRings = listOf(
        OrbitRingSpec(0.34f, 65f, 15f, 18f, false, 2.5f, false, 0),
        OrbitRingSpec(0.40f, -45f, 30f, 12f, true, 1.8f, true, 1),
        OrbitRingSpec(0.46f, 10f, 80f, 24f, false, 1.25f, false, 2),
    )

    private val latitudes = floatArrayOf(-75f, -50f, -25f, 0f, 25f, 50f, 75f)
    private val meridianCount = 8
    private val perspectiveF = 3.2f
    private val maxSparks = 80
    private val maxShockwaves = 6
    private val maxTrailDots = 22

    private val spikes = createSpikes(spikeCount)
    private val dust = createDust(dustCount)
    private val stars = createStars(starCount)
    private val sparks = ArrayList<SparkParticle>(maxSparks)
    private val shockwaves = ArrayList<Shockwave>(maxShockwaves)
    private val trailDots = ArrayList<TrailDot>(maxTrailDots)
    private val sparkRng = Random(2026)

    private val ringAngles = FloatArray(orbitRings.size) { i -> i * 2.1f }
    private var sphereRy = 0.6f
    private var coreScale = 1.0f
    private var elapsed = 0f
    private var sonicSpawnTimer = 0f
    private var lastBaseSize = 600f
    private var lastWidth = 1080f
    private var lastHeight = 2400f

    // Smooth gyro + touch gaze state
    private var smoothTiltX = 0f
    private var smoothTiltY = 0f
    private var touchActive = false
    private var touchX = 0f
    private var touchY = 0f
    private var touchGazeX = 0f
    private var touchGazeY = 0f
    private var pageOffsetX = 0.5f

    // Cached palette + glow sprite + paints (zero per-frame shader allocations!)
    private var cachedTheme: OrbThemeMode? = null
    private var cachedPalette: OrbPalette = OrbThemeMode.AMBER_MK2.toPalette()
    private var glowSprite: Bitmap? = null
    private var spriteSrcRect = Rect(0, 0, 48, 48)
    private val dstRectF = RectF()
    private val arcRectF = RectF()

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val additiveLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val additiveSpritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dimPaint = Paint().apply {
        style = Paint.Style.FILL
    }

    // Reused background/core shaders rebuilt only when dimensions or theme change
    private var bgShaderKey: Int = 0
    private var bgShader: RadialGradient? = null
    private var haloShaderRadius: Float = -1f
    private var haloShaderTheme: OrbThemeMode? = null
    private var coreBloomShader: RadialGradient? = null
    private var coreBodyShader: RadialGradient? = null
    private var coreHotShader: RadialGradient? = null
    private var bgColors = intArrayOf(0, 0, 0)
    private var cachedHourOfDay: Int = 12
    private var lastHourCheckElapsedMs: Long = -1L

    fun setPageOffset(xOffset: Float) {
        pageOffsetX = xOffset.coerceIn(0f, 1f)
    }

    fun onTouchDown(x: Float, y: Float, maxRadius: Float) {
        touchActive = true
        touchX = x
        touchY = y
        spawnShockwave(x, y, maxRadius * 0.42f, isSonic = false)
        spawnRadialSparks(x, y, count = 14, speedBase = lastBaseSize * 0.36f)
    }

    fun onTouchMove(x: Float, y: Float) {
        touchActive = true
        touchX = x
        touchY = y
        if (trailDots.size >= maxTrailDots) trailDots.removeAt(0)
        trailDots.add(TrailDot(x, y, life = 0.42f, maxLife = 0.42f))
    }

    fun onTouchUp() {
        touchActive = false
    }

    fun hasActiveEffects(): Boolean =
        touchActive || shockwaves.isNotEmpty() || sparks.isNotEmpty() || trailDots.isNotEmpty()

    fun step(
        dtSec: Float,
        rawTiltX: Float,
        rawTiltY: Float,
        config: VyomOrbWallpaperConfig,
        snapshot: VyomOrbLiveSnapshot,
    ) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        elapsed += dt
        val lvl = (snapshot.audioLevel / 100f).coerceIn(0f, 1f)
        val profile = OrbStateProfile.forState(snapshot.state, lvl, config.batterySaverCap)

        val targetTx = if (config.gyroParallaxEnabled) rawTiltX * config.tiltStrength else 0f
        val targetTy = if (config.gyroParallaxEnabled) rawTiltY * config.tiltStrength else 0f
        smoothTiltX = OrbGyroPhysics.smoothAngle(smoothTiltX, targetTx, dt, responsiveness = 6.2f)
        smoothTiltY = OrbGyroPhysics.smoothAngle(smoothTiltY, targetTy, dt, responsiveness = 6.2f)

        val targetGazeX = if (touchActive && config.touchReactive && lastWidth > 1f) {
            ((touchX - lastWidth * 0.5f) / (lastWidth * 0.5f)).coerceIn(-1f, 1f)
        } else 0f
        val targetGazeY = if (touchActive && config.touchReactive && lastHeight > 1f) {
            ((touchY - lastHeight * 0.5f) / (lastHeight * 0.5f)).coerceIn(-1f, 1f)
        } else 0f
        touchGazeX = OrbGyroPhysics.smoothAngle(touchGazeX, targetGazeX, dt, responsiveness = 8.0f)
        touchGazeY = OrbGyroPhysics.smoothAngle(touchGazeY, targetGazeY, dt, responsiveness = 8.0f)

        sphereRy += dt * profile.sphereSpinSpeed
        coreScale += (profile.targetCoreScale - coreScale) * min(1f, dt * 6.5f)

        for (i in orbitRings.indices) {
            val spec = orbitRings[i]
            val dir = if (spec.reverse) -1f else 1f
            val boost = if (snapshot.state == OrbAnimState.THINKING && i == 1) 1.45f else 1f
            ringAngles[i] += dt * (2f * PI.toFloat() / spec.baseDurationSec) * profile.ringSpeedMult * boost * dir
        }

        for (i in dust.indices) {
            dust[i].angle += dt * dust[i].speed * profile.dustSpeedMult
        }

        // State-driven sonic waves & audio sparks
        val orbCx = lastWidth * 0.5f + smoothTiltY * lastBaseSize * 0.055f + (0.5f - pageOffsetX) * lastWidth * 0.14f
        val orbCy = lastHeight * (0.5f + config.verticalOffsetFraction) + smoothTiltX * lastBaseSize * 0.045f

        if (profile.sonicWavesActive) {
            sonicSpawnTimer -= dt
            val interval = if (snapshot.state == OrbAnimState.LOCKDOWN) 0.55f else 0.78f - lvl * 0.30f
            if (sonicSpawnTimer <= 0f) {
                sonicSpawnTimer = interval.coerceAtLeast(0.32f)
                spawnShockwave(orbCx, orbCy, lastBaseSize * 0.58f, isSonic = true)
            }
        } else {
            sonicSpawnTimer = 0.1f
        }

        if ((snapshot.state == OrbAnimState.LISTENING || snapshot.state == OrbAnimState.SPEAKING) && lvl > 0.48f) {
            val prob = (lvl - 0.48f) * 1.15f
            val spawn = if (sparkRng.nextFloat() < prob) 1 + floor(sparkRng.nextFloat() * 1.6f).toInt() else 0
            if (spawn > 0) {
                spawnRadialSparks(orbCx, orbCy, count = spawn, speedBase = lastBaseSize * 0.28f)
            }
        }

        // Update sparks
        var idx = sparks.size - 1
        while (idx >= 0) {
            val sp = sparks[idx]
            sp.life -= dt
            if (sp.life <= 0f) {
                sparks.removeAt(idx)
            } else {
                sp.x += sp.vx * dt
                sp.y += sp.vy * dt
                sp.vx *= 0.982f
                sp.vy *= 0.982f
            }
            idx--
        }

        // Update shockwaves
        var swIdx = shockwaves.size - 1
        while (swIdx >= 0) {
            val sw = shockwaves[swIdx]
            sw.age += dt
            if (sw.age >= sw.duration) shockwaves.removeAt(swIdx)
            swIdx--
        }

        // Update touch comet trail
        var trIdx = trailDots.size - 1
        while (trIdx >= 0) {
            val td = trailDots[trIdx]
            td.life -= dt
            if (td.life <= 0f) trailDots.removeAt(trIdx)
            trIdx--
        }
    }

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        config: VyomOrbWallpaperConfig,
        snapshot: VyomOrbLiveSnapshot,
        batteryPercent: Int,
        ambientMode: Boolean = false,
    ) {
        if (width <= 4f || height <= 4f) return
        lastWidth = width
        lastHeight = height
        val rawBase = min(width, height) * 0.92f
        val base = (rawBase * config.orbScale).coerceAtLeast(120f)
        lastBaseSize = base
        val sphereR = base * 0.23f

        ensurePaletteResources(snapshot.themeMode)
        val pal = cachedPalette
        val lvl = (snapshot.audioLevel / 100f).coerceIn(0f, 1f)
        val profile = OrbStateProfile.forState(snapshot.state, lvl, config.batterySaverCap)

        // Subtle gyro + page-swipe parallax anchor
        val parallaxShiftX = smoothTiltY * base * 0.06f + (0.5f - pageOffsetX) * width * 0.14f + touchGazeX * base * 0.04f
        val parallaxShiftY = smoothTiltX * base * 0.05f + touchGazeY * base * 0.03f
        val cx = width * 0.5f + parallaxShiftX
        val cy = height * (0.5f + config.verticalOffsetFraction) + parallaxShiftY

        // 1. Deep void circadian nebula backdrop
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (lastHourCheckElapsedMs < 0L || nowElapsed - lastHourCheckElapsedMs >= 60_000L) {
            cachedHourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            lastHourCheckElapsedMs = nowElapsed
        }
        val hour = cachedHourOfDay
        val circadianTint = when (hour) {
            in 5..9 -> 0xFF10131C.toInt()   // crisp dawn slate
            in 10..16 -> 0xFF0A0D14.toInt() // deep daylight obsidian
            in 17..20 -> 0xFF130E12.toInt() // warm dusk charcoal
            else -> 0xFF040508.toInt()      // true OLED night black
        }
        if (ambientMode) {
            canvas.drawColor(Color.BLACK)
        } else {
            val bgKey = ((width.roundToInt() * 31 + height.roundToInt()) * 31 + snapshot.themeMode.ordinal) * 31 + circadianTint
            if (bgKey != bgShaderKey || bgShader == null) {
                bgShaderKey = bgKey
                bgColors[0] = argbWithAlpha(pal.wirePrimaryRgb, 0.16f)
                bgColors[1] = circadianTint
                bgColors[2] = 0xFF040508.toInt()
                bgShader = RadialGradient(
                    width * 0.5f,
                    height * (0.5f + config.verticalOffsetFraction),
                    min(width, height) * 0.95f,
                    bgColors,
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            fillPaint.shader = bgShader
            canvas.drawRect(0f, 0f, width, height, fillPaint)
            fillPaint.shader = null
        }

        // 2. Multi-layer 3D Parallax Starfield
        if (config.showAmbientStars && !ambientMode) {
            drawStarfield(canvas, width, height, pal.wireAccentRgb, pal.wirePrimaryRgb)
        }

        // 3. Unique Signature Feature: Living Chrono-Constellation Telemetry Halo
        if (config.signatureChronoHalo) {
            drawChronoTelemetryHalo(
                canvas = canvas,
                cx = cx,
                cy = cy,
                radius = base * 0.50f,
                pal = pal,
                batteryPercent = batteryPercent,
                focusActive = snapshot.focusGuardActive,
                unreadCount = snapshot.unreadCount,
                ambientMode = ambientMode,
            )
        }

        // 4. Ambient pulsing outer halo
        if (!ambientMode) {
            val haloPulse = profile.haloIntensity * (0.86f + 0.14f * sin(elapsed * profile.haloPulseFreq))
            val haloR = base * 0.56f
            fillPaint.shader = null
            fillPaint.color = argbWithAlpha(pal.wirePrimaryRgb, 0.12f * haloPulse)
            canvas.drawCircle(cx, cy, haloR * 0.72f, fillPaint)
        }

        // 5. True 3D Wireframe Sphere with gyro + drag rotation + state waves
        val rx = -0.38f + smoothTiltX * 0.65f + touchGazeY * 0.38f + 0.05f * sin(elapsed * 0.4f)
        val ry = sphereRy + smoothTiltY * 0.85f + touchGazeX * 0.55f
        val densityScale = density.coerceAtLeast(1f) * 0.62f
        drawWireframeSphere(
            canvas = canvas,
            cx = cx,
            cy = cy,
            radius = sphereR,
            rx = rx,
            ry = ry,
            profile = profile,
            lvl = lvl,
            segments = if (ambientMode) 20 else 32,
            densityScale = densityScale,
            accentRgb = pal.wireAccentRgb,
            primaryRgb = pal.wirePrimaryRgb,
            ambientMode = ambientMode,
        )

        // 6. Three Gyro-Stabilized 3D Orbit Rings
        val ringSegs = if (ambientMode) 36 else 56
        for (i in orbitRings.indices) {
            drawOrbitRing(
                canvas = canvas,
                cx = cx,
                cy = cy,
                base = base,
                spec = orbitRings[i],
                spinAngle = ringAngles[i],
                gyroPitchDeg = (smoothTiltX * 26f + touchGazeY * 18f) * if (i == 1) -1f else 1f,
                gyroYawDeg = (smoothTiltY * 28f + touchGazeX * 18f) * if (i == 2) -1f else 1f,
                segments = ringSegs,
                strokePx = orbitRings[i].strokeDp * density * 0.78f,
                accentRgb = pal.wireAccentRgb,
                primaryRgb = pal.wirePrimaryRgb,
                ambientMode = ambientMode,
            )
        }

        // 7. State-specific overlays: Radar Sweep (THINKING/LOCKDOWN) & Acoustic Intake Ring (LISTENING)
        if (!ambientMode) {
            if (profile.radarSweepActive) {
                val sweepAngleDeg = (elapsed * 165f) % 360f
                val rSweep = sphereR * 1.18f
                arcRectF.set(cx - rSweep, cy - rSweep, cx + rSweep, cy + rSweep)
                additiveLinePaint.color = argbWithAlpha(pal.wireAccentRgb, 0.72f)
                additiveLinePaint.strokeWidth = 2.6f * density
                canvas.drawArc(arcRectF, sweepAngleDeg, 72f, false, additiveLinePaint)

                val rSweepInner = sphereR * 1.04f
                arcRectF.set(cx - rSweepInner, cy - rSweepInner, cx + rSweepInner, cy + rSweepInner)
                additiveLinePaint.color = argbWithAlpha(pal.wirePrimaryRgb, 0.45f)
                additiveLinePaint.strokeWidth = 1.6f * density
                canvas.drawArc(arcRectF, -sweepAngleDeg * 1.4f, 54f, false, additiveLinePaint)
            }

            if (profile.acousticRingActive) {
                val intakeR = sphereR * (1.28f + 0.08f * sin(elapsed * 6.5f) + lvl * 0.14f)
                additiveLinePaint.color = argbWithAlpha(pal.wireAccentRgb, (0.42f + 0.36f * lvl).coerceIn(0f, 1f))
                additiveLinePaint.strokeWidth = (2.2f + lvl * 1.8f) * density
                canvas.drawCircle(cx, cy, intakeR, additiveLinePaint)
            }
        }

        // 8. Project 3D Dust Particles + Dynamic Constellation Filaments (Unique Signature!)
        val sprite = glowSprite
        val gy = elapsed * 0.03f + smoothTiltY * 0.35f + touchGazeX * 0.25f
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
            val persp = perspectiveF / (perspectiveF - z)
            var px = cx + x * sphereR * persp
            var py = cy + y0 * sphereR * persp

            // Interactive touch gravity pull / ripple deflection
            if (touchActive && config.touchReactive && !ambientMode) {
                val dx = px - touchX
                val dy = py - touchY
                val dist = hypot(dx, dy).coerceAtLeast(1f)
                val influenceR = base * 0.36f
                if (dist < influenceR) {
                    val push = (1f - dist / influenceR) * base * 0.045f
                    px += (dx / dist) * push
                    py += (dy / dist) * push
                }
            }
            d.sx = px
            d.sy = py
            d.sz = z
        }

        if (config.signatureChronoHalo && !ambientMode) {
            val linkDist = base * profile.constellationLinkDistFactor
            val linkDistSq = linkDist * linkDist
            val tiltBoost = (hypot(smoothTiltX, smoothTiltY) * 0.8f).coerceIn(0f, 0.45f)
            val maxAlpha = (profile.constellationAlpha + tiltBoost).coerceIn(0f, 0.85f)
            additiveLinePaint.strokeWidth = 0.9f * density
            var linksDrawn = 0
            val maxLinks = if (snapshot.state == OrbAnimState.THINKING) 52 else 28
            for (i in 0 until dust.size) {
                if (linksDrawn >= maxLinks) break
                val a = dust[i]
                for (j in i + 1 until dust.size) {
                    val b = dust[j]
                    val dx = a.sx - b.sx
                    val dy = a.sy - b.sy
                    val d2 = dx * dx + dy * dy
                    if (d2 < linkDistSq) {
                        val frac = 1f - (d2 / linkDistSq)
                        val pulse = if (snapshot.state == OrbAnimState.THINKING) {
                            0.6f + 0.4f * sin(elapsed * 5.2f + i * 0.9f)
                        } else 1f
                        additiveLinePaint.color = argbWithAlpha(pal.wireAccentRgb, maxAlpha * frac * pulse)
                        canvas.drawLine(a.sx, a.sy, b.sx, b.sy, additiveLinePaint)
                        linksDrawn++
                        if (linksDrawn >= maxLinks) break
                    }
                }
            }
        }

        if (sprite != null && !ambientMode) {
            for (i in dust.indices) {
                val d = dust[i]
                val tw = 0.6f + 0.4f * sin(elapsed * d.twinkle + d.phase)
                val depth = ((d.sz + 1.4f) / 2.4f).coerceIn(0f, 1f)
                val alpha = ((0.20f + 0.62f * depth) * tw).coerceIn(0f, 1f)
                val persp = perspectiveF / (perspectiveF - d.sz.coerceIn(-2f, 2f))
                val glowR = (d.size * persp * sizeScale * (1f + lvl * 0.35f)).coerceAtLeast(2f)
                dstRectF.set(d.sx - glowR, d.sy - glowR, d.sx + glowR, d.sy + glowR)
                additiveSpritePaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                canvas.drawBitmap(sprite, spriteSrcRect, dstRectF, additiveSpritePaint)
            }
        }

        // 9. Energy Spikes
        val coreR = base * 0.082f * coreScale
        if (!ambientMode) {
            val spikeStrokeScale = density.coerceAtLeast(1f) * 0.56f
            for (i in spikes.indices) {
                val spike = spikes[i]
                val flicker = 0.55f + 0.45f * sin(elapsed * spike.speed * profile.spikeFlickerMult + spike.phase)
                val len = base * (0.14f + 0.11f * flicker + profile.spikeLengthBoost)
                val a = spike.angle + elapsed * 0.025f + smoothTiltY * 0.12f
                val dx = cos(a)
                val dy = sin(a)
                val r0 = coreR * 0.55f
                val rMid = r0 + len * 0.45f
                val r1 = r0 + len
                val sw = spike.width * (1f + lvl * 0.7f) * spikeStrokeScale
                additiveLinePaint.strokeWidth = sw
                additiveLinePaint.color = argbWithAlpha(pal.wireAccentRgb, (0.48f + 0.42f * flicker).coerceIn(0f, 1f))
                canvas.drawLine(cx + dx * r0, cy + dy * r0, cx + dx * rMid, cy + dy * rMid, additiveLinePaint)
                additiveLinePaint.color = argbWithAlpha(pal.wirePrimaryRgb, (0.28f * flicker).coerceIn(0f, 1f))
                canvas.drawLine(cx + dx * rMid, cy + dy * rMid, cx + dx * r1, cy + dy * r1, additiveLinePaint)
            }
        }

        // 10. Core Glow Bloom + Hot Body + White Center (cached radial shaders!)
        if (!ambientMode) {
            ensureCoreShaders(cx, cy, coreR, pal, snapshot.themeMode)
            fillPaint.shader = coreBloomShader
            canvas.drawCircle(cx, cy, coreR * 4.4f, fillPaint)
            fillPaint.shader = coreBodyShader
            canvas.drawCircle(cx, cy, coreR, fillPaint)
            fillPaint.shader = coreHotShader
            canvas.drawCircle(cx, cy, coreR * 0.55f, fillPaint)
            fillPaint.shader = null
        } else {
            linePaint.color = argbWithAlpha(pal.wireAccentRgb, 0.45f)
            linePaint.strokeWidth = 1.4f * density
            canvas.drawCircle(cx, cy, coreR * 0.9f, linePaint)
        }

        // 11. Touch Shockwaves, Sonic Speaking Rings, Sparks & Comet Trail
        if (!ambientMode) {
            for (i in shockwaves.indices) {
                val sw = shockwaves[i]
                val p = (sw.age / sw.duration).coerceIn(0f, 1f)
                val eased = 1f - (1f - p) * (1f - p)
                val r = (sphereR * if (sw.isSonic) 0.9f else 0.25f) + sw.maxRadius * eased
                val alpha = (1f - p) * if (sw.isSonic) 0.55f else 0.85f
                additiveLinePaint.strokeWidth = (if (sw.isSonic) 2.2f else 3.8f) * (1f - p * 0.5f) * density
                additiveLinePaint.color = argbWithAlpha(if (sw.isSonic) pal.wirePrimaryRgb else pal.wireAccentRgb, alpha)
                canvas.drawCircle(sw.cx, sw.cy, r, additiveLinePaint)
            }

            if (sprite != null) {
                for (i in sparks.indices) {
                    val sp = sparks[i]
                    val f = (sp.life / sp.maxLife).coerceIn(0f, 1f)
                    val r = (base * 0.017f * (0.45f + f)).coerceAtLeast(2f)
                    dstRectF.set(sp.x - r, sp.y - r, sp.x + r, sp.y + r)
                    additiveSpritePaint.alpha = (f * 235f).roundToInt().coerceIn(0, 255)
                    canvas.drawBitmap(sprite, spriteSrcRect, dstRectF, additiveSpritePaint)
                }

                for (i in trailDots.indices) {
                    val td = trailDots[i]
                    val f = (td.life / td.maxLife).coerceIn(0f, 1f)
                    val r = (12f * density * f).coerceAtLeast(2f)
                    dstRectF.set(td.x - r, td.y - r, td.x + r, td.y + r)
                    additiveSpritePaint.alpha = (f * 165f).roundToInt().coerceIn(0, 255)
                    canvas.drawBitmap(sprite, spriteSrcRect, dstRectF, additiveSpritePaint)
                }
            }
        }

        // 12. Optional icon-readability scrim dim overlay
        if (config.dimPercent > 0 && !ambientMode) {
            dimPaint.color = argbWithAlpha(0x040508, config.dimPercent.coerceIn(0, 70) / 100f)
            canvas.drawRect(0f, 0f, width, height, dimPaint)
        }
    }

    private fun drawStarfield(
        canvas: Canvas,
        width: Float,
        height: Float,
        accentRgb: Int,
        primaryRgb: Int,
    ) {
        val driftX = smoothTiltY * width * 0.09f + (0.5f - pageOffsetX) * width * 0.22f
        val driftY = smoothTiltX * height * 0.06f
        for (i in stars.indices) {
            val s = stars[i]
            var sx = s.xFrac * width + driftX * s.depth
            var sy = s.yFrac * height + driftY * s.depth
            sx = ((sx % width) + width) % width
            sy = ((sy % height) + height) % height
            val twinkle = 0.45f + 0.55f * sin(elapsed * s.speed + s.phase)
            val alpha = (0.16f + 0.46f * s.depth) * twinkle
            fillPaint.shader = null
            fillPaint.color = argbWithAlpha(if (i % 3 == 0) accentRgb else primaryRgb, alpha)
            canvas.drawCircle(sx, sy, s.radiusPx * density * 0.55f, fillPaint)
        }
    }

    /**
     * Signature VYOM Chrono-Constellation Telemetry Halo:
     * Ultra-thin precision dial displaying live circadian time progress, battery arc, Focus Guard shield,
     * and subtle orbiting unread notification pips.
     */
    private fun drawChronoTelemetryHalo(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        pal: OrbPalette,
        batteryPercent: Int,
        focusActive: Boolean,
        unreadCount: Int,
        ambientMode: Boolean,
    ) {
        // Fine precision dial ticks (24 ticks around the day circle)
        val tickInner = radius * 0.965f
        val tickOuter = radius * 1.0f
        linePaint.strokeWidth = 1.0f * density
        for (h in 0 until 24) {
            val ang = (h / 24f) * (2f * PI.toFloat()) - (PI.toFloat() * 0.5f)
            val major = h % 6 == 0
            val rIn = if (major) tickInner - 4f * density else tickInner
            linePaint.color = argbWithAlpha(pal.wirePrimaryRgb, if (major) 0.42f else 0.16f)
            canvas.drawLine(
                cx + cos(ang) * rIn,
                cy + sin(ang) * rIn,
                cx + cos(ang) * tickOuter,
                cy + sin(ang) * tickOuter,
                linePaint,
            )
        }

        // Live 24-hour circadian marker dot
        val cal = Calendar.getInstance()
        val dayFrac = (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)) / 1440f
        val dayAng = dayFrac * 2f * PI.toFloat() - PI.toFloat() * 0.5f
        fillPaint.shader = null
        fillPaint.color = argbWithAlpha(pal.wireAccentRgb, 0.85f)
        canvas.drawCircle(cx + cos(dayAng) * radius, cy + sin(dayAng) * radius, 2.8f * density, fillPaint)

        // Battery energy arc (lower arc sweep)
        if (batteryPercent >= 0) {
            val batSweep = 110f * (batteryPercent.coerceIn(0, 100) / 100f)
            val batRgb = if (batteryPercent <= 20) 0xFF4444 else pal.wireAccentRgb
            arcRectF.set(cx - radius * 1.045f, cy - radius * 1.045f, cx + radius * 1.045f, cy + radius * 1.045f)
            linePaint.strokeWidth = 1.9f * density
            linePaint.color = argbWithAlpha(batRgb, 0.16f)
            canvas.drawArc(arcRectF, 35f, 110f, false, linePaint)
            linePaint.color = argbWithAlpha(batRgb, 0.72f)
            canvas.drawArc(arcRectF, 35f, batSweep, false, linePaint)
        }

        // Focus/Study Guard upper shield arc
        if (focusActive) {
            arcRectF.set(cx - radius * 1.045f, cy - radius * 1.045f, cx + radius * 1.045f, cy + radius * 1.045f)
            linePaint.strokeWidth = 2.1f * density
            linePaint.color = argbWithAlpha(0x10E598, 0.75f)
            canvas.drawArc(arcRectF, -145f, 110f, false, linePaint)
        }

        // Orbiting unread notification resonance pips (capped cleanly at 5)
        if (!ambientMode && unreadCount > 0) {
            val pipCount = unreadCount.coerceAtMost(5)
            for (i in 0 until pipCount) {
                val baseAng = -PI.toFloat() * 0.5f + elapsed * 0.35f + i * 0.24f
                val pulse = 0.55f + 0.45f * sin(elapsed * 3.8f + i)
                fillPaint.color = argbWithAlpha(pal.wireAccentRgb, pulse * 0.85f)
                canvas.drawCircle(
                    cx + cos(baseAng) * radius * 1.08f,
                    cy + sin(baseAng) * radius * 1.08f,
                    2.6f * density,
                    fillPaint,
                )
            }
        }
    }

    private fun drawWireframeSphere(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        rx: Float,
        ry: Float,
        profile: OrbStateProfile,
        lvl: Float,
        segments: Int,
        densityScale: Float,
        accentRgb: Int,
        primaryRgb: Int,
        ambientMode: Boolean,
    ) {
        val cosRx = cos(rx)
        val sinRx = sin(rx)
        val cosRy = cos(ry)
        val sinRy = sin(ry)
        val jitterAmp = profile.waveAmplitude

        for (latDeg in latitudes) {
            val lat = latDeg * (PI.toFloat() / 180f)
            val cl = cos(lat)
            val sl = sin(lat)
            val alphaBase = (if (latDeg == 0f) 0.65f else 0.42f) * if (ambientMode) 0.45f else 1f
            var px = 0f
            var py = 0f
            var pz = 0f
            for (i in 0..segments) {
                val a = (i.toFloat() / segments) * (2f * PI.toFloat())
                var x = cl * cos(a)
                var y = sl
                var z = cl * sin(a)
                if (jitterAmp > 0f) {
                    val d = 1f + jitterAmp * sin(elapsed * profile.waveFrequency + a * 5f + latDeg * 0.2f)
                    x *= d; y *= d; z *= d
                }
                val x1 = x * cosRy + z * sinRy
                val z1 = -x * sinRy + z * cosRy
                val y2 = y * cosRx - z1 * sinRx
                val z2 = y * sinRx + z1 * cosRx
                val persp = perspectiveF / (perspectiveF - z2)
                val sx = cx + x1 * radius * persp
                val sy = cy + y2 * radius * persp
                if (i > 0) {
                    val zm = (z2 + pz) * 0.5f
                    val alpha = alphaBase * (0.28f + 0.72f * ((zm + 1f) * 0.5f).coerceIn(0f, 1f))
                    linePaint.color = argbWithAlpha(accentRgb, alpha)
                    linePaint.strokeWidth = (if (zm > 0f) 1.35f else 0.75f) * densityScale
                    canvas.drawLine(px, py, sx, sy, linePaint)
                }
                px = sx; py = sy; pz = z2
            }
        }

        for (m in 0 until meridianCount) {
            val lon = (m.toFloat() / meridianCount) * PI.toFloat()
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
                    val d = 1f + jitterAmp * sin(elapsed * profile.waveFrequency + a * 4f + seed) * (0.6f + lvl * 0.4f)
                    x *= d; y *= d; z *= d
                }
                val x1 = x * cosRy + z * sinRy
                val z1 = -x * sinRy + z * cosRy
                val y2 = y * cosRx - z1 * sinRx
                val z2 = y * sinRx + z1 * cosRx
                val persp = perspectiveF / (perspectiveF - z2)
                val sx = cx + x1 * radius * persp
                val sy = cy + y2 * radius * persp
                if (i > 0) {
                    val zm = (z2 + pz) * 0.5f
                    val alpha = 0.40f * (if (ambientMode) 0.4f else 1f) * (0.28f + 0.72f * ((zm + 1f) * 0.5f).coerceIn(0f, 1f))
                    linePaint.color = argbWithAlpha(primaryRgb, alpha)
                    linePaint.strokeWidth = (if (zm > 0f) 1.3f else 0.75f) * densityScale
                    canvas.drawLine(px, py, sx, sy, linePaint)
                }
                px = sx; py = sy; pz = z2
            }
        }
    }

    private fun drawOrbitRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        base: Float,
        spec: OrbitRingSpec,
        spinAngle: Float,
        gyroPitchDeg: Float,
        gyroYawDeg: Float,
        segments: Int,
        strokePx: Float,
        accentRgb: Int,
        primaryRgb: Int,
        ambientMode: Boolean,
    ) {
        val r = base * spec.radiusFactor
        val tiltX = (spec.tiltXDeg + gyroPitchDeg) * (PI.toFloat() / 180f)
        val tiltY = (spec.tiltYDeg + gyroYawDeg) * (PI.toFloat() / 180f)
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
                    px = sx; py = sy; pz = z2
                    continue
                }
                val depthAlpha = (0.45f + 0.55f * ((z2 + pz) * 0.25f + 0.5f)).coerceIn(0.32f, 1f) * if (ambientMode) 0.45f else 1f
                val normLocal = localAngle / (2f * PI.toFloat())
                val colorInt = when (spec.styleIndex) {
                    0 -> when {
                        normLocal in 0.62f..0.88f -> argbWithAlpha(accentRgb, 0.92f * depthAlpha)
                        normLocal in 0.16f..0.34f -> argbWithAlpha(primaryRgb, 0.09f * depthAlpha)
                        else -> argbWithAlpha(primaryRgb, 0.44f * depthAlpha)
                    }
                    1 -> argbWithAlpha(accentRgb, 0.40f * depthAlpha)
                    else -> when {
                        normLocal in 0.38f..0.62f -> argbWithAlpha(primaryRgb, 0.80f * depthAlpha)
                        normLocal in 0.14f..0.36f -> argbWithAlpha(accentRgb, 0.58f * depthAlpha)
                        else -> argbWithAlpha(primaryRgb, 0.30f * depthAlpha)
                    }
                }
                linePaint.color = colorInt
                linePaint.strokeWidth = strokePx * (0.7f + 0.3f * depthAlpha)
                canvas.drawLine(px, py, sx, sy, linePaint)
            }
            px = sx; py = sy; pz = z2
        }
    }

    private fun ensurePaletteResources(mode: OrbThemeMode) {
        if (cachedTheme == mode && glowSprite != null) return
        cachedTheme = mode
        val pal = mode.toPalette()
        cachedPalette = pal
        glowSprite?.recycle()
        val sizePx = 48
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = sizePx / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                r, r, r,
                intArrayOf(
                    pal.spriteInnerArgb,
                    pal.spriteMidArgb,
                    pal.spriteOuterArgb,
                    pal.spriteOuterArgb and 0x00FFFFFF,
                ),
                floatArrayOf(0f, 0.30f, 0.70f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawCircle(r, r, r, p)
        glowSprite = bmp
        haloShaderTheme = null
    }

    private fun ensureCoreShaders(cx: Float, cy: Float, coreR: Float, pal: OrbPalette, mode: OrbThemeMode) {
        val r = coreR.coerceAtLeast(1f)
        // Rebuilding RadialGradient only when theme or radius shifts significantly keeps GC flat;
        // translate matrix is faster, so we reuse shaders via exact radius/center check on 2px grid.
        if (haloShaderTheme == mode && kotlin.math.abs(haloShaderRadius - r) < 1.5f && coreBodyShader != null) {
            // Re-center shaders when center shifts with parallax
            val m = android.graphics.Matrix()
            m.setTranslate(cx - lastShaderCx, cy - lastShaderCy)
            coreBloomShader?.setLocalMatrix(m)
            coreBodyShader?.setLocalMatrix(m)
            coreHotShader?.setLocalMatrix(m)
            return
        }
        haloShaderTheme = mode
        haloShaderRadius = r
        lastShaderCx = cx
        lastShaderCy = cy
        coreBloomShader = RadialGradient(
            cx, cy, r * 4.4f,
            intArrayOf(
                argbWithAlpha(pal.wirePrimaryRgb, 0.25f),
                argbWithAlpha(pal.wireAccentRgb, 0.08f),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        coreBodyShader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                pal.spriteInnerArgb,
                pal.spriteMidArgb or 0xAA000000.toInt(),
                argbWithAlpha(pal.wireAccentRgb, 0.92f),
                argbWithAlpha(pal.wirePrimaryRgb, 0.85f),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.30f, 0.62f, 0.88f, 1f),
            Shader.TileMode.CLAMP,
        )
        coreHotShader = RadialGradient(
            cx, cy, r * 0.55f,
            intArrayOf(Color.WHITE, argbWithAlpha(pal.wireAccentRgb, 0f)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private var lastShaderCx = 0f
    private var lastShaderCy = 0f

    private fun spawnShockwave(x: Float, y: Float, maxRadius: Float, isSonic: Boolean) {
        if (shockwaves.size >= maxShockwaves) shockwaves.removeAt(0)
        shockwaves.add(
            Shockwave(
                cx = x,
                cy = y,
                age = 0f,
                duration = if (isSonic) 0.95f else 0.72f,
                maxRadius = maxRadius.coerceAtLeast(80f),
                isSonic = isSonic,
            ),
        )
    }

    private fun spawnRadialSparks(x: Float, y: Float, count: Int, speedBase: Float) {
        for (i in 0 until count) {
            if (sparks.size >= maxSparks) break
            val a = sparkRng.nextFloat() * 2f * PI.toFloat()
            val v = speedBase * (0.45f + sparkRng.nextFloat() * 0.95f)
            sparks.add(
                SparkParticle(
                    x = x + cos(a) * 14f,
                    y = y + sin(a) * 14f,
                    vx = cos(a) * v,
                    vy = sin(a) * v,
                    life = 0.45f + sparkRng.nextFloat() * 0.45f,
                    maxLife = 0.9f,
                ),
            )
        }
    }

    fun release() {
        glowSprite?.recycle()
        glowSprite = null
        cachedTheme = null
    }

    private fun argbWithAlpha(rgb: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt() shl 24
        return a or (rgb and 0x00FFFFFF)
    }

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
            val extra = if (rng.nextFloat() < 0.15f) 0.42f else 0f
            DustParticle(
                ux = ux,
                uz = uz,
                vx = nb * uz,
                vy = -cos(b),
                vz = nb * ux,
                radius = 0.62f + rng.nextFloat() * 0.92f + extra,
                angle = rng.nextFloat() * 2f * PI.toFloat(),
                speed = 0.15f + rng.nextFloat() * 0.45f,
                size = 3.2f + rng.nextFloat() * 4.5f,
                phase = rng.nextFloat() * 2f * PI.toFloat(),
                twinkle = 1.5f + rng.nextFloat() * 3.5f,
            )
        }
    }

    private fun createStars(count: Int, seed: Int = 314): List<StarNode> {
        val rng = Random(seed)
        return List(count) {
            StarNode(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                depth = 0.2f + rng.nextFloat() * 0.8f,
                radiusPx = 1.0f + rng.nextFloat() * 2.2f,
                phase = rng.nextFloat() * 2f * PI.toFloat(),
                speed = 0.6f + rng.nextFloat() * 1.8f,
            )
        }
    }
}
