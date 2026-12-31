// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.tool as litertTool
import org.json.JSONObject
import org.nestbox.app.Library
import org.nestbox.app.Vm
import org.nestbox.app.VmClient
import org.nestbox.app.VmSlots
import org.nestbox.app.VmState
import java.util.Locale

internal const val VM_POWER_TOOL_NAME = "vm_power"

internal val VM_POWER_TOOL_JSON = """
{"name":"vm_power","description":"控制整台虚拟手机（虚拟机）的电源：action=start 开机/启动，action=stop 关机/停止。任务需要操作手机而它已停止时可调用 start；只有在用户明确要求关机时才调用 stop。这不是锁屏或返回桌面，也不会操作宿主手机。","parameters":{"type":"object","properties":{"action":{"type":"string","enum":["start","stop"],"description":"start 表示开机/启动，stop 表示关机/停止"}},"required":["action"]}}
""".trim()

/** What a request to start the bound virtual phone did. */
internal enum class VmPowerStartResult {
    STARTED,
    ALREADY_RUNNING,
    NO_SLOT,
    FAILED,
}

/** The small surface the agent tools need to power the target virtual phone on or off. */
internal interface VirtualMachinePower {
    /** Current [VmState] value of the bound virtual phone. */
    fun currentState(): Int

    fun start(): VmPowerStartResult

    /** Asks the runtime to stop the whole virtual phone. */
    fun stop()
}

internal class AndroidVirtualMachinePower(
    context: Context,
    private val containerId: String,
) : VirtualMachinePower {
    private val appContext = context.applicationContext

    override fun currentState(): Int = VmClient.refresh(containerId).state

    override fun start(): VmPowerStartResult {
        val gpu = Library.settings(Vm.containerDir(appContext, containerId)).gpu
        return when (VmClient.start(containerId, gpu)) {
            VmClient.Start.STARTED -> VmPowerStartResult.STARTED
            VmClient.Start.ALREADY_RUNNING -> VmPowerStartResult.ALREADY_RUNNING
            VmClient.Start.NO_SLOT -> VmPowerStartResult.NO_SLOT
            VmClient.Start.FAILED -> VmPowerStartResult.FAILED
        }
    }

    override fun stop() {
        VmClient.stop(containerId)
    }
}

/**
 * Tools that control the whole virtual phone rather than touching its guest
 * UI. [execute] waits briefly for the boot or shutdown to finish so the model
 * gets a truthful final state and can continue with phone actions afterward.
 */
internal object VirtualMachineTools {
    private const val TAG = "NestPilotVmPower"
    private const val WAIT_TIMEOUT_MS = 30_000L
    private const val POLL_INTERVAL_MS = 250L

    fun isTool(name: String): Boolean = name == VM_POWER_TOOL_NAME

    /** A LiteRT-LM provider; the manual local loop also intercepts this call itself. */
    fun providers(
        power: VirtualMachinePower?,
        onProgress: (String) -> Unit = {},
    ): List<ToolProvider> = listOf(
        litertTool(object : OpenApiTool {
            override fun getToolDescriptionJsonString(): String = VM_POWER_TOOL_JSON

            override fun execute(paramsJsonString: String): String =
                execute(power, paramsJsonString, onProgress)
        }),
    )

    /**
     * Executes `vm_power`. `action=start` waits for the guest to enter the
     * running state; `action=stop` waits for the whole virtual phone to stop.
     * Both are deliberately explicit: stop is not a lock-screen or Back action.
     */
    fun execute(
        power: VirtualMachinePower?,
        argumentsJson: String?,
        onProgress: (String) -> Unit = {},
        timeoutMs: Long = WAIT_TIMEOUT_MS,
        pollIntervalMs: Long = POLL_INTERVAL_MS,
    ): String {
        if (power == null) return phoneJson(false, "当前对话没有绑定可控制的虚拟手机。")
        val action = try {
            JSONObject(argumentsJson.orEmpty()).optString("action").trim().lowercase(Locale.ROOT)
        } catch (_: Exception) {
            return phoneJson(false, "vm_power 的参数不是有效的 JSON。")
        }
        return try {
            when (action) {
                "start", "on", "boot", "power_on", "open", "开机", "启动", "开启" ->
                    start(power, onProgress, timeoutMs, pollIntervalMs)
                "stop", "off", "shutdown", "power_off", "close", "关机", "关闭", "停止" ->
                    stop(power, onProgress, timeoutMs, pollIntervalMs)
                else -> phoneJson(false, "action 必须是 start 或 stop。")
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            phoneJson(false, "等待虚拟手机状态时被中断，请稍后重试。")
        } catch (e: Exception) {
            Log.e(TAG, "Virtual machine power tool failed", e)
            phoneJson(false, "虚拟手机电源操作异常：${compactLabel(e.message ?: e.javaClass.simpleName)}")
        }
    }

    private fun start(
        power: VirtualMachinePower,
        onProgress: (String) -> Unit,
        timeoutMs: Long,
        pollIntervalMs: Long,
    ): String {
        var state = power.currentState()
        when (state) {
            VmState.RUNNING -> return phoneJson(true, "虚拟手机已经在运行。", stateFields(state))
            VmState.STARTING -> {
                onProgress("正在等待虚拟手机启动")
                state = waitForState(power, VmState.RUNNING, timeoutMs, pollIntervalMs)
                return if (state == VmState.RUNNING) {
                    phoneJson(true, "虚拟手机已启动并进入运行状态。", stateFields(state))
                } else {
                    phoneJson(
                        true,
                        "虚拟手机仍在启动，尚未完成；请稍后再读取界面，不要重复调用 $VM_POWER_TOOL_NAME。",
                        stateFields(state),
                    )
                }
            }
            VmState.STOPPING -> {
                onProgress("正在等待虚拟手机停止")
                state = waitForState(power, VmState.STOPPED, timeoutMs, pollIntervalMs)
                if (state != VmState.STOPPED) {
                    return phoneJson(
                        false,
                        "虚拟手机仍在停止，暂时无法开机，请稍后再试。",
                        stateFields(state),
                    )
                }
            }
        }
        onProgress("正在启动虚拟手机")
        return when (power.start()) {
            VmPowerStartResult.ALREADY_RUNNING -> {
                state = waitForState(power, VmState.RUNNING, timeoutMs, pollIntervalMs)
                if (state == VmState.RUNNING) {
                    phoneJson(true, "虚拟手机已经在运行。", stateFields(state))
                } else {
                    phoneJson(
                        true,
                        "虚拟手机正在启动或停止，尚未完成；请稍后确认状态，不要重复调用 $VM_POWER_TOOL_NAME。",
                        stateFields(state),
                    )
                }
            }
            VmPowerStartResult.STARTED -> {
                state = waitForState(power, VmState.RUNNING, timeoutMs, pollIntervalMs)
                if (state == VmState.RUNNING) {
                    phoneJson(true, "虚拟手机已启动并进入运行状态。", stateFields(state))
                } else {
                    phoneJson(
                        true,
                        "已请求启动虚拟手机，目前状态为 ${VmState.name(state)}；请稍后再读取界面，不要重复调用 $VM_POWER_TOOL_NAME。",
                        stateFields(state),
                    )
                }
            }
            VmPowerStartResult.NO_SLOT -> phoneJson(
                false,
                "最多同时运行 ${VmSlots.COUNT} 台虚拟手机，请先关闭一台后再试。",
            )
            VmPowerStartResult.FAILED -> phoneJson(
                false,
                "启动虚拟手机失败，请确认这台虚拟手机仍然存在并稍后重试。",
            )
        }
    }

    private fun stop(
        power: VirtualMachinePower,
        onProgress: (String) -> Unit,
        timeoutMs: Long,
        pollIntervalMs: Long,
    ): String {
        var state = power.currentState()
        if (state == VmState.STOPPED) {
            return phoneJson(true, "虚拟手机已经关闭。", stateFields(state))
        }
        if (state == VmState.STOPPING) {
            onProgress("正在等待虚拟手机关机")
        } else {
            onProgress("正在关闭虚拟手机")
            power.stop()
        }
        state = waitForState(power, VmState.STOPPED, timeoutMs, pollIntervalMs)
        return if (state == VmState.STOPPED) {
            phoneJson(true, "虚拟手机已关闭，宿主手机不受影响。", stateFields(state))
        } else {
            phoneJson(
                false,
                "已请求关闭虚拟手机，但它目前仍在 ${VmState.name(state)} 状态；不要声称已经关机，请稍后再确认。",
                stateFields(state),
            )
        }
    }

    private fun waitForState(
        power: VirtualMachinePower,
        target: Int,
        timeoutMs: Long,
        pollIntervalMs: Long,
    ): Int {
        var state = power.currentState()
        if (state == target || timeoutMs <= 0L) return state
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (state != target) {
            val remainingNanos = deadline - System.nanoTime()
            if (remainingNanos <= 0L) break
            val sleepMs = pollIntervalMs.coerceAtLeast(1L)
                .coerceAtMost((remainingNanos / 1_000_000L).coerceAtLeast(1L))
            Thread.sleep(sleepMs)
            state = power.currentState()
        }
        return state
    }

    private fun stateFields(state: Int): JSONObject.() -> Unit = {
        put("state", VmState.name(state))
        put("running", state == VmState.RUNNING)
    }
}

internal fun executeTrackedVirtualMachineTool(
    power: VirtualMachinePower?,
    argumentsJson: String?,
    reporter: PhoneTaskReporter?,
    onProgress: (String) -> Unit,
): String {
    var began = false
    val result = VirtualMachineTools.execute(
        power = power,
        argumentsJson = argumentsJson,
        onProgress = { label ->
            if (!began) {
                began = true
                reporter?.beginAction(label)
            }
            onProgress(label)
        },
    )
    if (began) reporter?.completeAction()
    return result
}
