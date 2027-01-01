package com.example.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.launcher.AppCategory
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherFolder
import com.example.launcher.LauncherRepository
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherAppTile(
    entry: LauncherAppEntry,
    iconPackPackage: String,
    iconSize: Dp,
    showLabel: Boolean,
    showNotificationDot: Boolean,
    showUnreadCount: Boolean,
    unreadCount: Int,
    shieldedByFocus: Boolean,
    iconShape: com.example.launcher.LauncherIconShape = com.example.launcher.LauncherIconShape.SQUIRCLE,
    neonFramesEnabled: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val palette = LocalOrbPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "tile_press_scale",
    )
    val pressTilt by animateFloatAsState(
        targetValue = if (pressed) -10f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "tile_press_tilt",
    )
    var bitmap by remember(entry.packageName, entry.activityClassName, iconPackPackage) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(entry.packageName, entry.activityClassName, iconPackPackage) {
        bitmap = withContext(Dispatchers.IO) {
            LauncherRepository.loadAppIconBitmap(context, entry, iconPackPackage)
        }
    }

    val tileShape = when (iconShape) {
        com.example.launcher.LauncherIconShape.CIRCLE -> CircleShape
        com.example.launcher.LauncherIconShape.SQUIRCLE -> RoundedCornerShape(16.dp)
        com.example.launcher.LauncherIconShape.ROUNDED_SQUARE -> RoundedCornerShape(8.dp)
        com.example.launcher.LauncherIconShape.PILL -> CircleShape
        com.example.launcher.LauncherIconShape.HEXAGON -> RoundedCornerShape(12.dp)
    }
    val neonBorder = if (neonFramesEnabled) BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.65f)) else null

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                cameraDistance = 12f * density
                scaleX = pressScale
                scaleY = pressScale
                rotationX = pressTilt
            }
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = palette.accent),
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .alpha(if (shieldedByFocus) 0.42f else 1f)
            .testTag("launcher_app_${entry.packageName}"),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            val privacyCfg = com.example.launcher.security.VyomPrivacyEngine.config.value
            val disguise = com.example.launcher.security.VyomPrivacyEngine.resolveDisguise(entry.packageName, privacyCfg)
            val bmp = bitmap
            if (disguise != null) {
                Surface(
                    shape = tileShape,
                    color = palette.container.copy(alpha = 0.92f),
                    border = neonBorder ?: BorderStroke(1.dp, palette.borderSoft),
                    modifier = Modifier.size(iconSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = disguise.preset.icon,
                            contentDescription = disguise.customLabel,
                            tint = palette.accent,
                            modifier = Modifier.size(iconSize * 0.54f),
                        )
                    }
                }
            } else if (bmp != null) {
                Surface(
                    shape = tileShape,
                    color = Color.Transparent,
                    border = neonBorder,
                    modifier = Modifier.size(iconSize),
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.displayLabel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(tileShape),
                    )
                }
            } else {
                Surface(
                    shape = tileShape,
                    color = MutedDark.copy(alpha = 0.85f),
                    border = neonBorder ?: BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.size(iconSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = entry.displayLabel.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.accent,
                        )
                    }
                }
            }

            if (shieldedByFocus) {
                Surface(
                    shape = CircleShape,
                    color = CardDark.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .offset(x = 4.dp, y = (-4).dp)
                        .size(20.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Shielded by Study Guard",
                            tint = palette.accent,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            } else if (showNotificationDot && unreadCount > 0) {
                val badgeText = if (showUnreadCount && unreadCount > 0) {
                    if (unreadCount > 9) "9+" else unreadCount.toString()
                } else {
                    ""
                }
                Surface(
                    shape = CircleShape,
                    color = palette.primary,
                    border = BorderStroke(1.dp, VoidBlack),
                    modifier = Modifier.offset(x = 4.dp, y = (-4).dp),
                ) {
                    if (badgeText.isNotEmpty()) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.sp,
                            ),
                            color = VoidBlack,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    } else {
                        Box(modifier = Modifier.size(10.dp))
                    }
                }
            }
        }

        if (showLabel) {
            Text(
                text = entry.displayLabel,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun LauncherOrbTrigger(
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val pulse by rememberInfiniteTransition(label = "orb_pulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_scale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("launcher_voice_orb_button"),
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            palette.primary.copy(alpha = 0.42f),
                            palette.primary.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Surface(
            shape = CircleShape,
            color = CardDark.copy(alpha = 0.85f),
            border = BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.72f)),
            modifier = Modifier.size(size * 0.64f),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.background(
                    Brush.radialGradient(
                        listOf(
                            palette.accent.copy(alpha = 0.34f),
                            palette.primary.copy(alpha = 0.16f),
                            VoidBlack.copy(alpha = 0.9f),
                        ),
                    ),
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Ask VYOM Voice Assistant",
                    tint = palette.accent,
                    modifier = Modifier.size(size * 0.28f),
                )
            }
        }
    }
}

@Composable
fun LauncherFolderTile(
    folder: LauncherFolder,
    iconSize: Dp,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("launcher_folder_${folder.id}"),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.82f),
            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
            modifier = Modifier.size(iconSize),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = folder.title,
                    tint = palette.accent,
                    modifier = Modifier.size(iconSize * 0.48f),
                )
            }
        }
        if (showLabel) {
            Text(
                text = folder.title,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun FolderExpansionDialog(
    folder: LauncherFolder,
    allApps: List<LauncherAppEntry>,
    iconPackPackage: String,
    badgeCounts: Map<String, Int>,
    showNotificationDots: Boolean,
    showUnreadCounts: Boolean,
    onLaunch: (LauncherAppEntry) -> Unit,
    onRemoveApp: (String) -> Unit,
    onRenameFolder: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var titleDraft by remember(folder.id, folder.title) { mutableStateOf(folder.title) }
    val folderApps = remember(folder.packageNames, allApps) {
        val byPkg = allApps.associateBy { it.packageName }
        folder.packageNames.mapNotNull { byPkg[it] }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    label = { Text("Folder name") },
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onRenameFolder(titleDraft) },
                    modifier = Modifier.testTag("launcher_folder_rename_save"),
                ) {
                    Icon(Icons.Rounded.Apps, contentDescription = "Save folder name", tint = palette.accent)
                }
            }
        },
        text = {
            if (folderApps.isEmpty()) {
                Text("Folder is empty.", color = TextMuted)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                ) {
                    items(folderApps, key = { it.packageName }) { app ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LauncherAppTile(
                                entry = app,
                                iconPackPackage = iconPackPackage,
                                iconSize = 48.dp,
                                showLabel = true,
                                showNotificationDot = showNotificationDots,
                                showUnreadCount = showUnreadCounts,
                                unreadCount = badgeCounts[app.packageName] ?: 0,
                                shieldedByFocus = false,
                                onClick = {
                                    onDismiss()
                                    onLaunch(app)
                                },
                                onLongClick = { onRemoveApp(app.packageName) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = palette.accent)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RenameCategoryDialog(
    entry: LauncherAppEntry,
    onSave: (String, AppCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var nameDraft by remember(entry.packageName) { mutableStateOf(entry.displayLabel) }
    var selectedCat by remember(entry.packageName) { mutableStateOf(entry.category) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text("Customize App", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true,
                    label = { Text("Display label") },
                    modifier = Modifier.fillMaxWidth().testTag("launcher_rename_input"),
                )
                Text("Category", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppCategory.entries.filterNot { it == AppCategory.ALL }.forEach { cat ->
                        FilterChip(
                            selected = selectedCat == cat,
                            onClick = { selectedCat = cat },
                            label = { Text(cat.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary.copy(alpha = 0.24f),
                                selectedLabelColor = palette.accent,
                            ),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = if (nameDraft.trim() == entry.label) "" else nameDraft.trim()
                    onSave(clean, selectedCat)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                modifier = Modifier.testTag("launcher_rename_save"),
            ) {
                Text("Save")
            }
        },
    )
}

@Composable
fun HiddenVaultDialog(
    hiddenApps: List<LauncherAppEntry>,
    vaultUnlocked: Boolean,
    iconPackPackage: String,
    hasCustomPin: Boolean = false,
    allowBiometric: Boolean = true,
    onUnlockWithPin: (String) -> Boolean = { false },
    onUnlock: () -> Unit,
    onLaunch: (LauncherAppEntry) -> Unit,
    onUnhide: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var authError by remember(vaultUnlocked) { mutableStateOf<String?>(null) }

    if (!vaultUnlocked) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            SecurityLockGateContent(
                title = "Hidden Apps Vault",
                subtitle = "Authenticate to view or restore hidden apps",
                hasCustomPin = hasCustomPin,
                allowBiometric = allowBiometric,
                errorMessage = authError,
                onPinSubmit = { pin ->
                    if (onUnlockWithPin(pin)) authError = null else authError = "Incorrect PIN. Try again."
                },
                onBiometricClick = onUnlock,
                onCancel = onDismiss,
            )
        }
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent)
                Text("Hidden Apps Vault", color = Color.White, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Vault", tint = TextMuted)
                }
            }
        },
        text = {
            if (hiddenApps.isEmpty()) {
                Text(
                    text = "No apps hidden yet. Long-press any app in the drawer and tap Hide in Vault.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hiddenApps.forEach { app ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MutedDark.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable {
                                        onDismiss()
                                        onLaunch(app)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                LauncherAppTile(
                                    entry = app,
                                    iconPackPackage = iconPackPackage,
                                    iconSize = 36.dp,
                                    showLabel = false,
                                    showNotificationDot = false,
                                    showUnreadCount = false,
                                    unreadCount = 0,
                                    shieldedByFocus = false,
                                    onClick = {
                                        onDismiss()
                                        onLaunch(app)
                                    },
                                    onLongClick = {},
                                )
                                Text(
                                    text = app.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBody,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { onUnhide(app.packageName) },
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f)),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.Visibility, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Unhide", color = palette.accent)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = palette.accent)
            }
        },
    )
}

@Composable
fun HostedAndroidWidgetCard(
    widgetId: Int,
    appWidgetHost: AppWidgetHost,
    appWidgetManager: AppWidgetManager,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context: Context = LocalContext.current
    val info = remember(widgetId) { runCatching { appWidgetManager.getAppWidgetInfo(widgetId) }.getOrNull() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardDark.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            if (info == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Widget unavailable", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onRemove) { Text("Remove", color = DestructiveRed) }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = info.loadLabel(context.packageManager).orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove widget", tint = TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        appWidgetHost.createView(ctx, widgetId, info).apply {
                            setAppWidget(widgetId, info)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp),
                )
            }
        }
    }
}
