package com.example.live

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.system.JarvisDeviceCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private const val MAX_INLINE_FILE_BYTES = 15 * 1024 * 1024
private const val MAX_TEXT_FILE_CHARS = 12_000

/**
 * Zero-permission media/file/YouTube resolver using Android SAF ContentResolver and public YouTube oEmbed.
 */
object LiveMediaResolver {
    private val YOUTUBE_ID_REGEX = Regex(
        """(?:youtube\.com/(?:watch\?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_\-]{11})""",
        RegexOption.IGNORE_CASE,
    )

    fun extractYouTubeVideoId(rawUrl: String): String? {
        val clean = rawUrl.trim()
        return YOUTUBE_ID_REGEX.find(clean)?.groupValues?.getOrNull(1)
    }

    suspend fun resolveYouTubeLink(rawUrl: String): Result<LiveMediaAttachment.YouTubeAttachment> =
        withContext(Dispatchers.IO) {
            val clean = rawUrl.trim()
            val videoId = extractYouTubeVideoId(clean)
                ?: return@withContext Result.failure(IllegalArgumentException("Enter a valid YouTube URL."))
            val normalizedUrl = "https://www.youtube.com/watch?v=$videoId"
            return@withContext try {
                val encoded = URLEncoder.encode(normalizedUrl, "UTF-8")
                val oembedUrl = "https://www.youtube.com/oembed?url=$encoded&format=json"
                val json = JSONObject(httpGet(oembedUrl))
                val title = json.optString("title").ifBlank { "YouTube Video ($videoId)" }
                val author = json.optString("author_name").ifBlank { "YouTube" }
                Result.success(
                    LiveMediaAttachment.YouTubeAttachment(
                        label = title,
                        url = normalizedUrl,
                        videoId = videoId,
                        title = title,
                        author = author,
                    ),
                )
            } catch (_: Exception) {
                Result.success(
                    LiveMediaAttachment.YouTubeAttachment(
                        label = "YouTube Video ($videoId)",
                        url = normalizedUrl,
                        videoId = videoId,
                        title = "YouTube Video ($videoId)",
                        author = "YouTube",
                    ),
                )
            }
        }

    suspend fun resolveDocumentOrImage(
        context: Context,
        uri: Uri,
        capabilities: JarvisDeviceCapabilities,
    ): Result<LiveMediaAttachment> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
        val displayName = queryDisplayName(context, uri) ?: "Attachment"

        if (mime.startsWith("image/")) {
            val bmp = capabilities.loadScaledBitmap(uri, maxDim = 1280)
                ?: return@withContext Result.failure(IllegalStateException("Unable to decode image."))
            return@withContext Result.success(
                LiveMediaAttachment.ImageAttachment(
                    label = displayName,
                    uri = uri,
                    bitmap = bmp,
                ),
            )
        }

        return@withContext try {
            val bytes = resolver.openInputStream(uri)?.use { stream ->
                val raw = stream.readBytes()
                if (raw.size > MAX_INLINE_FILE_BYTES) {
                    return@withContext Result.failure(IllegalArgumentException("File exceeds 15 MB limit."))
                }
                raw
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file."))

            val isText = mime.startsWith("text/") ||
                mime.contains("json") ||
                mime.contains("xml") ||
                mime.contains("csv") ||
                displayName.endsWith(".md", ignoreCase = true) ||
                displayName.endsWith(".txt", ignoreCase = true) ||
                displayName.endsWith(".csv", ignoreCase = true) ||
                displayName.endsWith(".json", ignoreCase = true)

            if (isText) {
                val text = String(bytes, StandardCharsets.UTF_8).take(MAX_TEXT_FILE_CHARS)
                Result.success(
                    LiveMediaAttachment.FileAttachment(
                        label = displayName,
                        mimeType = mime,
                        textPreview = text,
                        inlineBytes = null,
                    ),
                )
            } else {
                Result.success(
                    LiveMediaAttachment.FileAttachment(
                        label = displayName,
                        mimeType = mime,
                        textPreview = null,
                        inlineBytes = bytes,
                    ),
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
