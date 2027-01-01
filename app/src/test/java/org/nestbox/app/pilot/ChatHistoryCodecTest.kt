// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChatHistoryCodecTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun cleanHistoryRoundTripsWithBranchesAttachmentsAndCheckpoint() {
        val image = File(attachmentDirectory(), "photo.jpg").apply { writeBytes(ByteArray(32) { it.toByte() }) }
        val imagePath = image.canonicalFile.absolutePath
        val messages = listOf(
            ChatMessage(
                id = 11,
                role = ChatRole.USER,
                text = "打开图库并读取说明",
                attachments = listOf(
                    ChatAttachment(
                        id = "att-image",
                        name = "photo.jpg",
                        kind = ChatAttachmentKind.IMAGE,
                        path = imagePath,
                        mime = "image/jpeg",
                        sizeBytes = image.length(),
                    ),
                    ChatAttachment(
                        id = "att-text",
                        name = "note.txt",
                        kind = ChatAttachmentKind.TEXT,
                        path = "",
                        mime = "text/plain",
                        sizeBytes = 5,
                        text = "hello",
                    ),
                ),
            ),
            ChatMessage(
                id = 12,
                role = ChatRole.ASSISTANT,
                text = "已完成第一步。",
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
                    elapsedMs = 1_250,
                    outputTokens = 42,
                    modelLabel = "Qwen",
                    backendLabel = "GPU",
                    runtimeNotice = "notice",
                ),
            ),
        )
        val conversation = ChatConversation(7L, "图库任务", messages, 1_700_000_000_000L)
        val branch = ChatConversation(9L, "分支 · 图库任务", messages.take(2), 1_700_000_000_100L)
        val checkpoint = PhoneTaskResume(
            conversationId = 9L,
            containerId = "android-13-nestbox",
            plan = listOf("打开图库", "读取说明"),
            currentStep = 1,
            assistantId = 12L,
            completedActions = 4,
            lastCompletedAction = "已打开图库",
        )
        val original = ChatHistorySnapshot(
            conversations = listOf(conversation, branch),
            activeConversationId = 9L,
            activePhoneTargetId = "android-13-nestbox",
            checkpoint = checkpoint,
        )

        val restored = ChatHistoryCodec.decode(
            ChatHistoryCodec.encode(original),
            attachmentDirectory(),
        )

        assertNotNull(restored)
        restored!!
        assertEquals(original, restored.snapshot)
        assertFalse(restored.needsRewrite)
        assertEquals(10L, restored.nextConversationId)
        assertEquals(13L, restored.nextMessageId)
    }

    @Test
    fun pendingReplyAndLiveTaskBecomeAnInterruptedReplyAndCheckpoint() {
        val plan = listOf("打开设置", "进入 Wi-Fi", "打开开关")
        val conversation = ChatConversation(
            id = 7L,
            title = "打开 Wi-Fi",
            messages = listOf(
                ChatMessage(1L, ChatRole.USER, "打开 Wi-Fi"),
                ChatMessage(2L, ChatRole.ASSISTANT, "", pending = true, progress = "正在点击"),
            ),
            updatedAt = 100L,
        )
        val original = ChatHistorySnapshot(
            conversations = listOf(conversation),
            activeConversationId = 7L,
            activePhoneTargetId = "vm-main",
            activeTask = ActivePhoneTaskSnapshot(
                conversationId = 7L,
                containerId = "vm-main",
                assistantId = 2L,
                task = PhoneTaskUiState(
                    plan,
                    currentStep = 2,
                    action = "正在点击",
                    completedActions = 3,
                    lastCompletedAction = "已打开设置",
                ),
            ),
        )

        val restored = ChatHistoryCodec.decode(
            ChatHistoryCodec.encode(original),
            attachmentDirectory(),
        )!!

        assertTrue(restored.needsRewrite)
        assertNull(restored.snapshot.activeTask)
        assertEquals(
            PhoneTaskResume(
                7L,
                "vm-main",
                plan,
                currentStep = 2,
                assistantId = 2L,
                completedActions = 3,
                lastCompletedAction = "已打开设置",
            ),
            restored.snapshot.checkpoint,
        )
        val reply = restored.snapshot.conversations.single().messages.last()
        assertFalse(reply.pending)
        assertTrue(reply.error)
        assertNull(reply.progress)
        assertEquals(interruptedTaskNotice(2), reply.text)
        assertTrue(reply.text.contains("第 2 步"))
    }

    @Test
    fun pendingReplyWithoutATaskGetsTheGenericNotice() {
        val conversation = ChatConversation(
            id = 4L,
            title = "普通对话",
            messages = listOf(
                ChatMessage(1L, ChatRole.USER, "讲个故事"),
                ChatMessage(2L, ChatRole.ASSISTANT, "从前", pending = true),
            ),
            updatedAt = 5L,
        )
        val restored = ChatHistoryCodec.decode(
            ChatHistoryCodec.encode(
                ChatHistorySnapshot(listOf(conversation), activeConversationId = 4L),
            ),
            attachmentDirectory(),
        )!!

        val reply = restored.snapshot.conversations.single().messages.last()
        assertFalse(reply.pending)
        assertTrue(reply.error)
        assertEquals("从前\n\n$INTERRUPTED_REPLY_NOTICE", reply.text)
        assertNull(restored.snapshot.checkpoint)
    }

    @Test
    fun missingImagesAreDroppedButTextAttachmentsSurvive() {
        val imagePath = File(attachmentDirectory(), "missing.jpg").absolutePath
        val conversation = ChatConversation(
            id = 3L,
            title = "附件",
            messages = listOf(
                ChatMessage(
                    id = 1L,
                    role = ChatRole.USER,
                    text = "看附件",
                    attachments = listOf(
                        ChatAttachment("missing", "missing.jpg", ChatAttachmentKind.IMAGE, imagePath, "image/jpeg", 9L),
                        ChatAttachment("notes", "notes.txt", ChatAttachmentKind.TEXT, "", "text/plain", 4L, text = "data"),
                    ),
                ),
            ),
            updatedAt = 8L,
        )

        val restored = ChatHistoryCodec.decode(
            ChatHistoryCodec.encode(ChatHistorySnapshot(listOf(conversation), activeConversationId = 3L)),
            attachmentDirectory(),
        )!!

        assertTrue(restored.needsRewrite)
        val message = restored.snapshot.conversations.single().messages.single()
        assertEquals(1, message.attachments.size)
        assertEquals("notes", message.attachments.single().id)
        assertEquals("data", message.attachments.single().text)
    }

    @Test
    fun imageFileNamesCannotEscapeTheAttachmentDirectory() {
        val conversation = ChatConversation(
            id = 3L,
            title = "附件",
            messages = listOf(
                ChatMessage(
                    id = 1L,
                    role = ChatRole.USER,
                    text = "看图片",
                    attachments = listOf(
                        ChatAttachment("image", "photo.jpg", ChatAttachmentKind.IMAGE, File(attachmentDirectory(), "photo.jpg").absolutePath, "image/jpeg", 1L),
                    ),
                ),
            ),
            updatedAt = 8L,
        )
        File(attachmentDirectory(), "photo.jpg").writeBytes(byteArrayOf(1))
        val encoded = JSONObject(
            ChatHistoryCodec.encode(ChatHistorySnapshot(listOf(conversation), activeConversationId = 3L)),
        )
        val attachment = encoded.getJSONArray("conversations").getJSONObject(0)
            .getJSONArray("messages").getJSONObject(0)
            .getJSONArray("attachments").getJSONObject(0)
        attachment.put("file", "../photo.jpg")

        val restored = ChatHistoryCodec.decode(
            encoded.toString(),
            attachmentDirectory(),
        )!!

        assertTrue(restored.needsRewrite)
        assertTrue(restored.snapshot.conversations.single().messages.single().attachments.isEmpty())
    }

    @Test
    fun badJsonAndUnknownVersionsAreRejectedWithoutThrowing() {
        val directory = attachmentDirectory()
        assertNull(ChatHistoryCodec.decode("not json", directory))
        val encoded = ChatHistoryCodec.encode(
            ChatHistorySnapshot(emptyList(), activeConversationId = 1L),
        )
        assertNull(ChatHistoryCodec.decode(JSONObject(encoded).put("version", 99).toString(), directory))
    }

    @Test
    fun damagedEntriesAreSkippedAndTheRestIsKept() {
        val conversation = ChatConversation(
            id = 5L,
            title = "保留",
            messages = listOf(
                ChatMessage(1L, ChatRole.USER, "第一句"),
                ChatMessage(2L, ChatRole.ASSISTANT, "第二句"),
                ChatMessage(3L, ChatRole.USER, "第三句"),
            ),
            updatedAt = 10L,
        )
        val encoded = JSONObject(
            ChatHistoryCodec.encode(ChatHistorySnapshot(listOf(conversation), activeConversationId = 5L)),
        )
        encoded.put(
            "checkpoint",
            JSONObject()
                .put("conversationId", 404L)
                .put("plan", org.json.JSONArray(listOf("不存在")))
                .put("currentStep", 1),
        )
        val messages = encoded.getJSONArray("conversations").getJSONObject(0).getJSONArray("messages")
        messages.getJSONObject(1).put("role", "SYSTEM")
        messages.getJSONObject(0).put("text", 123)

        val restored = ChatHistoryCodec.decode(encoded.toString(), attachmentDirectory())!!

        assertTrue(restored.needsRewrite)
        assertNull(restored.snapshot.checkpoint)
        val kept = restored.snapshot.conversations.single().messages
        assertEquals(2, kept.size)
        assertEquals("", kept[0].text)
        assertEquals(1L, kept[0].id)
        assertEquals(3L, kept[1].id)
        assertEquals("第三句", kept[1].text)
    }

    @Test
    fun emptyHistoryStartsAtTheNextConversationId() {
        val restored = ChatHistoryCodec.decode(
            ChatHistoryCodec.encode(ChatHistorySnapshot(emptyList(), activeConversationId = 12L)),
            attachmentDirectory(),
        )!!

        assertTrue(restored.snapshot.conversations.isEmpty())
        assertEquals(12L, restored.snapshot.activeConversationId)
        assertFalse(restored.needsRewrite)
        assertEquals(13L, restored.nextConversationId)
        assertEquals(1L, restored.nextMessageId)
    }
    private fun attachmentDirectory(): File = File(temp.root, "chat_attachments").apply { mkdirs() }
}
