package com.example.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

object FirebaseInitializer {
    private const val TAG = "FirebaseInitializer"

    // Project constants from google-services.json for programmatic fallback
    private const val APPLICATION_ID = "1:74780653388:android:ff4d86bb29cf30376dc1e9"
    private const val API_KEY = "AIzaSyCw0v-x8hpgmZte4JMmjpDOF128Lr7EL0w"
    private const val PROJECT_ID = "gen-lang-client-0257685633"
    private const val GCM_SENDER_ID = "74780653388"
    private const val STORAGE_BUCKET = "gen-lang-client-0257685633.firebasestorage.app"
    const val DEFAULT_DATABASE_ID = "ai-studio-android-voiceorb-0ac6c793-8d4d-41fa-89b2-4a6fde07543f"

    fun ensureInitialized(context: Context): Boolean {
        return try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                return true
            }

            // 1. Try standard initialization from generated google-services resources
            try {
                FirebaseApp.initializeApp(context)
                if (FirebaseApp.getApps(context).isNotEmpty()) {
                    Log.d(TAG, "Standard Firebase initialization succeeded.")
                    return true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Standard Firebase initialization failed, trying programmatic fallback: ${e.message}")
            }

            // 2. Programmatic fallback using project constants
            val options = FirebaseOptions.Builder()
                .setApplicationId(APPLICATION_ID)
                .setApiKey(API_KEY)
                .setProjectId(PROJECT_ID)
                .setGcmSenderId(GCM_SENDER_ID)
                .setStorageBucket(STORAGE_BUCKET)
                .build()

            FirebaseApp.initializeApp(context, options)
            val success = FirebaseApp.getApps(context).isNotEmpty()
            if (success) {
                Log.d(TAG, "Programmatic Firebase initialization succeeded.")
            } else {
                Log.e(TAG, "Programmatic Firebase initialization yielded no active apps.")
            }
            success
        } catch (e: Exception) {
            Log.e(TAG, "All Firebase initialization attempts failed", e)
            false
        }
    }
}
