package com.example.vyomcore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class VyomApiResponse(
    val ok: Boolean,
    val text: String,
    val usedSlot: VyomApiProjectSlot,
    val usedFallbackKey: Boolean = false,
    val fromCache: Boolean = false,
    val httpStatus: Int = 0,
    val errorMessage: String = "",
)

data class HttpPostResult(
    val statusCode: Int,
    val body: String,
    val errorBody: String = "",
)

/**
 * 5-project Gemini REST client:
 * - Reads the dedicated API key for [VyomApiProjectSlot] (API-1..API-5) via [slotKeyProvider]
 *   (no hardcoded keys — comes from encrypted on-device storage / .env BuildConfig).
 * - Switches automatically to [fallbackKeyProvider] when the primary key fails or returns HTTP 429.
 * - Caches identical requests in-memory to avoid duplicate API calls.
 */
class VyomApiClient(
    private val slotKeyProvider: (VyomApiProjectSlot) -> String?,
    private val fallbackKeyProvider: (VyomApiProjectSlot) -> String? = { null },
    private val modelForSlot: (VyomApiProjectSlot) -> String = { DEFAULT_FREE_MODEL },
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val onWorkflowStage: (badge: String, isAlert: Boolean) -> Unit = { _, _ -> },
    private val httpPost: suspend (url: String, apiKey: String, jsonBody: String) -> HttpPostResult = ::defaultHttpPost,
) {
    private data class CacheEntry(val text: String, val storedAtMs: Long)

    private val responseCache = ConcurrentHashMap<String, CacheEntry>()

    suspend fun generate(
        slot: VyomApiProjectSlot,
        systemPrompt: String,
        userPrompt: String,
        useCache: Boolean = true,
    ): VyomApiResponse {
        val cleanUser = userPrompt.trim()
        val model = modelForSlot(slot).trim().ifBlank { DEFAULT_FREE_MODEL }
        val cacheKey = "${slot.slotId}|$model|${cleanUser.lowercase(Locale.US).replace(WHITESPACE, " ")}"

        if (useCache) {
            responseCache[cacheKey]?.let { entry ->
                if (System.currentTimeMillis() - entry.storedAtMs <= cacheTtlMs) {
                    onWorkflowStage("CACHE → ${slot.badge}", false)
                    return VyomApiResponse(
                        ok = true,
                        text = entry.text,
                        usedSlot = slot,
                        fromCache = true,
                        httpStatus = 200,
                    )
                } else {
                    responseCache.remove(cacheKey)
                }
            }
        }

        val primaryKey = slotKeyProvider(slot)?.trim().orEmpty()
        val fallbackKey = fallbackKeyProvider(slot)?.trim().orEmpty()
            .takeIf { it.isNotEmpty() && it != primaryKey }.orEmpty()

        if (primaryKey.isEmpty() && fallbackKey.isEmpty()) {
            onWorkflowStage("${slot.badge} KEY MISSING", true)
            return VyomApiResponse(
                ok = false,
                text = "",
                usedSlot = slot,
                errorMessage = "${slot.badge} (${slot.title}) API key is not set in Settings.",
            )
        }

        val endpoint = "$GEMINI_BASE_URL/models/$model:generateContent"
        val payload = buildGenerateContentPayload(systemPrompt, cleanUser)

        // Try primary key first if configured.
        if (primaryKey.isNotEmpty()) {
            onWorkflowStage("${slot.badge} CALLING", false)
            val primaryRes = runCatching { httpPost(endpoint, primaryKey, payload) }
                .getOrElse { err -> HttpPostResult(0, "", err.message ?: "network error") }
            if (primaryRes.statusCode in 200..299) {
                val extracted = extractCandidateText(primaryRes.body)
                if (extracted.isNotBlank()) {
                    if (useCache) putCache(cacheKey, extracted)
                    return VyomApiResponse(
                        ok = true,
                        text = extracted,
                        usedSlot = slot,
                        httpStatus = primaryRes.statusCode,
                    )
                }
            }
            val shouldSwitch = primaryRes.statusCode == 429 || primaryRes.statusCode !in 200..299
            if (!shouldSwitch || fallbackKey.isEmpty()) {
                val reason = if (primaryRes.statusCode == 429) {
                    "${slot.badge} hit rate limit (429) and no fallback key is set."
                } else {
                    "${slot.badge} request failed (HTTP ${primaryRes.statusCode})."
                }
                onWorkflowStage("${slot.badge} ERROR ${primaryRes.statusCode}", true)
                return VyomApiResponse(
                    ok = false,
                    text = "",
                    usedSlot = slot,
                    httpStatus = primaryRes.statusCode,
                    errorMessage = reason,
                )
            }
            onWorkflowStage("${slot.badge} 429 → FALLBACK", true)
        }

        // Fallback key path (when primary hit 429/error or was unset).
        val fbRes = runCatching { httpPost(endpoint, fallbackKey, payload) }
            .getOrElse { err -> HttpPostResult(0, "", err.message ?: "network error") }
        if (fbRes.statusCode in 200..299) {
            val extracted = extractCandidateText(fbRes.body)
            if (extracted.isNotBlank()) {
                if (useCache) putCache(cacheKey, extracted)
                return VyomApiResponse(
                    ok = true,
                    text = extracted,
                    usedSlot = slot,
                    usedFallbackKey = primaryKey.isNotEmpty(),
                    httpStatus = fbRes.statusCode,
                )
            }
        }
        onWorkflowStage("${slot.badge} FALLBACK FAIL", true)
        return VyomApiResponse(
            ok = false,
            text = "",
            usedSlot = slot,
            usedFallbackKey = primaryKey.isNotEmpty(),
            httpStatus = fbRes.statusCode,
            errorMessage = "${slot.badge} fallback request failed (HTTP ${fbRes.statusCode}).",
        )
    }

    fun clearCache() {
        responseCache.clear()
    }

    private fun putCache(key: String, text: String) {
        if (responseCache.size >= MAX_CACHE_ENTRIES) responseCache.clear()
        responseCache[key] = CacheEntry(text = text, storedAtMs = System.currentTimeMillis())
    }

    internal fun buildGenerateContentPayload(systemPrompt: String, userPrompt: String): String {
        val escSys = escapeJson(systemPrompt)
        val escUser = escapeJson(userPrompt)
        return """{"system_instruction":{"parts":[{"text":"$escSys"}]},"contents":[{"role":"user","parts":[{"text":"$escUser"}]}]}"""
    }

    internal fun extractCandidateText(rawJson: String): String {
        // Pure-Kotlin text extractor so tests work identically on Android and pure JVM.
        val parsedViaAndroid = runCatching {
            val obj = JSONObject(rawJson)
            val candidates = obj.optJSONArray("candidates") ?: JSONArray()
            val first = candidates.optJSONObject(0)
            val content = first?.optJSONObject("content")
            val parts = content?.optJSONArray("parts") ?: JSONArray()
            buildString {
                for (i in 0 until parts.length()) {
                    val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                    if (t.isNotBlank()) {
                        if (isNotEmpty()) append('\n')
                        append(t)
                    }
                }
            }.trim()
        }.getOrNull()
        if (!parsedViaAndroid.isNullOrBlank()) return parsedViaAndroid

        val match = TEXT_FIELD_REGEX.find(rawJson) ?: return ""
        return unescapeJson(match.groupValues[1]).trim()
    }

    private fun escapeJson(value: String): String = buildString(value.length + 16) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun unescapeJson(value: String): String = value
        .replace("\\n", "\n")
        .replace("\\r", "\r")
        .replace("\\t", "\t")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")

    companion object {
        const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        const val DEFAULT_FREE_MODEL = "gemini-2.5-flash"
        const val DEFAULT_CACHE_TTL_MS = 5 * 60_000L
        private const val MAX_CACHE_ENTRIES = 128
        private val WHITESPACE = Regex("\\s+")
        private val TEXT_FIELD_REGEX = Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"")

        suspend fun defaultHttpPost(
            url: String,
            apiKey: String,
            jsonBody: String,
        ): HttpPostResult = withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            try {
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = runCatching {
                    (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                if (code in 200..299) {
                    HttpPostResult(code, body)
                } else {
                    HttpPostResult(code, "", body)
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}
