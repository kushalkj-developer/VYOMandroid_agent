package com.example.launcher.security

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlin.math.sqrt

/**
 * Foreground-only accelerometer controller for Panic Lock (face-down flip & firm shake).
 * Uses DisplayManager for API 24-37+ rotation access with zero Activity leaks.
 */
class PanicLockSensorController(
    context: Context,
    private val onPanicTriggered: () -> Unit,
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var registered = false

    private var wasFaceUp = false
    private var faceDownStartMs = 0L
    private var lastTriggerMs = 0L
    private var lastShakeSpikeMs = 0L
    private var shakeCount = 0

    fun start() {
        if (registered || accelerometer == null || sensorManager == null) return
        registered = sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        if (!registered || sensorManager == null) return
        runCatching { sensorManager.unregisterListener(this) }
        registered = false
        faceDownStartMs = 0L
        shakeCount = 0
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val e = event ?: return
        val cfg = VyomPrivacyEngine.config.value
        if (!cfg.panicFlipEnabled && !cfg.panicShakeEnabled) return

        val now = System.currentTimeMillis()
        if ((now - lastTriggerMs) < COOLDOWN_MS) return

        // Read display rotation cleanly via DisplayManager
        val rotation = appContext.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val rawX = e.values[0]
        val rawY = e.values[1]
        val z = e.values[2]
        val (x, y) = when (rotation) {
            Surface.ROTATION_90 -> -rawY to rawX
            Surface.ROTATION_180 -> -rawX to -rawY
            Surface.ROTATION_270 -> rawY to -rawX
            else -> rawX to rawY
        }

        // 1. Face-down flip detection
        if (cfg.panicFlipEnabled) {
            if (z > 6.0f) {
                wasFaceUp = true
                faceDownStartMs = 0L
            } else if (wasFaceUp && z < -7.5f) {
                if (faceDownStartMs == 0L) {
                    faceDownStartMs = now
                } else if ((now - faceDownStartMs) >= FLIP_HOLD_MS) {
                    wasFaceUp = false
                    faceDownStartMs = 0L
                    lastTriggerMs = now
                    onPanicTriggered()
                    return
                }
            } else {
                faceDownStartMs = 0L
            }
        }

        // 2. Firm shake detection (threshold scales with sensitivity 0.25..1.0)
        if (cfg.panicShakeEnabled) {
            val mag = sqrt(x * x + y * y + z * z)
            val gForce = mag / SensorManager.GRAVITY_EARTH
            val thresholdG = 2.65f - (cfg.panicSensitivity * 0.9f) // 1.75G..2.42G
            if (gForce >= thresholdG) {
                if ((now - lastShakeSpikeMs) > 900L) {
                    shakeCount = 1
                } else {
                    shakeCount++
                }
                lastShakeSpikeMs = now
                if (shakeCount >= 2) {
                    shakeCount = 0
                    lastTriggerMs = now
                    onPanicTriggered()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val COOLDOWN_MS = 2_000L
        private const val FLIP_HOLD_MS = 280L
    }
}
