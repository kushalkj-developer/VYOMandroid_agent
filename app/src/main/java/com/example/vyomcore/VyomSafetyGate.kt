package com.example.vyomcore

import java.util.Locale

data class SafetyCheckResult(
    val requiresConfirmation: Boolean,
    val reason: String = "",
)

/**
 * Hard deterministic safety gate for VYOM:
 * - Read / search / open-app actions are allowed directly.
 * - Delete, send, payment, transfer, uninstall, and setting changes REQUIRE explicit user confirmation.
 */
object VyomSafetyGate {

    private val RISKY_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("\\b(delete|remove|erase|uninstall|hata\\s+de|hata\\s+do)\\b", RegexOption.IGNORE_CASE) to
            "Delete/remove action requires your confirmation first.",
        Regex("\\b(send|bhej\\s+de|bhej\\s+do|message\\s+bhej|whatsapp\\s+bhej|email\\s+bhej)\\b", RegexOption.IGNORE_CASE) to
            "Sending a message or email requires your confirmation first.",
        Regex("\\b(pay|payment|transfer|upi)\\b|\\brs\\.?\\s*\\d|₹\\s*\\d", RegexOption.IGNORE_CASE) to
            "Payment or money transfer requires your confirmation first.",
        Regex("\\b(change\\s+setting|setting\\s+badal|wifi\\s+off|bluetooth\\s+off|turn\\s+off|band\\s+kar|hotspot\\s+off)\\b", RegexOption.IGNORE_CASE) to
            "Changing a device setting requires your confirmation first.",
    )

    fun evaluate(userMessage: String, routerNeedsConfirmation: Boolean): SafetyCheckResult {
        val lower = userMessage.lowercase(Locale.US)
        for ((pattern, reason) in RISKY_PATTERNS) {
            if (pattern.containsMatchIn(lower)) {
                return SafetyCheckResult(requiresConfirmation = true, reason = reason)
            }
        }
        if (routerNeedsConfirmation) {
            return SafetyCheckResult(
                requiresConfirmation = true,
                reason = "This action modifies data or device state and needs your confirmation.",
            )
        }
        return SafetyCheckResult(requiresConfirmation = false)
    }
}
