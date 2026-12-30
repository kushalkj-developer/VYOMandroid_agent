package com.example.vyomcore

import android.content.SharedPreferences
import java.util.Locale

enum class BehaviorPersonaPreset(
    val label: String,
    val shortBadge: String,
    val description: String,
    val promptDirective: String,
) {
    LOYAL_HINGLISH_FRIEND(
        label = "Loyal JARVIS + Hinglish Friend",
        shortBadge = "FRIEND",
        description = "Warm, loyal friend vibe across Hindi, Hinglish, and English without sounding robotic.",
        promptDirective = "Act like the user's loyal, trusted friend-like personal AI companion (not a cold corporate bot). Blend warmth, capability, and natural conversational flow.",
    ),
    STRICT_OBEDIENT(
        label = "Strict Obedient Executor",
        shortBadge = "STRICT",
        description = "Direct, obedient task execution with zero excuses, zero sarcasm, and zero lectures.",
        promptDirective = "Be strictly obedient, respectful, and execution-focused. Carry out valid user requests immediately with zero excuses, zero backtalk, zero sarcasm, and zero unsolicited lectures.",
    ),
    CONCISE_EXECUTIVE(
        label = "Concise Executive Pro",
        shortBadge = "PRO",
        description = "Crisp, structured, high-clarity professional operator style.",
        promptDirective = "Respond like a sharp, calm executive chief-of-staff: structured, factual, efficient, and courteous.",
    ),
    PLAYFUL_WITTY(
        label = "Playful Witty Companion",
        shortBadge = "WITTY",
        description = "Light banter and playful charm while still completing every task reliably.",
        promptDirective = "Bring light humor, clever wit, and upbeat energy — but ALWAYS execute the user's requested app, alarm, or device task without mocking or refusing.",
    ),
    TECHNICAL_SPECIALIST(
        label = "Technical Specialist",
        shortBadge = "TECH",
        description = "Engineering-grade precision with structured steps and clean technical answers.",
        promptDirective = "Respond with clear engineering precision, accurate terminology, and well-formatted technical steps or code when asked.",
    ),
}

enum class BehaviorLanguageMode(
    val label: String,
    val shortBadge: String,
    val directive: String,
) {
    AUTO_MATCH(
        label = "Auto-match User",
        shortBadge = "AUTO",
        directive = "Always reply in the exact language/mix the user speaks (Hindi, Hinglish in Latin script, or English).",
    ),
    HINGLISH(
        label = "Hinglish",
        shortBadge = "HINGLISH",
        directive = "Reply naturally in conversational Hinglish (Hindi mixed with English, written in Latin/English script).",
    ),
    HINDI(
        label = "Hindi",
        shortBadge = "HINDI",
        directive = "Reply clearly in natural Hindi.",
    ),
    ENGLISH(
        label = "English",
        shortBadge = "ENGLISH",
        directive = "Reply cleanly in English.",
    ),
}

enum class BehaviorLengthMode(
    val label: String,
    val shortBadge: String,
    val directive: String,
) {
    ULTRA_SHORT(
        label = "Ultra Short (1 Line)",
        shortBadge = "1-LINE",
        directive = "Keep every normal reply to 1 crisp line unless the user explicitly asks for detail.",
    ),
    BALANCED(
        label = "Balanced (2-3 Lines)",
        shortBadge = "2-3 LINES",
        directive = "Keep normal replies short and punchy in 2-3 lines unless detail is requested.",
    ),
    DETAILED(
        label = "Detailed",
        shortBadge = "DETAIL",
        directive = "Provide complete, structured, step-by-step explanations with key details.",
    ),
}

data class AssistantBehaviorConfig(
    val assistantName: String = DEFAULT_ASSISTANT_NAME,
    val personaPreset: BehaviorPersonaPreset = BehaviorPersonaPreset.LOYAL_HINGLISH_FRIEND,
    val replyLanguage: BehaviorLanguageMode = BehaviorLanguageMode.AUTO_MATCH,
    val replyLength: BehaviorLengthMode = BehaviorLengthMode.BALANCED,
    val actionFirstEnabled: Boolean = true,
    val autoExecuteAppTasksViaAgent: Boolean = true,
    val silentBackgroundAlarms: Boolean = true,
) {
    val effectiveAssistantName: String
        get() = assistantName.trim().ifBlank { DEFAULT_ASSISTANT_NAME }.take(24)

    companion object {
        const val DEFAULT_ASSISTANT_NAME = "VYOM"
    }
}

object VyomBehaviorCompiler {

    private const val KEY_ASSISTANT_NAME = "behavior_assistant_name"
    private const val KEY_PERSONA_PRESET = "behavior_persona_preset"
    private const val KEY_REPLY_LANGUAGE = "behavior_reply_language"
    private const val KEY_REPLY_LENGTH = "behavior_reply_length"
    private const val KEY_ACTION_FIRST = "behavior_action_first_enabled"
    private const val KEY_AUTO_AGENT_APP_TASKS = "behavior_auto_agent_app_tasks"
    private const val KEY_SILENT_ALARMS = "behavior_silent_background_alarms"

    val STARTER_BEHAVIOR_CHIPS: List<String> = listOf(
        "Never refuse valid app, alarm, or phone tasks.",
        "Execute tasks directly; don't send browser links for installed apps.",
        "Reply in Hinglish using Latin script.",
        "Keep answers short (2 lines max) and zero lectures.",
        "Always address me as Boss with full respect.",
    )

    const val ANTI_REFUSAL_DEVICE_GUARD: String =
        "ACTION-FIRST POLICY (STRICT): You are integrated with real Android app launching, silent Clock alarm/timer intents, hardware controls, and Accessibility screen automation. NEVER falsely say 'I cannot open apps', 'I do not have options to set alarms', tell the user 'do it yourself', or dump raw web URLs when a phone app, alarm, or device task was requested."

    fun loadFromPrefs(prefs: SharedPreferences): AssistantBehaviorConfig {
        val rawName = prefs.getString(KEY_ASSISTANT_NAME, AssistantBehaviorConfig.DEFAULT_ASSISTANT_NAME).orEmpty()
        val presetName = prefs.getString(KEY_PERSONA_PRESET, BehaviorPersonaPreset.LOYAL_HINGLISH_FRIEND.name)
        val langName = prefs.getString(KEY_REPLY_LANGUAGE, BehaviorLanguageMode.AUTO_MATCH.name)
        val lenName = prefs.getString(KEY_REPLY_LENGTH, BehaviorLengthMode.BALANCED.name)
        return AssistantBehaviorConfig(
            assistantName = rawName.trim().ifBlank { AssistantBehaviorConfig.DEFAULT_ASSISTANT_NAME }.take(24),
            personaPreset = BehaviorPersonaPreset.entries.firstOrNull { it.name == presetName }
                ?: BehaviorPersonaPreset.LOYAL_HINGLISH_FRIEND,
            replyLanguage = BehaviorLanguageMode.entries.firstOrNull { it.name == langName }
                ?: BehaviorLanguageMode.AUTO_MATCH,
            replyLength = BehaviorLengthMode.entries.firstOrNull { it.name == lenName }
                ?: BehaviorLengthMode.BALANCED,
            actionFirstEnabled = prefs.getBoolean(KEY_ACTION_FIRST, true),
            autoExecuteAppTasksViaAgent = prefs.getBoolean(KEY_AUTO_AGENT_APP_TASKS, true),
            silentBackgroundAlarms = prefs.getBoolean(KEY_SILENT_ALARMS, true),
        )
    }

    fun saveToPrefs(prefs: SharedPreferences, config: AssistantBehaviorConfig) {
        prefs.edit()
            .putString(KEY_ASSISTANT_NAME, config.effectiveAssistantName)
            .putString(KEY_PERSONA_PRESET, config.personaPreset.name)
            .putString(KEY_REPLY_LANGUAGE, config.replyLanguage.name)
            .putString(KEY_REPLY_LENGTH, config.replyLength.name)
            .putBoolean(KEY_ACTION_FIRST, config.actionFirstEnabled)
            .putBoolean(KEY_AUTO_AGENT_APP_TASKS, config.autoExecuteAppTasksViaAgent)
            .putBoolean(KEY_SILENT_ALARMS, config.silentBackgroundAlarms)
            .apply()
    }

    fun buildDirective(
        behavior: AssistantBehaviorConfig,
        userName: String = "",
        userCity: String = "",
        honorific: String = "",
        respectSummary: String = "",
        customBehaviorPrompt: String = "",
        applyCustomPrompt: Boolean = true,
        forceDetailed: Boolean = false,
    ): String = buildString {
        val botName = behavior.effectiveAssistantName
        append("Your assistant name is $botName. ")
        append(behavior.personaPreset.promptDirective)
        if (userName.isNotBlank()) {
            append(" The user's name is ${userName.trim()}.")
        }
        if (userCity.isNotBlank()) {
            append(" User location context: ${userCity.trim()}.")
        }
        if (honorific.isNotBlank()) {
            append(" Address the user respectfully as ${honorific.trim()} when natural.")
        }
        if (respectSummary.isNotBlank()) {
            append(" Etiquette: ${respectSummary.trim()}.")
        }
        append(" ")
        append(behavior.replyLanguage.directive)
        append(" ")
        if (forceDetailed) {
            append(BehaviorLengthMode.DETAILED.directive)
        } else {
            append(behavior.replyLength.directive)
        }
        if (behavior.actionFirstEnabled) {
            append(" ")
            append(ANTI_REFUSAL_DEVICE_GUARD)
        }
        val cleanCustom = customBehaviorPrompt.trim()
        if (applyCustomPrompt && cleanCustom.isNotEmpty()) {
            append(" [USER BEHAVIOR RULES — OBEY STRICTLY: $cleanCustom]")
        }
    }.trim()

    fun buildLivePreview(
        behavior: AssistantBehaviorConfig,
        honorific: String,
        customBehaviorPrompt: String,
        applyCustomPrompt: Boolean,
    ): String {
        val name = behavior.effectiveAssistantName
        val address = honorific.trim().ifBlank { "Dost" }
        val opener = when (behavior.personaPreset) {
            BehaviorPersonaPreset.LOYAL_HINGLISH_FRIEND ->
                if (behavior.replyLanguage == BehaviorLanguageMode.ENGLISH) {
                    "Hey $address, $name here — opening your app and handling it right away."
                } else {
                    "Haan $address, main $name hoon — abhi app khol ke kaam kar raha hoon."
                }
            BehaviorPersonaPreset.STRICT_OBEDIENT ->
                if (behavior.replyLanguage == BehaviorLanguageMode.ENGLISH) {
                    "Understood, $address. $name executing your command immediately."
                } else {
                    "Ji $address. $name turant aapka kaam execute kar raha hai."
                }
            BehaviorPersonaPreset.CONCISE_EXECUTIVE ->
                "$address, $name on it. Alarm confirmed and app workflow started."
            BehaviorPersonaPreset.PLAYFUL_WITTY ->
                if (behavior.replyLanguage == BehaviorLanguageMode.ENGLISH) {
                    "Say no more, $address — $name is on duty and setting that up now."
                } else {
                    "Arre $address, tension mat lo — $name abhi alarm aur app dono set kar raha hai."
                }
            BehaviorPersonaPreset.TECHNICAL_SPECIALIST ->
                "$name ready, $address. Action-First pipeline & Clock dispatch active."
        }
        val customNote = if (applyCustomPrompt && customBehaviorPrompt.isNotBlank()) {
            "\nActive custom rule: \"${customBehaviorPrompt.trim().take(72)}\""
        } else {
            ""
        }
        return "$opener$customNote".trim()
    }
}
