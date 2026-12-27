package com.example.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp

object FirebaseInitializer {
    private const val TAG = "FirebaseInitializer"

    fun ensureInitialized(context: Context): Boolean {
        return try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                return true
            }
            val app = FirebaseApp.initializeApp(context)
            val initialized = app != null || FirebaseApp.getApps(context).isNotEmpty()
            if (initialized) {
                Log.d(TAG, "Firebase initialized from google-services configuration.")
            } else {
                Log.w(TAG, "FirebaseApp.initializeApp returned null (google-services.json may be missing).")
            }
            initialized
        } catch (e: Exception) {
            Log.e(TAG, "Firebase initialization failed", e)
            false
        }
    }
}
