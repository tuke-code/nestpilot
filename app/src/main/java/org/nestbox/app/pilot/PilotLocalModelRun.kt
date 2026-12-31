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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Explicit, opt-in on-device smoke test. It is intentionally separate from
 * chat/task execution until the local model is connected to the agent loop.
 */
@Composable
fun PilotLocalModelRunScreen(
    modelId: String,
    state: PilotAppState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val model = state.localModel(modelId)
    val runner = remember(modelId) { LocalLiteRtRunner(context.applicationContext) }
    val defaultPrompt = pilotString("请用一句中文介绍你自己。")
    var prompt by remember(modelId) { mutableStateOf(defaultPrompt) }
    var showPerformance by remember(modelId) { mutableStateOf(false) }
    DisposableEffect(runner) {
        onDispose { runner.dispose() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp).padding(start = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(PilotIcons.ChevronLeft, "返回", onBack)
            Text(
                "本地模型试运行",
                style = PilotType.PageTitle,
                modifier = Modifier.padding(start = 4.dp).weight(1f),
            )
            RoundIconButton(
                icon = PilotIcons.Sliders,
                contentDescription = "性能调节",
                onClick = {
                    if (runner.busy) {
                        showPilotToast(context, "本次试运行结束后再调节性能设置")
                    } else {
                        showPerformance = true
                    }
                },
            )
        }
        if (model == null || model.status != LocalModelStatus.INSTALLED) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
            ) {
                Text("找不到已安装的本地模型。", style = PilotType.Error)
                Spacer(Modifier.height(8.dp))
                Text(
                    "请回到本地模型页，等下载和 SHA-256 校验完成后再试。",
                    style = PilotType.BodySmall,
                )
            }
            return@Column
        }
        val source = model.source
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pilotCard(RoundedCornerShape(20.dp), borderColor = Color(0xFFD8EAE1), elevation = 1.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PilotColors.MintSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        PIcon(PilotIcons.Sparkle, 18.dp, PilotColors.Primary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(model.name, style = PilotType.CardTitle)
                        Text(
                            "${formatModelSize(model.sizeBytes)} · ${model.licenseId} · ${model.capability}",
                            style = PilotType.Micro,
                        )
                    }
                    val shownBackend = runner.backendUsed ?: state.localInference.backend
                    PilotTag("LiteRT-LM · ${shownBackend.label}", PilotColors.Mint, PilotColors.PrimaryDeep, fontSize = 9.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "来源：huggingface.co/${source.repoId}",
                    fontSize = 9.5.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF7D9186),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text("试运行提示词", style = PilotType.Label)
            Spacer(Modifier.height(6.dp))
            PilotInputField(
                value = prompt,
                onValueChange = { if (it.length <= 300 && !runner.busy) prompt = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "输入一句要模型回答的话…",
                leading = PilotIcons.Edit,
                enabled = !runner.busy,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                "这一页只验证文本推理，使用官方 LiteRT-LM，可在右上角选择 GPU 或 CPU（GPU 初始化失败会自动回退 CPU）。模型和提示词不离开手机；每次试运行都会重新加载模型，第一次可能需要几十秒。",
                fontSize = 10.sp,
                lineHeight = 15.sp,
                color = Color(0xFF7C9085),
            )
            Spacer(Modifier.height(13.dp))
            if (runner.busy) {
                RunActionButton(
                    label = "停止试运行",
                    icon = PilotIcons.Stop,
                    enabled = true,
                    background = PilotColors.Surface,
                    foreground = PilotColors.Ink,
                    borderColor = PilotColors.LineStrong,
                    onClick = { runner.cancel() },
                )
            } else {
                RunActionButton(
                    label = if (runner.status == LocalRunStatus.DONE || runner.status == LocalRunStatus.ERROR) {
                        "重新试运行"
                    } else {
                        "开始试运行"
                    },
                    icon = PilotIcons.Play,
                    enabled = prompt.isNotBlank(),
                    background = PilotColors.Primary,
                    foreground = PilotColors.White,
                    borderColor = PilotColors.Primary,
                    onClick = { runner.start(model, prompt, state.localInference) },
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pilotCard(RoundedCornerShape(18.dp), borderColor = Color(0xFFE1ECE5), elevation = 1.dp)
                    .padding(horizontal = 13.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (runner.status) {
                        LocalRunStatus.LOADING, LocalRunStatus.GENERATING ->
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = PilotColors.Primary,
                                strokeWidth = 2.dp,
                            )
                        else -> Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    when (runner.status) {
                                        LocalRunStatus.DONE -> PilotColors.Primary
                                        LocalRunStatus.ERROR -> PilotColors.Coral
                                        else -> PilotColors.Faint
                                    },
                                ),
                        )
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        when (runner.status) {
                            LocalRunStatus.IDLE -> "等待试运行"
                            LocalRunStatus.LOADING -> "正在加载模型…"
                            LocalRunStatus.GENERATING -> "模型正在本机生成回答…"
                            LocalRunStatus.DONE -> "生成完成 · 用时 ${formatElapsed(runner.elapsedMs)}"
                            LocalRunStatus.ERROR -> "试运行失败"
                            LocalRunStatus.STOPPED -> if (runner.busy) "正在停止…" else "已停止"
                        },
                        style = PilotType.Label.copy(color = PilotColors.InkSoft),
                    )
                }
                when {
                    runner.error != null && !runner.busy -> {
                        Spacer(Modifier.height(9.dp))
                        Text(runner.error.orEmpty(), style = PilotType.Error)
                    }
                    runner.output.isNotBlank() || runner.fallbackNotice != null -> {
                        val generated = runner.output.ifEmpty { runner.fallbackNotice.orEmpty() }
                        Spacer(Modifier.height(9.dp))
                        PilotDivider(color = Color(0xFFEEF3F0))
                        Spacer(Modifier.height(9.dp))
                        SelectionContainer {
                            Text(
                                generated,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = PilotColors.Ink,
                                translate = runner.output.isEmpty(),
                            )
                        }
                    }
                    runner.status == LocalRunStatus.STOPPED && !runner.busy -> {
                        Spacer(Modifier.height(7.dp))
                        Text("本次生成已停止，模型引擎已释放。", style = PilotType.BodySmall)
                    }
                    else -> {
                        Spacer(Modifier.height(7.dp))
                        Text(
                            if (runner.busy) {
                                "模型加载和生成都在这台手机上完成。可以先让屏幕亮着，完成后结果会出现在这里。"
                            } else {
                                "点「开始试运行」，模型会在本机回答上面的提示词。"
                            },
                            style = PilotType.BodySmall,
                        )
                    }
                }
                runner.runtimeNotice?.let { notice ->
                    Spacer(Modifier.height(7.dp))
                    Text(
                        notice,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        color = Color(0xFF98623A),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "当前仅验证本地文本推理，还未接入对话和虚拟手机任务执行。加载模型会占用较多内存，生成期间请勿同时运行大型应用或虚拟手机。",
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = Color(0xFF91A39A),
            )
            Spacer(Modifier.height(18.dp))
        }
    }
    if (showPerformance) {
        LocalPerformanceSheet(
            model = model,
            state = state,
            onDismiss = { showPerformance = false },
        )
    }
}

@Composable
private fun RunActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    background: Color,
    foreground: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(if (enabled) background else PilotColors.Disabled)
            .border(1.dp, if (enabled) borderColor else PilotColors.Disabled, shape)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(icon, 16.dp, if (enabled) foreground else PilotColors.Muted)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) foreground else PilotColors.Muted,
        )
    }
}

private fun formatElapsed(ms: Long): String {
    val seconds = (ms / 1000L).coerceAtLeast(0L)
    return if (seconds < 60) "${seconds} 秒" else "${seconds / 60} 分 ${seconds % 60} 秒"
}
