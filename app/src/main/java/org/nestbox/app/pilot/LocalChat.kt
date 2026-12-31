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
    private const val SYSTEM_INSTRUCTION_TEXT_ONLY =
        "你是 NestPilot 的本地助手。当前本地模型不支持工具调用，不能操作虚拟手机。若用户要求打开应用、点击、输入或修改手机，直接说明当前模型不支持工具调用，并建议在模型选择中改用支持工具调用的本地模型（例如 Gemma 4 或 Qwen2.5）；不要只列出手动步骤，也不要声称已经操作。其他问题照常直接、简洁地回答。使用用户的语言；不要输出思考过程或思考标签。"
    private const val SYSTEM_INSTRUCTION_NO_PHONE =
        "你是 NestPilot 的本地助手。当前没有可操作的目标虚拟手机。若用户要求操作手机，请说明需要先在对话页选择并启动虚拟手机；不要只列出手动步骤，也不要声称已经操作。其他问题照常直接、简洁地回答。使用用户的语言；不要输出思考过程或思考标签。"
    private const val SYSTEM_INSTRUCTION_TOOLS =
        "你是 NestPilot 的本地助手，可以通过工具操作已连接的虚拟手机。用户要求打开、关闭应用，点击、长按、输入、滑动、调节音量或媒体、发送按键、进入系统设置栏目或查看手机界面时，必须调用工具实际执行；不要只给手动步骤，也不要让用户自己去操作。不要声称做了工具没有完成的事，只有工具成功后才能说成功；若工具结果包含 needs_user_action 或停在系统弹窗，必须把需要用户处理的情况如实说明，不能忽略。每次操作后重新读取界面确认变化；界面没有变化时换一种方式，不要反复点击同一个位置。遇到登录、注册、验证码、支付密码或会员/VIP提示时，不要代为登录、注册或猜测凭据，要如实说明实际状态（例如仅能试听）。付款、购买、下单、充值、转账等敏感操作会要求用户确认；如果工具返回未获确认，立即停止这一步并告诉用户操作已取消，不要重试，也不要改用坐标或其他方式绕过。手机操作之外的问题正常回答。使用用户的语言，回答简洁；不要输出思考过程或思考标签。"

    suspend fun complete(
        context: Context,
        model: LocalModel,
        history: List<ChatMessage>,
        settings: LocalInferenceSettings = LocalInferenceSettings(),
        phoneTarget: String? = null,
        onProgress: (String) -> Unit = {},
        phoneActionGate: PhoneActionGate? = null,
    ): LocalChatReply {
        val file = File(File(context.filesDir, "models"), model.source.fileName)
        if (!file.isFile || file.length() != model.source.sizeBytes) {
            throw LocalChatException("本地模型文件不完整，请回到模型页重新下载并等待校验完成。")
        }
        val prompt = buildPrompt(history)
        return withContext(Dispatchers.IO) {
            val capabilities = LocalRuntime.inspect(file)
            val target = phoneTarget?.takeIf { it.isNotBlank() }
            val supportsTools = capabilities?.supportsFunctionCalling == true
            val canOperatePhone = supportsTools && target != null
            val systemInstruction = when {
                canOperatePhone -> SYSTEM_INSTRUCTION_TOOLS
                supportsTools -> SYSTEM_INSTRUCTION_NO_PHONE
                else -> SYSTEM_INSTRUCTION_TEXT_ONLY
            }
            val toolProviders = if (supportsTools && target != null) {
                PhoneTools.providers(VirtualPhone(context, target, phoneActionGate), onProgress)
            } else {
                emptyList()
            }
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
                        systemInstruction = systemInstruction,
                        baseMaxOutputTokens = MAX_OUTPUT_TOKENS,
                        settings = settings,
                        capabilities = capabilities,
                        tools = toolProviders,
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
