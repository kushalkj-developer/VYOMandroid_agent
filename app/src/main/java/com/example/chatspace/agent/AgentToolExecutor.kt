package com.example.chatspace.agent

import com.example.chatspace.model.AgentStepKind
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.PendingFileDiff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class ToolExecutionResult(
    val toolName: String,
    val stepKind: AgentStepKind,
    val title: String,
    val outputForModel: String,
    val detailPreview: String,
    val durationMs: Long,
    val isError: Boolean = false,
    val proposedDiff: PendingFileDiff? = null,
)

/**
 * Executes sandboxed Phase 2 workspace tools (`list_files`, `read_file`, `write_file` diff proposal,
 * `delete_file` gated behind confirmation, `search_code`, and `fetch_url`).
 * All file contents and web responses are wrapped with [AgentSafetyPolicy.frameUntrustedData].
 */
class AgentToolExecutor(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    suspend fun execute(
        workspaceRoot: File,
        toolName: String,
        args: JSONObject,
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val norm = toolName.trim().lowercase()
        try {
            when (norm) {
                "list_files" -> runListFiles(workspaceRoot, args.optString("path", "."), start)
                "read_file" -> runReadFile(workspaceRoot, args.optString("path", ""), start)
                "search_code" -> runSearchCode(
                    workspaceRoot = workspaceRoot,
                    query = args.optString("query", ""),
                    subPath = args.optString("path", "."),
                    startMs = start,
                )
                "write_file" -> proposeWriteFile(
                    workspaceRoot = workspaceRoot,
                    relativePath = args.optString("path", ""),
                    newContent = args.optString("content", ""),
                    startMs = start,
                )
                "delete_file" -> runDeleteFile(workspaceRoot, args.optString("path", ""), start)
                "fetch_url" -> runFetchUrl(args.optString("url", ""), start)
                else -> ToolExecutionResult(
                    toolName = toolName,
                    stepKind = AgentStepKind.DONE,
                    title = "Unsupported tool: $toolName",
                    outputForModel = "Tool '$toolName' is not available in this phase.",
                    detailPreview = "Available: list_files, read_file, search_code, write_file, delete_file, fetch_url.",
                    durationMs = System.currentTimeMillis() - start,
                    isError = true,
                )
            }
        } catch (e: Exception) {
            ToolExecutionResult(
                toolName = toolName,
                stepKind = stepKindFor(norm),
                title = "$toolName failed",
                outputForModel = "Error running $toolName: ${e.message ?: "Unknown error"}",
                detailPreview = e.message ?: "Unknown error",
                durationMs = System.currentTimeMillis() - start,
                isError = true,
            )
        }
    }

    fun applyAcceptedDiff(workspaceRoot: File, diff: PendingFileDiff): Result<File> = runCatching {
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, diff.relativePath).getOrThrow()
        file.parentFile?.mkdirs()
        file.writeText(diff.newContent, StandardCharsets.UTF_8)
        file
    }

    fun undoAcceptedDiff(workspaceRoot: File, diff: PendingFileDiff): Result<Unit> = runCatching {
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, diff.relativePath).getOrThrow()
        if (diff.oldContent.isEmpty() && file.exists()) {
            file.delete()
        } else {
            file.parentFile?.mkdirs()
            file.writeText(diff.oldContent, StandardCharsets.UTF_8)
        }
    }

    private fun runListFiles(workspaceRoot: File, relPath: String, startMs: Long): ToolExecutionResult {
        val dir = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relPath).getOrThrow()
        if (!dir.exists()) {
            return ToolExecutionResult(
                toolName = "list_files",
                stepKind = AgentStepKind.SEARCHING,
                title = "List $relPath",
                outputForModel = "Directory not found: $relPath",
                detailPreview = "Directory does not exist yet.",
                durationMs = System.currentTimeMillis() - startMs,
                isError = true,
            )
        }
        val entries = dir.listFiles().orEmpty()
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .take(150)
        val formatted = if (entries.isEmpty()) {
            "(empty directory)"
        } else {
            entries.joinToString("\n") { f ->
                val tag = if (f.isDirectory) "[dir]" else "[file ${f.length()}B]"
                "$tag ${f.name}"
            }
        }
        return ToolExecutionResult(
            toolName = "list_files",
            stepKind = AgentStepKind.SEARCHING,
            title = "Listed ${entries.size} item(s)",
            outputForModel = AgentSafetyPolicy.frameUntrustedData("list_files:$relPath", formatted),
            detailPreview = formatted.take(400),
            durationMs = System.currentTimeMillis() - startMs,
        )
    }

    private fun runReadFile(workspaceRoot: File, relPath: String, startMs: Long): ToolExecutionResult {
        require(relPath.isNotBlank()) { "path is required for read_file." }
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relPath).getOrThrow()
        if (!file.exists() || !file.isFile) {
            return ToolExecutionResult(
                toolName = "read_file",
                stepKind = AgentStepKind.READING_FILE,
                title = "Missing $relPath",
                outputForModel = "File not found: $relPath",
                detailPreview = "File does not exist in workspace.",
                durationMs = System.currentTimeMillis() - startMs,
                isError = true,
            )
        }
        val content = file.readText(StandardCharsets.UTF_8)
        return ToolExecutionResult(
            toolName = "read_file",
            stepKind = AgentStepKind.READING_FILE,
            title = "Read $relPath (${content.length} chars)",
            outputForModel = AgentSafetyPolicy.frameUntrustedData("file:$relPath", content),
            detailPreview = content.take(360),
            durationMs = System.currentTimeMillis() - startMs,
        )
    }

    private fun runSearchCode(
        workspaceRoot: File,
        query: String,
        subPath: String,
        startMs: Long,
    ): ToolExecutionResult {
        require(query.isNotBlank()) { "query is required for search_code." }
        val dir = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, subPath).getOrThrow()
        val matches = mutableListOf<String>()
        val rootCanonical = workspaceRoot.canonicalFile
        dir.walkTopDown()
            .maxDepth(5)
            .filter { it.isFile && it.length() < 512_000L }
            .forEach { file ->
                if (matches.size >= 60) return@forEach
                val rel = file.canonicalFile.relativeToOrSelf(rootCanonical).path
                runCatching {
                    file.useLines(StandardCharsets.UTF_8) { lines ->
                        lines.forEachIndexed { idx, line ->
                            if (matches.size < 60 && line.contains(query, ignoreCase = true)) {
                                matches.add("$rel:${idx + 1}: ${line.trim().take(120)}")
                            }
                        }
                    }
                }
            }
        val resultText = if (matches.isEmpty()) "No matches for \"$query\"." else matches.joinToString("\n")
        return ToolExecutionResult(
            toolName = "search_code",
            stepKind = AgentStepKind.SEARCHING,
            title = "Searched \"$query\" (${matches.size} hits)",
            outputForModel = AgentSafetyPolicy.frameUntrustedData("search:$query", resultText),
            detailPreview = resultText.take(400),
            durationMs = System.currentTimeMillis() - startMs,
        )
    }

    private fun proposeWriteFile(
        workspaceRoot: File,
        relativePath: String,
        newContent: String,
        startMs: Long,
    ): ToolExecutionResult {
        require(relativePath.isNotBlank()) { "path is required for write_file." }
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relativePath).getOrThrow()
        val oldContent = if (file.exists() && file.isFile) {
            runCatching { file.readText(StandardCharsets.UTF_8) }.getOrDefault("")
        } else {
            ""
        }
        val unified = AgentDiffUtil.buildUnifiedDiff(relativePath, oldContent, newContent)
        val diff = PendingFileDiff(
            relativePath = relativePath.trim().removePrefix("/"),
            oldContent = oldContent,
            newContent = newContent,
            unifiedDiff = unified,
            resolution = DiffResolution.PENDING,
        )
        return ToolExecutionResult(
            toolName = "write_file",
            stepKind = AgentStepKind.EDITING,
            title = "Proposed edit: ${diff.relativePath}",
            outputForModel = "Prepared a pending file diff for '${diff.relativePath}'. Waiting for user to Accept or Reject it.",
            detailPreview = unified.take(400),
            durationMs = System.currentTimeMillis() - startMs,
            proposedDiff = diff,
        )
    }

    private fun runDeleteFile(workspaceRoot: File, relPath: String, startMs: Long): ToolExecutionResult {
        require(relPath.isNotBlank()) { "path is required for delete_file." }
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relPath).getOrThrow()
        val existed = file.exists()
        val deleted = existed && file.delete()
        return ToolExecutionResult(
            toolName = "delete_file",
            stepKind = AgentStepKind.DELETING,
            title = if (deleted) "Deleted $relPath" else "Could not delete $relPath",
            outputForModel = if (deleted) "Deleted '$relPath'." else "File '$relPath' was not found or could not be deleted.",
            detailPreview = if (deleted) "Removed from workspace." else "No file deleted.",
            durationMs = System.currentTimeMillis() - startMs,
            isError = !deleted,
        )
    }

    private fun runFetchUrl(rawUrl: String, startMs: Long): ToolExecutionResult {
        val url = rawUrl.trim()
        require(url.startsWith("https://") || url.startsWith("http://")) {
            "fetch_url requires an http:// or https:// URL."
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "VYOM-Mobile-Agent/1.0")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return ToolExecutionResult(
                    toolName = "fetch_url",
                    stepKind = AgentStepKind.FETCHING_URL,
                    title = "Fetch failed (HTTP ${resp.code})",
                    outputForModel = "HTTP ${resp.code} fetching $url",
                    detailPreview = "HTTP ${resp.code}",
                    durationMs = System.currentTimeMillis() - startMs,
                    isError = true,
                )
            }
            val cleaned = stripHtmlQuick(body)
            return ToolExecutionResult(
                toolName = "fetch_url",
                stepKind = AgentStepKind.FETCHING_URL,
                title = "Fetched $url (${resp.code})",
                outputForModel = AgentSafetyPolicy.frameUntrustedData("url:$url", cleaned, maxChars = 8_000),
                detailPreview = cleaned.take(320),
                durationMs = System.currentTimeMillis() - startMs,
            )
        }
    }

    private fun stripHtmlQuick(raw: String): String {
        val looksHtml = raw.contains("<html", ignoreCase = true) || raw.contains("<body", ignoreCase = true)
        if (!looksHtml) return raw
        return raw
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun stepKindFor(toolName: String): AgentStepKind = when (toolName) {
        "list_files", "search_code" -> AgentStepKind.SEARCHING
        "read_file" -> AgentStepKind.READING_FILE
        "write_file" -> AgentStepKind.EDITING
        "delete_file" -> AgentStepKind.DELETING
        "fetch_url" -> AgentStepKind.FETCHING_URL
        else -> AgentStepKind.DONE
    }
}
