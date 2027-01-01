package com.example.chatspace.router

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

sealed interface ModelDiscoveryResult {
    data class Discovered(
        val models: List<String>,
        val recommendedModel: String,
    ) : ModelDiscoveryResult

    data class AuthFailed(val httpCode: Int, val message: String) : ModelDiscoveryResult

    data class FallbackToPreset(
        val models: List<String>,
        val recommendedModel: String,
        val reason: String,
    ) : ModelDiscoveryResult
}

sealed interface CatalogSyncResult {
    data class Synced(
        val entries: List<SyncedProviderOverlay>,
        val syncedAtMs: Long,
    ) : CatalogSyncResult

    data class Failed(val message: String) : CatalogSyncResult
}

object VyomModelDiscovery {
    const val DEFAULT_CATALOG_FEED_URL = "https://freellmapi.co/models"

    private val discontinuedPatterns = listOf(
        Regex("gemini[-_/]?2\\.5", RegexOption.IGNORE_CASE),
        Regex("llama.*70b", RegexOption.IGNORE_CASE),
        Regex("70b[-_/]?versatile", RegexOption.IGNORE_CASE),
    )

    private val nonChatKeywords = listOf(
        "embed",
        "whisper",
        "tts",
        "audio-transcribe",
        "dall-e",
        "imagen",
        "rerank",
        "moderation",
        "guard",
        "bge-",
        "flux",
        "sdxl",
        "stable-diffusion",
        "speech",
        "kokoro",
        "orpheus",
        "playai",
    )

    fun isAllowedChatModel(modelId: String): Boolean {
        val clean = modelId.trim()
        if (clean.isEmpty()) return false
        if (discontinuedPatterns.any { it.containsMatchIn(clean) }) return false
        val lower = clean.lowercase()
        if (nonChatKeywords.any { lower.contains(it) }) return false
        return true
    }

    suspend fun discoverModels(
        provider: ProviderPreset,
        baseUrl: String,
        rawApiKey: String?,
        isKeyless: Boolean,
    ): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        val normalizedBase = baseUrl.trim().trimEnd('/')
            .removeSuffix("/chat/completions")
            .trimEnd('/')
        val endpoint = "$normalizedBase/models"

        val authToken = when {
            isKeyless -> provider.anonymousKeySentinel
            else -> rawApiKey?.trim()?.takeIf { it.isNotEmpty() }
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL(endpoint)
            if (url.protocol != "https" && !isLocalDevHost(url.host)) {
                return@withContext ModelDiscoveryResult.FallbackToPreset(
                    models = provider.defaultModels.filter(::isAllowedChatModel),
                    recommendedModel = provider.defaultModels.firstOrNull(::isAllowedChatModel) ?: "",
                    reason = "Non-HTTPS URL skipped auto-fetch; using preset models.",
                )
            }

            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                if (!authToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $authToken")
                }
                if (provider == ProviderPreset.OPENROUTER) {
                    setRequestProperty("HTTP-Referer", "https://vyom.ai")
                    setRequestProperty("X-Title", "VYOM Mobile")
                }
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } }.orEmpty()

            if (code == 401 || code == 403) {
                val safeMsg = sanitize(body, rawApiKey)
                return@withContext ModelDiscoveryResult.AuthFailed(
                    httpCode = code,
                    message = if (safeMsg.isNotBlank()) "Invalid API key (HTTP $code): $safeMsg" else "Invalid API key (HTTP $code).",
                )
            }

            if (code !in 200..299) {
                return@withContext fallback(provider, "Endpoint returned HTTP $code; saved preset defaults.")
            }

            val parsed = parseModelsResponse(body)
            val filtered = parsed.filter(::isAllowedChatModel).distinct()
            if (filtered.isEmpty()) {
                return@withContext fallback(provider, "No compatible chat models listed; using preset defaults.")
            }

            val ranked = rankModels(filtered, provider)
            ModelDiscoveryResult.Discovered(
                models = ranked.take(40),
                recommendedModel = ranked.first(),
            )
        } catch (t: Throwable) {
            fallback(provider, sanitize(t.message, rawApiKey).ifBlank { "Auto-fetch unavailable; using preset defaults." })
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    suspend fun syncRemoteCatalog(catalogUrl: String = DEFAULT_CATALOG_FEED_URL): CatalogSyncResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = catalogUrl.trim()
            if (cleanUrl.isBlank()) {
                return@withContext CatalogSyncResult.Failed("Catalog URL is empty.")
            }
            var conn: HttpURLConnection? = null
            try {
                val url = URL(cleanUrl)
                if (url.protocol != "https") {
                    return@withContext CatalogSyncResult.Failed("Only HTTPS catalog URLs are allowed.")
                }

                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 9_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/json")
                }

                val code = conn.responseCode
                if (code !in 200..299) {
                    return@withContext CatalogSyncResult.Failed("Catalog endpoint returned HTTP $code. Using bundled presets.")
                }

                val body = conn.inputStream?.let {
                    BufferedReader(InputStreamReader(it)).use { r -> r.readText() }
                }.orEmpty().trim()

                if (!body.startsWith("{") && !body.startsWith("[")) {
                    return@withContext CatalogSyncResult.Failed(
                        "Remote page is not a JSON catalog feed. Keeping bundled presets — paste a JSON feed URL in Advanced if needed.",
                    )
                }

                val entries = parseCatalogJson(body)
                if (entries.isEmpty()) {
                    return@withContext CatalogSyncResult.Failed(
                        "No compatible provider entries found in feed. Keeping bundled presets.",
                    )
                }

                CatalogSyncResult.Synced(
                    entries = entries,
                    syncedAtMs = System.currentTimeMillis(),
                )
            } catch (t: Throwable) {
                CatalogSyncResult.Failed(
                    "Sync skipped: ${t.message?.take(100) ?: "network unavailable"}. Using bundled presets.",
                )
            } finally {
                runCatching { conn?.disconnect() }
            }
        }

    private fun parseModelsResponse(body: String): List<String> {
        val trimmed = body.trim()
        val ids = mutableListOf<String>()
        runCatching {
            when {
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        when (val item = arr.opt(i)) {
                            is JSONObject -> {
                                val id = item.optString("id")
                                    .ifBlank { item.optString("name") }
                                    .removePrefix("models/")
                                if (id.isNotBlank()) ids.add(id)
                            }
                            is String -> if (item.isNotBlank()) ids.add(item)
                        }
                    }
                }
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        when (val item = arr.opt(i)) {
                            is JSONObject -> {
                                val id = item.optString("id")
                                    .ifBlank { item.optString("name") }
                                    .removePrefix("models/")
                                if (id.isNotBlank()) ids.add(id)
                            }
                            is String -> if (item.isNotBlank()) ids.add(item)
                        }
                    }
                }
            }
        }
        return ids
    }

    private fun parseCatalogJson(body: String): List<SyncedProviderOverlay> {
        val out = mutableListOf<SyncedProviderOverlay>()
        val array = when {
            body.startsWith("[") -> JSONArray(body)
            else -> {
                val root = JSONObject(body)
                root.optJSONArray("providers")
                    ?: root.optJSONArray("data")
                    ?: root.optJSONArray("platforms")
                    ?: JSONArray()
            }
        }

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { obj.optString("name") }.trim()
            val name = obj.optString("displayName").ifBlank { obj.optString("name") }.ifBlank { id }.trim()
            val baseUrl = obj.optString("baseUrl").ifBlank { obj.optString("base_url") }.trim()
            if (id.isBlank() || !baseUrl.startsWith("https://")) continue

            val modelsJson = obj.optJSONArray("models") ?: JSONArray()
            val models = mutableListOf<String>()
            for (j in 0 until modelsJson.length()) {
                val m = when (val item = modelsJson.opt(j)) {
                    is String -> item
                    is JSONObject -> item.optString("id")
                    else -> ""
                }
                if (isAllowedChatModel(m)) models.add(m.trim())
            }
            val isKeyless = obj.optBoolean("keyless", false) || obj.optString("auth").equals("keyless", ignoreCase = true)
            val tierStr = obj.optString("tier").lowercase()
            val tier = when {
                isKeyless || tierStr.contains("keyless") -> ProviderTier.KEYLESS_FREE
                tierStr.contains("paid") -> ProviderTier.PAID_BYO
                else -> ProviderTier.FREE_TIER
            }
            out.add(
                SyncedProviderOverlay(
                    id = id,
                    displayName = name,
                    baseUrl = baseUrl,
                    models = models.distinct().take(20),
                    tier = tier,
                    isKeyless = isKeyless,
                ),
            )
        }
        return out
    }

    private fun rankModels(models: List<String>, provider: ProviderPreset): List<String> {
        val preferredDefaults = provider.defaultModels.map { it.lowercase() }
        return models.sortedWith(
            compareBy<String>(
                { m ->
                    val idx = preferredDefaults.indexOf(m.lowercase())
                    if (idx >= 0) idx else 100
                },
                { m ->
                    val low = m.lowercase()
                    when {
                        low.endsWith(":free") -> 0
                        low.contains("flash") || low.contains("instant") || low.contains("mini") || low.contains("turbo") -> 1
                        low.contains("chat") || low.contains("coder") || low.contains("instruct") -> 2
                        low.contains("r1") || low.contains("reasoner") -> 3
                        else -> 4
                    }
                },
                { it.length },
            ),
        )
    }

    private fun fallback(provider: ProviderPreset, reason: String): ModelDiscoveryResult.FallbackToPreset {
        val cleanDefaults = provider.defaultModels.filter(::isAllowedChatModel)
        return ModelDiscoveryResult.FallbackToPreset(
            models = cleanDefaults,
            recommendedModel = cleanDefaults.firstOrNull() ?: provider.defaultModels.firstOrNull().orEmpty(),
            reason = reason,
        )
    }

    private fun isLocalDevHost(host: String?): Boolean {
        val h = host?.lowercase().orEmpty()
        return h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2"
    }

    private fun sanitize(raw: String?, secret: String?): String {
        var text = raw.orEmpty().replace(Regex("\\s+"), " ").trim()
        if (!secret.isNullOrBlank()) {
            text = text.replace(secret, "***")
        }
        return text.take(140)
    }
}
