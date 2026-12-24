package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.ScreenAutomationCommand
import com.example.accessibility.ScreenAutomationParser
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.agent.AgentActionType
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentSafetyGuard
import com.example.agent.AgenticTaskPlanner
import com.example.agent.ApiRouteDecisionType
import com.example.agent.TaskLane
import com.example.agent.VyomApiIntentRouter
import com.example.voice.VoiceEngineViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommandRoutingBugfixSpecTest {

    @Test
    fun writeCodeToDevelopCalculator_neverEchoesAsTypeText_andRoutesToBrowsing() {
        val input = "Write a code to develop calculator"

        // Must NOT be hijacked as literal screen typing
        val screenCmd = ScreenAutomationParser.parse(input)
        assertNull("Generative 'write' prompt must not match ScreenAutomationParser.TypeText", screenCmd)

        // Must NOT bypass API router via simple-default gate
        assertFalse(VyomApiIntentRouter.isSimpleDefaultCommand(input))

        // Offline/fallback 4-route classifier must choose BROWSING (NOT ANDROID_CONTROL despite 'calculator')
        val routed = VyomApiIntentRouter.fallbackClassify(input, pcOnline = false)
        assertEquals(ApiRouteDecisionType.BROWSING, routed.primaryRoute)
        assertEquals("LOCAL · BROWSING", routed.toRouteBadge())

        // Other generative write prompts stay safe too
        assertNull(ScreenAutomationParser.parse("write a python script for fibonacci"))
        assertNull(ScreenAutomationParser.parse("write an email to HR about leave"))

        // Explicit typing/dictation STILL works
        val explicitType = ScreenAutomationParser.parse("type hello world")
        assertTrue(explicitType is ScreenAutomationCommand.TypeText)
        assertEquals("hello world", (explicitType as ScreenAutomationCommand.TypeText).text)

        val explicitSend = ScreenAutomationParser.parse("write yes and send")
        assertTrue(explicitSend is ScreenAutomationCommand.TypeAndSend)
    }

    @Test
    fun openGeminiAndAsk_createsLiveCursorMission_notPlainOpenApp() {
        val input = "open gemini and ask code to develop calculator"

        // Fast-default gate MUST send compound commands to the agent workflow
        assertFalse(VyomApiIntentRouter.isSimpleDefaultCommand(input))

        // Simple OpenApp parser MUST NOT swallow compound "open X and ask Y"
        val local = VoiceDeviceCommandHandler.parse(input)
        assertFalse(
            "parseOpenApp must not swallow compound 'open gemini and ask ...'",
            local is LocalDeviceCommand.OpenApp,
        )

        // Fast compound planner MUST build a single cohesive SCREEN_AGENT mission targeting Gemini
        val plan = AgenticTaskPlanner.parseFastCompoundPlan(input)
        assertNotNull(plan)
        assertEquals(1, plan!!.subtasks.size)
        val task = plan.subtasks.first()
        assertEquals(TaskLane.SCREEN_AGENT, task.lane)
        assertEquals("Gemini", task.targetApp)
        assertEquals("code to develop calculator", task.searchQuery)
        assertTrue(task.instruction.contains("type \"code to develop calculator\"", ignoreCase = true))
        assertTrue(task.instruction.contains("send/submit", ignoreCase = true))

        // Offline 4-route fallback MUST mark ANDROID_CONTROL with androidGoal
        val routed = VyomApiIntentRouter.fallbackClassify(input, pcOnline = false)
        assertEquals(ApiRouteDecisionType.ANDROID_CONTROL, routed.primaryRoute)
        assertTrue(routed.decisions.first().androidGoal.isNotBlank())

        // Also check ChatGPT variant
        val gptPlan = AgenticTaskPlanner.parseFastCompoundPlan("open chatgpt and ask explain relativity")
        assertNotNull(gptPlan)
        assertEquals("Chatgpt", gptPlan!!.subtasks.first().targetApp)
        assertEquals(TaskLane.SCREEN_AGENT, gptPlan.subtasks.first().lane)
    }

    @Test
    fun simpleDefaultCommands_passFastDefaultGate() {
        assertTrue(VyomApiIntentRouter.isSimpleDefaultCommand("open YouTube"))
        assertTrue(VyomApiIntentRouter.isSimpleDefaultCommand("turn on flashlight"))
        assertTrue(VyomApiIntentRouter.isSimpleDefaultCommand("mute"))
        assertTrue(VyomApiIntentRouter.isSimpleDefaultCommand("battery level"))
        assertTrue(VyomApiIntentRouter.isSimpleDefaultCommand("scroll down"))

        // Anything with extra actions or targets must go to the API router
        assertFalse(VyomApiIntentRouter.isSimpleDefaultCommand("open YouTube and search cats"))
        assertFalse(VyomApiIntentRouter.isSimpleDefaultCommand("open chrome on PC"))
        assertFalse(VyomApiIntentRouter.isSimpleDefaultCommand("remember my pin is 1234"))
    }

    @Test
    fun parseRoutingJson_supportsClarifyingQuestion() {
        val json = """
            {
              "primaryRoute": "BROWSING",
              "reasoning": "Prompt is too vague to know what to write.",
              "clarifyingQuestion": "What topic or code would you like me to write?",
              "decisions": []
            }
        """.trimIndent()
        val parsed = VyomApiIntentRouter.parseRoutingJson(json)
        assertNotNull(parsed)
        assertTrue(parsed!!.needsClarification)
        assertEquals("What topic or code would you like me to write?", parsed.clarifyingQuestion)
        assertEquals("API · CLARIFY", parsed.toRouteBadge())
    }

    @Test
    fun outboundMessageAndEmail_alwaysAsksToVerifyBeforeSending() {
        assertTrue(AgentSafetyGuard.isOutboundMessageOrEmailCommand("send an email to john@example.com saying hi"))
        assertTrue(AgentSafetyGuard.isOutboundMessageOrEmailCommand("send a whatsapp message to Mom saying I am late"))
        assertTrue(AgentSafetyGuard.isOutboundMessageOrEmailCommand("send sms to Raj"))
        assertFalse(AgentSafetyGuard.isOutboundMessageOrEmailCommand("open YouTube"))
        assertFalse(AgentSafetyGuard.isOutboundMessageOrEmailCommand("Write a code to develop calculator"))

        val verify = AgentSafetyGuard.buildSendVerificationPrompt("send email to john@example.com saying hello")
        assertTrue(verify.contains("Can I send?", ignoreCase = true))

        // Live-cursor safety guard also phrases send confirmation with "Can I send?"
        val sendStep = AgentPlannedStep(
            action = AgentActionType.TAP_NODE,
            targetLabel = "Send email",
            badge = "TAP SEND",
            reasoning = "Ready to send the email",
        )
        val cursorPrompt = AgentSafetyGuard.buildConfirmationPrompt(sendStep, "com.google.android.gm")
        assertTrue(cursorPrompt.contains("Can I send?", ignoreCase = true))

        // VoiceEngineViewModel intercepts outbound email and holds pending confirmation
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.submitTextQuery("send an email to john@example.com saying hello")
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val prompt = vm.uiState.value.pendingSendConfirmationPrompt
        assertNotNull("Expected pendingSendConfirmationPrompt before sending email", prompt)
        assertTrue(prompt!!.contains("Can I send?", ignoreCase = true))
        assertEquals("VERIFY · SEND", vm.uiState.value.lastRouteBadge)
    }
}
