package com.example.live

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TextBody
import com.example.ui.theme.VoidBlack
import kotlin.math.roundToInt

/**
 * Futuristic dark-obsidian + amber/gold AR Targeting HUD drawn directly over
 * the CameraX live preview card (or frozen inspection snapshot).
 * Maps normalized 0..1000 Gemini bounding boxes into tappable reticles and callouts.
 */
@Composable
fun ArCameraHudOverlay(
    boxes: List<ArVisionTargetBox>,
    selectedBoxId: String?,
    isScanning: Boolean,
    frozenBitmap: android.graphics.Bitmap?,
    onSelectBox: (ArVisionTargetBox) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val density = LocalDensity.current

    val transition = rememberInfiniteTransition(label = "ar_scan_sweep")
    val sweepFraction by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sweep_y",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("ar_camera_hud_overlay"),
    ) {
        val frozenImg = remember(frozenBitmap) { frozenBitmap?.asImageBitmap() }
        if (frozenImg != null) {
            Image(
                bitmap = frozenImg,
                contentDescription = "Frozen AR inspection frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val bracketLen = 18.dp.toPx()
            val inset = 8.dp.toPx()
            val reticleColor = palette.accent.copy(alpha = 0.72f)
            val strokePx = 1.6.dp.toPx()

            // Outer HUD targeting brackets
            // Top-left
            drawLine(reticleColor, Offset(inset, inset), Offset(inset + bracketLen, inset), strokePx)
            drawLine(reticleColor, Offset(inset, inset), Offset(inset, inset + bracketLen), strokePx)
            // Top-right
            drawLine(reticleColor, Offset(w - inset - bracketLen, inset), Offset(w - inset, inset), strokePx)
            drawLine(reticleColor, Offset(w - inset, inset), Offset(w - inset, inset + bracketLen), strokePx)
            // Bottom-left
            drawLine(reticleColor, Offset(inset, h - inset - bracketLen), Offset(inset, h - inset), strokePx)
            drawLine(reticleColor, Offset(inset, h - inset), Offset(inset + bracketLen, h - inset), strokePx)
            // Bottom-right
            drawLine(reticleColor, Offset(w - inset - bracketLen, h - inset), Offset(w - inset, h - inset), strokePx)
            drawLine(reticleColor, Offset(w - inset, h - inset - bracketLen), Offset(w - inset, h - inset), strokePx)

            if (isScanning || boxes.isEmpty()) {
                val sweepY = h * sweepFraction
                drawLine(
                    color = palette.primary.copy(alpha = if (isScanning) 0.85f else 0.35f),
                    start = Offset(inset, sweepY),
                    end = Offset(w - inset, sweepY),
                    strokeWidth = if (isScanning) 2.dp.toPx() else 1.dp.toPx(),
                )
            }

            boxes.forEach { box ->
                val rect = box.toCanvasRect(w, h)
                val selected = box.id == selectedBoxId
                val boxColor = if (selected) Color.White else palette.primary
                drawRect(
                    color = boxColor,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width().coerceAtLeast(16f), rect.height().coerceAtLeast(16f)),
                    style = Stroke(width = if (selected) 2.4.dp.toPx() else 1.6.dp.toPx()),
                )
                // Leader line toward top edge callout
                drawLine(
                    color = boxColor.copy(alpha = 0.85f),
                    start = Offset(rect.centerX(), rect.top),
                    end = Offset(rect.centerX(), (rect.top - 12.dp.toPx()).coerceAtLeast(inset)),
                    strokeWidth = 1.2.dp.toPx(),
                )
            }
        }

        // Tappable object labels positioned cleanly near mapped bounding boxes
        boxes.forEach { box ->
            val rect = remember(box, widthPx, heightPx) { box.toCanvasRect(widthPx, heightPx) }
            val isSelected = box.id == selectedBoxId
            val xOff = rect.left.roundToInt().coerceIn(8, (widthPx - 140f).roundToInt().coerceAtLeast(8))
            val yOff = (rect.top - 36f).roundToInt().coerceIn(38, (heightPx - 44f).roundToInt().coerceAtLeast(38))

            Box(
                modifier = Modifier
                    .offset { IntOffset(xOff, yOff) }
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSelected) palette.primary else VoidBlack.copy(alpha = 0.84f))
                    .border(1.dp, if (isSelected) Color.White else palette.accent, RoundedCornerShape(6.dp))
                    .clickable { onSelectBox(box) }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("ar_callout_${box.id}"),
            ) {
                Text(
                    text = box.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = if (isSelected) VoidBlack else palette.accent,
                    maxLines = 1,
                )
            }
        }

        // Selected item explanation strip at bottom-left
        val activeBox = boxes.firstOrNull { it.id == selectedBoxId }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (activeBox != null && activeBox.summary.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardDark.copy(alpha = 0.90f))
                        .border(1.dp, palette.borderMed, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("ar_selected_detail"),
                ) {
                    Text(
                        text = activeBox.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 9.sp),
                        color = palette.accent,
                    )
                    Text(
                        text = activeBox.summary,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = TextBody,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                val badgeText = when {
                    frozenBitmap != null && boxes.isNotEmpty() -> "FROZEN · ${boxes.size} TARGETS"
                    frozenBitmap != null -> "FRAME FROZEN · READY TO SCAN"
                    isScanning -> "AR VISION SCANNING..."
                    boxes.isNotEmpty() -> "AR HUD · ${boxes.size} TARGETS"
                    else -> "AR TELEMETRY READY"
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(VoidBlack.copy(alpha = 0.72f))
                        .border(1.dp, palette.borderSoft, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 9.sp),
                        color = palette.accent,
                    )
                }
            }
        }
    }
}
