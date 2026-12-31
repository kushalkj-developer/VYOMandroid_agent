package com.example.chatspace.providers

import com.example.chatspace.model.ProviderApiType

/**
 * Central registry mapping each [ProviderApiType] to its single [ChatModelAdapter].
 */
class ChatProviderRegistry(
    private val existingVyomKeyProvider: () -> String? = { null },
    private val existingVyomModelProvider: () -> String? = { null },
) {
    private val adapters: Map<ProviderApiType, ChatModelAdapter> by lazy {
        mapOf(
            ProviderApiType.OPENROUTER to OpenAiCompatibleAdapter(
                extraHeaders = mapOf("X-Title" to "VYOM Mobile"),
            ),
            ProviderApiType.NVIDIA to OpenAiCompatibleAdapter(),
            ProviderApiType.GROQ to OpenAiCompatibleAdapter(),
            ProviderApiType.OPENAI_COMPAT to OpenAiCompatibleAdapter(),
            ProviderApiType.GEMINI to GeminiByoAdapter(),
            ProviderApiType.ANTHROPIC to AnthropicAdapter(),
            ProviderApiType.VYOM_GEMINI_REUSE to ExistingVyomGeminiAdapter(
                keyProvider = existingVyomKeyProvider,
                modelIdProvider = existingVyomModelProvider,
            ),
        )
    }

    fun adapterFor(type: ProviderApiType): ChatModelAdapter =
        adapters[type] ?: error("No adapter registered for $type")
}
