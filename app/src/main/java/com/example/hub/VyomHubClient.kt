package com.example.hub

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "VyomHubClient"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * HTTP + WebSocket client for the shared `vyom-hub` cloud backend.
 *
 * Keeps Firebase Auth/Firestore completely untouched; handles only PC online status,
 * cross-device message/memory context sync, live WebSocket events, and remote PC commands.
 */
class VyomHubClient(
    private val tokenProvider: () -> String,
    private val baseHttpUrl: String = VyomHubConfig.BASE_HTTP_URL,
    private val baseWsUrl: String = VyomHubConfig.BASE_WS_URL,
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)

    @Volatile
    private var activeSocket: WebSocket? = null

    @Volatile
    private var pingJob: Job? = null

    @Volatile
    private var reconnectJob: Job? = null

    @Volatile
    private var latestContext: VyomHubContextSnapshot = VyomHubContextSnapshot()

    private val _state = MutableStateFlow(
        VyomHubState(configured = resolveToken().isNotEmpty()),
    )
    val state: StateFlow<VyomHubState> = _state.asStateFlow()

    private val _incomingPcMessages = MutableSharedFlow<VyomHubMessage>(extraBufferCapacity = 32)
    val incomingPcMessages: SharedFlow<VyomHubMessage> = _incomingPcMessages.asSharedFlow()

    private val _incomingMobileCommands = MutableSharedFlow<VyomHubCommandPacket>(extraBufferCapacity = 16)
    val incomingMobileCommands: SharedFlow<VyomHubCommandPacket> = _incomingMobileCommands.asSharedFlow()

    fun currentContext(): VyomHubContextSnapshot = latestContext

    fun isConfigured(): Boolean = resolveToken().isNotEmpty()

    private fun resolveToken(): String {
        val raw = tokenProvider().trim()
        if (raw.isEmpty() ||
            raw.equals("YOUR_VYOM_SECRET_HERE", ignoreCase = true) ||
            raw.equals("YOUR_VYOM_SECRET", ignoreCase = true)
        ) {
            return ""
        }
        return raw
    }

    suspend fun fetchContext(limit: Int = VyomHubConfig.DEFAULT_CONTEXT_LIMIT): Result<VyomHubContextSnapshot> {
        val token = resolveToken()
        if (token.isEmpty()) {
            _state.update {
                it.copy(
                    configured = false,
                    pcOnline = false,
                    lastError = "VYOM_HUB_SECRET is not configured.",
                )
            }
            return Result.failure(IllegalStateException("VYOM_HUB_SECRET is not configured."))
        }
        return withContext(Dispatchers.IO) {
            try {
                val safeLimit = limit.coerceIn(1, 50)
                val req = Request.Builder()
                    .url("$baseHttpUrl/context?limit=$safeLimit")
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val err = "vyom-hub context failed (HTTP ${resp.code})"
                        _state.update { it.copy(configured = true, lastError = err) }
                        return@withContext Result.failure(IllegalStateException(err))
                    }
                    val snapshot = VyomHubProtocol.parseContextJson(body)
                    latestContext = snapshot
                    _state.update {
                        it.copy(
                            configured = true,
                            pcOnline = snapshot.pcOnline,
                            lastSyncMillis = snapshot.fetchedAtMillis,
                            lastError = "",
                            sharedMemoryCount = snapshot.memories.size,
                            sharedMessageCount = snapshot.messages.size,
                        )
                    }
                    Result.success(snapshot)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = e.localizedMessage?.take(100) ?: "Network error contacting vyom-hub"
                Log.w(TAG, "fetchContext failed: $err")
                _state.update { it.copy(configured = true, lastError = err) }
                Result.failure(e)
            }
        }
    }

    suspend fun postMessage(role: String, content: String): Result<Unit> {
        val token = resolveToken()
        if (token.isEmpty()) return Result.failure(IllegalStateException("VYOM_HUB_SECRET is not configured."))
        val clean = content.trim()
        if (clean.isEmpty()) return Result.success(Unit)
        return withContext(Dispatchers.IO) {
            try {
                val jsonBody = VyomHubProtocol.buildPostMessageJson(role = role, content = clean)
                val req = Request.Builder()
                    .url("$baseHttpUrl/messages")
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = "vyom-hub POST /messages failed (HTTP ${resp.code})"
                        Log.w(TAG, err)
                        return@withContext Result.failure(IllegalStateException(err))
                    }
                    Result.success(Unit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "postMessage failed: ${e.localizedMessage?.take(80)}")
                Result.failure(e)
            }
        }
    }

    suspend fun sendPcCommand(action: String, params: Map<String, Any?> = emptyMap()): Result<String> {
        val token = resolveToken()
        if (token.isEmpty()) {
            return Result.failure(IllegalStateException("vyom-hub is not configured. Add VYOM_HUB_SECRET in Secrets."))
        }
        val (valid, validationError) = VyomHubProtocol.validatePcCommand(action, params)
        if (!valid) {
            return Result.failure(IllegalArgumentException(validationError ?: "Invalid PC command."))
        }
        return withContext(Dispatchers.IO) {
            try {
                val jsonBody = VyomHubProtocol.buildCommandJson(action = action, params = params)
                val req = Request.Builder()
                    .url("$baseHttpUrl/command")
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val err = "PC command '$action' failed (HTTP ${resp.code})"
                        _state.update { it.copy(lastError = err) }
                        return@withContext Result.failure(IllegalStateException(err))
                    }
                    val formatted = VyomHubProtocol.formatCommandResponse(body, action)
                    Result.success(formatted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = e.localizedMessage?.take(120) ?: "Failed to reach PC via vyom-hub"
                Log.w(TAG, "sendPcCommand failed: $err")
                _state.update { it.copy(lastError = err) }
                Result.failure(IllegalStateException(err))
            }
        }
    }

    fun startWebSocket() {
        val token = resolveToken()
        if (token.isEmpty()) {
            _state.update { it.copy(configured = false, wsConnected = false) }
            return
        }
        if (!running.compareAndSet(false, true)) {
            return
        }
        _state.update { it.copy(configured = true) }
        connectSocket()
    }

    fun stopWebSocket() {
        running.set(false)
        reconnectJob?.cancel()
        reconnectJob = null
        pingJob?.cancel()
        pingJob = null
        activeSocket?.close(1000, "Client closed")
        activeSocket = null
        _state.update { it.copy(wsConnected = false) }
    }

    fun sendCommandResult(
        commandId: String,
        to: String,
        ok: Boolean,
        result: String = "",
        error: String = "",
    ): Boolean {
        val socket = activeSocket ?: return false
        val payload = VyomHubProtocol.buildCommandResultJson(
            commandId = commandId,
            to = to,
            ok = ok,
            result = result,
            error = error,
        )
        return runCatching { socket.send(payload) }.getOrDefault(false)
    }

    fun release() {
        stopWebSocket()
        scope.cancel()
    }

    private fun connectSocket() {
        if (!running.get()) return
        val token = resolveToken()
        if (token.isEmpty()) {
            running.set(false)
            _state.update { it.copy(configured = false, wsConnected = false) }
            return
        }

        // Encode token safely and never log the full WebSocket URL.
        val encodedToken = URLEncoder.encode(token, "UTF-8")
        val wsUrl = "$baseWsUrl?device=${VyomHubConfig.DEVICE_ID}&token=$encodedToken"
        val request = Request.Builder().url(wsUrl).build()

        activeSocket?.cancel()
        activeSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    Log.i(TAG, "vyom-hub WebSocket connected")
                    _state.update { it.copy(configured = true, wsConnected = true, lastError = "") }
                    startHeartbeatLoop(webSocket)
                    scope.launch { fetchContext() }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    when (val event = VyomHubProtocol.parseIncomingWsFrame(text)) {
                        is VyomHubWsEvent.ChatMessage -> {
                            latestContext = latestContext.copy(
                                messages = (latestContext.messages + event.message).takeLast(VyomHubConfig.DEFAULT_CONTEXT_LIMIT),
                                pcOnline = true,
                            )
                            _state.update {
                                it.copy(
                                    pcOnline = true,
                                    sharedMessageCount = latestContext.messages.size,
                                )
                            }
                            _incomingPcMessages.tryEmit(event.message)
                        }
                        is VyomHubWsEvent.MobileCommand -> {
                            _state.update { it.copy(pcOnline = true) }
                            _incomingMobileCommands.tryEmit(event.command)
                        }
                        is VyomHubWsEvent.PcPresence -> {
                            latestContext = latestContext.copy(pcOnline = event.online)
                            _state.update { it.copy(pcOnline = event.online) }
                        }
                        is VyomHubWsEvent.CommandResult,
                        is VyomHubWsEvent.Pong,
                        is VyomHubWsEvent.Unknown,
                        -> Unit
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    Log.i(TAG, "vyom-hub WebSocket closed ($code)")
                    handleDisconnect()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val codeNote = response?.code?.let { "HTTP $it" } ?: (t.javaClass.simpleName)
                    Log.w(TAG, "vyom-hub WebSocket failure ($codeNote)")
                    _state.update { it.copy(wsConnected = false, lastError = "WebSocket disconnected ($codeNote)") }
                    handleDisconnect()
                }
            },
        )
    }

    private fun startHeartbeatLoop(socket: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && running.get() && activeSocket === socket) {
                delay(VyomHubConfig.WS_PING_INTERVAL_MS)
                if (!running.get() || activeSocket !== socket) break
                val sent = runCatching { socket.send(VyomHubProtocol.buildPingJson()) }.getOrDefault(false)
                if (!sent) break
            }
        }
    }

    private fun handleDisconnect() {
        pingJob?.cancel()
        pingJob = null
        activeSocket = null
        _state.update { it.copy(wsConnected = false) }
        if (!running.get()) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(VyomHubConfig.WS_RECONNECT_DELAY_MS)
            if (running.get()) {
                connectSocket()
            }
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .pingInterval(0, TimeUnit.SECONDS) // Explicit JSON {type:"ping"} heartbeat every 25s
            .build()
    }
}
