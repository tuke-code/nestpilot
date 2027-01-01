// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Human-readable Markdown export of the saved conversations.
package org.nestbox.app.pilot

import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Builds the Markdown transcript written through the system document picker. */
internal object ChatHistoryExport {
    fun markdown(snapshot: ChatHistorySnapshot, exportedAt: Long, english: Boolean): String {
        val out = StringBuilder()
        val conversations = snapshot.conversations.sortedByDescending { it.updatedAt }
        if (english) {
            out.appendLine("# Jiqiao conversation export")
            out.appendLine()
            out.appendLine("Exported: ${Instant.ofEpochMilli(exportedAt)}")
            out.appendLine("Conversations: ${conversations.size}")
            out.appendLine("Image files are not included in this Markdown export.")
        } else {
            out.appendLine("# 机巧对话导出")
            out.appendLine()
            out.appendLine("导出时间：${Instant.ofEpochMilli(exportedAt)}")
            out.appendLine("对话数量：${conversations.size}")
            out.appendLine("此 Markdown 导出不包含图片文件本身。")
        }
        out.appendLine()

        for (conversation in conversations) {
            val title = if (english) PilotEnglishCopy.translate(conversation.title) else conversation.title
            val current = if (conversation.id == snapshot.activeConversationId) {
                if (english) " (current)" else "（当前）"
            } else {
                ""
            }
            out.appendLine("## $title$current")
            out.appendLine()
            out.appendLine(
                if (english) {
                    "Updated: ${Instant.ofEpochMilli(conversation.updatedAt)}"
                } else {
                    "更新时间：${Instant.ofEpochMilli(conversation.updatedAt)}"
                },
            )
            out.appendLine()
            for (message in conversation.messages) {
                val role = when (message.role) {
                    ChatRole.USER -> if (english) "User" else "用户"
                    ChatRole.ASSISTANT -> if (english) "Assistant" else "助手"
                }
                val error = if (message.error) {
                    if (english) " (error)" else "（错误）"
                } else {
                    ""
                }
                out.appendLine("### $role$error")
                out.appendLine()
                val text = if (english && message.error) {
                    PilotEnglishCopy.translate(message.text)
                } else {
                    message.text
                }
                if (text.isNotBlank()) {
                    out.appendLine(text.trimEnd())
                    out.appendLine()
                }
                if (message.pending) {
                    out.appendLine(if (english) "_Reply was still being generated when exported._" else "_导出时这条回复仍在生成。_")
                    out.appendLine()
                }
                appendAttachments(out, message, english)
                appendMetrics(out, message, english)
                appendPhoneActions(out, message, english)
                out.appendLine()
            }
            out.appendLine("---")
            out.appendLine()
        }

        snapshot.checkpoint?.let { appendCheckpoint(out, it, snapshot, english) }
        return out.toString().trimEnd() + "\n"
    }

    private fun appendAttachments(out: StringBuilder, message: ChatMessage, english: Boolean) {
        if (message.attachments.isEmpty()) return
        out.appendLine(if (english) "Attachments:" else "附件：")
        for (attachment in message.attachments) {
            when (attachment.kind) {
                ChatAttachmentKind.IMAGE ->
                    out.appendLine(if (english) "- Image: ${attachment.name}" else "- 图片：${attachment.name}")
                ChatAttachmentKind.TEXT -> {
                    out.appendLine(if (english) "- Text file: ${attachment.name}" else "- 文本文件：${attachment.name}")
                    val text = attachment.text
                    if (!text.isNullOrEmpty()) {
                        out.appendLine()
                        out.appendLine(codeFence(text))
                        out.appendLine()
                    }
                }
            }
        }
        out.appendLine()
    }

    private fun codeFence(text: String): String {
        var longest = 2
        var index = 0
        while (index < text.length) {
            if (text[index] != '`') {
                index++
                continue
            }
            var end = index
            while (end < text.length && text[end] == '`') end++
            longest = maxOf(longest, end - index)
            index = end
        }
        val fence = "`".repeat(longest + 1)
        return "$fence" + "text\n" + text.trimEnd() + "\n" + fence
    }

    private fun appendMetrics(out: StringBuilder, message: ChatMessage, english: Boolean) {
        val metrics = message.metrics ?: return
        val parts = ArrayList<String>()
        if (metrics.elapsedMs > 0L) {
            val seconds = String.format(Locale.US, "%.1f", metrics.elapsedMs / 1000.0)
            parts += if (english) "elapsed ${seconds}s" else "用时 ${seconds} 秒"
        }
        metrics.outputTokens?.takeIf { it > 0 }?.let {
            parts += if (english) "output $it tokens" else "输出 $it tokens"
        }
        metrics.modelLabel?.takeIf { it.isNotBlank() }?.let {
            parts += (if (english) "model " else "模型 ") + it
        }
        if (parts.isNotEmpty()) out.appendLine("_${parts.joinToString(" · ")}_")
    }

    private fun appendPhoneActions(out: StringBuilder, message: ChatMessage, english: Boolean) {
        if (message.phoneActions.isEmpty()) return
        out.appendLine(if (english) "Phone actions:" else "手机操作记录：")
        for (action in message.phoneActions) {
            val status = when {
                !action.ok && action.outcome.contains("用户没有确认") ->
                    if (english) "not confirmed" else "未确认"
                !action.ok -> if (english) "failed" else "失败"
                action.screenChanged == true -> if (english) "verified" else "已确认"
                action.screenChanged == false -> if (english) "no screen change" else "界面无变化"
                else -> if (english) "executed" else "已执行"
            }
            val label = (if (english) PilotEnglishCopy.translate(action.label) else action.label)
                .ifBlank { action.tool }
            out.appendLine("${action.index}. $label [$status]")
            if (action.arguments.isNotBlank()) {
                out.appendLine("   ${action.arguments}")
            }
            if (action.outcome.isNotBlank()) {
                val outcome = if (english) PilotEnglishCopy.translate(action.outcome) else action.outcome
                out.appendLine("   $outcome")
            }
            action.beforeScreen?.let {
                out.appendLine("   ${if (english) "Before" else "操作前"}：$it")
            }
            action.afterScreen?.let {
                out.appendLine("   ${if (english) "After" else "操作后"}：$it")
            }
        }
        out.appendLine()
    }

    private fun appendCheckpoint(
        out: StringBuilder,
        checkpoint: PhoneTaskResume,
        snapshot: ChatHistorySnapshot,
        english: Boolean,
    ) {
        val title = snapshot.conversations.firstOrNull { it.id == checkpoint.conversationId }?.title
            ?.let { if (english) PilotEnglishCopy.translate(it) else it }
        out.appendLine(if (english) "## Unfinished phone task checkpoint" else "## 未完成的手机任务检查点")
        out.appendLine()
        title?.let { out.appendLine(if (english) "- Conversation: $it" else "- 对话：$it") }
        checkpoint.containerId?.let {
            out.appendLine(if (english) "- Virtual phone: $it" else "- 虚拟手机：$it")
        }
        out.appendLine(if (english) "- Plan:" else "- 计划：")
        checkpoint.plan.forEachIndexed { index, step -> out.appendLine("  ${index + 1}. $step") }
        out.appendLine(
            if (english) {
                "- Reported step: ${checkpoint.resumableStep}"
            } else {
                "- 已报告进度：第 ${checkpoint.resumableStep} 步"
            },
        )
        out.appendLine(
            if (english) {
                "- Completed phone actions: ${checkpoint.completedActions}"
            } else {
                "- 已完成的手机操作：${checkpoint.completedActions} 个"
            },
        )
        checkpoint.lastCompletedAction?.takeIf { it.isNotBlank() }?.let {
            out.appendLine(if (english) "- Last completed action: $it" else "- 最近完成的动作：$it")
        }
    }
}

/** Suggested `.md` name for the system document picker. */
internal fun chatExportFileName(now: Long = System.currentTimeMillis()): String {
    val format = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }
    return "jiqiao-chats-${format.format(Date(now))}.md"
}
