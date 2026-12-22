package com.example

import android.Manifest
import android.app.Application
import android.app.SearchManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.ScreenAutomationCommand
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.system.CallOutcome
import com.example.system.CommunicationsManager
import com.example.system.EverydayDeviceActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DirectCallAndSearchTest {

    @Test
    fun `callNumber places direct ACTION_CALL when permission granted`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)

        val comms = CommunicationsManager(app)
        val outcome = comms.callNumber("+1 555-234-5678")

        assertEquals(CallOutcome.PLACED_DIRECT, outcome)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_CALL, started.action)
        assertEquals("tel:+15552345678", started.dataString)
    }

    @Test
    fun `callNumber falls back to ACTION_DIAL when CALL_PHONE denied`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)

        val comms = CommunicationsManager(app)
        val outcome = comms.callNumber("555-987-6543")

        assertEquals(CallOutcome.OPENED_DIALER, outcome)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_DIAL, started.action)
        assertEquals("tel:5559876543", started.dataString)
    }

    @Test
    fun `callNumber blocks emergency numbers even with permission granted`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)

        val comms = CommunicationsManager(app)
        assertEquals(CallOutcome.BLOCKED_EMERGENCY, comms.callNumber("911"))
        assertEquals(CallOutcome.BLOCKED_EMERGENCY, comms.callNumber("112"))
    }

    @Test
    fun `openWebSearch fires ACTION_WEB_SEARCH with query`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val ok = EverydayDeviceActions.openWebSearch(app, "best android phones")

        assertTrue(ok)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_WEB_SEARCH, started.action)
        assertEquals("best android phones", started.getStringExtra(SearchManager.QUERY))
    }

    @Test
    fun `command handler parses web search, call, text, open app, and type`() {
        val googleCmd = VoiceDeviceCommandHandler.parse("google quantum computing")
        assertTrue(googleCmd is LocalDeviceCommand.SearchWeb)
        assertEquals("quantum computing", (googleCmd as LocalDeviceCommand.SearchWeb).query)

        val webCmd = VoiceDeviceCommandHandler.parse("search the web for kotlin coroutines")
        assertTrue(webCmd is LocalDeviceCommand.SearchWeb)
        assertEquals("kotlin coroutines", (webCmd as LocalDeviceCommand.SearchWeb).query)

        val lookupCmd = VoiceDeviceCommandHandler.parse("look up weather in Delhi")
        assertTrue(lookupCmd is LocalDeviceCommand.SearchWeb)
        assertEquals("weather in Delhi", (lookupCmd as LocalDeviceCommand.SearchWeb).query)

        val callCmd = VoiceDeviceCommandHandler.parse("call Mom")
        assertTrue(callCmd is LocalDeviceCommand.CallContact)

        val msgCmd = VoiceDeviceCommandHandler.parse("text Rahul saying I am arriving")
        assertTrue(msgCmd is LocalDeviceCommand.SendMessage)

        val openCmd = VoiceDeviceCommandHandler.parse("open Spotify")
        assertTrue(openCmd is LocalDeviceCommand.OpenApp)

        val typeCmd = VoiceDeviceCommandHandler.parse("type hello world")
        assertTrue(typeCmd is LocalDeviceCommand.ScreenAutomation)
        assertTrue((typeCmd as LocalDeviceCommand.ScreenAutomation).action is ScreenAutomationCommand.TypeText)
    }
}
