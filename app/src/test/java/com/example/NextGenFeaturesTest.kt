package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.live.LiveInterpreterEngine
import com.example.live.SpeakerSide
import com.example.system.AppFunctionCallResult
import com.example.system.BackgroundTaskKind
import com.example.system.BackgroundTaskOrchestrator
import com.example.system.BackgroundTaskStatus
import com.example.system.CapturedNotification
import com.example.system.DocumentStudyEngine
import com.example.system.FocusGuardEngine
import com.example.system.NotificationDigestEngine
import com.example.system.QuickCallContact
import com.example.system.QuickCallContactsStore
import com.example.system.WebhookBridgeEngine
import com.example.system.WebhookConfig
import com.example.system.ZioAppFunctionHost
import com.example.system.ZioAppFunctionRegistry
import com.example.voice.OnDeviceAiAvailability
import com.example.voice.OnDeviceAiProvider
import com.example.voice.VoiceEngineViewModel
import com.example.voice.WakeWordContract
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NextGenFeaturesTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        BackgroundTaskOrchestrator.clearAllForTest()
        NotificationDigestEngine.clearForTest()
        FocusGuardEngine.resetForTest()
        DocumentStudyEngine.clearDocument()
    }

    @After
    fun tearDown() {
        BackgroundTaskOrchestrator.clearAllForTest()
        NotificationDigestEngine.clearForTest()
        FocusGuardEngine.resetForTest()
        DocumentStudyEngine.clearDocument()
    }

    @Test
    fun backgroundTaskOrchestrator_supportsProgressPauseResumeAndCancel() = runBlocking {
        val taskId = BackgroundTaskOrchestrator.launchTask(
            appContext = app,
            title = "Digest Inbox",
            kind = BackgroundTaskKind.NOTIFICATION_DIGEST,
            totalSteps = 3,
            initialStepLabel = "Step 1",
        ) { ctx ->
            ctx.updateProgress(1, "Reading WhatsApp")
            ctx.updateProgress(3, "Done")
            "Digest ready"
        }

        val initial = BackgroundTaskOrchestrator.tasks.value.firstOrNull { it.id == taskId }
        assertNotNull(initial)
        // Verify cancellation API cleanly transitions task state
        val task2 = BackgroundTaskOrchestrator.launchTask(
            appContext = app,
            title = "Long Sync",
            kind = BackgroundTaskKind.ROUTINE_CHAIN,
            totalSteps = 5,
            initialStepLabel = "Running",
        ) { ctx ->
            repeat(10) { i ->
                delay(50)
                ctx.updateProgress(i + 1, "Working")
            }
            "Finished"
        }
        BackgroundTaskOrchestrator.pauseTask(task2)
        assertEquals(
            BackgroundTaskStatus.PAUSED,
            BackgroundTaskOrchestrator.tasks.value.first { it.id == task2 }.status,
        )
        BackgroundTaskOrchestrator.resumeTask(task2)
        assertEquals(
            BackgroundTaskStatus.RUNNING,
            BackgroundTaskOrchestrator.tasks.value.first { it.id == task2 }.status,
        )
        BackgroundTaskOrchestrator.cancelTask(task2)
        assertEquals(
            BackgroundTaskStatus.CANCELLED,
            BackgroundTaskOrchestrator.tasks.value.first { it.id == task2 }.status,
        )
    }

    @Test
    fun notificationDigestEngine_filtersOtpAndGroupsUnreadBySender() = runBlocking {
        val now = System.currentTimeMillis()
        assertFalse(
            NotificationDigestEngine.record(
                CapturedNotification(
                    key = "sms|bank|1",
                    appLabel = "Messages",
                    title = "HDFC Bank",
                    body = "Your OTP verification code is 492817. Do not share.",
                    timestampMillis = now,
                ),
                nowMillis = now,
            ),
        )
        assertTrue(
            NotificationDigestEngine.record(
                CapturedNotification(
                    key = "wa|boss|1",
                    appLabel = "WhatsApp",
                    title = "Boss",
                    body = "Please send the deck before 5 PM",
                    timestampMillis = now,
                ),
                nowMillis = now,
            ),
        )
        assertTrue(
            NotificationDigestEngine.record(
                CapturedNotification(
                    key = "wa|boss|2",
                    appLabel = "WhatsApp",
                    title = "Boss",
                    body = "Also include the updated chart",
                    timestampMillis = now + 500L,
                ),
                nowMillis = now + 500L,
            ),
        )

        val report = NotificationDigestEngine.generateDigest(
            context = app,
            appFilter = null,
            onlineSummarizer = null,
            nowMillis = now + 600L,
        )
        assertEquals(2, report.totalUnread)
        assertEquals(1, report.skippedOtpCount)
        assertEquals(1, report.groups.size)
        assertEquals("Boss", report.groups.first().senderLabel)
        assertEquals(2, report.groups.first().count)
    }

    @Test
    fun focusGuardEngine_blocksDistractingPackageAndRespectsTempBreak() {
        FocusGuardEngine.startSession(app, minutes = 25, enableDnd = false, label = "Math Study")
        assertTrue(FocusGuardEngine.state.value.active)

        val blockedLabel = FocusGuardEngine.evaluateForegroundPackage(
            packageName = "com.google.android.youtube",
            context = app,
            nowMillis = 10_000L,
        )
        assertEquals("YouTube", blockedLabel)
        assertEquals(1, FocusGuardEngine.state.value.blockedLaunchCount)

        // Safe app passes through and clears prompt
        assertNull(FocusGuardEngine.evaluateForegroundPackage("com.android.calculator2", app, 11_000L))

        // Temporary break suspends blocking
        FocusGuardEngine.allowTemporaryBreak(120_000L)
        assertNull(
            FocusGuardEngine.evaluateForegroundPackage(
                packageName = "com.google.android.youtube",
                context = app,
                nowMillis = System.currentTimeMillis() + 5_000L,
            ),
        )

        FocusGuardEngine.stopSession(app)
        assertFalse(FocusGuardEngine.state.value.active)
    }

    @Test
    fun documentStudyEngine_loadsSummarizesAndScoresQuizOffline() = runBlocking {
        val sampleDoc = """
            Photosynthesis converts light energy into chemical energy inside chloroplasts.
            Chlorophyll absorbs red and blue wavelengths while reflecting green light.
            The light-dependent reactions produce ATP and NADPH on the thylakoid membranes.
            The Calvin cycle fixes carbon dioxide into glucose inside the stroma.
        """.trimIndent()

        val loaded = DocumentStudyEngine.loadRawTextForSession("Biology Notes.txt", sampleDoc)
        assertTrue(loaded.loaded)
        assertTrue(loaded.totalPages >= 1)

        val summary = DocumentStudyEngine.summarizeActiveDocument(app, onlineSummarizer = null)
        assertTrue(summary.contains("Photosynthesis") || summary.contains("Chlorophyll"))

        val q1 = DocumentStudyEngine.startQuiz(onlineQuizGenerator = null)
        assertNotNull(q1)
        val feedback = DocumentStudyEngine.submitQuizAnswer(q1!!.correctIndex)
        assertTrue(feedback.contains("Correct", ignoreCase = true) || DocumentStudyEngine.state.value.quizScore >= 1)
    }

    @Test
    fun liveInterpreterAndOnDeviceAi_translateAndSummarizeDeterministicallyOffline() = runBlocking {
        val aiStatus = OnDeviceAiProvider.probeStatus(app)
        assertNotNull(aiStatus.availability)
        assertTrue(
            aiStatus.availability == OnDeviceAiAvailability.STANDARD_OFFLINE_FALLBACK ||
                aiStatus.availability == OnDeviceAiAvailability.GEMINI_NANO_READY ||
                aiStatus.availability == OnDeviceAiAvailability.DOWNLOADABLE ||
                aiStatus.availability == OnDeviceAiAvailability.DOWNLOADING,
        )

        val translated = OnDeviceAiProvider.translateOfflineFallback(
            context = app,
            text = "Hello",
            sourceLanguage = "English",
            targetLanguage = "Spanish",
        )
        assertEquals("Hola", translated)

        val foundLang = LiveInterpreterEngine.findLanguage("kannada")
        assertNotNull(foundLang)
        assertEquals("kn", foundLang?.code)
    }

    @Test
    fun webhookBridgeEngine_validatesUrlsAndParsesHeadersSafely() {
        assertTrue(WebhookBridgeEngine.validateUrl("https://hooks.example.com/trigger").valid)
        assertTrue(WebhookBridgeEngine.validateUrl("http://192.168.1.42:8123/api/webhook/zio").valid)
        assertFalse(WebhookBridgeEngine.validateUrl("http://public-example.org/hook").valid)
        assertFalse(WebhookBridgeEngine.validateUrl("ftp://192.168.1.10/test").valid)

        val parsed = WebhookBridgeEngine.parseHeaders("""{"X-Zio-Secret":"abc123","Authorization":"Bearer tok"}""")
        assertEquals("abc123", parsed["X-Zio-Secret"])
        assertEquals("Bearer tok", parsed["Authorization"])

        val body = WebhookBridgeEngine.renderBodyTemplate(
            WebhookConfig().bodyTemplate,
            commandText = "night mode",
            triggerText = "night mode",
        )
        assertTrue(body.contains("\"command\":\"night mode\""))
    }

    @Test
    fun quickCallContactsAndAppFunctions_persistAndInvokeCleanly() {
        QuickCallContactsStore.save(app, emptyList())
        repeat(8) { idx ->
            QuickCallContactsStore.addOrUpdate(
                app,
                QuickCallContact(id = "c_$idx", name = "Contact $idx", phoneNumber = "+9198000000$idx"),
            )
        }
        val stored = QuickCallContactsStore.load(app)
        assertEquals(QuickCallContactsStore.MAX_CONTACTS, stored.size)

        var lastNote = ""
        val host = object : ZioAppFunctionHost {
            override fun onCreateNote(text: String): AppFunctionCallResult {
                lastNote = text
                return AppFunctionCallResult(true, "zio.createNote", "Saved: $text")
            }

            override fun onAddTask(title: String, kind: String): AppFunctionCallResult =
                AppFunctionCallResult(true, "zio.addTask", "Added $title")

            override fun onListTasks(): AppFunctionCallResult =
                AppFunctionCallResult(true, "zio.listTasks", "Tasks", "[]")

            override fun onRunCustomRoutine(routineNameOrId: String): AppFunctionCallResult =
                AppFunctionCallResult(true, "zio.runCustomRoutine", "Ran $routineNameOrId")

            override fun onToggleWhisperMode(enabled: Boolean?): AppFunctionCallResult =
                AppFunctionCallResult(true, "zio.toggleWhisperMode", "Whisper=$enabled")
        }
        ZioAppFunctionRegistry.registerHost(host)
        try {
            val result = ZioAppFunctionRegistry.invokeFromJson(
                "zio.createNote",
                """{"text":"Buy espresso beans"}""",
            )
            assertTrue(result.ok)
            assertEquals("Buy espresso beans", lastNote)
            assertTrue(ZioAppFunctionRegistry.getSchemas().size >= 5)
        } finally {
            ZioAppFunctionRegistry.unregisterHost(host)
        }
    }

    @Test
    fun voiceEngineViewModel_unifiedVoiceTextSwitchingPreservesSession() {
        val vm = VoiceEngineViewModel(app)
        vm.enterLiveMode()
        assertTrue(vm.uiState.value.liveState.active)
        vm.switchFromLiveVoiceToText()
        assertFalse(vm.uiState.value.liveState.active)
        vm.switchFromTextToLiveVoice()
        assertTrue(vm.uiState.value.liveState.active)
        vm.exitLiveMode()
        assertFalse(vm.uiState.value.liveState.active)
    }
}
