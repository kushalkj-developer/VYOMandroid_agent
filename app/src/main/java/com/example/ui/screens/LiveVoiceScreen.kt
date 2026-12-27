package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FrontHand
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.components.FormattedReplyContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.live.LiveCameraPreviewCard
import com.example.live.LiveChatMessage
import com.example.live.LiveIntegrations
import com.example.live.LiveMessageSender
import com.example.live.LiveSessionController
import com.example.live.MediaKind
import com.example.live.ScreenShareForegroundService
import com.example.ui.components.AiErrorRecoveryCard
import com.example.ui.components.GroundingSourcesRow
import com.example.ui.components.HudAtmosphere
import com.example.ui.components.VoiceOrb
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.SecondaryDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.QueryRoute
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel

@Composable
fun LiveVoiceScreen(
    viewModel: VoiceEngineViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val live = state.liveState
    val settings = state.settings
    val palette = LocalOrbPalette.current
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showYouTubeDialog by remember { mutableStateOf(false) }

    val handleExit = {
        viewModel.exitLiveMode()
        onExit()
    }
    BackHandler(onBack = handleExit)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val refreshOverlayPerm = {
            val granted = try {
                android.provider.Settings.canDrawOverlays(context)
            } catch (_: Exception) {
                false
            }
            LiveSessionController.setOverlayPermission(granted)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    refreshOverlayPerm()
                    LiveSessionController.setAppLiveScreenVisible(true)
                }
                Lifecycle.Event.ON_STOP -> {
                    LiveSessionController.setAppLiveScreenVisible(false)
                }
                else -> Unit
            }
        }
        refreshOverlayPerm()
        LiveSessionController.setAppLiveScreenVisible(true)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            LiveSessionController.setAppLiveScreenVisible(false)
            val snap = LiveSessionController.snapshot.value
            val keepPersistentBackground = viewModel.uiState.value.liveState.active &&
                snap.isServiceRunning &&
                snap.overlaySettings.showLowerScreenOrbInBackground &&
                !viewModel.uiState.value.liveState.micMuted &&
                !viewModel.uiState.value.liveState.paused
            if (!keepPersistentBackground) {
                viewModel.forceStopAllMicCapture(
                    reason = "Left live conversation",
                    stopLiveService = true,
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!live.active) viewModel.enterLiveMode()
    }

    LaunchedEffect(state.liveMessages.size, state.liveMessages.lastOrNull()?.text) {
        if (state.liveMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.liveMessages.lastIndex)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.startListeningWithPermissionGranted()
        else viewModel.onMicPermissionDenied()
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setLiveCameraSharing(true)
        } else {
            viewModel.setLiveNotice(context.getString(R.string.live_camera_permission_denied))
        }
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenShareForegroundService.start(context, result.resultCode, data)
        } else {
            viewModel.setLiveNotice(context.getString(R.string.live_screen_share_denied))
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) viewModel.attachMediaUri(uri)
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.attachMediaUri(uri)
    }

    val onToggleCamera = {
        if (live.cameraSharing) {
            viewModel.setLiveCameraSharing(false)
        } else if (viewModel.hasCameraPermission()) {
            viewModel.setLiveCameraSharing(true)
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val onToggleScreenShare = {
        if (live.screenSharing) {
            ScreenShareForegroundService.stop(context)
        } else {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (mgr != null) {
                screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
            }
        }
    }

    val onToggleMic = {
        if (live.micMuted && !viewModel.hasRecordAudioPermission()) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.toggleLiveMicMute()
        }
    }

    val sendAction = {
        val text = draft.trim()
        if (text.isNotEmpty() || live.pendingAttachment != null) {
            draft = ""
            viewModel.sendLiveTypedOrVoiceQuery(text, viaVoice = false)
        }
    }

    val isBusySpeakingOrThinking = state.status == VoiceEngineStatus.SPEAKING ||
        state.status == VoiceEngineStatus.THINKING
    val orbActive = !live.paused && (state.isListening || isBusySpeakingOrThinking)

    val statusLabel = when {
        live.paused -> stringResource(R.string.live_status_paused)
        live.micMuted -> stringResource(R.string.live_status_muted)
        state.status == VoiceEngineStatus.SPEAKING -> stringResource(R.string.live_status_speaking)
        state.status == VoiceEngineStatus.THINKING && state.activeQueryRoute == QueryRoute.COMPLEX ->
            stringResource(R.string.status_deep_reasoning)
        state.status == VoiceEngineStatus.THINKING -> stringResource(R.string.live_status_thinking)
        state.isListening -> stringResource(R.string.live_status_listening)
        else -> stringResource(R.string.live_status_ready)
    }

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Clean Live Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.container)
                                .border(1.dp, if (live.paused) BorderSubtle else palette.primary, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("live_status_pill"),
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 1.2.sp,
                                ),
                                color = if (live.paused) TextMuted else palette.primary,
                            )
                        }
                        if (settings.proModeEnabled) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.primary)
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("live_pro_mode_badge"),
                            ) {
                                Text(
                                    text = stringResource(R.string.pro_mode_chip_label),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                                    color = VoidBlack,
                                )
                            }
                        }
                        if (live.heavyToolsPaused) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MutedDark)
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("live_bg_paused_badge"),
                            ) {
                                Text(
                                    text = stringResource(R.string.live_bg_tools_paused_badge),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                                    color = TextMuted,
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.switchFromLiveVoiceToText() },
                            modifier = Modifier.testTag("live_switch_to_text_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = stringResource(R.string.live_switch_to_text_cd),
                                tint = palette.accent,
                            )
                        }
                        IconButton(
                            onClick = { showVoiceSheet = true },
                            modifier = Modifier.testTag("live_voice_tuning_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_live_voice_tuning),
                                tint = palette.accent,
                            )
                        }
                        IconButton(
                            onClick = onToggleCamera,
                            modifier = Modifier.testTag("live_camera_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (live.cameraSharing) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                contentDescription = stringResource(R.string.cd_live_camera_toggle),
                                tint = if (live.cameraSharing) palette.primary else TextBody,
                            )
                        }
                        IconButton(
                            onClick = onToggleScreenShare,
                            modifier = Modifier.testTag("live_screen_share_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (live.screenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                                contentDescription = stringResource(R.string.cd_live_screen_share_toggle),
                                tint = if (live.screenSharing) palette.primary else TextBody,
                            )
                        }
                        IconButton(
                            onClick = handleExit,
                            modifier = Modifier.testTag("live_exit_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = stringResource(R.string.cd_live_exit),
                                tint = DestructiveRed,
                            )
                        }
                    }
                }

                // Dismissible notice banner
                AnimatedVisibility(visible = !live.noticeMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardDark.copy(alpha = 0.9f))
                            .border(1.dp, palette.borderSoft, RoundedCornerShape(10.dp))
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = live.noticeMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.accent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = viewModel::clearLiveNotice) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_live_dismiss_notice),
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Active Camera Feed Card + AR Live Camera Vision HUD
                AnimatedVisibility(visible = live.cameraSharing) {
                    LiveCameraPreviewCard(
                        useFrontCamera = live.useFrontCamera,
                        onFrameAvailable = viewModel::updateLatestCameraFrame,
                        onFlipCamera = viewModel::flipLiveCamera,
                        onAnalyzeNow = { viewModel.analyzeLiveFrameNow(MediaKind.CAMERA) },
                        onClose = { viewModel.setLiveCameraSharing(false) },
                        arBoxes = state.arVisionBoxes,
                        selectedArBoxId = state.selectedArBoxId,
                        isArScanning = state.isArScanning,
                        frozenFrame = state.frozenCameraBitmap,
                        onToggleFreezeFrame = viewModel::toggleFreezeCameraFrame,
                        onSelectArBox = viewModel::selectArBox,
                        modifier = Modifier.widthIn(max = 720.dp),
                    )
                }

                // Active Screen Share Banner
                AnimatedVisibility(visible = live.screenSharing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.container.copy(alpha = 0.85f))
                            .border(1.dp, palette.primary, RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("live_screen_share_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.live_screen_sharing_active),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { viewModel.analyzeLiveFrameNow(MediaKind.SCREEN) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("live_screen_analyze_button"),
                        ) {
                            Text(stringResource(R.string.live_analyze_now), color = palette.primary)
                        }
                        TextButton(
                            onClick = { ScreenShareForegroundService.stop(context) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("live_screen_stop_button"),
                        ) {
                            Text(stringResource(R.string.live_stop_share), color = DestructiveRed)
                        }
                    }
                }

                // Compact breathing VoiceOrb + dual live captions strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardDark.copy(alpha = 0.6f))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                        .clickable(enabled = isBusySpeakingOrThinking) { viewModel.bargeInLiveTurn() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VoiceOrb(
                        isListening = orbActive,
                        audioLevelProvider = { viewModel.liveAudioLevel.value },
                        targetFps = settings.targetFps,
                        highDetail = false,
                        modifier = Modifier.size(64.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val userLiveText = state.interim.ifBlank {
                            state.liveMessages.lastOrNull { it.sender == LiveMessageSender.USER }?.text.orEmpty()
                        }
                        Text(
                            text = if (userLiveText.isNotBlank()) {
                                "${stringResource(R.string.live_caption_you)}: $userLiveText"
                            } else {
                                stringResource(R.string.live_caption_idle_hint)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("live_caption_user"),
                        )
                        val jarvisLiveText = when {
                            state.aiError != null -> state.aiError.orEmpty()
                            state.assistantReply.isNotBlank() -> state.assistantReply
                            else -> state.liveMessages.lastOrNull { it.sender == LiveMessageSender.JARVIS }?.text.orEmpty()
                        }
                        if (jarvisLiveText.isNotBlank()) {
                            Text(
                                text = jarvisLiveText,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (state.aiError != null) DestructiveRed else palette.accent,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("live_caption_jarvis"),
                            )
                        }
                    }
                }

                // Unified voice + text + visual card thread
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth().widthIn(max = 720.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.liveMessages.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.live_empty_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = stringResource(R.string.live_empty_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                    )
                                }
                            }
                        }
                    } else {
                        items(state.liveMessages, key = { it.id }) { msg ->
                            LiveMessageRow(
                                message = msg,
                                onOpenMap = { dest -> viewModel.openMapsNavigation(dest) },
                                onOpenCalendar = { title, start -> viewModel.openCalendarEvent(title, start) },
                                onToggleTask = { id -> viewModel.toggleTaskDone(id) },
                                onOpenUrl = { url -> LiveIntegrations.openExternalUrl(context, url) },
                                onExecuteCommand = { cmd -> viewModel.submitTextQuery(cmd) },
                            )
                        }
                    }
                }

                val errMsg = state.aiError
                if (errMsg != null) {
                    AiErrorRecoveryCard(
                        message = errMsg,
                        canRetry = !state.lastFailedPrompt.isNullOrBlank(),
                        onRetry = viewModel::retryLastAiQuery,
                        onOpenGemini = { viewModel.openInGeminiApp(context) },
                        onDismiss = viewModel::dismissAiError,
                        modifier = Modifier.widthIn(max = 720.dp),
                    )
                } else if (state.lastGroundingSources.isNotEmpty()) {
                    GroundingSourcesRow(
                        sources = state.lastGroundingSources,
                        modifier = Modifier.widthIn(max = 720.dp),
                    )
                }

                // Pending Attachment Chip
                AnimatedVisibility(visible = live.pendingAttachment != null) {
                    val att = live.pendingAttachment
                    if (att != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 720.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MutedDark)
                                .border(1.dp, palette.accentBorderSoft, RoundedCornerShape(10.dp))
                                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                                .testTag("live_pending_attachment_chip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${att.kind.badge} · ${att.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = viewModel::clearPendingAttachment) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_live_clear_attachment),
                                    tint = TextMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                // Bottom Fluid Voice + Text Dock
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        IconButton(
                            onClick = { showAttachMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(SecondaryDark)
                                .border(1.dp, BorderSubtle, CircleShape)
                                .testTag("live_attach_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.cd_live_attach),
                                tint = palette.accent,
                            )
                        }
                        DropdownMenu(
                            expanded = showAttachMenu,
                            onDismissRequest = { showAttachMenu = false },
                            containerColor = CardDark,
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.live_attach_image), color = TextBody) },
                                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = palette.accent) },
                                onClick = {
                                    showAttachMenu = false
                                    imagePickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.live_attach_file), color = TextBody) },
                                leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, tint = palette.accent) },
                                onClick = {
                                    showAttachMenu = false
                                    filePickerLauncher.launch(arrayOf("text/*", "application/pdf", "*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.live_attach_youtube), color = TextBody) },
                                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = palette.accent) },
                                onClick = {
                                    showAttachMenu = false
                                    showYouTubeDialog = true
                                },
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleMic,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (live.micMuted) DestructiveRed.copy(alpha = 0.22f) else SecondaryDark)
                            .border(
                                1.dp,
                                if (live.micMuted) DestructiveRed else palette.accentBorderSoft,
                                CircleShape,
                            )
                            .testTag("live_mute_button"),
                    ) {
                        Icon(
                            imageVector = if (live.micMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.cd_live_mute_toggle),
                            tint = if (live.micMuted) DestructiveRed else palette.accent,
                        )
                    }

                    IconButton(
                        onClick = { viewModel.toggleLivePause() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (live.paused) palette.container else SecondaryDark)
                            .border(1.dp, if (live.paused) palette.primary else BorderSubtle, CircleShape)
                            .testTag("live_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (live.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = stringResource(R.string.cd_live_pause_toggle),
                            tint = if (live.paused) palette.primary else TextBody,
                        )
                    }

                    if (isBusySpeakingOrThinking) {
                        IconButton(
                            onClick = { viewModel.bargeInLiveTurn() },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(palette.primary)
                                .testTag("live_barge_in_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FrontHand,
                                contentDescription = stringResource(R.string.cd_live_barge_in),
                                tint = VoidBlack,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.live_type_hint),
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendAction() }),
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.borderSoft,
                            focusedContainerColor = CardDark.copy(alpha = 0.9f),
                            unfocusedContainerColor = CardDark.copy(alpha = 0.78f),
                            focusedTextColor = TextBody,
                            unfocusedTextColor = TextBody,
                            cursorColor = palette.accent,
                        ),
                        modifier = Modifier.weight(1f).testTag("live_message_input"),
                    )

                    val canSend = draft.isNotBlank() || live.pendingAttachment != null
                    IconButton(
                        onClick = sendAction,
                        enabled = canSend,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (canSend) palette.primary else SecondaryDark)
                            .testTag("live_send_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.cd_live_send),
                            tint = if (canSend) VoidBlack else TextDim,
                        )
                    }
                }
            }
        }
    }

    if (showVoiceSheet) {
        VoiceTuningBottomSheet(
            selectedStyle = settings.voiceStyle,
            speechRate = settings.speechRate,
            neuralVoiceEnabled = settings.neuralVoiceEnabled,
            proModeEnabled = settings.proModeEnabled,
            lowLatencyEnabled = settings.lowLatencyLiveMode,
            onSelectStyle = viewModel::setVoiceStyle,
            onSpeechRateChange = viewModel::setSpeechRate,
            onNeuralVoiceChange = viewModel::setNeuralVoiceEnabled,
            onProModeChange = viewModel::setProModeEnabled,
            onLowLatencyChange = viewModel::setLowLatencyLiveMode,
            onTestVoice = viewModel::speakTestVoice,
            onDismiss = { showVoiceSheet = false },
        )
    }

    if (showYouTubeDialog) {
        YouTubeLinkDialog(
            onConfirm = { url ->
                showYouTubeDialog = false
                viewModel.attachYouTubeUrl(url)
            },
            onDismiss = { showYouTubeDialog = false },
        )
    }
}

@Composable
private fun LiveMessageRow(
    message: LiveChatMessage,
    onOpenMap: (String) -> Unit,
    onOpenCalendar: (String, Long?) -> Unit,
    onToggleTask: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onExecuteCommand: (String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val isUser = message.sender == LiveMessageSender.USER

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (message.text.isNotBlank() || message.isStreaming) {
            Box(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp,
                        ),
                    )
                    .background(if (isUser) palette.container.copy(alpha = 0.85f) else CardDark.copy(alpha = 0.9f))
                    .border(
                        width = 1.dp,
                        color = if (isUser) palette.accentBorderSoft else BorderSubtle,
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp,
                        ),
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                if (message.isStreaming && message.text.isBlank()) {
                    Text(
                        text = "…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUser) Color.White else TextBody,
                    )
                } else {
                    FormattedReplyContent(
                        text = message.text,
                        textColor = if (isUser) Color.White else TextBody,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        testTagPrefix = "live_msg_${message.id}",
                    )
                }
            }
        }
        if (!isUser && !message.isStreaming && !message.routeBadge.isNullOrBlank()) {
            val isUpgraded = message.routeBadge.contains("upgraded", ignoreCase = true)
            val isHigh = isUpgraded || message.routeBadge.equals("High", ignoreCase = true)
            val badgeTint = when {
                isUpgraded -> palette.primary
                isHigh -> palette.accent
                else -> TextMuted
            }
            val modelSuffix = message.modelName?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isUpgraded) palette.primary.copy(alpha = 0.16f) else MutedDark.copy(alpha = 0.85f))
                    .border(
                        width = 0.8.dp,
                        color = if (isUpgraded) palette.primary.copy(alpha = 0.55f) else BorderSubtle,
                        shape = RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp)
                    .testTag("live_msg_route_badge_${message.id}"),
            ) {
                Text(
                    text = "${message.routeBadge}$modelSuffix",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.4.sp,
                        fontWeight = if (isUpgraded) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = badgeTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (message.card != null) {
            Box(modifier = Modifier.widthIn(max = 320.dp)) {
                LiveVisualCardView(
                    card = message.card,
                    onOpenMap = onOpenMap,
                    onOpenCalendar = onOpenCalendar,
                    onToggleTask = onToggleTask,
                    onOpenUrl = onOpenUrl,
                    onExecuteCommand = onExecuteCommand,
                )
            }
        }
    }
}
