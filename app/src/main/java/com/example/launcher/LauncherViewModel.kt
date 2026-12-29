package com.example.launcher

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.view.View
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.admin.BiometricCommandGuard
import com.example.admin.JarvisDeviceAdminManager
import com.example.admin.ProtectedCommandAction
import com.example.accessibility.ZioGestureAccessibilityService
import com.example.launcher.security.EncryptedFileVault
import com.example.launcher.security.VyomSecurityVault
import com.example.system.CapturedNotification
import com.example.system.FocusGuardEngine
import com.example.system.NotificationFeedStore
import kotlinx.coroutines.Dispatchers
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
) {
    val visibleApps: List<LauncherAppEntry>
        get() = allApps.filterNot { it.isHidden }

    val hiddenApps: List<LauncherAppEntry>
        get() = allApps.filter { it.isHidden }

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

    init {
        VyomSecurityVault.ensureLoaded(getApplication())
        loadInitialState()
        observeSystemStreams()
    }

    private fun loadInitialState() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val config = withContext(Dispatchers.IO) { LauncherRepository.loadConfig(ctx) }
            val pinned = withContext(Dispatchers.IO) { LauncherRepository.loadPinnedPackages(ctx) }
            val dock = withContext(Dispatchers.IO) { LauncherRepository.loadDockPackages(ctx) }
            val hidden = withContext(Dispatchers.IO) { LauncherRepository.loadHiddenPackages(ctx) }
            val labels = withContext(Dispatchers.IO) { LauncherRepository.loadCustomLabels(ctx) }
            val categories = withContext(Dispatchers.IO) { LauncherRepository.loadCustomCategories(ctx) }
            val folders = withContext(Dispatchers.IO) { LauncherRepository.loadFolders(ctx) }
            val stats = withContext(Dispatchers.IO) { LauncherRepository.loadUsageStats(ctx) }
            val widgetIds = withContext(Dispatchers.IO) { LauncherRepository.loadWidgetIds(ctx) }
            val iconPacks = withContext(Dispatchers.IO) { LauncherRepository.discoverIconPacks(ctx) }
            val wallpaper = withContext(Dispatchers.IO) {
                LauncherRepository.decodeWallpaperBitmap(ctx, config.customWallpaperUri)
            }
            val distracting = FocusGuardEngine.state.value.selectedPackages
            val apps = withContext(Dispatchers.IO) {
                LauncherRepository.loadInstalledApps(
                    context = ctx,
                    pinnedPackages = pinned.toSet(),
                    dockPackages = dock.toSet(),
                    hiddenPackages = hidden,
                    customLabels = labels,
                    customCategories = categories,
                    distractingPackages = distracting,
                )
            }

            // Seed helpful default dock/pinned apps on very first launch so home screen is immediately alive.
            val effectiveDock = if (dock.isEmpty() && apps.isNotEmpty()) {
                apps.filterNot { it.isHidden }.take(config.dockCapacity).map { it.packageName }.also {
                    LauncherRepository.saveDockPackages(ctx, it)
                }
            } else {
                dock
            }
            val effectivePinned = if (pinned.isEmpty() && apps.isNotEmpty()) {
                apps.filterNot { it.isHidden }.take(8).map { it.packageName }.also {
                    LauncherRepository.savePinnedPackages(ctx, it)
                }
            } else {
                pinned
            }
            val hydratedApps = apps.map { entry ->
                entry.copy(
                    isPinned = entry.packageName in effectivePinned,
                    isDock = entry.packageName in effectiveDock,
                )
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isDefaultHome = LauncherRepository.isDefaultHome(ctx),
                    notificationAccessEnabled = NotificationFeedStore.isListenerEnabled(ctx),
                    config = config,
                    allApps = hydratedApps,
                    pinnedPackages = effectivePinned,
                    dockPackages = effectiveDock,
                    hiddenPackages = hidden,
                    customLabels = labels,
                    customCategories = categories,
                    folders = folders,
                    usageStats = stats,
                    widgetIds = widgetIds,
                    iconPacks = iconPacks,
                    wallpaperBitmap = wallpaper,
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
                _uiState.update { st ->
                    val distracting = focus.selectedPackages
                    st.copy(
                        badgeCounts = counts,
                        recentNotifications = items,
                        focusGuardActive = focus.active && !focus.isOnTemporaryBreak,
                        focusRemainingSeconds = focus.remainingSeconds,
                        focusSessionLabel = focus.sessionLabel,
                        allApps = st.allApps.map { it.copy(isDistracting = it.packageName in distracting) },
                    )
                }
            }
        }
    }

    fun refreshStatus() {
        val ctx = getApplication<Application>()
        _uiState.update {
            it.copy(
                isDefaultHome = LauncherRepository.isDefaultHome(ctx),
                notificationAccessEnabled = NotificationFeedStore.isListenerEnabled(ctx),
            )
        }
    }

    fun refreshApps() {
        val ctx = getApplication<Application>()
        val st = _uiState.value
        viewModelScope.launch {
            val iconPacks = withContext(Dispatchers.IO) { LauncherRepository.discoverIconPacks(ctx) }
            val apps = withContext(Dispatchers.IO) {
                LauncherRepository.loadInstalledApps(
                    context = ctx,
                    pinnedPackages = st.pinnedPackages.toSet(),
                    dockPackages = st.dockPackages.toSet(),
                    hiddenPackages = st.hiddenPackages,
                    customLabels = st.customLabels,
                    customCategories = st.customCategories,
                    distractingPackages = FocusGuardEngine.state.value.selectedPackages,
                )
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    allApps = apps,
                    iconPacks = iconPacks,
                    isDefaultHome = LauncherRepository.isDefaultHome(ctx),
                    notificationAccessEnabled = NotificationFeedStore.isListenerEnabled(ctx),
                )
            }
        }
    }

    fun updateConfig(transform: (LauncherConfig) -> LauncherConfig) {
        val ctx = getApplication<Application>()
        val oldPack = _uiState.value.config.selectedIconPackPackage
        val oldWallpaper = _uiState.value.config.customWallpaperUri
        val updated = transform(_uiState.value.config)
        LauncherRepository.saveConfig(ctx, updated)
        if (oldPack != updated.selectedIconPackPackage) {
            LauncherRepository.clearIconCache()
        }
        _uiState.update { it.copy(config = updated) }
        if (oldWallpaper != updated.customWallpaperUri) {
            viewModelScope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    LauncherRepository.decodeWallpaperBitmap(ctx, updated.customWallpaperUri)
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
                LauncherRepository.saveConfig(context, updated)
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
            withContext(Dispatchers.IO) { LauncherRepository.clearCustomWallpaperFile(context) }
            val updated = _uiState.value.config.copy(customWallpaperUri = "")
            LauncherRepository.saveConfig(context, updated)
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
        val ctx = getApplication<Application>()
        val bucket = UsageBucket.current()
        val now = System.currentTimeMillis()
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
            LauncherRepository.saveUsageStats(ctx, nextStats)
            st.copy(usageStats = nextStats)
        }
    }

    fun togglePinned(packageName: String) {
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val next = if (packageName in st.pinnedPackages) {
                st.pinnedPackages - packageName
            } else {
                st.pinnedPackages + packageName
            }
            LauncherRepository.savePinnedPackages(ctx, next)
            val added = packageName in next
            st.copy(
                pinnedPackages = next,
                allApps = st.allApps.map { if (it.packageName == packageName) it.copy(isPinned = added) else it },
                statusMessage = if (added) "Pinned to home" else "Unpinned from home",
            )
        }
    }

    fun toggleDock(packageName: String) {
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val alreadyIn = packageName in st.dockPackages
            val next = if (alreadyIn) {
                st.dockPackages - packageName
            } else {
                (st.dockPackages + packageName).takeLast(st.config.dockCapacity)
            }
            LauncherRepository.saveDockPackages(ctx, next)
            val nextSet = next.toSet()
            st.copy(
                dockPackages = next,
                allApps = st.allApps.map { it.copy(isDock = it.packageName in nextSet) },
                statusMessage = if (alreadyIn) "Removed from dock" else "Added to dock",
            )
        }
    }

    fun setHidden(packageName: String, hidden: Boolean) {
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val nextHidden = if (hidden) st.hiddenPackages + packageName else st.hiddenPackages - packageName
            LauncherRepository.saveHiddenPackages(ctx, nextHidden)
            val nextPinned = if (hidden) st.pinnedPackages - packageName else st.pinnedPackages
            val nextDock = if (hidden) st.dockPackages - packageName else st.dockPackages
            if (hidden) {
                LauncherRepository.savePinnedPackages(ctx, nextPinned)
                LauncherRepository.saveDockPackages(ctx, nextDock)
            }
            st.copy(
                hiddenPackages = nextHidden,
                pinnedPackages = nextPinned,
                dockPackages = nextDock,
                allApps = st.allApps.map {
                    if (it.packageName == packageName) {
                        it.copy(isHidden = hidden, isPinned = it.packageName in nextPinned, isDock = it.packageName in nextDock)
                    } else {
                        it
                    }
                },
                statusMessage = if (hidden) "Moved to Hidden Vault" else "Restored from Hidden Vault",
            )
        }
    }

    fun renameApp(packageName: String, newName: String) {
        val ctx = getApplication<Application>()
        val clean = newName.trim()
        _uiState.update { st ->
            val next = if (clean.isEmpty()) st.customLabels - packageName else st.customLabels + (packageName to clean)
            LauncherRepository.saveCustomLabels(ctx, next)
            st.copy(
                customLabels = next,
                allApps = st.allApps.map {
                    if (it.packageName == packageName) it.copy(customLabel = clean) else it
                }.sortedBy { it.displayLabel.lowercase() },
                statusMessage = if (clean.isEmpty()) "Reset app name" else "Renamed to $clean",
            )
        }
    }

    fun setAppCategory(packageName: String, category: AppCategory) {
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val next = if (category == AppCategory.ALL) {
                st.customCategories - packageName
            } else {
                st.customCategories + (packageName to category)
            }
            LauncherRepository.saveCustomCategories(ctx, next)
            st.copy(
                customCategories = next,
                allApps = st.allApps.map {
                    if (it.packageName == packageName) it.copy(category = category) else it
                },
                statusMessage = "Category set to ${category.label}",
            )
        }
    }

    fun createOrAddToFolder(folderTitle: String, packageName: String) {
        val ctx = getApplication<Application>()
        val cleanTitle = folderTitle.trim().ifEmpty { "Folder" }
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
            LauncherRepository.saveFolders(ctx, nextFolders)
            st.copy(folders = nextFolders, statusMessage = "Added to $cleanTitle")
        }
    }

    fun removeFromFolder(folderId: String, packageName: String) {
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val nextFolders = st.folders.mapNotNull { f ->
                if (f.id != folderId) {
                    f
                } else {
                    val remaining = f.packageNames.filterNot { it == packageName }
                    if (remaining.isEmpty()) null else f.copy(packageNames = remaining)
                }
            }
            LauncherRepository.saveFolders(ctx, nextFolders)
            st.copy(folders = nextFolders)
        }
    }

    fun renameFolder(folderId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val nextFolders = st.folders.map { if (it.id == folderId) it.copy(title = clean) else it }
            LauncherRepository.saveFolders(ctx, nextFolders)
            st.copy(folders = nextFolders)
        }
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
            reasonTitle = "Unlock Hidden Vault",
            subtitle = "Verify identity to view hidden apps & files",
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
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val next = (st.widgetIds + widgetId).distinct()
            LauncherRepository.saveWidgetIds(ctx, next)
            st.copy(widgetIds = next)
        }
    }

    fun removeWidgetId(widgetId: Int) {
        val ctx = getApplication<Application>()
        _uiState.update { st ->
            val next = st.widgetIds.filterNot { it == widgetId }
            LauncherRepository.saveWidgetIds(ctx, next)
            st.copy(widgetIds = next)
        }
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
    ) {
        when (action) {
            LauncherGestureAction.NONE -> Unit
            LauncherGestureAction.OPEN_DRAWER -> onOpenDrawer()
            LauncherGestureAction.OPEN_SEARCH -> onOpenSearch()
            LauncherGestureAction.OPEN_VOICE_ORB -> onOpenVoiceOrb()
            LauncherGestureAction.OPEN_HIDDEN_VAULT -> onOpenVault()
            LauncherGestureAction.OPEN_SETTINGS -> onOpenSettings()
            LauncherGestureAction.OPEN_STUDY_GUARD -> onOpenStudyGuard()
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

    fun buildOpenSelfSettingsIntent(context: Context): Intent =
        LauncherRepository.buildSetDefaultHomeIntent(context)
}
