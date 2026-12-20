package com.example.voice

import java.util.Locale

enum class VoiceGender(val label: String) {
    FEMALE("Female"),
    MALE("Male"),
    NEUTRAL("Neutral"),
}

enum class VoiceSource(val label: String) {
    GEMINI_NEURAL("Gemini Neural"),
    OFFLINE_PHONE("Offline Phone"),
}

data class GeminiVoice(
    val name: String,
    val gender: VoiceGender,
    val styleTag: String,
    val pitchTag: String = "Balanced",
    val description: String = "$name · $styleTag (${gender.label})",
    val isFavorite: Boolean = false,
)

data class OfflineVoiceInfo(
    val id: String,
    val label: String,
    val localeTag: String,
    val gender: VoiceGender,
    val isNetworkRequired: Boolean = false,
    val latency: Int = 0,
)

object GeminiVoiceCatalog {

    val PREBUILT_FEMALE_VOICES: List<GeminiVoice> = listOf(
        GeminiVoice("Zephyr", VoiceGender.FEMALE, "Bright", "Medium-High"),
        GeminiVoice("Kore", VoiceGender.FEMALE, "Firm", "Balanced"),
        GeminiVoice("Leda", VoiceGender.FEMALE, "Youthful", "High"),
        GeminiVoice("Aoede", VoiceGender.FEMALE, "Breezy", "Medium-High"),
        GeminiVoice("Callirrhoe", VoiceGender.FEMALE, "Easy-going", "Balanced"),
        GeminiVoice("Autonoe", VoiceGender.FEMALE, "Bright", "High"),
        GeminiVoice("Despina", VoiceGender.FEMALE, "Smooth", "Balanced"),
        GeminiVoice("Erinome", VoiceGender.FEMALE, "Clear", "Balanced"),
        GeminiVoice("Laomedeia", VoiceGender.FEMALE, "Upbeat", "Medium-High"),
        GeminiVoice("Achernar", VoiceGender.FEMALE, "Soft", "Low-Mid"),
        GeminiVoice("Gacrux", VoiceGender.FEMALE, "Mature", "Low-Mid"),
        GeminiVoice("Vindemiatrix", VoiceGender.FEMALE, "Gentle", "Balanced"),
        GeminiVoice("Sulafat", VoiceGender.FEMALE, "Warm", "Balanced"),
    )

    val PREBUILT_MALE_VOICES: List<GeminiVoice> = listOf(
        GeminiVoice("Puck", VoiceGender.MALE, "Upbeat", "Medium-High"),
        GeminiVoice("Charon", VoiceGender.MALE, "Informative", "Balanced"),
        GeminiVoice("Fenrir", VoiceGender.MALE, "Excitable", "High"),
        GeminiVoice("Orus", VoiceGender.MALE, "Firm", "Balanced"),
        GeminiVoice("Enceladus", VoiceGender.MALE, "Breathy", "Balanced"),
        GeminiVoice("Iapetus", VoiceGender.MALE, "Clear", "Balanced"),
        GeminiVoice("Umbriel", VoiceGender.MALE, "Easy-going", "Mid"),
        GeminiVoice("Algieba", VoiceGender.MALE, "Smooth", "Mid"),
        GeminiVoice("Algenib", VoiceGender.MALE, "Gravelly", "Low"),
        GeminiVoice("Rasalgethi", VoiceGender.MALE, "Informative", "Balanced"),
        GeminiVoice("Alnilam", VoiceGender.MALE, "Firm", "Mid-Low"),
        GeminiVoice("Schedar", VoiceGender.MALE, "Even", "Balanced"),
        GeminiVoice("Pulcherrima", VoiceGender.MALE, "Forward", "Mid"),
        GeminiVoice("Achird", VoiceGender.MALE, "Friendly", "Mid-High"),
        GeminiVoice("Zubenelgenubi", VoiceGender.MALE, "Casual", "Balanced"),
        GeminiVoice("Sadachbia", VoiceGender.MALE, "Lively", "High"),
        GeminiVoice("Sadaltager", VoiceGender.MALE, "Knowledgeable", "Mid-Low"),
    )

    val ALL_PREBUILT_VOICES: List<GeminiVoice> = PREBUILT_FEMALE_VOICES + PREBUILT_MALE_VOICES

    fun findVoice(name: String?): GeminiVoice? {
        if (name.isNullOrBlank()) return null
        val clean = name.trim()
        return ALL_PREBUILT_VOICES.firstOrNull { it.name.equals(clean, ignoreCase = true) }
    }

    fun randomVoice(gender: VoiceGender? = null): GeminiVoice {
        val candidates = when (gender) {
            VoiceGender.FEMALE -> PREBUILT_FEMALE_VOICES
            VoiceGender.MALE -> PREBUILT_MALE_VOICES
            else -> ALL_PREBUILT_VOICES
        }
        return candidates.random()
    }

    fun filterVoices(
        query: String = "",
        genderFilter: VoiceGender? = null,
        favoritesOnly: Boolean = false,
        favoriteNames: Set<String> = emptySet(),
    ): List<GeminiVoice> {
        val q = query.trim().lowercase(Locale.US)
        return ALL_PREBUILT_VOICES.filter { voice ->
            val matchesGender = genderFilter == null || voice.gender == genderFilter
            val isFav = favoriteNames.contains(voice.name)
            val matchesFav = !favoritesOnly || isFav
            val matchesQuery = q.isEmpty() ||
                voice.name.lowercase(Locale.US).contains(q) ||
                voice.styleTag.lowercase(Locale.US).contains(q) ||
                voice.gender.label.lowercase(Locale.US).contains(q)
            matchesGender && matchesFav && matchesQuery
        }
    }

    /**
     * Formats a raw Android TTS voice ID into a clean, human-readable label.
     * E.g. "en-us-x-sfg#female_1-local" -> "English (United States) · Voice 1 (Female)"
     */
    fun formatOfflineVoiceLabel(rawId: String, locale: Locale): String {
        val langName = locale.getDisplayLanguage(Locale.ENGLISH).ifBlank { locale.language }
        val countryName = locale.getDisplayCountry(Locale.ENGLISH)
        val region = if (countryName.isNotBlank()) "$langName ($countryName)" else langName

        val lower = rawId.lowercase(Locale.US)
        val genderStr = when {
            lower.contains("female") || lower.contains("#f") || lower.contains("-f-") -> "Female"
            lower.contains("male") || lower.contains("#m") || lower.contains("-m-") -> "Male"
            else -> "Natural"
        }
        val numberMatch = Regex("""(?:#|[_\-])(?:female|male|voice|network|local)?[_\-]?(\d+)""").find(lower)
        val index = numberMatch?.groupValues?.getOrNull(1) ?: "1"

        return "$region · Voice $index ($genderStr)"
    }
}
