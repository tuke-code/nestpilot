// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Chat home and the task-running demonstration. Task progress and messages
// here are sample data for the first UI preview; they are not a live VM run.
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------
// Chat home
// ---------------------------------------------------------------------------

@Composable
fun PilotChatHomeScreen(
    targetVmLabel: String?,
    onOpenMenu: () -> Unit,
    onChooseVm: () -> Unit,
    onSelfOperate: () -> Unit,
    onStartTask: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll),
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 4.dp, end = 12.dp)
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(PilotIcons.Menu, "菜单与更多页面", onOpenMenu)
            Spacer(Modifier.width(6.dp))
            PilotBrandMark(28.dp)
            Spacer(Modifier.width(8.dp))
            Text("NestPilot", style = PilotType.Brand)
            Spacer(Modifier.weight(1f))
            RoundIconButton(PilotIcons.Edit, "新建对话", onClick = { draft = "" })
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            HomeHero()
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(PilotColors.MintSoft)
                    .border(1.dp, Color(0xFFD5EEE4), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PIcon(PilotIcons.Sparkle, 12.dp, PilotColors.Primary)
                Spacer(Modifier.width(5.dp))
                Text("虚拟手机里的 AI 操作员", fontSize = 11.5.sp, color = PilotColors.Primary, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Text("你好，我是 NestPilot", style = PilotType.H1)
            Spacer(Modifier.height(8.dp))
            Text(
                "把虚拟手机里的事交给我。\n我会看着屏幕，一步一步替你把事情做完。",
                style = PilotType.Kicker.copy(lineHeight = 24.sp),
            )
            Column(
                modifier = Modifier.padding(top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SuggestionChip(PilotIcons.Cart, "看看购物车有没有降价商品") {
                    draft = "看看购物车有没有降价商品"
                }
                SuggestionChip(PilotIcons.Sliders, "在 Android 13 里打开设置") {
                    draft = "在 Android 13 里打开设置"
                }
                SuggestionChip(PilotIcons.Clock, "每 30 分钟帮我检查一次") {
                    draft = "每 30 分钟帮我检查一次购物车有没有降价"
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // The composer is pinned above the keyboard and navigation bar. Because
    // the content column above fills the height, it can scroll on small screens.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PilotColors.Paper.copy(alpha = 0.92f))
            .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
    ) {
        VmContextRow(
            targetLabel = targetVmLabel,
            onChooseVm = onChooseVm,
            onSelfOperate = onSelfOperate,
        )
        ComposerPill(
            value = draft,
            onValueChange = { draft = it },
            placeholder = "今天想让虚拟手机做什么？",
            onSend = {
                val text = draft.trim()
                if (text.isNotEmpty()) {
                    draft = ""
                    onStartTask(text)
                }
            },
        )
    }
}
}

@Composable
private fun HomeHero() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(184.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-4).dp)
                .width(236.dp)
                .height(162.dp)
                .background(
                    Brush.radialGradient(listOf(Color(0xD9B9ECDC), Color(0x00EAF6F0))),
                    CircleShape,
                ),
        )
        Canvas(
            modifier = Modifier
                .align(Alignment.Center)
                .width(232.dp)
                .height(132.dp)
                .graphicsLayer { rotationZ = -14f },
        ) {
            drawOval(
                color = Color(0x420D7A65),
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f),
                ),
            )
        }

        // Back window
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (-54).dp, y = (-6).dp)
                .size(92.dp, 126.dp)
                .graphicsLayer { rotationZ = 9f }
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFB9EAD9), Color(0xFFE7F8F1)))),
        ) {
            Spacer(Modifier.height(42.dp))
            Box(Modifier.padding(start = 10.dp).width(32.dp).height(7.dp).background(Color.White.copy(alpha = 0.74f), CircleShape))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.padding(start = 10.dp).width(46.dp).height(7.dp).background(Color.White.copy(alpha = 0.55f), CircleShape))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.padding(start = 10.dp).width(26.dp).height(7.dp).background(Color.White.copy(alpha = 0.55f), CircleShape))
        }

        // Front window
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = 27.dp, y = (-7).dp)
                .size(110.dp, 142.dp)
                .graphicsLayer { rotationZ = -7f }
                .clip(RoundedCornerShape(22.dp))
                .background(PilotColors.White)
                .border(1.dp, Color(0xFFDDEAE3), RoundedCornerShape(22.dp))
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(28.dp).height(5.dp).background(Color(0xFF1C3A30), CircleShape))
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(13.dp).height(5.dp).background(Color(0xFFD9EAE1), CircleShape))
            }
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier
                    .width(66.dp)
                    .height(28.dp)
                    .background(
                        PilotColors.Mint,
                        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomEnd = 4.dp, bottomStart = 12.dp),
                    ),
            )
            Spacer(Modifier.height(7.dp))
            Box(
                Modifier
                    .align(Alignment.End)
                    .width(82.dp)
                    .height(24.dp)
                    .background(
                        PilotColors.Ink,
                        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 4.dp),
                    ),
            )
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(0.85f).height(5.dp).background(Color(0xFFE4EDE8), CircleShape))
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth(0.55f).height(5.dp).background(Color(0xFFE4EDE8), CircleShape))
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PilotColors.MintSoft)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PIcon(PilotIcons.Sparkle, 9.dp, PilotColors.PrimaryDeep)
                Spacer(Modifier.width(4.dp))
                Text("NestPilot", fontSize = 7.sp, lineHeight = 9.sp, color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (-67).dp, y = (-4).dp)
                .size(28.dp)
                .graphicsLayer { rotationZ = -9f }
                .clip(RoundedCornerShape(9.dp))
                .background(PilotColors.White),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(PilotIcons.Sparkle, 15.dp, PilotColors.Primary)
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = 93.dp, y = 42.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(PilotColors.Primary),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(PilotIcons.Check, 15.dp, PilotColors.Mint)
        }
    }
}

@Composable
private fun SuggestionChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(Color(0xCCFFFFFF))
            .border(1.dp, PilotColors.Line, shape)
            .clickable(onClick = onClick)
            .padding(start = 11.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(icon, 16.dp, PilotColors.Primary)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, color = PilotColors.InkSoft)
    }
}

@Composable
private fun VmContextRow(
    targetLabel: String?,
    onChooseVm: () -> Unit,
    onSelfOperate: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xCCFFFFFF))
                .border(1.dp, PilotColors.Line, RoundedCornerShape(50))
                .clickable(onClick = onChooseVm)
                .padding(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PIcon(PilotIcons.Phone, 15.dp, PilotColors.Primary)
            Spacer(Modifier.width(6.dp))
            Text(
                if (targetLabel != null) "$targetLabel · 虚拟手机" else "选择虚拟手机",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PilotColors.InkSoft,
            )
            Spacer(Modifier.width(5.dp))
            PIcon(PilotIcons.ChevronDown, 13.dp, PilotColors.InkSoft)
        }
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(PilotColors.MintSoft)
                .border(1.dp, Color(0xFFD1EADF), RoundedCornerShape(50))
                .clickable(onClick = onSelfOperate)
                .padding(start = 8.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PIcon(PilotIcons.Phone, 13.dp, PilotColors.Primary)
            Spacer(Modifier.width(4.dp))
            Text("自己操作", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
            Spacer(Modifier.width(3.dp))
            PIcon(PilotIcons.ChevronRight, 11.dp, PilotColors.PrimaryDeep)
        }
    }
}

@Composable
private fun ComposerPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(30.dp)
    val canSend = value.isNotBlank()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(PilotColors.White)
            .border(1.dp, PilotColors.Line, shape)
            .padding(start = 14.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            PIcon(PilotIcons.Plus, 21.dp, PilotColors.InkSoft)
        }
        Spacer(Modifier.width(6.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = PilotColors.Ink),
            cursorBrush = SolidColor(PilotColors.Primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 14.sp,
                            color = Color(0xFF8D9E94),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.width(6.dp))
        PIcon(PilotIcons.Mic, 20.dp, PilotColors.InkSoft)
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (canSend) PilotColors.Ink else Color(0xFFCDD7D1))
                .clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(PilotIcons.ArrowUp, 19.dp, PilotColors.White, "发送")
        }
    }
}

// ---------------------------------------------------------------------------
// Task running demonstration
// ---------------------------------------------------------------------------

private data class TaskPreview(
    val threadTitle: String,
    val stepLabel: String,
    val stepNumber: Int,
    val stepTitle: String,
    val progress: Float,
    val steps: List<String>,
    val doneSteps: Int,
    val assistantIntro: String,
)

private fun taskPreviewFor(goal: String): TaskPreview {
    val isCart = goal.contains("购物车") || goal.contains("降价")
    return if (isCart) {
        TaskPreview(
            threadTitle = "购物车里的降价商品",
            stepLabel = "第 3 / 8 步",
            stepNumber = 3,
            stepTitle = "筛选降价商品",
            progress = 0.38f,
            steps = listOf("打开购物车", "点开「降价」· 找到 3 件", "勾选商品 · 进行中"),
            doneSteps = 2,
            assistantIntro = "好，我先打开购物车，看看哪几件在降价。",
        )
    } else {
        TaskPreview(
            threadTitle = goal.take(16).trim().ifEmpty { "新任务" },
            stepLabel = "第 2 / 5 步",
            stepNumber = 2,
            stepTitle = "观察当前页面",
            progress = 0.32f,
            steps = listOf("启动目标虚拟机", "观察当前页面 · 进行中", "决定下一步"),
            doneSteps = 1,
            assistantIntro = "好，我先看看这台虚拟手机现在的页面。",
        )
    }
}

@Composable
fun PilotTaskScreen(
    goal: String,
    vmLabel: String,
    onBack: () -> Unit,
    onSelfOperate: () -> Unit,
) {
    val preview = remember(goal) { taskPreviewFor(goal) }
    val messages = remember(goal) {
        mutableStateListOf(
            DemoMessage(1L, MessageRole.USER, goal),
            DemoMessage(2L, MessageRole.ASSISTANT, preview.assistantIntro),
        )
    }
    val nextMessageId = remember(goal) { mutableStateOf(3L) }
    var instruction by remember { mutableStateOf("") }
    var paused by remember { mutableStateOf(false) }
    var stopped by remember { mutableStateOf(false) }
    val threadScroll = rememberScrollState()

    LaunchedEffect(messages.size) {
        delay(80)
        threadScroll.animateScrollTo(threadScroll.maxValue)
    }

    fun addInstruction() {
        val text = instruction.trim()
        if (text.isEmpty()) return
        instruction = ""
        val id = nextMessageId.value
        nextMessageId.value = id + 3
        messages.add(DemoMessage(id, MessageRole.USER, text))
        messages.add(DemoMessage(id + 1, MessageRole.SYSTEM, "已收到 · 下一步生效"))
        messages.add(DemoMessage(id + 2, MessageRole.ASSISTANT, "收到，我记下了。会在下一步按你的补充调整。"))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Title bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(start = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconButton(PilotIcons.ChevronLeft, "返回", onBack)
                Column(modifier = Modifier.padding(start = 4.dp).weight(1f)) {
                    Text(
                        preview.threadTitle,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = PilotColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (paused) PilotColors.Amber else Color(0xFF1DA987)),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("$vmLabel · ${preview.stepLabel}", fontSize = 11.sp, color = PilotColors.Muted)
                    }
                }
            }

            // Progress card on the left, floating virtual phone on the right.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 2.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskProgressCard(
                    preview = preview,
                    paused = paused,
                    vmLabel = vmLabel,
                    modifier = Modifier.weight(1f),
                    onTogglePause = { paused = !paused },
                    onStop = { stopped = true },
                    onSelfOperate = onSelfOperate,
                )
                Column(
                    modifier = Modifier.width(122.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    TaskCapsule(paused = paused, stepNumber = preview.stepNumber)
                    Spacer(Modifier.height(6.dp))
                    DemoMiniPhone(modifier = Modifier.width(120.dp).height(214.dp))
                }
            }

            // Conversation thread
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(threadScroll)
                    .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                messages.forEach { message ->
                    when (message.role) {
                        MessageRole.USER -> UserBubble(message.text)
                        MessageRole.ASSISTANT -> AssistantBubble(message.text)
                        MessageRole.SYSTEM -> DeliveryLine(message.text)
                    }
                }
            }

            // Composer: new instructions apply at the next step.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
            ) {
                ComposerPill(
                    value = instruction,
                    onValueChange = { instruction = it },
                    placeholder = "补充要求，下一步生效…",
                    onSend = { addInstruction() },
                )
            }
        }

        if (stopped) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x57101B16))
                    .clickable(interactionSource = scrimInteraction, indication = null, onClick = {}),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(PilotColors.White)
                    .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(PilotColors.AmberSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        PIcon(PilotIcons.Stop, 17.dp, Color(0xFFA56A1B))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text("任务已取消", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                        Text(
                            "$vmLabel · 停在第 ${preview.stepNumber} 步",
                            fontSize = 11.sp,
                            color = PilotColors.Muted,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    PilotTag("未提交订单", PilotColors.AmberSoft, Color(0xFF95611C))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "悬浮窗已收起，虚拟机在 Nestbox 中保持运行并停在当前页面。你可以直接接手，或返回对话。",
                    style = PilotType.Body,
                )
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PilotColors.Ink)
                        .clickable(onClick = onSelfOperate),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PIcon(PilotIcons.Phone, 16.dp, PilotColors.White)
                        Spacer(Modifier.width(7.dp))
                        Text("自己操作 $vmLabel", style = PilotType.Button.copy(fontSize = 14.sp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onBack)
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text("返回对话", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
                }
            }
        }
    }
}

@Composable
private fun TaskProgressCard(
    preview: TaskPreview,
    paused: Boolean,
    vmLabel: String,
    modifier: Modifier = Modifier,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onSelfOperate: () -> Unit,
) {
    Column(
        modifier = modifier
            .pilotCard(RoundedCornerShape(22.dp), borderColor = Color(0xFFDEECE4), elevation = 3.dp)
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (paused) PilotColors.Amber else Color(0xFF16A989)),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (paused) "已暂停 · $vmLabel" else "正在操作 · $vmLabel",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.PrimaryDeep,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            preview.stepLabel,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            color = PilotColors.Primary,
        )
        Text(
            preview.stepTitle,
            fontSize = 15.5.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Bold,
            color = PilotColors.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp, bottom = 6.dp),
        )
        PilotProgressBar(
            progress = preview.progress,
            modifier = Modifier.fillMaxWidth(),
            height = 5.dp,
        )
        Spacer(Modifier.height(8.dp))
        preview.steps.forEachIndexed { index, text ->
            val done = index < preview.doneSteps
            val current = index == preview.doneSteps
            Row(
                modifier = Modifier.padding(bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (done) {
                    PIcon(PilotIcons.Check, 10.dp, Color(0xFF159B7F))
                } else if (paused) {
                    PIcon(PilotIcons.Pause, 10.dp, PilotColors.Amber)
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        color = PilotColors.Primary,
                        strokeWidth = 1.8.dp,
                    )
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (current && paused) text.replace("进行中", "已暂停") else text,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = if (done) Color(0xFF6F8479) else PilotColors.Ink,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        PilotDivider(color = Color(0xFFEFF5F1))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onTogglePause)
                    .padding(end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PIcon(if (paused) PilotIcons.Play else PilotIcons.Pause, 11.dp, PilotColors.InkSoft)
                Spacer(Modifier.width(3.dp))
                Text(if (paused) "继续" else "暂停", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.InkSoft)
            }
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onStop)
                    .padding(top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PIcon(PilotIcons.Stop, 10.dp, PilotColors.InkSoft)
                Spacer(Modifier.width(3.dp))
                Text("停止", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.InkSoft)
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSelfOperate)
                    .padding(start = 3.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("自己操作", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
                Spacer(Modifier.width(2.dp))
                PIcon(PilotIcons.ChevronRight, 11.dp, PilotColors.PrimaryDeep)
            }
        }
    }
}

@Composable
private fun TaskCapsule(paused: Boolean, stepNumber: Int) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xF210231D))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (paused) Color(0xFFF3C36D) else Color(0xFF7CE3CA)),
        )
        Spacer(Modifier.width(5.dp))
        Text(if (paused) "已暂停" else "AI 操作中", fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF2FCF8))
        Spacer(Modifier.width(5.dp))
        Text("第 $stepNumber 步", fontSize = 10.sp, lineHeight = 14.sp, color = Color(0xA3F2FCF8))
    }
}

/** A small non-interactive preview of the guest cart for the task mock-up. */
@Composable
private fun DemoMiniPhone(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(PilotColors.White)
            .border(2.dp, Color(0xDBFFFFFF), RoundedCornerShape(22.dp))
            .padding(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("6:48", fontSize = 5.5.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, color = Color(0xFF233F34))
            Spacer(Modifier.weight(1f))
            Text("▂▄▆  ⌁", fontSize = 5.sp, lineHeight = 7.sp, color = Color(0xFF233F34))
        }
        Spacer(Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("购物车", fontSize = 8.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17372B))
            Spacer(Modifier.weight(1f))
            Text("···", fontSize = 8.sp, lineHeight = 10.sp, color = Color(0xFF587165))
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFFEDF8F3))
                .padding(horizontal = 5.dp, vertical = 3.dp),
        ) {
            Text("已筛选：2 件降价商品", fontSize = 5.5.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, color = PilotColors.Primary)
        }
        Spacer(Modifier.height(3.dp))
        MiniGood("手冲咖啡", "中度烘焙 · 10 包", "¥140", Color(0xFFEBD4B8), Color(0xFFC29D7D))
        MiniGood("香薰蜡烛", "雪松 · 180g", "¥128", Color(0xFFD5E9E1), Color(0xFF86B8A6))
        Spacer(Modifier.weight(1f))
        PilotDivider(color = Color(0xFFEEF4F0))
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("¥268", fontSize = 7.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF193A2E))
                Text("共 2 件 · 已减 ¥32", fontSize = 5.sp, lineHeight = 7.sp, color = Color(0xFF97A89E))
            }
            Text(
                "去结算",
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PilotColors.Ink)
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                fontSize = 6.5.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.White,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Text("‹", fontSize = 8.sp, lineHeight = 9.sp, color = Color(0xFF6D8277))
            Text("○", fontSize = 6.sp, lineHeight = 9.sp, color = Color(0xFF6D8277))
            Text("□", fontSize = 6.sp, lineHeight = 9.sp, color = Color(0xFF6D8277))
        }
    }
}

@Composable
private fun MiniGood(name: String, sub: String, price: String, light: Color, dark: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Brush.linearGradient(listOf(light, dark))),
        )
        Spacer(Modifier.width(5.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontSize = 6.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D3B30), maxLines = 1)
            Text(sub, fontSize = 5.sp, lineHeight = 7.sp, color = Color(0xFF8C9E94), maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(price, fontSize = 6.8.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17372B))
            Text("已选", fontSize = 5.sp, lineHeight = 7.sp, color = Color(0xFF93A59B))
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(
            modifier = Modifier
                .widthIn(max = 306.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp))
                .background(Color(0xFFDDF5EB))
                .border(1.dp, Color(0xFFC8ECDD), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(text, fontSize = 14.sp, lineHeight = 22.sp, color = Color(0xFF153B2E))
        }
    }
}

@Composable
private fun AssistantBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.size(22.dp)) {
            PilotBrandMark(22.dp)
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("NestPilot", fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.InkSoft)
                Spacer(Modifier.width(6.dp))
                Text("刚刚", fontSize = 10.5.sp, lineHeight = 14.sp, color = PilotColors.Faint)
            }
            Spacer(Modifier.height(3.dp))
            Text(text, fontSize = 14.5.sp, lineHeight = 23.5.sp, color = Color(0xFF1B3329))
        }
    }
}

@Composable
private fun DeliveryLine(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(PilotIcons.Check, 10.dp, Color(0xFF4A8373))
        Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 10.5.sp, lineHeight = 14.sp, color = Color(0xFF4A8373))
    }
}
