// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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
    private const val LONG_SENSOR_VENDOR = "The Android Open Source Project"
    private const val FUSED_SENSOR_VENDOR = "AOSP"

    data class Profile(
        val id: String,
        val label: String,
        val detail: String,
        /** Added to the manifest's `boot_props`. Values must pass [validProperty]. */
        val props: Map<String, String>,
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
                "ro.build.fingerprint" to
                    "samsung/c1qzcx/c1q:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys",
                "ro.product.build.fingerprint" to
                    "samsung/c1qzcx/qssi:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys",
                "ro.system.build.fingerprint" to
                    "samsung/c1qzcx/qssi:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys",
                "ro.vendor.build.fingerprint" to
                    "samsung/c1qzcx/c1q:11/RP1A.200720.012/N9810ZCSDHYD1:user/release-keys",
            ) + productPartition("vendor", "samsung", "samsung", "SM-N9810", "c1qzcx", "c1q") +
                productPartition("odm", "samsung", "samsung", "SM-N9810", "c1qzcx", "c1q") +
                productPartition("system", "samsung", "samsung", "SM-N9810", "c1qzcx", "qssi") +
                productPartition("system_ext", "samsung", "samsung", "SM-N9810", "c1qzcx", "qssi") +
                productPartition("product", "samsung", "samsung", "SM-N9810", "c1qzcx", "qssi"),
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
                "ro.build.fingerprint" to
                    "Xiaomi/psyche/psyche:13/TKQ1.221114.001/V816.0.10.0.TLDCNXM:user/release-keys",
                "ro.product.build.fingerprint" to
                    "Xiaomi/psyche/missi:13/TKQ1.221114.001/V816.0.10.0.TLDCNXM:user/release-keys",
                "ro.system.build.fingerprint" to
                    "qti/missi/missi:13/TKQ1.221114.001/V816.0.10.0.TLDCNXM:user/release-keys",
                "ro.vendor.build.fingerprint" to
                    "Xiaomi/psyche/psyche:13/RKQ1.211001.001/V816.0.10.0.TLDCNXM:user/release-keys",
            ) + productPartition("vendor", "Xiaomi", "Xiaomi", "2112123AC", "psyche", "psyche") +
                productPartition("odm", "Xiaomi", "Xiaomi", "2112123AC", "psyche", "psyche") +
                productPartition("product", "Xiaomi", "QUALCOMM", "miproduct", "psyche", "missi") +
                productPartition("system", "qti", "QUALCOMM", "missi", "missi", "missi") +
                productPartition("system_ext", "qti", "QUALCOMM", "missi", "missi", "missi"),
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
                "ro.build.fingerprint" to
                    "OnePlus/OnePlus8_CH/OnePlus8:13/RKQ1.211119.001/Q.179e8ec_c9aaf-13eb9:user/release-keys",
                "ro.product.build.fingerprint" to
                    "OnePlus/OnePlus8_CH/OnePlus8:13/RKQ1.211119.001/Q.179e8ec_c9aaf-13eb9:user/release-keys",
                "ro.system.build.fingerprint" to
                    "OnePlus/OnePlus8_CH/OnePlus8:13/RKQ1.211119.001/Q.179e8ec_c9aaf-13eb9:user/release-keys",
                "ro.vendor.build.fingerprint" to
                    "OnePlus/OnePlus8_CH/OnePlus8:13/RKQ1.211119.001/Q.179e8ec_c9aaf-13eb9:user/release-keys",
            ) + productPartition("vendor", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("odm", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("system", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("system_ext", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8") +
                productPartition("product", "OnePlus", "OnePlus", "IN2010", "OnePlus8_CH", "OnePlus8"),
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
     * Returns false if a manifest cannot be read or written.
     */
    fun prepare(containerDir: File, profileId: String?): Boolean {
        val manifest = File(containerDir, "rom.json")
        val profile = find(profileId)
        // Sensor vendor labels live inside two guest libraries. This is
        // independent of the container manifest, so apply it even to legacy
        // containers and restore the originals for the default profile.
        val sensorsOk = applySensorVendors(containerDir, profile)
        if (!manifest.isFile) return sensorsOk // a legacy container without a manifest
        val base = File(containerDir, "rom.base.json")
        val manifestOk = try {
            if (!base.isFile) {
                if (profile.id == DEFAULT_ID) return sensorsOk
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
        return manifestOk && sensorsOk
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
