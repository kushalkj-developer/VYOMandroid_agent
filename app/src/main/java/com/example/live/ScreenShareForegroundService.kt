package com.example.live

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Play-policy compliant Android 14+ MediaProjection foreground service for Live Mode screen sharing.
 * Only started after explicit user consent from MediaProjectionManager.createScreenCaptureIntent().
 */
class ScreenShareForegroundService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            tearDownCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), fgsType)
        startCapture(resultCode, resultData)
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {
        tearDownCapture()
        val mgr = getSystemService(MediaProjectionManager::class.java) ?: return
        val projection = try {
            mgr.getMediaProjection(resultCode, resultData)
        } catch (_: Exception) {
            stopSelf()
            return
        } ?: run {
            stopSelf()
            return
        }

        mediaProjection = projection
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    tearDownCapture()
                    stopSelf()
                }
            },
            mainHandler,
        )

        val metrics = DisplayMetrics()
        val wm = getSystemService(WindowManager::class.java)
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(metrics)
        val rawW = metrics.widthPixels.coerceAtLeast(360)
        val rawH = metrics.heightPixels.coerceAtLeast(640)
        val scale = (MAX_CAPTURE_DIM.toFloat() / max(rawW, rawH).toFloat()).coerceAtMost(1f)
        val w = (rawW * scale).roundToInt().coerceAtLeast(180)
        val h = (rawH * scale).roundToInt().coerceAtLeast(180)
        val dpi = metrics.densityDpi.coerceAtLeast(160)

        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener(
            { r ->
                val img = try {
                    r.acquireLatestImage()
                } catch (_: Exception) {
                    null
                } ?: return@setOnImageAvailableListener
                try {
                    val plane = img.planes.firstOrNull() ?: return@setOnImageAvailableListener
                    val buffer: ByteBuffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * img.width
                    val padded = Bitmap.createBitmap(
                        img.width + rowPadding / pixelStride,
                        img.height,
                        Bitmap.Config.ARGB_8888,
                    )
                    padded.copyPixelsFromBuffer(buffer)
                    val cropped = if (rowPadding > 0) {
                        Bitmap.createBitmap(padded, 0, 0, img.width, img.height).also {
                            padded.recycle()
                        }
                    } else {
                        padded
                    }
                    ScreenShareBus.updateFrame(cropped)
                } catch (_: Exception) {
                    // Ignore transient capture frame error.
                } finally {
                    img.close()
                }
            },
            mainHandler,
        )

        virtualDisplay = projection.createVirtualDisplay(
            "JarvisLiveScreenShare",
            w,
            h,
            dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler,
        )
        ScreenShareBus.setActive(true)
    }

    private fun tearDownCapture() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
            // Already released.
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Exception) {
            // Already closed.
        }
        imageReader = null
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
            // Already stopped.
        }
        mediaProjection = null
        ScreenShareBus.setActive(false)
    }

    override fun onDestroy() {
        tearDownCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.live_screen_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        val pi = PendingIntent.getActivity(
            this,
            7201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.live_screen_notif_title))
            .setContentText(getString(R.string.live_screen_notif_body))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.live.ACTION_SCREEN_SHARE_START"
        const val ACTION_STOP = "com.example.live.ACTION_SCREEN_SHARE_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "jarvis_live_screen_share"
        private const val NOTIF_ID = 4205
        private const val MAX_CAPTURE_DIM = 960

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenShareForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenShareForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
            ScreenShareBus.setActive(false)
        }
    }
}

object ScreenShareBus {
    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    @Volatile
    private var latestBitmap: Bitmap? = null

    fun setActive(active: Boolean) {
        _isActive.value = active
        if (!active) latestBitmap = null
    }

    fun updateFrame(bitmap: Bitmap) {
        latestBitmap = bitmap
    }

    fun snapshotFrame(): Bitmap? = latestBitmap
}
