// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.appLabelsFromArchive
import java.io.File

/**
 * Manual check that the host can read both language labels from a guest APK.
 * Skips when the named container is not present on this device.
 */
@RunWith(AndroidJUnit4::class)
class InstalledAppLabelsTest {
    @Test
    fun readsChineseAndEnglishLabelsFromGuestSettingsApk() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val apk = File(
            Vm.containerDir(app, "android-13-nestbox"),
            "root/system_ext/priv-app/Settings/Settings.apk",
        )
        assumeTrue("Target guest Settings APK is not present", apk.isFile)
        val labels = appLabelsFromArchive(app, apk)
        assertTrue("labels=$labels", labels.contains("Settings"))
        assertTrue("labels=$labels", labels.contains("设置"))
    }
}
