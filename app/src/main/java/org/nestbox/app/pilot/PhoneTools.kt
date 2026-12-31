// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.util.Log
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.tool as litertTool
import org.json.JSONObject

/*
 * OpenAPI definitions are what LiteRT-LM shows to the model. Keep them short:
 * the local models have a 4096-token context shared by the prompt, tool
 * definitions, screen reads and generated tokens.
 */
internal val OPEN_APP_TOOL_JSON = """
{"name":"open_app","description":"打开虚拟手机上的应用。可传中文名、英文名或包名（如 设置 / Settings、微信 / WeChat、com.android.settings）；应用必须已安装在虚拟手机里。","parameters":{"type":"object","properties":{"app":{"type":"string","description":"应用中文名、英文名或包名，例如 设置 或 Settings"}},"required":["app"]}}
""".trim()

internal val READ_SCREEN_TOOL_JSON = """
{"name":"read_screen","description":"读取虚拟手机当前屏幕的应用包名、屏幕大小和可见文字元素（带中心坐标）。操作前或不确定界面时调用。","parameters":{"type":"object","properties":{}}}
""".trim()

internal val TAP_TEXT_TOOL_JSON = """
{"name":"tap_text","description":"点击虚拟手机当前屏幕上文字或无障碍描述匹配的元素。优先于 tap 使用；找不到时会返回当前可见文字。","parameters":{"type":"object","properties":{"text":{"type":"string","description":"要点击的可见文字或描述，例如 WLAN"}},"required":["text"]}}
""".trim()

internal val TAP_TOOL_JSON = """
{"name":"tap","description":"按屏幕像素坐标点击虚拟手机。仅当 tap_text 无法定位元素时使用。","parameters":{"type":"object","properties":{"x":{"type":"integer","description":"横坐标"},"y":{"type":"integer","description":"纵坐标"}},"required":["x","y"]}}
""".trim()

internal val SWIPE_TOOL_JSON = """
{"name":"swipe","description":"在虚拟手机上滑动以滚动界面。direction 为 up 表示手指上滑、查看下方内容；down 相反；left、right 为左右滑动。","parameters":{"type":"object","properties":{"direction":{"type":"string","enum":["up","down","left","right"],"description":"滑动方向"}},"required":["direction"]}}
""".trim()

internal val INPUT_TEXT_TOOL_JSON = """
{"name":"input_text","description":"向虚拟手机当前已聚焦的输入框输入中文、英文、数字和表情等文字，不支持换行或控制字符。必须先点击输入框。","parameters":{"type":"object","properties":{"text":{"type":"string","description":"要输入的文本，例如 你好或 hello"}},"required":["text"]}}
""".trim()

internal val PRESS_TOOL_JSON = """
{"name":"press","description":"向虚拟手机发送系统按键：back 返回、home 回桌面、recents 最近任务、enter 回车、delete 删除、wake 唤醒屏幕。","parameters":{"type":"object","properties":{"key":{"type":"string","enum":["back","home","recents","enter","delete","wake"],"description":"按键名称"}},"required":["key"]}}
""".trim()

internal val PHONE_TOOL_JSONS: List<String> = listOf(
    OPEN_APP_TOOL_JSON,
    READ_SCREEN_TOOL_JSON,
    TAP_TEXT_TOOL_JSON,
    TAP_TOOL_JSON,
    SWIPE_TOOL_JSON,
    INPUT_TEXT_TOOL_JSON,
    PRESS_TOOL_JSON,
)

/**
 * Native function-calling tools backed by [VirtualPhone]. LiteRT-LM executes
 * them and feeds each result back to the model inside the same
 * `Conversation.sendMessage` call.
 */
internal object PhoneTools {
    private const val TAG = "NestPilotPhoneTool"

    fun providers(
        phone: VirtualPhone,
        onProgress: (String) -> Unit = {},
    ): List<ToolProvider> {
        val tools = listOf(
            JsonOpenApiTool(OPEN_APP_TOOL_JSON) { params ->
                val app = params.textArg("app", "app_name", "name", "package")
                onProgress("正在操作虚拟手机：打开「${compactLabel(app).take(28)}」")
                phone.openApp(app)
            },
            JsonOpenApiTool(READ_SCREEN_TOOL_JSON) {
                onProgress("正在读取虚拟手机界面")
                phone.readScreen()
            },
            JsonOpenApiTool(TAP_TEXT_TOOL_JSON) { params ->
                val text = params.textArg("text", "label", "target", "query")
                onProgress("正在操作虚拟手机：点击「${compactLabel(text).take(28)}」")
                phone.tapText(text)
            },
            JsonOpenApiTool(TAP_TOOL_JSON) { params ->
                val x = params.intArg("x")
                val y = params.intArg("y")
                onProgress("正在操作虚拟手机：点击屏幕")
                phone.tap(x, y)
            },
            JsonOpenApiTool(SWIPE_TOOL_JSON) { params ->
                val direction = params.textArg("direction", "dir")
                onProgress("正在操作虚拟手机：滑动界面")
                phone.swipe(direction)
            },
            JsonOpenApiTool(INPUT_TEXT_TOOL_JSON) { params ->
                val text = params.rawTextArg("text", "content", "value")
                onProgress("正在操作虚拟手机：输入文字")
                phone.inputText(text)
            },
            JsonOpenApiTool(PRESS_TOOL_JSON) { params ->
                val key = params.textArg("key", "button", "name")
                onProgress("正在操作虚拟手机：按键")
                phone.press(key)
            },
        )
        return tools.map { litertTool(it) }
    }

    private class JsonOpenApiTool(
        private val spec: String,
        private val run: (JSONObject) -> String,
    ) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = spec

        override fun execute(paramsJsonString: String): String {
            return try {
                val params = if (paramsJsonString.isBlank()) JSONObject() else JSONObject(paramsJsonString)
                run(params)
            } catch (e: PhoneToolException) {
                phoneJson(false, e.message ?: "操作失败。")
            } catch (e: Exception) {
                Log.e(TAG, "Phone tool failed", e)
                phoneJson(false, "工具执行异常：${compactLabel(e.message ?: e.javaClass.simpleName)}")
            }
        }
    }
}

private fun JSONObject.rawTextArg(vararg names: String): String {
    for (name in names) {
        val value = opt(name)
        if (value == null || value == JSONObject.NULL) continue
        val text = value.toString()
        if (text.isNotEmpty()) return text
    }
    throw PhoneToolException("缺少参数 ${names.first()}。")
}

private fun JSONObject.textArg(vararg names: String): String =
    rawTextArg(*names).trim().ifEmpty { throw PhoneToolException("缺少参数 ${names.first()}。") }

private fun JSONObject.intArg(name: String): Int {
    val raw = opt(name)
    val value = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.trim().toIntOrNull()
        else -> null
    }
    return value ?: throw PhoneToolException("参数 $name 必须是整数。")
}
