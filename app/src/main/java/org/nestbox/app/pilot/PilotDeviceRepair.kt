// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.os.Build
import org.nestbox.app.DeviceChecks
import org.nestbox.app.DeviceProbe
import org.nestbox.app.PrivilegedShell
import org.nestbox.app.RootShell
import org.nestbox.app.ShizukuShell

internal data class PilotRepairResult(val ok: Boolean, val message: String)

/**
 * Direct remediation for the phantom-process check used by the preparation
 * page. It runs the same fixed shell commands as the full 手机检查 page and
 * remembers the privileged read through DeviceProbe. Root and Shizuku keep
 * their own user-consent prompts; nothing is granted silently.
 */
internal object PilotDeviceRepair {
    fun fixPhantomWithRoot(context: Context): PilotRepairResult {
        if (!RootShell.available()) {
            return PilotRepairResult(false, "没有找到可用的 root（su）。请打开手机检查，改用 Shizuku 或无线调试。")
        }
        return try {
            applyAndVerify(context, RootShell, "root")
        } catch (_: Throwable) {
            PilotRepairResult(false, "root 授权未完成或修复失败，请检查授权后重试。")
        }
    }

    fun fixPhantomWithShizuku(context: Context): PilotRepairResult {
        if (ShizukuShell.state(context) != ShizukuShell.State.READY) {
            return PilotRepairResult(false, "Shizuku 尚未就绪，请先启动 Shizuku 并允许 NestPilot 使用它。")
        }
        return try {
            if (!ShizukuShell.connect(context)) {
                PilotRepairResult(false, "无法连接 Shizuku，请打开手机检查后重试。")
            } else {
                try {
                    applyAndVerify(context, ShizukuShell, "Shizuku")
                } finally {
                    runCatching { ShizukuShell.disconnect() }
                }
            }
        } catch (_: Throwable) {
            PilotRepairResult(false, "Shizuku 修复失败，请打开手机检查查看详情。")
        }
    }

    private fun applyAndVerify(
        context: Context,
        shell: PrivilegedShell,
        label: String,
    ): PilotRepairResult {
        for (command in DeviceChecks.phantomCommands(Build.VERSION.SDK_INT)) {
            val result = shell.run(command)
            if (result.exit != 0) {
                return PilotRepairResult(
                    false,
                    "$label 命令执行失败（退出码 ${result.exit}），请检查授权后重试。",
                )
            }
        }
        val appContext = context.applicationContext
        DeviceProbe.readPrivileged(appContext, shell)
        val check = DeviceChecks.evaluate(DeviceProbe.facts(appContext))
            .firstOrNull { it.id == DeviceChecks.Id.PHANTOM }
        return if (check?.state == DeviceChecks.State.PASS) {
            PilotRepairResult(true, "已通过 $label 修复后台进程限制。")
        } else {
            PilotRepairResult(false, "$label 修复后检查仍未通过，请打开手机检查查看详情。")
        }
    }
}
