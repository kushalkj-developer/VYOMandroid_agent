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
    fun pickDefaultFastModel(models: List<GeminiAvailableModel>): String? {
        if (models.isEmpty()) return null
        return models.firstOrNull { it.id.contains("flash-lite", ignoreCase = true) }?.id
            ?: models.firstOrNull {
                it.id.contains("flash", ignoreCase = true) &&
                    !it.id.contains("thinking", ignoreCase = true)
            }?.id
            ?: models.firstOrNull { it.id.contains("helium", ignoreCase = true) }?.id
            ?: models.first().id
    }

    fun pickDefaultHighModel(models: List<GeminiAvailableModel>): String? {
        if (models.isEmpty()) return null
        return models.firstOrNull {
            it.id.contains("-pro", ignoreCase = true) ||
                it.id.endsWith("pro", ignoreCase = true)
        }?.id
            ?: models.firstOrNull { it.id.contains("hydrogen", ignoreCase = true) }?.id
            ?: models.firstOrNull { it.id.contains("ultra", ignoreCase = true) }?.id
            ?: models.firstOrNull { it.id.contains("thinking", ignoreCase = true) }?.id
            ?: models.firstOrNull {
                it.id.contains("flash", ignoreCase = true) &&
                    !it.id.contains("lite", ignoreCase = true)
            }?.id
            ?: models.last().id
    }

    fun encodeModelsJson(models: List<GeminiAvailableModel>): String {
        val arr = org.json.JSONArray()
        models.forEach { m ->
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
                            displayName = obj.optString("displayName", id).ifBlank { id },
                            description = obj.optString("description", ""),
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
