package com.example.system

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

enum class TactilePattern {
    ORB_WAKE,
    LISTENING_PULSE,
    PROCESSING_TICK,
    ACTION_CONFIRM,
    ERROR_THUD,
    LOCKDOWN_DOUBLE_THUD
}

object TactileHapticEngine {

    private const val TAG = "TactileHapticEngine"

    fun supportsRichPrimitives(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val vibrator = resolveVibrator(context) ?: return false
        if (!vibrator.hasVibrator()) return false
        return runCatching {
            val supported = vibrator.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_CLICK,
                VibrationEffect.Composition.PRIMITIVE_TICK
            )
            supported
        }.getOrDefault(false)
    }

    fun perform(
        context: Context,
        pattern: TactilePattern,
        enabled: Boolean = true
    ) {
        if (!enabled) return
        val vibrator = resolveVibrator(context) ?: return
        if (!vibrator.hasVibrator()) return

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val effect = buildCompositionEffect(vibrator, pattern)
                if (effect != null) {
                    vibrator.vibrate(effect)
                    return
                }
            }
            vibrateWaveformFallback(vibrator, pattern)
        }.onFailure { err ->
            Log.w(TAG, "Haptic feedback failed: ${err.message}")
        }
    }

    private fun buildCompositionEffect(
        vibrator: Vibrator,
        pattern: TactilePattern
    ): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val composition = VibrationEffect.startComposition()
        val primitivesNeeded = when (pattern) {
            TactilePattern.ORB_WAKE -> listOf(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                VibrationEffect.Composition.PRIMITIVE_CLICK
            )
            TactilePattern.LISTENING_PULSE -> listOf(
                VibrationEffect.Composition.PRIMITIVE_TICK
            )
            TactilePattern.PROCESSING_TICK -> listOf(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            )
            TactilePattern.ACTION_CONFIRM -> listOf(
                VibrationEffect.Composition.PRIMITIVE_CLICK,
                VibrationEffect.Composition.PRIMITIVE_TICK
            )
            TactilePattern.ERROR_THUD -> listOf(
                VibrationEffect.Composition.PRIMITIVE_THUD
            )
            TactilePattern.LOCKDOWN_DOUBLE_THUD -> listOf(
                VibrationEffect.Composition.PRIMITIVE_THUD,
                VibrationEffect.Composition.PRIMITIVE_THUD
            )
        }.toIntArray()

        val supported = runCatching {
            vibrator.areAllPrimitivesSupported(*primitivesNeeded)
        }.getOrDefault(false)
        if (!supported) return null

        when (pattern) {
            TactilePattern.ORB_WAKE -> {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.55f)
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 35)
            }
            TactilePattern.LISTENING_PULSE -> {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.65f)
            }
            TactilePattern.PROCESSING_TICK -> {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.45f)
            }
            TactilePattern.ACTION_CONFIRM -> {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f)
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.9f, 45)
            }
            TactilePattern.ERROR_THUD -> {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.9f)
            }
            TactilePattern.LOCKDOWN_DOUBLE_THUD -> {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.85f)
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 65)
            }
        }
        return composition.compose()
    }

    private fun vibrateWaveformFallback(vibrator: Vibrator, pattern: TactilePattern) {
        val timings: LongArray
        val amplitudes: IntArray
        when (pattern) {
            TactilePattern.ORB_WAKE -> {
                timings = longArrayOf(0, 14, 30, 20)
                amplitudes = intArrayOf(0, 110, 0, 190)
            }
            TactilePattern.LISTENING_PULSE -> {
                timings = longArrayOf(0, 14)
                amplitudes = intArrayOf(0, 130)
            }
            TactilePattern.PROCESSING_TICK -> {
                timings = longArrayOf(0, 10)
                amplitudes = intArrayOf(0, 95)
            }
            TactilePattern.ACTION_CONFIRM -> {
                timings = longArrayOf(0, 16, 40, 22)
                amplitudes = intArrayOf(0, 150, 0, 210)
            }
            TactilePattern.ERROR_THUD -> {
                timings = longArrayOf(0, 42)
                amplitudes = intArrayOf(0, 230)
            }
            TactilePattern.LOCKDOWN_DOUBLE_THUD -> {
                timings = longArrayOf(0, 35, 55, 45)
                amplitudes = intArrayOf(0, 210, 0, 255)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (vibrator.hasAmplitudeControl()) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                vibrator.vibrate(VibrationEffect.createOneShot(timings.sum().coerceAtLeast(15L), VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(timings, -1)
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
