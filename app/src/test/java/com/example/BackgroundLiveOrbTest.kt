package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import com.example.live.FloatingOrbSize
import com.example.live.LiveOverlaySettings
import com.example.live.LiveSessionController
import com.example.live.LiveSessionHostBridge
import com.example.live.LiveSessionPhase
import com.example.live.LiveVoiceForegroundService
import com.example.voice.VoiceEngineViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackgroundLiveOrbTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(LiveSessionController.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        LiveSessionController.resetForTest()
    }

    @After
    fun tearDown() {
        LiveSessionController.resetForTest()
        app.getSharedPreferences(LiveSessionController.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `state transitions follow IDLE to LISTENING to THINKING to SPEAKING to MUTED to STOPPED`() {
        assertEquals(LiveSessionPhase.IDLE, LiveSessionController.snapshot.value.phase)
        assertFalse(LiveSessionController.snapshot.value.isServiceRunning)

        LiveSessionController.startSession(hasOverlayPermission = true, isWhisperMode = false)
        assertEquals(LiveSessionPhase.LISTENING, LiveSessionController.snapshot.value.phase)
        assertTrue(LiveSessionController.snapshot.value.isServiceRunning)
        assertEquals("LIVE: LISTENING", LiveSessionController.notificationTitleForPhase(LiveSessionPhase.LISTENING))

        LiveSessionController.transitionTo(LiveSessionPhase.THINKING, "Processing…")
        assertEquals(LiveSessionPhase.THINKING, LiveSessionController.snapshot.value.phase)
        assertEquals("LIVE: THINKING", LiveSessionController.notificationTitleForPhase(LiveSessionPhase.THINKING))

        LiveSessionController.updateAudioLevel(78f)
        LiveSessionController.transitionTo(LiveSessionPhase.SPEAKING, "Here is the forecast.")
        assertEquals(LiveSessionPhase.SPEAKING, LiveSessionController.snapshot.value.phase)
        assertEquals("LIVE: SPEAKING", LiveSessionController.notificationTitleForPhase(LiveSessionPhase.SPEAKING))
        assertEquals(78f, LiveSessionController.snapshot.value.audioLevel, 0.01f)

        LiveSessionController.toggleMute()
        assertEquals(LiveSessionPhase.MUTED, LiveSessionController.snapshot.value.phase)
        assertEquals("LIVE: MUTED", LiveSessionController.notificationTitleForPhase(LiveSessionPhase.MUTED))
        assertEquals(0f, LiveSessionController.snapshot.value.audioLevel, 0.01f)

        var shutdownCalled = false
        LiveSessionController.onServiceShutdownRequested = { shutdownCalled = true }
        LiveSessionController.endSession("Done")
        assertTrue(shutdownCalled)
        assertEquals(LiveSessionPhase.STOPPED, LiveSessionController.snapshot.value.phase)
        assertFalse(LiveSessionController.snapshot.value.isServiceRunning)
    }

    @Test
    fun `overlay visibility matrix matches background rules`() {
        // Hidden while IDLE or STOPPED
        assertFalse(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.IDLE,
                showInBackground = true,
                hasOverlayPermission = true,
                isAppLiveScreenVisible = false,
                pausedForScreenOff = false,
            ),
        )
        assertFalse(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.STOPPED,
                showInBackground = true,
                hasOverlayPermission = true,
                isAppLiveScreenVisible = false,
                pausedForScreenOff = false,
            ),
        )
        // Shown in background when active, permitted, and enabled
        assertTrue(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.LISTENING,
                showInBackground = true,
                hasOverlayPermission = true,
                isAppLiveScreenVisible = false,
                pausedForScreenOff = false,
            ),
        )
        // Hidden when LiveVoiceScreen is visible (no double orbs)
        assertFalse(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.SPEAKING,
                showInBackground = true,
                hasOverlayPermission = true,
                isAppLiveScreenVisible = true,
                pausedForScreenOff = false,
            ),
        )
        // Hidden without overlay permission
        assertFalse(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.LISTENING,
                showInBackground = true,
                hasOverlayPermission = false,
                isAppLiveScreenVisible = false,
                pausedForScreenOff = false,
            ),
        )
        // Hidden when user disables background overlay toggle
        assertFalse(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.LISTENING,
                showInBackground = false,
                hasOverlayPermission = true,
                isAppLiveScreenVisible = false,
                pausedForScreenOff = false,
            ),
        )
        // Hidden when paused for screen off
        assertFalse(
            LiveSessionController.shouldShowOverlay(
                isServiceRunning = true,
                phase = LiveSessionPhase.LISTENING,
                showInBackground = true,
                hasOverlayPermission = true,
                isAppLiveScreenVisible = false,
                pausedForScreenOff = true,
            ),
        )
    }

    @Test
    fun `notification actions and switch off word route through controller and bridge`() {
        var muteRequests = 0
        var bargeRequests = 0
        var endReason: String? = null
        var shutdownCalls = 0

        val bridge = object : LiveSessionHostBridge {
            override fun onHostRequestToggleMute() { muteRequests++ }
            override fun onHostRequestBargeIn() { bargeRequests++ }
            override fun onHostRequestEndLive(reason: String) { endReason = reason }
            override fun onHostRequestPauseForCall() = Unit
            override fun onHostRequestResumeFromCall() = Unit
            override fun onHostRequestPauseForScreenOff() = Unit
            override fun onHostRequestResumeFromScreenOff() = Unit
        }
        LiveSessionController.attachHostBridge(bridge)
        LiveSessionController.onServiceShutdownRequested = { shutdownCalls++ }
        LiveSessionController.startSession(hasOverlayPermission = true)

        assertTrue(LiveSessionController.handleNotificationAction(LiveSessionController.ACTION_TOGGLE_MUTE))
        assertEquals(1, muteRequests)

        LiveSessionController.transitionTo(LiveSessionPhase.SPEAKING)
        assertTrue(LiveSessionController.handleNotificationAction(LiveSessionController.ACTION_BARGE_IN))
        assertEquals(1, bargeRequests)

        LiveSessionController.handleSwitchOffWord("Sleep ZIO")
        assertTrue(endReason.orEmpty().contains("Sleep ZIO"))

        assertTrue(LiveSessionController.handleNotificationAction(LiveSessionController.ACTION_END_LIVE))
        assertEquals("Ended from notification", endReason)

        assertFalse(LiveSessionController.handleNotificationAction("unknown.action"))

        // Without host bridge, switch-off terminates service directly
        LiveSessionController.detachHostBridge(bridge)
        LiveSessionController.handleSwitchOffWord("Power off")
        assertEquals(1, shutdownCalls)
        assertEquals(LiveSessionPhase.STOPPED, LiveSessionController.snapshot.value.phase)
        assertFalse(LiveSessionController.snapshot.value.isServiceRunning)
    }

    @Test
    fun `call pause resume and screen off honor keepLiveRunningWhenScreenOff`() {
        LiveSessionController.startSession(hasOverlayPermission = true)
        LiveSessionController.transitionTo(LiveSessionPhase.SPEAKING)

        // Incoming phone call pauses session cleanly and restores prior phase
        LiveSessionController.pauseForIncomingCall()
        assertTrue(LiveSessionController.snapshot.value.pausedForCall)
        assertEquals(LiveSessionPhase.MUTED, LiveSessionController.snapshot.value.phase)

        LiveSessionController.resumeFromCall()
        assertFalse(LiveSessionController.snapshot.value.pausedForCall)
        assertEquals(LiveSessionPhase.SPEAKING, LiveSessionController.snapshot.value.phase)

        // Default keepLiveRunningWhenScreenOff = true keeps session active
        LiveSessionController.onScreenOff()
        assertFalse(LiveSessionController.snapshot.value.pausedForScreenOff)
        assertEquals(LiveSessionPhase.SPEAKING, LiveSessionController.snapshot.value.phase)

        // Turning keepLiveRunningWhenScreenOff OFF pauses on screen off and resumes on screen on
        LiveSessionController.setOverlaySettings(
            LiveOverlaySettings(keepLiveRunningWhenScreenOff = false),
        )
        LiveSessionController.onScreenOff()
        assertTrue(LiveSessionController.snapshot.value.pausedForScreenOff)
        assertEquals(LiveSessionPhase.MUTED, LiveSessionController.snapshot.value.phase)
        assertFalse(LiveSessionController.snapshot.value.shouldShowOverlay)

        LiveSessionController.onScreenOn()
        assertFalse(LiveSessionController.snapshot.value.pausedForScreenOff)
        assertEquals(LiveSessionPhase.SPEAKING, LiveSessionController.snapshot.value.phase)
    }

    @Test
    fun `floating orb settings default properly and persist across ViewModel recreation`() {
        val vm = VoiceEngineViewModel(app)
        val defaults = vm.uiState.value.settings
        assertTrue(defaults.showLowerScreenOrbInBackground)
        assertTrue(defaults.keepLiveRunningWhenScreenOff)
        assertTrue(defaults.showLiveSubtitlePill)
        assertEquals(FloatingOrbSize.STANDARD, defaults.floatingOrbSize)
        assertEquals(24, defaults.floatingOrbBottomMarginDp)

        vm.setShowLowerScreenOrbInBackground(false)
        vm.setKeepLiveRunningWhenScreenOff(false)
        vm.setShowLiveSubtitlePill(false)
        vm.setFloatingOrbSize(FloatingOrbSize.LARGE)
        vm.setFloatingOrbBottomMarginDp(84)

        val restored = VoiceEngineViewModel(app)
        val saved = restored.uiState.value.settings
        assertFalse(saved.showLowerScreenOrbInBackground)
        assertFalse(saved.keepLiveRunningWhenScreenOff)
        assertFalse(saved.showLiveSubtitlePill)
        assertEquals(FloatingOrbSize.LARGE, saved.floatingOrbSize)
        assertEquals(84, saved.floatingOrbBottomMarginDp)

        // Clamping margin bounds
        restored.setFloatingOrbBottomMarginDp(250)
        assertEquals(120, restored.uiState.value.settings.floatingOrbBottomMarginDp)
        restored.setFloatingOrbBottomMarginDp(-10)
        assertEquals(0, restored.uiState.value.settings.floatingOrbBottomMarginDp)
    }

    @Test
    fun `manifest declares LiveVoiceForegroundService with microphone type and not exported`() {
        val component = ComponentName(app, LiveVoiceForegroundService::class.java)
        val info = app.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
        assertFalse(info.exported)
        assertTrue(
            "Expected FOREGROUND_SERVICE_TYPE_MICROPHONE flag",
            (info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0,
        )
    }
}
