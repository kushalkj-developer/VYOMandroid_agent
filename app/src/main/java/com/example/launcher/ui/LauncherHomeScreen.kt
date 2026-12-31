package com.example.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.admin.BiometricCommandGuard
import com.example.admin.ProtectedCommandAction
import com.example.launcher.HomeLayoutPreset
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherFolder
import com.example.launcher.LauncherGestureSlot
import com.example.launcher.LauncherRepository
import com.example.launcher.LauncherUiState
import com.example.launcher.LauncherViewModel
import com.example.launcher.security.VyomSecurityVault
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalettes
import com.example.launcher.theme.PseudoOsPlatformBridge
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.wallpaper.VyomOrbLiveBridge
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun LauncherHomeScreen(
    state: LauncherUiState,
    viewModel: LauncherViewModel,
    onOpenVoiceOrb: () -> Unit,
    onAskVyom: (String) -> Unit,
    onOpenLauncherSettings: () -> Unit,
    onOpenStudyGuard: () -> Unit,
    onOpenChatSpace: () -> Unit = {},
    appWidgetHost: AppWidgetHost? = null,
    appWidgetManager: AppWidgetManager? = null,
    onRequestAddWidget: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val palette = LocalOrbPalette.current
    val cfg = state.config

    var drawerVisible by remember { mutableStateOf(false) }
    var drawerAutoFocusSearch by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    var showFileVaultDialog by remember { mutableStateOf(false) }
    var showWidgetsSheet by remember { mutableStateOf(false) }
    var showWallpaperSheet by remember { mutableStateOf(false) }
    var showOrbitPicker by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showControlCentre by remember { mutableStateOf(false) }
    var showNotificationShade by remember { mutableStateOf(false) }
    var showLockAod by remember { mutableStateOf(false) }
    var showPowerSheet by remember { mutableStateOf(false) }
    var showBootSplash by remember { mutableStateOf(false) }
    var appLockError by remember { mutableStateOf<String?>(null) }
    var openFolder by remember { mutableStateOf<LauncherFolder?>(null) }
    var renameTarget by remember { mutableStateOf<LauncherAppEntry?>(null) }

    val pseudoConfig = cfg.pseudoOsConfig
    val pseudoPalette = remember(pseudoConfig) { PseudoOsPalettes.resolve(pseudoConfig) }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.applyPickedWallpaper(uri, context)
        }
    }

    // Signature Gravity Intent Snap & App Aura state
    var auraTargetApp by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var auraAnchorCenter by remember { mutableStateOf(Offset.Zero) }
    var orbCenter by remember { mutableStateOf(Offset.Zero) }

    // Quantum Portal radial launch state
    var portalOrigin by remember { mutableStateOf<Offset?>(null) }

    val vaultConfig by VyomSecurityVault.config.collectAsStateWithLifecycle()
    val gyroTilt by rememberLauncherGyroTilt(
        enabled = cfg.gyroDepthMultiplier > 0.05f && !drawerVisible,
        strength = cfg.gyroDepthMultiplier,
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var clockTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                    clockTick = System.currentTimeMillis()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        while (true) {
            clockTick = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    LaunchedEffect(state.allApps, state.folders) {
        val installed = state.allApps.map { it.packageName }.toSet()
        if (auraTargetApp != null && auraTargetApp?.packageName !in installed) {
            auraTargetApp = null
        }
        val currentFolder = openFolder
        if (currentFolder != null) {
            openFolder = state.folders.firstOrNull { it.id == currentFolder.id }
        }
    }

    val batteryInfo = remember(clockTick) { PseudoOsPlatformBridge.readBattery(context) }
    val batteryPct = batteryInfo.percent
    val isCharging = batteryInfo.isCharging
    val timeText = remember(clockTick) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(clockTick)) }
    val dateText = remember(clockTick) { SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(clockTick)) }
    val focusRemainingText = remember(state.focusRemainingSeconds) { formatRemaining(state.focusRemainingSeconds) }

    BackHandler(
        enabled = drawerVisible ||
            showVaultDialog ||
            showFileVaultDialog ||
            showWidgetsSheet ||
            showWallpaperSheet ||
            showOrbitPicker ||
            showThemePicker ||
            showControlCentre ||
            showNotificationShade ||
            showLockAod ||
            showPowerSheet ||
            showBootSplash ||
            auraTargetApp != null ||
            openFolder != null ||
            state.pendingAppUnlock != null,
    ) {
        when {
            showBootSplash -> showBootSplash = false
            showPowerSheet -> showPowerSheet = false
            showLockAod -> showLockAod = false
            showControlCentre -> showControlCentre = false
            showNotificationShade -> showNotificationShade = false
            showThemePicker -> showThemePicker = false
            state.pendingAppUnlock != null -> {
                appLockError = null
                viewModel.cancelPendingAppUnlock()
            }
            auraTargetApp != null -> auraTargetApp = null
            showOrbitPicker -> showOrbitPicker = false
            showWallpaperSheet -> showWallpaperSheet = false
            showWidgetsSheet -> showWidgetsSheet = false
            openFolder != null -> openFolder = null
            showFileVaultDialog -> {
                showFileVaultDialog = false
                viewModel.lockVault()
            }
            showVaultDialog -> {
                showVaultDialog = false
                viewModel.lockVault()
            }
            drawerVisible -> drawerVisible = false
        }
    }

    val runGesture: (LauncherGestureSlot) -> Unit = { slot ->
        viewModel.executeSystemGesture(
            context = context,
            action = cfg.actionFor(slot),
            onOpenDrawer = {
                drawerAutoFocusSearch = false
                drawerVisible = true
            },
            onOpenSearch = {
                drawerAutoFocusSearch = true
                drawerVisible = true
            },
            onOpenVoiceOrb = onOpenVoiceOrb,
            onOpenVault = { showVaultDialog = true },
            onOpenSettings = onOpenLauncherSettings,
            onOpenStudyGuard = onOpenStudyGuard,
            onOpenChatSpace = onOpenChatSpace,
        )
    }

    val portalEnabledState = rememberUpdatedState(cfg.portalAnimationsEnabled)
    val latestContext = rememberUpdatedState(context)
    val latestHostView = rememberUpdatedState(hostView)
    val latestOnOpenVoiceOrb = rememberUpdatedState(onOpenVoiceOrb)
    val latestOnOpenSettings = rememberUpdatedState(onOpenLauncherSettings)
    val latestOnOpenStudyGuard = rememberUpdatedState(onOpenStudyGuard)

    val launchWithPortal: (LauncherAppEntry, Rect, Offset) -> Unit = remember {
        { app, rect, center ->
            val portalsOn = portalEnabledState.value
            if (portalsOn && center != Offset.Zero) {
                portalOrigin = center
            }
            val useBounds = if (portalsOn && rect.width() > 0 && rect.height() > 0) rect else null
            viewModel.launchApp(
                entry = app,
                context = latestContext.value,
                sourceView = if (useBounds != null) latestHostView.value else null,
                sourceBounds = useBounds,
            )
        }
    }

    val callbacks = remember {
        LauncherHomeCallbacks(
            onLaunchWithBounds = launchWithPortal,
            onGravitySnap = { app, center ->
                auraTargetApp = app
                auraAnchorCenter = center
            },
            onOrbBoundsChanged = { center -> orbCenter = center },
            onOpenVoiceOrb = { latestOnOpenVoiceOrb.value() },
            onOpenDrawer = { autoSearch ->
                drawerAutoFocusSearch = autoSearch
                drawerVisible = true
            },
            onOpenFolder = { openFolder = it },
            onOpenStudyGuard = { latestOnOpenStudyGuard.value() },
            onOpenVault = { showVaultDialog = true },
            onOpenFileVault = { showFileVaultDialog = true },
            onOpenLauncherSettings = { latestOnOpenSettings.value() },
            onOpenWidgetsSheet = { showWidgetsSheet = true },
            onOpenOrbitPicker = { showOrbitPicker = true },
            onOrbitFullNotice = { viewModel.showStatus(latestContext.value.getString(R.string.launcher_orbit_full_error)) },
            onRemoveFromOrbit = viewModel::removeAppFromOrbit,
            onReorderOrbit = viewModel::reorderOrbitApp,
            onSelectConstellation = { viewModel.setActiveConstellation(it) },
            onToggleAutoConstellation = { viewModel.setAutoConstellationEnabled(!cfg.autoConstellationEnabled) },
            onReplyNotification = { key, reply -> viewModel.replyToNotification(latestContext.value, key, reply) },
        )
    }

    val dimAlpha = (cfg.wallpaperDimPercent.coerceIn(0, 90) / 100f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("vyom_launcher_home_root"),
    ) {
        // Wallpaper layer: custom Gallery photo or Default passive VYOM 3D Orb Wallpaper
        val customBmp = state.wallpaperBitmap
        if (customBmp != null) {
            Image(
                bitmap = customBmp.asImageBitmap(),
                contentDescription = "Launcher Wallpaper",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (cfg.wallpaperBlurDp > 0) Modifier.blur(cfg.wallpaperBlurDp.dp) else Modifier),
            )
        } else {
            DefaultOrbWallpaperBackdrop(
                tilt = gyroTilt,
                dimPercent = cfg.wallpaperDimPercent,
                focusGuardActive = state.focusGuardActive,
                unreadCount = state.badgeCounts.values.sum(),
            )
        }
        val overlayDim = if (customBmp != null) dimAlpha else (dimAlpha * 0.25f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            VoidBlack.copy(alpha = (overlayDim + 0.08f).coerceAtMost(0.95f)),
                            VoidBlack.copy(alpha = overlayDim),
                            VoidBlack.copy(alpha = (overlayDim + 0.14f).coerceAtMost(0.96f)),
                        ),
                    ),
                ),
        )

        var totalDragX by remember { mutableFloatStateOf(0f) }
        var totalDragY by remember { mutableFloatStateOf(0f) }
        var pinchScaleAccum by remember { mutableFloatStateOf(1f) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .navigationBarsPadding()
                .pointerInput(cfg.gestures, drawerVisible, auraTargetApp) {
                    if (!drawerVisible && auraTargetApp == null) {
                        detectTapGestures(
                            onDoubleTap = { runGesture(LauncherGestureSlot.DOUBLE_TAP) },
                            onLongPress = { showWallpaperSheet = true },
                        )
                    }
                }
                .pointerInput(drawerVisible, auraTargetApp) {
                    if (!drawerVisible && auraTargetApp == null) {
                        detectTransformGestures { _, _, zoom, _ ->
                            pinchScaleAccum *= zoom
                            if (pinchScaleAccum < 0.78f) {
                                pinchScaleAccum = 1f
                                showVaultDialog = true
                            } else if (zoom == 1f) {
                                pinchScaleAccum = 1f
                            }
                        }
                    }
                }
                .pointerInput(cfg.gestures, drawerVisible, auraTargetApp) {
                    if (!drawerVisible && auraTargetApp == null) {
                        detectDragGestures(
                            onDragStart = {
                                totalDragX = 0f
                                totalDragY = 0f
                            },
                            onDragEnd = {
                                val threshold = 95f
                                if (abs(totalDragY) > abs(totalDragX)) {
                                    if (totalDragY < -threshold) runGesture(LauncherGestureSlot.SWIPE_UP)
                                    else if (totalDragY > threshold) runGesture(LauncherGestureSlot.SWIPE_DOWN)
                                } else {
                                    if (totalDragX < -threshold) runGesture(LauncherGestureSlot.SWIPE_LEFT)
                                    else if (totalDragX > threshold) runGesture(LauncherGestureSlot.SWIPE_RIGHT)
                                }
                            },
                            onDrag = { _, dragAmount ->
                                totalDragX += dragAmount.x
                                totalDragY += dragAmount.y
                            },
                        )
                    }
                },
        ) {
            // Top subtle telemetry HUD bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = CardDark.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenStudyGuard),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = if (state.focusGuardActive) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (state.focusGuardActive) "FOCUS $focusRemainingText" else cfg.layoutPreset.shortBadge,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = palette.accent,
                            )
                        }
                    }

                    if (batteryPct >= 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(Icons.Rounded.BatteryStd, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp))
                            Text("$batteryPct%", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.CenterEnd,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        IconButton(
                            onClick = { showThemePicker = true },
                            modifier = Modifier.testTag("launcher_top_themes_btn"),
                        ) {
                            Icon(
                                Icons.Rounded.Palette,
                                contentDescription = "OS Themes",
                                tint = if (pseudoConfig.isPseudoOsActive) pseudoPalette.accent else TextMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(
                            onClick = { showWallpaperSheet = true },
                            modifier = Modifier.testTag("launcher_top_wallpaper_btn"),
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = "Launcher Wallpaper", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { showWidgetsSheet = true },
                            modifier = Modifier.testTag("launcher_top_widgets_btn"),
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = "Widget Horizon", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { showFileVaultDialog = true },
                            modifier = Modifier.testTag("launcher_top_file_vault_btn"),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Private File Vault", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { showVaultDialog = true },
                            modifier = Modifier.testTag("launcher_top_vault_btn"),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Hidden Vault", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                drawerAutoFocusSearch = true
                                drawerVisible = true
                            },
                            modifier = Modifier.testTag("launcher_top_search_btn"),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search apps", tint = TextBody, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = onOpenLauncherSettings,
                            modifier = Modifier.testTag("launcher_top_settings_btn"),
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Launcher Settings", tint = palette.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            if (state.isLoading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.accent)
                }
            } else if (pseudoConfig.isPseudoOsActive) {
                if (pseudoConfig.showDynamicIsland) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    ) {
                        PseudoOsDynamicIsland(
                            palette = pseudoPalette,
                            timeText = timeText,
                            unreadCount = state.badgeCounts.values.sum(),
                            onTapOrb = onOpenVoiceOrb,
                            onTapShade = { showNotificationShade = true },
                        )
                    }
                }
                PseudoOsHomeScreenHost(
                    palette = pseudoPalette,
                    pseudoConfig = pseudoConfig,
                    state = state,
                    timeText = timeText,
                    dateText = dateText,
                    batteryPct = batteryPct,
                    isCharging = isCharging,
                    appWidgetHost = appWidgetHost,
                    appWidgetManager = appWidgetManager,
                    onLaunchApp = { launchWithPortal(it, Rect(), Offset.Zero) },
                    onLongPressApp = { app ->
                        auraTargetApp = app
                        auraAnchorCenter = Offset.Zero
                    },
                    onOpenDrawer = { autoSearch ->
                        drawerAutoFocusSearch = autoSearch
                        drawerVisible = true
                    },
                    onOpenVoiceOrb = onOpenVoiceOrb,
                    onOpenThemePicker = { showThemePicker = true },
                    onOpenControlCentre = { showControlCentre = true },
                    onOpenNotificationShade = { showNotificationShade = true },
                    onOpenWidgetsSheet = { showWidgetsSheet = true },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                Crossfade(
                    targetState = cfg.layoutPreset,
                    animationSpec = tween(220),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "launcher_layout_switch",
                ) { preset ->
                    when (preset) {
                        HomeLayoutPreset.ORBITAL_GRAVITY -> OrbitalGravityDeckLayout(
                            timeText = timeText,
                            dateText = dateText,
                            batteryPct = batteryPct,
                            focusRemainingText = focusRemainingText,
                            tilt = gyroTilt,
                            state = state,
                            lockedPackages = vaultConfig.lockedPackages,
                            callbacks = callbacks,
                        )

                        HomeLayoutPreset.NEURAL_BLADE -> NeuralBladeHudLayout(
                            timeText = timeText,
                            dateText = dateText,
                            batteryPct = batteryPct,
                            focusRemainingText = focusRemainingText,
                            tilt = gyroTilt,
                            state = state,
                            lockedPackages = vaultConfig.lockedPackages,
                            callbacks = callbacks,
                        )

                        HomeLayoutPreset.CHRONO_HORIZON -> ChronoHorizonStreamLayout(
                            timeText = timeText,
                            dateText = dateText,
                            batteryPct = batteryPct,
                            focusRemainingText = focusRemainingText,
                            tilt = gyroTilt,
                            state = state,
                            lockedPackages = vaultConfig.lockedPackages,
                            callbacks = callbacks,
                        )

                        HomeLayoutPreset.ZENITH_MONOLITH -> ZenithMonolithLayout(
                            timeText = timeText,
                            dateText = dateText,
                            batteryPct = batteryPct,
                            focusRemainingText = focusRemainingText,
                            tilt = gyroTilt,
                            state = state,
                            lockedPackages = vaultConfig.lockedPackages,
                            callbacks = callbacks,
                        )

                        HomeLayoutPreset.TESSERACT_SPATIAL -> TesseractSpatialVaultLayout(
                            timeText = timeText,
                            dateText = dateText,
                            batteryPct = batteryPct,
                            focusRemainingText = focusRemainingText,
                            tilt = gyroTilt,
                            state = state,
                            lockedPackages = vaultConfig.lockedPackages,
                            appWidgetHost = appWidgetHost,
                            appWidgetManager = appWidgetManager,
                            onRequestAddWidget = onRequestAddWidget,
                            onRemoveWidget = { viewModel.removeWidgetId(it) },
                            callbacks = callbacks,
                        )

                        HomeLayoutPreset.CLASSIC_GRID -> ClassicGridLayout(
                            state = state,
                            callbacks = callbacks,
                        )
                    }
                }
            }

            if (!pseudoConfig.isPseudoOsActive && cfg.layoutPreset != HomeLayoutPreset.CLASSIC_GRID && cfg.layoutPreset != HomeLayoutPreset.ORBITAL_GRAVITY) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            drawerAutoFocusSearch = false
                            drawerVisible = true
                        }
                        .testTag("launcher_swipe_up_cue"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CardDark.copy(alpha = 0.55f))
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Open App Drawer", tint = TextMuted, modifier = Modifier.size(16.dp))
                        Text("Apps · Hold any app for Aura", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }
        }

        // Radial Quantum Portal launch overlay
        QuantumPortalLaunchOverlay(
            portalOrigin = portalOrigin,
            enabled = cfg.portalAnimationsEnabled,
            onFinished = { portalOrigin = null },
        )

        // Signature Gravity Intent Snap & App Aura Overlay
        val activeAuraApp = auraTargetApp
        GravityIntentAuraOverlay(
            targetApp = activeAuraApp,
            anchorCenter = auraAnchorCenter,
            orbCenter = orbCenter,
            iconPackPackage = cfg.selectedIconPackPackage,
            alerts = if (activeAuraApp != null) state.alertsForApp(activeAuraApp) else emptyList(),
            unreadCount = if (activeAuraApp != null) (state.badgeCounts[activeAuraApp.packageName] ?: 0) else 0,
            isAppLocked = activeAuraApp != null && activeAuraApp.packageName in vaultConfig.lockedPackages,
            shieldedByFocus = activeAuraApp != null && state.focusGuardActive && cfg.focusShieldEnabled && activeAuraApp.isDistracting,
            onOpen = { app -> launchWithPortal(app, Rect(), auraAnchorCenter) },
            onToggleAppLock = { pkg -> viewModel.toggleAppLock(pkg) },
            onTogglePin = viewModel::togglePinned,
            onToggleDock = viewModel::toggleDock,
            onHideInVault = { pkg -> viewModel.setHidden(pkg, true) },
            onCustomize = { renameTarget = it },
            onAppInfo = { app -> LauncherRepository.openAppInfo(context, app.packageName) },
            onUninstall = { app -> LauncherRepository.requestUninstall(context, app.packageName) },
            onDismiss = { auraTargetApp = null },
        )

        // App Drawer Overlay (VYOM original or authentic OS drawer)
        if (pseudoConfig.isPseudoOsActive) {
            PseudoOsAppDrawerOverlay(
                visible = drawerVisible,
                autoFocusSearch = drawerAutoFocusSearch,
                palette = pseudoPalette,
                pseudoConfig = pseudoConfig,
                state = state,
                onLaunchApp = { launchWithPortal(it, Rect(), Offset.Zero) },
                onLongPressApp = { app ->
                    auraTargetApp = app
                    auraAnchorCenter = Offset.Zero
                },
                onOpenVoiceOrb = onOpenVoiceOrb,
                onOpenVault = { showVaultDialog = true },
                onDismiss = { drawerVisible = false },
            )
        } else {
            LauncherAppDrawerSheet(
                visible = drawerVisible,
                autoFocusSearch = drawerAutoFocusSearch,
                state = state,
                onLaunchApp = { launchWithPortal(it, Rect(), Offset.Zero) },
                onTogglePin = viewModel::togglePinned,
                onToggleOrbit = { pkg -> viewModel.toggleOrbitApp(pkg) },
                orbitPackages = state.orbitPackages,
                onToggleDock = viewModel::toggleDock,
                onHideInVault = { viewModel.setHidden(it, true) },
                onToggleAppLock = { pkg -> viewModel.toggleAppLock(pkg) },
                lockedPackages = vaultConfig.lockedPackages,
                onAddToFolder = viewModel::createOrAddToFolder,
                onRenameCategory = { pkg, name, cat ->
                    viewModel.renameApp(pkg, name)
                    viewModel.setAppCategory(pkg, cat)
                },
                onAskVyom = onAskVyom,
                onOpenVoiceOrb = onOpenVoiceOrb,
                onOpenVault = { showVaultDialog = true },
                onOpenFileVault = { showFileVaultDialog = true },
                onDismiss = { drawerVisible = false },
            )
        }

        // Optional Pseudo-OS Edge Panel
        if (pseudoConfig.isPseudoOsActive && pseudoConfig.showEdgePanel) {
            PseudoOsEdgePanelHost(
                palette = pseudoPalette,
                apps = state.pinnedApps.ifEmpty { state.visibleApps },
                iconPackPackage = pseudoConfig.iconPackPackage.ifBlank { cfg.selectedIconPackPackage },
                monochrome = pseudoConfig.monochromeIconsEnabled || pseudoPalette.defaultMonochromeIcons,
                onLaunchApp = { launchWithPortal(it, Rect(), Offset.Zero) },
                onOpenVoiceOrb = onOpenVoiceOrb,
            )
        }

        // Pseudo-OS Overlays (Control Centre, Notification Shade, Lock/AOD, Power Sheet, Theme Picker, Boot Splash)
        PseudoOsControlCentreOverlay(
            visible = showControlCentre,
            palette = pseudoPalette,
            pseudoConfig = pseudoConfig,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            onStatusMessage = viewModel::showStatus,
            onOpenShade = {
                showControlCentre = false
                showNotificationShade = true
            },
            onOpenPowerSheet = {
                showControlCentre = false
                showPowerSheet = true
            },
            onDismiss = { showControlCentre = false },
        )

        PseudoOsNotificationShadeOverlay(
            visible = showNotificationShade,
            palette = pseudoPalette,
            pseudoConfig = pseudoConfig,
            notifications = state.recentNotifications,
            notificationAccessEnabled = state.notificationAccessEnabled,
            timeText = timeText,
            dateText = dateText,
            onReply = { key, text -> viewModel.replyToNotification(context, key, text) },
            onOpenControlCentre = {
                showNotificationShade = false
                showControlCentre = true
            },
            onDismiss = { showNotificationShade = false },
        )

        PseudoOsLockAndAodOverlay(
            visible = showLockAod,
            palette = pseudoPalette,
            pseudoConfig = pseudoConfig,
            timeText = timeText,
            dateText = dateText,
            batteryPct = batteryPct,
            isCharging = isCharging,
            unreadCount = state.badgeCounts.values.sum(),
            onUnlock = { showLockAod = false },
        )

        PseudoOsPowerSheetOverlay(
            visible = showPowerSheet,
            palette = pseudoPalette,
            pseudoConfig = pseudoConfig,
            onStatusMessage = viewModel::showStatus,
            onDismiss = { showPowerSheet = false },
        )

        PseudoOsThemePickerOverlay(
            visible = showThemePicker,
            config = pseudoConfig,
            iconPacks = state.iconPacks,
            onSelectOs = { osId ->
                viewModel.selectPseudoOs(osId)
                if (pseudoConfig.enableBootSplash && osId != PseudoOsId.VYOM_DEFAULT) {
                    showThemePicker = false
                    showBootSplash = true
                }
            },
            onSelectVariant = viewModel::selectPseudoOsVariant,
            onUpdateConfig = viewModel::updatePseudoOsConfig,
            onSelectIconPack = viewModel::setPseudoOsIconPack,
            onScanIconPacks = { viewModel.refreshApps() },
            onPreviewControlCentre = {
                showThemePicker = false
                showControlCentre = true
            },
            onPreviewShade = {
                showThemePicker = false
                showNotificationShade = true
            },
            onPreviewLockAod = {
                showThemePicker = false
                showLockAod = true
            },
            onPreviewPowerSheet = {
                showThemePicker = false
                showPowerSheet = true
            },
            onPreviewBootSplash = {
                showThemePicker = false
                showBootSplash = true
            },
            onDismiss = { showThemePicker = false },
        )

        PseudoOsBootSplashOverlay(
            visible = showBootSplash,
            palette = pseudoPalette,
            onFinished = { showBootSplash = false },
        )

        // Status Toast / Snackbar
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            LaunchedEffect(msg) {
                delay(2800L)
                viewModel.clearStatus()
            }
            Snackbar(
                containerColor = CardDark,
                contentColor = Color.White,
                action = {
                    TextButton(onClick = viewModel::clearStatus) {
                        Text("OK", color = palette.accent)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
                    .navigationBarsPadding(),
            ) {
                Text(msg)
            }
        }
    }

    WidgetHorizonSheet(
        visible = showWidgetsSheet,
        widgetIds = state.widgetIds,
        appWidgetHost = appWidgetHost,
        appWidgetManager = appWidgetManager,
        onRequestAddWidget = onRequestAddWidget,
        onRemoveWidget = { viewModel.removeWidgetId(it) },
        onDismiss = { showWidgetsSheet = false },
    )

    LauncherWallpaperSheet(
        visible = showWallpaperSheet,
        config = cfg,
        onPickFromGallery = {
            wallpaperPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        },
        onUseDefaultOrb = { viewModel.resetToDefaultOrbWallpaper(context) },
        onDimChange = { dim -> viewModel.updateConfig { it.copy(wallpaperDimPercent = dim) } },
        onBlurChange = { blur -> viewModel.updateConfig { it.copy(wallpaperBlurDp = blur) } },
        onApplySystemLiveWallpaper = {
            runCatching { context.startActivity(VyomOrbLiveBridge.buildApplyIntent(context)) }
        },
        onDismiss = { showWallpaperSheet = false },
    )

    val activeFolder = openFolder
    if (activeFolder != null) {
        FolderExpansionDialog(
            folder = activeFolder,
            allApps = state.allApps,
            iconPackPackage = cfg.selectedIconPackPackage,
            badgeCounts = state.badgeCounts,
            showNotificationDots = cfg.showNotificationDots,
            showUnreadCounts = cfg.showUnreadCounts,
            onLaunch = { launchWithPortal(it, Rect(), Offset.Zero) },
            onRemoveApp = { viewModel.removeFromFolder(activeFolder.id, it) },
            onRenameFolder = { viewModel.renameFolder(activeFolder.id, it) },
            onDismiss = { openFolder = null },
        )
    }

    if (showOrbitPicker) {
        OrbitAppPickerDialog(
            orbitApps = state.orbitApps,
            allApps = state.visibleApps,
            onAddOrToggle = viewModel::toggleOrbitApp,
            onMoveStep = viewModel::moveOrbitAppByStep,
            onDismiss = { showOrbitPicker = false },
        )
    }

    val activeRename = renameTarget
    if (activeRename != null) {
        RenameCategoryDialog(
            entry = activeRename,
            onSave = { name, cat ->
                viewModel.renameApp(activeRename.packageName, name)
                viewModel.setAppCategory(activeRename.packageName, cat)
            },
            onDismiss = { renameTarget = null },
        )
    }

    val isVaultOpen = state.vaultUnlocked || !vaultConfig.hideLockEnabled

    if (showVaultDialog) {
        HiddenVaultDialog(
            hiddenApps = state.hiddenApps,
            vaultUnlocked = isVaultOpen,
            iconPackPackage = cfg.selectedIconPackPackage,
            hasCustomPin = vaultConfig.hasCustomPin,
            allowBiometric = vaultConfig.biometricAllowed,
            onUnlockWithPin = { pin -> viewModel.unlockVaultWithPin(pin) },
            onUnlock = { viewModel.unlockVault(context) },
            onLaunch = { viewModel.launchApp(it, context) },
            onUnhide = { viewModel.setHidden(it, false) },
            onDismiss = {
                showVaultDialog = false
                viewModel.lockVault()
            },
        )
    }

    if (showFileVaultDialog) {
        PrivateFileVaultDialog(
            vaultUnlocked = isVaultOpen,
            hasCustomPin = vaultConfig.hasCustomPin,
            allowBiometric = vaultConfig.biometricAllowed,
            onUnlockWithPin = { pin -> viewModel.unlockVaultWithPin(pin) },
            onUnlockWithBiometric = { viewModel.unlockVault(context) },
            onDismiss = {
                showFileVaultDialog = false
                viewModel.lockVault()
            },
        )
    }

    val pendingLocked = state.pendingAppUnlock
    if (pendingLocked != null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack.copy(alpha = 0.88f)),
        ) {
            SecurityLockGateContent(
                title = "Unlock ${pendingLocked.displayLabel}",
                subtitle = "Protected by VYOM App Lock",
                hasCustomPin = vaultConfig.hasCustomPin,
                allowBiometric = vaultConfig.biometricAllowed,
                errorMessage = appLockError,
                onPinSubmit = { pin ->
                    if (VyomSecurityVault.verifyPin(pin, vaultConfig)) {
                        appLockError = null
                        viewModel.completePendingAppUnlock(context)
                    } else {
                        appLockError = "Incorrect PIN. Try again."
                    }
                },
                onBiometricClick = {
                    val guardCfg = BiometricCommandGuard.loadConfig(context).copy(masterEnabled = true)
                    BiometricCommandGuard.authenticate(
                        context = context,
                        action = ProtectedCommandAction.DEVICE_ADMIN_LOCKDOWN,
                        config = guardCfg,
                        reasonTitle = "Unlock ${pendingLocked.displayLabel}",
                        subtitle = "Verify identity to launch app",
                        onAuthorized = {
                            appLockError = null
                            viewModel.completePendingAppUnlock(context)
                        },
                        onDenied = { reason -> appLockError = reason },
                    )
                },
                onCancel = {
                    appLockError = null
                    viewModel.cancelPendingAppUnlock()
                },
            )
        }
    }
}

private fun readBatteryPercent(context: Context): Int {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return -1
    return (level * 100) / scale
}

private fun formatRemaining(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val m = s / 60
    val rem = s % 60
    return String.format(Locale.US, "%d:%02d", m, rem)
}
