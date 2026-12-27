package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.components.FormattedReplyContent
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.firebase.OwnerFeatureAccess
import com.example.hub.VyomHubTab
import com.example.hub.VyomHubUiState
import com.example.hub.VyomHubViewModel
import com.example.hub.VyomMessage
import com.example.hub.VyomSocketState
import com.example.ui.components.FeatureComingSoonScreen
import com.example.ui.components.HudAtmosphere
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VyomHubScreen(
    viewModel: VyomHubViewModel,
    onOpenClassicOrb: () -> Unit,
    modifier: Modifier = Modifier,
    isOwnerAccessEnabled: Boolean = OwnerFeatureAccess.isOwnerCurrentUser(),
) {
    if (!isOwnerAccessEnabled) {
        FeatureComingSoonScreen(
            title = stringResource(R.string.vyom_hub_coming_soon_title),
            description = stringResource(R.string.vyom_hub_coming_soon_desc),
            onBack = onOpenClassicOrb,
            screenTag = "vyom_hub_coming_soon_screen",
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalOrbPalette.current

    // Request POST_NOTIFICATIONS on Android 13+ so incoming PC notify commands can show system alerts.
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = state.activeTab != VyomHubTab.CHAT) {
        viewModel.selectTab(VyomHubTab.CHAT)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack),
    ) {
        HudAtmosphere()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                VyomHubHeader(
                    state = state,
                    onRefresh = {
                        viewModel.refreshHealth()
                        viewModel.syncContext(showSpinner = true)
                    },
                    onOpenClassicOrb = onOpenClassicOrb,
                )
            },
            bottomBar = {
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
                            selected = state.activeTab == VyomHubTab.CHAT,
                            onClick = { viewModel.selectTab(VyomHubTab.CHAT) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == VyomHubTab.CHAT) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = stringResource(R.string.vyom_hub_tab_chat),
                                )
                            },
                            label = { Text(stringResource(R.string.vyom_hub_tab_chat)) },
                            colors = itemColors,
                            modifier = Modifier.testTag("nav_tab_chat"),
                        )
                        NavigationBarItem(
                            selected = state.activeTab == VyomHubTab.MEMORIES,
                            onClick = { viewModel.selectTab(VyomHubTab.MEMORIES) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == VyomHubTab.MEMORIES) Icons.Rounded.Memory else Icons.Outlined.Memory,
                                    contentDescription = stringResource(R.string.vyom_hub_tab_memories),
                                )
                            },
                            label = { Text(stringResource(R.string.vyom_hub_tab_memories)) },
                            colors = itemColors,
                            modifier = Modifier.testTag("nav_tab_memories"),
                        )
                        NavigationBarItem(
                            selected = state.activeTab == VyomHubTab.CONTROL,
                            onClick = { viewModel.selectTab(VyomHubTab.CONTROL) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == VyomHubTab.CONTROL) Icons.Rounded.Tune else Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.vyom_hub_tab_control),
                                )
                            },
                            label = { Text(stringResource(R.string.vyom_hub_tab_control)) },
                            colors = itemColors,
                            modifier = Modifier.testTag("nav_tab_control"),
                        )
                        NavigationBarItem(
                            selected = state.activeTab == VyomHubTab.SETTINGS,
                            onClick = { viewModel.selectTab(VyomHubTab.SETTINGS) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == VyomHubTab.SETTINGS) Icons.Rounded.Settings else Icons.Outlined.Settings,
                                    contentDescription = stringResource(R.string.vyom_hub_tab_settings),
                                )
                            },
                            label = { Text(stringResource(R.string.vyom_hub_tab_settings)) },
                            colors = itemColors,
                            modifier = Modifier.testTag("nav_tab_settings"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Auth / missing secret prompt banner
                AnimatedVisibility(visible = state.isUnauthorized || !state.hasSecret) {
                    val isUnauth = state.isUnauthorized
                    Surface(
                        color = if (isUnauth) DestructiveRed.copy(alpha = 0.16f) else palette.container.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .border(
                                1.dp,
                                if (isUnauth) DestructiveRed.copy(alpha = 0.6f) else palette.borderSoft,
                                RoundedCornerShape(10.dp),
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (isUnauth) DestructiveRed else palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (isUnauth) {
                                    state.authErrorMessage.ifBlank { stringResource(R.string.vyom_hub_unauthorized_banner) }
                                } else {
                                    stringResource(R.string.vyom_hub_missing_secret_banner)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextBody,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.activeTab != VyomHubTab.SETTINGS) {
                                TextButton(
                                    onClick = { viewModel.selectTab(VyomHubTab.SETTINGS) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.vyom_hub_open_settings),
                                        color = if (isUnauth) DestructiveRed else palette.accent,
                                    )
                                }
                            }
                        }
                    }
                }

                // Incoming PC command toast banner
                AnimatedVisibility(visible = state.toastBanner != null) {
                    state.toastBanner?.let { toast ->
                        Surface(
                            color = CardDark.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .border(
                                    1.dp,
                                    if (toast.isError) DestructiveRed else SuccessGreen.copy(alpha = 0.7f),
                                    RoundedCornerShape(10.dp),
                                ),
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
                                IconButton(onClick = { viewModel.dismissToast() }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = TextMuted)
                                }
                            }
                        }
                    }
                }

                when (state.activeTab) {
                    VyomHubTab.CHAT -> VyomChatTab(
                        state = state,
                        onSend = { viewModel.sendChatMessage(it) },
                        onDismissError = { viewModel.dismissChatError() },
                        modifier = Modifier.weight(1f),
                    )
                    VyomHubTab.MEMORIES -> VyomMemoriesTab(
                        state = state,
                        onRefresh = { viewModel.refreshMemories() },
                        onAddMemory = { k, c -> viewModel.addMemory(k, c) },
                        onDeleteMemory = { viewModel.deleteMemory(it) },
                        modifier = Modifier.weight(1f),
                    )
                    VyomHubTab.CONTROL -> VyomControlTab(
                        state = state,
                        onSendPcCommand = { a, p -> viewModel.runManualPcCommand(a, p) },
                        modifier = Modifier.weight(1f),
                    )
                    VyomHubTab.SETTINGS -> VyomSettingsTab(
                        state = state,
                        onSaveSettings = { s, u -> viewModel.saveSettings(s, u) },
                        onClearSecret = { viewModel.clearSecret() },
                        onTestConnection = { viewModel.testConnection() },
                        onSpeakRepliesChanged = { viewModel.setSpeakRepliesAloud(it) },
                        onVibrateChanged = { viewModel.setVibrateOnIncomingCommand(it) },
                        onOpenClassicOrb = onOpenClassicOrb,
                        onSyncQueueNow = { viewModel.syncPendingQueueNow() },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun VyomHubHeader(
    state: VyomHubUiState,
    onRefresh: () -> Unit,
    onOpenClassicOrb: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val pcOnline = state.deviceStatus.pcOnline
    val pcBadgeColor = if (pcOnline) SuccessGreen else DestructiveRed

    val (wsLabel, wsColor) = when (state.socketState) {
        VyomSocketState.CONNECTED -> stringResource(R.string.vyom_hub_ws_connected) to SuccessGreen
        VyomSocketState.CONNECTING -> stringResource(R.string.vyom_hub_ws_connecting) to palette.accent
        VyomSocketState.RECONNECTING -> stringResource(R.string.vyom_hub_ws_reconnecting) to palette.accent
        VyomSocketState.UNAUTHORIZED -> stringResource(R.string.vyom_hub_ws_auth_error) to DestructiveRed
        VyomSocketState.DISCONNECTED -> stringResource(R.string.vyom_hub_ws_offline) to TextDim
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardDark.copy(alpha = 0.85f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onOpenClassicOrb,
                    modifier = Modifier.testTag("header_classic_orb_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.vyom_hub_cd_open_orb),
                        tint = palette.accent,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "VYOM CLOUD HUB",
                        style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.0.sp),
                        color = palette.accent,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Live PC Online / Offline pill
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(pcBadgeColor.copy(alpha = 0.14f))
                                .border(1.dp, pcBadgeColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("pc_status_badge"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(pcBadgeColor),
                            )
                            Text(
                                text = if (pcOnline) stringResource(R.string.vyom_hub_pc_online) else stringResource(R.string.vyom_hub_pc_offline),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = pcBadgeColor,
                            )
                        }

                        // WebSocket status pill
                        Surface(
                            color = wsColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("ws_status_badge"),
                        ) {
                            Text(
                                text = wsLabel,
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                color = wsColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("hub_sync_btn"),
                ) {
                    if (state.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.vyom_hub_cd_refresh),
                            tint = TextBody,
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = BorderSubtle.copy(alpha = 0.6f))
    }
}

@Composable
private fun VyomChatTab(
    state: VyomHubUiState,
    onSend: (String) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    var draft by rememberSaveable { mutableStateOf("") }
    var isDictating by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }

    DisposableEffect(speechRecognizer) {
        onDispose { speechRecognizer?.destroy() }
    }

    val startVoiceDictation: () -> Unit = {
        val sr = speechRecognizer
        if (sr != null) {
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { isDictating = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { isDictating = false }
                override fun onError(error: Int) { isDictating = false }
                override fun onResults(results: Bundle?) {
                    isDictating = false
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (spoken.isNotBlank()) {
                        onSend(spoken)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (partial.isNotBlank()) draft = partial
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            sr.startListening(intent)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startVoiceDictation()
    }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .imePadding(),
    ) {
        if (state.chatError != null) {
            Surface(
                color = DestructiveRed.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.chatError,
                        color = DestructiveRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = DestructiveRed)
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.messages.isEmpty()) {
                item {
                    HudGlassCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Synced Mobile + PC Session",
                                style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                            Text(
                                text = "Messages from both Mobile VYOM and PC VYOM appear here in real time. Ask VYOM to remember facts, open apps or URLs on your PC, or control media.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                            )
                        }
                    }
                }
            } else {
                items(state.messages, key = { it.id }) { msg ->
                    if (msg.commandCard != null) {
                        CommandExecutionCard(msg.commandCard)
                    } else {
                        ChatMessageBubble(msg)
                    }
                }
            }

            if (state.activeAiToolBanner.isNotBlank()) {
                item {
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                        Text(
                            text = state.activeAiToolBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.accent,
                        )
                    }
                }
            }
        }

        // Composer bar
        Surface(
            color = CardDark.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                HorizontalDivider(thickness = 1.dp, color = BorderSubtle.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (speechRecognizer != null) {
                        IconButton(
                            onClick = {
                                if (isDictating) {
                                    speechRecognizer.stopListening()
                                    isDictating = false
                                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    startVoiceDictation()
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.testTag("chat_voice_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.vyom_hub_cd_voice),
                                tint = if (isDictating) DestructiveRed else palette.accent,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(stringResource(R.string.vyom_hub_chat_hint), maxLines = 1) },
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                val text = draft.trim()
                                if (text.isNotEmpty() && !state.isSendingMessage) {
                                    draft = ""
                                    onSend(text)
                                }
                            },
                        ),
                        colors = hudTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input_field"),
                    )

                    IconButton(
                        onClick = {
                            val text = draft.trim()
                            if (text.isNotEmpty() && !state.isSendingMessage) {
                                draft = ""
                                onSend(text)
                            }
                        },
                        enabled = draft.isNotBlank() && !state.isSendingMessage,
                        modifier = Modifier.testTag("chat_send_btn"),
                    ) {
                        if (state.isSendingMessage) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = palette.accent,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.vyom_hub_cd_send),
                                tint = if (draft.isNotBlank()) palette.accent else TextDim,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(msg: VyomMessage) {
    val palette = LocalOrbPalette.current
    val isUser = msg.role.equals("user", ignoreCase = true)
    val isPc = msg.device.equals("pc", ignoreCase = true)
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (isUser) palette.container.copy(alpha = 0.85f) else SecondaryDark,
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 14.dp,
            ),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .border(
                    1.dp,
                    if (isUser) palette.borderSoft else BorderSubtle,
                    RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (isUser) 14.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 14.dp,
                    ),
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (isPc) Icons.Rounded.Computer else Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = if (isPc) palette.accent else TextDim,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = buildString {
                            append(if (isUser) "YOU" else "VYOM")
                            append(" · ")
                            append(msg.device.uppercase())
                        },
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = if (isUser) palette.accent else TextMuted,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = timeFormat.format(Date(msg.timestamp)),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextDim,
                    )
                }
                FormattedReplyContent(
                    text = msg.content,
                    textColor = TextBody,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    testTagPrefix = "hub_msg_${msg.id}",
                )
            }
        }
    }
}
