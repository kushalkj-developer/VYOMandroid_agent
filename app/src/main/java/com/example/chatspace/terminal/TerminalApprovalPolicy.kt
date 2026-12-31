package com.example.chatspace.terminal

import android.content.Context
import java.util.Locale

data class CommandRiskAssessment(
    val command: String,
    val isAlwaysAsk: Boolean,
    val canAlwaysAllow: Boolean,
    val reason: String = "",
)

/**
 * Enforces per-command approval rules for Terminal and Agent `run_command` execution.
 * Installs, deletes, destructive shell constructs, pushes, and privilege commands ALWAYS ask
 * and are never eligible for "Always allow this safe command".
 */
object TerminalApprovalPolicy {
    private const val PREFS_NAME = "vyom_terminal_safe_allowlist"
    private const val KEY_SAFE_COMMANDS = "safe_commands_set"

    private val ALWAYS_ASK_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(rm|rmdir|unlink|shred|del)\b""") to "Deletes files or directories.",
        Regex("""\b(apt|apt-get|pkg|apk\s+add|brew\s+install|yum|dnf|pacman)\b""") to "Installs or modifies system packages.",
        Regex("""\b(pip|pip3)\s+(install|uninstall)\b""") to "Installs or removes Python packages.",
        Regex("""\b(npm|pnpm|yarn|bun)\s+(install|i|add|uninstall|remove)\b""") to "Installs or removes Node packages.",
        Regex("""\bgit\s+(push|reset\s+--hard|clean\s+-[a-z]*f|force)\b""") to "Destructive or remote Git operation.",
        Regex("""\b(sudo|su|doas)\b""") to "Requests elevated privileges.",
        Regex("""\b(shutdown|reboot|poweroff|halt|killall|pkill)\b""") to "Controls system power or processes.",
        Regex("""\b(chmod|chown|mkfs|fdisk|dd|mount|umount)\b""") to "Modifies permissions, disks, or mounts.",
        Regex("""(curl|wget).*(\||>\s*)\s*(sh|bash|zsh|python)""") to "Downloads and executes remote code.",
        Regex("""\b(eval|exec)\b""") to "Dynamically evaluates or replaces shell process.",
    )

    fun normalize(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ")

    fun assess(rawCommand: String): CommandRiskAssessment {
        val normalized = normalize(rawCommand)
        if (normalized.isEmpty()) {
            return CommandRiskAssessment(
                command = "",
                isAlwaysAsk = true,
                canAlwaysAllow = false,
                reason = "Empty command.",
            )
        }
        val lower = normalized.lowercase(Locale.US)
        for ((regex, reason) in ALWAYS_ASK_PATTERNS) {
            if (regex.containsMatchIn(lower)) {
                return CommandRiskAssessment(
                    command = normalized,
                    isAlwaysAsk = true,
                    canAlwaysAllow = false,
                    reason = reason,
                )
            }
        }
        // Shell chaining or command substitution should always stay explicit if not already allowlisted
        val hasShellChain = normalized.contains(";") || normalized.contains("&&") ||
            normalized.contains("||") || normalized.contains("$(") || normalized.contains("`")
        return CommandRiskAssessment(
            command = normalized,
            isAlwaysAsk = hasShellChain,
            canAlwaysAllow = !hasShellChain,
            reason = if (hasShellChain) "Chained shell command requires explicit confirmation." else "",
        )
    }

    fun shouldPromptUser(rawCommand: String, allowlist: Set<String>): Boolean {
        val assessment = assess(rawCommand)
        if (assessment.isAlwaysAsk || !assessment.canAlwaysAllow) return true
        return assessment.command !in allowlist
    }

    fun loadAllowlist(context: Context): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_SAFE_COMMANDS, emptySet())?.toSet().orEmpty()
    }

    fun addSafeCommand(context: Context, rawCommand: String): Set<String> {
        val assessment = assess(rawCommand)
        if (!assessment.canAlwaysAllow || assessment.command.isEmpty()) {
            return loadAllowlist(context)
        }
        val next = loadAllowlist(context) + assessment.command
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_SAFE_COMMANDS, next)
            .apply()
        return next
    }

    fun removeSafeCommand(context: Context, rawCommand: String): Set<String> {
        val norm = normalize(rawCommand)
        val next = loadAllowlist(context) - norm
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_SAFE_COMMANDS, next)
            .apply()
        return next
    }

    fun clearAllowlist(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SAFE_COMMANDS)
            .apply()
    }
}
