// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.PhoneActionGate
import org.nestbox.app.pilot.UiNode
import org.nestbox.app.pilot.UiScreen
import org.nestbox.app.pilot.VirtualPhone
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * On-device check that a non-payment risky tap really blocks inside the
 * VirtualPhone tool until the gate is answered. No virtual phone needs to be
 * running: the risk decision is taken from the screen loaded before the tap,
 * so a read-only test can use a real screen that contains a delete label.
 */
@RunWith(AndroidJUnit4::class)
class VirtualPhoneRiskGateTest {
    @Test
    fun deleteTapWaitsForConfirmationAndDenialSkipsTheTap() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val gate = PhoneActionGate()
        val taps = AtomicInteger(0)
        val screen = UiScreen(
            packageName = "com.example.delete",
            width = 720,
            height = 1280,
            nodes = listOf(
                UiNode(
                    text = "确认删除",
                    contentDesc = "",
                    packageName = "com.example.delete",
                    className = "android.widget.Button",
                    resourceId = "",
                    clickable = true,
                    focused = false,
                    editable = false,
                    enabled = true,
                    left = 100,
                    top = 300,
                    right = 620,
                    bottom = 420,
                ),
            ),
        )
        val phone = VirtualPhone(
            context = context,
            containerId = "test-container",
            confirmationGate = gate,
            readyCheck = {},
            screenLoader = { screen },
            tapInput = { _, _, _ -> taps.incrementAndGet() },
        )
        var result = ""
        val worker = thread { result = phone.tapText("确认删除") }
        try {
            val request = awaitRequest(gate)
            assertTrue(request.message.contains("确认删除"))
            assertEquals("delete", request.risk)
            assertTrue("tap must not happen before confirmation", taps.get() == 0)
            assertTrue(gate.cancel(request.id))
            worker.join(2_000)
            assertTrue("denial must keep the tap undone", taps.get() == 0)
            assertTrue(result.contains("\"ok\":false"))
            assertTrue(result.contains("用户没有确认"))
        } finally {
            gate.cancelAll()
        }
    }

    @Test
    fun approvedDeleteTapRunsOnce() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val gate = PhoneActionGate()
        val taps = AtomicInteger(0)
        val screen = UiScreen(
            packageName = "com.example.delete",
            width = 720,
            height = 1280,
            nodes = listOf(
                UiNode(
                    text = "删除",
                    contentDesc = "",
                    packageName = "com.example.delete",
                    className = "android.widget.Button",
                    resourceId = "",
                    clickable = true,
                    focused = false,
                    editable = false,
                    enabled = true,
                    left = 100,
                    top = 300,
                    right = 620,
                    bottom = 420,
                ),
            ),
        )
        val phone = VirtualPhone(context, "test-container", gate, {}, { screen }, { _, _, _ -> taps.incrementAndGet() })
        var result = ""
        val worker = thread { result = phone.tapText("删除") }
        try {
            val request = awaitRequest(gate)
            assertEquals("delete", request.risk)
            assertTrue(gate.confirm(request.id))
            worker.join(2_000)
            assertEquals(1, taps.get())
            assertTrue(result.contains("\"ok\":true"))
        } finally {
            gate.cancelAll()
        }
    }

    private fun awaitRequest(gate: PhoneActionGate): org.nestbox.app.pilot.PhoneConfirmationRequest {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (System.nanoTime() < deadline) {
            gate.pending.value?.let { return it }
            Thread.sleep(5)
        }
        throw AssertionError("The gate never exposed a pending confirmation")
    }
}
