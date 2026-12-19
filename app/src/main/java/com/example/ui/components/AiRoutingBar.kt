package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.GroundingSource

/**
 * Compact Smart API Routing toggle chip: AUTO (smart classifier) vs PRO (forced deep reasoning + Search).
 */
@Composable
fun ProModeChip(
    proModeEnabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "pro_mode_chip",
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (proModeEnabled) palette.primary else MutedDark)
            .border(
                width = 1.dp,
                color = if (proModeEnabled) palette.accent else BorderSubtle,
                shape = CircleShape,
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = if (proModeEnabled) Icons.Rounded.AutoAwesome else Icons.Rounded.Bolt,
            contentDescription = stringResource(R.string.pro_mode_title),
            tint = if (proModeEnabled) VoidBlack else palette.accent,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(
                if (proModeEnabled) R.string.pro_mode_chip_label else R.string.pro_mode_auto_label,
            ),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (proModeEnabled) VoidBlack else TextBody,
            maxLines = 1,
        )
    }
}

/**
 * Compact error recovery card with one-tap Retry and Open in Gemini App share fallback.
 */
@Composable
fun AiErrorRecoveryCard(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onOpenGemini: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardDark.copy(alpha = 0.94f))
            .border(1.dp, DestructiveRed.copy(alpha = 0.55f), shape)
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 10.dp)
            .testTag("ai_error_recovery_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = DestructiveRed,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = TextBody,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("ai_error_dismiss_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.error_dismiss_cd),
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canRetry) {
                Button(
                    onClick = onRetry,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("ai_error_retry_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.error_retry_btn),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            }
            OutlinedButton(
                onClick = onOpenGemini,
                shape = CircleShape,
                border = BorderStroke(1.dp, palette.accentBorderSoft),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("ai_error_open_gemini_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.error_open_gemini_btn),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Compact scrollable chips showing verified Google Search grounding citations.
 */
@Composable
fun GroundingSourcesRow(
    sources: List<GroundingSource>,
    modifier: Modifier = Modifier,
) {
    if (sources.isEmpty()) return
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("grounding_sources_row"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sources.forEachIndexed { idx, src ->
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(MutedDark.copy(alpha = 0.9f))
                    .border(1.dp, palette.borderSoft, CircleShape)
                    .clickable {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(src.uri)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        } catch (_: Exception) {
                            // No browser installed.
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("grounding_source_$idx"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = src.title.take(26),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
