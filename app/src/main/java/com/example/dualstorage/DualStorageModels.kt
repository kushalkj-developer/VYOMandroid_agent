package com.example.dualstorage

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import java.util.UUID

enum class StorageMode(val label: String, val shortBadge: String) {
    UNSET("Not Chosen", "Setup"),
    LOCAL_ROOM("Local Device Database", "Local"),
    USER_FIREBASE("Your Firebase (Spark)", "Cloud"),
}

data class UserFirebaseConfig(
    val projectId: String,
    val appId: String,
    val apiKey: String,
    val userEmail: String = "",
    val lastVerifiedMs: Long = 0L,
) {
    val isComplete: Boolean
        get() = projectId.isNotBlank() && appId.isNotBlank() && apiKey.isNotBlank()

    val maskedApiKey: String
        get() {
            val clean = apiKey.trim()
            if (clean.length <= 8) return "••••••••"
            return "${clean.take(4)}••••${clean.takeLast(4)}"
        }
}

@Keep
@IgnoreExtraProperties
data class StorageChatThread(
    @DocumentId val id: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val title: String = "New Chat",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    @get:PropertyName("pinned") @PropertyName("pinned") val pinned: Boolean = false,
    @get:PropertyName("archived") @PropertyName("archived") val archived: Boolean = false,
    val workspaceId: String = "",
    val serverUpdatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class StorageChatMessage(
    @DocumentId val id: String = UUID.randomUUID().toString(),
    val threadId: String = "",
    val userId: String = "",
    val role: String = "user", // "user", "assistant", "system"
    val content: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val metadataJson: String = "", // lightweight local attachment paths / model label
    val serverCreatedAt: Timestamp? = null,
)

sealed interface UserFirebaseAuthResult {
    data class Success(val uid: String, val email: String) : UserFirebaseAuthResult
    data class Failure(val message: String) : UserFirebaseAuthResult
}

sealed interface HealthCheckResult {
    data class Passed(val verifiedAtMs: Long, val latencyMs: Long) : HealthCheckResult
    data class Failed(val message: String, val code: String? = null) : HealthCheckResult
}

data class CopyMigrationReport(
    val threadsCopied: Int,
    val messagesCopied: Int,
    val error: String? = null,
) {
    val ok: Boolean get() = error == null
}
