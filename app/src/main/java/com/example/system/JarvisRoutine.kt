package com.example.system

import org.json.JSONArray
import org.json.JSONObject

enum class RoutineAction(val label: String, val shortTag: String) {
    DAILY_BRIEFING("Run Daily Briefing", "Briefing"),
    WEATHER_REPORT("Read Live Weather", "Weather"),
    MUTE_MEDIA("Mute Media Volume", "Mute"),
    VOLUME_LOW("Set Volume 25%", "Vol 25%"),
    TORCH_OFF("Turn Flashlight Off", "Torch Off"),
    TORCH_ON("Turn Flashlight On", "Torch On"),
    OPEN_WIFI("Open Wi-Fi Panel", "Wi-Fi"),
    LOCK_DEVICE("Lock Screen (Admin)", "Lock"),
    HTTP_WEBHOOK("Trigger Webhook", "Webhook"),
}

data class JarvisRoutine(
    val id: String,
    val title: String,
    val triggerPhrase: String,
    val actions: List<RoutineAction>,
    val enabled: Boolean = true,
    val webhookConfig: WebhookConfig? = null,
)

object JarvisRoutinesCodec {
    val STARTER_ROUTINES: List<JarvisRoutine> = listOf(
        JarvisRoutine(
            id = "starter_morning_kickoff",
            title = "Morning Kickoff",
            triggerPhrase = "morning kickoff",
            actions = listOf(RoutineAction.DAILY_BRIEFING, RoutineAction.WEATHER_REPORT),
            enabled = true,
        ),
        JarvisRoutine(
            id = "starter_bedtime",
            title = "Bedtime",
            triggerPhrase = "bedtime",
            actions = listOf(RoutineAction.MUTE_MEDIA, RoutineAction.TORCH_OFF),
            enabled = true,
        ),
        JarvisRoutine(
            id = "starter_focus_mode",
            title = "Focus Mode",
            triggerPhrase = "focus mode",
            actions = listOf(RoutineAction.VOLUME_LOW),
            enabled = true,
        ),
    )

    fun normalizeTrigger(raw: String): String {
        return raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun findMatchingRoutine(utterance: String, routines: List<JarvisRoutine>): JarvisRoutine? {
        val norm = normalizeTrigger(utterance)
        if (norm.isEmpty()) return null
        return routines.firstOrNull { routine ->
            val trigger = normalizeTrigger(routine.triggerPhrase)
            routine.enabled && trigger.isNotEmpty() &&
                (norm == trigger || norm == "run $trigger" || norm == "activate $trigger" || norm == "start $trigger")
        }
    }

    fun encodeJson(routines: List<JarvisRoutine>): String {
        val arr = JSONArray()
        routines.forEach { r ->
            val actArr = JSONArray()
            r.actions.forEach { actArr.put(it.name) }
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("triggerPhrase", r.triggerPhrase)
                    put("actions", actArr)
                    put("enabled", r.enabled)
                    r.webhookConfig?.let { put("webhookConfig", it.toJsonObject()) }
                },
            )
        }
        return arr.toString()
    }

    fun decodeJson(raw: String?): List<JarvisRoutine> {
        if (raw.isNullOrBlank()) return STARTER_ROUTINES
        return try {
            val arr = JSONArray(raw)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { "routine_$i" }
                    val title = obj.optString("title").trim()
                    val trigger = obj.optString("triggerPhrase").trim()
                    val enabled = obj.optBoolean("enabled", true)
                    val webhookConfig = WebhookConfig.fromJsonObject(obj.optJSONObject("webhookConfig"))
                    val actArr = obj.optJSONArray("actions") ?: JSONArray()
                    val actions = buildList {
                        for (j in 0 until actArr.length()) {
                            val name = actArr.optString(j)
                            enumValues<RoutineAction>().firstOrNull { it.name == name }?.let { add(it) }
                        }
                    }
                    if (title.isNotEmpty() && trigger.isNotEmpty() && actions.isNotEmpty()) {
                        add(JarvisRoutine(id, title, trigger, actions, enabled, webhookConfig))
                    }
                }
            }
            if (list.isEmpty()) STARTER_ROUTINES else list
        } catch (_: Exception) {
            STARTER_ROUTINES
        }
    }
}
