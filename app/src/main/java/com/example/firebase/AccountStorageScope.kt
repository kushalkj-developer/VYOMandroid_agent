package com.example.firebase

/**
 * Computes deterministic, filesystem-safe per-account storage prefixes so chats, archives,
 * memories, rules, notes, and tasks saved under one Google account never leak into another.
 */
object AccountStorageScope {
    const val OFFLINE_SCOPE = "offline_local"
    private val INVALID_SCOPE_CHARS = Regex("[^A-Za-z0-9_-]")

    fun sanitizeScope(rawUid: String?): String {
        val trimmed = rawUid?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == OFFLINE_SCOPE) return OFFLINE_SCOPE
        return trimmed.replace(INVALID_SCOPE_CHARS, "_").take(64).ifEmpty { OFFLINE_SCOPE }
    }

    fun scopedFileName(baseFileName: String, rawUid: String?): String {
        val scope = sanitizeScope(rawUid)
        return if (scope == OFFLINE_SCOPE) baseFileName else "acct_${scope}_$baseFileName"
    }

    fun scopedDirName(baseDirName: String, rawUid: String?): String {
        val scope = sanitizeScope(rawUid)
        return if (scope == OFFLINE_SCOPE) baseDirName else "${baseDirName}_acct_$scope"
    }

    fun scopedPrefsName(basePrefsName: String, rawUid: String?): String {
        val scope = sanitizeScope(rawUid)
        return if (scope == OFFLINE_SCOPE) basePrefsName else "${basePrefsName}_acct_$scope"
    }
}
