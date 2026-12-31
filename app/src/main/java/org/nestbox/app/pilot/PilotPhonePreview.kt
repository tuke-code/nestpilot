// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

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
import androidx.compose.material3.Text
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
 * A draggable live preview of the selected running virtual phone. It uses the
 * same attachSurface path as Nestbox's home-screen preview: the host renderer
 * draws the guest into GuestPreview's TextureView, including software-mode
 * rendering. It is only composed while a chat thread is visible, and the
 * preview releases its surface when the activity stops.
 */
@Composable
internal fun ChatPhonePreview(
    visible: Boolean,
    status: VmStateMachine.Status?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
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
        // taller of the two so a dragged card can stay completely on screen.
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
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .offset { IntOffset((offsetX * density).roundToInt(), (offsetY * density).roundToInt()) }
                .width(cardWidth)
                .shadow(10.dp, shape, clip = false)
                .clip(shape)
                .background(PilotColors.Paper)
                .border(1.dp, Color(0xFFCFE5DA), shape)
                .padding(cardPadding),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerHeight)
                        .pointerInput(id, maxX, maxY) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                offsetX = (offsetX + dragAmount.x / density).coerceIn(8f, maxX)
                                offsetY = (offsetY + dragAmount.y / density).coerceIn(8f, maxY)
                            }
                        }
                        .semantics { contentDescription = "按住拖动虚拟机小窗" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(PilotColors.Primary),
                    )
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
