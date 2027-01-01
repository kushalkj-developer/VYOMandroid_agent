package com.example.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Selectable futuristic cockpit surface styles for VYOM.
 * Every style dynamically derives its accent, glow, and rim tints from the active [OrbPalette].
 */
enum class UiSurfaceStyle(
    val displayName: String,
    val shortCode: String,
    val description: String
) {
    OBSIDIAN_GLASS(
        displayName = "Obsidian Glass",
        shortCode = "GLASS",
        description = "Smoked translucent panels, crisp specular hairlines, soft ambient depth"
    ),
    MINIMAL_CONSOLE(
        displayName = "Minimal Console",
        shortCode = "INSTR",
        description = "Ultra-clean instrument lines, flat tonal separation, precision crosshairs"
    ),
    DEEP_HOLO_VOID(
        displayName = "Deep Holo Void",
        shortCode = "HOLO",
        description = "Atmospheric nebula backdrop, horizon bloom, luminous holographic rims"
    ),
    TACTILE_HARDWARE(
        displayName = "Tactile Hardware",
        shortCode = "DECK",
        description = "Matte anodized surfaces, beveled edge rims, recessed telemetry wells"
    );

    companion object {
        fun fromStored(name: String?): UiSurfaceStyle =
            entries.firstOrNull { it.name == name } ?: OBSIDIAN_GLASS
    }
}

/**
 * Selectable animation and atmospheric energy levels.
 */
enum class MotionAtmosphere(
    val displayName: String,
    val shortCode: String,
    val description: String
) {
    EXPRESSIVE_LIVING(
        displayName = "Expressive",
        shortCode = "LIVE",
        description = "Orbital rings, breathing halo, harmonic pulses, staggered reveals"
    ),
    SMOOTH_SPRING(
        displayName = "Smooth Spring",
        shortCode = "CALM",
        description = "Crisp low-overshoot springs with subtle ambient glow"
    ),
    ULTRA_CALM(
        displayName = "Ultra Calm",
        shortCode = "STILL",
        description = "Minimal static cockpit with zero idle motion or shimmer"
    );

    companion object {
        fun fromStored(name: String?): MotionAtmosphere =
            entries.firstOrNull { it.name == name } ?: EXPRESSIVE_LIVING
    }
}

val LocalUiSurfaceStyle = staticCompositionLocalOf { UiSurfaceStyle.OBSIDIAN_GLASS }
val LocalMotionAtmosphere = staticCompositionLocalOf { MotionAtmosphere.EXPRESSIVE_LIVING }
