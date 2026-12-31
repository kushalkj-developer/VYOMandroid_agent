package com.example.chatspace

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.chatspace.terminal.TerminalApprovalPolicy
import com.example.chatspace.terminal.TerminalCommandEngine
import com.example.chatspace.terminal.TerminalStreamEvent
import com.example.chatspace.terminal.TerminalTarget
import com.example.hub.VyomCommandResponse
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatSpacePhase3Test {

    @Test
    fun approvalPolicyForcesConfirmationForInstallsDeletesAndRiskyCommands() {
        val rmCheck = TerminalApprovalPolicy.assess("rm -rf temp")
        assertTrue(rmCheck.isAlwaysAsk)
        assertFalse(rmCheck.canAlwaysAllow)

        val aptCheck = TerminalApprovalPolicy.assess("apt install python3")
        assertTrue(aptCheck.isAlwaysAsk)
        assertFalse(aptCheck.canAlwaysAllow)

        val npmCheck = TerminalApprovalPolicy.assess("npm install express")
        assertTrue(npmCheck.isAlwaysAsk)
        assertFalse(npmCheck.canAlwaysAllow)

        val pipCheck = TerminalApprovalPolicy.assess("pip install requests")
        assertTrue(pipCheck.isAlwaysAsk)
        assertFalse(pipCheck.canAlwaysAllow)

        val pushCheck = TerminalApprovalPolicy.assess("git push origin main")
        assertTrue(pushCheck.isAlwaysAsk)
        assertFalse(pushCheck.canAlwaysAllow)

        val chainCheck = TerminalApprovalPolicy.assess("ls && echo done")
        assertTrue(chainCheck.isAlwaysAsk)
        assertFalse(chainCheck.canAlwaysAllow)

        val safeCheck = TerminalApprovalPolicy.assess("ls -la")
        assertFalse(safeCheck.isAlwaysAsk)
        assertTrue(safeCheck.canAlwaysAllow)
    }

    @Test
    fun safeAllowlistPersistsAndNeverStoresDangerousCommands() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        TerminalApprovalPolicy.clearAllowlist(app)

        assertTrue(TerminalApprovalPolicy.shouldPromptUser("ls -la", emptySet()))
        val afterSafe = TerminalApprovalPolicy.addSafeCommand(app, "ls -la")
        assertFalse(TerminalApprovalPolicy.shouldPromptUser("ls -la", afterSafe))

        // Risky commands must NEVER be added to always-allowlist
        val afterRisk = TerminalApprovalPolicy.addSafeCommand(app, "rm -rf /tmp/foo")
        assertFalse(afterRisk.contains("rm -rf /tmp/foo"))
        assertTrue(TerminalApprovalPolicy.shouldPromptUser("rm -rf /tmp/foo", afterRisk))

        val afterRemove = TerminalApprovalPolicy.removeSafeCommand(app, "ls -la")
        assertTrue(TerminalApprovalPolicy.shouldPromptUser("ls -la", afterRemove))
    }

    @Test
    fun phoneShellRunnerAndPcBridgeExecuteProperly() = runBlocking {
        val ws = createTempDirectory("vyom_term_test").toFile()
        try {
            val engine = TerminalCommandEngine { action, _ ->
                assertEquals("run_shell", action)
                VyomCommandResponse(
                    ok = true,
                    httpCode = 200,
                    resultJson = """{"stdout":"pc-ok","stderr":"","exitCode":0}""",
                )
            }

            val phoneEvents = engine.runCommand(
                command = "echo hello_vyom",
                target = TerminalTarget.PHONE_WORKSPACE,
                workspaceDir = ws,
            ).toList()
            assertTrue(phoneEvents.any { it is TerminalStreamEvent.Output && it.text.contains("hello_vyom") })
            assertTrue(phoneEvents.any { it is TerminalStreamEvent.Finished && it.exitCode == 0 })

            val pwdEvents = engine.runCommand(
                command = "pwd",
                target = TerminalTarget.PHONE_WORKSPACE,
                workspaceDir = ws,
            ).toList()
            assertTrue(pwdEvents.any { it is TerminalStreamEvent.Output && it.text.contains(ws.name) })

            val errExitEvents = engine.runCommand(
                command = "echo oops >&2; exit 7",
                target = TerminalTarget.PHONE_WORKSPACE,
                workspaceDir = ws,
            ).toList()
            assertTrue(errExitEvents.any { it is TerminalStreamEvent.Output && it.isError && it.text.contains("oops") })
            assertTrue(errExitEvents.any { it is TerminalStreamEvent.Finished && it.exitCode == 7 })

            val tools = engine.probePhoneBinaries()
            assertTrue(tools.any { it.name == "sh" && it.available })

            val pcEvents = engine.runCommand(
                command = "git status",
                target = TerminalTarget.VYOM_PC,
                workspaceDir = ws,
            ).toList()
            assertTrue(pcEvents.any { it is TerminalStreamEvent.Output && it.text == "pc-ok" })
            assertTrue(pcEvents.any { it is TerminalStreamEvent.Finished && it.exitCode == 0 })

            // Unconnected PC bridge returns honest error
            val disconnectedEngine = TerminalCommandEngine(pcCommandDispatcher = null)
            val errEvents = disconnectedEngine.runCommand("git status", TerminalTarget.VYOM_PC, ws).toList()
            assertTrue(errEvents.any { it is TerminalStreamEvent.Failed && it.message.contains("not connected") })
        } finally {
            ws.deleteRecursively()
        }
    }

    @Test
    fun agentProtocolParsesRunCommandToolForApiModels() {
        val prompt = com.example.chatspace.agent.AgentProtocolParser.buildSystemPrompt(
            mode = com.example.chatspace.model.ChatMode.AGENT,
            toolsEnabled = true,
            workspaceName = "Demo",
        )
        assertTrue(prompt.contains("run_command"))
        assertTrue(prompt.contains("target"))

        val modelReply = """
            Checking files first.
            ```vyom_tool
            {"tool":"run_command","summary":"List workspace files","args":{"command":"ls -la","target":"phone"}}
            ```
        """.trimIndent()
        val parsed = com.example.chatspace.agent.AgentProtocolParser.parseToolCall(modelReply)
        assertEquals("run_command", parsed?.toolName)
        assertEquals("ls -la", parsed?.args?.optString("command"))
        assertEquals("phone", parsed?.args?.optString("target"))
    }
}
