package com.example.connectors

import com.example.system.WebhookBridgeEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class McpRpcCallResult(
    val ok: Boolean,
    val outputText: String,
    val errorMessage: String? = null,
    val toolUsed: String = "",
    val serverName: String = "",
)

/**
 * Real Model Context Protocol (MCP) Streamable HTTP / JSON-RPC 2.0 client.
 * Supports `initialize`, `notifications/initialized`, `tools/list`, and `tools/call`,
 * handling both `application/json` and `text/event-stream` (SSE) JSON-RPC envelopes.
 */
object McpClientEngine {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val rpcIdGen = AtomicInteger(1)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    suspend fun initializeAndDiscoverTools(
        config: McpServerConfig,
        authToken: String,
    ): Result<McpServerConfig> = withContext(Dispatchers.IO) {
        val urlValidation = WebhookBridgeEngine.validateUrl(config.endpointUrl)
        if (!urlValidation.valid) {
            return@withContext Result.failure(
                IllegalArgumentException(urlValidation.error ?: "Invalid MCP server URL."),
            )
        }
        val cleanUrl = urlValidation.normalizedUrl

        try {
            val (sessionId, initResultObj) = performInitialize(cleanUrl, config.authHeaderName, authToken)
            val proto = initResultObj.optString("protocolVersion", "2024-11-05")
            val serverInfo = initResultObj.optJSONObject("serverInfo")
            val serverInfoName = listOfNotNull(
                serverInfo?.optString("name")?.takeIf { it.isNotBlank() },
                serverInfo?.optString("version")?.takeIf { it.isNotBlank() },
            ).joinToString(" v")

            // Best-effort initialized notification per MCP spec
            runCatching {
                val notif = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("method", "notifications/initialized")
                postJsonRpc(
                    url = cleanUrl,
                    authHeaderName = config.authHeaderName,
                    authToken = authToken,
                    sessionId = sessionId,
                    payload = notif.toString(),
                )
            }

            val toolsReq = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", rpcIdGen.incrementAndGet())
                .put("method", "tools/list")
                .put("params", JSONObject())

            val (_, toolsEnv) = postJsonRpc(
                url = cleanUrl,
                authHeaderName = config.authHeaderName,
                authToken = authToken,
                sessionId = sessionId,
                payload = toolsReq.toString(),
            )
            toolsEnv.optJSONObject("error")?.let { err ->
                throw IOException("tools/list failed: ${err.optString("message", "Unknown MCP error")}")
            }

            val toolsArr = toolsEnv.optJSONObject("result")?.optJSONArray("tools") ?: JSONArray()
            val discovered = buildList {
                for (i in 0 until toolsArr.length()) {
                    val obj = toolsArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty()) continue
                    val desc = obj.optString("description").trim()
                    val schema = obj.optJSONObject("inputSchema")?.toString() ?: "{}"
                    add(
                        McpToolSpec(
                            name = name,
                            description = desc,
                            inputSchemaJson = schema,
                            isLikelyMutating = McpToolSpec.inferMutating(name, desc),
                        ),
                    )
                }
            }

            val updated = config.copy(
                endpointUrl = cleanUrl,
                tools = discovered,
                protocolVersion = proto,
                serverInfoName = serverInfoName.ifBlank { config.name },
                statusMessage = "${discovered.size} tool(s) ready · MCP $proto",
                lastError = null,
                lastCheckedMillis = System.currentTimeMillis(),
            )
            Result.success(updated)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun callTool(
        config: McpServerConfig,
        authToken: String,
        tool: McpToolSpec,
        userPrompt: String,
    ): McpRpcCallResult = withContext(Dispatchers.IO) {
        if (!com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser()) {
            return@withContext McpRpcCallResult(
                ok = false,
                outputText = "",
                errorMessage = "MCP connectors are coming soon.",
                toolUsed = tool.name,
                serverName = config.name,
            )
        }
        val urlValidation = WebhookBridgeEngine.validateUrl(config.endpointUrl)
        if (!urlValidation.valid) {
            return@withContext McpRpcCallResult(
                ok = false,
                outputText = "",
                errorMessage = urlValidation.error ?: "Invalid MCP server URL.",
                toolUsed = tool.name,
                serverName = config.name,
            )
        }
        val cleanUrl = urlValidation.normalizedUrl

        try {
            val (sessionId, _) = performInitialize(cleanUrl, config.authHeaderName, authToken)
            val args = buildToolArguments(tool, userPrompt)
            val callReq = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", rpcIdGen.incrementAndGet())
                .put("method", "tools/call")
                .put(
                    "params",
                    JSONObject()
                        .put("name", tool.name)
                        .put("arguments", args),
                )
            val (_, env) = postJsonRpc(
                url = cleanUrl,
                authHeaderName = config.authHeaderName,
                authToken = authToken,
                sessionId = sessionId,
                payload = callReq.toString(),
            )
            env.optJSONObject("error")?.let { err ->
                return@withContext McpRpcCallResult(
                    ok = false,
                    outputText = "",
                    errorMessage = "MCP error (${tool.name}): ${err.optString("message", "Execution failed")}",
                    toolUsed = tool.name,
                    serverName = config.name,
                )
            }
            val result = env.optJSONObject("result") ?: JSONObject()
            val isError = result.optBoolean("isError", false)
            val formatted = formatToolResult(result).ifBlank {
                result.toString().take(1500)
            }
            if (isError) {
                McpRpcCallResult(
                    ok = false,
                    outputText = formatted,
                    errorMessage = formatted,
                    toolUsed = tool.name,
                    serverName = config.name,
                )
            } else {
                McpRpcCallResult(
                    ok = true,
                    outputText = formatted,
                    toolUsed = tool.name,
                    serverName = config.name,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            McpRpcCallResult(
                ok = false,
                outputText = "",
                errorMessage = e.localizedMessage ?: "Failed to call MCP tool ${tool.name}.",
                toolUsed = tool.name,
                serverName = config.name,
            )
        }
    }

    private fun performInitialize(
        url: String,
        authHeaderName: String,
        authToken: String,
    ): Pair<String?, JSONObject> {
        val initReq = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", rpcIdGen.incrementAndGet())
            .put("method", "initialize")
            .put(
                "params",
                JSONObject()
                    .put("protocolVersion", "2024-11-05")
                    .put("capabilities", JSONObject())
                    .put(
                        "clientInfo",
                        JSONObject()
                            .put("name", "VYOM")
                            .put("version", "1.0.0"),
                    ),
            )
        val (sessionId, envelope) = postJsonRpc(
            url = url,
            authHeaderName = authHeaderName,
            authToken = authToken,
            sessionId = null,
            payload = initReq.toString(),
        )
        envelope.optJSONObject("error")?.let { err ->
            throw IOException("MCP initialize failed: ${err.optString("message", "Unknown error")}")
        }
        val res = envelope.optJSONObject("result") ?: JSONObject()
        return sessionId to res
    }

    private fun postJsonRpc(
        url: String,
        authHeaderName: String,
        authToken: String,
        sessionId: String?,
        payload: String,
    ): Pair<String?, JSONObject> {
        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/json, text/event-stream")
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toRequestBody(JSON_MEDIA))

        val cleanToken = authToken.trim()
        if (cleanToken.isNotEmpty()) {
            val headerName = authHeaderName.trim().ifBlank { "Authorization" }
            val headerVal = if (headerName.equals("Authorization", ignoreCase = true) &&
                !cleanToken.startsWith("Bearer ", ignoreCase = true) &&
                !cleanToken.startsWith("Basic ", ignoreCase = true)
            ) {
                "Bearer $cleanToken"
            } else {
                cleanToken
            }
            reqBuilder.addHeader(headerName, headerVal)
        }
        if (!sessionId.isNullOrBlank()) {
            reqBuilder.addHeader("Mcp-Session-Id", sessionId)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val returnedSession = resp.header("Mcp-Session-Id") ?: sessionId
            val contentType = resp.header("Content-Type").orEmpty()
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("MCP HTTP ${resp.code}: ${body.take(160)}")
            }
            if (body.isBlank()) {
                return returnedSession to JSONObject()
            }
            val parsed = parseJsonRpcEnvelope(contentType, body)
            return returnedSession to parsed
        }
    }

    internal fun parseJsonRpcEnvelope(contentType: String, rawBody: String): JSONObject {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return JSONObject()
        if (contentType.contains("text/event-stream", ignoreCase = true) ||
            trimmed.startsWith("event:") ||
            trimmed.startsWith("data:")
        ) {
            val dataPayloads = mutableListOf<String>()
            val currentBlock = StringBuilder()
            trimmed.lines().forEach { line ->
                when {
                    line.startsWith("data:") -> {
                        val part = line.removePrefix("data:").trim()
                        if (part != "[DONE]") currentBlock.appendLine(part)
                    }
                    line.isBlank() && currentBlock.isNotEmpty() -> {
                        dataPayloads.add(currentBlock.toString().trim())
                        currentBlock.setLength(0)
                    }
                }
            }
            if (currentBlock.isNotEmpty()) {
                dataPayloads.add(currentBlock.toString().trim())
            }
            for (candidate in dataPayloads.asReversed()) {
                val parsed = runCatching { JSONObject(candidate) }.getOrNull()
                if (parsed != null && (parsed.has("result") || parsed.has("error") || parsed.has("id"))) {
                    return parsed
                }
            }
        }
        return JSONObject(trimmed)
    }

    internal fun buildToolArguments(tool: McpToolSpec, userPrompt: String): JSONObject {
        val cleanPrompt = userPrompt
            .replace(Regex("""(?i)@(?:mcp|[a-z0-9_-]+)"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { userPrompt.trim() }

        val out = JSONObject()
        val schemaObj = runCatching { JSONObject(tool.inputSchemaJson) }.getOrNull()
        val props = schemaObj?.optJSONObject("properties") ?: return out.put("query", cleanPrompt)

        val preferredKeys = listOf("query", "q", "search", "text", "message", "input", "prompt", "title", "path", "url", "name")
        val propNames = buildList {
            val it = props.keys()
            while (it.hasNext()) add(it.next())
        }
        val targetKey = preferredKeys.firstOrNull { k ->
            propNames.any { it.equals(k, ignoreCase = true) }
        }?.let { match -> propNames.first { it.equals(match, ignoreCase = true) } }
            ?: propNames.firstOrNull { props.optJSONObject(it)?.optString("type") == "string" }

        if (targetKey != null) {
            out.put(targetKey, cleanPrompt)
        }
        return out
    }

    internal fun formatToolResult(result: JSONObject): String {
        val contentArr = result.optJSONArray("content")
        if (contentArr == null || contentArr.length() == 0) {
            return result.optString("text").trim()
        }
        val parts = mutableListOf<String>()
        for (i in 0 until contentArr.length()) {
            val item = contentArr.optJSONObject(i) ?: continue
            when (item.optString("type")) {
                "text" -> item.optString("text").trim().takeIf { it.isNotEmpty() }?.let { parts.add(it) }
                "resource" -> {
                    val res = item.optJSONObject("resource")
                    val text = res?.optString("text").orEmpty().ifBlank { res?.optString("uri").orEmpty() }
                    if (text.isNotBlank()) parts.add(text)
                }
                else -> item.optString("text").trim().takeIf { it.isNotEmpty() }?.let { parts.add(it) }
            }
        }
        return parts.joinToString("\n").trim().take(3000)
    }
}
