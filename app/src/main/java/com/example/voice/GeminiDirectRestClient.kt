package com.example.voice

import android.graphics.Bitmap
import android.util.Base64
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.TextPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlin.coroutines.coroutineContext

data class ParsedSseChunk(
    val textDelta: String,
    val sources: List<GroundingSource> = emptyList(),
)

data class DirectTtsAudio(
    val bytes: ByteArray,
    val mimeType: String,
)

class GeminiDirectApiException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)

data class ExtendedGeminiVoice(
    val name: String,
    val gender: String,
    val accent: String,
    val pitch: String,
    val languageCode: String,
)

/**
 * Direct HTTPS REST client for user-supplied Gemini API keys.
 *
 * Keys are transmitted exclusively via the `x-goog-api-key` HTTP header (never in URL query
 * strings or logs) and support SSE streaming, multimodal vision/file inputs, optional Google
 * Search grounding, live key validation, and native prebuilt multi-voice TTS synthesis.
 */
object GeminiDirectRestClient {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    const val TTS_MODEL = "gemini-3.1-flash-tts-preview"

    suspend fun verifyApiKey(rawKey: String): ApiKeyTestStatus {
        val apiKey = GeminiApiKeyHelper.sanitizeInput(rawKey)
        if (!GeminiApiKeyHelper.isPlausibleKey(apiKey)) {
            return ApiKeyTestStatus.Error("Enter a valid Gemini API key (at least 20 characters).")
        }
        return withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$BASE_URL?pageSize=5")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    setRequestProperty("x-goog-api-key", apiKey)
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                    val modelCount = try {
                        JSONObject(body).optJSONArray("models")?.length() ?: 0
                    } catch (_: Exception) {
                        0
                    }
                    val summary = if (modelCount > 0) {
                        "Key verified · Gemini models reachable"
                    } else {
                        "Key verified and ready"
                    }
                    ApiKeyTestStatus.Valid(summary)
                } else {
                    val errBody = runCatching {
                        conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                    val serverMsg = extractErrorMessage(errBody)
                    ApiKeyTestStatus.Error(GeminiApiKeyHelper.mapHttpFailure(code, serverMsg))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ApiKeyTestStatus.Error(e.localizedMessage?.take(120) ?: "Network error while verifying key.")
            } finally {
                conn?.disconnect()
            }
        }
    }

    suspend fun streamGenerateContent(
        apiKey: String,
        modelName: String,
        thinkingLevel: String,
        systemInstruction: String,
        history: List<Content>,
        userPrompt: String,
        attachedBitmap: Bitmap? = null,
        fileBytes: ByteArray? = null,
        fileMimeType: String? = null,
        useSearchGrounding: Boolean = false,
        readTimeoutMs: Int = 45_000,
        onChunk: (delta: String, accumulated: String, sources: List<GroundingSource>) -> Unit,
    ): Pair<String, List<GroundingSource>> = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) {
            throw GeminiDirectApiException(401, "No Gemini API key is configured.")
        }

        val payload = buildChatPayloadJson(
            modelName = modelName,
            thinkingLevel = thinkingLevel,
            systemInstruction = systemInstruction,
            history = history,
            userPrompt = userPrompt,
            attachedBitmap = attachedBitmap,
            fileBytes = fileBytes,
            fileMimeType = fileMimeType,
            useSearchGrounding = useSearchGrounding,
        )

        var conn: HttpURLConnection? = null
        val modelsToTry = listOfNotNull(
            modelName,
            "gemini-helium",
            "gemini-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash",
            "gemini-1.5-flash",
        ).distinct()

        var lastException: Exception? = null
        for (tryModel in modelsToTry) {
            try {
                val endpoint = URL("$BASE_URL/$tryModel:streamGenerateContent?alt=sse")
                conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 12_000
                    readTimeout = readTimeoutMs
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "text/event-stream")
                    setRequestProperty("x-goog-api-key", cleanKey)
                }
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(payload)
                    writer.flush()
                }

                val code = conn.responseCode
                if (code == 404 || code == 429) {
                    val errBody = runCatching {
                        conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                    conn.disconnect()
                    lastException = GeminiDirectApiException(code, "Model $tryModel unavailable ($code). Trying fallback.")
                    continue
                }

                if (code !in 200..299) {
                    val errBody = runCatching {
                        conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                    val msg = GeminiApiKeyHelper.mapHttpFailure(code, extractErrorMessage(errBody))
                    throw GeminiDirectApiException(code, msg)
                }

                val accumulated = StringBuilder()
                val sourcesMap = LinkedHashMap<String, GroundingSource>()

                BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        coroutineContext.ensureActive()
                        if (line.startsWith("data:")) {
                            val jsonPart = line.removePrefix("data:").trim()
                            if (jsonPart.isNotEmpty() && jsonPart != "[DONE]") {
                                val parsed = parseSseChunkJson(jsonPart)
                                parsed.sources.forEach { src -> sourcesMap.putIfAbsent(src.uri, src) }
                                if (parsed.textDelta.isNotEmpty()) {
                                    accumulated.append(parsed.textDelta)
                                    onChunk(
                                        parsed.textDelta,
                                        accumulated.toString(),
                                        sourcesMap.values.take(6),
                                    )
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
                return@withContext Pair(accumulated.toString(), sourcesMap.values.toList())
            } catch (e: Exception) {
                conn?.disconnect()
                lastException = e
                if (tryModel == modelsToTry.last()) {
                    throw e
                }
            }
        }
        throw lastException ?: GeminiDirectApiException(500, "All Gemini model endpoints failed.")
    }

    suspend fun synthesizeSpeechAudio(
        apiKey: String,
        text: String,
        voiceName: String,
        timeoutMs: Int = 10_000,
    ): DirectTtsAudio? = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) return@withContext null

        val payload = buildTtsPayloadJson(text = text, voiceName = voiceName)
        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$TTS_MODEL:generateContent")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8_000
                readTimeout = timeoutMs
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("x-goog-api-key", cleanKey)
            }
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext null
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            parseTtsAudioResponse(body)
        } finally {
            conn?.disconnect()
        }
    }

    fun buildChatPayloadJson(
        modelName: String,
        thinkingLevel: String,
        systemInstruction: String,
        history: List<Content>,
        userPrompt: String,
        attachedBitmap: Bitmap? = null,
        fileBytes: ByteArray? = null,
        fileMimeType: String? = null,
        useSearchGrounding: Boolean = false,
    ): String {
        val contentsArr = JSONArray()
        val rawUsable = mutableListOf<Pair<String, JSONArray>>()
        history.forEach { msg ->
            val role = when (msg.role?.lowercase()) {
                "model" -> "model"
                else -> "user"
            }
            val partsArr = JSONArray()
            val textBuf = StringBuilder()
            msg.parts.forEach { part ->
                when (part) {
                    is TextPart -> if (part.text.isNotEmpty()) {
                        textBuf.append(part.text)
                        partsArr.put(JSONObject().put("text", part.text))
                    }
                    is InlineDataPart -> if (part.inlineData.isNotEmpty() && part.mimeType.isNotBlank()) {
                        partsArr.put(
                            JSONObject().put(
                                "inlineData",
                                JSONObject()
                                    .put("mimeType", part.mimeType)
                                    .put("data", Base64.encodeToString(part.inlineData, Base64.NO_WRAP)),
                            ),
                        )
                    }
                    else -> Unit
                }
            }
            val hasInline = partsArr.length() > 0 && (0 until partsArr.length()).any { partsArr.optJSONObject(it)?.has("inlineData") == true }
            if (!hasInline && !ChatHistoryNormalizer.isUsableTurn(role, textBuf.toString())) {
                return@forEach
            }
            if (partsArr.length() > 0) {
                if (rawUsable.isNotEmpty() && rawUsable.last().first == role) {
                    // Collapse consecutive same-role entries by keeping the latest turn.
                    rawUsable[rawUsable.lastIndex] = role to partsArr
                } else {
                    rawUsable.add(role to partsArr)
                }
            }
        }
        while (rawUsable.isNotEmpty() && rawUsable.first().first != "user") {
            rawUsable.removeAt(0)
        }
        if (rawUsable.isNotEmpty() && rawUsable.last().first != "model") {
            rawUsable.removeAt(rawUsable.lastIndex)
        }
        val cappedHistory = if (rawUsable.size > ChatHistoryNormalizer.DEFAULT_MAX_TURNS) {
            val sliced = rawUsable.takeLast(ChatHistoryNormalizer.DEFAULT_MAX_TURNS).toMutableList()
            while (sliced.isNotEmpty() && sliced.first().first != "user") {
                sliced.removeAt(0)
            }
            sliced
        } else {
            rawUsable
        }
        cappedHistory.forEach { (role, partsArr) ->
            contentsArr.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", partsArr),
            )
        }

        val currentParts = JSONArray()
        if (attachedBitmap != null) {
            val stream = ByteArrayOutputStream()
            attachedBitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            val jpegBytes = stream.toByteArray()
            currentParts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", Base64.encodeToString(jpegBytes, Base64.NO_WRAP)),
                ),
            )
        }
        if (fileBytes != null && !fileMimeType.isNullOrBlank()) {
            currentParts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", fileMimeType)
                        .put("data", Base64.encodeToString(fileBytes, Base64.NO_WRAP)),
                ),
            )
        }
        currentParts.put(JSONObject().put("text", userPrompt))
        contentsArr.put(
            JSONObject()
                .put("role", "user")
                .put("parts", currentParts),
        )

        val root = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction)),
                    ),
                )
            }
            put("contents", contentsArr)
            if (useSearchGrounding) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
            // Match thinkingLevel safely to each model's supported values.
            val safeLevel = if (modelName.contains("flash-lite", ignoreCase = true)) {
                thinkingLevel
            } else if (thinkingLevel.equals("MINIMAL", ignoreCase = true)) {
                "LOW"
            } else {
                thinkingLevel
            }
            put(
                "generationConfig",
                JSONObject().put(
                    "thinkingConfig",
                    JSONObject().put("thinkingLevel", safeLevel.uppercase()),
                ),
            )
        }
        return root.toString()
    }

    fun buildTtsPayloadJson(text: String, voiceName: String): String {
        return JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", text)),
                    ),
                ),
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", voiceName),
                            ),
                        ),
                    ),
            )
        }.toString()
    }

    fun parseSseChunkJson(jsonLine: String): ParsedSseChunk {
        return try {
            val root = JSONObject(jsonLine)
            val candidates = root.optJSONArray("candidates") ?: return ParsedSseChunk("")
            val first = candidates.optJSONObject(0) ?: return ParsedSseChunk("")
            val parts = first.optJSONObject("content")?.optJSONArray("parts")
            val textBuf = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) textBuf.append(t)
                }
            }
            val sources = mutableListOf<GroundingSource>()
            val gChunks = first.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
            if (gChunks != null) {
                for (i in 0 until gChunks.length()) {
                    val web = gChunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                    val uri = web.optString("uri").trim()
                    if (uri.isEmpty()) continue
                    val title = web.optString("title").trim().ifEmpty {
                        web.optString("domain").trim().ifEmpty { uri }
                    }
                    sources.add(GroundingSource(title = title, uri = uri))
                }
            }
            ParsedSseChunk(textDelta = textBuf.toString(), sources = sources)
        } catch (_: Exception) {
            ParsedSseChunk("")
        }
    }

    fun parseTtsAudioResponse(jsonBody: String): DirectTtsAudio? {
        return try {
            val root = JSONObject(jsonBody)
            val parts = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return null
            for (i in 0 until parts.length()) {
                val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                val mime = inline.optString("mimeType", "audio/pcm;rate=24000")
                val dataB64 = inline.optString("data", "")
                if (dataB64.isNotBlank()) {
                    val decoded = Base64.decode(dataB64, Base64.DEFAULT)
                    if (decoded.isNotEmpty()) {
                        return DirectTtsAudio(bytes = decoded, mimeType = mime)
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun extractErrorMessage(errBody: String?): String? {
        if (errBody.isNullOrBlank()) return null
        return try {
            JSONObject(errBody).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchExtendedVoices(apiKey: String): List<ExtendedGeminiVoice> = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) return@withContext emptyList()
        var conn: HttpURLConnection? = null
        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/voices")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("x-goog-api-key", cleanKey)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                parseExtendedVoicesJson(body)
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    fun parseExtendedVoicesJson(jsonBody: String): List<ExtendedGeminiVoice> {
        return try {
            val root = JSONObject(jsonBody)
            val arr = root.optJSONArray("voices") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawName = obj.optString("name", "")
                    val cleanName = if (rawName.startsWith("voices/")) rawName.removePrefix("voices/") else rawName
                    val displayName = obj.optString("displayName", cleanName)
                    val gender = obj.optString("gender", "neutral").lowercase(java.util.Locale.US)
                    val accent = obj.optString("accent", obj.optString("naturalness", "standard"))
                    val pitch = obj.optString("pitch", "balanced")
                    val langArr = obj.optJSONArray("languageCodes")
                    val lang = if (langArr != null && langArr.length() > 0) langArr.optString(0, "en-US") else "en-US"
                    if (displayName.isNotBlank()) {
                        add(
                            ExtendedGeminiVoice(
                                name = displayName,
                                gender = gender,
                                accent = accent,
                                pitch = pitch,
                                languageCode = lang,
                            ),
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
