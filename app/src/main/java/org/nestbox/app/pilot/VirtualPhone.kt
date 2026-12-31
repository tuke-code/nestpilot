// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.nestbox.app.GuestShell
import org.nestbox.app.Vm
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * A model-visible failure while operating the target guest. The tool wrapper
 * turns this into a normal JSON error result, so the model can recover instead
 * of the conversation aborting.
 */
internal class PhoneToolException(message: String) : Exception(message)

internal data class ForegroundApp(val packageName: String, val activity: String) {
    override fun toString(): String = "$packageName/$activity"
}

/** One node from `uiautomator dump`, in guest display coordinates. */
internal data class UiNode(
    val text: String,
    val contentDesc: String,
    val packageName: String,
    val className: String,
    val resourceId: String,
    val clickable: Boolean,
    val focused: Boolean,
    val editable: Boolean,
    val enabled: Boolean,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val label: String get() = singleLine(text).ifEmpty { singleLine(contentDesc) }
}

internal data class UiScreen(
    val packageName: String,
    val width: Int,
    val height: Int,
    val nodes: List<UiNode>,
)

private const val SETTINGS_PACKAGE = "com.android.settings"
private const val MAX_UI_ELEMENTS = 28
private const val MAX_READY_WAIT_SECONDS = 25L
private val PERMISSION_PROMPT_PACKAGES = setOf(
    "com.android.permissioncontroller",
    "com.google.android.permissioncontroller",
)

private val NODE_TAG = Regex("<node\\b([^>]*)>")
private val ATTRIBUTE = Regex("([\\w:-]+)=\"([^\"]*)\"")
private val BOUNDS = Regex("\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]")
private val XML_ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|lt|gt|amp|quot|apos);")
private val TOP_ACTIVITY = Regex("""([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)/([^\s}]+)""")
private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+")
private val WHITESPACE = Regex("\\s+")
private val APP_NAME_KEY_SEPARATORS = Regex("[\\s_-]+")

internal fun singleLine(raw: String): String = WHITESPACE.replace(raw, " ").trim()

internal fun compactLabel(raw: String): String = singleLine(raw).take(80)

internal fun unescapeXml(value: String): String {
    if ('&' !in value) return value
    return XML_ENTITY.replace(value) { match ->
        val entity = match.groupValues[1]
        when (entity) {
            "lt" -> "<"
            "gt" -> ">"
            "amp" -> "&"
            "quot" -> "\""
            "apos" -> "'"
            else -> {
                val code = if (entity.startsWith("#x") || entity.startsWith("#X")) {
                    entity.substring(2).toIntOrNull(16)
                } else {
                    entity.substring(1).toIntOrNull()
                }
                if (code == null || code < 0 || code > 0x10FFFF) {
                    match.value
                } else {
                    String(Character.toChars(code))
                }
            }
        }
    }
}

/**
 * Parses the XML from `uiautomator dump --compressed`. Only attributes are
 * needed, so no DOM is built; attribute values are XML-escaped and may not
 * contain a raw `>`.
 */
internal fun parseUiScreen(xml: String): UiScreen? {
    if (xml.isBlank()) return null
    val nodes = ArrayList<UiNode>()
    var firstBounds: IntArray? = null
    var packageName = ""
    for (node in NODE_TAG.findAll(xml)) {
        val attrs = ATTRIBUTE.findAll(node.groupValues[1]).associate { match ->
            match.groupValues[1] to unescapeXml(match.groupValues[2])
        }
        val bounds = BOUNDS.matchEntire(attrs["bounds"].orEmpty())?.groupValues ?: continue
        val left = bounds[1].toIntOrNull() ?: continue
        val top = bounds[2].toIntOrNull() ?: continue
        val right = bounds[3].toIntOrNull() ?: continue
        val bottom = bounds[4].toIntOrNull() ?: continue
        if (right <= left || bottom <= top) continue
        if (firstBounds == null) firstBounds = intArrayOf(left, top, right, bottom)
        val nodePackage = attrs["package"].orEmpty()
        if (packageName.isEmpty() && nodePackage.isNotEmpty()) packageName = nodePackage
        val className = attrs["class"].orEmpty()
        nodes += UiNode(
            text = attrs["text"].orEmpty(),
            contentDesc = attrs["content-desc"].orEmpty(),
            packageName = nodePackage,
            className = className,
            resourceId = attrs["resource-id"].orEmpty(),
            clickable = attrs["clickable"] == "true",
            focused = attrs["focused"] == "true",
            editable = className.contains("EditText") || className.contains("AutoCompleteTextView"),
            enabled = attrs["enabled"] != "false",
            left = left,
            top = top,
            right = right,
            bottom = bottom,
        )
    }
    if (nodes.isEmpty()) return null
    val root = firstBounds
    val width = root?.let { it[2] - it[0] }?.takeIf { it > 0 }
        ?: nodes.maxOfOrNull { it.right }?.takeIf { it > 0 }
        ?: 720
    val height = root?.let { it[3] - it[1] }?.takeIf { it > 0 }
        ?: nodes.maxOfOrNull { it.bottom }?.takeIf { it > 0 }
        ?: 1280
    return UiScreen(packageName, width, height, nodes)
}

/** Parses the line with `topResumedActivity` from `dumpsys activity activities`. */
internal fun parseTopActivity(output: String): ForegroundApp? {
    val line = output.lineSequence().firstOrNull { it.contains("topResumedActivity") }
        ?: output.lineSequence().firstOrNull { it.contains("ResumedActivity") }
        ?: return null
    val match = TOP_ACTIVITY.find(line) ?: return null
    return ForegroundApp(match.groupValues[1], match.groupValues[2])
}

/** True when a system permission dialog is in front of the launched app. */
internal fun isPermissionPrompt(foreground: ForegroundApp): Boolean =
    foreground.packageName in PERMISSION_PROMPT_PACKAGES ||
        foreground.activity.contains("GrantPermissionsActivity", ignoreCase = true)

internal val APP_ALIASES: Map<String, List<String>> = mapOf(
    "设置" to listOf(SETTINGS_PACKAGE),
    "设置应用" to listOf(SETTINGS_PACKAGE),
    "系统设置" to listOf(SETTINGS_PACKAGE),
    "settings" to listOf(SETTINGS_PACKAGE),
    "setting" to listOf(SETTINGS_PACKAGE),
    "相机" to listOf("com.android.camera2", "com.android.camera", "com.google.android.GoogleCamera"),
    "camera" to listOf("com.android.camera2", "com.android.camera", "com.google.android.GoogleCamera"),
    "时钟" to listOf("com.android.deskclock", "com.google.android.deskclock"),
    "闹钟" to listOf("com.android.deskclock", "com.google.android.deskclock"),
    "clock" to listOf("com.android.deskclock", "com.google.android.deskclock"),
    "clockapp" to listOf("com.android.deskclock", "com.google.android.deskclock"),
    "联系人" to listOf("com.android.contacts", "com.google.android.contacts"),
    "通讯录" to listOf("com.android.contacts", "com.google.android.contacts"),
    "contacts" to listOf("com.android.contacts", "com.google.android.contacts"),
    "电话" to listOf("com.android.dialer", "com.google.android.dialer"),
    "拨号" to listOf("com.android.dialer", "com.google.android.dialer"),
    "phone" to listOf("com.android.dialer", "com.google.android.dialer"),
    "dialer" to listOf("com.android.dialer", "com.google.android.dialer"),
    "信息" to listOf("com.android.messaging", "com.google.android.apps.messaging"),
    "短信" to listOf("com.android.messaging", "com.google.android.apps.messaging"),
    "messages" to listOf("com.android.messaging", "com.google.android.apps.messaging"),
    "messaging" to listOf("com.android.messaging", "com.google.android.apps.messaging"),
    "sms" to listOf("com.android.messaging", "com.google.android.apps.messaging"),
    "音乐" to listOf("com.android.music", "com.google.android.apps.youtube.music"),
    "music" to listOf("com.android.music", "com.google.android.apps.youtube.music"),
    "相册" to listOf("com.android.gallery3d", "com.google.android.apps.photos"),
    "图库" to listOf("com.android.gallery3d", "com.google.android.apps.photos"),
    "gallery" to listOf("com.android.gallery3d", "com.google.android.apps.photos"),
    "photos" to listOf("com.android.gallery3d", "com.google.android.apps.photos"),
    "文件" to listOf("com.android.documentsui", "com.google.android.documentsui"),
    "文件管理" to listOf("com.android.documentsui", "com.google.android.documentsui"),
    "files" to listOf("com.android.documentsui", "com.google.android.documentsui"),
    "documents" to listOf("com.android.documentsui", "com.google.android.documentsui"),
    "浏览器" to listOf("com.android.chrome", "com.android.browser", "com.chrome.beta"),
    "browser" to listOf("com.android.chrome", "com.android.browser", "com.chrome.beta"),
    "chrome" to listOf("com.android.chrome", "com.chrome.beta"),
    "日历" to listOf("com.android.calendar", "com.google.android.calendar"),
    "calendar" to listOf("com.android.calendar", "com.google.android.calendar"),
    "计算器" to listOf("com.android.calculator2", "com.google.android.calculator"),
    "calculator" to listOf("com.android.calculator2", "com.google.android.calculator"),
    "录音机" to listOf("com.android.soundrecorder", "com.google.android.apps.recorder"),
    "录音" to listOf("com.android.soundrecorder", "com.google.android.apps.recorder"),
    "recorder" to listOf("com.android.soundrecorder", "com.google.android.apps.recorder"),
    "soundrecorder" to listOf("com.android.soundrecorder", "com.google.android.apps.recorder"),
    "地图" to listOf("com.google.android.apps.maps"),
    "maps" to listOf("com.google.android.apps.maps"),
    "终端" to listOf("com.android.terminal", "jackpal.androidterm"),
    "terminal" to listOf("com.android.terminal", "jackpal.androidterm"),
    "启动器" to listOf("com.android.launcher3"),
    "桌面" to listOf("com.android.launcher3"),
    "launcher" to listOf("com.android.launcher3"),
)

private fun normalizeAppName(raw: String): String =
    raw.trim().lowercase(Locale.ROOT).replace(APP_NAME_KEY_SEPARATORS, "")

/**
 * Resolves a package name or a known app name against what is installed in
 * the target guest. Returns the package or null when nothing matches.
 */
internal fun resolveInstalledApp(query: String, installed: Set<String>): String? {
    val raw = query.trim()
    if (raw.isEmpty()) return null
    if (PACKAGE_NAME.matches(raw)) {
        return raw.takeIf { it in installed }
    }
    val candidates = APP_ALIASES[normalizeAppName(raw)] ?: return null
    return candidates.firstOrNull { it in installed }
}

/**
 * Chooses the best visible node for a click. Exact labels win over substrings;
 * a text match wins over a content-description match; clickable and enabled
 * nodes win over their decorative wrappers.
 */
internal fun findTapNode(screen: UiScreen, query: String): UiNode? {
    val normalizedQuery = singleLine(query).lowercase(Locale.ROOT)
    if (normalizedQuery.isEmpty()) return null
    data class Ranked(val node: UiNode, val rank: List<Int>, val area: Long)
    return screen.nodes
        .asSequence()
        .filter { it.width > 0 && it.height > 0 }
        .mapNotNull { node ->
            val text = singleLine(node.text).lowercase(Locale.ROOT)
            val desc = singleLine(node.contentDesc).lowercase(Locale.ROOT)
            val labels = listOf(text, desc).filter { it.isNotEmpty() }
            if (labels.isEmpty()) return@mapNotNull null
            val exact = labels.any { it == normalizedQuery }
            val contains = labels.any { it.contains(normalizedQuery) }
            if (!exact && !contains) return@mapNotNull null
            val rank = listOf(
                if (exact) 0 else 1,
                if (text.contains(normalizedQuery)) 0 else 1,
                if (node.clickable) 0 else 1,
                if (node.enabled) 0 else 1,
            )
            Ranked(node, rank, node.width.toLong() * node.height.toLong())
        }
        .minWithOrNull(
            compareBy<Ranked> { it.rank[0] }
                .thenBy { it.rank[1] }
                .thenBy { it.rank[2] }
                .thenBy { it.rank[3] }
                .thenBy { it.area }
                .thenBy { it.node.top }
                .thenBy { it.node.left },
        )
        ?.node
}

/** Human/model-readable elements with their tap centers, top-to-bottom. */
internal fun screenElements(screen: UiScreen, limit: Int = MAX_UI_ELEMENTS): List<String> {
    val seen = HashSet<String>()
    val result = ArrayList<String>()
    val sorted = screen.nodes.sortedWith(
        compareBy<UiNode> { it.top }.thenBy { it.left }.thenBy { it.bottom }.thenBy { it.right },
    )
    for (node in sorted) {
        if (node.width <= 0 || node.height <= 0) continue
        val label = node.label
        if (label.isEmpty() && !node.editable) continue
        val dedupe = "${label}|${node.centerX / 8}|${node.centerY / 8}|${node.editable}"
        if (!seen.add(dedupe)) continue
        val line = buildString {
            if (node.editable) append("[输入框] ")
            if (label.isNotEmpty()) append('"').append(compactLabel(label)).append('"').append(' ')
            append("@(").append(node.centerX).append(',').append(node.centerY).append(')')
            if (node.clickable) append(" 可点")
            if (node.focused) append(" 聚焦")
            if (!node.enabled) append(" 已禁用")
        }
        result += line
        if (result.size >= limit) break
    }
    return result
}

internal fun visibleLabels(screen: UiScreen, limit: Int = 16): List<String> {
    val result = LinkedHashSet<String>()
    for (node in screen.nodes.sortedBy { it.top }) {
        val label = compactLabel(node.label)
        if (label.isNotEmpty()) result += label
        if (result.size >= limit) break
    }
    return result.toList()
}

internal fun phoneJson(
    ok: Boolean,
    message: String? = null,
    extra: JSONObject.() -> Unit = {},
): String = JSONObject().apply {
    put("ok", ok)
    if (message != null) put(if (ok) "message" else "error", message)
    extra()
}.toString()

internal fun keyCodeFor(input: String): Int? = when (input.trim().lowercase(Locale.ROOT)) {
    "back", "返回" -> 4
    "home", "主页", "桌面" -> 3
    "recents", "recent", "最近任务", "多任务" -> 187
    "enter", "回车", "确定" -> 66
    "delete", "backspace", "删除" -> 67
    "wake", "唤醒", "亮屏" -> 224
    else -> null
}

internal fun swipePoints(direction: String, width: Int, height: Int): IntArray? {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    fun px(fraction: Double, max: Int): Int =
        (max * fraction).toInt().coerceIn(0, (max - 1).coerceAtLeast(0))
    return when (direction.trim().lowercase(Locale.ROOT)) {
        "up" -> intArrayOf(px(0.5, w), px(0.72, h), px(0.5, w), px(0.32, h))
        "down" -> intArrayOf(px(0.5, w), px(0.32, h), px(0.5, w), px(0.72, h))
        "left" -> intArrayOf(px(0.82, w), px(0.5, h), px(0.18, w), px(0.5, h))
        "right" -> intArrayOf(px(0.18, w), px(0.5, h), px(0.82, w), px(0.5, h))
        else -> null
    }
}

private val KEY_LABELS = mapOf(
    "back" to "返回",
    "home" to "桌面",
    "recents" to "最近任务",
    "enter" to "回车",
    "delete" to "删除",
    "wake" to "唤醒屏幕",
)

/**
 * Real operations on one running Nestbox guest, using the app's own root
 * shell bridge. Nothing here touches the host phone's UI or data.
 */
internal class VirtualPhone(
    context: Context,
    val containerId: String,
) {
    private val appContext = context.applicationContext

    fun openApp(app: String): String {
        ensureReady()
        val query = singleLine(app)
        if (query.isEmpty()) return phoneJson(false, "缺少应用名称。")
        val installed = installedPackages()
        val packageName = resolveInstalledApp(query, installed)
            ?: return phoneJson(
                false,
                "找不到已安装的应用「${compactLabel(query)}」。请直接使用包名，或使用名称：设置、相机、时钟、联系人、电话、信息、音乐、相册、文件、浏览器、日历、计算器。",
            )
        val launch = if (packageName == SETTINGS_PACKAGE) {
            guest(listOf("/system/bin/sh", "-c", "am start -W -a android.settings.SETTINGS"), 20)
        } else {
            guest(
                listOf(
                    "/system/bin/sh",
                    "-c",
                    "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p \"\$1\"",
                    "sh",
                    packageName,
                ),
                20,
            )
        }
        if (commandFailed(launch)) {
            return phoneJson(false, "启动应用失败：${outputSummary(launch.output)}", {
                put("app", packageName)
            })
        }
        Thread.sleep(650)
        val foreground = waitForForegroundOrPrompt(packageName, 5_000)
        if (foreground != null && isPermissionPrompt(foreground)) {
            return phoneJson(
                true,
                "已启动「${compactLabel(query)}」，但虚拟手机当前停在系统权限弹窗，还没有进入应用界面。需要先处理这个弹窗；请把这一点明确告诉用户，不要当作完全打开。",
                {
                    put("app", packageName)
                    put("foreground", foreground.toString())
                    put("needs_user_action", "permission_prompt")
                },
            )
        }
        if (foreground?.packageName != packageName) {
            return phoneJson(
                false,
                "已发送启动请求，但虚拟手机前台是 ${foreground?.toString() ?: "未知界面"}，没有确认切换到 $packageName。",
                {
                    put("app", packageName)
                    if (foreground != null) put("foreground", foreground.toString())
                },
            )
        }
        return phoneJson(true, "已打开「${compactLabel(query)}」。", {
            put("app", packageName)
            put("foreground", foreground.toString())
        })
    }

    fun readScreen(): String {
        ensureReady()
        val screen = loadScreen()
        val elements = screenElements(screen)
        val array = JSONArray()
        elements.forEach { array.put(it) }
        return phoneJson(true, "读取到当前虚拟手机界面。", {
            put("app", screen.packageName)
            put("screen", "${screen.width}x${screen.height}")
            put("elements", array)
            if (elements.size >= MAX_UI_ELEMENTS) put("note", "可见元素较多，列表已截断。")
        })
    }

    fun tapText(text: String): String {
        ensureReady()
        val query = singleLine(text)
        if (query.isEmpty()) return phoneJson(false, "缺少要点击的文字。")
        val screen = loadScreen()
        val node = findTapNode(screen, query)
            ?: return phoneJson(false, "没有找到文字「${compactLabel(query)}」。", {
                put("visible", JSONArray(visibleLabels(screen)))
            })
        val result = inputTap(node.centerX, node.centerY)
        if (commandFailed(result)) {
            return phoneJson(false, "点击失败：${outputSummary(result.output)}")
        }
        Thread.sleep(700)
        val foreground = foregroundApp()
        return phoneJson(true, "已点击「${compactLabel(node.label)}」。", {
            put("text", compactLabel(node.label))
            put("x", node.centerX)
            put("y", node.centerY)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    fun tap(x: Int, y: Int): String {
        ensureReady()
        val screen = loadScreen()
        if (x !in 0 until screen.width || y !in 0 until screen.height) {
            return phoneJson(false, "坐标 ($x, $y) 超出虚拟手机屏幕范围 ${screen.width}x${screen.height}。")
        }
        val result = inputTap(x, y)
        if (commandFailed(result)) {
            return phoneJson(false, "点击失败：${outputSummary(result.output)}")
        }
        Thread.sleep(650)
        val foreground = foregroundApp()
        return phoneJson(true, "已点击屏幕坐标 ($x, $y)。", {
            put("x", x)
            put("y", y)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    fun swipe(direction: String): String {
        ensureReady()
        val screen = loadScreen()
        val points = swipePoints(direction, screen.width, screen.height)
            ?: return phoneJson(false, "不支持的滑动方向「${compactLabel(direction)}」。请使用 up、down、left 或 right。")
        val result = guest(
            listOf(
                "/system/bin/sh",
                "-c",
                "input swipe ${points[0]} ${points[1]} ${points[2]} ${points[3]} 320",
            ),
            15,
        )
        if (commandFailed(result)) {
            return phoneJson(false, "滑动失败：${outputSummary(result.output)}")
        }
        Thread.sleep(600)
        val foreground = foregroundApp()
        return phoneJson(true, "已在虚拟手机上向${directionLabel(direction)}滑动。", {
            put("direction", direction.trim().lowercase(Locale.ROOT))
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    fun inputText(text: String): String {
        ensureReady()
        if (text.isEmpty()) return phoneJson(false, "缺少要输入的文本。")
        if (text.length > 500) return phoneJson(false, "一次最多输入 500 个字符。")
        if (text.any { it.code < 0x20 || it.code > 0x7E }) {
            return phoneJson(false, "当前输入工具只支持英文、数字和英文标点，不支持中文、emoji 或换行。")
        }
        val screen = loadScreen()
        val focusedInput = screen.nodes.any { it.editable && it.focused }
        if (!focusedInput) {
            return phoneJson(false, "没有检测到已聚焦的输入框。请先用 tap_text 点击要输入的输入框，再调用 input_text。", {
                put("visible", JSONArray(visibleLabels(screen)))
            })
        }
        val result = guest(
            listOf("/system/bin/sh", "-c", "input text \"\$1\"", "sh", text),
            15,
        )
        if (commandFailed(result)) {
            return phoneJson(false, "输入失败：${outputSummary(result.output)}")
        }
        Thread.sleep(350)
        val foreground = foregroundApp()
        return phoneJson(true, "已输入文本。", {
            put("characters", text.length)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    fun press(key: String): String {
        ensureReady()
        val normalized = key.trim().lowercase(Locale.ROOT)
        val code = keyCodeFor(normalized)
            ?: return phoneJson(false, "不支持的按键「${compactLabel(key)}」。请使用 back、home、recents、enter、delete 或 wake。")
        val result = guest(listOf("/system/bin/sh", "-c", "input keyevent $code"), 15)
        if (commandFailed(result)) {
            return phoneJson(false, "发送按键失败：${outputSummary(result.output)}")
        }
        Thread.sleep(450)
        val foreground = foregroundApp()
        return phoneJson(true, "已发送「${KEY_LABELS[normalized] ?: normalized}」按键。", {
            put("key", normalized)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    private fun ensureReady() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(MAX_READY_WAIT_SECONDS)
        while (true) {
            if (isReady()) return
            if (System.nanoTime() >= deadline) {
                val running = Vm.isRunning(appContext, containerId)
                throw PhoneToolException(
                    if (!running) {
                        "虚拟手机没有运行。请回到对话页确认目标虚拟手机已经启动后再试。"
                    } else {
                        "虚拟手机还在启动，系统尚未就绪。请稍后再试。"
                    },
                )
            }
            Thread.sleep(500)
        }
    }

    private fun isReady(): Boolean {
        if (!Vm.isRunning(appContext, containerId)) return false
        val result = guest(
            listOf("/system/bin/sh", "-c", "getprop sys.boot_completed; pm path android 2>&1"),
            10,
        )
        val lines = result.output.lineSequence().map { it.trim() }
        var booted = false
        var packageManager = false
        for (line in lines) {
            if (line == "1") booted = true
            if (line.startsWith("package:")) packageManager = true
        }
        return booted && packageManager
    }

    private fun loadScreen(): UiScreen {
        var detail = ""
        repeat(2) { attempt ->
            val result = guest(
                listOf(
                    "/system/bin/sh",
                    "-c",
                    "rm -f /data/local/tmp/nestpilot-ui.xml; uiautomator dump --compressed /data/local/tmp/nestpilot-ui.xml >/dev/null 2>&1; cat /data/local/tmp/nestpilot-ui.xml 2>/dev/null",
                ),
                25,
            )
            val start = result.output.indexOf("<hierarchy")
            if (start >= 0) {
                parseUiScreen(result.output.substring(start))?.let { return it }
                detail = "界面层级为空"
            } else {
                detail = outputSummary(result.output)
            }
            if (attempt == 0) Thread.sleep(350)
        }
        throw PhoneToolException("无法读取虚拟手机当前界面（可能正在动画、黑屏或锁屏）。$detail")
    }

    private fun installedPackages(): Set<String> {
        val result = guest(listOf("/system/bin/sh", "-c", "pm list packages"), 15)
        val packages = result.output.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        if (packages.isEmpty()) {
            throw PhoneToolException("无法读取虚拟手机已安装的应用列表。${outputSummary(result.output)}")
        }
        return packages
    }

    private fun foregroundApp(): ForegroundApp? {
        val result = guest(
            listOf(
                "/system/bin/sh",
                "-c",
                "dumpsys activity activities | grep -m3 -E 'topResumedActivity|ResumedActivity'",
            ),
            12,
        )
        return parseTopActivity(result.output)
    }

    private fun waitForForegroundOrPrompt(packageName: String, timeoutMillis: Long): ForegroundApp? {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        var latest: ForegroundApp? = null
        while (true) {
            latest = foregroundApp()
            if (latest?.packageName == packageName) return latest
            if (latest != null && isPermissionPrompt(latest)) return latest
            if (System.nanoTime() >= deadline) return latest
            Thread.sleep(300)
        }
    }

    private fun inputTap(x: Int, y: Int): GuestShell.Result =
        guest(listOf("/system/bin/sh", "-c", "input tap $x $y"), 15)

    private fun guest(command: List<String>, timeoutSeconds: Long = 15): GuestShell.Result =
        GuestShell.run(appContext, command, timeoutSeconds, containerId)

    private fun commandFailed(result: GuestShell.Result): Boolean {
        if (result.exitCode != 0) return true
        return result.output.lineSequence().any { line ->
            val trimmed = line.trim()
            trimmed.startsWith("Error:") ||
                trimmed.startsWith("Error type ") ||
                trimmed.startsWith("Exception")
        }
    }

    private fun outputSummary(raw: String): String =
        singleLine(raw).take(240).ifEmpty { "没有返回错误信息。" }

    private fun directionLabel(direction: String): String =
        when (direction.trim().lowercase(Locale.ROOT)) {
            "up" -> "上"
            "down" -> "下"
            "left" -> "左"
            else -> "右"
        }
}
