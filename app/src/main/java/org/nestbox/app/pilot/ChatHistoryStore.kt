// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Conversation history, branches and phone-task checkpoints are stored as a
// small versioned JSON document in the app's private files directory. Writes
// go to a sibling temporary file and are renamed into place so a process
// death cannot leave a half-written history. Attachment images stay in the
// private chat_attachments directory; only their file names are recorded.
package org.nestbox.app.pilot

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal const val CHAT_HISTORY_VERSION = 1

/** Shown in the reply bubble that was still being generated when the app died. */
internal const val INTERRUPTED_REPLY_NOTICE = "应用已重启，上一条回复已中断。请重新发送。"

internal const val CHAT_SAVE_FAILED_NOTICE = "对话保存失败，请检查可用存储空间。"

internal fun interruptedTaskNotice(step: Int): String =
    "应用已重启，任务已中断。发送“继续”可以从第 $step 步接着执行。"

/**
 * A task that was still running when the snapshot was taken. On recovery it
 * becomes a [PhoneTaskResume] checkpoint; it is never resumed automatically,
 * because an action may have been in flight when the process ended.
 */
internal data class ActivePhoneTaskSnapshot(
    val conversationId: Long,
    val containerId: String?,
    val assistantId: Long,
    val task: PhoneTaskUiState,
)

/** Everything needed to restore the chat surface and the one resumable task. */
internal data class ChatHistorySnapshot(
    val conversations: List<ChatConversation>,
    val activeConversationId: Long,
    val activePhoneTargetId: String? = null,
    val checkpoint: PhoneTaskResume? = null,
    val activeTask: ActivePhoneTaskSnapshot? = null,
)

internal data class RestoredChatHistory(
    val snapshot: ChatHistorySnapshot,
    val nextConversationId: Long,
    val nextMessageId: Long,
    /** True when recovery cleaned something and the file should be rewritten. */
    val needsRewrite: Boolean,
)

/**
 * JSON codec and crash-recovery normalisation. [decode] never reports a
 * pending reply as still streaming: no coroutine survived the restart, so it
 * becomes an interrupted reply with a stable, persisted message.
 * The unfinished phone plan becomes the checkpoint that the next “继续”
 * request consumes.
 */
internal object ChatHistoryCodec {
    private const val DEFAULT_TITLE = "新对话"
    private val SPACES = Regex("\\s+")

    fun encode(snapshot: ChatHistorySnapshot): String {
        val root = JSONObject()
        root.put("version", CHAT_HISTORY_VERSION)
        root.put("activeConversationId", snapshot.activeConversationId)
        root.put("activePhoneTargetId", snapshot.activePhoneTargetId ?: JSONObject.NULL)
        val conversations = JSONArray()
        snapshot.conversations.forEach { conversations.put(encodeConversation(it)) }
        root.put("conversations", conversations)
        snapshot.checkpoint?.let { root.put("checkpoint", encodeCheckpoint(it)) }
        snapshot.activeTask?.let { root.put("activeTask", encodeActiveTask(it)) }
        return root.toString()
    }

    /**
     * Parses and repairs a saved document. Returns null when the document is
     * not this schema; individual damaged messages/attachments are skipped
     * instead of discarding every conversation. [attachmentDirectory] is the
     * private directory where image files live after recovery.
     */
    fun decode(raw: String, attachmentDirectory: File): RestoredChatHistory? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (root.longOrNull("version") != CHAT_HISTORY_VERSION.toLong()) return null

        var changed = root.opt("conversations") !is JSONArray
        val conversations = ArrayList<ChatConversation>()
        val seenConversationIds = HashSet<Long>()
        val rawConversations = root.optJSONArray("conversations")
        if (rawConversations != null) {
            for (i in 0 until rawConversations.length()) {
                val item = rawConversations.optJSONObject(i)
                if (item == null) {
                    changed = true
                    continue
                }
                val read = readConversation(item, attachmentDirectory)
                if (read.changed) changed = true
                val conversation = read.conversation ?: continue
                if (!seenConversationIds.add(conversation.id)) {
                    changed = true
                    continue
                }
                conversations += conversation
            }
        }
        if (conversations.isEmpty() && rawConversations != null && rawConversations.length() > 0) {
            changed = true
        }

        val conversationIds = conversations.mapTo(HashSet()) { it.id }
        val checkpointObj = if (root.isNull("checkpoint")) null else root.optJSONObject("checkpoint")
        if (!root.isNull("checkpoint") && checkpointObj == null) changed = true
        val explicit = readCheckpoint(checkpointObj, conversationIds)
        if (explicit.changed) changed = true

        val activeObj = if (root.isNull("activeTask")) null else root.optJSONObject("activeTask")
        if (!root.isNull("activeTask") && activeObj == null) changed = true
        val active = readActiveTask(activeObj, conversationIds)
        if (active.changed) changed = true
        if (active.present) changed = true
        val activeResume = active.value?.toResume()
        val effectiveCheckpoint = activeResume ?: explicit.checkpoint
        if (activeResume != null && explicit.checkpoint != null && activeResume != explicit.checkpoint) {
            changed = true
        }

        var hadPending = false
        val normalized = conversations.map { conversation ->
            val messages = conversation.messages.map { message ->
                if (!message.pending) return@map message
                hadPending = true
                val notice = if (effectiveCheckpoint?.conversationId == conversation.id) {
                    interruptedTaskNotice(effectiveCheckpoint.resumableStep)
                } else {
                    INTERRUPTED_REPLY_NOTICE
                }
                val recoveredText = if (message.text.isBlank()) notice else message.text + "\n\n" + notice
                message.copy(
                    text = recoveredText,
                    pending = false,
                    progress = null,
                    error = true,
                )
            }
            conversation.copy(messages = messages)
        }
        if (hadPending) changed = true

        var activeConversationId = root.longOrNull("activeConversationId")?.takeIf { it > 0 }
        if (activeConversationId == null) {
            changed = true
            activeConversationId = normalized.maxByOrNull { it.updatedAt }?.id ?: 1L
        }

        var targetId = readNullableString(root, "activePhoneTargetId")?.takeIf { it.isNotBlank() }
        if (targetId == null && effectiveCheckpoint?.containerId != null) {
            targetId = effectiveCheckpoint.containerId
            changed = true
        }

        val maxConversationId = maxOf(
            activeConversationId,
            normalized.maxOfOrNull { it.id } ?: 0L,
        )
        val maxMessageId = normalized.asSequence()
            .flatMap { it.messages.asSequence() }
            .maxOfOrNull { it.id }
            ?: 0L

        val snapshot = ChatHistorySnapshot(
            conversations = normalized,
            activeConversationId = activeConversationId,
            activePhoneTargetId = targetId,
            checkpoint = effectiveCheckpoint,
            activeTask = null,
        )
        return RestoredChatHistory(
            snapshot = snapshot,
            nextConversationId = maxConversationId + 1L,
            nextMessageId = maxMessageId + 1L,
            needsRewrite = changed || hadPending || active.present,
        )
    }

    private fun encodeConversation(conversation: ChatConversation): JSONObject {
        val item = JSONObject()
        item.put("id", conversation.id)
        item.put("title", conversation.title)
        item.put("updatedAt", conversation.updatedAt)
        val messages = JSONArray()
        conversation.messages.forEach { messages.put(encodeMessage(it)) }
        item.put("messages", messages)
        return item
    }

    private fun encodeMessage(message: ChatMessage): JSONObject {
        val item = JSONObject()
        item.put("id", message.id)
        item.put("role", message.role.name)
        item.put("text", message.text)
        item.put("pending", message.pending)
        item.put("progress", message.progress ?: JSONObject.NULL)
        item.put("error", message.error)
        val attachments = JSONArray()
        message.attachments.forEach { attachments.put(encodeAttachment(it)) }
        item.put("attachments", attachments)
        message.metrics?.let { item.put("metrics", encodeMetrics(it)) }
        if (message.phoneActions.isNotEmpty()) {
            val actions = JSONArray()
            message.phoneActions.takeLast(PhoneActionJournal.MAX_ENTRIES).forEach {
                actions.put(encodePhoneAction(it))
            }
            item.put("phoneActions", actions)
        }
        return item
    }

    private fun encodePhoneAction(entry: PhoneActionLogEntry): JSONObject {
        val item = JSONObject()
        item.put("index", entry.index)
        item.put("tool", entry.tool)
        item.put("label", entry.label)
        item.put("arguments", entry.arguments)
        item.put("ok", entry.ok)
        item.put("outcome", entry.outcome)
        item.put("verified", entry.verified ?: JSONObject.NULL)
        item.put("screenChanged", entry.screenChanged ?: JSONObject.NULL)
        item.put("beforeScreen", entry.beforeScreen ?: JSONObject.NULL)
        item.put("afterScreen", entry.afterScreen ?: JSONObject.NULL)
        return item
    }

    private fun encodeAttachment(attachment: ChatAttachment): JSONObject {
        val item = JSONObject()
        item.put("id", attachment.id)
        item.put("name", attachment.name)
        item.put("kind", attachment.kind.name)
        item.put("mime", attachment.mime)
        item.put("sizeBytes", attachment.sizeBytes)
        if (attachment.kind == ChatAttachmentKind.IMAGE) {
            item.put("file", File(attachment.path).name)
        } else {
            item.put("text", attachment.text ?: JSONObject.NULL)
        }
        return item
    }

    private fun encodeMetrics(metrics: ChatMetrics): JSONObject {
        val item = JSONObject()
        item.put("elapsedMs", metrics.elapsedMs)
        item.put("firstTokenMs", metrics.firstTokenMs ?: JSONObject.NULL)
        item.put("outputTokens", metrics.outputTokens ?: JSONObject.NULL)
        item.put("modelLabel", metrics.modelLabel ?: JSONObject.NULL)
        item.put("backendLabel", metrics.backendLabel ?: JSONObject.NULL)
        item.put("runtimeNotice", metrics.runtimeNotice ?: JSONObject.NULL)
        return item
    }

    private fun encodeCheckpoint(checkpoint: PhoneTaskResume): JSONObject {
        val item = JSONObject()
        item.put("conversationId", checkpoint.conversationId)
        item.put("containerId", checkpoint.containerId ?: JSONObject.NULL)
        item.put("plan", JSONArray(checkpoint.plan))
        item.put("currentStep", checkpoint.currentStep)
        item.put("assistantId", checkpoint.assistantId ?: JSONObject.NULL)
        item.put("completedActions", checkpoint.completedActions)
        item.put("lastCompletedAction", checkpoint.lastCompletedAction ?: JSONObject.NULL)
        return item
    }

    private fun encodeActiveTask(active: ActivePhoneTaskSnapshot): JSONObject {
        val item = JSONObject()
        item.put("conversationId", active.conversationId)
        item.put("containerId", active.containerId ?: JSONObject.NULL)
        item.put("assistantId", active.assistantId)
        item.put("plan", JSONArray(active.task.plan))
        item.put("currentStep", active.task.currentStep)
        item.put("action", active.task.action)
        item.put("completedActions", active.task.completedActions)
        item.put("lastCompletedAction", active.task.lastCompletedAction ?: JSONObject.NULL)
        return item
    }

    private data class MessageRead(val message: ChatMessage?, val changed: Boolean)

    private fun readConversation(obj: JSONObject, attachmentDirectory: File): ConversationRead {
        var changed = false
        val id = obj.longOrNull("id")
        if (id == null || id <= 0L) return ConversationRead(null, true)
        val title = obj.stringOrNull("title")?.takeIf { it.isNotBlank() }
        if (title == null) changed = true
        val updatedAt = obj.longOrNull("updatedAt")
        if (updatedAt == null || updatedAt < 0L) changed = true
        val rawMessages = obj.optJSONArray("messages")
        if (rawMessages == null) changed = true
        val messages = ArrayList<ChatMessage>()
        val seenMessageIds = HashSet<Long>()
        if (rawMessages != null) {
            for (i in 0 until rawMessages.length()) {
                val item = rawMessages.optJSONObject(i)
                if (item == null) {
                    changed = true
                    continue
                }
                val read = readMessage(item, attachmentDirectory)
                if (read.changed) changed = true
                val message = read.message ?: continue
                if (!seenMessageIds.add(message.id)) {
                    changed = true
                    continue
                }
                messages += message
            }
        }
        if (messages.isEmpty()) return ConversationRead(null, true)
        return ConversationRead(
            ChatConversation(
                id = id,
                title = title ?: DEFAULT_TITLE,
                messages = messages,
                updatedAt = updatedAt?.coerceAtLeast(0L) ?: 0L,
            ),
            changed,
        )
    }

    private data class ConversationRead(val conversation: ChatConversation?, val changed: Boolean)

    private fun readMessage(obj: JSONObject, attachmentDirectory: File): MessageRead {
        var changed = false
        val id = obj.longOrNull("id")
        if (id == null || id <= 0L) return MessageRead(null, true)
        val role = when (obj.stringOrNull("role")) {
            ChatRole.USER.name -> ChatRole.USER
            ChatRole.ASSISTANT.name -> ChatRole.ASSISTANT
            else -> return MessageRead(null, true)
        }
        val text = obj.stringOrNull("text")
        if (text == null) changed = true
        val pending = obj.optBoolean("pending", false)
        val error = obj.optBoolean("error", false)
        val progress = readNullableString(obj, "progress")
        val attachments = ArrayList<ChatAttachment>()
        val rawAttachments = obj.optJSONArray("attachments")
        if (rawAttachments != null) {
            val seenAttachmentIds = HashSet<String>()
            for (i in 0 until rawAttachments.length()) {
                val item = rawAttachments.optJSONObject(i)
                if (item == null) {
                    changed = true
                    continue
                }
                val read = readAttachment(item, attachmentDirectory)
                if (read.changed) changed = true
                val attachment = read.attachment ?: continue
                if (!seenAttachmentIds.add(attachment.id)) {
                    changed = true
                    continue
                }
                attachments += attachment
            }
        } else if (!obj.isNull("attachments")) {
            changed = true
        }
        val metrics = obj.optJSONObject("metrics")?.let { readMetrics(it) }
        if (!obj.isNull("metrics") && obj.optJSONObject("metrics") == null) changed = true
        val phoneActions = ArrayList<PhoneActionLogEntry>()
        val rawActions = obj.optJSONArray("phoneActions")
        if (rawActions != null) {
            for (i in 0 until rawActions.length()) {
                val item = rawActions.optJSONObject(i)
                if (item == null) {
                    changed = true
                    continue
                }
                val read = readPhoneAction(item)
                if (read.changed) changed = true
                read.entry?.let { phoneActions += it }
            }
        } else if (!obj.isNull("phoneActions")) {
            changed = true
        }
        return MessageRead(
            ChatMessage(
                id = id,
                role = role,
                text = text.orEmpty(),
                attachments = attachments,
                pending = pending,
                progress = progress,
                error = error,
                metrics = metrics,
                phoneActions = phoneActions,
            ),
            changed,
        )
    }

    private data class PhoneActionRead(val entry: PhoneActionLogEntry?, val changed: Boolean)

    private fun readPhoneAction(obj: JSONObject): PhoneActionRead {
        var changed = false
        val tool = obj.stringOrNull("tool")?.takeIf { it.isNotBlank() }
            ?: return PhoneActionRead(null, true)
        val index = obj.longOrNull("index")?.coerceIn(0L, 1_000_000L)?.toInt() ?: 0
        if (obj.longOrNull("index") == null) changed = true
        val ok = when (val rawOk = obj.opt("ok")) {
            is Boolean -> rawOk
            else -> {
                changed = true
                false
            }
        }
        fun nullableBool(name: String): Boolean? = when (val value = obj.opt(name)) {
            null, JSONObject.NULL -> null
            is Boolean -> value
            else -> {
                changed = true
                null
            }
        }
        return PhoneActionRead(
            entry = PhoneActionLogEntry(
                index = index,
                tool = tool.take(80),
                label = obj.stringOrNull("label").orEmpty().take(240),
                arguments = obj.stringOrNull("arguments").orEmpty().take(240),
                ok = ok,
                outcome = obj.stringOrNull("outcome").orEmpty().take(500),
                verified = nullableBool("verified"),
                screenChanged = nullableBool("screenChanged"),
                beforeScreen = readNullableString(obj, "beforeScreen")?.take(320),
                afterScreen = readNullableString(obj, "afterScreen")?.take(320),
            ),
            changed = changed,
        )
    }

    private data class AttachmentRead(val attachment: ChatAttachment?, val changed: Boolean)

    private fun readAttachment(obj: JSONObject, attachmentDirectory: File): AttachmentRead {
        var changed = false
        val id = obj.stringOrNull("id")?.takeIf { it.isNotBlank() }
        val name = obj.stringOrNull("name")?.takeIf { it.isNotBlank() }
        val kind = when (obj.stringOrNull("kind")) {
            ChatAttachmentKind.IMAGE.name -> ChatAttachmentKind.IMAGE
            ChatAttachmentKind.TEXT.name -> ChatAttachmentKind.TEXT
            else -> null
        }
        if (id == null || name == null || kind == null) return AttachmentRead(null, true)
        val mime = obj.stringOrNull("mime").orEmpty()
        val storedSize = obj.longOrNull("sizeBytes")?.coerceAtLeast(0L) ?: 0L
        return when (kind) {
            ChatAttachmentKind.IMAGE -> {
                val fileName = obj.stringOrNull("file").orEmpty()
                if (fileName.isEmpty() || File(fileName).name != fileName) {
                    return AttachmentRead(null, true)
                }
                val directory = runCatching { attachmentDirectory.canonicalFile }.getOrDefault(attachmentDirectory)
                val file = runCatching { File(directory, fileName).canonicalFile }.getOrNull()
                    ?: return AttachmentRead(null, true)
                if (file.parentFile != directory || !file.isFile) return AttachmentRead(null, true)
                val size = file.length()
                if (size != storedSize) changed = true
                AttachmentRead(
                    ChatAttachment(
                        id = id,
                        name = name,
                        kind = ChatAttachmentKind.IMAGE,
                        path = file.absolutePath,
                        mime = mime.ifBlank { "image/jpeg" },
                        sizeBytes = size,
                    ),
                    changed,
                )
            }
            ChatAttachmentKind.TEXT -> {
                val text = if (!obj.has("text") || obj.isNull("text")) {
                    changed = true
                    ""
                } else {
                    obj.opt("text") as? String ?: run {
                        changed = true
                        ""
                    }
                }
                AttachmentRead(
                    ChatAttachment(
                        id = id,
                        name = name,
                        kind = ChatAttachmentKind.TEXT,
                        path = "",
                        mime = mime.ifBlank { "text/plain" },
                        sizeBytes = storedSize,
                        text = text,
                    ),
                    changed,
                )
            }
        }
    }

    private fun readMetrics(obj: JSONObject): ChatMetrics = ChatMetrics(
        elapsedMs = obj.longOrNull("elapsedMs")?.coerceAtLeast(0L) ?: 0L,
        firstTokenMs = obj.longOrNull("firstTokenMs"),
        outputTokens = obj.longOrNull("outputTokens")?.toInt(),
        modelLabel = readNullableString(obj, "modelLabel"),
        backendLabel = readNullableString(obj, "backendLabel"),
        runtimeNotice = readNullableString(obj, "runtimeNotice"),
    )

    private data class CheckpointRead(val checkpoint: PhoneTaskResume?, val changed: Boolean)

    private fun readCheckpoint(obj: JSONObject?, conversationIds: Set<Long>): CheckpointRead {
        if (obj == null) return CheckpointRead(null, false)
        var changed = false
        val conversationId = obj.longOrNull("conversationId")
        if (conversationId == null || conversationId <= 0L || conversationId !in conversationIds) {
            return CheckpointRead(null, true)
        }
        val planRead = readPlan(obj.optJSONArray("plan"))
        if (planRead.plan == null) return CheckpointRead(null, true)
        if (planRead.changed) changed = true
        val rawStep = obj.longOrNull("currentStep") ?: return CheckpointRead(null, true)
        val step = rawStep.coerceIn(0L, planRead.plan.size.toLong()).toInt()
        if (step.toLong() != rawStep) changed = true
        val containerId = readNullableString(obj, "containerId")?.takeIf { it.isNotBlank() }
        if (!obj.isNull("containerId") && obj.opt("containerId") !is String) changed = true
        var assistantId = obj.longOrNull("assistantId")?.takeIf { it > 0L }
        if (obj.has("assistantId") && !obj.isNull("assistantId") && assistantId == null) changed = true
        if (assistantId != null && assistantId <= 0L) {
            assistantId = null
            changed = true
        }
        val completedRaw = obj.longOrNull("completedActions")
        val completed = completedRaw?.coerceIn(0L, 1_000_000L)?.toInt() ?: 0
        if (completedRaw == null || completedRaw != completed.toLong()) changed = true
        val lastCompleted = readNullableString(obj, "lastCompletedAction")?.takeIf { it.isNotBlank() }
        if (!obj.isNull("lastCompletedAction") && obj.opt("lastCompletedAction") !is String) changed = true
        return CheckpointRead(
            PhoneTaskResume(
                conversationId = conversationId,
                containerId = containerId,
                plan = planRead.plan,
                currentStep = step,
                assistantId = assistantId,
                completedActions = completed,
                lastCompletedAction = lastCompleted,
            ),
            changed,
        )
    }

    private data class PlanRead(val plan: List<String>?, val changed: Boolean)

    private fun readPlan(array: JSONArray?): PlanRead {
        if (array == null || array.length() !in 1..8) return PlanRead(null, true)
        val plan = ArrayList<String>()
        var changed = false
        for (i in 0 until array.length()) {
            val raw = array.opt(i) as? String ?: return PlanRead(null, true)
            val line = raw.replace(SPACES, " ").trim().take(80)
            if (line.isEmpty()) return PlanRead(null, true)
            if (line != raw) changed = true
            plan += line
        }
        return PlanRead(plan, changed)
    }

    private data class ActiveTaskRead(
        val value: ActivePhoneTaskSnapshot?,
        val changed: Boolean,
        val present: Boolean,
    )

    private fun readActiveTask(obj: JSONObject?, conversationIds: Set<Long>): ActiveTaskRead {
        if (obj == null) return ActiveTaskRead(null, false, false)
        var changed = false
        val conversationId = obj.longOrNull("conversationId")
        if (conversationId == null || conversationId <= 0L || conversationId !in conversationIds) {
            return ActiveTaskRead(null, true, true)
        }
        val assistantId = obj.longOrNull("assistantId")
        if (assistantId == null || assistantId <= 0L) return ActiveTaskRead(null, true, true)
        val planRead = readPlan(obj.optJSONArray("plan"))
        if (planRead.plan == null) return ActiveTaskRead(null, true, true)
        if (planRead.changed) changed = true
        val rawStep = obj.longOrNull("currentStep") ?: return ActiveTaskRead(null, true, true)
        val step = rawStep.coerceIn(0L, planRead.plan.size.toLong()).toInt()
        if (step.toLong() != rawStep) changed = true
        val action = obj.stringOrNull("action").orEmpty()
        if (!obj.has("action")) changed = true
        val completedRaw = obj.longOrNull("completedActions")
        val completed = completedRaw?.coerceIn(0L, 1_000_000L)?.toInt() ?: 0
        if (completedRaw == null || completedRaw != completed.toLong()) changed = true
        val lastCompleted = readNullableString(obj, "lastCompletedAction")?.takeIf { it.isNotBlank() }
        if (!obj.isNull("lastCompletedAction") && obj.opt("lastCompletedAction") !is String) changed = true
        val containerId = readNullableString(obj, "containerId")?.takeIf { it.isNotBlank() }
        if (!obj.isNull("containerId") && obj.opt("containerId") !is String) changed = true
        return ActiveTaskRead(
            ActivePhoneTaskSnapshot(
                conversationId = conversationId,
                containerId = containerId,
                assistantId = assistantId,
                task = PhoneTaskUiState(
                    plan = planRead.plan,
                    currentStep = step,
                    action = action,
                    completedActions = completed,
                    lastCompletedAction = lastCompleted,
                ),
            ),
            changed,
            true,
        )
    }

    private fun ActivePhoneTaskSnapshot.toResume(): PhoneTaskResume = PhoneTaskResume(
        conversationId = conversationId,
        containerId = containerId,
        plan = task.plan,
        currentStep = task.currentStep.coerceIn(0, task.plan.size),
        assistantId = assistantId,
        completedActions = task.completedActions,
        lastCompletedAction = task.lastCompletedAction,
    )

    private fun JSONObject.longOrNull(name: String): Long? = when (val value = opt(name)) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull()
        else -> null
    }

    private fun JSONObject.stringOrNull(name: String): String? = when (val value = opt(name)) {
        null, JSONObject.NULL -> null
        is String -> value
        else -> null
    }

    private fun readNullableString(obj: JSONObject, name: String): String? =
        if (!obj.has(name) || obj.isNull(name)) null else obj.opt(name) as? String
}

/**
 * Reads and atomically replaces the private history file. A file that cannot
 * be parsed is moved aside instead of being overwritten, so no code path can
 * silently destroy the only copy of an unreadable history.
 */
internal class ChatHistoryStore(private val file: File) {
    sealed interface LoadResult {
        data object Empty : LoadResult
        data class Loaded(val history: RestoredChatHistory) : LoadResult
        data class Unreadable(val backup: File?) : LoadResult
    }

    fun load(attachmentDirectory: File): LoadResult {
        if (!file.exists()) return LoadResult.Empty
        if (!file.isFile) return LoadResult.Unreadable(null)
        val raw = try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "could not read chat history", e)
            return LoadResult.Unreadable(null)
        }
        val history = ChatHistoryCodec.decode(raw, attachmentDirectory)
        if (history == null) {
            val backup = archiveUnreadable()
            Log.w(TAG, "chat history was unreadable; copied aside to $backup")
            return LoadResult.Unreadable(backup)
        }
        return LoadResult.Loaded(history)
    }

    @Synchronized
    fun save(snapshot: ChatHistorySnapshot): Boolean {
        val parent = file.parentFile ?: return false
        val tmp = File(parent, file.name + ".tmp")
        return try {
            if (!parent.exists() && !parent.mkdirs()) return false
            val bytes = ChatHistoryCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "could not save chat history", e)
            tmp.delete()
            false
        }
    }

    private fun archiveUnreadable(): File? {
        return try {
            val parent = file.parentFile ?: return null
            var backup = File(parent, "${file.nameWithoutExtension}.unreadable-${System.currentTimeMillis()}.json")
            var suffix = 1
            while (backup.exists()) {
                backup = File(parent, "${file.nameWithoutExtension}.unreadable-${System.currentTimeMillis()}-${suffix++}.json")
            }
            if (file.renameTo(backup)) {
                backup
            } else {
                backup.writeBytes(file.readBytes())
                if (backup.isFile) {
                    file.delete()
                    backup
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not archive unreadable chat history", e)
            null
        }
    }

    private companion object {
        const val TAG = "JiqiaoChatHistory"
    }
}
