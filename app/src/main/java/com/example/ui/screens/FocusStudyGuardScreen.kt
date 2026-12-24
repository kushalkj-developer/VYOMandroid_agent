package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.system.FocusGuardEngine
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusStudyGuardScreen(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val focus = state.focusGuardState
    val dndGranted = remember(focus.active, focus.dndEnabled) {
        FocusGuardEngine.isDndPolicyAccessGranted(context)
    }
    val selectableApps by produceState<List<com.example.system.DistractingAppOption>>(
        initialValue = emptyList(),
        key1 = focus.selectedPackages.size,
    ) {
        value = withContext(Dispatchers.IO) { viewModel.loadSelectableAppsForFocusGuard() }
    }
    var appFilterQuery by remember { mutableStateOf("") }
    val filteredApps = remember(selectableApps, appFilterQuery) {
        val q = appFilterQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) selectableApps
        else selectableApps.filter {
            it.label.lowercase(Locale.US).contains(q) || it.category.lowercase(Locale.US).contains(q)
        }
    }
    var pickedMinutes by remember(focus.totalMinutes) { mutableIntStateOf(focus.totalMinutes) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack),
    ) {
        HudAtmosphere()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("focus_guard_back_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = palette.accent,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FOCUS & STUDY GUARD",
                        style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.2.sp),
                        color = Color.White,
                    )
                    Text(
                        text = if (focus.active) "Shield Active · ${focus.blockedLaunchCount} distractions paused" else "Distraction Shield & DND Timer",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HudGlassCard {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val displaySeconds = if (focus.active) focus.remainingSeconds else pickedMinutes * 60
                        Text(
                            text = FocusGuardEngine.formatRemaining(displaySeconds),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (focus.active) palette.primary else Color.White,
                            modifier = Modifier.testTag("focus_guard_timer_text"),
                        )
                        if (focus.active) {
                            val totalSec = (focus.totalMinutes * 60).coerceAtLeast(1)
                            LinearProgressIndicator(
                                progress = { (focus.remainingSeconds.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f) },
                                color = palette.accent,
                                trackColor = MutedDark,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(15, 25, 45, 60).forEach { mins ->
                                HudSelectChip(
                                    label = "${mins}m",
                                    selected = pickedMinutes == mins,
                                    onClick = {
                                        pickedMinutes = mins
                                        viewModel.setFocusGuardDefaultMinutes(mins)
                                    },
                                    tag = "focus_duration_$mins",
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!focus.active) {
                                Button(
                                    onClick = { viewModel.startFocusGuardSession(pickedMinutes) },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primary,
                                        contentColor = VoidBlack,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("focus_guard_start_btn"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "START STUDY GUARD",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.stopFocusGuardSession() },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = DestructiveRed,
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("focus_guard_stop_btn"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "STOP GUARD",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                                    )
                                }

                                OutlinedButton(
                                    onClick = { FocusGuardEngine.allowTemporaryBreak() },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("focus_guard_break_btn"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.Coffee, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "2M BREAK",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.1.sp),
                                    )
                                }
                            }
                        }
                    }
                }

                HudGlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HudSettingToggleRow(
                            title = "Silence Distractions (DND)",
                            subtitle = if (dndGranted) {
                                "Do Not Disturb Policy Access granted"
                            } else {
                                "Tap below to grant Do Not Disturb Access"
                            },
                            checked = focus.dndEnabled,
                            onCheckedChange = viewModel::setFocusGuardDndEnabled,
                            tag = "focus_guard_dnd_switch",
                        )

                        if (!dndGranted) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(FocusGuardEngine.buildDndAccessSettingsIntent())
                                    } catch (_: Exception) {
                                    }
                                },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, palette.borderSoft),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("focus_guard_dnd_access_btn"),
                            ) {
                                Text(
                                    text = "GRANT DO NOT DISTURB ACCESS",
                                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                                )
                            }
                        }
                    }
                }

                HudSectionLabel("Distracting Apps Shield (${filteredApps.size})")
                HudGlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = appFilterQuery,
                            onValueChange = { appFilterQuery = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent) },
                            placeholder = { Text("Search apps to shield…") },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("focus_guard_app_search"),
                        )
                        filteredApps.forEach { appOption ->
                            val isBlocked = appOption.packageName in focus.selectedPackages
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MutedDark)
                                    .border(
                                        1.dp,
                                        if (isBlocked) palette.borderMed else BorderSubtle,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { viewModel.toggleFocusGuardApp(appOption.packageName, !isBlocked) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("focus_app_${appOption.label.lowercase(Locale.US)}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = appOption.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = TextBody,
                                    )
                                    Text(
                                        text = appOption.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextDim,
                                    )
                                }
                                Checkbox(
                                    checked = isBlocked,
                                    onCheckedChange = { checked ->
                                        viewModel.toggleFocusGuardApp(appOption.packageName, checked)
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = palette.primary,
                                        uncheckedColor = TextMuted,
                                        checkmarkColor = VoidBlack,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
