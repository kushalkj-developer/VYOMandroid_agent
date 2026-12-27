package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.agent.ApiRouteDecisionType
import com.example.agent.VyomApiIntentRouter
import com.example.connectors.AppConnectorApiClient
import com.example.connectors.AppConnectorId
import com.example.connectors.AppConnectorRegistry
import com.example.connectors.AppConnectorsPreferenceStore
import com.example.connectors.ConnectorOperation
import com.example.connectors.ConnectorsPreferenceStore
import com.example.connectors.GoogleConnectorId
import com.example.connectors.GoogleConnectorRegistry
import com.example.ui.screens.HubSection
import com.example.ui.screens.JarvisHomeScreen
import com.example.ui.screens.JarvisSettingsScreen
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleConnectorsSpecTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun registry_containsAllNineGoogleWorkspaceConnectorsAndScopes() {
        val defs = GoogleConnectorRegistry.definitions
        assertEquals(9, defs.size)
        assertEquals(GoogleConnectorId.entries.toSet(), defs.map { it.id }.toSet())

        val allScopes = GoogleConnectorRegistry.allUniqueScopes()
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/gmail.readonly"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/gmail.send"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/calendar"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/drive.readonly"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/drive.file"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/documents"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/spreadsheets"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/presentations"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/forms.body.readonly"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/forms.responses.readonly"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/chat.spaces.readonly"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/chat.messages"))
        assertTrue(allScopes.contains("https://www.googleapis.com/auth/contacts.readonly"))
    }

    @Test
    fun appConnectorRegistry_requiresManualConnectionByDefaultAndSupportsPkce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val defs = AppConnectorRegistry.definitions
        assertEquals(6, defs.size)
        assertEquals(AppConnectorId.entries.toSet(), defs.map { it.id }.toSet())

        val store = AppConnectorsPreferenceStore(app)
        AppConnectorId.entries.forEach { store.disconnectApp(it) }

        val initial = store.loadItems()
        assertTrue(initial.all { !it.connected && !it.enabled && !it.isActiveForAi })

        // Cannot toggle ON before manual connection
        store.setEnabled(AppConnectorId.SPOTIFY, true)
        assertFalse(store.loadItems().first { it.definition.id == AppConnectorId.SPOTIFY }.enabled)

        // Manual connection activates Spotify and persists account label/token
        store.connectApp(
            id = AppConnectorId.SPOTIFY,
            accountLabel = "Alex Listener",
            token = "test-access-token",
            clientId = "test-client-id",
        )
        val connectedSpotify = store.loadItems().first { it.definition.id == AppConnectorId.SPOTIFY }
        assertTrue(connectedSpotify.connected)
        assertTrue(connectedSpotify.enabled)
        assertTrue(connectedSpotify.isActiveForAi)
        assertEquals("Alex Listener", connectedSpotify.accountLabel)

        val (verifier, challenge) = AppConnectorRegistry.generatePkcePair()
        assertTrue(verifier.length >= 43)
        assertTrue(challenge.length >= 43)
        val authUrl = AppConnectorApiClient.buildSpotifyAuthUrl("test-client-id", challenge).toString()
        assertTrue(authUrl.contains("accounts.spotify.com/authorize"))
        assertTrue(authUrl.contains("code_challenge_method=S256"))
        assertTrue(authUrl.contains("vyom%3A%2F%2Fspotify-callback"))

        store.disconnectApp(AppConnectorId.SPOTIFY)
        assertFalse(store.loadItems().first { it.definition.id == AppConnectorId.SPOTIFY }.connected)
    }

    @Test
    fun preferenceStore_persistsTogglesAndAuthorizations() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = ConnectorsPreferenceStore(app)
        store.clearAllAuthorizations()

        store.setEnabled(GoogleConnectorId.GMAIL, false)
        store.markAuthorizedAll(listOf(GoogleConnectorId.CALENDAR, GoogleConnectorId.DRIVE), true)

        val loaded = store.loadItems()
        val gmail = loaded.first { it.definition.id == GoogleConnectorId.GMAIL }
        val calendar = loaded.first { it.definition.id == GoogleConnectorId.CALENDAR }
        assertFalse(gmail.enabled)
        assertFalse(gmail.isActiveForAi)
        assertTrue(calendar.oauthAuthorized)
        assertTrue(calendar.isActiveForAi)

        store.setEnabled(GoogleConnectorId.GMAIL, true)
        store.clearAllAuthorizations()
    }

    @Test
    fun inferPlanAndRouter_detectWorkspaceAndAppConnectorsAndEnforceSendConfirm() {
        assertNull(GoogleConnectorRegistry.inferPlanFromQuery("open gmail"))
        assertNull(AppConnectorRegistry.inferPlanFromQuery("open spotify"))
        assertNull(AppConnectorRegistry.inferPlanFromQuery("open whatsapp"))

        val openSpotifyRouting = VyomApiIntentRouter.fallbackClassify("open spotify")
        assertEquals(ApiRouteDecisionType.ANDROID_CONTROL, openSpotifyRouting.primaryRoute)
        assertEquals("", openSpotifyRouting.decisions.first().connectorId)

        val spotifyNowPlaying = VyomApiIntentRouter.fallbackClassify("What song is playing on Spotify?")
        assertEquals("SPOTIFY", spotifyNowPlaying.decisions.first().connectorId)
        assertEquals("SEARCH", spotifyNowPlaying.decisions.first().connectorOperation)

        val todoistAdd = VyomApiIntentRouter.fallbackClassify("Add buy milk to my Todoist")
        assertEquals("TODOIST", todoistAdd.decisions.first().connectorId)
        assertEquals("WRITE", todoistAdd.decisions.first().connectorOperation)

        val githubRepos = VyomApiIntentRouter.fallbackClassify("Show my recent GitHub repositories")
        assertEquals("GITHUB", githubRepos.decisions.first().connectorId)

        val notionSearch = VyomApiIntentRouter.fallbackClassify("Search my Notion workspace for roadmap")
        assertEquals("NOTION", notionSearch.decisions.first().connectorId)

        val slackSend = VyomApiIntentRouter.fallbackClassify("Send a message on Slack #general saying standup starts")
        assertEquals("SLACK", slackSend.decisions.first().connectorId)
        assertEquals("SEND", slackSend.decisions.first().connectorOperation)
        assertTrue(slackSend.requiresSendConfirmation)

        val mailRead = GoogleConnectorRegistry.inferPlanFromQuery("Check my unread emails in Gmail")
        assertNotNull(mailRead)
        assertEquals(GoogleConnectorId.GMAIL, mailRead?.connectorId)
        assertEquals(ConnectorOperation.SEARCH, mailRead?.operation)

        val calRead = GoogleConnectorRegistry.inferPlanFromQuery("What is on my Google Calendar today?")
        assertNotNull(calRead)
        assertEquals(GoogleConnectorId.CALENDAR, calRead?.connectorId)
        assertEquals(ConnectorOperation.READ, calRead?.operation)

        val emailSendRouting = VyomApiIntentRouter.fallbackClassify("Send an email to alex@example.com saying hello")
        assertEquals("GMAIL", emailSendRouting.decisions.first().connectorId)
        assertEquals("SEND", emailSendRouting.decisions.first().connectorOperation)
        assertTrue(emailSendRouting.requiresSendConfirmation)
        assertTrue(emailSendRouting.normalizedConfirmationPrompt("test").contains("Can I send?"))

        val json = """
            {
              "primaryRoute": "BROWSING",
              "understanding": "User wants to inspect their Spotify playlists.",
              "thinkingDepth": "QUICK",
              "needsSearchGrounding": false,
              "requiresSendConfirmation": false,
              "verifyGoal": "Spotify playlists returned.",
              "reasoning": "Needs Spotify connector.",
              "decisions": [
                {
                  "route": "BROWSING",
                  "intent": "Fetch Spotify playlists",
                  "connectorId": "SPOTIFY",
                  "connectorOperation": "READ",
                  "connectorQuery": "playlists"
                }
              ]
            }
        """.trimIndent()
        val parsed = VyomApiIntentRouter.parseRoutingJson(json)
        assertNotNull(parsed)
        assertEquals("SPOTIFY", parsed?.decisions?.first()?.connectorId)
        assertEquals("READ", parsed?.decisions?.first()?.connectorOperation)
        assertEquals("playlists", parsed?.decisions?.first()?.connectorQuery)
    }

    @Test
    fun connectorsHubTab_displaysGoogleAndManualSpotifyAppConnectors() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val appStore = AppConnectorsPreferenceStore(app)
        AppConnectorId.entries.forEach { appStore.disconnectApp(it) }
        val vm = VoiceEngineViewModel(app)

        composeRule.setContent {
            VoiceOrbTheme {
                JarvisSettingsScreen(
                    viewModel = vm,
                    initialSection = HubSection.CONNECTORS,
                    onOpenDeskDock = {},
                    onBack = {},
                    isOwnerAccessEnabled = true,
                )
            }
        }

        composeRule.onNodeWithTag("hub_tab_connectors").assertExists()
        composeRule.onNodeWithTag("connectors_connect_all_btn").performScrollTo().assertIsDisplayed()

        // Spotify & manual daily apps start disconnected and require explicit user setup
        composeRule.onNodeWithTag("app_connector_card_SPOTIFY").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_connector_toggle_SPOTIFY").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("app_connector_card_WHATSAPP").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_connector_card_TODOIST").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_connector_card_GITHUB").performScrollTo().assertIsDisplayed()

        // Clicking Connect Spotify opens the manual OAuth / Token setup dialog
        composeRule.onNodeWithTag("app_connector_connect_SPOTIFY").performScrollTo().performClick()
        composeRule.onNodeWithTag("spotify_oauth_login_btn").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()

        // Google Workspace connectors & toggle
        composeRule.onNodeWithTag("connector_card_GMAIL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("connector_card_CALENDAR").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("connector_card_DRIVE").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("connector_card_CONTACTS").performScrollTo().assertIsDisplayed()

        val initialEnabled = vm.uiState.value.connectorsSnapshot.itemFor(GoogleConnectorId.GMAIL)!!.enabled
        composeRule.onNodeWithTag("connector_toggle_GMAIL").performScrollTo().performClick()
        assertEquals(!initialEnabled, vm.uiState.value.connectorsSnapshot.itemFor(GoogleConnectorId.GMAIL)!!.enabled)
        vm.setConnectorEnabled(GoogleConnectorId.GMAIL, initialEnabled)
    }

    @Test
    fun homeScreen_exposesDedicatedConnectorsEntryPoints() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = VoiceEngineViewModel(app)
        var opened = false

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            VoiceOrbTheme {
                JarvisHomeScreen(
                    viewModel = vm,
                    onOpenAccessibility = {},
                    onOpenSettings = {},
                    onOpenDeskDock = {},
                    onOpenLiveMode = {},
                    onOpenConsole = {},
                    onOpenConnectors = { opened = true },
                    isOwnerAccessEnabled = true,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("home_connectors_icon_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_connectors_pill").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(opened)
    }
}
