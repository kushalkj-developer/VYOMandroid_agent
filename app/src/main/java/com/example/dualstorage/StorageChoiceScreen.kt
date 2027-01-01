package com.example.dualstorage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.launch

private val VerifiedEmerald = Color(0xFF4ADE80)

@Composable
fun StorageChoiceScreen(
    currentMode: StorageMode,
    connectedProjectId: String?,
    connectedUserEmail: String?,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onChooseLocalRoom: () -> Unit,
    onOpenUserFirebaseSetup: () -> Unit,
    onCopyLocalToCloud: (suspend () -> CopyMigrationReport)? = null,
    modifier: Modifier = Modifier,
) {
    if (canGoBack) {
        BackHandler(onBack = onBack)
    }

    val palette = LocalOrbPalette.current
    val scope = rememberCoroutineScope()
    var copying by remember { mutableStateOf(false) }
    var copyMessage by remember { mutableStateOf<String?>(null) }

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canGoBack) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("storage_choice_back_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose Chat Storage",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Text(
                            text = "Pick where your Chat Space threads & messages are saved. Switch anytime in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }

                // Option 1: Bring Your Own Firebase (Free Spark Plan)
                val cloudActive = currentMode == StorageMode.USER_FIREBASE
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = CardDark.copy(alpha = 0.94f),
                    border = BorderStroke(
                        if (cloudActive) 1.5.dp else 1.dp,
                        if (cloudActive) VerifiedEmerald.copy(alpha = 0.7f) else palette.primary.copy(alpha = 0.35f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .clickable(onClick = onOpenUserFirebaseSetup)
                        .testTag("storage_option_user_firebase"),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(palette.primary.copy(alpha = 0.16f)),
                                ) {
                                    Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = palette.accent)
                                }
                                Column {
                                    Text(
                                        text = "Bring Your Own Firebase",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Option 1 · Free Spark Cloud",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.accent,
                                    )
                                }
                            }
                            if (cloudActive) {
                                ActivePill(text = "ACTIVE", color = VerifiedEmerald)
                            }
                        }

                        Text(
                            text = "Sync text chats, threads, and metadata directly to your own free Firebase project. Generated images and videos stay saved locally on-device (Spark plan omits Cloud Storage).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )

                        if (cloudActive && !connectedProjectId.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VoidBlack.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VerifiedEmerald, modifier = Modifier.size(16.dp))
                                    Column {
                                        Text(
                                            text = "Project: $connectedProjectId",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                        )
                                        if (!connectedUserEmail.isNullOrBlank()) {
                                            Text(
                                                text = connectedUserEmail,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextMuted,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onOpenUserFirebaseSetup,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = VoidBlack,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("configure_user_firebase_btn"),
                        ) {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (cloudActive) "Manage / Verify Firebase" else "Connect Your Firebase",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Option 2: Local Device Database (Private & Offline)
                val localActive = currentMode == StorageMode.LOCAL_ROOM
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = CardDark.copy(alpha = 0.94f),
                    border = BorderStroke(
                        if (localActive) 1.5.dp else 1.dp,
                        if (localActive) palette.accent.copy(alpha = 0.75f) else BorderSubtle,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .clickable(onClick = onChooseLocalRoom)
                        .testTag("storage_option_local_room"),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f)),
                                ) {
                                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = Color.White)
                                }
                                Column {
                                    Text(
                                        text = "Local Device Database",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "Option 2 · Private & Offline (Room SQLite)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                    )
                                }
                            }
                            if (localActive) {
                                ActivePill(text = "ACTIVE", color = palette.accent)
                            }
                        }

                        Text(
                            text = "Keep every conversation, thread, and metadata stored privately on this device in a Room SQLite database scoped to your user ID. Works fully offline with zero cloud setup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )

                        OutlinedButton(
                            onClick = onChooseLocalRoom,
                            border = BorderStroke(1.dp, if (localActive) palette.accent else BorderSubtle),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("choose_local_room_btn"),
                        ) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (localActive) "Continue with Local Database" else "Use Local Device Database",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Optional one-tap copy from Local Room -> User Firebase (only when cloud is connected)
                if (cloudActive && onCopyLocalToCloud != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CardDark.copy(alpha = 0.8f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Optional: Copy Local Chats to Your Firebase",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                            Text(
                                text = "Local and Cloud stay separate by default. Tap below only if you want to copy existing local Room threads into your connected Firebase.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                            copyMessage?.let { msg ->
                                Text(msg, style = MaterialTheme.typography.bodySmall, color = VerifiedEmerald)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        copying = true
                                        copyMessage = null
                                        val report = onCopyLocalToCloud()
                                        copying = false
                                        copyMessage = if (report.ok) {
                                            "Copied ${report.threadsCopied} threads and ${report.messagesCopied} messages."
                                        } else {
                                            report.error
                                        }
                                    }
                                },
                                enabled = !copying,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                if (copying) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Copying…")
                                } else {
                                    Text("Copy Local Chats → Cloud")
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "VYOM's main Firebase is used only for optional Google Sign-In entry — your chats never consume the developer's free-tier quota.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.widthIn(max = 500.dp).padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ActivePill(text: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            ),
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
