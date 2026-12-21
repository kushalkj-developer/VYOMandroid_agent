package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AirGestureEvent
import com.example.accessibility.AirHandMode
import com.example.accessibility.AirHandMouseConfig
import com.example.accessibility.AirHandMouseTracker
import com.example.accessibility.HandLandmarkPoint
import com.example.accessibility.HandLandmarkerModelManager
import com.example.accessibility.PinchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AirHandMouseTest {

    private fun makeOpenHand(
        palmX: Float = 0.50f,
        palmY: Float = 0.50f,
        thumbTip: HandLandmarkPoint = HandLandmarkPoint(palmX - 0.18f, palmY),
        indexTip: HandLandmarkPoint = HandLandmarkPoint(palmX - 0.08f, palmY - 0.20f),
        middleTip: HandLandmarkPoint = HandLandmarkPoint(palmX, palmY - 0.22f),
        ringTip: HandLandmarkPoint = HandLandmarkPoint(palmX + 0.08f, palmY - 0.20f),
        pinkyTip: HandLandmarkPoint = HandLandmarkPoint(palmX + 0.16f, palmY - 0.16f),
    ): List<HandLandmarkPoint> {
        val pts = MutableList(21) { HandLandmarkPoint(palmX, palmY + 0.18f) }
        pts[AirHandMouseTracker.LANDMARK_WRIST] = HandLandmarkPoint(palmX, palmY + 0.22f)
        pts[AirHandMouseTracker.LANDMARK_THUMB_TIP] = thumbTip
        pts[AirHandMouseTracker.LANDMARK_INDEX_PIP] = HandLandmarkPoint(indexTip.x, palmY - 0.05f)
        pts[AirHandMouseTracker.LANDMARK_INDEX_TIP] = indexTip
        pts[AirHandMouseTracker.LANDMARK_PALM_CENTER] = HandLandmarkPoint(palmX, palmY)
        pts[AirHandMouseTracker.LANDMARK_MIDDLE_PIP] = HandLandmarkPoint(middleTip.x, palmY - 0.06f)
        pts[AirHandMouseTracker.LANDMARK_MIDDLE_TIP] = middleTip
        pts[AirHandMouseTracker.LANDMARK_RING_PIP] = HandLandmarkPoint(ringTip.x, palmY - 0.05f)
        pts[AirHandMouseTracker.LANDMARK_RING_TIP] = ringTip
        pts[AirHandMouseTracker.LANDMARK_PINKY_PIP] = HandLandmarkPoint(pinkyTip.x, palmY - 0.03f)
        pts[AirHandMouseTracker.LANDMARK_PINKY_TIP] = pinkyTip
        return pts
    }

    @Test
    fun `palm center mirrors horizontally and clamps to 0_18 margin`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(margin = 0.18f, emaAlpha = 0.20f, deadzoneDp = 4f)

        val rightEdge = tracker.processLandmarks(
            palmX = 0.18f,
            palmY = 0.50f,
            indexTipX = 0.4f,
            indexTipY = 0.3f,
            thumbTipX = 0.7f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = 2f,
            config = config,
            timestampMs = 100L,
        )
        assertEquals(1000f, rightEdge.cursorX, 0.5f)
        assertEquals(1000f, rightEdge.cursorY, 0.5f)
        assertTrue(rightEdge.shouldMoveCursor)

        tracker.reset()
        val topLeft = tracker.processLandmarks(
            palmX = 0.90f,
            palmY = 0.10f,
            indexTipX = 0.4f,
            indexTipY = 0.3f,
            thumbTipX = 0.7f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = 2f,
            config = config,
            timestampMs = 100L,
        )
        assertEquals(0f, topLeft.cursorX, 0.5f)
        assertEquals(0f, topLeft.cursorY, 0.5f)
    }

    @Test
    fun `ema smoothing and 4dp deadzone suppress tiny hand jitter`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(margin = 0.18f, emaAlpha = 0.20f, deadzoneDp = 4f)
        val density = 2f

        val initial = tracker.processLandmarks(
            palmX = 0.5f,
            palmY = 0.5f,
            indexTipX = 0.4f,
            indexTipY = 0.3f,
            thumbTipX = 0.6f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = density,
            config = config,
            timestampMs = 100L,
        )
        assertTrue(initial.shouldMoveCursor)
        assertEquals(500f, initial.cursorX, 0.1f)

        val jitter = tracker.processLandmarks(
            palmX = 0.495f,
            palmY = 0.501f,
            indexTipX = 0.4f,
            indexTipY = 0.3f,
            thumbTipX = 0.6f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = density,
            config = config,
            timestampMs = 130L,
        )
        assertFalse(jitter.shouldMoveCursor)
        assertEquals(500f, jitter.cursorX, 0.1f)

        val realMove = tracker.processLandmarks(
            palmX = 0.18f,
            palmY = 0.50f,
            indexTipX = 0.4f,
            indexTipY = 0.3f,
            thumbTipX = 0.6f,
            thumbTipY = 0.5f,
            screenWidth = 1000f,
            screenHeight = 2000f,
            density = density,
            config = config,
            timestampMs = 160L,
        )
        assertTrue(realMove.shouldMoveCursor)
        assertTrue(realMove.cursorX in 580f..620f)
    }

    @Test
    fun `pinch start freezes cursor enters PINCH_PENDING and quick release fires TAP at startCursor`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(pinchThreshold = 0.055f)

        // Start at palm (0.5, 0.5) -> screen (540, 1100)
        val init = tracker.processLandmarks(
            0.50f, 0.50f, 0.40f, 0.30f, 0.55f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1000L,
        )
        assertEquals(540f, init.cursorX, 1f)
        assertEquals(1100f, init.cursorY, 1f)

        // Pinch starts at t=1050 (dist = 0.02 < 0.055) -> PINCH_PENDING, cursor frozen
        val down = tracker.processLandmarks(
            0.50f, 0.50f, 0.50f, 0.50f, 0.52f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1050L,
        )
        assertTrue(down.isPinched)
        assertEquals(PinchState.PINCH_PENDING, down.pinchState)
        assertNull(down.gestureEvent)

        // Slight wiggle inside hysteresis (dist = 0.068 <= releaseThreshold 0.0715) and tiny palm jitter (< 0.032f)
        val hold = tracker.processLandmarks(
            0.51f, 0.51f, 0.50f, 0.50f, 0.568f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1200L,
        )
        assertTrue(hold.isPinched)
        assertFalse(hold.shouldMoveCursor)
        assertEquals(540f, hold.cursorX, 1f)
        assertEquals(PinchState.PINCH_PENDING, hold.pinchState)

        // Release at t=1300 (elapsed 250ms < 500ms, dist 0.12 > 0.0715) -> fires TAP at startCursor (540, 1100)
        val tapRelease = tracker.processLandmarks(
            0.51f, 0.51f, 0.50f, 0.50f, 0.62f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1300L,
        )
        assertFalse(tapRelease.isPinched)
        assertEquals(PinchState.IDLE, tapRelease.pinchState)
        val tap = tapRelease.gestureEvent as? AirGestureEvent.Tap
        assertTrue(tap != null)
        assertEquals(540f, tap!!.x, 1f)
        assertEquals(1100f, tap.y, 1f)
        assertEquals("TAP", tap.badgeLabel)
    }

    @Test
    fun `steady pinch held over 600ms fires HOLD once and skips TAP on release`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig()

        tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1000L, config)

        val pinched = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.42f, 0.50f),
            indexTip = HandLandmarkPoint(0.43f, 0.50f),
        )
        val down = tracker.processHandLandmarks(pinched, 1080f, 2200f, 2f, 1100L, config)
        assertEquals(PinchState.PINCH_PENDING, down.pinchState)

        // At 1750ms (650ms > 600ms) -> fires LongPress and moves to LONG_PRESSED
        val held = tracker.processHandLandmarks(pinched, 1080f, 2200f, 2f, 1750L, config)
        assertEquals(PinchState.LONG_PRESSED, held.pinchState)
        assertEquals(AirHandMode.LONG_PRESSED, held.mode)
        assertTrue(held.gestureEvent is AirGestureEvent.LongPress)
        assertEquals("HOLD", held.gestureEvent?.badgeLabel)

        // Continuing to hold does not re-fire
        val stillHeld = tracker.processHandLandmarks(pinched, 1080f, 2200f, 2f, 2000L, config)
        assertNull(stillHeld.gestureEvent)

        // Releasing from LONG_PRESSED returns to IDLE without firing TAP
        val released = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 2100L, config)
        assertEquals(PinchState.IDLE, released.pinchState)
        assertNull(released.gestureEvent)
    }

    @Test
    fun `pinch and drag enters DRAGGING with GRAB and fires chunked 4-way swipes with 320ms cooldown`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig()

        fun pinchedAt(palmX: Float, palmY: Float) = makeOpenHand(
            palmX = palmX,
            palmY = palmY,
            thumbTip = HandLandmarkPoint(palmX - 0.05f, palmY - 0.02f),
            indexTip = HandLandmarkPoint(palmX - 0.04f, palmY - 0.02f),
        )

        tracker.processHandLandmarks(makeOpenHand(palmX = 0.50f, palmY = 0.55f), 1080f, 2200f, 2f, 1000L, config)

        // Pinch start at anchor (mirrored X = 0.50, Y = 0.55)
        val pending = tracker.processHandLandmarks(pinchedAt(0.50f, 0.55f), 1080f, 2200f, 2f, 1100L, config)
        assertEquals(PinchState.PINCH_PENDING, pending.pinchState)

        // Move > 0.032f drag slop -> transitions immediately to DRAGGING & emits GRAB
        val grabbed = tracker.processHandLandmarks(pinchedAt(0.50f, 0.51f), 1080f, 2200f, 2f, 1150L, config)
        assertEquals(PinchState.DRAGGING, grabbed.pinchState)
        assertEquals(AirHandMode.DRAGGING, grabbed.mode)
        assertFalse(grabbed.shouldMoveCursor)
        assertEquals(AirGestureEvent.Grab, grabbed.gestureEvent)
        assertEquals("GRAB", grabbed.gestureEvent?.badgeLabel)

        // Pull hand UP past -0.060f from anchor (0.55 -> 0.48, dy = -0.07) -> ScrollDown (natural)
        val pullUp = tracker.processHandLandmarks(pinchedAt(0.50f, 0.48f), 1080f, 2200f, 2f, 1200L, config)
        assertEquals(AirGestureEvent.ScrollDown, pullUp.gestureEvent)
        assertEquals("SCROLL ↓", pullUp.gestureEvent?.badgeLabel)

        // Inside 320ms cooldown (1200 + 200 = 1400), another pull does NOT fire
        val cooldownBlocked = tracker.processHandLandmarks(pinchedAt(0.50f, 0.38f), 1080f, 2200f, 2f, 1400L, config)
        assertNull(cooldownBlocked.gestureEvent)

        // After 320ms cooldown (1200 + 350 = 1550), pull hand DOWN from reset anchor (0.48 -> 0.56, dy = +0.08) -> ScrollUp
        val pullDown = tracker.processHandLandmarks(pinchedAt(0.50f, 0.56f), 1080f, 2200f, 2f, 1550L, config)
        assertEquals(AirGestureEvent.ScrollUp, pullDown.gestureEvent)
        assertEquals("SCROLL ↑", pullDown.gestureEvent?.badgeLabel)

        // After cooldown (1900ms), pull hand LEFT (mirrored X decreases -> camera X increases 0.50 -> 0.60, dx = -0.10 < -0.080f) -> SwipeLeft
        val pullLeft = tracker.processHandLandmarks(pinchedAt(0.60f, 0.56f), 1080f, 2200f, 2f, 1900L, config)
        assertEquals(AirGestureEvent.SwipeLeft, pullLeft.gestureEvent)
        assertEquals("SWIPE ←", pullLeft.gestureEvent?.badgeLabel)

        // After cooldown (2250ms), pull hand RIGHT (mirrored X increases -> camera X decreases 0.60 -> 0.50, dx = +0.10 > 0.080f) -> SwipeRight
        val pullRight = tracker.processHandLandmarks(pinchedAt(0.50f, 0.56f), 1080f, 2200f, 2f, 2250L, config)
        assertEquals(AirGestureEvent.SwipeRight, pullRight.gestureEvent)
        assertEquals("SWIPE →", pullRight.gestureEvent?.badgeLabel)

        // Releasing from DRAGGING resets to IDLE without firing TAP
        val release = tracker.processHandLandmarks(makeOpenHand(palmX = 0.50f, palmY = 0.56f), 1080f, 2200f, 2f, 2300L, config)
        assertEquals(PinchState.IDLE, release.pinchState)
        assertNull(release.gestureEvent)
    }

    @Test
    fun `invertScrollDirection flag flips vertical pinch drag scroll polarity`() {
        val tracker = AirHandMouseTracker()
        val invertedConfig = AirHandMouseConfig(invertScrollDirection = true)

        fun pinchedAt(palmY: Float) = makeOpenHand(
            palmX = 0.50f,
            palmY = palmY,
            thumbTip = HandLandmarkPoint(0.45f, palmY - 0.02f),
            indexTip = HandLandmarkPoint(0.46f, palmY - 0.02f),
        )

        tracker.processHandLandmarks(makeOpenHand(palmY = 0.55f), 1080f, 2200f, 2f, 1000L, invertedConfig)
        tracker.processHandLandmarks(pinchedAt(0.55f), 1080f, 2200f, 2f, 1050L, invertedConfig)
        tracker.processHandLandmarks(pinchedAt(0.51f), 1080f, 2200f, 2f, 1100L, invertedConfig) // GRAB

        // Pull hand UP with invertScrollDirection=true -> ScrollUp
        val pullUp = tracker.processHandLandmarks(pinchedAt(0.47f), 1080f, 2200f, 2f, 1150L, invertedConfig)
        assertEquals(AirGestureEvent.ScrollUp, pullUp.gestureEvent)
    }

    @Test
    fun `middle pinch fires back, ring pinch fires recents, and independent closed fist 750ms fires home`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig()

        tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1000L, config)

        // Middle + Thumb quick pinch -> BACK
        val middlePinch = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.50f, 0.48f),
            middleTip = HandLandmarkPoint(0.51f, 0.49f),
        )
        tracker.processHandLandmarks(middlePinch, 1080f, 2200f, 2f, 1100L, config)
        val middleRelease = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1250L, config)
        assertEquals(AirGestureEvent.Back, middleRelease.gestureEvent)

        // Wait cooldown, then Ring + Thumb quick pinch -> RECENTS
        val ringPinch = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.58f, 0.48f),
            ringTip = HandLandmarkPoint(0.59f, 0.49f),
        )
        tracker.processHandLandmarks(ringPinch, 1080f, 2200f, 2f, 1900L, config)
        val ringRelease = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 2050L, config)
        assertEquals(AirGestureEvent.Recents, ringRelease.gestureEvent)

        // Fingers curled BUT thumb NOT tucked (dist(4,9) > handSize*0.55) -> does NOT trigger FIST_HOLDING
        val fistThumbOut = makeOpenHand(
            palmX = 0.50f,
            palmY = 0.50f,
            thumbTip = HandLandmarkPoint(0.30f, 0.50f), // dist(4,9)=0.20 > 0.22*0.55 (0.121)
            indexTip = HandLandmarkPoint(0.42f, 0.54f),
            middleTip = HandLandmarkPoint(0.50f, 0.55f),
            ringTip = HandLandmarkPoint(0.58f, 0.54f),
            pinkyTip = HandLandmarkPoint(0.66f, 0.53f),
        )
        val notFist = tracker.processHandLandmarks(fistThumbOut, 1080f, 2200f, 2f, 2600L, config)
        assertEquals(AirHandMode.CURSOR, notFist.mode)

        // True Closed Fist: all 4 fingertips curled closer to wrist (0) than PIP*1.15 AND thumb tucked near palm (9)
        val closedFist = makeOpenHand(
            palmX = 0.50f,
            palmY = 0.50f,
            thumbTip = HandLandmarkPoint(0.50f, 0.56f), // dist(4,9)=0.06 <= 0.121
            indexTip = HandLandmarkPoint(0.42f, 0.58f),
            middleTip = HandLandmarkPoint(0.50f, 0.59f),
            ringTip = HandLandmarkPoint(0.58f, 0.58f),
            pinkyTip = HandLandmarkPoint(0.66f, 0.57f),
        )
        val fistStart = tracker.processHandLandmarks(closedFist, 1080f, 2200f, 2f, 3000L, config)
        assertEquals(AirHandMode.FIST_HOLDING, fistStart.mode)
        assertNull(fistStart.gestureEvent)

        // 700ms is not yet 750ms -> should still be holding without firing
        val fistAt700 = tracker.processHandLandmarks(closedFist, 1080f, 2200f, 2f, 3700L, config)
        assertNull(fistAt700.gestureEvent)

        // At 750ms -> fires HOME
        val fistAt750 = tracker.processHandLandmarks(closedFist, 1080f, 2200f, 2f, 3750L, config)
        assertEquals(AirGestureEvent.Home, fistAt750.gestureEvent)
    }

    @Test
    fun `disabling extra gestures keeps TAP and HOLD while disabling DRAGGING scroll back recents and home`() {
        val tracker = AirHandMouseTracker()
        val basicOnlyConfig = AirHandMouseConfig(extraGesturesEnabled = false)

        tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1000L, basicOnlyConfig)

        // Middle pinch ignored
        val middlePinch = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.50f, 0.48f),
            middleTip = HandLandmarkPoint(0.51f, 0.49f),
        )
        tracker.processHandLandmarks(middlePinch, 1080f, 2200f, 2f, 1100L, basicOnlyConfig)
        val middleRelease = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1200L, basicOnlyConfig)
        assertNull(middleRelease.gestureEvent)

        // Index pinch + palm movement does NOT enter DRAGGING when extra gestures are OFF
        fun pinchedAt(palmY: Float) = makeOpenHand(
            palmX = 0.50f,
            palmY = palmY,
            thumbTip = HandLandmarkPoint(0.45f, palmY - 0.02f),
            indexTip = HandLandmarkPoint(0.46f, palmY - 0.02f),
        )
        tracker.processHandLandmarks(pinchedAt(0.50f), 1080f, 2200f, 2f, 1500L, basicOnlyConfig)
        val movedWhilePinched = tracker.processHandLandmarks(pinchedAt(0.35f), 1080f, 2200f, 2f, 1650L, basicOnlyConfig)
        assertEquals(PinchState.PINCH_PENDING, movedWhilePinched.pinchState)
        assertNull(movedWhilePinched.gestureEvent)

        // Quick release (< 500ms) still fires TAP
        val indexRelease = tracker.processHandLandmarks(makeOpenHand(palmY = 0.35f), 1080f, 2200f, 2f, 1750L, basicOnlyConfig)
        assertTrue(indexRelease.gestureEvent is AirGestureEvent.Tap)

        // Steady pinch > 600ms still fires HOLD (LongPress) even with extra gestures OFF
        tracker.processHandLandmarks(pinchedAt(0.50f), 1080f, 2200f, 2f, 2200L, basicOnlyConfig)
        val longHold = tracker.processHandLandmarks(pinchedAt(0.50f), 1080f, 2200f, 2f, 2850L, basicOnlyConfig)
        assertTrue(longHold.gestureEvent is AirGestureEvent.LongPress)
    }

    @Test
    fun `model manager rejects empty or partial files and accepts cached valid model`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = HandLandmarkerModelManager.modelFile(context)
        if (target.exists()) target.delete()

        assertFalse(HandLandmarkerModelManager.isModelReady(context))

        FileOutputStream(target).use { it.write(ByteArray(100_000)) }
        assertFalse(HandLandmarkerModelManager.isModelReady(context))

        FileOutputStream(target).use { it.write(ByteArray(1_200_000)) }
        assertTrue(HandLandmarkerModelManager.isModelReady(context))
        target.delete()
    }
}
