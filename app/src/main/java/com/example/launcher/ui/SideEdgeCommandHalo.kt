package com.example.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette

enum class HaloAction(val label: String, val icon: ImageVector) {
    VOICE_ORB("Voice Orb", Icons.Rounded.AutoAwesome),
    DRAWER("App Drawer", Icons.Rounded.Search),
    PRIVATE_SPACE("Private Space", Icons.Rounded.Shield),
    STUDY_GUARD("Study Guard", Icons.Rounded.Lock),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun SideEdgeCommandHalo(
    enabled: Boolean,
    leftHanded: Boolean,
    onTriggerAction: (HaloAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val palette = LocalOrbPalette.current
    var activeIndex by remember { mutableStateOf<Int?>(null) }
    var touchYPx by remember { mutableFloatStateOf(0f) }

    val alignment = if (leftHanded) Alignment.CenterStart else Alignment.CenterEnd
    val paddingDp = 2.dp

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = paddingDp)
            .then(
                Modifier.pointerInput(leftHanded) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            touchYPx = offset.y
                            activeIndex = 2
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            touchYPx += dragAmount.y
                            val segment = size.height / 5f
                            val idx = (touchYPx / segment).toInt().coerceIn(0, 4)
                            activeIndex = idx
                        },
                        onDragEnd = {
                            val act = when (activeIndex) {
                                0 -> HaloAction.SETTINGS
                                1 -> HaloAction.STUDY_GUARD
                                2 -> HaloAction.VOICE_ORB
                                3 -> HaloAction.PRIVATE_SPACE
                                else -> HaloAction.DRAWER
                            }
                            onTriggerAction(act)
                            activeIndex = null
                        },
                        onDragCancel = { activeIndex = null },
                    )
                },
            ),
        contentAlignment = alignment,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f)),
            modifier = Modifier.size(width = 24.dp, height = 220.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.SpaceAround,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
            ) {
                HaloAction.entries.forEachIndexed { idx, action ->
                    val selected = activeIndex == idx
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(if (selected) 20.dp else 12.dp)
                            .clip(CircleShape)
                            .background(if (selected) palette.accent else palette.primary.copy(alpha = 0.5f))
                            .clickable { onTriggerAction(action) },
                    ) {
                        // inner indicator dot
                    }
                }
            }
        }
    }
}
