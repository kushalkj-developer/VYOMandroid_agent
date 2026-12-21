package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AirGestureEvent
import com.example.accessibility.AirHandMode
import com.example.accessibility.AirHandMouseConfig
import com.example.accessibility.AirHandMouseTracker
import com.example.accessibility.HandLandmarkPoint
import com.example.accessibility.HandLandmarkerModelManager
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
        thumbTip: HandLandmarkPoint = HandLandmarkPoint(0.32f, 0.50f),
        indexTip: HandLandmarkPoint = HandLandmarkPoint(0.42f, 0.30f),
        middleTip: HandLandmarkPoint = HandLandmarkPoint(0.50f, 0.28f),
        ringTip: HandLandmarkPoint = HandLandmarkPoint(0.58f, 0.30f),
        pinkyTip: HandLandmarkPoint = HandLandmarkPoint(0.66f, 0.34f),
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
    fun `quick index pinch fires tap within 450ms and respects cooldown`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig(pinchThreshold = 0.055f, releaseHysteresisDelta = 0.020f)

        // Open hand at t=1000
        tracker.processLandmarks(
            0.5f, 0.5f, 0.40f, 0.30f, 0.55f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1000L,
        )

        // Pinch down at t=1050 (does not fire until release or >550ms hold)
        val down = tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.52f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1050L,
        )
        assertTrue(down.isPinched)
        assertNull(down.gestureEvent)

        // Slight wiggle inside hysteresis at t=1150 -> still pinched
        val hold = tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.56f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1150L,
        )
        assertTrue(hold.isPinched)
        assertNull(hold.gestureEvent)

        // Release at t=1230 (180ms hold <= 450ms) -> fires TAP!
        val tapRelease = tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.62f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1230L,
        )
        assertFalse(tapRelease.isPinched)
        assertTrue(tapRelease.gestureEvent is AirGestureEvent.Tap)
        assertEquals("TAP", tapRelease.gestureEvent?.badgeLabel)

        // Immediate second pinch inside 550ms cooldown does NOT fire
        tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.52f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1350L,
        )
        val tooSoonRelease = tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.62f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1450L,
        )
        assertNull(tooSoonRelease.gestureEvent)

        // After cooldown (>1780ms), pinch tap works again
        tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.52f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 1900L,
        )
        val secondTap = tracker.processLandmarks(
            0.5f, 0.5f, 0.50f, 0.50f, 0.62f, 0.50f,
            1080f, 2200f, 2f, config, timestampMs = 2020L,
        )
        assertTrue(secondTap.gestureEvent is AirGestureEvent.Tap)
    }

    @Test
    fun `steady index pinch held over 550ms triggers long press without firing tap on release`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig()

        tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1000L, config)

        // Start pinch at t=1100
        val pinched = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.42f, 0.50f),
            indexTip = HandLandmarkPoint(0.43f, 0.50f),
        )
        tracker.processHandLandmarks(pinched, 1080f, 2200f, 2f, 1100L, config)

        // Hold steady until t=1700 (600ms > 550ms) -> fires LongPress
        val held = tracker.processHandLandmarks(pinched, 1080f, 2200f, 2f, 1700L, config)
        assertTrue(held.gestureEvent is AirGestureEvent.LongPress)
        assertEquals("HOLD", held.gestureEvent?.badgeLabel)

        // Release at t=1800 -> does NOT double-fire Tap
        val released = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 1800L, config)
        assertNull(released.gestureEvent)
    }

    @Test
    fun `two finger mode locks cursor and detects vertical scroll and horizontal swipe`() {
        val tracker = AirHandMouseTracker()
        val config = AirHandMouseConfig()

        fun twoFingerPose(palmX: Float, palmY: Float): List<HandLandmarkPoint> {
            val pts = makeOpenHand(
                palmX = palmX,
                palmY = palmY,
                thumbTip = HandLandmarkPoint(palmX - 0.16f, palmY + 0.08f),
                indexTip = HandLandmarkPoint(palmX - 0.05f, palmY - 0.22f),
                middleTip = HandLandmarkPoint(palmX + 0.04f, palmY - 0.24f),
                // Ring and Pinky curled (tip Y > pip Y)
                ringTip = HandLandmarkPoint(palmX + 0.08f, palmY + 0.06f),
                pinkyTip = HandLandmarkPoint(palmX + 0.14f, palmY + 0.09f),
            ).toMutableList()
            pts[AirHandMouseTracker.LANDMARK_RING_PIP] = HandLandmarkPoint(palmX + 0.08f, palmY - 0.02f)
            pts[AirHandMouseTracker.LANDMARK_PINKY_PIP] = HandLandmarkPoint(palmX + 0.14f, palmY + 0.01f)
            return pts
        }

        // First enter two-finger mode at anchor (0.50, 0.55)
        val anchor = tracker.processHandLandmarks(twoFingerPose(0.50f, 0.55f), 1080f, 2200f, 2f, 1000L, config)
        assertEquals(AirHandMode.TWO_FINGER_SCROLL, anchor.mode)

        // Move hand UP (y decreases from 0.55 to 0.45) -> ScrollDown
        val moveUp = tracker.processHandLandmarks(twoFingerPose(0.50f, 0.45f), 1080f, 2200f, 2f, 1150L, config)
        assertFalse(moveUp.shouldMoveCursor)
        assertEquals(AirGestureEvent.ScrollDown, moveUp.gestureEvent)
        assertEquals("SCROLL ↓", moveUp.gestureEvent?.badgeLabel)

        // After cooldown, move hand DOWN (y increases from 0.45 to 0.56) -> ScrollUp
        val moveDown = tracker.processHandLandmarks(twoFingerPose(0.50f, 0.56f), 1080f, 2200f, 2f, 1800L, config)
        assertEquals(AirGestureEvent.ScrollUp, moveDown.gestureEvent)
        assertEquals("SCROLL ↑", moveDown.gestureEvent?.badgeLabel)

        // After cooldown, flick hand RIGHT (mirrored X increases: camera raw X decreases 0.50 -> 0.36) -> SwipeRight
        val flickRight = tracker.processHandLandmarks(twoFingerPose(0.36f, 0.56f), 1080f, 2200f, 2f, 2500L, config)
        assertEquals(AirGestureEvent.SwipeRight, flickRight.gestureEvent)
        assertEquals("SWIPE →", flickRight.gestureEvent?.badgeLabel)
    }

    @Test
    fun `middle pinch fires back, ring pinch fires recents, and closed fist 700ms fires home`() {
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
        tracker.processHandLandmarks(ringPinch, 1080f, 2200f, 2f, 2000L, config)
        val ringRelease = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 2150L, config)
        assertEquals(AirGestureEvent.Recents, ringRelease.gestureEvent)

        // Wait cooldown, then hold Closed Fist (all 4 fingertips below PIPs) for 700ms -> HOME
        val fist = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.45f, 0.56f),
            indexTip = HandLandmarkPoint(0.42f, 0.62f),
            middleTip = HandLandmarkPoint(0.50f, 0.64f),
            ringTip = HandLandmarkPoint(0.58f, 0.63f),
            pinkyTip = HandLandmarkPoint(0.66f, 0.61f),
        )
        val fistStart = tracker.processHandLandmarks(fist, 1080f, 2200f, 2f, 3000L, config)
        assertEquals(AirHandMode.FIST_HOLDING, fistStart.mode)
        assertNull(fistStart.gestureEvent)

        val fistHalfway = tracker.processHandLandmarks(fist, 1080f, 2200f, 2f, 3400L, config)
        assertNull(fistHalfway.gestureEvent)

        val fistReady = tracker.processHandLandmarks(fist, 1080f, 2200f, 2f, 3750L, config)
        assertEquals(AirGestureEvent.Home, fistReady.gestureEvent)
    }

    @Test
    fun `disabling extra gestures suppresses back recents and fist while preserving tap`() {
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

        // Index quick pinch still fires TAP
        val indexPinch = makeOpenHand(
            thumbTip = HandLandmarkPoint(0.42f, 0.48f),
            indexTip = HandLandmarkPoint(0.43f, 0.49f),
        )
        tracker.processHandLandmarks(indexPinch, 1080f, 2200f, 2f, 2000L, basicOnlyConfig)
        val indexRelease = tracker.processHandLandmarks(makeOpenHand(), 1080f, 2200f, 2f, 2150L, basicOnlyConfig)
        assertTrue(indexRelease.gestureEvent is AirGestureEvent.Tap)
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
