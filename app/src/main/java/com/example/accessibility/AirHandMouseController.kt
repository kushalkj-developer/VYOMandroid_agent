package com.example.accessibility

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AirHandMouseStatusSnapshot(
    val enabled: Boolean = false,
    val running: Boolean = false,
    val handDetected: Boolean = false,
    val isPinched: Boolean = false,
    val mode: AirHandMode = AirHandMode.CURSOR,
    val lastGestureLabel: String = "",
    val statusText: String = "Off",
    val modelState: HandLandmarkerModelState = HandLandmarkerModelState.NotDownloaded,
    val smoothingAlpha: Float = AirHandMouseConfig.DEFAULT_EMA_ALPHA,
    val pinchThreshold: Float = AirHandMouseConfig.DEFAULT_PINCH_THRESHOLD,
    val extraGesturesEnabled: Boolean = true,
)

/**
 * Shared state bus coordinating AirCursorOverlayService, HandLandmarkerModelManager,
 * and VoiceEngineViewModel / Access UI controls.
 */
object AirHandMouseController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(AirHandMouseStatusSnapshot())
    val state: StateFlow<AirHandMouseStatusSnapshot> = _state.asStateFlow()

    fun refreshModelState(context: Context) {
        if (downloadJob?.isActive == true) return
        val nextModelState = if (HandLandmarkerModelManager.isModelReady(context)) {
            HandLandmarkerModelState.Ready(HandLandmarkerModelManager.modelFile(context).absolutePath)
        } else {
            HandLandmarkerModelState.NotDownloaded
        }
        _state.update { it.copy(modelState = nextModelState) }
    }

    fun updateConfig(
        smoothingAlpha: Float,
        pinchThreshold: Float,
        extraGesturesEnabled: Boolean = _state.value.extraGesturesEnabled,
    ) {
        _state.update {
            it.copy(
                smoothingAlpha = smoothingAlpha.coerceIn(0.10f, 0.45f),
                pinchThreshold = pinchThreshold.coerceIn(0.030f, 0.095f),
                extraGesturesEnabled = extraGesturesEnabled,
            )
        }
    }

    fun currentConfig(): AirHandMouseConfig {
        val st = _state.value
        return AirHandMouseConfig(
            margin = AirHandMouseConfig.DEFAULT_MARGIN,
            emaAlpha = st.smoothingAlpha,
            deadzoneDp = AirHandMouseConfig.DEFAULT_DEADZONE_DP,
            pinchThreshold = st.pinchThreshold,
            extraGesturesEnabled = st.extraGesturesEnabled,
        )
    }

    fun startAirHandMouse(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
            _state.update {
                it.copy(
                    enabled = false,
                    running = false,
                    statusText = "Requires Android 9 (API 28) or higher.",
                )
            }
            return
        }
        val appContext = context.applicationContext
        ZioGestureAccessibilityService.setHostContext(appContext)
        _state.update { it.copy(enabled = true) }

        if (HandLandmarkerModelManager.isModelReady(appContext)) {
            _state.update {
                it.copy(
                    modelState = HandLandmarkerModelState.Ready(
                        HandLandmarkerModelManager.modelFile(appContext).absolutePath,
                    ),
                    statusText = "Starting camera & reticle…",
                )
            }
            launchService(appContext)
            return
        }

        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            _state.update {
                it.copy(
                    modelState = HandLandmarkerModelState.Downloading(0, 0L, -1L),
                    statusText = "Downloading Hand Landmarker model…",
                )
            }
            val result = HandLandmarkerModelManager.ensureModelDownloaded(appContext) { pct, down, total ->
                _state.update {
                    it.copy(
                        modelState = HandLandmarkerModelState.Downloading(pct, down, total),
                        statusText = "Downloading model… $pct%",
                    )
                }
            }
            result.fold(
                onSuccess = { file ->
                    _state.update {
                        it.copy(
                            modelState = HandLandmarkerModelState.Ready(file.absolutePath),
                            statusText = "Starting Air Hand Mouse…",
                        )
                    }
                    if (_state.value.enabled) {
                        launchService(appContext)
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            enabled = false,
                            running = false,
                            modelState = HandLandmarkerModelState.Error(
                                err.message ?: "Failed to download hand_landmarker.task",
                            ),
                            statusText = err.message ?: "Model download failed",
                        )
                    }
                },
            )
        }
    }

    fun stopAirHandMouse(context: Context) {
        downloadJob?.cancel()
        downloadJob = null
        val appContext = context.applicationContext
        _state.update {
            it.copy(
                enabled = false,
                running = false,
                handDetected = false,
                isPinched = false,
                mode = AirHandMode.CURSOR,
                statusText = "Off",
            )
        }
        val intent = Intent(appContext, AirCursorOverlayService::class.java).apply {
            action = AirCursorOverlayService.ACTION_STOP
        }
        try {
            appContext.stopService(intent)
        } catch (_: Exception) {
        }
    }

    internal fun onServiceRunningChanged(running: Boolean, statusText: String) {
        _state.update {
            it.copy(
                enabled = running,
                running = running,
                handDetected = if (running) it.handDetected else false,
                isPinched = if (running) it.isPinched else false,
                mode = if (running) it.mode else AirHandMode.CURSOR,
                statusText = statusText,
            )
        }
    }

    internal fun onHandStateUpdated(
        handDetected: Boolean,
        isPinched: Boolean,
        mode: AirHandMode = AirHandMode.CURSOR,
        gestureLabel: String? = null,
    ) {
        _state.update {
            val nextBadge = gestureLabel ?: it.lastGestureLabel
            if (it.handDetected == handDetected &&
                it.isPinched == isPinched &&
                it.mode == mode &&
                it.lastGestureLabel == nextBadge
            ) {
                it
            } else {
                it.copy(
                    handDetected = handDetected,
                    isPinched = isPinched,
                    mode = mode,
                    lastGestureLabel = nextBadge,
                )
            }
        }
    }

    private fun launchService(context: Context) {
        val intent = Intent(context, AirCursorOverlayService::class.java).apply {
            action = AirCursorOverlayService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }
}
