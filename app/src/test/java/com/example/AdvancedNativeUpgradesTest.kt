package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.admin.BiometricCommandGuard
import com.example.admin.BiometricGuardConfig
import com.example.admin.ProtectedCommandAction
import com.example.live.ArCameraVisionEngine
import com.example.live.ZioBubbleHelper
import com.example.system.AmbientContextTriggerRule
import com.example.system.AmbientTriggerType
import com.example.system.CompanionCommandType
import com.example.system.LiveUpdateChannelMode
import com.example.system.LiveUpdateNotificationManager
import com.example.system.NfcContextTriggerEngine
import com.example.system.TactileHapticEngine
import com.example.system.TactilePattern
import com.example.system.ZioCompanionBridge
import com.example.system.ZioHudSnapshotPacket
import com.example.system.ZioNfcPayload
import com.example.ui.a2ui.A2uiBlock
import com.example.ui.a2ui.ZioA2uiSchema
import com.example.voice.DictationStyle
import com.example.voice.RambleDictationEngine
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
class AdvancedNativeUpgradesTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun liveUpdateNotificationManager_selectsPromotedOnApi36AndFallsBackCleanly() {
        assertEquals(
            LiveUpdateChannelMode.PROMOTED_PROGRESS_STYLE,
            LiveUpdateNotificationManager.resolveDeliveryModeForSdk(
                sdkInt = 36,
                hasPostNotifications = true,
                canPostPromoted = true,
            ),
        )
        assertEquals(
            LiveUpdateChannelMode.STANDARD_ONGOING_PROGRESS,
            LiveUpdateNotificationManager.resolveDeliveryModeForSdk(
                sdkInt = 35,
                hasPostNotifications = true,
                canPostPromoted = true,
            ),
        )
        assertEquals(
            LiveUpdateChannelMode.PERMISSION_UNAVAILABLE,
            LiveUpdateNotificationManager.resolveDeliveryModeForSdk(
                sdkInt = 36,
                hasPostNotifications = false,
                canPostPromoted = true,
            ),
        )
    }

    @Test
    fun zioA2uiSchema_enforcesStrictWhitelistAndRejectsUnsafeCommands() {
        val rawReply = """
            Here is your launch checklist, Sir.
            ```a2ui
            {
              "title": "Flight Prep",
              "subtitle": "Pre-departure HUD",
              "blocks": [
                {
                  "type": "CHECKLIST",
                  "heading": "Gear",
                  "items": [
                    {"id": "1", "label": "Passport", "checked": true},
                    {"id": "2", "label": "Charger", "checked": false}
                  ]
                },
                {
                  "type": "STAT_GRID",
                  "heading": "Telemetry",
                  "stats": [{"label": "Battery", "value": "88%", "highlight": true}]
                },
                {
                  "type": "UNKNOWN_CUSTOM_WIDGET",
                  "heading": "Should be ignored"
                },
                {
                  "type": "ACTION_BAR",
                  "heading": "Actions",
                  "actions": [
                    {"label": "Set 10m Timer", "command": "set timer 10 minutes"},
                    {"label": "Bad Link", "command": "https://evil.example/steal"},
                    {"label": "Bad Wipe", "command": "wipe everything now"}
                  ]
                }
              ]
            }
            ```
        """.trimIndent()

        val extracted = ZioA2uiSchema.extractFromResponse(rawReply)
        assertEquals("Here is your launch checklist, Sir.", extracted.spokenText)
        val doc = extracted.document
        assertNotNull(doc)
        assertEquals("Flight Prep", doc?.title)
        // Only CHECKLIST, STAT_GRID, and ACTION_BAR are valid whitelisted types
        assertEquals(3, doc?.blocks?.size)

        val actionBar = doc?.blocks?.filterIsInstance<A2uiBlock.ActionBar>()?.firstOrNull()
        assertNotNull(actionBar)
        // Unsafe URL and wipe commands are stripped
        assertEquals(1, actionBar?.actions?.size)
        assertEquals("Set 10m Timer", actionBar?.actions?.first()?.label)

        assertFalse(ZioA2uiSchema.isSafeActionCommand("javascript:alert(1)"))
        assertFalse(ZioA2uiSchema.isSafeActionCommand("lock phone immediately"))
        assertTrue(ZioA2uiSchema.isSafeActionCommand("open Spotify"))
    }

    @Test
    fun zioBubbleHelper_reportsSupportOnApi30PlusAndBuildsLaunchIntent() {
        assertTrue(ZioBubbleHelper.isBubbleSupported())
        val intent = ZioBubbleHelper.buildBubbleLaunchIntent(app)
        assertEquals("com.example.live.ZioBubbleActivity", intent.component?.className)
    }

    @Test
    fun rambleDictationEngine_removesFillersResolvesSelfCorrectionsAndFormatsStyles() {
        val raw = "um meet Bob wait no Alice at 5 pm, uh you know basically bring notes"
        val casual = RambleDictationEngine.cleanLocally(raw, DictationStyle.CLEAN_CASUAL)
        assertFalse(casual.contains("um ", ignoreCase = true))
        assertFalse(casual.contains("you know", ignoreCase = true))
        assertFalse(casual.contains("Bob"))
        assertTrue(casual.contains("Alice"))

        val email = RambleDictationEngine.cleanLocally("send the report by friday", DictationStyle.FORMAL_EMAIL)
        assertTrue(email.startsWith("Hello,"))
        assertTrue(email.endsWith("Best regards,"))

        val bullets = RambleDictationEngine.cleanLocally(
            "buy coffee and also call Sam then review slides",
            DictationStyle.BULLET_NOTES,
        )
        assertTrue(bullets.lines().size >= 3)
        assertTrue(bullets.lines().all { it.startsWith("- ") })
    }

    @Test
    fun arCameraVisionEngine_detectsScanPromptsAndExtractsBoundingBoxes() {
        assertTrue(ArCameraVisionEngine.isArScanPrompt("Scan this and highlight the key parts"))
        assertFalse(ArCameraVisionEngine.isArScanPrompt("What is the weather in Tokyo"))

        val reply = """
            That circuit board has a USB-C port on the left and a microcontroller in the center.
            ```ar_boxes
            [
              {"label":"USB-C Port","summary":"Power and data input","box_2d":[200,50,450,250]},
              {"label":"MCU","summary":"Main controller IC","box_2d":[300,350,700,700]}
            ]
            ```
        """.trimIndent()

        val extracted = ArCameraVisionEngine.extractFromResponse(reply)
        assertFalse(extracted.spokenText.contains("ar_boxes"))
        assertEquals(2, extracted.boxes.size)
        val first = extracted.boxes.first()
        assertEquals("USB-C Port", first.label)
        val rect = first.toCanvasRect(canvasWidth = 1000f, canvasHeight = 1000f)
        assertEquals(50f, rect.left, 0.1f)
        assertEquals(200f, rect.top, 0.1f)
        assertEquals(250f, rect.right, 0.1f)
        assertEquals(450f, rect.bottom, 0.1f)
    }

    @Test
    fun nfcContextTriggerEngine_parsesDeepLinksAndEnforcesAntiLoopCooldowns() {
        val routineUri = NfcContextTriggerEngine.buildRoutineTagUri("morning_briefing")
        val routinePayload = NfcContextTriggerEngine.parseNfcUri(routineUri)
        assertEquals(ZioNfcPayload.RunRoutine("morning_briefing"), routinePayload)

        val studyPayload = NfcContextTriggerEngine.parseNfcUri(NfcContextTriggerEngine.buildStudyModeTagUri())
        assertEquals(ZioNfcPayload.StartStudyGuard, studyPayload)
        assertNull(NfcContextTriggerEngine.parseNfcUri("https://example.com/not-zio"))

        val rule = AmbientContextTriggerRule(
            id = "r1",
            title = "Desk Charger",
            triggerType = AmbientTriggerType.CHARGER_CONNECTED,
            targetKeyword = "",
            routineOrCommand = "Run night mode",
            enabled = true,
            cooldownSeconds = 60,
            lastFiredMillis = 0L,
        )
        val (afterFirst, firedFirst) = NfcContextTriggerEngine.evaluateAmbientRules(
            rules = listOf(rule),
            eventType = AmbientTriggerType.CHARGER_CONNECTED,
            contextDescriptor = "charger",
            nowMillis = 100_000L,
        )
        assertEquals(1, firedFirst.size)

        // Within 60s cooldown -> must NOT re-fire
        val (_, firedTooSoon) = NfcContextTriggerEngine.evaluateAmbientRules(
            rules = afterFirst,
            eventType = AmbientTriggerType.CHARGER_CONNECTED,
            contextDescriptor = "charger",
            nowMillis = 120_000L,
        )
        assertTrue(firedTooSoon.isEmpty())

        // Past cooldown -> fires again
        val (_, firedLater) = NfcContextTriggerEngine.evaluateAmbientRules(
            rules = afterFirst,
            eventType = AmbientTriggerType.CHARGER_CONNECTED,
            contextDescriptor = "charger",
            nowMillis = 170_000L,
        )
        assertEquals(1, firedLater.size)
    }

    @Test
    fun biometricCommandGuard_persistsConfigAndEnforcesHeadlessFallback() {
        val cfg = BiometricGuardConfig(
            masterEnabled = true,
            protectedActions = setOf(ProtectedCommandAction.WIPE_MEMORY_VAULT),
        )
        BiometricCommandGuard.saveConfig(app, cfg)
        val loaded = BiometricCommandGuard.loadConfig(app)
        assertTrue(BiometricCommandGuard.isProtected(loaded, ProtectedCommandAction.WIPE_MEMORY_VAULT))
        assertFalse(BiometricCommandGuard.isProtected(loaded, ProtectedCommandAction.LOCK_PC_HANDOFF))

        var authorized = false
        BiometricCommandGuard.authenticate(
            context = app,
            action = ProtectedCommandAction.LOCK_PC_HANDOFF,
            config = loaded,
            reasonTitle = "Lock PC",
            subtitle = "Verify",
            onAuthorized = { authorized = true },
            onDenied = {},
        )
        assertTrue(authorized)
    }

    @Test
    fun tactileHapticEngineAndCompanionBridge_roundTripPacketsSafely() {
        // Must not throw even on test devices without hardware vibrator
        TactileHapticEngine.perform(app, TactilePattern.ORB_WAKE, enabled = true)

        var receivedType: CompanionCommandType? = null
        var receivedArg = ""
        ZioCompanionBridge.setCommandHandler { pkt ->
            receivedType = pkt.type
            receivedArg = pkt.argument
        }
        ZioCompanionBridge.setLoopbackEnabled(true)

        val packet = ZioHudSnapshotPacket(
            statusLabel = "SPEAKING",
            isListening = false,
            isWhisperMode = false,
            shortReply = "Systems nominal, Sir.",
            a2uiTitle = "Status",
            a2uiBlockCount = 1,
            activeTimerLabel = "Focus 25m",
        )
        assertTrue(ZioCompanionBridge.publishSnapshot(packet))
        val decoded = ZioHudSnapshotPacket.fromJson(ZioCompanionBridge.state.value.lastOutboundPacketJson)
        assertNotNull(decoded)
        assertEquals("Systems nominal, Sir.", decoded?.shortReply)

        val inbound = ZioCompanionBridge.dispatchInboundJson("""{"type":"RUN_ROUTINE","argument":"Morning"}""")
        assertNotNull(inbound)
        assertEquals(CompanionCommandType.RUN_ROUTINE, receivedType)
        assertEquals("Morning", receivedArg)
    }

    @Test
    fun compoundCommandParsingAndScreenControlBusAbort_behaveCorrectly() {
        val chained = com.example.admin.VoiceDeviceCommandHandler.parse("turn on torch and go home")
        assertNotNull("chained was null", chained)
        assertTrue("Expected CompoundChain but got: $chained", chained is com.example.admin.LocalDeviceCommand.CompoundChain)
        val list = (chained as com.example.admin.LocalDeviceCommand.CompoundChain).commands
        assertEquals(2, list.size)
        assertEquals(com.example.admin.LocalDeviceCommand.SetTorch(true), list[0])
        assertTrue(list[1] is com.example.admin.LocalDeviceCommand.ScreenAutomation)

        // ScreenControlBus abortAll and resetAbort
        com.example.accessibility.ScreenControlBus.resetAbort()
        assertFalse(com.example.accessibility.ScreenControlBus.abortAllRequested)
        com.example.accessibility.ScreenControlBus.abortAll()
        assertTrue(com.example.accessibility.ScreenControlBus.abortAllRequested)
        com.example.accessibility.ScreenControlBus.resetAbort()
        assertFalse(com.example.accessibility.ScreenControlBus.abortAllRequested)

        // Default sensitive packages
        assertTrue(com.example.voice.DEFAULT_BLOCKED_SENSITIVE_PACKAGES.contains("com.google.android.apps.nbu.paisa.user"))
        assertTrue(com.example.voice.DEFAULT_BLOCKED_SENSITIVE_PACKAGES.contains("net.one97.paytm"))
    }
}
