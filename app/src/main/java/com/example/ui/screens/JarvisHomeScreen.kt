package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.hub.VyomHubTab
import com.example.hub.VyomHubUiState
import com.example.ui.a2ui.ZioDynamicHudCard
import com.example.ui.components.ActivityManagerBar
import com.example.ui.components.AiErrorRecoveryCard
import com.example.ui.components.CockpitDockAction
import com.example.ui.components.CockpitFloatingDock
import com.example.ui.components.CockpitSmartDrawer
import com.example.ui.components.CockpitSurface
import com.example.ui.components.FormattedReplyContent
import com.example.ui.components.GroundingSourcesRow
import com.example.ui.components.HudAtmosphere
import com.example.ui.components.HudTelemetry
import com.example.ui.components.NotificationDigestHudCard
import com.example.ui.components.OrbitalHeroHalo
import com.example.ui.components.ProModeChip
import com.example.ui.components.StatusBadge
import com.example.ui.components.TranscriptPanel
import com.example.ui.components.VoiceOrb
import com.example.ui.components.WaveformBars
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.SecondaryDark
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.live.ScreenShareForegroundService
import com.example.system.BackgroundTaskOrchestrator
import com.example.system.PendingMessageDraft
import com.example.voice.DictationStyle
import com.example.voice.QueryRoute
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceStyleDeliveryEngine
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JarvisHomeScreen(
    viewModel: VoiceEngineViewModel,
    onOpenAccessibility: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDeskDock: () -> Unit,
    onOpenLiveMode: () -> Unit,
    onOpenConsole: () -> Unit,
    modifier: Modifier = Modifier,
    vyomHubState: VyomHubUiState? = null,
    onOpenVyomHub: (VyomHubTab) -> Unit = {},
    onDismissVyomToast: () -> Unit = {},
    onOpenConnectors: () -> Unit = {},
    isOwnerAccessEnabled: Boolean = com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val palette = LocalOrbPalette.current
    val snackbarHostState = remember { SnackbarHostState() }
    val micNoticeText = stringResource(R.string.mic_unavailable_toast)
    var showCommandInput by remember { mutableStateOf(false) }
    var commandDraft by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var editingCommandText by remember { mutableStateOf<String?>(null) }
    var showStylePickerDialog by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var liveDrawerExpanded by remember { mutableStateOf(false) }
    var statusDrawerExpanded by remember { mutableStateOf(false) }
    var transcriptDrawerExpanded by remember { mutableStateOf(false) }
    var showTraceDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.micNoticeEventId) {
        if (state.micNoticeEventId > 0) snackbarHostState.showSnackbar(micNoticeText)
    }

    LaunchedEffect(state.pcControlNoticeEventId) {
        if (state.pcControlNoticeEventId > 0 && state.pcControlNoticeMessage.isNotBlank()) {
            snackbarHostState.showSnackbar(state.pcControlNoticeMessage)
        }
    }

    val adminActivationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.refreshSecuritySnapshot() }

    val homePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            val prompt = commandDraft.trim()
            commandDraft = ""
            showCommandInput = false
            viewModel.analyzePhoto(uri, prompt)
        }
    }

    val homeCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { captured ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (captured && uri != null) {
            val prompt = commandDraft.trim()
            commandDraft = ""
            showCommandInput = false
            viewModel.analyzePhoto(uri, prompt)
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshContactsPermission()
    }

    val callPhonePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCallPhonePermissionResult(granted)
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenShareForegroundService.start(context, result.resultCode, data)
        }
    }

    val drivePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onDriveDocumentPicked(uri)
        }
    }

    LaunchedEffect(state.requestAdminEventId) {
        if (state.requestAdminEventId > 0) {
            adminActivationLauncher.launch(viewModel.buildDeviceAdminActivationIntent())
        }
    }

    LaunchedEffect(state.requestContactsPermEventId) {
        if (state.requestContactsPermEventId > 0) {
            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    LaunchedEffect(state.requestCallPhonePermEventId) {
        if (state.requestCallPhonePermEventId > 0) {
            callPhonePermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    LaunchedEffect(state.requestScreenShareEventId) {
        if (state.requestScreenShareEventId > 0) {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (mgr != null) {
                screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
            }
        }
    }

    LaunchedEffect(state.requestDrivePickerEventId) {
        if (state.requestDrivePickerEventId > 0) {
            drivePickerLauncher.launch(arrayOf("*/*"))
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.startListeningWithPermissionGranted()
        else viewModel.onMicPermissionDenied()
    }

    val onToggleListen = {
        when {
            state.status == VoiceEngineStatus.SPEAKING || state.status == VoiceEngineStatus.THINKING -> viewModel.stop()
            state.isListening -> viewModel.stop()
            viewModel.hasRecordAudioPermission() -> viewModel.startListeningWithPermissionGranted()
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val orbActive = state.isListening ||
        state.status == VoiceEngineStatus.SPEAKING ||
        state.status == VoiceEngineStatus.THINKING
    val waveformActive = state.isListening || state.status == VoiceEngineStatus.SPEAKING

    val isDeepThinkingState = state.status == VoiceEngineStatus.THINKING &&
        state.activeQueryRoute == QueryRoute.COMPLEX &&
        state.assistantReply.isBlank()
    val liveCaptionText = when {
        isDeepThinkingState -> stringResource(R.string.status_deep_reasoning)
        state.assistantReply.isNotBlank() &&
            (state.status == VoiceEngineStatus.SPEAKING ||
                state.status == VoiceEngineStatus.THINKING ||
                state.isSessionActive) -> state.assistantReply
        state.status == VoiceEngineStatus.THINKING -> stringResource(R.string.status_thinking)
        else -> null
    }
    val hasLiveFeedContent = state.aiError != null ||
        !liveCaptionText.isNullOrBlank() ||
        state.lastGroundingSources.isNotEmpty() ||
        (settings.generativeHudCardsEnabled && state.latestA2uiCard != null)

    LaunchedEffect(state.aiError, state.assistantReply, state.latestA2uiCard, state.status) {
        if (state.aiError != null ||
            state.assistantReply.isNotBlank() ||
            state.latestA2uiCard != null ||
            state.status == VoiceEngineStatus.THINKING
        ) {
            liveDrawerExpanded = true
        }
    }
    LaunchedEffect(settings.showTelemetryOnHome) {
        if (settings.showTelemetryOnHome) statusDrawerExpanded = true
    }
    LaunchedEffect(settings.showTranscriptOnHome) {
        if (settings.showTranscriptOnHome) transcriptDrawerExpanded = true
    }

    val openCameraScan = {
        val uri = viewModel.createCameraCaptureUri()
        if (uri != null) {
            pendingCameraUri = uri
            homeCameraLauncher.launch(uri)
        }
    }

    val dockActions = listOf(
        CockpitDockAction(
            id = "console",
            label = "Console",
            icon = Icons.Rounded.Terminal,
            onClick = onOpenConsole,
            testTag = "home_console_chip",
        ),
        CockpitDockAction(
            id = "vision",
            label = if (settings.visionEnabled) "Vision" else "Screen",
            icon = if (settings.visionEnabled) Icons.Rounded.CameraAlt else Icons.Rounded.ScreenshotMonitor,
            onClick = {
                if (settings.visionEnabled) {
                    openCameraScan()
                } else {
                    viewModel.requestScreenAwarenessAnalysis()
                }
            },
            testTag = "home_dock_vision",
        ),
        CockpitDockAction(
            id = "dock",
            label = "Dock",
            icon = Icons.Rounded.NightsStay,
            onClick = onOpenDeskDock,
            testTag = "desk_dock_button",
        ),
        CockpitDockAction(
            id = "links",
            label = "Links",
            icon = Icons.Rounded.Extension,
            onClick = onOpenConnectors,
            testTag = "home_connectors_icon_button",
            active = state.connectorsSnapshot.activeCount > 0,
        ),
        CockpitDockAction(
            id = "more",
            label = "Tools",
            icon = Icons.Rounded.GridView,
            onClick = { showToolsSheet = true },
            testTag = "home_dock_more",
            active = settings.proModeEnabled || settings.agentCursorManualEnabled,
        ),
    )

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = CardDark,
                        contentColor = palette.accent,
                        shape = RoundedCornerShape(10.dp),
                    )
                }
            },
            bottomBar = {
                CockpitFloatingDock(
                    actions = dockActions,
                    modifier = Modifier.widthIn(max = 560.dp),
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Compact Top Cockpit Strip: Wordmark + Status + Telemetry + Accessibility + Settings
                CockpitSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    cornerRadius = 18.dp,
                    accentGlow = orbActive || state.isLockdownAlertActive,
                    contentPadding = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column {
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                                            append("VYOM")
                                        }
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.6.sp),
                                )
                                Text(
                                    text = stringResource(R.string.hud_brand_subtitle),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.sp,
                                        letterSpacing = 0.8.sp,
                                    ),
                                    color = TextMuted,
                                    maxLines = 1,
                                )
                            }
                            StatusBadge(
                                status = state.status,
                                isDeepReasoning = state.activeQueryRoute == QueryRoute.COMPLEX,
                            )
                            if (state.isLockdownAlertActive) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.container)
                                        .border(1.dp, palette.primary, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                        .testTag("home_alert_badge"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.alert_mode_badge),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            letterSpacing = 1.1.sp,
                                        ),
                                        color = palette.primary,
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            val weather = state.weatherSnapshot
                            if (settings.weatherEnabled && weather != null) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 2.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.primary.copy(alpha = 0.12f))
                                        .border(1.dp, palette.borderSoft, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                        .testTag("home_weather_badge"),
                                ) {
                                    Text(
                                        text = "${weather.temperatureC}°C",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.accent,
                                    )
                                }
                            }

                            IconButton(
                                onClick = onOpenAccessibility,
                                modifier = Modifier.testTag("accessibility_hub_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccessibilityNew,
                                    contentDescription = stringResource(R.string.cd_accessibility_open),
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.cd_settings_open),
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Main Scrollable Cockpit Body (Orb Hero elevated at top + Smart Drawers below)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Elevated Hero Orb Stage
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        OrbitalHeroHalo(
                            isActive = orbActive,
                            modifier = Modifier
                                .size(292.dp)
                                .clickable(
                                    enabled = state.status == VoiceEngineStatus.SPEAKING ||
                                        state.status == VoiceEngineStatus.THINKING,
                                    onClick = { viewModel.interruptToListen() },
                                ),
                        ) {
                            VoiceOrb(
                                isListening = orbActive,
                                audioLevelProvider = { viewModel.liveAudioLevel.value },
                                targetFps = settings.targetFps,
                                highDetail = settings.highDetailOrb,
                                visualPulse = state.activeVisualPulse,
                                stealthWhisperMode = state.isWhisperModeActive,
                                modifier = Modifier.size(246.dp),
                            )
                        }

                        if (settings.showWaveformOnHome) {
                            Spacer(modifier = Modifier.height(6.dp))
                            WaveformBars(
                                isListening = waveformActive,
                                audioLevelProvider = { viewModel.liveAudioLevel.value },
                                targetFps = settings.targetFps,
                                modifier = Modifier.widthIn(max = 380.dp),
                            )
                        }

                        if (state.interim.isNotBlank() || state.lastUserCommand.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val isLiveInterim = state.interim.isNotBlank()
                            VoiceCommandBanner(
                                label = stringResource(
                                    when {
                                        isLiveInterim -> R.string.cmd_listening_label
                                        state.lastCommandWasVoice -> R.string.cmd_heard_label
                                        else -> R.string.cmd_typed_label
                                    },
                                ),
                                text = if (isLiveInterim) state.interim else state.lastUserCommand,
                                isVoice = isLiveInterim || state.lastCommandWasVoice,
                                wasAutoCorrected = !isLiveInterim && state.lastCommandWasCorrected,
                                rawHeard = if (!isLiveInterim) state.lastRawVoiceCommand else "",
                                canEdit = !isLiveInterim && state.lastUserCommand.isNotBlank(),
                                onEditClick = { editingCommandText = state.lastUserCommand },
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Primary Voice Control Cluster (directly under the Orb hero)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PrimaryVoiceButton(
                                status = state.status,
                                isListening = state.isListening,
                                isSimulating = state.isSimulating,
                                onClick = onToggleListen,
                            )

                            IconButton(
                                onClick = { showCommandInput = !showCommandInput },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (showCommandInput) CardDark else SecondaryDark)
                                    .border(
                                        width = 1.dp,
                                        color = if (showCommandInput) palette.accentBorderSoft else BorderSubtle,
                                        shape = CircleShape,
                                    )
                                    .testTag("toggle_command_input_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Keyboard,
                                    contentDescription = stringResource(R.string.cd_ask_keyboard),
                                    tint = if (showCommandInput) palette.accent else TextBody,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Button(
                                onClick = onOpenLiveMode,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.container,
                                    contentColor = palette.accent,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .border(1.dp, palette.accentBorderSoft, CircleShape)
                                    .testTag("open_live_mode_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.btn_live_mode).uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                                    maxLines = 1,
                                )
                            }
                        }

                        // Inline Quick Command Input (opens right below primary controls)
                        AnimatedVisibility(visible = showCommandInput) {
                            val sendQuery = {
                                val q = commandDraft.trim()
                                if (q.isNotEmpty()) {
                                    commandDraft = ""
                                    showCommandInput = false
                                    viewModel.submitTextQuery(q)
                                }
                            }
                            val mentionChips = remember(state.connectorsSnapshot) {
                                buildList {
                                    val snap = state.connectorsSnapshot
                                    snap.appConnectors.forEach { item ->
                                        val key = item.definition.id.wireKey.lowercase(Locale.US)
                                        add(Triple(key, "@$key", item.isActiveForAi))
                                    }
                                    snap.connectors.forEach { item ->
                                        val key = item.definition.id.wireKey.lowercase(Locale.US)
                                        add(Triple(key, "@$key", item.isActiveForAi))
                                    }
                                    add(Triple("mcp", "@mcp", snap.mcpServers.any { it.isActiveForAi }))
                                }.sortedByDescending { it.third }
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp).padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .testTag("home_connector_mentions_strip"),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    mentionChips.forEach { (key, tagLabel, isActive) ->
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    val stripped = commandDraft
                                                        .replaceFirst(Regex("""^@\S+\s*"""), "")
                                                        .trimStart()
                                                    commandDraft = if (stripped.isEmpty()) "$tagLabel " else "$tagLabel $stripped"
                                                }
                                                .testTag("home_mention_chip_$key"),
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (isActive) palette.primary.copy(alpha = 0.2f) else CardDark.copy(alpha = 0.78f),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isActive) palette.primary.copy(alpha = 0.7f) else BorderSubtle,
                                                ),
                                            ) {
                                                Text(
                                                    text = tagLabel,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 11.sp,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                    ),
                                                    color = if (isActive) palette.accent else TextMuted,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = commandDraft,
                                        onValueChange = { commandDraft = it },
                                        placeholder = {
                                            Text(
                                                text = stringResource(R.string.ask_jarvis_hint),
                                                color = TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { sendQuery() }),
                                        shape = RoundedCornerShape(24.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = palette.accent,
                                            unfocusedBorderColor = palette.borderSoft,
                                            focusedContainerColor = CardDark.copy(alpha = 0.9f),
                                            unfocusedContainerColor = CardDark.copy(alpha = 0.8f),
                                            focusedTextColor = TextBody,
                                            unfocusedTextColor = TextBody,
                                            cursorColor = palette.accent,
                                        ),
                                        modifier = Modifier.weight(1f).testTag("quick_command_input"),
                                    )

                                    if (settings.visionEnabled) {
                                        IconButton(
                                            onClick = openCameraScan,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .background(SecondaryDark)
                                                .border(1.dp, BorderSubtle, CircleShape)
                                                .testTag("home_vision_camera_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CameraAlt,
                                                contentDescription = stringResource(R.string.cd_camera_scan),
                                                tint = palette.accent,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                homePhotoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                                )
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .background(SecondaryDark)
                                                .border(1.dp, BorderSubtle, CircleShape)
                                                .testTag("home_vision_photo_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PhotoLibrary,
                                                contentDescription = stringResource(R.string.cd_pick_vision_photo),
                                                tint = palette.accent,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = sendQuery,
                                        enabled = commandDraft.isNotBlank(),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(if (commandDraft.isNotBlank()) palette.primary else SecondaryDark)
                                            .testTag("send_command_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = stringResource(R.string.cd_send_query),
                                            tint = if (commandDraft.isNotBlank()) VoidBlack else TextDim,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Smart Drawer 1: Live Feed, Replies & Dynamic Cards
                    CockpitSmartDrawer(
                        title = "Live Feed & Cards",
                        subtitle = when {
                            state.aiError != null -> "Recovery action available"
                            !liveCaptionText.isNullOrBlank() -> liveCaptionText.take(42)
                            state.latestA2uiCard != null -> state.latestA2uiCard?.title.orEmpty()
                            else -> "Replies, grounding sources & smart cards"
                        },
                        icon = Icons.Rounded.AutoAwesome,
                        expanded = liveDrawerExpanded,
                        onToggle = { liveDrawerExpanded = !liveDrawerExpanded },
                        badgeText = when {
                            state.aiError != null -> "ERR"
                            hasLiveFeedContent -> "LIVE"
                            else -> null
                        },
                        highlight = state.aiError != null || hasLiveFeedContent,
                        testTag = "home_drawer_live_feed",
                    ) {
                        val errMsg = state.aiError
                        if (errMsg != null) {
                            AiErrorRecoveryCard(
                                message = errMsg,
                                canRetry = !state.lastFailedPrompt.isNullOrBlank(),
                                onRetry = viewModel::retryLastAiQuery,
                                onOpenGemini = { viewModel.openInGeminiApp(context) },
                                onDismiss = viewModel::dismissAiError,
                            )
                        } else if (!liveCaptionText.isNullOrBlank()) {
                            if (!isDeepThinkingState && state.assistantReply.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .verticalScroll(rememberScrollState())
                                        .testTag("live_caption_text"),
                                ) {
                                    FormattedReplyContent(
                                        text = liveCaptionText,
                                        textColor = palette.accent.copy(alpha = 0.94f),
                                        textStyle = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Start,
                                        testTagPrefix = "home_reply",
                                    )
                                }
                            } else {
                                Text(
                                    text = liveCaptionText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.accent.copy(alpha = if (isDeepThinkingState) 0.96f else 0.88f),
                                    textAlign = TextAlign.Start,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("live_caption_text"),
                                )
                            }
                            if (!isDeepThinkingState && state.lastRouteBadge.isNotBlank()) {
                                val isUpgraded = state.lastRouteBadge.contains("upgraded", ignoreCase = true)
                                val modelSuffix = state.lastModelUsed.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                val latencySuffix = state.lastTurnLatencyMs.takeIf { it > 0L }?.let { " · ${it}ms" }.orEmpty()
                                Surface(
                                    shape = CircleShape,
                                    color = if (isUpgraded) palette.primary.copy(alpha = 0.16f) else CardDark.copy(alpha = 0.78f),
                                    border = BorderStroke(
                                        width = 0.8.dp,
                                        color = if (isUpgraded) palette.primary.copy(alpha = 0.55f) else BorderSubtle,
                                    ),
                                    modifier = Modifier.testTag("home_route_badge"),
                                ) {
                                    Text(
                                        text = "${state.lastRouteBadge}$modelSuffix$latencySuffix",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            letterSpacing = 0.5.sp,
                                        ),
                                        color = if (isUpgraded) palette.primary else TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Tap Listen or type a command to see live answers, citations, and interactive HUD cards here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }

                        if (state.lastGroundingSources.isNotEmpty()) {
                            GroundingSourcesRow(sources = state.lastGroundingSources)
                        }

                        val a2uiCard = state.latestA2uiCard
                        val latestLiveHud = (state.liveMessages.lastOrNull {
                            it.sender == com.example.live.LiveMessageSender.JARVIS
                        }?.card as? com.example.live.LiveVisualCard.DynamicHudCard)?.document
                        val isDuplicateLiveCard = a2uiCard != null &&
                            latestLiveHud != null &&
                            latestLiveHud.title == a2uiCard.title &&
                            latestLiveHud.blocks.size == a2uiCard.blocks.size
                        if (settings.generativeHudCardsEnabled && a2uiCard != null && !isDuplicateLiveCard) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                ZioDynamicHudCard(
                                    document = a2uiCard,
                                    onExecuteCommand = { cmd -> viewModel.submitTextQuery(cmd) },
                                )
                                IconButton(
                                    onClick = viewModel::dismissLatestA2uiCard,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .testTag("dismiss_a2ui_card_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.error_dismiss_cd),
                                        tint = TextMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Smart Drawer 2: Status, Mode Pills, Telemetry & Digest
                    val statusBadgeCount = buildList {
                        add("style")
                        if (state.connectorsSnapshot.activeCount > 0) add("conn")
                        if (state.isEffectivelyOffline) add("off")
                        if (settings.busyModeEnabled) add("busy")
                        if (state.unreadDigestCount > 0) add("digest")
                        if (state.backgroundTasks.isNotEmpty()) add("bg")
                    }.size
                    CockpitSmartDrawer(
                        title = "Status & Telemetry",
                        subtitle = "Voice style, links, PC Hub, telemetry & briefings",
                        icon = Icons.Rounded.Sensors,
                        expanded = statusDrawerExpanded,
                        onToggle = { statusDrawerExpanded = !statusDrawerExpanded },
                        badgeText = if (state.unreadDigestCount > 0) "${state.unreadDigestCount} NEW" else "$statusBadgeCount ACTIVE",
                        highlight = state.unreadDigestCount > 0 || state.backgroundTasks.isNotEmpty(),
                        testTag = "home_drawer_status",
                    ) {

                val activePreset = VoiceStyleDeliveryEngine.findPreset(settings.activePresetId)
                    ?: VoiceStyleDeliveryEngine.defaultPreset()
                val stylePillLabel = when {
                    state.isWhisperModeActive -> "WHISPER"
                    activePreset.id == "british_butler" -> "JARVIS"
                    activePreset.id == "excited_hype" -> "EXCITED"
                    activePreset.id == "calm_focus" -> "FOCUS"
                    activePreset.id == "indian_english" -> "INDIAN"
                    activePreset.id == "sarcastic_scifi" -> "SCIFI"
                    else -> activePreset.name.uppercase(Locale.US).take(10)
                }

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable { showStylePickerDialog = true }
                            .testTag("home_style_pill"),
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .clip(CircleShape)
                                .background(if (state.isWhisperModeActive) palette.container.copy(alpha = 0.85f) else MutedDark)
                                .border(
                                    1.dp,
                                    if (state.isWhisperModeActive) palette.accent else palette.primary.copy(alpha = 0.55f),
                                    CircleShape,
                                )
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stylePillLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 1.4.sp,
                                ),
                                color = palette.accent,
                            )
                        }
                    }
                    val activeConnCount = state.connectorsSnapshot.activeCount
                    val totalConnCount = state.connectorsSnapshot.totalCount
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenConnectors)
                            .testTag("home_connectors_pill"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeConnCount > 0) palette.primary.copy(alpha = 0.16f)
                                    else MutedDark,
                                )
                                .border(
                                    1.dp,
                                    if (activeConnCount > 0) palette.primary.copy(alpha = 0.7f) else BorderSubtle,
                                    CircleShape,
                                )
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Extension,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = when {
                                    !isOwnerAccessEnabled -> "CONNECTORS · SOON"
                                    activeConnCount > 0 -> "CONNECTORS · $activeConnCount/$totalConnCount"
                                    else -> "CONNECTORS"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 1.1.sp,
                                ),
                                color = if (isOwnerAccessEnabled) palette.accent else TextMuted,
                                maxLines = 1,
                            )
                        }
                    }
                    if (vyomHubState != null) {
                        val pcOnline = vyomHubState.deviceStatus.pcOnline
                        val hubPillColor = when {
                            !isOwnerAccessEnabled -> TextMuted
                            !vyomHubState.hasSecret -> palette.accent
                            pcOnline -> SuccessGreen
                            else -> DestructiveRed
                        }
                        val hubPillText = when {
                            !isOwnerAccessEnabled -> "VYOM HUB · SOON"
                            !vyomHubState.hasSecret -> "VYOM HUB"
                            pcOnline -> stringResource(R.string.vyom_hub_pc_online)
                            else -> stringResource(R.string.vyom_hub_pc_offline)
                        }.let { baseLabel ->
                            if (isOwnerAccessEnabled && vyomHubState.pendingSyncCount > 0) {
                                "$baseLabel · ${vyomHubState.pendingSyncCount}Q"
                            } else {
                                baseLabel
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onOpenVyomHub(
                                        if (vyomHubState.hasSecret) VyomHubTab.CHAT else VyomHubTab.SETTINGS,
                                    )
                                }
                                .testTag("home_pc_hub_pill"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .heightIn(min = 32.dp)
                                    .clip(CircleShape)
                                    .background(hubPillColor.copy(alpha = 0.13f))
                                    .border(1.dp, hubPillColor.copy(alpha = 0.5f), CircleShape)
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(hubPillColor),
                                )
                                Text(
                                    text = hubPillText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 1.1.sp,
                                    ),
                                    color = hubPillColor,
                                    maxLines = 1,
                                )
                            }
                        }
                        val pcCtrlEnabled = isOwnerAccessEnabled && state.pcControlModeEnabled
                        val pcCtrlCanToggleOn = isOwnerAccessEnabled && vyomHubState.hasSecret && pcOnline
                        val pcCtrlColor = when {
                            pcCtrlEnabled -> palette.primary
                            pcCtrlCanToggleOn -> TextMuted
                            else -> TextDim
                        }
                        val pcCtrlText = when {
                            !isOwnerAccessEnabled -> "PC CTRL · SOON"
                            pcCtrlEnabled -> stringResource(R.string.pc_control_pill_on)
                            else -> stringResource(R.string.pc_control_pill_off)
                        }
                        val pcCtrlCd = when {
                            !isOwnerAccessEnabled -> stringResource(R.string.feature_coming_soon_badge)
                            pcCtrlEnabled -> stringResource(R.string.pc_control_cd_toggle_on)
                            else -> stringResource(R.string.pc_control_cd_toggle_off)
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = pcCtrlCd }
                                .clickable(enabled = isOwnerAccessEnabled) { viewModel.togglePcControlMode() }
                                .testTag("home_pc_control_toggle"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .heightIn(min = 32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (pcCtrlEnabled) palette.primary.copy(alpha = 0.22f)
                                        else pcCtrlColor.copy(alpha = 0.08f),
                                    )
                                    .border(
                                        width = if (pcCtrlEnabled) 1.2.dp else 1.dp,
                                        color = if (pcCtrlEnabled) palette.primary.copy(alpha = 0.85f)
                                        else pcCtrlColor.copy(alpha = if (pcCtrlCanToggleOn) 0.45f else 0.25f),
                                        shape = CircleShape,
                                    )
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (pcCtrlEnabled) palette.primary
                                            else pcCtrlColor.copy(alpha = if (pcCtrlCanToggleOn) 0.8f else 0.4f),
                                        ),
                                )
                                Text(
                                    text = pcCtrlText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 1.1.sp,
                                    ),
                                    color = if (pcCtrlEnabled) palette.primary else pcCtrlColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (state.isEffectivelyOffline) {
                        HomeModePill(
                            text = stringResource(R.string.pill_offline),
                            tag = "home_offline_pill",
                        )
                    }
                    if (settings.busyModeEnabled) {
                        val busyLabel = if (settings.busyContext.isNotBlank()) {
                            "${stringResource(R.string.pill_busy)} · ${settings.busyContext.take(20)}"
                        } else {
                            stringResource(R.string.pill_busy)
                        }
                        HomeModePill(
                            text = busyLabel,
                            tag = "home_busy_pill",
                        )
                    }
                    if (settings.autoReply.mode != com.example.system.AutoReplyMode.OFF) {
                        HomeModePill(
                            text = "AUTO-REPLY ON",
                            tag = "home_auto_reply_pill",
                        )
                    }
                    if (state.headsetState.connected && settings.earbudReadout.enabled) {
                        HomeModePill(
                            text = "EARBUD LINK",
                            tag = "home_earbud_link_pill",
                        )
                    }
                    if (state.handoffState.running) {
                        HomeModePill(
                            text = stringResource(R.string.pill_lan),
                            tag = "home_lan_pill",
                        )
                    }
                    if (state.memoryRecalledBadge.isNotBlank()) {
                        HomeModePill(
                            text = state.memoryRecalledBadge,
                            tag = "home_memory_recalled_pill",
                        )
                    }
                    val activeTrace = state.lastPipelineTrace
                    if (settings.showPipelineTrace && activeTrace != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { showTraceDialog = true }
                                .testTag("home_pipeline_trace_pill"),
                        ) {
                            HomeModePill(
                                text = "PIPELINE",
                                tag = "home_pipeline_trace_badge",
                            )
                        }
                    }
                }

                if (settings.showTelemetryOnHome) {
                    HudTelemetry(
                        status = state.status,
                        liveAudioLevel = viewModel.liveAudioLevel,
                        isListening = orbActive,
                        isDeepReasoning = state.activeQueryRoute == QueryRoute.COMPLEX,
                        lastTurnLatencyMs = state.lastTurnLatencyMs,
                        sessionEstimatedTokens = state.sessionEstimatedTokens,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                ActivityManagerBar(
                    tasks = state.backgroundTasks,
                    onPause = { BackgroundTaskOrchestrator.pauseTask(it) },
                    onResume = { BackgroundTaskOrchestrator.resumeTask(it) },
                    onCancel = { BackgroundTaskOrchestrator.cancelTask(it) },
                    onDismiss = { BackgroundTaskOrchestrator.dismissTask(it) },
                    onClearCompleted = { BackgroundTaskOrchestrator.clearCompleted() },
                    modifier = Modifier.fillMaxWidth(),
                )

                com.example.ui.components.MultitaskQueueStrip(
                    queue = state.multitaskQueue,
                    onCancelTask = { viewModel.cancelMultitaskItem(it) },
                    onPromoteTask = { viewModel.promoteMultitaskItem(it) },
                    onStopAll = { viewModel.cancelAllMultitasks(speakNotice = true) },
                    onClearCompleted = { viewModel.clearCompletedMultitasks() },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.notificationDigestReport != null || state.unreadDigestCount > 0) {
                    NotificationDigestHudCard(
                        report = state.notificationDigestReport,
                        unreadCount = state.unreadDigestCount,
                        onSummarizeNow = { viewModel.runNotificationDigest(speakAloud = true) },
                        onMarkDigested = { viewModel.markNotificationsDigested() },
                        onQuickReplyPrompt = { prompt -> viewModel.submitTextQuery(prompt) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } // End Status & Telemetry Drawer

            // Smart Drawer 3: Transcript Feed
            if (settings.showTranscriptOnHome || state.transcript.isNotBlank()) {
                val transcriptLineCount = state.transcript.lineSequence().count { it.isNotBlank() }
                CockpitSmartDrawer(
                    title = "Transcript",
                    subtitle = if (transcriptLineCount == 0) "No transcript entries yet" else "$transcriptLineCount lines captured",
                    icon = Icons.Rounded.Forum,
                    expanded = transcriptDrawerExpanded,
                    onToggle = { transcriptDrawerExpanded = !transcriptDrawerExpanded },
                    badgeText = if (transcriptLineCount > 0) "$transcriptLineCount" else null,
                    testTag = "home_drawer_transcript",
                ) {
                    TranscriptPanel(
                        transcript = state.transcript,
                        interim = state.interim,
                        speechSupported = state.speechSupported,
                        onClear = viewModel::clearTranscript,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            val traceSnapshot = state.lastPipelineTrace
            if (showTraceDialog && traceSnapshot != null) {
                PipelineTraceDialog(
                    trace = traceSnapshot,
                    onDismiss = { showTraceDialog = false },
                )
            }

                AnimatedVisibility(visible = state.pcControlNoticeMessage.isNotBlank() && state.pcControlNoticeMessage.contains("offline", ignoreCase = true)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(DestructiveRed.copy(alpha = 0.14f))
                            .border(1.dp, DestructiveRed.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("home_pc_control_notice_banner"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(DestructiveRed),
                        )
                        Text(
                            text = state.pcControlNoticeMessage,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = TextBody,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { viewModel.clearPcControlNotice() },
                            modifier = Modifier.testTag("home_pc_control_notice_dismiss"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.pc_control_notice_dismiss),
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = vyomHubState?.toastBanner != null) {
                    vyomHubState?.toastBanner?.let { toast ->
                        Surface(
                            color = CardDark.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (toast.isError) DestructiveRed else SuccessGreen.copy(alpha = 0.65f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 600.dp)
                                .padding(top = 6.dp)
                                .testTag("home_vyom_toast_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (toast.isError) DestructiveRed else SuccessGreen,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(toast.title, style = MaterialTheme.typography.labelMedium, color = TextBody)
                                    Text(toast.message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                                IconButton(onClick = onDismissVyomToast) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.error_dismiss_cd),
                                        tint = TextMuted,
                                    )
                                }
                            }
                        }
                    }
                }

                // Priority Live Banners & Action Cards (always visible when urgent/active)

                    val agentMission = state.agentMissionState
                    if (agentMission.status != com.example.agent.AgentMissionStatus.IDLE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val awaitingConfirm = agentMission.status == com.example.agent.AgentMissionStatus.AWAITING_CONFIRMATION
                        val awaitingUserInput = agentMission.status == com.example.agent.AgentMissionStatus.AWAITING_USER_INPUT
                        val isErrorState = agentMission.status == com.example.agent.AgentMissionStatus.FAILED ||
                            agentMission.status == com.example.agent.AgentMissionStatus.ABORTED
                        val cardBorder = when {
                            awaitingConfirm || isErrorState -> DestructiveRed
                            awaitingUserInput || agentMission.isRunning -> palette.primary
                            else -> palette.accentBorderSoft
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardDark.copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("home_agent_mission_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.agent_mission_title),
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = 11.sp,
                                                letterSpacing = 1.4.sp,
                                            ),
                                            color = if (awaitingConfirm || isErrorState) DestructiveRed else palette.accent,
                                        )
                                        if (agentMission.isPcInitiated) {
                                            Text(
                                                text = stringResource(R.string.agent_mission_pc_badge),
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = palette.primary,
                                            )
                                        }
                                        Text(
                                            text = stringResource(
                                                R.string.agent_mission_step_fmt,
                                                agentMission.currentStep,
                                                agentMission.maxSteps,
                                            ),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = TextMuted,
                                        )
                                    }
                                    if (agentMission.isRunning) {
                                        Button(
                                            onClick = { viewModel.cancelAgentMission(speakNotice = true) },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = DestructiveRed,
                                                contentColor = Color.White,
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("home_agent_stop_button"),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.agent_mission_stop_btn),
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 10.sp),
                                            )
                                        }
                                    } else {
                                        IconButton(
                                            onClick = { viewModel.dismissAgentMissionCard() },
                                            modifier = Modifier.testTag("home_agent_dismiss_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.agent_mission_dismiss_cd),
                                                tint = TextMuted,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = agentMission.goal,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = TextBody,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val detailLine = when {
                                    awaitingConfirm && !agentMission.pendingConfirmationPrompt.isNullOrBlank() ->
                                        agentMission.pendingConfirmationPrompt
                                    awaitingUserInput && !agentMission.pendingUserQuestion.isNullOrBlank() ->
                                        agentMission.pendingUserQuestion
                                    agentMission.isRunning ->
                                        agentMission.lastThought.ifBlank { agentMission.currentBadge }
                                    else -> agentMission.toStatusSummary()
                                }
                                if (detailLine.isNotBlank()) {
                                    Text(
                                        text = detailLine,
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                        color = if (awaitingConfirm || isErrorState) DestructiveRed else palette.accent,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (awaitingConfirm &&
                                    (agentMission.pendingPermissionTarget.isNotBlank() ||
                                        agentMission.pendingPermissionContent.isNotBlank())
                                ) {
                                    val previewSummary = buildString {
                                        if (agentMission.pendingPermissionApp.isNotBlank()) {
                                            append(agentMission.pendingPermissionApp)
                                        }
                                        if (agentMission.pendingPermissionTarget.isNotBlank()) {
                                            if (isNotEmpty()) append(" · ")
                                            append("Target: ${agentMission.pendingPermissionTarget}")
                                        }
                                        if (agentMission.pendingPermissionContent.isNotBlank()) {
                                            if (isNotEmpty()) append("\n")
                                            append("\"${agentMission.pendingPermissionContent}\"")
                                        }
                                    }
                                    Text(
                                        text = previewSummary,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                        color = TextBody,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("home_agent_permission_preview"),
                                    )
                                }
                                if (agentMission.stepLog.isNotEmpty()) {
                                    val latest = agentMission.stepLog.last()
                                    Text(
                                        text = "#${latest.stepNumber} ${latest.actionLabel} · ${latest.outcome}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val showInAppConfirmButtons = awaitingConfirm &&
                                    (state.isAppInForeground || !state.accessibilityServiceEnabled)
                                if (showInAppConfirmButtons) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Button(
                                            onClick = { viewModel.confirmAgentHighRiskAction() },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primary,
                                                contentColor = VoidBlack,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("home_agent_confirm_button"),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.agent_mission_confirm_btn).uppercase(Locale.US),
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.rejectAgentHighRiskAction() },
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, BorderSubtle),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("home_agent_reject_button"),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.agent_mission_reject_btn).uppercase(Locale.US),
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                            )
                                        }
                                    }
                                } else if (awaitingUserInput) {
                                    var agentReplyDraft by remember(agentMission.missionId, agentMission.currentStep) {
                                        mutableStateOf("")
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = agentReplyDraft,
                                            onValueChange = { agentReplyDraft = it },
                                            placeholder = { Text("Reply to VYOM Agent…") },
                                            singleLine = true,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = palette.accent,
                                                unfocusedBorderColor = BorderSubtle,
                                                focusedTextColor = TextBody,
                                                unfocusedTextColor = TextBody,
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("home_agent_reply_input"),
                                        )
                                        Button(
                                            onClick = {
                                                val trimmed = agentReplyDraft.trim()
                                                if (trimmed.isNotEmpty()) {
                                                    viewModel.answerAgentQuestion(trimmed)
                                                    agentReplyDraft = ""
                                                }
                                            },
                                            enabled = agentReplyDraft.isNotBlank(),
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.primary,
                                                contentColor = VoidBlack,
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("home_agent_reply_send_button"),
                                        ) {
                                            Text(
                                                text = "SEND",
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.macroProgressBanner.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CardDark.copy(alpha = 0.94f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (state.macroRunning) palette.primary else palette.accentBorderSoft,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("home_macro_progress_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = state.macroProgressBanner,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.sp,
                                        letterSpacing = 1.1.sp,
                                    ),
                                    color = palette.accent,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                if (state.macroRunning) {
                                    Button(
                                        onClick = { viewModel.abortActiveMacro() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = DestructiveRed,
                                            contentColor = Color.White,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("home_macro_abort_button"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.home_macro_abort_btn),
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = 11.sp,
                                                letterSpacing = 1.2.sp,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.screenAutomationStepBanner.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CardDark.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, palette.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("home_screen_step_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = state.screenAutomationStepBanner,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.sp,
                                        letterSpacing = 1.2.sp,
                                    ),
                                    color = palette.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { viewModel.clearScreenStepBanner() },
                                    modifier = Modifier.testTag("home_screen_step_dismiss"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.error_dismiss_cd),
                                        tint = TextMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    val confirmSendPrompt = state.pendingSendConfirmationPrompt
                    val agentAwaitingConfirm = agentMission.isRunning &&
                        agentMission.status == com.example.agent.AgentMissionStatus.AWAITING_CONFIRMATION
                    val canShowInAppPermissionCard = state.isAppInForeground || !state.accessibilityServiceEnabled
                    if (confirmSendPrompt != null && !agentAwaitingConfirm && canShowInAppPermissionCard) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardDark.copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, palette.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("home_confirm_send_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = confirmSendPrompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBody,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = { viewModel.confirmPendingSendAction() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.primary,
                                            contentColor = VoidBlack,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("home_confirm_send_button"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.home_confirm_send_btn).uppercase(Locale.US),
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.dismissPendingSendConfirmation() },
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, BorderSubtle),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("home_cancel_send_button"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.home_cancel_send_btn).uppercase(Locale.US),
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val playStoreApp = state.pendingPlayStoreApp
                    if (playStoreApp != null && !agentAwaitingConfirm && canShowInAppPermissionCard) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardDark.copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, palette.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("home_play_store_offer_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.play_store_offer_prompt_fmt, playStoreApp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBody,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = { viewModel.confirmPendingPlayStoreDownload() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.primary,
                                            contentColor = VoidBlack,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("home_play_store_open_button"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.play_store_offer_open_btn).uppercase(Locale.US),
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.dismissPendingPlayStoreDownload() },
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, BorderSubtle),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("home_play_store_dismiss_button"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.play_store_offer_dismiss_btn).uppercase(Locale.US),
                                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val draft = state.pendingMessageDraft
                    if (draft != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        PendingMessageDraftCard(
                            draft = draft,
                            onBodyChange = viewModel::updatePendingDraftBody,
                            onSendSms = { viewModel.sendPendingDraftViaSms() },
                            onSendWhatsApp = { viewModel.sendPendingDraftViaWhatsApp() },
                            onDismiss = viewModel::dismissPendingMessageDraft,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }

                    // (A2UI card and Notification Digest moved cleanly into Smart Drawers above)

                    val ramble = state.rambleDictationState
                    if (ramble.active) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardDark.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, palette.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("home_ramble_dictation_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${stringResource(R.string.ramble_dictation_title)} · ${ramble.style.label.uppercase(Locale.US)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.accent,
                                    )
                                    IconButton(
                                        onClick = viewModel::cancelRambleDictation,
                                        modifier = Modifier.testTag("ramble_close_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.error_dismiss_cd),
                                            tint = TextMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                if (ramble.statusBanner.isNotBlank()) {
                                    Text(
                                        text = ramble.statusBanner,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                    )
                                }
                                if (ramble.cleanedText.isNotBlank()) {
                                    Text(
                                        text = ramble.cleanedText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextBody,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = viewModel::reinjectRambleDictation,
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, palette.accentBorderSoft),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ramble_reinject_button"),
                                        ) {
                                            Icon(imageVector = Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(R.string.ramble_reinject_btn),
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                } // End scrollable cockpit body
            }
        }
    }

    if (showStylePickerDialog) {
        AlertDialog(
            onDismissRequest = { showStylePickerDialog = false },
            containerColor = CardDark,
            titleContentColor = palette.accent,
            title = { Text("Voice Delivery Style") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceStyleDeliveryEngine.BUILTIN_PRESETS.forEach { preset ->
                        val isSelected = settings.activePresetId == preset.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) palette.container else MutedDark)
                                .border(
                                    1.dp,
                                    if (isSelected) palette.accent else BorderSubtle,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    viewModel.setActiveStylePreset(preset.id)
                                    showStylePickerDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("hud_quick_style_${preset.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) palette.accent else TextBody,
                                )
                                Text(
                                    text = "${preset.category.label} · ${preset.recommendedGeminiVoice}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                )
                            }
                            if (isSelected) {
                                Text(
                                    text = "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStylePickerDialog = false }) {
                    Text("Close", color = palette.accent)
                }
            },
        )
    }

    if (showToolsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showToolsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CardDark,
            contentColor = TextBody,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "COCKPIT TOOLS",
                    style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 1.6.sp),
                    color = palette.accent,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ProModeChip(
                        proModeEnabled = settings.proModeEnabled,
                        onToggle = {
                            viewModel.toggleProMode()
                        },
                        tag = "home_pro_mode_chip",
                    )
                    Surface(
                        onClick = {
                            showToolsSheet = false
                            viewModel.requestScreenAwarenessAnalysis()
                        },
                        shape = CircleShape,
                        color = MutedDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_ask_screen_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.ScreenshotMonitor, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = stringResource(R.string.home_ask_screen_chip),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            showToolsSheet = false
                            viewModel.openFocusGuardScreen()
                        },
                        shape = CircleShape,
                        color = MutedDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_study_guard_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.Shield, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = stringResource(R.string.home_study_guard_chip),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            showToolsSheet = false
                            viewModel.openInterpreterScreen()
                        },
                        shape = CircleShape,
                        color = MutedDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_interpreter_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.Translate, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = stringResource(R.string.home_interpreter_chip),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            showToolsSheet = false
                            viewModel.openDocumentStudyBuddyScreen()
                        },
                        shape = CircleShape,
                        color = MutedDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_doc_buddy_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = stringResource(R.string.home_doc_buddy_chip),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            showToolsSheet = false
                            viewModel.dockAsFloatingBubble()
                        },
                        shape = CircleShape,
                        color = MutedDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSoft),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_bubble_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.BubbleChart, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = stringResource(R.string.home_bubble_chip),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                    val cursorActive = settings.agentCursorManualEnabled
                    Surface(
                        onClick = {
                            showToolsSheet = false
                            if (!viewModel.toggleAgentCursorManual()) {
                                context.startActivity(viewModel.buildAccessibilitySettingsIntent())
                            }
                        },
                        shape = CircleShape,
                        color = if (cursorActive) palette.primary.copy(alpha = 0.24f) else MutedDark.copy(alpha = 0.85f),
                        border = BorderStroke(
                            1.dp,
                            if (cursorActive) palette.accent else palette.borderSoft,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_cursor_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.GpsFixed, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = stringResource(R.string.home_cursor_chip),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
                                color = palette.accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    editingCommandText?.let { draft ->
        AlertDialog(
            onDismissRequest = { editingCommandText = null },
            containerColor = CardDark,
            titleContentColor = Color.White,
            textContentColor = TextBody,
            title = { Text(stringResource(R.string.cmd_edit_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { editingCommandText = it },
                    singleLine = false,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextBody,
                        unfocusedTextColor = TextBody,
                        cursorColor = palette.accent,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("edit_voice_command_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = draft.trim()
                        editingCommandText = null
                        if (cleaned.isNotEmpty()) {
                            viewModel.submitTextQuery(cleaned)
                        }
                    },
                    enabled = draft.isNotBlank(),
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.primary),
                    modifier = Modifier.testTag("edit_voice_command_run_button"),
                ) {
                    Text(stringResource(R.string.cmd_edit_rerun_btn))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingCommandText = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = TextMuted),
                ) {
                    Text(stringResource(R.string.console_cancel))
                }
            },
        )
    }
}

@Composable
private fun PrimaryVoiceButton(
    status: VoiceEngineStatus,
    isListening: Boolean,
    isSimulating: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeGlow = status == VoiceEngineStatus.LISTENING ||
        status == VoiceEngineStatus.THINKING ||
        status == VoiceEngineStatus.SPEAKING ||
        isSimulating
    val label = when {
        status == VoiceEngineStatus.REQUESTING -> stringResource(R.string.btn_linking)
        status == VoiceEngineStatus.SPEAKING || status == VoiceEngineStatus.THINKING ->
            stringResource(R.string.btn_stop_session)
        isSimulating -> stringResource(R.string.btn_stop_demo)
        isListening -> stringResource(R.string.btn_stop_listening)
        else -> stringResource(R.string.btn_start_listening)
    }

    val palette = LocalOrbPalette.current
    Button(
        onClick = onClick,
        enabled = status != VoiceEngineStatus.REQUESTING,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (activeGlow) palette.primary else SecondaryDark,
            contentColor = if (activeGlow) VoidBlack else TextBody,
            disabledContainerColor = SecondaryDark.copy(alpha = 0.6f),
            disabledContentColor = TextDim,
        ),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
        modifier = modifier
            .height(56.dp)
            .drawBehind {
                if (activeGlow) {
                    val pad = 4.dp.toPx()
                    drawRoundRect(
                        color = palette.primary.copy(alpha = 0.25f),
                        topLeft = Offset(-pad, -pad),
                        size = Size(size.width + pad * 2f, size.height + pad * 2f),
                        cornerRadius = CornerRadius(size.height / 2f + pad),
                    )
                }
            }
            .testTag("mic_toggle_button"),
    ) {
        Icon(
            imageVector = if (activeGlow) Icons.Rounded.MicOff else Icons.Rounded.Mic,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, letterSpacing = 1.8.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun HomeModePill(text: String, tag: String) {
    val palette = LocalOrbPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.container.copy(alpha = 0.65f))
            .border(1.dp, palette.borderSoft, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .testTag(tag),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 1.1.sp,
            ),
            color = palette.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun VoiceCommandBanner(
    label: String,
    text: String,
    isVoice: Boolean,
    wasAutoCorrected: Boolean,
    rawHeard: String,
    canEdit: Boolean,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, palette.borderSoft),
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_voice_command_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = if (canEdit) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isVoice) Icons.Rounded.Mic else Icons.Rounded.Keyboard,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 1.1.sp,
                        ),
                        color = palette.accent.copy(alpha = 0.85f),
                    )
                    if (wasAutoCorrected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.primary.copy(alpha = 0.2f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                .testTag("home_autocorrect_badge"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = stringResource(R.string.cmd_autocorrect_badge),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.sp,
                                    letterSpacing = 0.8.sp,
                                ),
                                color = palette.primary,
                            )
                        }
                    }
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_voice_command_text"),
                )
                if (wasAutoCorrected && rawHeard.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.cmd_original_heard, rawHeard),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_voice_command_raw"),
                    )
                }
            }
            if (canEdit) {
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.testTag("voice_command_edit_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cmd_edit_cd),
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingMessageDraftCard(
    draft: PendingMessageDraft,
    onBodyChange: (String) -> Unit,
    onSendSms: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, palette.accentBorderSoft),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pending_message_draft_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.draft_card_title, draft.recipientName),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                        )
                        Text(
                            text = draft.recipientNumber ?: stringResource(R.string.draft_card_no_number),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("draft_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.draft_dismiss_cd),
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            OutlinedTextField(
                value = draft.body,
                onValueChange = onBodyChange,
                placeholder = { Text(stringResource(R.string.draft_card_body_hint), color = TextMuted) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = BorderSubtle,
                    focusedTextColor = TextBody,
                    unfocusedTextColor = TextBody,
                    cursorColor = palette.accent,
                ),
                modifier = Modifier.fillMaxWidth().testTag("draft_body_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onSendSms,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("draft_send_sms_button"),
                ) {
                    Text(
                        text = stringResource(R.string.draft_send_sms_btn),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                OutlinedButton(
                    onClick = onSendWhatsApp,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.borderSoft),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("draft_send_wa_button"),
                ) {
                    Text(
                        text = stringResource(R.string.draft_send_wa_btn),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
