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
    const val COMPLEX_MODEL = "gemini-3.8-flash"

    private val DEEP_PREFIX_REGEX = Regex(
        """^\s*(?:deep\s+think|think\s+deeply|deep\s+reasoning|pro\s+mode|research\s+mode|use\s+pro)\s*(?:[:,.\-]\s*|\s+)""",
        RegexOption.IGNORE_CASE,
    )

    private val FAST_NEGATION_REGEX = Regex(
        """\b(?:don'?t\s+(?:do\s+|use\s+)?deep\s+research|do\s+not\s+(?:do\s+|use\s+)?deep\s+research|no\s+deep\s+research|skip\s+deep\s+research|without\s+deep\s+research|no\s+deep\s+think(?:ing)?|don'?t\s+overthink|quick\s+answer|brief\s+answer|short\s+answer|just\s+a\s+quick\s+answer)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val SIMPLE_GREETINGS_REGEX = Regex(
        """^\s*(?:hi|hello|hey|yo|good\s+(?:morning|afternoon|evening|night)|thanks|thank\s+you|ok|okay|bye|goodbye|how\s+are\s+you|what'?s\s+up|yes|no|sure|cool|nice|got\s+it)(?:\s+(?:jarvis|vyom|v\.?y\.?o\.?m\.?))?[!.?\s]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val COMPLEX_KEYWORDS = listOf(
        "code", "coding", "kotlin", "python", "javascript", "typescript", "java", "sql",
        "regex", "debug", "debugging", "refactor", "algorithm", "architecture", "microservice", "compile",
        "function", "script", "docker", "kubernetes", "json schema", "unit test", "gradle",
        "api design", "system design", "database schema", "stack trace", "null pointer",
        "analyze", "analysis", "compare", "contrast", "pros and cons", "tradeoff", "trade-off",
        "step by step", "step-by-step", "roadmap", "strategy", "multi-step", "plan my",
        "create a plan", "design a", "detailed", "in depth", "in-depth", "comprehensive",
        "research", "deep dive", "explain how", "explain why", "prove ", "proof ", "derive ",
        "derivation", "theorem", "integral", "derivative", "differential", "calculus",
        "linear algebra", "eigenvalue", "equation", "physics", "quantum", "relativity",
        "thermodynamics", "electromagnetic", "lagrangian", "hamiltonian",
        "write an essay", "write a report", "write a guide", "breakdown", "walk me through",
        "difference between", "benchmark", "optimize", "troubleshoot", "stock price",
    )

    private val LIVE_SEARCH_KEYWORDS = listOf(
        "latest", "today", "news", "headlines", "current", "currently", "right now", "this week",
        "this month", "this year", "2025", "2026", "2027", "price of", "stock price",
        "score", "who won", "winner", "release date", "recent", "recently", "update on",
        "search for", "look up", "live status", "weather in", "trending", "forecast",
    )

    private val DEEP_LIVE_SEARCH_KEYWORDS = listOf(
        "stock price", "financial", "earnings", "market cap", "deep research",
        "comprehensive", "compare", "analysis", "update on",
    )

    private val PC_CONTROL_REGEX = Regex(
        """\b(?:my\s+pc|the\s+pc|on\s+pc|pc\s+status|trinetra|workstation|windows\s+pc|lock\s+(?:my\s+)?pc|mute\s+(?:my\s+)?pc|desktop\s+cpu|pc\s+cpu|pc\s+ram|pc\s+storage|pc\s+volume|computer\s+status|lock\s+(?:my\s+)?computer|mute\s+(?:my\s+)?computer)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val WORD_SPLIT_REGEX = Regex("""\s+""")

    fun isPcControlPrompt(text: String): Boolean = PC_CONTROL_REGEX.containsMatchIn(text)

    fun route(
        rawPrompt: String,
        proModeEnabled: Boolean = false,
        hasMultimodal: Boolean = false,
        fastModelName: String = FAST_MODEL,
        complexModelName: String = COMPLEX_MODEL,
        historyCharCount: Int = 0,
        hasFileAttachment: Boolean = false,
    ): RoutingDecision {
        val resolvedFast = fastModelName.trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
            ?: FAST_MODEL
        val resolvedHigh = complexModelName.trim()
            .takeIf { it.isNotEmpty() && !GeminiModelSelector.isBlockedOrLegacyModel(it) }
            ?: COMPLEX_MODEL
        val trimmed = rawPrompt.trim()
        val prefixMatch = DEEP_PREFIX_REGEX.find(trimmed)
        val hasDeepPrefix = prefixMatch != null
        val cleaned = if (prefixMatch != null) {
            trimmed.substring(prefixMatch.range.last + 1).trim().ifEmpty { trimmed }
        } else {
            trimmed
        }

        val lower = cleaned.lowercase()
        val isPcPrompt = isPcControlPrompt(cleaned)
        val needsSearch = if (isPcPrompt) false else needsSearchGrounding(lower)
        val hasFastNegation = FAST_NEGATION_REGEX.containsMatchIn(lower)

        if (isPcPrompt && !hasMultimodal && !hasFileAttachment) {
            return RoutingDecision(
                route = QueryRoute.FAST,
                cleanedPrompt = cleaned,
                modelName = resolvedFast,
                useSearchGrounding = false,
                forcedByUser = false,
                reason = "PC control tool request",
            )
        }

        if (proModeEnabled) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = resolvedHigh,
                useSearchGrounding = if (isPcPrompt) false else (needsSearch || !SIMPLE_GREETINGS_REGEX.matches(cleaned)),
                forcedByUser = true,
                reason = "Pro Mode enabled",
            )
        }

        if (hasDeepPrefix) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = resolvedHigh,
                useSearchGrounding = true,
                forcedByUser = true,
                reason = "Deep Think voice prefix",
            )
        }

        if (hasFastNegation && !hasMultimodal && !hasFileAttachment) {
            return RoutingDecision(
                route = QueryRoute.FAST,
                cleanedPrompt = cleaned,
                modelName = resolvedFast,
                useSearchGrounding = needsSearch,
                forcedByUser = true,
                reason = "User requested quick/non-deep answer",
            )
        }

        if (hasMultimodal || hasFileAttachment) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = resolvedHigh,
                useSearchGrounding = needsSearch,
                forcedByUser = false,
                reason = if (hasFileAttachment) "File/document analysis" else "Multimodal input analysis",
            )
        }

        if (cleaned.isEmpty() || SIMPLE_GREETINGS_REGEX.matches(cleaned)) {
            return RoutingDecision(
                route = QueryRoute.FAST,
                cleanedPrompt = cleaned,
                modelName = resolvedFast,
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
                modelName = resolvedHigh,
                useSearchGrounding = true,
                forcedByUser = false,
                reason = "Complex task keyword: $matchedKeyword",
            )
        }

        val words = cleaned.split(WORD_SPLIT_REGEX).count { it.isNotBlank() }
        val questionCount = cleaned.count { it == '?' }
        val isMultiLine = cleaned.contains('\n')
        if (words >= 24 || questionCount >= 2 || (isMultiLine && words >= 10) || cleaned.length >= 900 || historyCharCount >= 4500) {
            return RoutingDecision(
                route = QueryRoute.COMPLEX,
                cleanedPrompt = cleaned,
                modelName = resolvedHigh,
                useSearchGrounding = true,
                forcedByUser = false,
                reason = if (historyCharCount >= 4500) "Long conversation context" else "Multi-part or long-form prompt",
            )
        }

        if (needsSearch) {
            val isDeepLiveQuery = DEEP_LIVE_SEARCH_KEYWORDS.any { kw -> kw in lower }
            return RoutingDecision(
                route = if (isDeepLiveQuery) QueryRoute.COMPLEX else QueryRoute.FAST,
                cleanedPrompt = cleaned,
                modelName = if (isDeepLiveQuery) resolvedHigh else resolvedFast,
                useSearchGrounding = true,
                forcedByUser = false,
                reason = if (isDeepLiveQuery) "Up-to-date market/research query" else "Quick live info query",
            )
        }

        return RoutingDecision(
            route = QueryRoute.FAST,
            cleanedPrompt = cleaned,
            modelName = resolvedFast,
            useSearchGrounding = false,
            forcedByUser = false,
            reason = "Quick conversational query",
        )
    }

    fun requiresHighCapability(
        prompt: String,
        hasMultimodal: Boolean = false,
        hasFileAttachment: Boolean = false,
        historyCharCount: Int = 0,
    ): Boolean {
        if (hasMultimodal || hasFileAttachment || historyCharCount >= 4500 || prompt.length >= 900) {
            return true
        }
        val lower = prompt.lowercase()
        return COMPLEX_KEYWORDS.any { it in lower }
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
