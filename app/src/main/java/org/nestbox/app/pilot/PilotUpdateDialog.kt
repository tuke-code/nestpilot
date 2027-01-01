// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.nestbox.app.Library
import org.nestbox.app.Updates

/** Result of the explicit GitHub release check, with an optional link to the release page. */
@Composable
internal fun PilotUpdateDialog(
    result: Updates.Result,
    roms: List<Library.Rom>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val found = result as? Updates.Result.Found
    val release = found?.release
    val romUpdates = found?.let { Updates.romUpdates(roms, it.romBuilds) }.orEmpty()
    val nameById = roms.associateBy { it.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PilotColors.Surface,
        title = { Text("检查更新", style = PilotType.CardTitle) },
        text = {
            Column {
                when (result) {
                    is Updates.Result.Found -> {
                        val latest = result.release.version
                        val text = when {
                            Updates.newer(latest, PILOT_VERSION) ->
                                "发现新版本 $latest（当前 $PILOT_VERSION）。"
                            Updates.newer(PILOT_VERSION, latest) ->
                                "当前版本 $PILOT_VERSION 高于 GitHub 最新正式版 $latest（开发版）。"
                            else -> "当前已是最新正式版（$latest）。"
                        }
                        Text(text, style = PilotType.Body, translate = false)
                        if (!result.romsChecked) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "GitHub API 达到匿名访问限额，本次只检查了最新版本，没有检查系统镜像更新。",
                                style = PilotType.BodySmall,
                                color = PilotColors.Amber,
                            )
                        }
                        if (romUpdates.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "有 ${romUpdates.size} 个已安装的系统镜像可更新：",
                                style = PilotType.BodySmall,
                            )
                            Text(
                                romUpdates.keys.mapNotNull { nameById[it]?.name ?: it }.joinToString("\n• ").let { "• $it" },
                                style = PilotType.BodySmall,
                                translate = false,
                            )
                        }
                        if (result.unknownRoms.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "以下系统镜像的版本没能读取：",
                                style = PilotType.BodySmall,
                            )
                            Text(
                                result.unknownRoms.mapNotNull { nameById[it]?.name ?: it }.joinToString("、"),
                                style = PilotType.BodySmall,
                                translate = false,
                            )
                        }
                    }
                    Updates.Result.NoRelease ->
                        Text("仓库还没有发布版本。", style = PilotType.Body)
                    is Updates.Result.Failed -> {
                        val reason = when (val r = result.reason) {
                            is Updates.Reason.Text -> r.text
                            is Updates.Reason.Resource ->
                                context.getString(r.id, *r.args.toTypedArray())
                        }
                        Text("检查失败：$reason", style = PilotType.Body, translate = false)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "只在点击「检查更新」时访问 GitHub（${Updates.REPO}）的最新发布，不会自动检查或下载。",
                    style = PilotType.Micro,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "系统镜像如可更新，请先停止使用它的虚拟手机，再在发布页查看。",
                    style = PilotType.Micro,
                )
            }
        },
        confirmButton = {
            androidx.compose.foundation.layout.Row {
                if (!release?.page.isNullOrBlank()) {
                    TextButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release?.page)))
                            } catch (_: Exception) {
                                showPilotToast(context, "无法打开浏览器")
                            }
                        },
                    ) {
                        Text("打开发布页", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("关闭窗口", color = PilotColors.Muted)
                }
            }
        },
    )
}
