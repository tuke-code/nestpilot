package org.nestbox.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeviceProfilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun profilesHaveDistinctModelsAndRuntimeSafeProperties() {
        assertEquals(4, DeviceProfiles.profiles.size)
        assertEquals("Nestbox phone", DeviceProfiles.find(null).label)
        assertEquals(DeviceProfiles.DEFAULT_ID, DeviceProfiles.normalize("unknown"))
        val models = DeviceProfiles.profiles.filter { it.id != DeviceProfiles.DEFAULT_ID }.map { it.props.getValue("ro.product.model") }
        assertEquals(models.size, models.toSet().size)
        for (profile in DeviceProfiles.profiles) {
            assertTrue(profile.label.isNotBlank())
            for ((key, value) in profile.props) {
                assertTrue("$key=${value}", DeviceProfiles.validProperty(key, value))
                assertTrue("$key value too long", value.toByteArray().size <= 91)
            }
            if (profile.id != DeviceProfiles.DEFAULT_ID) {
                for (key in listOf(
                    "ro.product.model", "ro.product.brand", "ro.product.manufacturer",
                    "ro.product.device", "ro.product.name", "ro.build.fingerprint",
                )) {
                    assertTrue("${profile.id} lacks $key", profile.props[key]?.isNotBlank() == true)
                }
            }
        }
    }

    @Test
    fun prepareSwitchesProfilesFromBaseAndRestoresDefault() {
        val dir = temp.newFolder("container")
        val original = JSONObject()
            .put("name", "ROM")
            .put(
                "boot_props",
                JSONObject().put("ro.product.model", "Nestbox phone")
                    .put("ro.boot.qemu", "1")
                    .put("ro.hardware", "ranchu"),
            )
        File(dir, "rom.json").writeText(original.toString(2))

        assertTrue(DeviceProfiles.prepare(dir, "samsung_note20"))
        val samsung = JSONObject(File(dir, "rom.json").readText())
        val samsungProps = samsung.getJSONObject("boot_props")
        assertEquals("SM-N9810", samsungProps.getString("ro.product.model"))
        assertEquals("RFCN702N0TW", samsungProps.getString("ro.serialno"))
        assertEquals("1", samsungProps.getString("ro.boot.qemu"))
        assertEquals("ranchu", samsungProps.getString("ro.hardware"))
        assertEquals("ROM", samsung.getString("name"))
        assertTrue(File(dir, "rom.base.json").isFile)

        assertTrue(DeviceProfiles.prepare(dir, "xiaomi_12x"))
        val xiaomiProps = JSONObject(File(dir, "rom.json").readText()).getJSONObject("boot_props")
        assertEquals("2112123AC", xiaomiProps.getString("ro.product.model"))
        assertEquals("a8b950f4", xiaomiProps.getString("ro.serialno"))
        assertEquals("TKQ1.221114.001", xiaomiProps.getString("ro.build.display.id"))
        assertEquals("missi", xiaomiProps.getString("ro.product.system.model"))
        assertFalse("old profile must not leak", xiaomiProps.toString().contains("SM-N9810"))
        assertEquals("ranchu", xiaomiProps.getString("ro.hardware"))

        assertTrue(DeviceProfiles.prepare(dir, DeviceProfiles.DEFAULT_ID))
        val restored = JSONObject(File(dir, "rom.json").readText()).getJSONObject("boot_props")
        assertEquals("Nestbox phone", restored.getString("ro.product.model"))
        assertFalse(restored.has("ro.serialno"))
        assertFalse(restored.has("ro.soc.model"))
        assertTrue(restored.has("ro.hardware"))

        // The saved base is never mutated by a spoof switch.
        val base = JSONObject(File(dir, "rom.base.json").readText()).getJSONObject("boot_props")
        assertEquals("Nestbox phone", base.getString("ro.product.model"))
        assertFalse(base.has("ro.serialno"))
    }

    @Test
    fun defaultLeavesUntouchedManifestAloneAndLegacyContainerSucceeds() {
        val dir = temp.newFolder("default")
        val manifest = File(dir, "rom.json")
        val original = JSONObject().put("boot_props", JSONObject().put("ro.product.model", "Nestbox phone")).toString(2)
        manifest.writeText(original)
        assertTrue(DeviceProfiles.prepare(dir, null))
        assertEquals(original, manifest.readText())
        assertFalse(File(dir, "rom.base.json").exists())

        val legacy = temp.newFolder("legacy")
        assertTrue(DeviceProfiles.prepare(legacy, "oneplus_8"))
        assertFalse(File(legacy, "rom.json").exists())
    }

    @Test
    fun propertyValidationMatchesRuntimeLimits() {
        assertTrue(DeviceProfiles.validProperty("ro.product.model", "SM-N9810"))
        assertFalse(DeviceProfiles.validProperty("ro.product.model", "SM N9810"))
        assertFalse(DeviceProfiles.validProperty("ro.product.model", ""))
        assertFalse(DeviceProfiles.validProperty("ro.product.bad key", "x"))
        assertFalse(DeviceProfiles.validProperty("ro.x", "a".repeat(92)))
        assertTrue(DeviceProfiles.validProperty("ro.x", "a".repeat(91)))
    }

    @Test
    fun parsesGuestGetpropOutputForTheIdentityReport() {
        val output = listOf(
            "[ro.product.model]: [SM-N9810]",
            "[ro.product.brand]: [samsung]",
            "[ro.build.fingerprint]: [samsung/c1qzcx/c1q:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys]",
            "[ro.product.first_api_level]: [29]",
            "[empty.value]: []",
            "[bracket.value]: [a [b] c]",
            "some noise that is not a property line",
            "",
        ).joinToString("\n")
        val parsed = DeviceProfiles.parseGuestProperties(output)
        assertEquals("SM-N9810", parsed["ro.product.model"])
        assertEquals("samsung", parsed["ro.product.brand"])
        assertEquals(
            "samsung/c1qzcx/c1q:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys",
            parsed["ro.build.fingerprint"],
        )
        assertEquals("29", parsed["ro.product.first_api_level"])
        assertEquals("", parsed["empty.value"])
        assertEquals("a [b] c", parsed["bracket.value"])
        assertEquals(6, parsed.size)
        assertTrue(DeviceProfiles.identityReportProperties.contains("ro.product.model"))
        assertTrue(DeviceProfiles.identityReportProperties.contains("ro.build.fingerprint"))
        assertFalse(DeviceProfiles.identityReportProperties.contains("ro.hardware.egl"))
    }
}
