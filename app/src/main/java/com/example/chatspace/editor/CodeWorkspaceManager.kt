package com.example.chatspace.editor

import com.example.chatspace.agent.AgentSafetyPolicy
import java.io.File
import java.nio.charset.StandardCharsets

data class WorkspaceTreeNode(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val depth: Int,
    val byteSize: Long = 0L,
)

data class OpenCodeTab(
    val relativePath: String,
    val displayName: String,
    val savedContent: String,
    val draftContent: String,
    val language: CodeLanguage,
) {
    val isDirty: Boolean get() = draftContent != savedContent
}

data class CodeEditorState(
    val treeNodes: List<WorkspaceTreeNode> = emptyList(),
    val openTabs: List<OpenCodeTab> = emptyList(),
    val activeTabPath: String? = null,
    val showExplorer: Boolean = true,
    val showBottomTerminal: Boolean = false,
    val showCodingAgentSheet: Boolean = false,
    val statusMessage: String? = null,
) {
    val activeTab: OpenCodeTab?
        get() = openTabs.firstOrNull { it.relativePath == activeTabPath } ?: openTabs.firstOrNull()
}

/**
 * Sandboxed workspace file tree & editor I/O backed by [AgentSafetyPolicy.resolveInsideWorkspace].
 */
object CodeWorkspaceManager {
    private const val MAX_FILE_BYTES = 512_000L

    fun loadTree(workspaceRoot: File, maxDepth: Int = 5): List<WorkspaceTreeNode> {
        if (!workspaceRoot.exists()) workspaceRoot.mkdirs()
        val rootCanonical = workspaceRoot.canonicalFile
        val result = mutableListOf<WorkspaceTreeNode>()
        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || result.size >= 300) return
            val children = dir.listFiles().orEmpty()
                .filter { !it.name.startsWith(".git") }
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            for (child in children) {
                if (result.size >= 300) break
                val rel = child.canonicalFile.relativeToOrSelf(rootCanonical).path.replace('\\', '/')
                result.add(
                    WorkspaceTreeNode(
                        name = child.name,
                        relativePath = rel,
                        isDirectory = child.isDirectory,
                        depth = depth,
                        byteSize = if (child.isFile) child.length() else 0L,
                    ),
                )
                if (child.isDirectory) {
                    walk(child, depth + 1)
                }
            }
        }
        walk(rootCanonical, 0)
        return result
    }

    fun readFile(workspaceRoot: File, relativePath: String): Result<OpenCodeTab> = runCatching {
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relativePath).getOrThrow()
        require(file.exists() && file.isFile) { "File not found: $relativePath" }
        require(file.length() <= MAX_FILE_BYTES) { "File exceeds 500 KB editor limit." }
        val text = file.readText(StandardCharsets.UTF_8)
        val normRel = file.canonicalFile.relativeToOrSelf(workspaceRoot.canonicalFile).path.replace('\\', '/')
        OpenCodeTab(
            relativePath = normRel,
            displayName = file.name,
            savedContent = text,
            draftContent = text,
            language = CodeLanguage.fromPath(normRel),
        )
    }

    fun saveFile(workspaceRoot: File, relativePath: String, content: String): Result<OpenCodeTab> = runCatching {
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relativePath).getOrThrow()
        file.parentFile?.mkdirs()
        file.writeText(content, StandardCharsets.UTF_8)
        val normRel = file.canonicalFile.relativeToOrSelf(workspaceRoot.canonicalFile).path.replace('\\', '/')
        OpenCodeTab(
            relativePath = normRel,
            displayName = file.name,
            savedContent = content,
            draftContent = content,
            language = CodeLanguage.fromPath(normRel),
        )
    }

    fun createFile(workspaceRoot: File, relativePath: String, initialContent: String = ""): Result<OpenCodeTab> =
        saveFile(workspaceRoot, relativePath, initialContent)

    fun deleteFile(workspaceRoot: File, relativePath: String): Result<Unit> = runCatching {
        val file = AgentSafetyPolicy.resolveInsideWorkspace(workspaceRoot, relativePath).getOrThrow()
        require(file.exists()) { "Not found: $relativePath" }
        if (file.isDirectory) {
            check(file.deleteRecursively()) { "Could not delete directory $relativePath" }
        } else {
            check(file.delete()) { "Could not delete $relativePath" }
        }
    }
}
