package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.system.AutoReplyApp
import com.example.system.AutoReplyConfig
import com.example.system.AutoReplyEligibility
import com.example.system.AutoReplyEngine
import com.example.system.AutoReplyMode
import com.example.system.EarbudReadoutConfig
import com.example.system.EarbudReadoutCoordinator
import com.example.system.EarbudReadoutMode
import com.example.system.EarbudVoiceReplyIntent
import com.example.system.IncomingReplyableMessage
import com.example.system.IncomingRouteDecision
import com.example.system.OfflineFallbackResponder
import com.example.system.RelationshipTier
import com.example.system.ReplyHistoryEntry
import com.example.system.ReplyHistoryStore
import com.example.system.ReplySource
import com.example.system.RespectEtiquetteConfig
import com.example.system.RespectEtiquetteEngine
import com.example.system.RespectLevel
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceStyleDeliveryEngine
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
class RespectAutoReplyEarbudTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("jarvis_voice_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        ReplyHistoryStore.resetForTest()
    }

    @After
    fun tearDown() {
        ReplyHistoryStore.resetForTest()
        app.getSharedPreferences("jarvis_voice_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `respect etiquette directive supports honorifics levels greetings and layers with voice presets`() {
        val ultra = RespectEtiquetteConfig(
            honorific = "Boss",
            respectLevel = RespectLevel.ULTRA_RESPECTFUL,
            timeAwareGreetings = true,
            neverRudeOrSlang = true,
            respectfulSignOffs = true,
        )
        val directive = RespectEtiquetteEngine.buildPromptDirective(ultra, hourOfDay = 9)
        assertTrue(directive.contains("Boss"))
        assertTrue(directive.contains("loyal butler"))
        assertTrue(directive.contains("Good morning, Boss"))
        assertTrue(directive.contains("Never use rude phrasing"))
        assertTrue(directive.contains("Done, Boss. Anything else I can help with?"))

        // Ensure layering with existing preset (Indian English) preserves both
        val preset = VoiceStyleDeliveryEngine.findPreset("indian_english")!!
        val combined = "$directive | ${preset.geminiStyleDirective}"
        assertTrue(combined.contains("Boss"))
        assertTrue(combined.contains("Indian", ignoreCase = true))

        val warm = ultra.copy(honorific = "Ma'am", respectLevel = RespectLevel.WARM_POLITE)
        assertEquals("Of course, Ma'am.", RespectEtiquetteEngine.acknowledgment(warm))

        val offline = OfflineFallbackResponder.buildReply(
            query = "status",
            batteryPercent = 82,
            charging = false,
            noteCount = 3,
            failedUnlockCount = 0,
            cachedWeatherSummary = null,
            manualOfflineForced = true,
            etiquetteConfig = ultra,
        )
        assertTrue(offline.startsWith("Certainly, Boss."))
    }

    @Test
    fun `auto reply eligibility checks busy mode, groups, apps, excluded contacts, loops, and cooldown`() {
        val now = 10_000_000L
        val baseMsg = IncomingReplyableMessage(
            key = "wa-1",
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            sender = "Mom",
            text = "Call me when free",
            isGroupChat = false,
            timestampMillis = now,
            hasRemoteInput = true,
        )
        val baseCfg = AutoReplyConfig(
            mode = AutoReplyMode.SMART_TEMPLATE,
            cooldownMinutes = 15,
            ignoreGroupChats = true,
            onlyWhenBusyMode = true,
            allowedApps = setOf(AutoReplyApp.WHATSAPP, AutoReplyApp.SMS),
            excludedContacts = setOf("Spam Bot"),
        )

        // Busy mode OFF blocks auto-reply
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg, baseCfg, busyModeEnabled = false, emptyMap(), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        // Busy mode ON allows
        assertEquals(
            AutoReplyEligibility.Allowed,
            AutoReplyEngine.checkEligibility(baseMsg, baseCfg, busyModeEnabled = true, emptyMap(), nowMillis = now),
        )
        // Group chat skipped
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg.copy(isGroupChat = true), baseCfg, true, emptyMap(), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        // Disallowed app skipped
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg.copy(packageName = "com.instagram.android"), baseCfg, true, emptyMap(), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        // Excluded contact skipped
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg.copy(sender = "Spam Bot"), baseCfg, true, emptyMap(), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        // Suppressed by Earbud Interactive mode
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg, baseCfg, true, emptyMap(), suppressedKeys = setOf("wa-1"), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        // Anti-loop auto-responder detection
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg.copy(text = "This is an auto-reply message"), baseCfg, true, emptyMap(), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        // Cooldown enforced inside 15 minutes and expired after
        val cooldownKey = AutoReplyEngine.senderCooldownKey("com.whatsapp", "Mom")
        assertTrue(
            AutoReplyEngine.checkEligibility(baseMsg, baseCfg, true, mapOf(cooldownKey to (now - 5 * 60_000L)), nowMillis = now)
                is AutoReplyEligibility.Skipped,
        )
        assertEquals(
            AutoReplyEligibility.Allowed,
            AutoReplyEngine.checkEligibility(baseMsg, baseCfg, true, mapOf(cooldownKey to (now - 20 * 60_000L)), nowMillis = now),
        )
    }

    @Test
    fun `relationship aware politeness differentiates family work and friends`() {
        val rels = mapOf("mom" to "Anita Sharma", "boss" to "Rajesh Verma")
        assertEquals(RelationshipTier.RESPECTFUL_CLOSE, AutoReplyEngine.classifyRelationship("Anita Sharma", rels))
        assertEquals(RelationshipTier.PROFESSIONAL, AutoReplyEngine.classifyRelationship("Rajesh Verma", rels))
        assertEquals(RelationshipTier.FRIENDLY_CONCISE, AutoReplyEngine.classifyRelationship("Alex", rels))

        val etiquette = RespectEtiquetteConfig(honorific = "Sir")
        val cfg = AutoReplyConfig(mode = AutoReplyMode.SMART_TEMPLATE)
        val momReply = AutoReplyEngine.buildSmartTemplateReply("Kushal", "in a meeting", cfg, RelationshipTier.RESPECTFUL_CLOSE, etiquette)
        val bossReply = AutoReplyEngine.buildSmartTemplateReply("Kushal", "in a meeting", cfg, RelationshipTier.PROFESSIONAL, etiquette)
        val friendReply = AutoReplyEngine.buildSmartTemplateReply("Kushal", "in a meeting", cfg, RelationshipTier.FRIENDLY_CONCISE, etiquette)

        assertTrue(momReply.contains("Warm regards"))
        assertTrue(bossReply.contains("thank you for reaching out"))
        assertTrue(friendReply.startsWith("Hi!"))
    }

    @Test
    fun `earbud routing prevents double reply and respects call mic and whisper suppression`() {
        val askCfg = EarbudReadoutConfig(enabled = true, mode = EarbudReadoutMode.ASK_TO_REPLY, allowInWhisperMode = false)
        // Headset connected -> Interactive earbud
        assertEquals(
            IncomingRouteDecision.INTERACTIVE_EARBUD,
            EarbudReadoutCoordinator.decideRoute(true, askCfg, AutoReplyMode.SMART_TEMPLATE, isInCall = false, isMicActive = false, isWhisperMode = false),
        )
        // Headset disconnected -> Silent Auto-Reply
        assertEquals(
            IncomingRouteDecision.SILENT_AUTO_REPLY,
            EarbudReadoutCoordinator.decideRoute(false, askCfg, AutoReplyMode.SMART_TEMPLATE, isInCall = false, isMicActive = false, isWhisperMode = false),
        )
        // Active phone call skips readout
        assertEquals(
            IncomingRouteDecision.SILENT_AUTO_REPLY,
            EarbudReadoutCoordinator.decideRoute(true, askCfg, AutoReplyMode.SMART_TEMPLATE, isInCall = true, isMicActive = false, isWhisperMode = false),
        )
        // Whisper mode blocks readout when allowInWhisperMode is false
        assertEquals(
            IncomingRouteDecision.SILENT_AUTO_REPLY,
            EarbudReadoutCoordinator.decideRoute(true, askCfg, AutoReplyMode.AI_RESPECTFUL, isInCall = false, isMicActive = false, isWhisperMode = true),
        )
        // Whisper mode allows readout when allowInWhisperMode is true
        assertEquals(
            IncomingRouteDecision.INTERACTIVE_EARBUD,
            EarbudReadoutCoordinator.decideRoute(true, askCfg.copy(allowInWhisperMode = true), AutoReplyMode.AI_RESPECTFUL, isInCall = false, isMicActive = false, isWhisperMode = true),
        )
        // Read Only mode
        assertEquals(
            IncomingRouteDecision.READ_ONLY_EARBUD,
            EarbudReadoutCoordinator.decideRoute(true, askCfg.copy(mode = EarbudReadoutMode.READ_ONLY), AutoReplyMode.OFF, isInCall = false, isMicActive = false, isWhisperMode = false),
        )
        // Silent Auto-Reply Only mode
        assertEquals(
            IncomingRouteDecision.SILENT_AUTO_REPLY,
            EarbudReadoutCoordinator.decideRoute(true, askCfg.copy(mode = EarbudReadoutMode.SILENT_AUTO_REPLY_ONLY), AutoReplyMode.SMART_TEMPLATE, isInCall = false, isMicActive = false, isWhisperMode = false),
        )

        // Spoken reply intent parser
        assertEquals(EarbudVoiceReplyIntent.SendReply("I am on my way"), EarbudReadoutCoordinator.parseSpokenReplyResponse("Yes, I am on my way"))
        assertEquals(EarbudVoiceReplyIntent.SendReply("give me 5 minutes"), EarbudReadoutCoordinator.parseSpokenReplyResponse("Reply give me 5 minutes"))
        assertEquals(EarbudVoiceReplyIntent.SendReply("coming soon"), EarbudReadoutCoordinator.parseSpokenReplyResponse("Tell them coming soon"))
        assertEquals(EarbudVoiceReplyIntent.SendAutoReply, EarbudReadoutCoordinator.parseSpokenReplyResponse("Send auto-reply"))
        assertEquals(EarbudVoiceReplyIntent.Dismiss, EarbudReadoutCoordinator.parseSpokenReplyResponse("No"))
        assertEquals(EarbudVoiceReplyIntent.Dismiss, EarbudReadoutCoordinator.parseSpokenReplyResponse("ignore"))
        assertEquals(EarbudVoiceReplyIntent.Dismiss, EarbudReadoutCoordinator.parseSpokenReplyResponse(""))

        // Anti-double-reply key suppression
        ReplyHistoryStore.markSuppressed("notif-99")
        assertTrue(ReplyHistoryStore.isSuppressed("notif-99"))
    }

    @Test
    fun `voice command parser recognizes auto reply earbud readout honorific and history commands`() {
        assertEquals(LocalDeviceCommand.SetAutoReplyEnabled(true), VoiceDeviceCommandHandler.parse("Turn on auto-reply"))
        assertEquals(LocalDeviceCommand.SetAutoReplyEnabled(false), VoiceDeviceCommandHandler.parse("Turn off auto-reply"))
        assertEquals(
            LocalDeviceCommand.SetAutoReplyTemplate("In class right now"),
            VoiceDeviceCommandHandler.parse("Set auto-reply message to In class right now"),
        )
        assertEquals(LocalDeviceCommand.SetEarbudReadoutEnabled(true), VoiceDeviceCommandHandler.parse("Turn on earbud readout"))
        assertEquals(LocalDeviceCommand.SetEarbudReadoutEnabled(false), VoiceDeviceCommandHandler.parse("Turn off earbud readout"))
        assertEquals(LocalDeviceCommand.SetUserHonorific("Chief"), VoiceDeviceCommandHandler.parse("Call me Chief"))
        assertEquals(LocalDeviceCommand.SetRespectfulMode, VoiceDeviceCommandHandler.parse("Switch to respectful mode"))
        assertEquals(LocalDeviceCommand.SetRespectfulMode, VoiceDeviceCommandHandler.parse("Be more polite"))
        assertEquals(LocalDeviceCommand.ReadAutoReplyHistory, VoiceDeviceCommandHandler.parse("Who did you auto-reply to?"))
    }

    @Test
    fun `respect auto reply earbud settings and reply history persist across ViewModel recreation`() {
        val vm = VoiceEngineViewModel(app)
        vm.setEtiquetteHonorific("Chief")
        vm.setEtiquetteRespectLevel(RespectLevel.WARM_POLITE)
        vm.setEtiquetteRespectfulSignOffs(false)
        vm.setAutoReplyMode(AutoReplyMode.AI_RESPECTFUL)
        vm.setAutoReplyCooldownMinutes(30)
        vm.setAutoReplyIgnoreGroupChats(false)
        vm.setAutoReplyOnlyWhenBusyMode(false)
        vm.addExcludedAutoReplyContact("Delivery")
        vm.setEarbudReadoutEnabled(false)
        vm.setEarbudReadoutMode(EarbudReadoutMode.READ_ONLY)
        vm.setEarbudAllowInWhisperMode(true)

        val prefs = app.getSharedPreferences("jarvis_voice_prefs", Context.MODE_PRIVATE)
        ReplyHistoryStore.record(
            prefs = prefs,
            entry = ReplyHistoryEntry(
                sender = "Mom",
                appLabel = "WhatsApp",
                incomingPreview = "Reach home?",
                replyText = "On my way!",
                source = ReplySource.EARBUD_VOICE_REPLY,
            ),
            cooldownKey = AutoReplyEngine.senderCooldownKey("com.whatsapp", "Mom"),
        )

        val restored = VoiceEngineViewModel(app)
        val s = restored.uiState.value.settings
        assertEquals("Chief", s.etiquette.honorific)
        assertEquals(RespectLevel.WARM_POLITE, s.etiquette.respectLevel)
        assertFalse(s.etiquette.respectfulSignOffs)
        assertEquals(AutoReplyMode.AI_RESPECTFUL, s.autoReply.mode)
        assertEquals(30, s.autoReply.cooldownMinutes)
        assertFalse(s.autoReply.ignoreGroupChats)
        assertFalse(s.autoReply.onlyWhenBusyMode)
        assertTrue("Delivery" in s.autoReply.excludedContacts)
        assertFalse(s.earbudReadout.enabled)
        assertEquals(EarbudReadoutMode.READ_ONLY, s.earbudReadout.mode)
        assertTrue(s.earbudReadout.allowInWhisperMode)
        assertEquals(1, restored.uiState.value.replyHistory.size)
        assertEquals("Mom", restored.uiState.value.replyHistory.first().sender)
    }
}
