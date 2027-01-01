// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.ChatConversation
import org.nestbox.app.pilot.ChatHistorySnapshot
import org.nestbox.app.pilot.ChatHistoryStore
import org.nestbox.app.pilot.ChatMessage
import org.nestbox.app.pilot.ChatRole
import org.nestbox.app.pilot.PhoneTaskResume
import java.io.File
import java.util.UUID

/** On-device checks for atomic history replacement and unreadable-file archiving. */
@RunWith(AndroidJUnit4::class)
class ChatHistoryStoreTest {
    @Test
    fun savesLoadsAndArchivesUnreadableFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "chat-history-test-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val attachments = File(dir, "chat_attachments").apply { mkdirs() }
            val file = File(dir, "pilot_chat.json")
            val store = ChatHistoryStore(file)
            val snapshot = ChatHistorySnapshot(
                conversations = listOf(
                    ChatConversation(
                        id = 3L,
                        title = "测试对话",
                        messages = listOf(
                            ChatMessage(1L, ChatRole.USER, "帮我做任务"),
                            ChatMessage(2L, ChatRole.ASSISTANT, "任务已取消。", error = true),
                        ),
                        updatedAt = 1_234L,
                    ),
                ),
                activeConversationId = 3L,
                activePhoneTargetId = "vm-main",
                checkpoint = PhoneTaskResume(
                    conversationId = 3L,
                    containerId = "vm-main",
                    plan = listOf("打开设置", "进入 Wi-Fi"),
                    currentStep = 1,
                    assistantId = 2L,
                ),
            )

            assertTrue(store.save(snapshot))
            assertFalse(File(dir, "pilot_chat.json.tmp").exists())
            val loaded = store.load(attachments) as ChatHistoryStore.LoadResult.Loaded
            assertEquals(snapshot, loaded.history.snapshot)
            assertFalse(loaded.history.needsRewrite)

            file.writeText("{broken")
            val unreadable = store.load(attachments) as ChatHistoryStore.LoadResult.Unreadable
            assertTrue(unreadable.backup?.isFile == true)
            assertFalse(file.exists())
            assertTrue(store.save(snapshot))
            assertTrue(store.load(attachments) is ChatHistoryStore.LoadResult.Loaded)
        } finally {
            dir.deleteRecursively()
        }
    }
}
