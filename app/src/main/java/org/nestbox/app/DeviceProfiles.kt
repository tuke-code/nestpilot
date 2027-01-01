// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/**
 * A few virtual-phone identities a guest reports to its apps. The property
 * values are taken from public `getprop` dumps collected in
 * getActivity/AndroidSystemPropertyCollect (Apache-2.0); only identity
 * properties are copied, not the whole device fingerprint.
 *
 * The container's `rom.json` is a copy of the ROM manifest. The runtime turns
 * its `boot_props` into properties before Android starts. We keep the original
 * manifest in `rom.base.json` and build `rom.json` from it for the selected
 * profile, so switching profiles never leaves properties of the old one
 * behind.
 */
object DeviceProfiles {
    const val DEFAULT_ID = Library.Settings.DEVICE_PROFILE_DEFAULT
    private const val MAX_VALUE_BYTES = 91
    private const val ANDROID_RELEASE = "13"
    private const val LONG_SENSOR_VENDOR = "The Android Open Source Project"
    private const val FUSED_SENSOR_VENDOR = "AOSP"
    private const val SAMSUNG_FINGERPRINT =
        "samsung/c1qzcx/c1q:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys"
    private const val SAMSUNG_QSSI_FINGERPRINT =
        "samsung/c1qzcx/qssi:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys"
    private const val SAMSUNG_VENDOR_FINGERPRINT =
        "samsung/c1qzcx/c1q:11/RP1A.200720.012/N9810ZCSDHYD1:user/release-keys"
    private const val XIAOMI_FINGERPRINT =
        "Xiaomi/psyche/psyche:13/TKQ1.221114.001/V816.0.10.0.TLDCNXM:user/release-keys"
    private const val XIAOMI_PRODUCT_FINGERPRINT =
        "Xiaomi/psyche/missi:13/TKQ1.221114.001/V816.0.10.0.TLDCNXM:user/release-keys"
    private const val XIAOMI_SYSTEM_FINGERPRINT =
        "qti/missi/missi:13/TKQ1.221114.001/V816.0.10.0.TLDCNXM:user/release-keys"
    private const val XIAOMI_VENDOR_FINGERPRINT =
        "Xiaomi/psyche/psyche:13/RKQ1.211001.001/V816.0.10.0.TLDCNXM:user/release-keys"
    private const val ONEPLUS_FINGERPRINT =
        "OnePlus/OnePlus8_CH/OnePlus8:13/RKQ1.211119.001/Q.179e8ec_c9aaf-13eb9:user/release-keys"
    private val IMAGE_PROPERTY_FILES = listOf(
        "system/build.prop",
        "system_ext/etc/build.prop",
        "product/etc/build.prop",
        "vendor/build.prop",
        "vendor/odm/etc/build.prop",
        "odm/etc/build.prop",
        "vendor/vendor_dlkm/etc/build.prop",
        "vendor_dlkm/etc/build.prop",
        "vendor/odm_dlkm/etc/build.prop",
        "odm_dlkm/etc/build.prop",
    )
    private const val QEMU_INIT_SCRIPT = "vendor/etc/init/hw/init.ranchu.rc"
    private const val RANCHU_FSTAB = "vendor/etc/fstab.ranchu"
    private const val HARMLESS_FSTAB = "tmpfs /mnt/nbox tmpfs defaults defaults\n"
    private const val CREATED_IMAGE_FILES = ".device-base/image-props-created"
    private const val FIRST_BOOT_CLIPBOARD_API = 31
    private const val BOOT_HELPER_PATH = "data/local/tmp/clipbridge"
    private const val BOOT_HELPER_GUEST_PATH = "/data/local/tmp/clipbridge"
    internal const val BOOT_HELPER_ASSET = "clipbridge"

    data class Profile(
        val id: String,
        val label: String,
        val detail: String,
        /** Added to the manifest's `boot_props`. Values must pass [validProperty]. */
        val props: Map<String, String>,
        /**
         * Replaces existing `key=value` lines in the guest's text property
         * files. Used for values with spaces that `boot_props` cannot carry,
         * such as build descriptions and dates.
         */
        val textProps: Map<String, String> = emptyMap(),
        /** Replaces the guest sensor HAL's vendor label; null leaves the image's label. */
        val sensorVendor: String? = null,
        /** Replaces the guest SensorService's fused-sensor label; at most 4 characters. */
        val fusedSensorVendor: String? = null,
    )

    /**
     * The properties shown by the settings "effective identity" viewer. These
     * are read back from the running guest, not from the selected profile.
     */
    internal val identityReportProperties: List<String> = listOf(
        "ro.product.model",
        "ro.product.brand",
        "ro.product.manufacturer",
        "ro.product.device",
        "ro.product.name",
        "ro.product.board",
        "ro.product.first_api_level",
        "ro.build.fingerprint",
        "ro.build.display.id",
        "ro.build.version.incremental",
        "ro.build.version.security_patch",
        "ro.build.description",
        "ro.build.characteristics",
        "ro.debuggable",
        "ro.serialno",
        "ro.soc.manufacturer",
        "ro.soc.model",
        "ro.hardware",
    )

    val profiles: List<Profile> = listOf(
        Profile(DEFAULT_ID, "Nestbox phone", "Original image identity", emptyMap()),
        Profile(
            id = "samsung_note20",
            label = "Samsung Galaxy Note20",
            detail = "One UI 5.1 · Android 13 · SM-N9810",
            props = mapOf(
                "ro.product.model" to "SM-N9810",
                "ro.product.brand" to "samsung",
                "ro.product.manufacturer" to "samsung",
                "ro.product.device" to "c1q",
                "ro.product.name" to "c1qzcx",
                "ro.product.board" to "kona",
                "ro.product.first_api_level" to "29",
                "ro.board.platform" to "kona",
                "ro.soc.manufacturer" to "QTI",
                "ro.soc.model" to "SM8250",
                "ro.serialno" to "RFCN702N0TW",
                "ro.revision" to "10",
                "ro.build.id" to "TP1A.220624.014",
                "ro.build.display.id" to "TP1A.220624.014.N9810ZCSDHYD1",
                "ro.build.flavor" to "c1qzcx-user",
                "ro.build.user" to "dpi",
                "ro.build.host" to "SWDM8606",
                "ro.build.type" to "user",
                "ro.build.tags" to "release-keys",
                "ro.build.version.incremental" to "N9810ZCSDHYD1",
                "ro.build.version.security_patch" to "2025-03-01",
                "ro.build.date.utc" to "1745218394",
                "ro.build.product" to "c1q",
                "ro.build.characteristics" to "phone",
                "ro.hardware" to "qcom",
                "ro.hardware.egl" to "adreno",
                "ro.debuggable" to "0",
                "ro.adb.secure" to "1",
                "ro.boot.qemu" to "0",
                "ro.kernel.qemu" to "0",
                "ro.boot.logcat" to "-bkernel",
                "ro.vendor.build.security_patch" to "2025-03-01",
                "ro.build.fingerprint" to SAMSUNG_FINGERPRINT,
                "ro.product.build.fingerprint" to SAMSUNG_QSSI_FINGERPRINT,
                "ro.system.build.fingerprint" to SAMSUNG_QSSI_FINGERPRINT,
                "ro.vendor.build.fingerprint" to SAMSUNG_VENDOR_FINGERPRINT,
            ) + productPartition("vendor", "samsung", "samsung", "SM-N9810", "c1qzcx", "c1q") +
                productPartition("odm", "samsung", "samsung", "SM-N9810", "c1qzcx", "c1q") +
                productPartition("system", "samsung", "samsung", "SM-N9810", "c1qzcx", "qssi") +
                productPartition("system_ext", "samsung", "samsung", "SM-N9810", "c1qzcx", "qssi") +
                productPartition("product", "samsung", "samsung", "SM-N9810", "c1qzcx", "qssi") +
                productPartition("vendor_dlkm", "samsung", "samsung", "SM-N9810", "c1qzcx", "c1q") +
                productPartition("odm_dlkm", "samsung", "samsung", "SM-N9810", "c1qzcx", "c1q") +
                partitionBuildProps(
                    "TP1A.220624.014", "N9810ZCSDHYD1", "1745218394",
                    mapOf(
                        "ro.system.build" to SAMSUNG_QSSI_FINGERPRINT,
                        "ro.product.build" to SAMSUNG_QSSI_FINGERPRINT,
                        "ro.system_ext.build" to SAMSUNG_QSSI_FINGERPRINT,
                        "ro.vendor.build" to SAMSUNG_VENDOR_FINGERPRINT,
                        "ro.odm.build" to SAMSUNG_FINGERPRINT,
                        "ro.vendor_dlkm.build" to SAMSUNG_VENDOR_FINGERPRINT,
                        "ro.odm_dlkm.build" to SAMSUNG_FINGERPRINT,
                    ),
                ),
            textProps = buildTextProps(
                flavor = "c1qzcx-user",
                id = "TP1A.220624.014",
                incremental = "N9810ZCSDHYD1",
                buildDate = "Mon Apr 21 06:53:14 UTC 2025",
            ),
            sensorVendor = "Samsung Electronics Co., Ltd.",
            fusedSensorVendor = "SEC",
        ),
        Profile(
            id = "xiaomi_12x",
            label = "Xiaomi 12X",
            detail = "HyperOS 1.0.10.0 · Android 13 · 2112123AC",
            props = mapOf(
                "ro.product.model" to "2112123AC",
                "ro.product.brand" to "Xiaomi",
                "ro.product.manufacturer" to "Xiaomi",
                "ro.product.device" to "psyche",
                "ro.product.name" to "psyche",
                "ro.product.board" to "psyche",
                "ro.product.first_api_level" to "30",
                "ro.board.platform" to "kona",
                "ro.soc.manufacturer" to "QTI",
                "ro.soc.model" to "SM8250",
                "ro.serialno" to "a8b950f4",
                "ro.revision" to "0",
                "ro.build.id" to "TKQ1.221114.001",
                "ro.build.display.id" to "TKQ1.221114.001",
                "ro.build.flavor" to "missi_phoneext4_cn-user",
                "ro.build.user" to "builder",
                "ro.build.host" to "pangu-build-component-system-246467-tcdzz-s372n-3wlh5",
                "ro.build.type" to "user",
                "ro.build.tags" to "release-keys",
                "ro.build.version.incremental" to "V816.0.10.0.TLDCNXM",
                "ro.build.version.security_patch" to "2024-10-01",
                "ro.build.date.utc" to "1728524876",
                "ro.build.product" to "psyche",
                "ro.build.characteristics" to "phone",
                "ro.hardware" to "qcom",
                "ro.hardware.egl" to "adreno",
                "ro.debuggable" to "0",
                "ro.adb.secure" to "1",
                "ro.boot.qemu" to "0",
                "ro.kernel.qemu" to "0",
                "ro.boot.logcat" to "-bkernel",
                "ro.vendor.build.security_patch" to "2024-10-01",
                "ro.build.fingerprint" to XIAOMI_FINGERPRINT,
                "ro.product.build.fingerprint" to XIAOMI_PRODUCT_FINGERPRINT,
                "ro.system.build.fingerprint" to XIAOMI_SYSTEM_FINGERPRINT,
                "ro.vendor.build.fingerprint" to XIAOMI_VENDOR_FINGERPRINT,
            ) + productPartition("vendor", "Xiaomi", "Xiaomi", "2112123AC", "psyche", "psyche") +
                productPartition("odm", "Xiaomi", "Xiaomi", "2112123AC", "psyche", "psyche") +
                productPartition("product", "Xiaomi", "QUALCOMM", "miproduct", "psyche", "missi") +
                productPartition("system", "qti", "QUALCOMM", "missi", "missi", "missi") +
                productPartition("system_ext", "qti", "QUALCOMM", "missi", "missi", "missi") +
                productPartition("vendor_dlkm", "Xiaomi", "Xiaomi", "2112123AC", "psyche", "psyche") +
                productPartition("odm_dlkm", "Xiaomi", "Xiaomi", "2112123AC", "psyche", "psyche") +
                partitionBuildProps(
                    "TKQ1.221114.001", "V816.0.10.0.TLDCNXM", "1728524876",
                    mapOf(
                        "ro.system.build" to XIAOMI_SYSTEM_FINGERPRINT,
                        "ro.product.build" to XIAOMI_PRODUCT_FINGERPRINT,
                        "ro.system_ext.build" to XIAOMI_SYSTEM_FINGERPRINT,
                        "ro.vendor.build" to XIAOMI_VENDOR_FINGERPRINT,
                        "ro.odm.build" to XIAOMI_FINGERPRINT,
                        "ro.vendor_dlkm.build" to XIAOMI_VENDOR_FINGERPRINT,
                        "ro.odm_dlkm.build" to XIAOMI_FINGERPRINT,
                    ),
                ),
            textProps = buildTextProps(
                flavor = "missi_phoneext4_cn-user",
                id = "TKQ1.221114.001",
                incremental = "V816.0.10.0.TLDCNXM",
                buildDate = "Thu Oct 10 01:47:56 UTC 2024",
            ),
            sensorVendor = "Xiaomi Communications Co., Ltd.",
            fusedSensorVendor = "MI",
        ),
        Profile(
            id = "oneplus_8",
            label = "OnePlus 8",
            detail = "ColorOS 13.1 · Android 13 · IN2010",
            props = mapOf(
                "ro.product.model" to "IN2010",
                "ro.product.brand" to "OnePlus",
                "ro.product.manufacturer" to "OnePlus",
                "ro.product.device" to "OnePlus8",
                "ro.product.name" to "OnePlus8_CH",
                "ro.product.board" to "kona",
                "ro.product.first_api_level" to "29",
                "ro.board.platform" to "kona",
                "ro.soc.manufacturer" to "Qualcomm",
                "ro.soc.model" to "SM8250",
                "ro.serialno" to "c18b5c0b",
                "ro.revision" to "0",
                "ro.build.id" to "RKQ1.211119.001",
                "ro.build.display.id" to "IN2010_13.1.0.190(CN01)",
                "ro.build.flavor" to "qssi-user",
                "ro.build.user" to "root",
                "ro.build.host" to "dg02-pool06-kvm70",
                "ro.build.type" to "user",
                "ro.build.tags" to "release-keys",
                "ro.build.version.incremental" to "Q.179e8ec_c9aaf-13eb9",
                "ro.build.version.security_patch" to "2024-04-05",
                "ro.build.date.utc" to "1713154784",
                "ro.build.product" to "OnePlus8",
                "ro.build.characteristics" to "phone",
                "ro.hardware" to "qcom",
                "ro.hardware.egl" to "adreno",
                "ro.debuggable" to "0",
                "ro.adb.secure" to "1",
                "ro.boot.qemu" to "0",
                "ro.kernel.qemu" to "0",
                "ro.boot.logcat" to "-bkernel",
                "ro.vendor.build.security_patch" to "2024-04-05",
                "ro.build.fingerprint" to ONEPLUS_FINGERPRINT,
                "ro.product.build.fingerprint" to ONEPLUS_FINGERPRINT,
                "ro.system.build.fingerprint" to ONEPLUS_FINGERPRINT,
                "ro.vendor.build.fingerprint" to ONEPLUS_FINGERPRINT,
            ) + productPartition("vendor", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("odm", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("system", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("system_ext", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("product", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("vendor_dlkm", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("odm_dlkm", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                partitionBuildProps(
                    "RKQ1.211119.001", "Q.179e8ec_c9aaf-13eb9", "1713154784",
                    mapOf(
                        "ro.system.build" to ONEPLUS_FINGERPRINT,
                        "ro.product.build" to ONEPLUS_FINGERPRINT,
                        "ro.system_ext.build" to ONEPLUS_FINGERPRINT,
                        "ro.vendor.build" to ONEPLUS_FINGERPRINT,
                        "ro.odm.build" to ONEPLUS_FINGERPRINT,
                        "ro.vendor_dlkm.build" to ONEPLUS_FINGERPRINT,
                        "ro.odm_dlkm.build" to ONEPLUS_FINGERPRINT,
                    ),
                ),
            textProps = buildTextProps(
                flavor = "qssi-user",
                id = "RKQ1.211119.001",
                incremental = "Q.179e8ec_c9aaf-13eb9",
                buildDate = "Mon Apr 15 04:19:44 UTC 2024",
            ),
            sensorVendor = "OnePlus Technology Co., Ltd.",
            fusedSensorVendor = "1+",
        ),
    )

    /** A valid stored profile id; unknown and missing values mean the original identity. */
    fun normalize(id: String?): String = profiles.firstOrNull { it.id == id }?.id ?: DEFAULT_ID

    fun find(id: String?): Profile = profiles.firstOrNull { it.id == id } ?: profiles.first()

    fun label(id: String?): String = find(id).label

    /**
     * Parses the `[key]: [value]` lines printed by Android's `getprop`. Lines
     * that are not property lines (for example a supervisor message sharing
     * stderr) are ignored.
     */
    internal fun parseGuestProperties(output: String): Map<String, String> {
        val properties = LinkedHashMap<String, String>()
        val pattern = Regex("^\\[([^\\]]+)\\]: \\[(.*)\\]$")
        for (line in output.lineSequence()) {
            val match = pattern.matchEntire(line.trimEnd('\r')) ?: continue
            properties[match.groupValues[1]] = match.groupValues[2]
        }
        return properties
    }

    /**
     * Reads the effective identity from a running guest. Blocking: call from
     * a background dispatcher. Returns null when the guest is not running or
     * its property store cannot be read.
     */
    internal fun readEffectiveIdentity(context: Context, containerId: String): Map<String, String>? {
        if (!Vm.isRunning(context, containerId)) return null
        val result = GuestShell.run(
            context.applicationContext,
            listOf("/system/bin/getprop"),
            timeoutSeconds = 30,
            containerId = containerId,
        )
        val all = parseGuestProperties(result.output)
        if (all["ro.product.model"].isNullOrBlank()) return null
        return identityReportProperties.mapNotNull { key ->
            all[key]?.let { value -> key to value }
        }.toMap()
    }

    /**
     * Prepares `<container>/rom.json` for the selected profile.
     *
     * The first non-default selection saves the untouched manifest as
     * `rom.base.json`. Every later start rebuilds `rom.json` from that base.
     * Identity properties are also written into the guest's text property
     * files (for values with spaces and for partition properties init does
     * not let a boot property override). Returns false if a manifest or one
     * of those files cannot be read or written.
     */
    fun prepare(containerDir: File, profileId: String?, bootHelper: ByteArray? = null): Boolean {
        val manifest = File(containerDir, "rom.json")
        val profile = find(profileId)
        // Build and product properties live in text property files too.
        // Apply them before the manifest, and restore them for the default
        // profile, even on legacy containers without a manifest.
        val buildPropsOk = applyImageProperties(containerDir, profile, bootHelper)
        // Sensor vendor labels live inside two guest libraries. This is
        // independent of the container manifest, so apply it even to legacy
        // containers and restore the originals for the default profile.
        val sensorsOk = applySensorVendors(containerDir, profile)
        if (!manifest.isFile) return buildPropsOk && sensorsOk // a legacy container without a manifest
        val base = File(containerDir, "rom.base.json")
        val manifestOk = try {
            if (!base.isFile) {
                if (profile.id == DEFAULT_ID) return buildPropsOk && sensorsOk
                val original = manifest.readText()
                JSONObject(original) // do not keep a damaged manifest as the base
                writeAtomic(base, original)
            }
            val root = JSONObject(base.readText())
            if (profile.id != DEFAULT_ID) {
                val bootProps = root.optJSONObject("boot_props") ?: JSONObject()
                for ((key, value) in profile.props) {
                    require(validProperty(key, value)) { "invalid device property $key" }
                    bootProps.put(key, value)
                }
                root.put("boot_props", bootProps)
            }
            writeAtomic(manifest, root.toString(2) + "\n")
            true
        } catch (_: Exception) {
            false
        }
        return manifestOk && sensorsOk && buildPropsOk
    }

    /**
     * Rewrites existing identity lines in the guest's text property files.
     * The runtime cannot carry values containing spaces in `boot_props`, and
     * Android 13 loads the product/ODM partition files too late for some
     * boot properties to override. Originals are kept under
     * `.device-base/image-props/`; every start restores them first and then
     * applies the selected profile (the default profile only restores).
     * Missing files or keys are left alone for other ROM layouts.
     */
    internal fun applyImageProperties(
        containerDir: File,
        profile: Profile,
        bootHelper: ByteArray? = null,
    ): Boolean {
        val root = File(containerDir, "root")
        if (!root.isDirectory) return true
        val api = Library.containerApi(containerDir)
        val backups = File(containerDir, ".device-base/image-props")
        var ok = true
        if (backups.isDirectory) {
            backups.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { backup ->
                val relative = backup.relativeTo(backups).invariantSeparatorsPath
                val target = File(root, relative)
                try {
                    if (target.isFile && target.parentFile?.isDirectory == true) {
                        val original = backup.readBytes()
                        if (!target.readBytes().contentEquals(original)) target.writeBytes(original)
                    }
                } catch (_: Exception) {
                    ok = false
                }
            }
        }
        val createdMarkers = File(containerDir, CREATED_IMAGE_FILES)
        if (createdMarkers.isDirectory) {
            val markers = createdMarkers.walkTopDown().filter { it.isFile }.toList()
            for (marker in markers) {
                val relative = marker.relativeTo(createdMarkers).invariantSeparatorsPath
                val target = File(root, relative)
                try {
                    if (target.exists() && (target.isDirectory || !target.delete())) {
                        ok = false
                        continue
                    }
                    if (!marker.delete()) ok = false
                } catch (_: Exception) {
                    ok = false
                }
            }
        }
        // The boot helper is ours, not part of the image. Remove an older copy
        // first; every profile application installs the version it needs.
        val helper = File(root, BOOT_HELPER_PATH)
        try {
            if (helper.exists() && !helper.delete()) ok = false
        } catch (_: Exception) {
            ok = false
        }
        if (profile.id == DEFAULT_ID) return ok
        val replacements = LinkedHashMap<String, String>()
        for ((key, value) in profile.props) {
            // Hardware and kernel/emulator properties are deliberately not
            // written into build.prop files: they select guest hardware and
            // the renderer. The init script's hard-coded legacy QEMU property
            // is handled separately below.
            if (key.startsWith("ro.hardware") || key.startsWith("ro.kernel.") || key.startsWith("ro.boot.")) {
                continue
            }
            replacements[key] = value
        }
        replacements.putAll(profile.textProps)
        if (replacements.isNotEmpty()) {
            for (relative in IMAGE_PROPERTY_FILES) {
                val target = File(root, relative)
                if (!target.isFile) continue
                try {
                    val original = target.readText()
                    val patched = patchPropertyText(original, replacements)
                    if (patched == original) continue
                    val backup = File(backups, relative)
                    if (!backup.isFile) {
                        backup.parentFile?.mkdirs()
                        writeAtomic(backup, original)
                    }
                    target.writeText(patched)
                } catch (_: Exception) {
                    ok = false
                }
            }
        }
        val hideQemu = profile.props["ro.kernel.qemu"] == "0"
        val otherHardware = profile.props["ro.hardware"]?.let { it != "ranchu" } == true
        val bootClipboardFix = hideQemu && api >= FIRST_BOOT_CLIPBOARD_API
        if (hideQemu || otherHardware) {
            val target = File(root, QEMU_INIT_SCRIPT)
            if (target.isFile) {
                try {
                    val original = target.readText()
                    var patched = original
                    if (hideQemu) patched = hideQemuKernelProperty(patched)
                    if (bootClipboardFix) patched = addBootClipboardFix(patched)
                    if (otherHardware) patched = useRanchFstabForHardware(patched)
                    if (patched != original) {
                        val backup = File(backups, QEMU_INIT_SCRIPT)
                        if (!backup.isFile) {
                            backup.parentFile?.mkdirs()
                            writeAtomic(backup, original)
                        }
                        target.writeText(patched)
                    }
                } catch (_: Exception) {
                    ok = false
                }
            } else if (bootClipboardFix) {
                // Without the init hook Android 12+ clipboard sync stays off
                // (ClipboardService needs ro.boot.qemu=1 while it initializes).
                ok = false
            }
        }
        if (otherHardware) {
            val target = File(root, RANCHU_FSTAB)
            if (target.isFile) {
                try {
                    val original = target.readText()
                    if (original != HARMLESS_FSTAB) {
                        val backup = File(backups, RANCHU_FSTAB)
                        if (!backup.isFile) {
                            backup.parentFile?.mkdirs()
                            writeAtomic(backup, original)
                        }
                        target.writeText(HARMLESS_FSTAB)
                    }
                } catch (_: Exception) {
                    ok = false
                }
            }
            val hardware = profile.props["ro.hardware"]
            if (hardware == null || !validHardwareName(hardware)) {
                ok = false
            } else {
                if (!createImageCopyIfMissing(
                        root,
                        containerDir,
                        QEMU_INIT_SCRIPT,
                        "vendor/etc/init/hw/init.$hardware.rc",
                    )
                ) {
                    ok = false
                }
                if (!createImageCopyIfMissing(
                        root,
                        containerDir,
                        "vendor/lib64/hw/hwcomposer.ranchu.so",
                        "vendor/lib64/hw/hwcomposer.$hardware.so",
                    )
                ) {
                    ok = false
                }
            }
        }
        val egl = profile.props["ro.hardware.egl"]
        if (egl != null && egl != "emulation" && validHardwareName(egl)) {
            for (library in listOf("libEGL", "libGLESv1_CM", "libGLESv2")) {
                if (!createImageCopyIfMissing(
                        root,
                        containerDir,
                        "vendor/lib64/egl/${library}_emulation.so",
                        "vendor/lib64/egl/${library}_$egl.so",
                    )
                ) {
                    ok = false
                }
            }
        }
        if (bootClipboardFix) {
            if (bootHelper == null) {
                ok = false
            } else if (!installBootHelper(root, bootHelper)) {
                ok = false
            }
        }
        return ok
    }

    private fun validHardwareName(value: String): Boolean =
        value.isNotEmpty() &&
            value != "." &&
            value != ".." &&
            value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' || it == '.' }

    /**
     * Creates a copy of an image file for a spoofed hardware name (for example
     * init.qcom.rc and hwcomposer.qcom.so for the ranchu image). If the ROM
     * already has its own file at that path it is left untouched. Files made
     * here are tracked under `.device-base/image-props-created` and removed
     * again when another profile or the default profile is applied.
     */
    private fun createImageCopyIfMissing(
        root: File,
        containerDir: File,
        sourceRelative: String,
        targetRelative: String,
    ): Boolean {
        val target = File(root, targetRelative)
        if (target.exists()) return true
        val source = File(root, sourceRelative)
        if (!source.isFile) return true
        return try {
            target.parentFile?.mkdirs()
            val marker = File(containerDir, "$CREATED_IMAGE_FILES/$targetRelative")
            marker.parentFile?.mkdirs()
            marker.writeText("")
            try {
                source.copyTo(target, overwrite = false)
            } catch (e: Exception) {
                marker.delete()
                throw e
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Places the arm64 boot helper in the guest's data partition. Only init's
     * root `exec_background` hook runs it. The file is ours, not part of the
     * image, so [applyImageProperties] removes a previous copy before every
     * application and leaves none when the default profile is restored.
     */
    private fun installBootHelper(root: File, bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val target = File(root, BOOT_HELPER_PATH)
        return try {
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
            try {
                Files.setPosixFilePermissions(
                    target.toPath(),
                    PosixFilePermissions.fromString("rwxr-xr-x"),
                )
            } catch (_: UnsupportedOperationException) {
                // Host JVM tests on Windows have no POSIX permission view; the
                // device's app-private filesystem does.
            }
            target.isFile && target.length() == bytes.size.toLong()
        } catch (_: Exception) {
            target.delete()
            false
        }
    }

    /**
     * Android 13's init.ranchu.rc sets the deprecated ro.kernel.qemu to 1 in
     * early-init, before boot properties apply. Rewrite that one existing
     * line for profiles that hide the QEMU flags, preserving comments,
     * indentation and line endings.
     */
    internal fun hideQemuKernelProperty(text: String): String {
        if (text.isEmpty()) return text
        val out = StringBuilder(text.length + 8)
        val lines = text.split("\n")
        for (index in lines.indices) {
            val raw = lines[index]
            val carriageReturn = raw.endsWith("\r")
            val line = if (carriageReturn) raw.dropLast(1) else raw
            val position = line.indexOf("setprop")
            val replacement = if (position >= 0 && line.trim() == "setprop ro.kernel.qemu 1") {
                line.substring(0, position) + "setprop ro.kernel.qemu 0"
            } else {
                null
            }
            out.append(replacement ?: line)
            if (carriageReturn) out.append('\r')
            if (index < lines.lastIndex) out.append('\n')
        }
        return out.toString()
    }

    /**
     * Adds init's hook that starts the helper when system_server reports its
     * start. The helper briefly raises ro.boot.qemu for ClipboardService's
     * initialization, restores it to 0 right after the clipboard monitor
     * exists, and restarts the camera provider so that it starts with the
     * final value. Keeps the script's line endings and is idempotent.
     */
    internal fun addBootClipboardFix(text: String): String {
        if (text.contains(BOOT_HELPER_GUEST_PATH)) return text
        val newline = if (text.contains("\r\n")) "\r\n" else "\n"
        val out = StringBuilder(text.length + 96)
        out.append(text)
        if (out.isNotEmpty() && out[out.lastIndex] != '\n') out.append(newline)
        out.append(newline)
        out.append("on property:sys.system_server.start_count=*").append(newline)
        out.append("    exec_background ").append(BOOT_HELPER_GUEST_PATH).append(" monitor").append(newline)
        return out.toString()
    }

    /**
     * The ranchu init script swaps on /vendor/etc/fstab.${ro.hardware}. With a
     * spoofed hardware name that file is absent, so use the harmless
     * fstab.ranchu that this image still mounts during early and late fs.
     */
    internal fun useRanchFstabForHardware(text: String): String =
        text.replace("/vendor/etc/fstab.\${ro.hardware}", "/vendor/etc/fstab.ranchu")

    /**
     * Replaces existing `key=value` lines for [replacements], preserving line
     * endings, comments and every other line. Keys absent from [text] are not
     * added.
     */
    internal fun patchPropertyText(text: String, replacements: Map<String, String>): String {
        if (replacements.isEmpty() || text.isEmpty()) return text
        val out = StringBuilder(text.length + 64)
        val lines = text.split("\n")
        for (index in lines.indices) {
            val raw = lines[index]
            val carriageReturn = raw.endsWith("\r")
            val line = if (carriageReturn) raw.dropLast(1) else raw
            var replacement: String? = null
            if (!line.trimStart().startsWith("#")) {
                val equals = line.indexOf('=')
                if (equals > 0) {
                    val key = line.substring(0, equals)
                    val value = replacements[key]
                    if (value != null) replacement = "$key=$value"
                }
            }
            out.append(replacement ?: line)
            if (carriageReturn) out.append('\r')
            if (index < lines.lastIndex) out.append('\n')
        }
        return out.toString()
    }

    /**
     * Replaces the sensor-vendor labels in the guest's sensor HAL and
     * SensorService library. The originals are kept under
     * `.device-base/sensor-vendor/` outside the guest root, so switching back
     * to the default profile restores them. Only the known vendor strings are
     * changed; sensor capabilities, names and code are untouched.
     *
     * The Android 13 goldfish sensors HAL lives in vendor/lib64/hw and carries
     * "The Android Open Source Project". SensorService's fused sensors carry
     * the short vendor "AOSP" in system/lib64/libsensorservice.so. Other ROMs
     * without these files or strings are left alone.
     */
    internal fun applySensorVendors(containerDir: File, profile: Profile): Boolean {
        val root = File(containerDir, "root")
        if (!root.isDirectory) return true
        val backups = File(containerDir, ".device-base/sensor-vendor")
        var ok = true
        val hwDir = File(root, "vendor/lib64/hw")
        val halFiles = hwDir.listFiles()?.filter { file ->
            file.isFile && file.name.endsWith(".so") &&
                file.name.contains("sensors", ignoreCase = true)
        }.orEmpty()
        for (file in halFiles) {
            if (!patchVendorFile(root, file, backups, LONG_SENSOR_VENDOR, profile.sensorVendor)) ok = false
        }
        val fused = File(root, "system/lib64/libsensorservice.so")
        if (fused.isFile && !patchVendorFile(root, fused, backups, FUSED_SENSOR_VENDOR, profile.fusedSensorVendor)) {
            ok = false
        }
        return ok
    }

    private fun patchVendorFile(
        root: File,
        target: File,
        backups: File,
        placeholder: String,
        vendor: String?,
    ): Boolean {
        return try {
            val relative = target.relativeTo(root).invariantSeparatorsPath
            val backup = File(backups, relative)
            val original: ByteArray
            if (backup.isFile) {
                original = backup.readBytes()
            } else {
                val current = target.readBytes()
                // Do not adopt a file that no longer carries the original
                // string: it may be a future ROM's build with another vendor.
                if (!hasNullTerminatedString(current, placeholder)) return true
                backup.parentFile?.mkdirs()
                backup.writeBytes(current)
                original = current
            }
            if (!hasNullTerminatedString(original, placeholder)) return true
            val wanted = if (vendor == null) {
                original
            } else {
                replaceNullTerminatedString(original, placeholder, vendor) ?: return false
            }
            if (!target.readBytes().contentEquals(wanted)) {
                RandomAccessFile(target, "rw").use { stream ->
                    stream.setLength(0)
                    stream.write(wanted)
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Replaces the one null-terminated [placeholder] in [bytes] with
     * [replacement], zero-filling the rest of the original fixed-length slot.
     * Returns null when the placeholder is missing or ambiguous, or the
     * replacement is longer than the slot.
     */
    internal fun replaceNullTerminatedString(bytes: ByteArray, placeholder: String, replacement: String): ByteArray? {
        val needle = placeholder.toByteArray(Charsets.UTF_8)
        val value = replacement.toByteArray(Charsets.UTF_8)
        if (value.isEmpty() || value.size > needle.size) return null
        if (value.any { it !in 0x20..0x7e }) return null
        val index = findUniqueNullTerminated(bytes, needle) ?: return null
        val patched = bytes.copyOf()
        patched.fill(0, index, index + needle.size)
        value.copyInto(patched, index)
        return patched
    }

    private fun hasNullTerminatedString(bytes: ByteArray, text: String): Boolean =
        findUniqueNullTerminated(bytes, text.toByteArray(Charsets.UTF_8)) != null

    private fun findUniqueNullTerminated(bytes: ByteArray, needle: ByteArray): Int? {
        if (needle.isEmpty()) return null
        var found = -1
        var i = 0
        while (i <= bytes.size - needle.size - 1) {
            var match = true
            for (j in needle.indices) {
                if (bytes[i + j] != needle[j]) {
                    match = false
                    break
                }
            }
            if (match && bytes[i + needle.size].toInt() == 0) {
                if (found >= 0) return null
                found = i
            }
            i++
        }
        return found.takeIf { it >= 0 }
    }


    /** Matches the runtime's manifest validation: ASCII graphic text, at most 91 value bytes. */
    internal fun validProperty(key: String, value: String): Boolean {
        if (key.isEmpty() || key.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in '0'..'9' && it !in "._-@:" }) {
            return false
        }
        if (value.isEmpty() || value.toByteArray(Charsets.UTF_8).size > MAX_VALUE_BYTES) return false
        return value.all { it in '!'..'~' }
    }

    private fun partitionBuildProps(
        id: String,
        incremental: String,
        dateUtc: String,
        fingerprints: Map<String, String>,
    ): Map<String, String> = buildMap {
        for ((prefix, fingerprint) in fingerprints) {
            put("$prefix.id", id)
            put("$prefix.tags", "release-keys")
            put("$prefix.type", "user")
            put("$prefix.version.incremental", incremental)
            put("$prefix.version.release", ANDROID_RELEASE)
            put("$prefix.version.sdk", "33")
            put("$prefix.date.utc", dateUtc)
            put("$prefix.fingerprint", fingerprint)
        }
    }

    private fun buildTextProps(
        flavor: String,
        id: String,
        incremental: String,
        buildDate: String,
    ): Map<String, String> {
        val partitions = listOf(
            "ro.build",
            "ro.system.build",
            "ro.product.build",
            "ro.system_ext.build",
            "ro.vendor.build",
            "ro.odm.build",
            "ro.vendor_dlkm.build",
            "ro.odm_dlkm.build",
        )
        return buildMap {
            put("ro.build.description", "$flavor $ANDROID_RELEASE $id $incremental release-keys")
            for (prefix in partitions) put("$prefix.date", buildDate)
        }
    }

    private fun productPartition(
        partition: String,
        brand: String,
        manufacturer: String,
        model: String?,
        name: String,
        device: String,
    ): Map<String, String> = buildMap {
        put("ro.product.$partition.brand", brand)
        put("ro.product.$partition.manufacturer", manufacturer)
        if (model != null) put("ro.product.$partition.model", model)
        put("ro.product.$partition.name", name)
        put("ro.product.$partition.device", device)
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            if (!tmp.renameTo(target)) throw IllegalStateException("cannot write ${target.name}")
        }
    }
}
