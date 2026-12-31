// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Text-only on-device smoke test for downloaded .litertlm files. It uses the
// official LiteRT-LM Android runtime (Apache-2.0) with the user's chosen
// GPU/CPU backend. No prompt, text or model file leaves the device.
package org.nestbox.app.pilot

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class LocalRunStatus { IDLE, LOADING, GENERATING, DONE, ERROR, STOPPED }

/**
 * Owns one LiteRT-LM engine for a test screen. Each run loads the selected
 * model fresh, sends one short text prompt and then closes the native engine.
 * That keeps the first proof simple and avoids holding gigabytes of RAM while
 * the user is elsewhere in the app.
 */
@Stable
class LocalLiteRtRunner(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runJob: Job? = null

    @Volatile
    private var engine: Engine? = null

    @Volatile
    private var conversation: Conversation? = null

    var status by mutableStateOf(LocalRunStatus.IDLE)
        private set
    var busy by mutableStateOf(false)
        private set
    var elapsedMs by mutableStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var output by mutableStateOf("")
        private set
    var fallbackNotice by mutableStateOf<String?>(null)
        private set
    var backendUsed by mutableStateOf<LocalComputeBackend?>(null)
        private set
    var runtimeNotice by mutableStateOf<String?>(null)
        private set

    fun start(
        model: LocalModel,
        prompt: String,
        settings: LocalInferenceSettings = LocalInferenceSettings(),
    ): Boolean {
        if (busy) return false
        val input = prompt.trim()
        if (input.isEmpty()) {
            error = "请先输入要试运行的提示词。"
            status = LocalRunStatus.ERROR
            return false
        }
        val file = File(File(appContext.filesDir, "models"), model.source.fileName)
        if (!file.isFile || file.length() != model.source.sizeBytes) {
            error = "本地模型文件不完整，请回到模型页重新下载并等待校验完成。"
            status = LocalRunStatus.ERROR
            return false
        }
        output = ""
        fallbackNotice = null
        error = null
        backendUsed = null
        runtimeNotice = null
        elapsedMs = 0L
        busy = true
        status = LocalRunStatus.LOADING
        val startedAt = SystemClock.elapsedRealtime()
        runJob = scope.launch {
            var loaded: Engine? = null
            var chat: Conversation? = null
            try {
                val cacheDir = File(appContext.cacheDir, "litertlm").apply { mkdirs() }
                val capabilities = LocalRuntime.inspect(file)
                val opened = withContext(Dispatchers.IO) {
                    LocalRuntime.openEngine(
                        file = file,
                        cacheDir = cacheDir,
                        settings = settings,
                        capabilities = capabilities,
                    )
                }
                engine = opened.engine
                loaded = opened.engine
                backendUsed = opened.backend
                runtimeNotice = opened.warning
                status = LocalRunStatus.GENERATING
                withContext(Dispatchers.IO) {
                    val active = loaded ?: error("LiteRT-LM 引擎没有初始化")
                    val created = active.createConversation(
                        LocalRuntime.conversationConfig(
                            systemInstruction = "你正在机巧的本地试运行中。请直接、简洁地回答，不要调用工具。",
                            baseMaxOutputTokens = 160,
                            settings = settings,
                            capabilities = capabilities,
                        ),
                    )
                    conversation = created
                    chat = created
                    val message = created.sendMessage(input)
                    val rawText = message.contents.contents
                        .filterIsInstance<Content.Text>()
                        .joinToString("") { it.text }
                    val text = visibleLocalReply(rawText)
                    withContext(Dispatchers.Main.immediate) {
                        if (text.isEmpty()) {
                            output = ""
                            fallbackNotice =
                                "模型这次没有给出最终回答（可能只返回了思考过程；结束原因：${message.finishReason ?: "未知"}）。"
                        } else {
                            output = text
                            fallbackNotice = null
                        }
                        elapsedMs = SystemClock.elapsedRealtime() - startedAt
                    }
                }
                elapsedMs = SystemClock.elapsedRealtime() - startedAt
                status = LocalRunStatus.DONE
            } catch (ce: CancellationException) {
                status = LocalRunStatus.STOPPED
                throw ce
            } catch (t: Throwable) {
                error = friendlyRuntimeError(t)
                elapsedMs = SystemClock.elapsedRealtime() - startedAt
                status = LocalRunStatus.ERROR
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    try {
                        chat?.close()
                    } catch (_: Throwable) {
                    }
                    try {
                        loaded?.close()
                    } catch (_: Throwable) {
                    }
                }
                conversation = null
                engine = null
                busy = false
            }
        }
        return true
    }

    fun cancel() {
        if (!busy) return
        status = LocalRunStatus.STOPPED
        val active = conversation
        if (active != null) {
            try {
                active.cancelProcess()
            } catch (_: Throwable) {
            }
        }
        runJob?.cancel()
    }

    /** Called when the test screen leaves composition. */
    fun dispose() {
        cancel()
        runJob = null
    }

    private fun friendlyRuntimeError(error: Throwable): String = when (error) {
        is OutOfMemoryError -> "内存不足，模型无法加载。请关闭其他应用，或改试更小的模型。"
        is UnsatisfiedLinkError -> "LiteRT-LM 原生库没有正确打包：${error.message ?: "加载失败"}"
        is NoClassDefFoundError -> "LiteRT-LM 运行时缺少类：${error.message ?: "未知"}。"
        else -> error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    }
}
