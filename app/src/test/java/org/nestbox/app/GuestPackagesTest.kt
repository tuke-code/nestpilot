package org.nestbox.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestPackagesTest {
    @Test
    fun parsesPackageLinesAndIgnoresGuestShellNoise() {
        val output = listOf(
            "[nb] guest is running",
            "package:com.example.music",
            "package:com.android.settings",
            "  package:com.example.notes  ",
            "WARNING: linker: unused",
        ).joinToString("\n")
        assertEquals(
            setOf("com.example.music", "com.android.settings", "com.example.notes"),
            GuestPackages.parse(output),
        )
    }

    @Test
    fun trimsAndDeduplicatesPackageNames() {
        val output = "package: com.example.music \npackage:com.example.music\npackage:\n"
        assertEquals(setOf("com.example.music"), GuestPackages.parse(output))
    }

    @Test
    fun returnsNullWhenNoPackagesWereRead() {
        assertNull(GuestPackages.parse(""))
        assertNull(GuestPackages.parse("Can't find service: package"))
        assertNull(GuestPackages.parse("package:   \n"))
    }
}
