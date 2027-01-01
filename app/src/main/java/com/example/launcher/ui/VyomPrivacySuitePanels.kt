package com.example.launcher.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.launcher.LauncherAppEntry
import com.example.launcher.security.DisguiseIconPreset
import com.example.launcher.security.IntruderAuditEntry
import com.example.launcher.security.IntruderAuditVault
import com.example.launcher.security.PrivacyMode
import com.example.launcher.security.VyomPrivacyEngine
import com.example.ui.components.CockpitSurface
import com.example.ui.screens.HudGlassCard
import com.example.ui.screens.HudSectionLabel
import com.example.ui.screens.HudSelectChip
import com.example.ui.screens.HudSettingToggleRow
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PrivacySuiteTab(val label: String) {
    SHIELDS("Shields"),
    DECOY("Decoy"),
    DISGUISES("Disguises"),
    INTRUDERS("Intruder Log"),
}

/**
 * Full-screen dialog opened from inside the Privacy Vault to configure all 6 on-device
 * privacy features (Decoy Guest Mode, Disguised Apps, Notification Peek Shield,
 * Screen/Recents Shield, Panic Lock Gesture, and encrypted Intruder Audit Log).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VyomPrivacySuiteDialog(
    allApps: List<LauncherAppEntry>,
    initialTab: PrivacySuiteTab = PrivacySuiteTab.SHIELDS,
    onStatusMessage: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val privacyCfg by VyomPrivacyEngine.config.collectAsStateWithLifecycle()
    val privacyMode by VyomPrivacyEngine.activeMode.collectAsStateWithLifecycle()
    val unreadCount by VyomPrivacyEngine.unreadIntruderCount.collectAsStateWithLifecycle()
    val auditEntries by IntruderAuditVault.entries.collectAsStateWithLifecycle()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var showDecoyPinDialog by remember { mutableStateOf(false) }
    var disguiseTarget by remember { mutableStateOf<LauncherAppEntry?>(null) }
    var appFilter by remember { mutableStateOf("") }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            VyomPrivacyEngine.setIntruderSelfieEnabled(context, true)
            onStatusMessage("Intruder Selfie enabled (stored encrypted on-device).")
        } else {
            VyomPrivacyEngine.setIntruderSelfieEnabled(context, false)
            onStatusMessage("Camera permission denied. Failed-unlock text logging stays active.")
        }
    }

    LaunchedEffect(Unit) {
        VyomPrivacyEngine.ensureLoaded(context)
        withContext(Dispatchers.IO) {
            IntruderAuditVault.loadEntries(context)
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == PrivacySuiteTab.INTRUDERS) {
            VyomPrivacyEngine.markIntrudersRead(context)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CockpitSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 22.dp)
                .heightIn(max = 680.dp),
            cornerRadius = 24.dp,
            accentGlow = privacyMode == PrivacyMode.DECOY || unreadCount > 0,
            contentPadding = 16.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Security, null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Privacy Suite",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Text(
                            text = "100% on-device · zero cloud upload",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("privacy_suite_close_btn")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Privacy Suite", tint = TextMuted)
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(PrivacySuiteTab.entries) { tab ->
                        val badge = if (tab == PrivacySuiteTab.INTRUDERS && unreadCount > 0) " ($unreadCount)" else ""
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text("${tab.label}$badge") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.container,
                                selectedLabelColor = palette.accent,
                                labelColor = TextMuted,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("privacy_tab_${tab.name.lowercase(Locale.US)}"),
                        )
                    }
                }

                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (activeTab) {
                        PrivacySuiteTab.SHIELDS -> {
                            item {
                                ShieldToggleRow(
                                    title = "Vault Anti-Screenshot (FLAG_SECURE)",
                                    subtitle = "Block screenshots and recording on App Lock & Vault screens",
                                    checked = privacyCfg.flagSecureVault,
                                    onCheckedChange = { VyomPrivacyEngine.setFlagSecureVault(context, it) },
                                    tag = "privacy_flag_secure_vault",
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Launcher Anti-Screenshot",
                                    subtitle = "Protect the Launcher desktop itself from screen captures",
                                    checked = privacyCfg.flagSecureLauncher,
                                    onCheckedChange = { VyomPrivacyEngine.setFlagSecureLauncher(context, it) },
                                    tag = "privacy_flag_secure_launcher",
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Recents Blur Curtain",
                                    subtitle = "Hide Launcher contents in Android's app switcher",
                                    checked = privacyCfg.recentsBlurCurtain,
                                    onCheckedChange = { VyomPrivacyEngine.setRecentsBlurCurtain(context, it) },
                                    tag = "privacy_recents_curtain",
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Notification Peek Shield",
                                    subtitle = "Redact message previews inside Launcher widgets & comets",
                                    checked = privacyCfg.notifPeekShieldEnabled,
                                    onCheckedChange = { VyomPrivacyEngine.setNotifPeekShieldEnabled(context, it) },
                                    tag = "privacy_notif_peek_shield",
                                )
                            }
                            item {
                                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "PANIC LOCK GESTURE",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                    color = palette.accent,
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Face-Down Flip Lock",
                                    subtitle = "Instantly lock Vault when phone is flipped face-down",
                                    checked = privacyCfg.panicFlipEnabled,
                                    onCheckedChange = { VyomPrivacyEngine.setPanicFlipEnabled(context, it) },
                                    tag = "privacy_panic_flip",
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Firm Shake Lock",
                                    subtitle = "Instantly lock Vault on a sharp double-shake",
                                    checked = privacyCfg.panicShakeEnabled,
                                    onCheckedChange = { VyomPrivacyEngine.setPanicShakeEnabled(context, it) },
                                    tag = "privacy_panic_shake",
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Panic Lock Opens Decoy Mode",
                                    subtitle = "Silently drop into clean Guest desktop on Panic Lock",
                                    checked = privacyCfg.panicOpensDecoy,
                                    onCheckedChange = { VyomPrivacyEngine.setPanicOpensDecoy(context, it) },
                                    tag = "privacy_panic_decoy",
                                )
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Shake Sensitivity: ${(privacyCfg.panicSensitivity * 100).toInt()}%",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextBody,
                                    )
                                    Slider(
                                        value = privacyCfg.panicSensitivity,
                                        onValueChange = { VyomPrivacyEngine.setPanicSensitivity(context, it) },
                                        valueRange = 0.25f..1.0f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.accent,
                                            activeTrackColor = palette.primary,
                                        ),
                                    )
                                }
                            }
                            item {
                                OutlinedButton(
                                    onClick = {
                                        VyomPrivacyEngine.triggerPanicLock(context)
                                        onStatusMessage("Panic Lock triggered.")
                                        onDismiss()
                                    },
                                    border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("privacy_test_panic_btn"),
                                ) {
                                    Icon(Icons.Rounded.Warning, null, tint = DestructiveRed, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Test Panic Lock Now", color = DestructiveRed)
                                }
                            }
                        }

                        PrivacySuiteTab.DECOY -> {
                            item {
                                Text(
                                    text = "Entering your Decoy PIN (or using the Decoy gesture) silently shows only your clean guest apps—hiding Private Vault, hidden apps, and notification previews.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            item {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = { showDecoyPinDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.primary,
                                            contentColor = VoidBlack,
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("privacy_set_decoy_pin_btn"),
                                    ) {
                                        Text(if (privacyCfg.hasDecoyPin) "Change Decoy PIN" else "Set Decoy PIN")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            VyomPrivacyEngine.toggleDecoyMode()
                                            onStatusMessage(
                                                if (VyomPrivacyEngine.activeMode.value == PrivacyMode.DECOY) {
                                                    "Decoy Guest Mode active."
                                                } else {
                                                    "Returned to Normal Mode."
                                                },
                                            )
                                        },
                                        border = BorderStroke(1.dp, palette.accentBorderSoft),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("privacy_toggle_decoy_btn"),
                                    ) {
                                        Text(
                                            if (privacyMode == PrivacyMode.DECOY) "Exit Decoy Mode" else "Preview Decoy Mode",
                                            color = palette.accent,
                                        )
                                    }
                                }
                            }
                            item {
                                Text(
                                    text = "GUEST DESKTOP APPS (${privacyCfg.decoyAllowedPackages.size} selected · empty = first 12 safe apps)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                )
                            }
                            items(allApps.filterNot { it.isHidden }, key = { "decoy_${it.packageName}" }) { app ->
                                val allowed = app.packageName in privacyCfg.decoyAllowedPackages
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (allowed) palette.container.copy(alpha = 0.7f) else MutedDark.copy(alpha = 0.55f))
                                        .clickable { VyomPrivacyEngine.toggleDecoyAllowedPackage(context, app.packageName) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (allowed) palette.accent else TextBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (allowed) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        PrivacySuiteTab.DISGUISES -> {
                            item {
                                Text(
                                    text = "Replace any app's icon and name inside VYOM Launcher with a neutral decoy icon and alias.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            item {
                                OutlinedTextField(
                                    value = appFilter,
                                    onValueChange = { appFilter = it },
                                    singleLine = true,
                                    label = { Text("Search apps to disguise") },
                                    modifier = Modifier.fillMaxWidth().testTag("privacy_disguise_search"),
                                )
                            }
                            val filtered = allApps.filter {
                                appFilter.isBlank() || it.label.contains(appFilter, ignoreCase = true)
                            }
                            items(filtered, key = { "disguise_${it.packageName}" }) { app ->
                                val activeDisguise = privacyCfg.disguises[app.packageName]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (activeDisguise != null) palette.container.copy(alpha = 0.65f) else MutedDark.copy(alpha = 0.55f))
                                        .clickable { disguiseTarget = app }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.primary.copy(alpha = if (activeDisguise != null) 0.2f else 0.08f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = activeDisguise?.preset?.icon ?: Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextBody,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (activeDisguise != null) {
                                                "Shown as \"${activeDisguise.customLabel}\" (${activeDisguise.preset.label})"
                                            } else {
                                                "Tap to disguise icon & name"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (activeDisguise != null) palette.accent else TextMuted,
                                        )
                                    }
                                    if (activeDisguise != null) {
                                        IconButton(
                                            onClick = { VyomPrivacyEngine.removeAppDisguise(context, app.packageName) },
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, "Remove disguise", tint = DestructiveRed)
                                        }
                                    }
                                }
                            }
                        }

                        PrivacySuiteTab.INTRUDERS -> {
                            item {
                                ShieldToggleRow(
                                    title = "Log Failed Unlock Attempts",
                                    subtitle = "Record wrong PIN attempts locally inside this encrypted Vault",
                                    checked = privacyCfg.intruderLogEnabled,
                                    onCheckedChange = { VyomPrivacyEngine.setIntruderLogEnabled(context, it) },
                                    tag = "privacy_intruder_log_toggle",
                                )
                            }
                            item {
                                ShieldToggleRow(
                                    title = "Intruder Selfie (Foreground Only)",
                                    subtitle = "Captures an encrypted front-camera frame after repeated wrong PINs",
                                    checked = privacyCfg.intruderSelfieEnabled,
                                    onCheckedChange = { enable ->
                                        if (enable) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.CAMERA,
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                VyomPrivacyEngine.setIntruderSelfieEnabled(context, true)
                                            } else {
                                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                            }
                                        } else {
                                            VyomPrivacyEngine.setIntruderSelfieEnabled(context, false)
                                        }
                                    },
                                    tag = "privacy_intruder_selfie_toggle",
                                )
                            }
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("Capture after:", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                    listOf(1, 2, 3).forEach { count ->
                                        HudSelectChip(
                                            label = "$count fail${if (count > 1) "s" else ""}",
                                            selected = privacyCfg.intruderAttemptThreshold == count,
                                            onClick = { VyomPrivacyEngine.setIntruderAttemptThreshold(context, count) },
                                            tag = "privacy_intruder_thresh_$count",
                                        )
                                    }
                                }
                            }
                            if (auditEntries.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "No failed unlock attempts recorded.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted,
                                        )
                                    }
                                }
                            } else {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        TextButton(
                                            onClick = { IntruderAuditVault.clearAll(context) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text("Clear All Logs", color = DestructiveRed)
                                        }
                                    }
                                }
                                items(auditEntries, key = { it.id }) { entry ->
                                    IntruderLogRow(
                                        entry = entry,
                                        onDelete = { IntruderAuditVault.deleteEntry(context, entry.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDecoyPinDialog) {
        DecoyPinSetupDialog(
            hasExistingPin = privacyCfg.hasDecoyPin,
            onSave = { pin ->
                val ok = VyomPrivacyEngine.setDecoyPin(context, pin)
                if (ok) {
                    onStatusMessage("Decoy Guest PIN saved on-device.")
                }
                showDecoyPinDialog = false
            },
            onClear = {
                VyomPrivacyEngine.clearDecoyPin(context)
                onStatusMessage("Decoy Guest PIN removed.")
                showDecoyPinDialog = false
            },
            onDismiss = { showDecoyPinDialog = false },
        )
    }

    disguiseTarget?.let { app ->
        DisguiseAppDialog(
            app = app,
            existingPreset = privacyCfg.disguises[app.packageName]?.preset,
            existingLabel = privacyCfg.disguises[app.packageName]?.customLabel,
            onSave = { label, preset ->
                VyomPrivacyEngine.setAppDisguise(context, app.packageName, label, preset)
                onStatusMessage("${app.label} disguised as $label.")
                disguiseTarget = null
            },
            onReset = {
                VyomPrivacyEngine.removeAppDisguise(context, app.packageName)
                disguiseTarget = null
            },
            onDismiss = { disguiseTarget = null },
        )
    }
}

/**
 * Compact Privacy Suite card embedded directly inside Launcher Settings Sub-Branch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VyomPrivacySuiteSettingsSection(
    allApps: List<LauncherAppEntry>,
    onStatusMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val privacyCfg by VyomPrivacyEngine.config.collectAsStateWithLifecycle()
    val privacyMode by VyomPrivacyEngine.activeMode.collectAsStateWithLifecycle()
    val unreadCount by VyomPrivacyEngine.unreadIntruderCount.collectAsStateWithLifecycle()
    var openSuiteTab by remember { mutableStateOf<PrivacySuiteTab?>(null) }

    LaunchedEffect(Unit) {
        VyomPrivacyEngine.ensureLoaded(context)
    }

    HudSectionLabel("Privacy Suite (On-Device Only)")
    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Security, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(
                    text = if (privacyMode == PrivacyMode.DECOY) {
                        "Decoy Guest Mode ACTIVE"
                    } else {
                        "Decoy · Disguises · Shields · Intruder Log"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (privacyMode == PrivacyMode.DECOY) DestructiveRed else Color.White,
                    modifier = Modifier.weight(1f),
                )
                if (unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(DestructiveRed.copy(alpha = 0.22f))
                            .border(1.dp, DestructiveRed.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "$unreadCount ALERT${if (unreadCount > 1) "S" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = DestructiveRed,
                        )
                    }
                }
            }

            HudSettingToggleRow(
                title = "Anti-Screenshot & Recents Blur",
                subtitle = "Blocks captures on Vault/App Lock and hides Launcher in Recents",
                checked = privacyCfg.flagSecureVault && privacyCfg.recentsBlurCurtain,
                onCheckedChange = { enabled ->
                    VyomPrivacyEngine.setFlagSecureVault(context, enabled)
                    VyomPrivacyEngine.setRecentsBlurCurtain(context, enabled)
                },
                tag = "settings_privacy_screen_shield",
            )
            HudSettingToggleRow(
                title = "Notification Peek Shield",
                subtitle = "Blurs private notification previews inside Launcher",
                checked = privacyCfg.notifPeekShieldEnabled,
                onCheckedChange = { VyomPrivacyEngine.setNotifPeekShieldEnabled(context, it) },
                tag = "settings_privacy_peek_shield",
            )
            HudSettingToggleRow(
                title = "Panic Lock (Flip / Shake)",
                subtitle = "Instantly locks Vault & clears sessions on flip or shake",
                checked = privacyCfg.panicFlipEnabled || privacyCfg.panicShakeEnabled,
                onCheckedChange = { enabled ->
                    VyomPrivacyEngine.setPanicFlipEnabled(context, enabled)
                    VyomPrivacyEngine.setPanicShakeEnabled(context, enabled)
                },
                tag = "settings_privacy_panic_lock",
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { openSuiteTab = PrivacySuiteTab.DECOY },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_open_decoy_btn"),
                ) {
                    Icon(Icons.Rounded.PersonOff, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (privacyCfg.hasDecoyPin) "Decoy PIN Set" else "Setup Decoy", color = palette.accent)
                }
                OutlinedButton(
                    onClick = { openSuiteTab = PrivacySuiteTab.DISGUISES },
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_open_disguises_btn"),
                ) {
                    Icon(Icons.Rounded.VisibilityOff, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Disguises (${privacyCfg.disguises.size})", color = palette.accent)
                }
                OutlinedButton(
                    onClick = { openSuiteTab = PrivacySuiteTab.INTRUDERS },
                    border = BorderStroke(1.dp, if (unreadCount > 0) DestructiveRed else palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_open_intruders_btn"),
                ) {
                    Icon(Icons.Rounded.CameraAlt, null, tint = if (unreadCount > 0) DestructiveRed else palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Intruder Log", color = if (unreadCount > 0) DestructiveRed else palette.accent)
                }
            }
        }
    }

    openSuiteTab?.let { tab ->
        VyomPrivacySuiteDialog(
            allApps = allApps,
            initialTab = tab,
            onStatusMessage = onStatusMessage,
            onDismiss = { openSuiteTab = null },
        )
    }
}

@Composable
private fun ShieldToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    val palette = LocalOrbPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MutedDark.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = VoidBlack,
                checkedTrackColor = palette.primary,
            ),
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun IntruderLogRow(
    entry: IntruderAuditEntry,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    var photo by remember(entry.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.id, entry.hasEncryptedPhoto) {
        if (entry.hasEncryptedPhoto) {
            photo = withContext(Dispatchers.IO) {
                IntruderAuditVault.loadDecryptedPhoto(context, entry)
            }
        }
    }

    val formattedTime = remember(entry.timestampMs) {
        SimpleDateFormat("MMM d · HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DestructiveRed.copy(alpha = 0.08f))
            .border(1.dp, DestructiveRed.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val currentPhoto = photo
        if (currentPhoto != null) {
            Image(
                bitmap = currentPhoto.asImageBitmap(),
                contentDescription = "Encrypted intruder snapshot",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, DestructiveRed.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MutedDark),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Warning, null, tint = DestructiveRed, modifier = Modifier.size(22.dp))
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.surfaceLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$formattedTime · Attempt #${entry.failedAttempts}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, "Delete log entry", tint = TextMuted)
        }
    }
}

@Composable
private fun DecoyPinSetupDialog(
    hasExistingPin: Boolean,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text(if (hasExistingPin) "Change Decoy PIN" else "Set Decoy Guest PIN", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Use a different 4–6 digit PIN from your real Vault PIN. Entering it silently opens your clean Guest desktop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedTextField(
                    value = pin1,
                    onValueChange = { pin1 = it.filter(Char::isDigit).take(6); error = null },
                    singleLine = true,
                    label = { Text("Decoy PIN (4–6 digits)") },
                    modifier = Modifier.fillMaxWidth().testTag("decoy_pin_first"),
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = { pin2 = it.filter(Char::isDigit).take(6); error = null },
                    singleLine = true,
                    label = { Text("Confirm Decoy PIN") },
                    modifier = Modifier.fillMaxWidth().testTag("decoy_pin_confirm"),
                )
                if (!error.isNullOrBlank()) {
                    Text(error.orEmpty(), color = DestructiveRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = {
            Row {
                if (hasExistingPin) {
                    TextButton(onClick = onClear) {
                        Text("Remove", color = DestructiveRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin1.length < 4 -> error = "PIN must be at least 4 digits."
                        pin1 != pin2 -> error = "PINs do not match."
                        else -> onSave(pin1)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
            ) {
                Text("Save Decoy PIN")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisguiseAppDialog(
    app: LauncherAppEntry,
    existingPreset: DisguiseIconPreset?,
    existingLabel: String?,
    onSave: (String, DisguiseIconPreset) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var selectedPreset by remember { mutableStateOf(existingPreset ?: DisguiseIconPreset.CALCULATOR) }
    var aliasDraft by remember { mutableStateOf(existingLabel ?: selectedPreset.defaultName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text("Disguise ${app.label}", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Choose a neutral icon and label shown inside VYOM Launcher.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DisguiseIconPreset.entries.forEach { preset ->
                        val selected = selectedPreset == preset
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.container else MutedDark,
                            border = BorderStroke(1.dp, if (selected) palette.accent else BorderSubtle),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    selectedPreset = preset
                                    if (aliasDraft.isBlank() || DisguiseIconPreset.entries.any { it.defaultName == aliasDraft }) {
                                        aliasDraft = preset.defaultName
                                    }
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Icon(preset.icon, null, tint = if (selected) palette.accent else TextMuted, modifier = Modifier.size(18.dp))
                                Text(preset.label, style = MaterialTheme.typography.labelSmall, color = if (selected) palette.accent else TextBody)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = aliasDraft,
                    onValueChange = { aliasDraft = it.take(28) },
                    singleLine = true,
                    label = { Text("Neutral Display Name") },
                    modifier = Modifier.fillMaxWidth().testTag("disguise_label_input"),
                )
            }
        },
        dismissButton = {
            Row {
                if (existingPreset != null) {
                    TextButton(onClick = onReset) {
                        Text("Reset", color = DestructiveRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(aliasDraft.ifBlank { selectedPreset.defaultName }, selectedPreset) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
            ) {
                Text("Apply Disguise")
            }
        },
    )
}
