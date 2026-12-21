package com.example.voice

/**
 * Controls how Z.I.O chooses between the user's personal Gemini API key and the built-in
 * keyless Firebase AI Logic backend.
 */
enum class ApiEngineMode(
    val shortLabel: String,
    val displayName: String,
) {
    AUTO_PREFER_KEY("AUTO", "Auto (My Key if Set)"),
    BUILTIN_ONLY("BUILT-IN", "Built-in AI Only"),
    CUSTOM_KEY_ONLY("KEY ONLY", "My Key Only"),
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
)

object GeminiModelSelector {

    val KNOWN_ACTIVE_FREE_TIER_ORDER = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-4-hydrogen",
    )

    private val BLOCKED_MODEL_SUBSTRINGS = listOf(
        "gemini-4-argon",
        "gemini-1.5",
        "gemini-1.0",
        "gemini-2.0",
        "gemini-pro-vision",
        "embedding",
        "aqa",
        "imagen",
        "veo",
        "-tts",
        "native-audio",
        "robotics",
        "computer-use",
        "bisect",
        "deprecated",
        "legacy",
    )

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

    fun isBlockedOrLegacyModel(
        modelId: String,
        displayName: String = "",
        description: String = "",
    ): Boolean {
        val id = modelId.removePrefix("models/").trim().lowercase(java.util.Locale.US)
        if (id.isEmpty()) return true
        if (id == "gemini-pro" || id.startsWith("gemini-pro-")) return true
        if (BLOCKED_MODEL_SUBSTRINGS.any { it in id }) return true
        val lowerDisplay = displayName.lowercase(java.util.Locale.US)
        val lowerDesc = description.lowercase(java.util.Locale.US)
        return DEPRECATED_TEXT_MARKERS.any { it in lowerDisplay || it in lowerDesc }
    }

    fun isBlockedOrLegacyModel(model: GeminiAvailableModel): Boolean =
        isBlockedOrLegacyModel(
            modelId = model.id,
            displayName = model.displayName,
            description = model.description,
        )

    fun filterActiveModels(models: List<GeminiAvailableModel>): List<GeminiAvailableModel> =
        models.filterNot { isBlockedOrLegacyModel(it) }

    fun isKnownFreeTierActiveModel(modelId: String): Boolean {
        val lower = modelId.removePrefix("models/").trim().lowercase(java.util.Locale.US)
        if (isBlockedOrLegacyModel(lower)) return false
        return KNOWN_ACTIVE_FREE_TIER_ORDER.any { it.equals(lower, ignoreCase = true) } ||
            lower.contains("flash-lite") ||
            lower.contains("flash") ||
            lower.contains("hydrogen") ||
            lower.contains("helium")
    }

    fun pickFallbackModels(
        available: List<GeminiAvailableModel>,
        excludeIds: Set<String>,
    ): List<String> {
        val cleanExcluded = excludeIds.map { it.removePrefix("models/").trim().lowercase(java.util.Locale.US) }.toSet()
        val candidates = filterActiveModels(available).filter { m ->
            m.id.lowercase(java.util.Locale.US) !in cleanExcluded &&
                isKnownFreeTierActiveModel(m.id)
        }
        if (candidates.isEmpty()) return emptyList()

        val ordered = mutableListOf<String>()
        for (preferred in KNOWN_ACTIVE_FREE_TIER_ORDER) {
            candidates.firstOrNull { it.id.equals(preferred, ignoreCase = true) }?.id?.let { id ->
                if (id !in ordered) ordered.add(id)
            }
        }
        candidates.forEach { m ->
            if (m.id !in ordered) ordered.add(m.id)
        }
        return ordered
    }

    fun pickDefaultFastModel(models: List<GeminiAvailableModel>): String? {
        val active = filterActiveModels(models)
        if (active.isEmpty()) return null
        return active.firstOrNull { it.id.equals("gemini-3.5-flash-lite", ignoreCase = true) }?.id
            ?: active.firstOrNull { it.id.contains("flash-lite", ignoreCase = true) }?.id
            ?: active.firstOrNull { it.id.equals("gemini-4-hydrogen", ignoreCase = true) }?.id
            ?: active.firstOrNull { it.id.equals("gemini-3.8-flash", ignoreCase = true) }?.id
            ?: active.firstOrNull {
                it.id.contains("flash", ignoreCase = true) &&
                    !it.id.contains("thinking", ignoreCase = true)
            }?.id
            ?: active.firstOrNull { it.id.contains("helium", ignoreCase = true) }?.id
            ?: active.first().id
    }

    fun pickDefaultHighModel(models: List<GeminiAvailableModel>): String? {
        val active = filterActiveModels(models)
        if (active.isEmpty()) return null
        return active.firstOrNull {
            it.id.contains("-pro", ignoreCase = true) ||
                it.id.endsWith("pro", ignoreCase = true)
        }?.id
            ?: active.firstOrNull { it.id.equals("gemini-3.8-flash", ignoreCase = true) }?.id
            ?: active.firstOrNull { it.id.contains("hydrogen", ignoreCase = true) }?.id
            ?: active.firstOrNull { it.id.contains("ultra", ignoreCase = true) }?.id
            ?: active.firstOrNull { it.id.contains("thinking", ignoreCase = true) }?.id
            ?: active.firstOrNull {
                it.id.contains("flash", ignoreCase = true) &&
                    !it.id.contains("lite", ignoreCase = true)
            }?.id
            ?: active.last().id
    }

    fun encodeModelsJson(models: List<GeminiAvailableModel>): String {
        val arr = org.json.JSONArray()
        filterActiveModels(models).forEach { m ->
            arr.put(
                org.json.JSONObject()
                    .put("id", m.id)
                    .put("displayName", m.displayName)
                    .put("description", m.description)
                    .put("inputTokenLimit", m.inputTokenLimit)
                    .put("outputTokenLimit", m.outputTokenLimit)
                    .put("supportedMethods", org.json.JSONArray(m.supportedMethods)),
            )
        }
        return arr.toString()
    }

    fun decodeModelsJson(raw: String?): List<GeminiAvailableModel> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isEmpty()) continue
                    val displayName = obj.optString("displayName", id).ifBlank { id }
                    val description = obj.optString("description", "")
                    if (isBlockedOrLegacyModel(id, displayName, description)) continue
                    val methodsArr = obj.optJSONArray("supportedMethods")
                    val methods = buildList {
                        if (methodsArr != null) {
                            for (j in 0 until methodsArr.length()) {
                                val m = methodsArr.optString(j, "").trim()
                                if (m.isNotEmpty()) add(m)
                            }
                        }
                    }
                    add(
                        GeminiAvailableModel(
                            id = id,
                            displayName = displayName,
                            description = description,
                            inputTokenLimit = obj.optInt("inputTokenLimit", 0),
                            outputTokenLimit = obj.optInt("outputTokenLimit", 0),
                            supportedMethods = methods,
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
