package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hub.VyomHubUiState
import com.example.hub.VyomSocketState
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

@Composable
fun VyomSettingsTab(
    state: VyomHubUiState,
    onSaveSettings: (secret: String, baseUrl: String) -> Unit,
    onClearSecret: () -> Unit,
    onTestConnection: () -> Unit,
    onSpeakRepliesChanged: (Boolean) -> Unit,
    onVibrateChanged: (Boolean) -> Unit,
    onOpenClassicOrb: () -> Unit,
    onSyncQueueNow: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.vyom_hub_settings_title),
            style = MaterialTheme.typography.headlineSmall,
            color = TextBody,
        )

        VyomHubSettingsCards(
            state = state,
            onSaveSettings = onSaveSettings,
            onClearSecret = onClearSecret,
            onTestConnection = onTestConnection,
            onSpeakRepliesChanged = onSpeakRepliesChanged,
            onVibrateChanged = onVibrateChanged,
            onSyncQueueNow = onSyncQueueNow,
        )

        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HudSectionLabel("Classic Voice Orb HUD")
                Text(
                    text = "Return to the voice-reactive plasma orb, Wake Word, Accessibility, and Local Console Vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedButton(
                    onClick = onOpenClassicOrb,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_classic_orb_btn"),
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.vyom_hub_open_classic_orb), color = palette.accent)
                }
            }
        }
    }
}

@Composable
fun VyomHubSettingsCards(
    state: VyomHubUiState,
    onSaveSettings: (secret: String, baseUrl: String) -> Unit,
    onClearSecret: () -> Unit,
    onTestConnection: () -> Unit,
    onSpeakRepliesChanged: (Boolean) -> Unit,
    onVibrateChanged: (Boolean) -> Unit,
    onSyncQueueNow: () -> Unit = {},
) {
    val palette = LocalOrbPalette.current
    var secretDraft by rememberSaveable { mutableStateOf("") }
    var baseUrlDraft by rememberSaveable(state.baseUrl) { mutableStateOf(state.baseUrl) }
    var showSecret by rememberSaveable { mutableStateOf(false) }

    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.vyom_hub_secret_label),
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.sp),
                    color = TextBody,
                )
            }

            Text(
                text = if (state.hasSecret) {
                    "Stored encrypted on-device (${state.maskedSecretPreview}). Enter a new secret below to update."
                } else {
                    "No VYOM_SECRET saved yet. Enter your worker bearer secret to connect."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.isUnauthorized) DestructiveRed else TextMuted,
            )

            val socketLabel = when (state.socketState) {
                VyomSocketState.CONNECTED -> "WS LIVE (mobileOnline active)"
                VyomSocketState.CONNECTING -> "WS CONNECTING…"
                VyomSocketState.RECONNECTING -> "WS RECONNECTING…"
                VyomSocketState.UNAUTHORIZED -> "WS AUTH ERROR (check VYOM_SECRET)"
                VyomSocketState.DISCONNECTED -> "WS OFFLINE"
            }
            val socketColor = when (state.socketState) {
                VyomSocketState.CONNECTED -> SuccessGreen
                VyomSocketState.UNAUTHORIZED -> DestructiveRed
                VyomSocketState.CONNECTING, VyomSocketState.RECONNECTING -> palette.accent
                VyomSocketState.DISCONNECTED -> TextMuted
            }
            val detailSuffix = state.authErrorMessage.ifBlank { state.socketDetail }
            Text(
                text = if (detailSuffix.isNotBlank() && state.socketState != VyomSocketState.CONNECTED) {
                    "$socketLabel · $detailSuffix"
                } else {
                    socketLabel
                },
                style = MaterialTheme.typography.labelSmall,
                color = socketColor,
            )

            OutlinedTextField(
                value = secretDraft,
                onValueChange = { secretDraft = it },
                label = { Text(stringResource(R.string.vyom_hub_secret_hint)) },
                singleLine = true,
                visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showSecret = !showSecret }) {
                        Icon(
                            imageVector = if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(R.string.vyom_hub_cd_toggle_secret),
                            tint = TextMuted,
                        )
                    }
                },
                colors = hudTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vyom_secret_input"),
            )

            OutlinedTextField(
                value = baseUrlDraft,
                onValueChange = { baseUrlDraft = it },
                label = { Text(stringResource(R.string.vyom_hub_base_url_label)) },
                singleLine = true,
                colors = hudTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vyom_base_url_input"),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onSaveSettings(secretDraft, baseUrlDraft)
                        secretDraft = ""
                    },
                    enabled = secretDraft.isNotBlank() || baseUrlDraft.trim() != state.baseUrl,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("vyom_secret_save_btn"),
                ) {
                    Text(stringResource(R.string.vyom_hub_secret_save), fontWeight = FontWeight.Bold)
                }

                if (state.hasSecret) {
                    OutlinedButton(
                        onClick = {
                            secretDraft = ""
                            onClearSecret()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("vyom_secret_clear_btn"),
                    ) {
                        Text(stringResource(R.string.vyom_hub_secret_clear), color = DestructiveRed)
                    }
                }
            }

            OutlinedButton(
                onClick = onTestConnection,
                enabled = !state.testConnectionInProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("vyom_test_connection_btn"),
            ) {
                if (state.testConnectionInProgress) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.vyom_hub_secret_test), color = palette.accent)
            }

            if (state.testConnectionResult.isNotBlank()) {
                Surface(
                    color = MutedDark,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.testConnectionResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            if (state.pendingSyncCount > 0 || state.lastQueueFlushSummary.isNotBlank()) {
                Surface(
                    color = MutedDark,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (state.pendingSyncCount > 0) {
                                "${stringResource(R.string.vyom_hub_queue_section_title)}: ${state.pendingSyncCount} waiting to sync"
                            } else {
                                state.lastQueueFlushSummary
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                        if (state.pendingSyncCount > 0) {
                            OutlinedButton(
                                onClick = onSyncQueueNow,
                                enabled = state.hasSecret && !state.isFlushingQueue,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("vyom_sync_queue_btn"),
                            ) {
                                if (state.isFlushingQueue) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.vyom_hub_sync_now), color = palette.accent)
                            }
                        }
                    }
                }
            }
        }
    }

    HudGlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HudSectionLabel("Mobile Assistant Preferences")
            HudSettingToggleRow(
                title = "Speak Replies Aloud",
                subtitle = "Use Android TTS for Mobile VYOM replies",
                checked = state.speakRepliesAloud,
                onCheckedChange = onSpeakRepliesChanged,
                tag = "toggle_speak_replies",
            )
            HudSettingToggleRow(
                title = "Vibrate on Incoming PC Alert",
                subtitle = "Haptic pulse when PC triggers notify",
                checked = state.vibrateOnIncomingCommand,
                onCheckedChange = onVibrateChanged,
                tag = "toggle_vibrate_incoming",
            )
        }
    }
}
