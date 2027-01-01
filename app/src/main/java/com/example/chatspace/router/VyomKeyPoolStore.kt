package com.example.chatspace.router

import android.content.Context
import android.content.SharedPreferences
import com.example.chatspace.model.ChatKeystoreCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class VyomKeyPoolStore(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    // In-memory sliding window for 1-minute RPM calculation (timestamps in ms)
    private val recentRequestTimestamps = ConcurrentHashMap<String, MutableList<Long>>()

    fun getRoutingMode(): RoutingMode {
        val raw = prefs.getString(KEY_ROUTING_MODE, RoutingMode.BALANCED.name)
        return try {
            RoutingMode.valueOf(raw ?: RoutingMode.BALANCED.name)
        } catch (_: Exception) {
            RoutingMode.BALANCED
        }
    }

    fun setRoutingMode(mode: RoutingMode) {
        prefs.edit().putString(KEY_ROUTING_MODE, mode.name).apply()
    }

    fun getPinnedKeyId(): String? = prefs.getString(KEY_PINNED_KEY_ID, null)

    fun setPinnedKeyId(id: String?) {
        if (id == null) {
            prefs.edit().remove(KEY_PINNED_KEY_ID).apply()
        } else {
            prefs.edit().putString(KEY_PINNED_KEY_ID, id).apply()
        }
    }

    fun getLastCatalogSyncMs(): Long = prefs.getLong(KEY_LAST_CATALOG_SYNC, 0L)

    fun getCatalogFeedUrl(): String =
        prefs.getString(KEY_CATALOG_FEED_URL, VyomModelDiscovery.DEFAULT_CATALOG_FEED_URL)
            ?.takeIf { it.isNotBlank() }
            ?: VyomModelDiscovery.DEFAULT_CATALOG_FEED_URL

    fun setCatalogFeedUrl(url: String) {
        prefs.edit().putString(KEY_CATALOG_FEED_URL, url.trim()).apply()
    }

    @Synchronized
    fun saveSyncedCatalog(entries: List<SyncedProviderOverlay>, syncedAtMs: Long) {
        val array = JSONArray()
        for (e in entries) {
            val modelsArr = JSONArray()
            e.models.forEach { modelsArr.put(it) }
            array.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("displayName", e.displayName)
                    put("baseUrl", e.baseUrl)
                    put("models", modelsArr)
                    put("tier", e.tier.name)
                    put("isKeyless", e.isKeyless)
                },
            )
        }
        prefs.edit()
            .putString(KEY_SYNCED_CATALOG, array.toString())
            .putLong(KEY_LAST_CATALOG_SYNC, syncedAtMs)
            .apply()
    }

    @Synchronized
    fun loadSyncedCatalog(): List<SyncedProviderOverlay> {
        val raw = prefs.getString(KEY_SYNCED_CATALOG, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val list = mutableListOf<SyncedProviderOverlay>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val modelsArr = obj.optJSONArray("models") ?: JSONArray()
                val models = buildList {
                    for (j in 0 until modelsArr.length()) {
                        val m = modelsArr.optString(j)
                        if (m.isNotBlank()) add(m)
                    }
                }
                val tier = runCatching {
                    ProviderTier.valueOf(obj.optString("tier", ProviderTier.FREE_TIER.name))
                }.getOrDefault(ProviderTier.FREE_TIER)
                list.add(
                    SyncedProviderOverlay(
                        id = obj.optString("id"),
                        displayName = obj.optString("displayName"),
                        baseUrl = obj.optString("baseUrl"),
                        models = models,
                        tier = tier,
                        isKeyless = obj.optBoolean("isKeyless", false),
                    ),
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun loadKeys(): List<PoolKeyConfig> {
        val rawJson = prefs.getString(KEY_POOL_KEYS, null) ?: return emptyList()
        return try {
            val array = JSONArray(rawJson)
            val list = mutableListOf<PoolKeyConfig>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val providerName = obj.optString("provider", ProviderPreset.CUSTOM_OPENAI.name)
                val provider = try {
                    ProviderPreset.valueOf(providerName)
                } catch (_: Exception) {
                    ProviderPreset.CUSTOM_OPENAI
                }
                val liveModels = obj.optJSONArray("cachedLiveModels")?.let { arr ->
                    buildList {
                        for (j in 0 until arr.length()) {
                            val m = arr.optString(j)
                            if (m.isNotBlank()) add(m)
                        }
                    }
                } ?: emptyList()

                list.add(
                    PoolKeyConfig(
                        id = obj.getString("id"),
                        provider = provider,
                        label = obj.optString("label", ""),
                        encryptedApiKey = obj.optString("encryptedApiKey", ""),
                        keyMaskedPreview = obj.optString("keyMaskedPreview", ""),
                        baseUrl = obj.optString("baseUrl", provider.defaultBaseUrl),
                        modelId = obj.optString("modelId", provider.defaultModels.firstOrNull() ?: ""),
                        rpmLimit = obj.optInt("rpmLimit", provider.defaultRpm),
                        rpdLimit = obj.optInt("rpdLimit", provider.defaultRpd),
                        cooldownUntilMs = obj.optLong("cooldownUntilMs", 0L),
                        lastFailureReason = obj.optString("lastFailureReason", "").takeIf { it.isNotEmpty() },
                        lastFailureHttpCode = if (obj.has("lastFailureHttpCode")) obj.getInt("lastFailureHttpCode") else null,
                        isEnabled = obj.optBoolean("isEnabled", true),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        cachedLiveModels = liveModels,
                        isKeyless = obj.optBoolean("isKeyless", provider.isKeyless),
                        lastSyncedMs = obj.optLong("lastSyncedMs", 0L),
                    ),
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveKey(
        provider: ProviderPreset,
        label: String,
        rawApiKey: String,
        customBaseUrl: String? = null,
        customModelId: String? = null,
        customRpm: Int? = null,
        customRpd: Int? = null,
        cachedLiveModels: List<String> = emptyList(),
        lastSyncedMs: Long = 0L,
    ): PoolKeyConfig {
        val cleanKey = rawApiKey.trim()
        val encrypted = ChatKeystoreCrypto.encryptString(cleanKey)
        val preview = ChatKeystoreCrypto.maskApiKey(cleanKey)
        val resolvedModel = customModelId?.trim()?.ifBlank { null }
            ?: cachedLiveModels.firstOrNull()
            ?: provider.defaultModels.first()
        val newKey = PoolKeyConfig(
            provider = provider,
            label = label.trim().ifBlank { "${provider.displayName} Key" },
            encryptedApiKey = encrypted,
            keyMaskedPreview = preview,
            baseUrl = customBaseUrl?.trim()?.ifBlank { null } ?: provider.defaultBaseUrl,
            modelId = resolvedModel,
            rpmLimit = customRpm ?: provider.defaultRpm,
            rpdLimit = customRpd ?: provider.defaultRpd,
            cachedLiveModels = cachedLiveModels,
            isKeyless = false,
            lastSyncedMs = lastSyncedMs,
        )
        val existing = loadKeys().toMutableList()
        existing.add(newKey)
        persistKeys(existing)
        return newKey
    }

    @Synchronized
    fun saveKeylessEntry(
        provider: ProviderPreset,
        cachedLiveModels: List<String> = emptyList(),
        recommendedModel: String? = null,
        lastSyncedMs: Long = System.currentTimeMillis(),
    ): PoolKeyConfig {
        val existing = loadKeys().toMutableList()
        val idx = existing.indexOfFirst { it.provider == provider && it.isKeyless }
        val resolvedModel = recommendedModel?.trim()?.ifBlank { null }
            ?: cachedLiveModels.firstOrNull()
            ?: provider.defaultModels.first()

        if (idx >= 0) {
            val updated = existing[idx].copy(
                isEnabled = true,
                modelId = if (existing[idx].modelId.isBlank()) resolvedModel else existing[idx].modelId,
                cachedLiveModels = cachedLiveModels.ifEmpty { existing[idx].cachedLiveModels },
                lastSyncedMs = lastSyncedMs,
                cooldownUntilMs = 0L,
                lastFailureReason = null,
            )
            existing[idx] = updated
            persistKeys(existing)
            return updated
        }

        val entry = PoolKeyConfig(
            provider = provider,
            label = provider.displayName,
            encryptedApiKey = "",
            keyMaskedPreview = "No key needed",
            baseUrl = provider.defaultBaseUrl,
            modelId = resolvedModel,
            rpmLimit = provider.defaultRpm,
            rpdLimit = provider.defaultRpd,
            isEnabled = true,
            cachedLiveModels = cachedLiveModels,
            isKeyless = true,
            lastSyncedMs = lastSyncedMs,
        )
        existing.add(entry)
        persistKeys(existing)
        return entry
    }

    @Synchronized
    fun updateKeyModel(id: String, modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        val existing = loadKeys().toMutableList()
        val idx = existing.indexOfFirst { it.id == id }
        if (idx >= 0) {
            existing[idx] = existing[idx].copy(modelId = clean)
            persistKeys(existing)
        }
    }

    @Synchronized
    fun updateKey(key: PoolKeyConfig) {
        val existing = loadKeys().toMutableList()
        val idx = existing.indexOfFirst { it.id == key.id }
        if (idx >= 0) {
            existing[idx] = key
            persistKeys(existing)
        }
    }

    @Synchronized
    fun deleteKey(id: String) {
        val existing = loadKeys().toMutableList()
        existing.removeAll { it.id == id }
        persistKeys(existing)
        if (getPinnedKeyId() == id) {
            setPinnedKeyId(null)
        }
    }

    @Synchronized
    fun toggleKey(id: String, enabled: Boolean) {
        val existing = loadKeys().toMutableList()
        val idx = existing.indexOfFirst { it.id == id }
        if (idx >= 0) {
            existing[idx] = existing[idx].copy(isEnabled = enabled)
            persistKeys(existing)
        }
    }

    @Synchronized
    fun setKeyCooldown(id: String, cooldownUntilMs: Long, reason: String?, httpCode: Int?) {
        val existing = loadKeys().toMutableList()
        val idx = existing.indexOfFirst { it.id == id }
        if (idx >= 0) {
            existing[idx] = existing[idx].copy(
                cooldownUntilMs = cooldownUntilMs,
                lastFailureReason = reason,
                lastFailureHttpCode = httpCode,
            )
            persistKeys(existing)
        }
    }

    fun decryptKey(key: PoolKeyConfig): String? {
        if (key.isKeyless) return key.provider.anonymousKeySentinel.orEmpty()
        if (key.encryptedApiKey.isBlank()) return null
        return try {
            ChatKeystoreCrypto.decryptString(key.encryptedApiKey)
        } catch (_: Exception) {
            null
        }
    }

    fun recordKeyUsage(id: String, inputTokens: Int, outputTokens: Int, latencyMs: Long) {
        val now = System.currentTimeMillis()

        // 1. Sliding window RPM
        val list = recentRequestTimestamps.getOrPut(id) { mutableListOf() }
        synchronized(list) {
            list.add(now)
            list.removeAll { now - it > 60_000L }
        }

        // 2. Daily requests & tokens in SharedPreferences
        val currentDay = now / (24 * 3600 * 1000L)
        val storedDay = prefs.getLong("${KEY_METRICS_DAY}_$id", 0L)
        val dailyReqs = if (storedDay == currentDay) {
            prefs.getInt("${KEY_DAILY_REQS}_$id", 0) + 1
        } else {
            1
        }
        val totalReqs = prefs.getLong("${KEY_TOTAL_REQS}_$id", 0L) + 1
        val totalInTok = prefs.getLong("${KEY_TOTAL_IN_TOK}_$id", 0L) + inputTokens
        val totalOutTok = prefs.getLong("${KEY_TOTAL_OUT_TOK}_$id", 0L) + outputTokens

        val oldAvgLat = prefs.getLong("${KEY_AVG_LATENCY}_$id", latencyMs)
        val newAvgLat = if (oldAvgLat == 0L) latencyMs else (oldAvgLat * 3 + latencyMs) / 4

        prefs.edit()
            .putLong("${KEY_METRICS_DAY}_$id", currentDay)
            .putInt("${KEY_DAILY_REQS}_$id", dailyReqs)
            .putLong("${KEY_TOTAL_REQS}_$id", totalReqs)
            .putLong("${KEY_TOTAL_IN_TOK}_$id", totalInTok)
            .putLong("${KEY_TOTAL_OUT_TOK}_$id", totalOutTok)
            .putLong("${KEY_AVG_LATENCY}_$id", newAvgLat)
            .putLong("${KEY_LAST_USED}_$id", now)
            .apply()
    }

    fun getMetrics(id: String): KeyUsageMetrics {
        val now = System.currentTimeMillis()
        val currentDay = now / (24 * 3600 * 1000L)
        val storedDay = prefs.getLong("${KEY_METRICS_DAY}_$id", 0L)

        val rpm = recentRequestTimestamps[id]?.let { list ->
            synchronized(list) {
                list.removeAll { now - it > 60_000L }
                list.size
            }
        } ?: 0

        val rpd = if (storedDay == currentDay) prefs.getInt("${KEY_DAILY_REQS}_$id", 0) else 0

        return KeyUsageMetrics(
            keyId = id,
            requestsMinute = rpm,
            requestsToday = rpd,
            totalRequests = prefs.getLong("${KEY_TOTAL_REQS}_$id", 0L),
            totalInputTokens = prefs.getLong("${KEY_TOTAL_IN_TOK}_$id", 0L),
            totalOutputTokens = prefs.getLong("${KEY_TOTAL_OUT_TOK}_$id", 0L),
            avgLatencyMs = prefs.getLong("${KEY_AVG_LATENCY}_$id", 0L),
            lastUsedTimestamp = prefs.getLong("${KEY_LAST_USED}_$id", 0L),
        )
    }

    private fun persistKeys(keys: List<PoolKeyConfig>) {
        val array = JSONArray()
        for (k in keys) {
            val liveModelsArr = JSONArray()
            k.cachedLiveModels.forEach { liveModelsArr.put(it) }
            val obj = JSONObject().apply {
                put("id", k.id)
                put("provider", k.provider.name)
                put("label", k.label)
                put("encryptedApiKey", k.encryptedApiKey)
                put("keyMaskedPreview", k.keyMaskedPreview)
                put("baseUrl", k.baseUrl)
                put("modelId", k.modelId)
                put("rpmLimit", k.rpmLimit)
                put("rpdLimit", k.rpdLimit)
                put("cooldownUntilMs", k.cooldownUntilMs)
                k.lastFailureReason?.let { put("lastFailureReason", it) }
                k.lastFailureHttpCode?.let { put("lastFailureHttpCode", it) }
                put("isEnabled", k.isEnabled)
                put("createdAtMs", k.createdAtMs)
                put("cachedLiveModels", liveModelsArr)
                put("isKeyless", k.isKeyless)
                put("lastSyncedMs", k.lastSyncedMs)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_POOL_KEYS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "vyom_freellm_key_pool"
        private const val KEY_POOL_KEYS = "pool_keys_v1"
        private const val KEY_ROUTING_MODE = "smart_routing_mode"
        private const val KEY_PINNED_KEY_ID = "pinned_key_id"
        private const val KEY_SYNCED_CATALOG = "synced_catalog_v1"
        private const val KEY_LAST_CATALOG_SYNC = "last_catalog_sync_ms"
        private const val KEY_CATALOG_FEED_URL = "catalog_feed_url"

        private const val KEY_METRICS_DAY = "metrics_day"
        private const val KEY_DAILY_REQS = "daily_reqs"
        private const val KEY_TOTAL_REQS = "total_reqs"
        private const val KEY_TOTAL_IN_TOK = "total_in_tok"
        private const val KEY_TOTAL_OUT_TOK = "total_out_tok"
        private const val KEY_AVG_LATENCY = "avg_latency"
        private const val KEY_LAST_USED = "last_used"
    }
}
