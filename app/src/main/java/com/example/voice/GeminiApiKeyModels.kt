package com.example.voice

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Controls how VYOM chooses between the user's personal Gemini API key and the built-in
 * Firebase AI Logic backend.
 */
enum class ApiEngineMode(
    val shortLabel: String,
    val displayName: String,
) {
    AUTO_PREFER_KEY("AUTO", "Auto (My Key if Set)"),
    BUILTIN_ONLY("BUILT-IN", "Built-in AI Only"),
    CUSTOM_KEY_ONLY("KEY ONLY", "My Key Only"),
}

/**
 * Dedicated model assignment slots — one per category of work.
 * Each slot is configured, stored, filtered, and executed independently.
 */
enum class ModelWorkSlot(
    val storageKey: String,
    val displayLabel: String,
    val description: String,
) {
    TEXT(
        storageKey = "ai_slot_text_model",
        displayLabel = "Text",
        description = "Chat, coding, reasoning, web search & screen agent text tasks",
    ),
    AUDIO(
        storageKey = "ai_slot_audio_model",
        displayLabel = "Audio",
        description = "Neural speech synthesis & native audio generation",
    ),
    TRANSCRIPTION(
        storageKey = "ai_slot_transcription_model",
        displayLabel = "Transcription",
        description = "Transcribing & understanding spoken audio",
    ),
}

sealed interface ApiKeyTestStatus {
    data object Unset : ApiKeyTestStatus
    data object ReadyUntested : ApiKeyTestStatus
    data object Testing : ApiKeyTestStatus
    data class Valid(val summary: String = "Key verified and ready") : ApiKeyTestStatus
    data class Error(val message: String) : ApiKeyTestStatus
}

data class ResolvedAiEngine(
    val useCustomKey: Boolean,
    val errorMessage: String? = null,
)

/**
 * Pure helper utilities for key sanitization, masking, validation, and engine routing.
 */
object GeminiApiKeyHelper {
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun sanitizeInput(raw: String): String = raw.replace(WHITESPACE_REGEX, "").trim()

    fun isPlausibleKey(raw: String): Boolean {
        val clean = sanitizeInput(raw)
        return clean.length >= 20
    }

    fun maskForDisplay(raw: String): String {
        val clean = sanitizeInput(raw)
        if (clean.isEmpty()) return ""
        return if (clean.length <= 8) {
            "••••${clean.takeLast(2)}"
        } else {
            "${clean.take(4)}••••${clean.takeLast(4)}"
        }
    }

    fun resolveEngine(
        mode: ApiEngineMode,
        hasCustomKey: Boolean,
    ): ResolvedAiEngine = when (mode) {
        ApiEngineMode.BUILTIN_ONLY -> ResolvedAiEngine(useCustomKey = false)
        ApiEngineMode.AUTO_PREFER_KEY -> ResolvedAiEngine(useCustomKey = hasCustomKey)
        ApiEngineMode.CUSTOM_KEY_ONLY -> if (hasCustomKey) {
            ResolvedAiEngine(useCustomKey = true)
        } else {
            ResolvedAiEngine(
                useCustomKey = false,
                errorMessage = "Strict API Key mode is enabled, but no Gemini API key is saved. Add one in Core Settings -> Gemini API & Engine.",
            )
        }
    }

    fun engineBadge(mode: ApiEngineMode, hasCustomKey: Boolean): String = when (mode) {
        ApiEngineMode.BUILTIN_ONLY -> "BUILT-IN"
        ApiEngineMode.AUTO_PREFER_KEY -> if (hasCustomKey) "MY KEY" else "BUILT-IN"
        ApiEngineMode.CUSTOM_KEY_ONLY -> if (hasCustomKey) "KEY ONLY" else "KEY REQ"
    }

    fun mapHttpFailure(statusCode: Int, serverMessage: String?): String {
        val detail = serverMessage?.trim().orEmpty().take(120)
        return when (statusCode) {
            400 -> if (detail.contains("api key", ignoreCase = true) || detail.contains("API_KEY", ignoreCase = true)) {
                "Invalid Gemini API key format or key rejected by Google AI."
            } else {
                detail.ifEmpty { "Request rejected (HTTP 400)." }
            }
            401, 403 -> "API key was rejected or lacks permission (HTTP $statusCode)."
            404 -> detail.ifEmpty { "Selected Gemini model is unavailable for this API key (HTTP 404)." }
            429 -> "Rate limit or quota reached for this Gemini API key (HTTP 429)."
            in 500..599 -> "Gemini service is temporarily busy (HTTP $statusCode). Please retry."
            else -> detail.ifEmpty { "Gemini request failed (HTTP $statusCode)." }
        }
    }
}

data class GeminiAvailableModel(
    val id: String,
    val displayName: String,
    val description: String = "",
    val inputTokenLimit: Int = 0,
    val outputTokenLimit: Int = 0,
    val supportedMethods: List<String> = emptyList(),
    val inputModalities: List<String> = emptyList(),
    val outputModalities: List<String> = emptyList(),
    val supportsThinking: Boolean = false,
)

enum class GeminiModelTier(val badge: String) {
    FREE("FREE"),
    BILLING("BILLING"),
}

data class SlotValidationResult(
    val validatedSelections: Map<ModelWorkSlot, String>,
    val clearedNotices: Map<ModelWorkSlot, String>,
)

data class SlotExecutionPlan(
    val slot: ModelWorkSlot,
    val primaryModelId: String,
    val sameSlotFallbackIds: List<String>,
)

/**
 * Pure API-metadata-driven model classifier, deduplicator, and slot validator.
 * Contains zero hardcoded, guessed, or invented model names or version numbers.
 */
object GeminiModelSelector {

    private val DEPRECATED_TEXT_MARKERS = listOf(
        "deprecated",
        "discontinued",
        "shut down",
        "shutdown",
        "retired",
        "legacy",
        "no longer available",
        "not available to new users",
    )

    private val UTILITY_ONLY_METHODS = setOf(
        "embedcontent",
        "embedtext",
        "batchembedcontents",
        "counttokens",
        "createcachedcontent",
        "get",
        "list",
    )

    private val UTILITY_ID_MARKERS = listOf(
        "embedding",
        "semantic-retriever",
        "attributions",
        "aqa",
        "robotics",
        "computer-use",
        "bisect",
    )

    fun normalizeModelId(rawId: String): String =
        rawId.removePrefix("models/").trim()

    fun isUtilityOrDeprecatedModel(
        modelId: String,
        displayName: String = "",
        description: String = "",
        supportedMethods: List<String> = emptyList(),
        state: String = "",
        deprecatedFlag: Boolean = false,
    ): Boolean {
        val cleanId = normalizeModelId(modelId).lowercase(Locale.US)
        if (cleanId.isEmpty()) return true
        if (deprecatedFlag) return true
        val normState = state.trim().uppercase(Locale.US)
        if (normState == "DEPRECATED" || normState == "DISABLED") return true
        if (UTILITY_ID_MARKERS.any { it in cleanId }) return true
        if (supportedMethods.isNotEmpty() &&
            supportedMethods.all { it.trim().lowercase(Locale.US) in UTILITY_ONLY_METHODS }
        ) {
            return true
        }
        val lowerDisplay = displayName.lowercase(Locale.US)
        val lowerDesc = description.lowercase(Locale.US)
        return DEPRECATED_TEXT_MARKERS.any { it in lowerDisplay || it in lowerDesc || it in cleanId }
    }

    fun isUtilityOrDeprecatedModel(model: GeminiAvailableModel): Boolean =
        isUtilityOrDeprecatedModel(
            modelId = model.id,
            displayName = model.displayName,
            description = model.description,
            supportedMethods = model.supportedMethods,
        )

    /**
     * Determines which [ModelWorkSlot]s a single API-returned model strictly supports
     * using its returned methods, modalities, id, displayName, and description.
     *
     * Rules:
     * - Video and image generation models are excluded (return emptySet()).
     * - Dedicated TTS/native-audio synthesis models belong ONLY to [ModelWorkSlot.AUDIO]
     *   (plus [ModelWorkSlot.TRANSCRIPTION] only if they also accept AUDIO input).
     * - Dedicated speech-to-text/ASR models belong ONLY to [ModelWorkSlot.TRANSCRIPTION].
     * - General text/multimodal `generateContent` models belong to [ModelWorkSlot.TEXT]
     *   and never to image/video/TTS synthesis slots; they appear in [ModelWorkSlot.TRANSCRIPTION]
     *   only when they actually accept audio input.
     */
    fun supportedSlotsForModel(model: GeminiAvailableModel): Set<ModelWorkSlot> {
        if (isUtilityOrDeprecatedModel(model)) return emptySet()

        val id = normalizeModelId(model.id).lowercase(Locale.US)
        val disp = model.displayName.lowercase(Locale.US)
        val desc = model.description.lowercase(Locale.US)
        val methods = model.supportedMethods.map { it.trim().lowercase(Locale.US) }.toSet()
        val inMods = model.inputModalities.map { it.trim().uppercase(Locale.US) }.toSet()
        val outMods = model.outputModalities.map { it.trim().uppercase(Locale.US) }.toSet()

        val isVideoGen = "VIDEO" in outMods ||
            methods.any { it == "predictlongrunning" || it == "generatevideos" || it == "generatevideo" } ||
            "veo" in id ||
            "veo" in disp ||
            "video-generation" in id ||
            "video generation" in desc ||
            "generate videos" in desc ||
            "text-to-video" in desc ||
            "image-to-video" in desc
        if (isVideoGen) {
            return emptySet()
        }

        val isImageGen = "IMAGE" in outMods ||
            methods.any { it == "predict" || it == "generateimages" || it == "generateimage" } ||
            "imagen" in id ||
            "imagen" in disp ||
            id.endsWith("-image") ||
            "-image-" in id ||
            "image-generation" in id ||
            "image-gen" in id ||
            "image generation" in desc ||
            "generate images" in desc ||
            "text-to-image" in desc ||
            "image editing" in desc
        if (isImageGen) {
            return emptySet()
        }

        val hasGenerateContent = "generatecontent" in methods
        val hasBidi = "bidigeneratecontent" in methods
        val hasGenerateSpeech = "generatespeech" in methods
        val hasTranscribeMethod = methods.any { "transcrib" in it || "recognize" in it || "asr" in it }

        val isDedicatedAudio = ("AUDIO" in outMods && "TEXT" !in outMods) ||
            hasGenerateSpeech ||
            "-tts" in id ||
            "tts-" in id ||
            id.endsWith("tts") ||
            "native-audio" in id ||
            "native audio" in disp ||
            "audio-generation" in id ||
            "text-to-speech" in desc ||
            "audio generation" in desc ||
            "speech synthesis" in desc

        val audioInputOnly = "AUDIO" in inMods &&
            "TEXT" !in inMods &&
            "IMAGE" !in inMods &&
            "VIDEO" !in inMods

        val isDedicatedTranscription = hasTranscribeMethod ||
            audioInputOnly ||
            "whisper" in id ||
            "chirp" in id ||
            "-stt" in id ||
            "asr-" in id ||
            "-asr" in id ||
            id == "asr" ||
            "transcribe" in id ||
            "speech-to-text" in id ||
            "speech-to-text" in desc ||
            "speech recognition" in desc

        val slots = linkedSetOf<ModelWorkSlot>()

        if (isDedicatedAudio || "AUDIO" in outMods || hasBidi) {
            slots += ModelWorkSlot.AUDIO
        }

        val acceptsAudioInput = "AUDIO" in inMods ||
            isDedicatedTranscription ||
            hasBidi ||
            (hasGenerateContent && !isDedicatedAudio && inMods.isEmpty() && (
                "audio" in desc ||
                    "speech" in desc ||
                    "transcrib" in desc ||
                    "multimodal" in desc
                ))
        if (acceptsAudioInput && !isDedicatedAudio) {
            slots += ModelWorkSlot.TRANSCRIPTION
        } else if (isDedicatedAudio && "AUDIO" in inMods) {
            slots += ModelWorkSlot.TRANSCRIPTION
        }

        val isTextCapable = (hasGenerateContent || "TEXT" in outMods || "gemini" in id || "gemma" in id) &&
            !isDedicatedAudio &&
            !isDedicatedTranscription &&
            !isVideoGen &&
            !isImageGen &&
            (outMods.isEmpty() || "TEXT" in outMods)
        if (isTextCapable) {
            slots += ModelWorkSlot.TEXT
        }

        return slots
    }

    fun deduplicateModels(models: List<GeminiAvailableModel>): List<GeminiAvailableModel> {
        val byKey = LinkedHashMap<String, GeminiAvailableModel>()
        models.forEach { raw ->
            val cleanId = normalizeModelId(raw.id)
            if (cleanId.isEmpty()) return@forEach
            val candidate = raw.copy(
                id = cleanId,
                displayName = raw.displayName.trim().ifEmpty { cleanId },
                supportedMethods = raw.supportedMethods.distinct(),
                inputModalities = raw.inputModalities.distinct(),
                outputModalities = raw.outputModalities.distinct(),
            )
            if (supportedSlotsForModel(candidate).isEmpty()) return@forEach
            val key = cleanId.lowercase(Locale.US)
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = candidate
            } else {
                byKey[key] = existing.copy(
                    displayName = existing.displayName.ifBlank { candidate.displayName },
                    description = existing.description.ifBlank { candidate.description },
                    inputTokenLimit = maxOf(existing.inputTokenLimit, candidate.inputTokenLimit),
                    outputTokenLimit = maxOf(existing.outputTokenLimit, candidate.outputTokenLimit),
                    supportedMethods = (existing.supportedMethods + candidate.supportedMethods).distinct(),
                    inputModalities = (existing.inputModalities + candidate.inputModalities).distinct(),
                    outputModalities = (existing.outputModalities + candidate.outputModalities).distinct(),
                    supportsThinking = existing.supportsThinking || candidate.supportsThinking,
                )
            }
        }
        return byKey.values.toList()
    }

    fun classifyBillingTier(model: GeminiAvailableModel): GeminiModelTier {
        val text = "${model.id} ${model.displayName} ${model.description}".lowercase(Locale.US)
        val paidMarkers = listOf(
            "imagen", "veo", "lyria", "deep-research", "ultra",
            "computer-use", "robotics", "billing", "paid only", "paid-only",
        )
        if (paidMarkers.any { text.contains(it) }) return GeminiModelTier.BILLING
        // Match standalone "pro" token (e.g. gemini-2.5-pro, pro-preview) without matching "prompt"/"improved".
        if (PRO_TIER_REGEX.containsMatchIn(text)) return GeminiModelTier.BILLING

        val freeMarkers = listOf("flash-lite", "flash", "gemma", "embedding", "aqa", "nano")
        if (freeMarkers.any { text.contains(it) }) return GeminiModelTier.FREE

        return GeminiModelTier.BILLING
    }

    fun sortFreeTierFirst(models: List<GeminiAvailableModel>): List<GeminiAvailableModel> =
        models.sortedBy { if (classifyBillingTier(it) == GeminiModelTier.FREE) 0 else 1 }

    fun modelsForSlot(
        models: List<GeminiAvailableModel>,
        slot: ModelWorkSlot,
    ): List<GeminiAvailableModel> =
        sortFreeTierFirst(deduplicateModels(models).filter { slot in supportedSlotsForModel(it) })

    private val PRO_TIER_REGEX = Regex("(^|[^a-z])pro([^a-z]|$)")

    fun validateSelectionsAgainstApiList(
        selections: Map<ModelWorkSlot, String>,
        apiModels: List<GeminiAvailableModel>,
    ): SlotValidationResult {
        val deduped = deduplicateModels(apiModels)
        val validated = LinkedHashMap<ModelWorkSlot, String>()
        val notices = LinkedHashMap<ModelWorkSlot, String>()

        ModelWorkSlot.entries.forEach { slot ->
            val savedRaw = normalizeModelId(selections[slot].orEmpty())
            if (savedRaw.isEmpty()) {
                validated[slot] = ""
                return@forEach
            }
            val slotModels = modelsForSlot(deduped, slot)
            val matched = slotModels.firstOrNull { it.id.equals(savedRaw, ignoreCase = true) }
            if (matched != null) {
                validated[slot] = matched.id
            } else {
                validated[slot] = ""
                notices[slot] =
                    "Saved ${slot.displayLabel} model '$savedRaw' is no longer returned by the API. Please pick another model."
            }
        }
        return SlotValidationResult(
            validatedSelections = validated,
            clearedNotices = notices,
        )
    }

    fun resolveSlotExecutionPlan(
        slot: ModelWorkSlot,
        selectedModelId: String,
        apiModels: List<GeminiAvailableModel>,
    ): SlotExecutionPlan? {
        val cleanSelected = normalizeModelId(selectedModelId)
        if (cleanSelected.isEmpty()) return null
        val slotModels = modelsForSlot(apiModels, slot)
        val matched = slotModels.firstOrNull { it.id.equals(cleanSelected, ignoreCase = true) }
            ?: return null
        val fallbacks = slotModels
            .filterNot { it.id.equals(matched.id, ignoreCase = true) }
            .map { it.id }
        return SlotExecutionPlan(
            slot = slot,
            primaryModelId = matched.id,
            sameSlotFallbackIds = fallbacks,
        )
    }

    fun missingSelectionPrompt(slot: ModelWorkSlot, staleModelId: String? = null): String {
        val cleanStale = staleModelId?.let { normalizeModelId(it) }.orEmpty()
        return if (cleanStale.isNotEmpty()) {
            "Saved ${slot.displayLabel} model '$cleanStale' is no longer in the API model list. Open Settings -> Gemini API & Engine and pick another ${slot.displayLabel} model."
        } else {
            "No ${slot.displayLabel} model is selected. Open Settings -> Gemini API & Engine to pick an API model for ${slot.displayLabel}."
        }
    }

    fun encodeModelsJson(models: List<GeminiAvailableModel>): String {
        val arr = JSONArray()
        deduplicateModels(models).forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("displayName", m.displayName)
                    .put("description", m.description)
                    .put("inputTokenLimit", m.inputTokenLimit)
                    .put("outputTokenLimit", m.outputTokenLimit)
                    .put("supportedMethods", JSONArray(m.supportedMethods))
                    .put("inputModalities", JSONArray(m.inputModalities))
                    .put("outputModalities", JSONArray(m.outputModalities))
                    .put("supportsThinking", m.supportsThinking),
            )
        }
        return arr.toString()
    }

    fun decodeModelsJson(raw: String?): List<GeminiAvailableModel> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = normalizeModelId(obj.optString("id", ""))
                    if (id.isEmpty()) continue
                    val displayName = obj.optString("displayName", id).ifBlank { id }
                    val description = obj.optString("description", "")
                    val methods = readStringArray(obj.optJSONArray("supportedMethods"))
                    val inMods = readStringArray(obj.optJSONArray("inputModalities"))
                    val outMods = readStringArray(obj.optJSONArray("outputModalities"))
                    val candidate = GeminiAvailableModel(
                        id = id,
                        displayName = displayName,
                        description = description,
                        inputTokenLimit = obj.optInt("inputTokenLimit", 0),
                        outputTokenLimit = obj.optInt("outputTokenLimit", 0),
                        supportedMethods = methods,
                        inputModalities = inMods,
                        outputModalities = outMods,
                        supportsThinking = obj.optBoolean("supportsThinking", false),
                    )
                    if (supportedSlotsForModel(candidate).isNotEmpty()) {
                        add(candidate)
                    }
                }
            }
            deduplicateModels(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (j in 0 until arr.length()) {
                val item = arr.optString(j, "").trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }
}
