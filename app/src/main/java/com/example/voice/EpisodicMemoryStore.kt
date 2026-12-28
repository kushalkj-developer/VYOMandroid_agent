package com.example.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.max

enum class EpisodicCategory(val label: String) {
    PREFERENCE("PREFERENCE"),
    FACT("FACT"),
    CONTEXT("CONTEXT"),
    INTERACTION("SUMMARY"),
}

data class EpisodicMemory(
    val id: String,
    val fact: String,
    val category: EpisodicCategory,
    val keywords: List<String>,
    val createdAtMillis: Long,
    val lastRecalledAtMillis: Long = createdAtMillis,
    val importance: Int = 1,
    val pinned: Boolean = false,
    val vaultCategory: String = "",
)

/**
 * Pure semantic/keyword extractor, ranker, and JSON codec for local episodic memory.
 */
object EpisodicMemoryEngine {
    const val MAX_MEMORIES = 200

    private val STOP_WORDS = setOf(
        "the", "and", "for", "that", "this", "with", "from", "your", "you", "are",
        "was", "were", "have", "has", "had", "will", "would", "could", "should",
        "about", "what", "when", "where", "which", "who", "how", "why", "can",
        "please", "tell", "give", "show", "make", "into", "just", "like", "know",
        "there", "their", "they", "them", "then", "than", "also", "some", "more",
        "very", "much", "good", "hey", "vyom", "jarvis", "okay", "sure", "thanks",
    )

    private val PREFERENCE_REGEXES = listOf(
        Regex("""\b(?:i\s+(?:really\s+)?(?:like|love|prefer|enjoy|dislike|hate)|my\s+favou?rite\s+\w+\s+is)\s+([^.!?\n]{3,90})""", RegexOption.IGNORE_CASE),
        Regex("""\bcall\s+me\s+([^.!?\n]{2,40})""", RegexOption.IGNORE_CASE),
    )

    private val FACT_REGEXES = listOf(
        Regex("""\bmy\s+(?:name|job|role|work|office|company|school|college|city|home|birthday|anniversary|flight|meeting|project|car|bike|dog|cat)\s+(?:is|at|in)\s+([^.!?\n]{2,80})""", RegexOption.IGNORE_CASE),
        Regex("""\bi\s+(?:live\s+in|am\s+from|work\s+(?:at|as|in|for)|study\s+(?:at|in))\s+([^.!?\n]{2,80})""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(?:remember(?:\s+that)?|don'?t\s+forget(?:\s+that)?)\s+([^.!?\n]{4,120})""", RegexOption.IGNORE_CASE),
    )

    private val CONTEXT_REGEXES = listOf(
        Regex("""\b(?:i'?m|i\s+am)\s+(?:working\s+on|building|planning|preparing\s+for|studying\s+for)\s+([^.!?\n]{3,90})""", RegexOption.IGNORE_CASE),
        Regex("""\bmy\s+goal\s+is\s+(?:to\s+)?([^.!?\n]{3,90})""", RegexOption.IGNORE_CASE),
    )

    private val WORD_REGEX = Regex("""[a-z0-9]{3,}""")

    fun tokenize(text: String): List<String> {
        return WORD_REGEX.findAll(text.lowercase(Locale.US))
            .map { it.value }
            .filter { it !in STOP_WORDS }
            .distinct()
            .toList()
    }

    fun extractFromTurn(
        userText: String,
        replyText: String,
        nowMillis: Long = System.currentTimeMillis(),
        existing: List<EpisodicMemory> = emptyList(),
    ): List<EpisodicMemory> {
        val cleanUser = userText.trim()
        if (cleanUser.length < 4) return emptyList()
        // Never extract or store passwords, OTPs, PINs, card numbers, or API keys.
        if (SensitiveDataFilter.containsSensitiveSecret(cleanUser)) return emptyList()

        val candidates = mutableListOf<Pair<EpisodicCategory, Pair<String, Int>>>()

        FACT_REGEXES.forEach { regex ->
            regex.find(cleanUser)?.let { match ->
                val rawFact = if (cleanUser.lowercase(Locale.US).startsWith("remember")) {
                    match.groupValues.getOrNull(1)?.trim().orEmpty()
                } else {
                    match.value.trim()
                }
                if (rawFact.length >= 6) {
                    candidates += EpisodicCategory.FACT to (normalizeFactSentence(rawFact) to 3)
                }
            }
        }

        PREFERENCE_REGEXES.forEach { regex ->
            regex.find(cleanUser)?.let { match ->
                val rawPref = match.value.trim()
                if (rawPref.length >= 6) {
                    candidates += EpisodicCategory.PREFERENCE to (normalizeFactSentence(rawPref) to 3)
                }
            }
        }

        CONTEXT_REGEXES.forEach { regex ->
            regex.find(cleanUser)?.let { match ->
                val rawCtx = match.value.trim()
                if (rawCtx.length >= 8) {
                    candidates += EpisodicCategory.CONTEXT to (normalizeFactSentence(rawCtx) to 2)
                }
            }
        }

        // If no explicit personal statement was matched, distill substantive topical Q&A turns.
        val userWords = cleanUser.split(Regex("""\s+""")).count { it.isNotBlank() }
        val cleanReply = replyText.trim()
        if (candidates.isEmpty() && userWords >= 5 && cleanReply.length >= 28 && !cleanReply.startsWith("[Offline]", ignoreCase = true)) {
            val firstSentence = cleanReply
                .replace('\n', ' ')
                .split(Regex("""(?<=[.!?])\s+"""))
                .firstOrNull { it.isNotBlank() }
                ?.take(110)
                ?.trim()
                .orEmpty()
            if (firstSentence.isNotEmpty() && tokenize(cleanUser).isNotEmpty()) {
                val summary = "Asked \"${cleanUser.take(70)}\" -> $firstSentence"
                candidates += EpisodicCategory.INTERACTION to (summary to 1)
            }
        }

        val added = mutableListOf<EpisodicMemory>()
        candidates.forEach { (category, pair) ->
            val (fact, importance) = pair
            if (SensitiveDataFilter.containsSensitiveSecret(fact)) return@forEach
            val tokens = tokenize(fact)
            if (tokens.isEmpty()) return@forEach
            val slot = MemoryContradictionEngine.detectSlot(fact)
            val isDuplicate = slot == null && (existing + added).any { prev ->
                prev.fact.equals(fact, ignoreCase = true) || tokenOverlap(prev.keywords, tokens) >= 0.72f
            }
            if (!isDuplicate) {
                added += EpisodicMemory(
                    id = UUID.randomUUID().toString(),
                    fact = fact,
                    category = category,
                    keywords = tokens,
                    createdAtMillis = nowMillis,
                    lastRecalledAtMillis = nowMillis,
                    importance = importance,
                )
            }
        }
        return added
    }

    fun retrieveRelevant(
        query: String,
        memories: List<EpisodicMemory>,
        nowMillis: Long = System.currentTimeMillis(),
        limit: Int = 5,
    ): List<EpisodicMemory> {
        if (memories.isEmpty() || limit <= 0) return emptyList()
        val queryTokens = tokenize(query)
        val lowerQuery = query.lowercase(Locale.US)
        if (queryTokens.isEmpty()) {
            return memories
                .sortedWith(compareByDescending<EpisodicMemory> { it.importance }.thenByDescending { it.createdAtMillis })
                .take(limit)
        }

        val scored = memories.mapNotNull { mem ->
            val memTokens = if (mem.keywords.isNotEmpty()) mem.keywords else tokenize(mem.fact)
            val overlap = queryTokens.count { qt ->
                memTokens.any { mt -> mt == qt || mt.startsWith(qt) || qt.startsWith(mt) }
            }
            val lowerFact = mem.fact.lowercase(Locale.US)
            val phraseHits = queryTokens.count { qt -> qt in lowerFact }
            if (overlap == 0 && phraseHits == 0) {
                return@mapNotNull null
            }
            val overlapScore = overlap.toDouble() / max(1, queryTokens.size).toDouble()
            val subBoost = if (memTokens.any { it in lowerQuery }) 0.35 else 0.0
            val importanceMult = 1.0 + (mem.importance.coerceIn(1, 3) * 0.22)
            val ageDays = max(0L, (nowMillis - mem.createdAtMillis) / (24L * 3600L * 1000L)).toDouble()
            val recencyWeight = 1.0 / (1.0 + ageDays * 0.04)
            val score = (overlapScore + phraseHits * 0.18 + subBoost) * importanceMult * recencyWeight
            mem to score
        }

        return scored
            .sortedWith(compareByDescending<Pair<EpisodicMemory, Double>> { it.second }.thenByDescending { it.first.createdAtMillis })
            .take(limit)
            .map { it.first }
    }

    fun search(query: String, memories: List<EpisodicMemory>): List<EpisodicMemory> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return memories.sortedByDescending { it.createdAtMillis }
        }
        val lower = trimmed.lowercase(Locale.US)
        val tokens = tokenize(trimmed)
        return memories
            .filter { mem ->
                val lowerFact = mem.fact.lowercase(Locale.US)
                lower in lowerFact ||
                    mem.category.label.lowercase(Locale.US) == lower ||
                    tokens.any { tk -> tk in lowerFact || mem.keywords.any { it.contains(tk) } }
            }
            .sortedByDescending { it.createdAtMillis }
    }

    fun mergeNewMemories(
        existing: List<EpisodicMemory>,
        incoming: List<EpisodicMemory>,
    ): List<EpisodicMemory> {
        if (incoming.isEmpty()) return existing
        return MemoryContradictionEngine.upsertWithDeduplication(existing, incoming, MAX_MEMORIES)
    }

    fun encodeList(memories: List<EpisodicMemory>): String {
        val arr = JSONArray()
        memories.forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("fact", m.fact)
                    put("category", m.category.name)
                    put("keywords", JSONArray(m.keywords))
                    put("createdAtMillis", m.createdAtMillis)
                    put("lastRecalledAtMillis", m.lastRecalledAtMillis)
                    put("importance", m.importance)
                    put("pinned", m.pinned)
                    put("vaultCategory", m.vaultCategory)
                },
            )
        }
        return arr.toString()
    }

    fun decodeList(raw: String): List<EpisodicMemory> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val fact = obj.optString("fact", "").trim()
                    if (fact.isEmpty()) continue
                    val catName = obj.optString("category", EpisodicCategory.INTERACTION.name)
                    val category = EpisodicCategory.entries.firstOrNull { it.name == catName }
                        ?: EpisodicCategory.INTERACTION
                    val kwArr = obj.optJSONArray("keywords")
                    val keywords = if (kwArr != null) {
                        buildList {
                            for (j in 0 until kwArr.length()) {
                                val kw = kwArr.optString(j, "").trim()
                                if (kw.isNotEmpty()) add(kw)
                            }
                        }
                    } else {
                        tokenize(fact)
                    }
                    add(
                        EpisodicMemory(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            fact = fact,
                            category = category,
                            keywords = keywords,
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            lastRecalledAtMillis = obj.optLong("lastRecalledAtMillis", 0L),
                            importance = obj.optInt("importance", 1).coerceIn(1, 3),
                            pinned = obj.optBoolean("pinned", false),
                            vaultCategory = obj.optString("vaultCategory", ""),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalizeFactSentence(raw: String): String {
        val clean = raw.replace(Regex("""\s+"""), " ").trim().trimEnd('.', ',', ';')
        return clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }

    private fun tokenOverlap(a: List<String>, b: List<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val setA = a.toSet()
        val setB = b.toSet()
        val intersection = setA.intersect(setB).size.toFloat()
        val union = setA.union(setB).size.toFloat().coerceAtLeast(1f)
        return intersection / union
    }
}

class EpisodicMemoryStore(
    context: Context,
    accountScope: String = com.example.firebase.AccountStorageScope.OFFLINE_SCOPE,
) {
    private val scopedFileName = com.example.firebase.AccountStorageScope.scopedFileName(FILE_NAME, accountScope)
    private val file = File(context.applicationContext.filesDir, scopedFileName)

    fun load(): List<EpisodicMemory> {
        return try {
            if (!file.exists()) return emptyList()
            EpisodicMemoryEngine.decodeList(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(memories: List<EpisodicMemory>) {
        try {
            val tmp = File(file.parentFile, "$scopedFileName.tmp")
            tmp.writeText(EpisodicMemoryEngine.encodeList(memories))
            if (!tmp.renameTo(file)) {
                file.writeText(EpisodicMemoryEngine.encodeList(memories))
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val FILE_NAME = "zio_episodic_memory.json"
    }
}
