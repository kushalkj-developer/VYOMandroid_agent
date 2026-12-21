package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AirHandMouseConfig
import com.example.accessibility.AirHandMouseTracker
import com.example.accessibility.HandLandmarkerModelManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AirHandMouseTest {

    @Test
    fun `palm center mirrors horizontally and clamps to 0_18 margin`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(margin = 0.18f, emaAlpha = 0.20f, deadzoneDp = 4f)

        // Raw palm center at x = 0.18 (hand moved to user's right in mirrored front cam) -> screen right edge
        val rightEdge = tracker.processLandmarks(
            palmX = 0.18f,
            palmY = 0.50f,
            indexTipX = 0.5f,
            indexTipY = 0.5f,
            thumbTipX = 0.7f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = 2f,
            config = config,
        )
        assertEquals(1000f, rightEdge.cursorX, 0.5f)
        assertEquals(1000f, rightEdge.cursorY, 0.5f)
        assertTrue(rightEdge.shouldMoveCursor)

        // Reset and verify x = 0.82 -> screen left edge (0f), y = 0.18 -> top edge (0f)
        tracker.reset()
        val topLeft = tracker.processLandmarks(
            palmX = 0.90f, // beyond margin
            palmY = 0.10f, // beyond margin
            indexTipX = 0.5f,
            indexTipY = 0.5f,
            thumbTipX = 0.7f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = 2f,
            config = config,
        )
        assertEquals(0f, topLeft.cursorX, 0.5f)
        assertEquals(0f, topLeft.cursorY, 0.5f)
    }

    @Test
    fun `ema smoothing and 4dp deadzone suppress tiny hand jitter`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(margin = 0.18f, emaAlpha = 0.20f, deadzoneDp = 4f)
        val density = 2f // 4dp = 8px

        // Initial lock at center (0.5, 0.5) -> (500f, 1000f)
        val initial = tracker.processLandmarks(
            palmX = 0.5f,
            palmY = 0.5f,
            indexTipX = 0.4f,
            indexTipY = 0.4f,
            thumbTipX = 0.6f,
            thumbTipY = 0.4f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = density,
            config = config,
        )
        assertTrue(initial.shouldMoveCursor)
        assertEquals(500f, initial.cursorX, 0.1f)

        // Tiny jitter: smoothed shift < 8px deadzone -> shouldMoveCursor = false
        val jitter = tracker.processLandmarks(
            palmX = 0.495f,
            palmY = 0.501f,
            indexTipX = 0.4f,
            indexTipY = 0.4f,
            thumbTipX = 0.6f,
            thumbTipY = 0.4f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = density,
            config = config,
        )
        assertFalse(jitter.shouldMoveCursor)
        assertEquals(500f, jitter.cursorX, 0.1f)

        // Real movement: palm moves left in camera (user's right, x = 0.18 -> target = 1000f)
        // With EMA alpha = 0.20f, cursor steps smoothly toward 1000f (~600f, not jumping to 1000f)
        val realMove = tracker.processLandmarks(
            palmX = 0.18f,
            palmY = 0.50f,
            indexTipX = 0.4f,
            indexTipY = 0.4f,
            thumbTipX = 0.6f,
            thumbTipY = 0.4f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = density,
            config = config,
        )
        assertTrue(realMove.shouldMoveCursor)
        assertTrue(realMove.cursorX in 580f..620f)
    }

    @Test
    fun `pinch triggers once below threshold and requires release hysteresis before retriggering`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(pinchThreshold = 0.055f, releaseHysteresisDelta = 0.020f)

        // 1. Fingers apart -> no pinch
        val open = tracker.processLandmarks(
            0.5f, 0.5f,
            indexTipX = 0.40f, indexTipY = 0.50f,
            thumbTipX = 0.52f, thumbTipY = 0.50f,
            screenWidth = 1080f, screenHeight = 2200f, density = 2f, config = config,
        )
        assertFalse(open.pinchTriggered)
        assertFalse(open.isPinched)

        // 2. Pinch below 0.055f -> fires once
        val pinched = tracker.processLandmarks(
            0.5f, 0.5f,
            indexTipX = 0.50f, indexTipY = 0.50f,
            thumbTipX = 0.53f, thumbTipY = 0.50f,
            screenWidth = 1080f, screenHeight = 2200f, density = 2f, config = config,
        )
        assertTrue(pinched.pinchTriggered)
        assertTrue(pinched.isPinched)

        // 3. Slight separation (0.060f, still below release 0.075f) -> stays pinched, does NOT retrigger
        val hoverHold = tracker.processLandmarks(
            0.5f, 0.5f,
            indexTipX = 0.50f, indexTipY = 0.50f,
            thumbTipX = 0.56f, thumbTipY = 0.50f,
            screenWidth = 1080f, screenHeight = 2200f, density = 2f, config = config,
        )
        assertFalse(hoverHold.pinchTriggered)
        assertTrue(hoverHold.isPinched)

        // 4. Full release (> 0.075f) -> resets isPinched
        val released = tracker.processLandmarks(
            0.5f, 0.5f,
            indexTipX = 0.50f, indexTipY = 0.50f,
            thumbTipX = 0.60f, thumbTipY = 0.50f,
            screenWidth = 1080f, screenHeight = 2200f, density = 2f, config = config,
        )
        assertFalse(released.pinchTriggered)
        assertFalse(released.isPinched)

        // 5. Pinch again -> triggers second click
        val secondPinch = tracker.processLandmarks(
            0.5f, 0.5f,
            indexTipX = 0.50f, indexTipY = 0.50f,
            thumbTipX = 0.52f, thumbTipY = 0.50f,
            screenWidth = 1080f, screenHeight = 2200f, density = 2f, config = config,
        )
        assertTrue(secondPinch.pinchTriggered)
        assertTrue(secondPinch.isPinched)
    }

    @Test
    fun `model manager rejects empty or partial files and accepts cached valid model`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = HandLandmarkerModelManager.modelFile(context)
        if (target.exists()) target.delete()

        assertFalse(HandLandmarkerModelManager.isModelReady(context))

        // Partial 100 KB file should be rejected
        FileOutputStream(target).use { it.write(ByteArray(100_000)) }
        assertFalse(HandLandmarkerModelManager.isModelReady(context))

        // Valid >1 MB model file is accepted
        FileOutputStream(target).use { it.write(ByteArray(1_200_000)) }
        assertTrue(HandLandmarkerModelManager.isModelReady(context))
        target.delete()
    }
}
