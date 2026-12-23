package com.example.hub

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

private const val TAG = "VyomLocalCmdExec"
private val HOST_PORT_REGEX = Regex("^[a-zA-Z0-9.-]+:\\d+(?:/.*)?$")
private val EXPLICIT_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/**
 * Executes incoming remote commands sent from PC VYOM (`to: "mobile"`) locally on Android:
 * open_url, notify, speak, vibrate, copy_clipboard, open_intent, device_status, ask_vyom.
 */
class VyomLocalCommandExecutor(
    private val context: Context,
    private val shouldVibrate: () -> Boolean,
    private val onToastBanner: (title: String, message: String, isError: Boolean) -> Unit,
    private val onAskVyomPrompt: suspend (String) -> String,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false

    init {
        ensureNotificationChannel()
    }

    data class ExecutionOutcome(
        val ok: Boolean,
        val result: JSONObject? = null,
        val error: String? = null,
        val summary: String,
    )

    suspend fun execute(action: String, params: JSONObject): ExecutionOutcome {
        return try {
            when (action.trim().lowercase(Locale.US)) {
                "open_url" -> handleOpenUrl(params)
                "notify" -> handleNotify(params)
                "speak" -> handleSpeak(params)
                "vibrate" -> handleVibrate(params)
                "copy_clipboard" -> handleCopyClipboard(params)
                "open_intent" -> handleOpenIntent(params)
                "device_status" -> handleDeviceStatus()
                "ask_vyom" -> handleAskVyom(params)
                else -> ExecutionOutcome(
                    ok = false,
                    error = "Unsupported mobile action: $action",
                    summary = "Unsupported action: $action",
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to execute mobile command '$action'", e)
            ExecutionOutcome(
                ok = false,
                error = e.localizedMessage ?: "Execution error",
                summary = "Error running $action: ${e.localizedMessage}",
            )
        }
    }

    fun speakLocal(text: String) {
        if (text.isBlank()) return
        mainHandler.post {
            if (ttsReady && tts != null) {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vyom_hub_${System.currentTimeMillis()}")
            } else {
                tts = TextToSpeech(appContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        ttsReady = true
                        tts?.language = Locale.US
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vyom_hub_${System.currentTimeMillis()}")
                    }
                }
            }
        }
    }

    fun shutdown() {
        mainHandler.post {
            tts?.stop()
            tts?.shutdown()
            tts = null
            ttsReady = false
        }
    }

    private fun handleOpenUrl(params: JSONObject): ExecutionOutcome {
        val rawUrl = params.optString("url").trim()
        if (rawUrl.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'url' parameter", summary = "Missing URL")
        }
        val normalized = when {
            rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true) -> rawUrl
            HOST_PORT_REGEX.matches(rawUrl) -> "http://$rawUrl"
            EXPLICIT_SCHEME_REGEX.containsMatchIn(rawUrl) -> {
                val scheme = Uri.parse(rawUrl).scheme.orEmpty()
                return ExecutionOutcome(false, error = "Disallowed URL scheme: $scheme", summary = "Blocked URL scheme")
            }
            else -> "https://$rawUrl"
        }
        val uri = Uri.parse(normalized)
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") {
            return ExecutionOutcome(false, error = "Disallowed URL scheme: $scheme", summary = "Blocked URL scheme")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            return ExecutionOutcome(false, error = "No browser app found to open URL", summary = "No browser available")
        }
        onToastBanner("PC Command · open_url", normalized, false)
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("opened", normalized),
            summary = "Opened $normalized",
        )
    }

    private fun handleNotify(params: JSONObject): ExecutionOutcome {
        val title = params.optString("title", "VYOM PC").ifBlank { "VYOM PC" }
        val message = params.optString("message", "").ifBlank { params.optString("body", "") }
        if (message.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'message' parameter", summary = "Empty notification")
        }
        onToastBanner(title, message, false)
        val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (canPost) {
            val notif = NotificationCompat.Builder(appContext, VyomHubDefaults.NOTIF_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(appContext).notify((System.currentTimeMillis() and 0x7FFFFFFF).toInt(), notif)
        }
        if (shouldVibrate()) {
            vibratePattern(longArrayOf(0, 120))
        }
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("notified", true).put("systemNotificationPosted", canPost),
            summary = "$title: $message",
        )
    }

    private fun handleSpeak(params: JSONObject): ExecutionOutcome {
        val text = params.optString("text").trim()
        if (text.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'text' parameter", summary = "Nothing to speak")
        }
        speakLocal(text)
        onToastBanner("PC Command · Speak", text, false)
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("spoken", true).put("length", text.length),
            summary = "Spoke: ${text.take(80)}",
        )
    }

    private fun handleVibrate(params: JSONObject): ExecutionOutcome {
        val pattern = parseVibrationPattern(params.opt("pattern"))
        val ok = vibratePattern(pattern)
        onToastBanner("PC Command · Vibrate", "Pattern: ${pattern.joinToString(",")}", !ok)
        return if (ok) {
            ExecutionOutcome(
                ok = true,
                result = JSONObject().put("vibrated", true),
                summary = "Vibrated (${pattern.joinToString(",")}ms)",
            )
        } else {
            ExecutionOutcome(false, error = "Vibrator unavailable", summary = "Vibrator unavailable")
        }
    }

    private fun handleCopyClipboard(params: JSONObject): ExecutionOutcome {
        val text = params.optString("text")
        if (text.isEmpty()) {
            return ExecutionOutcome(false, error = "Missing 'text' parameter", summary = "Empty clipboard text")
        }
        val copyAction: () -> Unit = {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("VYOM PC", text))
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            copyAction()
        } else {
            mainHandler.post(copyAction)
        }
        onToastBanner("Copied from PC", text.take(100), false)
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("copied", true).put("length", text.length),
            summary = "Copied ${text.length} chars",
        )
    }

    private fun handleOpenIntent(params: JSONObject): ExecutionOutcome {
        val target = params.optString("target").trim().lowercase(Locale.US)
        val value = params.optString("value").trim()
        val text = params.optString("text").trim()
        if (target.isBlank() || value.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'target' or 'value'", summary = "Invalid intent params")
        }

        val intent = when (target) {
            "dial" -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(value)}"))
            "sms" -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(value)}")).apply {
                if (text.isNotBlank()) putExtra("sms_body", text)
            }
            "whatsapp" -> {
                val digits = value.filter { it.isDigit() || it == '+' }.removePrefix("+")
                val url = buildString {
                    append("https://wa.me/")
                    append(digits)
                    if (text.isNotBlank()) {
                        append("?text=")
                        append(URLEncoder.encode(text, "UTF-8"))
                    }
                }
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            "maps" -> {
                val query = URLEncoder.encode(value, "UTF-8")
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$query"))
            }
            else -> return ExecutionOutcome(false, error = "Unknown intent target: $target", summary = "Unknown target: $target")
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            appContext.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            return ExecutionOutcome(false, error = "No app found to handle $target", summary = "Missing app for $target")
        }
        onToastBanner("PC Command · $target", value, false)
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("target", target).put("value", value),
            summary = "Launched $target → $value",
        )
    }

    private fun handleDeviceStatus(): ExecutionOutcome {
        val batteryIntent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val result = JSONObject().apply {
            put("online", true)
            put("batteryLevel", if (batteryPct >= 0) batteryPct else JSONObject.NULL)
            put("isCharging", isCharging)
            put("platform", "android")
            put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("sdkInt", Build.VERSION.SDK_INT)
            put("timestamp", System.currentTimeMillis())
        }
        return ExecutionOutcome(
            ok = true,
            result = result,
            summary = "Battery ${if (batteryPct >= 0) "$batteryPct%" else "N/A"}${if (isCharging) " (charging)" else ""}",
        )
    }

    private suspend fun handleAskVyom(params: JSONObject): ExecutionOutcome {
        val prompt = params.optString("prompt").trim()
        if (prompt.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'prompt' parameter", summary = "Empty ask_vyom prompt")
        }
        val reply = onAskVyomPrompt(prompt)
        onToastBanner("PC asked Mobile VYOM", reply.take(100), false)
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("reply", reply),
            summary = reply.take(100),
        )
    }

    private fun parseVibrationPattern(raw: Any?): LongArray {
        return when (raw) {
            is Number -> longArrayOf(0L, raw.toLong().coerceIn(20L, 5000L))
            is JSONArray -> {
                val list = mutableListOf<Long>()
                for (i in 0 until raw.length()) {
                    val v = raw.optLong(i, 0L).coerceIn(0L, 3000L)
                    list.add(v)
                }
                if (list.isEmpty()) longArrayOf(0L, 200L)
                else if (list.size == 1) longArrayOf(0L, list[0])
                else list.toLongArray()
            }
            else -> longArrayOf(0L, 220L)
        }
    }

    @Suppress("DEPRECATION")
    private fun vibratePattern(pattern: LongArray): Boolean {
        return try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                vibrator.vibrate(pattern, -1)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Vibration failed", e)
            false
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = appContext.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                VyomHubDefaults.NOTIF_CHANNEL_ID,
                "VYOM PC Remote Alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Notifications triggered remotely by PC VYOM"
            }
            mgr.createNotificationChannel(channel)
        }
    }
}
