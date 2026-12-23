package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import com.example.R
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.VoidBlack
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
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

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun authenticateWithEmail(
    context: Context,
    email: String,
    password: String,
    isCreateAccount: Boolean,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onInvalidCredential: () -> Unit = {},
) {
    val trimmedEmail = email.trim()
    if (trimmedEmail.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches()) {
        onAuthError(context.getString(R.string.auth_error_invalid_email))
        return
    }
    if (password.length < 6) {
        onAuthError(context.getString(R.string.auth_error_short_password))
        return
    }
    val ready = FirebaseInitializer.ensureInitialized(context)
    if (!ready) {
        onAuthError(context.getString(R.string.auth_firebase_unavailable))
        return
    }
    scope.launch {
        try {
            if (isCreateAccount) {
                Firebase.auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
            } else {
                Firebase.auth.signInWithEmailAndPassword(trimmedEmail, password).await()
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            Log.w(AUTH_TAG, "Email auth failed (${e.errorCode})")
            if (!isCreateAccount && (
                    e is FirebaseAuthInvalidCredentialsException ||
                        e is FirebaseAuthInvalidUserException ||
                        e.errorCode == "ERROR_INVALID_CREDENTIAL" ||
                        e.errorCode == "ERROR_WRONG_PASSWORD" ||
                        e.errorCode == "ERROR_USER_NOT_FOUND"
                    )
            ) {
                onInvalidCredential()
            }
            onAuthError(mapEmailAuthError(e, isCreateAccount))
        } catch (e: FirebaseTooManyRequestsException) {
            Log.w(AUTH_TAG, "Email auth rate-limited")
            onAuthError(mapEmailAuthError(e, isCreateAccount))
        } catch (e: FirebaseNetworkException) {
            Log.w(AUTH_TAG, "Email auth network error")
            onAuthError(mapEmailAuthError(e, isCreateAccount))
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Email auth failed unexpectedly", e)
            onAuthError(mapEmailAuthError(e, isCreateAccount))
        }
    }
}

fun sendPasswordReset(
    context: Context,
    email: String,
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope,
) {
    val trimmedEmail = email.trim()
    if (trimmedEmail.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches()) {
        onError(context.getString(R.string.auth_error_invalid_email))
        return
    }
    val ready = FirebaseInitializer.ensureInitialized(context)
    if (!ready) {
        onError(context.getString(R.string.auth_firebase_unavailable))
        return
    }
    scope.launch {
        try {
            Firebase.auth.sendPasswordResetEmail(trimmedEmail).await()
            onSuccess(trimmedEmail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            Log.w(AUTH_TAG, "Password reset failed (${e.errorCode})")
            onError(mapFirebaseAuthConfigError(e))
        } catch (e: FirebaseTooManyRequestsException) {
            Log.w(AUTH_TAG, "Password reset rate-limited")
            onError(mapFirebaseAuthConfigError(e))
        } catch (e: FirebaseNetworkException) {
            Log.w(AUTH_TAG, "Password reset network error")
            onError(mapFirebaseAuthConfigError(e))
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Password reset failed unexpectedly", e)
            onError(mapFirebaseAuthConfigError(e))
        }
    }
}

private const val INVALID_CREDENTIAL_SIGN_IN_MESSAGE =
    "Incorrect email or password, or no Email/Password account exists yet. Double-check your password, tap Forgot password, switch to Create Account, or sign in with Google."

internal fun mapEmailAuthError(e: Exception, isCreateAccount: Boolean): String {
    return when (e) {
        is FirebaseAuthWeakPasswordException ->
            "Password is too weak. Please use at least 6 characters."
        is FirebaseAuthUserCollisionException ->
            "An account already exists for this email. Switch to Sign In or use Google Sign-In."
        is FirebaseAuthInvalidUserException ->
            "No account found for this email. Switch to Create Account to register or sign in with Google."
        is FirebaseAuthInvalidCredentialsException -> {
            if (isCreateAccount || e.errorCode == "ERROR_INVALID_EMAIL") {
                "Please enter a valid email address."
            } else {
                INVALID_CREDENTIAL_SIGN_IN_MESSAGE
            }
        }
        is FirebaseTooManyRequestsException ->
            "Too many failed attempts. Please wait a moment and try again, or reset your password."
        is FirebaseNetworkException ->
            "Network error. Check your internet connection and try again."
        is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD" ->
                if (isCreateAccount) "Please check your email and password and try again."
                else INVALID_CREDENTIAL_SIGN_IN_MESSAGE
            "ERROR_INVALID_EMAIL" ->
                "Please enter a valid email address."
            "ERROR_USER_NOT_FOUND" ->
                "No account found for this email. Switch to Create Account to register or sign in with Google."
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account already exists for this email. Switch to Sign In or use Google Sign-In."
            "ERROR_WEAK_PASSWORD" ->
                "Password is too weak. Please use at least 6 characters."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many failed attempts. Please wait a moment and try again, or reset your password."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "Network error. Check your internet connection and try again."
            "ERROR_USER_DISABLED" ->
                "This account has been disabled. Please contact support."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "This sign-in provider is disabled in your Firebase console. Please enable it under Firebase Console -> Authentication -> Sign-in method."
            else -> mapFirebaseAuthConfigError(e)
        }
        else -> mapFirebaseAuthConfigError(e)
    }
}

internal fun mapFirebaseAuthConfigError(e: Exception): String {
    if (e is FirebaseTooManyRequestsException) {
        return "Too many failed attempts. Please wait a moment and try again, or reset your password."
    }
    if (e is FirebaseNetworkException) {
        return "Network error. Check your internet connection and try again."
    }
    if (e is FirebaseAuthException) {
        when (e.errorCode) {
            "ERROR_USER_DISABLED" ->
                return "This account has been disabled. Please contact support."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                return "This sign-in provider is disabled in your Firebase console. Please enable it under Firebase Console -> Authentication -> Sign-in method."
            "ERROR_INVALID_EMAIL" ->
                return "Please enter a valid email address."
            "ERROR_TOO_MANY_REQUESTS" ->
                return "Too many failed attempts. Please wait a moment and try again, or reset your password."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                return "Network error. Check your internet connection and try again."
            "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD" ->
                return INVALID_CREDENTIAL_SIGN_IN_MESSAGE
        }
    }
    val msg = e.message ?: ""
    return when {
        msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ||
            msg.contains("operation-not-allowed", ignoreCase = true) ->
            "This sign-in provider is disabled in your Firebase console. Please enable it under Firebase Console -> Authentication -> Sign-in method."
        msg.contains("user has been disabled", ignoreCase = true) ||
            msg.contains("USER_DISABLED", ignoreCase = true) ->
            "This account has been disabled. Please contact support."
        msg.contains("incorrect, malformed or has expired", ignoreCase = true) ||
            msg.contains("INVALID_CREDENTIAL", ignoreCase = true) ->
            INVALID_CREDENTIAL_SIGN_IN_MESSAGE
        msg.contains("disabled", ignoreCase = true) ->
            "This sign-in provider is disabled in your Firebase console. Please enable it under Firebase Console -> Authentication -> Sign-in method."
        else -> msg.take(160).ifEmpty { "Authentication failed. Please check your credentials." }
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

private const val FALLBACK_WEB_CLIENT_ID = "74780653388-hra5db61fqgc54hkldekm40ic4upj70c.apps.googleusercontent.com"

private fun getWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId != 0) {
        try {
            val resStr = context.getString(resId)
            if (resStr.isNotBlank()) return resStr
        } catch (_: Exception) {}
    }
    return FALLBACK_WEB_CLIENT_ID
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
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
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
            Log.w(AUTH_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
            onAuthError("Google Sign-In was cancelled or dismissed. If no accounts appeared, ensure Google is enabled in Firebase Console -> Authentication -> Sign-in method with a Support Email.")
        } catch (e: androidx.credentials.exceptions.NoCredentialException) {
            Log.w(AUTH_TAG, "No Google credentials available: ${e.message}", e)
            onAuthError("No Google account credentials available on this device, or Google Sign-In is not enabled in Firebase Console (Authentication -> Sign-in method -> Google).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            Log.w(AUTH_TAG, "Google Sign-In failed (${e.errorCode})")
            onAuthError(mapFirebaseAuthConfigError(e))
        } catch (e: FirebaseNetworkException) {
            Log.w(AUTH_TAG, "Google Sign-In network error")
            onAuthError(mapFirebaseAuthConfigError(e))
        } catch (e: FirebaseTooManyRequestsException) {
            Log.w(AUTH_TAG, "Google Sign-In rate-limited")
            onAuthError(mapFirebaseAuthConfigError(e))
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            onAuthError(mapFirebaseAuthConfigError(e))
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
