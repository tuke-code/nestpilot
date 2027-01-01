// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Reviewable phone-action log for one reply. Each card shows the tool result
 * and, for UI actions, the short before/after screen captures the guard read.
 */
@Composable
internal fun PhoneActionLogSheet(message: ChatMessage) {
    val actions = message.phoneActions
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 28.dp),
    ) {
        Text(
            "手机操作记录",
            style = PilotType.PageTitle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.size(4.dp))
        Text(
            if (actions.isEmpty()) "还没有手机操作。" else "共 ${actions.size} 个动作",
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.size(14.dp))
        actions.forEach { action -> PhoneActionLogCard(action) }
        Spacer(Modifier.size(6.dp))
    }
}

@Composable
private fun PhoneActionLogCard(entry: PhoneActionLogEntry) {
    val shape = RoundedCornerShape(16.dp)
    val denied = !entry.ok && entry.outcome.contains("用户没有确认")
    val status = when {
        denied -> "未确认"
        !entry.ok -> "失败"
        entry.tool == "read_screen" -> "已读取"
        entry.screenChanged == true -> "已确认"
        entry.screenChanged == false -> "界面无变化"
        entry.verified == true -> "已确认"
        else -> "已执行"
    }
    val statusColor = when (status) {
        "未确认", "失败" -> PilotColors.Coral
        "界面无变化" -> Color(0xFFB26B00)
        "已确认", "已读取" -> Color(0xFF1F7A58)
        else -> PilotColors.PrimaryDeep
    }
    val title = entry.label.ifBlank { entry.tool.ifBlank { "手机操作" } }
    val details = buildString {
        if (entry.tool.isNotBlank()) append('#').append(entry.tool)
        if (entry.arguments.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(entry.arguments)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(shape)
            .background(PilotColors.White)
            .border(1.dp, PilotColors.Line, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(PilotColors.MintSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text("${entry.index}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (details.isNotBlank()) {
                    Spacer(Modifier.size(2.dp))
                    Text(
                        details,
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                        color = PilotColors.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        translate = false,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(statusColor.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(status, fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = statusColor)
            }
        }
        if (entry.outcome.isNotBlank()) {
            Spacer(Modifier.size(6.dp))
            Text(
                entry.outcome,
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                color = if (entry.ok) PilotColors.InkSoft else PilotColors.Coral,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (entry.beforeScreen != null || entry.afterScreen != null) {
            Spacer(Modifier.size(6.dp))
            entry.beforeScreen?.let { before ->
                Text("操作前", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.Muted)
                Text(
                    before,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = PilotColors.InkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
                Spacer(Modifier.size(3.dp))
            }
            entry.afterScreen?.let { after ->
                Text("操作后", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.Muted)
                Text(
                    after,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = PilotColors.InkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
            }
        }
    }
}
