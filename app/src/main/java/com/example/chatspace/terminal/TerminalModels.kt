package com.example.chatspace.terminal

import java.util.UUID

enum class TerminalTarget(val label: String) {
    PHONE_WORKSPACE("Phone"),
    VYOM_PC("VYOM PC"),
}

enum class TerminalLineKind {
    COMMAND,
    STDOUT,
    STDERR,
    SYSTEM,
    EXIT,
}

data class TerminalLine(
    val id: String = UUID.randomUUID().toString(),
    val kind: TerminalLineKind,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class TerminalSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val target: TerminalTarget = TerminalTarget.PHONE_WORKSPACE,
    val cwdRelative: String = ".",
    val lines: List<TerminalLine> = emptyList(),
    val commandHistory: List<String> = emptyList(),
    val isRunning: Boolean = false,
    val lastExitCode: Int? = null,
    val lastOutputSnippet: String = "",
)

object AnsiEscapeCleaner {
    private val ANSI_REGEX = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
    fun strip(raw: String): String = raw.replace(ANSI_REGEX, "")
}

data class RuntimeToolStatus(
    val name: String,
    val available: Boolean,
    val path: String = "",
)

enum class TerminalApprovalDecision {
    ALLOW_ONCE,
    ALWAYS_ALLOW_SAFE,
    DENY,
}

sealed interface TerminalStreamEvent {
    data class Output(val text: String, val isError: Boolean) : TerminalStreamEvent
    data class Finished(val exitCode: Int, val timedOut: Boolean = false) : TerminalStreamEvent
    data class Failed(val message: String) : TerminalStreamEvent
}
