package com.example.launcher.theme

import androidx.annotation.DrawableRes
import com.example.R
import org.json.JSONObject

enum class PseudoOsIconMask {
    SQUIRCLE,
    SOFT_ROUND,
    AQUA_ROUND,
    CIRCLE,
}

enum class PseudoOsId(
    val displayName: String,
    val shortBadge: String,
    val brandLine: String,
    val subtitle: String,
    val iconMask: PseudoOsIconMask,
    @param:DrawableRes val heroDrawableRes: Int,
) {
    VYOM_DEFAULT(
        displayName = "VYOM Default",
        shortBadge = "VYOM",
        brandLine = "Orbital Neural HUD",
        subtitle = "Your original VYOM orbital physics launcher, untouched",
        iconMask = PseudoOsIconMask.CIRCLE,
        heroDrawableRes = R.drawable.jarvis_orb_icon_1797638357005,
    ),
    ONE_UI(
        displayName = "One UI",
        shortBadge = "ONE UI",
        brandLine = "Samsung One UI 7 Style",
        subtitle = "Top breathing space, bold rounded header, squircle icons & capsule dock",
        iconMask = PseudoOsIconMask.SQUIRCLE,
        heroDrawableRes = R.drawable.img_os_oneui_header_1798709570781,
    ),
    HYPER_OS(
        displayName = "HyperOS",
        shortBadge = "HYPER",
        brandLine = "Xiaomi HyperOS 2 Style",
        subtitle = "Frosted glass cards, vivid rounded-rect icons & vertical sliders",
        iconMask = PseudoOsIconMask.SOFT_ROUND,
        heroDrawableRes = R.drawable.img_os_hyperos_header_1798709571171,
    ),
    COLOR_OS(
        displayName = "ColorOS",
        shortBadge = "COLOR",
        brandLine = "OPPO Aquamorphic Style",
        subtitle = "Liquid aqua gradients, balanced fluid grid & side edge tab",
        iconMask = PseudoOsIconMask.AQUA_ROUND,
        heroDrawableRes = R.drawable.img_os_coloros_header_1798709571763,
    ),
    NOTHING_OS(
        displayName = "Nothing OS",
        shortBadge = "NOTHING",
        brandLine = "Monochrome Dot Matrix",
        subtitle = "Dot-matrix clock, crimson active dot, circular monochrome grid & widgets",
        iconMask = PseudoOsIconMask.CIRCLE,
        heroDrawableRes = R.drawable.img_os_nothing_header_1798709571473,
    ),
    PIXEL(
        displayName = "Pixel",
        shortBadge = "PIXEL",
        brandLine = "Material You Style",
        subtitle = "At a Glance header, tonal stadium pills, bottom search pill & clean circles",
        iconMask = PseudoOsIconMask.CIRCLE,
        heroDrawableRes = R.drawable.img_os_pixel_header_1798709572386,
    ),
}

enum class PseudoOsVariant(
    val id: String,
    val displayName: String,
    val description: String,
) {
    CLASSIC("classic", "Classic", "Authentic flagship OS colors and glass depth"),
    DARK_GLASS("dark_glass", "Dark Glass", "Deeper smoked translucent cards over the live orb"),
    VIVID("vivid", "Vivid", "Stronger accent glow and crisp contrast rings"),
    MINIMAL("minimal", "Minimal", "Airier borders and calmer neutral surfaces");

    companion object {
        fun fromId(raw: String?): PseudoOsVariant =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: CLASSIC
    }
}

data class PseudoOsConfig(
    val activeOs: PseudoOsId = PseudoOsId.VYOM_DEFAULT,
    val variantId: String = PseudoOsVariant.CLASSIC.id,
    val enableGlassBlur: Boolean = true,
    val showDynamicIsland: Boolean = false,
    val showEdgePanel: Boolean = false,
    val enableCustomControlCentre: Boolean = false,
    val enableCustomNotificationShade: Boolean = false,
    val enableCustomLockAod: Boolean = false,
    val enableBootSplash: Boolean = false,
    val monochromeIconsEnabled: Boolean = false,
    val iconPackPackage: String = "",
) {
    val variant: PseudoOsVariant
        get() = PseudoOsVariant.fromId(variantId)

    val isPseudoOsActive: Boolean
        get() = activeOs != PseudoOsId.VYOM_DEFAULT

    fun toJson(): JSONObject = JSONObject().apply {
        put("activeOs", activeOs.name)
        put("variantId", variant.id)
        put("enableGlassBlur", enableGlassBlur)
        put("showDynamicIsland", showDynamicIsland)
        put("showEdgePanel", showEdgePanel)
        put("enableCustomControlCentre", enableCustomControlCentre)
        put("enableCustomNotificationShade", enableCustomNotificationShade)
        put("enableCustomLockAod", enableCustomLockAod)
        put("enableBootSplash", enableBootSplash)
        put("monochromeIconsEnabled", monochromeIconsEnabled)
        put("iconPackPackage", iconPackPackage)
    }

    companion object {
        fun fromJson(obj: JSONObject?): PseudoOsConfig {
            if (obj == null) return PseudoOsConfig()
            val os = runCatching {
                PseudoOsId.valueOf(obj.optString("activeOs", PseudoOsId.VYOM_DEFAULT.name))
            }.getOrDefault(PseudoOsId.VYOM_DEFAULT)
            val variant = PseudoOsVariant.fromId(obj.optString("variantId", PseudoOsVariant.CLASSIC.id))
            return PseudoOsConfig(
                activeOs = os,
                variantId = variant.id,
                enableGlassBlur = obj.optBoolean("enableGlassBlur", true),
                showDynamicIsland = obj.optBoolean("showDynamicIsland", false),
                showEdgePanel = obj.optBoolean("showEdgePanel", false),
                enableCustomControlCentre = obj.optBoolean("enableCustomControlCentre", false),
                enableCustomNotificationShade = obj.optBoolean("enableCustomNotificationShade", false),
                enableCustomLockAod = obj.optBoolean("enableCustomLockAod", false),
                enableBootSplash = obj.optBoolean("enableBootSplash", false),
                monochromeIconsEnabled = obj.optBoolean("monochromeIconsEnabled", false),
                iconPackPackage = obj.optString("iconPackPackage", ""),
            )
        }
    }
}
