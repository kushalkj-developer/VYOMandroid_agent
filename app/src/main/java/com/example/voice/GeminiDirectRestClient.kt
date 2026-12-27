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
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class ParsedSseChunk(
    val textDelta: String,
    val sources: List<GroundingSource> = emptyList(),
    val finishReason: String? = null,
    val totalTokens: Int = 0,
)

data class DirectStreamResult(
    val text: String,
    val sources: List<GroundingSource> = emptyList(),
    val finishReason: String? = null,
    val totalTokens: Int = 0,
)

data class DirectTtsAudio(
    val bytes: ByteArray,
    val mimeType: String,
)

data class DirectGeneratedImage(
    val bytes: ByteArray,
    val mimeType: String,
)

data class DirectVideoOperation(
    val operationName: String,
    val rawJson: String,
)

class GeminiDirectApiException(
    val statusCode: Int,
    override val message: String,
    val isInvalidKey: Boolean = false,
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
 * strings or logs) and support dynamic API model discovery plus slot-isolated Text, Image
 * Generation, Video Generation, Audio (TTS), and Transcription calls.
 */
object GeminiDirectRestClient {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    suspend fun verifyApiKey(rawKey: String): ApiKeyTestStatus {
        val apiKey = GeminiApiKeyHelper.sanitizeInput(rawKey)
        if (!GeminiApiKeyHelper.isPlausibleKey(apiKey)) {
            return ApiKeyTestStatus.Error("Enter a valid Gemini API key (at least 20 characters).")
        }
        return fetchAvailableModels(apiKey).fold(
            onSuccess = { models ->
                val summary = if (models.isNotEmpty()) {
                    "Key verified · ${models.size} API models available across slots"
                } else {
                    "Key verified · no compatible models returned by API"
                }
                ApiKeyTestStatus.Valid(summary)
            },
            onFailure = { err ->
                ApiKeyTestStatus.Error(err.message?.take(140) ?: "Unable to verify Gemini API key.")
            },
        )
    }

    suspend fun fetchAvailableModels(rawKey: String): Result<List<GeminiAvailableModel>> {
        val apiKey = GeminiApiKeyHelper.sanitizeInput(rawKey)
        if (!GeminiApiKeyHelper.isPlausibleKey(apiKey)) {
            return Result.failure(
                GeminiDirectApiException(400, "Enter a valid Gemini API key (at least 20 characters).", isInvalidKey = true),
            )
        }
        return withContext(Dispatchers.IO) {
            val collected = LinkedHashMap<String, GeminiAvailableModel>()
            var pageToken: String? = null
            var pages = 0
            try {
                do {
                    var conn: HttpURLConnection? = null
                    try {
                        val tokenQuery = pageToken?.takeIf { it.isNotBlank() }?.let {
                            "&pageToken=${java.net.URLEncoder.encode(it, "UTF-8")}"
                        }.orEmpty()
                        val url = URL("$BASE_URL?pageSize=100$tokenQuery")
                        conn = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 10_000
                            readTimeout = 14_000
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("x-goog-api-key", apiKey)
                        }
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            val errBody = runCatching {
                                conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                            }.getOrNull()
                            val serverMsg = extractErrorMessage(errBody)
                            val invalidKey = code in 401..403 ||
                                (code == 400 && (serverMsg?.contains("API_KEY", ignoreCase = true) == true || serverMsg?.contains("api key", ignoreCase = true) == true))
                            return@withContext Result.failure(
                                GeminiDirectApiException(code, GeminiApiKeyHelper.mapHttpFailure(code, serverMsg), isInvalidKey = invalidKey),
                            )
                        }
                        val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                        parseAvailableModelsJson(body).forEach { model ->
                            collected.putIfAbsent(model.id.lowercase(Locale.US), model)
                        }
                        pageToken = runCatching {
                            JSONObject(body).optString("nextPageToken", "").takeIf { it.isNotBlank() }
                        }.getOrNull()
                        pages++
                    } finally {
                        conn?.disconnect()
                    }
                } while (!pageToken.isNullOrBlank() && pages < 5)

                Result.success(sortModelsForDisplay(collected.values.toList()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(
                    GeminiDirectApiException(
                        statusCode = 0,
                        message = e.localizedMessage?.take(120) ?: "Network error while fetching Gemini models.",
                    ),
                )
            }
        }
    }

    fun parseAvailableModelsJson(jsonBody: String): List<GeminiAvailableModel> {
        return try {
            val root = JSONObject(jsonBody)
            val arr = root.optJSONArray("models") ?: return emptyList()
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawName = obj.optString("name", "").trim()
                    if (rawName.isEmpty()) continue
                    val id = GeminiModelSelector.normalizeModelId(rawName)
                    if (id.isEmpty()) continue

                    val methods = readStringArray(obj.optJSONArray("supportedGenerationMethods"))
                    if (methods.isEmpty()) continue

                    val inMods = readStringArray(obj.optJSONArray("inputModalities"))
                    val outMods = readStringArray(obj.optJSONArray("outputModalities"))
                    val desc = obj.optString("description", "").trim()
                    val displayName = obj.optString("displayName", id).trim().ifEmpty { id }
                    val state = obj.optString("state", "").trim()
                    val deprecatedFlag = obj.optBoolean("deprecated", false)
                    val supportsThinking = obj.optBoolean("thinking", false)

                    if (GeminiModelSelector.isUtilityOrDeprecatedModel(
                            modelId = id,
                            displayName = displayName,
                            description = desc,
                            supportedMethods = methods,
                            state = state,
                            deprecatedFlag = deprecatedFlag,
                        )
                    ) {
                        continue
                    }

                    val candidate = GeminiAvailableModel(
                        id = id,
                        displayName = displayName,
                        description = desc,
                        inputTokenLimit = obj.optInt("inputTokenLimit", 0),
                        outputTokenLimit = obj.optInt("outputTokenLimit", 0),
                        supportedMethods = methods,
                        inputModalities = inMods,
                        outputModalities = outMods,
                        supportsThinking = supportsThinking,
                    )
                    if (GeminiModelSelector.supportedSlotsForModel(candidate).isNotEmpty()) {
                        add(candidate)
                    }
                }
            }
            GeminiModelSelector.deduplicateModels(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (j in 0 until arr.length()) {
                val item = arr.optString(j, "").trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    private fun sortModelsForDisplay(models: List<GeminiAvailableModel>): List<GeminiAvailableModel> =
        GeminiModelSelector.deduplicateModels(models).sortedBy { it.id.lowercase(Locale.US) }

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
        thinkingSupported: Boolean = false,
        readTimeoutMs: Int = 45_000,
        onChunk: (delta: String, accumulated: String, sources: List<GroundingSource>) -> Unit,
    ): DirectStreamResult = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) {
            throw GeminiDirectApiException(401, "No Gemini API key is configured.", isInvalidKey = true)
        }
        val targetModel = GeminiModelSelector.normalizeModelId(modelName)
        if (targetModel.isEmpty()) {
            throw GeminiDirectApiException(400, "No Gemini model is selected for this slot.")
        }
        if (GeminiModelSelector.isUtilityOrDeprecatedModel(targetModel)) {
            throw GeminiDirectApiException(404, "Model '$targetModel' is deprecated or unavailable.")
        }

        val payload = buildChatPayloadJson(
            modelName = targetModel,
            thinkingLevel = thinkingLevel,
            systemInstruction = systemInstruction,
            history = history,
            userPrompt = userPrompt,
            attachedBitmap = attachedBitmap,
            fileBytes = fileBytes,
            fileMimeType = fileMimeType,
            useSearchGrounding = useSearchGrounding,
            thinkingSupported = thinkingSupported,
        )

        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$targetModel:streamGenerateContent?alt=sse")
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
            if (code !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                val serverMsg = extractErrorMessage(errBody)
                val invalidKey = code in 401..403 ||
                    (code == 400 && (serverMsg?.contains("API_KEY", ignoreCase = true) == true || serverMsg?.contains("api key", ignoreCase = true) == true))
                val msg = GeminiApiKeyHelper.mapHttpFailure(code, serverMsg)
                throw GeminiDirectApiException(code, msg, isInvalidKey = invalidKey)
            }

            val accumulated = StringBuilder()
            val sourcesMap = LinkedHashMap<String, GroundingSource>()
            var lastFinishReason: String? = null
            var maxTotalTokens = 0

            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    coroutineContext.ensureActive()
                    if (line.startsWith("data:")) {
                        val jsonPart = line.removePrefix("data:").trim()
                        if (jsonPart.isNotEmpty() && jsonPart != "[DONE]") {
                            val parsed = parseSseChunkJson(jsonPart)
                            if (!parsed.finishReason.isNullOrBlank()) {
                                lastFinishReason = parsed.finishReason
                            }
                            if (parsed.totalTokens > maxTotalTokens) {
                                maxTotalTokens = parsed.totalTokens
                            }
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
            DirectStreamResult(
                text = accumulated.toString(),
                sources = sourcesMap.values.toList(),
                finishReason = lastFinishReason,
                totalTokens = maxTotalTokens,
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Ultra-low-latency structured JSON call for the autonomous mobile agent loop using the
     * user's assigned Text slot model.
     */
    suspend fun generateAgentJsonFast(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        prompt: String,
        attachedBitmap: Bitmap? = null,
        maxOutputTokens: Int = 1024,
        thinkingSupported: Boolean = false,
        timeoutMs: Int = 8_500,
    ): String? = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) return@withContext null
        val targetModel = GeminiModelSelector.normalizeModelId(modelName)
        if (targetModel.isEmpty() || GeminiModelSelector.isUtilityOrDeprecatedModel(targetModel)) {
            return@withContext null
        }

        val payload = buildAgentJsonPayloadJson(
            modelName = targetModel,
            systemInstruction = systemInstruction,
            prompt = prompt,
            attachedBitmap = attachedBitmap,
            maxOutputTokens = maxOutputTokens,
            thinkingSupported = thinkingSupported,
        )

        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$targetModel:generateContent")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5_000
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
            extractGenerateContentText(body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun buildAgentJsonPayloadJson(
        modelName: String,
        systemInstruction: String,
        prompt: String,
        attachedBitmap: Bitmap? = null,
        maxOutputTokens: Int = 1024,
        thinkingSupported: Boolean = false,
    ): String {
        val currentParts = JSONArray()
        if (attachedBitmap != null) {
            val stream = ByteArrayOutputStream()
            attachedBitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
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
        currentParts.put(JSONObject().put("text", prompt))

        val genConfig = JSONObject()
            .put("responseMimeType", "application/json")
            .put("maxOutputTokens", maxOutputTokens.coerceIn(512, 2048))
            .put("temperature", 0.1)

        if (thinkingSupported) {
            val safeLevel = if (modelName.contains("flash-lite", ignoreCase = true)) "MINIMAL" else "LOW"
            genConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", safeLevel))
        }

        return JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction)),
                    ),
                )
            }
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", currentParts),
                ),
            )
            put("generationConfig", genConfig)
        }.toString()
    }

    private fun extractGenerateContentText(jsonBody: String): String? {
        return try {
            val root = JSONObject(jsonBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            val first = candidates.optJSONObject(0) ?: return null
            val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return null
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val text = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                if (text.isNotEmpty()) sb.append(text)
            }
            sb.toString().trim('\r', '\n').takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Synthesizes speech using an API-returned model from [ModelWorkSlot.AUDIO].
     */
    suspend fun synthesizeSpeechAudio(
        apiKey: String,
        modelName: String,
        text: String,
        voiceName: String,
        timeoutMs: Int = 10_000,
    ): DirectTtsAudio? = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        val targetModel = GeminiModelSelector.normalizeModelId(modelName)
        if (cleanKey.isEmpty() || targetModel.isEmpty() || GeminiModelSelector.isUtilityOrDeprecatedModel(targetModel)) {
            return@withContext null
        }

        val payload = buildTtsPayloadJson(text = text, voiceName = voiceName)
        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$targetModel:generateContent")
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

    /**
     * Generates an image using an API-returned model from [ModelWorkSlot.IMAGE_GENERATION].
     */
    suspend fun generateImage(
        apiKey: String,
        model: GeminiAvailableModel,
        prompt: String,
        timeoutMs: Int = 45_000,
    ): DirectGeneratedImage = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) {
            throw GeminiDirectApiException(401, "No Gemini API key is configured.", isInvalidKey = true)
        }
        val targetModel = GeminiModelSelector.normalizeModelId(model.id)
        if (targetModel.isEmpty() || ModelWorkSlot.IMAGE_GENERATION !in GeminiModelSelector.supportedSlotsForModel(model)) {
            throw GeminiDirectApiException(400, "Model '$targetModel' does not support Image Generation.")
        }
        val usesPredict = model.supportedMethods.any { it.equals("predict", ignoreCase = true) } &&
            !model.supportedMethods.any { it.equals("generateContent", ignoreCase = true) }
        val actionSuffix = if (usesPredict) "predict" else "generateContent"
        val payload = if (usesPredict) {
            JSONObject()
                .put("instances", JSONArray().put(JSONObject().put("prompt", prompt)))
                .put("parameters", JSONObject().put("sampleCount", 1))
                .toString()
        } else {
            JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", prompt))),
                    ),
                )
                .put(
                    "generationConfig",
                    JSONObject().put("responseModalities", JSONArray().put("IMAGE")),
                )
                .toString()
        }
        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$targetModel:$actionSuffix")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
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
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                throw GeminiDirectApiException(code, GeminiApiKeyHelper.mapHttpFailure(code, extractErrorMessage(errBody)))
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            parseImageResponse(body)
                ?: throw GeminiDirectApiException(502, "No image payload returned by '$targetModel'.")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Initiates video generation using an API-returned model from [ModelWorkSlot.VIDEO_GENERATION].
     */
    suspend fun generateVideo(
        apiKey: String,
        model: GeminiAvailableModel,
        prompt: String,
        timeoutMs: Int = 45_000,
    ): DirectVideoOperation = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) {
            throw GeminiDirectApiException(401, "No Gemini API key is configured.", isInvalidKey = true)
        }
        val targetModel = GeminiModelSelector.normalizeModelId(model.id)
        if (targetModel.isEmpty() || ModelWorkSlot.VIDEO_GENERATION !in GeminiModelSelector.supportedSlotsForModel(model)) {
            throw GeminiDirectApiException(400, "Model '$targetModel' does not support Video Generation.")
        }
        val actionSuffix = if (model.supportedMethods.any { it.equals("predictLongRunning", ignoreCase = true) }) {
            "predictLongRunning"
        } else {
            "generateContent"
        }
        val payload = if (actionSuffix == "predictLongRunning") {
            JSONObject()
                .put("instances", JSONArray().put(JSONObject().put("prompt", prompt)))
                .toString()
        } else {
            JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", prompt))),
                    ),
                )
                .toString()
        }
        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$targetModel:$actionSuffix")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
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
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                throw GeminiDirectApiException(code, GeminiApiKeyHelper.mapHttpFailure(code, extractErrorMessage(errBody)))
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val opName = runCatching { JSONObject(body).optString("name", "") }.getOrDefault("")
            DirectVideoOperation(operationName = opName, rawJson = body)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Transcribes an audio byte payload using an API-returned model from [ModelWorkSlot.TRANSCRIPTION].
     */
    suspend fun transcribeAudio(
        apiKey: String,
        model: GeminiAvailableModel,
        audioBytes: ByteArray,
        audioMimeType: String,
        prompt: String = "Transcribe this audio accurately, preserving punctuation and speaker turns.",
        timeoutMs: Int = 35_000,
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = GeminiApiKeyHelper.sanitizeInput(apiKey)
        if (cleanKey.isEmpty()) {
            throw GeminiDirectApiException(401, "No Gemini API key is configured.", isInvalidKey = true)
        }
        val targetModel = GeminiModelSelector.normalizeModelId(model.id)
        if (targetModel.isEmpty() || ModelWorkSlot.TRANSCRIPTION !in GeminiModelSelector.supportedSlotsForModel(model)) {
            throw GeminiDirectApiException(400, "Model '$targetModel' does not support Transcription.")
        }
        val partsArr = JSONArray()
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", audioMimeType)
                        .put("data", Base64.encodeToString(audioBytes, Base64.NO_WRAP)),
                ),
            )
            .put(JSONObject().put("text", prompt))
        val payload = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", partsArr),
                ),
            )
            .toString()

        var conn: HttpURLConnection? = null
        try {
            val endpoint = URL("$BASE_URL/$targetModel:generateContent")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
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
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                throw GeminiDirectApiException(code, GeminiApiKeyHelper.mapHttpFailure(code, extractErrorMessage(errBody)))
            }
            val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            extractGenerateContentText(body)
                ?: throw GeminiDirectApiException(502, "No transcription text returned by '$targetModel'.")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseImageResponse(jsonBody: String): DirectGeneratedImage? {
        return try {
            val root = JSONObject(jsonBody)
            val predictions = root.optJSONArray("predictions")
            if (predictions != null && predictions.length() > 0) {
                val pred = predictions.optJSONObject(0)
                val b64 = pred?.optString("bytesBase64Encoded", "").orEmpty()
                if (b64.isNotBlank()) {
                    val mime = pred?.optString("mimeType", "image/png").orEmpty().ifBlank { "image/png" }
                    return DirectGeneratedImage(Base64.decode(b64, Base64.DEFAULT), mime)
                }
            }
            val parts = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return null
            for (i in 0 until parts.length()) {
                val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                val mime = inline.optString("mimeType", "image/png")
                val dataB64 = inline.optString("data", "")
                if (dataB64.isNotBlank() && mime.startsWith("image/", ignoreCase = true)) {
                    val decoded = Base64.decode(dataB64, Base64.DEFAULT)
                    if (decoded.isNotEmpty()) return DirectGeneratedImage(decoded, mime)
                }
            }
            null
        } catch (_: Exception) {
            null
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
        thinkingSupported: Boolean = false,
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
            if (thinkingSupported) {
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
                        JSONObject().put("thinkingLevel", safeLevel.uppercase(Locale.US)),
                    ),
                )
            }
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
            val usageTokens = root.optJSONObject("usageMetadata")?.optInt("totalTokenCount", 0) ?: 0
            val candidates = root.optJSONArray("candidates") ?: return ParsedSseChunk("", totalTokens = usageTokens)
            val first = candidates.optJSONObject(0) ?: return ParsedSseChunk("", totalTokens = usageTokens)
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
            val finishReason = first.optString("finishReason", "").takeIf { it.isNotBlank() }
            ParsedSseChunk(
                textDelta = textBuf.toString(),
                sources = sources,
                finishReason = finishReason,
                totalTokens = usageTokens,
            )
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
                    val gender = obj.optString("gender", "neutral").lowercase(Locale.US)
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
