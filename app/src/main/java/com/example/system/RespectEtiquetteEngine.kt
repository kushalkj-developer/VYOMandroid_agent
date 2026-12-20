package com.example.system

import android.content.SharedPreferences
import java.util.Calendar

enum class RespectLevel(val label: String, val shortLabel: String, val description: String) {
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
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ULTRA_RESPECTFUL
    }
}

data class RespectEtiquetteConfig(
    val honorific: String = "Sir",
    val respectLevel: RespectLevel = RespectLevel.ULTRA_RESPECTFUL,
    val timeAwareGreetings: Boolean = true,
    val neverRudeOrSlang: Boolean = true,
    val respectfulSignOffs: Boolean = true,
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
        val cleaned = raw.trim().replace(Regex("\\s+"), " ").take(24)
        return cleaned.ifEmpty { "Sir" }
    }

    fun effectiveHonorific(config: RespectEtiquetteConfig): String =
        sanitizeHonorific(config.honorific)

    fun timeGreeting(
        config: RespectEtiquetteConfig,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        val title = effectiveHonorific(config)
        val dayPart = when (hourOfDay) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good evening"
        }
        return when {
            !config.timeAwareGreetings && config.respectLevel == RespectLevel.CASUAL_PEER -> "Hey, $title"
            !config.timeAwareGreetings -> "Hello, $title"
            config.respectLevel == RespectLevel.CASUAL_PEER -> "$dayPart, $title"
            else -> "$dayPart, $title"
        }
    }

    fun acknowledgment(config: RespectEtiquetteConfig): String {
        val title = effectiveHonorific(config)
        return when (config.respectLevel) {
            RespectLevel.ULTRA_RESPECTFUL -> "Certainly, $title."
            RespectLevel.WARM_POLITE -> "Of course, $title."
            RespectLevel.CASUAL_PEER -> "Got it, $title."
        }
    }

    fun taskSignOff(config: RespectEtiquetteConfig): String {
        if (!config.respectfulSignOffs) return ""
        val title = effectiveHonorific(config)
        return when (config.respectLevel) {
            RespectLevel.ULTRA_RESPECTFUL -> "Done, $title. Anything else I can help with?"
            RespectLevel.WARM_POLITE -> "All set, $title. Let me know if you need anything else."
            RespectLevel.CASUAL_PEER -> "Done, $title. Anything else?"
        }
    }

    /**
     * Produces a concise system-prompt block designed to layer cleanly alongside existing
     * Voice Tone/Accent Presets (JARVIS, Whisper, Indian English, etc.) without overwriting them.
     */
    fun buildPromptDirective(
        config: RespectEtiquetteConfig,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String = buildString {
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

    fun applyToOfflineReply(
        baseReply: String,
        config: RespectEtiquetteConfig,
        includeSignOff: Boolean = false,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        val title = effectiveHonorific(config)
        val trimmed = baseReply.trim()
        if (trimmed.isEmpty()) return acknowledgment(config)
        val prefix = when (config.respectLevel) {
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
        return RespectEtiquetteConfig(
            honorific = sanitizeHonorific(prefs.getString(KEY_HONORIFIC, "Sir").orEmpty()),
            respectLevel = RespectLevel.fromName(prefs.getString(KEY_RESPECT_LEVEL, RespectLevel.ULTRA_RESPECTFUL.name)),
            timeAwareGreetings = prefs.getBoolean(KEY_TIME_AWARE_GREETINGS, true),
            neverRudeOrSlang = prefs.getBoolean(KEY_NEVER_RUDE_OR_SLANG, true),
            respectfulSignOffs = prefs.getBoolean(KEY_RESPECTFUL_SIGNOFFS, true),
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
