package com.example.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalette
import com.example.system.CapturedNotification
import com.example.system.NotificationFeedStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PseudoOsNotificationShadeOverlay(
    visible: Boolean,
    palette: PseudoOsPalette,
    pseudoConfig: PseudoOsConfig,
    notifications: List<CapturedNotification>,
    notificationAccessEnabled: Boolean,
    timeText: String,
    dateText: String,
    onReply: (key: String, text: String) -> Unit,
    onOpenControlCentre: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it / 4 },
        exit = fadeOut() + slideOutVertically { -it / 4 },
    ) {
        val context = LocalContext.current
        var replyingKey by remember { mutableStateOf<String?>(null) }
        var replyDraft by remember { mutableStateOf("") }

        PseudoOsOverlayBackdrop(
            palette = palette,
            config = pseudoConfig,
            scrimAlpha = 0.72f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("pseudo_os_shade_root"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        if (palette.id == PseudoOsId.NOTHING_OS) {
                            DotMatrixClockDisplay(timeText = timeText, activeColor = Color.White, dotAccentColor = palette.accent, dotSizeDp = 3.dp)
                        } else {
                            Text(timeText, color = palette.onSurface, fontFamily = palette.displayFont, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("$dateText  •  ${notifications.size} alerts", color = palette.muted, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onOpenControlCentre) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Open Control Centre", tint = palette.accent)
                        }
                        if (notifications.isNotEmpty()) {
                            IconButton(onClick = { NotificationFeedStore.clear() }) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear all notifications", tint = palette.onSurface)
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("pseudo_os_shade_close_btn"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Notification Shade", tint = palette.onSurface)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (!notificationAccessEnabled) {
                    PseudoOsGlassCard(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(18.dp),
                        ) {
                            Text("Connect Live Notifications", color = palette.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                "Grant Notification Access to stream real Android alerts from JarvisNotificationListenerService and send quick replies.",
                                color = palette.muted,
                                fontSize = 13.sp,
                            )
                            Button(
                                onClick = {
                                    runCatching { context.startActivity(NotificationFeedStore.buildListenerSettingsIntent()) }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color(0xFF0A0F18)),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Enable Notification Access")
                            }
                        }
                    }
                } else if (notifications.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.NotificationsNone, contentDescription = null, tint = palette.muted, modifier = Modifier.size(40.dp))
                            Text("All caught up", color = palette.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("No unread alerts in your feed right now.", color = palette.muted, fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        items(notifications, key = { it.key }) { item ->
                            val isReplying = replyingKey == item.key
                            val timeLabel = remember(item.timestampMillis) {
                                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.timestampMillis))
                            }
                            PseudoOsGlassCard(
                                palette = palette,
                                shape = RoundedCornerShape(
                                    when (palette.id) {
                                        PseudoOsId.NOTHING_OS -> 20.dp
                                        PseudoOsId.PIXEL -> 26.dp
                                        PseudoOsId.ONE_UI -> 26.dp
                                        else -> 22.dp
                                    },
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (item.isHighPriority) palette.accent.copy(alpha = 0.7f) else palette.border,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(14.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = item.appLabel.uppercase(Locale.getDefault()),
                                            color = palette.accent,
                                            fontFamily = palette.monoFont,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(timeLabel, color = palette.muted, fontFamily = palette.monoFont, fontSize = 10.sp)
                                    }
                                    if (item.title.isNotBlank()) {
                                        Text(
                                            text = item.title,
                                            color = palette.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (item.body.isNotBlank()) {
                                        Text(
                                            text = item.body,
                                            color = palette.muted,
                                            fontSize = 13.sp,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                if (isReplying) {
                                                    replyingKey = null
                                                    replyDraft = ""
                                                } else {
                                                    replyingKey = item.key
                                                    replyDraft = ""
                                                }
                                            },
                                            border = BorderStroke(1.dp, palette.border),
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(if (isReplying) "Cancel" else "Reply", color = palette.accent, fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { NotificationFeedStore.removeByKey(item.key) },
                                            border = BorderStroke(1.dp, palette.border),
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text("Dismiss", color = palette.muted, fontSize = 12.sp)
                                        }
                                    }

                                    if (isReplying) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            OutlinedTextField(
                                                value = replyDraft,
                                                onValueChange = { replyDraft = it },
                                                placeholder = { Text("Quick reply...", color = palette.muted) },
                                                singleLine = true,
                                                shape = CircleShape,
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = palette.accent,
                                                    unfocusedBorderColor = palette.border,
                                                    focusedTextColor = palette.onSurface,
                                                    unfocusedTextColor = palette.onSurface,
                                                ),
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            IconButton(
                                                onClick = {
                                                    if (replyDraft.isNotBlank()) {
                                                        onReply(item.key, replyDraft)
                                                        replyingKey = null
                                                        replyDraft = ""
                                                    }
                                                },
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send Reply", tint = palette.accent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
