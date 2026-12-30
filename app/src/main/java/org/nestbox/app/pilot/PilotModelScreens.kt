// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Model settings for the first UI preview. Local downloads are simulated;
// cloud endpoints can really fetch /models from an OpenAI-compatible URL.
// Keys stay in memory only and are never written to disk.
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
import androidx.compose.material3.Text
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
private fun ModelTopBar(title: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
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
private fun DefaultModelCard(state: PilotAppState) {
    val local = state.defaultLocalModel()
    val cloud = state.defaultCloudEndpoint()
    val isLocal = local != null
    val isCloud = !isLocal && cloud != null
    val title = local?.name ?: cloud?.name ?: "尚未选择模型"
    val subtitle = when {
        local != null -> "已下载 · ${local.licenseId} · ${local.capability} · ${formatModelSize(local.sizeBytes)}"
        cloud != null -> "${cloud.modelId} · ${cloud.type.title}"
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
private fun ModelTabs(selected: Int, onLocal: () -> Unit, onCloud: () -> Unit) {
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
}

@Composable
private fun InstalledLocalModelRow(model: LocalModel, state: PilotAppState, onRunLocal: () -> Unit) {
    val isDefault = state.isDefault(model.id)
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

// ---------------------------------------------------------------------------
// 11: Models - Cloud
// ---------------------------------------------------------------------------

@Composable
fun PilotModelsCloudScreen(
    state: PilotAppState,
    onBack: () -> Unit,
    onOpenLocal: () -> Unit,
    onAddEndpoint: () -> Unit,
    onEditEndpoint: (String) -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        ModelTopBar(
            title = "模型",
            onBack = onBack,
            trailing = {
                RoundIconButton(
                    icon = PilotIcons.Plus,
                    contentDescription = "添加云端端点",
                    onClick = onAddEndpoint,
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
            DefaultModelCard(state)
            Spacer(Modifier.height(12.dp))
            ModelTabs(selected = 1, onLocal = onOpenLocal, onCloud = {})
            Spacer(Modifier.height(14.dp))
            PilotSectionHeader("云端服务", "${state.cloudEndpoints.size} 个已配置")
            Spacer(Modifier.height(8.dp))
            if (state.cloudEndpoints.isEmpty()) {
                Text(
                    "还没有云端端点。点右上角「+」添加一个 OpenAI 兼容端点，填好地址和 Key 后会自动获取模型列表。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = PilotColors.Muted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                state.cloudEndpoints.forEach { endpoint ->
                    CloudEndpointCard(
                        endpoint = endpoint,
                        isDefault = state.isDefault(endpoint.id),
                        onEdit = { onEditEndpoint(endpoint.id) },
                        onSetDefault = {
                            when {
                                state.localOnly -> Toast.makeText(
                                    context,
                                    "已开启「只用本地模型」，请先关闭后再切换默认",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                state.setDefaultCloud(endpoint.id) && endpoint.isDemo -> Toast.makeText(
                                    context,
                                    "已切换为默认（示例端点，仅用于界面演示）",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            ProviderTemplateRow(CloudProviderType.ANTHROPIC)
            Spacer(Modifier.height(8.dp))
            ProviderTemplateRow(CloudProviderType.GEMINI)
            Spacer(Modifier.height(12.dp))
            LocalOnlyCard(state)
            Spacer(Modifier.height(11.dp))
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 2.dp)) {
                PIcon(PilotIcons.Lock, 12.dp, Color(0xFF5B8B79))
                Spacer(Modifier.width(5.dp))
                Text(
                    "API Key 仅保存在这台手机；页面内容只发送给你选择的服务。",
                    fontSize = 9.8.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFF84968C),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "界面中的「中转 A / B」为演示端点；新增真实端点时会自动获取模型列表。Key 目前仅保存在内存中，尚未接入加密持久化。",
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = Color(0xFF91A39A),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun CloudEndpointCard(
    endpoint: CloudEndpoint,
    isDefault: Boolean,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(if (isDefault) 3.dp else 1.dp, shape, clip = false)
            .background(PilotColors.White, shape)
            .border(1.dp, if (isDefault) Color(0xFFCCE7DC) else Color(0xFFDFEBE4), shape)
            .clip(shape)
            .clickable(onClick = onEdit)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFFE8F7F1))
                    .border(1.dp, Color(0xFFD7EDE3), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Sparkle, 18.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    endpoint.name,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${endpoint.type.title} · ${endpointHost(endpoint.baseUrl)}",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF80938A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            EndpointStatusPill(endpoint.status)
        }
        Spacer(Modifier.height(10.dp))
        PilotDivider(color = Color(0xFFEEF4F1))
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                PIcon(PilotIcons.Lock, 11.dp, Color(0xFF81958A))
                Spacer(Modifier.width(4.dp))
                Text(
                    maskedKey(endpoint.apiKey),
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                    color = Color(0xFF81958A),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            if (isDefault) {
                PilotTag("当前默认", PilotColors.Mint, Color(0xFF0B6453), fontSize = 9.5.sp, verticalPadding = 4.dp)
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PilotColors.Ink)
                        .clickable(onClick = onSetDefault)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("设为默认", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.White)
                }
            }
        }
    }
}

@Composable
private fun EndpointStatusPill(status: EndpointStatus) {
    when (status) {
        EndpointStatus.DEMO -> PilotTag("示例", PilotColors.AmberSoft, Color(0xFF95611C), fontSize = 9.5.sp, verticalPadding = 4.dp)
        EndpointStatus.FAILED -> PilotTag("连接失败", PilotColors.CoralSoft, PilotColors.Coral, fontSize = 9.5.sp, verticalPadding = 4.dp)
        EndpointStatus.CONNECTED -> {
            val shape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(PilotColors.MintSoft)
                    .border(1.dp, Color(0xFFD2ECE1), shape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF1DA987)))
                Spacer(Modifier.width(4.dp))
                Text("已连接", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0B6453))
            }
        }
    }
}

@Composable
private fun ProviderTemplateRow(type: CloudProviderType) {
    val shape = RoundedCornerShape(18.dp)
    val tintBg: Color
    val tint: Color
    val icon: ImageVector
    when (type) {
        CloudProviderType.ANTHROPIC -> {
            tintBg = Color(0xFFF1F4FB); tint = Color(0xFF586DA8); icon = PilotIcons.Cloud
        }
        CloudProviderType.GEMINI -> {
            tintBg = Color(0xFFFBF4EA); tint = Color(0xFF9A6D2D); icon = PilotIcons.Layers
        }
        else -> {
            tintBg = Color(0xFFE8F7F1); tint = PilotColors.Primary; icon = PilotIcons.Sparkle
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(shape, borderColor = Color(0xFFDFEBE4), elevation = 1.dp)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tintBg)
                .border(1.dp, tint.copy(alpha = 0.15f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(icon, 18.dp, tint)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                type.title,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
            )
            Text(
                "${type.family} · 视觉 + 工具调用",
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = Color(0xFF80938A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        PilotTag("即将支持", Color(0xFFF1F4F2), Color(0xFF7C9085), fontSize = 9.5.sp, verticalPadding = 4.dp)
    }
}

@Composable
private fun LocalOnlyCard(state: PilotAppState) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(shape, borderColor = Color(0xFFE1ECE5), elevation = 1.dp)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PilotColors.MintSoft)
                    .border(1.dp, Color(0xFFD8EDE3), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Shield, 16.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("只用本地模型", fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                Text(
                    "画面和页面内容不发送到云端",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF81958A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PilotSwitch(
                checked = state.localOnly,
                onCheckedChange = { enabled ->
                    if (!state.updateLocalOnly(enabled)) {
                        Toast.makeText(context, "请先下载并校验一个本地模型", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
        Spacer(Modifier.height(9.dp))
        Text(
            "开启后只用已下载的本地模型；模型无法继续时会停下来问你，不会静默改用云端。",
            fontSize = 10.sp,
            lineHeight = 16.sp,
            color = Color(0xFF7C9085),
        )
    }
}

// ---------------------------------------------------------------------------
// 12: Cloud endpoint configuration
// ---------------------------------------------------------------------------

@Composable
private fun SelectorField(
    text: String,
    placeholder: String,
    enabled: Boolean,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(PilotColors.White)
            .border(1.dp, if (open) Color(0xFF8FCDB9) else PilotColors.Line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(PilotIcons.Layers, 15.dp, PilotColors.Muted)
        Spacer(Modifier.width(8.dp))
        Text(
            text = text.ifEmpty { placeholder },
            modifier = Modifier.weight(1f),
            style = PilotType.Input.copy(
                fontWeight = if (text.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                color = if (text.isEmpty()) PilotColors.Faint else PilotColors.Ink,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(6.dp))
        PIcon(
            if (open) PilotIcons.ChevronUp else PilotIcons.ChevronDown,
            16.dp,
            if (enabled) Color(0xFF5D7B6D) else PilotColors.Faint,
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 2.dp).padding(bottom = 5.dp),
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF354F43),
    )
}

@Composable
private fun ConfigNoteCard(icon: ImageVector, backgroundColor: Color, borderColor: Color, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PIcon(icon, 14.dp, Color(0xFF5B8B79))
        Spacer(Modifier.width(7.dp))
        Box(modifier = Modifier.weight(1f)) { content() }
    }
}

@Composable
fun PilotModelConfigScreen(
    state: PilotAppState,
    editId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
) {
    val existing = remember(editId) { state.endpoint(editId) }
    var name by remember(editId) { mutableStateOf(existing?.name ?: "") }
    var baseUrl by remember(editId) { mutableStateOf(existing?.baseUrl ?: "") }
    var apiKey by remember(editId) { mutableStateOf(existing?.apiKey ?: "") }
    var selectedModel by remember(editId) { mutableStateOf(existing?.modelId ?: "") }
    var models by remember(editId) {
        mutableStateOf(if (existing?.modelId.isNullOrBlank()) emptyList() else listOf(existing!!.modelId))
    }
    var armed by remember(editId) { mutableStateOf(existing == null) }
    var refreshKey by remember(editId) { mutableStateOf(0) }
    var fetching by remember(editId) { mutableStateOf(false) }
    var fetchingModels by remember(editId) { mutableStateOf(false) }
    var fetchError by remember(editId) { mutableStateOf<String?>(null) }
    var formError by remember(editId) { mutableStateOf<String?>(null) }
    var menuOpen by remember(editId) { mutableStateOf(false) }
    var search by remember(editId) { mutableStateOf("") }
    var keyVisible by remember(editId) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val formScroll = rememberScrollState()

    fun resetModelList() {
        models = emptyList()
        selectedModel = ""
        menuOpen = false
        search = ""
        fetchError = null
    }

    // Auto-fetch the model list once both the URL and the key are filled in.
    LaunchedEffect(baseUrl, apiKey, armed, refreshKey) {
        if (!armed) return@LaunchedEffect
        val url = baseUrl.trim()
        val key = apiKey.trim()
        if (url.isEmpty() || key.isEmpty()) {
            fetchingModels = false
            fetchError = null
            return@LaunchedEffect
        }
        if (!url.startsWith("https://")) {
            fetchingModels = false
            fetchError = "服务地址需要以 https:// 开头"
            return@LaunchedEffect
        }
        delay(550)
        fetchingModels = true
        fetchError = null
        val result = OpenAiModelList.fetch(url, key)
        fetchingModels = false
        result.onSuccess { list ->
            models = list
            selectedModel = when {
                selectedModel in list -> selectedModel
                list.size == 1 -> list.first()
                else -> ""
            }
        }.onFailure { error ->
            models = emptyList()
            selectedModel = ""
            fetchError = error.message ?: "获取模型列表失败"
        }
    }

    val submit: () -> Unit = submit@{
        formError = null
        val displayName = name.trim()
        val url = baseUrl.trim()
        val key = apiKey.trim()
        val validation = when {
            fetchingModels -> "模型列表仍在获取，请稍候"
            displayName.isEmpty() -> "请填写名称"
            displayName.length > 24 -> "名称最多 24 个字符"
            state.nameIsTaken(displayName, editId) -> "名称已存在，请换一个"
            !url.startsWith("https://") -> "服务地址需要以 https:// 开头"
            key.isEmpty() -> "请填写 API Key"
            selectedModel.isBlank() -> "请先获取模型并从列表中选择一个"
            models.none { it == selectedModel } -> "所选模型不在最新获取的列表中，请重新获取"
            else -> null
        }
        if (validation != null) {
            formError = validation
            return@submit
        }
        if (fetching) return@submit
        fetching = true
        formError = null
        scope.launch {
            val result = OpenAiModelList.fetch(url, key)
            fetching = false
            result.onSuccess { list ->
                if (selectedModel !in list) {
                    models = list
                    selectedModel = ""
                    formError = "该端点没有返回所选模型，请从列表中选择。"
                } else {
                    val id = editId ?: state.newEndpointId()
                    state.saveEndpoint(
                        CloudEndpoint(
                            id = id,
                            name = displayName,
                            type = CloudProviderType.OPENAI_COMPATIBLE,
                            baseUrl = url,
                            apiKey = key,
                            modelId = selectedModel,
                            status = EndpointStatus.CONNECTED,
                            isDemo = false,
                        ),
                    )
                    Toast.makeText(context, "已保存并连接：$displayName", Toast.LENGTH_SHORT).show()
                    onSaved()
                }
            }.onFailure { error ->
                formError = "连接测试失败：${error.message ?: "请检查地址与 Key"}"
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModelTopBar(title = "配置云端模型", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(formScroll)
                .padding(horizontal = 18.dp),
        ) {
            // Provider type
            val heroShape = RoundedCornerShape(18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .background(Brush.linearGradient(listOf(Color(0xFFDDF3E9), Color(0xFFF4FBF7), Color(0xFFFFFFFF))))
                    .border(1.dp, Color(0xFFD4EBE0), heroShape)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PilotColors.White)
                        .border(1.dp, Color(0xFFD8EDE3), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(PilotIcons.Cloud, 18.dp, PilotColors.Primary)
                }
                Spacer(Modifier.width(9.dp))
                Text("OpenAI 兼容端点", fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink, modifier = Modifier.weight(1f))
                PilotTag("自备 API Key", Color(0xCCFFFFFF), Color(0xFF526B5F), fontSize = 8.5.sp, horizontalPadding = 7.dp)
            }

            Spacer(Modifier.height(12.dp))
            FieldLabel("名称")
            PilotInputField(
                value = name,
                onValueChange = { if (it.length <= 24) name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "例如：中转 A · 主力",
                leading = PilotIcons.Edit,
                enabled = !fetching,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
            ModelHelper("只在本机用来区分端点；不会发送给服务。")

            Spacer(Modifier.height(11.dp))
            FieldLabel("服务地址")
            PilotInputField(
                value = baseUrl,
                onValueChange = {
                    baseUrl = it
                    armed = true
                    resetModelList()
                    formError = null
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "https://api.example.com/v1",
                leading = PilotIcons.Link,
                enabled = !fetching,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            ModelHelper("官方 API 或自建兼容端点，通常以 /v1 结尾。")

            Spacer(Modifier.height(11.dp))
            FieldLabel("API Key")
            PilotInputField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    armed = true
                    resetModelList()
                    formError = null
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "sk-…",
                leading = PilotIcons.Lock,
                enabled = !fetching,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { keyVisible = !keyVisible },
                        contentAlignment = Alignment.Center,
                    ) {
                        PIcon(PilotIcons.Eye, 17.dp, PilotColors.Muted, if (keyVisible) "隐藏 API Key" else "显示 API Key")
                    }
                },
            )
            ModelHelper("仅保存在本机；填好地址与 Key 后会自动获取模型。")

            Spacer(Modifier.height(11.dp))
            // Model name label + fetch status
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp).padding(bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("模型名称", fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF354F43))
                Spacer(Modifier.weight(1f))
                when {
                    fetchingModels -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(11.dp), color = PilotColors.Primary, strokeWidth = 1.7.dp)
                        Spacer(Modifier.width(5.dp))
                        Text("正在获取模型…", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF647F72))
                    }
                    models.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF1DA987)))
                        Spacer(Modifier.width(4.dp))
                        Text("已获取 ${models.size} 个模型", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF647F72))
                        Spacer(Modifier.width(6.dp))
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(enabled = !fetching) {
                                armed = true
                                refreshKey += 1
                                formError = null
                            }.padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PIcon(PilotIcons.Refresh, 11.dp, PilotColors.PrimaryDeep)
                            Spacer(Modifier.width(2.dp))
                            Text("刷新", fontSize = 9.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
                        }
                    }
                    else -> Text(
                        if (fetchError != null) "获取失败" else "等待填写地址与 Key",
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (fetchError != null) PilotColors.Coral else PilotColors.Faint,
                    )
                }
            }
            SelectorField(
                text = selectedModel,
                placeholder = when {
                    fetchingModels -> "正在获取模型…"
                    models.isEmpty() -> "填写地址和 Key 后自动获取"
                    else -> "选择模型（共 ${models.size} 个）"
                },
                enabled = models.isNotEmpty() && !fetchingModels && !fetching,
                open = menuOpen,
                onClick = {
                    search = ""
                    menuOpen = !menuOpen
                },
            )
            if (menuOpen && models.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                val filtered = models.filter { it.contains(search.trim(), ignoreCase = true) }
                val menuScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pilotCard(RoundedCornerShape(18.dp), borderColor = Color(0xFFD7E8DF), elevation = 5.dp)
                        .padding(8.dp),
                ) {
                    PilotInputField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "搜索 ${models.size} 个模型…",
                        leading = PilotIcons.Search,
                    )
                    Spacer(Modifier.height(5.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(menuScroll),
                    ) {
                        if (filtered.isEmpty()) {
                            Text(
                                "没有匹配的模型",
                                fontSize = 11.sp,
                                color = PilotColors.Muted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            )
                        } else {
                            filtered.forEach { modelId ->
                                val selected = modelId == selectedModel
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (selected) PilotColors.MintSoft else Color.Transparent)
                                        .clickable {
                                            selectedModel = modelId
                                            menuOpen = false
                                            search = ""
                                            formError = null
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        modelId,
                                        modifier = Modifier.weight(1f),
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1C3A2E),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (selected) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier.size(22.dp).clip(CircleShape).background(PilotColors.Primary),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            PIcon(PilotIcons.Check, 13.dp, PilotColors.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    PilotDivider(color = Color(0xFFEEF4F1))
                    Text(
                        "只列出该端点返回的模型；保存时会再次测试连接并确认模型。",
                        modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 6.dp),
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                        color = Color(0xFF91A39A),
                        maxLines = 2,
                    )
                }
            }
            when {
                fetchError != null -> ModelHelper(fetchError!!, PilotColors.Coral)
                models.isEmpty() && !fetchingModels -> ModelHelper("填写服务地址与 API Key 后会自动请求模型列表。原型目前只支持能从接口获取模型列表的 OpenAI 兼容端点。")
                else -> ModelHelper("从接口返回的模型里搜索并选择；保存时会确认连接和模型仍然可用。")
            }
            formError?.let { message ->
                Spacer(Modifier.height(8.dp))
                ConfigNoteCard(PilotIcons.Shield, PilotColors.CoralSoft, Color(0xFFF1D9D3)) {
                    Text(message, fontSize = 10.5.sp, lineHeight = 16.sp, color = PilotColors.Coral, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(13.dp))
            ConfigNoteCard(PilotIcons.Shield, Color(0xFFF4F9F6), Color(0xFFE2EEE7)) {
                Text(
                    "保存时会测试连接并确认所选模型在该端点的列表中。工具调用与图像能力的自动探测尚未接入本原型。",
                    fontSize = 10.5.sp,
                    lineHeight = 16.5.sp,
                    color = Color(0xFF657E71),
                )
            }
            Spacer(Modifier.height(11.dp))
            Row(modifier = Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.Top) {
                PIcon(PilotIcons.Lock, 13.dp, Color(0xFF5B8B79))
                Spacer(Modifier.width(6.dp))
                Text(
                    "任务指令、页面文本与截图会发送到这个地址；API Key 直接发送给该端点，不经过 NestPilot 自建服务器。",
                    fontSize = 10.sp,
                    lineHeight = 15.5.sp,
                    color = Color(0xFF81958A),
                )
            }
            Spacer(Modifier.height(13.dp))
            val saveShape = RoundedCornerShape(17.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .shadow(4.dp, saveShape, clip = false)
                    .clip(saveShape)
                    .background(if (fetching || fetchingModels) PilotColors.Primary.copy(alpha = 0.72f) else PilotColors.Primary)
                    .clickable(enabled = !fetching && !fetchingModels, onClick = submit),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (fetching) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), color = PilotColors.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(7.dp))
                } else {
                    PIcon(PilotIcons.Check, 16.dp, PilotColors.White)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (fetching) "正在测试连接…" else "保存并测试连接",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.White,
                )
            }
            if (editId != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !fetching) {
                            state.deleteEndpoint(editId)
                            Toast.makeText(context, "已删除端点", Toast.LENGTH_SHORT).show()
                            onDeleted()
                        }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text("删除这个端点", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Coral)
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
