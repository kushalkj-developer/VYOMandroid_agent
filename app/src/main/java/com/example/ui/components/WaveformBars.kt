package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalOrbPalette
import com.example.voice.TargetFps
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val DEFAULT_BAR_COUNT = 48

/**
 * 48 audio-reactive gradient waveform bars below the orb.
 * Reads live audio directly inside the frame loop so parent screens never recompose,
 * and supports both 60 FPS and 30 FPS cadence.
 */
@Composable
fun WaveformBars(
    isListening: Boolean,
    audioLevelProvider: () -> Float,
    targetFps: TargetFps,
    modifier: Modifier = Modifier,
    barCount: Int = DEFAULT_BAR_COUNT,
) {
    val palette = LocalOrbPalette.current
    val latestPalette by rememberUpdatedState(palette)
    val latestListening by rememberUpdatedState(isListening)
    val latestProvider by rememberUpdatedState(audioLevelProvider)
    val latestTargetFps by rememberUpdatedState(targetFps)
    val cdWaveform = stringResource(R.string.cd_waveform)

    val frameTimeSec = remember { mutableFloatStateOf(0f) }
    val smoothedLevel = remember { mutableFloatStateOf(0f) }
    val frameTick = remember { mutableLongStateOf(0L) }
    val windows = remember(barCount) {
        FloatArray(barCount) { i ->
            sin((PI * (i + 0.5)) / barCount).pow(0.8).toFloat()
        }
    }

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        var lastTickNanos = startNanos
        var lastDrawNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val minInterval = if (latestTargetFps == TargetFps.FPS_30) 31_000_000L else 0L
                if (minInterval > 0L && now - lastDrawNanos < minInterval) {
                    return@withFrameNanos
                }
                lastDrawNanos = now

                val dt = min(0.05f, (now - lastTickNanos) / 1_000_000_000f).coerceAtLeast(0f)
                lastTickNanos = now

                val target = (latestProvider().coerceIn(0f, 100f)) / 100f
                val cur = smoothedLevel.floatValue
                val rate = if (target > cur) 14f else 6f
                smoothedLevel.floatValue = cur + (target - cur) * min(1f, dt * rate)
                frameTimeSec.floatValue = (now - startNanos) / 1_000_000_000f
                frameTick.longValue = now
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .testTag("waveform_container")
            .semantics { contentDescription = cdWaveform },
    ) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick.longValue

        val t = frameTimeSec.floatValue
        val cur = smoothedLevel.floatValue
        val listening = latestListening

        val totalW = size.width
        val totalH = size.height
        if (totalW <= 0f || totalH <= 0f) return@Canvas

        val gap = (totalW / barCount) * 0.42f
        val barWidth = ((totalW - gap * (barCount - 1)) / barCount).coerceIn(2.dp.toPx(), 5.dp.toPx())
        val actualTotalW = barCount * barWidth + (barCount - 1) * gap
        val startX = (totalW - actualTotalW) / 2f
        val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

        val gradient = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to latestPalette.accent,
                0.5f to latestPalette.mid,
                1.0f to latestPalette.primary,
            ),
            startY = 0f,
            endY = totalH,
        )

        for (i in 0 until barCount) {
            val win = windows[i]
            val rawFrac = if (listening) {
                val jitter = 0.55f + 0.45f * sin(t * (2.2f + (i % 7) * 0.85f) + i * 1.7f)
                cur * win * jitter * 1.25f
            } else {
                0.08f + 0.05f * sin(t * 1.6f + i * 0.55f) * win
            }
            val frac = rawFrac.coerceIn(0.03f, 1f)
            val barH = totalH * frac
            val x = startX + i * (barWidth + gap)
            val top = totalH - barH
            val alpha = 0.45f + 0.55f * frac

            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, top),
                size = Size(barWidth, barH),
                cornerRadius = corner,
                alpha = alpha,
            )
        }
    }
}
