package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalMotionAtmosphere
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.LocalUiSurfaceStyle
import com.example.ui.theme.MotionAtmosphere
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.UiSurfaceStyle
import java.util.Locale

/**
 * Adaptive cockpit panel surface supporting all 4 [UiSurfaceStyle] presets.
 * Tints its borders, highlights, and ambient depth automatically from [LocalOrbPalette].
 */
@Composable
fun CockpitSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    accentGlow: Boolean = false,
    contentPadding: Dp = 14.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalOrbPalette.current
    val style = LocalUiSurfaceStyle.current
    val shape = RoundedCornerShape(cornerRadius)

    val containerModifier = when (style) {
        UiSurfaceStyle.OBSIDIAN_GLASS -> {
            val fillBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFF12151C).copy(alpha = 0.84f),
                    1.0f to CardDark.copy(alpha = 0.90f),
                ),
            )
            modifier
                .clip(shape)
                .background(fillBrush)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to if (accentGlow) palette.accent.copy(alpha = 0.65f) else palette.borderStrong.copy(alpha = 0.55f),
                            0.4f to palette.borderSoft.copy(alpha = 0.55f),
                            1.0f to palette.borderSoft.copy(alpha = 0.25f),
                        ),
                    ),
                    shape = shape,
                )
        }

        UiSurfaceStyle.MINIMAL_CONSOLE -> {
            modifier
                .clip(RoundedCornerShape((cornerRadius - 4.dp).coerceAtLeast(6.dp)))
                .background(Color(0xFF0A0C10).copy(alpha = 0.92f))
                .border(
                    width = 1.dp,
                    color = if (accentGlow) palette.primary.copy(alpha = 0.65f) else palette.borderSoft.copy(alpha = 0.45f),
                    shape = RoundedCornerShape((cornerRadius - 4.dp).coerceAtLeast(6.dp)),
                )
        }

        UiSurfaceStyle.DEEP_HOLO_VOID -> {
            val holoBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to palette.container.copy(alpha = if (accentGlow) 0.58f else 0.42f),
                    0.5f to Color(0xFF060914).copy(alpha = 0.86f),
                    1.0f to Color(0xFF03050C).copy(alpha = 0.92f),
                ),
            )
            modifier
                .clip(shape)
                .background(holoBrush)
                .border(
                    width = 1.25.dp,
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to palette.accent.copy(alpha = if (accentGlow) 0.82f else 0.48f),
                            0.5f to palette.primary.copy(alpha = 0.22f),
                            1.0f to palette.accent.copy(alpha = 0.34f),
                        ),
                    ),
                    shape = shape,
                )
        }

        UiSurfaceStyle.TACTILE_HARDWARE -> {
            val matteBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFF1B1E25).copy(alpha = 0.96f),
                    0.08f to Color(0xFF13161C).copy(alpha = 0.96f),
                    0.92f to Color(0xFF0E1015).copy(alpha = 0.98f),
                    1.0f to Color(0xFF07080B).copy(alpha = 0.98f),
                ),
            )
            modifier
                .clip(shape)
                .background(matteBrush)
                .border(
                    width = 1.5.dp,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.16f),
                            0.35f to if (accentGlow) palette.primary.copy(alpha = 0.55f) else palette.borderSoft.copy(alpha = 0.45f),
                            1.0f to Color.Black.copy(alpha = 0.72f),
                        ),
                    ),
                    shape = shape,
                )
        }
    }

    Box(modifier = containerModifier) {
        if (style == UiSurfaceStyle.OBSIDIAN_GLASS) {
            HudBrackets(color = palette.borderStrong.copy(alpha = if (accentGlow) 0.9f else 0.52f))
        }
        Box(
            modifier = Modifier
                .drawBehind {
                    if (style == UiSurfaceStyle.MINIMAL_CONSOLE) {
                        val tickColor = if (accentGlow) palette.accent else palette.primary.copy(alpha = 0.65f)
                        drawLine(
                            color = tickColor,
                            start = Offset(0f, 10.dp.toPx()),
                            end = Offset(0f, (size.height - 10.dp.toPx()).coerceAtLeast(10.dp.toPx())),
                            strokeWidth = 2.dp.toPx(),
                        )
                    } else if (style == UiSurfaceStyle.DEEP_HOLO_VOID) {
                        drawLine(
                            brush = Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    palette.accent.copy(alpha = if (accentGlow) 0.7f else 0.35f),
                                    Color.Transparent,
                                ),
                            ),
                            start = Offset(0f, 0.8.dp.toPx()),
                            end = Offset(size.width, 0.8.dp.toPx()),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                }
                .padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Counter-rotating orbital ring halo & breathing glow framing the VoiceOrb.
 * Adapts cleanly to [MotionAtmosphere]:
 * - [MotionAtmosphere.EXPRESSIVE_LIVING]: animated counter-rotating arcs + breathing radial glow + ticks
 * - [MotionAtmosphere.SMOOTH_SPRING]: static clean orbital arcs + subtle radial glow
 * - [MotionAtmosphere.ULTRA_CALM]: minimal single hairline ring
 */
@Composable
fun OrbitalHeroHalo(
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalOrbPalette.current
    val motion = LocalMotionAtmosphere.current
    val style = LocalUiSurfaceStyle.current

    val angleOuter: Float
    val angleInner: Float
    val pulse: Float
    if (motion == MotionAtmosphere.EXPRESSIVE_LIVING) {
        val infinite = rememberInfiniteTransition(label = "orbital_hero_halo")
        val outer by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isActive) 11000 else 26000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "outer_orbit_deg",
        )
        val inner by infinite.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isActive) 8500 else 20000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "inner_orbit_deg",
        )
        val p by infinite.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isActive) 1600 else 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "halo_pulse",
        )
        angleOuter = outer
        angleInner = inner
        pulse = p
    } else {
        angleOuter = 24f
        angleInner = -18f
        pulse = 1f
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val minDim = size.minDimension
            if (minDim <= 2f) return@Canvas
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val baseRadius = minDim * 0.46f

            if (motion != MotionAtmosphere.ULTRA_CALM) {
                val glowRadius = baseRadius * (if (style == UiSurfaceStyle.DEEP_HOLO_VOID) 1.24f else 1.08f) * pulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to palette.primary.copy(alpha = if (isActive) 0.24f else 0.14f),
                            0.55f to palette.accent.copy(alpha = if (isActive) 0.08f else 0.04f),
                            1.0f to Color.Transparent,
                        ),
                        center = center,
                        radius = glowRadius.coerceAtLeast(1f),
                    ),
                    radius = glowRadius.coerceAtLeast(1f),
                    center = center,
                )
            }

            // Outer hairline ring
            drawCircle(
                color = palette.borderSoft.copy(alpha = if (isActive) 0.55f else 0.30f),
                radius = baseRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )

            if (motion != MotionAtmosphere.ULTRA_CALM) {
                val arcSizeOuter = Size(baseRadius * 2f, baseRadius * 2f)
                val arcTopLeftOuter = Offset(center.x - baseRadius, center.y - baseRadius)
                val arcStroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                val outerColor = palette.primary.copy(alpha = if (isActive) 0.72f else 0.42f)
                drawArc(
                    color = outerColor,
                    startAngle = angleOuter,
                    sweepAngle = 56f,
                    useCenter = false,
                    topLeft = arcTopLeftOuter,
                    size = arcSizeOuter,
                    style = arcStroke,
                )
                drawArc(
                    color = outerColor.copy(alpha = outerColor.alpha * 0.65f),
                    startAngle = angleOuter + 180f,
                    sweepAngle = 42f,
                    useCenter = false,
                    topLeft = arcTopLeftOuter,
                    size = arcSizeOuter,
                    style = arcStroke,
                )

                val innerRadius = baseRadius * 0.87f
                val arcSizeInner = Size(innerRadius * 2f, innerRadius * 2f)
                val arcTopLeftInner = Offset(center.x - innerRadius, center.y - innerRadius)
                val innerColor = palette.accent.copy(alpha = if (isActive) 0.62f else 0.30f)
                drawArc(
                    color = innerColor,
                    startAngle = angleInner,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = arcTopLeftInner,
                    size = arcSizeInner,
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = innerColor.copy(alpha = innerColor.alpha * 0.55f),
                    startAngle = angleInner + 195f,
                    sweepAngle = 48f,
                    useCenter = false,
                    topLeft = arcTopLeftInner,
                    size = arcSizeInner,
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
                )

                // Cardinal precision ticks
                val tickLen = 5.dp.toPx()
                val tickOuter = baseRadius + 4.dp.toPx()
                val tickInner = baseRadius - tickLen + 2.dp.toPx()
                val tickColor = palette.accent.copy(alpha = 0.40f)
                drawLine(tickColor, Offset(center.x, center.y - tickOuter), Offset(center.x, center.y - tickInner), 1.4.dp.toPx())
                drawLine(tickColor, Offset(center.x, center.y + tickInner), Offset(center.x, center.y + tickOuter), 1.4.dp.toPx())
                drawLine(tickColor, Offset(center.x - tickOuter, center.y), Offset(center.x - tickInner, center.y), 1.4.dp.toPx())
                drawLine(tickColor, Offset(center.x + tickInner, center.y), Offset(center.x + tickOuter, center.y), 1.4.dp.toPx())
            }
        }
        content()
    }
}

/**
 * Expandable Smart Drawer for secondary Home cockpit cards.
 * Keeps the hero Orb clean while keeping every live card and tool one tap away.
 */
@Composable
fun CockpitSmartDrawer(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    highlight: Boolean = false,
    testTag: String = "",
    content: @Composable () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val motion = LocalMotionAtmosphere.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = when (motion) {
            MotionAtmosphere.EXPRESSIVE_LIVING -> spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
            MotionAtmosphere.SMOOTH_SPRING -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
            MotionAtmosphere.ULTRA_CALM -> tween(durationMillis = 120)
        },
        label = "drawer_chevron_rot",
    )

    CockpitSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        accentGlow = highlight || expanded,
        contentPadding = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(
                        onClick = onToggle,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = palette.primary),
                    )
                    .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (highlight || expanded) palette.primary.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                        )
                        .border(
                            1.dp,
                            if (highlight || expanded) palette.primary.copy(alpha = 0.45f) else palette.borderSoft.copy(alpha = 0.4f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (highlight || expanded) palette.accent else palette.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.0.sp,
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!badgeText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.primary.copy(alpha = if (highlight) 0.24f else 0.14f))
                            .border(1.dp, palette.primary.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.accent,
                            maxLines = 1,
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = palette.accent.copy(alpha = 0.85f),
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }

            if (motion == MotionAtmosphere.ULTRA_CALM) {
                if (expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        content()
                    }
                }
            } else {
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(180)) + expandVertically(
                        animationSpec = if (motion == MotionAtmosphere.EXPRESSIVE_LIVING) {
                            spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
                        } else {
                            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                        },
                    ),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

/**
 * Floating bottom dock action descriptor.
 */
data class CockpitDockAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val testTag: String,
    val active: Boolean = false,
)

/**
 * Sleek floating cockpit bottom action dock respecting system navigation bar insets
 * and enforcing >= 48.dp touch targets for every button.
 */
@Composable
fun CockpitFloatingDock(
    actions: List<CockpitDockAction>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        CockpitSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            accentGlow = actions.any { it.active },
            contentPadding = 6.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEach { action ->
                    CockpitDockButton(
                        action = action,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CockpitDockButton(
    action: CockpitDockAction,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val motion = LocalMotionAtmosphere.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && motion != MotionAtmosphere.ULTRA_CALM) 0.92f else 1f,
        animationSpec = if (motion == MotionAtmosphere.EXPRESSIVE_LIVING) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        } else {
            tween(durationMillis = 120)
        },
        label = "dock_btn_scale",
    )

    Column(
        modifier = modifier
            .heightIn(min = 52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(if (action.active) palette.primary.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                onClick = action.onClick,
                interactionSource = interactionSource,
                indication = ripple(color = palette.primary),
            )
            .testTag(action.testTag)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = action.label,
            tint = if (action.active) palette.accent else TextMuted,
            modifier = Modifier.size(21.dp),
        )
        Text(
            text = action.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (action.active) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 10.sp,
            ),
            color = if (action.active) palette.accent else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (action.active) {
            Spacer(
                modifier = Modifier
                    .width(12.dp)
                    .heightIn(min = 2.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
            )
        }
    }
}
