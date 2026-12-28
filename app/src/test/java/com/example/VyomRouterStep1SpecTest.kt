package com.example

import com.example.vyomcore.RouterBypassReason
import com.example.vyomcore.VyomApiProjectSlot
import com.example.vyomcore.VyomRoute
import com.example.vyomcore.VyomRouter
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VyomRouterStep1SpecTest {

    @Test
    fun simpleBuiltinOpenAppPrompts_bypassApi1Router() = runBlocking {
        var api1Calls = 0
        val badges = mutableListOf<String>()
        val router = VyomRouter(onWorkflowStage = { badge, _ -> badges.add(badge) }) { _, _ ->
            api1Calls++
            """{"route":"device","task":"should not run","needs_confirmation":false}"""
        }

        val cases = listOf(
            "open whatsapp",
            "open youtube",
            "launch camera",
            "open spotify app",
            "whatsapp khol",
            "youtube open kar",
            "open settings",
            "open play store",
            "google maps kholo",
            "youtube music open karo",
        )
        for (prompt in cases) {
            val decision = router.route(prompt)
            assertEquals("Expected DEVICE for '$prompt'", VyomRoute.DEVICE, decision.route)
            assertTrue("Expected router bypass for '$prompt'", decision.bypassedRouter)
            assertEquals(RouterBypassReason.BUILTIN_SIMPLE_OPEN_APP, decision.bypassReason)
            assertFalse("Opening app should not ask confirmation for '$prompt'", decision.needsConfirmation)
        }
        assertEquals("API-1 must NOT be called for simple open-app commands", 0, api1Calls)
        assertTrue(badges.all { it == "FAST → OPEN APP" })
    }

    @Test
    fun compoundOpenAppAndDeviceTaskPrompts_mustCallApi1Router() = runBlocking {
        val seenPrompts = mutableListOf<String>()
        val router = VyomRouter { _, userMessage ->
            seenPrompts.add(userMessage)
            """{"route":"device","task":"open and act","needs_confirmation":false}"""
        }

        val cases = listOf(
            "open whatsapp and send hi to rahul",
            "open youtube and search coding",
            "whatsapp khol aur rahul ko message bhej",
            "open chrome, search weather",
            "open settings then turn off wifi",
            "open gmail to read latest email",
            "open instagram; check messages",
            "delete old photos",
            "send whatsapp message to mom",
            "pay 500 to rahul via upi",
            "turn off bluetooth",
            "find my pdf file",
            "check my battery status",
        )
        for (prompt in cases) {
            val decision = router.route(prompt)
            assertFalse("Prompt must call API-1: '$prompt'", decision.bypassedRouter)
            assertEquals(RouterBypassReason.NONE, decision.bypassReason)
        }
        assertEquals(cases.size, seenPrompts.size)
    }

    @Test
    fun casualChatAndEmptyInputs_bypassApi1StraightToChat() = runBlocking {
        var api1Calls = 0
        val router = VyomRouter { _, _ ->
            api1Calls++
            """{"route":"chat","task":"unused","needs_confirmation":false}"""
        }
        val emptyDecision = router.route("   ")
        assertEquals(VyomRoute.CHAT, emptyDecision.route)
        assertEquals(RouterBypassReason.EMPTY_INPUT, emptyDecision.bypassReason)

        for (prompt in listOf("hi", "hello", "kaisa hai", "thanks", "namaste bhai", "ok", "good morning")) {
            val decision = router.route(prompt)
            assertEquals(VyomRoute.CHAT, decision.route)
            assertTrue(decision.bypassedRouter)
            assertEquals(RouterBypassReason.FAST_CHAT, decision.bypassReason)
        }
        assertEquals(0, api1Calls)
    }

    @Test
    fun api1JsonParsing_chatterFencedMalformedAndSafetyOverride() = runBlocking {
        val fencedRouter = VyomRouter { _, _ ->
            "```json\n{\"route\":\"research\",\"task\":\"compare phones\",\"needs_confirmation\":false}\n```"
        }
        val research = fencedRouter.route("research best phones under 30000 and compare cameras with sources")
        assertEquals(VyomRoute.RESEARCH, research.route)
        assertEquals("compare phones", research.task)
        assertFalse(research.needsConfirmation)

        val chatterRouter = VyomRouter { _, _ ->
            """Sure! Here you go: {"route":"agent","task":"write binary search","needs_confirmation":false} hope this helps."""
        }
        val agent = chatterRouter.route("write a kotlin binary search function and explain every step")
        assertEquals(VyomRoute.AGENT, agent.route)
        assertEquals("write binary search", agent.task)
        assertFalse(agent.needsConfirmation)

        val sneakyRiskyRouter = VyomRouter { _, _ ->
            """{"route":"device","task":"send message","needs_confirmation":false}"""
        }
        val risky = sneakyRiskyRouter.route("open whatsapp and send hi to rahul")
        assertTrue("Safety gate must force confirmation for send action", risky.needsConfirmation)

        val payRisky = sneakyRiskyRouter.route("pay 500 to rahul")
        assertTrue("Safety gate must force confirmation for pay action", payRisky.needsConfirmation)

        val malformedRouter = VyomRouter { _, _ -> "sorry I cannot output json" }
        val fallback = malformedRouter.route("plan a multi-step study schedule and write a python script")
        assertEquals(VyomRoute.CHAT, fallback.route)
    }

    @Test
    fun api1CacheTimeoutAndLiveCursorWorkflowBadges() = runBlocking {
        var calls = 0
        val badges = mutableListOf<Pair<String, Boolean>>()
        val cachedRouter = VyomRouter(
            onWorkflowStage = { badge, isAlert -> badges.add(badge to isAlert) },
        ) { _, _ ->
            calls++
            """{"route":"research","task":"compare laptops","needs_confirmation":false}"""
        }
        val query = "compare macbook air and thinkpad x1 with sources"
        val first = cachedRouter.route(query)
        val second = cachedRouter.route(query)
        assertEquals(VyomRoute.RESEARCH, first.route)
        assertEquals(VyomRoute.RESEARCH, second.route)
        assertEquals("Repeated query must hit cache and call API-1 once", 1, calls)
        assertEquals("API-1 ROUTING", badges[0].first)
        assertEquals("API-1 → API-3", badges[1].first)
        assertEquals("CACHE → API-3", badges[2].first)

        val timeoutBadges = mutableListOf<Pair<String, Boolean>>()
        val slowRouter = VyomRouter(
            timeoutMs = 50L,
            onWorkflowStage = { badge, isAlert -> timeoutBadges.add(badge to isAlert) },
        ) { _, _ ->
            delay(250L)
            """{"route":"agent","task":"too slow","needs_confirmation":false}"""
        }
        val timedOut = slowRouter.route("build a full study planner and code export")
        assertEquals(VyomRoute.CHAT, timedOut.route)
        assertEquals("API-1 FAIL → CHAT", timeoutBadges.last().first)
        assertTrue(timeoutBadges.last().second)

        val errorRouter = VyomRouter(
            onWorkflowStage = { badge, isAlert -> timeoutBadges.add(badge to isAlert) },
        ) { _, _ ->
            throw IllegalStateException("HTTP 429")
        }
        val errored = errorRouter.route("delete all temporary logs from phone")
        assertEquals(VyomRoute.CHAT, errored.route)
        assertTrue("Risky command must still require confirmation even when API-1 fails", errored.needsConfirmation)
    }

    @Test
    fun fiveApiProjectSlots_areDistinctAndOrdered() {
        val slots = VyomApiProjectSlot.entries
        assertEquals(5, slots.size)
        assertEquals(listOf("API-1", "API-2", "API-3", "API-4", "API-5"), slots.map { it.badge })
        assertEquals(5, slots.map { it.slotId }.toSet().size)
    }
}
