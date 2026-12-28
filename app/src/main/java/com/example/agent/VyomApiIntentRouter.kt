package com.example.agent

import android.util.Log
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomCommandTarget
import com.example.voice.SmartPromptRouter
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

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
 * Uses Gemini structured JSON output from the active [com.example.voice.ModelWorkSlot.TEXT] API
 * model (and falls back only within that same Text slot on failure).
 */
object VyomApiIntentRouter {

    private const val TAG = "VyomApiIntentRouter"
    private const val PRIMARY_TIMEOUT_MS = 7_000L
    private const val FALLBACK_TIMEOUT_MS = 8_000L

    @Volatile
    var textSlotPlanProvider: () -> com.example.voice.SlotExecutionPlan? = { null }

    @Volatile
    var customKeyOnlyProvider: () -> Boolean = { false }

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
        """(?i)\b(open|launch|start|close|battery|flashlight|torch|volume|mute|unmute|brightness|timer|alarm|reminder|wifi|wi-fi|bluetooth|hotspot|airplane|dnd|do\s+not\s+disturb|ring\s+phone|find\s+phone|call|dial|sms|text\s+message|whatsapp|youtube|chrome|spotify|instagram|maps|camera|gallery|settings|calculator|clock|calendar|play|pause|resume|next\s+song|previous\s+song|skip\s+song|take\s+(?:a\s+)?screenshot|lock\s+(?:my\s+)?(?:phone|device|screen)|scroll|tap|click|type)\b""",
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

    private val routingSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "primaryRoute" to Schema.enumeration(
                    values = listOf("BROWSING", "ANDROID_CONTROL", "PC_CONTROL", "MEMORY_RECALL"),
                    description = "The single most important route for this user input.",
                ),
                "understanding" to Schema.string(
                    description = "Concise 1-sentence summary of what the user genuinely wants, resolving pronouns from conversation history.",
                ),
                "thinkingDepth" to Schema.enumeration(
                    values = listOf("QUICK", "DEEP"),
                    description = "DEEP for coding, building, debugging, architecture, math, strategy, comparisons, writing, multi-step planning, or complex Q&A; QUICK for simple actions, quick facts, or 1-step device commands.",
                ),
                "needsSearchGrounding" to Schema.boolean(
                    description = "True only if answering requires current/live web info (news, weather, prices, scores, recent releases, web facts). False for pure coding, math, device actions, or memory.",
                ),
                "requiresSendConfirmation" to Schema.boolean(
                    description = "True for ANY outbound message, email, WhatsApp, SMS, social post, or destructive action (delete/shutdown) in any phrasing or language.",
                ),
                "confirmationPrompt" to Schema.string(
                    description = "When requiresSendConfirmation is true, a short clear verification prompt summarizing recipient/action and ending with 'Can I send?'",
                ),
                "verifyGoal" to Schema.string(
                    description = "Concrete post-action outcome to verify once execution finishes.",
                ),
                "reasoning" to Schema.string(
                    description = "Brief 1-sentence thinking explanation of why this depth and route(s) were chosen.",
                ),
                "spokenAcknowledgment" to Schema.string(
                    description = "Optional short acknowledgment under 12 words when starting an action.",
                ),
                "clarifyingQuestion" to Schema.string(
                    description = "Optional short clarifying question when the request is genuinely ambiguous, missing a recipient/topic, or unsafe to guess.",
                ),
                "decisions" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "route" to Schema.enumeration(
                                values = listOf("BROWSING", "ANDROID_CONTROL", "PC_CONTROL", "MEMORY_RECALL"),
                                description = "One of the 4 allowed routes.",
                            ),
                            "intent" to Schema.string(
                                description = "Clear self-contained instruction for this route.",
                            ),
                            "actionType" to Schema.enumeration(
                                values = listOf(
                                    "CONVERSATION",
                                    "OPEN_APP",
                                    "DRAFT_AND_SEND",
                                    "UI_AUTOMATION",
                                    "DEVICE_CONTROL",
                                    "PC_ACTION",
                                    "MEMORY",
                                    "CONNECTOR",
                                ),
                                description = "Exact structured action category: OPEN_APP to launch an app; DRAFT_AND_SEND for preparing a message/post/form in an app and asking permission before submitting; UI_AUTOMATION for multi-step screen control; DEVICE_CONTROL for native phone hardware toggles/volume/timer/alarm/lock; CONVERSATION for direct chat/Q&A; PC_ACTION/MEMORY/CONNECTOR as needed.",
                            ),
                            "appName" to Schema.string(
                                description = "Exact app name mentioned or implied by the user in any language (e.g. YouTube, WhatsApp, Instagram, Spotify, Gmail, Maps, Settings, or any installed app).",
                            ),
                            "target" to Schema.string(
                                description = "Exact target recipient, contact name, search subject, or destination inside the app.",
                            ),
                            "text" to Schema.string(
                                description = "Exact message content, search text, caption, note, or payload to type/prepare.",
                            ),
                            "permissionNeeded" to Schema.boolean(
                                description = "True when user permission must be obtained before sending, submitting, paying, deleting, posting, or running an irreversible action.",
                            ),
                            "deviceCommand" to Schema.enumeration(
                                values = listOf(
                                    "NONE", "TORCH_ON", "TORCH_OFF", "TORCH_TOGGLE", "BATTERY_STATUS",
                                    "LOCK_DEVICE", "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MUTE",
                                    "VOLUME_UNMUTE", "VOLUME_SET", "MEDIA_PLAY_PAUSE", "MEDIA_NEXT",
                                    "MEDIA_PREVIOUS", "SCREENSHOT", "BACK", "HOME", "RECENTS",
                                    "TIMER", "ALARM", "TIME_NOW", "DATE_NOW", "WIFI_SETTINGS",
                                    "BLUETOOTH_SETTINGS", "APP_SETTINGS",
                                ),
                                description = "Structured native Android device control command when actionType is DEVICE_CONTROL.",
                            ),
                            "deviceParam" to Schema.string(
                                description = "Optional parameter for deviceCommand (e.g. volume percent '60', timer seconds '300', or alarm '07:30').",
                            ),
                            "androidGoal" to Schema.string(
                                description = "Visual cursor goal when ANDROID_CONTROL opens or operates an app (describe opening app, verifying target, drafting without sending, and sending only if permitted).",
                            ),
                            "pcAction" to Schema.string(
                                description = "Optional PC hub action: open_app, open_url, close_app, media_control, system_status, lock_pc, screenshot, scroll_mouse, click_mouse, move_mouse, hotkey, type_text, or ask_vyom.",
                            ),
                            "pcParamsJson" to Schema.string(
                                description = "Optional JSON object string for pcAction params, e.g. {\"name\":\"chrome\"}.",
                            ),
                            "searchQuery" to Schema.string(
                                description = "Optional refined query or full prompt for BROWSING.",
                            ),
                            "memoryAction" to Schema.enumeration(
                                values = listOf("RECALL", "SAVE", "NONE"),
                                description = "RECALL to look up saved memories, SAVE to store a new fact/note, NONE otherwise.",
                            ),
                            "memoryContent" to Schema.string(
                                description = "Extracted fact to SAVE or topic to RECALL.",
                            ),
                            "connectorId" to Schema.enumeration(
                                values = listOf(
                                    "GMAIL", "CALENDAR", "DRIVE", "DOCS", "SHEETS", "SLIDES", "FORMS", "CHAT", "CONTACTS",
                                    "SPOTIFY", "WHATSAPP", "TODOIST", "GITHUB", "NOTION", "SLACK", "MCP", "NONE",
                                ),
                                description = "Google Workspace, manual App, or custom MCP connector when user explicitly wants API connector data rather than phone UI control.",
                            ),
                            "connectorOperation" to Schema.enumeration(
                                values = listOf("READ", "SEARCH", "WRITE", "SEND", "NONE"),
                                description = "Operation for the chosen connector.",
                            ),
                            "connectorQuery" to Schema.string(
                                description = "Clean search query, title hint, or email/event payload for the connector.",
                            ),
                        ),
                        optionalProperties = listOf(
                            "actionType",
                            "appName",
                            "target",
                            "text",
                            "permissionNeeded",
                            "deviceCommand",
                            "deviceParam",
                            "androidGoal",
                            "pcAction",
                            "pcParamsJson",
                            "searchQuery",
                            "memoryAction",
                            "memoryContent",
                            "connectorId",
                            "connectorOperation",
                            "connectorQuery",
                        ),
                    ),
                    description = "1 to 5 ordered route decisions. Compound or multi-step requests should emit multiple decisions.",
                ),
            ),
            optionalProperties = listOf(
                "understanding",
                "thinkingDepth",
                "needsSearchGrounding",
                "requiresSendConfirmation",
                "confirmationPrompt",
                "verifyGoal",
                "spokenAcknowledgment",
                "clarifyingQuestion",
            ),
        )
    }

    private fun createRouterModel(modelName: String, minimalThinking: Boolean): GenerativeModel {
        val sysText = if (minimalThinking) {
            "Plan the user input (in any language) into JSON with understanding, thinkingDepth (QUICK|DEEP), " +
                "needsSearchGrounding, requiresSendConfirmation, verifyGoal, optional clarifyingQuestion, and 1-5 decisions " +
                "across BROWSING, ANDROID_CONTROL, PC_CONTROL, MEMORY_RECALL with actionType, appName, target, text, permissionNeeded, deviceCommand, deviceParam, and androidGoal. " +
                "For opening an app and sending/messaging/posting, set route=ANDROID_CONTROL, actionType=DRAFT_AND_SEND, appName, target, text, permissionNeeded=true."
        } else {
            "You are VYOM's Universal Thinking Brain. You understand ANY language (English, Hinglish, Hindi, Spanish, Arabic, etc.), " +
                "casual slang, typos, follow-ups (using recent chat history), and multi-step goals before acting.\n" +
                "VYOM HAS live OS-level Android Accessibility, Overlay, and Cursor automation enabled across apps—NEVER claim VYOM lacks OS control.\n" +
                "For EVERY request, complete this structured planning loop:\n" +
                "1. UNDERSTAND: Write 'understanding' summarizing the user's real intent (never confuse keywords like 'calculator' in 'write code for calculator' with launching an app).\n" +
                "2. DEPTH: Set 'thinkingDepth' to 'DEEP' for coding, building apps, debugging, architecture, math, strategy, comparisons, detailed writing, or complex multi-step reasoning; otherwise 'QUICK'. " +
                "Set 'needsSearchGrounding' true ONLY when live/current web info is needed.\n" +
                "3. SAFETY & PERMISSION: Set 'requiresSendConfirmation' AND decision 'permissionNeeded' true for ANY outbound message, email, post, payment, purchase, deletion, or when the user asks to take/ask permission in ANY language. " +
                "When the user wants to open/use an Android app to send/post/submit something, STILL emit the ANDROID_CONTROL decision with actionType='DRAFT_AND_SEND', appName, target, text, permissionNeeded=true, and androidGoal — Android will open the app, verify the target, prepare the draft WITHOUT sending, and ask permission cleanly on screen before sending!\n" +
                "4. CLARIFY: If critical info is missing or truly ambiguous (e.g. missing recipient when sending, or vague 'send it'), ask one short 'clarifyingQuestion' matching the user's language and tone.\n" +
                "5. PLAN: Emit 1-5 ordered 'decisions' across the 4 routes and ALWAYS fill actionType (+ appName/target/text/permissionNeeded or deviceCommand/deviceParam):\n" +
                "   - ANDROID_CONTROL: phone hardware controls (actionType='DEVICE_CONTROL', deviceCommand, deviceParam) OR app opening (actionType='OPEN_APP', appName) OR app screen automation (actionType='DRAFT_AND_SEND' or 'UI_AUTOMATION', appName, target, text, permissionNeeded, androidGoal). Do NOT hardcode or restrict to specific apps—work for ANY app.\n" +
                "   - BROWSING: chat, Q&A, coding, writing, web search, explanations (actionType='CONVERSATION'), OR connected workspace/MCP APIs when appropriate (actionType='CONNECTOR', connectorId, connectorOperation, connectorQuery).\n" +
                "   - PC_CONTROL: commands targeting the user's PC/laptop (actionType='PC_ACTION', pcAction, pcParamsJson).\n" +
                "   - MEMORY_RECALL: saving facts ('SAVE') or recalling memories ('RECALL') (actionType='MEMORY').\n" +
                "6. VERIFY: Write 'verifyGoal' describing the concrete observable outcome that must be verified before claiming completion.\n" +
                "Return strictly valid JSON matching the schema."
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = routingSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = if (minimalThinking) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
                }
            },
            systemInstruction = content { text(sysText) },
        )
    }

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
     * Checks whether Firebase default app is initialized so unit tests / uninitialized environments
     * can fall back synchronously without blocking on background threads.
     */
    fun isFirebaseReady(): Boolean {
        return try {
            FirebaseApp.getInstance() != null
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Sends the input + conversation context through Gemini thinking models to produce an [ApiRoutingResult].
     * Falls back cleanly to [fallbackClassify] if offline, uninitialized, or App Check/network fails.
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

        if (customKeyOnlyProvider()) {
            Log.w(TAG, "CUSTOM_KEY_ONLY mode active: skipping built-in Firebase AI Logic router.")
            return fallbackClassify(clean, pcOnline)
        }

        if (!isFirebaseReady()) {
            return fallbackClassify(clean, pcOnline)
        }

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
            appendLine("Think carefully about intent, Google connector tool needs, depth (QUICK/DEEP), safety confirmation, clarification, steps, and verifyGoal. Return JSON.")
        }

        val slotPlan = textSlotPlanProvider()
        val candidateModels = if (slotPlan != null) {
            listOf(slotPlan.primaryModelId) + slotPlan.sameSlotFallbackIds
        } else {
            listOf("gemini-2.5-flash")
        }

        for ((index, modelId) in candidateModels.withIndex()) {
            val isFallback = index > 0
            val timeoutMs = if (isFallback) FALLBACK_TIMEOUT_MS else PRIMARY_TIMEOUT_MS
            val output = try {
                invokeModel(createRouterModel(modelId, minimalThinking = isFallback), prompt, timeoutMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Thinking brain model '$modelId' failed (${e.message})")
                null
            }
            if (!output.isNullOrBlank()) {
                parseRoutingJson(output)?.let { parsed ->
                    return parsed.copy(usedApi = true, modelUsed = modelId)
                }
            }
        }

        return fallbackClassify(clean, pcOnline)
    }

    private suspend fun invokeModel(
        model: GenerativeModel,
        prompt: String,
        timeoutMs: Long,
    ): String = withTimeout(timeoutMs) {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            chunk.text?.let { sb.append(it) }
        }
        sb.toString().trim()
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

        // 4) Android native control or live-cursor automation (including "open YouTube and search ..." and "open Gemini and ask ...")
        if (ANDROID_DEVICE_REGEX.containsMatchIn(clean) && !isPureWebWeatherOrInfoQuery(clean)) {
            val needsCursor = isSingleAppAndAction(clean) ||
                AgenticTaskPlanner.parseFastCompoundPlan(clean)?.subtasks?.any { it.lane == TaskLane.SCREEN_AGENT } == true
            return ApiRouteDecision(
                route = ApiRouteDecisionType.ANDROID_CONTROL,
                intent = clean,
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
        if (Regex(
                """(?i)^(?:open|launch|go\s+to|start)\s+[a-z0-9 .+\-]{2,28}\s+and\s+(?:then\s+)?(?:search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate)\s+.+$""",
            ).matches(clean) ||
            Regex(
                """(?i)^(?:search(?:\s+for)?|find|look\s+up|ask(?:\s+about)?)\s+.+\s+(?:on|in)\s+(?:youtube|chrome|google|spotify|amazon|maps|instagram|reddit|play\s*store|whatsapp|flipkart|netflix|telegram|gmail|gemini|chatgpt|claude|perplexity|copilot)\s*$""",
            ).matches(clean)
        ) {
            return true
        }
        val parts = AgenticTaskPlanner.splitCompoundClauses(clean)
        if (parts.size == 2 && isAppLaunchClause(parts[0])) {
            val firstTarget = VyomCommandRegistry.parseCommandTarget(parts[0])
            val followUp = parts[1].trim()
            val followUpTarget = VyomCommandRegistry.parseCommandTarget(followUp)
            val isPcRelated = firstTarget == VyomCommandTarget.PC ||
                firstTarget == VyomCommandTarget.BOTH ||
                followUpTarget == VyomCommandTarget.PC ||
                followUpTarget == VyomCommandTarget.BOTH
            val isSeparateOpen = isAppLaunchClause(followUp)
            val isPureBrowsingFollowUp = isPureWebWeatherOrInfoQuery(followUp)
            if (!isPcRelated && !isSeparateOpen && !isPureBrowsingFollowUp && followUp.length >= 2) {
                return true
            }
        }
        return false
    }

    private fun isAppLaunchClause(text: String): Boolean =
        Regex("""(?i)^(?:open|launch|start)\s+.+$""").matches(text.trim())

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
