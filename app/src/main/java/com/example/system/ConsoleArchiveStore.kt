package com.example.system

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ConsoleCategory(val label: String) {
    NOTE("NOTES"),
    VOICE("VOICE"),
    CHAT("CHAT"),
    REPLY("VYOM"),
    VISION("VISION"),
    SYSTEM("SYS"),
    ;

    fun toEntryKind(): ConsoleEntryKind = when (this) {
        NOTE -> ConsoleEntryKind.NOTE
        VOICE -> ConsoleEntryKind.VOICE_INPUT
        CHAT -> ConsoleEntryKind.TEXT_INPUT
        REPLY -> ConsoleEntryKind.JARVIS_REPLY
        VISION -> ConsoleEntryKind.VISION
        SYSTEM -> ConsoleEntryKind.SYSTEM
    }
}

enum class ConsoleEntryKind(val label: String) {
    VOICE_INPUT("VOICE"),
    TEXT_INPUT("TEXT"),
    JARVIS_REPLY("VYOM"),
    VISION("VISION"),
    NOTE("NOTES"),
    SYSTEM("SYS"),
    ;

    fun defaultCategory(): ConsoleCategory = when (this) {
        VOICE_INPUT -> ConsoleCategory.VOICE
        TEXT_INPUT -> ConsoleCategory.CHAT
        JARVIS_REPLY -> ConsoleCategory.REPLY
        VISION -> ConsoleCategory.VISION
        NOTE -> ConsoleCategory.NOTE
        SYSTEM -> ConsoleCategory.SYSTEM
    }
}

/**
 * Pure metrics, preview, formatting, and chunk-splitting helpers for unlimited text blobs.
 */
object ConsoleTextMetrics {
    const val PREVIEW_MAX_CHARS = 240
    const val DEFAULT_READER_CHUNK_CHARS = 4_000
    const val SAFE_CLIPBOARD_DIRECT_BYTES = 200_000L
    const val SAFE_COPY_CHUNK_CHARS = 18_000
    const val FIRESTORE_SAFE_BYTES = 400_000L

    fun countWords(text: String): Int {
        var count = 0
        var inWord = false
        for (ch in text) {
            if (ch.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
            }
        }
        return count
    }

    fun buildPreview(text: String, maxChars: Int = PREVIEW_MAX_CHARS): String {
        val compact = text.trim('\r', '\n')
        if (compact.length <= maxChars) return compact
        return compact.take(maxChars).trimEnd() + "…"
    }

    fun utf8ByteLength(text: String): Long = text.toByteArray(Charsets.UTF_8).size.toLong()

    fun formatByteSize(bytes: Long): String = when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.US, "%.1f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }

    fun formatCount(n: Int): String = String.format(Locale.US, "%,d", n)

    /**
     * Splits text into reader-friendly chunks (~[chunkSizeChars]) preferring paragraph or line
     * breaks so a LazyColumn can render multi-hundred-KB documents smoothly at 60 FPS.
     */
    fun splitIntoChunks(text: String, chunkSizeChars: Int = DEFAULT_READER_CHUNK_CHARS): List<String> {
        if (text.isEmpty()) return emptyList()
        val limit = chunkSizeChars.coerceAtLeast(256)
        if (text.length <= limit) return listOf(text)
        val result = ArrayList<String>((text.length / limit) + 2)
        var cursor = 0
        while (cursor < text.length) {
            val maxEnd = (cursor + limit).coerceAtMost(text.length)
            if (maxEnd == text.length) {
                result.add(text.substring(cursor, maxEnd))
                break
            }
            val minSplit = cursor + (limit / 2)
            val paraBreak = text.lastIndexOf("\n\n", maxEnd).takeIf { it >= minSplit }
            val lineBreak = paraBreak ?: text.lastIndexOf('\n', maxEnd).takeIf { it >= minSplit }
            val spaceBreak = lineBreak ?: text.lastIndexOf(' ', maxEnd).takeIf { it >= minSplit }
            val splitAt = when {
                paraBreak != null -> paraBreak + 2
                lineBreak != null -> lineBreak + 1
                spaceBreak != null -> spaceBreak + 1
                else -> maxEnd
            }
            result.add(text.substring(cursor, splitAt))
            cursor = splitAt
        }
        return result
    }

    data class TextMatchPosition(
        val chunkIndex: Int,
        val startInChunk: Int,
        val endInChunk: Int,
    )

    fun findMatchesInChunks(chunks: List<String>, query: String): List<TextMatchPosition> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val matches = mutableListOf<TextMatchPosition>()
        chunks.forEachIndexed { chunkIdx, chunk ->
            var from = 0
            while (from <= chunk.length - needle.length) {
                val found = chunk.indexOf(needle, startIndex = from, ignoreCase = true)
                if (found < 0) break
                matches.add(TextMatchPosition(chunkIdx, found, found + needle.length))
                from = found + needle.length.coerceAtLeast(1)
            }
        }
        return matches
    }
}

data class ConsoleEntry(
    val id: String = UUID.randomUUID().toString(),
    val kind: ConsoleEntryKind,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val routeLabel: String? = null,
    val modelName: String? = null,
    val sourcesCount: Int = 0,
    val category: ConsoleCategory = kind.defaultCategory(),
    val charCount: Int = text.length,
    val wordCount: Int = ConsoleTextMetrics.countWords(text),
    val byteSize: Long = ConsoleTextMetrics.utf8ByteLength(text),
    val previewSnippet: String = ConsoleTextMetrics.buildPreview(text),
    val blobFileName: String? = null,
    val localOnlyLargeBlob: Boolean = byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
) {
    val displayPreview: String
        get() = previewSnippet.ifBlank { ConsoleTextMetrics.buildPreview(text) }

    val hasExternalBlob: Boolean
        get() = !blobFileName.isNullOrBlank()
}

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
    private const val MAX_BRANCHES = 120
    private const val MAX_ENTRIES_PER_BRANCH = 300
    private const val INLINE_JSON_MAX_TEXT_CHARS = 8_000

    /**
     * Full JSON encoding (preserves inline text for small entries / tests).
     */
    fun encodeJson(branches: List<ConsoleBranch>): String =
        encodeInternal(branches = branches, indexOnlyBlobs = false)

    /**
     * Lightweight metadata index encoding: entries with [ConsoleEntry.blobFileName] store ONLY
     * their 240-char preview snippet and metrics in the index JSON, never massive bodies.
     */
    fun encodeIndexJson(branches: List<ConsoleBranch>): String =
        encodeInternal(branches = branches, indexOnlyBlobs = true)

    private fun encodeInternal(branches: List<ConsoleBranch>, indexOnlyBlobs: Boolean): String {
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
                    val storedText = if (indexOnlyBlobs && entry.hasExternalBlob) {
                        entry.displayPreview
                    } else if (indexOnlyBlobs) {
                        entry.text.take(INLINE_JSON_MAX_TEXT_CHARS)
                    } else {
                        entry.text
                    }
                    val eObj = JSONObject().apply {
                        put("id", entry.id)
                        put("kind", entry.kind.name)
                        put("text", storedText)
                        put("ts", entry.timestampMillis)
                        if (!entry.routeLabel.isNullOrBlank()) put("route", entry.routeLabel)
                        if (!entry.modelName.isNullOrBlank()) put("model", entry.modelName)
                        if (entry.sourcesCount > 0) put("sources", entry.sourcesCount)
                        put("category", entry.category.name)
                        put("charCount", entry.charCount)
                        put("wordCount", entry.wordCount)
                        put("byteSize", entry.byteSize)
                        put("preview", entry.displayPreview)
                        if (!entry.blobFileName.isNullOrBlank()) put("blobFileName", entry.blobFileName)
                        if (entry.localOnlyLargeBlob) put("localOnlyLargeBlob", true)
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
                                val blobFileName = eObj.optString("blobFileName").takeIf { it.isNotBlank() }
                                val preview = eObj.optString("preview").takeIf { it.isNotBlank() }
                                    ?: ConsoleTextMetrics.buildPreview(text)
                                if (text.isBlank() && blobFileName == null && preview.isBlank()) continue
                                val ts = eObj.optLong("ts", updatedAt)
                                val route = eObj.optString("route").takeIf { it.isNotBlank() }
                                val model = eObj.optString("model").takeIf { it.isNotBlank() }
                                val sources = eObj.optInt("sources", 0)
                                val catName = eObj.optString("category")
                                val category = ConsoleCategory.entries.firstOrNull { it.name == catName }
                                    ?: kind.defaultCategory()
                                val charCount = if (eObj.has("charCount")) eObj.optInt("charCount", text.length) else text.length
                                val wordCount = if (eObj.has("wordCount")) {
                                    eObj.optInt("wordCount", ConsoleTextMetrics.countWords(text))
                                } else {
                                    ConsoleTextMetrics.countWords(text)
                                }
                                val byteSize = if (eObj.has("byteSize")) {
                                    eObj.optLong("byteSize", ConsoleTextMetrics.utf8ByteLength(text))
                                } else {
                                    ConsoleTextMetrics.utf8ByteLength(text)
                                }
                                val localOnly = if (eObj.has("localOnlyLargeBlob")) {
                                    eObj.optBoolean("localOnlyLargeBlob", false)
                                } else {
                                    byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES
                                }
                                add(
                                    ConsoleEntry(
                                        id = eId,
                                        kind = kind,
                                        text = text,
                                        timestampMillis = ts,
                                        routeLabel = route,
                                        modelName = model,
                                        sourcesCount = sources,
                                        category = category,
                                        charCount = charCount,
                                        wordCount = wordCount,
                                        byteSize = byteSize,
                                        previewSnippet = preview,
                                        blobFileName = blobFileName,
                                        localOnlyLargeBlob = localOnly,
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
        branchTitleOverride: String? = null,
    ): Pair<List<ConsoleBranch>, String> {
        val cleanText = entry.text.trim()
        if (cleanText.isEmpty() && !entry.hasExternalBlob) return branches to (activeBranchId ?: "")
        val normalized = if (entry.hasExternalBlob) {
            entry.copy(previewSnippet = entry.displayPreview)
        } else {
            val byteSize = ConsoleTextMetrics.utf8ByteLength(cleanText)
            entry.copy(
                text = cleanText,
                charCount = cleanText.length,
                wordCount = ConsoleTextMetrics.countWords(cleanText),
                byteSize = byteSize,
                previewSnippet = ConsoleTextMetrics.buildPreview(cleanText),
                localOnlyLargeBlob = byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
            )
        }

        val targetIndex = activeBranchId?.let { id -> branches.indexOfFirst { it.id == id } } ?: -1
        if (targetIndex >= 0) {
            val current = branches[targetIndex]
            val shouldRetitle = (current.title == "New Session" || current.title == "Live Session") &&
                (normalized.kind == ConsoleEntryKind.VOICE_INPUT ||
                    normalized.kind == ConsoleEntryKind.TEXT_INPUT ||
                    normalized.kind == ConsoleEntryKind.VISION ||
                    normalized.kind == ConsoleEntryKind.NOTE)
            val newTitle = when {
                !branchTitleOverride.isNullOrBlank() && (current.title == "New Session" || current.title == "Live Session") ->
                    branchTitleOverride.trim().take(80)
                shouldRetitle -> deriveBranchTitle(normalized.displayPreview, current.title)
                else -> current.title
            }
            val updatedBranch = current.copy(
                title = newTitle,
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
        val title = when {
            !branchTitleOverride.isNullOrBlank() -> branchTitleOverride.trim().take(80)
            normalized.kind == ConsoleEntryKind.VOICE_INPUT ||
                normalized.kind == ConsoleEntryKind.TEXT_INPUT ||
                normalized.kind == ConsoleEntryKind.VISION ||
                normalized.kind == ConsoleEntryKind.NOTE ->
                deriveBranchTitle(normalized.displayPreview, defaultTitle)
            else -> defaultTitle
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
                val textOk = q.isEmpty() || titleMatches ||
                    entry.text.lowercase(Locale.US).contains(q) ||
                    entry.displayPreview.lowercase(Locale.US).contains(q) ||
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
 * File-backed Unlimited Text Vault for VYOM's Console Archive.
 *
 * - Lightweight metadata + 240-char preview snippets live in `jarvis_console_archive.json`.
 * - Every entry's full UTF-8 body is streamed into its own file under
 *   `context.filesDir/console_blobs/<entryId>.txt` so documents of ANY length (100k+ chars,
 *   entire code files, massive AI outputs) never truncate or trigger 1MB IPC crashes.
 */
class ConsoleArchiveStore(
    context: Context,
    accountScope: String = com.example.firebase.AccountStorageScope.OFFLINE_SCOPE,
) {
    private val appContext = context.applicationContext
    private val indexFile = File(
        appContext.filesDir,
        com.example.firebase.AccountStorageScope.scopedFileName("jarvis_console_archive.json", accountScope),
    )
    private val blobsDir = File(
        appContext.filesDir,
        com.example.firebase.AccountStorageScope.scopedDirName(BLOBS_DIR_NAME, accountScope),
    ).apply { mkdirs() }
    private val exportsDir = File(
        appContext.filesDir,
        com.example.firebase.AccountStorageScope.scopedDirName(EXPORTS_DIR_NAME, accountScope),
    ).apply { mkdirs() }

    private fun safeEntryFileName(entryId: String): String {
        val safe = entryId.replace(INVALID_FILE_CHARS, "_").take(96).ifBlank { UUID.randomUUID().toString() }
        return "$safe.txt"
    }

    fun getBlobFile(entryId: String): File = File(blobsDir, safeEntryFileName(entryId))

    private fun getBlobFileByName(blobFileName: String): File = File(blobsDir, File(blobFileName).name)

    @Synchronized
    fun load(): List<ConsoleBranch> {
        return try {
            if (!indexFile.exists()) return emptyList()
            val rawBranches = ConsoleArchiveCodec.decodeJson(indexFile.readText())
            var migrated = false
            val hydrated = rawBranches.map { branch ->
                val entries = branch.entries.map { entry ->
                    if (!entry.hasExternalBlob && entry.text.isNotBlank()) {
                        val fileName = safeEntryFileName(entry.id)
                        val blobFile = getBlobFileByName(fileName)
                        if (!blobFile.exists()) {
                            writeUtf8Atomic(blobFile, entry.text)
                        }
                        migrated = true
                        val bytes = blobFile.length()
                        entry.copy(
                            text = entry.displayPreview,
                            blobFileName = fileName,
                            byteSize = bytes,
                            localOnlyLargeBlob = bytes > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
                        )
                    } else if (entry.hasExternalBlob) {
                        val blobName = entry.blobFileName
                        if (blobName.isNullOrBlank()) {
                            entry
                        } else {
                            val blobFile = getBlobFileByName(blobName)
                            val bytes = if (blobFile.exists()) blobFile.length() else entry.byteSize
                            entry.copy(
                                text = entry.displayPreview,
                                byteSize = bytes,
                                localOnlyLargeBlob = bytes > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
                            )
                        }
                    } else {
                        entry
                    }
                }
                branch.copy(entries = entries)
            }
            if (migrated) {
                saveIndexLocked(hydrated)
            }
            hydrated
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Synchronously writes the index and ensures any inline entry bodies are persisted to
     * `console_blobs/<entryId>.txt` so the index stays tiny and free of large inline strings.
     */
    @Synchronized
    fun save(branches: List<ConsoleBranch>) {
        try {
            val normalizedBranches = branches.map { branch ->
                val entries = branch.entries.map { entry ->
                    if (!entry.hasExternalBlob && entry.text.isNotBlank()) {
                        val fileName = safeEntryFileName(entry.id)
                        val blobFile = getBlobFileByName(fileName)
                        writeUtf8Atomic(blobFile, entry.text)
                        val bytes = blobFile.length()
                        entry.copy(
                            text = entry.displayPreview,
                            blobFileName = fileName,
                            byteSize = bytes,
                            localOnlyLargeBlob = bytes > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
                        )
                    } else {
                        entry
                    }
                }
                branch.copy(entries = entries)
            }
            saveIndexLocked(normalizedBranches)
        } catch (_: Exception) {
            // Keep running safely if disk write fails.
        }
    }

    @Synchronized
    private fun saveIndexLocked(branches: List<ConsoleBranch>) {
        val json = ConsoleArchiveCodec.encodeIndexJson(branches)
        writeUtf8Atomic(indexFile, json)
    }

    private fun writeUtf8Atomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        BufferedWriter(OutputStreamWriter(FileOutputStream(tmp), Charsets.UTF_8)).use { writer ->
            writer.write(content)
        }
        if (!tmp.renameTo(target)) {
            BufferedWriter(OutputStreamWriter(FileOutputStream(target), Charsets.UTF_8)).use { writer ->
                writer.write(content)
            }
            tmp.delete()
        }
    }

    /**
     * Saves text of ANY length directly to `console_blobs/<entryId>.txt` on [Dispatchers.IO]
     * and updates the lightweight index. Returns the created `entryId`.
     */
    suspend fun saveUnlimitedText(
        branchId: String? = null,
        title: String,
        category: ConsoleCategory,
        content: String,
        sourceLabel: String = "Manual Paste",
    ): String = withContext(Dispatchers.IO) {
        val entryId = UUID.randomUUID().toString()
        val fileName = safeEntryFileName(entryId)
        val blobFile = getBlobFileByName(fileName)
        writeUtf8Atomic(blobFile, content)
        val byteSize = blobFile.length()
        val charCount = content.length
        val wordCount = ConsoleTextMetrics.countWords(content)
        val preview = ConsoleTextMetrics.buildPreview(content)
        val now = System.currentTimeMillis()
        val entry = ConsoleEntry(
            id = entryId,
            kind = category.toEntryKind(),
            text = preview,
            timestampMillis = now,
            routeLabel = sourceLabel,
            category = category,
            charCount = charCount,
            wordCount = wordCount,
            byteSize = byteSize,
            previewSnippet = preview,
            blobFileName = fileName,
            localOnlyLargeBlob = byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
        )
        synchronized(this@ConsoleArchiveStore) {
            val current = loadIndexOnlyLocked()
            val (updated, _) = ConsoleArchiveCodec.appendEntry(
                branches = current,
                activeBranchId = branchId,
                entry = entry,
                branchTitleOverride = title.trim().ifBlank { null },
            )
            saveIndexLocked(updated)
        }
        entryId
    }

    /**
     * Streams UTF-8 content directly from any [InputStream] (e.g. SAF OpenDocument or shared file URI)
     * into `console_blobs/<entryId>.txt` on [Dispatchers.IO] without loading huge files twice.
     */
    suspend fun saveUnlimitedStream(
        branchId: String? = null,
        title: String,
        category: ConsoleCategory,
        inputStream: InputStream,
        sourceLabel: String = "File Import",
    ): String = withContext(Dispatchers.IO) {
        val entryId = UUID.randomUUID().toString()
        val fileName = safeEntryFileName(entryId)
        val blobFile = getBlobFileByName(fileName)
        blobFile.parentFile?.mkdirs()

        val previewBuilder = StringBuilder(ConsoleTextMetrics.PREVIEW_MAX_CHARS + 16)
        var charCount = 0
        var wordCount = 0
        var inWord = false
        val buffer = CharArray(8_192)

        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            BufferedWriter(OutputStreamWriter(FileOutputStream(blobFile), Charsets.UTF_8)).use { writer ->
                while (true) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    writer.write(buffer, 0, read)
                    charCount += read
                    for (i in 0 until read) {
                        val ch = buffer[i]
                        if (ch.isWhitespace()) {
                            inWord = false
                        } else if (!inWord) {
                            inWord = true
                            wordCount++
                        }
                        if (previewBuilder.length < ConsoleTextMetrics.PREVIEW_MAX_CHARS + 1) {
                            previewBuilder.append(ch)
                        }
                    }
                }
            }
        }

        val byteSize = blobFile.length()
        val rawPreview = previewBuilder.toString().trim()
        val preview = if (charCount > ConsoleTextMetrics.PREVIEW_MAX_CHARS && rawPreview.length >= ConsoleTextMetrics.PREVIEW_MAX_CHARS) {
            rawPreview.take(ConsoleTextMetrics.PREVIEW_MAX_CHARS).trimEnd() + "…"
        } else {
            rawPreview
        }
        val now = System.currentTimeMillis()
        val entry = ConsoleEntry(
            id = entryId,
            kind = category.toEntryKind(),
            text = preview,
            timestampMillis = now,
            routeLabel = sourceLabel,
            category = category,
            charCount = charCount,
            wordCount = wordCount,
            byteSize = byteSize,
            previewSnippet = preview,
            blobFileName = fileName,
            localOnlyLargeBlob = byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
        )
        synchronized(this@ConsoleArchiveStore) {
            val current = loadIndexOnlyLocked()
            val (updated, _) = ConsoleArchiveCodec.appendEntry(
                branches = current,
                activeBranchId = branchId,
                entry = entry,
                branchTitleOverride = title.trim().ifBlank { null },
            )
            saveIndexLocked(updated)
        }
        entryId
    }

    /**
     * Streams/appends [extraText] directly onto the end of `<entryId>.txt` so multi-part pastes
     * stitch cleanly into one unlimited document without rewriting the whole file.
     */
    suspend fun appendUnlimitedText(
        entryId: String,
        extraText: String,
        separator: String = "\n\n",
    ): ConsoleEntry? = withContext(Dispatchers.IO) {
        if (extraText.isEmpty()) return@withContext null
        val blobFile = getBlobFile(entryId)
        val hasExisting = blobFile.exists() && blobFile.length() > 0L
        val appended = if (hasExisting) separator + extraText else extraText
        BufferedWriter(OutputStreamWriter(FileOutputStream(blobFile, hasExisting), Charsets.UTF_8)).use { writer ->
            writer.write(appended)
        }
        val metrics = computeFileMetrics(blobFile)
        var updatedEntry: ConsoleEntry? = null
        synchronized(this@ConsoleArchiveStore) {
            val current = loadIndexOnlyLocked()
            val now = System.currentTimeMillis()
            val updatedBranches = current.map { branch ->
                var changed = false
                val newEntries = branch.entries.map { entry ->
                    if (entry.id == entryId) {
                        changed = true
                        val e = entry.copy(
                            text = metrics.preview,
                            timestampMillis = now,
                            charCount = metrics.charCount,
                            wordCount = metrics.wordCount,
                            byteSize = metrics.byteSize,
                            previewSnippet = metrics.preview,
                            blobFileName = blobFile.name,
                            localOnlyLargeBlob = metrics.byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
                        )
                        updatedEntry = e
                        e
                    } else {
                        entry
                    }
                }
                if (changed) branch.copy(updatedAtMillis = now, entries = newEntries) else branch
            }
            saveIndexLocked(updatedBranches)
        }
        updatedEntry
    }

    /**
     * Replaces the full body of an existing entry (used by the Unlimited Scratchpad Editor).
     */
    suspend fun replaceEntryText(entryId: String, newContent: String): ConsoleEntry? = withContext(Dispatchers.IO) {
        val blobFile = getBlobFile(entryId)
        writeUtf8Atomic(blobFile, newContent)
        val byteSize = blobFile.length()
        val charCount = newContent.length
        val wordCount = ConsoleTextMetrics.countWords(newContent)
        val preview = ConsoleTextMetrics.buildPreview(newContent)
        var updatedEntry: ConsoleEntry? = null
        synchronized(this@ConsoleArchiveStore) {
            val current = loadIndexOnlyLocked()
            val now = System.currentTimeMillis()
            val updatedBranches = current.map { branch ->
                var changed = false
                val newEntries = branch.entries.map { entry ->
                    if (entry.id == entryId) {
                        changed = true
                        val e = entry.copy(
                            text = preview,
                            timestampMillis = now,
                            charCount = charCount,
                            wordCount = wordCount,
                            byteSize = byteSize,
                            previewSnippet = preview,
                            blobFileName = blobFile.name,
                            localOnlyLargeBlob = byteSize > ConsoleTextMetrics.FIRESTORE_SAFE_BYTES,
                        )
                        updatedEntry = e
                        e
                    } else {
                        entry
                    }
                }
                if (changed) branch.copy(updatedAtMillis = now, entries = newEntries) else branch
            }
            saveIndexLocked(updatedBranches)
        }
        updatedEntry
    }

    /**
     * Reads an entry's `.txt` blob in reader-friendly chunks of ~[chunkSizeChars] characters
     * on [Dispatchers.IO], preferring paragraph/newline breaks.
     */
    suspend fun readEntryChunks(
        entryId: String,
        chunkSizeChars: Int = ConsoleTextMetrics.DEFAULT_READER_CHUNK_CHARS,
    ): List<String> = withContext(Dispatchers.IO) {
        val blobFile = getBlobFile(entryId)
        if (!blobFile.exists()) {
            // Fallback to preview/inline text if a legacy entry has no blob file yet.
            val fallback = synchronized(this@ConsoleArchiveStore) {
                loadIndexOnlyLocked()
                    .asSequence()
                    .flatMap { it.entries.asSequence() }
                    .firstOrNull { it.id == entryId }
                    ?.text
                    .orEmpty()
            }
            return@withContext ConsoleTextMetrics.splitIntoChunks(fallback, chunkSizeChars)
        }

        val limit = chunkSizeChars.coerceAtLeast(256)
        val chunks = mutableListOf<String>()
        val pending = StringBuilder()
        val readBuf = CharArray(4_096)

        BufferedReader(InputStreamReader(FileInputStream(blobFile), Charsets.UTF_8)).use { reader ->
            while (true) {
                val n = reader.read(readBuf)
                if (n <= 0) break
                pending.append(readBuf, 0, n)
                while (pending.length >= limit) {
                    val window = pending.substring(0, limit)
                    val minSplit = limit / 2
                    val para = window.lastIndexOf("\n\n").takeIf { it >= minSplit }
                    val line = para ?: window.lastIndexOf('\n').takeIf { it >= minSplit }
                    val space = line ?: window.lastIndexOf(' ').takeIf { it >= minSplit }
                    val splitAt = when {
                        para != null -> para + 2
                        line != null -> line + 1
                        space != null -> space + 1
                        else -> limit
                    }
                    chunks.add(pending.substring(0, splitAt))
                    pending.delete(0, splitAt)
                }
            }
        }
        if (pending.isNotEmpty()) {
            chunks.add(pending.toString())
        }
        chunks
    }

    suspend fun readFullText(entryId: String): String = withContext(Dispatchers.IO) {
        val blobFile = getBlobFile(entryId)
        if (blobFile.exists()) {
            blobFile.readText(Charsets.UTF_8)
        } else {
            synchronized(this@ConsoleArchiveStore) {
                loadIndexOnlyLocked()
                    .asSequence()
                    .flatMap { it.entries.asSequence() }
                    .firstOrNull { it.id == entryId }
                    ?.text
                    .orEmpty()
            }
        }
    }

    /**
     * Streams across `.txt` blob files on [Dispatchers.IO] to perform full-text search
     * without loading every massive entry into memory at once.
     */
    suspend fun searchBranchesStreaming(
        branches: List<ConsoleBranch>,
        query: String,
        kindFilter: ConsoleEntryKind?,
    ): List<ConsoleBranch> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty() && kindFilter == null) return@withContext branches
        val lowerQ = q.lowercase(Locale.US)
        branches.mapNotNull { branch ->
            val titleMatches = lowerQ.isNotEmpty() && branch.title.lowercase(Locale.US).contains(lowerQ)
            val matching = branch.entries.filter { entry ->
                val kindOk = kindFilter == null || entry.kind == kindFilter
                if (!kindOk) return@filter false
                if (lowerQ.isEmpty() || titleMatches) return@filter true
                if (entry.displayPreview.lowercase(Locale.US).contains(lowerQ) ||
                    entry.routeLabel?.lowercase(Locale.US)?.contains(lowerQ) == true
                ) {
                    return@filter true
                }
                val file = entry.blobFileName?.let { getBlobFileByName(it) } ?: getBlobFile(entry.id)
                if (file.exists()) {
                    fileContainsCaseInsensitive(file, lowerQ)
                } else {
                    entry.text.lowercase(Locale.US).contains(lowerQ)
                }
            }
            if (matching.isEmpty()) null else branch.copy(entries = matching)
        }
    }

    private fun fileContainsCaseInsensitive(file: File, lowerQuery: String): Boolean {
        return try {
            val overlap = (lowerQuery.length - 1).coerceAtLeast(0)
            var tail = ""
            val buf = CharArray(8_192)
            BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8)).use { reader ->
                while (true) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    val chunk = tail + String(buf, 0, read).lowercase(Locale.US)
                    if (chunk.contains(lowerQuery)) return true
                    tail = if (overlap > 0 && chunk.length > overlap) chunk.takeLast(overlap) else chunk
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Writes an entry blob to a temporary export file under `filesDir/console_exports/` for
     * crash-free `FileProvider` sharing.
     */
    suspend fun writeEntryExportFile(
        title: String,
        entryId: String,
        extension: String = "txt",
    ): File = withContext(Dispatchers.IO) {
        exportsDir.mkdirs()
        val cleanExt = if (extension.equals("md", ignoreCase = true)) "md" else "txt"
        val slug = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "zio_console_export" }
        val outFile = File(exportsDir, "${slug}_${System.currentTimeMillis()}.$cleanExt")
        val blobFile = getBlobFile(entryId)
        FileOutputStream(outFile).use { out ->
            if (cleanExt == "md") {
                out.write("# $title\n\n".toByteArray(Charsets.UTF_8))
            }
            if (blobFile.exists()) {
                FileInputStream(blobFile).use { input -> input.copyTo(out) }
            } else {
                out.write(readFullText(entryId).toByteArray(Charsets.UTF_8))
            }
        }
        outFile
    }

    suspend fun writeBranchExportFile(
        branch: ConsoleBranch,
        extension: String = "txt",
    ): File = withContext(Dispatchers.IO) {
        exportsDir.mkdirs()
        val cleanExt = if (extension.equals("md", ignoreCase = true)) "md" else "txt"
        val slug = branch.title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "zio_branch" }
        val outFile = File(exportsDir, "${slug}_${System.currentTimeMillis()}.$cleanExt")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        BufferedWriter(OutputStreamWriter(FileOutputStream(outFile), Charsets.UTF_8)).use { writer ->
            writer.write(if (cleanExt == "md") "# ${branch.title}\n\n" else "=== ${branch.title} ===\n\n")
            branch.entries.forEach { entry ->
                val time = fmt.format(Date(entry.timestampMillis))
                val meta = entry.routeLabel?.let { " [$it]" }.orEmpty()
                writer.write("[$time] ${entry.kind.label}$meta:\n")
                val blobFile = entry.blobFileName?.let { getBlobFileByName(it) } ?: getBlobFile(entry.id)
                if (blobFile.exists()) {
                    BufferedReader(InputStreamReader(FileInputStream(blobFile), Charsets.UTF_8)).use { reader ->
                        val buf = CharArray(8_192)
                        while (true) {
                            val n = reader.read(buf)
                            if (n <= 0) break
                            writer.write(buf, 0, n)
                        }
                    }
                } else {
                    writer.write(entry.text)
                }
                writer.write("\n\n")
            }
        }
        outFile
    }

    suspend fun copyEntryToOutputStream(entryId: String, outputStream: OutputStream) =
        withContext(Dispatchers.IO) {
            val blobFile = getBlobFile(entryId)
            outputStream.use { out ->
                if (blobFile.exists()) {
                    FileInputStream(blobFile).use { input -> input.copyTo(out) }
                } else {
                    out.write(readFullText(entryId).toByteArray(Charsets.UTF_8))
                }
            }
        }

    fun deleteEntryBlob(entryId: String) {
        try {
            val file = getBlobFile(entryId)
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Safe ignore.
        }
    }

    fun deleteBranchBlobs(branch: ConsoleBranch?) {
        branch?.entries?.forEach { entry ->
            entry.blobFileName?.let { name ->
                try {
                    val f = getBlobFileByName(name)
                    if (f.exists()) f.delete()
                } catch (_: Exception) {
                }
            }
            deleteEntryBlob(entry.id)
        }
    }

    fun clearAllBlobs() {
        try {
            blobsDir.listFiles()?.forEach { it.delete() }
            exportsDir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
            // Safe ignore.
        }
    }

    fun findBranchForEntry(entryId: String): ConsoleBranch? = synchronized(this) {
        loadIndexOnlyLocked().firstOrNull { branch -> branch.entries.any { it.id == entryId } }
    }

    @Synchronized
    private fun loadIndexOnlyLocked(): List<ConsoleBranch> {
        return try {
            if (!indexFile.exists()) emptyList() else ConsoleArchiveCodec.decodeJson(indexFile.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    private data class FileMetrics(
        val charCount: Int,
        val wordCount: Int,
        val byteSize: Long,
        val preview: String,
    )

    private fun computeFileMetrics(file: File): FileMetrics {
        if (!file.exists()) return FileMetrics(0, 0, 0L, "")
        var chars = 0
        var words = 0
        var inWord = false
        val previewBuilder = StringBuilder(ConsoleTextMetrics.PREVIEW_MAX_CHARS + 16)
        val buf = CharArray(8_192)
        BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8)).use { reader ->
            while (true) {
                val n = reader.read(buf)
                if (n <= 0) break
                chars += n
                for (i in 0 until n) {
                    val ch = buf[i]
                    if (ch.isWhitespace()) {
                        inWord = false
                    } else if (!inWord) {
                        inWord = true
                        words++
                    }
                    if (previewBuilder.length < ConsoleTextMetrics.PREVIEW_MAX_CHARS + 1) {
                        previewBuilder.append(ch)
                    }
                }
            }
        }
        val raw = previewBuilder.toString().trim()
        val preview = if (chars > ConsoleTextMetrics.PREVIEW_MAX_CHARS && raw.length >= ConsoleTextMetrics.PREVIEW_MAX_CHARS) {
            raw.take(ConsoleTextMetrics.PREVIEW_MAX_CHARS).trimEnd() + "…"
        } else {
            raw
        }
        return FileMetrics(
            charCount = chars,
            wordCount = words,
            byteSize = file.length(),
            preview = preview,
        )
    }

    companion object {
        const val BLOBS_DIR_NAME = "console_blobs"
        const val EXPORTS_DIR_NAME = "console_exports"
        private val INVALID_FILE_CHARS = Regex("[^a-zA-Z0-9_\\-]+")
    }
}
