// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shown for a phone action that can spend money or place an order. The
 * underlying tool call stays blocked until this dialog gets an explicit
 * confirmation; cancel, back, outside-tap and timeout all deny it.
 */
@Composable
internal fun PhoneConfirmationDialog(
    request: PhoneConfirmationRequest,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val seconds = (PhoneActionGate.DEFAULT_TIMEOUT_MS / 1000L).toInt()
    val riskTag = when (request.risk) {
        "payment" -> "涉及付款或订单"
        "delete" -> "可能删除数据"
        "message" -> "可能发送内容"
        "call" -> "可能拨打电话"
        "account" -> "可能变更账号"
        "permission" -> "可能授权权限"
        "security" -> "可能修改安全设置"
        else -> null
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = PilotColors.Surface,
        titleContentColor = PilotColors.Ink,
        textContentColor = PilotColors.InkSoft,
        title = {
            Text(
                request.title,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column {
                if (riskTag != null) {
                    Text(
                        riskTag,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = PilotColors.Coral,
                    )
                    Spacer(Modifier.height(5.dp))
                }
                Text(
                    request.message,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "只有点「确认执行」后才会继续；如果点取消、返回或 $seconds 秒内没有确认，这一步不会执行。",
                    fontSize = 10.5.sp,
                    lineHeight = 16.sp,
                    color = PilotColors.Muted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("确认执行", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("取消", color = PilotColors.Muted)
            }
        },
    )
}
