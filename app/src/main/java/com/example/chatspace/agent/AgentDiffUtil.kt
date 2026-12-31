package com.example.chatspace.agent

/**
 * Generates compact, readable unified line diffs for proposed file edits.
 */
object AgentDiffUtil {
    fun buildUnifiedDiff(
        relativePath: String,
        oldContent: String,
        newContent: String,
        maxLines: Int = 240,
    ): String {
        val oldLines = if (oldContent.isEmpty()) emptyList() else oldContent.replace("\r\n", "\n").split("\n")
        val newLines = if (newContent.isEmpty()) emptyList() else newContent.replace("\r\n", "\n").split("\n")

        val sb = StringBuilder()
        sb.append("--- a/").append(relativePath).append('\n')
        sb.append("+++ b/").append(relativePath).append('\n')

        val maxLen = maxOf(oldLines.size, newLines.size)
        var emitted = 0
        var changesFound = false

        // Find matching prefix and suffix so unchanged files stay tiny
        var prefix = 0
        while (prefix < oldLines.size && prefix < newLines.size && oldLines[prefix] == newLines[prefix]) {
            prefix++
        }
        var oldEnd = oldLines.size - 1
        var newEnd = newLines.size - 1
        while (oldEnd >= prefix && newEnd >= prefix && oldLines[oldEnd] == newLines[newEnd]) {
            oldEnd--
            newEnd--
        }

        if (prefix == oldLines.size && prefix == newLines.size) {
            return "(no changes in $relativePath)"
        }

        val ctxStart = (prefix - 2).coerceAtLeast(0)
        val ctxAfterCount = minOf(2, (oldLines.size - 1) - oldEnd).coerceAtLeast(0)

        sb.append("@@ -").append(ctxStart + 1).append(" +").append(ctxStart + 1).append(" @@\n")

        for (i in ctxStart until prefix) {
            if (emitted >= maxLines) break
            sb.append(" ").append(oldLines[i]).append('\n')
            emitted++
        }
        for (i in prefix..oldEnd) {
            if (emitted >= maxLines) break
            sb.append("-").append(oldLines[i]).append('\n')
            emitted++
            changesFound = true
        }
        for (i in prefix..newEnd) {
            if (emitted >= maxLines) break
            sb.append("+").append(newLines[i]).append('\n')
            emitted++
            changesFound = true
        }
        for (i in 1..ctxAfterCount) {
            if (emitted >= maxLines) break
            val idx = oldEnd + i
            if (idx in oldLines.indices) {
                sb.append(" ").append(oldLines[idx]).append('\n')
                emitted++
            }
        }
        if (maxLen > 0 && emitted >= maxLines) {
            sb.append("... (diff truncated)\n")
        }
        if (!changesFound && oldLines.isEmpty() && newLines.isEmpty()) {
            return "(empty file)"
        }
        return sb.toString().trimEnd('\n')
    }
}
