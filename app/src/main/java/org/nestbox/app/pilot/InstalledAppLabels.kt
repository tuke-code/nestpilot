// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.content.res.Configuration
import java.io.File
import java.util.Locale

/** A third-party guest package with the labels it uses in different locales. */
internal data class InstalledAppLabels(
    val packageName: String,
    val labels: List<String>,
)

/**
 * Reads an APK's package label without installing it on the host phone. The
 * guest's APK files live under the app's own container directory, so the host
 * PackageManager can parse them directly. Chinese, English and the host's
 * current locale are included so a user can name an installed app in either
 * language.
 */
internal fun appLabelsFromArchive(context: Context, apk: File): List<String> {
    if (!apk.isFile) return emptyList()
    val pm = context.packageManager
    val info = try {
        pm.getPackageArchiveInfo(apk.absolutePath, 0)
    } catch (_: Throwable) {
        null
    } ?: return emptyList()
    val appInfo = info.applicationInfo ?: return emptyList()
    appInfo.sourceDir = apk.absolutePath
    appInfo.publicSourceDir = apk.absolutePath
    val labels = LinkedHashSet<String>()
    fun add(label: CharSequence?) {
        if (label != null) singleLine(label.toString()).takeIf { it.isNotEmpty() }?.let(labels::add)
    }
    try {
        add(pm.getApplicationLabel(appInfo))
    } catch (_: Throwable) {
    }
    val labelRes = appInfo.labelRes
    if (labelRes != 0) {
        val resources = try {
            pm.getResourcesForApplication(appInfo)
        } catch (_: Throwable) {
            null
        }
        if (resources != null) {
            val baseConfig = Configuration(resources.configuration)
            val metrics = resources.displayMetrics
            for (locale in listOf(Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH, Locale.getDefault())) {
                try {
                    val config = Configuration(baseConfig)
                    config.setLocale(locale)
                    resources.updateConfiguration(config, metrics)
                    add(resources.getText(labelRes))
                } catch (_: Throwable) {
                }
            }
            try {
                resources.updateConfiguration(baseConfig, metrics)
            } catch (_: Throwable) {
            }
        }
    }
    return labels.toList()
}

/**
 * Parses `pm list packages -f -3` lines of the form
 * `package:/data/app/.../base.apk=com.example`. The returned pair is
 * (package name, guest APK path). Paths can contain '=' themselves, so only
 * the last '=' separates the package name.
 */
internal fun parsePackagePathLines(output: String): List<Pair<String, String>> {
    return output.lineSequence().mapNotNull { raw ->
        val line = raw.trim()
        if (!line.startsWith("package:")) return@mapNotNull null
        val rest = line.removePrefix("package:")
        val separator = rest.lastIndexOf('=')
        if (separator <= 0 || separator == rest.lastIndex) return@mapNotNull null
        val path = rest.substring(0, separator).trim()
        val packageName = rest.substring(separator + 1).trim()
        if (path.isEmpty() || packageName.isEmpty()) null else packageName to path
    }.toList()
}

/**
 * Matches a user-spoken app name against the labels read from installed
 * packages. Normalized equality wins; a unique/partial label match is only a
 * fallback. Returns the matching package name or null.
 */
internal fun matchInstalledAppLabel(query: String, catalog: List<InstalledAppLabels>): String? {
    val normalizedQuery = normalizeAppName(query)
    if (normalizedQuery.isEmpty()) return null
    val normalized = catalog.map { entry ->
        entry.packageName to entry.labels.map(::normalizeAppName).filter { it.isNotEmpty() }
    }
    normalized.firstOrNull { (_, labels) -> labels.any { it == normalizedQuery } }?.let { return it.first }
    return normalized
        .filter { (_, labels) -> labels.any { it.contains(normalizedQuery) } }
        .minByOrNull { (_, labels) -> labels.minOfOrNull { it.length } ?: Int.MAX_VALUE }
        ?.first
}
