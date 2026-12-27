package com.example.voice

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestOptions
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "JarvisAssistantRepo"
private const val FAST_PRIMARY_TIMEOUT_MS = 12_000L
private const val FAST_FALLBACK_TIMEOUT_MS = 20_000L
private const val COMPLEX_PRIMARY_TIMEOUT_MS = 60_000L
private const val COMPLEX_UNGROUNDED_TIMEOUT_MS = 45_000L
private const val COMPLEX_FALLBACK_TIMEOUT_MS = 25_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)
private val SEARCH_TOOL_UNSUPPORTED_PHRASES = listOf(
    "google_search",
    "googlesearch",
    "grounding",
    "search tool",
    "unsupported tool",
)

data class AssistantRuntimeContext(
    val userName: String = "",
    val userCity: String = "",
    val tone: AssistantTone = AssistantTone.CONCISE,
    val savedNotes: List<String> = emptyList(),
    val recalledMemories: List<String> = emptyList(),
    val lowLatencyMode: Boolean = false,
    val proModeEnabled: Boolean = false,
    val rollingSummary: String = "",
    val styleDirective: String = "",
    val etiquetteDirective: String = "",
    val memoryContextBlock: String = "",
    val customMasterPrompt: String = "",
    val activeRulesBlock: String = "",
    val generativeHudCardsEnabled: Boolean = true,
    val accessibilityControlEnabled: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val visionAgentEnabled: Boolean = true,
)

data class StreamedAiResult(
    val text: String,
    val route: QueryRoute,
    val modelName: String,
    val sources: List<GroundingSource> = emptyList(),
    val wasAutoUpgraded: Boolean = false,
    val latencyMs: Long = 0L,
    val totalTokens: Int = 0,
) {
    val routeBadge: String
        get() = when {
            wasAutoUpgraded -> "Auto-upgraded to High"
            route == QueryRoute.COMPLEX -> "High"
            else -> "Fast"
        }
}

data class ResolvedCustomModelPlan(
    val textModel: String,
    val fallbackModels: List<String> = emptyList(),
)

data class ModelAttemptFailure(
    val modelName: String,
    val statusCode: Int?,
    val detail: String,
    val isFallback: Boolean = false,
) {
    fun shortLabel(): String {
        val codeTag = when (statusCode) {
            null, 0 -> "Error"
            408 -> "Timeout"
            else -> "HTTP $statusCode"
        }
        return "$modelName ($codeTag)"
    }
}

object ModelEscalationPolicy {
    const val ESCALATE_TAG = "[[ESCALATE_TO_HIGH]]"

    private val UNCERTAINTY_PHRASES = listOf(
        "beyond my current capabilities",
        "cannot complete this reliably",
        "cannot reliably complete",
        "need a stronger model",
        "too complex for a quick response",
        "context length exceeded",
    )

    private val UNAVAILABLE_MODEL_PHRASES = listOf(
        "no longer available",
        "not available to new users",
        "is not found",
        "not supported for generatecontent",
        "deprecated",
        "cannot be called",
    )

    fun isEscalationTagPrefixCandidate(text: String): Boolean {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty()) return true
        return ESCALATE_TAG.startsWith(trimmed, ignoreCase = true)
    }

    fun stripEscalationTags(text: String): String {
        return text.replace(ESCALATE_TAG, "", ignoreCase = true).trim()
    }

    fun hasUnclosedCodeFence(text: String): Boolean {
        var count = 0
        var idx = text.indexOf("```")
        while (idx >= 0) {
            count++
            idx = text.indexOf("```", idx + 3)
        }
        return count % 2 == 1
    }

    fun shouldEscalateResponse(
        rawText: String,
        finishReason: String?,
    ): Boolean {
        if (rawText.contains(ESCALATE_TAG, ignoreCase = true)) return true
        val cleaned = stripEscalationTags(rawText)
        if (cleaned.isBlank()) return true
        if (finishReason != null && finishReason.equals("MAX_TOKENS", ignoreCase = true)) {
            return true
        }
        if (hasUnclosedCodeFence(cleaned)) return true
        if (cleaned.length < 240) {
            val lower = cleaned.lowercase()
            if (UNCERTAINTY_PHRASES.any { it in lower }) return true
        }
        return false
    }

    fun shouldEscalateFailure(error: Throwable): Boolean {
        if (error is TimeoutCancellationException || error is RequestTimeoutException || error is QuotaExceededException) {
            return true
        }
        if (error is GeminiDirectApiException) {
            if (error.isInvalidKey) return false
            return error.statusCode in listOf(0, 400, 404, 408, 429) || error.statusCode in 500..599
        }
        if (error is ServerException) {
            val msg = error.message.orEmpty().lowercase()
            if ("app check" in msg || "401" in msg || "403" in msg) return false
            return true
        }
        return false
    }

    fun isModelUnavailableOrDeprecatedError(error: Throwable): Boolean {
        if (error is GeminiDirectApiException && error.statusCode == 404) return true
        val msg = error.message.orEmpty().lowercase(java.util.Locale.US)
        return UNAVAILABLE_MODEL_PHRASES.any { it in msg }
    }

    fun toAttemptFailure(
        modelName: String,
        error: Throwable,
        isFallback: Boolean = false,
    ): ModelAttemptFailure = when (error) {
        is TimeoutCancellationException, is RequestTimeoutException -> ModelAttemptFailure(
            modelName = modelName,
            statusCode = 408,
            detail = "Request timed out",
            isFallback = isFallback,
        )
        is GeminiDirectApiException -> ModelAttemptFailure(
            modelName = modelName,
            statusCode = error.statusCode.takeIf { it > 0 },
            detail = error.message.take(140),
            isFallback = isFallback,
        )
        else -> ModelAttemptFailure(
            modelName = modelName,
            statusCode = null,
            detail = error.localizedMessage?.take(140)?.ifBlank { error::class.java.simpleName }
                ?: "Request failed",
            isFallback = isFallback,
        )
    }

    fun formatFailureBannerMessage(failures: List<ModelAttemptFailure>): Pair<Int, String> {
        if (failures.isEmpty()) {
            return 502 to "No Gemini model route succeeded."
        }
        val primary = failures.firstOrNull { !it.isFallback } ?: failures.first()
        val triedLabels = failures.distinctBy { it.modelName }.joinToString(" -> ") { it.shortLabel() }
        val statusCode = primary.statusCode ?: 502
        val message = if (failures.distinctBy { it.modelName }.size == 1) {
            "${primary.shortLabel()}: ${primary.detail}"
        } else {
            "Tried $triedLabels — ${primary.modelName}: ${primary.detail}"
        }
        return statusCode to message
    }

    fun resolveSlotPlan(
        slot: ModelWorkSlot,
        configuredModelId: String,
        available: List<GeminiAvailableModel>,
    ): SlotExecutionPlan? = GeminiModelSelector.resolveSlotExecutionPlan(
        slot = slot,
        selectedModelId = configuredModelId,
        apiModels = available,
    )

    fun resolveCustomModels(
        configuredText: String,
        available: List<GeminiAvailableModel>,
    ): ResolvedCustomModelPlan? {
        val plan = resolveSlotPlan(
            slot = ModelWorkSlot.TEXT,
            configuredModelId = configuredText,
            available = available,
        ) ?: return null
        return ResolvedCustomModelPlan(
            textModel = plan.primaryModelId,
            fallbackModels = plan.sameSlotFallbackIds,
        )
    }
}

/**
 * Smart-routed streaming text + multimodal Gemini client supporting both user API keys
 * (dynamic model selection + automatic Fast->High escalation) and Firebase AI Logic.
 */
class JarvisAssistantRepository(
    private val customApiKeyProvider: () -> String? = { null },
    private val engineModeProvider: () -> ApiEngineMode = { ApiEngineMode.AUTO_PREFER_KEY },
    private val slotModelProvider: (ModelWorkSlot) -> String = { "" },
    private val availableModelsProvider: () -> List<GeminiAvailableModel> = { emptyList() },
    private val onModelsFetched: (List<GeminiAvailableModel>) -> Unit = {},
) {

    private var cachedSignature: String? = null
    private var cachedTextModelName: String = ""
    private var cachedFastModel: GenerativeModel? = null
    private var cachedComplexGroundedModel: GenerativeModel? = null
    private var cachedComplexDeepStandardModel: GenerativeModel? = null
    private var cachedComplexStandardModel: GenerativeModel? = null

    fun resolveSlotPlan(slot: ModelWorkSlot): SlotExecutionPlan? =
        GeminiModelSelector.resolveSlotExecutionPlan(
            slot = slot,
            selectedModelId = slotModelProvider(slot),
            apiModels = availableModelsProvider(),
        )

    private fun requireSlotPlanOrThrow(slot: ModelWorkSlot): SlotExecutionPlan {
        val selected = slotModelProvider(slot)
        return GeminiModelSelector.resolveSlotExecutionPlan(
            slot = slot,
            selectedModelId = selected,
            apiModels = availableModelsProvider(),
        ) ?: throw GeminiDirectApiException(
            statusCode = 400,
            message = GeminiModelSelector.missingSelectionPrompt(
                slot = slot,
                staleModelId = selected.takeIf { it.isNotBlank() },
            ),
        )
    }

    private fun buildConfiguredRoutingDecision(
        rawPrompt: String,
        context: AssistantRuntimeContext,
        hasMultimodal: Boolean = false,
        hasFileAttachment: Boolean = false,
    ): RoutingDecision {
        val plan = resolveSlotPlan(ModelWorkSlot.TEXT)
        val textModel = plan?.primaryModelId.orEmpty()
        return SmartPromptRouter.route(
            rawPrompt = rawPrompt,
            proModeEnabled = context.proModeEnabled,
            hasMultimodal = hasMultimodal,
            textSlotModelName = textModel,
            hasFileAttachment = hasFileAttachment,
        )
    }

    private fun buildProfileSuffix(ctx: AssistantRuntimeContext): String = buildString {
        if (ctx.userName.isNotBlank()) {
            append(" Address the user as ${ctx.userName} when natural.")
        }
        if (ctx.userCity.isNotBlank()) {
            append(" The user's location context is ${ctx.userCity}.")
        }
        if (ctx.savedNotes.isNotEmpty()) {
            append(" Personal memory notes to recall when relevant: ")
            append(ctx.savedNotes.joinToString("; "))
            append(".")
        }
        if (ctx.customMasterPrompt.isNotBlank()) {
            append(" [Custom Master Prompt: ${ctx.customMasterPrompt.trim()}]")
        }
        if (ctx.memoryContextBlock.isNotBlank()) {
            append(" ${ctx.memoryContextBlock}")
        } else {
            if (ctx.recalledMemories.isNotEmpty()) {
                append(" Relevant past episodic memories about the user: ")
                append(ctx.recalledMemories.joinToString("; "))
                append(".")
            }
            if (ctx.rollingSummary.isNotBlank()) {
                append(" Earlier conversation context summary: ")
                append(ctx.rollingSummary)
                append(".")
            }
        }
        if (ctx.activeRulesBlock.isNotBlank()) {
            append(" ${ctx.activeRulesBlock}")
        }
    }

    private fun buildCapabilityTruthBlock(ctx: AssistantRuntimeContext): String = buildString {
        append(" Device Control Capabilities: ")
        if (ctx.accessibilityControlEnabled && ctx.visionAgentEnabled) {
            append(
                "You DO have real Android OS-level UI automation privileges via VYOM's active Accessibility Service" +
                    (if (ctx.overlayPermissionGranted) " and Floating Cursor Overlay" else "") +
                    ". VYOM can open any installed app, inspect screens, tap, type, scroll, prepare drafts, and execute device actions. ",
            )
            append(
                "Never falsely claim that you lack OS privileges or cannot control external apps. " +
                    "Never claim \"Done\", \"Sent\", or completed for an unexecuted action.",
            )
        } else {
            append(
                "VYOM Accessibility Screen Control is currently ${if (ctx.accessibilityControlEnabled) "enabled" else "not yet enabled in Android Settings"} " +
                    "and Floating Overlay permission is ${if (ctx.overlayPermissionGranted) "granted" else "not granted"}. " +
                    "Never falsely claim you completed an unexecuted device action.",
            )
        }
    }

    private fun buildFastSystemInstructionText(ctx: AssistantRuntimeContext): String {
        val toneDirective = when (ctx.tone) {
            AssistantTone.CONCISE ->
                "Match the user's language, tone (casual or formal), vibe, and concise length naturally."
            AssistantTone.TECHNICAL ->
                "Match the user's language with clear, concise technical precision."
            AssistantTone.WITTY ->
                "Match the user's language with light, natural warmth."
        }
        return buildString {
            append("You are VYOM, an Android AI assistant and operator. ")
            append(toneDirective)
            append(" Preserve clean structure: when showing code or commands, use properly indented fenced code blocks (```lang ... ```); use natural spacing and lists where helpful.")
            append(buildCapabilityTruthBlock(ctx))
            append(" If the request requires deep multi-step reasoning, complex coding/math, long-context synthesis, or you cannot answer completely and reliably, respond ONLY with ${ModelEscalationPolicy.ESCALATE_TAG}.")
            if (ctx.etiquetteDirective.isNotBlank()) {
                append(" [${ctx.etiquetteDirective}]")
            }
            if (ctx.styleDirective.isNotBlank()) {
                append(" [Delivery Style Directive: ${ctx.styleDirective}]")
            }
            if (ctx.generativeHudCardsEnabled && !ctx.lowLatencyMode) {
                append(" ${com.example.ui.a2ui.ZioA2uiSchema.systemPromptDirective()}")
            }
            append(buildProfileSuffix(ctx))
        }
    }

    private fun buildFastSystemInstruction(ctx: AssistantRuntimeContext): Content =
        content { text(buildFastSystemInstructionText(ctx)) }

    private fun buildComplexSystemInstructionText(ctx: AssistantRuntimeContext): String {
        val toneDirective = when (ctx.tone) {
            AssistantTone.CONCISE -> "Match the user's language, formality, and vibe while keeping every section tight and high-signal."
            AssistantTone.TECHNICAL -> "Match the user's language using rigorous engineering precision, concrete trade-offs, and exact terminology."
            AssistantTone.WITTY -> "Match the user's language and vibe warmly while remaining thoroughly analytical."
        }
        return buildString {
            append("You are VYOM operating in Deep Reasoning mode inside the VYOM output console. ")
            append(toneDirective)
            append(buildCapabilityTruthBlock(ctx))
            append(" Break complex problems into clear, numbered, step-by-step sections with concise headings. ")
            append("When coding, provide complete, ready-to-run snippets with brief rationale. ")
            append("When answering up-to-date or research questions, synthesize verified facts cleanly and note any uncertainty. ")
            append("Keep formatting readable inside a compact mobile console.")
            if (ctx.etiquetteDirective.isNotBlank()) {
                append(" [${ctx.etiquetteDirective}]")
            }
            if (ctx.styleDirective.isNotBlank()) {
                append(" [Delivery Style Directive: ${ctx.styleDirective}]")
            }
            if (ctx.generativeHudCardsEnabled) {
                append(" ${com.example.ui.a2ui.ZioA2uiSchema.systemPromptDirective()}")
            }
            append(buildProfileSuffix(ctx))
        }
    }

    private fun buildComplexSystemInstruction(ctx: AssistantRuntimeContext): Content =
        content { text(buildComplexSystemInstructionText(ctx)) }

    private fun ensureModels(ctx: AssistantRuntimeContext, textModelName: String) {
        val signature = "${textModelName}|${ctx.userName}|${ctx.userCity}|${ctx.tone.name}|${ctx.savedNotes.joinToString("||")}|${ctx.recalledMemories.joinToString("||")}|${ctx.rollingSummary}|${ctx.customMasterPrompt}|${ctx.memoryContextBlock}|${ctx.activeRulesBlock}|${ctx.etiquetteDirective}|${ctx.styleDirective}|${ctx.generativeHudCardsEnabled}|${ctx.accessibilityControlEnabled}|${ctx.overlayPermissionGranted}|${ctx.visionAgentEnabled}"
        if (cachedSignature == signature &&
            cachedTextModelName == textModelName &&
            cachedFastModel != null &&
            cachedComplexGroundedModel != null &&
            cachedComplexDeepStandardModel != null &&
            cachedComplexStandardModel != null
        ) {
            return
        }
        val fastSys = buildFastSystemInstruction(ctx)
        val complexSys = buildComplexSystemInstruction(ctx)

        cachedFastModel = Firebase.ai.generativeModel(
            modelName = textModelName,
            systemInstruction = fastSys,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 15_000L),
        )

        cachedComplexGroundedModel = Firebase.ai.generativeModel(
            modelName = textModelName,
            systemInstruction = complexSys,
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 90_000L),
        )

        cachedComplexDeepStandardModel = Firebase.ai.generativeModel(
            modelName = textModelName,
            systemInstruction = complexSys,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 90_000L),
        )

        cachedComplexStandardModel = Firebase.ai.generativeModel(
            modelName = textModelName,
            systemInstruction = complexSys,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 65_000L),
        )

        cachedTextModelName = textModelName
        cachedSignature = signature
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is GeminiDirectApiException) {
            return e.statusCode == 429 || e.statusCode in 500..599
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isSearchToolRejection(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        if ("app check" in message) return false
        return SEARCH_TOOL_UNSUPPORTED_PHRASES.any { phrase -> phrase in message }
    }

    internal data class DirectAttempt(
        val modelName: String,
        val route: QueryRoute,
        val thinkingLevel: String,
        val systemInstruction: String,
        val useSearchGrounding: Boolean,
        val timeoutMs: Long,
        val wasAutoUpgraded: Boolean,
        val guardEscalateTag: Boolean,
    )

    private suspend fun executeDirectRestStream(
        apiKey: String,
        ctx: AssistantRuntimeContext,
        decision: RoutingDecision,
        history: List<Content>,
        attachedBitmap: Bitmap? = null,
        fileBytes: ByteArray? = null,
        fileMimeType: String? = null,
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        var available = GeminiModelSelector.modelsForSlot(availableModelsProvider(), ModelWorkSlot.TEXT)
        if (availableModelsProvider().isEmpty()) {
            val fetched = GeminiDirectRestClient.fetchAvailableModels(apiKey)
            val fetchedList = GeminiModelSelector.deduplicateModels(fetched.getOrNull().orEmpty())
            if (fetchedList.isNotEmpty()) {
                onModelsFetched(fetchedList)
                available = GeminiModelSelector.modelsForSlot(fetchedList, ModelWorkSlot.TEXT)
            } else {
                val err = fetched.exceptionOrNull()
                if (err is GeminiDirectApiException && err.isInvalidKey) {
                    throw err
                }
            }
        }

        val configuredText = slotModelProvider(ModelWorkSlot.TEXT)
        val plan = ModelEscalationPolicy.resolveCustomModels(
            configuredText = configuredText,
            available = available,
        ) ?: throw GeminiDirectApiException(
            statusCode = 400,
            message = GeminiModelSelector.missingSelectionPrompt(
                slot = ModelWorkSlot.TEXT,
                staleModelId = configuredText.takeIf { it.isNotBlank() },
            ),
        )

        val modelsById = available.associateBy { it.id.lowercase(java.util.Locale.US) }
        val fastSys = buildFastSystemInstructionText(ctx)
        val complexSys = buildComplexSystemInstructionText(ctx)

        return executeCustomModelChain(
            plan = plan,
            decision = decision,
            fastSystemInstruction = fastSys,
            complexSystemInstruction = complexSys,
        ) { attempt ->
            onAttemptReset()
            var heldBack = true
            var leakedEscalationTag = false
            val thinkingSupported = modelsById[attempt.modelName.lowercase(java.util.Locale.US)]?.supportsThinking == true
            withTimeout(attempt.timeoutMs) {
                GeminiDirectRestClient.streamGenerateContent(
                    apiKey = apiKey,
                    modelName = attempt.modelName,
                    thinkingLevel = attempt.thinkingLevel,
                    systemInstruction = attempt.systemInstruction,
                    history = history,
                    userPrompt = decision.cleanedPrompt,
                    attachedBitmap = attachedBitmap,
                    fileBytes = fileBytes,
                    fileMimeType = fileMimeType,
                    useSearchGrounding = attempt.useSearchGrounding,
                    thinkingSupported = thinkingSupported,
                    readTimeoutMs = attempt.timeoutMs.toInt(),
                    onChunk = { delta, accumulated, _ ->
                        if (!attempt.guardEscalateTag) {
                            onChunk(delta, accumulated)
                        } else if (!leakedEscalationTag) {
                            val cleanAccum = ModelEscalationPolicy.stripEscalationTags(accumulated)
                            if (accumulated.contains(ModelEscalationPolicy.ESCALATE_TAG, ignoreCase = true)) {
                                leakedEscalationTag = true
                            } else if (heldBack) {
                                val stillCouldBeTag = accumulated.length <= ModelEscalationPolicy.ESCALATE_TAG.length + 2 &&
                                    ModelEscalationPolicy.isEscalationTagPrefixCandidate(accumulated)
                                if (!stillCouldBeTag && cleanAccum.isNotEmpty()) {
                                    heldBack = false
                                    onChunk(cleanAccum, cleanAccum)
                                }
                            } else if (delta.isNotEmpty()) {
                                val cleanDelta = ModelEscalationPolicy.stripEscalationTags(delta)
                                if (cleanDelta.isNotEmpty() || cleanAccum.isNotEmpty()) {
                                    onChunk(cleanDelta, cleanAccum)
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    internal suspend fun executeCustomModelChain(
        plan: ResolvedCustomModelPlan,
        decision: RoutingDecision,
        fastSystemInstruction: String,
        complexSystemInstruction: String,
        streamInvoker: suspend (DirectAttempt) -> DirectStreamResult,
    ): StreamedAiResult {
        val primaryAttempt = if (decision.route == QueryRoute.FAST) {
            DirectAttempt(
                modelName = plan.textModel,
                route = QueryRoute.FAST,
                thinkingLevel = "MINIMAL",
                systemInstruction = fastSystemInstruction,
                useSearchGrounding = decision.useSearchGrounding,
                timeoutMs = FAST_PRIMARY_TIMEOUT_MS,
                wasAutoUpgraded = false,
                guardEscalateTag = false,
            )
        } else {
            DirectAttempt(
                modelName = plan.textModel,
                route = QueryRoute.COMPLEX,
                thinkingLevel = decision.thinkingLevelOverride?.uppercase(java.util.Locale.US)
                    ?.takeIf { it in setOf("MINIMAL", "LOW", "MEDIUM", "HIGH") }
                    ?: "HIGH",
                systemInstruction = complexSystemInstruction,
                useSearchGrounding = decision.useSearchGrounding,
                timeoutMs = COMPLEX_PRIMARY_TIMEOUT_MS,
                wasAutoUpgraded = false,
                guardEscalateTag = false,
            )
        }

        // Strict same-slot fallback only: never invent models and never cross into non-Text slots.
        val orderedAttempts = buildList {
            add(primaryAttempt to false)
            plan.fallbackModels
                .filterNot { it.equals(plan.textModel, ignoreCase = true) }
                .take(3)
                .forEach { fallbackId ->
                    add(
                        DirectAttempt(
                            modelName = fallbackId,
                            route = decision.route,
                            thinkingLevel = if (decision.route == QueryRoute.FAST) "MINIMAL" else "LOW",
                            systemInstruction = if (decision.route == QueryRoute.FAST) fastSystemInstruction else complexSystemInstruction,
                            useSearchGrounding = false,
                            timeoutMs = if (decision.route == QueryRoute.FAST) FAST_FALLBACK_TIMEOUT_MS else COMPLEX_FALLBACK_TIMEOUT_MS,
                            wasAutoUpgraded = false,
                            guardEscalateTag = false,
                        ) to true,
                    )
                }
        }

        val recordedFailures = mutableListOf<ModelAttemptFailure>()

        for ((attempt, isFallback) in orderedAttempts) {
            if (GeminiModelSelector.isUtilityOrDeprecatedModel(attempt.modelName)) continue
            try {
                val res = streamInvoker(attempt)
                val cleaned = if (attempt.guardEscalateTag) {
                    ModelEscalationPolicy.stripEscalationTags(res.text)
                } else {
                    res.text.trim('\r', '\n')
                }
                if (cleaned.isNotEmpty()) {
                    val tokens = if (res.totalTokens > 0) {
                        res.totalTokens
                    } else {
                        ((decision.cleanedPrompt.length + cleaned.length) / 4).coerceAtLeast(1)
                    }
                    return StreamedAiResult(
                        text = cleaned,
                        route = attempt.route,
                        modelName = attempt.modelName,
                        sources = res.sources,
                        wasAutoUpgraded = attempt.wasAutoUpgraded,
                        totalTokens = tokens,
                    )
                }
                recordedFailures.add(
                    ModelAttemptFailure(
                        modelName = attempt.modelName,
                        statusCode = 204,
                        detail = "Returned empty response",
                        isFallback = isFallback,
                    ),
                )
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "Model ${attempt.modelName} timed out after ${attempt.timeoutMs}ms")
                    recordedFailures.add(ModelEscalationPolicy.toAttemptFailure(attempt.modelName, e, isFallback))
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (e is GeminiDirectApiException && e.isInvalidKey) {
                    throw GeminiDirectApiException(
                        statusCode = e.statusCode,
                        message = "${attempt.modelName} (HTTP ${e.statusCode}): ${e.message}",
                        isInvalidKey = true,
                    )
                }
                if (attempt.useSearchGrounding && isSearchToolRejection(e)) {
                    try {
                        val ungroundedAttempt = attempt.copy(
                            useSearchGrounding = false,
                            timeoutMs = if (attempt.route == QueryRoute.COMPLEX) COMPLEX_UNGROUNDED_TIMEOUT_MS else attempt.timeoutMs,
                        )
                        val ungrounded = streamInvoker(ungroundedAttempt)
                        if (attempt.guardEscalateTag &&
                            ModelEscalationPolicy.shouldEscalateResponse(ungrounded.text, ungrounded.finishReason)
                        ) {
                            recordedFailures.add(
                                ModelAttemptFailure(
                                    modelName = attempt.modelName,
                                    statusCode = 422,
                                    detail = "Model output required escalation",
                                    isFallback = isFallback,
                                ),
                            )
                            continue
                        }
                        val cleaned = if (attempt.guardEscalateTag) {
                            ModelEscalationPolicy.stripEscalationTags(ungrounded.text)
                        } else {
                            ungrounded.text.trim('\r', '\n')
                        }
                        if (cleaned.isNotEmpty()) {
                            val tokens = if (ungrounded.totalTokens > 0) {
                                ungrounded.totalTokens
                            } else {
                                ((decision.cleanedPrompt.length + cleaned.length) / 4).coerceAtLeast(1)
                            }
                            return StreamedAiResult(
                                text = cleaned,
                                route = attempt.route,
                                modelName = attempt.modelName,
                                sources = ungrounded.sources,
                                wasAutoUpgraded = attempt.wasAutoUpgraded,
                                totalTokens = tokens,
                            )
                        }
                    } catch (inner: CancellationException) {
                        if (inner is TimeoutCancellationException) {
                            currentCoroutineContext().ensureActive()
                            recordedFailures.add(ModelEscalationPolicy.toAttemptFailure(attempt.modelName, inner, isFallback))
                            continue
                        } else {
                            throw inner
                        }
                    } catch (inner: Exception) {
                        if (inner is GeminiDirectApiException && inner.isInvalidKey) {
                            throw GeminiDirectApiException(
                                statusCode = inner.statusCode,
                                message = "${attempt.modelName} (HTTP ${inner.statusCode}): ${inner.message}",
                                isInvalidKey = true,
                            )
                        }
                        if (isFallback && ModelEscalationPolicy.isModelUnavailableOrDeprecatedError(inner)) {
                            Log.w(TAG, "Skipping unavailable fallback ${attempt.modelName} without masking primary error")
                            continue
                        }
                        recordedFailures.add(ModelEscalationPolicy.toAttemptFailure(attempt.modelName, inner, isFallback))
                        if (!isFallback && !ModelEscalationPolicy.shouldEscalateFailure(inner)) break
                        continue
                    }
                }

                // If a fallback model returns 404 or "no longer available", immediately skip it
                // without overwriting or masking the real error from the Fast/High model.
                if (isFallback && ModelEscalationPolicy.isModelUnavailableOrDeprecatedError(e)) {
                    Log.w(TAG, "Skipping unavailable fallback ${attempt.modelName} without masking primary error")
                    continue
                }

                recordedFailures.add(ModelAttemptFailure(
                    modelName = attempt.modelName,
                    statusCode = ModelEscalationPolicy.toAttemptFailure(attempt.modelName, e, isFallback).statusCode,
                    detail = ModelEscalationPolicy.toAttemptFailure(attempt.modelName, e, isFallback).detail,
                    isFallback = isFallback,
                ))
                Log.w(TAG, "Model ${attempt.modelName} failed (fallback=$isFallback)", e)
                if (!isFallback && !ModelEscalationPolicy.shouldEscalateFailure(e)) break
            }
        }

        val (statusCode, bannerMessage) = ModelEscalationPolicy.formatFailureBannerMessage(recordedFailures)
        throw GeminiDirectApiException(statusCode = statusCode, message = bannerMessage)
    }

    private fun resolveActiveCustomKey(): String? {
        val rawKey = customApiKeyProvider()?.takeIf { it.isNotBlank() }
        val resolved = GeminiApiKeyHelper.resolveEngine(
            mode = engineModeProvider(),
            hasCustomKey = rawKey != null,
        )
        if (resolved.errorMessage != null) {
            throw GeminiDirectApiException(401, resolved.errorMessage)
        }
        return if (resolved.useCustomKey) rawKey else null
    }

    private fun extractGroundingSources(response: GenerateContentResponse): List<GroundingSource> {
        val chunks = response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks ?: return emptyList()
        return chunks.mapNotNull { chunk ->
            val web = chunk.web ?: return@mapNotNull null
            val uri = web.uri?.trim().orEmpty()
            if (uri.isEmpty()) return@mapNotNull null
            val title = web.title?.trim().takeUnless { it.isNullOrEmpty() }
                ?: web.domain?.trim().takeUnless { it.isNullOrEmpty() }
                ?: uri
            GroundingSource(title = title, uri = uri)
        }
    }

    private suspend fun executeRoutedStream(
        ctx: AssistantRuntimeContext,
        decision: RoutingDecision,
        onAttemptReset: () -> Unit,
        streamBlock: suspend (GenerativeModel, onChunkMeta: (GenerateContentResponse) -> Unit) -> String,
    ): StreamedAiResult {
        val textPlan = requireSlotPlanOrThrow(ModelWorkSlot.TEXT)
        val candidateIds = (listOf(textPlan.primaryModelId) + textPlan.sameSlotFallbackIds).take(4)

        val collectedSources = LinkedHashMap<String, GroundingSource>()
        val collectSources: (GenerateContentResponse) -> Unit = { resp ->
            extractGroundingSources(resp).forEach { src ->
                collectedSources.putIfAbsent(src.uri, src)
            }
        }

        val wantsDeepThinking = decision.thinkingLevelOverride.equals("HIGH", ignoreCase = true)
        val failures = mutableListOf<ModelAttemptFailure>()

        candidateIds.forEachIndexed { idx, modelId ->
            val isFallback = idx > 0
            val hasNext = idx < candidateIds.lastIndex
            ensureModels(ctx, modelId)
            val modelVariants = when {
                !isFallback && decision.route == QueryRoute.COMPLEX && decision.useSearchGrounding -> listOf(
                    Triple(cachedComplexGroundedModel!!, COMPLEX_PRIMARY_TIMEOUT_MS, modelId) to QueryRoute.COMPLEX,
                    Triple(
                        if (wantsDeepThinking) cachedComplexDeepStandardModel!! else cachedComplexStandardModel!!,
                        if (wantsDeepThinking) COMPLEX_PRIMARY_TIMEOUT_MS else COMPLEX_UNGROUNDED_TIMEOUT_MS,
                        modelId,
                    ) to QueryRoute.COMPLEX,
                )
                !isFallback && decision.route == QueryRoute.COMPLEX -> listOf(
                    Triple(
                        if (wantsDeepThinking) cachedComplexDeepStandardModel!! else cachedComplexStandardModel!!,
                        if (wantsDeepThinking) COMPLEX_PRIMARY_TIMEOUT_MS else COMPLEX_UNGROUNDED_TIMEOUT_MS,
                        modelId,
                    ) to QueryRoute.COMPLEX,
                )
                decision.route == QueryRoute.COMPLEX -> listOf(
                    Triple(cachedComplexStandardModel!!, COMPLEX_FALLBACK_TIMEOUT_MS, modelId) to QueryRoute.COMPLEX,
                )
                else -> listOf(
                    Triple(cachedFastModel!!, if (isFallback) FAST_FALLBACK_TIMEOUT_MS else FAST_PRIMARY_TIMEOUT_MS, modelId) to QueryRoute.FAST,
                )
            }

            for ((vIdx, pair) in modelVariants.withIndex()) {
                val (triple, attemptRoute) = pair
                val (model, timeoutMs, currentModelId) = triple
                val hasMoreVariants = vIdx < modelVariants.lastIndex || hasNext
                try {
                    collectedSources.clear()
                    onAttemptReset()
                    val attemptStartMs = android.os.SystemClock.elapsedRealtime()
                    val text = withTimeout(timeoutMs) {
                        streamBlock(model, collectSources)
                    }
                    val elapsedMs = (android.os.SystemClock.elapsedRealtime() - attemptStartMs).coerceAtLeast(1L)
                    val cleaned = text.trim('\r', '\n')
                    if (cleaned.isNotEmpty()) {
                        val estTokens = ((decision.cleanedPrompt.length + cleaned.length) / 4).coerceAtLeast(1)
                        return StreamedAiResult(
                            text = cleaned,
                            route = attemptRoute,
                            modelName = currentModelId,
                            sources = collectedSources.values.take(6),
                            wasAutoUpgraded = false,
                            latencyMs = elapsedMs,
                            totalTokens = estTokens,
                        )
                    }
                    failures.add(ModelAttemptFailure(currentModelId, 204, "Returned empty response", isFallback = isFallback))
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    failures.add(ModelAttemptFailure(currentModelId, 408, "Request timed out", isFallback = isFallback))
                    Log.w(TAG, "Text model '$currentModelId' timed out after ${timeoutMs}ms", e)
                    if (!hasMoreVariants) {
                        val (code, msg) = ModelEscalationPolicy.formatFailureBannerMessage(failures)
                        throw GeminiDirectApiException(code, msg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!(isFallback && ModelEscalationPolicy.isModelUnavailableOrDeprecatedError(e))) {
                        failures.add(ModelAttemptFailure(currentModelId, ModelEscalationPolicy.toAttemptFailure(currentModelId, e, isFallback).statusCode, ModelEscalationPolicy.toAttemptFailure(currentModelId, e, isFallback).detail, isFallback = isFallback))
                    }
                    val retryable = isTransientAiFailure(e) || (vIdx == 0 && decision.useSearchGrounding && isSearchToolRejection(e))
                    if (!hasMoreVariants || !retryable) {
                        val (code, msg) = ModelEscalationPolicy.formatFailureBannerMessage(failures)
                        throw GeminiDirectApiException(code, msg)
                    }
                    Log.w(TAG, "Text model '$currentModelId' failed transiently; trying next same-slot option", e)
                }
            }
        }
        val (code, msg) = ModelEscalationPolicy.formatFailureBannerMessage(failures)
        throw GeminiDirectApiException(code, msg)
    }

    suspend fun streamReply(
        userMessage: String,
        history: List<Content>,
        context: AssistantRuntimeContext,
        decision: RoutingDecision? = null,
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        val effectiveDecision = decision ?: buildConfiguredRoutingDecision(userMessage, context)
        val customKey = resolveActiveCustomKey()
        if (customKey != null) {
            return executeDirectRestStream(
                apiKey = customKey,
                ctx = context,
                decision = effectiveDecision,
                history = history,
                onAttemptReset = onAttemptReset,
                onChunk = onChunk,
            )
        }
        val safeHistory = normalizeContentHistoryForFirebase(history)
        return executeRoutedStream(context, effectiveDecision, onAttemptReset) { model, onMeta ->
            val chat = model.startChat(history = safeHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(effectiveDecision.cleanedPrompt).collect { chunk ->
                onMeta(chunk)
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(delta, accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    private fun normalizeContentHistoryForFirebase(history: List<Content>): List<Content> {
        val cleaned = mutableListOf<Content>()
        history.forEach { msg ->
            val role = if (msg.role.equals("model", ignoreCase = true)) "model" else "user"
            val text = msg.parts.filterIsInstance<com.google.firebase.ai.type.TextPart>()
                .joinToString(" ") { it.text }.trim()
            if (!ChatHistoryNormalizer.isUsableTurn(role, text)) return@forEach
            val prevRole = cleaned.lastOrNull()?.role?.lowercase()
            if (prevRole == role) {
                cleaned[cleaned.lastIndex] = msg
            } else {
                cleaned.add(msg)
            }
        }
        while (cleaned.isNotEmpty() && !cleaned.first().role.equals("user", ignoreCase = true)) {
            cleaned.removeAt(0)
        }
        if (cleaned.isNotEmpty() && !cleaned.last().role.equals("model", ignoreCase = true)) {
            cleaned.removeAt(cleaned.lastIndex)
        }
        val capped = if (cleaned.size > ChatHistoryNormalizer.DEFAULT_MAX_TURNS) {
            cleaned.takeLast(ChatHistoryNormalizer.DEFAULT_MAX_TURNS).toMutableList()
        } else {
            cleaned
        }
        while (capped.isNotEmpty() && !capped.first().role.equals("user", ignoreCase = true)) {
            capped.removeAt(0)
        }
        return capped
    }

    /**
     * Low-cost background extraction of durable personal facts from a completed turn.
     * Returns empty list on offline/errors or whenever sensitive secrets are detected.
     */
    suspend fun extractStructuredMemoryFacts(
        userText: String,
        replyText: String,
    ): List<Pair<String, MemoryVaultCategory>> {
        if (userText.isBlank() || SensitiveDataFilter.containsSensitiveSecret(userText)) {
            return emptyList()
        }
        val prompt = buildString {
            append("Extract 0 to 2 durable, non-sensitive personal facts or preferences about the user from this conversation turn. ")
            append("Never extract passwords, OTPs, PINs, card numbers, SSNs, or API keys. ")
            append("Reply strictly as a JSON array of objects with keys \"fact\" and \"category\" (one of: PROFILE, PREFERENCE, PEOPLE, PROJECT, NOTE). ")
            append("If nothing durable should be saved, reply [].\n")
            append("User: ").append(userText.take(280)).append("\n")
            append("Assistant: ").append(replyText.take(240))
        }
        return try {
            val fastDecision = buildConfiguredRoutingDecision(
                rawPrompt = prompt,
                context = AssistantRuntimeContext(lowLatencyMode = true),
            ).copy(
                route = QueryRoute.FAST,
                useSearchGrounding = false,
                reason = "Memory extraction",
            )
            val res = streamReply(
                userMessage = prompt,
                history = emptyList(),
                context = AssistantRuntimeContext(lowLatencyMode = true),
                decision = fastDecision,
                onAttemptReset = {},
                onChunk = { _, _ -> },
            )
            val raw = res.text.trim()
            val start = raw.indexOf('[')
            val end = raw.lastIndexOf(']')
            if (start < 0 || end <= start) return emptyList()
            val arr = org.json.JSONArray(raw.substring(start, end + 1))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val fact = obj.optString("fact", "").trim().take(160)
                    if (fact.length < 6 || SensitiveDataFilter.containsSensitiveSecret(fact)) continue
                    val catRaw = obj.optString("category", "NOTE").uppercase(java.util.Locale.US)
                    val cat = MemoryVaultCategory.entries.firstOrNull { it.name == catRaw } ?: MemoryVaultCategory.NOTE
                    add(fact to cat)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun draftAutoReply(prompt: String): String? {
        return try {
            val result = streamReply(
                userMessage = prompt,
                history = emptyList(),
                context = AssistantRuntimeContext(lowLatencyMode = true),
                onAttemptReset = {},
                onChunk = { _, _ -> },
            )
            result.text.trim().replace(Regex("^\"|\"$"), "").take(260).ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun streamLiveTurn(
        prompt: String,
        history: List<Content>,
        context: AssistantRuntimeContext,
        attachedBitmap: Bitmap? = null,
        fileBytes: ByteArray? = null,
        fileMimeType: String? = null,
        decision: RoutingDecision? = null,
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        val hasMultimodal = attachedBitmap != null || (fileBytes != null && !fileMimeType.isNullOrBlank())
        val effectiveDecision = decision ?: buildConfiguredRoutingDecision(
            rawPrompt = prompt,
            context = context,
            hasMultimodal = hasMultimodal,
            hasFileAttachment = fileBytes != null && !fileMimeType.isNullOrBlank(),
        )
        val customKey = resolveActiveCustomKey()
        if (customKey != null) {
            return executeDirectRestStream(
                apiKey = customKey,
                ctx = context,
                decision = effectiveDecision,
                history = history,
                attachedBitmap = attachedBitmap,
                fileBytes = fileBytes,
                fileMimeType = fileMimeType,
                onAttemptReset = onAttemptReset,
                onChunk = onChunk,
            )
        }
        val safeHistory = normalizeContentHistoryForFirebase(history)
        return executeRoutedStream(context, effectiveDecision, onAttemptReset) { model, onMeta ->
            val accumulated = StringBuilder()
            val chat = model.startChat(history = safeHistory)
            val flow = if (hasMultimodal) {
                val turnContent = content("user") {
                    if (attachedBitmap != null) {
                        image(attachedBitmap)
                    }
                    if (fileBytes != null && !fileMimeType.isNullOrBlank()) {
                        inlineData(fileBytes, fileMimeType)
                    }
                    text(effectiveDecision.cleanedPrompt)
                }
                chat.sendMessageStream(turnContent)
            } else {
                chat.sendMessageStream(effectiveDecision.cleanedPrompt)
            }
            flow.collect { chunk ->
                onMeta(chunk)
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(delta, accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun streamVisionReply(
        bitmap: Bitmap,
        prompt: String,
        context: AssistantRuntimeContext,
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        val decision = buildConfiguredRoutingDecision(
            rawPrompt = prompt,
            context = context,
            hasMultimodal = true,
        )
        val customKey = resolveActiveCustomKey()
        if (customKey != null) {
            return executeDirectRestStream(
                apiKey = customKey,
                ctx = context,
                decision = decision,
                history = emptyList(),
                attachedBitmap = bitmap,
                onAttemptReset = onAttemptReset,
                onChunk = onChunk,
            )
        }
        val multimodalContent = content {
            image(bitmap)
            text(decision.cleanedPrompt)
        }
        return executeRoutedStream(context, decision, onAttemptReset) { model, onMeta ->
            val accumulated = StringBuilder()
            model.generateContentStream(multimodalContent).collect { chunk ->
                onMeta(chunk)
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(delta, accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    private val fastAgentStepSchema: Schema by lazy {
        val actionProps = mapOf(
            "action" to Schema.enumeration(
                values = listOf(
                    "tap_node",
                    "tap_xy",
                    "double_tap_xy",
                    "long_press_xy",
                    "type_text",
                    "scroll",
                    "open_app",
                    "global_nav",
                    "wait",
                    "delegate_pc",
                    "ask_user",
                    "done",
                    "fail",
                ),
            ),
            "node_id" to Schema.string(),
            "target_label" to Schema.string(),
            "x" to Schema.integer(),
            "y" to Schema.integer(),
            "text" to Schema.string(),
            "submit" to Schema.boolean(),
            "append" to Schema.boolean(),
            "direction" to Schema.enumeration(values = listOf("DOWN", "UP", "LEFT", "RIGHT")),
            "nav_target" to Schema.enumeration(values = listOf("HOME", "BACK", "RECENTS", "NOTIFICATIONS", "QUICK_SETTINGS")),
            "app" to Schema.string(),
            "wait_ms" to Schema.integer(),
            "pc_action" to Schema.string(),
            "pc_params" to Schema.string(),
            "risk" to Schema.enumeration(values = listOf("low", "high")),
            "badge" to Schema.string(),
            "reasoning" to Schema.string(),
            "message" to Schema.string(),
        )
        val optionalActionProps = actionProps.keys.filterNot { it == "action" }
        val stepObjSchema = Schema.obj(
            properties = actionProps,
            optionalProperties = optionalActionProps,
        )
        Schema.obj(
            properties = actionProps + mapOf(
                "actions" to Schema.array(
                    items = stepObjSchema,
                    description = "Optional ordered batch of 1 to 3 safe actions.",
                ),
            ),
            optionalProperties = actionProps.keys.toList() + "actions",
        )
    }

    private val fastAgentSystemPrompt =
        "You are VYOM mobile operator agent. Pick the fastest reliable Android UI action " +
            "(or up to 3 safe chained actions via \"actions\":[...]) as raw JSON only. Keep reasoning brief. No markdown."

    private fun createFastAgentPlannerModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = fastAgentStepSchema
                maxOutputTokens = 1024
                temperature = 0.1f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = content {
                text(fastAgentSystemPrompt)
            },
        )

    /**
     * Ultra-low-latency planner call for the autonomous cursor agent loop using strictly the
     * [ModelWorkSlot.TEXT] model (and same-slot fallbacks on failure).
     */
    suspend fun planAgentStepFast(
        prompt: String,
        bitmap: Bitmap? = null,
        timeoutMs: Long = 8_500L,
    ): String? {
        val slotPlan = resolveSlotPlan(ModelWorkSlot.TEXT) ?: return null
        val textCandidates = listOf(slotPlan.primaryModelId) + slotPlan.sameSlotFallbackIds
        val customKey = try {
            resolveActiveCustomKey()
        } catch (_: Exception) {
            null
        }
        if (customKey != null) {
            val modelsById = availableModelsProvider().associateBy { it.id.lowercase(java.util.Locale.US) }
            for (modelId in textCandidates) {
                val thinkingSupported = modelsById[modelId.lowercase(java.util.Locale.US)]?.supportsThinking == true
                val restReply = GeminiDirectRestClient.generateAgentJsonFast(
                    apiKey = customKey,
                    modelName = modelId,
                    systemInstruction = fastAgentSystemPrompt,
                    prompt = prompt,
                    attachedBitmap = bitmap,
                    maxOutputTokens = 1024,
                    thinkingSupported = thinkingSupported,
                    timeoutMs = timeoutMs.toInt().coerceIn(4_000, 15_000),
                )
                if (!restReply.isNullOrBlank()) {
                    return restReply
                }
            }
            return null
        }

        for (modelId in textCandidates) {
            try {
                return withTimeout(timeoutMs) {
                    val input = if (bitmap != null) {
                        content {
                            image(bitmap)
                            text(prompt)
                        }
                    } else {
                        content {
                            text(prompt)
                        }
                    }
                    val sb = StringBuilder()
                    createFastAgentPlannerModel(modelId).generateContentStream(input).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim('\r', '\n').takeIf { it.isNotEmpty() }
                }
            } catch (ce: CancellationException) {
                if (ce is TimeoutCancellationException) {
                    Log.w(TAG, "Fast agent planner timed out on '$modelId' after ${timeoutMs}ms")
                } else {
                    throw ce
                }
            } catch (e: Exception) {
                Log.w(TAG, "Fast agent planner failed on '$modelId' (${e.message})")
            }
        }
        return null
    }

    /**
     * Generates an image strictly using [ModelWorkSlot.IMAGE_GENERATION] models and same-slot
     * fallbacks only. Never falls back to a Text or Video model.
     */
    suspend fun generateImageForSlot(prompt: String): Pair<String, DirectGeneratedImage> {
        val customKey = resolveActiveCustomKey()
            ?: throw GeminiDirectApiException(401, "An API key is required for direct Image Generation.")
        val slotPlan = requireSlotPlanOrThrow(ModelWorkSlot.IMAGE_GENERATION)
        val slotModels = GeminiModelSelector.modelsForSlot(availableModelsProvider(), ModelWorkSlot.IMAGE_GENERATION)
            .associateBy { it.id.lowercase(java.util.Locale.US) }
        val candidates = listOf(slotPlan.primaryModelId) + slotPlan.sameSlotFallbackIds
        var lastError: Throwable? = null
        for (modelId in candidates) {
            val model = slotModels[modelId.lowercase(java.util.Locale.US)] ?: continue
            try {
                return modelId to GeminiDirectRestClient.generateImage(
                    apiKey = customKey,
                    model = model,
                    prompt = prompt,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Image model '$modelId' failed; trying same-slot fallback", e)
            }
        }
        throw (lastError as? GeminiDirectApiException)
            ?: GeminiDirectApiException(502, lastError?.localizedMessage ?: "All Image Generation slot models failed.")
    }

    /**
     * Generates a video strictly using [ModelWorkSlot.VIDEO_GENERATION] models and same-slot
     * fallbacks only. Never falls back to a Text or Image model.
     */
    suspend fun generateVideoForSlot(prompt: String): Pair<String, DirectVideoOperation> {
        val customKey = resolveActiveCustomKey()
            ?: throw GeminiDirectApiException(401, "An API key is required for direct Video Generation.")
        val slotPlan = requireSlotPlanOrThrow(ModelWorkSlot.VIDEO_GENERATION)
        val slotModels = GeminiModelSelector.modelsForSlot(availableModelsProvider(), ModelWorkSlot.VIDEO_GENERATION)
            .associateBy { it.id.lowercase(java.util.Locale.US) }
        val candidates = listOf(slotPlan.primaryModelId) + slotPlan.sameSlotFallbackIds
        var lastError: Throwable? = null
        for (modelId in candidates) {
            val model = slotModels[modelId.lowercase(java.util.Locale.US)] ?: continue
            try {
                return modelId to GeminiDirectRestClient.generateVideo(
                    apiKey = customKey,
                    model = model,
                    prompt = prompt,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Video model '$modelId' failed; trying same-slot fallback", e)
            }
        }
        throw (lastError as? GeminiDirectApiException)
            ?: GeminiDirectApiException(502, lastError?.localizedMessage ?: "All Video Generation slot models failed.")
    }

    /**
     * Transcribes audio strictly using [ModelWorkSlot.TRANSCRIPTION] models and same-slot
     * fallbacks only.
     */
    suspend fun transcribeAudioForSlot(
        audioBytes: ByteArray,
        audioMimeType: String,
        prompt: String = "Transcribe this audio accurately.",
    ): Pair<String, String> {
        val customKey = resolveActiveCustomKey()
            ?: throw GeminiDirectApiException(401, "An API key is required for audio transcription.")
        val slotPlan = requireSlotPlanOrThrow(ModelWorkSlot.TRANSCRIPTION)
        val slotModels = GeminiModelSelector.modelsForSlot(availableModelsProvider(), ModelWorkSlot.TRANSCRIPTION)
            .associateBy { it.id.lowercase(java.util.Locale.US) }
        val candidates = listOf(slotPlan.primaryModelId) + slotPlan.sameSlotFallbackIds
        var lastError: Throwable? = null
        for (modelId in candidates) {
            val model = slotModels[modelId.lowercase(java.util.Locale.US)] ?: continue
            try {
                return modelId to GeminiDirectRestClient.transcribeAudio(
                    apiKey = customKey,
                    model = model,
                    audioBytes = audioBytes,
                    audioMimeType = audioMimeType,
                    prompt = prompt,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Transcription model '$modelId' failed; trying same-slot fallback", e)
            }
        }
        throw (lastError as? GeminiDirectApiException)
            ?: GeminiDirectApiException(502, lastError?.localizedMessage ?: "All Transcription slot models failed.")
    }
}
