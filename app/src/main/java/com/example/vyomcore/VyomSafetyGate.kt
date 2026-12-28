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

    private val RISKY_PATTERNS: List<Pair<List<String>, String>> = listOf(
        listOf("delete", "hata de", "hata do", "remove", "erase", "uninstall") to
            "Delete/remove action requires your confirmation first.",
        listOf("send", "bhej de", "bhej do", "message bhej", "whatsapp bhej", "email bhej") to
            "Sending a message or email requires your confirmation first.",
        listOf("pay ", "pay\t", "payment", "transfer", "upi", "rs ") to
            "Payment or money transfer requires your confirmation first.",
        listOf("change setting", "setting badal", "wifi off", "bluetooth off", "turn off", "band kar", "hotspot off") to
            "Changing a device setting requires your confirmation first.",
    )

    fun evaluate(userMessage: String, routerNeedsConfirmation: Boolean): SafetyCheckResult {
        val lower = userMessage.lowercase(Locale.US)
        for ((keywords, reason) in RISKY_PATTERNS) {
            if (keywords.any { lower.contains(it) }) {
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
