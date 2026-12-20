package com.example.voice

import java.util.Locale

enum class PresetCategory(val label: String) {
    ACCENT("Accent"),
    EMOTION("Emotion"),
    PERSONA("Persona"),
}

/**
 * Natural voice delivery & style preset for Gemini generative models and offline Android TTS.
 */
data class VoiceStylePreset(
    val id: String,
    val name: String,
    val category: PresetCategory,
    val geminiStyleDirective: String,
    val recommendedGeminiVoice: String,
    val offlineLocale: String,
    val offlinePitch: Float,
    val offlineSpeed: Float,
    val volumeScale: Float = 1.0f,
    val muteHudChimes: Boolean = false,
) {
    fun toLocale(): Locale = Locale.forLanguageTag(offlineLocale)
}

typealias VoiceDeliveryPreset = VoiceStylePreset

data class OfflineAudioParams(
    val localeTag: String,
    val pitch: Float,
    val speed: Float,
    val volumeScale: Float,
    val muteChimes: Boolean,
)

object VoiceStyleDeliveryEngine {

    val BRITISH_BUTLER = VoiceStylePreset(
        id = "british_butler",
        name = "British Butler",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak in a calm, composed British RP accent with crisp wit, polite executive deference, and understated elegance like JARVIS.",
        recommendedGeminiVoice = "Charon",
        offlineLocale = "en-GB",
        offlinePitch = 0.95f,
        offlineSpeed = 1.0f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val WHISPER_MODE = VoiceStylePreset(
        id = "whisper_mode",
        name = "Whisper Mode",
        category = PresetCategory.EMOTION,
        geminiStyleDirective = "Speak in a soft, hushed, quiet whisper with gentle pacing, delicate enunciation, and soothing calm. Keep phrasing concise.",
        recommendedGeminiVoice = "Achernar",
        offlineLocale = "en-US",
        offlinePitch = 0.90f,
        offlineSpeed = 0.88f,
        volumeScale = 0.35f,
        muteHudChimes = true,
    )

    val EXCITED_HYPE = VoiceStylePreset(
        id = "excited_hype",
        name = "Excited / Hype Mode",
        category = PresetCategory.EMOTION,
        geminiStyleDirective = "Speak with high energy, enthusiasm, expressive excitement, and upbeat cadence. Sound animated, motivated, and vibrant.",
        recommendedGeminiVoice = "Puck",
        offlineLocale = "en-US",
        offlinePitch = 1.12f,
        offlineSpeed = 1.12f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val CALM_FOCUS = VoiceStylePreset(
        id = "calm_focus",
        name = "Calm Focus",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak in a warm, steady, soothing pace with concise phrasing, grounding presence, and minimal ornamentation.",
        recommendedGeminiVoice = "Sulafat",
        offlineLocale = "en-US",
        offlinePitch = 0.98f,
        offlineSpeed = 0.95f,
        volumeScale = 0.95f,
        muteHudChimes = false,
    )

    val INDIAN_ENGLISH = VoiceStylePreset(
        id = "indian_english",
        name = "Indian English (Casual)",
        category = PresetCategory.ACCENT,
        geminiStyleDirective = "Speak in a natural, friendly Indian English accent with conversational warmth, crisp consonants, and welcoming clarity.",
        recommendedGeminiVoice = "Fenrir",
        offlineLocale = "en-IN",
        offlinePitch = 1.00f,
        offlineSpeed = 1.02f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val SARCASTIC_SCIFI = VoiceStylePreset(
        id = "sarcastic_scifi",
        name = "Sarcastic Sci-Fi",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak with dry humor, slightly deadpan futuristic AI tone, subtle playful irony, and crisp intellectual wit.",
        recommendedGeminiVoice = "Algenib",
        offlineLocale = "en-US",
        offlinePitch = 0.92f,
        offlineSpeed = 1.00f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val BUILTIN_PRESETS: List<VoiceStylePreset> = listOf(
        BRITISH_BUTLER,
        WHISPER_MODE,
        EXCITED_HYPE,
        CALM_FOCUS,
        INDIAN_ENGLISH,
        SARCASTIC_SCIFI,
    )

    fun defaultPreset(): VoiceStylePreset = BRITISH_BUTLER

    fun findPreset(idOrName: String?): VoiceStylePreset? {
        if (idOrName.isNullOrBlank()) return null
        val query = idOrName.trim().lowercase(Locale.US)
        return BUILTIN_PRESETS.firstOrNull {
            it.id.lowercase(Locale.US) == query ||
                it.name.lowercase(Locale.US) == query ||
                query.contains(it.name.lowercase(Locale.US))
        }
    }

    /**
     * Builds a natural-language delivery prompt directive for custom accents and emotions.
     */
    fun buildCustomDirective(
        accent: String,
        emotion: String,
        intensity: String,
        freeformPrompt: String = "",
    ): String {
        val free = freeformPrompt.trim()
        if (free.isNotEmpty()) return free

        val accentClause = when (accent.trim().lowercase(Locale.US)) {
            "british" -> "with a refined British RP accent"
            "american" -> "with a crisp general American accent"
            "indian" -> "with a warm, articulate Indian English accent"
            "australian" -> "with a friendly, casual Australian accent"
            else -> "with clean neutral articulation"
        }

        val emotionClause = when (emotion.trim().lowercase(Locale.US)) {
            "whisper" -> "in a soft, confidential, quiet whisper"
            "excited" -> "with bright energy and enthusiastic delivery"
            "calm" -> "in a tranquil, soothing, and reassuring tone"
            "serious" -> "in an authoritative, formal, and mission-critical tone"
            "playful" -> "with lighthearted banter, lively wit, and warmth"
            else -> "in a clear, balanced, and confident tone"
        }

        val intensityClause = when (intensity.trim().lowercase(Locale.US)) {
            "subtle" -> "Keep the inflection subtle and natural."
            "expressive" -> "Make the delivery distinctly expressive and prominent."
            else -> "Keep the delivery nicely balanced."
        }

        return "Speak $emotionClause $accentClause. $intensityClause"
    }

    /**
     * Pure function to test whether the given time falls inside the overnight quiet window.
     * E.g. startHour=22 (10 PM), endHour=7 (7 AM).
     */
    fun isWithinNightWindow(
        currentHour: Int,
        currentMinute: Int = 0,
        startHour: Int = 22,
        startMinute: Int = 0,
        endHour: Int = 7,
        endMinute: Int = 0,
    ): Boolean {
        val currentTotal = currentHour * 60 + currentMinute
        val startTotal = startHour * 60 + startMinute
        val endTotal = endHour * 60 + endMinute

        return if (startTotal > endTotal) {
            // Spans midnight, e.g. 22:00 to 07:00
            currentTotal >= startTotal || currentTotal < endTotal
        } else {
            // Same day, e.g. 01:00 to 05:00
            currentTotal in startTotal until endTotal
        }
    }

    fun mapToOfflineParams(preset: VoiceStylePreset): OfflineAudioParams {
        return OfflineAudioParams(
            localeTag = preset.offlineLocale,
            pitch = preset.offlinePitch,
            speed = preset.offlineSpeed,
            volumeScale = preset.volumeScale,
            muteChimes = preset.muteHudChimes,
        )
    }

    /**
     * Injects the active preset style directive into system instruction or user prompt.
     */
    fun injectStyleDirective(baseInstruction: String, directive: String): String {
        if (directive.isBlank()) return baseInstruction
        val prefix = "[VOICE DELIVERY STYLE: $directive]"
        return if (baseInstruction.isBlank()) {
            prefix
        } else {
            "$baseInstruction\n\n$prefix"
        }
    }
}
