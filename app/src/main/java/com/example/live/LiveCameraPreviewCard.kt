package com.example.live

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.VoidBlack
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Modular CameraX live viewfinder for Gemini Live-style surroundings analysis.
 * Samples upright scaled Bitmaps cleanly in the background at most once every 1.2s.
 */
@Composable
fun LiveCameraPreviewCard(
    useFrontCamera: Boolean,
    onFrameAvailable: (Bitmap) -> Unit,
    onFlipCamera: () -> Unit,
    onAnalyzeNow: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    arBoxes: List<ArVisionTargetBox> = emptyList(),
    selectedArBoxId: String? = null,
    isArScanning: Boolean = false,
    frozenFrame: Bitmap? = null,
    onToggleFreezeFrame: () -> Unit = {},
    onSelectArBox: (ArVisionTargetBox) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalOrbPalette.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastSampleMs = remember { AtomicLong(0L) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, useFrontCamera) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                            try {
                                val now = System.currentTimeMillis()
                                if (now - lastSampleMs.get() >= 1200L) {
                                    lastSampleMs.set(now)
                                    val raw = imageProxy.toBitmap()
                                    val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
                                    val scaled = scaleAndRotate(raw, rot, maxDim = 960)
                                    if (scaled != null) onFrameAvailable(scaled)
                                }
                            } catch (_: Exception) {
                                // Ignore transient camera frame conversion issues.
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }

                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            } catch (_: Exception) {
                // Gracefully handle devices/emulators without camera hardware.
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            try {
                val cameraProvider = providerFuture.get()
                cameraProvider.unbindAll()
            } catch (_: Exception) {
                // Already unbound.
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (arBoxes.isNotEmpty() || frozenFrame != null || isArScanning) 220.dp else 172.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(VoidBlack)
            .border(1.dp, palette.borderMed, RoundedCornerShape(14.dp))
            .testTag("live_camera_preview_card"),
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        if (frozenFrame != null) {
            Image(
                bitmap = frozenFrame.asImageBitmap(),
                contentDescription = "Frozen AR frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (arBoxes.isNotEmpty() || isArScanning || frozenFrame != null) {
            ArCameraHudOverlay(
                boxes = arBoxes,
                selectedBoxId = selectedArBoxId,
                isScanning = isArScanning,
                frozenBitmap = frozenFrame,
                onSelectBox = onSelectArBox,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(VoidBlack.copy(alpha = 0.72f))
                    .border(1.dp, palette.borderSoft, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (frozenFrame != null) {
                        "AR FROZEN"
                    } else if (arBoxes.isNotEmpty()) {
                        "AR HUD · ${arBoxes.size}"
                    } else {
                        stringResource(R.string.live_sharing_camera_badge)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.2.sp),
                    color = palette.accent,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = onToggleFreezeFrame,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (frozenFrame != null) palette.accent.copy(alpha = 0.9f)
                            else VoidBlack.copy(alpha = 0.68f),
                        )
                        .testTag("live_camera_freeze_button"),
                ) {
                    Icon(
                        imageVector = if (frozenFrame != null) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (frozenFrame != null) "Resume camera" else "Freeze AR frame",
                        tint = if (frozenFrame != null) VoidBlack else Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }

                IconButton(
                    onClick = onFlipCamera,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(VoidBlack.copy(alpha = 0.68f))
                        .testTag("live_flip_camera_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = stringResource(R.string.live_flip_camera_cd),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }

                IconButton(
                    onClick = onAnalyzeNow,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.primary.copy(alpha = 0.90f))
                        .testTag("live_camera_analyze_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = stringResource(R.string.live_analyze_now_btn),
                        tint = VoidBlack,
                        modifier = Modifier.size(18.dp),
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(VoidBlack.copy(alpha = 0.68f))
                        .testTag("live_camera_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.live_stop_share_btn),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private fun scaleAndRotate(source: Bitmap, rotationDegrees: Float, maxDim: Int): Bitmap? {
    return try {
        val largest = max(source.width, source.height).coerceAtLeast(1)
        val scale = (maxDim.toFloat() / largest.toFloat()).coerceAtMost(1f)
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotationDegrees != 0f) postRotate(rotationDegrees)
        }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    } catch (_: Exception) {
        null
    }
}
