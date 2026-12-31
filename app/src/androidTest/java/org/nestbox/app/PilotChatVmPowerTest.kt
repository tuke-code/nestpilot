// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.compose.foundation.layout.Box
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
import org.nestbox.app.pilot.PilotTheme
import org.nestbox.app.pilot.VmContextRow

/** Compose checks for the start/stop virtual-phone control in the chat composer row. */
@RunWith(AndroidJUnit4::class)
class PilotChatVmPowerTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun runningPhoneOffersShutdown() {
        var powerClicks = 0
        setRow(VmState.RUNNING) { powerClicks++ }

        rule.onNodeWithText("关机").assertExists().performClick()
        assertEquals(1, powerClicks)
        rule.onNodeWithText("开机").assertDoesNotExist()
    }

    @Test
    fun stoppedPhoneOffersPowerOn() {
        var powerClicks = 0
        setRow(VmState.STOPPED) { powerClicks++ }

        rule.onNodeWithText("开机").assertExists().performClick()
        assertEquals(1, powerClicks)
        rule.onNodeWithText("关机").assertDoesNotExist()
    }

    @Test
    fun busyPhoneShowsProgressInsteadOfAnAction() {
        setRow(VmState.STARTING) {}

        rule.onNodeWithText("启动中").assertExists()
        rule.onNodeWithText("开机").assertDoesNotExist()
        rule.onNodeWithText("关机").assertDoesNotExist()
    }

    private fun setRow(state: Int, onPower: () -> Unit) {
        rule.setContent {
            PilotTheme {
                Box(Modifier.width(332.dp)) {
                    VmContextRow(
                        targetLabel = "Android 13",
                        targetState = state,
                        onChooseVm = {},
                        onTogglePower = onPower,
                        onSelfOperate = {},
                    )
                }
            }
        }
    }
}
