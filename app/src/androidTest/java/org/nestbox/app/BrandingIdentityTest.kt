// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.nestbox.app.adb.NestboxAdb
import java.security.cert.X509Certificate

/** Checks the 机巧 display name, pairing copy and ADB pairing identity. */
@RunWith(AndroidJUnit4::class)
class BrandingIdentityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun localizedBrandAndPairingCopyUseTheNewName() {
        val chinese = AppLanguageStore.localizedContext(context, AppLanguage.Chinese)
        val english = AppLanguageStore.localizedContext(context, AppLanguage.English)

        assertEquals("机巧", chinese.getString(R.string.app_name))
        assertEquals("Jiqiao", english.getString(R.string.app_name))
        assertEquals("机巧正在配置这台手机", chinese.getString(R.string.notification_pair_setting_up))
        assertEquals("Jiqiao is setting up this phone", english.getString(R.string.notification_pair_setting_up))
        assertFalse(chinese.getString(R.string.setup_pairing_body).contains("Nestbox", ignoreCase = true))
        assertFalse(english.getString(R.string.setup_pairing_body).contains("Nestbox", ignoreCase = true))
        assertFalse(
            chinese.getString(R.string.checks_pairing_notifications_needed)
                .contains("NestPilot", ignoreCase = true),
        )
        assertTrue(
            setOf("机巧", "Jiqiao").contains(
                context.packageManager.getApplicationLabel(context.applicationInfo).toString(),
            ),
        )
    }

    @Test
    fun adbPairingIdentityUsesTheNewName() {
        val adb = NestboxAdb.newIdentity()
        val name = adb.javaClass.getDeclaredMethod("getDeviceName").apply { isAccessible = true }
            .invoke(adb) as String
        val certificate = adb.javaClass.getDeclaredMethod("getCertificate").apply { isAccessible = true }
            .invoke(adb) as X509Certificate

        assertEquals("Jiqiao", name)
        assertTrue(certificate.subjectX500Principal.name.contains("CN=Jiqiao"))
    }
}
