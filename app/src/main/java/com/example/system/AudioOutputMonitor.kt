package com.example.system

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class EarbudReadoutMode(val label: String, val shortLabel: String, val description: String) {
    ASK_TO_REPLY(
        label = "Ask to Reply (Interactive)",
        shortLabel = "Ask to Reply",
        description = "Ducks media, reads the message aloud, and listens 8s for your spoken reply.",
    ),
    READ_ONLY(
        label = "Read Only (No Reply Prompt)",
        shortLabel = "Read Only",
        description = "Reads incoming messages politely on your earbuds and restores media.",
    ),
    SILENT_AUTO_REPLY_ONLY(
        label = "Silent Auto-Reply Only",
        shortLabel = "Silent Only",
        description = "Skips voice readout and lets Smart Silent Auto-Reply handle the message.",
    );

    companion object {
        fun fromName(raw: String?): EarbudReadoutMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ASK_TO_REPLY
    }
}

data class EarbudReadoutConfig(
    val enabled: Boolean = true,
    val mode: EarbudReadoutMode = EarbudReadoutMode.ASK_TO_REPLY,
    val confirmBeforeSend: Boolean = false,
    val allowInWhisperMode: Boolean = false,
)

data class HeadsetState(
    val connected: Boolean = false,
    val deviceName: String = "",
    val deviceType: String = "",
)

enum class IncomingRouteDecision {
    INTERACTIVE_EARBUD,
    READ_ONLY_EARBUD,
    SILENT_AUTO_REPLY,
    IGNORE,
}

sealed interface EarbudVoiceReplyIntent {
    data class SendReply(val text: String) : EarbudVoiceReplyIntent
    data object SendAutoReply : EarbudVoiceReplyIntent
    data object Dismiss : EarbudVoiceReplyIntent
}

/**
 * Zero-permission headphone/earbud detector using [AudioManager.getDevices] and
 * [AudioDeviceCallback] for Bluetooth A2DP, BLE Headset, wired, and USB headsets.
 */
object AudioOutputDetector {

    fun isHeadsetDeviceType(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            -> true
            else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }

    fun deviceTypeLabel(type: Int): String = when {
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Audio"
        type == AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset"
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
        type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
        else -> "Audio Device"
    }

    fun queryConnectedHeadset(context: Context): HeadsetState {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return HeadsetState()
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val match = devices.firstOrNull { isHeadsetDeviceType(it.type) } ?: return HeadsetState()
            HeadsetState(
                connected = true,
                deviceName = match.productName?.toString()?.trim().orEmpty().ifEmpty { "Headset" },
                deviceType = deviceTypeLabel(match.type),
            )
        } catch (_: Exception) {
            HeadsetState()
        }
    }
}

class AudioOutputMonitor(private val context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val _headsetState = MutableStateFlow(AudioOutputDetector.queryConnectedHeadset(context))
    val headsetState: StateFlow<HeadsetState> = _headsetState.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            _headsetState.value = AudioOutputDetector.queryConnectedHeadset(context)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            _headsetState.value = AudioOutputDetector.queryConnectedHeadset(context)
        }
    }

    init {
        try {
            audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
            // Gracefully ignore in restricted environments.
        }
    }

    fun refresh() {
        _headsetState.value = AudioOutputDetector.queryConnectedHeadset(context)
    }

    fun release() {
        try {
            audioManager?.unregisterAudioDeviceCallback(callback)
        } catch (_: Exception) {
            // Already unregistered.
        }
    }
}

/**
 * Coordinates routing between Earbud Hands-Free Message Readout and Silent Auto-Reply,
 * ensuring the sender NEVER receives duplicate replies.
 */
object EarbudReadoutCoordinator {

    const val KEY_ENABLED = "earbud_readout_enabled"
    const val KEY_MODE = "earbud_readout_mode"
    const val KEY_CONFIRM_BEFORE_SEND = "earbud_confirm_before_send"
    const val KEY_ALLOW_WHISPER = "earbud_allow_in_whisper"

    const val REPLY_LISTEN_TIMEOUT_MS = 8_000L

    fun decideRoute(
        headsetConnected: Boolean,
        earbudConfig: EarbudReadoutConfig,
        autoReplyMode: AutoReplyMode,
        isInCall: Boolean,
        isMicActive: Boolean,
        isWhisperMode: Boolean,
    ): IncomingRouteDecision {
        // Never interrupt active phone calls or active mic capture with voice readout.
        if (isInCall || isMicActive) {
            return if (autoReplyMode != AutoReplyMode.OFF) {
                IncomingRouteDecision.SILENT_AUTO_REPLY
            } else {
                IncomingRouteDecision.IGNORE
            }
        }
        val whisperBlocksReadout = isWhisperMode && !earbudConfig.allowInWhisperMode
        if (headsetConnected && earbudConfig.enabled && !whisperBlocksReadout) {
            return when (earbudConfig.mode) {
                EarbudReadoutMode.ASK_TO_REPLY -> IncomingRouteDecision.INTERACTIVE_EARBUD
                EarbudReadoutMode.READ_ONLY -> IncomingRouteDecision.READ_ONLY_EARBUD
                EarbudReadoutMode.SILENT_AUTO_REPLY_ONLY -> if (autoReplyMode != AutoReplyMode.OFF) {
                    IncomingRouteDecision.SILENT_AUTO_REPLY
                } else {
                    IncomingRouteDecision.IGNORE
                }
            }
        }
        return if (autoReplyMode != AutoReplyMode.OFF) {
            IncomingRouteDecision.SILENT_AUTO_REPLY
        } else {
            IncomingRouteDecision.IGNORE
        }
    }

    fun parseSpokenReplyResponse(rawUtterance: String): EarbudVoiceReplyIntent {
        val trimmed = rawUtterance.trim()
        if (trimmed.isEmpty()) return EarbudVoiceReplyIntent.Dismiss
        val lower = trimmed.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s']"), " ").replace(Regex("\\s+"), " ").trim()

        if (lower in setOf("no", "nope", "nah", "ignore", "cancel", "skip", "dismiss", "never mind", "nevermind", "not now", "don't reply", "dont reply")) {
            return EarbudVoiceReplyIntent.Dismiss
        }
        if (lower.contains("auto reply") || lower.contains("autoreply") || lower.contains("send auto")) {
            return EarbudVoiceReplyIntent.SendAutoReply
        }

        val replyPrefixes = listOf(
            Regex("""^(?:yes|yeah|yep|sure|okay|ok)[,.\s]+(?:reply|tell\s+them|say|send)?[,.\s]*(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:reply|respond|message\s+back|tell\s+them|say)[,:\s]+(?:that\s+)?(.+)$""", RegexOption.IGNORE_CASE),
        )
        for (pattern in replyPrefixes) {
            val match = pattern.find(trimmed)
            if (match != null) {
                val payload = match.groupValues.getOrNull(1)?.trim().orEmpty()
                    .trimStart(',', '.', ' ', ':')
                if (payload.equals("auto reply", ignoreCase = true) || payload.equals("auto-reply", ignoreCase = true)) {
                    return EarbudVoiceReplyIntent.SendAutoReply
                }
                if (payload.isNotBlank()) return EarbudVoiceReplyIntent.SendReply(payload)
            }
        }
        return EarbudVoiceReplyIntent.Dismiss
    }

    fun buildAnnouncement(
        etiquette: RespectEtiquetteConfig,
        appLabel: String,
        sender: String,
        messageText: String,
        askToReply: Boolean,
    ): String {
        val title = RespectEtiquetteEngine.effectiveHonorific(etiquette)
        val preview = messageText.trim().take(180)
        val body = if (preview.isNotBlank()) "$sender sent a $appLabel message saying: $preview." else "$sender sent a $appLabel message."
        return if (askToReply) {
            "$title, $body Would you like to reply?"
        } else {
            "$title, $body"
        }
    }

    fun buildReplySentConfirmation(etiquette: RespectEtiquetteConfig): String {
        val title = RespectEtiquetteEngine.effectiveHonorific(etiquette)
        return "Reply sent, $title."
    }

    fun requestDuckFocus(context: Context): AudioFocusRequest? {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build()
            val granted = am.requestAudioFocus(req)
            if (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) req else null
        } catch (_: Exception) {
            null
        }
    }

    fun abandonFocus(context: Context, request: AudioFocusRequest?) {
        if (request == null) return
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.abandonAudioFocusRequest(request)
        } catch (_: Exception) {
            // Already abandoned.
        }
    }

    fun loadConfig(prefs: SharedPreferences): EarbudReadoutConfig = EarbudReadoutConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, true),
        mode = EarbudReadoutMode.fromName(prefs.getString(KEY_MODE, EarbudReadoutMode.ASK_TO_REPLY.name)),
        confirmBeforeSend = prefs.getBoolean(KEY_CONFIRM_BEFORE_SEND, false),
        allowInWhisperMode = prefs.getBoolean(KEY_ALLOW_WHISPER, false),
    )

    fun saveConfig(prefs: SharedPreferences, config: EarbudReadoutConfig) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putString(KEY_MODE, config.mode.name)
            .putBoolean(KEY_CONFIRM_BEFORE_SEND, config.confirmBeforeSend)
            .putBoolean(KEY_ALLOW_WHISPER, config.allowInWhisperMode)
            .apply()
    }
}
