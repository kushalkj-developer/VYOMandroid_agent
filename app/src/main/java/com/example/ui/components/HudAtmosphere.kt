package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.VoidBlack
import kotlin.math.hypot
import kotlin.math.max

/**
 * Full-screen JARVIS atmosphere backdrop cached per layout size via drawWithCache:
 * void black base, 54.dp themed HUD grid, ambient radial glow, edge vignette,
 * and subtle CRT scanlines — zero per-frame allocations and safe against zero-size passes.
 */
@Composable
fun HudAtmosphere(modifier: Modifier = Modifier) {
    val paletteState = rememberUpdatedState(LocalOrbPalette.current)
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
                val cy = h * 0.42f
                val maxDist = hypot(w * 0.5f, h * 0.5f).coerceAtLeast(1f)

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
                        0.0f to pal.primary.copy(alpha = 0.055f),
                        0.45f to pal.primary.copy(alpha = 0.03f),
                        0.85f to Color.Transparent,
                        1.0f to Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = (maxDist * 0.95f).coerceAtLeast(1f),
                )

                val glowBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to pal.primary.copy(alpha = 0.14f),
                        0.35f to pal.accent.copy(alpha = 0.045f),
                        0.70f to Color.Transparent,
                        1.0f to Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = (max(w, h) * 0.62f).coerceAtLeast(1f),
                )

                val vignetteBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.72f),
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
                val scanStroke = Stroke(width = scanPitch * 0.42f)
                val gridStroke = Stroke(width = 1f)
                val scanColor = Color.Black.copy(alpha = 0.08f)

                onDrawBehind {
                    drawRect(color = VoidBlack)
                    drawPath(path = gridPath, brush = gridBrush, style = gridStroke)
                    drawRect(brush = glowBrush)
                    drawRect(brush = vignetteBrush)
                    drawPath(path = scanPath, color = scanColor, style = scanStroke)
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
