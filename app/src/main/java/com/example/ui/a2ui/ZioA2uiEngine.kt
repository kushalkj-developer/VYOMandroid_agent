package com.example.ui.a2ui

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class A2uiComponentType {
    CHECKLIST,
    STAT_GRID,
    STEPPER,
    COMPARISON_TABLE,
    ACTION_BAR,
}

data class A2uiChecklistItem(
    val id: String,
    val label: String,
    val checked: Boolean = false,
)

data class A2uiStatItem(
    val label: String,
    val value: String,
    val highlight: Boolean = false,
)

data class A2uiStepperStep(
    val title: String,
    val detail: String = "",
    val completed: Boolean = false,
)

data class A2uiActionButton(
    val label: String,
    val command: String,
)

sealed interface A2uiBlock {
    data class Checklist(
        val heading: String,
        val items: List<A2uiChecklistItem>,
    ) : A2uiBlock

    data class StatGrid(
        val heading: String,
        val stats: List<A2uiStatItem>,
    ) : A2uiBlock

    data class Stepper(
        val heading: String,
        val steps: List<A2uiStepperStep>,
    ) : A2uiBlock

    data class ComparisonTable(
        val heading: String,
        val headers: List<String>,
        val rows: List<List<String>>,
    ) : A2uiBlock

    data class ActionBar(
        val heading: String,
        val actions: List<A2uiActionButton>,
    ) : A2uiBlock
}

data class A2uiDocument(
    val title: String,
    val subtitle: String = "",
    val blocks: List<A2uiBlock>,
)

data class A2uiExtractionResult(
    val spokenText: String,
    val document: A2uiDocument?,
)

/**
 * Strict whitelisted A2UI (Agent-to-UI) parser and extractor.
 * Safely strips fenced ` ```a2ui ... ``` ` or `<a2ui>...</a2ui>` JSON payloads from
 * Gemini responses, ignoring unknown component types, oversized inputs, or unsafe commands.
 */
object ZioA2uiSchema {

    private val FENCED_A2UI_REGEX = Regex(
        """```(?:a2ui|json_hud)\s*\n?(\{[\s\S]*?\})\s*```""",
        RegexOption.IGNORE_CASE,
    )
    private val TAG_A2UI_REGEX = Regex(
        """<a2ui>\s*(\{[\s\S]*?\})\s*</a2ui>""",
        RegexOption.IGNORE_CASE,
    )

    private val ALLOWED_ACTION_PREFIXES = listOf(
        "open ",
        "launch ",
        "set a timer",
        "set timer",
        "timer ",
        "add task ",
        "remember ",
        "read notifications",
        "summarize notifications",
        "check weather",
        "start study guard",
        "start live interpreter",
        "search ",
        "play ",
        "toggle flashlight",
        "what is ",
        "explain ",
    )

    fun isSafeActionCommand(command: String): Boolean {
        val clean = command.trim()
        if (clean.isEmpty() || clean.length > 140) return false
        if (clean.contains('\n') || clean.contains('\r')) return false
        val lower = clean.lowercase(Locale.US)
        if (lower.contains("http://") || lower.contains("https://") || lower.contains("javascript:") || lower.contains("file://")) {
            return false
        }
        if (lower.contains(";") || lower.contains("&&") || lower.contains("||") || lower.contains("`") || lower.contains("$(")) {
            return false
        }
        if (lower.contains("wipe") || lower.contains("delete all") || lower.contains("reset") || lower.contains("lock phone")) {
            return false
        }
        return ALLOWED_ACTION_PREFIXES.any { lower.startsWith(it) }
    }

    fun extractFromResponse(rawResponse: String): A2uiExtractionResult {
        if (rawResponse.isBlank()) return A2uiExtractionResult("", null)

        val fencedMatch = FENCED_A2UI_REGEX.find(rawResponse)
        val tagMatch = if (fencedMatch == null) TAG_A2UI_REGEX.find(rawResponse) else null
        val match = fencedMatch ?: tagMatch
            ?: return A2uiExtractionResult(rawResponse.trim(), null)

        val jsonStr = match.groupValues.getOrNull(1)?.trim().orEmpty()
        val parsed = parseDocumentJson(jsonStr)
        val stripped = rawResponse.removeRange(match.range)
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
            .ifBlank { parsed?.title ?: "" }

        return A2uiExtractionResult(
            spokenText = stripped,
            document = parsed,
        )
    }

    fun parseDocumentJson(rawJson: String): A2uiDocument? {
        if (rawJson.isBlank() || rawJson.length > 16_000) return null
        return try {
            val root = JSONObject(rawJson)
            val container = root.optJSONObject("a2ui") ?: root
            val title = container.optString("title", "").trim().take(80).ifEmpty { "VYOM HUD Card" }
            val subtitle = container.optString("subtitle", "").trim().take(120)
            val rawBlocks = container.optJSONArray("blocks") ?: container.optJSONArray("components") ?: return null

            val blocks = mutableListOf<A2uiBlock>()
            for (i in 0 until rawBlocks.length().coerceAtMost(8)) {
                val obj = rawBlocks.optJSONObject(i) ?: continue
                parseBlock(obj)?.let { blocks.add(it) }
            }
            if (blocks.isEmpty()) null else A2uiDocument(title = title, subtitle = subtitle, blocks = blocks)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseBlock(obj: JSONObject): A2uiBlock? {
        val rawType = obj.optString("type", "").trim().uppercase(Locale.US)
        val type = A2uiComponentType.entries.firstOrNull { it.name == rawType } ?: return null
        val heading = obj.optString("heading", obj.optString("title", "")).trim().take(60)

        return when (type) {
            A2uiComponentType.CHECKLIST -> {
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val items = buildList {
                    for (j in 0 until arr.length().coerceAtMost(12)) {
                        val entry = arr.opt(j)
                        when (entry) {
                            is JSONObject -> {
                                val lbl = entry.optString("label", entry.optString("text", "")).trim().take(120)
                                if (lbl.isNotEmpty()) {
                                    add(
                                        A2uiChecklistItem(
                                            id = entry.optString("id", "chk_$j"),
                                            label = lbl,
                                            checked = entry.optBoolean("checked", false),
                                        ),
                                    )
                                }
                            }
                            is String -> {
                                val lbl = entry.trim().take(120)
                                if (lbl.isNotEmpty()) add(A2uiChecklistItem(id = "chk_$j", label = lbl))
                            }
                        }
                    }
                }
                if (items.isEmpty()) null else A2uiBlock.Checklist(heading, items)
            }

            A2uiComponentType.STAT_GRID -> {
                val arr = obj.optJSONArray("stats") ?: obj.optJSONArray("items") ?: JSONArray()
                val stats = buildList {
                    for (j in 0 until arr.length().coerceAtMost(8)) {
                        val item = arr.optJSONObject(j) ?: continue
                        val lbl = item.optString("label", "").trim().take(40)
                        val value = item.optString("value", "").trim().take(48)
                        if (lbl.isNotEmpty() && value.isNotEmpty()) {
                            add(A2uiStatItem(lbl, value, item.optBoolean("highlight", false)))
                        }
                    }
                }
                if (stats.isEmpty()) null else A2uiBlock.StatGrid(heading, stats)
            }

            A2uiComponentType.STEPPER -> {
                val arr = obj.optJSONArray("steps") ?: obj.optJSONArray("items") ?: JSONArray()
                val steps = buildList {
                    for (j in 0 until arr.length().coerceAtMost(10)) {
                        val item = arr.optJSONObject(j) ?: continue
                        val stepTitle = item.optString("title", item.optString("label", "")).trim().take(80)
                        if (stepTitle.isNotEmpty()) {
                            add(
                                A2uiStepperStep(
                                    title = stepTitle,
                                    detail = item.optString("detail", "").trim().take(140),
                                    completed = item.optBoolean("completed", false),
                                ),
                            )
                        }
                    }
                }
                if (steps.isEmpty()) null else A2uiBlock.Stepper(heading, steps)
            }

            A2uiComponentType.COMPARISON_TABLE -> {
                val headersArr = obj.optJSONArray("headers") ?: JSONArray()
                val headers = buildList {
                    for (j in 0 until headersArr.length().coerceAtMost(5)) {
                        val h = headersArr.optString(j, "").trim().take(32)
                        if (h.isNotEmpty()) add(h)
                    }
                }
                val rowsArr = obj.optJSONArray("rows") ?: JSONArray()
                val rows = buildList {
                    for (r in 0 until rowsArr.length().coerceAtMost(10)) {
                        val rowArr = rowsArr.optJSONArray(r) ?: continue
                        val cells = buildList {
                            for (c in 0 until rowArr.length().coerceAtMost(5)) {
                                add(rowArr.optString(c, "").trim().take(48))
                            }
                        }
                        if (cells.any { it.isNotEmpty() }) add(cells)
                    }
                }
                if (headers.isEmpty() && rows.isEmpty()) null
                else A2uiBlock.ComparisonTable(heading, headers, rows)
            }

            A2uiComponentType.ACTION_BAR -> {
                val arr = obj.optJSONArray("actions") ?: JSONArray()
                val actions = buildList {
                    for (j in 0 until arr.length().coerceAtMost(4)) {
                        val act = arr.optJSONObject(j) ?: continue
                        val lbl = act.optString("label", "").trim().take(32)
                        val cmd = act.optString("command", "").trim().take(140)
                        if (lbl.isNotEmpty() && isSafeActionCommand(cmd)) {
                            add(A2uiActionButton(lbl, cmd))
                        }
                    }
                }
                if (actions.isEmpty()) null else A2uiBlock.ActionBar(heading, actions)
            }
        }
    }

    fun systemPromptDirective(): String {
        return "When presenting structured plans, comparisons, checklists, step-by-step workflows, or telemetry summaries, you may optionally append ONE compact fenced block ```a2ui { \"title\": \"...\", \"blocks\": [...] } ``` using ONLY whitelisted block types CHECKLIST, STAT_GRID, STEPPER, COMPARISON_TABLE, or ACTION_BAR, keeping your spoken text outside the block natural and concise."
    }
}
