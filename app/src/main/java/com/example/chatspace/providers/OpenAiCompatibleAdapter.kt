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
import java.util.concurrent.TimeUnit

class OpenAiCompatibleAdapter(
    private val client: OkHttpClient = defaultStreamingClient(),
    private val extraHeaders: Map<String, String> = emptyMap(),
) : ChatModelAdapter {

    override suspend fun testConnection(
        config: ModelProviderConfig,
        apiKey: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = ChatHttpErrorFormatter.normalizeBaseUrl(config.baseUrl)
        val modelId = config.modelId.trim()
        val key = apiKey.trim()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Base URL is required."))
        if (modelId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Model ID is required."))
        if (key.isBlank()) return@withContext Result.failure(IllegalArgumentException("API key is required."))

        val startedAt = System.currentTimeMillis()
        val payload = JSONObject().apply {
            put("model", modelId)
            put("stream", false)
            put("max_tokens", 16)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "Reply with OK.")
                    },
                ),
            )
        }
        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
        val req = reqBuilder.build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error(ChatHttpErrorFormatter.format(resp.code, extractErrorMessage(bodyStr)))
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
        val modelId = config.modelId.trim()
        val key = apiKey.trim()

        if (baseUrl.isBlank() || modelId.isBlank() || key.isBlank()) {
            trySend(ChatStreamEvent.Failed("Provider Base URL, Model ID, and API key must be configured."))
            close()
            return@callbackFlow
        }

        val bodyJson = buildRequestBody(request, config)
        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
        val httpReq = reqBuilder.build()

        val call = client.newCall(httpReq)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) {
                    trySend(ChatStreamEvent.Failed(e.message ?: "Network error contacting provider."))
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
                        trySend(ChatStreamEvent.Failed("Empty response body from provider."))
                        close()
                        return
                    }
                    try {
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                            var line = reader.readLine()
                            while (line != null && !call.isCanceled()) {
                                parseSseLine(line).forEach { event -> trySend(event) }
                                if (line.trim() == "data: [DONE]") break
                                line = reader.readLine()
                            }
                        }
                        if (!call.isCanceled()) {
                            trySend(ChatStreamEvent.Completed)
                        }
                    } catch (e: Exception) {
                        if (!call.isCanceled()) {
                            trySend(ChatStreamEvent.Failed(e.message ?: "Stream interrupted."))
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
        val msgs = JSONArray()
        request.systemPrompt?.takeIf { it.isNotBlank() }?.let { sys ->
            msgs.put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", sys)
                },
            )
        }
        request.messages.forEach { msg ->
            val roleStr = when (msg.role) {
                ChatRole.USER -> "user"
                ChatRole.ASSISTANT -> "assistant"
                ChatRole.SYSTEM -> "system"
            }
            msgs.put(
                JSONObject().apply {
                    put("role", roleStr)
                    put("content", msg.text)
                },
            )
        }
        return JSONObject().apply {
            put("model", config.modelId.trim())
            put("stream", true)
            put("stream_options", JSONObject().put("include_usage", true))
            put("messages", msgs)
            put("max_tokens", request.maxOutputTokens.coerceIn(64, 16384))
            request.temperature?.let { put("temperature", it) }
            if (config.capabilities.thinking) {
                put("reasoning_effort", mapThinkingEffort(request.thinkingLevel))
            }
        }
    }

    internal fun mapThinkingEffort(level: ThinkingLevelOption): String = when (level) {
        ThinkingLevelOption.EASY -> "low"
        ThinkingLevelOption.MEDIUM -> "medium"
        ThinkingLevelOption.HARD -> "high"
    }

    internal fun parseSseLine(rawLine: String): List<ChatStreamEvent> {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("data:")) return emptyList()
        val data = trimmed.removePrefix("data:").trim()
        if (data.isEmpty() || data == "[DONE]") return emptyList()
        return try {
            val json = JSONObject(data)
            val events = mutableListOf<ChatStreamEvent>()
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val delta = choices.optJSONObject(0)?.optJSONObject("delta")
                if (delta != null) {
                    val reasoning = delta.optString("reasoning_content")
                        .ifEmpty { delta.optString("reasoning") }
                    if (reasoning.isNotEmpty()) {
                        events += ChatStreamEvent.ReasoningDelta(reasoning)
                    }
                    val content = delta.optString("content")
                    if (content.isNotEmpty()) {
                        events += ChatStreamEvent.Delta(content)
                    }
                }
            }
            val usage = json.optJSONObject("usage")
            if (usage != null) {
                val inTok = usage.optInt("prompt_tokens", 0)
                val outTok = usage.optInt("completion_tokens", 0)
                if (inTok > 0 || outTok > 0) {
                    events += ChatStreamEvent.Usage(inTok, outTok)
                }
            }
            events
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractErrorMessage(body: String): String {
        return try {
            val root = JSONObject(body)
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
                ?: body
        } catch (_: Exception) {
            body
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultStreamingClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
