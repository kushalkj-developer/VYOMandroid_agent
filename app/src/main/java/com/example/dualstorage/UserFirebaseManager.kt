package com.example.dualstorage

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Manages the user's secondary named FirebaseApp ("user_firebase") running safely alongside
 * VYOM's default Dev Firebase app (used solely for entry Google Sign-In).
 */
object UserFirebaseManager {
    const val USER_FIREBASE_APP_NAME = "user_firebase"
    const val HEALTHCHECK_COLLECTION = "_vyom_healthcheck"

    const val COPYABLE_SPARK_RULES = """rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /{document=**} {
      allow read, write: if request.auth != null;
    }
  }
}"""

    const val COPYABLE_ISOLATED_RULES = """rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId}/{document=**} {
      allow read, write: if request.auth != null && request.auth.uid == userId;
    }
    match /_vyom_healthcheck/{userId} {
      allow read, write: if request.auth != null && request.auth.uid == userId;
    }
  }
}"""

    @Synchronized
    fun getExistingSecondaryApp(context: Context): FirebaseApp? {
        return FirebaseApp.getApps(context.applicationContext)
            .firstOrNull { it.name == USER_FIREBASE_APP_NAME }
    }

    @Synchronized
    fun initOrGetSecondaryApp(context: Context, config: UserFirebaseConfig): Result<FirebaseApp> {
        if (!config.isComplete) {
            return Result.failure(IllegalArgumentException("Please enter Project ID, App ID, and API Key."))
        }
        val appContext = context.applicationContext
        val existing = getExistingSecondaryApp(appContext)
        if (existing != null) {
            val opts = existing.options
            val matches = opts.projectId == config.projectId.trim() &&
                opts.applicationId == config.appId.trim() &&
                opts.apiKey == config.apiKey.trim()
            if (matches) return Result.success(existing)
            runCatching { existing.delete() }
        }

        return try {
            val options = FirebaseOptions.Builder()
                .setProjectId(config.projectId.trim())
                .setApplicationId(config.appId.trim())
                .setApiKey(config.apiKey.trim())
                .build()
            val app = FirebaseApp.initializeApp(appContext, options, USER_FIREBASE_APP_NAME)
            Result.success(app)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapInitError(e), e))
        }
    }

    fun getSecondaryAuth(context: Context): FirebaseAuth? =
        getExistingSecondaryApp(context)?.let { FirebaseAuth.getInstance(it) }

    fun getSecondaryFirestore(context: Context): FirebaseFirestore? =
        getExistingSecondaryApp(context)?.let { FirebaseFirestore.getInstance(it) }

    suspend fun restoreAtStartup(context: Context, configStore: UserConfigStore): Boolean {
        return withContext(Dispatchers.IO) {
            runCatching {
                val mode = configStore.getStorageMode()
                if (mode != StorageMode.USER_FIREBASE) return@withContext false
                val cfg = configStore.getFirebaseConfig() ?: return@withContext false
                initOrGetSecondaryApp(context, cfg).isSuccess
            }.getOrDefault(false)
        }
    }

    suspend fun signInOrCreateAccount(
        context: Context,
        config: UserFirebaseConfig,
        email: String,
        password: String,
        createAccount: Boolean,
    ): UserFirebaseAuthResult {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return UserFirebaseAuthResult.Failure("Please enter a valid email address.")
        }
        if (password.length < 6) {
            return UserFirebaseAuthResult.Failure("Password must be at least 6 characters.")
        }

        val app = initOrGetSecondaryApp(context, config).getOrElse { err ->
            return UserFirebaseAuthResult.Failure(err.message ?: "Failed to initialize your Firebase project.")
        }

        return try {
            val auth = FirebaseAuth.getInstance(app)
            val result = if (createAccount) {
                auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            } else {
                auth.signInWithEmailAndPassword(cleanEmail, password).await()
            }
            val user = result.user
                ?: return UserFirebaseAuthResult.Failure("Authentication succeeded without a user session.")
            UserFirebaseAuthResult.Success(
                uid = user.uid,
                email = user.email ?: cleanEmail,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            UserFirebaseAuthResult.Failure(mapSecondaryAuthError(e))
        }
    }

    suspend fun verifyHealthCheck(context: Context, config: UserFirebaseConfig): HealthCheckResult {
        val app = initOrGetSecondaryApp(context, config).getOrElse { err ->
            return HealthCheckResult.Failed(err.message ?: "Could not initialize your Firebase project.")
        }
        val auth = FirebaseAuth.getInstance(app)
        val user = auth.currentUser
            ?: return HealthCheckResult.Failed("Please sign in to your Firebase project first.")

        val firestore = FirebaseFirestore.getInstance(app)
        val docRef = firestore.collection(HEALTHCHECK_COLLECTION).document(user.uid)
        val start = System.currentTimeMillis()

        return try {
            val payload = mapOf(
                "userId" to user.uid,
                "status" to "ok",
                "checkedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            val snap = docRef.get().await()
            if (!snap.exists()) {
                return HealthCheckResult.Failed("Write succeeded, but reading back the test document failed.")
            }
            docRef.delete().await()
            val now = System.currentTimeMillis()
            HealthCheckResult.Passed(
                verifiedAtMs = now,
                latencyMs = (now - start).coerceAtLeast(1L),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: FirebaseFirestoreException) {
            HealthCheckResult.Failed(
                message = mapFirestoreHealthError(e),
                code = e.code.name,
            )
        } catch (e: Exception) {
            HealthCheckResult.Failed(
                message = mapFirestoreGenericError(e),
            )
        }
    }

    suspend fun disconnect(context: Context, configStore: UserConfigStore, clearSavedConfig: Boolean = true) {
        withContext(Dispatchers.IO) {
            runCatching {
                val app = getExistingSecondaryApp(context)
                if (app != null) {
                    runCatching { FirebaseAuth.getInstance(app).signOut() }
                    runCatching { app.delete() }
                }
            }
            if (clearSavedConfig) {
                configStore.clearFirebaseConfig()
            }
            configStore.setStorageMode(StorageMode.LOCAL_ROOM)
        }
    }

    private fun mapInitError(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("API key", ignoreCase = true) -> "API Key format is invalid. Copy it directly from your Firebase project settings."
            msg.contains("Application ID", ignoreCase = true) -> "App ID format is invalid. Copy mobilesdk_app_id / appId from your Firebase config."
            else -> "Could not initialize Firebase: ${msg.take(120).ifBlank { "Check your 3 config values." }}"
        }
    }

    private fun mapSecondaryAuthError(e: Exception): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "Password is too weak. Use at least 6 characters."
        is FirebaseAuthUserCollisionException -> "An account with this email already exists. Switch to Sign In."
        is FirebaseAuthInvalidUserException -> "No account found with this email in your Firebase project. Try Create Account."
        is FirebaseAuthInvalidCredentialsException -> "Invalid email, password, or Firebase API key."
        is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Email/Password sign-in is disabled in your Firebase Console. Go to Authentication > Sign-in method and enable it."
            "ERROR_INVALID_API_KEY" -> "Your Firebase API key was rejected. Double-check it in Project Settings."
            else -> e.localizedMessage ?: "Firebase Auth error (${e.errorCode})."
        }
        else -> {
            val raw = e.message.orEmpty()
            when {
                raw.contains("API_KEY", ignoreCase = true) -> "Your Firebase API key is invalid."
                raw.contains("network", ignoreCase = true) -> "No internet connection. Check your network and try again."
                raw.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true) ->
                    "Authentication is not yet enabled in your Firebase Console. Open Authentication > Get Started first."
                else -> raw.take(140).ifBlank { "Sign-in failed. Check your Firebase config and network." }
            }
        }
    }

    private fun mapFirestoreHealthError(e: FirebaseFirestoreException): String = when (e.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Firestore rules rejected the test write. Paste the rules from Step 2 and click Publish in Firebase Console."
        FirebaseFirestoreException.Code.NOT_FOUND ->
            "Firestore database not created yet in this project. Open Firestore Database > Create database (Spark Free)."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Cannot reach Firestore. Check your internet connection and verify Project ID is exact."
        FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
            "Firestore is not ready yet. Wait a minute after creating the database and retry."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "Your secondary Firebase session expired. Please sign in again."
        else -> "Firestore error (${e.code.name}): ${e.message?.take(120).orEmpty()}"
    }

    private fun mapFirestoreGenericError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            raw.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "Firestore rules rejected the test write. Publish the rules from Step 2."
            raw.contains("API key", ignoreCase = true) ->
                "Your Firebase API key appears invalid."
            else -> raw.take(140).ifBlank { "Health check failed. Verify Project ID, App ID, API Key, and Firestore rules." }
        }
    }
}
