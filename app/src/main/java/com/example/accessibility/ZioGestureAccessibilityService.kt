package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * Dedicated AccessibilityService for executing instant 50ms Air Hand Mouse pinch clicks
 * anywhere on Android via GestureDescription & dispatchGesture.
 */
class ZioGestureAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive gesture-only service; no window tree inspection needed.
    }

    override fun onInterrupt() {
        // No transient state to tear down.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onDestroy()
    }

    private fun screenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)
        val w = dm.widthPixels.coerceAtLeast(resources.displayMetrics.widthPixels.coerceAtLeast(1080))
        val h = dm.heightPixels.coerceAtLeast(resources.displayMetrics.heightPixels.coerceAtLeast(2200))
        return w to h
    }

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
        val (w, h) = screenDimensions()
        val cx = x.coerceIn(1f, (w - 1).toFloat())
        val cy = y.coerceIn(1f, (h - 1).toFloat())
        val path = Path().apply { moveTo(cx, cy) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
            .build()
        return try {
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val TAP_DURATION_MS = 50L

        @Volatile
        private var instanceRef: WeakReference<ZioGestureAccessibilityService>? = null

        @JvmStatic
        fun currentService(): ZioGestureAccessibilityService? = instanceRef?.get()

        @JvmStatic
        fun performTap(x: Float, y: Float): Boolean {
            if (!x.isFinite() || !y.isFinite()) return false
            val service = instanceRef?.get()
            if (service != null) {
                return service.dispatchTapGesture(x, y)
            }
            // Fallback to ZioAccessibilityService if the user already enabled it instead.
            return ScreenControlBus.currentService()?.tapAt(
                x = x.roundToInt(),
                y = y.roundToInt(),
                doubleTap = false,
                longPress = false,
                showHighlight = false,
            ) ?: false
        }

        @JvmStatic
        fun isAvailable(context: Context): Boolean {
            if (instanceRef?.get() != null) return true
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
