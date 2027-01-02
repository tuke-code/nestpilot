// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.nestbox.app.GuestShell
import org.nestbox.app.Vm
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Outcome of one assistant phone-task run. */
enum class TaskRunStatus(val code: String) {
    RUNNING("running"),
    SUCCESS("success"),
    FAILED("failed"),
    CANCELLED("cancelled"),
    INTERRUPTED("interrupted");

    companion object {
        fun fromCode(code: String): TaskRunStatus? = entries.firstOrNull { it.code == code }
    }
}

/** What started a run. */
enum class TaskRunSource(val code: String) {
    CHAT("chat"),
    SCHEDULED("scheduled"),
    WORKFLOW("workflow"),
    CONTINUE("continue");

    companion object {
        fun fromCode(code: String): TaskRunSource? = entries.firstOrNull { it.code == code }
    }
}

/**
 * One persisted phone-task run. [prompt] and [summary] are truncated for the
 * history file; the full conversation remains in chat history. When a failure
 * screenshot exists, [screenshotFile] is a basename inside the private
 * `files/run_screenshots` directory (never a path).
 */
data class TaskRunRecord(
    val id: String,
    val title: String,
    val prompt: String = "",
    val source: TaskRunSource = TaskRunSource.CHAT,
    val scheduleId: String? = null,
    val workflowId: String? = null,
    val conversationId: Long? = null,
    val assistantId: Long? = null,
    val vmId: String? = null,
    val modelLabel: String? = null,
    val status: TaskRunStatus = TaskRunStatus.RUNNING,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val actionCount: Int = 0,
    val summary: String = "",
    val error: String? = null,
    val screenshotFile: String? = null,
) {
    val isTerminal: Boolean get() = status != TaskRunStatus.RUNNING
}

/** Extra context passed from the starter into a run record. */
data class RunRequestInfo(
    val prompt: String,
    val title: String? = null,
    val source: TaskRunSource = TaskRunSource.CHAT,
    val scheduleId: String? = null,
    val workflowId: String? = null,
)

/**
 * JSON codec for `files/pilot_run_history.json`. Kept free of Android
 * dependencies so the limits, recovery and screenshot-name safety rules are
 * covered by JVM tests.
 */
internal object RunHistoryCodec {
    const val VERSION = 1
    const val MAX_RUNS = 100
    const val MAX_TITLE = 80
    const val MAX_PROMPT = 2000
    const val MAX_SUMMARY = 600
    const val MAX_ERROR = 500
    const val INTERRUPTED_ERROR = "应用重启，任务已中断。"

    private val SPACES = Regex("\\s+")
    private val SAFE_SCREENSHOT = Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\.png")

    fun normalizeLine(value: String): String = SPACES.replace(value, " ").trim()

    fun titleFor(prompt: String, fallback: String = "手动任务"): String =
        normalizeLine(prompt).take(MAX_TITLE).ifEmpty { fallback }

    fun summarize(text: String): String = normalizeLine(text).take(MAX_SUMMARY)

    fun truncateError(text: String?): String? =
        text?.let { normalizeLine(it).take(MAX_ERROR) }?.takeIf { it.isNotEmpty() }

    /** Accepts only a plain, app-owned PNG basename; strips any directory part. */
    fun sanitizeScreenshotName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val name = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        if (!SAFE_SCREENSHOT.matches(name) || ".." in name) return null
        return name
    }

    fun encode(records: List<TaskRunRecord>): String {
        val runs = JSONArray()
        records.take(MAX_RUNS).forEach { run ->
            val obj = JSONObject()
                .put("id", run.id.take(120))
                .put("title", titleFor(run.title, "未命名任务"))
                .put("prompt", run.prompt.take(MAX_PROMPT))
                .put("source", run.source.code)
                .put("status", run.status.code)
                .put("startedAt", run.startedAt)
                .put("actionCount", run.actionCount.coerceAtLeast(0))
                .put("summary", run.summary.take(MAX_SUMMARY))
            run.scheduleId?.takeIf { it.isNotBlank() }?.let { obj.put("scheduleId", it) }
            run.workflowId?.takeIf { it.isNotBlank() }?.let { obj.put("workflowId", it) }
            run.conversationId?.let { obj.put("conversationId", it) }
            run.assistantId?.let { obj.put("assistantId", it) }
            run.vmId?.takeIf { it.isNotBlank() }?.let { obj.put("vmId", it) }
            run.modelLabel?.takeIf { it.isNotBlank() }?.let { obj.put("modelLabel", it) }
            run.finishedAt?.let { obj.put("finishedAt", it) }
            truncateError(run.error)?.let { obj.put("error", it) }
            sanitizeScreenshotName(run.screenshotFile)?.let { obj.put("screenshotFile", it) }
            runs.put(obj)
        }
        return JSONObject().put("version", VERSION).put("runs", runs).toString()
    }

    fun decode(raw: String?): List<TaskRunRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        if (root.optInt("version", -1) != VERSION) return emptyList()
        val array = root.optJSONArray("runs") ?: return emptyList()
        val result = ArrayList<TaskRunRecord>()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim().take(120)
            if (id.isEmpty() || !seen.add(id)) continue
            val status = TaskRunStatus.fromCode(obj.optString("status")) ?: continue
            val startedAt = obj.optLong("startedAt", 0L)
            if (startedAt <= 0L) continue
            val prompt = obj.optString("prompt").take(MAX_PROMPT)
            val title = titleFor(obj.optString("title"), titleFor(prompt, "未命名任务"))
            val source = TaskRunSource.fromCode(obj.optString("source")) ?: TaskRunSource.CHAT
            val finishedAt = obj.optLong("finishedAt", 0L).takeIf { it > 0L }
            result += TaskRunRecord(
                id = id,
                title = title,
                prompt = prompt,
                source = source,
                scheduleId = obj.optString("scheduleId").takeIf { it.isNotBlank() },
                workflowId = obj.optString("workflowId").takeIf { it.isNotBlank() },
                conversationId = obj.optLong("conversationId", 0L).takeIf { it > 0L },
                assistantId = obj.optLong("assistantId", 0L).takeIf { it > 0L },
                vmId = obj.optString("vmId").takeIf { it.isNotBlank() },
                modelLabel = obj.optString("modelLabel").takeIf { it.isNotBlank() },
                status = status,
                startedAt = startedAt,
                finishedAt = finishedAt,
                actionCount = obj.optInt("actionCount", 0).coerceAtLeast(0),
                summary = obj.optString("summary").take(MAX_SUMMARY),
                error = truncateError(obj.optString("error")),
                screenshotFile = sanitizeScreenshotName(
                    obj.optString("screenshotFile").takeIf { obj.has("screenshotFile") && !obj.isNull("screenshotFile") },
                ),
            )
        }
        return result.sortedByDescending { it.startedAt }.take(MAX_RUNS)
    }

    /**
     * A run that was still in progress when the app process died cannot still
     * be running. Returns the repaired list and whether anything changed.
     */
    fun reconcileInterrupted(
        records: List<TaskRunRecord>,
        now: Long,
    ): Pair<List<TaskRunRecord>, Boolean> {
        var changed = false
        val repaired = records.map { run ->
            if (run.status != TaskRunStatus.RUNNING) return@map run
            changed = true
            run.copy(
                status = TaskRunStatus.INTERRUPTED,
                finishedAt = run.finishedAt ?: now,
                error = run.error?.takeIf { it.isNotBlank() } ?: INTERRUPTED_ERROR,
            )
        }
        return repaired to changed
    }
}

/** Files and capture for failure screenshots; PNGs stay in app-private storage. */
internal object RunScreenshots {
    private const val TAG = "NestPilotRunShot"
    private const val DIR_NAME = "run_screenshots"
    private const val TIMEOUT_SECONDS = 15L

    fun directory(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME)

    /**
     * Captures the current guest display to `run_screenshots/<runId>.png`.
     * Returns the basename, or null when the VM is stopped or capture failed.
     */
    fun capture(context: Context, containerId: String, runId: String): String? {
        if (runId.isBlank() || runId.any { !(it.isLetterOrDigit() || it in "._-") }) return null
        val app = context.applicationContext
        if (!Vm.isRunning(app, containerId)) return null
        val dir = directory(app).apply { mkdirs() }
        val target = File(dir, "$runId.png")
        val guestName = ".nestpilot-run-${System.nanoTime()}.png"
        val guestPath = "/data/local/tmp/$guestName"
        val hostTemp = File(Vm.containerDir(app, containerId), "root/data/local/tmp/$guestName")
        return try {
            hostTemp.delete()
            val result = GuestShell.run(
                app,
                listOf("/system/bin/screencap", "-p", guestPath),
                TIMEOUT_SECONDS,
                containerId,
            )
            if (result.exitCode != 0 || !hostTemp.isFile || hostTemp.length() == 0L) {
                Log.w(TAG, "screencap failed (exit=${result.exitCode}): ${singleLine(result.output).take(180)}")
                null
            } else {
                hostTemp.copyTo(target, overwrite = true)
                if (target.isFile && target.length() > 0L) target.name else {
                    target.delete()
                    null
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "failure screenshot failed: ${t.javaClass.simpleName}: ${t.message}")
            target.delete()
            null
        } finally {
            hostTemp.delete()
        }
    }
}

/** Atomic JSON file for run history and cleanup of its private screenshots. */
internal class RunHistoryStore(
    context: Context,
    private val file: File = File(context.applicationContext.filesDir, "pilot_run_history.json"),
) {
    private val app = context.applicationContext
    private val directory = RunScreenshots.directory(app)

    fun load(): List<TaskRunRecord> {
        if (!file.isFile) return emptyList()
        val decoded = runCatching { RunHistoryCodec.decode(file.readText()) }.getOrElse {
            Log.w(TAG, "could not read run history", it)
            return emptyList()
        }
        val (runs, changed) = RunHistoryCodec.reconcileInterrupted(decoded, System.currentTimeMillis())
        if (changed) save(runs)
        return runs
    }

    fun save(records: List<TaskRunRecord>) {
        val target = file
        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            target.parentFile?.mkdirs()
            temp.writeText(RunHistoryCodec.encode(records.take(RunHistoryCodec.MAX_RUNS)))
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "could not save run history", t)
            temp.delete()
        }
    }

    fun deleteScreenshot(name: String?) {
        val safe = RunHistoryCodec.sanitizeScreenshotName(name) ?: return
        File(directory, safe).delete()
    }

    fun deleteAllScreenshots() {
        if (!directory.isDirectory) return
        directory.listFiles()?.forEach { it.delete() }
    }

    companion object {
        private const val TAG = "NestPilotRunHistory"
    }
}
