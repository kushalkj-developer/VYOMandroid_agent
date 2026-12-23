package com.example.hub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persistent on-device FIFO queue for outgoing vyom-hub POST /messages payloads.
 * Stores entries when Cloudflare is unreachable, times out, returns 5xx/401,
 * or before VYOM_SECRET has been saved, and survives process restarts.
 */
class VyomPendingQueueStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun loadAll(): List<QueuedVyomMessage> = synchronized(lock) {
        val raw = prefs.getString(KEY_QUEUE_JSON, null) ?: return emptyList()
        decodeQueue(raw)
    }

    fun count(): Int = synchronized(lock) {
        loadAll().size
    }

    /**
     * Enqueues a message in FIFO order, deduplicating identical (role, content)
     * enqueued within the dedupe window and capping at [VyomHubDefaults.MAX_PENDING_QUEUE_SIZE].
     */
    fun enqueue(
        role: String,
        content: String,
        device: String = VyomHubDefaults.DEVICE_ID,
        createdAtMillis: Long = System.currentTimeMillis(),
        id: String = "q_${UUID.randomUUID().toString().take(12)}",
    ): List<QueuedVyomMessage> = synchronized(lock) {
        val clean = content.trim()
        val current = loadAll()
        if (clean.isEmpty()) return current
        val next = enqueueIntoList(
            existing = current,
            item = QueuedVyomMessage(
                id = id,
                role = role,
                content = clean,
                device = device,
                createdAtMillis = createdAtMillis,
                attempts = 0,
            ),
            maxSize = VyomHubDefaults.MAX_PENDING_QUEUE_SIZE,
        )
        saveLocked(next)
        next
    }

    fun removeById(id: String): List<QueuedVyomMessage> = synchronized(lock) {
        val next = loadAll().filterNot { it.id == id }
        saveLocked(next)
        next
    }

    fun incrementAttempt(id: String): List<QueuedVyomMessage> = synchronized(lock) {
        val next = loadAll().map { item ->
            if (item.id == id) item.copy(attempts = item.attempts + 1) else item
        }
        saveLocked(next)
        next
    }

    fun clear() = synchronized(lock) {
        prefs.edit().remove(KEY_QUEUE_JSON).apply()
    }

    private fun saveLocked(items: List<QueuedVyomMessage>) {
        prefs.edit().putString(KEY_QUEUE_JSON, encodeQueue(items)).apply()
    }

    companion object {
        private const val PREFS_NAME = "vyom_hub_pending_queue"
        private const val KEY_QUEUE_JSON = "pending_messages_json"
        private const val DEDUPE_WINDOW_MS = 5_000L

        internal fun enqueueIntoList(
            existing: List<QueuedVyomMessage>,
            item: QueuedVyomMessage,
            maxSize: Int = VyomHubDefaults.MAX_PENDING_QUEUE_SIZE,
        ): List<QueuedVyomMessage> {
            val isDuplicate = existing.any { prev ->
                prev.id == item.id ||
                    (prev.role == item.role &&
                        prev.device == item.device &&
                        prev.content == item.content &&
                        kotlin.math.abs(prev.createdAtMillis - item.createdAtMillis) <= DEDUPE_WINDOW_MS)
            }
            if (isDuplicate) return existing
            val combined = existing + item
            return if (combined.size > maxSize) {
                combined.takeLast(maxSize)
            } else {
                combined
            }
        }

        internal fun encodeQueue(items: List<QueuedVyomMessage>): String {
            val arr = JSONArray()
            for (item in items) {
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("role", item.role)
                    put("content", item.content)
                    put("device", item.device)
                    put("createdAtMillis", item.createdAtMillis)
                    put("attempts", item.attempts)
                }
                arr.put(obj)
            }
            return arr.toString()
        }

        internal fun decodeQueue(raw: String): List<QueuedVyomMessage> {
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val content = obj.optString("content", "").trim()
                        if (content.isEmpty()) continue
                        add(
                            QueuedVyomMessage(
                                id = obj.optString("id", "q_$i"),
                                role = obj.optString("role", "user"),
                                content = content,
                                device = obj.optString("device", VyomHubDefaults.DEVICE_ID),
                                createdAtMillis = obj.optLong("createdAtMillis", 0L),
                                attempts = obj.optInt("attempts", 0),
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
