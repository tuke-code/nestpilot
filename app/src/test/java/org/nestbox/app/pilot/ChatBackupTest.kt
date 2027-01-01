package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ChatBackupTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun backupRoundTripCarriesHistoryAndReferencedImages() {
        val source = temp.newFolder("attachments")
        val image = File(source, "image_test.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        File(source, "orphan.jpg").writeBytes(byteArrayOf(9, 9, 9))
        val user = ChatMessage(
            id = 1,
            role = ChatRole.USER,
            text = "看看这张图",
            attachments = listOf(
                ChatAttachment(
                    id = "att-image",
                    name = "照片.jpg",
                    kind = ChatAttachmentKind.IMAGE,
                    path = image.absolutePath,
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
        )
        val assistant = ChatMessage(
            id = 2,
            role = ChatRole.ASSISTANT,
            text = "看到了",
            metrics = ChatMetrics(elapsedMs = 1200L, firstTokenMs = 300L, outputTokens = 4, modelLabel = "test"),
        )
        val snapshot = ChatHistorySnapshot(
            conversations = listOf(
                ChatConversation(
                    id = 7,
                    title = "图片对话",
                    messages = listOf(user, assistant),
                    updatedAt = 1000L,
                ),
            ),
            activeConversationId = 7,
            activePhoneTargetId = "android-13",
        )
        val zip = ByteArrayOutputStream()
        ChatBackup.write(zip, snapshot, source, exportedAt = 123456L)
        assertTrue(zip.size() > 0)

        val stage = File(temp.root, "stage")
        val pending = ChatBackup.stage(ByteArrayInputStream(zip.toByteArray()), stage)
        assertEquals(123456L, pending.exportedAt)
        assertEquals(1, pending.imageCount)
        assertEquals(1, pending.snapshot.conversations.size)
        val roundTrip = pending.snapshot.conversations.single()
        assertEquals("图片对话", roundTrip.title)
        assertEquals("android-13", pending.snapshot.activePhoneTargetId)
        val restoredUser = roundTrip.messages[0]
        val restoredImage = restoredUser.attachments.first { it.kind == ChatAttachmentKind.IMAGE }
        assertEquals("照片.jpg", restoredImage.name)
        assertEquals(image.length(), restoredImage.sizeBytes)
        assertTrue(restoredImage.path.startsWith(stage.canonicalPath))
        assertEquals("hello", restoredUser.attachments.first { it.kind == ChatAttachmentKind.TEXT }.text)
        assertEquals("看到了", roundTrip.messages[1].text)
        assertEquals(4, roundTrip.messages[1].metrics?.outputTokens)
        assertFalse(File(stage, "orphan.jpg").exists())

        val target = temp.newFolder("live")
        val copied = ChatBackup.copyImages(pending, target)
        assertEquals(1, copied.size)
        val newPath = copied.values.single()
        assertNotEquals(restoredImage.path, newPath)
        assertTrue(File(newPath).name.startsWith("imported_"))
        assertEquals(5, File(newPath).length())
        val rewritten = ChatBackup.withImagePaths(pending.snapshot, copied)
        assertEquals(newPath, rewritten.conversations.single().messages[0].attachments
            .first { it.kind == ChatAttachmentKind.IMAGE }.path)
        // The staging file is untouched, so the import can be retried before discard.
        assertTrue(File(restoredImage.path).isFile)
    }

    @Test
    fun stageRejectsTraversalUnknownFilesAndWrongFormat() {
        val empty = ChatHistorySnapshot(emptyList(), 1L)
        val manifest = backupManifest(empty)
        val stage = File(temp.root, "stage")

        val traversal = zip(
            ChatBackup.MANIFEST to manifest,
            "images/../escape.txt" to byteArrayOf(1),
        )
        assertRejected(traversal, stage)
        assertFalse(File(temp.root, "escape.txt").exists())

        val unknown = zip(
            ChatBackup.MANIFEST to manifest,
            "extra.txt" to byteArrayOf(1),
        )
        assertRejected(unknown, stage)

        val wrongFormat = zip(
            ChatBackup.MANIFEST to JSONObject()
                .put("format", "other")
                .put("version", ChatBackup.VERSION)
                .put("history", JSONObject(ChatHistoryCodec.encode(empty)))
                .toString().toByteArray(),
        )
        assertRejected(wrongFormat, stage)

        val noManifest = zip(ChatBackup.IMAGE_DIR + "a.jpg" to byteArrayOf(1))
        assertRejected(noManifest, stage)
        assertFalse(stage.exists())
    }

    private fun assertRejected(zip: ByteArray, stage: File) {
        try {
            ChatBackup.stage(ByteArrayInputStream(zip), stage)
            fail("backup should have been rejected")
        } catch (_: ChatBackupException) {
            // expected
        }
    }

    private fun backupManifest(snapshot: ChatHistorySnapshot): ByteArray =
        JSONObject()
            .put("format", ChatBackup.FORMAT)
            .put("version", ChatBackup.VERSION)
            .put("exportedAt", 1L)
            .put("history", JSONObject(ChatHistoryCodec.encode(snapshot)))
            .toString()
            .toByteArray()

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
