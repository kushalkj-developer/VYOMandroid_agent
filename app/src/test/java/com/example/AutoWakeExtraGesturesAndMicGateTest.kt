package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AirCursorOverlayService
import com.example.accessibility.AirGestureEvent
import com.example.accessibility.AirHandMouseController
import com.example.accessibility.AutoWakeAction
import com.example.accessibility.AutoWakeController
import com.example.accessibility.AutoWakeState
import com.example.accessibility.AutoWakeTriggerSource
import com.example.live.LiveSessionController
import com.example.live.LiveSessionPhase
import com.example.voice.WakeWordContract
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoWakeExtraGesturesAndMicGateTest {

    @After
    fun tearDown() {
        AutoWakeController.resetForTest()
        LiveSessionController.resetForTest()
    }

    @Test
    fun `air hand mouse config persists extraGesturesEnabled smoothing and pinch threshold and reloads cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        AirHandMouseController.updateConfig(
            smoothingAlpha = 0.34f,
            pinchThreshold = 0.068f,
            extraGesturesEnabled = true,
            context = context,
        )

        // Simulate fresh background service start with NO Intent extras — must reload persisted true.
        val reloaded = AirHandMouseController.applyIntentOverridesAndLoadPrefs(context, Intent())
        assertEquals(0.34f, reloaded.emaAlpha, 0.001f)
        assertEquals(0.068f, reloaded.pinchThreshold, 0.001f)
        assertTrue(reloaded.extraGesturesEnabled)

        // Explicit Intent extra overrides persisted value cleanly.
        val overrideIntent = Intent().apply {
            putExtra(AirCursorOverlayService.EXTRA_EXTRA_GESTURES_ENABLED, false)
            putExtra(AirCursorOverlayService.EXTRA_SMOOTHING_ALPHA, 0.18f)
            putExtra(AirCursorOverlayService.EXTRA_PINCH_THRESHOLD, 0.045f)
        }
        val overridden = AirHandMouseController.applyIntentOverridesAndLoadPrefs(context, overrideIntent)
        assertEquals(0.18f, overridden.emaAlpha, 0.001f)
        assertEquals(0.045f, overridden.pinchThreshold, 0.001f)
        assertFalse(overridden.extraGesturesEnabled)
    }

    @Test
    fun `every extra and basic air gesture promotes armed wake window to ACTIVE_LIVE and keeps AirHandMouse owned`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val events = listOf(
            AirGestureEvent.Tap(100f, 200f),
            AirGestureEvent.LongPress(100f, 200f),
            AirGestureEvent.Grab,
            AirGestureEvent.ScrollUp,
            AirGestureEvent.ScrollDown,
            AirGestureEvent.SwipeLeft,
            AirGestureEvent.SwipeRight,
            AirGestureEvent.Back,
            AirGestureEvent.Recents,
            AirGestureEvent.Home,
        )

        for (event in events) {
            AutoWakeController.resetForTest()
            AutoWakeController.updateConfig(
                AutoWakeController.config.value.copy(actionOnWake = AutoWakeAction.AIR_HAND_MOUSE),
            )
            AirHandMouseController.onServiceRunningChanged(running = true, statusText = "Tracking front camera")
            AutoWakeController.armForTest(context, durationSeconds = 10, ownedAirMouse = true)

            AutoWakeController.onAirMouseGestureEvent(context, event)
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            val snap = AutoWakeController.snapshot.value
            assertEquals("Expected ACTIVE_LIVE for ${event.badgeLabel}", AutoWakeState.ACTIVE_LIVE, snap.state)
            assertEquals(AutoWakeTriggerSource.HAND_GESTURE, snap.lastTriggerSource)
            assertTrue("Expected Air Hand Mouse to remain active on ${event.badgeLabel}", snap.handWatchingActive)
            assertTrue("Expected Air Hand Mouse service state running after ${event.badgeLabel}", AirHandMouseController.state.value.running)
        }
    }

    @Test
    fun `dismissing wake window stops wake-owned Air Hand Mouse cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AirHandMouseController.onServiceRunningChanged(running = true, statusText = "Tracking front camera")
        AutoWakeController.armForTest(context, durationSeconds = 10, ownedAirMouse = true)

        AutoWakeController.dismissWakeWindow(context)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(AutoWakeState.IDLE, AutoWakeController.snapshot.value.state)
        assertFalse(AutoWakeController.isAirMouseOwnedByWakeWindow())
        assertFalse(AirHandMouseController.state.value.enabled)
        assertFalse(AirHandMouseController.state.value.running)
    }

    @Test
    fun `hard mic gate flips false on mute endSession and forceStopAllMicCapture and resets phase to IDLE`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var forceStopCallbackInvoked = false
        LiveSessionController.onForceStopMicRequested = { forceStopCallbackInvoked = true }

        LiveSessionController.startSession(hasOverlayPermission = true, isWhisperMode = false)
        assertTrue(LiveSessionController.isMicAllowed())
        assertTrue(LiveSessionController.isMicSessionActive.get())
        assertFalse(LiveSessionController.isUserStopped.get())

        // Mute immediately closes the gate.
        LiveSessionController.toggleMute()
        assertFalse(LiveSessionController.isMicAllowed())
        assertEquals(LiveSessionPhase.MUTED, LiveSessionController.snapshot.value.phase)

        // Unmute re-opens it.
        LiveSessionController.toggleMute()
        assertTrue(LiveSessionController.isMicAllowed())
        assertEquals(LiveSessionPhase.LISTENING, LiveSessionController.snapshot.value.phase)

        // Emergency teardown closes gate FIRST, invokes hardware callback, and resets phase to IDLE.
        LiveSessionController.forceStopAllMicCapture(context, reason = "User ended session")
        assertTrue(forceStopCallbackInvoked)
        assertFalse(LiveSessionController.isMicAllowed())
        assertTrue(LiveSessionController.isUserStopped.get())
        assertFalse(LiveSessionController.snapshot.value.isServiceRunning)
        assertEquals(LiveSessionPhase.IDLE, LiveSessionController.snapshot.value.phase)
    }

    @Test
    fun `autoWakeExtraAirGestures defaults true and EXTRA_ENABLE_EXTRA_GESTURES persists true`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        // Default must be true
        val defaultCfg = AutoWakeController.loadConfigFromPrefs(prefs)
        assertTrue(defaultCfg.autoWakeExtraAirGestures)

        // Round-trip false and back to true
        AutoWakeController.saveConfigToPrefs(prefs, defaultCfg.copy(autoWakeExtraAirGestures = false))
        assertFalse(AutoWakeController.loadConfigFromPrefs(prefs).autoWakeExtraAirGestures)
        AutoWakeController.saveConfigToPrefs(prefs, defaultCfg.copy(autoWakeExtraAirGestures = true))
        assertTrue(AutoWakeController.loadConfigFromPrefs(prefs).autoWakeExtraAirGestures)

        // Starting with persisted extraGesturesEnabled = false and EXTRA_ENABLE_EXTRA_GESTURES = true must persist true
        AirHandMouseController.updateConfig(
            smoothingAlpha = 0.25f,
            pinchThreshold = 0.055f,
            extraGesturesEnabled = false,
            context = context,
        )
        val enableIntent = Intent().apply {
            putExtra(AirCursorOverlayService.EXTRA_ENABLE_EXTRA_GESTURES, true)
        }
        val applied = AirHandMouseController.applyIntentOverridesAndLoadPrefs(context, enableIntent)
        assertTrue(applied.extraGesturesEnabled)
        assertTrue(prefs.getBoolean(AirHandMouseController.PREF_EXTRA_GESTURES_ENABLED, false))

        // Reloading with empty Intent must never reset back to false
        val emptyReload = AirHandMouseController.applyIntentOverridesAndLoadPrefs(context, Intent())
        assertTrue(emptyReload.extraGesturesEnabled)
    }

    @Test
    fun `voice and text commands start and stop hands-free mode with both hand gestures`() {
        val startPhrases = listOf(
            "start hand free mode",
            "start hands free mode",
            "start handsfree mode",
            "enable hands free mode",
            "turn on hand free mode",
            "activate hands free mode",
            "hands free mode",
            "start air hand mouse",
            "turn on air mouse",
            "start both hand gestures",
            "enable hand gestures",
            "start gesture mode",
        )
        for (phrase in startPhrases) {
            assertEquals(
                "Expected StartHandsFreeMode for '$phrase'",
                com.example.admin.LocalDeviceCommand.StartHandsFreeMode,
                com.example.admin.VoiceDeviceCommandHandler.parse(phrase),
            )
        }

        val stopPhrases = listOf(
            "stop hand free mode",
            "stop hands free mode",
            "turn off hands free mode",
            "disable hands free mode",
            "stop air hand mouse",
            "stop both hand gestures",
            "stop gesture mode",
        )
        for (phrase in stopPhrases) {
            assertEquals(
                "Expected StopHandsFreeMode for '$phrase'",
                com.example.admin.LocalDeviceCommand.StopHandsFreeMode,
                com.example.admin.VoiceDeviceCommandHandler.parse(phrase),
            )
        }

        // Compound chaining support
        val chained = com.example.admin.VoiceDeviceCommandHandler.parse("start hands free mode and open YouTube")
        assertTrue(chained is com.example.admin.LocalDeviceCommand.CompoundChain)
        val steps = (chained as com.example.admin.LocalDeviceCommand.CompoundChain).commands
        assertEquals(2, steps.size)
        assertEquals(com.example.admin.LocalDeviceCommand.StartHandsFreeMode, steps[0])
        assertEquals(com.example.admin.LocalDeviceCommand.OpenApp("youtube"), steps[1])
    }
}
