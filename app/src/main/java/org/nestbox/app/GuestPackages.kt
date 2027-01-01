package org.nestbox.app

import android.content.Context

/** Reads the packages installed in a running guest. */
object GuestPackages {
    /**
     * Returns the package names reported by the guest's `pm list packages`,
     * or null when the command failed or produced no packages. Blocks: call
     * it off the main thread.
     */
    fun installed(
        context: Context,
        containerId: String,
        timeoutSeconds: Long = 15,
    ): Set<String>? {
        val result = GuestShell.run(
            context,
            listOf("/system/bin/sh", "-c", "pm list packages"),
            timeoutSeconds,
            containerId,
        )
        if (result.exitCode != 0) return null
        return parse(result.output)
    }

    /** Parses `package:<name>` lines, ignoring noise printed by the guest shell. */
    internal fun parse(output: String): Set<String>? {
        val packages = output.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return packages.takeIf { it.isNotEmpty() }
    }
}
