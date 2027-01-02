// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunHistoryTest {
    @Test
    fun roundTripsAFailedScheduledRun() {
        val run = TaskRunRecord(
            id = "run-1",
            title = "设置检查",
            prompt = "打开设置，查看电池",
            source = TaskRunSource.SCHEDULED,
            scheduleId = "sch-1",
            conversationId = 7L,
            assistantId = 42L,
            vmId = "android-14-nestbox",
            modelLabel = "Local model",
            status = TaskRunStatus.FAILED,
            startedAt = 1_000L,
            finishedAt = 2_500L,
            actionCount = 3,
            summary = "没有找到文字设置",
            error = "没有找到文字设置。",
            screenshotFile = "run-1.png",
        )
        val decoded = RunHistoryCodec.decode(RunHistoryCodec.encode(listOf(run)))
        assertEquals(listOf(run), decoded)
    }

    @Test
    fun truncatesLongFieldsAndSanitizesScreenshotNames() {
        val run = TaskRunRecord(
            id = "run-long",
            title = "a".repeat(200),
            prompt = "p".repeat(5_000),
            status = TaskRunStatus.SUCCESS,
            startedAt = 1L,
            summary = "s".repeat(1_000),
            error = "e".repeat(1_000),
            screenshotFile = "../../evil.png",
        )
        val root = JSONObject(RunHistoryCodec.encode(listOf(run)))
        val encoded = root.getJSONArray("runs").getJSONObject(0)
        assertEquals("evil.png", encoded.optString("screenshotFile"))
        val decoded = RunHistoryCodec.decode(root.toString()).single()
        assertEquals(RunHistoryCodec.MAX_TITLE, decoded.title.length)
        assertEquals(RunHistoryCodec.MAX_PROMPT, decoded.prompt.length)
        assertEquals(RunHistoryCodec.MAX_SUMMARY, decoded.summary.length)
        assertEquals(RunHistoryCodec.MAX_ERROR, decoded.error!!.length)
        assertEquals("evil.png", decoded.screenshotFile)
        assertNull(RunHistoryCodec.sanitizeScreenshotName("notes.txt"))
        assertNull(RunHistoryCodec.sanitizeScreenshotName("bad name.png"))
        assertNull(RunHistoryCodec.sanitizeScreenshotName("..png"))
        assertNull(RunHistoryCodec.sanitizeScreenshotName(null))
        assertEquals("shot.png", RunHistoryCodec.sanitizeScreenshotName("C:\\tmp\\shot.png"))
    }

    @Test
    fun skipsUnknownStatusesAndDuplicateOrBrokenIds() {
        val runs = JSONArray()
            .put(JSONObject().put("id", "a").put("title", "first").put("status", "running").put("startedAt", 100))
            .put(JSONObject().put("id", "a").put("title", "duplicate").put("status", "success").put("startedAt", 200))
            .put(JSONObject().put("id", "b").put("title", "unknown").put("status", "weird").put("startedAt", 300))
            .put(JSONObject().put("id", "c").put("title", "no-time").put("status", "failed").put("startedAt", 0))
        val raw = JSONObject().put("version", 1).put("runs", runs).toString()
        val decoded = RunHistoryCodec.decode(raw)
        assertEquals(listOf("a"), decoded.map { it.id })
        assertEquals("first", decoded.single().title)
        assertEquals(TaskRunStatus.RUNNING, decoded.single().status)
        assertTrue(RunHistoryCodec.decode("""{"version":99,"runs":[]}""").isEmpty())
        assertTrue(RunHistoryCodec.decode("not json").isEmpty())
    }

    @Test
    fun runningRunsBecomeInterruptedAfterRestart() {
        val running = TaskRunRecord(
            id = "run-running",
            title = "进行中",
            status = TaskRunStatus.RUNNING,
            startedAt = 10L,
        )
        val done = running.copy(id = "run-done", status = TaskRunStatus.SUCCESS, finishedAt = 20L)
        val (repaired, changed) = RunHistoryCodec.reconcileInterrupted(listOf(running, done), 500L)
        assertTrue(changed)
        assertEquals(TaskRunStatus.INTERRUPTED, repaired[0].status)
        assertEquals(500L, repaired[0].finishedAt)
        assertEquals(RunHistoryCodec.INTERRUPTED_ERROR, repaired[0].error)
        assertEquals(done, repaired[1])
        val (again, changedAgain) = RunHistoryCodec.reconcileInterrupted(repaired, 600L)
        assertFalse(changedAgain)
        assertEquals(repaired, again)
    }

    @Test
    fun titleSummaryAndLimitsAreStable() {
        assertEquals("手动任务", RunHistoryCodec.titleFor(" \n \t "))
        assertEquals("hello world", RunHistoryCodec.titleFor("hello\nworld"))
        assertEquals(80, RunHistoryCodec.titleFor("x".repeat(200)).length)
        assertEquals("a b", RunHistoryCodec.summarize(" a\n b "))
        assertEquals(600, RunHistoryCodec.summarize("y".repeat(1_000)).length)

        val runs = JSONArray()
        repeat(RunHistoryCodec.MAX_RUNS + 5) { index ->
            runs.put(
                JSONObject()
                    .put("id", "run-$index")
                    .put("title", "T$index")
                    .put("status", "success")
                    .put("startedAt", 1_000 + index),
            )
        }
        val decoded = RunHistoryCodec.decode(JSONObject().put("version", 1).put("runs", runs).toString())
        assertEquals(RunHistoryCodec.MAX_RUNS, decoded.size)
        assertEquals("run-104", decoded.first().id)
        assertEquals("run-5", decoded.last().id)
    }
}
