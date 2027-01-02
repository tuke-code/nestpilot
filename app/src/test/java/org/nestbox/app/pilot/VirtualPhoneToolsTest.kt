// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualPhoneToolsTest {
    private val settingsXml = """
        <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
        <hierarchy rotation="0">
          <node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.android.settings" content-desc="" clickable="false" enabled="true" focused="false" bounds="[0,0][720,1280]">
            <node index="0" text="设置" resource-id="android:id/title" class="android.widget.TextView" package="com.android.settings" content-desc="" clickable="true" focused="false" bounds="[0,100][720,220]" />
            <node index="1" text="" resource-id="com.android.settings:id/search" class="android.widget.EditText" package="com.android.settings" content-desc="搜索设置" clickable="true" enabled="true" focused="true" bounds="[60,300][660,390]" />
            <node index="2" text="Wi-Fi &amp; 网络" resource-id="android:id/title" class="android.widget.TextView" package="com.android.settings" content-desc="WLAN, 已关闭" clickable="true" enabled="true" focused="false" bounds="[0,450][720,560]"></node>
            <node index="3" text="第一行&#10;第二行" resource-id="" class="android.widget.TextView" package="com.android.settings" content-desc="" clickable="false" enabled="false" focused="false" bounds="[0,600][720,680]" />
          </node>
        </hierarchy>
    """.trimIndent()

    @Test
    fun parsesSettingsHierarchyAndEscapedLabels() {
        val screen = parseUiScreen(settingsXml)!!
        assertEquals("com.android.settings", screen.packageName)
        assertEquals(720, screen.width)
        assertEquals(1280, screen.height)
        assertEquals(5, screen.nodes.size)
        val search = screen.nodes.single { it.resourceId == "com.android.settings:id/search" }
        assertTrue(search.editable)
        assertTrue(search.focused)
        assertEquals("搜索设置", search.label)
        val wifi = screen.nodes.single { it.contentDesc == "WLAN, 已关闭" }
        assertEquals("Wi-Fi & 网络", wifi.text)
        assertEquals("Wi-Fi & 网络", wifi.label)
        assertEquals(360, wifi.centerX)
        assertEquals(505, wifi.centerY)
        val multiline = screen.nodes.single { it.text.contains("第二行") }
        assertEquals("第一行 第二行", multiline.label)
        assertTrue(!multiline.enabled)
        assertTrue(!multiline.clickable)
    }

    @Test
    fun unescapesXmlEntitiesAndLeavesUnknownOnes() {
        assertEquals("a < b & c > d", unescapeXml("a &lt; b &amp; c &gt; d"))
        assertEquals("引号\"'", unescapeXml("引号&quot;&apos;"))
        assertEquals("中😀", unescapeXml("&#x4E2D;&#128512;"))
        assertEquals("&unknown;", unescapeXml("&unknown;"))
        assertEquals("plain", unescapeXml("plain"))
    }

    @Test
    fun choosesExactClickableTextOverDecorativeMatches() {
        val screen = UiScreen(
            packageName = "com.android.settings",
            width = 720,
            height = 1280,
            nodes = listOf(
                node(text = "WLAN 设置", clickable = true, top = 200),
                node(text = "WLAN", clickable = false, top = 300),
                node(text = "WLAN", clickable = true, top = 400),
                node(desc = "WLAN", clickable = true, top = 500),
            ),
        )
        val chosen = findTapNode(screen, "WLAN")!!
        assertEquals(360 to 460, chosen.centerX to chosen.centerY)
        val substring = findTapNode(screen, "设置")!!
        assertEquals("WLAN 设置", substring.text)
        assertNull(findTapNode(screen, "蓝牙"))
        assertNull(findTapNode(screen, "   "))
    }

    @Test
    fun prefersClickableContainerOverNonClickableChildLabel() {
        val screen = UiScreen(
            packageName = "com.example.tabs",
            width = 720,
            height = 1280,
            nodes = listOf(
                node(text = "", desc = "搜索", clickable = true, top = 1076),
                node(text = "搜索", clickable = false, top = 1095),
            ),
        )
        val chosen = findTapNode(screen, "搜索")!!
        assertTrue(chosen.clickable)
        assertEquals("搜索", chosen.contentDesc)
        assertEquals(360, chosen.centerX)
        assertEquals(1136, chosen.centerY)
    }

    @Test
    fun prefersEnabledNodesWhenTextMatches() {
        val screen = UiScreen(
            packageName = "com.android.settings",
            width = 720,
            height = 1280,
            nodes = listOf(
                node(text = "蓝牙", enabled = false, top = 100),
                node(text = "蓝牙", enabled = true, top = 300),
            ),
        )
        val chosen = findTapNode(screen, "蓝牙")!!
        assertTrue(chosen.enabled)
        assertEquals(360, chosen.centerY)
    }

    @Test
    fun listsVisibleElementsTopToBottomWithCentersAndFlags() {
        val screen = parseUiScreen(settingsXml)!!
        val elements = screenElements(screen)
        assertTrue(elements.any { it.startsWith("\"设置\"") && it.contains("@(360,160)") && it.contains("可点") })
        assertTrue(elements.any { it.startsWith("[输入框]") && it.contains("搜索设置") && it.contains("聚焦") })
        val firstTop = elements.indexOfFirst { it.contains("\"设置\"") }
        val lastTop = elements.indexOfFirst { it.contains("第一行") }
        assertTrue(firstTop in 0 until lastTop)
        assertEquals(4, elements.size)
        assertEquals(2, screenElements(screen, limit = 2).size)
    }

    @Test
    fun parsesTopResumedActivity() {
        val output = """
            ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
              topResumedActivity=ActivityRecord{b8eb42e u0 com.android.settings/.Settings t6}
            ResumedActivity: ActivityRecord{other u0 com.android.launcher3/.uioverrides.QuickstepLauncher t5}
        """.trimIndent()
        val foreground = parseTopActivity(output)!!
        assertEquals("com.android.settings", foreground.packageName)
        assertEquals(".Settings", foreground.activity)
        assertNull(parseTopActivity("nothing useful here"))
        assertEquals(
            "com.android.launcher3",
            parseTopActivity("ResumedActivity: ActivityRecord{a u0 com.android.launcher3/.Launcher t1}")?.packageName,
        )
    }

    @Test
    fun parsesLauncherComponentFromResolveActivity() {
        val output = """
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false
            org.nestbox.test.hello/.HelloActivity
        """.trimIndent()
        assertEquals("org.nestbox.test.hello/.HelloActivity", parseLauncherComponent(output))
        assertEquals(
            "com.example.app/com.example.app.MainActivity",
            parseLauncherComponent("No activity found\ncom.example.app/com.example.app.MainActivity\n"),
        )
        assertNull(parseLauncherComponent("priority=0 preferredOrder=0"))
        assertNull(parseLauncherComponent(""))
    }

    @Test
    fun detectsSystemPermissionPromptsInFrontOfApps() {
        assertTrue(
            isPermissionPrompt(
                ForegroundApp(
                    "com.google.android.permissioncontroller",
                    "com.google.android.permissioncontroller.permission.ui.GrantPermissionsActivity",
                ),
            ),
        )
        assertTrue(
            isPermissionPrompt(
                ForegroundApp(
                    "com.android.permissioncontroller",
                    ".permission.ui.GrantPermissionsActivity",
                ),
            ),
        )
        assertTrue(isPermissionPrompt(ForegroundApp("com.example", ".GrantPermissionsActivity")))
        assertFalse(isPermissionPrompt(ForegroundApp("com.android.deskclock", ".DeskClock")))
        assertFalse(isPermissionPrompt(ForegroundApp("com.android.settings", ".Settings")))
    }

    @Test
    fun recognisesPaymentButtonsWhileSkippingNavigationRows() {
        val empty = screenOf()
        assertTrue(tapRiskReason("立即支付", empty) != null)
        assertTrue(tapRiskReason("Buy now", empty) != null)
        assertTrue(isPaymentActionLabel("提交订单"))
        assertTrue(isPaymentActionLabel("Checkout"))
        assertFalse(isPaymentActionLabel("支付方式"))
        assertFalse(isPaymentActionLabel("Payment methods"))
        assertFalse(isPaymentActionLabel("Payment history"))
        assertFalse(isPaymentActionLabel("Settings"))
        assertFalse(isPaymentActionLabel("Confirm"))
        assertTrue(isConfirmActionLabel("Confirm"))
        assertTrue(isConfirmActionLabel("确认"))
        assertFalse(isPaymentPage(empty))
    }

    @Test
    fun confirmationIsRequiredForConfirmButtonsOnCheckoutPages() {
        val checkout = screenOf(
            node(text = "合计 ¥99.00", top = 100),
            node(text = "Confirm", clickable = true, top = 300),
        )
        assertTrue(isPaymentPage(checkout))
        assertTrue(tapRiskReason("Confirm", checkout) != null)
        assertTrue(tapRiskReason("继续", checkout) != null)

        val orderSummary = screenOf(node(text = "Order total $12.50", top = 100))
        assertTrue(isPaymentPage(orderSummary))
        assertTrue(tapRiskReason("Proceed", orderSummary) != null)

        val safe = screenOf(node(text = "Search settings", top = 100))
        assertFalse(isPaymentPage(safe))
        assertNull(tapRiskReason("Confirm", safe))
        assertNull(tapRiskReason("Settings", safe))
    }

    @Test
    fun rawTapsOnCheckoutPagesOrPayButtonsNeedConfirmation() {
        val checkout = screenOf(
            node(text = "合计 ¥99.00", top = 100),
            node(text = "确认", top = 300),
        )
        assertTrue(rawTapRiskReason(checkout, 360, 360) != null)

        val labeledPay = screenOf(node(text = "Buy now", clickable = true, top = 300))
        assertTrue(rawTapRiskReason(labeledPay, 360, 360) != null)

        val safe = screenOf(node(text = "Settings", clickable = true, top = 100))
        assertNull(rawTapRiskReason(safe, 360, 160))
        assertNull(rawTapRiskReason(safe, -1, 160))
        assertNull(rawTapRiskReason(safe, 360, 2000))
    }

    @Test
    fun resolvesAliasesAndPackagesOnlyWhenInstalled() {
        val installed = setOf(
            "com.android.settings",
            "com.google.android.deskclock",
            "com.android.documentsui",
            "com.example.notes",
        )
        assertEquals("com.android.settings", resolveInstalledApp("设置", installed))
        assertEquals("com.android.settings", resolveInstalledApp(" Settings ", installed))
        assertEquals("com.google.android.deskclock", resolveInstalledApp("clock", installed))
        assertEquals("com.android.documentsui", resolveInstalledApp("files", installed))
        assertEquals("com.example.notes", resolveInstalledApp("com.example.notes", installed))
        assertNull(resolveInstalledApp("com.example.missing", installed))
        assertNull(resolveInstalledApp("camera", installed))
        assertNull(resolveInstalledApp("Notes", installed))
        assertNull(resolveInstalledApp("", installed))
    }

    @Test
    fun parsesPackagePathsThatContainEqualsSigns() {
        val out = """
            Warning: something
            package:/data/app/~~abc==/com.example.shop-xyz==/base.apk=com.example.shop
            package:/data/app/~~foo==/com.example.notes-bar==/base.apk=com.example.notes
        """.trimIndent()
        assertEquals(
            listOf(
                "com.example.shop" to "/data/app/~~abc==/com.example.shop-xyz==/base.apk",
                "com.example.notes" to "/data/app/~~foo==/com.example.notes-bar==/base.apk",
            ),
            parsePackagePathLines(out),
        )
    }

    @Test
    fun matchesInstalledAppsByChineseOrEnglishLabels() {
        val catalog = listOf(
            InstalledAppLabels("com.tencent.mm", listOf("微信", "WeChat")),
            InstalledAppLabels("com.example.wechathelper", listOf("WeChat Helper")),
            InstalledAppLabels("com.example.onlyzh", listOf("测试购物")),
        )
        assertEquals("com.tencent.mm", matchInstalledAppLabel("微信", catalog))
        assertEquals("com.tencent.mm", matchInstalledAppLabel("WeChat", catalog))
        assertEquals("com.tencent.mm", matchInstalledAppLabel(" we chat ", catalog))
        assertEquals("com.example.onlyzh", matchInstalledAppLabel("测试购物", catalog))
        assertNull(matchInstalledAppLabel("不存在", catalog))
        assertNull(matchInstalledAppLabel("", catalog))
    }

    @Test
    fun resolvesCommonChineseAndEnglishThirdPartyAliases() {
        val installed = setOf(
            "com.tencent.mm",
            "com.taobao.taobao",
            "com.eg.android.AlipayGphone",
            "com.ss.android.ugc.aweme",
            "com.xingin.xhs",
            "tv.danmaku.bili",
        )
        assertEquals("com.tencent.mm", resolveInstalledApp("微信", installed))
        assertEquals("com.tencent.mm", resolveInstalledApp("WeChat", installed))
        assertEquals("com.taobao.taobao", resolveInstalledApp("淘宝", installed))
        assertEquals("com.eg.android.AlipayGphone", resolveInstalledApp("Alipay", installed))
        assertEquals("com.ss.android.ugc.aweme", resolveInstalledApp("抖音", installed))
        assertEquals("com.xingin.xhs", resolveInstalledApp("RedNote", installed))
        assertEquals("tv.danmaku.bili", resolveInstalledApp("B 站", installed))
        assertNull(resolveInstalledApp("淘宝", setOf("com.example.other")))
    }

    @Test
    fun mapsSupportedKeysAndRejectsOthers() {
        assertEquals(4, keyCodeFor("back"))
        assertEquals(4, keyCodeFor(" 返回 "))
        assertEquals(3, keyCodeFor("HOME"))
        assertEquals(187, keyCodeFor("recents"))
        assertEquals(66, keyCodeFor("enter"))
        assertEquals(67, keyCodeFor("delete"))
        assertEquals(224, keyCodeFor("wake"))
        assertEquals(223, keyCodeFor("sleep"))
        assertEquals(24, keyCodeFor("volume_up"))
        assertEquals(25, keyCodeFor("volume_down"))
        assertEquals(164, keyCodeFor("volume_mute"))
        assertEquals(85, keyCodeFor("media_play_pause"))
        assertEquals(87, keyCodeFor("media_next"))
        assertEquals(88, keyCodeFor("media_previous"))
        assertNull(keyCodeFor("power"))
        assertNull(keyCodeFor(""))
    }

    @Test
    fun mapsCommonSettingsSectionsInChineseAndEnglish() {
        assertEquals("android.settings.WIFI_SETTINGS", settingsActionFor("Wi-Fi"))
        assertEquals("android.settings.WIFI_SETTINGS", settingsActionFor("无线网络设置"))
        assertEquals("android.settings.WIFI_SETTINGS", settingsActionFor("WLAN settings"))
        assertEquals("android.settings.BLUETOOTH_SETTINGS", settingsActionFor("蓝牙"))
        assertEquals("android.settings.SOUND_SETTINGS", settingsActionFor("Sound settings"))
        assertEquals("android.settings.DISPLAY_SETTINGS", settingsActionFor("显示和亮度"))
        assertEquals("android.settings.SETTINGS", settingsActionFor("系统设置"))
        assertEquals("android.settings.APPLICATION_SETTINGS", settingsActionFor("应用管理"))
        assertEquals("android.settings.APPLICATION_SETTINGS", settingsActionFor("Apps settings"))
        assertEquals("android.settings.APPLICATION_DEVELOPMENT_SETTINGS", settingsActionFor("开发者选项"))
        assertEquals("android.settings.DATE_SETTINGS", settingsActionFor("Date & time"))
        assertEquals("android.settings.SETTINGS", settingsActionFor(""))
        assertNull(settingsActionFor("totally unknown section"))
    }

    @Test
    fun protectsCriticalGuestComponentsFromForceStop() {
        assertTrue(isProtectedGuestPackage("com.android.systemui"))
        assertTrue(isProtectedGuestPackage("com.android.launcher3"))
        assertTrue(isProtectedGuestPackage("com.android.providers.media"))
        assertTrue(isProtectedGuestPackage("com.android.phone"))
        assertTrue(isProtectedGuestPackage("com.android.permissioncontroller"))
        assertFalse(isProtectedGuestPackage("com.android.settings"))
        assertFalse(isProtectedGuestPackage("org.nestbox.test.hello"))
        assertFalse(isProtectedGuestPackage("com.tencent.mm"))
    }

    @Test
    fun buildsDirectionalSwipePointsWithinTheScreen() {
        val up = swipePoints("up", 720, 1280)!!
        assertEquals(720 / 2, up[0])
        assertEquals(up[0], up[2])
        assertTrue(up[1] > up[3])
        val down = swipePoints("down", 720, 1280)!!
        assertTrue(down[1] < down[3])
        val left = swipePoints("left", 720, 1280)!!
        assertEquals(640, left[1])
        assertEquals(left[1], left[3])
        assertTrue(left[0] > left[2])
        val right = swipePoints("right", 720, 1280)!!
        assertTrue(right[0] < right[2])
        for (points in listOf(up, down, left, right)) {
            assertTrue(points[0] in 0..719 && points[2] in 0..719)
            assertTrue(points[1] in 0..1279 && points[3] in 0..1279)
        }
        assertNull(swipePoints("diagonal", 720, 1280))
    }

    @Test
    fun toolDefinitionsAreValidOpenApiJsonWithUniqueNames() {
        val names = HashSet<String>()
        for (spec in PHONE_TOOL_JSONS) {
            val json = JSONObject(spec)
            val name = json.getString("name")
            assertTrue("duplicate tool $name", names.add(name))
            assertTrue(json.optString("description").isNotBlank())
            assertEquals("object", json.optJSONObject("parameters")?.optString("type"))
        }
        assertEquals(
            setOf(
                "open_app",
                "close_app",
                "read_screen",
                "tap_text",
                "tap",
                "swipe",
                "input_text",
                "press",
                "open_settings",
            ),
            names,
        )
        assertTrue(
            JSONObject(TAP_TEXT_TOOL_JSON)
                .getJSONObject("parameters")
                .getJSONObject("properties")
                .has("long_press"),
        )
        assertTrue(
            JSONObject(CLOSE_APP_TOOL_JSON)
                .getJSONObject("parameters")
                .getJSONObject("properties")
                .has("app"),
        )
        assertTrue(
            JSONObject(READ_SCREEN_TOOL_JSON)
                .getJSONObject("parameters")
                .getJSONObject("properties")
                .has("visual"),
        )
    }

    @Test
    fun compactLabelCollapsesWhitespaceAndCapsLength() {
        assertEquals("a b", compactLabel("  a\n\tb  "))
        assertEquals(80, compactLabel("x".repeat(200)).length)
        val json = phoneJson(false, "找不到", { put("visible", "WLAN") })
        val parsed = JSONObject(json)
        assertEquals(false, parsed.getBoolean("ok"))
        assertEquals("找不到", parsed.getString("error"))
        assertEquals("WLAN", parsed.getString("visible"))
    }

    @Test
    fun physicalDisplaySizeReplacesNarrowDialogWindowBounds() {
        val dialogXml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <hierarchy rotation="0">
              <node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.android.documentsui" content-desc="" clickable="false" enabled="true" focused="false" bounds="[28,680][1052,1216]">
                <node index="0" text="Cancel" resource-id="android:id/button2" class="android.widget.Button" package="com.android.documentsui" content-desc="" clickable="true" enabled="true" focused="false" bounds="[420,1060][660,1150]" />
              </node>
            </hierarchy>
        """.trimIndent()
        val parsed = parseUiScreen(dialogXml)!!
        assertEquals(1024, parsed.width)
        assertEquals(536, parsed.height)
        val fixed = screenWithPhysicalDisplaySize(parsed, 1080, 1920)
        assertEquals(1080, fixed.width)
        assertEquals(1920, fixed.height)
        assertEquals(parsed.nodes, fixed.nodes)
        val button = fixed.nodes.single { it.text == "Cancel" }
        assertEquals(540, button.centerX)
        assertEquals(1105, button.centerY)

        assertEquals(1080 to 1920, orientedScreenSize(1080, 1920, 0))
        assertEquals(1920 to 1080, orientedScreenSize(1080, 1920, 1))
        assertEquals(1080 to 1920, orientedScreenSize(1080, 1920, 2))
        assertEquals(1920 to 1080, orientedScreenSize(1080, 1920, 3))
    }

    private fun node(
        text: String = "",
        desc: String = "",
        clickable: Boolean = false,
        enabled: Boolean = true,
        top: Int = 0,
    ) = UiNode(
        text = text,
        contentDesc = desc,
        packageName = "com.android.settings",
        className = "android.widget.TextView",
        resourceId = "",
        clickable = clickable,
        focused = false,
        editable = false,
        enabled = enabled,
        left = 100,
        top = top,
        right = 620,
        bottom = top + 120,
    )

    private fun screenOf(vararg nodes: UiNode) = UiScreen(
        packageName = "com.example.shop",
        width = 720,
        height = 1280,
        nodes = nodes.toList(),
    )
}
