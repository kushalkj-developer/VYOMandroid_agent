package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.system.UnlockBriefingEngine

/**
 * Dedicated AccessibilityService for executing Air Hand Mouse gestures anywhere on Android:
 * - performTap(x, y) -> 80ms stroke
 * - performLongPress(x, y) -> 600ms stroke
 * - performSwipe(startX, startY, endX, endY, durationMs = 260L)
 * - performBack() / performHome() / performRecents() -> performGlobalAction(...)
 *
 * Also hosts a dynamically registered unlock/screen-off receiver for VYOM's optional
 * Auto-Wake on Unlock (10s window) feature (Android 14+ compliant).
 *
 * All dispatchGesture / performGlobalAction calls are marshaled onto the Main Thread and
 * clamped strictly inside physical screen bounds (1f..realWidth-1f, 1f..realHeight-1f).
 */
class ZioGestureAccessibilityService : AccessibilityService() {

    private var unlockReceiverRegistered = false

    private val unlockScreenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = context?.applicationContext ?: applicationContext
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> UnlockBriefingEngine.onScreenOn(ctx)
                Intent.ACTION_USER_PRESENT -> {
                    AutoWakeController.onUserUnlocked(ctx)
                    UnlockBriefingEngine.onUserUnlocked(ctx)
                }
                Intent.ACTION_SCREEN_OFF -> AutoWakeController.onScreenOff(ctx)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        appContext = applicationContext
        AutoWakeController.init(applicationContext)
        registerUnlockReceiver()
        Log.i(TAG, "ZioGestureAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive gesture-only service; no window tree inspection needed.
    }

    override fun onInterrupt() {
        // No transient state to tear down.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        unregisterUnlockReceiver()
        AutoWakeController.onScreenOff(applicationContext)
        if (instance === this) {
            instance = null
        }
        Log.i(TAG, "ZioGestureAccessibilityService unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        unregisterUnlockReceiver()
        AutoWakeController.onScreenOff(applicationContext)
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                unlockScreenReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            unlockReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register unlock/screen receiver: ${t.message}")
        }
    }

    private fun unregisterUnlockReceiver() {
        if (!unlockReceiverRegistered) return
        try {
            unregisterReceiver(unlockScreenReceiver)
        } catch (_: Throwable) {
        }
        unlockReceiverRegistered = false
    }

    internal fun dispatchGestureWithCallback(
        path: Path,
        durationMs: Long,
        label: String,
    ) {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L)))
            .build()
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                Log.d(TAG, "$label completed (${durationMs}ms)")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                Log.w(TAG, "$label cancelled by system")
                notifyFailure(applicationContext, "$label gesture cancelled by system")
            }
        }
        val dispatched = try {
            dispatchGesture(gesture, callback, mainHandler)
        } catch (t: Throwable) {
            Log.e(TAG, "$label dispatch exception: ${t.message}", t)
            false
        }
        if (!dispatched) {
            Log.w(TAG, "$label dispatchGesture returned false")
            notifyFailure(applicationContext, "$label failed: system rejected gesture")
        }
    }

    companion object {
        private const val TAG = "ZioGestureA11y"
        const val TAP_DURATION_MS = 80L
        const val LONG_PRESS_DURATION_MS = 600L
        const val DEFAULT_SWIPE_DURATION_MS = 260L
        private const val TOAST_COOLDOWN_MS = 3500L

        @Volatile
        var instance: ZioGestureAccessibilityService? = null
            private set

        @Volatile
        private var appContext: Context? = null

        @Volatile
        private var lastToastMs = 0L

        private val mainHandler = Handler(Looper.getMainLooper())

        @JvmStatic
        fun currentService(): ZioGestureAccessibilityService? = instance

        @JvmStatic
        fun setHostContext(context: Context) {
            appContext = context.applicationContext
        }

        @JvmStatic
        fun getRealScreenBounds(context: Context): Pair<Int, Int> {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.maximumWindowMetrics.bounds
                if (bounds.width() > 0 && bounds.height() > 0) {
                    return bounds.width() to bounds.height()
                }
            }
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(dm)
            val w = dm.widthPixels.coerceAtLeast(context.resources.displayMetrics.widthPixels.coerceAtLeast(1080))
            val h = dm.heightPixels.coerceAtLeast(context.resources.displayMetrics.heightPixels.coerceAtLeast(2200))
            return w to h
        }

        private fun clampPoint(context: Context, x: Float, y: Float): Pair<Float, Float> {
            val (w, h) = getRealScreenBounds(context)
            val cx = x.coerceIn(1f, (w - 1).toFloat())
            val cy = y.coerceIn(1f, (h - 1).toFloat())
            return cx to cy
        }

        private fun notifyFailure(context: Context?, message: String) {
            val ctx = context ?: appContext ?: return
            val now = System.currentTimeMillis()
            if (now - lastToastMs < TOAST_COOLDOWN_MS) return
            lastToastMs = now
            mainHandler.post {
                try {
                    Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
                } catch (_: Throwable) {
                }
            }
        }

        private fun runOnMain(block: () -> Unit) {
            mainHandler.post(block)
        }

        @JvmStatic
        fun performTap(x: Float, y: Float): Boolean {
            if (!x.isFinite() || !y.isFinite()) return false
            val targetService = instance
            val fallbackService = if (targetService == null) ScreenControlBus.currentService() else null
            if (targetService == null && fallbackService == null) {
                Log.w(TAG, "performTap skipped: Accessibility Service not connected (instance == null)")
                notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                return false
            }
            runOnMain {
                val svc = instance
                if (svc != null) {
                    val (cx, cy) = clampPoint(svc, x, y)
                    val path = Path().apply { moveTo(cx, cy) }
                    svc.dispatchGestureWithCallback(path, TAP_DURATION_MS, "Tap")
                } else {
                    val fb = ScreenControlBus.currentService()
                    if (fb == null) {
                        Log.w(TAG, "performTap skipped on main thread: instance == null")
                        notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                    } else {
                        val (cx, cy) = clampPoint(fb, x, y)
                        val path = Path().apply { moveTo(cx, cy) }
                        fb.dispatchStrokeOnMain(path, TAP_DURATION_MS, "Tap")
                    }
                }
            }
            return true
        }

        @JvmStatic
        fun performLongPress(x: Float, y: Float): Boolean {
            if (!x.isFinite() || !y.isFinite()) return false
            val targetService = instance
            val fallbackService = if (targetService == null) ScreenControlBus.currentService() else null
            if (targetService == null && fallbackService == null) {
                Log.w(TAG, "performLongPress skipped: Accessibility Service not connected (instance == null)")
                notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                return false
            }
            runOnMain {
                val svc = instance
                if (svc != null) {
                    val (cx, cy) = clampPoint(svc, x, y)
                    val path = Path().apply { moveTo(cx, cy) }
                    svc.dispatchGestureWithCallback(path, LONG_PRESS_DURATION_MS, "Long Press")
                } else {
                    val fb = ScreenControlBus.currentService()
                    if (fb == null) {
                        notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                    } else {
                        val (cx, cy) = clampPoint(fb, x, y)
                        val path = Path().apply { moveTo(cx, cy) }
                        fb.dispatchStrokeOnMain(path, LONG_PRESS_DURATION_MS, "Long Press")
                    }
                }
            }
            return true
        }

        @JvmStatic
        fun performSwipe(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            durationMs: Long = DEFAULT_SWIPE_DURATION_MS,
        ): Boolean {
            if (!startX.isFinite() || !startY.isFinite() || !endX.isFinite() || !endY.isFinite()) return false
            val targetService = instance
            val fallbackService = if (targetService == null) ScreenControlBus.currentService() else null
            if (targetService == null && fallbackService == null) {
                Log.w(TAG, "performSwipe skipped: Accessibility Service not connected (instance == null)")
                notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                return false
            }
            runOnMain {
                val svc = instance
                if (svc != null) {
                    val (sx, sy) = clampPoint(svc, startX, startY)
                    val (ex, ey) = clampPoint(svc, endX, endY)
                    val path = Path().apply {
                        moveTo(sx, sy)
                        lineTo(ex, ey)
                    }
                    svc.dispatchGestureWithCallback(path, durationMs.coerceIn(60L, 1200L), "Swipe")
                } else {
                    val fb = ScreenControlBus.currentService()
                    if (fb == null) {
                        notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                    } else {
                        val (sx, sy) = clampPoint(fb, startX, startY)
                        val (ex, ey) = clampPoint(fb, endX, endY)
                        val path = Path().apply {
                            moveTo(sx, sy)
                            lineTo(ex, ey)
                        }
                        fb.dispatchStrokeOnMain(path, durationMs.coerceIn(60L, 1200L), "Swipe")
                    }
                }
            }
            return true
        }

        @JvmStatic
        fun performDoubleTap(x: Float, y: Float): Boolean {
            if (!x.isFinite() || !y.isFinite()) return false
            val targetService = instance
            val fallbackService = if (targetService == null) ScreenControlBus.currentService() else null
            if (targetService == null && fallbackService == null) {
                Log.w(TAG, "performDoubleTap skipped: Accessibility Service not connected (instance == null)")
                notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                return false
            }
            runOnMain {
                val svc = instance
                if (svc != null) {
                    val (cx, cy) = clampPoint(svc, x, y)
                    val p1 = Path().apply { moveTo(cx, cy) }
                    val p2 = Path().apply { moveTo(cx, cy) }
                    val gesture = GestureDescription.Builder()
                        .addStroke(GestureDescription.StrokeDescription(p1, 0L, 45L))
                        .addStroke(GestureDescription.StrokeDescription(p2, 115L, 45L))
                        .build()
                    try {
                        svc.dispatchGesture(gesture, null, mainHandler)
                    } catch (t: Throwable) {
                        Log.e(TAG, "DoubleTap dispatch exception: ${t.message}", t)
                    }
                } else {
                    val fb = ScreenControlBus.currentService()
                    if (fb != null) {
                        val (cx, cy) = clampPoint(fb, x, y)
                        fb.tapAt(cx.toInt(), cy.toInt(), doubleTap = true, longPress = false, showHighlight = true)
                    }
                }
            }
            return true
        }

        @JvmStatic
        fun performScroll(
            direction: ScrollDirection,
            distance: ScrollDistance = ScrollDistance.NORMAL,
        ): Boolean {
            val ctx = instance ?: ScreenControlBus.currentService() ?: run {
                Log.w(TAG, "performScroll skipped: Accessibility Service not connected")
                notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                return false
            }
            val (w, h) = getRealScreenBounds(ctx)
            val cx = w * 0.5f
            val cy = h * 0.5f
            val vSpan = h * distance.sweepFraction * 0.5f
            val hSpan = w * distance.sweepFraction * 0.5f
            val (sx, sy, ex, ey) = when (direction) {
                ScrollDirection.DOWN -> listOf(cx, (cy + vSpan).coerceAtMost(h * 0.88f), cx, (cy - vSpan).coerceAtLeast(h * 0.14f))
                ScrollDirection.UP -> listOf(cx, (cy - vSpan).coerceAtLeast(h * 0.14f), cx, (cy + vSpan).coerceAtMost(h * 0.88f))
                ScrollDirection.RIGHT -> listOf((cx - hSpan).coerceAtLeast(w * 0.10f), cy, (cx + hSpan).coerceAtMost(w * 0.90f), cy)
                ScrollDirection.LEFT -> listOf((cx + hSpan).coerceAtMost(w * 0.90f), cy, (cx - hSpan).coerceAtLeast(w * 0.10f), cy)
            }
            val durationMs = when (distance) {
                ScrollDistance.SHORT -> 200L
                ScrollDistance.NORMAL -> DEFAULT_SWIPE_DURATION_MS
                ScrollDistance.FULL -> 320L
            }
            return performSwipe(sx, sy, ex, ey, durationMs)
        }

        @JvmStatic
        fun performBack(): Boolean = executeGlobalAction(GLOBAL_ACTION_BACK, "Back")

        @JvmStatic
        fun performHome(): Boolean = executeGlobalAction(GLOBAL_ACTION_HOME, "Home")

        @JvmStatic
        fun performRecents(): Boolean = executeGlobalAction(GLOBAL_ACTION_RECENTS, "Recents")

        @JvmStatic
        fun performNotifications(): Boolean = executeGlobalAction(GLOBAL_ACTION_NOTIFICATIONS, "Notifications")

        @JvmStatic
        fun performQuickSettings(): Boolean = executeGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS, "Quick Settings")

        @JvmStatic
        fun performSplitScreen(): Boolean = executeGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN, "Split Screen")

        @JvmStatic
        fun performPowerDialog(): Boolean = executeGlobalAction(GLOBAL_ACTION_POWER_DIALOG, "Power Menu")

        @JvmStatic
        fun performTakeScreenshot(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                notifyFailure(appContext, "Screenshots via Accessibility require Android 9 or newer")
                return false
            }
            return executeGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT, "Screenshot")
        }

        private fun executeGlobalAction(action: Int, label: String): Boolean {
            val targetService = instance
            val fallbackService = if (targetService == null) ScreenControlBus.currentService() else null
            if (targetService == null && fallbackService == null) {
                Log.w(TAG, "perform$label skipped: Accessibility Service not connected (instance == null)")
                notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                return false
            }
            runOnMain {
                val svc = instance ?: ScreenControlBus.currentService()
                if (svc == null) {
                    Log.w(TAG, "perform$label skipped on main thread: instance == null")
                    notifyFailure(appContext, "Enable VYOM Air Gesture Clicker in Accessibility Settings")
                } else {
                    val ok = try {
                        svc.performGlobalAction(action)
                    } catch (t: Throwable) {
                        Log.e(TAG, "perform$label failed: ${t.message}", t)
                        false
                    }
                    if (!ok) {
                        Log.w(TAG, "performGlobalAction($label) returned false")
                        notifyFailure(svc.applicationContext, "$label action rejected by system")
                    }
                }
            }
            return true
        }

        @JvmStatic
        fun isAvailable(context: Context): Boolean {
            if (instance != null) return true
            if (ScreenControlBus.isServiceEnabledInSystem(context)) return true

            val expected = "${context.packageName}/${ZioGestureAccessibilityService::class.java.name}"
            val shortExpected = "${context.packageName}/.accessibility.ZioGestureAccessibilityService"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val comp = splitter.next()
                if (comp.equals(expected, ignoreCase = true) || comp.equals(shortExpected, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
    }
}
