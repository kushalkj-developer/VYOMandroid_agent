package com.example

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AutoWakeAction
import com.example.accessibility.AutoWakeConfig
import com.example.accessibility.AutoWakeController
import com.example.accessibility.AutoWakeHandPoseDetector
import com.example.accessibility.AutoWakePolicy
import com.example.accessibility.AutoWakePolicy.SkipReason
import com.example.accessibility.AutoWakeState
import com.example.accessibility.HandLandmarkPoint
import com.example.accessibility.AirHandMouseTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoWakeOnUnlockTest {

    private fun makeOpenPalm(palmX: Float = 0.50f, palmY: Float = 0.52f): List<HandLandmarkPoint> {
        val pts = MutableList(21) { HandLandmarkPoint(palmX, palmY + 0.16f) }
        pts[AirHandMouseTracker.LANDMARK_WRIST] = HandLandmarkPoint(palmX, palmY + 0.24f)
        pts[AirHandMouseTracker.LANDMARK_THUMB_TIP] = HandLandmarkPoint(palmX - 0.18f, palmY)
        pts[AirHandMouseTracker.LANDMARK_INDEX_PIP] = HandLandmarkPoint(palmX - 0.08f, palmY - 0.05f)
        pts[AirHandMouseTracker.LANDMARK_INDEX_TIP] = HandLandmarkPoint(palmX - 0.08f, palmY - 0.20f)
        pts[AirHandMouseTracker.LANDMARK_PALM_CENTER] = HandLandmarkPoint(palmX, palmY)
        pts[AirHandMouseTracker.LANDMARK_MIDDLE_PIP] = HandLandmarkPoint(palmX, palmY - 0.06f)
        pts[AirHandMouseTracker.LANDMARK_MIDDLE_TIP] = HandLandmarkPoint(palmX, palmY - 0.22f)
        pts[AirHandMouseTracker.LANDMARK_RING_PIP] = HandLandmarkPoint(palmX + 0.08f, palmY - 0.05f)
        pts[AirHandMouseTracker.LANDMARK_RING_TIP] = HandLandmarkPoint(palmX + 0.08f, palmY - 0.20f)
        pts[AirHandMouseTracker.LANDMARK_PINKY_PIP] = HandLandmarkPoint(palmX + 0.16f, palmY - 0.03f)
        pts[AirHandMouseTracker.LANDMARK_PINKY_TIP] = HandLandmarkPoint(palmX + 0.16f, palmY - 0.16f)
        return pts
    }

    @Test
    fun `unlock eligibility respects toggle active modes call cooldown and low battery`() {
        val enabledCfg = AutoWakeConfig(enabled = true)

        assertEquals(
            SkipReason.FEATURE_DISABLED,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = AutoWakeConfig(enabled = false),
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = false,
                isAirHandMouseActive = false,
                audioMode = AudioManager.MODE_NORMAL,
                nowElapsedMs = 20_000L,
                lastWindowEndedElapsedMs = 0L,
                batteryPercent = 80,
            ),
        )

        assertEquals(
            SkipReason.VOICE_LIVE_ACTIVE,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = enabledCfg,
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = true,
                isAirHandMouseActive = false,
                audioMode = AudioManager.MODE_NORMAL,
                nowElapsedMs = 20_000L,
                lastWindowEndedElapsedMs = 0L,
                batteryPercent = 80,
            ),
        )

        assertEquals(
            SkipReason.AIR_MOUSE_ACTIVE,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = enabledCfg,
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = false,
                isAirHandMouseActive = true,
                audioMode = AudioManager.MODE_NORMAL,
                nowElapsedMs = 20_000L,
                lastWindowEndedElapsedMs = 0L,
                batteryPercent = 80,
            ),
        )

        assertEquals(
            SkipReason.CALL_ACTIVE,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = enabledCfg,
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = false,
                isAirHandMouseActive = false,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                nowElapsedMs = 20_000L,
                lastWindowEndedElapsedMs = 0L,
                batteryPercent = 80,
            ),
        )

        assertEquals(
            SkipReason.COOLDOWN_ACTIVE,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = enabledCfg,
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = false,
                isAirHandMouseActive = false,
                audioMode = AudioManager.MODE_NORMAL,
                nowElapsedMs = 14_000L,
                lastWindowEndedElapsedMs = 10_000L,
                batteryPercent = 80,
            ),
        )

        assertEquals(
            SkipReason.LOW_BATTERY,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = enabledCfg.copy(skipWhenLowBattery = true),
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = false,
                isAirHandMouseActive = false,
                audioMode = AudioManager.MODE_NORMAL,
                nowElapsedMs = 20_000L,
                lastWindowEndedElapsedMs = 10_000L,
                batteryPercent = 12,
            ),
        )

        assertEquals(
            SkipReason.NONE,
            AutoWakePolicy.evaluateUnlockEligibility(
                config = enabledCfg.copy(skipWhenLowBattery = false),
                currentState = AutoWakeState.IDLE,
                isVoiceLiveActive = false,
                isAirHandMouseActive = false,
                audioMode = AudioManager.MODE_NORMAL,
                nowElapsedMs = 20_000L,
                lastWindowEndedElapsedMs = 10_000L,
                batteryPercent = 12,
            ),
        )
    }

    @Test
    fun `voice wake keyword matcher matches VYOM variants and rejects unrelated speech`() {
        assertTrue(AutoWakePolicy.matchesWakeKeyword("VYOM"))
        assertTrue(AutoWakePolicy.matchesWakeKeyword("Hey vyom"))
        assertTrue(AutoWakePolicy.matchesWakeKeyword("ok viom wake up"))
        assertTrue(AutoWakePolicy.matchesWakeKeyword("vyoom"))
        assertFalse(AutoWakePolicy.matchesWakeKeyword("check my calendar for tomorrow"))
        assertFalse(AutoWakePolicy.matchesWakeKeyword("open youtube"))
    }

    @Test
    fun `hand wake pose requires 450ms steady hold and rejects random brief motion`() {
        val detector = AutoWakeHandPoseDetector(holdRequiredMs = 450L)

        // Open palm seen at t=1000..1300 (300ms < 450ms) -> false
        assertFalse(detector.onLandmarks(makeOpenPalm(), 1000L))
        assertFalse(detector.onLandmarks(makeOpenPalm(), 1300L))

        // Hand lowers / breaks pose at t=1350 -> resets timer
        val relaxed = MutableList(21) { HandLandmarkPoint(0.5f, 0.7f) }
        relaxed[AirHandMouseTracker.LANDMARK_WRIST] = HandLandmarkPoint(0.5f, 0.74f)
        relaxed[AirHandMouseTracker.LANDMARK_PALM_CENTER] = HandLandmarkPoint(0.5f, 0.55f)
        relaxed[AirHandMouseTracker.LANDMARK_THUMB_TIP] = HandLandmarkPoint(0.32f, 0.58f)
        relaxed[AirHandMouseTracker.LANDMARK_INDEX_TIP] = HandLandmarkPoint(0.45f, 0.62f)
        assertFalse(detector.onLandmarks(relaxed, 1350L))

        // Start steady open palm again at t=2000 -> fires at t=2460
        assertFalse(detector.onLandmarks(makeOpenPalm(), 2000L))
        assertFalse(detector.onLandmarks(makeOpenPalm(), 2300L))
        assertTrue(detector.onLandmarks(makeOpenPalm(), 2460L))

        // Deliberate Index+Thumb pinch held 450ms also triggers wake
        detector.reset()
        val pinched = relaxed.toMutableList()
        pinched[AirHandMouseTracker.LANDMARK_WRIST] = HandLandmarkPoint(0.5f, 0.74f)
        pinched[AirHandMouseTracker.LANDMARK_PALM_CENTER] = HandLandmarkPoint(0.5f, 0.50f)
        pinched[AirHandMouseTracker.LANDMARK_THUMB_TIP] = HandLandmarkPoint(0.45f, 0.48f)
        pinched[AirHandMouseTracker.LANDMARK_INDEX_TIP] = HandLandmarkPoint(0.46f, 0.48f)
        assertFalse(detector.onLandmarks(pinched, 3000L))
        assertTrue(detector.onLandmarks(pinched, 3460L))
    }

    @Test
    fun `config defaults are safe and SharedPreferences roundtrip preserves all controls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("auto_wake_test_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val defaults = AutoWakeController.loadConfigFromPrefs(prefs)
        assertFalse(defaults.enabled)
        assertEquals(10, defaults.windowDurationSeconds)
        assertTrue(defaults.voiceTriggerEnabled)
        assertTrue(defaults.handTriggerEnabled)
        assertEquals(AutoWakeAction.BOTH, defaults.actionOnWake)
        assertTrue(defaults.skipWhenLowBattery)

        val custom = AutoWakeConfig(
            enabled = true,
            windowDurationSeconds = 22,
            voiceTriggerEnabled = true,
            handTriggerEnabled = false,
            actionOnWake = AutoWakeAction.VOICE_LIVE,
            skipWhenLowBattery = false,
        )
        AutoWakeController.saveConfigToPrefs(prefs, custom)
        val reloaded = AutoWakeController.loadConfigFromPrefs(prefs)
        assertEquals(custom, reloaded)
    }
}
