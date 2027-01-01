// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiChatStreamAccumulatorTest {
    @Test
    fun accumulatesContentAndReportsTheFullTextAfterEachChunk() {
        val deltas = mutableListOf<String>()
        val accumulator = OpenAiChatStreamAccumulator { deltas += it }
        accumulator.feed("""{"choices":[{"delta":{"role":"assistant","content":"你"},"finish_reason":null}]}""")
        accumulator.feed("""{"choices":[{"delta":{"content":"好"},"finish_reason":null}]}""")
        accumulator.feed(
            """{"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":3,"completion_tokens":2,"total_tokens":5}}""",
        )

        assertEquals(listOf("你", "你好"), deltas)
        assertTrue(accumulator.sawChunk)
        val synthetic = accumulator.toResponseJson()
        assertEquals("你好", CloudApi.parseChatResponse(CloudProtocol.OPENAI_CHAT, synthetic))
        val root = JSONObject(synthetic)
        val choice = root.getJSONArray("choices").getJSONObject(0)
        assertEquals("stop", choice.getString("finish_reason"))
        assertEquals(5, root.getJSONObject("usage").getInt("total_tokens"))
    }

    @Test
    fun assemblesToolCallFragmentsIntoReplayableCalls() {
        val deltas = mutableListOf<String>()
        val accumulator = OpenAiChatStreamAccumulator { deltas += it }
        accumulator.feed(
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"tap_text","arguments":"{\"te"}}]},"finish_reason":null}]}""",
        )
        accumulator.feed(
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"xt\":\"设置\"}"}}]},"finish_reason":null}]}""",
        )
        accumulator.feed(
            """{"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_2","type":"function","function":{"name":"read_screen","arguments":"{}"}}]},"finish_reason":null}]}""",
        )
        accumulator.feed("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""")

        assertTrue("tool-call chunks must not be shown as reply text", deltas.isEmpty())
        val root = JSONObject(accumulator.toResponseJson())
        val message = root.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        assertTrue(message.isNull("content"))
        val calls = message.getJSONArray("tool_calls")
        assertEquals(2, calls.length())
        assertEquals("call_1", calls.getJSONObject(0).getString("id"))
        assertEquals("tap_text", calls.getJSONObject(0).getJSONObject("function").getString("name"))
        assertEquals(
            """{"text":"设置"}""",
            calls.getJSONObject(0).getJSONObject("function").getString("arguments"),
        )
        assertEquals("call_2", calls.getJSONObject(1).getString("id"))
        assertEquals("read_screen", calls.getJSONObject(1).getJSONObject("function").getString("name"))
        assertEquals("{}", calls.getJSONObject(1).getJSONObject("function").getString("arguments"))
        assertEquals("tool_calls", root.getJSONArray("choices").getJSONObject(0).getString("finish_reason"))
    }

    @Test
    fun ignoresDoneAndMalformedPayloads() {
        val accumulator = OpenAiChatStreamAccumulator()
        accumulator.feed("[DONE]")
        accumulator.feed("")
        accumulator.feed("not json")
        assertFalse(accumulator.sawChunk)
        val root = JSONObject(accumulator.toResponseJson())
        val message = root.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        assertTrue(message.isNull("content"))
        assertNull(root.optJSONObject("usage"))
    }
}
