package com.example.hub

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.min

private const val TAG = "VyomHubClient"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Full HTTP + WebSocket client for the vyom-hub Cloudflare Worker backend.
 * - GET /health is public
 * - All other HTTP calls send Authorization: Bearer <VYOM_SECRET>
 * - WS connects to wss://<host>/ws?device=mobile&token=<VYOM_SECRET>
 * - Sends {"type":"ping"} every 25s and auto-reconnects with exponential backoff
 */
class VyomHubClient(
    private val scope: CoroutineScope,
    private val baseUrlProvider: () -> String,
    private val secretProvider: () -> String?,
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val wsClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // keep WS open indefinitely
        .pingInterval(0, TimeUnit.MILLISECONDS) // app sends JSON {"type":"ping"} every 25s
        .retryOnConnectionFailure(true)
        .build()

    private val _events = MutableSharedFlow<VyomSocketEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<VyomSocketEvent> = _events.asSharedFlow()

    @Volatile
    private var activeWebSocket: WebSocket? = null
    @Volatile
    private var intentionallyDisconnected: Boolean = true
    @Volatile
    private var reconnectAttempt: Int = 0
    @Volatile
    private var connectionGeneration: Int = 0

    private var pingJob: Job? = null
    private var reconnectJob: Job? = null

    private fun normalizeBaseUrl(raw: String): String {
        val cleaned = VyomSecretStore.normalizeUrl(raw)
        if (cleaned.isEmpty()) return ""
        if (!VyomSecretStore.isValidBaseUrl(cleaned) || VyomSecretStore.isPlaceholderUrl(cleaned)) return ""
        return cleaned
    }

    private fun cleanBaseUrl(): String = normalizeBaseUrl(baseUrlProvider())

    fun isSocketActive(): Boolean = activeWebSocket != null

    fun buildWebSocketUrl(baseUrl: String, secret: String): String {
        val cleaned = normalizeBaseUrl(baseUrl)
        if (cleaned.isEmpty()) return ""
        val wsBase = when {
            cleaned.startsWith("https://") -> "wss://" + cleaned.removePrefix("https://")
            cleaned.startsWith("http://") -> "ws://" + cleaned.removePrefix("http://")
            else -> return ""
        }.trimEnd('/')
        val encodedToken = URLEncoder.encode(secret.trim(), "UTF-8").replace("+", "%20")
        return "$wsBase/ws?device=${VyomHubDefaults.DEVICE_ID}&token=$encodedToken"
    }

    // region HTTP Endpoints

    /** 1. GET /health (optionally attaches Bearer secret for connection test probe) */
    suspend fun fetchHealth(
        sendSecret: Boolean = false,
        timeoutMs: Long? = null,
    ): VyomHealthStatus = withContext(Dispatchers.IO) {
        val baseUrl = cleanBaseUrl()
        if (baseUrl.isEmpty()) {
            return@withContext VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = "Worker Base URL is not set. Enter your PC Hub URL in Settings.",
                errorKind = VyomHealthErrorKind.MISSING_URL,
            )
        }
        val url = "$baseUrl/health"
        try {
            val reqBuilder = Request.Builder().url(url).get()
            if (sendSecret) {
                val secret = secretProvider()?.trim().orEmpty()
                if (secret.isNotEmpty()) {
                    reqBuilder.addHeader("Authorization", "Bearer $secret")
                }
            }
            val request = reqBuilder.build()
            val callClient = if (timeoutMs != null && timeoutMs > 0L) {
                httpClient.newBuilder()
                    .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .build()
            } else {
                httpClient
            }
            callClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext VyomHealthStatus(
                        ok = false,
                        checkedAtMillis = System.currentTimeMillis(),
                        error = "Unauthorized (HTTP ${resp.code}) — wrong or missing VYOM_SECRET.",
                        errorKind = VyomHealthErrorKind.UNAUTHORIZED,
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext VyomHealthStatus(
                        ok = false,
                        checkedAtMillis = System.currentTimeMillis(),
                        error = "HTTP ${resp.code}: ${redactSecrets(body.take(160))}",
                        errorKind = VyomHealthErrorKind.HTTP_ERROR,
                    )
                }
                val json = if (body.isNotBlank()) JSONObject(body) else JSONObject()
                VyomHealthStatus(
                    ok = json.optBoolean("ok", true),
                    service = json.optString("service", "vyom-hub"),
                    pcOnline = json.optBoolean("pcOnline", false),
                    mobileOnline = json.optBoolean("mobileOnline", false),
                    timestamp = parseTimestampMillis(json.opt("timestamp")),
                    checkedAtMillis = System.currentTimeMillis(),
                    errorKind = VyomHealthErrorKind.NONE,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            Log.w(TAG, "GET /health timed out: ${redactSecrets(e.message.orEmpty())}")
            VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = "Connection timed out while contacting /health.",
                errorKind = VyomHealthErrorKind.TIMEOUT,
            )
        } catch (e: InterruptedIOException) {
            Log.w(TAG, "GET /health interrupted I/O timeout: ${redactSecrets(e.message.orEmpty())}")
            VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = "Connection timed out while contacting /health.",
                errorKind = VyomHealthErrorKind.TIMEOUT,
            )
        } catch (e: UnknownHostException) {
            Log.w(TAG, "GET /health unknown host: ${redactSecrets(e.message.orEmpty())}")
            VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = "Host unreachable: could not resolve ${redactSecrets(e.localizedMessage ?: "hub host")}.",
                errorKind = VyomHealthErrorKind.UNREACHABLE_HOST,
            )
        } catch (e: ConnectException) {
            Log.w(TAG, "GET /health connect failed: ${redactSecrets(e.message.orEmpty())}")
            VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = "Host unreachable: ${redactSecrets(e.localizedMessage ?: "connection refused")}.",
                errorKind = VyomHealthErrorKind.UNREACHABLE_HOST,
            )
        } catch (e: NoRouteToHostException) {
            Log.w(TAG, "GET /health no route to host: ${redactSecrets(e.message.orEmpty())}")
            VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = "Host unreachable: ${redactSecrets(e.localizedMessage ?: "no route to host")}.",
                errorKind = VyomHealthErrorKind.UNREACHABLE_HOST,
            )
        } catch (e: Exception) {
            Log.w(TAG, "GET /health failed: ${redactSecrets(e.message.orEmpty())}")
            VyomHealthStatus(
                ok = false,
                checkedAtMillis = System.currentTimeMillis(),
                error = redactSecrets(e.localizedMessage ?: "Network error"),
                errorKind = VyomHealthErrorKind.NETWORK_ERROR,
            )
        }
    }

    /** 2. GET /context?limit=20 */
    suspend fun fetchContext(limit: Int = VyomHubDefaults.CONTEXT_LIMIT): VyomHttpResult<VyomContextPayload> =
        withContext(Dispatchers.IO) {
            val baseUrl = cleanBaseUrl().takeIf { it.isNotEmpty() }
                ?: return@withContext VyomHttpResult.Error(0, "Worker Base URL is not configured.")
            val secret = secretProvider()?.takeIf { it.isNotBlank() }
                ?: return@withContext VyomHttpResult.Error(401, "VYOM_SECRET is not set.")
            val url = "$baseUrl/context?limit=$limit"
            executeAuthedRequest(Request.Builder().url(url).get(), secret) { body ->
                val json = JSONObject(body)
                val messagesArr = json.optJSONArray("messages") ?: JSONArray()
                val memoriesArr = json.optJSONArray("memories") ?: JSONArray()
                val statusObj = json.optJSONObject("status")

                val messages = parseMessages(messagesArr)
                val memories = parseMemories(memoriesArr)
                val status = if (statusObj != null) {
                    VyomDeviceStatus(
                        pcOnline = statusObj.optBoolean("pcOnline", false),
                        mobileOnline = statusObj.optBoolean("mobileOnline", false),
                        pcLastSeen = statusObj.optString("pcLastSeen", ""),
                        mobileLastSeen = statusObj.optString("mobileLastSeen", ""),
                    )
                } else {
                    VyomDeviceStatus(
                        pcOnline = json.optBoolean("pcOnline", false),
                        mobileOnline = json.optBoolean("mobileOnline", false),
                    )
                }
                VyomContextPayload(messages = messages, memories = memories, status = status)
            }
        }

    /** 3. POST /messages */
    suspend fun postMessage(
        role: String,
        content: String,
        device: String = VyomHubDefaults.DEVICE_ID,
    ): VyomHttpResult<VyomMessage> = withContext(Dispatchers.IO) {
        val baseUrl = cleanBaseUrl().takeIf { it.isNotEmpty() }
            ?: return@withContext VyomHttpResult.Error(0, "Worker Base URL is not configured.")
        val secret = secretProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext VyomHttpResult.Error(401, "VYOM_SECRET is not set.")
        val payload = JSONObject().apply {
            put("role", role)
            put("content", content)
            put("device", device)
        }
        val request = Request.Builder()
            .url("$baseUrl/messages")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        executeAuthedRequest(request, secret) { body ->
            val json = JSONObject(body)
            val msgObj = json.optJSONObject("message") ?: json
            parseSingleMessage(msgObj, fallbackRole = role, fallbackContent = content, fallbackDevice = device)
        }
    }

    /** 4. GET /memories */
    suspend fun fetchMemories(): VyomHttpResult<List<VyomMemory>> = withContext(Dispatchers.IO) {
        val baseUrl = cleanBaseUrl().takeIf { it.isNotEmpty() }
            ?: return@withContext VyomHttpResult.Error(0, "Worker Base URL is not configured.")
        val secret = secretProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext VyomHttpResult.Error(401, "VYOM_SECRET is not set.")
        val request = Request.Builder().url("$baseUrl/memories").get()
        executeAuthedRequest(request, secret) { body ->
            val json = JSONObject(body)
            parseMemories(json.optJSONArray("memories") ?: JSONArray())
        }
    }

    /** 5. POST /memories */
    suspend fun saveMemory(
        key: String? = null,
        content: String,
        source: String = VyomHubDefaults.DEVICE_ID,
    ): VyomHttpResult<VyomMemory> = withContext(Dispatchers.IO) {
        val baseUrl = cleanBaseUrl().takeIf { it.isNotEmpty() }
            ?: return@withContext VyomHttpResult.Error(0, "Worker Base URL is not configured.")
        val secret = secretProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext VyomHttpResult.Error(401, "VYOM_SECRET is not set.")
        val payload = JSONObject().apply {
            if (!key.isNullOrBlank()) put("key", key.trim())
            put("content", content.trim())
            put("source", source)
        }
        val request = Request.Builder()
            .url("$baseUrl/memories")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        executeAuthedRequest(request, secret) { body ->
            val json = JSONObject(body)
            val memObj = json.optJSONObject("memory") ?: json
            parseSingleMemory(memObj, fallbackKey = key.orEmpty(), fallbackContent = content, fallbackSource = source)
        }
    }

    /** 6. DELETE /memories/:idOrKey */
    suspend fun deleteMemory(idOrKey: String): VyomHttpResult<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = cleanBaseUrl().takeIf { it.isNotEmpty() }
            ?: return@withContext VyomHttpResult.Error(0, "Worker Base URL is not configured.")
        val secret = secretProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext VyomHttpResult.Error(401, "VYOM_SECRET is not set.")
        val encoded = URLEncoder.encode(idOrKey.trim(), "UTF-8").replace("+", "%20")
        val request = Request.Builder()
            .url("$baseUrl/memories/$encoded")
            .delete()
        executeAuthedRequest(request, secret) { body ->
            if (body.isBlank()) true else JSONObject(body).optBoolean("ok", true)
        }
    }

    /** 7. POST /command (mobile -> pc) with explicit 401/503/504/200 inspection */
    suspend fun sendPcCommand(
        action: String,
        params: JSONObject = JSONObject(),
    ): VyomCommandResponse = withContext(Dispatchers.IO) {
        val baseUrl = cleanBaseUrl().takeIf { it.isNotEmpty() }
            ?: return@withContext VyomCommandResponse(
                ok = false,
                httpCode = 0,
                errorCode = "missing_url",
                summary = "Worker Base URL is not set. Add it in Settings.",
            )
        val secret = secretProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext VyomCommandResponse(
                ok = false,
                httpCode = 401,
                errorCode = "missing_secret",
                summary = "VYOM_SECRET is not set. Add it in Settings.",
            )
        val payload = JSONObject().apply {
            put("from", VyomHubDefaults.DEVICE_ID)
            put("to", "pc")
            put("action", action)
            put("params", params)
        }
        val request = Request.Builder()
            .url("$baseUrl/command")
            .addHeader("Authorization", "Bearer $secret")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        // Use a slightly longer readTimeout than the worker's 15s command limit so 504 returns cleanly.
        val commandClient = httpClient.newBuilder()
            .readTimeout(22, TimeUnit.SECONDS)
            .build()

        try {
            commandClient.newCall(request).execute().use { resp ->
                val code = resp.code
                val body = resp.body?.string().orEmpty()
                val json = try {
                    if (body.isNotBlank()) JSONObject(body) else JSONObject()
                } catch (_: Exception) {
                    JSONObject()
                }

                when (code) {
                    401 -> VyomCommandResponse(
                        ok = false,
                        httpCode = 401,
                        errorCode = "unauthorized",
                        resultJson = body,
                        summary = "401 Unauthorized — check VYOM_SECRET in Settings.",
                    )
                    503 -> VyomCommandResponse(
                        ok = false,
                        httpCode = 503,
                        errorCode = json.optString("error", "target_device_offline"),
                        resultJson = body,
                        summary = "PC is offline (503 target_device_offline). Launch PC VYOM and try again.",
                    )
                    504 -> VyomCommandResponse(
                        ok = false,
                        httpCode = 504,
                        errorCode = json.optString("error", "command_timeout"),
                        resultJson = body,
                        summary = "PC command timed out after 15s (504 command_timeout).",
                    )
                    in 200..299 -> {
                        val ok = json.optBoolean("ok", true)
                        val resultObj = json.opt("result")
                        val errStr = json.optString("error", "")
                        val summary = if (ok) {
                            summarizeCommandResult(action, resultObj)
                        } else {
                            errStr.ifBlank { "PC reported failure for $action." }
                        }
                        VyomCommandResponse(
                            ok = ok,
                            httpCode = code,
                            errorCode = if (ok) null else errStr.ifBlank { "command_failed" },
                            resultJson = resultObj?.toString() ?: body,
                            summary = summary,
                        )
                    }
                    else -> VyomCommandResponse(
                        ok = false,
                        httpCode = code,
                        errorCode = json.optString("error", "http_$code"),
                        resultJson = body,
                        summary = "HTTP $code: ${json.optString("error", body.take(160))}",
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "POST /command ($action) failed: ${redactSecrets(e.message.orEmpty())}")
            VyomCommandResponse(
                ok = false,
                httpCode = 0,
                errorCode = "network_error",
                summary = redactSecrets(e.localizedMessage ?: "Failed to reach vyom-hub."),
            )
        }
    }

    private fun <T> executeAuthedRequest(
        builder: Request.Builder,
        secret: String,
        parser: (String) -> T,
    ): VyomHttpResult<T> {
        val request = builder
            .addHeader("Authorization", "Bearer $secret")
            .build()
        return try {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) {
                    return VyomHttpResult.Error(
                        code = 401,
                        message = "401 Unauthorized — update VYOM_SECRET in Settings.",
                        isUnauthorized = true,
                    )
                }
                if (!resp.isSuccessful) {
                    val errDetail = try {
                        JSONObject(body).optString("error", body.take(180))
                    } catch (_: Exception) {
                        body.take(180)
                    }
                    return VyomHttpResult.Error(
                        code = resp.code,
                        message = errDetail.ifBlank { "HTTP ${resp.code}" },
                    )
                }
                VyomHttpResult.Success(parser(body))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "HTTP call ${request.url.encodedPath} failed: ${redactSecrets(e.message.orEmpty())}")
            VyomHttpResult.Error(code = 0, message = redactSecrets(e.localizedMessage ?: "Network error"))
        }
    }

    // endregion

    // region WebSocket Protocol

    fun connectWebSocket() {
        val baseUrl = cleanBaseUrl()
        val secret = secretProvider()?.takeIf { it.isNotBlank() }
        if (baseUrl.isEmpty() || secret == null) {
            disconnectWebSocket()
            return
        }
        intentionallyDisconnected = false
        reconnectJob?.cancel()
        openSocket(secret)
    }

    fun disconnectWebSocket() {
        intentionallyDisconnected = true
        connectionGeneration++
        reconnectJob?.cancel()
        pingJob?.cancel()
        activeWebSocket?.close(1000, "client_disconnect")
        activeWebSocket = null
        emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.DISCONNECTED))
    }

    fun sendCommandResult(
        commandId: String,
        ok: Boolean,
        result: JSONObject? = null,
        error: String? = null,
    ): Boolean {
        val ws = activeWebSocket ?: return false
        val payload = JSONObject().apply {
            put("type", "command_result")
            put("commandId", commandId)
            put("ok", ok)
            if (ok) {
                put("result", result ?: JSONObject())
            } else {
                put("error", error ?: "command_failed")
            }
        }
        return ws.send(payload.toString())
    }

    private fun openSocket(secret: String) {
        val gen = ++connectionGeneration
        pingJob?.cancel()
        activeWebSocket?.cancel()
        activeWebSocket = null

        val url = buildWebSocketUrl(cleanBaseUrl(), secret)
        if (url.isEmpty()) {
            intentionallyDisconnected = true
            emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.DISCONNECTED, "Worker Base URL is not set."))
            return
        }
        val request = Request.Builder().url(url).build()

        emitEvent(
            VyomSocketEvent.StateChanged(
                if (reconnectAttempt == 0) VyomSocketState.CONNECTING else VyomSocketState.RECONNECTING,
                if (reconnectAttempt > 0) "Attempt ${reconnectAttempt + 1}" else "",
            ),
        )

        activeWebSocket = wsClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (gen != connectionGeneration) {
                        webSocket.close(1000, "stale")
                        return
                    }
                    reconnectAttempt = 0
                    Log.i(TAG, "WS connected as device=${VyomHubDefaults.DEVICE_ID}")
                    emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.CONNECTED))
                    // Send an immediate ping so the Worker registers live mobile presence right away.
                    webSocket.send("""{"type":"ping"}""")
                    startPingLoop(gen, webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (gen != connectionGeneration) return
                    handleSocketMessage(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (gen != connectionGeneration) return
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (gen != connectionGeneration) return
                    pingJob?.cancel()
                    activeWebSocket = null
                    if (code == 1008 || code == 4401 || reason.contains("401") || reason.contains("unauth", true)) {
                        intentionallyDisconnected = true
                        emitEvent(
                            VyomSocketEvent.StateChanged(
                                VyomSocketState.UNAUTHORIZED,
                                "401 Unauthorized — check VYOM_SECRET.",
                            ),
                        )
                        return
                    }
                    scheduleReconnect(gen, "Closed ($code)")
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (gen != connectionGeneration) return
                    pingJob?.cancel()
                    activeWebSocket = null
                    if (response?.code == 401 || response?.code == 403) {
                        intentionallyDisconnected = true
                        emitEvent(
                            VyomSocketEvent.StateChanged(
                                VyomSocketState.UNAUTHORIZED,
                                "HTTP ${response.code} Unauthorized — update VYOM_SECRET.",
                            ),
                        )
                        return
                    }
                    val safeDetail = redactSecrets(t.message.orEmpty())
                    Log.w(TAG, "WS failure: $safeDetail (code=${response?.code})")
                    scheduleReconnect(gen, redactSecrets(t.localizedMessage ?: "Connection lost"))
                }
            },
        )
    }

    private fun startPingLoop(gen: Int, webSocket: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch(Dispatchers.IO) {
            while (isActive && gen == connectionGeneration) {
                delay(VyomHubDefaults.WS_PING_INTERVAL_MS)
                if (gen != connectionGeneration) break
                val sent = webSocket.send("""{"type":"ping"}""")
                if (!sent) break
            }
        }
    }

    private fun scheduleReconnect(gen: Int, detail: String) {
        if (intentionallyDisconnected || gen != connectionGeneration) {
            emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.DISCONNECTED))
            return
        }
        if (cleanBaseUrl().isEmpty()) {
            emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.DISCONNECTED, "Worker Base URL is not set."))
            return
        }
        val secret = secretProvider()?.takeIf { it.isNotBlank() } ?: run {
            emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.DISCONNECTED))
            return
        }
        val delayMs = min(1000L * (1L shl min(reconnectAttempt, 5)), VyomHubDefaults.MAX_RECONNECT_DELAY_MS)
        reconnectAttempt++
        emitEvent(VyomSocketEvent.StateChanged(VyomSocketState.RECONNECTING, "$detail · retry in ${delayMs / 1000}s"))
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            if (isActive && !intentionallyDisconnected && gen == connectionGeneration) {
                openSocket(secret)
            }
        }
    }

    private fun handleSocketMessage(raw: String) {
        try {
            val json = JSONObject(raw)
            when (json.optString("type", "").lowercase(Locale.US)) {
                "pong" -> {
                    emitEvent(VyomSocketEvent.PongReceived(System.currentTimeMillis()))
                }
                "device_status" -> {
                    val statusObj = json.optJSONObject("status") ?: json
                    val status = VyomDeviceStatus(
                        pcOnline = statusObj.optBoolean("pcOnline", false),
                        mobileOnline = statusObj.optBoolean("mobileOnline", true),
                        pcLastSeen = statusObj.optString("pcLastSeen", ""),
                        mobileLastSeen = statusObj.optString("mobileLastSeen", ""),
                    )
                    emitEvent(VyomSocketEvent.DeviceStatusUpdated(status))
                }
                "new_message" -> {
                    val msgObj = json.optJSONObject("message") ?: json
                    val msg = parseSingleMessage(
                        msgObj,
                        fallbackRole = msgObj.optString("role", "assistant"),
                        fallbackContent = msgObj.optString("content", ""),
                        fallbackDevice = msgObj.optString("device", "pc"),
                    )
                    if (msg.content.isNotBlank()) {
                        emitEvent(VyomSocketEvent.NewMessageReceived(msg))
                    }
                }
                "command" -> {
                    val cmdId = json.optString("commandId")
                        .ifBlank { json.optString("id") }
                    val from = json.optString("from", "pc")
                    val to = json.optString("to", "")
                    val action = json.optString("action", "")
                    val params = json.optJSONObject("params") ?: JSONObject()
                    if (shouldAcceptIncomingCommand(cmdId, action, to)) {
                        emitEvent(VyomSocketEvent.IncomingCommand(cmdId, from, to, action, params))
                    } else {
                        Log.d(TAG, "Ignoring WS command not explicitly targeted to mobile (to='$to', action='$action')")
                    }
                }
                else -> {
                    Log.d(TAG, "Unhandled WS event type=${json.optString("type")}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse WS message", e)
        }
    }

    private fun emitEvent(event: VyomSocketEvent) {
        _events.tryEmit(event)
    }

    fun release() {
        disconnectWebSocket()
        httpClient.dispatcher.executorService.shutdown()
        wsClient.dispatcher.executorService.shutdown()
    }

    // endregion

    // region JSON Parsers

    private fun parseMessages(arr: JSONArray): List<VyomMessage> = buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val msg = parseSingleMessage(obj)
            if (msg.content.isNotBlank()) add(msg)
        }
    }

    private fun parseSingleMessage(
        obj: JSONObject,
        fallbackRole: String = "assistant",
        fallbackContent: String = "",
        fallbackDevice: String = VyomHubDefaults.DEVICE_ID,
    ): VyomMessage {
        val rawTs = obj.opt("timestamp") ?: obj.opt("createdAt")
        val tsMillis = parseTimestampMillis(rawTs).takeIf { it > 0L } ?: System.currentTimeMillis()
        val id = obj.optString("id").ifBlank { "msg_${tsMillis}_${UUID.randomUUID().toString().take(6)}" }
        return VyomMessage(
            id = id,
            role = obj.optString("role", fallbackRole).ifBlank { fallbackRole },
            content = obj.optString("content", fallbackContent),
            device = obj.optString("device", fallbackDevice).ifBlank { fallbackDevice },
            timestamp = tsMillis,
            timestampRaw = rawTs?.toString().orEmpty(),
        )
    }

    private fun parseMemories(arr: JSONArray): List<VyomMemory> = buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mem = parseSingleMemory(obj)
            if (mem.content.isNotBlank()) add(mem)
        }
    }

    private fun parseSingleMemory(
        obj: JSONObject,
        fallbackKey: String = "",
        fallbackContent: String = "",
        fallbackSource: String = VyomHubDefaults.DEVICE_ID,
    ): VyomMemory {
        val content = obj.optString("content", fallbackContent)
        val key = obj.optString("key", fallbackKey)
        val id = obj.optString("id").ifBlank { key.ifBlank { UUID.randomUUID().toString().take(10) } }
        return VyomMemory(
            id = id,
            key = key,
            content = content,
            source = obj.optString("source", fallbackSource).ifBlank { fallbackSource },
            createdAt = obj.optString("createdAt", ""),
            updatedAt = obj.optString("updatedAt", ""),
        )
    }

    private fun parseTimestampMillis(raw: Any?): Long = when (raw) {
        is Number -> {
            val v = raw.toLong()
            if (v in 1..9_999_999_999L) v * 1000L else v
        }
        is String -> {
            val trimmed = raw.trim()
            trimmed.toLongOrNull()?.let { v -> if (v in 1..9_99_999_999L) v * 1000L else v }
                ?: parseIso8601(trimmed)
        }
        else -> 0L
    }

    private fun parseIso8601(text: String): Long {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                fmt.parse(text)?.time?.let { return it }
            } catch (_: Exception) {
                // try next format
            }
        }
        return 0L
    }

    internal fun summarizeCommandResult(action: String, result: Any?): String {
        if (result == null) return "PC executed $action."
        val obj = result as? JSONObject
        if (obj != null) {
            obj.optString("message").takeIf { it.isNotBlank() }?.let { return it }
            obj.optString("reply").takeIf { it.isNotBlank() }?.let { return it }
            obj.optString("summary").takeIf { it.isNotBlank() }?.let { return it }
            obj.optJSONArray("apps")?.let { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
                if (list.isNotEmpty()) {
                    val preview = list.take(8).joinToString(", ")
                    val suffix = if (list.size > 8) " (+${list.size - 8} more)" else ""
                    return "Running (${list.size}): $preview$suffix"
                }
                return "No running apps reported."
            }
            obj.optJSONArray("files")?.let { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
                if (list.isNotEmpty()) {
                    val preview = list.take(5).joinToString(", ")
                    val suffix = if (list.size > 5) " (+${list.size - 5} more)" else ""
                    return "Found ${list.size}: $preview$suffix"
                }
                return "No matching files found."
            }
            obj.optString("path").takeIf { it.isNotBlank() }?.let { path ->
                return if (action.equals("screenshot", true)) "Screenshot saved: $path" else "Opened $path"
            }
            obj.optString("status").takeIf { it.isNotBlank() }?.let { return "$action: $it" }
            if (obj.length() > 0) return obj.toString().take(240)
        }
        return result.toString().take(240).ifBlank { "PC executed $action." }
    }

    // endregion

    companion object {
        private val TOKEN_QUERY_REGEX = Regex("([?&]token=)[^&\\s]+", RegexOption.IGNORE_CASE)
        private val BEARER_HEADER_REGEX = Regex("(Bearer\\s+)\\S+", RegexOption.IGNORE_CASE)

        fun redactSecrets(raw: String): String = raw
            .replace(TOKEN_QUERY_REGEX, "$1[REDACTED]")
            .replace(BEARER_HEADER_REGEX, "$1[REDACTED]")

        fun shouldAcceptIncomingCommand(cmdId: String, action: String, to: String): Boolean =
            cmdId.isNotBlank() &&
                action.isNotBlank() &&
                to.equals(VyomHubDefaults.DEVICE_ID, ignoreCase = true)
    }
}
