package com.example.system

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

enum class HudSoundCue(val label: String) {
    WAKE_CHIME("Wake Chime"),
    LISTENING_PULSE("Listening Pulse"),
    PROCESSING_TICK("Processing Tick"),
    CONFIRM_TONE("Confirmation Tone"),
    ERROR_ABORT("Error / Abort"),
    LOCKDOWN_ALERT("Lockdown Alert"),
}

enum class SoundPack(val displayName: String) {
    MK2_JARVIS("MK.II Sci-Fi (JARVIS)"),
    MINIMAL_SOFT("Minimal Soft"),
    TACTICAL_HUD("Tactical HUD"),
    HAPTICS_ONLY("Silent (Haptics Only)"),
}

enum class WhisperSfxBehavior(val label: String) {
    MUTE_ALL("Mute All SFX"),
    HAPTICS_ONLY("Haptics Only"),
    ULTRA_QUIET("Ultra-Quiet (15% volume)"),
}

enum class HudVisualPulse {
    NONE,
    WAKE_SHOCKWAVE,
    LISTENING_BREATH,
    CONFIRM_FLASH,
    LOCKDOWN_CRIMSON,
}

/**
 * Pure Kotlin procedural Sci-Fi sound synthesizer using Android AudioTrack (MODE_STATIC)
 * and 16-bit PCM waveform generation. Requires ZERO external audio assets (.mp3/.wav),
 * maintains low latency, and integrates cleanly with Whisper Mode and device ringer states.
 */
object HudSoundEngine {
    const val SAMPLE_RATE = 24000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Waveform cache to eliminate allocation and CPU overhead during playback.
    private val pcmCache = ConcurrentHashMap<Pair<HudSoundCue, SoundPack>, ShortArray>()

    fun synthesizePcm(cue: HudSoundCue, pack: SoundPack = SoundPack.MK2_JARVIS): ShortArray {
        return when (pack) {
            SoundPack.HAPTICS_ONLY -> ShortArray(SAMPLE_RATE / 20) // silent buffer
            SoundPack.MINIMAL_SOFT -> renderMinimalSoft(cue)
            SoundPack.TACTICAL_HUD -> renderTacticalHud(cue)
            SoundPack.MK2_JARVIS -> renderJarvisMk2(cue)
        }
    }

    fun getCachedPcm(cue: HudSoundCue, pack: SoundPack): ShortArray {
        return pcmCache.computeIfAbsent(Pair(cue, pack)) { synthesizePcm(cue, pack) }
    }

    private fun renderJarvisMk2(cue: HudSoundCue): ShortArray {
        return when (cue) {
            HudSoundCue.WAKE_CHIME -> renderSweep(
                durationMs = 220,
                startHz = 520.0,
                endHz = 1040.0,
                harmonicRatio = 1.5,
                gain = 0.28,
            )

            HudSoundCue.LISTENING_PULSE -> renderTone(
                durationMs = 80,
                freqHz = 840.0,
                gain = 0.16,
                decayMultiplier = 3.5,
            )

            HudSoundCue.PROCESSING_TICK -> concat(
                renderTone(durationMs = 28, freqHz = 1420.0, gain = 0.14, decayMultiplier = 6.0),
                ShortArray(SAMPLE_RATE / 50),
                renderTone(durationMs = 32, freqHz = 1760.0, gain = 0.12, decayMultiplier = 6.0),
            )

            HudSoundCue.CONFIRM_TONE -> concat(
                renderTone(durationMs = 70, freqHz = 660.0, gain = 0.22, decayMultiplier = 2.4),
                ShortArray(SAMPLE_RATE / 40),
                renderTone(durationMs = 110, freqHz = 880.0, gain = 0.26, decayMultiplier = 2.0),
            )

            HudSoundCue.ERROR_ABORT -> concat(
                renderTone(durationMs = 90, freqHz = 480.0, gain = 0.28, decayMultiplier = 2.8),
                ShortArray(SAMPLE_RATE / 35),
                renderTone(durationMs = 120, freqHz = 360.0, gain = 0.26, decayMultiplier = 2.8),
            )

            HudSoundCue.LOCKDOWN_ALERT -> concat(
                renderAlertBeep(durationMs = 120, freqHz = 440.0, gain = 0.32),
                ShortArray(SAMPLE_RATE / 20),
                renderAlertBeep(durationMs = 140, freqHz = 380.0, gain = 0.34),
            )
        }
    }

    private fun renderMinimalSoft(cue: HudSoundCue): ShortArray {
        return when (cue) {
            HudSoundCue.WAKE_CHIME -> renderSweep(
                durationMs = 160,
                startHz = 440.0,
                endHz = 720.0,
                harmonicRatio = 1.0,
                gain = 0.18,
            )

            HudSoundCue.LISTENING_PULSE -> renderTone(
                durationMs = 50,
                freqHz = 620.0,
                gain = 0.12,
                decayMultiplier = 4.0,
            )

            HudSoundCue.PROCESSING_TICK -> renderTone(
                durationMs = 20,
                freqHz = 1050.0,
                gain = 0.10,
                decayMultiplier = 7.0,
            )

            HudSoundCue.CONFIRM_TONE -> concat(
                renderTone(durationMs = 50, freqHz = 520.0, gain = 0.16, decayMultiplier = 3.0),
                ShortArray(SAMPLE_RATE / 50),
                renderTone(durationMs = 80, freqHz = 680.0, gain = 0.18, decayMultiplier = 2.8),
            )

            HudSoundCue.ERROR_ABORT -> renderTone(
                durationMs = 100,
                freqHz = 340.0,
                gain = 0.20,
                decayMultiplier = 3.0,
            )

            HudSoundCue.LOCKDOWN_ALERT -> renderAlertBeep(
                durationMs = 110,
                freqHz = 390.0,
                gain = 0.22,
            )
        }
    }

    private fun renderTacticalHud(cue: HudSoundCue): ShortArray {
        return when (cue) {
            HudSoundCue.WAKE_CHIME -> concat(
                renderTone(durationMs = 40, freqHz = 900.0, gain = 0.26, decayMultiplier = 5.0),
                ShortArray(SAMPLE_RATE / 60),
                renderTone(durationMs = 70, freqHz = 1250.0, gain = 0.28, decayMultiplier = 4.0),
            )

            HudSoundCue.LISTENING_PULSE -> renderTone(
                durationMs = 40,
                freqHz = 980.0,
                gain = 0.20,
                decayMultiplier = 5.0,
            )

            HudSoundCue.PROCESSING_TICK -> renderTone(
                durationMs = 25,
                freqHz = 1600.0,
                gain = 0.18,
                decayMultiplier = 8.0,
            )

            HudSoundCue.CONFIRM_TONE -> concat(
                renderTone(durationMs = 45, freqHz = 820.0, gain = 0.24, decayMultiplier = 4.0),
                ShortArray(SAMPLE_RATE / 50),
                renderTone(durationMs = 80, freqHz = 1100.0, gain = 0.28, decayMultiplier = 3.2),
            )

            HudSoundCue.ERROR_ABORT -> concat(
                renderTone(durationMs = 60, freqHz = 540.0, gain = 0.30, decayMultiplier = 4.0),
                ShortArray(SAMPLE_RATE / 40),
                renderTone(durationMs = 90, freqHz = 400.0, gain = 0.28, decayMultiplier = 3.5),
            )

            HudSoundCue.LOCKDOWN_ALERT -> concat(
                renderAlertBeep(durationMs = 100, freqHz = 520.0, gain = 0.36),
                ShortArray(SAMPLE_RATE / 25),
                renderAlertBeep(durationMs = 120, freqHz = 480.0, gain = 0.38),
            )
        }
    }

    /**
     * Resolves effective volume and muting decisions based on:
     * - Master sound FX toggle
     * - Whisper Mode state and user's Whisper SFX behavior
     * - Android ringer mode (silent / vibrate)
     * - Active phone call and mic-capture state
     */
    fun shouldPlayAudio(
        cue: HudSoundCue,
        globalFxEnabled: Boolean,
        cueToggleEnabled: Boolean,
        isWhisperMode: Boolean,
        whisperBehavior: WhisperSfxBehavior,
        respectSilentMode: Boolean,
        audioManager: AudioManager?,
        isInCallOrCapturing: Boolean,
    ): Pair<Boolean, Float> {
        if (!globalFxEnabled || !cueToggleEnabled) return Pair(false, 0f)
        if (isInCallOrCapturing) return Pair(false, 0f)

        // Respect Android silent / vibrate mode
        if (respectSilentMode && audioManager != null) {
            val ringerMode = try {
                audioManager.ringerMode
            } catch (_: Exception) {
                AudioManager.RINGER_MODE_NORMAL
            }
            if (ringerMode == AudioManager.RINGER_MODE_SILENT || ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
                return Pair(false, 0f)
            }
        }

        // Whisper mode behavior
        if (isWhisperMode) {
            return when (whisperBehavior) {
                WhisperSfxBehavior.MUTE_ALL -> Pair(false, 0f)
                WhisperSfxBehavior.HAPTICS_ONLY -> Pair(false, 0f)
                WhisperSfxBehavior.ULTRA_QUIET -> Pair(true, 0.15f)
            }
        }

        return Pair(true, 1.0f)
    }

    fun play(
        context: Context,
        cue: HudSoundCue,
        pack: SoundPack,
        masterVolume: Float,
        globalFxEnabled: Boolean,
        cueToggleEnabled: Boolean,
        isWhisperMode: Boolean,
        whisperBehavior: WhisperSfxBehavior,
        respectSilentMode: Boolean,
        hapticsEnabled: Boolean,
        isInCallOrCapturing: Boolean,
        onVisualPulse: (HudVisualPulse) -> Unit = {},
    ) {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val (canPlaySound, volumeScaleFactor) = shouldPlayAudio(
            cue = cue,
            globalFxEnabled = globalFxEnabled,
            cueToggleEnabled = cueToggleEnabled,
            isWhisperMode = isWhisperMode,
            whisperBehavior = whisperBehavior,
            respectSilentMode = respectSilentMode,
            audioManager = am,
            isInCallOrCapturing = isInCallOrCapturing,
        )

        // Trigger visual pulse if enabled
        val pulse = when (cue) {
            HudSoundCue.WAKE_CHIME -> HudVisualPulse.WAKE_SHOCKWAVE
            HudSoundCue.LISTENING_PULSE -> HudVisualPulse.LISTENING_BREATH
            HudSoundCue.CONFIRM_TONE -> HudVisualPulse.CONFIRM_FLASH
            HudSoundCue.LOCKDOWN_ALERT -> HudVisualPulse.LOCKDOWN_CRIMSON
            else -> HudVisualPulse.NONE
        }
        if (pulse != HudVisualPulse.NONE) {
            onVisualPulse(pulse)
        }

        // Trigger gentle haptic tap if enabled or under Haptics Only whisper mode
        val shouldHaptic = hapticsEnabled && (
            pack == SoundPack.HAPTICS_ONLY ||
                (isWhisperMode && whisperBehavior == WhisperSfxBehavior.HAPTICS_ONLY) ||
                !canPlaySound ||
                cue == HudSoundCue.WAKE_CHIME ||
                cue == HudSoundCue.CONFIRM_TONE
            )
        if (shouldHaptic) {
            triggerHapticTap(context, cue)
        }

        if (!canPlaySound || pack == SoundPack.HAPTICS_ONLY) return

        val effectiveVolume = (masterVolume * volumeScaleFactor).coerceIn(0f, 1f)
        if (effectiveVolume <= 0.01f) return

        val spatialActive = isSpatialAudioActive(context)
        scope.launch {
            playTrackBlocking(cue, pack, effectiveVolume, spatialActive)
        }
    }

    fun isSpatialAudioActive(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) return false
        return try {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val sp = am?.spatializer ?: return false
            sp.isAvailable && sp.isEnabled
        } catch (_: Exception) {
            false
        }
    }

    fun triggerHapticTap(context: Context, cue: HudSoundCue) {
        val pattern = when (cue) {
            HudSoundCue.WAKE_CHIME -> TactilePattern.ORB_WAKE
            HudSoundCue.LISTENING_PULSE -> TactilePattern.LISTENING_PULSE
            HudSoundCue.PROCESSING_TICK -> TactilePattern.PROCESSING_TICK
            HudSoundCue.CONFIRM_TONE -> TactilePattern.ACTION_CONFIRM
            HudSoundCue.ERROR_ABORT -> TactilePattern.ERROR_THUD
            HudSoundCue.LOCKDOWN_ALERT -> TactilePattern.LOCKDOWN_DOUBLE_THUD
        }
        TactileHapticEngine.perform(context, pattern, enabled = true)
    }

    private fun playTrackBlocking(
        cue: HudSoundCue,
        pack: SoundPack,
        volume: Float,
        spatialActive: Boolean = false
    ) {
        val pcm = getCachedPcm(cue, pack)
        val scaledPcm = if (volume < 0.99f) {
            ShortArray(pcm.size) { i -> (pcm[i] * volume).roundToInt().toShort() }
        } else {
            pcm
        }
        val outputSamples = if (spatialActive) {
            // Stereo gentle spatial pan sweep for headphones/spatializers
            ShortArray(scaledPcm.size * 2).also { stereo ->
                for (i in scaledPcm.indices) {
                    val pan = when (cue) {
                        HudSoundCue.WAKE_CHIME -> 0.45 + 0.1 * (i.toDouble() / scaledPcm.size)
                        HudSoundCue.CONFIRM_TONE -> 0.55 - 0.1 * (i.toDouble() / scaledPcm.size)
                        else -> 0.5
                    }
                    stereo[i * 2] = (scaledPcm[i] * (1.0 - pan * 0.25)).roundToInt().toShort()
                    stereo[i * 2 + 1] = (scaledPcm[i] * (0.75 + pan * 0.25)).roundToInt().toShort()
                }
            }
        } else {
            scaledPcm
        }
        val byteLen = outputSamples.size * 2
        var track: AudioTrack? = null
        try {
            val attrBuilder = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            if (spatialActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
                attrBuilder.setIsContentSpatialized(true)
            }
            track = AudioTrack.Builder()
                .setAudioAttributes(attrBuilder.build())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(
                            if (spatialActive) AudioFormat.CHANNEL_OUT_STEREO
                            else AudioFormat.CHANNEL_OUT_MONO
                        )
                        .build(),
                )
                .setBufferSizeInBytes(byteLen)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(outputSamples, 0, outputSamples.size)
            track.play()
            val waitMs = ((scaledPcm.size.toDouble() / SAMPLE_RATE) * 1000.0).toLong() + 35L
            Thread.sleep(waitMs)
        } catch (_: Exception) {
            // Audio hardware may be absent in local JVM tests.
        } finally {
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun renderSweep(
        durationMs: Int,
        startHz: Double,
        endHz: Double,
        harmonicRatio: Double,
        gain: Double,
    ): ShortArray {
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        var phase = 0.0
        var phase2 = 0.0
        for (i in 0 until samples) {
            val u = i.toDouble() / samples
            val freq = startHz + (endHz - startHz) * u
            phase += 2.0 * PI * freq / SAMPLE_RATE
            phase2 += 2.0 * PI * (freq * harmonicRatio) / SAMPLE_RATE
            val attack = (u * 16.0).coerceAtMost(1.0)
            val decay = exp(-u * 3.2)
            val env = attack * decay
            val value = (sin(phase) * 0.72 + sin(phase2) * 0.28) * env * gain
            out[i] = (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).roundToInt().toShort()
        }
        return out
    }

    private fun renderTone(
        durationMs: Int,
        freqHz: Double,
        gain: Double,
        decayMultiplier: Double = 2.0,
    ): ShortArray {
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val u = i.toDouble() / samples
            val t = i.toDouble() / SAMPLE_RATE
            val attack = (u * 16.0).coerceAtMost(1.0)
            val decay = (1.0 - u) * exp(-u * decayMultiplier)
            val value = sin(2.0 * PI * freqHz * t) * attack * decay * gain
            out[i] = (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).roundToInt().toShort()
        }
        return out
    }

    private fun renderAlertBeep(durationMs: Int, freqHz: Double, gain: Double): ShortArray {
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val u = i.toDouble() / samples
            val t = i.toDouble() / SAMPLE_RATE
            val env = (u * 20.0).coerceAtMost(1.0) * ((1.0 - u) * 8.0).coerceAtMost(1.0)
            val value = (sin(2.0 * PI * freqHz * t) * 0.8 + sin(2.0 * PI * freqHz * 2.01 * t) * 0.2) * env * gain
            out[i] = (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).roundToInt().toShort()
        }
        return out
    }

    private fun concat(vararg arrays: ShortArray): ShortArray {
        val total = arrays.sumOf { it.size }
        val result = ShortArray(total)
        var offset = 0
        for (arr in arrays) {
            arr.copyInto(result, destinationOffset = offset)
            offset += arr.size
        }
        return result
    }
}
