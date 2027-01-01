package com.example.launcher

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

enum class HomeLayoutPreset(val displayName: String, val shortBadge: String, val subtitle: String) {
    ORBITAL_GRAVITY(
        displayName = "Orbital Gravity",
        shortBadge = "ORBIT",
        subtitle = "Curving frosted capsules orbiting a live 3D VYOM Orb",
    ),
    SPATIAL_GLOBE(
        displayName = "3D App Globe",
        shortBadge = "GLOBE",
        subtitle = "Interactive 360° Fibonacci sphere of apps with true Z-depth & inertia",
    ),
    ATOMIC_ORBITS(
        displayName = "Atomic Orbits",
        shortBadge = "ATOMIC",
        subtitle = "Multi-plane 3D Keplerian orbital rings with orbiting micro-moons",
    ),
    STARK_HOLO_DECK(
        displayName = "Stark Holo Deck",
        shortBadge = "HOLO",
        subtitle = "Multi-Z holographic HUD layers with volumetric telemetry & live wings",
    ),
    NEURAL_BLADE(
        displayName = "Neural Blade",
        shortBadge = "BLADE",
        subtitle = "Precision telemetry spine, angled blades & thumb-arc Orb",
    ),
    CHRONO_HORIZON(
        displayName = "Chrono Horizon",
        shortBadge = "CHRONO",
        subtitle = "Circadian sky ribbon, routine stream & Horizon Orb",
    ),
    ZENITH_MONOLITH(
        displayName = "Zenith Monolith",
        shortBadge = "ZENITH",
        subtitle = "Architectural smoked obsidian slab & pure focus typography",
    ),
    TESSERACT_SPATIAL(
        displayName = "Tesseract Vault",
        shortBadge = "SPATIAL",
        subtitle = "3D perspective cube faces: Widgets · Orb Core · Vault Shield",
    ),
    CLASSIC_GRID(
        displayName = "Classic Grid",
        shortBadge = "GRID",
        subtitle = "Swipeable icon pages, folders & persistent bottom dock",
    ),
}

enum class BackdropAtmosphereMode(val displayName: String, val shortBadge: String, val subtitle: String) {
    NEURAL_STARFIELD(
        displayName = "Neural Starfield",
        shortBadge = "STARS",
        subtitle = "3D parallax starfield linked by glowing synaptic constellation filaments",
    ),
    CYBER_HORIZON_GRID(
        displayName = "Cyber Horizon Grid",
        shortBadge = "CYBER",
        subtitle = "True perspective 3D wireframe terrain & glowing horizon vanishing grid",
    ),
    OBSIDIAN_VOLUMETRIC(
        displayName = "Obsidian Light",
        shortBadge = "OBSIDIAN",
        subtitle = "Minimal obsidian space with tilt-reactive volumetric god-ray cones",
    ),
    DYNAMIC_AURORA(
        displayName = "Dynamic Aurora",
        shortBadge = "AURORA",
        subtitle = "Flowing volumetric aurora ribbons shifting with time, battery & Focus Guard",
    ),
}

enum class AppDrawerMode(val displayName: String, val subtitle: String) {
    COMMAND_DECK(
        displayName = "Command Deck",
        subtitle = "Glass categories, magnetic A–Z scrub rail & AI command bar",
    ),
    HOLO_SPHERE(
        displayName = "3D Holo Sphere",
        subtitle = "Spin your entire app library in 360° perspective with search zoom",
    ),
    DNA_HELIX(
        displayName = "3D DNA Helix",
        subtitle = "Twin twisting 3D helical strands carrying your apps through space",
    ),
    RADIAL_THUMB(
        displayName = "Radial Wheel",
        subtitle = "One-handed polar arc swept ergonomically around your thumb",
    ),
    TYPOGRAPHIC_GLASS(
        displayName = "Glass List",
        subtitle = "Bold zero-icon editorial blades with live unread badges",
    ),
    SWIPE_UP_GRID(
        displayName = "Instant Grid",
        subtitle = "Swipe-up app grid with fuzzy search",
    ),
    ALPHA_CATEGORIES(
        displayName = "A–Z & Tabs",
        subtitle = "Alphabet scrub rail & smart category tabs",
    ),
}

enum class DrawerSortOrder(val displayName: String, val shortBadge: String) {
    ALPHABETICAL("A–Z", "A–Z"),
    MOST_USED("Most Used", "TOP"),
    RECENT_INSTALL("Recent", "NEW"),
}

enum class LauncherIconShape(val displayName: String) {
    SQUIRCLE("Squircle"),
    CIRCLE("Circle"),
    ROUNDED_SQUARE("Rounded Square"),
    PILL("Pill"),
    HEXAGON("Hexagon"),
}

enum class LauncherClockStyle(val displayName: String) {
    HOLOGRAPHIC_CURVE("Holographic Curve"),
    TELEMETRY_MONO("Telemetry Mono"),
    ARCHITECTURAL_SANS("Architectural Sans"),
}

enum class OrbitLoopShape(val displayName: String) {
    CIRCLE("Circle"),
    ELLIPSE("Ellipse"),
    ROUNDED_SQUARE("Rounded Square"),
    DIAMOND("Diamond"),
    HEXAGON("Hexagon"),
}

enum class OrbitExtraLoopsStyle(val displayName: String, val subtitle: String) {
    CONCENTRIC_TELEMETRY(
        displayName = "Concentric Telemetry",
        subtitle = "Breathing inner pulse ring & dashed outer guide",
    ),
    RADAR_TICKS(
        displayName = "Radar & Arcs",
        subtitle = "Degree tick ring inside & segmented outer HUD arcs",
    ),
    DUAL_PHOTON_NODES(
        displayName = "Dual Hairline & Nodes",
        subtitle = "Thin twin rings with counter-moving light nodes",
    ),
    NONE(
        displayName = "Clean Single Loop",
        subtitle = "Only the primary app orbit ring",
    ),
}

enum class OrbitPhysicsMode(val displayName: String, val shortBadge: String, val subtitle: String) {
    WATCH_DIAL(
        displayName = "Watch-Dial Spin",
        shortBadge = "DIAL",
        subtitle = "Rotary drag with angular inertia, momentum & apex haptics",
    ),
    ZERO_GRAVITY_TILT(
        displayName = "Zero-Gravity Tilt",
        shortBadge = "GRAVITY",
        subtitle = "Elastic floating nodes magnetically reacting to gyro tilt",
    ),
    DUAL_RING_GALAXY(
        displayName = "Dual-Ring Galaxy",
        shortBadge = "GALAXY",
        subtitle = "Concentric twin orbits for primary apps and action satellites",
    ),
    REACTIVE_PULSE(
        displayName = "Reactive Shockwaves",
        shortBadge = "PULSE",
        subtitle = "Radial acoustic shockwaves emanating from touch & motion",
    ),
}

enum class LauncherConstellation(val displayName: String, val shortBadge: String, val subtitle: String) {
    ALL_APPS(
        displayName = "All Orbit",
        shortBadge = "ALL",
        subtitle = "Your default custom pinned orbit constellation",
    ),
    WORK_STUDY(
        displayName = "Work & Study",
        shortBadge = "STUDY",
        subtitle = "Productivity, docs, notes, calendar, and task apps",
    ),
    MUSIC_MEDIA(
        displayName = "Music & Media",
        shortBadge = "MEDIA",
        subtitle = "Streaming, audio, video, camera, and gallery apps",
    ),
    COMMUTE(
        displayName = "Commute & Travel",
        shortBadge = "COMMUTE",
        subtitle = "Maps, navigation, transit, calls, and quick messaging",
    ),
    NIGHT_REST(
        displayName = "Night & Rest",
        shortBadge = "REST",
        subtitle = "Clock, alarms, meditation, reading, and battery health",
    ),
}

data class AppIntentSatellite(
    val id: String,
    val label: String,
    val iconSymbol: String,
    val actionType: String = "LAUNCH",
    val intentAction: String? = null,
    val searchQuery: String? = null,
    val extraUri: String? = null,
)

const val MAX_ORBIT_APPS = 15

enum class AppCategory(val label: String) {
    ALL("All"),
    STUDY_WORK("Study & Work"),
    SOCIAL("Social"),
    MEDIA("Media"),
    TOOLS("Tools"),
    GAMES("Games"),
    SYSTEM("System"),
}

enum class LauncherGestureSlot(val displayName: String) {
    SWIPE_UP("Swipe Up"),
    SWIPE_DOWN("Swipe Down"),
    DOUBLE_TAP("Double Tap"),
    SWIPE_LEFT("Swipe Left"),
    SWIPE_RIGHT("Swipe Right"),
}

enum class LauncherGestureAction(val label: String) {
    NONE("None"),
    OPEN_DRAWER("Open App Drawer"),
    OPEN_SEARCH("Open App Search"),
    OPEN_VOICE_ORB("Launch Voice Orb"),
    EXPAND_NOTIFICATIONS("Expand Notifications"),
    LOCK_SCREEN("Lock Screen"),
    OPEN_HIDDEN_VAULT("Open Private Space"),
    OPEN_SETTINGS("Open Launcher Settings"),
    OPEN_STUDY_GUARD("Open Study Guard"),
    OPEN_CHAT_SPACE("Open Chat Space"),
    TOGGLE_DECOY_MODE("Toggle Decoy Guest Mode"),
}

enum class UsageBucket {
    MORNING,    // 05:00 – 11:59
    AFTERNOON,  // 12:00 – 16:59
    EVENING,    // 17:00 – 21:59
    NIGHT;      // 22:00 – 04:59

    companion object {
        fun current(calendar: Calendar = Calendar.getInstance()): UsageBucket =
            fromHour(calendar.get(Calendar.HOUR_OF_DAY))

        fun fromHour(hourOfDay: Int): UsageBucket = when (hourOfDay) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> NIGHT
        }
    }

    fun launchSatellite(context: android.content.Context, app: LauncherAppEntry, satellite: AppIntentSatellite): Boolean {
        return runCatching {
            val intent: android.content.Intent = when (satellite.actionType) {
                "CAMERA_FRONT" -> android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
                    putExtra("android.intent.extras.CAMERA_FACING", 1)
                    putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                }
                "CAMERA_VIDEO" -> android.content.Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE)
                "APP_INFO" -> android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.parse("package:${app.packageName}")
                }
                "APP_SHARE" -> android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, "Check out ${app.displayLabel}: https://play.google.com/store/apps/details?id=${app.packageName}")
                }
                "INTENT_ACTION" -> android.content.Intent(satellite.intentAction ?: android.content.Intent.ACTION_VIEW).apply {
                    if (!satellite.extraUri.isNullOrBlank()) {
                        data = android.net.Uri.parse(satellite.extraUri)
                    }
                    if (app.packageName.isNotEmpty()) {
                        setPackage(app.packageName)
                    }
                }
                "INTENT_EXTRA" -> android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    if (!satellite.extraUri.isNullOrBlank()) {
                        data = android.net.Uri.parse(satellite.extraUri)
                    }
                    if (app.packageName.isNotEmpty()) {
                        setPackage(app.packageName)
                    }
                }
                "SEARCH" -> android.content.Intent(android.content.Intent.ACTION_WEB_SEARCH).apply {
                    putExtra("query", "${app.displayLabel} ")
                }
                else -> context.packageManager.getLaunchIntentForPackage(app.packageName) ?: android.content.Intent(android.content.Intent.ACTION_MAIN)
            }
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}

data class LauncherAppEntry(
    val packageName: String,
    val activityClassName: String,
    val label: String,
    val customLabel: String = "",
    val category: AppCategory = AppCategory.TOOLS,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val isDock: Boolean = false,
    val isDistracting: Boolean = false,
    val installTimeMillis: Long = 0L,
    val isSystemApp: Boolean = false,
    val isUpdatedSystemApp: Boolean = false,
) {
    val displayLabel: String
        get() = customLabel.trim().ifEmpty { label }

    val sortLetter: String
        get() {
            val first = displayLabel.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (first in 'A'..'Z') first.toString() else "#"
        }

    fun canUninstall(selfPackageName: String): Boolean =
        packageName.isNotBlank() &&
            packageName != selfPackageName &&
            (!isSystemApp || isUpdatedSystemApp)
}

data class LauncherFolder(
    val id: String,
    val title: String,
    val packageNames: List<String> = emptyList(),
)

data class LauncherIconPackInfo(
    val packageName: String,
    val label: String,
)

data class LauncherConfig(
    val layoutPreset: HomeLayoutPreset = HomeLayoutPreset.ORBITAL_GRAVITY,
    val drawerMode: AppDrawerMode = AppDrawerMode.COMMAND_DECK,
    val drawerSortOrder: DrawerSortOrder = DrawerSortOrder.ALPHABETICAL,
    val clockStyle: LauncherClockStyle = LauncherClockStyle.HOLOGRAPHIC_CURVE,
    val gyroDepthMultiplier: Float = 1.0f,
    val glassOpacity: Float = 0.68f,
    val portalAnimationsEnabled: Boolean = true,
    val leftHandedMode: Boolean = false,
    val gridColumns: Int = 4,
    val gridRows: Int = 5,
    val dockCapacity: Int = 5,
    val showLabels: Boolean = true,
    val iconScale: Float = 1.0f,
    val wallpaperDimPercent: Int = 52,
    val wallpaperBlurDp: Int = 0,
    val customWallpaperUri: String = "",
    val searchBarAtBottom: Boolean = true,
    val autoOpenSearchKeyboard: Boolean = false,
    val selectedIconPackPackage: String = "",
    val showNotificationDots: Boolean = true,
    val showUnreadCounts: Boolean = true,
    val showAiSuggestions: Boolean = true,
    val focusShieldEnabled: Boolean = true,
    val vaultBiometricEnabled: Boolean = true,
    val vaultSecretPhrase: String = "vault",
    val orbitLoopShape: OrbitLoopShape = OrbitLoopShape.CIRCLE,
    val orbitExtraLoopsStyle: OrbitExtraLoopsStyle = OrbitExtraLoopsStyle.CONCENTRIC_TELEMETRY,
    val orbitRotationPaused: Boolean = false,
    val orbitPhysicsMode: OrbitPhysicsMode = OrbitPhysicsMode.WATCH_DIAL,
    val backdropAtmosphere: BackdropAtmosphereMode = BackdropAtmosphereMode.NEURAL_STARFIELD,
    val activeConstellation: LauncherConstellation = LauncherConstellation.ALL_APPS,
    val autoConstellationEnabled: Boolean = true,
    val touchShockwavesEnabled: Boolean = true,
    val warpLaunchEnabled: Boolean = true,
    val intentSatellitesEnabled: Boolean = true,
    val notificationSparksEnabled: Boolean = true,
    val spacetimeWarpEnabled: Boolean = true,
    val notificationCometsEnabled: Boolean = true,
    val focusDomeEnabled: Boolean = true,
    val aiContextDockEnabled: Boolean = true,
    val iconShape: LauncherIconShape = LauncherIconShape.SQUIRCLE,
    val neonFramesEnabled: Boolean = true,
    val commandHaloEnabled: Boolean = true,
    val gestures: Map<LauncherGestureSlot, LauncherGestureAction> = defaultGestures(),
) {
    fun actionFor(slot: LauncherGestureSlot): LauncherGestureAction =
        gestures[slot] ?: defaultGestures()[slot] ?: LauncherGestureAction.NONE

    companion object {
        fun defaultGestures(): Map<LauncherGestureSlot, LauncherGestureAction> = linkedMapOf(
            LauncherGestureSlot.SWIPE_UP to LauncherGestureAction.OPEN_DRAWER,
            LauncherGestureSlot.SWIPE_DOWN to LauncherGestureAction.EXPAND_NOTIFICATIONS,
            LauncherGestureSlot.DOUBLE_TAP to LauncherGestureAction.LOCK_SCREEN,
            LauncherGestureSlot.SWIPE_LEFT to LauncherGestureAction.OPEN_STUDY_GUARD,
            LauncherGestureSlot.SWIPE_RIGHT to LauncherGestureAction.OPEN_CHAT_SPACE,
        )
    }
}

data class AppUsageStat(
    val lastLaunchMillis: Long = 0L,
    val totalCount: Int = 0,
    val bucketCounts: Map<UsageBucket, Int> = emptyMap(),
) {
    fun scoreFor(bucket: UsageBucket, nowMillis: Long): Double {
        val bucketCount = bucketCounts[bucket] ?: 0
        val hoursSinceLast = if (lastLaunchMillis > 0L) {
            ((nowMillis - lastLaunchMillis).coerceAtLeast(0L)).toDouble() / 3_600_000.0
        } else {
            999.0
        }
        val recencyBoost = 10.0 / (1.0 + hoursSinceLast * 0.25)
        return bucketCount * 3.0 + totalCount * 0.35 + recencyBoost
    }
}

object LauncherSuggestionScorer {
    fun rankApps(
        apps: List<LauncherAppEntry>,
        stats: Map<String, AppUsageStat>,
        currentBucket: UsageBucket,
        nowMillis: Long,
        limit: Int = 5,
        focusActive: Boolean = false,
        focusShieldEnabled: Boolean = true,
    ): List<LauncherAppEntry> {
        if (apps.isEmpty()) return emptyList()
        val eligible = apps.filter { app ->
            !app.isHidden && !(focusActive && focusShieldEnabled && app.isDistracting)
        }
        val scored = eligible.mapNotNull { app ->
            val st = stats[app.packageName] ?: return@mapNotNull null
            if (st.totalCount <= 0) return@mapNotNull null
            app to st.scoreFor(currentBucket, nowMillis)
        }.sortedByDescending { it.second }
            .map { it.first }
        return if (scored.size >= limit) {
            scored.take(limit)
        } else {
            val used = scored.map { it.packageName }.toSet()
            val fallback = eligible.filter { it.isPinned || it.isDock }
                .filterNot { it.packageName in used }
            (scored + fallback).take(limit)
        }
    }
}

data class LauncherBackupPayload(
    val schemaVersion: Int = 1,
    val config: LauncherConfig,
    val pinnedPackages: List<String>,
    val orbitPackages: List<String> = emptyList(),
    val dockPackages: List<String>,
    val hiddenPackages: Set<String>,
    val customLabels: Map<String, String>,
    val customCategories: Map<String, AppCategory>,
    val folders: List<LauncherFolder>,
)

object LauncherBackupCodec {
    fun encodeConfig(config: LauncherConfig): JSONObject = JSONObject().apply {
        put("layoutPreset", config.layoutPreset.name)
        put("drawerMode", config.drawerMode.name)
        put("drawerSortOrder", config.drawerSortOrder.name)
        put("clockStyle", config.clockStyle.name)
        put("gyroDepthMultiplier", config.gyroDepthMultiplier.coerceIn(0f, 1.8f).toDouble())
        put("glassOpacity", config.glassOpacity.coerceIn(0.30f, 0.95f).toDouble())
        put("portalAnimationsEnabled", config.portalAnimationsEnabled)
        put("leftHandedMode", config.leftHandedMode)
        put("gridColumns", config.gridColumns.coerceIn(3, 6))
        put("gridRows", config.gridRows.coerceIn(4, 7))
        put("dockCapacity", config.dockCapacity.coerceIn(3, 5))
        put("showLabels", config.showLabels)
        put("iconScale", config.iconScale.coerceIn(0.75f, 1.35f).toDouble())
        put("wallpaperDimPercent", config.wallpaperDimPercent.coerceIn(0, 90))
        put("wallpaperBlurDp", config.wallpaperBlurDp.coerceIn(0, 24))
        put("customWallpaperUri", config.customWallpaperUri)
        put("searchBarAtBottom", config.searchBarAtBottom)
        put("autoOpenSearchKeyboard", config.autoOpenSearchKeyboard)
        put("selectedIconPackPackage", config.selectedIconPackPackage)
        put("showNotificationDots", config.showNotificationDots)
        put("showUnreadCounts", config.showUnreadCounts)
        put("showAiSuggestions", config.showAiSuggestions)
        put("focusShieldEnabled", config.focusShieldEnabled)
        put("vaultBiometricEnabled", config.vaultBiometricEnabled)
        put("vaultSecretPhrase", config.vaultSecretPhrase.trim().ifEmpty { "vault" })
        put("orbitLoopShape", config.orbitLoopShape.name)
        put("orbitExtraLoopsStyle", config.orbitExtraLoopsStyle.name)
        put("orbitRotationPaused", config.orbitRotationPaused)
        put("orbitPhysicsMode", config.orbitPhysicsMode.name)
        put("backdropAtmosphere", config.backdropAtmosphere.name)
        put("activeConstellation", config.activeConstellation.name)
        put("autoConstellationEnabled", config.autoConstellationEnabled)
        put("touchShockwavesEnabled", config.touchShockwavesEnabled)
        put("warpLaunchEnabled", config.warpLaunchEnabled)
        put("intentSatellitesEnabled", config.intentSatellitesEnabled)
        put("notificationSparksEnabled", config.notificationSparksEnabled)
        put("spacetimeWarpEnabled", config.spacetimeWarpEnabled)
        put("notificationCometsEnabled", config.notificationCometsEnabled)
        put("focusDomeEnabled", config.focusDomeEnabled)
        put("aiContextDockEnabled", config.aiContextDockEnabled)
        put("iconShape", config.iconShape.name)
        put("neonFramesEnabled", config.neonFramesEnabled)
        put("commandHaloEnabled", config.commandHaloEnabled)
        put("gestures", JSONObject().apply {
            LauncherGestureSlot.entries.forEach { slot ->
                put(slot.name, config.actionFor(slot).name)
            }
        })
    }

    fun decodeLayoutPreset(raw: String?): HomeLayoutPreset = when (raw?.trim()) {
        "MINIMAL_AI" -> HomeLayoutPreset.ORBITAL_GRAVITY
        "TEXT_LIST" -> HomeLayoutPreset.ZENITH_MONOLITH
        "HYBRID_DASHBOARD" -> HomeLayoutPreset.TESSERACT_SPATIAL
        else -> runCatching { HomeLayoutPreset.valueOf(raw.orEmpty()) }
            .getOrDefault(HomeLayoutPreset.ORBITAL_GRAVITY)
    }

    fun decodeDrawerMode(raw: String?): AppDrawerMode = when (raw?.trim()) {
        "VOICE_COMMAND_GRID" -> AppDrawerMode.COMMAND_DECK
        else -> runCatching { AppDrawerMode.valueOf(raw.orEmpty()) }
            .getOrDefault(AppDrawerMode.COMMAND_DECK)
    }

    fun decodeConfig(obj: JSONObject?): LauncherConfig {
        if (obj == null) return LauncherConfig()
        val defaults = LauncherConfig.defaultGestures()
        val gObj = obj.optJSONObject("gestures")
        val gestures = LauncherGestureSlot.entries.associateWith { slot ->
            val raw = gObj?.optString(slot.name).orEmpty()
            runCatching { LauncherGestureAction.valueOf(raw) }.getOrNull()
                ?: defaults[slot]
                ?: LauncherGestureAction.NONE
        }
        return LauncherConfig(
            layoutPreset = decodeLayoutPreset(obj.optString("layoutPreset", HomeLayoutPreset.ORBITAL_GRAVITY.name)),
            drawerMode = decodeDrawerMode(obj.optString("drawerMode", AppDrawerMode.COMMAND_DECK.name)),
            drawerSortOrder = runCatching {
                DrawerSortOrder.valueOf(obj.optString("drawerSortOrder", DrawerSortOrder.ALPHABETICAL.name))
            }.getOrDefault(DrawerSortOrder.ALPHABETICAL),
            clockStyle = runCatching {
                LauncherClockStyle.valueOf(obj.optString("clockStyle", LauncherClockStyle.HOLOGRAPHIC_CURVE.name))
            }.getOrDefault(LauncherClockStyle.HOLOGRAPHIC_CURVE),
            gyroDepthMultiplier = obj.optDouble("gyroDepthMultiplier", 1.0).toFloat().coerceIn(0f, 1.8f),
            glassOpacity = obj.optDouble("glassOpacity", 0.68).toFloat().coerceIn(0.30f, 0.95f),
            portalAnimationsEnabled = obj.optBoolean("portalAnimationsEnabled", true),
            leftHandedMode = obj.optBoolean("leftHandedMode", false),
            gridColumns = obj.optInt("gridColumns", 4).coerceIn(3, 6),
            gridRows = obj.optInt("gridRows", 5).coerceIn(4, 7),
            dockCapacity = obj.optInt("dockCapacity", 5).coerceIn(3, 5),
            showLabels = obj.optBoolean("showLabels", true),
            iconScale = obj.optDouble("iconScale", 1.0).toFloat().coerceIn(0.75f, 1.35f),
            wallpaperDimPercent = obj.optInt("wallpaperDimPercent", 52).coerceIn(0, 90),
            wallpaperBlurDp = obj.optInt("wallpaperBlurDp", 0).coerceIn(0, 24),
            customWallpaperUri = obj.optString("customWallpaperUri", ""),
            searchBarAtBottom = obj.optBoolean("searchBarAtBottom", true),
            autoOpenSearchKeyboard = obj.optBoolean("autoOpenSearchKeyboard", false),
            selectedIconPackPackage = obj.optString("selectedIconPackPackage", ""),
            showNotificationDots = obj.optBoolean("showNotificationDots", true),
            showUnreadCounts = obj.optBoolean("showUnreadCounts", true),
            showAiSuggestions = obj.optBoolean("showAiSuggestions", true),
            focusShieldEnabled = obj.optBoolean("focusShieldEnabled", true),
            vaultBiometricEnabled = obj.optBoolean("vaultBiometricEnabled", true),
            vaultSecretPhrase = obj.optString("vaultSecretPhrase", "vault").trim().ifEmpty { "vault" },
            orbitLoopShape = runCatching {
                OrbitLoopShape.valueOf(obj.optString("orbitLoopShape", OrbitLoopShape.CIRCLE.name))
            }.getOrDefault(OrbitLoopShape.CIRCLE),
            orbitExtraLoopsStyle = runCatching {
                OrbitExtraLoopsStyle.valueOf(obj.optString("orbitExtraLoopsStyle", OrbitExtraLoopsStyle.CONCENTRIC_TELEMETRY.name))
            }.getOrDefault(OrbitExtraLoopsStyle.CONCENTRIC_TELEMETRY),
            orbitRotationPaused = obj.optBoolean("orbitRotationPaused", false),
            orbitPhysicsMode = runCatching {
                OrbitPhysicsMode.valueOf(obj.optString("orbitPhysicsMode", OrbitPhysicsMode.WATCH_DIAL.name))
            }.getOrDefault(OrbitPhysicsMode.WATCH_DIAL),
            backdropAtmosphere = runCatching {
                BackdropAtmosphereMode.valueOf(obj.optString("backdropAtmosphere", BackdropAtmosphereMode.NEURAL_STARFIELD.name))
            }.getOrDefault(BackdropAtmosphereMode.NEURAL_STARFIELD),
            activeConstellation = runCatching {
                LauncherConstellation.valueOf(obj.optString("activeConstellation", LauncherConstellation.ALL_APPS.name))
            }.getOrDefault(LauncherConstellation.ALL_APPS),
            autoConstellationEnabled = obj.optBoolean("autoConstellationEnabled", true),
            touchShockwavesEnabled = obj.optBoolean("touchShockwavesEnabled", true),
            warpLaunchEnabled = obj.optBoolean("warpLaunchEnabled", true),
            intentSatellitesEnabled = obj.optBoolean("intentSatellitesEnabled", true),
            notificationSparksEnabled = obj.optBoolean("notificationSparksEnabled", true),
            spacetimeWarpEnabled = obj.optBoolean("spacetimeWarpEnabled", true),
            notificationCometsEnabled = obj.optBoolean("notificationCometsEnabled", true),
            focusDomeEnabled = obj.optBoolean("focusDomeEnabled", true),
            aiContextDockEnabled = obj.optBoolean("aiContextDockEnabled", true),
            iconShape = runCatching {
                LauncherIconShape.valueOf(obj.optString("iconShape", LauncherIconShape.SQUIRCLE.name))
            }.getOrDefault(LauncherIconShape.SQUIRCLE),
            neonFramesEnabled = obj.optBoolean("neonFramesEnabled", true),
            commandHaloEnabled = obj.optBoolean("commandHaloEnabled", true),
            gestures = gestures,
        )
    }

    fun encodeBackup(payload: LauncherBackupPayload): String = JSONObject().apply {
        put("schemaVersion", payload.schemaVersion)
        put("config", encodeConfig(payload.config))
        put("pinnedPackages", JSONArray(payload.pinnedPackages))
        put("orbitPackages", JSONArray(payload.orbitPackages.take(MAX_ORBIT_APPS)))
        put("dockPackages", JSONArray(payload.dockPackages))
        put("hiddenPackages", JSONArray(payload.hiddenPackages.sorted()))
        put("customLabels", JSONObject().apply {
            payload.customLabels.forEach { (k, v) -> put(k, v) }
        })
        put("customCategories", JSONObject().apply {
            payload.customCategories.forEach { (k, v) -> put(k, v.name) }
        })
        put("folders", JSONArray().apply {
            payload.folders.forEach { folder ->
                put(JSONObject().apply {
                    put("id", folder.id)
                    put("title", folder.title)
                    put("packageNames", JSONArray(folder.packageNames))
                })
            }
        })
    }.toString(2)

    fun decodeBackup(rawJson: String): LauncherBackupPayload? = runCatching {
        val root = JSONObject(rawJson)
        val config = decodeConfig(root.optJSONObject("config"))
        val pinned = readStringList(root.optJSONArray("pinnedPackages"))
        val orbit = readStringList(root.optJSONArray("orbitPackages")).take(MAX_ORBIT_APPS)
        val dock = readStringList(root.optJSONArray("dockPackages"))
        val hidden = readStringList(root.optJSONArray("hiddenPackages")).toSet()
        val labelsObj = root.optJSONObject("customLabels")
        val labels = buildMap {
            labelsObj?.keys()?.forEach { key ->
                val value = labelsObj.optString(key).trim()
                if (value.isNotEmpty()) put(key, value)
            }
        }
        val catsObj = root.optJSONObject("customCategories")
        val categories = buildMap {
            catsObj?.keys()?.forEach { key ->
                val value = runCatching { AppCategory.valueOf(catsObj.optString(key)) }.getOrNull()
                if (value != null && value != AppCategory.ALL) put(key, value)
            }
        }
        val foldersArr = root.optJSONArray("folders")
        val folders = buildList {
            if (foldersArr != null) {
                for (i in 0 until foldersArr.length()) {
                    val obj = foldersArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim().ifEmpty { "folder_$i" }
                    val title = obj.optString("title").trim().ifEmpty { "Folder" }
                    add(LauncherFolder(id = id, title = title, packageNames = readStringList(obj.optJSONArray("packageNames"))))
                }
            }
        }
        LauncherBackupPayload(
            schemaVersion = root.optInt("schemaVersion", 1),
            config = config,
            pinnedPackages = pinned,
            orbitPackages = orbit,
            dockPackages = dock,
            hiddenPackages = hidden,
            customLabels = labels,
            customCategories = categories,
            folders = folders,
        )
    }.getOrNull()

    fun encodeUsageStats(stats: Map<String, AppUsageStat>): String = JSONObject().apply {
        stats.forEach { (pkg, stat) ->
            put(pkg, JSONObject().apply {
                put("last", stat.lastLaunchMillis)
                put("total", stat.totalCount)
                put("buckets", JSONObject().apply {
                    stat.bucketCounts.forEach { (b, count) -> put(b.name, count) }
                })
            })
        }
    }.toString()

    fun decodeUsageStats(rawJson: String?): Map<String, AppUsageStat> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(rawJson)
            buildMap {
                root.keys().forEach { pkg ->
                    val obj = root.optJSONObject(pkg) ?: return@forEach
                    val bObj = obj.optJSONObject("buckets")
                    val buckets = buildMap {
                        bObj?.keys()?.forEach { name ->
                            val b = runCatching { UsageBucket.valueOf(name) }.getOrNull() ?: return@forEach
                            put(b, bObj.optInt(name, 0).coerceAtLeast(0))
                        }
                    }
                    put(
                        pkg,
                        AppUsageStat(
                            lastLaunchMillis = obj.optLong("last", 0L),
                            totalCount = obj.optInt("total", 0).coerceAtLeast(0),
                            bucketCounts = buckets,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun fuzzyMatches(query: String, candidate: String): Boolean {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return true
        val c = candidate.lowercase(Locale.US)
        if (c.contains(q)) return true
        var qi = 0
        for (ch in c) {
            if (ch == q[qi]) {
                qi++
                if (qi == q.length) return true
            }
        }
        return false
    }

    private fun readStringList(arr: JSONArray?): List<String> = buildList {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }
}

object AppIntentSatelliteEngine {
    fun resolveSatellites(app: LauncherAppEntry): List<AppIntentSatellite> {
        val pkg = app.packageName.lowercase(Locale.US)
        val label = app.displayLabel.lowercase(Locale.US)
        return when {
            pkg.contains("youtube") || label.contains("youtube") -> listOf(
                AppIntentSatellite("yt_search", "Search", "search", actionType = "SEARCH", searchQuery = ""),
                AppIntentSatellite("yt_subs", "Subscribed", "video", actionType = "INTENT_EXTRA", extraUri = "https://www.youtube.com/feed/subscriptions"),
            )
            pkg.contains("whatsapp") || label.contains("whatsapp") -> listOf(
                AppIntentSatellite("wa_chat", "Chat", "chat", actionType = "INTENT_ACTION", intentAction = "android.intent.action.VIEW"),
                AppIntentSatellite("wa_status", "Status", "history", actionType = "LAUNCH"),
            )
            pkg.contains("camera") || label.contains("camera") -> listOf(
                AppIntentSatellite("cam_selfie", "Selfie", "selfie", actionType = "CAMERA_FRONT"),
                AppIntentSatellite("cam_video", "Video", "video", actionType = "CAMERA_VIDEO"),
            )
            pkg.contains("spotify") || label.contains("spotify") -> listOf(
                AppIntentSatellite("spot_search", "Search", "search", actionType = "SEARCH"),
                AppIntentSatellite("spot_liked", "Liked", "heart", actionType = "INTENT_EXTRA", extraUri = "spotify:collection:tracks"),
            )
            pkg.contains("chrome") || pkg.contains("browser") || label.contains("browser") -> listOf(
                AppIntentSatellite("brw_search", "Search", "search", actionType = "SEARCH"),
                AppIntentSatellite("brw_tab", "New Tab", "tab", actionType = "INTENT_ACTION", intentAction = "android.intent.action.VIEW"),
            )
            pkg.contains("deskclock") || pkg.contains("clock") || label.contains("clock") -> listOf(
                AppIntentSatellite("clk_alarm", "Alarm", "alarm", actionType = "INTENT_ACTION", intentAction = "android.intent.action.SET_ALARM"),
                AppIntentSatellite("clk_timer", "Timer", "timer", actionType = "INTENT_ACTION", intentAction = "android.intent.action.SET_TIMER"),
            )
            pkg.contains("maps") || label.contains("maps") -> listOf(
                AppIntentSatellite("map_home", "Directions", "navigation", actionType = "INTENT_EXTRA", extraUri = "geo:0,0?q="),
                AppIntentSatellite("map_explore", "Nearby", "explore", actionType = "INTENT_EXTRA", extraUri = "geo:0,0?q=restaurants"),
            )
            pkg.contains("dialer") || pkg.contains("phone") || label.contains("phone") -> listOf(
                AppIntentSatellite("ph_dial", "Keypad", "dialpad", actionType = "INTENT_ACTION", intentAction = "android.intent.action.DIAL"),
                AppIntentSatellite("ph_recents", "Recent", "call", actionType = "INTENT_ACTION", intentAction = "android.intent.action.VIEW"),
            )
            pkg.contains("gm") || pkg.contains("email") || pkg.contains("mail") || label.contains("mail") -> listOf(
                AppIntentSatellite("mail_compose", "Compose", "edit", actionType = "INTENT_ACTION", intentAction = "android.intent.action.SEND"),
            )
            else -> listOf(
                AppIntentSatellite("gen_info", "App Info", "info", actionType = "APP_INFO"),
                AppIntentSatellite("gen_share", "Share", "share", actionType = "APP_SHARE"),
            )
        }
    }
}
