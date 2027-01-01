// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryExportTest {
    @Test
    fun chineseMarkdownIncludesBranchesAttachmentsMetricsAndCheckpoint() {
        val markdown = ChatHistoryExport.markdown(sampleSnapshot(), exportedAt = 1_700_000_000_000L, english = false)

        assertTrue(markdown.startsWith("# 机巧对话导出"))
        assertTrue(markdown.contains("导出时间：2023-11-14T22:13:20Z"))
        assertTrue(markdown.contains("对话数量：2"))
        assertTrue(markdown.contains("此 Markdown 导出不包含图片文件本身。"))
        assertTrue(markdown.contains("## 当前任务（当前）"))
        assertTrue(markdown.contains("## 分支 · 当前任务"))
        assertTrue(markdown.contains("### 用户"))
        assertTrue(markdown.contains("### 助手"))
        assertTrue(markdown.contains("### 助手（错误）"))
        assertTrue(markdown.contains("本地模型没有返回文本。"))
        assertTrue(markdown.contains("- 图片：photo.jpg"))
        assertTrue(markdown.contains("- 文本文件：notes.txt"))
        assertTrue(markdown.contains("````text\nline one\n```\nline three\n````"))
        assertTrue(markdown.contains("用时 33.7 秒"))
        assertTrue(markdown.contains("输出 96 tokens"))
        assertTrue(markdown.contains("模型 Gemma 4 E4B"))
        assertTrue(markdown.contains("手机操作记录："))
        assertTrue(markdown.contains("1. 点击「图库」 [已确认]"))
        assertTrue(markdown.contains("操作前：com.example.gallery：\"图库\" 可点"))
        assertTrue(markdown.contains("操作后：com.example.gallery：\"照片\" 可点"))
        assertFalse("absolute private paths must not be exported", markdown.contains("/data/user/"))
        assertFalse("image files are not embedded", markdown.contains("data:image"))
        assertTrue(markdown.contains("## 未完成的手机任务检查点"))
        assertTrue(markdown.contains("- 对话：当前任务"))
        assertTrue(markdown.contains("- 虚拟手机：android-13-nestbox"))
        assertTrue(markdown.contains("  1. 打开设置"))
        assertTrue(markdown.contains("  2. 点击“关于手机”"))
        assertTrue(markdown.contains("- 已报告进度：第 1 步"))
        assertTrue(markdown.contains("- 已完成的手机操作：2 个"))
        assertTrue(markdown.contains("- 最近完成的动作：正在操作虚拟手机：打开设置栏目"))
    }

    @Test
    fun englishMarkdownTranslatesSystemLabelsAndErrorText() {
        val markdown = ChatHistoryExport.markdown(sampleSnapshot(), exportedAt = 1_700_000_000_000L, english = true)

        assertTrue(markdown.startsWith("# Jiqiao conversation export"))
        assertTrue(markdown.contains("Exported: 2023-11-14T22:13:20Z"))
        assertTrue(markdown.contains("Conversations: 2"))
        assertTrue(markdown.contains("Image files are not included in this Markdown export."))
        assertTrue(markdown.contains("## 当前任务 (current)"))
        assertTrue(markdown.contains("## Branch · 当前任务"))
        assertTrue(markdown.contains("### User"))
        assertTrue(markdown.contains("### Assistant (error)"))
        assertTrue(markdown.contains("The local model returned no text."))
        assertTrue(markdown.contains("Attachments:"))
        assertTrue(markdown.contains("- Image: photo.jpg"))
        assertTrue(markdown.contains("- Text file: notes.txt"))
        assertTrue(markdown.contains("elapsed 33.7s"))
        assertTrue(markdown.contains("output 96 tokens"))
        assertTrue(markdown.contains("model Gemma 4 E4B"))
        assertTrue(markdown.contains("Phone actions:"))
        assertTrue(markdown.contains("[verified]"))
        assertTrue(markdown.contains("Before：com.example.gallery"))
        assertFalse(markdown.contains("/private/"))
        assertTrue(markdown.contains("## Unfinished phone task checkpoint"))
        assertTrue(markdown.contains("- Conversation: 当前任务"))
        assertTrue(markdown.contains("- Virtual phone: android-13-nestbox"))
        assertTrue(markdown.contains("- Reported step: 1"))
        assertTrue(markdown.contains("- Completed phone actions: 2"))
        assertTrue(markdown.contains("- Last completed action: 正在操作虚拟手机：打开设置栏目"))
    }

    @Test
    fun exportFileNameHasMarkdownExtensionAndTimestamp() {
        val name = chatExportFileName(1_700_000_000_000L)
        assertTrue(name.matches(Regex("^jiqiao-chats-\\d{8}-\\d{6}\\.md$")))
    }

    private fun sampleSnapshot(): ChatHistorySnapshot {
        val image = ChatAttachment(
            id = "att-image",
            name = "photo.jpg",
            kind = ChatAttachmentKind.IMAGE,
            path = "/private/chat_attachments/photo.jpg",
            mime = "image/jpeg",
            sizeBytes = 123L,
        )
        val text = ChatAttachment(
            id = "att-text",
            name = "notes.txt",
            kind = ChatAttachmentKind.TEXT,
            path = "",
            mime = "text/plain",
            sizeBytes = 24L,
            text = "line one\n```\nline three",
        )
        val active = ChatConversation(
            id = 7L,
            title = "当前任务",
            messages = listOf(
                ChatMessage(10L, ChatRole.USER, "看一下这个", attachments = listOf(image, text)),
                ChatMessage(
                    11L,
                    ChatRole.ASSISTANT,
                    "已完成",
                    phoneActions = listOf(
                        PhoneActionLogEntry(
                            index = 1,
                            tool = "tap_text",
                            label = "点击「图库」",
                            arguments = "text=图库",
                            ok = true,
                            outcome = "已点击「图库」。",
                            verified = true,
                            screenChanged = true,
                            beforeScreen = "com.example.gallery：\"图库\" 可点",
                            afterScreen = "com.example.gallery：\"照片\" 可点",
                        ),
                    ),
                    metrics = ChatMetrics(
                        elapsedMs = 33_700L,
                        outputTokens = 96,
                        modelLabel = "Gemma 4 E4B",
                    ),
                ),
                ChatMessage(12L, ChatRole.ASSISTANT, "本地模型没有返回文本。", error = true),
            ),
            updatedAt = 2_000L,
        )
        val branch = ChatConversation(
            id = 9L,
            title = "分支 · 当前任务",
            messages = listOf(ChatMessage(13L, ChatRole.USER, "继续")),
            updatedAt = 1_000L,
        )
        return ChatHistorySnapshot(
            conversations = listOf(branch, active),
            activeConversationId = 7L,
            activePhoneTargetId = "android-13-nestbox",
            checkpoint = PhoneTaskResume(
                conversationId = 7L,
                containerId = "android-13-nestbox",
                plan = listOf("打开设置", "点击“关于手机”"),
                currentStep = 1,
                assistantId = 11L,
                completedActions = 2,
                lastCompletedAction = "正在操作虚拟手机：打开设置栏目",
            ),
        )
    }
}
