package com.example.agent

import org.json.JSONObject
import java.util.Locale

/**
 * Safety gatekeeper, stuck-screen signature builder, and strict LLM JSON parser
 * for the Universal Vision Agent.
 */
object AgentSafetyGuard {

    private val HIGH_RISK_KEYWORDS = listOf(
        "pay",
        "payment",
        "buy",
        "buy now",
        "purchase",
        "checkout",
        "check out",
        "place order",
        "confirm order",
        "book now",
        "transfer",
        "upi",
        "send money",
        "send",
        "delete",
        "remove",
        "uninstall",
        "factory reset",
        "reset",
        "clear all",
        "wipe",
        "format",
        "deactivate",
        "unsubscribe",
        "cancel subscription",
        "submit payment",
        "authorize",
        "approve",
        "post",
        "publish",
        "call",
        "bhej",
        "bhejo",
        "bhej do",
        "pay karo",
        "payment karo",
        "order karo",
        "confirm karo",
        "delete karo",
        "hatao",
        "hata do",
        "post karo",
        "call karo",
        "transfer karo",
        "recharge karo",
        "upi pay",
    )

    private val DESTRUCTIVE_PC_ACTIONS = setOf(
        "lock_pc",
        "sleep",
        "shutdown",
        "restart",
        "close_app",
    )

    private val HIGH_RISK_PHRASE_REGEX = Regex(
        "\\b(" + HIGH_RISK_KEYWORDS.joinToString("|") { Regex.escape(it) } + ")\\b",
        RegexOption.IGNORE_CASE,
    )

    private val HARD_DESTRUCTIVE_OR_PAYMENT_REGEX = Regex(
        """(?i)\b(?:pay|payment|pay\s*karo|payment\s*karo|upi\s*pay|buy\s+now|place\s+order|confirm\s+order|order\s*karo|checkout|check\s*out|submit\s+payment|send\s+money|transfer|transfer\s*karo|delete|delete\s*karo|uninstall|factory\s+reset|wipe|format|bhej|bhejo|bhej\s+do|confirm\s+karo)\b""",
    )

    private val CREDENTIAL_OR_SECRET_REGEX = Regex(
        """(?i)\b(?:password|passcode|otp|cvv|pin|upi\s*pin)\b""",
    )

    private val SEARCH_FIELD_HINT_REGEX = Regex(
        """(?i)\b(?:search|query|filter|find|omnibox|address[\s_]*bar|url[\s_]*bar|lookup)\b""",
    )

    private val COMPOSING_OR_COMMIT_HINT_REGEX = Regex(
        """(?i)\b(?:send\s*(?:now|message|email|mail|money)|compose|recipient|reply|message[\s_]*box|chat[\s_]*input|email[\s_]*body|pay|payment|amount|upi|pin|otp|password|transfer|delete|remove|uninstall|checkout|place\s*order|confirm\s*order|bhej|post\s*karo)\b""",
    )

    private val READONLY_CALL_TAB_REGEX = Regex(
        """(?i)\b(?:call\s+history|call\s+log|call\s+logs|missed\s+calls?|recent\s+calls?|blocked\s+calls?)\b""",
    )

    private val OUTBOUND_COMMS_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.google.android.gm",
        "com.microsoft.office.outlook",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "org.telegram.messenger",
        "com.Slack",
        "com.discord",
        "com.instagram.android",
        "com.twitter.android",
    )

    private val OUTBOUND_MESSAGE_OR_EMAIL_REGEX = Regex(
        """(?i)\b(?:send\s+(?:an?\s+)?(?:email|e-mail|mail|message|msg|sms|text|whatsapp|dm|reply)|email\s+(?:to\s+)?[a-z0-9@._\-]+|mail\s+to\s+[a-z0-9@._\-]+|text\s+[a-z0-9]+\s+(?:saying|that|:)|whatsapp\s+(?:message\s+)?to\s+[a-z0-9]+|message\s+[a-z0-9]+\s+(?:saying|that|on\s+whatsapp|on\s+sms|:)|(?:msg|message|mail|email|whatsapp)\s+(?:bhej|bhejo|bhej\s+do|kar|karo)|[a-z0-9]+\s+ko\s+(?:msg|message|mail|email|whatsapp)\s+(?:bhej|bhejo|bhej\s+do|kar|karo))\b""",
    )

    private val SEND_BUTTON_HINT_REGEX = Regex(
        """(?i)\b(?:send|email|mail|sms|whatsapp|reply|submit\s+message|bhej|bhejo|bhej\s+do)\b""",
    )

    private val MARKDOWN_FENCE_REGEX = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

    /**
     * Checks whether a package belongs to the user's blocked sensitive app set
     * (banking, UPI, authenticators, system security settings).
     */
    fun isPackageBlocked(
        packageName: String,
        blockedPackages: Set<String>,
    ): Boolean {
        val pkg = packageName.trim().lowercase(Locale.US)
        if (pkg.isEmpty()) return false
        return blockedPackages.any { blocked ->
            val clean = blocked.trim().lowercase(Locale.US)
            clean.isNotEmpty() && (pkg == clean || pkg.startsWith("$clean."))
        }
    }

    /**
     * Backward-compatible 1-arg overload for callers/tests without snapshot context.
     */
    fun classifyRisk(step: AgentPlannedStep): AgentRiskLevel =
        classifyRisk(step = step, activePackage = "", obs = null)

    /**
     * Context-aware safety classifier. Evaluates actual UI target metadata (`targetLabel`,
     * matched accessibility node `label`/`resourceId`, `badge`, package context) instead of
     * model narration (`step.reasoning`) or benign search queries, preventing false pauses
     * on searches while enforcing confirmation on commits, payments, deletes, and outbound sends.
     */
    fun classifyRisk(
        step: AgentPlannedStep,
        activePackage: String = "",
        obs: AgentObservationSnapshot? = null,
    ): AgentRiskLevel {
        if (step.declaredRisk == AgentRiskLevel.HIGH_RISK) {
            return AgentRiskLevel.HIGH_RISK
        }
        if (step.action == AgentActionType.DONE ||
            step.action == AgentActionType.FAIL ||
            step.action == AgentActionType.ASK_USER ||
            step.action == AgentActionType.WAIT ||
            step.action == AgentActionType.SCROLL ||
            step.action == AgentActionType.GLOBAL_NAV ||
            step.action == AgentActionType.OPEN_APP
        ) {
            return AgentRiskLevel.LOW
        }
        if (step.action == AgentActionType.DELEGATE_PC) {
            val pcAct = step.pcAction.trim().lowercase(Locale.US)
            return if (pcAct in DESTRUCTIVE_PC_ACTIONS) AgentRiskLevel.HIGH_RISK else AgentRiskLevel.LOW
        }

        val matchedNode = resolveMatchedNode(step, obs)
        val rawResTail = matchedNode?.resourceId
            ?.substringAfterLast('/')
            ?.replace(Regex("""([a-z])([A-Z])"""), "$1 $2")
            ?.replace(Regex("""[_.\-]+"""), " ")
            ?.trim()
            .orEmpty()

        val targetSurface = listOf(
            step.targetLabel,
            matchedNode?.label.orEmpty(),
            rawResTail,
            step.badge,
        ).filter { it.isNotBlank() }.joinToString(" ").trim()

        val isSearchContext = (matchedNode?.nearSearchIcon == true || SEARCH_FIELD_HINT_REGEX.containsMatchIn(targetSurface)) &&
            !COMPOSING_OR_COMMIT_HINT_REGEX.containsMatchIn(targetSurface)

        if (step.action == AgentActionType.TYPE_TEXT) {
            if (matchedNode?.isPassword == true) return AgentRiskLevel.HIGH_RISK
            // Typing into a search bar (e.g. "how to send email" or "best buy") is always safe.
            if (isSearchContext) return AgentRiskLevel.LOW
            if (CREDENTIAL_OR_SECRET_REGEX.containsMatchIn(targetSurface)) return AgentRiskLevel.HIGH_RISK
            if (step.submit && isOutboundCommsPackage(activePackage)) return AgentRiskLevel.HIGH_RISK
            if (targetSurface.isNotEmpty() && COMPOSING_OR_COMMIT_HINT_REGEX.containsMatchIn(targetSurface) && step.submit) {
                return AgentRiskLevel.HIGH_RISK
            }
            if (HARD_DESTRUCTIVE_OR_PAYMENT_REGEX.containsMatchIn(targetSurface)) {
                return AgentRiskLevel.HIGH_RISK
            }
            return AgentRiskLevel.LOW
        }

        // Tap / Double-tap / Long-press: check actual target UI element surface (NOT step.reasoning).
        if (targetSurface.isEmpty()) return AgentRiskLevel.LOW
        if (isSearchContext && !HARD_DESTRUCTIVE_OR_PAYMENT_REGEX.containsMatchIn(targetSurface)) {
            return AgentRiskLevel.LOW
        }
        val sanitizedForCallTab = if (READONLY_CALL_TAB_REGEX.containsMatchIn(targetSurface)) {
            READONLY_CALL_TAB_REGEX.replace(targetSurface, " ")
        } else {
            targetSurface
        }
        return if (sanitizedForCallTab.isNotBlank() && HIGH_RISK_PHRASE_REGEX.containsMatchIn(sanitizedForCallTab)) {
            AgentRiskLevel.HIGH_RISK
        } else {
            AgentRiskLevel.LOW
        }
    }

    private fun resolveMatchedNode(step: AgentPlannedStep, obs: AgentObservationSnapshot?): AgentObservationNode? {
        val nodes = obs?.nodes ?: return null
        if (step.nodeId.isNotBlank()) {
            nodes.firstOrNull { it.id == step.nodeId }?.let { return it }
        }
        if (step.targetLabel.isNotBlank()) {
            nodes.firstOrNull { it.label.equals(step.targetLabel, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun isSearchOrLookupFieldStep(step: AgentPlannedStep, obs: AgentObservationSnapshot?): Boolean {
        val matchedNode = resolveMatchedNode(step, obs)
        val rawResTail = matchedNode?.resourceId
            ?.substringAfterLast('/')
            ?.replace(Regex("""([a-z])([A-Z])"""), "$1 $2")
            ?.replace(Regex("""[_.\-]+"""), " ")
            ?.trim()
            .orEmpty()
        val surface = listOf(step.targetLabel, matchedNode?.label.orEmpty(), rawResTail, step.badge)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return matchedNode?.nearSearchIcon == true ||
            SEARCH_FIELD_HINT_REGEX.containsMatchIn(surface)
    }

    fun isLikelySendOrSubmitAction(step: AgentPlannedStep, obs: AgentObservationSnapshot?): Boolean {
        if (step.declaredRisk == AgentRiskLevel.HIGH_RISK) return true
        if (step.action == AgentActionType.TYPE_TEXT) {
            return step.submit && !isSearchOrLookupFieldStep(step, obs)
        }
        if (step.action !in setOf(AgentActionType.TAP_NODE, AgentActionType.TAP_XY, AgentActionType.DOUBLE_TAP_XY)) {
            return false
        }
        val matchedNode = resolveMatchedNode(step, obs)
        val rawResTail = matchedNode?.resourceId
            ?.substringAfterLast('/')
            ?.replace(Regex("""([a-z])([A-Z])"""), "$1 $2")
            ?.replace(Regex("""[_.\-]+"""), " ")
            ?.trim()
            .orEmpty()
        val surface = listOf(step.targetLabel, matchedNode?.label.orEmpty(), rawResTail, step.badge)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (surface.isEmpty()) return false
        if (isSearchOrLookupFieldStep(step, obs) && !HARD_DESTRUCTIVE_OR_PAYMENT_REGEX.containsMatchIn(surface)) {
            return false
        }
        val submitRegex = Regex(
            """(?i)\b(?:send|submit|post|publish|confirm|place\s*order|pay|checkout|transfer|delete|reply|forward|bhej|bhejo|bhej\s+do|enviar|envoyer|senden)\b""",
        )
        return submitRegex.containsMatchIn(surface) || HIGH_RISK_PHRASE_REGEX.containsMatchIn(surface)
    }

    /**
     * General app-agnostic check verifying whether [expectedTarget] is visibly displayed on screen
     * in a non-search header, conversation title, recipient chip, or profile/view label
     * (ignoring editable compose/search inputs where typed query text would otherwise self-match).
     */
    fun isTargetVerifiedOnScreen(obs: AgentObservationSnapshot, expectedTarget: String): Boolean {
        val cleanTarget = expectedTarget.trim().lowercase(Locale.US)
        if (cleanTarget.isEmpty()) return true
        val tokens = cleanTarget
            .split(Regex("""[\s,._\-]+"""))
            .filter { it.length >= 2 }
            .ifEmpty { listOf(cleanTarget) }

        val verificationNodes = obs.nodes.filter { node ->
            if (node.isPassword || node.label.isBlank()) return@filter false
            val resLower = node.resourceId.lowercase(Locale.US)
            val isSearchField = node.nearSearchIcon || SEARCH_FIELD_HINT_REGEX.containsMatchIn(resLower)
            if (isSearchField) return@filter false
            val isRecipientOrHeaderEditable = node.editable && (
                resLower.contains("recipient") ||
                    resLower.contains("chip") ||
                    resLower.contains("contact") ||
                    resLower.contains("title") ||
                    resLower.contains("header") ||
                    resLower.contains("to_")
                )
            !node.editable || isRecipientOrHeaderEditable
        }
        if (verificationNodes.isEmpty()) return false

        // Prefer single node match (e.g. chat/header/profile title or recipient chip), falling back to combined screen headers.
        if (verificationNodes.any { node ->
                val lbl = node.label.lowercase(Locale.US)
                lbl.contains(cleanTarget) || tokens.all { tok -> lbl.contains(tok) }
            }
        ) {
            return true
        }
        val combinedDisplay = verificationNodes.joinToString(" ") { it.label.lowercase(Locale.US) }
        return tokens.all { tok -> combinedDisplay.contains(tok) }
    }

    private fun isOutboundCommsPackage(packageName: String): Boolean {
        val clean = packageName.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return false
        return OUTBOUND_COMMS_PACKAGES.any { pkg ->
            val p = pkg.lowercase(Locale.US)
            clean == p || clean.startsWith("$p.")
        }
    }

    fun isOutboundMessageOrEmailCommand(rawText: String): Boolean {
        val clean = rawText.trim()
        if (clean.isEmpty()) return false
        if (Regex("""(?i)^(?:how|what|why|when|where|can\s+you\s+explain|search(?:\s+for)?)\b""").containsMatchIn(clean)) {
            return false
        }
        return OUTBOUND_MESSAGE_OR_EMAIL_REGEX.containsMatchIn(clean)
    }

    fun buildSendVerificationPrompt(rawCommand: String): String {
        val clean = rawCommand.trim().take(140)
        return "Please verify before sending: \"$clean\". Can I send?"
    }

    fun buildConfirmationPrompt(step: AgentPlannedStep, activePackage: String): String {
        val appPart = activePackage.substringAfterLast('.').replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
        }.ifBlank { "this screen" }
        return when (step.action) {
            AgentActionType.DELEGATE_PC -> {
                "Allow VYOM Agent to run PC command \"${step.pcAction.ifBlank { "action" }}\"? ${step.reasoning.take(90)}"
            }
            AgentActionType.TYPE_TEXT -> {
                val target = step.targetLabel.ifBlank { appPart }
                if (step.submit) {
                    "Please verify before submitting \"${step.text.take(40)}\" in $target. Can I send?"
                } else {
                    "Allow VYOM Agent to type \"${step.text.take(40)}\" in $appPart?"
                }
            }
            else -> {
                val target = step.targetLabel.ifBlank { step.badge.ifBlank { "this action" } }
                if (SEND_BUTTON_HINT_REGEX.containsMatchIn(target)) {
                    "Please verify before sending \"$target\" in $appPart. Can I send?"
                } else {
                    "Safety pause: confirm \"$target\" on $appPart?"
                }
            }
        }.trim()
    }

    /**
     * Produces a compact deterministic fingerprint of the current UI tree so the engine
     * can detect when an action left the screen unchanged and trigger self-recovery.
     */
    fun buildUiSignature(packageName: String, nodes: List<AgentObservationNode>): String {
        val keyNodes = nodes.take(36).joinToString("|") { n ->
            val lbl = n.label.take(24)
            val id = n.resourceId.substringAfterLast('/').take(16)
            "${lbl}#${id}@${n.centerX / 20},${n.centerY / 20}:${if (n.editable) 'E' else if (n.clickable) 'C' else 'T'}"
        }
        return "${packageName.lowercase(Locale.US)}::$keyNodes"
    }

    private val FAST_OPEN_APP_REGEX = Regex(
        """(?i)^(?:open|launch|go\s+to|start)\s+([a-z0-9 .+\-'":/]{2,54}?)(?:\s*,\s*|\s+(?:and|aur|phir|fir)\s+(?:then\s+)?(?:locate|find|tap|click|type|search|ask|check|play|scroll|draft|open|press|go|look|read|compare|do|perform|complete|handle|manage|view|browse|update|change|remove|edit|reply|dm|text|send|message|post|watch|listen|set|enable|disable|turn|download|install|order|book|buy|call|navigate|show|write|create|add|delete|clear|like|subscribe|follow|comment|share|filter|sort|run|copy|paste|save|upload|skip|pause|resume|switch|select|choose|pick|tell|chat|prompt|generate|translate|summarize|close|swipe|toggle|mute|unmute)|$)""",
    )

    private val VISUAL_GOAL_HINT_REGEX = Regex(
        """(?i)\b(image|photo|picture|screenshot|color|icon|chart|graph|map|video|thumbnail|visual|design|layout|look\s+at|what\s+does\s+it\s+show|describe)\b""",
    )

    /**
     * Extracts a leading app name from structured goals such as
     * "Open YouTube, tap the search bar, type ..." so the engine can launch it
     * immediately without spending a full LLM round-trip on Step 1.
     */
    fun extractFastLaunchAppFromGoal(goal: String): String? {
        val clean = com.example.hub.VyomCommandRegistry.stripMobileTargetPhrasesFromSentence(goal.trim())
        if (clean.isEmpty()) return null
        val rawCandidate = FAST_OPEN_APP_REGEX.find(clean)?.groupValues?.getOrNull(1)
            ?: AgenticTaskPlanner.splitCompoundClauses(clean).firstOrNull()?.takeIf {
                Regex("""(?i)^(?:open|launch|go\s+to|start)\s+.+$""").matches(it.trim())
            }
            ?: return null
        var candidate = com.example.hub.VyomCommandRegistry.cleanAppQuery(rawCandidate)
        val domainStripped = candidate
            .replace(Regex("(?i)^https?://"), "")
            .replace(Regex("(?i)^(?:www\\.|m\\.)"), "")
            .trimEnd('/')
        candidate = when (domainStripped.lowercase(Locale.US)) {
            "youtube.com", "youtu.be", "yt", "youtube" -> "YouTube"
            "instagram.com", "ig" -> "Instagram"
            "spotify.com", "open.spotify.com" -> "Spotify"
            "whatsapp.com", "web.whatsapp.com" -> "WhatsApp"
            "chatgpt.com", "chat.openai.com" -> "ChatGPT"
            "gemini.google.com" -> "Gemini"
            "x.com", "twitter.com" -> "X"
            else -> candidate
        }
        if (candidate.length < 2) return null
        val lower = candidate.lowercase(Locale.US)
        if (lower in setOf("the app", "this app", "it", "settings search", "search", "menu", "tab", "link", "chat")) {
            return null
        }
        return candidate
    }

    /**
     * Returns true when a goal explicitly references visual elements that benefit
     * from attaching a screenshot even when the accessibility tree is well populated.
     */
    fun goalNeedsVision(goal: String): Boolean {
        return VISUAL_GOAL_HINT_REGEX.containsMatchIn(goal)
    }

    /**
     * Extracts and validates 1 to [maxActions] JSON action steps from Gemini's raw response.
     * Supports both a single action object (`{"action":...}`) and batched operator plans
     * (`{"actions":[{...},{...}]}`) for fast multi-step execution.
     */
    fun parsePlannedStepsJson(rawText: String, maxActions: Int = 3): List<AgentPlannedStep> {
        val candidateJson = extractJsonObject(rawText) ?: return emptyList()
        return try {
            val obj = JSONObject(candidateJson)
            val actionsArray = obj.optJSONArray("actions")
            if (actionsArray != null && actionsArray.length() > 0) {
                val topReasoning = obj.optString("reasoning").ifBlank { obj.optString("thought") }.trim().take(180)
                val topMessage = obj.optString("message").ifBlank { obj.optString("answer") }.trim().take(280)
                val parsed = mutableListOf<AgentPlannedStep>()
                val limit = maxActions.coerceIn(1, 4)
                for (i in 0 until minOf(actionsArray.length(), limit)) {
                    val item = actionsArray.optJSONObject(i) ?: continue
                    val step = parseStepObject(item, fallbackReasoning = topReasoning, fallbackMessage = topMessage)
                    if (step != null) {
                        parsed += step
                    }
                }
                parsed
            } else {
                listOfNotNull(parseStepObject(obj))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Extracts and validates a single JSON action step from Gemini's raw response.
     * Supports raw JSON, markdown-fenced JSON, and leading/trailing prose.
     */
    fun parsePlannedStepJson(rawText: String): AgentPlannedStep? {
        return parsePlannedStepsJson(rawText, maxActions = 1).firstOrNull()
    }

    private fun parseStepObject(
        obj: JSONObject,
        fallbackReasoning: String = "",
        fallbackMessage: String = "",
    ): AgentPlannedStep? {
        return try {
            val rawAction = obj.optString("action").ifBlank { obj.optString("type") }
            val action = AgentActionType.fromWireName(rawAction) ?: return null

            val normX = parseNormalizedCoord(obj, "x")
            val normY = parseNormalizedCoord(obj, "y")
            val riskRaw = obj.optString("risk").ifBlank { obj.optString("risk_level") }.lowercase(Locale.US)
            val declaredRisk = if (riskRaw.contains("high") || obj.optBoolean("high_risk", false)) {
                AgentRiskLevel.HIGH_RISK
            } else {
                AgentRiskLevel.LOW
            }
            val pcParamsObj = obj.optJSONObject("pc_params")
            val pcParamsJson = when {
                pcParamsObj != null -> pcParamsObj.toString()
                obj.has("pc_params") -> obj.optString("pc_params").ifBlank { "{}" }
                else -> "{}"
            }
            val waitMs = obj.optLong("wait_ms", 700L).coerceIn(200L, 4000L)
            val targetLabel = obj.optString("target_label")
                .ifBlank { obj.optString("target") }
                .ifBlank { obj.optString("label") }
                .trim()
            val badge = obj.optString("badge")
                .ifBlank { action.badgeLabel }
                .uppercase(Locale.US)
                .take(20)
            val reasoning = obj.optString("reasoning")
                .ifBlank { obj.optString("thought") }
                .ifBlank { fallbackReasoning }
                .trim()
                .take(180)
            val message = obj.optString("message")
                .ifBlank { obj.optString("answer") }
                .ifBlank { fallbackMessage }
                .ifBlank { reasoning }
                .trim()
                .take(280)

            AgentPlannedStep(
                action = action,
                targetLabel = targetLabel,
                nodeId = obj.optString("node_id").trim(),
                normalizedX = normX,
                normalizedY = normY,
                text = obj.optString("text"),
                appendText = obj.optBoolean("append", false),
                submit = obj.optBoolean("submit", false) || obj.optBoolean("press_enter", false),
                direction = obj.optString("direction", "DOWN").uppercase(Locale.US).ifBlank { "DOWN" },
                navTarget = obj.optString("nav_target")
                    .ifBlank { obj.optString("nav") }
                    .ifBlank { "BACK" }
                    .uppercase(Locale.US),
                appName = obj.optString("app")
                    .ifBlank { obj.optString("app_name") }
                    .trim(),
                waitMs = waitMs,
                pcAction = obj.optString("pc_action").trim(),
                pcParamsJson = pcParamsJson,
                reasoning = reasoning,
                badge = badge,
                messageToUser = message,
                declaredRisk = declaredRisk,
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses a natural-language voice/text utterance to detect explicit autonomous agent
     * mission requests, returning the cleaned goal text or null if not an agent trigger.
     */
    fun extractAgentGoalFromUtterance(rawQuery: String): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null
        val patterns = listOf(
            Regex("""^(?:hey\s+vyom[,\s]+)?(?:run|start|launch)\s+(?:the\s+)?(?:vision\s+)?agent(?:\s+to|\s+for)?\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:hey\s+vyom[,\s]+)?agent\s+(?:mode|mission|goal)?[:\s]+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:hey\s+vyom[,\s]+)?autonomously\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:hey\s+vyom[,\s]+)?do\s+this\s+(?:for\s+me|autonomously)[:\s]+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:hey\s+vyom[,\s]+)?handle\s+(?:this|my\s+screen)\s+and\s+(.+)$""", RegexOption.IGNORE_CASE),
        )
        for (regex in patterns) {
            val match = regex.find(trimmed)
            val goal = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (goal.length >= 4) return goal
        }
        return null
    }

    fun isAgentCancelCommand(rawQuery: String): Boolean {
        val norm = rawQuery.trim().lowercase(Locale.US).replace(Regex("""[^\w\s]"""), "")
        return norm in setOf(
            "stop agent",
            "cancel agent",
            "abort agent",
            "halt agent",
            "stop mission",
            "cancel mission",
            "abort mission",
            "stop autonomous",
        )
    }

    private fun extractJsonObject(rawText: String): String? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        val fenced = MARKDOWN_FENCE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        val source = fenced?.takeIf { it.isNotEmpty() } ?: trimmed
        val firstBrace = source.indexOf('{')
        if (firstBrace < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in firstBrace until source.length) {
            val c = source[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) {
                        return source.substring(firstBrace, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun parseNormalizedCoord(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.optDouble(key, Double.NaN)
        if (raw.isNaN()) return null
        // Allow either 0..1 floats or 0..1000 integers cleanly.
        val normalized = if (raw in 0.0..1.0 && obj.optString(key).contains('.')) {
            (raw * 1000.0).toInt()
        } else {
            raw.toInt()
        }
        return if (normalized in 0..1000) normalized else null
    }
}
