package com.example.chatspace.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.providers.ChatHttpErrorFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeneratedVideoResult(
    val uriString: String,
    val mimeType: String,
    val displayName: String,
    val durationSeconds: Int,
    val aspectRatio: String,
)

data class VideoJobProgress(
    val isRunning: Boolean = false,
    val phaseLabel: String = "",
    val elapsedSeconds: Int = 0,
    val prompt: String = "",
)

sealed interface VeoOperationState {
    data object Pending : VeoOperationState
    data class Completed(val videoUri: String) : VeoOperationState
    data class Failed(val message: String) : VeoOperationState
}

/**
 * Generates videos using the Gemini / Veo BYO REST long-running operation API:
 * 1) POST {baseUrl}/models/{modelId}:predictLongRunning
 * 2) Poll GET {baseUrl}/{operationName} until done == true (cancelable, hard timeout)
 * 3) Download MP4 with x-goog-api-key header and save to MediaStore Movies/VYOM (zero storage perms).
 */
class VideoGenerationClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun generateAndSaveToGallery(
        context: Context,
        prompt: String,
        config: ModelProviderConfig,
        apiKey: String,
        aspectRatio: String = "16:9",
        durationSeconds: Int = 8,
        onProgress: (phaseLabel: String, elapsedSeconds: Int) -> Unit = { _, _ -> },
    ): Result<GeneratedVideoResult> = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Video prompt is empty."))
        }
        if (!config.capabilities.videoGen) {
            return@withContext Result.failure(
                IllegalStateException("Selected model does not have Video Gen enabled."),
            )
        }
        if (config.apiType != ProviderApiType.GEMINI && config.apiType != ProviderApiType.VYOM_GEMINI_REUSE) {
            return@withContext Result.failure(
                IllegalStateException("Video generation currently supports Gemini / Veo BYO REST endpoints only."),
            )
        }
        val baseUrl = ChatHttpErrorFormatter.normalizeBaseUrl(config.baseUrl)
        val modelId = config.modelId.trim().removePrefix("models/")
        if (baseUrl.isBlank() || modelId.isBlank() || apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Base URL, Model ID, and API key are required for video generation."),
            )
        }

        val startMs = System.currentTimeMillis()
        fun elapsedSec(): Int = ((System.currentTimeMillis() - startMs) / 1000L).toInt()

        runCatching {
            onProgress("Submitting video job…", elapsedSec())
            val reqBody = buildPredictRequestJson(
                prompt = cleanPrompt,
                aspectRatio = aspectRatio,
                durationSeconds = durationSeconds,
            )
            val startReq = Request.Builder()
                .url("$baseUrl/models/$modelId:predictLongRunning")
                .header("x-goog-api-key", apiKey.trim())
                .header("Content-Type", "application/json")
                .post(reqBody.toRequestBody(JSON_TYPE))
                .build()

            val operationName = client.newCall(startReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(ChatHttpErrorFormatter.format(resp.code, raw))
                parseOperationName(raw)
            }

            // Poll loop with cancelation and 4-minute hard timeout
            val maxWaitMs = 240_000L
            var videoDownloadUri: String? = null
            while (currentCoroutineContext().isActive) {
                val waited = System.currentTimeMillis() - startMs
                if (waited >= maxWaitMs) {
                    error("Video generation timed out after 4 minutes.")
                }
                onProgress("Generating video…", elapsedSec())
                delay(POLL_INTERVAL_MS)

                val pollUrl = if (operationName.startsWith("http")) {
                    operationName
                } else {
                    "$baseUrl/${operationName.trimStart('/')}"
                }
                val pollReq = Request.Builder()
                    .url(pollUrl)
                    .header("x-goog-api-key", apiKey.trim())
                    .get()
                    .build()

                val opState = client.newCall(pollReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(ChatHttpErrorFormatter.format(resp.code, raw))
                    parseOperationStatus(raw)
                }

                when (opState) {
                    VeoOperationState.Pending -> continue
                    is VeoOperationState.Failed -> error(opState.message)
                    is VeoOperationState.Completed -> {
                        videoDownloadUri = opState.videoUri
                        break
                    }
                }
            }

            val finalUri = videoDownloadUri ?: error("Video generation cancelled.")
            onProgress("Downloading MP4…", elapsedSec())

            val downloadReq = Request.Builder()
                .url(finalUri)
                .header("x-goog-api-key", apiKey.trim())
                .get()
                .build()
            val bytes = client.newCall(downloadReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Failed downloading video (HTTP ${resp.code}).")
                resp.body?.bytes() ?: error("Downloaded video was empty.")
            }

            val fileName = "vyom_video_${System.currentTimeMillis()}.mp4"
            val savedUri = saveVideoToGallery(context, bytes, "video/mp4", fileName)
            GeneratedVideoResult(
                uriString = savedUri.toString(),
                mimeType = "video/mp4",
                displayName = fileName,
                durationSeconds = durationSeconds,
                aspectRatio = aspectRatio,
            )
        }
    }

    internal fun buildPredictRequestJson(
        prompt: String,
        aspectRatio: String,
        durationSeconds: Int,
        resolution: String = "720p",
    ): String {
        val instance = JSONObject().put("prompt", prompt.trim())
        val params = JSONObject().apply {
            put("sampleCount", 1)
            put("aspectRatio", aspectRatio)
            put("durationSeconds", durationSeconds)
            put("resolution", resolution)
        }
        return JSONObject().apply {
            put("instances", JSONArray().put(instance))
            put("parameters", params)
        }.toString()
    }

    internal fun parseOperationName(rawJson: String): String {
        val obj = JSONObject(rawJson)
        val name = obj.optString("name").trim()
        if (name.isEmpty()) error("Video API response did not include an operation name.")
        return name
    }

    internal fun parseOperationStatus(rawJson: String): VeoOperationState {
        val obj = JSONObject(rawJson)
        obj.optJSONObject("error")?.let { err ->
            val msg = err.optString("message").ifBlank { "Video generation failed." }
            return VeoOperationState.Failed(msg)
        }
        if (!obj.optBoolean("done", false)) {
            return VeoOperationState.Pending
        }
        val responseObj = obj.optJSONObject("response")
            ?: return VeoOperationState.Failed("Completed video operation had no response payload.")
        val samples = responseObj.optJSONObject("generateVideoResponse")
            ?.optJSONArray("generatedSamples")
            ?: responseObj.optJSONArray("videos")
            ?: return VeoOperationState.Failed("No generatedSamples returned by video model.")
        val first = samples.optJSONObject(0)
            ?: return VeoOperationState.Failed("Generated video samples array was empty.")
        val uri = first.optJSONObject("video")?.optString("uri").orEmpty()
            .ifBlank { first.optString("uri") }
            .trim()
        return if (uri.isNotEmpty()) {
            VeoOperationState.Completed(uri)
        } else {
            VeoOperationState.Failed("Generated video entry did not include a download URI.")
        }
    }

    private fun saveVideoToGallery(
        context: Context,
        bytes: ByteArray,
        mimeType: String,
        displayName: String,
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/VYOM")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore entry for generated video.")
        resolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
        } ?: error("Failed writing generated video bytes.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    companion object {
        private const val POLL_INTERVAL_MS = 6_000L
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
