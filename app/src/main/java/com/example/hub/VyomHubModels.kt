package com.example.hub

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

object VyomHubConfig {
    const val BASE_HTTP_URL = "https://vyom-hub.nexoverse.workers.dev"
    const val BASE_WS_URL = "wss://vyom-hub.nexoverse.workers.dev/ws"
    const val DEVICE_ID = "mobile"
    const val TARGET_PC = "pc"
    const val DEFAULT_CONTEXT_LIMIT = 20
    const val WS_PING_INTERVAL_MS = 25_000L
    const val WS_RECONNECT_DELAY_MS = 5_000L

    val SAFE_PC_ACTIONS: Set<String> = setOf(
        "get_system_status",
        "toggle_trinetra",
        "lock_pc",
        "open_app",
        "open_url",
        "mute_volume",
    )

    const val CONTROL_PC_TOOL_NAME = "control_pc"

    const val CONTROL_PC_TOOL_DESCRIPTION =
        "Controls or queries the user's connected Windows PC running VYOM via vyom-hub. " +
            "Supported safe actions: " +
            "get_system_status (returns CPU, RAM, and storage stats), " +
            "toggle_trinetra (toggles the PC HUD red Trinetra mode), " +
            "lock_pc (locks the Windows workstation), " +
            "open_app (requires params: { name: string }), " +
            "open_url (requires params: { url: string } with http or https scheme), " +
            "mute_volume (toggles PC mute)."
}

data class VyomHubMessage(
    val id: String = "",
    val role: String,
    val content: String,
    val device: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class VyomHubContextSnapshot(
    val messages: List<VyomHubMessage> = emptyList(),
    val memories: List<String> = emptyList(),
    val pcOnline: Boolean = false,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
)

data class VyomHubCommandPacket(
    val id: String,
    val from: String,
    val to: String,
    val action: String,
    val params: Map<String, Any?> = emptyMap(),
)

data class VyomHubState(
    val configured: Boolean = false,
    val pcOnline: Boolean = false,
    val wsConnected: Boolean = false,
    val lastSyncMillis: Long = 0L,
    val lastError: String = "",
    val sharedMemoryCount: Int = 0,
    val sharedMessageCount: Int = 0,
)

sealed interface VyomHubWsEvent {
    data class ChatMessage(val message: VyomHubMessage) : VyomHubWsEvent
    data class MobileCommand(val command: VyomHubCommandPacket) : VyomHubWsEvent
    data class PcPresence(val online: Boolean) : VyomHubWsEvent
    data class CommandResult(val id: String, val ok: Boolean, val summary: String) : VyomHubWsEvent
    data object Pong : VyomHubWsEvent
    data class Unknown(val type: String) : VyomHubWsEvent
}

object VyomHubProtocol {

    fun isSafePcAction(action: String): Boolean =
        action.trim().lowercase(Locale.US) in VyomHubConfig.SAFE_PC_ACTIONS

    fun validatePcCommand(action: String, params: Map<String, Any?>): Pair<Boolean, String?> {
        val cleanAction = action.trim().lowercase(Locale.US)
        if (cleanAction !in VyomHubConfig.SAFE_PC_ACTIONS) {
            return false to "Unsupported PC action '$action'. Allowed: ${VyomHubConfig.SAFE_PC_ACTIONS.joinToString(", ")}."
        }
        when (cleanAction) {
            "open_app" -> {
                val name = params["name"]?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    return false to "open_app requires params.name."
                }
                if (name.length > 120) {
                    return false to "App name is too long."
                }
            }
            "open_url" -> {
                val rawUrl = params["url"]?.toString()?.trim().orEmpty()
                if (rawUrl.isEmpty()) {
                    return false to "open_url requires params.url."
                }
                val parsed = runCatching { URI(rawUrl) }.getOrNull()
                val scheme = parsed?.scheme?.lowercase(Locale.US).orEmpty()
                if (scheme != "http" && scheme != "https") {
                    return false to "open_url only allows http:// or https:// URLs."
                }
                if (parsed?.host.isNullOrBlank()) {
                    return false to "open_url requires a valid host."
                }
            }
        }
        return true to null
    }

    fun buildPostMessageJson(
        role: String,
        content: String,
        device: String = VyomHubConfig.DEVICE_ID,
    ): String {
        val safeRole = when (role.trim().lowercase(Locale.US)) {
            "user" -> "user"
            "assistant", "model", "vyom" -> "assistant"
            "system" -> "system"
            else -> "user"
        }
        return JSONObject()
            .put("role", safeRole)
            .put("content", content.trim().take(4_000))
            .put("device", device)
            .toString()
    }

    fun buildCommandJson(
        action: String,
        params: Map<String, Any?> = emptyMap(),
        from: String = VyomHubConfig.DEVICE_ID,
        to: String = VyomHubConfig.TARGET_PC,
    ): String {
        val paramsJson = JSONObject()
        params.forEach { (key, value) ->
            if (key.isNotBlank() && value != null) {
                paramsJson.put(key, toJsonValue(value))
            }
        }
        return JSONObject()
            .put("from", from)
            .put("to", to)
            .put("action", action.trim().lowercase(Locale.US))
            .put("params", paramsJson)
            .toString()
    }

    fun buildCommandResultJson(
        commandId: String,
        to: String,
        ok: Boolean,
        result: String = "",
        error: String = "",
    ): String {
        return JSONObject().apply {
            put("type", "command_result")
            if (commandId.isNotBlank()) put("id", commandId)
            put("from", VyomHubConfig.DEVICE_ID)
            put("to", to.ifBlank { VyomHubConfig.TARGET_PC })
            put("ok", ok)
            if (result.isNotBlank()) put("result", result.take(500))
            if (error.isNotBlank()) put("error", error.take(300))
        }.toString()
    }

    fun buildPingJson(): String = JSONObject().put("type", "ping").toString()

    fun parseContextJson(rawJson: String): VyomHubContextSnapshot {
        val root = JSONObject(rawJson)
        val messages = mutableListOf<VyomHubMessage>()
        val msgArr = root.optJSONArray("messages")
            ?: root.optJSONObject("data")?.optJSONArray("messages")
        if (msgArr != null) {
            for (i in 0 until msgArr.length()) {
                val obj = msgArr.optJSONObject(i) ?: continue
                val content = obj.optString("content", obj.optString("text", "")).trim()
                if (content.isEmpty()) continue
                val role = obj.optString("role", "user").trim().ifEmpty { "user" }
                val device = obj.optString("device", obj.optString("source", "")).trim()
                val id = obj.optString("id", "").trim()
                val ts = parseTimestamp(obj)
                messages.add(
                    VyomHubMessage(
                        id = id,
                        role = role,
                        content = content.take(1_500),
                        device = device,
                        timestampMillis = ts,
                    ),
                )
            }
        }

        val memories = mutableListOf<String>()
        val memArr = root.optJSONArray("memories")
            ?: root.optJSONObject("data")?.optJSONArray("memories")
        if (memArr != null) {
            for (i in 0 until memArr.length()) {
                val item = memArr.opt(i)
                val text = when (item) {
                    is String -> item.trim()
                    is JSONObject -> item.optString(
                        "content",
                        item.optString("text", item.optString("fact", item.optString("memory", ""))),
                    ).trim()
                    else -> ""
                }
                if (text.isNotEmpty()) {
                    memories.add(text.take(300))
                }
            }
        }

        val pcOnline = extractPcOnline(root)
        return VyomHubContextSnapshot(
            messages = messages,
            memories = memories,
            pcOnline = pcOnline,
        )
    }

    fun parseIncomingWsFrame(raw: String): VyomHubWsEvent {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return VyomHubWsEvent.Unknown("")
        val root = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return VyomHubWsEvent.Unknown("non_json")
        val type = root.optString("type", "").trim().lowercase(Locale.US)

        if (type == "pong" || type == "heartbeat_ack") {
            return VyomHubWsEvent.Pong
        }

        if (type == "command_result") {
            val id = root.optString("id", "").trim()
            val ok = root.optBoolean("ok", !root.has("error"))
            val summary = root.optString(
                "result",
                root.optString("message", root.optString("error", "")),
            ).trim()
            return VyomHubWsEvent.CommandResult(id = id, ok = ok, summary = summary)
        }

        if (type == "presence" || type == "status" || type == "device_status" || type == "hello") {
            if (hasExplicitPcStatus(root)) {
                return VyomHubWsEvent.PcPresence(extractPcOnline(root))
            }
            val device = root.optString("device", "").trim().lowercase(Locale.US)
            if (device == VyomHubConfig.TARGET_PC) {
                val online = root.optBoolean(
                    "online",
                    root.optString("status", "").equals("online", ignoreCase = true),
                )
                return VyomHubWsEvent.PcPresence(online)
            }
        }

        if (type == "command") {
            val payload = root.optJSONObject("command") ?: root
            val to = payload.optString("to", root.optString("to", "")).trim().lowercase(Locale.US)
            if (to == VyomHubConfig.DEVICE_ID || to == "all") {
                val id = payload.optString("id", root.optString("id", "")).trim()
                val from = payload.optString("from", root.optString("from", VyomHubConfig.TARGET_PC)).trim()
                val action = payload.optString("action", "").trim().lowercase(Locale.US)
                val params = jsonObjectToMap(payload.optJSONObject("params"))
                if (action.isNotEmpty()) {
                    return VyomHubWsEvent.MobileCommand(
                        VyomHubCommandPacket(
                            id = id,
                            from = from,
                            to = to,
                            action = action,
                            params = params,
                        ),
                    )
                }
            }
            return VyomHubWsEvent.Unknown("command")
        }

        // Chat message packet from PC (either explicit type="message"/"chat" or bare role+content+device)
        val msgObj = root.optJSONObject("message") ?: root.optJSONObject("data") ?: root
        val device = msgObj.optString("device", root.optString("device", root.optString("from", "")))
            .trim()
            .lowercase(Locale.US)
        val content = msgObj.optString("content", msgObj.optString("text", "")).trim()
        val role = msgObj.optString("role", "user").trim().ifEmpty { "user" }
        val looksLikeMessage = type == "message" || type == "chat" || type == "new_message" ||
            (type.isEmpty() && content.isNotEmpty() && device.isNotEmpty())
        if (looksLikeMessage && content.isNotEmpty() && device == VyomHubConfig.TARGET_PC) {
            return VyomHubWsEvent.ChatMessage(
                VyomHubMessage(
                    id = msgObj.optString("id", root.optString("id", "")).trim(),
                    role = role,
                    content = content.take(1_500),
                    device = device,
                    timestampMillis = parseTimestamp(msgObj),
                ),
            )
        }

        return VyomHubWsEvent.Unknown(type)
    }

    fun formatContextForPrompt(snapshot: VyomHubContextSnapshot): String {
        val sb = StringBuilder()
        sb.append("[VYOM Hub Cross-Device Context | PC Status: ")
        sb.append(if (snapshot.pcOnline) "ONLINE" else "OFFLINE")
        sb.append("]")
        if (snapshot.memories.isNotEmpty()) {
            sb.append(" Shared long-term memories: ")
            sb.append(snapshot.memories.takeLast(12).joinToString("; "))
            sb.append(".")
        }
        if (snapshot.messages.isNotEmpty()) {
            sb.append(" Recent cross-device messages: ")
            val recent = snapshot.messages.takeLast(8).joinToString(" | ") { msg ->
                val src = if (msg.device.isNotBlank()) msg.device.uppercase(Locale.US) else "HUB"
                val who = if (msg.role.equals("user", ignoreCase = true)) "User" else "VYOM"
                "[$src $who]: ${msg.content.take(180)}"
            }
            sb.append(recent)
            sb.append(".")
        }
        return sb.toString()
    }

    fun jsonObjectToMap(obj: JSONObject?): Map<String, Any?> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            map[k] = when (v) {
                JSONObject.NULL -> null
                is JSONObject -> jsonObjectToMap(v)
                is JSONArray -> buildList {
                    for (i in 0 until v.length()) add(v.opt(i))
                }
                else -> v
            }
        }
        return map
    }

    fun formatCommandResponse(rawBody: String, action: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return "Command '$action' sent to PC."
        val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return trimmed.take(600)
        if (json.has("ok") && !json.optBoolean("ok", true)) {
            val err = json.optString("error", json.optString("message", "PC command failed"))
            return "PC command '$action' failed: $err"
        }
        val resultObj = json.opt("result")
        return when (resultObj) {
            is JSONObject -> resultObj.toString().take(800)
            is String -> resultObj.ifBlank { json.optString("message", "Command '$action' executed.") }
            else -> json.optString("message", trimmed).take(800)
        }
    }

    private fun extractPcOnline(root: JSONObject): Boolean {
        if (root.has("pc_online")) return root.optBoolean("pc_online", false)
        if (root.has("pcOnline")) return root.optBoolean("pcOnline", false)
        val data = root.optJSONObject("data")
        if (data != null) {
            if (data.has("pc_online")) return data.optBoolean("pc_online", false)
            if (data.has("pcOnline")) return data.optBoolean("pcOnline", false)
        }
        val devicesObj = root.optJSONObject("devices") ?: data?.optJSONObject("devices")
        if (devicesObj != null) {
            val pcEntry = devicesObj.opt("pc")
            return when (pcEntry) {
                is Boolean -> pcEntry
                is JSONObject -> pcEntry.optBoolean(
                    "online",
                    pcEntry.optString("status", "").equals("online", ignoreCase = true),
                )
                is String -> pcEntry.equals("online", ignoreCase = true)
                else -> false
            }
        }
        val onlineArr = root.optJSONArray("onlineDevices") ?: root.optJSONArray("online_devices")
        if (onlineArr != null) {
            for (i in 0 until onlineArr.length()) {
                if (onlineArr.optString(i, "").equals(VyomHubConfig.TARGET_PC, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
        val deviceList = root.optJSONArray("devices") ?: data?.optJSONArray("devices")
        if (deviceList != null) {
            for (i in 0 until deviceList.length()) {
                val entry = deviceList.opt(i)
                if (entry is String && entry.equals(VyomHubConfig.TARGET_PC, ignoreCase = true)) {
                    return true
                }
                if (entry is JSONObject) {
                    val name = entry.optString("device", entry.optString("id", ""))
                    if (name.equals(VyomHubConfig.TARGET_PC, ignoreCase = true)) {
                        return entry.optBoolean(
                            "online",
                            entry.optString("status", "").equals("online", ignoreCase = true),
                        )
                    }
                }
            }
        }
        return false
    }

    private fun hasExplicitPcStatus(root: JSONObject): Boolean {
        if (root.has("pc_online") || root.has("pcOnline")) return true
        if (root.has("onlineDevices") || root.has("online_devices")) return true
        if (root.has("devices")) return true
        val data = root.optJSONObject("data")
        return data != null && (data.has("pc_online") || data.has("pcOnline") || data.has("devices"))
    }

    private fun parseTimestamp(obj: JSONObject): Long {
        val rawNum = obj.optLong("timestamp", obj.optLong("created_at_ms", 0L))
        if (rawNum > 0L) {
            return if (rawNum < 10_000_000_000L) rawNum * 1_000L else rawNum
        }
        return System.currentTimeMillis()
    }

    private fun toJsonValue(value: Any?): Any {
        return when (value) {
            null -> JSONObject.NULL
            is Boolean, is Int, is Long, is Double, is Float, is String -> value
            is Map<*, *> -> JSONObject().apply {
                value.forEach { (k, v) -> if (k != null) put(k.toString(), toJsonValue(v)) }
            }
            is Collection<*> -> JSONArray().apply {
                value.forEach { put(toJsonValue(it)) }
            }
            else -> value.toString()
        }
    }
}
