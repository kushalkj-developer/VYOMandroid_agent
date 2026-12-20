package com.example.system

import org.json.JSONArray
import org.json.JSONObject

/**
 * Schema marker matching Android 16+ AppFunctions discovery conventions so
 * Z.I.O productivity actions can be inspected as structured JSON tools and invoked
 * via Android AppFunctions / Intents / Broadcast bridges.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class ZioAppFunctionDeclaration(
    val id: String,
    val displayName: String,
    val description: String,
    val android16SchemaVersion: String = "1.0",
)

data class AppFunctionParamSchema(
    val name: String,
    val type: String,
    val required: Boolean,
    val description: String,
)

data class AppFunctionSchema(
    val id: String,
    val displayName: String,
    val description: String,
    val parameters: List<AppFunctionParamSchema>,
) {
    fun toJsonObject(): JSONObject {
        val props = JSONObject()
        val req = JSONArray()
        parameters.forEach { p ->
            props.put(
                p.name,
                JSONObject().apply {
                    put("type", p.type)
                    put("description", p.description)
                },
            )
            if (p.required) req.put(p.name)
        }
        return JSONObject().apply {
            put("id", id)
            put("name", displayName)
            put("description", description)
            put(
                "inputSchema",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", props)
                    put("required", req)
                },
            )
        }
    }
}

data class AppFunctionCallResult(
    val ok: Boolean,
    val functionId: String,
    val message: String,
    val dataJson: String = "{}",
)

interface ZioAppFunctionHost {
    fun onCreateNote(text: String): AppFunctionCallResult
    fun onAddTask(title: String, kind: String = "TASK"): AppFunctionCallResult
    fun onListTasks(): AppFunctionCallResult
    fun onRunCustomRoutine(routineNameOrId: String): AppFunctionCallResult
    fun onToggleWhisperMode(enabled: Boolean?): AppFunctionCallResult
}

/**
 * Android AppFunctions & Agent Tool Registry exposing Z.I.O's core productivity
 * tools (`createNote`, `addTask`, `listTasks`, `runCustomRoutine`, `toggleWhisperMode`)
 * with structured JSON schemas and a direct invocation bridge.
 */
object ZioAppFunctionRegistry {

    const val ACTION_RUN_APP_FUNCTION = "com.example.ACTION_RUN_APP_FUNCTION"
    const val EXTRA_FUNCTION_ID = "extra_function_id"
    const val EXTRA_PARAMS_JSON = "extra_params_json"

    @Volatile
    private var host: ZioAppFunctionHost? = null

    private val schemas: List<AppFunctionSchema> = listOf(
        AppFunctionSchema(
            id = "zio.createNote",
            displayName = "createNote",
            description = "Saves a persistent personal memory note in Z.I.O's Memory Vault.",
            parameters = listOf(
                AppFunctionParamSchema("text", "string", true, "Content of the note or fact to remember."),
            ),
        ),
        AppFunctionSchema(
            id = "zio.addTask",
            displayName = "addTask",
            description = "Adds a task or reminder to Z.I.O's local task list.",
            parameters = listOf(
                AppFunctionParamSchema("title", "string", true, "Short task or reminder description."),
                AppFunctionParamSchema("kind", "string", false, "Optional kind: TASK or REMINDER."),
            ),
        ),
        AppFunctionSchema(
            id = "zio.listTasks",
            displayName = "listTasks",
            description = "Lists open and completed tasks stored in Z.I.O.",
            parameters = emptyList(),
        ),
        AppFunctionSchema(
            id = "zio.runCustomRoutine",
            displayName = "runCustomRoutine",
            description = "Executes a configured Z.I.O custom routine by name or ID.",
            parameters = listOf(
                AppFunctionParamSchema("routine", "string", true, "Routine name, trigger phrase, or ID."),
            ),
        ),
        AppFunctionSchema(
            id = "zio.toggleWhisperMode",
            displayName = "toggleWhisperMode",
            description = "Toggles or sets Z.I.O Whisper Voice Mode for discreet low-volume output.",
            parameters = listOf(
                AppFunctionParamSchema("enabled", "boolean", false, "True to enable, false to disable, omit to toggle."),
            ),
        ),
    )

    fun registerHost(target: ZioAppFunctionHost) {
        host = target
    }

    fun unregisterHost(target: ZioAppFunctionHost) {
        if (host === target) host = null
    }

    fun getSchemas(): List<AppFunctionSchema> = schemas

    fun toJsonSchemaDocument(): String {
        val array = JSONArray()
        schemas.forEach { array.put(it.toJsonObject()) }
        return JSONObject().apply {
            put("namespace", "com.example.zio")
            put("schemaVersion", "android-16-appfunctions-1.0")
            put("functions", array)
        }.toString(2)
    }

    @ZioAppFunctionDeclaration(
        id = "zio.createNote",
        displayName = "createNote",
        description = "Saves a persistent personal memory note in Z.I.O.",
    )
    fun createNote(text: String): AppFunctionCallResult {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return AppFunctionCallResult(false, "zio.createNote", "Note text cannot be empty.")
        }
        return host?.onCreateNote(clean)
            ?: AppFunctionCallResult(false, "zio.createNote", "Z.I.O host is not active yet.")
    }

    @ZioAppFunctionDeclaration(
        id = "zio.addTask",
        displayName = "addTask",
        description = "Creates a new Z.I.O task or reminder.",
    )
    fun addTask(title: String, kind: String = "TASK"): AppFunctionCallResult {
        val clean = title.trim()
        if (clean.isEmpty()) {
            return AppFunctionCallResult(false, "zio.addTask", "Task title cannot be empty.")
        }
        return host?.onAddTask(clean, kind.trim().ifEmpty { "TASK" })
            ?: AppFunctionCallResult(false, "zio.addTask", "Z.I.O host is not active yet.")
    }

    @ZioAppFunctionDeclaration(
        id = "zio.listTasks",
        displayName = "listTasks",
        description = "Returns Z.I.O's saved tasks as structured JSON.",
    )
    fun listTasks(): AppFunctionCallResult {
        return host?.onListTasks()
            ?: AppFunctionCallResult(false, "zio.listTasks", "Z.I.O host is not active yet.")
    }

    @ZioAppFunctionDeclaration(
        id = "zio.runCustomRoutine",
        displayName = "runCustomRoutine",
        description = "Runs a custom Z.I.O routine by ID, title, or trigger phrase.",
    )
    fun runCustomRoutine(routine: String): AppFunctionCallResult {
        val clean = routine.trim()
        if (clean.isEmpty()) {
            return AppFunctionCallResult(false, "zio.runCustomRoutine", "Routine identifier is required.")
        }
        return host?.onRunCustomRoutine(clean)
            ?: AppFunctionCallResult(false, "zio.runCustomRoutine", "Z.I.O host is not active yet.")
    }

    @ZioAppFunctionDeclaration(
        id = "zio.toggleWhisperMode",
        displayName = "toggleWhisperMode",
        description = "Enables, disables, or toggles Z.I.O Whisper Mode.",
    )
    fun toggleWhisperMode(enabled: Boolean? = null): AppFunctionCallResult {
        return host?.onToggleWhisperMode(enabled)
            ?: AppFunctionCallResult(false, "zio.toggleWhisperMode", "Z.I.O host is not active yet.")
    }

    fun invoke(functionId: String, params: Map<String, String> = emptyMap()): AppFunctionCallResult {
        return when (functionId.trim()) {
            "zio.createNote", "createNote" -> createNote(params["text"].orEmpty())
            "zio.addTask", "addTask" -> addTask(
                title = params["title"].orEmpty(),
                kind = params["kind"].orEmpty().ifEmpty { "TASK" },
            )
            "zio.listTasks", "listTasks" -> listTasks()
            "zio.runCustomRoutine", "runCustomRoutine" -> runCustomRoutine(
                routine = params["routine"].orEmpty().ifEmpty { params["id"].orEmpty() },
            )
            "zio.toggleWhisperMode", "toggleWhisperMode" -> {
                val raw = params["enabled"]?.trim()?.lowercase()
                val explicit = when (raw) {
                    "true", "1", "yes", "on" -> true
                    "false", "0", "no", "off" -> false
                    else -> null
                }
                toggleWhisperMode(explicit)
            }
            else -> AppFunctionCallResult(false, functionId, "Unknown AppFunction: $functionId")
        }
    }

    fun invokeFromJson(functionId: String, paramsJson: String?): AppFunctionCallResult {
        val map = mutableMapOf<String, String>()
        if (!paramsJson.isNullOrBlank()) {
            try {
                val obj = JSONObject(paramsJson)
                obj.keys().forEach { key ->
                    map[key] = obj.optString(key, "")
                }
            } catch (_: Exception) {
            }
        }
        return invoke(functionId, map)
    }
}
