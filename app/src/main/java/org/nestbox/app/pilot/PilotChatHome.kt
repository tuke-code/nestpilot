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

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.net.Uri
import android.speech.tts.TextToSpeech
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PilotChatHomeScreen(
    state: PilotAppState,
    targetVmLabel: String?,
    targetVmId: String?,
    targetVmState: Int?,
    reservePreviewSpace: Boolean,
    onOpenMenu: () -> Unit,
    onChooseVm: () -> Unit,
    onToggleVmPower: () -> Unit,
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
    var showTemplateSheet by remember { mutableStateOf(false) }
    var showSaveDraftTemplate by remember { mutableStateOf(false) }
    var showConversationSheet by remember { mutableStateOf(false) }
    var pendingExportText by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<PendingChatBackup?>(null) }
    var importing by remember { mutableStateOf(false) }
    var statsMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var actionLogMessageId by remember { mutableStateOf<Long?>(null) }
    val ttsReady = remember { mutableStateOf(false) }
    val tts = remember {
        TextToSpeech(context.applicationContext) { status ->
            ttsReady.value = status == TextToSpeech.SUCCESS
        }
    }
    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }

    LaunchedEffect(state.pendingChatDraft) {
        val pending = state.pendingChatDraft ?: return@LaunchedEffect
        state.pendingChatDraft = null
        draft = pending
    }

    fun toast(message: String) {
        showPilotToast(context, message)
    }

    fun copyText(text: String) {
        clipboard?.setPrimaryClip(ClipData.newPlainText("回复", text))
        toast("已复制到剪贴板")
    }

    fun speakText(text: String) {
        if (!ttsReady.value) {
            toast("语音引擎还没准备好，请稍后再试")
            return
        }
        val language = tts.setLanguage(Locale.getDefault())
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
            toast("系统语音引擎不支持当前语言")
            return
        }
        tts.stop()
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nestpilot-reply") != TextToSpeech.SUCCESS) {
            toast("无法朗读这条回复")
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val text = pendingExportText
        pendingExportText = null
        if (uri != null && text != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        val output = context.contentResolver.openOutputStream(uri)
                        if (output == null) {
                            false
                        } else {
                            output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                            true
                        }
                    } catch (_: Exception) {
                        false
                    }
                }
                toast(if (saved) "已导出全部对话" else "导出失败，请检查存储空间。")
            }
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = try {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    state.exportChatBackup(output)
                } ?: false
            } catch (_: Exception) {
                false
            }
            toast(if (saved) "已导出备份（对话和图片）" else "备份导出失败，请检查存储空间。")
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        showConversationSheet = false
        scope.launch {
            try {
                val pending = context.contentResolver.openInputStream(uri)?.use { input ->
                    state.stageChatBackup(input)
                }
                if (pending == null) {
                    toast("无法读取备份文件。")
                } else {
                    pendingImport = pending
                }
            } catch (e: ChatBackupException) {
                toast(e.message ?: "这不是有效的机巧备份。")
            } catch (_: Exception) {
                toast("无法读取备份文件。")
            }
        }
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
        if (!state.startNewConversation()) return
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
        val error = state.sendChatMessage(draft, draftAttachments.toList(), targetVmId)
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
        state.phoneTask?.plan?.size,
        state.phoneTask?.currentStep,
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
            Text("机巧", style = PilotType.Brand)
            Spacer(Modifier.weight(1f))
            RoundIconButton(
                icon = PilotIcons.Layers,
                contentDescription = "对话分支",
                onClick = {
                    if (state.chatSending) {
                        toast("当前回复还没结束，请稍候")
                    } else if (importing) {
                        toast("附件还在处理中，请稍候")
                    } else {
                        showConversationSheet = true
                    }
                },
            )
            Spacer(Modifier.width(2.dp))
            RoundIconButton(PilotIcons.Edit, "新建对话", onClick = { startNewChat() })
        }

        if (state.chatSaveFailed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFFF1EC))
                    .border(1.dp, Color(0xFFFFD6C8), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    CHAT_SAVE_FAILED_NOTICE,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = PilotColors.Coral,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll),
        ) {
            if (reservePreviewSpace && state.chatMessages.isNotEmpty()) {
                Spacer(Modifier.height(ChatPreviewReservedHeight))
            }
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
                    Text("你好，我是机巧", style = PilotType.H1)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "把问题交给我，也可以描述你想做的事。\n我会用你选择的模型来回答。",
                        style = PilotType.Kicker.copy(lineHeight = 24.sp),
                    )
                    Column(
                        modifier = Modifier.padding(top = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SuggestionChip(PilotIcons.Sparkle, "看看虚拟手机当前显示什么") {
                            draft = "看看虚拟手机当前显示什么"
                        }
                        SuggestionChip(PilotIcons.Sliders, "在 Android 13 里打开设置") {
                            draft = "在 Android 13 里打开设置"
                        }
                        SuggestionChip(PilotIcons.Clock, "打开虚拟手机上的时钟") {
                            draft = "打开虚拟手机上的时钟"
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
                    state.chatMessages.forEachIndexed { index, message ->
                        if (message.role == ChatRole.ASSISTANT && message.pending && state.phoneTask != null) {
                            AgentTaskInlineCard(
                                task = state.phoneTask!!,
                                onCancel = { state.cancelChatTask() },
                            )
                        } else {
                            ChatMessageItem(message)
                        }
                        if (message.role == ChatRole.ASSISTANT && !message.pending) {
                            Spacer(Modifier.height(2.dp))
                            AssistantActionRow(
                                message = message,
                                isLast = index == state.chatMessages.lastIndex,
                                enabled = !state.chatSending,
                                onCopy = { copyText(message.text) },
                                onSpeak = if (message.text.isNotBlank() && !message.error) {
                                    { speakText(message.text) }
                                } else {
                                    null
                                },
                                onRegenerate = {
                                    val error = state.regenerateAssistantMessage(message.id, targetVmId)
                                    if (error != null) toast(error)
                                },
                                onDelete = {
                                    val error = state.deleteAssistantRound(message.id)
                                    if (error != null) toast(error)
                                },
                                onFork = {
                                    val error = state.forkConversationFrom(message.id)
                                    if (error != null) toast(error) else toast("已创建分支")
                                },
                                onActions = if (message.phoneActions.isNotEmpty()) {
                                    { actionLogMessageId = message.id }
                                } else {
                                    null
                                },
                                onStats = if (message.metrics != null) {
                                    { statsMessage = message }
                                } else {
                                    null
                                },
                            )
                        }
                        Spacer(Modifier.height(15.dp))
                    }
                    val checkpoint = state.resumablePhoneTask?.takeIf {
                        it.conversationId == state.activeConversationId
                    }
                    if (!state.chatSending && checkpoint != null) {
                        Spacer(Modifier.height(4.dp))
                        PausedPhoneTaskCard(
                            task = checkpoint,
                            targetMatches = checkpoint.containerId == targetVmId,
                            onResume = {
                                val error = state.continuePhoneTask(targetVmId)
                                if (error != null) toast(error)
                            },
                        )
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
                targetState = targetVmState,
                onChooseVm = onChooseVm,
                onTogglePower = onToggleVmPower,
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
                onTemplates = { showTemplateSheet = true },
                onModel = { showModelSheet = true },
                onSend = { send() },
                onStop = { state.cancelChatTask() },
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

    if (showTemplateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTemplateSheet = false },
            containerColor = PilotColors.Paper,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        ) {
            TaskTemplatesSheet(
                state = state,
                draftPrompt = draft,
                onUse = { prompt ->
                    draft = prompt
                    showTemplateSheet = false
                    toast("已填入任务模板")
                },
                onSaveDraft = { showSaveDraftTemplate = true },
                onClose = { showTemplateSheet = false },
            )
        }
    }
    if (showSaveDraftTemplate) {
        val guessedName = draft.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(20)
            .orEmpty()
        TemplateEditorDialog(
            state = state,
            initialName = guessedName,
            initialPrompt = draft,
            onSaved = { showSaveDraftTemplate = false },
            onDismiss = { showSaveDraftTemplate = false },
        )
    }

    if (showConversationSheet) {
        ModalBottomSheet(
            onDismissRequest = { showConversationSheet = false },
            containerColor = PilotColors.Paper,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        ) {
            ConversationBranchesSheet(
                state = state,
                onDismiss = { showConversationSheet = false },
                onSwitch = { id ->
                    val error = state.switchConversation(id)
                    if (error != null) toast(error) else showConversationSheet = false
                },
                onDelete = { id ->
                    val error = state.deleteConversation(
                        id,
                        keepAttachmentPaths = draftAttachments
                            .mapNotNull { it.path.takeIf { path -> path.isNotBlank() } }
                            .toSet(),
                    )
                    if (error != null) {
                        toast(error)
                    } else {
                        showConversationSheet = false
                        toast("已删除对话")
                    }
                },
                onClearAll = {
                    val error = state.clearAllConversations(
                        keepAttachmentPaths = draftAttachments
                            .mapNotNull { it.path.takeIf { path -> path.isNotBlank() } }
                            .toSet(),
                    )
                    if (error != null) {
                        toast(error)
                    } else {
                        showConversationSheet = false
                        toast("已清空全部对话")
                    }
                },
                onExport = {
                    if (state.chatConversations.isEmpty()) {
                        toast("没有可导出的对话。")
                    } else {
                        pendingExportText = state.exportChatHistoryMarkdown()
                        showConversationSheet = false
                        exportLauncher.launch(chatExportFileName())
                    }
                },
                onBackup = {
                    if (state.chatConversations.isEmpty()) {
                        toast("没有可备份的对话。")
                    } else {
                        showConversationSheet = false
                        backupExportLauncher.launch(chatBackupFileName())
                    }
                },
                onImport = {
                    showConversationSheet = false
                    backupImportLauncher.launch(
                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"),
                    )
                },
                onRename = { id, title -> state.renameConversation(id, title) },
            )
        }
    }

    pendingImport?.let { backup ->
        var importBusy by remember(backup) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                if (!importBusy) {
                    backup.discard()
                    pendingImport = null
                }
            },
            containerColor = PilotColors.Surface,
            title = { Text("导入聊天备份") },
            text = {
                Column {
                    Text(
                        "备份包含 ${backup.snapshot.conversations.size} 段对话、${backup.imageCount} 张图片。",
                        style = PilotType.BodySmall,
                        translate = false,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("合并导入：保留当前对话，把备份中的对话作为新对话加入。", style = PilotType.BodySmall)
                    Spacer(Modifier.height(5.dp))
                    Text("覆盖恢复：用备份替换当前全部对话和任务检查点。此操作无法撤销。", style = PilotType.BodySmall, color = PilotColors.Coral)
                }
            },
            confirmButton = {
                Row {
                    TextButton(
                        enabled = !importBusy,
                        onClick = {
                            scope.launch {
                                importBusy = true
                                val error = state.importChatBackup(
                                    backup,
                                    merge = true,
                                    keepAttachmentPaths = draftAttachments.mapNotNull { it.path.takeIf { p -> p.isNotBlank() } }.toSet(),
                                )
                                if (error == null) {
                                    backup.discard()
                                    pendingImport = null
                                    toast("已合并导入备份")
                                } else {
                                    toast(error)
                                    importBusy = false
                                }
                            }
                        },
                    ) { Text("合并导入", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold) }
                    TextButton(
                        enabled = !importBusy,
                        onClick = {
                            scope.launch {
                                importBusy = true
                                val error = state.importChatBackup(
                                    backup,
                                    merge = false,
                                    keepAttachmentPaths = draftAttachments.mapNotNull { it.path.takeIf { p -> p.isNotBlank() } }.toSet(),
                                )
                                if (error == null) {
                                    backup.discard()
                                    pendingImport = null
                                    toast("已恢复备份")
                                } else {
                                    toast(error)
                                    importBusy = false
                                }
                            }
                        },
                    ) { Text("覆盖恢复", color = PilotColors.Coral, fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !importBusy,
                    onClick = {
                        backup.discard()
                        pendingImport = null
                    },
                ) { Text("取消", color = PilotColors.Muted) }
            },
        )
    }

    statsMessage?.let { message ->
        ModalBottomSheet(
            onDismissRequest = { statsMessage = null },
            containerColor = PilotColors.Surface,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        ) {
            ChatStatsSheet(state = state, message = message)
        }
    }

    actionLogMessageId?.let { id ->
        state.chatMessages.firstOrNull { it.id == id }?.let { message ->
            ModalBottomSheet(
                onDismissRequest = { actionLogMessageId = null },
                containerColor = PilotColors.Paper,
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            ) {
                PhoneActionLogSheet(message = message)
            }
        }
    }
}

@Composable
private fun ConversationBranchesSheet(
    state: PilotAppState,
    onDismiss: () -> Unit,
    onSwitch: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onClearAll: () -> Unit,
    onExport: () -> Unit,
    onBackup: () -> Unit,
    onImport: () -> Unit,
    onRename: (Long, String) -> String?,
) {
    val context = LocalContext.current
    var deleteTarget by remember { mutableStateOf<ChatConversation?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ChatConversation?>(null) }
    var renameText by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val needle = query.trim()
    val ordered = state.chatConversations.sortedByDescending { it.updatedAt }
    val visible = if (needle.isEmpty()) {
        ordered
    } else {
        ordered.filter { conversation ->
            conversation.title.contains(needle, ignoreCase = true) ||
                conversation.messages.any { it.text.contains(needle, ignoreCase = true) }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
    ) {
        Text(
            "对话分支",
            style = PilotType.PageTitle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "切换已有对话，或在回复下点分支按钮创建新分支；原对话会保留。",
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFF0F4F2))
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PIcon(PilotIcons.Search, 16.dp, PilotColors.Muted)
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it.take(80) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 12.5.sp, color = PilotColors.Ink),
                cursorBrush = SolidColor(PilotColors.Primary),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                "搜索标题或消息内容",
                                fontSize = 12.5.sp,
                                color = PilotColors.Faint,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                RoundIconButton(
                    icon = PilotIcons.Close,
                    contentDescription = "清空搜索",
                    onClick = { query = "" },
                    size = 28.dp,
                    iconSize = 14.dp,
                    tint = PilotColors.Muted,
                )
            }
        }
        if (state.chatConversations.isEmpty()) {
            Text(
                "还没有已保存的对话。先发送一条消息，再从回复下方创建分支。",
                style = PilotType.BodySmall,
            )
        } else if (visible.isEmpty()) {
            Text(
                "没有匹配「$needle」的对话。",
                style = PilotType.BodySmall,
                translate = false,
            )
        } else {
            visible.forEach { conversation ->
                val active = conversation.id == state.activeConversationId
                val isBranch = conversation.title.startsWith("分支")
                val shape = RoundedCornerShape(15.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 7.dp)
                        .clip(shape)
                        .background(if (active) PilotColors.MintSoft else PilotColors.Surface)
                        .border(1.dp, if (active) Color(0xFFCDE8DD) else PilotColors.Line, shape)
                        .clickable(enabled = !state.chatSending) {
                            if (active) onDismiss() else onSwitch(conversation.id)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (active) PilotColors.White else Color(0xFFF0F4F2)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PIcon(
                            if (isBranch) PilotIcons.Branch else PilotIcons.Layers,
                            16.dp,
                            if (active) PilotColors.PrimaryDeep else PilotColors.InkSoft,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            conversation.title,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = PilotColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val rounds = conversation.messages.count { it.role == ChatRole.USER }
                        val replies = conversation.messages.count { it.role == ChatRole.ASSISTANT }
                        Text(
                            "$rounds 轮 · $replies 条回复",
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = PilotColors.Muted,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    if (active) {
                        PilotTag("当前", PilotColors.Mint, Color(0xFF0B6453), fontSize = 9.5.sp, verticalPadding = 4.dp)
                    } else {
                        PIcon(PilotIcons.ChevronRight, 15.dp, PilotColors.Muted)
                    }
                    Spacer(Modifier.width(2.dp))
                    if (!state.chatSending) {
                        RoundIconButton(
                            icon = PilotIcons.Edit,
                            contentDescription = "重命名对话：${conversation.title}",
                            onClick = {
                                renameText = conversation.title
                                renameTarget = conversation
                            },
                            size = 30.dp,
                            iconSize = 15.dp,
                            tint = PilotColors.Muted,
                        )
                        RoundIconButton(
                            icon = PilotIcons.Delete,
                            contentDescription = "删除对话：${conversation.title}",
                            onClick = { deleteTarget = conversation },
                            size = 30.dp,
                            iconSize = 16.dp,
                            tint = PilotColors.Muted,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (state.chatConversations.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        "导出全部对话",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = PilotColors.PrimaryDeep,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = onBackup,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        "备份 ZIP",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = PilotColors.PrimaryDeep,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                onClick = onImport,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    "导入备份",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = PilotColors.PrimaryDeep,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (state.chatConversations.isNotEmpty()) {
                TextButton(
                    onClick = { confirmClearAll = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        "清空全部对话",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = PilotColors.Coral,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Text(
            "Markdown 导出为纯文本，不含图片文件；ZIP 备份包含对话、操作记录和图片，可在「导入备份」中恢复。",
            fontSize = 9.5.sp,
            lineHeight = 14.sp,
            color = PilotColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这段对话？") },
            text = { Text("这段对话及其任务检查点会被删除，删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        onDelete(target.id)
                    },
                ) {
                    Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消", color = PilotColors.Muted)
                }
            },
            containerColor = PilotColors.Surface,
        )
    }
    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清空全部对话？") },
            text = { Text("所有对话、分支和任务检查点都会被删除，且无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        onClearAll()
                    },
                ) {
                    Text("清空全部", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("取消", color = PilotColors.Muted)
                }
            },
            containerColor = PilotColors.Surface,
        )
    }
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名对话") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(40) },
                    label = { Text("对话名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank() && !state.chatSending,
                    onClick = {
                        val error = onRename(target.id, renameText)
                        if (error == null) {
                            renameTarget = null
                            showPilotToast(context, "已重命名对话")
                        } else {
                            showPilotToast(context, error)
                        }
                    },
                ) {
                    Text("保存", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("取消", color = PilotColors.Muted)
                }
            },
            containerColor = PilotColors.Surface,
        )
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
                    Text(
                        message.text,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        color = Color(0xFF153B2E),
                        translate = false,
                    )
                }
            }
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (message.pending) {
            if (message.text.isNotBlank()) {
                Text(
                    message.text,
                    fontSize = 14.5.sp,
                    lineHeight = 23.5.sp,
                    color = Color(0xFF1B3329),
                    translate = false,
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    color = PilotColors.Primary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    message.progress ?: if (message.text.isNotBlank()) "正在生成…" else "正在思考…",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = PilotColors.Muted,
                )
            }
        } else {
            Text(
                message.text,
                fontSize = 14.5.sp,
                lineHeight = 23.5.sp,
                color = if (message.error) PilotColors.Coral else Color(0xFF1B3329),
                translate = message.error,
            )
        }
    }
}

@Composable
private fun AssistantActionRow(
    message: ChatMessage,
    isLast: Boolean,
    enabled: Boolean,
    onCopy: () -> Unit,
    onSpeak: (() -> Unit)?,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit,
    onFork: () -> Unit,
    onActions: (() -> Unit)? = null,
    onStats: (() -> Unit)?,
) {
    var confirmRegenerate by remember(message.id) { mutableStateOf(false) }
    var confirmDelete by remember(message.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MessageActionButton(PilotIcons.Copy, "复制", enabled, onCopy)
        if (onSpeak != null) MessageActionButton(PilotIcons.Volume, "朗读", enabled, onSpeak)
        MessageActionButton(PilotIcons.Refresh, "重新生成", enabled) {
            if (isLast) onRegenerate() else confirmRegenerate = true
        }
        MessageActionButton(PilotIcons.Delete, "删除本轮", enabled) { confirmDelete = true }
        MessageActionButton(PilotIcons.Branch, "创建分支", enabled, onFork)
        if (onActions != null) MessageActionButton(PilotIcons.File, "操作记录", enabled, onActions)
        if (onStats != null) MessageActionButton(PilotIcons.Chart, "查看统计", enabled, onStats)
        val metricsText = formatChatMetrics(message.metrics)
        if (metricsText.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text(
                metricsText,
                modifier = Modifier.weight(1f),
                fontSize = 9.5.sp,
                lineHeight = 13.sp,
                color = PilotColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
    if (confirmRegenerate) {
        AlertDialog(
            onDismissRequest = { confirmRegenerate = false },
            title = { Text("重新生成这条回复？") },
            text = { Text("这条回复之后的对话也会被移除，然后重新请求模型。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRegenerate = false
                        onRegenerate()
                    },
                ) {
                    Text("重新生成", color = PilotColors.PrimaryDeep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRegenerate = false }) {
                    Text("取消", color = PilotColors.Muted)
                }
            },
            containerColor = PilotColors.Surface,
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这一轮对话？") },
            text = { Text("将删除这条模型回复和对应的用户消息。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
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
private fun MessageActionButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PIcon(icon, 16.dp, if (enabled) Color(0xFF74867C) else PilotColors.Faint, description)
    }
}

@Composable
private fun ChatStatsSheet(state: PilotAppState, message: ChatMessage) {
    val metrics = message.metrics
    val elapsed = metrics?.elapsedMs ?: 0L
    val tokens = metrics?.outputTokens
    val firstToken = metrics?.firstTokenMs
    val rounds = state.chatMessages.count { it.role == ChatRole.USER }
    val replies = state.chatMessages.filter { it.role == ChatRole.ASSISTANT && !it.pending }
    val totalElapsed = replies.sumOf { it.metrics?.elapsedMs ?: 0L }
    val speed = if (tokens != null && tokens > 0 && elapsed > 0L) {
        tokens * 1000.0 / elapsed
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Text(
            "会话统计",
            style = PilotType.PageTitle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "当前会话与这条回复的性能信息",
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PIcon(PilotIcons.Chart, 18.dp, PilotColors.Primary)
            Spacer(Modifier.width(8.dp))
            Text("性能统计", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
            Spacer(Modifier.weight(1f))
            Text("$rounds 轮 · ${replies.size} 条回复", fontSize = 11.sp, color = PilotColors.Muted)
        }
        Spacer(Modifier.height(9.dp))
        PilotDivider(color = PilotColors.Line)
        Spacer(Modifier.height(3.dp))
            ChatStatRow("使用的模型", metrics?.modelLabel ?: "未记录")
        metrics?.backendLabel?.let { ChatStatRow("本地推理后端", it) }
        ChatStatRow("本回复用时", formatChatDuration(elapsed))
        ChatStatRow("本回复输出", tokens?.let { "$it tokens" } ?: "未记录")
        ChatStatRow("输出速度", speed?.let { String.format(Locale.US, "%.1f tok/s", it) } ?: "未记录")
        ChatStatRow("首字延迟", firstToken?.let { formatChatDuration(it) } ?: "未记录（未收到流式片段）")
        ChatStatRow("会话累计用时", formatChatDuration(totalElapsed))
        metrics?.runtimeNotice?.let { notice ->
            Spacer(Modifier.height(4.dp))
            Text(
                notice,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                color = Color(0xFF98623A),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "流式回复会记录首个可见片段到达时间；非流式协议或提供商不返回片段时显示未记录。输出速度按本次调用总耗时估算。本地模型的耗时会包含每次回复的模型加载时间。",
            fontSize = 9.5.sp,
            lineHeight = 14.sp,
            color = PilotColors.Muted,
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ChatStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 12.sp, lineHeight = 17.sp, color = PilotColors.Muted, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Text(
            value,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = PilotColors.Ink,
            textAlign = TextAlign.End,
        )
    }
}

private fun formatChatMetrics(metrics: ChatMetrics?): String {
    if (metrics == null) return ""
    val elapsed = formatChatDuration(metrics.elapsedMs)
    val tokens = metrics.outputTokens
    if (tokens != null && tokens > 0 && metrics.elapsedMs > 0L) {
        val speed = tokens * 1000.0 / metrics.elapsedMs
        return "用时 $elapsed · ${String.format(Locale.US, "%.1f", speed)} tok/s"
    }
    return "用时 $elapsed"
}

private fun formatChatDuration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000.0
    return if (seconds < 60.0) {
        String.format(Locale.US, "%.1f 秒", seconds)
    } else {
        val whole = seconds.toInt()
        "${whole / 60} 分 ${whole % 60} 秒"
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
    onTemplates: () -> Unit,
    onModel: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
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
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF0F4F2))
                    .clickable(enabled = modelEnabled, onClick = onTemplates),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(PilotIcons.File, 18.dp, if (modelEnabled) PilotColors.InkSoft else PilotColors.Faint, "任务模板")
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
                    .background(if (sending || canSend) PilotColors.Ink else Color(0xFFCDD7D1))
                    .clickable(enabled = sending || canSend, onClick = if (sending) onStop else onSend),
                contentAlignment = Alignment.Center,
            ) {
                if (sending) {
                    PIcon(PilotIcons.Stop, 18.dp, PilotColors.White, "停止生成")
                } else {
                    PIcon(PilotIcons.ArrowUp, 20.dp, PilotColors.White, "发送")
                }
            }
        }
    }
}

@Composable
private fun TaskTemplatesSheet(
    state: PilotAppState,
    draftPrompt: String,
    onUse: (String) -> Unit,
    onSaveDraft: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
    ) {
        Text(
            "任务模板",
            style = PilotType.PageTitle,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "点击模板填入输入框，发送前仍可修改。也可在侧栏的「任务模板」中管理或定时运行。",
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            color = PilotColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        if (state.taskTemplates.isEmpty()) {
            Text(
                "还没有保存的模板。在输入框写好指令后，回到这里即可保存。",
                style = PilotType.BodySmall,
            )
        } else {
            state.taskTemplates.sortedByDescending { it.createdAt }.forEach { template ->
                val shape = RoundedCornerShape(15.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 7.dp)
                        .clip(shape)
                        .background(PilotColors.Surface)
                        .border(1.dp, PilotColors.Line, shape)
                        .clickable { onUse(template.prompt) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xFFF0F4F2)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PIcon(PilotIcons.File, 16.dp, PilotColors.InkSoft)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            template.name,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = PilotColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            translate = false,
                        )
                        Text(
                            template.prompt,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = PilotColors.Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            translate = false,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    PIcon(PilotIcons.ChevronRight, 15.dp, PilotColors.Muted)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = onSaveDraft,
            enabled = draftPrompt.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "把当前草稿保存为模板",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (draftPrompt.isNotBlank()) PilotColors.PrimaryDeep else PilotColors.Faint,
            )
        }
        TextButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("关闭窗口", fontSize = 12.sp, color = PilotColors.Muted)
        }
        Spacer(Modifier.height(8.dp))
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
            .navigationBarsPadding()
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
    val installedIds = state.installedModels.map { it.id }
    var toolSupport by remember(installedIds) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    LaunchedEffect(installedIds) {
        toolSupport = withContext(Dispatchers.IO) {
            state.installedModels.associate { model ->
                val file = File(context.filesDir, "models/${model.source.fileName}")
                model.id to (LocalRuntime.inspect(file)?.supportsFunctionCalling == true)
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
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
                    subtitle = "${model.licenseId} · ${formatModelSize(model.sizeBytes)} · 本地离线" + when (toolSupport[model.id]) {
                        true -> " · 支持操作手机"
                        false -> " · 不支持工具调用"
                        null -> ""
                    },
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
                            showPilotToast(context, "已开启「只用本地模型」，请先在模型页关闭")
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
