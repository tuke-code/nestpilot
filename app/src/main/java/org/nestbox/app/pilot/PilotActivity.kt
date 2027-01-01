// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import org.nestbox.app.AppLanguageStore
import org.nestbox.app.VmClient

/**
 * The launcher for NestPilot. The inherited Nestbox activities (the legacy
 * virtual-phone manager, display, settings) are still available from the
 * navigation drawer while the assistant UI is being built.
 */
class PilotActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Connect to the Nestbox virtual-phone runtime (the VmService slots and
        // the long-job service). This is the same bind the legacy manager uses.
        VmClient.bind(this)
        handleScheduleIntent(intent)
        setContent {
            CompositionLocalProvider(LocalPilotEnglish provides isEnglishUi(this)) {
                PilotTheme {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PilotColors.Paper)
                            .pilotBackground(),
                    ) {
                        PilotRoot()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleScheduleIntent(intent)
    }

    private fun handleScheduleIntent(intent: Intent?) {
        val id = intent?.getStringExtra(ScheduleAlarms.EXTRA_SCHEDULE_ID) ?: return
        intent.removeExtra(ScheduleAlarms.EXTRA_SCHEDULE_ID)
        ScheduleLaunch.pendingId = id
    }
}

/** An alarm launches the assistant with a schedule id; [PilotRoot] consumes it. */
internal object ScheduleLaunch {
    var pendingId by mutableStateOf<String?>(null)
}
