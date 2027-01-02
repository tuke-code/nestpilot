// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneTaskGuardTest {
    @Test
    fun changedScreenIsVerifiedAndRecordedWithBeforeAfterPreviews() {
        val journal = PhoneActionJournal()
        var screen = "Home"
        val guard = PhoneTaskGuard(screenProbe = { screenJson(screen) }, journal = journal)

        val result = guard.execute("tap_text", """{"text":"Settings"}""") {
            screen = "Settings"
            okJson("已点击「Settings」。")
        }

        assertTrue(JSONObject(result).getBoolean("verified"))
        val entry = journal.snapshot().single()
        assertEquals(1, entry.index)
        assertEquals("tap_text", entry.tool)
        assertEquals("text=Settings", entry.arguments)
        assertEquals("已点击「Settings」。", entry.outcome)
        assertTrue(entry.ok)
        assertEquals(true, entry.verified)
        assertEquals(true, entry.screenChanged)
        assertTrue(entry.beforeScreen.orEmpty().contains("Home"))
        assertTrue(entry.afterScreen.orEmpty().contains("Settings"))
    }

    @Test
    fun threeActionsWithoutAVisibleChangePauseTheTask() {
        val journal = PhoneActionJournal()
        val guard = PhoneTaskGuard(
            screenProbe = { screenJson("Home") },
            journal = journal,
            unchangedLimit = 3,
        )
        repeat(2) {
            val result = guard.execute("tap", """{"x":10,"y":20}""") { okJson("已点击屏幕坐标 (10, 20)。") }
            assertEquals(false, JSONObject(result).getBoolean("screen_changed"))
            assertTrue(JSONObject(result).getString("note").contains("没有变化"))
        }
        val error = assertThrows(PhoneTaskGuardException::class.java) {
            guard.execute("tap", """{"x":10,"y":20}""") { okJson("已点击屏幕坐标 (10, 20)。") }
        }
        assertEquals(PhoneTaskGuard.UNCHANGED_PAUSED, error.message)
        assertEquals(3, journal.snapshot().size)
        val last = journal.snapshot().last()
        assertEquals(false, last.verified)
        assertEquals(false, last.screenChanged)
        assertTrue(last.beforeScreen.orEmpty().contains("Home"))
    }

    @Test
    fun repeatedIdenticalCallsAreRefusedAfterTheLimit() {
        val journal = PhoneActionJournal()
        var screen = 0
        val guard = PhoneTaskGuard(
            screenProbe = { screenJson("Screen $screen") },
            journal = journal,
            repeatLimit = 3,
        )
        repeat(3) {
            guard.execute("open_app", """{"app":"Settings"}""") {
                screen++
                okJson("已打开「Settings」。")
            }
        }
        val error = assertThrows(PhoneTaskGuardException::class.java) {
            guard.execute("open_app", """{"app":"Settings"}""") {
                screen++
                okJson("已打开「Settings」。")
            }
        }
        assertEquals(PhoneTaskGuard.REPEAT_PAUSED, error.message)
        val snapshot = journal.snapshot()
        assertEquals(4, snapshot.size)
        assertFalse(snapshot.last().ok)
        assertEquals(PhoneTaskGuard.REPEAT_OUTCOME, snapshot.last().outcome)
    }

    @Test
    fun repeatedFailedCallsPauseTheTask() {
        val journal = PhoneActionJournal()
        val guard = PhoneTaskGuard(
            screenProbe = { screenJson("Home") },
            journal = journal,
            failureLimit = 3,
        )
        repeat(2) {
            val result = guard.execute("tap_text", """{"text":"Missing"}""") {
                errorJson("没有找到文字「Missing」。")
            }
            assertFalse(JSONObject(result).getBoolean("ok"))
        }
        val error = assertThrows(PhoneTaskGuardException::class.java) {
            guard.execute("tap_text", """{"text":"Missing"}""") {
                errorJson("没有找到文字「Missing」。")
            }
        }
        assertEquals(PhoneTaskGuard.FAILURE_PAUSED, error.message)
        val snapshot = journal.snapshot()
        assertEquals(3, snapshot.size)
        assertFalse(snapshot.last().ok)
        assertEquals("没有找到文字「Missing」。", snapshot.last().outcome)
    }

    @Test
    fun readScreenCanBePolledAndUpdatesTheCachedPreview() {
        val journal = PhoneActionJournal()
        val guard = PhoneTaskGuard(screenProbe = { null }, journal = journal)
        repeat(6) {
            val result = guard.execute("read_screen", "{}") { screenJson("Clock") }
            assertTrue(JSONObject(result).getBoolean("ok"))
        }
        val snapshot = journal.snapshot()
        assertEquals(6, snapshot.size)
        snapshot.forEach {
            assertEquals("read_screen", it.tool)
            assertEquals(true, it.verified)
            assertTrue(it.afterScreen.orEmpty().contains("Clock"))
        }
    }

    @Test
    fun visualOcrElementsParticipateInScreenChanges() {
        val journal = PhoneActionJournal()
        var ocrLabel = "确认"
        val guard = PhoneTaskGuard(screenProbe = { visualScreenJson(ocrLabel) }, journal = journal)
        val result = guard.execute("tap", """{"x":10,"y":20}""") {
            ocrLabel = "完成"
            okJson("已点击屏幕坐标 (10, 20)。")
        }
        assertTrue(JSONObject(result).getBoolean("screen_changed"))
        val entry = journal.snapshot().single()
        assertTrue(entry.beforeScreen.orEmpty().contains("确认"))
        assertTrue(entry.afterScreen.orEmpty().contains("完成"))
    }

    @Test
    fun visualReadArgumentsAreRecordedAndUpdateThePreview() {
        val journal = PhoneActionJournal()
        val guard = PhoneTaskGuard(screenProbe = { null }, journal = journal)
        val result = guard.execute("read_screen", """{"visual":true}""") {
            visualScreenJson("首页")
        }
        assertTrue(JSONObject(result).getBoolean("ok"))
        val entry = journal.snapshot().single()
        assertEquals("读取屏幕（含截图 OCR）", entry.label)
        assertEquals("visual=true", entry.arguments)
        assertTrue(entry.afterScreen.orEmpty().contains("首页"))
    }

    @Test
    fun inputTextArgumentsAreMaskedInTheJournal() {
        val journal = PhoneActionJournal()
        var screen = "Form"
        val guard = PhoneTaskGuard(screenProbe = { screenJson(screen) }, journal = journal)
        val result = guard.execute("input_text", """{"text":"secret-password","append":true}""") {
            screen = "Form filled"
            okJson("已输入文本。")
        }
        assertTrue(JSONObject(result).getBoolean("verified"))
        val entry = journal.snapshot().single()
        assertEquals("text=•••• (15 chars) append=true", entry.arguments)
        assertFalse(entry.arguments.contains("secret"))
    }

    private fun screenJson(vararg labels: String): String {
        val elements = JSONArray()
        labels.forEachIndexed { index, label ->
            elements.put("\"$label\" @(${10 + index * 20},30) 可点")
        }
        return JSONObject()
            .put("ok", true)
            .put("app", "com.example.app")
            .put("elements", elements)
            .toString()
    }

    private fun visualScreenJson(ocrLabel: String): String =
        JSONObject()
            .put("ok", true)
            .put("app", "com.example.app")
            .put("elements", JSONArray().put("\"相同\" @(10,30) 可点"))
            .put("visual_elements", JSONArray().put("\"$ocrLabel\" @(20,40)"))
            .toString()

    private fun okJson(message: String): String =
        JSONObject().put("ok", true).put("message", message).toString()

    private fun errorJson(message: String): String =
        JSONObject().put("ok", false).put("error", message).toString()
}
