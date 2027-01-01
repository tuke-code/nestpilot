// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Cooperative pause gate checked between agent steps. Both local and cloud
 * loops suspend before the next model round and before every tool call, so a
 * user takeover finishes at most the one action already in flight and never
 * starts a new one until the user hands control back.
 */
internal class PhoneTaskPauseGate {
    private val paused = MutableStateFlow(false)

    val isPaused: Boolean get() = paused.value

    fun pause() {
        paused.value = true
    }

    fun resume() {
        paused.value = false
    }

    suspend fun awaitResumed() {
        if (paused.value) paused.first { !it }
    }
}

/**
 * A checkpoint of an unfinished multi-step phone task. The next user message
 * "继续" reuses this plan and current step instead of starting from step one.
 */
internal data class PhoneTaskResume(
    val conversationId: Long,
    val containerId: String?,
    val plan: List<String>,
    val currentStep: Int,
    /** The reply that reported this plan; deleting/regenerating it drops the checkpoint. */
    val assistantId: Long? = null,
    /** Phone actions that had completed before the process ended. */
    val completedActions: Int = 0,
    /** The most recent completed action label, used to avoid replaying it after recovery. */
    val lastCompletedAction: String? = null,
) {
    /** Clamp 0 (planned but not started) to the first step for wording. */
    val resumableStep: Int get() = currentStep.coerceIn(1, plan.size.coerceAtLeast(1))

    fun instructionSuffix(): String {
        val numbered = plan.mapIndexed { index, step -> "${index + 1}. $step" }.joinToString("\n")
        val completed = if (completedActions > 0) {
            val last = lastCompletedAction?.takeIf { it.isNotBlank() }?.let { "，最近完成的是「$it」" }.orEmpty()
            "中断前已完成 $completedActions 个手机操作$last。"
        } else {
            ""
        }
        return "\n\n【续接已中断的虚拟手机任务】用户在上一轮任务中断后发送了“继续”。" +
            "原计划共 ${plan.size} 步：\n$numbered\n" +
            "上次进度：第 $resumableStep 步。${completed}请先用 read_screen 查看当前界面，确认已经完成的部分。" +
            "不要重做第 $resumableStep 步之前的步骤；如果当前界面已经达到第 $resumableStep 步的结果，" +
            "也不要重做这一步，直接从下一步继续完成全部剩余步骤。" +
            "继续用 set_task_plan 更新同一计划和 current，直到全部完成再给出最终答复。"
    }
}

/**
 * Called when a reply ends. A complete plan is cleared; a cancelled/errored
 * plan is always kept, and a normally-ended but unfinished plan is kept so the
 * user can say "继续".
 */
internal fun phoneTaskResumeAfterReply(
    conversationId: Long,
    containerId: String?,
    snapshot: PhoneTaskUiState?,
    completedNormally: Boolean,
    assistantId: Long? = null,
): PhoneTaskResume? {
    val plan = snapshot?.plan ?: return null
    if (plan.isEmpty()) return null
    val step = snapshot.currentStep.coerceIn(0, plan.size)
    if (completedNormally && step >= plan.size) return null
    return PhoneTaskResume(
        conversationId,
        containerId,
        plan.toList(),
        step,
        assistantId,
        snapshot.completedActions,
        snapshot.lastCompletedAction?.takeIf { it.isNotBlank() },
    )
}

/** Picks a checkpoint only for the matching conversation, VM and resume wording. */
internal fun selectPhoneTaskResume(
    checkpoint: PhoneTaskResume?,
    message: String,
    hasAttachments: Boolean,
    conversationId: Long,
    targetContainerId: String?,
): PhoneTaskResume? {
    val resume = checkpoint ?: return null
    if (hasAttachments) return null
    if (resume.conversationId != conversationId) return null
    if (resume.containerId != targetContainerId) return null
    if (!isPhoneTaskResumeCommand(message)) return null
    return resume
}

private val CHINESE_RESUME = Regex(
    "^(请)?继续(吧|执行|任务|刚才的任务|刚才的步骤|上次的任务|未完成的任务)?$",
)

private val ENGLISH_RESUME = Regex(
    "^(please\\s+)?(continue|resume|go\\s+on|keep\\s+going)" +
        "(\\s+(the\\s+)?(task|from\\s+where\\s+you\\s+left\\s+off))?$",
    RegexOption.IGNORE_CASE,
)

internal fun isPhoneTaskResumeCommand(message: String): Boolean {
    val cleaned = message.trim()
        .trim { it.isWhitespace() || it in "。.!！,，?？;；" }
        .replace(Regex("\\s+"), " ")
    if (cleaned.isEmpty()) return false
    return CHINESE_RESUME.matches(cleaned) || ENGLISH_RESUME.matches(cleaned)
}
