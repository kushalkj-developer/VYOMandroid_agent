package com.example.live

import android.graphics.Bitmap
import android.net.Uri
import com.example.ui.a2ui.A2uiDocument
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Gemini prebuilt multi-voice presets mapped to locale tags, pitch tuning, and concise tone labels.
 * All 14 entries map to distinct prebuilt Gemini TTS voice names.
 */
enum class VoiceStylePreset(
    val displayName: String,
    val shortLabel: String,
    val localeTag: String,
    val pitch: Float,
    val geminiVoiceName: String,
    val toneTag: String,
) {
    US_CRISP("US Crisp", "US", "en-US", 0.96f, "Charon", "Informative"),
    UK_BUTLER("British Butler", "UK", "en-GB", 0.90f, "Orus", "Firm"),
    AU_CALM("Australian Calm", "AU", "en-AU", 0.98f, "Iapetus", "Clear"),
    IN_CLEAR("Indian Clear", "IN", "en-IN", 1.00f, "Fenrir", "Excitable"),
    DEEP_TACTICAL("Deep Tactical", "TAC", "en-US", 0.80f, "Algenib", "Gravelly"),
    AOEDE_BREEZY("Aoede", "AOE", "en-US", 1.04f, "Aoede", "Breezy"),
    KORE_FIRM("Kore", "KOR", "en-US", 1.02f, "Kore", "Firm"),
    PUCK_UPBEAT("Puck", "PCK", "en-US", 1.03f, "Puck", "Upbeat"),
    LEDA_YOUTHFUL("Leda", "LED", "en-US", 1.06f, "Leda", "Youthful"),
    ZEPHYR_BRIGHT("Zephyr", "ZEP", "en-US", 1.05f, "Zephyr", "Bright"),
    DESPINA_SMOOTH("Despina", "DSP", "en-GB", 1.01f, "Despina", "Smooth"),
    SULAFAT_WARM("Sulafat", "SUL", "en-US", 0.99f, "Sulafat", "Warm"),
    ENCELADUS_BREATHY("Enceladus", "ENC", "en-GB", 0.94f, "Enceladus", "Breathy"),
    GACRUX_MATURE("Gacrux", "GAC", "en-US", 0.88f, "Gacrux", "Mature");

    fun toLocale(): Locale = Locale.forLanguageTag(localeTag)
}

data class JarvisTask(
    val id: String,
    val title: String,
    val completed: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

object JarvisTasksCodec {
    fun encodeJson(tasks: List<JarvisTask>): String {
        val arr = JSONArray()
        tasks.forEach { task ->
            arr.put(
                JSONObject().apply {
                    put("id", task.id)
                    put("title", task.title)
                    put("completed", task.completed)
                    put("createdAtMillis", task.createdAtMillis)
                },
            )
        }
        return arr.toString()
    }

    fun decodeJson(raw: String?): List<JarvisTask> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isEmpty()) continue
                    add(
                        JarvisTask(
                            id = obj.optString("id").ifBlank { "task_${i}_${System.currentTimeMillis()}" },
                            title = title,
                            completed = obj.optBoolean("completed", false),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

sealed interface LiveVisualCard {
    data class WeatherCard(
        val city: String,
        val temperatureC: Int,
        val condition: String,
        val highC: Int,
        val lowC: Int,
        val windKmh: Int,
    ) : LiveVisualCard

    data class MapCard(
        val destination: String,
    ) : LiveVisualCard

    data class TimerCard(
        val label: String,
        val durationSeconds: Int,
    ) : LiveVisualCard

    data class PhotoCard(
        val label: String,
        val preview: Bitmap? = null,
    ) : LiveVisualCard

    data class CalendarCard(
        val title: String,
        val startMillis: Long? = null,
    ) : LiveVisualCard

    data class TaskCard(
        val taskId: String,
        val title: String,
        val completed: Boolean,
    ) : LiveVisualCard

    data class NoteCard(
        val content: String,
    ) : LiveVisualCard

    data class MediaCard(
        val title: String,
        val subtitle: String,
        val kind: MediaKind,
        val url: String? = null,
    ) : LiveVisualCard

    data class DynamicHudCard(
        val document: A2uiDocument,
    ) : LiveVisualCard
}

enum class MediaKind(val badge: String) {
    IMAGE("IMAGE"),
    FILE("FILE"),
    YOUTUBE("YOUTUBE"),
    CAMERA("CAMERA"),
    SCREEN("SCREEN"),
}

sealed interface LiveMediaAttachment {
    val label: String
    val kind: MediaKind

    data class ImageAttachment(
        override val label: String,
        val uri: Uri? = null,
        val bitmap: Bitmap? = null,
        override val kind: MediaKind = MediaKind.IMAGE,
    ) : LiveMediaAttachment

    data class FileAttachment(
        override val label: String,
        val mimeType: String,
        val textPreview: String? = null,
        val inlineBytes: ByteArray? = null,
        override val kind: MediaKind = MediaKind.FILE,
    ) : LiveMediaAttachment

    data class YouTubeAttachment(
        override val label: String,
        val url: String,
        val videoId: String,
        val title: String,
        val author: String,
        override val kind: MediaKind = MediaKind.YOUTUBE,
    ) : LiveMediaAttachment
}

enum class LiveMessageSender {
    USER,
    JARVIS,
    SYSTEM,
}

data class LiveChatMessage(
    val id: String = "msg_${System.nanoTime()}",
    val sender: LiveMessageSender,
    val text: String,
    val viaVoice: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
    val card: LiveVisualCard? = null,
    val isStreaming: Boolean = false,
    val routeBadge: String? = null,
    val modelName: String? = null,
)

data class LiveSessionState(
    val active: Boolean = false,
    val micMuted: Boolean = false,
    val paused: Boolean = false,
    val cameraSharing: Boolean = false,
    val useFrontCamera: Boolean = false,
    val screenSharing: Boolean = false,
    val geminiLiveScreenShareActive: Boolean = false,
    val pendingAttachment: LiveMediaAttachment? = null,
    val heavyToolsPaused: Boolean = false,
    val pausedToolNames: List<String> = emptyList(),
    val noticeMessage: String? = null,
    val turnCount: Int = 0,
    val rollingSummaryActive: Boolean = false,
)
