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
 * definitions, screen reads and generated tokens. The cloud agent sends the
 * same definitions through each provider's native function-calling format.
 */
internal val OPEN_APP_TOOL_JSON = """
{"name":"open_app","description":"打开虚拟手机上的应用。可传中文名、英文名或包名（如 设置 / Settings、微信 / WeChat、com.android.settings）；应用必须已安装在虚拟手机里。","parameters":{"type":"object","properties":{"app":{"type":"string","description":"应用中文名、英文名或包名，例如 设置 或 Settings"}},"required":["app"]}}
""".trim()

internal val CLOSE_APP_TOOL_JSON = """
{"name":"close_app","description":"关闭虚拟手机上的应用并回到桌面或上一应用。app 可选，填中文名、英文名或包名；不填则关闭当前前台应用。关键系统组件和桌面不会关闭。","parameters":{"type":"object","properties":{"app":{"type":"string","description":"要关闭的应用名称或包名；不填则关闭当前应用"}}}}
""".trim()

internal val READ_SCREEN_TOOL_JSON = """
{"name":"read_screen","description":"读取虚拟手机当前屏幕的应用包名、屏幕大小和可见文字元素（带中心坐标）。默认读取无障碍；元素为空或读取失败时会自动用本机截图 OCR。传 visual=true 可额外返回截图 OCR 文字 visual_elements。操作前或不确定界面时调用。","parameters":{"type":"object","properties":{"visual":{"type":"boolean","description":"可选；true 时额外用本机 OCR 读取当前截图，结果在 visual_elements"}}}}
""".trim()

internal val TAP_TEXT_TOOL_JSON = """
{"name":"tap_text","description":"点击虚拟手机当前屏幕上文字或无障碍描述匹配的元素。优先于 tap 使用；无障碍找不到时会再用本机截图 OCR 查找，仍找不到时返回当前可见文字。","parameters":{"type":"object","properties":{"text":{"type":"string","description":"要点击的可见文字或描述，例如 WLAN"},"long_press":{"type":"boolean","description":"可选；true 表示长按而不是轻点"}},"required":["text"]}}
""".trim()

internal val TAP_TOOL_JSON = """
{"name":"tap","description":"按屏幕像素坐标点击虚拟手机。仅当 tap_text 无法定位元素时使用。","parameters":{"type":"object","properties":{"x":{"type":"integer","description":"横坐标"},"y":{"type":"integer","description":"纵坐标"},"long_press":{"type":"boolean","description":"可选；true 表示长按"}},"required":["x","y"]}}
""".trim()

internal val SWIPE_TOOL_JSON = """
{"name":"swipe","description":"在虚拟手机上滑动以滚动界面。direction 为 up 表示手指上滑、查看下方内容；down 相反；left、right 为左右滑动。","parameters":{"type":"object","properties":{"direction":{"type":"string","enum":["up","down","left","right"],"description":"滑动方向"}},"required":["direction"]}}
""".trim()

internal val INPUT_TEXT_TOOL_JSON = """
{"name":"input_text","description":"向虚拟手机当前已聚焦的输入框输入完整文字。默认会先清空并替换输入框原有内容；append=true 时追加。支持中文、英文、数字、表情和多行文本（换行），除换行外的控制字符不支持。一次最多 8000 个字符，较长的文章可以分多次输入。必须先点击输入框。","parameters":{"type":"object","properties":{"text":{"type":"string","description":"要输入的完整文本，例如 你好或 hello"},"append":{"type":"boolean","description":"可选；true 表示追加到原有内容之后，默认 false 清空并替换"}},"required":["text"]}}
""".trim()

internal val PRESS_TOOL_JSON = """
{"name":"press","description":"向虚拟手机发送按键：back 返回、home 桌面、recents 最近任务、enter 回车、delete 删除、wake 唤醒、sleep 锁屏、volume_up 音量加、volume_down 音量减、volume_mute 静音、media_play_pause 播放/暂停、media_next 下一首、media_previous 上一首。","parameters":{"type":"object","properties":{"key":{"type":"string","enum":["back","home","recents","enter","delete","wake","sleep","volume_up","volume_down","volume_mute","media_play_pause","media_next","media_previous"],"description":"按键名称"}},"required":["key"]}}
""".trim()

internal val OPEN_SETTINGS_TOOL_JSON = """
{"name":"open_settings","description":"打开虚拟手机的系统设置栏目。支持中英文：wifi/无线网络、bluetooth/蓝牙、network/网络、sound/声音、display/显示、notifications/通知、apps/应用、storage/存储、battery/电池、location/位置、security/安全、privacy/隐私、accessibility/无障碍、language/语言、date/日期和时间、about/关于手机、default apps/默认应用、home/主屏幕、data usage/流量、accounts/账户、vpn、cast/投屏、print/打印、nfc、input/输入法、development/开发者选项。","parameters":{"type":"object","properties":{"section":{"type":"string","description":"栏目名，例如 wifi、蓝牙、声音 或 display；不填打开设置主页"}}}}
""".trim()

internal val PHONE_TOOL_JSONS: List<String> = listOf(
    OPEN_APP_TOOL_JSON,
    CLOSE_APP_TOOL_JSON,
    READ_SCREEN_TOOL_JSON,
    TAP_TEXT_TOOL_JSON,
    TAP_TOOL_JSON,
    SWIPE_TOOL_JSON,
    INPUT_TEXT_TOOL_JSON,
    PRESS_TOOL_JSON,
    OPEN_SETTINGS_TOOL_JSON,
)

/**
 * Phone-action tools backed by [VirtualPhone]. Their OpenAPI definitions are
 * supplied to LiteRT-LM and cloud providers; the local manual loop and
 * [CloudAgent] both execute actions through [execute], sharing argument
 * coercion, progress labels and error handling.
 */
internal object PhoneTools {
    private const val TAG = "NestPilotPhoneTool"

    private class PhoneToolSpec(
        val json: String,
        val run: (VirtualPhone, JSONObject, (String) -> Unit) -> String,
    )

    private val specs: List<PhoneToolSpec> = listOf(
        PhoneToolSpec(OPEN_APP_TOOL_JSON) { phone, params, onProgress ->
            val app = params.textArg("app", "app_name", "name", "package")
            onProgress("正在操作虚拟手机：打开「${compactLabel(app).take(28)}」")
            phone.openApp(app)
        },
        PhoneToolSpec(CLOSE_APP_TOOL_JSON) { phone, params, onProgress ->
            val app = params.optionalTextArg("app", "app_name", "name", "package")
            onProgress("正在操作虚拟手机：关闭应用")
            phone.closeApp(app)
        },
        PhoneToolSpec(READ_SCREEN_TOOL_JSON) { phone, params, onProgress ->
            val visual = params.booleanArg("visual")
            onProgress(if (visual) "正在读取虚拟手机界面（含截图 OCR）" else "正在读取虚拟手机界面")
            phone.readScreen(visual)
        },
        PhoneToolSpec(TAP_TEXT_TOOL_JSON) { phone, params, onProgress ->
            val text = params.textArg("text", "label", "target", "query")
            val longPress = params.booleanArg("long_press") || params.booleanArg("longPress")
            onProgress("正在操作虚拟手机：${if (longPress) "长按" else "点击"}「${compactLabel(text).take(28)}」")
            phone.tapText(text, longPress)
        },
        PhoneToolSpec(TAP_TOOL_JSON) { phone, params, onProgress ->
            val x = params.intArg("x")
            val y = params.intArg("y")
            val longPress = params.booleanArg("long_press") || params.booleanArg("longPress")
            onProgress("正在操作虚拟手机：${if (longPress) "长按" else "点击"}屏幕")
            phone.tap(x, y, longPress)
        },
        PhoneToolSpec(SWIPE_TOOL_JSON) { phone, params, onProgress ->
            val direction = params.textArg("direction", "dir")
            onProgress("正在操作虚拟手机：滑动界面")
            phone.swipe(direction)
        },
        PhoneToolSpec(INPUT_TEXT_TOOL_JSON) { phone, params, onProgress ->
            val text = params.rawTextArg("text", "content", "value")
            val append = params.booleanArg("append") || params.booleanArg("append_existing")
            onProgress("正在操作虚拟手机：输入文字")
            phone.inputText(text, append)
        },
        PhoneToolSpec(PRESS_TOOL_JSON) { phone, params, onProgress ->
            val key = params.textArg("key", "button", "name")
            onProgress("正在操作虚拟手机：按键")
            phone.press(key)
        },
        PhoneToolSpec(OPEN_SETTINGS_TOOL_JSON) { phone, params, onProgress ->
            val section = params.optionalTextArg("section", "setting", "name")
            onProgress("正在操作虚拟手机：打开设置栏目")
            phone.openSettings(section)
        },
    )

    fun providers(
        phone: VirtualPhone,
        onProgress: (String) -> Unit = {},
    ): List<ToolProvider> = specs.map { litertTool(JsonOpenApiTool(it, phone, onProgress)) }

    /**
     * Executes one named tool and always returns a small JSON result. Unknown
     * tools and malformed arguments become model-readable errors rather than
     * aborting the conversation.
     */
    fun execute(
        phone: VirtualPhone,
        name: String,
        argumentsJson: String?,
        onProgress: (String) -> Unit = {},
    ): String {
        val spec = specs.firstOrNull { toolName(it.json) == name }
            ?: return phoneJson(false, "没有这个手机工具：${compactLabel(name)}。")
        return executeSpec(spec, phone, argumentsJson, onProgress)
    }

    private fun toolName(specJson: String): String =
        runCatching { JSONObject(specJson).optString("name") }.getOrDefault("")

    private fun executeSpec(
        spec: PhoneToolSpec,
        phone: VirtualPhone,
        argumentsJson: String?,
        onProgress: (String) -> Unit,
    ): String {
        return try {
            val params = if (argumentsJson.isNullOrBlank()) JSONObject() else JSONObject(argumentsJson)
            spec.run(phone, params, onProgress)
        } catch (e: PhoneToolException) {
            phoneJson(false, e.message ?: "操作失败。")
        } catch (e: Exception) {
            Log.e(TAG, "Phone tool failed", e)
            phoneJson(false, "工具执行异常：${compactLabel(e.message ?: e.javaClass.simpleName)}")
        }
    }

    private class JsonOpenApiTool(
        private val spec: PhoneToolSpec,
        private val phone: VirtualPhone,
        private val onProgress: (String) -> Unit,
    ) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = spec.json

        override fun execute(paramsJsonString: String): String =
            executeSpec(spec, phone, paramsJsonString, onProgress)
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

private fun JSONObject.optionalTextArg(vararg names: String): String? {
    for (name in names) {
        val value = opt(name)
        if (value == null || value == JSONObject.NULL) continue
        val text = value.toString().trim()
        if (text.isNotEmpty()) return text
    }
    return null
}

private fun JSONObject.booleanArg(name: String, default: Boolean = false): Boolean {
    val raw = opt(name) ?: return default
    return when (raw) {
        is Boolean -> raw
        is String -> raw.trim().equals("true", ignoreCase = true) || raw.trim() == "1"
        is Number -> raw.toInt() != 0
        else -> default
    }
}

private fun JSONObject.intArg(name: String): Int {
    val raw = opt(name)
    val value = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.trim().toIntOrNull()
        else -> null
    }
    return value ?: throw PhoneToolException("参数 $name 必须是整数。")
}
