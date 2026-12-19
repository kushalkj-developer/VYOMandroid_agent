package com.example.voice

/**
 * Execution tier selected by [SmartPromptRouter] before invoking Gemini.
 */
enum class QueryRoute {
    FAST,
    COMPLEX,
}

/**
 * Pure routing decision produced for every user prompt.
 */
data class RoutingDecision(
    val route: QueryRoute,
    val cleanedPrompt: String,
    val modelName: String,
    val useSearchGrounding: Boolean,
    val forcedByUser: Boolean,
    val reason: String,
)

/**
 * Lightweight, zero-dependency complexity classifier that routes simple voice commands
 * to a fast Flash-Lite model and complex coding/research/analysis tasks to the reasoning model
 * with optional Google Search grounding.
 */
object SmartPromptRouter {
    const val FAST_MODEL = "gemini-3.5-flash-lite"
    const val COMPLEX_MODEL = "gemini-4-hydrogen"

    private val DEEP_PREFIX_REGEX = Regex(
        """^\s*(?:deep\s+think|think\s+deeply|deep\s+reasoning|pro\s+mode|research\s+mode|use\s+pro)\s*(?:[:,.\-]\s*|\s+)""",
        RegexOption.IGNORE_CASE,
    )

    private val SIMPLE_GREETINGS_REGEX = Regex(
        """^\s*(?:hi|hello|hey|yo|good\s+(?:morning|afternoon|evening|night)|thanks|thank\s+you|ok|okay|bye|goodbye|how\s+are\s+you|what'?s\s+up|yes|no|sure|cool|nice|got\s+it)[!.?\s]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val COMPLEX_KEYWORDS = listOf(
        "code", "coding", "kotlin", "python", "javascript", "typescript", "java", "sql",
        "regex", "debug", "refactor", "algorithm", "architecture", "microservice", "compile",
        "function", "script", "docker", "kubernetes", "json schema", "unit test", "gradle",
        "api design", "system design", "database schema", "stack trace", "null pointer",
        "analyze", "analysis", "compare", "contrast", "pros and cons", "tradeoff", "trade-off",
        "step by step", "step-by-step", "roadmap", "strategy", "multi-step", "plan my",
        "create a plan", "design a", "detailed", "in depth", "in-depth", "comprehensive",
        "research", "deep dive", "explain how", "explain why", "prove ", "derive ",
        "write an essay", "write a report", "write a guide", "breakdown", "walk me through",
        "difference between", "benchmark", "optimize", "troubleshoot",
    )

    private val LIVE_SEARCH_KEYWORDS = listOf(
        "latest", "today", "news", "current", "currently", "right now", "this week",
        "this month", "this year", "2025", "2026", "2027", "price of", "stock price",
        "score", "who won", "winner", "release date", "recent", "recently", "update on",
        "search for", "look up", "live status", "weather in", "trending", "forecast",
    )

    private val WORD_SPLIT_REGEX = Regex("""\s+""")

    fun route(
        rawPrompt: String,
        proModeEnabled: Boolean = false,
        hasMultimodal: Boolean = false,
    ): RoutingDecision {
        val trimmed = rawPrompt.trim()
        val prefixMatch = DEEP_PREFIX_REGEX.find(trimmed)
        val hasDeepPrefix = prefixMatch != null
        val cleaned = if (prefixMatch != null) {
            trimmed.substring(prefixMatch.range.last + 1).trim().ifEmpty { trimmed }
        } else {
            trimmed
        }

        val lower = cleaned.lowercase()
        val needsSearch = needsSearchGrounding(lower)

        if (proModeEnabled) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = COMPLEX_MODEL,
                useSearchGrounding = needsSearch || !SIMPLE_GREETINGS_REGEX.matches(cleaned),
                forcedByUser = true,
                reason = "Pro Mode enabled",
            )
        }

        if (hasDeepPrefix) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = COMPLEX_MODEL,
                useSearchGrounding = needsSearch || true,
                forcedByUser = true,
                reason = "Deep Think voice prefix",
            )
        }

        if (hasMultimodal) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = COMPLEX_MODEL,
                useSearchGrounding = needsSearch,
                forcedByUser = false,
                reason = "Multimodal input analysis",
            )
        }

        if (cleaned.isEmpty() || SIMPLE_GREETINGS_REGEX.matches(cleaned)) {
            return RoutingDecision(
                route = QueryRoute.FAST,
                cleanedPrompt = cleaned,
                modelName = FAST_MODEL,
                useSearchGrounding = false,
                forcedByUser = false,
                reason = "Simple greeting or acknowledgement",
            )
        }

        val matchedKeyword = COMPLEX_KEYWORDS.firstOrNull { kw -> kw in lower }
        if (matchedKeyword != null) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = COMPLEX_MODEL,
                useSearchGrounding = true,
                forcedByUser = false,
                reason = "Complex task keyword: $matchedKeyword",
            )
        }

        if (needsSearch) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = COMPLEX_MODEL,
                useSearchGrounding = true,
                forcedByUser = false,
                reason = "Up-to-date web query",
            )
        }

        val words = cleaned.split(WORD_SPLIT_REGEX).count { it.isNotBlank() }
        val questionCount = cleaned.count { it == '?' }
        val isMultiLine = cleaned.contains('\n')
        if (words >= 24 || questionCount >= 2 || (isMultiLine && words >= 10)) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = COMPLEX_MODEL,
                useSearchGrounding = true,
                forcedByUser = false,
                reason = "Multi-part or long-form prompt",
            )
        }

        return RoutingDecision(
            route = QueryRoute.FAST,
            cleanedPrompt = cleaned,
            modelName = FAST_MODEL,
            useSearchGrounding = false,
            forcedByUser = false,
            reason = "Quick conversational query",
        )
    }

    fun needsSearchGrounding(lowerPrompt: String): Boolean {
        return LIVE_SEARCH_KEYWORDS.any { kw -> kw in lowerPrompt }
    }
}

/**
 * Determines whether a routed query should be offloaded to the local LAN desktop companion
 * ("Heavy Reasoning Relay") while keeping fast voice/device commands on-device.
 */
object LanRelayRouter {
    fun shouldRelayToDesktop(
        decision: RoutingDecision,
        relayEnabled: Boolean,
        serverRunning: Boolean,
        hasMultimodal: Boolean = false,
    ): Boolean {
        if (!relayEnabled || !serverRunning) return false
        if (hasMultimodal) return false
        return decision.route == QueryRoute.COMPLEX
    }
}
