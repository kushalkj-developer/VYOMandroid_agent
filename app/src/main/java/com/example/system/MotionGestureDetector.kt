package com.example.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

enum class MotionGestureEvent {
    FLIP_FACE_DOWN_STANDBY,
    DOUBLE_SHAKE_WAKE,
    UPRIGHT_DESK_DOCK,
}

data class MotionGestureConfig(
    val flipStandbyEnabled: Boolean = false,
    val shakeWakeEnabled: Boolean = false,
    val uprightDockEnabled: Boolean = false,
    val sensitivity: Float = 0.6f,
) {
    val anyEnabled: Boolean
        get() = flipStandbyEnabled || shakeWakeEnabled || uprightDockEnabled
}

/**
 * Pure, deterministic accelerometer + gyroscope state machine for hands-free Z.I.O triggers:
 * - Flip face-down -> STANDBY / mute
 * - Quick double-shake/flick -> Wake listening
 * - Upright stationary posture -> Desk Dock mode
 */
class MotionGestureDetector {
    private var seenNonFaceDown: Boolean = false
    private var faceDownStartMs: Long = 0L
    private var lastFlipCooldownUntilMs: Long = 0L

    private var inShakePeak: Boolean = false
    private var firstShakeMs: Long = 0L
    private var lastShakeCooldownUntilMs: Long = 0L

    private var uprightStartMs: Long = 0L
    private var uprightTriggeredThisHold: Boolean = false
    private var lastUprightCooldownUntilMs: Long = 0L

    fun reset() {
        seenNonFaceDown = false
        faceDownStartMs = 0L
        lastFlipCooldownUntilMs = 0L
        inShakePeak = false
        firstShakeMs = 0L
        lastShakeCooldownUntilMs = 0L
        uprightStartMs = 0L
        uprightTriggeredThisHold = false
        lastUprightCooldownUntilMs = 0L
    }

    fun onSensorSample(
        ax: Float,
        ay: Float,
        az: Float,
        gx: Float,
        gy: Float,
        gz: Float,
        timestampMillis: Long,
        config: MotionGestureConfig,
    ): MotionGestureEvent? {
        if (!config.anyEnabled) return null
        val sens = config.sensitivity.coerceIn(0.1f, 1.0f)
        val accelMag = sqrt(ax * ax + ay * ay + az * az)
        val accelDelta = abs(accelMag - GRAVITY)
        val gyroMag = sqrt(gx * gx + gy * gy + gz * gz)

        // (a) Flip face-down -> Standby / Mute
        if (config.flipStandbyEnabled) {
            if (az > -2.5f) {
                seenNonFaceDown = true
                faceDownStartMs = 0L
            } else {
                val isFlatFaceDown = az < -7.5f && abs(ax) < 4.8f && abs(ay) < 4.8f
                if (isFlatFaceDown && seenNonFaceDown && timestampMillis >= lastFlipCooldownUntilMs) {
                    if (faceDownStartMs == 0L) {
                        faceDownStartMs = timestampMillis
                    } else if (timestampMillis - faceDownStartMs >= FLIP_HOLD_MS) {
                        seenNonFaceDown = false
                        faceDownStartMs = 0L
                        lastFlipCooldownUntilMs = timestampMillis + FLIP_COOLDOWN_MS
                        return MotionGestureEvent.FLIP_FACE_DOWN_STANDBY
                    }
                } else if (!isFlatFaceDown) {
                    faceDownStartMs = 0L
                }
            }
        } else {
            faceDownStartMs = 0L
        }

        // (b) Quick double-shake / wrist flick -> Wake listening
        if (config.shakeWakeEnabled && timestampMillis >= lastShakeCooldownUntilMs) {
            val accelPeakThreshold = lerp(16.5f, 6.8f, sens)
            val gyroPeakThreshold = lerp(8.5f, 3.8f, sens)
            val isPeak = accelDelta >= accelPeakThreshold || gyroMag >= gyroPeakThreshold

            if (isPeak && !inShakePeak) {
                inShakePeak = true
                if (firstShakeMs == 0L || timestampMillis - firstShakeMs > SHAKE_WINDOW_MS) {
                    firstShakeMs = timestampMillis
                } else if (timestampMillis - firstShakeMs >= SHAKE_MIN_GAP_MS) {
                    firstShakeMs = 0L
                    lastShakeCooldownUntilMs = timestampMillis + SHAKE_COOLDOWN_MS
                    return MotionGestureEvent.DOUBLE_SHAKE_WAKE
                }
            } else if (!isPeak && accelDelta < accelPeakThreshold * 0.45f && gyroMag < gyroPeakThreshold * 0.45f) {
                inShakePeak = false
            }

            if (firstShakeMs != 0L && timestampMillis - firstShakeMs > SHAKE_WINDOW_MS) {
                firstShakeMs = 0L
            }
        } else {
            firstShakeMs = 0L
            inShakePeak = false
        }

        // (c) Upright stationary posture -> Auto-trigger Desk Dock
        if (config.uprightDockEnabled && timestampMillis >= lastUprightCooldownUntilMs) {
            val isUpright = ay > 6.8f && abs(az) < 5.5f && abs(ax) < 4.8f
            val maxGyro = lerp(0.28f, 0.65f, sens)
            val maxAccelDelta = lerp(0.8f, 1.8f, sens)
            val isStationary = gyroMag <= maxGyro && accelDelta <= maxAccelDelta

            if (isUpright && isStationary) {
                if (uprightStartMs == 0L) {
                    uprightStartMs = timestampMillis
                } else if (!uprightTriggeredThisHold) {
                    val requiredHold = lerp(2400f, 1100f, sens).toLong()
                    if (timestampMillis - uprightStartMs >= requiredHold) {
                        uprightTriggeredThisHold = true
                        lastUprightCooldownUntilMs = timestampMillis + UPRIGHT_COOLDOWN_MS
                        return MotionGestureEvent.UPRIGHT_DESK_DOCK
                    }
                }
            } else {
                uprightStartMs = 0L
                if (!isUpright) {
                    uprightTriggeredThisHold = false
                }
            }
        } else if (!config.uprightDockEnabled) {
            uprightStartMs = 0L
            uprightTriggeredThisHold = false
        }

        return null
    }

    private fun lerp(start: Float, end: Float, fraction: Float): Float {
        return start + (end - start) * fraction.coerceIn(0f, 1f)
    }

    companion object {
        private const val GRAVITY = 9.81f
        private const val FLIP_HOLD_MS = 350L
        private const val FLIP_COOLDOWN_MS = 2500L
        private const val SHAKE_MIN_GAP_MS = 120L
        private const val SHAKE_WINDOW_MS = 950L
        private const val SHAKE_COOLDOWN_MS = 2200L
        private const val UPRIGHT_COOLDOWN_MS = 10_000L
    }
}

/**
 * Lifecycle-safe Android SensorManager wrapper driving [MotionGestureDetector].
 */
class MotionGestureSensorDriver(
    context: Context,
    private val detector: MotionGestureDetector = MotionGestureDetector(),
    private val onGestureDetected: (MotionGestureEvent) -> Unit,
) : SensorEventListener {
    private val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val sensorsAvailable: Boolean
        get() = accelerometer != null

    val hasGyroscope: Boolean
        get() = gyroscope != null

    @Volatile
    private var config = MotionGestureConfig()
    private var registered = false

    private val latestAccel = FloatArray(3) { if (it == 2) 9.81f else 0f }
    private val latestGyro = FloatArray(3)

    fun updateConfig(newConfig: MotionGestureConfig) {
        config = newConfig
        if (newConfig.anyEnabled && accelerometer != null) {
            if (!registered) {
                detector.reset()
                sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
                gyroscope?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
                registered = true
            }
        } else {
            release()
        }
    }

    fun release() {
        if (registered) {
            sensorManager?.unregisterListener(this)
            registered = false
        }
        detector.reset()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                latestAccel[0] = event.values[0]
                latestAccel[1] = event.values[1]
                latestAccel[2] = event.values[2]
                val trigger = detector.onSensorSample(
                    ax = latestAccel[0],
                    ay = latestAccel[1],
                    az = latestAccel[2],
                    gx = latestGyro[0],
                    gy = latestGyro[1],
                    gz = latestGyro[2],
                    timestampMillis = System.currentTimeMillis(),
                    config = config,
                )
                if (trigger != null) {
                    onGestureDetected(trigger)
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                latestGyro[0] = event.values[0]
                latestGyro[1] = event.values[1]
                latestGyro[2] = event.values[2]
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
