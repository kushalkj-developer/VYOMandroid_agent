package com.example.chatspace.providers

import com.example.chatspace.model.ChatGenerationRequest
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ThinkingLevelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

/**
 * BYO Gemini REST SSE adapter. Keys are sent exclusively via the `x-goog-api-key` header
 * (never in URL query parameters or logs).
 */
class GeminiByoAdapter(
    private val client: OkHttpClient = OpenAiCompatibleAdapter.defaultStreamingClient(),
) : ChatModelAdapter {

    override suspend fun testConnection(
        config: ModelProviderConfig,
        apiKey: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = ChatHttpErrorFormatter.normalizeBaseUrl(config.baseUrl)
        val modelId = normalizeModelId(config.modelId)
        val key = apiKey.trim()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Base URL is required."))
        if (modelId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Model ID is required."))
        if (key.isBlank()) return@withContext Result.failure(IllegalArgumentException("API key is required."))

        val startedAt = System.currentTimeMillis()
        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK.")))
                    },
                ),
            )
            put("generationConfig", JSONObject().put("maxOutputTokens", 16))
        }
        val req = Request.Builder()
            .url("$baseUrl/models/$modelId:generateContent")
            .header("x-goog-api-key", key)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error(ChatHttpErrorFormatter.format(resp.code, extractErrorMessage(raw)))
                }
                val elapsed = System.currentTimeMillis() - startedAt
                "Connected to $modelId (${elapsed} ms)"
            }
        }
    }

    override fun streamChat(
        request: ChatGenerationRequest,
        config: ModelProviderConfig,
        apiKey: String,
    ): Flow<ChatStreamEvent> = callbackFlow {
        val baseUrl = ChatHttpErrorFormatter.normalizeBaseUrl(config.baseUrl)
        val modelId = normalizeModelId(config.modelId)
        val key = apiKey.trim()
        if (baseUrl.isBlank() || modelId.isBlank() || key.isBlank()) {
            trySend(ChatStreamEvent.Failed("Provider Base URL, Model ID, and API key must be configured."))
            close()
            return@callbackFlow
        }

        val bodyJson = buildRequestBody(request, config)
        val httpReq = Request.Builder()
            .url("$baseUrl/models/$modelId:streamGenerateContent?alt=sse")
            .header("x-goog-api-key", key)
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(httpReq)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) {
                    trySend(ChatStreamEvent.Failed(e.message ?: "Network error contacting Gemini endpoint."))
                }
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        trySend(
                            ChatStreamEvent.Failed(
                                message = ChatHttpErrorFormatter.format(resp.code, extractErrorMessage(errBody)),
                                httpCode = resp.code,
                            ),
                        )
                        close()
                        return
                    }
                    val stream = resp.body?.byteStream()
                    if (stream == null) {
                        trySend(ChatStreamEvent.Failed("Empty response stream."))
                        close()
                        return
                    }
                    try {
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                            var line = reader.readLine()
                            while (line != null && !call.isCanceled()) {
                                parseSseLine(line).forEach { event -> trySend(event) }
                                line = reader.readLine()
                            }
                        }
                        if (!call.isCanceled()) {
                            trySend(ChatStreamEvent.Completed)
                        }
                    } catch (e: Exception) {
                        if (!call.isCanceled()) {
                            trySend(ChatStreamEvent.Failed(e.message ?: "Gemini stream interrupted."))
                        }
                    } finally {
                        close()
                    }
                }
            }
        })

        awaitClose {
            call.cancel()
        }
    }

    internal fun buildRequestBody(
        request: ChatGenerationRequest,
        config: ModelProviderConfig,
    ): JSONObject {
        val contents = JSONArray()
        request.messages.forEach { msg ->
            if (msg.role == ChatRole.SYSTEM) return@forEach
            val roleStr = if (msg.role == ChatRole.ASSISTANT) "model" else "user"
            contents.put(
                JSONObject().apply {
                    put("role", roleStr)
                    put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                },
            )
        }
        val genConfig = JSONObject().apply {
            put("maxOutputTokens", request.maxOutputTokens.coerceIn(64, 16384))
            request.temperature?.let { put("temperature", it) }
            if (config.capabilities.thinking) {
                put(
                    "thinkingConfig",
                    JSONObject().apply {
                        put("thinkingLevel", mapThinkingLevel(request.thinkingLevel))
                        put("includeThoughts", true)
                    },
                )
            }
        }
        return JSONObject().apply {
            request.systemPrompt?.takeIf { it.isNotBlank() }?.let { sys ->
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))),
                )
            }
            put("contents", contents)
            put("generationConfig", genConfig)
        }
    }

    internal fun mapThinkingLevel(level: ThinkingLevelOption): String = when (level) {
        ThinkingLevelOption.EASY -> "LOW"
        ThinkingLevelOption.MEDIUM -> "MEDIUM"
        ThinkingLevelOption.HARD -> "HIGH"
    }

    internal fun parseSseLine(rawLine: String): List<ChatStreamEvent> {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("data:")) return emptyList()
        val data = trimmed.removePrefix("data:").trim()
        if (data.isEmpty() || data == "[DONE]") return emptyList()
        return try {
            val root = JSONObject(data)
            val events = mutableListOf<ChatStreamEvent>()
            val candidates = root.optJSONArray("candidates")
            if (candidates != null && candidates.length() > 0) {
                val parts = candidates.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        val text = part.optString("text")
                        if (text.isEmpty()) continue
                        if (part.optBoolean("thought", false)) {
                            events += ChatStreamEvent.ReasoningDelta(text)
                        } else {
                            events += ChatStreamEvent.Delta(text)
                        }
                    }
                }
            }
            val usage = root.optJSONObject("usageMetadata")
            if (usage != null) {
                val inTok = usage.optInt("promptTokenCount", 0)
                val outTok = usage.optInt("candidatesTokenCount", 0)
                if (inTok > 0 || outTok > 0) {
                    events += ChatStreamEvent.Usage(inTok, outTok)
                }
            }
            events
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalizeModelId(raw: String): String =
        raw.trim().removePrefix("models/")

    private fun extractErrorMessage(body: String): String {
        return try {
            val root = JSONObject(body)
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: body
        } catch (_: Exception) {
            body
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
