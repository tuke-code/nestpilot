// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import java.io.File
import kotlin.concurrent.thread

/**
 * Debug-only host for manual probes that take longer than one Activity
 * transition (OCR, real guest reads). Unlike the no-display TestRunnerActivity
 * this has a normal translucent window, so Android lets it stay resumed until
 * the background probe writes files/test-out/<id>.out and <id>.exit.
 */
class TestProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val probe = intent.getStringExtra("probe")
        if (probe.isNullOrBlank()) {
            finish()
            return
        }
        setContentView(TextView(this).apply { text = "NestPilot probe: $probe" })
        val container = intent.getStringExtra(VmService.EXTRA_CONTAINER) ?: Vm.DEFAULT_CONTAINER
        val id = intent.getStringExtra("id") ?: probe
        val outDir = File(filesDir, "test-out").apply { mkdirs() }
        val outFile = File(outDir, "$id.out")
        val exitFile = File(outDir, "$id.exit")
        exitFile.delete()
        outFile.writeText("running $probe\n")
        thread(name = "nb-probe-$id") {
            val result = try {
                TestProbe.run(applicationContext, probe, container)
            } catch (t: Throwable) {
                "ERROR ${t.javaClass.simpleName}: ${t.message}\n${t.stackTraceToString()}"
            }
            outFile.writeText(result)
            exitFile.writeText("0")
            runOnUiThread { finish() }
        }
    }
}
