package com.example

import android.app.Application
import android.app.Notification
import android.app.admin.DevicePolicyManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.admin.JarvisAdminPrefs
import com.example.admin.JarvisDeviceAdminManager
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.live.JarvisTask
import com.example.live.JarvisTasksCodec
import com.example.live.LiveMediaResolver
import com.example.live.VoiceStylePreset
import com.example.system.CapturedNotification
import com.example.system.HandoffHudSnapshot
import com.example.system.HandoffSnapshotCodec
import com.example.system.JarvisSoundCue
import com.example.system.JarvisSoundFx
import com.example.system.NotificationContextFilter
import com.example.system.OfflineFallbackResponder
import com.example.ui.theme.OrbThemeMode
import com.example.ui.theme.toPalette
import com.example.voice.AssistantTone
import com.example.voice.SpeechRatePreset
import com.example.voice.SpeechTextChunker
import com.example.voice.TargetFps
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
    }

    @Test
    fun `wake word matcher handles custom phrases, exit commands, and normalization`() {
        assertTrue(WakeWordMatcher.matches("Hey, Jarvis!", "Hey Jarvis"))
        assertTrue(WakeWordMatcher.matches("okay heyjarvis open now", "Hey Jarvis"))
        assertTrue(WakeWordMatcher.matches("jarvis core wake up", "Jarvis Core"))
        assertFalse(WakeWordMatcher.matches("hello world", "Hey Jarvis"))
        assertFalse(WakeWordMatcher.matches("Hey Jarvis", "   "))
        assertEquals("open settings", WakeWordMatcher.stripWakePhrase("Hey Jarvis, open settings", "Hey Jarvis"))
        assertTrue(WakeWordMatcher.matches("Hey, VYOM!", "Hey VYOM"))
        assertTrue(WakeWordMatcher.isExitCommand("Stop listening!"))
        assertTrue(WakeWordMatcher.isExitCommand("Goodbye VYOM"))
        assertTrue(WakeWordMatcher.isExitCommand("Goodbye Jarvis"))
        assertFalse(WakeWordMatcher.isExitCommand("What is the weather?"))
    }

    @Test
    fun `speech chunker cleans markdown and splits streaming sentences cleanly`() {
        val buf = StringBuilder("**All systems** are nominal. Ready when ")
        val chunks = SpeechTextChunker.drainSpeakableChunks(buf)
        assertEquals(listOf("All systems are nominal."), chunks)
        assertEquals("Ready when ", buf.toString())

        buf.append("you are!")
        val tail = SpeechTextChunker.flushRemaining(buf)
        assertEquals("Ready when you are!", tail)
        assertNull(SpeechTextChunker.flushRemaining(buf))
    }

    @Test
    fun `device command handler parses lock, security scan, intruder check, torch, and battery commands`() {
        assertEquals(LocalDeviceCommand.LockDevice, VoiceDeviceCommandHandler.parse("Lock my phone!"))
        assertEquals(LocalDeviceCommand.LockDevice, VoiceDeviceCommandHandler.parse("activate lockdown"))
        assertEquals(LocalDeviceCommand.SecurityAudit, VoiceDeviceCommandHandler.parse("Run security scan"))
        assertEquals(LocalDeviceCommand.IntruderCheck, VoiceDeviceCommandHandler.parse("Any failed unlocks?"))
        assertEquals(LocalDeviceCommand.ClearIntrusionLog, VoiceDeviceCommandHandler.parse("Clear intrusion log"))
        assertEquals(LocalDeviceCommand.SetTorch(true), VoiceDeviceCommandHandler.parse("Turn on the flashlight"))
        assertEquals(LocalDeviceCommand.SetTorch(false), VoiceDeviceCommandHandler.parse("flashlight off"))
        assertEquals(LocalDeviceCommand.BatteryStatus, VoiceDeviceCommandHandler.parse("Check battery level"))
        assertEquals(LocalDeviceCommand.OpenAdminSettings, VoiceDeviceCommandHandler.parse("Enable device admin"))
        assertNull(VoiceDeviceCommandHandler.parse("Tell me about Mars"))
    }

    @Test
    fun `device command handler parses app launcher, timers, alarms, volume, media, briefing, and notes`() {
        assertEquals(LocalDeviceCommand.OpenApp("youtube"), VoiceDeviceCommandHandler.parse("Open YouTube"))
        assertEquals(LocalDeviceCommand.SetTimer(300), VoiceDeviceCommandHandler.parse("Set a timer for 5 minutes"))
        assertEquals(LocalDeviceCommand.SetTimer(45), VoiceDeviceCommandHandler.parse("Timer for 45 seconds"))
        assertEquals(LocalDeviceCommand.SetAlarm(7, 30), VoiceDeviceCommandHandler.parse("Set an alarm for 7:30 am"))
        assertEquals(LocalDeviceCommand.SetAlarm(20, 15), VoiceDeviceCommandHandler.parse("Wake me up at 8:15 pm"))
        assertEquals(LocalDeviceCommand.SetVolumePercent(65), VoiceDeviceCommandHandler.parse("Set volume to 65 percent"))
        assertEquals(LocalDeviceCommand.VolumeUp, VoiceDeviceCommandHandler.parse("Volume up"))
        assertEquals(LocalDeviceCommand.MediaNext, VoiceDeviceCommandHandler.parse("Next track"))
        assertEquals(LocalDeviceCommand.TimeNow, VoiceDeviceCommandHandler.parse("What time is it?"))
        assertEquals(LocalDeviceCommand.MorningBriefing, VoiceDeviceCommandHandler.parse("Good morning Jarvis"))
        assertEquals(
            LocalDeviceCommand.RememberNote("I parked on Level B2"),
            VoiceDeviceCommandHandler.parse("Remember that I parked on Level B2"),
        )
        assertEquals(LocalDeviceCommand.RecallNotes, VoiceDeviceCommandHandler.parse("Read my notes"))
        assertEquals(LocalDeviceCommand.ClearNotes, VoiceDeviceCommandHandler.parse("Clear my notes"))
    }

    @Test
    fun `device admin manager builds valid activation intent and tracks failed unlock log`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = JarvisDeviceAdminManager(context)

        val intent = manager.buildActivationIntent()
        assertEquals(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN, intent.action)
        assertTrue(intent.hasExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN))
        assertTrue(intent.hasExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION))

        JarvisAdminPrefs.recordFailedAttempt(context, 123456L)
        assertEquals(1, manager.getSecuritySnapshot().failedUnlockCount)
        assertTrue(manager.getSecuritySnapshot().pendingIntrusionAlert)

        manager.clearFailedAttemptLog()
        assertEquals(0, manager.getSecuritySnapshot().failedUnlockCount)
        assertFalse(manager.getSecuritySnapshot().pendingIntrusionAlert)
    }

    @Test
    fun `viewModel persists wake phrase, fps, tts, and security preferences`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        assertEquals("Hey VYOM", vm.uiState.value.settings.wakePhrase)
        assertFalse(vm.setWakePhrase("   "))
        assertTrue(vm.setWakePhrase("  Hey   Gemini  "))
        assertEquals("Hey Gemini", vm.uiState.value.settings.wakePhrase)

        vm.setTargetFps(TargetFps.FPS_30)
        assertEquals(TargetFps.FPS_30, vm.uiState.value.settings.targetFps)

        vm.setTtsEnabled(false)
        assertFalse(vm.uiState.value.settings.ttsEnabled)
        vm.setTtsEnabled(true)
        assertTrue(vm.uiState.value.settings.ttsEnabled)

        vm.setAutoListenAfterReply(false)
        assertFalse(vm.uiState.value.settings.autoListenAfterReply)
        vm.setSpeechRate(SpeechRatePreset.RAPID.rate)
        assertEquals(SpeechRatePreset.RAPID.rate, vm.uiState.value.settings.speechRate, 0.01f)

        vm.setVoiceLockEnabled(false)
        assertFalse(vm.uiState.value.settings.voiceLockEnabled)
        vm.setIntrusionBriefingEnabled(false)
        assertFalse(vm.uiState.value.settings.intrusionBriefingEnabled)

        // Continuous background wake-word standby has been replaced by Power-Button Assistant.
        vm.setWakeWordEnabled(true)
        assertFalse(vm.uiState.value.settings.wakeWordEnabled)
        assertEquals(VoiceEngineStatus.IDLE, vm.uiState.value.status)

        vm.onAssistTriggered()
        assertTrue(vm.uiState.value.isListening)
        vm.stop()
        assertEquals(VoiceEngineStatus.IDLE, vm.uiState.value.status)

        vm.resetWakePhraseToDefault()
        assertEquals("Hey VYOM", vm.uiState.value.settings.wakePhrase)
    }

    @Test
    fun `viewModel persists persona, saved memory notes, and sub-branch skill toggles`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setUserName("  Tony  ")
        vm.setUserCity("  Malibu  ")
        vm.setAssistantTone(AssistantTone.WITTY)
        assertEquals("Tony", vm.uiState.value.settings.userName)
        assertEquals("Malibu", vm.uiState.value.settings.userCity)
        assertEquals(AssistantTone.WITTY, vm.uiState.value.settings.assistantTone)

        assertFalse(vm.addMemoryNote("   "))
        assertTrue(vm.addMemoryNote("Gate code is 4812"))
        assertTrue(vm.addMemoryNote("Flight departs at 07:30"))
        assertEquals(listOf("Gate code is 4812", "Flight departs at 07:30"), vm.uiState.value.savedNotes)
        vm.removeMemoryNote(0)
        assertEquals(listOf("Flight departs at 07:30"), vm.uiState.value.savedNotes)
        vm.clearMemoryNotes()
        assertTrue(vm.uiState.value.savedNotes.isEmpty())

        vm.setAppLauncherEnabled(false)
        vm.setAlarmsTimersEnabled(false)
        vm.setMediaControlsEnabled(false)
        vm.setDailyBriefingEnabled(false)
        vm.setVisionEnabled(false)
        vm.setRoutinesEnabled(false)
        vm.setWeatherEnabled(false)
        vm.setNotificationReaderEnabled(false)

        val recreated = VoiceEngineViewModel(app)
        assertEquals("Tony", recreated.uiState.value.settings.userName)
        assertEquals("Malibu", recreated.uiState.value.settings.userCity)
        assertEquals(AssistantTone.WITTY, recreated.uiState.value.settings.assistantTone)
        assertFalse(recreated.uiState.value.settings.appLauncherEnabled)
        assertFalse(recreated.uiState.value.settings.alarmsTimersEnabled)
        assertFalse(recreated.uiState.value.settings.mediaControlsEnabled)
        assertFalse(recreated.uiState.value.settings.dailyBriefingEnabled)
        assertFalse(recreated.uiState.value.settings.visionEnabled)
        assertFalse(recreated.uiState.value.settings.routinesEnabled)
        assertFalse(recreated.uiState.value.settings.weatherEnabled)
        assertFalse(recreated.uiState.value.settings.notificationReaderEnabled)
    }

    @Test
    fun `device command handler parses weather, navigation, and notification catch-up commands`() {
        assertEquals(LocalDeviceCommand.CheckWeather(null), VoiceDeviceCommandHandler.parse("What's the weather?"))
        assertEquals(LocalDeviceCommand.CheckWeather("Tokyo"), VoiceDeviceCommandHandler.parse("Weather in Tokyo"))
        assertEquals(LocalDeviceCommand.NavigateTo("Central Park"), VoiceDeviceCommandHandler.parse("Navigate to Central Park"))
        assertEquals(LocalDeviceCommand.ReadNotifications, VoiceDeviceCommandHandler.parse("Read my notifications"))
        assertEquals(LocalDeviceCommand.ReadNotifications, VoiceDeviceCommandHandler.parse("Catch me up"))
        assertEquals(LocalDeviceCommand.ClearNotifications, VoiceDeviceCommandHandler.parse("Clear notifications"))
    }

    @Test
    fun `routines codec and viewModel manage starter and custom routines cleanly`() {
        val starter = com.example.system.JarvisRoutinesCodec.STARTER_ROUTINES
        assertEquals("Morning Kickoff", com.example.system.JarvisRoutinesCodec.findMatchingRoutine("run morning kickoff", starter)?.title)
        assertNull(com.example.system.JarvisRoutinesCodec.findMatchingRoutine("random chat", starter))

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        val initialCount = vm.uiState.value.routines.size
        assertTrue(initialCount >= 3)

        val created = vm.addRoutine(
            title = "Night Watch",
            triggerPhrase = "night watch",
            actions = listOf(com.example.system.RoutineAction.TORCH_OFF, com.example.system.RoutineAction.MUTE_MEDIA),
        )
        assertTrue(created != null)
        assertEquals(initialCount + 1, vm.uiState.value.routines.size)

        vm.toggleRoutineEnabled(created!!.id, false)
        assertFalse(vm.uiState.value.routines.first { it.id == created.id }.enabled)

        vm.deleteRoutine(created.id)
        assertEquals(initialCount, vm.uiState.value.routines.size)
    }

    @Test
    fun `device command handler parses smart clipboard and desk dock commands`() {
        assertEquals(LocalDeviceCommand.ExplainClipboard, VoiceDeviceCommandHandler.parse("Explain what I copied"))
        assertEquals(LocalDeviceCommand.ExplainClipboard, VoiceDeviceCommandHandler.parse("Read my clipboard"))
        assertEquals(LocalDeviceCommand.TranslateClipboard(null), VoiceDeviceCommandHandler.parse("Translate clipboard"))
        assertEquals(LocalDeviceCommand.TranslateClipboard("Spanish"), VoiceDeviceCommandHandler.parse("Translate clipboard to Spanish"))
        assertEquals(LocalDeviceCommand.SaveClipboardToNotes, VoiceDeviceCommandHandler.parse("Save clipboard to notes"))
        assertEquals(LocalDeviceCommand.OpenDeskDock, VoiceDeviceCommandHandler.parse("Open desk dock"))
        assertEquals(LocalDeviceCommand.OpenDeskDock, VoiceDeviceCommandHandler.parse("Nightstand mode"))
    }

    @Test
    fun `sound fx synthesizer and orb theme palettes are valid for all entries`() {
        JarvisSoundCue.entries.forEach { cue ->
            val pcm = JarvisSoundFx.synthesizePcm(cue)
            assertTrue("Expected non-empty PCM for $cue", pcm.size > 500)
            assertTrue("Expected non-silent signal for $cue", pcm.any { it.toInt() != 0 })
        }

        val primaries = OrbThemeMode.entries.map { mode ->
            val palette = mode.toPalette()
            assertEquals(mode, palette.mode)
            palette.primary
        }.toSet()
        assertEquals(OrbThemeMode.entries.size, primaries.size)
    }

    @Test
    fun `viewModel persists orb theme, alert mode, sound fx, smart clipboard, and desk dock dim`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setOrbTheme(OrbThemeMode.ARC_CYAN)
        vm.setAutoLockdownAlert(false)
        vm.setSoundFxEnabled(false)
        vm.setSmartClipboardEnabled(false)
        vm.setDeskDockDimEnabled(false)

        val recreated = VoiceEngineViewModel(app)
        assertEquals(OrbThemeMode.ARC_CYAN, recreated.uiState.value.settings.orbTheme)
        assertFalse(recreated.uiState.value.settings.autoLockdownAlert)
        assertFalse(recreated.uiState.value.settings.soundFxEnabled)
        assertFalse(recreated.uiState.value.settings.smartClipboardEnabled)
        assertFalse(recreated.uiState.value.settings.deskDockDimEnabled)
    }

    @Test
    fun `notification context filter silences non-urgent alerts when busy and surfaces urgent ones`() {
        val alerts = listOf(
            CapturedNotification("1", "SocialApp", "New like", "Someone liked your post", 100L),
            CapturedNotification("2", "Bank", "OTP Code", "Your verification code is 492011", 200L),
            CapturedNotification("3", "Phone", "Incoming Call", "Mom calling", 300L, category = Notification.CATEGORY_CALL),
            CapturedNotification("4", "Chat", "Boss", "Deploy window moved", 400L),
        )

        val summary = NotificationContextFilter.summarize(
            notifications = alerts,
            busyModeEnabled = true,
            busyContext = "in a meeting",
            customUrgentKeywords = "deploy, flight",
        )
        assertEquals(3, summary.urgent.size)
        assertEquals(1, summary.silenced.size)
        assertTrue(summary.spokenText.contains("in a meeting"))
        assertTrue(summary.spokenText.contains("1 non-urgent alert is silenced"))
        assertFalse(summary.spokenText.contains("SocialApp"))

        val offSummary = NotificationContextFilter.summarize(
            notifications = alerts,
            busyModeEnabled = false,
            busyContext = "in a meeting",
        )
        assertEquals(4, offSummary.urgent.size)
        assertTrue(offSummary.silenced.isEmpty())
    }

    @Test
    fun `offline fallback responder handles status, help, cached weather, and fallback replies`() {
        val statusReply = OfflineFallbackResponder.buildReply(
            query = "status report",
            batteryPercent = 84,
            charging = true,
            noteCount = 3,
            failedUnlockCount = 0,
            cachedWeatherSummary = null,
            manualOfflineForced = true,
        )
        assertTrue(statusReply.contains("84 percent"))
        assertTrue(statusReply.contains("Offline mode is enabled"))

        val helpReply = OfflineFallbackResponder.buildReply(
            query = "what can you do",
            batteryPercent = 84,
            charging = false,
            noteCount = 0,
            failedUnlockCount = 0,
            cachedWeatherSummary = null,
            manualOfflineForced = false,
        )
        assertTrue(helpReply.contains("No internet connection"))
        assertTrue(helpReply.contains("timers"))

        val weatherReply = OfflineFallbackResponder.buildReply(
            query = "weather",
            batteryPercent = 84,
            charging = false,
            noteCount = 0,
            failedUnlockCount = 0,
            cachedWeatherSummary = "Austin is Clear, 24°C",
            manualOfflineForced = true,
        )
        assertTrue(weatherReply.contains("Austin is Clear"))
    }

    @Test
    fun `handoff snapshot codec round-trips theme and busy context`() {
        val snap = HandoffHudSnapshot(
            status = "IDLE",
            orbThemeName = "Arc Cyan",
            orbPrimaryHex = "#00C8FF",
            orbAccentHex = "#9BF6FF",
            alertActive = false,
            offlineMode = true,
            busyMode = true,
            busyContext = "Coding sprint",
            transcript = "You: status",
            assistantReply = "Standing by.",
            weatherSummary = "Tokyo 19°C · Clear",
            batteryPercent = 91,
            batteryCharging = true,
            failedUnlockCount = 0,
            noteCount = 2,
        )
        val json = HandoffSnapshotCodec.encodeJson(snap)
        val decoded = HandoffSnapshotCodec.decodeThemeAndBusy(json)
        assertEquals(Triple("Arc Cyan", true, "Coding sprint"), decoded)
        assertNull(HandoffSnapshotCodec.decodeThemeAndBusy("not valid json"))
    }

    @Test
    fun `device command handler parses busy mode, offline mode, and desktop handoff commands`() {
        assertEquals(
            LocalDeviceCommand.EnableBusyMode("a meeting"),
            VoiceDeviceCommandHandler.parse("I'm busy in a meeting"),
        )
        assertEquals(
            LocalDeviceCommand.EnableBusyMode(null),
            VoiceDeviceCommandHandler.parse("Enable busy mode"),
        )
        assertEquals(LocalDeviceCommand.DisableBusyMode, VoiceDeviceCommandHandler.parse("Turn off busy mode"))
        assertEquals(LocalDeviceCommand.DisableBusyMode, VoiceDeviceCommandHandler.parse("I am free"))
        assertEquals(LocalDeviceCommand.ReadNotifications, VoiceDeviceCommandHandler.parse("Any urgent alerts?"))
        assertEquals(LocalDeviceCommand.EnableOfflineMode, VoiceDeviceCommandHandler.parse("Go offline"))
        assertEquals(LocalDeviceCommand.DisableOfflineMode, VoiceDeviceCommandHandler.parse("Go back online"))
        assertEquals(LocalDeviceCommand.StartDesktopHandoff, VoiceDeviceCommandHandler.parse("Hand off to desktop"))
        assertEquals(LocalDeviceCommand.StopDesktopHandoff, VoiceDeviceCommandHandler.parse("Stop desktop handoff"))
    }

    @Test
    fun `viewModel persists busy context, urgent keywords, manual offline mode, and auto-dock setting`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setBusyModeEnabled(true)
        vm.setBusyContext("Deep coding sprint")
        vm.setUrgentKeywords("deploy, server, mom")
        vm.setManualOfflineMode(true)
        vm.setAutoDockOnCharge(false)

        val recreated = VoiceEngineViewModel(app)
        assertTrue(recreated.uiState.value.settings.busyModeEnabled)
        assertEquals("Deep coding sprint", recreated.uiState.value.settings.busyContext)
        assertEquals("deploy, server, mom", recreated.uiState.value.settings.urgentKeywords)
        assertTrue(recreated.uiState.value.settings.manualOfflineMode)
        assertTrue(recreated.uiState.value.isEffectivelyOffline)
        assertFalse(recreated.uiState.value.settings.autoDockOnCharge)
    }

    @Test
    fun `voice style presets and tasks codec work cleanly`() {
        assertTrue(VoiceStylePreset.entries.size >= 4)
        VoiceStylePreset.entries.forEach { preset ->
            assertTrue(preset.pitch in 0.7f..1.3f)
            assertEquals("en", preset.toLocale().language)
        }

        val tasks = listOf(
            JarvisTask(id = "t1", title = "Review PR", completed = false, createdAtMillis = 1000L),
            JarvisTask(id = "t2", title = "Ship APK", completed = true, createdAtMillis = 2000L),
        )
        val encoded = JarvisTasksCodec.encodeJson(tasks)
        val decoded = JarvisTasksCodec.decodeJson(encoded)
        assertEquals(tasks, decoded)
        assertTrue(JarvisTasksCodec.decodeJson("not json").isEmpty())
    }

    @Test
    fun `youtube video id extractor parses watch, short, shorts, and live links`() {
        assertEquals("dQw4w9WgXcQ", LiveMediaResolver.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", LiveMediaResolver.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=42"))
        assertEquals("dQw4w9WgXcQ", LiveMediaResolver.extractYouTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", LiveMediaResolver.extractYouTubeVideoId("https://www.youtube.com/live/dQw4w9WgXcQ"))
        assertNull(LiveMediaResolver.extractYouTubeVideoId("https://example.com/video"))
    }

    @Test
    fun `device command handler parses live mode, calendar, and task commands`() {
        assertEquals(LocalDeviceCommand.OpenLiveMode, VoiceDeviceCommandHandler.parse("Start live mode"))
        assertEquals(LocalDeviceCommand.OpenLiveMode, VoiceDeviceCommandHandler.parse("Gemini live"))
        assertEquals(LocalDeviceCommand.CloseLiveMode, VoiceDeviceCommandHandler.parse("Exit live mode"))
        assertEquals(
            LocalDeviceCommand.AddCalendarEvent("Dentist appointment tomorrow"),
            VoiceDeviceCommandHandler.parse("Schedule Dentist appointment tomorrow"),
        )
        assertEquals(
            LocalDeviceCommand.AddCalendarEvent("Team sync"),
            VoiceDeviceCommandHandler.parse("Create calendar event Team sync"),
        )
        assertEquals(
            LocalDeviceCommand.AddTask("Buy coffee beans"),
            VoiceDeviceCommandHandler.parse("Add task Buy coffee beans"),
        )
        assertEquals(LocalDeviceCommand.ListTasks, VoiceDeviceCommandHandler.parse("Show my tasks"))
        assertEquals(
            LocalDeviceCommand.CompleteTask("coffee"),
            VoiceDeviceCommandHandler.parse("Mark task coffee done"),
        )
        assertEquals(LocalDeviceCommand.ClearTasks, VoiceDeviceCommandHandler.parse("Clear all tasks"))
    }

    @Test
    fun `viewModel persists voice style, low latency live mode, tasks, and live pause lifecycle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setVoiceStyle(VoiceStylePreset.UK_BUTLER)
        vm.setLowLatencyLiveMode(false)
        val created = vm.addTask("Prepare keynote")
        assertTrue(created != null)
        assertEquals(1, vm.uiState.value.tasks.size)

        vm.toggleTaskDone(created!!.id)
        assertTrue(vm.uiState.value.tasks.first().completed)

        val recreated = VoiceEngineViewModel(app)
        assertEquals(VoiceStylePreset.UK_BUTLER, recreated.uiState.value.settings.voiceStyle)
        assertFalse(recreated.uiState.value.settings.lowLatencyLiveMode)
        assertEquals("Prepare keynote", recreated.uiState.value.tasks.first().title)
        assertTrue(recreated.uiState.value.tasks.first().completed)

        recreated.enterLiveMode()
        assertTrue(recreated.uiState.value.liveState.active)
        recreated.toggleLiveMicMute()
        assertTrue(recreated.uiState.value.liveState.micMuted)
        recreated.toggleLivePause()
        assertTrue(recreated.uiState.value.liveState.paused)
        recreated.exitLiveMode()
        assertFalse(recreated.uiState.value.liveState.active)
        assertFalse(recreated.uiState.value.liveState.heavyToolsPaused)
        assertFalse(recreated.uiState.value.liveState.cameraSharing)

        recreated.clearTasks()
        assertTrue(recreated.uiState.value.tasks.isEmpty())
    }

    @Test
    fun `neural audio codec parses sample rate, strips wav header, maps voices, and computes rms`() {
        assertEquals(24_000, com.example.voice.NeuralAudioCodec.parseSampleRate("audio/L16;rate=24000"))
        assertEquals(16_000, com.example.voice.NeuralAudioCodec.parseSampleRate("audio/pcm;rate=16000"))
        assertEquals(24_000, com.example.voice.NeuralAudioCodec.parseSampleRate(null))
        assertEquals(24_000, com.example.voice.NeuralAudioCodec.parseSampleRate("audio/L16;rate=999999"))

        val rawPcm = byteArrayOf(0x00, 0x10, 0x00, 0x20, 0x00, 0x30, 0x00, 0x40)
        org.junit.Assert.assertArrayEquals(rawPcm, com.example.voice.NeuralAudioCodec.extractPcm16(rawPcm, "audio/L16;rate=24000"))

        val wavHeader = ByteArray(44)
        "RIFF".toByteArray().copyInto(wavHeader, 0)
        "WAVE".toByteArray().copyInto(wavHeader, 8)
        "fmt ".toByteArray().copyInto(wavHeader, 12)
        java.nio.ByteBuffer.wrap(wavHeader, 16, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(16)
        "data".toByteArray().copyInto(wavHeader, 36)
        java.nio.ByteBuffer.wrap(wavHeader, 40, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(rawPcm.size)
        val wavBytes = wavHeader + rawPcm
        org.junit.Assert.assertArrayEquals(rawPcm, com.example.voice.NeuralAudioCodec.extractPcm16(wavBytes, "audio/wav"))

        val voiceNames = VoiceStylePreset.entries.map { com.example.voice.NeuralAudioCodec.voiceNameForStyle(it) }
        assertTrue(voiceNames.all { it.isNotBlank() })
        assertEquals(VoiceStylePreset.entries.size, voiceNames.toSet().size)

        val silence = ByteArray(16)
        assertEquals(0f, com.example.voice.NeuralAudioCodec.computeRmsLevel(silence, 0, silence.size), 0.001f)
        assertTrue(com.example.voice.NeuralAudioCodec.computeRmsLevel(rawPcm, 0, rawPcm.size) > 0f)
    }

    @Test
    fun `viewModel persists neuralVoiceEnabled toggle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        assertFalse(vm.uiState.value.settings.neuralVoiceEnabled)

        vm.setNeuralVoiceEnabled(true)
        val recreated = VoiceEngineViewModel(app)
        assertTrue(recreated.uiState.value.settings.neuralVoiceEnabled)

        recreated.setNeuralVoiceEnabled(false)
        assertFalse(VoiceEngineViewModel(app).uiState.value.settings.neuralVoiceEnabled)
    }

    @Test
    fun `smart prompt router preserves assigned text slot model across quick and complex routes`() {
        val hi = com.example.voice.SmartPromptRouter.route("Hey VYOM", textSlotModelName = "api-text-a")
        assertEquals(com.example.voice.QueryRoute.FAST, hi.route)
        assertEquals("api-text-a", hi.modelName)
        assertFalse(hi.useSearchGrounding)
        assertFalse(hi.forcedByUser)

        val quick = com.example.voice.SmartPromptRouter.route("What is the capital of Japan?", textSlotModelName = "api-text-a")
        assertEquals(com.example.voice.QueryRoute.FAST, quick.route)
        assertEquals("api-text-a", quick.modelName)
        assertFalse(quick.useSearchGrounding)
    }

    @Test
    fun `smart prompt router routes coding, planning, research, and long prompts with grounding on assigned text model`() {
        val coding = com.example.voice.SmartPromptRouter.route(
            "Write a Kotlin function to sort a list and explain complexity",
            textSlotModelName = "api-text-b",
        )
        assertEquals(com.example.voice.QueryRoute.COMPLEX, coding.route)
        assertEquals("api-text-b", coding.modelName)
        assertTrue(coding.useSearchGrounding)

        val planning = com.example.voice.SmartPromptRouter.route(
            "Create a step by step roadmap to launch an Android app",
            textSlotModelName = "api-text-b",
        )
        assertEquals(com.example.voice.QueryRoute.COMPLEX, planning.route)
        assertTrue(planning.useSearchGrounding)

        val liveNews = com.example.voice.SmartPromptRouter.route(
            "What is the latest stock price of Google today?",
            textSlotModelName = "api-text-b",
        )
        assertEquals(com.example.voice.QueryRoute.COMPLEX, liveNews.route)
        assertTrue(liveNews.useSearchGrounding)

        val multiQuestion = com.example.voice.SmartPromptRouter.route(
            "Should I use Compose? Or XML? Explain both.",
            textSlotModelName = "api-text-b",
        )
        assertEquals(com.example.voice.QueryRoute.COMPLEX, multiQuestion.route)
    }

    @Test
    fun `smart prompt router honors Deep Think voice prefix, multimodal flag, and manual Pro Mode toggle`() {
        val prefixed = com.example.voice.SmartPromptRouter.route("Deep think: hello world", textSlotModelName = "api-text-b")
        assertEquals(com.example.voice.QueryRoute.COMPLEX, prefixed.route)
        assertTrue(prefixed.forcedByUser)
        assertEquals("hello world", prefixed.cleanedPrompt)
        assertTrue(prefixed.useSearchGrounding)

        val proToggle = com.example.voice.SmartPromptRouter.route("thanks", proModeEnabled = true, textSlotModelName = "api-text-b")
        assertEquals(com.example.voice.QueryRoute.COMPLEX, proToggle.route)
        assertTrue(proToggle.forcedByUser)

        val multimodal = com.example.voice.SmartPromptRouter.route("What is this?", hasMultimodal = true, textSlotModelName = "api-text-b")
        assertEquals(com.example.voice.QueryRoute.COMPLEX, multimodal.route)
        assertEquals("api-text-b", multimodal.modelName)
    }

    @Test
    fun `viewModel persists proModeEnabled toggle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        assertFalse(vm.uiState.value.settings.proModeEnabled)

        vm.toggleProMode()
        assertTrue(vm.uiState.value.settings.proModeEnabled)
        assertTrue(VoiceEngineViewModel(app).uiState.value.settings.proModeEnabled)

        vm.setProModeEnabled(false)
        assertFalse(VoiceEngineViewModel(app).uiState.value.settings.proModeEnabled)
    }

    @Test
    fun `console archive codec round-trips json and handles corrupt input safely`() {
        val sample = listOf(
            com.example.system.ConsoleBranch(
                id = "b1",
                title = "Battery check",
                createdAtMillis = 1000L,
                updatedAtMillis = 2000L,
                isLiveSession = true,
                entries = listOf(
                    com.example.system.ConsoleEntry(
                        id = "e1",
                        kind = com.example.system.ConsoleEntryKind.VOICE_INPUT,
                        text = "Check battery level",
                        timestampMillis = 1000L,
                    ),
                    com.example.system.ConsoleEntry(
                        id = "e2",
                        kind = com.example.system.ConsoleEntryKind.JARVIS_REPLY,
                        text = "Battery is at 88 percent.",
                        timestampMillis = 2000L,
                        routeLabel = "DEEP",
                        modelName = "gemini-4-hydrogen",
                        sourcesCount = 2,
                    ),
                ),
            ),
        )
        val encoded = com.example.system.ConsoleArchiveCodec.encodeJson(sample)
        val decoded = com.example.system.ConsoleArchiveCodec.decodeJson(encoded)
        assertEquals(sample, decoded)
        assertTrue(com.example.system.ConsoleArchiveCodec.decodeJson("{not-json").isEmpty())
        assertTrue(com.example.system.ConsoleArchiveCodec.decodeJson("").isEmpty())
    }

    @Test
    fun `console archive codec appends, retitles, reorders, filters, and deletes entries and branches`() {
        val eSys = com.example.system.ConsoleEntry(
            id = "e0",
            kind = com.example.system.ConsoleEntryKind.SYSTEM,
            text = "Wake word triggered",
            timestampMillis = 100L,
        )
        val (afterSys, branch1Id) = com.example.system.ConsoleArchiveCodec.appendEntry(
            branches = emptyList(),
            activeBranchId = null,
            entry = eSys,
        )
        assertEquals(1, afterSys.size)
        assertEquals("New Session", afterSys.first().title)

        val eVoice = com.example.system.ConsoleEntry(
            id = "e1",
            kind = com.example.system.ConsoleEntryKind.VOICE_INPUT,
            text = "Explain quantum computing in simple terms",
            timestampMillis = 200L,
        )
        val (afterVoice, sameBranchId) = com.example.system.ConsoleArchiveCodec.appendEntry(
            branches = afterSys,
            activeBranchId = branch1Id,
            entry = eVoice,
        )
        assertEquals(branch1Id, sameBranchId)
        assertTrue(afterVoice.first().title.startsWith("Explain quantum computing"))

        val eChat = com.example.system.ConsoleEntry(
            id = "e2",
            kind = com.example.system.ConsoleEntryKind.TEXT_INPUT,
            text = "Second branch chat",
            timestampMillis = 300L,
        )
        val (withTwo, branch2Id) = com.example.system.ConsoleArchiveCodec.appendEntry(
            branches = afterVoice,
            activeBranchId = null,
            entry = eChat,
            isLiveSession = true,
        )
        assertEquals(2, withTwo.size)
        assertEquals(branch2Id, withTwo.first().id)

        // Append to branch1 moves branch1 back to top
        val eReply = com.example.system.ConsoleEntry(
            id = "e3",
            kind = com.example.system.ConsoleEntryKind.JARVIS_REPLY,
            text = "Qubits can exist in superposition.",
            timestampMillis = 400L,
            routeLabel = "DEEP",
        )
        val (reordered, _) = com.example.system.ConsoleArchiveCodec.appendEntry(
            branches = withTwo,
            activeBranchId = branch1Id,
            entry = eReply,
        )
        assertEquals(branch1Id, reordered.first().id)

        // Filter by kind and query
        val onlyVoice = com.example.system.ConsoleArchiveCodec.filterBranches(
            reordered,
            query = "",
            kindFilter = com.example.system.ConsoleEntryKind.VOICE_INPUT,
        )
        assertEquals(1, onlyVoice.size)
        assertEquals(listOf("e1"), onlyVoice.first().entries.map { it.id })

        val byQuery = com.example.system.ConsoleArchiveCodec.filterBranches(
            reordered,
            query = "superposition",
            kindFilter = null,
        )
        assertEquals(1, byQuery.size)
        assertEquals(listOf("e3"), byQuery.first().entries.map { it.id })

        // Export text includes title and entries
        val exported = com.example.system.ConsoleArchiveCodec.formatBranchForExport(reordered.first())
        assertTrue(exported.contains("VOICE"))
        assertTrue(exported.contains("[DEEP]"))

        // Deleting last entry removes its branch
        val afterDeleteLast = com.example.system.ConsoleArchiveCodec.deleteEntry(reordered, branch2Id, "e2")
        assertEquals(1, afterDeleteLast.size)
        assertEquals(branch1Id, afterDeleteLast.first().id)

        // Deleting whole branch removes it cleanly
        val afterDeleteBranch = com.example.system.ConsoleArchiveCodec.deleteBranch(afterDeleteLast, branch1Id)
        assertTrue(afterDeleteBranch.isEmpty())
    }

    @Test
    fun `viewModel persists console logs, keeps archive on clearTranscript, and supports branch and entry deletion`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.clearConsoleArchive()
        assertTrue(vm.uiState.value.consoleBranches.isEmpty())

        // Execute a local command so everything runs offline/deterministically
        vm.submitTextQuery("Check battery level")
        val branchesAfterFirst = vm.uiState.value.consoleBranches
        assertEquals(1, branchesAfterFirst.size)
        val branch = branchesAfterFirst.first()
        assertTrue(branch.entries.any { it.kind == com.example.system.ConsoleEntryKind.TEXT_INPUT && it.text == "Check battery level" })
        assertTrue(branch.entries.any { it.kind == com.example.system.ConsoleEntryKind.JARVIS_REPLY })

        // Clearing active screen transcript must NOT wipe console archive
        vm.clearTranscript()
        assertEquals("", vm.uiState.value.transcript)
        assertEquals(1, vm.uiState.value.consoleBranches.size)

        // Persists across ViewModel recreation
        val recreated = VoiceEngineViewModel(app)
        assertEquals(1, recreated.uiState.value.consoleBranches.size)
        val firstBranchId = recreated.uiState.value.consoleBranches.first().id
        val firstEntryId = recreated.uiState.value.consoleBranches.first().entries.first().id
        val countBefore = recreated.uiState.value.consoleBranches.first().entries.size

        recreated.deleteConsoleEntry(firstBranchId, firstEntryId)
        assertEquals(countBefore - 1, recreated.uiState.value.consoleBranches.first().entries.size)

        val extraBranchId = recreated.startNewConsoleBranch(isLiveSession = true)
        assertEquals(2, recreated.uiState.value.consoleBranches.size)

        recreated.deleteConsoleBranch(extraBranchId)
        assertEquals(1, recreated.uiState.value.consoleBranches.size)

        recreated.clearConsoleArchive()
        assertTrue(VoiceEngineViewModel(app).uiState.value.consoleBranches.isEmpty())
    }

    @Test
    fun `voice auto corrector fixes misheard phrases, homophones, stutters, typos, and custom words`() {
        val wake = com.example.voice.VoiceAutoCorrector.correct("hey viom open you tube")
        assertEquals("Hey VYOM open YouTube", wake.corrected)
        assertTrue(wake.changed)

        val stutter = com.example.voice.VoiceAutoCorrector.correct("open open whats app")
        assertEquals("Open WhatsApp", stutter.corrected)
        assertTrue(stutter.changed)

        val timer = com.example.voice.VoiceAutoCorrector.correct("set timer for too minutes")
        assertEquals("Set timer for 2 minutes", timer.corrected)
        assertTrue(timer.changed)

        val weather = com.example.voice.VoiceAutoCorrector.correct("check the whether")
        assertEquals("Check the weather", weather.corrected)
        assertTrue(weather.changed)

        val alarm = com.example.voice.VoiceAutoCorrector.correct("alarm ate pm")
        assertEquals("Alarm 8 pm", alarm.corrected)
        assertTrue(alarm.changed)

        val typos = com.example.voice.VoiceAutoCorrector.correct("dont forget my calender")
        assertEquals("Don't forget my calendar", typos.corrected)
        assertTrue(typos.changed)

        val custom = com.example.voice.VoiceAutoCorrector.correct(
            "call koo shal",
            customFixes = mapOf("koo shal" to "Kushal"),
        )
        assertEquals("Call Kushal", custom.corrected)
        assertTrue(custom.changed)

        // Capitalization alone must not mark changed = true
        val clean = com.example.voice.VoiceAutoCorrector.correct("hello world")
        assertEquals("Hello world", clean.corrected)
        assertFalse(clean.changed)

        val encoded = com.example.voice.VoiceAutoCorrector.encodeCustomFixes(mapOf("viom" to "VYOM"))
        assertEquals(mapOf("viom" to "VYOM"), com.example.voice.VoiceAutoCorrector.decodeCustomFixes(encoded))
        assertTrue(com.example.voice.VoiceAutoCorrector.decodeCustomFixes("{bad").isEmpty())
    }

    @Test
    fun `viewModel persists voice auto-correct settings, custom fixes, and tracks last command`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        assertTrue(vm.uiState.value.settings.autoCorrectVoiceEnabled)

        assertFalse(vm.addCustomWordFix("  ", "VYOM"))
        assertTrue(vm.addCustomWordFix("viom", "VYOM"))
        assertEquals("VYOM", vm.previewAutoCorrect("viom").corrected)

        vm.setAutoCorrectVoiceEnabled(false)
        assertEquals("viom", vm.previewAutoCorrect("viom").corrected)
        assertFalse(vm.previewAutoCorrect("viom").changed)

        val recreated = VoiceEngineViewModel(app)
        assertFalse(recreated.uiState.value.settings.autoCorrectVoiceEnabled)
        assertEquals(mapOf("viom" to "VYOM"), recreated.uiState.value.settings.customWordFixes)

        recreated.submitTextQuery("Check battery level")
        assertEquals("Check battery level", recreated.uiState.value.lastUserCommand)
        assertFalse(recreated.uiState.value.lastCommandWasVoice)

        recreated.clearTranscript()
        assertEquals("", recreated.uiState.value.lastUserCommand)

        recreated.removeCustomWordFix("viom")
        assertTrue(recreated.uiState.value.settings.customWordFixes.isEmpty())
        recreated.setAutoCorrectVoiceEnabled(true)
    }

    @Test
    fun `proactive context codec, commute helper, and viewModel prefetch persistence work cleanly`() {
        val weather = com.example.system.WeatherSnapshot(
            cityDisplay = "San Francisco",
            temperatureC = 19,
            feelsLikeC = 18,
            highC = 21,
            lowC = 13,
            windKmh = 14,
            conditionText = "Partly cloudy",
            fetchedAtMillis = 120_000L,
        )
        val rainyWeather = weather.copy(conditionText = "Moderate rain")

        val clearStatus = com.example.system.ProactiveCommuteHelper.buildCommuteStatus("Tech Park", weather)
        assertTrue(clearStatus.contains("Tech Park"))
        assertTrue(clearStatus.contains("Clear conditions"))

        val wetStatus = com.example.system.ProactiveCommuteHelper.buildCommuteStatus("Tech Park", rainyWeather)
        assertTrue(wetStatus.contains("Wet roads"))

        val snapshot = com.example.system.ProactiveContextSnapshot(
            weather = weather,
            cachedBriefing = "Good day. Weather is 19C.",
            commuteDestination = "Tech Park",
            commuteStatus = clearStatus,
            lastSyncMillis = 123456L,
        )
        val encoded = com.example.system.ProactiveContextCodec.encode(snapshot)
        val decoded = com.example.system.ProactiveContextCodec.decode(encoded)
        assertEquals(snapshot, decoded)
        assertNull(com.example.system.ProactiveContextCodec.decode("invalid"))

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.setProactiveContextEnabled(false)
        vm.setCommuteDestination("Downtown Hub")
        vm.triggerProactivePrefetchNow()

        assertTrue(vm.uiState.value.cachedDailyBriefing.contains("Downtown Hub"))
        assertTrue(vm.uiState.value.lastProactiveSyncMillis > 0L)

        val recreated = VoiceEngineViewModel(app)
        assertFalse(recreated.uiState.value.settings.proactiveContextEnabled)
        assertEquals("Downtown Hub", recreated.uiState.value.settings.commuteDestination)
        assertTrue(recreated.uiState.value.cachedDailyBriefing.contains("Downtown Hub"))

        recreated.setProactiveContextEnabled(true)
    }

    @Test
    fun `episodic memory engine extracts facts, ranks semantic recall, and viewModel manages lifecycle`() {
        val extracted = com.example.voice.EpisodicMemoryEngine.extractFromTurn(
            userText = "My name is Alex and I prefer espresso in the morning.",
            replyText = "Noted, Alex. I'll remember espresso.",
            nowMillis = 50_000L,
        )
        assertTrue(extracted.any { it.category == com.example.voice.EpisodicCategory.FACT })

        val prefExtracted = com.example.voice.EpisodicMemoryEngine.extractFromTurn(
            userText = "I love minimalist dark interfaces for my workspace.",
            replyText = "Got it, dark minimalist UI noted.",
            nowMillis = 60_000L,
            existing = extracted,
        )
        assertTrue(prefExtracted.any { it.category == com.example.voice.EpisodicCategory.PREFERENCE })

        val combined = com.example.voice.EpisodicMemoryEngine.mergeNewMemories(extracted, prefExtracted)
        val recalledCoffee = com.example.voice.EpisodicMemoryEngine.retrieveRelevant(
            query = "What drink do I prefer?",
            memories = combined,
            nowMillis = 65_000L,
        )
        assertTrue(recalledCoffee.isNotEmpty())
        assertTrue(recalledCoffee.first().fact.contains("espresso", ignoreCase = true) ||
            recalledCoffee.first().fact.contains("Alex", ignoreCase = true))

        val encoded = com.example.voice.EpisodicMemoryEngine.encodeList(combined)
        val decoded = com.example.voice.EpisodicMemoryEngine.decodeList(encoded)
        assertEquals(combined.size, decoded.size)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.clearEpisodicMemories()
        assertTrue(vm.addManualEpisodicMemory("My flight departs Friday at 9 AM"))
        assertTrue(vm.addManualEpisodicMemory("I prefer concise technical answers", com.example.voice.EpisodicCategory.PREFERENCE))
        assertEquals(2, vm.uiState.value.episodicMemories.size)

        val searchMatches = com.example.voice.EpisodicMemoryEngine.search("flight", vm.uiState.value.episodicMemories)
        assertEquals(1, searchMatches.size)

        val recreated = VoiceEngineViewModel(app)
        assertEquals(2, recreated.uiState.value.episodicMemories.size)

        recreated.deleteEpisodicMemory(searchMatches.first().id)
        assertEquals(1, recreated.uiState.value.episodicMemories.size)

        recreated.clearEpisodicMemories()
        assertTrue(VoiceEngineViewModel(app).uiState.value.episodicMemories.isEmpty())
    }

    @Test
    fun `lan relay router, active timer handoff codec, and desktop relay http endpoints work end to end`() {
        val complexDecision = com.example.voice.SmartPromptRouter.route("Analyze Kotlin coroutine dispatchers step by step")
        val fastDecision = com.example.voice.SmartPromptRouter.route("Hello VYOM")

        assertTrue(
            com.example.voice.LanRelayRouter.shouldRelayToDesktop(
                decision = complexDecision,
                relayEnabled = true,
                serverRunning = true,
            ),
        )
        assertFalse(
            com.example.voice.LanRelayRouter.shouldRelayToDesktop(
                decision = fastDecision,
                relayEnabled = true,
                serverRunning = true,
            ),
        )
        assertFalse(
            com.example.voice.LanRelayRouter.shouldRelayToDesktop(
                decision = complexDecision,
                relayEnabled = false,
                serverRunning = true,
            ),
        )

        val timerSnap = com.example.system.ActiveTimerSnapshot(
            id = "t_1",
            label = "Pasta",
            totalSeconds = 300,
            endsAtMillis = System.currentTimeMillis() + 300_000L,
        )
        val snap = com.example.system.HandoffHudSnapshot(
            status = "SPEAKING",
            orbThemeName = "Amber Mk.II",
            orbPrimaryHex = "#FF8C00",
            orbAccentHex = "#FFD700",
            alertActive = false,
            offlineMode = false,
            busyMode = false,
            busyContext = "",
            transcript = "You: Set timer",
            assistantReply = "Timer set.",
            weatherSummary = "21C",
            batteryPercent = 90,
            batteryCharging = true,
            failedUnlockCount = 0,
            noteCount = 1,
            liveSessionActive = true,
            lockdownActive = false,
            heavyRelayEnabled = true,
            activeRelayCount = 1,
            activeTimers = listOf(timerSnap),
        )
        val json = com.example.system.HandoffSnapshotCodec.encodeJson(snap)
        val decodedTimers = com.example.system.HandoffSnapshotCodec.decodeActiveTimers(json)
        assertEquals(listOf(timerSnap), decodedTimers)

        val server = com.example.system.DesktopHandoffServer(
            snapshotProvider = { snap },
            onRemoteCommand = {},
        )
        val serverState = server.start()
        try {
            assertTrue(serverState.running)
            val jobId = server.submitRelayJob("Design a distributed cache", "user likes concise")
            assertEquals(1, server.state.value.pendingRelayCount)

            val conn = (java.net.URL("http://127.0.0.1:${serverState.port}/api/relay/pending?token=${serverState.token}")
                .openConnection() as java.net.HttpURLConnection)
            conn.requestMethod = "GET"
            assertEquals(200, conn.responseCode)
            val pendingBody = conn.inputStream.bufferedReader().readText()
            assertTrue(pendingBody.contains(jobId))
            assertTrue(pendingBody.contains("Design a distributed cache"))

            val postConn = (java.net.URL("http://127.0.0.1:${serverState.port}/api/relay/result?token=${serverState.token}")
                .openConnection() as java.net.HttpURLConnection)
            postConn.requestMethod = "POST"
            postConn.doOutput = true
            postConn.setRequestProperty("Content-Type", "application/json")
            val respJson = org.json.JSONObject().apply {
                put("jobId", jobId)
                put("response", "Use consistent hashing with local L1 TTL.")
                put("modelLabel", "Local Workstation 70B")
            }.toString()
            postConn.outputStream.use { it.write(respJson.toByteArray()) }
            assertEquals(200, postConn.responseCode)

            val relayResult = kotlinx.coroutines.runBlocking {
                server.awaitRelayResult(jobId, claimTimeoutMs = 500L, completionTimeoutMs = 500L)
            }
            assertEquals("Use consistent hashing with local L1 TTL.", relayResult?.response)
            assertEquals("Local Workstation 70B", relayResult?.modelLabel)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `motion gesture detector triggers flip standby, double-shake wake, and upright stationary dock`() {
        val detector = com.example.system.MotionGestureDetector()
        val cfg = com.example.system.MotionGestureConfig(
            flipStandbyEnabled = true,
            shakeWakeEnabled = true,
            uprightDockEnabled = true,
            sensitivity = 0.65f,
        )

        // Start upright (also arms non-face-down state)
        assertNull(detector.onSensorSample(0f, 0f, 9.81f, 0f, 0f, 0f, 1000L, cfg))
        // Flip face-down and hold past 350ms
        assertNull(detector.onSensorSample(0.2f, 0.1f, -9.6f, 0f, 0f, 0f, 1100L, cfg))
        assertEquals(
            com.example.system.MotionGestureEvent.FLIP_FACE_DOWN_STANDBY,
            detector.onSensorSample(0.1f, 0.2f, -9.7f, 0f, 0f, 0f, 1550L, cfg),
        )

        // Double-shake within 950ms window after cooldown
        val wakeCfg = cfg.copy(flipStandbyEnabled = false, uprightDockEnabled = false)
        assertNull(detector.onSensorSample(22f, 0f, 0f, 0f, 0f, 0f, 5000L, wakeCfg))
        assertNull(detector.onSensorSample(0f, 0f, 9.81f, 0f, 0f, 0f, 5120L, wakeCfg))
        assertEquals(
            com.example.system.MotionGestureEvent.DOUBLE_SHAKE_WAKE,
            detector.onSensorSample(-22f, 0f, 0f, 0f, 0f, 0f, 5350L, wakeCfg),
        )

        // Lower sensitivity rejects gentle shake
        val lowSensCfg = wakeCfg.copy(sensitivity = 0.15f)
        detector.reset()
        assertNull(detector.onSensorSample(18f, 0f, 0f, 0f, 0f, 0f, 9000L, lowSensCfg))
        assertNull(detector.onSensorSample(0f, 0f, 9.81f, 0f, 0f, 0f, 9100L, lowSensCfg))
        assertNull(detector.onSensorSample(18f, 0f, 0f, 0f, 0f, 0f, 9350L, lowSensCfg))

        // Upright stationary posture triggers Desk Dock after hold duration
        val dockCfg = cfg.copy(flipStandbyEnabled = false, shakeWakeEnabled = false)
        detector.reset()
        assertNull(detector.onSensorSample(0f, 9.75f, 0.5f, 0.02f, 0f, 0f, 20_000L, dockCfg))
        assertNull(detector.onSensorSample(0f, 9.75f, 0.5f, 0.02f, 0f, 0f, 20_700L, dockCfg))
        assertEquals(
            com.example.system.MotionGestureEvent.UPRIGHT_DESK_DOCK,
            detector.onSensorSample(0f, 9.75f, 0.5f, 0.02f, 0f, 0f, 22_000L, dockCfg),
        )
    }

    @Test
    fun `viewModel persists motion gesture controls and heavy reasoning relay toggles`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setHeavyReasoningRelayEnabled(true)
        vm.setMotionFlipStandbyEnabled(true)
        vm.setMotionShakeWakeEnabled(true)
        vm.setMotionUprightDockEnabled(true)
        vm.setMotionSensitivity(0.85f)

        val recreated = VoiceEngineViewModel(app)
        assertTrue(recreated.uiState.value.settings.heavyReasoningRelayEnabled)
        assertTrue(recreated.uiState.value.settings.motionFlipStandbyEnabled)
        assertTrue(recreated.uiState.value.settings.motionShakeWakeEnabled)
        assertTrue(recreated.uiState.value.settings.motionUprightDockEnabled)
        assertEquals(0.85f, recreated.uiState.value.settings.motionSensitivity, 0.001f)

        // Clean up back to defaults
        recreated.setHeavyReasoningRelayEnabled(false)
        recreated.setMotionFlipStandbyEnabled(false)
        recreated.setMotionShakeWakeEnabled(false)
        recreated.setMotionUprightDockEnabled(false)
    }

    @Test
    fun `voice command handler parses calling, messaging, everyday actions, and preserves existing commands`() {
        // Calling & guardrails
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallEmergencyBlocked,
            com.example.admin.VoiceDeviceCommandHandler.parse("Call 911"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallEmergencyBlocked,
            com.example.admin.VoiceDeviceCommandHandler.parse("Call emergency services"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallVoicemail,
            com.example.admin.VoiceDeviceCommandHandler.parse("Call my voicemail"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallContextPlace,
            com.example.admin.VoiceDeviceCommandHandler.parse("Call this place"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallBusiness("the closest restaurant"),
            com.example.admin.VoiceDeviceCommandHandler.parse("Call the closest restaurant"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallContact("Priya", com.example.system.PhoneTypeFilter.MOBILE),
            com.example.admin.VoiceDeviceCommandHandler.parse("Call Priya's mobile number"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.CallContact("Mom", com.example.system.PhoneTypeFilter.ANY),
            com.example.admin.VoiceDeviceCommandHandler.parse("Call Mom"),
        )

        // Messaging
        assertEquals(
            com.example.admin.LocalDeviceCommand.SendMessage("Alex", "Running 5 minutes late", null),
            com.example.admin.VoiceDeviceCommandHandler.parse("Text Alex saying Running 5 minutes late"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.SendMessage("Priya", null, "whatsapp"),
            com.example.admin.VoiceDeviceCommandHandler.parse("Send a message to Priya on WhatsApp"),
        )
        val draftCmd = com.example.admin.VoiceDeviceCommandHandler.parse(
            "Help me draft a message explaining I cannot make it today and send it to Jordan",
        )
        assertTrue(draftCmd is com.example.admin.LocalDeviceCommand.DraftAndSendMessage)
        assertEquals("Jordan", (draftCmd as com.example.admin.LocalDeviceCommand.DraftAndSendMessage).recipient)

        // Everyday device, Workspace, Calendar/Keep/Shopping, Media/Travel & Screen Awareness
        assertEquals(
            com.example.admin.LocalDeviceCommand.TakePhoto(isSelfie = true),
            com.example.admin.VoiceDeviceCommandHandler.parse("Take a selfie"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.TakePhoto(isSelfie = false),
            com.example.admin.VoiceDeviceCommandHandler.parse("Take a photo"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.IdentifySong,
            com.example.admin.VoiceDeviceCommandHandler.parse("What song is this"),
        )
        assertTrue(
            com.example.admin.VoiceDeviceCommandHandler.parse("Turn on the living room lights")
                is com.example.admin.LocalDeviceCommand.SmartHomeControl,
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.OpenAndroidSettings(com.example.system.SettingsPanelTarget.SOUND),
            com.example.admin.VoiceDeviceCommandHandler.parse("Open sound settings"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.SearchEmails("flight receipt", summarizeRequested = false),
            com.example.admin.VoiceDeviceCommandHandler.parse("Search my emails for flight receipt"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.DriveAction("budget 2026", pickFromDrive = false),
            com.example.admin.VoiceDeviceCommandHandler.parse("Search Drive for budget 2026"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.AddReminder("pay rent tomorrow"),
            com.example.admin.VoiceDeviceCommandHandler.parse("Remind me to pay rent tomorrow"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.AddShoppingItems(listOf("milk", "eggs", "bread")),
            com.example.admin.VoiceDeviceCommandHandler.parse("Add milk, eggs and bread to my shopping list"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ReadShoppingList,
            com.example.admin.VoiceDeviceCommandHandler.parse("What's on my shopping list"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.OpenKeep,
            com.example.admin.VoiceDeviceCommandHandler.parse("Open Google Keep"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.PlayYouTubeMusic("lo-fi beats"),
            com.example.admin.VoiceDeviceCommandHandler.parse("Play lo-fi beats on YouTube Music"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.TravelTimeTo("SFO Airport"),
            com.example.admin.VoiceDeviceCommandHandler.parse("What's the travel time to SFO Airport"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.SearchTravel(com.example.system.TravelSearchKind.FLIGHTS, "Tokyo"),
            com.example.admin.VoiceDeviceCommandHandler.parse("Search flights to Tokyo"),
        )
        assertTrue(
            com.example.admin.VoiceDeviceCommandHandler.parse("Ask about my screen")
                is com.example.admin.LocalDeviceCommand.AskAboutScreen,
        )

        // Preserve existing commands untouched
        assertEquals(
            com.example.admin.LocalDeviceCommand.MediaPlayPause,
            com.example.admin.VoiceDeviceCommandHandler.parse("Play music"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.OpenApp("youtube"),
            com.example.admin.VoiceDeviceCommandHandler.parse("Open YouTube"),
        )
    }

    @Test
    fun `communications safety, relationship resolver, and viewModel calling or lock-screen guards work`() {
        assertTrue(com.example.system.CommunicationsSafety.isEmergencyQueryOrNumber("911"))
        assertTrue(com.example.system.CommunicationsSafety.isEmergencyQueryOrNumber("112"))
        assertTrue(com.example.system.CommunicationsSafety.isEmergencyQueryOrNumber("Emergency Services"))
        assertFalse(com.example.system.CommunicationsSafety.isEmergencyQueryOrNumber("+1 555-019-2834"))

        assertEquals(
            "+1 415-555-0142",
            com.example.system.CommunicationsSafety.extractPhoneFromContext("Joe's Cafe is open until 10 PM. Phone: +1 415-555-0142."),
        )

        assertEquals(
            "Priya Sharma",
            com.example.system.RelationshipCodec.resolveTargetAlias(
                rawTarget = "my sister",
                relationships = mapOf("sister" to "Priya Sharma"),
                savedNotes = emptyList(),
                episodicMemories = emptyList(),
            ),
        )
        assertEquals(
            "Rahul",
            com.example.system.RelationshipCodec.resolveTargetAlias(
                rawTarget = "brother",
                relationships = emptyMap(),
                savedNotes = listOf("My brother is Rahul."),
                episodicMemories = emptyList(),
            ),
        )

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        vm.setAllowOnLockScreen(true)
        vm.setAllowCallsMessagesOnLockScreen(true)
        vm.setCallsMessagesEnabled(true)
        vm.setSmartHomeActionsEnabled(false)
        assertTrue(vm.addRelationship("my sister", "Priya"))

        vm.clearShoppingList()
        vm.addShoppingItems(listOf("coffee", "oat milk"))
        assertEquals(listOf("coffee", "oat milk"), vm.uiState.value.shoppingList)

        val recreated = VoiceEngineViewModel(app)
        assertTrue(recreated.uiState.value.settings.allowOnLockScreen)
        assertTrue(recreated.uiState.value.settings.allowCallsMessagesOnLockScreen)
        assertFalse(recreated.uiState.value.settings.smartHomeActionsEnabled)
        assertEquals("Priya", recreated.uiState.value.settings.relationships["sister"])
        assertEquals(listOf("coffee", "oat milk"), recreated.uiState.value.shoppingList)

        // Calling inside Live voice chat is blocked cleanly
        recreated.enterLiveMode()
        recreated.submitTextQuery("Call +15550192834")
        assertTrue(recreated.uiState.value.assistantReply.contains("Live voice chat", ignoreCase = true))
        recreated.exitLiveMode()

        // Emergency calling is blocked cleanly
        recreated.submitTextQuery("Call 911")
        assertTrue(recreated.uiState.value.assistantReply.contains("emergency", ignoreCase = true))

        // Cleanup defaults
        recreated.setAllowOnLockScreen(false)
        recreated.setAllowCallsMessagesOnLockScreen(false)
        recreated.setSmartHomeActionsEnabled(true)
        recreated.removeRelationship("sister")
        recreated.clearShoppingList()
    }

    @Test
    fun `screen automation parser handles tapping, 4-way scrolling, number badges, chained typing, and global shortcuts`() {
        // Numbered overlay & badge selection
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.ShowTapNumbers,
            ),
            VoiceDeviceCommandHandler.parse("Show numbers"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.ShowTapNumbers,
            ),
            VoiceDeviceCommandHandler.parse("Show tap grid"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.HideTapNumbers,
            ),
            VoiceDeviceCommandHandler.parse("Hide numbers"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TapBadgeNumber(5, longPress = false),
            ),
            VoiceDeviceCommandHandler.parse("Tap 5"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TapBadgeNumber(3, longPress = true),
            ),
            VoiceDeviceCommandHandler.parse("Long press 3"),
        )

        // Positional & named tapping
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TapPosition(
                    com.example.accessibility.ScreenPosition.CENTER,
                ),
            ),
            VoiceDeviceCommandHandler.parse("Tap center"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TapPosition(
                    com.example.accessibility.ScreenPosition.TOP_RIGHT,
                    doubleTap = true,
                ),
            ),
            VoiceDeviceCommandHandler.parse("Double tap top right"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.DoubleTapCurrent,
            ),
            VoiceDeviceCommandHandler.parse("Double tap"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TapTarget("Submit"),
            ),
            VoiceDeviceCommandHandler.parse("Click Submit"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TapTarget("search"),
            ),
            VoiceDeviceCommandHandler.parse("Tap on search"),
        )

        // 4-way scrolling & distance modifiers
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.Scroll(com.example.accessibility.ScrollDirection.DOWN, null),
            com.example.accessibility.ScreenAutomationParser.parse("Scroll down"),
        )
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.Scroll(
                com.example.accessibility.ScrollDirection.DOWN,
                com.example.accessibility.ScrollDistance.SHORT,
            ),
            com.example.accessibility.ScreenAutomationParser.parse("Scroll down a little"),
        )
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.Scroll(
                com.example.accessibility.ScrollDirection.UP,
                com.example.accessibility.ScrollDistance.FULL,
            ),
            com.example.accessibility.ScreenAutomationParser.parse("Scroll to top"),
        )
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.Scroll(com.example.accessibility.ScrollDirection.LEFT, null),
            com.example.accessibility.ScreenAutomationParser.parse("Swipe left"),
        )
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.Scroll(com.example.accessibility.ScrollDirection.RIGHT, null),
            com.example.accessibility.ScreenAutomationParser.parse("Scroll right"),
        )

        // Chained search, voice typing, append, clear & send
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.SearchAndSubmit("Kotlin coroutines"),
            ),
            VoiceDeviceCommandHandler.parse("Search for Kotlin coroutines"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TypeText("Hello team", append = true),
            ),
            VoiceDeviceCommandHandler.parse("Type Hello team"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TypeText("see you soon", append = true),
            ),
            VoiceDeviceCommandHandler.parse("Add see you soon"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.ClearText,
            ),
            VoiceDeviceCommandHandler.parse("Clear text"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.SubmitOrSend,
            ),
            VoiceDeviceCommandHandler.parse("Press send"),
        )
        assertEquals(
            com.example.admin.LocalDeviceCommand.ScreenAutomation(
                com.example.accessibility.ScreenAutomationCommand.TypeAndSend("On my way", append = false),
            ),
            VoiceDeviceCommandHandler.parse("Type On my way and send"),
        )

        // Global actions & existing command preservation
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.GlobalNav(com.example.accessibility.GlobalNavTarget.BACK),
            com.example.accessibility.ScreenAutomationParser.parse("Go back"),
        )
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.GlobalNav(com.example.accessibility.GlobalNavTarget.HOME),
            com.example.accessibility.ScreenAutomationParser.parse("Go home"),
        )
        assertEquals(
            com.example.accessibility.ScreenAutomationCommand.GlobalNav(com.example.accessibility.GlobalNavTarget.RECENTS),
            com.example.accessibility.ScreenAutomationParser.parse("Open recents"),
        )
        assertEquals(
            LocalDeviceCommand.OpenApp("youtube"),
            VoiceDeviceCommandHandler.parse("Open YouTube"),
        )
        assertEquals(
            LocalDeviceCommand.AddShoppingItems(listOf("milk")),
            VoiceDeviceCommandHandler.parse("Add milk to my shopping list"),
        )
    }

    @Test
    fun `accessibility node matcher finds search inputs, buttons, password guard, badges, and vision coords`() {
        val nodes = listOf(
            com.example.accessibility.UiNodeSnapshot(
                id = "n_search",
                hintText = "Search videos",
                viewIdResourceName = "com.app:id/search_edit_text",
                className = "android.widget.EditText",
                boundsLeft = 40,
                boundsTop = 80,
                boundsRight = 900,
                boundsBottom = 180,
                clickable = true,
                editable = true,
                nearSearchIcon = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "n_password",
                hintText = "Password",
                viewIdResourceName = "com.app:id/password_input",
                className = "android.widget.EditText",
                boundsLeft = 40,
                boundsTop = 300,
                boundsRight = 900,
                boundsBottom = 400,
                clickable = true,
                editable = true,
                isPassword = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "n_msg",
                hintText = "Type a message",
                viewIdResourceName = "com.app:id/message_input",
                className = "android.widget.EditText",
                boundsLeft = 40,
                boundsTop = 1700,
                boundsRight = 820,
                boundsBottom = 1820,
                clickable = true,
                editable = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "n_send",
                text = "Send",
                contentDescription = "Send message",
                className = "android.widget.ImageButton",
                boundsLeft = 840,
                boundsTop = 1700,
                boundsRight = 1020,
                boundsBottom = 1820,
                clickable = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "n_settings",
                contentDescription = "Account Settings",
                boundsLeft = 920,
                boundsTop = 80,
                boundsRight = 1040,
                boundsBottom = 180,
                parentClickable = true,
            ),
        )

        val searchBox = com.example.accessibility.AccessibilityNodeMatcher.findSearchInput(nodes)
        assertEquals("n_search", searchBox?.id)

        val msgField = com.example.accessibility.AccessibilityNodeMatcher.findEditableInput(nodes, preferFocused = false)
        assertEquals("n_msg", msgField?.id)

        val pwNode = nodes.first { it.id == "n_password" }
        assertTrue(com.example.accessibility.AccessibilityNodeMatcher.isSensitivePasswordField(pwNode))
        assertFalse(com.example.accessibility.AccessibilityNodeMatcher.isSensitivePasswordField(searchBox!!))

        assertEquals("n_send", com.example.accessibility.AccessibilityNodeMatcher.findSubmitButton(nodes)?.id)
        assertEquals("n_settings", com.example.accessibility.AccessibilityNodeMatcher.findClickableMatch(nodes, "settings")?.id)

        val badges = com.example.accessibility.AccessibilityNodeMatcher.collectNumberedBadges(nodes, 1080, 2400)
        assertEquals(5, badges.size)
        assertEquals(1, badges.first().number)

        val centerCoords = com.example.accessibility.ScreenPosition.TOP_RIGHT.resolveCoordinates(1000, 2000)
        assertEquals(820 to 320, centerCoords)

        assertEquals(
            420 to 680,
            com.example.accessibility.ScreenAutomationExecutor.parseNormalizedCoordinates(
                """Here it is: {"found":true,"x":420,"y":680}""",
            ),
        )
        assertNull(
            com.example.accessibility.ScreenAutomationExecutor.parseNormalizedCoordinates(
                """{"found":false}""",
            ),
        )
    }

    @Test
    fun `viewModel persists screen control, confirm before sending, highlight, scroll speed, and badge auto-hide`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setScreenControlEnabled(false)
        vm.setConfirmBeforeSending(false)
        vm.setShowTapHighlight(false)
        vm.setScrollSpeedDistance(com.example.accessibility.ScrollDistance.FULL)
        vm.setAutoHideNumberBadges(false)

        val recreated = VoiceEngineViewModel(app)
        assertFalse(recreated.uiState.value.settings.screenControlEnabled)
        assertFalse(recreated.uiState.value.settings.confirmBeforeSending)
        assertFalse(recreated.uiState.value.settings.showTapHighlight)
        assertEquals(com.example.accessibility.ScrollDistance.FULL, recreated.uiState.value.settings.scrollSpeedDistance)
        assertFalse(recreated.uiState.value.settings.autoHideNumberBadges)

        // Cleanup back to defaults
        recreated.setScreenControlEnabled(true)
        recreated.setConfirmBeforeSending(true)
        recreated.setShowTapHighlight(true)
        recreated.setScrollSpeedDistance(com.example.accessibility.ScrollDistance.NORMAL)
        recreated.setAutoHideNumberBadges(true)
    }

    @Test
    fun `voice macro parser matches whatsapp, youtube, generic app search while preserving existing commands`() {
        assertEquals(
            LocalDeviceCommand.RunAppMacro(
                com.example.macro.AppMacroRequest.WhatsAppMessage("Priya", "On my way"),
            ),
            VoiceDeviceCommandHandler.parse("Message Priya on WhatsApp saying On my way"),
        )
        assertEquals(
            LocalDeviceCommand.RunAppMacro(
                com.example.macro.AppMacroRequest.WhatsAppMessage("Mom", "Running 5 minutes late"),
            ),
            VoiceDeviceCommandHandler.parse("Send Running 5 minutes late to Mom on WhatsApp"),
        )
        assertEquals(
            LocalDeviceCommand.RunAppMacro(
                com.example.macro.AppMacroRequest.WhatsAppMessage("Alex", "See you at 6"),
            ),
            VoiceDeviceCommandHandler.parse("WhatsApp Alex See you at 6"),
        )
        assertEquals(
            LocalDeviceCommand.RunAppMacro(
                com.example.macro.AppMacroRequest.YouTubePlay("lofi coding beats"),
            ),
            VoiceDeviceCommandHandler.parse("Play lofi coding beats on YouTube"),
        )
        assertEquals(
            LocalDeviceCommand.RunAppMacro(
                com.example.macro.AppMacroRequest.GenericAppSearch("Amazon", "wireless mouse"),
            ),
            VoiceDeviceCommandHandler.parse("Search wireless mouse on Amazon"),
        )

        // Preserved commands must remain intact
        assertEquals(
            LocalDeviceCommand.SendMessage("Priya", null, "whatsapp"),
            VoiceDeviceCommandHandler.parse("Send a message to Priya on WhatsApp"),
        )
        assertEquals(
            LocalDeviceCommand.PlayYouTubeMusic("lo-fi beats"),
            VoiceDeviceCommandHandler.parse("Play lo-fi beats on YouTube Music"),
        )
        assertEquals(
            LocalDeviceCommand.SearchEmails("flight receipt"),
            VoiceDeviceCommandHandler.parse("Search my emails for flight receipt"),
        )

        // Toggle gating disables macro parsing cleanly
        assertNull(
            com.example.macro.VoiceMacroParser.parseBuiltIn(
                "Play lofi coding beats on YouTube",
                youtubeEnabled = false,
            ),
        )
        assertNull(
            com.example.macro.VoiceMacroParser.parseBuiltIn(
                "Search wireless mouse on Amazon",
                genericSearchEnabled = false,
            ),
        )
    }

    @Test
    fun `app macro node matcher strictly matches whatsapp contact and skips youtube ads`() {
        val waNodes = listOf(
            com.example.accessibility.UiNodeSnapshot(
                id = "wa_search",
                contentDescription = "Search",
                viewIdResourceName = "com.whatsapp:id/menuitem_search",
                boundsLeft = 880,
                boundsTop = 60,
                boundsRight = 980,
                boundsBottom = 150,
                clickable = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "wa_chat_other",
                text = "Office Announcements",
                viewIdResourceName = "com.whatsapp:id/conversations_row_contact_name",
                boundsLeft = 180,
                boundsTop = 280,
                boundsRight = 900,
                boundsBottom = 380,
                parentClickable = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "wa_chat_priya",
                text = "Priya Sharma",
                viewIdResourceName = "com.whatsapp:id/conversations_row_contact_name",
                boundsLeft = 180,
                boundsTop = 420,
                boundsRight = 900,
                boundsBottom = 520,
                parentClickable = true,
            ),
        )

        assertEquals("wa_search", com.example.macro.AppMacroNodeMatcher.findSearchTrigger(waNodes)?.id)
        assertEquals("wa_chat_priya", com.example.macro.AppMacroNodeMatcher.findBestWhatsAppChatMatch(waNodes, "priya")?.id)
        assertNull(com.example.macro.AppMacroNodeMatcher.findBestWhatsAppChatMatch(waNodes, "Zackary"))

        val ytNodes = listOf(
            com.example.accessibility.UiNodeSnapshot(
                id = "yt_ad_badge",
                text = "Sponsored · Best Headset Deal",
                contentDescription = "Sponsored",
                boundsLeft = 40,
                boundsTop = 260,
                boundsRight = 980,
                boundsBottom = 460,
                clickable = true,
            ),
            com.example.accessibility.UiNodeSnapshot(
                id = "yt_video_1",
                text = "Lofi Coding Beats - 2 Hour Study Mix",
                contentDescription = "Lofi Coding Beats - 2 Hour Study Mix - 45 minutes - Go to channel",
                viewIdResourceName = "com.google.android.youtube:id/title",
                boundsLeft = 40,
                boundsTop = 540,
                boundsRight = 980,
                boundsBottom = 780,
                clickable = true,
            ),
        )

        assertEquals("yt_video_1", com.example.macro.AppMacroNodeMatcher.findFirstNonAdYouTubeResult(ytNodes)?.id)
    }

    @Test
    fun `voice macro runner executes happy path, retries missing node, aborts safely on unknown contact, and cancels on abort`() =
        kotlinx.coroutines.runBlocking {
            val events = mutableListOf<String>()
            var submitCount = 0
            var searchSnapshotCalls = 0
            val fakeDriver = object : com.example.macro.MacroAccessibilityDriver {
                var screen = "home"
                var hasPriya = true

                override fun isReady(): Boolean = true

                override fun launchApp(target: String, fallbackPackages: List<String>): Result<String> {
                    screen = "wa_list"
                    return Result.success(target)
                }

                override fun currentPackageName(): String = "com.whatsapp"

                override suspend fun awaitWindowChange(
                    packageHints: List<String>,
                    timeoutMs: Long,
                    requireTransition: Boolean,
                ): Boolean {
                    if (requireTransition) screen = "wa_chat"
                    return true
                }

                override suspend fun awaitContentChangeOrDelay(delayMs: Long) = Unit

                override fun snapshotNodes(): List<com.example.accessibility.UiNodeSnapshot> {
                    searchSnapshotCalls++
                    if (screen == "wa_list" && searchSnapshotCalls == 1) {
                        // First snapshot misses search button to verify retry recovery
                        return emptyList()
                    }
                    return buildList {
                        add(
                            com.example.accessibility.UiNodeSnapshot(
                                id = "search_btn",
                                contentDescription = "Search",
                                boundsLeft = 800,
                                boundsTop = 80,
                                boundsRight = 920,
                                boundsBottom = 160,
                                clickable = true,
                            ),
                        )
                        if (hasPriya) {
                            add(
                                com.example.accessibility.UiNodeSnapshot(
                                    id = "chat_priya",
                                    text = "Priya",
                                    viewIdResourceName = "com.whatsapp:id/conversations_row_contact_name",
                                    boundsLeft = 100,
                                    boundsTop = 320,
                                    boundsRight = 800,
                                    boundsBottom = 420,
                                    parentClickable = true,
                                ),
                            )
                        }
                    }
                }

                override fun tapSnapshot(
                    snapshot: com.example.accessibility.UiNodeSnapshot,
                    showHighlight: Boolean,
                ): com.example.accessibility.AccessibilityActionOutcome {
                    return com.example.accessibility.AccessibilityActionOutcome(true, "Tapped ${snapshot.id}")
                }

                override fun tapNodeLabel(
                    label: String,
                    showHighlight: Boolean,
                ): com.example.accessibility.AccessibilityActionOutcome {
                    return com.example.accessibility.AccessibilityActionOutcome(true, "Tapped $label")
                }

                override fun typeText(
                    text: String,
                    preferSearchBox: Boolean,
                    showHighlight: Boolean,
                ): com.example.accessibility.AccessibilityActionOutcome {
                    return com.example.accessibility.AccessibilityActionOutcome(true, "Typed $text")
                }

                override fun scroll(
                    direction: com.example.accessibility.ScrollDirection,
                    distance: com.example.accessibility.ScrollDistance,
                    showHighlight: Boolean,
                ): com.example.accessibility.AccessibilityActionOutcome {
                    return com.example.accessibility.AccessibilityActionOutcome(true, "Scrolled")
                }

                override fun submitOrSend(showHighlight: Boolean): com.example.accessibility.AccessibilityActionOutcome {
                    submitCount++
                    return com.example.accessibility.AccessibilityActionOutcome(true, "Sent")
                }
            }

            // 1. Happy path with confirm ON
            val runner = com.example.macro.VoiceMacroRunner(fakeDriver)
            val plan = com.example.macro.VoiceMacroRunner.buildPlan(
                com.example.macro.AppMacroRequest.WhatsAppMessage("Priya", "On my way"),
                confirmBeforeSending = true,
            )
            val happyOutcome = runner.run(
                plan = plan,
                stepTimeoutMs = 4000L,
                onProgressBanner = { events.add(it) },
                onRequestConfirmation = { prompt ->
                    assertTrue(prompt.contains("On my way"))
                    runner.resolveConfirmation(true)
                },
            )
            assertTrue(happyOutcome.success)
            assertEquals(1, submitCount)
            assertTrue(events.last().contains("WHATSAPP"))
            assertTrue(events.last().contains("SENT"))

            // 2. Unknown contact must abort cleanly without tapping random chat or sending
            fakeDriver.hasPriya = false
            fakeDriver.screen = "wa_list"
            val prevSubmits = submitCount
            val missingPlan = com.example.macro.VoiceMacroRunner.buildPlan(
                com.example.macro.AppMacroRequest.WhatsAppMessage("Ghost Contact", "Hi"),
                confirmBeforeSending = false,
            )
            val missingOutcome = runner.run(
                plan = missingPlan,
                stepTimeoutMs = 4000L,
                onProgressBanner = {},
                onRequestConfirmation = {},
            )
            assertFalse(missingOutcome.success)
            assertTrue(missingOutcome.spokenMessage.contains("couldn't find Ghost Contact on WhatsApp"))
            assertEquals(prevSubmits, submitCount)

            // 3. Instant abort during voice confirmation
            fakeDriver.hasPriya = true
            fakeDriver.screen = "wa_list"
            val abortRunner = com.example.macro.VoiceMacroRunner(fakeDriver)
            val abortOutcome = abortRunner.run(
                plan = plan,
                stepTimeoutMs = 4000L,
                onProgressBanner = {},
                onRequestConfirmation = { abortRunner.abort() },
            )
            assertFalse(abortOutcome.success)
            assertTrue(abortOutcome.aborted)
        }

    @Test
    fun `viewModel persists built-in macro toggles, timeout preset, custom macros CRUD, and codec matching`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setWhatsappMacroEnabled(false)
        vm.setYoutubeMacroEnabled(false)
        vm.setGenericAppSearchMacroEnabled(false)
        vm.setMacroStepTimeout(com.example.macro.MacroStepTimeoutPreset.PATIENT)

        val created = vm.addCustomAppMacro(
            title = "Spotify Mix",
            triggerPhrase = "play mix {query}",
            targetAppName = "Spotify",
            steps = listOf(
                com.example.macro.MacroStep(
                    type = com.example.macro.MacroStepType.TAP_NODE,
                    target = "search",
                    stageLabel = "SEARCHING",
                ),
                com.example.macro.MacroStep(
                    type = com.example.macro.MacroStepType.TYPE_TEXT,
                    target = "search",
                    value = "{query}",
                    stageLabel = "TYPING",
                ),
            ),
        )
        assertTrue(created != null)

        val recreated = VoiceEngineViewModel(app)
        val s = recreated.uiState.value.settings
        assertFalse(s.whatsappMacroEnabled)
        assertFalse(s.youtubeMacroEnabled)
        assertFalse(s.genericAppSearchMacroEnabled)
        assertEquals(com.example.macro.MacroStepTimeoutPreset.PATIENT, s.macroStepTimeout)
        assertTrue(s.customAppMacros.any { it.title == "Spotify Mix" })

        val matched = com.example.macro.CustomAppMacrosCodec.findMatchingMacro(
            "play mix synthwave",
            s.customAppMacros,
        )
        assertEquals("synthwave", matched?.queryArgument)

        // Cleanup
        s.customAppMacros.forEach { recreated.deleteCustomAppMacro(it.id) }
        recreated.setWhatsappMacroEnabled(true)
        recreated.setYoutubeMacroEnabled(true)
        recreated.setGenericAppSearchMacroEnabled(true)
        recreated.setMacroStepTimeout(com.example.macro.MacroStepTimeoutPreset.NORMAL)
    }

    @Test
    fun `geminiApiKeyHelper sanitizes validates masks routes engines and maps HTTP failures`() {
        val raw = "  AIzaSyTest_Key-1234567890  \n"
        val clean = com.example.voice.GeminiApiKeyHelper.sanitizeInput(raw)
        assertEquals("AIzaSyTest_Key-1234567890", clean)
        assertTrue(com.example.voice.GeminiApiKeyHelper.isPlausibleKey(clean))
        assertFalse(com.example.voice.GeminiApiKeyHelper.isPlausibleKey("short"))
        assertFalse(com.example.voice.GeminiApiKeyHelper.isPlausibleKey("AIzaSyShort"))
        assertEquals("AIza••••7890", com.example.voice.GeminiApiKeyHelper.maskForDisplay(clean))
        assertEquals("••••ab", com.example.voice.GeminiApiKeyHelper.maskForDisplay("1234ab"))

        val autoNoKey = com.example.voice.GeminiApiKeyHelper.resolveEngine(
            com.example.voice.ApiEngineMode.AUTO_PREFER_KEY,
            hasCustomKey = false,
        )
        assertFalse(autoNoKey.useCustomKey)
        assertEquals(null, autoNoKey.errorMessage)

        val autoWithKey = com.example.voice.GeminiApiKeyHelper.resolveEngine(
            com.example.voice.ApiEngineMode.AUTO_PREFER_KEY,
            hasCustomKey = true,
        )
        assertTrue(autoWithKey.useCustomKey)
        assertEquals(null, autoWithKey.errorMessage)

        val builtInWithKey = com.example.voice.GeminiApiKeyHelper.resolveEngine(
            com.example.voice.ApiEngineMode.BUILTIN_ONLY,
            hasCustomKey = true,
        )
        assertFalse(builtInWithKey.useCustomKey)

        val strictNoKey = com.example.voice.GeminiApiKeyHelper.resolveEngine(
            com.example.voice.ApiEngineMode.CUSTOM_KEY_ONLY,
            hasCustomKey = false,
        )
        assertFalse(strictNoKey.useCustomKey)
        assertTrue(strictNoKey.errorMessage?.contains("Strict API Key mode") == true)

        assertEquals("BUILT-IN", com.example.voice.GeminiApiKeyHelper.engineBadge(com.example.voice.ApiEngineMode.AUTO_PREFER_KEY, false))
        assertEquals("MY KEY", com.example.voice.GeminiApiKeyHelper.engineBadge(com.example.voice.ApiEngineMode.AUTO_PREFER_KEY, true))
        assertEquals("KEY REQ", com.example.voice.GeminiApiKeyHelper.engineBadge(com.example.voice.ApiEngineMode.CUSTOM_KEY_ONLY, false))
        assertEquals("KEY ONLY", com.example.voice.GeminiApiKeyHelper.engineBadge(com.example.voice.ApiEngineMode.CUSTOM_KEY_ONLY, true))

        assertTrue(com.example.voice.GeminiApiKeyHelper.mapHttpFailure(400, "API_KEY_INVALID").contains("Invalid Gemini API key"))
        assertTrue(com.example.voice.GeminiApiKeyHelper.mapHttpFailure(403, null).contains("403"))
        assertTrue(com.example.voice.GeminiApiKeyHelper.mapHttpFailure(429, null).contains("quota"))
    }

    @Test
    fun `geminiDirectRestClient builds chat and TTS payloads and parses SSE and audio responses`() {
        val chatJson = org.json.JSONObject(
            com.example.voice.GeminiDirectRestClient.buildChatPayloadJson(
                modelName = "api-pro-model",
                thinkingLevel = "MINIMAL",
                systemInstruction = "Be concise",
                history = emptyList(),
                userPrompt = "Explain coroutines",
                useSearchGrounding = true,
                thinkingSupported = true,
            ),
        )
        assertEquals(
            "LOW",
            chatJson.getJSONObject("generationConfig")
                .getJSONObject("thinkingConfig")
                .getString("thinkingLevel"),
        )
        assertTrue(chatJson.has("tools"))
        assertEquals("google_search", chatJson.getJSONArray("tools").getJSONObject(0).keys().next())

        val liteJson = org.json.JSONObject(
            com.example.voice.GeminiDirectRestClient.buildChatPayloadJson(
                modelName = "api-flash-lite",
                thinkingLevel = "MINIMAL",
                systemInstruction = "Be fast",
                history = emptyList(),
                userPrompt = "Hi",
                useSearchGrounding = false,
                thinkingSupported = true,
            ),
        )
        assertEquals(
            "MINIMAL",
            liteJson.getJSONObject("generationConfig")
                .getJSONObject("thinkingConfig")
                .getString("thinkingLevel"),
        )
        assertFalse(liteJson.has("tools"))

        val nonThinkingJson = org.json.JSONObject(
            com.example.voice.GeminiDirectRestClient.buildChatPayloadJson(
                modelName = "api-basic-model",
                thinkingLevel = "MINIMAL",
                systemInstruction = "Be fast",
                history = emptyList(),
                userPrompt = "Hi",
                useSearchGrounding = false,
                thinkingSupported = false,
            ),
        )
        assertFalse(nonThinkingJson.has("generationConfig"))

        val ttsJson = org.json.JSONObject(
            com.example.voice.GeminiDirectRestClient.buildTtsPayloadJson(
                text = "Systems online.",
                voiceName = "Aoede",
            ),
        )
        val genCfg = ttsJson.getJSONObject("generationConfig")
        assertEquals("AUDIO", genCfg.getJSONArray("responseModalities").getString(0))
        assertEquals(
            "Aoede",
            genCfg.getJSONObject("speechConfig")
                .getJSONObject("voiceConfig")
                .getJSONObject("prebuiltVoiceConfig")
                .getString("voiceName"),
        )

        val sseSample = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"text": "thinking...", "thought": true},
                    {"text": "Hello from Gemini."}
                  ]
                },
                "groundingMetadata": {
                  "groundingChunks": [
                    {"web": {"title": "Docs", "uri": "https://ai.google.dev"}}
                  ]
                }
              }]
            }
        """.trimIndent()
        val parsed = com.example.voice.GeminiDirectRestClient.parseSseChunkJson(sseSample)
        assertEquals("Hello from Gemini.", parsed.textDelta)
        assertEquals(1, parsed.sources.size)
        assertEquals("Docs", parsed.sources[0].title)

        val samplePcm = android.util.Base64.encodeToString(byteArrayOf(1, 2, 3, 4), android.util.Base64.NO_WRAP)
        val ttsResp = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"inlineData": {"mimeType": "audio/pcm;rate=24000", "data": "$samplePcm"}}
                  ]
                }
              }]
            }
        """.trimIndent()
        val audio = com.example.voice.GeminiDirectRestClient.parseTtsAudioResponse(ttsResp)
        assertTrue(audio != null)
        assertEquals("audio/pcm;rate=24000", audio!!.mimeType)
        assertEquals(4, audio.bytes.size)

        assertEquals(
            "API key not valid",
            com.example.voice.GeminiDirectRestClient.extractErrorMessage("""{"error":{"message":"API key not valid"}}"""),
        )
    }

    @Test
    fun `voiceStylePreset exposes 14 unique prebuilt Gemini voices with tone tags`() {
        assertEquals(14, VoiceStylePreset.entries.size)
        val voiceNames = VoiceStylePreset.entries.map { com.example.voice.NeuralAudioCodec.voiceNameForStyle(it) }
        assertEquals(14, voiceNames.toSet().size)
        assertTrue(VoiceStylePreset.entries.all { it.toneTag.isNotBlank() && it.geminiVoiceName.isNotBlank() })
        assertTrue(voiceNames.containsAll(listOf("Charon", "Orus", "Aoede", "Kore", "Puck", "Leda", "Zephyr", "Despina", "Sulafat", "Enceladus", "Gacrux")))
    }

    @Test
    fun `viewModel persists apiEngineMode and expanded gemini voiceStyle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)

        vm.setApiEngineMode(com.example.voice.ApiEngineMode.CUSTOM_KEY_ONLY)
        vm.setVoiceStyle(VoiceStylePreset.AOEDE_BREEZY)

        val recreated = VoiceEngineViewModel(app)
        assertEquals(com.example.voice.ApiEngineMode.CUSTOM_KEY_ONLY, recreated.uiState.value.settings.apiEngineMode)
        assertEquals(VoiceStylePreset.AOEDE_BREEZY, recreated.uiState.value.settings.voiceStyle)

        // Cleanup
        recreated.setApiEngineMode(com.example.voice.ApiEngineMode.AUTO_PREFER_KEY)
        recreated.setVoiceStyle(VoiceStylePreset.US_CRISP)
    }

    @Test
    fun `parseAvailableModelsJson filters to active generateContent models and excludes deprecated or non-chat models`() {
        val sampleJson = """
            {
              "models": [
                {
                  "name": "models/gemini-1.5-flash",
                  "displayName": "Gemini 1.5 Flash",
                  "description": "Legacy deprecated model",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Embedding 004",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/gemini-2.5-flash-preview-tts",
                  "displayName": "Gemini 2.5 Flash TTS",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash-lite",
                  "displayName": "Gemini 2.5 Flash Lite",
                  "inputTokenLimit": 1000000,
                  "outputTokenLimit": 65536,
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/gemini-2.5-pro",
                  "displayName": "Gemini 2.5 Pro",
                  "inputTokenLimit": 1000000,
                  "outputTokenLimit": 65536,
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.voice.GeminiDirectRestClient.parseAvailableModelsJson(sampleJson)
        assertEquals(3, parsed.size)
        assertEquals(
            listOf("gemini-2.5-flash-lite", "gemini-2.5-pro"),
            com.example.voice.GeminiModelSelector.modelsForSlot(parsed, com.example.voice.ModelWorkSlot.TEXT).map { it.id },
        )
        assertEquals(
            listOf("gemini-2.5-flash-preview-tts"),
            com.example.voice.GeminiModelSelector.modelsForSlot(parsed, com.example.voice.ModelWorkSlot.AUDIO).map { it.id },
        )

        val encoded = com.example.voice.GeminiModelSelector.encodeModelsJson(parsed)
        val decoded = com.example.voice.GeminiModelSelector.decodeModelsJson(encoded)
        assertEquals(parsed, decoded)
    }

    @Test
    fun `smart prompt router honors negations, casual news on Fast, and math or physics on High`() {
        val negated = com.example.voice.SmartPromptRouter.route(
            rawPrompt = "Don't do deep research, just explain quantum physics in one sentence",
            textSlotModelName = "api-text-main",
        )
        assertEquals(com.example.voice.QueryRoute.FAST, negated.route)
        assertEquals("api-text-main", negated.modelName)
        assertTrue(negated.forcedByUser)

        val quickAnswer = com.example.voice.SmartPromptRouter.route(
            rawPrompt = "Quick answer, no deep research: what is today's news headlines?",
            textSlotModelName = "api-text-main",
        )
        assertEquals(com.example.voice.QueryRoute.FAST, quickAnswer.route)
        assertTrue(quickAnswer.useSearchGrounding)

        val casualNews = com.example.voice.SmartPromptRouter.route(
            rawPrompt = "What is the news today?",
            textSlotModelName = "api-text-main",
        )
        assertEquals(com.example.voice.QueryRoute.FAST, casualNews.route)
        assertTrue(casualNews.useSearchGrounding)

        val physicsDerivation = com.example.voice.SmartPromptRouter.route(
            rawPrompt = "Derive the time-independent quantum harmonic oscillator equation",
            textSlotModelName = "api-text-main",
        )
        assertEquals(com.example.voice.QueryRoute.COMPLEX, physicsDerivation.route)
        assertEquals("api-text-main", physicsDerivation.modelName)

        val longContext = com.example.voice.SmartPromptRouter.route(
            rawPrompt = "Summarize what we discussed",
            historyCharCount = 5000,
            textSlotModelName = "api-text-main",
        )
        assertEquals(com.example.voice.QueryRoute.COMPLEX, longContext.route)
    }

    @Test
    fun `model escalation policy detects escalation triggers, resolves available plan, and avoids key loops`() {
        assertTrue(com.example.voice.ModelEscalationPolicy.shouldEscalateResponse("[[ESCALATE_TO_HIGH]]", null))
        assertTrue(com.example.voice.ModelEscalationPolicy.shouldEscalateResponse("Partial output", "MAX_TOKENS"))
        assertTrue(com.example.voice.ModelEscalationPolicy.shouldEscalateResponse("```kotlin\nfun a() {", "STOP"))
        assertTrue(com.example.voice.ModelEscalationPolicy.shouldEscalateResponse("   ", "STOP"))
        assertFalse(com.example.voice.ModelEscalationPolicy.shouldEscalateResponse("Here is a concise answer.", "STOP"))

        assertTrue(
            com.example.voice.ModelEscalationPolicy.shouldEscalateFailure(
                com.example.voice.GeminiDirectApiException(429, "Quota exceeded", isInvalidKey = false),
            ),
        )
        assertTrue(
            com.example.voice.ModelEscalationPolicy.shouldEscalateFailure(
                com.example.voice.GeminiDirectApiException(404, "Model not found", isInvalidKey = false),
            ),
        )
        assertFalse(
            com.example.voice.ModelEscalationPolicy.shouldEscalateFailure(
                com.example.voice.GeminiDirectApiException(401, "Invalid API key", isInvalidKey = true),
            ),
        )

        val available = listOf(
            com.example.voice.GeminiAvailableModel("text-model-a", "Text Model A", supportedMethods = listOf("generateContent")),
            com.example.voice.GeminiAvailableModel("text-model-b", "Text Model B", supportedMethods = listOf("generateContent")),
            com.example.voice.GeminiAvailableModel("image-model-x", "Image Model X", supportedMethods = listOf("predict")),
        )
        // Missing/stale model returns null rather than silently substituting another model.
        assertEquals(
            null,
            com.example.voice.ModelEscalationPolicy.resolveCustomModels(
                configuredText = "missing-model",
                available = available,
            ),
        )
        val plan = com.example.voice.ModelEscalationPolicy.resolveCustomModels(
            configuredText = "text-model-a",
            available = available,
        )
        assertEquals("text-model-a", plan?.textModel)
        assertEquals(listOf("text-model-b"), plan?.fallbackModels)
    }

    @Test
    fun `viewModel persists active slot model selections independently`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(com.example.voice.WakeWordContract.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val cached = listOf(
            com.example.voice.GeminiAvailableModel("text-one", "Text One", supportedMethods = listOf("generateContent"), inputModalities = listOf("TEXT", "AUDIO"), outputModalities = listOf("TEXT")),
            com.example.voice.GeminiAvailableModel("audio-tts-one", "Audio TTS One", supportedMethods = listOf("generateContent"), inputModalities = listOf("TEXT"), outputModalities = listOf("AUDIO")),
        )
        prefs.edit().putString("ai_available_gemini_models_json", com.example.voice.GeminiModelSelector.encodeModelsJson(cached)).apply()

        val vm = VoiceEngineViewModel(app)
        vm.setSelectedModelForSlot(com.example.voice.ModelWorkSlot.TEXT, "text-one")
        vm.setSelectedModelForSlot(com.example.voice.ModelWorkSlot.AUDIO, "audio-tts-one")

        val recreated = VoiceEngineViewModel(app)
        assertEquals("text-one", recreated.uiState.value.settings.selectedTextModelId)
        assertEquals("audio-tts-one", recreated.uiState.value.settings.selectedAudioModelId)

        recreated.setSelectedModelForSlot(com.example.voice.ModelWorkSlot.TEXT, "")
        recreated.setSelectedModelForSlot(com.example.voice.ModelWorkSlot.AUDIO, "")
        prefs.edit().remove("ai_available_gemini_models_json").apply()
    }
}
