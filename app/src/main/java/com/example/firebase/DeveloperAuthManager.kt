package com.example.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.example.hub.VyomHubDefaults
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

private const val DEV_AUTH_TAG = "DeveloperAuth"
private val DEV_JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private const val DEV_AUTH_PREFS_NAME = "vyom_dev_auth_prefs"
private const val KEY_DEV_AUTH_ENDPOINT = "dev_auth_endpoint_url"
const val DEV_LOGIN_ROUTE_PATH = "/api/dev-login"

/**
 * Typed authentication state distinguishing standard Google users from verified
 * developer sessions. Tokens and passwords are never persisted to disk.
 */
sealed class DeveloperSession {
    abstract val label: String
    abstract val method: String

    data class GoogleVerified(
        val uid: String,
        val email: String?,
    ) : DeveloperSession() {
        override val label: String = email?.takeIf { it.isNotBlank() } ?: "Verified Developer"
        override val method: String = "GOOGLE_ALLOWLIST"
    }

    data class BackendToken(
        val displayLabel: String,
        val token: String,
        val expiresAtMs: Long,
    ) : DeveloperSession() {
        override val label: String = displayLabel.ifBlank { "Developer Session" }
        override val method: String = "BACKEND_TOKEN"

        fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
            expiresAtMs > 0L && nowMs >= expiresAtMs
    }
}

sealed class DeveloperLoginResult {
    data class Success(val session: DeveloperSession) : DeveloperLoginResult()
    data class NotConfigured(val message: String) : DeveloperLoginResult()
    data class InvalidCredentials(val message: String) : DeveloperLoginResult()
    data class RateLimited(val message: String) : DeveloperLoginResult()
    data class UnauthorizedRole(val message: String) : DeveloperLoginResult()
    data class NetworkError(val message: String) : DeveloperLoginResult()
}

sealed class EndpointValidation {
    data class Valid(val normalizedUrl: String) : EndpointValidation()
    data class Invalid(val reason: String) : EndpointValidation()
}

/**
 * Holds the active in-memory developer session only.
 * Passwords, usernames, and session tokens are NEVER written to SharedPreferences or files.
 */
object DeveloperSessionStore {
    private val _activeSession = MutableStateFlow<DeveloperSession?>(null)
    val activeSession: StateFlow<DeveloperSession?> = _activeSession.asStateFlow()

    fun setSession(session: DeveloperSession) {
        _activeSession.value = session
    }

    fun currentValidSession(nowMs: Long = System.currentTimeMillis()): DeveloperSession? {
        val current = _activeSession.value ?: return null
        if (current is DeveloperSession.BackendToken && current.isExpired(nowMs)) {
            _activeSession.value = null
            return null
        }
        return current
    }

    fun clear() {
        _activeSession.value = null
    }

    fun loadSavedEndpoint(context: Context, fallbackHubBaseUrl: String = ""): String {
        val prefs = context.applicationContext.getSharedPreferences(
            DEV_AUTH_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val saved = prefs.getString(KEY_DEV_AUTH_ENDPOINT, "").orEmpty().trim()
        if (saved.isNotEmpty()) return saved
        return DeveloperAuthClient.deriveDefaultEndpoint(fallbackHubBaseUrl)
    }

    fun saveEndpoint(context: Context, endpointUrl: String) {
        context.applicationContext.getSharedPreferences(
            DEV_AUTH_PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit()
            .putString(KEY_DEV_AUTH_ENDPOINT, endpointUrl.trim())
            .apply()
    }
}

/**
 * Backend-only developer login client + Firestore server-managed role checker.
 * Zero developer usernames, emails, passwords, or bypasses exist anywhere in this class.
 */
object DeveloperAuthClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    fun deriveDefaultEndpoint(hubBaseUrl: String): String {
        val cleaned = hubBaseUrl.trim()
            .trimEnd('/')
            .removeSuffix("/health")
            .removeSuffix("/ws")
            .trimEnd('/')
        if (cleaned.isBlank() ||
            cleaned.equals(VyomHubDefaults.BASE_URL, ignoreCase = true) ||
            cleaned.contains("example.com", ignoreCase = true)
        ) {
            return ""
        }
        return if (cleaned.endsWith(DEV_LOGIN_ROUTE_PATH, ignoreCase = true)) {
            cleaned
        } else {
            "$cleaned$DEV_LOGIN_ROUTE_PATH"
        }
    }

    fun validateEndpointUrl(rawUrl: String): EndpointValidation {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return EndpointValidation.Invalid("Backend developer-login endpoint URL is not configured yet.")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return EndpointValidation.Invalid("Enter a valid HTTPS backend endpoint URL.")
        }
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme != "https") {
            return EndpointValidation.Invalid("Developer login requires HTTPS to protect credentials.")
        }
        if (host.isBlank() || host.contains("example.com")) {
            return EndpointValidation.Invalid("Configure your live HTTPS backend endpoint first.")
        }
        val normalized = trimmed.trimEnd('/')
        return EndpointValidation.Valid(normalized)
    }

    internal fun parseBackendResponse(
        statusCode: Int,
        rawBody: String,
    ): DeveloperLoginResult {
        val json = try {
            if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
        } catch (_: Exception) {
            JSONObject()
        }
        return when {
            statusCode in 200..299 -> {
                val ok = json.optBoolean("ok", false)
                val token = json.optString("token", "").trim()
                val role = json.optString("role", "").trim().lowercase()
                val expiresAt = json.optLong("expiresAt", 0L)
                val label = json.optString("label", "Developer Session").trim()
                if (ok && token.isNotEmpty() && role == "developer") {
                    DeveloperLoginResult.Success(
                        DeveloperSession.BackendToken(
                            displayLabel = label,
                            token = token,
                            expiresAtMs = expiresAt,
                        ),
                    )
                } else {
                    DeveloperLoginResult.InvalidCredentials("Unable to verify developer credentials.")
                }
            }
            statusCode == 401 || statusCode == 403 -> {
                DeveloperLoginResult.InvalidCredentials("Invalid developer credentials.")
            }
            statusCode == 429 -> {
                DeveloperLoginResult.RateLimited("Too many attempts. Please wait a moment and try again.")
            }
            statusCode == 404 || statusCode == 405 || statusCode == 501 -> {
                DeveloperLoginResult.NotConfigured(
                    "Developer login route ($DEV_LOGIN_ROUTE_PATH) is not deployed on that backend yet.",
                )
            }
            else -> {
                DeveloperLoginResult.NetworkError("Backend verification failed (HTTP $statusCode).")
            }
        }
    }

    /**
     * Verifies username + password exclusively on the configured HTTPS backend.
     * Credentials are never logged, cached, or verified locally.
     */
    suspend fun verifyWithBackend(
        endpointUrl: String,
        username: String,
        password: String,
    ): DeveloperLoginResult = withContext(Dispatchers.IO) {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            return@withContext DeveloperLoginResult.InvalidCredentials(
                "Enter both developer username and password.",
            )
        }
        val validated = validateEndpointUrl(endpointUrl)
        if (validated is EndpointValidation.Invalid) {
            return@withContext DeveloperLoginResult.NotConfigured(validated.reason)
        }
        val targetUrl = (validated as EndpointValidation.Valid).normalizedUrl
        val payload = JSONObject().apply {
            put("username", cleanUser)
            put("password", password)
        }.toString()

        val request = Request.Builder()
            .url(targetUrl)
            .post(payload.toRequestBody(DEV_JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                parseBackendResponse(response.code, bodyStr)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(DEV_AUTH_TAG, "Developer backend verification request failed: ${e.javaClass.simpleName}")
            DeveloperLoginResult.NetworkError(
                "Could not reach the backend verification server. Check your connection and HTTPS URL.",
            )
        }
    }

    /**
     * Verifies whether the currently signed-in Firebase Google user has a server-managed
     * /developers/{uid} role document with role == "developer" and enabled == true.
     * Uses the provisioned named Firestore database (never parameterless default).
     */
    suspend fun checkFirestoreDeveloperRole(
        context: Context,
        uid: String,
        email: String?,
    ): DeveloperLoginResult {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) {
            return DeveloperLoginResult.UnauthorizedRole("Sign in with Google first to verify developer status.")
        }
        return try {
            val dbId = context.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            val snap = db.collection("developers").document(cleanUid).get().await()
            val role = snap.getString("role")?.trim()?.lowercase().orEmpty()
            val enabled = snap.getBoolean("enabled") == true
            if (snap.exists() && role == "developer" && enabled) {
                DeveloperLoginResult.Success(
                    DeveloperSession.GoogleVerified(uid = cleanUid, email = email),
                )
            } else {
                DeveloperLoginResult.UnauthorizedRole(
                    "This Google account is not enabled on the server developer allowlist.",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            Log.w(DEV_AUTH_TAG, "Developer role lookup denied/failed: ${e.code}")
            DeveloperLoginResult.UnauthorizedRole(
                "Could not confirm developer access for this Google account (${e.code.name}).",
            )
        } catch (e: Exception) {
            Log.w(DEV_AUTH_TAG, "Developer role lookup error: ${e.javaClass.simpleName}")
            DeveloperLoginResult.NetworkError("Unable to verify developer role right now.")
        }
    }
}
