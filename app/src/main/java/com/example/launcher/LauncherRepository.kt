package com.example.launcher

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Offline-first storage & Android platform adapter layer for VYOM Launcher.
 * Reuses manifest `<queries>` for launchable apps and official RoleManager for default Home setup.
 */
object LauncherRepository {
    private const val PREFS_NAME = "vyom_launcher_prefs"
    private const val KEY_CONFIG_JSON = "launcher_config_json"
    private const val KEY_PINNED = "launcher_pinned_packages"
    private const val KEY_ORBIT = "launcher_orbit_packages"
    private const val KEY_DOCK = "launcher_dock_packages"
    private const val KEY_VYOM_DOCK_SEEDED = "launcher_vyom_dock_seeded"
    private const val KEY_HIDDEN = "launcher_hidden_packages"
    private const val KEY_CUSTOM_LABELS = "launcher_custom_labels_json"
    private const val KEY_CUSTOM_CATEGORIES = "launcher_custom_categories_json"
    private const val KEY_FOLDERS = "launcher_folders_json"
    private const val KEY_USAGE_STATS = "launcher_usage_stats_json"
    private const val KEY_WIDGET_IDS = "launcher_widget_ids_json"
    private const val CUSTOM_WALLPAPER_FILE = "vyom_launcher_custom_wallpaper.jpg"
    const val EXTRA_OPEN_MAIN_APP = "vyom_launcher_open_main_app"

    private val iconCache = object : LruCache<String, Bitmap>(160) {}
    private var cachedIconPackPkg: String = ""
    private var cachedAppFilterMap: Map<String, String> = emptyMap()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(context: Context): LauncherConfig {
        val sp = prefs(context)
        val raw = sp.getString(KEY_CONFIG_JSON, null) ?: return LauncherConfig()
        val decoded = runCatching { LauncherBackupCodec.decodeConfig(JSONObject(raw)) }
            .getOrDefault(LauncherConfig())
        val migratedKey = "swipe_right_chat_space_migrated_v1"
        if (!sp.getBoolean(migratedKey, false)) {
            sp.edit().putBoolean(migratedKey, true).apply()
            if (decoded.actionFor(LauncherGestureSlot.SWIPE_RIGHT) == LauncherGestureAction.OPEN_VOICE_ORB) {
                val updated = decoded.copy(
                    gestures = decoded.gestures + (LauncherGestureSlot.SWIPE_RIGHT to LauncherGestureAction.OPEN_CHAT_SPACE),
                )
                saveConfig(context, updated)
                return updated
            }
        }
        return decoded
    }

    fun saveConfig(context: Context, config: LauncherConfig) {
        prefs(context).edit()
            .putString(KEY_CONFIG_JSON, LauncherBackupCodec.encodeConfig(config).toString())
            .apply()
    }

    fun loadPinnedPackages(context: Context): List<String> =
        decodeList(prefs(context).getString(KEY_PINNED, null))

    fun savePinnedPackages(context: Context, packages: List<String>) {
        prefs(context).edit().putString(KEY_PINNED, JSONArray(packages.distinct()).toString()).apply()
    }

    fun loadOrbitPackages(context: Context): List<String> =
        decodeList(prefs(context).getString(KEY_ORBIT, null)).take(MAX_ORBIT_APPS)

    fun saveOrbitPackages(context: Context, packages: List<String>) {
        prefs(context).edit().putString(KEY_ORBIT, JSONArray(packages.distinct().take(MAX_ORBIT_APPS)).toString()).apply()
    }

    fun loadDockPackages(context: Context): List<String> =
        decodeList(prefs(context).getString(KEY_DOCK, null))

    fun saveDockPackages(context: Context, packages: List<String>) {
        prefs(context).edit().putString(KEY_DOCK, JSONArray(packages.distinct()).toString()).apply()
    }

    fun isVyomDockSeeded(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VYOM_DOCK_SEEDED, false)

    fun markVyomDockSeeded(context: Context) {
        prefs(context).edit().putBoolean(KEY_VYOM_DOCK_SEEDED, true).apply()
    }

    fun loadHiddenPackages(context: Context): Set<String> =
        decodeList(prefs(context).getString(KEY_HIDDEN, null)).toSet()

    fun saveHiddenPackages(context: Context, packages: Set<String>) {
        prefs(context).edit().putString(KEY_HIDDEN, JSONArray(packages.sorted()).toString()).apply()
    }

    fun loadCustomLabels(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_CUSTOM_LABELS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val value = obj.optString(key).trim()
                    if (value.isNotEmpty()) put(key, value)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveCustomLabels(context: Context, labels: Map<String, String>) {
        val obj = JSONObject().apply {
            labels.forEach { (k, v) -> if (v.isNotBlank()) put(k, v.trim()) }
        }
        prefs(context).edit().putString(KEY_CUSTOM_LABELS, obj.toString()).apply()
    }

    fun loadCustomCategories(context: Context): Map<String, AppCategory> {
        val raw = prefs(context).getString(KEY_CUSTOM_CATEGORIES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val cat = runCatching { AppCategory.valueOf(obj.optString(key)) }.getOrNull()
                    if (cat != null && cat != AppCategory.ALL) put(key, cat)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveCustomCategories(context: Context, categories: Map<String, AppCategory>) {
        val obj = JSONObject().apply {
            categories.forEach { (k, v) -> if (v != AppCategory.ALL) put(k, v.name) }
        }
        prefs(context).edit().putString(KEY_CUSTOM_CATEGORIES, obj.toString()).apply()
    }

    fun loadFolders(context: Context): List<LauncherFolder> {
        val raw = prefs(context).getString(KEY_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim().ifEmpty { "folder_$i" }
                    val title = obj.optString("title").trim().ifEmpty { "Folder" }
                    val pkgs = decodeList(obj.optJSONArray("packageNames")?.toString())
                    add(LauncherFolder(id = id, title = title, packageNames = pkgs))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveFolders(context: Context, folders: List<LauncherFolder>) {
        val arr = JSONArray().apply {
            folders.forEach { folder ->
                put(JSONObject().apply {
                    put("id", folder.id)
                    put("title", folder.title)
                    put("packageNames", JSONArray(folder.packageNames.distinct()))
                })
            }
        }
        prefs(context).edit().putString(KEY_FOLDERS, arr.toString()).apply()
    }

    fun loadUsageStats(context: Context): Map<String, AppUsageStat> =
        LauncherBackupCodec.decodeUsageStats(prefs(context).getString(KEY_USAGE_STATS, null))

    fun saveUsageStats(context: Context, stats: Map<String, AppUsageStat>) {
        prefs(context).edit()
            .putString(KEY_USAGE_STATS, LauncherBackupCodec.encodeUsageStats(stats))
            .apply()
    }

    fun loadWidgetIds(context: Context): List<Int> {
        val raw = prefs(context).getString(KEY_WIDGET_IDS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.optInt(i, -1)
                    if (id >= 0) add(id)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveWidgetIds(context: Context, widgetIds: List<Int>) {
        prefs(context).edit().putString(KEY_WIDGET_IDS, JSONArray(widgetIds.distinct()).toString()).apply()
    }

    fun resetAll(context: Context) {
        iconCache.evictAll()
        clearCustomWallpaperFile(context)
        prefs(context).edit().clear().apply()
    }

    fun exportBackup(context: Context): String = LauncherBackupCodec.encodeBackup(
        LauncherBackupPayload(
            config = loadConfig(context),
            pinnedPackages = loadPinnedPackages(context),
            orbitPackages = loadOrbitPackages(context),
            dockPackages = loadDockPackages(context),
            hiddenPackages = loadHiddenPackages(context),
            customLabels = loadCustomLabels(context),
            customCategories = loadCustomCategories(context),
            folders = loadFolders(context),
        ),
    )

    fun importBackup(context: Context, rawJson: String): Boolean {
        val payload = LauncherBackupCodec.decodeBackup(rawJson) ?: return false
        saveConfig(context, payload.config)
        savePinnedPackages(context, payload.pinnedPackages)
        saveOrbitPackages(context, payload.orbitPackages)
        saveDockPackages(context, payload.dockPackages)
        saveHiddenPackages(context, payload.hiddenPackages)
        saveCustomLabels(context, payload.customLabels)
        saveCustomCategories(context, payload.customCategories)
        saveFolders(context, payload.folders)
        iconCache.evictAll()
        return true
    }

    fun clearIconCache() {
        iconCache.evictAll()
    }

    fun isDefaultHome(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    fun buildSetDefaultHomeIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun loadInstalledApps(
        context: Context,
        pinnedPackages: Set<String>,
        dockPackages: Set<String>,
        hiddenPackages: Set<String>,
        customLabels: Map<String, String>,
        customCategories: Map<String, AppCategory>,
        distractingPackages: Set<String>,
    ): List<LauncherAppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val selfPkg = context.packageName
        val seen = LinkedHashMap<String, LauncherAppEntry>()

        resolved.forEach { info ->
            val ai = info.activityInfo ?: return@forEach
            val pkg = ai.packageName ?: return@forEach
            if (pkg == selfPkg || seen.containsKey(pkg)) return@forEach
            val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()
                ?.trim()
                ?.ifEmpty { pkg.substringAfterLast('.') }
                ?: pkg.substringAfterLast('.')
            val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            val appInfo = ai.applicationInfo ?: pkgInfo?.applicationInfo
            val inferred = inferCategory(pkg, label, appInfo)
            val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            seen[pkg] = LauncherAppEntry(
                packageName = pkg,
                activityClassName = ai.name.orEmpty(),
                label = label,
                customLabel = customLabels[pkg].orEmpty(),
                category = customCategories[pkg] ?: inferred,
                isHidden = pkg in hiddenPackages,
                isPinned = pkg in pinnedPackages,
                isDock = pkg in dockPackages,
                isDistracting = pkg in distractingPackages,
                installTimeMillis = pkgInfo?.firstInstallTime ?: 0L,
                isSystemApp = isSystem,
                isUpdatedSystemApp = isUpdatedSystem,
            )
        }

        // Dedicated "VYOM" app shortcut so tapping VYOM in the Dock or App Drawer opens the full app UI
        if (!seen.containsKey(selfPkg)) {
            seen[selfPkg] = LauncherAppEntry(
                packageName = selfPkg,
                activityClassName = "com.example.MainActivity",
                label = "VYOM",
                customLabel = customLabels[selfPkg].orEmpty(),
                category = customCategories[selfPkg] ?: AppCategory.TOOLS,
                isHidden = selfPkg in hiddenPackages,
                isPinned = selfPkg in pinnedPackages,
                isDock = selfPkg in dockPackages,
                isDistracting = false,
                installTimeMillis = 0L,
                isSystemApp = false,
                isUpdatedSystemApp = false,
            )
        }
        return seen.values.sortedBy { it.displayLabel.lowercase(Locale.US) }
    }

    fun isUninstallable(
        applicationInfo: ApplicationInfo?,
        packageName: String,
        selfPackageName: String,
    ): Boolean {
        if (packageName.isBlank() || packageName == selfPackageName || applicationInfo == null) return false
        val isSystem = (applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (applicationInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        return !isSystem || isUpdatedSystem
    }

    private fun inferCategory(pkg: String, label: String, appInfo: ApplicationInfo?): AppCategory {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.SOCIAL
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE,
                -> return AppCategory.MEDIA
                ApplicationInfo.CATEGORY_PRODUCTIVITY,
                ApplicationInfo.CATEGORY_NEWS,
                -> return AppCategory.STUDY_WORK
            }
        }
        val text = "$pkg $label".lowercase(Locale.US)
        return when {
            listOf("whatsapp", "instagram", "facebook", "snapchat", "telegram", "discord", "reddit", "twitter", "x.").any { it in text } ->
                AppCategory.SOCIAL
            listOf("youtube", "spotify", "netflix", "music", "video", "gallery", "photo", "camera", "twitch", "prime video").any { it in text } ->
                AppCategory.MEDIA
            listOf("docs", "sheets", "slides", "keep", "notion", "notes", "pdf", "classroom", "study", "school", "khan", "quizlet", "gmail", "mail", "calendar", "drive", "word", "excel").any { it in text } ->
                AppCategory.STUDY_WORK
            listOf("game", "bgmi", "pubg", "minecraft", "chess", "roblox", "clash", "freefire").any { it in text } ->
                AppCategory.GAMES
            listOf("settings", "play store", "phone", "dialer", "contacts", "messages", "clock", "files", "system").any { it in text } ->
                AppCategory.SYSTEM
            else -> AppCategory.TOOLS
        }
    }

    fun discoverIconPacks(context: Context): List<LauncherIconPackInfo> {
        val pm = context.packageManager
        val actions = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme",
        )
        val packs = LinkedHashMap<String, LauncherIconPackInfo>()
        actions.forEach { action ->
            val intent = Intent(action)
            val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
            resolved.forEach { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@forEach
                if (!packs.containsKey(pkg) && pkg != context.packageName) {
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                    packs[pkg] = LauncherIconPackInfo(packageName = pkg, label = label)
                }
            }
        }
        return packs.values.sortedBy { it.label.lowercase(Locale.US) }
    }

    fun loadAppIconBitmap(
        context: Context,
        entry: LauncherAppEntry,
        iconPackPackage: String,
        sizePx: Int = 128,
    ): Bitmap? {
        val cacheKey = "${iconPackPackage}|${entry.packageName}|${entry.activityClassName}"
        iconCache.get(cacheKey)?.let { return it }

        val drawable: Drawable? = tryResolveIconPackDrawable(context, entry, iconPackPackage)
            ?: runCatching {
                val pm = context.packageManager
                if (entry.activityClassName.isNotBlank()) {
                    pm.getActivityIcon(ComponentName(entry.packageName, entry.activityClassName))
                } else {
                    pm.getApplicationIcon(entry.packageName)
                }
            }.getOrNull()

        val bitmap = runCatching { drawable?.toBitmap(sizePx, sizePx) }.getOrNull()
        if (bitmap != null) {
            iconCache.put(cacheKey, bitmap)
        }
        return bitmap
    }

    private fun tryResolveIconPackDrawable(
        context: Context,
        entry: LauncherAppEntry,
        iconPackPackage: String,
    ): Drawable? {
        if (iconPackPackage.isBlank()) return null
        return runCatching {
            val res = context.packageManager.getResourcesForApplication(iconPackPackage)
            if (cachedIconPackPkg != iconPackPackage) {
                cachedAppFilterMap = parseAppFilterXml(res, iconPackPackage)
                cachedIconPackPkg = iconPackPackage
            }
            val componentKey = "ComponentInfo{${entry.packageName}/${entry.activityClassName}}"
            val drawableName = cachedAppFilterMap[componentKey]
                ?: cachedAppFilterMap[entry.packageName]
                ?: return null
            val resId = res.getIdentifier(drawableName, "drawable", iconPackPackage)
            if (resId != 0) res.getDrawable(resId, null) else null
        }.getOrNull()
    }

    private fun parseAppFilterXml(res: Resources, packPkg: String): Map<String, String> {
        val map = HashMap<String, String>()
        val xmlId = res.getIdentifier("appfilter", "xml", packPkg)
        if (xmlId == 0) return map
        runCatching {
            val parser = res.getXml(xmlId)
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (!comp.isNullOrBlank() && !drawable.isNullOrBlank()) {
                        map[comp] = drawable
                        val pkg = comp.removePrefix("ComponentInfo{").substringBefore('/')
                        if (pkg.isNotBlank() && !map.containsKey(pkg)) map[pkg] = drawable
                    }
                }
                eventType = parser.next()
            }
            parser.close()
        }
        return map
    }

    fun savePickedWallpaper(context: Context, uri: Uri, maxSizePx: Int = 1920): String {
        val copiedPath = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sampleSize = 1
            while (
                bounds.outWidth > 0 &&
                bounds.outHeight > 0 &&
                (bounds.outWidth / sampleSize > maxSizePx || bounds.outHeight / sampleSize > maxSizePx)
            ) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null
            val destFile = File(context.applicationContext.filesDir, CUSTOM_WALLPAPER_FILE)
            try {
                FileOutputStream(destFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                "file://${destFile.absolutePath}"
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
        if (!copiedPath.isNullOrBlank()) return copiedPath

        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        return uri.toString()
    }

    fun clearCustomWallpaperFile(context: Context) {
        runCatching {
            val destFile = File(context.applicationContext.filesDir, CUSTOM_WALLPAPER_FILE)
            if (destFile.exists()) destFile.delete()
        }
    }

    fun decodeWallpaperBitmap(context: Context, uriString: String, maxSizePx: Int = 1080): Bitmap? {
        if (uriString.isBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path ?: return@runCatching null
                val file = File(path)
                if (!file.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sampleSize = 1
                while (
                    bounds.outWidth > 0 &&
                    bounds.outHeight > 0 &&
                    (bounds.outWidth / sampleSize > maxSizePx || bounds.outHeight / sampleSize > maxSizePx)
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                return@runCatching BitmapFactory.decodeFile(path, decodeOpts)
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sampleSize = 1
            while (
                bounds.outWidth > 0 &&
                bounds.outHeight > 0 &&
                (bounds.outWidth / sampleSize > maxSizePx || bounds.outHeight / sampleSize > maxSizePx)
            ) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        }.getOrNull()
    }

    fun launchApp(
        context: Context,
        packageName: String,
        activityClassName: String = "",
        sourceView: android.view.View? = null,
        sourceBounds: android.graphics.Rect? = null,
    ): Boolean {
        return runCatching {
            val intent = if (packageName == context.packageName) {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(
                        context.packageName,
                        activityClassName.ifBlank { "com.example.MainActivity" },
                    )
                    putExtra(EXTRA_OPEN_MAIN_APP, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            } else if (activityClassName.isNotBlank()) {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(packageName, activityClassName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
            } else {
                context.packageManager.getLaunchIntentForPackage(packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ?: return false
            }
            val optionsBundle = if (sourceView != null && sourceBounds != null) {
                val w = sourceBounds.width().coerceAtLeast(1)
                val h = sourceBounds.height().coerceAtLeast(1)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        android.app.ActivityOptions.makeClipRevealAnimation(
                            sourceView,
                            sourceBounds.left,
                            sourceBounds.top,
                            w,
                            h,
                        ).toBundle()
                    } else {
                        android.app.ActivityOptions.makeScaleUpAnimation(
                            sourceView,
                            sourceBounds.left,
                            sourceBounds.top,
                            w,
                            h,
                        ).toBundle()
                    }
                }.getOrNull()
            } else {
                null
            }
            if (optionsBundle != null) {
                runCatching { context.startActivity(intent, optionsBundle) }
                    .onFailure { context.startActivity(intent) }
            } else {
                context.startActivity(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun openAppInfo(context: Context, packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun evictPackageIcon(packageName: String) {
        if (packageName.isBlank()) return
        val needle = "|$packageName|"
        iconCache.snapshot().keys.forEach { key ->
            if (key.contains(needle)) {
                iconCache.remove(key)
            }
        }
    }

    fun requestUninstall(context: Context, packageName: String): Boolean {
        if (packageName.isBlank() || packageName == context.packageName) {
            Toast.makeText(
                context,
                context.getString(R.string.launcher_uninstall_protected_error),
                Toast.LENGTH_SHORT,
            ).show()
            return false
        }
        return try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.launcher_uninstall_failed_error),
                Toast.LENGTH_SHORT,
            ).show()
            false
        }
    }

    fun registerPackageChangeReceiver(
        context: Context,
        onChanged: (removedPackage: String?) -> Unit,
    ): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action
                val pkg = intent?.data?.schemeSpecificPart
                val replacing = intent?.getBooleanExtra(Intent.EXTRA_REPLACING, false) == true
                if (!pkg.isNullOrBlank() &&
                    (
                        action == Intent.ACTION_PACKAGE_REMOVED ||
                            action == Intent.ACTION_PACKAGE_FULLY_REMOVED ||
                            action == Intent.ACTION_PACKAGE_REPLACED ||
                            action == Intent.ACTION_PACKAGE_CHANGED
                        )
                ) {
                    evictPackageIcon(pkg)
                }
                val removedPkg = if (
                    (action == Intent.ACTION_PACKAGE_REMOVED || action == Intent.ACTION_PACKAGE_FULLY_REMOVED) &&
                    !replacing &&
                    !pkg.isNullOrBlank()
                ) {
                    pkg
                } else {
                    null
                }
                onChanged(removedPkg)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        return receiver
    }

    private fun decodeList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }
}
