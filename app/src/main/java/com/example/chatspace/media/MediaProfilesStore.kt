package com.example.chatspace.media

import android.content.Context
import com.example.chatspace.model.ChatKeystoreCrypto
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ProviderApiType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class ComposerMediaMode(val label: String) {
    TEXT("Text"),
    IMAGE("Image"),
    VIDEO("Video"),
}

enum class MediaProfileKind(val label: String) {
    IMAGE("Image"),
    VIDEO("Video"),
}

enum class MediaApiFormat(val displayName: String, val baseUrlHint: String, val supportsImage: Boolean, val supportsVideo: Boolean) {
    OPENAI_IMAGES(
        displayName = "OpenAI-compatible Images",
        baseUrlHint = "https://api.example.com/v1",
        supportsImage = true,
        supportsVideo = false,
    ),
    GEMINI_REST(
        displayName = "Gemini / Veo BYO REST",
        baseUrlHint = "https://generativelanguage.googleapis.com/v1beta",
        supportsImage = true,
        supportsVideo = true,
    ),
}

/**
 * Dedicated user-configured Image or Video generation API profile.
 * All editable text fields start EMPTY — zero hardcoded model IDs or API keys.
 */
data class MediaGenerationProfile(
    val id: String = UUID.randomUUID().toString(),
    val kind: MediaProfileKind,
    val name: String = "",
    val apiFormat: MediaApiFormat = if (kind == MediaProfileKind.VIDEO) MediaApiFormat.GEMINI_REST else MediaApiFormat.OPENAI_IMAGES,
    val baseUrl: String = "",
    val modelId: String = "",
    val keyPreview: String = "",
    val enabled: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    val displayLabel: String
        get() = name.ifBlank { modelId.ifBlank { apiFormat.displayName } }

    fun toProviderConfig(): ModelProviderConfig = ModelProviderConfig(
        id = id,
        name = name,
        apiType = if (apiFormat == MediaApiFormat.GEMINI_REST) ProviderApiType.GEMINI else ProviderApiType.OPENAI_COMPAT,
        baseUrl = baseUrl,
        modelId = modelId,
        capabilities = ModelCapabilities(
            imageGen = kind == MediaProfileKind.IMAGE,
            videoGen = kind == MediaProfileKind.VIDEO,
        ),
        enabled = enabled,
        keyPreview = keyPreview,
        updatedAtMillis = updatedAtMillis,
    )
}

/**
 * Unified picker option representing either a dedicated [MediaGenerationProfile]
 * or an existing enabled chat [ModelProviderConfig] flagged for image/video generation.
 */
data class MediaModelOption(
    val selectionKey: String,
    val displayLabel: String,
    val subtitle: String,
    val isDedicatedProfile: Boolean,
    val sourceId: String,
    val config: ModelProviderConfig,
)

object MediaModelResolver {
    fun buildImageOptions(
        dedicated: List<MediaGenerationProfile>,
        chatProviders: List<ModelProviderConfig>,
    ): List<MediaModelOption> {
        val fromDedicated = dedicated
            .filter { it.kind == MediaProfileKind.IMAGE && it.enabled }
            .map { p ->
                MediaModelOption(
                    selectionKey = "profile:${p.id}",
                    displayLabel = p.displayLabel,
                    subtitle = "${p.apiFormat.displayName} · ${p.modelId}",
                    isDedicatedProfile = true,
                    sourceId = p.id,
                    config = p.toProviderConfig(),
                )
            }
        val fromChat = chatProviders
            .filter { it.enabled && it.capabilities.imageGen }
            .map { c ->
                MediaModelOption(
                    selectionKey = "chat:${c.id}",
                    displayLabel = c.displayLabel,
                    subtitle = "Chat provider · ${c.modelId.ifBlank { c.apiType.displayName }}",
                    isDedicatedProfile = false,
                    sourceId = c.id,
                    config = c,
                )
            }
        return fromDedicated + fromChat
    }

    fun buildVideoOptions(
        dedicated: List<MediaGenerationProfile>,
        chatProviders: List<ModelProviderConfig>,
    ): List<MediaModelOption> {
        val fromDedicated = dedicated
            .filter { it.kind == MediaProfileKind.VIDEO && it.enabled }
            .map { p ->
                MediaModelOption(
                    selectionKey = "profile:${p.id}",
                    displayLabel = p.displayLabel,
                    subtitle = "${p.apiFormat.displayName} · ${p.modelId}",
                    isDedicatedProfile = true,
                    sourceId = p.id,
                    config = p.toProviderConfig(),
                )
            }
        val fromChat = chatProviders
            .filter { it.enabled && it.capabilities.videoGen }
            .map { c ->
                MediaModelOption(
                    selectionKey = "chat:${c.id}",
                    displayLabel = c.displayLabel,
                    subtitle = "Chat provider · ${c.modelId.ifBlank { c.apiType.displayName }}",
                    isDedicatedProfile = false,
                    sourceId = c.id,
                    config = c,
                )
            }
        return fromDedicated + fromChat
    }
}

object MediaProfileCodec {
    fun encode(list: List<MediaGenerationProfile>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("kind", p.kind.name)
                    put("name", p.name)
                    put("apiFormat", p.apiFormat.name)
                    put("baseUrl", p.baseUrl)
                    put("modelId", p.modelId)
                    put("keyPreview", p.keyPreview)
                    put("enabled", p.enabled)
                    put("updatedAtMillis", p.updatedAtMillis)
                },
            )
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<MediaGenerationProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { continue }
                    val kind = runCatching {
                        MediaProfileKind.valueOf(o.optString("kind", MediaProfileKind.IMAGE.name))
                    }.getOrDefault(MediaProfileKind.IMAGE)
                    val format = runCatching {
                        MediaApiFormat.valueOf(o.optString("apiFormat"))
                    }.getOrDefault(
                        if (kind == MediaProfileKind.VIDEO) MediaApiFormat.GEMINI_REST else MediaApiFormat.OPENAI_IMAGES,
                    )
                    add(
                        MediaGenerationProfile(
                            id = id,
                            kind = kind,
                            name = o.optString("name", ""),
                            apiFormat = format,
                            baseUrl = o.optString("baseUrl", ""),
                            modelId = o.optString("modelId", ""),
                            keyPreview = o.optString("keyPreview", ""),
                            enabled = o.optBoolean("enabled", true),
                            updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Local Keystore AES-256-GCM encrypted storage for dedicated Image & Video generation API profiles
 * and selected composer media model IDs.
 */
class MediaProfilesStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "vyom_chat_space").apply { mkdirs() }
    private val profilesFile = File(dir, "media_profiles.enc")
    private val keysDir = File(dir, "media_keys").apply { mkdirs() }
    private val prefs = appContext.getSharedPreferences("vyom_media_studio_prefs", Context.MODE_PRIVATE)

    @Synchronized
    fun loadProfiles(): List<MediaGenerationProfile> {
        if (!profilesFile.exists()) return emptyList()
        val raw = runCatching {
            String(ChatKeystoreCrypto.decryptBytes(profilesFile.readBytes()), StandardCharsets.UTF_8)
        }.getOrNull() ?: return emptyList()
        return MediaProfileCodec.decode(raw)
    }

    @Synchronized
    fun saveProfiles(list: List<MediaGenerationProfile>) {
        val enc = ChatKeystoreCrypto.encryptBytes(MediaProfileCodec.encode(list).toByteArray(StandardCharsets.UTF_8))
        profilesFile.writeBytes(enc)
    }

    @Synchronized
    fun saveApiKey(profileId: String, rawApiKey: String) {
        val safe = profileId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val file = File(keysDir, "$safe.enc")
        file.writeBytes(ChatKeystoreCrypto.encryptBytes(rawApiKey.trim().toByteArray(StandardCharsets.UTF_8)))
    }

    @Synchronized
    fun loadApiKey(profileId: String): String {
        val safe = profileId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val file = File(keysDir, "$safe.enc")
        if (!file.exists()) return ""
        return runCatching {
            String(ChatKeystoreCrypto.decryptBytes(file.readBytes()), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    @Synchronized
    fun deleteApiKey(profileId: String) {
        val safe = profileId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        File(keysDir, "$safe.enc").delete()
    }

    fun getSelectedImageKey(): String? = prefs.getString("selected_image_key", null)
    fun setSelectedImageKey(key: String?) {
        prefs.edit().apply {
            if (key.isNullOrBlank()) remove("selected_image_key") else putString("selected_image_key", key)
        }.apply()
    }

    fun getSelectedVideoKey(): String? = prefs.getString("selected_video_key", null)
    fun setSelectedVideoKey(key: String?) {
        prefs.edit().apply {
            if (key.isNullOrBlank()) remove("selected_video_key") else putString("selected_video_key", key)
        }.apply()
    }

    fun getVideoAspectRatio(): String = prefs.getString("video_aspect_ratio", "16:9") ?: "16:9"
    fun setVideoAspectRatio(ratio: String) {
        prefs.edit().putString("video_aspect_ratio", ratio).apply()
    }

    fun getVideoDurationSeconds(): Int = prefs.getInt("video_duration_seconds", 8)
    fun setVideoDurationSeconds(seconds: Int) {
        prefs.edit().putInt("video_duration_seconds", seconds).apply()
    }
}
