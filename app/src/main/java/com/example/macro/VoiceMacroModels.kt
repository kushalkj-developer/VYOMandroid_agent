package com.example.macro

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class MacroStepType(val shortLabel: String) {
    LAUNCH_APP("LAUNCH APP"),
    WAIT_FOR_WINDOW("WAIT WINDOW"),
    TAP_NODE("TAP NODE"),
    TYPE_TEXT("TYPE TEXT"),
    SCROLL("SCROLL"),
    CONFIRM_VOICE("VOICE CONFIRM"),
    SUBMIT_OR_SEND("SUBMIT / SEND"),
    DELAY("DELAY"),
    WAIT_FOR_AI_RESPONSE("WAIT RESPONSE"),
    HARVEST_AND_SAVE_AI_RESPONSE("HARVEST & SAVE"),
}

enum class MacroStepTimeoutPreset(val label: String, val timeoutMs: Long) {
    FAST("Fast 4s", 4000L),
    NORMAL("Normal 6s", 6000L),
    PATIENT("Patient 10s", 10000L),
}

enum class MacroSpecialMatcher {
    NONE,
    SEARCH_TRIGGER,
    WHATSAPP_CONTACT_ROW,
    YOUTUBE_FIRST_NON_AD,
    UNIVERSAL_FIRST_PLAYABLE,
    AI_PROMPT_INPUT,
    AI_SEND_BUTTON,
    AI_COPY_RESPONSE,
}

enum class ExternalAiTarget(
    val displayName: String,
    val packages: List<String>,
) {
    GEMINI(
        displayName = "Gemini",
        packages = listOf("com.google.android.apps.bard", "com.google.android.googlequicksearchbox"),
    ),
    CHATGPT(
        displayName = "ChatGPT",
        packages = listOf("com.openai.chatgpt"),
    ),
    PERPLEXITY(
        displayName = "Perplexity",
        packages = listOf("ai.perplexity.app.android"),
    ),
    ;

    companion object {
        fun fromSpokenName(raw: String): ExternalAiTarget? {
            val norm = raw.lowercase(Locale.US).trim()
            return when {
                norm.contains("gemini") || norm.contains("bard") -> GEMINI
                norm.contains("chatgpt") || norm.contains("chat gpt") || norm.contains("openai") -> CHATGPT
                norm.contains("perplexity") -> PERPLEXITY
                else -> null
            }
        }
    }
}

data class MacroStep(
    val type: MacroStepType,
    val target: String = "",
    val value: String = "",
    val stageLabel: String = "",
    val specialMatcher: MacroSpecialMatcher = MacroSpecialMatcher.NONE,
    val abortOnMismatchMessage: String = "",
    val optional: Boolean = false,
)

data class CustomAppMacro(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val triggerPhrase: String,
    val targetAppName: String,
    val steps: List<MacroStep>,
    val enabled: Boolean = true,
)

sealed interface AppMacroRequest {
    data class WhatsAppMessage(val contact: String, val message: String) : AppMacroRequest
    data class YouTubePlay(val query: String, val allowShorts: Boolean = false) : AppMacroRequest
    data class GenericAppSearch(
        val appName: String,
        val query: String,
        val autoPlay: Boolean = false,
        val allowShorts: Boolean = false,
    ) : AppMacroRequest
    data class CrossAppAiPrompt(
        val target: ExternalAiTarget,
        val prompt: String,
        val saveToConsole: Boolean = true,
        val returnToZio: Boolean = true,
    ) : AppMacroRequest
    data class CustomMacro(val macro: CustomAppMacro, val queryArgument: String = "") : AppMacroRequest
}

object CustomAppMacrosCodec {

    fun encodeJson(macros: List<CustomAppMacro>): String {
        val arr = JSONArray()
        macros.take(30).forEach { macro ->
            val stepsArr = JSONArray()
            macro.steps.take(16).forEach { st ->
                stepsArr.put(
                    JSONObject().apply {
                        put("type", st.type.name)
                        put("target", st.target)
                        put("value", st.value)
                        put("stageLabel", st.stageLabel)
                        put("specialMatcher", st.specialMatcher.name)
                        put("abortOnMismatchMessage", st.abortOnMismatchMessage)
                        put("optional", st.optional)
                    },
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", macro.id)
                    put("title", macro.title)
                    put("triggerPhrase", macro.triggerPhrase)
                    put("targetAppName", macro.targetAppName)
                    put("enabled", macro.enabled)
                    put("steps", stepsArr)
                },
            )
        }
        return arr.toString()
    }

    fun decodeJson(raw: String?): List<CustomAppMacro> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                    val title = obj.optString("title").trim()
                    val trigger = obj.optString("triggerPhrase").trim()
                    val targetApp = obj.optString("targetAppName").trim()
                    val enabled = obj.optBoolean("enabled", true)
                    val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                    val steps = buildList {
                        for (j in 0 until stepsArr.length()) {
                            val sObj = stepsArr.optJSONObject(j) ?: continue
                            val typeName = sObj.optString("type")
                            val stepType = MacroStepType.entries.firstOrNull { it.name == typeName } ?: continue
                            val specialName = sObj.optString("specialMatcher", MacroSpecialMatcher.NONE.name)
                            val special = MacroSpecialMatcher.entries.firstOrNull { it.name == specialName }
                                ?: MacroSpecialMatcher.NONE
                            add(
                                MacroStep(
                                    type = stepType,
                                    target = sObj.optString("target"),
                                    value = sObj.optString("value"),
                                    stageLabel = sObj.optString("stageLabel"),
                                    specialMatcher = special,
                                    abortOnMismatchMessage = sObj.optString("abortOnMismatchMessage"),
                                    optional = sObj.optBoolean("optional", false),
                                ),
                            )
                        }
                    }
                    if (title.isNotEmpty() && trigger.isNotEmpty() && steps.isNotEmpty()) {
                        add(
                            CustomAppMacro(
                                id = id,
                                title = title,
                                triggerPhrase = trigger,
                                targetAppName = targetApp,
                                steps = steps,
                                enabled = enabled,
                            ),
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun findMatchingMacro(utterance: String, macros: List<CustomAppMacro>): AppMacroRequest.CustomMacro? {
        if (com.example.hub.VyomHubViewModel.isPcTargetQuery(utterance)) return null
        val normUtterance = utterance.lowercase(Locale.US)
            .replace(Regex("""[^\w\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normUtterance.isEmpty()) return null

        for (macro in macros) {
            if (!macro.enabled) continue
            val trig = macro.triggerPhrase.lowercase(Locale.US)
                .replace(Regex("""[^\w\s{}]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (trig.isEmpty()) continue
            if (trig.contains("{query}")) {
                val prefix = trig.substringBefore("{query}").trim()
                if (prefix.isNotEmpty() && normUtterance.startsWith(prefix)) {
                    val arg = normUtterance.removePrefix(prefix).trim()
                    return AppMacroRequest.CustomMacro(macro, arg)
                }
            } else if (normUtterance == trig || normUtterance.startsWith("$trig ")) {
                val arg = normUtterance.removePrefix(trig).trim()
                return AppMacroRequest.CustomMacro(macro, arg)
            }
        }
        return null
    }
}
