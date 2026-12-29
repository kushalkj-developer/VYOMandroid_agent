package com.example.vyomcore

import kotlinx.coroutines.CancellationException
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
    val isTimeoutOrNetwork: Boolean = false,
)

data class HttpPostResult(
    val statusCode: Int,
    val body: String,
    val errorBody: String = "",
    val isTimeoutOrNetwork: Boolean = false,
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
    private val httpPostWithTimeout: (suspend (url: String, apiKey: String, jsonBody: String, connectTimeoutMs: Int, readTimeoutMs: Int) -> HttpPostResult)? = null,
    private val httpPost: suspend (url: String, apiKey: String, jsonBody: String) -> HttpPostResult = ::defaultHttpPost,
) {
    private data class CacheEntry(val text: String, val storedAtMs: Long)

    private val responseCache = ConcurrentHashMap<String, CacheEntry>()

    suspend fun generate(
        slot: VyomApiProjectSlot,
        systemPrompt: String,
        userPrompt: String,
        useCache: Boolean = true,
        maxOutputTokens: Int = 0,
        disableThinking: Boolean = false,
        jsonOnly: Boolean = false,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
    ): VyomApiResponse {
        val cleanUser = userPrompt.trim()
        val model = modelForSlot(slot).trim()
        if (model.isEmpty()) {
            onWorkflowStage("${slot.badge} MODEL UNSET", true)
            return VyomApiResponse(
                ok = false,
                text = "",
                usedSlot = slot,
                httpStatus = 0,
                errorMessage = "${slot.badge} (${slot.title}) has no valid model from the fetched list.",
            )
        }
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
        val payload = buildGenerateContentPayload(
            systemPrompt = systemPrompt,
            userPrompt = cleanUser,
            model = model,
            maxOutputTokens = maxOutputTokens,
            disableThinking = disableThinking,
            jsonOnly = jsonOnly,
        )
        val invokePost: suspend (String, String, String) -> HttpPostResult = { url, key, body ->
            val customTimeoutPost = httpPostWithTimeout
            if (customTimeoutPost != null) {
                customTimeoutPost(url, key, body, connectTimeoutMs, readTimeoutMs)
            } else {
                httpPost(url, key, body)
            }
        }

        // Try primary key first if configured.
        if (primaryKey.isNotEmpty()) {
            onWorkflowStage("${slot.badge} CALLING", false)
            val primaryRes = try {
                invokePost(endpoint, primaryKey, payload)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                HttpPostResult(
                    statusCode = 0,
                    body = "",
                    errorBody = "${err::class.java.simpleName}: ${err.message ?: "network error"}",
                    isTimeoutOrNetwork = true,
                )
            }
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
                val isNetOrTimeout = primaryRes.isTimeoutOrNetwork ||
                    primaryRes.statusCode == 408 ||
                    primaryRes.statusCode == 504
                val reason = formatTechnicalFailure(slot, primaryRes, isFallback = false)
                onWorkflowStage("${slot.badge} ERROR ${primaryRes.statusCode}", true)
                return VyomApiResponse(
                    ok = false,
                    text = "",
                    usedSlot = slot,
                    httpStatus = primaryRes.statusCode,
                    errorMessage = reason,
                    isTimeoutOrNetwork = isNetOrTimeout,
                )
            }
            onWorkflowStage("${slot.badge} 429 → FALLBACK", true)
        }

        // Fallback key path (when primary hit 429/error or was unset).
        val fbRes = try {
            invokePost(endpoint, fallbackKey, payload)
        } catch (e: CancellationException) {
            throw e
        } catch (err: Throwable) {
            HttpPostResult(
                statusCode = 0,
                body = "",
                errorBody = "${err::class.java.simpleName}: ${err.message ?: "network error"}",
                isTimeoutOrNetwork = true,
            )
        }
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
            errorMessage = formatTechnicalFailure(slot, fbRes, isFallback = true),
            isTimeoutOrNetwork = fbRes.isTimeoutOrNetwork ||
                fbRes.statusCode == 408 ||
                fbRes.statusCode == 504,
        )
    }

    private fun formatTechnicalFailure(
        slot: VyomApiProjectSlot,
        res: HttpPostResult,
        isFallback: Boolean,
    ): String {
        val prefix = if (isFallback) "${slot.badge} fallback" else slot.badge
        val detail = res.errorBody.trim().replace(WHITESPACE, " ").take(100)
        return when {
            res.statusCode == 429 -> "$prefix hit rate limit (HTTP 429)."
            res.statusCode in 401..403 -> "$prefix API key rejected (HTTP ${res.statusCode})."
            res.isTimeoutOrNetwork || res.statusCode == 408 || res.statusCode == 504 -> {
                if (detail.isNotEmpty()) "$prefix network/timeout (HTTP ${res.statusCode}): $detail"
                else "$prefix network/timeout (HTTP ${res.statusCode})."
            }
            res.statusCode in 200..299 -> "$prefix returned empty response (HTTP ${res.statusCode})."
            else -> "$prefix request failed (HTTP ${res.statusCode})."
        }
    }

    fun clearCache() {
        responseCache.clear()
    }

    private fun putCache(key: String, text: String) {
        if (responseCache.size >= MAX_CACHE_ENTRIES) responseCache.clear()
        responseCache[key] = CacheEntry(text = text, storedAtMs = System.currentTimeMillis())
    }

    internal fun buildGenerateContentPayload(
        systemPrompt: String,
        userPrompt: String,
        model: String = "",
        maxOutputTokens: Int = 0,
        disableThinking: Boolean = false,
        jsonOnly: Boolean = false,
    ): String {
        val escSys = escapeJson(systemPrompt)
        val escUser = escapeJson(userPrompt)
        val genConfigJson = if (maxOutputTokens > 0 || disableThinking || jsonOnly) {
            val fields = mutableListOf<String>()
            if (jsonOnly) fields += "\"responseMimeType\":\"application/json\""
            if (maxOutputTokens > 0) fields += "\"maxOutputTokens\":$maxOutputTokens"
            if (disableThinking) {
                fields += "\"temperature\":0"
                val lowerModel = model.lowercase(Locale.US)
                when {
                    lowerModel.contains("gemini-3") && lowerModel.contains("pro") ->
                        fields += "\"thinkingConfig\":{\"thinkingLevel\":\"LOW\"}"
                    lowerModel.contains("gemini-3") ->
                        fields += "\"thinkingConfig\":{\"thinkingLevel\":\"MINIMAL\"}"
                    lowerModel.contains("gemini-2.5-flash") ->
                        fields += "\"thinkingConfig\":{\"thinkingBudget\":0}"
                }
            }
            ""","generationConfig":{${fields.joinToString(",")}}"""
        } else {
            ""
        }
        return """{"system_instruction":{"parts":[{"text":"$escSys"}]},"contents":[{"role":"user","parts":[{"text":"$escUser"}]}]$genConfigJson}"""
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
        const val DEFAULT_CONNECT_TIMEOUT_MS = 8_000
        const val DEFAULT_READ_TIMEOUT_MS = 20_000
        private const val MAX_CACHE_ENTRIES = 128
        private val WHITESPACE = Regex("\\s+")
        private val TEXT_FIELD_REGEX = Regex("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"")

        suspend fun defaultHttpPost(
            url: String,
            apiKey: String,
            jsonBody: String,
        ): HttpPostResult = defaultHttpPostWithTimeout(
            url = url,
            apiKey = apiKey,
            jsonBody = jsonBody,
            connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS,
            readTimeoutMs = DEFAULT_READ_TIMEOUT_MS,
        )

        suspend fun defaultHttpPostWithTimeout(
            url: String,
            apiKey: String,
            jsonBody: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
        ): HttpPostResult = withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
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
