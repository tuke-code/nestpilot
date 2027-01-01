// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.ChatAttachment
import org.nestbox.app.pilot.ChatAttachmentKind
import org.nestbox.app.pilot.ChatConversation
import org.nestbox.app.pilot.ChatHistorySnapshot
import org.nestbox.app.pilot.ChatHistoryStore
import org.nestbox.app.pilot.ChatMessage
import org.nestbox.app.pilot.ChatRole
import org.nestbox.app.pilot.PhoneTaskResume
import org.nestbox.app.pilot.PilotAppState
import java.io.File
import java.util.UUID

/** On-device checks for deleting threads, clearing history and cleaning their images. */
@RunWith(AndroidJUnit4::class)
class ConversationManagementTest {
    @Test
    fun deletingConversationsClearsOwnedCheckpointAndImagesButKeepsDraft() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = tempDir(context)
        try {
            val attachments = File(dir, "chat_attachments").apply { mkdirs() }
            val history = File(dir, "pilot_chat.json")
            val activeImage = image(attachments, "active.jpg")
            val archivedImage = image(attachments, "archived.jpg")
            assertTrue(
                ChatHistoryStore(history).save(
                    snapshot(activeImage, archivedImage),
                ),
            )
            val state = PilotAppState(context, history, attachments)
            assertEquals(2, state.chatConversations.size)
            assertNotNull(state.resumablePhoneTask)
            assertEquals("你好", state.chatMessages.first().text)

            val draft = File(attachments, "draft.jpg").apply { writeBytes(ByteArray(4) { 9 }) }
            assertNull(state.deleteConversation(2L, keepAttachmentPaths = setOf(draft.absolutePath)))

            assertEquals(listOf(1L), state.chatConversations.map { it.id })
            assertNull(state.resumablePhoneTask)
            assertTrue(File(activeImage.path).isFile)
            assertFalse("deleted thread's image should be pruned", File(archivedImage.path).exists())
            assertTrue("unsent draft image must survive", draft.isFile)
            val afterDelete = ChatHistoryStore(history).load(attachments) as ChatHistoryStore.LoadResult.Loaded
            assertEquals(listOf(1L), afterDelete.history.snapshot.conversations.map { it.id })
            assertNull(afterDelete.history.snapshot.checkpoint)

            assertNull(state.deleteConversation(1L, keepAttachmentPaths = setOf(draft.absolutePath)))
            assertTrue(state.chatMessages.isEmpty())
            assertTrue(state.chatConversations.isEmpty())
            assertTrue(state.activeConversationId > 2L)
            assertFalse(File(activeImage.path).exists())
            assertTrue(draft.isFile)
            val afterActiveDelete = ChatHistoryStore(history).load(attachments) as ChatHistoryStore.LoadResult.Loaded
            assertTrue(afterActiveDelete.history.snapshot.conversations.isEmpty())
            assertNull(afterActiveDelete.history.snapshot.checkpoint)
            assertEquals("找不到这段对话。", state.deleteConversation(999L))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clearingHistoryRemovesEveryThreadCheckpointAndReferencedImage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = tempDir(context)
        try {
            val attachments = File(dir, "chat_attachments").apply { mkdirs() }
            val history = File(dir, "pilot_chat.json")
            val activeImage = image(attachments, "active.jpg")
            val archivedImage = image(attachments, "archived.jpg")
            assertTrue(ChatHistoryStore(history).save(snapshot(activeImage, archivedImage)))
            val state = PilotAppState(context, history, attachments)
            val draft = File(attachments, "draft.jpg").apply { writeBytes(ByteArray(4) { 7 }) }

            assertNull(state.clearAllConversations(keepAttachmentPaths = setOf(draft.absolutePath)))

            assertTrue(state.chatMessages.isEmpty())
            assertTrue(state.chatConversations.isEmpty())
            assertNull(state.resumablePhoneTask)
            assertFalse(File(activeImage.path).exists())
            assertFalse(File(archivedImage.path).exists())
            assertTrue("unsent draft image must survive", draft.isFile)
            val stored = ChatHistoryStore(history).load(attachments) as ChatHistoryStore.LoadResult.Loaded
            assertTrue(stored.history.snapshot.conversations.isEmpty())
            assertNull(stored.history.snapshot.checkpoint)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun tempDir(context: android.content.Context): File =
        File(context.cacheDir, "conversation-manage-${UUID.randomUUID()}").apply { mkdirs() }

    private fun image(directory: File, name: String): ChatAttachment {
        val file = File(directory, name).apply { writeBytes(ByteArray(16) { it.toByte() }) }
        return ChatAttachment(
            id = "att-${UUID.randomUUID()}",
            name = name,
            kind = ChatAttachmentKind.IMAGE,
            path = file.canonicalFile.absolutePath,
            mime = "image/jpeg",
            sizeBytes = file.length(),
        )
    }

    private fun snapshot(activeImage: ChatAttachment, archivedImage: ChatAttachment): ChatHistorySnapshot {
        val active = ChatConversation(
            id = 1L,
            title = "当前对话",
            messages = listOf(
                ChatMessage(1L, ChatRole.USER, "你好", attachments = listOf(activeImage)),
                ChatMessage(2L, ChatRole.ASSISTANT, "你好"),
            ),
            updatedAt = 100L,
        )
        val archived = ChatConversation(
            id = 2L,
            title = "分支 · 当前对话",
            messages = listOf(
                ChatMessage(3L, ChatRole.USER, "做任务", attachments = listOf(archivedImage)),
                ChatMessage(4L, ChatRole.ASSISTANT, "任务已取消。", error = true),
            ),
            updatedAt = 90L,
        )
        return ChatHistorySnapshot(
            conversations = listOf(active, archived),
            activeConversationId = 1L,
            activePhoneTargetId = "vm-main",
            checkpoint = PhoneTaskResume(
                conversationId = 2L,
                containerId = "vm-main",
                plan = listOf("打开设置"),
                currentStep = 1,
                assistantId = 4L,
                completedActions = 1,
                lastCompletedAction = "正在操作虚拟手机：打开设置栏目",
            ),
        )
    }
}
