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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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

private val PreviewHeaderHeight = 22.dp

/**
 * A draggable live preview of the selected running virtual phone. While phone
 * tools are executing, it turns into the agent HUD: a wider card with a pastel
 * rainbow border and a plan/progress panel fed by the local or cloud loop.
 * The live screen uses the same attachSurface path as Nestbox's home preview;
 * it is only composed while a chat thread is visible and releases its surface
 * when the activity stops.
 */
@Composable
internal fun ChatPhonePreview(
    visible: Boolean,
    status: VmStateMachine.Status?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    task: PhoneTaskUiState? = null,
) {
    if (!visible || status == null || status.state != VmState.RUNNING || status.containerId == null) return
    val id = status.containerId
    val active = task != null
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val previewWidth = if (active) 96.dp else 104.dp
        val cardPadding = 4.dp
        val cardWidth = if (active) {
            (maxWidth - 16.dp).coerceAtMost(272.dp).coerceAtLeast(184.dp)
        } else {
            previewWidth + cardPadding * 2
        }
        val aspect = if (status.width > 0 && status.height > 0) {
            status.width.toFloat() / status.height.toFloat()
        } else {
            9f / 16f
        }
        // GuestPreview swaps the aspect when the guest rotates. Reserve the
        // taller of the two so the card can stay completely on screen.
        val portraitHeight = previewWidth / aspect.coerceAtLeast(0.01f)
        val landscapeHeight = previewWidth * aspect.coerceAtLeast(0.01f)
        val previewHeight = if (portraitHeight > landscapeHeight) portraitHeight else landscapeHeight

        var offsetX by rememberSaveable(id) { mutableFloatStateOf(12f) }
        var offsetY by rememberSaveable(id) { mutableFloatStateOf(56f) }
        val density = LocalDensity.current
        val densityValue = density.density
        var cardSize by remember(id) { mutableStateOf(IntSize.Zero) }
        val maxX = (maxWidth - with(density) { cardSize.width.toDp() }).value.coerceAtLeast(8f)
        val maxY = (maxHeight - with(density) { cardSize.height.toDp() }).value.coerceAtLeast(8f)
        LaunchedEffect(maxX, maxY) {
            offsetX = offsetX.coerceIn(8f, maxX)
            offsetY = offsetY.coerceIn(8f, maxY)
        }
        val shape = RoundedCornerShape(if (active) 20.dp else 14.dp)
        val dragModifier = Modifier
            .pointerInput(id, maxX, maxY) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX = (offsetX + dragAmount.x / densityValue).coerceIn(8f, maxX)
                    offsetY = (offsetY + dragAmount.y / densityValue).coerceIn(8f, maxY)
                }
            }
            .semantics { contentDescription = "按住拖动虚拟机小窗" }
        Box(
            modifier = Modifier
                .offset { IntOffset((offsetX * densityValue).roundToInt(), (offsetY * densityValue).roundToInt()) }
                .width(cardWidth)
                .onSizeChanged { cardSize = it }
                .shadow(
                    elevation = if (active) 14.dp else 10.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = if (active) Color(0x66FF9DB5) else Color(0x12000000),
                    spotColor = if (active) Color(0x556EABFF) else Color(0x18000000),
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
                if (task != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(previewHeight),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(previewWidth)
                                .height(previewHeight),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            key(id) {
                                GuestPreview(
                                    status = status,
                                    onOpen = onOpen,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        AgentTaskPanel(
                            task = task,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                } else {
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
}

@Composable
private fun PreviewHeader(
    active: Boolean,
    dragModifier: Modifier,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(PreviewHeaderHeight)
            .then(dragModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active) {
            val pulse by rememberInfiniteTransition(label = "agent pulse").animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(850, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "agent pulse alpha",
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
            if (active) "分身正在操作" else "实时画面",
            fontSize = if (active) 9.5.sp else 9.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) PilotColors.Ink else PilotColors.InkSoft,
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
