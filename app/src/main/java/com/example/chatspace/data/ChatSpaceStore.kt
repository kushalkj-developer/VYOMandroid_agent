package com.example.chatspace.data

import android.content.Context
import com.example.chatspace.model.ChatKeystoreCrypto
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ChatWorkspace
import com.example.chatspace.model.ModelProviderConfig
import com.example.system.ConsoleArchiveStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Offline-first, AES-256-GCM encrypted local storage for Chat Space threads, workspaces,
 * provider metadata, and write-only API keys. Never modifies or deletes original Console Archive files.
 */
class ChatSpaceStore(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val rootDir = File(appContext.filesDir, "vyom_chat_space").apply { mkdirs() }
    private val defaultWorkspaceDir = File(appContext.filesDir, "vyom_workspaces/default").apply { mkdirs() }
    private val exportsDir = File(appContext.filesDir, "console_exports").apply { mkdirs() }

    private val providersFile = File(rootDir, "providers.enc")
    private val apiKeysFile = File(rootDir, "provider_keys.enc")
    private val workspacesFile = File(rootDir, "workspaces.enc")
    private val threadsFile = File(rootDir, "threads.enc")
    private val metaPrefs = appContext.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun loadProviders(): List<ModelProviderConfig> {
        val raw = readDecrypted(providersFile) ?: return emptyList()
        return ChatSpaceCodec.decodeProviders(raw)
    }

    @Synchronized
    fun saveProviders(providers: List<ModelProviderConfig>) {
        writeEncrypted(providersFile, ChatSpaceCodec.encodeProviders(providers))
    }

    @Synchronized
    fun loadApiKey(providerId: String): String? {
        val map = readApiKeyMap()
        return map[providerId]?.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun saveApiKey(providerId: String, rawKey: String) {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return
        val map = readApiKeyMap().toMutableMap()
        map[providerId] = clean
        writeApiKeyMap(map)
    }

    @Synchronized
    fun deleteApiKey(providerId: String) {
        val map = readApiKeyMap().toMutableMap()
        if (map.remove(providerId) != null) {
            writeApiKeyMap(map)
        }
    }

    @Synchronized
    fun loadWorkspaces(): List<ChatWorkspace> {
        val existing = readDecrypted(workspacesFile)?.let(ChatSpaceCodec::decodeWorkspaces).orEmpty()
        if (existing.isEmpty()) {
            val def = defaultWorkspace()
            saveWorkspaces(listOf(def))
            return listOf(def)
        }
        return existing
    }

    @Synchronized
    fun saveWorkspaces(workspaces: List<ChatWorkspace>) {
        writeEncrypted(workspacesFile, ChatSpaceCodec.encodeWorkspaces(workspaces))
    }

    @Synchronized
    fun loadThreads(): List<ChatThread> {
        val raw = readDecrypted(threadsFile) ?: return emptyList()
        return ChatSpaceCodec.decodeThreads(raw)
            .sortedWith(compareByDescending<ChatThread> { it.pinned }.thenByDescending { it.updatedAtMillis })
    }

    @Synchronized
    fun saveThreads(threads: List<ChatThread>) {
        writeEncrypted(threadsFile, ChatSpaceCodec.encodeThreads(threads))
    }

    fun getSelectedProviderId(): String? = metaPrefs.getString(KEY_SELECTED_PROVIDER_ID, null)

    fun setSelectedProviderId(id: String?) {
        metaPrefs.edit().putString(KEY_SELECTED_PROVIDER_ID, id).apply()
    }

    fun getSelectedWorkspaceId(): String =
        metaPrefs.getString(KEY_SELECTED_WORKSPACE_ID, DEFAULT_WORKSPACE_ID) ?: DEFAULT_WORKSPACE_ID

    fun setSelectedWorkspaceId(id: String) {
        metaPrefs.edit().putString(KEY_SELECTED_WORKSPACE_ID, id).apply()
    }

    fun defaultWorkspace(): ChatWorkspace = ChatWorkspace(
        id = DEFAULT_WORKSPACE_ID,
        name = "Default Workspace",
        rootPath = defaultWorkspaceDir.absolutePath,
        isSystemMigrated = false,
    )

    fun isConsoleMigrationDone(): Boolean = metaPrefs.getBoolean(KEY_CONSOLE_MIGRATED, false)

    /**
     * One-time idempotent migration of legacy [ConsoleArchiveStore] branches into [ChatThread]s.
     * Returns newly added threads count. Original console archive files are NEVER deleted or modified.
     */
    suspend fun migrateConsoleArchiveIfNeeded(
        consoleArchiveStore: ConsoleArchiveStore = ConsoleArchiveStore(appContext),
    ): Int = withContext(Dispatchers.IO) {
        if (isConsoleMigrationDone()) return@withContext 0
        val branches = consoleArchiveStore.load()
        if (branches.isEmpty()) {
            metaPrefs.edit().putBoolean(KEY_CONSOLE_MIGRATED, true).apply()
            return@withContext 0
        }

        val currentThreads = loadThreads().toMutableList()
        val existingSourceIds = currentThreads.mapNotNull { it.sourceConsoleBranchId }.toSet()
        var added = 0

        branches.forEach { branch ->
            if (branch.id in existingSourceIds) return@forEach
            val fullTexts = HashMap<String, String>(branch.entries.size)
            branch.entries.forEach { entry ->
                val full = runCatching { consoleArchiveStore.readFullText(entry.id) }
                    .getOrDefault(entry.text)
                fullTexts[entry.id] = full
            }
            val converted = ChatSpaceCodec.convertConsoleBranch(branch) { entryId, fallback ->
                fullTexts[entryId].orEmpty().ifBlank { fallback }
            }
            currentThreads.add(converted)
            added++
        }

        if (added > 0) {
            val workspaces = loadWorkspaces().toMutableList()
            if (workspaces.none { it.id == ChatSpaceCodec.MIGRATED_WORKSPACE_ID }) {
                workspaces.add(
                    ChatWorkspace(
                        id = ChatSpaceCodec.MIGRATED_WORKSPACE_ID,
                        name = ChatSpaceCodec.MIGRATED_WORKSPACE_NAME,
                        rootPath = File(appContext.filesDir, "console_blobs").absolutePath,
                        isSystemMigrated = true,
                    ),
                )
                saveWorkspaces(workspaces)
            }
            saveThreads(currentThreads)
        }

        metaPrefs.edit().putBoolean(KEY_CONSOLE_MIGRATED, true).apply()
        added
    }

    fun writeExportFile(thread: ChatThread, asJson: Boolean): File {
        val safeTitle = thread.title.replace(Regex("[^A-Za-z0-9._-]+"), "_").take(40).ifBlank { "chat" }
        val ext = if (asJson) "json" else "md"
        val file = File(exportsDir, "vyom_chat_${safeTitle}_${System.currentTimeMillis()}.$ext")
        val content = if (asJson) {
            ChatSpaceCodec.exportThreadJson(thread)
        } else {
            ChatSpaceCodec.exportThreadMarkdown(thread)
        }
        file.writeText(content, StandardCharsets.UTF_8)
        return file
    }

    private fun readApiKeyMap(): Map<String, String> {
        val raw = readDecrypted(apiKeysFile) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { k ->
                    put(k, obj.optString(k, ""))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeApiKeyMap(map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        writeEncrypted(apiKeysFile, obj.toString())
    }

    private fun readDecrypted(file: File): String? {
        if (!file.exists()) return null
        return runCatching {
            val payload = file.readBytes()
            if (payload.isEmpty()) return null
            String(ChatKeystoreCrypto.decryptBytes(payload), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun writeEncrypted(file: File, plainText: String) {
        val encrypted = ChatKeystoreCrypto.encryptBytes(plainText.toByteArray(StandardCharsets.UTF_8))
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(encrypted)
        if (!tmp.renameTo(file)) {
            file.writeBytes(encrypted)
            tmp.delete()
        }
    }

    companion object {
        const val DEFAULT_WORKSPACE_ID = "workspace_default"
        private const val META_PREFS = "vyom_chat_space_meta"
        private const val KEY_SELECTED_PROVIDER_ID = "selected_provider_id"
        private const val KEY_SELECTED_WORKSPACE_ID = "selected_workspace_id"
        private const val KEY_CONSOLE_MIGRATED = "console_archive_migrated_v1"
    }
}
