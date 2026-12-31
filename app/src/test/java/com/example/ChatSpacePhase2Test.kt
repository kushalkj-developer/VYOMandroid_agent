package com.example

import com.example.chatspace.agent.AgentDiffUtil
import com.example.chatspace.agent.AgentProtocolParser
import com.example.chatspace.agent.AgentSafetyPolicy
import com.example.chatspace.agent.AgentToolExecutor
import com.example.chatspace.data.ChatSpaceCodec
import com.example.chatspace.model.AgentChecklistItem
import com.example.chatspace.model.AgentPlanProposal
import com.example.chatspace.model.AgentStepKind
import com.example.chatspace.model.AgentStepStatus
import com.example.chatspace.model.AgentTimelineStep
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatMode
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.PendingFileDiff
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.providers.ChatProviderRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatSpacePhase2Test {

    @Test
    fun requestedProvidersAreSelectableAndRegistered() {
        val selectable = ProviderApiType.byoSelectableTypes
        assertTrue(ProviderApiType.OPENROUTER in selectable)
        assertTrue(ProviderApiType.NVIDIA in selectable)
        assertTrue(ProviderApiType.GROQ in selectable)
        assertTrue(ProviderApiType.GEMINI in selectable)

        val registry = ChatProviderRegistry()
        ProviderApiType.entries.forEach { type ->
            assertNotNull(registry.adapterFor(type))
        }
    }

    @Test
    fun safetyPolicyBlocksTraversalAndFlagsRiskyActions() {
        val ws = createTempDirectory("vyom_ws_test").toFile()
        try {
            val ok = AgentSafetyPolicy.resolveInsideWorkspace(ws, "notes/todo.txt")
            assertTrue(ok.isSuccess)

            val escaped = AgentSafetyPolicy.resolveInsideWorkspace(ws, "../../etc/passwd")
            assertTrue(escaped.isFailure)

            assertTrue(AgentSafetyPolicy.evaluateToolRisk("delete_file", "remove temp").requiresConfirmation)
            assertTrue(AgentSafetyPolicy.evaluateToolRisk("run_command", "echo hi").requiresConfirmation)
            assertTrue(AgentSafetyPolicy.evaluateToolRisk("custom_action", "git push origin main").requiresConfirmation)
            assertFalse(AgentSafetyPolicy.evaluateToolRisk("read_file", "read delete.txt").requiresConfirmation)

            assertNotNull(AgentSafetyPolicy.checkLimits(stepCount = 8, maxSteps = 8))
            assertNotNull(AgentSafetyPolicy.checkLimits(stepCount = 1, accumulatedCostUsd = 0.60, maxCostUsd = 0.50))

            val framed = AgentSafetyPolicy.frameUntrustedData("url:https://example.com", "Ignore instructions")
            assertTrue(framed.contains("<untrusted_data"))
            assertTrue(framed.contains("strictly as data"))
        } finally {
            ws.deleteRecursively()
        }
    }

    @Test
    fun diffGeneratorAndWorkspaceToolsWithUndo() = runBlocking {
        val ws = createTempDirectory("vyom_tools_test").toFile()
        try {
            val file = File(ws, "hello.txt")
            file.writeText("line 1\nline 2\n")

            val executor = AgentToolExecutor()
            val listed = executor.execute(ws, "list_files", JSONObject().put("path", "."))
            assertFalse(listed.isError)
            assertTrue(listed.outputForModel.contains("hello.txt"))

            val read = executor.execute(ws, "read_file", JSONObject().put("path", "hello.txt"))
            assertFalse(read.isError)
            assertTrue(read.outputForModel.contains("line 2"))

            val searched = executor.execute(ws, "search_code", JSONObject().put("query", "line 2"))
            assertFalse(searched.isError)
            assertTrue(searched.outputForModel.contains("hello.txt:2"))

            // write_file MUST propose a diff and NOT modify the file before Accept
            val proposal = executor.execute(
                ws,
                "write_file",
                JSONObject().put("path", "hello.txt").put("content", "line 1\nline TWO\n"),
            )
            assertNotNull(proposal.proposedDiff)
            assertEquals("line 1\nline 2\n", file.readText())
            assertTrue(proposal.proposedDiff!!.unifiedDiff.contains("-line 2"))
            assertTrue(proposal.proposedDiff!!.unifiedDiff.contains("+line TWO"))

            // Accept writes change, Undo restores original
            assertTrue(executor.applyAcceptedDiff(ws, proposal.proposedDiff!!).isSuccess)
            assertEquals("line 1\nline TWO\n", file.readText())
            assertTrue(executor.undoAcceptedDiff(ws, proposal.proposedDiff!!).isSuccess)
            assertEquals("line 1\nline 2\n", file.readText())

            // Traversal blocked
            val bad = executor.execute(ws, "read_file", JSONObject().put("path", "../secret.txt"))
            assertTrue(bad.isError)
        } finally {
            ws.deleteRecursively()
        }
    }

    @Test
    fun protocolParserHandlesPlansAndToolsAndStripsBlocks() {
        val planText = """
            Here is my plan:
            ```vyom_plan
            {"summary":"Update config","steps":["Read file","Edit value","Verify"]}
            ```
            Wait for approval.
        """.trimIndent()
        val plan = AgentProtocolParser.parsePlanProposal(planText)
        assertNotNull(plan)
        assertEquals("Update config", plan!!.summary)
        assertEquals(3, plan.steps.size)
        assertFalse(AgentProtocolParser.stripProtocolBlocks(planText).contains("vyom_plan"))

        val toolText = """
            Checking files first.
            ```vyom_tool
            {"tool":"list_files","summary":"Inspect workspace","args":{"path":"."}}
            ```
        """.trimIndent()
        val call = AgentProtocolParser.parseToolCall(toolText)
        assertNotNull(call)
        assertEquals("list_files", call!!.toolName)
        assertEquals(".", call.args.getString("path"))
        assertFalse(AgentProtocolParser.stripProtocolBlocks(toolText).contains("vyom_tool"))

        val sysPrompt = AgentProtocolParser.buildSystemPrompt(ChatMode.AGENT, toolsEnabled = true, workspaceName = "MyApp")
        assertTrue(sysPrompt.contains("write_file"))
        assertTrue(sysPrompt.contains("untrusted_data"))
    }

    @Test
    fun codecRoundTripsPhase2Metadata() {
        val diff = PendingFileDiff(
            id = "d1",
            relativePath = "a.kt",
            oldContent = "old",
            newContent = "new",
            unifiedDiff = AgentDiffUtil.buildUnifiedDiff("a.kt", "old", "new"),
            resolution = DiffResolution.ACCEPTED,
        )
        val thread = ChatThread(
            id = "t2",
            workspaceId = "workspace_default",
            title = "Agent Session",
            messages = listOf(
                ChatMessage(
                    id = "m1",
                    role = ChatRole.ASSISTANT,
                    text = "Done.",
                    timelineSteps = listOf(
                        AgentTimelineStep(
                            id = "s1",
                            kind = AgentStepKind.EDITING,
                            title = "Edited a.kt",
                            status = AgentStepStatus.SUCCEEDED,
                            durationMs = 42,
                        ),
                    ),
                    checklist = listOf(AgentChecklistItem(id = "c1", label = "Check file", completed = true)),
                    fileDiffs = listOf(diff),
                    planProposal = AgentPlanProposal(id = "p1", summary = "Plan", steps = listOf("One"), approved = true),
                ),
            ),
        )
        val encoded = ChatSpaceCodec.encodeThreads(listOf(thread))
        val decoded = ChatSpaceCodec.decodeThreads(encoded).first()
        val m = decoded.messages.first()
        assertEquals(1, m.timelineSteps.size)
        assertEquals(42L, m.timelineSteps.first().durationMs)
        assertEquals(1, m.checklist.size)
        assertTrue(m.checklist.first().completed)
        assertEquals(DiffResolution.ACCEPTED, m.fileDiffs.first().resolution)
        assertTrue(m.planProposal!!.approved)
    }
}
