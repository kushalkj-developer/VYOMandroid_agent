package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.util.Log
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.VoidBlack
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

private const val AUTH_TAG = "Auth"

private const val GOOGLE_CONFIG_HINT_MESSAGE =
    "Google Sign-In configuration mismatch (SHA-1 / OAuth client). Verify Google is enabled with a Support Email in Firebase Console -> Authentication -> Sign-in method, and that this build's SHA-1 fingerprint is registered."

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun mapGoogleSignInError(e: Exception): String {
    if (e is NoCredentialException) {
        return "No Google account found on this device. Add a Google account in device Settings and try again."
    }
    if (e is GetCredentialProviderConfigurationException) {
        return "Google Play Services Credential Manager is unavailable or outdated on this device. Update Google Play Services to sign in with Google."
    }
    if (e is GetCredentialUnsupportedException) {
        return "Google Sign-In is not supported on this device build."
    }
    if (e is GoogleIdTokenParsingException) {
        return "Received an invalid Google ID token. Please try signing in again."
    }
    if (e is FirebaseAuthException) {
        when (e.errorCode) {
            "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                return "An account already exists with this email under another sign-in provider."
            "ERROR_INVALID_CREDENTIAL" ->
                return GOOGLE_CONFIG_HINT_MESSAGE
            "ERROR_OPERATION_NOT_ALLOWED" ->
                return "Google Sign-In is disabled in Firebase Console. Enable it under Authentication -> Sign-in method -> Google."
        }
    }
    val msg = e.message.orEmpty()
    if (msg.contains("28444") ||
        msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
        msg.contains("Developer console is not set up", ignoreCase = true) ||
        msg.contains("reauth failed", ignoreCase = true) ||
        Regex("""\b10:\s""").containsMatchIn(msg)
    ) {
        return GOOGLE_CONFIG_HINT_MESSAGE
    }
    return mapFirebaseAuthConfigError(e)
}

internal fun mapFirebaseAuthConfigError(e: Exception): String {
    if (e is FirebaseTooManyRequestsException) {
        return "Too many failed attempts. Please wait a moment and try again."
    }
    if (e is FirebaseNetworkException) {
        return "Network error. Check your internet connection and try again."
    }
    if (e is FirebaseAuthException) {
        when (e.errorCode) {
            "ERROR_USER_DISABLED" ->
                return "This account has been disabled. Please contact support."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                return "Google Sign-In is disabled in your Firebase console. Enable it under Firebase Console -> Authentication -> Sign-in method."
            "ERROR_TOO_MANY_REQUESTS" ->
                return "Too many failed attempts. Please wait a moment and try again."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                return "Network error. Check your internet connection and try again."
            "ERROR_INVALID_CREDENTIAL" ->
                return GOOGLE_CONFIG_HINT_MESSAGE
        }
    }
    val msg = e.message ?: ""
    return when {
        msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ||
            msg.contains("operation-not-allowed", ignoreCase = true) ->
            "Google Sign-In is disabled in your Firebase console. Enable it under Firebase Console -> Authentication -> Sign-in method."
        msg.contains("user has been disabled", ignoreCase = true) ||
            msg.contains("USER_DISABLED", ignoreCase = true) ->
            "This account has been disabled. Please contact support."
        msg.contains("disabled", ignoreCase = true) ->
            "Google Sign-In is disabled in your Firebase console. Enable it under Firebase Console -> Authentication -> Sign-in method."
        else -> msg.take(160).ifEmpty { "Google Sign-In failed. Please try again." }
    }
}

private fun getWebClientId(context: Context): String? {
    return try {
        val candidates = listOf(context.packageName, "com.aistudio.jarvisvoice.kjrvsx", "com.example")
        var resId = 0
        for (pkg in candidates) {
            resId = context.resources.getIdentifier("default_web_client_id", "string", pkg)
            if (resId != 0) break
        }
        if (resId != 0) {
            context.getString(resId).trim().takeIf { it.isNotEmpty() }
        } else {
            // Fallback to embedded web client ID from google-services.json so Google Sign-In works reliably
            "74780653388-hra5db61fqgc54hkldekm40ic4upj70c.apps.googleusercontent.com"
        }
    } catch (e: Exception) {
        Log.w(AUTH_TAG, "Failed to retrieve default_web_client_id resource, using fallback", e)
        "74780653388-hra5db61fqgc54hkldekm40ic4upj70c.apps.googleusercontent.com"
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    val ready = FirebaseInitializer.ensureInitialized(context)
    if (!ready) {
        onUnauthenticated()
        return
    }
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = getWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    val ready = FirebaseInitializer.ensureInitialized(context)
    if (!ready) {
        onAuthError(context.getString(R.string.auth_firebase_unavailable))
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    val clientId = getWebClientId(context) ?: run {
        onAuthError("Google Sign-In is unavailable on this build (google-services.json is missing or web client ID not found).")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned by Google Sign-In.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(AUTH_TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
            onAuthError("Google Sign-In was cancelled or dismissed. If no accounts appeared, check that Google Sign-In is enabled with a Support Email in Firebase Console.")
        } catch (e: NoCredentialException) {
            Log.w(AUTH_TAG, "No Google credentials available: ${e.message}", e)
            onAuthError(mapGoogleSignInError(e))
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.w(AUTH_TAG, "Credential Manager provider config error: ${e.message}", e)
            onAuthError(mapGoogleSignInError(e))
        } catch (e: GetCredentialUnsupportedException) {
            Log.w(AUTH_TAG, "Credential Manager unsupported: ${e.message}", e)
            onAuthError(mapGoogleSignInError(e))
        } catch (e: GoogleIdTokenParsingException) {
            Log.w(AUTH_TAG, "Invalid Google ID token: ${e.message}", e)
            onAuthError(mapGoogleSignInError(e))
        } catch (e: GetCredentialException) {
            Log.w(AUTH_TAG, "Google Sign-In credential error: ${e.message}", e)
            onAuthError(mapGoogleSignInError(e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            Log.w(AUTH_TAG, "Google Sign-In failed (${e.errorCode})")
            onAuthError(mapGoogleSignInError(e))
        } catch (e: FirebaseNetworkException) {
            Log.w(AUTH_TAG, "Google Sign-In network error")
            onAuthError(mapGoogleSignInError(e))
        } catch (e: FirebaseTooManyRequestsException) {
            Log.w(AUTH_TAG, "Google Sign-In rate-limited")
            onAuthError(mapGoogleSignInError(e))
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            onAuthError(mapGoogleSignInError(e))
        }
    }
}

fun signOutFromCloud(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeSignOut: () -> Unit = {},
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeSignOut()
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun GoogleSignInButton(
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val palette = LocalOrbPalette.current
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            isLoading = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onAuthError(msg)
                },
                scope = scope,
                onAuthCancelled = { isLoading = false },
            )
        },
        enabled = enabled && !isLoading,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.primary,
            contentColor = VoidBlack,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("google_sign_in_button"),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = VoidBlack,
                strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.auth_signing_in).uppercase(Locale.US),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                ),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.auth_google_btn).uppercase(Locale.US),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                ),
            )
        }
    }
}
