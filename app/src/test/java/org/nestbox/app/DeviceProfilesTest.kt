package org.nestbox.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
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

    @Test
    fun profilesHaveBoundedSensorVendorLabels() {
        for (profile in DeviceProfiles.profiles) {
            val longVendor = profile.sensorVendor
            val fusedVendor = profile.fusedSensorVendor
            if (profile.id == DeviceProfiles.DEFAULT_ID) {
                assertEquals(null, longVendor)
                assertEquals(null, fusedVendor)
                continue
            }
            assertTrue("${profile.id} long sensor vendor", longVendor != null && longVendor.isNotEmpty())
            assertTrue("${profile.id} long sensor vendor too long", longVendor!!.length <= "The Android Open Source Project".length)
            assertTrue("${profile.id} fused sensor vendor", fusedVendor != null && fusedVendor.isNotEmpty())
            assertTrue("${profile.id} fused sensor vendor too long", fusedVendor!!.length <= 4)
            for (vendor in listOf(longVendor, fusedVendor)) {
                assertTrue("$vendor must be printable ASCII", vendor.all { it in ' '..'~' })
                assertFalse("$vendor must not contain AOSP", vendor.contains("AOSP", ignoreCase = true))
            }
        }
    }

    @Test
    fun replacesOnlyKnownNullTerminatedVendorStrings() {
        val placeholder = "The Android Open Source Project"
        val original = ("prefix" + placeholder + "\u0000tail").toByteArray(Charsets.ISO_8859_1)
        val patched = DeviceProfiles.replaceNullTerminatedString(original, placeholder, "Samsung Electronics Co., Ltd.")
        assertTrue(patched != null)
        val text = String(patched!!, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("prefixSamsung Electronics Co., Ltd.\u0000"))
        assertTrue(text.endsWith("tail"))
        assertEquals(original.size, patched.size)
        assertFalse(text.contains(placeholder))

        // Too long, missing, empty and ambiguous slots are refused.
        assertEquals(null, DeviceProfiles.replaceNullTerminatedString(original, placeholder, "x".repeat(placeholder.length + 1)))
        assertEquals(null, DeviceProfiles.replaceNullTerminatedString(original, placeholder, ""))
        assertEquals(null, DeviceProfiles.replaceNullTerminatedString(original, "not present", "x"))
        val twice = (placeholder + "\u0000" + placeholder + "\u0000").toByteArray(Charsets.ISO_8859_1)
        assertEquals(null, DeviceProfiles.replaceNullTerminatedString(twice, placeholder, "Samsung"))
        val short = "AOSP\u0000Gravity".toByteArray(Charsets.ISO_8859_1)
        val shortPatched = DeviceProfiles.replaceNullTerminatedString(short, "AOSP", "SEC")
        assertTrue(shortPatched != null)
        assertEquals("SEC\u0000\u0000Gravity", String(shortPatched!!, Charsets.ISO_8859_1))
    }

    @Test
    fun sensorVendorFilesSwitchWithTheProfileAndRestoreOnDefault() {
        val dir = temp.newFolder("sensor-container")
        val root = File(dir, "root")
        val halRel = "vendor/lib64/hw/android.hardware.sensors@2.1-impl.ranchu.so"
        val serviceRel = "system/lib64/libsensorservice.so"
        val hal = File(root, halRel).apply {
            parentFile!!.mkdirs()
            writeBytes("ELF".toByteArray() + ByteArray(8) + "The Android Open Source Project".toByteArray() + byteArrayOf(0) + "end".toByteArray())
        }
        val service = File(root, serviceRel).apply {
            parentFile!!.mkdirs()
            writeBytes("ELF".toByteArray() + ByteArray(8) + "AOSP".toByteArray() + byteArrayOf(0) + "Gravity Sensor".toByteArray())
        }
        val originalHal = hal.readBytes()
        val originalService = service.readBytes()

        assertTrue(DeviceProfiles.applySensorVendors(dir, DeviceProfiles.find("samsung_note20")))
        assertTrue(String(hal.readBytes(), Charsets.ISO_8859_1).contains("Samsung Electronics Co., Ltd.\u0000"))
        assertTrue(String(service.readBytes(), Charsets.ISO_8859_1).contains("SEC\u0000"))
        assertFalse(String(hal.readBytes(), Charsets.ISO_8859_1).contains("The Android Open Source Project"))
        assertFalse(String(service.readBytes(), Charsets.ISO_8859_1).contains("AOSP"))
        assertTrue(File(dir, ".device-base/sensor-vendor/$halRel").isFile)
        assertTrue(File(dir, ".device-base/sensor-vendor/$serviceRel").isFile)

        assertTrue(DeviceProfiles.applySensorVendors(dir, DeviceProfiles.find("xiaomi_12x")))
        assertTrue(String(hal.readBytes(), Charsets.ISO_8859_1).contains("Xiaomi Communications Co., Ltd.\u0000"))
        assertFalse(String(hal.readBytes(), Charsets.ISO_8859_1).contains("Samsung Electronics Co., Ltd."))
        assertTrue(String(service.readBytes(), Charsets.ISO_8859_1).contains("MI\u0000"))
        assertFalse(String(service.readBytes(), Charsets.ISO_8859_1).contains("AOSP"))

        assertTrue(DeviceProfiles.applySensorVendors(dir, DeviceProfiles.find(null)))
        assertArrayEquals(originalHal, hal.readBytes())
        assertArrayEquals(originalService, service.readBytes())

        // A container without these guest files is harmless.
        assertTrue(DeviceProfiles.applySensorVendors(temp.newFolder("no-guest"), DeviceProfiles.find("oneplus_8")))
    }
}
