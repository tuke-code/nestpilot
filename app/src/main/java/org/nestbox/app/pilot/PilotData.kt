// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// In-memory data for the first UI preview. The seeded models, endpoints and
// messages are demonstration data, not real downloads or live VM state.
// No API key written here is persisted to disk.
package org.nestbox.app.pilot

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import kotlin.math.ceil

const val PILOT_VERSION = "0.1.0-alpha.1"

enum class LocalModelStatus { INSTALLED, AVAILABLE, DOWNLOADING, PAUSED }

enum class LocalModelKind { TEXT, VISION, LITE, MULTIMODAL }

data class LocalModel(
    val id: String,
    val name: String,
    val sizeGb: Double,
    val capability: String,
    val kind: LocalModelKind,
    val status: LocalModelStatus,
    val progress: Float = 0f,
    /** Download progress added per 250 ms tick while this preview runs. */
    val speedPerTick: Float = 0f,
)

enum class CloudProviderType(val title: String, val family: String, val supported: Boolean) {
    OPENAI_COMPATIBLE("OpenAI 兼容端点", "OpenAI 兼容", true),
    ANTHROPIC("Anthropic", "Claude 系列", false),
    GEMINI("Gemini", "Google AI", false),
}

enum class EndpointStatus { DEMO, CONNECTED, FAILED }

data class CloudEndpoint(
    val id: String,
    val name: String,
    val type: CloudProviderType,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val status: EndpointStatus,
    val isDemo: Boolean = false,
)

sealed interface DefaultModel {
    data class Local(val id: String) : DefaultModel
    data class Cloud(val id: String) : DefaultModel
}

enum class MessageRole { USER, ASSISTANT, SYSTEM }

data class DemoMessage(val id: Long, val role: MessageRole, val text: String)

/** Helpers shared by the model screens. */
fun maskedKey(key: String): String {
    val trimmed = key.trim()
    if (trimmed.isEmpty()) return "未填写"
    if (trimmed.length <= 4) return "••••"
    val prefix = if (trimmed.startsWith("sk-")) "sk-" else ""
    return prefix + "••••••••" + trimmed.takeLast(3)
}

fun endpointHost(url: String): String =
    url.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').ifEmpty { "未填写地址" }

fun formatGb(value: Double): String = String.format(Locale.US, "%.1f", value)

fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(1)
    return if (s < 60) "约 $s 秒" else "约 ${ceil(s / 60.0).toInt()} 分钟"
}

/**
 * State for the first NestPilot UI slice. Everything here is in memory for
 * now; persistence, encrypted key storage, real model downloads and live
 * task execution are follow-up work.
 */
@Stable
class PilotAppState {
    val localModels = mutableStateListOf(
        LocalModel(
            id = "local-instruct-4b",
            name = "端侧指令模型 · 4B",
            sizeGb = 2.6,
            capability = "工具调用 · 纯文本",
            kind = LocalModelKind.TEXT,
            status = LocalModelStatus.INSTALLED,
            progress = 1f,
        ),
        LocalModel(
            id = "local-vision-4b",
            name = "端侧视觉模型 · 4B",
            sizeGb = 3.2,
            capability = "图像理解 + 工具调用",
            kind = LocalModelKind.VISION,
            status = LocalModelStatus.INSTALLED,
            progress = 1f,
        ),
        LocalModel(
            id = "local-lite-17b",
            name = "端侧轻量模型 · 1.7B",
            sizeGb = 1.1,
            capability = "纯文本 · 更轻快",
            kind = LocalModelKind.LITE,
            status = LocalModelStatus.AVAILABLE,
            speedPerTick = 0.018f,
        ),
        LocalModel(
            id = "local-multimodal-2b",
            name = "端侧多模态模型 · 2B",
            sizeGb = 1.8,
            capability = "图像理解 + 工具调用",
            kind = LocalModelKind.MULTIMODAL,
            status = LocalModelStatus.DOWNLOADING,
            progress = 0.68f,
            speedPerTick = 0.0028f,
        ),
    )

    val cloudEndpoints = mutableStateListOf(
        CloudEndpoint(
            id = "demo-relay-a",
            name = "中转 A · 主力",
            type = CloudProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.relay-a.example/v1",
            apiKey = "sk-demo-relay-a-7K2",
            modelId = "vision-instruct-1",
            status = EndpointStatus.DEMO,
            isDemo = true,
        ),
        CloudEndpoint(
            id = "demo-relay-b",
            name = "中转 B · 备用",
            type = CloudProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.relay-b.example/v1",
            apiKey = "sk-demo-relay-b-3P9",
            modelId = "vision-instruct-1",
            status = EndpointStatus.DEMO,
            isDemo = true,
        ),
    )

    var defaultModel by mutableStateOf<DefaultModel>(DefaultModel.Local("local-instruct-4b"))
    var localOnly by mutableStateOf(false)
    var wifiOnly by mutableStateOf(true)

    private var nextEndpointNumber = 10L

    val totalStorageGb: Double = 29.4

    val installedModels: List<LocalModel> get() = localModels.filter { it.status == LocalModelStatus.INSTALLED }
    val availableModels: List<LocalModel> get() = localModels.filter { it.status != LocalModelStatus.INSTALLED }

    val installedGb: Double get() = installedModels.sumOf { it.sizeGb }
    val freeStorageGb: Double get() = (totalStorageGb - installedGb).coerceAtLeast(0.0)

    fun localModel(id: String): LocalModel? = localModels.firstOrNull { it.id == id }
    fun endpoint(id: String?): CloudEndpoint? = cloudEndpoints.firstOrNull { it.id == id }

    fun defaultLocalModel(): LocalModel? =
        (defaultModel as? DefaultModel.Local)?.let { localModel(it.id) }

    fun defaultCloudEndpoint(): CloudEndpoint? =
        (defaultModel as? DefaultModel.Cloud)?.let { endpoint(it.id) }

    fun isDefault(id: String): Boolean = when (val current = defaultModel) {
        is DefaultModel.Local -> current.id == id
        is DefaultModel.Cloud -> current.id == id
    }

    fun newEndpointId(): String = "ep-${nextEndpointNumber++}"

    /** Advances the simulated local downloads by one 250 ms tick. */
    fun tickDownloads() {
        for (i in localModels.indices) {
            val model = localModels[i]
            if (model.status != LocalModelStatus.DOWNLOADING) continue
            val next = (model.progress + model.speedPerTick).coerceAtMost(1f)
            localModels[i] = if (next >= 1f) {
                model.copy(status = LocalModelStatus.INSTALLED, progress = 1f)
            } else {
                model.copy(progress = next)
            }
        }
    }

    fun startOrResumeDownload(id: String) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return
        val model = localModels[index]
        if (model.status == LocalModelStatus.AVAILABLE || model.status == LocalModelStatus.PAUSED) {
            localModels[index] = model.copy(status = LocalModelStatus.DOWNLOADING)
        }
    }

    fun pauseDownload(id: String) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return
        val model = localModels[index]
        if (model.status == LocalModelStatus.DOWNLOADING) {
            localModels[index] = model.copy(status = LocalModelStatus.PAUSED)
        }
    }

    fun remainingSeconds(model: LocalModel): Int {
        if (model.speedPerTick <= 0f) return 0
        val left = (1f - model.progress).coerceAtLeast(0f)
        return ceil((left / model.speedPerTick) * 0.25).toInt().coerceAtLeast(1)
    }

    fun setDefaultLocal(id: String) {
        val model = localModel(id) ?: return
        if (model.status == LocalModelStatus.INSTALLED) defaultModel = DefaultModel.Local(id)
    }

    /** Returns false when local-only mode blocks changing to a cloud endpoint. */
    fun setDefaultCloud(id: String): Boolean {
        val target = endpoint(id) ?: return false
        if (localOnly) return false
        defaultModel = DefaultModel.Cloud(target.id)
        return true
    }

    fun updateLocalOnly(enabled: Boolean) {
        localOnly = enabled
        if (enabled && defaultModel is DefaultModel.Cloud) {
            val local = installedModels.firstOrNull()
            if (local != null) defaultModel = DefaultModel.Local(local.id)
        }
    }

    fun nameIsTaken(name: String, exceptId: String?): Boolean =
        cloudEndpoints.any { it.id != exceptId && it.name.equals(name.trim(), ignoreCase = true) }

    fun saveEndpoint(endpoint: CloudEndpoint) {
        val index = cloudEndpoints.indexOfFirst { it.id == endpoint.id }
        if (index >= 0) cloudEndpoints[index] = endpoint else cloudEndpoints.add(endpoint)
    }

    fun deleteEndpoint(id: String) {
        cloudEndpoints.removeAll { it.id == id }
        if ((defaultModel as? DefaultModel.Cloud)?.id == id) {
            val local = installedModels.firstOrNull()
            defaultModel = if (local != null) DefaultModel.Local(local.id) else DefaultModel.Local("")
        }
    }
}
