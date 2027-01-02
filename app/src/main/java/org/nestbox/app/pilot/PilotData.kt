// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Local-model downloads fetch verified .litertlm files from the public model
// sources documented in docs/LOCAL-MODELS.md. Cloud endpoints are persisted
// with API keys encrypted by Android Keystore (see CloudStore.kt). Chat threads,
// branches and unfinished phone-task checkpoints are persisted under the app's
// private files directory; see ChatHistoryStore.kt.
package org.nestbox.app.pilot

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.StatFs
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.nestbox.app.Vm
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
import java.io.InputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import kotlin.math.ceil
import kotlin.math.min

    const val PILOT_VERSION = "1.0.13"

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

private val pilotStateLock = Any()
@Volatile
private var pilotStateInstance: PilotAppState? = null

/**
 * One app state per process. Activity recreation (for example folding the
 * phone) must not create a second chat writer while the first reply is still
 * running; process death is handled by [ChatHistoryStore], not by recreating
 * this object within the same process.
 */
internal fun sharedPilotAppState(context: Context): PilotAppState {
    pilotStateInstance?.let { return it }
    return synchronized(pilotStateLock) {
        pilotStateInstance ?: PilotAppState(context.applicationContext).also { pilotStateInstance = it }
    }
}

/**
 * App state for the first NestPilot UI slice.
 *
 * Local model files, downloads, pause/resume and SHA-256 verification are real
 * and persisted under the app's private `files/models` directory. Cloud
 * endpoints/keys are encrypted and persisted. Conversations, branches and
 * unfinished phone-task checkpoints are persisted under `files/` as well.
 */
@Stable
class PilotAppState(
    context: Context,
    chatHistoryFile: File = File(context.applicationContext.filesDir, "pilot_chat.json"),
    private val chatAttachmentDirectory: File = ChatAttachments.directory(context.applicationContext),
) {
    private val appContext = context.applicationContext
    private val modelPrefs = appContext.getSharedPreferences("pilot_model_prefs", Context.MODE_PRIVATE)
    private val cloudStore = CloudEndpointStore(appContext)
    private val modelsDir = File(appContext.filesDir, "models").apply { mkdirs() }
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chatScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val downloadConnections = ConcurrentHashMap<String, HttpURLConnection>()
    private val chatStore = ChatHistoryStore(chatHistoryFile)
    private val automationStore = AutomationStore(appContext)
    private val chatLoad = chatStore.load(chatAttachmentDirectory)
    private val restoredChat = (chatLoad as? ChatHistoryStore.LoadResult.Loaded)?.history

    val localModels = mutableStateListOf<LocalModel>().apply {
        LocalModelCatalog.models.forEach { add(restoredModel(it)) }
    }

    var localOnly by mutableStateOf(modelPrefs.getBoolean(KEY_LOCAL_ONLY, false))
    var wifiOnly by mutableStateOf(modelPrefs.getBoolean(KEY_WIFI_ONLY, true))
    var localInference by mutableStateOf(loadLocalInference())
        private set
    val cloudEndpoints = mutableStateListOf<CloudEndpoint>().apply { addAll(cloudStore.load()) }
    var defaultModel by mutableStateOf<DefaultModel>(restoredDefault())
    var totalStorageGb by mutableStateOf(0.0)
        private set
    var freeStorageGb by mutableStateOf(0.0)
        private set
    val chatMessages = mutableStateListOf<ChatMessage>().apply {
        val saved = restoredChat?.snapshot
        saved?.conversations?.firstOrNull { it.id == saved.activeConversationId }
            ?.messages
            ?.let { addAll(it) }
    }
    val chatConversations = mutableStateListOf<ChatConversation>().apply {
        restoredChat?.snapshot?.conversations?.let { addAll(it) }
    }
    /** Blocks risky phone tools until the visible chat dialog gets an explicit answer. */
    val phoneActionGate = PhoneActionGate()
    var activeConversationId by mutableStateOf(restoredChat?.snapshot?.activeConversationId ?: 1L)
        private set
    /** Last virtual phone used by chat; restored so "继续" still targets the right guest. */
    var chatPhoneTargetId by mutableStateOf(restoredChat?.snapshot?.activePhoneTargetId)
        private set
    /** True while the latest attempt to write chat history failed. */
    var chatSaveFailed by mutableStateOf(false)
        private set
    var chatSending by mutableStateOf(false)
        private set
    /** Prompt chosen on the templates screen, picked up by the chat composer. */
    var pendingChatDraft by mutableStateOf<String?>(null)
    val taskTemplates = mutableStateListOf<TaskTemplate>().apply { addAll(automationStore.loadTemplates()) }
    val scheduledTasks = mutableStateListOf<ScheduledTask>().apply { addAll(automationStore.loadSchedules()) }
    private val runStore = RunHistoryStore(appContext)
    private val runScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runHandler = Handler(Looper.getMainLooper())
    private val runScreenshotRequested = ConcurrentHashMap.newKeySet<String>()
    /** Recent phone-task runs, newest first, with optional local failure screenshots. */
    val runHistory = mutableStateListOf<TaskRunRecord>().apply { addAll(runStore.load()) }
    private val workflowStore = WorkflowStore(appContext)
    /** Recorded deterministic action sequences, newest first. */
    val workflows = mutableStateListOf<TaskWorkflow>().apply { addAll(workflowStore.load()) }
    var workflowRunning by mutableStateOf(false)
        private set
    var workflowRunId by mutableStateOf<String?>(null)
        private set
    var workflowRunName by mutableStateOf<String?>(null)
        private set
    var workflowRunProgress by mutableStateOf<String?>(null)
        private set
    private var workflowJob: Job? = null
    private val phoneTaskPauseGate = PhoneTaskPauseGate()
    private var chatJob: Job? = null
    private var cancelRequested = false
    private var activeChatPhoneTarget: String? = null

    /** The target of a reply currently being sent, even after the UI target changes. */
    internal val currentChatPhoneTarget: String? get() = activeChatPhoneTarget

    /** Unfinished phone plan, reusable only by the same conversation and target. */
    internal var resumablePhoneTask by mutableStateOf<PhoneTaskResume?>(restoredChat?.snapshot?.checkpoint)
        private set

    /** Live progress/plan for the inline agent task card; null when no phone action is running. */
    internal var phoneTask by mutableStateOf<PhoneTaskUiState?>(null)
        private set
    private var activePhoneTask: ActivePhoneTaskSnapshot? = null
    private var activeTaskOwner: ActiveTaskOwner? = null
    private var nextChatMessageId = restoredChat?.nextMessageId ?: 1L
    private var nextConversationId = restoredChat?.nextConversationId ?: 2L

    private data class ActiveTaskOwner(
        val conversationId: Long,
        val containerId: String?,
        val assistantId: Long,
    )

    init {
        when (val load = chatLoad) {
            is ChatHistoryStore.LoadResult.Loaded -> {
                val history = load.history
                if (history.needsRewrite) persistChats()
                if (!history.needsRewrite || !chatSaveFailed) pruneUnreferencedImages()
            }
            is ChatHistoryStore.LoadResult.Empty ->
                pruneUnreferencedImages()
            is ChatHistoryStore.LoadResult.Unreadable ->
                Log.w("JiqiaoChatHistory", "history was not loaded; backup=${load.backup?.absolutePath}")
        }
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

    fun newEndpointId(): String = "cloud-${UUID.randomUUID()}"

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
        val kind = modelPrefs.getString(KEY_DEFAULT_KIND, null)
        val id = modelPrefs.getString(KEY_DEFAULT_ID, null)
        if (kind == DEFAULT_KIND_CLOUD && !localOnly) {
            endpoint(id)?.let { return DefaultModel.Cloud(it.id) }
        }
        if (kind == DEFAULT_KIND_LOCAL && !id.isNullOrBlank()) {
            localModel(id)?.takeIf { it.status == LocalModelStatus.INSTALLED }
                ?.let { return DefaultModel.Local(it.id) }
        }
        // Migration from the previous preview, which only stored a local id.
        val legacy = modelPrefs.getString(KEY_DEFAULT_LOCAL, null)
        val local = installedModels.firstOrNull { it.id == legacy } ?: installedModels.firstOrNull()
        if (local != null) return DefaultModel.Local(local.id)
        if (!localOnly) cloudEndpoints.firstOrNull()?.let { return DefaultModel.Cloud(it.id) }
        return DefaultModel.Local("")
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

    private fun loadLocalInference(): LocalInferenceSettings = LocalInferenceSettings(
        backend = if (modelPrefs.getString(KEY_LOCAL_BACKEND, "gpu") == "cpu") {
            LocalComputeBackend.CPU
        } else {
            LocalComputeBackend.GPU
        },
        temperature = modelPrefs.getFloat(KEY_LOCAL_TEMPERATURE, 1.0f).toDouble(),
        topK = modelPrefs.getInt(KEY_LOCAL_TOP_K, 64),
        topP = modelPrefs.getFloat(KEY_LOCAL_TOP_P, 0.95f).toDouble(),
        contextTokens = modelPrefs.getInt(KEY_LOCAL_CONTEXT_TOKENS, 4096),
        thinkingBudget = modelPrefs.getInt(KEY_LOCAL_THINKING_BUDGET, 1024),
        speculativeDecoding = modelPrefs.getBoolean(KEY_LOCAL_SPECULATIVE_DECODING, true),
    ).normalized()

    fun updateLocalInference(settings: LocalInferenceSettings) {
        val next = settings.normalized()
        localInference = next
        modelPrefs.edit()
            .putString(
                KEY_LOCAL_BACKEND,
                if (next.backend == LocalComputeBackend.GPU) "gpu" else "cpu",
            )
            .putFloat(KEY_LOCAL_TEMPERATURE, next.temperature.toFloat())
            .putInt(KEY_LOCAL_TOP_K, next.topK)
            .putFloat(KEY_LOCAL_TOP_P, next.topP.toFloat())
            .putInt(KEY_LOCAL_CONTEXT_TOKENS, next.contextTokens)
            .putInt(KEY_LOCAL_THINKING_BUDGET, next.thinkingBudget)
            .putBoolean(KEY_LOCAL_SPECULATIVE_DECODING, next.speculativeDecoding)
            .apply()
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
            setRequestProperty("User-Agent", "Jiqiao/$PILOT_VERSION (Android; local model download)")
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

    /**
     * Removes an installed local model and its file. Downloads in progress
     * must be finished or paused by the UI; installed rows are the ones that
     * expose delete. If needed, the default falls back to another local model,
     * then to a configured cloud endpoint.
     */
    fun deleteLocalModel(id: String): Boolean {
        val index = localModels.indexOfFirst { it.id == id }
        if (index < 0) return false
        val model = localModels[index]
        if (model.status != LocalModelStatus.INSTALLED) return false
        val file = modelFile(model.source)
        if (file.exists() && !file.delete()) return false
        val part = partFile(model.source)
        if (part.exists()) part.delete()
        val wasDefault = (defaultModel as? DefaultModel.Local)?.id == id
        localModels[index] = model.copy(
            status = LocalModelStatus.AVAILABLE,
            bytesDownloaded = 0L,
            bytesPerSecond = 0L,
            verifying = false,
            error = null,
        )
        if (installedModels.isEmpty() && localOnly) {
            localOnly = false
            modelPrefs.edit().putBoolean(KEY_LOCAL_ONLY, false).apply()
        }
        if (wasDefault) {
            val nextLocal = installedModels.firstOrNull()
            if (nextLocal != null) {
                defaultModel = DefaultModel.Local(nextLocal.id)
                persistDefaultLocal(nextLocal.id)
            } else {
                val nextCloud = cloudEndpoints.firstOrNull()?.takeIf { !localOnly }
                if (nextCloud != null) {
                    defaultModel = DefaultModel.Cloud(nextCloud.id)
                    persistDefaultCloud(nextCloud.id)
                } else {
                    defaultModel = DefaultModel.Local("")
                    clearDefaultPreference()
                }
            }
        }
        refreshStorage()
        return true
    }

    private fun persistDefaultLocal(id: String) {
        modelPrefs.edit()
            .putString(KEY_DEFAULT_LOCAL, id)
            .putString(KEY_DEFAULT_KIND, DEFAULT_KIND_LOCAL)
            .putString(KEY_DEFAULT_ID, id)
            .apply()
    }

    private fun persistDefaultCloud(id: String) {
        modelPrefs.edit()
            .putString(KEY_DEFAULT_KIND, DEFAULT_KIND_CLOUD)
            .putString(KEY_DEFAULT_ID, id)
            .apply()
    }

    private fun clearDefaultPreference() {
        modelPrefs.edit()
            .remove(KEY_DEFAULT_KIND)
            .remove(KEY_DEFAULT_ID)
            .apply()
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
        persistDefaultCloud(target.id)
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

    // -----------------------------------------------------------------------
    // Real chat: local LiteRT-LM or the selected cloud provider
    // -----------------------------------------------------------------------

    fun hasChatModel(): Boolean = defaultLocalModel() != null || defaultCloudEndpoint() != null

    fun currentChatModelLabel(): String =
        defaultLocalModel()?.name ?: defaultCloudEndpoint()?.name ?: "选择模型"

    /** Remembers the virtual phone used by chat so recovery can target it again. */
    fun setChatPhoneTarget(id: String?) {
        val target = id?.takeIf { it.isNotBlank() }
        if (chatPhoneTargetId == target) return
        chatPhoneTargetId = target
        persistChats()
    }

    /** Pauses agent loops before their next step while the user operates the phone. */
    fun pausePhoneTaskForTakeover() {
        phoneTaskPauseGate.pause()
    }

    /** Lets paused agent loops continue after the user returns to the chat. */
    fun resumePhoneTaskAfterTakeover() {
        phoneTaskPauseGate.resume()
    }

    /** Cancels the active reply; a reported phone plan becomes a resume checkpoint. */
    fun cancelChatTask(): Boolean {
        if (!chatSending) return false
        cancelRequested = true
        chatJob?.cancel()
        return true
    }

    /** Cancels the active reply only when it is operating [containerId]. */
    fun cancelChatTaskIfTarget(containerId: String): Boolean {
        if (!chatSending || activeChatPhoneTarget != containerId) return false
        return cancelChatTask()
    }

    /** Resumes the saved phone task in the same conversation and target without typing “继续”. */
    fun continuePhoneTask(phoneTarget: String?): String? {
        if (chatSending) return "上一条消息还在回复中，请稍候。"
        if (workflowRunning) return "工作流正在运行，请稍候。"
        val checkpoint = resumablePhoneTask ?: return "没有可继续的任务。"
        if (checkpoint.conversationId != activeConversationId) return "这个检查点属于另一段对话。"
        if (checkpoint.containerId != phoneTarget) return "请先切回任务原来的虚拟手机，再继续。"
        if (!hasChatModel()) return "请先选择或配置一个模型。"
        return sendChatMessage(
            "继续",
            emptyList(),
            phoneTarget,
            RunRequestInfo(
                prompt = checkpoint.plan.joinToString(" → "),
                title = "继续：${checkpoint.plan.firstOrNull().orEmpty()}",
                source = TaskRunSource.CONTINUE,
            ),
        )
    }

    /** Saves a reusable prompt. Returns a user-facing error, or null when saved. */
    fun saveTaskTemplate(name: String, prompt: String): String? {
        if (taskTemplates.size >= AutomationCodec.MAX_TEMPLATES) {
            return "最多保存 ${AutomationCodec.MAX_TEMPLATES} 个任务模板。"
        }
        val cleanName = AutomationCodec.normalizeName(name)
        val cleanPrompt = prompt.trim()
        if (cleanName.isEmpty()) return "请输入模板名称。"
        if (cleanPrompt.isEmpty()) return "请输入指令内容。"
        if (cleanPrompt.length > AutomationCodec.MAX_TEMPLATE_PROMPT) {
            return "指令最多 ${AutomationCodec.MAX_TEMPLATE_PROMPT} 个字符。"
        }
        taskTemplates += TaskTemplate(
            id = "tpl-${UUID.randomUUID()}",
            name = cleanName,
            prompt = cleanPrompt,
            createdAt = System.currentTimeMillis(),
        )
        automationStore.saveTemplates(taskTemplates.toList())
        return null
    }

    fun deleteTaskTemplate(id: String): Boolean {
        val removed = taskTemplates.removeAll { it.id == id }
        if (removed) automationStore.saveTemplates(taskTemplates.toList())
        return removed
    }

    /** Schedules a saved template on one virtual phone. Returns a user-facing error or null. */
    fun scheduleTask(
        template: TaskTemplate,
        targetVmId: String,
        hour: Int,
        minute: Int,
        repeat: String,
    ): String? {
        if (scheduledTasks.size >= AutomationCodec.MAX_SCHEDULES) {
            return "最多保存 ${AutomationCodec.MAX_SCHEDULES} 个定时任务。"
        }
        if (targetVmId.isBlank()) return "请先选择一台虚拟手机。"
        if (hour !in 0..23 || minute !in 0..59) return "请选择有效的时间。"
        if (repeat !in ScheduledTask.REPEATS) return "请选择运行频率。"
        val now = System.currentTimeMillis()
        val task = ScheduledTask(
            id = "sch-${UUID.randomUUID()}",
            templateId = template.id,
            title = template.name,
            prompt = template.prompt,
            targetVmId = targetVmId,
            hour = hour,
            minute = minute,
            repeat = repeat,
            nextRunAt = ScheduledTask.nextScheduledRun(hour, minute, now),
            enabled = true,
            createdAt = now,
        )
        scheduledTasks += task
        automationStore.saveSchedules(scheduledTasks.toList())
        ScheduleAlarms.schedule(appContext, task)
        return null
    }

    fun deleteScheduledTask(id: String): Boolean {
        val removed = scheduledTasks.removeAll { it.id == id }
        if (removed) {
            ScheduleAlarms.cancel(appContext, id)
            automationStore.saveSchedules(scheduledTasks.toList())
        }
        return removed
    }

    /** Turns a schedule on or off. Re-enabling an expired task picks its next future time. */
    fun setScheduledTaskEnabled(id: String, enabled: Boolean): String? {
        val index = scheduledTasks.indexOfFirst { it.id == id }
        if (index < 0) return "找不到这个定时任务。"
        val current = scheduledTasks[index]
        val now = System.currentTimeMillis()
        val updated = current.copy(
            enabled = enabled,
            nextRunAt = if (enabled && current.nextRunAt <= now) {
                ScheduledTask.nextScheduledRun(current.hour, current.minute, now)
            } else {
                current.nextRunAt
            },
        )
        scheduledTasks[index] = updated
        automationStore.saveSchedules(scheduledTasks.toList())
        if (enabled) ScheduleAlarms.schedule(appContext, updated) else ScheduleAlarms.cancel(appContext, id)
        return null
    }

    /** Records an alarm that reached the app and prepares a daily task's next run. */
    fun markScheduledRun(id: String): ScheduledTask? {
        val index = scheduledTasks.indexOfFirst { it.id == id }
        if (index < 0) return null
        val now = System.currentTimeMillis()
        val current = scheduledTasks[index]
        val updated = if (current.isDaily) {
            current.copy(
                nextRunAt = ScheduledTask.nextScheduledRun(current.hour, current.minute, now),
                lastRunAt = now,
            )
        } else {
            current.copy(enabled = false, lastRunAt = now)
        }
        scheduledTasks[index] = updated
        automationStore.saveSchedules(scheduledTasks.toList())
        if (updated.enabled) ScheduleAlarms.schedule(appContext, updated) else ScheduleAlarms.cancel(appContext, id)
        return updated
    }

    /**
     * Re-arms saved alarms and moves daily tasks whose stored time is in the
     * past to their next occurrence. Called when the assistant starts.
     */
    fun syncScheduledTasks() {
        val now = System.currentTimeMillis()
        var changed = false
        for (index in scheduledTasks.indices) {
            val task = scheduledTasks[index]
            if (task.isDaily && task.nextRunAt <= now) {
                scheduledTasks[index] = task.copy(
                    nextRunAt = ScheduledTask.nextScheduledRun(task.hour, task.minute, now),
                )
                changed = true
            }
        }
        if (changed) automationStore.saveSchedules(scheduledTasks.toList())
        ScheduleAlarms.rescheduleAll(appContext, scheduledTasks.toList())
    }

    /** Removes one run record and any private failure screenshot it owns. */
    fun deleteRunRecord(id: String): Boolean {
        val index = runHistory.indexOfFirst { it.id == id }
        if (index < 0) return false
        val removed = runHistory.removeAt(index)
        runStore.deleteScreenshot(removed.screenshotFile)
        runStore.save(runHistory.toList())
        return true
    }

    /** Clears the run history and removes every saved failure screenshot. */
    fun clearRunHistory() {
        runHistory.clear()
        runStore.deleteAllScreenshots()
        runStore.save(emptyList())
    }

    /**
     * Saves a manually recorded gesture workflow. Returns a user-facing error
     * or null. Recording starts from the guest home screen, so playback also
     * returns there first.
     */
    fun addRecordedWorkflow(
        name: String,
        steps: List<WorkflowStep>,
        recordedWidth: Int,
        recordedHeight: Int,
        startsFromHome: Boolean = true,
    ): String? {
        if (workflows.size >= WorkflowCodec.MAX_WORKFLOWS) {
            return "最多保存 ${WorkflowCodec.MAX_WORKFLOWS} 个工作流。"
        }
        val cleanName = WorkflowCodec.normalizeName(name)
        if (cleanName.isEmpty()) return "请输入工作流名称。"
        if (steps.isEmpty()) return "没有可保存的操作步骤。"
        if (steps.size > WorkflowCodec.MAX_STEPS) return "工作流最多保存 ${WorkflowCodec.MAX_STEPS} 步。"
        if (steps.any { !WorkflowCodec.validStep(it) }) return "工作流中存在无效步骤。"
        val now = System.currentTimeMillis()
        workflows.add(
            0,
            TaskWorkflow(
                id = "wf-${UUID.randomUUID()}",
                name = cleanName,
                steps = steps.toList(),
                createdAt = now,
                updatedAt = now,
                source = TaskWorkflow.SOURCE_MANUAL,
                recordedWidth = recordedWidth.coerceAtLeast(0),
                recordedHeight = recordedHeight.coerceAtLeast(0),
                startsFromHome = startsFromHome,
            ),
        )
        workflowStore.save(workflows.toList())
        return null
    }

    /** Renames a workflow. Returns a user-facing error or null. */
    fun renameWorkflow(id: String, name: String): String? {
        val index = workflows.indexOfFirst { it.id == id }
        if (index < 0) return "找不到这个工作流。"
        val cleanName = WorkflowCodec.normalizeName(name)
        if (cleanName.isEmpty()) return "请输入工作流名称。"
        workflows[index] = workflows[index].copy(name = cleanName, updatedAt = System.currentTimeMillis())
        workflowStore.save(workflows.toList())
        return null
    }

    /** Deletes a workflow; the one currently running cannot be removed. */
    fun deleteWorkflow(id: String): Boolean {
        if (workflowRunning && workflowRunId == id) return false
        val removed = workflows.removeAll { it.id == id }
        if (removed) workflowStore.save(workflows.toList())
        return removed
    }

    /**
     * Starts a deterministic workflow run on [targetVmId]. The runner checks
     * the same risk gate as the agents, records a run-history entry and
     * captures a failure screenshot when a step fails.
     */
    fun runWorkflow(id: String, targetVmId: String?): String? {
        if (chatSending) return "上一条消息还在回复中，请稍候。"
        if (workflowRunning) return "已有工作流正在运行，请稍候。"
        val workflow = workflows.firstOrNull { it.id == id } ?: return "找不到这个工作流。"
        if (targetVmId.isNullOrBlank()) return "请先选择一台虚拟手机。"
        if (!Vm.isRunning(appContext, targetVmId)) return "请先启动目标虚拟手机，再运行工作流。"
        val runId = startRunRecord(
            info = RunRequestInfo(
                prompt = workflow.name,
                title = workflow.name,
                source = TaskRunSource.WORKFLOW,
                workflowId = workflow.id,
            ),
            assistantId = null,
            conversationId = null,
            phoneTarget = targetVmId,
            modelLabel = null,
        ) ?: return "无法创建运行记录。"
        workflowRunning = true
        workflowRunId = runId
        workflowRunName = workflow.name
        workflowRunProgress = "准备运行…"
        workflowJob = chatScope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    WorkflowPlayback(
                        context = appContext,
                        containerId = targetVmId,
                        phoneActionGate = phoneActionGate,
                        onProgress = { number, total, label ->
                            runHandler.post {
                                if (workflowRunId == runId) {
                                    workflowRunProgress = "$number/$total · $label"
                                }
                            }
                        },
                        onStepCompleted = { completed -> updateRunActionCount(runId, completed) },
                    ).run(workflow)
                }
                if (outcome.ok) {
                    finishRunRecord(
                        runId,
                        TaskRunStatus.SUCCESS,
                        "已完成 ${outcome.completedSteps} 步。",
                        null,
                    )
                } else {
                    val message = outcome.error ?: "工作流执行失败。"
                    finishRunRecord(
                        runId,
                        TaskRunStatus.FAILED,
                        message,
                        message,
                    )
                    requestRunScreenshot(runId, targetVmId)
                }
            } catch (ce: CancellationException) {
                finishRunRecord(runId, TaskRunStatus.CANCELLED, "工作流已停止。", null)
                throw ce
            } catch (t: Throwable) {
                val message = singleLine(t.message ?: "工作流执行失败。")
                finishRunRecord(runId, TaskRunStatus.FAILED, message, message)
                requestRunScreenshot(runId, targetVmId)
            } finally {
                workflowRunning = false
                workflowRunId = null
                workflowRunName = null
                workflowRunProgress = null
                workflowJob = null
            }
        }
        return null
    }

    /** Stops the active workflow after the current blocking phone operation returns. */
    fun cancelWorkflowRun(): Boolean {
        val job = workflowJob ?: return false
        job.cancel()
        return true
    }

    /**
     * Adds the user turn and a pending assistant bubble, then performs the
     * request off the main thread. Returns a user-facing error if the message
     * cannot be started; returns null when it was accepted. Keeping the draft
     * and attachments on the caller side lets the UI preserve them on failure.
     */
    fun sendChatMessage(
        text: String,
        attachments: List<ChatAttachment>,
        phoneTarget: String? = null,
        runInfo: RunRequestInfo? = null,
    ): String? {
        if (chatSending) return "上一条消息还在回复中，请稍候。"
        if (workflowRunning) return "工作流正在运行，请稍候。"
        val local = defaultLocalModel()
        val cloud = defaultCloudEndpoint()
        if (local == null && cloud == null) return "请先选择或配置一个模型。"
        val content = text.trim()
        if (content.isEmpty() && attachments.isEmpty()) return "请输入内容或添加附件。"
        if (attachments.size > 4) return "一条消息最多添加 4 个附件。"
        if (local != null) {
            val hasImages = attachments.any { it.kind == ChatAttachmentKind.IMAGE } ||
                chatMessages.any { message ->
                    message.role == ChatRole.USER && message.attachments.any { it.kind == ChatAttachmentKind.IMAGE }
                }
            if (hasImages) {
                return "当前本地模型只支持文本对话。请切换到云端视觉模型，或开始新对话。"
            }
        }
        chatPhoneTargetId = phoneTarget?.takeIf { it.isNotBlank() }
        val resumeTask = selectPhoneTaskResume(
            checkpoint = resumablePhoneTask,
            message = content,
            hasAttachments = attachments.isNotEmpty(),
            conversationId = activeConversationId,
            targetContainerId = phoneTarget,
        )
        resumablePhoneTask = null
        val userMessage = ChatMessage(
            id = nextChatMessageId++,
            role = ChatRole.USER,
            text = content,
            attachments = attachments.toList(),
        )
        val assistantId = nextChatMessageId++
        chatMessages += userMessage
        chatMessages += ChatMessage(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            text = "",
            pending = true,
        )
        chatSending = true
        val history = chatMessages.filter { it.id != assistantId && !it.pending }.toList()
        startReply(
            assistantId,
            history,
            local,
            cloud,
            responseModelLabel(local, cloud),
            phoneTarget,
            resumeTask,
            runInfo,
        )
        return null
    }

    /**
     * Removes the reply and its matching user turn. Messages after the round
     * are kept; this works for any assistant bubble because every turn is
     * stored as a user message followed by one assistant message.
     */
    fun deleteAssistantRound(assistantId: Long): String? {
        if (chatSending) return "正在回复中，请稍候。"
        val index = chatMessages.indexOfFirst { it.id == assistantId }
        if (index < 0 || chatMessages[index].role != ChatRole.ASSISTANT) return "找不到这条回复。"
        var userIndex = -1
        for (i in index - 1 downTo 0) {
            if (chatMessages[i].role == ChatRole.USER) {
                userIndex = i
                break
            }
        }
        if (userIndex < 0) return "找不到对应的用户消息。"
        chatMessages.removeAt(index)
        chatMessages.removeAt(userIndex)
        if (resumablePhoneTask?.conversationId == activeConversationId &&
            resumablePhoneTask?.assistantId == assistantId
        ) {
            resumablePhoneTask = null
        }
        syncActiveConversation()
        if (chatMessages.isEmpty() && resumablePhoneTask?.conversationId == activeConversationId) {
            resumablePhoneTask = null
        }
        persistChats()
        return null
    }

    /**
     * Re-asks the model from the user turn that produced [assistantId]. Any
     * messages after that turn are discarded (a branch from this point).
     */
    fun regenerateAssistantMessage(assistantId: Long, phoneTarget: String? = null): String? {
        if (chatSending) return "正在回复中，请稍候。"
        if (workflowRunning) return "工作流正在运行，请稍候。"
        val local = defaultLocalModel()
        val cloud = defaultCloudEndpoint()
        if (local == null && cloud == null) return "请先选择或配置一个模型。"
        val index = chatMessages.indexOfFirst { it.id == assistantId }
        if (index < 0 || chatMessages[index].role != ChatRole.ASSISTANT) return "找不到这条回复。"
        var userIndex = -1
        for (i in index - 1 downTo 0) {
            if (chatMessages[i].role == ChatRole.USER) {
                userIndex = i
                break
            }
        }
        if (userIndex < 0) return "找不到对应的用户消息。"
        val history = chatMessages.take(userIndex + 1).toList()
        if (local != null) {
            val hasImages = history.any { message ->
                message.role == ChatRole.USER && message.attachments.any { it.kind == ChatAttachmentKind.IMAGE }
            }
            if (hasImages) {
                return "当前本地模型只支持文本对话。请切换到云端视觉模型，或开始新对话。"
            }
        }
        val lastUser = history.lastOrNull { it.role == ChatRole.USER }
        chatPhoneTargetId = phoneTarget?.takeIf { it.isNotBlank() }
        val resumeTask = selectPhoneTaskResume(
            checkpoint = resumablePhoneTask,
            message = lastUser?.text.orEmpty(),
            hasAttachments = lastUser?.attachments?.isNotEmpty() == true,
            conversationId = activeConversationId,
            targetContainerId = phoneTarget,
        )
        resumablePhoneTask = null
        deleteMessagesFrom(userIndex + 1)
        val newAssistantId = nextChatMessageId++
        chatMessages += ChatMessage(
            id = newAssistantId,
            role = ChatRole.ASSISTANT,
            text = "",
            pending = true,
        )
        chatSending = true
        startReply(
            newAssistantId,
            history,
            local,
            cloud,
            responseModelLabel(local, cloud),
            phoneTarget,
            resumeTask,
            RunRequestInfo(
                prompt = lastUser?.text.orEmpty(),
                title = RunHistoryCodec.titleFor(lastUser?.text.orEmpty()),
            ),
        )
        return null
    }

    /** Archives the current conversation and starts an empty one. */
    fun startNewConversation(): Boolean {
        if (chatSending) return false
        syncActiveConversation()
        activeConversationId = nextConversationId++
        chatMessages.clear()
        persistChats()
        return true
    }

    /** Switches the visible chat to a saved conversation or branch. */
    fun switchConversation(id: Long): String? {
        if (chatSending) return "正在回复中，请稍候。"
        if (id == activeConversationId) return null
        val target = chatConversations.firstOrNull { it.id == id } ?: return "找不到这段对话。"
        syncActiveConversation()
        activeConversationId = target.id
        chatMessages.clear()
        chatMessages.addAll(target.messages)
        persistChats()
        return null
    }

    /** Renames a saved conversation without changing its messages or position. */
    fun renameConversation(id: Long, title: String): String? {
        if (chatSending) return "正在回复中，请稍候。"
        val clean = title.trim().replace(Regex("\\s+"), " ").take(40)
        if (clean.isEmpty()) return "名称不能为空。"
        syncActiveConversation()
        val index = chatConversations.indexOfFirst { it.id == id }
        if (index < 0) return "找不到这段对话。"
        chatConversations[index] = chatConversations[index].copy(title = clean)
        persistChats()
        return null
    }

    /**
     * Creates a branch at an assistant reply. The original conversation is
     * kept in [chatConversations]; the new active branch contains every turn
     * through [assistantId] and becomes the visible conversation.
     */
    fun forkConversationFrom(assistantId: Long): String? {
        if (chatSending) return "正在回复中，请稍候。"
        val index = chatMessages.indexOfFirst { it.id == assistantId }
        if (index < 0 || chatMessages[index].role != ChatRole.ASSISTANT) return "找不到要创建分支的回复。"
        syncActiveConversation()
        val forked = chatMessages.take(index + 1).toList()
        if (forked.isEmpty()) return "没有可创建分支的内容。"
        val baseTitle = conversationTitle(forked)
        val title = uniqueConversationTitle("分支 · ${baseTitle.take(22)}")
        val id = nextConversationId++
        chatConversations += ChatConversation(
            id = id,
            title = title,
            messages = forked,
            updatedAt = System.currentTimeMillis(),
        )
        activeConversationId = id
        chatMessages.clear()
        chatMessages.addAll(forked)
        persistChats()
        return null
    }

    /**
     * Deletes one saved conversation or the active thread. Deleting the active
     * thread starts a fresh empty one; deleting an archived thread leaves the
     * active thread alone. Only a checkpoint owned by this conversation is
     * removed. Unsent attachment paths supplied by the caller are preserved
     * when unreferenced images are pruned after a successful save.
     */
    fun deleteConversation(id: Long, keepAttachmentPaths: Set<String> = emptySet()): String? {
        if (chatSending) return "正在回复中，请稍候。"
        val isActive = id == activeConversationId
        val index = chatConversations.indexOfFirst { it.id == id }
        if (!isActive && index < 0) return "找不到这段对话。"
        if (isActive) {
            if (index >= 0) chatConversations.removeAt(index)
            chatMessages.clear()
            activeConversationId = nextConversationId++
        } else {
            chatConversations.removeAt(index)
        }
        if (resumablePhoneTask?.conversationId == id) resumablePhoneTask = null
        persistChats()
        if (!chatSaveFailed) pruneUnreferencedImages(keepAttachmentPaths)
        return null
    }

    /** Removes every conversation, branch and task checkpoint; starts empty. */
    fun clearAllConversations(keepAttachmentPaths: Set<String> = emptySet()): String? {
        if (chatSending) return "正在回复中，请稍候。"
        chatConversations.clear()
        chatMessages.clear()
        resumablePhoneTask = null
        activePhoneTask = null
        activeTaskOwner = null
        phoneTask = null
        activeConversationId = nextConversationId++
        persistChats()
        if (!chatSaveFailed) pruneUnreferencedImages(keepAttachmentPaths)
        return null
    }

    /** Readable, app-language Markdown transcript of every saved conversation. */
    internal fun exportChatHistoryMarkdown(): String {
        syncActiveConversation()
        return ChatHistoryExport.markdown(
            snapshot = ChatHistorySnapshot(
                conversations = chatConversations.toList(),
                activeConversationId = activeConversationId,
                activePhoneTargetId = chatPhoneTargetId,
                checkpoint = resumablePhoneTask,
                activeTask = activePhoneTask,
            ),
            exportedAt = System.currentTimeMillis(),
            english = isEnglishUi(appContext),
        )
    }

    /**
     * Writes a ZIP with the same full history JSON and every referenced image
     * file. The output stream is closed by the writer.
     */
    suspend fun exportChatBackup(output: OutputStream): Boolean {
        if (chatSending) return false
        syncActiveConversation()
        val snapshot = ChatHistorySnapshot(
            conversations = chatConversations.toList(),
            activeConversationId = activeConversationId,
            activePhoneTargetId = chatPhoneTargetId,
            checkpoint = resumablePhoneTask,
            activeTask = activePhoneTask,
        )
        return withContext(Dispatchers.IO) {
            try {
                ChatBackup.write(output, snapshot, chatAttachmentDirectory, System.currentTimeMillis())
                true
            } catch (e: Exception) {
                Log.w("JiqiaoChatBackup", "could not write backup", e)
                false
            }
        }
    }

    /**
     * Unpacks and validates a backup into a private cache directory. Throws
     * [ChatBackupException] with a user-facing reason when it is not a valid
     * Jiqiao backup. The caller must eventually call [PendingChatBackup.discard].
     */
    internal suspend fun stageChatBackup(input: InputStream): PendingChatBackup {
        val staging = File(appContext.cacheDir, "chat-backup-${UUID.randomUUID()}")
        return withContext(Dispatchers.IO) { ChatBackup.stage(input, staging) }
    }

    /**
     * Merges or replaces conversations with a previously staged backup.
     * Images are copied under fresh names first; the visible state changes only
     * on the main thread and only when no reply is in progress. Returns a
     * user-facing error or null on success.
     */
    internal suspend fun importChatBackup(
        pending: PendingChatBackup,
        merge: Boolean,
        keepAttachmentPaths: Set<String> = emptySet(),
    ): String? {
        if (chatSending) return "正在回复中，请稍候。"
        val prepared = try {
            withContext(Dispatchers.IO) {
                val copied = ChatBackup.copyImages(pending, chatAttachmentDirectory)
                val snapshot = ChatBackup.withImagePaths(pending.snapshot, copied)
                Triple(snapshot, copied, copied.values.map { File(it) }.toList())
            }
        } catch (e: ChatBackupException) {
            return e.message ?: "无法导入备份。"
        } catch (e: Exception) {
            Log.w("JiqiaoChatBackup", "could not copy backup images", e)
            return "无法导入备份：${e.message ?: "无法写入图片"}"
        }
        val imported = prepared.first
        var wasSending = false
        val error = withContext(Dispatchers.Main.immediate) {
            if (chatSending) {
                wasSending = true
                return@withContext "正在回复中，请稍候。"
            }
            if (merge) {
                mergeImportedConversations(imported, keepAttachmentPaths)
            } else {
                replaceWithImportedConversations(imported, keepAttachmentPaths)
            }
            null
        }
        if (wasSending) {
            withContext(Dispatchers.IO) {
                prepared.third.forEach { runCatching { it.delete() } }
            }
        }
        return error
    }

    private fun mergeImportedConversations(imported: ChatHistorySnapshot, keepAttachmentPaths: Set<String>) {
        syncActiveConversation()
        val now = System.currentTimeMillis()
        var order = 0
        for (conversation in imported.conversations) {
            val messages = conversation.messages.map { message ->
                message.copy(
                    id = nextChatMessageId++,
                    pending = false,
                    progress = null,
                )
            }
            if (messages.isEmpty()) continue
            val title = uniqueConversationTitle(conversation.title.ifBlank { "导入的对话" })
            chatConversations += ChatConversation(
                id = nextConversationId++,
                title = title,
                messages = messages,
                updatedAt = now - order,
            )
            order++
        }
        persistChats()
        if (!chatSaveFailed) pruneUnreferencedImages(keepAttachmentPaths)
    }

    private fun replaceWithImportedConversations(imported: ChatHistorySnapshot, keepAttachmentPaths: Set<String>) {
        val conversationIds = HashMap<Long, Long>()
        val messageIds = HashMap<Long, Long>()
        chatConversations.clear()
        chatMessages.clear()
        resumablePhoneTask = null
        activePhoneTask = null
        activeTaskOwner = null
        phoneTask = null
        for (conversation in imported.conversations) {
            val newConversationId = nextConversationId++
            conversationIds[conversation.id] = newConversationId
            val messages = conversation.messages.map { message ->
                val newMessageId = nextChatMessageId++
                messageIds[message.id] = newMessageId
                message.copy(
                    id = newMessageId,
                    pending = false,
                    progress = null,
                )
            }
            chatConversations += ChatConversation(
                id = newConversationId,
                title = conversation.title.ifBlank { "导入的对话" },
                messages = messages,
                updatedAt = conversation.updatedAt,
            )
        }
        resumablePhoneTask = imported.checkpoint?.let { checkpoint ->
            val conversation = conversationIds[checkpoint.conversationId]
            val assistant = checkpoint.assistantId?.let { messageIds[it] }
            if (conversation == null || (checkpoint.assistantId != null && assistant == null)) {
                null
            } else {
                checkpoint.copy(conversationId = conversation, assistantId = assistant)
            }
        }
        chatPhoneTargetId = imported.activePhoneTargetId
        activeConversationId = conversationIds[imported.activeConversationId]
            ?: chatConversations.maxByOrNull { it.updatedAt }?.id
            ?: nextConversationId++
        chatMessages.addAll(chatConversations.firstOrNull { it.id == activeConversationId }?.messages.orEmpty())
        persistChats()
        if (!chatSaveFailed) pruneUnreferencedImages(keepAttachmentPaths)
    }

    private fun conversationTitle(messages: List<ChatMessage>): String {
        val first = messages.firstOrNull { it.role == ChatRole.USER && it.text.isNotBlank() }
            ?.text
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(20)
            .orEmpty()
        return first.ifBlank { "新对话" }
    }

    private fun uniqueConversationTitle(base: String): String {
        var candidate = base.take(32)
        var suffixNumber = 2
        while (chatConversations.any { it.title == candidate }) {
            val suffix = " $suffixNumber"
            candidate = base.take((32 - suffix.length).coerceAtLeast(1)) + suffix
            suffixNumber++
        }
        return candidate
    }

    private fun syncActiveConversation() {
        val index = chatConversations.indexOfFirst { it.id == activeConversationId }
        if (chatMessages.isEmpty()) {
            if (index >= 0) chatConversations.removeAt(index)
            return
        }
        val title = if (index >= 0) {
            chatConversations[index].title
        } else {
            uniqueConversationTitle(conversationTitle(chatMessages.toList()))
        }
        val record = ChatConversation(
            id = activeConversationId,
            title = title,
            messages = chatMessages.toList(),
            updatedAt = System.currentTimeMillis(),
        )
        if (index >= 0) {
            chatConversations[index] = record
        } else {
            chatConversations += record
        }
    }

    /**
     * Writes the current chat, active phone target, resumable checkpoint and
     * in-flight task as one atomic snapshot. A failure keeps the in-memory
     * state untouched and surfaces [chatSaveFailed] to the chat surface.
     */
    private fun persistChats() {
        syncActiveConversation()
        val snapshot = ChatHistorySnapshot(
            conversations = chatConversations.toList(),
            activeConversationId = activeConversationId,
            activePhoneTargetId = chatPhoneTargetId,
            checkpoint = resumablePhoneTask,
            activeTask = activePhoneTask,
        )
        val saved = try {
            chatStore.save(snapshot)
        } catch (e: Exception) {
            Log.w("JiqiaoChatHistory", "could not serialize chat history", e)
            false
        }
        chatSaveFailed = !saved
    }

    /** Prunes unreferenced private images, optionally keeping unsent draft files. */
    private fun pruneUnreferencedImages(extraKeep: Set<String> = emptySet()) {
        val referenced = chatConversations.asSequence()
            .flatMap { it.messages.asSequence() }
            .flatMap { it.attachments.asSequence() }
            .filter { it.kind == ChatAttachmentKind.IMAGE }
            .map { it.path }
            .toSet()
        ChatAttachments.pruneUnreferenced(chatAttachmentDirectory, referenced + extraKeep)
    }

    /**
     * Applies a task report only while its reply is still the active job.
     * Posted reports from an earlier reply are ignored, so a late progress
     * callback cannot overwrite a newer checkpoint or resurrect a finished task.
     */
    private fun onTaskProgress(owner: ActiveTaskOwner, task: PhoneTaskUiState?) {
        if (activeTaskOwner != owner) return
        phoneTask = task
        activePhoneTask = task?.let {
            ActivePhoneTaskSnapshot(
                conversationId = owner.conversationId,
                containerId = owner.containerId,
                assistantId = owner.assistantId,
                task = it,
            )
        }
        persistChats()
    }

    private fun startRunRecord(
        info: RunRequestInfo,
        assistantId: Long?,
        conversationId: Long?,
        phoneTarget: String?,
        modelLabel: String?,
    ): String? {
        if (phoneTarget.isNullOrBlank()) return null
        val prompt = info.prompt.trim().take(RunHistoryCodec.MAX_PROMPT)
        val record = TaskRunRecord(
            id = "run-${UUID.randomUUID()}",
            title = RunHistoryCodec.titleFor(info.title ?: prompt, "手机任务"),
            prompt = prompt,
            source = info.source,
            scheduleId = info.scheduleId,
            workflowId = info.workflowId,
            conversationId = conversationId,
            assistantId = assistantId,
            vmId = phoneTarget,
            modelLabel = modelLabel?.takeIf { it.isNotBlank() },
            startedAt = System.currentTimeMillis(),
        )
        runHistory.add(0, record)
        while (runHistory.size > RunHistoryCodec.MAX_RUNS) {
            val dropped = runHistory.removeAt(runHistory.lastIndex)
            runStore.deleteScreenshot(dropped.screenshotFile)
        }
        runStore.save(runHistory.toList())
        return record.id
    }

    private fun recordRunAction(runId: String?, entry: PhoneActionLogEntry) {
        updateRunActionCount(runId, entry.index)
    }

    private fun updateRunActionCount(runId: String?, count: Int) {
        if (runId == null) return
        runHandler.post {
            val index = runHistory.indexOfFirst { it.id == runId }
            if (index >= 0 && count > runHistory[index].actionCount) {
                runHistory[index] = runHistory[index].copy(actionCount = count)
                runStore.save(runHistory.toList())
            }
        }
    }

    private fun finishRunRecord(
        runId: String?,
        status: TaskRunStatus,
        summary: String,
        error: String?,
    ) {
        if (runId == null) return
        val index = runHistory.indexOfFirst { it.id == runId }
        if (index < 0 || runHistory[index].status != TaskRunStatus.RUNNING) return
        runHistory[index] = runHistory[index].copy(
            status = status,
            finishedAt = System.currentTimeMillis(),
            summary = RunHistoryCodec.summarize(summary),
            error = RunHistoryCodec.truncateError(error),
        )
        runStore.save(runHistory.toList())
    }

    /**
     * Captures the guest screen once for a failed run. This is best-effort,
     * runs on the IO scope and never delays the chat loop. A failed capture is
     * forgotten so the final error handler may try again while the VM lives.
     */
    private fun requestRunScreenshot(runId: String?, containerId: String?) {
        if (runId == null || containerId.isNullOrBlank()) return
        if (!runScreenshotRequested.add(runId)) return
        runScope.launch {
            val name = RunScreenshots.capture(appContext, containerId, runId)
            if (name == null) {
                runScreenshotRequested.remove(runId)
                return@launch
            }
            runHandler.post {
                val index = runHistory.indexOfFirst { it.id == runId }
                if (index < 0) {
                    runStore.deleteScreenshot(name)
                } else {
                    runHistory[index] = runHistory[index].copy(screenshotFile = name)
                    runStore.save(runHistory.toList())
                }
            }
        }
    }

    private fun startReply(
        assistantId: Long,
        history: List<ChatMessage>,
        local: LocalModel?,
        cloud: CloudEndpoint?,
        modelLabel: String,
        phoneTarget: String?,
        resumeTask: PhoneTaskResume? = null,
        runInfo: RunRequestInfo? = null,
    ) {
        val conversationId = activeConversationId
        val mainHandler = Handler(Looper.getMainLooper())
        val onProgress: (String) -> Unit = { status ->
            mainHandler.post {
                updateChatMessage(assistantId) { message ->
                    if (message.pending) message.copy(progress = compactLabel(status)) else message
                }
            }
        }
        val runId = startRunRecord(
            info = runInfo ?: RunRequestInfo(
                prompt = history.lastOrNull { it.role == ChatRole.USER }?.text.orEmpty(),
            ),
            assistantId = assistantId,
            conversationId = conversationId,
            phoneTarget = phoneTarget,
            modelLabel = modelLabel,
        )
        val actionJournal = PhoneActionJournal { entry ->
            mainHandler.post {
                updateChatMessage(assistantId) { message ->
                    message.copy(
                        phoneActions = (message.phoneActions + entry)
                            .takeLast(PhoneActionJournal.MAX_ENTRIES),
                    )
                }
                persistChats()
            }
            recordRunAction(runId, entry)
            if (!entry.ok) requestRunScreenshot(runId, phoneTarget)
        }
        chatPhoneTargetId = phoneTarget?.takeIf { it.isNotBlank() }
        phoneTask = null
        activePhoneTask = null
        val owner = ActiveTaskOwner(conversationId, phoneTarget, assistantId)
        activeTaskOwner = owner
        val taskReporter = PhoneTaskReporter { task ->
            mainHandler.post { onTaskProgress(owner, task) }
        }
        resumeTask?.let { task ->
            taskReporter.updatePlan(task.plan, task.currentStep)
            // Persist the restored plan immediately instead of waiting for the
            // posted callback; a process death right after resuming must not
            // lose the checkpoint that was just consumed.
            onTaskProgress(owner, taskReporter.snapshot())
        }
        activeChatPhoneTarget = phoneTarget
        cancelRequested = false
        var completedNormally = false
        chatJob = chatScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var outputTokens: Int? = null
            var backendLabel: String? = null
            var runtimeNotice: String? = null
            val attemptToken = java.util.concurrent.atomic.AtomicInteger(0)
            val firstDeltaAt = java.util.concurrent.atomic.AtomicLong(0L)
            var effectiveResume = resumeTask
            var attempt = 1
            var attemptStartedAt = startedAt
            try {
                while (true) {
                    val token = attempt
                    attemptStartedAt = SystemClock.elapsedRealtime()
                    attemptToken.set(token)
                    val onDelta: (String) -> Unit = { partial ->
                        if (attemptToken.get() == token) {
                            if (partial.isNotEmpty()) {
                                firstDeltaAt.compareAndSet(0L, SystemClock.elapsedRealtime())
                            }
                            mainHandler.post {
                                if (attemptToken.get() == token) {
                                    updateChatMessage(assistantId) { message ->
                                        if (message.pending) {
                                            message.copy(
                                                text = partial,
                                                progress = if (partial.isNotBlank()) null else message.progress,
                                            )
                                        } else {
                                            message
                                        }
                                    }
                                }
                            }
                        }
                    }
                    try {
                        val replyText = when {
                            local != null -> {
                                val reply = LocalChat.complete(
                                    context = appContext,
                                    model = local,
                                    history = history,
                                    settings = localInference,
                                    phoneTarget = phoneTarget,
                                    onProgress = onProgress,
                                    phoneActionGate = phoneActionGate,
                                    taskProgress = taskReporter,
                                    pauseGate = phoneTaskPauseGate,
                                    resumeTask = effectiveResume,
                                    actionJournal = actionJournal,
                                    onDelta = onDelta,
                                )
                                outputTokens = reply.outputTokens
                                backendLabel = reply.backend?.label
                                runtimeNotice = reply.runtimeNotice
                                reply.text
                            }
                            cloud != null -> {
                                val reply = if (phoneTarget != null) {
                                    CloudAgent.complete(
                                        context = appContext,
                                        endpoint = cloud,
                                        history = history,
                                        phoneTarget = phoneTarget,
                                        phoneActionGate = phoneActionGate,
                                        taskProgress = taskReporter,
                                        onProgress = onProgress,
                                        pauseGate = phoneTaskPauseGate,
                                        resumeTask = effectiveResume,
                                        actionJournal = actionJournal,
                                        onDelta = onDelta,
                                    )
                                } else {
                                    CloudApi.chatWithStats(cloud, history, onDelta = onDelta)
                                }
                                outputTokens = reply.outputTokens
                                reply.text
                            }
                            else -> throw CloudApiException("请先选择或配置一个模型。")
                        }
                        currentCoroutineContext().ensureActive()
                        completedNormally = true
                        attemptToken.set(0)
                        val elapsed = SystemClock.elapsedRealtime() - startedAt
                        val firstDelta = firstDeltaAt.get().takeIf { it > 0L }
                        updateChatMessage(assistantId) {
                            it.copy(
                                text = replyText,
                                pending = false,
                                progress = null,
                                error = false,
                                phoneActions = actionJournal.snapshot(),
                                metrics = ChatMetrics(
                                    elapsedMs = elapsed,
                                    firstTokenMs = firstDelta?.let { at -> at - attemptStartedAt },
                                    outputTokens = outputTokens,
                                    modelLabel = modelLabel,
                                    backendLabel = backendLabel,
                                    runtimeNotice = runtimeNotice,
                                ),
                            )
                        }
                        finishRunRecord(runId, TaskRunStatus.SUCCESS, replyText, null)
                        break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        if (t.isEmptyReply() && attempt == 1) {
                            attemptToken.set(0)
                            firstDeltaAt.set(0L)
                            val snapshot = taskReporter.snapshot()
                            effectiveResume = phoneTaskResumeAfterReply(
                                conversationId = conversationId,
                                containerId = phoneTarget,
                                snapshot = snapshot,
                                completedNormally = false,
                                assistantId = assistantId,
                            ) ?: effectiveResume
                            outputTokens = null
                            backendLabel = null
                            runtimeNotice = null
                            attempt = 2
                            updateChatMessage(assistantId) {
                                it.copy(
                                    text = "",
                                    progress = "正在自动重试…",
                                    pending = true,
                                    error = false,
                                )
                            }
                            persistChats()
                            continue
                        }
                        throw t
                    }
                }
            } catch (ce: CancellationException) {
                attemptToken.set(0)
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val interrupted = phoneTaskResumeAfterReply(
                    conversationId = conversationId,
                    containerId = phoneTarget,
                    snapshot = taskReporter.snapshot(),
                    completedNormally = false,
                    assistantId = assistantId,
                )
                val partial = chatMessages.firstOrNull { it.id == assistantId }?.text.orEmpty()
                val text = when {
                    cancelRequested && interrupted != null ->
                        "任务已取消。发送“继续”可以从第 ${interrupted.resumableStep} 步接着执行。"
                    cancelRequested && partial.isNotBlank() ->
                        partial.trimEnd() + "\n\n（已停止生成）"
                    else -> "已停止生成。"
                }
                updateChatMessage(assistantId) {
                    it.copy(
                        text = text,
                        pending = false,
                        progress = null,
                        error = true,
                        phoneActions = actionJournal.snapshot(),
                        metrics = ChatMetrics(elapsedMs = elapsed, modelLabel = modelLabel),
                    )
                }
                finishRunRecord(
                    runId,
                    if (cancelRequested) TaskRunStatus.CANCELLED else TaskRunStatus.INTERRUPTED,
                    text,
                    if (cancelRequested) null else text,
                )
                if (!cancelRequested) requestRunScreenshot(runId, phoneTarget)
                throw ce
            } catch (t: Throwable) {
                attemptToken.set(0)
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                val hasPlan = taskReporter.snapshot()?.plan?.isNotEmpty() == true
                val message = if (t.isEmptyReply()) {
                    if (hasPlan) {
                        "模型没有返回文本，已自动重试一次，任务已暂停。可以点击下方“继续执行”。"
                    } else {
                        "模型没有返回文本，已自动重试一次。请重新发送。"
                    }
                } else {
                    chatErrorMessage(t)
                }
                updateChatMessage(assistantId) {
                    it.copy(
                        text = message,
                        pending = false,
                        progress = null,
                        error = true,
                        phoneActions = actionJournal.snapshot(),
                        metrics = ChatMetrics(elapsedMs = elapsed, modelLabel = modelLabel),
                    )
                }
                finishRunRecord(runId, TaskRunStatus.FAILED, message, message)
                requestRunScreenshot(runId, phoneTarget)
            } finally {
                attemptToken.set(0)
                resumablePhoneTask = phoneTaskResumeAfterReply(
                    conversationId = conversationId,
                    containerId = phoneTarget,
                    snapshot = taskReporter.snapshot(),
                    completedNormally = completedNormally,
                    assistantId = assistantId,
                )
                activeTaskOwner = null
                activePhoneTask = null
                phoneTask = null
                taskReporter.finish()
                phoneTaskPauseGate.resume()
                activeChatPhoneTarget = null
                cancelRequested = false
                chatJob = null
                chatSending = false
                val pendingRun = runHistory.firstOrNull {
                    it.id == runId && it.status == TaskRunStatus.RUNNING
                }
                if (pendingRun != null) {
                    finishRunRecord(
                        runId,
                        if (completedNormally) TaskRunStatus.SUCCESS else TaskRunStatus.INTERRUPTED,
                        pendingRun.summary.ifBlank { if (completedNormally) "已完成" else "任务未正常结束。" },
                        if (completedNormally) null else "任务未正常结束。",
                    )
                    if (!completedNormally) requestRunScreenshot(runId, phoneTarget)
                }
                persistChats()
            }
        }
        persistChats()
    }

    private fun responseModelLabel(local: LocalModel?, cloud: CloudEndpoint?): String = when {
        local != null -> local.name
        cloud != null -> "${cloud.name} · ${cloud.modelId}"
        else -> "未选择模型"
    }

    private fun deleteMessagesFrom(start: Int) {
        if (start < 0) return
        while (chatMessages.size > start) {
            chatMessages.removeAt(chatMessages.lastIndex)
        }
    }

    private fun updateChatMessage(id: Long, transform: (ChatMessage) -> ChatMessage) {
        val index = chatMessages.indexOfFirst { it.id == id }
        if (index >= 0) chatMessages[index] = transform(chatMessages[index])
    }

    private fun Throwable.isEmptyReply(): Boolean = when (this) {
        is LocalChatException -> emptyReply
        is CloudApiException -> emptyReply
        else -> false
    }

    private fun chatErrorMessage(error: Throwable): String = when (error) {
        is PhoneTaskGuardException ->
            error.message?.takeIf { it.isNotBlank() } ?: "任务已暂停。请查看当前界面后发送“继续”。"
        is CloudApiException, is LocalChatException ->
            error.message?.takeIf { it.isNotBlank() } ?: "请求失败，请稍后重试。"
        is OutOfMemoryError -> "内存不足，无法完成回复。请关闭其他应用或改用更小的模型。"
        is UnsatisfiedLinkError -> "本地 LiteRT-LM 运行时未能加载。"
        else -> "请求失败，请检查模型配置和网络后重试。"
    }

    fun nameIsTaken(name: String, exceptId: String?): Boolean =
        cloudEndpoints.any { it.id != exceptId && it.name.equals(name.trim(), ignoreCase = true) }

    /**
     * Persists the endpoint list with its keys encrypted. Returns false when
     * Android Keystore/storage refused the write, leaving memory unchanged.
     */
    fun saveEndpoint(endpoint: CloudEndpoint): Boolean {
        val updated = cloudEndpoints.toMutableList()
        val index = updated.indexOfFirst { it.id == endpoint.id }
        if (index >= 0) updated[index] = endpoint else updated.add(endpoint)
        if (!cloudStore.save(updated)) return false
        cloudEndpoints.clear()
        cloudEndpoints.addAll(updated)
        if (defaultLocalModel() == null && defaultCloudEndpoint() == null && !localOnly) {
            defaultModel = DefaultModel.Cloud(endpoint.id)
            persistDefaultCloud(endpoint.id)
        }
        return true
    }

    fun deleteEndpoint(id: String): Boolean {
        val updated = cloudEndpoints.filterNot { it.id == id }
        if (!cloudStore.save(updated)) return false
        cloudEndpoints.clear()
        cloudEndpoints.addAll(updated)
        if ((defaultModel as? DefaultModel.Cloud)?.id == id) {
            val local = installedModels.firstOrNull()
            val nextCloud = cloudEndpoints.firstOrNull()?.takeIf { !localOnly }
            when {
                local != null -> {
                    defaultModel = DefaultModel.Local(local.id)
                    persistDefaultLocal(local.id)
                }
                nextCloud != null -> {
                    defaultModel = DefaultModel.Cloud(nextCloud.id)
                    persistDefaultCloud(nextCloud.id)
                }
                else -> {
                    defaultModel = DefaultModel.Local("")
                    clearDefaultPreference()
                }
            }
        }
        return true
    }

    private companion object {
        const val KEY_DEFAULT_LOCAL = "default_local_model"
        const val KEY_DEFAULT_KIND = "default_model_kind"
        const val KEY_DEFAULT_ID = "default_model_id"
        const val KEY_LOCAL_ONLY = "local_only"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_LOCAL_BACKEND = "local_inference_backend"
        const val KEY_LOCAL_TEMPERATURE = "local_inference_temperature"
        const val KEY_LOCAL_TOP_K = "local_inference_top_k"
        const val KEY_LOCAL_TOP_P = "local_inference_top_p"
        const val KEY_LOCAL_CONTEXT_TOKENS = "local_inference_context_tokens"
        const val KEY_LOCAL_THINKING_BUDGET = "local_inference_thinking_budget"
        const val KEY_LOCAL_SPECULATIVE_DECODING = "local_inference_speculative_decoding"
        const val DEFAULT_KIND_LOCAL = "local"
        const val DEFAULT_KIND_CLOUD = "cloud"
    }
}
