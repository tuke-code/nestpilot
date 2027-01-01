// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/** A reusable instruction saved by the user. */
data class TaskTemplate(
    val id: String,
    val name: String,
    val prompt: String,
    val createdAt: Long,
)

/**
 * A prompt that runs on a virtual phone at [hour]:[minute]. A one-time task
 * runs at [nextRunAt] and is disabled afterwards; a daily task is rescheduled
 * for the next day after it runs.
 */
data class ScheduledTask(
    val id: String,
    val templateId: String?,
    val title: String,
    val prompt: String,
    val targetVmId: String,
    val hour: Int,
    val minute: Int,
    val repeat: String,
    val nextRunAt: Long,
    val enabled: Boolean,
    val createdAt: Long,
    val lastRunAt: Long? = null,
) {
    val isDaily: Boolean get() = repeat == REPEAT_DAILY

    companion object {
        const val REPEAT_ONCE = "once"
        const val REPEAT_DAILY = "daily"
        val REPEATS = listOf(REPEAT_ONCE, REPEAT_DAILY)

        /** The next local-time occurrence of [hour]:[minute], strictly after [from]. */
        fun nextScheduledRun(hour: Int, minute: Int, from: Long): Long {
            val calendar = Calendar.getInstance().apply {
                timeInMillis = from
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (calendar.timeInMillis <= from) calendar.add(Calendar.DAY_OF_YEAR, 1)
            return calendar.timeInMillis
        }
    }
}

/** JSON for the small automation stores, kept separate from Android for JVM tests. */
internal object AutomationCodec {
    const val MAX_TEMPLATE_NAME = 60
    const val MAX_TEMPLATE_PROMPT = 4000
    const val MAX_TEMPLATES = 50
    const val MAX_SCHEDULES = 50

    fun normalizeName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(MAX_TEMPLATE_NAME)

    fun encodeTemplates(templates: List<TaskTemplate>): String {
        val array = JSONArray()
        for (template in templates) {
            array.put(
                JSONObject()
                    .put("id", template.id)
                    .put("name", template.name)
                    .put("prompt", template.prompt)
                    .put("createdAt", template.createdAt),
            )
        }
        return array.toString()
    }

    fun decodeTemplates(raw: String?): List<TaskTemplate> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = ArrayList<TaskTemplate>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val name = normalizeName(obj.optString("name"))
            val prompt = obj.optString("prompt").trim().take(MAX_TEMPLATE_PROMPT)
            if (name.isEmpty() || prompt.isEmpty()) continue
            if (result.any { it.id == id }) continue
            result += TaskTemplate(
                id = id,
                name = name,
                prompt = prompt,
                createdAt = obj.optLong("createdAt", 0L).coerceAtLeast(0L),
            )
        }
        return result
    }

    fun encodeSchedules(tasks: List<ScheduledTask>): String {
        val array = JSONArray()
        for (task in tasks) {
            val obj = JSONObject()
                .put("id", task.id)
                .put("title", task.title)
                .put("prompt", task.prompt)
                .put("targetVmId", task.targetVmId)
                .put("hour", task.hour)
                .put("minute", task.minute)
                .put("repeat", task.repeat)
                .put("nextRunAt", task.nextRunAt)
                .put("enabled", task.enabled)
                .put("createdAt", task.createdAt)
            task.templateId?.let { obj.put("templateId", it) }
            task.lastRunAt?.let { obj.put("lastRunAt", it) }
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeSchedules(raw: String?): List<ScheduledTask> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = ArrayList<ScheduledTask>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = normalizeName(obj.optString("title"))
            val prompt = obj.optString("prompt").trim().take(MAX_TEMPLATE_PROMPT)
            val targetVmId = obj.optString("targetVmId").trim()
            val hour = obj.optInt("hour", -1)
            val minute = obj.optInt("minute", -1)
            val repeat = obj.optString("repeat")
            if (title.isEmpty() || prompt.isEmpty() || targetVmId.isEmpty()) continue
            if (hour !in 0..23 || minute !in 0..59 || repeat !in ScheduledTask.REPEATS) continue
            if (result.any { it.id == id }) continue
            result += ScheduledTask(
                id = id,
                templateId = obj.optString("templateId").takeIf { it.isNotBlank() },
                title = title,
                prompt = prompt,
                targetVmId = targetVmId,
                hour = hour,
                minute = minute,
                repeat = repeat,
                nextRunAt = obj.optLong("nextRunAt", 0L),
                enabled = obj.optBoolean("enabled", true),
                createdAt = obj.optLong("createdAt", 0L),
                lastRunAt = obj.optLong("lastRunAt", 0L).takeIf { it > 0L },
            )
        }
        return result
    }
}

/** SharedPreferences-backed task templates and schedules. */
class AutomationStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pilot_automation", Context.MODE_PRIVATE)

    fun loadTemplates(): List<TaskTemplate> = AutomationCodec.decodeTemplates(prefs.getString(KEY_TEMPLATES, null))
    fun saveTemplates(templates: List<TaskTemplate>) {
        prefs.edit().putString(KEY_TEMPLATES, AutomationCodec.encodeTemplates(templates)).apply()
    }

    fun loadSchedules(): List<ScheduledTask> = AutomationCodec.decodeSchedules(prefs.getString(KEY_SCHEDULES, null))
    fun saveSchedules(tasks: List<ScheduledTask>) {
        prefs.edit().putString(KEY_SCHEDULES, AutomationCodec.encodeSchedules(tasks)).apply()
    }

    companion object {
        private const val KEY_TEMPLATES = "templates"
        private const val KEY_SCHEDULES = "schedules"
    }
}

/**
 * Schedules enabled tasks with AlarmManager. Alarms launch [PilotActivity]
 * through a getActivity PendingIntent, so an alarm firing at its time can
 * start the activity and run the task in the foreground.
 */
object ScheduleAlarms {
    const val EXTRA_SCHEDULE_ID = "org.nestbox.app.pilot.scheduled_task"
    private const val TAG = "JiqiaoSchedule"

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    fun schedule(context: Context, task: ScheduledTask): Boolean {
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (!task.enabled) {
            cancel(context, task.id)
            return false
        }
        val now = System.currentTimeMillis()
        val trigger = if (task.isDaily) {
            ScheduledTask.nextScheduledRun(task.hour, task.minute, now)
        } else {
            task.nextRunAt
        }
        if (trigger <= now) {
            cancel(context, task.id)
            return false
        }
        val pending = PendingIntent.getActivity(
            context,
            task.id.hashCode(),
            launchIntent(context, task.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            if (canScheduleExact(context)) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            }
            return true
        } catch (e: SecurityException) {
            Log.w(TAG, "exact alarm refused; scheduling an inexact one", e)
            return try {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                true
            } catch (e2: Exception) {
                Log.w(TAG, "could not schedule ${task.id}", e2)
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not schedule ${task.id}", e)
            return false
        }
    }

    fun cancel(context: Context, taskId: String) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            launchIntent(context, taskId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pending != null) {
            alarms.cancel(pending)
            pending.cancel()
        }
    }

    fun rescheduleAll(context: Context, tasks: List<ScheduledTask>) {
        for (task in tasks) schedule(context, task)
    }

    private fun launchIntent(context: Context, taskId: String): Intent =
        Intent(context, PilotActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            data = Uri.Builder().scheme("jiqiao").authority("schedule").appendPath(taskId).build()
            putExtra(EXTRA_SCHEDULE_ID, taskId)
        }
}

/** Restores alarms after reboot, clock/time-zone changes and app updates. */
class ScheduleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                val tasks = AutomationStore(context).loadSchedules()
                ScheduleAlarms.rescheduleAll(context, tasks)
            }
        }
    }
}
