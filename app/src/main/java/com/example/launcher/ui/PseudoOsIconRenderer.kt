package com.example.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherRepository
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PseudoOsAppTile(
    entry: LauncherAppEntry,
    palette: PseudoOsPalette,
    iconPackPackage: String,
    monochrome: Boolean,
    showLabel: Boolean,
    unreadCount: Int,
    showDots: Boolean,
    showCounts: Boolean,
    dimmedByFocus: Boolean = false,
    iconSize: Dp = 54.dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bitmap by remember(entry.packageName, entry.activityClassName, iconPackPackage) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(entry.packageName, entry.activityClassName, iconPackPackage) {
        bitmap = withContext(Dispatchers.IO) {
            LauncherRepository.loadAppIconBitmap(context, entry, iconPackPackage, sizePx = 144)
        }
    }

    val colorFilter = remember(monochrome, palette.id) {
        if (monochrome) {
            val matrix = ColorMatrix().apply { setToSaturation(0f) }
            ColorFilter.colorMatrix(matrix)
        } else {
            null
        }
    }

    val iconShape = remember(palette.iconMask) { palette.iconShape() }
    val isNothing = palette.id == PseudoOsId.NOTHING_OS
    val badgeBg = if (isNothing) palette.accent else palette.primary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .alpha(if (dimmedByFocus) 0.42f else 1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("pseudo_os_app_${entry.packageName}"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = iconShape,
                color = if (monochrome) Color(0xFF1A1A1A) else palette.surfaceElevated.copy(alpha = 0.72f),
                border = if (isNothing) {
                    BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                } else {
                    BorderStroke(0.8.dp, palette.border.copy(alpha = 0.45f))
                },
                modifier = Modifier.size(iconSize),
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.displayLabel,
                        contentScale = ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier
                            .size(iconSize)
                            .clip(iconShape),
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = entry.displayLabel.take(2).uppercase(),
                            color = if (monochrome) Color.White else palette.accent,
                            fontFamily = palette.displayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                }
            }

            if (showDots && unreadCount > 0 && !dimmedByFocus) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(
                            horizontal = if (showCounts && unreadCount > 1) 5.dp else 4.dp,
                            vertical = if (showCounts && unreadCount > 1) 2.dp else 4.dp,
                        ),
                ) {
                    if (showCounts && unreadCount > 1) {
                        Text(
                            text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                            color = if (isNothing) Color.White else Color(0xFF0A0F18),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = palette.monoFont,
                        )
                    }
                }
            }
        }

        if (showLabel) {
            Text(
                text = entry.displayLabel,
                color = palette.onSurface.copy(alpha = 0.92f),
                fontFamily = palette.bodyFont,
                fontSize = if (isNothing) 10.sp else 11.sp,
                fontWeight = if (isNothing) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 76.dp),
            )
        }
    }
}
