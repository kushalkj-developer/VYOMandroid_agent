package com.example.connectors

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class McpToolSpec(
    val name: String,
    val description: String = "",
    val inputSchemaJson: String = "{}",
    val isLikelyMutating: Boolean = false,
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("inputSchemaJson", inputSchemaJson)
        put("isLikelyMutating", isLikelyMutating)
    }

    companion object {
        private val MUTATING_VERBS = Regex(
            """(?i)\b(send|post|create|add|write|append|update|edit|delete|remove|drop|pay|transfer|charge|execute|run|book|cancel|publish|deploy)\b""",
        )

        fun inferMutating(name: String, description: String): Boolean =
            MUTATING_VERBS.containsMatchIn("$name $description")

        fun fromJsonObject(obj: JSONObject?): McpToolSpec? {
            if (obj == null) return null
            val n = obj.optString("name").trim()
            if (n.isEmpty()) return null
            val desc = obj.optString("description").trim()
            val schema = obj.optString("inputSchemaJson").ifBlank { "{}" }
            val mut = if (obj.has("isLikelyMutating")) {
                obj.optBoolean("isLikelyMutating", false)
            } else {
                inferMutating(n, desc)
            }
            return McpToolSpec(
                name = n,
                description = desc,
                inputSchemaJson = schema,
                isLikelyMutating = mut,
            )
        }
    }
}

data class McpServerConfig(
    val id: String = "mcp_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val endpointUrl: String,
    val enabled: Boolean = true,
    val authHeaderName: String = "Authorization",
    val hasAuthToken: Boolean = false,
    val tools: List<McpToolSpec> = emptyList(),
    val protocolVersion: String = "",
    val serverInfoName: String = "",
    val statusMessage: String = "",
    val lastError: String? = null,
    val lastCheckedMillis: Long = 0L,
) {
    val isActiveForAi: Boolean
        get() = enabled && tools.isNotEmpty() && lastError.isNullOrBlank()

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("endpointUrl", endpointUrl)
        put("enabled", enabled)
        put("authHeaderName", authHeaderName)
        put("hasAuthToken", hasAuthToken)
        put("tools", JSONArray(tools.map { it.toJsonObject() }))
        put("protocolVersion", protocolVersion)
        put("serverInfoName", serverInfoName)
        put("statusMessage", statusMessage)
        put("lastError", lastError ?: "")
        put("lastCheckedMillis", lastCheckedMillis)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): McpServerConfig? {
            if (obj == null) return null
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val endpoint = obj.optString("endpointUrl").trim()
            if (id.isEmpty() || name.isEmpty() || endpoint.isEmpty()) return null
            val arr = obj.optJSONArray("tools")
            val tools = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        McpToolSpec.fromJsonObject(arr.optJSONObject(i))?.let { add(it) }
                    }
                }
            }
            val err = obj.optString("lastError").trim().ifBlank { null }
            return McpServerConfig(
                id = id,
                name = name,
                endpointUrl = endpoint,
                enabled = obj.optBoolean("enabled", true),
                authHeaderName = obj.optString("authHeaderName").ifBlank { "Authorization" },
                hasAuthToken = obj.optBoolean("hasAuthToken", false),
                tools = tools,
                protocolVersion = obj.optString("protocolVersion"),
                serverInfoName = obj.optString("serverInfoName"),
                statusMessage = obj.optString("statusMessage"),
                lastError = err,
                lastCheckedMillis = obj.optLong("lastCheckedMillis", 0L),
            )
        }
    }
}

class McpPreferenceStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadServers(): List<McpServerConfig> {
        val raw = prefs.getString(KEY_SERVERS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    McpServerConfig.fromJsonObject(arr.optJSONObject(i))?.let { item ->
                        val hasSecret = getAuthToken(item.id).isNotBlank()
                        add(item.copy(hasAuthToken = item.hasAuthToken || hasSecret))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upsertServer(config: McpServerConfig, authToken: String? = null) {
        val list = loadServers().filterNot { it.id == config.id }.toMutableList()
        val finalHasToken = when {
            authToken != null -> authToken.isNotBlank()
            else -> config.hasAuthToken || getAuthToken(config.id).isNotBlank()
        }
        list.add(0, config.copy(hasAuthToken = finalHasToken))
        saveServersList(list)
        if (authToken != null) {
            saveAuthToken(config.id, authToken)
        }
    }

    fun setEnabled(serverId: String, enabled: Boolean) {
        val updated = loadServers().map {
            if (it.id == serverId) it.copy(enabled = enabled) else it
        }
        saveServersList(updated)
    }

    fun removeServer(serverId: String) {
        val remaining = loadServers().filterNot { it.id == serverId }
        saveServersList(remaining)
        prefs.edit()
            .remove("enc_secret_$serverId")
            .remove("secret_$serverId")
            .apply()
    }

    fun saveAuthToken(serverId: String, rawToken: String) {
        val clean = rawToken.trim()
        val editor = prefs.edit()
        if (clean.isEmpty()) {
            editor.remove("enc_secret_$serverId")
            editor.remove("secret_$serverId")
        } else {
            val sealed = AppConnectorsPreferenceStore.encryptString(clean)
            if (sealed != null) {
                editor.putString("enc_secret_$serverId", sealed)
                editor.remove("secret_$serverId")
            }
        }
        editor.apply()
    }

    fun getAuthToken(serverId: String): String {
        val sealed = prefs.getString("enc_secret_$serverId", null)
        if (!sealed.isNullOrBlank()) {
            AppConnectorsPreferenceStore.decryptString(sealed)?.let { return it }
        }
        val legacy = prefs.getString("secret_$serverId", null).orEmpty()
        if (legacy.isNotBlank()) {
            saveAuthToken(serverId, legacy)
        }
        return legacy
    }

    private fun saveServersList(servers: List<McpServerConfig>) {
        val arr = JSONArray(servers.map { it.toJsonObject() })
        prefs.edit().putString(KEY_SERVERS_JSON, arr.toString()).apply()
    }

    companion object {
        const val PREFS_NAME = "vyom_mcp_connectors_prefs"
        private const val KEY_SERVERS_JSON = "mcp_servers_json_v1"

        fun findMentionedServer(query: String, servers: List<McpServerConfig>): Pair<McpServerConfig, McpToolSpec?>? {
            if (servers.isEmpty()) return null
            val lower = query.lowercase(Locale.US)
            val explicit = servers.firstOrNull { srv ->
                val n = srv.name.lowercase(Locale.US)
                n.isNotBlank() && (
                    lower.contains("@${n.replace(" ", "")}") ||
                        lower.contains("mcp:$n") ||
                        Regex("""\b${Regex.escape(n)}\b""").containsMatchIn(lower)
                    )
            }
            if (explicit != null) {
                val matchedTool = bestToolInServer(query, explicit)
                return explicit to matchedTool
            }
            if (lower.startsWith("@mcp") || Regex("""\bmcp\b""").containsMatchIn(lower)) {
                val firstActive = servers.firstOrNull { it.enabled && it.tools.isNotEmpty() } ?: servers.first()
                return firstActive to bestToolInServer(query, firstActive)
            }
            // Check exact tool name mention across enabled servers
            servers.filter { it.enabled }.forEach { srv ->
                srv.tools.forEach { tool ->
                    val normalized = tool.name.lowercase(Locale.US).replace('_', ' ')
                    if (lower.contains(tool.name.lowercase(Locale.US)) ||
                        (normalized.length >= 4 && lower.contains(normalized))
                    ) {
                        return srv to tool
                    }
                }
            }
            return null
        }

        fun bestToolInServer(query: String, server: McpServerConfig): McpToolSpec? {
            if (server.tools.isEmpty()) return null
            val tokens = query.lowercase(Locale.US)
                .split(Regex("""[^a-z0-9_]+"""))
                .filter { it.length >= 3 }
                .toSet()
            return server.tools.maxByOrNull { tool ->
                val hay = "${tool.name} ${tool.description}".lowercase(Locale.US)
                var score = tokens.count { hay.contains(it) }
                if (query.lowercase(Locale.US).contains(tool.name.lowercase(Locale.US))) score += 5
                score
            } ?: server.tools.first()
        }
    }
}
