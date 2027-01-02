// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONArray
import org.json.JSONObject

/** One phone action, kept with the assistant reply so it can be reviewed later. */
data class PhoneActionLogEntry(
    val index: Int = 0,
    val tool: String,
    val label: String = "",
    val arguments: String = "",
    val ok: Boolean,
    val outcome: String = "",
    val verified: Boolean? = null,
    val screenChanged: Boolean? = null,
    val beforeScreen: String? = null,
    val afterScreen: String? = null,
)

/** Thread-safe, bounded in-memory journal for one assistant reply. */
internal class PhoneActionJournal(
    private val onEntry: (PhoneActionLogEntry) -> Unit = {},
) {
    private val entries = ArrayList<PhoneActionLogEntry>()
    private var nextIndex = 1

    @Synchronized
    fun record(entry: PhoneActionLogEntry): PhoneActionLogEntry {
        val stored = entry.copy(index = nextIndex++)
        entries += stored
        if (entries.size > MAX_ENTRIES) entries.removeAt(0)
        onEntry(stored)
        return stored
    }

    @Synchronized
    fun snapshot(): List<PhoneActionLogEntry> = entries.toList()

    companion object {
        const val MAX_ENTRIES = 60
    }
}

/** The deterministic task guard stopped a likely loop or a run of ineffective actions. */
internal class PhoneTaskGuardException(message: String) : Exception(message)

/**
 * Wraps phone tool execution with verification and loop protection:
 *  - Repeated identical calls are capped; the next call is refused rather than run forever.
 *  - A UI-changing tool must change a captured screen signature. Three successful actions with
 *    no visible change pause the task.
 *  - Three failed attempts of the same call pause the task.
 *  - Every action records what happened and, when observable, short before/after screen previews.
 *
 * It never changes the user's phone directly; the action lambda does that. The screen probe is
 * best-effort, so an unreadable screen never creates a false success or a false loop verdict.
 */
internal class PhoneTaskGuard(
    private val reporter: PhoneTaskReporter? = null,
    private val journal: PhoneActionJournal = PhoneActionJournal(),
    /** Returns the JSON from [VirtualPhone.readScreen], or null when the screen cannot be read. */
    private val screenProbe: (() -> String?)? = null,
    private val repeatLimit: Int = 4,
    private val unchangedLimit: Int = 3,
    private val failureLimit: Int = 3,
) {
    private data class ScreenState(val signature: String, val preview: String)

    private val callCounts = HashMap<String, Int>()
    private val failureCounts = HashMap<String, Int>()
    private var cachedScreen: ScreenState? = null
    private var unchangedStreak = 0

    fun execute(name: String, argumentsJson: String?, action: () -> String): String {
        val args = normalizedArgs(argumentsJson)
        val key = name + "\u0000" + args
        val trackRepeat = name in REPEAT_TRACKED
        val attempts = if (trackRepeat) {
            ((callCounts[key] ?: 0) + 1).also { callCounts[key] = it }
        } else {
            0
        }
        if (attempts > repeatLimit) {
            val label = actionLabel(name, args)
            journal.record(
                PhoneActionLogEntry(
                    tool = name,
                    label = label,
                    arguments = argumentSummary(name, args),
                    ok = false,
                    outcome = REPEAT_OUTCOME,
                ),
            )
            throw PhoneTaskGuardException(REPEAT_PAUSED)
        }

        val mutating = expectsScreenChange(name, args)
        val before = if (mutating) cachedScreen ?: probe() else null
        val rawResult = action()
        val resultObj = runCatching { JSONObject(rawResult) }.getOrNull()
        val ok = resultObj?.optBoolean("ok", true) ?: true
        var result = rawResult
        var verified: Boolean? = null
        var changed: Boolean? = null
        var after: ScreenState? = null

        if (name == "read_screen") {
            after = parseScreen(rawResult)
            if (after != null) cachedScreen = after
            verified = ok
        } else if (mutating) {
            if (ok) {
                after = probe()
                if (after != null) cachedScreen = after
                if (before != null && after != null) {
                    changed = before.signature != after.signature
                    verified = changed
                    if (resultObj != null) {
                        resultObj.put("verified", changed)
                        resultObj.put("screen_changed", changed)
                        if (!changed) {
                            resultObj.put("note", SCREEN_UNCHANGED_NOTE)
                        }
                        result = resultObj.toString()
                    }
                }
            }
        } else if (ok) {
            // Built-in tools such as open_app/input_text already verify their own result.
            verified = true
        }

        val successFlag = resultObj?.optBoolean("ok", true) ?: true
        val outcome = ((if (successFlag) "message" else "error").let { keyName ->
            resultObj?.optString(keyName).orEmpty()
        }).ifBlank { if (successFlag) "完成" else "失败" }
        val label = actionLabel(name, args)
        if (!successFlag) {
            val failures = (failureCounts[key] ?: 0) + 1
            failureCounts[key] = failures
            unchangedStreak = 0
            if (failures >= failureLimit) {
                journal.record(
                    PhoneActionLogEntry(
                        tool = name,
                        label = label,
                        arguments = argumentSummary(name, args),
                        ok = false,
                        outcome = outcome.take(OUTCOME_LIMIT),
                        verified = false,
                        screenChanged = changed,
                        beforeScreen = before?.preview,
                        afterScreen = after?.preview,
                    ),
                )
                throw PhoneTaskGuardException(FAILURE_PAUSED)
            }
        } else {
            failureCounts.remove(key)
            if (mutating) {
                if (changed == false) {
                    unchangedStreak++
                    if (unchangedStreak >= unchangedLimit) {
                        journal.record(
                            PhoneActionLogEntry(
                                tool = name,
                                label = label,
                                arguments = argumentSummary(name, args),
                                ok = true,
                                outcome = outcome.take(OUTCOME_LIMIT),
                                verified = false,
                                screenChanged = false,
                                beforeScreen = before?.preview,
                                afterScreen = after?.preview,
                            ),
                        )
                        throw PhoneTaskGuardException(UNCHANGED_PAUSED)
                    }
                } else if (changed == true) {
                    unchangedStreak = 0
                } else {
                    unchangedStreak = 0
                }
            }
        }

        journal.record(
            PhoneActionLogEntry(
                tool = name,
                label = label,
                arguments = argumentSummary(name, args),
                ok = successFlag,
                outcome = outcome.take(OUTCOME_LIMIT),
                verified = verified,
                screenChanged = changed,
                beforeScreen = before?.preview,
                afterScreen = after?.preview,
            ),
        )
        return result
    }

    private fun probe(): ScreenState? {
        val raw = try {
            screenProbe?.invoke()
        } catch (_: Throwable) {
            null
        }
        return parseScreen(raw)
    }

    private fun parseScreen(raw: String?): ScreenState? {
        if (raw.isNullOrBlank()) return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (!obj.optBoolean("ok", true)) return null
        val elements = obj.optJSONArray("elements")
        val visual = obj.optJSONArray("visual_elements")
        val sources = listOfNotNull(elements, visual)
        if (sources.all { it.length() == 0 }) return null
        val app = obj.optString("app").ifBlank { "unknown" }
        val previews = ArrayList<String>()
        for (source in sources) {
            for (i in 0 until source.length()) {
                if (previews.size >= 5) break
                val rawElement = source.optString(i).trim()
                if (rawElement.isEmpty()) continue
                val visible = rawElement.replace(COORDINATES, "").trim()
                if (visible.isNotEmpty()) previews += visible
            }
        }
        val signature = buildString {
            append(app).append('|')
            if (elements != null) append(elements.toString())
            if (visual != null) append('|').append(visual.toString())
        }
        return ScreenState(
            signature = signature,
            preview = (app + "：" + previews.joinToString(" | ")).take(220),
        )
    }

    private fun actionLabel(name: String, args: String): String {
        reporter?.snapshot()?.action?.takeIf { it.isNotBlank() }?.let { return it }
        val obj = runCatching { JSONObject(args) }.getOrNull()
        return when (name) {
            "open_app" -> "打开应用 ${cleanLabel(obj?.optString("app").orEmpty())}"
            "close_app" -> "关闭应用"
            "read_screen" -> if (obj?.optBoolean("visual") == true) "读取屏幕（含截图 OCR）" else "读取屏幕"
            "tap_text" -> "点击「${cleanLabel(obj?.optString("text").orEmpty())}」"
            "tap" -> "点击屏幕 (${obj?.optInt("x") ?: 0}, ${obj?.optInt("y") ?: 0})"
            "swipe" -> "滑动屏幕"
            "input_text" -> "输入文字"
            "press" -> "按键 ${obj?.optString("key").orEmpty()}"
            "open_settings" -> "打开设置${obj?.optString("section").orEmpty().takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()}"
            else -> name
        }
    }

    private fun cleanLabel(raw: String): String = compactLabel(raw).take(32)

    private fun argumentSummary(name: String, args: String): String {
        val obj = runCatching { JSONObject(args) }.getOrNull() ?: return ""
        return when (name) {
            "open_app" -> "app=${obj.optString("app")}"
            "close_app" -> "app=${obj.optString("app")}"
            "tap_text" -> "text=${obj.optString("text")}${if (obj.optBoolean("long_press")) " long_press=true" else ""}"
            "tap" -> "x=${obj.optInt("x")}, y=${obj.optInt("y")}${if (obj.optBoolean("long_press")) " long_press=true" else ""}"
            "swipe" -> "direction=${obj.optString("direction")}"
            "press" -> "key=${obj.optString("key")}"
            "input_text" -> {
                val text = obj.optString("text")
                val append = if (obj.optBoolean("append")) " append=true" else ""
                "text=•••• (${text.length} chars)$append"
            }
            "open_settings" -> "section=${obj.optString("section")}"
            "read_screen" -> if (obj.optBoolean("visual")) "visual=true" else ""
            else -> args
        }.take(ARGUMENT_LIMIT)
    }

    private fun normalizedArgs(argumentsJson: String?): String {
        if (argumentsJson.isNullOrBlank()) return "{}"
        return runCatching { JSONObject(argumentsJson).toString() }.getOrDefault(argumentsJson.trim())
    }

    private fun expectsScreenChange(name: String, args: String): Boolean = when (name) {
        "open_app", "close_app", "open_settings", "tap_text", "tap", "swipe", "input_text" -> true
        "press" -> {
            val key = runCatching { JSONObject(args).optString("key") }.getOrDefault("")
            key !in setOf("volume_up", "volume_down", "volume_mute", "media_play_pause", "media_next", "media_previous")
        }
        else -> false
    }

    companion object {
        const val REPEAT_PAUSED = "检测到重复操作，任务已暂停。请查看当前界面后发送“继续”。"
        const val UNCHANGED_PAUSED = "检测到操作后界面没有变化，任务已暂停。请查看当前界面后发送“继续”。"
        const val FAILURE_PAUSED = "连续多次操作失败，任务已暂停。请查看当前界面后发送“继续”。"
        const val REPEAT_OUTCOME = "同一操作重复次数过多，未执行"
        const val SCREEN_UNCHANGED_NOTE =
            "操作命令已执行，但读取到的虚拟手机界面没有变化。可能没有点中有效控件或页面没有响应；请先 read_screen 确认，不要假定操作成功。"
        private const val OUTCOME_LIMIT = 500
        private const val ARGUMENT_LIMIT = 240
        private val COORDINATES = Regex("\\s*@\\(.*$")
        private val REPEAT_TRACKED = setOf(
            "open_app", "close_app", "tap_text", "tap", "input_text", "open_settings",
        )
    }
}
