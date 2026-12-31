// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import java.util.Locale

private const val ACTION_SETTINGS = "android.settings.SETTINGS"

private val MAIN_SETTINGS_KEYS = setOf(
    "设置", "系统设置", "主设置", "全部设置", "settings", "setting", "system", "systemsettings",
    "main", "mainsettings",
)

/**
 * Common Settings app destinations, keyed by the compacted Chinese or English
 * section title. Only activities/actions that exist in the AOSP Settings app
 * are mapped; a missing action surfaces as a normal tool error.
 */
private val SETTINGS_ACTIONS: Map<String, String> = mapOf(
    "wifi" to "android.settings.WIFI_SETTINGS",
    "wlan" to "android.settings.WIFI_SETTINGS",
    "wireless" to "android.settings.WIFI_SETTINGS",
    "无线网络" to "android.settings.WIFI_SETTINGS",
    "无线局域网" to "android.settings.WIFI_SETTINGS",
    "wifi设置" to "android.settings.WIFI_SETTINGS",
    "network" to "android.settings.WIRELESS_SETTINGS",
    "networkandinternet" to "android.settings.WIRELESS_SETTINGS",
    "wirelessandnetworks" to "android.settings.WIRELESS_SETTINGS",
    "网络" to "android.settings.WIRELESS_SETTINGS",
    "网络设置" to "android.settings.WIRELESS_SETTINGS",
    "网络和互联网" to "android.settings.WIRELESS_SETTINGS",
    "网络和互联网设置" to "android.settings.WIRELESS_SETTINGS",
    "bluetooth" to "android.settings.BLUETOOTH_SETTINGS",
    "蓝牙" to "android.settings.BLUETOOTH_SETTINGS",
    "sound" to "android.settings.SOUND_SETTINGS",
    "声音" to "android.settings.SOUND_SETTINGS",
    "声音和振动" to "android.settings.SOUND_SETTINGS",
    "音量" to "android.settings.SOUND_SETTINGS",
    "display" to "android.settings.DISPLAY_SETTINGS",
    "显示" to "android.settings.DISPLAY_SETTINGS",
    "显示和亮度" to "android.settings.DISPLAY_SETTINGS",
    "亮度" to "android.settings.DISPLAY_SETTINGS",
    "notification" to "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
    "notifications" to "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
    "通知" to "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
    "通知管理" to "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
    "app" to "android.settings.APPLICATION_SETTINGS",
    "apps" to "android.settings.APPLICATION_SETTINGS",
    "应用" to "android.settings.APPLICATION_SETTINGS",
    "应用管理" to "android.settings.APPLICATION_SETTINGS",
    "storage" to "android.settings.INTERNAL_STORAGE_SETTINGS",
    "存储" to "android.settings.INTERNAL_STORAGE_SETTINGS",
    "存储空间" to "android.settings.INTERNAL_STORAGE_SETTINGS",
    "battery" to "android.settings.BATTERY_SAVER_SETTINGS",
    "电池" to "android.settings.BATTERY_SAVER_SETTINGS",
    "location" to "android.settings.LOCATION_SOURCE_SETTINGS",
    "位置" to "android.settings.LOCATION_SOURCE_SETTINGS",
    "位置信息" to "android.settings.LOCATION_SOURCE_SETTINGS",
    "security" to "android.settings.SECURITY_SETTINGS",
    "安全" to "android.settings.SECURITY_SETTINGS",
    "privacy" to "android.settings.PRIVACY_SETTINGS",
    "隐私" to "android.settings.PRIVACY_SETTINGS",
    "accessibility" to "android.settings.ACCESSIBILITY_SETTINGS",
    "无障碍" to "android.settings.ACCESSIBILITY_SETTINGS",
    "language" to "android.settings.LOCALE_SETTINGS",
    "语言" to "android.settings.LOCALE_SETTINGS",
    "语言和输入法" to "android.settings.LOCALE_SETTINGS",
    "input" to "android.settings.INPUT_METHOD_SETTINGS",
    "inputmethod" to "android.settings.INPUT_METHOD_SETTINGS",
    "输入法" to "android.settings.INPUT_METHOD_SETTINGS",
    "date" to "android.settings.DATE_SETTINGS",
    "time" to "android.settings.DATE_SETTINGS",
    "datetime" to "android.settings.DATE_SETTINGS",
    "dateandtime" to "android.settings.DATE_SETTINGS",
    "日期" to "android.settings.DATE_SETTINGS",
    "时间" to "android.settings.DATE_SETTINGS",
    "日期和时间" to "android.settings.DATE_SETTINGS",
    "about" to "android.settings.DEVICE_INFO_SETTINGS",
    "aboutphone" to "android.settings.DEVICE_INFO_SETTINGS",
    "deviceinfo" to "android.settings.DEVICE_INFO_SETTINGS",
    "关于手机" to "android.settings.DEVICE_INFO_SETTINGS",
    "关于设备" to "android.settings.DEVICE_INFO_SETTINGS",
    "defaultapps" to "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
    "默认应用" to "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
    "home" to "android.settings.HOME_SETTINGS",
    "主屏幕" to "android.settings.HOME_SETTINGS",
    "datausage" to "android.settings.DATA_USAGE_SETTINGS",
    "流量" to "android.settings.DATA_USAGE_SETTINGS",
    "数据使用" to "android.settings.DATA_USAGE_SETTINGS",
    "account" to "android.settings.SYNC_SETTINGS",
    "accounts" to "android.settings.SYNC_SETTINGS",
    "sync" to "android.settings.SYNC_SETTINGS",
    "账户" to "android.settings.SYNC_SETTINGS",
    "账号" to "android.settings.SYNC_SETTINGS",
    "同步" to "android.settings.SYNC_SETTINGS",
    "vpn" to "android.settings.VPN_SETTINGS",
    "虚拟专用网络" to "android.settings.VPN_SETTINGS",
    "cast" to "android.settings.CAST_SETTINGS",
    "screencast" to "android.settings.CAST_SETTINGS",
    "投屏" to "android.settings.CAST_SETTINGS",
    "无线显示" to "android.settings.CAST_SETTINGS",
    "print" to "android.settings.PRINT_SETTINGS",
    "打印" to "android.settings.PRINT_SETTINGS",
    "nfc" to "android.settings.NFC_SETTINGS",
    "development" to "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
    "developer" to "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
    "developeroptions" to "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
    "开发者选项" to "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
    "dataroaming" to "android.settings.DATA_ROAMING_SETTINGS",
    "数据漫游" to "android.settings.DATA_ROAMING_SETTINGS",
    "screensaver" to "android.settings.DREAM_SETTINGS",
    "屏保" to "android.settings.DREAM_SETTINGS",
)

internal fun settingsActionFor(section: String): String? {
    val raw = singleLine(section).lowercase(Locale.ROOT)
    if (raw.isEmpty()) return ACTION_SETTINGS
    val compact = raw.filter { it.isLetterOrDigit() }
    if (compact.isEmpty()) return null
    if (compact in MAIN_SETTINGS_KEYS) return ACTION_SETTINGS
    val withoutSuffix = compact
        .removeSuffix("设置")
        .removeSuffix("settings")
        .removeSuffix("管理")
    return SETTINGS_ACTIONS[withoutSuffix] ?: SETTINGS_ACTIONS[compact]
}

/**
 * Packages that must not be force-stopped by close_app: the launcher, UI,
 * telephony, permission/installer/IME infrastructure and provider services.
 * This keeps a "close app" request from breaking the virtual phone itself.
 */
internal fun isProtectedGuestPackage(packageName: String): Boolean {
    val pkg = packageName.trim().lowercase(Locale.ROOT)
    if (pkg.isEmpty() || pkg == "android" || pkg == "com.android.phone" || pkg == "com.google.android.gms") {
        return true
    }
    if (pkg.startsWith("com.android.providers.")) return true
    return pkg.contains("systemui") ||
        pkg.contains("launcher") ||
        pkg.contains("packageinstaller") ||
        pkg.contains("permissioncontroller") ||
        pkg.contains("inputmethod")
}
