package com.example.accessibility

import kotlin.math.abs
import kotlin.math.hypot

data class HandLandmarkPoint(
    val x: Float,
    val y: Float,
    val z: Float = 0f,
)

enum class PowerOffSign(val label: String, val chipLabel: String) {
    ROCK_ON("Rock-On 🤘", "Rock-On 🤘"),
    PEACE("Peace ✌️", "Peace ✌️"),
    OFF("Off", "Off");

    companion object {
        fun fromName(raw: String?): PowerOffSign =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ROCK_ON
    }
}

enum class AirHandNoHandIdleOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_30(30, "30s"),
    SEC_60(60, "60s"),
    SEC_120(120, "120s");

    companion object {
        fun fromSeconds(seconds: Int): AirHandNoHandIdleOption =
            entries.firstOrNull { it.seconds == seconds } ?: SEC_60
    }
}

data class AirHandMouseConfig(
    val margin: Float = DEFAULT_MARGIN,
    val emaAlpha: Float = DEFAULT_EMA_ALPHA,
    val deadzoneDp: Float = DEFAULT_DEADZONE_DP,
    val pinchThreshold: Float = DEFAULT_PINCH_THRESHOLD,
    val releaseMultiplier: Float = DEFAULT_RELEASE_MULTIPLIER,
    val releaseThresholdFloor: Float = DEFAULT_RELEASE_THRESHOLD_FLOOR,
    val extraGesturesEnabled: Boolean = true,
    val invertScrollDirection: Boolean = false,
    val powerOffSign: PowerOffSign = PowerOffSign.ROCK_ON,
    val powerOffHoldMs: Long = DEFAULT_POWER_OFF_HOLD_MS,
    val powerOffJitterGraceMs: Long = DEFAULT_POWER_OFF_JITTER_GRACE_MS,
    val dragSlop: Float = DEFAULT_DRAG_SLOP,
    val tapMaxDurationMs: Long = DEFAULT_TAP_MAX_DURATION_MS,
    val longPressHoldMs: Long = DEFAULT_LONG_PRESS_HOLD_MS,
    val fistHoldMs: Long = DEFAULT_FIST_HOLD_MS,
    val scrollSwipeCooldownMs: Long = DEFAULT_SCROLL_SWIPE_COOLDOWN_MS,
    val gestureCooldownMs: Long = DEFAULT_GESTURE_COOLDOWN_MS,
    val tapCooldownMs: Long = DEFAULT_TAP_COOLDOWN_MS,
    val scrollTriggerDelta: Float = DEFAULT_SCROLL_TRIGGER_DELTA,
    val swipeTriggerDelta: Float = DEFAULT_SWIPE_TRIGGER_DELTA,
) {
    companion object {
        const val DEFAULT_MARGIN = 0.18f
        const val DEFAULT_EMA_ALPHA = 0.20f
        const val DEFAULT_DEADZONE_DP = 4f
        const val DEFAULT_PINCH_THRESHOLD = 0.055f
        const val DEFAULT_RELEASE_MULTIPLIER = 1.30f
        const val DEFAULT_RELEASE_THRESHOLD_FLOOR = 0.070f
        const val DEFAULT_DRAG_SLOP = 0.032f
        const val DEFAULT_TAP_MAX_DURATION_MS = 500L
        const val DEFAULT_LONG_PRESS_HOLD_MS = 600L
        const val DEFAULT_FIST_HOLD_MS = 750L
        const val DEFAULT_POWER_OFF_HOLD_MS = 1200L
        const val DEFAULT_POWER_OFF_JITTER_GRACE_MS = 180L
        const val DEFAULT_NO_HAND_IDLE_TIMEOUT_SEC = 60
        const val DEFAULT_SCROLL_SWIPE_COOLDOWN_MS = 320L
        const val DEFAULT_GESTURE_COOLDOWN_MS = 500L
        const val DEFAULT_TAP_COOLDOWN_MS = 250L
        const val DEFAULT_SCROLL_TRIGGER_DELTA = 0.060f
        const val DEFAULT_SWIPE_TRIGGER_DELTA = 0.080f
    }
}

enum class PinchState {
    IDLE,
    PINCH_PENDING,
    DRAGGING,
    LONG_PRESSED,
}

enum class AirHandMode {
    CURSOR,
    PINCH_PENDING,
    DRAGGING,
    LONG_PRESSED,
    FIST_HOLDING,
    POWER_OFF_HOLDING,
}

sealed class AirGestureEvent(val badgeLabel: String) {
    data class Tap(val x: Float, val y: Float) : AirGestureEvent("TAP")
    data class LongPress(val x: Float, val y: Float) : AirGestureEvent("HOLD")
    data object Grab : AirGestureEvent("GRAB")
    data object ScrollUp : AirGestureEvent("SCROLL ↑")
    data object ScrollDown : AirGestureEvent("SCROLL ↓")
    data object SwipeLeft : AirGestureEvent("SWIPE ←")
    data object SwipeRight : AirGestureEvent("SWIPE →")
    data object Back : AirGestureEvent("BACK")
    data object Home : AirGestureEvent("HOME")
    data object Recents : AirGestureEvent("RECENTS")
    data object PowerOff : AirGestureEvent("POWER OFF")
}

data class AirCursorUpdate(
    val cursorX: Float,
    val cursorY: Float,
    val shouldMoveCursor: Boolean,
    val pinchTriggered: Boolean,
    val isPinched: Boolean,
    val pinchDistance: Float,
    val pinchState: PinchState = PinchState.IDLE,
    val mode: AirHandMode = AirHandMode.CURSOR,
    val gestureEvent: AirGestureEvent? = null,
    val powerOffProgress: Float = 0f,
)

/**
 * Pure Kotlin tracking & Pinch-and-Drag controller for Air Hand Mouse:
 * - Open palm (Landmark 9) mirrored horizontally, 0.18f margin, EMA smoothing & 4dp deadzone
 * - Selectable tilt-tolerant Power-Off hand sign (Rock-On or Peace, held 1200ms with 180ms jitter grace)
 * - Index (8) + Thumb (4) Pinch & Drag state machine (IDLE -> PINCH_PENDING -> DRAGGING / LONG_PRESSED):
 *   - Release from PINCH_PENDING (<500ms) -> TAP at frozen startCursorX/Y
 *   - Hold steady (>600ms without exceeding 0.032f drag slop) -> HOLD (Long Press) at startCursorX/Y
 *   - Move past 0.032f drag slop (when extra gestures ON) -> GRAB / DRAGGING chunked swipes (320ms cooldown)
 * - Middle (12) + Thumb (4) quick pinch -> BACK
 * - Ring (16) + Thumb (4) quick pinch -> RECENTS
 * - Independent Closed Fist (all 4 fingertips curled + thumb tucked <= handSize * 0.55f for 750ms) -> HOME
 */
class AirHandMouseTracker {

    private var hasInitialPoint = false
    private var smoothedX = 0f
    private var smoothedY = 0f
    private var committedX = 0f
    private var committedY = 0f

    // Pinch & Drag state machine (Index 8 + Thumb 4)
    private var pinchState = PinchState.IDLE
    private var startCursorX = 0f
    private var startCursorY = 0f
    private var anchorPalmX = 0f
    private var anchorPalmY = 0f
    private var pinchStartTime = 0L
    private var lastScrollSwipeMs = 0L
    private var lastTapMs = -10_000L

    // Middle+Thumb (Back) & Ring+Thumb (Recents) state
    private var isMiddlePinched = false
    private var middlePinchStartMs = 0L
    private var isRingPinched = false
    private var ringPinchStartMs = 0L

    // Closed fist hold state
    private var fistStartMs = -1L
    private var fistHomeFired = false

    // Cooldown across discrete nav gestures (Back/Recents/Home)
    private var lastNavGestureMs = -10_000L

    // Selectable Power-Off sign (Rock-On / Peace) hold state
    private var powerOffStartMs = -1L
    private var powerOffLastMatchMs = 0L
    private var powerOffLastProgress = 0f
    private var powerOffFired = false

    fun reset() {
        hasInitialPoint = false
        smoothedX = 0f
        smoothedY = 0f
        committedX = 0f
        committedY = 0f
        clearPinchState()
        lastTapMs = -10_000L
        isMiddlePinched = false
        middlePinchStartMs = 0L
        isRingPinched = false
        ringPinchStartMs = 0L
        fistStartMs = -1L
        fistHomeFired = false
        lastNavGestureMs = -10_000L
        resetPowerOffState()
    }

    private fun resetPowerOffState() {
        powerOffStartMs = -1L
        powerOffLastMatchMs = 0L
        powerOffLastProgress = 0f
        powerOffFired = false
    }

    private fun clearPinchState() {
        pinchState = PinchState.IDLE
        startCursorX = 0f
        startCursorY = 0f
        anchorPalmX = 0f
        anchorPalmY = 0f
        pinchStartTime = 0L
        lastScrollSwipeMs = 0L
    }

    fun currentIsPinched(): Boolean = pinchState != PinchState.IDLE

    fun currentPinchState(): PinchState = pinchState

    /**
     * Backward-compatible helper for 3-point cursor + quick-tap/drag testing.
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
        val synthetic = MutableList(21) { HandLandmarkPoint(palmX, palmY + 0.18f) }
        synthetic[LANDMARK_WRIST] = HandLandmarkPoint(palmX, (palmY + 0.22f).coerceAtMost(1f))
        synthetic[LANDMARK_THUMB_TIP] = HandLandmarkPoint(thumbTipX, thumbTipY)
        synthetic[LANDMARK_INDEX_PIP] = HandLandmarkPoint(indexTipX, (indexTipY + 0.08f).coerceAtMost(1f))
        synthetic[LANDMARK_INDEX_TIP] = HandLandmarkPoint(indexTipX, indexTipY)
        synthetic[LANDMARK_PALM_CENTER] = HandLandmarkPoint(palmX, palmY)
        synthetic[LANDMARK_MIDDLE_PIP] = HandLandmarkPoint(palmX, (palmY - 0.05f).coerceAtLeast(0f))
        synthetic[LANDMARK_MIDDLE_TIP] = HandLandmarkPoint(palmX, (palmY - 0.16f).coerceAtLeast(0f))
        synthetic[LANDMARK_RING_PIP] = HandLandmarkPoint((palmX + 0.08f).coerceAtMost(1f), (palmY - 0.05f).coerceAtLeast(0f))
        synthetic[LANDMARK_RING_TIP] = HandLandmarkPoint((palmX + 0.08f).coerceAtMost(1f), (palmY - 0.16f).coerceAtLeast(0f))
        synthetic[LANDMARK_PINKY_PIP] = HandLandmarkPoint((palmX + 0.16f).coerceAtMost(1f), (palmY - 0.03f).coerceAtLeast(0f))
        synthetic[LANDMARK_PINKY_TIP] = HandLandmarkPoint((palmX + 0.16f).coerceAtMost(1f), (palmY - 0.14f).coerceAtLeast(0f))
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
                isPinched = pinchState != PinchState.IDLE,
                pinchDistance = 1f,
                pinchState = pinchState,
                mode = modeForPinchState(pinchState),
                gestureEvent = null,
            )
        }

        val safeW = screenWidth.coerceAtLeast(1f)
        val safeH = screenHeight.coerceAtLeast(1f)
        val safeDensity = density.coerceAtLeast(1f)
        val margin = config.margin.coerceIn(0f, 0.40f)
        val activeSpan = (1f - 2f * margin).coerceAtLeast(0.05f)
        val alpha = config.emaAlpha.coerceIn(0.05f, 0.95f)

        val wrist = landmarks[LANDMARK_WRIST]
        val thumbTip = landmarks[LANDMARK_THUMB_TIP]
        val indexPip = landmarks[LANDMARK_INDEX_PIP]
        val indexTip = landmarks[LANDMARK_INDEX_TIP]
        val palm = landmarks[LANDMARK_PALM_CENTER]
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
            pinchThreshold * config.releaseMultiplier,
            config.releaseThresholdFloor,
        )

        var shouldMove = false

        // 1. Always initialize cursor on first seen frame
        if (!hasInitialPoint) {
            smoothedX = targetX
            smoothedY = targetY
            committedX = targetX
            committedY = targetY
            hasInitialPoint = true
            shouldMove = true
        }

        // 1b. Selectable Power-Off Hand Sign (Rock-On / Peace) — pauses cursor & suppresses all other gestures while locked
        if (config.powerOffSign != PowerOffSign.OFF) {
            val poseMatched = matchesPowerOffSign(landmarks, config.powerOffSign)
            if (poseMatched) {
                if (powerOffStartMs < 0L) {
                    powerOffStartMs = timestampMs
                    powerOffFired = false
                }
                powerOffLastMatchMs = timestampMs
                val heldMs = (timestampMs - powerOffStartMs).coerceAtLeast(0L)
                val progress = (heldMs.toFloat() / config.powerOffHoldMs.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                powerOffLastProgress = progress

                // Suppress Tap, Long Press, Pinch Drag, Back, Recents, and Closed-Fist Home
                clearPinchState()
                isMiddlePinched = false
                isRingPinched = false
                fistStartMs = -1L
                fistHomeFired = false

                var powerOffEvent: AirGestureEvent? = null
                if (!powerOffFired && heldMs >= config.powerOffHoldMs) {
                    powerOffFired = true
                    powerOffEvent = AirGestureEvent.PowerOff
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
                    mode = AirHandMode.POWER_OFF_HOLDING,
                    gestureEvent = powerOffEvent,
                    powerOffProgress = if (powerOffEvent != null) 1f else progress,
                )
            } else if (powerOffStartMs >= 0L && !powerOffFired) {
                val gapMs = (timestampMs - powerOffLastMatchMs).coerceAtLeast(0L)
                if (gapMs <= config.powerOffJitterGraceMs) {
                    // Single-frame jitter grace: keep cursor frozen & other gestures suppressed
                    clearPinchState()
                    isMiddlePinched = false
                    isRingPinched = false
                    fistStartMs = -1L
                    fistHomeFired = false
                    return AirCursorUpdate(
                        cursorX = committedX.coerceIn(0f, safeW),
                        cursorY = committedY.coerceIn(0f, safeH),
                        shouldMoveCursor = false,
                        pinchTriggered = false,
                        isPinched = false,
                        pinchDistance = indexPinchDist,
                        pinchState = PinchState.IDLE,
                        mode = AirHandMode.POWER_OFF_HOLDING,
                        gestureEvent = null,
                        powerOffProgress = powerOffLastProgress.coerceIn(0f, 0.99f),
                    )
                } else {
                    resetPowerOffState()
                }
            } else {
                resetPowerOffState()
            }
        } else {
            resetPowerOffState()
        }

        // 2. Active Pinch & Drag State Machine (Index 8 + Thumb 4)
        if (pinchState != PinchState.IDLE) {
            // Suppress Back, Recents, and Fist checks while the pinch is active
            isMiddlePinched = false
            isRingPinched = false
            fistStartMs = -1L
            fistHomeFired = false

            // On Pinch Release (dist > releaseThreshold)
            if (indexPinchDist > releaseThreshold) {
                val elapsed = (timestampMs - pinchStartTime).coerceAtLeast(0L)
                var releaseEvent: AirGestureEvent? = null
                if (pinchState == PinchState.PINCH_PENDING &&
                    elapsed < config.tapMaxDurationMs &&
                    (timestampMs - lastTapMs) >= config.tapCooldownMs
                ) {
                    releaseEvent = AirGestureEvent.Tap(startCursorX, startCursorY)
                    lastTapMs = timestampMs
                }
                clearPinchState()
                // Resume EMA smoothing cleanly from the frozen cursor location
                smoothedX = committedX
                smoothedY = committedY
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = shouldMove,
                    pinchTriggered = releaseEvent is AirGestureEvent.Tap,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = releaseEvent,
                )
            }

            // Still holding pinch
            val elapsed = (timestampMs - pinchStartTime).coerceAtLeast(0L)
            val dx = mirroredPalmX - anchorPalmX
            val dy = palm.y - anchorPalmY
            val moveDist = hypot(dx, dy)
            var activeEvent: AirGestureEvent? = null

            when (pinchState) {
                PinchState.PINCH_PENDING -> {
                    // Cursor movement frozen in PINCH_PENDING
                    if (config.extraGesturesEnabled && moveDist > config.dragSlop) {
                        pinchState = PinchState.DRAGGING
                        activeEvent = AirGestureEvent.Grab
                    } else if (elapsed > config.longPressHoldMs && moveDist <= config.dragSlop) {
                        pinchState = PinchState.LONG_PRESSED
                        activeEvent = AirGestureEvent.LongPress(startCursorX, startCursorY)
                    }
                }

                PinchState.DRAGGING -> {
                    val swipeCooldownReady = (timestampMs - lastScrollSwipeMs) >= config.scrollSwipeCooldownMs
                    if (swipeCooldownReady) {
                        if (abs(dy) >= abs(dx) && dy < -config.scrollTriggerDelta) {
                            activeEvent = if (config.invertScrollDirection) {
                                AirGestureEvent.ScrollUp
                            } else {
                                AirGestureEvent.ScrollDown
                            }
                            anchorPalmX = mirroredPalmX
                            anchorPalmY = palm.y
                            lastScrollSwipeMs = timestampMs
                        } else if (abs(dy) >= abs(dx) && dy > config.scrollTriggerDelta) {
                            activeEvent = if (config.invertScrollDirection) {
                                AirGestureEvent.ScrollDown
                            } else {
                                AirGestureEvent.ScrollUp
                            }
                            anchorPalmX = mirroredPalmX
                            anchorPalmY = palm.y
                            lastScrollSwipeMs = timestampMs
                        } else if (abs(dx) > abs(dy) && dx < -config.swipeTriggerDelta) {
                            activeEvent = AirGestureEvent.SwipeLeft
                            anchorPalmX = mirroredPalmX
                            anchorPalmY = palm.y
                            lastScrollSwipeMs = timestampMs
                        } else if (abs(dx) > abs(dy) && dx > config.swipeTriggerDelta) {
                            activeEvent = AirGestureEvent.SwipeRight
                            anchorPalmX = mirroredPalmX
                            anchorPalmY = palm.y
                            lastScrollSwipeMs = timestampMs
                        }
                    }
                }

                PinchState.LONG_PRESSED,
                PinchState.IDLE,
                -> Unit
            }

            return AirCursorUpdate(
                cursorX = committedX.coerceIn(0f, safeW),
                cursorY = committedY.coerceIn(0f, safeH),
                shouldMoveCursor = shouldMove,
                pinchTriggered = activeEvent is AirGestureEvent.LongPress,
                isPinched = true,
                pinchDistance = indexPinchDist,
                pinchState = pinchState,
                mode = modeForPinchState(pinchState),
                gestureEvent = activeEvent,
            )
        }

        // Check Pinch Start: IDLE -> PINCH_PENDING
        if (!isMiddlePinched && !isRingPinched && indexPinchDist < pinchThreshold) {
            pinchState = PinchState.PINCH_PENDING
            startCursorX = committedX.coerceIn(1f, safeW - 1f)
            startCursorY = committedY.coerceIn(1f, safeH - 1f)
            anchorPalmX = mirroredPalmX
            anchorPalmY = palm.y
            pinchStartTime = timestampMs
            lastScrollSwipeMs = 0L
            fistStartMs = -1L
            fistHomeFired = false
            return AirCursorUpdate(
                cursorX = committedX.coerceIn(0f, safeW),
                cursorY = committedY.coerceIn(0f, safeH),
                shouldMoveCursor = shouldMove,
                pinchTriggered = false,
                isPinched = true,
                pinchDistance = indexPinchDist,
                pinchState = PinchState.PINCH_PENDING,
                mode = AirHandMode.PINCH_PENDING,
                gestureEvent = null,
            )
        }

        // 3. Extra discrete navigation gestures (Back, Recents, Closed-Fist Home)
        val navCooldownReady = (timestampMs - lastNavGestureMs) >= config.gestureCooldownMs
        if (config.extraGesturesEnabled) {
            // 3a. Middle+Thumb quick pinch -> Back
            if (isMiddlePinched) {
                if (middlePinchDist > releaseThreshold) {
                    val heldMs = (timestampMs - middlePinchStartMs).coerceAtLeast(0L)
                    var event: AirGestureEvent? = null
                    if (heldMs <= config.tapMaxDurationMs && navCooldownReady) {
                        event = AirGestureEvent.Back
                        lastNavGestureMs = timestampMs
                    }
                    isMiddlePinched = false
                    return AirCursorUpdate(
                        cursorX = committedX.coerceIn(0f, safeW),
                        cursorY = committedY.coerceIn(0f, safeH),
                        shouldMoveCursor = false,
                        pinchTriggered = event != null,
                        isPinched = false,
                        pinchDistance = indexPinchDist,
                        pinchState = PinchState.IDLE,
                        mode = AirHandMode.CURSOR,
                        gestureEvent = event,
                    )
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = null,
                )
            }

            // 3b. Ring+Thumb quick pinch -> Recents
            if (isRingPinched) {
                if (ringPinchDist > releaseThreshold) {
                    val heldMs = (timestampMs - ringPinchStartMs).coerceAtLeast(0L)
                    var event: AirGestureEvent? = null
                    if (heldMs <= config.tapMaxDurationMs && navCooldownReady) {
                        event = AirGestureEvent.Recents
                        lastNavGestureMs = timestampMs
                    }
                    isRingPinched = false
                    return AirCursorUpdate(
                        cursorX = committedX.coerceIn(0f, safeW),
                        cursorY = committedY.coerceIn(0f, safeH),
                        shouldMoveCursor = false,
                        pinchTriggered = event != null,
                        isPinched = false,
                        pinchDistance = indexPinchDist,
                        pinchState = PinchState.IDLE,
                        mode = AirHandMode.CURSOR,
                        gestureEvent = event,
                    )
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = null,
                )
            }

            // 3c. Independent Closed Fist -> Home (all 4 fingertips curled + thumb tucked <= handSize * 0.55f for 750ms)
            val handSize = hypot(palm.x - wrist.x, palm.y - wrist.y).coerceAtLeast(0.05f)
            val indexCurled = hypot(indexTip.x - wrist.x, indexTip.y - wrist.y) <
                hypot(indexPip.x - wrist.x, indexPip.y - wrist.y) * FIST_CURL_RATIO
            val middleCurled = hypot(middleTip.x - wrist.x, middleTip.y - wrist.y) <
                hypot(middlePip.x - wrist.x, middlePip.y - wrist.y) * FIST_CURL_RATIO
            val ringCurled = hypot(ringTip.x - wrist.x, ringTip.y - wrist.y) <
                hypot(ringPip.x - wrist.x, ringPip.y - wrist.y) * FIST_CURL_RATIO
            val pinkyCurled = hypot(pinkyTip.x - wrist.x, pinkyTip.y - wrist.y) <
                hypot(pinkyPip.x - wrist.x, pinkyPip.y - wrist.y) * FIST_CURL_RATIO
            val thumbTucked = hypot(thumbTip.x - palm.x, thumbTip.y - palm.y) <= handSize * FIST_THUMB_PALM_RATIO

            val isClosedFist = indexCurled && middleCurled && ringCurled && pinkyCurled && thumbTucked
            if (isClosedFist) {
                var event: AirGestureEvent? = null
                if (fistStartMs < 0L) {
                    fistStartMs = timestampMs
                    fistHomeFired = false
                } else if (!fistHomeFired && (timestampMs - fistStartMs) >= config.fistHoldMs && navCooldownReady) {
                    event = AirGestureEvent.Home
                    fistHomeFired = true
                    lastNavGestureMs = timestampMs
                }
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
                    mode = AirHandMode.FIST_HOLDING,
                    gestureEvent = event,
                )
            } else {
                fistStartMs = -1L
                fistHomeFired = false
            }

            // 3d. Middle+Thumb or Ring+Thumb pinch entry
            if (middlePinchDist < pinchThreshold &&
                middlePinchDist < indexPinchDist &&
                middlePinchDist <= ringPinchDist
            ) {
                isMiddlePinched = true
                middlePinchStartMs = timestampMs
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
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
                return AirCursorUpdate(
                    cursorX = committedX.coerceIn(0f, safeW),
                    cursorY = committedY.coerceIn(0f, safeH),
                    shouldMoveCursor = false,
                    pinchTriggered = false,
                    isPinched = false,
                    pinchDistance = indexPinchDist,
                    pinchState = PinchState.IDLE,
                    mode = AirHandMode.CURSOR,
                    gestureEvent = null,
                )
            }
        } else {
            isMiddlePinched = false
            isRingPinched = false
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
            pinchState = PinchState.IDLE,
            mode = AirHandMode.CURSOR,
            gestureEvent = null,
        )
    }

    private fun modeForPinchState(state: PinchState): AirHandMode = when (state) {
        PinchState.IDLE -> AirHandMode.CURSOR
        PinchState.PINCH_PENDING -> AirHandMode.PINCH_PENDING
        PinchState.DRAGGING -> AirHandMode.DRAGGING
        PinchState.LONG_PRESSED -> AirHandMode.LONG_PRESSED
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

        private const val FIST_CURL_RATIO = 1.15f
        private const val FIST_THUMB_PALM_RATIO = 0.55f

        // Tilt-tolerant distance-from-wrist ratios for Rock-On & Peace power-off signs
        private const val ROCK_INDEX_EXTEND_RATIO = 1.15f
        private const val ROCK_PINKY_EXTEND_RATIO = 1.12f
        private const val ROCK_MIDDLE_CURL_RATIO = 1.10f
        private const val ROCK_RING_CURL_RATIO = 1.10f

        private const val PEACE_INDEX_EXTEND_RATIO = 1.15f
        private const val PEACE_MIDDLE_EXTEND_RATIO = 1.15f
        private const val PEACE_V_SEPARATION_RATIO = 0.18f
        private const val PEACE_RING_CURL_RATIO = 1.12f
        private const val PEACE_PINKY_CURL_RATIO = 1.12f

        fun matchesPowerOffSign(
            landmarks: List<HandLandmarkPoint>,
            sign: PowerOffSign,
        ): Boolean {
            if (sign == PowerOffSign.OFF || landmarks.size < MIN_LANDMARK_COUNT) return false
            val wrist = landmarks[LANDMARK_WRIST]
            val indexPip = landmarks[LANDMARK_INDEX_PIP]
            val indexTip = landmarks[LANDMARK_INDEX_TIP]
            val palm = landmarks[LANDMARK_PALM_CENTER]
            val middlePip = landmarks[LANDMARK_MIDDLE_PIP]
            val middleTip = landmarks[LANDMARK_MIDDLE_TIP]
            val ringPip = landmarks[LANDMARK_RING_PIP]
            val ringTip = landmarks[LANDMARK_RING_TIP]
            val pinkyPip = landmarks[LANDMARK_PINKY_PIP]
            val pinkyTip = landmarks[LANDMARK_PINKY_TIP]

            val handSize = dist(wrist, palm).coerceAtLeast(0.05f)
            val dIndexTip = dist(indexTip, wrist)
            val dIndexPip = dist(indexPip, wrist)
            val dMiddleTip = dist(middleTip, wrist)
            val dMiddlePip = dist(middlePip, wrist)
            val dRingTip = dist(ringTip, wrist)
            val dRingPip = dist(ringPip, wrist)
            val dPinkyTip = dist(pinkyTip, wrist)
            val dPinkyPip = dist(pinkyPip, wrist)

            return when (sign) {
                PowerOffSign.ROCK_ON -> {
                    // Thumb position intentionally ignored so both thumb-in and thumb-out Rock-On work reliably.
                    dIndexTip > dIndexPip * ROCK_INDEX_EXTEND_RATIO &&
                        dPinkyTip > dPinkyPip * ROCK_PINKY_EXTEND_RATIO &&
                        dMiddleTip < dMiddlePip * ROCK_MIDDLE_CURL_RATIO &&
                        dRingTip < dRingPip * ROCK_RING_CURL_RATIO
                }

                PowerOffSign.PEACE -> {
                    val vSpread = dist(indexTip, middleTip)
                    dIndexTip > dIndexPip * PEACE_INDEX_EXTEND_RATIO &&
                        dMiddleTip > dMiddlePip * PEACE_MIDDLE_EXTEND_RATIO &&
                        vSpread > handSize * PEACE_V_SEPARATION_RATIO &&
                        dRingTip < dRingPip * PEACE_RING_CURL_RATIO &&
                        dPinkyTip < dPinkyPip * PEACE_PINKY_CURL_RATIO
                }

                PowerOffSign.OFF -> false
            }
        }

        private fun dist(a: HandLandmarkPoint, b: HandLandmarkPoint): Float =
            hypot(a.x - b.x, a.y - b.y)
    }
}
