// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A validated backup unpacked into a private staging directory, waiting for the user's choice. */
internal data class PendingChatBackup(
    val snapshot: ChatHistorySnapshot,
    val stagingDirectory: File,
    val exportedAt: Long,
    val imageCount: Int,
) {
    fun discard() {
        stagingDirectory.deleteRecursively()
    }
}

internal class ChatBackupException(message: String) : Exception(message)

/**
 * Portable chat backup: one manifest with the same JSON the app stores plus
 * the referenced image files. Text attachments already live in the JSON.
 *
 * Import is two-phase: [stage] validates and extracts into a private staging
 * directory, then [copyImages] places images into the live attachment
 * directory with fresh names. A failed or abandoned import never overwrites
 * an existing image or touches the live conversation state.
 */
internal object ChatBackup {
    const val FORMAT = "jiqiao-chat-backup"
    const val VERSION = 1
    const val MANIFEST = "backup.json"
    const val IMAGE_DIR = "images/"
    private const val MAX_ENTRIES = 1000
    private const val MAX_MANIFEST_BYTES = 16L * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 256L * 1024 * 1024

    fun write(
        output: OutputStream,
        snapshot: ChatHistorySnapshot,
        attachmentDirectory: File,
        exportedAt: Long,
    ) {
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            val manifest = JSONObject()
                .put("format", FORMAT)
                .put("version", VERSION)
                .put("exportedAt", exportedAt)
                .put("app", "Jiqiao $PILOT_VERSION")
                .put("history", JSONObject(ChatHistoryCodec.encode(snapshot)))
            zip.putNextEntry(ZipEntry(MANIFEST).apply { time = exportedAt })
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            val directory = runCatching { attachmentDirectory.canonicalFile }.getOrDefault(attachmentDirectory)
            val names = snapshot.conversations.asSequence()
                .flatMap { it.messages.asSequence() }
                .flatMap { it.attachments.asSequence() }
                .filter { it.kind == ChatAttachmentKind.IMAGE }
                .map { File(it.path).name }
                .filter { it.isNotBlank() }
                .toCollection(LinkedHashSet())
                .sorted()
            for (name in names) {
                if (name == "." || name == ".." || name != File(name).name) continue
                val source = runCatching { File(directory, name).canonicalFile }.getOrNull() ?: continue
                if (source.parentFile != directory || !source.isFile) continue
                zip.putNextEntry(ZipEntry(IMAGE_DIR + name).apply { time = exportedAt })
                source.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.finish()
        }
    }

    /** Reads a backup into [stagingDirectory]. Throws [ChatBackupException] on invalid input. */
    fun stage(input: InputStream, stagingDirectory: File): PendingChatBackup {
        stagingDirectory.deleteRecursively()
        if (!stagingDirectory.mkdirs()) throw ChatBackupException("无法创建备份解压目录。")
        try {
            val staging = stagingDirectory.canonicalFile
            var manifestBytes: ByteArray? = null
            val seenImages = HashSet<String>()
            var entries = 0
            var totalBytes = 0L
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) throw ChatBackupException("备份包含的文件过多。")
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }
                    val name = entry.name
                    when {
                        name == MANIFEST -> {
                            if (manifestBytes != null) throw ChatBackupException("备份包含重复的清单。")
                            val out = java.io.ByteArrayOutputStream()
                            val read = copyLimited(zip, out, MAX_MANIFEST_BYTES, MAX_TOTAL_BYTES, totalBytes)
                            totalBytes = read.second
                            manifestBytes = out.toByteArray()
                        }
                        name.startsWith(IMAGE_DIR) -> {
                            val base = name.removePrefix(IMAGE_DIR)
                            if (!safeFileName(base)) {
                                throw ChatBackupException("备份中包含不安全的图片路径。")
                            }
                            if (!seenImages.add(base)) throw ChatBackupException("备份包含重复的图片。")
                            val dest = runCatching { File(staging, base).canonicalFile }.getOrNull()
                            if (dest == null || dest.parentFile != staging) {
                                throw ChatBackupException("备份中包含不安全的图片路径。")
                            }
                            dest.outputStream().buffered().use { out ->
                                val read = copyLimited(zip, out, MAX_IMAGE_BYTES, MAX_TOTAL_BYTES, totalBytes)
                                totalBytes = read.second
                            }
                        }
                        else -> throw ChatBackupException("备份包含不支持的文件：$name")
                    }
                    zip.closeEntry()
                }
            }
            val bytes = manifestBytes ?: throw ChatBackupException("备份缺少对话清单。")
            val root = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
                ?: throw ChatBackupException("备份清单已损坏。")
            if (root.optString("format") != FORMAT) throw ChatBackupException("这不是机巧的聊天备份。")
            if (root.optInt("version", 0) != VERSION) throw ChatBackupException("这个备份版本暂不支持。")
            val history = root.optJSONObject("history") ?: throw ChatBackupException("备份缺少对话内容。")
            val restored = ChatHistoryCodec.decode(history.toString(), staging)
                ?: throw ChatBackupException("备份中的对话格式无效。")
            val snapshot = restored.snapshot
            val referenced = snapshot.conversations.asSequence()
                .flatMap { it.messages.asSequence() }
                .flatMap { it.attachments.asSequence() }
                .filter { it.kind == ChatAttachmentKind.IMAGE }
                .map { File(it.path).name }
                .toSet()
            staging.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in referenced) file.delete()
            }
            val imageCount = referenced.count { File(staging, it).isFile }
            return PendingChatBackup(
                snapshot = snapshot,
                stagingDirectory = staging,
                exportedAt = root.optLong("exportedAt", 0L),
                imageCount = imageCount,
            )
        } catch (e: Exception) {
            stagingDirectory.deleteRecursively()
            if (e is ChatBackupException) throw e
            throw ChatBackupException("无法读取这个备份：${e.message ?: "文件已损坏"}")
        }
    }

    /**
     * Copies every image referenced by [PendingChatBackup.snapshot] into
     * [targetDirectory] under a fresh name. Returns old path -> new path.
     * On failure every copy made by this call is removed.
     */
    fun copyImages(pending: PendingChatBackup, targetDirectory: File): Map<String, String> {
        val staging = runCatching { pending.stagingDirectory.canonicalFile }.getOrElse { throw ChatBackupException("备份临时目录不可读。") }
        if (!targetDirectory.exists() && !targetDirectory.mkdirs()) {
            throw ChatBackupException("无法创建图片目录。")
        }
        val target = runCatching { targetDirectory.canonicalFile }.getOrElse { throw ChatBackupException("图片目录不可读。") }
        val sources = pending.snapshot.conversations.asSequence()
            .flatMap { it.messages.asSequence() }
            .flatMap { it.attachments.asSequence() }
            .filter { it.kind == ChatAttachmentKind.IMAGE }
            .map { it.path }
            .toCollection(LinkedHashSet())
        val copied = LinkedHashMap<String, String>()
        try {
            for (oldPath in sources) {
                val source = runCatching { File(oldPath).canonicalFile }.getOrNull()
                if (source == null || source.parentFile != staging || !source.isFile) {
                    throw ChatBackupException("备份中的图片缺失。")
                }
                val dest = File(target, "imported_${UUID.randomUUID()}.jpg")
                source.copyTo(dest, overwrite = false)
                copied[oldPath] = dest.absolutePath
            }
            return copied
        } catch (e: Exception) {
            copied.values.forEach { runCatching { File(it).delete() } }
            if (e is ChatBackupException) throw e
            throw ChatBackupException("写入导入的图片失败：${e.message ?: "存储空间不足"}")
        }
    }

    /** Rewrites image attachment paths after [copyImages]. */
    fun withImagePaths(snapshot: ChatHistorySnapshot, copied: Map<String, String>): ChatHistorySnapshot {
        if (copied.isEmpty()) return snapshot
        return snapshot.copy(
            conversations = snapshot.conversations.map { conversation ->
                conversation.copy(
                    messages = conversation.messages.map { message ->
                        message.copy(
                            attachments = message.attachments.map { attachment ->
                                if (attachment.kind == ChatAttachmentKind.IMAGE) {
                                    copied[attachment.path]?.let { attachment.copy(path = it) } ?: attachment
                                } else {
                                    attachment
                                }
                            },
                        )
                    },
                )
            },
        )
    }

    private fun safeFileName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && name == File(name).name &&
            name.none { it == '/' || it == '\\' || it == '\u0000' }

    private fun copyLimited(
        input: InputStream,
        output: OutputStream,
        perEntryLimit: Long,
        totalLimit: Long,
        already: Long,
    ): Pair<Long, Long> {
        var entryBytes = 0L
        var total = already
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            entryBytes += n
            total += n
            if (entryBytes > perEntryLimit) throw ChatBackupException("备份中的单个文件过大。")
            if (total > totalLimit) throw ChatBackupException("备份内容过大。")
            output.write(buffer, 0, n)
        }
        return entryBytes to total
    }
}

/** Suggested `.zip` name for the system document picker. */
internal fun chatBackupFileName(now: Long = System.currentTimeMillis()): String {
    val format = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }
    return "jiqiao-backup-${format.format(Date(now))}.zip"
}
