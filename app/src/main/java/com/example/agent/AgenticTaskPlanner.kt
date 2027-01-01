package com.example.agent

import android.util.Log
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomCommandTarget
import com.example.voice.GeminiDirectRestClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

data class ProjectPlannerExecutionConfig(
    val apiKey: String,
    val modelId: String,
)

/**
 * Hybrid intent analyzer and goal decomposer for VYOM.
 * 1) Fast deterministic splitter for compound statements.
 * 2) Optional Gemini structured-JSON planner using the active 5-Project `API-5` Agent slot.
 */
object AgenticTaskPlanner {

    private const val TAG = "AgenticTaskPlanner"
    private const val PRIMARY_TIMEOUT_MS = 7_000L

    @Volatile
    var plannerExecutionProvider: () -> ProjectPlannerExecutionConfig? = { null }

    private val COMPOUND_SPLIT_REGEX = Regex(
        """(?i)\s*(?:,\s*(?:then|phir|fir)\s+|\band\s+then\s+|\baur\s+(?:phir\s+|fir\s+)?|\bthen\s+|\bphir\s+|\bfir\s+|\buske\s+baad\s+|\bke\s+baad\s+|\band\s+also\s+|\balso\s+|\band\s+|;\s*)\s*""",
    )

    private val APP_AND_SEARCH_REGEX = Regex(
        """(?i)^(?:open|launch|go\s+to|start)\s+([a-z0-9 .+\-'"]{2,48}?)\s+(?:and\s+(?:then\s+)?|aur\s+|phir\s+|fir\s+)(search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate)\s+(.+)$""",
    )

    private val HINGLISH_APP_AND_TASK_REGEX = Regex(
        """(?i)^([a-z0-9 .+\-'"]{2,36}?)\s+(?:app\s+)?(?:khol\s+ke|khol\s+kar|kholo|khol|open\s+karke|open\s+kar\s+ke|open\s+karo|open\s+kar|launch\s+karo|launch\s+kar|chalu\s+karke|chalu\s+karo|chalu\s+kar)\s*(?:aur|phir|fir|,|and)?\s*(.+)$""",
    )

    private val APP_AND_GENERAL_TASK_REGEX = Regex(
        """(?i)^(?:open|launch|go\s+to|start)\s+([a-z0-9 .+\-'"]{2,48}?)\s+(?:and\s+(?:then\s+)?|aur\s+|phir\s+|fir\s+|,\s*then\s+|,\s*)(.+)$""",
    )

    private val DIRECT_IN_APP_SEARCH_REGEX = Regex(
        """(?i)^(?:search(?:\s+for)?|find|look\s+up|ask(?:\s+about)?)\s+(.+?)\s+(?:on|in)\s+(youtube|chrome|google|spotify|amazon|maps|instagram|reddit|play\s*store|whatsapp|flipkart|twitter|x|netflix|telegram|gmail|gemini|chatgpt|claude|perplexity|copilot)\s*$""",
    )

    private val MULTI_STEP_VERB_REGEX = Regex(
        """(?i)\b(search|dhund|find|look\s+up|ask|tell|prompt|generate|chat|compare|check|send|bhej|email|mail|message|msg|post|comment|like|subscribe|scroll|tap|click|type|likh|play|bajao|chalao|book|order|add\s+to\s+cart|download|open\s+.*?\s+(?:and|aur)|khol\s+(?:aur|ke))\b""",
    )

    private val REASONING_GOAL_REGEX = Regex(
        """(?i)\b(figure\s+out|help\s+me|plan|analyze|compare|multi.?step|go\s+ahead\s+and|do\s+all|after\s+that|first\s+.+\s+then)\b""",
    )

    private val SYSTEM_CLAUSE_REGEX = Regex(
        """(?i)\b(flashlight|torch|volume|mute|unmute|timer|alarm|brightness|wifi|bluetooth|battery|remember|note|lock\s+(?:my\s+)?(?:phone|device))\b""",
    )

    private val APP_LAUNCH_CLAUSE_REGEX = Regex(
        """(?i)^(?:open|launch|start)\s+(.+)$""",
    )

    private val HINGLISH_APP_LAUNCH_CLAUSE_REGEX = Regex(
        """(?i)^(.+?)\s+(?:app\s+)?(?:khol|kholo|open\s+kar|open\s+karo|launch\s+kar|chalu\s+kar)[.!?]*$""",
    )

    private val SEARCH_CLAUSE_REGEX = Regex(
        """(?i)^(search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate)\s+(.+)$""",
    )

    private fun plannerSystemInstruction(): String =
        "You are VYOM's autonomous task planner. Analyze the user's request deeply, " +
            "decompose compound commands into 1-5 JSON subtasks with acknowledgment, reasoning, and subtasks[] " +
            "(each having title, instruction, lane in SYSTEM|AI|PC_HUB|SCREEN_AGENT, optional targetApp, optional searchQuery). " +
            "For app+search goals use SCREEN_AGENT with targetApp and searchQuery. " +
            "If the user mentions PC/computer/laptop/desktop, assign that subtask to PC_HUB. " +
            "Return strictly valid JSON only."

    /**
     * Returns true when an utterance contains compound actions or multi-step goals
     * that should go through the multitasking orchestrator instead of a single rigid regex.
     */
    fun shouldRouteToMultitaskPlanner(rawUtterance: String): Boolean {
        val clean = rawUtterance.trim()
        if (clean.length < 6) return false
        if (APP_AND_SEARCH_REGEX.containsMatchIn(clean)) return true
        if (HINGLISH_APP_AND_TASK_REGEX.containsMatchIn(clean)) return true
        if (DIRECT_IN_APP_SEARCH_REGEX.containsMatchIn(clean)) return true
        if (REASONING_GOAL_REGEX.containsMatchIn(clean)) return true

        val parts = splitCompoundClauses(clean)
        if (parts.size >= 2) {
            return true
        }
        return false
    }

    /**
     * Deterministically splits compound statements with zero latency.
     * Example: "open YouTube and search lo-fi beats and mute my PC"
     * -> [SCREEN_AGENT("Open YouTube and search lo-fi beats"), PC_HUB("mute my PC")]
     */
    fun parseFastCompoundPlan(rawUtterance: String): AgenticTaskPlan? {
        val cleanRaw = rawUtterance.trim()
        if (cleanRaw.isEmpty()) return null
        val target = VyomCommandRegistry.parseCommandTarget(cleanRaw)
        val clean = if (target != VyomCommandTarget.PC) {
            VyomCommandRegistry.stripMobileTargetPhrasesFromSentence(cleanRaw)
        } else {
            cleanRaw
        }

        // Pattern 1: Single app + action ("open YouTube and search lo-fi beats", "open Gemini and ask code to develop calculator")
        if (APP_AND_SEARCH_REGEX.matches(clean) && splitCompoundClauses(clean).size == 2) {
            val m = APP_AND_SEARCH_REGEX.find(clean) ?: return null
            val rawApp = VyomCommandRegistry.cleanAppQuery(m.groupValues[1]).ifBlank { m.groupValues[1].trim() }
            val actionVerb = m.groupValues[2].trim().lowercase(Locale.US)
            val query = m.groupValues[3].trim()
            if (target == VyomCommandTarget.PC) {
                return AgenticTaskPlan(
                    acknowledgment = "Opening $rawApp and sending '$query' on your PC.",
                    reasoning = "PC-targeted app launch and action.",
                    subtasks = listOf(
                        PlannedSubtask(
                            title = "PC: $rawApp · $query",
                            instruction = clean,
                            lane = TaskLane.PC_HUB,
                            targetApp = rawApp,
                            searchQuery = query,
                        ),
                    ),
                )
            }
            val displayApp = rawApp.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            val isAskOrPrompt = isAskOrPromptVerb(actionVerb)
            val isSendMessage = actionVerb.startsWith("send") || actionVerb.startsWith("message")
            val instruction = when {
                isSendMessage ->
                    "Open $displayApp, locate the chat or message input box, type \"$query\", and pause before tapping Send so the user can verify."
                isAskOrPrompt ->
                    "Open $displayApp, locate the prompt or chat input box, type \"$query\", tap the send/submit button, and confirm the response begins appearing."
                else ->
                    "Open $displayApp, tap the search bar or search icon, type \"$query\", submit the search, and confirm the results are visible."
            }
            val verbLabel = if (isAskOrPrompt) "ask" else if (isSendMessage) "draft" else "search"
            return AgenticTaskPlan(
                acknowledgment = "On it — opening $displayApp to $verbLabel $query.",
                reasoning = "Decomposed into a visual cursor mission to launch $displayApp, locate the input, type '$query', and submit.",
                subtasks = listOf(
                    PlannedSubtask(
                        title = "$displayApp: $verbLabel $query",
                        instruction = instruction,
                        lane = TaskLane.SCREEN_AGENT,
                        targetApp = displayApp,
                        searchQuery = query,
                        needsDeepAgent = true,
                    ),
                ),
            )
        }

        // Pattern 1b: Hinglish single app + follow-up task ("youtube khol aur lofi search kar", "whatsapp khol ke rahul ko hi bhej")
        HINGLISH_APP_AND_TASK_REGEX.find(clean)?.let { m ->
            val rawApp = VyomCommandRegistry.cleanAppQuery(m.groupValues[1]).ifBlank { m.groupValues[1].trim() }
            val followUp = m.groupValues[2].trim().trimEnd('.', ';', ',')
            val followUpTarget = VyomCommandRegistry.parseCommandTarget(followUp)
            val isSeparateSystemToggle = SYSTEM_CLAUSE_REGEX.containsMatchIn(followUp) &&
                !rawApp.equals("settings", ignoreCase = true)
            val isSeparateAppOpen = APP_LAUNCH_CLAUSE_REGEX.matches(followUp) ||
                HINGLISH_APP_LAUNCH_CLAUSE_REGEX.matches(followUp)
            if (rawApp.length >= 2 &&
                followUp.length >= 2 &&
                followUpTarget != VyomCommandTarget.PC &&
                followUpTarget != VyomCommandTarget.BOTH &&
                target != VyomCommandTarget.PC &&
                !isSeparateSystemToggle &&
                !isSeparateAppOpen
            ) {
                val displayApp = rawApp.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                return AgenticTaskPlan(
                    acknowledgment = "On it — opening $displayApp to $followUp.",
                    reasoning = "Hinglish app launch and follow-up task kept in one continuous SCREEN_AGENT mission.",
                    subtasks = listOf(
                        PlannedSubtask(
                            title = "$displayApp: ${followUp.take(24)}",
                            instruction = "Open $displayApp, wait for it to load, then $followUp and verify the result on screen.",
                            lane = TaskLane.SCREEN_AGENT,
                            targetApp = displayApp,
                            needsDeepAgent = true,
                        ),
                    ),
                )
            }
        }

        // Pattern 1c: General single app + follow-up task ("open Instagram and scroll reels", "open WhatsApp and call Rahul")
        // Keeps launch + follow-up inside ONE continuous cursor mission instead of splitting into bare open + disconnected task.
        if (splitCompoundClauses(clean).size == 2) {
            APP_AND_GENERAL_TASK_REGEX.find(clean)?.let { m ->
                val rawApp = VyomCommandRegistry.cleanAppQuery(m.groupValues[1]).ifBlank { m.groupValues[1].trim() }
                val followUp = m.groupValues[2].trim().trimEnd('.', ';', ',')
                val followUpTarget = VyomCommandRegistry.parseCommandTarget(followUp)
                val isSeparateSystemToggle = SYSTEM_CLAUSE_REGEX.containsMatchIn(followUp) &&
                    !rawApp.equals("settings", ignoreCase = true)
                val isSeparateAppOpen = APP_LAUNCH_CLAUSE_REGEX.matches(followUp) ||
                    HINGLISH_APP_LAUNCH_CLAUSE_REGEX.matches(followUp)
                if (rawApp.length >= 2 &&
                    followUp.length >= 2 &&
                    followUpTarget != VyomCommandTarget.PC &&
                    followUpTarget != VyomCommandTarget.BOTH &&
                    target != VyomCommandTarget.PC &&
                    !isSeparateSystemToggle &&
                    !isSeparateAppOpen
                ) {
                    val displayApp = rawApp.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                    return AgenticTaskPlan(
                        acknowledgment = "On it — opening $displayApp to $followUp.",
                        reasoning = "Kept app launch and follow-up action in one continuous SCREEN_AGENT mission so the cursor never stops after opening $displayApp.",
                        subtasks = listOf(
                            PlannedSubtask(
                                title = "$displayApp: ${followUp.take(24)}",
                                instruction = "Open $displayApp, wait for it to load, then $followUp and verify the result on screen.",
                                lane = TaskLane.SCREEN_AGENT,
                                targetApp = displayApp,
                                needsDeepAgent = true,
                            ),
                        ),
                    )
                }
            }
        }

        // Pattern 2: "search lo-fi beats on YouTube"
        DIRECT_IN_APP_SEARCH_REGEX.find(clean)?.let { m ->
            val query = m.groupValues[1].trim()
            val rawApp = m.groupValues[2].trim()
            val displayApp = rawApp.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            return AgenticTaskPlan(
                acknowledgment = "Opening $displayApp to search $query.",
                reasoning = "In-app search routed to live cursor agent.",
                subtasks = listOf(
                    PlannedSubtask(
                        title = "$displayApp: search $query",
                        instruction = "Open $displayApp, find the search input, type \"$query\", submit the search, and verify the results screen.",
                        lane = TaskLane.SCREEN_AGENT,
                        targetApp = displayApp,
                        searchQuery = query,
                        needsDeepAgent = true,
                    ),
                ),
            )
        }

        // Pattern 3: General multi-clause compound command ("open X and search Y and mute PC")
        val rawClauses = splitCompoundClauses(clean)
        if (rawClauses.size < 2) return null

        val tasks = mutableListOf<PlannedSubtask>()
        var i = 0
        while (i < rawClauses.size) {
            val clause = rawClauses[i].trim()
            val next = rawClauses.getOrNull(i + 1)?.trim().orEmpty()

            // Merge "open <app>" + "search/play <query>" into one cohesive visual cursor mission
            val openMatch = APP_LAUNCH_CLAUSE_REGEX.find(clause)
                ?: HINGLISH_APP_LAUNCH_CLAUSE_REGEX.find(clause)
            val searchMatch = SEARCH_CLAUSE_REGEX.find(next)
            val clauseTarget = VyomCommandRegistry.parseCommandTarget(clause)
            val nextTarget = VyomCommandRegistry.parseCommandTarget(next)

            if (openMatch != null && searchMatch != null &&
                clauseTarget != VyomCommandTarget.PC && nextTarget != VyomCommandTarget.PC
            ) {
                val rawApp = VyomCommandRegistry.cleanAppQuery(openMatch.groupValues[1]).ifBlank { openMatch.groupValues[1].trim() }
                val actionVerb = searchMatch.groupValues[1].trim().lowercase(Locale.US)
                val query = searchMatch.groupValues[2].trim()
                val displayApp = rawApp.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                val isAskOrPrompt = isAskOrPromptVerb(actionVerb)
                val instruction = if (isAskOrPrompt) {
                    "Open $displayApp, locate the prompt or chat input box, type \"$query\", tap send/submit, and verify the response appears."
                } else {
                    "Open $displayApp, tap search, type \"$query\", submit, and verify results."
                }
                tasks += PlannedSubtask(
                    title = "$displayApp: ${if (isAskOrPrompt) "ask " else ""}$query",
                    instruction = instruction,
                    lane = TaskLane.SCREEN_AGENT,
                    targetApp = displayApp,
                    searchQuery = query,
                    needsDeepAgent = true,
                )
                i += 2
                continue
            }

            tasks += classifySingleClause(clause)
            i += 1
        }

        if (tasks.isEmpty()) return null
        val ack = when {
            tasks.size == 1 -> "Starting: ${tasks.first().title}."
            tasks.any { it.lane == TaskLane.SCREEN_AGENT } && tasks.size > 1 ->
                "Running ${tasks.size} tasks in parallel with live cursor."
            else -> "Running ${tasks.size} tasks now."
        }
        return AgenticTaskPlan(
            acknowledgment = ack,
            reasoning = "Split into ${tasks.size} coordinated subtasks across execution lanes.",
            subtasks = tasks,
        )
    }

    /**
     * Calls Gemini structured planner with automatic failover for complex, ambiguous,
     * or high-level goals. Falls back cleanly to deterministic parsing if AI is unreachable.
     */
    suspend fun planWithReasoning(
        rawUtterance: String,
        pcOnline: Boolean,
        activeTaskTitles: List<String>,
    ): AgenticTaskPlan {
        val fast = parseFastCompoundPlan(rawUtterance)
        // If deterministic parser already got a crisp multi-step or app+search plan, use it immediately for low latency.
        if (fast != null && !REASONING_GOAL_REGEX.containsMatchIn(rawUtterance)) {
            return fast
        }

        val prompt = buildString {
            appendLine("User request: \"$rawUtterance\"")
            appendLine("PC VYOM online: $pcOnline")
            if (activeTaskTitles.isNotEmpty()) {
                appendLine("Currently running tasks: ${activeTaskTitles.joinToString("; ")}")
            }
            appendLine("Analyze the goal, include any necessary intermediate steps, and output the structured JSON plan.")
        }

        val config = plannerExecutionProvider()
        val jsonText = if (config != null) {
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    GeminiDirectRestClient.generateAgentJsonFast(
                        apiKey = config.apiKey,
                        modelName = config.modelId,
                        systemInstruction = plannerSystemInstruction(),
                        prompt = prompt,
                        maxOutputTokens = 2048,
                        timeoutMs = PRIMARY_TIMEOUT_MS.toInt(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "5-Project Planner model '${config.modelId}' failed (${e.message})", e)
                null
            }
        } else {
            null
        }

        if (!jsonText.isNullOrBlank()) {
            parsePlannerJson(jsonText)?.let { parsed ->
                if (parsed.subtasks.isNotEmpty()) {
                    return parsed.copy(usedCloudPlanner = true)
                }
            }
        }

        return fast ?: AgenticTaskPlan(
            acknowledgment = "Analyzing and working on your request.",
            reasoning = "Routing as a single autonomous mission.",
            subtasks = listOf(classifySingleClause(rawUtterance)),
            usedCloudPlanner = false,
        )
    }

    fun parsePlannerJson(rawJson: String): AgenticTaskPlan? {
        return try {
            val obj = JSONObject(rawJson.trim())
            val ack = obj.optString("acknowledgment").trim().ifBlank { "Working on it." }
            val reasoning = obj.optString("reasoning").trim()
            val arr = obj.optJSONArray("subtasks") ?: return null
            val list = mutableListOf<PlannedSubtask>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val title = item.optString("title").trim().ifBlank { "Task ${i + 1}" }
                val instruction = item.optString("instruction").trim().ifBlank { title }
                val lane = when (item.optString("lane").trim().uppercase(Locale.US)) {
                    "SYSTEM" -> TaskLane.SYSTEM
                    "PC_HUB" -> TaskLane.PC_HUB
                    "SCREEN_AGENT" -> TaskLane.SCREEN_AGENT
                    else -> TaskLane.AI
                }
                val rawTargetApp = item.optString("targetApp").trim()
                val targetApp = if (rawTargetApp.isNotEmpty() && lane != TaskLane.PC_HUB) {
                    VyomCommandRegistry.cleanAppQuery(rawTargetApp)
                } else {
                    rawTargetApp
                }
                val searchQuery = item.optString("searchQuery").trim()
                list += PlannedSubtask(
                    title = title,
                    instruction = instruction,
                    lane = lane,
                    targetApp = targetApp,
                    searchQuery = searchQuery,
                    needsDeepAgent = lane == TaskLane.SCREEN_AGENT,
                )
            }
            if (list.isEmpty()) null else AgenticTaskPlan(ack, reasoning, list)
        } catch (_: Exception) {
            null
        }
    }

    fun splitCompoundClauses(input: String): List<String> {
        return COMPOUND_SPLIT_REGEX.split(input.trim())
            .map { it.trim().trimEnd('.', ',', ';') }
            .filter { it.length >= 2 }
    }

    private fun isAskOrPromptVerb(verb: String): Boolean {
        val lower = verb.lowercase(Locale.US)
        return lower.startsWith("ask") ||
            lower.startsWith("tell") ||
            lower.startsWith("prompt") ||
            lower.startsWith("type") ||
            lower.startsWith("write") ||
            lower.startsWith("chat") ||
            lower.startsWith("generate")
    }

    private fun classifySingleClause(clause: String): PlannedSubtask {
        val target = VyomCommandRegistry.parseCommandTarget(clause)
        if (target == VyomCommandTarget.PC || target == VyomCommandTarget.BOTH) {
            return PlannedSubtask(
                title = "PC: ${clause.take(28)}",
                instruction = clause,
                lane = TaskLane.PC_HUB,
            )
        }
        if (SYSTEM_CLAUSE_REGEX.containsMatchIn(clause)) {
            return PlannedSubtask(
                title = clause.take(30),
                instruction = clause,
                lane = TaskLane.SYSTEM,
            )
        }
        if (MULTI_STEP_VERB_REGEX.containsMatchIn(clause) || APP_LAUNCH_CLAUSE_REGEX.containsMatchIn(clause)) {
            val cleaned = VyomCommandRegistry.cleanAppQuery(clause)
            return PlannedSubtask(
                title = clause.take(32),
                instruction = clause,
                lane = TaskLane.SCREEN_AGENT,
                targetApp = if (APP_LAUNCH_CLAUSE_REGEX.containsMatchIn(clause)) cleaned else "",
                needsDeepAgent = true,
            )
        }
        return PlannedSubtask(
            title = clause.take(32),
            instruction = clause,
            lane = TaskLane.AI,
        )
    }
}
