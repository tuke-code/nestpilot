// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Local model settings. Downloads, pause/resume, SHA-256 verification and the
// installed file list are real. Cloud model settings live in PilotCloudScreens.
package org.nestbox.app.pilot

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

@Composable
internal fun ModelTopBar(title: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(start = 8.dp, end = 12.dp),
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
internal fun DefaultModelCard(state: PilotAppState) {
    val local = state.defaultLocalModel()
    val cloud = state.defaultCloudEndpoint()
    val isLocal = local != null
    val isCloud = !isLocal && cloud != null
    val title = local?.name ?: cloud?.name ?: "尚未选择模型"
    val subtitle = when {
        local != null -> "已下载 · ${local.licenseId} · ${local.capability} · ${formatModelSize(local.sizeBytes)}"
        cloud != null -> "${cloud.provider.label} · ${cloud.modelId}"
        else -> "请到下方选择本地模型或配置云端端点"
    }
    val badge = when {
        isLocal -> "本地 · 离线"
        isCloud -> "云端 · 需联网"
        else -> "未配置"
    }
    val icon = when {
        isLocal -> PilotIcons.Phone
        isCloud -> PilotIcons.Cloud
        else -> PilotIcons.Sparkle
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFFDDF3E9), Color(0xFFEDF8F2), Color(0xFFFFFFFF))))
            .border(1.dp, Color(0xFFD4EBE0), shape)
            .padding(horizontal = 15.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PIcon(PilotIcons.Sparkle, 11.dp, PilotColors.Primary)
            Spacer(Modifier.width(5.dp))
            Text("新任务默认使用", fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = PilotColors.Primary)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PilotColors.White)
                    .border(1.dp, Color(0xFFD8EDE3), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(icon, 17.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(9.dp))
            Text(
                title,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            PilotTag(
                badge,
                when {
                    isLocal -> PilotColors.Mint
                    isCloud -> Color(0xFFE9F1F4)
                    else -> Color(0xFFF1F4F2)
                },
                when {
                    isLocal -> Color(0xFF0A6452)
                    isCloud -> Color(0xFF40575B)
                    else -> PilotColors.Muted
                },
                fontSize = 9.5.sp,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(subtitle, fontSize = 10.5.sp, lineHeight = 15.5.sp, color = Color(0xFF667D71))
    }
}

@Composable
internal fun ModelTabs(selected: Int, onLocal: () -> Unit, onCloud: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color(0xFFE7F0EA))
            .padding(4.dp),
    ) {
        listOf("本地模型", "云端模型").forEachIndexed { index, label ->
            val active = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .then(
                        if (active) Modifier.shadow(2.dp, RoundedCornerShape(50), clip = false) else Modifier,
                    )
                    .clip(RoundedCornerShape(50))
                    .background(if (active) PilotColors.White else Color.Transparent)
                    .clickable(onClick = if (index == 0) onLocal else onCloud),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (active) Color(0xFF153A2E) else Color(0xFF6B8176),
                )
            }
        }
    }
}

@Composable
internal fun ModelHelper(text: String, color: Color = Color(0xFF84968C)) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 4.dp),
        fontSize = 10.sp,
        lineHeight = 15.sp,
        color = color,
    )
}

private fun localModelIcon(kind: LocalModelKind): ImageVector = when (kind) {
    LocalModelKind.TEXT -> PilotIcons.Phone
    LocalModelKind.VISION -> PilotIcons.Image
    LocalModelKind.LITE -> PilotIcons.Sparkle
    LocalModelKind.MULTIMODAL -> PilotIcons.Layers
}

// ---------------------------------------------------------------------------
// 10: Models - Local
// ---------------------------------------------------------------------------

@Composable
fun PilotModelsLocalScreen(
    state: PilotAppState,
    onBack: () -> Unit,
    onOpenCloud: () -> Unit,
    onRunLocal: (String) -> Unit,
) {
    var showPerformance by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        ModelTopBar(title = "模型", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            DefaultModelCard(state)
            Spacer(Modifier.height(12.dp))
            ModelTabs(selected = 0, onLocal = {}, onCloud = onOpenCloud)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pilotCard(RoundedCornerShape(16.dp), borderColor = Color(0xFFE0EBE4), elevation = 1.dp)
                    .clickable { showPerformance = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(PilotColors.MintSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(PilotIcons.Sliders, 17.dp, PilotColors.Primary)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "性能调节",
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = PilotColors.Ink,
                    )
                    Text(
                        "GPU / CPU、思考预算、上下文、采样与推测解码",
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = Color(0xFF80938A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PIcon(PilotIcons.ChevronRight, 16.dp, PilotColors.Muted)
            }
            Spacer(Modifier.height(14.dp))
            PilotSectionHeader("本机模型", "${state.installedModels.size} 个已下载")
            Spacer(Modifier.height(8.dp))
            if (state.installedModels.isEmpty()) {
                Text(
                    "还没有已下载的本地模型。下载并校验完成后会出现在这里。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = PilotColors.Muted,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            state.installedModels.forEach { model ->
                InstalledLocalModelRow(model, state, onRunLocal = { onRunLocal(model.id) })
                Spacer(Modifier.height(7.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("可下载到手机", style = PilotType.Label.copy(color = Color(0xFF5C7367), fontSize = 11.5.sp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PIcon(PilotIcons.Wifi, 11.dp, Color(0xFF6E8478))
                    Spacer(Modifier.width(4.dp))
                    Text("仅 Wi-Fi 下载", fontSize = 10.sp, lineHeight = 14.sp, color = Color(0xFF6E8478), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    PilotSwitch(
                        checked = state.wifiOnly,
                        onCheckedChange = { state.updateWifiOnly(it) },
                        width = 30.dp,
                        height = 18.dp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (state.availableModels.isEmpty()) {
                Text(
                    "可下载的模型都已在本机。",
                    modifier = Modifier.padding(vertical = 10.dp),
                    fontSize = 11.sp,
                    color = PilotColors.Muted,
                )
            } else {
                state.availableModels.forEach { model ->
                    DownloadableLocalModelRow(model, state)
                    Spacer(Modifier.height(7.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            StorageCard(state)
            Spacer(Modifier.height(10.dp))
            Text(
                "模型来自 Hugging Face 的 litert-community 公开仓库，使用固定版本并校验 SHA-256。" +
                    "许可证：Gemma 4、Qwen2.5 为 Apache-2.0，DeepSeek-R1 蒸馏版为 MIT。" +
                    "卡片显示模型自身的输入能力；当前试运行只发送文本。详见 docs/LOCAL-MODELS.md。",
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = Color(0xFF91A39A),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Spacer(Modifier.height(18.dp))
        }
    }
    if (showPerformance) {
        LocalPerformanceSheet(
            model = state.defaultLocalModel() ?: state.installedModels.firstOrNull(),
            state = state,
            onDismiss = { showPerformance = false },
        )
    }
}

@Composable
private fun InstalledLocalModelRow(model: LocalModel, state: PilotAppState, onRunLocal: () -> Unit) {
    val isDefault = state.isDefault(model.id)
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(16.dp), borderColor = Color(0xFFDFEBE4), elevation = 1.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0xFFEAF7F1)),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(localModelIcon(model.kind), 17.dp, PilotColors.Primary)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                model.name,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${formatModelSize(model.sizeBytes)} · ${model.licenseId} · ${model.capability}",
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = Color(0xFF80938A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        RoundIconButton(
            icon = PilotIcons.Play,
            contentDescription = "试运行 ${model.name}",
            onClick = onRunLocal,
            size = 28.dp,
            iconSize = 12.dp,
            background = PilotColors.MintSoft,
            borderColor = Color(0xFFCDE8DD),
            tint = PilotColors.PrimaryDeep,
        )
        Spacer(Modifier.width(4.dp))
        RoundIconButton(
            icon = PilotIcons.Delete,
            contentDescription = "删除 ${model.name}",
            onClick = { confirmDelete = true },
            size = 28.dp,
            iconSize = 12.dp,
            background = PilotColors.CoralSoft,
            borderColor = Color(0xFFF1D9D3),
            tint = PilotColors.Coral,
        )
        Spacer(Modifier.width(4.dp))
        if (isDefault) {
            PilotTag("当前默认", PilotColors.Mint, Color(0xFF0B6453), fontSize = 9.5.sp, verticalPadding = 4.dp)
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PilotColors.MintSoft)
                    .border(1.dp, Color(0xFFCDE8DD), RoundedCornerShape(50))
                    .clickable { state.setDefaultLocal(model.id) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text("设为默认", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除本地模型？") },
            text = {
                Text(
                    "将删除「${model.name}」的本地文件（约 ${formatModelSize(model.sizeBytes)}），" +
                        "之后可从公开来源重新下载。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        val deleted = state.deleteLocalModel(model.id)
                        Toast.makeText(
                            context,
                            if (deleted) "已删除 ${model.name}" else "无法删除模型文件",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                ) {
                    Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("取消", color = PilotColors.PrimaryDeep)
                }
            },
            containerColor = PilotColors.Surface,
        )
    }
}

@Composable
private fun DownloadableLocalModelRow(model: LocalModel, state: PilotAppState) {
    val status = model.status
    val downloading = status == LocalModelStatus.DOWNLOADING || status == LocalModelStatus.PAUSED
    if (!downloading) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pilotCard(RoundedCornerShape(16.dp), borderColor = Color(0xFFE1ECE5), elevation = 1.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color(0xFFF2F8F5))
                        .border(1.dp, Color(0xFFE5F0EA), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(localModelIcon(model.kind), 17.dp, Color(0xFF4B7F6D))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        model.name,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = PilotColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "约 ${formatModelSize(model.sizeBytes)} · ${model.licenseId} · ${model.capability}",
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = Color(0xFF80938A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PilotColors.MintSoft)
                        .border(1.dp, Color(0xFFCDE9DE), RoundedCornerShape(50))
                        .clickable { state.startOrResumeDownload(model.id) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PIcon(if (model.error != null) PilotIcons.Refresh else PilotIcons.Download, 12.dp, PilotColors.PrimaryDeep)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (model.error != null) "重试" else "下载",
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = PilotColors.PrimaryDeep,
                    )
                }
            }
            if (!model.error.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    model.error,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PilotColors.Coral,
                )
            }
        }
        return
    }

    val isPaused = status == LocalModelStatus.PAUSED
    val percent = (model.progress * 100f).toInt().coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(16.dp), borderColor = Color(0xFFE1ECE5), elevation = 1.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFFF2F8F5))
                    .border(1.dp, Color(0xFFE5F0EA), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(localModelIcon(model.kind), 17.dp, Color(0xFF4B7F6D))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        model.name,
                        modifier = Modifier.weight(1f),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = PilotColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            model.verifying -> "校验中"
                            isPaused -> "已暂停 $percent%"
                            else -> "下载中 $percent%"
                        },
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isPaused) Color(0xFF8E6A28) else PilotColors.Primary,
                        maxLines = 1,
                    )
                }
                Text(
                    when {
                        model.verifying -> "${formatModelSize(model.sizeBytes)} · ${model.licenseId} · 正在校验 SHA-256"
                        isPaused -> "${formatModelSize(model.sizeBytes)} · ${model.licenseId} · ${model.capability}"
                        model.bytesPerSecond > 0L -> {
                            "${formatGb(model.bytesDownloaded / 1_000_000_000.0)} GB / " +
                                "${formatModelSize(model.sizeBytes)} · " +
                                "剩余${formatDuration(state.remainingSeconds(model))}"
                        }
                        else -> "正在连接模型站点… · ${model.licenseId}"
                    },
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF80938A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
                Spacer(Modifier.height(6.dp))
                PilotProgressBar(
                    progress = model.progress,
                    modifier = Modifier.fillMaxWidth(),
                    height = 4.dp,
                    color = if (isPaused) PilotColors.Amber else PilotColors.Primary,
                )
            }
            Spacer(Modifier.width(8.dp))
            RoundIconButton(
                icon = if (isPaused) PilotIcons.Play else PilotIcons.Pause,
                contentDescription = if (isPaused) "继续下载" else "暂停下载",
                onClick = {
                    if (isPaused) state.startOrResumeDownload(model.id) else state.pauseDownload(model.id)
                },
                size = 28.dp,
                iconSize = 12.dp,
                background = PilotColors.White,
                borderColor = Color(0xFFDCE9E2),
                tint = Color(0xFF496558),
            )
        }
        if (!model.error.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                model.error,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = PilotColors.Coral,
            )
        }
    }
}

@Composable
private fun StorageCard(state: PilotAppState) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFFF5F9F6))
            .border(1.dp, Color(0xFFE3EEE7), shape)
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "本机模型占用 ${formatGb(state.installedGb)} GB",
                fontSize = 10.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF6C8277),
            )
            Text(
                "手机可用 ${formatGb(state.freeStorageGb)} GB",
                fontSize = 10.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF6C8277),
            )
        }
        Spacer(Modifier.height(8.dp))
        PilotProgressBar(
            progress = (state.installedGb / state.totalStorageGb.coerceAtLeast(0.001)).toFloat().coerceIn(0f, 1f),
            modifier = Modifier.fillMaxWidth(),
            height = 4.dp,
            track = Color(0xFFDDEAE3),
            color = PilotColors.Primary,
        )
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.Top) {
            PIcon(PilotIcons.Shield, 12.dp, Color(0xFF5B8B79))
            Spacer(Modifier.width(5.dp))
            Text(
                "下载完成并通过 SHA-256 校验后才会出现在「本机模型」；下载期间请保持 NestPilot 在前台。",
                fontSize = 9.8.sp,
                lineHeight = 15.sp,
                color = Color(0xFF7D9086),
            )
        }
    }
}
