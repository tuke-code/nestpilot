// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Cloud model list, provider picker and provider-specific configuration.
// Keys are stored encrypted; the UI never writes a raw key to preferences.
package org.nestbox.app.pilot

import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URI

// ---------------------------------------------------------------------------
// Cloud model list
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
    var pendingDelete by remember { mutableStateOf<CloudEndpoint?>(null) }
    Column(modifier = Modifier.fillMaxSize()) {
        ModelTopBar(
            title = "模型",
            onBack = onBack,
            trailing = {
                RoundIconButton(
                    icon = PilotIcons.Plus,
                    contentDescription = "添加云端模型",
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
            PilotSectionHeader("云端模型", "${state.cloudEndpoints.size} 个已配置")
            Spacer(Modifier.height(8.dp))
            if (state.cloudEndpoints.isEmpty()) {
                Text(
                    "还没有云端模型。点右上角「+」选择服务商并填写 API Key。" +
                        "支持 DeepSeek、Qwen、Kimi、GLM、Doubao、SiliconFlow、OpenAI、Anthropic、Gemini、OpenRouter、xAI 和自定义端点。",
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
                            if (state.localOnly) {
                                Toast.makeText(
                                    context,
                                    "已开启「只用本地模型」，请先关闭后再切换",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else if (state.setDefaultCloud(endpoint.id)) {
                                Toast.makeText(context, "已切换为默认：${endpoint.name}", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDelete = { pendingDelete = endpoint },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(horizontal = 2.dp)) {
                PIcon(PilotIcons.Lock, 12.dp, Color(0xFF5B8B79))
                Spacer(Modifier.width(5.dp))
                Text(
                    "API Key 使用 Android Keystore 加密保存在这台手机上；对话请求直接发送给你选择的服务商，不经过 NestPilot 服务器。",
                    fontSize = 9.8.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFF84968C),
                )
            }
            Spacer(Modifier.height(12.dp))
            LocalOnlyCard(state)
            Spacer(Modifier.height(18.dp))
        }
    }
    pendingDelete?.let { endpoint ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除云端模型？") },
            text = { Text("将删除「${endpoint.name}」的配置和加密保存的 API Key。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        val deleted = state.deleteEndpoint(endpoint.id)
                        Toast.makeText(
                            context,
                            if (deleted) "已删除 ${endpoint.name}" else "无法删除：加密存储写入失败",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                ) {
                    Text("删除", color = PilotColors.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消", color = PilotColors.PrimaryDeep)
                }
            },
            containerColor = PilotColors.Surface,
        )
    }
}

@Composable
private fun CloudEndpointCard(
    endpoint: CloudEndpoint,
    isDefault: Boolean,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val icon: ImageVector
    val tint: Color
    val tintBg: Color
    when (endpoint.provider.protocol) {
        CloudProtocol.OPENAI_CHAT -> {
            icon = PilotIcons.Sparkle
            tint = PilotColors.Primary
            tintBg = Color(0xFFE8F7F1)
        }
        CloudProtocol.OPENAI_RESPONSES -> {
            icon = PilotIcons.Layers
            tint = Color(0xFF586DA8)
            tintBg = Color(0xFFF1F4FB)
        }
        CloudProtocol.ANTHROPIC_MESSAGES -> {
            icon = PilotIcons.Cloud
            tint = Color(0xFF9A6D2D)
            tintBg = Color(0xFFFBF4EA)
        }
        CloudProtocol.GEMINI -> {
            icon = PilotIcons.Layers
            tint = PilotColors.Primary
            tintBg = Color(0xFFE8F7F1)
        }
    }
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
                    .background(tintBg)
                    .border(1.dp, tint.copy(alpha = 0.14f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(icon, 18.dp, tint)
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
                    "${endpoint.provider.label} · ${endpoint.modelId}",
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
            RoundIconButton(
                icon = PilotIcons.Delete,
                contentDescription = "删除 ${endpoint.name}",
                onClick = onDelete,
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
        EndpointStatus.SAVED ->
            PilotTag("已保存", Color(0xFFF1F4F2), PilotColors.Muted, fontSize = 9.5.sp, verticalPadding = 4.dp)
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
// Provider picker
// ---------------------------------------------------------------------------

@Composable
fun PilotCloudProviderPickerScreen(
    onBack: () -> Unit,
    onPick: (CloudProvider) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp).padding(start = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIconButton(PilotIcons.ChevronLeft, "返回", onBack)
            Text(
                "选择服务商",
                style = PilotType.PageTitle,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Text(
                "云端模型用于对话和思考。API Key 只加密保存在这台手机上。支持函数调用的模型还能操作选中的虚拟手机；不支持时会退回纯文本对话并说明未操作手机。操作手机时，读取到的界面文字会发送给该云端服务。",
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                color = PilotColors.Muted,
            )
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CloudProvider.pickerBuiltIns.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { provider ->
                            ProviderTile(
                                label = provider.label,
                                modifier = Modifier.weight(1f),
                                onClick = { onPick(provider) },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(2.dp))
                CloudProvider.pickerCustom.forEach { provider ->
                    ProviderTile(
                        label = provider.label,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onPick(provider) },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "内置服务商使用其公开 API 地址，可在下一步的高级设置中修改。所有请求直接发送到所选服务商，不经过 NestPilot 服务器。",
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = Color(0xFF91A39A),
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ProviderTile(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(shape)
            .background(PilotColors.Surface)
            .border(1.dp, PilotColors.Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = PilotColors.Ink,
            maxLines = 2,
        )
    }
}

// ---------------------------------------------------------------------------
// Provider configuration
// ---------------------------------------------------------------------------

@Composable
fun PilotCloudConfigScreen(
    state: PilotAppState,
    provider: CloudProvider,
    editId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
) {
    val existing = remember(editId) { state.endpoint(editId) }
    var apiKey by remember(editId) { mutableStateOf(existing?.apiKey ?: "") }
    var selectedModel by remember(editId) { mutableStateOf(existing?.modelId ?: "") }
    var models by remember(editId) {
        mutableStateOf(existing?.modelId?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList())
    }
    var modelsMenuOpen by remember(editId) { mutableStateOf(false) }
    var modelSearch by remember(editId) { mutableStateOf("") }
    var fetchingModels by remember(editId) { mutableStateOf(false) }
    var fetchError by remember(editId) { mutableStateOf<String?>(null) }
    var refreshModelsKey by remember(editId) { mutableStateOf(0) }
    var name by remember(editId) { mutableStateOf(existing?.name ?: "") }
    var baseUrl by remember(editId) { mutableStateOf(existing?.baseUrl ?: provider.defaultBaseUrl) }
    var advancedOpen by remember(editId) { mutableStateOf(true) }
    var keyVisible by remember(editId) { mutableStateOf(false) }
    var connecting by remember(editId) { mutableStateOf(false) }
    var error by remember(editId) { mutableStateOf<String?>(null) }
    var canSaveOnly by remember(editId) { mutableStateOf(false) }
    var confirmDelete by remember(editId) { mutableStateOf(false) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    fun uniqueName(): String {
        val base = provider.label
        var n = 1
        while (true) {
            val suffix = if (n == 1) "" else " $n"
            val candidate = base.take((24 - suffix.length).coerceAtLeast(1)) + suffix
            if (!state.nameIsTaken(candidate, editId)) return candidate
            n++
        }
    }

    fun resetModelChoices() {
        selectedModel = ""
        models = emptyList()
        modelsMenuOpen = false
        modelSearch = ""
        fetchError = null
    }

    fun fetchEndpoint(url: String, key: String): CloudEndpoint = CloudEndpoint(
        id = existing?.id ?: "model-list-preview",
        provider = provider,
        name = name.trim().ifBlank { provider.label },
        baseUrl = url,
        apiKey = key,
        modelId = selectedModel.ifBlank { "pending-model" },
        status = EndpointStatus.SAVED,
    )

    LaunchedEffect(baseUrl, apiKey, refreshModelsKey) {
        fetchingModels = false
        val key = apiKey.trim()
        val url = normalizeCloudBaseUrl(baseUrl)
        if (key.isEmpty() || url.isEmpty()) {
            fetchError = null
            return@LaunchedEffect
        }
        if (!(url.startsWith("https://") || (provider.isCustom && url.startsWith("http://")))) {
            fetchError = if (provider.isCustom) "接口地址需要以 http:// 或 https:// 开头" else "接口地址需要以 https:// 开头"
            return@LaunchedEffect
        }
        val host = try {
            URI(url).host
        } catch (_: Exception) {
            null
        }
        if (host.isNullOrBlank()) {
            fetchError = "接口地址格式不正确"
            return@LaunchedEffect
        }
        delay(550)
        fetchingModels = true
        fetchError = null
        val result = CloudApi.fetchModels(fetchEndpoint(url, key))
        fetchingModels = false
        val fetched = result.getOrNull()
        if (fetched == null) {
            fetchError = result.exceptionOrNull()?.message ?: "获取模型列表失败"
            return@LaunchedEffect
        }
        val list = fetched.models
        models = list
        if (selectedModel !in list) {
            selectedModel = if (list.size == 1) list.first() else ""
        }
        fetchError = if (list.isEmpty()) "接口没有返回可用模型。" else null
        val resolved = fetched.resolvedBaseUrl
        if (resolved != null && resolved != url) {
            // Persist the discovered prefix in the field so chat requests use
            // the same API root as the successful model-list request.
            baseUrl = resolved
        }
    }

    fun saveEndpoint(endpoint: CloudEndpoint) {
        val saved = state.saveEndpoint(endpoint)
        connecting = false
        if (!saved) {
            error = "保存失败：无法写入加密存储，请重试。"
            return
        }
        Toast.makeText(context, "已保存：${endpoint.name}", Toast.LENGTH_SHORT).show()
        onSaved()
    }

    fun submit(skipTest: Boolean) {
        if (connecting) return
        error = null
        canSaveOnly = false
        val key = apiKey.trim()
        val model = selectedModel.trim()
        val url = normalizeCloudBaseUrl(baseUrl)
        val givenName = name.trim()
        val uriHost = try {
            URI(url).host
        } catch (_: Exception) {
            null
        }
        val validation = when {
            fetchingModels -> "模型列表仍在获取，请稍候"
            key.isEmpty() -> "请填写 API Key"
            model.isEmpty() -> "请先获取模型并从列表中选择一个"
            models.none { it == model } -> "所选模型不在最新获取的列表中，请重新选择"
            url.isEmpty() -> "请填写接口地址"
            !(url.startsWith("https://") || (provider.isCustom && url.startsWith("http://"))) ->
                if (provider.isCustom) "接口地址需要以 http:// 或 https:// 开头" else "接口地址需要以 https:// 开头"
            uriHost.isNullOrBlank() -> "接口地址格式不正确"
            givenName.length > 24 -> "名称最多 24 个字符"
            givenName.isNotEmpty() && state.nameIsTaken(givenName, editId) -> "名称已存在，请换一个"
            else -> null
        }
        if (validation != null) {
            error = validation
            return
        }
        val endpoint = CloudEndpoint(
            id = existing?.id ?: state.newEndpointId(),
            provider = provider,
            name = givenName.ifEmpty { uniqueName() },
            baseUrl = url,
            apiKey = key,
            modelId = model,
            status = if (skipTest) EndpointStatus.SAVED else EndpointStatus.CONNECTED,
        )
        if (skipTest) {
            saveEndpoint(endpoint)
            return
        }
        connecting = true
        scope.launch {
            val result = CloudApi.validate(endpoint)
            val failure = result.exceptionOrNull()
            if (failure == null) {
                saveEndpoint(endpoint)
            } else {
                connecting = false
                error = failure.message ?: "连接失败，请检查网络、接口地址、API Key 和模型名。"
                canSaveOnly = true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModelTopBar(title = provider.label, onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Text(
                "${provider.protocol.label} · ${providerTip(provider)}",
                fontSize = 10.5.sp,
                lineHeight = 16.sp,
                color = Color(0xFF738A7D),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Spacer(Modifier.height(13.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CloudFieldLabel("API Key", modifier = Modifier.weight(1f))
                if (provider.keyUrl != null) {
                    Text(
                        "获取 API Key",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF2F77A8),
                        modifier = Modifier
                            .clickable { uriHandler.openUri(provider.keyUrl) }
                            .padding(start = 10.dp, top = 4.dp, bottom = 7.dp),
                    )
                }
            }
            PilotInputField(
                value = apiKey,
                onValueChange = {
                    if (it.length <= 512 && !connecting) {
                        apiKey = it
                        resetModelChoices()
                        error = null
                        canSaveOnly = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "粘贴你的 API Key",
                leading = PilotIcons.Lock,
                enabled = !connecting,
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
                        PIcon(
                            PilotIcons.Eye,
                            17.dp,
                            PilotColors.Muted,
                            if (keyVisible) "隐藏 API Key" else "显示 API Key",
                        )
                    }
                },
            )
            CloudHelper("API Key 加密后只保存在这台手机上，并直接发送给 ${provider.label}。")

            Spacer(Modifier.height(11.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CloudFieldLabel("模型名", modifier = Modifier.weight(1f))
                when {
                    fetchingModels -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(11.dp),
                            color = PilotColors.Primary,
                            strokeWidth = 1.7.dp,
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "正在获取模型…",
                            fontSize = 9.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF647F72),
                        )
                    }
                    fetchError != null -> Text(
                        "获取失败",
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PilotColors.Coral,
                    )
                    models.isNotEmpty() -> Text(
                        "已获取 ${models.size} 个模型",
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF647F72),
                    )
                    else -> Text(
                        if (apiKey.isBlank() || baseUrl.isBlank()) "等待填写接口信息" else "等待获取模型",
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PilotColors.Faint,
                    )
                }
                if (!fetchingModels && apiKey.isNotBlank() && baseUrl.isNotBlank()) {
                    Spacer(Modifier.width(7.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !connecting) {
                                refreshModelsKey += 1
                                error = null
                                canSaveOnly = false
                            }
                            .padding(horizontal = 3.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PIcon(PilotIcons.Refresh, 12.dp, PilotColors.PrimaryDeep)
                        Spacer(Modifier.width(2.dp))
                        Text(
                            "刷新",
                            fontSize = 9.5.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = PilotColors.PrimaryDeep,
                        )
                    }
                }
            }
            CloudModelSelector(
                text = selectedModel,
                placeholder = when {
                    fetchingModels -> "正在获取模型…"
                    models.isEmpty() -> when {
                        fetchError != null -> "获取模型列表失败"
                        apiKey.isBlank() || baseUrl.isBlank() -> "填写 API Key 和接口地址后自动获取"
                        else -> "等待自动获取模型"
                    }
                    else -> "选择模型（共 ${models.size} 个）"
                },
                enabled = models.isNotEmpty() && !fetchingModels && !connecting,
                open = modelsMenuOpen,
                onClick = {
                    modelSearch = ""
                    modelsMenuOpen = !modelsMenuOpen
                },
            )
            if (modelsMenuOpen && models.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                val filteredModels = models.filter { it.contains(modelSearch.trim(), ignoreCase = true) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pilotCard(RoundedCornerShape(18.dp), borderColor = Color(0xFFD7E8DF), elevation = 5.dp)
                        .padding(8.dp),
                ) {
                    PilotInputField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "搜索 ${models.size} 个模型…",
                        leading = PilotIcons.Search,
                    )
                    Spacer(Modifier.height(5.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (filteredModels.isEmpty()) {
                            Text(
                                "没有匹配的模型",
                                fontSize = 11.sp,
                                color = PilotColors.Muted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            )
                        } else {
                            filteredModels.forEach { modelId ->
                                val selected = modelId == selectedModel
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (selected) PilotColors.MintSoft else Color.Transparent)
                                        .clickable {
                                            selectedModel = modelId
                                            modelsMenuOpen = false
                                            modelSearch = ""
                                            error = null
                                            canSaveOnly = false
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
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(PilotColors.Primary),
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
                        "只列出该接口返回的模型；保存时会再次验证连接和所选模型。",
                        modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 6.dp),
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                        color = Color(0xFF91A39A),
                        maxLines = 2,
                    )
                }
            }
            when {
                fetchError != null -> Text(
                    "${fetchError}。可点「刷新」重试，或检查接口地址与 API Key。",
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp),
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = PilotColors.Coral,
                )
                models.isEmpty() && !fetchingModels && (apiKey.isBlank() || baseUrl.isBlank()) ->
                    CloudHelper("填写 API Key 和接口地址后会自动获取模型列表，无需手动填写模型名。")
                models.isNotEmpty() && fetchError == null ->
                    CloudHelper("从接口返回的模型里搜索并选择。")
                else -> CloudHelper("正在等待模型列表。")
            }

            Spacer(Modifier.height(11.dp))
            CloudFieldLabel("名称（选填）")
            PilotInputField(
                value = name,
                onValueChange = { if (it.length <= 24 && !connecting) { name = it; error = null; canSaveOnly = false } },
                modifier = Modifier.fillMaxWidth(),
                placeholder = provider.label,
                leading = PilotIcons.Edit,
                enabled = !connecting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
            CloudHelper("只在本机用来区分端点；留空时使用服务商名称。")

            Spacer(Modifier.height(11.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { advancedOpen = !advancedOpen }
                    .padding(vertical = 7.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "高级设置",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF405C4F),
                )
                Spacer(Modifier.width(5.dp))
                PIcon(
                    if (advancedOpen) PilotIcons.ChevronUp else PilotIcons.ChevronDown,
                    15.dp,
                    Color(0xFF5D7B6D),
                )
            }
            if (advancedOpen) {
                CloudFieldLabel("接口地址")
                PilotInputField(
                    value = baseUrl,
                    onValueChange = {
                        if (!connecting) {
                            baseUrl = it
                            resetModelChoices()
                            error = null
                            canSaveOnly = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = cloudBasePlaceholder(provider),
                    leading = PilotIcons.Link,
                    enabled = !connecting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                if (provider.defaultBaseUrl.isNotBlank()) {
                    CloudHelper("默认地址：${provider.defaultBaseUrl}。需要中转时可修改。")
                } else {
                    CloudHelper("填写服务根地址；NestPilot 会按协议追加对应路径。")
                }
                if (provider.isCustom && baseUrl.trim().startsWith("http://")) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "注意：http:// 会明文传输 API Key 和对话内容，仅建议用于你信任的本机或局域网服务。",
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        color = PilotColors.Amber,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (error != null) {
                Spacer(Modifier.height(10.dp))
                CloudNote(background = PilotColors.CoralSoft, border = Color(0xFFF1D9D3)) {
                    Text(
                        error.orEmpty(),
                        fontSize = 10.5.sp,
                        lineHeight = 16.sp,
                        color = PilotColors.Coral,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            CloudNote(background = Color(0xFFF4F9F6), border = Color(0xFFE2EEE7)) {
                Text(
                    "${protocolDescription(provider)} API Key 由这台手机直接发送给该服务商。",
                    fontSize = 10.sp,
                    lineHeight = 15.5.sp,
                    color = Color(0xFF657E71),
                )
            }
            Spacer(Modifier.height(13.dp))

            val formFilled = apiKey.isNotBlank() && selectedModel.isNotBlank() &&
                models.any { it == selectedModel } && !fetchingModels &&
                (baseUrl.isNotBlank() || provider.defaultBaseUrl.isNotBlank())
            val buttonShape = RoundedCornerShape(17.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .shadow(if (formFilled && !connecting) 4.dp else 0.dp, buttonShape, clip = false)
                    .clip(buttonShape)
                    .background(if (formFilled && !connecting) PilotColors.Primary else PilotColors.Disabled)
                    .clickable(enabled = formFilled && !connecting) { submit(false) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (connecting) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), color = PilotColors.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(7.dp))
                } else {
                    PIcon(PilotIcons.Check, 16.dp, PilotColors.White)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (connecting) "正在连接…" else "连接",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.White,
                )
            }
            if (canSaveOnly && !connecting) {
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { submit(true) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "仅保存，不测试连接",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PilotColors.PrimaryDeep,
                    )
                }
                Text(
                    "仅保存的端点会标记为「已保存」，不会显示为已连接；连接测试只会请求服务商的模型列表，不会发送对话内容。",
                    fontSize = 9.5.sp,
                    lineHeight = 14.sp,
                    color = Color(0xFF91A39A),
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }

            if (existing != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !connecting) { confirmDelete = true }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "删除这个端点",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PilotColors.Coral,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除云端模型？") },
            text = { Text("将删除「${existing.name}」的配置和加密保存的 API Key。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        val deleted = state.deleteEndpoint(existing.id)
                        Toast.makeText(
                            context,
                            if (deleted) "已删除 ${existing.name}" else "无法删除：加密存储写入失败",
                            Toast.LENGTH_SHORT,
                        ).show()
                        if (deleted) onDeleted()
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
private fun CloudModelSelector(
    text: String,
    placeholder: String,
    enabled: Boolean,
    open: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(PilotColors.White)
            .border(1.dp, if (open) Color(0xFF8FCDB9) else PilotColors.Line, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PIcon(PilotIcons.Layers, 15.dp, if (enabled) PilotColors.Muted else PilotColors.Faint)
        Spacer(Modifier.width(8.dp))
        Text(
            text = text.ifEmpty { placeholder },
            modifier = Modifier.weight(1f),
            style = PilotType.Input.copy(
                fontWeight = if (text.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                color = when {
                    text.isNotEmpty() -> PilotColors.Ink
                    enabled -> PilotColors.Faint
                    else -> Color(0xFF9FAFA6)
                },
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
private fun CloudFieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(start = 2.dp).padding(bottom = 5.dp),
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF354F43),
    )
}

@Composable
private fun CloudHelper(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 4.dp),
        fontSize = 10.sp,
        lineHeight = 15.sp,
        color = PilotColors.Muted,
    )
}

@Composable
private fun CloudNote(
    background: Color,
    border: Color,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PIcon(PilotIcons.Shield, 14.dp, Color(0xFF5B8B79))
        Spacer(Modifier.width(7.dp))
        Box(modifier = Modifier.weight(1f)) { content() }
    }
}

private fun cloudBasePlaceholder(provider: CloudProvider): String = when (provider.protocol) {
    CloudProtocol.OPENAI_CHAT, CloudProtocol.OPENAI_RESPONSES -> "https://api.example.com/v1"
    CloudProtocol.ANTHROPIC_MESSAGES -> "https://api.example.com"
    CloudProtocol.GEMINI -> "https://generativelanguage.googleapis.com"
}

private fun protocolDescription(provider: CloudProvider): String = when (provider.protocol) {
    CloudProtocol.OPENAI_CHAT -> "使用 OpenAI Chat Completions 协议（/chat/completions）。"
    CloudProtocol.OPENAI_RESPONSES -> "使用 OpenAI Responses 协议（/responses）。"
    CloudProtocol.ANTHROPIC_MESSAGES -> "使用 Anthropic Messages 协议（x-api-key，/v1/messages）。"
    CloudProtocol.GEMINI -> "使用 Gemini 原生 generateContent 接口（模型名无需 models/ 前缀）。"
}

private fun providerTip(provider: CloudProvider): String = when (provider) {
    CloudProvider.QWEN -> "可在阿里云百炼控制台创建 API Key"
    CloudProvider.DEEPSEEK -> "可在 DeepSeek 开放平台创建 API Key"
    CloudProvider.KIMI -> "可在 Moonshot 控制台创建 API Key"
    CloudProvider.GLM -> "可在智谱开放平台控制台创建 API Key"
    CloudProvider.DOUBAO -> "可在火山引擎方舟控制台创建 API Key"
    CloudProvider.SILICONFLOW -> "可在 SiliconFlow 控制台创建 API Key"
    CloudProvider.OPENAI -> "可在 OpenAI 平台创建 API Key"
    CloudProvider.ANTHROPIC -> "可在 Anthropic 控制台创建 API Key"
    CloudProvider.GEMINI -> "可在 Google AI Studio 创建 API Key"
    CloudProvider.OPENROUTER -> "可在 OpenRouter 设置中创建 API Key"
    CloudProvider.XAI -> "可在 xAI 控制台创建 API Key"
    CloudProvider.CUSTOM_OPENAI -> "自定义 OpenAI 兼容服务"
    CloudProvider.CUSTOM_OPENAI_RESPONSES -> "自定义 OpenAI Responses 服务"
    CloudProvider.CUSTOM_ANTHROPIC -> "自定义 Anthropic Messages 服务"
}
