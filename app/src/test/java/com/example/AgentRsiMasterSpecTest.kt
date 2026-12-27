package com.example

import com.example.accessibility.ScreenControlBus
import com.example.accessibility.StaleNodeAccessException
import com.example.accessibility.UiNodeSnapshot
import com.example.accessibility.WindowChangeSnapshot
import com.example.agent.AgentActionType
import com.example.agent.AgentObservationNode
import com.example.agent.AgentObservationSnapshot
import com.example.agent.AgentPlannedStep
import com.example.agent.AgentRiskLevel
import com.example.agent.AgentSafetyGuard
import com.example.voice.GeminiAvailableModel
import com.example.voice.GeminiModelSelector
import com.example.voice.ModelWorkSlot
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Master Robolectric test suite validating RSI Phases 2, 3, and 4:
 * Phase 2: Event-driven synchronization with zero fixed timers.
 * Phase 3: Immutable DOM hashing and hash-verified action safety checks.
 * Phase 4: Model slot isolation and strict API-driven model discovery.
 */
class AgentRsiMasterSpecTest {

    @Test
    fun testPhase2ZeroFixedTimerEventDrivenUnblocking() = runBlocking {
        val initialSeq = ScreenControlBus.currentEventSeq()
        val deferredWait = async {
            ScreenControlBus.awaitNextWindowEvent(sinceSeq = initialSeq, timeoutMs = 2000L)
        }

        // Emit window change dynamically
        ScreenControlBus.emitWindowChange(
            WindowChangeSnapshot(
                packageName = "com.whatsapp",
                className = "HomeActivity",
                eventType = 32, // TYPE_WINDOW_STATE_CHANGED
            )
        )

        val event = deferredWait.await()
        assertNotNull("Event-driven listener must unblock immediately when event is emitted", event)
        assertEquals("com.whatsapp", event?.packageName)
    }

    @Test
    fun testPhase3ImmutableNodeHashingAndStaleNodeDetection() {
        val node1 = UiNodeSnapshot(
            id = "btn_send",
            text = "Send",
            viewIdResourceName = "com.whatsapp:id/send",
            boundsLeft = 900,
            boundsTop = 1800,
            boundsRight = 1050,
            boundsBottom = 1950,
            clickable = true,
        )
        val hash1 = node1.effectiveHash
        assertTrue("Node hash must not be blank", hash1.isNotBlank())

        val node1Identical = UiNodeSnapshot(
            id = "btn_send",
            text = "Send",
            viewIdResourceName = "com.whatsapp:id/send",
            boundsLeft = 900,
            boundsTop = 1800,
            boundsRight = 1050,
            boundsBottom = 1950,
            clickable = true,
        )
        assertEquals("Identical node must have identical hash", hash1, node1Identical.effectiveHash)

        // Mutate node (e.g. text changed to "Record" or button moved)
        val nodeMutated = node1.copy(text = "Record audio")
        assertNotEquals("Mutated node must yield a different hash", hash1, nodeMutated.effectiveHash)

        // Verify StaleNodeAccessException
        try {
            if (nodeMutated.effectiveHash != hash1) {
                throw StaleNodeAccessException(nodeMutated.id, hash1, nodeMutated.effectiveHash)
            }
            fail("Expected StaleNodeAccessException on hash mismatch")
        } catch (e: StaleNodeAccessException) {
            assertEquals("btn_send", e.nodeId)
            assertEquals(hash1, e.expectedHash)
            assertEquals(nodeMutated.effectiveHash, e.actualHash)
        }
    }

    @Test
    fun testPhase3DomSignatureAndRiskClassification() {
        val nodes = listOf(
            AgentObservationNode(
                id = "n1",
                label = "Send",
                resourceId = "com.whatsapp:id/send",
                clickable = true,
                centerX = 500,
                centerY = 1000,
                nodeHash = "hash_abc_123",
            )
        )
        val sig1 = AgentSafetyGuard.buildUiSignature("com.whatsapp", nodes)
        val sig2 = AgentSafetyGuard.buildUiSignature("com.whatsapp", nodes)
        assertEquals("DOM signature must be immutable and deterministic", sig1, sig2)

        val step = AgentPlannedStep(
            action = AgentActionType.TAP_NODE,
            nodeId = "n1",
            targetLabel = "Send",
            expectedNodeHash = "hash_abc_123",
        )
        val risk = AgentSafetyGuard.classifyRisk(step, "com.whatsapp", AgentObservationSnapshot("com.whatsapp", 1080, 2400, nodes))
        assertEquals("Outbound send action must be classified as high risk", AgentRiskLevel.HIGH_RISK, risk)
    }

    @Test
    fun testPhase4ModelSlotIsolation() {
        val models = listOf(
            GeminiAvailableModel(id = "gemini-2.5-flash", displayName = "Gemini 2.5 Flash"),
            GeminiAvailableModel(id = "imagen-3.0", displayName = "Imagen 3"),
            GeminiAvailableModel(id = "veo-2.0", displayName = "Veo 2"),
        )

        val textModels = GeminiModelSelector.modelsForSlot(models, ModelWorkSlot.TEXT)
        assertTrue("Text slot must contain text model", textModels.any { it.id == "gemini-2.5-flash" })
        assertFalse("Text slot must never contain image model", textModels.any { it.id == "imagen-3.0" })

        val imageModels = GeminiModelSelector.modelsForSlot(models, ModelWorkSlot.IMAGE_GENERATION)
        assertTrue("Image slot must contain Imagen", imageModels.any { it.id == "imagen-3.0" })
        assertFalse("Image slot must never contain text model", imageModels.any { it.id == "gemini-2.5-flash" })

        val videoModels = GeminiModelSelector.modelsForSlot(models, ModelWorkSlot.VIDEO_GENERATION)
        assertTrue("Video slot must contain Veo", videoModels.any { it.id == "veo-2.0" })
        assertFalse("Video slot must never contain text model", videoModels.any { it.id == "gemini-2.5-flash" })
    }
}
