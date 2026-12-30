// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Local-model downloads are real: single .litertlm files are fetched from the
// public model sources documented in docs/LOCAL-MODELS.md, verified by SHA-256
// and stored in the app's private files directory. Chat messages, task
// progress and cloud demo endpoints are still UI-preview data. API keys entered
// in the cloud-model form are kept in memory only.
package org.nestbox.app.pilot

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import kotlin.math.ceil
import kotlin.math.min

const val PILOT_VERSION = "0.1.0-alpha.1"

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
 * App state for the first NestPilot UI slice.
 *
 * Local model files, downloads, pause/resume and SHA-256 verification are real
 * and persisted under the app's private `files/models` directory. Cloud
 * endpoints and the conversation/task data are still in-memory demo state.
 */
@Stable
class PilotAppState(context: Context) {
    private val appContext = context.applicationContext
    private val modelPrefs = appContext.getSharedPreferences("pilot_model_prefs", Context.MODE_PRIVATE)
    private val modelsDir = File(appContext.filesDir, "models").apply { mkdirs() }
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val downloadConnections = ConcurrentHashMap<String, HttpURLConnection>()

    val localModels = mutableStateListOf<LocalModel>().apply {
        LocalModelCatalog.models.forEach { add(restoredModel(it)) }
    }

    var localOnly by mutableStateOf(modelPrefs.getBoolean(KEY_LOCAL_ONLY, false))
    var wifiOnly by mutableStateOf(modelPrefs.getBoolean(KEY_WIFI_ONLY, true))
    var defaultModel by mutableStateOf<DefaultModel>(restoredDefault())
    var totalStorageGb by mutableStateOf(0.0)
        private set
    var freeStorageGb by mutableStateOf(0.0)
        private set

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

    private var nextEndpointNumber = 10L

    init {
        refreshStorage()
    }

    val installedModels: List<LocalModel> get() = localModels.filter { it.status == LocalModelStatus.INSTALLED }
    val availableModels: List<LocalModel> get() = localModels.filter { it.status != LocalModelStatus.INSTALLED }

    val installedGb: Double get() = installedModels.sumOf { it.sizeBytes / 1_000_000_000.0 }

    fun localModel(id: String): LocalModel? = localModels.firstOrNull { it.id == id }
    fun endpoint(id: String?): CloudEndpoint? = cloudEndpoints.firstOrNull { it.id == id }

    fun defaultLocalModel(): LocalModel? =
        (defaultModel as? DefaultModel.Local)?.let { localModel(it.id) }?.takeIf { it.status == LocalModelStatus.INSTALLED }

    fun defaultCloudEndpoint(): CloudEndpoint? =
        (defaultModel as? DefaultModel.Cloud)?.let { endpoint(it.id) }

    fun isDefault(id: String): Boolean = when (val current = defaultModel) {
        is DefaultModel.Local -> current.id == id
        is DefaultModel.Cloud -> current.id == id
    }

    fun newEndpointId(): String = "ep-${nextEndpointNumber++}"

    // -----------------------------------------------------------------------
    // Local models: catalog, real downloads, verification and persistence
    // -----------------------------------------------------------------------

    private fun restoredModel(source: LocalModelSource): LocalModel {
        val finalFile = modelFile(source)
        val partFile = partFile(source)
        if (finalFile.isFile && finalFile.length() == source.sizeBytes) {
            return LocalModel(source, LocalModelStatus.INSTALLED, source.sizeBytes)
        }
        if (finalFile.exists()) finalFile.delete()
        val partBytes = if (partFile.isFile) partFile.length() else 0L
        if (partBytes > 0L && partBytes <= source.sizeBytes) {
            // A previous download was interrupted or paused. It can be resumed
            // from this byte offset with an HTTP Range request.
            return LocalModel(source, LocalModelStatus.PAUSED, partBytes)
        }
        if (partFile.exists()) partFile.delete()
        return LocalModel(source, LocalModelStatus.AVAILABLE)
    }

    private fun restoredDefault(): DefaultModel {
        val saved = modelPrefs.getString(KEY_DEFAULT_LOCAL, null)
        val model = installedModels.firstOrNull { it.id == saved } ?: installedModels.firstOrNull()
        return if (model != null) DefaultModel.Local(model.id) else DefaultModel.Local("")
    }

    private fun refreshStorage() {
        val stats = StatFs(appContext.filesDir.absolutePath)
        totalStorageGb = stats.totalBytes / 1_000_000_000.0
        freeStorageGb = stats.availableBytes / 1_000_000_000.0
    }

    private fun modelFile(source: LocalModelSource): File = File(modelsDir, source.fileName)
    private fun partFile(source: LocalModelSource): File = File(modelsDir, source.fileName + ".part")

    fun updateWifiOnly(enabled: Boolean) {
        wifiOnly = enabled
        modelPrefs.edit().putBoolean(KEY_WIFI_ONLY, enabled).apply()
    }

    /**
     * Starts or resumes a real download. Returns without starting when there
     * is no usable network, Wi-Fi-only is enabled off Wi-Fi, or space is short;
     * the reason is exposed on the model row instead of failing silently.
     */
    fun startOrResumeDownload(id: String) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return
        val current = localModels[index]
        if (current.status == LocalModelStatus.INSTALLED || current.status == LocalModelStatus.DOWNLOADING) return
        val source = current.source
        val caps = activeNetworkCapabilities()
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            localModels[index] = current.copy(error = "当前没有可用网络，连接网络后再试。")
            return
        }
        if (wifiOnly && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            localModels[index] = current.copy(error = "已开启「仅 Wi-Fi 下载」；请连接 Wi-Fi，或先关闭这个开关。")
            return
        }
        val part = partFile(source)
        val existing = if (part.isFile) part.length().coerceAtMost(source.sizeBytes) else 0L
        val remaining = (source.sizeBytes - existing).coerceAtLeast(0L)
        val usable = try {
            StatFs(appContext.filesDir.absolutePath).availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
        val reserve = remaining + 64L * 1024 * 1024
        if (remaining > 0L && usable < reserve) {
            localModels[index] = current.copy(
                error = "存储空间不足：下载至少还需要约 ${formatGb(reserve / 1_000_000_000.0)} GB。",
            )
            return
        }
        localModels[index] = current.copy(
            status = LocalModelStatus.DOWNLOADING,
            bytesDownloaded = existing,
            bytesPerSecond = 0L,
            verifying = false,
            error = null,
        )
        // A paused/failed download may still have a cancelled job unwinding
        // after disconnect. Wait for it before a new writer touches the file.
        val previous = downloadJobs[id]
        val job = downloadScope.launch(start = CoroutineStart.LAZY) {
            val self = currentCoroutineContext()[Job]
            if (previous != null && previous !== self) previous.join()
            performDownload(id)
        }
        downloadJobs[id] = job
        job.start()
    }

    fun pauseDownload(id: String) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return
        val model = localModels[index]
        if (model.status != LocalModelStatus.DOWNLOADING) return
        // Kick the blocking read first, then cancel the coroutine. The job is
        // intentionally left in the map: a quick resume joins it before
        // starting a second writer for the same .part file.
        val connection = downloadConnections.remove(id)
        connection?.disconnect()
        downloadJobs[id]?.cancel()
        val bytes = partFile(model.source).length().coerceIn(0L, model.source.sizeBytes)
        localModels[index] = model.copy(
            status = LocalModelStatus.PAUSED,
            bytesDownloaded = bytes,
            bytesPerSecond = 0L,
            verifying = false,
            error = null,
        )
    }

    fun remainingSeconds(model: LocalModel): Int {
        val speed = model.bytesPerSecond
        if (speed <= 0L) return 0
        val left = (model.sizeBytes - model.bytesDownloaded).coerceAtLeast(0L)
        return ceil(left.toDouble() / speed.toDouble()).toInt().coerceAtLeast(1)
    }

    private fun activeNetworkCapabilities(): NetworkCapabilities? {
        val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return null
        return manager.getNetworkCapabilities(network)
    }

    private suspend fun performDownload(id: String) {
        val source = LocalModelCatalog.models.firstOrNull { it.id == id } ?: return
        val self = currentCoroutineContext()[Job]
        val finalFile = modelFile(source)
        val partFile = partFile(source)
        try {
            currentCoroutineContext().ensureActive()
            if (finalFile.isFile && finalFile.length() == source.sizeBytes) {
                finishInstalled(id, source)
                return
            }
            // Mirror first for networks where the canonical host is slow;
            // fall back to Hugging Face. The pinned digest is the trust anchor.
            val urls = listOf(source.mirrorDownloadUrl, source.downloadUrl)
            var lastFailure: Throwable? = null
            var streamed = false
            for (url in urls) {
                try {
                    streamIntoPart(id, source, url, partFile)
                    streamed = true
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    lastFailure = e
                }
            }
            if (!streamed) {
                failDownload(id, source, "下载失败：${friendlyDownloadError(lastFailure)}")
                return
            }
            val size = withContext(Dispatchers.IO) { partFile.length() }
            if (size != source.sizeBytes) {
                failDownload(
                    id,
                    source,
                    "下载未完成：已保存 ${formatGb(size / 1_000_000_000.0)} / " +
                        "${formatGb(source.sizeBytes / 1_000_000_000.0)} GB，可重试续传。",
                )
                return
            }
            val index = localModels.indexOfFirst { it.id == id }
            if (index >= 0) {
                localModels[index] = localModels[index].copy(
                    bytesDownloaded = size,
                    bytesPerSecond = 0L,
                    verifying = true,
                    error = null,
                )
            }
            val digest = sha256Of(partFile)
            currentCoroutineContext().ensureActive()
            if (!digest.equals(source.sha256, ignoreCase = true)) {
                withContext(Dispatchers.IO) { partFile.delete() }
                failDownload(
                    id,
                    source,
                    "SHA-256 校验失败：文件与公开模型不一致，已丢弃，请重试。",
                    resetBytes = true,
                )
                return
            }
            withContext(Dispatchers.IO) {
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) throw IOException("无法保存模型文件。")
            }
            finishInstalled(id, source)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            failDownload(id, source, "下载失败：${friendlyDownloadError(e)}")
        } finally {
            if (downloadJobs[id] === self) {
                downloadConnections.remove(id)
                downloadJobs.remove(id)
            }
        }
    }

    private suspend fun streamIntoPart(
        id: String,
        source: LocalModelSource,
        url: String,
        partFile: File,
    ) = withContext(Dispatchers.IO) {
        var offset = if (partFile.isFile) partFile.length() else 0L
        if (offset > source.sizeBytes) {
            partFile.delete()
            offset = 0L
        }
        if (offset == source.sizeBytes) return@withContext
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "NestPilot/$PILOT_VERSION (Android; local model download)")
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
        }
        currentCoroutineContext().ensureActive()
        downloadConnections[id] = connection
        try {
            connection.connect()
            val response = connection.responseCode
            if (response == HttpURLConnection.HTTP_NOT_FOUND) throw IOException("模型文件不存在（HTTP 404），来源可能已更新。")
            if (response !in 200..299) throw IOException(httpFailureMessage(response))
            var append = false
            var fileOffset = 0L
            if (response == 206) {
                val range = connection.getHeaderField("Content-Range").orEmpty()
                val start = range.substringAfter("bytes ", "").substringBefore('-').toLongOrNull()
                if (start != null && start != offset) throw IOException("服务器续传位置与本地进度不一致。")
                append = offset > 0L
                fileOffset = offset
            }
            var downloaded = fileOffset
            var lastPublished = System.nanoTime()
            var lastBytes = downloaded
            val buffer = ByteArray(256 * 1024)
            FileOutputStream(partFile, append).use { output ->
                connection.inputStream.use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (downloaded + read > source.sizeBytes) {
                            throw IOException("服务器返回的数据超过模型预期大小。")
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.nanoTime()
                        if (now - lastPublished >= 500_000_000L || downloaded == source.sizeBytes) {
                            val elapsed = now - lastPublished
                            val speed = if (elapsed > 0L) (downloaded - lastBytes) * 1_000_000_000L / elapsed else 0L
                            withContext(Dispatchers.Main.immediate) {
                                updateDownloadProgress(id, downloaded, speed)
                            }
                            lastPublished = now
                            lastBytes = downloaded
                        }
                    }
                }
                output.flush()
            }
            withContext(Dispatchers.Main.immediate) { updateDownloadProgress(id, downloaded, 0L) }
            if (downloaded != source.sizeBytes) {
                throw IOException("连接提前结束：已保存 ${formatGb(downloaded / 1_000_000_000.0)} GB，可重试续传。")
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            if (downloadConnections[id] === connection) downloadConnections.remove(id)
            connection.disconnect()
        }
    }

    private fun updateDownloadProgress(id: String, downloaded: Long, speed: Long) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return
        val model = localModels[index]
        if (model.status != LocalModelStatus.DOWNLOADING) return
        localModels[index] = model.copy(
            bytesDownloaded = downloaded.coerceIn(0L, model.sizeBytes),
            bytesPerSecond = speed.coerceAtLeast(0L),
            error = null,
        )
    }

    private fun finishInstalled(id: String, source: LocalModelSource) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index >= 0) {
            localModels[index] = localModels[index].copy(
                status = LocalModelStatus.INSTALLED,
                bytesDownloaded = source.sizeBytes,
                bytesPerSecond = 0L,
                verifying = false,
                error = null,
            )
            if (defaultLocalModel() == null && defaultCloudEndpoint() == null) {
                defaultModel = DefaultModel.Local(id)
                persistDefaultLocal(id)
            }
        }
        refreshStorage()
    }

    private fun failDownload(
        id: String,
        source: LocalModelSource,
        message: String,
        resetBytes: Boolean = false,
    ) {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return
        val part = partFile(source)
        val bytes = if (resetBytes) 0L else min(part.length().coerceAtLeast(0L), source.sizeBytes)
        if (resetBytes && part.exists()) part.delete()
        localModels[index] = localModels[index].copy(
            status = if (bytes > 0L) LocalModelStatus.PAUSED else LocalModelStatus.AVAILABLE,
            bytesDownloaded = bytes,
            bytesPerSecond = 0L,
            verifying = false,
            error = message,
        )
        refreshStorage()
    }

    private fun httpFailureMessage(response: Int): String = when (response) {
        401, 403 -> "模型站点拒绝访问（HTTP $response）。"
        429 -> "模型站点请求过多（HTTP $response），请稍后重试。"
        in 500..599 -> "模型站点暂时不可用（HTTP $response）。"
        else -> "模型站点返回 HTTP $response。"
    }

    private fun friendlyDownloadError(error: Throwable?): String = when (error) {
        null -> "未知网络错误。"
        is UnknownHostException -> "无法解析模型站点，请检查网络或代理设置。"
        is SocketTimeoutException -> "连接超时，请检查网络后重试。"
        is SSLException -> "安全连接失败，请检查系统时间或网络代理。"
        else -> error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    }

    private suspend fun sha256Of(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(512 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { String.format(Locale.US, "%02x", it) }
    }

    private fun persistDefaultLocal(id: String) {
        modelPrefs.edit().putString(KEY_DEFAULT_LOCAL, id).apply()
    }

    fun setDefaultLocal(id: String) {
        val model = localModel(id) ?: return
        if (model.status != LocalModelStatus.INSTALLED) return
        defaultModel = DefaultModel.Local(id)
        persistDefaultLocal(id)
    }

    /** Returns false when local-only mode blocks changing to a cloud endpoint. */
    fun setDefaultCloud(id: String): Boolean {
        val target = endpoint(id) ?: return false
        if (localOnly) return false
        defaultModel = DefaultModel.Cloud(target.id)
        return true
    }

    /** Returns false when there is no installed local model to switch to yet. */
    fun updateLocalOnly(enabled: Boolean): Boolean {
        if (enabled && installedModels.isEmpty()) return false
        localOnly = enabled
        modelPrefs.edit().putBoolean(KEY_LOCAL_ONLY, enabled).apply()
        if (enabled && defaultModel is DefaultModel.Cloud) {
            installedModels.firstOrNull()?.let {
                defaultModel = DefaultModel.Local(it.id)
                persistDefaultLocal(it.id)
            }
        }
        return true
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
            if (local != null) persistDefaultLocal(local.id)
        }
    }

    private companion object {
        const val KEY_DEFAULT_LOCAL = "default_local_model"
        const val KEY_LOCAL_ONLY = "local_only"
        const val KEY_WIFI_ONLY = "wifi_only"
    }
}
