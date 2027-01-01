// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Virtual-phone and ROM management for NestPilot, wired to the inherited
// Nestbox runtime (Library, VmClient). Creating or booting a virtual phone is
// done by the Nestbox VmService; this file only provides the UI.
package org.nestbox.app.pilot

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.Library
import org.nestbox.app.DeviceProfiles
import org.nestbox.app.R
import org.nestbox.app.VmClient
import org.nestbox.app.VmJobs
import org.nestbox.app.VmSlots
import org.nestbox.app.VmState
import org.nestbox.app.VmStateMachine
import java.util.Locale

private data class OfficialRom(val assetId: String, val title: String, val badge: String)

private val officialRoms = listOf(
    OfficialRom("nbox-14-arm64", "Android 14", "14"),
    OfficialRom("nbox-13-arm64", "Android 13", "13"),
    OfficialRom("nbox-12-arm64", "Android 12", "12"),
    OfficialRom("nbox-11-arm64", "Android 11", "11"),
    OfficialRom("nbox-9-arm64", "Android 9", "9"),
    OfficialRom("nbox-7-1-arm64", "Android 7.1", "7.1"),
    OfficialRom("nbox-5-1-arm64", "Android 5.1", "5.1"),
    OfficialRom("nbox-4-4-arm", "Android 4.4", "4.4"),
)

private fun officialRomUrl(assetId: String): String =
    "https://github.com/BrainCluster/nestbox/releases/latest/download/$assetId.nbrom"

internal fun vmStateOf(statuses: List<VmStateMachine.Status>, id: String): Int =
    statuses.firstOrNull { it.containerId == id }?.state ?: VmState.STOPPED

internal fun vmStateText(state: Int): String = when (state) {
    VmState.RUNNING -> "运行中"
    VmState.STARTING -> "启动中"
    VmState.STOPPING -> "停止中"
    else -> "已停止"
}

internal fun androidLabel(api: Int): String {
    val version = Library.androidVersion(api)
    return if (version != null) "Android $version" else "Android 版本未知"
}

private fun romSize(bytes: Long): String = when {
    bytes >= (1L shl 30) -> String.format(Locale.US, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= (1L shl 20) -> "${bytes shr 20} MB"
    else -> "${(bytes shr 10).coerceAtLeast(1)} KB"
}

@Composable
private fun VmTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(PilotIcons.ChevronLeft, "返回", onBack)
        Text(
            title,
            style = PilotType.PageTitle,
            modifier = Modifier.padding(start = 4.dp).weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) trailing()
    }
}

@Composable
private fun VmStatusPill(state: Int) {
    val (label, fg, bg) = when (state) {
        VmState.RUNNING -> Triple("运行中", Color(0xFF0B6453), PilotColors.Mint)
        VmState.STARTING -> Triple("启动中", Color(0xFF8E6A28), PilotColors.AmberSoft)
        VmState.STOPPING -> Triple("停止中", Color(0xFF7C9085), Color(0xFFF1F4F2))
        else -> Triple("已停止", Color(0xFF7C9085), Color(0xFFF1F4F2))
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state == VmState.RUNNING) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF1DA987)))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

private fun jobLabel(kind: Int): String = when (kind) {
    VmJobs.IMPORT_ROM -> "正在导入 ROM…"
    VmJobs.CREATE_CONTAINER -> "正在创建虚拟手机…"
    VmJobs.DELETE_CONTAINER -> "正在删除虚拟手机…"
    VmJobs.DELETE_ROM -> "正在删除 ROM…"
    else -> "正在处理…"
}

/** Turns raw job failures (which can come from a native program or the OS) into readable text. */
private fun friendlyJobError(message: String?): String {
    val raw = message?.trim().orEmpty()
    return when {
        raw.isEmpty() -> "操作没有完成，请稍后再试。"
        raw.contains("timeout", ignoreCase = true) ->
            "下载超时了：请检查网络后重试，或在有 Wi-Fi 时从文件导入 ROM。"
        raw.contains("libnb_", ignoreCase = true) ||
            (raw.contains("No such file or directory", ignoreCase = true) && raw.contains("/lib/", ignoreCase = true)) ->
            "虚拟手机原生运行时库没有打包进 APK。请用 `python tools/nb.py build` 重新构建完整版本。"
        raw.contains("Permission denied", ignoreCase = true) -> "没有权限执行这个操作。"
        raw.contains("No such file or directory", ignoreCase = true) ->
            "找不到需要的数据，可能已被删除或尚未准备完成。"
        else -> raw
    }
}

/** A compact progress / result banner for a Nestbox long job. */
@Composable
private fun PilotJobBanner(job: VmClient.Job) {
    when (job.state) {
        VmJobs.RUNNING -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .pilotCard(RoundedCornerShape(18.dp), borderColor = Color(0xFFD4EBE0), elevation = 1.dp)
                    .padding(horizontal = 13.dp, vertical = 11.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(13.dp), color = PilotColors.Primary, strokeWidth = 1.8.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(jobLabel(job.kind), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PilotColors.InkSoft, modifier = Modifier.weight(1f))
                    if (job.total > 0) {
                        Text("${(100L * job.done / job.total).coerceIn(0L, 100L)}%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PilotColors.Primary)
                    }
                }
                if (job.total > 0) {
                    Spacer(Modifier.height(7.dp))
                    PilotProgressBar(
                        progress = (job.done.toFloat() / job.total).coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth(),
                        height = 4.dp,
                    )
                }
            }
        }

        VmJobs.FAILED -> {
            Text(
                friendlyJobError(job.message),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(PilotColors.CoralSoft)
                    .border(1.dp, Color(0xFFF1D9D3), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                fontSize = 10.5.sp,
                lineHeight = 16.sp,
                color = PilotColors.Coral,
            )
        }

        VmJobs.NEEDS_CONFIRMATION -> {
            Text(
                job.message?.takeIf { it.isNotBlank() } ?: "这个操作需要确认后才能继续。",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(PilotColors.AmberSoft)
                    .border(1.dp, Color(0xFFF0DDBB), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                fontSize = 10.5.sp,
                lineHeight = 16.sp,
                color = Color(0xFF7A5A21),
            )
        }
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector?,
    text: String,
    onClick: () -> Unit,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) background else background.copy(alpha = 0.55f), shape)
            .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            PIcon(icon, 12.dp, if (enabled) foreground else foreground.copy(alpha = 0.55f))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) foreground else foreground.copy(alpha = 0.55f),
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Virtual phones
// ---------------------------------------------------------------------------

@Composable
fun PilotPhonesScreen(
    containers: List<Library.Container>,
    roms: List<Library.Rom>,
    statuses: List<VmStateMachine.Status>,
    job: VmClient.Job,
    createScreen: Library.Screen = Library.Screen.DEFAULT,
    hostScreen: Library.Screen? = null,
    onBack: () -> Unit,
    onOpenRoms: () -> Unit,
    onStart: (String) -> Unit,
    onStop: (String) -> Unit,
    onOpenDisplay: (String) -> Unit,
    onCreate: (romId: String, name: String) -> Unit,
    onDelete: (String) -> Unit,
    onHandToAi: (String) -> Unit,
    onSettings: (String) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Library.Container?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            VmTopBar(
                title = "虚拟手机",
                onBack = onBack,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(PilotColors.MintSoft)
                                .border(1.dp, Color(0xFFD3ECE0), RoundedCornerShape(50))
                                .clickable(onClick = onOpenRoms)
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PIcon(PilotIcons.Layers, 13.dp, PilotColors.PrimaryDeep)
                            Spacer(Modifier.width(4.dp))
                            Text("ROM 管理", fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
                        }
                        Spacer(Modifier.width(6.dp))
                        RoundIconButton(
                            icon = PilotIcons.Plus,
                            contentDescription = "创建虚拟手机",
                            onClick = { showCreate = true },
                            background = PilotColors.MintSoft,
                            borderColor = Color(0xFFD3ECE0),
                            tint = PilotColors.PrimaryDeep,
                        )
                    }
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                PilotJobBanner(job)
                VmSummaryCard(containers, roms, statuses)
                Spacer(Modifier.height(15.dp))
                PilotSectionHeader("虚拟手机", "${containers.size} 台")
                Spacer(Modifier.height(8.dp))
                if (containers.isEmpty()) {
                    VmEmptyCard(roms, onOpenRoms = onOpenRoms, onCreate = { showCreate = true })
                } else {
                    containers.forEach { container ->
                        VmCard(
                            container = container,
                            state = vmStateOf(statuses, container.id),
                            onStart = { onStart(container.id) },
                            onStop = { onStop(container.id) },
                            onOpen = { onOpenDisplay(container.id) },
                            onHandToAi = { onHandToAi(container.id) },
                            onDeleteClick = { deleteTarget = container },
                            onSettings = { onSettings(container.id) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "虚拟手机由机巧内置的运行时启动，最多同时运行 ${VmSlots.COUNT} 台。删除前需要先停止它。",
                    fontSize = 9.5.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF91A39A),
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                Spacer(Modifier.height(18.dp))
            }
        }

        if (showCreate) {
    CreateVmSheet(
        roms = roms,
        screen = createScreen,
        hostScreen = hostScreen,
        onDismiss = { showCreate = false },
                onOpenRoms = {
                    showCreate = false
                    onOpenRoms()
                },
                onCreate = { romId, name ->
                    showCreate = false
                    onCreate(romId, name)
                },
            )
        }

        deleteTarget?.let { container ->
            DeleteVmDialog(
                container = container,
                onDismiss = { deleteTarget = null },
                onConfirm = {
                    deleteTarget = null
                    onDelete(container.id)
                },
            )
        }
    }
}

@Composable
private fun VmSummaryCard(
    containers: List<Library.Container>,
    roms: List<Library.Rom>,
    statuses: List<VmStateMachine.Status>,
) {
    val running = containers.count { vmStateOf(statuses, it.id) == VmState.RUNNING }
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFFDDF3E9), Color(0xFFEDF8F2), Color(0xFFFFFFFF))))
            .border(1.dp, Color(0xFFD4EBE0), shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("你的虚拟手机", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PilotColors.Primary)
            Spacer(Modifier.height(3.dp))
            Text("${containers.size} 台已部署", fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "最多同时运行 ${VmSlots.COUNT} 台 · $running 台运行中 · ${roms.size} 个 ROM",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Color(0xFF70867B),
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.size(58.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(58.dp)) {
                val stroke = 5.dp.toPx()
                drawArc(
                    color = Color(0xFFDCEBE4),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (running > 0) {
                    drawArc(
                        color = PilotColors.Primary,
                        startAngle = -90f,
                        sweepAngle = 360f * (running.toFloat() / VmSlots.COUNT).coerceIn(0f, 1f),
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$running/${VmSlots.COUNT}", fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF15352A))
                Text("运行中", fontSize = 8.5.sp, lineHeight = 11.sp, color = Color(0xFF72877B))
            }
        }
    }
}

@Composable
private fun VmEmptyCard(roms: List<Library.Rom>, onOpenRoms: () -> Unit, onCreate: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(22.dp), borderColor = Color(0xFFDFECE5), elevation = 1.dp)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(PilotColors.MintSoft),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Phone, 21.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text("还没有虚拟手机", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                Text(if (roms.isEmpty()) "先准备一个 ROM，再创建虚拟手机" else "选一个 ROM，创建你的第一台虚拟手机", fontSize = 10.5.sp, color = PilotColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "虚拟手机是隔离运行的 Android 系统，拥有自己的应用和数据。创建后点「启动」，就可以交给 AI 或在对话里选择它。",
            fontSize = 12.sp,
            lineHeight = 19.sp,
            color = Color(0xFF536A5E),
        )
        Spacer(Modifier.height(13.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (roms.isEmpty()) {
                ActionPill(
                    icon = PilotIcons.Download,
                    text = "准备 ROM",
                    onClick = onOpenRoms,
                    background = PilotColors.Ink,
                    foreground = PilotColors.White,
                )
            } else {
                ActionPill(
                    icon = PilotIcons.Plus,
                    text = "创建虚拟手机",
                    onClick = onCreate,
                    background = PilotColors.Ink,
                    foreground = PilotColors.White,
                )
                ActionPill(
                    icon = PilotIcons.Layers,
                    text = "管理 ROM",
                    onClick = onOpenRoms,
                    background = PilotColors.MintSoft,
                    foreground = PilotColors.PrimaryDeep,
                    borderColor = Color(0xFFCDE9DE),
                )
            }
        }
    }
}

@Composable
private fun VmCard(
    container: Library.Container,
    state: Int,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpen: () -> Unit,
    onHandToAi: () -> Unit,
    onDeleteClick: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val running = state == VmState.RUNNING
    val starting = state == VmState.STARTING
    val stopping = state == VmState.STOPPING
    val busy = starting || stopping
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(shape, borderColor = Color(0xFFDEECE4), elevation = 2.dp)
            .padding(horizontal = 13.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PilotColors.MintSoft)
                    .border(1.dp, Color(0xFFD7EDE3), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Phone, 22.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    container.name.ifBlank { "未命名虚拟手机" },
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${androidLabel(container.androidApi)} · ${container.screen.width}×${container.screen.height} · " +
                        DeviceProfiles.label(container.settings.deviceProfile),
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF80938A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSettings)
                    .semantics { contentDescription = "虚拟手机设置" },
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Sliders, 18.dp, PilotColors.InkSoft)
            }
            Spacer(Modifier.width(6.dp))
            VmStatusPill(state)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                state == VmState.STOPPED -> ActionPill(
                    icon = PilotIcons.Play,
                    text = "启动",
                    onClick = onStart,
                    background = PilotColors.MintSoft,
                    foreground = PilotColors.PrimaryDeep,
                    borderColor = Color(0xFFCDE9DE),
                )
                state == VmState.RUNNING -> ActionPill(
                    icon = PilotIcons.Stop,
                    text = "停止",
                    onClick = onStop,
                    background = PilotColors.AmberSoft,
                    foreground = Color(0xFF8E6A28),
                    borderColor = Color(0xFFF0DDBB),
                )
                else -> Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFF1F4F2))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(11.dp), color = Color(0xFF7C9085), strokeWidth = 1.6.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(if (starting) "启动中…" else "停止中…", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF7C9085))
                }
            }
            Spacer(Modifier.width(7.dp))
            if (running) {
                ActionPill(
                    icon = PilotIcons.Eye,
                    text = "打开画面",
                    onClick = onOpen,
                    background = PilotColors.White,
                    foreground = PilotColors.InkSoft,
                    borderColor = PilotColors.Line,
                )
                Spacer(Modifier.width(7.dp))
            }
            ActionPill(
                icon = PilotIcons.Sparkle,
                text = "交给 AI",
                onClick = onHandToAi,
                background = PilotColors.MintSoft,
                foreground = PilotColors.PrimaryDeep,
                borderColor = Color(0xFFCDE9DE),
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = !busy, onClick = {
                        if (state == VmState.STOPPED) {
                            onDeleteClick()
                        } else {
                            showPilotToast(context, "请先停止虚拟手机再删除")
                        }
                    })
                    .padding(horizontal = 5.dp, vertical = 5.dp),
            ) {
                Text(
                    "删除",
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (state == VmState.STOPPED) PilotColors.Coral else PilotColors.Faint,
                )
            }
        }
    }
}

@Composable
private fun CreateVmSheet(
    roms: List<Library.Rom>,
    screen: Library.Screen = Library.Screen.DEFAULT,
    hostScreen: Library.Screen? = null,
    onDismiss: () -> Unit,
    onOpenRoms: () -> Unit,
    onCreate: (romId: String, name: String) -> Unit,
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    var selectedId by remember { mutableStateOf(roms.firstOrNull()?.id) }
    var name by remember { mutableStateOf(roms.firstOrNull()?.name ?: "") }
    val sheetInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x57101B16))
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(PilotColors.White)
                .clickable(interactionSource = sheetInteraction, indication = null) {}
                .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
        ) {
            Text("创建虚拟手机", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            Spacer(Modifier.height(5.dp))
            Text(
                if (roms.isEmpty()) "需要先安装一个系统镜像，才能创建虚拟手机。"
                else "选一个系统镜像，再给这台虚拟手机起个名字。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = Color(0xFF5B7167),
            )
            Spacer(Modifier.height(14.dp))
            if (roms.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF5F9F6))
                        .border(1.dp, Color(0xFFE3EEE7), RoundedCornerShape(16.dp))
                        .padding(13.dp),
                ) {
                    Text("还没有 ROM", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                    Spacer(Modifier.height(4.dp))
                    Text("到 ROM 管理导入 .nbrom 文件，或下载官方 ROM。安装完成后再回来创建虚拟手机。", fontSize = 11.sp, lineHeight = 17.sp, color = Color(0xFF657E71))
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PilotColors.Primary)
                        .clickable(onClick = onOpenRoms),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PIcon(PilotIcons.Layers, 15.dp, PilotColors.White)
                    Spacer(Modifier.width(6.dp))
                    Text("打开 ROM 管理", style = PilotType.Button.copy(fontSize = 13.sp))
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text("取消", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Muted)
                }
                return@Column
            }
            Text("系统镜像 ROM", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF354F43))
            Spacer(Modifier.height(7.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 214.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                roms.forEach { rom ->
                    val selected = selectedId == rom.id
                    val rowShape = RoundedCornerShape(15.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(rowShape)
                            .background(if (selected) PilotColors.MintSoft else Color(0xFFF7FAF8))
                            .border(1.dp, if (selected) Color(0xFFBDE5D4) else PilotColors.Line, rowShape)
                            .clickable {
                                selectedId = rom.id
                                name = rom.name
                            }
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) PilotColors.White else PilotColors.MintSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                Library.androidVersion(rom.androidApi) ?: "?",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PilotColors.PrimaryDeep,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rom.name, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${androidLabel(rom.androidApi)} · ${romSize(rom.bytes)} · ${if (rom.verified) "签名已验证" else "未签名"}",
                                fontSize = 9.5.sp,
                                lineHeight = 13.sp,
                                color = Color(0xFF7E9388),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, if (selected) PilotColors.Primary else Color(0xFFC8D8CF), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(PilotColors.Primary))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("名称", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF354F43), modifier = Modifier.padding(start = 2.dp, bottom = 5.dp))
            PilotInputField(
                value = name,
                onValueChange = { if (it.length <= 40) name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "例如：Android 13 · 主力",
                leading = PilotIcons.Edit,
            )
            ModelHelper(
                if (hostScreen != null && screen == hostScreen) {
                    stringResource(R.string.home_recommended_screen, screen.label)
                } else {
                    "${stringResource(R.string.home_screen_title)}: ${screen.label}"
                },
            )
            Spacer(Modifier.height(5.dp))
            ModelHelper("创建完成后可以再启动；最多同时运行 ${VmSlots.COUNT} 台虚拟手机。")
            Spacer(Modifier.height(13.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selectedId != null && name.isNotBlank()) PilotColors.Primary else Color(0xFFCFDAD4))
                    .clickable(enabled = selectedId != null && name.isNotBlank()) {
                        val romId = selectedId ?: return@clickable
                        onCreate(romId, name.trim())
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PIcon(PilotIcons.Plus, 16.dp, PilotColors.White)
                Spacer(Modifier.width(6.dp))
                Text("创建虚拟手机", style = PilotType.Button.copy(fontSize = 14.sp))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text("取消", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Muted)
            }
        }
    }
}

@Composable
private fun DeleteVmDialog(container: Library.Container, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x57101B16))
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(PilotColors.White)
                .clickable(interactionSource = cardInteraction, indication = null) {}
                .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(PilotColors.CoralSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(PilotIcons.Stop, 17.dp, PilotColors.Coral)
                }
                Spacer(Modifier.width(11.dp))
                Text("删除虚拟手机？", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            }
            Spacer(Modifier.height(11.dp))
            Text(
                "将删除「${container.name.ifBlank { "未命名虚拟手机" }}」的系统数据、应用和设置，无法恢复。",
                style = PilotType.Body,
            )
            Spacer(Modifier.height(15.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color(0xFFF4F8F5))
                        .border(1.dp, PilotColors.Line, RoundedCornerShape(15.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("取消", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.InkSoft)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(PilotColors.Coral)
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("删除", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.White)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// ROMs
// ---------------------------------------------------------------------------

@Composable
fun PilotRomsScreen(
    roms: List<Library.Rom>,
    job: VmClient.Job,
    onBack: () -> Unit,
    onImportFile: () -> Unit,
    onDownloadRom: (String) -> Unit,
    onDeleteRom: (String) -> Unit,
) {
    var deleteTarget by remember { mutableStateOf<Library.Rom?>(null) }
    val jobRunning = job.state == VmJobs.RUNNING

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            VmTopBar(
                title = "ROM 管理",
                onBack = onBack,
                trailing = {
                    RoundIconButton(
                        icon = PilotIcons.Plus,
                        contentDescription = "导入 ROM 文件",
                        onClick = onImportFile,
                        background = PilotColors.MintSoft,
                        borderColor = Color(0xFFD3ECE0),
                        tint = PilotColors.PrimaryDeep,
                    )
                },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                PilotJobBanner(job)
                val heroShape = RoundedCornerShape(22.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(heroShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFDDF3E9), Color(0xFFF0F9F5), Color(0xFFFFFFFF))))
                        .border(1.dp, Color(0xFFD4EBE0), heroShape)
                        .padding(15.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(PilotColors.White)
                                .border(1.dp, Color(0xFFD8EDE3), RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            PIcon(PilotIcons.Layers, 20.dp, PilotColors.Primary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("系统镜像 ROM", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                            Text("导入 .nbrom 文件后，就能用它创建虚拟手机", fontSize = 10.5.sp, color = Color(0xFF667D71))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    ActionPill(
                        icon = PilotIcons.Download,
                        text = "从手机文件导入 ROM",
                        onClick = onImportFile,
                        background = PilotColors.Ink,
                        foreground = PilotColors.White,
                    )
                }
                Spacer(Modifier.height(16.dp))
                PilotSectionHeader("已安装 ROM", "${roms.size} 个")
                Spacer(Modifier.height(8.dp))
                if (roms.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pilotCard(RoundedCornerShape(18.dp), borderColor = Color(0xFFE1ECE5), elevation = 1.dp)
                            .padding(14.dp),
                    ) {
                        Text("还没有安装 ROM", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "导入一个 .nbrom 文件，或者从下面的官方 ROM 列表下载一个。下载或导入完成后，它会出现在这里。",
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            color = Color(0xFF657E71),
                        )
                    }
                } else {
                    roms.forEach { rom ->
                        RomInstalledCard(rom = rom, onDelete = { deleteTarget = rom })
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                PilotSectionHeader("下载官方 ROM", "来自 BrainCluster/nestbox 发布页")
                Spacer(Modifier.height(8.dp))
                officialRoms.forEach { official ->
                    val installed = roms.any { it.id == official.assetId }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 7.dp)
                            .pilotCard(RoundedCornerShape(16.dp), borderColor = Color(0xFFDFEBE4), elevation = 1.dp)
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(PilotColors.MintSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(official.badge, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep, maxLines = 1)
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(official.title, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                            Text(official.assetId, fontSize = 9.5.sp, lineHeight = 13.sp, color = Color(0xFF80938A), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(6.dp))
                        if (installed) {
                            PilotTag("已安装", PilotColors.Mint, Color(0xFF0B6453), fontSize = 9.5.sp, verticalPadding = 4.dp)
                        } else {
                            ActionPill(
                                icon = PilotIcons.Download,
                                text = "下载",
                                onClick = { onDownloadRom(officialRomUrl(official.assetId)) },
                                background = PilotColors.MintSoft,
                                foreground = PilotColors.PrimaryDeep,
                                borderColor = Color(0xFFCDE9DE),
                                enabled = !jobRunning,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 2.dp)) {
                    PIcon(PilotIcons.Shield, 12.dp, Color(0xFF5B8B79))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "ROM 在手机上完成下载 / 导入，并由机巧的虚拟手机运行时解析与校验。官方 ROM 会验证签名；未签名的社区 ROM 当前不会自动导入。",
                        fontSize = 9.5.sp,
                        lineHeight = 14.5.sp,
                        color = Color(0xFF91A39A),
                    )
                }
                Spacer(Modifier.height(18.dp))
            }
        }

        deleteTarget?.let { rom ->
            DeleteRomDialog(
                rom = rom,
                onDismiss = { deleteTarget = null },
                onConfirm = {
                    deleteTarget = null
                    onDeleteRom(rom.id)
                },
            )
        }
    }
}

@Composable
private fun RomInstalledCard(rom: Library.Rom, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(18.dp), borderColor = Color(0xFFDFEBE4), elevation = 1.dp)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(PilotColors.MintSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                Library.androidVersion(rom.androidApi) ?: "?",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.PrimaryDeep,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                rom.name,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${androidLabel(rom.androidApi)} · ${romSize(rom.bytes)} · ${if (rom.verified) "签名已验证" else "未签名"}${rom.buildVersion?.let { " · $it" } ?: ""}",
                fontSize = 9.8.sp,
                lineHeight = 14.sp,
                color = Color(0xFF80938A),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onDelete)
                .padding(horizontal = 6.dp, vertical = 5.dp),
        ) {
            Text("删除", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Coral)
        }
    }
}

@Composable
private fun DeleteRomDialog(rom: Library.Rom, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x57101B16))
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(PilotColors.White)
                .clickable(interactionSource = cardInteraction, indication = null) {}
                .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(PilotColors.CoralSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(PilotIcons.Layers, 17.dp, PilotColors.Coral)
                }
                Spacer(Modifier.width(11.dp))
                Text("删除 ROM？", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            }
            Spacer(Modifier.height(11.dp))
            Text(
                "将删除系统镜像「${rom.name}」。之后需要重新导入或下载，才能再次创建这个 Android 版本的虚拟手机。已有虚拟手机的数据不受影响。",
                style = PilotType.Body,
            )
            Spacer(Modifier.height(15.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color(0xFFF4F8F5))
                        .border(1.dp, PilotColors.Line, RoundedCornerShape(15.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("取消", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.InkSoft)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(PilotColors.Coral)
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("删除", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.White)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Target virtual phone picker (from chat)
// ---------------------------------------------------------------------------

@Composable
fun PilotVmPickerSheet(
    containers: List<Library.Container>,
    statuses: List<VmStateMachine.Status>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onTogglePower: (String) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x57101B16))
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(PilotColors.White)
                .clickable(interactionSource = sheetInteraction, indication = null) {}
                .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(PilotColors.MintSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(PilotIcons.Phone, 17.dp, PilotColors.Primary)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("选择虚拟手机", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                    Text("任务会绑定到选中的这一台", fontSize = 10.5.sp, color = PilotColors.Muted)
                }
                RoundIconButton(
                    icon = PilotIcons.Close,
                    contentDescription = "关闭弹窗",
                    onClick = onDismiss,
                    size = 32.dp,
                    iconSize = 16.dp,
                    background = Color(0xFFF4F8F5),
                    tint = PilotColors.Muted,
                )
            }
            Spacer(Modifier.height(13.dp))
            if (containers.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFFF6FAF7))
                        .border(1.dp, PilotColors.Line, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                ) {
                    Text("还没有虚拟手机", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "需要先准备一个 ROM，创建并启动虚拟手机，然后才能把任务交给它。",
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = Color(0xFF657E71),
                    )
                }
                Spacer(Modifier.height(13.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(PilotColors.Ink)
                        .clickable(onClick = onManage),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("管理虚拟手机", style = PilotType.Button.copy(fontSize = 13.sp))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 330.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    containers.forEach { container ->
                        val state = vmStateOf(statuses, container.id)
                        val selected = container.id == selectedId
                        val rowShape = RoundedCornerShape(16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 7.dp)
                                .clip(rowShape)
                                .background(if (selected) PilotColors.MintSoft else Color(0xFFF8FAF8))
                                .border(1.dp, if (selected) Color(0xFFBDE5D4) else PilotColors.Line, rowShape)
                                .clickable { onSelect(container.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(PilotColors.White)
                                    .border(1.dp, Color(0xFFDCEBE3), RoundedCornerShape(11.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                PIcon(PilotIcons.Phone, 17.dp, PilotColors.Primary)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    container.name.ifBlank { "未命名虚拟手机" },
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PilotColors.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${androidLabel(container.androidApi)} · ${container.screen.width}×${container.screen.height}",
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    color = Color(0xFF80938A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(7.dp))
                            VmStatusPill(state)
                            Spacer(Modifier.width(5.dp))
                            VmPowerPill(
                                state = state,
                                onClick = { onTogglePower(container.id) },
                                showIcon = false,
                            )
                            Spacer(Modifier.width(7.dp))
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) PilotColors.Primary else Color.Transparent)
                                    .border(1.5.dp, if (selected) PilotColors.Primary else Color(0xFFC8D8CF), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) PIcon(PilotIcons.Check, 12.dp, PilotColors.White)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "进入对话时，选中的虚拟手机若未启动会自动启动；这里和对话页都可以直接开机或关机。",
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFF84968C),
                )
                Spacer(Modifier.height(9.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color(0xFFF4F8F5))
                        .border(1.dp, PilotColors.Line, RoundedCornerShape(15.dp))
                        .clickable(onClick = onManage)
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PIcon(PilotIcons.Layers, 14.dp, PilotColors.InkSoft)
                    Spacer(Modifier.width(6.dp))
                    Text("管理虚拟手机 / ROM", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PilotColors.InkSoft)
                }
            }
        }
    }
}
