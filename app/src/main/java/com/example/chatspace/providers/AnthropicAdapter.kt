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

class AnthropicAdapter(
    private val client: OkHttpClient = OpenAiCompatibleAdapter.defaultStreamingClient(),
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
        val req = Request.Builder()
            .url("$baseUrl/messages")
            .header("x-api-key", key)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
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
        val modelId = config.modelId.trim()
        val key = apiKey.trim()
        if (baseUrl.isBlank() || modelId.isBlank() || key.isBlank()) {
            trySend(ChatStreamEvent.Failed("Provider Base URL, Model ID, and API key must be configured."))
            close()
            return@callbackFlow
        }

        val bodyJson = buildRequestBody(request, config)
        val httpReq = Request.Builder()
            .url("$baseUrl/messages")
            .header("x-api-key", key)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = client.newCall(httpReq)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) {
                    trySend(ChatStreamEvent.Failed(e.message ?: "Network error contacting Anthropic endpoint."))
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
                            trySend(ChatStreamEvent.Failed(e.message ?: "Anthropic stream interrupted."))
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
        request.messages.forEach { msg ->
            if (msg.role == ChatRole.SYSTEM) return@forEach
            val roleStr = if (msg.role == ChatRole.ASSISTANT) "assistant" else "user"
            msgs.put(
                JSONObject().apply {
                    put("role", roleStr)
                    put("content", msg.text)
                },
            )
        }
        val thinkingBudget = if (config.capabilities.thinking) {
            mapThinkingBudgetTokens(request.thinkingLevel)
        } else {
            0
        }
        val safeMaxTokens = maxOf(
            request.maxOutputTokens.coerceIn(64, 32768),
            if (thinkingBudget > 0) thinkingBudget + 1024 else 64,
        )
        return JSONObject().apply {
            put("model", config.modelId.trim())
            put("stream", true)
            put("max_tokens", safeMaxTokens)
            request.systemPrompt?.takeIf { it.isNotBlank() }?.let { put("system", it) }
            put("messages", msgs)
            if (thinkingBudget > 0) {
                put(
                    "thinking",
                    JSONObject().apply {
                        put("type", "enabled")
                        put("budget_tokens", thinkingBudget)
                    },
                )
            } else {
                request.temperature?.let { put("temperature", it) }
            }
        }
    }

    internal fun mapThinkingBudgetTokens(level: ThinkingLevelOption): Int = when (level) {
        ThinkingLevelOption.EASY -> 2048
        ThinkingLevelOption.MEDIUM -> 8192
        ThinkingLevelOption.HARD -> 16384
    }

    internal fun parseSseLine(rawLine: String): List<ChatStreamEvent> {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("data:")) return emptyList()
        val data = trimmed.removePrefix("data:").trim()
        if (data.isEmpty()) return emptyList()
        return try {
            val root = JSONObject(data)
            val events = mutableListOf<ChatStreamEvent>()
            when (root.optString("type")) {
                "content_block_delta" -> {
                    val delta = root.optJSONObject("delta") ?: return emptyList()
                    when (delta.optString("type")) {
                        "text_delta" -> {
                            val text = delta.optString("text")
                            if (text.isNotEmpty()) events += ChatStreamEvent.Delta(text)
                        }
                        "thinking_delta" -> {
                            val thought = delta.optString("thinking")
                            if (thought.isNotEmpty()) events += ChatStreamEvent.ReasoningDelta(thought)
                        }
                    }
                }
                "message_start" -> {
                    val usage = root.optJSONObject("message")?.optJSONObject("usage")
                    val inTok = usage?.optInt("input_tokens", 0) ?: 0
                    if (inTok > 0) events += ChatStreamEvent.Usage(inTok, 0)
                }
                "message_delta" -> {
                    val usage = root.optJSONObject("usage")
                    val outTok = usage?.optInt("output_tokens", 0) ?: 0
                    if (outTok > 0) events += ChatStreamEvent.Usage(0, outTok)
                }
                "error" -> {
                    val msg = root.optJSONObject("error")?.optString("message")
                        ?.takeIf { it.isNotBlank() } ?: "Provider returned stream error."
                    events += ChatStreamEvent.Failed(msg)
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
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: body
        } catch (_: Exception) {
            body
        }
    }

    companion object {
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
