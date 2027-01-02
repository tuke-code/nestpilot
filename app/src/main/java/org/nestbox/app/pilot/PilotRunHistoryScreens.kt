// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PilotRunHistoryScreen(
    runs: List<TaskRunRecord>,
    screenshotDirectory: File,
    onBack: () -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
) {
    var expandedId by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<TaskRunRecord?>(null) }
    var clearTarget by remember { mutableStateOf(false) }
    var zoomFile by remember { mutableStateOf<File?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 4.dp, end = 8.dp)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(PilotIcons.ChevronLeft, "返回", onBack)
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("运行历史", style = PilotType.CardTitle)
                Text("${runs.size} 条记录", style = PilotType.Micro)
            }
            if (runs.isNotEmpty()) {
                TextButton(onClick = { clearTarget = true }) {
                    Text("清空", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "最近在虚拟手机上执行的任务及失败截图。截图只保存在本机。",
                style = PilotType.BodySmall,
            )
            if (runs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .pilotCard(
                            RoundedCornerShape(18.dp),
                            background = PilotColors.MintSoft,
                            borderColor = Color(0xFFD5EEE4),
                            elevation = 0.dp,
                        )
                        .padding(16.dp),
                ) {
                    Text("还没有运行记录", style = PilotType.CardTitle)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "在对话里让 AI 操作虚拟手机，或运行一个定时任务后，这里会保存结果和失败截图。",
                        style = PilotType.BodySmall,
                        color = PilotColors.Muted,
                    )
                }
            } else {
                runs.forEach { run ->
                    RunHistoryCard(
                        run = run,
                        expanded = expandedId == run.id,
                        screenshotDirectory = screenshotDirectory,
                        onToggle = { expandedId = if (expandedId == run.id) null else run.id },
                        onDelete = { deleteTarget = run },
                        onZoom = { zoomFile = it },
                    )
                }
            }
        }
    }

    deleteTarget?.let { run ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = PilotColors.Surface,
            title = { Text("删除这条记录？", style = PilotType.CardTitle) },
            text = { Text("失败截图也会一起删除。", style = PilotType.BodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        onDelete(run.id)
                    },
                ) { Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", color = PilotColors.Muted) }
            },
        )
    }
    if (clearTarget) {
        AlertDialog(
            onDismissRequest = { clearTarget = false },
            containerColor = PilotColors.Surface,
            title = { Text("清空运行历史？", style = PilotType.CardTitle) },
            text = { Text("会同时删除所有失败截图，无法恢复。", style = PilotType.BodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearTarget = false
                        expandedId = null
                        onClear()
                    },
                ) { Text("清空历史", color = PilotColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { clearTarget = false }) { Text("取消", color = PilotColors.Muted) }
            },
        )
    }
    zoomFile?.let { RunScreenshotDialog(it) { zoomFile = null } }
}

@Composable
private fun RunHistoryCard(
    run: TaskRunRecord,
    expanded: Boolean,
    screenshotDirectory: File,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onZoom: (File) -> Unit,
) {
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }
    val (tagBackground, tagForeground, statusLabel) = when (run.status) {
        TaskRunStatus.RUNNING -> Triple(Color(0xFFEAF2FD), Color(0xFF2A5D9F), "进行中")
        TaskRunStatus.SUCCESS -> Triple(PilotColors.MintSoft, PilotColors.PrimaryDeep, "成功")
        TaskRunStatus.FAILED -> Triple(PilotColors.CoralSoft, PilotColors.Coral, "失败")
        TaskRunStatus.CANCELLED -> Triple(Color(0xFFF0F4F2), PilotColors.Muted, "已取消")
        TaskRunStatus.INTERRUPTED -> Triple(PilotColors.AmberSoft, PilotColors.Amber, "已中断")
    }
    val sourceLabel = when (run.source) {
        TaskRunSource.CHAT -> "手动"
        TaskRunSource.SCHEDULED -> "定时"
        TaskRunSource.WORKFLOW -> "工作流"
        TaskRunSource.CONTINUE -> "继续任务"
    }
    val safeShot = RunHistoryCodec.sanitizeScreenshotName(run.screenshotFile)
    val shotFile = safeShot?.let { File(screenshotDirectory, it) }
    val shot = shotFile?.takeIf { it.isFile }
    val hasShot = shot != null
    val started = dateFormat.format(Date(run.startedAt))
    val finished = run.finishedAt?.let { dateFormat.format(Date(it)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(18.dp), elevation = 2.dp)
            .clickable(onClick = onToggle)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 8.dp)
            .testTag("run-history-card"),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        run.title,
                        style = PilotType.CardTitleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        translate = false,
                    )
                    Spacer(Modifier.width(6.dp))
                    PilotTag(
                        statusLabel,
                        tagBackground,
                        tagForeground,
                        fontSize = 9.sp,
                        verticalPadding = 3.dp,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    "$started · ${pilotString(sourceLabel)} · ${run.vmId ?: pilotString("未知手机")}",
                    style = PilotType.Micro,
                    color = PilotColors.Muted,
                    translate = false,
                )
                Text(
                    "共 ${run.actionCount} 个动作" +
                        if (hasShot) " · 含失败截图" else "",
                    style = PilotType.Micro,
                    color = PilotColors.InkSoft,
                )
                Spacer(Modifier.height(4.dp))
                val preview = run.error?.takeIf { it.isNotBlank() } ?: run.summary
                if (preview.isNotBlank()) {
                    Text(
                        preview,
                        style = PilotType.BodySmall,
                        color = if (run.error != null) PilotColors.Coral else PilotColors.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        translate = run.error != null,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            RoundIconButton(
                icon = PilotIcons.Delete,
                contentDescription = pilotString("删除记录"),
                onClick = onDelete,
                size = 30.dp,
                iconSize = 15.dp,
                tint = PilotColors.Muted,
                background = Color(0xFFF0F4F2),
                modifier = Modifier.testTag("run-delete"),
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (expanded) "收起" else "详情",
                style = PilotType.Micro,
                color = PilotColors.PrimaryDeep,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
        }
        if (expanded) {
            Spacer(Modifier.height(7.dp))
            PilotDivider()
            Spacer(Modifier.height(8.dp))
            RunDetailField("任务指令", run.prompt.ifBlank { "—" })
            if (run.summary.isNotBlank() && run.summary != run.error) {
                RunDetailField("结果摘要", run.summary, valueColor = PilotColors.Muted)
            }
            run.modelLabel?.let { RunDetailField("使用模型", it) }
            RunDetailField("目标虚拟手机", run.vmId ?: "—")
            if (finished != null) RunDetailField("结束时间", finished)
            run.error?.let {
                RunDetailField("错误信息", it, valueColor = PilotColors.Coral, translateValue = true)
            }
            val showShotSection = hasShot || run.status == TaskRunStatus.FAILED ||
                run.status == TaskRunStatus.INTERRUPTED
            if (showShotSection) {
                Spacer(Modifier.height(2.dp))
                Text("失败截图", style = PilotType.Micro, color = PilotColors.Muted)
                Spacer(Modifier.height(5.dp))
                if (shot != null) {
                    RunScreenshotThumbnail(shot, onZoom = { onZoom(shot) })
                    Spacer(Modifier.height(3.dp))
                    Text("点击查看大图", style = PilotType.Micro, color = PilotColors.InkSoft)
                } else {
                    Text(
                        "这次没有可用的失败截图。",
                        style = PilotType.BodySmall,
                        color = PilotColors.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun RunDetailField(
    label: String,
    value: String,
    valueColor: Color = PilotColors.InkSoft,
    translateValue: Boolean = false,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Text(label, style = PilotType.Micro, color = PilotColors.Muted)
        Spacer(Modifier.height(1.dp))
        Text(
            value,
            style = PilotType.BodySmall,
            color = valueColor,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            translate = translateValue,
        )
    }
}

private sealed interface ShotState {
    data object Loading : ShotState
    data class Ready(val image: ImageBitmap) : ShotState
    data object Missing : ShotState
}

private fun decodeRunScreenshot(file: File, sampleSize: Int): ShotState {
    if (!file.isFile) return ShotState.Missing
    return try {
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return ShotState.Missing
        ShotState.Ready(bitmap.asImageBitmap())
    } catch (_: Throwable) {
        ShotState.Missing
    }
}

@Composable
private fun RunScreenshotThumbnail(file: File, onZoom: () -> Unit) {
    val state by produceState<ShotState>(ShotState.Loading, file.path, file.lastModified()) {
        value = withContext(Dispatchers.IO) { decodeRunScreenshot(file, sampleSize = 2) }
    }
    when (val shot = state) {
        is ShotState.Ready -> {
            Image(
                bitmap = shot.image,
                contentDescription = pilotString("失败截图"),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF101613))
                    .clickable(onClick = onZoom)
                    .testTag("run-screenshot"),
            )
        }
        ShotState.Loading -> Text("正在读取截图…", style = PilotType.Micro, color = PilotColors.Muted)
        ShotState.Missing -> Text("截图无法读取。", style = PilotType.BodySmall, color = PilotColors.Muted)
    }
}

@Composable
private fun RunScreenshotDialog(file: File, onDismiss: () -> Unit) {
    val state by produceState<ShotState>(ShotState.Loading, file.path, file.lastModified()) {
        value = withContext(Dispatchers.IO) { decodeRunScreenshot(file, sampleSize = 1) }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF0000000))
                .clickable(onClick = onDismiss)
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (val shot = state) {
                is ShotState.Ready -> Image(
                    bitmap = shot.image,
                    contentDescription = pilotString("失败截图"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp),
                )
                ShotState.Loading -> Text("正在读取截图…", color = Color.White, style = PilotType.BodySmall)
                ShotState.Missing -> Text("截图无法读取。", color = Color.White, style = PilotType.BodySmall)
            }
        }
    }
}
