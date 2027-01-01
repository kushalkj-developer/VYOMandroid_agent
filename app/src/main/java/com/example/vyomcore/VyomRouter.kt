package com.example.vyomcore

import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * API-1 Router: fast JSON-only classifier with:
 * - Speed bypass via [VyomSpeedGate] (simple open-app & casual chat skip API-1 completely)
 * - In-memory route cache for instant repeat commands
 * - Timeout guard so a slow API-1 never hangs execution
 * - Pure-Kotlin JSON parser (works identically on Android and pure JVM unit tests)
 * - Live workflow stage emitter (wires straight to [AgentCursorController] on Android)
 * - Hard safety confirmation override for risky actions
 */
class VyomRouter(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val cacheEnabled: Boolean = true,
    private val onWorkflowStage: (badge: String, isAlert: Boolean) -> Unit = { _, _ -> },
    private val generateJson: suspend (systemPrompt: String, userMessage: String) -> String,
) {
    private val routeCache = ConcurrentHashMap<String, RouteDecision>()

    private val systemPrompt = """
        Decision-only router. NO analysis, NO explanation.
        Return ONLY JSON: {"route":"chat|device|research|agent","task":"short","needs_confirmation":false}
        device=ANY phone action, installed app open+task ("open YouTube and ...", "open X and Y", "X khol aur Y"), alarm ("X am pe alarm laga"), timer, call/message, setting. Never put app/YouTube/alarm tasks in chat or research!
        chat=normal talk/general Q&A only.
        research=deep info/compare/sources without launching an app.
        agent=multi-step screen automation/coding/scripts.
        needs_confirmation=true only for delete/send/pay/setting-change.
    """.trimIndent()

    suspend fun route(message: String): RouteDecision {
        val clean = message.trim()
        VyomSpeedGate.tryFastRoute(clean)?.let { fastDecision ->
            val badge = when (fastDecision.bypassReason) {
                RouterBypassReason.BUILTIN_SIMPLE_OPEN_APP -> "FAST → OPEN APP"
                RouterBypassReason.FAST_CHAT -> "FAST → CHAT"
                else -> "FAST"
            }
            onWorkflowStage(badge, false)
            return fastDecision
        }

        val cacheKey = clean.lowercase(Locale.US).replace(WHITESPACE, " ")
        if (cacheEnabled) {
            routeCache[cacheKey]?.let { cached ->
                val confirm = cached.needsConfirmation || isRiskyAction(clean)
                val resolved = cached.copy(needsConfirmation = confirm)
                onWorkflowStage(
                    if (confirm) "CACHE · CONFIRM" else "CACHE → ${resolved.route.projectSlot.badge}",
                    confirm,
                )
                return resolved
            }
        }

        onWorkflowStage("API-1 ROUTING", false)
        val raw = try {
            withTimeoutOrNull(timeoutMs) {
                generateJson(systemPrompt, clean)
            }
        } catch (_: Exception) {
            null
        }

        if (raw == null) {
            val forcedConfirm = isRiskyAction(clean)
            onWorkflowStage("API-1 FAIL → CHAT", true)
            return RouteDecision(
                route = VyomRoute.CHAT,
                task = clean.take(80),
                needsConfirmation = forcedConfirm,
                bypassedRouter = false,
                bypassReason = RouterBypassReason.NONE,
            )
        }

        val parsed = parseDecision(raw, fallbackTask = clean.take(80))
        val forcedConfirm = parsed.needsConfirmation || isRiskyAction(clean)
        val finalDecision = parsed.copy(
            needsConfirmation = forcedConfirm,
            bypassedRouter = false,
            bypassReason = RouterBypassReason.NONE,
        )
        if (cacheEnabled && isValidJsonObject(raw)) {
            if (routeCache.size >= MAX_CACHE_ENTRIES) routeCache.clear()
            routeCache[cacheKey] = finalDecision
        }
        onWorkflowStage(
            if (forcedConfirm) "CONFIRM REQUIRED" else "API-1 → ${finalDecision.route.projectSlot.badge}",
            forcedConfirm,
        )
        return finalDecision
    }

    fun clearCache() {
        routeCache.clear()
    }

    internal fun isValidJsonObject(raw: String): Boolean {
        val candidate = extractJsonObject(raw) ?: return false
        return ROUTE_FIELD_REGEX.containsMatchIn(candidate)
    }

    internal fun parseDecision(raw: String, fallbackTask: String): RouteDecision {
        val jsonText = extractJsonObject(raw)
            ?: return RouteDecision(
                route = VyomRoute.CHAT,
                task = fallbackTask,
                needsConfirmation = false,
            )
        val routeValue = ROUTE_FIELD_REGEX.find(jsonText)?.groupValues?.getOrNull(1)
        val taskValue = TASK_FIELD_REGEX.find(jsonText)?.groupValues?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", " ")
            ?.trim()
            ?.take(80)
            .orEmpty()
        val confirmRaw = CONFIRM_FIELD_REGEX.find(jsonText)?.groupValues?.getOrNull(1)
            ?.lowercase(Locale.US)
        val needsConfirm = confirmRaw == "true"

        return RouteDecision(
            route = VyomRoute.fromWire(routeValue),
            task = taskValue.ifBlank { fallbackTask },
            needsConfirmation = needsConfirm,
        )
    }

    internal fun extractJsonObject(raw: String): String? {
        val stripped = raw.trim()
            .replace(Regex("^```(?:json|JSON)?\\s*"), "")
            .replace(Regex("\\s*```$"), "")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        return stripped.substring(start, end + 1)
    }

    internal fun isRiskyAction(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        return RISKY_ACTION_REGEX.containsMatchIn(lower)
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3_500L
        private const val MAX_CACHE_ENTRIES = 128
        private val WHITESPACE = Regex("\\s+")
        private val ROUTE_FIELD_REGEX = Regex("\"route\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        private val TASK_FIELD_REGEX = Regex("\"task\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"", RegexOption.IGNORE_CASE)
        private val CONFIRM_FIELD_REGEX = Regex("\"needs_confirmation\"\\s*:\\s*\"?(true|false)\"?", RegexOption.IGNORE_CASE)

        private val RISKY_ACTION_REGEX = Regex(
            "\\b(delete|remove|erase|uninstall|send|payment|transfer|upi|pay)\\b" +
                "|\\b(hata\\s+de|hata\\s+do|bhej\\s+de|bhej\\s+do|message\\s+bhej|whatsapp\\s+bhej|change\\s+setting|setting\\s+badal|wifi\\s+off|bluetooth\\s+off|turn\\s+off|band\\s+kar)\\b" +
                "|\\brs\\.?\\s*\\d" +
                "|₹\\s*\\d",
            RegexOption.IGNORE_CASE,
        )
    }
}
