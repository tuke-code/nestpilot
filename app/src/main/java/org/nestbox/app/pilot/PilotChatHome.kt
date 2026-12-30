// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Real model chat for NestPilot. The home screen shows a greeting when the
// current session is empty and a message thread afterwards. Text and images
// are sent directly to the selected cloud provider, or to the installed
// LiteRT-LM model on-device. Attachments are copied into private app storage.
package org.nestbox.app.pilot

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PilotChatHomeScreen(
    state: PilotAppState,
    targetVmLabel: String?,
    onOpenMenu: () -> Unit,
    onChooseVm: () -> Unit,
    onSelfOperate: () -> Unit,
    onOpenModelSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    var draft by remember { mutableStateOf("") }
    val draftAttachments = remember { mutableStateListOf<ChatAttachment>() }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun addAttachment(uri: Uri) {
        if (draftAttachments.size >= 4) {
            toast("一条消息最多添加 4 个附件")
            return
        }
        importing = true
        scope.launch {
            try {
                val attachment = ChatAttachments.importUri(context, uri)
                if (draftAttachments.size >= 4) {
                    ChatAttachments.delete(attachment)
                    toast("一条消息最多添加 4 个附件")
                } else {
                    draftAttachments += attachment
                }
            } catch (e: AttachmentImportException) {
                toast(e.message ?: "无法添加附件")
            } catch (_: Exception) {
                toast("无法读取这个附件")
            } finally {
                importing = false
            }
        }
    }

    fun removeDraftAttachment(attachment: ChatAttachment) {
        draftAttachments.remove(attachment)
        scope.launch { ChatAttachments.delete(attachment) }
    }

    fun startNewChat() {
        if (state.chatSending) {
            toast("当前回复还没结束，请稍候")
            return
        }
        if (!state.clearChat()) return
        draft = ""
        if (draftAttachments.isNotEmpty()) {
            val toDelete = draftAttachments.toList()
            draftAttachments.clear()
            scope.launch { toDelete.forEach { ChatAttachments.delete(it) } }
        }
    }

    fun send() {
        if (state.chatSending || importing) return
        if (!state.hasChatModel()) {
            toast("请先选择一个模型")
            showModelSheet = true
            return
        }
        val error = state.sendChatMessage(draft, draftAttachments.toList())
        if (error != null) {
            toast(error)
        } else {
            draft = ""
            draftAttachments.clear()
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) addAttachment(uri)
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addAttachment(uri)
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
        if (bitmap != null) {
            if (draftAttachments.size >= 4) {
                toast("一条消息最多添加 4 个附件")
            } else {
                importing = true
                scope.launch {
                    try {
                        val attachment = ChatAttachments.importCameraBitmap(context, bitmap)
                        if (draftAttachments.size >= 4) {
                            ChatAttachments.delete(attachment)
                            toast("一条消息最多添加 4 个附件")
                        } else {
                            draftAttachments += attachment
                        }
                    } catch (e: AttachmentImportException) {
                        toast(e.message ?: "无法保存拍摄的照片")
                    } catch (_: Exception) {
                        toast("无法保存拍摄的照片")
                    } finally {
                        importing = false
                    }
                }
            }
        }
    }

    LaunchedEffect(
        state.chatMessages.size,
        state.chatMessages.lastOrNull()?.pending,
        state.chatMessages.lastOrNull()?.text,
    ) {
        if (state.chatMessages.isNotEmpty()) {
            delay(80)
            scroll.animateScrollTo(scroll.maxValue)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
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
            RoundIconButton(PilotIcons.Edit, "新建对话", onClick = { startNewChat() })
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll),
        ) {
            if (state.chatMessages.isEmpty()) {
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
                        Text(
                            "虚拟手机里的 AI 操作员",
                            fontSize = 11.5.sp,
                            color = PilotColors.Primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("你好，我是 NestPilot", style = PilotType.H1)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "把问题交给我，也可以描述你想做的事。\n我会用你选择的模型来回答。",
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
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    state.chatMessages.forEach { message ->
                        ChatMessageItem(message)
                        Spacer(Modifier.height(15.dp))
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PilotColors.Paper.copy(alpha = 0.95f))
                .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
        ) {
            VmContextRow(
                targetLabel = targetVmLabel,
                onChooseVm = onChooseVm,
                onSelfOperate = onSelfOperate,
            )
            if (draftAttachments.isNotEmpty()) {
                AttachmentStrip(
                    attachments = draftAttachments,
                    alignEnd = false,
                    imageSize = 64.dp,
                    onRemove = { removeDraftAttachment(it) },
                )
                Spacer(Modifier.height(7.dp))
            }
            RealChatComposer(
                value = draft,
                onValueChange = { draft = it },
                placeholder = "尽管问，或做个任务…",
                modelLabel = state.currentChatModelLabel(),
                plusEnabled = !state.chatSending && !importing,
                importing = importing,
                modelEnabled = !state.chatSending && !importing,
                canSend = (draft.isNotBlank() || draftAttachments.isNotEmpty()) && !importing,
                sending = state.chatSending,
                onPlus = { showAttachmentSheet = true },
                onModel = { showModelSheet = true },
                onSend = { send() },
            )
        }
    }

    if (showAttachmentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentSheet = false },
            containerColor = PilotColors.Surface,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        ) {
            AttachmentPickerSheet(
                onCamera = {
                    showAttachmentSheet = false
                    takePicture.launch(null)
                },
                onAlbum = {
                    showAttachmentSheet = false
                    pickImage.launch("image/*")
                },
                onFile = {
                    showAttachmentSheet = false
                    pickFile.launch(arrayOf("*/*"))
                },
            )
        }
    }

    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelSheet = false },
            containerColor = PilotColors.Paper,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        ) {
            ModelPickerSheet(
                state = state,
                onDismiss = { showModelSheet = false },
                onOpenSettings = {
                    showModelSheet = false
                    onOpenModelSettings()
                },
            )
        }
    }
}

@Composable
private fun ChatMessageItem(message: ChatMessage) {
    if (message.role == ChatRole.USER) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            if (message.attachments.isNotEmpty()) {
                AttachmentStrip(
                    attachments = message.attachments,
                    alignEnd = true,
                    imageSize = 150.dp,
                )
                if (message.text.isNotBlank()) Spacer(Modifier.height(6.dp))
            }
            if (message.text.isNotBlank()) {
                val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
                Box(
                    modifier = Modifier
                        .widthIn(max = 306.dp)
                        .clip(shape)
                        .background(Color(0xFFDDF5EB))
                        .border(1.dp, Color(0xFFC8ECDD), shape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(message.text, fontSize = 14.sp, lineHeight = 22.sp, color = Color(0xFF153B2E))
                }
            }
        }
        return
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(modifier = Modifier.size(24.dp)) {
            PilotBrandMark(24.dp)
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("NestPilot", fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.InkSoft)
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        message.pending -> "正在回复"
                        message.error -> "请求未完成"
                        else -> "刚刚"
                    },
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = if (message.error) PilotColors.Coral else PilotColors.Faint,
                )
            }
            Spacer(Modifier.height(4.dp))
            if (message.pending) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = PilotColors.Primary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("正在思考…", fontSize = 13.sp, color = PilotColors.Muted)
                }
            } else {
                Text(
                    message.text,
                    fontSize = 14.5.sp,
                    lineHeight = 23.5.sp,
                    color = if (message.error) PilotColors.Coral else Color(0xFF1B3329),
                )
            }
        }
    }
}

@Composable
private fun AttachmentStrip(
    attachments: List<ChatAttachment>,
    alignEnd: Boolean,
    imageSize: Dp,
    onRemove: ((ChatAttachment) -> Unit)? = null,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            attachments.forEach { attachment ->
                if (attachment.kind == ChatAttachmentKind.IMAGE) {
                    ImageAttachmentTile(attachment, imageSize, onRemove)
                } else {
                    FileAttachmentTile(attachment, onRemove)
                }
            }
        }
    }
}

@Composable
private fun ImageAttachmentTile(
    attachment: ChatAttachment,
    imageSize: Dp,
    onRemove: ((ChatAttachment) -> Unit)?,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(imageSize)
            .clip(shape)
            .background(Color(0xFFE8F1EC))
            .border(1.dp, PilotColors.Line, shape),
    ) {
        val preview = remember(attachment.path) { ChatAttachments.preview(attachment.path, 360) }
        if (preview != null) {
            Image(
                bitmap = preview,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PIcon(PilotIcons.Image, 22.dp, PilotColors.Muted)
            }
        }
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC12231D))
                    .clickable { onRemove(attachment) },
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Close, 11.dp, PilotColors.White, "移除 ${attachment.name}")
            }
        }
    }
}

@Composable
private fun FileAttachmentTile(
    attachment: ChatAttachment,
    onRemove: ((ChatAttachment) -> Unit)?,
) {
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(PilotColors.Surface)
            .border(1.dp, PilotColors.Line, shape)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(PilotIcons.File, 17.dp, PilotColors.Primary)
        Spacer(Modifier.width(7.dp))
        Column(modifier = Modifier.widthIn(max = 170.dp)) {
            Text(
                attachment.name,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = PilotColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatAttachmentSize(attachment.sizeBytes),
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                color = PilotColors.Muted,
            )
        }
        if (onRemove != null) {
            Spacer(Modifier.width(5.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable { onRemove(attachment) },
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Close, 12.dp, PilotColors.Muted, "移除 ${attachment.name}")
            }
        }
    }
}

@Composable
private fun RealChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modelLabel: String,
    plusEnabled: Boolean,
    importing: Boolean,
    modelEnabled: Boolean,
    canSend: Boolean,
    sending: Boolean,
    onPlus: () -> Unit,
    onModel: () -> Unit,
    onSend: () -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PilotColors.White)
            .border(1.dp, PilotColors.Line, shape)
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = !sending,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 24.dp, max = 132.dp)
                .padding(horizontal = 2.dp),
            singleLine = false,
            maxLines = 5,
            textStyle = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = PilotColors.Ink),
            cursorBrush = SolidColor(PilotColors.Primary),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = Color(0xFF8D9E94),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF0F4F2))
                    .clickable(enabled = plusEnabled, onClick = onPlus),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.Plus, 21.dp, PilotColors.InkSoft, "添加附件")
            }
            if (importing) {
                Spacer(Modifier.width(6.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    color = PilotColors.Muted,
                    strokeWidth = 1.8.dp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFF0F4F2))
                    .clickable(enabled = modelEnabled, onClick = onModel)
                    .padding(start = 10.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modelLabel,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (modelEnabled) PilotColors.InkSoft else PilotColors.Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
                Spacer(Modifier.width(2.dp))
                PIcon(PilotIcons.ChevronDown, 13.dp, PilotColors.Muted)
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (canSend && !sending) PilotColors.Ink else Color(0xFFCDD7D1))
                    .clickable(enabled = canSend && !sending, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                if (sending) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PilotColors.White, strokeWidth = 2.dp)
                } else {
                    PIcon(PilotIcons.ArrowUp, 20.dp, PilotColors.White, "发送")
                }
            }
        }
    }
}

@Composable
private fun AttachmentPickerSheet(
    onCamera: () -> Unit,
    onAlbum: () -> Unit,
    onFile: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
    ) {
        Text(
            "添加附件",
            style = PilotType.CardTitle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "图片和文本文件会保存在本机；最多添加 4 个附件。",
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AttachmentOption(PilotIcons.Camera, "拍照", Modifier.weight(1f), onCamera)
            AttachmentOption(PilotIcons.Image, "相册", Modifier.weight(1f), onAlbum)
            AttachmentOption(PilotIcons.File, "文件", Modifier.weight(1f), onFile)
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun AttachmentOption(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .height(92.dp)
            .clip(shape)
            .background(PilotColors.SurfaceSoft)
            .border(1.dp, PilotColors.Line, shape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PIcon(icon, 25.dp, PilotColors.Ink)
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Ink)
    }
}

@Composable
private fun ModelPickerSheet(
    state: PilotAppState,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
    ) {
        Text("选择模型", style = PilotType.PageTitle)
        Spacer(Modifier.height(3.dp))
        Text(
            "当前对话使用的模型。选择后会同时成为新任务的默认模型。",
            style = PilotType.Micro,
        )
        Spacer(Modifier.height(12.dp))
        if (state.installedModels.isNotEmpty()) {
            Text("本地模型", style = PilotType.Label, modifier = Modifier.padding(start = 2.dp, bottom = 5.dp))
            state.installedModels.forEach { model ->
                ModelOptionRow(
                    title = model.name,
                    subtitle = "${model.licenseId} · ${formatModelSize(model.sizeBytes)} · 本地离线",
                    icon = PilotIcons.Phone,
                    badge = "本地",
                    selected = state.isDefault(model.id),
                    enabled = true,
                    onClick = {
                        state.setDefaultLocal(model.id)
                        onDismiss()
                    },
                )
                Spacer(Modifier.height(5.dp))
            }
            Spacer(Modifier.height(6.dp))
        }
        if (state.cloudEndpoints.isNotEmpty()) {
            Text("云端模型", style = PilotType.Label, modifier = Modifier.padding(start = 2.dp, bottom = 5.dp))
            state.cloudEndpoints.forEach { endpoint ->
                val allowed = !state.localOnly
                ModelOptionRow(
                    title = endpoint.name,
                    subtitle = "${endpoint.provider.label} · ${endpoint.modelId}" +
                        if (!allowed) " · 已禁用（只用本地模型）" else "",
                    icon = if (endpoint.provider.protocol == CloudProtocol.ANTHROPIC_MESSAGES) PilotIcons.Cloud else PilotIcons.Sparkle,
                    badge = "云端",
                    selected = state.isDefault(endpoint.id),
                    enabled = allowed,
                    onClick = {
                        if (state.setDefaultCloud(endpoint.id)) {
                            onDismiss()
                        } else {
                            Toast.makeText(context, "已开启「只用本地模型」，请先在模型页关闭", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                Spacer(Modifier.height(5.dp))
            }
            Spacer(Modifier.height(6.dp))
        }
        if (state.installedModels.isEmpty() && state.cloudEndpoints.isEmpty()) {
            Text(
                "还没有可用模型。请先下载本地模型，或添加一个云端模型。",
                style = PilotType.BodySmall,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
        val shape = RoundedCornerShape(14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(PilotColors.MintSoft)
                .border(1.dp, Color(0xFFD5ECE2), shape)
                .clickable {
                    onDismiss()
                    onOpenSettings()
                }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PIcon(PilotIcons.Layers, 17.dp, PilotColors.Primary)
            Spacer(Modifier.width(8.dp))
            Text("管理模型 / 添加云端模型", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PilotColors.PrimaryDeep)
            Spacer(Modifier.weight(1f))
            PIcon(PilotIcons.ChevronRight, 15.dp, PilotColors.PrimaryDeep)
        }
    }
}

@Composable
private fun ModelOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) PilotColors.MintSoft else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (enabled) PilotColors.White else Color(0xFFF1F4F2)),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(icon, 17.dp, if (enabled) PilotColors.Primary else PilotColors.Faint)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) PilotColors.Ink else PilotColors.Faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = PilotColors.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            badge,
            fontSize = 9.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = pilotMuted(enabled),
        )
        if (selected) {
            Spacer(Modifier.width(5.dp))
            PIcon(PilotIcons.Check, 15.dp, PilotColors.Primary)
        }
    }
}

private fun pilotMuted(enabled: Boolean): Color = if (enabled) PilotColors.PrimaryDeep else PilotColors.Faint

private fun formatAttachmentSize(sizeBytes: Long): String = when {
    sizeBytes < 1024 -> "$sizeBytes B"
    sizeBytes < 1024 * 1024 -> "${sizeBytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0))
}
