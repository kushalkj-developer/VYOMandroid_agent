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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextFaint
import java.util.Locale

/**
 * Glass live transcript card ported from Jarvis.ui Home.tsx:
 * tactical corner brackets, recognizer badge, live finalized feed,
 * and blinking golden interim text cursor.
 */
@Composable
fun TranscriptPanel(
    transcript: String,
    interim: String,
    speechSupported: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val shape = RoundedCornerShape(12.dp)
    val cursorTransition = rememberInfiniteTransition(label = "cursor_pulse")
    val cursorAlpha by cursorTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cursor_alpha",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardDark.copy(alpha = 0.85f))
            .border(1.dp, palette.borderSoft, shape)
            .testTag("transcript_panel"),
    ) {
        HudBrackets()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.transcript_header).uppercase(Locale.US),
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.primary.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (transcript.isNotEmpty() || interim.isNotEmpty()) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.testTag("clear_transcript_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.transcript_clear_desc),
                                tint = TextDim,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, palette.accentBorderSoft, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (speechSupported) R.string.transcript_badge_supported
                                else R.string.transcript_badge_unavailable,
                            ).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                letterSpacing = 1.4.sp,
                            ),
                            color = palette.accent,
                            maxLines = 1,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (transcript.isEmpty() && interim.isEmpty()) {
                    Text(
                        text = stringResource(R.string.transcript_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextFaint,
                        modifier = Modifier.testTag("transcript_readout"),
                    )
                } else {
                    if (transcript.isNotEmpty()) {
                        Text(
                            text = transcript,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextBody,
                            modifier = Modifier.testTag("transcript_readout"),
                        )
                    }
                    if (interim.isNotEmpty()) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = palette.accent.copy(alpha = 0.72f),
                                        fontStyle = FontStyle.Italic,
                                    ),
                                ) {
                                    append(interim)
                                    append(" ")
                                }
                                withStyle(
                                    SpanStyle(
                                        color = palette.accent.copy(alpha = cursorAlpha),
                                    ),
                                ) {
                                    append("▍")
                                }
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
    }
}
