package com.example

import com.example.accessibility.GlobalNavTarget
import com.example.launcher.HomeLayoutPreset
import com.example.launcher.LauncherBackupCodec
import com.example.launcher.LauncherConfig
import com.example.launcher.theme.PseudoOsConfig
import com.example.launcher.theme.PseudoOsId
import com.example.launcher.theme.PseudoOsPalettes
import com.example.launcher.theme.PseudoOsPrefs
import com.example.launcher.theme.PseudoOsVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PseudoOsThemeSpecTest {

    @Test
    fun defaultsKeepVyomActiveAndOverlaysOptIn() {
        val cfg = PseudoOsConfig()
        assertEquals(PseudoOsId.VYOM_DEFAULT, cfg.activeOs)
        assertFalse(cfg.isPseudoOsActive)
        assertEquals(PseudoOsVariant.CLASSIC, cfg.variant)
        assertTrue(cfg.enableGlassBlur)
        assertFalse(cfg.showDynamicIsland)
        assertFalse(cfg.showEdgePanel)
        assertFalse(cfg.enableCustomControlCentre)
        assertFalse(cfg.enableCustomNotificationShade)
        assertFalse(cfg.enableCustomLockAod)
        assertFalse(cfg.enableBootSplash)
        assertFalse(cfg.monochromeIconsEnabled)
    }

    @Test
    fun pseudoOsConfigRoundTripsInsideLauncherBackupCodecWithoutWipingSiblingKeys() {
        val original = LauncherConfig(
            layoutPreset = HomeLayoutPreset.NEURAL_BLADE,
            gridColumns = 5,
            showLabels = false,
            selectedIconPackPackage = "com.example.pack",
            pseudoOsConfig = PseudoOsConfig(
                activeOs = PseudoOsId.NOTHING_OS,
                variantId = PseudoOsVariant.DARK_GLASS.id,
                enableGlassBlur = true,
                showDynamicIsland = true,
                showEdgePanel = true,
                enableCustomControlCentre = true,
                enableCustomNotificationShade = true,
                enableCustomLockAod = true,
                enableBootSplash = true,
                monochromeIconsEnabled = true,
                iconPackPackage = "com.example.pack",
            ),
        )

        val json = LauncherBackupCodec.encodeConfig(original)
        assertTrue(json.has(PseudoOsPrefs.JSON_FIELD_NAME))
        val decoded = LauncherBackupCodec.decodeConfig(json)

        assertEquals(HomeLayoutPreset.NEURAL_BLADE, decoded.layoutPreset)
        assertEquals(5, decoded.gridColumns)
        assertFalse(decoded.showLabels)
        assertEquals("com.example.pack", decoded.selectedIconPackPackage)
        assertEquals(original.pseudoOsConfig, decoded.pseudoOsConfig)
        assertTrue(decoded.pseudoOsConfig.isPseudoOsActive)
    }

    @Test
    fun allSixThemesResolveDistinctPalettesAndAuthenticNothingDefaults() {
        val palettes = PseudoOsId.entries.map { PseudoOsPalettes.resolve(it) }
        assertEquals(6, palettes.size)
        assertEquals(6, palettes.map { it.primary }.toSet().size)

        val nothing = PseudoOsPalettes.resolve(PseudoOsId.NOTHING_OS)
        assertTrue(nothing.useDotMatrixStyle)
        assertTrue(nothing.defaultMonochromeIcons)

        val oneUi = PseudoOsPalettes.resolve(PseudoOsId.ONE_UI)
        assertFalse(oneUi.useDotMatrixStyle)
    }

    @Test
    fun globalNavTargetIncludesPowerDialog() {
        assertTrue(GlobalNavTarget.entries.contains(GlobalNavTarget.POWER_DIALOG))
    }
}
