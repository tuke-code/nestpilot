// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.GuestPreview
import org.nestbox.app.VmState
import org.nestbox.app.VmStateMachine
import kotlin.math.roundToInt

/**
 * Height the chat thread leaves free at its top while the preview is shown,
 * so the first messages do not sit underneath the default upper-left card.
 */
internal val ChatPreviewReservedHeight = 224.dp

/**
 * A draggable live preview of the selected running virtual phone. It stays the
 * compact phone window; detailed task steps belong in the conversation, not in
 * this floating card. When an agent action is running the card gains a pastel
 * outline/glow and an animated gradient status dot. It is only composed while
 * a chat thread is visible and releases its surface when the activity stops.
 */
@Composable
internal fun ChatPhonePreview(
    visible: Boolean,
    status: VmStateMachine.Status?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    if (!visible || status == null || status.state != VmState.RUNNING || status.containerId == null) return
    val id = status.containerId
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val previewWidth = 104.dp
        val cardPadding = 4.dp
        val headerHeight = 22.dp
        val cardWidth = previewWidth + cardPadding * 2
        val aspect = if (status.width > 0 && status.height > 0) {
            status.width.toFloat() / status.height.toFloat()
        } else {
            9f / 16f
        }
        // GuestPreview swaps the aspect when the guest rotates. Reserve the
        // taller of the two so the card can stay completely on screen.
        val portraitHeight = previewWidth / aspect.coerceAtLeast(0.01f)
        val landscapeHeight = previewWidth * aspect.coerceAtLeast(0.01f)
        val screenHeight = if (portraitHeight > landscapeHeight) portraitHeight else landscapeHeight
        val cardHeight = screenHeight + headerHeight + cardPadding * 2

        var offsetX by rememberSaveable(id) { mutableFloatStateOf(12f) }
        var offsetY by rememberSaveable(id) { mutableFloatStateOf(56f) }
        val density = LocalDensity.current.density
        val maxX = (maxWidth - cardWidth).value.coerceAtLeast(8f)
        val maxY = (maxHeight - cardHeight).value.coerceAtLeast(8f)
        LaunchedEffect(maxX, maxY) {
            offsetX = offsetX.coerceIn(8f, maxX)
            offsetY = offsetY.coerceIn(8f, maxY)
        }
        val shape = RoundedCornerShape(if (active) 16.dp else 14.dp)
        val dragDescription = pilotString("按住拖动虚拟机小窗")
        val dragModifier = Modifier
            .pointerInput(id, maxX, maxY) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX = (offsetX + dragAmount.x / density).coerceIn(8f, maxX)
                    offsetY = (offsetY + dragAmount.y / density).coerceIn(8f, maxY)
                }
            }
            .semantics { contentDescription = dragDescription }
        Box(
            modifier = Modifier
                .offset { IntOffset((offsetX * density).roundToInt(), (offsetY * density).roundToInt()) }
                .width(cardWidth)
                .shadow(
                    elevation = if (active) 13.dp else 10.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = if (active) Color(0x55FF9DB5) else Color(0x12000000),
                    spotColor = if (active) Color(0x456EABFF) else Color(0x18000000),
                )
                .clip(shape)
                .background(PilotColors.Paper)
                .border(
                    width = if (active) 2.dp else 1.dp,
                    brush = if (active) agentHudSweepBrush() else SolidColor(Color(0xFFCFE5DA)),
                    shape = shape,
                )
                .padding(cardPadding),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                PreviewHeader(active = active, dragModifier = dragModifier)
                key(id) {
                    GuestPreview(
                        status = status,
                        onOpen = onOpen,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewHeader(
    active: Boolean,
    dragModifier: Modifier,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .then(dragModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active) {
            val pulse by rememberInfiniteTransition(label = "preview pulse").animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(850, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "preview pulse alpha",
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(agentHudSweepBrush())
                    .graphicsLayer { alpha = pulse },
            )
        } else {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(PilotColors.Primary),
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            "实时画面",
            fontSize = 9.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = PilotColors.InkSoft,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Text(
            "拖动",
            fontSize = 8.5.sp,
            lineHeight = 11.sp,
            color = PilotColors.Muted,
            maxLines = 1,
        )
    }
}
