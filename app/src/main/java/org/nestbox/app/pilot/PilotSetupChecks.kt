// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.DeviceChecks

/**
 * Compact step 1 of the mandatory preparation flow. It only reports progress
 * and opens the full 手机检查 page for every detail and repair action, keeping
 * the setup page short. All checks must be PASS before chat can be entered.
 */
@Composable
internal fun SetupDeviceChecksCard(
    checks: List<DeviceChecks.Check>,
    loaded: Boolean,
    onOpenChecks: () -> Unit,
) {
    val total = checks.size
    val passed = checks.count { it.state == DeviceChecks.State.PASS }
    val allPass = loaded && checks.isNotEmpty() && passed == total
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
        allPass -> {
            statusText = "已通过"
            statusColor = PilotColors.PrimaryDeep
            statusBackground = PilotColors.Mint
        }
        else -> {
            statusText = "待完成"
            statusColor = Color(0xFF916019)
            statusBackground = PilotColors.AmberSoft
        }
    }
    val summary = when {
        !loaded -> "正在检查这台手机能否运行虚拟机…"
        checks.isEmpty() -> "没有取得检查结果，请进入手机检查重新检测。"
        allPass -> "这台手机可以运行虚拟机。全部 $total 项检查均已正常。"
        else -> {
            "还有 ${total - passed} 项未完成。建议和待确认项也算未完成；全部正常后才能继续。"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(22.dp), borderColor = Color(0xFFDEECE4), elevation = 2.dp)
            .clickable(onClick = onOpenChecks)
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
            color = if (loaded && checks.isNotEmpty() && !allPass) PilotColors.Coral else Color(0xFF536A5E),
        )
        if (loaded && checks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(PilotColors.Mist),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(passed.toFloat() / total.toFloat())
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (allPass) PilotColors.Primary else Color(0xFFC78A2C)),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "$passed / $total 正常",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (allPass) PilotColors.PrimaryDeep else Color(0xFF916019),
                )
            }
        } else if (!loaded) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    color = PilotColors.Primary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(7.dp))
                Text("正在读取这台手机的状态…", fontSize = 10.5.sp, color = PilotColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (allPass) "查看手机检查" else "进入手机检查",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.PrimaryDeep,
                modifier = Modifier.weight(1f),
            )
            PIcon(PilotIcons.ChevronRight, 16.dp, PilotColors.PrimaryDeep)
        }
    }
}

@Composable
internal fun SetupNotificationPermissionCard(onOpenNotificationSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(
                RoundedCornerShape(18.dp),
                background = PilotColors.AmberSoft,
                borderColor = Color(0xFFEEDDBE),
                elevation = 0.dp,
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(PilotColors.White),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(PilotIcons.Bell, 16.dp, Color(0xFF916019))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "通知权限未开启",
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
            )
            Text(
                "无线调试配对时，配对码需要在通知栏里输入；虚拟手机的状态通知也需要它。",
                fontSize = 10.5.sp,
                lineHeight = 15.5.sp,
                color = Color(0xFF6B5A3C),
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(7.dp))
            SetupPillAction(
                label = "开启通知",
                icon = PilotIcons.Bell,
                emphasized = true,
                onClick = onOpenNotificationSettings,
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
