package com.example.chatspace.providers

import com.example.chatspace.model.ChatGenerationRequest
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import kotlinx.coroutines.flow.Flow

sealed interface ChatStreamEvent {
    data class Delta(val text: String) : ChatStreamEvent
    data class ReasoningDelta(val text: String) : ChatStreamEvent
    data class Usage(val inputTokens: Int, val outputTokens: Int) : ChatStreamEvent
    data object Completed : ChatStreamEvent
    data class Failed(val message: String, val httpCode: Int? = null) : ChatStreamEvent
}

/**
 * Single adapter interface for all Chat Space LLM providers.
 * Adding a new provider requires creating one adapter file implementing this interface
 * and registering it in [ChatProviderRegistry].
 */
interface ChatModelAdapter {
    fun capabilities(config: ModelProviderConfig): ModelCapabilities = config.capabilities

    suspend fun testConnection(
        config: ModelProviderConfig,
        apiKey: String,
    ): Result<String>

    fun streamChat(
        request: ChatGenerationRequest,
        config: ModelProviderConfig,
        apiKey: String,
    ): Flow<ChatStreamEvent>
}

object ChatHttpErrorFormatter {
    fun format(statusCode: Int, rawBody: String?): String {
        val snippet = rawBody
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(180)
            .orEmpty()
        return when (statusCode) {
            400 -> if (snippet.isNotBlank()) "Bad request (HTTP 400): $snippet" else "Bad request (HTTP 400)."
            401 -> "Authentication failed (HTTP 401). Check your API key."
            403 -> "Access denied (HTTP 403). Check key permissions or model access."
            404 -> "Endpoint or model not found (HTTP 404). Verify Base URL and Model ID."
            429 -> "Rate limit or quota reached (HTTP 429). Retry shortly."
            in 500..599 -> "Provider server error (HTTP $statusCode). Please retry."
            else -> if (snippet.isNotBlank()) "HTTP $statusCode: $snippet" else "Request failed (HTTP $statusCode)."
        }
    }

    fun normalizeBaseUrl(rawUrl: String): String =
        rawUrl.trim().trimEnd('/')

    fun estimateCostUsd(
        inputTokens: Int,
        outputTokens: Int,
        config: ModelProviderConfig,
    ): Double {
        if (inputTokens <= 0 && outputTokens <= 0) return 0.0
        val inCost = (inputTokens / 1000.0) * config.inputCostPer1kUsd.coerceAtLeast(0.0)
        val outCost = (outputTokens / 1000.0) * config.outputCostPer1kUsd.coerceAtLeast(0.0)
        return inCost + outCost
    }
}
