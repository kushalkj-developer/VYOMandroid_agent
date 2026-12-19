package com.example.system

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

enum class JarvisSoundCue(val label: String) {
    WAKE("Wake Chime"),
    CONFIRM("Confirm"),
    LOCK("Lock Shield"),
    ALERT("Alert Pulse"),
}

/**
 * Pure-Kotlin PCM sci-fi sound synthesizer using AudioTrack (MODE_STATIC).
 * Generates crisp harmonic chimes with zero bundled media assets or extra permissions.
 */
object JarvisSoundFx {
    private const val SAMPLE_RATE = 24000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun play(cue: JarvisSoundCue, enabled: Boolean) {
        if (!enabled) return
        scope.launch {
            playBlocking(cue)
        }
    }

    internal fun synthesizePcm(cue: JarvisSoundCue): ShortArray {
        return when (cue) {
            JarvisSoundCue.WAKE -> renderSweep(
                durationMs = 210,
                startHz = 520.0,
                endHz = 1040.0,
                harmonicRatio = 1.5,
                gain = 0.28,
            )

            JarvisSoundCue.CONFIRM -> concat(
                renderTone(durationMs = 70, freqHz = 660.0, gain = 0.22),
                ShortArray(SAMPLE_RATE / 40),
                renderTone(durationMs = 105, freqHz = 880.0, gain = 0.26),
            )

            JarvisSoundCue.LOCK -> renderSweep(
                durationMs = 250,
                startHz = 620.0,
                endHz = 220.0,
                harmonicRatio = 2.0,
                gain = 0.30,
            )

            JarvisSoundCue.ALERT -> concat(
                renderAlertBeep(durationMs = 120, freqHz = 460.0, gain = 0.32),
                ShortArray(SAMPLE_RATE / 18),
                renderAlertBeep(durationMs = 140, freqHz = 380.0, gain = 0.34),
            )
        }
    }

    private fun playBlocking(cue: JarvisSoundCue) {
        val pcm = synthesizePcm(cue)
        val byteLen = pcm.size * 2
        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(byteLen)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            val waitMs = ((pcm.size.toDouble() / SAMPLE_RATE) * 1000.0).toLong() + 40L
            Thread.sleep(waitMs)
        } catch (_: Exception) {
            // Audio hardware may be unavailable in tests or restricted devices.
        } finally {
            try {
                track?.stop()
            } catch (_: Exception) {
                // Ignore if already stopped.
            }
            try {
                track?.release()
            } catch (_: Exception) {
                // Ignore.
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

    private fun renderTone(durationMs: Int, freqHz: Double, gain: Double): ShortArray {
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        for (i in 0 until samples) {
            val u = i.toDouble() / samples
            val t = i.toDouble() / SAMPLE_RATE
            val attack = (u * 14.0).coerceAtMost(1.0)
            val decay = (1.0 - u) * exp(-u * 2.0)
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
