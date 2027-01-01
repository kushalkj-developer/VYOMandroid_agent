package com.example.chatspace.router

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class VyomSmartRouter(
    private val keyStore: VyomKeyPoolStore,
) {
    fun getRankedCandidates(request: UnifiedAiRequest): List<PoolKeyConfig> {
        val keys = keyStore.loadKeys()

        val eligible = keys.filter { key ->
            if (!key.isEnabled) return@filter false
            if (key.isInCooldown) return@filter false

            val metrics = keyStore.getMetrics(key.id)
            if (key.rpmLimit > 0 && metrics.requestsMinute >= key.rpmLimit) return@filter false
            if (key.rpdLimit > 0 && metrics.requestsToday >= key.rpdLimit) return@filter false

            if (request.requiredVision && !key.provider.hasVision) return@filter false
            if (request.requiredTools && !key.provider.hasTools) return@filter false
            true
        }

        if (eligible.isEmpty()) return emptyList()

        val mode = keyStore.getRoutingMode()
        val pinnedId = keyStore.getPinnedKeyId()

        return when (mode) {
            RoutingMode.MANUAL_PIN -> {
                val pinned = eligible.firstOrNull { it.id == pinnedId }
                if (pinned != null) {
                    listOf(pinned) + (eligible - pinned)
                } else {
                    sortBalanced(eligible)
                }
            }
            RoutingMode.FASTEST -> {
                eligible.sortedWith(
                    compareBy<PoolKeyConfig> { it.provider.latencyTier }
                        .thenBy { keyStore.getMetrics(it.id).avgLatencyMs.takeIf { lat -> lat > 0 } ?: 9999L }
                        .thenByDescending { it.rpmLimit - keyStore.getMetrics(it.id).requestsMinute },
                )
            }
            RoutingMode.SMARTEST -> {
                eligible.sortedWith(
                    compareByDescending<PoolKeyConfig> { it.provider.intelligenceTier }
                        .thenByDescending { it.rpmLimit - keyStore.getMetrics(it.id).requestsMinute }
                        .thenBy { it.provider.latencyTier },
                )
            }
            RoutingMode.BALANCED -> sortBalanced(eligible)
        }
    }

    private fun sortBalanced(keys: List<PoolKeyConfig>): List<PoolKeyConfig> {
        return keys.sortedByDescending { key ->
            val metrics = keyStore.getMetrics(key.id)
            val rpmHeadroom = ((key.rpmLimit - metrics.requestsMinute).toFloat() / key.rpmLimit.coerceAtLeast(1)).coerceIn(0f, 1f)
            val rpdHeadroom = ((key.rpdLimit - metrics.requestsToday).toFloat() / key.rpdLimit.coerceAtLeast(1)).coerceIn(0f, 1f)
            (rpmHeadroom * 0.4f) + (rpdHeadroom * 0.3f) + (key.provider.intelligenceTier * 0.2f) - (key.provider.latencyTier * 0.1f)
        }
    }

    fun execute(request: UnifiedAiRequest): Flow<UnifiedAiStreamEvent> = flow {
        val candidates = getRankedCandidates(request)
        if (candidates.isEmpty()) {
            val allKeys = keyStore.loadKeys()
            val msg = when {
                allKeys.isEmpty() ->
                    "No API keys in pool. Open Settings > Models to add keys for Gemini, Groq, OpenRouter, Cerebras, etc."
                allKeys.none { it.isEnabled } ->
                    "All API keys in the pool are disabled. Enable at least one in Settings > Models."
                request.requiredVision && allKeys.none { it.isEnabled && it.provider.hasVision } ->
                    "No vision-capable key in pool. Add a Gemini, OpenRouter, GitHub Models, or Zhipu key for image analysis."
                request.requiredTools && allKeys.none { it.isEnabled && it.provider.hasTools } ->
                    "No tool-capable key in pool. Add a compatible key in Settings > Models."
                allKeys.any { it.isEnabled && it.isInCooldown } -> {
                    val shortest = allKeys.filter { it.isEnabled && it.isInCooldown }.minOf { it.cooldownRemainingSeconds }
                    "All keys currently rate-limited. Next key ready in ${shortest}s."
                }
                else ->
                    "All keys reached their minute/daily limit. Please wait a moment."
            }
            emit(UnifiedAiStreamEvent.Error(message = msg, isExhausted = true))
            return@flow
        }

        val estimatedPromptTokens = estimatePromptTokens(request)
        var success = false
        val errors = mutableListOf<String>()

        for (i in candidates.indices) {
            val candidate = candidates[i]
            val apiKey = if (candidate.isKeyless) {
                candidate.provider.anonymousKeySentinel.orEmpty()
            } else {
                val decrypted = keyStore.decryptKey(candidate)
                if (decrypted.isNullOrBlank()) {
                    errors.add("${candidate.displayTitle}: Decryption failed")
                    continue
                }
                decrypted
            }

            val startTime = System.currentTimeMillis()
            var promptTokens = 0
            var completionTokens = 0
            var outputChars = 0
            var receivedAnyText = false

            try {
                val result = callOpenAiCompatibleStream(
                    candidate = candidate,
                    apiKey = apiKey,
                    request = request,
                    onDelta = { text, isReasoning ->
                        if (!receivedAnyText) {
                            receivedAnyText = true
                            emit(
                                UnifiedAiStreamEvent.Selected(
                                    keyLabel = candidate.displayTitle,
                                    modelId = candidate.modelId,
                                    provider = candidate.provider,
                                ),
                            )
                        }
                        outputChars += text.length
                        if (isReasoning) {
                            emit(UnifiedAiStreamEvent.ReasoningDelta(text))
                        } else {
                            emit(UnifiedAiStreamEvent.Delta(text))
                        }
                    },
                    onTokens = { pTok, cTok ->
                        if (pTok > 0) promptTokens = pTok
                        if (cTok > 0) completionTokens = cTok
                    },
                )

                if (result.isSuccess) {
                    val finalPromptTokens = if (promptTokens > 0) promptTokens else estimatedPromptTokens
                    val finalCompletionTokens = if (completionTokens > 0) completionTokens else (outputChars / 4).coerceAtLeast(if (outputChars > 0) 1 else 0)
                    val latency = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                    keyStore.recordKeyUsage(
                        id = candidate.id,
                        inputTokens = finalPromptTokens,
                        outputTokens = finalCompletionTokens,
                        latencyMs = latency,
                    )
                    emit(UnifiedAiStreamEvent.Usage(finalPromptTokens, finalCompletionTokens))
                    emit(UnifiedAiStreamEvent.Completed)
                    success = true
                    break
                } else {
                    val err = result.exceptionOrNull()
                    val httpCode = (err as? ApiException)?.httpCode ?: 0
                    val retryAfterSeconds = (err as? ApiException)?.retryAfterSeconds
                    val safeMsg = sanitizeError(err?.message, apiKey)

                    handleFailure(candidate, httpCode, retryAfterSeconds, safeMsg)

                    // Avoid duplicating a partial streamed answer if text was already emitted.
                    if (receivedAnyText) {
                        emit(
                            UnifiedAiStreamEvent.Error(
                                message = "${candidate.displayTitle} stream interrupted: $safeMsg",
                                isExhausted = false,
                            ),
                        )
                        return@flow
                    }

                    if (i < candidates.size - 1) {
                        val next = candidates[i + 1]
                        val reasonText = when (httpCode) {
                            429 -> "HTTP 429 Rate Limit"
                            in 500..599 -> "HTTP $httpCode Server Error"
                            401, 403 -> "HTTP $httpCode Auth Error"
                            else -> safeMsg.ifBlank { "Request error" }
                        }
                        emit(
                            UnifiedAiStreamEvent.Failover(
                                fromKeyLabel = candidate.displayTitle,
                                toKeyLabel = next.displayTitle,
                                reason = reasonText,
                            ),
                        )
                    }
                    errors.add("${candidate.displayTitle}: $safeMsg")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val safeMsg = sanitizeError(t.message, apiKey)
                handleFailure(candidate, 0, null, safeMsg)
                if (receivedAnyText) {
                    emit(
                        UnifiedAiStreamEvent.Error(
                            message = "${candidate.displayTitle} stream interrupted: $safeMsg",
                            isExhausted = false,
                        ),
                    )
                    return@flow
                }
                errors.add("${candidate.displayTitle}: $safeMsg")
            }
        }

        if (!success) {
            emit(
                UnifiedAiStreamEvent.Error(
                    message = "All ${candidates.size} candidate keys failed:\n" + errors.joinToString("\n"),
                    isExhausted = true,
                ),
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun handleFailure(
        candidate: PoolKeyConfig,
        httpCode: Int,
        retryAfterSeconds: Int?,
        message: String?,
    ) {
        val now = System.currentTimeMillis()
        val cooldownMs = when {
            retryAfterSeconds != null && retryAfterSeconds > 0 -> retryAfterSeconds * 1000L
            httpCode == 429 -> 60_000L
            httpCode in 500..599 -> 30_000L
            httpCode in listOf(401, 403) -> 3_600_000L
            else -> 15_000L
        }
        keyStore.setKeyCooldown(
            id = candidate.id,
            cooldownUntilMs = now + cooldownMs,
            reason = message?.take(160) ?: "Error (HTTP $httpCode)",
            httpCode = httpCode.takeIf { it > 0 },
        )
    }

    private suspend fun callOpenAiCompatibleStream(
        candidate: PoolKeyConfig,
        apiKey: String,
        request: UnifiedAiRequest,
        onDelta: suspend (String, Boolean) -> Unit,
        onTokens: (Int, Int) -> Unit,
    ): Result<Unit> {
        val baseUrl = candidate.baseUrl.trim().trimEnd('/')
        val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"

        val jsonPayload = buildOpenAiPayload(candidate.modelId, request)
        var connection: HttpURLConnection? = null

        return try {
            val url = URL(endpoint)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 45_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "text/event-stream, application/json")
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
                if (candidate.provider == ProviderPreset.OPENROUTER) {
                    setRequestProperty("HTTP-Referer", "https://vyom.ai")
                    setRequestProperty("X-Title", "VYOM Mobile")
                }
            }

            OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { it.write(jsonPayload) }

            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                val errorStream = connection.errorStream ?: connection.inputStream
                val errorBody = errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
                val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toIntOrNull()
                return Result.failure(ApiException(responseCode, errorBody, retryAfter))
            }

            val contentType = connection.contentType.orEmpty().lowercase()
            if (contentType.contains("application/json") && !contentType.contains("text/event-stream")) {
                val body = BufferedReader(InputStreamReader(connection.inputStream, StandardCharsets.UTF_8)).use { it.readText() }
                parseNonStreamingJson(body, onDelta, onTokens)
                return Result.success(Unit)
            }

            val rawBuffer = StringBuilder()
            var sawSseEvent = false
            BufferedReader(InputStreamReader(connection.inputStream, StandardCharsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line?.trim().orEmpty()
                    if (l.isEmpty()) continue
                    if (l == "data: [DONE]") break
                    if (l.startsWith("data:")) {
                        sawSseEvent = true
                        val dataJson = l.removePrefix("data:").trim()
                        if (dataJson.isNotEmpty()) {
                            parseChunk(dataJson, onDelta, onTokens)
                        }
                    } else if (!sawSseEvent) {
                        rawBuffer.append(l)
                    }
                }
            }
            if (!sawSseEvent && rawBuffer.isNotEmpty()) {
                parseNonStreamingJson(rawBuffer.toString(), onDelta, onTokens)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private suspend fun parseNonStreamingJson(
        jsonString: String,
        onDelta: suspend (String, Boolean) -> Unit,
        onTokens: (Int, Int) -> Unit,
    ) {
        try {
            val root = JSONObject(jsonString)
            val choices = root.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val msg = choices.getJSONObject(0).optJSONObject("message")
                if (msg != null) {
                    val reasoning = msg.optString("reasoning_content", "")
                    if (reasoning.isNotEmpty()) onDelta(reasoning, true)
                    val content = msg.optString("content", "")
                    if (content.isNotEmpty()) onDelta(content, false)
                }
            }
            val usage = root.optJSONObject("usage")
            if (usage != null) {
                onTokens(usage.optInt("prompt_tokens", 0), usage.optInt("completion_tokens", 0))
            }
        } catch (_: Exception) {
            // ignore non-JSON fallback body
        }
    }

    private suspend fun parseChunk(
        jsonString: String,
        onDelta: suspend (String, Boolean) -> Unit,
        onTokens: (Int, Int) -> Unit,
    ) {
        try {
            val root = JSONObject(jsonString)
            val choices = root.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val firstChoice = choices.getJSONObject(0)
                val delta = firstChoice.optJSONObject("delta")
                if (delta != null) {
                    val reasoning = delta.optString("reasoning_content", "")
                    if (reasoning.isNotEmpty()) {
                        onDelta(reasoning, true)
                    }
                    val content = delta.optString("content", "")
                    if (content.isNotEmpty()) {
                        onDelta(content, false)
                    }
                }
            }
            val usage = root.optJSONObject("usage")
            if (usage != null) {
                val pTok = usage.optInt("prompt_tokens", 0)
                val cTok = usage.optInt("completion_tokens", 0)
                onTokens(pTok, cTok)
            }
        } catch (_: Exception) {
            // ignore malformed SSE line
        }
    }

    private fun buildOpenAiPayload(modelId: String, request: UnifiedAiRequest): String {
        val root = JSONObject()
        root.put("model", modelId)
        root.put("stream", request.stream)
        root.put("temperature", request.temperature)
        root.put("max_tokens", request.maxTokens)

        val messagesArray = JSONArray()

        if (!request.systemPrompt.isNullOrBlank()) {
            messagesArray.put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", request.systemPrompt)
                },
            )
        }

        for (msg in request.messages) {
            val msgObj = JSONObject()
            msgObj.put("role", msg.role)

            if (msg.imageBase64List.isEmpty()) {
                msgObj.put("content", msg.content)
            } else {
                val contentParts = JSONArray()
                contentParts.put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", msg.content)
                    },
                )
                for (img in msg.imageBase64List) {
                    contentParts.put(
                        JSONObject().apply {
                            put("type", "image_url")
                            put(
                                "image_url",
                                JSONObject().apply {
                                    put("url", "data:image/jpeg;base64,$img")
                                },
                            )
                        },
                    )
                }
                msgObj.put("content", contentParts)
            }
            messagesArray.put(msgObj)
        }

        root.put("messages", messagesArray)
        return root.toString()
    }

    private fun estimatePromptTokens(request: UnifiedAiRequest): Int {
        var chars = request.systemPrompt?.length ?: 0
        for (m in request.messages) {
            chars += m.content.length + m.imageBase64List.size * 1024
        }
        return (chars / 4).coerceAtLeast(1)
    }

    private fun sanitizeError(raw: String?, secretKey: String): String {
        val base = raw.orEmpty()
        val redacted = if (secretKey.isNotEmpty()) base.replace(secretKey, "***") else base
        return redacted
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(160)
    }

    class ApiException(
        val httpCode: Int,
        override val message: String,
        val retryAfterSeconds: Int? = null,
    ) : Exception("HTTP $httpCode: $message")
}
