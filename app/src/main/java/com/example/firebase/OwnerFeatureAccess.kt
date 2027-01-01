package com.example.firebase

import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * Central access gate for owner-only preview features (VYOM Cloud Hub and Connectors).
 * Fail-closed: returns false when unauthenticated, email is blank, or Firebase is unavailable.
 */
object OwnerFeatureAccess {
    val OWNER_EMAILS = setOf(
        "rajujingade552@gmail.com",
        "kushalkjingade@gmail.com",
        "kushalkj2009@gmail.com",
        "kushalkj98@gmail.com",
        "kushalkjdeveloper@gmail.com",
    )

    fun isOwnerEmail(email: String?): Boolean {
        val normalized = email?.trim()?.lowercase().orEmpty()
        return normalized.isNotEmpty() && normalized in OWNER_EMAILS
    }

    fun isOwnerCurrentUser(): Boolean {
        return try {
            isOwnerEmail(Firebase.auth.currentUser?.email)
        } catch (_: Exception) {
            false
        }
    }
}
