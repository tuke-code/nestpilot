// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudToolProtocolTest {
    private val user = PreparedMessage(ChatRole.USER, "打开 Wi-Fi 设置")
    private val okResult = "{\"ok\":true}"

    @Test
    fun buildsOpenAiChatRequestWithToolsAndToolResults() {
        val endpoint = endpoint(CloudProtocol.OPENAI_CHAT)
        val step = CloudToolProtocol.parseStep(endpoint, openAiToolFixture)
        val call = step.assistant.toolCalls.single()
        assertEquals("call_1", call.id)
        assertEquals("open_settings", call.name)
        assertEquals("wifi", JSONObject(call.arguments).getString("section"))
        assertEquals("", step.assistant.text)
        assertEquals(7, step.outputTokens)

        val body = toolRoundBody(endpoint, step, okResult, isError = false)
        val messages = body.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("打开 Wi-Fi 设置", messages.getJSONObject(1).getString("content"))
        val assistant = messages.getJSONObject(2)
        assertEquals("assistant", assistant.getString("role"))
        assertTrue(assistant.isNull("content"))
        val outgoingCall = assistant.getJSONArray("tool_calls").getJSONObject(0)
        assertEquals("call_1", outgoingCall.getString("id"))
        assertEquals("open_settings", outgoingCall.getJSONObject("function").getString("name"))
        assertEquals("{\"section\":\"wifi\"}", outgoingCall.getJSONObject("function").getString("arguments"))
        val toolMessage = messages.getJSONObject(3)
        assertEquals("tool", toolMessage.getString("role"))
        assertEquals("call_1", toolMessage.getString("tool_call_id"))
        assertEquals(okResult, toolMessage.getString("content"))

        val tools = body.getJSONArray("tools")
        assertEquals(11, tools.length())
        assertTrue(toolNames(tools).containsAll(PHONE_TOOL_NAMES))
        assertTrue(tools.getJSONObject(0).getJSONObject("function").has("parameters"))
    }

    @Test
    fun buildsResponsesRequestWithToolsAndKeepsOutputItems() {
        val endpoint = endpoint(CloudProtocol.OPENAI_RESPONSES)
        val step = CloudToolProtocol.parseStep(endpoint, responsesToolFixture)
        val call = step.assistant.toolCalls.single()
        assertEquals("call_1", call.id)
        assertEquals("open_settings", call.name)
        assertEquals("wifi", JSONObject(call.arguments).getString("section"))
        assertEquals("正在打开设置。", step.assistant.text)
        assertEquals(7, step.outputTokens)
        assertEquals(3, step.assistant.raw.getJSONArray("output").length())

        val body = toolRoundBody(endpoint, step, okResult, isError = false)
        assertEquals("sys", body.getString("instructions"))
        val input = body.getJSONArray("input")
        assertEquals("user", input.getJSONObject(0).getString("role"))
        assertEquals("reasoning", input.getJSONObject(1).getString("type"))
        assertEquals("message", input.getJSONObject(2).getString("type"))
        assertEquals("function_call", input.getJSONObject(3).getString("type"))
        val functionResult = input.getJSONObject(4)
        assertEquals("function_call_output", functionResult.getString("type"))
        assertEquals("call_1", functionResult.getString("call_id"))
        assertEquals(okResult, functionResult.getString("output"))

        val tools = body.getJSONArray("tools")
        assertEquals(11, tools.length())
        assertEquals("function", tools.getJSONObject(0).getString("type"))
        assertTrue(tools.getJSONObject(0).has("name"))
        assertTrue(tools.getJSONObject(0).has("parameters"))
    }

    @Test
    fun buildsAnthropicRequestWithToolsAndContentBlocks() {
        val endpoint = endpoint(CloudProtocol.ANTHROPIC_MESSAGES)
        val step = CloudToolProtocol.parseStep(endpoint, anthropicToolFixture)
        val call = step.assistant.toolCalls.single()
        assertEquals("toolu_1", call.id)
        assertEquals("open_settings", call.name)
        assertEquals("wifi", JSONObject(call.arguments).getString("section"))
        assertEquals("正在打开设置。", step.assistant.text)
        assertEquals(7, step.outputTokens)
        assertEquals(3, step.assistant.raw.getJSONArray("content").length())

        val body = toolRoundBody(endpoint, step, okResult, isError = true)
        assertEquals("sys", body.getString("system"))
        val messages = body.getJSONArray("messages")
        val assistant = messages.getJSONObject(1)
        assertEquals("assistant", assistant.getString("role"))
        assertEquals(3, assistant.getJSONArray("content").length())
        val resultMessage = messages.getJSONObject(2)
        assertEquals("user", resultMessage.getString("role"))
        val result = resultMessage.getJSONArray("content").getJSONObject(0)
        assertEquals("tool_result", result.getString("type"))
        assertEquals("toolu_1", result.getString("tool_use_id"))
        assertEquals(okResult, result.getString("content"))
        assertTrue(result.getBoolean("is_error"))

        val tools = body.getJSONArray("tools")
        assertEquals(11, tools.length())
        assertEquals("open_app", tools.getJSONObject(0).getString("name"))
        assertTrue(tools.getJSONObject(0).has("input_schema"))
    }

    @Test
    fun buildsGeminiRequestWithFunctionDeclarationsAndResponses() {
        val endpoint = endpoint(CloudProtocol.GEMINI)
        val step = CloudToolProtocol.parseStep(endpoint, geminiToolFixture)
        val call = step.assistant.toolCalls.single()
        assertEquals("open_settings", call.name)
        assertEquals("wifi", JSONObject(call.arguments).getString("section"))
        assertEquals("正在打开设置。", step.assistant.text)
        assertEquals(7, step.outputTokens)
        val rawParts = step.assistant.raw.getJSONArray("parts")
        assertEquals(3, rawParts.length())
        assertEquals("sig-123", rawParts.getJSONObject(2).getString("thoughtSignature"))

        val body = toolRoundBody(endpoint, step, okResult, isError = false)
        assertEquals(
            "sys",
            body.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text"),
        )
        val contents = body.getJSONArray("contents")
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals(3, contents.getJSONObject(1).getJSONArray("parts").length())
        val resultPart = contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0)
        val functionResponse = resultPart.getJSONObject("functionResponse")
        assertEquals("open_settings", functionResponse.getString("name"))
        assertEquals(okResult, functionResponse.getJSONObject("response").getString("result"))

        val declarations = body.getJSONArray("tools").getJSONObject(0).getJSONArray("function_declarations")
        assertEquals(11, declarations.length())
        assertEquals("open_app", declarations.getJSONObject(0).getString("name"))
        assertTrue(declarations.getJSONObject(0).has("parameters"))
    }

    @Test
    fun parsesPlainFinalAnswersForAllProtocolsWithoutToolCalls() {
        val cases = listOf(
            CloudProtocol.OPENAI_CHAT to
                """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"完成"}}]}""",
            CloudProtocol.OPENAI_RESPONSES to
                """{"status":"completed","output":[{"type":"message","id":"msg_1","role":"assistant","content":[{"type":"output_text","text":"完成"}]}]}""",
            CloudProtocol.ANTHROPIC_MESSAGES to
                """{"stop_reason":"end_turn","content":[{"type":"text","text":"完成"}]}""",
            CloudProtocol.GEMINI to
                """{"candidates":[{"finishReason":"STOP","content":{"role":"model","parts":[{"text":"完成"}]}}]}""",
        )
        for ((protocol, fixture) in cases) {
            val step = CloudToolProtocol.parseStep(endpoint(protocol), fixture)
            assertTrue(step.assistant.toolCalls.isEmpty())
            assertEquals(protocol.name, "完成", step.assistant.text)
        }
    }

    @Test
    fun refusesTruncatedToolCalls() {
        val endpoint = endpoint(CloudProtocol.OPENAI_CHAT)
        val error = assertThrows(CloudApiException::class.java) {
            CloudToolProtocol.parseStep(
                endpoint,
                """{"choices":[{"finish_reason":"length","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"tap_text","arguments":"{\"text\":\"WLAN\"}"}}]}}]}""",
            )
        }
        assertTrue(error.message.orEmpty().contains("截断"))
    }

    @Test
    fun flagsToolRelatedProviderErrorsForPlainChatFallback() {
        assertTrue(
            CloudAgent.isToolUnsupportedError(
                CloudApiException("请求参数不正确（HTTP 400）：unknown field tools", 400),
            ),
        )
        assertTrue(
            CloudAgent.isToolUnsupportedError(
                CloudApiException("函数调用不受支持", 422),
            ),
        )
        assertFalse(CloudAgent.isToolUnsupportedError(CloudApiException("tools rejected", 401)))
        assertFalse(CloudAgent.isToolUnsupportedError(CloudApiException("API Key 无效（HTTP 400）", 400)))
        assertFalse(CloudAgent.isToolUnsupportedError(CloudApiException("network timeout")))
    }

    private fun toolRoundBody(
        endpoint: CloudEndpoint,
        step: CloudAgentStep,
        resultContent: String,
        isError: Boolean,
    ): JSONObject {
        val call = step.assistant.toolCalls.single()
        val turns = listOf(
            CloudAgentTurn.Message(user),
            step.assistant,
            CloudAgentTurn.ToolResults(
                endpoint.provider.protocol,
                listOf(CloudToolResult(call.id, call.name, resultContent, isError)),
            ),
        )
        return CloudToolProtocol.buildBody(endpoint, turns, "sys")
    }

    private fun endpoint(protocol: CloudProtocol): CloudEndpoint = when (protocol) {
        CloudProtocol.OPENAI_CHAT -> CloudEndpoint(
            id = "test",
            provider = CloudProvider.OPENAI,
            name = "Test",
            baseUrl = "https://api.example.test/v1",
            apiKey = "test-key",
            modelId = "gpt-test",
            status = EndpointStatus.CONNECTED,
        )
        CloudProtocol.OPENAI_RESPONSES -> CloudEndpoint(
            id = "test",
            provider = CloudProvider.CUSTOM_OPENAI_RESPONSES,
            name = "Test",
            baseUrl = "https://api.example.test/v1",
            apiKey = "test-key",
            modelId = "gpt-test",
            status = EndpointStatus.CONNECTED,
        )
        CloudProtocol.ANTHROPIC_MESSAGES -> CloudEndpoint(
            id = "test",
            provider = CloudProvider.ANTHROPIC,
            name = "Test",
            baseUrl = "https://api.example.test",
            apiKey = "test-key",
            modelId = "claude-test",
            status = EndpointStatus.CONNECTED,
        )
        CloudProtocol.GEMINI -> CloudEndpoint(
            id = "test",
            provider = CloudProvider.GEMINI,
            name = "Test",
            baseUrl = "https://api.example.test",
            apiKey = "test-key",
            modelId = "gemini-test",
            status = EndpointStatus.CONNECTED,
        )
    }

    private fun toolNames(tools: org.json.JSONArray): Set<String> {
        val names = LinkedHashSet<String>()
        for (i in 0 until tools.length()) {
            val tool = tools.getJSONObject(i)
            val function = tool.optJSONObject("function")
            names += function?.optString("name") ?: tool.optString("name")
        }
        return names
    }

    private companion object {
        val PHONE_TOOL_NAMES = setOf(
            "open_app", "close_app", "read_screen", "tap_text", "tap",
            "swipe", "input_text", "press", "open_settings", "set_task_plan", "vm_power",
        )

        val openAiToolFixture = """
            {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"open_settings","arguments":"{\"section\":\"wifi\"}"}}]}}],"usage":{"prompt_tokens":10,"completion_tokens":7,"total_tokens":17}}
        """.trimIndent()

        val responsesToolFixture = """
            {"status":"completed","output":[{"type":"reasoning","id":"rs_1","summary":[]},{"type":"message","id":"msg_1","role":"assistant","content":[{"type":"output_text","text":"正在打开设置。"}]},{"type":"function_call","id":"fc_1","call_id":"call_1","name":"open_settings","arguments":"{\"section\":\"wifi\"}"}],"usage":{"input_tokens":10,"output_tokens":7,"total_tokens":17}}
        """.trimIndent()

        val anthropicToolFixture = """
            {"stop_reason":"tool_use","content":[{"type":"thinking","thinking":"需要打开无线网络设置。"},{"type":"text","text":"正在打开设置。"},{"type":"tool_use","id":"toolu_1","name":"open_settings","input":{"section":"wifi"}}],"usage":{"input_tokens":10,"output_tokens":7}}
        """.trimIndent()

        val geminiToolFixture = """
            {"candidates":[{"finishReason":"STOP","content":{"role":"model","parts":[{"text":"先想一下","thought":true},{"text":"正在打开设置。"},{"functionCall":{"name":"open_settings","args":{"section":"wifi"}},"thoughtSignature":"sig-123"}]}}],"usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":7,"totalTokenCount":17}}
        """.trimIndent()
    }
}
