package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import com.example.MainActivity

/**
 * Helper utilities for registering, querying, and launching Z.I.O as the
 * Android Default Digital Assistant (power-button hold / corner swipe).
 */
object AssistSettingsHelper {

    fun isDefaultAssistant(context: Context): Boolean {
        return try {
            val cr = context.contentResolver
            val assistant = Settings.Secure.getString(cr, "assistant").orEmpty()
            val voiceInteraction = Settings.Secure.getString(cr, "voice_interaction_service").orEmpty()
            val pkg = context.packageName
            assistant.contains(pkg, ignoreCase = true) ||
                voiceInteraction.contains(pkg, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    fun buildDefaultAssistantSettingsIntent(): Intent {
        return Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildAssistLaunchIntent(context: Context, followUpQuery: String = ""): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            putExtra(SwitchOffWordContract.EXTRA_ASSIST_TRIGGERED, true)
            if (followUpQuery.isNotBlank()) {
                putExtra(WakeWordContract.EXTRA_WAKE_QUERY, followUpQuery.trim())
            }
        }
    }

    fun shouldRouteAsAssistTrigger(intent: Intent?): Boolean {
        if (intent == null) return false
        return intent.action == Intent.ACTION_ASSIST ||
            intent.getBooleanExtra(SwitchOffWordContract.EXTRA_ASSIST_TRIGGERED, false)
    }
}

/**
 * Android Default Digital Assistant entry point registered via BIND_VOICE_INTERACTION.
 * Holds NO background microphone open while idle.
 */
class ZioVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        // Zero standby microphone usage: Z.I.O waits passively until the OS invokes onShow().
    }
}

/**
 * Spawns [ZioVoiceInteractionSession] whenever the user triggers the power button
 * long-press or corner swipe assist gesture.
 */
class ZioVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return ZioVoiceInteractionSession(this)
    }
}

/**
 * Lightweight assist session that immediately brings up the VoiceOrb HUD over the
 * active screen and initiates one-shot listening with zero idle mic retention.
 */
class ZioVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val hasOverlay = try {
            Settings.canDrawOverlays(context)
        } catch (_: Exception) {
            false
        }
        val overlayEnabled = com.example.live.LiveSessionController
            .loadOverlaySettings(context)
            .showLowerScreenOrbInBackground

        if (hasMic && hasOverlay && overlayEnabled) {
            com.example.live.LiveVoiceForegroundService.start(context, fromAssist = true)
            try {
                finish()
            } catch (_: Exception) {
                // Already finishing.
            }
            return
        }

        val launchIntent = AssistSettingsHelper.buildAssistLaunchIntent(context)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                startAssistantActivity(launchIntent)
            } else {
                context.startActivity(launchIntent)
            }
        } catch (_: Exception) {
            try {
                context.startActivity(launchIntent)
            } catch (_: Exception) {
                // Ignored if host environment blocks activity launch.
            }
        }
        // Finish the empty invisible session window so touch events pass directly to VoiceOrb HUD.
        try {
            finish()
        } catch (_: Exception) {
            // Already finishing.
        }
    }
}

/**
 * Minimal RecognitionService stub required by several OEM ROMs (Pixel, Samsung,
 * Xiaomi, OnePlus, Realme) so VoiceOrb appears in Default Digital Assistant settings.
 */
class ZioRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        // Actual speech recognition runs inside VoiceEngineViewModel only while the HUD is active.
        listener?.error(android.speech.SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
