package com.example.accessibility

import kotlin.math.hypot

data class AirHandMouseConfig(
    val margin: Float = DEFAULT_MARGIN,
    val emaAlpha: Float = DEFAULT_EMA_ALPHA,
    val deadzoneDp: Float = DEFAULT_DEADZONE_DP,
    val pinchThreshold: Float = DEFAULT_PINCH_THRESHOLD,
    val releaseHysteresisDelta: Float = DEFAULT_RELEASE_HYSTERESIS,
) {
    companion object {
        const val DEFAULT_MARGIN = 0.18f
        const val DEFAULT_EMA_ALPHA = 0.20f
        const val DEFAULT_DEADZONE_DP = 4f
        const val DEFAULT_PINCH_THRESHOLD = 0.055f
        const val DEFAULT_RELEASE_HYSTERESIS = 0.020f
    }
}

data class AirCursorUpdate(
    val cursorX: Float,
    val cursorY: Float,
    val shouldMoveCursor: Boolean,
    val pinchTriggered: Boolean,
    val isPinched: Boolean,
    val pinchDistance: Float,
)

/**
 * Pure Kotlin tracking math for Air Hand Mouse:
 * - Horizontal front-camera mirroring (`1f - rawX`)
 * - Active bounding margin linear mapping (`margin = 0.18f` default on all edges)
 * - EMA smoothing (`alpha = 0.20f` default)
 * - Deadzone filtering (`4dp` default)
 * - Thumb tip (Landmark 4) to Index tip (Landmark 8) Euclidean pinch detection with hysteresis
 */
class AirHandMouseTracker {

    private var hasInitialPoint = false
    private var smoothedX = 0f
    private var smoothedY = 0f
    private var committedX = 0f
    private var committedY = 0f
    private var isPinched = false

    fun reset() {
        hasInitialPoint = false
        smoothedX = 0f
        smoothedY = 0f
        committedX = 0f
        committedY = 0f
        isPinched = false
    }

    fun currentIsPinched(): Boolean = isPinched

    fun processLandmarks(
        palmX: Float,
        palmY: Float,
        indexTipX: Float,
        indexTipY: Float,
        thumbTipX: Float,
        thumbTipY: Float,
        screenWidth: Float,
        screenHeight: Float,
        density: Float,
        config: AirHandMouseConfig = AirHandMouseConfig(),
    ): AirCursorUpdate {
        val safeW = screenWidth.coerceAtLeast(1f)
        val safeH = screenHeight.coerceAtLeast(1f)
        val safeDensity = density.coerceAtLeast(1f)
        val margin = config.margin.coerceIn(0f, 0.40f)
        val activeSpan = (1f - 2f * margin).coerceAtLeast(0.05f)
        val alpha = config.emaAlpha.coerceIn(0.05f, 0.95f)

        // Front-camera horizontal mirror: moving hand right increases screen X.
        val mirroredX = 1f - palmX
        val normX = ((mirroredX - margin) / activeSpan).coerceIn(0f, 1f)
        val normY = ((palmY - margin) / activeSpan).coerceIn(0f, 1f)

        val targetX = normX * safeW
        val targetY = normY * safeH

        val shouldMove: Boolean
        if (!hasInitialPoint) {
            smoothedX = targetX
            smoothedY = targetY
            committedX = targetX
            committedY = targetY
            hasInitialPoint = true
            shouldMove = true
        } else {
            smoothedX += (targetX - smoothedX) * alpha
            smoothedY += (targetY - smoothedY) * alpha
            val deadzonePx = config.deadzoneDp.coerceAtLeast(0f) * safeDensity
            val dist = hypot(smoothedX - committedX, smoothedY - committedY)
            if (dist >= deadzonePx) {
                committedX = smoothedX
                committedY = smoothedY
                shouldMove = true
            } else {
                shouldMove = false
            }
        }

        val pinchDistance = hypot(indexTipX - thumbTipX, indexTipY - thumbTipY)
        val pinchThreshold = config.pinchThreshold.coerceIn(0.015f, 0.15f)
        val releaseThreshold = maxOf(
            pinchThreshold + config.releaseHysteresisDelta,
            pinchThreshold * 1.35f,
        )

        var pinchTriggered = false
        if (!isPinched && pinchDistance < pinchThreshold) {
            isPinched = true
            pinchTriggered = true
        } else if (isPinched && pinchDistance > releaseThreshold) {
            isPinched = false
        }

        return AirCursorUpdate(
            cursorX = committedX.coerceIn(0f, safeW),
            cursorY = committedY.coerceIn(0f, safeH),
            shouldMoveCursor = shouldMove,
            pinchTriggered = pinchTriggered,
            isPinched = isPinched,
            pinchDistance = pinchDistance,
        )
    }

    companion object {
        const val LANDMARK_THUMB_TIP = 4
        const val LANDMARK_INDEX_TIP = 8
        const val LANDMARK_PALM_CENTER = 9
    }
}
