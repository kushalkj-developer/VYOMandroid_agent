package com.example.dualstorage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Offline, private Room (SQLite) implementation scoped strictly by userId.
 */
class LocalRoomStorageRepository(
    private val database: VyomDatabase,
    private val userIdProvider: () -> String,
) : StorageRepository {

    override val backendMode: StorageMode = StorageMode.LOCAL_ROOM

    private val threadDao = database.threadDao()
    private val messageDao = database.messageDao()

    override fun getThreads(): Flow<List<StorageChatThread>> {
        val uid = resolveUserId()
        return threadDao.observeThreads(uid).map { rows ->
            rows.map { it.toDomain() }
        }
    }

    override fun getMessages(threadId: String): Flow<List<StorageChatMessage>> {
        val uid = resolveUserId()
        return messageDao.observeMessages(threadId, uid).map { rows ->
            rows.map { it.toDomain() }
        }
    }

    override suspend fun saveThread(thread: StorageChatThread): Result<Unit> = runCatchingIO {
        val uid = resolveUserId()
        threadDao.upsertThread(thread.copy(userId = uid).toEntity())
    }

    override suspend fun saveMessage(message: StorageChatMessage): Result<Unit> = runCatchingIO {
        val uid = resolveUserId()
        val existingThreads = threadDao.getThreadsOnce(uid)
        if (existingThreads.none { it.id == message.threadId }) {
            threadDao.upsertThread(
                ChatThreadEntity(
                    id = message.threadId,
                    userId = uid,
                    title = message.content.take(44).trim().ifBlank { "New Chat" },
                    createdAtMs = message.createdAtMs,
                    updatedAtMs = message.createdAtMs,
                ),
            )
        }
        messageDao.upsertMessage(message.copy(userId = uid).toEntity())
        threadDao.touchThread(message.threadId, uid, message.createdAtMs)
    }

    override suspend fun searchMessages(query: String, limit: Int): Result<List<StorageChatMessage>> =
        runCatchingIO {
            val clean = query.trim()
            if (clean.isEmpty()) return@runCatchingIO emptyList()
            val uid = resolveUserId()
            messageDao.searchMessages(uid, clean, limit.coerceIn(1, 100)).map { it.toDomain() }
        }

    override suspend fun deleteThread(threadId: String): Result<Unit> = runCatchingIO {
        val uid = resolveUserId()
        messageDao.deleteMessagesForThread(threadId, uid)
        threadDao.deleteThread(threadId, uid)
    }

    suspend fun getSnapshotForCopy(): Pair<List<StorageChatThread>, List<StorageChatMessage>> =
        withContext(Dispatchers.IO) {
            val uid = resolveUserId()
            val threads = threadDao.getThreadsOnce(uid).map { it.toDomain() }
            val messages = threads.flatMap { t ->
                messageDao.getMessagesOnce(t.id, uid).map { it.toDomain() }
            }
            threads to messages
        }

    suspend fun countLocalThreads(): Int = withContext(Dispatchers.IO) {
        threadDao.countThreads(resolveUserId())
    }

    private fun resolveUserId(): String =
        userIdProvider().trim().ifBlank { GUEST_LOCAL_USER_ID }

    private suspend fun <T> runCatchingIO(block: suspend () -> T): Result<T> {
        return try {
            Result.success(withContext(Dispatchers.IO) { block() })
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun ChatThreadEntity.toDomain() = StorageChatThread(
        id = id,
        userId = userId,
        title = title,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        pinned = pinned,
        archived = archived,
        workspaceId = workspaceId,
    )

    private fun StorageChatThread.toEntity() = ChatThreadEntity(
        id = id,
        userId = userId,
        title = title,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        pinned = pinned,
        archived = archived,
        workspaceId = workspaceId,
    )

    private fun ChatMessageEntity.toDomain() = StorageChatMessage(
        id = id,
        threadId = threadId,
        userId = userId,
        role = role,
        content = content,
        createdAtMs = createdAtMs,
        metadataJson = metadataJson,
    )

    private fun StorageChatMessage.toEntity() = ChatMessageEntity(
        id = id,
        threadId = threadId,
        userId = userId,
        role = role,
        content = content,
        createdAtMs = createdAtMs,
        metadataJson = metadataJson,
    )

    companion object {
        const val GUEST_LOCAL_USER_ID = "guest_local"
    }
}
