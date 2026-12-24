package com.example.connectors

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

enum class AppConnectorId(
    val wireKey: String,
    val badgeCode: String,
) {
    SPOTIFY("SPOTIFY", "SPOTIFY"),
    WHATSAPP("WHATSAPP", "WA"),
    TODOIST("TODOIST", "TODOIST"),
    GITHUB("GITHUB", "GITHUB"),
    NOTION("NOTION", "NOTION"),
    SLACK("SLACK", "SLACK");

    companion object {
        fun fromWireKey(raw: String?): AppConnectorId? {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            return entries.firstOrNull {
                it.wireKey == clean || it.name == clean || it.badgeCode == clean
            }
        }
    }
}

enum class AppConnectMethod {
    SPOTIFY_OAUTH_OR_TOKEN,
    ANDROID_PERMISSION_BRIDGE,
    API_TOKEN,
}

data class AppConnectorDefinition(
    val id: AppConnectorId,
    val name: String,
    val categoryLabel: String,
    val shortDescription: String,
    val connectMethod: AppConnectMethod,
    val tokenHint: String,
    val setupInstructions: String,
    val capabilities: List<String>,
    val samplePrompts: List<String>,
    val supportsSendGuard: Boolean = false,
)

data class AppConnectorUiItem(
    val definition: AppConnectorDefinition,
    val connected: Boolean = false,
    val enabled: Boolean = false,
    val accountLabel: String = "",
    val lastUsedMillis: Long = 0L,
    val lastResultSummary: String = "",
) {
    val isActiveForAi: Boolean
        get() = connected && enabled
}

data class AppConnectorPlanRequest(
    val connectorId: AppConnectorId,
    val operation: ConnectorOperation,
    val query: String,
)

data class AppConnectorOutcome(
    val connectorId: AppConnectorId,
    val ok: Boolean,
    val notConnected: Boolean = false,
    val isDisabled: Boolean = false,
    val groundedContext: String = "",
    val userMessage: String = "",
    val summary: String = "",
)

object AppConnectorRegistry {

    const val SPOTIFY_REDIRECT_URI = "vyom://spotify-callback"
    val SPOTIFY_SCOPES = listOf(
        "user-read-private",
        "user-read-playback-state",
        "user-modify-playback-state",
        "user-read-currently-playing",
        "playlist-read-private",
        "playlist-read-collaborative",
    )

    val definitions: List<AppConnectorDefinition> = listOf(
        AppConnectorDefinition(
            id = AppConnectorId.SPOTIFY,
            name = "Spotify",
            categoryLabel = "Music & Podcasts",
            shortDescription = "Search tracks & playlists, inspect what's playing, and launch playback.",
            connectMethod = AppConnectMethod.SPOTIFY_OAUTH_OR_TOKEN,
            tokenHint = "Spotify Client ID (OAuth) or Bearer Token",
            setupInstructions = "Manually connect using Spotify OAuth (redirect URI: $SPOTIFY_REDIRECT_URI) or paste a Spotify Web API Bearer token.",
            capabilities = listOf("Now Playing", "Search Tracks", "My Playlists", "Play Track"),
            samplePrompts = listOf(
                "What song is playing on Spotify?",
                "Find chill lo-fi playlists on Spotify",
            ),
        ),
        AppConnectorDefinition(
            id = AppConnectorId.WHATSAPP,
            name = "WhatsApp",
            categoryLabel = "Daily Messaging",
            shortDescription = "Summarize recent WhatsApp notifications and send verified WhatsApp messages.",
            connectMethod = AppConnectMethod.ANDROID_PERMISSION_BRIDGE,
            tokenHint = "Device Notification & Contacts Bridge",
            setupInstructions = "Manually confirm connection after verifying WhatsApp is installed and Notification/Contacts access is granted.",
            capabilities = listOf("Recent Messages", "Summarize Unread", "Send (verified)"),
            samplePrompts = listOf(
                "Check my recent WhatsApp messages",
            ),
            supportsSendGuard = true,
        ),
        AppConnectorDefinition(
            id = AppConnectorId.TODOIST,
            name = "Todoist",
            categoryLabel = "Tasks & To-Dos",
            shortDescription = "Read your active Todoist tasks, check deadlines, and create new tasks.",
            connectMethod = AppConnectMethod.API_TOKEN,
            tokenHint = "Todoist API Token",
            setupInstructions = "Get your personal API token in Todoist -> Settings -> Integrations -> Developer, then verify live.",
            capabilities = listOf("List Tasks", "Create Task", "Today's Plan"),
            samplePrompts = listOf(
                "Show my active Todoist tasks",
                "Add review notes to my Todoist",
            ),
        ),
        AppConnectorDefinition(
            id = AppConnectorId.GITHUB,
            name = "GitHub",
            categoryLabel = "Developer Tools",
            shortDescription = "Inspect your repositories, check notifications, and search codebases.",
            connectMethod = AppConnectMethod.API_TOKEN,
            tokenHint = "GitHub Personal Access Token (ghp_ / github_pat_)",
            setupInstructions = "Generate a fine-grained or classic Personal Access Token on github.com/settings/tokens and connect manually.",
            capabilities = listOf("My Repos", "Notifications", "Search Repos"),
            samplePrompts = listOf(
                "Show my recent GitHub repositories",
                "Check my GitHub notifications",
            ),
        ),
        AppConnectorDefinition(
            id = AppConnectorId.NOTION,
            name = "Notion",
            categoryLabel = "Notes & Workspace",
            shortDescription = "Search pages and databases across your Notion workspace.",
            connectMethod = AppConnectMethod.API_TOKEN,
            tokenHint = "Notion Internal Integration Secret (ntn_ / secret_)",
            setupInstructions = "Create an internal integration at notion.so/my-integrations, share pages with it, and paste the secret.",
            capabilities = listOf("Search Pages", "Databases", "Workspace Lookup"),
            samplePrompts = listOf(
                "Search my Notion workspace for project notes",
            ),
        ),
        AppConnectorDefinition(
            id = AppConnectorId.SLACK,
            name = "Slack",
            categoryLabel = "Team Chat",
            shortDescription = "List Slack channels, check team updates, and send verified messages.",
            connectMethod = AppConnectMethod.API_TOKEN,
            tokenHint = "Slack OAuth Token (xoxp- / xoxb-)",
            setupInstructions = "Enter a Slack User/Bot OAuth token to connect channels live. Sending Slack messages always asks \"Can I send?\" first.",
            capabilities = listOf("List Channels", "Read Messages", "Post (verified)"),
            samplePrompts = listOf(
                "Show my Slack channels",
            ),
            supportsSendGuard = true,
        ),
    )

    fun definitionFor(id: AppConnectorId): AppConnectorDefinition =
        definitions.first { it.id == id }

    fun defaultUiItems(): List<AppConnectorUiItem> = definitions.map { def ->
        AppConnectorUiItem(
            definition = def,
            connected = false,
            enabled = false,
        )
    }

    fun generatePkcePair(): Pair<String, String> {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return verifier to challenge
    }

    /**
     * Deterministic fallback classifier for the manual App Connectors when Gemini router is offline/uninitialized.
     * Bare "open spotify" / "open whatsapp" stays free for Android launcher unless querying data/playlists/tasks.
     */
    fun inferPlanFromQuery(query: String): AppConnectorPlanRequest? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        val isBareOpen = Regex("""^(?:please\s+)?(?:open|launch|start)\s+(?:spotify|whatsapp|todoist|github|notion|slack)\s*$""")
            .matches(lower)
        if (isBareOpen) return null

        return when {
            Regex("""\bspotify\b""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:play|pause|next|skip|resume|queue|start)\b""").containsMatchIn(lower)
                AppConnectorPlanRequest(
                    connectorId = AppConnectorId.SPOTIFY,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""\btodoist\b""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:add|create|new|remind)\b""").containsMatchIn(lower)
                AppConnectorPlanRequest(
                    connectorId = AppConnectorId.TODOIST,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.READ,
                    query = trimmed,
                )
            }
            Regex("""\bgithub\b""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:create|open|file|add|new)\s+(?:an?\s+)?issue\b""").containsMatchIn(lower)
                AppConnectorPlanRequest(
                    connectorId = AppConnectorId.GITHUB,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""\bnotion\b""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:create|add|new|write)\s+(?:a\s+)?(?:page|note|entry)\b""").containsMatchIn(lower)
                AppConnectorPlanRequest(
                    connectorId = AppConnectorId.NOTION,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""\bslack\b""").containsMatchIn(lower) -> {
                val isSend = Regex("""\b(?:send|post|reply|message)\b""").containsMatchIn(lower)
                AppConnectorPlanRequest(
                    connectorId = AppConnectorId.SLACK,
                    operation = if (isSend) ConnectorOperation.SEND else ConnectorOperation.READ,
                    query = trimmed,
                )
            }
            Regex("""(?:@whatsapp\b|\bwhatsapp\b)""").containsMatchIn(lower) -> {
                val isRead = lower.contains("@whatsapp") ||
                    Regex("""\b(?:check|read|show|summarize|unread|recent|latest|messages?|notifications?)\b""").containsMatchIn(lower)
                val isSend = Regex("""\b(?:send|reply|message|text|tell)\b""").containsMatchIn(lower)
                when {
                    isSend -> AppConnectorPlanRequest(AppConnectorId.WHATSAPP, ConnectorOperation.SEND, trimmed)
                    isRead -> AppConnectorPlanRequest(AppConnectorId.WHATSAPP, ConnectorOperation.READ, trimmed)
                    else -> null
                }
            }
            else -> null
        }
    }
}

class AppConnectorsPreferenceStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadItems(): List<AppConnectorUiItem> =
        AppConnectorRegistry.definitions.map { def ->
            val key = def.id.wireKey
            val connected = prefs.getBoolean("connected_$key", false)
            AppConnectorUiItem(
                definition = def,
                connected = connected,
                // User must manually connect first; never active before explicit connection.
                enabled = connected && prefs.getBoolean("enabled_$key", false),
                accountLabel = prefs.getString("account_$key", "").orEmpty(),
                lastUsedMillis = prefs.getLong("last_used_$key", 0L),
                lastResultSummary = prefs.getString("last_summary_$key", "").orEmpty(),
            )
        }

    fun connectApp(
        id: AppConnectorId,
        accountLabel: String,
        token: String = "",
        refreshToken: String = "",
        clientId: String = "",
    ) {
        val key = id.wireKey
        prefs.edit().apply {
            putBoolean("connected_$key", true)
            putBoolean("enabled_$key", true)
            putString("account_$key", accountLabel.trim())
            if (token.isNotBlank()) putEncrypted(this, "token_$key", token.trim())
            if (refreshToken.isNotBlank()) putEncrypted(this, "refresh_$key", refreshToken.trim())
            if (clientId.isNotBlank()) putString("client_id_$key", clientId.trim())
            apply()
        }
    }

    fun disconnectApp(id: AppConnectorId) {
        val key = id.wireKey
        prefs.edit().apply {
            putBoolean("connected_$key", false)
            putBoolean("enabled_$key", false)
            remove("account_$key")
            remove("token_$key")
            remove("refresh_$key")
            remove("enc_token_$key")
            remove("enc_refresh_$key")
            remove("last_summary_$key")
            apply()
        }
    }

    fun setEnabled(id: AppConnectorId, enabled: Boolean) {
        val key = id.wireKey
        val isConnected = prefs.getBoolean("connected_$key", false)
        prefs.edit().putBoolean("enabled_$key", isConnected && enabled).apply()
    }

    fun getToken(id: AppConnectorId): String =
        getEncryptedOrMigrate("token_${id.wireKey}")

    fun getRefreshToken(id: AppConnectorId): String =
        getEncryptedOrMigrate("refresh_${id.wireKey}")

    fun getClientId(id: AppConnectorId): String =
        prefs.getString("client_id_${id.wireKey}", "").orEmpty()

    fun savePendingSpotifyPkce(verifier: String, clientId: String) {
        prefs.edit().apply {
            putEncrypted(this, "spotify_pkce_verifier", verifier)
            putString("spotify_pkce_client_id", clientId)
            apply()
        }
    }

    fun consumePendingSpotifyPkce(): Pair<String, String>? {
        val verifier = getEncryptedOrMigrate("spotify_pkce_verifier")
        val clientId = prefs.getString("spotify_pkce_client_id", "").orEmpty()
        if (verifier.isBlank() || clientId.isBlank()) return null
        prefs.edit()
            .remove("spotify_pkce_verifier")
            .remove("enc_spotify_pkce_verifier")
            .remove("spotify_pkce_client_id")
            .apply()
        return verifier to clientId
    }

    fun recordUsage(id: AppConnectorId, summary: String, timestampMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong("last_used_${id.wireKey}", timestampMillis)
            .putString("last_summary_${id.wireKey}", summary.take(160))
            .apply()
    }

    private fun putEncrypted(editor: SharedPreferences.Editor, baseKey: String, plaintext: String) {
        val sealed = encryptString(plaintext)
        if (sealed != null) {
            editor.putString("enc_$baseKey", sealed)
            editor.remove(baseKey)
        }
    }

    private fun getEncryptedOrMigrate(baseKey: String): String {
        val sealed = prefs.getString("enc_$baseKey", null)
        if (!sealed.isNullOrBlank()) {
            decryptString(sealed)?.let { return it }
        }
        val legacy = prefs.getString(baseKey, null).orEmpty()
        if (legacy.isNotBlank()) {
            prefs.edit().apply {
                putEncrypted(this, baseKey, legacy)
                apply()
            }
        }
        return legacy
    }

    companion object {
        private const val PREFS_NAME = "vyom_app_connectors_prefs"
        private const val KEY_ALIAS = "vyom_connectors_aes_gcm_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private fun getOrCreateKey(): javax.crypto.SecretKey {
            val ks = java.security.KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? javax.crypto.SecretKey
            if (existing != null) return existing
            val gen = javax.crypto.KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE,
            )
            val spec = android.security.keystore.KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(spec)
            return gen.generateKey()
        }

        fun encryptString(plaintext: String): String? {
            if (plaintext.isEmpty()) return ""
            return try {
                val cipher = javax.crypto.Cipher.getInstance(AES_GCM_TRANSFORM)
                cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, getOrCreateKey())
                val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
                val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                val data = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
                "v1:$iv:$data"
            } catch (_: Exception) {
                null
            }
        }

        fun decryptString(encoded: String): String? {
            if (encoded.isEmpty()) return ""
            if (!encoded.startsWith("v1:")) return null
            return try {
                val parts = encoded.split(":", limit = 3)
                if (parts.size != 3) return null
                val iv = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipherBytes = Base64.decode(parts[2], Base64.NO_WRAP)
                val cipher = javax.crypto.Cipher.getInstance(AES_GCM_TRANSFORM)
                cipher.init(
                    javax.crypto.Cipher.DECRYPT_MODE,
                    getOrCreateKey(),
                    javax.crypto.spec.GCMParameterSpec(GCM_TAG_BITS, iv),
                )
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }
}
