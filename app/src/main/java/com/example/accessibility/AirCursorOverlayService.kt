package com.example.accessibility

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.MainActivity
import com.example.R
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Foreground camera service that tracks front-camera hand landmarks via MediaPipe
 * HandLandmarker (LIVE_STREAM mode), renders a glowing MK.II amber/gold VYOM reticle
 * cursor + gesture feedback badge in a non-touchable TYPE_APPLICATION_OVERLAY window
 * aligned 1:1 with real physical display coordinates, and dispatches full multi-gesture
 * actions through [ZioGestureAccessibilityService].
 */
class AirCursorOverlayService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tracker = AirHandMouseTracker()
    private val landmarkerLock = Any()

    private var windowManager: WindowManager? = null
    private var reticleView: AirCursorReticleView? = null
    private var reticleParams: WindowManager.LayoutParams? = null
    private var overlayAttached = false

    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraExecutor: ExecutorService? = null
    private var handLandmarker: HandLandmarker? = null

    @Volatile
    private var isShuttingDown = false
    @Volatile
    private var lastStopStatusText = "Off"
    private var lastFrameTimestampMs = 0L

    private var cursorX = 540f
    private var cursorY = 960f
    private var screenWidthPx = 1080
    private var screenHeightPx = 2200
    private var density = 2f

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        ZioGestureAccessibilityService.setHostContext(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        density = resources.displayMetrics.density.coerceAtLeast(1f)
        updateScreenBounds()
        cursorX = screenWidthPx * 0.5f
        cursorY = screenHeightPx * 0.5f
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || intent?.action == ACTION_POWER_OFF) {
            val status = if (intent.action == ACTION_POWER_OFF) {
                AirHandMouseController.state.value.statusText.ifBlank { "Powered off" }
            } else {
                "Off"
            }
            tearDownAndStop(status)
            return START_NOT_STICKY
        }

        val alreadyTracking = !isShuttingDown && handLandmarker != null && overlayAttached
        if (intent?.action == ACTION_PROMOTE_LIVE && alreadyTracking) {
            AirHandMouseController.applyIntentOverridesAndLoadPrefs(this, intent)
            AirHandMouseController.onServiceRunningChanged(
                running = true,
                statusText = "Tracking front camera",
            )
            return START_NOT_STICKY
        }

        // Reload persisted prefs + any Intent extras so background launches never lose extraGesturesEnabled.
        AirHandMouseController.applyIntentOverridesAndLoadPrefs(this, intent)

        if (!hasCameraPermission() || !canDrawOverlays()) {
            AirHandMouseController.onServiceRunningChanged(
                running = false,
                statusText = "Camera and Overlay permissions are required.",
            )
            stopSelf()
            return START_NOT_STICKY
        }

        val modelFile = HandLandmarkerModelManager.modelFile(this)
        if (!HandLandmarkerModelManager.isModelReady(this)) {
            AirHandMouseController.onServiceRunningChanged(
                running = false,
                statusText = "Hand Landmarker model missing.",
            )
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        } catch (e: Throwable) {
            AirHandMouseController.onServiceRunningChanged(
                running = false,
                statusText = e.message ?: "Camera foreground start blocked by system",
            )
            stopSelf()
            return START_NOT_STICKY
        }

        val isFreshStart = !alreadyTracking
        isShuttingDown = false
        if (isFreshStart) {
            tracker.reset()
        }
        updateScreenBounds()
        attachCursorOverlay()

        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        if (handLandmarker == null) {
            if (!initHandLandmarker(modelFile)) {
                tearDownAndStop("Failed to initialize Hand Landmarker.")
                return START_NOT_STICKY
            }
        }
        if (isFreshStart) {
            startFrontCameraTracking()
        }
        AirHandMouseController.onServiceRunningChanged(
            running = true,
            statusText = "Tracking front camera",
        )
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseAllResources()
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        if (AirHandMouseController.state.value.running) {
            AirHandMouseController.onServiceRunningChanged(running = false, statusText = lastStopStatusText)
        }
        super.onDestroy()
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun canDrawOverlays(): Boolean {
        return try {
            Settings.canDrawOverlays(this)
        } catch (_: Exception) {
            false
        }
    }

    private fun updateScreenBounds() {
        val (w, h) = ZioGestureAccessibilityService.getRealScreenBounds(this)
        screenWidthPx = w
        screenHeightPx = h
    }

    private fun initHandLandmarker(modelFile: java.io.File): Boolean {
        return try {
            val modelBuffer: ByteBuffer = FileInputStream(modelFile).use { fis ->
                fis.channel.use { channel ->
                    channel.map(FileChannel.MapMode.READ_ONLY, 0L, channel.size())
                }
            }
            val baseOptions = BaseOptions.builder()
                .setModelAssetBuffer(modelBuffer)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.7f)
                .setMinTrackingConfidence(0.7f)
                .setResultListener { result, _ ->
                    onHandLandmarkerResult(result)
                }
                .setErrorListener { error ->
                    if (!isShuttingDown) {
                        AirHandMouseController.onServiceRunningChanged(
                            running = true,
                            statusText = error.message ?: "Hand tracker warning",
                        )
                    }
                }
                .build()

            synchronized(landmarkerLock) {
                handLandmarker?.close()
                handLandmarker = HandLandmarker.createFromOptions(this, options)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun startFrontCameraTracking() {
        val executor = cameraExecutor ?: Executors.newSingleThreadExecutor().also { cameraExecutor = it }
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener(
            {
                if (isShuttingDown) return@addListener
                try {
                    val provider = providerFuture.get()
                    cameraProvider = provider

                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                        .also { useCase ->
                            useCase.setAnalyzer(executor) { imageProxy ->
                                if (isShuttingDown) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                try {
                                    val rawBitmap = imageProxy.toBitmap()
                                    val rotation = imageProxy.imageInfo.rotationDegrees
                                    val uprightBitmap = rotateAndScaleIfNeeded(rawBitmap, rotation, maxDim = 640)
                                    val mpImage = BitmapImageBuilder(uprightBitmap).build()
                                    val nowMs = SystemClock.uptimeMillis()
                                    val monotonicTs = maxOf(nowMs, lastFrameTimestampMs + 1L)
                                    lastFrameTimestampMs = monotonicTs
                                    synchronized(landmarkerLock) {
                                        if (!isShuttingDown) {
                                            handLandmarker?.detectAsync(mpImage, monotonicTs)
                                        }
                                    }
                                    if (uprightBitmap !== rawBitmap && !uprightBitmap.isRecycled) {
                                        uprightBitmap.recycle()
                                    }
                                    if (!rawBitmap.isRecycled) {
                                        rawBitmap.recycle()
                                    }
                                } catch (_: Throwable) {
                                    // Ignore transient frame failures.
                                } finally {
                                    imageProxy.close()
                                }
                            }
                        }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        analysis,
                    )
                } catch (e: Throwable) {
                    AirHandMouseController.onServiceRunningChanged(
                        running = false,
                        statusText = e.message ?: "Front camera unavailable",
                    )
                    tearDownAndStop()
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun rotateAndScaleIfNeeded(source: Bitmap, rotationDegrees: Int, maxDim: Int): Bitmap {
        val largest = maxOf(source.width, source.height).coerceAtLeast(1)
        val scale = if (largest > maxDim) maxDim.toFloat() / largest.toFloat() else 1f
        if (rotationDegrees == 0 && scale >= 0.99f) return source

        val matrix = Matrix()
        if (scale < 0.99f) {
            matrix.postScale(scale, scale)
        }
        if (rotationDegrees != 0) {
            matrix.postRotate(rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun onHandLandmarkerResult(result: HandLandmarkerResult) {
        if (isShuttingDown) return
        val firstHand = result.landmarks().firstOrNull()
        if (firstHand == null || firstHand.size < AirHandMouseTracker.MIN_LANDMARK_COUNT) {
            AirHandMouseController.onHandStateUpdated(
                handDetected = false,
                isPinched = false,
                mode = AirHandMode.CURSOR,
                powerOffProgress = 0f,
            )
            mainHandler.post {
                reticleView?.setTrackingState(
                    active = false,
                    pinched = false,
                    mode = AirHandMode.CURSOR,
                    preferBadgeOnLeft = cursorX > screenWidthPx * 0.65f,
                    powerOffProgress = 0f,
                )
            }
            return
        }

        val points = firstHand.map { lm ->
            HandLandmarkPoint(x = lm.x(), y = lm.y(), z = lm.z())
        }

        updateScreenBounds()
        val config = AirHandMouseController.currentConfig()
        val nowMs = SystemClock.uptimeMillis()
        val update = tracker.processHandLandmarks(
            landmarks = points,
            screenWidth = screenWidthPx.toFloat(),
            screenHeight = screenHeightPx.toFloat(),
            density = density,
            timestampMs = nowMs,
            config = config,
        )

        AirHandMouseController.onHandStateUpdated(
            handDetected = true,
            isPinched = update.isPinched,
            mode = update.mode,
            gestureLabel = update.gestureEvent?.badgeLabel,
            powerOffProgress = update.powerOffProgress,
        )

        mainHandler.post {
            if (isShuttingDown) return@post
            if (update.gestureEvent is AirGestureEvent.PowerOff) {
                handlePowerOffShutdown(config.powerOffSign)
                return@post
            }
            if (update.shouldMoveCursor) {
                cursorX = update.cursorX
                cursorY = update.cursorY
                moveReticleWindow(cursorX, cursorY)
            }
            reticleView?.setTrackingState(
                active = true,
                pinched = update.isPinched,
                mode = update.mode,
                preferBadgeOnLeft = cursorX > screenWidthPx * 0.65f,
                powerOffProgress = update.powerOffProgress,
            )
            update.gestureEvent?.let { event ->
                reticleView?.triggerGestureFeedback(
                    label = event.badgeLabel,
                    showClickPulse = event is AirGestureEvent.Tap || event is AirGestureEvent.LongPress,
                )
                dispatchAirGesture(event)
            }
        }
    }

    private fun handlePowerOffShutdown(sign: PowerOffSign) {
        if (isShuttingDown) return
        val statusMsg = "Powered off (${sign.label})"
        lastStopStatusText = statusMsg
        releaseAllResources()
        AirHandMouseController.onPowerOffGesture(
            context = applicationContext,
            reason = statusMsg,
            playFeedback = true,
            stopOverlayService = false,
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun dispatchAirGesture(event: AirGestureEvent) {
        if (event is AirGestureEvent.PowerOff) {
            handlePowerOffShutdown(AirHandMouseController.currentConfig().powerOffSign)
            return
        }
        // Count every Air Hand Mouse gesture (TAP, HOLD, DRAGGING/GRAB, SCROLL, SWIPE, BACK, HOME, RECENTS)
        // as valid Auto-Wake input so the 10s countdown cancels seamlessly without restarting CameraX.
        AutoWakeController.onAirMouseGestureEvent(applicationContext, event)

        val w = screenWidthPx.toFloat()
        val h = screenHeightPx.toFloat()
        when (event) {
            is AirGestureEvent.Tap -> ZioGestureAccessibilityService.performTap(event.x, event.y)
            is AirGestureEvent.LongPress -> ZioGestureAccessibilityService.performLongPress(event.x, event.y)
            AirGestureEvent.Grab -> Unit
            AirGestureEvent.ScrollDown -> ZioGestureAccessibilityService.performSwipe(
                startX = w * 0.5f,
                startY = h * 0.72f,
                endX = w * 0.5f,
                endY = h * 0.28f,
                durationMs = ZioGestureAccessibilityService.DEFAULT_SWIPE_DURATION_MS,
            )
            AirGestureEvent.ScrollUp -> ZioGestureAccessibilityService.performSwipe(
                startX = w * 0.5f,
                startY = h * 0.28f,
                endX = w * 0.5f,
                endY = h * 0.72f,
                durationMs = ZioGestureAccessibilityService.DEFAULT_SWIPE_DURATION_MS,
            )
            AirGestureEvent.SwipeLeft -> ZioGestureAccessibilityService.performSwipe(
                startX = w * 0.78f,
                startY = h * 0.5f,
                endX = w * 0.22f,
                endY = h * 0.5f,
                durationMs = ZioGestureAccessibilityService.DEFAULT_SWIPE_DURATION_MS,
            )
            AirGestureEvent.SwipeRight -> ZioGestureAccessibilityService.performSwipe(
                startX = w * 0.22f,
                startY = h * 0.5f,
                endX = w * 0.78f,
                endY = h * 0.5f,
                durationMs = ZioGestureAccessibilityService.DEFAULT_SWIPE_DURATION_MS,
            )
            AirGestureEvent.Back -> ZioGestureAccessibilityService.performBack()
            AirGestureEvent.Home -> ZioGestureAccessibilityService.performHome()
            AirGestureEvent.Recents -> ZioGestureAccessibilityService.performRecents()
            AirGestureEvent.PowerOff -> Unit
        }
    }

    private fun attachCursorOverlay() {
        if (overlayAttached || !canDrawOverlays()) return
        val wm = windowManager ?: return
        val viewW = (RETICLE_WINDOW_W_DP * density).roundToInt()
        val viewH = (RETICLE_WINDOW_H_DP * density).roundToInt()
        val halfW = viewW / 2
        val halfH = viewH / 2

        val view = AirCursorReticleView(this)
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            viewW,
            viewH,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cursorX - halfW).roundToInt()
            y = (cursorY - halfH).roundToInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            wm.addView(view, params)
            reticleView = view
            reticleParams = params
            overlayAttached = true
        } catch (_: Exception) {
            overlayAttached = false
            reticleView = null
            reticleParams = null
        }
    }

    private fun moveReticleWindow(x: Float, y: Float) {
        if (!overlayAttached) return
        val wm = windowManager ?: return
        val view = reticleView ?: return
        val params = reticleParams ?: return
        val halfW = params.width / 2
        val halfH = params.height / 2
        params.x = (x - halfW).roundToInt()
        params.y = (y - halfH).roundToInt()
        try {
            wm.updateViewLayout(view, params)
        } catch (_: Exception) {
            // View detached during shutdown.
        }
    }

    private fun tearDownAndStop(statusText: String = "Off") {
        lastStopStatusText = statusText
        releaseAllResources()
        AirHandMouseController.onServiceRunningChanged(running = false, statusText = statusText)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseAllResources() {
        isShuttingDown = true
        mainHandler.removeCallbacksAndMessages(null)

        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        cameraProvider = null

        try {
            cameraExecutor?.shutdownNow()
        } catch (_: Exception) {
        }
        cameraExecutor = null

        synchronized(landmarkerLock) {
            try {
                handLandmarker?.close()
            } catch (_: Exception) {
            }
            handLandmarker = null
        }

        val wm = windowManager
        val view = reticleView
        if (wm != null && view != null && overlayAttached) {
            try {
                wm.removeViewImmediate(view)
            } catch (_: Exception) {
                try {
                    wm.removeView(view)
                } catch (_: Exception) {
                }
            }
        }
        overlayAttached = false
        reticleView = null
        reticleParams = null
        tracker.reset()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.air_mouse_title),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.air_mouse_notif_body)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, AirCursorOverlayService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.air_mouse_notif_title))
            .setContentText(getString(R.string.air_mouse_notif_body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.air_mouse_stop_action),
                stopIntent,
            )
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.accessibility.ACTION_START_AIR_CURSOR"
        const val ACTION_PROMOTE_LIVE = "com.example.accessibility.ACTION_PROMOTE_AIR_CURSOR_LIVE"
        const val ACTION_STOP = "com.example.accessibility.ACTION_STOP_AIR_CURSOR"
        const val ACTION_POWER_OFF = "com.example.accessibility.ACTION_POWER_OFF_AIR_CURSOR"
        const val EXTRA_SMOOTHING_ALPHA = "extra_air_smoothing_alpha"
        const val EXTRA_PINCH_THRESHOLD = "extra_air_pinch_threshold"
        const val EXTRA_EXTRA_GESTURES_ENABLED = "extra_air_extra_gestures_enabled"
        const val EXTRA_ENABLE_EXTRA_GESTURES = "extra_air_enable_extra_gestures"
        const val EXTRA_POWER_OFF_SIGN = "extra_air_power_off_sign"
        const val EXTRA_NO_HAND_IDLE_TIMEOUT_SEC = "extra_air_no_hand_idle_timeout_sec"
        const val EXTRA_STARTED_FOR_WAKE_WINDOW = "extra_air_started_for_wake_window"
        private const val CHANNEL_ID = "zio_air_hand_mouse_channel"
        private const val NOTIFICATION_ID = 4190
        private const val RETICLE_WINDOW_W_DP = 212
        private const val RETICLE_WINDOW_H_DP = 96
    }
}

/**
 * Lightweight MK.II glowing amber/gold reticle cursor View with expanding click ripple
 * and brief glowing gesture feedback badge (`TAP`, `HOLD`, `SCROLL ↑`, `BACK`, `HOME`, etc.).
 */
private class AirCursorReticleView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density.coerceAtLeast(1f)
    private var trackingActive = false
    private var pinched = false
    private var activeMode = AirHandMode.CURSOR
    private var preferBadgeOnLeft = false
    private var powerOffProgress = 0f

    private var clickPulseStartMs = 0L
    private var feedbackLabel: String = ""
    private var feedbackStartMs = 0L

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val countdownArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * density
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val badgeRect = RectF()
    private val arcRect = RectF()

    fun setTrackingState(
        active: Boolean,
        pinched: Boolean,
        mode: AirHandMode,
        preferBadgeOnLeft: Boolean,
        powerOffProgress: Float = 0f,
    ) {
        val clamped = powerOffProgress.coerceIn(0f, 1f)
        if (this.trackingActive != active ||
            this.pinched != pinched ||
            this.activeMode != mode ||
            this.preferBadgeOnLeft != preferBadgeOnLeft ||
            kotlin.math.abs(this.powerOffProgress - clamped) >= 0.01f
        ) {
            this.trackingActive = active
            this.pinched = pinched
            this.activeMode = mode
            this.preferBadgeOnLeft = preferBadgeOnLeft
            this.powerOffProgress = clamped
            invalidate()
        }
    }

    fun triggerGestureFeedback(label: String, showClickPulse: Boolean) {
        val now = SystemClock.uptimeMillis()
        feedbackLabel = label
        feedbackStartMs = now
        if (showClickPulse) {
            clickPulseStartMs = now
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val alphaScale = if (trackingActive) 1f else 0.42f

        // Ambient amber glow
        val glowR = 24f * density
        glowPaint.shader = RadialGradient(
            cx,
            cy,
            glowR,
            intArrayOf(
                Color.argb((125 * alphaScale).roundToInt(), 255, 179, 0),
                Color.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, glowR, glowPaint)

        // Outer MK.II tactical reticle ring + crosshair ticks (highlights during Pinch & Drag scrolling)
        val ringR = when {
            activeMode == AirHandMode.DRAGGING -> 17f
            pinched -> 11f
            else -> 15f
        } * density
        ringPaint.color = when (activeMode) {
            AirHandMode.DRAGGING -> Color.argb((245 * alphaScale).roundToInt(), 255, 224, 130)
            AirHandMode.FIST_HOLDING -> Color.argb((245 * alphaScale).roundToInt(), 255, 160, 0)
            else -> Color.argb((235 * alphaScale).roundToInt(), 255, 193, 7)
        }
        ringPaint.strokeWidth = (if (activeMode == AirHandMode.DRAGGING) 2.6f else 2.2f) * density
        canvas.drawCircle(cx, cy, ringR, ringPaint)

        val tickInner = ringR + 2.5f * density
        val tickOuter = ringR + 7f * density
        canvas.drawLine(cx - tickOuter, cy, cx - tickInner, cy, ringPaint)
        canvas.drawLine(cx + tickInner, cy, cx + tickOuter, cy, ringPaint)
        canvas.drawLine(cx, cy - tickOuter, cx, cy - tickInner, ringPaint)
        canvas.drawLine(cx, cy + tickInner, cx, cy + tickOuter, ringPaint)

        // Inner dot
        corePaint.color = if (pinched) {
            Color.argb(255, 255, 243, 176)
        } else {
            Color.argb((240 * alphaScale).roundToInt(), 255, 213, 79)
        }
        canvas.drawCircle(cx, cy, (if (pinched) 5.5f else 4.2f) * density, corePaint)

        var needsNextFrame = false
        val now = SystemClock.uptimeMillis()

        // Expanding gold pulse ring on click/hold
        if (clickPulseStartMs > 0L) {
            val elapsed = now - clickPulseStartMs
            val durationMs = 280L
            if (elapsed <= durationMs) {
                val t = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val pulseAlpha = ((1f - t) * 245f).roundToInt().coerceIn(0, 255)
                val pulseRadius = (12f + 26f * t) * density
                pulsePaint.color = Color.argb(pulseAlpha, 255, 215, 64)
                pulsePaint.strokeWidth = (3.4f - 1.8f * t) * density
                canvas.drawCircle(cx, cy, pulseRadius, pulsePaint)
                needsNextFrame = true
            } else {
                clickPulseStartMs = 0L
            }
        }

        val isPowerOffHolding = activeMode == AirHandMode.POWER_OFF_HOLDING && powerOffProgress > 0f
        if (isPowerOffHolding) {
            val t = powerOffProgress.coerceIn(0f, 1f)
            val r = (255).coerceIn(0, 255)
            val g = (193f + (69f - 193f) * t).roundToInt().coerceIn(0, 255)
            val b = (7f + (58f - 7f) * t).roundToInt().coerceIn(0, 255)
            val holdColor = Color.argb(250, r, g, b)

            val arcR = 22f * density
            arcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
            countdownArcPaint.color = Color.argb(90, 255, 193, 7)
            countdownArcPaint.strokeWidth = 3.2f * density
            canvas.drawArc(arcRect, 0f, 360f, false, countdownArcPaint)

            countdownArcPaint.color = holdColor
            countdownArcPaint.strokeWidth = 3.8f * density
            canvas.drawArc(arcRect, -90f, 360f * t, false, countdownArcPaint)

            // Persistent POWER OFF badge next to reticle while holding
            val label = AirGestureEvent.PowerOff.badgeLabel
            val textW = badgeTextPaint.measureText(label)
            val pillW = (textW + 18f * density).coerceAtLeast(66f * density)
            val pillH = 22f * density
            val gap = 28f * density
            val left = if (preferBadgeOnLeft) cx - gap - pillW else cx + gap
            val top = cy - pillH * 0.5f
            badgeRect.set(left, top, left + pillW, top + pillH)

            badgeBgPaint.color = Color.argb(235, 28, 10, 10)
            badgeBorderPaint.color = holdColor
            badgeTextPaint.color = Color.argb(255, 255, 224, 210)
            val cornerR = 8f * density
            canvas.drawRoundRect(badgeRect, cornerR, cornerR, badgeBgPaint)
            canvas.drawRoundRect(badgeRect, cornerR, cornerR, badgeBorderPaint)
            val fm = badgeTextPaint.fontMetrics
            val baseline = badgeRect.centerY() - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(label, badgeRect.centerX(), baseline, badgeTextPaint)
        } else if (feedbackLabel.isNotEmpty() && feedbackStartMs > 0L) {
            // Glowing amber gesture feedback badge beside reticle (fades out after ~900ms)
            val elapsed = now - feedbackStartMs
            val durationMs = 900L
            if (elapsed <= durationMs) {
                val fadeT = ((elapsed - 520L).coerceAtLeast(0L).toFloat() / 380f).coerceIn(0f, 1f)
                val badgeAlphaScale = 1f - fadeT
                val textW = badgeTextPaint.measureText(feedbackLabel)
                val pillW = (textW + 16f * density).coerceAtLeast(40f * density)
                val pillH = 22f * density
                val gap = 24f * density

                val left = if (preferBadgeOnLeft) cx - gap - pillW else cx + gap
                val top = cy - pillH * 0.5f
                badgeRect.set(left, top, left + pillW, top + pillH)

                badgeBgPaint.color = Color.argb((225 * badgeAlphaScale).roundToInt(), 16, 13, 8)
                badgeBorderPaint.color = Color.argb((235 * badgeAlphaScale).roundToInt(), 255, 193, 7)
                badgeTextPaint.color = Color.argb((255 * badgeAlphaScale).roundToInt(), 255, 224, 130)

                val cornerR = 8f * density
                canvas.drawRoundRect(badgeRect, cornerR, cornerR, badgeBgPaint)
                canvas.drawRoundRect(badgeRect, cornerR, cornerR, badgeBorderPaint)

                val fm = badgeTextPaint.fontMetrics
                val baseline = badgeRect.centerY() - (fm.ascent + fm.descent) * 0.5f
                canvas.drawText(feedbackLabel, badgeRect.centerX(), baseline, badgeTextPaint)
                needsNextFrame = true
            } else {
                feedbackLabel = ""
                feedbackStartMs = 0L
            }
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }
}
