package com.example

import com.example.launcher.AppCategory
import com.example.launcher.AppDrawerMode
import com.example.launcher.AppUsageStat
import com.example.launcher.HomeLayoutPreset
import com.example.launcher.LauncherAppEntry
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.LauncherBackupPayload
import com.example.launcher.LauncherClockStyle
import com.example.launcher.LauncherConfig
import com.example.launcher.LauncherFolder
import com.example.launcher.LauncherGestureAction
import com.example.launcher.LauncherGestureSlot
import com.example.launcher.LauncherSuggestionScorer
import com.example.launcher.UsageBucket
import com.example.launcher.security.SecurityVaultConfig
import com.example.launcher.security.VaultFileType
import com.example.launcher.security.VyomSecurityVault
import com.example.wallpaper.OrbAnimState
import com.example.wallpaper.OrbGyroPhysics
import com.example.wallpaper.OrbStateProfile
import com.example.wallpaper.VyomOrbWallpaperConfig
import com.example.voice.VoiceEngineStatus
import com.example.vyomcore.VyomDeveloperInfo
import com.example.system.CapturedNotification
import com.example.system.NotificationFeedStore
import android.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
            ),
            pinnedPackages = listOf("com.a", "com.b"),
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
        assertEquals(listOf("com.a", "com.b"), decoded.pinnedPackages)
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
}
