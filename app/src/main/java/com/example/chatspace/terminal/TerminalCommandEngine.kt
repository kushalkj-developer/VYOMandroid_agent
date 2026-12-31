package com.example.chatspace.terminal

import com.example.hub.VyomCommandResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real command execution engine for Phase 3 Terminal:
 * - PHONE_WORKSPACE: executes real `/system/bin/sh -c <cmd>` rooted in the workspace folder,
 *   streaming stdout & stderr with timeout & instant destroyForcibly() cancellation.
 * - VYOM_PC: dispatches command to the user's real paired PC via existing VyomHub `POST /command`.
 *
 * Strictly Play-compliant: does NOT download or exec native binaries into writable filesDir.
 */
class TerminalCommandEngine(
    private val pcCommandDispatcher: (suspend (action: String, paramsJson: String) -> VyomCommandResponse)? = null,
) {
    fun runCommand(
        command: String,
        target: TerminalTarget,
        workspaceDir: File,
        timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS,
    ): Flow<TerminalStreamEvent> = when (target) {
        TerminalTarget.PHONE_WORKSPACE -> runPhoneShell(command, workspaceDir, timeoutSeconds)
        TerminalTarget.VYOM_PC -> runOnPairedPc(command, timeoutSeconds)
    }

    suspend fun probePhoneBinaries(): List<RuntimeToolStatus> = withContext(Dispatchers.IO) {
        val shell = resolveShellPath()
        val tools = listOf("sh", "toybox", "ls", "cat", "grep", "git", "node", "python3")
        tools.map { name ->
            val path = runCatching {
                val proc = ProcessBuilder(shell, "-c", "command -v $name")
                    .redirectErrorStream(false)
                    .start()
                val out = proc.inputStream.bufferedReader().readText().trim()
                val exited = proc.waitFor(3, TimeUnit.SECONDS)
                if (!exited) proc.destroyForcibly()
                if (proc.exitValue() == 0) out else ""
            }.getOrDefault("")
            RuntimeToolStatus(
                name = name,
                available = path.isNotBlank(),
                path = path,
            )
        }
    }

    private fun runPhoneShell(
        command: String,
        workspaceDir: File,
        timeoutSeconds: Long,
    ): Flow<TerminalStreamEvent> = callbackFlow {
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty()) {
            trySend(TerminalStreamEvent.Finished(0))
            close()
            return@callbackFlow
        }

        val timedOut = AtomicBoolean(false)
        var process: Process? = null

        val runnerJob = launch(Dispatchers.IO) {
            try {
                if (!workspaceDir.exists()) workspaceDir.mkdirs()
                val pb = ProcessBuilder(resolveShellPath(), "-c", cleanCmd)
                    .directory(workspaceDir)
                    .redirectErrorStream(false)
                pb.environment()["HOME"] = workspaceDir.absolutePath
                pb.environment()["PWD"] = workspaceDir.absolutePath

                val proc = pb.start()
                process = proc

                val stdoutJob = launch(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            trySend(TerminalStreamEvent.Output(AnsiEscapeCleaner.strip(line), isError = false))
                            line = reader.readLine()
                        }
                    }
                }
                val stderrJob = launch(Dispatchers.IO) {
                    BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            trySend(TerminalStreamEvent.Output(AnsiEscapeCleaner.strip(line), isError = true))
                            line = reader.readLine()
                        }
                    }
                }

                val finishedInTime = proc.waitFor(timeoutSeconds.coerceIn(5L, 300L), TimeUnit.SECONDS)
                if (!finishedInTime) {
                    timedOut.set(true)
                    proc.destroyForcibly()
                }
                stdoutJob.join()
                stderrJob.join()
                val code = if (timedOut.get()) -1 else runCatching { proc.exitValue() }.getOrDefault(-1)
                trySend(TerminalStreamEvent.Finished(exitCode = code, timedOut = timedOut.get()))
            } catch (e: Exception) {
                trySend(TerminalStreamEvent.Failed(e.message ?: "Phone shell execution failed."))
            } finally {
                close()
            }
        }

        awaitClose {
            runnerJob.cancel()
            runCatching { process?.destroyForcibly() }
        }
    }

    private fun runOnPairedPc(
        command: String,
        timeoutSeconds: Long,
    ): Flow<TerminalStreamEvent> = flow {
        val dispatcher = pcCommandDispatcher
        if (dispatcher == null) {
            emit(
                TerminalStreamEvent.Failed(
                    "VYOM PC bridge is not connected. Open Settings > VYOM Hub to pair your PC.",
                ),
            )
            return@flow
        }
        val params = JSONObject().apply {
            put("command", command.trim())
            put("timeoutMs", (timeoutSeconds.coerceIn(5L, 300L)) * 1000L)
        }
        val resp = runCatching {
            dispatcher("run_shell", params.toString())
        }.getOrElse { err ->
            emit(TerminalStreamEvent.Failed("PC request failed: ${err.message ?: "Unknown error"}"))
            return@flow
        }

        if (!resp.ok) {
            val detail = resp.summary.ifBlank { resp.errorCode ?: "HTTP ${resp.httpCode}" }
            emit(
                TerminalStreamEvent.Failed(
                    "VYOM PC error ($detail). Ensure your PC agent is online and supports run_shell.",
                ),
            )
            return@flow
        }

        val parsed = runCatching { JSONObject(resp.resultJson) }.getOrNull()
        val stdout = parsed?.optString("stdout").orEmpty()
        val stderr = parsed?.optString("stderr").orEmpty()
        val exitCode = parsed?.optInt("exitCode", 0) ?: 0

        if (stdout.isNotBlank()) {
            stdout.lines().forEach { line -> emit(TerminalStreamEvent.Output(line, isError = false)) }
        } else if (resp.summary.isNotBlank()) {
            emit(TerminalStreamEvent.Output(resp.summary, isError = false))
        }
        if (stderr.isNotBlank()) {
            stderr.lines().forEach { line -> emit(TerminalStreamEvent.Output(line, isError = true)) }
        }
        emit(TerminalStreamEvent.Finished(exitCode = exitCode))
    }

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 30L

        internal fun resolveShellPath(): String = when {
            File("/system/bin/sh").canExecute() -> "/system/bin/sh"
            File("/bin/sh").canExecute() -> "/bin/sh"
            else -> "sh"
        }
    }
}
