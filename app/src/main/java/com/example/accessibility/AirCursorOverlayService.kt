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
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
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
 * HandLandmarker (LIVE_STREAM mode), renders a glowing MK.II amber/gold Z.I.O reticle
 * cursor in a non-touchable TYPE_APPLICATION_OVERLAY window, and dispatches instant 50ms
 * pinch clicks via [ZioGestureAccessibilityService.performTap].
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
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        density = resources.displayMetrics.density.coerceAtLeast(1f)
        updateScreenBounds()
        cursorX = screenWidthPx * 0.5f
        cursorY = screenHeightPx * 0.5f
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            tearDownAndStop()
            return START_NOT_STICKY
        }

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
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)

        isShuttingDown = false
        tracker.reset()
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
        startFrontCameraTracking()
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
        AirHandMouseController.onServiceRunningChanged(running = false, statusText = "Off")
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
        val wm = windowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) {
                screenWidthPx = bounds.width()
                screenHeightPx = bounds.height()
                return
            }
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)
        screenWidthPx = dm.widthPixels.coerceAtLeast(resources.displayMetrics.widthPixels.coerceAtLeast(1080))
        screenHeightPx = dm.heightPixels.coerceAtLeast(resources.displayMetrics.heightPixels.coerceAtLeast(2200))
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
        if (firstHand == null || firstHand.size <= AirHandMouseTracker.LANDMARK_PALM_CENTER) {
            AirHandMouseController.onHandStateUpdated(handDetected = false, isPinched = false)
            mainHandler.post {
                reticleView?.setTrackingActive(active = false, pinched = false)
            }
            return
        }

        val palm = firstHand[AirHandMouseTracker.LANDMARK_PALM_CENTER]
        val indexTip = firstHand[AirHandMouseTracker.LANDMARK_INDEX_TIP]
        val thumbTip = firstHand[AirHandMouseTracker.LANDMARK_THUMB_TIP]

        updateScreenBounds()
        val config = AirHandMouseController.currentConfig()
        val update = tracker.processLandmarks(
            palmX = palm.x(),
            palmY = palm.y(),
            indexTipX = indexTip.x(),
            indexTipY = indexTip.y(),
            thumbTipX = thumbTip.x(),
            thumbTipY = thumbTip.y(),
            screenWidth = screenWidthPx.toFloat(),
            screenHeight = screenHeightPx.toFloat(),
            density = density,
            config = config,
        )

        AirHandMouseController.onHandStateUpdated(
            handDetected = true,
            isPinched = update.isPinched,
        )

        mainHandler.post {
            if (isShuttingDown) return@post
            if (update.shouldMoveCursor) {
                cursorX = update.cursorX
                cursorY = update.cursorY
                moveReticleWindow(cursorX, cursorY)
            }
            reticleView?.setTrackingActive(active = true, pinched = update.isPinched)
            if (update.pinchTriggered) {
                reticleView?.triggerClickPulse()
                ZioGestureAccessibilityService.performTap(cursorX, cursorY)
            }
        }
    }

    private fun attachCursorOverlay() {
        if (overlayAttached || !canDrawOverlays()) return
        val wm = windowManager ?: return
        val viewSizePx = (RETICLE_WINDOW_DP * density).roundToInt()
        val halfSize = viewSizePx / 2

        val view = AirCursorReticleView(this)
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            viewSizePx,
            viewSizePx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cursorX - halfSize).roundToInt()
            y = (cursorY - halfSize).roundToInt()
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
        val halfSize = params.width / 2
        params.x = (x - halfSize).roundToInt()
        params.y = (y - halfSize).roundToInt()
        try {
            wm.updateViewLayout(view, params)
        } catch (_: Exception) {
            // View detached during shutdown.
        }
    }

    private fun tearDownAndStop(statusText: String = "Off") {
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
        const val ACTION_STOP = "com.example.accessibility.ACTION_STOP_AIR_CURSOR"
        private const val CHANNEL_ID = "zio_air_hand_mouse_channel"
        private const val NOTIFICATION_ID = 4190
        private const val RETICLE_WINDOW_DP = 84
    }
}

/**
 * Lightweight MK.II glowing amber/gold reticle cursor View with expanding gold click ripple.
 */
private class AirCursorReticleView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density.coerceAtLeast(1f)
    private var trackingActive = false
    private var pinched = false
    private var clickPulseStartMs = 0L

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    fun setTrackingActive(active: Boolean, pinched: Boolean) {
        if (this.trackingActive != active || this.pinched != pinched) {
            this.trackingActive = active
            this.pinched = pinched
            invalidate()
        }
    }

    fun triggerClickPulse() {
        clickPulseStartMs = SystemClock.uptimeMillis()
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
                Color.argb((120 * alphaScale).roundToInt(), 255, 179, 0),
                Color.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, glowR, glowPaint)

        // Outer MK.II tactical reticle ring + 4 crosshair ticks
        val ringR = (if (pinched) 11f else 15f) * density
        ringPaint.color = Color.argb((235 * alphaScale).roundToInt(), 255, 193, 7)
        ringPaint.strokeWidth = 2.2f * density
        canvas.drawCircle(cx, cy, ringR, ringPaint)

        val tickInner = ringR + 2.5f * density
        val tickOuter = ringR + 7f * density
        canvas.drawLine(cx - tickOuter, cy, cx - tickInner, cy, ringPaint)
        canvas.drawLine(cx + tickInner, cy, cx + tickOuter, cy, ringPaint)
        canvas.drawLine(cx, cy - tickOuter, cx, cy - tickInner, ringPaint)
        canvas.drawLine(cx, cy + tickInner, cx, cy + tickOuter, ringPaint)

        // Bright gold inner cursor point
        corePaint.color = if (pinched) {
            Color.argb(255, 255, 243, 176)
        } else {
            Color.argb((240 * alphaScale).roundToInt(), 255, 213, 79)
        }
        canvas.drawCircle(cx, cy, (if (pinched) 5.5f else 4.2f) * density, corePaint)

        // Expanding gold pulse ring when pinch click fires
        if (clickPulseStartMs > 0L) {
            val elapsed = SystemClock.uptimeMillis() - clickPulseStartMs
            val durationMs = 280L
            if (elapsed <= durationMs) {
                val t = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val pulseAlpha = ((1f - t) * 245f).roundToInt().coerceIn(0, 255)
                val pulseRadius = (12f + 26f * t) * density
                pulsePaint.color = Color.argb(pulseAlpha, 255, 215, 64)
                pulsePaint.strokeWidth = (3.4f - 1.8f * t) * density
                canvas.drawCircle(cx, cy, pulseRadius, pulsePaint)
                postInvalidateOnAnimation()
            } else {
                clickPulseStartMs = 0L
            }
        }
    }
}
