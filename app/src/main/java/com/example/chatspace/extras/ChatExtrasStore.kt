package com.example.chatspace.extras

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.chatspace.model.ChatKeystoreCrypto
import com.example.chatspace.search.SearchProviderType
import com.example.chatspace.search.WebSearchConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

data class SavedPromptItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val isSkill: Boolean = false,
)

/**
 * Local encrypted store for Phase 4/5 extras:
 * - Saved prompts & skills
 * - Per-workspace project memory
 * - Auto-fallback model toggle
 * - Pluggable web search configuration & encrypted search API key
 */
class ChatExtrasStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "vyom_chat_space").apply { mkdirs() }
    private val promptsFile = File(dir, "prompts.enc")
    private val memoryFile = File(dir, "workspace_memory.enc")
    private val searchConfigFile = File(dir, "search_config.enc")
    private val searchKeyFile = File(dir, "search_key.enc")
    private val prefs = appContext.getSharedPreferences("vyom_chat_extras_meta", Context.MODE_PRIVATE)

    @Synchronized
    fun loadPrompts(): List<SavedPromptItem> {
        val raw = readDecrypted(promptsFile) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SavedPromptItem(
                            id = o.optString("id").ifBlank { continue },
                            title = o.optString("title", "Prompt"),
                            content = o.optString("content", ""),
                            isSkill = o.optBoolean("isSkill", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun savePrompts(list: List<SavedPromptItem>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("title", p.title)
                    put("content", p.content)
                    put("isSkill", p.isSkill)
                },
            )
        }
        writeEncrypted(promptsFile, arr.toString())
    }

    @Synchronized
    fun loadWorkspaceMemory(workspaceId: String): String {
        return loadAllMemoryMap()[workspaceId].orEmpty()
    }

    @Synchronized
    fun saveWorkspaceMemory(workspaceId: String, text: String) {
        val map = loadAllMemoryMap().toMutableMap()
        if (text.isBlank()) map.remove(workspaceId) else map[workspaceId] = text.trim()
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        writeEncrypted(memoryFile, obj.toString())
    }

    private fun loadAllMemoryMap(): Map<String, String> {
        val raw = readDecrypted(memoryFile) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap { obj.keys().forEach { k -> put(k, obj.optString(k, "")) } }
        }.getOrDefault(emptyMap())
    }

    @Synchronized
    fun loadSearchConfig(): WebSearchConfig {
        val raw = readDecrypted(searchConfigFile) ?: return WebSearchConfig()
        return runCatching {
            val o = JSONObject(raw)
            WebSearchConfig(
                provider = runCatching { SearchProviderType.valueOf(o.optString("provider")) }
                    .getOrDefault(SearchProviderType.TAVILY),
                endpointUrl = o.optString("endpointUrl", ""),
                keyPreview = o.optString("keyPreview", ""),
                enabled = o.optBoolean("enabled", false),
            )
        }.getOrDefault(WebSearchConfig())
    }

    @Synchronized
    fun saveSearchConfig(config: WebSearchConfig, rawApiKey: String?) {
        val cleanKey = rawApiKey?.trim().orEmpty()
        val preview = if (cleanKey.isNotEmpty()) {
            writeEncrypted(searchKeyFile, cleanKey)
            ChatKeystoreCrypto.maskApiKey(cleanKey)
        } else {
            config.keyPreview
        }
        val obj = JSONObject().apply {
            put("provider", config.provider.name)
            put("endpointUrl", config.endpointUrl.trim())
            put("keyPreview", preview)
            put("enabled", config.enabled)
        }
        writeEncrypted(searchConfigFile, obj.toString())
    }

    @Synchronized
    fun loadSearchApiKey(): String = readDecrypted(searchKeyFile).orEmpty()

    fun isAutoFallbackEnabled(): Boolean = prefs.getBoolean("auto_fallback_enabled", true)

    fun setAutoFallbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("auto_fallback_enabled", enabled).apply()
    }

    private fun readDecrypted(file: File): String? {
        if (!file.exists()) return null
        return runCatching {
            String(ChatKeystoreCrypto.decryptBytes(file.readBytes()), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun writeEncrypted(file: File, plain: String) {
        val enc = ChatKeystoreCrypto.encryptBytes(plain.toByteArray(StandardCharsets.UTF_8))
        file.writeBytes(enc)
    }
}

/**
 * Sends a local Android notification when a long-running Chat Space Agent task finishes.
 * Safely respects POST_NOTIFICATIONS runtime permission on Android 13+.
 */
object ChatTaskNotifier {
    private const val CHANNEL_ID = "vyom_chat_tasks"
    private const val NOTIFICATION_ID = 4401

    fun notifyTaskComplete(context: Context, title: String, summary: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Chat Space Tasks",
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
                nm.createNotificationChannel(ch)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(summary.take(120))
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
        }
    }
}
