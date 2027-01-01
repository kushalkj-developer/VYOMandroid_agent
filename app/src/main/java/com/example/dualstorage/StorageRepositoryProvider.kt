package com.example.dualstorage

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dynamic router exposing the active StorageRepository (Local Room DB or User Spark Firebase),
 * a read-only search hook ready for Vyom's MCP Connectors, and optional manual Local -> Cloud copy.
 */
class StorageRepositoryProvider(
    context: Context,
    private val configStore: UserConfigStore,
    private val userIdProvider: () -> String,
) {
    private val appContext = context.applicationContext
    private val database = VyomDatabase.getInstance(appContext)

    val localRepository = LocalRoomStorageRepository(
        database = database,
        userIdProvider = userIdProvider,
    )

    val userFirebaseRepository = UserFirebaseStorageRepository(
        firestoreProvider = { UserFirebaseManager.getSecondaryFirestore(appContext) },
        authProvider = { UserFirebaseManager.getSecondaryAuth(appContext) },
    )

    private val _activeMode = MutableStateFlow(StorageMode.LOCAL_ROOM)
    val activeMode: StateFlow<StorageMode> = _activeMode.asStateFlow()

    val storageModeFlow: Flow<StorageMode> = configStore.storageModeFlow

    suspend fun refreshActiveMode(): StorageMode {
        val stored = configStore.getStorageMode()
        val resolved = when {
            stored == StorageMode.USER_FIREBASE &&
                UserFirebaseManager.getExistingSecondaryApp(appContext) != null -> StorageMode.USER_FIREBASE
            stored == StorageMode.USER_FIREBASE -> {
                val restored = UserFirebaseManager.restoreAtStartup(appContext, configStore)
                if (restored) StorageMode.USER_FIREBASE else StorageMode.LOCAL_ROOM
            }
            else -> StorageMode.LOCAL_ROOM
        }
        _activeMode.value = resolved
        return resolved
    }

    fun getActiveRepository(): StorageRepository {
        return if (_activeMode.value == StorageMode.USER_FIREBASE &&
            UserFirebaseManager.getSecondaryAuth(appContext)?.currentUser != null
        ) {
            userFirebaseRepository
        } else {
            localRepository
        }
    }

    suspend fun switchToLocalRoom(disconnectUserFirebase: Boolean = false) {
        if (disconnectUserFirebase) {
            UserFirebaseManager.disconnect(appContext, configStore, clearSavedConfig = true)
        } else {
            configStore.setStorageMode(StorageMode.LOCAL_ROOM)
        }
        _activeMode.value = StorageMode.LOCAL_ROOM
    }

    suspend fun activateUserFirebase(verifiedConfig: UserFirebaseConfig) {
        configStore.saveFirebaseConfig(verifiedConfig)
        configStore.setStorageMode(StorageMode.USER_FIREBASE)
        _activeMode.value = StorageMode.USER_FIREBASE
    }

    /**
     * Read-only search hook ready for Vyom's MCP Connectors and Coding Space tools.
     */
    suspend fun searchConversationsForMcp(query: String, limit: Int = 20): Result<List<McpConversationSearchResult>> {
        val repo = getActiveRepository()
        return repo.searchMessages(query, limit).map { messages ->
            messages.map { m ->
                McpConversationSearchResult(
                    source = repo.backendMode,
                    messageId = m.id,
                    threadId = m.threadId,
                    role = m.role,
                    snippet = m.content.take(280),
                    createdAtMs = m.createdAtMs,
                )
            }
        }
    }

    /**
     * Optional one-tap copy from Local Room DB into the user's verified secondary Firebase.
     * Never runs automatically when switching modes.
     */
    suspend fun copyLocalChatsToUserFirebase(): CopyMigrationReport {
        val secondaryUser = UserFirebaseManager.getSecondaryAuth(appContext)?.currentUser
            ?: return CopyMigrationReport(0, 0, "Please connect and sign in to your Firebase project first.")

        return runCatching {
            val (threads, messages) = localRepository.getSnapshotForCopy()
            var copiedThreads = 0
            var copiedMessages = 0
            for (t in threads) {
                val res = userFirebaseRepository.saveThread(t.copy(userId = secondaryUser.uid))
                if (res.isSuccess) copiedThreads++
            }
            for (m in messages) {
                val res = userFirebaseRepository.saveMessage(m.copy(userId = secondaryUser.uid))
                if (res.isSuccess) copiedMessages++
            }
            CopyMigrationReport(copiedThreads, copiedMessages)
        }.getOrElse { err ->
            CopyMigrationReport(0, 0, err.message ?: "Failed to copy local chats.")
        }
    }
}
