// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.pilot.LocalPilotEnglish
import org.nestbox.app.pilot.PilotLanguageDialog
import org.nestbox.app.pilot.PilotTheme
import org.nestbox.app.pilot.Text
import org.nestbox.app.pilot.isEnglishUi

/** The three app-language choices and the English copy layer used by Pilot screens. */
@RunWith(AndroidJUnit4::class)
class PilotLanguageUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun languageDialogOffersFollowSystemChineseAndEnglish() {
        var picked: AppLanguage? = null
        rule.setContent {
            PilotTheme {
                PilotLanguageDialog(
                    current = AppLanguage.System,
                    onSelect = { picked = it },
                    onDismiss = {},
                )
            }
        }

        for (language in AppLanguage.entries) {
            rule.onNodeWithTag("pilot-app-language-${language.name}").assertExists()
        }
        rule.onNodeWithTag("pilot-app-language-Chinese").performClick()
        assertEquals(AppLanguage.Chinese, picked)
    }

    @Test
    fun englishDetectionFollowsTheLocalizedResources() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(isEnglishUi(AppLanguageStore.localizedContext(context, AppLanguage.English)))
        assertFalse(isEnglishUi(AppLanguageStore.localizedContext(context, AppLanguage.Chinese)))
    }

    @Test
    fun englishCopyTranslatesSystemTextButNotUserText() {
        rule.setContent {
            CompositionLocalProvider(LocalPilotEnglish provides true) {
                PilotTheme {
                    Text("机巧")
                    Text("用户消息", translate = false)
                }
            }
        }

        rule.onNodeWithText("Jiqiao").assertExists()
        rule.onNodeWithText("用户消息").assertExists()
        rule.onNodeWithText("机巧").assertDoesNotExist()
    }
}
