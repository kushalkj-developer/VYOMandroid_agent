package com.example.launcher.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsPalette

/**
 * Applies a real Android 12+ (`RenderEffect` via `Modifier.blur`) frost behind Pseudo-OS
 * overlays while letting the live 3D VYOM Orb breathe underneath. Falls back gracefully to a
 * tinted scrim on API < 31 or when the user disables glass blur.
 */
fun Modifier.pseudoOsBackdropBlur(
    enabled: Boolean,
    radius: Dp = 18.dp,
): Modifier {
    if (!enabled || radius <= 0.dp) return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius)
    } else {
        this
    }
}

@Composable
fun PseudoOsOverlayBackdrop(
    palette: PseudoOsPalette,
    config: PseudoOsConfig,
    modifier: Modifier = Modifier,
    scrimAlpha: Float = 0.62f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pseudoOsBackdropBlur(enabled = config.enableGlassBlur, radius = 24.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            palette.glassTint.copy(alpha = (scrimAlpha + 0.14f).coerceAtMost(0.90f)),
                            palette.glassTint.copy(alpha = scrimAlpha.coerceIn(0.28f, 0.85f)),
                            Color.Black.copy(alpha = (scrimAlpha + 0.22f).coerceAtMost(0.94f)),
                        ),
                    ),
                ),
        )
        content()
    }
}

@Composable
fun PseudoOsGlassCard(
    palette: PseudoOsPalette,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(palette.cardRadiusDp),
    color: Color = palette.surface,
    border: BorderStroke? = BorderStroke(1.dp, palette.border),
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        shape = shape,
        color = color,
        border = border,
        modifier = modifier,
    ) {
        Box(content = content)
    }
}

/**
 * Crisp Canvas-rendered 5x7 dot-matrix clock glyph display for Nothing OS authenticity.
 */
@Composable
fun DotMatrixClockDisplay(
    timeText: String,
    activeColor: Color,
    dotAccentColor: Color = Color(0xFFD71921),
    inactiveAlpha: Float = 0.13f,
    dotSizeDp: Dp = 4.5.dp,
    modifier: Modifier = Modifier,
) {
    val clean = timeText.ifBlank { "12:00" }
    val colsPerGlyph = 5
    val rows = 7
    val gapCols = 1
    val totalCols = clean.sumOf { ch ->
        if (ch == ':') 2 + gapCols else colsPerGlyph + gapCols
    } - gapCols

    Canvas(
        modifier = modifier
            .width(dotSizeDp * (totalCols * 1.45f))
            .height(dotSizeDp * (rows * 1.45f)),
    ) {
        val cellW = size.width / totalCols.coerceAtLeast(1)
        val cellH = size.height / rows
        val radius = minOf(cellW, cellH) * 0.36f
        var colOffset = 0
        clean.forEach { ch ->
            val matrix = dotMatrixGlyph(ch)
            val widthCols = if (ch == ':') 2 else colsPerGlyph
            for (r in 0 until rows) {
                val rowBits = matrix.getOrElse(r) { "" }
                for (c in 0 until widthCols) {
                    val lit = rowBits.getOrNull(c) == '#'
                    val cx = (colOffset + c + 0.5f) * cellW
                    val cy = (r + 0.5f) * cellH
                    val color = when {
                        ch == ':' && lit -> dotAccentColor
                        lit -> activeColor
                        else -> activeColor.copy(alpha = inactiveAlpha)
                    }
                    drawCircle(color = color, radius = radius, center = Offset(cx, cy))
                }
            }
            colOffset += widthCols + gapCols
        }
    }
}

private fun dotMatrixGlyph(ch: Char): List<String> = when (ch) {
    '0' -> listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###.")
    '1' -> listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.")
    '2' -> listOf(".###.", "#...#", "....#", "..##.", ".#...", "#....", "#####")
    '3' -> listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####.")
    '4' -> listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.")
    '5' -> listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###.")
    '6' -> listOf(".###.", "#....", "####.", "#...#", "#...#", "#...#", ".###.")
    '7' -> listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#...")
    '8' -> listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.")
    '9' -> listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##..")
    ':' -> listOf("..", "##", "##", "..", "##", "##", "..")
    else -> listOf(".....", ".....", ".....", ".....", ".....", ".....", ".....")
}
