package com.example.vyomcore

import java.util.Locale

/**
 * 5 dedicated Google AI Studio / Gemini API project slots for VYOM.
 * Each slot uses its own separate project key stored encrypted on-device.
 */
enum class VyomApiProjectSlot(
    val slotId: String,
    val badge: String,
    val title: String,
    val roleSummary: String,
    val envVarName: String,
    val defaultModelHint: String,
) {
    ROUTER(
        slotId = "api_1_router",
        badge = "API-1",
        title = "Router Project",
        roleSummary = "Fast JSON routing (chat | device | research | agent). Simple built-in prompts skip this.",
        envVarName = "VYOM_API_1_ROUTER",
        defaultModelHint = "gemini-3.5-flash-lite",
    ),
    DEVICE(
        slotId = "api_2_device",
        badge = "API-2",
        title = "Device Project",
        roleSummary = "Phone kaam step-by-step: app actions, reminders, files dhundhna, settings.",
        envVarName = "VYOM_API_2_DEVICE",
        defaultModelHint = "gemini-3.5-flash-lite",
    ),
    RESEARCH(
        slotId = "api_3_research",
        badge = "API-3",
        title = "Research Project",
        roleSummary = "Deep research, comparison aur sources ke saath jawab.",
        envVarName = "VYOM_API_3_RESEARCH",
        defaultModelHint = "Flash model",
    ),
    CHAT(
        slotId = "api_4_chat",
        badge = "API-4",
        title = "Chat Project",
        roleSummary = "Fast normal baat-cheet aur simple sawal-jawab.",
        envVarName = "VYOM_API_4_CHAT",
        defaultModelHint = "gemini-3.5-flash-lite",
    ),
    AGENT(
        slotId = "api_5_agent",
        badge = "API-5",
        title = "Agent Project",
        roleSummary = "Bhaari multi-step kaam: plan banana, code likhna, kai kaam ek saath.",
        envVarName = "VYOM_API_5_AGENT",
        defaultModelHint = "Flash model",
    );

    val modelStorageKey: String
        get() = "vyom_slot_model_$slotId"
}

enum class VyomRoute(val wireName: String, val projectSlot: VyomApiProjectSlot) {
    CHAT("chat", VyomApiProjectSlot.CHAT),
    DEVICE("device", VyomApiProjectSlot.DEVICE),
    RESEARCH("research", VyomApiProjectSlot.RESEARCH),
    AGENT("agent", VyomApiProjectSlot.AGENT);

    val isReadOnlyFallbackEligible: Boolean
        get() = this == CHAT || this == RESEARCH

    companion object {
        fun fromWire(value: String?): VyomRoute =
            entries.firstOrNull { it.wireName == value?.trim()?.lowercase(Locale.US) } ?: CHAT
    }
}

enum class RouterBypassReason {
    NONE,
    EMPTY_INPUT,
    BUILTIN_SIMPLE_OPEN_APP,
    FAST_CHAT,
}

data class RouteDecision(
    val route: VyomRoute,
    val task: String,
    val needsConfirmation: Boolean,
    val bypassedRouter: Boolean = false,
    val bypassReason: RouterBypassReason = RouterBypassReason.NONE,
)

data class VyomReply(
    val shortText: String,
    val voiceLine: String,
    val fullDetail: String = "",
)
