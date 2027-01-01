package com.example.connectors

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.example.system.NotificationFeedStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SpotifyTokenExchangeResult(
    val accessToken: String,
    val refreshToken: String,
    val displayName: String,
)

/**
 * Real REST + Android App client for manual App Connectors (Spotify, WhatsApp, Todoist, GitHub, Notion, Slack).
 * Every API-backed connector verifies real credentials before marking Connected.
 */
object AppConnectorApiClient {

    private const val TAG = "AppConnectorApi"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    // region Verification & OAuth
    suspend fun verifyAndConnectToken(
        id: AppConnectorId,
        rawToken: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Token cannot be empty."))
        }
        runCatching {
            when (id) {
                AppConnectorId.SPOTIFY -> {
                    val obj = JSONObject(getJson("https://api.spotify.com/v1/me", mapOf("Authorization" to "Bearer $token")))
                    obj.optString("display_name").ifBlank { obj.optString("id", "Spotify User") }
                }
                AppConnectorId.TODOIST -> {
                    val arr = JSONArray(getJson("https://api.todoist.com/rest/v2/projects", mapOf("Authorization" to "Bearer $token")))
                    "Todoist (${arr.length()} projects)"
                }
                AppConnectorId.GITHUB -> {
                    val obj = JSONObject(
                        getJson(
                            "https://api.github.com/user",
                            mapOf(
                                "Authorization" to "Bearer $token",
                                "Accept" to "application/vnd.github+json",
                            ),
                        ),
                    )
                    "@${obj.optString("login").ifBlank { "github-user" }}"
                }
                AppConnectorId.NOTION -> {
                    val obj = JSONObject(
                        getJson(
                            "https://api.notion.com/v1/users/me",
                            mapOf(
                                "Authorization" to "Bearer $token",
                                "Notion-Version" to "2022-06-28",
                            ),
                        ),
                    )
                    obj.optString("name").ifBlank { "Notion Workspace" }
                }
                AppConnectorId.SLACK -> {
                    val body = "".toRequestBody(null)
                    val req = Request.Builder()
                        .url("https://slack.com/api/auth.test")
                        .addHeader("Authorization", "Bearer $token")
                        .post(body)
                        .build()
                    val respText = httpClient.newCall(req).execute().use { r ->
                        val b = r.body?.string().orEmpty()
                        if (!r.isSuccessful) throw IOException("Slack HTTP ${r.code}")
                        b
                    }
                    val obj = JSONObject(respText)
                    if (!obj.optBoolean("ok", false)) {
                        throw IOException("Slack error: ${obj.optString("error", "invalid_auth")}")
                    }
                    val user = obj.optString("user", "member")
                    val team = obj.optString("team", "Workspace")
                    "$team (@$user)"
                }
                AppConnectorId.WHATSAPP -> "WhatsApp Android Bridge"
            }
        }
    }

    suspend fun exchangeSpotifyPkceCode(
        clientId: String,
        code: String,
        codeVerifier: String,
    ): Result<SpotifyTokenExchangeResult> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("grant_type", "authorization_code")
                .add("code", code.trim())
                .add("redirect_uri", AppConnectorRegistry.SPOTIFY_REDIRECT_URI)
                .add("code_verifier", codeVerifier)
                .build()
            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()
            val tokenJson = httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error_description") }.getOrDefault("")
                    throw IOException(err.ifBlank { "Spotify token exchange failed (HTTP ${resp.code})." })
                }
                JSONObject(raw)
            }
            val accessToken = tokenJson.optString("access_token").trim()
            if (accessToken.isBlank()) throw IOException("Spotify returned an empty access token.")
            val refreshToken = tokenJson.optString("refresh_token").trim()
            val profile = verifyAndConnectToken(AppConnectorId.SPOTIFY, accessToken).getOrThrow()
            SpotifyTokenExchangeResult(
                accessToken = accessToken,
                refreshToken = refreshToken,
                displayName = profile,
            )
        }
    }

    fun buildSpotifyAuthUrl(clientId: String, codeChallenge: String): Uri =
        "https://accounts.spotify.com/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", clientId.trim())
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", AppConnectorRegistry.SPOTIFY_REDIRECT_URI)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", codeChallenge)
            .addQueryParameter("scope", AppConnectorRegistry.SPOTIFY_SCOPES.joinToString(" "))
            .build()
            .let { Uri.parse(it.toString()) }

    fun isWhatsAppInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return listOf("com.whatsapp", "com.whatsapp.w4b").any { pkg ->
            runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
            }.isSuccess
        }
    }
    // endregion

    // region Live Execution
    suspend fun execute(
        context: Context,
        plan: AppConnectorPlanRequest,
        item: AppConnectorUiItem,
        store: AppConnectorsPreferenceStore,
    ): AppConnectorOutcome {
        val def = item.definition
        if (!com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser()) {
            return AppConnectorOutcome(
                connectorId = def.id,
                ok = false,
                isDisabled = true,
                userMessage = "${def.name} connector is coming soon.",
                summary = "${def.name} coming soon",
            )
        }
        if (!item.connected) {
            return AppConnectorOutcome(
                connectorId = def.id,
                ok = false,
                notConnected = true,
                userMessage = "${def.name} is not connected. Open Connectors and manually connect ${def.name} first.",
                summary = "${def.name} not connected",
            )
        }
        if (!item.enabled) {
            return AppConnectorOutcome(
                connectorId = def.id,
                ok = false,
                isDisabled = true,
                userMessage = "${def.name} connector is turned off. Toggle it on in Connectors to use it.",
                summary = "${def.name} disabled",
            )
        }

        return try {
            val result = when (def.id) {
                AppConnectorId.SPOTIFY -> executeSpotify(context, plan, store)
                AppConnectorId.WHATSAPP -> executeWhatsApp(context, plan)
                AppConnectorId.TODOIST -> executeTodoist(plan, store.getToken(AppConnectorId.TODOIST))
                AppConnectorId.GITHUB -> executeGitHub(plan, store.getToken(AppConnectorId.GITHUB))
                AppConnectorId.NOTION -> executeNotion(plan, store.getToken(AppConnectorId.NOTION))
                AppConnectorId.SLACK -> executeSlack(plan, store.getToken(AppConnectorId.SLACK))
            }
            store.recordUsage(def.id, result)
            AppConnectorOutcome(
                connectorId = def.id,
                ok = true,
                groundedContext = result,
                summary = "${def.name}: ${result.lineSequence().firstOrNull().orEmpty().take(90)}",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "App connector ${def.id} failed: ${e.message}", e)
            AppConnectorOutcome(
                connectorId = def.id,
                ok = false,
                userMessage = "${def.name} error: ${e.localizedMessage ?: "Request failed."}",
                summary = "${def.name} error",
            )
        }
    }

    private suspend fun executeSpotify(
        context: Context,
        plan: AppConnectorPlanRequest,
        store: AppConnectorsPreferenceStore,
    ): String = withContext(Dispatchers.IO) {
        val token = resolveSpotifyToken(store)
        if (token.isBlank()) throw IllegalStateException("Spotify token missing. Reconnect Spotify in Connectors.")
        val headers = mapOf("Authorization" to "Bearer $token")
        val lower = plan.query.lowercase(Locale.US)

        if (plan.operation == ConnectorOperation.WRITE) {
            when {
                lower.contains("pause") -> {
                    val req = Request.Builder()
                        .url("https://api.spotify.com/v1/me/player/pause")
                        .addHeader("Authorization", "Bearer $token")
                        .put("".toRequestBody(null))
                        .build()
                    httpClient.newCall(req).execute().use { r ->
                        if (!r.isSuccessful && r.code != 204) throw IOException("Spotify pause failed (HTTP ${r.code})")
                    }
                    return@withContext "Paused Spotify playback."
                }
                lower.contains("next") || lower.contains("skip") -> {
                    val req = Request.Builder()
                        .url("https://api.spotify.com/v1/me/player/next")
                        .addHeader("Authorization", "Bearer $token")
                        .post("".toRequestBody(null))
                        .build()
                    httpClient.newCall(req).execute().use { r ->
                        if (!r.isSuccessful && r.code != 204) throw IOException("Spotify skip failed (HTTP ${r.code})")
                    }
                    return@withContext "Skipped to the next Spotify track."
                }
                lower.contains("previous") -> {
                    val req = Request.Builder()
                        .url("https://api.spotify.com/v1/me/player/previous")
                        .addHeader("Authorization", "Bearer $token")
                        .post("".toRequestBody(null))
                        .build()
                    httpClient.newCall(req).execute().use { r ->
                        if (!r.isSuccessful && r.code != 204) throw IOException("Spotify previous failed (HTTP ${r.code})")
                    }
                    return@withContext "Returned to the previous Spotify track."
                }
                Regex("""^(?:please\s+)?resume(?:\s+spotify)?$""").matches(lower.trim()) -> {
                    val req = Request.Builder()
                        .url("https://api.spotify.com/v1/me/player/play")
                        .addHeader("Authorization", "Bearer $token")
                        .put("".toRequestBody(null))
                        .build()
                    httpClient.newCall(req).execute().use { r ->
                        if (!r.isSuccessful && r.code != 204) throw IOException("Spotify resume failed (HTTP ${r.code})")
                    }
                    return@withContext "Resumed Spotify playback."
                }
            }
        }

        if (lower.contains("playing") || lower.contains("current track") || lower.contains("what song")) {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me/player/currently-playing")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 204) return@withContext "Nothing is currently playing on Spotify."
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IOException("Spotify HTTP ${resp.code}")
                val obj = JSONObject(body)
                val item = obj.optJSONObject("item") ?: return@withContext "Nothing is currently playing on Spotify."
                val title = item.optString("name", "Unknown track")
                val artistsArr = item.optJSONArray("artists")
                val artists = buildList {
                    if (artistsArr != null) {
                        for (i in 0 until artistsArr.length()) {
                            artistsArr.optJSONObject(i)?.optString("name")?.let { add(it) }
                        }
                    }
                }.joinToString(", ")
                val playing = obj.optBoolean("is_playing", false)
                return@withContext "Spotify (${if (playing) "Playing" else "Paused"}): \"$title\" by $artists"
            }
        }

        if (lower.contains("playlist") && !lower.contains("play ")) {
            val obj = JSONObject(getJson("https://api.spotify.com/v1/me/playlists?limit=8", headers))
            val items = obj.optJSONArray("items") ?: return@withContext "No Spotify playlists found."
            val lines = (0 until items.length()).mapNotNull { idx ->
                val pl = items.optJSONObject(idx) ?: return@mapNotNull null
                val name = pl.optString("name", "Playlist")
                val count = pl.optJSONObject("tracks")?.optInt("total", 0) ?: 0
                "${idx + 1}. $name ($count tracks)"
            }
            return@withContext if (lines.isEmpty()) "No Spotify playlists found." else "Your Spotify playlists:\n" + lines.joinToString("\n")
        }

        val searchTerms = plan.query
            .replace(Regex("""(?i)\b(?:play|search|find|listen|to|on|in|my|songs?|tracks?|music|playlists?|spotify)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { "top hits" }
        val url = "https://api.spotify.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", searchTerms)
            .addQueryParameter("type", "track")
            .addQueryParameter("limit", "5")
            .build()
            .toString()
        val obj = JSONObject(getJson(url, headers))
        val items = obj.optJSONObject("tracks")?.optJSONArray("items")
        if (items == null || items.length() == 0) {
            return@withContext "No Spotify tracks found for \"$searchTerms\"."
        }
        val firstTrack = items.optJSONObject(0) ?: return@withContext "No Spotify tracks found for \"$searchTerms\"."
        val firstUri = firstTrack.optString("uri")
        val lines = (0 until items.length()).mapNotNull { idx ->
            val t = items.optJSONObject(idx) ?: return@mapNotNull null
            val name = t.optString("name", "Track")
            val artist = t.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
            "${idx + 1}. $name — $artist (${t.optString("uri")})"
        }

        if (plan.operation == ConnectorOperation.WRITE && firstUri.isNotBlank()) {
            // Try remote Web API playback; if no active device, launch Spotify deep-link on phone.
            val playPayload = JSONObject().put("uris", JSONArray().put(firstUri)).toString()
            val playReq = Request.Builder()
                .url("https://api.spotify.com/v1/me/player/play")
                .addHeader("Authorization", "Bearer $token")
                .put(playPayload.toRequestBody(JSON_MEDIA))
                .build()
            val startedRemotely = runCatching {
                httpClient.newCall(playReq).execute().use { it.isSuccessful }
            }.getOrDefault(false)

            if (!startedRemotely) {
                runCatching {
                    val launch = Intent(Intent.ACTION_VIEW, Uri.parse(firstUri)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(launch)
                }
            }
        }
        "Spotify results for \"$searchTerms\":\n" + lines.joinToString("\n")
    }

    private fun resolveSpotifyToken(store: AppConnectorsPreferenceStore): String {
        val current = store.getToken(AppConnectorId.SPOTIFY)
        val refresh = store.getRefreshToken(AppConnectorId.SPOTIFY)
        val clientId = store.getClientId(AppConnectorId.SPOTIFY)
        if (refresh.isBlank() || clientId.isBlank()) return current
        // Lightweight expiry/refresh check: try /v1/me; if 401 refresh via PKCE refresh token.
        val probe = Request.Builder()
            .url("https://api.spotify.com/v1/me")
            .addHeader("Authorization", "Bearer $current")
            .get()
            .build()
        val valid = runCatching {
            httpClient.newCall(probe).execute().use { it.code != 401 }
        }.getOrDefault(true)
        if (valid) return current

        return runCatching {
            val form = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .add("client_id", clientId)
                .build()
            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()
            val respObj = httpClient.newCall(req).execute().use { r ->
                JSONObject(r.body?.string().orEmpty())
            }
            val nextToken = respObj.optString("access_token").trim()
            if (nextToken.isNotBlank()) {
                store.connectApp(
                    id = AppConnectorId.SPOTIFY,
                    accountLabel = store.loadItems().first { it.definition.id == AppConnectorId.SPOTIFY }.accountLabel,
                    token = nextToken,
                    refreshToken = respObj.optString("refresh_token").ifBlank { refresh },
                    clientId = clientId,
                )
                nextToken
            } else {
                current
            }
        }.getOrDefault(current)
    }

    private fun executeWhatsApp(context: Context, plan: AppConnectorPlanRequest): String {
        val all = NotificationFeedStore.items.value
        val waMessages = all.filter {
            it.appLabel.contains("whatsapp", ignoreCase = true)
        }
        if (plan.operation == ConnectorOperation.SEND) {
            val cleanedText = plan.query
                .replace(Regex("""(?i)\b(?:send|message|tell|text|reply|on|to|via|whatsapp)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { plan.query }
            val sendUri = "https://api.whatsapp.com/send".toHttpUrl().newBuilder()
                .addQueryParameter("text", cleanedText)
                .build()
                .toString()
            val launched = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(sendUri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.isSuccess
            return if (launched) {
                "Opened WhatsApp with your verified message: \"$cleanedText\""
            } else {
                "WhatsApp compose URL ready for: \"$cleanedText\" (install WhatsApp to dispatch directly)."
            }
        }
        if (waMessages.isEmpty()) {
            return "No recent WhatsApp message notifications captured yet."
        }
        return "Recent WhatsApp messages:\n" + waMessages.take(8).mapIndexed { i, n ->
            val sender = n.title.ifBlank { n.appLabel }
            "${i + 1}. $sender: ${n.body.take(160)}"
        }.joinToString("\n")
    }

    private suspend fun executeTodoist(
        plan: AppConnectorPlanRequest,
        token: String,
    ): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) throw IllegalStateException("Todoist token missing.")
        val headers = mapOf("Authorization" to "Bearer $token")
        if (plan.operation == ConnectorOperation.WRITE) {
            val content = plan.query
                .replace(Regex("""(?i)\b(?:add|create|new|task|to|in|on|my|todoist)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { plan.query }
            val payload = JSONObject().put("content", content).toString()
            val created = JSONObject(postJson("https://api.todoist.com/rest/v2/tasks", headers, payload))
            return@withContext "Added task to Todoist: \"${created.optString("content", content)}\"."
        }
        val arr = JSONArray(getJson("https://api.todoist.com/rest/v2/tasks", headers))
        if (arr.length() == 0) return@withContext "You have no active tasks in Todoist."
        val lines = (0 until minOf(arr.length(), 10)).mapNotNull { i ->
            val t = arr.optJSONObject(i) ?: return@mapNotNull null
            val due = t.optJSONObject("due")?.optString("string").orEmpty()
            val duePart = if (due.isNotBlank()) " (due $due)" else ""
            "${i + 1}. ${t.optString("content")}$duePart"
        }
        "Todoist active tasks:\n" + lines.joinToString("\n")
    }

    private suspend fun executeGitHub(
        plan: AppConnectorPlanRequest,
        token: String,
    ): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) throw IllegalStateException("GitHub token missing.")
        val headers = mapOf(
            "Authorization" to "Bearer $token",
            "Accept" to "application/vnd.github+json",
        )
        val lower = plan.query.lowercase(Locale.US)
        if (lower.contains("notification")) {
            val arr = JSONArray(getJson("https://api.github.com/notifications?per_page=8", headers))
            if (arr.length() == 0) return@withContext "No unread GitHub notifications."
            val lines = (0 until arr.length()).mapNotNull { i ->
                val n = arr.optJSONObject(i) ?: return@mapNotNull null
                val repo = n.optJSONObject("repository")?.optString("full_name").orEmpty()
                val title = n.optJSONObject("subject")?.optString("title").orEmpty()
                "${i + 1}. [$repo] $title"
            }
            return@withContext "GitHub notifications:\n" + lines.joinToString("\n")
        }
        if (plan.operation == ConnectorOperation.WRITE) {
            val repoMatch = Regex("""\b([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)\b""").find(plan.query)?.value
            val targetRepo = repoMatch ?: run {
                val arr = JSONArray(getJson("https://api.github.com/user/repos?sort=updated&per_page=1", headers))
                arr.optJSONObject(0)?.optString("full_name").orEmpty()
            }
            if (targetRepo.isBlank()) throw IOException("No GitHub repository found to file the issue in.")
            val issueTitle = plan.query
                .replace(Regex("""(?i)\b(?:create|open|file|add|new|an?|issue|on|in|github)\b"""), " ")
                .replace(targetRepo, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { "Issue from VYOM" }
            val issuePayload = JSONObject().put("title", issueTitle).toString()
            val created = JSONObject(postJson("https://api.github.com/repos/$targetRepo/issues", headers, issuePayload))
            return@withContext "Created GitHub issue #${created.optInt("number")} in $targetRepo: \"${created.optString("title", issueTitle)}\""
        }
        val arr = JSONArray(getJson("https://api.github.com/user/repos?sort=updated&per_page=8", headers))
        if (arr.length() == 0) return@withContext "No GitHub repositories found."
        val lines = (0 until arr.length()).mapNotNull { i ->
            val r = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = r.optString("full_name")
            val desc = r.optString("description").take(80)
            val lang = r.optString("language").ifBlank { "Text" }
            "${i + 1}. $name [$lang]${if (desc.isNotBlank()) " — $desc" else ""}"
        }
        "Your GitHub repositories:\n" + lines.joinToString("\n")
    }

    private suspend fun executeNotion(
        plan: AppConnectorPlanRequest,
        token: String,
    ): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) throw IllegalStateException("Notion secret missing.")
        val headers = mapOf(
            "Authorization" to "Bearer $token",
            "Notion-Version" to "2022-06-28",
        )
        if (plan.operation == ConnectorOperation.WRITE) {
            val title = plan.query
                .replace(Regex("""(?i)\b(?:create|add|new|write|a|an|page|note|entry|in|on|my|notion)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { "VYOM Note" }
            val searchResp = JSONObject(
                postJson(
                    "https://api.notion.com/v1/search",
                    headers,
                    JSONObject().put("page_size", 5).toString(),
                ),
            )
            val results = searchResp.optJSONArray("results")
            val parentObj = (0 until (results?.length() ?: 0)).firstNotNullOfOrNull { idx ->
                results?.optJSONObject(idx)?.takeIf { it.optString("object") == "page" }
            } ?: throw IOException("Share at least one Notion page with your integration first.")
            val pagePayload = JSONObject()
                .put("parent", JSONObject().put("page_id", parentObj.optString("id")))
                .put(
                    "properties",
                    JSONObject().put(
                        "title",
                        JSONObject().put(
                            "title",
                            JSONArray().put(
                                JSONObject().put("text", JSONObject().put("content", title)),
                            ),
                        ),
                    ),
                )
                .toString()
            val created = JSONObject(postJson("https://api.notion.com/v1/pages", headers, pagePayload))
            return@withContext "Created Notion page \"$title\" (${created.optString("url", "saved")})."
        }
        val cleanTerms = plan.query
            .replace(Regex("""(?i)\b(?:search|find|check|in|on|my|notion|notes?|pages?|workspace|for)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val payloadObj = JSONObject().put("page_size", 8)
        if (cleanTerms.isNotBlank()) payloadObj.put("query", cleanTerms)
        val resp = JSONObject(postJson("https://api.notion.com/v1/search", headers, payloadObj.toString()))
        val results = resp.optJSONArray("results") ?: return@withContext "No matching Notion pages found."
        if (results.length() == 0) return@withContext "No matching Notion pages found."
        val lines = (0 until results.length()).mapNotNull { i ->
            val page = results.optJSONObject(i) ?: return@mapNotNull null
            val title = extractNotionTitle(page).ifBlank { page.optString("object", "Page") }
            "${i + 1}. $title"
        }
        "Notion workspace results:\n" + lines.joinToString("\n")
    }

    private fun extractNotionTitle(obj: JSONObject): String {
        val props = obj.optJSONObject("properties") ?: return ""
        val keys = props.keys()
        while (keys.hasNext()) {
            val prop = props.optJSONObject(keys.next()) ?: continue
            if (prop.optString("type") == "title") {
                val arr = prop.optJSONArray("title") ?: continue
                return (0 until arr.length()).joinToString("") {
                    arr.optJSONObject(it)?.optString("plain_text").orEmpty()
                }.trim()
            }
        }
        return ""
    }

    private suspend fun executeSlack(
        plan: AppConnectorPlanRequest,
        token: String,
    ): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) throw IllegalStateException("Slack token missing.")
        val headers = mapOf("Authorization" to "Bearer $token")
        val obj = JSONObject(getJson("https://slack.com/api/conversations.list?limit=15&types=public_channel,private_channel", headers))
        if (!obj.optBoolean("ok", false)) {
            throw IOException("Slack error: ${obj.optString("error", "request_failed")}")
        }
        val channels = obj.optJSONArray("channels") ?: return@withContext "No Slack channels found."
        if (plan.operation == ConnectorOperation.SEND) {
            val channelMatch = Regex("""#([a-zA-Z0-9_-]+)""").find(plan.query)?.groupValues?.getOrNull(1)
            var targetId = ""
            var targetName = ""
            for (i in 0 until channels.length()) {
                val c = channels.optJSONObject(i) ?: continue
                val id = c.optString("id")
                val name = c.optString("name")
                if (channelMatch != null && name.equals(channelMatch, ignoreCase = true)) {
                    targetId = id
                    targetName = name
                    break
                }
                if (targetId.isBlank() && (name.equals("general", ignoreCase = true) || i == 0)) {
                    targetId = id
                    targetName = name
                }
            }
            if (targetId.isBlank()) throw IOException("No writable Slack channel found.")
            val messageText = plan.query
                .replace(Regex("""(?i)\b(?:send|post|message|on|to|in|slack)\b"""), " ")
                .replace(Regex("""#[a-zA-Z0-9_-]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { plan.query }
            val postPayload = JSONObject()
                .put("channel", targetId)
                .put("text", messageText)
                .toString()
            val postResp = JSONObject(postJson("https://slack.com/api/chat.postMessage", headers, postPayload))
            if (!postResp.optBoolean("ok", false)) {
                throw IOException("Slack post error: ${postResp.optString("error", "post_failed")}")
            }
            return@withContext "Posted to #$targetName on Slack: \"$messageText\""
        }
        val lines = (0 until channels.length()).mapNotNull { i ->
            val c = channels.optJSONObject(i) ?: return@mapNotNull null
            val name = c.optString("name", "channel")
            val purpose = c.optJSONObject("topic")?.optString("value").orEmpty().take(70)
            "${i + 1}. #$name${if (purpose.isNotBlank()) " — $purpose" else ""}"
        }
        if (lines.isEmpty()) "No Slack channels found." else "Slack channels:\n" + lines.joinToString("\n")
    }

    private fun getJson(url: String, headers: Map<String, String>): String {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        httpClient.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${body.take(140)}")
            return body
        }
    }

    private fun postJson(url: String, headers: Map<String, String>, jsonBody: String): String {
        val builder = Request.Builder().url(url).post(jsonBody.toRequestBody(JSON_MEDIA))
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        httpClient.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${body.take(140)}")
            return body
        }
    }
    // endregion
}
