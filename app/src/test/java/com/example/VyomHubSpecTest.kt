package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import org.robolectric.Shadows
import androidx.test.core.app.ApplicationProvider
import com.example.hub.VyomCommandExecution
import com.example.hub.VyomCommandPhase
import com.example.hub.VyomDeviceStatus
import com.example.hub.VyomHttpResult
import com.example.hub.VyomHubAssistantEngine
import com.example.hub.VyomHubClient
import com.example.hub.VyomHubDefaults
import com.example.hub.VyomHubTab
import com.example.hub.VyomHubUiState
import com.example.hub.VyomHubViewModel
import com.example.hub.VyomLocalCommandExecutor
import com.example.hub.VyomMemory
import com.example.hub.VyomMessage
import com.example.hub.VyomPendingQueueStore
import com.example.hub.VyomSocketState
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.screens.VyomControlTab
import com.example.ui.screens.VyomHubScreen
import com.example.ui.screens.VyomMemoriesTab
import com.example.ui.screens.VyomSettingsTab
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VyomHubSpecTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildWebSocketUrl_usesWssAndMobileDeviceAndTokenQueryParams() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val client = VyomHubClient(
            scope = scope,
            baseUrlProvider = { VyomHubDefaults.BASE_URL },
            secretProvider = { "my-secret+123" },
        )
        val wsUrl = client.buildWebSocketUrl(VyomHubDefaults.BASE_URL, "my-secret+123")
        assertEquals(
            "wss://vyom-hub.rocky-crater.workers.dev/ws?device=mobile&token=my-secret%2B123",
            wsUrl,
        )
        client.release()
        scope.cancel()
    }

    @Test
    fun httpEndpoints_sendProperAuthAndParseContextMemoriesAndCommandStatuses() = runBlocking {
        var lastHealthAuth: String? = "UNCHECKED"
        var lastContextAuth: String? = null
        var lastMessageBody = ""
        var lastMemoryPostBody = ""
        var lastDeletedPath = ""
        var commandCodeToReturn = 200
        var commandJsonToReturn = """{"ok":true,"result":{"cpu":18,"ram":54,"summary":"CPU 18%, RAM 54%"}}"""

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            lastHealthAuth = ex.requestHeaders.getFirst("Authorization")
            val body = """{"ok":true,"service":"vyom-hub","pcOnline":true,"mobileOnline":true,"timestamp":1700000000000}"""
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/context") { ex ->
            lastContextAuth = ex.requestHeaders.getFirst("Authorization")
            if (lastContextAuth != "Bearer valid-secret") {
                val err = """{"error":"unauthorized"}""".toByteArray()
                ex.sendResponseHeaders(401, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            }
            val payload = JSONObject().apply {
                put("ok", true)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("id", "m1").put("role", "user").put("content", "Hi from PC").put("device", "pc").put("timestamp", 1000L))
                        put(JSONObject().put("id", "m2").put("role", "assistant").put("content", "Hello!").put("device", "pc").put("timestamp", 2000L))
                    },
                )
                put(
                    "memories",
                    JSONArray().apply {
                        put(JSONObject().put("id", "mem1").put("key", "editor").put("content", "Uses Neovim").put("source", "pc"))
                    },
                )
                put("status", JSONObject().put("pcOnline", true).put("mobileOnline", true))
            }.toString().toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/messages") { ex ->
            lastMessageBody = ex.requestBody.bufferedReader().readText()
            val payload = JSONObject().apply {
                put("ok", true)
                put(
                    "message",
                    JSONObject()
                        .put("id", "srv_msg_1")
                        .put("role", "user")
                        .put("content", "Hello from mobile")
                        .put("device", "mobile")
                        .put("timestamp", 3000L),
                )
            }.toString().toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/memories") { ex ->
            when (ex.requestMethod) {
                "POST" -> {
                    lastMemoryPostBody = ex.requestBody.bufferedReader().readText()
                    val resp = """{"ok":true,"memory":{"id":"mem2","key":"city","content":"Bengaluru","source":"mobile"}}""".toByteArray()
                    ex.sendResponseHeaders(200, resp.size.toLong())
                    ex.responseBody.use { it.write(resp) }
                }
                "DELETE" -> {
                    lastDeletedPath = ex.requestURI.rawPath
                    val resp = """{"ok":true}""".toByteArray()
                    ex.sendResponseHeaders(200, resp.size.toLong())
                    ex.responseBody.use { it.write(resp) }
                }
                else -> {
                    val resp = """{"ok":true,"memories":[]}""".toByteArray()
                    ex.sendResponseHeaders(200, resp.size.toLong())
                    ex.responseBody.use { it.write(resp) }
                }
            }
        }
        server.createContext("/command") { ex ->
            val bytes = commandJsonToReturn.toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(commandCodeToReturn, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()

        val baseUrl = "http://127.0.0.1:${server.address.port}"
        var currentSecret = "valid-secret"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val client = VyomHubClient(
            scope = scope,
            baseUrlProvider = { baseUrl },
            secretProvider = { currentSecret },
        )

        try {
            val health = client.fetchHealth()
            assertTrue(health.ok)
            assertTrue(health.pcOnline)
            assertNull("GET /health must be public without Authorization header", lastHealthAuth)

            val ctxRes = client.fetchContext(20)
            assertTrue(ctxRes is VyomHttpResult.Success)
            val ctx = (ctxRes as VyomHttpResult.Success).data
            assertEquals("Bearer valid-secret", lastContextAuth)
            assertEquals(2, ctx.messages.size)
            assertEquals("pc", ctx.messages[0].device)
            assertEquals(1, ctx.memories.size)
            assertEquals("editor", ctx.memories[0].key)

            val postRes = client.postMessage("user", "Hello from mobile", "mobile")
            assertTrue(postRes is VyomHttpResult.Success)
            val postedJson = JSONObject(lastMessageBody)
            assertEquals("mobile", postedJson.getString("device"))
            assertEquals("user", postedJson.getString("role"))

            val memRes = client.saveMemory("city", "Bengaluru", "mobile")
            assertTrue(memRes is VyomHttpResult.Success)
            assertEquals("mobile", JSONObject(lastMemoryPostBody).getString("source"))

            val delRes = client.deleteMemory("my key")
            assertTrue(delRes is VyomHttpResult.Success)
            assertEquals("/memories/my%20key", lastDeletedPath)

            // Command 200 ok=true
            val okCmd = client.sendPcCommand("system_status", JSONObject())
            assertTrue(okCmd.ok)
            assertEquals(200, okCmd.httpCode)
            assertTrue(okCmd.summary.contains("CPU 18%"))

            // Command 503 offline
            commandCodeToReturn = 503
            commandJsonToReturn = """{"ok":false,"error":"target_device_offline"}"""
            val offlineCmd = client.sendPcCommand("open_app", JSONObject().put("name", "Spotify"))
            assertFalse(offlineCmd.ok)
            assertEquals(503, offlineCmd.httpCode)
            assertEquals("target_device_offline", offlineCmd.errorCode)

            // Command 504 timeout
            commandCodeToReturn = 504
            commandJsonToReturn = """{"ok":false,"error":"command_timeout"}"""
            val timeoutCmd = client.sendPcCommand("ask_vyom", JSONObject().put("prompt", "hi"))
            assertFalse(timeoutCmd.ok)
            assertEquals(504, timeoutCmd.httpCode)
            assertEquals("command_timeout", timeoutCmd.errorCode)

            // Command 200 with ok=false
            commandCodeToReturn = 200
            commandJsonToReturn = """{"ok":false,"error":"app_not_found"}"""
            val failedOkCmd = client.sendPcCommand("open_app", JSONObject().put("name", "Nope"))
            assertFalse(failedOkCmd.ok)
            assertEquals(200, failedOkCmd.httpCode)
            assertEquals("app_not_found", failedOkCmd.errorCode)

            // 401 unauthorized on /context
            currentSecret = "wrong-secret"
            val unauth = client.fetchContext(20)
            assertTrue(unauth is VyomHttpResult.Error && unauth.isUnauthorized)
        } finally {
            client.release()
            scope.cancel()
            server.stop(0)
        }
    }

    @Test
    fun assistantEngine_normalizesSyncedHistoryWithPcTagsAndAlternatingRoles() {
        val engine = VyomHubAssistantEngine()
        val history = listOf(
            VyomMessage("0", "assistant", "Leading model turn", "pc", 10L),
            VyomMessage("1", "user", "Check PC status", "pc", 20L),
            VyomMessage("cmd1", "system", "cmd", "mobile", 25L, commandCard = VyomCommandExecution("c1", "outgoing", "system_status")),
            VyomMessage("2", "assistant", "CPU is 12%.", "pc", 30L),
            VyomMessage("3", "user", "Also open Chrome", "pc", 40L),
        )
        val (contents, effectivePrompt) = engine.normalizeHistoryAndPrompt(history, "What is my RAM?")
        // Leading model message dropped; trailing user message merged into prompt so history ends on model.
        assertEquals(2, contents.size)
        assertEquals("user", contents[0].role)
        assertEquals("model", contents[1].role)
        assertTrue(effectivePrompt.contains("[from PC] Also open Chrome"))
        assertTrue(effectivePrompt.contains("What is my RAM?"))
    }

    @Test
    fun localCommandExecutor_handlesDeviceStatusClipboardNotifyAskVyomAndValidation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        var lastBannerTitle = ""
        var lastBannerMessage = ""
        val executor = VyomLocalCommandExecutor(
            context = app,
            shouldVibrate = { false },
            onToastBanner = { title, message, _ ->
                lastBannerTitle = title
                lastBannerMessage = message
            },
            onAskVyomPrompt = { prompt -> "Reply for: $prompt" },
        )

        val statusOut = executor.execute("device_status", JSONObject())
        assertTrue(statusOut.ok)
        assertEquals(true, statusOut.result?.getBoolean("online"))
        assertEquals("android", statusOut.result?.getString("platform"))
        assertTrue(statusOut.result!!.has("timestamp"))

        val clipOut = executor.execute("copy_clipboard", JSONObject().put("text", "vyom-clip-test"))
        assertTrue(clipOut.ok)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("vyom-clip-test", cm.primaryClip?.getItemAt(0)?.text?.toString())

        val notifyOut = executor.execute("notify", JSONObject().put("title", "PC Alert").put("message", "Build finished"))
        assertTrue(notifyOut.ok)
        assertEquals("PC Alert", lastBannerTitle)
        assertEquals("Build finished", lastBannerMessage)

        val askOut = executor.execute("ask_vyom", JSONObject().put("prompt", "Summarize day"))
        assertTrue(askOut.ok)
        assertEquals("Reply for: Summarize day", askOut.result?.getString("reply"))

        val badScheme = executor.execute("open_url", JSONObject().put("url", "javascript:alert(1)"))
        assertFalse(badScheme.ok)

        val badTarget = executor.execute("open_intent", JSONObject().put("target", "invalid").put("value", "123"))
        assertFalse(badTarget.ok)

        executor.shutdown()
    }

    @Test
    fun vyomHubScreen_rendersBadgesTabsAndNavigatesBetweenTabs() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VyomHubViewModel(app)
        vm.clearSecret()

        composeRule.setContent {
            VoiceOrbTheme {
                VyomHubScreen(
                    viewModel = vm,
                    onOpenClassicOrb = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_status_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("ws_status_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_chat").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_memories").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_control").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_settings").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_memories").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("memory_key_input").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_control").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_cmd_system_status").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vyom_secret_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun vyomMemoriesControlAndSettingsTabs_filterDeleteAndRenderCommandLog() {
        var deletedId = ""
        val sampleMemories = listOf(
            VyomMemory(id = "1", key = "browser", content = "Prefers Firefox", source = "pc"),
            VyomMemory(id = "2", key = "coffee", content = "Drinks black coffee", source = "mobile"),
        )
        val state = VyomHubUiState(
            activeTab = VyomHubTab.MEMORIES,
            hasSecret = true,
            maskedSecretPreview = "vy••••99",
            deviceStatus = VyomDeviceStatus(pcOnline = true, mobileOnline = true),
            socketState = VyomSocketState.CONNECTED,
            memories = sampleMemories,
            commandLog = listOf(
                VyomCommandExecution(
                    id = "c1",
                    direction = "outgoing",
                    action = "system_status",
                    phase = VyomCommandPhase.SUCCESS,
                    statusCode = 200,
                    resultSummary = "CPU 12%, RAM 48%",
                ),
            ),
        )

        composeRule.setContent {
            VoiceOrbTheme {
                VyomMemoriesTab(
                    state = state,
                    onRefresh = {},
                    onAddMemory = { _, _ -> },
                    onDeleteMemory = { deletedId = it.id },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("memories_lazy_list").performScrollToNode(hasText("Prefers Firefox"))
        composeRule.onNodeWithText("Prefers Firefox").assertIsDisplayed()
        composeRule.onNodeWithTag("memories_lazy_list").performScrollToNode(hasText("Drinks black coffee"))
        composeRule.onNodeWithText("Drinks black coffee").assertIsDisplayed()
        composeRule.onNodeWithTag("memories_lazy_list").performScrollToNode(hasText("Search memories…"))
        composeRule.onNodeWithTag("memory_filter_input").performTextInput("Firefox")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("memories_lazy_list").performScrollToNode(hasText("Prefers Firefox"))
        composeRule.onNodeWithText("Prefers Firefox").assertIsDisplayed()
        composeRule.onNodeWithText("Drinks black coffee").assertDoesNotExist()
        composeRule.onNodeWithTag("delete_memory_1").performClick()
        assertEquals("1", deletedId)
    }

    @Test
    fun vyomControlTab_triggersQuickActionAndShowsCommandCard() {
        var lastAction = ""
        val state = VyomHubUiState(
            hasSecret = true,
            maskedSecretPreview = "vy••••99",
            deviceStatus = VyomDeviceStatus(pcOnline = true, mobileOnline = true),
            commandLog = listOf(
                VyomCommandExecution(
                    id = "c1",
                    direction = "outgoing",
                    action = "media_control",
                    phase = VyomCommandPhase.OFFLINE,
                    statusCode = 503,
                    resultSummary = "PC is offline (503 target_device_offline).",
                ),
            ),
        )

        composeRule.setContent {
            VoiceOrbTheme {
                VyomControlTab(
                    state = state,
                    onSendPcCommand = { action, _ -> lastAction = action },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pc_cmd_system_status").performClick()
        assertEquals("system_status", lastAction)
        composeRule.onNodeWithTag("control_lazy_list")
            .performScrollToNode(hasText("PC is offline (503 target_device_offline)."))
        composeRule.onNodeWithText("PC is offline (503 target_device_offline).").assertIsDisplayed()
    }

    @Test
    fun vyomSettingsTab_acceptsAndSavesSecret() {
        var savedSecret = ""
        val state = VyomHubUiState(
            hasSecret = true,
            maskedSecretPreview = "vy••••99",
            deviceStatus = VyomDeviceStatus(pcOnline = true, mobileOnline = true),
        )

        composeRule.setContent {
            VoiceOrbTheme {
                VyomSettingsTab(
                    state = state,
                    onSaveSettings = { s, _ -> savedSecret = s },
                    onClearSecret = {},
                    onTestConnection = {},
                    onSpeakRepliesChanged = {},
                    onVibrateChanged = {},
                    onOpenClassicOrb = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vyom_secret_input").performScrollTo().performTextInput("new-token-xyz")
        composeRule.onNodeWithTag("vyom_secret_save_btn").performScrollTo().performClick()
        assertEquals("new-token-xyz", savedSecret)
    }

    @Test
    fun jarvisHomeScreen_preservesOriginalOrbAndShowsPcHubPill() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val voiceVm = VoiceEngineViewModel(app)
        var openedTab: VyomHubTab? = null
        val hubState = VyomHubUiState(
            hasSecret = true,
            maskedSecretPreview = "vy••••99",
            deviceStatus = VyomDeviceStatus(pcOnline = true, mobileOnline = true),
            socketState = VyomSocketState.CONNECTED,
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            VoiceOrbTheme {
                JarvisHomeScreen(
                    viewModel = voiceVm,
                    onOpenAccessibility = {},
                    onOpenSettings = {},
                    onOpenDeskDock = {},
                    onOpenLiveMode = {},
                    onOpenConsole = {},
                    vyomHubState = hubState,
                    onOpenVyomHub = { openedTab = it },
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("mic_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_pc_hub_pill").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(VyomHubTab.CHAT, openedTab)
    }

    @Test
    fun jarvisSettingsScreen_opensVyomCloudHubSubBranchWithoutNestedScrollCrash() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val voiceVm = VoiceEngineViewModel(app)
        val hubVm = VyomHubViewModel(app)

        composeRule.setContent {
            VoiceOrbTheme {
                JarvisSettingsScreen(
                    viewModel = voiceVm,
                    initialSection = HubSection.SETTINGS,
                    onOpenDeskDock = {},
                    onBack = {},
                    vyomHubViewModel = hubVm,
                    onOpenVyomHub = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("branch_vyom_hub_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_open_hub_chat_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("vyom_secret_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun vyomHubViewModel_routesPcAndMemoryQueriesOnlyWhenConfigured() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val hubVm = VyomHubViewModel(app)
        hubVm.clearSecret()

        assertFalse(hubVm.isConfigured())
        assertFalse(hubVm.shouldHandleViaHub("Open Chrome on my PC"))

        assertTrue(VyomHubViewModel.isHubRouteQuery("Check my PC system status"))
        assertTrue(VyomHubViewModel.isHubRouteQuery("Remember my laptop hostname in memory"))
        assertFalse(VyomHubViewModel.isHubRouteQuery("Open WhatsApp"))
        assertFalse(VyomHubViewModel.isHubRouteQuery("What is the weather in Tokyo?"))
    }

    @Test
    fun shouldCheckBackendBeforeOutput_checksAllExceptPureWebBrowsing() {
        // PC mentions always check Cloudflare
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Check my PC battery"))
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Search for latest news about my laptop"))

        // Remembering/memory mentions always check Cloudflare
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Remember I prefer dark mode"))
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Search for what I asked you to remember"))

        // General non-browsing queries always check Cloudflare
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("How are you today?"))
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Plan my afternoon schedule"))
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Turn on flashlight"))
        assertTrue(VyomHubViewModel.shouldCheckBackendBeforeOutput("Explain Kotlin coroutines"))

        // Pure web-browsing/search queries skip blocking pre-reply check
        assertFalse(VyomHubViewModel.shouldCheckBackendBeforeOutput("Search for latest AI news", useSearchGrounding = true))
        assertFalse(VyomHubViewModel.shouldCheckBackendBeforeOutput("Weather in Mumbai"))
        assertFalse(VyomHubViewModel.shouldCheckBackendBeforeOutput("Look up stock price of AAPL"))
        assertFalse(VyomHubViewModel.shouldCheckBackendBeforeOutput("Open https://example.com"))
        assertFalse(VyomHubViewModel.shouldCheckBackendBeforeOutput("What happened in today's match?", useSearchGrounding = true))
    }

    @Test
    fun vyomPendingQueueStore_persistsFifoDeduplicatesAndCapsAt100() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = VyomPendingQueueStore(app)
        store.clear()

        val t0 = 1_700_000_000_000L
        store.enqueue(role = "user", content = "Turn on flashlight", createdAtMillis = t0, id = "q1")
        // Duplicate within 5s window should be ignored
        store.enqueue(role = "user", content = "Turn on flashlight", createdAtMillis = t0 + 1_000L, id = "q1_dup")
        store.enqueue(role = "assistant", content = "Flashlight turned on.", createdAtMillis = t0 + 2_000L, id = "q2")

        // Reload via fresh instance to verify persistence
        val reloaded = VyomPendingQueueStore(app).loadAll()
        assertEquals(2, reloaded.size)
        assertEquals("q1", reloaded[0].id)
        assertEquals("q2", reloaded[1].id)

        store.incrementAttempt("q1")
        assertEquals(1, store.loadAll().first().attempts)

        store.removeById("q1")
        assertEquals(listOf("q2"), store.loadAll().map { it.id })

        // Verify 100-item FIFO cap drops oldest entries
        store.clear()
        for (i in 1..105) {
            store.enqueue(
                role = "user",
                content = "msg $i",
                createdAtMillis = t0 + (i * 10_000L),
                id = "cap_$i",
            )
        }
        val capped = store.loadAll()
        assertEquals(VyomHubDefaults.MAX_PENDING_QUEUE_SIZE, capped.size)
        assertEquals("cap_6", capped.first().id)
        assertEquals("cap_105", capped.last().id)
        store.clear()
    }

    @Test
    fun jarvisHomeScreen_showsQueuedCountOnPcHubPillWhenPending() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val voiceVm = VoiceEngineViewModel(app)
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            VoiceOrbTheme {
                JarvisHomeScreen(
                    viewModel = voiceVm,
                    onOpenSettings = {},
                    onOpenConsole = {},
                    onOpenAccessibility = {},
                    onOpenDeskDock = {},
                    onOpenLiveMode = {},
                    vyomHubState = VyomHubUiState(
                        hasSecret = true,
                        deviceStatus = VyomDeviceStatus(pcOnline = true),
                        pendingSyncCount = 3,
                    ),
                    onOpenVyomHub = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("home_pc_hub_pill").assertIsDisplayed()
        composeRule.onNodeWithText("PC ONLINE · 3Q").assertIsDisplayed()
    }
}
