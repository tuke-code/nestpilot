// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** An error whose message can be shown to the user without exposing secrets. */
class ModelListException(message: String) : Exception(message)

/**
 * Fetches the model list of an OpenAI-compatible endpoint.
 *
 * The request only goes to the base URL the user typed: GET {baseUrl}/models
 * with `Authorization: Bearer <key>`. The key is never logged.
 */
object OpenAiModelList {
    private const val TIMEOUT_MS = 15_000

    /** Builds the models URL from the base URL the user entered. */
    fun modelsUrl(baseUrl: String): String {
        var base = baseUrl.trim().trimEnd('/')
        for (suffix in listOf("/chat/completions", "/completions", "/responses")) {
            if (base.endsWith(suffix)) {
                base = base.removeSuffix(suffix).trimEnd('/')
                break
            }
        }
        return if (base.endsWith("/models")) base else "$base/models"
    }

    /** Parses an OpenAI-style `{ "data": [ { "id": "..." } ] }` response. */
    fun parseModels(json: String): List<String> {
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            throw ModelListException("返回内容不是有效的模型列表")
        }
        val array: JSONArray? = root.optJSONArray("data") ?: root.optJSONArray("models")
        if (array == null) throw ModelListException("返回内容不是有效的模型列表")
        val ids = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val item = array.opt(i) ?: continue
            val id = when (item) {
                is JSONObject -> item.optString("id").ifBlank { item.optString("name") }
                is String -> item
                else -> ""
            }.trim()
            if (id.isNotEmpty()) ids.add(id)
        }
        if (ids.isEmpty()) throw ModelListException("端点已连接，但没有返回可用模型")
        return ids.toList()
    }

    suspend fun fetch(baseUrl: String, apiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching { fetchBlocking(baseUrl, apiKey) }
        }

    private fun fetchBlocking(baseUrl: String, apiKey: String): List<String> {
        val base = baseUrl.trim()
        if (base.isEmpty()) throw ModelListException("请填写服务地址")
        if (apiKey.isBlank()) throw ModelListException("请填写 API Key")
        if (!base.startsWith("https://") && !base.startsWith("http://")) {
            throw ModelListException("服务地址需要以 https:// 开头")
        }
        val url = try {
            URL(modelsUrl(base))
        } catch (_: Exception) {
            throw ModelListException("服务地址格式不正确")
        }
        val connection = try {
            url.openConnection() as HttpURLConnection
        } catch (_: Exception) {
            throw ModelListException("无法打开这个服务地址")
        }
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            connection.setRequestProperty("User-Agent", "NestPilot/$PILOT_VERSION")
            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                throw ModelListException("无法连接这个地址：${e.message?.take(120) ?: "网络错误"}")
            }
            if (code !in 200..299) {
                throw ModelListException(
                    when (code) {
                        401, 403 -> "API Key 无效或没有权限（HTTP $code）"
                        404 -> "未找到模型列表接口（HTTP 404）：请检查服务地址，通常以 /v1 结尾"
                        429 -> "请求过于频繁（HTTP 429），请稍后再试"
                        else -> "服务返回错误：HTTP $code"
                    },
                )
            }
            val text = try {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (e: IOException) {
                throw ModelListException("读取模型列表失败：${e.message?.take(120) ?: "网络错误"}")
            }
            return parseModels(text.takeIf { it.isNotBlank() } ?: "{}")
        } finally {
            connection.disconnect()
        }
    }
}
