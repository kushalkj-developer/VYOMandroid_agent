package com.example

import com.example.accessibility.AgentCursorController
import com.example.accessibility.CursorPermissionOverlayWindow
import com.example.agent.AgentActionExecResult
import com.example.agent.AgentEnvironmentAdapter
import com.example.agent.AgentMissionStatus
import com.example.agent.AgentObservationNode
import com.example.agent.AgentObservationSnapshot
import com.example.agent.AgentPcDelegateResult
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentRunConfig
import com.example.agent.UniversalVisionAgentEngine
import com.example.voice.PermissionVoicePolicy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PermissionAndCursorButtonSpecTest {

    @After
    fun tearDown() {
        AgentCursorController.clearPermissionPrompt()
        AgentCursorController.setAgentCursorPinned(false)
        UniversalVisionAgentEngine.clearCompletedState()
    }

    @Test
    fun `PermissionVoicePolicy classifies allow, permit, Hinglish, and deny replies accurately`() {
        val allowedSamples = listOf(
            "yes",
            "Yes!",
            "yeah",
            "yep",
            "ok",
            "okay",
            "allow",
            "allow it",
            "permit",
            "permit it",
            "permitted",
            "grant permission",
            "accept",
            "approve",
            "confirm",
            "proceed",
            "go ahead",
            "do it",
            "yes permit",
            "hey vyom allow it",
            "vyom yes please",
            "ha",
            "haan",
            "kar do",
            "bhej do",
            "open play store",
            "yes you can proceed",
        )
        for (sample in allowedSamples) {
            assertTrue("Expected ALLOW for '$sample'", PermissionVoicePolicy.isAllowUtterance(sample))
            assertFalse("Expected NOT DENY for '$sample'", PermissionVoicePolicy.isDenyUtterance(sample))
        }

        val deniedSamples = listOf(
            "no",
            "nope",
            "deny",
            "reject",
            "cancel",
            "stop",
            "abort",
            "don't",
            "dont allow",
            "do not send",
            "never mind",
            "nahi",
            "mat karo",
            "vyom no cancel",
        )
        for (sample in deniedSamples) {
            assertTrue("Expected DENY for '$sample'", PermissionVoicePolicy.isDenyUtterance(sample))
            assertFalse("Expected NOT ALLOW for '$sample'", PermissionVoicePolicy.isAllowUtterance(sample))
        }

        val neutralSamples = listOf(
            "",
            "what is the weather",
            "open youtube",
            "search cats",
            "tell me a joke",
        )
        for (sample in neutralSamples) {
            assertFalse("Expected neutral (not allow) for '$sample'", PermissionVoicePolicy.isAllowUtterance(sample))
            assertFalse("Expected neutral (not deny) for '$sample'", PermissionVoicePolicy.isDenyUtterance(sample))
        }
    }

    @Test
    fun `AgentCursorController permission prompt auto-shows reticle, resists hide, and resolves once`() {
        AgentCursorController.updateScreenBounds(1080, 2200)
        val allowCount = AtomicInteger(0)
        val denyCount = AtomicInteger(0)

        AgentCursorController.showPermissionPrompt(
            id = "perm_test_1",
            title = "PERMIT?",
            allowLabel = "YES",
            denyLabel = "NO",
            onAllow = { allowCount.incrementAndGet() },
            onDeny = { denyCount.incrementAndGet() },
        )

        val shown = AgentCursorController.state.value
        assertTrue(shown.isReticleVisible)
        assertTrue(shown.isAlertTone)
        assertNotNull(shown.permissionPrompt)
        assertEquals("YES", shown.permissionPrompt?.allowLabel)
        assertEquals("NO", shown.permissionPrompt?.denyLabel)
        assertEquals("PERMIT?", shown.permissionPrompt?.title)

        // Cannot auto-hide or unpin away while waiting for permission
        AgentCursorController.hideReticleOnly()
        AgentCursorController.setAgentCursorPinned(false)
        assertTrue(AgentCursorController.state.value.isReticleVisible)
        assertNotNull(AgentCursorController.state.value.permissionPrompt)

        // Clearing with non-matching id must leave active prompt intact
        AgentCursorController.clearPermissionPrompt("wrong_id")
        assertNotNull(AgentCursorController.state.value.permissionPrompt)

        // Resolve YES fires callback exactly once and clears prompt + reticle
        assertTrue(AgentCursorController.resolvePermission(allowed = true))
        assertEquals(1, allowCount.get())
        assertEquals(0, denyCount.get())
        assertNull(AgentCursorController.state.value.permissionPrompt)
        assertFalse(AgentCursorController.state.value.isReticleVisible)

        // Second resolve is a no-op
        assertFalse(AgentCursorController.resolvePermission(allowed = true))
        assertEquals(1, allowCount.get())

        // Deny flow fires deny callback once
        AgentCursorController.showPermissionPrompt(
            id = "perm_test_2",
            title = "SEND?",
            onAllow = { allowCount.incrementAndGet() },
            onDeny = { denyCount.incrementAndGet() },
        )
        assertTrue(AgentCursorController.resolvePermission(allowed = false))
        assertEquals(1, allowCount.get())
        assertEquals(1, denyCount.get())
        assertNull(AgentCursorController.state.value.permissionPrompt)
    }

    @Test
    fun `computePermissionBoxAnchor anchors above cursor, flips below near top, and clamps horizontally`() {
        val above = AgentCursorController.computePermissionBoxAnchor(
            cursorX = 540f,
            cursorY = 1200f,
            boxWidthPx = 400,
            boxHeightPx = 120,
            screenWidthPx = 1080,
            screenHeightPx = 2200,
            density = 2f,
        )
        assertTrue(above.placedAbove)
        assertTrue(above.boxTop + 120 < 1200)
        assertEquals((above.boxTop + 120).toFloat(), above.connectorEndY, 0.01f)
        assertEquals(540f, above.connectorStartX, 0.01f)

        val flippedBelow = AgentCursorController.computePermissionBoxAnchor(
            cursorX = 540f,
            cursorY = 80f,
            boxWidthPx = 400,
            boxHeightPx = 120,
            screenWidthPx = 1080,
            screenHeightPx = 2200,
            density = 2f,
        )
        assertFalse(flippedBelow.placedAbove)
        assertTrue(flippedBelow.boxTop > 80)
        assertEquals(flippedBelow.boxTop.toFloat(), flippedBelow.connectorEndY, 0.01f)

        val clampedLeft = AgentCursorController.computePermissionBoxAnchor(
            cursorX = 20f,
            cursorY = 1000f,
            boxWidthPx = 400,
            boxHeightPx = 120,
            screenWidthPx = 1080,
            screenHeightPx = 2200,
            density = 2f,
        )
        assertEquals(16, clampedLeft.boxLeft)

        val clampedRight = AgentCursorController.computePermissionBoxAnchor(
            cursorX = 2550f,
            cursorY = 900f,
            boxWidthPx = 420,
            boxHeightPx = 120,
            screenWidthPx = 2560,
            screenHeightPx = 1600,
            density = 2f,
        )
        assertEquals(2560 - 420 - 16, clampedRight.boxLeft)
    }

    @Test
    fun `UniversalVisionAgentEngine publishes AWAITING_CONFIRMATION before speaking prompt`() = runTest {
        var statusDuringSpeak: AgentMissionStatus? = null
        var stepIdx = 0
        val adapter = object : AgentEnvironmentAdapter {
            override suspend fun observe(): AgentObservationSnapshot = AgentObservationSnapshot(
                packageName = "com.example.shop",
                screenWidth = 1080,
                screenHeight = 2200,
                nodes = listOf(
                    AgentObservationNode(
                        id = "pay_btn",
                        label = "Pay now",
                        className = "android.widget.Button",
                        centerX = 500,
                        centerY = 570,
                        clickable = true,
                    ),
                ),
            )

            override suspend fun executeAction(
                step: AgentPlannedStep,
                obs: AgentObservationSnapshot,
            ): AgentActionExecResult = AgentActionExecResult(true, "Tapped")

            override suspend fun planNextStep(
                prompt: String,
                obs: AgentObservationSnapshot,
            ): String {
                stepIdx++
                return if (stepIdx == 1) {
                    """{"action":"tap_node","node_id":"pay_btn","target_label":"Pay now","reasoning":"Proceed to payment","badge":"PAY"}"""
                } else {
                    """{"action":"done","message_to_user":"Finished"}"""
                }
            }

            override suspend fun delegateToPc(pcAction: String, pcParamsJson: String): AgentPcDelegateResult =
                AgentPcDelegateResult(false, "Unused")

            override fun isAbortRequested(): Boolean = false

            override fun resetAbort() = Unit

            override fun onSpeakProgress(message: String) {
                if (message.contains("permission", ignoreCase = true) ||
                    message.contains("proceed", ignoreCase = true) ||
                    message.contains("confirm", ignoreCase = true) ||
                    message.contains("allow", ignoreCase = true) ||
                    message.contains("pay", ignoreCase = true)
                ) {
                    statusDuringSpeak = UniversalVisionAgentEngine.state.value.status
                }
            }
        }

        val finalState = UniversalVisionAgentEngine.runMission(
            goal = "Pay the order",
            config = AgentRunConfig(maxSteps = 4, stepDelayMs = 0L, confirmHighRisk = true),
            adapter = adapter,
            awaitUserConfirmation = { false },
        )

        assertEquals(AgentMissionStatus.AWAITING_CONFIRMATION, statusDuringSpeak)
        assertEquals(AgentMissionStatus.ABORTED, finalState.status)
        assertEquals("cursor_permission_allow_button", CursorPermissionOverlayWindow.TAG_ALLOW_BUTTON)
        assertEquals("cursor_permission_deny_button", CursorPermissionOverlayWindow.TAG_DENY_BUTTON)
    }

    @Test
    fun `CursorPermissionOverlayWindow stays visible in background even while Air Hand Mouse is active`() {
        val prompt = com.example.accessibility.CursorPermissionPrompt(
            id = "perm_air_mouse_1",
            title = "ALLOW SEND?",
            allowLabel = "ALLOW",
            denyLabel = "CANCEL",
        )
        AgentCursorController.updateAirMouseOwnership(true)
        try {
            assertTrue(
                CursorPermissionOverlayWindow.shouldShowOverlay(
                    prompt = prompt,
                    vyomInForeground = false,
                ),
            )
            assertFalse(
                CursorPermissionOverlayWindow.shouldShowOverlay(
                    prompt = prompt,
                    vyomInForeground = true,
                ),
            )
            assertFalse(
                CursorPermissionOverlayWindow.shouldShowOverlay(
                    prompt = null,
                    vyomInForeground = false,
                ),
            )
        } finally {
            AgentCursorController.updateAirMouseOwnership(false)
        }
    }

    @Test
    fun `allowing cursor permission prompt auto-stops active mic listener`() {
        var micStoppedCount = 0
        var allowFired = false
        val micStopper: () -> Unit = { micStoppedCount++ }
        AgentCursorController.registerPermissionAllowMicStopListener(micStopper)
        try {
            AgentCursorController.showPermissionPrompt(
                id = "perm_mic_deny_test",
                title = "ALLOW SEND?",
                onAllow = { allowFired = true },
                onDeny = {},
            )
            AgentCursorController.resolvePermission(allowed = false)
            assertEquals(0, micStoppedCount)

            AgentCursorController.showPermissionPrompt(
                id = "perm_mic_allow_test",
                title = "ALLOW SEND?",
                onAllow = { allowFired = true },
                onDeny = {},
            )
            AgentCursorController.resolvePermission(allowed = true)
            assertTrue(allowFired)
            assertEquals(1, micStoppedCount)
        } finally {
            AgentCursorController.unregisterPermissionAllowMicStopListener(micStopper)
        }
    }
}
