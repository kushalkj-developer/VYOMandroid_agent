package com.example.dualstorage

import kotlinx.coroutines.flow.Flow

/**
 * Unified, MCP-ready conversation storage contract.
 * Chat Space, Coding Space, and MCP Connectors query this interface without knowing
 * whether the backing store is Local Room DB or the user's secondary Spark Firebase.
 */
interface StorageRepository {
    val backendMode: StorageMode

    fun getThreads(): Flow<List<StorageChatThread>>

    fun getMessages(threadId: String): Flow<List<StorageChatMessage>>

    suspend fun saveThread(thread: StorageChatThread): Result<Unit>

    suspend fun saveMessage(message: StorageChatMessage): Result<Unit>

    suspend fun searchMessages(query: String, limit: Int = 30): Result<List<StorageChatMessage>>

    suspend fun deleteThread(threadId: String): Result<Unit>
}

data class McpConversationSearchResult(
    val source: StorageMode,
    val messageId: String,
    val threadId: String,
    val role: String,
    val snippet: String,
    val createdAtMs: Long,
)
