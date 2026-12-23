package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.accessibility.AutoWakeAction
import com.example.accessibility.AutoWakeConfig
import com.example.accessibility.AutoWakeState
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoWakeOnUnlockCard(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalOrbPalette.current
    val cfg = state.settings.autoWakeConfig
    val wakeState = state.autoWakeState

    var a11yGranted by remember { mutableStateOf(viewModel.hasGestureAccessibilityEnabled()) }
    var overlayGranted by remember { mutableStateOf(viewModel.hasOverlayPermission()) }
    var micGranted by remember { mutableStateOf(viewModel.hasRecordAudioPermission()) }
    var cameraGranted by remember { mutableStateOf(viewModel.hasCameraPermission()) }

    fun refreshPermissions() {
        a11yGranted = viewModel.hasGestureAccessibilityEnabled()
        overlayGranted = viewModel.hasOverlayPermission()
        micGranted = viewModel.hasRecordAudioPermission()
        cameraGranted = viewModel.hasCameraPermission()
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

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted || viewModel.hasRecordAudioPermission()
    }

    val camLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted || viewModel.hasCameraPermission()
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

    val openBatterySettings = {
        context.startActivity(viewModel.buildAppBatterySettingsIntent())
    }

    val corePermsReady = a11yGranted && overlayGranted &&
        (!cfg.voiceTriggerEnabled || micGranted) &&
        (!cfg.handTriggerEnabled || cameraGranted)

    HudGlassCard(modifier = modifier.testTag("auto_wake_card")) {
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
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = if (cfg.enabled) palette.accent else palette.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.auto_wake_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                        Text(
                            text = stringResource(R.string.auto_wake_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                val badgeText = when {
                    wakeState.state == AutoWakeState.ACTIVE_LIVE -> "LIVE"
                    wakeState.state == AutoWakeState.ARMED_WAKE_WINDOW -> "${wakeState.remainingSeconds}s"
                    cfg.enabled && !corePermsReady -> "SETUP"
                    cfg.enabled -> "ARMED"
                    else -> "OFF"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (cfg.enabled) palette.accent.copy(alpha = 0.18f) else MutedDark,
                    border = BorderStroke(
                        1.dp,
                        if (cfg.enabled) palette.accent.copy(alpha = 0.6f) else BorderSubtle,
                    ),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        color = if (cfg.enabled) palette.accent else TextMuted,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("auto_wake_status_badge"),
                    )
                }
            }

            if (wakeState.backgroundBlockedNote.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.primary.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, palette.borderSoft),
                    modifier = Modifier.fillMaxWidth().testTag("auto_wake_blocked_note"),
                ) {
                    Text(
                        text = wakeState.backgroundBlockedNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            HudSettingToggleRow(
                title = stringResource(R.string.auto_wake_toggle_title),
                subtitle = stringResource(R.string.auto_wake_toggle_desc),
                checked = cfg.enabled,
                onCheckedChange = viewModel::setAutoWakeEnabled,
                tag = "auto_wake_enable_switch",
            )

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            // Wake Window Duration slider (5s to 30s)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.auto_wake_duration_label),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = TextBody,
                    )
                    Text(
                        text = "${cfg.windowDurationSeconds}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        modifier = Modifier.testTag("auto_wake_duration_value"),
                    )
                }
                Slider(
                    value = cfg.windowDurationSeconds.toFloat(),
                    onValueChange = { raw ->
                        viewModel.setAutoWakeDurationSeconds(raw.roundToInt())
                    },
                    valueRange = AutoWakeConfig.MIN_WINDOW_SECONDS.toFloat()..AutoWakeConfig.MAX_WINDOW_SECONDS.toFloat(),
                    steps = (AutoWakeConfig.MAX_WINDOW_SECONDS - AutoWakeConfig.MIN_WINDOW_SECONDS) - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.primary,
                        inactiveTrackColor = MutedDark,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_wake_duration_slider"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "5s",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = "30s",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }

            // Trigger Sources (both selectable)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.auto_wake_triggers_label),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextBody,
                )
                AutoWakeCheckboxRow(
                    label = stringResource(R.string.auto_wake_trigger_voice),
                    checked = cfg.voiceTriggerEnabled,
                    onCheckedChange = viewModel::setAutoWakeVoiceTrigger,
                    tag = "auto_wake_trigger_voice_cb",
                )
                AutoWakeCheckboxRow(
                    label = stringResource(R.string.auto_wake_trigger_hand),
                    checked = cfg.handTriggerEnabled,
                    onCheckedChange = viewModel::setAutoWakeHandTrigger,
                    tag = "auto_wake_trigger_hand_cb",
                )
            }

            // Action on Wake selector (Voice Live / Air Hand Mouse / Both)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.auto_wake_action_label),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextBody,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AutoWakeAction.entries.forEach { action ->
                        HudSelectChip(
                            label = action.label,
                            selected = cfg.actionOnWake == action,
                            onClick = { viewModel.setAutoWakeAction(action) },
                            tag = "auto_wake_action_${action.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }

            if (cfg.actionOnWake == AutoWakeAction.AIR_HAND_MOUSE || cfg.actionOnWake == AutoWakeAction.BOTH) {
                HudSettingToggleRow(
                    title = "Include Extra Air Gestures",
                    subtitle = "Auto-enable Pinch Drag scroll/swipe, Back, Recents & Fist Home on unlock",
                    checked = cfg.autoWakeExtraAirGestures,
                    onCheckedChange = viewModel::setAutoWakeExtraAirGestures,
                    tag = "auto_wake_extra_air_gestures_switch",
                )
            }

            HudSettingToggleRow(
                title = stringResource(R.string.auto_wake_low_battery_title),
                subtitle = stringResource(R.string.auto_wake_low_battery_desc),
                checked = cfg.skipWhenLowBattery,
                onCheckedChange = viewModel::setAutoWakeSkipLowBattery,
                tag = "auto_wake_low_battery_switch",
            )

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

            // Permissions & App Battery Settings shortcut
            Text(
                text = stringResource(R.string.auto_wake_perms_title).uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                color = palette.primary,
            )

            AutoWakePermissionRow(
                label = stringResource(R.string.auto_wake_perm_a11y),
                granted = a11yGranted,
                onClick = openAccessibilitySettings,
                tag = "auto_wake_perm_a11y_btn",
            )
            AutoWakePermissionRow(
                label = stringResource(R.string.auto_wake_perm_overlay),
                granted = overlayGranted,
                onClick = openOverlaySettings,
                tag = "auto_wake_perm_overlay_btn",
            )
            AutoWakePermissionRow(
                label = stringResource(R.string.auto_wake_perm_mic),
                granted = micGranted,
                onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                tag = "auto_wake_perm_mic_btn",
            )
            AutoWakePermissionRow(
                label = stringResource(R.string.auto_wake_perm_camera),
                granted = cameraGranted,
                onClick = { camLauncher.launch(Manifest.permission.CAMERA) },
                tag = "auto_wake_perm_camera_btn",
            )

            OutlinedButton(
                onClick = openBatterySettings,
                shape = CircleShape,
                border = BorderStroke(1.dp, palette.borderMed),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("auto_wake_battery_settings_btn"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BatteryChargingFull,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.auto_wake_battery_btn).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                )
            }
        }
    }
}

@Composable
private fun AutoWakeCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MutedDark)
            .border(1.dp, if (checked) palette.borderSoft else BorderSubtle, RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = palette.primary,
                uncheckedColor = TextMuted,
            ),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) TextBody else TextMuted,
        )
    }
}

@Composable
private fun AutoWakePermissionRow(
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
