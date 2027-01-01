// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneTaskProgressTest {
    @Test
    fun reporterPublishesPlanAndActionsThenClearsTheHud() {
        val states = mutableListOf<PhoneTaskUiState?>()
        val reporter = PhoneTaskReporter { states += it }
        assertTrue(states.isEmpty())

        val plan = listOf("打开设置", "进入 Wi-Fi", "打开开关")
        reporter.updatePlan(plan, 1)
        assertEquals(1, states.size)
        assertEquals(plan, states.last()!!.plan)
        assertEquals(1, states.last()!!.currentStep)

        reporter.beginAction("正在操作虚拟手机：点击屏幕")
        reporter.completeAction()
        assertEquals("正在操作虚拟手机：点击屏幕", states.last()!!.action)
        assertEquals(1, states.last()!!.completedActions)
        assertEquals("正在操作虚拟手机：点击屏幕", states.last()!!.lastCompletedAction)

        reporter.finish()
        assertNull(states.last())
        val countAfterFinish = states.size
        reporter.finish()
        assertEquals(countAfterFinish, states.size)
    }

    @Test
    fun firstPhoneActionShowsTheHudWithoutAPlan() {
        val states = mutableListOf<PhoneTaskUiState?>()
        val reporter = PhoneTaskReporter { states += it }
        reporter.beginAction("正在读取虚拟手机界面")
        assertTrue(states.single()!!.plan.isEmpty())
        assertEquals("正在读取虚拟手机界面", states.single()!!.action)
        reporter.completeAction()
        assertEquals(1, states.last()!!.completedActions)
    }

    @Test
    fun planToolValidatesStepsAndCurrentStep() {
        val states = mutableListOf<PhoneTaskUiState?>()
        val reporter = PhoneTaskReporter { states += it }
        val ok = JSONObject(
            TaskPlanTool.handle(
                """{"steps":["打开网易云","搜索歌曲","点击播放"],"current":2}""",
                reporter,
            ),
        )
        assertTrue(ok.getBoolean("ok"))
        assertEquals(3, ok.getJSONArray("steps").length())
        assertEquals(2, ok.getInt("current"))
        assertEquals(2, states.last()!!.currentStep)

        TaskPlanTool.handle("""{"steps":["a","b"],"current":99}""", reporter)
        assertEquals(2, states.last()!!.currentStep)

        assertFalse(
            JSONObject(TaskPlanTool.handle("""{"steps":[],"current":0}""", reporter))
                .getBoolean("ok"),
        )
        val tooMany = (1..9).joinToString(",") { "\"步骤$it\"" }
        assertFalse(
            JSONObject(TaskPlanTool.handle("""{"steps":[$tooMany],"current":1}""", reporter))
                .getBoolean("ok"),
        )
        assertFalse(
            JSONObject(TaskPlanTool.handle("""{"steps":[1,2],"current":1}""", reporter))
                .getBoolean("ok"),
        )
        assertFalse(JSONObject(TaskPlanTool.handle("not json", reporter)).getBoolean("ok"))
    }

    @Test
    fun agentToolSchemasIncludePlanAndPowerToolsExactlyOnce() {
        val names = AGENT_TOOL_JSONS.map { JSONObject(it).getString("name") }
        assertEquals(11, names.size)
        assertEquals(names.size, names.toSet().size)
        assertTrue("set_task_plan" in names)
        assertTrue("vm_power" in names)
        val plan = JSONObject(SET_TASK_PLAN_TOOL_JSON)
        assertEquals("object", plan.getJSONObject("parameters").getString("type"))
        assertTrue(
            plan.getJSONObject("parameters").getJSONObject("properties").has("steps"),
        )
        assertTrue(
            plan.getJSONObject("parameters").getJSONObject("properties").has("current"),
        )
        val power = JSONObject(VM_POWER_TOOL_JSON)
        assertEquals("object", power.getJSONObject("parameters").getString("type"))
        val action = power.getJSONObject("parameters")
            .getJSONObject("properties")
            .getJSONObject("action")
        assertEquals("start", action.getJSONArray("enum").getString(0))
        assertEquals("stop", action.getJSONArray("enum").getString(1))
    }
}
