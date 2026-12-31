// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nestbox.app.VmState

class VirtualMachineToolsTest {
    @Test
    fun startFromStoppedWaitsForRunningAndCountsTheAction() {
        val power = FakePower(VmState.STOPPED)
        val states = mutableListOf<PhoneTaskUiState?>()
        val reporter = PhoneTaskReporter { states += it }
        val progress = mutableListOf<String>()

        val result = JSONObject(
            executeTrackedVirtualMachineTool(
                power = power,
                argumentsJson = """{"action":"开机"}""",
                reporter = reporter,
                onProgress = { progress += it },
            ),
        )

        assertTrue(result.getBoolean("ok"))
        assertEquals("running", result.getString("state"))
        assertTrue(result.getBoolean("running"))
        assertEquals(1, power.starts)
        assertEquals(0, power.stops)
        assertEquals(VmState.RUNNING, power.current)
        assertEquals("正在启动虚拟手机", progress.single())
        assertEquals("正在启动虚拟手机", states.last()!!.action)
        assertEquals(1, states.last()!!.completedActions)
    }

    @Test
    fun stopFromRunningWaitsForShutdownAndCountsTheAction() {
        val power = FakePower(VmState.RUNNING)
        val states = mutableListOf<PhoneTaskUiState?>()
        val reporter = PhoneTaskReporter { states += it }
        val progress = mutableListOf<String>()

        val result = JSONObject(
            executeTrackedVirtualMachineTool(
                power = power,
                argumentsJson = """{"action":"关机"}""",
                reporter = reporter,
                onProgress = { progress += it },
            ),
        )

        assertTrue(result.getBoolean("ok"))
        assertEquals("stopped", result.getString("state"))
        assertFalse(result.getBoolean("running"))
        assertEquals(0, power.starts)
        assertEquals(1, power.stops)
        assertEquals(VmState.STOPPED, power.current)
        assertEquals("正在关闭虚拟手机", progress.single())
        assertEquals("正在关闭虚拟手机", states.last()!!.action)
        assertEquals(1, states.last()!!.completedActions)
    }

    @Test
    fun alreadyStoppedPhoneIsANoOpWithoutACardAction() {
        val power = FakePower(VmState.STOPPED)
        val states = mutableListOf<PhoneTaskUiState?>()
        val progress = mutableListOf<String>()

        val result = JSONObject(
            executeTrackedVirtualMachineTool(
                power = power,
                argumentsJson = """{"action":"stop"}""",
                reporter = PhoneTaskReporter { states += it },
                onProgress = { progress += it },
            ),
        )

        assertTrue(result.getBoolean("ok"))
        assertEquals("stopped", result.getString("state"))
        assertEquals(0, power.stops)
        assertTrue(progress.isEmpty())
        assertTrue(states.isEmpty())
    }

    @Test
    fun noSlotAndInvalidActionAreModelReadableErrors() {
        val noSlot = JSONObject(
            VirtualMachineTools.execute(
                FakePower(VmState.STOPPED, VmPowerStartResult.NO_SLOT),
                """{"action":"start"}""",
            ),
        )
        assertFalse(noSlot.getBoolean("ok"))
        assertTrue(noSlot.getString("error").contains("最多同时运行 3 台"))

        val invalid = JSONObject(
            VirtualMachineTools.execute(FakePower(VmState.RUNNING), """{"action":"reboot"}"""),
        )
        assertFalse(invalid.getBoolean("ok"))
        assertTrue(invalid.getString("error").contains("start 或 stop"))
    }

    @Test
    fun stillStartingReturnsTruthfulStateInsteadOfClaimingSuccess() {
        val power = FakePower(VmState.STARTING)
        val progress = mutableListOf<String>()
        val result = JSONObject(
            VirtualMachineTools.execute(power, """{"action":"start"}""", { progress += it }, timeoutMs = 0),
        )

        assertTrue(result.getBoolean("ok"))
        assertEquals("starting", result.getString("state"))
        assertFalse(result.getBoolean("running"))
        assertEquals(0, power.starts)
        assertEquals("正在等待虚拟手机启动", progress.single())
        assertTrue(result.getString("message").contains("仍在启动"))
    }

    private class FakePower(
        var current: Int,
        private val startResult: VmPowerStartResult = VmPowerStartResult.STARTED,
    ) : VirtualMachinePower {
        var starts = 0
        var stops = 0

        override fun currentState(): Int = current

        override fun start(): VmPowerStartResult {
            starts++
            if (startResult == VmPowerStartResult.STARTED) current = VmState.RUNNING
            return startResult
        }

        override fun stop() {
            stops++
            current = VmState.STOPPED
        }
    }
}
