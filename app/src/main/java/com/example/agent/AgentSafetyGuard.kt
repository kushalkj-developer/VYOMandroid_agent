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

    private val OUTBOUND_MESSAGE_OR_EMAIL_REGEX = Regex(
        """(?i)\b(?:send\s+(?:an?\s+)?(?:email|e-mail|mail|message|msg|sms|text|whatsapp|dm|reply)|email\s+(?:to\s+)?[a-z0-9@._\-]+|mail\s+to\s+[a-z0-9@._\-]+|text\s+[a-z0-9]+\s+(?:saying|that|:)|whatsapp\s+(?:message\s+)?to\s+[a-z0-9]+|message\s+[a-z0-9]+\s+(?:saying|that|on\s+whatsapp|on\s+sms|:))\b""",
    )

    private val SEND_BUTTON_HINT_REGEX = Regex(
        """(?i)\b(?:send|email|mail|sms|whatsapp|reply|submit\s+message)\b""",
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
     * Classifies whether a planned agent step must pause for explicit user confirmation.
     * Combines the LLM's declared risk with deterministic keyword & PC-action checks so
     * safety never depends solely on the model.
     */
    fun classifyRisk(step: AgentPlannedStep): AgentRiskLevel {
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
            if (pcAct in DESTRUCTIVE_PC_ACTIONS) return AgentRiskLevel.HIGH_RISK
        }
        val combined = listOf(step.targetLabel, step.badge, step.text, step.reasoning)
            .joinToString(" ")
            .trim()
        return if (combined.isNotEmpty() && HIGH_RISK_PHRASE_REGEX.containsMatchIn(combined)) {
            AgentRiskLevel.HIGH_RISK
        } else {
            AgentRiskLevel.LOW
        }
    }

    fun isOutboundMessageOrEmailCommand(rawText: String): Boolean {
        val clean = rawText.trim()
        if (clean.isEmpty()) return false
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
                "Allow VYOM Agent to type \"${step.text.take(40)}\" in $appPart?"
            }
            else -> {
                val target = step.targetLabel.ifBlank { step.badge.ifBlank { "this action" } }
                val combined = "$target ${step.reasoning}"
                if (SEND_BUTTON_HINT_REGEX.containsMatchIn(combined)) {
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

    /**
     * Extracts and validates a single JSON action step from Gemini's raw response.
     * Supports raw JSON, markdown-fenced JSON, and leading/trailing prose.
     */
    fun parsePlannedStepJson(rawText: String): AgentPlannedStep? {
        val candidateJson = extractJsonObject(rawText) ?: return null
        return try {
            val obj = JSONObject(candidateJson)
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
                .trim()
                .take(180)
            val message = obj.optString("message")
                .ifBlank { obj.optString("answer") }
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
