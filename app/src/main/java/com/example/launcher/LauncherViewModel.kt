package com.example.launcher

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.View
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.admin.BiometricCommandGuard
import com.example.admin.JarvisDeviceAdminManager
import com.example.admin.ProtectedCommandAction
import com.example.accessibility.ZioGestureAccessibilityService
import com.example.launcher.security.VyomSecurityVault
import com.example.system.CapturedNotification
import com.example.system.FocusGuardEngine
import com.example.system.NotificationFeedStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class LauncherUiState(
    val isLoading: Boolean = true,
    val isDefaultHome: Boolean = false,
    val notificationAccessEnabled: Boolean = false,
    val config: LauncherConfig = LauncherConfig(),
    val allApps: List<LauncherAppEntry> = emptyList(),
    val pinnedPackages: List<String> = emptyList(),
    val orbitPackages: List<String> = emptyList(),
    val dockPackages: List<String> = emptyList(),
    val hiddenPackages: Set<String> = emptySet(),
    val customLabels: Map<String, String> = emptyMap(),
    val customCategories: Map<String, AppCategory> = emptyMap(),
    val folders: List<LauncherFolder> = emptyList(),
    val usageStats: Map<String, AppUsageStat> = emptyMap(),
    val badgeCounts: Map<String, Int> = emptyMap(),
    val recentNotifications: List<CapturedNotification> = emptyList(),
    val iconPacks: List<LauncherIconPackInfo> = emptyList(),
    val widgetIds: List<Int> = emptyList(),
    val focusGuardActive: Boolean = false,
    val focusRemainingSeconds: Int = 0,
    val focusSessionLabel: String = "",
    val vaultUnlocked: Boolean = false,
    val pendingAppUnlock: LauncherAppEntry? = null,
    val statusMessage: String? = null,
    val wallpaperBitmap: Bitmap? = null,
    val privacyMode: com.example.launcher.security.PrivacyMode = com.example.launcher.security.PrivacyMode.NORMAL,
    val decoyAllowedPackages: Set<String> = emptySet(),
    val disguises: Map<String, com.example.launcher.security.AppDisguise> = emptyMap(),
) {
    val visibleApps: List<LauncherAppEntry>
        get() {
            val nonHidden = allApps.filterNot { it.isHidden }
            if (privacyMode == com.example.launcher.security.PrivacyMode.DECOY) {
                return if (decoyAllowedPackages.isEmpty()) {
                    nonHidden.take(12)
                } else {
                    nonHidden.filter { it.packageName in decoyAllowedPackages }
                }
            }
            return nonHidden.map { app ->
                val alias = disguises[app.packageName]?.customLabel?.takeIf { it.isNotBlank() }
                if (alias != null) app.copy(customLabel = alias) else app
            }
        }

    val hiddenApps: List<LauncherAppEntry>
        get() = if (privacyMode == com.example.launcher.security.PrivacyMode.DECOY) {
            emptyList()
        } else {
            allApps.filter { it.isHidden }
        }

    val dockApps: List<LauncherAppEntry>
        get() {
            val byPkg = visibleApps.associateBy { it.packageName }
            return dockPackages.mapNotNull { byPkg[it] }.take(config.dockCapacity)
        }

    val pinnedApps: List<LauncherAppEntry>
        get() {
            val byPkg = visibleApps.associateBy { it.packageName }
            return pinnedPackages.mapNotNull { byPkg[it] }
        }

    val effectiveConstellation: LauncherConstellation
        get() = if (config.autoConstellationEnabled) {
            inferCurrentConstellation()
        } else {
            config.activeConstellation
        }

    fun inferCurrentConstellation(calendar: java.util.Calendar = java.util.Calendar.getInstance()): LauncherConstellation {
        if (focusGuardActive) return LauncherConstellation.WORK_STUDY
        val hour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 22..23, in 0..6 -> LauncherConstellation.NIGHT_REST
            in 7..9, in 17..19 -> LauncherConstellation.COMMUTE
            in 10..16 -> LauncherConstellation.WORK_STUDY
            in 20..21 -> LauncherConstellation.MUSIC_MEDIA
            else -> LauncherConstellation.ALL_APPS
        }
    }

    val orbitApps: List<LauncherAppEntry>
        get() {
            val byPkg = visibleApps.associateBy { it.packageName }
            val baseOrbit = orbitPackages.mapNotNull { byPkg[it] }.take(MAX_ORBIT_APPS)
            val constellation = effectiveConstellation
            if (constellation == LauncherConstellation.ALL_APPS) return baseOrbit

            val matched = visibleApps.filter { app ->
                val pkg = app.packageName.lowercase(java.util.Locale.US)
                val label = app.displayLabel.lowercase(java.util.Locale.US)
                when (constellation) {
                    LauncherConstellation.WORK_STUDY ->
                        app.category == AppCategory.STUDY_WORK || app.category == AppCategory.TOOLS ||
                            pkg.contains("doc") || pkg.contains("sheet") || pkg.contains("slide") ||
                            pkg.contains("slack") || pkg.contains("teams") || pkg.contains("keep") ||
                            pkg.contains("notion") || pkg.contains("calc") || pkg.contains("task") ||
                            pkg.contains("calendar") || pkg.contains("mail") || pkg.contains("drive") ||
                            pkg.contains("code") || label.contains("notes") || label.contains("study")
                    LauncherConstellation.MUSIC_MEDIA ->
                        app.category == AppCategory.MEDIA ||
                            pkg.contains("spotify") || pkg.contains("youtube") || pkg.contains("music") ||
                            pkg.contains("netflix") || pkg.contains("sound") || pkg.contains("camera") ||
                            pkg.contains("gallery") || pkg.contains("photo") || pkg.contains("prime") ||
                            pkg.contains("media") || pkg.contains("vlc") || pkg.contains("audio")
                    LauncherConstellation.COMMUTE ->
                        app.category == AppCategory.TOOLS || app.category == AppCategory.SOCIAL ||
                            pkg.contains("map") || pkg.contains("uber") || pkg.contains("ola") ||
                            pkg.contains("transit") || pkg.contains("waze") || pkg.contains("phone") ||
                            pkg.contains("dialer") || pkg.contains("whatsapp") || pkg.contains("message") ||
                            pkg.contains("sms") || pkg.contains("metro") || label.contains("maps")
                    LauncherConstellation.NIGHT_REST ->
                        pkg.contains("clock") || pkg.contains("alarm") || pkg.contains("health") ||
                            pkg.contains("sleep") || pkg.contains("fit") || pkg.contains("calm") ||
                            pkg.contains("book") || pkg.contains("read") || pkg.contains("kindle") ||
                            label.contains("clock") || label.contains("alarm")
                    LauncherConstellation.ALL_APPS -> true
                }
            }
            if (matched.isEmpty()) return baseOrbit
            val matchSet = matched.map { it.packageName }.toSet()
            val prioritizedFromBase = baseOrbit.filter { it.packageName in matchSet }
            val extraMatched = matched.filterNot { it.packageName in prioritizedFromBase.map { b -> b.packageName }.toSet() }
            return (prioritizedFromBase + extraMatched).take(MAX_ORBIT_APPS)
        }

    val suggestedApps: List<LauncherAppEntry>
        get() = if (!config.showAiSuggestions) {
            emptyList()
        } else {
            LauncherSuggestionScorer.rankApps(
                apps = allApps,
                stats = usageStats,
                currentBucket = UsageBucket.current(),
                nowMillis = System.currentTimeMillis(),
                limit = 5,
                focusActive = focusGuardActive,
                focusShieldEnabled = config.focusShieldEnabled,
            )
        }

    fun alertsForApp(entry: LauncherAppEntry, limit: Int = 3): List<CapturedNotification> {
        val rawLabel = entry.label.trim()
        val dispLabel = entry.displayLabel.trim()
        val pkgLeaf = entry.packageName.substringAfterLast('.')
        return recentNotifications.filter { notif ->
            val target = notif.appLabel.trim()
            target.equals(rawLabel, ignoreCase = true) ||
                target.equals(dispLabel, ignoreCase = true) ||
                (pkgLeaf.length >= 3 && target.contains(pkgLeaf, ignoreCase = true))
        }.take(limit)
    }
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private var refreshAppsJob: Job? = null
    private var lastAppsScanElapsedMs: Long = 0L
    private var lastObservedDistracting: Set<String>? = null

    init {
        VyomSecurityVault.ensureLoaded(getApplication())
        loadInitialState()
        observeSystemStreams()
    }

    private fun persistAsync(block: (Context) -> Unit) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { block(ctx) }
        }
    }

    private fun loadInitialState() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val config = LauncherRepository.loadConfig(ctx)
                val pinned = LauncherRepository.loadPinnedPackages(ctx)
                val savedOrbit = LauncherRepository.loadOrbitPackages(ctx)
                val dock = LauncherRepository.loadDockPackages(ctx)
                val vyomDockSeeded = LauncherRepository.isVyomDockSeeded(ctx)
                val hidden = LauncherRepository.loadHiddenPackages(ctx)
                val labels = LauncherRepository.loadCustomLabels(ctx)
                val categories = LauncherRepository.loadCustomCategories(ctx)
                val folders = LauncherRepository.loadFolders(ctx)
                val stats = LauncherRepository.loadUsageStats(ctx)
                val widgetIds = LauncherRepository.loadWidgetIds(ctx)
                val iconPacks = LauncherRepository.discoverIconPacks(ctx)
                val wallpaper = LauncherRepository.decodeWallpaperBitmap(ctx, config.customWallpaperUri)
                val distracting = FocusGuardEngine.state.value.selectedPackages
                val apps = LauncherRepository.loadInstalledApps(
                    context = ctx,
                    pinnedPackages = pinned.toSet(),
                    dockPackages = dock.toSet(),
                    hiddenPackages = hidden,
                    customLabels = labels,
                    customCategories = categories,
                    distractingPackages = distracting,
                )

                val selfPkg = ctx.packageName
                val nonHiddenNonSelf = apps.filterNot { it.isHidden || it.packageName == selfPkg }
                val effectiveDock = if (dock.isEmpty() && apps.isNotEmpty()) {
                    val others = nonHiddenNonSelf.take((config.dockCapacity - 1).coerceAtLeast(0)).map { it.packageName }
                    (listOf(selfPkg) + others).distinct().take(config.dockCapacity).also {
                        LauncherRepository.saveDockPackages(ctx, it)
                        LauncherRepository.markVyomDockSeeded(ctx)
                    }
                } else if (!vyomDockSeeded && selfPkg !in dock && apps.any { it.packageName == selfPkg }) {
                    val merged = (listOf(selfPkg) + dock).distinct().take(config.dockCapacity)
                    LauncherRepository.saveDockPackages(ctx, merged)
                    LauncherRepository.markVyomDockSeeded(ctx)
                    merged
                } else {
                    if (!vyomDockSeeded) LauncherRepository.markVyomDockSeeded(ctx)
                    dock
                }
                val effectivePinned = if (pinned.isEmpty() && nonHiddenNonSelf.isNotEmpty()) {
                    nonHiddenNonSelf.take(8).map { it.packageName }.also {
                        LauncherRepository.savePinnedPackages(ctx, it)
                    }
                } else {
                    pinned
                }
                val effectiveOrbit = if (savedOrbit.isEmpty() && apps.isNotEmpty()) {
                    val seedPool = effectivePinned.filterNot { it == selfPkg || it in hidden }
                        .ifEmpty { nonHiddenNonSelf.take(8).map { it.packageName } }
                    seedPool.distinct().take(8).also {
                        LauncherRepository.saveOrbitPackages(ctx, it)
                    }
                } else {
                    savedOrbit.take(MAX_ORBIT_APPS)
                }
                val hydratedApps = apps.map { entry ->
                    entry.copy(
                        isPinned = entry.packageName in effectivePinned,
                        isDock = entry.packageName in effectiveDock,
                    )
                }
                val isHome = LauncherRepository.isDefaultHome(ctx)
                val listenerOn = NotificationFeedStore.isListenerEnabled(ctx)
                listOf(
                    isHome,
                    listenerOn,
                    config,
                    hydratedApps,
                    effectivePinned,
                    effectiveOrbit,
                    effectiveDock,
                    hidden,
                    labels,
                    categories,
                    folders,
                    stats,
                    widgetIds,
                    iconPacks,
                    wallpaper,
                )
            }

            lastAppsScanElapsedMs = SystemClock.elapsedRealtime()
            lastObservedDistracting = FocusGuardEngine.state.value.selectedPackages

            @Suppress("UNCHECKED_CAST")
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isDefaultHome = loaded[0] as Boolean,
                    notificationAccessEnabled = loaded[1] as Boolean,
                    config = loaded[2] as LauncherConfig,
                    allApps = loaded[3] as List<LauncherAppEntry>,
                    pinnedPackages = loaded[4] as List<String>,
                    orbitPackages = loaded[5] as List<String>,
                    dockPackages = loaded[6] as List<String>,
                    hiddenPackages = loaded[7] as Set<String>,
                    customLabels = loaded[8] as Map<String, String>,
                    customCategories = loaded[9] as Map<String, AppCategory>,
                    folders = loaded[10] as List<LauncherFolder>,
                    usageStats = loaded[11] as Map<String, AppUsageStat>,
                    widgetIds = loaded[12] as List<Int>,
                    iconPacks = loaded[13] as List<LauncherIconPackInfo>,
                    wallpaperBitmap = loaded[14] as Bitmap?,
                )
            }
        }
    }

    private fun observeSystemStreams() {
        viewModelScope.launch {
            combine(
                NotificationFeedStore.packageCounts,
                NotificationFeedStore.items,
                FocusGuardEngine.state,
            ) { counts, items, focus ->
                Triple(counts, items, focus)
            }.collect { (counts, items, focus) ->
                val distracting = focus.selectedPackages
                val distractingChanged = distracting != lastObservedDistracting
                if (distractingChanged) {
                    lastObservedDistracting = distracting
                }
                _uiState.update { st ->
                    st.copy(
                        badgeCounts = counts,
                        recentNotifications = items,
                        focusGuardActive = focus.active && !focus.isOnTemporaryBreak,
                        focusRemainingSeconds = focus.remainingSeconds,
                        focusSessionLabel = focus.sessionLabel,
                        allApps = if (distractingChanged) {
                            st.allApps.map { it.copy(isDistracting = it.packageName in distracting) }
                        } else {
                            st.allApps
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            com.example.launcher.security.VyomPrivacyEngine.ensureLoaded(getApplication())
            combine(
                com.example.launcher.security.VyomPrivacyEngine.activeMode,
                com.example.launcher.security.VyomPrivacyEngine.config,
            ) { mode, pCfg -> mode to pCfg }.collect { (mode, pCfg) ->
                _uiState.update { st ->
                    st.copy(
                        privacyMode = mode,
                        decoyAllowedPackages = pCfg.decoyAllowedPackages,
                        disguises = pCfg.disguises,
                    )
                }
            }
        }
    }

    fun refreshStatus() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val (isHome, listenerOn) = withContext(Dispatchers.IO) {
                LauncherRepository.isDefaultHome(ctx) to NotificationFeedStore.isListenerEnabled(ctx)
            }
            _uiState.update {
                it.copy(
                    isDefaultHome = isHome,
                    notificationAccessEnabled = listenerOn,
                )
            }
        }
    }

    fun refreshAppsOnResume(minIntervalMs: Long = 15_000L) {
        val elapsed = SystemClock.elapsedRealtime() - lastAppsScanElapsedMs
        if (_uiState.value.allApps.isEmpty() || elapsed >= minIntervalMs) {
            refreshApps(removedPackage = null, debounceMs = 120L)
        }
    }

    fun refreshApps(removedPackage: String? = null, debounceMs: Long = 0L) {
        val ctx = getApplication<Application>()
        if (!removedPackage.isNullOrBlank()) {
            LauncherRepository.evictPackageIcon(removedPackage)
            var savePinned: List<String>? = null
            var saveOrbit: List<String>? = null
            var saveDock: List<String>? = null
            var saveHidden: Set<String>? = null
            var saveFolders: List<LauncherFolder>? = null

            _uiState.update { cur ->
                val prunedPinned = cur.pinnedPackages.filterNot { it == removedPackage }
                val prunedOrbit = cur.orbitPackages.filterNot { it == removedPackage }
                val prunedDock = cur.dockPackages.filterNot { it == removedPackage }
                val prunedHidden = cur.hiddenPackages - removedPackage
                val prunedFolders = cur.folders.mapNotNull { f ->
                    val remaining = f.packageNames.filterNot { it == removedPackage }
                    if (remaining.isEmpty()) null else f.copy(packageNames = remaining)
                }
                if (prunedPinned != cur.pinnedPackages) savePinned = prunedPinned
                if (prunedOrbit != cur.orbitPackages) saveOrbit = prunedOrbit
                if (prunedDock != cur.dockPackages) saveDock = prunedDock
                if (prunedHidden != cur.hiddenPackages) saveHidden = prunedHidden
                if (prunedFolders != cur.folders) saveFolders = prunedFolders
                cur.copy(
                    allApps = cur.allApps.filterNot { it.packageName == removedPackage },
                    pinnedPackages = prunedPinned,
                    orbitPackages = prunedOrbit,
                    dockPackages = prunedDock,
                    hiddenPackages = prunedHidden,
                    folders = prunedFolders,
                )
            }
            if (savePinned != null || saveOrbit != null || saveDock != null || saveHidden != null || saveFolders != null) {
                persistAsync { appCtx ->
                    savePinned?.let { LauncherRepository.savePinnedPackages(appCtx, it) }
                    saveOrbit?.let { LauncherRepository.saveOrbitPackages(appCtx, it) }
                    saveDock?.let { LauncherRepository.saveDockPackages(appCtx, it) }
                    saveHidden?.let { LauncherRepository.saveHiddenPackages(appCtx, it) }
                    saveFolders?.let { LauncherRepository.saveFolders(appCtx, it) }
                }
            }
        }

        refreshAppsJob?.cancel()
        refreshAppsJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            val snapshot = _uiState.value
            val distractingSnapshot = FocusGuardEngine.state.value.selectedPackages
            val (iconPacks, apps, isHome, listenerOn) = withContext(Dispatchers.IO) {
                val packs = LauncherRepository.discoverIconPacks(ctx)
                val loadedApps = LauncherRepository.loadInstalledApps(
                    context = ctx,
                    pinnedPackages = snapshot.pinnedPackages.toSet(),
                    dockPackages = snapshot.dockPackages.toSet(),
                    hiddenPackages = snapshot.hiddenPackages,
                    customLabels = snapshot.customLabels,
                    customCategories = snapshot.customCategories,
                    distractingPackages = distractingSnapshot,
                )
                val home = LauncherRepository.isDefaultHome(ctx)
                val listener = NotificationFeedStore.isListenerEnabled(ctx)
                RefreshScanBundle(packs, loadedApps, home, listener)
            }
            lastAppsScanElapsedMs = SystemClock.elapsedRealtime()
            lastObservedDistracting = distractingSnapshot

            var savePinned: List<String>? = null
            var saveOrbit: List<String>? = null
            var saveDock: List<String>? = null
            var saveHidden: Set<String>? = null
            var saveFolders: List<LauncherFolder>? = null

            _uiState.update { cur ->
                if (apps.isEmpty()) {
                    return@update cur.copy(
                        isLoading = false,
                        allApps = apps,
                        iconPacks = iconPacks,
                        isDefaultHome = isHome,
                        notificationAccessEnabled = listenerOn,
                    )
                }
                val installedSet = apps.mapTo(HashSet(apps.size)) { it.packageName }
                val prunedPinned = cur.pinnedPackages.filter { it in installedSet }
                val prunedOrbit = cur.orbitPackages.filter { it in installedSet }.take(MAX_ORBIT_APPS)
                val prunedDock = cur.dockPackages.filter { it in installedSet }
                val prunedHidden = cur.hiddenPackages.filterTo(LinkedHashSet()) { it in installedSet }
                val prunedFolders = cur.folders.mapNotNull { f ->
                    val remaining = f.packageNames.filter { it in installedSet }
                    if (remaining.isEmpty()) null else f.copy(packageNames = remaining)
                }
                if (prunedPinned != cur.pinnedPackages) savePinned = prunedPinned
                if (prunedOrbit != cur.orbitPackages) saveOrbit = prunedOrbit
                if (prunedDock != cur.dockPackages) saveDock = prunedDock
                if (prunedHidden != cur.hiddenPackages) saveHidden = prunedHidden
                if (prunedFolders != cur.folders) saveFolders = prunedFolders
                cur.copy(
                    isLoading = false,
                    allApps = apps,
                    pinnedPackages = prunedPinned,
                    orbitPackages = prunedOrbit,
                    dockPackages = prunedDock,
                    hiddenPackages = prunedHidden,
                    folders = prunedFolders,
                    iconPacks = iconPacks,
                    isDefaultHome = isHome,
                    notificationAccessEnabled = listenerOn,
                )
            }
            if (savePinned != null || saveOrbit != null || saveDock != null || saveHidden != null || saveFolders != null) {
                persistAsync { appCtx ->
                    savePinned?.let { LauncherRepository.savePinnedPackages(appCtx, it) }
                    saveOrbit?.let { LauncherRepository.saveOrbitPackages(appCtx, it) }
                    saveDock?.let { LauncherRepository.saveDockPackages(appCtx, it) }
                    saveHidden?.let { LauncherRepository.saveHiddenPackages(appCtx, it) }
                    saveFolders?.let { LauncherRepository.saveFolders(appCtx, it) }
                }
            }
        }
    }

    private data class RefreshScanBundle(
        val iconPacks: List<LauncherIconPackInfo>,
        val apps: List<LauncherAppEntry>,
        val isHome: Boolean,
        val listenerEnabled: Boolean,
    )

    fun updateConfig(transform: (LauncherConfig) -> LauncherConfig) {
        val oldPack = _uiState.value.config.selectedIconPackPackage
        val oldWallpaper = _uiState.value.config.customWallpaperUri
        var savedConfig: LauncherConfig? = null
        _uiState.update { cur ->
            val updated = transform(cur.config)
            savedConfig = updated
            cur.copy(config = updated)
        }
        val latest = savedConfig ?: return
        if (oldPack != latest.selectedIconPackPackage) {
            LauncherRepository.clearIconCache()
        }
        persistAsync { ctx -> LauncherRepository.saveConfig(ctx, latest) }
        if (oldWallpaper != latest.customWallpaperUri) {
            val ctx = getApplication<Application>()
            viewModelScope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    LauncherRepository.decodeWallpaperBitmap(ctx, latest.customWallpaperUri)
                }
                _uiState.update { it.copy(wallpaperBitmap = bmp) }
            }
        }
    }

    fun applyPickedWallpaper(uri: Uri, context: Context = getApplication()) {
        viewModelScope.launch {
            val persistedUri = withContext(Dispatchers.IO) {
                LauncherRepository.savePickedWallpaper(context, uri)
            }
            val bmp = withContext(Dispatchers.IO) {
                LauncherRepository.decodeWallpaperBitmap(context, persistedUri)
            }
            if (bmp != null) {
                val updated = _uiState.value.config.copy(customWallpaperUri = persistedUri)
                persistAsync { ctx -> LauncherRepository.saveConfig(ctx, updated) }
                _uiState.update {
                    it.copy(
                        config = updated,
                        wallpaperBitmap = bmp,
                        statusMessage = "Gallery wallpaper applied.",
                    )
                }
            } else {
                showStatus("Could not load selected image.")
            }
        }
    }

    fun resetToDefaultOrbWallpaper(context: Context = getApplication()) {
        viewModelScope.launch {
            val updated = _uiState.value.config.copy(customWallpaperUri = "")
            withContext(Dispatchers.IO) {
                LauncherRepository.clearCustomWallpaperFile(context)
                LauncherRepository.saveConfig(context, updated)
            }
            _uiState.update {
                it.copy(
                    config = updated,
                    wallpaperBitmap = null,
                    statusMessage = "Default VYOM Orb wallpaper active.",
                )
            }
        }
    }

    fun launchApp(
        entry: LauncherAppEntry,
        context: Context = getApplication(),
        sourceView: View? = null,
        sourceBounds: Rect? = null,
    ): Boolean {
        val vaultCfg = VyomSecurityVault.ensureLoaded(context)
        if (VyomSecurityVault.shouldInterceptApp(entry.packageName, context.packageName, vaultCfg)) {
            _uiState.update { it.copy(pendingAppUnlock = entry) }
            return false
        }
        return launchAppDirect(entry, context, sourceView, sourceBounds)
    }

    fun launchAppDirect(
        entry: LauncherAppEntry,
        context: Context = getApplication(),
        sourceView: View? = null,
        sourceBounds: Rect? = null,
    ): Boolean {
        val ok = LauncherRepository.launchApp(
            context = context,
            packageName = entry.packageName,
            activityClassName = entry.activityClassName,
            sourceView = sourceView,
            sourceBounds = sourceBounds,
        )
        if (ok) {
            recordAppLaunch(entry.packageName)
        } else {
            showStatus("Unable to open ${entry.displayLabel}")
        }
        return ok
    }

    fun completePendingAppUnlock(context: Context = getApplication()) {
        val entry = _uiState.value.pendingAppUnlock ?: return
        VyomSecurityVault.markAppTemporarilyUnlocked(entry.packageName)
        _uiState.update { it.copy(pendingAppUnlock = null) }
        launchAppDirect(entry, context)
    }

    fun cancelPendingAppUnlock() {
        _uiState.update { it.copy(pendingAppUnlock = null) }
    }

    fun toggleAppLock(packageName: String) {
        val ctx = getApplication<Application>()
        VyomSecurityVault.toggleLockedPackage(ctx, packageName)
        val locked = packageName in VyomSecurityVault.config.value.lockedPackages
        showStatus(if (locked) "App added to App Lock" else "App removed from App Lock")
    }

    fun launchPackage(packageName: String, context: Context = getApplication()): Boolean {
        val entry = _uiState.value.allApps.firstOrNull { it.packageName == packageName }
        return if (entry != null) {
            launchApp(entry, context)
        } else {
            LauncherRepository.launchApp(context, packageName)
        }
    }

    private fun recordAppLaunch(packageName: String) {
        val bucket = UsageBucket.current()
        val now = System.currentTimeMillis()
        var savedStats: Map<String, AppUsageStat>? = null
        _uiState.update { st ->
            val current = st.usageStats[packageName] ?: AppUsageStat()
            val updatedBuckets = current.bucketCounts.toMutableMap().apply {
                put(bucket, (get(bucket) ?: 0) + 1)
            }
            val nextStats = st.usageStats + (packageName to current.copy(
                lastLaunchMillis = now,
                totalCount = current.totalCount + 1,
                bucketCounts = updatedBuckets,
            ))
            savedStats = nextStats
            st.copy(usageStats = nextStats)
        }
        savedStats?.let { stats -> persistAsync { ctx -> LauncherRepository.saveUsageStats(ctx, stats) } }
    }

    fun togglePinned(packageName: String) {
        var savedPinned: List<String>? = null
        _uiState.update { st ->
            val next = if (packageName in st.pinnedPackages) {
                st.pinnedPackages - packageName
            } else {
                st.pinnedPackages + packageName
            }
            savedPinned = next
            val added = packageName in next
            st.copy(
                pinnedPackages = next,
                allApps = st.allApps.map { if (it.packageName == packageName) it.copy(isPinned = added) else it },
                statusMessage = if (added) "Pinned to home" else "Unpinned from home",
            )
        }
        savedPinned?.let { pinned -> persistAsync { ctx -> LauncherRepository.savePinnedPackages(ctx, pinned) } }
    }

    fun addAppToOrbit(packageName: String): Boolean {
        val ctx = getApplication<Application>()
        val cur = _uiState.value.orbitPackages
        if (packageName in cur) return true
        if (cur.size >= MAX_ORBIT_APPS) {
            showStatus(ctx.getString(R.string.launcher_orbit_full_error))
            return false
        }
        val next = (cur + packageName).distinct().take(MAX_ORBIT_APPS)
        _uiState.update { it.copy(orbitPackages = next) }
        persistAsync { appCtx -> LauncherRepository.saveOrbitPackages(appCtx, next) }
        return true
    }

    fun removeAppFromOrbit(packageName: String) {
        var savedOrbit: List<String>? = null
        _uiState.update { st ->
            val next = st.orbitPackages.filterNot { it == packageName }
            savedOrbit = next
            st.copy(orbitPackages = next, statusMessage = "Removed from orbit")
        }
        savedOrbit?.let { orbit -> persistAsync { ctx -> LauncherRepository.saveOrbitPackages(ctx, orbit) } }
    }

    fun toggleOrbitApp(packageName: String): Boolean {
        return if (packageName in _uiState.value.orbitPackages) {
            removeAppFromOrbit(packageName)
            true
        } else {
            addAppToOrbit(packageName)
        }
    }

    fun reorderOrbitApp(fromIndex: Int, toIndex: Int) {
        var savedOrbit: List<String>? = null
        _uiState.update { st ->
            val list = st.orbitPackages.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update st
            }
            val moved = list.removeAt(fromIndex)
            list.add(toIndex, moved)
            savedOrbit = list
            st.copy(orbitPackages = list)
        }
        savedOrbit?.let { orbit -> persistAsync { ctx -> LauncherRepository.saveOrbitPackages(ctx, orbit) } }
    }

    fun moveOrbitAppByStep(packageName: String, delta: Int) {
        val idx = _uiState.value.orbitPackages.indexOf(packageName)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, _uiState.value.orbitPackages.lastIndex)
        reorderOrbitApp(idx, target)
    }

    fun toggleDock(packageName: String) {
        var savedDock: List<String>? = null
        _uiState.update { st ->
            val alreadyIn = packageName in st.dockPackages
            val next = if (alreadyIn) {
                st.dockPackages - packageName
            } else {
                (st.dockPackages + packageName).takeLast(st.config.dockCapacity)
            }
            savedDock = next
            val nextSet = next.toSet()
            st.copy(
                dockPackages = next,
                allApps = st.allApps.map { it.copy(isDock = it.packageName in nextSet) },
                statusMessage = if (alreadyIn) "Removed from dock" else "Added to dock",
            )
        }
        savedDock?.let { dock -> persistAsync { ctx -> LauncherRepository.saveDockPackages(ctx, dock) } }
    }

    fun setHidden(packageName: String, hidden: Boolean) {
        var savedHidden: Set<String>? = null
        var savedPinned: List<String>? = null
        var savedOrbit: List<String>? = null
        var savedDock: List<String>? = null
        _uiState.update { st ->
            val nextHidden = if (hidden) st.hiddenPackages + packageName else st.hiddenPackages - packageName
            savedHidden = nextHidden
            val nextPinned = if (hidden) st.pinnedPackages - packageName else st.pinnedPackages
            val nextOrbit = if (hidden) st.orbitPackages - packageName else st.orbitPackages
            val nextDock = if (hidden) st.dockPackages - packageName else st.dockPackages
            if (hidden) {
                savedPinned = nextPinned
                savedOrbit = nextOrbit
                savedDock = nextDock
            }
            st.copy(
                hiddenPackages = nextHidden,
                pinnedPackages = nextPinned,
                orbitPackages = nextOrbit,
                dockPackages = nextDock,
                allApps = st.allApps.map {
                    if (it.packageName == packageName) {
                        it.copy(isHidden = hidden, isPinned = it.packageName in nextPinned, isDock = it.packageName in nextDock)
                    } else {
                        it
                    }
                },
                statusMessage = if (hidden) "Moved to Private Space" else "Restored to App Drawer",
            )
        }
        persistAsync { ctx ->
            savedHidden?.let { LauncherRepository.saveHiddenPackages(ctx, it) }
            savedPinned?.let { LauncherRepository.savePinnedPackages(ctx, it) }
            savedOrbit?.let { LauncherRepository.saveOrbitPackages(ctx, it) }
            savedDock?.let { LauncherRepository.saveDockPackages(ctx, it) }
        }
    }

    fun renameApp(packageName: String, newName: String) {
        val clean = newName.trim()
        var savedLabels: Map<String, String>? = null
        _uiState.update { st ->
            val next = if (clean.isEmpty()) st.customLabels - packageName else st.customLabels + (packageName to clean)
            savedLabels = next
            st.copy(
                customLabels = next,
                allApps = st.allApps.map {
                    if (it.packageName == packageName) it.copy(customLabel = clean) else it
                }.sortedBy { it.displayLabel.lowercase() },
                statusMessage = if (clean.isEmpty()) "Reset app name" else "Renamed to $clean",
            )
        }
        savedLabels?.let { labels -> persistAsync { ctx -> LauncherRepository.saveCustomLabels(ctx, labels) } }
    }

    fun setAppCategory(packageName: String, category: AppCategory) {
        var savedCategories: Map<String, AppCategory>? = null
        _uiState.update { st ->
            val next = if (category == AppCategory.ALL) {
                st.customCategories - packageName
            } else {
                st.customCategories + (packageName to category)
            }
            savedCategories = next
            st.copy(
                customCategories = next,
                allApps = st.allApps.map {
                    if (it.packageName == packageName) it.copy(category = category) else it
                },
                statusMessage = "Category set to ${category.label}",
            )
        }
        savedCategories?.let { cats -> persistAsync { ctx -> LauncherRepository.saveCustomCategories(ctx, cats) } }
    }

    fun createOrAddToFolder(folderTitle: String, packageName: String) {
        val cleanTitle = folderTitle.trim().ifEmpty { "Folder" }
        var savedFolders: List<LauncherFolder>? = null
        _uiState.update { st ->
            val existing = st.folders.firstOrNull { it.title.equals(cleanTitle, ignoreCase = true) }
            val nextFolders = if (existing != null) {
                st.folders.map { f ->
                    if (f.id == existing.id) f.copy(packageNames = (f.packageNames + packageName).distinct()) else f
                }
            } else {
                st.folders + LauncherFolder(
                    id = UUID.randomUUID().toString().take(8),
                    title = cleanTitle,
                    packageNames = listOf(packageName),
                )
            }
            savedFolders = nextFolders
            st.copy(folders = nextFolders, statusMessage = "Added to $cleanTitle")
        }
        savedFolders?.let { folders -> persistAsync { ctx -> LauncherRepository.saveFolders(ctx, folders) } }
    }

    fun removeFromFolder(folderId: String, packageName: String) {
        var savedFolders: List<LauncherFolder>? = null
        _uiState.update { st ->
            val nextFolders = st.folders.mapNotNull { f ->
                if (f.id != folderId) {
                    f
                } else {
                    val remaining = f.packageNames.filterNot { it == packageName }
                    if (remaining.isEmpty()) null else f.copy(packageNames = remaining)
                }
            }
            savedFolders = nextFolders
            st.copy(folders = nextFolders)
        }
        savedFolders?.let { folders -> persistAsync { ctx -> LauncherRepository.saveFolders(ctx, folders) } }
    }

    fun renameFolder(folderId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        var savedFolders: List<LauncherFolder>? = null
        _uiState.update { st ->
            val nextFolders = st.folders.map { if (it.id == folderId) it.copy(title = clean) else it }
            savedFolders = nextFolders
            st.copy(folders = nextFolders)
        }
        savedFolders?.let { folders -> persistAsync { ctx -> LauncherRepository.saveFolders(ctx, folders) } }
    }

    fun unlockVault(context: Context, onResult: (Boolean) -> Unit = {}) {
        val vaultCfg = VyomSecurityVault.ensureLoaded(context)
        if (!vaultCfg.hideLockEnabled || !_uiState.value.config.vaultBiometricEnabled) {
            VyomSecurityVault.markVaultUnlocked()
            _uiState.update { it.copy(vaultUnlocked = true) }
            onResult(true)
            return
        }
        val guardCfg = BiometricCommandGuard.loadConfig(context).copy(masterEnabled = true)
        BiometricCommandGuard.authenticate(
            context = context,
            action = ProtectedCommandAction.WIPE_MEMORY_VAULT,
            config = guardCfg,
            reasonTitle = "Unlock Private Space",
            subtitle = "Verify identity to access apps, media, files & notes",
            onAuthorized = {
                VyomSecurityVault.markVaultUnlocked()
                _uiState.update { it.copy(vaultUnlocked = true) }
                onResult(true)
            },
            onDenied = { reason ->
                showStatus(reason)
                onResult(false)
            },
        )
    }

    fun unlockVaultWithPin(pin: String): Boolean {
        val ok = VyomSecurityVault.verifyPin(pin, VyomSecurityVault.ensureLoaded(getApplication()))
        if (ok) {
            VyomSecurityVault.markVaultUnlocked()
            _uiState.update { it.copy(vaultUnlocked = true) }
        }
        return ok
    }

    fun lockVault() {
        VyomSecurityVault.lockVaultSession(getApplication())
        _uiState.update { it.copy(vaultUnlocked = false) }
    }

    fun addWidgetId(widgetId: Int) {
        var savedWidgets: List<Int>? = null
        _uiState.update { st ->
            val next = (st.widgetIds + widgetId).distinct()
            savedWidgets = next
            st.copy(widgetIds = next)
        }
        savedWidgets?.let { widgets -> persistAsync { ctx -> LauncherRepository.saveWidgetIds(ctx, widgets) } }
    }

    fun removeWidgetId(widgetId: Int) {
        var savedWidgets: List<Int>? = null
        _uiState.update { st ->
            val next = st.widgetIds.filterNot { it == widgetId }
            savedWidgets = next
            st.copy(widgetIds = next)
        }
        savedWidgets?.let { widgets -> persistAsync { ctx -> LauncherRepository.saveWidgetIds(ctx, widgets) } }
    }

    fun executeSystemGesture(
        context: Context,
        action: LauncherGestureAction,
        onOpenDrawer: () -> Unit,
        onOpenSearch: () -> Unit,
        onOpenVoiceOrb: () -> Unit,
        onOpenVault: () -> Unit,
        onOpenSettings: () -> Unit,
        onOpenStudyGuard: () -> Unit,
        onOpenChatSpace: () -> Unit = {},
    ) {
        when (action) {
            LauncherGestureAction.NONE -> Unit
            LauncherGestureAction.OPEN_DRAWER -> onOpenDrawer()
            LauncherGestureAction.OPEN_SEARCH -> onOpenSearch()
            LauncherGestureAction.OPEN_VOICE_ORB -> onOpenVoiceOrb()
            LauncherGestureAction.OPEN_HIDDEN_VAULT -> onOpenVault()
            LauncherGestureAction.OPEN_SETTINGS -> onOpenSettings()
            LauncherGestureAction.OPEN_STUDY_GUARD -> onOpenStudyGuard()
            LauncherGestureAction.OPEN_CHAT_SPACE -> onOpenChatSpace()
            LauncherGestureAction.EXPAND_NOTIFICATIONS -> {
                if (!ZioGestureAccessibilityService.performNotifications()) {
                    showStatus("Enable VYOM Gesture Accessibility to pull notifications.")
                }
            }
            LauncherGestureAction.LOCK_SCREEN -> {
                val locked = JarvisDeviceAdminManager(context).lockDeviceNow()
                if (!locked) {
                    showStatus("Enable VYOM Device Admin to lock screen on double-tap.")
                }
            }
            LauncherGestureAction.TOGGLE_DECOY_MODE -> {
                com.example.launcher.security.VyomPrivacyEngine.toggleDecoyMode()
            }
        }
    }

    fun exportBackupJson(): String = LauncherRepository.exportBackup(getApplication())

    fun importBackupJson(rawJson: String): Boolean {
        val ok = LauncherRepository.importBackup(getApplication(), rawJson)
        if (ok) {
            loadInitialState()
            showStatus("Launcher backup restored")
        } else {
            showStatus("Invalid launcher backup file")
        }
        return ok
    }

    fun resetLayout() {
        LauncherRepository.resetAll(getApplication())
        loadInitialState()
        showStatus("Launcher layout reset to default")
    }

    fun showStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setOrbitPhysicsMode(mode: OrbitPhysicsMode) {
        updateConfig { it.copy(orbitPhysicsMode = mode) }
        showStatus("Orbit physics: ${mode.displayName}")
    }

    fun setActiveConstellation(constellation: LauncherConstellation) {
        updateConfig { it.copy(activeConstellation = constellation, autoConstellationEnabled = false) }
        showStatus("Constellation: ${constellation.displayName}")
    }

    fun setAutoConstellationEnabled(enabled: Boolean) {
        updateConfig { it.copy(autoConstellationEnabled = enabled) }
        showStatus(if (enabled) "Auto-Constellations enabled" else "Manual Constellation mode")
    }

    fun setTouchShockwavesEnabled(enabled: Boolean) {
        updateConfig { it.copy(touchShockwavesEnabled = enabled) }
    }

    fun setWarpLaunchEnabled(enabled: Boolean) {
        updateConfig { it.copy(warpLaunchEnabled = enabled) }
    }

    fun setIntentSatellitesEnabled(enabled: Boolean) {
        updateConfig { it.copy(intentSatellitesEnabled = enabled) }
    }

    fun setNotificationSparksEnabled(enabled: Boolean) {
        updateConfig { it.copy(notificationSparksEnabled = enabled) }
    }

    fun setBackdropAtmosphere(mode: BackdropAtmosphereMode) {
        updateConfig { it.copy(backdropAtmosphere = mode) }
        showStatus("Atmosphere: ${mode.displayName}")
    }

    fun setSpacetimeWarpEnabled(enabled: Boolean) {
        updateConfig { it.copy(spacetimeWarpEnabled = enabled) }
    }

    fun setNotificationCometsEnabled(enabled: Boolean) {
        updateConfig { it.copy(notificationCometsEnabled = enabled) }
    }

    fun setFocusDomeEnabled(enabled: Boolean) {
        updateConfig { it.copy(focusDomeEnabled = enabled) }
    }

    fun setAiContextDockEnabled(enabled: Boolean) {
        updateConfig { it.copy(aiContextDockEnabled = enabled) }
    }

    fun setDrawerSortOrder(order: DrawerSortOrder) {
        updateConfig { it.copy(drawerSortOrder = order) }
        showStatus("App Drawer sorted by ${order.displayName}")
    }

    fun sendToPcCommand(context: Context, rawQueryOrApp: String, asAppLaunch: Boolean = false) {
        val clean = rawQueryOrApp.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            showStatus(if (asAppLaunch) "Sending \"$clean\" to PC VYOM…" else "Running on PC VYOM…")
            val resp = if (asAppLaunch) {
                VyomLauncherAgentBridge.openAppOnPc(context, clean)
            } else {
                VyomLauncherAgentBridge.runPcQueryOrAgent(context, clean)
            }
            showStatus(resp.summary.ifBlank { if (resp.ok) "Executed on PC." else "PC Hub request failed." })
        }
    }

    fun dismissNotification(notificationKey: String) {
        if (notificationKey.isBlank()) return
        NotificationFeedStore.removeByKey(notificationKey)
    }

    fun replyToNotification(context: Context, notificationKey: String, replyText: String): Boolean {
        val clean = replyText.trim()
        if (clean.isEmpty()) return false
        val ok = com.example.system.RemoteInputDispatcher.sendReply(context, notificationKey, clean)
        if (ok) {
            showStatus("Reply sent.")
            NotificationFeedStore.removeByKey(notificationKey)
        } else {
            showStatus("Failed to send quick reply.")
        }
        return ok
    }

    fun buildOpenSelfSettingsIntent(context: Context): Intent =
        LauncherRepository.buildSetDefaultHomeIntent(context)
}
