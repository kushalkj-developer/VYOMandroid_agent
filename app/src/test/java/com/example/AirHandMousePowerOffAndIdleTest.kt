package com.example

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AirCursorOverlayService
import com.example.accessibility.AirGestureEvent
import com.example.accessibility.AirHandMode
import com.example.accessibility.AirHandMouseConfig
import com.example.accessibility.AirHandMouseController
import com.example.accessibility.AirHandMouseTracker
import com.example.accessibility.AirHandNoHandIdleOption
import com.example.accessibility.AutoWakeAction
import com.example.accessibility.AutoWakeController
import com.example.accessibility.AutoWakeState
import com.example.accessibility.HandLandmarkPoint
import com.example.accessibility.PowerOffSign
import com.example.voice.WakeWordContract
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AirHandMousePowerOffAndIdleTest {

    @After
    fun tearDown() {
        AutoWakeController.resetForTest()
        AirHandMouseController.resetForTest()
    }

    private fun baseHand(palmX: Float = 0.5f, palmY: Float = 0.5f): MutableList<HandLandmarkPoint> {
        val pts = MutableList(21) { HandLandmarkPoint(palmX, palmY) }
        pts[0] = HandLandmarkPoint(palmX, palmY + 0.22f) // Wrist
        pts[9] = HandLandmarkPoint(palmX, palmY) // Middle MCP (handSize = 0.22)
        return pts
    }

    private fun buildRockOnHand(
        thumbOut: Boolean,
        palmX: Float = 0.5f,
        palmY: Float = 0.5f,
    ): List<HandLandmarkPoint> {
        val pts = baseHand(palmX, palmY)
        // Thumb ignored by Rock-On check — test both tucked in and extended out
        pts[4] = if (thumbOut) HandLandmarkPoint(palmX - 0.22f, palmY + 0.04f)
        else HandLandmarkPoint(palmX + 0.02f, palmY + 0.02f)

        // Index extended: dist(8,0) > dist(6,0) * 1.15
        pts[6] = HandLandmarkPoint(palmX - 0.08f, palmY - 0.05f)
        pts[8] = HandLandmarkPoint(palmX - 0.09f, palmY - 0.20f)
        // Middle curled: dist(12,0) < dist(10,0) * 1.10
        pts[10] = HandLandmarkPoint(palmX, palmY - 0.06f)
        pts[12] = HandLandmarkPoint(palmX, palmY + 0.04f)
        // Ring curled: dist(16,0) < dist(14,0) * 1.10
        pts[14] = HandLandmarkPoint(palmX + 0.06f, palmY - 0.05f)
        pts[16] = HandLandmarkPoint(palmX + 0.06f, palmY + 0.05f)
        // Pinky extended: dist(20,0) > dist(18,0) * 1.12
        pts[18] = HandLandmarkPoint(palmX + 0.12f, palmY - 0.02f)
        pts[20] = HandLandmarkPoint(palmX + 0.15f, palmY - 0.16f)
        return pts
    }

    private fun buildPeaceHand(
        wideV: Boolean,
        palmX: Float = 0.5f,
        palmY: Float = 0.5f,
    ): List<HandLandmarkPoint> {
        val pts = baseHand(palmX, palmY)
        pts[4] = HandLandmarkPoint(palmX + 0.01f, palmY + 0.04f)
        // Index extended
        pts[6] = HandLandmarkPoint(palmX - 0.05f, palmY - 0.05f)
        pts[8] = if (wideV) HandLandmarkPoint(palmX - 0.10f, palmY - 0.20f)
        else HandLandmarkPoint(palmX - 0.01f, palmY - 0.20f)
        // Middle extended
        pts[10] = HandLandmarkPoint(palmX + 0.02f, palmY - 0.06f)
        pts[12] = if (wideV) HandLandmarkPoint(palmX + 0.08f, palmY - 0.21f)
        else HandLandmarkPoint(palmX + 0.01f, palmY - 0.20f)
        // Ring curled
        pts[14] = HandLandmarkPoint(palmX + 0.07f, palmY - 0.05f)
        pts[16] = HandLandmarkPoint(palmX + 0.07f, palmY + 0.06f)
        // Pinky curled
        pts[18] = HandLandmarkPoint(palmX + 0.12f, palmY - 0.02f)
        pts[20] = HandLandmarkPoint(palmX + 0.12f, palmY + 0.08f)
        return pts
    }

    private fun buildOpenPalmHand(palmX: Float = 0.5f, palmY: Float = 0.5f): List<HandLandmarkPoint> {
        val pts = baseHand(palmX, palmY)
        pts[4] = HandLandmarkPoint(palmX - 0.18f, palmY + 0.02f)
        pts[6] = HandLandmarkPoint(palmX - 0.07f, palmY - 0.05f)
        pts[8] = HandLandmarkPoint(palmX - 0.08f, palmY - 0.20f)
        pts[10] = HandLandmarkPoint(palmX, palmY - 0.06f)
        pts[12] = HandLandmarkPoint(palmX, palmY - 0.22f)
        pts[14] = HandLandmarkPoint(palmX + 0.07f, palmY - 0.05f)
        pts[16] = HandLandmarkPoint(palmX + 0.07f, palmY - 0.20f)
        pts[18] = HandLandmarkPoint(palmX + 0.13f, palmY - 0.02f)
        pts[20] = HandLandmarkPoint(palmX + 0.15f, palmY - 0.16f)
        return pts
    }

    private fun rotateAroundPalm(pts: List<HandLandmarkPoint>, degrees: Float): List<HandLandmarkPoint> {
        val rad = Math.toRadians(degrees.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val cx = pts[9].x
        val cy = pts[9].y
        return pts.map { p ->
            val dx = p.x - cx
            val dy = p.y - cy
            HandLandmarkPoint(
                x = cx + dx * c - dy * s,
                y = cy + dx * s + dy * c,
                z = p.z,
            )
        }
    }

    @Test
    fun `rock on matches with thumb in thumb out and tilted hand`() {
        assertTrue(AirHandMouseTracker.matchesPowerOffSign(buildRockOnHand(thumbOut = false), PowerOffSign.ROCK_ON))
        assertTrue(AirHandMouseTracker.matchesPowerOffSign(buildRockOnHand(thumbOut = true), PowerOffSign.ROCK_ON))
        assertTrue(
            AirHandMouseTracker.matchesPowerOffSign(
                rotateAroundPalm(buildRockOnHand(thumbOut = true), 40f),
                PowerOffSign.ROCK_ON,
            ),
        )
        assertFalse(AirHandMouseTracker.matchesPowerOffSign(buildOpenPalmHand(), PowerOffSign.ROCK_ON))
        assertFalse(AirHandMouseTracker.matchesPowerOffSign(buildPeaceHand(wideV = true), PowerOffSign.ROCK_ON))
    }

    @Test
    fun `peace matches only when index and middle are separated in a clear V`() {
        assertTrue(AirHandMouseTracker.matchesPowerOffSign(buildPeaceHand(wideV = true), PowerOffSign.PEACE))
        assertTrue(
            AirHandMouseTracker.matchesPowerOffSign(
                rotateAroundPalm(buildPeaceHand(wideV = true), -35f),
                PowerOffSign.PEACE,
            ),
        )
        assertFalse(AirHandMouseTracker.matchesPowerOffSign(buildPeaceHand(wideV = false), PowerOffSign.PEACE))
        assertFalse(AirHandMouseTracker.matchesPowerOffSign(buildRockOnHand(thumbOut = false), PowerOffSign.PEACE))
    }

    @Test
    fun `power off sign OFF never matches`() {
        assertFalse(AirHandMouseTracker.matchesPowerOffSign(buildRockOnHand(thumbOut = true), PowerOffSign.OFF))
        assertFalse(AirHandMouseTracker.matchesPowerOffSign(buildPeaceHand(wideV = true), PowerOffSign.OFF))
    }

    @Test
    fun `holding power off sign pauses cursor suppresses gestures and fires at 1200ms`() {
        val tracker = AirHandMouseTracker()
        val cfg = AirHandMouseConfig(powerOffSign = PowerOffSign.ROCK_ON)

        // Seed cursor position with open palm
        val seed = tracker.processHandLandmarks(buildOpenPalmHand(0.5f, 0.5f), 1080f, 2200f, 2f, 0L, cfg)
        assertTrue(seed.shouldMoveCursor)

        // Start Rock-On at 100ms while shifting palm to verify cursor stays frozen
        val start = tracker.processHandLandmarks(buildRockOnHand(thumbOut = true, 0.35f, 0.35f), 1080f, 2200f, 2f, 100L, cfg)
        assertEquals(AirHandMode.POWER_OFF_HOLDING, start.mode)
        assertFalse(start.shouldMoveCursor)
        assertNull(start.gestureEvent)

        // Mid-hold progress at 700ms (600ms / 1200ms = 0.5)
        val mid = tracker.processHandLandmarks(buildRockOnHand(thumbOut = false, 0.25f, 0.25f), 1080f, 2200f, 2f, 700L, cfg)
        assertEquals(AirHandMode.POWER_OFF_HOLDING, mid.mode)
        assertFalse(mid.shouldMoveCursor)
        assertEquals(0.5f, mid.powerOffProgress, 0.05f)
        assertNull(mid.gestureEvent)

        // Full hold at 1300ms (1200ms elapsed) fires PowerOff
        val fire = tracker.processHandLandmarks(buildRockOnHand(thumbOut = false, 0.25f, 0.25f), 1080f, 2200f, 2f, 1300L, cfg)
        assertEquals(AirGestureEvent.PowerOff, fire.gestureEvent)
        assertEquals(1f, fire.powerOffProgress, 0.001f)
    }

    @Test
    fun `jitter grace keeps hold alive under 180ms and relaxing past 180ms cancels safely`() {
        val tracker = AirHandMouseTracker()
        val cfg = AirHandMouseConfig(powerOffSign = PowerOffSign.PEACE)

        tracker.processHandLandmarks(buildPeaceHand(wideV = true), 1080f, 2200f, 2f, 0L, cfg)
        val mid = tracker.processHandLandmarks(buildPeaceHand(wideV = true), 1080f, 2200f, 2f, 500L, cfg)
        assertEquals(AirHandMode.POWER_OFF_HOLDING, mid.mode)

        // Brief single-frame drop at 620ms (120ms <= 180ms grace)
        val dropShort = tracker.processHandLandmarks(buildOpenPalmHand(), 1080f, 2200f, 2f, 620L, cfg)
        assertEquals(AirHandMode.POWER_OFF_HOLDING, dropShort.mode)
        assertFalse(dropShort.shouldMoveCursor)
        assertNull(dropShort.gestureEvent)

        // Resume at 650ms — continues counting from 0ms
        val resumed = tracker.processHandLandmarks(buildPeaceHand(wideV = true), 1080f, 2200f, 2f, 650L, cfg)
        assertEquals(AirHandMode.POWER_OFF_HOLDING, resumed.mode)
        assertTrue(resumed.powerOffProgress > 0.5f)

        // Relax for >180ms (650ms -> 900ms = 250ms drop) — cancels safely
        val cancelled = tracker.processHandLandmarks(buildOpenPalmHand(), 1080f, 2200f, 2f, 900L, cfg)
        assertEquals(AirHandMode.CURSOR, cancelled.mode)
        assertEquals(0f, cancelled.powerOffProgress, 0.001f)
        assertNull(cancelled.gestureEvent)
    }

    @Test
    fun `onPowerOffGesture disables air mouse preserves settings and resets AutoWake to IDLE`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        AirHandMouseController.updateConfig(
            smoothingAlpha = 0.28f,
            pinchThreshold = 0.060f,
            extraGesturesEnabled = true,
            powerOffSign = PowerOffSign.PEACE,
            noHandIdleTimeoutSeconds = AirHandNoHandIdleOption.SEC_30.seconds,
            context = context,
        )
        AutoWakeController.updateConfig(
            AutoWakeController.config.value.copy(actionOnWake = AutoWakeAction.AIR_HAND_MOUSE),
        )
        AirHandMouseController.onServiceRunningChanged(running = true, statusText = "Tracking front camera")
        AutoWakeController.armForTest(context, durationSeconds = 10, ownedAirMouse = true)

        // PowerOff event routed through AutoWakeController must NOT promote to ACTIVE_LIVE
        AutoWakeController.onAirMouseGestureEvent(context, AirGestureEvent.PowerOff)
        AirHandMouseController.onPowerOffGesture(
            context = context,
            reason = "Powered off (Peace ✌️)",
            playFeedback = false,
            stopOverlayService = false,
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val air = AirHandMouseController.state.value
        assertFalse(air.enabled)
        assertFalse(air.running)
        assertEquals(0f, air.powerOffProgress, 0.001f)
        assertEquals("POWER OFF", air.lastGestureLabel)
        assertTrue(air.extraGesturesEnabled)
        assertEquals(PowerOffSign.PEACE, air.powerOffSign)
        assertEquals(30, air.noHandIdleTimeoutSeconds)

        assertEquals(AutoWakeState.IDLE, AutoWakeController.snapshot.value.state)
        assertFalse(AutoWakeController.isAirMouseOwnedByWakeWindow())
    }

    @Test
    fun `no hand idle timer powers off after configured timeout and cancels when hand appears`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AirHandMouseController.updateConfig(
            smoothingAlpha = 0.20f,
            pinchThreshold = 0.055f,
            extraGesturesEnabled = true,
            powerOffSign = PowerOffSign.ROCK_ON,
            noHandIdleTimeoutSeconds = 30,
            context = context,
        )
        AirHandMouseController.onServiceRunningChanged(running = true, statusText = "Tracking front camera")

        // Hand seen cancels timer past 30s
        AirHandMouseController.onHandStateUpdated(handDetected = true, isPinched = false)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(35, TimeUnit.SECONDS)
        assertTrue(AirHandMouseController.state.value.running)

        // Hand lost starts timer; firing at 30s shuts down cleanly
        AirHandMouseController.onHandStateUpdated(handDetected = false, isPinched = false)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(29, TimeUnit.SECONDS)
        assertTrue(AirHandMouseController.state.value.running)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertFalse(AirHandMouseController.state.value.running)
        assertFalse(AirHandMouseController.state.value.enabled)
        assertTrue(AirHandMouseController.state.value.statusText.contains("30s"))
    }

    @Test
    fun `power off sign and idle timeout persist and reload via intent overrides`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        AirHandMouseController.updateConfig(
            smoothingAlpha = 0.25f,
            pinchThreshold = 0.058f,
            extraGesturesEnabled = true,
            powerOffSign = PowerOffSign.PEACE,
            noHandIdleTimeoutSeconds = 120,
            context = context,
        )
        AirHandMouseController.resetForTest()

        val reloaded = AirHandMouseController.applyIntentOverridesAndLoadPrefs(context, Intent())
        assertEquals(PowerOffSign.PEACE, reloaded.powerOffSign)
        assertEquals(120, AirHandMouseController.state.value.noHandIdleTimeoutSeconds)

        val overrideIntent = Intent().apply {
            putExtra(AirCursorOverlayService.EXTRA_POWER_OFF_SIGN, PowerOffSign.OFF.name)
            putExtra(AirCursorOverlayService.EXTRA_NO_HAND_IDLE_TIMEOUT_SEC, 0)
        }
        val overridden = AirHandMouseController.applyIntentOverridesAndLoadPrefs(context, overrideIntent)
        assertEquals(PowerOffSign.OFF, overridden.powerOffSign)
        assertEquals(0, AirHandMouseController.state.value.noHandIdleTimeoutSeconds)
    }
}
