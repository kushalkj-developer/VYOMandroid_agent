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
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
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
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.accessibility.AgentCursorController
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.VisualAppLauncher
import com.example.system.JarvisDeviceCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

private const val TAG = "VyomLocalCmdExec"
private val HOST_PORT_REGEX = Regex("^[a-zA-Z0-9.-]+:\\d+(?:/.*)?$")
private val EXPLICIT_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/**
 * Executes incoming remote commands sent from PC VYOM (`to: "mobile"`) locally on Android:
 * open_url, open_app, media_control, set_timer, set_alarm, toggle_flashlight, ring_phone,
 * take_note, notify, speak, vibrate, copy_clipboard, open_intent, device_status, ask_vyom.
 */
class VyomLocalCommandExecutor(
    private val context: Context,
    private val shouldVibrate: () -> Boolean,
    private val onToastBanner: (title: String, message: String, isError: Boolean) -> Unit,
    private val onAskVyomPrompt: suspend (String) -> String,
    private val onSaveNote: suspend (key: String?, content: String) -> VyomHttpResult<VyomMemory> = { _, _ ->
        VyomHttpResult.Error(0, "Note sync callback not configured")
    },
    private val onRunAgentGoal: suspend (goal: String, maxSteps: Int?, confirmHighRisk: Boolean?) -> ExecutionOutcome = { goal, _, _ ->
        ExecutionOutcome(
            ok = false,
            error = "Agent executor is not attached",
            summary = "Cannot start agent goal '$goal' right now.",
        )
    },
    private val onGetAgentStatus: () -> ExecutionOutcome = {
        ExecutionOutcome(
            ok = true,
            result = JSONObject().put("status", "IDLE"),
            summary = "No active agent mission.",
        )
    },
    private val onCancelAgentGoal: () -> ExecutionOutcome = {
        ExecutionOutcome(
            ok = true,
            result = JSONObject().put("cancelled", true),
            summary = "Agent cancel requested.",
        )
    },
    private val onOfferPlayStoreDownload: (cleanAppName: String) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val deviceCapabilities by lazy { JarvisDeviceCapabilities(appContext) }
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var flashlightEnabled: Boolean = false
    private var activeRingtone: Ringtone? = null
    private var stopRingRunnable: Runnable? = null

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
                "open_app" -> handleOpenApp(params)
                "media_control" -> handleMediaControl(params)
                "set_timer" -> handleSetTimer(params)
                "set_alarm" -> handleSetAlarm(params)
                "toggle_flashlight" -> handleToggleFlashlight(params)
                "ring_phone", "find_phone" -> handleRingPhone(params)
                "take_note" -> handleTakeNote(params)
                "notify" -> handleNotify(params)
                "speak" -> handleSpeak(params)
                "vibrate" -> handleVibrate(params)
                "copy_clipboard" -> handleCopyClipboard(params)
                "open_intent" -> handleOpenIntent(params)
                "device_status" -> handleDeviceStatus()
                "ask_vyom" -> handleAskVyom(params)
                "run_agent_goal" -> handleRunAgentGoal(params)
                "agent_mission_status" -> onGetAgentStatus()
                "cancel_agent_goal" -> {
                    AgentCursorController.showTransientAction("PC · STOP AGENT", isAlert = true)
                    onCancelAgentGoal()
                }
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
            stopActiveRingtone()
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
        AgentCursorController.showTransientAction("PC · OPEN URL")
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
        AgentCursorController.showTransientAction("PC · NOTIFY")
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
        AgentCursorController.showTransientAction("PC · SPEAK")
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
        if (ok) AgentCursorController.showTransientAction("PC · VIBRATE")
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
        AgentCursorController.showTransientAction("PC · CLIPBOARD")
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
        AgentCursorController.showTransientAction("PC · ${target.uppercase(Locale.US)}")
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
        val rawPrompt = params.optString("prompt").trim()
        if (rawPrompt.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'prompt' parameter", summary = "Empty ask_vyom prompt")
        }
        val prompt = VyomCommandRegistry.stripMobileTargetPhrasesFromSentence(rawPrompt)
        AgentCursorController.showTransientAction("PC · ASK VYOM")
        val reply = onAskVyomPrompt(prompt)
        onToastBanner("PC asked Mobile VYOM", reply.take(100), false)
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("reply", reply),
            summary = reply.take(100),
        )
    }

    private suspend fun handleOpenApp(params: JSONObject): ExecutionOutcome {
        val pkg = params.optString("packageName").trim()
        val rawAppName = params.optString("name").ifBlank { params.optString("app") }.trim()
        val appName = VyomCommandRegistry.cleanAppQuery(rawAppName).ifBlank { rawAppName }
        if (pkg.isBlank() && appName.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'name' or 'packageName' parameter", summary = "Missing app name")
        }

        val resolvedLabel = if (pkg.isNotBlank()) {
            deviceCapabilities.resolvePackageLabel(pkg) ?: appName.ifBlank { pkg }
        } else {
            deviceCapabilities.resolveAppLabel(appName)
        }
        val cleanDisplay = (resolvedLabel ?: appName.ifBlank { pkg }).trim()

        val a11yService = ScreenControlBus.currentService()
        val visualEnabled = AgentCursorController.state.value.visualAppLaunchEnabled
        if (a11yService != null && visualEnabled) {
            val visualOutcome = VisualAppLauncher.launchAppVisually(
                service = a11yService,
                rawQuery = appName.ifBlank { cleanDisplay },
                resolvedLabel = resolvedLabel ?: cleanDisplay,
                badgePrefix = "PC · ",
            )
            if (visualOutcome.success) {
                onToastBanner("PC Command · open_app", "Opened ${visualOutcome.appLabel} visually", false)
                return ExecutionOutcome(
                    ok = true,
                    result = JSONObject().put("opened", visualOutcome.appLabel).put("visualCursor", true),
                    summary = "Opened ${visualOutcome.appLabel} visually",
                )
            }
            // If visual search could not tap it (e.g. launcher quirk), still check PackageManager directly
            // before declaring the app missing.
            val fallbackLaunch = if (pkg.isNotBlank()) {
                deviceCapabilities.launchPackage(pkg)
            } else {
                deviceCapabilities.findAndLaunchApp(appName)
            }
            if (fallbackLaunch.isSuccess) {
                val launched = fallbackLaunch.getOrDefault(cleanDisplay)
                AgentCursorController.showTransientAction("PC · $launched")
                onToastBanner("PC Command · open_app", "Opened $launched", false)
                return ExecutionOutcome(
                    ok = true,
                    result = JSONObject().put("opened", launched),
                    summary = "Opened $launched",
                )
            }
            if (pkg.isBlank() && cleanDisplay.isNotBlank()) {
                return buildPlayStoreOfferOutcome(cleanDisplay)
            }
            return ExecutionOutcome(false, error = visualOutcome.message, summary = visualOutcome.message)
        }

        val res = if (pkg.isNotBlank()) {
            deviceCapabilities.launchPackage(pkg)
        } else {
            deviceCapabilities.findAndLaunchApp(appName)
        }
        return res.fold(
            onSuccess = { launched ->
                AgentCursorController.showTransientAction("PC · $launched")
                onToastBanner("PC Command · open_app", "Opened $launched", false)
                ExecutionOutcome(
                    ok = true,
                    result = JSONObject().put("opened", launched),
                    summary = "Opened $launched",
                )
            },
            onFailure = { err ->
                if (pkg.isBlank() && cleanDisplay.isNotBlank()) {
                    buildPlayStoreOfferOutcome(cleanDisplay)
                } else {
                    val msg = err.localizedMessage ?: "App not found"
                    ExecutionOutcome(false, error = msg, summary = msg)
                }
            },
        )
    }

    private fun buildPlayStoreOfferOutcome(cleanAppName: String): ExecutionOutcome {
        val safeName = VyomCommandRegistry.cleanAppQuery(cleanAppName).ifBlank { cleanAppName.trim() }
        val (marketUrl, webUrl) = JarvisDeviceCapabilities.buildPlayStoreSearchUrls(safeName)
        val summary = "Couldn't find '$safeName' installed on this phone. Would you like to search for it on the Play Store?"
        AgentCursorController.showTransientAction("PLAY STORE OFFER", isAlert = true)
        onToastBanner("App not found · $safeName", "Tap the prompt on mobile to search Play Store.", false)
        onOfferPlayStoreDownload(safeName)
        return ExecutionOutcome(
            ok = false,
            result = JSONObject()
                .put("notFound", true)
                .put("appName", safeName)
                .put("suggestedPlayStoreQuery", safeName)
                .put("playStoreMarketUrl", marketUrl)
                .put("playStoreUrl", webUrl),
            error = "App '$safeName' not found",
            summary = summary,
        )
    }

    private fun handleMediaControl(params: JSONObject): ExecutionOutcome {
        val command = params.optString("command").trim().lowercase(Locale.US)
        val hasLevel = params.has("level") && !params.isNull("level")
        if (hasLevel) {
            val requestedLevel = params.optInt("level", -1)
            if (requestedLevel !in 0..100) {
                return ExecutionOutcome(false, error = "Volume level must be 0-100", summary = "Invalid volume level")
            }
            val applied = deviceCapabilities.setMediaVolumePercent(requestedLevel)
            if (applied < 0) {
                return ExecutionOutcome(false, error = "AudioManager unavailable", summary = "Volume control unavailable")
            }
            onToastBanner("PC Command · Volume", "Media volume set to $applied%", false)
            return ExecutionOutcome(
                ok = true,
                result = JSONObject().put("volumePercent", applied),
                summary = "Volume set to $applied%",
            )
        }
        return when (command) {
            "play_pause", "toggle" -> mediaKeyOutcome(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "play_pause")
            "play" -> mediaKeyOutcome(KeyEvent.KEYCODE_MEDIA_PLAY, "play")
            "pause" -> mediaKeyOutcome(KeyEvent.KEYCODE_MEDIA_PAUSE, "pause")
            "next" -> mediaKeyOutcome(KeyEvent.KEYCODE_MEDIA_NEXT, "next")
            "prev", "previous" -> mediaKeyOutcome(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "prev")
            "stop" -> mediaKeyOutcome(KeyEvent.KEYCODE_MEDIA_STOP, "stop")
            "volume_up" -> {
                val pct = deviceCapabilities.adjustMediaVolume(AudioManager.ADJUST_RAISE)
                if (pct < 0) ExecutionOutcome(false, error = "AudioManager unavailable", summary = "Volume control unavailable")
                else {
                    AgentCursorController.showTransientAction("PC · VOL $pct%")
                    ExecutionOutcome(true, JSONObject().put("volumePercent", pct), summary = "Volume up ($pct%)")
                }
            }
            "volume_down" -> {
                val pct = deviceCapabilities.adjustMediaVolume(AudioManager.ADJUST_LOWER)
                if (pct < 0) ExecutionOutcome(false, error = "AudioManager unavailable", summary = "Volume control unavailable")
                else {
                    AgentCursorController.showTransientAction("PC · VOL $pct%")
                    ExecutionOutcome(true, JSONObject().put("volumePercent", pct), summary = "Volume down ($pct%)")
                }
            }
            "mute" -> {
                val pct = deviceCapabilities.setMediaVolumePercent(0)
                if (pct < 0) ExecutionOutcome(false, error = "AudioManager unavailable", summary = "Mute unavailable")
                else {
                    AgentCursorController.showTransientAction("PC · MUTED")
                    ExecutionOutcome(true, JSONObject().put("muted", true).put("volumePercent", pct), summary = "Media muted")
                }
            }
            "unmute" -> {
                val pct = deviceCapabilities.unmuteMediaVolume()
                if (pct < 0) ExecutionOutcome(false, error = "AudioManager unavailable", summary = "Unmute unavailable")
                else {
                    AgentCursorController.showTransientAction("PC · VOL $pct%")
                    ExecutionOutcome(true, JSONObject().put("muted", false).put("volumePercent", pct), summary = "Media unmuted ($pct%)")
                }
            }
            else -> ExecutionOutcome(
                false,
                error = "Unsupported media_control command: $command",
                summary = "Unsupported media command",
            )
        }
    }

    private fun mediaKeyOutcome(keyCode: Int, label: String): ExecutionOutcome {
        val dispatched = deviceCapabilities.dispatchMediaKey(keyCode)
        return if (dispatched) {
            AgentCursorController.showTransientAction("PC · ${label.uppercase(Locale.US)}")
            onToastBanner("PC Command · Media", label, false)
            ExecutionOutcome(true, JSONObject().put("command", label), summary = "Media: $label")
        } else {
            ExecutionOutcome(false, error = "Failed to dispatch media key $label", summary = "Media control failed")
        }
    }

    private fun handleSetTimer(params: JSONObject): ExecutionOutcome {
        val seconds = when {
            params.has("seconds") && !params.isNull("seconds") -> params.optInt("seconds", 0)
            params.has("minutes") && !params.isNull("minutes") -> params.optInt("minutes", 0) * 60
            else -> 0
        }
        if (seconds <= 0) {
            return ExecutionOutcome(false, error = "Provide positive 'seconds' (or 'minutes')", summary = "Invalid timer duration")
        }
        val label = params.optString("label").ifBlank { params.optString("message") }.trim().ifBlank { null }
        val started = deviceCapabilities.setTimer(seconds, label)
        return if (started) {
            val desc = label?.let { "$it (${seconds}s)" } ?: "${seconds}s"
            AgentCursorController.showTransientAction("PC · TIMER")
            onToastBanner("PC Command · Timer", "Timer set for $desc", false)
            ExecutionOutcome(
                ok = true,
                result = JSONObject().put("seconds", seconds).put("label", label ?: JSONObject.NULL),
                summary = "Timer set: $desc",
            )
        } else {
            ExecutionOutcome(false, error = "No clock app available to set timer", summary = "Timer app unavailable")
        }
    }

    private fun handleSetAlarm(params: JSONObject): ExecutionOutcome {
        if (!params.has("hour") || params.isNull("hour")) {
            return ExecutionOutcome(false, error = "Missing 'hour' parameter (0-23)", summary = "Missing alarm hour")
        }
        val hour = params.optInt("hour", -1)
        val minute = params.optInt("minute", 0)
        if (hour !in 0..23 || minute !in 0..59) {
            return ExecutionOutcome(false, error = "Alarm time must be hour 0-23, minute 0-59", summary = "Invalid alarm time")
        }
        val label = params.optString("label").ifBlank { params.optString("message") }.trim().ifBlank { null }
        val started = deviceCapabilities.setAlarm(hour, minute, label)
        val timeText = String.format(Locale.US, "%02d:%02d", hour, minute)
        return if (started) {
            AgentCursorController.showTransientAction("PC · ALARM $timeText")
            onToastBanner("PC Command · Alarm", "Alarm set for $timeText", false)
            ExecutionOutcome(
                ok = true,
                result = JSONObject().put("hour", hour).put("minute", minute).put("label", label ?: JSONObject.NULL),
                summary = "Alarm set for $timeText${label?.let { " ($it)" }.orEmpty()}",
            )
        } else {
            ExecutionOutcome(false, error = "No clock app available to set alarm", summary = "Alarm app unavailable")
        }
    }

    private fun handleToggleFlashlight(params: JSONObject): ExecutionOutcome {
        val targetState = if (params.has("enabled") && !params.isNull("enabled")) {
            params.optBoolean("enabled")
        } else {
            !flashlightEnabled
        }
        val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ExecutionOutcome(false, error = "CameraManager unavailable", summary = "Flashlight unavailable")
        val torchCameraId = findTorchCameraId(cameraManager)
            ?: return ExecutionOutcome(false, error = "Device has no flashlight", summary = "No flashlight hardware")
        return try {
            cameraManager.setTorchMode(torchCameraId, targetState)
            flashlightEnabled = targetState
            val stateLabel = if (targetState) "ON" else "OFF"
            AgentCursorController.showTransientAction("PC · TORCH $stateLabel")
            onToastBanner("PC Command · Flashlight", "Flashlight turned $stateLabel", false)
            ExecutionOutcome(
                ok = true,
                result = JSONObject().put("enabled", targetState),
                summary = "Flashlight $stateLabel",
            )
        } catch (e: Exception) {
            ExecutionOutcome(false, error = e.localizedMessage ?: "Flashlight busy or unavailable", summary = "Flashlight failed")
        }
    }

    private fun findTorchCameraId(cameraManager: CameraManager): String? {
        val ids = try {
            cameraManager.cameraIdList
        } catch (_: Exception) {
            return null
        }
        var fallbackId: String? = null
        for (id in ids) {
            val chars = try {
                cameraManager.getCameraCharacteristics(id)
            } catch (_: Exception) {
                continue
            }
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            if (!hasFlash) continue
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            if (facing == CameraCharacteristics.LENS_FACING_BACK) return id
            if (fallbackId == null) fallbackId = id
        }
        return fallbackId
    }

    private fun handleRingPhone(params: JSONObject): ExecutionOutcome {
        if (params.optBoolean("stop", false)) {
            mainHandler.post { stopActiveRingtone() }
            onToastBanner("Find Phone", "Stopped ringing", false)
            return ExecutionOutcome(true, JSONObject().put("ringing", false), summary = "Stopped phone ring")
        }
        val message = params.optString("message").trim().ifBlank { "PC VYOM is pinging your phone" }
        val durationMs = params.optLong("durationMs", 6_000L).coerceIn(1_000L, 15_000L)
        val started = startTimedRingtone(durationMs)
        vibratePattern(longArrayOf(0, 450, 200, 450, 200, 450))
        onToastBanner("Find My Phone", message, false)
        val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (canPost) {
            val notif = NotificationCompat.Builder(appContext, VyomHubDefaults.NOTIF_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Find My Phone")
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(appContext).notify(99041, notif)
        }
        return ExecutionOutcome(
            ok = true,
            result = JSONObject().put("ringing", started).put("durationMs", durationMs),
            summary = if (started) "Ringing phone for ${durationMs / 1000}s" else "Alerted phone (ringtone unavailable)",
        )
    }

    private fun startTimedRingtone(durationMs: Long): Boolean {
        return try {
            stopActiveRingtone()
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: return false
            val ringtone = RingtoneManager.getRingtone(appContext, uri) ?: return false
            activeRingtone = ringtone
            ringtone.play()
            val stopTask = Runnable { stopActiveRingtone() }
            stopRingRunnable = stopTask
            mainHandler.postDelayed(stopTask, durationMs)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Ringtone alert failed", e)
            false
        }
    }

    private fun stopActiveRingtone() {
        stopRingRunnable?.let { mainHandler.removeCallbacks(it) }
        stopRingRunnable = null
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {
        }
        activeRingtone = null
    }

    private suspend fun handleTakeNote(params: JSONObject): ExecutionOutcome {
        val content = params.optString("content").ifBlank { params.optString("text") }.trim()
        if (content.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'content' parameter", summary = "Empty note")
        }
        val key = params.optString("key").trim().ifBlank { null }
        return when (val saved = onSaveNote(key, content)) {
            is VyomHttpResult.Success -> {
                onToastBanner("Note Saved from PC", saved.data.content.take(100), false)
                ExecutionOutcome(
                    ok = true,
                    result = JSONObject()
                        .put("id", saved.data.id)
                        .put("key", saved.data.key)
                        .put("content", saved.data.content),
                    summary = "Saved note: ${saved.data.content.take(80)}",
                )
            }
            is VyomHttpResult.Error -> {
                ExecutionOutcome(false, error = saved.message, summary = "Failed to save note: ${saved.message}")
            }
        }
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

    private suspend fun handleRunAgentGoal(params: JSONObject): ExecutionOutcome {
        val rawGoal = params.optString("goal")
            .ifBlank { params.optString("task") }
            .ifBlank { params.optString("prompt") }
            .trim()
        if (rawGoal.isBlank()) {
            return ExecutionOutcome(false, error = "Missing 'goal' parameter", summary = "Missing agent goal")
        }
        val goal = VyomCommandRegistry.stripMobileTargetPhrasesFromSentence(rawGoal)
        val maxSteps = if (params.has("max_steps") && !params.isNull("max_steps")) {
            params.optInt("max_steps", 8).coerceIn(1, 12)
        } else {
            null
        }
        val confirmHighRisk = if (params.has("confirm_high_risk") && !params.isNull("confirm_high_risk")) {
            params.optBoolean("confirm_high_risk", true)
        } else {
            null
        }
        AgentCursorController.showTransientAction("PC · AGENT GOAL")
        onToastBanner("PC Agent Mission", goal, false)
        return onRunAgentGoal(goal, maxSteps, confirmHighRisk)
    }
}
