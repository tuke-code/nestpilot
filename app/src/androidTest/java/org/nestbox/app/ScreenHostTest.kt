// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The create flow recommends a virtual-phone screen shaped like this phone. */
@RunWith(AndroidJUnit4::class)
class ScreenHostTest {
    @Test
    fun hostScreenMatchesTheDisplayAndCanBeUsedByTheGuest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val host = Library.Screen.host(context)
        assertNotNull("the host screen should be usable by a virtual phone", host)
        host!!
        assertTrue(host.isValid)
        val (width, height) = displaySize(context)
        assertEquals(
            Library.Screen.like(width, height, context.resources.displayMetrics.densityDpi),
            host,
        )
    }

    @Suppress("DEPRECATION")
    private fun displaySize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }
}
