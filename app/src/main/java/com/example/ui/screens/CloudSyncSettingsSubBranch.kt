package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.firebase.signOutFromCloud
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dualstorage.LocalRoomStorageRepository
import com.example.dualstorage.StorageChoiceScreen
import com.example.dualstorage.StorageMode
import com.example.dualstorage.StorageRepositoryProvider
import com.example.dualstorage.UserConfigStore
import com.example.dualstorage.UserFirebaseConfig
import com.example.dualstorage.UserFirebaseSetupScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CloudSyncSettingsSubBranch(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val palette = LocalOrbPalette.current
    val lastSyncedLabel = remember(state.cloudLastSyncedMillis) {
        if (state.cloudLastSyncedMillis <= 0L) null
        else SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(state.cloudLastSyncedMillis))
    }

    val configStore = remember(context) { UserConfigStore(context.applicationContext) }
    val storageProvider = remember(context, configStore) {
        StorageRepositoryProvider(
            context = context.applicationContext,
            configStore = configStore,
            userIdProvider = {
                runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                    ?: LocalRoomStorageRepository.GUEST_LOCAL_USER_ID
            },
        )
    }
    var storageMode by remember { mutableStateOf(StorageMode.LOCAL_ROOM) }
    var userFirebaseConfig by remember { mutableStateOf<UserFirebaseConfig?>(null) }
    var showDualStorageDialog by remember { mutableStateOf(false) }
    var showFirebaseSetupStep by remember { mutableStateOf(false) }

    LaunchedEffect(configStore, storageProvider) {
        storageMode = storageProvider.refreshActiveMode()
        userFirebaseConfig = configStore.getFirebaseConfig()
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HudSectionLabel(stringResource(R.string.cloud_account_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(32.dp),
                        )
                        Column {
                            Text(
                                text = state.cloudUserName.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                            Text(
                                text = state.cloudUserEmail.ifBlank { "Not signed in" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }

                    Text(
                        text = if (state.cloudSyncActive) "SYNCED" else "LOCAL",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.3.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (state.cloudSyncActive) Color(0xFF4ADE80) else palette.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (state.cloudSyncActive) Color(0xFF4ADE80).copy(alpha = 0.14f)
                                else palette.primary.copy(alpha = 0.14f),
                            )
                            .border(
                                1.dp,
                                if (state.cloudSyncActive) Color(0xFF4ADE80).copy(alpha = 0.45f)
                                else palette.primary.copy(alpha = 0.4f),
                                CircleShape,
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("cloud_sync_status_badge"),
                    )
                }

                Text(
                    text = state.cloudSyncStatusMessage.ifBlank {
                        stringResource(
                            if (state.cloudSyncActive) R.string.cloud_status_synced
                            else R.string.cloud_status_loading,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.cloudSyncBusy) palette.accent else TextBody,
                    modifier = Modifier.testTag("cloud_sync_status_message"),
                )

                if (lastSyncedLabel != null) {
                    Text(
                        text = stringResource(R.string.cloud_last_sync_fmt, lastSyncedLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { viewModel.syncAllDataToCloud() },
                        enabled = !state.cloudSyncBusy && state.cloudSyncActive,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                            disabledContainerColor = MutedDark,
                            disabledContentColor = TextMuted,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cloud_sync_now_button"),
                    ) {
                        if (state.cloudSyncBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = VoidBlack,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudUpload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.cloud_backup_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }

                    OutlinedButton(
                        onClick = { viewModel.pullLatestFromCloud() },
                        enabled = !state.cloudSyncBusy && state.cloudSyncActive,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cloud_restore_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.cloud_restore_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.2.sp,
                            ),
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        signOutFromCloud(
                            credentialManager = credentialManager,
                            scope = scope,
                            onBeforeSignOut = { viewModel.detachCloudSyncListeners() },
                        )
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DestructiveRed),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("cloud_sign_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.cloud_sign_out_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.4.sp,
                        ),
                    )
                }
            }
        }

        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.cloud_synced_items_summary,
                        state.savedNotes.size,
                        state.tasks.size,
                        state.routines.size,
                        state.episodicMemories.size,
                        state.settings.customAppMacros.size,
                        state.consoleBranches.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextBody,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VoidBlack.copy(alpha = 0.55f))
                        .border(1.dp, BorderSubtle.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.cloud_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
        HudSectionLabel(stringResource(R.string.dual_storage_section_title))
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val isUserCloud = storageMode == StorageMode.USER_FIREBASE
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = if (isUserCloud) Color(0xFF4ADE80) else palette.accent,
                            modifier = Modifier.size(28.dp),
                        )
                        Column {
                            Text(
                                text = stringResource(
                                    if (isUserCloud) R.string.dual_storage_mode_cloud
                                    else R.string.dual_storage_mode_local,
                                ),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                            Text(
                                text = when {
                                    isUserCloud && !userFirebaseConfig?.projectId.isNullOrBlank() ->
                                        userFirebaseConfig?.projectId.orEmpty()
                                    isUserCloud -> "Spark Plan Cloud"
                                    else -> "Private · Offline SQLite"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }

                    Text(
                        text = stringResource(
                            if (isUserCloud) R.string.dual_storage_badge_cloud
                            else R.string.dual_storage_badge_local,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (isUserCloud) Color(0xFF4ADE80) else palette.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isUserCloud) Color(0xFF4ADE80).copy(alpha = 0.14f)
                                else palette.primary.copy(alpha = 0.14f),
                            )
                            .border(
                                1.dp,
                                if (isUserCloud) Color(0xFF4ADE80).copy(alpha = 0.45f)
                                else palette.primary.copy(alpha = 0.4f),
                                CircleShape,
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("dual_storage_status_badge"),
                    )
                }

                Text(
                    text = when {
                        isUserCloud && !userFirebaseConfig?.projectId.isNullOrBlank() ->
                            stringResource(
                                R.string.dual_storage_desc_cloud_fmt,
                                userFirebaseConfig?.projectId.orEmpty(),
                            )
                        isUserCloud -> stringResource(R.string.dual_storage_desc_cloud_generic)
                        else -> stringResource(R.string.dual_storage_desc_local)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                )

                OutlinedButton(
                    onClick = {
                        showFirebaseSetupStep = false
                        showDualStorageDialog = true
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dual_storage_manage_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.dual_storage_manage_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
    }

    if (showDualStorageDialog) {
        Dialog(
            onDismissRequest = {
                showDualStorageDialog = false
                showFirebaseSetupStep = false
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            if (showFirebaseSetupStep) {
                UserFirebaseSetupScreen(
                    initialConfig = userFirebaseConfig,
                    isCurrentlyActive = storageMode == StorageMode.USER_FIREBASE,
                    onBack = { showFirebaseSetupStep = false },
                    onVerifiedAndActivated = { verifiedConfig ->
                        storageProvider.activateUserFirebase(verifiedConfig)
                        userFirebaseConfig = verifiedConfig
                        storageMode = StorageMode.USER_FIREBASE
                        showFirebaseSetupStep = false
                        showDualStorageDialog = false
                    },
                    onDisconnect = {
                        storageProvider.switchToLocalRoom(disconnectUserFirebase = true)
                        userFirebaseConfig = null
                        storageMode = StorageMode.LOCAL_ROOM
                        showFirebaseSetupStep = false
                    },
                )
            } else {
                StorageChoiceScreen(
                    currentMode = storageMode,
                    connectedProjectId = userFirebaseConfig?.projectId,
                    connectedUserEmail = userFirebaseConfig?.userEmail,
                    canGoBack = true,
                    onBack = { showDualStorageDialog = false },
                    onChooseLocalRoom = {
                        scope.launch {
                            storageProvider.switchToLocalRoom(disconnectUserFirebase = false)
                            storageMode = StorageMode.LOCAL_ROOM
                            showDualStorageDialog = false
                        }
                    },
                    onOpenUserFirebaseSetup = { showFirebaseSetupStep = true },
                    onCopyLocalToCloud = if (storageMode == StorageMode.USER_FIREBASE) {
                        { storageProvider.copyLocalChatsToUserFirebase() }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
