// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.nestbox.app.GuestFiles
import org.nestbox.app.GuestShell
import org.nestbox.app.Library
import org.nestbox.app.Vm
import java.io.File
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
    val password: Boolean = false,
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
private const val MAX_INPUT_TEXT_CHARS = 8000
private const val OCR_SCREENSHOT_TIMEOUT_SECONDS = 20L
private const val OCR_LOG_TAG = "NestPilotOcr"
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
private val LAUNCHER_COMPONENT = Regex("""([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)/([A-Za-z0-9_.$]+)""")
private val MEDIA_VOLUME = Regex("volume is (\\d+) in range \\[0\\.\\.(\\d+)]")
private val WHITESPACE = Regex("\\s+")
private val APP_NAME_KEY_SEPARATORS = Regex("[\\s_-]+")

internal fun singleLine(raw: String): String = WHITESPACE.replace(raw, " ").trim()

internal fun compactLabel(raw: String): String = singleLine(raw).take(80)

/** Swap width/height for Android rotations 1/3; use as-is for 0/2. */
internal fun orientedScreenSize(width: Int, height: Int, rotation: Int): Pair<Int, Int> =
    if (rotation == 1 || rotation == 3) height to width else width to height

/**
 * Accessibility dumps of dialogs and popups may describe only that window's
 * bounds. Tool coordinates are always in full guest-display space, so replace
 * the parsed window size with the container's physical display size while
 * keeping the parsed nodes untouched.
 */
internal fun screenWithPhysicalDisplaySize(
    screen: UiScreen,
    physicalWidth: Int,
    physicalHeight: Int,
): UiScreen {
    if (physicalWidth <= 0 || physicalHeight <= 0) return screen
    if (screen.width == physicalWidth && screen.height == physicalHeight) return screen
    return screen.copy(width = physicalWidth, height = physicalHeight)
}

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
            password = attrs["password"] == "true",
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

/** Picks the component from `cmd package resolve-activity --brief`. */
internal fun parseLauncherComponent(output: String): String? {
    return output.lineSequence()
        .map { it.trim() }
        .firstOrNull { LAUNCHER_COMPONENT.matches(it) }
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
    "微信" to listOf("com.tencent.mm"),
    "wechat" to listOf("com.tencent.mm"),
    "weixin" to listOf("com.tencent.mm"),
    "qq" to listOf("com.tencent.mobileqq"),
    "腾讯qq" to listOf("com.tencent.mobileqq"),
    "淘宝" to listOf("com.taobao.taobao"),
    "taobao" to listOf("com.taobao.taobao"),
    "支付宝" to listOf("com.eg.android.AlipayGphone"),
    "alipay" to listOf("com.eg.android.AlipayGphone"),
    "抖音" to listOf("com.ss.android.ugc.aweme"),
    "douyin" to listOf("com.ss.android.ugc.aweme"),
    "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
    "京东" to listOf("com.jingdong.app.mall"),
    "jd" to listOf("com.jingdong.app.mall"),
    "拼多多" to listOf("com.xunmeng.pinduoduo"),
    "pinduoduo" to listOf("com.xunmeng.pinduoduo"),
    "小红书" to listOf("com.xingin.xhs"),
    "xiaohongshu" to listOf("com.xingin.xhs"),
    "rednote" to listOf("com.xingin.xhs"),
    "哔哩哔哩" to listOf("tv.danmaku.bili"),
    "bilibili" to listOf("tv.danmaku.bili"),
    "b站" to listOf("tv.danmaku.bili"),
    "微博" to listOf("com.sina.weibo"),
    "weibo" to listOf("com.sina.weibo"),
    "钉钉" to listOf("com.alibaba.android.rimet"),
    "dingtalk" to listOf("com.alibaba.android.rimet"),
    "美团" to listOf("com.sankuai.meituan"),
    "meituan" to listOf("com.sankuai.meituan"),
    "饿了么" to listOf("me.ele"),
    "eleme" to listOf("me.ele"),
    "大众点评" to listOf("com.dianping.v1"),
    "dianping" to listOf("com.dianping.v1"),
    "高德地图" to listOf("com.autonavi.minimap"),
    "高德" to listOf("com.autonavi.minimap"),
    "amap" to listOf("com.autonavi.minimap"),
    "gaode" to listOf("com.autonavi.minimap"),
    "百度地图" to listOf("com.baidu.BaiduMap"),
    "baidumap" to listOf("com.baidu.BaiduMap"),
    "百度" to listOf("com.baidu.searchbox"),
    "baidu" to listOf("com.baidu.searchbox"),
    "网易云音乐" to listOf("com.netease.cloudmusic"),
    "neteasecloudmusic" to listOf("com.netease.cloudmusic"),
    "qq音乐" to listOf("com.tencent.qqmusic"),
    "qqmusic" to listOf("com.tencent.qqmusic"),
    "腾讯视频" to listOf("com.tencent.qqlive"),
    "tencentvideo" to listOf("com.tencent.qqlive"),
    "爱奇艺" to listOf("com.qiyi.video"),
    "iqiyi" to listOf("com.qiyi.video"),
    "优酷" to listOf("com.youku.phone"),
    "youku" to listOf("com.youku.phone"),
    "闲鱼" to listOf("com.taobao.idlefish"),
    "xianyu" to listOf("com.taobao.idlefish"),
    "goofish" to listOf("com.taobao.idlefish"),
    "携程" to listOf("ctrip.android.view"),
    "ctrip" to listOf("ctrip.android.view"),
    "wps" to listOf("cn.wps.moffice_eng"),
    "wpsoffice" to listOf("cn.wps.moffice_eng"),
    "telegram" to listOf("org.telegram.messenger"),
    "电报" to listOf("org.telegram.messenger"),
    "whatsapp" to listOf("com.whatsapp"),
    "gmail" to listOf("com.google.android.gm"),
    "youtube" to listOf("com.google.android.youtube"),
    "instagram" to listOf("com.instagram.android"),
    "facebook" to listOf("com.facebook.katana"),
    "twitter" to listOf("com.twitter.android"),
    "googlemaps" to listOf("com.google.android.apps.maps"),
    "谷歌地图" to listOf("com.google.android.apps.maps"),
    "playstore" to listOf("com.android.vending"),
    "谷歌商店" to listOf("com.android.vending"),
    "应用商店" to listOf("com.android.vending"),
)

internal fun normalizeAppName(raw: String): String =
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
                if (node.clickable) 0 else 1,
                if (node.enabled) 0 else 1,
                if (text.contains(normalizedQuery)) 0 else 1,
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
    "sleep", "锁屏", "息屏" -> 223
    "volume_up", "volumeup", "volup", "音量加", "加大音量", "增大音量" -> 24
    "volume_down", "volumedown", "voldown", "音量减", "减小音量", "降低音量" -> 25
    "volume_mute", "volumemute", "mute", "静音" -> 164
    "media_play_pause", "mediaplaypause", "play_pause", "播放暂停", "播放/暂停" -> 85
    "media_next", "medianext", "next_track", "下一首" -> 87
    "media_previous", "mediaprevious", "previous_track", "上一首" -> 88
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
    "sleep" to "锁屏",
    "volume_up" to "音量加",
    "volume_down" to "音量减",
    "volume_mute" to "静音",
    "media_play_pause" to "播放/暂停",
    "media_next" to "下一首",
    "media_previous" to "上一首",
)

private val CURRENT_APP_QUERY_KEYS = setOf(
    "当前应用", "当前app", "当前前台", "当前前台应用", "前台应用", "thisapp", "current", "currentapp",
    "foreground", "foregroundapp",
)

/**
 * Real operations on one running Nestbox guest, using the app's own root
 * shell bridge. Nothing here touches the host phone's UI or data.
 */
internal class VirtualPhone(
    context: Context,
    val containerId: String,
    private val confirmationGate: PhoneActionGate? = null,
    private val readyCheck: (() -> Unit)? = null,
    private val screenLoader: (() -> UiScreen)? = null,
    private val tapInput: ((Int, Int, Boolean) -> Unit)? = null,
    private val ocrLoader: (() -> OcrCapture?)? = null,
) {
    private val appContext = context.applicationContext
    private var thirdPartyLabelCache: List<InstalledAppLabels>? = null

    fun openApp(app: String): String {
        ensureReady()
        val query = singleLine(app)
        if (query.isEmpty()) return phoneJson(false, "缺少应用名称。")
        val packageName = resolveRequestedApp(query)
            ?: return phoneJson(
                false,
                "在虚拟手机里没有找到匹配「${compactLabel(query)}」的已安装应用。请确认它已经安装在这台虚拟手机里，或者直接使用应用包名（例如 com.android.settings）。",
            )
        val launch = if (packageName == SETTINGS_PACKAGE) {
            guest(listOf("/system/bin/sh", "-c", "am start -W -a android.settings.SETTINGS"), 20)
        } else {
            val component = resolveLauncherComponent(packageName)
                ?: return phoneJson(false, "应用 $packageName 没有可启动的界面。", {
                    put("app", packageName)
                })
            guest(listOf("/system/bin/sh", "-c", "am start -W -n \"\$1\"", "sh", component), 20)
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

    fun closeApp(app: String? = null): String {
        ensureReady()
        val query = app?.let(::singleLine).orEmpty()
        val closeCurrent = query.isEmpty() || normalizeAppName(query) in CURRENT_APP_QUERY_KEYS
        val before = foregroundApp()?.packageName
        val packageName = if (closeCurrent) {
            before ?: loadScreen().packageName
        } else {
            resolveRequestedApp(query)
                ?: return phoneJson(
                    false,
                    "在虚拟手机里没有找到匹配「${compactLabel(query)}」的已安装应用。",
                )
        }
        if (packageName.isBlank()) return phoneJson(false, "没有当前前台应用可以关闭。")
        if (isProtectedGuestPackage(packageName)) {
            return phoneJson(
                false,
                "「$packageName」是虚拟手机的系统组件或桌面，不能强制关闭。可以使用 press 的 home 或 back 返回。",
                { put("app", packageName) },
            )
        }
        val wasForeground = before == packageName
        val stopped = guest(
            listOf("/system/bin/sh", "-c", "am force-stop \"\$1\"", "sh", packageName),
            20,
        )
        if (commandFailed(stopped)) {
            return phoneJson(false, "关闭应用失败：${outputSummary(stopped.output)}", {
                put("app", packageName)
            })
        }
        if (wasForeground) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            var current = foregroundApp()
            while (current?.packageName == packageName && System.nanoTime() < deadline) {
                Thread.sleep(250)
                current = foregroundApp()
            }
            if (current?.packageName == packageName) {
                return phoneJson(false, "已发送关闭请求，但虚拟手机前台仍是 $packageName。", {
                    put("app", packageName)
                })
            }
        }
        Thread.sleep(200)
        val foreground = foregroundApp()
        val shown = if (!closeCurrent && query.isNotEmpty()) compactLabel(query) else packageName
        return phoneJson(true, "已关闭「$shown」。", {
            put("app", packageName)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    fun openSettings(section: String? = null): String {
        ensureReady()
        val query = section?.let(::singleLine).orEmpty()
        val action = settingsActionFor(query)
            ?: return phoneJson(
                false,
                "不认识的设置栏目「${compactLabel(query)}」。可以试 wifi、蓝牙、网络、声音、显示、通知、应用、存储、电池、位置、安全、隐私、无障碍、语言、日期和时间、关于手机、默认应用、主屏幕、流量、账户、VPN、投屏、打印、NFC、输入法、开发者选项。",
            )
        val launch = guest(
            listOf("/system/bin/sh", "-c", "am start -W -a \"\$1\"", "sh", action),
            20,
        )
        if (commandFailed(launch)) {
            return phoneJson(false, "打开设置栏目失败：${outputSummary(launch.output)}")
        }
        Thread.sleep(650)
        val foreground = waitForForegroundOrPrompt(SETTINGS_PACKAGE, 5_000)
        if (foreground != null && isPermissionPrompt(foreground)) {
            return phoneJson(
                true,
                "已请求打开设置栏目「${compactLabel(query)}」，但虚拟手机当前停在系统权限弹窗。",
                {
                    put("foreground", foreground.toString())
                    put("needs_user_action", "permission_prompt")
                },
            )
        }
        if (foreground?.packageName != SETTINGS_PACKAGE) {
            return phoneJson(
                false,
                "已发送打开设置栏目请求，但虚拟手机前台是 ${foreground?.toString() ?: "未知界面"}。",
                { if (foreground != null) put("foreground", foreground.toString()) },
            )
        }
        val label = if (query.isEmpty()) "设置" else compactLabel(query)
        return phoneJson(true, "已打开设置栏目「$label」。", {
            put("action", action)
            put("foreground", foreground.toString())
        })
    }

    /**
     * Reads the current guest screen. Accessibility remains the default; when
     * it has no text elements, when it fails, or when [visual] is requested,
     * a guest screenshot is recognized locally with ML Kit as a fallback.
     */
    fun readScreen(visual: Boolean = false): String {
        (readyCheck ?: { ensureReady() })()
        var screen: UiScreen? = null
        var loadError: String? = null
        if (screenLoader != null) {
            screen = screenLoader.invoke()
        } else {
            try {
                screen = loadScreen()
            } catch (e: PhoneToolException) {
                loadError = e.message
            }
        }
        val accessibilityElements = screen?.let { screenElements(it) }.orEmpty()
        val canUseOcr = screenLoader == null || ocrLoader != null
        val visualOcr = visual && canUseOcr
        val needsOcr = canUseOcr && (visual || accessibilityElements.isEmpty())
        val ocr = if (needsOcr) captureOcr() else null
        val ocrLines = ocr?.lines.orEmpty()
        val ocrElements = formatOcrElements(ocrLines)
        if (screen == null && !canUseOcr) {
            throw PhoneToolException(loadError ?: "无法读取虚拟手机当前界面。")
        }
        if (screen == null && ocrElements.isEmpty()) {
            throw PhoneToolException(
                (loadError ?: "无法读取虚拟手机当前界面。") +
                    "截图 OCR 也没有识别到文字（可能正在动画、黑屏或锁屏）。",
            )
        }

        val app = screen?.packageName?.takeIf { it.isNotBlank() }
            ?: foregroundApp()?.packageName.orEmpty()
        val width = screen?.width ?: ocr?.width ?: 0
        val height = screen?.height ?: ocr?.height ?: 0
        val usingOcrElements = accessibilityElements.isEmpty() && ocrElements.isNotEmpty()
        val primary = if (usingOcrElements) ocrElements else accessibilityElements
        val visualElements = if (
            visualOcr && accessibilityElements.isNotEmpty() && ocrElements.isNotEmpty()
        ) {
            ocrElements
        } else {
            emptyList()
        }

        val notes = ArrayList<String>()
        if (primary.size >= MAX_UI_ELEMENTS) notes += "可见元素较多，列表已截断。"
        if (ocrElements.isNotEmpty() && ocrLines.size > ocrElements.size) {
            notes += "OCR 文字较多，列表已截断。"
        }
        if (accessibilityElements.isEmpty() && ocrElements.isEmpty() && canUseOcr) {
            notes += "无障碍和截图 OCR 都没有识别到文字。"
        }
        if (visualOcr && ocrElements.isEmpty()) notes += "截图 OCR 没有识别到文字。"
        when {
            screen == null -> notes += "无障碍读取失败，以下内容来自截图 OCR。"
            usingOcrElements -> notes += "无障碍没有可用文字元素，以下内容来自截图 OCR。"
        }
        when {
            visualElements.isNotEmpty() ->
                notes += "visual_elements 是截图 OCR 文字，其余来自无障碍；可按坐标用 tap 点击。"
            usingOcrElements -> notes += "这些 OCR 元素可用 tap_text 查找，或用 tap 按坐标点击。"
        }

        val message = when {
            screen == null -> "无障碍读取失败，已通过截图 OCR 读取当前界面。"
            visualOcr -> "读取到当前虚拟手机界面（含截图 OCR）。"
            usingOcrElements -> "读取到当前虚拟手机界面（截图 OCR）。"
            else -> "读取到当前虚拟手机界面。"
        }
        return phoneJson(true, message, {
            if (app.isNotBlank()) put("app", app)
            if (width > 0 && height > 0) put("screen", "${width}x${height}")
            put("elements", JSONArray(primary))
            if (visualElements.isNotEmpty()) put("visual_elements", JSONArray(visualElements))
            if (ocr != null) put("ocr", true)
            if (usingOcrElements) put("elements_source", "ocr")
            if (visualElements.isNotEmpty()) put("elements_source", "accessibility")
            if (notes.isNotEmpty()) put("note", notes.joinToString(" "))
        })
    }

    fun tapText(text: String, longPress: Boolean = false): String {
        (readyCheck ?: { ensureReady() })()
        val query = singleLine(text)
        if (query.isEmpty()) return phoneJson(false, "缺少要点击的文字。")
        var screen: UiScreen? = null
        var screenError: PhoneToolException? = null
        if (screenLoader != null) {
            screen = screenLoader.invoke()
        } else {
            try {
                screen = loadScreen()
            } catch (e: PhoneToolException) {
                screenError = e
            }
        }
        var node = screen?.let { findTapNode(it, query) }
        var usedOcr = false
        var ocrCapture: OcrCapture? = null
        if (node == null && (screenLoader == null || ocrLoader != null)) {
            // WebViews, canvases and games often omit labels from the
            // accessibility tree, so look for the same text in screenshot OCR.
            ocrCapture = captureOcr()
            val capture = ocrCapture
            if (capture != null && capture.lines.isNotEmpty()) {
                val app = screen?.packageName?.takeIf { it.isNotBlank() }
                    ?: foregroundApp()?.packageName.orEmpty()
                val ocrUi = ocrScreen(capture.lines, app, capture.width, capture.height)
                val ocrNode = findTapNode(ocrUi, query)
                if (ocrNode != null) {
                    screen = ocrUi
                    node = ocrNode
                    usedOcr = true
                } else if (screen == null) {
                    screen = ocrUi
                }
            }
        }
        if (node == null) {
            if (screen == null) {
                throw screenError ?: PhoneToolException("无法读取虚拟手机当前界面。")
            }
            val missing = if (screenError != null) {
                "无障碍读取失败，截图 OCR 也没有找到文字「${compactLabel(query)}」。"
            } else {
                "没有找到文字「${compactLabel(query)}」。"
            }
            return phoneJson(false, missing, {
                put("visible", JSONArray(visibleLabels(screen)))
                if (ocrCapture?.lines?.isNotEmpty() == true) put("ocr", true)
            })
        }
        val targetScreen = screen ?: throw PhoneToolException("无法读取虚拟手机当前界面。")
        val risk = assessTapRisk(node.label, targetScreen)
        if (risk != null) {
            val denied = requireConfirmationOrDeny(
                riskConfirmationMessage(risk, targetScreen.packageName, label = node.label),
                risk.kind.code,
            )
            if (denied != null) return phoneJson(false, denied)
        }
        val result = if (tapInput != null) {
            try {
                tapInput(node.centerX, node.centerY, longPress)
                GuestShell.Result(0, "")
            } catch (e: Throwable) {
                GuestShell.Result(-1, e.message ?: "tap failed")
            }
        } else if (longPress) {
            inputLongPress(node.centerX, node.centerY)
        } else {
            inputTap(node.centerX, node.centerY)
        }
        if (commandFailed(result)) {
            return phoneJson(false, if (longPress) "长按失败：${outputSummary(result.output)}" else "点击失败：${outputSummary(result.output)}")
        }
        if (tapInput == null) Thread.sleep(700)
        val foreground = if (tapInput == null) foregroundApp() else null
        return phoneJson(true, if (longPress) "已长按「${compactLabel(node.label)}」。" else "已点击「${compactLabel(node.label)}」。", {
            put("text", compactLabel(node.label))
            put("x", node.centerX)
            put("y", node.centerY)
            if (longPress) put("long_press", true)
            if (foreground != null) put("foreground", foreground.toString())
            if (usedOcr) put("source", "ocr")
        })
    }

    fun tap(x: Int, y: Int, longPress: Boolean = false): String {
        ensureReady()
        val screen = loadScreen()
        if (x !in 0 until screen.width || y !in 0 until screen.height) {
            return phoneJson(false, "坐标 ($x, $y) 超出虚拟手机屏幕范围 ${screen.width}x${screen.height}。")
        }
        val risk = assessRawTapRisk(screen, x, y)
        if (risk != null) {
            val denied = requireConfirmationOrDeny(
                riskConfirmationMessage(risk, screen.packageName, label = risk.label, x = x, y = y),
                risk.kind.code,
            )
            if (denied != null) return phoneJson(false, denied)
        }
        val result = if (longPress) inputLongPress(x, y) else inputTap(x, y)
        if (commandFailed(result)) {
            return phoneJson(false, if (longPress) "长按失败：${outputSummary(result.output)}" else "点击失败：${outputSummary(result.output)}")
        }
        Thread.sleep(650)
        val foreground = foregroundApp()
        return phoneJson(true, if (longPress) "已长按屏幕坐标 ($x, $y)。" else "已点击屏幕坐标 ($x, $y)。", {
            put("x", x)
            put("y", y)
            if (longPress) put("long_press", true)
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

    /** Raw drag used only by recorded workflow steps; coordinates are already validated/scaled. */
    internal fun swipePath(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): String {
        (readyCheck ?: { ensureReady() })()
        val screen = if (screenLoader != null) screenLoader.invoke() else loadScreen()
        if (
            x1 !in 0 until screen.width || y1 !in 0 until screen.height ||
            x2 !in 0 until screen.width || y2 !in 0 until screen.height
        ) {
            return phoneJson(false, "滑动坐标超出虚拟手机屏幕范围 ${screen.width}x${screen.height}。")
        }
        val duration = durationMs.coerceIn(50, 5000)
        val result = guest(
            listOf("/system/bin/sh", "-c", "input swipe $x1 $y1 $x2 $y2 $duration"),
            15,
        )
        if (commandFailed(result)) {
            return phoneJson(false, "滑动失败：${outputSummary(result.output)}")
        }
        Thread.sleep(300)
        val foreground = foregroundApp()
        return phoneJson(true, "已在虚拟手机上滑动。", {
            put("x1", x1)
            put("y1", y1)
            put("x2", x2)
            put("y2", y2)
            put("duration_ms", duration)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    /** Current guest display size without running OCR; used to scale recorded coordinates. */
    internal fun currentScreenSize(): Pair<Int, Int>? {
        if (screenLoader == null) physicalScreenSize()?.let { return it }
        return try {
            val screen = if (screenLoader != null) screenLoader.invoke() else loadScreen()
            screen.width to screen.height
        } catch (_: Throwable) {
            null
        }
    }

    fun inputText(text: String, append: Boolean = false): String {
        ensureReady()
        val normalizedText = text.replace("\r\n", "\n").replace('\r', '\n')
        if (normalizedText.isEmpty()) return phoneJson(false, "缺少要输入的文本。")
        if (normalizedText.length > MAX_INPUT_TEXT_CHARS) {
            return phoneJson(false, "一次最多输入 $MAX_INPUT_TEXT_CHARS 个字符；较长的内容可以分多次输入。")
        }
        if (normalizedText.any { it.isISOControl() && it != '\n' }) {
            return phoneJson(false, "除换行外，其他控制字符暂不支持。")
        }
        val screen = loadScreen()
        val focusedInput = screen.nodes.firstOrNull { it.editable && it.focused }
        if (focusedInput == null) {
            return phoneJson(false, "没有检测到已聚焦的输入框。请先用 tap_text 点击要输入的输入框，再调用 input_text。", {
                put("visible", JSONArray(visibleLabels(screen)))
            })
        }
        val replace = !append && focusedInput.text.isNotEmpty()
        val printableAscii = normalizedText.length <= 120 && normalizedText.all { it.code in 0x20..0x7E }
        val failure = if (printableAscii) {
            if (replace && !selectAllFocusedText()) {
                "无法选中输入框里原有的文字，未输入新内容。可以先点击输入框，或改用 append=true 追加。"
            } else {
                if (replace) Thread.sleep(80)
                val result = guest(
                    listOf("/system/bin/sh", "-c", "input text \"\$1\"", "sh", normalizedText),
                    15,
                )
                when {
                    commandFailed(result) -> "输入失败：${outputSummary(result.output)}"
                    replace -> verifyReplacedText(normalizedText, focusedInput.text, focusedInput.password)
                    else -> null
                }
            }
        } else {
            pasteText(normalizedText, focusedInput, replace)
        }
        if (failure != null) return phoneJson(false, failure)
        Thread.sleep(350)
        val foreground = foregroundApp()
        return phoneJson(true, if (replace) "已替换输入框内容。" else "已输入文本。", {
            put("characters", normalizedText.length)
            if (replace) put("replaced", true)
            if (foreground != null) put("foreground", foreground.toString())
        })
    }

    private fun pasteText(text: String, focusedInput: UiNode, replace: Boolean): String? {
        val guestDir = Vm.containerDir(appContext, containerId)
        val clip = runHostGuestTool(
            listOf("clip", guestDir.absolutePath, "set", text),
            8,
        )
        if (clip.exitCode != 0) {
            return "无法把文字送到虚拟手机剪贴板：${outputSummary(clip.output)}"
        }
        Thread.sleep(150)
        val before = focusedInput.text
        if (replace && !selectAllFocusedText()) {
            return "无法选中输入框里原有的文字，未输入新内容。可以先点击输入框，或改用 append=true 追加。"
        }
        if (replace) Thread.sleep(80)
        if (
            tryPastedText(
                target = text,
                before = before,
                masked = focusedInput.password,
                replace = replace,
                command = listOf(
                    "/system/bin/sh",
                    "-c",
                    "input keycombination KEYCODE_CTRL_LEFT KEYCODE_V",
                ),
            )
        ) {
            return null
        }
        if (replace) {
            if (!selectAllFocusedText()) {
                return "无法重新选中输入框内容，未确认粘贴替换成功。请先点击输入框再试。"
            }
            Thread.sleep(80)
        }
        if (
            tryPastedText(
                target = text,
                before = before,
                masked = focusedInput.password,
                replace = replace,
                command = listOf("/system/bin/sh", "-c", "input keyevent KEYCODE_PASTE"),
            )
        ) {
            return null
        }
        return if (replace) {
            "文字已经送到剪贴板，但虚拟手机没有确认替换原内容。请检查输入框是否仍聚焦，或改用 append=true 追加。"
        } else {
            "文字已经送到剪贴板，但虚拟手机没有确认粘贴成功。请检查输入框是否仍聚焦，或在虚拟机里手动粘贴。"
        }
    }

    private fun tryPastedText(
        target: String,
        before: String,
        masked: Boolean,
        replace: Boolean,
        command: List<String>,
    ): Boolean {
        val result = guest(command, 15)
        val output = result.output
        if (commandFailed(result) || output.contains("Unknown command", ignoreCase = true)) return false
        if (masked) return true
        Thread.sleep(250)
        val normalizedBefore = singleLine(before)
        val normalizedTarget = singleLine(target)
        repeat(3) {
            val after = try {
                loadScreen().nodes.firstOrNull { it.editable && it.focused }?.text
            } catch (_: Throwable) {
                null
            }
            if (after != null) {
                val normalizedAfter = singleLine(after)
                if (
                    if (replace) {
                        replacementConfirmed(normalizedAfter, normalizedBefore, normalizedTarget)
                    } else {
                        normalizedAfter.contains(normalizedTarget) ||
                            (normalizedAfter.isNotEmpty() && normalizedAfter != normalizedBefore)
                    }
                ) {
                    return true
                }
            }
            Thread.sleep(200)
        }
        return false
    }

    private fun selectAllFocusedText(): Boolean {
        val result = guest(
            listOf(
                "/system/bin/sh",
                "-c",
                "input keycombination KEYCODE_CTRL_LEFT KEYCODE_A",
            ),
            15,
        )
        return !commandFailed(result)
    }

    private fun verifyReplacedText(target: String, before: String, masked: Boolean): String? {
        if (masked) return null
        var last = ""
        repeat(3) {
            Thread.sleep(200)
            val after = try {
                loadScreen().nodes.firstOrNull { it.editable && it.focused }?.text
            } catch (_: Throwable) {
                null
            }
            if (after != null) {
                last = singleLine(after)
                if (replacementConfirmed(last, before, target)) return null
            }
        }
        return "已发送文字，但输入框没有确认替换成「${compactLabel(target)}」；" +
            "当前内容为「${compactLabel(last).ifEmpty { "空" }}」。请先点击输入框再试，或改用 append=true 追加。"
    }

    private fun replacementConfirmed(afterRaw: String, beforeRaw: String, targetRaw: String): Boolean {
        val after = singleLine(afterRaw)
        val before = singleLine(beforeRaw)
        val target = singleLine(targetRaw)
        if (after == target) return true
        if (!after.contains(target)) return false
        if (before.isNotEmpty() && after.contains(before) && !target.contains(before)) return false
        return true
    }

    private fun runHostGuestTool(args: List<String>, timeoutSeconds: Long): GuestShell.Result {
        val out = File.createTempFile("guest-tool-", ".out", appContext.cacheDir)
        return try {
            val process = GuestShell.builder(appContext, args)
                .redirectErrorStream(true)
                .redirectOutput(out)
                .start()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                GuestShell.Result(-1, "(timed out after $timeoutSeconds s)")
            } else {
                GuestShell.Result(process.exitValue(), out.readText())
            }
        } catch (t: Throwable) {
            GuestShell.Result(-1, t.message ?: t.javaClass.simpleName)
        } finally {
            out.delete()
        }
    }

    fun press(key: String): String {
        ensureReady()
        val normalized = key.trim().lowercase(Locale.ROOT)
        val code = keyCodeFor(normalized)
            ?: return phoneJson(false, "不支持的按键「${compactLabel(key)}」。支持 back、home、recents、enter、delete、wake、sleep、volume_up、volume_down、volume_mute、media_play_pause、media_next、media_previous。")
        if (code == 24) return adjustMediaVolume(up = true)
        if (code == 25) return adjustMediaVolume(up = false)
        if (normalized == "enter") {
            val screen = loadScreen()
            val risk = assessPageRisk(screen)
            if (risk != null) {
                val denied = requireConfirmationOrDeny(
                    riskConfirmationMessage(risk, screen.packageName, enter = true),
                    risk.kind.code,
                )
                if (denied != null) return phoneJson(false, denied)
            }
        }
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

    /**
     * The guest's volume-up key sometimes needs a second press before the
     * level changes. Use the media stream directly so "turn it up" is reliable
     * and report the resulting index.
     */
    private fun adjustMediaVolume(up: Boolean): String {
        val get = guest(
            listOf("/system/bin/sh", "-c", "cmd media_session volume --stream 3 --get 2>&1"),
            15,
        )
        val match = MEDIA_VOLUME.find(get.output)
        if (commandFailed(get) || match == null) {
            val fallbackCode = if (up) 24 else 25
            val result = guest(listOf("/system/bin/sh", "-c", "input keyevent $fallbackCode"), 15)
            if (commandFailed(result)) {
                return phoneJson(false, "调整媒体音量失败：${outputSummary(result.output)}")
            }
            Thread.sleep(350)
            val foreground = foregroundApp()
            return phoneJson(true, "已发送「${if (up) "音量加" else "音量减"}」按键。", {
                put("key", if (up) "volume_up" else "volume_down")
                if (foreground != null) put("foreground", foreground.toString())
            })
        }
        val current = match.groupValues[1].toInt()
        val max = match.groupValues[2].toInt()
        val target = (current + if (up) 1 else -1).coerceIn(0, max)
        val set = guest(
            listOf(
                "/system/bin/sh",
                "-c",
                "cmd media_session volume --stream 3 --set $target --show 2>&1",
            ),
            15,
        )
        if (commandFailed(set)) return phoneJson(false, "调整媒体音量失败：${outputSummary(set.output)}")
        Thread.sleep(450)
        val foreground = foregroundApp()
        val message = if (target == current) {
            "媒体音量已是${if (up) "最大" else "最小"}（$current/$max）。"
        } else {
            "已把媒体音量调到 $target/$max。"
        }
        return phoneJson(true, message, {
            put("key", if (up) "volume_up" else "volume_down")
            put("volume", target)
            put("max_volume", max)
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

    private fun requireConfirmationOrDeny(message: String, riskCode: String): String? {
        val gate = confirmationGate
            ?: return "这一步需要用户确认，但当前没有确认通道，所以没有执行。请告诉用户操作未执行。"
        if (gate.requestConfirmation(message, risk = riskCode)) return null
        return "用户没有确认这次操作，因此没有执行。不要重试，也不要改用坐标、脚本或其他方式绕过；请直接告诉用户操作已取消。"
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
        // The stock `uiautomator dump` command waits up to ten seconds for the
        // UI to become idle and then gives up on apps with continuous
        // animations (NetEase Cloud Music, for example). That also blocked
        // every tap/input that depends on this tree. The bundled helper reads
        // the active accessibility root directly, without the idle wait.
        val fastDetail: String
        if (ensureUiDumpHelper()) {
            val (screen, detail) = runScreenDump(
                command = "rm -f /data/local/tmp/nestpilot-ui.xml /data/local/tmp/nestpilot-ui-dump.log; " +
                "CLASSPATH=/system/framework/android.test.base.jar:/system/framework/android.test.runner.jar:" +
                "/system/framework/android.test.mock.jar:/system/framework/uiautomator.jar:" +
                "/data/local/tmp/nestpilot-uiautomator.jar " +
                "/system/bin/app_process /system/bin com.android.commands.uiautomator.Launcher runtest " +
                "-e class org.nestbox.app.pilot.NestPilotUiDumpTest " +
                "-e output nestpilot-ui.xml " +
                "-e jars /data/local/tmp/nestpilot-uiautomator.jar " +
                ">/data/local/tmp/nestpilot-ui-dump.log 2>&1; " +
                "if [ -s /data/local/tmp/nestpilot-ui.xml ]; then cat /data/local/tmp/nestpilot-ui.xml; " +
                "else tail -n 12 /data/local/tmp/nestpilot-ui-dump.log 2>/dev/null; fi",
                timeoutSeconds = 25,
                failurePrefix = "快速读取失败",
            )
            if (screen != null) return screen
            fastDetail = detail
        } else {
            fastDetail = "快速读取组件不可用"
        }
        val (stock, stockDetail) = runScreenDump(
            command = "rm -f /data/local/tmp/nestpilot-ui.xml; " +
                "uiautomator dump --compressed /data/local/tmp/nestpilot-ui.xml " +
                ">/data/local/tmp/nestpilot-ui-stock.log 2>&1; " +
                "if [ -s /data/local/tmp/nestpilot-ui.xml ]; then cat /data/local/tmp/nestpilot-ui.xml; " +
                "else tail -n 6 /data/local/tmp/nestpilot-ui-stock.log 2>/dev/null; fi",
            timeoutSeconds = 25,
            failurePrefix = "系统读取失败",
        )
        if (stock != null) return stock
        val detail = listOf(fastDetail, stockDetail).filter { it.isNotBlank() }.joinToString("；")
        throw PhoneToolException("无法读取虚拟手机当前界面（可能正在动画、黑屏或锁屏）。${detail.ifEmpty { "没有返回错误信息。" }}")
    }

    /**
     * Captures the guest display with its own `screencap` and recognizes text
     * locally. The PNG lives under the shared container root only while OCR
     * runs and is always removed. Returns null when capture or OCR has no
     * usable text; the caller keeps the accessibility error then.
     */
    private fun captureOcr(): OcrCapture? {
        if (ocrLoader != null) {
            return try {
                ocrLoader.invoke()
            } catch (t: Throwable) {
                Log.w(OCR_LOG_TAG, "OCR loader failed: ${t.javaClass.simpleName}: ${t.message}")
                null
            }
        }
        if (screenLoader != null) return null
        val name = ".nestpilot-ocr-${System.nanoTime()}.png"
        val guestPath = "/data/local/tmp/$name"
        val hostFile = File(Vm.containerDir(appContext, containerId), "root/data/local/tmp/$name")
        return try {
            hostFile.delete()
            val result = guest(
                listOf("/system/bin/screencap", "-p", guestPath),
                OCR_SCREENSHOT_TIMEOUT_SECONDS,
            )
            if (commandFailed(result) || !hostFile.isFile || hostFile.length() == 0L) {
                Log.w(OCR_LOG_TAG, "screencap failed: ${outputSummary(result.output)}")
                null
            } else {
                val bitmap = BitmapFactory.decodeFile(hostFile.path)
                if (bitmap == null) {
                    Log.w(OCR_LOG_TAG, "screencap could not be decoded (${hostFile.length()} bytes)")
                    null
                } else {
                    try {
                        OcrCapture(ScreenOcr.recognize(bitmap), bitmap.width, bitmap.height)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(OCR_LOG_TAG, "Screen OCR failed: ${t.javaClass.simpleName}: ${t.message}")
            null
        } finally {
            hostFile.delete()
        }
    }

    private fun runScreenDump(
        command: String,
        timeoutSeconds: Long,
        failurePrefix: String,
    ): Pair<UiScreen?, String> {
        val result = guest(listOf("/system/bin/sh", "-c", command), timeoutSeconds)
        val start = result.output.indexOf("<hierarchy")
        if (start >= 0) {
            parseUiScreen(result.output.substring(start))?.let {
                return withPhysicalDisplaySize(it) to ""
            }
            return null to "$failurePrefix：界面层级为空"
        }
        return null to "$failurePrefix：${outputSummary(result.output)}"
    }

    private fun physicalScreenSize(): Pair<Int, Int>? {
        val configured = Library.screen(Vm.containerDir(appContext, containerId))
        if (!configured.isValid) return null
        val rotation = runCatching {
            GuestFiles.rotationFile(appContext, containerId).readText().trim().toInt()
        }.getOrDefault(0).coerceIn(0, 3)
        return orientedScreenSize(configured.width, configured.height, rotation)
    }

    private fun withPhysicalDisplaySize(screen: UiScreen): UiScreen {
        val (width, height) = physicalScreenSize() ?: return screen
        return screenWithPhysicalDisplaySize(screen, width, height)
    }

    /**
     * The helper is a tiny dex jar run with the guest's UiAutomator test
     * runner via app_process. The container root is shared with the guest
     * filesystem, so the asset can be copied directly into the guest's
     * /data/local/tmp. It is re-copied when the bundled asset changes.
     */
    private fun ensureUiDumpHelper(): Boolean {
        return try {
            val bytes = appContext.assets.open("uiautomator/nestpilot-uiautomator.jar").use { it.readBytes() }
            val helper = File(Vm.containerDir(appContext, containerId), "root/data/local/tmp/nestpilot-uiautomator.jar")
            if (!helper.isFile || !helper.readBytes().contentEquals(bytes)) {
                helper.parentFile?.mkdirs()
                helper.writeBytes(bytes)
            }
            true
        } catch (_: Throwable) {
            false
        }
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

    private fun resolveRequestedApp(query: String): String? {
        val installed = installedPackages()
        return resolveInstalledApp(query, installed)
            ?: (if (!PACKAGE_NAME.matches(query)) resolveThirdPartyApp(query) else null)
    }

    private fun resolveThirdPartyApp(query: String): String? {
        val catalog = thirdPartyLabelCache ?: loadThirdPartyAppLabels().also { thirdPartyLabelCache = it }
        return matchInstalledAppLabel(query, catalog)
    }

    private fun loadThirdPartyAppLabels(): List<InstalledAppLabels> {
        val result = guest(listOf("/system/bin/sh", "-c", "pm list packages -f -3"), 15)
        val root = File(Vm.containerDir(appContext, containerId), "root")
        return parsePackagePathLines(result.output).mapNotNull { (packageName, guestPath) ->
            val hostApk = File(root, guestPath.removePrefix("/"))
            if (!hostApk.isFile) return@mapNotNull null
            val labels = appLabelsFromArchive(appContext, hostApk)
            if (labels.isEmpty()) null else InstalledAppLabels(packageName, labels)
        }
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

    private fun resolveLauncherComponent(packageName: String): String? {
        val result = guest(
            listOf(
                "/system/bin/sh",
                "-c",
                "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \"\$1\"",
                "sh",
                packageName,
            ),
            15,
        )
        return parseLauncherComponent(result.output)
    }

    private fun inputTap(x: Int, y: Int): GuestShell.Result =
        guest(listOf("/system/bin/sh", "-c", "input tap $x $y"), 15)

    private fun inputLongPress(x: Int, y: Int): GuestShell.Result =
        guest(listOf("/system/bin/sh", "-c", "input swipe $x $y $x $y 800"), 15)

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
