package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.HudAtmosphere
import com.example.ui.components.StatusBadge
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.OutlinedButton
import com.example.firebase.OwnerFeatureAccess
import com.example.firebase.findActivity
import com.example.hub.VyomHubTab
import com.example.hub.VyomHubViewModel
import com.example.ui.components.FeatureComingSoonCard
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatspace.ChatSpaceViewModel
import com.example.chatspace.ui.ChatModelsSettingsSubBranch
import com.example.chatspace.ui.ChatSpaceScreen
import com.example.vyomcore.VyomApiProjectSlot
import com.example.voice.GeminiApiKeyHelper
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordMatcher

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisSettingsScreen(
    viewModel: VoiceEngineViewModel,
    initialSection: HubSection = HubSection.SETTINGS,
    onOpenDeskDock: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    vyomHubViewModel: VyomHubViewModel? = null,
    onOpenVyomHub: (VyomHubTab) -> Unit = {},
    isOwnerAccessEnabled: Boolean = OwnerFeatureAccess.isOwnerCurrentUser(),
    initialBranch: SettingsSubBranch = SettingsSubBranch.ROOT,
    onOpenLiveVoice: () -> Unit = {},
) {
    var activeSection by rememberSaveable(initialSection) { mutableStateOf(initialSection) }
    var activeBranch by rememberSaveable(initialBranch) { mutableStateOf(initialBranch) }
    val scrollState = rememberScrollState()
    val chatSpaceViewModel: ChatSpaceViewModel = viewModel()

    BackHandler(enabled = activeBranch == SettingsSubBranch.ROOT, onBack = onBack)

    LaunchedEffect(activeSection, activeBranch) {
        scrollState.scrollTo(0)
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val palette = LocalOrbPalette.current

    LaunchedEffect(viewModel, state.projectApiKeyPreviews, settings.projectSlotModels) {
        chatSpaceViewModel.bindExistingVyomGeminiSource(
            keyProvider = {
                val slots = listOf(
                    VyomApiProjectSlot.CHAT,
                    VyomApiProjectSlot.AGENT,
                    VyomApiProjectSlot.RESEARCH,
                    VyomApiProjectSlot.DEVICE,
                    VyomApiProjectSlot.ROUTER,
                )
                slots.firstNotNullOfOrNull { viewModel.getProjectApiKey(it)?.takeIf { k -> k.isNotBlank() } }
            },
            modelProvider = {
                val slots = listOf(
                    VyomApiProjectSlot.CHAT,
                    VyomApiProjectSlot.AGENT,
                    VyomApiProjectSlot.RESEARCH,
                    VyomApiProjectSlot.DEVICE,
                    VyomApiProjectSlot.ROUTER,
                )
                slots.firstNotNullOfOrNull { settings.selectedModelForProjectSlot(it).takeIf { m -> m.isNotBlank() } }
            },
        )
    }

    LaunchedEffect(vyomHubViewModel) {
        if (vyomHubViewModel != null) {
            chatSpaceViewModel.bindPcCommandDispatcher { action, paramsJson ->
                vyomHubViewModel.sendAgentPcCommand(action, paramsJson)
            }
        }
    }

    var phraseDraft by remember { mutableStateOf(settings.wakePhrase) }
    var phraseError by remember { mutableStateOf(false) }
    var overlayGranted by remember { mutableStateOf(viewModel.hasOverlayPermission()) }
    var micGranted by remember { mutableStateOf(viewModel.hasRecordAudioPermission()) }

    LaunchedEffect(settings.wakePhrase) {
        if (WakeWordMatcher.sanitizePhraseInput(phraseDraft) != settings.wakePhrase) {
            phraseDraft = settings.wakePhrase
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = viewModel.hasOverlayPermission()
                micGranted = viewModel.hasRecordAudioPermission()
                viewModel.refreshSecuritySnapshot()
                viewModel.refreshNotificationAccess()
                viewModel.refreshContactsPermission()
                viewModel.refreshAccessibilityServiceStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val adminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshSecuritySnapshot()
    }

    val wakePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.RECORD_AUDIO] == true || viewModel.hasRecordAudioPermission()
        micGranted = granted
        if (granted) viewModel.setWakeWordEnabled(true)
    }

    val micOnlyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted
    }

    val contactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshContactsPermission()
    }

    val onToggleWakeWord: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setWakeWordEnabled(false)
        } else {
            val needed = buildList {
                if (!viewModel.hasRecordAudioPermission()) add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !viewModel.hasNotificationPermission()) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (needed.isEmpty()) viewModel.setWakeWordEnabled(true)
            else wakePermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    val headerTitle = when (activeBranch) {
        SettingsSubBranch.ROOT -> when (activeSection) {
            HubSection.CONSOLE -> stringResource(R.string.console_title)
            HubSection.ACCESSIBILITY -> stringResource(R.string.accessibility_hub_title)
            HubSection.CONNECTORS -> stringResource(R.string.connectors_title)
            HubSection.SETTINGS -> stringResource(R.string.settings_title)
        }
        SettingsSubBranch.CONNECTORS -> stringResource(R.string.connectors_title)
        SettingsSubBranch.BEHAVIOR -> stringResource(R.string.branch_behavior_title)
        SettingsSubBranch.VOICE_OUTPUT -> stringResource(R.string.branch_voice_output_title)
        SettingsSubBranch.WAKE_WORD -> stringResource(R.string.branch_wake_word_title)
        SettingsSubBranch.MOTION_GESTURES -> stringResource(R.string.branch_motion_title)
        SettingsSubBranch.PERSONA_MEMORY -> stringResource(R.string.branch_persona_title)
        SettingsSubBranch.ROUTINES -> stringResource(R.string.branch_routines_title)
        SettingsSubBranch.SKILLS_CONTROLS -> stringResource(R.string.branch_skills_title)
        SettingsSubBranch.AGENT_VISION_AUTOMATION -> stringResource(R.string.branch_agent_vision_title)
        SettingsSubBranch.AGENT_DIAGNOSTICS -> stringResource(R.string.branch_agent_diagnostics_title)
        SettingsSubBranch.VISION_MULTIMODAL -> stringResource(R.string.branch_vision_title)
        SettingsSubBranch.WEATHER_NAVIGATION -> stringResource(R.string.branch_weather_title)
        SettingsSubBranch.NOTIFICATIONS -> stringResource(R.string.branch_notifications_title)
        SettingsSubBranch.APPEARANCE_AUDIO -> stringResource(R.string.branch_appearance_title)
        SettingsSubBranch.DESKTOP_HANDOFF -> stringResource(R.string.branch_handoff_title)
        SettingsSubBranch.WIDGET_EXPORT -> stringResource(R.string.branch_widget_title)
        SettingsSubBranch.DEVICE_ADMIN -> stringResource(R.string.branch_admin_title)
        SettingsSubBranch.PERFORMANCE_DIAGNOSTICS -> stringResource(R.string.branch_perf_title)
        SettingsSubBranch.GEMINI_API_ENGINE -> stringResource(R.string.branch_api_engine_title)
        SettingsSubBranch.MODELS -> stringResource(R.string.branch_models_title)
        SettingsSubBranch.CLOUD_SYNC -> stringResource(R.string.branch_cloud_title)
        SettingsSubBranch.VYOM_HUB -> stringResource(R.string.vyom_hub_settings_title)
        SettingsSubBranch.LAUNCHER_HUB -> stringResource(R.string.branch_launcher_title)
    }

    val backToRoot = { activeBranch = SettingsSubBranch.ROOT }
    val showBottomBar = activeBranch == SettingsSubBranch.ROOT

    Box(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        HudAtmosphere()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showBottomBar) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = BorderSubtle.copy(alpha = 0.65f))
                        NavigationBar(
                            containerColor = CardDark.copy(alpha = 0.94f),
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            val itemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = VoidBlack,
                                selectedTextColor = palette.accent,
                                indicatorColor = palette.primary,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted,
                            )
                            NavigationBarItem(
                                selected = activeSection == HubSection.CONSOLE,
                                onClick = {
                                    activeSection = HubSection.CONSOLE
                                    activeBranch = SettingsSubBranch.ROOT
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (activeSection == HubSection.CONSOLE) {
                                            Icons.Rounded.ChatBubble
                                        } else {
                                            Icons.Outlined.ChatBubbleOutline
                                        },
                                        contentDescription = stringResource(R.string.hub_tab_console),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.hub_tab_console),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (activeSection == HubSection.CONSOLE) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                    )
                                },
                                colors = itemColors,
                                modifier = Modifier.testTag("hub_tab_console"),
                            )
                            NavigationBarItem(
                                selected = activeSection == HubSection.ACCESSIBILITY,
                                onClick = {
                                    activeSection = HubSection.ACCESSIBILITY
                                    activeBranch = SettingsSubBranch.ROOT
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (activeSection == HubSection.ACCESSIBILITY) {
                                            Icons.Rounded.AccessibilityNew
                                        } else {
                                            Icons.Outlined.AccessibilityNew
                                        },
                                        contentDescription = stringResource(R.string.hub_tab_accessibility),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.hub_tab_accessibility),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (activeSection == HubSection.ACCESSIBILITY) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                    )
                                },
                                colors = itemColors,
                                modifier = Modifier.testTag("hub_tab_accessibility"),
                            )
                            NavigationBarItem(
                                selected = activeSection == HubSection.CONNECTORS,
                                onClick = {
                                    activeSection = HubSection.CONNECTORS
                                    activeBranch = SettingsSubBranch.ROOT
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (activeSection == HubSection.CONNECTORS) {
                                            Icons.Rounded.Extension
                                        } else {
                                            Icons.Outlined.Extension
                                        },
                                        contentDescription = stringResource(R.string.hub_tab_connectors),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.hub_tab_connectors),
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (activeSection == HubSection.CONNECTORS) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                    )
                                },
                                colors = itemColors,
                                modifier = Modifier.testTag("hub_tab_connectors"),
                            )
                            NavigationBarItem(
                                selected = activeSection == HubSection.SETTINGS,
                                onClick = {
                                    activeSection = HubSection.SETTINGS
                                    activeBranch = SettingsSubBranch.ROOT
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (activeSection == HubSection.SETTINGS) {
                                            Icons.Rounded.Settings
                                        } else {
                                            Icons.Outlined.Settings
                                        },
                                        contentDescription = stringResource(R.string.hub_tab_settings),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.hub_tab_settings),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (activeSection == HubSection.SETTINGS) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                    )
                                },
                                colors = itemColors,
                                modifier = Modifier.testTag("hub_tab_settings"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            val isChatSpaceFullHeight = activeBranch == SettingsSubBranch.ROOT && activeSection == HubSection.CONSOLE
            if (isChatSpaceFullHeight) {
                ChatSpaceScreen(
                    chatViewModel = chatSpaceViewModel,
                    onBack = onBack,
                    onOpenModelsSettings = {
                        activeSection = HubSection.SETTINGS
                        activeBranch = SettingsSubBranch.MODELS
                    },
                    onOpenLiveVoice = onOpenLiveVoice,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                IconButton(
                                    onClick = {
                                        if (activeBranch == SettingsSubBranch.ROOT) onBack()
                                        else activeBranch = SettingsSubBranch.ROOT
                                    },
                                    modifier = Modifier.testTag("settings_back_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(
                                            if (activeBranch == SettingsSubBranch.ROOT) R.string.cd_back
                                            else R.string.branch_back_hub,
                                        ),
                                        tint = palette.accent,
                                    )
                                }
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                )
                            }
                            StatusBadge(status = state.status)
                        }

                        val navKey = if (activeBranch == SettingsSubBranch.ROOT) "root_$activeSection" else activeBranch.name
                        Crossfade(
                            targetState = navKey,
                            animationSpec = tween(durationMillis = 180),
                            label = "hub_navigation_fade",
                        ) { key ->
                            when (key) {
                                "root_${HubSection.CONSOLE}" -> Unit

                            "root_${HubSection.CONNECTORS}" -> {
                                if (!isOwnerAccessEnabled) {
                                    FeatureComingSoonCard(
                                        title = stringResource(R.string.connectors_coming_soon_title),
                                        description = stringResource(R.string.connectors_coming_soon_desc),
                                        tag = "connectors_coming_soon_card",
                                    )
                                } else {
                                    ConnectorsScreenContent(
                                        snapshot = state.connectorsSnapshot,
                                        onRefresh = { viewModel.refreshConnectorsState() },
                                        onToggleEnabled = { id, enabled -> viewModel.setConnectorEnabled(id, enabled) },
                                        onConsentSuccess = { ids -> viewModel.markConnectorsAuthorized(ids) },
                                        onAuthorizationMessage = { msg, err -> viewModel.setConnectorStatusMessage(msg, err) },
                                        onRevokeAll = { viewModel.revokeAllConnectors(context.findActivity()) },
                                        onToggleAppEnabled = { id, enabled -> viewModel.setAppConnectorEnabled(id, enabled) },
                                        onVerifyAndConnectAppToken = { id, token -> viewModel.verifyAndConnectAppToken(id, token) },
                                        onStartSpotifyPkce = { cid -> viewModel.startSpotifyOAuthPkce(cid, context) },
                                        onConnectWhatsAppBridge = { viewModel.connectWhatsAppBridge() },
                                        onDisconnectApp = { id -> viewModel.disconnectAppConnector(id) },
                                        onAddMcpServer = { name, url, header, token ->
                                            viewModel.addAndTestMcpServer(name, url, header, token)
                                        },
                                        onTestMcpServer = { id -> viewModel.testMcpServer(id) },
                                        onToggleMcpEnabled = { id, enabled -> viewModel.toggleMcpServer(id, enabled) },
                                        onRemoveMcpServer = { id -> viewModel.removeMcpServer(id) },
                                        onTryPrompt = { prompt ->
                                            onBack()
                                            viewModel.submitTextQuery(prompt)
                                        },
                                    )
                                }
                            }

                            "root_${HubSection.ACCESSIBILITY}" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    QuickAccessStatusRow(
                                        micGranted = micGranted,
                                        overlayGranted = overlayGranted,
                                        notifAccessGranted = state.notificationAccessEnabled,
                                        adminActive = state.securitySnapshot.isAdminActive,
                                        contactsGranted = state.contactsPermissionGranted,
                                        onMicClick = {
                                            if (!micGranted) {
                                                micOnlyLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            } else {
                                                activeBranch = SettingsSubBranch.WAKE_WORD
                                            }
                                        },
                                        onOverlayClick = {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}"),
                                                ),
                                            )
                                        },
                                        onNotifClick = { activeBranch = SettingsSubBranch.NOTIFICATIONS },
                                        onAdminClick = { activeBranch = SettingsSubBranch.DEVICE_ADMIN },
                                        onContactsClick = {
                                            if (!state.contactsPermissionGranted) {
                                                contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                                            } else {
                                                activeBranch = SettingsSubBranch.SKILLS_CONTROLS
                                            }
                                        },
                                    )

                                    HudSectionLabel(stringResource(R.string.access_group_voice))
                                    HudGlassCard {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.RecordVoiceOver,
                                                title = stringResource(R.string.branch_voice_output_title),
                                                subtitle = stringResource(R.string.branch_voice_output_desc),
                                                badge = when {
                                                    !settings.ttsEnabled -> "OFF"
                                                    settings.neuralVoiceEnabled -> "NEURAL"
                                                    else -> "DEVICE"
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.VOICE_OUTPUT },
                                                tag = "branch_voice_output_button",
                                            )
                                            var isDefaultAssist by remember(context) {
                                                mutableStateOf(com.example.voice.AssistSettingsHelper.isDefaultAssistant(context))
                                            }
                                            val lifecycleOwner = LocalLifecycleOwner.current
                                            DisposableEffect(lifecycleOwner, context) {
                                                val observer = LifecycleEventObserver { _, event ->
                                                    if (event == Lifecycle.Event.ON_RESUME) {
                                                        isDefaultAssist = com.example.voice.AssistSettingsHelper.isDefaultAssistant(context)
                                                    }
                                                }
                                                lifecycleOwner.lifecycle.addObserver(observer)
                                                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                                            }
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Hearing,
                                                title = stringResource(R.string.branch_wake_word_title),
                                                subtitle = stringResource(R.string.branch_wake_word_desc),
                                                badge = if (isDefaultAssist) "DEFAULT" else "SETUP",
                                                onClick = { activeBranch = SettingsSubBranch.WAKE_WORD },
                                                tag = "branch_wake_word_button",
                                            )
                                            val motionActiveCount = listOf(
                                                settings.motionFlipStandbyEnabled,
                                                settings.motionShakeWakeEnabled,
                                                settings.motionUprightDockEnabled,
                                            ).count { it }
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Sensors,
                                                title = stringResource(R.string.branch_motion_title),
                                                subtitle = stringResource(R.string.branch_motion_desc),
                                                badge = when {
                                                    state.airHandMouseState.enabled -> "AIR MOUSE ON"
                                                    motionActiveCount > 0 -> "$motionActiveCount ON"
                                                    else -> "OFF"
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.MOTION_GESTURES },
                                                tag = "branch_motion_gestures_button",
                                            )
                                        }
                                    }

                                    HudSectionLabel(stringResource(R.string.auto_wake_section_title))
                                    AutoWakeOnUnlockCard(state = state, viewModel = viewModel)

                                    HudSectionLabel("Scheduled Unlock Briefings")
                                    UnlockBriefingSettingsCard()

                                    HudSectionLabel(stringResource(R.string.access_group_controls))
                                    HudGlassCard {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Bolt,
                                                title = stringResource(R.string.branch_skills_title),
                                                subtitle = stringResource(R.string.branch_skills_desc),
                                                badge = "${state.indexedAppCount} APPS",
                                                onClick = { activeBranch = SettingsSubBranch.SKILLS_CONTROLS },
                                                tag = "branch_skills_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.AutoAwesome,
                                                title = stringResource(R.string.branch_agent_vision_title),
                                                subtitle = stringResource(R.string.branch_agent_vision_desc),
                                                badge = if (settings.universalVisionAgentEnabled) "ACTIVE" else "OFF",
                                                onClick = { activeBranch = SettingsSubBranch.AGENT_VISION_AUTOMATION },
                                                tag = "branch_agent_vision_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Speed,
                                                title = stringResource(R.string.branch_agent_diagnostics_title),
                                                subtitle = stringResource(R.string.branch_agent_diagnostics_desc),
                                                badge = "${state.agentDiagnostics.successRatePercent}% SR",
                                                onClick = { activeBranch = SettingsSubBranch.AGENT_DIAGNOSTICS },
                                                tag = "branch_agent_diagnostics_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.NotificationsActive,
                                                title = stringResource(R.string.branch_notifications_title),
                                                subtitle = stringResource(R.string.branch_notifications_desc),
                                                badge = when {
                                                    settings.busyModeEnabled -> stringResource(R.string.notif_badge_busy)
                                                    state.notificationAccessEnabled -> "${state.notifications.size} ALERTS"
                                                    else -> "SETUP"
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.NOTIFICATIONS },
                                                tag = "branch_notifications_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.AdminPanelSettings,
                                                title = stringResource(R.string.branch_admin_title),
                                                subtitle = stringResource(R.string.branch_admin_desc),
                                                badge = stringResource(
                                                    if (state.securitySnapshot.isAdminActive) R.string.admin_status_active
                                                    else R.string.admin_status_inactive,
                                                ),
                                                onClick = { activeBranch = SettingsSubBranch.DEVICE_ADMIN },
                                                tag = "branch_admin_button",
                                            )
                                        }
                                    }
                                }
                            }

                            "root_${HubSection.SETTINGS}" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    HudSectionLabel(stringResource(R.string.settings_group_personal))
                                    HudGlassCard {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Psychology,
                                                title = stringResource(R.string.branch_behavior_title),
                                                subtitle = stringResource(R.string.branch_behavior_desc),
                                                badge = "${settings.behavior.effectiveAssistantName} · ${settings.behavior.personaPreset.shortBadge}",
                                                onClick = { activeBranch = SettingsSubBranch.BEHAVIOR },
                                                tag = "branch_behavior_button",
                                            )
                                            val totalMemoryBadgeCount = state.savedNotes.size + state.episodicMemories.size
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Person,
                                                title = stringResource(R.string.branch_persona_title),
                                                subtitle = stringResource(R.string.branch_persona_desc),
                                                badge = if (totalMemoryBadgeCount > 0) {
                                                    stringResource(R.string.memory_count_badge, totalMemoryBadgeCount)
                                                } else {
                                                    settings.assistantTone.name
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.PERSONA_MEMORY },
                                                tag = "branch_persona_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.PlayCircleOutline,
                                                title = stringResource(R.string.branch_routines_title),
                                                subtitle = stringResource(R.string.branch_routines_desc),
                                                badge = "${state.routines.count { it.enabled }} ACTIVE",
                                                onClick = { activeBranch = SettingsSubBranch.ROUTINES },
                                                tag = "branch_routines_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Palette,
                                                title = stringResource(R.string.branch_appearance_title),
                                                subtitle = stringResource(R.string.branch_appearance_desc),
                                                badge = if (state.isLockdownAlertActive) {
                                                    stringResource(R.string.alert_mode_badge)
                                                } else {
                                                    settings.orbTheme.shortCode
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.APPEARANCE_AUDIO },
                                                tag = "branch_appearance_button",
                                            )
                                        }
                                    }

                                    HudSectionLabel(stringResource(R.string.settings_group_connected))
                                    HudGlassCard {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Extension,
                                                title = stringResource(R.string.branch_connectors_title),
                                                subtitle = if (isOwnerAccessEnabled) {
                                                    stringResource(R.string.branch_connectors_desc)
                                                } else {
                                                    stringResource(R.string.feature_coming_soon_badge)
                                                },
                                                badge = if (isOwnerAccessEnabled) {
                                                    "${state.connectorsSnapshot.activeCount}/${state.connectorsSnapshot.totalCount} LIVE"
                                                } else {
                                                    stringResource(R.string.feature_coming_soon_short)
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.CONNECTORS },
                                                tag = "branch_connectors_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.AutoAwesome,
                                                title = stringResource(R.string.branch_vision_title),
                                                subtitle = stringResource(R.string.branch_vision_desc),
                                                badge = if (settings.visionEnabled) "READY" else "OFF",
                                                onClick = { activeBranch = SettingsSubBranch.VISION_MULTIMODAL },
                                                tag = "branch_vision_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.WbSunny,
                                                title = stringResource(R.string.branch_weather_title),
                                                subtitle = stringResource(R.string.branch_weather_desc),
                                                badge = state.weatherSnapshot?.let { "${it.temperatureC}°C" }
                                                    ?: if (settings.weatherEnabled) "LIVE" else "OFF",
                                                onClick = { activeBranch = SettingsSubBranch.WEATHER_NAVIGATION },
                                                tag = "branch_weather_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Key,
                                                title = stringResource(R.string.branch_api_engine_title),
                                                subtitle = stringResource(R.string.branch_api_engine_desc),
                                                badge = GeminiApiKeyHelper.fiveProjectBadge(
                                                    state.projectApiKeyPreviews,
                                                ),
                                                onClick = { activeBranch = SettingsSubBranch.GEMINI_API_ENGINE },
                                                tag = "branch_api_engine_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Tune,
                                                title = stringResource(R.string.branch_models_title),
                                                subtitle = stringResource(R.string.branch_models_desc),
                                                badge = "BYO",
                                                onClick = { activeBranch = SettingsSubBranch.MODELS },
                                                tag = "branch_models_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.CloudDone,
                                                title = stringResource(R.string.branch_cloud_title),
                                                subtitle = stringResource(R.string.branch_cloud_desc),
                                                badge = if (state.cloudSyncActive) "SYNCED" else "LOCAL",
                                                onClick = { activeBranch = SettingsSubBranch.CLOUD_SYNC },
                                                tag = "branch_cloud_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.DesktopWindows,
                                                title = stringResource(R.string.branch_handoff_title),
                                                subtitle = stringResource(R.string.branch_handoff_desc),
                                                badge = when {
                                                    state.handoffState.running -> "LIVE"
                                                    state.isEffectivelyOffline -> stringResource(R.string.pill_offline)
                                                    else -> stringResource(R.string.pill_lan)
                                                },
                                                onClick = { activeBranch = SettingsSubBranch.DESKTOP_HANDOFF },
                                                tag = "branch_handoff_button",
                                            )
                                            if (vyomHubViewModel != null) {
                                                val hubState by vyomHubViewModel.uiState.collectAsStateWithLifecycle()
                                                SubBranchNavRow(
                                                    icon = Icons.Rounded.CloudSync,
                                                    title = stringResource(R.string.branch_vyom_hub_title),
                                                    subtitle = if (isOwnerAccessEnabled) {
                                                        stringResource(R.string.branch_vyom_hub_desc)
                                                    } else {
                                                        stringResource(R.string.feature_coming_soon_badge)
                                                    },
                                                    badge = if (!isOwnerAccessEnabled) {
                                                        stringResource(R.string.feature_coming_soon_short)
                                                    } else {
                                                        when {
                                                            !hubState.hasSecret && hubState.pendingSyncCount > 0 -> "SETUP · ${hubState.pendingSyncCount}Q"
                                                            !hubState.hasSecret -> "SETUP"
                                                            hubState.pendingSyncCount > 0 -> "${hubState.pendingSyncCount}Q"
                                                            hubState.deviceStatus.pcOnline -> stringResource(R.string.vyom_hub_pc_online)
                                                            else -> stringResource(R.string.vyom_hub_pc_offline)
                                                        }
                                                    },
                                                    onClick = { activeBranch = SettingsSubBranch.VYOM_HUB },
                                                    tag = "branch_vyom_hub_button",
                                                )
                                                val pcOnline = hubState.deviceStatus.pcOnline
                                                val pcCtrlSubtitle = if (!isOwnerAccessEnabled) {
                                                    stringResource(R.string.feature_coming_soon_badge)
                                                } else {
                                                    when {
                                                        !hubState.hasSecret -> stringResource(R.string.pc_control_settings_setup)
                                                        !pcOnline -> stringResource(R.string.pc_control_settings_offline)
                                                        state.pcControlModeEnabled -> stringResource(R.string.pc_control_settings_on)
                                                        else -> stringResource(R.string.pc_control_settings_off)
                                                    }
                                                }
                                                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                                                HudSettingToggleRow(
                                                    title = stringResource(R.string.pc_control_settings_title),
                                                    subtitle = pcCtrlSubtitle,
                                                    checked = isOwnerAccessEnabled && state.pcControlModeEnabled,
                                                    enabled = isOwnerAccessEnabled,
                                                    onCheckedChange = { enable ->
                                                        viewModel.setPcControlMode(enable, speakNotice = true)
                                                    },
                                                    tag = "settings_pc_control_toggle",
                                                )
                                            }
                                        }
                                    }

                                    HudSectionLabel(stringResource(R.string.settings_group_system))
                                    HudGlassCard {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Home,
                                                title = stringResource(R.string.branch_launcher_title),
                                                subtitle = stringResource(R.string.branch_launcher_desc),
                                                badge = "HOME",
                                                onClick = { activeBranch = SettingsSubBranch.LAUNCHER_HUB },
                                                tag = "branch_launcher_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Widgets,
                                                title = stringResource(R.string.branch_widget_title),
                                                subtitle = stringResource(R.string.branch_widget_desc),
                                                badge = "HUD",
                                                onClick = { activeBranch = SettingsSubBranch.WIDGET_EXPORT },
                                                tag = "branch_widget_button",
                                            )
                                            SubBranchNavRow(
                                                icon = Icons.Rounded.Speed,
                                                title = stringResource(R.string.branch_perf_title),
                                                subtitle = stringResource(R.string.branch_perf_desc),
                                                badge = "${settings.targetFps.fps} FPS",
                                                onClick = { activeBranch = SettingsSubBranch.PERFORMANCE_DIAGNOSTICS },
                                                tag = "branch_perf_button",
                                            )
                                        }
                                    }

                                    Text(
                                        text = stringResource(
                                            R.string.app_version_footer,
                                            BuildConfig.VERSION_NAME,
                                            BuildConfig.VERSION_CODE,
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        ),
                                        color = palette.accent.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("settings_version_tag"),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "© 2026 Kushal · All Copyrights Reserved",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                fontSize = 11.sp,
                                            ),
                                            color = TextMuted,
                                        )
                                        Text(
                                            text = "Developer: Kushal · JEE aspirant and part-time developer",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                fontSize = 11.sp,
                                            ),
                                            color = TextMuted.copy(alpha = 0.8f),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                            }

                            SettingsSubBranch.CONNECTORS.name -> {
                                BackHandler(onBack = backToRoot)
                                if (!isOwnerAccessEnabled) {
                                    FeatureComingSoonCard(
                                        title = stringResource(R.string.connectors_coming_soon_title),
                                        description = stringResource(R.string.connectors_coming_soon_desc),
                                        tag = "connectors_coming_soon_card",
                                    )
                                } else {
                                    ConnectorsScreenContent(
                                        snapshot = state.connectorsSnapshot,
                                        onRefresh = { viewModel.refreshConnectorsState() },
                                        onToggleEnabled = { id, enabled -> viewModel.setConnectorEnabled(id, enabled) },
                                        onConsentSuccess = { ids -> viewModel.markConnectorsAuthorized(ids) },
                                        onAuthorizationMessage = { msg, err -> viewModel.setConnectorStatusMessage(msg, err) },
                                        onRevokeAll = { viewModel.revokeAllConnectors(context.findActivity()) },
                                        onToggleAppEnabled = { id, enabled -> viewModel.setAppConnectorEnabled(id, enabled) },
                                        onVerifyAndConnectAppToken = { id, token -> viewModel.verifyAndConnectAppToken(id, token) },
                                        onStartSpotifyPkce = { cid -> viewModel.startSpotifyOAuthPkce(cid, context) },
                                        onConnectWhatsAppBridge = { viewModel.connectWhatsAppBridge() },
                                        onDisconnectApp = { id -> viewModel.disconnectAppConnector(id) },
                                        onAddMcpServer = { name, url, header, token ->
                                            viewModel.addAndTestMcpServer(name, url, header, token)
                                        },
                                        onTestMcpServer = { id -> viewModel.testMcpServer(id) },
                                        onToggleMcpEnabled = { id, enabled -> viewModel.toggleMcpServer(id, enabled) },
                                        onRemoveMcpServer = { id -> viewModel.removeMcpServer(id) },
                                        onTryPrompt = { prompt ->
                                            onBack()
                                            viewModel.submitTextQuery(prompt)
                                        },
                                    )
                                }
                            }
                            SettingsSubBranch.VOICE_OUTPUT.name -> VoiceOutputSubBranch(
                                state = state,
                                viewModel = viewModel,
                                onBackToRoot = backToRoot,
                                onOpenApiEngine = { activeBranch = SettingsSubBranch.GEMINI_API_ENGINE },
                            )
                            SettingsSubBranch.WAKE_WORD.name -> WakeWordSubBranch(
                                state = state,
                                viewModel = viewModel,
                                phraseDraft = phraseDraft,
                                phraseError = phraseError,
                                overlayGranted = overlayGranted,
                                onPhraseDraftChange = { phraseDraft = it },
                                onPhraseErrorChange = { phraseError = it },
                                onToggleWakeWord = onToggleWakeWord,
                                onBackToRoot = backToRoot,
                            )
                            SettingsSubBranch.BEHAVIOR.name -> BehaviorSettingsSubBranch(
                                state = state,
                                viewModel = viewModel,
                                onOpenPersonaMemory = { activeBranch = SettingsSubBranch.PERSONA_MEMORY },
                                onBackToRoot = backToRoot,
                            )
                            SettingsSubBranch.MOTION_GESTURES.name -> MotionGestureSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.PERSONA_MEMORY.name -> PersonaMemorySubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.ROUTINES.name -> RoutinesSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.SKILLS_CONTROLS.name -> SkillsControlsSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.AGENT_VISION_AUTOMATION.name -> AgentVisionSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.AGENT_DIAGNOSTICS.name -> AgentDiagnosticsSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.VISION_MULTIMODAL.name -> VisionMultimodalSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.WEATHER_NAVIGATION.name -> WeatherNavigationSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.NOTIFICATIONS.name -> NotificationsSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.APPEARANCE_AUDIO.name -> AppearanceAudioSubBranch(
                                state = state,
                                viewModel = viewModel,
                                onOpenDeskDock = onOpenDeskDock,
                                onBackToRoot = backToRoot,
                            )
                            SettingsSubBranch.DESKTOP_HANDOFF.name -> DesktopHandoffSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.WIDGET_EXPORT.name -> WidgetExportSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.DEVICE_ADMIN.name -> DeviceAdminSubBranch(
                                state = state,
                                viewModel = viewModel,
                                onActivateAdmin = { adminLauncher.launch(viewModel.buildDeviceAdminActivationIntent()) },
                                onBackToRoot = backToRoot,
                            )
                            SettingsSubBranch.PERFORMANCE_DIAGNOSTICS.name -> PerformanceDiagnosticsSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.GEMINI_API_ENGINE.name -> GeminiApiSettingsSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.MODELS.name -> ChatModelsSettingsSubBranch(
                                chatViewModel = chatSpaceViewModel,
                                onBackToRoot = backToRoot,
                            )
                            SettingsSubBranch.CLOUD_SYNC.name -> CloudSyncSettingsSubBranch(state, viewModel, backToRoot)
                            SettingsSubBranch.LAUNCHER_HUB.name -> com.example.launcher.ui.LauncherSettingsSubBranch(
                                onBackToRoot = backToRoot,
                            )
                            SettingsSubBranch.VYOM_HUB.name -> {
                                BackHandler(onBack = backToRoot)
                                if (!isOwnerAccessEnabled) {
                                    FeatureComingSoonCard(
                                        title = stringResource(R.string.vyom_hub_coming_soon_title),
                                        description = stringResource(R.string.vyom_hub_coming_soon_desc),
                                        tag = "vyom_hub_coming_soon_card",
                                    )
                                } else if (vyomHubViewModel != null) {
                                    val hubState by vyomHubViewModel.uiState.collectAsStateWithLifecycle()
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        HudGlassCard {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                HudSectionLabel("Synced Workspace")
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    OutlinedButton(
                                                        onClick = { onOpenVyomHub(VyomHubTab.CHAT) },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("settings_open_hub_chat_btn"),
                                                    ) {
                                                        Icon(Icons.Rounded.ChatBubble, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(stringResource(R.string.vyom_hub_tab_chat), color = palette.accent)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onOpenVyomHub(VyomHubTab.MEMORIES) },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("settings_open_hub_memories_btn"),
                                                    ) {
                                                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(stringResource(R.string.vyom_hub_tab_memories), color = palette.accent)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onOpenVyomHub(VyomHubTab.CONTROL) },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("settings_open_hub_control_btn"),
                                                    ) {
                                                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(stringResource(R.string.vyom_hub_tab_control), color = palette.accent)
                                                    }
                                                }
                                            }
                                        }
                                        VyomHubSettingsCards(
                                            state = hubState,
                                            onSaveSettings = { s, u -> vyomHubViewModel.saveSettings(s, u) },
                                            onClearSecret = { vyomHubViewModel.clearSecret() },
                                            onTestConnection = { vyomHubViewModel.testConnection() },
                                            onSpeakRepliesChanged = { vyomHubViewModel.setSpeakRepliesAloud(it) },
                                            onVibrateChanged = { vyomHubViewModel.setVibrateOnIncomingCommand(it) },
                                            onSyncQueueNow = { vyomHubViewModel.syncPendingQueueNow() },
                                        )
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
