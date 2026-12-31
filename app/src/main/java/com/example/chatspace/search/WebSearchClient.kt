package com.example.chatspace.search

import com.example.chatspace.model.ChatKeystoreCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class SearchProviderType(val displayName: String, val endpointHint: String, val requiresKey: Boolean) {
    TAVILY("Tavily", "https://api.tavily.com/search", true),
    SERPER("Serper", "https://google.serper.dev/search", true),
    BRAVE("Brave Search", "https://api.search.brave.com/res/v1/web/search", true),
    SEARXNG("SearXNG", "https://your-searxng.example/search", false),
    CUSTOM_REST("Custom REST", "https://search.example/api", true),
}

data class WebSearchConfig(
    val provider: SearchProviderType = SearchProviderType.TAVILY,
    val endpointUrl: String = "",
    val keyPreview: String = "",
    val enabled: Boolean = false,
) {
    val isReady: Boolean
        get() = enabled && endpointUrl.isNotBlank() && (!provider.requiresKey || keyPreview.isNotBlank())
}

data class SearchSource(
    val title: String,
    val url: String,
    val snippet: String = "",
)

/**
 * Pluggable real HTTP web search client supporting Tavily, Serper, Brave Search,
 * SearXNG, and Custom REST endpoints. All fields start empty; keys stay encrypted.
 */
class WebSearchClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun search(
        query: String,
        config: WebSearchConfig,
        apiKey: String,
        maxResults: Int = 5,
    ): Result<List<SearchSource>> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Search query is empty."))
        val base = config.endpointUrl.trim()
        if (base.isBlank()) return@withContext Result.failure(IllegalArgumentException("Search endpoint URL is required."))
        if (config.provider.requiresKey && apiKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Search API key is required for ${config.provider.displayName}."))
        }

        runCatching {
            val req = when (config.provider) {
                SearchProviderType.TAVILY -> {
                    val body = JSONObject().apply {
                        put("api_key", apiKey.trim())
                        put("query", q)
                        put("max_results", maxResults)
                    }
                    Request.Builder()
                        .url(base)
                        .header("Content-Type", "application/json")
                        .post(body.toString().toRequestBody(JSON_TYPE))
                        .build()
                }
                SearchProviderType.SERPER -> {
                    val body = JSONObject().apply {
                        put("q", q)
                        put("num", maxResults)
                    }
                    Request.Builder()
                        .url(base)
                        .header("X-API-KEY", apiKey.trim())
                        .header("Content-Type", "application/json")
                        .post(body.toString().toRequestBody(JSON_TYPE))
                        .build()
                }
                SearchProviderType.BRAVE -> {
                    val enc = URLEncoder.encode(q, "UTF-8")
                    val sep = if (base.contains("?")) "&" else "?"
                    Request.Builder()
                        .url("$base${sep}q=$enc&count=$maxResults")
                        .header("X-Subscription-Token", apiKey.trim())
                        .header("Accept", "application/json")
                        .get()
                        .build()
                }
                SearchProviderType.SEARXNG -> {
                    val enc = URLEncoder.encode(q, "UTF-8")
                    val sep = if (base.contains("?")) "&" else "?"
                    Request.Builder()
                        .url("$base${sep}q=$enc&format=json")
                        .header("Accept", "application/json")
                        .get()
                        .build()
                }
                SearchProviderType.CUSTOM_REST -> {
                    val enc = URLEncoder.encode(q, "UTF-8")
                    val sep = if (base.contains("?")) "&" else "?"
                    Request.Builder()
                        .url("$base${sep}q=$enc")
                        .header("Authorization", "Bearer ${apiKey.trim()}")
                        .header("Accept", "application/json")
                        .get()
                        .build()
                }
            }

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Web search failed (HTTP ${resp.code}): ${raw.take(140)}")
                }
                parseResults(config.provider, raw, maxResults)
            }
        }
    }

    internal fun parseResults(
        provider: SearchProviderType,
        rawJson: String,
        maxResults: Int,
    ): List<SearchSource> {
        val root = JSONObject(rawJson)
        val arr: JSONArray? = when (provider) {
            SearchProviderType.TAVILY -> root.optJSONArray("results")
            SearchProviderType.SERPER -> root.optJSONArray("organic")
            SearchProviderType.BRAVE -> root.optJSONObject("web")?.optJSONArray("results")
            SearchProviderType.SEARXNG -> root.optJSONArray("results")
            SearchProviderType.CUSTOM_REST -> root.optJSONArray("results") ?: root.optJSONArray("items")
        }
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), maxResults)) {
                val item = arr.optJSONObject(i) ?: continue
                val url = item.optString("url").ifBlank { item.optString("link") }.trim()
                if (url.isEmpty()) continue
                val title = item.optString("title").ifBlank { url }.trim()
                val snippet = item.optString("content")
                    .ifBlank { item.optString("snippet") }
                    .ifBlank { item.optString("description") }
                    .trim()
                    .take(280)
                add(SearchSource(title = title, url = url, snippet = snippet))
            }
        }
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun maskKey(raw: String): String = ChatKeystoreCrypto.maskApiKey(raw)
    }
}
