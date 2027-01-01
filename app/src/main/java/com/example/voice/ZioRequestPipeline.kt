package com.example.voice

import android.content.Context
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.system.ConsoleBranch
import com.example.system.WebhookConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * A user-defined "Whenever I say [trigger], [actionOrReply]" standing rule.
 */
data class StandingRule(
    val id: String = UUID.randomUUID().toString(),
    val trigger: String,
    val actionOrReply: String,
    val isDeviceAction: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val webhookConfig: WebhookConfig? = null,
)

enum class PipelineStage(val label: String) {
    INPUT("Input"),
    MEMORY("Memory"),
    CHAT_HISTORY("Chat History"),
    API("API"),
    OUTPUT("Output"),
}

sealed interface PipelineIntent {
    data class ExplicitMemorySave(val fact: String) : PipelineIntent
    data class ExplicitRuleSave(val trigger: String, val actionOrReply: String) : PipelineIntent
    data class MatchedStandingRule(
        val rule: StandingRule,
        val deviceCommand: LocalDeviceCommand? = null,
    ) : PipelineIntent
    data class FastLocalCommand(val command: LocalDeviceCommand) : PipelineIntent
    data object StandardQuery : PipelineIntent
}

data class PipelinePreparedRequest(
    val userInput: String,
    val intent: PipelineIntent,
    val customMasterPromptApplied: Boolean,
    val recalledMemoryFacts: List<String>,
    val activeRulesSummary: List<String>,
    val matchedRule: StandingRule?,
    val chatHistoryTurnCount: Int,
    val rollingSummaryActive: Boolean,
    val assembledMemoryContext: String,
    val assembledRulesContext: String,
    val assembledSystemInstruction: String,
    val trace: PipelineTrace,
)

data class PipelineTrace(
    val timestampMillis: Long = System.currentTimeMillis(),
    val stagesExecuted: List<PipelineStage>,
    val userInputPreview: String,
    val intentLabel: String,
    val customPromptApplied: Boolean,
    val customPromptPreview: String,
    val recalledMemories: List<String>,
    val matchedRuleLabel: String,
    val activeRulesCount: Int,
    val chatHistoryTurnsSent: Int,
    val rollingSummaryUsed: Boolean,
    val engineLabel: String,
    val outputSummary: String = "",
)

object CustomMasterPromptHelper {
    const val MAX_CHARS = 1500

    val STARTER_CHIPS: List<String> = listOf(
        "Keep answers short and direct.",
        "Reply in Hinglish using Latin script.",
        "Always address me as Sir.",
        "Explain technical topics step by step.",
    )

    fun sanitize(raw: String): String = raw.trim().take(MAX_CHARS)

    fun appendChip(current: String, chip: String): String {
        val cleanCurrent = current.trim()
        if (cleanCurrent.contains(chip, ignoreCase = true)) return cleanCurrent
        val combined = if (cleanCurrent.isEmpty()) chip else "$cleanCurrent\n$chip"
        return combined.take(MAX_CHARS)
    }
}

object StandingRuleCodec {
    fun encode(rules: List<StandingRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("trigger", r.trigger)
                    put("actionOrReply", r.actionOrReply)
                    put("isDeviceAction", r.isDeviceAction)
                    put("enabled", r.enabled)
                    put("createdAtMillis", r.createdAtMillis)
                    r.webhookConfig?.let { put("webhookConfig", it.toJsonObject()) }
                },
            )
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<StandingRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val trigger = obj.optString("trigger", "").trim()
                    val action = obj.optString("actionOrReply", "").trim()
                    if (trigger.isEmpty() || action.isEmpty()) continue
                    add(
                        StandingRule(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            trigger = trigger,
                            actionOrReply = action,
                            isDeviceAction = obj.optBoolean("isDeviceAction", false),
                            enabled = obj.optBoolean("enabled", true),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                            webhookConfig = WebhookConfig.fromJsonObject(obj.optJSONObject("webhookConfig")),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

class StandingRuleStore(
    context: Context,
    accountScope: String = com.example.firebase.AccountStorageScope.OFFLINE_SCOPE,
) {
    private val scopedFileName = com.example.firebase.AccountStorageScope.scopedFileName(FILE_NAME, accountScope)
    private val file = File(context.applicationContext.filesDir, scopedFileName)

    fun load(): List<StandingRule> {
        return try {
            if (!file.exists()) return emptyList()
            StandingRuleCodec.decode(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(rules: List<StandingRule>) {
        try {
            val encoded = StandingRuleCodec.encode(rules)
            val tmp = File(file.parentFile, "$scopedFileName.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Gracefully ignore IO errors.
        }
    }

    fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Already cleared.
        }
    }

    companion object {
        private const val FILE_NAME = "zio_standing_rules.json"
    }
}

/**
 * Strict, unified 5-stage orchestrator for every VYOM turn:
 *   Stage 1 — INPUT        : Normalize input, check explicit memory/rule saves & standing rules
 *   Stage 2 — MEMORY       : Gather Custom Master Prompt, Saved Memories & Active Rules
 *   Stage 3 — CHAT HISTORY : Pull persisted alternating turns + rolling summary
 *   Stage 4 — API          : Assemble ordered systemInstruction & contents payload
 *   Stage 5 — OUTPUT       : Record outcome / trace (command execution, streaming & persistence)
 */
object ZioRequestPipeline {

    private val RULE_SAVE_PATTERNS = listOf(
        // Multiline or single-line: "If input command: \"X\" Do: open \"Y\"" / "If input: X Do: Y" / "If I say X then Y"
        Regex(
            """(?is)^(?:remember\s+(?:this|that)?\s*[:\-–—]?\s*)?(?:if|when)\s+(?:the\s+)?(?:user\s+)?(?:input(?:\s+command)?|command|i\s+say|input\s+is)\s*(?:is|equals|=|:|\-|–|—)?\s*["“']?(.+?)["”']?\s*(?:\r?\n+|,|;|->|=>|\bthen\b)\s*(?:do|then\s+do|reply(?:\s+with)?|say|respond(?:\s+with)?|answer(?:\s+with)?|action|run|execute)?\s*[:\-–—]?\s*(.+?)[.!?]*$""",
        ),
        // Inline without comma/newline before "do:": "If input command \"X\" do: open \"Y\""
        Regex(
            """(?is)^(?:remember\s+(?:this|that)?\s*[:\-–—]?\s*)?(?:if|when)\s+(?:the\s+)?(?:user\s+)?(?:input(?:\s+command)?|command|i\s+say)\s*(?:is|equals|=|:|\-|–|—)?\s*["“']?(.+?)["”']?\s+(?:do|action|then\s+do|execute)\s*[:\-–—]\s*(.+?)[.!?]*$""",
        ),
        // "Whenever I say X, do/reply Y" or "When I say X -> Y"
        Regex(
            """(?is)^(?:remember\s+(?:that\s+)?)?(?:whenever|when)\s+i\s+say\s+["“']?(.+?)["”']?\s*(?:,|then|->|=>|:)\s*(?:do\s*:?|reply(?:\s+with)?|say|respond(?:\s+with)?|answer(?:\s+with)?)?\s*(.+?)[.!?]*$""",
        ),
    )

    private val EXPLICIT_MEMORY_PATTERNS = listOf(
        Regex("""^remember\s+this\s*[:\-–—]?\s+(.+?)[.!?]*$""", RegexOption.IGNORE_CASE),
        Regex("""^remember\s+that\s+(.+?)[.!?]*$""", RegexOption.IGNORE_CASE),
        Regex("""^save\s+(?:this\s+)?to\s+memory\s*[:\-–—]?\s+(.+?)[.!?]*$""", RegexOption.IGNORE_CASE),
    )

    private val ACTION_LEAD_PREFIX_REGEX = Regex(
        """^(?:do\s*[:\-–—]\s*|action\s*:\s*|execute\s*:\s*|run\s*:\s*|then\s+|do\s+(?=(?:open|launch|start|close|turn|toggle|set|play|search|call|dial|send|message|whatsapp|lock|mute|unmute|volume|scroll|tap|click|check|take|enable|disable|navigate|open\s+)\b))""",
        RegexOption.IGNORE_CASE,
    )

    private val ACTIONABLE_COMMAND_VERB_REGEX = Regex(
        """^(?:open|launch|start|close|turn\s+(?:on|off)|toggle|set|play|search|find|call|dial|send|message|whatsapp|lock|mute|unmute|volume|scroll|tap|click|check|take|enable|disable|navigate|ask|write|type|watch|like|subscribe)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun normalizeTrigger(raw: String): String =
        raw.lowercase(Locale.US)
            .replace("'", "")
            .replace("\u2019", "")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    fun sanitizeRuleActionText(rawAction: String): String {
        var clean = rawAction.trim().trimEnd('.')
        // Only strip an outer wrapping quote pair (e.g., "\"open YouTube\"" -> "open YouTube"),
        // without corrupting embedded quotes such as `open "Google Keep"`.
        val quotePairs = listOf('"' to '"', '“' to '”', '\'' to '\'')
        for ((openQ, closeQ) in quotePairs) {
            if (clean.length >= 2 && clean.first() == openQ && clean.last() == closeQ &&
                clean.count { it == openQ || it == closeQ } == 2
            ) {
                clean = clean.substring(1, clean.length - 1).trim()
            }
        }
        repeat(2) {
            clean = clean.replace(ACTION_LEAD_PREFIX_REGEX, "").trim()
        }
        // Unquote embedded app/target quotes: open "YouTube" -> open YouTube
        clean = clean.replace(Regex("""["“']([^"”']+)["”']""")) { m -> m.groupValues[1].trim() }
        if (clean.count { it == '"' || it == '“' || it == '”' } % 2 == 1) {
            clean = clean.replace("\"", "").replace("“", "").replace("”", "")
        }
        return clean.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Extracts a (trigger, actionOrReply) pair from any explicit or memory-stored conditional rule,
     * including multiline "If input command: \"X\"\nDo: open \"Y\"" notes.
     */
    fun extractRulePair(rawText: String): Pair<String, String>? {
        val rawPreservingLines = rawText.trim()
        if (rawPreservingLines.length < 6) return null
        val normalizedSpace = rawPreservingLines.replace(Regex("""[ \t]+"""), " ")
        val candidates = listOf(normalizedSpace, rawPreservingLines.replace(Regex("""\s+"""), " ")).distinct()
        for (candidate in candidates) {
            for (pattern in RULE_SAVE_PATTERNS) {
                val match = pattern.find(candidate) ?: continue
                val trigger = match.groupValues[1].trim().trim('"', '“', '”', '\'').trimEnd('.', ',', ';', ':')
                val action = sanitizeRuleActionText(match.groupValues[2])
                if (trigger.length >= 2 && action.length >= 2) {
                    return trigger to action
                }
            }
        }
        return null
    }

    fun isActionableRuleAction(
        actionOrReply: String,
        whatsappMacroEnabled: Boolean = true,
        youtubeMacroEnabled: Boolean = true,
        genericSearchMacroEnabled: Boolean = true,
    ): Boolean {
        val clean = sanitizeRuleActionText(actionOrReply)
        if (clean.isEmpty()) return false
        if (VoiceDeviceCommandHandler.parse(
                rawUtterance = clean,
                whatsappMacroEnabled = whatsappMacroEnabled,
                youtubeMacroEnabled = youtubeMacroEnabled,
                genericSearchMacroEnabled = genericSearchMacroEnabled,
            ) != null
        ) {
            return true
        }
        if (com.example.vyomcore.VyomActionRescueClassifier.isAndroidAppOrDeviceAction(clean)) return true
        if (com.example.agent.AgentSafetyGuard.extractFastLaunchAppFromGoal(clean) != null) return true
        if (com.example.agent.AgenticTaskPlanner.shouldRouteToMultitaskPlanner(clean)) return true
        return ACTIONABLE_COMMAND_VERB_REGEX.containsMatchIn(clean)
    }

    fun buildStandingRule(trigger: String, actionOrReply: String): StandingRule {
        val cleanTrigger = trigger.trim().trim('"', '“', '”', '\'').trimEnd('.', ',', ';', ':')
        val cleanAction = sanitizeRuleActionText(actionOrReply)
        return StandingRule(
            trigger = cleanTrigger,
            actionOrReply = cleanAction,
            isDeviceAction = isActionableRuleAction(cleanAction),
            enabled = true,
            createdAtMillis = System.currentTimeMillis(),
        )
    }

    /**
     * Merges explicit [standingRules] with conditional rules written inside [savedNotes] and [episodicFacts].
     * Explicit standingRules keep precedence (including enabled/disabled state and webhooks).
     */
    fun mergeEffectiveRules(
        standingRules: List<StandingRule>,
        savedNotes: List<String> = emptyList(),
        episodicFacts: List<String> = emptyList(),
    ): List<StandingRule> {
        val seenTriggers = standingRules.map { normalizeTrigger(it.trigger) }.toMutableSet()
        val derived = mutableListOf<StandingRule>()
        (savedNotes + episodicFacts).forEachIndexed { idx, entry ->
            val (trig, act) = extractRulePair(entry) ?: return@forEachIndexed
            val normTrig = normalizeTrigger(trig)
            if (normTrig.isNotEmpty() && seenTriggers.add(normTrig)) {
                derived += buildStandingRule(trig, act).copy(
                    id = "mem_rule_${idx}_${normTrig.hashCode()}",
                )
            }
        }
        return if (derived.isEmpty()) standingRules else standingRules + derived
    }

    /**
     * Stage 1 — Input parsing & intent classification.
     * Order:
     *   1. Explicit conditional rule saving ("Whenever I say X, Y" / "If input command: X Do: Y")
     *   2. Explicit memory saving ("Remember this: X", "Remember that X", "Save to memory X")
     *   3. Exact/fuzzy match against enabled standing rules (plus rule-shaped notes/memories)
     *   4. StandardQuery
     */
    fun parseInputIntent(
        rawText: String,
        activeRules: List<StandingRule>,
        whatsappMacroEnabled: Boolean = true,
        youtubeMacroEnabled: Boolean = true,
        genericSearchMacroEnabled: Boolean = true,
        savedNotes: List<String> = emptyList(),
        episodicFacts: List<String> = emptyList(),
    ): PipelineIntent {
        val rawPreservingLines = rawText.trim()
        val clean = rawPreservingLines.replace(Regex("""\s+"""), " ")
        if (clean.isEmpty()) return PipelineIntent.StandardQuery

        // Do not treat an active standalone user phrase as a rule save unless it explicitly declares a conditional rule.
        extractRulePair(rawPreservingLines)?.let { (trigger, action) ->
            return PipelineIntent.ExplicitRuleSave(trigger = trigger, actionOrReply = action)
        }

        for (pattern in EXPLICIT_MEMORY_PATTERNS) {
            val match = pattern.find(clean) ?: continue
            val fact = match.groupValues[1].trim()
            if (fact.length >= 3) {
                return PipelineIntent.ExplicitMemorySave(fact = fact)
            }
        }

        val effectiveRules = if (savedNotes.isEmpty() && episodicFacts.isEmpty()) {
            activeRules
        } else {
            mergeEffectiveRules(activeRules, savedNotes, episodicFacts)
        }
        val matchedRule = matchStandingRule(clean, effectiveRules)
        if (matchedRule != null) {
            val sanitizedAction = sanitizeRuleActionText(matchedRule.actionOrReply)
            val effectiveRule = if (sanitizedAction != matchedRule.actionOrReply) {
                matchedRule.copy(actionOrReply = sanitizedAction)
            } else {
                matchedRule
            }
            val cmd = VoiceDeviceCommandHandler.parse(
                rawUtterance = effectiveRule.actionOrReply,
                whatsappMacroEnabled = whatsappMacroEnabled,
                youtubeMacroEnabled = youtubeMacroEnabled,
                genericSearchMacroEnabled = genericSearchMacroEnabled,
            )
            return PipelineIntent.MatchedStandingRule(rule = effectiveRule, deviceCommand = cmd)
        }

        // Never hijack PC-targeted commands (e.g. "Open YouTube on PC") as mobile local actions.
        if (com.example.hub.VyomHubViewModel.isPcTargetQuery(clean)) {
            return PipelineIntent.StandardQuery
        }

        // Zero-latency local interception for navigation, screen control, YouTube & media commands.
        val fastLocal = VoiceDeviceCommandHandler.parse(
            rawUtterance = clean,
            whatsappMacroEnabled = whatsappMacroEnabled,
            youtubeMacroEnabled = youtubeMacroEnabled,
            genericSearchMacroEnabled = genericSearchMacroEnabled,
        )
        if (fastLocal != null) {
            return PipelineIntent.FastLocalCommand(fastLocal)
        }

        return PipelineIntent.StandardQuery
    }

    private val WILDCARD_PLACEHOLDER_REGEX = Regex("""\(\s*\.{2,}\s*\)|<\s*[^>]+\s*>|\[\s*[^\]]+\s*\]|\*+""")

    fun matchStandingRule(
        rawInput: String,
        rules: List<StandingRule>,
    ): StandingRule? {
        val normInput = normalizeTrigger(rawInput)
        if (normInput.isEmpty()) return null
        val enabledRules = rules.filter { it.enabled && it.trigger.isNotBlank() }
        if (enabledRules.isEmpty()) return null

        // Exact normalized trigger match first.
        enabledRules.firstOrNull { normalizeTrigger(it.trigger) == normInput }?.let { return it }

        // Wildcard trigger match (e.g., "set my (...)" or "set my *" matching "set my alarm" / "set my study app").
        enabledRules.firstOrNull { rule ->
            if (!WILDCARD_PLACEHOLDER_REGEX.containsMatchIn(rule.trigger)) return@firstOrNull false
            val rawParts = WILDCARD_PLACEHOLDER_REGEX.split(rule.trigger)
                .map { normalizeTrigger(it) }
                .filter { it.isNotEmpty() }
            if (rawParts.isEmpty()) return@firstOrNull false
            val regexPattern = buildString {
                append("^")
                rawParts.forEachIndexed { idx, part ->
                    if (idx > 0) append("""\s+.+?\s*""")
                    append(Regex.escape(part))
                }
                if (WILDCARD_PLACEHOLDER_REGEX.findAll(rule.trigger).lastOrNull()?.range?.last == rule.trigger.length - 1 ||
                    rule.trigger.trimEnd().endsWith(")") ||
                    rule.trigger.trimEnd().endsWith("*")
                ) {
                    append("""(?:\s+.+)?""")
                }
                append("$")
            }
            Regex(regexPattern).matches(normInput)
        }?.let { return it }

        // Fuzzy token containment / high Jaccard similarity fallback.
        val inputTokens = normInput.split(' ').filter { it.length >= 2 }.toSet()
        return enabledRules
            .mapNotNull { rule ->
                val normTrig = normalizeTrigger(rule.trigger)
                if (normTrig.isEmpty()) return@mapNotNull null
                val score = when {
                    normInput.startsWith("$normTrig ") || normInput.endsWith(" $normTrig") || " $normTrig " in " $normInput " -> 0.90f
                    else -> {
                        val trigTokens = normTrig.split(' ').filter { it.length >= 2 }.toSet()
                        if (trigTokens.isEmpty() || inputTokens.isEmpty()) 0f
                        else {
                            val inter = trigTokens.intersect(inputTokens).size.toFloat()
                            val union = trigTokens.union(inputTokens).size.toFloat()
                            inter / union
                        }
                    }
                }
                if (score >= 0.72f) rule to score else null
            }
            .maxByOrNull { it.second }
            ?.first
    }

    /**
     * Builds the ordered rules section injected into Stage 4 systemInstruction.
     */
    fun buildActiveRulesBlock(
        rules: List<StandingRule>,
        matchedRule: StandingRule? = null,
        maxChars: Int = 700,
    ): String {
        val enabled = rules.filter { it.enabled }
        if (enabled.isEmpty() && matchedRule == null) return ""
        val sb = StringBuilder()
        if (matchedRule != null) {
            sb.append("MATCHED STANDING RULE (follow strictly for this reply): ")
            sb.append("When the user says \"${matchedRule.trigger}\", respond/act: ${matchedRule.actionOrReply}. ")
        }
        val others = enabled.filter { it.id != matchedRule?.id }.take(8)
        if (others.isNotEmpty()) {
            sb.append("Active Standing Rules: ")
            others.forEachIndexed { idx, r ->
                val piece = "${if (idx > 0) "; " else ""}When user says \"${r.trigger}\" -> ${r.actionOrReply}"
                if (sb.length + piece.length < maxChars) {
                    sb.append(piece)
                }
            }
            sb.append(".")
        }
        return sb.toString().trim().take(maxChars)
    }

    /**
     * Strictly orders the Stage 4 systemInstruction:
     *   [Respect/Persona + Custom Master Prompt + Saved Memories + Active Rules]
     */
    fun assembleSystemInstruction(
        respectAndPersonaBlock: String,
        customMasterPrompt: String,
        applyCustomPrompt: Boolean,
        savedMemoriesBlock: String,
        activeRulesBlock: String,
    ): String = buildString {
        if (respectAndPersonaBlock.isNotBlank()) {
            append(respectAndPersonaBlock.trim())
        }
        if (applyCustomPrompt && customMasterPrompt.isNotBlank()) {
            if (isNotEmpty()) append(" ")
            append("[Custom Master Prompt: ${customMasterPrompt.trim()}]")
        }
        if (savedMemoriesBlock.isNotBlank()) {
            if (isNotEmpty()) append(" ")
            append(savedMemoriesBlock.trim())
        }
        if (activeRulesBlock.isNotBlank()) {
            if (isNotEmpty()) append(" ")
            append(activeRulesBlock.trim())
        }
    }

    /**
     * Executes Stages 1 -> 2 -> 3 -> 4 and records the trace (caller completes Stage 5 OUTPUT).
     */
    fun prepareRequest(
        userInput: String,
        respectAndPersonaBlock: String,
        customMasterPrompt: String,
        applyCustomPrompt: Boolean,
        usePreviousChatsAndMemory: Boolean,
        crossChatEnabled: Boolean,
        memories: List<EpisodicMemory>,
        standingRules: List<StandingRule>,
        chatTurns: List<ChatTurn>,
        rollingSummary: String,
        consoleBranches: List<ConsoleBranch>,
        activeBranchId: String?,
        engineLabel: String,
        intentOverride: PipelineIntent? = null,
        whatsappMacroEnabled: Boolean = true,
        youtubeMacroEnabled: Boolean = true,
        genericSearchMacroEnabled: Boolean = true,
    ): PipelinePreparedRequest {
        val stages = mutableListOf<PipelineStage>()

        // Stage 1 — Input
        stages += PipelineStage.INPUT
        val intent = intentOverride ?: parseInputIntent(
            rawText = userInput,
            activeRules = standingRules,
            whatsappMacroEnabled = whatsappMacroEnabled,
            youtubeMacroEnabled = youtubeMacroEnabled,
            genericSearchMacroEnabled = genericSearchMacroEnabled,
        )
        val matchedRule = (intent as? PipelineIntent.MatchedStandingRule)?.rule

        // Stage 2 — Memory (Custom Master Prompt + Saved Memories + Active Rules)
        stages += PipelineStage.MEMORY
        val cleanPrompt = if (applyCustomPrompt) CustomMasterPromptHelper.sanitize(customMasterPrompt) else ""
        val assembledMemory = ZioMemoryContextAssembler.assemble(
            usePreviousChatsAndMemory = usePreviousChatsAndMemory,
            crossChatEnabled = crossChatEnabled,
            memories = memories,
            query = userInput,
            rollingSummary = rollingSummary,
            consoleBranches = consoleBranches,
            activeBranchId = activeBranchId,
        )
        val recalledFacts = if (usePreviousChatsAndMemory) {
            val pinned = memories.filter { it.pinned }
            val relevant = EpisodicMemoryEngine.retrieveRelevant(userInput, memories, limit = 5)
            (pinned + relevant).distinctBy { it.id }.take(6).map { it.fact }
        } else {
            emptyList()
        }
        val activeRulesBlock = buildActiveRulesBlock(standingRules, matchedRule)

        // Stage 3 — Chat History (strictly alternating recent turns + rolling summary)
        stages += PipelineStage.CHAT_HISTORY
        val normalizedHistory = if (usePreviousChatsAndMemory) {
            ChatHistoryNormalizer.normalizeAlternating(
                turns = chatTurns,
                maxTurns = ChatHistoryNormalizer.DEFAULT_MAX_TURNS,
                mustEndWithModel = true,
            )
        } else {
            emptyList()
        }
        val summaryUsed = usePreviousChatsAndMemory && rollingSummary.isNotBlank()

        // Stage 4 — API payload assembly
        stages += PipelineStage.API
        val assembledSystem = assembleSystemInstruction(
            respectAndPersonaBlock = respectAndPersonaBlock,
            customMasterPrompt = cleanPrompt,
            applyCustomPrompt = applyCustomPrompt,
            savedMemoriesBlock = assembledMemory.memoryBlock,
            activeRulesBlock = activeRulesBlock,
        )

        val intentLabel = when (intent) {
            is PipelineIntent.ExplicitMemorySave -> "SAVE MEMORY"
            is PipelineIntent.ExplicitRuleSave -> "SAVE RULE"
            is PipelineIntent.MatchedStandingRule -> if (intent.deviceCommand != null) "RULE ACTION" else "RULE REPLY"
            is PipelineIntent.FastLocalCommand -> "FAST LOCAL"
            PipelineIntent.StandardQuery -> "STANDARD QUERY"
        }

        val trace = PipelineTrace(
            stagesExecuted = stages + PipelineStage.OUTPUT,
            userInputPreview = userInput.take(100),
            intentLabel = intentLabel,
            customPromptApplied = cleanPrompt.isNotBlank(),
            customPromptPreview = cleanPrompt.take(140),
            recalledMemories = recalledFacts,
            matchedRuleLabel = matchedRule?.let { "${it.trigger} -> ${it.actionOrReply}" }.orEmpty(),
            activeRulesCount = standingRules.count { it.enabled },
            chatHistoryTurnsSent = normalizedHistory.size,
            rollingSummaryUsed = summaryUsed,
            engineLabel = engineLabel,
        )

        return PipelinePreparedRequest(
            userInput = userInput,
            intent = intent,
            customMasterPromptApplied = cleanPrompt.isNotBlank(),
            recalledMemoryFacts = recalledFacts,
            activeRulesSummary = standingRules.filter { it.enabled }.map { "${it.trigger} -> ${it.actionOrReply}" },
            matchedRule = matchedRule,
            chatHistoryTurnCount = normalizedHistory.size,
            rollingSummaryActive = summaryUsed,
            assembledMemoryContext = assembledMemory.memoryBlock,
            assembledRulesContext = activeRulesBlock,
            assembledSystemInstruction = assembledSystem,
            trace = trace,
        )
    }
}
