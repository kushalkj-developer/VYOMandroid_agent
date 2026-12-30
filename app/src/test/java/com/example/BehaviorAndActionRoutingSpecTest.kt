package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.admin.LocalDeviceCommand
import com.example.admin.VoiceDeviceCommandHandler
import com.example.agent.AgenticTaskPlanner
import com.example.agent.ApiRouteDecisionType
import com.example.agent.TaskLane
import com.example.agent.VyomApiIntentRouter
import com.example.ui.screens.SettingsSubBranch
import com.example.vyomcore.AssistantBehaviorConfig
import com.example.vyomcore.BehaviorLanguageMode
import com.example.vyomcore.BehaviorLengthMode
import com.example.vyomcore.BehaviorPersonaPreset
import com.example.vyomcore.HttpPostResult
import com.example.vyomcore.VyomActionRescueClassifier
import com.example.vyomcore.VyomApiClient
import com.example.vyomcore.VyomApiProjectSlot
import com.example.vyomcore.VyomBehaviorCompiler
import com.example.vyomcore.VyomCoreOrchestrator
import com.example.vyomcore.VyomRoute
import com.example.vyomcore.VyomRouteHandlers
import com.example.vyomcore.VyomRouter
import com.example.vyomcore.VyomTurnOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BehaviorAndActionRoutingSpecTest {

    private fun fakeGeminiJson(text: String): String {
        val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        return """{"candidates":[{"content":{"parts":[{"text":"$escaped"}]}}]}"""
    }

    @Test
    fun parsesBilingualAndHinglishAlarmsAccurately() {
        assertEquals(
            LocalDeviceCommand.SetAlarm(hour24 = 6, minute = 0, label = null),
            VoiceDeviceCommandHandler.parse("6 am pe alarm laga"),
        )
        assertEquals(
            LocalDeviceCommand.SetAlarm(hour24 = 6, minute = 30, label = null),
            VoiceDeviceCommandHandler.parse("subah 6:30 baje alarm lagao"),
        )
        assertEquals(
            LocalDeviceCommand.SetAlarm(hour24 = 22, minute = 0, label = null),
            VoiceDeviceCommandHandler.parse("raat 10 baje ka alarm set kar"),
        )
        assertEquals(
            LocalDeviceCommand.SetAlarm(hour24 = 7, minute = 0, label = null),
            VoiceDeviceCommandHandler.parse("7 baje utha dena"),
        )
        assertEquals(
            LocalDeviceCommand.SetAlarm(hour24 = 18, minute = 15, label = null),
            VoiceDeviceCommandHandler.parse("set an alarm for 6:15 pm"),
        )
        val labeled = VoiceDeviceCommandHandler.parse("6 am pe gym ka alarm laga")
        assertTrue("Expected SetAlarm with label, got $labeled", labeled is LocalDeviceCommand.SetAlarm)
        val alarm = labeled as LocalDeviceCommand.SetAlarm
        assertEquals(6, alarm.hour24)
        assertEquals(0, alarm.minute)
        assertEquals("gym", alarm.label)
    }

    @Test
    fun plannerAndRouterKeepAppPlusTaskAsSingleScreenAgentMission() {
        val englishPlan = AgenticTaskPlanner.parseFastCompoundPlan("open youtube and search coding")
        assertNotNull(englishPlan)
        assertEquals(1, englishPlan!!.subtasks.size)
        assertEquals(TaskLane.SCREEN_AGENT, englishPlan.subtasks.first().lane)
        assertTrue(englishPlan.subtasks.first().targetApp.equals("YouTube", ignoreCase = true))

        val hinglishPlan = AgenticTaskPlanner.parseFastCompoundPlan("youtube khol aur lo-fi search kar")
        assertNotNull(hinglishPlan)
        assertEquals(1, hinglishPlan!!.subtasks.size)
        assertEquals(TaskLane.SCREEN_AGENT, hinglishPlan.subtasks.first().lane)
        assertTrue(hinglishPlan.subtasks.first().targetApp.equals("YouTube", ignoreCase = true))

        val waPlan = AgenticTaskPlanner.parseFastCompoundPlan("whatsapp khol aur rahul ko message bhej")
        assertNotNull(waPlan)
        assertEquals(1, waPlan!!.subtasks.size)
        assertEquals(TaskLane.SCREEN_AGENT, waPlan.subtasks.first().lane)
        assertTrue(waPlan.subtasks.first().targetApp.equals("WhatsApp", ignoreCase = true))

        val routerFallback = VyomApiIntentRouter.fallbackClassify("youtube khol aur lo-fi search kar", pcOnline = false)
        assertEquals(ApiRouteDecisionType.ANDROID_CONTROL, routerFallback.primaryRoute)
        assertEquals("UI_AUTOMATION", routerFallback.decisions.first().actionType)
    }

    @Test
    fun orchestratorRescuesAppTaskAndAlarmsFromApi4ChatEvenIfRouterReturnsChat() = runBlocking {
        val keysCalled = mutableListOf<String>()
        val client = VyomApiClient(
            slotKeyProvider = { slot -> "KEY_${slot.slotId}" },
        ) { _, apiKey, _ ->
            keysCalled.add(apiKey)
            HttpPostResult(200, fakeGeminiJson("unused chat response"))
        }
        // Simulate buggy API-1 Router returning CHAT on app+task and alarm commands
        val buggyRouter = VyomRouter { _, _ ->
            """{"route":"chat","task":"general chat","needs_confirmation":false}"""
        }
        val orchestrator = VyomCoreOrchestrator(
            router = buggyRouter,
            apiClient = client,
            enableAndroidActionHandoff = true,
        )

        val appTaskOutcome = orchestrator.handleTurn("open youtube and search coding")
        assertTrue(appTaskOutcome is VyomTurnOutcome.AndroidActionRequired)
        assertEquals(VyomRoute.DEVICE, (appTaskOutcome as VyomTurnOutcome.AndroidActionRequired).decision.route)
        assertTrue(appTaskOutcome.rescuedFromNonDeviceRoute)

        val hinglishTaskOutcome = orchestrator.handleTurn("youtube khol aur lo-fi search kar")
        assertTrue(hinglishTaskOutcome is VyomTurnOutcome.AndroidActionRequired)

        val alarmOutcome = orchestrator.handleTurn("6 am pe alarm laga")
        assertTrue(alarmOutcome is VyomTurnOutcome.AndroidActionRequired)

        assertFalse(
            "API-4 Chat key must NEVER be called for rescued app+task or alarms",
            keysCalled.contains("KEY_api_4_chat"),
        )
    }

    @Test
    fun orchestratorInjectsCustomBehaviorDirectiveIntoAiPrompts() = runBlocking {
        val capturedBodies = mutableListOf<String>()
        val client = VyomApiClient(
            slotKeyProvider = { slot -> "KEY_${slot.slotId}" },
        ) { _, _, bodyJson ->
            capturedBodies.add(bodyJson)
            HttpPostResult(200, fakeGeminiJson("Boss, Python script ready hai."))
        }
        val router = VyomRouter { _, _ ->
            """{"route":"agent","task":"write python script","needs_confirmation":false}"""
        }
        val customDirective = VyomBehaviorCompiler.buildDirective(
            behavior = AssistantBehaviorConfig(
                assistantName = "JARVIS",
                personaPreset = BehaviorPersonaPreset.STRICT_OBEDIENT,
                replyLanguage = BehaviorLanguageMode.HINGLISH,
                replyLength = BehaviorLengthMode.ULTRA_SHORT,
                actionFirstEnabled = true,
            ),
            honorific = "Boss",
            customBehaviorPrompt = "Always answer like a loyal chief engineer.",
            applyCustomPrompt = true,
        )
        val orchestrator = VyomCoreOrchestrator(
            router = router,
            apiClient = client,
            enableAndroidActionHandoff = true,
            behaviorPromptProvider = { customDirective },
        )

        val outcome = orchestrator.handleTurn("write a python script")
        assertTrue(outcome is VyomTurnOutcome.Completed)
        assertEquals(1, capturedBodies.size)
        val body = capturedBodies.first()
        assertTrue(body.contains("JARVIS"))
        assertTrue(body.contains("Boss"))
        assertTrue(body.contains("ACTION-FIRST POLICY"))
        assertTrue(body.contains("Always answer like a loyal chief engineer."))
    }

    @Test
    fun behaviorConfigPersistsAndBuildsAllPresets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("behavior_spec_test_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val saved = AssistantBehaviorConfig(
            assistantName = "NOVA",
            personaPreset = BehaviorPersonaPreset.PLAYFUL_WITTY,
            replyLanguage = BehaviorLanguageMode.HINGLISH,
            replyLength = BehaviorLengthMode.ULTRA_SHORT,
            actionFirstEnabled = true,
            autoExecuteAppTasksViaAgent = true,
            silentBackgroundAlarms = false,
        )
        VyomBehaviorCompiler.saveToPrefs(prefs, saved)
        val loaded = VyomBehaviorCompiler.loadFromPrefs(prefs)
        assertEquals(saved, loaded)

        BehaviorPersonaPreset.entries.forEach { preset ->
            val preview = VyomBehaviorCompiler.buildLivePreview(
                behavior = loaded.copy(personaPreset = preset),
                honorific = "Boss",
                customBehaviorPrompt = "Test rule",
                applyCustomPrompt = true,
            )
            assertTrue(preview.contains("NOVA"))
            assertTrue(preview.contains("Test rule"))
        }

        val prompt = VyomRouteHandlers.systemPromptFor(
            route = VyomRoute.CHAT,
            wantsDetail = false,
            behaviorDirective = "Custom Voice Rule Alpha",
        )
        assertTrue(prompt.contains("Custom Voice Rule Alpha"))
        assertTrue(VyomActionRescueClassifier.isAndroidAppOrDeviceAction("6 am pe alarm laga"))
        assertTrue(SettingsSubBranch.entries.any { it == SettingsSubBranch.BEHAVIOR })
        assertTrue(context.getString(R.string.branch_behavior_title).isNotBlank())
    }
}
