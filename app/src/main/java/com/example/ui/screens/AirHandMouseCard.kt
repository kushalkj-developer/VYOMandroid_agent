package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PanToolAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.accessibility.AirHandMode
import com.example.accessibility.AirHandNoHandIdleOption
import com.example.accessibility.HandLandmarkerModelState
import com.example.accessibility.PowerOffSign
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@Composable
fun AirHandMouseCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalOrbPalette.current
    val airState = state.airHandMouseState
    val settings = state.settings

    var cameraGranted by remember { mutableStateOf(viewModel.hasCameraPermission()) }
    var overlayGranted by remember { mutableStateOf(viewModel.hasOverlayPermission()) }
    var a11yGranted by remember { mutableStateOf(viewModel.hasGestureAccessibilityEnabled()) }

    fun refreshPermissions() {
        cameraGranted = viewModel.hasCameraPermission()
        overlayGranted = viewModel.hasOverlayPermission()
        a11yGranted = viewModel.hasGestureAccessibilityEnabled()
        viewModel.refreshAirHandMouseState()
    }

    LaunchedEffect(Unit) {
        refreshPermissions()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openOverlaySettings = {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ),
        )
    }

    val openAccessibilitySettings = {
        context.startActivity(viewModel.buildAccessibilitySettingsIntent())
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted || viewModel.hasCameraPermission()
        if (cameraGranted && overlayGranted && a11yGranted) {
            viewModel.setAirHandMouseEnabled(true)
        }
    }

    val allPermissionsReady = cameraGranted && overlayGranted && a11yGranted

    val onMainToggle: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setAirHandMouseEnabled(false)
        } else {
            refreshPermissions()
            when {
                !cameraGranted -> cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                !overlayGranted -> openOverlaySettings()
                !a11yGranted -> openAccessibilitySettings()
                else -> viewModel.setAirHandMouseEnabled(true)
            }
        }
    }

    HudGlassCard(modifier = modifier.testTag("air_mouse_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PanToolAlt,
                        contentDescription = null,
                        tint = if (airState.running) palette.accent else palette.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.air_mouse_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                        Text(
                            text = stringResource(R.string.air_mouse_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                val isPowerOffHolding = airState.running && airState.mode == AirHandMode.POWER_OFF_HOLDING
                val statusLabel = when {
                    airState.modelState is HandLandmarkerModelState.Downloading ->
                        "${airState.modelState.progressPercent}%"
                    isPowerOffHolding -> "POWER OFF ${(airState.powerOffProgress * 100).toInt()}%"
                    airState.running && airState.mode == AirHandMode.DRAGGING -> "DRAGGING"
                    airState.running && airState.mode == AirHandMode.LONG_PRESSED -> "HOLD"
                    airState.running && airState.mode == AirHandMode.FIST_HOLDING -> "FIST HOLD"
                    airState.running && airState.isPinched -> "PINCH"
                    airState.running && airState.handDetected -> "TRACKING"
                    airState.running -> "ARMED"
                    !allPermissionsReady -> "SETUP"
                    else -> "OFF"
                }
                val badgeAccent = if (isPowerOffHolding) DestructiveRed else palette.accent
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (airState.running) badgeAccent.copy(alpha = 0.18f) else MutedDark,
                    border = BorderStroke(
                        1.dp,
                        if (airState.running) badgeAccent.copy(alpha = 0.6f) else BorderSubtle,
                    ),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        color = if (airState.running) badgeAccent else TextMuted,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("air_mouse_status_badge"),
                    )
                }
            }

            if (airState.lastGestureLabel.isNotBlank()) {
                Text(
                    text = stringResource(R.string.air_mouse_last_gesture_fmt, airState.lastGestureLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent,
                    modifier = Modifier.testTag("air_mouse_last_gesture_badge"),
                )
            }

            HudSettingToggleRow(
                title = stringResource(R.string.air_mouse_toggle_title),
                subtitle = stringResource(R.string.air_mouse_toggle_desc),
                checked = airState.enabled,
                onCheckedChange = onMainToggle,
                tag = "air_mouse_toggle_switch",
            )

            HudSettingToggleRow(
                title = stringResource(R.string.air_mouse_extra_gestures_title),
                subtitle = stringResource(R.string.air_mouse_extra_gestures_desc),
                checked = settings.airHandMouseExtraGesturesEnabled,
                onCheckedChange = viewModel::setAirHandMouseExtraGesturesEnabled,
                tag = "air_mouse_extra_gestures_switch",
            )

            // Power-Off Hand Sign selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.air_mouse_power_off_sign_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextBody,
                )
                Text(
                    text = stringResource(R.string.air_mouse_power_off_sign_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val signChoices = listOf(
                        PowerOffSign.ROCK_ON to Pair(R.string.air_mouse_power_off_rock_on, "air_mouse_power_off_sign_rock_on"),
                        PowerOffSign.PEACE to Pair(R.string.air_mouse_power_off_peace, "air_mouse_power_off_sign_peace"),
                        PowerOffSign.OFF to Pair(R.string.air_mouse_power_off_off, "air_mouse_power_off_sign_off"),
                    )
                    signChoices.forEach { (sign, meta) ->
                        val selected = settings.airHandMousePowerOffSign == sign
                        AirOptionChip(
                            label = stringResource(meta.first),
                            selected = selected,
                            onClick = { viewModel.setAirHandMousePowerOffSign(sign) },
                            tag = meta.second,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // No-Hand Auto-Off battery guard selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.air_mouse_idle_off_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextBody,
                )
                Text(
                    text = stringResource(R.string.air_mouse_idle_off_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val idleChoices = listOf(
                        AirHandNoHandIdleOption.OFF to Pair(R.string.air_mouse_idle_off_0, "air_mouse_idle_off_0"),
                        AirHandNoHandIdleOption.SEC_30 to Pair(R.string.air_mouse_idle_off_30, "air_mouse_idle_off_30"),
                        AirHandNoHandIdleOption.SEC_60 to Pair(R.string.air_mouse_idle_off_60, "air_mouse_idle_off_60"),
                        AirHandNoHandIdleOption.SEC_120 to Pair(R.string.air_mouse_idle_off_120, "air_mouse_idle_off_120"),
                    )
                    idleChoices.forEach { (option, meta) ->
                        val selected = settings.airHandMouseNoHandIdleTimeoutSec == option.seconds
                        AirOptionChip(
                            label = stringResource(meta.first),
                            selected = selected,
                            onClick = { viewModel.setAirHandMouseNoHandIdleTimeout(option.seconds) },
                            tag = meta.second,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Model download & cache indicator
            when (val modelState = airState.modelState) {
                is HandLandmarkerModelState.Downloading -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, palette.borderSoft, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("air_mouse_download_progress_box"),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.air_mouse_model_downloading,
                                modelState.progressPercent,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                        )
                        LinearProgressIndicator(
                            progress = {
                                (modelState.progressPercent.coerceIn(0, 100) / 100f)
                            },
                            color = palette.accent,
                            trackColor = BorderSubtle,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                is HandLandmarkerModelState.Error -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MutedDark)
                            .border(1.dp, DestructiveRed.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = modelState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = DestructiveRed,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is HandLandmarkerModelState.Ready -> {
                    Text(
                        text = stringResource(R.string.air_mouse_model_ready),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent.copy(alpha = 0.85f),
                        modifier = Modifier.testTag("air_mouse_model_status"),
                    )
                }

                HandLandmarkerModelState.NotDownloaded -> {
                    Text(
                        text = stringResource(R.string.air_mouse_model_missing),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.testTag("air_mouse_model_status"),
                    )
                }
            }

            // Guided one-tap permission checklist when any permission is missing
            AnimatedVisibility(visible = !allPermissionsReady) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = BorderSubtle.copy(alpha = 0.55f))
                    Text(
                        text = stringResource(R.string.air_mouse_perms_title).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        color = palette.primary,
                    )
                    AirPermissionActionRow(
                        label = stringResource(R.string.air_mouse_perm_camera),
                        granted = cameraGranted,
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        tag = "air_mouse_perm_camera_btn",
                    )
                    AirPermissionActionRow(
                        label = stringResource(R.string.air_mouse_perm_overlay),
                        granted = overlayGranted,
                        onClick = openOverlaySettings,
                        tag = "air_mouse_perm_overlay_btn",
                    )
                    AirPermissionActionRow(
                        label = stringResource(R.string.air_mouse_perm_a11y),
                        granted = a11yGranted,
                        onClick = openAccessibilitySettings,
                        tag = "air_mouse_perm_a11y_btn",
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.55f))

            // Sensitivity / EMA Smoothing slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.air_mouse_sensitivity_label),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = String.format(Locale.US, "%.2f", settings.airHandMouseSmoothingAlpha),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        modifier = Modifier.testTag("air_mouse_smoothing_value"),
                    )
                }
                Slider(
                    value = settings.airHandMouseSmoothingAlpha,
                    onValueChange = viewModel::setAirHandMouseSmoothing,
                    valueRange = 0.10f..0.45f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.primary,
                        inactiveTrackColor = MutedDark,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("air_mouse_smoothing_slider"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.air_mouse_sensitivity_smooth),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = stringResource(R.string.air_mouse_sensitivity_snappy),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }

            // Pinch Click Threshold slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.air_mouse_pinch_label),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = String.format(Locale.US, "%.3f", settings.airHandMousePinchThreshold),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        modifier = Modifier.testTag("air_mouse_pinch_value"),
                    )
                }
                Slider(
                    value = settings.airHandMousePinchThreshold,
                    onValueChange = viewModel::setAirHandMousePinchThreshold,
                    valueRange = 0.030f..0.095f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.primary,
                        inactiveTrackColor = MutedDark,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("air_mouse_pinch_slider"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.air_mouse_pinch_tight),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = stringResource(R.string.air_mouse_pinch_loose),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun AirPermissionActionRow(
    label: String,
    granted: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MutedDark)
            .border(
                1.dp,
                if (granted) palette.borderSoft else BorderSubtle,
                RoundedCornerShape(10.dp),
            )
            .clickable(enabled = !granted, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (granted) palette.accent else TextMuted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (granted) TextBody else TextMuted,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(
                    if (granted) R.string.air_mouse_perm_ready else R.string.air_mouse_perm_grant,
                ).uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                color = if (granted) palette.accent else palette.primary,
            )
            if (!granted) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun AirOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) palette.accent.copy(alpha = 0.2f) else MutedDark,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) palette.accent.copy(alpha = 0.75f) else BorderSubtle,
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) palette.accent else TextMuted,
                maxLines = 1,
            )
        }
    }
}
