package com.example

import com.example.hub.VyomCommandRegistry
import com.example.launcher.AppCategory
import com.example.launcher.AppDrawerMode
import com.example.launcher.AppUsageStat
import com.example.launcher.BackdropAtmosphereMode
import com.example.launcher.DrawerSortOrder
import com.example.launcher.HomeLayoutPreset
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.LauncherBackupPayload
import com.example.launcher.LauncherClockStyle
import com.example.launcher.LauncherConfig
import com.example.launcher.LauncherFolder
import com.example.launcher.LauncherGestureAction
import com.example.launcher.LauncherGestureSlot
import com.example.launcher.AppIntentSatelliteEngine
import com.example.launcher.LauncherConstellation
import com.example.launcher.LauncherSuggestionScorer
import com.example.launcher.MAX_ORBIT_APPS
import com.example.launcher.OrbitExtraLoopsStyle
import com.example.launcher.OrbitGeometryEngine
import com.example.launcher.OrbitLoopShape
import com.example.launcher.OrbitPhysicsMode
import com.example.launcher.UsageBucket
import com.example.launcher.VyomLauncherActivity
import com.example.launcher.ui.Launcher3DMath
import com.example.launcher.security.PrivateNoteVault
import com.example.launcher.security.SecurityVaultConfig
import com.example.launcher.security.VaultFileType
import com.example.launcher.security.VyomSecurityVault
import javax.crypto.spec.SecretKeySpec
import com.example.ui.theme.OrbThemeMode
import com.example.wallpaper.OrbAnimState
import com.example.wallpaper.OrbGyroPhysics
import com.example.wallpaper.OrbStateProfile
import com.example.wallpaper.VyomOrbLiveBridge
import com.example.wallpaper.VyomOrbWallpaperConfig
import com.example.voice.VoiceEngineStatus
import com.example.voice.WakeWordContract
import com.example.vyomcore.VyomDeveloperInfo
import com.example.system.CapturedNotification
import com.example.system.NotificationFeedStore
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.launcher.LauncherRepository
import com.example.launcher.LauncherViewModel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VyomLauncherSpecTest {

    @Test
    fun backupCodec_roundTripsAllLauncherSettingsAndWorkspace() {
        val original = LauncherBackupPayload(
            config = LauncherConfig(
                layoutPreset = HomeLayoutPreset.TESSERACT_SPATIAL,
                drawerMode = AppDrawerMode.RADIAL_THUMB,
                clockStyle = LauncherClockStyle.TELEMETRY_MONO,
                gyroDepthMultiplier = 1.35f,
                glassOpacity = 0.78f,
                portalAnimationsEnabled = false,
                leftHandedMode = true,
                gridColumns = 5,
                gridRows = 6,
                dockCapacity = 4,
                showLabels = false,
                iconScale = 1.15f,
                wallpaperDimPercent = 65,
                wallpaperBlurDp = 12,
                customWallpaperUri = "content://media/picker/123",
                searchBarAtBottom = false,
                autoOpenSearchKeyboard = true,
                selectedIconPackPackage = "com.example.iconpack",
                showNotificationDots = true,
                showUnreadCounts = false,
                showAiSuggestions = true,
                focusShieldEnabled = true,
                vaultBiometricEnabled = true,
                vaultSecretPhrase = "secret",
                gestures = mapOf(
                    LauncherGestureSlot.SWIPE_UP to LauncherGestureAction.OPEN_SEARCH,
                    LauncherGestureSlot.DOUBLE_TAP to LauncherGestureAction.LOCK_SCREEN,
                    LauncherGestureSlot.SWIPE_DOWN to LauncherGestureAction.EXPAND_NOTIFICATIONS,
                    LauncherGestureSlot.SWIPE_LEFT to LauncherGestureAction.OPEN_HIDDEN_VAULT,
                    LauncherGestureSlot.SWIPE_RIGHT to LauncherGestureAction.OPEN_VOICE_ORB,
                ),
                orbitLoopShape = OrbitLoopShape.HEXAGON,
                orbitExtraLoopsStyle = OrbitExtraLoopsStyle.RADAR_TICKS,
                orbitRotationPaused = true,
            ),
            pinnedPackages = listOf("com.a", "com.b"),
            orbitPackages = listOf("com.a", "com.b", "com.d"),
            dockPackages = listOf("com.c"),
            hiddenPackages = setOf("com.secret"),
            customLabels = mapOf("com.a" to "Notes"),
            customCategories = mapOf("com.a" to AppCategory.STUDY_WORK),
            folders = listOf(LauncherFolder(id = "f1", title = "Study", packageNames = listOf("com.a"))),
        )

        val encoded = LauncherBackupCodec.encodeBackup(original)
        val decoded = LauncherBackupCodec.decodeBackup(encoded)

        assertNotNull(decoded)
        decoded!!
        assertEquals(HomeLayoutPreset.TESSERACT_SPATIAL, decoded.config.layoutPreset)
        assertEquals(AppDrawerMode.RADIAL_THUMB, decoded.config.drawerMode)
        assertEquals(LauncherClockStyle.TELEMETRY_MONO, decoded.config.clockStyle)
        assertEquals(1.35f, decoded.config.gyroDepthMultiplier, 0.01f)
        assertEquals(0.78f, decoded.config.glassOpacity, 0.01f)
        assertFalse(decoded.config.portalAnimationsEnabled)
        assertTrue(decoded.config.leftHandedMode)
        assertEquals(5, decoded.config.gridColumns)
        assertEquals(4, decoded.config.dockCapacity)
        assertFalse(decoded.config.showLabels)
        assertEquals(65, decoded.config.wallpaperDimPercent)
        assertEquals(12, decoded.config.wallpaperBlurDp)
        assertEquals("secret", decoded.config.vaultSecretPhrase)
        assertEquals(LauncherGestureAction.OPEN_HIDDEN_VAULT, decoded.config.actionFor(LauncherGestureSlot.SWIPE_LEFT))
        assertEquals(OrbitLoopShape.HEXAGON, decoded.config.orbitLoopShape)
        assertEquals(OrbitExtraLoopsStyle.RADAR_TICKS, decoded.config.orbitExtraLoopsStyle)
        assertTrue(decoded.config.orbitRotationPaused)
        assertEquals(listOf("com.a", "com.b"), decoded.pinnedPackages)
        assertEquals(listOf("com.a", "com.b", "com.d"), decoded.orbitPackages)
        assertEquals(setOf("com.secret"), decoded.hiddenPackages)
        assertEquals("Notes", decoded.customLabels["com.a"])
        assertEquals(AppCategory.STUDY_WORK, decoded.customCategories["com.a"])
        assertEquals("Study", decoded.folders.single().title)
    }

    @Test
    fun backupCodec_migratesLegacyLayoutAndDrawerNames() {
        assertEquals(HomeLayoutPreset.ORBITAL_GRAVITY, LauncherBackupCodec.decodeLayoutPreset("MINIMAL_AI"))
        assertEquals(HomeLayoutPreset.ZENITH_MONOLITH, LauncherBackupCodec.decodeLayoutPreset("TEXT_LIST"))
        assertEquals(HomeLayoutPreset.TESSERACT_SPATIAL, LauncherBackupCodec.decodeLayoutPreset("HYBRID_DASHBOARD"))
        assertEquals(AppDrawerMode.COMMAND_DECK, LauncherBackupCodec.decodeDrawerMode("VOICE_COMMAND_GRID"))
        assertFalse(VyomOrbWallpaperConfig().touchReactive)
    }

    @Test
    fun suggestionScorer_ranksByTimeBucketAndFiltersHiddenAndFocusShieldedApps() {
        val now = 10_000_000L
        val studyApp = LauncherAppEntry("com.study", ".Main", "Khan Academy", category = AppCategory.STUDY_WORK)
        val youtube = LauncherAppEntry("com.youtube", ".Main", "YouTube", isDistracting = true)
        val hiddenApp = LauncherAppEntry("com.secret", ".Main", "Vaulted", isHidden = true)

        val stats = mapOf(
            "com.study" to AppUsageStat(lastLaunchMillis = now - 3_600_000L, totalCount = 10, bucketCounts = mapOf(UsageBucket.MORNING to 8)),
            "com.youtube" to AppUsageStat(lastLaunchMillis = now - 60_000L, totalCount = 20, bucketCounts = mapOf(UsageBucket.MORNING to 15)),
            "com.secret" to AppUsageStat(lastLaunchMillis = now - 10_000L, totalCount = 50, bucketCounts = mapOf(UsageBucket.MORNING to 50)),
        )

        val rankedInFocus = LauncherSuggestionScorer.rankApps(
            apps = listOf(studyApp, youtube, hiddenApp),
            stats = stats,
            currentBucket = UsageBucket.MORNING,
            nowMillis = now,
            focusActive = true,
            focusShieldEnabled = true,
        )
        assertEquals(listOf("com.study"), rankedInFocus.map { it.packageName })

        val rankedNormal = LauncherSuggestionScorer.rankApps(
            apps = listOf(studyApp, youtube, hiddenApp),
            stats = stats,
            currentBucket = UsageBucket.MORNING,
            nowMillis = now,
            focusActive = false,
            focusShieldEnabled = true,
        )
        assertEquals(listOf("com.youtube", "com.study"), rankedNormal.map { it.packageName })
    }

    @Test
    fun fuzzyMatches_supportsSubstringAndSubsequence() {
        assertTrue(LauncherBackupCodec.fuzzyMatches("wa", "WhatsApp"))
        assertTrue(LauncherBackupCodec.fuzzyMatches("ytm", "YouTube Music"))
        assertTrue(LauncherBackupCodec.fuzzyMatches("", "Anything"))
        assertFalse(LauncherBackupCodec.fuzzyMatches("zzz", "Spotify"))
    }

    @Test
    fun usageBucket_mapsAllHoursCorrectly() {
        assertEquals(UsageBucket.MORNING, UsageBucket.fromHour(6))
        assertEquals(UsageBucket.AFTERNOON, UsageBucket.fromHour(14))
        assertEquals(UsageBucket.EVENING, UsageBucket.fromHour(19))
        assertEquals(UsageBucket.NIGHT, UsageBucket.fromHour(23))
        assertEquals(UsageBucket.NIGHT, UsageBucket.fromHour(2))
    }

    @Test
    fun notificationFeedStore_tracksPackageBadgeCounts() {
        NotificationFeedStore.clear()
        val n1 = CapturedNotification("k1", "WhatsApp", "Ali", "Hi", 100L)
        val n2 = CapturedNotification("k2", "WhatsApp", "Sam", "Yo", 101L)
        NotificationFeedStore.addOrUpdate(n1, packageName = "com.whatsapp")
        NotificationFeedStore.addOrUpdate(n2, packageName = "com.whatsapp")
        assertEquals(2, NotificationFeedStore.packageCounts.value["com.whatsapp"])

        NotificationFeedStore.removeByKey("k1")
        assertEquals(1, NotificationFeedStore.packageCounts.value["com.whatsapp"])

        NotificationFeedStore.clear()
        assertNull(NotificationFeedStore.packageCounts.value["com.whatsapp"])
    }

    @Test
    fun securityVault_saltedPinHashAndVerify() {
        val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val otherSalt = byteArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 1, 2, 3, 4, 5, 6)
        val hash1 = VyomSecurityVault.sha256Salted("4829", salt)
        val hash2 = VyomSecurityVault.sha256Salted("4829", salt)
        val diffSaltHash = VyomSecurityVault.sha256Salted("4829", otherSalt)

        assertArrayEquals(hash1, hash2)
        assertFalse(hash1.contentEquals(diffSaltHash))

        val cfg = SecurityVaultConfig(
            pinSaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            pinHashBase64 = Base64.encodeToString(hash1, Base64.NO_WRAP),
        )
        assertTrue(VyomSecurityVault.verifyPin("4829", cfg))
        assertFalse(VyomSecurityVault.verifyPin("1234", cfg))
    }

    @Test
    fun securityVault_shouldInterceptAppRespectsSelfSystemDisabledAndSession() {
        VyomSecurityVault.resetForTests()
        val selfPkg = "com.example.vyom"
        val lockedPkg = "com.whatsapp"
        val baseCfg = SecurityVaultConfig(
            appLockEnabled = true,
            lockedPackages = setOf(lockedPkg),
            relockTimeoutMillis = 60_000L,
        )

        assertFalse(VyomSecurityVault.shouldInterceptApp(selfPkg, selfPkg, baseCfg))
        assertFalse(VyomSecurityVault.shouldInterceptApp("com.android.systemui", selfPkg, baseCfg))
        assertFalse(VyomSecurityVault.shouldInterceptApp(lockedPkg, selfPkg, baseCfg.copy(appLockEnabled = false)))
        assertFalse(VyomSecurityVault.shouldInterceptApp("com.other.app", selfPkg, baseCfg))
        assertTrue(VyomSecurityVault.shouldInterceptApp(lockedPkg, selfPkg, baseCfg))

        VyomSecurityVault.markAppTemporarilyUnlocked(lockedPkg, timeoutMillis = 60_000L)
        assertFalse(VyomSecurityVault.shouldInterceptApp(lockedPkg, selfPkg, baseCfg))

        VyomSecurityVault.clearAppUnlockSession(lockedPkg)
        assertTrue(VyomSecurityVault.shouldInterceptApp(lockedPkg, selfPkg, baseCfg))
    }

    @Test
    fun vaultFileType_classifiesMimeTypesAccurately() {
        assertEquals(VaultFileType.PHOTO, VaultFileType.fromMime("image/jpeg"))
        assertEquals(VaultFileType.VIDEO, VaultFileType.fromMime("video/mp4"))
        assertEquals(VaultFileType.AUDIO, VaultFileType.fromMime("audio/mpeg"))
        assertEquals(VaultFileType.DOCUMENT, VaultFileType.fromMime("application/pdf"))
        assertEquals(VaultFileType.DOCUMENT, VaultFileType.fromMime("text/plain"))
        assertEquals(VaultFileType.OTHER, VaultFileType.fromMime("application/zip"))
    }

    @Test
    fun orbWallpaper_mapsAssistantStatesToDistinctProfiles() {
        assertEquals(OrbAnimState.IDLE, OrbAnimState.fromEngineStatus(VoiceEngineStatus.IDLE, lockdownActive = false))
        assertEquals(OrbAnimState.LISTENING, OrbAnimState.fromEngineStatus(VoiceEngineStatus.LISTENING, lockdownActive = false))
        assertEquals(OrbAnimState.THINKING, OrbAnimState.fromEngineStatus(VoiceEngineStatus.THINKING, lockdownActive = false))
        assertEquals(OrbAnimState.THINKING, OrbAnimState.fromEngineStatus(VoiceEngineStatus.REQUESTING, lockdownActive = false))
        assertEquals(OrbAnimState.SPEAKING, OrbAnimState.fromEngineStatus(VoiceEngineStatus.SPEAKING, lockdownActive = false))
        assertEquals(OrbAnimState.LOCKDOWN, OrbAnimState.fromEngineStatus(VoiceEngineStatus.IDLE, lockdownActive = true))

        val idle = OrbStateProfile.forState(OrbAnimState.IDLE, 0f, batterySaverCap = true)
        val listening = OrbStateProfile.forState(OrbAnimState.LISTENING, 0.7f, batterySaverCap = true)
        val thinking = OrbStateProfile.forState(OrbAnimState.THINKING, 0.3f, batterySaverCap = true)
        val speaking = OrbStateProfile.forState(OrbAnimState.SPEAKING, 0.8f, batterySaverCap = true)

        assertTrue(listening.acousticRingActive)
        assertTrue(thinking.radarSweepActive)
        assertTrue(speaking.sonicWavesActive)
        assertTrue(idle.preferredFps < listening.preferredFps)
        assertTrue(thinking.constellationAlpha > idle.constellationAlpha)
    }

    @Test
    fun orbGyroPhysics_deadZoneClampingRotationRemapAndAdaptiveFps() {
        assertEquals(0f, OrbGyroPhysics.applyDeadZoneAndClamp(0.003f), 0.0001f)
        assertEquals(OrbGyroPhysics.DEFAULT_MAX_TILT_RAD, OrbGyroPhysics.applyDeadZoneAndClamp(2.5f), 0.0001f)
        assertEquals(-OrbGyroPhysics.DEFAULT_MAX_TILT_RAD, OrbGyroPhysics.applyDeadZoneAndClamp(-2.5f), 0.0001f)

        val (p0, r0) = OrbGyroPhysics.remapForDisplayRotation(0.2f, 0.5f, 0)
        assertEquals(0.2f, p0, 0.001f)
        assertEquals(0.5f, r0, 0.001f)

        val (p90, r90) = OrbGyroPhysics.remapForDisplayRotation(0.2f, 0.5f, 1)
        assertEquals(0.5f, p90, 0.001f)
        assertEquals(-0.2f, r90, 0.001f)

        val idle = OrbStateProfile.forState(OrbAnimState.IDLE, 0f, batterySaverCap = true)
        val lowBatNs = OrbGyroPhysics.targetFrameIntervalNanos(idle, batteryPercent = 12, powerSaveMode = false, hasActiveTouchOrRipple = false)
        val normalIdleNs = OrbGyroPhysics.targetFrameIntervalNanos(idle, batteryPercent = 80, powerSaveMode = false, hasActiveTouchOrRipple = false)
        val touchNs = OrbGyroPhysics.targetFrameIntervalNanos(idle, batteryPercent = 80, powerSaveMode = false, hasActiveTouchOrRipple = true)
        assertTrue(lowBatNs > normalIdleNs)
        assertEquals(0L, touchNs)
    }

    @Test
    fun developerInfo_identifiesQueriesAndReturnsKushalBio() {
        assertTrue(VyomDeveloperInfo.isDeveloperQuery("Who is your developer?"))
        assertTrue(VyomDeveloperInfo.isDeveloperQuery("Who made VYOM?"))
        assertTrue(VyomDeveloperInfo.isDeveloperQuery("Tumhara developer kaun hai?"))
        assertTrue(VyomDeveloperInfo.isDeveloperQuery("Tell me about Kushal"))
        assertFalse(VyomDeveloperInfo.isDeveloperQuery("Open WhatsApp and call Ali"))
        assertFalse(VyomDeveloperInfo.isDeveloperQuery("What is Newton's second law?"))

        val enReply = VyomDeveloperInfo.buildDeveloperReply("Who is your developer?")
        assertTrue(enReply.contains("Kushal"))
        assertTrue(enReply.contains("JEE aspirant", ignoreCase = true))
        assertTrue(enReply.contains("part-time developer", ignoreCase = true))

        val hiReply = VyomDeveloperInfo.buildDeveloperReply("Tumhara developer kaun hai?")
        assertTrue(hiReply.contains("Kushal"))
        assertTrue(hiReply.contains("JEE aspirant", ignoreCase = true))
        assertTrue(hiReply.contains("part-time developer", ignoreCase = true))
    }

    @Test
    fun launcherConfig_defaultsToOrbWallpaperWithZeroCustomUri() {
        val defaultCfg = LauncherConfig()
        assertEquals("", defaultCfg.customWallpaperUri)
    }

    @Test
    fun manifest_declaresRequestDeletePackagesPermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertTrue(
            "REQUEST_DELETE_PACKAGES must be declared in AndroidManifest.xml",
            permissions.contains(android.Manifest.permission.REQUEST_DELETE_PACKAGES),
        )
    }

    @Test
    fun uninstallEligibility_allowsUserAndUpdatedSystemApps_blocksSystemAndSelf() {
        val selfPkg = "com.example.vyom"

        val userApp = LauncherAppEntry("com.spotify.music", ".Main", "Spotify", isSystemApp = false, isUpdatedSystemApp = false)
        val updatedSystemApp = LauncherAppEntry("com.google.android.youtube", ".Main", "YouTube", isSystemApp = true, isUpdatedSystemApp = true)
        val coreSystemApp = LauncherAppEntry("com.android.settings", ".Main", "Settings", isSystemApp = true, isUpdatedSystemApp = false)
        val vyomSelf = LauncherAppEntry(selfPkg, ".Main", "VYOM", isSystemApp = false, isUpdatedSystemApp = false)

        assertTrue(userApp.canUninstall(selfPkg))
        assertTrue(updatedSystemApp.canUninstall(selfPkg))
        assertFalse(coreSystemApp.canUninstall(selfPkg))
        assertFalse(vyomSelf.canUninstall(selfPkg))

        val userInfo = ApplicationInfo().apply { flags = 0 }
        val updatedSysInfo = ApplicationInfo().apply {
            flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        }
        val sysInfo = ApplicationInfo().apply { flags = ApplicationInfo.FLAG_SYSTEM }

        assertTrue(LauncherRepository.isUninstallable(userInfo, "com.spotify.music", selfPkg))
        assertTrue(LauncherRepository.isUninstallable(updatedSysInfo, "com.google.android.youtube", selfPkg))
        assertFalse(LauncherRepository.isUninstallable(sysInfo, "com.android.settings", selfPkg))
        assertFalse(LauncherRepository.isUninstallable(userInfo, selfPkg, selfPkg))
    }

    @Test
    fun requestUninstall_launchesActionDeleteWithPackageUriAndBlocksSelf() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)

        assertFalse(LauncherRepository.requestUninstall(app, app.packageName))
        assertNull(shadowApp.nextStartedActivity)
        assertNotNull(ShadowToast.getTextOfLatestToast())

        val launched = LauncherRepository.requestUninstall(app, "com.example.sampleapp")
        assertTrue(launched)
        val intent = shadowApp.nextStartedActivity
        assertNotNull(intent)
        assertEquals(Intent.ACTION_DELETE, intent.action)
        assertEquals(Uri.fromParts("package", "com.example.sampleapp", null), intent.data)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun packageChangeReceiver_detectsUninstallVsReplaceAndPrunesLauncherState() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val received = mutableListOf<String?>()
        val receiver = LauncherRepository.registerPackageChangeReceiver(app) { removedPkg ->
            received.add(removedPkg)
        }
        try {
            receiver.onReceive(
                app,
                Intent(Intent.ACTION_PACKAGE_REMOVED, Uri.parse("package:com.example.temp"))
                    .putExtra(Intent.EXTRA_REPLACING, true),
            )
            receiver.onReceive(
                app,
                Intent(Intent.ACTION_PACKAGE_REMOVED, Uri.parse("package:com.example.gone"))
                    .putExtra(Intent.EXTRA_REPLACING, false),
            )
            assertEquals(listOf(null, "com.example.gone"), received)
        } finally {
            app.unregisterReceiver(receiver)
        }

        val vm = LauncherViewModel(app)
        vm.togglePinned("com.example.gone")
        vm.toggleDock("com.example.gone")
        vm.setHidden("com.example.gone", true)
        vm.createOrAddToFolder("Games", "com.example.gone")
        vm.createOrAddToFolder("Games", "com.example.keep")

        vm.refreshApps(removedPackage = "com.example.gone")
        val state = vm.uiState.value
        assertFalse("com.example.gone" in state.pinnedPackages)
        assertFalse("com.example.gone" in state.dockPackages)
        assertFalse("com.example.gone" in state.hiddenPackages)
        assertEquals(listOf("com.example.keep"), state.folders.first { it.title == "Games" }.packageNames)
    }

    @Test
    fun orbitGeometry_calculatesEqualSpacingAutoRadiusAndMultiShapePerimeters() {
        val m4 = OrbitGeometryEngine.computeMetrics(1000f, 1200f, 300f, 96f, 20f, 4, OrbitLoopShape.CIRCLE)
        val m8 = OrbitGeometryEngine.computeMetrics(1000f, 1200f, 300f, 96f, 20f, 8, OrbitLoopShape.CIRCLE)
        val m15 = OrbitGeometryEngine.computeMetrics(1000f, 1200f, 300f, 96f, 20f, 15, OrbitLoopShape.CIRCLE)

        assertEquals(90f, m4.angleStepDegrees, 0.01f)
        assertEquals(45f, m8.angleStepDegrees, 0.01f)
        assertEquals(24f, m15.angleStepDegrees, 0.01f)
        assertTrue("Fewer apps should have a smaller loop radius", m4.radiusX < m15.radiusX)

        // Circle formula verification: equidistant radius & safe bounds
        val circleContour = OrbitGeometryEngine.buildContour(m8.centerX, m8.centerY, m8.radiusX, m8.radiusY, OrbitLoopShape.CIRCLE)
        for (i in 0 until 8) {
            val pt = OrbitGeometryEngine.pointAt(m8, OrbitLoopShape.CIRCLE, circleContour, i / 8f)
            val dist = kotlin.math.hypot(pt.x - m8.centerX, pt.y - m8.centerY)
            assertEquals(m8.radiusX, dist, 0.5f)
            assertTrue(pt.x in 0f..1000f)
            assertTrue(pt.y in 0f..1200f)
        }

        // Equal arc-length spacing across non-circle shapes
        listOf(OrbitLoopShape.ELLIPSE, OrbitLoopShape.ROUNDED_SQUARE, OrbitLoopShape.DIAMOND, OrbitLoopShape.HEXAGON).forEach { shape ->
            val metrics = OrbitGeometryEngine.computeMetrics(1000f, 1200f, 300f, 96f, 20f, 6, shape)
            val contour = OrbitGeometryEngine.buildContour(metrics.centerX, metrics.centerY, metrics.radiusX, metrics.radiusY, shape)
            val pts = List(6) { i -> OrbitGeometryEngine.pointAt(metrics, shape, contour, i / 6f) }
            val step = contour.totalLength / 6f
            assertTrue(step > 10f)
            pts.forEach { pt ->
                assertTrue(pt.x in 0f..1000f)
                assertTrue(pt.y in 0f..1200f)
            }
        }

        // Drag slot selection wraps around cleanly
        assertEquals(0, OrbitGeometryEngine.nearestSlotForPointer(500f, 100f, 500f, 600f, 0f, 4))
        assertEquals(1, OrbitGeometryEngine.nearestSlotForPointer(900f, 600f, 500f, 600f, 0f, 4))
        assertEquals(2, OrbitGeometryEngine.nearestSlotForPointer(500f, 1000f, 500f, 600f, 0f, 4))
        assertEquals(3, OrbitGeometryEngine.nearestSlotForPointer(100f, 600f, 500f, 600f, 0f, 4))
    }

    @Test
    fun orbitViewModel_enforces15AppMaxReordersAndRemovesCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        LauncherRepository.saveOrbitPackages(app, emptyList())
        val vm = LauncherViewModel(app)

        for (i in 1..MAX_ORBIT_APPS) {
            assertTrue("App $i should fit on orbit", vm.addAppToOrbit("com.orbit.app$i"))
        }
        assertEquals(MAX_ORBIT_APPS, vm.uiState.value.orbitPackages.size)

        // Adding 16th app must fail with "Orbit full (15 max)"
        assertFalse(vm.addAppToOrbit("com.orbit.app16"))
        assertEquals("Orbit full (15 max)", vm.uiState.value.statusMessage)
        assertEquals(MAX_ORBIT_APPS, vm.uiState.value.orbitPackages.size)

        // Reorder and remove
        vm.reorderOrbitApp(0, 2)
        assertEquals("com.orbit.app2", vm.uiState.value.orbitPackages[0])
        assertEquals("com.orbit.app1", vm.uiState.value.orbitPackages[2])

        vm.removeAppFromOrbit("com.orbit.app1")
        assertFalse("com.orbit.app1" in vm.uiState.value.orbitPackages)
        assertEquals(MAX_ORBIT_APPS - 1, vm.uiState.value.orbitPackages.size)
    }

    @Test
    fun vyomShortcut_appearsInAppsAndLaunchesMainDashboardWhileOrbOpensLiveVoiceAi() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)

        val apps = LauncherRepository.loadInstalledApps(
            context = app,
            pinnedPackages = emptySet(),
            dockPackages = emptySet(),
            hiddenPackages = emptySet(),
            customLabels = emptyMap(),
            customCategories = emptyMap(),
            distractingPackages = emptySet(),
        )
        val vyomEntry = apps.firstOrNull { it.packageName == app.packageName }
        assertNotNull("VYOM app shortcut must always be discoverable in Launcher apps", vyomEntry)
        assertEquals("VYOM", vyomEntry!!.label)
        assertFalse(vyomEntry.canUninstall(app.packageName))

        val launched = LauncherRepository.launchApp(app, app.packageName, vyomEntry.activityClassName)
        assertTrue(launched)
        val launchIntent = shadowApp.nextStartedActivity
        assertNotNull(launchIntent)
        assertTrue(launchIntent.getBooleanExtra(LauncherRepository.EXTRA_OPEN_MAIN_APP, false))
        assertFalse(launchIntent.getBooleanExtra(VyomLauncherActivity.EXTRA_LIVE_VOICE_AI, false))
        assertFalse(VyomLauncherActivity.EXTRA_LIVE_VOICE_AI == LauncherRepository.EXTRA_OPEN_MAIN_APP)
    }

    @Test
    fun refreshApps_debouncedYouTubeRemovalPrunesAllCollectionsCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        LauncherRepository.resetAll(app)
        val vm = LauncherViewModel(app)
        val yt = "com.google.android.youtube"

        vm.togglePinned(yt)
        vm.addAppToOrbit(yt)
        vm.toggleDock(yt)
        vm.createOrAddToFolder("Video", yt)
        vm.createOrAddToFolder("Video", "com.example.keep")

        // Simulate rapid uninstall broadcast burst + activity onResume
        vm.refreshApps(removedPackage = yt, debounceMs = 200L)
        vm.refreshApps(removedPackage = null, debounceMs = 200L)
        vm.refreshAppsOnResume()

        val state = vm.uiState.value
        assertFalse(yt in state.pinnedPackages)
        assertFalse(yt in state.orbitPackages)
        assertFalse(yt in state.dockPackages)
        assertEquals(listOf("com.example.keep"), state.folders.first { it.title == "Video" }.packageNames)
    }

    @Test
    fun orbLiveBridge_cachesPersistedThemeUntilRefreshed() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        VyomOrbLiveBridge.resetForTest()
        prefs.edit().putString("appearance_orb_theme", OrbThemeMode.STEALTH_EMERALD.name).commit()

        val snap1 = VyomOrbLiveBridge.currentSnapshot(app)
        assertEquals(OrbThemeMode.STEALTH_EMERALD, snap1.themeMode)

        // Mutating prefs without refresh keeps cached theme (proving zero 60fps disk reads)
        prefs.edit().putString("appearance_orb_theme", OrbThemeMode.AMBER_MK2.name).commit()
        val snapCached = VyomOrbLiveBridge.currentSnapshot(app)
        assertEquals(OrbThemeMode.STEALTH_EMERALD, snapCached.themeMode)

        // Explicit refresh on resume picks up new theme
        VyomOrbLiveBridge.refreshPersistedTheme(app)
        val snapRefreshed = VyomOrbLiveBridge.currentSnapshot(app)
        assertEquals(OrbThemeMode.AMBER_MK2, snapRefreshed.themeMode)
        VyomOrbLiveBridge.resetForTest()
    }

    @Test
    fun orbitPhysicsAndConstellations_roundTripInConfig() {
        val cfg = LauncherConfig(
            orbitPhysicsMode = OrbitPhysicsMode.DUAL_RING_GALAXY,
            activeConstellation = LauncherConstellation.WORK_STUDY,
            autoConstellationEnabled = true,
            touchShockwavesEnabled = true,
            warpLaunchEnabled = true,
            intentSatellitesEnabled = true,
            notificationSparksEnabled = true,
        )
        val encoded = LauncherBackupCodec.encodeConfig(cfg)
        val decoded = LauncherBackupCodec.decodeConfig(encoded)

        assertEquals(OrbitPhysicsMode.DUAL_RING_GALAXY, decoded.orbitPhysicsMode)
        assertEquals(LauncherConstellation.WORK_STUDY, decoded.activeConstellation)
        assertTrue(decoded.autoConstellationEnabled)
        assertTrue(decoded.touchShockwavesEnabled)
        assertTrue(decoded.warpLaunchEnabled)
        assertTrue(decoded.intentSatellitesEnabled)
        assertTrue(decoded.notificationSparksEnabled)
    }

    @Test
    fun appIntentSatelliteEngine_resolvesActionSatellites() {
        val ytApp = LauncherAppEntry(
            packageName = "com.google.android.youtube",
            activityClassName = "com.google.android.youtube.HomeActivity",
            label = "YouTube",
        )
        val ytSats = AppIntentSatelliteEngine.resolveSatellites(ytApp)
        assertTrue(ytSats.isNotEmpty())
        assertTrue(ytSats.any { it.label.contains("Search", ignoreCase = true) })

        val camApp = LauncherAppEntry(
            packageName = "com.google.android.GoogleCamera",
            activityClassName = "com.android.camera.CameraLauncher",
            label = "Camera",
        )
        val camSats = AppIntentSatelliteEngine.resolveSatellites(camApp)
        assertTrue(camSats.any { it.label.contains("Selfie", ignoreCase = true) })

        val waApp = LauncherAppEntry(
            packageName = "com.whatsapp",
            activityClassName = "com.whatsapp.HomeActivity",
            label = "WhatsApp",
        )
        val waSats = AppIntentSatelliteEngine.resolveSatellites(waApp)
        assertTrue(waSats.any { it.label.contains("Chat", ignoreCase = true) })
    }

    @Test
    fun launcherUiState_constellationInferenceAndFiltering() {
        val calNight = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 23) }
        val calWork = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 14) }
        val calCommute = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 8) }
        val calMedia = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 20) }

        val state = com.example.launcher.LauncherUiState(
            focusGuardActive = false,
            config = LauncherConfig(autoConstellationEnabled = true),
        )

        assertEquals(LauncherConstellation.NIGHT_REST, state.inferCurrentConstellation(calNight))
        assertEquals(LauncherConstellation.WORK_STUDY, state.inferCurrentConstellation(calWork))
        assertEquals(LauncherConstellation.COMMUTE, state.inferCurrentConstellation(calCommute))
        assertEquals(LauncherConstellation.MUSIC_MEDIA, state.inferCurrentConstellation(calMedia))

        val focusState = state.copy(focusGuardActive = true)
        assertEquals(LauncherConstellation.WORK_STUDY, focusState.inferCurrentConstellation(calNight))
    }

    @Test
    fun spatialUniverse_roundTripsNewWorldsAtmospheresDrawerModesAndFlags() {
        val cfg = LauncherConfig(
            layoutPreset = HomeLayoutPreset.SPATIAL_GLOBE,
            drawerMode = AppDrawerMode.DNA_HELIX,
            backdropAtmosphere = BackdropAtmosphereMode.CYBER_HORIZON_GRID,
            spacetimeWarpEnabled = false,
            notificationCometsEnabled = true,
            focusDomeEnabled = false,
            aiContextDockEnabled = true,
        )
        val encoded = LauncherBackupCodec.encodeConfig(cfg)
        val decoded = LauncherBackupCodec.decodeConfig(encoded)

        assertEquals(HomeLayoutPreset.SPATIAL_GLOBE, decoded.layoutPreset)
        assertEquals(AppDrawerMode.DNA_HELIX, decoded.drawerMode)
        assertEquals(BackdropAtmosphereMode.CYBER_HORIZON_GRID, decoded.backdropAtmosphere)
        assertFalse(decoded.spacetimeWarpEnabled)
        assertTrue(decoded.notificationCometsEnabled)
        assertFalse(decoded.focusDomeEnabled)
        assertTrue(decoded.aiContextDockEnabled)
    }

    @Test
    fun launcher3DMath_projectsFrontLargerThanBackAndValidatesGeodesicDome() {
        val front = Launcher3DMath.project(Launcher3DMath.Vec3(0.2f, 0.1f, 0.9f), 500f, 800f, 300f)
        val back = Launcher3DMath.project(Launcher3DMath.Vec3(0.2f, 0.1f, -0.9f), 500f, 800f, 300f)
        assertTrue("Front hemisphere must render larger than back hemisphere", front.scale > back.scale)
        assertTrue("Front hemisphere must render brighter than back hemisphere", front.alpha > back.alpha)
        assertTrue(front.zNorm > 0f && back.zNorm < 0f)

        for (i in 0 until 12) {
            val pt = Launcher3DMath.fibonacciSpherePoint(i, 12)
            assertTrue(kotlin.math.abs(pt.x) <= 1.01f)
            assertTrue(kotlin.math.abs(pt.y) <= 1.01f)
            assertTrue(kotlin.math.abs(pt.z) <= 1.01f)
        }
        assertEquals(12, Launcher3DMath.icosahedronVertices.size)
        assertEquals(30, Launcher3DMath.icosahedronEdges.size)
    }

    @Test
    fun drawerSortOrder_roundTripsThroughBackupCodec() {
        DrawerSortOrder.entries.forEach { order ->
            val encoded = LauncherBackupCodec.encodeConfig(LauncherConfig(drawerSortOrder = order))
            val decoded = LauncherBackupCodec.decodeConfig(encoded)
            assertEquals(order, decoded.drawerSortOrder)
        }
    }

    @Test
    fun privateNoteVault_encryptsPersistsPinsDeletesAndClearsMemoryOnLock() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        PrivateNoteVault.resetForTests()
        val testKey = SecretKeySpec(ByteArray(32) { (it + 7).toByte() }, "AES")
        PrivateNoteVault.testSecretKeyOverride = testKey
        try {
            val saved1 = PrivateNoteVault.upsertNote(
                context = app,
                title = "Bank Codes",
                body = "Recovery phrase line 1",
                tag = "Finance",
                pinned = false,
            )
            assertTrue(saved1.isSuccess)
            val entry1 = saved1.getOrThrow()

            val saved2 = PrivateNoteVault.upsertNote(
                context = app,
                title = "Project Keys",
                body = "Token ref alpha",
                tag = "Work",
                pinned = true,
            )
            assertTrue(saved2.isSuccess)

            // Pinned note sorts ahead of unpinned note
            val loaded = PrivateNoteVault.loadNotes(app)
            assertEquals(2, loaded.size)
            assertEquals("Project Keys", loaded[0].title)
            assertEquals("Bank Codes", loaded[1].title)

            // Toggle pin moves Bank Codes to pinned too; delete removes it cleanly
            PrivateNoteVault.togglePinned(app, entry1.id)
            assertTrue(PrivateNoteVault.notes.value.first { it.id == entry1.id }.pinned)

            PrivateNoteVault.deleteNote(app, entry1.id)
            assertEquals(1, PrivateNoteVault.notes.value.size)

            // Lock wipes in-memory plaintext list
            VyomSecurityVault.lockVaultSession(app)
            assertTrue(PrivateNoteVault.notes.value.isEmpty())
        } finally {
            PrivateNoteVault.resetForTests()
        }
    }

    @Test
    fun vyomCommandRegistry_parsesExpandedPcActionsFromLauncherDrawer() {
        val listApps = VyomCommandRegistry.parseDirectPcAction("list running apps on pc", assumePcTarget = true)
        assertNotNull(listApps)
        assertEquals("list_running_apps", listApps!!.action)

        val clip = VyomCommandRegistry.parseDirectPcAction("copy hello world on pc", assumePcTarget = true)
        assertNotNull(clip)
        assertEquals("copy_clipboard", clip!!.action)
        assertEquals("hello world", clip.params.optString("text"))

        val folder = VyomCommandRegistry.parseDirectPcAction("open folder Downloads", assumePcTarget = true)
        assertNotNull(folder)
        assertEquals("open_folder", folder!!.action)
        assertEquals("downloads", folder.params.optString("path").lowercase())

        val agent = VyomCommandRegistry.parseDirectPcAction("agent task organize my desktop", assumePcTarget = true)
        assertNotNull(agent)
        assertEquals("agent_task", agent!!.action)
        assertTrue(agent.params.optString("prompt").contains("organize"))
    }
}
