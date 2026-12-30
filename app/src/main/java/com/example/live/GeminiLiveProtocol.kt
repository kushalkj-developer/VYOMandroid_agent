package com.example.live

import android.graphics.Bitmap
import android.util.Base64
import com.example.vyomcore.VyomDeveloperInfo
import com.example.vyomcore.VyomLiveScreenShareKeyContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class GeminiLiveFunctionCall(
    val id: String,
    val name: String,
    val args: JSONObject,
)

sealed interface GeminiLiveServerEvent {
    data object SetupComplete : GeminiLiveServerEvent
    data class AudioChunk(val pcm24kBytes: ByteArray) : GeminiLiveServerEvent
    data class AssistantTranscript(val text: String) : GeminiLiveServerEvent
    data class UserTranscript(val text: String) : GeminiLiveServerEvent
    data object Interrupted : GeminiLiveServerEvent
    data object TurnComplete : GeminiLiveServerEvent
    data class ToolCalls(val calls: List<GeminiLiveFunctionCall>) : GeminiLiveServerEvent
    data class ServerError(val code: Int?, val message: String) : GeminiLiveServerEvent
}

/**
 * Pure-Kotlin / JSON protocol codec and frame-delta throttle for Gemini Live
 * (`models/gemini-live-1`) bidirectional WebSocket sessions during Screen Share.
 */
object GeminiLiveProtocol {

    const val WS_ENDPOINT_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    const val MODEL_NAME = VyomLiveScreenShareKeyContract.MODEL_GEMINI_LIVE_1
    const val INPUT_AUDIO_MIME = "audio/pcm;rate=16000"
    const val INPUT_IMAGE_MIME = "image/jpeg"
    const val MAX_FRAME_WIDTH_PX = 720
    const val FRAME_JPEG_QUALITY = 60
    const val MIN_FRAME_INTERVAL_MS = 1000L
    const val DEFAULT_FRAME_DELTA_THRESHOLD = 0.035f

    val ACCESSIBILITY_TOOL_NAMES = listOf(
        "tap_screen",
        "swipe_screen",
        "type_text",
        "press_back",
        "press_home",
        "open_app",
    )

    fun buildWebSocketUrl(apiKey: String): String {
        val cleanKey = apiKey.trim()
        val encoded = URLEncoder.encode(cleanKey, "UTF-8")
        return "$WS_ENDPOINT_URL?key=$encoded"
    }

    fun buildBilingualScreenShareSystemPrompt(
        customDirective: String = "",
    ): String = buildString {
        appendLine("You are VYOM, the user's friendly personal AI voice companion with live Android Screen Share awareness.")
        appendLine(VyomDeveloperInfo.SYSTEM_PROMPT_DIRECTIVE)
        appendLine("Language rule: Speak naturally in the exact language the user uses — English, Hindi, or Hinglish — with warm, concise, human voice responses (usually 1-3 short sentences unless detail is requested).")
        appendLine("Screen Share grounding: Live compressed frames of the user's phone screen are streaming at 1 FPS. Describe only what is actually visible on screen, and call accessibility tools ONLY when the user clearly asks you to tap, swipe, type, navigate, or open an app.")
        appendLine("SAFETY GUARD (STRICT): Never interact with, tap, type into, or read sensitive credentials from UPI/payment apps (Google Pay, PhonePe, Paytm, BHIM), banking apps, authenticator apps, password/OTP/PIN fields, or Android System Settings (com.android.settings). Refuse unsafe requests politely.")
        if (customDirective.isNotBlank()) {
            appendLine("Behavior & Voice Directive: ${customDirective.trim()}")
        }
    }.trim()

    fun buildSetupPayloadJson(
        voiceName: String,
        systemPrompt: String = buildBilingualScreenShareSystemPrompt(),
    ): String {
        val cleanVoice = voiceName.trim().ifBlank { "Puck" }

        val generationConfig = JSONObject().apply {
            put("responseModalities", JSONArray().put("AUDIO"))
            put(
                "speechConfig",
                JSONObject().put(
                    "voiceConfig",
                    JSONObject().put(
                        "prebuiltVoiceConfig",
                        JSONObject().put("voiceName", cleanVoice),
                    ),
                ),
            )
        }

        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", systemPrompt)),
        )

        val functionDeclarations = JSONArray().apply {
            put(
                funcDecl(
                    name = "tap_screen",
                    description = "Tap a coordinate or UI target on the user's current Android screen. Coordinates accept 0..1000 normalized screen units or pixels.",
                    properties = JSONObject()
                        .put("x", prop("NUMBER", "Horizontal coordinate (0..1000 normalized or pixel X)."))
                        .put("y", prop("NUMBER", "Vertical coordinate (0..1000 normalized or pixel Y)."))
                        .put("target_label", prop("STRING", "Optional visible button or label text near the target.")),
                    required = listOf("x", "y"),
                ),
            )
            put(
                funcDecl(
                    name = "swipe_screen",
                    description = "Swipe or scroll on the user's screen using start/end coordinates (0..1000 normalized or pixels) or a direction.",
                    properties = JSONObject()
                        .put("start_x", prop("NUMBER", "Start X coordinate."))
                        .put("start_y", prop("NUMBER", "Start Y coordinate."))
                        .put("end_x", prop("NUMBER", "End X coordinate."))
                        .put("end_y", prop("NUMBER", "End Y coordinate."))
                        .put("direction", prop("STRING", "Optional direction shortcut: UP, DOWN, LEFT, or RIGHT.")),
                    required = emptyList(),
                ),
            )
            put(
                funcDecl(
                    name = "type_text",
                    description = "Type text into the currently focused or visible editable field on screen.",
                    properties = JSONObject()
                        .put("text", prop("STRING", "Text to enter into the field."))
                        .put("append", prop("BOOLEAN", "Whether to append instead of replacing existing text."))
                        .put("submit", prop("BOOLEAN", "Whether to submit/send after typing.")),
                    required = listOf("text"),
                ),
            )
            put(
                funcDecl(
                    name = "press_back",
                    description = "Press the Android system Back action.",
                    properties = JSONObject(),
                    required = emptyList(),
                ),
            )
            put(
                funcDecl(
                    name = "press_home",
                    description = "Navigate to the Android Home screen.",
                    properties = JSONObject(),
                    required = emptyList(),
                ),
            )
            put(
                funcDecl(
                    name = "open_app",
                    description = "Open an installed Android app by name (excluding blocked banking/UPI/authenticator/settings apps).",
                    properties = JSONObject()
                        .put("app_name", prop("STRING", "Name of the app to open, e.g. YouTube or WhatsApp.")),
                    required = listOf("app_name"),
                ),
            )
        }

        val setup = JSONObject().apply {
            put("model", MODEL_NAME)
            put("generationConfig", generationConfig)
            put("systemInstruction", systemInstruction)
            put(
                "tools",
                JSONArray().put(
                    JSONObject().put("functionDeclarations", functionDeclarations),
                ),
            )
        }
        return JSONObject().put("setup", setup).toString()
    }

    fun buildAudioChunkJson(pcmBytes: ByteArray, length: Int = pcmBytes.size): String {
        val base64 = Base64.encodeToString(pcmBytes, 0, length.coerceIn(0, pcmBytes.size), Base64.NO_WRAP)
        val chunk = JSONObject()
            .put("mimeType", INPUT_AUDIO_MIME)
            .put("data", base64)
        return JSONObject()
            .put("realtimeInput", JSONObject().put("mediaChunks", JSONArray().put(chunk)))
            .toString()
    }

    fun buildImageChunkJson(jpegBytes: ByteArray): String {
        val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val chunk = JSONObject()
            .put("mimeType", INPUT_IMAGE_MIME)
            .put("data", base64)
        return JSONObject()
            .put("realtimeInput", JSONObject().put("mediaChunks", JSONArray().put(chunk)))
            .toString()
    }

    fun buildToolResponseJson(
        callId: String,
        name: String,
        responsePayload: JSONObject,
    ): String {
        val fnResponse = JSONObject()
            .put("id", callId)
            .put("name", name)
            .put("response", responsePayload)
        return JSONObject()
            .put("toolResponse", JSONObject().put("functionResponses", JSONArray().put(fnResponse)))
            .toString()
    }

    fun parseServerMessages(rawJson: String): List<GeminiLiveServerEvent> {
        val events = mutableListOf<GeminiLiveServerEvent>()
        val root = try {
            JSONObject(rawJson)
        } catch (_: Exception) {
            return events
        }

        if (root.has("setupComplete")) {
            events += GeminiLiveServerEvent.SetupComplete
        }

        root.optJSONObject("error")?.let { err ->
            val code = if (err.has("code")) err.optInt("code") else null
            val msg = err.optString("message").ifBlank { err.optString("status") }.ifBlank { "Gemini Live error" }
            events += GeminiLiveServerEvent.ServerError(code, msg)
        }

        root.optJSONObject("serverContent")?.let { sc ->
            if (sc.optBoolean("interrupted", false)) {
                events += GeminiLiveServerEvent.Interrupted
            }

            sc.optJSONObject("inputTranscription")?.optString("text")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { events += GeminiLiveServerEvent.UserTranscript(it) }

            sc.optJSONObject("outputTranscription")?.optString("text")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { events += GeminiLiveServerEvent.AssistantTranscript(it) }

            sc.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val inlineData = part.optJSONObject("inlineData")
                    if (inlineData != null) {
                        val mime = inlineData.optString("mimeType").lowercase(Locale.US)
                        val b64 = inlineData.optString("data")
                        if (mime.startsWith("audio/pcm") && b64.isNotEmpty()) {
                            runCatching { Base64.decode(b64, Base64.DEFAULT) }
                                .getOrNull()
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { events += GeminiLiveServerEvent.AudioChunk(it) }
                        }
                    }
                    val text = part.optString("text").trim()
                    if (text.isNotEmpty()) {
                        events += GeminiLiveServerEvent.AssistantTranscript(text)
                    }
                }
            }

            if (sc.optBoolean("turnComplete", false)) {
                events += GeminiLiveServerEvent.TurnComplete
            }
        }

        root.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { fnArr ->
            val calls = buildList {
                for (i in 0 until fnArr.length()) {
                    val obj = fnArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty()) continue
                    val id = obj.optString("id").ifBlank { "call_$i" }
                    val args = obj.optJSONObject("args") ?: JSONObject()
                    add(GeminiLiveFunctionCall(id = id, name = name, args = args))
                }
            }
            if (calls.isNotEmpty()) {
                events += GeminiLiveServerEvent.ToolCalls(calls)
            }
        }

        return events
    }

    fun isQuotaOrRateLimitFailure(
        httpStatusCode: Int? = null,
        wsCloseCode: Int? = null,
        reason: String? = null,
    ): Boolean {
        if (httpStatusCode == 429 || wsCloseCode == 1008) return true
        val lower = reason?.lowercase(Locale.US).orEmpty()
        if (lower.isEmpty()) return false
        return lower.contains("429") ||
            lower.contains("quota") ||
            lower.contains("rate limit") ||
            lower.contains("resource_exhausted") ||
            lower.contains("daily limit") ||
            lower.contains("session limit")
    }

    fun downscaleBitmapToMaxWidth(
        bitmap: Bitmap,
        maxWidthPx: Int = MAX_FRAME_WIDTH_PX,
    ): Bitmap {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        if (w <= maxWidthPx) return bitmap
        val ratio = maxWidthPx.toFloat() / w.toFloat()
        val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, maxWidthPx, targetH, true)
    }

    fun encodeJpeg(
        bitmap: Bitmap,
        quality: Int = FRAME_JPEG_QUALITY,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), out)
        return out.toByteArray()
    }

    fun computeLumaGrid(bitmap: Bitmap, gridSize: Int = 12): IntArray {
        val safeGrid = gridSize.coerceIn(4, 32)
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val result = IntArray(safeGrid * safeGrid)
        var idx = 0
        for (gy in 0 until safeGrid) {
            val py = (((gy + 0.5f) / safeGrid) * h).toInt().coerceIn(0, h - 1)
            for (gx in 0 until safeGrid) {
                val px = (((gx + 0.5f) / safeGrid) * w).toInt().coerceIn(0, w - 1)
                val pixel = bitmap.getPixel(px, py)
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                result[idx++] = ((r * 77 + g * 150 + b * 29) ushr 8)
            }
        }
        return result
    }

    fun computeFrameDeltaRatio(previousGrid: IntArray?, currentGrid: IntArray): Float {
        if (previousGrid == null || previousGrid.size != currentGrid.size || currentGrid.isEmpty()) {
            return 1f
        }
        var totalDiff = 0L
        for (i in currentGrid.indices) {
            totalDiff += abs(previousGrid[i] - currentGrid[i])
        }
        return totalDiff.toFloat() / (currentGrid.size.toFloat() * 255f)
    }

    fun shouldTransmitFrame(
        nowMs: Long,
        lastSentMs: Long,
        previousGrid: IntArray?,
        currentGrid: IntArray,
        isUserSpeaking: Boolean,
        minIntervalMs: Long = MIN_FRAME_INTERVAL_MS,
        deltaThreshold: Float = DEFAULT_FRAME_DELTA_THRESHOLD,
    ): Boolean {
        if (lastSentMs > 0L && nowMs - lastSentMs < minIntervalMs) return false
        if (previousGrid == null) return true
        if (isUserSpeaking) return true
        return computeFrameDeltaRatio(previousGrid, currentGrid) >= deltaThreshold
    }

    private fun prop(type: String, description: String): JSONObject =
        JSONObject()
            .put("type", type)
            .put("description", description)

    private fun funcDecl(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>,
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put(
            "parameters",
            JSONObject().apply {
                put("type", "OBJECT")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", JSONArray().apply { required.forEach { put(it) } })
                }
            },
        )
    }
}
