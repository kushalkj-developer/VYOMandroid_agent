package com.example.connectors

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

class AuthorizationNeedsConsentException(
    val pendingIntent: PendingIntent,
    val connectorId: GoogleConnectorId,
) : Exception("Google authorization consent required for ${connectorId.name}")

sealed class OAuthLaunchOutcome {
    data class AlreadyAuthorized(
        val accessToken: String,
        val grantedScopes: List<String>,
    ) : OAuthLaunchOutcome()

    data class NeedsUserConsent(
        val intentSenderRequest: IntentSenderRequest,
    ) : OAuthLaunchOutcome()

    data class Failed(
        val message: String,
    ) : OAuthLaunchOutcome()
}

/**
 * Manages Google Workspace OAuth authorization using Google Identity Services AuthorizationClient.
 * Authentication (Credential Manager Sign-In with Google) identifies the user; this class obtains
 * scoped OAuth2 access tokens for Gmail, Calendar, Drive, Docs, Sheets, Slides, Forms, Chat, and Contacts.
 */
object GoogleWorkspaceOAuthManager {

    private data class CachedToken(
        val token: String,
        val fetchedAtMillis: Long,
    )

    // Short-lived in-memory cache; never persisted to disk.
    private val tokenCache = ConcurrentHashMap<String, CachedToken>()
    private const val TOKEN_SOFT_TTL_MS = 45 * 60_000L

    fun buildAuthorizationRequest(
        scopes: List<String>,
        accountEmail: String? = null,
    ): AuthorizationRequest {
        val gmsScopes = scopes.distinct().map { Scope(it) }
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(gmsScopes)
        val cleanEmail = accountEmail?.trim().orEmpty()
        if (cleanEmail.isNotEmpty()) {
            builder.setAccount(Account(cleanEmail, "com.google"))
        }
        return builder.build()
    }

    suspend fun requestConsentOrToken(
        activity: Activity,
        connectorIds: List<GoogleConnectorId>,
        accountEmail: String? = null,
    ): OAuthLaunchOutcome {
        val scopes = GoogleConnectorRegistry.allUniqueScopes(connectorIds)
        if (scopes.isEmpty()) {
            return OAuthLaunchOutcome.Failed("No Google Workspace scopes selected.")
        }
        return try {
            val request = buildAuthorizationRequest(scopes, accountEmail)
            val result = Identity.getAuthorizationClient(activity).authorize(request).await()
            if (result.hasResolution()) {
                val pending = result.pendingIntent
                if (pending != null) {
                    OAuthLaunchOutcome.NeedsUserConsent(
                        IntentSenderRequest.Builder(pending.intentSender).build(),
                    )
                } else {
                    OAuthLaunchOutcome.Failed("Google authorization requires consent, but no consent prompt was returned.")
                }
            } else {
                val token = result.accessToken.orEmpty()
                if (token.isBlank()) {
                    OAuthLaunchOutcome.Failed("Google returned an empty OAuth access token.")
                } else {
                    cacheToken(scopes, token)
                    OAuthLaunchOutcome.AlreadyAuthorized(
                        accessToken = token,
                        grantedScopes = result.grantedScopes,
                    )
                }
            }
        } catch (e: ApiException) {
            OAuthLaunchOutcome.Failed(mapAuthorizationError(e))
        } catch (e: Exception) {
            OAuthLaunchOutcome.Failed(e.localizedMessage ?: "Failed to authorize Google Workspace connectors.")
        }
    }

    fun parseConsentActivityResult(
        context: Context,
        data: Intent?,
        requestedConnectorIds: List<GoogleConnectorId>,
    ): Result<AuthorizationResult> {
        if (data == null) {
            return Result.failure(IllegalStateException("Google Workspace consent was cancelled."))
        }
        return try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken.orEmpty()
            if (token.isNotBlank()) {
                val scopes = GoogleConnectorRegistry.allUniqueScopes(requestedConnectorIds)
                cacheToken(scopes, token)
            }
            Result.success(authResult)
        } catch (e: ApiException) {
            Result.failure(IllegalStateException(mapAuthorizationError(e), e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches a silent OAuth2 access token for the given connector.
     * Throws [AuthorizationNeedsConsentException] if the user has not yet approved these scopes.
     */
    suspend fun getAccessTokenOrThrowConsent(
        context: Context,
        connectorId: GoogleConnectorId,
        accountEmail: String? = null,
        forceRefresh: Boolean = false,
    ): String {
        val def = GoogleConnectorRegistry.definitionFor(connectorId)
        val cacheKey = cacheKey(def.scopes)
        if (!forceRefresh) {
            val cached = tokenCache[cacheKey]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < TOKEN_SOFT_TTL_MS) {
                return cached.token
            }
        }
        val request = buildAuthorizationRequest(def.scopes, accountEmail)
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        if (result.hasResolution()) {
            val pending = result.pendingIntent
                ?: throw IllegalStateException("Google Workspace consent required for ${def.name}.")
            throw AuthorizationNeedsConsentException(pending, connectorId)
        }
        val token = result.accessToken.orEmpty()
        if (token.isBlank()) {
            throw IllegalStateException("Google did not return an access token for ${def.name}.")
        }
        cacheToken(def.scopes, token)
        return token
    }

    suspend fun invalidateToken(context: Context, token: String) {
        tokenCache.entries.removeIf { it.value.token == token }
        if (token.isBlank()) return
        runCatching {
            Identity.getAuthorizationClient(context)
                .clearToken(ClearTokenRequest.builder().setToken(token).build())
                .await()
        }
    }

    suspend fun revokeAllWorkspaceAccess(
        activity: Activity,
        accountEmail: String,
    ): Result<Unit> {
        tokenCache.clear()
        val cleanEmail = accountEmail.trim()
        if (cleanEmail.isEmpty()) {
            return Result.success(Unit)
        }
        return try {
            val scopes = GoogleConnectorRegistry.allUniqueScopes().map { Scope(it) }
            val revokeRequest = RevokeAccessRequest.builder()
                .setAccount(Account(cleanEmail, "com.google"))
                .setScopes(scopes)
                .build()
            Identity.getAuthorizationClient(activity).revokeAccess(revokeRequest).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthorizationError(e), e))
        }
    }

    private fun cacheKey(scopes: List<String>): String =
        scopes.distinct().sorted().joinToString(" ")

    private fun cacheToken(scopes: List<String>, token: String) {
        tokenCache[cacheKey(scopes)] = CachedToken(token = token, fetchedAtMillis = System.currentTimeMillis())
    }

    internal fun mapAuthorizationError(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("16:") || msg.contains("CANCELED", ignoreCase = true) ->
                "Google Workspace consent was cancelled."
            msg.contains("28444") || msg.contains("DEVELOPER_ERROR", ignoreCase = true) || Regex("""\b10:\s""").containsMatchIn(msg) ->
                "Google OAuth client configuration needs SHA-1 & Workspace consent scopes verified in Google Cloud Console."
            msg.contains("7:") || msg.contains("NETWORK", ignoreCase = true) ->
                "Network error while contacting Google OAuth. Check internet and try again."
            else -> msg.take(180).ifBlank { "Google Workspace authorization failed." }
        }
    }
}
