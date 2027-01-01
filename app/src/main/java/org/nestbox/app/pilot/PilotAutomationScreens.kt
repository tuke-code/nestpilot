// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.Library
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun PilotTemplatesScreen(
    state: PilotAppState,
    containers: List<Library.Container>,
    defaultTargetId: String?,
    onBack: () -> Unit,
    onUsePrompt: (String) -> Unit,
) {
    val context = LocalContext.current
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<TaskTemplate?>(null) }
    var scheduleTemplate by remember { mutableStateOf<TaskTemplate?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        AutomationTopBar(
            title = "任务模板",
            subtitle = "${state.taskTemplates.size} 个已保存",
            onBack = onBack,
            actionLabel = "新建",
            onAction = { showEditor = true },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "把常用指令保存下来，可以在对话里一键填入，也可以定时交给虚拟手机执行。",
                style = PilotType.BodySmall,
            )
            if (state.taskTemplates.isEmpty()) {
                EmptyAutomationCard(
                    title = "还没有任务模板",
                    detail = "例如保存「打开设置，查看电池电量并告诉我结果」，之后就能反复使用。",
                    action = "新建模板",
                    onAction = { showEditor = true },
                )
            } else {
                state.taskTemplates.sortedByDescending { it.createdAt }.forEach { template ->
                    TemplateCard(
                        template = template,
                        onUse = { onUsePrompt(template.prompt) },
                        onSchedule = { scheduleTemplate = template },
                        onDelete = { deleteTarget = template },
                    )
                }
            }
        }
    }

    if (showEditor) {
        TemplateEditorDialog(
            state = state,
            onSaved = { showEditor = false },
            onDismiss = { showEditor = false },
        )
    }
    deleteTarget?.let { template ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = PilotColors.Surface,
            title = { Text("删除这个模板？", style = PilotType.CardTitle) },
            text = { Text("已创建的定时任务会保留自己的指令副本，不受影响。", style = PilotType.BodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        if (state.deleteTaskTemplate(template.id)) {
                            showPilotToast(context, "已删除任务模板")
                        }
                    },
                ) { Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", color = PilotColors.Muted) }
            },
        )
    }
    scheduleTemplate?.let { template ->
        ScheduleEditorDialog(
            state = state,
            template = template,
            containers = containers,
            defaultTargetId = defaultTargetId,
            onDismiss = { scheduleTemplate = null },
        )
    }
}

@Composable
private fun TemplateCard(
    template: TaskTemplate,
    onUse: () -> Unit,
    onSchedule: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(18.dp), elevation = 2.dp)
            .padding(start = 14.dp, end = 8.dp, top = 13.dp, bottom = 4.dp)
            .testTag("template-card"),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 1.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(PilotColors.MintSoft)
                    .padding(8.dp),
            ) {
                PIcon(PilotIcons.File, 17.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Text(
                    template.name,
                    style = PilotType.CardTitleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    template.prompt,
                    style = PilotType.BodySmall,
                    color = PilotColors.Muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onUse) {
                Text("填入对话", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onSchedule) {
                Text("定时运行", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            RoundIconButton(
                icon = PilotIcons.Delete,
                contentDescription = "删除模板：${template.name}",
                onClick = onDelete,
                size = 30.dp,
                iconSize = 16.dp,
                tint = PilotColors.Muted,
                background = Color(0xFFF0F4F2),
                modifier = Modifier.testTag("template-delete"),
            )
            Spacer(Modifier.width(5.dp))
        }
    }
}

@Composable
fun PilotSchedulesScreen(
    state: PilotAppState,
    containers: List<Library.Container>,
    defaultTargetId: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var showTemplatePicker by remember { mutableStateOf(false) }
    var schedulingTemplate by remember { mutableStateOf<TaskTemplate?>(null) }
    var deleteTarget by remember { mutableStateOf<ScheduledTask?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        AutomationTopBar(
            title = "定时任务",
            subtitle = "${state.scheduledTasks.size} 个已设置",
            onBack = onBack,
            actionLabel = "新建",
            onAction = {
                if (state.taskTemplates.isEmpty()) {
                    showPilotToast(context, "请先在「任务模板」中保存一个模板。")
                } else {
                    showTemplatePicker = true
                }
            },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "到点后会自动回到对话、启动所选虚拟手机，再运行模板。若当前回复还没结束，会等它结束后再执行。精确闹钟权限未开启时，系统可能延后几分钟。",
                style = PilotType.BodySmall,
            )
            if (!ScheduleAlarms.canScheduleExact(context)) {
                Text(
                    "精确闹钟尚未允许。",
                    style = PilotType.Micro,
                    color = PilotColors.Amber,
                )
            }
            if (state.scheduledTasks.isEmpty()) {
                EmptyAutomationCard(
                    title = "还没有定时任务",
                    detail = "从一个任务模板创建：选择虚拟手机、时间，以及只运行一次或每天运行。",
                    action = if (state.taskTemplates.isEmpty()) null else "新建定时任务",
                    onAction = { showTemplatePicker = true },
                )
            } else {
                state.scheduledTasks.sortedByDescending { it.createdAt }.forEach { task ->
                    ScheduleCard(
                        task = task,
                        containers = containers,
                        onToggle = { enabled ->
                            state.setScheduledTaskEnabled(task.id, enabled)?.let { showPilotToast(context, it) }
                        },
                        onDelete = { deleteTarget = task },
                    )
                }
            }
        }
    }

    if (showTemplatePicker) {
        AlertDialog(
            onDismissRequest = { showTemplatePicker = false },
            containerColor = PilotColors.Surface,
            title = { Text("选择任务模板", style = PilotType.CardTitle) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.taskTemplates.sortedByDescending { it.createdAt }.forEach { template ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showTemplatePicker = false
                                    schedulingTemplate = template
                                }
                                .padding(vertical = 9.dp),
                        ) {
                            Text(
                                template.name,
                                style = PilotType.CardTitleSmall,
                                translate = false,
                            )
                            Text(
                                template.prompt,
                                style = PilotType.Micro,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                translate = false,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTemplatePicker = false }) {
                    Text("取消", color = PilotColors.Muted)
                }
            },
        )
    }
    schedulingTemplate?.let { template ->
        ScheduleEditorDialog(
            state = state,
            template = template,
            containers = containers,
            defaultTargetId = defaultTargetId,
            onDismiss = { schedulingTemplate = null },
        )
    }
    deleteTarget?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = PilotColors.Surface,
            title = { Text("删除这个定时任务？", style = PilotType.CardTitle) },
            text = { Text("任务模板本身会保留。", style = PilotType.BodySmall) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        if (state.deleteScheduledTask(task.id)) {
                            showPilotToast(context, "已删除定时任务")
                        }
                    },
                ) { Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消", color = PilotColors.Muted)
                }
            },
        )
    }
}

@Composable
private fun ScheduleCard(
    task: ScheduledTask,
    containers: List<Library.Container>,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val vm = containers.firstOrNull { it.id == task.targetVmId }
    val clock = String.format(Locale.US, "%02d:%02d", task.hour, task.minute)
    val timeFormat = remember { SimpleDateFormat("M月d日 HH:mm", Locale.CHINA) }
    val now = System.currentTimeMillis()
    val status = when {
        !task.enabled && task.isDaily -> "已关闭"
        !task.enabled && task.lastRunAt != null -> "已完成"
        !task.enabled -> "已关闭"
        task.isDaily -> "下次运行：${timeFormat.format(Date(ScheduledTask.nextScheduledRun(task.hour, task.minute, now)))}"
        task.nextRunAt > now -> "运行时间：${timeFormat.format(Date(task.nextRunAt))}"
        else -> "已到时间，等待执行"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(18.dp), elevation = 2.dp)
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)
            .testTag("schedule-card"),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f).padding(top = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        task.title,
                        style = PilotType.CardTitleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        translate = false,
                    )
                    if (!task.enabled) {
                        Spacer(Modifier.width(6.dp))
                        PilotTag(
                            if (!task.isDaily && task.lastRunAt != null) "已完成" else "已关闭",
                            Color(0xFFF0F4F2),
                            PilotColors.Muted,
                            fontSize = 9.sp,
                            verticalPadding = 3.dp,
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    task.prompt,
                    style = PilotType.BodySmall,
                    color = PilotColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    (if (task.isDaily) "每天 $clock" else "仅一次 $clock") +
                        if (task.lastRunAt != null) " · 上次运行 ${timeFormat.format(Date(task.lastRunAt))}" else "",
                    style = PilotType.Micro,
                    color = PilotColors.InkSoft,
                    translate = false,
                )
                Text(
                    status,
                    style = PilotType.Micro,
                    color = if (task.enabled) PilotColors.PrimaryDeep else PilotColors.Muted,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "虚拟手机：${vm?.name?.ifBlank { "未命名虚拟手机" } ?: "已删除的虚拟手机"}",
                    style = PilotType.Micro,
                    color = if (vm == null) PilotColors.Coral else PilotColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
            }
            Switch(
                checked = task.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .testTag("schedule-switch"),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            RoundIconButton(
                icon = PilotIcons.Delete,
                contentDescription = "删除定时任务：${task.title}",
                onClick = onDelete,
                size = 30.dp,
                iconSize = 16.dp,
                tint = PilotColors.Muted,
                background = Color(0xFFF0F4F2),
                modifier = Modifier.testTag("schedule-delete"),
            )
            Spacer(Modifier.width(5.dp))
        }
    }
}

@Composable
private fun EmptyAutomationCard(
    title: String,
    detail: String,
    action: String?,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .pilotCard(RoundedCornerShape(18.dp), background = PilotColors.MintSoft, borderColor = Color(0xFFD5EEE4), elevation = 0.dp)
            .padding(16.dp),
    ) {
        Text(title, style = PilotType.CardTitle)
        Spacer(Modifier.height(5.dp))
        Text(detail, style = PilotType.BodySmall, color = PilotColors.Muted)
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onAction) {
                Text(action, color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AutomationTopBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
) {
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
            Text(title, style = PilotType.CardTitle)
            Text(subtitle, style = PilotType.Micro)
        }
        TextButton(onClick = onAction) {
            Text(actionLabel, color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
        }
    }
}

/** Creates or edits nothing: templates are immutable once saved; this creates one. */
@Composable
internal fun TemplateEditorDialog(
    state: PilotAppState,
    initialName: String = "",
    initialPrompt: String = "",
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(AutomationCodec.normalizeName(initialName)) }
    var prompt by remember { mutableStateOf(initialPrompt.take(AutomationCodec.MAX_TEMPLATE_PROMPT)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PilotColors.Surface,
        title = { Text("保存任务模板", style = PilotType.CardTitle) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(AutomationCodec.MAX_TEMPLATE_NAME) },
                    label = { Text("模板名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("template-name"),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it.take(AutomationCodec.MAX_TEMPLATE_PROMPT) },
                    label = { Text("给 AI 的指令") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().testTag("template-prompt"),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && prompt.isNotBlank(),
                onClick = {
                    val error = state.saveTaskTemplate(name, prompt)
                    if (error != null) {
                        showPilotToast(context, error)
                    } else {
                        showPilotToast(context, "已保存任务模板")
                        onSaved()
                    }
                },
            ) { Text("保存", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = PilotColors.Muted) }
        },
    )
}

@Composable
internal fun ScheduleEditorDialog(
    state: PilotAppState,
    template: TaskTemplate,
    containers: List<Library.Container>,
    defaultTargetId: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val initial = remember {
        Calendar.getInstance().apply { add(Calendar.MINUTE, 5) }
    }
    var hour by remember { mutableIntStateOf(initial.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(initial.get(Calendar.MINUTE)) }
    var repeat by remember { mutableStateOf(ScheduledTask.REPEAT_ONCE) }
    var targetVmId by remember {
        mutableStateOf(
            defaultTargetId?.takeIf { id -> containers.any { it.id == id } }
                ?: containers.firstOrNull()?.id,
        )
    }
    val clock = String.format(Locale.US, "%02d:%02d", hour, minute)
    val nextRun = ScheduledTask.nextScheduledRun(hour, minute, System.currentTimeMillis())
    val nextFormat = remember { SimpleDateFormat("M月d日 HH:mm", Locale.CHINA) }
    val canExact = ScheduleAlarms.canScheduleExact(context)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PilotColors.Surface,
        title = { Text("新建定时任务", style = PilotType.CardTitle) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text("任务模板", style = PilotType.Label)
                Text(template.name, style = PilotType.CardTitleSmall, translate = false)
                Text(
                    template.prompt,
                    style = PilotType.Micro,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    translate = false,
                )
                Spacer(Modifier.height(10.dp))
                Text("运行时间", style = PilotType.Label)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PilotColors.MintSoft)
                        .clickable {
                            TimePickerDialog(
                                context,
                                { _, pickedHour, pickedMinute ->
                                    hour = pickedHour
                                    minute = pickedMinute
                                },
                                hour,
                                minute,
                                true,
                            ).show()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("schedule-time"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PIcon(PilotIcons.Clock, 16.dp, PilotColors.Primary)
                    Spacer(Modifier.width(6.dp))
                    Text(clock, color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold, translate = false)
                }
                Spacer(Modifier.height(10.dp))
                Text("运行频率", style = PilotType.Label)
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RepeatPill("仅一次", repeat == ScheduledTask.REPEAT_ONCE) {
                        repeat = ScheduledTask.REPEAT_ONCE
                    }
                    RepeatPill("每天", repeat == ScheduledTask.REPEAT_DAILY) {
                        repeat = ScheduledTask.REPEAT_DAILY
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    (if (repeat == ScheduledTask.REPEAT_DAILY) "每天 $clock" else "下次运行：${nextFormat.format(Date(nextRun))}"),
                    style = PilotType.Micro,
                    color = PilotColors.Muted,
                    translate = false,
                )
                Spacer(Modifier.height(10.dp))
                Text("执行设备", style = PilotType.Label)
                if (containers.isEmpty()) {
                    Text(
                        "还没有虚拟手机，请先到「虚拟手机」创建一台。",
                        style = PilotType.BodySmall,
                        color = PilotColors.Coral,
                    )
                } else {
                    containers.forEach { container ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { targetVmId = container.id }
                                .padding(vertical = 2.dp)
                                .testTag("schedule-vm-${container.id}"),
                        ) {
                            RadioButton(
                                selected = targetVmId == container.id,
                                onClick = { targetVmId = container.id },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    container.name.ifBlank { "未命名虚拟手机" },
                                    style = PilotType.BodySmall,
                                    translate = false,
                                )
                                Text(
                                    "${androidLabel(container.androidApi)} · ${container.screen.width}×${container.screen.height}",
                                    style = PilotType.Micro,
                                )
                            }
                        }
                    }
                }
                if (!canExact) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "未允许精确闹钟：系统仍会执行，但可能延后几分钟。",
                        style = PilotType.Micro,
                        color = PilotColors.Amber,
                    )
                    TextButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                } catch (_: Exception) {
                                    showPilotToast(context, "无法打开精确闹钟设置")
                                }
                            }
                        },
                        modifier = Modifier.testTag("schedule-exact-alarm"),
                    ) {
                        Text("允许精确闹钟", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = targetVmId != null && containers.isNotEmpty(),
                onClick = {
                    val target = targetVmId ?: return@TextButton
                    val error = state.scheduleTask(template, target, hour, minute, repeat)
                    if (error != null) {
                        showPilotToast(context, error)
                    } else {
                        showPilotToast(
                            context,
                            if (repeat == ScheduledTask.REPEAT_DAILY) "已设置每天 $clock 运行" else "已设置定时任务",
                        )
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("schedule-save"),
            ) { Text("创建", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = PilotColors.Muted) }
        },
    )
}

@Composable
private fun RepeatPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) PilotColors.Mint else Color(0xFFF0F4F2))
            .border(1.dp, if (selected) Color(0xFFCDE8DD) else Color.Transparent, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) PilotColors.PrimaryDeep else PilotColors.InkSoft,
        )
    }
}
