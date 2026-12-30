// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.DeviceChecks
import org.nestbox.app.R

/**
 * Step 1 of the mandatory preparation flow. It shows the same live checks as
 * the full 手机检查 screen, inline, so the user can see why the flow is blocked
 * without opening another page first.
 */
@Composable
internal fun SetupDeviceChecksCard(
    checks: List<DeviceChecks.Check>,
    loaded: Boolean,
    onRecheck: () -> Unit,
    onOpenChecks: () -> Unit,
) {
    val canRun = loaded && checks.isNotEmpty() && DeviceChecks.canRun(checks)
    val failed = checks.count { it.state == DeviceChecks.State.FAIL }
    val nonPass = checks.count { it.state != DeviceChecks.State.PASS }
    val statusText: String
    val statusColor: Color
    val statusBackground: Color
    when {
        !loaded -> {
            statusText = "检查中"
            statusColor = PilotColors.Muted
            statusBackground = PilotColors.Mist
        }
        checks.isEmpty() -> {
            statusText = "未完成"
            statusColor = PilotColors.Coral
            statusBackground = PilotColors.CoralSoft
        }
        failed > 0 -> {
            statusText = "需处理"
            statusColor = PilotColors.Coral
            statusBackground = PilotColors.CoralSoft
        }
        nonPass > 0 -> {
            statusText = "可用"
            statusColor = Color(0xFF916019)
            statusBackground = PilotColors.AmberSoft
        }
        else -> {
            statusText = "已通过"
            statusColor = PilotColors.PrimaryDeep
            statusBackground = PilotColors.Mint
        }
    }
    val summary = when {
        !loaded -> "正在检查处理器、内存页、存储空间和后台限制…"
        checks.isEmpty() -> "没有取得设备检查结果，请重新检查。"
        failed > 0 -> stringResource(
            if (failed == 1) R.string.checks_summary_one else R.string.checks_summary_many,
        )
        nonPass > 0 -> stringResource(R.string.checks_summary_ok) + " 另有 $nonPass 项建议或待确认，不阻止继续。"
        else -> stringResource(R.string.checks_summary_ok)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(22.dp), borderColor = Color(0xFFDEECE4), elevation = 2.dp)
            .padding(15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(PilotColors.Mint),
                contentAlignment = Alignment.Center,
            ) {
                Text("1", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
            }
            Spacer(Modifier.width(9.dp))
            Text(
                "设备检查",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                modifier = Modifier.weight(1f),
            )
            PilotTag(statusText, statusBackground, statusColor, fontSize = 9.5.sp, verticalPadding = 4.dp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            summary,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = if (checks.isNotEmpty() && failed > 0) PilotColors.Coral else Color(0xFF536A5E),
        )
        Spacer(Modifier.height(10.dp))
        when {
            !loaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = PilotColors.Primary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text("正在读取这台手机的状态…", fontSize = 11.sp, color = PilotColors.Muted)
            }
            checks.isNotEmpty() -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(15.dp))
                    .background(PilotColors.SurfaceSoft)
                    .border(1.dp, Color(0xFFE7F0EA), RoundedCornerShape(15.dp))
                    .padding(horizontal = 10.dp),
            ) {
                checks.forEachIndexed { index, check ->
                    PilotCheckSummaryRow(
                        check = check,
                        modifier = Modifier.padding(vertical = 9.dp),
                        badgeSize = 30.dp,
                    )
                    if (index != checks.lastIndex) {
                        PilotDivider(color = Color(0xFFE8F0EB))
                    }
                }
            }
        }
        Spacer(Modifier.height(11.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SetupPillAction(
                label = "打开手机检查",
                icon = PilotIcons.Shield,
                emphasized = loaded && failed > 0,
                onClick = onOpenChecks,
            )
            SetupPillAction(
                label = "重新检查",
                icon = PilotIcons.Refresh,
                emphasized = false,
                onClick = onRecheck,
            )
        }
    }
}

@Composable
private fun SetupPillAction(
    label: String,
    icon: ImageVector,
    emphasized: Boolean,
    onClick: () -> Unit,
) {
    val background = if (emphasized) PilotColors.Ink else PilotColors.MintSoft
    val foreground = if (emphasized) PilotColors.White else PilotColors.PrimaryDeep
    val borderColor = if (emphasized) PilotColors.Ink else Color(0xFFCDE9DE)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(icon, 12.dp, foreground)
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = foreground)
    }
}
