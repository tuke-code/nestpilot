// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One deterministic phone action in a recorded workflow. */
data class WorkflowStep(
    val tool: String,
    /** JSON object text. Stored as a string so the codec and tests stay independent of org.json objects. */
    val arguments: String,
    val waitBeforeMs: Long = 0L,
)

/**
 * A reusable action sequence. Manual recordings use [source] = [SOURCE_MANUAL]
 * and contain screen gestures and keys; semantic agent recordings can use the
 * same phone tool names and the normal `tap_text`/`input_text` steps.
 */
data class TaskWorkflow(
    val id: String,
    val name: String,
    val steps: List<WorkflowStep>,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val source: String = SOURCE_MANUAL,
    val recordedWidth: Int = 0,
    val recordedHeight: Int = 0,
    val startsFromHome: Boolean = false,
    val description: String = "",
) {
    companion object {
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_AGENT = "agent"
    }
}

/** JSON codec and validation for workflows, testable without Android. */
internal object WorkflowCodec {
    const val VERSION = 1
    const val MAX_WORKFLOWS = 30
    const val MAX_NAME = 60
    const val MAX_STEPS = 80
    const val MAX_WAIT_MS = 15_000L
    const val MAX_ARGUMENTS_CHARS = 12_000
    const val MAX_DESCRIPTION_CHARS = 240

    /** Phone tools that may appear in a workflow; `swipe_gesture` is the recorder's raw drag. */
    val SUPPORTED_TOOLS = setOf(
        "open_app",
        "close_app",
        "tap_text",
        "tap",
        "swipe",
        "swipe_gesture",
        "input_text",
        "press",
        "open_settings",
    )

    private val SPACES = Regex("\\s+")

    fun normalizeName(raw: String): String = SPACES.replace(raw.trim(), " ").take(MAX_NAME)

    fun validStep(step: WorkflowStep): Boolean {
        if (step.tool !in SUPPORTED_TOOLS) return false
        if (step.waitBeforeMs !in 0L..MAX_WAIT_MS) return false
        if (step.arguments.length > MAX_ARGUMENTS_CHARS) return false
        return runCatching { JSONObject(step.arguments) }.isSuccess
    }

    fun encode(workflows: List<TaskWorkflow>): String {
        val array = JSONArray()
        workflows.take(MAX_WORKFLOWS).forEach { workflow ->
            val name = normalizeName(workflow.name)
            val steps = workflow.steps
                .filter(::validStep)
                .take(MAX_STEPS)
                .map { step ->
                    JSONObject()
                        .put("tool", step.tool)
                        .put("arguments", step.arguments)
                        .put("waitBeforeMs", step.waitBeforeMs)
                }
            if (name.isEmpty() || steps.isEmpty()) return@forEach
            array.put(
                JSONObject()
                    .put("id", workflow.id)
                    .put("name", name)
                    .put("description", workflow.description.take(MAX_DESCRIPTION_CHARS))
                    .put("steps", JSONArray(steps))
                    .put("createdAt", workflow.createdAt)
                    .put("updatedAt", workflow.updatedAt)
                    .put("source", workflow.source)
                    .put("recordedWidth", workflow.recordedWidth.coerceAtLeast(0))
                    .put("recordedHeight", workflow.recordedHeight.coerceAtLeast(0))
                    .put("startsFromHome", workflow.startsFromHome),
            )
        }
        return JSONObject().put("version", VERSION).put("workflows", array).toString()
    }

    fun decode(raw: String?): List<TaskWorkflow> {
        if (raw.isNullOrBlank()) return emptyList()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        if (root.optInt("version", -1) != VERSION) return emptyList()
        val array = root.optJSONArray("workflows") ?: return emptyList()
        val result = ArrayList<TaskWorkflow>()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim().take(120)
            val name = normalizeName(obj.optString("name"))
            if (id.isEmpty() || name.isEmpty() || !seen.add(id)) continue
            val rawSteps = obj.optJSONArray("steps") ?: continue
            val steps = ArrayList<WorkflowStep>()
            for (j in 0 until rawSteps.length()) {
                if (steps.size >= MAX_STEPS) break
                val rawStep = rawSteps.optJSONObject(j) ?: continue
                val step = WorkflowStep(
                    tool = rawStep.optString("tool"),
                    arguments = rawStep.optString("arguments"),
                    waitBeforeMs = rawStep.optLong("waitBeforeMs", 0L).coerceIn(0L, MAX_WAIT_MS),
                )
                if (validStep(step)) steps += step
            }
            if (steps.isEmpty()) continue
            val createdAt = obj.optLong("createdAt", 0L).coerceAtLeast(0L)
            val updatedAt = obj.optLong("updatedAt", 0L).takeIf { it > 0L } ?: createdAt
            val source = when (val rawSource = obj.optString("source")) {
                TaskWorkflow.SOURCE_AGENT -> rawSource
                else -> TaskWorkflow.SOURCE_MANUAL
            }
            result += TaskWorkflow(
                id = id,
                name = name,
                steps = steps,
                createdAt = createdAt,
                updatedAt = updatedAt,
                source = source,
                recordedWidth = obj.optInt("recordedWidth", 0).coerceAtLeast(0),
                recordedHeight = obj.optInt("recordedHeight", 0).coerceAtLeast(0),
                startsFromHome = obj.optBoolean("startsFromHome", false),
                description = obj.optString("description").take(MAX_DESCRIPTION_CHARS),
            )
        }
        return result.sortedByDescending { it.updatedAt }.take(MAX_WORKFLOWS)
    }

    /** Scale a recorded screen coordinate to the target guest size, or keep it when unusable. */
    fun scaleCoordinate(value: Int, from: Int, to: Int): Int {
        if (from <= 0 || to <= 0 || from == to) return value
        val scaled = ((value.toLong() * to + from / 2L) / from).toInt()
        return scaled.coerceIn(0, (to - 1).coerceAtLeast(0))
    }

    /**
     * Raw tap/swipe_gesture coordinates were recorded in the source phone's
     * pixels. Semantic steps (tap_text, input_text, open_app, ...) need no
     * scaling and pass through unchanged.
     */
    fun scaleStepArguments(
        step: WorkflowStep,
        recordedWidth: Int,
        recordedHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): String {
        val args = runCatching { JSONObject(step.arguments) }.getOrNull() ?: return step.arguments
        val canScale = recordedWidth > 0 && recordedHeight > 0 &&
            targetWidth > 0 && targetHeight > 0 &&
            (recordedWidth != targetWidth || recordedHeight != targetHeight)
        if (!canScale) return args.toString()
        if (step.tool == "tap") {
            if (args.has("x")) args.put("x", scaleCoordinate(args.optInt("x"), recordedWidth, targetWidth))
            if (args.has("y")) args.put("y", scaleCoordinate(args.optInt("y"), recordedHeight, targetHeight))
        } else if (step.tool == "swipe_gesture") {
            if (args.has("x1")) args.put("x1", scaleCoordinate(args.optInt("x1"), recordedWidth, targetWidth))
            if (args.has("y1")) args.put("y1", scaleCoordinate(args.optInt("y1"), recordedHeight, targetHeight))
            if (args.has("x2")) args.put("x2", scaleCoordinate(args.optInt("x2"), recordedWidth, targetWidth))
            if (args.has("y2")) args.put("y2", scaleCoordinate(args.optInt("y2"), recordedHeight, targetHeight))
        }
        return args.toString()
    }

    /**
     * Tool-like, language-neutral step labels. The UI renders these with
     * translate=false so recorded arguments are never rewritten as UI copy.
     */
    fun stepLabel(step: WorkflowStep): String {
        val args = runCatching { JSONObject(step.arguments) }.getOrDefault(JSONObject())
        val basic = when (step.tool) {
            "open_app" -> "open_app \"${args.optString("app")}\""
            "close_app" -> "close_app" + args.optString("app").takeIf { it.isNotBlank() }?.let { " \"$it\"" }.orEmpty()
            "tap_text" -> "tap_text \"${args.optString("text")}\"" +
                if (args.optBoolean("long_press")) " (long press)" else ""
            "tap" -> "tap (${args.optInt("x")}, ${args.optInt("y")})" +
                if (args.optBoolean("long_press")) " (long press)" else ""
            "swipe" -> "swipe ${args.optString("direction")}"
            "swipe_gesture" -> "swipe (${args.optInt("x1")}, ${args.optInt("y1")}) → (${args.optInt("x2")}, ${args.optInt("y2")}) ${args.optInt("duration_ms", 300)}ms"
            "input_text" -> "input_text (${args.optString("text").length} chars)" +
                if (args.optBoolean("append")) " (append)" else ""
            "press" -> "press ${args.optString("key")}"
            "open_settings" -> "open_settings" + args.optString("section").takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            else -> step.tool
        }
        return if (step.waitBeforeMs > 0) "${step.waitBeforeMs} ms wait → $basic" else basic
    }
}

/** SharedPreferences-backed workflow list. */
internal class WorkflowStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pilot_workflows", Context.MODE_PRIVATE)

    fun load(): List<TaskWorkflow> = WorkflowCodec.decode(prefs.getString(KEY_WORKFLOWS, null))

    fun save(workflows: List<TaskWorkflow>) {
        prefs.edit().putString(KEY_WORKFLOWS, WorkflowCodec.encode(workflows)).apply()
    }

    companion object {
        private const val KEY_WORKFLOWS = "workflows"
    }
}

/**
 * Pure gesture recorder fed by DisplayActivity's already-mapped guest touch
 * points and key events. Single-finger taps, long-presses and drags become
 * `tap`/`swipe_gesture` steps; hardware keys become `press` steps. Multi-touch
 * gestures are intentionally ignored.
 */
internal class WorkflowGestureRecorder(
    private val screenWidth: Int,
    private val screenHeight: Int,
    private val onChanged: (stepCount: Int) -> Unit = {},
) {
    private data class Down(val x: Int, val y: Int, val at: Long)

    private var down: Down? = null
    private var multiTouch = false
    private var lastStepAt = 0L
    private var hasStep = false
    private val steps = ArrayList<WorkflowStep>()

    val stepCount: Int get() = steps.size
    val isFull: Boolean get() = steps.size >= WorkflowCodec.MAX_STEPS
    val activeGesture: Boolean get() = down != null

    private fun clampX(value: Int): Int = value.coerceIn(0, (screenWidth - 1).coerceAtLeast(0))
    private fun clampY(value: Int): Int = value.coerceIn(0, (screenHeight - 1).coerceAtLeast(0))

    private fun add(tool: String, args: JSONObject, at: Long) {
        if (isFull) return
        val wait = if (hasStep) {
            (at - lastStepAt).coerceIn(MIN_WAIT_MS, WorkflowCodec.MAX_WAIT_MS)
        } else {
            FIRST_WAIT_MS
        }
        steps += WorkflowStep(tool, args.toString(), wait)
        lastStepAt = at
        hasStep = true
        onChanged(steps.size)
    }

    fun onDown(x: Int, y: Int, at: Long) {
        if (down != null) {
            multiTouch = true
            return
        }
        down = Down(clampX(x), clampY(y), at)
        multiTouch = false
    }

    fun onMultiTouch() {
        if (down != null) multiTouch = true
    }

    fun onUp(x: Int, y: Int, at: Long) {
        val start = down ?: return
        down = null
        if (multiTouch) {
            multiTouch = false
            return
        }
        val endX = clampX(x)
        val endY = clampY(y)
        val dx = endX - start.x
        val dy = endY - start.y
        if (dx * dx + dy * dy <= TAP_SLOP_PX * TAP_SLOP_PX) {
            val args = JSONObject().put("x", start.x).put("y", start.y)
            if (at - start.at >= LONG_PRESS_MS) args.put("long_press", true)
            add("tap", args, at)
        } else {
            val duration = (at - start.at).coerceIn(MIN_SWIPE_MS, MAX_SWIPE_MS).toInt()
            add(
                "swipe_gesture",
                JSONObject()
                    .put("x1", start.x)
                    .put("y1", start.y)
                    .put("x2", endX)
                    .put("y2", endY)
                    .put("duration_ms", duration),
                at,
            )
        }
    }

    fun onCancel() {
        down = null
        multiTouch = false
    }

    /** Records a supported system key press; typography from a soft keyboard is recorded as taps. */
    fun recordKey(key: String, at: Long) {
        if (key !in RECORDABLE_KEYS) return
        add("press", JSONObject().put("key", key), at)
    }

    fun finish(): List<WorkflowStep> = steps.toList()

    companion object {
        const val TAP_SLOP_PX = 28
        const val LONG_PRESS_MS = 600L
        private const val MIN_SWIPE_MS = 120L
        private const val MAX_SWIPE_MS = 3_000L
        private const val FIRST_WAIT_MS = 600L
        private const val MIN_WAIT_MS = 350L
        private val RECORDABLE_KEYS = setOf(
            "back", "home", "recents", "enter", "delete",
            "volume_up", "volume_down", "volume_mute",
            "media_play_pause", "media_next", "media_previous",
        )
    }
}

internal data class WorkflowPlaybackResult(
    val ok: Boolean,
    val completedSteps: Int,
    val error: String? = null,
)

/**
 * Deterministic workflow playback on one virtual phone. Steps go through the
 * same phone-tool implementations and risk gate as the agents; the raw
 * `swipe_gesture` step is the recorder's only private extension.
 */
internal class WorkflowPlayback(
    private val context: Context,
    private val containerId: String,
    private val phoneActionGate: PhoneActionGate?,
    private val onProgress: (stepNumber: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
    private val onStepCompleted: (completed: Int) -> Unit = {},
) {
    suspend fun run(workflow: TaskWorkflow): WorkflowPlaybackResult = withContext(Dispatchers.IO) {
        val phone = VirtualPhone(context, containerId, phoneActionGate)
        var completed = 0
        try {
            if (workflow.startsFromHome) {
                val home = runCatching { JSONObject(phone.press("home")) }.getOrNull()
                if (home?.optBoolean("ok", false) != true) {
                    return@withContext WorkflowPlaybackResult(false, 0, "无法回到主屏幕。")
                }
                delay(500)
            }
            val size = phone.currentScreenSize() ?: (workflow.recordedWidth to workflow.recordedHeight)
            val targetWidth = size.first
            val targetHeight = size.second
            val total = workflow.steps.size
            for ((index, step) in workflow.steps.withIndex()) {
                currentCoroutineContext().ensureActive()
                val arguments = WorkflowCodec.scaleStepArguments(
                    step,
                    workflow.recordedWidth,
                    workflow.recordedHeight,
                    targetWidth,
                    targetHeight,
                )
                val label = WorkflowCodec.stepLabel(step.copy(arguments = arguments))
                onProgress(index + 1, total, label)
                if (step.waitBeforeMs > 0) delay(step.waitBeforeMs.coerceAtMost(WorkflowCodec.MAX_WAIT_MS))
                currentCoroutineContext().ensureActive()
                val raw = if (step.tool == "swipe_gesture") {
                    val args = runCatching { JSONObject(arguments) }.getOrDefault(JSONObject())
                    phone.swipePath(
                        args.optInt("x1"),
                        args.optInt("y1"),
                        args.optInt("x2"),
                        args.optInt("y2"),
                        args.optInt("duration_ms", 300),
                    )
                } else {
                    PhoneTools.execute(phone, step.tool, arguments)
                }
                val result = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return@withContext WorkflowPlaybackResult(false, completed, "步骤 ${index + 1} 返回了无效结果。")
                if (!result.optBoolean("ok", false)) {
                    val error = result.optString("error").ifBlank { "步骤 ${index + 1} 执行失败。" }
                    return@withContext WorkflowPlaybackResult(false, completed, error)
                }
                completed++
                onStepCompleted(completed)
            }
            WorkflowPlaybackResult(true, completed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            WorkflowPlaybackResult(false, completed, singleLine(t.message ?: "工作流执行失败。"))
        }
    }
}
