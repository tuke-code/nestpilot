// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Cloud-model phone agent. It sends the same nine OpenAPI phone tools as the
 * local path, runs each requested tool through [PhoneTools] and feeds the JSON
 * result back to the provider until the model answers without a tool call.
 * Requests and tool calls run on the caller's IO dispatcher.
 */
internal object CloudAgent {
    private const val MAX_ROUNDS = 12
    private const val MAX_TOOL_CALLS = 24
    private const val FALLBACK_NOTICE =
        "\n\n（当前云端模型或中转不支持手机工具调用，本次没有操作虚拟手机。）"

    suspend fun complete(
        context: Context,
        endpoint: CloudEndpoint,
        history: List<ChatMessage>,
        phoneTarget: String,
        phoneActionGate: PhoneActionGate? = null,
        onProgress: (String) -> Unit = {},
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
        var totalTokens: Int? = 0
        var executedCalls = 0

        for (round in 0 until MAX_ROUNDS) {
            currentCoroutineContext().ensureActive()
            val body = CloudToolProtocol.buildBody(endpoint, turns, PHONE_AGENT_SYSTEM_INSTRUCTION)
            val responseJson = try {
                CloudApi.executeAgentRequest(endpoint, CloudToolProtocol.url(endpoint), body)
            } catch (e: CloudApiException) {
                if (round == 0 && isToolUnsupportedError(e)) {
                    // Some relays/models support chat but reject the tools
                    // field. Keep ordinary chat working and say plainly that
                    // no phone action was taken.
                    val fallback = CloudApi.chatWithStats(endpoint, history)
                    return@withContext CloudChatResult(fallback.text + FALLBACK_NOTICE, fallback.outputTokens)
                }
                throw e
            }
            val step = CloudToolProtocol.parseStep(endpoint, responseJson)
            totalTokens = combineTokens(totalTokens, step.outputTokens)
            val assistant = step.assistant
            if (assistant.toolCalls.isEmpty()) {
                val text = assistant.text.trim()
                if (text.isEmpty()) {
                    throw CloudApiException("模型没有返回文本，可能被安全策略拦截或模型名不匹配。")
                }
                return@withContext CloudChatResult(text, totalTokens)
            }

            turns += assistant
            val results = ArrayList<CloudToolResult>()
            for (call in assistant.toolCalls) {
                executedCalls++
                if (executedCalls > MAX_TOOL_CALLS) {
                    throw CloudApiException("手机操作步骤太多，已停止（最多 $MAX_TOOL_CALLS 步）。")
                }
                currentCoroutineContext().ensureActive()
                val resultJson = PhoneTools.execute(phone, call.name, call.arguments, onProgress)
                val isError = runCatching {
                    JSONObject(resultJson).optBoolean("ok", true).not()
                }.getOrDefault(false)
                results += CloudToolResult(call.id, call.name, resultJson, isError)
            }
            turns += CloudAgentTurn.ToolResults(endpoint.provider.protocol, results)
        }
        throw CloudApiException("手机任务步骤过多，已停止。")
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
