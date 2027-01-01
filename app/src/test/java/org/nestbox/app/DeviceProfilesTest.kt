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
        assertEquals("0", samsungProps.getString("ro.boot.qemu"))
        assertEquals("0", samsungProps.getString("ro.kernel.qemu"))
        assertEquals("qcom", samsungProps.getString("ro.hardware"))
        assertEquals("ROM", samsung.getString("name"))
        assertTrue(File(dir, "rom.base.json").isFile)

        assertTrue(DeviceProfiles.prepare(dir, "xiaomi_12x"))
        val xiaomiProps = JSONObject(File(dir, "rom.json").readText()).getJSONObject("boot_props")
        assertEquals("2112123AC", xiaomiProps.getString("ro.product.model"))
        assertEquals("a8b950f4", xiaomiProps.getString("ro.serialno"))
        assertEquals("TKQ1.221114.001", xiaomiProps.getString("ro.build.display.id"))
        assertEquals("missi", xiaomiProps.getString("ro.product.system.model"))
        assertFalse("old profile must not leak", xiaomiProps.toString().contains("SM-N9810"))
        assertEquals("qcom", xiaomiProps.getString("ro.hardware"))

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
    fun profilesHideBuildAndDebugTraces() {
        val buildPrefixes = listOf(
            "ro.system.build",
            "ro.product.build",
            "ro.system_ext.build",
            "ro.vendor.build",
            "ro.odm.build",
            "ro.vendor_dlkm.build",
            "ro.odm_dlkm.build",
        )
        val productPartitions = listOf(
            "vendor", "odm", "product", "system", "system_ext", "vendor_dlkm", "odm_dlkm",
        )
        for (profile in DeviceProfiles.profiles.filter { it.id != DeviceProfiles.DEFAULT_ID }) {
            assertEquals("${profile.id} debuggable", "0", profile.props["ro.debuggable"])
            assertEquals("${profile.id} adb secure", "1", profile.props["ro.adb.secure"])
            assertEquals("${profile.id} boot qemu", "0", profile.props["ro.boot.qemu"])
            assertEquals("${profile.id} kernel qemu", "0", profile.props["ro.kernel.qemu"])
            assertEquals("${profile.id} logcat boot flag", "-bkernel", profile.props["ro.boot.logcat"])
            assertEquals("${profile.id} characteristics", "phone", profile.props["ro.build.characteristics"])
            assertTrue("${profile.id} build.product", !profile.props["ro.build.product"].isNullOrBlank())
            assertEquals("${profile.id} hardware", "qcom", profile.props["ro.hardware"])
            assertEquals("${profile.id} EGL hardware", "adreno", profile.props["ro.hardware.egl"])
            for (value in profile.props.values) {
                assertFalse("${profile.id} leaks Nestbox: $value", value.contains("Nestbox", ignoreCase = true))
                assertFalse("${profile.id} leaks nbox: $value", value.contains("nbox", ignoreCase = true))
                assertFalse("${profile.id} leaks userdebug: $value", value.contains("userdebug", ignoreCase = true))
                assertFalse("${profile.id} leaks test-keys: $value", value.contains("test-keys", ignoreCase = true))
            }
            for (prefix in buildPrefixes) {
                for (suffix in listOf("id", "tags", "type", "version.incremental", "date.utc", "fingerprint")) {
                    assertTrue("${profile.id} lacks $prefix.$suffix", !profile.props["$prefix.$suffix"].isNullOrBlank())
                }
                assertEquals("${profile.id} $prefix tags", "release-keys", profile.props["$prefix.tags"])
                assertEquals("${profile.id} $prefix type", "user", profile.props["$prefix.type"])
                assertFalse(
                    "${profile.id} $prefix fingerprint",
                    profile.props.getValue("$prefix.fingerprint").contains("test-keys"),
                )
            }
            for (partition in productPartitions) {
                for (suffix in listOf("brand", "manufacturer", "model", "name", "device")) {
                    assertTrue(
                        "${profile.id} lacks ro.product.$partition.$suffix",
                        !profile.props["ro.product.$partition.$suffix"].isNullOrBlank(),
                    )
                }
            }
            val textProps = profile.textProps
            assertEquals(
                "${profile.props.getValue("ro.build.flavor")} 13 " +
                    "${profile.props.getValue("ro.build.id")} " +
                    "${profile.props.getValue("ro.build.version.incremental")} release-keys",
                textProps["ro.build.description"],
            )
            for (prefix in listOf("ro.build") + buildPrefixes) {
                assertTrue("${profile.id} lacks $prefix.date", !textProps["$prefix.date"].isNullOrBlank())
            }
            for (value in textProps.values) {
                assertTrue("${profile.id} non-printable text prop", value.all { it in ' '..'~' })
                assertFalse("${profile.id} text leaks userdebug", value.contains("userdebug", ignoreCase = true))
                assertFalse("${profile.id} text leaks test-keys", value.contains("test-keys", ignoreCase = true))
                assertFalse("${profile.id} text leaks Nestbox", value.contains("Nestbox", ignoreCase = true))
                assertFalse("${profile.id} text leaks nbox", value.contains("nbox", ignoreCase = true))
                assertFalse("${profile.id} text leaks emulator", value.contains("emulator", ignoreCase = true))
            }
        }
    }

    @Test
    fun patchPropertyTextOnlyReplacesExistingKeysAndPreservesEndings() {
        val original = "# ro.debuggable=1\r\nro.debuggable=1\r\nunknown=keep\r\nro.build.description=old\r\n"
        val patched = DeviceProfiles.patchPropertyText(
            original,
            mapOf("ro.debuggable" to "0", "ro.build.description" to "new description"),
        )
        assertEquals(
            "# ro.debuggable=1\r\nro.debuggable=0\r\nunknown=keep\r\nro.build.description=new description\r\n",
            patched,
        )
        assertEquals("a=1\n", DeviceProfiles.patchPropertyText("a=1\n", mapOf("missing" to "2")))
        assertEquals("", DeviceProfiles.patchPropertyText("", mapOf("a" to "b")))
    }

    @Test
    fun imagePropertyFilesSwitchWithProfileAndRestoreDefault() {
        val dir = temp.newFolder("identity-files")
        val root = File(dir, "root")
        fun write(relative: String, text: String): File {
            val file = File(root, relative)
            file.parentFile!!.mkdirs()
            file.writeText(text)
            return file
        }
        val system = write(
            "system/build.prop",
            listOf(
                "# ro.debuggable=1",
                "ro.build.id=TQ3A.230805.001.S2",
                "ro.build.description=nbox13_arm64-userdebug 13 TQ3A.230805.001.S2 eng.build.20261231.194111 test-keys",
                "ro.build.date=Thu Dec 31 19:40:06 UTC 2026",
                "ro.debuggable=1",
                "ro.build.tags=test-keys",
                "ro.build.type=userdebug",
                "ro.build.flavor=nbox13_arm64-userdebug",
                "ro.build.product=nbox13_arm64",
                "ro.build.fingerprint=Nestbox/nbox13_arm64/nbox13_arm64:13/TQ3A.230805.001.S2/build12311940:userdebug/test-keys",
                "ro.system.build.tags=test-keys",
                "ro.system.build.type=userdebug",
                "ro.system.build.date=Thu Dec 31 19:40:06 UTC 2026",
                "ro.product.system.name=nbox13_arm64",
                "ro.product.system.brand=Android",
                "unknown.keep=unchanged",
                "",
            ).joinToString("\n"),
        )
        val product = write(
            "product/etc/build.prop",
            listOf(
                "ro.product.product.name=nbox13_arm64",
                "ro.product.build.tags=test-keys",
                "ro.product.build.type=userdebug",
                "ro.product.build.date=Thu Dec 31 19:40:06 UTC 2026",
                "ro.product.build.fingerprint=Nestbox/nbox13_arm64/nbox13_arm64:13/TQ3A.230805.001.S2/build12311940:userdebug/test-keys",
                "ro.build.characteristics=emulator",
                "",
            ).joinToString("\n"),
        )
        val systemExt = write(
            "system_ext/etc/build.prop",
            "ro.adb.secure=0\nro.product.system_ext.name=nbox13_arm64\nro.system_ext.build.tags=test-keys\n",
        )
        val vendor = write(
            "vendor/build.prop",
            "ro.product.vendor.name=nbox13_arm64\nro.vendor.build.tags=test-keys\nro.vendor.build.date=Thu Dec 31 19:40:06 UTC 2026\n",
        )
        val odm = write(
            "vendor/odm/etc/build.prop",
            "ro.product.odm.name=nbox13_arm64\nro.odm.build.tags=test-keys\nro.odm.build.date=Thu Dec 31 19:40:06 UTC 2026\n",
        )
        val vendorDlkm = write(
            "vendor/vendor_dlkm/etc/build.prop",
            "ro.product.vendor_dlkm.name=nbox13_arm64\nro.vendor_dlkm.build.tags=test-keys\nro.vendor_dlkm.build.date=Thu Dec 31 19:40:06 UTC 2026\n",
        )
        val odmDlkm = write(
            "vendor/odm_dlkm/etc/build.prop",
            "ro.product.odm_dlkm.name=nbox13_arm64\nro.odm_dlkm.build.tags=test-keys\nro.odm_dlkm.build.date=Thu Dec 31 19:40:06 UTC 2026\n",
        )
        val files = listOf(
            "system/build.prop" to system,
            "product/etc/build.prop" to product,
            "system_ext/etc/build.prop" to systemExt,
            "vendor/build.prop" to vendor,
            "vendor/odm/etc/build.prop" to odm,
            "vendor/vendor_dlkm/etc/build.prop" to vendorDlkm,
            "vendor/odm_dlkm/etc/build.prop" to odmDlkm,
        )
        val originals = files.associate { (relative, file) -> relative to file.readBytes() }

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find("samsung_note20")))
        val samsungSystem = system.readText()
        assertTrue(samsungSystem.contains("ro.build.description=c1qzcx-user 13 TP1A.220624.014 N9810ZCSDHYD1 release-keys"))
        assertTrue(samsungSystem.contains("ro.build.date=Mon Apr 21 06:53:14 UTC 2025"))
        assertTrue(samsungSystem.contains("ro.build.product=c1q"))
        assertTrue(samsungSystem.contains("ro.debuggable=0"))
        assertTrue(samsungSystem.contains("ro.build.tags=release-keys"))
        assertTrue(samsungSystem.contains("ro.build.type=user"))
        assertTrue(samsungSystem.contains("ro.product.system.name=c1qzcx"))
        assertTrue(samsungSystem.contains("ro.product.system.brand=samsung"))
        assertTrue(samsungSystem.contains("# ro.debuggable=1"))
        assertTrue(samsungSystem.contains("unknown.keep=unchanged"))
        assertFalse(samsungSystem.contains("ro.vendor.build.date="))
        assertFalse(samsungSystem.lines().any { it == "ro.debuggable=1" })
        assertFalse(samsungSystem.contains("nbox13_arm64"))
        assertFalse(samsungSystem.contains("userdebug"))
        assertFalse(samsungSystem.contains("test-keys"))

        val samsungProduct = product.readText()
        assertTrue(samsungProduct.contains("ro.product.product.name=c1qzcx"))
        assertTrue(samsungProduct.contains("ro.product.build.tags=release-keys"))
        assertTrue(samsungProduct.contains("ro.product.build.type=user"))
        assertTrue(samsungProduct.contains("ro.product.build.date=Mon Apr 21 06:53:14 UTC 2025"))
        assertTrue(samsungProduct.contains("ro.build.characteristics=phone"))
        assertFalse(samsungProduct.contains("test-keys"))
        assertFalse(samsungProduct.contains("emulator"))
        assertTrue(systemExt.readText().contains("ro.adb.secure=1"))
        assertTrue(systemExt.readText().contains("ro.system_ext.build.tags=release-keys"))
        assertTrue(vendor.readText().contains("ro.product.vendor.name=c1qzcx"))
        assertTrue(vendor.readText().contains("ro.vendor.build.tags=release-keys"))
        assertTrue(odm.readText().contains("ro.product.odm.name=c1qzcx"))
        assertTrue(odm.readText().contains("ro.odm.build.tags=release-keys"))
        assertTrue(vendorDlkm.readText().contains("ro.product.vendor_dlkm.name=c1qzcx"))
        assertTrue(vendorDlkm.readText().contains("ro.vendor_dlkm.build.tags=release-keys"))
        assertTrue(odmDlkm.readText().contains("ro.product.odm_dlkm.name=c1qzcx"))
        assertTrue(odmDlkm.readText().contains("ro.odm_dlkm.build.tags=release-keys"))
        for ((relative, _) in files) {
            assertTrue("missing backup for $relative", File(dir, ".device-base/image-props/$relative").isFile)
        }

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find("xiaomi_12x")))
        val xiaomiSystem = system.readText()
        assertTrue(xiaomiSystem.contains("ro.build.description=missi_phoneext4_cn-user 13 TKQ1.221114.001 V816.0.10.0.TLDCNXM release-keys"))
        assertTrue(xiaomiSystem.contains("ro.build.date=Thu Oct 10 01:47:56 UTC 2024"))
        assertTrue(xiaomiSystem.contains("ro.build.product=psyche"))
        assertFalse(xiaomiSystem.contains("c1qzcx"))
        assertTrue(product.readText().contains("ro.product.product.name=psyche"))
        assertTrue(product.readText().contains("ro.product.build.date=Thu Oct 10 01:47:56 UTC 2024"))
        assertFalse(product.readText().contains("c1qzcx"))
        assertTrue(odm.readText().contains("ro.product.odm.name=psyche"))
        assertTrue(vendorDlkm.readText().contains("ro.product.vendor_dlkm.name=psyche"))
        assertTrue(odmDlkm.readText().contains("ro.product.odm_dlkm.name=psyche"))

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find(null)))
        for ((relative, _) in files) {
            assertArrayEquals(
                "not restored: $relative",
                originals.getValue(relative),
                File(root, relative).readBytes(),
            )
        }

        // A container without the known files is harmless.
        assertTrue(DeviceProfiles.applyImageProperties(temp.newFolder("no-guest"), DeviceProfiles.find("oneplus_8")))
    }

    @Test
    fun qemuInitScriptIsPatchedAndRestoredForProfiles() {
        val dir = temp.newFolder("qemu-init")
        val root = File(dir, "root")
        val relative = "vendor/etc/init/hw/init.ranchu.rc"
        val script = File(root, relative)
        script.parentFile!!.mkdirs()
        val original = "on early-init\n    setprop ro.kernel.qemu 1\n    # setprop ro.kernel.qemu 1\non init\n    start qemu-props\n"
        script.writeText(original)

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find("samsung_note20")))
        val patched = script.readText()
        assertTrue(patched.contains("\n    setprop ro.kernel.qemu 0\n"))
        assertTrue(patched.contains("# setprop ro.kernel.qemu 1"))
        assertTrue(File(dir, ".device-base/image-props/$relative").isFile)

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find("xiaomi_12x")))
        assertTrue(script.readText().contains("\n    setprop ro.kernel.qemu 0\n"))

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find(null)))
        assertEquals(original, script.readText())
    }

    @Test
    fun android12ProfilesInstallTheClipboardWindowHelper() {
        val dir = temp.newFolder("boot-clipboard")
        val root = File(dir, "root")
        val initRel = "vendor/etc/init/hw/init.ranchu.rc"
        val init = File(root, initRel)
        init.parentFile!!.mkdirs()
        val originalInit = "on early-init\n    setprop ro.kernel.qemu 1\n"
        init.writeText(originalInit)
        val manifest = JSONObject()
            .put("name", "ROM")
            .put("android_api", 33)
            .put("boot_props", JSONObject().put("ro.product.model", "Nestbox phone"))
        File(dir, "rom.json").writeText(manifest.toString(2))
        val helper = "arm64 helper".toByteArray()

        assertTrue(DeviceProfiles.prepare(dir, "samsung_note20", helper))
        val bootProps = JSONObject(File(dir, "rom.json").readText()).getJSONObject("boot_props")
        assertEquals("0", bootProps.getString("ro.boot.qemu"))
        assertEquals("0", bootProps.getString("ro.kernel.qemu"))
        assertEquals("-bkernel", bootProps.getString("ro.boot.logcat"))
        val patched = init.readText()
        assertTrue(patched.contains("setprop ro.kernel.qemu 0"))
        assertTrue(
            patched.contains(
                "on property:sys.system_server.start_count=*\n" +
                    "    exec_background /data/local/tmp/clipbridge monitor\n",
            ),
        )
        val alias = File(root, "vendor/etc/init/hw/init.qcom.rc")
        assertTrue(alias.isFile)
        assertEquals(patched, alias.readText())
        val installed = File(root, "data/local/tmp/clipbridge")
        assertArrayEquals(helper, installed.readBytes())

        assertTrue(DeviceProfiles.prepare(dir, DeviceProfiles.DEFAULT_ID, helper))
        assertEquals(originalInit, init.readText())
        assertFalse(alias.exists())
        assertFalse(installed.exists())
        val restored = JSONObject(File(dir, "rom.json").readText()).getJSONObject("boot_props")
        assertFalse(restored.has("ro.boot.qemu"))
        assertFalse(restored.has("ro.boot.logcat"))

        // Without the helper payload, an Android 12+ profile must fail rather
        // than silently ship without the clipboard bridge hook.
        assertFalse(DeviceProfiles.prepare(dir, "samsung_note20", null))
    }

    @Test
    fun android11ProfilesKeepQemuZeroWithoutTheAndroid12BootHelper() {
        val dir = temp.newFolder("boot-older")
        val root = File(dir, "root")
        val init = File(root, "vendor/etc/init/hw/init.ranchu.rc").apply {
            parentFile!!.mkdirs()
            writeText("on early-init\n    setprop ro.kernel.qemu 1\n")
        }
        File(dir, "rom.json").writeText(
            JSONObject()
                .put("android_api", 30)
                .put("boot_props", JSONObject().put("ro.product.model", "Nestbox phone"))
                .toString(2),
        )
        assertTrue(DeviceProfiles.prepare(dir, "oneplus_8"))
        val bootProps = JSONObject(File(dir, "rom.json").readText()).getJSONObject("boot_props")
        assertEquals("0", bootProps.getString("ro.boot.qemu"))
        assertEquals("0", bootProps.getString("ro.kernel.qemu"))
        assertTrue(init.readText().contains("setprop ro.kernel.qemu 0"))
        assertFalse(init.readText().contains("/data/local/tmp/clipbridge"))
        assertFalse(File(root, "data/local/tmp/clipbridge").exists())
    }

    @Test
    fun bootClipboardFixIsIdempotentAndKeepsCrLf() {
        val original = "on early-init\r\n    setprop ro.kernel.qemu 1\r\n"
        val patched = DeviceProfiles.addBootClipboardFix(original)
        assertTrue(
            patched.endsWith(
                "\r\n\r\non property:sys.system_server.start_count=*\r\n" +
                    "    exec_background /data/local/tmp/clipbridge monitor\r\n",
            ),
        )
        assertEquals(patched, DeviceProfiles.addBootClipboardFix(patched))
        assertTrue(
            DeviceProfiles.addBootClipboardFix("on init\n").contains(
                "\n\non property:sys.system_server.start_count=*\n" +
                    "    exec_background /data/local/tmp/clipbridge monitor\n",
            ),
        )
    }

    @Test
    fun spoofedHardwareUsesHarmlessFstabAndRestoresOriginals() {
        val dir = temp.newFolder("hardware-spoof")
        val root = File(dir, "root")
        val initRel = "vendor/etc/init/hw/init.ranchu.rc"
        val init = File(root, initRel).apply {
            parentFile!!.mkdirs()
            writeText(
                listOf(
                    "on fs",
                    "    mount_all /vendor/etc/fstab.ranchu --early",
                    "    swapon_all /vendor/etc/fstab.\${ro.hardware}",
                    "on early-init",
                    "    setprop ro.kernel.qemu 1",
                    "",
                ).joinToString("\n"),
            )
        }
        val fstabRel = "vendor/etc/fstab.ranchu"
        val fstab = File(root, fstabRel).apply {
            parentFile!!.mkdirs()
            writeText("system /system ext4 ro wait\n")
        }
        val hwcSource = File(root, "vendor/lib64/hw/hwcomposer.ranchu.so").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 1, 2, 3))
        }
        val eglSources = listOf("libEGL", "libGLESv1_CM", "libGLESv2").map { library ->
            File(root, "vendor/lib64/egl/${library}_emulation.so").apply {
                parentFile!!.mkdirs()
                writeBytes("ELF-$library".toByteArray())
            }
        }
        val originalInit = init.readBytes()
        val originalFstab = fstab.readBytes()

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find("samsung_note20")))
        val patchedInit = init.readText()
        assertTrue(patchedInit.contains("swapon_all /vendor/etc/fstab.ranchu"))
        assertTrue(patchedInit.contains("setprop ro.kernel.qemu 0"))
        assertEquals("tmpfs /mnt/nbox tmpfs defaults defaults\n", fstab.readText())
        assertTrue(File(dir, ".device-base/image-props/$initRel").isFile)
        assertTrue(File(dir, ".device-base/image-props/$fstabRel").isFile)
        val initAlias = File(root, "vendor/etc/init/hw/init.qcom.rc")
        val hwcAlias = File(root, "vendor/lib64/hw/hwcomposer.qcom.so")
        assertEquals(patchedInit, initAlias.readText())
        assertArrayEquals(hwcSource.readBytes(), hwcAlias.readBytes())
        assertTrue(File(dir, ".device-base/image-props-created/vendor/etc/init/hw/init.qcom.rc").isFile)
        assertTrue(File(dir, ".device-base/image-props-created/vendor/lib64/hw/hwcomposer.qcom.so").isFile)
        for (source in eglSources) {
            val relative = source.relativeTo(root).invariantSeparatorsPath.replace("_emulation.so", "_adreno.so")
            val alias = File(root, relative)
            assertTrue("missing EGL alias ${alias.name}", alias.isFile)
            assertArrayEquals(source.readBytes(), alias.readBytes())
            assertTrue(File(dir, ".device-base/image-props-created/$relative").isFile)
        }

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find("xiaomi_12x")))
        assertEquals(init.readText(), initAlias.readText())
        assertArrayEquals(hwcSource.readBytes(), hwcAlias.readBytes())
        for (source in eglSources) {
            val relative = source.relativeTo(root).invariantSeparatorsPath.replace("_emulation.so", "_adreno.so")
            val alias = File(root, relative)
            assertArrayEquals(source.readBytes(), alias.readBytes())
        }

        assertTrue(DeviceProfiles.applyImageProperties(dir, DeviceProfiles.find(null)))
        assertArrayEquals(originalInit, init.readBytes())
        assertArrayEquals(originalFstab, fstab.readBytes())
        assertFalse(initAlias.exists())
        assertFalse(hwcAlias.exists())
        for (source in eglSources) {
            val relative = source.relativeTo(root).invariantSeparatorsPath.replace("_emulation.so", "_adreno.so")
            val alias = File(root, relative)
            assertFalse("EGL alias not removed: ${alias.name}", alias.exists())
            assertFalse(File(dir, ".device-base/image-props-created/$relative").exists())
        }
        assertFalse(File(dir, ".device-base/image-props-created/vendor/etc/init/hw/init.qcom.rc").exists())
        assertFalse(File(dir, ".device-base/image-props-created/vendor/lib64/hw/hwcomposer.qcom.so").exists())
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
        assertTrue(DeviceProfiles.identityReportProperties.contains("ro.build.description"))
        assertTrue(DeviceProfiles.identityReportProperties.contains("ro.debuggable"))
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
