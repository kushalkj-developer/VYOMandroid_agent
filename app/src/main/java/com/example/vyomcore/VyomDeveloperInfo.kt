package com.example.vyomcore

import java.util.Locale

/**
 * Canonical developer identity for VYOM.
 * Ensures both offline instant responses and cloud AI system prompts consistently identify Kushal.
 */
object VyomDeveloperInfo {
    const val DEVELOPER_NAME = "Kushal"
    const val DEVELOPER_BIO = "JEE aspirant and part-time developer"
    const val CANONICAL_ENGLISH_REPLY = "Kushal, a JEE aspirant and part-time developer."
    const val CANONICAL_HINGLISH_REPLY = "Mere developer Kushal hain, jo ek JEE aspirant aur part-time developer hain."

    const val SYSTEM_PROMPT_DIRECTIVE =
        "Developer Identity Fact: VYOM's developer is Kushal — a JEE aspirant and part-time developer. " +
            "Whenever the user asks anything about your developer, creator, maker, author, or who built VYOM, " +
            "answer directly with Kushal, a JEE aspirant and part-time developer."

    private val DEVELOPER_PHRASES = listOf(
        "who made you",
        "who created you",
        "who built you",
        "who developed you",
        "who designed you",
        "who coded you",
        "who programmed you",
        "who invented you",
        "who is your developer",
        "who's your developer",
        "whos your developer",
        "your developer",
        "developer name",
        "developer info",
        "about developer",
        "about the developer",
        "about your developer",
        "who is your creator",
        "who's your creator",
        "your creator",
        "who is your maker",
        "your maker",
        "who made vyom",
        "who created vyom",
        "who built vyom",
        "who developed vyom",
        "who is behind vyom",
        "vyom developer",
        "vyom creator",
        "tell me about kushal",
        "who is kushal",
        "kisne banaya",
        "kisne bnaya",
        "banane wala",
        "developer kaun",
        "creator kaun",
        "tumhara developer",
        "tera developer",
        "aapka developer",
        "kushal kaun",
    )

    private val HINDI_HINT_WORDS = listOf(
        "kisne",
        "bnaya",
        "banaya",
        "kaun",
        "tumhara",
        "tera",
        "aapka",
        "hai",
        "hain",
    )

    fun isDeveloperQuery(rawQuery: String): Boolean {
        val norm = rawQuery.lowercase(Locale.US)
            .replace(Regex("""[^\p{L}\p{N}\s']"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (norm.isEmpty()) return false
        if (DEVELOPER_PHRASES.any { norm.contains(it) }) return true

        val hasDeveloperKeyword = norm.contains("developer") || norm.contains("creator") || norm.contains("maker")
        val hasQuestionWord = norm.contains("who") || norm.contains("name") || norm.contains("info") ||
            norm.contains("detail") || norm.contains("about") || norm.contains("kaun") || norm.contains("kon")
        val targetsVyom = norm.contains("you") || norm.contains("vyom") || norm.contains("this app") ||
            norm.contains("launcher") || norm.contains("app")
        return hasDeveloperKeyword && hasQuestionWord && targetsVyom
    }

    fun buildDeveloperReply(rawQuery: String): String {
        val norm = rawQuery.lowercase(Locale.US)
        return if (HINDI_HINT_WORDS.any { Regex("""\b$it\b""").containsMatchIn(norm) }) {
            CANONICAL_HINGLISH_REPLY
        } else {
            CANONICAL_ENGLISH_REPLY
        }
    }
}
