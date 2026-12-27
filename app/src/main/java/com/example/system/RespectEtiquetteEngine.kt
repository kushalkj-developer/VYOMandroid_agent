package com.example.system

import android.content.SharedPreferences
import java.util.Calendar

enum class RespectLevel(val label: String, val shortLabel: String, val description: String) {
    ADAPTIVE_MIRROR(
        label = "Adaptive Mirror (Natural)",
        shortLabel = "Adaptive",
        description = "Matches your language, tone (casual or formal), vibe, and reply length naturally.",
    ),
    ULTRA_RESPECTFUL(
        label = "Ultra-Respectful (Loyal Butler)",
        shortLabel = "Ultra-Respectful",
        description = "Formal, courteous phrasing such as \"Certainly, Sir\", \"Right away\", and \"At your service\".",
    ),
    WARM_POLITE(
        label = "Warm & Polite",
        shortLabel = "Warm & Polite",
        description = "Respectful, approachable, friendly, and clear in every response.",
    ),
    CASUAL_PEER(
        label = "Casual Peer",
        shortLabel = "Casual Peer",
        description = "Relaxed and collaborative while staying considerate and helpful.",
    );

    companion object {
        fun fromName(raw: String?): RespectLevel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ADAPTIVE_MIRROR
    }
}

data class RespectEtiquetteConfig(
    val honorific: String = "",
    val respectLevel: RespectLevel = RespectLevel.ADAPTIVE_MIRROR,
    val timeAwareGreetings: Boolean = false,
    val neverRudeOrSlang: Boolean = false,
    val respectfulSignOffs: Boolean = false,
)

/**
 * Generates unified respect, honorific, and etiquette directives synced across Gemini prompts,
 * offline fallback replies, earbud announcements, and outgoing auto-replies.
 */
object RespectEtiquetteEngine {

    val PRESET_HONORIFICS = listOf("Sir", "Ma'am", "Boss", "Chief", "Master")

    const val KEY_HONORIFIC = "etiquette_honorific"
    const val KEY_RESPECT_LEVEL = "etiquette_respect_level"
    const val KEY_TIME_AWARE_GREETINGS = "etiquette_time_aware_greetings"
    const val KEY_NEVER_RUDE_OR_SLANG = "etiquette_never_rude_or_slang"
    const val KEY_RESPECTFUL_SIGNOFFS = "etiquette_respectful_signoffs"

    fun sanitizeHonorific(raw: String): String {
        return raw.trim().replace(Regex("\\s+"), " ").take(24)
    }

    fun effectiveHonorific(config: RespectEtiquetteConfig): String {
        val clean = sanitizeHonorific(config.honorific)
        return when {
            clean.isNotEmpty() -> clean
            config.respectLevel == RespectLevel.ADAPTIVE_MIRROR -> ""
            else -> "Sir"
        }
    }

    fun timeGreeting(
        config: RespectEtiquetteConfig,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        val title = effectiveHonorific(config)
        val suffix = if (title.isNotEmpty()) ", $title" else ""
        val dayPart = when (hourOfDay) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good evening"
        }
        return when {
            config.respectLevel == RespectLevel.ADAPTIVE_MIRROR -> if (!config.timeAwareGreetings) "Hey$suffix" else "$dayPart$suffix"
            !config.timeAwareGreetings && config.respectLevel == RespectLevel.CASUAL_PEER -> "Hey$suffix"
            !config.timeAwareGreetings -> "Hello$suffix"
            config.respectLevel == RespectLevel.CASUAL_PEER -> "$dayPart$suffix"
            else -> "$dayPart$suffix"
        }
    }

    fun acknowledgment(config: RespectEtiquetteConfig): String {
        val title = effectiveHonorific(config)
        val suffix = if (title.isNotEmpty()) ", $title" else ""
        return when (config.respectLevel) {
            RespectLevel.ADAPTIVE_MIRROR -> "Got it."
            RespectLevel.ULTRA_RESPECTFUL -> "Certainly$suffix."
            RespectLevel.WARM_POLITE -> "Of course$suffix."
            RespectLevel.CASUAL_PEER -> "Got it$suffix."
        }
    }

    fun taskSignOff(config: RespectEtiquetteConfig): String {
        if (!config.respectfulSignOffs) return ""
        val title = effectiveHonorific(config)
        val suffix = if (title.isNotEmpty()) ", $title" else ""
        return when (config.respectLevel) {
            RespectLevel.ADAPTIVE_MIRROR -> ""
            RespectLevel.ULTRA_RESPECTFUL -> "Done$suffix. Anything else I can help with?"
            RespectLevel.WARM_POLITE -> "All set$suffix. Let me know if you need anything else."
            RespectLevel.CASUAL_PEER -> "Done$suffix. Anything else?"
        }
    }

    /**
     * Produces a concise system-prompt block designed to layer cleanly alongside existing
     * Voice Tone/Accent Presets (JARVIS, Whisper, Indian English, etc.) without overwriting them.
     */
    fun buildPromptDirective(
        config: RespectEtiquetteConfig,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        if (config.respectLevel == RespectLevel.ADAPTIVE_MIRROR) {
            return buildString {
                append("Adaptive Tone & Language Rule: Mirror the user's exact language/script, formality, vibe, and approximate length. ")
                append("If the user is casual, reply casually and directly; if formal, match their formality. ")
                append("Never force over-respectful butler phrasing or honorifics like \"Sir\" unless the user specifically asks for it.")
                val explicitHonorific = sanitizeHonorific(config.honorific)
                if (explicitHonorific.isNotEmpty()) {
                    append(" If natural, you may address the user as \"$explicitHonorific\".")
                }
            }.trim()
        }
        return buildString {
            val title = effectiveHonorific(config)
            append("Respect & Etiquette Protocol: Always address the user respectfully as \"$title\". ")
            when (config.respectLevel) {
                RespectLevel.ULTRA_RESPECTFUL -> append(
                    "Maintain an ultra-respectful loyal butler demeanor using courteous phrases such as " +
                        "\"Certainly, $title\", \"Right away\", and \"At your service\". ",
                )
                RespectLevel.WARM_POLITE -> append(
                    "Maintain a warm, polite, friendly, and clear demeanor at all times. ",
                )
                RespectLevel.CASUAL_PEER -> append(
                    "Maintain a relaxed, respectful peer demeanor that stays helpful and considerate. ",
                )
                RespectLevel.ADAPTIVE_MIRROR -> Unit
            }
            if (config.timeAwareGreetings) {
                append("When greeting the user, use a time-aware greeting such as \"${timeGreeting(config, hourOfDay)}\". ")
            }
            if (config.neverRudeOrSlang) {
                append("Never use rude phrasing, slang, sarcasm that feels dismissive, or abrupt refusals. ")
            }
            if (config.respectfulSignOffs) {
                append("When finishing a task, include a courteous sign-off such as \"${taskSignOff(config)}\".")
            }
        }.trim()
    }

    fun applyToOfflineReply(
        baseReply: String,
        config: RespectEtiquetteConfig,
        includeSignOff: Boolean = false,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        val trimmed = baseReply.trim()
        if (trimmed.isEmpty()) return acknowledgment(config)
        if (config.respectLevel == RespectLevel.ADAPTIVE_MIRROR) {
            return trimmed
        }
        val title = effectiveHonorific(config)
        val prefix = when (config.respectLevel) {
            RespectLevel.ADAPTIVE_MIRROR -> ""
            RespectLevel.ULTRA_RESPECTFUL -> "Certainly, $title. "
            RespectLevel.WARM_POLITE -> "Of course, $title. "
            RespectLevel.CASUAL_PEER -> "$title, "
        }
        val alreadyAddressed = trimmed.startsWith(title, ignoreCase = true) ||
            trimmed.startsWith("Certainly, $title", ignoreCase = true) ||
            trimmed.startsWith("Of course, $title", ignoreCase = true) ||
            trimmed.startsWith(timeGreeting(config, hourOfDay), ignoreCase = true)
        val body = if (alreadyAddressed) trimmed else "$prefix$trimmed"
        val signOff = if (includeSignOff && config.respectfulSignOffs) " ${taskSignOff(config)}" else ""
        return (body + signOff).trim()
    }

    fun loadConfig(prefs: SharedPreferences): RespectEtiquetteConfig {
        val savedLevel = RespectLevel.fromName(
            prefs.getString(KEY_RESPECT_LEVEL, RespectLevel.ADAPTIVE_MIRROR.name),
        )
        val savedHonorific = sanitizeHonorific(prefs.getString(KEY_HONORIFIC, "").orEmpty())
        val defaultExtras = savedLevel != RespectLevel.ADAPTIVE_MIRROR
        return RespectEtiquetteConfig(
            honorific = savedHonorific,
            respectLevel = savedLevel,
            timeAwareGreetings = prefs.getBoolean(KEY_TIME_AWARE_GREETINGS, defaultExtras),
            neverRudeOrSlang = prefs.getBoolean(KEY_NEVER_RUDE_OR_SLANG, defaultExtras),
            respectfulSignOffs = prefs.getBoolean(KEY_RESPECTFUL_SIGNOFFS, defaultExtras),
        )
    }

    fun saveConfig(prefs: SharedPreferences, config: RespectEtiquetteConfig) {
        prefs.edit()
            .putString(KEY_HONORIFIC, sanitizeHonorific(config.honorific))
            .putString(KEY_RESPECT_LEVEL, config.respectLevel.name)
            .putBoolean(KEY_TIME_AWARE_GREETINGS, config.timeAwareGreetings)
            .putBoolean(KEY_NEVER_RUDE_OR_SLANG, config.neverRudeOrSlang)
            .putBoolean(KEY_RESPECTFUL_SIGNOFFS, config.respectfulSignOffs)
            .apply()
    }
}
