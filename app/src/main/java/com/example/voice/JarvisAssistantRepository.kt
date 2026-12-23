package com.example.voice

import android.graphics.Bitmap
import android.util.Log
import com.example.hub.VyomHubConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.json.JSONArray
import org.json.JSONObject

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
    val vyomHubContextBlock: String = "",
)

data class StreamedAiResult(
    val text: String,
    val route: QueryRoute,
    val modelName: String,
    val sources: List<GroundingSource> = emptyList(),
    val wasAutoUpgraded: Boolean = false,
) {
    val routeBadge: String
        get() = when {
            wasAutoUpgraded -> "Auto-upgraded to High"
            route == QueryRoute.COMPLEX -> "High"
            else -> "Fast"
        }
}

data class ResolvedCustomModelPlan(
    val fastModel: String,
    val highModel: String,
    val otherAvailableModel: String?,
    val fallbackModels: List<String> = listOfNotNull(otherAvailableModel),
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

    fun resolveCustomModels(
        configuredFast: String,
        configuredHigh: String,
        available: List<GeminiAvailableModel>,
    ): ResolvedCustomModelPlan? {
        val activeAvailable = GeminiModelSelector.filterActiveModels(available)
        val cleanFast = configuredFast.trim()
            .takeUnless { GeminiModelSelector.isBlockedOrLegacyModel(it) }
            .orEmpty()
        val cleanHigh = configuredHigh.trim()
            .takeUnless { GeminiModelSelector.isBlockedOrLegacyModel(it) }
            .orEmpty()

        if (activeAvailable.isNotEmpty()) {
            val fast = cleanFast.takeIf { id -> id.isNotEmpty() && activeAvailable.any { it.id == id } }
                ?: GeminiModelSelector.pickDefaultFastModel(activeAvailable)
                ?: return null
            val high = cleanHigh.takeIf { id -> id.isNotEmpty() && activeAvailable.any { it.id == id } }
                ?: GeminiModelSelector.pickDefaultHighModel(activeAvailable)
                ?: fast
            val fallbacks = GeminiModelSelector.pickFallbackModels(
                available = activeAvailable,
                excludeIds = setOf(fast, high),
            )
            return ResolvedCustomModelPlan(
                fastModel = fast,
                highModel = high,
                otherAvailableModel = fallbacks.firstOrNull(),
                fallbackModels = fallbacks,
            )
        }
        if (cleanFast.isEmpty() && cleanHigh.isEmpty()) return null
        val fast = cleanFast.ifEmpty { cleanHigh }
        val high = cleanHigh.ifEmpty { fast }
        return ResolvedCustomModelPlan(
            fastModel = fast,
            highModel = high,
            otherAvailableModel = null,
            fallbackModels = emptyList(),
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
    private val fastModelProvider: () -> String = { "" },
    private val highModelProvider: () -> String = { "" },
    private val availableModelsProvider: () -> List<GeminiAvailableModel> = { emptyList() },
    private val onModelsFetched: (List<GeminiAvailableModel>) -> Unit = {},
    private val pcCommandExecutor: (suspend (action: String, params: Map<String, Any?>) -> String)? = null,
) {

    private var cachedSignature: String? = null
    private var cachedFastModelName: String = SmartPromptRouter.FAST_MODEL
    private var cachedHighModelName: String = SmartPromptRouter.COMPLEX_MODEL
    private var cachedFastModel: GenerativeModel? = null
    private var cachedComplexGroundedModel: GenerativeModel? = null
    private var cachedComplexStandardModel: GenerativeModel? = null

    private fun resolvedBuiltInFastModelName(): String =
        fastModelProvider().trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
            ?: SmartPromptRouter.FAST_MODEL

    private fun resolvedBuiltInHighModelName(): String =
        highModelProvider().trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
            ?: SmartPromptRouter.COMPLEX_MODEL

    private fun buildConfiguredRoutingDecision(
        rawPrompt: String,
        context: AssistantRuntimeContext,
        hasMultimodal: Boolean = false,
        hasFileAttachment: Boolean = false,
    ): RoutingDecision {
        val useCustom = runCatching { resolveActiveCustomKey() != null }.getOrDefault(false)
        val activeAvailable = if (useCustom) {
            GeminiModelSelector.filterActiveModels(availableModelsProvider())
        } else {
            emptyList()
        }
        val configuredFast = fastModelProvider().trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
        val configuredHigh = highModelProvider().trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }

        val fast = configuredFast
            ?: (if (useCustom) GeminiModelSelector.pickDefaultFastModel(activeAvailable) else null)
            ?: SmartPromptRouter.FAST_MODEL
        val high = configuredHigh
            ?: (if (useCustom) GeminiModelSelector.pickDefaultHighModel(activeAvailable) else null)
            ?: SmartPromptRouter.COMPLEX_MODEL

        return SmartPromptRouter.route(
            rawPrompt = rawPrompt,
            proModeEnabled = context.proModeEnabled,
            hasMultimodal = hasMultimodal,
            fastModelName = fast,
            complexModelName = high,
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
        if (ctx.vyomHubContextBlock.isNotBlank()) {
            append(" ${ctx.vyomHubContextBlock}")
        }
    }

    private fun buildFastSystemInstructionText(ctx: AssistantRuntimeContext): String {
        val toneDirective = when (ctx.tone) {
            AssistantTone.CONCISE ->
                "Keep spoken answers crisp, direct, and natural in 1 to 3 short sentences."
            AssistantTone.TECHNICAL ->
                "Speak like an analytical engineering co-pilot with clear precision in 2 to 3 sentences."
            AssistantTone.WITTY ->
                "Keep replies sharp, warm, and subtly witty like a loyal AI butler in 1 to 3 sentences."
        }
        return buildString {
            append("You are VYOM. (Zero Input Operator), a fast Android voice assistant. ")
            append(toneDirective)
            append(" Use plain spoken text without markdown asterisks, bullet lists, or code blocks.")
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
            AssistantTone.CONCISE -> "Keep every section tight and high-signal without fluff."
            AssistantTone.TECHNICAL -> "Use rigorous engineering precision, concrete trade-offs, and exact terminology."
            AssistantTone.WITTY -> "Keep a subtly polished, intelligent butler tone while remaining thoroughly analytical."
        }
        return buildString {
            append("You are VYOM. (Zero Input Operator) operating in Deep Reasoning mode inside the VYOM output console. ")
            append(toneDirective)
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

    private fun ensureModels(ctx: AssistantRuntimeContext) {
        val fastName = resolvedBuiltInFastModelName()
        val highName = resolvedBuiltInHighModelName()
        val signature = "${fastName}|${highName}|${ctx.userName}|${ctx.userCity}|${ctx.tone.name}|${ctx.savedNotes.joinToString("||")}|${ctx.recalledMemories.joinToString("||")}|${ctx.rollingSummary}|${ctx.customMasterPrompt}|${ctx.memoryContextBlock}|${ctx.activeRulesBlock}|${ctx.etiquetteDirective}|${ctx.styleDirective}|${ctx.generativeHudCardsEnabled}"
        if (cachedSignature == signature &&
            cachedFastModel != null &&
            cachedComplexGroundedModel != null &&
            cachedComplexStandardModel != null
        ) {
            return
        }
        val fastSys = buildFastSystemInstruction(ctx)
        val complexSys = buildComplexSystemInstruction(ctx)

        val pcTools = if (pcCommandExecutor != null) {
            listOf(Tool.functionDeclarations(listOf(buildControlPcFunctionDeclaration())))
        } else {
            emptyList()
        }

        cachedFastModel = Firebase.ai.generativeModel(
            modelName = fastName,
            systemInstruction = fastSys,
            tools = pcTools.ifEmpty { null },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 15_000L),
        )

        cachedComplexGroundedModel = Firebase.ai.generativeModel(
            modelName = highName,
            systemInstruction = complexSys,
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 90_000L),
        )

        cachedComplexStandardModel = Firebase.ai.generativeModel(
            modelName = highName,
            systemInstruction = complexSys,
            tools = pcTools.ifEmpty { null },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 65_000L),
        )

        cachedFastModelName = fastName
        cachedHighModelName = highName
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
        var available = GeminiModelSelector.filterActiveModels(availableModelsProvider())
        if (available.isEmpty()) {
            val fetched = GeminiDirectRestClient.fetchAvailableModels(apiKey)
            val fetchedList = GeminiModelSelector.filterActiveModels(fetched.getOrNull().orEmpty())
            if (fetchedList.isNotEmpty()) {
                available = fetchedList
                onModelsFetched(fetchedList)
            } else {
                val err = fetched.exceptionOrNull()
                if (err is GeminiDirectApiException && err.isInvalidKey) {
                    throw err
                }
            }
        }

        val plan = ModelEscalationPolicy.resolveCustomModels(
            configuredFast = fastModelProvider(),
            configuredHigh = highModelProvider(),
            available = available,
        ) ?: throw GeminiDirectApiException(
            statusCode = 404,
            message = "No compatible Gemini models are available for this API key. Tap Refresh Models in Gemini API & Engine settings.",
        )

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
            val pcDeclJson = if (pcCommandExecutor != null && !attempt.useSearchGrounding) {
                JSONArray().put(buildControlPcDeclarationJson())
            } else {
                null
            }
            withTimeout(attempt.timeoutMs) {
                val basePayload = GeminiDirectRestClient.buildChatPayloadJson(
                    modelName = attempt.modelName,
                    thinkingLevel = attempt.thinkingLevel,
                    systemInstruction = attempt.systemInstruction,
                    history = history,
                    userPrompt = decision.cleanedPrompt,
                    attachedBitmap = attachedBitmap,
                    fileBytes = fileBytes,
                    fileMimeType = fileMimeType,
                    useSearchGrounding = attempt.useSearchGrounding,
                    functionDeclarationsJson = pcDeclJson,
                )
                val firstRes = GeminiDirectRestClient.streamGenerateContentFromPayload(
                    apiKey = apiKey,
                    modelName = attempt.modelName,
                    payload = basePayload,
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
                val executor = pcCommandExecutor
                if (executor != null && firstRes.functionCalls.isNotEmpty()) {
                    val payloadObj = JSONObject(basePayload)
                    val contentsArr = payloadObj.optJSONArray("contents") ?: JSONArray()
                    val modelParts = JSONArray()
                    val fnResponseParts = JSONArray()
                    for (call in firstRes.functionCalls) {
                        if (call.rawPartJson.isNotBlank()) {
                            modelParts.put(JSONObject(call.rawPartJson))
                        } else {
                            modelParts.put(
                                JSONObject().put(
                                    "functionCall",
                                    JSONObject().put("name", call.name).put("args", JSONObject(call.args)),
                                ),
                            )
                        }
                        val toolResult = executeToolCall(call.name, call.args, executor)
                        fnResponseParts.put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject()
                                    .put("name", call.name)
                                    .put("response", JSONObject().put("result", toolResult)),
                            ),
                        )
                    }
                    contentsArr.put(JSONObject().put("role", "model").put("parts", modelParts))
                    contentsArr.put(JSONObject().put("role", "user").put("parts", fnResponseParts))
                    payloadObj.put("contents", contentsArr)
                    GeminiDirectRestClient.streamGenerateContentFromPayload(
                        apiKey = apiKey,
                        modelName = attempt.modelName,
                        payload = payloadObj.toString(),
                        readTimeoutMs = attempt.timeoutMs.toInt(),
                        onChunk = { delta, accumulated, _ ->
                            onChunk(delta, accumulated)
                        },
                    )
                } else {
                    firstRes
                }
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
        val fastAttempt = DirectAttempt(
            modelName = plan.fastModel,
            route = QueryRoute.FAST,
            thinkingLevel = "MINIMAL",
            systemInstruction = fastSystemInstruction,
            useSearchGrounding = decision.useSearchGrounding,
            timeoutMs = FAST_PRIMARY_TIMEOUT_MS,
            wasAutoUpgraded = false,
            guardEscalateTag = true,
        )
        val highAttempt = DirectAttempt(
            modelName = plan.highModel,
            route = QueryRoute.COMPLEX,
            thinkingLevel = if (decision.route == QueryRoute.COMPLEX) "HIGH" else "LOW",
            systemInstruction = complexSystemInstruction,
            useSearchGrounding = decision.useSearchGrounding,
            timeoutMs = COMPLEX_PRIMARY_TIMEOUT_MS,
            wasAutoUpgraded = decision.route == QueryRoute.FAST,
            guardEscalateTag = false,
        )

        val orderedAttempts = buildList {
            if (decision.route == QueryRoute.FAST) {
                add(fastAttempt to false)
                if (plan.highModel != plan.fastModel) {
                    add(highAttempt to false)
                }
            } else {
                add(highAttempt to false)
                if (plan.fastModel != plan.highModel) {
                    add(
                        fastAttempt.copy(
                            route = QueryRoute.COMPLEX,
                            thinkingLevel = "LOW",
                            systemInstruction = complexSystemInstruction,
                            timeoutMs = COMPLEX_FALLBACK_TIMEOUT_MS,
                            guardEscalateTag = false,
                        ) to false,
                    )
                }
            }
            val alreadyInChain = map { it.first.modelName.lowercase(java.util.Locale.US) }.toSet()
            plan.fallbackModels
                .filter { it.lowercase(java.util.Locale.US) !in alreadyInChain }
                .take(2)
                .forEach { fallbackId ->
                    add(
                        DirectAttempt(
                            modelName = fallbackId,
                            route = QueryRoute.COMPLEX,
                            thinkingLevel = "LOW",
                            systemInstruction = complexSystemInstruction,
                            useSearchGrounding = false,
                            timeoutMs = if (decision.route == QueryRoute.FAST) FAST_FALLBACK_TIMEOUT_MS else COMPLEX_FALLBACK_TIMEOUT_MS,
                            wasAutoUpgraded = decision.route == QueryRoute.FAST,
                            guardEscalateTag = false,
                        ) to true,
                    )
                }
        }

        val recordedFailures = mutableListOf<ModelAttemptFailure>()

        for ((attempt, isFallback) in orderedAttempts) {
            if (GeminiModelSelector.isBlockedOrLegacyModel(attempt.modelName)) continue
            try {
                val res = streamInvoker(attempt)
                if (attempt.guardEscalateTag &&
                    ModelEscalationPolicy.shouldEscalateResponse(res.text, res.finishReason)
                ) {
                    Log.i(TAG, "Fast model ${attempt.modelName} signaled unreliable/incomplete output; escalating")
                    recordedFailures.add(
                        ModelAttemptFailure(
                            modelName = attempt.modelName,
                            statusCode = 422,
                            detail = "Model output was empty or required escalation",
                            isFallback = isFallback,
                        ),
                    )
                    continue
                }
                val cleaned = if (attempt.guardEscalateTag) {
                    ModelEscalationPolicy.stripEscalationTags(res.text)
                } else {
                    res.text.trim()
                }
                if (cleaned.isNotEmpty()) {
                    return StreamedAiResult(
                        text = cleaned,
                        route = attempt.route,
                        modelName = attempt.modelName,
                        sources = res.sources,
                        wasAutoUpgraded = attempt.wasAutoUpgraded,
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
                            ungrounded.text.trim()
                        }
                        if (cleaned.isNotEmpty()) {
                            return StreamedAiResult(
                                text = cleaned,
                                route = attempt.route,
                                modelName = attempt.modelName,
                                sources = ungrounded.sources,
                                wasAutoUpgraded = attempt.wasAutoUpgraded,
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
        ensureModels(ctx)
        val fastModel = cachedFastModel!!
        val complexGrounded = cachedComplexGroundedModel!!
        val complexStandard = cachedComplexStandardModel!!

        val collectedSources = LinkedHashMap<String, GroundingSource>()
        val collectSources: (GenerateContentResponse) -> Unit = { resp ->
            extractGroundingSources(resp).forEach { src ->
                collectedSources.putIfAbsent(src.uri, src)
            }
        }

        val attempts: List<Pair<Triple<GenerativeModel, Long, String>, QueryRoute>> = when {
            decision.route == QueryRoute.COMPLEX && decision.useSearchGrounding -> listOf(
                Triple(complexGrounded, COMPLEX_PRIMARY_TIMEOUT_MS, cachedHighModelName) to QueryRoute.COMPLEX,
                Triple(complexStandard, COMPLEX_UNGROUNDED_TIMEOUT_MS, cachedHighModelName) to QueryRoute.COMPLEX,
                Triple(fastModel, COMPLEX_FALLBACK_TIMEOUT_MS, cachedFastModelName) to QueryRoute.COMPLEX,
            )
            decision.route == QueryRoute.COMPLEX -> listOf(
                Triple(complexStandard, COMPLEX_UNGROUNDED_TIMEOUT_MS, cachedHighModelName) to QueryRoute.COMPLEX,
                Triple(fastModel, COMPLEX_FALLBACK_TIMEOUT_MS, cachedFastModelName) to QueryRoute.COMPLEX,
            )
            else -> listOf(
                Triple(fastModel, FAST_PRIMARY_TIMEOUT_MS, cachedFastModelName) to QueryRoute.FAST,
                Triple(complexStandard, FAST_FALLBACK_TIMEOUT_MS, cachedHighModelName) to QueryRoute.COMPLEX,
            )
        }

        val failures = mutableListOf<ModelAttemptFailure>()
        attempts.forEachIndexed { idx, (triple, attemptRoute) ->
            val (model, timeoutMs, modelName) = triple
            val hasNext = idx < attempts.lastIndex
            val isFastToHighUpgrade = decision.route == QueryRoute.FAST && idx > 0
            try {
                collectedSources.clear()
                onAttemptReset()
                val text = withTimeout(timeoutMs) {
                    streamBlock(model, collectSources)
                }
                val cleaned = ModelEscalationPolicy.stripEscalationTags(text)
                val shouldEscalate = attemptRoute == QueryRoute.FAST &&
                    hasNext &&
                    ModelEscalationPolicy.shouldEscalateResponse(text, finishReason = null)
                if (shouldEscalate) {
                    Log.i(TAG, "Built-in fast model signaled escalation; upgrading to High")
                } else {
                    return StreamedAiResult(
                        text = cleaned,
                        route = attemptRoute,
                        modelName = modelName,
                        sources = collectedSources.values.take(6),
                        wasAutoUpgraded = isFastToHighUpgrade,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                failures.add(ModelAttemptFailure(modelName, 408, "Request timed out", isFallback = idx > 0))
                Log.w(TAG, "Model $modelName timed out after ${timeoutMs}ms (attempt ${idx + 1}/${attempts.size})", e)
                if (!hasNext) {
                    val (code, msg) = ModelEscalationPolicy.formatFailureBannerMessage(failures)
                    throw GeminiDirectApiException(code, msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val isFallback = idx > 0
                if (!(isFallback && ModelEscalationPolicy.isModelUnavailableOrDeprecatedError(e))) {
                    failures.add(ModelEscalationPolicy.toAttemptFailure(modelName, e, isFallback = isFallback))
                }
                val retryable = isTransientAiFailure(e) || (idx == 0 && decision.useSearchGrounding && isSearchToolRejection(e))
                if (!hasNext || !retryable) {
                    val (code, msg) = ModelEscalationPolicy.formatFailureBannerMessage(failures)
                    throw GeminiDirectApiException(code, msg)
                }
                Log.w(TAG, "Model $modelName failed transiently (attempt ${idx + 1}/${attempts.size}); trying next route", e)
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
            val pendingCalls = mutableListOf<FunctionCallPart>()
            chat.sendMessageStream(effectiveDecision.cleanedPrompt).collect { chunk ->
                onMeta(chunk)
                chunk.functionCalls.forEach { pendingCalls.add(it) }
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(delta, accumulated.toString())
                }
            }
            val executor = pcCommandExecutor
            if (executor != null && pendingCalls.isNotEmpty()) {
                val followUp = runFirebaseFunctionCalls(chat, pendingCalls, executor, onMeta) { delta, full ->
                    accumulated.append(delta)
                    onChunk(delta, accumulated.toString())
                }
                if (accumulated.isEmpty() && followUp.isNotEmpty()) {
                    accumulated.append(followUp)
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
            val pendingCalls = mutableListOf<FunctionCallPart>()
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
                chunk.functionCalls.forEach { pendingCalls.add(it) }
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(delta, accumulated.toString())
                }
            }
            val executor = pcCommandExecutor
            if (executor != null && pendingCalls.isNotEmpty()) {
                runFirebaseFunctionCalls(chat, pendingCalls, executor, onMeta) { delta, _ ->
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

    private fun buildControlPcFunctionDeclaration(): FunctionDeclaration = FunctionDeclaration(
        name = VyomHubConfig.CONTROL_PC_TOOL_NAME,
        description = VyomHubConfig.CONTROL_PC_TOOL_DESCRIPTION,
        parameters = mapOf(
            "action" to Schema.enumeration(
                values = VyomHubConfig.SAFE_PC_ACTIONS.toList(),
                description = "Safe PC action to run via vyom-hub.",
            ),
            "params" to Schema.obj(
                properties = mapOf(
                    "name" to Schema.string("Application name for open_app action."),
                    "url" to Schema.string("HTTP or HTTPS URL for open_url action."),
                ),
                optionalProperties = listOf("name", "url"),
                description = "Optional parameters for open_app or open_url.",
            ),
        ),
        optionalParameters = listOf("params"),
    )

    private fun buildControlPcDeclarationJson(): JSONObject {
        return JSONObject()
            .put("name", VyomHubConfig.CONTROL_PC_TOOL_NAME)
            .put("description", VyomHubConfig.CONTROL_PC_TOOL_DESCRIPTION)
            .put(
                "parameters",
                JSONObject()
                    .put("type", "OBJECT")
                    .put(
                        "properties",
                        JSONObject()
                            .put(
                                "action",
                                JSONObject()
                                    .put("type", "STRING")
                                    .put("enum", JSONArray(VyomHubConfig.SAFE_PC_ACTIONS.toList()))
                                    .put("description", "Safe PC action to run via vyom-hub."),
                            )
                            .put(
                                "params",
                                JSONObject()
                                    .put("type", "OBJECT")
                                    .put(
                                        "properties",
                                        JSONObject()
                                            .put("name", JSONObject().put("type", "STRING").put("description", "Application name for open_app."))
                                            .put("url", JSONObject().put("type", "STRING").put("description", "HTTP or HTTPS URL for open_url.")),
                                    ),
                            ),
                    )
                    .put("required", JSONArray().put("action")),
            )
    }

    private suspend fun runFirebaseFunctionCalls(
        chat: com.google.firebase.ai.Chat,
        calls: List<FunctionCallPart>,
        executor: suspend (action: String, params: Map<String, Any?>) -> String,
        onMeta: (GenerateContentResponse) -> Unit,
        onDelta: (delta: String, accumulated: String) -> Unit,
    ): String {
        val responseParts = calls.map { call ->
            val argsMap = jsonElementMapToAny(call.args)
            val resultText = executeToolCall(call.name, argsMap, executor)
            FunctionResponsePart(
                name = call.name,
                response = JsonObject(mapOf("result" to JsonPrimitive(resultText))),
                id = call.id,
            )
        }
        val responseContent = content(role = "function") {
            responseParts.forEach { part(it) }
        }
        val followUp = StringBuilder()
        chat.sendMessageStream(responseContent).collect { chunk ->
            onMeta(chunk)
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                followUp.append(delta)
                onDelta(delta, followUp.toString())
            }
        }
        return followUp.toString()
    }

    private suspend fun executeToolCall(
        name: String,
        args: Map<String, Any?>,
        executor: suspend (action: String, params: Map<String, Any?>) -> String,
    ): String {
        if (name != VyomHubConfig.CONTROL_PC_TOOL_NAME) {
            return "Unknown tool: $name"
        }
        val action = args["action"]?.toString()?.trim().orEmpty()
        @Suppress("UNCHECKED_CAST")
        val params = (args["params"] as? Map<String, Any?>) ?: emptyMap()
        return runCatching { executor(action, params) }
            .getOrElse { err -> "PC command failed: ${err.message ?: "unknown error"}" }
    }

    private fun jsonElementMapToAny(raw: Map<String, JsonElement>): Map<String, Any?> {
        return raw.mapValues { (_, element) -> jsonElementToAny(element) }
    }

    private fun jsonElementToAny(element: JsonElement): Any? = when (element) {
        is JsonNull -> null
        is JsonPrimitive -> element.booleanOrNull
            ?: element.longOrNull
            ?: element.doubleOrNull
            ?: element.contentOrNull
        is JsonObject -> element.mapValues { (_, v) -> jsonElementToAny(v) }
        is JsonArray -> element.map { jsonElementToAny(it) }
    }
}
