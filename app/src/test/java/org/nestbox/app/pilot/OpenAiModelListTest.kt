// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class OpenAiModelListTest {
    @Test
    fun buildsModelsUrlFromBaseUrl() {
        assertEquals("https://relay.example/v1/models", OpenAiModelList.modelsUrl("https://relay.example/v1"))
        assertEquals("https://relay.example/v1/models", OpenAiModelList.modelsUrl(" https://relay.example/v1/ "))
        assertEquals("https://relay.example/v1/models", OpenAiModelList.modelsUrl("https://relay.example/v1/chat/completions"))
        assertEquals("https://relay.example/v1/models", OpenAiModelList.modelsUrl("https://relay.example/v1/models/"))
    }

    @Test
    fun parsesOpenAiStyleModelList() {
        val ids = OpenAiModelList.parseModels(
            """{"object":"list","data":[{"id":"vision-instruct-1","object":"model"},{"id":"agent-tools-8b","object":"model"}]}""",
        )
        assertEquals(listOf("vision-instruct-1", "agent-tools-8b"), ids)
    }

    @Test
    fun deduplicatesModelsAndAcceptsNameField() {
        val ids = OpenAiModelList.parseModels(
            """{"models":[{"id":"a"},{"id":"a"},{"name":"b"},{"id":"  "},{"id":"c"}]}""",
        )
        assertEquals(listOf("a", "b", "c"), ids)
    }

    @Test
    fun rejectsNonModelPayload() {
        try {
            OpenAiModelList.parseModels("""{"hello":"world"}""")
            throw AssertionError("expected ModelListException")
        } catch (expected: ModelListException) {
            assertTrue(expected.message!!.contains("有效的模型列表"))
        }
    }

    @Test
    fun emptyModelListIsAnError() {
        try {
            OpenAiModelList.parseModels("""{"data":[]}""")
            throw AssertionError("expected ModelListException")
        } catch (expected: ModelListException) {
            assertTrue(expected.message!!.contains("没有返回可用模型"))
        }
    }

    @Test
    fun fetchesModelsWithBearerAndOnlyFromTheGivenEndpoint() = runBlocking {
        val captured = AtomicReference("")
        oneShotServer(
            status = 200,
            body = """{"data":[{"id":"vision-instruct-1"},{"id":"agent-tools-8b"}]}""",
            captured = captured,
        ) { baseUrl ->
            val result = OpenAiModelList.fetch(baseUrl, "test-key")
            assertTrue(result.isSuccess)
            assertEquals(listOf("vision-instruct-1", "agent-tools-8b"), result.getOrThrow())
        }
        val request = captured.get()
        assertTrue(request, request.startsWith("GET /v1/models HTTP/1.1"))
        assertTrue(request, request.contains("Authorization: Bearer test-key"))
    }

    @Test
    fun reportsInvalidApiKey() = runBlocking {
        oneShotServer(status = 401, body = "", captured = AtomicReference("")) { baseUrl ->
            val result = OpenAiModelList.fetch(baseUrl, "sk-wrong")
            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message ?: ""
            assertTrue(message.contains("API Key 无效"))
            assertFalse(message.contains("sk-wrong"))
        }
    }

    @Test
    fun keyMaskingKeepsOnlyLastThreeCharacters() {
        assertEquals("sk-••••••••7K2", maskedKey("sk-demo-relay-a-7K2"))
        assertEquals("未填写", maskedKey("  "))
        assertEquals("••••", maskedKey("1234"))
    }

    /**
     * A one-request HTTP server using a plain ServerSocket. (The JDK's
     * jdk.httpserver module is not on the Android unit-test classpath.)
     */
    private suspend fun oneShotServer(
        status: Int,
        body: String,
        captured: AtomicReference<String>,
        block: suspend (baseUrl: String) -> Unit,
    ) {
        val server = ServerSocket(0)
        val responder = thread(start = true, isDaemon = true, name = "test-model-endpoint") {
            try {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                    val request = StringBuilder()
                    val requestLine = reader.readLine().orEmpty()
                    request.append(requestLine).append('\n')
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        request.append(line).append('\n')
                    }
                    captured.set(request.toString())
                    val reason = if (status == 200) "OK" else if (status == 401) "Unauthorized" else "Error"
                    val payload = body.toByteArray()
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 $status $reason\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${payload.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(),
                    )
                    out.write(payload)
                    out.flush()
                }
            } catch (_: Exception) {
                // The test asserts on the fetch result.
            }
        }
        try {
            block("http://127.0.0.1:${server.localPort}/v1")
        } finally {
            runCatching { server.close() }
            responder.join(2_000)
        }
    }
}
