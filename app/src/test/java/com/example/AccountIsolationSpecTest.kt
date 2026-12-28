package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.system.ConsoleArchiveStore
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.voice.ActiveChatSession
import com.example.voice.ChatTurn
import com.example.voice.EpisodicCategory
import com.example.voice.EpisodicMemory
import com.example.voice.EpisodicMemoryStore
import com.example.voice.PersistentChatHistoryStore
import com.example.voice.StandingRule
import com.example.voice.StandingRuleStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountIsolationSpecTest {

    @Test
    fun chatsMemoriesBranchesAndRules_stayIsolatedPerGoogleAccount() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val uidA = "google_uid_alpha_001"
        val uidB = "google_uid_beta_002"

        val chatA = PersistentChatHistoryStore(context, uidA)
        val chatB = PersistentChatHistoryStore(context, uidB)
        chatA.save(
            ActiveChatSession(
                sessionId = "sess_a",
                rollingSummary = "Account A secret chat",
                turns = listOf(ChatTurn(sessionId = "sess_a", role = "user", text = "Kal ka private plan")),
            ),
        )
        assertTrue("Account B must NOT see Account A active chat", chatB.load().turns.isEmpty())
        assertEquals("", chatB.load().rollingSummary)
        assertEquals(1, PersistentChatHistoryStore(context, uidA).load().turns.size)

        val consoleA = ConsoleArchiveStore(context, uidA)
        val consoleB = ConsoleArchiveStore(context, uidB)
        consoleA.save(
            listOf(
                ConsoleBranch(
                    id = "branch_a",
                    title = "Alpha Branch",
                    entries = listOf(
                        ConsoleEntry(
                            id = "entry_a",
                            kind = ConsoleEntryKind.TEXT_INPUT,
                            text = "Account A only message",
                        ),
                    ),
                ),
            ),
        )
        assertTrue("Account B must NOT see Account A archived branches", consoleB.load().isEmpty())
        assertEquals(1, ConsoleArchiveStore(context, uidA).load().size)

        val memA = EpisodicMemoryStore(context, uidA)
        val memB = EpisodicMemoryStore(context, uidB)
        memA.save(
            listOf(
                EpisodicMemory(
                    id = "mem_a",
                    fact = "Account A likes coffee",
                    category = EpisodicCategory.PREFERENCE,
                    keywords = listOf("coffee"),
                    createdAtMillis = 1_700_000_000_000L,
                ),
            ),
        )
        assertTrue("Account B must NOT see Account A memories", memB.load().isEmpty())
        assertEquals(1, EpisodicMemoryStore(context, uidA).load().size)

        val rulesA = StandingRuleStore(context, uidA)
        val rulesB = StandingRuleStore(context, uidB)
        rulesA.save(
            listOf(
                StandingRule(
                    id = "rule_a",
                    trigger = "always",
                    actionOrReply = "Speak briefly",
                ),
            ),
        )
        assertTrue("Account B must NOT see Account A rules", rulesB.load().isEmpty())
        assertEquals(1, StandingRuleStore(context, uidA).load().size)
    }
}
