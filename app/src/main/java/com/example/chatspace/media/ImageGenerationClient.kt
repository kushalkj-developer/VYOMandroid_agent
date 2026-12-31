package com.example.chatspace.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.providers.ChatHttpErrorFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeneratedImageResult(
    val uriString: String,
    val mimeType: String,
    val displayName: String,
)

/**
 * Generates images via configured OpenAI-compatible (`/images/generations`) or Gemini BYO
 * providers and saves them directly to Android Gallery via MediaStore (zero broad storage permissions).
 */
class ImageGenerationClient(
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
    ): Result<GeneratedImageResult> = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Image prompt is empty."))
        if (!config.capabilities.imageGen) {
            return@withContext Result.failure(
                IllegalStateException("Selected model does not have Image Gen enabled in Settings > Models."),
            )
        }
        val baseUrl = ChatHttpErrorFormatter.normalizeBaseUrl(config.baseUrl)
        val modelId = config.modelId.trim()
        if (baseUrl.isBlank() || modelId.isBlank() || apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Provider Base URL, Model ID, and API key are required for image generation."),
            )
        }

        runCatching {
            val imageBytesAndMime = when {
                config.apiType.isOpenAiCompatible -> callOpenAiImages(baseUrl, modelId, apiKey, cleanPrompt)
                config.apiType == ProviderApiType.GEMINI || config.apiType == ProviderApiType.VYOM_GEMINI_REUSE ->
                    callGeminiImageGen(baseUrl, modelId, apiKey, cleanPrompt)
                else -> error("Image generation is not supported for ${config.apiType.displayName}.")
            }
            val fileName = "vyom_img_${System.currentTimeMillis()}.png"
            val savedUri = saveBytesToGallery(context, imageBytesAndMime.first, imageBytesAndMime.second, fileName)
            GeneratedImageResult(
                uriString = savedUri.toString(),
                mimeType = imageBytesAndMime.second,
                displayName = fileName,
            )
        }
    }

    private fun callOpenAiImages(
        baseUrl: String,
        modelId: String,
        apiKey: String,
        prompt: String,
    ): Pair<ByteArray, String> {
        val body = JSONObject().apply {
            put("model", modelId)
            put("prompt", prompt)
            put("n", 1)
            put("response_format", "b64_json")
        }
        val req = Request.Builder()
            .url("$baseUrl/images/generations")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(ChatHttpErrorFormatter.format(resp.code, raw))
            val data = JSONObject(raw).optJSONArray("data") ?: error("No image data returned.")
            val first = data.optJSONObject(0) ?: error("Empty image array.")
            val b64 = first.optString("b64_json")
            if (b64.isNotBlank()) {
                return Base64.decode(b64, Base64.DEFAULT) to "image/png"
            }
            val remoteUrl = first.optString("url")
            if (remoteUrl.isNotBlank()) {
                val imgReq = Request.Builder().url(remoteUrl).get().build()
                client.newCall(imgReq).execute().use { imgResp ->
                    val bytes = imgResp.body?.bytes() ?: error("Failed downloading generated image.")
                    val mime = imgResp.header("Content-Type") ?: "image/png"
                    return bytes to mime
                }
            }
            error("Image response did not contain b64_json or url.")
        }
    }

    private fun callGeminiImageGen(
        baseUrl: String,
        modelId: String,
        apiKey: String,
        prompt: String,
    ): Pair<ByteArray, String> {
        val cleanModel = modelId.removePrefix("models/")
        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    },
                ),
            )
            put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("IMAGE").put("TEXT")),
            )
        }
        val req = Request.Builder()
            .url("$baseUrl/models/$cleanModel:generateContent")
            .header("x-goog-api-key", apiKey.trim())
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(ChatHttpErrorFormatter.format(resp.code, raw))
            val parts = JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: error("No image parts returned.")
            for (i in 0 until parts.length()) {
                val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                val data = inline.optString("data")
                val mime = inline.optString("mimeType", "image/png")
                if (data.isNotBlank()) {
                    return Base64.decode(data, Base64.DEFAULT) to mime
                }
            }
            error("Model did not return inline image data.")
        }
    }

    private fun saveBytesToGallery(
        context: Context,
        bytes: ByteArray,
        mimeType: String,
        displayName: String,
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/VYOM")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore entry for generated image.")
        resolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
        } ?: error("Failed writing generated image bytes.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
