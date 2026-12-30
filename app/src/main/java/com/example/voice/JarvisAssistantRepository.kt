package com.example.voice

import android.graphics.Bitmap
import android.util.Log
import com.example.vyomcore.VyomApiProjectSlot
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.content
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
    val behaviorDirective: String = "",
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
        if (error is TimeoutCancellationException) {
            return true
        }
        if (error is GeminiDirectApiException) {
            if (error.isInvalidKey) return false
            return error.statusCode in listOf(0, 400, 404, 408, 429) || error.statusCode in 500..599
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
        is TimeoutCancellationException -> ModelAttemptFailure(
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
        configuredModelId: String,
        available: List<GeminiAvailableModel>,
    ): ResolvedCustomModelPlan? {
        val textModels = GeminiModelSelector.textCapableModels(available)
        if (textModels.isEmpty()) return null
        val clean = GeminiModelSelector.normalizeModelId(configuredModelId)
        val primary = textModels.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: textModels.firstOrNull()
            ?: return null
        val fallbacks = textModels
            .map { it.id }
            .filterNot { it.equals(primary.id, ignoreCase = true) }
            .take(3)
        return ResolvedCustomModelPlan(
            textModel = primary.id,
            fallbackModels = fallbacks,
        )
    }
}

/**
 * 5-Project Gemini REST repository routing chat, research, multimodal vision,
 * agent step planning, and transcription strictly through configured project API slots.
 */
class JarvisAssistantRepository(
    private val slotModelProvider: (ModelWorkSlot) -> String = { "" },
    private val availableModelsProvider: () -> List<GeminiAvailableModel> = { emptyList() },
    private val onModelsFetched: (List<GeminiAvailableModel>) -> Unit = {},
    private val projectSlotKeyProvider: (VyomApiProjectSlot) -> String? = { null },
    private val projectSlotModelProvider: (VyomApiProjectSlot) -> String = { "" },
) {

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

    private fun resolveActiveSlotCredentials(
        preferredSlots: List<VyomApiProjectSlot> = listOf(
            VyomApiProjectSlot.CHAT,
            VyomApiProjectSlot.RESEARCH,
            VyomApiProjectSlot.AGENT,
            VyomApiProjectSlot.DEVICE,
            VyomApiProjectSlot.ROUTER,
        ),
    ): Pair<VyomApiProjectSlot, String> {
        for (slot in preferredSlots) {
            val key = projectSlotKeyProvider(slot)?.trim().orEmpty()
            if (key.isNotEmpty()) return slot to key
        }
        throw GeminiDirectApiException(
            statusCode = 401,
            message = "Add at least one 5-Project API key (API-1 to API-5) in Settings.",
        )
    }

    private fun buildConfiguredRoutingDecision(
        rawPrompt: String,
        context: AssistantRuntimeContext,
        hasMultimodal: Boolean = false,
        hasFileAttachment: Boolean = false,
    ): RoutingDecision {
        val modelId = projectSlotModelProvider(VyomApiProjectSlot.CHAT)
            .ifBlank { projectSlotModelProvider(VyomApiProjectSlot.RESEARCH) }
        return SmartPromptRouter.route(
            rawPrompt = rawPrompt,
            proModeEnabled = context.proModeEnabled,
            hasMultimodal = hasMultimodal,
            textSlotModelName = modelId,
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
            if (ctx.behaviorDirective.isNotBlank()) {
                append(" [${ctx.behaviorDirective.trim()}]")
            }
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
            append(" ${com.example.vyomcore.VyomDeveloperInfo.SYSTEM_PROMPT_DIRECTIVE}")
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
            if (ctx.behaviorDirective.isNotBlank()) {
                append(" [${ctx.behaviorDirective.trim()}]")
            }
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
            append(" ${com.example.vyomcore.VyomDeveloperInfo.SYSTEM_PROMPT_DIRECTIVE}")
            append(buildProfileSuffix(ctx))
        }
    }

    private fun buildComplexSystemInstruction(ctx: AssistantRuntimeContext): Content =
        content { text(buildComplexSystemInstructionText(ctx)) }

    private fun isSearchToolRejection(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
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
        slot: VyomApiProjectSlot,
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
        var available = GeminiModelSelector.textCapableModels(availableModelsProvider())
        if (availableModelsProvider().isEmpty()) {
            val fetched = GeminiDirectRestClient.fetchAvailableModels(apiKey)
            val fetchedList = GeminiModelSelector.deduplicateModels(fetched.getOrNull().orEmpty())
            if (fetchedList.isNotEmpty()) {
                onModelsFetched(fetchedList)
                available = GeminiModelSelector.textCapableModels(fetchedList)
            } else {
                val err = fetched.exceptionOrNull()
                if (err is GeminiDirectApiException && err.isInvalidKey) {
                    throw err
                }
            }
        }

        val savedSlotModel = projectSlotModelProvider(slot)
        val resolvedSlot = VyomProjectSlotModelResolver.resolveForSlot(
            slot = slot,
            savedSelection = savedSlotModel,
            availableModels = available,
        )
        val configuredId = resolvedSlot.effectiveModelId.ifBlank { savedSlotModel }
        val plan = ModelEscalationPolicy.resolveCustomModels(
            configuredModelId = configuredId,
            available = available,
        ) ?: if (configuredId.isNotBlank()) {
            ResolvedCustomModelPlan(textModel = configuredId, fallbackModels = emptyList())
        } else {
            throw GeminiDirectApiException(
                statusCode = 400,
                message = "No compatible Gemini model fetched yet for ${slot.badge}. Tap Refresh Models in Settings.",
            )
        }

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

    suspend fun streamReply(
        userMessage: String,
        history: List<Content>,
        context: AssistantRuntimeContext,
        decision: RoutingDecision? = null,
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        val effectiveDecision = decision ?: buildConfiguredRoutingDecision(userMessage, context)
        val preferredSlots = if (effectiveDecision.useSearchGrounding || effectiveDecision.route == QueryRoute.COMPLEX) {
            listOf(
                VyomApiProjectSlot.RESEARCH,
                VyomApiProjectSlot.CHAT,
                VyomApiProjectSlot.AGENT,
                VyomApiProjectSlot.DEVICE,
                VyomApiProjectSlot.ROUTER,
            )
        } else {
            listOf(
                VyomApiProjectSlot.CHAT,
                VyomApiProjectSlot.RESEARCH,
                VyomApiProjectSlot.AGENT,
                VyomApiProjectSlot.DEVICE,
                VyomApiProjectSlot.ROUTER,
            )
        }
        val (slot, apiKey) = resolveActiveSlotCredentials(preferredSlots)
        return executeDirectRestStream(
            slot = slot,
            apiKey = apiKey,
            ctx = context,
            decision = effectiveDecision,
            history = history,
            onAttemptReset = onAttemptReset,
            onChunk = onChunk,
        )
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
        val (slot, apiKey) = resolveActiveSlotCredentials(
            listOf(
                VyomApiProjectSlot.CHAT,
                VyomApiProjectSlot.RESEARCH,
                VyomApiProjectSlot.AGENT,
                VyomApiProjectSlot.DEVICE,
                VyomApiProjectSlot.ROUTER,
            ),
        )
        return executeDirectRestStream(
            slot = slot,
            apiKey = apiKey,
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
        val (slot, apiKey) = resolveActiveSlotCredentials(
            listOf(
                VyomApiProjectSlot.DEVICE,
                VyomApiProjectSlot.AGENT,
                VyomApiProjectSlot.CHAT,
                VyomApiProjectSlot.RESEARCH,
                VyomApiProjectSlot.ROUTER,
            ),
        )
        return executeDirectRestStream(
            slot = slot,
            apiKey = apiKey,
            ctx = context,
            decision = decision,
            history = emptyList(),
            attachedBitmap = bitmap,
            onAttemptReset = onAttemptReset,
            onChunk = onChunk,
        )
    }

    private val fastAgentSystemPrompt =
        "You are VYOM mobile operator agent. Pick the fastest reliable Android UI action " +
            "(or up to 3 safe chained actions via \"actions\":[...]) as raw JSON only. Keep reasoning brief. No markdown."

    /**
     * Ultra-low-latency planner call for the autonomous cursor agent loop using strictly the
     * 5-Project API-5 (Agent) / API-2 (Device) slots.
     */
    suspend fun planAgentStepFast(
        prompt: String,
        bitmap: Bitmap? = null,
        timeoutMs: Long = 8_500L,
    ): String? {
        val preferredSlots = listOf(
            VyomApiProjectSlot.AGENT,
            VyomApiProjectSlot.DEVICE,
            VyomApiProjectSlot.CHAT,
            VyomApiProjectSlot.RESEARCH,
            VyomApiProjectSlot.ROUTER,
        )
        val modelsById = availableModelsProvider().associateBy { it.id.lowercase(java.util.Locale.US) }
        val availableText = GeminiModelSelector.textCapableModels(availableModelsProvider())
        for (slot in preferredSlots) {
            val apiKey = projectSlotKeyProvider(slot)?.trim().orEmpty()
            if (apiKey.isEmpty()) continue
            val primaryModel = VyomProjectSlotModelResolver.resolveForSlot(
                slot = slot,
                savedSelection = projectSlotModelProvider(slot),
                availableModels = availableText,
            ).effectiveModelId
            val candidates = listOf(primaryModel).filter { it.isNotBlank() } +
                availableText.map { it.id }.filterNot { it.equals(primaryModel, ignoreCase = true) }.take(2)
            for (modelId in candidates) {
                val thinkingSupported = modelsById[modelId.lowercase(java.util.Locale.US)]?.supportsThinking == true
                val restReply = GeminiDirectRestClient.generateAgentJsonFast(
                    apiKey = apiKey,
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
        }
        return null
    }

    /**
     * Transcribes audio routed through API-4 (Chat) first, with automatic fallback to
     * API-2 (Device) if API-4 is missing, fails, or hits HTTP 429. Uses no separate 6th key.
     */
    suspend fun transcribeAudioForSlot(
        audioBytes: ByteArray,
        audioMimeType: String,
        prompt: String = "Transcribe this audio accurately.",
        transcribeCall: suspend (apiKey: String, model: GeminiAvailableModel, bytes: ByteArray, mimeType: String, prompt: String) -> String = { key, model, bytes, mime, p ->
            GeminiDirectRestClient.transcribeAudio(
                apiKey = key,
                model = model,
                audioBytes = bytes,
                audioMimeType = mime,
                prompt = p,
            )
        },
    ): Pair<String, String> {
        val routedKeys = listOfNotNull(
            projectSlotKeyProvider(com.example.vyomcore.VyomApiProjectSlot.CHAT)
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { com.example.vyomcore.VyomApiProjectSlot.CHAT to it },
            projectSlotKeyProvider(com.example.vyomcore.VyomApiProjectSlot.DEVICE)
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { com.example.vyomcore.VyomApiProjectSlot.DEVICE to it },
        )
        if (routedKeys.isEmpty()) {
            throw GeminiDirectApiException(
                401,
                "Set API-4 (Chat) or API-2 (Device) key in Settings for audio transcription.",
            )
        }

        val slotModels = GeminiModelSelector.modelsForSlot(availableModelsProvider(), ModelWorkSlot.TRANSCRIPTION)
            .associateBy { it.id.lowercase(java.util.Locale.US) }
        val slotPlan = runCatching { requireSlotPlanOrThrow(ModelWorkSlot.TRANSCRIPTION) }.getOrNull()
        val configuredModels = if (slotPlan != null) {
            (listOf(slotPlan.primaryModelId) + slotPlan.sameSlotFallbackIds)
                .mapNotNull { slotModels[it.lowercase(java.util.Locale.US)] }
        } else {
            emptyList()
        }
        val candidateModels = configuredModels.ifEmpty {
            listOf(
                GeminiAvailableModel(
                    id = com.example.vyomcore.VyomApiClient.DEFAULT_FREE_MODEL,
                    displayName = "Gemini 2.5 Flash",
                    description = "Multimodal audio transcription fallback",
                    supportedMethods = listOf("generateContent"),
                    inputModalities = listOf("TEXT", "AUDIO"),
                    outputModalities = listOf("TEXT"),
                ),
            )
        }

        var lastError: Throwable? = null
        for ((slot, apiKey) in routedKeys) {
            for (model in candidateModels) {
                try {
                    val text = transcribeCall(apiKey, model, audioBytes, audioMimeType, prompt)
                    return "${slot.badge}:${model.id}" to text
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    runCatching { Log.w(TAG, "Transcription via ${slot.badge} (${model.id}) failed; trying fallback", e) }
                }
            }
        }
        throw (lastError as? GeminiDirectApiException)
            ?: GeminiDirectApiException(502, lastError?.localizedMessage ?: "Audio transcription failed on API-4 and API-2.")
    }
}
