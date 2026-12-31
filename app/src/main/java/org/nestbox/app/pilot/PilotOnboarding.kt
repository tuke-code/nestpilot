// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// First-run introduction (skippable) and the mandatory preparation checklist
// that leads into chat: device checks, a running virtual phone and a model.
// Everything can be revisited later from the drawer.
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.nestbox.app.DeviceChecks

private data class OnboardingSlide(
    val title: String,
    val body: String,
    val bullets: List<String>,
    val art: Int,
)

private val onboardingSlides = listOf(
    OnboardingSlide(
        title = "把虚拟手机的事，\n交给 AI 操作员",
        body = "说出你的目标，它会用支持工具调用的本地或云端模型，在选中的虚拟机里打开应用、点按、输入并读取屏幕。",
        bullets = listOf(
            "只操作虚拟机，不碰宿主 App 和账号",
            "对话开始后，左上角显示可拖动的实时小窗",
            "点一下小窗即可查看完整虚拟机画面",
        ),
        art = 0,
    ),
    OnboardingSlide(
        title = "先准备一台\n虚拟手机",
        body = "用 Android 系统镜像创建虚拟手机，再启动它。不同 Android 版本可以并存，最多同时运行 3 台。",
        bullets = listOf("管理 ROM：导入文件或下载官方 ROM", "创建、启动、停止、删除虚拟机（对话页也可直接开关机）", "对话页可选目标，「自己操作」可启动并打开"),
        art = 1,
    ),
    OnboardingSlide(
        title = "选一个模型，\n然后开始",
        body = "本地模型直接下载到手机，离线可用；也可以接入自己的云端 API Key，选择服务商并选择模型。",
        bullets = listOf("新任务的默认模型可以随时更换", "只用本地模型，不静默上传", "连接时检查端点和 API Key"),
        art = 2,
    ),
)

@Composable
fun PilotOnboardingScreen(
    onSkip: () -> Unit,
    onStartSetup: () -> Unit,
    onOpenLanguage: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { onboardingSlides.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == onboardingSlides.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(46.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PilotBrandMark(28.dp)
            Spacer(Modifier.width(8.dp))
            Text("机巧", style = PilotType.Brand)
            Spacer(Modifier.weight(1f))
            RoundIconButton(
                icon = PilotIcons.Globe,
                contentDescription = "语言",
                onClick = onOpenLanguage,
                size = 34.dp,
                iconSize = 17.dp,
                background = PilotColors.MintSoft,
                tint = PilotColors.PrimaryDeep,
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text("跳过", fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Muted)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
            val slide = onboardingSlides[page]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(2.dp))
                OnboardingArt(slide.art)
                Spacer(Modifier.height(14.dp))
                Text(
                    slide.title,
                    fontSize = 28.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.Ink,
                    letterSpacing = (-0.4).sp,
                )
                Spacer(Modifier.height(9.dp))
                Text(slide.body, fontSize = 14.sp, lineHeight = 23.sp, color = Color(0xFF50685D))
                Spacer(Modifier.height(12.dp))
                slide.bullets.forEach { bullet ->
                    Row(
                        modifier = Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(PilotColors.Mint),
                            contentAlignment = Alignment.Center,
                        ) {
                            PIcon(PilotIcons.Check, 10.dp, PilotColors.Primary)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(bullet, fontSize = 12.5.sp, lineHeight = 18.sp, color = Color(0xFF3F5B4F))
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(onboardingSlides.size) { index ->
                val selected = pagerState.currentPage == index
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(6.dp)
                        .width(if (selected) 22.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (selected) PilotColors.Primary else Color(0xFFD5E4DC)),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(PilotColors.Primary)
                .clickable {
                    if (isLast) {
                        onStartSetup()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (isLast) "开始准备" else "下一步",
                style = PilotType.Button.copy(fontSize = 15.sp),
            )
            if (!isLast) {
                Spacer(Modifier.width(6.dp))
                PIcon(PilotIcons.ChevronRight, 16.dp, PilotColors.White)
            }
        }
    }
}

@Composable
private fun OnboardingArt(kind: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFFE6F6EF),
                        Color(0xFFF5FAF6),
                        Color(0xFFFFFBF2),
                    ),
                ),
            )
            .border(1.dp, Color(0xFFDCEBE2), RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center,
    ) {
        when (kind) {
            0 -> WelcomeArt()
            1 -> VirtualPhoneArt()
            else -> ModelChoiceArt()
        }
    }
}

@Composable
private fun WelcomeArt() {
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(190.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0x99B7EAD9), Color(0x00DDF5EB)),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .width(232.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(PilotColors.White)
                .border(1.dp, Color(0xFFDCEAE2), RoundedCornerShape(24.dp))
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PilotBrandMark(38.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("机巧", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
                    Text("你的虚拟机操作员", fontSize = 10.sp, color = PilotColors.Muted)
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .height(34.dp)
                    .clip(
                        RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp, bottomEnd = 15.dp, bottomStart = 4.dp),
                    )
                    .background(PilotColors.Mint)
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("把购物车里的降价商品下单", fontSize = 10.5.sp, color = Color(0xFF153B2E), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PIcon(PilotIcons.Sparkle, 11.dp, PilotColors.Primary)
                Spacer(Modifier.width(5.dp))
                Text("AI 操作中 · 第 3 步", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = PilotColors.Primary)
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE6F0EA)),
                    contentAlignment = Alignment.Center,
                ) {
                    PIcon(PilotIcons.Play, 9.dp, PilotColors.PrimaryDeep)
                }
            }
        }
    }
}

@Composable
private fun VirtualPhoneArt() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PilotTag("系统镜像", PilotColors.White, PilotColors.PrimaryDeep, fontSize = 10.sp, horizontalPadding = 10.dp, verticalPadding = 4.dp)
        Spacer(Modifier.height(9.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ArtPhone("Android 13", "运行中", PilotColors.Primary, PilotColors.Mint, accent = true)
            ArtPhone("Android 11", "已停止", PilotColors.Amber, PilotColors.AmberSoft, accent = false)
        }
    }
}

@Composable
private fun ArtPhone(version: String, status: String, statusColor: Color, statusBg: Color, accent: Boolean) {
    Column(
        modifier = Modifier
            .width(130.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(PilotColors.White)
            .border(
                1.dp,
                if (accent) Color(0xFF8CCFBC) else Color(0xFFE0EBE4),
                RoundedCornerShape(22.dp),
            )
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (accent) PilotColors.Mint else PilotColors.MintSoft),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Phone, 15.dp, PilotColors.Primary)
            }
            Spacer(Modifier.width(7.dp))
            Text(version, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink, maxLines = 1)
        }
        Spacer(Modifier.height(11.dp))
        Box(Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(13.dp)).background(if (accent) Color(0xFFEDF9F3) else Color(0xFFF7F9F7))) {
            Column(modifier = Modifier.padding(9.dp)) {
                Box(Modifier.fillMaxWidth(0.66f).height(6.dp).clip(CircleShape).background(if (accent) PilotColors.MintStrong else Color(0xFFDDE7E1)))
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth(0.85f).height(5.dp).clip(CircleShape).background(Color(0xFFE6EEE9)))
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.5f).height(5.dp).clip(CircleShape).background(Color(0xFFE6EEE9)))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(4.dp))
            Text(status, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = statusColor)
            Spacer(Modifier.weight(1f))
            PIcon(if (accent) PilotIcons.Pause else PilotIcons.Play, 11.dp, PilotColors.Muted)
        }
    }
}

@Composable
private fun ModelChoiceArt() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtModelCard(
            icon = PilotIcons.Phone,
            title = "本地模型",
            detail = "下载到手机",
            foot = "离线可用",
            tint = PilotColors.Primary,
        )
        ArtModelCard(
            icon = PilotIcons.Cloud,
            title = "云端模型",
            detail = "自备 API Key",
            foot = "多家服务商",
            tint = Color(0xFF4F6A82),
        )
    }
}

@Composable
private fun ArtModelCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    foot: String,
    tint: Color,
) {
    Column(
        modifier = Modifier
            .width(138.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(PilotColors.White)
            .border(1.dp, Color(0xFFDCEAE2), RoundedCornerShape(22.dp))
            .padding(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(PilotColors.MintSoft),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(icon, 20.dp, tint)
        }
        Spacer(Modifier.height(11.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
        Text(detail, fontSize = 10.5.sp, color = PilotColors.Muted, modifier = Modifier.padding(top = 3.dp))
        Spacer(Modifier.height(10.dp))
        PilotTag(foot, PilotColors.MintSoft, PilotColors.PrimaryDeep, fontSize = 9.5.sp, horizontalPadding = 8.dp, verticalPadding = 4.dp)
    }
}

@Composable
fun PilotSetupScreen(
    vmCount: Int,
    vmRunning: Boolean,
    vmName: String?,
    vmStatus: String?,
    state: PilotAppState,
    checks: List<DeviceChecks.Check>,
    checksLoaded: Boolean,
    notificationsGranted: Boolean,
    onOpenChecks: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenPhones: () -> Unit,
    onOpenRoms: () -> Unit,
    onOpenModels: () -> Unit,
    onEnterChat: () -> Unit,
    onOpenLanguage: () -> Unit,
) {
    val defaultLocal = state.defaultLocalModel()
    val defaultCloud = state.defaultCloudEndpoint()
    val modelReady = defaultLocal != null || defaultCloud != null
    val modelSummary = when {
        defaultLocal != null -> "${defaultLocal.name} · 本地 · 离线"
        defaultCloud != null -> "${defaultCloud.name} · ${defaultCloud.modelId} · 云端"
        else -> "还没有可用的模型"
    }
    val checksComplete = pilotChecksComplete(checksLoaded, checks)
    val gate = pilotSetupGate(checksLoaded, checksComplete, vmCount > 0, modelReady)
    val ready = gate == PilotSetupGate.READY

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                PilotBrandMark(28.dp)
                Spacer(Modifier.width(8.dp))
                Text("机巧", style = PilotType.Brand)
            }
            RoundIconButton(
                icon = PilotIcons.Globe,
                contentDescription = "语言",
                onClick = onOpenLanguage,
                size = 36.dp,
                iconSize = 18.dp,
                background = PilotColors.MintSoft,
                tint = PilotColors.PrimaryDeep,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            PilotTag("准备清单", PilotColors.MintSoft, PilotColors.Primary, fontSize = 10.5.sp, horizontalPadding = 10.dp, verticalPadding = 5.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                "开始之前，\n准备好三件事",
                style = PilotType.H1,
                lineHeight = 38.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "先确认这台手机能运行虚拟机，再准备一台虚拟手机并配置模型；全部就绪后就可以进入对话。",
                style = PilotType.Body.copy(color = Color(0xFF50685D)),
            )
            Spacer(Modifier.height(18.dp))
            if (!notificationsGranted) {
                SetupNotificationPermissionCard(onOpenNotificationSettings)
                Spacer(Modifier.height(12.dp))
            }
            SetupDeviceChecksCard(
                checks = checks,
                loaded = checksLoaded,
                onOpenChecks = onOpenChecks,
            )
            Spacer(Modifier.height(12.dp))
            SetupStepCard(
                number = "2",
                title = "虚拟手机",
                status = when {
                    vmRunning -> "已就绪"
                    vmCount > 0 -> "待启动"
                    else -> "未准备"
                },
                statusColor = when {
                    vmRunning -> PilotColors.Primary
                    vmCount > 0 -> PilotColors.Amber
                    else -> PilotColors.Muted
                },
                statusBackground = when {
                    vmRunning -> PilotColors.Mint
                    vmCount > 0 -> PilotColors.AmberSoft
                    else -> Color(0xFFF1F5F2)
                },
                description = when {
                    vmRunning -> "${vmName ?: "虚拟手机"} 正在运行。现在可以在对话里选择它，或者直接点「交给 AI」。"
                    vmCount > 0 -> "已创建 ${vmName ?: "一台虚拟手机"}，当前${vmStatus ?: "已停止"}。进入对话时会自动启动，无需先手动点启动。"
                    else -> "还没有虚拟手机。先到 ROM 管理里导入或下载一个 Android 系统镜像，然后创建一台；进入对话时会自动启动。"
                },
                actionLabel = if (vmCount > 0) "管理虚拟手机" else "准备虚拟手机",
                onAction = onOpenPhones,
                secondaryLabel = if (vmCount == 0) "管理 ROM" else null,
                onSecondary = onOpenRoms,
            )
            Spacer(Modifier.height(12.dp))
            SetupStepCard(
                number = "3",
                title = "模型",
                status = if (modelReady) "已配置" else "未配置",
                statusColor = if (modelReady) PilotColors.Primary else PilotColors.Coral,
                statusBackground = if (modelReady) PilotColors.Mint else PilotColors.CoralSoft,
                description = if (modelReady) {
                    "新任务默认使用：$modelSummary。也可以添加更多云端端点或下载本地模型。"
                } else {
                    "还没有模型。选一个本地模型下载到手机，或者配置自己的云端 API Key。"
                },
                actionLabel = "配置模型",
                onAction = onOpenModels,
            )
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.Top) {
                PIcon(PilotIcons.Shield, 14.dp, Color(0xFF5B8B79))
                Spacer(Modifier.width(7.dp))
                Text(
                    "这些准备只在你的手机上完成。之后可随时回到「虚拟手机」或「模型设置」修改。",
                    fontSize = 10.5.sp,
                    lineHeight = 16.5.sp,
                    color = Color(0xFF7C9085),
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        ) {
            val shape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(shape)
                    .background(if (ready) PilotColors.Primary else Color(0xFFCFDAD4))
                    .clickable(enabled = ready, onClick = onEnterChat),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PIcon(PilotIcons.Sparkle, 16.dp, PilotColors.White)
                    Spacer(Modifier.width(7.dp))
                    Text("进入对话", style = PilotType.Button.copy(fontSize = 15.sp))
                }
            }
            if (!ready) {
                Spacer(Modifier.height(8.dp))
                Text(
                    when (gate) {
                        PilotSetupGate.CHECKING -> "正在检查设备兼容性，检查完成后才能继续。"
                        PilotSetupGate.CHECKS -> "先进入手机检查，把全部项目处理为正常后才能继续。"
                        PilotSetupGate.VIRTUAL_PHONE -> "先创建一台虚拟手机，按钮就可以点了。"
                        PilotSetupGate.MODEL -> "配置一个模型后继续。"
                        PilotSetupGate.READY -> ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFF84968C),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SetupStepCard(
    number: String,
    title: String,
    status: String,
    statusColor: Color,
    statusBackground: Color,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pilotCard(RoundedCornerShape(22.dp), borderColor = Color(0xFFDEECE4), elevation = 2.dp)
            .padding(15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(PilotColors.Mint),
                contentAlignment = Alignment.Center,
            ) {
                Text(number, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
            }
            Spacer(Modifier.width(9.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink, modifier = Modifier.weight(1f))
            PilotTag(status, statusBackground, statusColor, fontSize = 9.5.sp, verticalPadding = 4.dp)
        }
        Spacer(Modifier.height(10.dp))
        Text(description, fontSize = 12.sp, lineHeight = 19.sp, color = Color(0xFF536A5E))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(PilotColors.Ink)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(actionLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PilotColors.White)
                Spacer(Modifier.width(3.dp))
                PIcon(PilotIcons.ChevronRight, 11.dp, PilotColors.White)
            }
            if (secondaryLabel != null && onSecondary != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PilotColors.MintSoft)
                        .border(1.dp, Color(0xFFCDE9DE), RoundedCornerShape(50))
                        .clickable(onClick = onSecondary)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    Text(secondaryLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
                }
            }
        }
    }
}
