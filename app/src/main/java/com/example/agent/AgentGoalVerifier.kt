package com.example.agent

import java.util.Locale

data class GoalVerificationResult(
    val approved: Boolean,
    val reason: String = "",
)

/**
 * Verifies that an agent mission genuinely satisfied its user goal and acceptance
 * criteria (`verifyGoal`) before accepting a terminal `DONE` step.
 */
object AgentGoalVerifier {

    private val PASSIVE_INSPECTION_PREFIX_REGEX = Regex(
        """^(?:check|read|describe|summarize|explain|inspect|verify|look\s+at|tell\s+me|what(?:'s|\s+is|\s+are)?|who|when|where|how\s+many)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val PASSIVE_SCREEN_QUERY_REGEX = Regex(
        """\b(?:on\s+(?:my\s+)?screen|visible\s+on\s+screen|what\s+does\s+it\s+show)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val MUTATING_OR_ACTION_VERBS_REGEX = Regex(
        """\b(?:open|launch|search|type|enter|write|tap|click|press|play|pause|scroll|swipe|send|post|publish|reply|buy|order|book|pay|transfer|delete|remove|uninstall|turn\s+(?:on|off)|enable|disable|set|create|add|install|download|select)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val SEARCH_QUERY_EXTRACT_REGEX = Regex(
        """(?i)\b(?:search(?:\s+for)?|look\s+up)\s+["']?([^"',.;?!]{2,60}?)["']?(?:\s+(?:on|in|and|then)\b|$)""",
    )

    private val EXPLICIT_QUOTED_TYPE_REGEX = Regex(
        """(?i)\b(?:type|enter|write)\s+["']([^"']{2,60})["']""",
    )

    private val FOLLOWUP_ACTION_AFTER_OPEN_REGEX = Regex(
        """(?i)^(?:open|launch|go\s+to|start)\s+.+?\b(?:and|then|,)\s+(.+)$""",
    )

    private val FOLLOWUP_REQUIRING_TAP_OR_TYPE_REGEX = Regex(
        """(?i)\b(?:play|search|type|enter|tap|click|press|send|post|buy|order|book|pay|scroll|swipe|select|subscribe|like|install|download|turn\s+(?:on|off)|enable|disable|delete|reply|forward)\b""",
    )

    private val NON_QUERY_UI_NOUNS = setOf(
        "bar", "box", "field", "icon", "button", "tab", "menu", "results",
        "result", "screen", "page", "window", "settings", "here", "this",
        "that", "it", "home", "now", "search", "search bar", "search box",
        "search icon", "the search bar", "the search box",
    )

    private val IGNORE_QUERY_STOPWORDS = setOf(
        "the", "and", "for", "with", "from", "into", "that", "this", "app", "on", "in", "to",
    )

    private val EXECUTED_UI_ACTION_BADGES = setOf(
        AgentActionType.TAP_NODE.badgeLabel,
        AgentActionType.TAP_XY.badgeLabel,
        AgentActionType.DOUBLE_TAP_XY.badgeLabel,
        AgentActionType.LONG_PRESS_XY.badgeLabel,
        AgentActionType.TYPE_TEXT.badgeLabel,
        AgentActionType.SCROLL.badgeLabel,
        AgentActionType.OPEN_APP.badgeLabel,
        AgentActionType.GLOBAL_NAV.badgeLabel,
        AgentActionType.DELEGATE_PC.badgeLabel,
    )

    private val LAUNCHER_OR_AGENT_HOST_PACKAGES = setOf(
        "com.aistudio.jarvisvoice.kjrvsx",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.sec.android.app.launcher",
        "com.miui.home",
        "com.oppo.launcher",
        "com.oneplus.launcher",
    )

    fun isLikelyPassiveGoal(goal: String): Boolean {
        val clean = goal.trim()
        if (clean.isEmpty()) return true
        val startsPassive = PASSIVE_INSPECTION_PREFIX_REGEX.containsMatchIn(clean) ||
            PASSIVE_SCREEN_QUERY_REGEX.containsMatchIn(clean)
        if (!startsPassive) return false
        return !FOLLOWUP_ACTION_AFTER_OPEN_REGEX.containsMatchIn(clean) &&
            !Regex("""(?i)^check\b.+\band\s+(?:tap|click|open|search|type|play|send|scroll|turn)\b""").containsMatchIn(clean)
    }

    private fun followUpRequiresUiAction(followUpClause: String): Boolean {
        val clean = followUpClause.trim()
        if (clean.isEmpty()) return false
        val startsPassiveCheck = Regex("""(?i)^(?:check|verify|see|look\s+at|inspect|read)\b""").containsMatchIn(clean)
        val hasExplicitInteraction = Regex(
            """(?i)\b(?:tap|click|press|type|enter|write|play|send|post|buy|order|book|pay|scroll|swipe|delete|turn\s+(?:on|off)|enable|disable)\b""",
        ).containsMatchIn(clean)
        if (startsPassiveCheck && !hasExplicitInteraction) {
            return false
        }
        return FOLLOWUP_REQUIRING_TAP_OR_TYPE_REGEX.containsMatchIn(clean)
    }

    internal fun extractExpectedQueryPayload(goal: String, verifyGoal: String = ""): String? {
        val combined = goal.trim()
        if (combined.isEmpty()) return null

        val quotedType = EXPLICIT_QUOTED_TYPE_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()
        if (!quotedType.isNullOrBlank()) return quotedType

        // Avoid treating "Open YouTube and check search" as needing a search payload.
        if (!Regex("""(?i)\bcheck\s+search\b""").containsMatchIn(combined)) {
            val match = SEARCH_QUERY_EXTRACT_REGEX.find(combined)
            val candidate = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
                .replace(Regex("""^(?:the\s+|a\s+|an\s+)""", RegexOption.IGNORE_CASE), "")
                .trim()
            if (candidate.length >= 2 && candidate.lowercase(Locale.US) !in NON_QUERY_UI_NOUNS) {
                return candidate
            }
        }

        if (verifyGoal.isNotBlank()) {
            val verifyMatch = Regex(
                """(?i)\b(?:search\s+results?\s+for|typed|entered|showing)\s+["']?([^"',.;?!]{2,50}?)["']?(?:\s+(?:is|are|on|in)\b|$)""",
            ).find(verifyGoal)
            val candidate = verifyMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (candidate.length >= 2 && candidate.lowercase(Locale.US) !in NON_QUERY_UI_NOUNS) {
                return candidate
            }
        }
        return null
    }

    fun verifyBeforeDone(
        goal: String,
        verifyGoal: String,
        fastLaunchTargetApp: String?,
        obs: AgentObservationSnapshot,
        logs: List<AgentStepLogEntry>,
        executedUiActions: Int,
        requirePermissionBeforeSubmit: Boolean = false,
        sendApprovedByUser: Boolean = true,
        sendActionExecuted: Boolean = false,
        draftText: String = "",
        draftPrepared: Boolean = true,
    ): GoalVerificationResult {
        val cleanGoal = goal.trim()

        // 0. Enforce draft-first + permission-before-send invariant before EVER accepting DONE.
        if (draftText.isNotBlank() && !draftPrepared) {
            return GoalVerificationResult(
                approved = false,
                reason = "Draft content \"$draftText\" has not been typed/prepared in the target field yet.",
            )
        }
        if (requirePermissionBeforeSubmit) {
            if (!sendApprovedByUser) {
                return GoalVerificationResult(
                    approved = false,
                    reason = "User permission has not been granted yet before sending/submitting.",
                )
            }
            if (!sendActionExecuted) {
                return GoalVerificationResult(
                    approved = false,
                    reason = "Permission was granted, but the Send/Submit action has not been executed yet.",
                )
            }
        }

        // 1. Never accept DONE while blocked on loading splash, permission prompt, or unexpected login wall.
        when (obs.screenKind) {
            AgentScreenKind.EMPTY_SPLASH -> {
                return GoalVerificationResult(
                    approved = false,
                    reason = "Screen in ${obs.packageName.ifBlank { "current app" }} is still loading/blank. Wait for UI to inflate before finishing.",
                )
            }
            AgentScreenKind.PERMISSION_DIALOG -> {
                return GoalVerificationResult(
                    approved = false,
                    reason = "A system permission dialog is still blocking the screen. Use ask_user or handle it before finishing.",
                )
            }
            AgentScreenKind.LOGIN_WALL -> {
                val goalMentionsLogin = Regex("""(?i)\b(?:login|log\s*in|sign\s*in|account)\b""").containsMatchIn(cleanGoal)
                if (!goalMentionsLogin) {
                    return GoalVerificationResult(
                        approved = false,
                        reason = "A sign-in/login wall is blocking the screen. Use ask_user or explain the blocker instead of returning done.",
                    )
                }
            }
            else -> Unit
        }

        val expectedTargetApp = fastLaunchTargetApp?.trim()?.takeIf { it.isNotEmpty() }
            ?: AgentSafetyGuard.extractFastLaunchAppFromGoal(cleanGoal)

        // 2. Check if a requested target app was actually reached.
        if (!expectedTargetApp.isNullOrBlank() && obs.packageName.isNotBlank()) {
            val currentlyInTargetApp = UniversalVisionAgentEngine.packageRoughlyMatchesApp(obs.packageName, expectedTargetApp)
            val currentlyOnLauncherOrSelf = obs.packageName.lowercase(Locale.US) in LAUNCHER_OR_AGENT_HOST_PACKAGES
            if (!currentlyInTargetApp && currentlyOnLauncherOrSelf) {
                return GoalVerificationResult(
                    approved = false,
                    reason = "Target app \"$expectedTargetApp\" is not open yet (still on ${obs.packageName}).",
                )
            }
        }

        // 3. Enforce at least one executed UI/PC action for action-oriented goals.
        val passiveGoal = isLikelyPassiveGoal(cleanGoal)
        val hasActionVerb = MUTATING_OR_ACTION_VERBS_REGEX.containsMatchIn(cleanGoal)
        if (executedUiActions <= 0 && !passiveGoal && hasActionVerb) {
            return GoalVerificationResult(
                approved = false,
                reason = "Zero UI actions succeeded for \"$cleanGoal\". Perform the requested action before returning done.",
            )
        }

        // 4. Compound "Open App and <action>" check: ensure follow-up step ran after launching the app.
        val followUpClause = FOLLOWUP_ACTION_AFTER_OPEN_REGEX.find(cleanGoal)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (followUpClause.isNotEmpty() && followUpRequiresUiAction(followUpClause)) {
            val nonOpenUiSteps = logs.count { entry ->
                entry.actionLabel in EXECUTED_UI_ACTION_BADGES &&
                    entry.actionLabel != AgentActionType.OPEN_APP.badgeLabel &&
                    !entry.outcome.startsWith("Action failed", ignoreCase = true)
            }
            if (nonOpenUiSteps == 0) {
                return GoalVerificationResult(
                    approved = false,
                    reason = "App opened, but follow-up action \"$followUpClause\" has not been executed yet.",
                )
            }
        }

        // 5. Verify expected search/type payload appeared or was typed.
        val expectedQuery = extractExpectedQueryPayload(cleanGoal, verifyGoal)
        if (!expectedQuery.isNullOrBlank()) {
            val typedActionSucceeded = logs.any { entry ->
                entry.actionLabel == AgentActionType.TYPE_TEXT.badgeLabel &&
                    !entry.outcome.startsWith("Action failed", ignoreCase = true)
            }
            if (!typedActionSucceeded && !screenContainsQueryTokens(obs, expectedQuery)) {
                return GoalVerificationResult(
                    approved = false,
                    reason = "Expected text/search \"$expectedQuery\" was neither typed nor visible on screen yet.",
                )
            }
        }

        // 6. Confirm passive check goals targeting a named app are actually viewing that app.
        if (passiveGoal && !expectedTargetApp.isNullOrBlank() && obs.packageName.isNotBlank()) {
            if (!UniversalVisionAgentEngine.packageRoughlyMatchesApp(obs.packageName, expectedTargetApp)) {
                return GoalVerificationResult(
                    approved = false,
                    reason = "Goal requires checking \"$expectedTargetApp\", but current app is ${obs.packageName}.",
                )
            }
        }

        val note = verifyGoal.takeIf { it.isNotBlank() } ?: "Verified against active UI state (${obs.packageName.ifBlank { "screen" }})."
        return GoalVerificationResult(approved = true, reason = note)
    }

    private fun screenContainsQueryTokens(obs: AgentObservationSnapshot, query: String): Boolean {
        val tokens = query.lowercase(Locale.US)
            .split(Regex("""[\s,._\-]+"""))
            .filter { it.length >= 3 && it !in IGNORE_QUERY_STOPWORDS }
        if (tokens.isEmpty()) return false
        val combinedLabels = obs.nodes
            .filterNot { it.isPassword }
            .joinToString(" ") { it.label.lowercase(Locale.US) }
        return tokens.all { combinedLabels.contains(it) }
    }
}
