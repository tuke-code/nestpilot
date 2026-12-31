// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One function call requested by a cloud model. */
internal data class CloudToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

/** The phone tool's JSON result, tied back to the model's call id. */
internal data class CloudToolResult(
    val callId: String,
    val name: String,
    val content: String,
    val isError: Boolean,
)

/**
 * Provider-neutral transcript for one cloud agent run. Initial user/assistant
 * history is kept as [Message]; each model response that requested tools is
 * kept as [Assistant] with the provider's own replayable representation, so
 * reasoning blocks, thought signatures and provider-specific fields survive
 * the next round trip unchanged.
 */
internal sealed interface CloudAgentTurn {
    data class Message(val message: PreparedMessage) : CloudAgentTurn

    data class Assistant(
        val protocol: CloudProtocol,
        val text: String,
        val toolCalls: List<CloudToolCall>,
        val raw: JSONObject,
    ) : CloudAgentTurn

    data class ToolResults(
        val protocol: CloudProtocol,
        val results: List<CloudToolResult>,
    ) : CloudAgentTurn
}

internal data class CloudAgentStep(
    val assistant: CloudAgentTurn.Assistant,
    val outputTokens: Int?,
)

/**
 * Builds tool-enabled requests and parses model turns for the four cloud
 * protocols already supported by [CloudApi]. The phone tool schemas are the
 * same OpenAPI JSON used by the local LiteRT-LM path.
 */
internal object CloudToolProtocol {
    internal fun url(endpoint: CloudEndpoint): String = when (endpoint.provider.protocol) {
        CloudProtocol.OPENAI_CHAT -> CloudApi.openAiChatUrl(endpoint.baseUrl)
        CloudProtocol.OPENAI_RESPONSES -> CloudApi.openAiResponsesUrl(endpoint.baseUrl)
        CloudProtocol.ANTHROPIC_MESSAGES -> CloudApi.anthropicMessagesUrl(endpoint.baseUrl)
        CloudProtocol.GEMINI -> CloudApi.geminiChatUrl(endpoint.baseUrl, endpoint.modelId, endpoint.apiKey)
    }

    internal fun buildBody(
        endpoint: CloudEndpoint,
        turns: List<CloudAgentTurn>,
        systemInstruction: String,
    ): JSONObject = when (endpoint.provider.protocol) {
        CloudProtocol.OPENAI_CHAT -> openAiChatBody(endpoint, turns, systemInstruction)
        CloudProtocol.OPENAI_RESPONSES -> openAiResponsesBody(endpoint, turns, systemInstruction)
        CloudProtocol.ANTHROPIC_MESSAGES -> anthropicBody(endpoint, turns, systemInstruction)
        CloudProtocol.GEMINI -> geminiBody(endpoint, turns, systemInstruction)
    }

    internal fun parseStep(endpoint: CloudEndpoint, json: String): CloudAgentStep {
        val root = CloudApi.parseAgentEnvelope(json, endpoint.apiKey)
        return try {
            val step = when (endpoint.provider.protocol) {
                CloudProtocol.OPENAI_CHAT -> parseOpenAiChat(root)
                CloudProtocol.OPENAI_RESPONSES -> parseOpenAiResponses(root)
                CloudProtocol.ANTHROPIC_MESSAGES -> parseAnthropic(root)
                CloudProtocol.GEMINI -> parseGemini(root)
            }
            step.copy(outputTokens = CloudApi.parseOutputTokens(endpoint.provider.protocol, json))
        } catch (e: CloudApiException) {
            throw e
        } catch (_: Exception) {
            throw CloudApiException("服务响应格式异常，请检查接口地址、协议类型和模型名。")
        }
    }

    // ---------------------------------------------------------------------
    // Request construction
    // ---------------------------------------------------------------------

    private fun openAiChatBody(
        endpoint: CloudEndpoint,
        turns: List<CloudAgentTurn>,
        systemInstruction: String,
    ): JSONObject {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemInstruction))
        for (turn in turns) {
            when (turn) {
                is CloudAgentTurn.Message -> messages.put(openAiChatHistoryMessage(turn.message))
                is CloudAgentTurn.Assistant -> {
                    requireProtocol(endpoint, turn.protocol)
                    messages.put(turn.raw)
                }
                is CloudAgentTurn.ToolResults -> {
                    requireProtocol(endpoint, turn.protocol)
                    for (result in turn.results) {
                        messages.put(
                            JSONObject()
                                .put("role", "tool")
                                .put("tool_call_id", result.callId)
                                .put("content", result.content),
                        )
                    }
                }
            }
        }
        return JSONObject()
            .put("model", endpoint.modelId)
            .put("messages", messages)
            .put("tools", openAiTools())
    }

    private fun openAiResponsesBody(
        endpoint: CloudEndpoint,
        turns: List<CloudAgentTurn>,
        systemInstruction: String,
    ): JSONObject {
        val input = JSONArray()
        for (turn in turns) {
            when (turn) {
                is CloudAgentTurn.Message -> input.put(openAiResponsesHistoryMessage(turn.message))
                is CloudAgentTurn.Assistant -> {
                    requireProtocol(endpoint, turn.protocol)
                    val output = turn.raw.optJSONArray("output") ?: JSONArray()
                    for (i in 0 until output.length()) {
                        output.optJSONObject(i)?.let(input::put)
                    }
                }
                is CloudAgentTurn.ToolResults -> {
                    requireProtocol(endpoint, turn.protocol)
                    for (result in turn.results) {
                        input.put(
                            JSONObject()
                                .put("type", "function_call_output")
                                .put("call_id", result.callId)
                                .put("output", result.content),
                        )
                    }
                }
            }
        }
        return JSONObject()
            .put("model", endpoint.modelId)
            .put("instructions", systemInstruction)
            .put("input", input)
            .put("tools", openAiResponsesTools())
    }

    private fun anthropicBody(
        endpoint: CloudEndpoint,
        turns: List<CloudAgentTurn>,
        systemInstruction: String,
    ): JSONObject {
        val messages = JSONArray()
        for (turn in turns) {
            when (turn) {
                is CloudAgentTurn.Message -> messages.put(anthropicHistoryMessage(turn.message))
                is CloudAgentTurn.Assistant -> {
                    requireProtocol(endpoint, turn.protocol)
                    messages.put(
                        JSONObject()
                            .put("role", "assistant")
                            .put("content", turn.raw.getJSONArray("content")),
                    )
                }
                is CloudAgentTurn.ToolResults -> {
                    requireProtocol(endpoint, turn.protocol)
                    val blocks = JSONArray()
                    for (result in turn.results) {
                        val block = JSONObject()
                            .put("type", "tool_result")
                            .put("tool_use_id", result.callId)
                            .put("content", result.content)
                        if (result.isError) block.put("is_error", true)
                        blocks.put(block)
                    }
                    messages.put(JSONObject().put("role", "user").put("content", blocks))
                }
            }
        }
        return JSONObject()
            .put("model", endpoint.modelId)
            .put("max_tokens", 2048)
            .put("system", systemInstruction)
            .put("messages", messages)
            .put("tools", anthropicTools())
    }

    private fun geminiBody(
        endpoint: CloudEndpoint,
        turns: List<CloudAgentTurn>,
        systemInstruction: String,
    ): JSONObject {
        val contents = JSONArray()
        for (turn in turns) {
            when (turn) {
                is CloudAgentTurn.Message -> contents.put(geminiHistoryContent(turn.message))
                is CloudAgentTurn.Assistant -> {
                    requireProtocol(endpoint, turn.protocol)
                    contents.put(
                        JSONObject()
                            .put("role", "model")
                            .put("parts", turn.raw.getJSONArray("parts")),
                    )
                }
                is CloudAgentTurn.ToolResults -> {
                    requireProtocol(endpoint, turn.protocol)
                    val parts = JSONArray()
                    for (result in turn.results) {
                        parts.put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject()
                                    .put("name", result.name)
                                    .put("response", JSONObject().put("result", result.content)),
                            ),
                        )
                    }
                    contents.put(JSONObject().put("role", "user").put("parts", parts))
                }
            }
        }
        return JSONObject()
            .put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
            )
            .put("contents", contents)
            .put("tools", geminiTools())
    }

    private fun openAiChatHistoryMessage(message: PreparedMessage): JSONObject {
        val item = JSONObject().put("role", if (message.role == ChatRole.USER) "user" else "assistant")
        if (message.images.isEmpty()) {
            item.put("content", message.text)
        } else {
            val parts = JSONArray()
            if (message.text.isNotBlank()) {
                parts.put(JSONObject().put("type", "text").put("text", message.text))
            }
            for (image in message.images) {
                parts.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject().put("url", "data:${image.mime};base64,${image.base64}"),
                        ),
                )
            }
            item.put("content", parts)
        }
        return item
    }

    private fun openAiResponsesHistoryMessage(message: PreparedMessage): JSONObject {
        val item = JSONObject().put("role", if (message.role == ChatRole.USER) "user" else "assistant")
        if (message.images.isEmpty()) {
            item.put("content", message.text)
        } else {
            val parts = JSONArray()
            if (message.text.isNotBlank()) {
                parts.put(JSONObject().put("type", "input_text").put("text", message.text))
            }
            for (image in message.images) {
                parts.put(
                    JSONObject()
                        .put("type", "input_image")
                        .put("image_url", "data:${image.mime};base64,${image.base64}"),
                )
            }
            item.put("content", parts)
        }
        return item
    }

    private fun anthropicHistoryMessage(message: PreparedMessage): JSONObject {
        val content = JSONArray()
        if (message.text.isNotBlank()) {
            content.put(JSONObject().put("type", "text").put("text", message.text))
        }
        for (image in message.images) {
            content.put(
                JSONObject()
                    .put("type", "image")
                    .put(
                        "source",
                        JSONObject()
                            .put("type", "base64")
                            .put("media_type", image.mime)
                            .put("data", image.base64),
                    ),
            )
        }
        return JSONObject()
            .put("role", if (message.role == ChatRole.USER) "user" else "assistant")
            .put("content", content)
    }

    private fun geminiHistoryContent(message: PreparedMessage): JSONObject {
        val parts = JSONArray()
        if (message.text.isNotBlank()) {
            parts.put(JSONObject().put("text", message.text))
        }
        for (image in message.images) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", image.mime)
                        .put("data", image.base64),
                ),
            )
        }
        return JSONObject()
            .put("role", if (message.role == ChatRole.USER) "user" else "model")
            .put("parts", parts)
    }

    private fun openAiTools(): JSONArray {
        val tools = JSONArray()
        for (specJson in PHONE_TOOL_JSONS) {
            val spec = JSONObject(specJson)
            tools.put(
                JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", spec.getString("name"))
                            .put("description", spec.optString("description"))
                            .put("parameters", spec.optJSONObject("parameters") ?: emptySchema()),
                    ),
            )
        }
        return tools
    }

    private fun openAiResponsesTools(): JSONArray {
        val tools = JSONArray()
        for (specJson in PHONE_TOOL_JSONS) {
            val spec = JSONObject(specJson)
            tools.put(
                JSONObject()
                    .put("type", "function")
                    .put("name", spec.getString("name"))
                    .put("description", spec.optString("description"))
                    .put("parameters", spec.optJSONObject("parameters") ?: emptySchema()),
            )
        }
        return tools
    }

    private fun anthropicTools(): JSONArray = toolSpecs(parametersKey = "input_schema")

    private fun geminiTools(): JSONArray {
        val declarations = toolSpecs()
        return JSONArray().put(JSONObject().put("function_declarations", declarations))
    }

    private fun toolSpecs(parametersKey: String = "parameters"): JSONArray {
        val tools = JSONArray()
        for (specJson in PHONE_TOOL_JSONS) {
            val spec = JSONObject(specJson)
            val tool = JSONObject()
                .put("name", spec.getString("name"))
                .put("description", spec.optString("description"))
                .put(parametersKey, spec.optJSONObject("parameters") ?: emptySchema())
            tools.put(tool)
        }
        return tools
    }

    private fun emptySchema(): JSONObject =
        JSONObject().put("type", "object").put("properties", JSONObject())

    private fun requireProtocol(endpoint: CloudEndpoint, protocol: CloudProtocol) {
        if (endpoint.provider.protocol != protocol) {
            throw CloudApiException("云端工具调用的协议不一致。")
        }
    }

    // ---------------------------------------------------------------------
    // Response parsing
    // ---------------------------------------------------------------------

    private fun parseOpenAiChat(root: JSONObject): CloudAgentStep {
        val choices = root.optJSONArray("choices")
            ?: throw CloudApiException("服务响应没有 choices。")
        val choice = choices.optJSONObject(0)
            ?: throw CloudApiException("服务响应没有 choices。")
        val message = choice.optJSONObject("message")
            ?: throw CloudApiException("服务响应没有 message。")
        val text = contentText(message.opt("content"))
        val calls = ArrayList<CloudToolCall>()
        val outgoingCalls = JSONArray()
        val rawCalls = message.optJSONArray("tool_calls")
        if (rawCalls != null) {
            for (i in 0 until rawCalls.length()) {
                val call = rawCalls.optJSONObject(i)
                    ?: throw CloudApiException("模型返回了无效的工具调用。")
                val function = call.optJSONObject("function")
                    ?: throw CloudApiException("模型返回了无效的工具调用。")
                val name = function.optString("name")
                if (name.isBlank()) throw CloudApiException("模型返回了无效的工具调用。")
                val id = call.optString("id").ifBlank { newCallId() }
                val arguments = stringArgument(function.opt("arguments"))
                calls += CloudToolCall(id, name, arguments)
                outgoingCalls.put(
                    JSONObject()
                        .put("id", id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject().put("name", name).put("arguments", arguments),
                        ),
                )
            }
        }
        val finishReason = choice.optString("finish_reason")
        if (calls.isNotEmpty() && (finishReason == "length" || finishReason == "max_tokens")) {
            throw CloudApiException("模型输出被截断，手机操作未执行。")
        }
        val raw = JSONObject().put("role", "assistant")
        raw.put("content", message.opt("content") ?: JSONObject.NULL)
        message.opt("reasoning_content")?.takeUnless { it == JSONObject.NULL }?.let {
            raw.put("reasoning_content", it)
        }
        if (outgoingCalls.length() > 0) raw.put("tool_calls", outgoingCalls)
        return CloudAgentStep(
            CloudAgentTurn.Assistant(
                protocol = CloudProtocol.OPENAI_CHAT,
                text = text,
                toolCalls = calls,
                raw = raw,
            ),
            outputTokens = null,
        )
    }

    private fun parseOpenAiResponses(root: JSONObject): CloudAgentStep {
        val output = root.optJSONArray("output")
        val rawItems = JSONArray()
        val calls = ArrayList<CloudToolCall>()
        val textFromItems = StringBuilder()
        if (output != null) {
            for (i in 0 until output.length()) {
                val item = output.optJSONObject(i) ?: continue
                val copy = JSONObject(item.toString())
                when (copy.optString("type")) {
                    "function_call" -> {
                        val name = copy.optString("name")
                        if (name.isBlank()) throw CloudApiException("模型返回了无效的工具调用。")
                        val id = copy.optString("call_id").ifBlank {
                            copy.optString("id").ifBlank { newCallId() }
                        }
                        val arguments = stringArgument(copy.opt("arguments"))
                        copy.put("call_id", id)
                        copy.put("arguments", arguments)
                        calls += CloudToolCall(id, name, arguments)
                    }
                    "message" -> {
                        val content = copy.optJSONArray("content") ?: JSONArray()
                        for (j in 0 until content.length()) {
                            val part = content.optJSONObject(j) ?: continue
                            val type = part.optString("type")
                            if (type == "output_text" || type == "text") {
                                textFromItems.append(part.optString("text"))
                            }
                        }
                    }
                }
                rawItems.put(copy)
            }
        }
        if (calls.isNotEmpty() && root.optString("status") == "incomplete") {
            throw CloudApiException("模型输出被截断，手机操作未执行。")
        }
        val topText = root.optString("output_text")
        val text = topText.ifBlank { textFromItems.toString() }
        val raw = JSONObject().put("output", rawItems)
        return CloudAgentStep(
            CloudAgentTurn.Assistant(
                protocol = CloudProtocol.OPENAI_RESPONSES,
                text = text,
                toolCalls = calls,
                raw = raw,
            ),
            outputTokens = null,
        )
    }

    private fun parseAnthropic(root: JSONObject): CloudAgentStep {
        val content = root.optJSONArray("content") ?: JSONArray()
        val calls = ArrayList<CloudToolCall>()
        val text = StringBuilder()
        for (i in 0 until content.length()) {
            val part = content.optJSONObject(i) ?: continue
            when (part.optString("type")) {
                "text" -> text.append(part.optString("text"))
                "tool_use" -> {
                    val name = part.optString("name")
                    if (name.isBlank()) throw CloudApiException("模型返回了无效的工具调用。")
                    val id = part.optString("id").ifBlank { newCallId() }
                    val arguments = part.optJSONObject("input")?.toString() ?: "{}"
                    calls += CloudToolCall(id, name, arguments)
                }
            }
        }
        if (calls.isNotEmpty() && root.optString("stop_reason") == "max_tokens") {
            throw CloudApiException("模型输出被截断，手机操作未执行。")
        }
        return CloudAgentStep(
            CloudAgentTurn.Assistant(
                protocol = CloudProtocol.ANTHROPIC_MESSAGES,
                text = text.toString(),
                toolCalls = calls,
                raw = JSONObject().put("content", content),
            ),
            outputTokens = null,
        )
    }

    private fun parseGemini(root: JSONObject): CloudAgentStep {
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val block = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (block.isNotBlank()) throw CloudApiException("模型被安全策略拦截（$block）。")
            return CloudAgentStep(
                CloudAgentTurn.Assistant(
                    protocol = CloudProtocol.GEMINI,
                    text = "",
                    toolCalls = emptyList(),
                    raw = JSONObject().put("parts", JSONArray()),
                ),
                outputTokens = null,
            )
        }
        val candidate = candidates.optJSONObject(0)
            ?: throw CloudApiException("服务响应没有 candidates。")
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        val calls = ArrayList<CloudToolCall>()
        val text = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val functionCall = part.optJSONObject("functionCall")
            if (functionCall != null) {
                val name = functionCall.optString("name")
                if (name.isBlank()) throw CloudApiException("模型返回了无效的工具调用。")
                val id = functionCall.optString("id").ifBlank { newCallId() }
                val arguments = when (val args = functionCall.opt("args")) {
                    null, JSONObject.NULL -> "{}"
                    is String -> args
                    else -> args.toString()
                }
                calls += CloudToolCall(id, name, arguments)
            }
            if (!part.optBoolean("thought", false)) {
                text.append(part.optString("text"))
            }
        }
        val finishReason = candidate.optString("finishReason")
        if (calls.isNotEmpty() && finishReason.equals("MAX_TOKENS", ignoreCase = true)) {
            throw CloudApiException("模型输出被截断，手机操作未执行。")
        }
        return CloudAgentStep(
            CloudAgentTurn.Assistant(
                protocol = CloudProtocol.GEMINI,
                text = text.toString(),
                toolCalls = calls,
                raw = JSONObject().put("parts", parts),
            ),
            outputTokens = null,
        )
    }

    private fun contentText(content: Any?): String = when (content) {
        is String -> content
        is JSONArray -> buildString {
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                if (part.optString("type") == "text") append(part.optString("text"))
            }
        }
        else -> ""
    }

    private fun stringArgument(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "{}"
        is String -> value.ifBlank { "{}" }
        else -> value.toString()
    }

    private fun newCallId(): String =
        "call_" + UUID.randomUUID().toString().replace("-", "").take(20)
}
