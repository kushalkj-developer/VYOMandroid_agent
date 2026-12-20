package com.example.system

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class ActiveTimerSnapshot(
    val id: String,
    val label: String,
    val totalSeconds: Int,
    val endsAtMillis: Long,
)

data class RelayResult(
    val jobId: String,
    val response: String,
    val modelLabel: String = "LAN Desktop LLM",
)

enum class RelayJobStatus {
    PENDING,
    CLAIMED,
    COMPLETED,
}

data class RelayJobSnapshot(
    val id: String,
    val prompt: String,
    val context: String,
    val status: RelayJobStatus,
    val createdAtMillis: Long,
)

private class InternalRelayJob(
    val id: String,
    val prompt: String,
    val context: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @Volatile var status: RelayJobStatus = RelayJobStatus.PENDING,
    val claimedSignal: CompletableDeferred<Unit> = CompletableDeferred(),
    val resultSignal: CompletableDeferred<RelayResult> = CompletableDeferred(),
)

data class HandoffHudSnapshot(
    val status: String,
    val orbThemeName: String,
    val orbPrimaryHex: String,
    val orbAccentHex: String,
    val alertActive: Boolean,
    val offlineMode: Boolean,
    val busyMode: Boolean,
    val busyContext: String,
    val transcript: String,
    val assistantReply: String,
    val weatherSummary: String,
    val batteryPercent: Int,
    val batteryCharging: Boolean,
    val failedUnlockCount: Int,
    val noteCount: Int,
    val liveSessionActive: Boolean = false,
    val lockdownActive: Boolean = alertActive,
    val heavyRelayEnabled: Boolean = false,
    val activeRelayCount: Int = 0,
    val activeTimers: List<ActiveTimerSnapshot> = emptyList(),
    val timestampMillis: Long = System.currentTimeMillis(),
)

enum class PcRemoteCommandType(val wireName: String, val label: String) {
    MEDIA_PLAY_PAUSE("MEDIA_PLAY_PAUSE", "Play / Pause"),
    MEDIA_NEXT("MEDIA_NEXT", "Next Track"),
    VOLUME_UP("VOLUME_UP", "Volume Up"),
    VOLUME_DOWN("VOLUME_DOWN", "Volume Down"),
    LOCK_PC("LOCK_PC", "Lock PC"),
    OPEN_URL("OPEN_URL", "Open URL"),
    PUSH_CLIPBOARD("PUSH_CLIPBOARD", "Push Clipboard"),
}

data class PcRemoteCommand(
    val id: String = UUID.randomUUID().toString().take(8),
    val type: PcRemoteCommandType,
    val payload: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class HandoffServerState(
    val running: Boolean = false,
    val url: String = "",
    val port: Int = 0,
    val token: String = "",
    val pairingPin: String = "",
    val clientCount: Int = 0,
    val lastPingMillis: Long = 0L,
    val pendingRelayCount: Int = 0,
    val pendingPcCommandCount: Int = 0,
    val lastPcCommandLabel: String? = null,
    val lastRelayModel: String? = null,
    val error: String? = null,
)

/**
 * Encodes/decodes portable HUD state JSON for cross-device handoff via clipboard or LAN server.
 */
object HandoffSnapshotCodec {
    fun encodeJson(snapshot: HandoffHudSnapshot): String {
        val timersArr = JSONArray()
        snapshot.activeTimers.forEach { t ->
            timersArr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("label", t.label)
                    put("totalSeconds", t.totalSeconds)
                    put("endsAtMillis", t.endsAtMillis)
                },
            )
        }
        return JSONObject().apply {
            put("version", 2)
            put("status", snapshot.status)
            put("theme", snapshot.orbThemeName)
            put("primaryHex", snapshot.orbPrimaryHex)
            put("accentHex", snapshot.orbAccentHex)
            put("alertActive", snapshot.alertActive)
            put("lockdownActive", snapshot.lockdownActive)
            put("liveSessionActive", snapshot.liveSessionActive)
            put("heavyRelayEnabled", snapshot.heavyRelayEnabled)
            put("activeRelayCount", snapshot.activeRelayCount)
            put("offlineMode", snapshot.offlineMode)
            put("busyMode", snapshot.busyMode)
            put("busyContext", snapshot.busyContext)
            put("transcript", snapshot.transcript.takeLast(1200))
            put("assistantReply", snapshot.assistantReply.take(700))
            put("weather", snapshot.weatherSummary)
            put("batteryPercent", snapshot.batteryPercent)
            put("charging", snapshot.batteryCharging)
            put("failedUnlockCount", snapshot.failedUnlockCount)
            put("noteCount", snapshot.noteCount)
            put("activeTimers", timersArr)
            put("timestamp", snapshot.timestampMillis)
        }.toString()
    }

    fun decodeActiveTimers(jsonText: String): List<ActiveTimerSnapshot> {
        return try {
            val arr = JSONObject(jsonText).optJSONArray("activeTimers") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ActiveTimerSnapshot(
                            id = obj.optString("id", ""),
                            label = obj.optString("label", "Timer"),
                            totalSeconds = obj.optInt("totalSeconds", 0),
                            endsAtMillis = obj.optLong("endsAtMillis", 0L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun decodeThemeAndBusy(jsonText: String): Triple<String?, Boolean?, String?>? {
        return try {
            val obj = JSONObject(jsonText.trim())
            val theme = obj.optString("theme").takeIf { it.isNotBlank() }
            val busy = if (obj.has("busyMode")) obj.optBoolean("busyMode") else null
            val busyContext = if (obj.has("busyContext")) obj.optString("busyContext") else null
            Triple(theme, busy, busyContext)
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Lightweight token-protected embedded LAN HTTP server that mirrors the active Z.I.O HUD
 * (sessions, live transcripts, running timers, standby/lockdown state) to any desktop browser or
 * LAN companion client, and provides a Heavy Reasoning Relay queue for complex queries.
 */
class DesktopHandoffServer(
    private val snapshotProvider: () -> HandoffHudSnapshot,
    private val onRemoteCommand: (String) -> Unit,
) {
    private val _state = MutableStateFlow(HandoffServerState())
    val state: StateFlow<HandoffServerState> = _state.asStateFlow()

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val seenClients = mutableSetOf<String>()
    private val relayJobs = ConcurrentHashMap<String, InternalRelayJob>()
    private val pcCommandQueue = ArrayList<PcRemoteCommand>()

    fun start(): HandoffServerState {
        if (running.get()) return _state.value
        val token = generateSessionToken()
        val pin = generatePairingPin()
        val socket = try {
            try {
                ServerSocket(DEFAULT_PORT)
            } catch (_: Exception) {
                ServerSocket(0)
            }
        } catch (e: Exception) {
            val err = HandoffServerState(running = false, error = e.localizedMessage ?: "Unable to start handoff server.")
            _state.value = err
            return err
        }

        serverSocket = socket
        running.set(true)
        relayJobs.clear()
        synchronized(pcCommandQueue) { pcCommandQueue.clear() }
        synchronized(seenClients) { seenClients.clear() }
        val hostIp = resolveLocalIpv4Address() ?: "127.0.0.1"
        val port = socket.localPort
        val url = "http://$hostIp:$port/?token=$token"
        _state.value = HandoffServerState(
            running = true,
            url = url,
            port = port,
            token = token,
            pairingPin = pin,
            clientCount = 0,
            lastPingMillis = 0L,
            pendingRelayCount = 0,
            pendingPcCommandCount = 0,
            error = null,
        )

        executor.execute {
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    executor.execute { handleClient(client, token, pin) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
        return _state.value
    }

    fun stop() {
        running.set(false)
        relayJobs.values.forEach { it.resultSignal.cancel() }
        relayJobs.clear()
        synchronized(pcCommandQueue) { pcCommandQueue.clear() }
        try {
            serverSocket?.close()
        } catch (_: Exception) {
            // Already closed.
        }
        serverSocket = null
        synchronized(seenClients) { seenClients.clear() }
        _state.value = HandoffServerState(running = false)
    }

    fun enqueuePcCommand(type: PcRemoteCommandType, payload: String = ""): PcRemoteCommand {
        val cmd = PcRemoteCommand(type = type, payload = payload.take(1200))
        val count = synchronized(pcCommandQueue) {
            pcCommandQueue.add(cmd)
            if (pcCommandQueue.size > 40) pcCommandQueue.removeAt(0)
            pcCommandQueue.size
        }
        _state.value = _state.value.copy(
            pendingPcCommandCount = count,
            lastPcCommandLabel = if (payload.isNotBlank()) "${type.label}: ${payload.take(36)}" else type.label,
        )
        return cmd
    }

    fun snapshotPendingPcCommands(): List<PcRemoteCommand> =
        synchronized(pcCommandQueue) { pcCommandQueue.toList() }

    fun ackPcCommands(ids: List<String>? = null): Int {
        val remaining: Int
        val removed: Int
        synchronized(pcCommandQueue) {
            val before = pcCommandQueue.size
            if (ids.isNullOrEmpty()) {
                pcCommandQueue.clear()
            } else {
                val idSet = ids.toSet()
                pcCommandQueue.removeAll { it.id in idSet }
            }
            removed = before - pcCommandQueue.size
            remaining = pcCommandQueue.size
        }
        _state.value = _state.value.copy(pendingPcCommandCount = remaining)
        return removed
    }

    fun submitRelayJob(prompt: String, systemContext: String = ""): String {
        val jobId = "relay_${UUID.randomUUID().toString().take(8)}"
        val job = InternalRelayJob(
            id = jobId,
            prompt = prompt,
            context = systemContext,
        )
        relayJobs[jobId] = job
        updatePendingRelayCount()
        return jobId
    }

    suspend fun awaitRelayResult(
        jobId: String,
        claimTimeoutMs: Long = 850L,
        completionTimeoutMs: Long = 18_000L,
    ): RelayResult? {
        val job = relayJobs[jobId] ?: return null
        return try {
            val claimed = withTimeoutOrNull(claimTimeoutMs) {
                job.claimedSignal.await()
                true
            } ?: false
            if (!claimed && !job.resultSignal.isCompleted) {
                return null
            }
            withTimeoutOrNull(completionTimeoutMs) {
                job.resultSignal.await()
            }
        } finally {
            relayJobs.remove(jobId)
            updatePendingRelayCount()
        }
    }

    fun cancelRelayJob(jobId: String) {
        relayJobs.remove(jobId)?.resultSignal?.cancel()
        updatePendingRelayCount()
    }

    fun completeRelayJob(jobId: String, response: String, modelLabel: String = "LAN Desktop LLM"): Boolean {
        val cleanResp = response.trim()
        val job = relayJobs[jobId] ?: return false
        if (cleanResp.isEmpty()) return false
        job.status = RelayJobStatus.COMPLETED
        job.claimedSignal.complete(Unit)
        val ok = job.resultSignal.complete(
            RelayResult(
                jobId = jobId,
                response = cleanResp,
                modelLabel = modelLabel.ifBlank { "LAN Desktop LLM" },
            ),
        )
        _state.value = _state.value.copy(
            lastRelayModel = modelLabel.ifBlank { "LAN Desktop LLM" },
        )
        updatePendingRelayCount()
        return ok
    }

    fun getRelaySnapshots(): List<RelayJobSnapshot> {
        return relayJobs.values
            .sortedBy { it.createdAtMillis }
            .map { RelayJobSnapshot(it.id, it.prompt, it.context, it.status, it.createdAtMillis) }
    }

    private fun updatePendingRelayCount() {
        val activeCount = relayJobs.values.count { it.status != RelayJobStatus.COMPLETED }
        _state.value = _state.value.copy(pendingRelayCount = activeCount)
    }

    private fun handleClient(socket: Socket, expectedToken: String, expectedPin: String) {
        socket.use { sock ->
            try {
                sock.soTimeout = 4000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawTarget = parts[1]

                var contentLength = 0
                var headerToken = ""
                var headerPin = ""
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line.substringAfter(':').trim().toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                    } else if (line.startsWith("X-Zio-Token:", ignoreCase = true)) {
                        headerToken = line.substringAfter(':').trim()
                    } else if (line.startsWith("X-Zio-Pin:", ignoreCase = true)) {
                        headerPin = line.substringAfter(':').trim()
                    }
                }

                val path = rawTarget.substringBefore('?')
                val query = rawTarget.substringAfter('?', "")
                val queryMap = query.split('&').mapNotNull { kv ->
                    val idx = kv.indexOf('=')
                    if (idx > 0) kv.substring(0, idx) to kv.substring(idx + 1) else null
                }.toMap()
                val providedToken = queryMap["token"].orEmpty().ifEmpty { headerToken }
                val providedPin = queryMap["pin"].orEmpty().ifEmpty { headerPin }

                val tokenOk = constantTimeEquals(providedToken, expectedToken)
                val pinOk = providedPin.isNotEmpty() && constantTimeEquals(providedPin, expectedPin)
                if (!tokenOk && !pinOk) {
                    writeResponse(
                        sock.getOutputStream(),
                        status = "401 Unauthorized",
                        contentType = "text/plain; charset=utf-8",
                        body = "Unauthorized handoff token or pairing PIN.",
                    )
                    return
                }

                recordClientPing(sock.inetAddress?.hostAddress ?: "client")

                when {
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        writeResponse(
                            sock.getOutputStream(),
                            status = "200 OK",
                            contentType = "text/html; charset=utf-8",
                            body = buildDesktopHudHtml(expectedToken, expectedPin),
                        )
                    }

                    method == "GET" && path == "/api/state" -> {
                        val json = HandoffSnapshotCodec.encodeJson(snapshotProvider())
                        writeResponse(
                            sock.getOutputStream(),
                            status = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = json,
                        )
                    }

                    method == "GET" && path == "/api/pc/commands" -> {
                        val drain = queryMap["drain"] != "false"
                        val cmds = synchronized(pcCommandQueue) {
                            val list = pcCommandQueue.toList()
                            if (drain) pcCommandQueue.clear()
                            list
                        }
                        if (drain && cmds.isNotEmpty()) {
                            _state.value = _state.value.copy(pendingPcCommandCount = 0)
                        }
                        val arr = JSONArray()
                        cmds.forEach { c ->
                            arr.put(
                                JSONObject().apply {
                                    put("id", c.id)
                                    put("type", c.type.wireName)
                                    put("label", c.type.label)
                                    put("payload", c.payload)
                                    put("createdAtMillis", c.createdAtMillis)
                                },
                            )
                        }
                        val payload = JSONObject().put("commands", arr).toString()
                        writeResponse(
                            sock.getOutputStream(),
                            status = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = payload,
                        )
                    }

                    method == "POST" && path == "/api/pc/ack" -> {
                        val bodyStr = readRequestBody(reader, contentLength)
                        val ids = try {
                            val arr = JSONObject(bodyStr).optJSONArray("ids")
                            if (arr == null) null
                            else (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }
                        } catch (_: Exception) {
                            null
                        }
                        val acked = ackPcCommands(ids)
                        writeResponse(
                            sock.getOutputStream(),
                            status = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = """{"ok":true,"acknowledged":$acked}""",
                        )
                    }

                    method == "GET" && path == "/api/relay/pending" -> {
                        val jobsArray = JSONArray()
                        relayJobs.values
                            .filter { it.status != RelayJobStatus.COMPLETED }
                            .sortedBy { it.createdAtMillis }
                            .forEach { job ->
                                if (job.status == RelayJobStatus.PENDING) {
                                    job.status = RelayJobStatus.CLAIMED
                                    job.claimedSignal.complete(Unit)
                                }
                                jobsArray.put(
                                    JSONObject().apply {
                                        put("jobId", job.id)
                                        put("prompt", job.prompt)
                                        put("context", job.context)
                                        put("status", job.status.name)
                                        put("createdAtMillis", job.createdAtMillis)
                                    },
                                )
                            }
                        val payload = JSONObject().put("jobs", jobsArray).toString()
                        writeResponse(
                            sock.getOutputStream(),
                            status = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = payload,
                        )
                    }

                    method == "POST" && path == "/api/relay/result" -> {
                        val bodyStr = readRequestBody(reader, contentLength)
                        val obj = try {
                            JSONObject(bodyStr)
                        } catch (_: Exception) {
                            null
                        }
                        val jobId = obj?.optString("jobId").orEmpty().trim()
                        val response = obj?.optString("response").orEmpty().trim()
                        val modelLabel = obj?.optString("modelLabel", "LAN Desktop LLM").orEmpty().trim()
                        if (jobId.isNotEmpty() && response.isNotEmpty() && completeRelayJob(jobId, response, modelLabel)) {
                            writeResponse(
                                sock.getOutputStream(),
                                status = "200 OK",
                                contentType = "application/json; charset=utf-8",
                                body = """{"ok":true}""",
                            )
                        } else {
                            writeResponse(
                                sock.getOutputStream(),
                                status = "400 Bad Request",
                                contentType = "application/json; charset=utf-8",
                                body = """{"ok":false,"error":"invalid relay job or empty response"}""",
                            )
                        }
                    }

                    method == "POST" && path == "/api/command" -> {
                        val bodyStr = readRequestBody(reader, contentLength)
                        val cmd = try {
                            JSONObject(bodyStr).optString("command").trim().take(500)
                        } catch (_: Exception) {
                            ""
                        }
                        if (cmd.isNotEmpty()) {
                            onRemoteCommand(cmd)
                            writeResponse(
                                sock.getOutputStream(),
                                status = "200 OK",
                                contentType = "application/json; charset=utf-8",
                                body = """{"ok":true}""",
                            )
                        } else {
                            writeResponse(
                                sock.getOutputStream(),
                                status = "400 Bad Request",
                                contentType = "application/json; charset=utf-8",
                                body = """{"ok":false,"error":"empty command"}""",
                            )
                        }
                    }

                    else -> {
                        writeResponse(
                            sock.getOutputStream(),
                            status = "404 Not Found",
                            contentType = "text/plain; charset=utf-8",
                            body = "Not found",
                        )
                    }
                }
            } catch (_: Exception) {
                // Ignore broken client pipe.
            }
        }
    }

    private fun readRequestBody(reader: BufferedReader, contentLength: Int): String {
        if (contentLength <= 0) return ""
        val chars = CharArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val n = reader.read(chars, readTotal, contentLength - readTotal)
            if (n <= 0) break
            readTotal += n
        }
        return String(chars, 0, readTotal)
    }

    private fun recordClientPing(ip: String) {
        val count = synchronized(seenClients) {
            seenClients.add(ip)
            seenClients.size
        }
        _state.value = _state.value.copy(
            clientCount = count,
            lastPingMillis = System.currentTimeMillis(),
        )
    }

    private fun writeResponse(out: OutputStream, status: String, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        out.write(headers)
        out.write(bytes)
        out.flush()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.UTF_8),
            b.toByteArray(StandardCharsets.UTF_8),
        )
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(6)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun generatePairingPin(): String {
        val code = SecureRandom().nextInt(900_000) + 100_000
        return code.toString()
    }

    private fun resolveLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                val addrs = ni.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val DEFAULT_PORT = 8477
        private const val MAX_BODY_BYTES = 16_384

        /**
         * Builds a deterministic 21x21 pairing visual matrix encoding the pairing URL/token
         * with finder squares at three corners so the Android HUD renders a crisp pairing glyph.
         */
        fun buildPairingMatrix(seedText: String, size: Int = 21): Array<BooleanArray> {
            val grid = Array(size) { BooleanArray(size) }
            fun drawFinder(row0: Int, col0: Int) {
                for (r in 0 until 7) {
                    for (c in 0 until 7) {
                        val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                        val isCore = r in 2..4 && c in 2..4
                        grid[row0 + r][col0 + c] = isBorder || isCore
                    }
                }
            }
            drawFinder(0, 0)
            drawFinder(0, size - 7)
            drawFinder(size - 7, 0)
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(seedText.toByteArray(StandardCharsets.UTF_8))
            var bitIndex = 0
            for (r in 0 until size) {
                for (c in 0 until size) {
                    val inTopLeft = r < 8 && c < 8
                    val inTopRight = r < 8 && c >= size - 8
                    val inBottomLeft = r >= size - 8 && c < 8
                    if (inTopLeft || inTopRight || inBottomLeft) continue
                    val byteVal = digest[(bitIndex / 8) % digest.size].toInt()
                    val on = ((byteVal ushr (bitIndex % 8)) and 1) == 1
                    grid[r][c] = on
                    bitIndex++
                }
            }
            return grid
        }

        /**
         * Crisp dark Z.I.O desktop companion page.
         * Uses textContent exclusively for all dynamic fields to prevent XSS.
         */
        private fun buildDesktopHudHtml(token: String, pin: String): String {
            return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>Z.I.O Desktop HUD</title>
<style>
:root{--bg:#060606;--card:#101010;--primary:#FF8C00;--accent:#FFD700;--text:#EDEDED;--muted:#8C8C8C;--border:rgba(255,140,0,0.28)}
*{box-sizing:border-box;font-family:Inter,system-ui,-apple-system,sans-serif}
body{margin:0;background:var(--bg);color:var(--text);min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px}
.shell{width:100%;max-width:900px;display:grid;gap:14px}
.card{background:var(--card);border:1px solid var(--border);border-radius:14px;padding:16px}
.top{display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:10px}
.brand{font-weight:700;letter-spacing:3px;font-size:17px}
.pills{display:flex;flex-wrap:wrap;gap:8px}
.pill{font-size:11px;letter-spacing:1.4px;padding:5px 10px;border-radius:6px;border:1px solid var(--border);color:var(--accent);text-transform:uppercase}
.orbRow{display:flex;align-items:center;gap:20px;flex-wrap:wrap}
.orb{width:88px;height:88px;border-radius:50%;background:radial-gradient(circle,var(--accent) 0%,var(--primary) 42%,transparent 72%);box-shadow:0 0 38px var(--primary);flex:none}
.reply{font-size:16px;line-height:1.5;color:var(--text);margin:0}
.meta{font-size:12px;color:var(--muted);margin-top:6px}
.timers{display:flex;flex-wrap:wrap;gap:10px;margin-top:10px}
.timerChip{padding:8px 12px;border-radius:10px;border:1px solid var(--border);background:#0A0A0A;font-family:ui-monospace,monospace;font-size:13px;color:var(--accent)}
.sectionLabel{font-size:11px;letter-spacing:1.6px;color:var(--muted);text-transform:uppercase;margin-bottom:8px}
pre{margin:0;white-space:pre-wrap;font-family:ui-monospace,monospace;font-size:12px;line-height:1.55;color:#CFCFCF;max-height:220px;overflow:auto}
form,.relayRow{display:flex;gap:10px}
input,textarea{flex:1;padding:11px 13px;border-radius:10px;border:1px solid var(--border);background:#0A0A0A;color:var(--text);font-size:14px}
button{padding:11px 16px;border-radius:10px;border:none;background:var(--primary);color:#060606;font-weight:700;letter-spacing:1.1px;cursor:pointer}
</style>
</head>
<body>
<div class="shell">
  <div class="card top">
    <div class="brand">Z.I.O // ZERO INPUT OPERATOR</div>
    <div class="pills">
      <span class="pill" id="statusPill">SYNCING</span>
      <span class="pill" id="sessionPill" style="display:none"></span>
      <span class="pill" id="weatherPill" style="display:none"></span>
      <span class="pill" id="batteryPill" style="display:none"></span>
      <span class="pill" id="modePill" style="display:none"></span>
    </div>
  </div>
  <div class="card orbRow">
    <div class="orb"></div>
    <div style="flex:1;min-width:220px">
      <p class="reply" id="replyText">Connected to Z.I.O handoff stream.</p>
      <div class="meta" id="metaLine">Waiting for live telemetry…</div>
      <div class="timers" id="timersBox" style="display:none"></div>
    </div>
  </div>
  <div class="card" id="relayCard" style="display:none">
    <div class="sectionLabel">Heavy Reasoning Relay Queue</div>
    <div id="relayPrompt" class="meta" style="color:#EDEDED;margin-bottom:8px"></div>
    <div class="relayRow">
      <input id="relayResponseInput" placeholder="Desktop LLM answer for this relayed query…"/>
      <button type="button" id="relaySendBtn">RESPOND</button>
    </div>
  </div>
  <div class="card">
    <div class="sectionLabel">PC Remote Control Companion · PIN $pin</div>
    <div class="meta" id="pcCmdLog">Polling /api/pc/commands for phone-dispatched actions (media, volume, lock, URLs, clipboard)…</div>
  </div>
  <div class="card">
    <div class="sectionLabel">Live Mirrored Transcript</div>
    <pre id="transcriptText">No transcript yet.</pre>
  </div>
  <form class="card" id="cmdForm">
    <input id="cmdInput" placeholder="Send a command to Z.I.O on your phone…" autocomplete="off"/>
    <button type="submit">SEND</button>
  </form>
</div>
<script>
const TOKEN = ${JSONObject.quote(token)};
const qs = "?token=" + encodeURIComponent(TOKEN);
let activeTimers = [];
let activeRelayJobId = null;

function renderTimers(){
  const box = document.getElementById("timersBox");
  const now = Date.now();
  const live = activeTimers.filter(t => t.endsAtMillis > now);
  box.textContent = "";
  if(!live.length){ box.style.display = "none"; return; }
  box.style.display = "flex";
  live.forEach(t => {
    const sec = Math.max(0, Math.ceil((t.endsAtMillis - now)/1000));
    const m = Math.floor(sec / 60);
    const s = String(sec % 60).padStart(2, "0");
    const chip = document.createElement("div");
    chip.className = "timerChip";
    chip.textContent = (t.label || "Timer") + " · " + m + ":" + s;
    box.appendChild(chip);
  });
}

async function poll(){
  try{
    const res = await fetch("/api/state" + qs, {cache:"no-store"});
    if(!res.ok) return;
    const s = await res.json();
    if(s.primaryHex) document.documentElement.style.setProperty("--primary", s.primaryHex);
    if(s.accentHex) document.documentElement.style.setProperty("--accent", s.accentHex);
    if(s.primaryHex) document.documentElement.style.setProperty("--border", s.primaryHex + "4D");
    document.getElementById("statusPill").textContent = s.status || "IDLE";
    const sp = document.getElementById("sessionPill");
    if(s.liveSessionActive){ sp.textContent = "LIVE SESSION"; sp.style.display = "inline-block"; } else { sp.style.display = "none"; }
    const wp = document.getElementById("weatherPill");
    if(s.weather){ wp.textContent = s.weather; wp.style.display = "inline-block"; } else { wp.style.display = "none"; }
    const bp = document.getElementById("batteryPill");
    if(s.batteryPercent >= 0){ bp.textContent = s.batteryPercent + "%" + (s.charging ? " CHG" : ""); bp.style.display = "inline-block"; } else { bp.style.display = "none"; }
    const modes = [];
    if(s.lockdownActive || s.alertActive) modes.push("LOCKDOWN");
    if(s.offlineMode) modes.push("OFFLINE");
    if(s.busyMode) modes.push("BUSY");
    if(s.heavyRelayEnabled) modes.push("RELAY");
    const mp = document.getElementById("modePill");
    if(modes.length){ mp.textContent = modes.join(" · "); mp.style.display = "inline-block"; } else { mp.style.display = "none"; }
    document.getElementById("replyText").textContent = s.assistantReply || "Standing by on desktop handoff.";
    document.getElementById("transcriptText").textContent = s.transcript || "No transcript yet.";
    document.getElementById("metaLine").textContent =
      "Theme: " + (s.theme || "Amber Mk.II") +
      " · Notes: " + (s.noteCount || 0) +
      " · Failed unlocks: " + (s.failedUnlockCount || 0) +
      (s.busyMode && s.busyContext ? " · Focus: " + s.busyContext : "");
    activeTimers = Array.isArray(s.activeTimers) ? s.activeTimers : [];
    renderTimers();

    if(s.heavyRelayEnabled && (s.activeRelayCount || 0) > 0){
      const rRes = await fetch("/api/relay/pending" + qs, {cache:"no-store"});
      if(rRes.ok){
        const rData = await rRes.json();
        const jobs = rData.jobs || [];
        if(jobs.length){
          activeRelayJobId = jobs[0].jobId;
          document.getElementById("relayCard").style.display = "block";
          document.getElementById("relayPrompt").textContent = "Prompt: " + jobs[0].prompt;
        } else {
          activeRelayJobId = null;
          document.getElementById("relayCard").style.display = "none";
        }
      }
    } else if(!activeRelayJobId){
      document.getElementById("relayCard").style.display = "none";
    }
  }catch(_){}
}

document.getElementById("relaySendBtn").addEventListener("click", async ()=>{
  if(!activeRelayJobId) return;
  const inp = document.getElementById("relayResponseInput");
  const val = inp.value.trim();
  if(!val) return;
  const jid = activeRelayJobId;
  inp.value = "";
  activeRelayJobId = null;
  document.getElementById("relayCard").style.display = "none";
  try{
    await fetch("/api/relay/result" + qs, {
      method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({jobId: jid, response: val, modelLabel: "Desktop HUD Companion"})
    });
    setTimeout(poll, 200);
  }catch(_){}
});

document.getElementById("cmdForm").addEventListener("submit", async (e)=>{
  e.preventDefault();
  const inp = document.getElementById("cmdInput");
  const cmd = inp.value.trim();
  if(!cmd) return;
  inp.value = "";
  try{
    await fetch("/api/command" + qs, {
      method:"POST",
      headers:{"Content-Type":"application/json"},
      body: JSON.stringify({command: cmd})
    });
    setTimeout(poll, 250);
  }catch(_){}
});
poll();
setInterval(poll, 800);
setInterval(renderTimers, 1000);
</script>
</body>
</html>
            """.trimIndent()
        }
    }
}
