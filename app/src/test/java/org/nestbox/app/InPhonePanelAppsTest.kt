package org.nestbox.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InPhonePanelAppsTest {
    @Test
    fun checksTheGuestBeforeShowingInstalledOrInstall() {
        assertEquals(PhoneAppAction.Checking, phoneAppAction("com.example.music", null, null))
        assertFalse(canInstallPhoneApp("com.example.music", null, null, refreshing = false))
    }

    @Test
    fun followsTheGuestsInstalledPackageSet() {
        val installed = setOf("com.example.music")
        assertEquals(PhoneAppAction.Installed, phoneAppAction("com.example.music", null, installed))
        assertEquals(PhoneAppAction.Install, phoneAppAction("com.example.notes", null, installed))
        assertFalse(canInstallPhoneApp("com.example.music", null, installed, refreshing = false))
        assertTrue(canInstallPhoneApp("com.example.notes", null, installed, refreshing = false))
    }

    @Test
    fun installingOrScanningBlocksNewInstalls() {
        assertEquals(
            PhoneAppAction.Installing,
            phoneAppAction("com.example.music", "com.example.music", emptySet()),
        )
        assertFalse(canInstallPhoneApp("com.example.music", "com.example.music", emptySet(), refreshing = false))
        assertEquals(PhoneAppAction.Install, phoneAppAction("com.example.notes", "com.example.music", emptySet()))
        assertFalse(canInstallPhoneApp("com.example.notes", "com.example.music", emptySet(), refreshing = false))
        assertFalse(canInstallPhoneApp("com.example.notes", null, emptySet(), refreshing = true))
        assertTrue(canInstallPhoneApp("com.example.notes", null, emptySet(), refreshing = false))
    }
}
