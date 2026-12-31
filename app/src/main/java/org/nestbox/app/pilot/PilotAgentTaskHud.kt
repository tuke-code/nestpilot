// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pastel rainbow used by the active agent HUD border, progress bar and step dots. */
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
 * The right-hand task panel inside the active floating phone preview. When the
 * model calls set_task_plan, it shows "step X / Y", a colored progress bar and
 * the checklist. Before any plan exists, it falls back to a live action counter
 * without inventing a total.
 */
@Composable
internal fun AgentTaskPanel(
    task: PhoneTaskUiState,
    modifier: Modifier = Modifier,
) {
    val total = task.plan.size
    val current = task.currentStep.coerceIn(0, total)
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "任务进度",
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.InkSoft,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    total == 0 -> "第 ${task.completedActions + 1} 个动作"
                    current == 0 -> "准备中 · 共 $total 步"
                    else -> "第 $current / $total 步"
                },
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(5.dp))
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
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                task.plan.forEachIndexed { index, step ->
                    val stepNumber = index + 1
                    TaskPlanRow(
                        text = step,
                        done = stepNumber < current,
                        active = stepNumber == current,
                    )
                }
            }
            if (task.action.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    task.action,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = PilotColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    color = PilotColors.Primary,
                    strokeWidth = 1.5.dp,
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "正在操作虚拟手机",
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PilotColors.Ink,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                task.action.ifBlank { "正在分析界面并执行操作" },
                fontSize = 9.sp,
                lineHeight = 12.sp,
                color = PilotColors.InkSoft,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "已完成 ${task.completedActions} 个动作",
                fontSize = 8.sp,
                lineHeight = 10.sp,
                color = PilotColors.Muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TaskPlanRow(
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
                .size(12.dp)
                .clip(CircleShape)
                .background(
                    when {
                        done -> SolidColor(Color(0xFF7ED2AF))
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
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            } else if (active) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 9.sp,
            lineHeight = 12.sp,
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
