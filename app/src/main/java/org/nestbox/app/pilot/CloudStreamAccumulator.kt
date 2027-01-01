// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONArray
import org.json.JSONObject

/**
 * Accumulates OpenAI-compatible Chat Completions SSE chunks into a synthetic
 * non-streaming response. The rest of the app can then use its existing
 * CloudToolProtocol / CloudApi response parsers, including tool-call deltas.
 */
internal class OpenAiChatStreamAccumulator(
    private val onDelta: (String) -> Unit = {},
) {
    private class ToolBuilder {
        var id = ""
        var name = ""
        val arguments = StringBuilder()
    }

    private val text = StringBuilder()
    private val tools = sortedMapOf<Int, ToolBuilder>()
    private var finishReason: String? = null
    private var usage: JSONObject? = null
    var sawChunk: Boolean = false
        private set

    /** Consumes one `data:` payload. Non-JSON payloads are ignored. */
    fun feed(data: String) {
        if (data == "[DONE]" || data.isBlank()) return
        val obj = runCatching { JSONObject(data) }.getOrNull() ?: return
        sawChunk = true
        if (!obj.isNull("usage")) obj.optJSONObject("usage")?.let { usage = it }
        val choice = obj.optJSONArray("choices")?.optJSONObject(0) ?: return
        if (!choice.isNull("finish_reason")) {
            choice.optString("finish_reason").takeIf { it.isNotBlank() }?.let { finishReason = it }
        }
        val delta = choice.optJSONObject("delta") ?: return
        if (!delta.isNull("content")) {
            val piece = delta.opt("content") as? String
            if (!piece.isNullOrEmpty()) {
                text.append(piece)
                onDelta(text.toString())
            }
        }
        val callDeltas = delta.optJSONArray("tool_calls") ?: return
        for (i in 0 until callDeltas.length()) {
            val call = callDeltas.optJSONObject(i) ?: continue
            val builder = tools.getOrPut(call.optInt("index", i)) { ToolBuilder() }
            call.optString("id").takeIf { it.isNotBlank() }?.let { builder.id = it }
            val function = call.optJSONObject("function") ?: continue
            function.optString("name").takeIf { it.isNotBlank() }?.let { builder.name = it }
            if (!function.isNull("arguments")) {
                when (val arguments = function.opt("arguments")) {
                    is String -> builder.arguments.append(arguments)
                    else -> builder.arguments.append(arguments.toString())
                }
            }
        }
    }

    /** Builds the same JSON shape as a non-streaming Chat Completions response. */
    fun toResponseJson(): String {
        val message = JSONObject().put("role", "assistant")
        message.put("content", if (text.isEmpty()) JSONObject.NULL else text.toString())
        val callArray = JSONArray()
        for (builder in tools.values) {
            if (builder.name.isBlank()) continue
            callArray.put(
                JSONObject()
                    .put("id", builder.id)
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", builder.name)
                            .put("arguments", builder.arguments.toString().ifBlank { "{}" }),
                    ),
            )
        }
        if (callArray.length() > 0) message.put("tool_calls", callArray)
        val choice = JSONObject()
            .put("message", message)
            .put("finish_reason", finishReason ?: JSONObject.NULL)
        val root = JSONObject().put("choices", JSONArray().put(choice))
        usage?.let { root.put("usage", it) }
        return root.toString()
    }
}
