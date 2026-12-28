package com.example.voice

import android.content.Context
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntryKind
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

enum class MemoryVaultCategory(val label: String) {
    PROFILE("Profile"),
    PREFERENCE("Preference"),
    PEOPLE("People"),
    PROJECT("Project"),
    NOTE("Note"),
}

data class ChatTurn(
    val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val role: String, // strictly "user" or "model"
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class ActiveChatSession(
    val sessionId: String = UUID.randomUUID().toString(),
    val rollingSummary: String = "",
    val turns: List<ChatTurn> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class TrimmedChatState(
    val keptTurns: List<ChatTurn>,
    val rollingSummary: String,
    val trimmedCount: Int,
)

data class AssembledMemoryContext(
    val memoryBlock: String,
    val memoryFactsCount: Int,
    val usedCrossChat: Boolean,
    val usedRollingSummary: Boolean,
    val recalledBadge: String,
)

/**
 * Strictly blocks sensitive credentials and secrets from ever entering long-term memory.
 */
object SensitiveDataFilter {
    private val SECRET_KEYWORDS = Regex(
        """\b(?:password|passwd|passcode|otp|one[\s-]?time[\s-]?password|verification\s+code|2fa\s+code|pin\s+code|my\s+pin(?:\s+is)?|cvv|cvc|ssn|social\s+security|api[\s_-]?key|secret[\s_-]?key|access[\s_-]?token|card\s+number|credit\s+card|debit\s+card|routing\s+number|bank\s+account)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val API_KEY_PATTERN = Regex("""\b(?:AIza[0-9A-Za-z_\-]{20,}|sk-[0-9A-Za-z_\-]{20,}|ghp_[0-9A-Za-z]{20,})\b""")
    private val CARD_NUMBER_PATTERN = Regex("""\b(?:\d[ -]?){13,19}\b""")
    private val OTP_VALUE_PATTERN = Regex("""\b(?:otp|code|pin)\b[^0-9]{0,12}\b\d{4,8}\b""", RegexOption.IGNORE_CASE)

    fun containsSensitiveSecret(text: String): Boolean {
        if (text.isBlank()) return false
        if (SECRET_KEYWORDS.containsMatchIn(text)) return true
        if (API_KEY_PATTERN.containsMatchIn(text)) return true
        if (OTP_VALUE_PATTERN.containsMatchIn(text)) return true
        val digitsOnly = text.replace(Regex("""[^\d]"""), "")
        if (CARD_NUMBER_PATTERN.containsMatchIn(text) && digitsOnly.length in 13..19) return true
        return false
    }
}

/**
 * Ensures multi-turn history sent to Firebase AI Logic and Custom Gemini REST API always
 * obeys strict alternating `user` -> `model` role ordering with no empty or failed entries.
 */
object ChatHistoryNormalizer {
    const val DEFAULT_MAX_TURNS = 16

    fun isUsableTurn(role: String, text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        if (role != "user" && role != "model") return false
        if (clean.startsWith("[Offline]", ignoreCase = true)) return false
        if (clean.startsWith("Error:", ignoreCase = true)) return false
        if (clean.equals("Unable to reach Gemini right now.", ignoreCase = true)) return false
        return true
    }

    fun normalizeAlternating(
        turns: List<ChatTurn>,
        maxTurns: Int = DEFAULT_MAX_TURNS,
        mustEndWithModel: Boolean = false,
    ): List<ChatTurn> {
        val cleaned = mutableListOf<ChatTurn>()
        for (turn in turns) {
            val role = if (turn.role.equals("model", ignoreCase = true)) "model" else "user"
            val text = turn.text.trim()
            if (!isUsableTurn(role, text)) continue
            val normalized = turn.copy(role = role, text = text)
            if (cleaned.isNotEmpty() && cleaned.last().role == role) {
                // Keep the latest message when two consecutive turns share a role.
                cleaned[cleaned.lastIndex] = normalized
            } else {
                cleaned.add(normalized)
            }
        }
        // History must begin with a user turn.
        while (cleaned.isNotEmpty() && cleaned.first().role != "user") {
            cleaned.removeAt(0)
        }
        if (mustEndWithModel && cleaned.isNotEmpty() && cleaned.last().role != "model") {
            cleaned.removeAt(cleaned.lastIndex)
        }
        val cap = maxTurns.coerceAtLeast(0)
        if (cap == 0 || cleaned.isEmpty()) return emptyList()
        var sliced = if (cleaned.size > cap) cleaned.takeLast(cap).toMutableList() else cleaned
        while (sliced.isNotEmpty() && sliced.first().role != "user") {
            sliced.removeAt(0)
        }
        if (mustEndWithModel && sliced.isNotEmpty() && sliced.last().role != "model") {
            sliced.removeAt(sliced.lastIndex)
        }
        return sliced
    }

    fun toContentList(turns: List<ChatTurn>, maxTurns: Int = DEFAULT_MAX_TURNS): List<Content> {
        return normalizeAlternating(turns, maxTurns = maxTurns, mustEndWithModel = true).map { turn ->
            if (turn.role == "model") {
                content("model") { text(turn.text) }
            } else {
                content("user") { text(turn.text) }
            }
        }
    }

    fun fromConsoleBranch(branch: ConsoleBranch): List<ChatTurn> {
        val raw = branch.entries.mapNotNull { entry ->
            when (entry.kind) {
                ConsoleEntryKind.VOICE_INPUT,
                ConsoleEntryKind.TEXT_INPUT,
                ConsoleEntryKind.VISION,
                -> ChatTurn(
                    id = entry.id,
                    sessionId = branch.id,
                    role = "user",
                    text = entry.text,
                    timestampMillis = entry.timestampMillis,
                )
                ConsoleEntryKind.JARVIS_REPLY -> ChatTurn(
                    id = entry.id,
                    sessionId = branch.id,
                    role = "model",
                    text = entry.text,
                    timestampMillis = entry.timestampMillis,
                )
                ConsoleEntryKind.NOTE,
                ConsoleEntryKind.SYSTEM -> null
            }
        }
        return normalizeAlternating(raw, maxTurns = 40, mustEndWithModel = false)
    }
}

/**
 * Automatically folds oldest raw turns into a token-safe rolling summary whenever a chat
 * exceeds [MAX_RAW_TURNS_BEFORE_SUMMARIZE] turns, plus builds a compact digest of recent sessions.
 */
object RollingSummaryEngine {
    const val MAX_RAW_TURNS_BEFORE_SUMMARIZE = 20
    const val MAX_ROLLING_SUMMARY_CHARS = 900

    fun trimIfNeeded(
        turns: List<ChatTurn>,
        existingSummary: String,
        maxRawTurns: Int = MAX_RAW_TURNS_BEFORE_SUMMARIZE,
        maxSummaryChars: Int = MAX_ROLLING_SUMMARY_CHARS,
    ): TrimmedChatState {
        if (turns.size <= maxRawTurns) {
            return TrimmedChatState(
                keptTurns = turns,
                rollingSummary = existingSummary.trim().take(maxSummaryChars),
                trimmedCount = 0,
            )
        }
        val overflowCount = turns.size - maxRawTurns
        val evicted = turns.take(overflowCount)
        val kept = turns.drop(overflowCount)
        val summaryBuilder = StringBuilder(existingSummary.trim())
        evicted.forEach { turn ->
            val roleTag = if (turn.role == "model") "VYOM" else "User"
            val snippet = turn.text.replace('\n', ' ').replace(Regex("""\s+"""), " ").trim().take(90)
            if (snippet.isNotEmpty()) {
                if (summaryBuilder.isNotEmpty()) summaryBuilder.append(" | ")
                summaryBuilder.append("$roleTag: $snippet")
            }
        }
        val finalSummary = if (summaryBuilder.length > maxSummaryChars) {
            "…" + summaryBuilder.substring(summaryBuilder.length - (maxSummaryChars - 1))
        } else {
            summaryBuilder.toString()
        }
        return TrimmedChatState(
            keptTurns = kept,
            rollingSummary = finalSummary,
            trimmedCount = overflowCount,
        )
    }

    fun buildCrossChatDigest(
        branches: List<ConsoleBranch>,
        activeBranchId: String?,
        maxSessions: Int = 3,
        maxChars: Int = 650,
    ): String {
        val recent = branches
            .filter { it.id != activeBranchId && it.entries.any { e -> e.kind != ConsoleEntryKind.SYSTEM } }
            .sortedByDescending { it.updatedAtMillis }
            .take(maxSessions)
        if (recent.isEmpty()) return ""
        val sb = StringBuilder()
        recent.forEachIndexed { idx, branch ->
            val lastUser = branch.entries.lastOrNull {
                it.kind == ConsoleEntryKind.VOICE_INPUT || it.kind == ConsoleEntryKind.TEXT_INPUT
            }?.text?.replace('\n', ' ')?.take(70).orEmpty()
            val lastReply = branch.entries.lastOrNull {
                it.kind == ConsoleEntryKind.JARVIS_REPLY
            }?.text?.replace('\n', ' ')?.take(80).orEmpty()
            val line = buildString {
                if (idx > 0) append("; ")
                append("[${branch.title.take(30)}]")
                if (lastUser.isNotEmpty()) append(" User: $lastUser")
                if (lastReply.isNotEmpty()) append(" -> $lastReply")
            }
            if (sb.length + line.length <= maxChars) {
                sb.append(line)
            }
        }
        return sb.toString().trim()
    }
}

/**
 * Handles vault categorization, contradiction replacement (e.g., updated favorite voice,
 * schedule, city, or exam date), deduplication, and natural "Forget..." deletion.
 */
object MemoryContradictionEngine {

    private val SLOT_PATTERNS = listOf(
        "favorite_voice" to Regex("""\bfavou?rite\s+voice\b|\bprefer(?:red)?\s+voice\b""", RegexOption.IGNORE_CASE),
        "favorite_color" to Regex("""\bfavou?rite\s+color\b""", RegexOption.IGNORE_CASE),
        "exam_date" to Regex("""\bexam\s+date\b|\bmy\s+exam\s+is\b|\bexam\s+on\b""", RegexOption.IGNORE_CASE),
        "schedule" to Regex("""\bmy\s+schedule\b|\bmy\s+routine\b""", RegexOption.IGNORE_CASE),
        "city" to Regex("""\bi\s+live\s+in\b|\bmy\s+city\s+is\b""", RegexOption.IGNORE_CASE),
        "name" to Regex("""\bmy\s+name\s+is\b""", RegexOption.IGNORE_CASE),
        "honorific" to Regex("""\bcall\s+me\b""", RegexOption.IGNORE_CASE),
        "job" to Regex("""\bmy\s+(?:job|role|work)\s+is\b|\bi\s+work\s+as\b""", RegexOption.IGNORE_CASE),
    )

    fun detectSlot(fact: String): String? =
        SLOT_PATTERNS.firstOrNull { (_, pattern) -> pattern.containsMatchIn(fact) }?.first

    fun mapToVaultCategory(memory: EpisodicMemory): MemoryVaultCategory {
        if (memory.vaultCategory.isNotBlank()) {
            MemoryVaultCategory.entries.firstOrNull {
                it.name.equals(memory.vaultCategory, ignoreCase = true)
            }?.let { return it }
        }
        val lower = memory.fact.lowercase(Locale.US)
        return when {
            Regex("""\b(?:mom|dad|mother|father|sister|brother|friend|boss|manager|wife|husband|teacher|mentor)\b""").containsMatchIn(lower) ->
                MemoryVaultCategory.PEOPLE
            Regex("""\b(?:working on|building|project|app|repo|launch|exam|goal|preparing)\b""").containsMatchIn(lower) ->
                MemoryVaultCategory.PROJECT
            Regex("""\b(?:my name|i live|from|job|role|work at|study at|birthday|city)\b""").containsMatchIn(lower) ->
                MemoryVaultCategory.PROFILE
            memory.category == EpisodicCategory.PREFERENCE ->
                MemoryVaultCategory.PREFERENCE
            memory.category == EpisodicCategory.FACT ->
                MemoryVaultCategory.PROFILE
            memory.category == EpisodicCategory.CONTEXT ->
                MemoryVaultCategory.PROJECT
            else -> MemoryVaultCategory.NOTE
        }
    }

    fun upsertWithDeduplication(
        existing: List<EpisodicMemory>,
        incoming: List<EpisodicMemory>,
        maxMemories: Int = EpisodicMemoryEngine.MAX_MEMORIES,
    ): List<EpisodicMemory> {
        var working = existing.toMutableList()
        incoming.forEach { candidate ->
            if (SensitiveDataFilter.containsSensitiveSecret(candidate.fact)) return@forEach
            val candidateSlot = detectSlot(candidate.fact)
            val candidateTokens = if (candidate.keywords.isNotEmpty()) candidate.keywords else EpisodicMemoryEngine.tokenize(candidate.fact)

            // Replace contradicting slot fact (e.g., exam date changed or favorite voice changed).
            if (candidateSlot != null) {
                val prevIndex = working.indexOfFirst { detectSlot(it.fact) == candidateSlot }
                if (prevIndex >= 0) {
                    val prev = working[prevIndex]
                    working[prevIndex] = candidate.copy(
                        id = prev.id,
                        pinned = prev.pinned || candidate.pinned,
                    )
                    return@forEach
                }
            }

            // Deduplicate exact or near-identical memories.
            val dupIndex = working.indexOfFirst { prev ->
                prev.fact.equals(candidate.fact, ignoreCase = true) ||
                    jaccard(prev.keywords, candidateTokens) >= 0.72f
            }
            if (dupIndex >= 0) {
                val prev = working[dupIndex]
                working[dupIndex] = prev.copy(
                    lastRecalledAtMillis = candidate.createdAtMillis,
                    importance = maxOf(prev.importance, candidate.importance),
                    pinned = prev.pinned || candidate.pinned,
                )
            } else {
                working.add(0, candidate)
            }
        }
        return if (working.size <= maxMemories) {
            working
        } else {
            working
                .sortedWith(
                    compareByDescending<EpisodicMemory> { it.pinned }
                        .thenByDescending { it.importance }
                        .thenByDescending { it.createdAtMillis },
                )
                .take(maxMemories)
        }
    }

    fun forgetMatching(
        memories: List<EpisodicMemory>,
        topic: String,
    ): Pair<List<EpisodicMemory>, Int> {
        val clean = topic.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return memories to 0
        val tokens = EpisodicMemoryEngine.tokenize(clean)
        val remaining = memories.filterNot { mem ->
            val lower = mem.fact.lowercase(Locale.US)
            clean in lower || (tokens.isNotEmpty() && tokens.all { tk -> tk in lower || mem.keywords.any { it.contains(tk) } })
        }
        return remaining to (memories.size - remaining.size)
    }

    private fun jaccard(a: List<String>, b: List<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val sa = a.toSet()
        val sb = b.toSet()
        val inter = sa.intersect(sb).size.toFloat()
        val union = sa.union(sb).size.toFloat().coerceAtLeast(1f)
        return inter / union
    }
}

/**
 * 3-Layer Memory Context Builder that safely budgets prompt context so the user's current
 * question is never dropped and all active persona/etiquette/style rules remain intact.
 */
object ZioMemoryContextAssembler {

    fun assemble(
        usePreviousChatsAndMemory: Boolean,
        crossChatEnabled: Boolean,
        memories: List<EpisodicMemory>,
        query: String,
        rollingSummary: String,
        consoleBranches: List<ConsoleBranch>,
        activeBranchId: String?,
        maxBlockChars: Int = 2_000,
    ): AssembledMemoryContext {
        if (!usePreviousChatsAndMemory) {
            return AssembledMemoryContext("", 0, false, false, "")
        }

        val pinned = memories.filter { it.pinned }
        val rankedRelevant = EpisodicMemoryEngine.retrieveRelevant(query, memories, limit = 6)
        val selectedFacts = (pinned + rankedRelevant).distinctBy { it.id }.take(8)

        val trimmedSummary = rollingSummary.trim().take(700)
        val crossChatDigest = if (crossChatEnabled) {
            RollingSummaryEngine.buildCrossChatDigest(consoleBranches, activeBranchId, maxSessions = 3, maxChars = 600)
        } else {
            ""
        }

        val sb = StringBuilder()
        if (selectedFacts.isNotEmpty()) {
            sb.append("Long-Term Memory Facts: ")
            selectedFacts.forEachIndexed { i, mem ->
                val cat = MemoryContradictionEngine.mapToVaultCategory(mem).label
                val piece = "${if (i > 0) "; " else ""}[$cat] ${mem.fact}"
                if (sb.length + piece.length < maxBlockChars - 650) {
                    sb.append(piece)
                }
            }
            sb.append(". ")
        }
        val usedSummary = trimmedSummary.isNotEmpty() && sb.length + trimmedSummary.length + 40 < maxBlockChars
        if (usedSummary) {
            sb.append("Earlier Turns Summary: $trimmedSummary. ")
        }
        val usedCross = crossChatDigest.isNotEmpty() && sb.length + crossChatDigest.length + 40 < maxBlockChars
        if (usedCross) {
            sb.append("Recent Previous Chats: $crossChatDigest.")
        }

        val block = sb.toString().trim().take(maxBlockChars)
        val badge = when {
            selectedFacts.isNotEmpty() || usedCross || usedSummary -> "MEMORY RECALLED"
            else -> ""
        }
        return AssembledMemoryContext(
            memoryBlock = block,
            memoryFactsCount = selectedFacts.size,
            usedCrossChat = usedCross,
            usedRollingSummary = usedSummary,
            recalledBadge = badge,
        )
    }
}

object ChatHistoryCodec {
    fun encodeSession(session: ActiveChatSession): String {
        val obj = JSONObject().apply {
            put("sessionId", session.sessionId)
            put("rollingSummary", session.rollingSummary)
            put("updatedAtMillis", session.updatedAtMillis)
            val arr = JSONArray()
            session.turns.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("sessionId", t.sessionId)
                        put("role", t.role)
                        put("text", t.text)
                        put("timestampMillis", t.timestampMillis)
                    },
                )
            }
            put("turns", arr)
        }
        return obj.toString()
    }

    fun decodeSession(raw: String?): ActiveChatSession {
        if (raw.isNullOrBlank()) return ActiveChatSession()
        return try {
            val obj = JSONObject(raw)
            val sessionId = obj.optString("sessionId").ifBlank { UUID.randomUUID().toString() }
            val rollingSummary = obj.optString("rollingSummary", "")
            val updatedAt = obj.optLong("updatedAtMillis", System.currentTimeMillis())
            val arr = obj.optJSONArray("turns")
            val turns = if (arr != null) {
                buildList {
                    for (i in 0 until arr.length()) {
                        val tObj = arr.optJSONObject(i) ?: continue
                        val role = tObj.optString("role")
                        val text = tObj.optString("text")
                        if (!ChatHistoryNormalizer.isUsableTurn(role, text)) continue
                        add(
                            ChatTurn(
                                id = tObj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                sessionId = tObj.optString("sessionId").ifBlank { sessionId },
                                role = role,
                                text = text,
                                timestampMillis = tObj.optLong("timestampMillis", updatedAt),
                            ),
                        )
                    }
                }
            } else {
                emptyList()
            }
            ActiveChatSession(
                sessionId = sessionId,
                rollingSummary = rollingSummary,
                turns = turns,
                updatedAtMillis = updatedAt,
            )
        } catch (_: Exception) {
            ActiveChatSession()
        }
    }
}

class PersistentChatHistoryStore(
    context: Context,
    accountScope: String = com.example.firebase.AccountStorageScope.OFFLINE_SCOPE,
) {
    private val scopedFileName = com.example.firebase.AccountStorageScope.scopedFileName(FILE_NAME, accountScope)
    private val file = File(context.applicationContext.filesDir, scopedFileName)

    fun load(): ActiveChatSession {
        return try {
            if (!file.exists()) return ActiveChatSession()
            ChatHistoryCodec.decodeSession(file.readText())
        } catch (_: Exception) {
            ActiveChatSession()
        }
    }

    fun save(session: ActiveChatSession) {
        try {
            val encoded = ChatHistoryCodec.encodeSession(session)
            val tmp = File(file.parentFile, "$scopedFileName.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Gracefully ignore IO errors.
        }
    }

    fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Already cleared.
        }
    }

    companion object {
        private const val FILE_NAME = "zio_active_chat_history.json"
    }
}
