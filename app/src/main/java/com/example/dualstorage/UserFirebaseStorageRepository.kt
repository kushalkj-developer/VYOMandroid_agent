package com.example.dualstorage

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Secondary Spark-plan Firestore implementation backed by the user's own named FirebaseApp
 * ("user_firebase"). Only text conversations and lightweight attachment metadata sync here;
 * generated images/videos remain stored locally on-device.
 */
class UserFirebaseStorageRepository(
    private val firestoreProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth?,
) : StorageRepository {

    override val backendMode: StorageMode = StorageMode.USER_FIREBASE

    override fun getThreads(): Flow<List<StorageChatThread>> = callbackFlow {
        val db = firestoreProvider()
        val uid = authProvider()?.currentUser?.uid
        if (db == null || uid.isNullOrBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val listener = db.collection(USERS_COLLECTION)
            .document(uid)
            .collection(THREADS_COLLECTION)
            .orderBy("updatedAtMs", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toThreadOrNull(uid)
                }.sortedWith(
                    compareByDescending<StorageChatThread> { it.pinned }
                        .thenByDescending { it.updatedAtMs },
                )
                trySend(items)
            }

        awaitClose { listener.remove() }
    }

    override fun getMessages(threadId: String): Flow<List<StorageChatMessage>> = callbackFlow {
        val db = firestoreProvider()
        val uid = authProvider()?.currentUser?.uid
        if (db == null || uid.isNullOrBlank() || !isValidDocId(threadId)) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val listener = db.collection(USERS_COLLECTION)
            .document(uid)
            .collection(THREADS_COLLECTION)
            .document(threadId)
            .collection(MESSAGES_COLLECTION)
            .orderBy("createdAtMs", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toMessageOrNull(threadId, uid)
                }
                trySend(items)
            }

        awaitClose { listener.remove() }
    }

    override suspend fun saveThread(thread: StorageChatThread): Result<Unit> {
        val (db, uid) = requireSecondarySession().getOrElse { return Result.failure(it) }
        if (!isValidDocId(thread.id)) {
            return Result.failure(IllegalArgumentException("Invalid thread ID format."))
        }
        return try {
            val data = mapOf(
                "userId" to uid,
                "title" to thread.title.take(MAX_TITLE_LENGTH),
                "createdAtMs" to thread.createdAtMs,
                "updatedAtMs" to thread.updatedAtMs,
                "pinned" to thread.pinned,
                "archived" to thread.archived,
                "workspaceId" to thread.workspaceId.take(MAX_ID_LENGTH),
                "serverUpdatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(USERS_COLLECTION)
                .document(uid)
                .collection(THREADS_COLLECTION)
                .document(thread.id)
                .set(data)
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveMessage(message: StorageChatMessage): Result<Unit> {
        val (db, uid) = requireSecondarySession().getOrElse { return Result.failure(it) }
        if (!isValidDocId(message.threadId) || !isValidDocId(message.id)) {
            return Result.failure(IllegalArgumentException("Invalid thread or message ID format."))
        }
        return try {
            val threadRef = db.collection(USERS_COLLECTION)
                .document(uid)
                .collection(THREADS_COLLECTION)
                .document(message.threadId)

            val msgData = mapOf(
                "threadId" to message.threadId,
                "userId" to uid,
                "role" to message.role.take(MAX_ROLE_LENGTH),
                "content" to message.content.take(MAX_CONTENT_LENGTH),
                "createdAtMs" to message.createdAtMs,
                "metadataJson" to message.metadataJson.take(MAX_METADATA_LENGTH),
                "serverCreatedAt" to FieldValue.serverTimestamp(),
            )
            threadRef.collection(MESSAGES_COLLECTION)
                .document(message.id)
                .set(msgData)
                .await()

            threadRef.set(
                mapOf(
                    "userId" to uid,
                    "updatedAtMs" to message.createdAtMs,
                    "serverUpdatedAt" to FieldValue.serverTimestamp(),
                ),
                com.google.firebase.firestore.SetOptions.merge(),
            ).await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun searchMessages(query: String, limit: Int): Result<List<StorageChatMessage>> {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return Result.success(emptyList())
        val (db, uid) = requireSecondarySession().getOrElse { return Result.failure(it) }
        val maxHits = limit.coerceIn(1, 50)

        return try {
            val threadDocs = db.collection(USERS_COLLECTION)
                .document(uid)
                .collection(THREADS_COLLECTION)
                .orderBy("updatedAtMs", Query.Direction.DESCENDING)
                .limit(20)
                .get()
                .await()

            val hits = mutableListOf<StorageChatMessage>()
            for (threadDoc in threadDocs.documents) {
                if (hits.size >= maxHits) break
                val msgSnap = threadDoc.reference
                    .collection(MESSAGES_COLLECTION)
                    .orderBy("createdAtMs", Query.Direction.DESCENDING)
                    .limit(40)
                    .get()
                    .await()
                for (mDoc in msgSnap.documents) {
                    val m = mDoc.toMessageOrNull(threadDoc.id, uid) ?: continue
                    if (m.content.lowercase().contains(clean)) {
                        hits.add(m)
                        if (hits.size >= maxHits) break
                    }
                }
            }
            Result.success(hits.sortedByDescending { it.createdAtMs })
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteThread(threadId: String): Result<Unit> {
        val (db, uid) = requireSecondarySession().getOrElse { return Result.failure(it) }
        if (!isValidDocId(threadId)) {
            return Result.failure(IllegalArgumentException("Invalid thread ID format."))
        }
        return try {
            val threadRef = db.collection(USERS_COLLECTION)
                .document(uid)
                .collection(THREADS_COLLECTION)
                .document(threadId)

            val msgs = threadRef.collection(MESSAGES_COLLECTION).get().await()
            val batch = db.batch()
            for (m in msgs.documents) {
                batch.delete(m.reference)
            }
            batch.delete(threadRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun requireSecondarySession(): Result<Pair<FirebaseFirestore, String>> {
        val db = firestoreProvider()
            ?: return Result.failure(IllegalStateException("Your Firebase project is not connected."))
        val uid = authProvider()?.currentUser?.uid
        if (uid.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Please sign in to your Firebase project first."))
        }
        return Result.success(db to uid)
    }

    private fun DocumentSnapshot.toThreadOrNull(uid: String): StorageChatThread? {
        return runCatching {
            StorageChatThread(
                id = id,
                userId = getString("userId") ?: uid,
                title = getString("title") ?: "New Chat",
                createdAtMs = (get("createdAtMs") as? Number)?.toLong() ?: 0L,
                updatedAtMs = (get("updatedAtMs") as? Number)?.toLong() ?: 0L,
                pinned = getBoolean("pinned") ?: false,
                archived = getBoolean("archived") ?: false,
                workspaceId = getString("workspaceId").orEmpty(),
                serverUpdatedAt = getTimestamp("serverUpdatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            )
        }.getOrNull()
    }

    private fun DocumentSnapshot.toMessageOrNull(threadId: String, uid: String): StorageChatMessage? {
        return runCatching {
            StorageChatMessage(
                id = id,
                threadId = getString("threadId") ?: threadId,
                userId = getString("userId") ?: uid,
                role = getString("role") ?: "user",
                content = getString("content").orEmpty(),
                createdAtMs = (get("createdAtMs") as? Number)?.toLong() ?: 0L,
                metadataJson = getString("metadataJson").orEmpty(),
                serverCreatedAt = getTimestamp("serverCreatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            )
        }.getOrNull()
    }

    private fun isValidDocId(raw: String): Boolean =
        raw.length in 1..MAX_ID_LENGTH && VALID_DOC_ID_REGEX.matches(raw)

    companion object {
        private const val USERS_COLLECTION = "users"
        private const val THREADS_COLLECTION = "threads"
        private const val MESSAGES_COLLECTION = "messages"
        private const val MAX_ID_LENGTH = 128
        private const val MAX_TITLE_LENGTH = 120
        private const val MAX_ROLE_LENGTH = 32
        private const val MAX_CONTENT_LENGTH = 200_000
        private const val MAX_METADATA_LENGTH = 16_000
        private val VALID_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
    }
}
