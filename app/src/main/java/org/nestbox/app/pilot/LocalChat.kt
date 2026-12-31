// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Text chat for an installed local model through the official LiteRT-LM
// runtime. Each call is self-contained: the model is loaded, given a compact
// transcript of the session, and released. Image input is rejected here; the
// UI tells the user to pick a vision-capable cloud model for that.
package org.nestbox.app.pilot

import android.content.Context
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LocalChatException(message: String) : Exception(message)

data class LocalChatReply(
    val text: String,
    val outputTokens: Int?,
    val backend: LocalComputeBackend? = null,
    val runtimeNotice: String? = null,
)

object LocalChat {
    private const val MAX_OUTPUT_TOKENS = 512
    private const val MAX_ATTACHMENT_CHARS = 12_000
    private const val MAX_TRANSCRIPT_CHARS = 48_000
    private const val SYSTEM_INSTRUCTION =
        "你是 NestPilot 的本地助手。请直接、简洁地回答最后一条用户消息，使用用户使用的语言；不要复述对话记录，也不要声称能操作你无法操作的设备。"

    suspend fun complete(
        context: Context,
        model: LocalModel,
        history: List<ChatMessage>,
        settings: LocalInferenceSettings = LocalInferenceSettings(),
    ): LocalChatReply {
        val file = File(File(context.filesDir, "models"), model.source.fileName)
        if (!file.isFile || file.length() != model.source.sizeBytes) {
            throw LocalChatException("本地模型文件不完整，请回到模型页重新下载并等待校验完成。")
        }
        val prompt = buildPrompt(history)
        return withContext(Dispatchers.IO) {
            val capabilities = LocalRuntime.inspect(file)
            val opened = try {
                LocalRuntime.openEngine(
                    file = file,
                    cacheDir = File(context.cacheDir, "litertlm").apply { mkdirs() },
                    settings = settings,
                    capabilities = capabilities,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: LocalChatException) {
                throw e
            } catch (t: Throwable) {
                throw LocalChatException(friendlyError(t))
            }
            val engine = opened.engine
            var conversation: Conversation? = null
            try {
                val active = engine.createConversation(
                    LocalRuntime.conversationConfig(
                        systemInstruction = SYSTEM_INSTRUCTION,
                        baseMaxOutputTokens = MAX_OUTPUT_TOKENS,
                        settings = settings,
                        capabilities = capabilities,
                    ),
                )
                conversation = active
                val message = active.sendMessage(prompt)
                val rawText = message.contents.contents
                    .filterIsInstance<Content.Text>()
                    .joinToString("") { it.text }
                val text = visibleLocalReply(rawText)
                if (text.isEmpty()) {
                    throw LocalChatException(
                        if (rawText.isBlank()) {
                            "本地模型没有返回文本。"
                        } else {
                            "本地模型只生成了思考过程，没有给出最终回答。"
                        },
                    )
                }
                // LiteRT-LM reports decode steps through executor stats. When
                // MTP is active its emitted tokens are counted as well.
                val stats = message.executorStats?.metrics
                val plain = stats?.get("plain_steps")?.toInt() ?: 0
                val mtp = stats?.get("mtp_emitted_tokens")?.toInt() ?: 0
                LocalChatReply(
                    text = text,
                    outputTokens = (plain + mtp).takeIf { it > 0 },
                    backend = opened.backend,
                    runtimeNotice = opened.warning,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: LocalChatException) {
                throw e
            } catch (t: Throwable) {
                throw LocalChatException(friendlyError(t))
            } finally {
                try {
                    conversation?.close()
                } catch (_: Throwable) {
                }
                try {
                    engine.close()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun buildPrompt(history: List<ChatMessage>): String {
        val transcript = StringBuilder()
        for (message in history) {
            if (message.pending) continue
            if (message.role == ChatRole.ASSISTANT && message.error) continue
            val parts = ArrayList<String>()
            if (message.text.isNotBlank()) parts += message.text.trim()
            for (attachment in message.attachments) {
                when (attachment.kind) {
                    ChatAttachmentKind.IMAGE ->
                        throw LocalChatException("当前本地模型只支持文本对话，请切换到云端视觉模型或开始新对话。")
                    ChatAttachmentKind.TEXT -> {
                        val content = attachment.text.orEmpty()
                        val clipped = if (content.length > MAX_ATTACHMENT_CHARS) {
                            content.take(MAX_ATTACHMENT_CHARS) + "\n…（附件内容已截断）"
                        } else {
                            content
                        }
                        if (clipped.isNotBlank()) parts += "附件《${attachment.name}》:\n$clipped"
                    }
                }
            }
            val content = parts.joinToString("\n\n")
            if (content.isBlank()) continue
            transcript.append(if (message.role == ChatRole.USER) "用户：" else "助手：")
                .append('\n').append(content).append("\n\n")
        }
        if (transcript.isBlank()) throw LocalChatException("没有可发送的内容。")
        var text = transcript.toString().trim()
        if (text.length > MAX_TRANSCRIPT_CHARS) {
            text = "（较早的对话已省略）\n" + text.takeLast(MAX_TRANSCRIPT_CHARS)
        }
        return "下面是与你的对话记录。请以助手身份回答最后一条用户消息，直接输出回复内容。\n\n$text"
    }

    private fun friendlyError(error: Throwable): String = when (error) {
        is OutOfMemoryError -> "内存不足，本地模型无法加载。请关闭其他应用或改试更小的模型。"
        is UnsatisfiedLinkError -> "LiteRT-LM 原生库没有正确打包：${error.message ?: "加载失败"}"
        is NoClassDefFoundError -> "LiteRT-LM 运行时缺少类：${error.message ?: "未知"}"
        else -> error.message?.takeIf { it.isNotBlank() } ?: "本地模型推理失败。"
    }
}
