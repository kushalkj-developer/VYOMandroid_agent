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
)

data class StreamedAiResult(
    val text: String,
    val route: QueryRoute,
    val modelName: String,
    val sources: List<GroundingSource> = emptyList(),
)

/**
 * Smart-routed streaming text + multimodal Gemini client powered by Firebase AI Logic.
 *
 * - Simple/fast prompts -> `gemini-3.5-flash-lite` (ThinkingLevel.MINIMAL, 30s HTTP timeout).
 * - Complex/coding/research prompts -> `gemini-4-hydrogen` (ThinkingLevel.HIGH, 90s HTTP timeout,
 *   structured step-by-step system instructions, and Google Search grounding enabled).
 *
 * Always streams responses via `sendMessageStream` / `generateContentStream`, retries without
 * search grounding if a project rejects the search tool, and falls back gracefully on transient errors.
 */
class JarvisAssistantRepository(
    private val customApiKeyProvider: () -> String? = { null },
    private val engineModeProvider: () -> ApiEngineMode = { ApiEngineMode.AUTO_PREFER_KEY },
) {

    private var cachedSignature: String? = null
    private var cachedFastModel: GenerativeModel? = null
    private var cachedComplexGroundedModel: GenerativeModel? = null
    private var cachedComplexStandardModel: GenerativeModel? = null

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
            append("You are Z.I.O. (Zero Input Operator), a fast Android voice assistant. ")
            append(toneDirective)
            append(" Use plain spoken text without markdown asterisks, bullet lists, or code blocks.")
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
            append("You are Z.I.O. (Zero Input Operator) operating in Deep Reasoning mode inside the Z.I.O output console. ")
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
        val signature = "${ctx.userName}|${ctx.userCity}|${ctx.tone.name}|${ctx.savedNotes.joinToString("||")}|${ctx.recalledMemories.joinToString("||")}|${ctx.rollingSummary}|${ctx.customMasterPrompt}|${ctx.memoryContextBlock}|${ctx.activeRulesBlock}|${ctx.etiquetteDirective}|${ctx.styleDirective}|${ctx.generativeHudCardsEnabled}"
        if (cachedSignature == signature &&
            cachedFastModel != null &&
            cachedComplexGroundedModel != null &&
            cachedComplexStandardModel != null
        ) {
            return
        }
        val fastSys = buildFastSystemInstruction(ctx)
        val complexSys = buildComplexSystemInstruction(ctx)

        cachedFastModel = Firebase.ai.generativeModel(
            modelName = SmartPromptRouter.FAST_MODEL,
            systemInstruction = fastSys,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 15_000L),
        )

        cachedComplexGroundedModel = Firebase.ai.generativeModel(
            modelName = SmartPromptRouter.COMPLEX_MODEL,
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
            modelName = SmartPromptRouter.COMPLEX_MODEL,
            systemInstruction = complexSys,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            requestOptions = RequestOptions(timeoutInMillis = 65_000L),
        )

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

    private data class DirectAttempt(
        val modelName: String,
        val thinkingLevel: String,
        val systemInstruction: String,
        val useSearchGrounding: Boolean,
        val timeoutMs: Long,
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
        val fastSys = buildFastSystemInstructionText(ctx)
        val complexSys = buildComplexSystemInstructionText(ctx)
        val attempts: List<DirectAttempt> = when {
            decision.route == QueryRoute.COMPLEX && decision.useSearchGrounding -> listOf(
                DirectAttempt(SmartPromptRouter.COMPLEX_MODEL, "HIGH", complexSys, true, COMPLEX_PRIMARY_TIMEOUT_MS),
                DirectAttempt(SmartPromptRouter.COMPLEX_MODEL, "LOW", complexSys, false, COMPLEX_UNGROUNDED_TIMEOUT_MS),
                DirectAttempt(SmartPromptRouter.FAST_MODEL, "MINIMAL", fastSys, false, COMPLEX_FALLBACK_TIMEOUT_MS),
            )
            decision.route == QueryRoute.COMPLEX -> listOf(
                DirectAttempt(SmartPromptRouter.COMPLEX_MODEL, "LOW", complexSys, false, COMPLEX_UNGROUNDED_TIMEOUT_MS),
                DirectAttempt(SmartPromptRouter.FAST_MODEL, "MINIMAL", fastSys, false, COMPLEX_FALLBACK_TIMEOUT_MS),
            )
            else -> listOf(
                DirectAttempt(SmartPromptRouter.FAST_MODEL, "MINIMAL", fastSys, false, FAST_PRIMARY_TIMEOUT_MS),
                DirectAttempt(SmartPromptRouter.COMPLEX_MODEL, "LOW", complexSys, false, FAST_FALLBACK_TIMEOUT_MS),
            )
        }

        var lastError: Exception? = null
        attempts.forEachIndexed { idx, attempt ->
            val hasNext = idx < attempts.lastIndex
            try {
                onAttemptReset()
                val (text, sources) = withTimeout(attempt.timeoutMs) {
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
                        readTimeoutMs = attempt.timeoutMs.toInt(),
                        onChunk = { delta, accumulated, _ -> onChunk(delta, accumulated) },
                    )
                }
                return StreamedAiResult(
                    text = text,
                    route = decision.route,
                    modelName = attempt.modelName,
                    sources = sources,
                )
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Direct REST ${attempt.modelName} timed out after ${attempt.timeoutMs}ms", e)
                if (!hasNext) throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val retryable = isTransientAiFailure(e) ||
                    (attempt.useSearchGrounding && isSearchToolRejection(e))
                if (!hasNext || !retryable) {
                    throw e
                }
                Log.w(TAG, "Direct REST ${attempt.modelName} failed transiently; trying next route", e)
            }
        }
        throw lastError ?: IllegalStateException("No Gemini REST route succeeded.")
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

        val attempts: List<Triple<GenerativeModel, Long, String>> = when {
            decision.route == QueryRoute.COMPLEX && decision.useSearchGrounding -> listOf(
                Triple(complexGrounded, COMPLEX_PRIMARY_TIMEOUT_MS, SmartPromptRouter.COMPLEX_MODEL),
                Triple(complexStandard, COMPLEX_UNGROUNDED_TIMEOUT_MS, SmartPromptRouter.COMPLEX_MODEL),
                Triple(fastModel, COMPLEX_FALLBACK_TIMEOUT_MS, SmartPromptRouter.FAST_MODEL),
            )
            decision.route == QueryRoute.COMPLEX -> listOf(
                Triple(complexStandard, COMPLEX_UNGROUNDED_TIMEOUT_MS, SmartPromptRouter.COMPLEX_MODEL),
                Triple(fastModel, COMPLEX_FALLBACK_TIMEOUT_MS, SmartPromptRouter.FAST_MODEL),
            )
            else -> listOf(
                Triple(fastModel, FAST_PRIMARY_TIMEOUT_MS, SmartPromptRouter.FAST_MODEL),
                Triple(complexStandard, FAST_FALLBACK_TIMEOUT_MS, SmartPromptRouter.COMPLEX_MODEL),
            )
        }

        var lastError: Exception? = null
        attempts.forEachIndexed { idx, (model, timeoutMs, modelName) ->
            val hasNext = idx < attempts.lastIndex
            try {
                collectedSources.clear()
                onAttemptReset()
                val text = withTimeout(timeoutMs) {
                    streamBlock(model, collectSources)
                }
                return StreamedAiResult(
                    text = text,
                    route = decision.route,
                    modelName = modelName,
                    sources = collectedSources.values.take(6),
                )
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Model $modelName timed out after ${timeoutMs}ms (attempt ${idx + 1}/${attempts.size})", e)
                if (!hasNext) throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val retryable = isTransientAiFailure(e) || (idx == 0 && decision.useSearchGrounding && isSearchToolRejection(e))
                if (!hasNext || !retryable) {
                    throw e
                }
                Log.w(TAG, "Model $modelName failed transiently (attempt ${idx + 1}/${attempts.size}); trying next route", e)
            }
        }
        throw lastError ?: IllegalStateException("No model route succeeded.")
    }

    suspend fun streamReply(
        userMessage: String,
        history: List<Content>,
        context: AssistantRuntimeContext,
        decision: RoutingDecision = SmartPromptRouter.route(userMessage, proModeEnabled = context.proModeEnabled),
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        val customKey = resolveActiveCustomKey()
        if (customKey != null) {
            return executeDirectRestStream(
                apiKey = customKey,
                ctx = context,
                decision = decision,
                history = history,
                onAttemptReset = onAttemptReset,
                onChunk = onChunk,
            )
        }
        val safeHistory = normalizeContentHistoryForFirebase(history)
        return executeRoutedStream(context, decision, onAttemptReset) { model, onMeta ->
            val chat = model.startChat(history = safeHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(decision.cleanedPrompt).collect { chunk ->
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
            val res = streamReply(
                userMessage = prompt,
                history = emptyList(),
                context = AssistantRuntimeContext(lowLatencyMode = true),
                decision = RoutingDecision(
                    route = QueryRoute.FAST,
                    cleanedPrompt = prompt,
                    useSearchGrounding = false,
                    modelName = SmartPromptRouter.FAST_MODEL,
                    forcedByUser = false,
                    reason = "Memory extraction",
                ),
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
        decision: RoutingDecision = SmartPromptRouter.route(
            rawPrompt = prompt,
            proModeEnabled = context.proModeEnabled,
            hasMultimodal = attachedBitmap != null || (fileBytes != null && !fileMimeType.isNullOrBlank()),
        ),
        onAttemptReset: () -> Unit,
        onChunk: (delta: String, accumulated: String) -> Unit,
    ): StreamedAiResult {
        val customKey = resolveActiveCustomKey()
        if (customKey != null) {
            return executeDirectRestStream(
                apiKey = customKey,
                ctx = context,
                decision = decision,
                history = history,
                attachedBitmap = attachedBitmap,
                fileBytes = fileBytes,
                fileMimeType = fileMimeType,
                onAttemptReset = onAttemptReset,
                onChunk = onChunk,
            )
        }
        val hasMultimodal = attachedBitmap != null || (fileBytes != null && !fileMimeType.isNullOrBlank())
        val safeHistory = normalizeContentHistoryForFirebase(history)
        return executeRoutedStream(context, decision, onAttemptReset) { model, onMeta ->
            val accumulated = StringBuilder()
            val flow = if (hasMultimodal) {
                val turnContent = content("user") {
                    if (attachedBitmap != null) {
                        image(attachedBitmap)
                    }
                    if (fileBytes != null && !fileMimeType.isNullOrBlank()) {
                        inlineData(fileBytes, fileMimeType)
                    }
                    text(decision.cleanedPrompt)
                }
                model.startChat(history = safeHistory).sendMessageStream(turnContent)
            } else {
                model.startChat(history = safeHistory).sendMessageStream(decision.cleanedPrompt)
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
        val decision = SmartPromptRouter.route(
            rawPrompt = prompt,
            proModeEnabled = context.proModeEnabled,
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
}
