package com.example.accessibility

import kotlin.math.abs
import kotlin.math.hypot

data class HandLandmarkPoint(
    val x: Float,
    val y: Float,
    val z: Float = 0f,
)

data class AirHandMouseConfig(
    val margin: Float = DEFAULT_MARGIN,
    val emaAlpha: Float = DEFAULT_EMA_ALPHA,
    val deadzoneDp: Float = DEFAULT_DEADZONE_DP,
    val pinchThreshold: Float = DEFAULT_PINCH_THRESHOLD,
    val releaseHysteresisDelta: Float = DEFAULT_RELEASE_HYSTERESIS,
    val extraGesturesEnabled: Boolean = true,
    val tapMaxDurationMs: Long = DEFAULT_TAP_MAX_DURATION_MS,
    val longPressHoldMs: Long = DEFAULT_LONG_PRESS_HOLD_MS,
    val fistHoldMs: Long = DEFAULT_FIST_HOLD_MS,
    val gestureCooldownMs: Long = DEFAULT_GESTURE_COOLDOWN_MS,
    val scrollTriggerDelta: Float = DEFAULT_SCROLL_TRIGGER_DELTA,
    val swipeTriggerDelta: Float = DEFAULT_SWIPE_TRIGGER_DELTA,
    val holdMoveToleranceDp: Float = DEFAULT_HOLD_MOVE_TOLERANCE_DP,
) {
    companion object {
        const val DEFAULT_MARGIN = 0.18f
        const val DEFAULT_EMA_ALPHA = 0.20f
        const val DEFAULT_DEADZONE_DP = 4f
        const val DEFAULT_PINCH_THRESHOLD = 0.055f
        const val DEFAULT_RELEASE_HYSTERESIS = 0.020f
        const val DEFAULT_TAP_MAX_DURATION_MS = 450L
        const val DEFAULT_LONG_PRESS_HOLD_MS = 550L
        const val DEFAULT_FIST_HOLD_MS = 700L
        const val DEFAULT_GESTURE_COOLDOWN_MS = 550L
        const val DEFAULT_SCROLL_TRIGGER_DELTA = 0.065f
        const val DEFAULT_SWIPE_TRIGGER_DELTA = 0.085f
        const val DEFAULT_HOLD_MOVE_TOLERANCE_DP = 24f
    }
}

enum class AirHandMode {
    CURSOR,
    PINCH_HOLDING,
    TWO_FINGER_SCROLL,
    FIST_HOLDING,
}

sealed class AirGestureEvent(val badgeLabel: String) {
    data class Tap(val x: Float, val y: Float) : AirGestureEvent("TAP")
    data class LongPress(val x: Float, val y: Float) : AirGestureEvent("HOLD")
    data object ScrollUp : AirGestureEvent("SCROLL ↑")
    data object ScrollDown : AirGestureEvent("SCROLL ↓")
    data object SwipeLeft : AirGestureEvent("SWIPE ←")
    data object SwipeRight : AirGestureEvent("SWIPE →")
    data object Back : AirGestureEvent("BACK")
    data object Home : AirGestureEvent("HOME")
    data object Recents : AirGestureEvent("RECENTS")
}

data class AirCursorUpdate(
    val cursorX: Float,
    val cursorY: Float,
    val shouldMoveCursor: Boolean,
    val pinchTriggered: Boolean,
    val isPinched: Boolean,
    val pinchDistance: Float,
    val mode: AirHandMode = AirHandMode.CURSOR,
    val gestureEvent: AirGestureEvent? = null,
)

/**
 * Pure Kotlin tracking & multi-gesture recognizer for Air Hand Mouse:
 * - Open palm (Landmark 9) mirrored horizontally, 0.18f margin, EMA smoothing & 4dp deadzone
 * - Index (8) + Thumb (4) quick pinch (<450ms) -> TAP, hold (>550ms steady) -> HOLD (Long Press)
 * - Two-finger mode (Index 8 + Middle 12 extended, Ring 16 + Pinky 20 curled) -> SCROLL / SWIPE
 * - Middle (12) + Thumb (4) quick pinch -> BACK
 * - Ring (16) + Thumb (4) quick pinch -> RECENTS
 * - Closed fist held 700ms -> HOME
 */
class AirHandMouseTracker {

    private var hasInitialPoint = false
    private var smoothedX = 0f
    private var smoothedY = 0f
    private var committedX = 0f
    private var committedY = 0f

    // Index+Thumb pinch / long-press state
    private var isIndexPinched = false
    private var indexPinchStartMs = 0L
    private var indexPinchStartRawX = 0f
    private var indexPinchStartRawY = 0f
    private var indexLongPressFired = false

    // Middle+Thumb (Back) & Ring+Thumb (Recents) state
    private var isMiddlePinched = false
    private var middlePinchStartMs = 0L
    private var isRingPinched = false
    private var ringPinchStartMs = 0L

    // Two-finger scroll/swipe anchor
    private var twoFingerActive = false
    private var twoFingerAnchorX = 0f
    private var twoFingerAnchorY = 0f

    // Closed fist hold state
    private var fistStartMs = -1L
    private var fistHomeFired = false

    // Cooldown across discrete gestures
    private var lastDiscreteGestureMs = -10_000L

    fun reset() {
        hasInitialPoint = false
        smoothedX = 0f
        smoothedY = 0f
        committedX = 0f
        committedY = 0f
        isIndexPinched = false
        indexPinchStartMs = 0L
        indexPinchStartRawX = 0f
        indexPinchStartRawY = 0f
        indexLongPressFired = false
        isMiddlePinched = false
        middlePinchStartMs = 0L
        isRingPinched = false
        ringPinchStartMs = 0L
        twoFingerActive = false
        twoFingerAnchorX = 0f
        twoFingerAnchorY = 0f
        fistStartMs = -1L
        fistHomeFired = false
        lastDiscreteGestureMs = -10_000L
    }

    fun currentIsPinched(): Boolean = isIndexPinched

    /**
     * Backward-compatible helper for 3-point cursor + quick-tap testing.
     */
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
        timestampMs: Long = 0L,
    ): AirCursorUpdate {
        val synthetic = MutableList(21) { HandLandmarkPoint(0.5f, 0.8f) }
        synthetic[LANDMARK_PALM_CENTER] = HandLandmarkPoint(palmX, palmY)
        synthetic[LANDMARK_THUMB_TIP] = HandLandmarkPoint(thumbTipX, thumbTipY)
        synthetic[LANDMARK_INDEX_PIP] = HandLandmarkPoint(indexTipX, (indexTipY + 0.08f).coerceAtMost(1f))
        synthetic[LANDMARK_INDEX_TIP] = HandLandmarkPoint(indexTipX, indexTipY)
        synthetic[LANDMARK_MIDDLE_PIP] = HandLandmarkPoint(palmX, (palmY - 0.05f).coerceAtLeast(0f))
        synthetic[LANDMARK_MIDDLE_TIP] = HandLandmarkPoint(palmX, (palmY - 0.14f).coerceAtLeast(0f))
        // Keep Ring & Pinky extended by default so synthetic 3-point calls stay in cursor mode
        synthetic[LANDMARK_RING_PIP] = HandLandmarkPoint(0.58f, 0.55f)
        synthetic[LANDMARK_RING_TIP] = HandLandmarkPoint(0.58f, 0.42f)
        synthetic[LANDMARK_PINKY_PIP] = HandLandmarkPoint(0.66f, 0.58f)
        synthetic[LANDMARK_PINKY_TIP] = HandLandmarkPoint(0.66f, 0.46f)
        return processHandLandmarks(
            landmarks = synthetic,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            density = density,
            timestampMs = timestampMs,
            config = config,
        )
    }

    fun processHandLandmarks(
        landmarks: List<HandLandmarkPoint>,
        screenWidth: Float,
        screenHeight: Float,
        density: Float,
        timestampMs: Long,
        config: AirHandMouseConfig = AirHandMouseConfig(),
    ): AirCursorUpdate {
        if (landmarks.size < MIN_LANDMARK_COUNT) {
            return AirCursorUpdate(
                cursorX = committedX,
                cursorY = committedY,
                shouldMoveCursor = false,
                pinchTriggered = false,
                isPinched = isIndexPinched,
                pinchDistance = 1f,
                mode = AirHandMode.CURSOR,
                gestureEvent = null,
            )
        }

        val safeW = screenWidth.coerceAtLeast(1f)
        val safeH = screenHeight.coerceAtLeast(1f)
        val safeDensity = density.coerceAtLeast(1f)
        val margin = config.margin.coerceIn(0f, 0.40f)
        val activeSpan = (1f - 2f * margin).coerceAtLeast(0.05f)
        val alpha = config.emaAlpha.coerceIn(0.05f, 0.95f)

        val palm = landmarks[LANDMARK_PALM_CENTER]
        val thumbTip = landmarks[LANDMARK_THUMB_TIP]
        val indexPip = landmarks[LANDMARK_INDEX_PIP]
        val indexTip = landmarks[LANDMARK_INDEX_TIP]
        val middlePip = landmarks[LANDMARK_MIDDLE_PIP]
        val middleTip = landmarks[LANDMARK_MIDDLE_TIP]
        val ringPip = landmarks[LANDMARK_RING_PIP]
        val ringTip = landmarks[LANDMARK_RING_TIP]
        val pinkyPip = landmarks[LANDMARK_PINKY_PIP]
        val pinkyTip = landmarks[LANDMARK_PINKY_TIP]

        val mirroredPalmX = 1f - palm.x
        val normX = ((mirroredPalmX - margin) / activeSpan).coerceIn(0f, 1f)
        val normY = ((palm.y - margin) / activeSpan).coerceIn(0f, 1f)
        val targetX = normX * safeW
        val targetY = normY * safeH

        val indexPinchDist = hypot(indexTip.x - thumbTip.x, indexTip.y - thumbTip.y)
        val middlePinchDist = hypot(middleTip.x - thumbTip.x, middleTip.y - thumbTip.y)
        val ringPinchDist = hypot(ringTip.x - thumbTip.x, ringTip.y - thumbTip.y)

        val pinchThreshold = config.pinchThreshold.coerceIn(0.015f, 0.15f)
        val releaseThreshold = maxOf(
            pinchThreshold + config.releaseHysteresisDelta,
            pinchThreshold * 1.35f,
        )

        val cooldownReady = (timestampMs - lastDiscreteGestureMs) >= config.gestureCooldownMs
        var firedGesture: AirGestureEvent? = null
        var shouldMove = false
        var activeMode = AirHandMode.CURSOR

        // 1. Always initialize cursor on first seen frame
        if (!hasInitialPoint) {
            smoothedX = targetX
            smoothedY = targetY
            committedX = targetX
            committedY = targetY
            hasInitialPoint = true
            shouldMove = true
        }

        // 2. Active Index + Thumb pinch tracking (Tap on quick release, Long Press if held steady > 550ms)
        if (!isIndexPinched && !isMiddlePinched && !isRingPinched && indexPinchDist < pinchThreshold) {
            isIndexPinched = true
            indexPinchStartMs = timestampMs
            indexPinchStartRawX = targetX
            indexPinchStartRawY = targetY
            indexLongPressFired = false
            twoFingerActive = false
            fistStartMs = -1L
            fistHomeFired = false
            activeMode = AirHandMode.PINCH_HOLDING
            return AirCursorUpdate(
                cursorX = committedX.coerceIn(0f, safeW),
                cursorY = committedY.coerceIn(0f, safeH),
                shouldMoveCursor = shouldMove,
                pinchTriggered = false,
                isPinched = true,
                pinchDistance = indexPinchDist,
                mode = activeMode,
                gestureEvent = null,
            )
        } else if (isIndexPinched) {
            twoFingerActive = false
            fistStartMs = -1L
            fistHomeFired = false
            if (indexPinchDist > releaseThreshold) {
                val heldMs = (timestampMs - indexPinchStartMs).coerceAtLeast(0L)
                if (!indexLongPressFired && heldMs <= config.tapMaxDurationMs && cooldownReady) {
                    val tx = committedX.coerceIn(1f, safeW - 1f)
                    val ty = committedY.coerceIn(1f, safeH - 1f)
                    firedGesture = AirGestureEvent.Tap(tx, ty)
                    lastDiscreteGestureMs = timestampMs
                }
                isIndexPinched = false
                indexLongPressFired = false
                activeMode = AirHandMode.CURSOR
            } else {
                activeMode = AirHandMode.PINCH_HOLDING
                val heldMs = (timestampMs - indexPinchStartMs).coerceAtLeast(0L)
                val movedPx = hypot(targetX - indexPinchStartRawX, targetY - indexPinchStartRawY)
                val tolerancePx = config.holdMoveToleranceDp * safeDensity
                if (config.extraGesturesEnabled &&
                    !indexLongPressFired &&
                    heldMs > config.longPressHoldMs &&
                    movedPx <= tolerancePx &&
                    cooldownReady
                ) {
                    val lx = committedX.coerceIn(1f, safeW - 1f)
                    val ly = committedY.coerceIn(1f, safeH - 1f)
                    firedGesture = AirGestureEvent.LongPress(lx, ly)
                    indexLongPressFired = true
                    lastDiscreteGestureMs = timestampMs
                }
            }
            return AirCursorUpdate(
                cursorX = committedX.coerceIn(0f, safeW),
                cursorY = committedY.coerceIn(0f, safeH),
                shouldMoveCursor = shouldMove,
                pinchTriggered = firedGesture is AirGestureEvent.Tap || firedGesture is AirGestureEvent.LongPress,
                isPinched = isIndexPinched,
                pinchDistance = indexPinchDist,
                mode = activeMode,
                gestureEvent = firedGesture,
            )
        }

        // 3. Extra discrete gestures (when enabled)
        if (config.extraGesturesEnabled) {
            // 3a. Continue tracking Middle+Thumb (Back) pinch if started
            if (isMiddlePinched) {
                if (middlePinchDist > releaseThreshold) {
                    val heldMs = (timestampMs - middlePinchStartMs).coerceAtLeast(0L)
                    if (heldMs <= config.tapMaxDurationMs && cooldownReady) {
                        firedGesture = AirGestureEvent.Back
                        lastDiscreteGestureMs = timestampMs
                    }
                    isMiddlePinched = false
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = firedGesture != null,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = firedGesture,
                )
            }

            // 3b. Continue tracking Ring+Thumb (Recents) pinch if started
            if (isRingPinched) {
                if (ringPinchDist > releaseThreshold) {
                    val heldMs = (timestampMs - ringPinchStartMs).coerceAtLeast(0L)
                    if (heldMs <= config.tapMaxDurationMs && cooldownReady) {
                        firedGesture = AirGestureEvent.Recents
                        lastDiscreteGestureMs = timestampMs
                    }
                    isRingPinched = false
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = firedGesture != null,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = firedGesture,
                )
            }

            // 3c. Check Closed Fist (all 4 fingertips clearly below their PIP joints -> hold 700ms for Home)
            val isClosedFist = indexTip.y > indexPip.y + FIST_CURL_EPSILON &&
                middleTip.y > middlePip.y + FIST_CURL_EPSILON &&
                ringTip.y > ringPip.y + FIST_CURL_EPSILON &&
                pinkyTip.y > pinkyPip.y + FIST_CURL_EPSILON

            if (isClosedFist) {
                twoFingerActive = false
                activeMode = AirHandMode.FIST_HOLDING
                if (fistStartMs < 0L) {
                    fistStartMs = timestampMs
                    fistHomeFired = false
                } else if (!fistHomeFired && (timestampMs - fistStartMs) >= config.fistHoldMs && cooldownReady) {
                    firedGesture = AirGestureEvent.Home
                    fistHomeFired = true
                    lastDiscreteGestureMs = timestampMs
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    mode = activeMode,
                    gestureEvent = firedGesture,
                )
            } else {
                fistStartMs = -1L
                fistHomeFired = false
            }

            // 3d. Check Middle+Thumb or Ring+Thumb quick-pinch entry
            if (middlePinchDist < pinchThreshold &&
                middlePinchDist < indexPinchDist &&
                middlePinchDist <= ringPinchDist
            ) {
                isMiddlePinched = true
                middlePinchStartMs = timestampMs
                twoFingerActive = false
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = null,
                )
            }

            if (ringPinchDist < pinchThreshold &&
                ringPinchDist < indexPinchDist &&
                ringPinchDist < middlePinchDist
            ) {
                isRingPinched = true
                ringPinchStartMs = timestampMs
                twoFingerActive = false
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = null,
                )
            }

            // 3e. Two-Finger Scroll / Swipe Mode: Index (8) + Middle (12) extended up, Ring (16) + Pinky (20) curled
            val indexExtended = indexTip.y < indexPip.y - EXTEND_MARGIN
            val middleExtended = middleTip.y < middlePip.y - EXTEND_MARGIN
            val ringCurled = ringTip.y > ringPip.y - CURL_TOLERANCE
            val pinkyCurled = pinkyTip.y > pinkyPip.y - CURL_TOLERANCE
            val isTwoFingerPose = indexExtended && middleExtended && ringCurled && pinkyCurled &&
                indexPinchDist > pinchThreshold * 1.15f &&
                middlePinchDist > pinchThreshold * 1.15f

            if (isTwoFingerPose) {
                activeMode = AirHandMode.TWO_FINGER_SCROLL
                if (!twoFingerActive) {
                    twoFingerActive = true
                    twoFingerAnchorX = mirroredPalmX
                    twoFingerAnchorY = palm.y
                } else {
                    val dx = mirroredPalmX - twoFingerAnchorX
                    val dy = palm.y - twoFingerAnchorY
                    if (cooldownReady) {
                        if (abs(dy) >= config.scrollTriggerDelta && abs(dy) >= abs(dx)) {
                            // Moving hand UP (dy < 0) scrolls content DOWN; moving hand DOWN scrolls UP.
                            firedGesture = if (dy < 0f) AirGestureEvent.ScrollDown else AirGestureEvent.ScrollUp
                            twoFingerAnchorX = mirroredPalmX
                            twoFingerAnchorY = palm.y
                            lastDiscreteGestureMs = timestampMs
                        } else if (abs(dx) >= config.swipeTriggerDelta) {
                            firedGesture = if (dx < 0f) AirGestureEvent.SwipeLeft else AirGestureEvent.SwipeRight
                            twoFingerAnchorX = mirroredPalmX
                            twoFingerAnchorY = palm.y
                            lastDiscreteGestureMs = timestampMs
                        }
                    }
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    mode = activeMode,
                    gestureEvent = firedGesture,
                )
            } else {
                twoFingerActive = false
            }
        } else {
            isMiddlePinched = false
            isRingPinched = false
            twoFingerActive = false
            fistStartMs = -1L
            fistHomeFired = false
        }

        // 4. Open-palm cursor movement with EMA smoothing + 4dp deadzone
        if (!shouldMove) {
            smoothedX += (targetX - smoothedX) * alpha
            smoothedY += (targetY - smoothedY) * alpha
            val deadzonePx = config.deadzoneDp.coerceAtLeast(0f) * safeDensity
            val dist = hypot(smoothedX - committedX, smoothedY - committedY)
            if (dist >= deadzonePx) {
                committedX = smoothedX
                committedY = smoothedY
                shouldMove = true
            }
        }

        return AirCursorUpdate(
            cursorX = committedX.coerceIn(0f, safeW),
            cursorY = committedY.coerceIn(0f, safeH),
            shouldMoveCursor = shouldMove,
            pinchTriggered = false,
            isPinched = false,
            pinchDistance = indexPinchDist,
            mode = AirHandMode.CURSOR,
            gestureEvent = firedGesture,
        )
    }

    companion object {
        const val MIN_LANDMARK_COUNT = 21
        const val LANDMARK_WRIST = 0
        const val LANDMARK_THUMB_TIP = 4
        const val LANDMARK_INDEX_PIP = 6
        const val LANDMARK_INDEX_TIP = 8
        const val LANDMARK_PALM_CENTER = 9
        const val LANDMARK_MIDDLE_PIP = 10
        const val LANDMARK_MIDDLE_TIP = 12
        const val LANDMARK_RING_PIP = 14
        const val LANDMARK_RING_TIP = 16
        const val LANDMARK_PINKY_PIP = 18
        const val LANDMARK_PINKY_TIP = 20

        private const val EXTEND_MARGIN = 0.02f
        private const val CURL_TOLERANCE = 0.005f
        private const val FIST_CURL_EPSILON = 0.005f
    }
}
