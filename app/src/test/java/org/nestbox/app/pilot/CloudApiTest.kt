// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class CloudApiTest {
    private fun endpoint(
        provider: CloudProvider = CloudProvider.CUSTOM_OPENAI,
        baseUrl: String = "https://api.example.com/v1",
        key: String = "sk-test",
        model: String = "demo-model",
    ) = CloudEndpoint(
        id = "test-endpoint",
        provider = provider,
        name = "测试",
        baseUrl = baseUrl,
        apiKey = key,
        modelId = model,
        status = EndpointStatus.CONNECTED,
    )

    @Test
    fun providerCatalogMatchesThePicker() {
        assertEquals(
            listOf("DeepSeek", "Qwen", "Kimi", "GLM", "Doubao", "SiliconFlow", "OpenAI", "Anthropic", "Gemini", "OpenRouter", "xAI"),
            CloudProvider.pickerBuiltIns.map { it.label },
        )
        assertEquals(
            listOf("自定义（OpenAI 兼容）", "自定义（OpenAI Responses）", "自定义（Anthropic 兼容）"),
            CloudProvider.pickerCustom.map { it.label },
        )
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1", CloudProvider.QWEN.defaultBaseUrl)
        assertEquals("https://api.anthropic.com", CloudProvider.ANTHROPIC.defaultBaseUrl)
        assertEquals(CloudProtocol.ANTHROPIC_MESSAGES, CloudProvider.CUSTOM_ANTHROPIC.protocol)
        assertEquals(CloudProtocol.OPENAI_RESPONSES, CloudProvider.CUSTOM_OPENAI_RESPONSES.protocol)
    }

    @Test
    fun protocolUrlsAreBuiltCorrectly() {
        assertEquals("https://api.example.com/v1/chat/completions", CloudApi.openAiChatUrl("https://api.example.com/v1/"))
        assertEquals("https://api.example.com/v1/chat/completions", CloudApi.openAiChatUrl("https://api.example.com/v1/chat/completions"))
        assertEquals("https://api.example.com/v1/models", CloudApi.openAiModelsUrl("https://api.example.com/v1/chat/completions"))
        assertEquals("https://api.example.com/v1/responses", CloudApi.openAiResponsesUrl("https://api.example.com/v1"))
        assertEquals("https://api.example.com/v1/models", CloudApi.openAiModelsUrl("https://api.example.com/v1/responses", true))
        assertEquals("https://api.anthropic.com/v1/messages", CloudApi.anthropicMessagesUrl("https://api.anthropic.com"))
        assertEquals("https://api.anthropic.com/v1/messages", CloudApi.anthropicMessagesUrl("https://api.anthropic.com/v1"))
        assertEquals("https://api.anthropic.com/v1/messages", CloudApi.anthropicMessagesUrl("https://api.anthropic.com/v1/messages"))
        assertEquals("https://api.anthropic.com/v1/models", CloudApi.anthropicModelsUrl("https://api.anthropic.com"))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=testkey",
            CloudApi.geminiChatUrl("https://generativelanguage.googleapis.com", "gemini-2.5-flash", "testkey"),
        )
    }

    @Test
    fun openAiChatRequestCarriesTextAndImageParts() {
        val request = CloudApi.buildChatRequest(
            endpoint(),
            listOf(
                PreparedMessage(
                    ChatRole.USER,
                    "看看这张图",
                    listOf(PreparedImage("image/jpeg", "AAAA")),
                ),
            ),
            "system prompt",
        )
        assertEquals("POST", request.method)
        assertEquals("https://api.example.com/v1/chat/completions", request.url)
        assertEquals("Bearer sk-test", request.headers["Authorization"])
        val body = JSONObject(request.body!!)
        assertEquals("demo-model", body.getString("model"))
        val messages = body.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        val user = messages.getJSONObject(1)
        val content = user.getJSONArray("content")
        assertEquals("text", content.getJSONObject(0).getString("type"))
        assertEquals("image_url", content.getJSONObject(1).getString("type"))
        assertEquals(
            "data:image/jpeg;base64,AAAA",
            content.getJSONObject(1).getJSONObject("image_url").getString("url"),
        )
    }

    @Test
    fun responsesRequestUsesInputItems() {
        val request = CloudApi.buildChatRequest(
            endpoint(CloudProvider.CUSTOM_OPENAI_RESPONSES),
            listOf(PreparedMessage(ChatRole.USER, "hello")),
            "system prompt",
        )
        assertEquals("https://api.example.com/v1/responses", request.url)
        assertEquals("Bearer sk-test", request.headers["Authorization"])
        val body = JSONObject(request.body!!)
        assertEquals("system prompt", body.getString("instructions"))
        assertEquals("user", body.getJSONArray("input").getJSONObject(0).getString("role"))
    }

    @Test
    fun anthropicRequestUsesAnthropicHeaders() {
        val request = CloudApi.buildChatRequest(
            endpoint(CloudProvider.ANTHROPIC, "https://api.anthropic.com", model = "claude-test"),
            listOf(PreparedMessage(ChatRole.USER, "hello", listOf(PreparedImage("image/jpeg", "AAAA")))),
            "system prompt",
        )
        assertEquals("https://api.anthropic.com/v1/messages", request.url)
        assertEquals("sk-test", request.headers["x-api-key"])
        assertEquals("2023-06-01", request.headers["anthropic-version"])
        assertNull(request.headers["Authorization"])
        val body = JSONObject(request.body!!)
        assertEquals("claude-test", body.getString("model"))
        assertEquals(1024, body.getInt("max_tokens"))
        assertEquals("system prompt", body.getString("system"))
        val block = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(1)
        assertEquals("image", block.getString("type"))
        assertEquals("base64", block.getJSONObject("source").getString("type"))
    }

    @Test
    fun geminiRequestUsesGenerateContentUrlAndInlineData() {
        val request = CloudApi.buildChatRequest(
            endpoint(CloudProvider.GEMINI, "https://generativelanguage.googleapis.com", key = "testkey", model = "gemini-2.5-flash"),
            listOf(PreparedMessage(ChatRole.USER, "hello", listOf(PreparedImage("image/png", "AAAA")))),
            "system prompt",
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=testkey",
            request.url,
        )
        assertNull(request.headers["Authorization"])
        val body = JSONObject(request.body!!)
        assertEquals("system prompt", body.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text"))
        val parts = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("hello", parts.getJSONObject(0).getString("text"))
        assertEquals("image/png", parts.getJSONObject(1).getJSONObject("inline_data").getString("mime_type"))
    }

    @Test
    fun validationRequestsUseProtocolAppropriateAuth() {
        val openAi = CloudApi.buildValidationRequest(endpoint())
        assertEquals("GET", openAi.method)
        assertEquals("https://api.example.com/v1/models", openAi.url)
        assertEquals("Bearer sk-test", openAi.headers["Authorization"])

        val responses = CloudApi.buildValidationRequest(endpoint(CloudProvider.CUSTOM_OPENAI_RESPONSES))
        assertEquals("https://api.example.com/v1/models", responses.url)

        val anthropic = CloudApi.buildValidationRequest(
            endpoint(CloudProvider.ANTHROPIC, "https://api.anthropic.com"),
        )
        assertEquals("https://api.anthropic.com/v1/models", anthropic.url)
        assertEquals("sk-test", anthropic.headers["x-api-key"])
        assertEquals("2023-06-01", anthropic.headers["anthropic-version"])
        assertNull(anthropic.headers["Authorization"])

        val gemini = CloudApi.buildValidationRequest(
            endpoint(CloudProvider.GEMINI, "https://generativelanguage.googleapis.com", key = "testkey"),
        )
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models?key=testkey", gemini.url)
        assertNull(gemini.headers["Authorization"])
        assertNull(gemini.headers["x-api-key"])
    }

    @Test
    fun parsesAllFourResponseShapes() {
        assertEquals(
            "你好",
            CloudApi.parseChatResponse(
                CloudProtocol.OPENAI_CHAT,
                """{"choices":[{"message":{"role":"assistant","content":"你好"}}]}""",
            ),
        )
        assertEquals(
            "来自 Responses",
            CloudApi.parseChatResponse(
                CloudProtocol.OPENAI_RESPONSES,
                """{"output":[{"type":"message","content":[{"type":"output_text","text":"来自 Responses"}]}]}""",
            ),
        )
        assertEquals(
            "来自 Claude",
            CloudApi.parseChatResponse(
                CloudProtocol.ANTHROPIC_MESSAGES,
                """{"content":[{"type":"text","text":"来自 Claude"}]}""",
            ),
        )
        assertEquals(
            "来自 Gemini",
            CloudApi.parseChatResponse(
                CloudProtocol.GEMINI,
                """{"candidates":[{"content":{"parts":[{"text":"来自 Gemini"}]}}]}""",
            ),
        )
    }

    @Test
    fun parsesProviderReportedOutputTokens() {
        assertEquals(
            42,
            CloudApi.parseOutputTokens(
                CloudProtocol.OPENAI_CHAT,
                """{"choices":[{"message":{"content":"ok"}}],"usage":{"completion_tokens":42}}""",
            ),
        )
        assertEquals(
            7,
            CloudApi.parseOutputTokens(
                CloudProtocol.OPENAI_RESPONSES,
                """{"output":[],"usage":{"output_tokens":7}}""",
            ),
        )
        assertEquals(
            11,
            CloudApi.parseOutputTokens(
                CloudProtocol.ANTHROPIC_MESSAGES,
                """{"content":[],"usage":{"input_tokens":20,"output_tokens":11}}""",
            ),
        )
        assertEquals(
            5,
            CloudApi.parseOutputTokens(
                CloudProtocol.GEMINI,
                """{"candidates":[],"usageMetadata":{"candidatesTokenCount":5,"thoughtsTokenCount":3}}""",
            ),
        )
        assertNull(CloudApi.parseOutputTokens(CloudProtocol.OPENAI_CHAT, """{"choices":[]}"""))
        assertNull(CloudApi.parseOutputTokens(CloudProtocol.ANTHROPIC_MESSAGES, """{"usage":{"output_tokens":0}}"""))
    }

    @Test
    fun httpErrorsHideApiKeys() {
        val message = CloudApi.httpErrorMessage(
            401,
            """{"error":{"message":"bad key sk-super-secret"}}""",
            "sk-super-secret",
        )
        assertTrue(message.contains("API Key 无效"))
        assertFalse(message, message.contains("sk-super-secret"))
        assertTrue(message.contains("••••"))
    }

    @Test
    fun http200ErrorEnvelopeIsTreatedAsFailure() = runBlocking {
        val failure = runCatching {
            CloudApi.parseChatResponse(
                CloudProtocol.OPENAI_CHAT,
                """{"code":401,"msg":"令牌已过期或验证不正确","success":false}""",
                "sk-secret",
            )
        }.exceptionOrNull()
        assertTrue(failure is CloudApiException)
        assertTrue(failure!!.message!!.contains("令牌已过期"))
        assertFalse(failure.message!!.contains("sk-secret"))

        oneShotServer(
            status = 200,
            body = """{"code":401,"msg":"令牌已过期或验证不正确","success":false}""",
            captured = AtomicReference(""),
        ) { baseUrl ->
            val result = CloudApi.validate(endpoint(baseUrl = "$baseUrl/v1"))
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message!!.contains("令牌已过期"))
        }
    }

    @Test
    fun openRouterValidationUsesAuthenticatedKeyEndpoint() {
        val request = CloudApi.buildValidationRequest(
            endpoint(CloudProvider.OPENROUTER, "https://openrouter.ai/api/v1", key = "sk-or-test"),
        )
        assertEquals("https://openrouter.ai/api/v1/key", request.url)
        assertEquals("Bearer sk-or-test", request.headers["Authorization"])
    }

    @Test
    fun customModelListDiscoveryTriesRootThenV1() {
        val root = CloudApi.modelListCandidates(endpoint(CloudProvider.CUSTOM_OPENAI, "https://gateway.example"))
        assertEquals(
            listOf("https://gateway.example/models", "https://gateway.example/v1/models"),
            root.map { it.url },
        )
        assertNull(root[0].resolvedBaseUrl)
        assertEquals("https://gateway.example/v1", root[1].resolvedBaseUrl)

        val versioned = CloudApi.modelListCandidates(endpoint(CloudProvider.CUSTOM_OPENAI, "https://gateway.example/v1"))
        assertEquals(listOf("https://gateway.example/v1/models"), versioned.map { it.url })

        val full = CloudApi.modelListCandidates(
            endpoint(CloudProvider.CUSTOM_OPENAI_RESPONSES, "https://gateway.example/v1/responses"),
        )
        assertEquals(listOf("https://gateway.example/v1/models"), full.map { it.url })

        val anthropic = CloudApi.modelListCandidates(
            endpoint(CloudProvider.CUSTOM_ANTHROPIC, "https://gateway.example/anthropic"),
        )
        assertEquals(listOf("https://gateway.example/anthropic/v1/models"), anthropic.map { it.url })
    }

    @Test
    fun parsesModelListsForOpenAiAnthropicAndGemini() {
        assertEquals(
            listOf("gpt-a", "gpt-b"),
            CloudApi.parseModelIds(
                CloudProtocol.OPENAI_CHAT,
                """{"data":[{"id":"gpt-a"},{"id":"gpt-b"},{"id":"gpt-a"}]}""",
            ),
        )
        assertEquals(
            listOf("claude-a"),
            CloudApi.parseModelIds(CloudProtocol.ANTHROPIC_MESSAGES, """{"data":[{"id":"claude-a"}]}"""),
        )
        assertEquals(
            listOf("gemini-a", "gemini-b"),
            CloudApi.parseModelIds(
                CloudProtocol.GEMINI,
                """{"models":[{"name":"models/gemini-a"},{"name":"models/gemini-b"}]}""",
            ),
        )
        assertEquals(listOf("a", "b"), CloudApi.parseModelIds(CloudProtocol.OPENAI_CHAT, """["a","b"]"""))
        assertEquals(emptyList<String>(), CloudApi.parseModelIds(CloudProtocol.OPENAI_CHAT, """{"data":[]}"""))
    }

    @Test
    fun fetchModelsFallsBackToV1AndReportsResolvedBase() = runBlocking {
        val requestLines = CopyOnWriteArrayList<String>()
        sequentialServer(
            responses = listOf(404 to "", 200 to """{"data":[{"id":"model-a"},{"id":"model-b"}]}"""),
            requestLines = requestLines,
        ) { baseUrl ->
            val result = CloudApi.fetchModels(endpoint(CloudProvider.CUSTOM_OPENAI, baseUrl))
            assertTrue(result.isSuccess)
            val list = result.getOrThrow()
            assertEquals(listOf("model-a", "model-b"), list.models)
            assertEquals("$baseUrl/v1", list.resolvedBaseUrl)
        }
        assertEquals(2, requestLines.size)
        assertTrue(requestLines[0].startsWith("GET /models HTTP/1.1"))
        assertTrue(requestLines[1].startsWith("GET /v1/models HTTP/1.1"))
        assertTrue(requestLines[1].contains("Authorization: Bearer sk-test"))
    }

    @Test
    fun validateAndChatUseTheConfiguredHttpEndpoint() = runBlocking {
        val captured = AtomicReference("")
        oneShotServer(
            status = 200,
            body = """{"object":"list","data":[{"id":"demo-model"}]}""",
            captured = captured,
        ) { baseUrl ->
            val result = CloudApi.validate(endpoint(baseUrl = "$baseUrl/v1"))
            assertTrue(result.isSuccess)
        }
        val validateRequest = captured.get()
        assertTrue(validateRequest.startsWith("GET /v1/models HTTP/1.1"))
        assertTrue(validateRequest.contains("Authorization: Bearer sk-test"))

        val chatCaptured = AtomicReference("")
        oneShotServer(
            status = 200,
            body = """{"choices":[{"message":{"role":"assistant","content":"来自本机测试服务器的回答"}}]}""",
            captured = chatCaptured,
        ) { baseUrl ->
            val reply = CloudApi.chat(
                endpoint(baseUrl = "$baseUrl/v1"),
                listOf(ChatMessage(1, ChatRole.USER, "你好")),
            )
            assertEquals("来自本机测试服务器的回答", reply)
        }
        val chatRequest = chatCaptured.get()
        assertTrue(chatRequest.startsWith("POST /v1/chat/completions HTTP/1.1"))
        assertTrue(chatRequest.contains("Authorization: Bearer sk-test"))
        assertTrue(chatRequest.contains("\"model\":\"demo-model\""))
        assertTrue(chatRequest.contains("\"role\":\"system\""))
        assertTrue(chatRequest.contains("\"content\":\"你好\""))
    }

    @Test
    fun openAiChatStreamsSseDeltasAndParsesTheFinalUsage() = runBlocking {
        val captured = AtomicReference("")
        val deltas = mutableListOf<String>()
        sseServer(
            captured = captured,
            chunks = listOf(
                """{"choices":[{"delta":{"role":"assistant","content":"你"},"finish_reason":null}]}""",
                """{"choices":[{"delta":{"content":"好"},"finish_reason":null}]}""",
                """{"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":2,"completion_tokens":2,"total_tokens":4}}""",
            ),
        ) { baseUrl ->
            val reply = CloudApi.chatWithStats(
                endpoint(baseUrl = "$baseUrl/v1"),
                listOf(ChatMessage(1, ChatRole.USER, "你好")),
                onDelta = { deltas += it },
            )
            assertEquals("你好", reply.text)
            assertEquals(2, reply.outputTokens)
        }
        assertTrue(captured.get().contains("\"stream\":true"))
        assertTrue(captured.get().contains("text/event-stream"))
        assertEquals(listOf("你", "你好"), deltas)
    }

    @Test
    fun nonStreamingOpenAiFallbackJsonStillWorksWhenRelayIgnoresStream() = runBlocking {
        val captured = AtomicReference("")
        oneShotServer(
            status = 200,
            body = """{"choices":[{"message":{"role":"assistant","content":"普通回复"}}]}""",
            captured = captured,
        ) { baseUrl ->
            val deltas = mutableListOf<String>()
            val reply = CloudApi.chatWithStats(
                endpoint(baseUrl = "$baseUrl/v1"),
                listOf(ChatMessage(1, ChatRole.USER, "你好")),
                onDelta = { deltas += it },
            )
            assertEquals("普通回复", reply.text)
            assertTrue(deltas.isEmpty())
        }
        assertTrue(captured.get().contains("\"stream\":true"))
    }

    @Test
    fun chatErrorRedactsKeyFromServerMessage() = runBlocking {
        val secret = "sk-super-secret"
        oneShotServer(
            status = 401,
            body = """{"error":{"message":"bad key $secret"}}""",
            captured = AtomicReference(""),
        ) { baseUrl ->
            val failure = runCatching {
                CloudApi.chat(
                    endpoint(baseUrl = "$baseUrl/v1", key = secret),
                    listOf(ChatMessage(1, ChatRole.USER, "hello")),
                )
            }.exceptionOrNull()
            assertNotNull(failure)
            assertTrue(failure is CloudApiException)
            assertTrue(failure!!.message!!.contains("API Key 无效"))
            assertFalse(failure.message!!.contains(secret))
        }
    }

    private suspend fun oneShotServer(
        status: Int,
        body: String,
        captured: AtomicReference<String>,
        block: suspend (baseUrl: String) -> Unit,
    ) {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val responder = thread(start = true, isDaemon = true, name = "test-cloud-endpoint") {
            try {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    val header = ByteArrayOutputStream()
                    var matched = 0
                    while (true) {
                        val b = input.read()
                        if (b < 0) break
                        header.write(b)
                        matched = when {
                            b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                            b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                            b == '\r'.code -> 1
                            else -> 0
                        }
                        if (matched == 4) break
                    }
                    val headerText = header.toString(Charsets.UTF_8.name())
                    val length = Regex("(?i)\\bcontent-length:\\s*(\\d+)")
                        .find(headerText)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val requestBody = if (length > 0) input.readNBytes(length) else ByteArray(0)
                    captured.set(headerText + "\r\n" + String(requestBody, Charsets.UTF_8))
                    val reason = if (status == 200) "OK" else if (status == 401) "Unauthorized" else "Error"
                    val payload = body.toByteArray(Charsets.UTF_8)
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 $status $reason\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${payload.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                    )
                    out.write(payload)
                    out.flush()
                }
            } catch (_: Exception) {
            }
        }
        try {
            block("http://127.0.0.1:${server.localPort}")
        } finally {
            runCatching { server.close() }
            responder.join(3_000)
        }
    }

    private suspend fun sseServer(
        captured: AtomicReference<String>,
        chunks: List<String>,
        block: suspend (baseUrl: String) -> Unit,
    ) {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val responder = thread(start = true, isDaemon = true, name = "test-cloud-sse") {
            try {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    val header = ByteArrayOutputStream()
                    var matched = 0
                    while (true) {
                        val b = input.read()
                        if (b < 0) break
                        header.write(b)
                        matched = when {
                            b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                            b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                            b == '\r'.code -> 1
                            else -> 0
                        }
                        if (matched == 4) break
                    }
                    val headerText = header.toString(Charsets.UTF_8.name())
                    val length = Regex("(?i)\\bcontent-length:\\s*(\\d+)")
                        .find(headerText)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val body = if (length > 0) input.readNBytes(length) else ByteArray(0)
                    captured.set(headerText + "\r\n" + String(body, Charsets.UTF_8))
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/event-stream; charset=utf-8\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                    )
                    for (chunk in chunks) {
                        out.write("data: $chunk\n\n".toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    out.write("data: [DONE]\n\n".toByteArray(Charsets.UTF_8))
                    out.flush()
                }
            } catch (_: Exception) {
            }
        }
        try {
            block("http://127.0.0.1:${server.localPort}")
        } finally {
            runCatching { server.close() }
            responder.join(3_000)
        }
    }

    private suspend fun sequentialServer(
        responses: List<Pair<Int, String>>,
        requestLines: MutableList<String>,
        block: suspend (baseUrl: String) -> Unit,
    ) {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val responder = thread(start = true, isDaemon = true, name = "test-model-list-endpoint") {
            for ((index, response) in responses.withIndex()) {
                try {
                    server.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                        val requestLine = reader.readLine().orEmpty()
                        val request = StringBuilder(requestLine)
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            request.append('\n').append(line)
                        }
                        requestLines.add(request.toString())
                        val (status, body) = response
                        val reason = when (status) {
                            200 -> "OK"
                            404 -> "Not Found"
                            else -> "Error"
                        }
                        val payload = body.toByteArray(Charsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(
                            ("HTTP/1.1 $status $reason\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Content-Length: ${payload.size}\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(Charsets.UTF_8),
                        )
                        out.write(payload)
                        out.flush()
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
        try {
            block("http://127.0.0.1:${server.localPort}")
        } finally {
            runCatching { server.close() }
            responder.join(3_000)
        }
    }
}
