package com.example

import com.example.agent.ApiRouteDecisionType
import com.example.agent.MultitaskOrchestrator
import com.example.agent.ThinkingDepth
import com.example.agent.VyomApiIntentRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UniversalThinkingBrainSpecTest {

    @Test
    fun atomicLocalControl_allowsOnlyOneWordInstantControls() {
        val allowed = listOf(
            "mute",
            "unmute",
            "home",
            "go home",
            "back",
            "go back",
            "recents",
            "pause",
            "resume",
            "stop",
            "flashlight",
            "torch",
            "volume up",
            "volume down",
            "please mute.",
        )
        allowed.forEach { cmd ->
            assertTrue("Expected atomic control: '$cmd'", VyomApiIntentRouter.isAtomicLocalControl(cmd))
        }

        val mustThink = listOf(
            "open YouTube",
            "open chrome",
            "battery level",
            "scroll down",
            "turn on flashlight",
            "Write a code to develop calculator",
            "open gemini and ask code to develop calculator",
            "send a mail to HR about leave",
            "mummy ko whatsapp pe bata do late aaunga",
            "make it shorter",
            "explain how gravity works",
        )
        mustThink.forEach { cmd ->
            assertFalse("Expected thinking brain for: '$cmd'", VyomApiIntentRouter.isAtomicLocalControl(cmd))
        }
    }

    @Test
    fun parseRoutingJson_parsesDeepThinkingSafetyVerifyAndUnderstanding() {
        val deepCodingJson = """
            {
              "primaryRoute": "BROWSING",
              "understanding": "User wants complete code to build a calculator app.",
              "thinkingDepth": "DEEP",
              "needsSearchGrounding": false,
              "requiresSendConfirmation": false,
              "verifyGoal": "Complete working calculator implementation provided.",
              "reasoning": "Requires software architecture and code generation, not launching Calculator app.",
              "decisions": [
                {
                  "route": "BROWSING",
                  "intent": "Write complete clean code for a calculator app",
                  "searchQuery": "Write a code to develop calculator"
                }
              ]
            }
        """.trimIndent()

        val parsed = VyomApiIntentRouter.parseRoutingJson(deepCodingJson)
        assertNotNull(parsed)
        assertEquals(ApiRouteDecisionType.BROWSING, parsed!!.primaryRoute)
        assertEquals(ThinkingDepth.DEEP, parsed.thinkingDepth)
        assertFalse(parsed.needsSearchGrounding)
        assertFalse(parsed.requiresSendConfirmation)
        assertEquals("User wants complete code to build a calculator app.", parsed.understanding)
        assertEquals("Complete working calculator implementation provided.", parsed.verifyGoal)
        assertEquals("THINKING · DEEP", parsed.toThinkingBadge())

        val sendSafetyJson = """
            {
              "primaryRoute": "ANDROID_CONTROL",
              "understanding": "User wants to notify Mom on WhatsApp about being late.",
              "thinkingDepth": "QUICK",
              "needsSearchGrounding": false,
              "requiresSendConfirmation": true,
              "confirmationPrompt": "Message Mom on WhatsApp: I will be late tonight",
              "verifyGoal": "WhatsApp message sent to Mom after approval.",
              "reasoning": "Outbound message requires user verification first.",
              "decisions": [
                {
                  "route": "ANDROID_CONTROL",
                  "intent": "Send WhatsApp message to Mom saying I will be late tonight",
                  "androidGoal": "Open WhatsApp, select Mom, type I will be late tonight, and send"
                }
              ]
            }
        """.trimIndent()

        val sendParsed = VyomApiIntentRouter.parseRoutingJson(sendSafetyJson)
        assertNotNull(sendParsed)
        assertTrue(sendParsed!!.requiresSendConfirmation)
        assertEquals("VERIFY · SEND", sendParsed.toThinkingBadge())
        assertTrue(
            sendParsed.normalizedConfirmationPrompt("mummy ko whatsapp pe bata do late aaunga")
                .contains("Can I send?", ignoreCase = true),
        )
    }

    @Test
    fun fallbackClassify_handlesUnseenAndHinglishRequestsDynamically() {
        val hinglishDeep = VyomApiIntentRouter.fallbackClassify(
            "bhai python mein merge sort samjha do",
            pcOnline = false,
        )
        assertEquals(ApiRouteDecisionType.BROWSING, hinglishDeep.primaryRoute)
        assertEquals(ThinkingDepth.DEEP, hinglishDeep.thinkingDepth)

        val hinglishSend = VyomApiIntentRouter.fallbackClassify(
            "mummy ko whatsapp pe bata do late aaunga",
            pcOnline = false,
        )
        assertTrue(hinglishSend.requiresSendConfirmation)
        assertTrue(hinglishSend.confirmationPrompt.contains("Can I send?", ignoreCase = true))

        val hinglishMemory = VyomApiIntentRouter.fallbackClassify(
            "meri kal wali meeting yaad hai kya",
            pcOnline = false,
        )
        assertEquals(ApiRouteDecisionType.MEMORY_RECALL, hinglishMemory.primaryRoute)
        assertEquals("RECALL", hinglishMemory.decisions.first().memoryAction)

        val deepArchitecture = VyomApiIntentRouter.fallbackClassify(
            "design a scalable microservice architecture for payments",
            pcOnline = false,
        )
        assertEquals(ApiRouteDecisionType.BROWSING, deepArchitecture.primaryRoute)
        assertEquals(ThinkingDepth.DEEP, deepArchitecture.thinkingDepth)
        assertTrue(deepArchitecture.verifyGoal.isNotBlank())
    }

    @Test
    fun buildVerificationSummary_reportsTruthfulOutcomes() {
        val allOk = VyomApiIntentRouter.buildVerificationSummary(
            outcomes = listOf(
                "PC: open chrome" to MultitaskOrchestrator.TaskExecutionResult(true, "Opened"),
                "Save memory" to MultitaskOrchestrator.TaskExecutionResult(true, "Saved"),
            ),
            verifyGoal = "Chrome open on PC and note saved",
        )
        assertTrue(allOk.contains("all 2 steps completed", ignoreCase = true))
        assertTrue(allOk.contains("Chrome open on PC", ignoreCase = true))

        val partial = VyomApiIntentRouter.buildVerificationSummary(
            outcomes = listOf(
                "PC: open chrome" to MultitaskOrchestrator.TaskExecutionResult(false, "PC offline"),
                "Browse: weather" to MultitaskOrchestrator.TaskExecutionResult(true, "28C Sunny"),
            ),
        )
        assertTrue(partial.contains("1/2 steps succeeded", ignoreCase = true))
        assertTrue(partial.contains("PC offline", ignoreCase = true))

        val allFailed = VyomApiIntentRouter.buildVerificationSummary(
            outcomes = listOf(
                "PC: lock" to MultitaskOrchestrator.TaskExecutionResult(false, "Offline"),
            ),
        )
        assertTrue(allFailed.contains("Verification failed", ignoreCase = true))
        assertTrue(allFailed.contains("Offline", ignoreCase = true))
    }

    @Test
    fun outboundEmailConfirmYes_doesNotAskVerifySendTwice() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.voice.VoiceEngineViewModel(app)

        vm.submitTextQuery("send an email to john@example.com saying hello")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNotNull(vm.uiState.value.pendingSendConfirmationPrompt)
        assertEquals("VERIFY · SEND", vm.uiState.value.lastRouteBadge)

        vm.submitTextQuery("yes")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(null, vm.uiState.value.pendingSendConfirmationPrompt)
    }
}
