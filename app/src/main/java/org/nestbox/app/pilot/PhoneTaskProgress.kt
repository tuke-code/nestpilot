// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.tool as litertTool
import org.json.JSONArray
import org.json.JSONObject

internal const val SET_TASK_PLAN_TOOL_NAME = "set_task_plan"

internal val SET_TASK_PLAN_TOOL_JSON = """
{"name":"set_task_plan","description":"设置或更新当前手机任务给用户看的简短计划，不操作手机。多步任务开始时调用一次；开始下一步时更新 current；单步任务不用调用。","parameters":{"type":"object","properties":{"steps":{"type":"array","items":{"type":"string"},"description":"按顺序排列的简短步骤，建议 2 到 6 步，最多 8 步"},"current":{"type":"integer","description":"当前正在执行的步骤序号，从 1 开始；0 表示尚未开始"}},"required":["steps","current"]}}
""".trim()

/** All tool definitions exposed to local and cloud phone agents. */
internal val AGENT_TOOL_JSONS: List<String> =
    PHONE_TOOL_JSONS + SET_TASK_PLAN_TOOL_JSON + VM_POWER_TOOL_JSON

/** Compose-readable snapshot of the currently running phone task for the inline task card. */
internal data class PhoneTaskUiState(
    val plan: List<String>,
    val currentStep: Int,
    val action: String,
    val completedActions: Int,
    /** Label of the most recent tool action that returned; null before any action finishes. */
    val lastCompletedAction: String? = null,
)

/**
 * Thread-safe progress collector fed by the local and cloud agent loops. It is
 * invisible until a plan is reported or a phone action starts, and clears the
 * UI state when the reply finishes.
 */
internal class PhoneTaskReporter(
    private val onState: (PhoneTaskUiState?) -> Unit,
) {
    private var visible = false
    private var plan: List<String> = emptyList()
    private var currentStep = 0
    private var action = ""
    private var completedActions = 0
    private var lastCompletedAction: String? = null

    @Synchronized
    fun updatePlan(steps: List<String>, current: Int) {
        if (steps.isEmpty()) return
        visible = true
        plan = steps
        currentStep = current.coerceIn(0, steps.size)
        emit()
    }

    @Synchronized
    fun beginAction(label: String) {
        visible = true
        action = label
        emit()
    }

    @Synchronized
    fun completeAction() {
        if (!visible) return
        completedActions++
        lastCompletedAction = action
        emit()
    }

    @Synchronized
    fun finish() {
        if (!visible) return
        visible = false
        plan = emptyList()
        currentStep = 0
        action = ""
        completedActions = 0
        lastCompletedAction = null
        onState(null)
    }

    /** The current card state without changing it; used when a reply ends. */
    @Synchronized
    fun snapshot(): PhoneTaskUiState? =
        if (visible) PhoneTaskUiState(plan, currentStep, action, completedActions, lastCompletedAction) else null

    private fun emit() {
        if (!visible) return
        onState(PhoneTaskUiState(plan, currentStep, action, completedActions, lastCompletedAction))
    }
}

/**
 * Handles the model's plan-progress tool. It only updates the task card; it never
 * touches the virtual phone. The plan is advisory to the UI, not a hard limit.
 */
internal object TaskPlanTool {
    private const val MAX_STEPS = 8

    fun handle(argumentsJson: String, reporter: PhoneTaskReporter?): String {
        val args = try {
            JSONObject(argumentsJson)
        } catch (_: Exception) {
            return phoneJson(false, "计划参数不是有效的 JSON。")
        }
        val array = args.optJSONArray("steps")
            ?: return phoneJson(false, "缺少 steps 数组。")
        if (array.length() == 0) return phoneJson(false, "计划至少需要一个步骤。")
        if (array.length() > MAX_STEPS) {
            return phoneJson(false, "计划最多 $MAX_STEPS 步，请精简后重试。")
        }
        val steps = ArrayList<String>()
        for (i in 0 until array.length()) {
            val raw = array.opt(i)
            if (raw !is String) return phoneJson(false, "steps 的每一项都必须是文字。")
            val line = singleLine(raw).take(80)
            if (line.isEmpty()) return phoneJson(false, "计划步骤不能为空。")
            steps += line
        }
        val current = when (val rawCurrent = args.opt("current")) {
            is Number -> rawCurrent.toInt()
            is String -> rawCurrent.trim().toIntOrNull() ?: 0
            else -> 0
        }.coerceIn(0, steps.size)
        reporter?.updatePlan(steps, current)
        return phoneJson(true, "任务计划已更新。", {
            put("steps", JSONArray(steps))
            put("current", current)
        })
    }

    /** A definition-only LiteRT-LM provider; the manual local loop executes plan calls itself. */
    fun provider(): ToolProvider = litertTool(object : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = SET_TASK_PLAN_TOOL_JSON

        override fun execute(paramsJsonString: String): String =
            handle(paramsJsonString, reporter = null)
    })
}

/**
 * Runs one phone action, reporting the tool's progress label as the card's
 * current action before execution and counting one completed action afterward.
 * Unknown tools never emit a progress label and therefore do not affect the card.
 */
internal fun executeTrackedPhoneTool(
    phone: VirtualPhone,
    name: String,
    argumentsJson: String?,
    reporter: PhoneTaskReporter?,
    onProgress: (String) -> Unit,
): String {
    var began = false
    val result = PhoneTools.execute(phone, name, argumentsJson) { label ->
        if (!began) {
            began = true
            reporter?.beginAction(label)
        }
        onProgress(label)
    }
    if (began) reporter?.completeAction()
    return result
}
