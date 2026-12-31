// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.PilotTheme
import org.nestbox.app.pilot.PilotVmPickerSheet

/** Compose checks for the power button inside each virtual-phone picker row. */
@RunWith(AndroidJUnit4::class)
class PilotVmPickerPowerTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = Library.Container(
        id = "main",
        name = "Android 13 (Nestbox)",
        romId = null,
        created = 0L,
        androidApi = 33,
    )

    @Test
    fun runningRowOffersShutdownWithoutSelectingTheRow() {
        var toggled: String? = null
        var selected: String? = null
        setSheet(VmState.RUNNING, onSelect = { selected = it }, onTogglePower = { toggled = it })

        rule.onNodeWithText("运行中").assertExists()
        rule.onNodeWithText("关机").assertExists().performClick()

        assertEquals("main", toggled)
        assertNull(selected)
    }

    @Test
    fun stoppedRowOffersPowerOn() {
        var toggled: String? = null
        setSheet(VmState.STOPPED, onSelect = {}, onTogglePower = { toggled = it })

        rule.onNodeWithText("已停止").assertExists()
        rule.onNodeWithText("开机").assertExists().performClick()

        assertEquals("main", toggled)
    }

    private fun setSheet(
        state: Int,
        onSelect: (String) -> Unit,
        onTogglePower: (String) -> Unit,
    ) {
        rule.setContent {
            PilotTheme {
                PilotVmPickerSheet(
                    containers = listOf(container),
                    statuses = listOf(
                        VmStateMachine.Status(state = state, containerId = container.id),
                    ),
                    selectedId = container.id,
                    onSelect = onSelect,
                    onTogglePower = onTogglePower,
                    onManage = {},
                    onDismiss = {},
                )
            }
        }
    }
}
