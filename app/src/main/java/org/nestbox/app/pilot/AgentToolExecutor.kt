// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

/**
 * One execution entry point for local and cloud agent loops. It routes the
 * display-only plan tool, the whole-VM power tool and the guest phone-action
 * tools, sharing action progress and error handling between both agents.
 */
internal class AgentToolExecutor(
    private val phone: VirtualPhone,
    private val vmPower: VirtualMachinePower?,
    private val taskProgress: PhoneTaskReporter?,
    private val onProgress: (String) -> Unit,
    actionJournal: PhoneActionJournal? = null,
) {
    private val taskGuard = PhoneTaskGuard(
        reporter = taskProgress,
        journal = actionJournal ?: PhoneActionJournal(),
        screenProbe = { runCatching { phone.readScreen() }.getOrNull() },
    )

    fun execute(name: String, argumentsJson: String?): String = when {
        name == SET_TASK_PLAN_TOOL_NAME -> {
            onProgress("正在规划任务步骤")
            TaskPlanTool.handle(argumentsJson.orEmpty(), taskProgress)
        }
        VirtualMachineTools.isTool(name) ->
            executeTrackedVirtualMachineTool(vmPower, argumentsJson, taskProgress, onProgress)
        else -> taskGuard.execute(name, argumentsJson) {
            executeTrackedPhoneTool(phone, name, argumentsJson, taskProgress, onProgress)
        }
    }
}
