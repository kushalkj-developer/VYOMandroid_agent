package com.example.dualstorage

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "chat_threads",
    indices = [Index(value = ["userId", "updatedAtMs"])],
)
data class ChatThreadEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val workspaceId: String = "",
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatThreadEntity::class,
            parentColumns = ["id"],
            childColumns = ["threadId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["threadId", "createdAtMs"]),
        Index(value = ["userId"]),
    ],
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val threadId: String,
    val userId: String,
    val role: String,
    val content: String,
    val createdAtMs: Long,
    val metadataJson: String = "",
)

@Dao
interface ChatThreadDao {
    @Query("SELECT * FROM chat_threads WHERE userId = :userId ORDER BY pinned DESC, updatedAtMs DESC")
    fun observeThreads(userId: String): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads WHERE userId = :userId ORDER BY pinned DESC, updatedAtMs DESC")
    suspend fun getThreadsOnce(userId: String): List<ChatThreadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: ChatThreadEntity)

    @Query("UPDATE chat_threads SET updatedAtMs = :updatedAtMs WHERE id = :threadId AND userId = :userId")
    suspend fun touchThread(threadId: String, userId: String, updatedAtMs: Long)

    @Query("DELETE FROM chat_threads WHERE id = :threadId AND userId = :userId")
    suspend fun deleteThread(threadId: String, userId: String)

    @Query("SELECT COUNT(*) FROM chat_threads WHERE userId = :userId")
    suspend fun countThreads(userId: String): Int
}

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId AND userId = :userId ORDER BY createdAtMs ASC")
    fun observeMessages(threadId: String, userId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId AND userId = :userId ORDER BY createdAtMs ASC")
    suspend fun getMessagesOnce(threadId: String, userId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query(
        "SELECT * FROM chat_messages WHERE userId = :userId " +
            "AND content LIKE '%' || :query || '%' ORDER BY createdAtMs DESC LIMIT :limit",
    )
    suspend fun searchMessages(userId: String, query: String, limit: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId AND userId = :userId")
    suspend fun deleteMessagesForThread(threadId: String, userId: String)
}

@Database(
    entities = [ChatThreadEntity::class, ChatMessageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class VyomDatabase : RoomDatabase() {
    abstract fun threadDao(): ChatThreadDao
    abstract fun messageDao(): ChatMessageDao

    companion object {
        @Volatile
        private var INSTANCE: VyomDatabase? = null

        fun getInstance(context: Context): VyomDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VyomDatabase::class.java,
                    "vyom_local_chat.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
