package com.example.agent

import android.util.Log
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomCommandTarget
import com.example.voice.GeminiDirectRestClient
import com.example.voice.SmartPromptRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

data class ProjectRouterExecutionConfig(
    val apiKey: String,
    val modelId: String,
)

/**
 * The 4 core execution routes chosen by VYOM's universal thinking brain.
 */
enum class ApiRouteDecisionType(val badgeLabel: String) {
    BROWSING("BROWSING"),
    ANDROID_CONTROL("ANDROID"),
    PC_CONTROL("PC"),
    MEMORY_RECALL("MEMORY"),
}

/**
 * Dynamic reasoning depth chosen per task by the thinking brain.
 */
enum class ThinkingDepth(val badgeLabel: String, val thinkingLevelName: String) {
    QUICK("QUICK", "LOW"),
    DEEP("DEEP", "HIGH"),
}

/**
 * A single route decision produced after analyzing user input.
 */
data class ApiRouteDecision(
    val route: ApiRouteDecisionType,
    val intent: String,
    val actionType: String = "",
    val appName: String = "",
    val target: String = "",
    val text: String = "",
    val permissionNeeded: Boolean = false,
    val deviceCommand: String = "",
    val deviceParam: String = "",
    val androidGoal: String = "",
    val pcAction: String = "",
    val pcParamsJson: String = "{}",
    val searchQuery: String = "",
    val memoryAction: String = "NONE",
    val memoryContent: String = "",
    val connectorId: String = "",
    val connectorOperation: String = "",
    val connectorQuery: String = "",
)

/**
 * Unified thinking-brain plan containing understanding, dynamic depth, safety checks,
 * clarification, verification target, and one or more ordered route decisions.
 */
data class ApiRoutingResult(
    val primaryRoute: ApiRouteDecisionType,
    val decisions: List<ApiRouteDecision>,
    val reasoning: String,
    val spokenAcknowledgment: String = "",
    val clarifyingQuestion: String = "",
    val usedApi: Boolean = false,
    val modelUsed: String = "",
    val understanding: String = "",
    val thinkingDepth: ThinkingDepth = ThinkingDepth.QUICK,
    val needsSearchGrounding: Boolean = false,
    val requiresSendConfirmation: Boolean = false,
    val confirmationPrompt: String = "",
    val verifyGoal: String = "",
) {
    val needsClarification: Boolean
        get() = clarifyingQuestion.isNotBlank()

    fun toRouteBadge(): String {
        if (needsClarification) {
            return if (usedApi) "API · CLARIFY" else "LOCAL · CLARIFY"
        }
        val uniqueLabels = decisions.map { it.route.badgeLabel }.distinct()
        val label = if (uniqueLabels.isEmpty()) primaryRoute.badgeLabel else uniqueLabels.joinToString(" + ")
        return if (usedApi) "API · $label" else "LOCAL · $label"
    }

    fun toThinkingBadge(): String = when {
        needsClarification -> if (usedApi) "API · CLARIFY" else "LOCAL · CLARIFY"
        requiresSendConfirmation -> "VERIFY · SEND"
        decisions.size > 1 -> "AGENT · PLAN"
        thinkingDepth == ThinkingDepth.DEEP -> "THINKING · DEEP"
        else -> "THINKING · QUICK"
    }

    fun normalizedConfirmationPrompt(rawInput: String): String {
        val candidate = confirmationPrompt.trim()
        if (candidate.isNotBlank()) {
            return if (candidate.contains("can i send", ignoreCase = true) ||
                candidate.contains("should i proceed", ignoreCase = true)
            ) {
                candidate
            } else {
                "${candidate.trimEnd('.', '?', '!')} — Can I send?"
            }
        }
        return AgentSafetyGuard.buildSendVerificationPrompt(rawInput)
    }
}

/**
 * Universal API-first Thinking Brain across all 4 routes:
 *   1) BROWSING — live web search, news, weather, coding, analysis, writing, Q&A
 *   2) ANDROID_CONTROL — native Android actions or live-cursor screen automation
 *   3) PC_CONTROL — remote Windows PC actions over Cloudflare vyom-hub
 *   4) MEMORY_RECALL — recalling or saving facts across mobile + PC synced memories
 *
 * Uses Gemini structured JSON output from the active 5-Project `API-1` Router slot.
 */
object VyomApiIntentRouter {

    private const val TAG = "VyomApiIntentRouter"
    private const val PRIMARY_TIMEOUT_MS = 2_000L

    @Volatile
    var routerExecutionProvider: () -> ProjectRouterExecutionConfig? = { null }

    /**
     * Strict 1-word / instant device-control whitelist that bypasses the AI brain
     * for zero-latency hardware control. Every other input goes through VYOM's thinking brain.
     */
    private val ATOMIC_LOCAL_CONTROL_REGEX = Regex(
        """(?i)^(?:please\s+)?(?:mute|unmute|home|go\s+home|back|go\s+back|recents|pause|resume|stop|flashlight|torch|volume\s+(?:up|down))$""",
    )

    private val BROWSING_CUES_REGEX = Regex(
        """(?i)\b(weather|forecast|temperature|rain|news|headline|latest|today|tonight|right\s+now|current(?:ly)?|live\s+score|match\s+score|stock|price\s+of|bitcoin|crypto|exchange\s+rate|google|browse|search\s+the\s+web|search\s+online|look\s+up|who\s+is\s+the\s+current|who\s+won|release\s+date|when\s+is|near\s+me|restaurants?\s+near|directions?\s+to|map\s+of|http://|https://|www\.|\.com\b|\.org\b|\.in\b)\b""",
    )

    private val MEMORY_RECALL_REGEX = Regex(
        """(?i)\b(what\s+(?:did|have)\s+i\s+(?:ask|tell|say|told|mention)|did\s+i\s+(?:tell|ask)\s+you|do\s+you\s+remember|recall|my\s+notes|saved\s+notes|list\s+(?:my\s+)?memories|show\s+(?:my\s+)?memories|what\s+do\s+you\s+remember|from\s+yesterday|told\s+you\s+(?:yesterday|before|earlier)|remember\s+what\s+i|mera\s+note|kya\s+yaad\s+hai|yaad\s+hai\s+kya|yaad\s+hai)\b""",
    )

    private val MEMORY_SAVE_REGEX = Regex(
        """(?i)(?:^|\b)(remember\s+(?:that|this|my)?|yaad\s+rakhna|yad\s+rakhna|don'?t\s+forget|bhoolna\s+mat|keep\s+in\s+mind|note\s+(?:this|down|kar\s+lo)|save\s+(?:this|to\s+memory|kar\s+lo)|it'?s\s+important|important\s+hai)\b""",
    )

    private val ANDROID_DEVICE_REGEX = Regex(
        """(?i)\b(open|launch|start|khol|kholo|close|battery|flashlight|torch|volume|mute|unmute|brightness|timer|alarm|utha\s+de|reminder|wifi|wi-fi|bluetooth|hotspot|airplane|dnd|do\s+not\s+disturb|ring\s+phone|find\s+phone|call|dial|sms|text\s+message|whatsapp|youtube|youtube\.com|youtu\.be|chrome|spotify|instagram|maps|camera|gallery|settings|calculator|clock|calendar|play|bajao|chalao|pause|resume|next\s+song|previous\s+song|skip\s+song|take\s+(?:a\s+)?screenshot|lock\s+(?:my\s+)?(?:phone|device|screen)|scroll|tap|click|type)\b""",
    )

    private val GENERATIVE_WRITE_REGEX = Regex(
        """(?i)^(?:please\s+)?(?:write|code|develop|build|create|generate|draft|compose|explain|define|compare|summarize|translate|samjha|banao|likho)\b(?!.*\b(?:here|at\s+the\s+cursor|and\s+send)\b)""",
    )

    private val SIMPLE_DEFAULT_COMMAND_REGEX = Regex(
        """(?i)^(?:please\s+)?(?:(?:open|launch|start)\s+[a-z0-9 .+\-]{2,24}|(?:turn\s+(?:on|off)|toggle)\s+(?:the\s+)?(?:flashlight|torch|wifi|wi-fi|bluetooth|hotspot|dnd|do\s+not\s+disturb)|mute|unmute|volume\s+(?:up|down)|(?:check\s+)?(?:my\s+)?battery(?:\s+level)?|go\s+home|go\s+back|scroll\s+(?:up|down|left|right)|lock\s+(?:my\s+)?(?:phone|device|screen)|take\s+(?:a\s+)?screenshot)$""",
    )

    private val EXTRA_INTENT_BLOCKER_REGEX = Regex(
        """(?i)(?:\b(?:and|then|also|ask|search|find|tell|prompt|type|write|draft|code|develop|generate|explain|summarize|translate|send|email|mail|message|whatsapp|remember|recall|note|pc|laptop|desktop|computer|weather|news|latest|today|what|who|where|when|why|how|which)\b|[,;])""",
    )

    private val GENERAL_QUESTION_REGEX = Regex(
        """(?i)^(?:what|who|where|when|why|how|which|explain|define|compare|tell\s+me\s+about|summarize|write|draft|calculate|convert|translate)\b""",
    )

    private val HINGLISH_DEEP_REGEX = Regex(
        """(?i)\b(samjha(?:o|na)?|batao\s+kaise|code\s+likh|program\s+bana|architecture|debug|error\s+fix|plan\s+bana|roadmap|compare\s+kar|difference\s+bata)\b""",
    )

    private val HINGLISH_SEND_REGEX = Regex(
        """(?i)\b(?:bhej\s+do|bhej\s+de|send\s+kar|msg\s+kar|message\s+kar|whatsapp\s+(?:pe|par)\s+bata|mail\s+kar\s+do|email\s+bhej)\b""",
    )

    private fun routerSystemInstruction(): String =
        "Fast decision-only router. NO deep analysis or explanations. Output ONLY valid JSON:\n" +
            "{\"primaryRoute\":\"BROWSING|ANDROID_CONTROL|PC_CONTROL|MEMORY_RECALL\"," +
            "\"thinkingDepth\":\"QUICK|DEEP\",\"needsSearchGrounding\":false," +
            "\"requiresSendConfirmation\":false,\"confirmationPrompt\":\"\"," +
            "\"clarifyingQuestion\":\"\",\"decisions\":[{\"route\":\"...\",\"intent\":\"short\"," +
            "\"actionType\":\"CONVERSATION|DEVICE_CONTROL|OPEN_APP|UI_AUTOMATION|DRAFT_AND_SEND|PC_ACTION|MEMORY|CONNECTOR\"," +
            "\"appName\":\"\",\"target\":\"\",\"text\":\"\",\"permissionNeeded\":false," +
            "\"deviceCommand\":\"NONE\",\"deviceParam\":\"\",\"androidGoal\":\"\"," +
            "\"pcAction\":\"\",\"pcParamsJson\":\"{}\",\"searchQuery\":\"\"," +
            "\"memoryAction\":\"NONE\",\"memoryContent\":\"\",\"connectorId\":\"NONE\"," +
            "\"connectorOperation\":\"NONE\",\"connectorQuery\":\"\"}]}\n" +
            "Rules: set requiresSendConfirmation=true & permissionNeeded=true for send/delete/pay/post. " +
            "Always route 'open <app> and <task>' or 'open youtube.com and <task>' to ANDROID_CONTROL (actionType=UI_AUTOMATION, appName='<app>', androidGoal=full task), NEVER BROWSING. " +
            "Keep decisions concise (1-3 items max)."

    /**
     * Returns true ONLY for 1-word / instant atomic device controls that execute locally with zero delay.
     * Every other input goes through VYOM's Universal Thinking Brain when online.
     */
    fun isAtomicLocalControl(rawInput: String): Boolean {
        val clean = rawInput.trim().trimEnd('.', '!', '?').trim()
        if (clean.isEmpty()) return false
        return ATOMIC_LOCAL_CONTROL_REGEX.matches(clean)
    }

    /**
     * Legacy helper retained for compatibility checks of plain single-intent commands.
     * Live routing in [VoiceEngineViewModel] uses [isAtomicLocalControl] so non-atomic inputs always think.
     */
    fun isSimpleDefaultCommand(rawInput: String): Boolean {
        val clean = rawInput.trim().trimEnd('.', '!', '?').trim()
        if (clean.isEmpty()) return false
        if (EXTRA_INTENT_BLOCKER_REGEX.containsMatchIn(clean)) return false
        return SIMPLE_DEFAULT_COMMAND_REGEX.matches(clean)
    }

    /**
     * Checks whether a 5-Project Router API key + model is configured.
     */
    fun isRouterReady(): Boolean = routerExecutionProvider() != null

    /**
     * Sends the input + conversation context through the 5-Project `API-1` Router slot.
     * Falls back cleanly to [fallbackClassify] if offline, unconfigured, or request fails.
     */
    suspend fun classifyWithThinking(
        rawInput: String,
        pcOnline: Boolean,
        memoryHints: List<String> = emptyList(),
        activeTaskTitles: List<String> = emptyList(),
        recentHistory: List<String> = emptyList(),
        activeConnectorNames: List<String> = emptyList(),
    ): ApiRoutingResult {
        val clean = rawInput.trim()
        if (clean.isEmpty()) {
            return ApiRoutingResult(
                primaryRoute = ApiRouteDecisionType.BROWSING,
                decisions = listOf(ApiRouteDecision(ApiRouteDecisionType.BROWSING, "")),
                reasoning = "Empty input defaulted to browsing/assistant.",
            )
        }

        val config = routerExecutionProvider() ?: return fallbackClassify(clean, pcOnline)

        val prompt = buildString {
            appendLine("User input: \"$clean\"")
            appendLine("PC VYOM online: $pcOnline")
            appendLine(
                "Active Connectors (Google Workspace + App Connectors): ${
                    if (activeConnectorNames.isEmpty()) "None connected yet (still tag connectorId if clearly asked so VYOM can prompt consent/setup)"
                    else activeConnectorNames.joinToString(", ")
                }",
            )
            if (recentHistory.isNotEmpty()) {
                appendLine("Recent conversation:")
                recentHistory.takeLast(6).forEach { turn ->
                    appendLine("  - ${turn.take(220)}")
                }
            }
            if (memoryHints.isNotEmpty()) {
                appendLine("Saved memory preview: ${memoryHints.take(6).joinToString(" | ").take(320)}")
            }
            if (activeTaskTitles.isNotEmpty()) {
                appendLine("Currently running tasks: ${activeTaskTitles.take(4).joinToString("; ")}")
            }
            appendLine("Decide route(s) fast. No analysis. Return JSON.")
        }

        val output = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                GeminiDirectRestClient.generateAgentJsonFast(
                    apiKey = config.apiKey,
                    modelName = config.modelId,
                    systemInstruction = routerSystemInstruction(),
                    prompt = prompt,
                    maxOutputTokens = 256,
                    thinkingSupported = true,
                    disableThinking = true,
                    timeoutMs = PRIMARY_TIMEOUT_MS.toInt(),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "5-Project Router model '${config.modelId}' failed (${e.message})")
            null
        }
        if (!output.isNullOrBlank()) {
            parseRoutingJson(output)?.let { parsed ->
                return parsed.copy(usedApi = true, modelUsed = config.modelId)
            }
        }

        return fallbackClassify(clean, pcOnline)
    }

    /**
     * Parses a structured JSON response from Gemini into an [ApiRoutingResult].
     */
    fun parseRoutingJson(rawJson: String): ApiRoutingResult? {
        return try {
            val obj = JSONObject(rawJson.trim())
            val arr = obj.optJSONArray("decisions") ?: return null
            val decisions = mutableListOf<ApiRouteDecision>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val route = parseRouteType(item.optString("route")) ?: continue
                val intent = item.optString("intent").trim()
                val actionType = item.optString("actionType").trim().uppercase(Locale.US)
                val appName = item.optString("appName").trim()
                val target = item.optString("target").trim()
                val text = item.optString("text").trim()
                val permissionNeeded = item.optBoolean("permissionNeeded", false)
                val deviceCommand = item.optString("deviceCommand").trim().uppercase(Locale.US)
                    .takeUnless { it == "NONE" }.orEmpty()
                val deviceParam = item.optString("deviceParam").trim()
                val androidGoal = item.optString("androidGoal").trim()
                val pcAction = item.optString("pcAction").trim()
                val pcParamsJson = item.optString("pcParamsJson").trim().ifBlank { "{}" }
                val searchQuery = item.optString("searchQuery").trim()
                val memoryAction = item.optString("memoryAction").trim().uppercase(Locale.US)
                    .takeIf { it in setOf("RECALL", "SAVE", "NONE") } ?: "NONE"
                val memoryContent = item.optString("memoryContent").trim()
                val rawConnectorId = item.optString("connectorId").trim().uppercase(Locale.US)
                    .takeUnless { it.isBlank() || it == "NONE" }.orEmpty()
                val rawConnectorOp = item.optString("connectorOperation").trim().uppercase(Locale.US)
                    .takeUnless { it.isBlank() || it == "NONE" }.orEmpty()
                val connectorQuery = item.optString("connectorQuery").trim()

                decisions += ApiRouteDecision(
                    route = route,
                    intent = intent,
                    actionType = actionType,
                    appName = appName,
                    target = target,
                    text = text,
                    permissionNeeded = permissionNeeded,
                    deviceCommand = deviceCommand,
                    deviceParam = deviceParam,
                    androidGoal = androidGoal,
                    pcAction = pcAction,
                    pcParamsJson = pcParamsJson,
                    searchQuery = searchQuery,
                    memoryAction = memoryAction,
                    memoryContent = memoryContent,
                    connectorId = rawConnectorId,
                    connectorOperation = rawConnectorOp,
                    connectorQuery = connectorQuery,
                )
            }
            val clarifyingQuestion = obj.optString("clarifyingQuestion").trim()
            if (decisions.isEmpty() && clarifyingQuestion.isBlank()) return null
            val primary = parseRouteType(obj.optString("primaryRoute"))
                ?: decisions.firstOrNull()?.route
                ?: ApiRouteDecisionType.BROWSING
            val reasoning = obj.optString("reasoning").trim()
            val ack = obj.optString("spokenAcknowledgment").trim()
            val understanding = obj.optString("understanding").trim()
            val depth = if (obj.optString("thinkingDepth").trim().equals("DEEP", ignoreCase = true)) {
                ThinkingDepth.DEEP
            } else {
                ThinkingDepth.QUICK
            }
            val needsSearch = obj.optBoolean("needsSearchGrounding", false)
            val requiresConfirm = obj.optBoolean("requiresSendConfirmation", false) ||
                decisions.any { it.permissionNeeded }
            val confirmPrompt = obj.optString("confirmationPrompt").trim()
            val verifyGoal = obj.optString("verifyGoal").trim()
            ApiRoutingResult(
                primaryRoute = primary,
                decisions = decisions,
                reasoning = reasoning,
                spokenAcknowledgment = ack,
                clarifyingQuestion = clarifyingQuestion,
                usedApi = true,
                understanding = understanding,
                thinkingDepth = depth,
                needsSearchGrounding = needsSearch,
                requiresSendConfirmation = requiresConfirm,
                confirmationPrompt = confirmPrompt,
                verifyGoal = verifyGoal,
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Builds an honest post-execution verification summary for multi-step agent runs.
     * Never claims full success if any step failed.
     */
    fun buildVerificationSummary(
        outcomes: List<Pair<String, MultitaskOrchestrator.TaskExecutionResult>>,
        verifyGoal: String = "",
    ): String {
        if (outcomes.isEmpty()) return "No steps ran."
        val succeeded = outcomes.filter { it.second.ok }
        val failed = outcomes.filterNot { it.second.ok }
        val goalSuffix = if (verifyGoal.isNotBlank()) " Goal: ${verifyGoal.trimEnd('.')}." else ""
        return when {
            failed.isEmpty() -> {
                val countLabel = if (succeeded.size == 1) "1 step" else "${succeeded.size} steps"
                "Verified: all $countLabel completed.$goalSuffix"
            }
            succeeded.isEmpty() -> {
                val reasons = failed.take(2).joinToString("; ") { "${it.first}: ${it.second.summary.ifBlank { "failed" }}" }
                "Verification failed — none of the ${failed.size} steps succeeded ($reasons). Please retry or adjust the command."
            }
            else -> {
                val failList = failed.take(2).joinToString("; ") { "${it.first} (${it.second.summary.ifBlank { "failed" }})" }
                "Verified partial result: ${succeeded.size}/${outcomes.size} steps succeeded. Needs attention: $failList."
            }
        }
    }

    private fun parseRouteType(raw: String): ApiRouteDecisionType? {
        return when (raw.trim().uppercase(Locale.US)) {
            "BROWSING", "WEB", "SEARCH", "WEB_SEARCH" -> ApiRouteDecisionType.BROWSING
            "ANDROID_CONTROL", "ANDROID", "MOBILE", "MOBILE_CONTROL", "PHONE", "DEVICE" -> ApiRouteDecisionType.ANDROID_CONTROL
            "PC_CONTROL", "PC", "DESKTOP", "COMPUTER", "WINDOWS" -> ApiRouteDecisionType.PC_CONTROL
            "MEMORY_RECALL", "MEMORY", "NOTES", "RECALL" -> ApiRouteDecisionType.MEMORY_RECALL
            else -> null
        }
    }

    /**
     * Zero-latency deterministic 4-route fallback classifier used when offline,
     * uninitialized in tests, or when Firebase AI Logic / App Check fails.
     */
    fun fallbackClassify(rawInput: String, pcOnline: Boolean = false): ApiRoutingResult {
        val clean = rawInput.trim()
        val decisions = mutableListOf<ApiRouteDecision>()
        val clauses = AgenticTaskPlanner.splitCompoundClauses(clean)
        val unitList = if (clauses.size >= 2 && !isSingleAppAndSearch(clean)) clauses else listOf(clean)

        if (unitList.size == 1) {
            decisions += classifySingleClause(clean)
        } else {
            // Preserve cohesive "open <app> and search <query>" as a single ANDROID_CONTROL or PC_CONTROL task
            var i = 0
            while (i < unitList.size) {
                val c = unitList[i]
                val next = unitList.getOrNull(i + 1)
                if (next != null && isAppLaunchClause(c) && isSearchClause(next)) {
                    val merged = "$c and $next"
                    decisions += classifySingleClause(merged)
                    i += 2
                } else {
                    decisions += classifySingleClause(c)
                    i += 1
                }
            }
        }

        val finalDecisions = if (decisions.isEmpty()) {
            listOf(ApiRouteDecision(ApiRouteDecisionType.BROWSING, clean, searchQuery = clean))
        } else {
            decisions
        }
        val primary = finalDecisions.first().route
        val isDeep = SmartPromptRouter.requiresHighCapability(clean) ||
            GENERATIVE_WRITE_REGEX.containsMatchIn(clean) ||
            HINGLISH_DEEP_REGEX.containsMatchIn(clean) ||
            finalDecisions.size >= 2
        val needsSearch = BROWSING_CUES_REGEX.containsMatchIn(clean) ||
            SmartPromptRouter.needsSearchGrounding(clean.lowercase(Locale.US))
        val needsSendConfirm = AgentSafetyGuard.isOutboundMessageOrEmailCommand(clean) ||
            HINGLISH_SEND_REGEX.containsMatchIn(clean)
        val confirmPrompt = if (needsSendConfirm) {
            AgentSafetyGuard.buildSendVerificationPrompt(clean)
        } else {
            ""
        }
        val reason = when (primary) {
            ApiRouteDecisionType.PC_CONTROL ->
                if (pcOnline) "Detected PC-targeted command; routing to vyom-hub."
                else "Detected PC-targeted command; PC is currently offline."
            ApiRouteDecisionType.MEMORY_RECALL -> "Detected memory save or recall request across mobile and PC memories."
            ApiRouteDecisionType.ANDROID_CONTROL -> "Detected Android device action or live-cursor app goal."
            ApiRouteDecisionType.BROWSING -> "Detected web browsing, live info, coding, or general knowledge query."
        }
        val verifyGoal = when {
            finalDecisions.size > 1 -> "All ${finalDecisions.size} planned steps complete as requested."
            primary == ApiRouteDecisionType.PC_CONTROL -> "PC command executes on Windows PC."
            primary == ApiRouteDecisionType.MEMORY_RECALL -> "Memory is accurately recalled or persisted."
            primary == ApiRouteDecisionType.ANDROID_CONTROL -> "Requested Android action or app goal completes."
            else -> "Complete, clear answer returned."
        }
        return ApiRoutingResult(
            primaryRoute = primary,
            decisions = finalDecisions,
            reasoning = reason,
            usedApi = false,
            modelUsed = "local-fallback",
            understanding = clean,
            thinkingDepth = if (isDeep) ThinkingDepth.DEEP else ThinkingDepth.QUICK,
            needsSearchGrounding = needsSearch,
            requiresSendConfirmation = needsSendConfirm,
            confirmationPrompt = confirmPrompt,
            verifyGoal = verifyGoal,
        )
    }

    private fun classifySingleClause(clause: String): ApiRouteDecision {
        val clean = clause.trim()
        val target = VyomCommandRegistry.parseCommandTarget(clean)

        // 1) PC control takes priority whenever PC/laptop/desktop is explicitly targeted
        if (target == VyomCommandTarget.PC || target == VyomCommandTarget.BOTH) {
            val direct = VyomCommandRegistry.parseDirectPcAction(clean)
            return ApiRouteDecision(
                route = ApiRouteDecisionType.PC_CONTROL,
                intent = clean,
                pcAction = direct?.action.orEmpty(),
                pcParamsJson = direct?.params?.toString() ?: "{}",
            )
        }

        // 2) Memory recall or save
        if (MEMORY_RECALL_REGEX.containsMatchIn(clean)) {
            return ApiRouteDecision(
                route = ApiRouteDecisionType.MEMORY_RECALL,
                intent = clean,
                memoryAction = "RECALL",
                memoryContent = clean,
            )
        }
        if (MEMORY_SAVE_REGEX.containsMatchIn(clean) || VyomCommandRegistry.isMemoryOrImportantTrigger(clean)) {
            val extracted = extractMemoryFact(clean)
            return ApiRouteDecision(
                route = ApiRouteDecisionType.MEMORY_RECALL,
                intent = clean,
                memoryAction = "SAVE",
                memoryContent = extracted,
            )
        }

        // 2b) Google Workspace or Manual App Connector queries / actions (bare "open <app>" falls through to Android launcher)
        val inferredGoogle = com.example.connectors.GoogleConnectorRegistry.inferPlanFromQuery(clean)
        if (inferredGoogle != null) {
            return ApiRouteDecision(
                route = ApiRouteDecisionType.BROWSING,
                intent = clean,
                searchQuery = clean,
                connectorId = inferredGoogle.connectorId.wireKey,
                connectorOperation = inferredGoogle.operation.wireKey,
                connectorQuery = inferredGoogle.query,
            )
        }
        val inferredApp = com.example.connectors.AppConnectorRegistry.inferPlanFromQuery(clean)
        if (inferredApp != null) {
            return ApiRouteDecision(
                route = ApiRouteDecisionType.BROWSING,
                intent = clean,
                searchQuery = clean,
                connectorId = inferredApp.connectorId.wireKey,
                connectorOperation = inferredApp.operation.wireKey,
                connectorQuery = inferredApp.query,
            )
        }
        if (clean.lowercase(Locale.US).contains("@mcp") || Regex("""(?i)\bmcp\b""").containsMatchIn(clean)) {
            return ApiRouteDecision(
                route = ApiRouteDecisionType.BROWSING,
                intent = clean,
                searchQuery = clean,
                connectorId = "MCP",
                connectorOperation = "SEARCH",
                connectorQuery = clean,
            )
        }

        // 3) Generative coding / writing / explanation requests (English + Hinglish)
        if ((GENERATIVE_WRITE_REGEX.containsMatchIn(clean) || HINGLISH_DEEP_REGEX.containsMatchIn(clean)) &&
            !isSingleAppAndAction(clean) &&
            !Regex("""(?i)^(?:write|draft)\s+(?:a\s+|an\s+)?(?:message|email|mail|sms|whatsapp|text)\b""").containsMatchIn(clean)
        ) {
            return ApiRouteDecision(
                route = ApiRouteDecisionType.BROWSING,
                intent = clean,
                searchQuery = clean,
            )
        }

        // 4) Android native control or live-cursor automation (including "open YouTube and search ..." and "open youtube.com and do task")
        if (ANDROID_DEVICE_REGEX.containsMatchIn(clean) && !isPureWebWeatherOrInfoQuery(clean)) {
            val isCompoundAppGoal = isSingleAppAndAction(clean)
            val needsCursor = isCompoundAppGoal ||
                AgenticTaskPlanner.parseFastCompoundPlan(clean)?.subtasks?.any { it.lane == TaskLane.SCREEN_AGENT } == true
            val fastApp = if (needsCursor) AgentSafetyGuard.extractFastLaunchAppFromGoal(clean).orEmpty() else ""
            return ApiRouteDecision(
                route = ApiRouteDecisionType.ANDROID_CONTROL,
                intent = clean,
                actionType = if (needsCursor) "UI_AUTOMATION" else "DEVICE_CONTROL",
                appName = fastApp,
                androidGoal = if (needsCursor) clean else "",
            )
        }

        // 5) Browsing (web search, current info, weather, URLs, general questions)
        if (BROWSING_CUES_REGEX.containsMatchIn(clean) || GENERAL_QUESTION_REGEX.containsMatchIn(clean)) {
            return ApiRouteDecision(
                route = ApiRouteDecisionType.BROWSING,
                intent = clean,
                searchQuery = clean,
            )
        }

        return ApiRouteDecision(
            route = ApiRouteDecisionType.BROWSING,
            intent = clean,
            searchQuery = clean,
        )
    }

    private fun isSingleAppAndSearch(text: String): Boolean = isSingleAppAndAction(text)

    private fun isSingleAppAndAction(text: String): Boolean {
        val clean = text.trim()
        val parts = AgenticTaskPlanner.splitCompoundClauses(clean)
        if (parts.size >= 2) {
            val firstTarget = VyomCommandRegistry.parseCommandTarget(parts[0])
            val followUp = parts[1].trim()
            val followUpTarget = VyomCommandRegistry.parseCommandTarget(followUp)
            val isPcRelated = firstTarget == VyomCommandTarget.PC ||
                firstTarget == VyomCommandTarget.BOTH ||
                followUpTarget == VyomCommandTarget.PC ||
                followUpTarget == VyomCommandTarget.BOTH
            val isSeparateOpen = isAppLaunchClause(followUp)
            val explicitlyExternalWeb = Regex("""(?i)\b(?:weather|forecast|on\s+google|search\s+the\s+web|browse\s+the\s+web)\b""")
                .containsMatchIn(followUp)
            if (isPcRelated || isSeparateOpen || explicitlyExternalWeb) {
                return false
            }
        }
        if (Regex(
                """(?i)^(?:open|launch|go\s+to|start)\s+[a-z0-9 .+\-]{2,36}\s+(?:and|aur|phir|fir)\s+(?:then\s+)?(?:search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate|do|perform|complete|check|watch|listen|like|subscribe|follow|comment|share|scroll|tap|click|navigate|open|run)\s+.+$""",
            ).matches(clean) ||
            Regex(
                """(?i)^[a-z0-9 .+\-]{2,36}\s+(?:app\s+)?(?:khol\s+ke|khol\s+kar|kholo|khol|open\s+karke|open\s+karo|open\s+kar)\s*(?:aur|phir|fir|,|and)?\s*.+$""",
            ).matches(clean) ||
            Regex(
                """(?i)^(?:search(?:\s+for)?|find|look\s+up|ask(?:\s+about)?)\s+.+\s+(?:on|in)\s+(?:youtube|chrome|google|spotify|amazon|maps|instagram|reddit|play\s*store|whatsapp|flipkart|netflix|telegram|gmail|gemini|chatgpt|claude|perplexity|copilot)\s*$""",
            ).matches(clean)
        ) {
            return true
        }
        if (parts.size == 2 && isAppLaunchClause(parts[0]) && parts[1].trim().length >= 2) {
            return true
        }
        return false
    }

    private fun isAppLaunchClause(text: String): Boolean {
        val trimmed = text.trim()
        return Regex("""(?i)^(?:open|launch|start)\s+.+$""").matches(trimmed) ||
            Regex("""(?i)^.+\s+(?:khol|kholo|open\s+kar|open\s+karo|launch\s+kar|chalu\s+kar)[.!?]*$""").matches(trimmed)
    }

    private fun isSearchClause(text: String): Boolean =
        Regex("""(?i)^(?:search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate)\s+.+$""").matches(text.trim())

    private fun isPureWebWeatherOrInfoQuery(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        val hasAppVerb = Regex("""\b(open|launch|start|close|call|dial|set\s+(?:a\s+)?(?:timer|alarm)|turn\s+(?:on|off)|toggle)\b""")
            .containsMatchIn(lower)
        if (hasAppVerb) return false
        return BROWSING_CUES_REGEX.containsMatchIn(lower)
    }

    private fun extractMemoryFact(raw: String): String {
        val stripped = raw.trim()
            .replace(
                Regex("""(?i)^(?:please\s+)?(?:remember\s+(?:that|this)?|yaad\s+rakhna(?:\s+ki)?|yad\s+rakhna(?:\s+ki)?|don'?t\s+forget(?:\s+that)?|bhoolna\s+mat(?:\s+ki)?|keep\s+in\s+mind(?:\s+that)?|note\s+(?:this|down|kar\s+lo)(?:\s+that|:)?|save\s+(?:this|to\s+memory|kar\s+lo)(?:\s+that|:)?)\s*"""),
                "",
            )
            .trim()
        return stripped.ifBlank { raw.trim() }
    }
}
