// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Minimal cloud transport for the provider presets:
//  * OpenAI-compatible Chat Completions
//  * OpenAI Responses
//  * Anthropic Messages (x-api-key + anthropic-version)
//  * Gemini generateContent (native REST)
// Requests go directly from the phone to the user's chosen service. API keys
// are only placed in request headers/queries (never logged or persisted here).
package org.nestbox.app.pilot

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Base64
import javax.net.ssl.SSLException

class CloudApiException(
    message: String,
    val statusCode: Int? = null,
    val emptyReply: Boolean = false,
) : Exception(message)

data class CloudChatResult(val text: String, val outputTokens: Int? = null)

data class CloudModelList(val models: List<String>, val resolvedBaseUrl: String? = null)

internal data class ModelListCandidate(val url: String, val resolvedBaseUrl: String? = null)

internal data class CloudRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val body: String? = null,
)

internal data class PreparedImage(val mime: String, val base64: String)

internal data class PreparedMessage(
    val role: ChatRole,
    val text: String,
    val images: List<PreparedImage> = emptyList(),
)

object CloudApi {
    private const val ANTHROPIC_VERSION = "2023-06-01"
    private const val MAX_IMAGE_BYTES = 16L * 1024L * 1024L

    // ---------------------------------------------------------------------
    // URL construction
    // ---------------------------------------------------------------------

    internal fun openAiChatUrl(baseUrl: String): String {
        val base = normalizeCloudBaseUrl(baseUrl)
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    internal fun openAiResponsesUrl(baseUrl: String): String {
        val base = normalizeCloudBaseUrl(baseUrl)
        return if (base.endsWith("/responses")) base else "$base/responses"
    }

    internal fun openAiModelsUrl(baseUrl: String, responses: Boolean = false): String {
        val base = normalizeCloudBaseUrl(baseUrl)
        val root = when {
            responses && base.endsWith("/responses") -> base.removeSuffix("/responses")
            !responses && base.endsWith("/chat/completions") -> base.removeSuffix("/chat/completions")
            else -> base
        }
        return "$root/models"
    }

    internal fun anthropicMessagesUrl(baseUrl: String): String {
        val base = normalizeCloudBaseUrl(baseUrl)
        return when {
            base.endsWith("/v1/messages") -> base
            base.endsWith("/v1") -> "$base/messages"
            else -> "$base/v1/messages"
        }
    }

    internal fun anthropicModelsUrl(baseUrl: String): String {
        val base = normalizeCloudBaseUrl(baseUrl)
        return when {
            base.endsWith("/v1/messages") -> base.removeSuffix("/messages") + "/models"
            base.endsWith("/v1") -> "$base/models"
            else -> "$base/v1/models"
        }
    }

    internal fun geminiVersionBase(baseUrl: String): String {
        val base = normalizeCloudBaseUrl(baseUrl)
        return if (base.endsWith("/v1beta") || base.endsWith("/v1")) base else "$base/v1beta"
    }

    internal fun geminiModelsUrl(baseUrl: String, apiKey: String): String {
        return "${geminiVersionBase(baseUrl)}/models?key=${enc(apiKey)}"
    }

    internal fun geminiChatUrl(baseUrl: String, modelId: String, apiKey: String): String {
        val model = enc(modelId.removePrefix("models/"))
        return "${geminiVersionBase(baseUrl)}/models/$model:generateContent?key=${enc(apiKey)}"
    }

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    // ---------------------------------------------------------------------
    // Request construction
    // ---------------------------------------------------------------------

    internal fun buildValidationRequest(endpoint: CloudEndpoint): CloudRequest {
        val url = when (endpoint.provider.protocol) {
            CloudProtocol.OPENAI_CHAT -> {
                val base = normalizeCloudBaseUrl(endpoint.baseUrl)
                // OpenRouter's /models is public, so a bad key would look
                // connected. Its authenticated /key endpoint is the real check.
                if (endpoint.provider == CloudProvider.OPENROUTER && base.startsWith("https://openrouter.ai")) {
                    "$base/key"
                } else {
                    openAiModelsUrl(base)
                }
            }
            CloudProtocol.OPENAI_RESPONSES -> openAiModelsUrl(endpoint.baseUrl, responses = true)
            CloudProtocol.ANTHROPIC_MESSAGES -> anthropicModelsUrl(endpoint.baseUrl)
            CloudProtocol.GEMINI -> geminiModelsUrl(endpoint.baseUrl, endpoint.apiKey)
        }
        return CloudRequest(url, "GET", authHeaders(endpoint) + commonHeaders())
    }

    /**
     * Candidate model-list URLs. Built-in presets already have a versioned
     * base. Custom OpenAI-compatible roots are probed at /models first and
     * /v1/models second; the successful prefix is returned so the UI can
     * correct the configured base URL for later chat requests.
     */
    internal fun modelListCandidates(endpoint: CloudEndpoint): List<ModelListCandidate> {
        val base = normalizeCloudBaseUrl(endpoint.baseUrl)
        return when (endpoint.provider.protocol) {
            CloudProtocol.OPENAI_CHAT, CloudProtocol.OPENAI_RESPONSES -> {
                val responses = endpoint.provider.protocol == CloudProtocol.OPENAI_RESPONSES
                if (!endpoint.provider.isCustom) {
                    listOf(ModelListCandidate(openAiModelsUrl(base, responses)))
                } else {
                    val endpointSuffix = if (responses) "/responses" else "/chat/completions"
                    when {
                        base.endsWith(endpointSuffix) ->
                            listOf(ModelListCandidate(openAiModelsUrl(base, responses)))
                        base.endsWith("/models") -> listOf(ModelListCandidate(base))
                        base.endsWith("/v1") || base.endsWith("/v1beta") ->
                            listOf(ModelListCandidate("$base/models"))
                        else -> listOf(
                            ModelListCandidate("$base/models"),
                            ModelListCandidate("$base/v1/models", "$base/v1"),
                        )
                    }
                }
            }
            CloudProtocol.ANTHROPIC_MESSAGES ->
                listOf(ModelListCandidate(anthropicModelsUrl(base)))
            CloudProtocol.GEMINI ->
                listOf(ModelListCandidate(geminiModelsUrl(base, endpoint.apiKey)))
        }.distinctBy { it.url }
    }

    /**
     * Fetches the provider's model list. No chat tokens are consumed. For
     * custom OpenAI-compatible roots this may try /models and /v1/models.
     */
    suspend fun fetchModels(endpoint: CloudEndpoint): Result<CloudModelList> {
        val base = normalizeCloudBaseUrl(endpoint.baseUrl)
        if (base.isEmpty()) return Result.failure(CloudApiException("请填写接口地址。"))
        if (endpoint.apiKey.isBlank()) return Result.failure(CloudApiException("请填写 API Key。"))
        if (!(base.startsWith("https://") || (endpoint.provider.isCustom && base.startsWith("http://")))) {
            return Result.failure(
                CloudApiException(
                    if (endpoint.provider.isCustom) "接口地址需要以 http:// 或 https:// 开头。" else "接口地址需要以 https:// 开头。",
                ),
            )
        }
        var lastError: CloudApiException? = null
        for (candidate in modelListCandidates(endpoint)) {
            val request = CloudRequest(
                url = candidate.url,
                method = "GET",
                headers = authHeaders(endpoint) + commonHeaders(),
            )
            try {
                val body = execute(request, endpoint, 30_000)
                val ids = parseModelIds(endpoint.provider.protocol, body, endpoint.apiKey)
                if (ids.isNotEmpty()) {
                    return Result.success(CloudModelList(ids, candidate.resolvedBaseUrl))
                }
                lastError = CloudApiException("该接口没有返回可用模型。")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: CloudApiException) {
                lastError = e
                if (e.statusCode == 401 || e.statusCode == 403) return Result.failure(e)
            } catch (e: Exception) {
                lastError = CloudApiException(friendlyNetworkError(e))
            }
        }
        return Result.failure(lastError ?: CloudApiException("无法获取模型列表。"))
    }

    internal fun parseModelIds(protocol: CloudProtocol, json: String, apiKey: String = ""): List<String> {
        val trimmed = json.trim()
        val root: Any = try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed)
                trimmed.startsWith("[") -> JSONArray(trimmed)
                else -> throw CloudApiException("接口返回的内容不是 JSON，无法获取模型列表。")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: CloudApiException) {
            throw e
        } catch (_: JSONException) {
            throw CloudApiException("接口返回的内容不是 JSON，无法获取模型列表。")
        }
        if (root is JSONObject) {
            formatEnvelopeError(root, apiKey)?.let { throw CloudApiException("服务返回错误：$it") }
        }
        val arrays = ArrayList<JSONArray>()
        when (root) {
            is JSONArray -> arrays += root
            is JSONObject -> {
                val data = root.optJSONArray("data")
                val models = root.optJSONArray("models")
                val result = root.optJSONArray("result")
                when {
                    data != null -> arrays += data
                    models != null -> arrays += models
                    result != null -> arrays += result
                }
            }
        }
        val ids = LinkedHashSet<String>()
        for (array in arrays) {
            for (i in 0 until array.length()) {
                val raw = when (val item = array.opt(i)) {
                    is String -> item
                    is JSONObject -> when (protocol) {
                        CloudProtocol.GEMINI ->
                            item.optString("name").ifBlank { item.optString("id") }
                        else ->
                            item.optString("id").ifBlank { item.optString("name") }.ifBlank { item.optString("model") }
                    }
                    else -> ""
                }
                val id = raw.trim().removePrefix("models/")
                if (id.isNotBlank()) ids += id
            }
        }
        return ids.toList()
    }

    internal fun buildChatRequest(
        endpoint: CloudEndpoint,
        messages: List<PreparedMessage>,
        systemInstruction: String,
    ): CloudRequest {
        val merged = mergeAdjacent(messages)
        val protocol = endpoint.provider.protocol
        val url = when (protocol) {
            CloudProtocol.OPENAI_CHAT -> openAiChatUrl(endpoint.baseUrl)
            CloudProtocol.OPENAI_RESPONSES -> openAiResponsesUrl(endpoint.baseUrl)
            CloudProtocol.ANTHROPIC_MESSAGES -> anthropicMessagesUrl(endpoint.baseUrl)
            CloudProtocol.GEMINI -> geminiChatUrl(endpoint.baseUrl, endpoint.modelId, endpoint.apiKey)
        }
        val json = when (protocol) {
            CloudProtocol.OPENAI_CHAT -> openAiChatBody(endpoint.modelId, merged, systemInstruction)
            CloudProtocol.OPENAI_RESPONSES -> openAiResponsesBody(endpoint.modelId, merged, systemInstruction)
            CloudProtocol.ANTHROPIC_MESSAGES -> anthropicBody(endpoint.modelId, merged, systemInstruction)
            CloudProtocol.GEMINI -> geminiBody(merged, systemInstruction)
        }
        val headers = authHeaders(endpoint) + commonHeaders() + mapOf("Content-Type" to "application/json")
        return CloudRequest(url, "POST", headers, json.toString())
    }

    private fun openAiChatBody(
        model: String,
        messages: List<PreparedMessage>,
        systemInstruction: String,
    ): JSONObject {
        val array = JSONArray()
        array.put(JSONObject().put("role", "system").put("content", systemInstruction))
        for (message in messages) {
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
            array.put(item)
        }
        return JSONObject().put("model", model).put("messages", array)
    }

    private fun openAiResponsesBody(
        model: String,
        messages: List<PreparedMessage>,
        systemInstruction: String,
    ): JSONObject {
        val input = JSONArray()
        for (message in messages) {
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
            input.put(item)
        }
        return JSONObject()
            .put("model", model)
            .put("instructions", systemInstruction)
            .put("input", input)
    }

    private fun anthropicBody(
        model: String,
        messages: List<PreparedMessage>,
        systemInstruction: String,
    ): JSONObject {
        val array = JSONArray()
        for (message in messages) {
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
            if (content.length() > 0) {
                array.put(
                    JSONObject()
                        .put("role", if (message.role == ChatRole.USER) "user" else "assistant")
                        .put("content", content),
                )
            }
        }
        return JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", systemInstruction)
            .put("messages", array)
    }

    private fun geminiBody(messages: List<PreparedMessage>, systemInstruction: String): JSONObject {
        val contents = JSONArray()
        for (message in messages) {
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
            if (parts.length() > 0) {
                contents.put(
                    JSONObject()
                        .put("role", if (message.role == ChatRole.USER) "user" else "model")
                        .put("parts", parts),
                )
            }
        }
        return JSONObject()
            .put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
            )
            .put("contents", contents)
    }

    private fun mergeAdjacent(messages: List<PreparedMessage>): List<PreparedMessage> {
        val result = ArrayList<PreparedMessage>()
        for (message in messages) {
            if (message.text.isBlank() && message.images.isEmpty()) continue
            val last = result.lastOrNull()
            if (last != null && last.role == message.role) {
                result[result.lastIndex] = last.copy(
                    text = listOf(last.text, message.text).filter { it.isNotBlank() }.joinToString("\n\n"),
                    images = last.images + message.images,
                )
            } else {
                result += message
            }
        }
        return result
    }

    private fun commonHeaders(): Map<String, String> = mapOf(
        "Accept" to "application/json",
        "User-Agent" to "Jiqiao/$PILOT_VERSION",
    )

    private fun authHeaders(endpoint: CloudEndpoint): Map<String, String> = when (endpoint.provider.protocol) {
        CloudProtocol.OPENAI_CHAT, CloudProtocol.OPENAI_RESPONSES ->
            mapOf("Authorization" to "Bearer ${endpoint.apiKey}")
        CloudProtocol.ANTHROPIC_MESSAGES ->
            mapOf("x-api-key" to endpoint.apiKey, "anthropic-version" to ANTHROPIC_VERSION)
        CloudProtocol.GEMINI -> emptyMap()
    }

    // ---------------------------------------------------------------------
    // History conversion and network execution
    // ---------------------------------------------------------------------

    internal fun prepareHistory(history: List<ChatMessage>): List<PreparedMessage> {
        val prepared = ArrayList<PreparedMessage>()
        for (message in history) {
            if (message.pending) continue
            if (message.role == ChatRole.ASSISTANT && message.error) continue
            val textParts = ArrayList<String>()
            if (message.text.isNotBlank()) textParts += message.text.trim()
            for (attachment in message.attachments) {
                if (attachment.kind == ChatAttachmentKind.TEXT) {
                    val content = attachment.text?.trim().orEmpty()
                    if (content.isNotEmpty()) {
                        textParts += "[附件 ${attachment.name}]\n$content"
                    }
                }
            }
            val images = ArrayList<PreparedImage>()
            if (message.role == ChatRole.USER) {
                for (attachment in message.attachments) {
                    if (attachment.kind != ChatAttachmentKind.IMAGE) continue
                    val file = File(attachment.path)
                    if (!file.isFile) throw CloudApiException("找不到图片附件：${attachment.name}")
                    if (file.length() > MAX_IMAGE_BYTES) {
                        throw CloudApiException("图片过大，请重新选择较小的图片：${attachment.name}")
                    }
                    images += PreparedImage(
                        mime = attachment.mime,
                        base64 = Base64.getEncoder().encodeToString(file.readBytes()),
                    )
                }
            }
            val text = textParts.joinToString("\n\n")
            if (text.isNotBlank() || images.isNotEmpty()) {
                prepared += PreparedMessage(message.role, text, images)
            }
        }
        return mergeAdjacent(prepared)
    }

    /** Sends one agent (tool-enabled) JSON request with this endpoint's auth headers. */
    internal suspend fun executeAgentRequest(
        endpoint: CloudEndpoint,
        url: String,
        body: JSONObject,
    ): String {
        val headers = authHeaders(endpoint) + commonHeaders() + mapOf("Content-Type" to "application/json")
        return execute(CloudRequest(url, "POST", headers, body.toString()), endpoint, 120_000)
    }

    /**
     * Agent responses can report errors inside a 200 envelope as well as over
     * non-2xx HTTP. Return the JSON object or throw the same readable error the
     * plain chat path uses.
     */
    internal fun parseAgentEnvelope(json: String, apiKey: String): JSONObject {
        val root = try {
            JSONObject(json)
        } catch (_: JSONException) {
            throw CloudApiException("服务响应格式异常，请检查接口地址、协议类型和模型名。")
        }
        formatEnvelopeError(root, apiKey)?.let { detail ->
            throw CloudApiException("服务返回错误：$detail")
        }
        return root
    }

    /**
     * Validates reachability, the credential and that the selected model is
     * still present in the endpoint's freshly fetched model list.
     */
    suspend fun validate(endpoint: CloudEndpoint): Result<Unit> {
        if (!endpoint.isValid()) {
            return Result.failure(CloudApiException("请检查接口地址、API Key 和模型名。"))
        }
        val listResult = fetchModels(endpoint)
        val models = listResult.getOrNull()?.models
            ?: return Result.failure(listResult.exceptionOrNull() ?: CloudApiException("无法获取模型列表。"))
        if (endpoint.modelId !in models) {
            return Result.failure(CloudApiException("该端点返回的模型列表中没有所选模型：${endpoint.modelId}。请重新获取并选择。"))
        }
        // OpenRouter's model list is public; an authenticated /key request is
        // still needed to prove the supplied key is valid.
        if (endpoint.provider == CloudProvider.OPENROUTER &&
            normalizeCloudBaseUrl(endpoint.baseUrl).startsWith("https://openrouter.ai")
        ) {
            return try {
                val body = execute(buildValidationRequest(endpoint), endpoint, 30_000)
                val parsed = JSONObject(body.trim())
                val envelope = formatEnvelopeError(parsed, endpoint.apiKey)
                if (envelope != null) {
                    Result.failure(CloudApiException("服务返回错误：$envelope"))
                } else {
                    Result.success(Unit)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: JSONException) {
                Result.failure(CloudApiException("接口返回的内容不是有效 JSON，请检查接口地址或协议类型。"))
            } catch (e: CloudApiException) {
                Result.failure(e)
            } catch (e: Exception) {
                Result.failure(CloudApiException(friendlyNetworkError(e)))
            }
        }
        return Result.success(Unit)
    }

    /** Sends the conversation and returns the assistant's text. */
    suspend fun chat(
        endpoint: CloudEndpoint,
        history: List<ChatMessage>,
        systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
    ): String = chatWithStats(endpoint, history, systemInstruction).text

    /** Same as [chat] but also exposes provider-reported output token usage. */
    suspend fun chatWithStats(
        endpoint: CloudEndpoint,
        history: List<ChatMessage>,
        systemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION,
        onDelta: (String) -> Unit = {},
    ): CloudChatResult {
        if (!endpoint.isValid()) throw CloudApiException("云端模型配置不完整，请重新配置。")
        val request = withContext(Dispatchers.IO) {
            val prepared = prepareHistory(history)
            if (prepared.isEmpty()) throw CloudApiException("没有可发送的消息。")
            if (prepared.first().role != ChatRole.USER) throw CloudApiException("对话历史需要从用户消息开始。")
            buildChatRequest(endpoint, prepared, systemInstruction)
        }
        val response = if (endpoint.provider.protocol == CloudProtocol.OPENAI_CHAT) {
            executeOpenAiChatStreaming(endpoint, request.url, JSONObject(request.body.orEmpty()), onDelta)
        } else {
            execute(request, endpoint, 120_000)
        }
        val text = parseChatResponse(endpoint.provider.protocol, response, endpoint.apiKey)
        return CloudChatResult(text, parseOutputTokens(endpoint.provider.protocol, response))
    }

    private suspend fun execute(
        request: CloudRequest,
        endpoint: CloudEndpoint,
        readTimeoutMs: Int,
    ): String = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(request.url).openConnection() as HttpURLConnection)
        } catch (_: Exception) {
            throw CloudApiException("接口地址格式不正确。")
        }
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { connection.disconnect() }
        }
        try {
            connection.requestMethod = request.method
            connection.connectTimeout = 20_000
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            for ((name, value) in request.headers) connection.setRequestProperty(name, value)
            if (request.body != null) {
                connection.doOutput = true
                val bytes = request.body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (status !in 200..299) {
                throw CloudApiException(httpErrorMessage(status, body, endpoint.apiKey), status)
            }
            body
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApiException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw CloudApiException(friendlyNetworkError(e))
        } finally {
            cancelHandle?.dispose()
            connection.disconnect()
        }
    }

    /**
     * Sends an OpenAI-compatible Chat Completions request with `stream: true`,
     * parses SSE content/tool-call deltas, and returns a synthetic non-streaming
     * response JSON so the existing agent/chat parsers stay the single source of
     * truth. The HTTP read is disconnected when the calling coroutine is cancelled.
     */
    internal suspend fun executeOpenAiChatStreaming(
        endpoint: CloudEndpoint,
        url: String,
        body: JSONObject,
        onDelta: (String) -> Unit = {},
        readTimeoutMs: Int = 120_000,
    ): String = withContext(Dispatchers.IO) {
        val requestBody = JSONObject(body.toString()).put("stream", true)
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection)
        } catch (_: Exception) {
            throw CloudApiException("接口地址格式不正确。")
        }
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { connection.disconnect() }
        }
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            val headers = authHeaders(endpoint) + commonHeaders() + mapOf(
                "Content-Type" to "application/json",
                "Accept" to "text/event-stream",
            )
            for ((name, value) in headers) connection.setRequestProperty(name, value)
            connection.doOutput = true
            val bytes = requestBody.toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val error = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw CloudApiException(httpErrorMessage(status, error, endpoint.apiKey), status)
            }
            val contentType = connection.contentType.orEmpty().lowercase()
            if (!contentType.contains("text/event-stream")) {
                // Some relays ignore stream=true and return the ordinary JSON response.
                return@withContext connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            val accumulator = OpenAiChatStreamAccumulator(onDelta)
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.substring(5).trim()
                    if (data == "[DONE]") break
                    accumulator.feed(data)
                }
            }
            accumulator.toResponseJson()
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApiException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw CloudApiException(friendlyNetworkError(e))
        } finally {
            cancelHandle?.dispose()
            connection.disconnect()
        }
    }

    private fun friendlyNetworkError(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "请求超时，请检查网络或服务地址。"
        is UnknownHostException -> "无法解析服务地址，请检查网络或接口地址。"
        is SSLException -> "TLS 连接失败，请检查证书、系统时间或网络代理。"
        is IOException -> "网络请求失败，请检查接口地址和网络连接。"
        else -> "请求失败：${error.javaClass.simpleName}"
    }

    // ---------------------------------------------------------------------
    // Responses and errors
    // ---------------------------------------------------------------------

    internal fun parseChatResponse(protocol: CloudProtocol, json: String, apiKey: String = ""): String {
        val root = try {
            JSONObject(json)
        } catch (_: JSONException) {
            throw CloudApiException("服务响应格式异常，请检查接口地址、协议类型和模型名。")
        }
        formatEnvelopeError(root, apiKey)?.let { detail ->
            throw CloudApiException("服务返回错误：$detail")
        }
        val text = try {
            when (protocol) {
                CloudProtocol.OPENAI_CHAT -> parseOpenAiChat(root)
                CloudProtocol.OPENAI_RESPONSES -> parseOpenAiResponses(root)
                CloudProtocol.ANTHROPIC_MESSAGES -> parseAnthropic(root)
                CloudProtocol.GEMINI -> parseGemini(root)
            }
        } catch (e: JSONException) {
            throw CloudApiException("服务响应格式异常，请检查接口地址、协议类型和模型名。")
        }
        return text.trim().ifEmpty {
            throw CloudApiException(
                "模型没有返回文本，可能被安全策略拦截或模型名不匹配。",
                emptyReply = true,
            )
        }
    }

    private fun parseOpenAiChat(root: JSONObject): String {
        val choices = root.optJSONArray("choices") ?: return ""
        if (choices.length() == 0) return ""
        val message = choices.getJSONObject(0).optJSONObject("message") ?: return ""
        return when (val content = message.opt("content")) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    append(part.optString("text"))
                }
            }
            else -> ""
        }
    }

    private fun parseOpenAiResponses(root: JSONObject): String {
        val top = root.optString("output_text")
        if (top.isNotBlank()) return top
        val output = root.optJSONArray("output") ?: return ""
        val text = StringBuilder()
        for (i in 0 until output.length()) {
            val item = output.optJSONObject(i) ?: continue
            val content = item.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val part = content.optJSONObject(j) ?: continue
                val type = part.optString("type")
                if (type == "output_text" || type == "text") {
                    text.append(part.optString("text"))
                }
            }
        }
        return text.toString()
    }

    private fun parseAnthropic(root: JSONObject): String {
        val content = root.optJSONArray("content") ?: return ""
        val text = StringBuilder()
        for (i in 0 until content.length()) {
            val part = content.optJSONObject(i) ?: continue
            if (part.optString("type") == "text") text.append(part.optString("text"))
        }
        return text.toString()
    }

    private fun parseGemini(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val block = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (block.isNotBlank()) throw CloudApiException("模型被安全策略拦截（$block）。")
            return ""
        }
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val text = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            text.append(part.optString("text"))
        }
        return text.toString()
    }

    /**
     * Reads provider-reported output token counts. These are optional; a
     * provider may omit them or use a different usage shape. Missing counts
     * stay null so the UI can say "not recorded" instead of inventing a rate.
     */
    internal fun parseOutputTokens(protocol: CloudProtocol, json: String): Int? {
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            return null
        }
        val count = when (protocol) {
            CloudProtocol.OPENAI_CHAT -> {
                val usage = root.optJSONObject("usage")
                val completion = usage?.optInt("completion_tokens", 0) ?: 0
                if (completion > 0) {
                    completion
                } else {
                    usage?.optInt("output_tokens", 0) ?: 0
                }
            }
            CloudProtocol.OPENAI_RESPONSES -> root.optJSONObject("usage")?.optInt("output_tokens", 0) ?: 0
            CloudProtocol.ANTHROPIC_MESSAGES -> root.optJSONObject("usage")?.optInt("output_tokens", 0) ?: 0
            CloudProtocol.GEMINI ->
                root.optJSONObject("usageMetadata")?.optInt("candidatesTokenCount", 0) ?: 0
        }
        return count.takeIf { it > 0 }
    }

    internal fun httpErrorMessage(status: Int, body: String, apiKey: String): String {
        val (title, detail) = when (status) {
            400 -> "请求参数不正确（HTTP 400）" to serverDetail(body)
            401 -> "API Key 无效或已过期（HTTP 401）" to serverDetail(body)
            402 -> "账户余额不足或需要付费（HTTP 402）" to serverDetail(body)
            403 -> "没有权限访问该模型（HTTP 403）" to serverDetail(body)
            404 -> "接口地址或模型不存在（HTTP 404）" to serverDetail(body)
            429 -> "请求过于频繁或配额不足（HTTP 429）" to serverDetail(body)
            in 500..599 -> "服务暂时不可用（HTTP $status）" to serverDetail(body)
            else -> "服务返回错误（HTTP $status）" to serverDetail(body)
        }
        if (detail.isNullOrBlank()) return title
        val safe = if (apiKey.length >= 4) detail.replace(apiKey, "••••") else detail
        return "$title：${safe.take(320)}"
    }

    /**
     * Some gateways report authentication/model errors in a JSON envelope with
     * HTTP 200 (for example {"code":401,"msg":"...","success":false}). Treat
     * those as failures and redact the key from any echoed secret.
     */
    private fun formatEnvelopeError(root: JSONObject, apiKey: String): String? {
        val error = root.opt("error")
        val detail = when (error) {
            is JSONObject -> {
                val message = error.optString("message").ifBlank { error.optString("msg") }
                val code = error.opt("code")?.toString().orEmpty()
                listOf(message, code.takeIf { it.isNotBlank() && it != "0" }?.let { "(code $it)" })
                    .filterNotNull().filter { it.isNotBlank() }.joinToString(" ")
            }
            is String -> error
            else -> null
        }
        val message = when {
            !detail.isNullOrBlank() -> detail
            root.has("success") && !root.optBoolean("success", true) -> {
                val msg = root.optString("msg").ifBlank { root.optString("message") }
                val code = root.opt("code")?.toString().orEmpty()
                (msg.ifBlank { "请求未成功" } + if (code.isNotBlank() && code != "0") " (code $code)" else "")
            }
            root.has("code") && root.optInt("code", 0) != 0 &&
                !root.has("data") && !root.has("choices") && !root.has("output") &&
                !root.has("content") && !root.has("candidates") -> {
                val msg = root.optString("msg").ifBlank { root.optString("message") }
                (msg.ifBlank { "请求未成功" } + " (code ${root.optString("code")})")
            }
            else -> null
        } ?: return null
        return if (apiKey.length >= 4) message.replace(apiKey, "••••") else message
    }

    private fun serverDetail(body: String): String? {
        if (body.isBlank()) return null
        return try {
            val root = JSONObject(body)
            val error = root.opt("error")
            val message = when (error) {
                is JSONObject -> error.optString("message").takeIf { it.isNotBlank() }
                is String -> error.takeIf { it.isNotBlank() }
                else -> root.optString("message").takeIf { it.isNotBlank() }
            }
            message?.replace(Regex("\\s+"), " ")?.trim()?.take(400)
        } catch (_: Exception) {
            null
        }
    }

    const val DEFAULT_SYSTEM_INSTRUCTION =
        "你是机巧中的 AI 助手。请直接、准确地回答用户，使用用户使用的语言。"
}
