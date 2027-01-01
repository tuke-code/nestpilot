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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pastel rainbow used by the agent task card border, progress bar and step dots. */
internal val AgentHudColors = listOf(
    Color(0xFFFF8A7A),
    Color(0xFFFFC66D),
    Color(0xFF7CE2B5),
    Color(0xFF72B7FF),
    Color(0xFFB89BFF),
    Color(0xFFFF8FD0),
    Color(0xFFFF8A7A),
)

internal fun agentHudSweepBrush(): Brush = Brush.sweepGradient(AgentHudColors)

internal fun agentHudHorizontalBrush(): Brush = Brush.horizontalGradient(AgentHudColors)

/**
 * The agent's task/progress card, shown inline in the conversation in place of
 * the pending assistant bubble. A reported plan shows "第 X / Y 步", a gradient
 * progress bar and the checklist; without a plan it honestly shows the current
 * action and completed-action count instead of inventing a total.
 */
@Composable
internal fun AgentTaskInlineCard(
    task: PhoneTaskUiState,
    onCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val total = task.plan.size
    val current = task.currentStep.coerceIn(0, total)
    val shape = RoundedCornerShape(20.dp)
    val pulse by rememberInfiniteTransition(label = "task card pulse").animateFloat(
        initialValue = 0.42f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "task card pulse alpha",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x33FF9DB5),
                spotColor = Color(0x336EABFF),
            )
            .clip(shape)
            .background(PilotColors.Paper)
            .border(2.dp, agentHudSweepBrush(), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(agentHudSweepBrush())
                    .graphicsLayer { alpha = pulse },
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "分身正在操作",
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    total == 0 -> "第 ${task.completedActions + 1} 个动作"
                    current == 0 -> "准备中 · 共 $total 步"
                    else -> "第 $current / $total 步"
                },
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Primary,
                maxLines = 1,
            )
            if (onCancel != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "取消",
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFF1F4F2))
                        .clickable(onClick = onCancel)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.InkSoft,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        if (total > 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE9F1EC)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((current.toFloat() / total).coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(agentHudHorizontalBrush()),
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                task.plan.forEachIndexed { index, step ->
                    val stepNumber = index + 1
                    TaskPlanRow(
                        markerPulse = pulse,
                        text = step,
                        done = stepNumber < current,
                        active = stepNumber == current,
                    )
                }
            }
            if (task.action.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                TaskActionLine(action = task.action)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    color = PilotColors.Primary,
                    strokeWidth = 1.6.dp,
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    "正在操作虚拟手机",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PilotColors.Ink,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "已完成 ${task.completedActions} 个动作",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = PilotColors.Muted,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                task.action.ifBlank { "正在分析界面并执行操作" },
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = PilotColors.InkSoft,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TaskActionLine(action: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(11.dp),
            color = PilotColors.Primary,
            strokeWidth = 1.5.dp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            action,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = PilotColors.InkSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TaskPlanRow(
    markerPulse: Float,
    text: String,
    done: Boolean,
    active: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(
                    when {
                        done -> SolidColor(Color(0xFF72CFAB))
                        active -> agentHudSweepBrush()
                        else -> SolidColor(Color.Transparent)
                    },
                )
                .border(
                    width = if (active) 1.5.dp else 1.dp,
                    color = when {
                        done -> Color.Transparent
                        active -> Color(0xFFFFB27A)
                        else -> Color(0xFFB8C7BF)
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Text(
                    "✓",
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            } else if (active) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .graphicsLayer { alpha = markerPulse },
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            modifier = Modifier.padding(top = 1.dp),
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                active -> PilotColors.Ink
                done -> PilotColors.Muted
                else -> PilotColors.InkSoft
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A persisted checkpoint shown after a task was paused, cancelled or ended
 * with an error. Unlike the live card it never pulses; it offers one direct
 * “继续执行” action instead of requiring the user to type “继续”.
 */
@Composable
internal fun PausedPhoneTaskCard(
    task: PhoneTaskResume,
    targetMatches: Boolean,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = task.plan.size
    val current = task.resumableStep
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PilotColors.Paper)
            .border(1.5.dp, Color(0xFFC7E5D8), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PIcon(PilotIcons.Pause, 16.dp, PilotColors.Primary)
            Spacer(Modifier.width(7.dp))
            Text("任务已暂停", fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            Spacer(Modifier.weight(1f))
            Text(
                "第 $current / $total 步",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Primary,
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            task.plan.forEachIndexed { index, step ->
                val done = index + 1 < current
                val active = index + 1 == current
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    done -> Color(0xFF72CFAB)
                                    active -> PilotColors.Primary
                                    else -> Color(0xFFC7D2CC)
                                },
                            ),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        step,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) PilotColors.Ink else PilotColors.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "已完成 ${task.completedActions} 个操作",
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                color = PilotColors.Muted,
                maxLines = 1,
            )
            task.lastCompletedAction?.takeIf { it.isNotBlank() }?.let { last ->
                Text(" · ", fontSize = 10.5.sp, lineHeight = 15.sp, color = PilotColors.Muted)
                Text("最近完成：", fontSize = 10.5.sp, lineHeight = 15.sp, color = PilotColors.Muted, maxLines = 1)
                Text(
                    last,
                    modifier = Modifier.weight(1f),
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = PilotColors.InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!targetMatches) {
            Spacer(Modifier.height(4.dp))
            Text(
                "请先切回任务原来的虚拟手机，再继续。",
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                color = PilotColors.Coral,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (targetMatches) PilotColors.Ink else Color(0xFFD7DEDA))
                .clickable(enabled = targetMatches, onClick = onResume)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PIcon(PilotIcons.Play, 14.dp, if (targetMatches) Color.White else PilotColors.Muted)
            Spacer(Modifier.width(6.dp))
            Text(
                "继续执行",
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (targetMatches) Color.White else PilotColors.Muted,
            )
        }
    }
}
