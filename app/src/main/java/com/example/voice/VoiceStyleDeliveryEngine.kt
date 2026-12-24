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

    val US_CRISP = VoiceStylePreset(
        id = "us_crisp",
        name = "US Crisp",
        category = PresetCategory.ACCENT,
        geminiStyleDirective = "Speak with crisp enunciation, clean American cadence, articulate precision, and confident clarity.",
        recommendedGeminiVoice = "Charon",
        offlineLocale = "en-US",
        offlinePitch = 0.96f,
        offlineSpeed = 1.0f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val BRITISH_BUTLER = VoiceStylePreset(
        id = "british_butler",
        name = "British Butler",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak in a calm, composed British RP accent with crisp wit, polite executive deference, and understated elegance like JARVIS.",
        recommendedGeminiVoice = "Orus",
        offlineLocale = "en-GB",
        offlinePitch = 0.95f,
        offlineSpeed = 1.0f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val AUSTRALIAN_CALM = VoiceStylePreset(
        id = "australian_calm",
        name = "Australian Calm",
        category = PresetCategory.ACCENT,
        geminiStyleDirective = "Speak with a friendly, relaxed Australian cadence, clear articulation, and warm conversational tone.",
        recommendedGeminiVoice = "Iapetus",
        offlineLocale = "en-AU",
        offlinePitch = 0.98f,
        offlineSpeed = 1.0f,
        volumeScale = 1.0f,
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

    val DEEP_TACTICAL = VoiceStylePreset(
        id = "deep_tactical",
        name = "Deep Tactical",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak in a low, resonant, tactical command voice with authoritative gravity and measured cadence.",
        recommendedGeminiVoice = "Algenib",
        offlineLocale = "en-US",
        offlinePitch = 0.80f,
        offlineSpeed = 0.95f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val AOEDE_BREEZY = VoiceStylePreset(
        id = "aoede_breezy",
        name = "Aoede Breezy",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak with an airy, melodic, friendly and lighthearted cadence with bright enunciation.",
        recommendedGeminiVoice = "Aoede",
        offlineLocale = "en-US",
        offlinePitch = 1.04f,
        offlineSpeed = 1.02f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val KORE_FIRM = VoiceStylePreset(
        id = "kore_firm",
        name = "Kore Firm",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak in a direct, decisive, confident and composed tone with crisp articulation.",
        recommendedGeminiVoice = "Kore",
        offlineLocale = "en-US",
        offlinePitch = 1.02f,
        offlineSpeed = 1.0f,
        volumeScale = 1.0f,
        muteHudChimes = false,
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

    val LEDA_YOUTHFUL = VoiceStylePreset(
        id = "leda_youthful",
        name = "Leda Youthful",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak with cheerful, modern, energetic warmth and bright youthful clarity.",
        recommendedGeminiVoice = "Leda",
        offlineLocale = "en-US",
        offlinePitch = 1.06f,
        offlineSpeed = 1.04f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val ZEPHYR_BRIGHT = VoiceStylePreset(
        id = "zephyr_bright",
        name = "Zephyr Bright",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak with a bright, welcoming, clear and naturally engaging tone with clean presence.",
        recommendedGeminiVoice = "Zephyr",
        offlineLocale = "en-US",
        offlinePitch = 1.05f,
        offlineSpeed = 1.0f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val DESPINA_SMOOTH = VoiceStylePreset(
        id = "despina_smooth",
        name = "Despina Smooth",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak in a polished, silky, serene British cadence with gentle elegance and smooth phrasing.",
        recommendedGeminiVoice = "Despina",
        offlineLocale = "en-GB",
        offlinePitch = 1.01f,
        offlineSpeed = 0.98f,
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

    val WHISPER_MODE = VoiceStylePreset(
        id = "whisper_mode",
        name = "Whisper Mode",
        category = PresetCategory.EMOTION,
        geminiStyleDirective = "Speak in a soft, hushed, quiet whisper with gentle pacing, delicate enunciation, and soothing calm. Keep phrasing concise.",
        recommendedGeminiVoice = "Enceladus",
        offlineLocale = "en-US",
        offlinePitch = 0.94f,
        offlineSpeed = 0.88f,
        volumeScale = 0.35f,
        muteHudChimes = true,
    )

    val GACRUX_MATURE = VoiceStylePreset(
        id = "gacrux_mature",
        name = "Gacrux Mature",
        category = PresetCategory.PERSONA,
        geminiStyleDirective = "Speak with seasoned maturity, steady executive authority, dry wit, and concise gravitas.",
        recommendedGeminiVoice = "Gacrux",
        offlineLocale = "en-US",
        offlinePitch = 0.88f,
        offlineSpeed = 0.96f,
        volumeScale = 1.0f,
        muteHudChimes = false,
    )

    val SARCASTIC_SCIFI = GACRUX_MATURE.copy(
        id = "sarcastic_scifi",
        name = "Sarcastic Sci-Fi",
        geminiStyleDirective = "Speak with dry humor, slightly deadpan futuristic AI tone, subtle playful irony, and crisp intellectual wit.",
    )

    val BUILTIN_PRESETS: List<VoiceStylePreset> = listOf(
        BRITISH_BUTLER,
        US_CRISP,
        AUSTRALIAN_CALM,
        INDIAN_ENGLISH,
        DEEP_TACTICAL,
        AOEDE_BREEZY,
        KORE_FIRM,
        EXCITED_HYPE,
        LEDA_YOUTHFUL,
        ZEPHYR_BRIGHT,
        DESPINA_SMOOTH,
        CALM_FOCUS,
        WHISPER_MODE,
        GACRUX_MATURE,
        SARCASTIC_SCIFI,
    )

    fun defaultPreset(): VoiceStylePreset = BRITISH_BUTLER

    fun findPreset(idOrName: String?): VoiceStylePreset? {
        if (idOrName.isNullOrBlank()) return null
        val query = idOrName.trim().lowercase(Locale.US)
        if (query == "sarcastic_scifi") return SARCASTIC_SCIFI
        return BUILTIN_PRESETS.firstOrNull {
            it.id.lowercase(Locale.US) == query ||
                it.name.lowercase(Locale.US) == query ||
                it.recommendedGeminiVoice.lowercase(Locale.US) == query ||
                query.contains(it.name.lowercase(Locale.US))
        } ?: when (query) {
            "uk_butler" -> BRITISH_BUTLER
            "au_calm" -> AUSTRALIAN_CALM
            "in_clear" -> INDIAN_ENGLISH
            "puck_upbeat" -> EXCITED_HYPE
            "sulafat_warm" -> CALM_FOCUS
            "enceladus_breathy" -> WHISPER_MODE
            else -> null
        }
    }

    fun findPresetForVoiceStyle(style: com.example.live.VoiceStylePreset): VoiceStylePreset {
        return when (style) {
            com.example.live.VoiceStylePreset.US_CRISP -> US_CRISP
            com.example.live.VoiceStylePreset.UK_BUTLER -> BRITISH_BUTLER
            com.example.live.VoiceStylePreset.AU_CALM -> AUSTRALIAN_CALM
            com.example.live.VoiceStylePreset.IN_CLEAR -> INDIAN_ENGLISH
            com.example.live.VoiceStylePreset.DEEP_TACTICAL -> DEEP_TACTICAL
            com.example.live.VoiceStylePreset.AOEDE_BREEZY -> AOEDE_BREEZY
            com.example.live.VoiceStylePreset.KORE_FIRM -> KORE_FIRM
            com.example.live.VoiceStylePreset.PUCK_UPBEAT -> EXCITED_HYPE
            com.example.live.VoiceStylePreset.LEDA_YOUTHFUL -> LEDA_YOUTHFUL
            com.example.live.VoiceStylePreset.ZEPHYR_BRIGHT -> ZEPHYR_BRIGHT
            com.example.live.VoiceStylePreset.DESPINA_SMOOTH -> DESPINA_SMOOTH
            com.example.live.VoiceStylePreset.SULAFAT_WARM -> CALM_FOCUS
            com.example.live.VoiceStylePreset.ENCELADUS_BREATHY -> WHISPER_MODE
            com.example.live.VoiceStylePreset.GACRUX_MATURE -> GACRUX_MATURE
        }
    }

    fun mapToLiveVoicePreset(preset: VoiceStylePreset): com.example.live.VoiceStylePreset {
        return when (preset.id) {
            "us_crisp" -> com.example.live.VoiceStylePreset.US_CRISP
            "british_butler", "uk_butler" -> com.example.live.VoiceStylePreset.UK_BUTLER
            "australian_calm", "au_calm" -> com.example.live.VoiceStylePreset.AU_CALM
            "indian_english", "in_clear" -> com.example.live.VoiceStylePreset.IN_CLEAR
            "deep_tactical" -> com.example.live.VoiceStylePreset.DEEP_TACTICAL
            "aoede_breezy" -> com.example.live.VoiceStylePreset.AOEDE_BREEZY
            "kore_firm" -> com.example.live.VoiceStylePreset.KORE_FIRM
            "excited_hype", "puck_upbeat" -> com.example.live.VoiceStylePreset.PUCK_UPBEAT
            "leda_youthful" -> com.example.live.VoiceStylePreset.LEDA_YOUTHFUL
            "zephyr_bright" -> com.example.live.VoiceStylePreset.ZEPHYR_BRIGHT
            "despina_smooth" -> com.example.live.VoiceStylePreset.DESPINA_SMOOTH
            "calm_focus", "sulafat_warm" -> com.example.live.VoiceStylePreset.SULAFAT_WARM
            "whisper_mode", "enceladus_breathy" -> com.example.live.VoiceStylePreset.ENCELADUS_BREATHY
            "gacrux_mature", "sarcastic_scifi" -> com.example.live.VoiceStylePreset.GACRUX_MATURE
            else -> com.example.live.VoiceStylePreset.entries.firstOrNull {
                it.geminiVoiceName.equals(preset.recommendedGeminiVoice, ignoreCase = true)
            } ?: com.example.live.VoiceStylePreset.US_CRISP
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
