// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Cloud-model phone agent. It sends the same phone-action, task-plan and
 * virtual-machine power tools as the local path, runs each requested tool
 * through [AgentToolExecutor] and feeds the JSON result back to the provider
 * until the model answers without a tool call. Requests and tool calls run on
 * the caller's IO dispatcher.
 *
 * There is deliberately no model-round or tool-call budget: a long article, a
 * form with many fields or a multi-page task must not end with an arbitrary
 * "too many steps" error. Repeated identical actions only add an advisory
 * `loop_hint` to the tool result; the tool still runs.
 */
internal object CloudAgent {
    private const val TAG = "NestPilotCloudAgent"
    private const val FALLBACK_NOTICE =
        "\n\n（当前云端模型或中转不支持手机工具调用，本次没有操作虚拟手机。）"

    suspend fun complete(
        context: Context,
        endpoint: CloudEndpoint,
        history: List<ChatMessage>,
        phoneTarget: String,
        phoneActionGate: PhoneActionGate? = null,
        taskProgress: PhoneTaskReporter? = null,
        onProgress: (String) -> Unit = {},
        vmPower: VirtualMachinePower? = null,
        pauseGate: PhoneTaskPauseGate? = null,
        resumeTask: PhoneTaskResume? = null,
        actionJournal: PhoneActionJournal? = null,
        onDelta: (String) -> Unit = {},
    ): CloudChatResult = withContext(Dispatchers.IO) {
        if (!endpoint.isValid()) throw CloudApiException("云端模型配置不完整，请重新配置。")
        val prepared = CloudApi.prepareHistory(history)
        if (prepared.isEmpty()) throw CloudApiException("没有可发送的消息。")
        if (prepared.first().role != ChatRole.USER) {
            throw CloudApiException("对话历史需要从用户消息开始。")
        }

        val turns = ArrayList<CloudAgentTurn>()
        for (message in prepared) turns += CloudAgentTurn.Message(message)
        val phone = VirtualPhone(context, phoneTarget, phoneActionGate)
        val virtualMachinePower = vmPower ?: AndroidVirtualMachinePower(context, phoneTarget)
        val executor = AgentToolExecutor(
            phone,
            virtualMachinePower,
            taskProgress,
            onProgress,
            actionJournal,
        )
        val systemInstruction =
            PHONE_AGENT_SYSTEM_INSTRUCTION + resumeTask?.instructionSuffix().orEmpty()
        var totalTokens: Int? = 0
        var round = 0

        while (true) {
            currentCoroutineContext().ensureActive()
            pauseGate?.awaitResumed()
            onDelta("")
            round++
            val body = CloudToolProtocol.buildBody(endpoint, turns, systemInstruction)
            val responseJson = try {
                if (endpoint.provider.protocol == CloudProtocol.OPENAI_CHAT) {
                    CloudApi.executeOpenAiChatStreaming(
                        endpoint,
                        CloudToolProtocol.url(endpoint),
                        body,
                        onDelta,
                    )
                } else {
                    CloudApi.executeAgentRequest(endpoint, CloudToolProtocol.url(endpoint), body)
                }
            } catch (e: CloudApiException) {
                if (round == 1 && isToolUnsupportedError(e)) {
                    // Some relays/models support chat but reject the tools
                    // field. Keep ordinary chat working and say plainly that
                    // no phone action was taken.
                    val fallback = CloudApi.chatWithStats(endpoint, history, onDelta = onDelta)
                    return@withContext CloudChatResult(
                        fallback.text + pilotLocalized(context, FALLBACK_NOTICE),
                        fallback.outputTokens,
                    )
                }
                throw e
            }
            val step = CloudToolProtocol.parseStep(endpoint, responseJson)
            totalTokens = combineTokens(totalTokens, step.outputTokens)
            val assistant = step.assistant
            if (assistant.toolCalls.isEmpty()) {
                val text = assistant.text.trim()
                if (text.isEmpty()) {
                    throw CloudApiException(
                        "模型没有返回文本，可能被安全策略拦截或模型名不匹配。",
                        emptyReply = true,
                    )
                }
                return@withContext CloudChatResult(text, totalTokens)
            }

            turns += assistant
            Log.d(TAG, "round $round: " + assistant.toolCalls.joinToString(",") { it.name })
            val results = ArrayList<CloudToolResult>()
            for (call in assistant.toolCalls) {
                currentCoroutineContext().ensureActive()
                pauseGate?.awaitResumed()
                val resultJson = executor.execute(call.name, call.arguments)
                val isError = runCatching {
                    JSONObject(resultJson).optBoolean("ok", true).not()
                }.getOrDefault(false)
                Log.d(TAG, "round $round ${call.name}: ${if (isError) "error" else "ok"}")
                results += CloudToolResult(call.id, call.name, resultJson, isError)
            }
            turns += CloudAgentTurn.ToolResults(endpoint.provider.protocol, results)
        }
        @Suppress("UNREACHABLE_CODE")
        throw CloudApiException("云端任务循环异常结束。")
    }

    private fun combineTokens(current: Int?, added: Int?): Int? =
        if (current != null && added != null) current + added else null

    /**
     * Best-effort recognition of a provider/relay that rejects tool definitions.
     * The message wording differs by provider, so status + a tool/function word
     * is used rather than relying on one exact error string.
     */
    internal fun isToolUnsupportedError(error: CloudApiException): Boolean {
        val status = error.statusCode ?: return false
        if (status !in setOf(400, 404, 422, 501)) return false
        val detail = error.message.orEmpty().lowercase()
        return detail.contains("tool") || detail.contains("function") ||
            detail.contains("工具") || detail.contains("函数")
    }
}

/**
 * Advisory-only repeat detection. It never blocks a tool call; after
 * [threshold] identical calls with the same arguments, the tool result carries
 * a `loop_hint` that asks the model to re-read the screen and change approach.
 * Read-screen, swipe and key/media actions are excluded because repeating them
 * can be part of a legitimate task (scrolling, volume, media controls).
 */
internal class CloudAgentLoopHints(
    private val threshold: Int = 4,
) {
    private val counts = HashMap<String, Int>()
    private val trackedTools = setOf(
        "open_app",
        "close_app",
        "tap_text",
        "tap",
        "input_text",
        "open_settings",
    )

    fun hint(name: String, arguments: String): String? {
        if (name !in trackedTools) return null
        val key = name + "\u0000" + arguments.trim()
        val attempts = (counts[key] ?: 0) + 1
        counts[key] = attempts
        if (attempts < threshold) return null
        return "同一个操作（$name）用相同参数已请求 $attempts 次；如果界面没有变化，请换一种做法，不要一直重复。"
    }
}
