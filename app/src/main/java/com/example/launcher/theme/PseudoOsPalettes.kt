package com.example.launcher.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.HeadingFontFamily
import com.example.ui.theme.MonoFontFamily

data class PseudoOsPalette(
    val id: PseudoOsId,
    val primary: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val dockSurface: Color,
    val onSurface: Color,
    val muted: Color,
    val border: Color,
    val glassTint: Color,
    val danger: Color,
    val cardRadiusDp: Dp,
    val dockRadiusDp: Dp,
    val tileRadiusDp: Dp,
    val iconCornerRatio: Float,
    val iconMask: PseudoOsIconMask,
    val displayFont: FontFamily,
    val bodyFont: FontFamily,
    val monoFont: FontFamily,
    val useDotMatrixStyle: Boolean = false,
    val defaultMonochromeIcons: Boolean = false,
    val backdropScrimAlpha: Float = 0.24f,
) {
    fun iconShape(): Shape = when (iconMask) {
        PseudoOsIconMask.CIRCLE -> CircleShape
        PseudoOsIconMask.SQUIRCLE -> RoundedCornerShape(percent = 34)
        PseudoOsIconMask.SOFT_ROUND -> RoundedCornerShape(percent = 24)
        PseudoOsIconMask.AQUA_ROUND -> RoundedCornerShape(percent = 30)
    }
}

object PseudoOsPalettes {

    fun resolve(config: PseudoOsConfig): PseudoOsPalette = resolve(config.activeOs, config.variant)

    fun resolve(
        id: PseudoOsId,
        variant: PseudoOsVariant = PseudoOsVariant.CLASSIC,
    ): PseudoOsPalette {
        val base = basePalette(id)
        return when (variant) {
            PseudoOsVariant.CLASSIC -> base
            PseudoOsVariant.DARK_GLASS -> base.copy(
                surface = base.surface.copy(alpha = (base.surface.alpha + 0.16f).coerceAtMost(0.92f)),
                surfaceElevated = base.surfaceElevated.copy(alpha = (base.surfaceElevated.alpha + 0.14f).coerceAtMost(0.94f)),
                glassTint = Color(0xFF070B12).copy(alpha = 0.62f),
                border = Color.White.copy(alpha = 0.18f),
                backdropScrimAlpha = (base.backdropScrimAlpha + 0.18f).coerceAtMost(0.62f),
            )
            PseudoOsVariant.VIVID -> base.copy(
                primary = boostSaturation(base.primary),
                accent = boostSaturation(base.accent),
                border = base.accent.copy(alpha = 0.42f),
                backdropScrimAlpha = (base.backdropScrimAlpha - 0.04f).coerceAtLeast(0.10f),
            )
            PseudoOsVariant.MINIMAL -> base.copy(
                surface = base.surface.copy(alpha = (base.surface.alpha - 0.18f).coerceAtLeast(0.28f)),
                surfaceElevated = base.surfaceElevated.copy(alpha = (base.surfaceElevated.alpha - 0.16f).coerceAtLeast(0.32f)),
                border = Color.White.copy(alpha = 0.09f),
                backdropScrimAlpha = (base.backdropScrimAlpha + 0.06f).coerceAtMost(0.45f),
            )
        }
    }

    private fun basePalette(id: PseudoOsId): PseudoOsPalette = when (id) {
        PseudoOsId.VYOM_DEFAULT -> PseudoOsPalette(
            id = id,
            primary = Color(0xFF22D3EE),
            accent = Color(0xFF67E8F9),
            secondaryAccent = Color(0xFF38BDF8),
            surface = Color(0xB80E1624),
            surfaceElevated = Color(0xCC131E30),
            dockSurface = Color(0xBD0A101C),
            onSurface = Color(0xFFF3F8FF),
            muted = Color(0xFF94A3B8),
            border = Color(0x3367E8F9),
            glassTint = Color(0x5508101C),
            danger = Color(0xFFFF5E73),
            cardRadiusDp = 24.dp,
            dockRadiusDp = 32.dp,
            tileRadiusDp = 20.dp,
            iconCornerRatio = 0.5f,
            iconMask = PseudoOsIconMask.CIRCLE,
            displayFont = HeadingFontFamily,
            bodyFont = BodyFontFamily,
            monoFont = MonoFontFamily,
            backdropScrimAlpha = 0.22f,
        )

        PseudoOsId.ONE_UI -> PseudoOsPalette(
            id = id,
            primary = Color(0xFF3E91FF),
            accent = Color(0xFF7CB8FF),
            secondaryAccent = Color(0xFF5668FF),
            surface = Color(0xB8101A2C),
            surfaceElevated = Color(0xCC17243B),
            dockSurface = Color(0xB8142033),
            onSurface = Color(0xFFF4F8FF),
            muted = Color(0xFFA7B8D1),
            border = Color(0x36FFFFFF),
            glassTint = Color(0x5E12203A),
            danger = Color(0xFFFF5A5F),
            cardRadiusDp = 28.dp,
            dockRadiusDp = 34.dp,
            tileRadiusDp = 26.dp,
            iconCornerRatio = 0.34f,
            iconMask = PseudoOsIconMask.SQUIRCLE,
            displayFont = HeadingFontFamily,
            bodyFont = BodyFontFamily,
            monoFont = MonoFontFamily,
            backdropScrimAlpha = 0.24f,
        )

        PseudoOsId.HYPER_OS -> PseudoOsPalette(
            id = id,
            primary = Color(0xFFFF7A45),
            accent = Color(0xFFFFB088),
            secondaryAccent = Color(0xFF7E6BFF),
            surface = Color(0xB3191724),
            surfaceElevated = Color(0xCC242034),
            dockSurface = Color(0xA6201D2D),
            onSurface = Color(0xFFFFF8F5),
            muted = Color(0xFFC2B9CE),
            border = Color(0x3BFFFFFF),
            glassTint = Color(0x591F1930),
            danger = Color(0xFFFF5163),
            cardRadiusDp = 24.dp,
            dockRadiusDp = 30.dp,
            tileRadiusDp = 22.dp,
            iconCornerRatio = 0.24f,
            iconMask = PseudoOsIconMask.SOFT_ROUND,
            displayFont = HeadingFontFamily,
            bodyFont = BodyFontFamily,
            monoFont = MonoFontFamily,
            backdropScrimAlpha = 0.22f,
        )

        PseudoOsId.COLOR_OS -> PseudoOsPalette(
            id = id,
            primary = Color(0xFF00C795),
            accent = Color(0xFF5DF0CB),
            secondaryAccent = Color(0xFF15A8E8),
            surface = Color(0xB30B1E21),
            surfaceElevated = Color(0xCC122C31),
            dockSurface = Color(0xA810292E),
            onSurface = Color(0xFFF0FFFB),
            muted = Color(0xFF9AC5C2),
            border = Color(0x3878F5D8),
            glassTint = Color(0x59092226),
            danger = Color(0xFFFF5E73),
            cardRadiusDp = 26.dp,
            dockRadiusDp = 30.dp,
            tileRadiusDp = 20.dp,
            iconCornerRatio = 0.30f,
            iconMask = PseudoOsIconMask.AQUA_ROUND,
            displayFont = HeadingFontFamily,
            bodyFont = BodyFontFamily,
            monoFont = MonoFontFamily,
            backdropScrimAlpha = 0.20f,
        )

        PseudoOsId.NOTHING_OS -> PseudoOsPalette(
            id = id,
            primary = Color(0xFFFFFFFF),
            accent = Color(0xFFD71921),
            secondaryAccent = Color(0xFFB5B5B5),
            surface = Color(0xD4111111),
            surfaceElevated = Color(0xE01A1A1A),
            dockSurface = Color(0xD80D0D0D),
            onSurface = Color(0xFFFAFAFA),
            muted = Color(0xFF9E9E9E),
            border = Color(0x33FFFFFF),
            glassTint = Color(0x700B0B0B),
            danger = Color(0xFFD71921),
            cardRadiusDp = 22.dp,
            dockRadiusDp = 40.dp,
            tileRadiusDp = 999.dp,
            iconCornerRatio = 0.50f,
            iconMask = PseudoOsIconMask.CIRCLE,
            displayFont = MonoFontFamily,
            bodyFont = BodyFontFamily,
            monoFont = MonoFontFamily,
            useDotMatrixStyle = true,
            defaultMonochromeIcons = true,
            backdropScrimAlpha = 0.36f,
        )

        PseudoOsId.PIXEL -> PseudoOsPalette(
            id = id,
            primary = Color(0xFFC2E7B0),
            accent = Color(0xFFA8D8FF),
            secondaryAccent = Color(0xFFE7D6B0),
            surface = Color(0xC2181E1A),
            surfaceElevated = Color(0xD6222B25),
            dockSurface = Color(0xBA1E2621),
            onSurface = Color(0xFFF3F6F1),
            muted = Color(0xFFB3C0B4),
            border = Color(0x2BC2E7B0),
            glassTint = Color(0x5217201A),
            danger = Color(0xFFF2B8B5),
            cardRadiusDp = 28.dp,
            dockRadiusDp = 36.dp,
            tileRadiusDp = 28.dp,
            iconCornerRatio = 0.50f,
            iconMask = PseudoOsIconMask.CIRCLE,
            displayFont = HeadingFontFamily,
            bodyFont = BodyFontFamily,
            monoFont = MonoFontFamily,
            backdropScrimAlpha = 0.24f,
        )
    }

    private fun boostSaturation(color: Color): Color {
        val r = (color.red * 1.12f).coerceIn(0f, 1f)
        val g = (color.green * 1.12f).coerceIn(0f, 1f)
        val b = (color.blue * 1.12f).coerceIn(0f, 1f)
        return Color(red = r, green = g, blue = b, alpha = color.alpha)
    }
}
