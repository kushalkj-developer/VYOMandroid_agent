package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import org.robolectric.Shadows
import androidx.test.core.app.ApplicationProvider
import com.example.hub.VyomCommandExecution
import com.example.hub.VyomCommandPhase
import com.example.hub.VyomDeviceStatus
import com.example.hub.VyomHealthErrorKind
import com.example.hub.VyomHttpResult
import com.example.hub.VyomHubAssistantEngine
import com.example.hub.VyomHubClient
import com.example.hub.VyomHubDefaults
import com.example.hub.VyomHubTab
import com.example.hub.VyomHubUiState
import com.example.hub.VyomHubViewModel
import com.example.hub.VyomLocalCommandExecutor
import com.example.hub.VyomMemory
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomMessage
import com.example.hub.VyomPendingQueueStore
import com.example.hub.VyomSecretStore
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VyomHubSpecTest {

    private fun freshTestAesKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildWebSocketUrl_usesWssAndMobileDeviceAndTokenQueryParams() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val client = VyomHubClient(
            scope = scope,
            baseUrlProvider = { "https://hub.example.org" },
            secretProvider = { "my-secret+123" },
        )
        assertEquals("", VyomHubDefaults.BASE_URL)
        assertEquals("", client.buildWebSocketUrl("", "my-secret+123"))
        assertEquals("", client.buildWebSocketUrl(VyomHubDefaults.PLACEHOLDER_URL, "my-secret+123"))
        val wsUrl = client.buildWebSocketUrl("https://hub.example.org", "my-secret+123")
        assertEquals(
            "wss://hub.example.org/ws?device=mobile&token=my-secret%2B123",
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
    fun vyomCommandRegistry_parsesDirectPcMouseAndScrollActions() {
        val scrollDown = VyomCommandRegistry.parseDirectPcAction("scroll down on pc")
        assertNotNull(scrollDown)
        assertEquals("scroll_mouse", scrollDown?.action)
        assertEquals("down", scrollDown?.params?.getString("direction"))
        assertEquals(5, scrollDown?.params?.getInt("amount"))

        val scrollUpIn = VyomCommandRegistry.parseDirectPcAction("scroll page up in pc")
        assertNotNull(scrollUpIn)
        assertEquals("scroll_mouse", scrollUpIn?.action)
        assertEquals("up", scrollUpIn?.params?.getString("direction"))

        val rightClick = VyomCommandRegistry.parseDirectPcAction("right click on pc")
        assertNotNull(rightClick)
        assertEquals("click_mouse", rightClick?.action)
        assertEquals("right", rightClick?.params?.getString("button"))

        val leftClick = VyomCommandRegistry.parseDirectPcAction("click in my pc")
        assertNotNull(leftClick)
        assertEquals("click_mouse", leftClick?.action)
        assertEquals("left", leftClick?.params?.getString("button"))

        val moveUp = VyomCommandRegistry.parseDirectPcAction("move mouse up on pc")
        assertNotNull(moveUp)
        assertEquals("move_mouse", moveUp?.action)
        assertEquals(0, moveUp?.params?.getInt("dx"))
        assertEquals(-100, moveUp?.params?.getInt("dy"))

        val hotkey = VyomCommandRegistry.parseDirectPcAction("press ctrl c on pc")
        assertNotNull(hotkey)
        assertEquals("hotkey", hotkey?.action)
        assertEquals("ctrl+c", hotkey?.params?.getString("keys"))

        // Direct PC open app and open url tests
        val openChrome = VyomCommandRegistry.parseDirectPcAction("open chrome on pc")
        assertNotNull(openChrome)
        assertEquals("open_app", openChrome?.action)
        assertEquals("chrome", openChrome?.params?.getString("name"))

        val openChromeIn = VyomCommandRegistry.parseDirectPcAction("open chrome in pc")
        assertNotNull(openChromeIn)
        assertEquals("open_app", openChromeIn?.action)
        assertEquals("chrome", openChromeIn?.params?.getString("name"))

        val openYouTube = VyomCommandRegistry.parseDirectPcAction("open YouTube on my pc")
        assertNotNull(openYouTube)
        assertEquals("open_url", openYouTube?.action)
        assertEquals("https://www.youtube.com", openYouTube?.params?.getString("url"))

        val closeChrome = VyomCommandRegistry.parseDirectPcAction("close chrome on pc")
        assertNotNull(closeChrome)
        assertEquals("close_app", closeChrome?.action)
        assertEquals("chrome", closeChrome?.params?.getString("name"))

        val playPc = VyomCommandRegistry.parseDirectPcAction("play on pc")
        assertNotNull(playPc)
        assertEquals("media_control", playPc?.action)
        assertEquals("play", playPc?.params?.getString("command"))

        val pcStatus = VyomCommandRegistry.parseDirectPcAction("pc status")
        assertNotNull(pcStatus)
        assertEquals("system_status", pcStatus?.action)

        val lockPc = VyomCommandRegistry.parseDirectPcAction("lock pc")
        assertNotNull(lockPc)
        assertEquals("lock_pc", lockPc?.action)

        // App cleaning / target affix sanitization tests
        assertEquals("chrome", VyomCommandRegistry.cleanAppQuery("open chrome on mobile"))
        assertEquals("chrome", VyomCommandRegistry.cleanAppQuery("chrome on mobile"))
        assertEquals("chrome", VyomCommandRegistry.cleanAppQuery("open chrome in pc"))
        assertEquals("YouTube", VyomCommandRegistry.cleanAppQuery("open YouTube on my pc"))
        assertEquals("settings", VyomCommandRegistry.cleanAppQuery("open the settings app on my phone"))
        assertEquals("whatsapp", VyomCommandRegistry.cleanAppQuery("on mobile open whatsapp"))

        assertEquals("scroll down", VyomCommandRegistry.stripPcTargetAffixes("scroll down on pc"))
        assertEquals("click button", VyomCommandRegistry.stripPcTargetAffixes("on pc: click button"))
        assertNull(VyomCommandRegistry.parseDirectPcAction("scroll down"))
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
                    isOwnerAccessEnabled = true,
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
                    isOwnerAccessEnabled = true,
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
                    isOwnerAccessEnabled = true,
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
                    isOwnerAccessEnabled = true,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("home_pc_hub_pill").assertIsDisplayed()
        composeRule.onNodeWithText("PC ONLINE · 3Q").assertIsDisplayed()
    }

    @Test
    fun pcTargetedCommands_areNotInterceptedAsMobileFastLocalCommands() {
        val pcPhrases = listOf(
            "Open YouTube on PC",
            "open youtube on my laptop",
            "Open Chrome on computer",
            "Pause music on desktop",
            "Open YouTube on Windows",
            "Mute my p.c.",
        )
        for (phrase in pcPhrases) {
            assertTrue("Expected PC target for: $phrase", VyomHubViewModel.isPcTargetQuery(phrase))
            val intent = com.example.voice.ZioRequestPipeline.parseInputIntent(phrase, emptyList())
            assertEquals(
                "Expected StandardQuery (not mobile FastLocalCommand) for: $phrase",
                com.example.voice.PipelineIntent.StandardQuery,
                intent,
            )
        }

        // Plain mobile command without PC target still uses FastLocalCommand
        val mobileIntent = com.example.voice.ZioRequestPipeline.parseInputIntent("Open YouTube", emptyList())
        assertTrue(mobileIntent is com.example.voice.PipelineIntent.FastLocalCommand)
    }

    @Test
    fun customAppMacro_openChrome_doesNotHijackOpenChromeOnMyPc() {
        val macro = com.example.macro.CustomAppMacro(
            id = "m_chrome",
            title = "Open Chrome",
            triggerPhrase = "open chrome",
            targetAppName = "Chrome",
            steps = listOf(
                com.example.macro.MacroStep(
                    type = com.example.macro.MacroStepType.LAUNCH_APP,
                    target = "Chrome",
                    stageLabel = "OPENING",
                ),
            ),
            enabled = true,
        )
        // Mobile phrase still matches the macro
        org.junit.Assert.assertNotNull(com.example.macro.CustomAppMacrosCodec.findMatchingMacro("open chrome", listOf(macro)))
        // PC phrase must NEVER match the prefix macro
        assertNull(com.example.macro.CustomAppMacrosCodec.findMatchingMacro("open chrome on my PC", listOf(macro)))
        assertNull(com.example.macro.CustomAppMacrosCodec.findMatchingMacro("open chrome on laptop", listOf(macro)))
    }

    @Test
    fun voiceOrb_submitTextQueryOpenChromeOnPc_neverLaunchesMobileApp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.clearNextStartedActivities()

        val voiceVm = VoiceEngineViewModel(app)
        voiceVm.addCustomAppMacro(
            title = "Open Chrome",
            triggerPhrase = "open chrome",
            targetAppName = "Chrome",
            steps = listOf(
                com.example.macro.MacroStep(
                    type = com.example.macro.MacroStepType.LAUNCH_APP,
                    target = "Chrome",
                    stageLabel = "OPENING",
                ),
            ),
        )

        voiceVm.submitTextQuery("open chrome on my PC")
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertNull("Chrome must NOT be launched on mobile for a PC command", shadowApp.nextStartedActivity)
        assertEquals("PC ROUTE", voiceVm.uiState.value.lastPipelineTrace?.intentLabel)
        assertFalse(voiceVm.uiState.value.assistantReply.contains("Opening Chrome", ignoreCase = true))
        assertTrue(voiceVm.uiState.value.assistantReply.contains("VYOM_SECRET", ignoreCase = true))
    }

    @Test
    fun vyomHubClient_openChromeOnPc_503Offline_neverLaunchesMobileApp() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.clearNextStartedActivities()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        var capturedTo = ""
        var capturedAction = ""
        server.createContext("/command") { exchange ->
            val bodyText = exchange.requestBody.bufferedReader().readText()
            val reqJson = JSONObject(bodyText)
            capturedTo = reqJson.optString("to")
            capturedAction = reqJson.optString("action")
            val respBytes = """{"ok":false,"error":"target_device_offline"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(503, respBytes.size.toLong())
            exchange.responseBody.use { it.write(respBytes) }
        }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val client = VyomHubClient(
                scope = scope,
                baseUrlProvider = { "http://127.0.0.1:$port" },
                secretProvider = { "test-secret" },
            )
            val resp = client.sendPcCommand("open_app", JSONObject().put("name", "Chrome"))
            assertEquals("pc", capturedTo)
            assertEquals("open_app", capturedAction)
            assertFalse(resp.ok)
            assertEquals(503, resp.httpCode)
            assertEquals("target_device_offline", resp.errorCode)
            assertTrue(resp.summary.contains("offline", ignoreCase = true))
            assertNull("503 PC offline must NEVER launch Chrome on mobile", shadowApp.nextStartedActivity)
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }

    @Test
    fun vyomHubClient_incomingCommandFilter_requiresExactMobileTarget() {
        assertTrue(VyomHubClient.shouldAcceptIncomingCommand("cmd1", "open_url", "mobile"))
        assertFalse(VyomHubClient.shouldAcceptIncomingCommand("cmd2", "open_url", ""))
        assertFalse(VyomHubClient.shouldAcceptIncomingCommand("cmd3", "open_app", "pc"))
        assertFalse(VyomHubClient.shouldAcceptIncomingCommand("", "open_url", "mobile"))
        assertFalse(VyomHubClient.shouldAcceptIncomingCommand("cmd4", "", "mobile"))
    }

    @Test
    fun vyomCommandRegistry_routesTargetsAndFlagsSensitiveActions() {
        assertEquals(
            com.example.hub.VyomCommandTarget.PC,
            com.example.hub.VyomCommandRegistry.parseCommandTarget("Take a screenshot on my PC"),
        )
        assertEquals(
            com.example.hub.VyomCommandTarget.PC,
            com.example.hub.VyomCommandRegistry.parseCommandTarget("Mute my p.c."),
        )
        assertEquals(
            com.example.hub.VyomCommandTarget.BOTH,
            com.example.hub.VyomCommandRegistry.parseCommandTarget("Open Chrome on both devices"),
        )
        assertEquals(
            com.example.hub.VyomCommandTarget.BOTH,
            com.example.hub.VyomCommandRegistry.parseCommandTarget("Notify my phone and PC"),
        )
        assertEquals(
            com.example.hub.VyomCommandTarget.MOBILE,
            com.example.hub.VyomCommandRegistry.parseCommandTarget("Set a timer for 5 minutes"),
        )
        assertTrue(VyomHubViewModel.isPcTargetQuery("Open Chrome on both"))

        // Sensitive action gating
        assertTrue(com.example.hub.VyomCommandRegistry.isSensitiveAction("lock_pc"))
        assertTrue(com.example.hub.VyomCommandRegistry.isSensitiveAction("sleep"))
        assertTrue(com.example.hub.VyomCommandRegistry.isSensitiveAction("shutdown"))
        assertTrue(com.example.hub.VyomCommandRegistry.isSensitiveAction("close_app"))
        assertFalse(com.example.hub.VyomCommandRegistry.isSensitiveAction("system_status"))
        assertFalse(com.example.hub.VyomCommandRegistry.isSensitiveAction("screenshot"))
        val closeConfirm = com.example.hub.VyomCommandRegistry.buildConfirmation(
            "close_app",
            JSONObject().put("name", "Spotify"),
        )
        org.junit.Assert.assertNotNull(closeConfirm)
        assertTrue(closeConfirm!!.title.contains("Spotify"))
    }

    @Test
    fun vyomHubClient_summarizesNewPcCommandResults() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val client = VyomHubClient(
                scope = scope,
                baseUrlProvider = { "https://vyom-hub.example" },
                secretProvider = { "test-secret" },
            )
            val appsSummary = client.summarizeCommandResult(
                "list_running_apps",
                JSONObject().put("apps", JSONArray(listOf("Chrome", "VS Code", "Spotify"))),
            )
            assertEquals("Running (3): Chrome, VS Code, Spotify", appsSummary)

            val filesSummary = client.summarizeCommandResult(
                "search_files",
                JSONObject().put("files", JSONArray(listOf("report.pdf", "notes.txt"))),
            )
            assertEquals("Found 2: report.pdf, notes.txt", filesSummary)

            val shotSummary = client.summarizeCommandResult(
                "screenshot",
                JSONObject().put("path", "C:\\Shots\\s1.png"),
            )
            assertEquals("Screenshot saved: C:\\Shots\\s1.png", shotSummary)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun vyomLocalCommandExecutor_handlesUpgradedMobileActions() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var savedNoteContent = ""
        val exec = VyomLocalCommandExecutor(
            context = app,
            shouldVibrate = { false },
            onToastBanner = { _, _, _ -> },
            onAskVyomPrompt = { "ok" },
            onSaveNote = { key, content ->
                savedNoteContent = "$key:$content"
                VyomHttpResult.Success(VyomMemory(id = "n1", key = key.orEmpty(), content = content))
            },
        )
        try {
            // take_note delegates cleanly to cloud memory callback
            val noteRes = exec.execute("take_note", JSONObject().put("key", "groceries").put("content", "Buy milk"))
            assertTrue(noteRes.ok)
            assertEquals("groceries:Buy milk", savedNoteContent)

            // Validation checks for new actions
            assertFalse(exec.execute("open_app", JSONObject()).ok)
            assertFalse(exec.execute("set_timer", JSONObject().put("seconds", -5)).ok)
            assertFalse(exec.execute("set_alarm", JSONObject().put("hour", 25)).ok)
            assertFalse(exec.execute("media_control", JSONObject().put("level", 150)).ok)

            // ring_phone stop path succeeds cleanly
            val stopRing = exec.execute("ring_phone", JSONObject().put("stop", true))
            assertTrue(stopRing.ok)
        } finally {
            exec.shutdown()
        }
    }

    @Test
    fun vyomControlTab_requiresConfirmationBeforeLockPc() {
        val dispatched = mutableListOf<String>()
        val state = VyomHubUiState(
            hasSecret = true,
            deviceStatus = VyomDeviceStatus(pcOnline = true, mobileOnline = true),
        )
        composeRule.setContent {
            VoiceOrbTheme {
                VyomControlTab(
                    state = state,
                    onSendPcCommand = { action, _ -> dispatched.add(action) },
                )
            }
        }
        composeRule.waitForIdle()

        // New quick action chips are accessible
        composeRule.onNodeWithTag("pc_cmd_screenshot").assertIsDisplayed()
        composeRule.onNodeWithTag("pc_cmd_list_running_apps").assertIsDisplayed()

        // Scroll to Power & Safety section and tap Lock PC
        composeRule.onNodeWithTag("control_lazy_list")
            .performScrollToNode(hasText("Lock PC"))
        composeRule.onNodeWithTag("pc_cmd_lock_pc").performClick()
        composeRule.waitForIdle()

        // Dialog must appear and NOTHING is dispatched yet
        assertTrue(dispatched.isEmpty())
        composeRule.onNodeWithText("Lock your PC?").assertIsDisplayed()

        // Cancel dismisses without sending
        composeRule.onNodeWithTag("pc_confirm_dialog_cancel").performClick()
        composeRule.waitForIdle()
        assertTrue(dispatched.isEmpty())

        // Tap Lock PC again and confirm
        composeRule.onNodeWithTag("pc_cmd_lock_pc").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pc_confirm_dialog_confirm").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("lock_pc"), dispatched)
    }

    @Test
    fun vyomCommandRegistry_selectiveBackendSync_onlyPcAndMemoryTriggers() {
        val shouldSync = listOf(
            "Open Chrome on my PC",
            "Mute laptop",
            "Open link on both devices",
            "Remember my locker PIN is 4455",
            "Yaad rakhna kal 10 baje meeting hai",
            "Yad rakhna my bike is near gate 2",
            "Its important my exam is on Friday",
            "It's important server port is 8080",
            "Don't forget to pay electricity bill",
            "Bhoolna mat aaj 8 baje call karna",
            "Keep in mind I prefer dark mode",
            "Note this down: wifi password alpha",
            "Save this to memory: birthday is May 4",
            "Note kar lo train 6 baje hai",
        )
        for (phrase in shouldSync) {
            assertTrue(
                "Expected backend sync = true for: $phrase",
                com.example.hub.VyomCommandRegistry.shouldSyncToBackend(phrase),
            )
            assertTrue(
                "Expected hub route = true for: $phrase",
                VyomHubViewModel.isHubRouteQuery(phrase),
            )
        }

        val shouldNotSync = listOf(
            "Open WhatsApp",
            "Open YouTube",
            "Turn on flashlight",
            "Set a timer for 5 minutes",
            "Tell me a joke",
            "What is the weather in Mumbai?",
            "Why is sleep important?",
            "Turn on battery saver",
        )
        for (phrase in shouldNotSync) {
            assertFalse(
                "Expected backend sync = false for: $phrase",
                com.example.hub.VyomCommandRegistry.shouldSyncToBackend(phrase),
            )
            assertFalse(
                "Expected hub route = false for: $phrase",
                VyomHubViewModel.isHubRouteQuery(phrase),
            )
        }
    }

    @Test
    fun vyomHubViewModel_and_voiceOrb_selectivelySyncOnlyPcAndMemoryCommands() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val queueStore = VyomPendingQueueStore(app)
        queueStore.clear()

        val hubVm = VyomHubViewModel(app)
        hubVm.clearSecret()

        // Ordinary mobile commands MUST NOT be saved or queued to backend
        hubVm.recordUserInput("Open WhatsApp")
        hubVm.recordAssistantReply("Opening WhatsApp.")
        hubVm.recordExternalVoiceTurn("Turn on flashlight", "Flashlight activated.")
        assertTrue(queueStore.loadAll().isEmpty())

        // PC commands and remember/yaad rakhna/important inputs MUST be saved/queued
        hubVm.recordUserInput("Yaad rakhna kal 9 baje class hai")
        hubVm.recordAssistantReply("Noted, I will remember that.")
        hubVm.recordUserInput("Its important my flight is at 7 AM")
        hubVm.recordAssistantReply("Saved as important.")
        val queued = queueStore.loadAll()
        assertEquals(4, queued.size)
        assertTrue(queued.any { it.role == "user" && it.content.contains("Yaad rakhna") })
        assertTrue(queued.any { it.role == "assistant" && it.content.contains("Saved as important") })
        queueStore.clear()

        // Verify VoiceEngineViewModel bridge only receives sync calls for qualifying turns
        val voiceVm = VoiceEngineViewModel(app)
        val recordedUsers = mutableListOf<String>()
        val recordedReplies = mutableListOf<String>()
        voiceVm.vyomHubBridge = object : com.example.voice.VyomHubBridge {
            override fun isConfigured(): Boolean = false
            override fun shouldHandleViaHub(query: String): Boolean = VyomHubViewModel.isHubRouteQuery(query)
            override fun shouldSyncToBackend(query: String): Boolean = VyomHubViewModel.shouldSyncToBackend(query)
            override fun shouldCheckBackendBeforeOutput(query: String, useSearchGrounding: Boolean): Boolean = true
            override fun buildSharedContextSnippet(): String = ""
            override fun saveSharedMemory(content: String, key: String?) {}
            override fun recordUserInput(userText: String) {
                recordedUsers.add(userText)
            }
            override fun recordAssistantReply(assistantReply: String) {
                recordedReplies.add(assistantReply)
            }
            override suspend fun refreshContextBeforeOutput(): Boolean = false
            override suspend fun runHubTurn(prompt: String, checkBackendFirst: Boolean, userAlreadyRecorded: Boolean): String = ""
            override fun recordStandardTurn(userText: String, assistantReply: String) {}
        }

        // Local command "Battery level" must NOT call recordUserInput / recordAssistantReply
        voiceVm.submitTextQuery("Check my battery level")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Non-PC/non-memory command must not sync user text", recordedUsers.isEmpty())
        assertTrue("Non-PC/non-memory reply must not sync assistant text", recordedReplies.isEmpty())

        // PC-targeted command MUST sync to backend bridge
        voiceVm.submitTextQuery("Open Chrome on my PC")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("Open Chrome on my PC"), recordedUsers)
        assertTrue(recordedReplies.isNotEmpty())
    }

    @Test
    fun cleanAppQuery_stripsEnglishPcHinglishFillersQuotesAndPreservesRealNames() {
        val cases = listOf(
            "open app_name in mobile" to "app_name",
            "app_name in mobile" to "app_name",
            "open whatsapp in mobile." to "whatsapp",
            "open \"Spotify\" in my mobile app please!" to "Spotify",
            "open 'Telegram' on this android phone?" to "Telegram",
            "on mobile open instagram" to "instagram",
            "on my mobile phone, open gmail" to "gmail",
            "via mobile open discord" to "discord",
            "open youtube on smartphone now" to "youtube",
            "open reddit in mobile device" to "reddit",
            "open chrome locally" to "chrome",
            "open maps here" to "maps",
            "open vscode on my laptop." to "vscode",
            "open notepad in pc please" to "notepad",
            "on windows open calculator" to "calculator",
            "hey vyom, could you please open Netflix in mobile?" to "Netflix",
            "whatsapp mobile me kholo" to "whatsapp",
            "mere phone par youtube open karo" to "youtube",
            "mobile pe chrome chalu karo" to "chrome",
            "open instagram phone mein" to "instagram",
            "spotify android me" to "spotify",
            "chrome laptop pe kholo" to "chrome",
            "open telegram mobile me" to "telegram",
            "open snapchat in mobile khol do" to "snapchat",
            // Preserve legitimate app names containing device keywords
            "T-Mobile" to "T-Mobile",
            "open T-Mobile in mobile" to "T-Mobile",
            "Mobile Legends" to "Mobile Legends",
            "open Mobile Legends on phone" to "Mobile Legends",
            "PhonePe" to "PhonePe",
            "open PhonePe mobile me" to "PhonePe",
            "Google Phone" to "Google Phone",
            "open Google Phone on my android" to "Google Phone",
        )
        for ((input, expected) in cases) {
            assertEquals("Failed cleanAppQuery for: $input", expected, VyomCommandRegistry.cleanAppQuery(input))
        }

        // Preserve "Cash App" as first lookup candidate while also exposing stripped "Cash"
        val cashCandidates = VyomCommandRegistry.cleanAppQueryCandidates("open Cash App in mobile")
        assertTrue(cashCandidates.first().equals("Cash App", ignoreCase = true))

        // Sentence stripping preserves unrelated words like "here" and "in Mumbai"
        assertEquals(
            "what is here",
            VyomCommandRegistry.stripMobileTargetPhrasesFromSentence("what is here"),
        )
        assertEquals(
            "weather in Mumbai",
            VyomCommandRegistry.stripMobileTargetPhrasesFromSentence("weather in Mumbai"),
        )
        assertEquals(
            "open YouTube and search lofi",
            VyomCommandRegistry.stripMobileTargetPhrasesFromSentence("open YouTube in mobile and search lofi"),
        )

        // Agent fast-launch extraction strips mobile phrases cleanly
        assertEquals(
            "YouTube",
            com.example.agent.AgentSafetyGuard.extractFastLaunchAppFromGoal("Open YouTube in mobile, search lofi"),
        )
        assertEquals(
            "WhatsApp",
            com.example.agent.AgentSafetyGuard.extractFastLaunchAppFromGoal("Open WhatsApp in my mobile phone"),
        )
        assertEquals(
            "Spotify",
            com.example.agent.AgentSafetyGuard.extractFastLaunchAppFromGoal("Open Spotify mobile me and play jazz"),
        )

        // Compound planner and cloud planner JSON sanitize targetApp
        val fastPlan = com.example.agent.AgenticTaskPlanner.parseFastCompoundPlan(
            "open YouTube in my mobile app and search lo-fi beats",
        )
        assertNotNull(fastPlan)
        assertEquals("YouTube", fastPlan!!.subtasks.first().targetApp)

        val cloudPlan = com.example.agent.AgenticTaskPlanner.parsePlannerJson(
            """{"acknowledgment":"Opening","reasoning":"ok","subtasks":[{"title":"Open","instruction":"Open","lane":"SCREEN_AGENT","targetApp":"WhatsApp in mobile","searchQuery":""}]}""",
        )
        assertNotNull(cloudPlan)
        assertEquals("WhatsApp", cloudPlan!!.subtasks.first().targetApp)

        // VisualAppLauncher never leaks dirty raw phrase into candidate list
        val visualCandidates = com.example.accessibility.VisualAppLauncher.buildCandidateQueries(
            rawQuery = "app_name in mobile.",
            resolvedLabel = null,
        )
        assertEquals(listOf("app_name"), visualCandidates)

        // VoiceDeviceCommandHandler parses English & Hinglish open commands cleanly
        val enCmd = com.example.admin.VoiceDeviceCommandHandler.parse("open app_name in mobile.")
        assertTrue(enCmd is com.example.admin.LocalDeviceCommand.OpenApp)
        assertEquals("app_name", (enCmd as com.example.admin.LocalDeviceCommand.OpenApp).appQuery)

        val hiCmd = com.example.admin.VoiceDeviceCommandHandler.parse("whatsapp mobile me kholo")
        assertTrue(hiCmd is com.example.admin.LocalDeviceCommand.OpenApp)
        assertEquals("whatsapp", (hiCmd as com.example.admin.LocalDeviceCommand.OpenApp).appQuery)
    }

    @Test
    fun localCommandExecutor_openApp_sanitizesMissingNameAndOffersPlayStore() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        var offeredApp: String? = null
        val executor = VyomLocalCommandExecutor(
            context = app,
            shouldVibrate = { false },
            onToastBanner = { _, _, _ -> },
            onAskVyomPrompt = { "" },
            onOfferPlayStoreDownload = { cleanName -> offeredApp = cleanName },
        )

        val outcome = executor.execute(
            "open_app",
            JSONObject().put("name", "open nonexistent_app_xyz in my mobile app please."),
        )
        assertFalse(outcome.ok)
        assertEquals("nonexistent_app_xyz", offeredApp)
        assertEquals("nonexistent_app_xyz", outcome.result?.optString("appName"))
        assertEquals("nonexistent_app_xyz", outcome.result?.optString("suggestedPlayStoreQuery"))
        assertEquals(true, outcome.result?.optBoolean("notFound"))
        assertTrue(outcome.result?.optString("playStoreMarketUrl").orEmpty().startsWith("market://search?q=nonexistent_app_xyz"))
        assertTrue(outcome.result?.optString("playStoreUrl").orEmpty().startsWith("https://play.google.com/store/search?q=nonexistent_app_xyz"))
        assertFalse(outcome.summary.contains("in mobile", ignoreCase = true))
        assertFalse(outcome.error.orEmpty().contains("in mobile", ignoreCase = true))
        executor.shutdown()
    }

    @Test
    fun testConnection_hitsHealthOnlyWithBearerSecret_andNeverHitsContext() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences("vyom_hub_secure_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val healthHits = AtomicInteger(0)
        val contextHits = AtomicInteger(0)
        var capturedAuth: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { ex ->
            healthHits.incrementAndGet()
            capturedAuth = ex.requestHeaders.getFirst("Authorization")
            val body = """{"ok":true,"service":"vyom-hub","pcOnline":true,"mobileOnline":false}"""
                .toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/context") { ex ->
            contextHits.incrementAndGet()
            val body = """{"ok":true,"messages":[],"memories":[],"status":{"pcOnline":true,"mobileOnline":false}}"""
                .toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()

        val hubVm = VyomHubViewModel(app)
        hubVm.ownerAccessChecker = { true }
        hubVm.installTestSecretKeyForRobolectric(freshTestAesKey())
        try {
            hubVm.saveSettings("my-probe-secret", "http://127.0.0.1:${server.address.port}")
            // Wait briefly for saveSettings background syncContext to settle, then reset counters.
            val settleDeadline = System.currentTimeMillis() + 2_000L
            while (System.currentTimeMillis() < settleDeadline && healthHits.get() == 0) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
            delay(150)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            healthHits.set(0)
            contextHits.set(0)
            capturedAuth = null

            hubVm.testConnection()
            val probeDeadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < probeDeadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (!hubVm.uiState.value.testConnectionInProgress &&
                    hubVm.uiState.value.testConnectionResult.isNotBlank()
                ) {
                    break
                }
                delay(20)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals("Test Connection must hit GET /health exactly once", 1, healthHits.get())
            assertEquals("Test Connection must NEVER hit /context", 0, contextHits.get())
            assertEquals("Bearer my-probe-secret", capturedAuth)
            val result = hubVm.uiState.value.testConnectionResult
            assertTrue("Expected OK /health result, got: $result", result.contains("OK", ignoreCase = true) && result.contains("/health"))
            assertFalse(hubVm.uiState.value.isUnauthorized)
        } finally {
            hubVm.clearSecret()
            prefs.edit().clear().commit()
            server.stop(0)
        }
    }

    @Test
    fun testConnection_showsDistinctMessagesFor401TimeoutUnreachableHostAndMissingUrl() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences("vyom_hub_secure_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        suspend fun runProbeAndAwait(vm: VyomHubViewModel, timeoutMs: Long? = null): String {
            vm.testConnection(probeTimeoutMs = timeoutMs)
            val deadline = System.currentTimeMillis() + 4_000L
            while (System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val st = vm.uiState.value
                if (!st.testConnectionInProgress && st.testConnectionResult.isNotBlank()) {
                    return st.testConnectionResult
                }
                delay(20)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            return vm.uiState.value.testConnectionResult
        }

        // 1. Missing URL
        val missingUrlVm = VyomHubViewModel(app)
        missingUrlVm.ownerAccessChecker = { true }
        val missingMsg = runProbeAndAwait(missingUrlVm)
        assertEquals(VyomHealthErrorKind.MISSING_URL, missingUrlVm.uiState.value.health.errorKind)
        assertTrue("Expected Missing URL message, got: $missingMsg", missingMsg.contains("Missing URL", ignoreCase = true))

        // 2. 401 Wrong Secret on /health
        val server401 = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server401.createContext("/health") { ex ->
            val err = """{"error":"unauthorized"}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(401, err.size.toLong())
            ex.responseBody.use { it.write(err) }
        }
        server401.start()
        val msg401: String
        try {
            missingUrlVm.saveSettings("wrong-secret", "http://127.0.0.1:${server401.address.port}")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            msg401 = runProbeAndAwait(missingUrlVm)
            assertEquals(VyomHealthErrorKind.UNAUTHORIZED, missingUrlVm.uiState.value.health.errorKind)
            assertTrue(missingUrlVm.uiState.value.isUnauthorized)
            assertTrue("Expected 401 message, got: $msg401", msg401.contains("401") || msg401.contains("Wrong secret", ignoreCase = true))
        } finally {
            server401.stop(0)
        }

        // 3. Timeout on silent /health socket
        val silentSocket = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val acceptThread = Thread {
            try {
                silentSocket.accept().use { Thread.sleep(2_000L) }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; start() }
        val msgTimeout: String
        try {
            missingUrlVm.saveSettings("secret-1", "http://127.0.0.1:${silentSocket.localPort}")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            msgTimeout = runProbeAndAwait(missingUrlVm, timeoutMs = 200L)
            assertEquals(VyomHealthErrorKind.TIMEOUT, missingUrlVm.uiState.value.health.errorKind)
            assertTrue("Expected timeout message, got: $msgTimeout", msgTimeout.contains("Timed out", ignoreCase = true))
        } finally {
            silentSocket.close()
            acceptThread.interrupt()
        }

        // 4. Unreachable host (closed ephemeral port)
        val probeSocket = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val closedPort = probeSocket.localPort
        probeSocket.close()
        missingUrlVm.saveSettings("secret-1", "http://127.0.0.1:$closedPort")
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val msgUnreachable = runProbeAndAwait(missingUrlVm)
        assertEquals(VyomHealthErrorKind.UNREACHABLE_HOST, missingUrlVm.uiState.value.health.errorKind)
        assertTrue("Expected unreachable message, got: $msgUnreachable", msgUnreachable.contains("Host unreachable", ignoreCase = true))

        // Verify all 4 messages are distinct
        assertEquals(4, setOf(missingMsg, msg401, msgTimeout, msgUnreachable).size)

        missingUrlVm.clearSecret()
        prefs.edit().clear().commit()
    }

    @Test
    fun vyomSettingsTab_masksSecretPermanently_editsUrl_andRedactsLogs() {
        var savedSecret = ""
        var savedUrl = ""
        val state = VyomHubUiState(
            baseUrl = "",
            hasSecret = false,
            maskedSecretPreview = "",
            deviceStatus = VyomDeviceStatus(pcOnline = false, mobileOnline = false),
        )

        composeRule.setContent {
            VoiceOrbTheme {
                VyomSettingsTab(
                    state = state,
                    onSaveSettings = { s, u ->
                        savedSecret = s
                        savedUrl = u
                    },
                    onClearSecret = {},
                    onTestConnection = {},
                    onSpeakRepliesChanged = {},
                    onVibrateChanged = {},
                    onOpenClassicOrb = {},
                )
            }
        }
        composeRule.waitForIdle()

        // No visibility eye toggle exists
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Toggle secret visibility").fetchSemanticsNodes().size)

        // Secret stays masked (Password semantics enforced and rendered text never shows raw secret)
        composeRule.onNodeWithTag("vyom_secret_input")
            .performScrollTo()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        composeRule.onNodeWithTag("vyom_secret_input").performTextInput("super-secret-xyz")
        val renderedTexts = composeRule.onNodeWithTag("vyom_secret_input")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.Text)
            .orEmpty()
            .joinToString("") { it.text }
        assertFalse("Rendered Text must not expose raw secret", renderedTexts.contains("super-secret-xyz"))

        // URL is editable inside Settings and saved together with masked secret
        composeRule.onNodeWithTag("vyom_base_url_input").performScrollTo().performTextReplacement("https://custom-hub.workers.dev")
        composeRule.onNodeWithTag("vyom_secret_save_btn").performScrollTo().performClick()

        assertEquals("super-secret-xyz", savedSecret)
        assertEquals("https://custom-hub.workers.dev", savedUrl)

        // Verify log/error redaction strips WS query tokens and Bearer headers
        assertEquals(
            "wss://hub.example/ws?device=mobile&token=[REDACTED]",
            VyomHubClient.redactSecrets("wss://hub.example/ws?device=mobile&token=mySecretToken99"),
        )
        assertEquals(
            "Authorization: Bearer [REDACTED]",
            VyomHubClient.redactSecrets("Authorization: Bearer topSecretBearer"),
        )
    }

    @Test
    fun vyomHubViewModel_saveSettings_validatesUrlAndRequiresNonBlankUrl() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences("vyom_hub_secure_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val hubVm = VyomHubViewModel(app)
        hubVm.ownerAccessChecker = { true }
        hubVm.installTestSecretKeyForRobolectric(freshTestAesKey())

        // Blank default URL -> not configured
        assertEquals("", VyomSecretStore(app).loadBaseUrl())
        assertFalse(hubVm.isConfigured())

        // Malformed URL rejected without saving
        hubVm.saveSettings("sec-123", "not-a-valid-url")
        assertFalse(hubVm.isConfigured())
        assertTrue(hubVm.uiState.value.testConnectionResult.contains("Invalid Worker Base URL"))
        assertEquals("", hubVm.uiState.value.baseUrl)

        // Example placeholder URL rejected
        hubVm.saveSettings("sec-123", VyomHubDefaults.PLACEHOLDER_URL)
        assertFalse(hubVm.isConfigured())
        assertTrue(hubVm.uiState.value.testConnectionResult.contains("Invalid Worker Base URL"))
        assertEquals("", hubVm.uiState.value.baseUrl)

        // Valid custom URL normalized & saved -> configured (and secret stored encrypted, never plaintext)
        hubVm.saveSettings("sec-123", "https://real-hub.workers.dev/health")
        assertEquals("https://real-hub.workers.dev", hubVm.uiState.value.baseUrl)
        assertTrue(hubVm.isConfigured())
        assertNotEquals(VyomHubDefaults.PLACEHOLDER_URL, hubVm.uiState.value.baseUrl)
        assertFalse(prefs.all.values.any { it.toString().contains("sec-123") })

        hubVm.clearSecret()
        prefs.edit().clear().commit()
    }
}
