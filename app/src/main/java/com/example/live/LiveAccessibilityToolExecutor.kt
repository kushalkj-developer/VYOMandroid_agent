package com.example.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.accessibility.AccessibilityActionOutcome
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.ScrollDistance
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ZioAccessibilityService
import com.example.accessibility.ZioGestureAccessibilityService
import com.example.agent.AgentSafetyGuard
import com.example.system.JarvisDeviceCapabilities
import com.example.voice.DEFAULT_BLOCKED_SENSITIVE_PACKAGES
import org.json.JSONObject
import java.util.Locale

data class LiveToolExecutionResult(
    val success: Boolean,
    val blockedBySafetyGuard: Boolean = false,
    val message: String,
) {
    fun toToolResponseJson(): JSONObject = JSONObject().apply {
        put("ok", success)
        put("blocked", blockedBySafetyGuard)
        put("message", message)
    }
}

/**
 * Executes accessibility and app-launch function calls emitted by Gemini Live (`gemini-live-1`)
 * while strictly enforcing VYOM's sensitive-package blocklist (UPI, banking, authenticators,
 * Android System Settings).
 */
class LiveAccessibilityToolExecutor(
    private val context: Context,
    private val capabilities: JarvisDeviceCapabilities = JarvisDeviceCapabilities(context),
    private val blockedPackagesProvider: () -> Set<String> = { DEFAULT_BLOCKED_SENSITIVE_PACKAGES },
) {

    private val mainHandler = Handler(Looper.getMainLooper())

    fun execute(call: GeminiLiveFunctionCall): LiveToolExecutionResult {
        val blockedSet = blockedPackagesProvider()
        val activePkg = currentForegroundPackage()
        if (activePkg.isNotEmpty() && AgentSafetyGuard.isPackageBlocked(activePkg, blockedSet)) {
            return LiveToolExecutionResult(
                success = false,
                blockedBySafetyGuard = true,
                message = "Blocked by VYOM Safety Guard: cannot interact with protected app ($activePkg).",
            )
        }

        return when (call.name) {
            "tap_screen" -> handleTap(call.args)
            "swipe_screen" -> handleSwipe(call.args)
            "type_text" -> handleTypeText(call.args)
            "press_back" -> handleGlobalNav(back = true)
            "press_home" -> handleGlobalNav(back = false)
            "open_app" -> handleOpenApp(call.args, blockedSet)
            else -> LiveToolExecutionResult(
                success = false,
                message = "Unknown tool '${call.name}'.",
            )
        }
    }

    private fun handleTap(args: JSONObject): LiveToolExecutionResult {
        val rawX = args.optDouble("x", Double.NaN)
        val rawY = args.optDouble("y", Double.NaN)
        val targetLabel = args.optString("target_label").trim()
        val service = ScreenControlBus.currentService()
        val (screenW, screenH) = service?.getScreenSize()
            ?: ZioGestureAccessibilityService.getRealScreenBounds(context)

        if (!rawX.isFinite() || !rawY.isFinite()) {
            if (targetLabel.isNotEmpty() && service != null) {
                val outcome = runOnMainBlocking(
                    AccessibilityActionOutcome(false, "Timed out waiting for main thread."),
                ) { service.tapNode(targetLabel, showHighlight = true) }
                return LiveToolExecutionResult(success = outcome.success, message = outcome.message)
            }
            return LiveToolExecutionResult(success = false, message = "Missing valid tap coordinates.")
        }

        val (px, py) = resolveScreenCoordinates(rawX, rawY, screenW, screenH)
        val ok = if (service != null) {
            runOnMainBlocking(false) { service.tapAt(px.toInt(), py.toInt(), showHighlight = true) }
        } else {
            ZioGestureAccessibilityService.performTap(px, py)
        }
        return if (ok) {
            LiveToolExecutionResult(success = true, message = "Tapped screen at (${px.toInt()}, ${py.toInt()}).")
        } else {
            LiveToolExecutionResult(
                success = false,
                message = "Accessibility service is not enabled; could not tap screen.",
            )
        }
    }

    private fun handleSwipe(args: JSONObject): LiveToolExecutionResult {
        val service = ScreenControlBus.currentService()
        val (screenW, screenH) = service?.getScreenSize()
            ?: ZioGestureAccessibilityService.getRealScreenBounds(context)
        val directionStr = args.optString("direction").trim().uppercase(Locale.US)

        if (args.has("start_x") && args.has("start_y") && args.has("end_x") && args.has("end_y")) {
            val sxRaw = args.optDouble("start_x", Double.NaN)
            val syRaw = args.optDouble("start_y", Double.NaN)
            val exRaw = args.optDouble("end_x", Double.NaN)
            val eyRaw = args.optDouble("end_y", Double.NaN)
            if (sxRaw.isFinite() && syRaw.isFinite() && exRaw.isFinite() && eyRaw.isFinite()) {
                val (sx, sy) = resolveScreenCoordinates(sxRaw, syRaw, screenW, screenH)
                val (ex, ey) = resolveScreenCoordinates(exRaw, eyRaw, screenW, screenH)
                val ok = if (service != null) {
                    runOnMainBlocking(false) { service.performRawSwipe(sx, sy, ex, ey) }
                } else {
                    ZioGestureAccessibilityService.performSwipe(sx, sy, ex, ey)
                }
                return LiveToolExecutionResult(
                    success = ok,
                    message = if (ok) "Swiped screen." else "Accessibility service is not enabled; could not swipe.",
                )
            }
        }

        val dir = when (directionStr) {
            "UP" -> ScrollDirection.UP
            "LEFT" -> ScrollDirection.LEFT
            "RIGHT" -> ScrollDirection.RIGHT
            else -> ScrollDirection.DOWN
        }
        if (service != null) {
            val outcome = runOnMainBlocking(
                AccessibilityActionOutcome(false, "Timed out waiting for main thread."),
            ) { service.scrollScreen(dir, ScrollDistance.NORMAL) }
            return LiveToolExecutionResult(success = outcome.success, message = outcome.message)
        }
        val cx = screenW * 0.5f
        val cy = screenH * 0.5f
        val (sx, sy, ex, ey) = when (dir) {
            ScrollDirection.DOWN -> listOf(cx, cy + screenH * 0.25f, cx, cy - screenH * 0.25f)
            ScrollDirection.UP -> listOf(cx, cy - screenH * 0.25f, cx, cy + screenH * 0.25f)
            ScrollDirection.LEFT -> listOf(cx + screenW * 0.28f, cy, cx - screenW * 0.28f, cy)
            ScrollDirection.RIGHT -> listOf(cx - screenW * 0.28f, cy, cx + screenW * 0.28f, cy)
        }
        val ok = ZioGestureAccessibilityService.performSwipe(sx, sy, ex, ey)
        return LiveToolExecutionResult(
            success = ok,
            message = if (ok) "Scrolled ${dir.name.lowercase(Locale.US)}." else "Accessibility service not active.",
        )
    }

    private fun handleTypeText(args: JSONObject): LiveToolExecutionResult {
        val text = args.optString("text")
        if (text.isEmpty()) {
            return LiveToolExecutionResult(success = false, message = "Cannot type empty text.")
        }
        val append = args.optBoolean("append", false)
        val submit = args.optBoolean("submit", false)
        val service = ScreenControlBus.currentService()
            ?: return LiveToolExecutionResult(
                success = false,
                message = "VYOM Accessibility service is not active; unable to type text.",
            )
        val outcome = runOnMainBlocking(
            AccessibilityActionOutcome(false, "Timed out waiting for main thread."),
        ) {
            val typed = service.typeText(text = text, append = append, showHighlight = true)
            if (typed.success && submit) {
                service.submitOrSend(showHighlight = true)
            }
            typed
        }
        return LiveToolExecutionResult(
            success = outcome.success,
            blockedBySafetyGuard = outcome.stepTag == "PASSWORD BLOCKED",
            message = outcome.message,
        )
    }

    private fun handleGlobalNav(back: Boolean): LiveToolExecutionResult {
        val service = ScreenControlBus.currentService()
        val ok = if (service != null) {
            runOnMainBlocking(false) {
                val target = if (back) {
                    com.example.accessibility.GlobalNavTarget.BACK
                } else {
                    com.example.accessibility.GlobalNavTarget.HOME
                }
                service.runGlobalShortcut(target).success
            }
        } else {
            if (back) ZioGestureAccessibilityService.performBack() else ZioGestureAccessibilityService.performHome()
        }
        return LiveToolExecutionResult(
            success = ok,
            message = if (ok) {
                if (back) "Pressed Back." else "Returned to Home screen."
            } else {
                "Accessibility service not enabled."
            },
        )
    }

    private fun handleOpenApp(
        args: JSONObject,
        blockedSet: Set<String>,
    ): LiveToolExecutionResult {
        val appName = args.optString("app_name").trim()
        if (appName.isEmpty()) {
            return LiveToolExecutionResult(success = false, message = "Missing app_name argument.")
        }
        if (isBlockedAppQuery(appName)) {
            return LiveToolExecutionResult(
                success = false,
                blockedBySafetyGuard = true,
                message = "Blocked by VYOM Safety Guard: '$appName' is a restricted system/financial app.",
            )
        }
        val resolvedPkg = capabilities.resolveAppPackageName(appName).orEmpty()
        if (resolvedPkg.isNotEmpty() && AgentSafetyGuard.isPackageBlocked(resolvedPkg, blockedSet)) {
            return LiveToolExecutionResult(
                success = false,
                blockedBySafetyGuard = true,
                message = "Blocked by VYOM Safety Guard: package $resolvedPkg is protected.",
            )
        }
        val result = capabilities.findAndLaunchApp(appName)
        return result.fold(
            onSuccess = { label ->
                LiveToolExecutionResult(success = true, message = "Opened $label.")
            },
            onFailure = { err ->
                LiveToolExecutionResult(
                    success = false,
                    message = err.message ?: "Could not open $appName.",
                )
            },
        )
    }

    private fun currentForegroundPackage(): String {
        val svcPkg = ScreenControlBus.currentService()?.currentActivePackage()?.trim().orEmpty()
        if (svcPkg.isNotEmpty()) return svcPkg
        return ScreenControlBus.lastWindowPackage.trim()
    }

    private fun <T> runOnMainBlocking(fallback: T, block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return block()
        }
        var result: T? = null
        val latch = java.util.concurrent.CountDownLatch(1)
        mainHandler.post {
            try {
                result = block()
            } finally {
                latch.countDown()
            }
        }
        latch.await(1500L, java.util.concurrent.TimeUnit.MILLISECONDS)
        return result ?: fallback
    }

    companion object {
        private val BLOCKED_APP_QUERY_REGEX = Regex(
            """(?i)\b(?:settings|android\s+settings|gpay|google\s*pay|phonepe|paytm|bhim|upi|authenticator|banking|netbanking)\b""",
        )

        fun isBlockedAppQuery(appQuery: String): Boolean =
            BLOCKED_APP_QUERY_REGEX.containsMatchIn(appQuery.trim())

        /**
         * Normalizes `0..1000` coordinates to screen pixels while keeping explicit pixel
         * coordinates (> 1000) intact, clamped inside valid screen bounds.
         */
        fun resolveScreenCoordinates(
            rawX: Double,
            rawY: Double,
            screenW: Int,
            screenH: Int,
        ): Pair<Float, Float> {
            val safeW = screenW.coerceAtLeast(100)
            val safeH = screenH.coerceAtLeast(100)
            val px = if (rawX in 0.0..1000.0) {
                (rawX / 1000.0 * safeW).toFloat()
            } else {
                rawX.toFloat()
            }.coerceIn(1f, (safeW - 1).toFloat())
            val py = if (rawY in 0.0..1000.0) {
                (rawY / 1000.0 * safeH).toFloat()
            } else {
                rawY.toFloat()
            }.coerceIn(1f, (safeH - 1).toFloat())
            return px to py
        }
    }
}
