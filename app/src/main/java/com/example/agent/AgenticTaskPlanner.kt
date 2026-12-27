package com.example.agent

import android.util.Log
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomCommandTarget
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

/**
 * Hybrid intent analyzer and goal decomposer for VYOM.
 * 1) Fast deterministic splitter for compound statements.
 * 2) Optional Gemini structured-JSON planner using only API-returned models from [ModelWorkSlot.TEXT].
 */
object AgenticTaskPlanner {

    private const val TAG = "AgenticTaskPlanner"
    private const val PRIMARY_TIMEOUT_MS = 7_000L
    private const val FALLBACK_TIMEOUT_MS = 8_000L

    @Volatile
    var textSlotPlanProvider: () -> com.example.voice.SlotExecutionPlan? = { null }

    private val COMPOUND_SPLIT_REGEX = Regex(
        """(?i)\s*(?:,\s*then\s+|\band\s+then\s+|\bthen\s+|\band\s+also\s+|\balso\s+|\band\s+|;\s*)\s*""",
    )

    private val APP_AND_SEARCH_REGEX = Regex(
        """(?i)^(?:open|launch|go\s+to|start)\s+([a-z0-9 .+\-'"]{2,48}?)\s+(?:and\s+(?:then\s+)?)(search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate)\s+(.+)$""",
    )

    private val APP_AND_GENERAL_TASK_REGEX = Regex(
        """(?i)^(?:open|launch|go\s+to|start)\s+([a-z0-9 .+\-'"]{2,48}?)\s+(?:and\s+(?:then\s+)?|,\s*then\s+|,\s*)(.+)$""",
    )

    private val DIRECT_IN_APP_SEARCH_REGEX = Regex(
        """(?i)^(?:search(?:\s+for)?|find|look\s+up|ask(?:\s+about)?)\s+(.+?)\s+(?:on|in)\s+(youtube|chrome|google|spotify|amazon|maps|instagram|reddit|play\s*store|whatsapp|flipkart|twitter|x|netflix|telegram|gmail|gemini|chatgpt|claude|perplexity|copilot)\s*$""",
    )

    private val MULTI_STEP_VERB_REGEX = Regex(
        """(?i)\b(search|find|look\s+up|ask|tell|prompt|generate|chat|compare|check|send|email|mail|message|post|comment|like|subscribe|scroll|tap|click|type|book|order|add\s+to\s+cart|download|open\s+.*?\s+and)\b""",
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

    private val SEARCH_CLAUSE_REGEX = Regex(
        """(?i)^(search(?:\s+for)?|find|look\s+up|play|ask(?:\s+it|\s+them|\s+to)?|tell(?:\s+it|\s+them)?|prompt|type|write|chat|message|send|generate)\s+(.+)$""",
    )

    private val planResponseSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "acknowledgment" to Schema.string(description = "Brief natural spoken confirmation under 15 words."),
                "reasoning" to Schema.string(description = "Short analysis of the user's goal and why these steps were chosen."),
                "subtasks" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(description = "Short 2-5 word label shown in the live task queue."),
                            "instruction" to Schema.string(description = "Complete self-contained instruction for the lane."),
                            "lane" to Schema.enumeration(
                                values = listOf("SYSTEM", "AI", "PC_HUB", "SCREEN_AGENT"),
                                description = "SYSTEM for quick device toggles/timers, PC_HUB for PC commands, SCREEN_AGENT for visual cursor UI actions on phone, AI for reasoning/answers.",
                            ),
                            "targetApp" to Schema.string(description = "Optional app name for SCREEN_AGENT tasks."),
                            "searchQuery" to Schema.string(description = "Optional search text for SCREEN_AGENT tasks."),
                        ),
                        optionalProperties = listOf("targetApp", "searchQuery"),
                    ),
                    description = "Ordered list of subtasks (1 to 5). Independent lanes run in parallel; SCREEN_AGENT runs in FIFO cursor queue.",
                ),
            ),
        )
    }

    private fun createPlannerModel(modelName: String, minimalThinking: Boolean): GenerativeModel {
        val instruction = if (minimalThinking) {
            "You are VYOM's task planner. Decompose the user command into 1-5 JSON subtasks across " +
                "SYSTEM, AI, PC_HUB, and SCREEN_AGENT lanes. For app+search goals use SCREEN_AGENT with " +
                "targetApp and searchQuery."
        } else {
            "You are VYOM's autonomous task planner. Analyze the user's request deeply, " +
                "decompose compound commands into clear parallel or sequential subtasks, and " +
                "infer sensible extra steps when the goal is high-level (e.g. 'open YouTube and search X' " +
                "becomes a single SCREEN_AGENT mission with targetApp='YouTube' and searchQuery='X' so " +
                "the live cursor opens YouTube, taps search, types X, and submits). " +
                "If the user mentions PC/computer/laptop/desktop, assign that subtask to PC_HUB. " +
                "Always keep acknowledgments crisp and natural."
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = planResponseSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = if (minimalThinking) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
                }
            },
            systemInstruction = content {
                text(instruction)
            },
        )
    }

    /**
     * Returns true when an utterance contains compound actions or multi-step goals
     * that should go through the multitasking orchestrator instead of a single rigid regex.
     */
    fun shouldRouteToMultitaskPlanner(rawUtterance: String): Boolean {
        val clean = rawUtterance.trim()
        if (clean.length < 6) return false
        if (APP_AND_SEARCH_REGEX.containsMatchIn(clean)) return true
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
            val m = APP_AND_SEARCH_REGEX.find(clean)!!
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

        // Pattern 1b: General single app + follow-up task ("open Instagram and scroll reels", "open WhatsApp and call Rahul")
        // Keeps launch + follow-up inside ONE continuous cursor mission instead of splitting into bare open + disconnected task.
        if (splitCompoundClauses(clean).size == 2) {
            APP_AND_GENERAL_TASK_REGEX.find(clean)?.let { m ->
                val rawApp = VyomCommandRegistry.cleanAppQuery(m.groupValues[1]).ifBlank { m.groupValues[1].trim() }
                val followUp = m.groupValues[2].trim().trimEnd('.', ';', ',')
                val followUpTarget = VyomCommandRegistry.parseCommandTarget(followUp)
                val isSeparateSystemToggle = SYSTEM_CLAUSE_REGEX.containsMatchIn(followUp) &&
                    !rawApp.equals("settings", ignoreCase = true)
                val isSeparateAppOpen = APP_LAUNCH_CLAUSE_REGEX.matches(followUp)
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

        val plan = textSlotPlanProvider()
        val candidateIds = if (plan != null) {
            listOf(plan.primaryModelId) + plan.sameSlotFallbackIds
        } else {
            emptyList()
        }

        var jsonText: String? = null
        for ((index, modelId) in candidateIds.withIndex()) {
            val isFallback = index > 0
            val timeoutMs = if (isFallback) FALLBACK_TIMEOUT_MS else PRIMARY_TIMEOUT_MS
            val attempt = try {
                invokePlannerModel(createPlannerModel(modelId, minimalThinking = isFallback), prompt, timeoutMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Planner model '$modelId' failed (${e.message})", e)
                null
            }
            if (!attempt.isNullOrBlank()) {
                jsonText = attempt
                break
            }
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

    private suspend fun invokePlannerModel(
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
