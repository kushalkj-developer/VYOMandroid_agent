package com.example

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.live.LiveSessionController
import com.example.voice.AfterAutoOffAction
import com.example.voice.SherpaBpeTokenizer
import com.example.voice.SherpaWakeState
import com.example.voice.SherpaWakeWordController
import com.example.voice.SherpaWakeWordService
import com.example.voice.SwitchOffWordMatcher
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract
import com.example.voice.WakeWordSensitivity
import com.example.voice.WakeWordStandbyPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SherpaWakeAndAutoOffTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        LiveSessionController.resetForTest()
        SherpaWakeWordController.setWakeWordEnabled(app, false)
    }

    @After
    fun tearDown() {
        SherpaWakeWordController.setWakeWordEnabled(app, false)
        SherpaWakeWordController.onStage1EnabledChangedFromAutoOff = null
        LiveSessionController.resetForTest()
        app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `manifest declares SherpaWakeWordService with microphone foreground service type`() {
        val component = ComponentName(app, SherpaWakeWordService::class.java)
        val info = app.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
        assertFalse(info.exported)
        assertTrue(
            "Expected FOREGROUND_SERVICE_TYPE_MICROPHONE flag",
            (info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0,
        )
    }

    @Test
    fun `bpe tokenizer loads real bundled model and encodes custom wake phrases with sensitivity thresholds`() {
        val tokenizer = SherpaBpeTokenizer.fromAssets(app)

        val helloWorld = tokenizer.tokenizePhrase("Hello World", WakeWordSensitivity.MEDIUM)
        assertTrue(helloWorld.isValid)
        assertEquals("▁HE LL O ▁WORLD", helloWorld.tokensLine)
        assertEquals("▁HE LL O ▁WORLD :1.50 #0.25 @Hello_World", helloWorld.keywordSpecLine)

        val heyVyom = tokenizer.tokenizePhrase("Hey Vyom", WakeWordSensitivity.LOW)
        assertTrue(heyVyom.isValid)
        assertEquals("▁HE Y ▁ V Y OM", heyVyom.tokensLine)
        assertTrue(heyVyom.keywordSpecLine.contains(":1.00 #0.40 @Hey_Vyom"))

        val heyKushal = tokenizer.tokenizePhrase("Hey Kushal", WakeWordSensitivity.HIGH)
        assertTrue(heyKushal.isValid)
        assertEquals("▁HE Y ▁K U SH AL", heyKushal.tokensLine)
        assertTrue(heyKushal.keywordSpecLine.contains(":2.00 #0.15 @Hey_Kushal"))
    }

    @Test
    fun `wake word defaults off, reloads custom phrase without restart, and enforces screen-off gate`() {
        val initial = SherpaWakeWordController.loadFromPrefs(app)
        assertFalse(initial.enabled)
        assertEquals(SherpaWakeState.OFF, initial.state)
        assertFalse(initial.isMicHardwareOpen)

        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val vm = VoiceEngineViewModel(app)
        vm.setWakeWordEnabled(true)
        assertTrue(vm.uiState.value.settings.wakeWordEnabled)
        assertTrue(SherpaWakeWordController.snapshot.value.enabled)

        // Update phrase and sensitivity dynamically at runtime
        assertTrue(vm.setWakePhrase("Hey Kushal"))
        assertEquals("Hey Kushal", SherpaWakeWordController.snapshot.value.wakePhrase)
        assertEquals("▁HE Y ▁K U SH AL", SherpaWakeWordController.snapshot.value.bpeTokensPreview)

        vm.setWakeSensitivity(WakeWordSensitivity.HIGH)
        assertEquals(WakeWordSensitivity.HIGH, SherpaWakeWordController.snapshot.value.sensitivity)

        // Screen OFF gate always blocks hardware mic
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        Shadows.shadowOf(pm).setIsInteractive(false)
        assertEquals(SherpaWakeState.PAUSED_SCREEN_OFF, SherpaWakeWordController.evaluateStandbyGate(app))
        Shadows.shadowOf(pm).setIsInteractive(true)
        assertEquals(SherpaWakeState.LISTENING, SherpaWakeWordController.evaluateStandbyGate(app))

        // Turning Wake Word OFF immediately closes Stage-1 mic state
        vm.setWakeWordEnabled(false)
        assertFalse(vm.uiState.value.settings.wakeWordEnabled)
        assertEquals(SherpaWakeState.OFF, SherpaWakeWordController.snapshot.value.state)
        assertFalse(SherpaWakeWordController.snapshot.value.isMicHardwareOpen)
    }

    @Test
    fun `auto off post-shutdown action respects RESUME_WAKE_WORD and FULL_OFF`() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val vm = VoiceEngineViewModel(app)

        vm.setWakeWordEnabled(true)
        vm.setAfterAutoOffAction(AfterAutoOffAction.RESUME_WAKE_WORD)
        SherpaWakeWordController.onStage2LiveStarting(app)
        assertEquals(SherpaWakeState.PAUSED_LIVE_ACTIVE, SherpaWakeWordController.snapshot.value.state)
        assertFalse(SherpaWakeWordController.snapshot.value.isMicHardwareOpen)

        // Auto-Off with RESUME_WAKE_WORD keeps Wake Word enabled for re-arming
        SherpaWakeWordController.onStage2LiveEnded(app, endedByAutoOff = true)
        assertTrue(SherpaWakeWordController.snapshot.value.enabled)

        // Auto-Off with FULL_OFF turns Wake Word completely OFF (zero mic)
        vm.setAfterAutoOffAction(AfterAutoOffAction.FULL_OFF)
        SherpaWakeWordController.onStage2LiveStarting(app)
        SherpaWakeWordController.onStage2LiveEnded(app, endedByAutoOff = true)
        assertFalse(SherpaWakeWordController.snapshot.value.enabled)
        assertEquals(SherpaWakeState.OFF, SherpaWakeWordController.snapshot.value.state)
        assertFalse(SherpaWakeWordController.snapshot.value.isMicHardwareOpen)
        assertFalse(vm.uiState.value.settings.wakeWordEnabled)
    }

    @Test
    fun `strict auto off rejects half phrases and casual conversation while triggering on exact full phrase`() {
        val vm = VoiceEngineViewModel(app)
        assertEquals("Vyom band ho ja", vm.uiState.value.settings.primaryAutoOffPhrase)

        // Full phrase triggers
        assertEquals("Vyom band ho ja", vm.matchesActiveSwitchOffWord("Vyom band ho ja"))
        assertEquals("Vyom band ho ja", vm.matchesActiveSwitchOffWord("okay vyom band ho ja"))

        // Half phrases MUST NOT trigger
        assertNull(vm.matchesActiveSwitchOffWord("Vyom"))
        assertNull(vm.matchesActiveSwitchOffWord("band ho ja"))
        assertNull(vm.matchesActiveSwitchOffWord("band ho"))

        // Casual conversation containing words MUST NOT trigger
        assertNull(vm.matchesActiveSwitchOffWord("bhai abhi vyom band ho ja bolne ki zarurat nahi hai"))
        assertNull(vm.matchesActiveSwitchOffWord("kal main jaldi go to sleep kar raha hoon"))
        assertNull(vm.matchesActiveSwitchOffWord("don't sleep vyom keep helping me"))

        // Custom primary Auto-Off phrase + policy persist across ViewModel recreation
        assertTrue(vm.setPrimaryAutoOffPhrase("Sona hai ab"))
        vm.setWakeStandbyPolicy(WakeWordStandbyPolicy.SCREEN_ON_OR_CHARGING)
        assertEquals("Sona hai ab", vm.matchesActiveSwitchOffWord("Sona hai ab!"))
        assertNull(vm.matchesActiveSwitchOffWord("Sona hai"))

        val recreated = VoiceEngineViewModel(app)
        assertEquals("Sona hai ab", recreated.uiState.value.settings.primaryAutoOffPhrase)
        assertEquals(WakeWordStandbyPolicy.SCREEN_ON_OR_CHARGING, recreated.uiState.value.settings.wakeStandbyPolicy)

        // Perform switch off stops active Live / Listening cleanly
        recreated.onAssistTriggered()
        assertTrue(recreated.uiState.value.isListening)
        recreated.performSwitchOff(reason = "Auto-Off: Sona hai ab", speakSignOff = false)
        assertFalse(recreated.uiState.value.isListening)
        assertFalse(recreated.uiState.value.liveState.active)
        assertEquals(VoiceEngineStatus.IDLE, recreated.uiState.value.status)
    }

    @Test
    fun `SwitchOffWordMatcher strict matching prevents partial overlaps`() {
        assertTrue(SwitchOffWordMatcher.matches("Go to sleep", "Go to sleep"))
        assertTrue(SwitchOffWordMatcher.matches("go to sleep please", "Go to sleep"))
        assertFalse(SwitchOffWordMatcher.matches("go to", "Go to sleep"))
        assertFalse(SwitchOffWordMatcher.matches("sleep", "Go to sleep"))
        assertFalse(SwitchOffWordMatcher.matches("I need to go to sleep early tonight", "Go to sleep"))
    }
}
