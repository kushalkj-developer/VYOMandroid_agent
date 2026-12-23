package com.example.accessibility

import android.media.AudioManager
import java.util.Locale
import kotlin.math.hypot

enum class AutoWakeState {
    IDLE,
    ARMED_WAKE_WINDOW,
    ACTIVE_LIVE,
}

enum class AutoWakeAction(val label: String) {
    VOICE_LIVE("Voice Live"),
    AIR_HAND_MOUSE("Air Hand Mouse"),
    BOTH("Both");

    companion object {
        fun fromName(raw: String?): AutoWakeAction =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BOTH
    }
}

enum class AutoWakeTriggerSource(val label: String) {
    MANUAL_TAP("Wake Now"),
    VOICE_KEYWORD("Voice “VYOM”"),
    HAND_GESTURE("Hand Gesture"),
}

data class AutoWakeConfig(
    val enabled: Boolean = false,
    val windowDurationSeconds: Int = DEFAULT_WINDOW_SECONDS,
    val voiceTriggerEnabled: Boolean = true,
    val handTriggerEnabled: Boolean = true,
    val actionOnWake: AutoWakeAction = AutoWakeAction.BOTH,
    val skipWhenLowBattery: Boolean = true,
    val autoWakeExtraAirGestures: Boolean = true,
) {
    companion object {
        const val MIN_WINDOW_SECONDS = 5
        const val MAX_WINDOW_SECONDS = 30
        const val DEFAULT_WINDOW_SECONDS = 10
        const val UNLOCK_COOLDOWN_MS = 5_000L
        const val LOW_BATTERY_THRESHOLD_PERCENT = 15
        const val HAND_POSE_HOLD_MS = 450L
    }
}

data class AutoWakeSnapshot(
    val state: AutoWakeState = AutoWakeState.IDLE,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = AutoWakeConfig.DEFAULT_WINDOW_SECONDS,
    val voiceListeningActive: Boolean = false,
    val handWatchingActive: Boolean = false,
    val backgroundBlockedNote: String = "",
    val lastTriggerSource: AutoWakeTriggerSource? = null,
    val lastSkipReason: String = "",
)

object AutoWakePolicy {

    enum class SkipReason(val label: String) {
        NONE(""),
        FEATURE_DISABLED("Auto-Wake is turned off"),
        NO_TRIGGER_SOURCE("Enable Voice or Hand trigger first"),
        ALREADY_ACTIVE("Wake window already active"),
        VOICE_LIVE_ACTIVE("VYOM Voice Live is already active"),
        AIR_MOUSE_ACTIVE("Air Hand Mouse is already active"),
        CALL_ACTIVE("Skipped during active phone/VoIP call"),
        COOLDOWN_ACTIVE("Skipped within 5s unlock cooldown"),
        LOW_BATTERY("Skipped because battery is below 15%"),
    }

    private val NON_ALNUM_SPACE = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE = Regex("\\s+")

    private val WAKE_TOKENS = setOf(
        "vyom",
        "viom",
        "vyoom",
        "biyom",
        "vyome",
    )

    private val WAKE_PHRASES = listOf(
        "hey vyom",
        "ok vyom",
        "v y o m",
        "hey viom",
        "ok viom",
        "hey vyoom",
        "vyom wake",
        "vyom",
        "viom",
        "vyoom",
        "biyom",
    )

    fun evaluateUnlockEligibility(
        config: AutoWakeConfig,
        currentState: AutoWakeState,
        isVoiceLiveActive: Boolean,
        isAirHandMouseActive: Boolean,
        audioMode: Int,
        nowElapsedMs: Long,
        lastWindowEndedElapsedMs: Long,
        batteryPercent: Int,
    ): SkipReason {
        if (!config.enabled) return SkipReason.FEATURE_DISABLED
        if (!config.voiceTriggerEnabled && !config.handTriggerEnabled) return SkipReason.NO_TRIGGER_SOURCE
        if (currentState != AutoWakeState.IDLE) return SkipReason.ALREADY_ACTIVE
        if (isVoiceLiveActive) return SkipReason.VOICE_LIVE_ACTIVE
        if (isAirHandMouseActive) return SkipReason.AIR_MOUSE_ACTIVE
        if (audioMode != AudioManager.MODE_NORMAL) return SkipReason.CALL_ACTIVE
        if (lastWindowEndedElapsedMs > 0L &&
            (nowElapsedMs - lastWindowEndedElapsedMs) in 0 until AutoWakeConfig.UNLOCK_COOLDOWN_MS
        ) {
            return SkipReason.COOLDOWN_ACTIVE
        }
        if (config.skipWhenLowBattery &&
            batteryPercent in 0 until AutoWakeConfig.LOW_BATTERY_THRESHOLD_PERCENT
        ) {
            return SkipReason.LOW_BATTERY
        }
        return SkipReason.NONE
    }

    fun matchesWakeKeyword(rawTranscript: String): Boolean {
        val normalized = rawTranscript
            .lowercase(Locale.US)
            .replace(NON_ALNUM_SPACE, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
        if (normalized.isEmpty()) return false

        val padded = " $normalized "
        for (phrase in WAKE_PHRASES) {
            if (padded.contains(" $phrase ")) return true
        }

        val words = normalized.split(' ')
        for (word in words) {
            if (word in WAKE_TOKENS) return true
        }

        val compact = normalized.replace(" ", "")
        return compact == "vyom" || compact == "heyvyom" || compact == "okvyom" || compact == "viom"
    }
}

/**
 * Requires an intentional wake pose (open palm raised cleanly or Index+Thumb pinch)
 * held steadily for ~450ms so brief hand movement on unlock does not cause false wakes.
 */
class AutoWakeHandPoseDetector(
    private val holdRequiredMs: Long = AutoWakeConfig.HAND_POSE_HOLD_MS,
    private val pinchThreshold: Float = AirHandMouseConfig.DEFAULT_PINCH_THRESHOLD,
) {
    private var poseStartMs = -1L
    private var lastHandSeenMs = -1L

    fun reset() {
        poseStartMs = -1L
        lastHandSeenMs = -1L
    }

    fun onNoHand(timestampMs: Long) {
        if (lastHandSeenMs >= 0L && (timestampMs - lastHandSeenMs) > MISSING_HAND_GRACE_MS) {
            poseStartMs = -1L
        }
    }

    fun onLandmarks(landmarks: List<HandLandmarkPoint>, timestampMs: Long): Boolean {
        if (landmarks.size < AirHandMouseTracker.MIN_LANDMARK_COUNT) {
            onNoHand(timestampMs)
            return false
        }
        lastHandSeenMs = timestampMs

        val wrist = landmarks[AirHandMouseTracker.LANDMARK_WRIST]
        val thumbTip = landmarks[AirHandMouseTracker.LANDMARK_THUMB_TIP]
        val indexPip = landmarks[AirHandMouseTracker.LANDMARK_INDEX_PIP]
        val indexTip = landmarks[AirHandMouseTracker.LANDMARK_INDEX_TIP]
        val palm = landmarks[AirHandMouseTracker.LANDMARK_PALM_CENTER]
        val middlePip = landmarks[AirHandMouseTracker.LANDMARK_MIDDLE_PIP]
        val middleTip = landmarks[AirHandMouseTracker.LANDMARK_MIDDLE_TIP]
        val ringPip = landmarks[AirHandMouseTracker.LANDMARK_RING_PIP]
        val ringTip = landmarks[AirHandMouseTracker.LANDMARK_RING_TIP]
        val pinkyPip = landmarks[AirHandMouseTracker.LANDMARK_PINKY_PIP]
        val pinkyTip = landmarks[AirHandMouseTracker.LANDMARK_PINKY_TIP]

        val palmInFrame = palm.x in 0.10f..0.90f && palm.y in 0.10f..0.90f
        val handScale = hypot(palm.x - wrist.x, palm.y - wrist.y)
        val validHandScale = handScale >= 0.04f

        val openPalmRaised = palmInFrame && validHandScale &&
            isFingerExtendedUp(wrist, indexPip, indexTip) &&
            isFingerExtendedUp(wrist, middlePip, middleTip) &&
            isFingerExtendedUp(wrist, ringPip, ringTip) &&
            isFingerExtendedUp(wrist, pinkyPip, pinkyTip)

        val deliberatePinch = palmInFrame && validHandScale &&
            hypot(indexTip.x - thumbTip.x, indexTip.y - thumbTip.y) < pinchThreshold

        val middlePinch = palmInFrame && validHandScale &&
            hypot(middleTip.x - thumbTip.x, middleTip.y - thumbTip.y) < pinchThreshold

        val ringPinch = palmInFrame && validHandScale &&
            hypot(ringTip.x - thumbTip.x, ringTip.y - thumbTip.y) < pinchThreshold

        val fistCurled = palmInFrame && validHandScale &&
            hypot(indexTip.x - wrist.x, indexTip.y - wrist.y) < hypot(indexPip.x - wrist.x, indexPip.y - wrist.y) * 1.15f &&
            hypot(middleTip.x - wrist.x, middleTip.y - wrist.y) < hypot(middlePip.x - wrist.x, middlePip.y - wrist.y) * 1.15f &&
            hypot(ringTip.x - wrist.x, ringTip.y - wrist.y) < hypot(ringPip.x - wrist.x, ringPip.y - wrist.y) * 1.15f &&
            hypot(pinkyTip.x - wrist.x, pinkyTip.y - wrist.y) < hypot(pinkyPip.x - wrist.x, pinkyPip.y - wrist.y) * 1.15f

        val anyValidWakePose = openPalmRaised || deliberatePinch || middlePinch || ringPinch || fistCurled

        if (anyValidWakePose) {
            if (poseStartMs < 0L) {
                poseStartMs = timestampMs
                return false
            }
            return (timestampMs - poseStartMs) >= holdRequiredMs
        } else {
            poseStartMs = -1L
            return false
        }
    }

    private fun isFingerExtendedUp(
        wrist: HandLandmarkPoint,
        pip: HandLandmarkPoint,
        tip: HandLandmarkPoint,
    ): Boolean {
        if (tip.y >= pip.y - EXTEND_Y_MARGIN) return false
        val tipDist = hypot(tip.x - wrist.x, tip.y - wrist.y)
        val pipDist = hypot(pip.x - wrist.x, pip.y - wrist.y)
        return tipDist > pipDist * EXTEND_DIST_RATIO
    }

    companion object {
        private const val MISSING_HAND_GRACE_MS = 180L
        private const val EXTEND_Y_MARGIN = 0.02f
        private const val EXTEND_DIST_RATIO = 1.12f
    }
}
