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
        Tu VYOM ka fast router hai. Deep analysis mat kar, sirf sahi route chun.
        SIRF valid JSON return kar, koi extra text ya markdown nahi:
        {"route":"chat | device | research | agent","task":"short me kaam","needs_confirmation":true/false}
        Routes:
        - chat: normal baat-cheet ya simple sawal
        - device: phone ka kaam (app kholna + action, reminder, file dhundhna, setting)
        - research: deep research, comparison, sources ke saath jankari
        - agent: multi-step plan, code likhna, kai kaam ek saath
        needs_confirmation true sirf tab jab delete, send, payment, ya setting change ho.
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
        return RISKY_KEYWORDS.any { lower.contains(it) }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 2_500L
        private const val MAX_CACHE_ENTRIES = 128
        private val WHITESPACE = Regex("\\s+")
        private val ROUTE_FIELD_REGEX = Regex("\"route\"\\s*:\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        private val TASK_FIELD_REGEX = Regex("\"task\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"", RegexOption.IGNORE_CASE)
        private val CONFIRM_FIELD_REGEX = Regex("\"needs_confirmation\"\\s*:\\s*\"?(true|false)\"?", RegexOption.IGNORE_CASE)

        private val RISKY_KEYWORDS = listOf(
            "delete", "hata de", "hata do", "remove", "erase", "uninstall",
            "send", "bhej de", "bhej do", "message bhej", "whatsapp bhej",
            "pay ", "pay\t", "payment", "transfer", "upi", "rs ",
            "change setting", "setting badal", "wifi off", "bluetooth off", "turn off", "band kar",
        )
    }
}
