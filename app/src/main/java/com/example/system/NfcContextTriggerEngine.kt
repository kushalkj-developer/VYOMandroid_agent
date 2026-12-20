package com.example.system

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class AmbientTriggerType(val label: String) {
    BLUETOOTH_AUDIO_CONNECTED("Bluetooth Audio Connected"),
    CHARGER_CONNECTED("Charger Plugged In"),
    WIFI_CONNECTED("Wi-Fi Network Connected"),
}

data class AmbientContextTriggerRule(
    val id: String = "amb_${UUID.randomUUID().toString().take(8)}",
    val title: String,
    val triggerType: AmbientTriggerType,
    val targetKeyword: String = "",
    val routineOrCommand: String,
    val enabled: Boolean = true,
    val cooldownSeconds: Int = 60,
    val lastFiredMillis: Long = 0L,
)

sealed interface ZioNfcPayload {
    data class RunRoutine(val routineId: String) : ZioNfcPayload
    data object StartStudyGuard : ZioNfcPayload
    data class RunCommand(val command: String) : ZioNfcPayload
}

/**
 * Coordinates Physical NFC NDEF Tags (`zio://routine/<id>`, `zio://mode/study`)
 * and Ambient Context Triggers (Bluetooth connect, charger plug-in, Wi-Fi state)
 * with anti-loop cooldowns and hardware presence checks.
 */
object NfcContextTriggerEngine {

    private const val KEY_AMBIENT_RULES_JSON = "nfc_ambient_context_rules_json"
    const val SCHEME = "zio"

    fun isNfcHardwareAvailable(context: Context): Boolean {
        return try {
            val hasFeature = context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)
            hasFeature && NfcAdapter.getDefaultAdapter(context) != null
        } catch (_: Exception) {
            false
        }
    }

    fun isNfcAdapterEnabled(context: Context): Boolean {
        return try {
            NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    fun buildRoutineTagUri(routineId: String): String =
        "zio://routine/${Uri.encode(routineId.trim())}"

    fun buildStudyModeTagUri(): String = "zio://mode/study"

    fun parseNfcUri(rawUri: String?): ZioNfcPayload? {
        if (rawUri.isNullOrBlank()) return null
        val uri = try {
            Uri.parse(rawUri.trim())
        } catch (_: Exception) {
            return null
        }
        if (!uri.scheme.equals(SCHEME, ignoreCase = true)) return null
        val host = uri.host.orEmpty().lowercase(Locale.US)
        val firstSegment = uri.pathSegments.firstOrNull().orEmpty()
        return when (host) {
            "routine" -> {
                val id = firstSegment.trim()
                if (id.isNotEmpty()) ZioNfcPayload.RunRoutine(id) else null
            }
            "mode" -> {
                when (firstSegment.lowercase(Locale.US)) {
                    "study", "focus" -> ZioNfcPayload.StartStudyGuard
                    else -> null
                }
            }
            "command" -> {
                val cmd = firstSegment.trim()
                if (cmd.isNotEmpty()) ZioNfcPayload.RunCommand(cmd) else null
            }
            else -> null
        }
    }

    fun writeUriToNfcTag(tag: Tag, uriString: String): Result<String> {
        return try {
            val record = NdefRecord.createUri(uriString)
            val msg = NdefMessage(arrayOf(record))
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                ndef.use {
                    if (!it.isWritable) {
                        return Result.failure(IllegalStateException("This NFC tag is read-only."))
                    }
                    if (it.maxSize < msg.toByteArray().size) {
                        return Result.failure(IllegalStateException("NFC tag storage is too small."))
                    }
                    it.writeNdefMessage(msg)
                }
                Result.success("NFC tag armed with $uriString")
            } else {
                val formatable = NdefFormatable.get(tag)
                    ?: return Result.failure(IllegalStateException("Tag does not support NDEF format."))
                formatable.connect()
                formatable.use { it.format(msg) }
                Result.success("NFC tag formatted and armed with $uriString")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun enableForegroundDispatch(activity: Activity) {
        val adapter = try {
            NfcAdapter.getDefaultAdapter(activity)
        } catch (_: Exception) {
            null
        } ?: return
        try {
            val intent = Intent(activity, activity.javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pi = PendingIntent.getActivity(
                activity,
                7712,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val filters = arrayOf(IntentFilter(NfcAdapter.ACTION_NDEF_DISCOVERED))
            adapter.enableForegroundDispatch(activity, pi, filters, null)
        } catch (_: Exception) {
        }
    }

    fun disableForegroundDispatch(activity: Activity) {
        try {
            NfcAdapter.getDefaultAdapter(activity)?.disableForegroundDispatch(activity)
        } catch (_: Exception) {
        }
    }

    fun evaluateAmbientRules(
        rules: List<AmbientContextTriggerRule>,
        eventType: AmbientTriggerType,
        contextDescriptor: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<List<AmbientContextTriggerRule>, List<AmbientContextTriggerRule>> {
        val fired = mutableListOf<AmbientContextTriggerRule>()
        val descLower = contextDescriptor.lowercase(Locale.US)
        val updated = rules.map { rule ->
            if (!rule.enabled || rule.triggerType != eventType) {
                rule
            } else {
                val cooldownMs = (rule.cooldownSeconds.coerceAtLeast(10)) * 1000L
                val elapsed = nowMillis - rule.lastFiredMillis
                val kw = rule.targetKeyword.trim().lowercase(Locale.US)
                val kwMatch = kw.isEmpty() || descLower.contains(kw)
                if (kwMatch && elapsed >= cooldownMs) {
                    val stamped = rule.copy(lastFiredMillis = nowMillis)
                    fired.add(stamped)
                    stamped
                } else {
                    rule
                }
            }
        }
        return updated to fired
    }

    fun loadRules(prefs: SharedPreferences): List<AmbientContextTriggerRule> {
        return decodeJson(prefs.getString(KEY_AMBIENT_RULES_JSON, null))
    }

    fun saveRules(prefs: SharedPreferences, rules: List<AmbientContextTriggerRule>) {
        prefs.edit().putString(KEY_AMBIENT_RULES_JSON, encodeJson(rules)).apply()
    }

    fun encodeJson(rules: List<AmbientContextTriggerRule>): String {
        val arr = JSONArray()
        rules.forEach { rule ->
            arr.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("title", rule.title)
                    put("triggerType", rule.triggerType.name)
                    put("targetKeyword", rule.targetKeyword)
                    put("routineOrCommand", rule.routineOrCommand)
                    put("enabled", rule.enabled)
                    put("cooldownSeconds", rule.cooldownSeconds)
                    put("lastFiredMillis", rule.lastFiredMillis)
                },
            )
        }
        return arr.toString()
    }

    fun decodeJson(raw: String?): List<AmbientContextTriggerRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim()
                    val cmd = obj.optString("routineOrCommand", "").trim()
                    if (title.isEmpty() || cmd.isEmpty()) continue
                    val typeName = obj.optString("triggerType", AmbientTriggerType.CHARGER_CONNECTED.name)
                    val type = AmbientTriggerType.entries.firstOrNull { it.name == typeName }
                        ?: AmbientTriggerType.CHARGER_CONNECTED
                    add(
                        AmbientContextTriggerRule(
                            id = obj.optString("id", "amb_$i"),
                            title = title,
                            triggerType = type,
                            targetKeyword = obj.optString("targetKeyword", "").trim(),
                            routineOrCommand = cmd,
                            enabled = obj.optBoolean("enabled", true),
                            cooldownSeconds = obj.optInt("cooldownSeconds", 60).coerceIn(10, 3600),
                            lastFiredMillis = obj.optLong("lastFiredMillis", 0L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
