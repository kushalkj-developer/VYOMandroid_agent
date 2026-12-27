package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.AgentDiagnosticsSnapshot
import com.example.ui.screens.HudGlassCard
import com.example.ui.screens.HudSectionLabel
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

@Composable
fun AgentDiagnosticsCard(
    diagnostics: AgentDiagnosticsSnapshot,
    onClearDiagnostics: () -> Unit,
    onClearRecipes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HudSectionLabel("AGENT DIAGNOSTICS & TELEMETRY")
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Success Rate",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                        )
                        Text(
                            text = "${diagnostics.successRatePercent}%",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.accent,
                            modifier = Modifier.testTag("diag_success_rate"),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Recipe Hits",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                        )
                        Text(
                            text = "${diagnostics.recipeHitRatePercent}%",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.primary,
                            modifier = Modifier.testTag("diag_recipe_hit_rate"),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "DOM / Vision",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                        )
                        Text(
                            text = diagnostics.domVisionRatioLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextBody,
                            modifier = Modifier.testTag("diag_dom_vision_ratio"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Missions: ${diagnostics.totalMissions} (${diagnostics.succeededMissions} ok, ${diagnostics.failedMissions} fail)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                    )
                    Text(
                        text = "Cached Recipes: ${diagnostics.cachedRecipeCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Avg Latency: ${diagnostics.avgStepLatencyMs}ms/step",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Text(
                        text = "Stuck/Retry: ${diagnostics.stuckCount} / ${diagnostics.retryCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }

                val last = diagnostics.lastMission
                if (last != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "LAST MISSION: \"${last.goal}\"",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.primary,
                        )
                        Text(
                            text = "Status: ${last.status.label} · Duration: ${last.durationMs}ms · Steps: ${last.stepCount} (DOM:${last.domSteps}, VIS:${last.visionSteps}, Recipe:${last.recipeSteps})",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = TextBody,
                        )
                        if (last.verificationNote.isNotBlank()) {
                            Text(
                                text = "Note: ${last.verificationNote}",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = TextMuted,
                            )
                        }
                    }
                }

                if (diagnostics.lastFailureCause.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "LAST FAILURE (${diagnostics.lastFailurePackage.ifBlank { "app" }}):",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = DestructiveRed,
                        )
                        Text(
                            text = diagnostics.lastFailureCause,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = TextBody,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onClearDiagnostics,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_diagnostics_button"),
                    ) {
                        Text(
                            text = "CLEAR STATS".uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                        )
                    }

      OutlinedButton(
                        onClick = onClearRecipes,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_recipes_button"),
                    ) {
                        Text(
                            text = "CLEAR RECIPES".uppercase(Locale.US),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
                            color = DestructiveRed,
                        )
                    }
                }
            }
        }
    }
}
