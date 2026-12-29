package com.example.wallpaper

import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.Display
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import com.example.system.NotificationFeedStore
import kotlin.math.atan2
import kotlin.math.min

/**
 * Native Android Live Wallpaper Service displaying the interactive 3D VYOM Voice Orb
 * across both the Home screen and Lock screen.
 *
 * Battery-first design:
 *  - Sensors & Choreographer loop run strictly while visible; 0% drain when screen is off or covered.
 *  - Adaptive FPS pacing: 60 FPS active/touch, 24–30 FPS calm idle, 15 FPS low-battery / Power Save.
 */
class VyomOrbWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VyomOrbEngine()

    inner class VyomOrbEngine : Engine(), Choreographer.FrameCallback, SensorEventListener {
        private val choreographer = Choreographer.getInstance()
        private val renderer by lazy { VyomOrb3DRenderer(density = resources.displayMetrics.density) }
        private val sensorManager by lazy { getSystemService(SensorManager::class.java) }
        private val powerManager by lazy { getSystemService(PowerManager::class.java) }
        private val displayManager by lazy { getSystemService(DisplayManager::class.java) }

        private val rotationMatrix = FloatArray(9)
        private val orientationAngles = FloatArray(3)
        private var baselinePitch = 0f
        private var baselineRoll = 0f
        private var hasBaseline = false
        private var rawTiltX = 0f
        private var rawTiltY = 0f

        private var isVisibleEngine = false
        private var isAmbient = false
        private var loopRunning = false
        private var sensorRegistered = false
        private var lastTickNanos = 0L
        private var lastDrawNanos = 0L
        private var lastBatteryReadMs = 0L
        private var cachedBatteryPct = 100
        private var surfaceWidth = 0
        private var surfaceHeight = 0

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false) // Pure passive wallpaper: zero touch interference on Home or Lock screen.
            VyomOrbLiveBridge.ensureLoaded(applicationContext)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width
            surfaceHeight = height
            drawSingleFrame()
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int,
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset)
            renderer.setPageOffset(xOffset)
        }

        override fun onTouchEvent(event: MotionEvent) {
            // Passive wallpaper mode: ignore touch input completely so desktop swipes & taps feel native.
            super.onTouchEvent(event)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isVisibleEngine = visible
            if (visible) {
                hasBaseline = false
                registerMotionSensor()
                startLoop()
            } else {
                stopLoop()
                unregisterMotionSensor()
                renderer.onTouchUp()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            stopLoop()
            unregisterMotionSensor()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            stopLoop()
            unregisterMotionSensor()
            renderer.release()
            super.onDestroy()
        }

        private fun startLoop() {
            if (loopRunning) return
            loopRunning = true
            lastTickNanos = 0L
            lastDrawNanos = 0L
            choreographer.postFrameCallback(this)
        }

        private fun stopLoop() {
            loopRunning = false
            choreographer.removeFrameCallback(this)
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!loopRunning || !isVisibleEngine) return

            val cfg = VyomOrbLiveBridge.config.value
            val snap = VyomOrbLiveBridge.currentSnapshot(applicationContext).copy(
                unreadCount = NotificationFeedStore.packageCounts.value.values.sum(),
            )
            val batteryPct = readBatteryPercentThrottled()
            val powerSave = powerManager?.isPowerSaveMode == true
            val lvl = (snap.audioLevel / 100f).coerceIn(0f, 1f)
            val profile = OrbStateProfile.forState(snap.state, lvl, cfg.batterySaverCap)
            val minInterval = if (isAmbient) {
                125_000_000L // ~8 FPS calm ambient
            } else {
                OrbGyroPhysics.targetFrameIntervalNanos(
                    profile = profile,
                    batteryPercent = batteryPct,
                    powerSaveMode = powerSave,
                    hasActiveTouchOrRipple = false,
                )
            }

            if (lastDrawNanos == 0L || minInterval == 0L || frameTimeNanos - lastDrawNanos >= minInterval) {
                val dt = if (lastTickNanos == 0L) 0.016f else (frameTimeNanos - lastTickNanos) / 1_000_000_000f
                lastTickNanos = frameTimeNanos
                lastDrawNanos = frameTimeNanos
                renderer.step(dt, rawTiltX, rawTiltY, cfg, snap)
                renderToSurface(cfg, snap, batteryPct)
            }

            choreographer.postFrameCallback(this)
        }

        private fun drawSingleFrame() {
            val cfg = VyomOrbLiveBridge.config.value
            val snap = VyomOrbLiveBridge.currentSnapshot(applicationContext).copy(
                unreadCount = NotificationFeedStore.packageCounts.value.values.sum(),
            )
            renderToSurface(cfg, snap, readBatteryPercentThrottled())
        }

        private fun renderToSurface(
            cfg: VyomOrbWallpaperConfig,
            snap: VyomOrbLiveSnapshot,
            batteryPct: Int,
        ) {
            val holder = surfaceHolder ?: return
            var canvas: android.graphics.Canvas? = null
            try {
                canvas = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: holder.lockCanvas()
                if (canvas != null) {
                    renderer.draw(
                        canvas = canvas,
                        width = canvas.width.toFloat(),
                        height = canvas.height.toFloat(),
                        config = cfg,
                        snapshot = snap,
                        batteryPercent = batteryPct,
                        ambientMode = isAmbient,
                    )
                }
            } finally {
                if (canvas != null) {
                    runCatching { holder.unlockCanvasAndPost(canvas) }
                }
            }
        }

        private fun registerMotionSensor() {
            if (sensorRegistered) return
            val sm = sensorManager ?: return
            val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
                ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                ?: return
            sensorRegistered = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }

        private fun unregisterMotionSensor() {
            if (!sensorRegistered) return
            sensorManager?.unregisterListener(this)
            sensorRegistered = false
            rawTiltX = 0f
            rawTiltY = 0f
        }

        override fun onSensorChanged(event: SensorEvent) {
            val rawPitch: Float
            val rawRoll: Float
            when (event.sensor.type) {
                Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    SensorManager.getOrientation(rotationMatrix, orientationAngles)
                    rawPitch = orientationAngles[1]
                    rawRoll = orientationAngles[2]
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    val ax = event.values[0]
                    val ay = event.values[1]
                    val az = event.values[2]
                    rawPitch = atan2(-ay.toDouble(), az.toDouble()).toFloat()
                    rawRoll = atan2(ax.toDouble(), az.toDouble()).toFloat()
                }
                else -> return
            }

            if (!hasBaseline) {
                baselinePitch = rawPitch
                baselineRoll = rawRoll
                hasBaseline = true
                return
            }

            // Drift baseline gently so holding phone at a new angle re-centers comfortably
            baselinePitch += (rawPitch - baselinePitch) * 0.015f
            baselineRoll += (rawRoll - baselineRoll) * 0.015f

            val deltaPitch = rawPitch - baselinePitch
            val deltaRoll = rawRoll - baselineRoll
            val rot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            val (remappedPitch, remappedRoll) = OrbGyroPhysics.remapForDisplayRotation(deltaPitch, deltaRoll, rot)

            rawTiltX = OrbGyroPhysics.applyDeadZoneAndClamp(remappedPitch)
            rawTiltY = OrbGyroPhysics.applyDeadZoneAndClamp(remappedRoll)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        private fun readBatteryPercentThrottled(): Int {
            val now = System.currentTimeMillis()
            if (now - lastBatteryReadMs < 30_000L) return cachedBatteryPct
            lastBatteryReadMs = now
            cachedBatteryPct = runCatching {
                val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) (level * 100 / scale) else -1
            }.getOrDefault(-1)
            return cachedBatteryPct
        }
    }
}
