package com.example.hub

import android.util.Log
import com.example.voice.GeminiDirectApiException
import com.example.voice.GeminiDirectRestClient
import com.example.voice.RestFunctionCall
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "VyomHubAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val MAX_TOOL_ROUNDS = 6

data class HubChatExecutionConfig(
    val apiKey: String,
    val modelId: String,
)

/**
 * Pure 5-Project REST function-calling engine for vyom-hub.
 * Injects synced vyom-hub memories into systemInstruction, feeds synced mobile+PC chat history,
 * and exposes save_memory, delete_memory, and control_pc tools using the active 5-Project CHAT slot.
 */
class VyomHubAssistantEngine(
    private val chatExecutionProvider: () -> HubChatExecutionConfig? = { null },
) {

    private fun buildFunctionDeclarationsJson(): JSONArray {
        val saveMemory = JSONObject()
            .put("name", "save_memory")
            .put("description", "Persist a durable fact, user preference, or note to vyom-hub so both Mobile VYOM and PC VYOM remember it.")
            .put(
                "parameters",
                JSONObject()
                    .put("type", "OBJECT")
                    .put(
                        "properties",
                        JSONObject()
                            .put("key", JSONObject().put("type", "STRING").put("description", "Optional short snake_case key."))
                            .put("content", JSONObject().put("type", "STRING").put("description", "The exact fact or memory text to save.")),
                    )
                    .put("required", JSONArray().put("content")),
            )

        val deleteMemory = JSONObject()
            .put("name", "delete_memory")
            .put("description", "Delete a previously saved memory from vyom-hub by its id or key.")
            .put(
                "parameters",
                JSONObject()
                    .put("type", "OBJECT")
                    .put(
                        "properties",
                        JSONObject()
                            .put("idOrKey", JSONObject().put("type", "STRING").put("description", "The id or key of the memory to delete.")),
                    )
                    .put("required", JSONArray().put("idOrKey")),
            )

        val actionsArr = JSONArray().apply { VyomCommandRegistry.PC_ACTIONS.forEach { put(it) } }
        val controlPc = JSONObject()
            .put("name", "control_pc")
            .put(
                "description",
                "Send a remote command to PC VYOM over vyom-hub. Sensitive actions (lock_pc, sleep, shutdown, close_app) REQUIRE confirmed=true ONLY after explicit user confirmation.",
            )
            .put(
                "parameters",
                JSONObject()
                    .put("type", "OBJECT")
                    .put(
                        "properties",
                        JSONObject()
                            .put("action", JSONObject().put("type", "STRING").put("enum", actionsArr).put("description", "PC command action."))
                            .put("name", JSONObject().put("type", "STRING"))
                            .put("url", JSONObject().put("type", "STRING"))
                            .put("command", JSONObject().put("type", "STRING"))
                            .put("level", JSONObject().put("type", "INTEGER"))
                            .put("title", JSONObject().put("type", "STRING"))
                            .put("message", JSONObject().put("type", "STRING"))
                            .put("text", JSONObject().put("type", "STRING"))
                            .put("keys", JSONObject().put("type", "STRING"))
                            .put("path", JSONObject().put("type", "STRING"))
                            .put("query", JSONObject().put("type", "STRING"))
                            .put("direction", JSONObject().put("type", "STRING"))
                            .put("amount", JSONObject().put("type", "INTEGER"))
                            .put("button", JSONObject().put("type", "STRING"))
                            .put("dx", JSONObject().put("type", "INTEGER"))
                            .put("dy", JSONObject().put("type", "INTEGER"))
                            .put("prompt", JSONObject().put("type", "STRING"))
                            .put("confirmed", JSONObject().put("type", "BOOLEAN")),
                    )
                    .put("required", JSONArray().put("action")),
            )

        return JSONArray()
            .put(saveMemory)
            .put(deleteMemory)
            .put(controlPc)
    }

    private fun buildSystemInstructionText(memories: List<VyomMemory>, pcOnline: Boolean): String = buildString {
        appendLine("You are Mobile VYOM, a crisp, capable personal AI assistant synced in real time with PC VYOM through the vyom-hub backend.")
        appendLine("PC VYOM live status right now: ${if (pcOnline) "ONLINE" else "OFFLINE"}.")
        appendLine()
        appendLine("Guidelines:")
        appendLine("- Keep responses clear, natural, and concise for mobile reading.")
        appendLine("- You share conversation history across BOTH mobile and PC (user messages may originate from either device).")
        appendLine("- Target routing: determine whether the request targets 'pc', 'mobile', or 'both'. Call control_pc only for 'pc' or 'both' targets.")
        appendLine("- Multi-step chaining: you may call multiple tools in sequence.")
        appendLine("- When the user asks you to remember something or flags something important, call save_memory(key, content).")
        appendLine("- When the user asks to forget or remove a saved memory, call delete_memory(idOrKey).")
        appendLine("- For websites on PC, prefer control_pc(action='open_url', url='https://...') or search_web(query=...).")
        appendLine("- SAFETY GATE: Before executing lock_pc, sleep, shutdown, or close_app, ask the user for explicit confirmation first unless confirmed in this turn.")
        appendLine("- If control_pc returns confirmation_required, ask the user clearly to confirm that exact action.")
        appendLine("- If control_pc returns an error, report it plainly and helpfully.")
        appendLine("- ${com.example.vyomcore.VyomDeveloperInfo.SYSTEM_PROMPT_DIRECTIVE}")
        appendLine()
        appendLine("=== Persistent Shared Memories (from vyom-hub) ===")
        if (memories.isEmpty()) {
            appendLine("(No saved memories yet.)")
        } else {
            memories.forEach { m ->
                val label = m.key.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: ""
                appendLine("- ${label}${m.content} (id=${m.id}, source=${m.source})")
            }
        }
    }

    internal fun normalizeHistoryAndPrompt(
        messages: List<VyomMessage>,
        prompt: String,
    ): Pair<List<Content>, String> {
        val filtered = messages.filter { it.commandCard == null && it.content.isNotBlank() }.takeLast(20)
        val mergedTurns = mutableListOf<Pair<String, StringBuilder>>()
        for (msg in filtered) {
            val role = when (msg.role.lowercase()) {
                "assistant", "model" -> "model"
                else -> "user"
            }
            val originTag = if (role == "user" && msg.device.equals("pc", true)) "[from PC] " else ""
            val line = "$originTag${msg.content.trim()}"
            if (mergedTurns.isEmpty() || mergedTurns.last().first != role) {
                mergedTurns.add(role to StringBuilder(line))
            } else {
                mergedTurns.last().second.append('\n').append(line)
            }
        }
        while (mergedTurns.isNotEmpty() && mergedTurns.first().first == "model") {
            mergedTurns.removeAt(0)
        }
        var effectivePrompt = prompt
        if (mergedTurns.isNotEmpty() && mergedTurns.last().first == "user") {
            val trailingUser = mergedTurns.removeAt(mergedTurns.lastIndex).second.toString()
            effectivePrompt = "$trailingUser\n\n$prompt"
        }
        val contents = mergedTurns.map { (role, sb) ->
            content(role) { text(sb.toString()) }
        }
        return contents to effectivePrompt
    }

    private fun buildContentsJson(
        history: List<VyomMessage>,
        prompt: String,
    ): JSONArray {
        val (normalized, effectivePrompt) = normalizeHistoryAndPrompt(history, prompt)
        val arr = JSONArray()
        for (turn in normalized) {
            val text = turn.parts
                .filterIsInstance<com.google.firebase.ai.type.TextPart>()
                .joinToString("\n") { it.text }
            if (text.isBlank()) continue
            arr.put(
                JSONObject()
                    .put("role", turn.role ?: "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", text))),
            )
        }
        arr.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", effectivePrompt))),
        )
        return arr
    }

    suspend fun generateReplyWithTools(
        prompt: String,
        history: List<VyomMessage>,
        memories: List<VyomMemory>,
        pcOnline: Boolean,
        onSaveMemory: suspend (key: String?, content: String) -> VyomHttpResult<VyomMemory>,
        onDeleteMemory: suspend (idOrKey: String) -> VyomHttpResult<Boolean>,
        onControlPc: suspend (action: String, params: JSONObject) -> VyomCommandResponse,
        onToolStatus: (String) -> Unit,
    ): String {
        val config = chatExecutionProvider()
            ?: throw IllegalStateException(
                "No 5-Project API key or model is configured for CHAT (API-4). Open Settings -> Gemini API & Engine.",
            )
        val systemText = buildSystemInstructionText(memories, pcOnline)
        val contents = buildContentsJson(history, prompt)
        val declarations = buildFunctionDeclarationsJson()

        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                var result = GeminiDirectRestClient.generateContentWithFunctions(
                    apiKey = config.apiKey,
                    modelName = config.modelId,
                    systemInstruction = systemText,
                    contents = contents,
                    functionDeclarations = declarations,
                    timeoutMs = PRIMARY_TIMEOUT_MS.toInt(),
                )
                var round = 0
                while (round < MAX_TOOL_ROUNDS && result.functionCalls.isNotEmpty()) {
                    round++
                    contents.put(
                        JSONObject()
                            .put("role", "model")
                            .put("parts", result.modelPartsJson),
                    )
                    val responseParts = JSONArray()
                    for (call in result.functionCalls) {
                        val responseObj = executeSingleCall(call, onSaveMemory, onDeleteMemory, onControlPc, onToolStatus)
                        responseParts.put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject()
                                    .put("name", call.name)
                                    .put("response", responseObj),
                            ),
                        )
                    }
                    contents.put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", responseParts),
                    )
                    result = GeminiDirectRestClient.generateContentWithFunctions(
                        apiKey = config.apiKey,
                        modelName = config.modelId,
                        systemInstruction = systemText,
                        contents = contents,
                        functionDeclarations = declarations,
                        timeoutMs = PRIMARY_TIMEOUT_MS.toInt(),
                    )
                }
                onToolStatus("")
                result.text.takeUnless { it.isBlank() } ?: "Done."
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Hub REST call timed out", e)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiDirectApiException) {
            Log.w(TAG, "Hub REST call failed (HTTP ${e.statusCode}): ${e.message}")
            throw e
        }
    }

    private suspend fun executeSingleCall(
        call: RestFunctionCall,
        onSaveMemory: suspend (key: String?, content: String) -> VyomHttpResult<VyomMemory>,
        onDeleteMemory: suspend (idOrKey: String) -> VyomHttpResult<Boolean>,
        onControlPc: suspend (action: String, params: JSONObject) -> VyomCommandResponse,
        onToolStatus: (String) -> Unit,
    ): JSONObject {
        val args = call.args
        return when (call.name) {
            "save_memory" -> {
                val key = args.optString("key", "").takeIf { it.isNotBlank() }
                val contentText = args.optString("content", "")
                onToolStatus("Saving memory${key?.let { " [$it]" } ?: ""}…")
                when (val res = onSaveMemory(key, contentText)) {
                    is VyomHttpResult.Success -> JSONObject()
                        .put("ok", true)
                        .put("id", res.data.id)
                        .put("key", res.data.key)
                        .put("content", res.data.content)
                    is VyomHttpResult.Error -> JSONObject()
                        .put("ok", false)
                        .put("httpCode", res.code)
                        .put("error", res.message)
                }
            }

            "delete_memory" -> {
                val idOrKey = args.optString("idOrKey", "")
                onToolStatus("Deleting memory $idOrKey…")
                when (val res = onDeleteMemory(idOrKey)) {
                    is VyomHttpResult.Success -> JSONObject()
                        .put("ok", res.data)
                        .put("deleted", idOrKey)
                    is VyomHttpResult.Error -> JSONObject()
                        .put("ok", false)
                        .put("httpCode", res.code)
                        .put("error", res.message)
                }
            }

            "control_pc" -> {
                val action = args.optString("action", "")
                val confirmed = args.optBoolean("confirmed", false)
                val paramsObj = JSONObject()
                val keys = args.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "action" || k == "confirmed") continue
                    paramsObj.put(k, args.opt(k))
                }
                if (VyomCommandRegistry.isSensitiveAction(action) && !confirmed) {
                    val promptDesc = VyomCommandRegistry.buildConfirmation(action, paramsObj)?.message
                        ?: "Please confirm before running $action on PC."
                    return JSONObject()
                        .put("ok", false)
                        .put("httpCode", 0)
                        .put("error", "confirmation_required")
                        .put("summary", "Confirmation required: $promptDesc")
                }
                onToolStatus("Sending PC command: $action…")
                val res = onControlPc(action, paramsObj)
                JSONObject()
                    .put("ok", res.ok)
                    .put("httpCode", res.httpCode)
                    .put("error", res.errorCode.orEmpty())
                    .put("summary", res.summary)
                    .put("result", res.resultJson.take(2000))
            }

            else -> JSONObject()
                .put("ok", false)
                .put("error", "Unknown tool: ${call.name}")
        }
    }
}
