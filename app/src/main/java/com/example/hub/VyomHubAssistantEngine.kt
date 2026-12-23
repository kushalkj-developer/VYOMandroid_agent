package com.example.hub

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import org.json.JSONObject

private const val TAG = "VyomHubAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_TOOL_ROUNDS = 6

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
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

/**
 * Gemini function-calling engine via Firebase AI Logic (no API key required).
 * Injects synced vyom-hub memories into systemInstruction, feeds synced mobile+PC chat history,
 * and exposes save_memory, delete_memory, and control_pc tools.
 */
class VyomHubAssistantEngine {

    private val saveMemoryTool = FunctionDeclaration(
        name = "save_memory",
        description = "Persist a durable fact, user preference, or note to vyom-hub so both Mobile VYOM and PC VYOM remember it.",
        parameters = mapOf(
            "key" to Schema.string(description = "Optional short snake_case key (e.g., preferred_browser, timezone, home_city)."),
            "content" to Schema.string(description = "The exact fact or memory text to save."),
        ),
        optionalParameters = listOf("key"),
    )

    private val deleteMemoryTool = FunctionDeclaration(
        name = "delete_memory",
        description = "Delete a previously saved memory from vyom-hub by its id or key.",
        parameters = mapOf(
            "idOrKey" to Schema.string(description = "The id or key of the memory to delete."),
        ),
    )

    private val controlPcTool = FunctionDeclaration(
        name = "control_pc",
        description = "Send a remote command to PC VYOM over vyom-hub. Supported actions: " +
            "open_app (params: {name}), open_url (params: {url}), close_app (params: {name, confirmed}), " +
            "media_control (params: {command: play_pause|next|prev|mute|volume_up|volume_down, level?: number}), " +
            "system_status (params: {}), show_notification (params: {title, message}), " +
            "speak (params: {text}), copy_clipboard (params: {text}), " +
            "type_text (params: {text}), hotkey (params: {keys}), screenshot (params: {}), " +
            "list_running_apps (params: {}), open_folder (params: {path}), " +
            "search_files (params: {query, path?}), search_web (params: {query}), " +
            "scroll_mouse (params: {direction: up|down|left|right, amount?: number}), " +
            "click_mouse (params: {button: left|right|double}), move_mouse (params: {dx, dy}), " +
            "lock_pc (params: {confirmed}), sleep (params: {confirmed}), shutdown (params: {confirmed}), " +
            "ask_vyom (params: {prompt}). " +
            "IMPORTANT: Sensitive actions (lock_pc, sleep, shutdown, close_app) REQUIRE confirmed=true ONLY after the user explicitly confirms.",
        parameters = mapOf(
            "action" to Schema.enumeration(
                values = VyomCommandRegistry.PC_ACTIONS,
                description = "PC command action to execute.",
            ),
            "name" to Schema.string(description = "App name for open_app or close_app."),
            "url" to Schema.string(description = "URL for open_url."),
            "command" to Schema.string(description = "Media command for media_control: play_pause, next, prev, mute, volume_up, or volume_down."),
            "level" to Schema.integer(description = "Optional volume level (0-100) for media_control."),
            "title" to Schema.string(description = "Notification title for show_notification."),
            "message" to Schema.string(description = "Notification body for show_notification."),
            "text" to Schema.string(description = "Text for speak, copy_clipboard, or type_text."),
            "keys" to Schema.string(description = "Shortcut combo for hotkey, e.g. 'ctrl+c', 'ctrl+v', 'alt+tab', 'ctrl+t', 'win+d'."),
            "path" to Schema.string(description = "Folder path or alias for open_folder / optional root for search_files."),
            "query" to Schema.string(description = "Search query for search_files or search_web."),
            "direction" to Schema.string(description = "Scroll direction for scroll_mouse: up, down, left, or right."),
            "amount" to Schema.integer(description = "Scroll amount/ticks for scroll_mouse."),
            "button" to Schema.string(description = "Mouse button for click_mouse: left, right, or double."),
            "dx" to Schema.integer(description = "Horizontal mouse delta for move_mouse."),
            "dy" to Schema.integer(description = "Vertical mouse delta for move_mouse."),
            "prompt" to Schema.string(description = "Prompt for ask_vyom."),
            "confirmed" to Schema.boolean(description = "Set true ONLY after explicit user confirmation for sensitive actions."),
        ),
        optionalParameters = listOf("name", "url", "command", "level", "title", "message", "text", "keys", "path", "query", "direction", "amount", "button", "dx", "dy", "prompt", "confirmed"),
    )

    private val hubTools = listOf(
        Tool.functionDeclarations(listOf(saveMemoryTool, deleteMemoryTool, controlPcTool)),
    )

    private fun buildSystemInstruction(memories: List<VyomMemory>, pcOnline: Boolean): Content {
        val text = buildString {
            appendLine("You are Mobile VYOM, a crisp, capable personal AI assistant synced in real time with PC VYOM through the vyom-hub backend.")
            appendLine("PC VYOM live status right now: ${if (pcOnline) "ONLINE" else "OFFLINE"}.")
            appendLine()
            appendLine("Guidelines:")
            appendLine("- Keep responses clear, natural, and concise for mobile reading.")
            appendLine("- You share conversation history across BOTH mobile and PC (user messages may originate from either device).")
            appendLine("- Target routing: determine whether the request targets 'pc', 'mobile', or 'both'. Call control_pc only for 'pc' or 'both' targets.")
            appendLine("- Multi-step chaining: you may call multiple tools in sequence (for example, copy text to PC clipboard AND open a URL, or list running apps before asking which to close).")
            appendLine("- When the user asks you to remember something or flags something important (such as 'remember', 'yaad rakhna', 'its important' / 'it's important', 'don't forget', 'keep in mind', 'note this', 'save this', or 'bhoolna mat'), call save_memory(key, content).")
            appendLine("- When the user asks to forget or remove a saved memory, call delete_memory(idOrKey).")
            appendLine("- For websites or web services on PC (like YouTube, GitHub, Gmail), prefer control_pc(action='open_url', url='https://...') or search_web(query=...). Use open_app for native desktop apps (like Chrome, Spotify, VS Code, Notepad).")
            appendLine("- SAFETY GATE: Before executing lock_pc, sleep, shutdown, or close_app, ask the user for explicit confirmation first unless they already explicitly confirmed in this turn. Never pass confirmed=true without explicit user confirmation.")
            appendLine("- If control_pc returns confirmation_required, ask the user clearly to confirm that exact action.")
            appendLine("- If control_pc returns an error (such as 503 PC offline or 504 timeout), report it plainly and helpfully.")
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
        return content { text(text) }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstruction,
        tools = hubTools,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
    )

    internal fun normalizeHistoryAndPrompt(
        messages: List<VyomMessage>,
        prompt: String,
    ): Pair<List<Content>, String> {
        val filtered = messages.filter { it.commandCard == null && it.content.isNotBlank() }.takeLast(20)
        // Coalesce consecutive same-role messages so Gemini sees strictly alternating user/model turns.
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
        val sys = buildSystemInstruction(memories, pcOnline)
        val (chatHistory, effectivePrompt) = normalizeHistoryAndPrompt(history, prompt)

        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                runToolLoop(
                    model = createModel(PRIMARY_MODEL, ThinkingLevel.LOW, sys),
                    history = chatHistory,
                    prompt = effectivePrompt,
                    onSaveMemory = onSaveMemory,
                    onDeleteMemory = onDeleteMemory,
                    onControlPc = onControlPc,
                    onToolStatus = onToolStatus,
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                runToolLoop(
                    model = createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, sys),
                    history = chatHistory,
                    prompt = effectivePrompt,
                    onSaveMemory = onSaveMemory,
                    onDeleteMemory = onDeleteMemory,
                    onControlPc = onControlPc,
                    onToolStatus = onToolStatus,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                runToolLoop(
                    model = createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, sys),
                    history = chatHistory,
                    prompt = effectivePrompt,
                    onSaveMemory = onSaveMemory,
                    onDeleteMemory = onDeleteMemory,
                    onControlPc = onControlPc,
                    onToolStatus = onToolStatus,
                )
            }
        }
    }

    private suspend fun runToolLoop(
        model: GenerativeModel,
        history: List<Content>,
        prompt: String,
        onSaveMemory: suspend (key: String?, content: String) -> VyomHttpResult<VyomMemory>,
        onDeleteMemory: suspend (idOrKey: String) -> VyomHttpResult<Boolean>,
        onControlPc: suspend (action: String, params: JSONObject) -> VyomCommandResponse,
        onToolStatus: (String) -> Unit,
    ): String {
        val chat = model.startChat(history = history)
        var response = chat.sendMessage(prompt)

        var round = 0
        while (round < MAX_TOOL_ROUNDS) {
            val functionCalls = response.functionCalls
            if (functionCalls.isEmpty()) break
            round++

            val responseParts = mutableListOf<FunctionResponsePart>()
            for (call in functionCalls) {
                val resultJson = executeSingleCall(call, onSaveMemory, onDeleteMemory, onControlPc, onToolStatus)
                responseParts.add(FunctionResponsePart(call.name, resultJson))
            }

            val functionResponseContent = Content(role = "function", parts = responseParts)
            response = chat.sendMessage(functionResponseContent)
        }

        onToolStatus("")
        return response.text?.trim().takeUnless { it.isNullOrBlank() }
            ?: "Done."
    }

    private suspend fun executeSingleCall(
        call: FunctionCallPart,
        onSaveMemory: suspend (key: String?, content: String) -> VyomHttpResult<VyomMemory>,
        onDeleteMemory: suspend (idOrKey: String) -> VyomHttpResult<Boolean>,
        onControlPc: suspend (action: String, params: JSONObject) -> VyomCommandResponse,
        onToolStatus: (String) -> Unit,
    ): JsonObject {
        val args = call.args
        return when (call.name) {
            "save_memory" -> {
                val key = args["key"]?.asString()?.takeIf { it.isNotBlank() }
                val contentText = args["content"]?.asString().orEmpty()
                onToolStatus("Saving memory${key?.let { " [$it]" } ?: ""}…")
                when (val res = onSaveMemory(key, contentText)) {
                    is VyomHttpResult.Success -> JsonObject(
                        mapOf(
                            "ok" to JsonPrimitive(true),
                            "id" to JsonPrimitive(res.data.id),
                            "key" to JsonPrimitive(res.data.key),
                            "content" to JsonPrimitive(res.data.content),
                        ),
                    )
                    is VyomHttpResult.Error -> JsonObject(
                        mapOf(
                            "ok" to JsonPrimitive(false),
                            "httpCode" to JsonPrimitive(res.code),
                            "error" to JsonPrimitive(res.message),
                        ),
                    )
                }
            }

            "delete_memory" -> {
                val idOrKey = args["idOrKey"]?.asString().orEmpty()
                onToolStatus("Deleting memory $idOrKey…")
                when (val res = onDeleteMemory(idOrKey)) {
                    is VyomHttpResult.Success -> JsonObject(
                        mapOf("ok" to JsonPrimitive(res.data), "deleted" to JsonPrimitive(idOrKey)),
                    )
                    is VyomHttpResult.Error -> JsonObject(
                        mapOf(
                            "ok" to JsonPrimitive(false),
                            "httpCode" to JsonPrimitive(res.code),
                            "error" to JsonPrimitive(res.message),
                        ),
                    )
                }
            }

            "control_pc" -> {
                val action = args["action"]?.asString().orEmpty()
                val confirmed = args["confirmed"]?.let { it is JsonPrimitive && it.booleanOrNull == true } == true
                val paramsObj = JSONObject().apply {
                    for ((k, v) in args) {
                        if (k == "action" || k == "confirmed") continue
                        when {
                            v is JsonPrimitive && v.booleanOrNull != null -> put(k, v.booleanOrNull)
                            v is JsonPrimitive && v.intOrNull != null -> put(k, v.intOrNull)
                            v is JsonPrimitive && v.longOrNull != null -> put(k, v.longOrNull)
                            v is JsonPrimitive && v.doubleOrNull != null -> put(k, v.doubleOrNull)
                            v is JsonPrimitive -> put(k, v.content)
                            v is JsonObject || v is JsonArray -> put(k, v.toString())
                        }
                    }
                }
                if (VyomCommandRegistry.isSensitiveAction(action) && !confirmed) {
                    val promptDesc = VyomCommandRegistry.buildConfirmation(action, paramsObj)?.message
                        ?: "Please confirm before running $action on PC."
                    return JsonObject(
                        mapOf(
                            "ok" to JsonPrimitive(false),
                            "httpCode" to JsonPrimitive(0),
                            "error" to JsonPrimitive("confirmation_required"),
                            "summary" to JsonPrimitive("Confirmation required: $promptDesc"),
                        ),
                    )
                }
                onToolStatus("Sending PC command: $action…")
                val res = onControlPc(action, paramsObj)
                JsonObject(
                    mapOf(
                        "ok" to JsonPrimitive(res.ok),
                        "httpCode" to JsonPrimitive(res.httpCode),
                        "error" to JsonPrimitive(res.errorCode.orEmpty()),
                        "summary" to JsonPrimitive(res.summary),
                        "result" to JsonPrimitive(res.resultJson.take(2000)),
                    ),
                )
            }

            else -> JsonObject(
                mapOf("ok" to JsonPrimitive(false), "error" to JsonPrimitive("Unknown tool: ${call.name}")),
            )
        }
    }

    private fun JsonElement.asString(): String = when (this) {
        is JsonNull -> ""
        is JsonPrimitive -> content
        else -> toString()
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }
}
