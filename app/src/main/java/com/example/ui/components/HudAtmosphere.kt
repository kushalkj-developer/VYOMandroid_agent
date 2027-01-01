package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalMotionAtmosphere
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.LocalUiSurfaceStyle
import com.example.ui.theme.MotionAtmosphere
import com.example.ui.theme.UiSurfaceStyle
import com.example.ui.theme.VoidBlack
import kotlin.math.hypot
import kotlin.math.max

/**
 * Full-screen adaptive VYOM cockpit backdrop cached per layout size via drawWithCache.
 * Adapts to all 4 [UiSurfaceStyle] presets and dynamically tints from [LocalOrbPalette].
 * Idle breathing glow only allocates an infinite transition in [MotionAtmosphere.EXPRESSIVE_LIVING].
 */
@Composable
fun HudAtmosphere(modifier: Modifier = Modifier) {
    val paletteState = rememberUpdatedState(LocalOrbPalette.current)
    val surfaceStyle = LocalUiSurfaceStyle.current
    val motion = LocalMotionAtmosphere.current

    val breatheAlpha = if (motion == MotionAtmosphere.EXPRESSIVE_LIVING) {
        val infinite = rememberInfiniteTransition(label = "hud_atmosphere_breathe")
        val value by infinite.animateFloat(
            initialValue = 0.86f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "hud_breathe_alpha",
        )
        value
    } else {
        1f
    }
    val breatheState = rememberUpdatedState(breatheAlpha)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val pal = paletteState.value
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) {
                    return@drawWithCache onDrawBehind {
                        drawRect(color = VoidBlack)
                    }
                }

                val cx = w * 0.5f
                val cy = h * 0.34f
                val maxDist = hypot(w * 0.5f, h * 0.5f).coerceAtLeast(1f)

                when (surfaceStyle) {
                    UiSurfaceStyle.OBSIDIAN_GLASS -> {
                        val gridPath = Path()
                        val cellPx = 54.dp.toPx().coerceAtLeast(16f)
                        var x = 0f
                        while (x <= w) {
                            gridPath.moveTo(x, 0f)
                            gridPath.lineTo(x, h)
                            x += cellPx
                        }
                        var y = 0f
                        while (y <= h) {
                            gridPath.moveTo(0f, y)
                            gridPath.lineTo(w, y)
                            y += cellPx
                        }

                        val gridBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to pal.primary.copy(alpha = 0.065f),
                                0.45f to pal.primary.copy(alpha = 0.03f),
                                0.85f to Color.Transparent,
                                1.0f to Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = (maxDist * 0.95f).coerceAtLeast(1f),
                        )
                        val glowBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to pal.primary.copy(alpha = 0.16f),
                                0.34f to pal.accent.copy(alpha = 0.055f),
                                0.72f to Color.Transparent,
                                1.0f to Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = (max(w, h) * 0.62f).coerceAtLeast(1f),
                        )
                        val vignetteBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.45f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.74f),
                            ),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = (maxDist * 1.1f).coerceAtLeast(1f),
                        )
                        val scanPitch = 4.dp.toPx().coerceAtLeast(4f)
                        val scanPath = Path()
                        var sy = scanPitch
                        while (sy < h) {
                            scanPath.moveTo(0f, sy)
                            scanPath.lineTo(w, sy)
                            sy += scanPitch
                        }
                        val scanStroke = Stroke(width = scanPitch * 0.4f)
                        val gridStroke = Stroke(width = 1f)
                        val scanColor = Color.Black.copy(alpha = 0.075f)

                        onDrawBehind {
                            drawRect(color = VoidBlack)
                            drawPath(path = gridPath, brush = gridBrush, style = gridStroke)
                            drawRect(brush = glowBrush, alpha = breatheState.value.coerceIn(0.7f, 1.25f))
                            drawRect(brush = vignetteBrush)
                            drawPath(path = scanPath, color = scanColor, style = scanStroke)
                        }
                    }

                    UiSurfaceStyle.MINIMAL_CONSOLE -> {
                        val crossColor = pal.primary.copy(alpha = 0.12f)
                        val dotStep = 44.dp.toPx().coerceAtLeast(24f)
                        val glowBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to pal.primary.copy(alpha = 0.09f),
                                0.52f to Color.Transparent,
                                1.0f to Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = (max(w, h) * 0.55f).coerceAtLeast(1f),
                        )
                        val axisColor = pal.borderSoft.copy(alpha = 0.35f)
                        val dotPositions = ArrayList<Offset>()
                        var dx = dotStep * 0.5f
                        while (dx < w) {
                            var dy = dotStep * 0.5f
                            while (dy < h) {
                                dotPositions.add(Offset(dx, dy))
                                dy += dotStep
                            }
                            dx += dotStep
                        }
                        onDrawBehind {
                            drawRect(color = Color(0xFF040507))
                            drawRect(brush = glowBrush, alpha = breatheState.value.coerceIn(0.8f, 1.15f))
                            drawLine(axisColor, Offset(cx, 0f), Offset(cx, h), strokeWidth = 1f)
                            drawLine(axisColor, Offset(0f, cy), Offset(w, cy), strokeWidth = 1f)
                            for (pt in dotPositions) {
                                drawCircle(color = crossColor, radius = 1.2f, center = pt)
                            }
                        }
                    }

                    UiSurfaceStyle.DEEP_HOLO_VOID -> {
                        val topBloom = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to pal.accent.copy(alpha = 0.22f),
                                0.32f to pal.primary.copy(alpha = 0.12f),
                                0.72f to Color.Transparent,
                                1.0f to Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = (max(w, h) * 0.68f).coerceAtLeast(1f),
                        )
                        val bottomHorizon = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.66f to Color.Transparent,
                                0.88f to pal.primary.copy(alpha = 0.07f),
                                1.0f to pal.accent.copy(alpha = 0.14f),
                            ),
                        )
                        val starRingColor = pal.accent.copy(alpha = 0.09f)
                        val ringRadius1 = max(w, h) * 0.36f
                        val ringRadius2 = max(w, h) * 0.52f
                        onDrawBehind {
                            drawRect(color = Color(0xFF020308))
                            drawRect(brush = topBloom, alpha = breatheState.value.coerceIn(0.75f, 1.3f))
                            drawRect(brush = bottomHorizon)
                            drawCircle(
                                color = starRingColor,
                                radius = ringRadius1,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.2f),
                            )
                            drawCircle(
                                color = pal.primary.copy(alpha = 0.06f),
                                radius = ringRadius2,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1f),
                            )
                        }
                    }

                    UiSurfaceStyle.TACTILE_HARDWARE -> {
                        val brushedColor = Color.White.copy(alpha = 0.018f)
                        val groovePitch = 6.dp.toPx().coerceAtLeast(5f)
                        val groovePath = Path()
                        var gy = groovePitch
                        while (gy < h) {
                            groovePath.moveTo(0f, gy)
                            groovePath.lineTo(w, gy)
                            gy += groovePitch
                        }
                        val grooveStroke = Stroke(width = 1f)
                        val topLight = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0xFF14161A),
                                0.25f to Color(0xFF0C0E12),
                                1.0f to Color(0xFF050608),
                            ),
                        )
                        val ledGlow = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to pal.primary.copy(alpha = 0.14f),
                                0.44f to pal.primary.copy(alpha = 0.03f),
                                1.0f to Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = (max(w, h) * 0.56f).coerceAtLeast(1f),
                        )
                        onDrawBehind {
                            drawRect(brush = topLight)
                            drawPath(path = groovePath, color = brushedColor, style = grooveStroke)
                            drawRect(brush = ledGlow, alpha = breatheState.value.coerceIn(0.8f, 1.15f))
                        }
                    }
                }
            },
    )
}

/**
 * HUD tactical themed corner brackets overlaid on glass panels using matchParentSize
 * so they always track the parent Box dimensions even inside scrollable containers.
 */
@Composable
fun BoxScope.HudBrackets(
    modifier: Modifier = Modifier,
    color: Color = LocalOrbPalette.current.borderStrong,
) {
    Canvas(modifier = modifier.matchParentSize()) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val len = 12.dp.toPx()
        val stroke = 2.dp.toPx()
        val w = size.width
        val h = size.height
        val half = stroke / 2f

        drawLine(color, Offset(half, half), Offset(len, half), stroke, StrokeCap.Square)
        drawLine(color, Offset(half, half), Offset(half, len), stroke, StrokeCap.Square)
        drawLine(color, Offset(w - len, half), Offset(w - half, half), stroke, StrokeCap.Square)
        drawLine(color, Offset(w - half, half), Offset(w - half, len), stroke, StrokeCap.Square)
        drawLine(color, Offset(half, h - len), Offset(half, h - half), stroke, StrokeCap.Square)
        drawLine(color, Offset(half, h - half), Offset(len, h - half), stroke, StrokeCap.Square)
        drawLine(color, Offset(w - len, h - half), Offset(w - half, h - half), stroke, StrokeCap.Square)
        drawLine(color, Offset(w - half, h - len), Offset(w - half, h - half), stroke, StrokeCap.Square)
    }
}
