package com.example.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.system.BriefingWindowConfig
import com.example.system.BriefingWindowSlot
import com.example.system.UnlockBriefingEngine
import com.example.system.UnlockTriggerMode
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnlockBriefingSettingsCard(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val briefingState by UnlockBriefingEngine.state.collectAsStateWithLifecycle()
    val cfg = briefingState.config

    var cityDraft by remember(briefingState.userCity) { mutableStateOf(briefingState.userCity) }
    var testingSlot by remember { mutableStateOf<BriefingWindowSlot?>(null) }

    LaunchedEffect(Unit) {
        UnlockBriefingEngine.refreshStatus(context)
    }

    val enabledCount = BriefingWindowSlot.entries.count { cfg.windows[it]?.enabled == true }
    val badgeText = when {
        briefingState.isSpeaking -> "SPEAKING"
        !cfg.masterEnabled -> "OFF"
        briefingState.activeSlotNow != null -> "IN ${briefingState.activeSlotNow!!.label.uppercase(Locale.US)}"
        else -> "$enabledCount WINDOWS"
    }

    HudGlassCard(modifier = modifier.testTag("unlock_briefing_card")) {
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
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = if (cfg.masterEnabled) palette.accent else palette.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Scheduled Unlock Briefing",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                        )
                        Text(
                            text = "Speaks once per window on your first screen-on or unlock",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (cfg.masterEnabled) palette.accent.copy(alpha = 0.18f) else MutedDark,
                    border = BorderStroke(
                        1.dp,
                        if (cfg.masterEnabled) palette.accent.copy(alpha = 0.6f) else BorderSubtle,
                    ),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                        color = if (cfg.masterEnabled) palette.accent else TextMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            HudSettingToggleRow(
                title = "Enable First-Unlock Auto Briefing",
                subtitle = "Runs strictly once per time window each day (never repeats on later unlocks)",
                checked = cfg.masterEnabled,
                onCheckedChange = { enabled ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(masterEnabled = enabled) }
                },
                tag = "unlock_briefing_master_toggle",
            )

            Text(
                text = "TRIGGER ON",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = TextMuted,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UnlockTriggerMode.entries.forEach { mode ->
                    HudSelectChip(
                        label = mode.label,
                        selected = cfg.triggerMode == mode,
                        onClick = {
                            UnlockBriefingEngine.updateConfig(context) { it.copy(triggerMode = mode) }
                        },
                        tag = "unlock_briefing_trigger_${mode.name.lowercase(Locale.US)}",
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))

            Text(
                text = "TIME WINDOWS (TAP TIMES TO CUSTOMIZE)",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                color = TextMuted,
            )

            BriefingWindowSlot.entries.forEach { slot ->
                val win = cfg.windows[slot] ?: BriefingWindowConfig(
                    enabled = true,
                    startHour = slot.defaultStartHour,
                    startMinute = 0,
                    endHour = slot.defaultEndHour,
                    endMinute = 0,
                )
                val firedToday = slot in briefingState.firedTodaySlots
                val activeNow = briefingState.activeSlotNow == slot

                BriefingWindowRow(
                    slot = slot,
                    window = win,
                    firedToday = firedToday,
                    activeNow = activeNow,
                    isTesting = testingSlot == slot && briefingState.isSpeaking,
                    onToggle = { enabled ->
                        UnlockBriefingEngine.updateConfig(context) { cur ->
                            cur.copy(windows = cur.windows + (slot to win.copy(enabled = enabled)))
                        }
                    },
                    onPickStart = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute ->
                                UnlockBriefingEngine.updateConfig(context) { cur ->
                                    cur.copy(
                                        windows = cur.windows + (
                                            slot to win.copy(startHour = hour, startMinute = minute)
                                            ),
                                    )
                                }
                            },
                            win.startHour,
                            win.startMinute,
                            false,
                        ).show()
                    },
                    onPickEnd = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute ->
                                UnlockBriefingEngine.updateConfig(context) { cur ->
                                    cur.copy(
                                        windows = cur.windows + (
                                            slot to win.copy(endHour = hour, endMinute = minute)
                                            ),
                                    )
                                }
                            },
                            win.endHour,
                            win.endMinute,
                            false,
                        ).show()
                    },
                    onTest = {
                        if (briefingState.isSpeaking && testingSlot == slot) {
                            UnlockBriefingEngine.stopSpeaking()
                            testingSlot = null
                        } else {
                            testingSlot = slot
                            UnlockBriefingEngine.testSpeakBriefing(context, slot) {
                                if (testingSlot == slot) testingSlot = null
                            }
                        }
                    },
                )
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))

            Text(
                text = "WHAT VYOM INCLUDES",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = TextMuted,
            )

            HudSettingToggleRow(
                title = "Security & Wrong Password Alerts",
                subtitle = "Reports device-lock wrong passwords and Vault/App Lock intruder attempts",
                checked = cfg.includeSecurityAlerts,
                onCheckedChange = { v ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(includeSecurityAlerts = v) }
                },
                tag = "unlock_briefing_inc_security",
            )
            HudSettingToggleRow(
                title = "Notifications Summary",
                subtitle = "Reads unread count, urgent items, and top apps (hidden under Peek Shield)",
                checked = cfg.includeNotifications,
                onCheckedChange = { v ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(includeNotifications = v) }
                },
                tag = "unlock_briefing_inc_notifs",
            )
            HudSettingToggleRow(
                title = "Live Weather",
                subtitle = if (briefingState.userCity.isNotBlank()) {
                    "City: ${briefingState.userCity} (Open-Meteo live + cached offline fallback)"
                } else {
                    "Set your city below to include live weather"
                },
                checked = cfg.includeWeather,
                onCheckedChange = { v ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(includeWeather = v) }
                },
                tag = "unlock_briefing_inc_weather",
            )

            if (cfg.includeWeather) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = cityDraft,
                        onValueChange = { cityDraft = it },
                        singleLine = true,
                        label = { Text("Weather city") },
                        placeholder = { Text("e.g., Mumbai, Delhi, London") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("unlock_briefing_city_input"),
                    )
                    OutlinedButton(
                        onClick = { UnlockBriefingEngine.updateUserCity(context, cityDraft) },
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("unlock_briefing_city_save"),
                    ) {
                        Text("Save", color = palette.accent)
                    }
                }
            }

            HudSettingToggleRow(
                title = "Phone Status",
                subtitle = "Battery %, charging, Wi-Fi/mobile data, ringer/DND, and free storage",
                checked = cfg.includePhoneStatus,
                onCheckedChange = { v ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(includePhoneStatus = v) }
                },
                tag = "unlock_briefing_inc_status",
            )
            HudSettingToggleRow(
                title = "Mute Speech in Silent / DND",
                subtitle = "Still posts a silent readable briefing notification instead of speaking",
                checked = cfg.skipSpeechInSilentMode,
                onCheckedChange = { v ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(skipSpeechInSilentMode = v) }
                },
                tag = "unlock_briefing_skip_silent",
            )
            HudSettingToggleRow(
                title = "Respect Privacy & Peek Shield",
                subtitle = "Hides notification previews and Vault secrets during Decoy or Peek Shield mode",
                checked = cfg.respectPrivacyShield,
                onCheckedChange = { v ->
                    UnlockBriefingEngine.updateConfig(context) { it.copy(respectPrivacyShield = v) }
                },
                tag = "unlock_briefing_respect_privacy",
            )

            if (briefingState.lastBriefingText.isNotBlank()) {
                val tsLabel = if (briefingState.lastBriefingTimestampMs > 0L) {
                    SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(briefingState.lastBriefingTimestampMs))
                } else ""
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MutedDark.copy(alpha = 0.72f))
                        .border(1.dp, palette.borderSoft, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "LAST BRIEFING (${briefingState.lastBriefingSlot?.label?.uppercase(Locale.US) ?: "PREVIEW"})",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                                color = palette.accent,
                            )
                        }
                        if (tsLabel.isNotEmpty()) {
                            Text(tsLabel, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                    }
                    Text(
                        text = briefingState.lastBriefingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { UnlockBriefingEngine.resetTodayLocks(context) },
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("unlock_briefing_reset_today_btn"),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Today's Trigger")
                }
                if (briefingState.isSpeaking) {
                    OutlinedButton(
                        onClick = {
                            UnlockBriefingEngine.stopSpeaking()
                            testingSlot = null
                        },
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("unlock_briefing_stop_btn"),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop Voice")
                    }
                }
            }

            Text(
                text = "Note: For automatic screen-on/unlock briefings while VYOM is closed, keep VYOM Accessibility Service or Live Voice active.",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun BriefingWindowRow(
    slot: BriefingWindowSlot,
    window: BriefingWindowConfig,
    firedToday: Boolean,
    activeNow: Boolean,
    isTesting: Boolean,
    onToggle: (Boolean) -> Unit,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    onTest: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val icon: ImageVector = when (slot) {
        BriefingWindowSlot.MORNING -> Icons.Rounded.WbTwilight
        BriefingWindowSlot.AFTERNOON -> Icons.Rounded.WbSunny
        BriefingWindowSlot.EVENING -> Icons.Rounded.WbCloudy
        BriefingWindowSlot.NIGHT -> Icons.Rounded.Bedtime
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (activeNow) palette.container.copy(alpha = 0.5f) else MutedDark.copy(alpha = 0.55f))
            .border(
                1.dp,
                if (activeNow) palette.accent.copy(alpha = 0.65f) else BorderSubtle.copy(alpha = 0.55f),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (window.enabled) palette.accent else TextMuted,
                    modifier = Modifier.size(18.dp),
                )
                Column {
                    Text(
                        text = slot.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (window.enabled) Color.White else TextMuted,
                    )
                    Text(
                        text = when {
                            !window.enabled -> "Paused"
                            firedToday -> "Spoken today · waits for tomorrow"
                            activeNow -> "Active window · armed for first unlock"
                            else -> "Armed · ${window.formattedRange()}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (firedToday && window.enabled) palette.accent else TextMuted,
                    )
                }
            }
            IconButton(
                onClick = onTest,
                modifier = Modifier.testTag("unlock_briefing_test_${slot.id}"),
            ) {
                Icon(
                    imageVector = if (isTesting) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                    contentDescription = "Preview ${slot.label} briefing",
                    tint = palette.accent,
                )
            }
            Switch(
                checked = window.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = VoidBlack,
                    checkedTrackColor = palette.accent,
                ),
                modifier = Modifier.testTag("unlock_briefing_toggle_${slot.id}"),
            )
        }

        if (window.enabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onPickStart,
                    border = BorderStroke(1.dp, palette.borderSoft),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("unlock_briefing_start_${slot.id}"),
                ) {
                    Text(
                        text = "From ${BriefingWindowConfig.formatClock(window.startHour, window.startMinute)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextBody,
                    )
                }
                OutlinedButton(
                    onClick = onPickEnd,
                    border = BorderStroke(1.dp, palette.borderSoft),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("unlock_briefing_end_${slot.id}"),
                ) {
                    Text(
                        text = "To ${BriefingWindowConfig.formatClock(window.endHour, window.endMinute)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextBody,
                    )
                }
            }
        }
    }
}
