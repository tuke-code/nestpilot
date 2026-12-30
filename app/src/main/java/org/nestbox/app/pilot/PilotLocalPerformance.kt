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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Performance sheet for local LiteRT-LM inference. Values are global for local
 * models; controls are enabled only while the current model metadata advertises
 * that capability. Unsupported values are preserved but never applied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalPerformanceSheet(
    model: LocalModel?,
    state: PilotAppState,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PilotColors.Paper,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        LocalPerformancePanel(model, state, onDismiss)
    }
}

@Composable
private fun LocalPerformancePanel(
    model: LocalModel?,
    state: PilotAppState,
    onDismiss: () -> Unit,
) {
    val saved = state.localInference
    var backend by remember { mutableStateOf(saved.backend) }
    var temperature by remember { mutableStateOf(saved.temperature.toFloat()) }
    var topK by remember { mutableStateOf(saved.topK.toFloat()) }
    var topP by remember { mutableStateOf(saved.topP.toFloat()) }
    var contextTokens by remember { mutableStateOf(saved.contextTokens.toFloat()) }
    var thinkingBudget by remember { mutableStateOf(saved.thinkingBudget.toFloat()) }
    var speculative by remember { mutableStateOf(saved.speculativeDecoding) }
    val context = LocalContext.current
    var inspected by remember { mutableStateOf(false) }
    var capabilities by remember { mutableStateOf<LocalModelCapabilities?>(null) }

    LaunchedEffect(model?.id) {
        inspected = false
        capabilities = null
        if (model != null) {
            val file = File(File(context.filesDir, "models"), model.source.fileName)
            capabilities = withContext(Dispatchers.IO) { LocalRuntime.inspect(file) }
        }
        inspected = true
    }

    val maxContext = (capabilities?.maxContextTokens?.takeIf { it > 0 } ?: 4096).coerceAtLeast(512)
    val dynamicContext = capabilities?.dynamicContext == true
    val supportsThinking = capabilities?.supportsThinking == true
    val supportsSpeculative = capabilities?.supportsSpeculativeDecoding == true
    val contextValue = contextTokens.coerceIn(512f, maxContext.toFloat())
    val contextSteps = (((maxContext - 512) / 256f).roundToInt() - 1).coerceAtLeast(0)

    fun saveAndClose() {
        state.updateLocalInference(
            LocalInferenceSettings(
                backend = backend,
                temperature = temperature.toDouble(),
                topK = topK.roundToInt(),
                topP = topP.toDouble(),
                contextTokens = contextValue.roundToInt(),
                thinkingBudget = if (supportsThinking) thinkingBudget.roundToInt() else saved.thinkingBudget,
                speculativeDecoding = if (supportsSpeculative) speculative else saved.speculativeDecoding,
            ),
        )
        onDismiss()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(
                icon = PilotIcons.Close,
                contentDescription = "关闭性能调节",
                onClick = onDismiss,
                background = PilotColors.White,
                borderColor = PilotColors.Line,
            )
            Text(
                "性能调节",
                style = PilotType.PageTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            if (model != null) {
                RoundIconButton(
                    icon = PilotIcons.Check,
                    contentDescription = "保存性能设置",
                    onClick = { saveAndClose() },
                    background = PilotColors.White,
                    borderColor = PilotColors.Line,
                )
            } else {
                Spacer(Modifier.size(40.dp))
            }
        }

        if (model == null) {
            Spacer(Modifier.height(18.dp))
            Text(
                "还没有已下载的本地模型。先下载并校验一个本地模型，再调节本地推理性能。",
                style = PilotType.BodySmall,
            )
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 26.dp),
        ) {
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(PilotColors.White)
                .border(1.dp, PilotColors.Line, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text(
                "以下设置会用于本机所有本地模型",
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                color = PilotColors.Muted,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                model.name,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    !inspected -> "正在读取模型能力…"
                    capabilities == null -> "读取模型能力失败；将按所选后端尝试，失败时自动回退 CPU。"
                    else -> {
                        val available = buildList {
                            if (capabilities?.gpuSupported == true) add("GPU")
                            add("CPU")
                            if (supportsThinking) add("深度思考")
                            if (supportsSpeculative) add("推测解码")
                        }
                        "当前模型可用：${available.joinToString(" / ")} · 以下可用项按这个模型显示"
                    }
                },
                fontSize = 10.sp,
                lineHeight = 15.sp,
                color = Color(0xFF72877C),
                modifier = Modifier.padding(top = 3.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("运行方式", fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
        Text(
            "GPU 更快，CPU 更兼容；GPU 初始化失败会自动回退到 CPU，不会静默切换模型或云端。",
            fontSize = 10.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(LocalComputeBackend.GPU, LocalComputeBackend.CPU).forEach { option ->
                val selected = backend == option
                val shape = RoundedCornerShape(50)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(shape)
                        .background(if (selected) PilotColors.Primary else PilotColors.White)
                        .border(1.dp, if (selected) PilotColors.Primary else PilotColors.Line, shape)
                        .clickable(enabled = inspected) { backend = option }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        option.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            selected -> PilotColors.White
                            inspected -> PilotColors.Ink
                            else -> PilotColors.Muted
                        },
                    )
                }
            }
        }
        if (inspected && capabilities?.gpuSupported == false) {
            Text(
                "当前模型文件声明不支持 GPU；选择 GPU 时仍会使用 CPU。",
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = Color(0xFF98623A),
                modifier = Modifier.padding(top = 5.dp),
            )
        }

        LocalPerfSlider(
            title = "思考预算",
            subtitle = when {
                !inspected -> "正在读取模型能力…"
                supportsThinking -> "设为 0 关闭深度思考；预算会计入输出上限，并受记忆长度约束"
                else -> "当前模型不支持深度思考；Gemma 4 等支持思考的模型可使用此项"
            },
            valueText = when {
                !supportsThinking -> "不支持"
                thinkingBudget.roundToInt() == 0 -> "关闭"
                else -> "${thinkingBudget.roundToInt()} tokens"
            },
            value = thinkingBudget,
            valueRange = 0f..4096f,
            steps = 31,
            enabled = inspected && supportsThinking,
            onChange = { thinkingBudget = it },
        )

        LocalPerfSlider(
            title = "记忆长度",
            subtitle = when {
                !inspected -> "正在读取模型能力…"
                dynamicContext -> "输入和输出共用的上下文上限；越大越占内存，当前模型最高 $maxContext tokens"
                else -> "当前模型文件固定为 $maxContext tokens，不能在这个文件上调整"
            },
            valueText = if (dynamicContext) "${contextValue.roundToInt()} tokens" else "$maxContext（固定）",
            value = contextValue,
            valueRange = 512f..maxContext.toFloat(),
            steps = contextSteps,
            enabled = inspected && dynamicContext,
            onChange = {
                contextTokens = it
                if (thinkingBudget > it) thinkingBudget = it
            },
        )

        LocalPerfSlider(
            title = "候选词数量",
            subtitle = "只在概率最高的若干个候选词里采样；越小越稳定，通常也越快",
            valueText = topK.roundToInt().toString(),
            value = topK,
            valueRange = 1f..100f,
            steps = 0,
            enabled = inspected,
            onChange = { topK = it.roundToInt().toFloat().coerceIn(1f, 100f) },
        )

        LocalPerfSlider(
            title = "候选词范围",
            subtitle = "核采样累计概率阈值；越小越保守，越大保留的候选词越多",
            valueText = String.format(Locale.US, "%.2f", topP),
            value = topP,
            valueRange = 0.05f..1f,
            steps = 0,
            enabled = inspected,
            onChange = { topP = it.coerceIn(0.05f, 1f) },
        )

        LocalPerfSlider(
            title = "随机性",
            subtitle = "越低越稳定、越容易复现；越高越有创意",
            valueText = String.format(Locale.US, "%.2f", temperature),
            value = temperature,
            valueRange = 0f..2f,
            steps = 0,
            enabled = inspected,
            onChange = { temperature = it.coerceIn(0f, 2f) },
        )

        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "推测解码加速",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (supportsSpeculative) PilotColors.Ink else PilotColors.Muted,
                )
                Text(
                    "需要模型文件自带 MTP 草稿头；不支持时按普通解码运行",
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = PilotColors.Muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            when {
                !inspected -> CircularLoadingDot()
                supportsSpeculative -> PilotSwitch(
                    checked = speculative,
                    onCheckedChange = { speculative = it },
                    width = 38.dp,
                    height = 22.dp,
                )
                else -> Text(
                    "当前模型不支持",
                    fontSize = 9.5.sp,
                    color = PilotColors.Muted,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "思考预算、上下文与推测解码取决于模型文件声明和当前后端；不支持的选项会在运行时忽略。" +
                "模型文件和对话仍只在本机处理。",
            fontSize = 9.5.sp,
            lineHeight = 14.sp,
            color = Color(0xFF91A39A),
        )
        Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun CircularLoadingDot() {
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(RoundedCornerShape(50))
            .background(PilotColors.MintSoft),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(50))
                .background(PilotColors.Muted),
        )
    }
}

@Composable
private fun LocalPerfSlider(
    title: String,
    subtitle: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) PilotColors.Ink else PilotColors.Muted,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                valueText,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color(0xFF345D4D) else PilotColors.Faint,
            )
        }
        Text(
            subtitle,
            fontSize = 10.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            modifier = Modifier.padding(top = 2.dp),
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = if (enabled) PilotColors.Primary else PilotColors.Disabled,
                activeTrackColor = if (enabled) PilotColors.Primary else PilotColors.Disabled,
                inactiveTrackColor = if (enabled) PilotColors.MintSoft else Color(0xFFE4EEE8),
                activeTickColor = PilotColors.White,
                inactiveTickColor = Color(0xFFB9D9CA),
            ),
        )
    }
}
