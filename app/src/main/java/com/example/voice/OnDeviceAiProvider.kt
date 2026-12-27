package com.example.voice

import android.content.Context
import android.os.Build
import com.example.system.OfflineFallbackResponder
import com.example.system.RespectEtiquetteConfig
import com.example.system.RespectEtiquetteEngine
import com.example.system.RespectLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class OnDeviceAiAvailability(val badgeText: String) {
    GEMINI_NANO_READY("Gemini Nano Ready"),
    DOWNLOADABLE("Gemini Nano Downloadable"),
    DOWNLOADING("Downloading Gemini Nano"),
    STANDARD_OFFLINE_FALLBACK("Standard Offline Fallback"),
}

data class OnDeviceAiStatus(
    val availability: OnDeviceAiAvailability,
    val label: String = availability.badgeText,
    val detail: String = "",
    val apiLevel: Int = Build.VERSION.SDK_INT,
    val isGeminiNanoReady: Boolean = availability == OnDeviceAiAvailability.GEMINI_NANO_READY,
)

/**
 * Progressive On-Device Offline AI wrapper designed around Android's ML Kit GenAI
 * (Prompt, Summarization, and Rewriting APIs via AICore on supported API 26+ devices).
 * Safely inspects feature availability (`AVAILABLE` / `DOWNLOADABLE` / `UNAVAILABLE`)
 * via reflection and handles `BUSY` or quota exceptions cleanly without crashing,
 * falling back to VYOM's deterministic local offline responder, extractive
 * summarizer, and etiquette-aware rewriter on unsupported devices/environments.
 */
object OnDeviceAiProvider {

    private const val GENAI_PROMPT_CLASS = "com.google.mlkit.genai.prompt.Generation"
    private const val GENAI_SUMMARIZATION_CLASS = "com.google.mlkit.genai.summarization.Summarization"
    private const val FEATURE_UNAVAILABLE = 0
    private const val FEATURE_DOWNLOADING = 1
    private const val FEATURE_DOWNLOADABLE = 2
    private const val FEATURE_AVAILABLE = 3

    fun probeStatus(context: Context): OnDeviceAiStatus {
        val sdk = Build.VERSION.SDK_INT
        if (sdk < Build.VERSION_CODES.O) {
            return OnDeviceAiStatus(
                availability = OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK,
                label = OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK.badgeText,
                detail = "API $sdk below 26; using VYOM local responder & extractive engine.",
                apiLevel = sdk,
            )
        }

        // Probe ML Kit GenAI Prompt/Summarization classes cleanly at runtime.
        val hasGenAiPrompt = isClassPresent(GENAI_PROMPT_CLASS)
        val hasGenAiSummary = isClassPresent(GENAI_SUMMARIZATION_CLASS)
        if (!hasGenAiPrompt && !hasGenAiSummary) {
            return OnDeviceAiStatus(
                availability = OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK,
                label = OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK.badgeText,
                detail = "AICore / ML Kit GenAI module not installed on this device; VYOM offline engine active.",
                apiLevel = sdk,
            )
        }

        val reflectedFeatureStatus = queryMlKitFeatureStatusSafely(context)
        return when (reflectedFeatureStatus) {
            FEATURE_AVAILABLE -> OnDeviceAiStatus(
                availability = OnDeviceAiAvailability.GEMINI_NANO_READY,
                label = OnDeviceAiAvailability.GEMINI_NANO_READY.badgeText,
                detail = "On-device Gemini Nano / AICore ready for private offline inference.",
                apiLevel = sdk,
            )
            FEATURE_DOWNLOADABLE -> OnDeviceAiStatus(
                availability = OnDeviceAiAvailability.DOWNLOADABLE,
                label = OnDeviceAiAvailability.DOWNLOADABLE.badgeText,
                detail = "AICore model downloadable; using VYOM Standard Offline Fallback until ready.",
                apiLevel = sdk,
            )
            FEATURE_DOWNLOADING -> OnDeviceAiStatus(
                availability = OnDeviceAiAvailability.DOWNLOADING,
                label = OnDeviceAiAvailability.DOWNLOADING.badgeText,
                detail = "Downloading Gemini Nano weights; Standard Offline Fallback active.",
                apiLevel = sdk,
            )
            else -> OnDeviceAiStatus(
                availability = OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK,
                label = OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK.badgeText,
                detail = "Device AICore status unavailable; using VYOM local extractive & offline AI.",
                apiLevel = sdk,
            )
        }
    }

    suspend fun generateOfflinePromptReply(
        context: Context,
        prompt: String,
        etiquetteConfig: RespectEtiquetteConfig = RespectEtiquetteConfig(),
        batteryPercent: Int? = null,
        notesCount: Int = 0,
        weatherSummary: String? = null,
    ): String = withContext(Dispatchers.Default) {
        val status = probeStatus(context)
        if (status.isGeminiNanoReady) {
            tryMlKitPromptSafely(prompt)?.let { return@withContext it }
        }
        OfflineFallbackResponder.buildReply(
            query = prompt,
            batteryPercent = batteryPercent ?: -1,
            charging = false,
            noteCount = notesCount,
            failedUnlockCount = 0,
            cachedWeatherSummary = weatherSummary,
            manualOfflineForced = false,
            etiquetteConfig = etiquetteConfig,
        )
    }

    suspend fun summarizeText(
        context: Context,
        text: String,
        maxSentences: Int = 4,
        focusQuery: String? = null,
    ): String = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext "No readable text found to summarize."

        val status = probeStatus(context)
        if (status.isGeminiNanoReady) {
            tryMlKitPromptSafely("Summarize concisely in $maxSentences bullet points:\n${clean.take(4000)}")
                ?.let { return@withContext it }
        }
        extractiveSummarize(clean, maxSentences = maxSentences, focusQuery = focusQuery)
    }

    suspend fun rewriteWithTone(
        context: Context,
        text: String,
        etiquetteConfig: RespectEtiquetteConfig,
        targetTone: String = "respectful",
    ): String = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext ""
        val status = probeStatus(context)
        if (status.isGeminiNanoReady) {
            tryMlKitPromptSafely("Rewrite the following message in a $targetTone tone:\n${clean.take(2000)}")
                ?.let { return@withContext it }
        }
        val honorific = RespectEtiquetteEngine.effectiveHonorific(etiquetteConfig)
        return@withContext when (etiquetteConfig.respectLevel) {
            RespectLevel.ADAPTIVE_MIRROR -> clean
            RespectLevel.ULTRA_RESPECTFUL -> {
                val polished = clean.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                }
                "Certainly, $honorific. $polished"
            }
            RespectLevel.WARM_POLITE -> {
                val polished = clean.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
                }
                "Happy to help, $honorific: $polished"
            }
            RespectLevel.CASUAL_PEER -> clean
        }
    }

    suspend fun translateOfflineFallback(
        context: Context,
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
    ): String = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext ""
        val status = probeStatus(context)
        if (status.isGeminiNanoReady) {
            tryMlKitPromptSafely("Translate strictly from $sourceLanguage to $targetLanguage without extra commentary:\n$clean")
                ?.let { return@withContext it }
        }
        val lower = clean.lowercase(Locale.US).trimEnd('.', '!', '?')
        val phraseHit = OFFLINE_PHRASEBOOK[targetLanguage.lowercase(Locale.US)]?.get(lower)
        phraseHit ?: "[Offline $targetLanguage] $clean"
    }

    /**
     * Deterministic extractive summarizer combining TF keyword importance, focus query overlap,
     * and positional weighting for clean multi-point summaries without network access.
     */
    fun extractiveSummarize(
        text: String,
        maxSentences: Int = 4,
        focusQuery: String? = null,
    ): String {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return "No content available."

        val rawSentences = normalized
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.length >= 16 }

        if (rawSentences.isEmpty()) return normalized.take(280)
        if (rawSentences.size <= maxSentences) {
            return rawSentences.joinToString(separator = "\n") { "• $it" }
        }

        val wordFreq = HashMap<String, Int>()
        val focusTokens = tokenize(focusQuery.orEmpty()).toSet()
        rawSentences.forEach { sentence ->
            tokenize(sentence).forEach { token ->
                wordFreq[token] = (wordFreq[token] ?: 0) + 1
            }
        }

        val scored = rawSentences.mapIndexed { index, sentence ->
            val tokens = tokenize(sentence)
            val freqScore = tokens.sumOf { wordFreq[it] ?: 0 }.toDouble() / tokens.size.coerceAtLeast(1)
            val focusBoost = if (focusTokens.isNotEmpty()) {
                tokens.count { it in focusTokens } * 3.2
            } else {
                0.0
            }
            val leadBoost = if (index == 0) 2.5 else if (index < 3) 1.0 else 0.0
            val lengthPenalty = if (sentence.length > 260) 0.7 else 1.0
            Triple(index, sentence, (freqScore + focusBoost + leadBoost) * lengthPenalty)
        }

        val top = scored
            .sortedByDescending { it.third }
            .take(maxSentences.coerceAtLeast(1))
            .sortedBy { it.first }
            .map { "• ${it.second}" }

        return top.joinToString("\n")
    }

    private fun tokenize(input: String): List<String> {
        return input.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
    }

    private fun isClassPresent(className: String): Boolean {
        return try {
            Class.forName(className)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun queryMlKitFeatureStatusSafely(context: Context): Int {
        return try {
            val clazz = Class.forName(GENAI_PROMPT_CLASS)
            val getClient = clazz.methods.firstOrNull { it.name == "getClient" && it.parameterCount == 0 }
                ?: return FEATURE_UNAVAILABLE
            val client = getClient.invoke(null) ?: return FEATURE_UNAVAILABLE
            val checkMethod = client.javaClass.methods.firstOrNull {
                it.name == "checkFeatureStatus" && it.parameterCount == 0
            } ?: return FEATURE_UNAVAILABLE
            val taskOrFuture = checkMethod.invoke(client)
            val getMethod = taskOrFuture?.javaClass?.methods?.firstOrNull {
                it.name == "get" && it.parameterCount == 0
            }
            (getMethod?.invoke(taskOrFuture) as? Int) ?: FEATURE_UNAVAILABLE
        } catch (_: Throwable) {
            FEATURE_UNAVAILABLE
        }
    }

    private fun tryMlKitPromptSafely(prompt: String): String? {
        return try {
            val clazz = Class.forName(GENAI_PROMPT_CLASS)
            val getClient = clazz.methods.firstOrNull { it.name == "getClient" && it.parameterCount == 0 }
                ?: return null
            val client = getClient.invoke(null) ?: return null
            val genMethod = client.javaClass.methods.firstOrNull {
                it.name == "generateContent" && it.parameterCount == 1 &&
                    it.parameterTypes[0] == String::class.java
            } ?: return null
            val future = genMethod.invoke(client, prompt)
            val result = future?.javaClass?.methods?.firstOrNull {
                it.name == "get" && it.parameterCount == 0
            }?.invoke(future)
            val text = result?.javaClass?.methods?.firstOrNull {
                it.name == "getText" && it.parameterCount == 0
            }?.invoke(result) as? String
            text?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            // Handles BUSY, quota errors, or unavailable runtime bindings cleanly
            null
        }
    }

    private val STOP_WORDS = setOf(
        "the", "and", "for", "that", "this", "with", "from", "your", "have", "are",
        "was", "were", "will", "would", "there", "their", "about", "which", "when",
        "what", "into", "been", "being", "than", "then", "also", "some", "more",
    )

    private val OFFLINE_PHRASEBOOK: Map<String, Map<String, String>> = mapOf(
        "spanish" to mapOf(
            "hello" to "Hola",
            "good morning" to "Buenos días",
            "thank you" to "Gracias",
            "please" to "Por favor",
            "excuse me" to "Disculpe",
            "where is the restroom" to "¿Dónde está el baño?",
            "how much does this cost" to "¿Cuánto cuesta esto?",
        ),
        "french" to mapOf(
            "hello" to "Bonjour",
            "good morning" to "Bonjour",
            "thank you" to "Merci",
            "please" to "S'il vous plaît",
            "excuse me" to "Excusez-moi",
            "where is the restroom" to "Où sont les toilettes ?",
        ),
        "hindi" to mapOf(
            "hello" to "नमस्ते",
            "good morning" to "सुप्रभात",
            "thank you" to "धन्यवाद",
            "please" to "कृपया",
            "excuse me" to "माफ़ कीजिए",
        ),
        "kannada" to mapOf(
            "hello" to "ನಮಸ್ಕಾರ",
            "thank you" to "ಧನ್ಯವಾದಗಳು",
            "please" to "ದಯವಿಟ್ಟು",
        ),
        "tamil" to mapOf(
            "hello" to "வணக்கம்",
            "thank you" to "நன்றி",
            "please" to "தயவுசெய்து",
        ),
        "telugu" to mapOf(
            "hello" to "నమస్కారం",
            "thank you" to "ధన్యవాదాలు",
            "please" to "దయచేసి",
        ),
    )
}
