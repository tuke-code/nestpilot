// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.ChatMessage
import org.nestbox.app.pilot.ChatRole
import org.nestbox.app.pilot.PausedPhoneTaskCard
import org.nestbox.app.pilot.PhoneActionLogEntry
import org.nestbox.app.pilot.PhoneActionLogSheet
import org.nestbox.app.pilot.PhoneTaskResume
import org.nestbox.app.pilot.PilotTheme

/** Compose checks for the paused checkpoint card and the phone-action log sheet. */
@RunWith(AndroidJUnit4::class)
class PilotTaskResilienceUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pausedTaskCardShowsSavedProgressAndContinues() {
        var resumed = 0
        rule.setContent {
            PilotTheme {
                PausedPhoneTaskCard(
                    task = PhoneTaskResume(
                        conversationId = 7L,
                        containerId = "vm-main",
                        plan = listOf("打开设置", "进入 Wi-Fi", "打开开关"),
                        currentStep = 1,
                        assistantId = 2L,
                        completedActions = 2,
                        lastCompletedAction = "正在操作虚拟手机：打开设置栏目",
                    ),
                    targetMatches = true,
                    onResume = { resumed++ },
                )
            }
        }
        rule.onNodeWithText("任务已暂停").assertIsDisplayed()
        rule.onNodeWithText("第 1 / 3 步").assertIsDisplayed()
        rule.onNodeWithText("打开设置").assertIsDisplayed()
        rule.onNodeWithText("已完成 2 个操作").assertIsDisplayed()
        rule.onNodeWithText("继续执行").performClick()
        rule.runOnIdle { assertEquals(1, resumed) }
    }

    @Test
    fun pausedTaskCardExplainsWhenTheTargetPhoneDoesNotMatch() {
        rule.setContent {
            PilotTheme {
                PausedPhoneTaskCard(
                    task = PhoneTaskResume(
                        conversationId = 7L,
                        containerId = "vm-original",
                        plan = listOf("打开设置"),
                        currentStep = 0,
                    ),
                    targetMatches = false,
                    onResume = {},
                )
            }
        }
        rule.onNodeWithText("请先切回任务原来的虚拟手机，再继续。").assertIsDisplayed()
        rule.onNodeWithText("继续执行").assertIsDisplayed()
    }

    @Test
    fun actionLogShowsBeforeAfterScreensAndOutcomes() {
        val message = ChatMessage(
            id = 10L,
            role = ChatRole.ASSISTANT,
            text = "已完成",
            phoneActions = listOf(
                PhoneActionLogEntry(
                    index = 1,
                    tool = "tap_text",
                    label = "点击「设置」",
                    arguments = "text=设置",
                    ok = true,
                    outcome = "已点击「设置」。",
                    verified = true,
                    screenChanged = true,
                    beforeScreen = "com.example：\"Home\" 可点",
                    afterScreen = "com.example：\"Settings\" 可点",
                ),
                PhoneActionLogEntry(
                    index = 2,
                    tool = "open_app",
                    label = "打开应用 Settings",
                    arguments = "app=Settings",
                    ok = false,
                    outcome = "用户没有确认这次操作，因此没有执行。",
                ),
            ),
        )
        rule.setContent {
            PilotTheme {
                PhoneActionLogSheet(message = message)
            }
        }
        rule.onNodeWithText("手机操作记录").assertIsDisplayed()
        rule.onNodeWithText("共 2 个动作").assertIsDisplayed()
        rule.onNodeWithText("点击「设置」").assertIsDisplayed()
        rule.onNodeWithText("已确认").assertIsDisplayed()
        rule.onNodeWithText("未确认").assertIsDisplayed()
        rule.onNodeWithText("操作前").assertIsDisplayed()
        rule.onNodeWithText("操作后").assertIsDisplayed()
        rule.onNodeWithText("com.example：\"Home\" 可点").assertIsDisplayed()
        rule.onNodeWithText("com.example：\"Settings\" 可点").assertIsDisplayed()
    }
}
