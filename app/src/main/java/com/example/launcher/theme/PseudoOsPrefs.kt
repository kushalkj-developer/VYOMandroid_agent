package com.example.launcher.theme

import android.content.Context
import org.json.JSONObject

/**
 * Non-destructive persistence helper storing `pseudoOsConfig` inside VYOM's existing
 * `vyom_launcher_prefs` -> `launcher_config_json` object without ever clearing or overwriting
 * sibling launcher keys.
 */
object PseudoOsPrefs {
    private const val PREFS_NAME = "vyom_launcher_prefs"
    private const val KEY_CONFIG_JSON = "launcher_config_json"
    const val JSON_FIELD_NAME = "pseudoOsConfig"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(context: Context): PseudoOsConfig {
        val raw = prefs(context).getString(KEY_CONFIG_JSON, null) ?: return PseudoOsConfig()
        return runCatching {
            val root = JSONObject(raw)
            PseudoOsConfig.fromJson(root.optJSONObject(JSON_FIELD_NAME))
        }.getOrDefault(PseudoOsConfig())
    }

    fun write(context: Context, config: PseudoOsConfig) {
        val existingRaw = prefs(context).getString(KEY_CONFIG_JSON, null)
        val root = runCatching {
            if (!existingRaw.isNullOrBlank()) JSONObject(existingRaw) else JSONObject()
        }.getOrDefault(JSONObject())
        root.put(JSON_FIELD_NAME, config.toJson())
        prefs(context).edit()
            .putString(KEY_CONFIG_JSON, root.toString())
            .apply()
    }
}
