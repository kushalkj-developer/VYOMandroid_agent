package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private fun buildJarvisColorScheme(palette: OrbPalette) = darkColorScheme(
    primary = palette.primary,
    onPrimary = VoidBlack,
    primaryContainer = palette.container,
    onPrimaryContainer = palette.accent,
    secondary = SecondaryDark,
    onSecondary = TextPrimary,
    secondaryContainer = MutedDark,
    onSecondaryContainer = TextBody,
    tertiary = palette.accent,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = CardDark,
    onSurface = TextPrimary,
    surfaceVariant = MutedDark,
    onSurfaceVariant = TextMuted,
    outline = palette.borderSoft,
    outlineVariant = BorderSubtle,
    error = DestructiveRed,
    onError = TextPrimary,
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VoiceOrbTheme(
    orbThemeMode: OrbThemeMode = OrbThemeMode.AMBER_MK2,
    alertOverride: Boolean = false,
    uiSurfaceStyle: UiSurfaceStyle = UiSurfaceStyle.OBSIDIAN_GLASS,
    motionAtmosphere: MotionAtmosphere = MotionAtmosphere.EXPRESSIVE_LIVING,
    content: @Composable () -> Unit,
) {
    val activePalette = remember(orbThemeMode, alertOverride) {
        if (alertOverride) CrimsonLockdownPalette else orbThemeMode.toPalette()
    }
    val colorScheme = remember(activePalette) { buildJarvisColorScheme(activePalette) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity
            val window = activity?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    CompositionLocalProvider(
        LocalOrbPalette provides activePalette,
        LocalUiSurfaceStyle provides uiSurfaceStyle,
        LocalMotionAtmosphere provides motionAtmosphere,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = JarvisTypography,
            shapes = JarvisShapes,
            content = content,
        )
    }
}
