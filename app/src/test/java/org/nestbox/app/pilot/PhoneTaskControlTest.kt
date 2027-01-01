// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneTaskControlTest {
    @Test
    fun resumeCommandsAreExactAndDoNotStealOtherMessages() {
        assertTrue(isPhoneTaskResumeCommand("继续"))
        assertTrue(isPhoneTaskResumeCommand("请继续！"))
        assertTrue(isPhoneTaskResumeCommand("继续吧"))
        assertTrue(isPhoneTaskResumeCommand("继续任务"))
        assertTrue(isPhoneTaskResumeCommand("continue"))
        assertTrue(isPhoneTaskResumeCommand("Resume the task"))
        assertTrue(isPhoneTaskResumeCommand("keep going from where you left off"))

        assertFalse(isPhoneTaskResumeCommand(""))
        assertFalse(isPhoneTaskResumeCommand("不要继续"))
        assertFalse(isPhoneTaskResumeCommand("继续讲故事"))
        assertFalse(isPhoneTaskResumeCommand("继续第二步"))
        assertFalse(isPhoneTaskResumeCommand("continue please"))
    }

    @Test
    fun resumeCheckpointRequiresSameConversationTargetAndCommand() {
        val checkpoint = PhoneTaskResume(
            conversationId = 7L,
            containerId = "main",
            plan = listOf("打开设置", "找到 Wi-Fi", "打开开关"),
            currentStep = 2,
        )

        assertEquals(
            checkpoint,
            selectPhoneTaskResume(checkpoint, "继续", false, 7L, "main"),
        )
        assertNull(selectPhoneTaskResume(null, "继续", false, 7L, "main"))
        assertNull(selectPhoneTaskResume(checkpoint, "继续", true, 7L, "main"))
        assertNull(selectPhoneTaskResume(checkpoint, "继续", false, 8L, "main"))
        assertNull(selectPhoneTaskResume(checkpoint, "继续", false, 7L, "other"))
        assertNull(selectPhoneTaskResume(checkpoint, "继续讲故事", false, 7L, "main"))
        assertNull(selectPhoneTaskResume(checkpoint, "不要继续", false, 7L, "main"))
    }

    @Test
    fun unfinishedPlanIsKeptWhileCompleteNormalPlanClearsTheCheckpoint() {
        val plan = listOf("打开设置", "找到 Wi-Fi", "打开开关")
        val midTask = PhoneTaskUiState(plan, currentStep = 2, action = "正在点击", completedActions = 4)
        val complete = PhoneTaskUiState(plan, currentStep = 3, action = "已完成", completedActions = 7)

        val normalized = phoneTaskResumeAfterReply(7L, "main", midTask, completedNormally = true)
        assertEquals(2, normalized?.currentStep)
        assertEquals(plan, normalized?.plan)
        assertEquals(7L, normalized?.conversationId)
        assertEquals("main", normalized?.containerId)

        assertNull(phoneTaskResumeAfterReply(7L, "main", complete, completedNormally = true))
        assertNotNull(phoneTaskResumeAfterReply(7L, "main", complete, completedNormally = false))
        assertNull(phoneTaskResumeAfterReply(7L, "main", null, completedNormally = false))
        assertNull(
            phoneTaskResumeAfterReply(
                7L,
                "main",
                PhoneTaskUiState(emptyList(), 0, "", 0),
                completedNormally = false,
            ),
        )
    }

    @Test
    fun resumeInstructionNamesTheSavedStepAndPlan() {
        val resume = PhoneTaskResume(
            conversationId = 7L,
            containerId = "main",
            plan = listOf("打开设置", "找到 Wi-Fi", "打开开关"),
            currentStep = 2,
        )
        val suffix = resume.instructionSuffix()

        assertTrue(suffix.contains("原计划共 3 步"))
        assertTrue(suffix.contains("1. 打开设置"))
        assertTrue(suffix.contains("2. 找到 Wi-Fi"))
        assertTrue(suffix.contains("上次进度：第 2 步"))
        assertTrue(suffix.contains("不要重做第 2 步之前的步骤"))

        val plannedOnly = resume.copy(currentStep = 0)
        assertEquals(1, plannedOnly.resumableStep)
    }

    @Test
    fun pauseGateSuspendsUntilResumed() = runBlocking {
        val gate = PhoneTaskPauseGate()
        gate.pause()
        assertTrue(gate.isPaused)
        val resumed = CompletableDeferred<Unit>()
        val waiting = launch(Dispatchers.Default) {
            gate.awaitResumed()
            resumed.complete(Unit)
        }
        delay(100)
        assertFalse(resumed.isCompleted)
        gate.resume()
        withTimeout(2_000) { resumed.await() }
        waiting.join()
        assertFalse(gate.isPaused)
    }

    @Test
    fun reporterSnapshotSurvivesUntilFinish() {
        val reporter = PhoneTaskReporter {}
        reporter.updatePlan(listOf("打开设置", "找到 Wi-Fi"), 2)
        reporter.beginAction("正在点击屏幕")
        reporter.completeAction()

        val snapshot = reporter.snapshot()
        assertEquals(listOf("打开设置", "找到 Wi-Fi"), snapshot?.plan)
        assertEquals(2, snapshot?.currentStep)
        assertEquals("正在点击屏幕", snapshot?.action)
        assertEquals(1, snapshot?.completedActions)
        assertEquals("正在点击屏幕", snapshot?.lastCompletedAction)

        reporter.finish()
        assertNull(reporter.snapshot())
    }

    @Test
    fun resumeInstructionCarriesCompletedActionsSoTheyAreNotReplayed() {
        val resume = PhoneTaskResume(
            conversationId = 7L,
            containerId = "main",
            plan = listOf("打开设置", "点击“关于手机”", "读取版本信息"),
            currentStep = 0,
            completedActions = 1,
            lastCompletedAction = "正在操作虚拟手机：打开设置栏目",
        )
        val suffix = resume.instructionSuffix()

        assertTrue(suffix.contains("中断前已完成 1 个手机操作"))
        assertTrue(suffix.contains("最近完成的是「正在操作虚拟手机：打开设置栏目」"))
        assertTrue(suffix.contains("如果当前界面已经达到第 1 步的结果"))
        assertTrue(suffix.contains("也不要重做这一步"))
        assertTrue(suffix.contains("请先用 read_screen 查看当前界面"))
    }
}
