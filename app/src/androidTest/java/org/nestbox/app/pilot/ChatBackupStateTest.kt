// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
import org.nestbox.app.pilot.PilotAppState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** On-device checks for renaming, ZIP backup export and merge/replace import state changes. */
@RunWith(AndroidJUnit4::class)
class ChatBackupStateTest {
    @Test
    fun renameBackupMergeAndReplaceKeepImageFilesConsistent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "backup-state-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val attachments = File(dir, "chat_attachments").apply { mkdirs() }
            val history = File(dir, "pilot_chat.json")
            val image = File(attachments, "original.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val snapshot = ChatHistorySnapshot(
                conversations = listOf(
                    ChatConversation(
                        id = 1L,
                        title = "原始对话",
                        messages = listOf(
                            ChatMessage(
                                id = 10L,
                                role = ChatRole.USER,
                                text = "你好",
                                attachments = listOf(
                                    ChatAttachment(
                                        id = "att-original",
                                        name = "原始图片.jpg",
                                        kind = ChatAttachmentKind.IMAGE,
                                        path = image.canonicalPath,
                                        mime = "image/jpeg",
                                        sizeBytes = image.length(),
                                    ),
                                ),
                            ),
                            ChatMessage(id = 11L, role = ChatRole.ASSISTANT, text = "你好！"),
                        ),
                        updatedAt = 100L,
                    ),
                ),
                activeConversationId = 1L,
                activePhoneTargetId = "android-13",
            )
            assertTrue(ChatHistoryStore(history).save(snapshot))
            val state = PilotAppState(context, history, attachments)
            assertEquals(2, state.chatMessages.size)
            assertEquals("名称不能为空。", state.renameConversation(1L, "   "))
            assertNull(state.renameConversation(1L, "备份前的名字"))
            assertEquals("备份前的名字", state.chatConversations.single().title)

            val zip = ByteArrayOutputStream()
            assertTrue(runBlocking { state.exportChatBackup(zip) })
            val backup = zip.toByteArray()

            val mergedPending = runBlocking { state.stageChatBackup(ByteArrayInputStream(backup)) }
            assertEquals(1, mergedPending.imageCount)
            assertNull(runBlocking { state.importChatBackup(mergedPending, merge = true) })
            assertEquals(2, state.chatConversations.size)
            assertEquals(2, state.chatConversations.count { it.title.startsWith("备份前的名字") })
            assertEquals(2, attachments.listFiles()!!.count { it.isFile })
            val afterMerge = ChatHistoryStore(history).load(attachments) as ChatHistoryStore.LoadResult.Loaded
            assertEquals(2, afterMerge.history.snapshot.conversations.size)
            mergedPending.discard()

            val restorePending = runBlocking { state.stageChatBackup(ByteArrayInputStream(backup)) }
            assertNull(runBlocking { state.importChatBackup(restorePending, merge = false) })
            assertEquals(1, state.chatConversations.size)
            assertEquals("备份前的名字", state.chatConversations.single().title)
            assertEquals("android-13", state.chatPhoneTargetId)
            val restored = state.chatMessages.first().attachments.single()
            assertTrue(File(restored.path).isFile)
            assertTrue(File(restored.path).canonicalPath.startsWith(attachments.canonicalPath))
            assertEquals(1, attachments.listFiles()!!.count { it.isFile })
            val afterRestore = ChatHistoryStore(history).load(attachments) as ChatHistoryStore.LoadResult.Loaded
            assertEquals(1, afterRestore.history.snapshot.conversations.size)
            assertEquals("备份前的名字", afterRestore.history.snapshot.conversations.single().title)
            restorePending.discard()
        } finally {
            dir.deleteRecursively()
        }
    }
}
