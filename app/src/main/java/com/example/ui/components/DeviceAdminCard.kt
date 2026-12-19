package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.admin.DeviceSecuritySnapshot
import com.example.admin.EncryptionState
import com.example.admin.LockComplexityLevel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceAdminCard(
    snapshot: DeviceSecuritySnapshot,
    voiceLockEnabled: Boolean,
    intrusionBriefingEnabled: Boolean,
    onActivateAdmin: () -> Unit,
    onDeactivateAdmin: () -> Unit,
    onOpenSystemSecurity: () -> Unit,
    onUpgradeLock: () -> Unit,
    onLockNow: () -> Unit,
    onClearIntrusionLog: () -> Unit,
    onToggleTorch: () -> Unit,
    onVoiceLockChanged: (Boolean) -> Unit,
    onIntrusionBriefingChanged: (Boolean) -> Unit,
    allowOnLockScreen: Boolean = false,
    allowCallsMessagesOnLockScreen: Boolean = false,
    onAllowOnLockScreenChanged: (Boolean) -> Unit = {},
    onAllowCallsMessagesOnLockScreenChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardDark.copy(alpha = 0.88f))
            .border(1.dp, palette.borderSoft, shape)
            .testTag("device_admin_card"),
    ) {
        HudBrackets()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Status Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (snapshot.isAdminActive) palette.container else MutedDark)
                            .border(
                                width = 1.dp,
                                color = if (snapshot.isAdminActive) palette.borderMed else BorderSubtle,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (snapshot.isAdminActive) Icons.Rounded.AdminPanelSettings else Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (snapshot.isAdminActive) palette.accent else TextMuted,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Text(
                        text = stringResource(R.string.settings_section_device_admin),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextBody,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (snapshot.isAdminActive) palette.container else MutedDark)
                        .border(
                            width = 1.dp,
                            color = if (snapshot.isAdminActive) palette.accent else BorderSubtle,
                            shape = RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("device_admin_status_pill"),
                ) {
                    Text(
                        text = stringResource(
                            if (snapshot.isAdminActive) R.string.admin_status_active else R.string.admin_status_inactive,
                        ),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (snapshot.isAdminActive) palette.accent else TextMuted,
                    )
                }
            }

            Text(
                text = stringResource(R.string.admin_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )

            // Manual Activation / Deactivation Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!snapshot.isAdminActive) {
                    Button(
                        onClick = onActivateAdmin,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("activate_device_admin_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.admin_activate_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.4.sp,
                            ),
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDeactivateAdmin,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DestructiveRed),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("deactivate_device_admin_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.admin_deactivate_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                letterSpacing = 1.4.sp,
                            ),
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenSystemSecurity,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("open_system_security_button"),
                ) {
                    Text(
                        text = stringResource(R.string.admin_system_settings_btn).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            letterSpacing = 1.2.sp,
                        ),
                    )
                }
            }

            // Live Security Diagnostics Readout
            val lockLabel = when (snapshot.lockComplexity) {
                LockComplexityLevel.HIGH -> stringResource(R.string.admin_lock_high)
                LockComplexityLevel.MEDIUM -> stringResource(R.string.admin_lock_medium)
                LockComplexityLevel.LOW -> stringResource(R.string.admin_lock_low)
                LockComplexityLevel.SECURED_LEGACY -> stringResource(R.string.admin_lock_secured)
                LockComplexityLevel.NONE -> stringResource(R.string.admin_lock_none)
            }
            val encLabel = when (snapshot.encryptionState) {
                EncryptionState.ACTIVE -> stringResource(R.string.admin_enc_active)
                EncryptionState.PER_USER -> stringResource(R.string.admin_enc_per_user)
                EncryptionState.INACTIVE -> stringResource(R.string.admin_enc_inactive)
                EncryptionState.UNSUPPORTED -> stringResource(R.string.admin_enc_unsupported)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MutedDark)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AuditMetric(
                    label = stringResource(R.string.admin_metric_lock),
                    value = lockLabel,
                    highlight = snapshot.lockComplexity != LockComplexityLevel.NONE,
                )
                AuditMetric(
                    label = stringResource(R.string.admin_metric_encryption),
                    value = encLabel,
                    highlight = snapshot.encryptionState != EncryptionState.INACTIVE,
                )
                AuditMetric(
                    label = stringResource(R.string.admin_metric_failed_unlocks),
                    value = snapshot.failedUnlockCount.toString(),
                    highlight = snapshot.failedUnlockCount == 0,
                )
            }

            // Quick utility actions: Lock Now, Strengthen Lock, Clear Failed Log, Flashlight
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (snapshot.isAdminActive) {
                    OutlinedButton(
                        onClick = onLockNow,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, palette.accentBorderSoft),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_lock_now_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.admin_lock_now_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }

                if (snapshot.lockComplexity == LockComplexityLevel.NONE ||
                    snapshot.lockComplexity == LockComplexityLevel.LOW
                ) {
                    TextButton(
                        onClick = onUpgradeLock,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_upgrade_lock_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.admin_upgrade_lock_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                            color = palette.primary,
                        )
                    }
                }

                if (snapshot.failedUnlockCount > 0) {
                    TextButton(
                        onClick = onClearIntrusionLog,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_clear_log_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.admin_clear_log_btn).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                            color = palette.accent,
                        )
                    }
                }

                if (snapshot.torchAvailable) {
                    OutlinedButton(
                        onClick = onToggleTorch,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, if (snapshot.torchOn) palette.accent else BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (snapshot.torchOn) palette.container else MutedDark,
                            contentColor = if (snapshot.torchOn) palette.accent else TextBody,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_torch_toggle_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FlashlightOn,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (snapshot.torchOn) R.string.admin_torch_off_btn else R.string.admin_torch_on_btn,
                            ).uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }
                }
            }

            // Extra Security & Voice Lock Toggles
            AdminToggleRow(
                title = stringResource(R.string.admin_voice_lock_toggle),
                subtitle = stringResource(R.string.admin_voice_lock_desc),
                checked = voiceLockEnabled,
                onCheckedChange = onVoiceLockChanged,
                tag = "voice_lock_switch",
            )
            AdminToggleRow(
                title = stringResource(R.string.admin_intrusion_brief_toggle),
                subtitle = stringResource(R.string.admin_intrusion_brief_desc),
                checked = intrusionBriefingEnabled,
                onCheckedChange = onIntrusionBriefingChanged,
                tag = "intrusion_brief_switch",
            )
            AdminToggleRow(
                title = stringResource(R.string.lock_screen_access_title),
                subtitle = stringResource(R.string.lock_screen_access_desc),
                checked = allowOnLockScreen,
                onCheckedChange = onAllowOnLockScreenChanged,
                tag = "lock_screen_access_switch",
            )
            AdminToggleRow(
                title = stringResource(R.string.lock_screen_comms_title),
                subtitle = stringResource(R.string.lock_screen_comms_desc),
                checked = allowCallsMessagesOnLockScreen,
                onCheckedChange = onAllowCallsMessagesOnLockScreenChanged,
                tag = "lock_screen_comms_switch",
            )

            // Supported Voice Admin Commands Quick Guide
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(VoidBlack.copy(alpha = 0.55f))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.admin_voice_commands_title).uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primary.copy(alpha = 0.85f),
                )
                Text(
                    text = stringResource(R.string.admin_voice_commands_list),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = TextMuted,
                )
            }
        }
    }
}

@Composable
private fun AuditMetric(
    label: String,
    value: String,
    highlight: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = TextDim,
        )
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (highlight) LocalOrbPalette.current.accent else DestructiveRed,
        )
    }
}

@Composable
private fun AdminToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = TextBody,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = VoidBlack,
                checkedTrackColor = LocalOrbPalette.current.primary,
                uncheckedThumbColor = TextMuted,
                uncheckedTrackColor = MutedDark,
                uncheckedBorderColor = BorderSubtle,
            ),
            modifier = Modifier.testTag(tag),
        )
    }
}
