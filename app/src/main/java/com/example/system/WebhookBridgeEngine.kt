package com.example.system

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets

data class WebhookConfig(
    val url: String = "",
    val method: String = "POST",
    val headersJson: String = "",
    val bodyTemplate: String = """{"source":"VYOM","command":"{{input}}","trigger":"{{trigger}}"}""",
    val timeoutSeconds: Int = 8,
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("url", url)
        put("method", method)
        put("headersJson", headersJson)
        put("bodyTemplate", bodyTemplate)
        put("timeoutSeconds", timeoutSeconds)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): WebhookConfig? {
            if (obj == null) return null
            val url = obj.optString("url", "").trim()
            if (url.isEmpty()) return null
            return WebhookConfig(
                url = url,
                method = obj.optString("method", "POST").uppercase().let {
                    if (it == "GET") "GET" else "POST"
                },
                headersJson = obj.optString("headersJson", ""),
                bodyTemplate = obj.optString(
                    "bodyTemplate",
                    """{"source":"VYOM","command":"{{input}}","trigger":"{{trigger}}"}""",
                ),
                timeoutSeconds = obj.optInt("timeoutSeconds", 8).coerceIn(2, 30),
            )
        }
    }
}

data class WebhookValidationResult(
    val valid: Boolean,
    val normalizedUrl: String = "",
    val error: String? = null,
)

data class WebhookExecutionResult(
    val ok: Boolean,
    val statusCode: Int,
    val message: String,
    val responsePreview: String = "",
    val url: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
)

/**
 * Custom Webhook & Smart Home Bridge supporting HTTPS endpoints and private LAN HTTP
 * smart-home servers (Home Assistant, Node-RED, n8n, ESPHome, custom relays).
 */
object WebhookBridgeEngine {

    private val _lastResult = MutableStateFlow<WebhookExecutionResult?>(null)
    val lastResult: StateFlow<WebhookExecutionResult?> = _lastResult.asStateFlow()

    fun validateUrl(rawUrl: String): WebhookValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return WebhookValidationResult(false, error = "Webhook URL cannot be empty.")
        }
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase().orEmpty()
            if (host.isEmpty()) {
                return WebhookValidationResult(false, error = "Webhook URL must include a valid host.")
            }
            when (scheme) {
                "https" -> WebhookValidationResult(true, normalizedUrl = trimmed)
                "http" -> {
                    if (isPrivateOrLocalHost(host)) {
                        WebhookValidationResult(true, normalizedUrl = trimmed)
                    } else {
                        WebhookValidationResult(
                            false,
                            error = "Plaintext http:// is restricted to private LAN hosts (192.168.*, 10.*, 172.16-31.*, localhost, *.local). Use https:// for public endpoints.",
                        )
                    }
                }
                else -> WebhookValidationResult(
                    false,
                    error = "Unsupported scheme '$scheme'. Use https:// or local LAN http://.",
                )
            }
        } catch (e: Exception) {
            WebhookValidationResult(false, error = e.message ?: "Malformed webhook URL.")
        }
    }

    fun isPrivateOrLocalHost(host: String): Boolean {
        val h = host.lowercase().trim()
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local")) {
            return true
        }
        val parts = h.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            if (a == 10 || a == 127) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
        }
        return false
    }

    fun parseHeaders(rawHeaders: String): Map<String, String> {
        val trimmed = rawHeaders.trim()
        if (trimmed.isEmpty()) return emptyMap()
        if (trimmed.startsWith("{")) {
            return try {
                val obj = JSONObject(trimmed)
                val out = LinkedHashMap<String, String>()
                obj.keys().forEach { k ->
                    val v = obj.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotEmpty()) out[k.trim()] = v
                }
                out
            } catch (_: Exception) {
                emptyMap()
            }
        }
        val out = LinkedHashMap<String, String>()
        trimmed.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val k = line.substring(0, idx).trim()
                val v = line.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
            }
        }
        return out
    }

    fun renderBodyTemplate(
        template: String,
        commandText: String,
        triggerText: String,
    ): String {
        val safeCmd = JSONObject.quote(commandText).let { it.substring(1, it.length - 1) }
        val safeTrig = JSONObject.quote(triggerText).let { it.substring(1, it.length - 1) }
        return template
            .replace("{{input}}", safeCmd)
            .replace("{{trigger}}", safeTrig)
            .replace("{{timestamp}}", System.currentTimeMillis().toString())
    }

    suspend fun execute(
        config: WebhookConfig,
        commandText: String = "",
        ruleTrigger: String = "",
    ): WebhookExecutionResult = withContext(Dispatchers.IO) {
        val validation = validateUrl(config.url)
        if (!validation.valid) {
            val res = WebhookExecutionResult(
                ok = false,
                statusCode = -1,
                message = validation.error ?: "Invalid webhook URL.",
                url = config.url,
            )
            _lastResult.value = res
            return@withContext res
        }

        val timeoutMs = config.timeoutSeconds.coerceIn(2, 30) * 1000
        var conn: HttpURLConnection? = null
        val result = try {
            val urlObj = URL(validation.normalizedUrl)
            conn = (urlObj.openConnection() as HttpURLConnection).apply {
                requestMethod = if (config.method.equals("GET", ignoreCase = true)) "GET" else "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doInput = true
                setRequestProperty("Accept", "application/json, text/plain, */*")
                parseHeaders(config.headersJson).forEach { (k, v) ->
                    setRequestProperty(k, v)
                }
            }

            if (conn.requestMethod == "POST") {
                conn.doOutput = true
                if (conn.getRequestProperty("Content-Type") == null) {
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = renderBodyTemplate(
                    template = config.bodyTemplate.ifBlank {
                        """{"source":"VYOM","command":"{{input}}","trigger":"{{trigger}}"}"""
                    },
                    commandText = commandText,
                    triggerText = ruleTrigger,
                )
                conn.outputStream.use { os ->
                    os.write(payload.toByteArray(StandardCharsets.UTF_8))
                }
            }

            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val preview = stream?.let { s ->
                BufferedReader(InputStreamReader(s, StandardCharsets.UTF_8)).use { r ->
                    r.readText().take(320).trim()
                }
            }.orEmpty()
            val ok = code in 200..299
            WebhookExecutionResult(
                ok = ok,
                statusCode = code,
                message = if (ok) "HTTP $code OK" else "HTTP $code error",
                responsePreview = preview,
                url = validation.normalizedUrl,
            )
        } catch (e: Exception) {
            WebhookExecutionResult(
                ok = false,
                statusCode = -1,
                message = e.message ?: "Webhook request failed",
                url = validation.normalizedUrl,
            )
        } finally {
            conn?.disconnect()
        }

        _lastResult.value = result
        result
    }
}
