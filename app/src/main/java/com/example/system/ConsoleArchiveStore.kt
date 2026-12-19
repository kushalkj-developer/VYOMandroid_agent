package com.example.system

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ConsoleEntryKind(val label: String) {
    VOICE_INPUT("VOICE"),
    TEXT_INPUT("TEXT"),
    JARVIS_REPLY("Z.I.O"),
    VISION("VISION"),
    SYSTEM("SYS"),
}

data class ConsoleEntry(
    val id: String = UUID.randomUUID().toString(),
    val kind: ConsoleEntryKind,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val routeLabel: String? = null,
    val modelName: String? = null,
    val sourcesCount: Int = 0,
)

data class ConsoleBranch(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis,
    val entries: List<ConsoleEntry> = emptyList(),
    val isLiveSession: Boolean = false,
)

/**
 * Pure JSON codec and filtering/export helpers for the Console archive (unit-testable).
 */
object ConsoleArchiveCodec {
    private const val MAX_BRANCHES = 60
    private const val MAX_ENTRIES_PER_BRANCH = 200
    private const val MAX_ENTRY_TEXT_CHARS = 8_000

    fun encodeJson(branches: List<ConsoleBranch>): String {
        val arr = JSONArray()
        branches.take(MAX_BRANCHES).forEach { branch ->
            val bObj = JSONObject().apply {
                put("id", branch.id)
                put("title", branch.title)
                put("createdAt", branch.createdAtMillis)
                put("updatedAt", branch.updatedAtMillis)
                put("isLive", branch.isLiveSession)
                val eArr = JSONArray()
                branch.entries.takeLast(MAX_ENTRIES_PER_BRANCH).forEach { entry ->
                    val eObj = JSONObject().apply {
                        put("id", entry.id)
                        put("kind", entry.kind.name)
                        put("text", entry.text.take(MAX_ENTRY_TEXT_CHARS))
                        put("ts", entry.timestampMillis)
                        if (!entry.routeLabel.isNullOrBlank()) put("route", entry.routeLabel)
                        if (!entry.modelName.isNullOrBlank()) put("model", entry.modelName)
                        if (entry.sourcesCount > 0) put("sources", entry.sourcesCount)
                    }
                    eArr.put(eObj)
                }
                put("entries", eArr)
            }
            arr.put(bObj)
        }
        return arr.toString()
    }

    fun decodeJson(raw: String?): List<ConsoleBranch> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val bObj = arr.optJSONObject(i) ?: continue
                    val id = bObj.optString("id").ifBlank { continue }
                    val title = bObj.optString("title").ifBlank { "Session" }
                    val createdAt = bObj.optLong("createdAt", 0L)
                    val updatedAt = bObj.optLong("updatedAt", createdAt)
                    val isLive = bObj.optBoolean("isLive", false)
                    val eArr = bObj.optJSONArray("entries")
                    val entries = if (eArr != null) {
                        buildList {
                            for (j in 0 until eArr.length()) {
                                val eObj = eArr.optJSONObject(j) ?: continue
                                val eId = eObj.optString("id").ifBlank { UUID.randomUUID().toString() }
                                val kindName = eObj.optString("kind")
                                val kind = ConsoleEntryKind.entries.firstOrNull { it.name == kindName }
                                    ?: ConsoleEntryKind.SYSTEM
                                val text = eObj.optString("text")
                                if (text.isBlank()) continue
                                val ts = eObj.optLong("ts", updatedAt)
                                val route = eObj.optString("route").takeIf { it.isNotBlank() }
                                val model = eObj.optString("model").takeIf { it.isNotBlank() }
                                val sources = eObj.optInt("sources", 0)
                                add(
                                    ConsoleEntry(
                                        id = eId,
                                        kind = kind,
                                        text = text,
                                        timestampMillis = ts,
                                        routeLabel = route,
                                        modelName = model,
                                        sourcesCount = sources,
                                    ),
                                )
                            }
                        }
                    } else {
                        emptyList()
                    }
                    add(
                        ConsoleBranch(
                            id = id,
                            title = title,
                            createdAtMillis = createdAt,
                            updatedAtMillis = updatedAt,
                            entries = entries,
                            isLiveSession = isLive,
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun deriveBranchTitle(firstText: String, fallback: String): String {
        val clean = firstText
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (clean.isEmpty()) return fallback
        return if (clean.length > 36) clean.take(36).trimEnd() + "…" else clean
    }

    fun appendEntry(
        branches: List<ConsoleBranch>,
        activeBranchId: String?,
        entry: ConsoleEntry,
        isLiveSession: Boolean = false,
    ): Pair<List<ConsoleBranch>, String> {
        val cleanText = entry.text.trim()
        if (cleanText.isEmpty()) return branches to (activeBranchId ?: "")
        val normalized = entry.copy(text = cleanText.take(MAX_ENTRY_TEXT_CHARS))

        val targetIndex = activeBranchId?.let { id -> branches.indexOfFirst { it.id == id } } ?: -1
        if (targetIndex >= 0) {
            val current = branches[targetIndex]
            val shouldRetitle = (current.title == "New Session" || current.title == "Live Session") &&
                (normalized.kind == ConsoleEntryKind.VOICE_INPUT ||
                    normalized.kind == ConsoleEntryKind.TEXT_INPUT ||
                    normalized.kind == ConsoleEntryKind.VISION)
            val updatedBranch = current.copy(
                title = if (shouldRetitle) deriveBranchTitle(normalized.text, current.title) else current.title,
                updatedAtMillis = normalized.timestampMillis,
                entries = (current.entries + normalized).takeLast(MAX_ENTRIES_PER_BRANCH),
            )
            val reordered = buildList {
                add(updatedBranch)
                branches.forEachIndexed { idx, b -> if (idx != targetIndex) add(b) }
            }.take(MAX_BRANCHES)
            return reordered to updatedBranch.id
        }

        val defaultTitle = if (isLiveSession) "Live Session" else "New Session"
        val title = if (normalized.kind == ConsoleEntryKind.VOICE_INPUT ||
            normalized.kind == ConsoleEntryKind.TEXT_INPUT ||
            normalized.kind == ConsoleEntryKind.VISION
        ) {
            deriveBranchTitle(normalized.text, defaultTitle)
        } else {
            defaultTitle
        }
        val newBranch = ConsoleBranch(
            title = title,
            createdAtMillis = normalized.timestampMillis,
            updatedAtMillis = normalized.timestampMillis,
            entries = listOf(normalized),
            isLiveSession = isLiveSession,
        )
        return (listOf(newBranch) + branches).take(MAX_BRANCHES) to newBranch.id
    }

    fun deleteBranch(branches: List<ConsoleBranch>, branchId: String): List<ConsoleBranch> {
        return branches.filterNot { it.id == branchId }
    }

    fun deleteEntry(branches: List<ConsoleBranch>, branchId: String, entryId: String): List<ConsoleBranch> {
        return branches.mapNotNull { branch ->
            if (branch.id != branchId) return@mapNotNull branch
            val remaining = branch.entries.filterNot { it.id == entryId }
            if (remaining.isEmpty()) null else branch.copy(entries = remaining)
        }
    }

    fun filterBranches(
        branches: List<ConsoleBranch>,
        query: String,
        kindFilter: ConsoleEntryKind?,
    ): List<ConsoleBranch> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty() && kindFilter == null) return branches
        return branches.mapNotNull { branch ->
            val titleMatches = q.isNotEmpty() && branch.title.lowercase(Locale.US).contains(q)
            val matchingEntries = branch.entries.filter { entry ->
                val kindOk = kindFilter == null || entry.kind == kindFilter
                val textOk = q.isEmpty() || titleMatches || entry.text.lowercase(Locale.US).contains(q) ||
                    entry.routeLabel?.lowercase(Locale.US)?.contains(q) == true
                kindOk && textOk
            }
            if (matchingEntries.isEmpty()) null else branch.copy(entries = matchingEntries)
        }
    }

    fun formatBranchForExport(branch: ConsoleBranch): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("=== ${branch.title} ===")
            branch.entries.forEach { entry ->
                val time = fmt.format(Date(entry.timestampMillis))
                val meta = entry.routeLabel?.let { " [$it]" }.orEmpty()
                appendLine("[$time] ${entry.kind.label}$meta: ${entry.text}")
            }
        }.trim()
    }
}

/**
 * Local file-backed archive storing every voice input, text chat, vision scan, AI reply,
 * and system event in deletable session sub-branches.
 */
class ConsoleArchiveStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "jarvis_console_archive.json")

    @Synchronized
    fun load(): List<ConsoleBranch> {
        return try {
            if (!file.exists()) emptyList() else ConsoleArchiveCodec.decodeJson(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(branches: List<ConsoleBranch>) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(ConsoleArchiveCodec.encodeJson(branches))
            if (!tmp.renameTo(file)) {
                file.writeText(ConsoleArchiveCodec.encodeJson(branches))
                tmp.delete()
            }
        } catch (_: Exception) {
            // Keep running safely if disk write fails.
        }
    }
}
