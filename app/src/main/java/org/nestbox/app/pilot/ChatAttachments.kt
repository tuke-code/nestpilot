// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Attachment import for chat. Images are decoded with EXIF orientation applied,
// scaled to at most 1280 px and stored as JPEG in app-private storage. Text
// files are read as UTF-8 (up to 256 KiB) and kept with the persisted chat
// message that references them.
package org.nestbox.app.pilot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

class AttachmentImportException(message: String) : Exception(message)

object ChatAttachments {
    private const val MAX_TEXT_BYTES = 256 * 1024
    private const val MAX_IMAGE_DIMENSION = 1280
    private const val JPEG_QUALITY = 86
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "json", "jsonl", "csv", "tsv", "xml", "yaml", "yml",
        "log", "ini", "conf", "cfg", "properties", "js", "jsx", "ts", "tsx", "kt", "kts",
        "java", "py", "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb", "php", "sh", "bash",
        "zsh", "sql", "html", "htm", "css", "gradle", "toml",
    )

    fun directory(context: Context): File = File(context.filesDir, "chat_attachments")

    /**
     * Removes image files that no persisted message references. Called only
     * after a clean history load, while no draft is being edited.
     */
    fun pruneUnreferenced(context: Context, keepPaths: Set<String>) {
        pruneUnreferenced(directory(context), keepPaths)
    }

    /** Same as [pruneUnreferenced], for a supplied private attachment directory. */
    fun pruneUnreferenced(dir: File, keepPaths: Set<String>) {
        if (!dir.isDirectory) return
        val directory = runCatching { dir.canonicalFile }.getOrDefault(dir)
        val keep = keepPaths.mapNotNull { path ->
            runCatching { File(path).canonicalFile }.getOrNull()
        }.toSet()
        dir.listFiles()?.forEach { file ->
            val canonical = runCatching { file.canonicalFile }.getOrNull()
            if (file.isFile && (canonical == null || canonical.parentFile != directory || canonical !in keep)) {
                file.delete()
            }
        }
    }

    suspend fun delete(attachment: ChatAttachment) {
        if (attachment.kind != ChatAttachmentKind.IMAGE) return
        withContext(Dispatchers.IO) {
            val file = File(attachment.path)
            if (file.exists()) file.delete()
        }
    }

    suspend fun importUri(context: Context, uri: Uri): ChatAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val name = displayName(context, uri)
        val extension = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (mime.startsWith("image/") || extension in IMAGE_EXTENSIONS) {
            importImageUri(context, uri, name)
        } else if (isTextLike(mime, extension)) {
            importTextUri(context, uri, name)
        } else {
            throw AttachmentImportException("目前只支持图片和文本文件（如 txt、md、json、csv、代码文件）。")
        }
    }

    suspend fun importCameraBitmap(context: Context, bitmap: Bitmap): ChatAttachment =
        withContext(Dispatchers.IO) {
            val scaled = scaleDown(bitmap, MAX_IMAGE_DIMENSION)
            val file = File(directory(context).apply { mkdirs() }, "camera_${UUID.randomUUID()}.jpg")
            FileOutputStream(file).use { output ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                    file.delete()
                    throw AttachmentImportException("无法保存拍摄的照片。")
                }
            }
            if (scaled !== bitmap) scaled.recycle()
            ChatAttachment(
                id = "att-${UUID.randomUUID()}",
                name = "拍照_${System.currentTimeMillis()}.jpg",
                kind = ChatAttachmentKind.IMAGE,
                path = file.absolutePath,
                mime = "image/jpeg",
                sizeBytes = file.length(),
            )
        }

    private fun importImageUri(context: Context, uri: Uri, name: String): ChatAttachment {
        val bitmap = try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val max = maxOf(w, h)
                if (max > MAX_IMAGE_DIMENSION) {
                    val scale = MAX_IMAGE_DIMENSION.toFloat() / max.toFloat()
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                }
            }
        } catch (_: Throwable) {
            throw AttachmentImportException("无法读取这张图片：$name")
        }
        val scaled = scaleDown(bitmap, MAX_IMAGE_DIMENSION)
        val file = File(directory(context).apply { mkdirs() }, "image_${UUID.randomUUID()}.jpg")
        FileOutputStream(file).use { output ->
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                file.delete()
                throw AttachmentImportException("无法保存图片：$name")
            }
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return ChatAttachment(
            id = "att-${UUID.randomUUID()}",
            name = name,
            kind = ChatAttachmentKind.IMAGE,
            path = file.absolutePath,
            mime = "image/jpeg",
            sizeBytes = file.length(),
        )
    }

    private fun importTextUri(context: Context, uri: Uri, name: String): ChatAttachment {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_TEXT_BYTES) {
                        throw AttachmentImportException("文本附件最大 256 KB，请选择更小的文件。")
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            } ?: throw AttachmentImportException("无法打开文件：$name")
        } catch (e: AttachmentImportException) {
            throw e
        } catch (_: Exception) {
            throw AttachmentImportException("无法读取文件：$name")
        }
        if (bytes.take(4096).any { it == 0.toByte() }) {
            throw AttachmentImportException("这个文件不是文本文件，目前仅支持图片和文本。")
        }
        val text = String(bytes, Charsets.UTF_8)
        return ChatAttachment(
            id = "att-${UUID.randomUUID()}",
            name = name,
            kind = ChatAttachmentKind.TEXT,
            path = "",
            mime = "text/plain",
            sizeBytes = bytes.size.toLong(),
            text = text,
        )
    }

    private fun displayName(context: Context, uri: Uri): String {
        var name: String? = null
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val index = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = c.getString(index)
                }
            }
        } catch (_: Exception) {
        }
        return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "附件"
    }

    private fun isTextLike(mime: String, extension: String): Boolean {
        if (extension in TEXT_EXTENSIONS) return true
        if (mime.startsWith("text/")) return true
        return mime in setOf(
            "application/json",
            "application/xml",
            "application/javascript",
            "application/x-javascript",
            "application/x-yaml",
            "application/yaml",
            "application/x-sh",
        )
    }

    private fun scaleDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val max = maxOf(bitmap.width, bitmap.height)
        if (max <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / max.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    /** Small preview for Compose; use in remember(path) to avoid decoding each frame. */
    fun preview(path: String, maxDimension: Int = 360): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
    }
}
