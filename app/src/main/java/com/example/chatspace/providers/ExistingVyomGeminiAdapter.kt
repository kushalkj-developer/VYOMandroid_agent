package com.example.chatspace.providers

import com.example.chatspace.model.ChatGenerationRequest
import com.example.chatspace.model.ModelProviderConfig

/**
 * Optional adapter allowing users to explicitly reuse VYOM's existing configured Gemini
 * project slot key and model ID (never hardcoded, strictly opt-in).
 * Delegates wire streaming to [GeminiByoAdapter] with VYOM's existing Gemini base URL.
 */
class ExistingVyomGeminiAdapter(
    private val keyProvider: () -> String?,
    private val modelIdProvider: () -> String?,
    private val delegate: GeminiByoAdapter = GeminiByoAdapter(),
) : ChatModelAdapter {

    private fun resolvedConfig(config: ModelProviderConfig): ModelProviderConfig {
        val modelId = config.modelId.trim().ifBlank { modelIdProvider()?.trim().orEmpty() }
        return config.copy(
            baseUrl = config.baseUrl.ifBlank { GEMINI_REST_BASE_URL },
            modelId = modelId,
        )
    }

    override suspend fun testConnection(
        config: ModelProviderConfig,
        apiKey: String,
    ): Result<String> {
        val resolvedKey = keyProvider()?.trim().orEmpty()
        if (resolvedKey.isBlank()) {
            return Result.failure(
                IllegalStateException("No existing VYOM Gemini API key found. Add one in Settings > API Engine or create a BYO provider."),
            )
        }
        val effective = resolvedConfig(config)
        if (effective.modelId.isBlank()) {
            return Result.failure(
                IllegalStateException("No VYOM Gemini model selected yet. Refresh Models in Settings > API Engine."),
            )
        }
        return delegate.testConnection(effective, resolvedKey)
    }

    override fun streamChat(
        request: ChatGenerationRequest,
        config: ModelProviderConfig,
        apiKey: String,
    ): kotlinx.coroutines.flow.Flow<ChatStreamEvent> {
        val resolvedKey = keyProvider()?.trim().orEmpty()
        val effective = resolvedConfig(config)
        if (resolvedKey.isBlank() || effective.modelId.isBlank()) {
            return kotlinx.coroutines.flow.flow {
                emit(
                    ChatStreamEvent.Failed(
                        "Existing VYOM Gemini key or model is not configured. Open Settings > API Engine or add a BYO model.",
                    ),
                )
            }
        }
        return delegate.streamChat(request, effective, resolvedKey)
    }

    companion object {
        private const val GEMINI_REST_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }
}
