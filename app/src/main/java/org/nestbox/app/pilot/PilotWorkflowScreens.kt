// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.DisplayActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PilotWorkflowsScreen(
    state: PilotAppState,
    targetVmId: String?,
    targetVmName: String?,
    targetVmRunning: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var expandedId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<TaskWorkflow?>(null) }
    var deleteTarget by remember { mutableStateOf<TaskWorkflow?>(null) }

    val startRecording: () -> Unit = {
        val error = when {
            state.chatSending -> "上一条消息还在回复中，请稍候。"
            state.workflowRunning -> "已有工作流正在运行，请稍候。"
            targetVmId.isNullOrBlank() -> "请先选择一台虚拟手机。"
            !targetVmRunning -> "请先启动目标虚拟手机，再录制工作流。"
            else -> null
        }
        if (error != null) {
            showPilotToast(context, error)
        } else {
            context.startActivity(DisplayActivity.recordingIntent(context, targetVmId!!))
        }
    }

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
                Text("操作工作流", style = PilotType.CardTitle)
                Text("${state.workflows.size} 个工作流", style = PilotType.Micro)
            }
            TextButton(onClick = startRecording) {
                Text("录制操作", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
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
                "先让虚拟手机回到主屏幕，再在屏幕上点击、长按或滑动。保存后可按相同步骤回放，不需要模型。",
                style = PilotType.BodySmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("目标虚拟手机", style = PilotType.Micro, color = PilotColors.Muted)
                Spacer(Modifier.width(6.dp))
                Text(
                    targetVmName ?: targetVmId ?: pilotString("未选择"),
                    style = PilotType.Micro,
                    color = PilotColors.InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
                Spacer(Modifier.width(6.dp))
                if (targetVmId != null) {
                    PilotTag(
                        if (targetVmRunning) "运行中" else "未运行",
                        if (targetVmRunning) PilotColors.MintSoft else Color(0xFFF0F4F2),
                        if (targetVmRunning) PilotColors.PrimaryDeep else PilotColors.Muted,
                        fontSize = 9.sp,
                        verticalPadding = 2.dp,
                    )
                }
            }
            if (state.workflowRunning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pilotCard(
                            RoundedCornerShape(18.dp),
                            background = PilotColors.MintSoft,
                            borderColor = Color(0xFFD5EEE4),
                            elevation = 0.dp,
                        )
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("正在运行工作流", style = PilotType.CardTitleSmall)
                            Text(
                                state.workflowRunName.orEmpty(),
                                style = PilotType.BodySmall,
                                color = PilotColors.PrimaryDeep,
                                translate = false,
                            )
                            Text(
                                state.workflowRunProgress ?: "准备运行…",
                                style = PilotType.Micro,
                                color = PilotColors.InkSoft,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                translate = false,
                            )
                        }
                        TextButton(onClick = { state.cancelWorkflowRun() }) {
                            Text("停止", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (state.workflows.isEmpty()) {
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
                    Text("还没有工作流", style = PilotType.CardTitle)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "录制一次在虚拟手机上的点击、滑动或按键，保存后即可反复回放。",
                        style = PilotType.BodySmall,
                        color = PilotColors.Muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = startRecording) {
                        Text("录制操作", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                state.workflows.forEach { workflow ->
                    WorkflowCard(
                        workflow = workflow,
                        expanded = expandedId == workflow.id,
                        onToggle = { expandedId = if (expandedId == workflow.id) null else workflow.id },
                        onRun = {
                            val error = state.runWorkflow(workflow.id, targetVmId)
                            showPilotToast(context, error ?: "开始运行工作流")
                        },
                        onRename = { renameTarget = workflow },
                        onDelete = { deleteTarget = workflow },
                    )
                }
            }
        }
    }

    renameTarget?.let { workflow ->
        var name by remember(workflow.id) { mutableStateOf(workflow.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = PilotColors.Surface,
            title = { Text("重命名工作流", style = PilotType.CardTitle) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("工作流名称") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val error = state.renameWorkflow(workflow.id, name)
                        if (error == null) {
                            showPilotToast(context, "已重命名工作流")
                            renameTarget = null
                        } else {
                            showPilotToast(context, error)
                        }
                    },
                ) { Text("保存", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消", color = PilotColors.Muted) }
            },
        )
    }
    deleteTarget?.let { workflow ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = PilotColors.Surface,
            title = { Text("删除这个工作流？", style = PilotType.CardTitle) },
            text = { Text("删除后无法恢复，但不会影响已保存的运行记录。", style = PilotType.BodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val removed = state.deleteWorkflow(workflow.id)
                        deleteTarget = null
                        showPilotToast(context, if (removed) "已删除工作流" else "工作流正在运行，无法删除。")
                    },
                ) { Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", color = PilotColors.Muted) }
            },
        )
    }
}

@Composable
private fun WorkflowCard(
    workflow: TaskWorkflow,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRun: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val date = dateFormat.format(Date(workflow.updatedAt.takeIf { it > 0L } ?: workflow.createdAt))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(18.dp), elevation = 2.dp)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 4.dp)
            .testTag("workflow-card"),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        workflow.name,
                        style = PilotType.CardTitleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        translate = false,
                    )
                    Spacer(Modifier.width(6.dp))
                    PilotTag(
                        if (workflow.source == TaskWorkflow.SOURCE_AGENT) "AI 录制" else "手动录制",
                        PilotColors.MintSoft,
                        PilotColors.PrimaryDeep,
                        fontSize = 9.sp,
                        verticalPadding = 3.dp,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(date, style = PilotType.Micro, color = PilotColors.Muted, translate = false)
                    Spacer(Modifier.width(6.dp))
                    Text("·", style = PilotType.Micro, color = PilotColors.Muted)
                    Spacer(Modifier.width(6.dp))
                    Text("共 ${workflow.steps.size} 个操作步骤", style = PilotType.Micro, color = PilotColors.InkSoft)
                }
            }
            Spacer(Modifier.width(4.dp))
            RoundIconButton(
                icon = PilotIcons.Delete,
                contentDescription = pilotString("删除工作流"),
                onClick = onDelete,
                size = 30.dp,
                iconSize = 15.dp,
                tint = PilotColors.Muted,
                background = Color(0xFFF0F4F2),
                modifier = Modifier.testTag("workflow-delete"),
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onRun) {
                Text("运行", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onRename) {
                Text("重命名", color = PilotColors.InkSoft)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onToggle) {
                Text(
                    if (expanded) "收起步骤" else "查看步骤",
                    color = PilotColors.Muted,
                    fontSize = 11.sp,
                )
            }
        }
        if (expanded) {
            PilotDivider()
            Spacer(Modifier.height(6.dp))
            workflow.steps.take(24).forEachIndexed { index, step ->
                Text(
                    "${index + 1}. ${WorkflowCodec.stepLabel(step)}",
                    style = PilotType.Micro,
                    color = PilotColors.InkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
            if (workflow.steps.size > 24) {
                Text(
                    "… +${workflow.steps.size - 24}",
                    style = PilotType.Micro,
                    color = PilotColors.Muted,
                    translate = false,
                )
            }
            Spacer(Modifier.height(5.dp))
        }
    }
}
