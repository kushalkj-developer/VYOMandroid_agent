package com.example.live

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.MainActivity
import com.example.ui.components.FormattedReplyContent
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.VoiceOrbTheme
import com.example.voice.VoiceEngineViewModel

/**
 * Embedded Activity displayed inside Android's Floating App Bubble window.
 * Provides quick voice tap, text query submission, live reply stream, and one-tap
 * expansion into the full VYOM HUD.
 */
class ZioBubbleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: VoiceEngineViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            VoiceOrbTheme(
                orbThemeMode = state.settings.orbTheme,
                alertOverride = state.isLockdownAlertActive,
            ) {
                DisposableEffect(vm) {
                    onDispose {
                        val snap = LiveSessionController.snapshot.value
                        val keepPersistentBackground = vm.uiState.value.liveState.active &&
                            snap.isServiceRunning &&
                            snap.overlaySettings.showLowerScreenOrbInBackground &&
                            !vm.uiState.value.liveState.micMuted &&
                            !vm.uiState.value.liveState.paused
                        if (!keepPersistentBackground) {
                            vm.forceStopAllMicCapture(
                                reason = "Bubble closed",
                                stopLiveService = true,
                            )
                        }
                    }
                }
                BubbleCompactHud(
                    viewModel = vm,
                    onOpenFullHud = {
                        val intent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(ZioBubbleHelper.EXTRA_FROM_BUBBLE, true)
                        }
                        startActivity(intent)
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        val snap = LiveSessionController.snapshot.value
        val keepPersistentBackground = snap.isServiceRunning &&
            snap.overlaySettings.showLowerScreenOrbInBackground &&
            snap.phase != LiveSessionPhase.MUTED &&
            snap.phase != LiveSessionPhase.IDLE &&
            snap.phase != LiveSessionPhase.STOPPED
        if (!keepPersistentBackground) {
            LiveSessionController.forceStopAllMicCapture(this, reason = "Bubble closed")
        }
        super.onDestroy()
    }
}

@Composable
private fun BubbleCompactHud(
    viewModel: VoiceEngineViewModel,
    onOpenFullHud: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalOrbPalette.current
    var draft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "VYOM BUBBLE · ${state.status.name}",
                    style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp),
                    color = palette.accent,
                )
            }

            OutlinedButton(
                onClick = onOpenFullHud,
                shape = CircleShape,
                border = BorderStroke(1.dp, palette.borderSoft),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("bubble_expand_full_btn"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "Open full HUD",
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("FULL HUD", style = MaterialTheme.typography.labelSmall)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(CardDark.copy(alpha = 0.85f))
                .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.liveMessages.takeLast(12), key = { it.id }) { msg ->
                val isUser = msg.sender == LiveMessageSender.USER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isUser) palette.container else MutedDark)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = if (isUser) "YOU" else "VYOM",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent,
                    )
                    FormattedReplyContent(
                        text = msg.text.ifBlank { "..." },
                        textColor = Color.White,
                        textStyle = MaterialTheme.typography.bodySmall,
                        testTagPrefix = "bubble_msg_${msg.id}",
                    )
                }
            }
        }

        val send = {
            val clean = draft.trim()
            if (clean.isNotEmpty()) {
                draft = ""
                viewModel.submitTextQuery(clean)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = {
                    if (state.isListening) {
                        viewModel.forceStopAllMicCapture(reason = "Mic stopped", stopLiveService = true)
                    } else {
                        viewModel.startListeningWithPermissionGranted()
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isListening) palette.primary else MutedDark,
                    contentColor = if (state.isListening) VoidBlack else palette.accent,
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("bubble_mic_toggle_btn"),
            ) {
                Icon(
                    imageVector = if (state.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (state.isListening) "Stop listening" else "Start listening",
                )
            }

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Ask VYOM...", color = TextMuted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = BorderSubtle,
                    focusedTextColor = TextBody,
                    unfocusedTextColor = TextBody,
                    focusedContainerColor = CardDark,
                    unfocusedContainerColor = CardDark,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("bubble_text_input"),
            )

            IconButton(
                onClick = send,
                enabled = draft.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (draft.isNotBlank()) palette.primary else MutedDark)
                    .testTag("bubble_send_btn"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send",
                    tint = if (draft.isNotBlank()) VoidBlack else TextMuted,
                )
            }
        }
    }
}
