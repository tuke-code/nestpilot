package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AutomationCodecTest {
    @Test
    fun templatesRoundTripAndSkipInvalidEntries() {
        val templates = listOf(
            TaskTemplate("t1", "  每日签到\n", "  打开应用并签到  ", 1234L),
        )
        val raw = AutomationCodec.encodeTemplates(templates)
        val decoded = AutomationCodec.decodeTemplates(raw)
        assertEquals(1, decoded.size)
        assertEquals("每日签到", decoded[0].name)
        assertEquals("打开应用并签到", decoded[0].prompt)
        assertEquals(templates[0].copy(name = "每日签到", prompt = "打开应用并签到"), decoded[0])

        val bad = """[{"id":"","name":"x","prompt":"p"},{"id":"t2","name":" ","prompt":"p"},{"id":"t3","name":"n","prompt":" "}]"""
        assertTrue(AutomationCodec.decodeTemplates(bad).isEmpty())
        assertTrue(AutomationCodec.decodeTemplates("not json").isEmpty())
    }

    @Test
    fun schedulesRoundTripAndSkipBadFields() {
        val first = ScheduledTask(
            id = "s1", templateId = "t1", title = "签到", prompt = "去签到", targetVmId = "android-13",
            hour = 8, minute = 5, repeat = ScheduledTask.REPEAT_DAILY, nextRunAt = 99L, enabled = true,
            createdAt = 10L, lastRunAt = 50L,
        )
        val once = ScheduledTask(
            id = "s2", templateId = null, title = "一次", prompt = "做一次", targetVmId = "android-13",
            hour = 23, minute = 59, repeat = ScheduledTask.REPEAT_ONCE, nextRunAt = 123L, enabled = false,
            createdAt = 11L,
        )
        val decoded = AutomationCodec.decodeSchedules(AutomationCodec.encodeSchedules(listOf(first, once)))
        assertEquals(listOf(first, once), decoded)

        val bad = """[
          {"id":"a","title":"x","prompt":"p","targetVmId":"v","hour":24,"minute":0,"repeat":"daily"},
          {"id":"b","title":"x","prompt":"p","targetVmId":"v","hour":0,"minute":0,"repeat":"weekly"},
          {"id":"c","title":"x","prompt":"p","targetVmId":"","hour":0,"minute":0,"repeat":"daily"}
        ]"""
        assertTrue(AutomationCodec.decodeSchedules(bad).isEmpty())
    }

    @Test
    fun nextScheduledRunIsStrictlyInTheFutureAtLocalMinute() {
        val oldZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
            val day = Calendar.getInstance().apply {
                set(2027, Calendar.JANUARY, 2, 10, 30, 15)
                set(Calendar.MILLISECOND, 0)
            }
            val base = day.timeInMillis
            val laterToday = ScheduledTask.nextScheduledRun(11, 0, base)
            val later = Calendar.getInstance().apply { timeInMillis = laterToday }
            assertEquals(11, later.get(Calendar.HOUR_OF_DAY))
            assertEquals(0, later.get(Calendar.MINUTE))
            assertEquals(2, later.get(Calendar.DAY_OF_MONTH))

            // 10:30 has already started, so the next occurrence is tomorrow.
            val tomorrow = ScheduledTask.nextScheduledRun(10, 30, base)
            val next = Calendar.getInstance().apply { timeInMillis = tomorrow }
            assertEquals(3, next.get(Calendar.DAY_OF_MONTH))
            assertEquals(10, next.get(Calendar.HOUR_OF_DAY))
            assertEquals(30, next.get(Calendar.MINUTE))
            assertTrue(tomorrow > base)
            assertFalse(tomorrow == base)
        } finally {
            TimeZone.setDefault(oldZone)
        }
    }
}
