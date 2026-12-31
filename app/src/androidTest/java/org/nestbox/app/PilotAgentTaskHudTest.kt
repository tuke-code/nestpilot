// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.AgentTaskInlineCard
import org.nestbox.app.pilot.PhoneTaskUiState
import org.nestbox.app.pilot.PilotTheme

/** Compose checks for the inline agent task card. */
@RunWith(AndroidJUnit4::class)
class PilotAgentTaskHudTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun planPanelShowsTotalCurrentStepAndAction() {
        rule.setContent {
            PilotTheme {
                AgentTaskInlineCard(
                    task = PhoneTaskUiState(
                        plan = listOf("打开设置", "找到 Wi-Fi", "打开 Wi-Fi 开关"),
                        currentStep = 2,
                        action = "正在操作虚拟手机：点击屏幕",
                        completedActions = 1,
                    ),
                    modifier = Modifier.width(152.dp),
                )
            }
        }
        rule.onNodeWithText("第 2 / 3 步").assertExists()
        rule.onNodeWithText("打开设置").assertExists()
        rule.onNodeWithText("找到 Wi-Fi").assertExists()
        rule.onNodeWithText("打开 Wi-Fi 开关").assertExists()
        rule.onNodeWithText("正在操作虚拟手机：点击屏幕").assertExists()
    }

    @Test
    fun panelShowsPreparationBeforeTheFirstStep() {
        rule.setContent {
            PilotTheme {
                AgentTaskInlineCard(
                    task = PhoneTaskUiState(
                        plan = listOf("打开设置", "找到 Wi-Fi"),
                        currentStep = 0,
                        action = "正在规划任务步骤",
                        completedActions = 0,
                    ),
                    modifier = Modifier.width(152.dp),
                )
            }
        }
        rule.onNodeWithText("准备中 · 共 2 步").assertExists()
        rule.onNodeWithText("正在规划任务步骤").assertExists()
    }

    @Test
    fun fallbackPanelDoesNotInventATotalStepCount() {
        rule.setContent {
            PilotTheme {
                AgentTaskInlineCard(
                    task = PhoneTaskUiState(
                        plan = emptyList(),
                        currentStep = 0,
                        action = "正在读取虚拟手机界面",
                        completedActions = 2,
                    ),
                    modifier = Modifier.width(152.dp),
                )
            }
        }
        rule.onNodeWithText("第 3 个动作").assertExists()
        rule.onNodeWithText("正在操作虚拟手机").assertExists()
        rule.onNodeWithText("已完成 2 个动作").assertExists()
        rule.onNodeWithText("正在读取虚拟手机界面").assertExists()
    }

    @Test
    fun cancelButtonReportsClick() {
        var clicks = 0
        rule.setContent {
            PilotTheme {
                AgentTaskInlineCard(
                    task = PhoneTaskUiState(
                        plan = listOf("打开设置", "找到 Wi-Fi"),
                        currentStep = 2,
                        action = "正在点击屏幕",
                        completedActions = 1,
                    ),
                    onCancel = { clicks++ },
                    modifier = Modifier.width(320.dp),
                )
            }
        }
        rule.onNodeWithText("取消").assertExists().performClick()
        assertEquals(1, clicks)
    }
}
