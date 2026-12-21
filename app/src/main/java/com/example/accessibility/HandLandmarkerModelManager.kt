package com.example.accessibility

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class HandLandmarkerModelState {
    data object NotDownloaded : HandLandmarkerModelState()
    data class Downloading(
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : HandLandmarkerModelState()
    data class Ready(val modelPath: String) : HandLandmarkerModelState()
    data class Error(val message: String) : HandLandmarkerModelState()
}

/**
 * Manages on-demand HTTPS download & internal storage caching of `hand_landmarker.task`
 * so the APK/Gradle build never requires a bundled 7.8 MB asset file.
 */
object HandLandmarkerModelManager {
    const val MODEL_FILENAME = "hand_landmarker.task"
    const val MODEL_DOWNLOAD_URL =
        "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
    private const val MIN_VALID_MODEL_BYTES = 1_000_000L

    fun modelFile(context: Context): File = File(context.filesDir, MODEL_FILENAME)

    fun isModelReady(context: Context): Boolean {
        val file = modelFile(context)
        return file.exists() && file.isFile && file.length() >= MIN_VALID_MODEL_BYTES
    }

    suspend fun ensureModelDownloaded(
        context: Context,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        val targetFile = modelFile(context)
        if (targetFile.exists() && targetFile.isFile && targetFile.length() >= MIN_VALID_MODEL_BYTES) {
            onProgress(100, targetFile.length(), targetFile.length())
            return@withContext Result.success(targetFile)
        }

        val tempFile = File(context.filesDir, "$MODEL_FILENAME.tmp")
        var connection: HttpURLConnection? = null
        try {
            if (tempFile.exists()) tempFile.delete()
            val url = URL(MODEL_DOWNLOAD_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 45_000
                requestMethod = "GET"
            }
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("Model download failed (HTTP $statusCode)."),
                )
            }

            val totalBytes = connection.contentLengthLong.coerceAtLeast(-1L)
            var downloaded = 0L
            var lastReportedPct = -1

            BufferedInputStream(connection.inputStream, 16 * 1024).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val pct = if (totalBytes > 0L) {
                            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        } else {
                            0
                        }
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            onProgress(pct, downloaded, totalBytes)
                        }
                    }
                    output.fd.sync()
                }
            }

            if (tempFile.length() < MIN_VALID_MODEL_BYTES) {
                tempFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Downloaded model file was incomplete."),
                )
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(100, targetFile.length(), targetFile.length())
            Result.success(targetFile)
        } catch (t: Throwable) {
            tempFile.delete()
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }
}
