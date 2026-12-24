package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.voice.VoiceEngineStatus
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.roundToInt

/**
 * JARVIS-style telemetry panel. Collects liveAudioLevel locally so high-frequency
 * meter updates never recompose parent screens.
 */
@Composable
fun HudTelemetry(
    status: VoiceEngineStatus,
    liveAudioLevel: StateFlow<Float>,
    isListening: Boolean,
    modifier: Modifier = Modifier,
    isDeepReasoning: Boolean = false,
    lastTurnLatencyMs: Long = 0L,
    sessionEstimatedTokens: Int = 0,
) {
    val palette = LocalOrbPalette.current
    val audioLevel by liveAudioLevel.collectAsStateWithLifecycle()
    val levelInt = audioLevel.roundToInt().coerceIn(0, 100)
    val coreFreq = 42f + levelInt * 0.86f
    val ringVel = if (isListening) 3 else 1
    val shape = RoundedCornerShape(12.dp)
    val isLockdown = palette.mode == OrbThemeMode.CRIMSON_LOCKDOWN
    val lockdownBorderAlpha = if (isLockdown) {
        val pulse = rememberInfiniteTransition(label = "lockdown_pulse")
        pulse.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "lockdown_alpha",
        ).value
    } else {
        1f
    }
    val cardBorderColor = if (isLockdown) {
        palette.primary.copy(alpha = lockdownBorderAlpha)
    } else {
        palette.borderSoft
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardDark.copy(alpha = 0.88f))
            .border(1.dp, cardBorderColor, shape)
            .testTag("telemetry_panel"),
    ) {
        HudBrackets()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.container)
                            .border(1.dp, palette.borderMed, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = stringResource(R.string.cd_radar_emblem),
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column {
                        Text(
                            text = stringResource(R.string.hud_brand_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.hud_brand_subtitle).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primary.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(status = status, isDeepReasoning = isDeepReasoning)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetricCell(
                    label = stringResource(R.string.metric_audio_level),
                    value = String.format(Locale.US, "%03d", levelInt),
                    valueTag = "audio_level_display",
                )
                MetricCell(
                    label = stringResource(R.string.metric_core_freq),
                    value = String.format(Locale.US, "%.1f", coreFreq),
                    valueTag = "core_freq_display",
                )
                MetricCell(
                    label = stringResource(R.string.metric_ring_vel),
                    value = "×$ringVel",
                    valueTag = "ring_velocity_display",
                )
                FpsMetricCell()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(BorderSubtle)
                    .testTag("audio_level_bar"),
            ) {
                val fraction = (levelInt / 100f).coerceIn(0f, 1f)
                if (fraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(palette.primary, palette.accent),
                                ),
                            ),
                    )
                }
            }

            if (lastTurnLatencyMs > 0L || sessionEstimatedTokens > 0) {
                val tokenLabel = if (sessionEstimatedTokens >= 1000) {
                    String.format(Locale.US, "%.1fk tok", sessionEstimatedTokens / 1000f)
                } else {
                    "$sessionEstimatedTokens tok"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricCell(
                        label = "TURN LATENCY",
                        value = if (lastTurnLatencyMs > 0L) "${lastTurnLatencyMs}ms" else "--",
                        valueTag = "telemetry_latency_display",
                    )
                    MetricCell(
                        label = "SESSION TOKENS",
                        value = tokenLabel,
                        valueTag = "telemetry_tokens_display",
                    )
                }
            }
        }
    }
}

@Composable
fun StatusBadge(
    status: VoiceEngineStatus,
    modifier: Modifier = Modifier,
    isDeepReasoning: Boolean = false,
) {
    val infinite = rememberInfiniteTransition(label = "status_blink")
    val blinkAlpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "blink_alpha",
    )

    val palette = LocalOrbPalette.current
    val (labelRes, bg, borderColor, textColor) = when (status) {
        VoiceEngineStatus.IDLE -> BadgeStyle(
            R.string.status_standby,
            MutedDark,
            BorderSubtle,
            TextMuted,
        )

        VoiceEngineStatus.WAKE_STANDBY -> BadgeStyle(
            R.string.status_wake_standby,
            palette.container,
            palette.borderMed,
            palette.accent,
        )

        VoiceEngineStatus.REQUESTING -> BadgeStyle(
            R.string.status_linking,
            palette.container,
            palette.borderMed,
            palette.mid,
        )

        VoiceEngineStatus.LISTENING -> BadgeStyle(
            R.string.status_listening,
            palette.container,
            palette.accentBorderMed,
            palette.accent,
        )

        VoiceEngineStatus.THINKING -> BadgeStyle(
            if (isDeepReasoning) R.string.status_deep_reasoning else R.string.status_thinking,
            palette.container,
            if (isDeepReasoning) palette.accentBorderMed else palette.borderMed,
            if (isDeepReasoning) palette.accent else palette.mid,
        )

        VoiceEngineStatus.SPEAKING -> BadgeStyle(
            R.string.status_speaking,
            palette.container,
            palette.accentBorderMed,
            palette.accent,
        )

        VoiceEngineStatus.SIMULATED -> BadgeStyle(
            R.string.status_simulated,
            palette.container,
            palette.borderStrong,
            palette.primary,
        )
    }

    val badgeAlpha = if (
        status == VoiceEngineStatus.LISTENING ||
        status == VoiceEngineStatus.THINKING ||
        status == VoiceEngineStatus.SPEAKING
    ) {
        blinkAlpha
    } else {
        1f
    }
    Box(
        modifier = modifier
            .alpha(badgeAlpha)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("status_badge"),
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = textColor,
            maxLines = 1,
        )
    }
}

private data class BadgeStyle(
    val labelRes: Int,
    val background: Color,
    val border: Color,
    val textColor: Color,
)

@Composable
private fun MetricCell(
    label: String,
    value: String,
    valueTag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = TextDim,
            maxLines = 1,
        )
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = LocalOrbPalette.current.accent,
            maxLines = 1,
            modifier = Modifier.testTag(valueTag),
        )
    }
}

@Composable
private fun FpsMetricCell() {
    var fps by remember { mutableIntStateOf(60) }
    LaunchedEffect(Unit) {
        var frames = 0
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                frames += 1
                val elapsedMs = (now - lastNanos) / 1_000_000.0
                if (elapsedMs >= 500.0) {
                    fps = ((frames * 1000.0) / elapsedMs).roundToInt().coerceIn(1, 144)
                    frames = 0
                    lastNanos = now
                }
            }
        }
    }

    MetricCell(
        label = stringResource(R.string.metric_fps),
        value = fps.toString(),
        valueTag = "fps_display",
    )
}
