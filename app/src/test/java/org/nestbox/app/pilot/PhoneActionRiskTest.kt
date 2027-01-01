// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneActionRiskTest {
    @Test
    fun classifiesDestructiveMessagingCallingAccountAndPermissionActions() {
        val empty = screenOf()
        assertEquals(PhoneRiskKind.PAYMENT, assessTapRisk("立即支付", empty)?.kind)
        assertEquals(PhoneRiskKind.DELETE, assessTapRisk("删除聊天记录", empty)?.kind)
        assertEquals(PhoneRiskKind.DELETE, assessTapRisk("卸载", empty)?.kind)
        assertEquals(PhoneRiskKind.MESSAGE, assessTapRisk("发送", empty)?.kind)
        assertEquals(PhoneRiskKind.MESSAGE, assessTapRisk("Publish", empty)?.kind)
        assertEquals(PhoneRiskKind.CALL, assessTapRisk("拨打", empty)?.kind)
        assertEquals(PhoneRiskKind.CALL, assessTapRisk("Call", empty)?.kind)
        assertEquals(PhoneRiskKind.ACCOUNT, assessTapRisk("登录", empty)?.kind)
        assertEquals(PhoneRiskKind.ACCOUNT, assessTapRisk("Sign in", empty)?.kind)
        assertEquals(PhoneRiskKind.PERMISSION, assessTapRisk("允许", empty)?.kind)
        assertEquals(PhoneRiskKind.PERMISSION, assessTapRisk("Allow", empty)?.kind)
        assertEquals(PhoneRiskKind.SECURITY, assessTapRisk("修改密码", empty)?.kind)

        assertNull(assessTapRisk("Settings", empty))
        assertNull(assessTapRisk("搜索", empty))
        assertNull(assessTapRisk("返回", empty))
        assertNull(assessTapRisk("Save", empty))
    }

    @Test
    fun confirmOrSaveButtonsOnSensitivePagesInheritTheRisk() {
        val delete = screenOf(
            node("确认删除", top = 100),
            node("删除后无法恢复", top = 220),
        )
        assertEquals(PhoneRiskKind.DELETE, assessTapRisk("继续", delete)?.kind)

        val compose = screenOf(
            node("收件人：Alice", top = 100),
            node("写评论", top = 220),
        )
        assertEquals(PhoneRiskKind.MESSAGE, assessTapRisk("提交", compose)?.kind)

        val permission = screenOf(node("允许以下权限", top = 100))
        assertEquals(PhoneRiskKind.PERMISSION, assessTapRisk("继续", permission)?.kind)

        val security = screenOf(node("输入新密码", top = 100))
        assertEquals(PhoneRiskKind.SECURITY, assessTapRisk("保存", security)?.kind)

        val safe = screenOf(node("搜索设置", top = 100))
        assertNull(assessTapRisk("继续", safe))
        assertNull(assessTapRisk("保存", safe))
    }

    @Test
    fun rawTapsAreCheckedAgainstTheUnderlyingButtonAndFallbackPage() {
        val deleteButton = screenOf(node("删除", desc = "删除应用", top = 300))
        assertEquals(PhoneRiskKind.DELETE, assessRawTapRisk(deleteButton, 200, 320)?.kind)

        val page = screenOf(node("恢复出厂设置", top = 100))
        val pageRisk = assessRawTapRisk(page, 650, 900)
        assertEquals(PhoneRiskKind.DELETE, pageRisk?.kind)
        assertTrue(pageRisk?.label == null)
        assertNull(assessRawTapRisk(page, -1, 100))

        val safe = screenOf(node("Settings", top = 100))
        assertNull(assessRawTapRisk(safe, 200, 200))
    }

    @Test
    fun enterOnASensitivePageYieldsARisk() {
        assertEquals(
            PhoneRiskKind.PAYMENT,
            assessPageRisk(screenOf(node("合计 ¥99.00", top = 100)))?.kind,
        )
        assertEquals(
            PhoneRiskKind.DELETE,
            assessPageRisk(screenOf(node("删除后无法恢复", top = 100)))?.kind,
        )
        assertNull(assessPageRisk(screenOf(node("搜索设置", top = 100))))
    }

    @Test
    fun genericRiskPromptIsTranslatedWhilePaymentKeepsItsSpecificWarning() {
        val delete = assessTapRisk("删除", screenOf())!!
        val deleteMessage = riskConfirmationMessage(delete, "com.example.app", label = "删除")
        assertTrue(deleteMessage.contains("点击「删除」"))
        assertTrue(deleteMessage.contains("只有点「确认执行」后才会继续"))
        val translated = PilotEnglishCopy.translate(deleteMessage)
        assertTrue(translated.contains("tap “删除”"))
        assertTrue(translated.contains("real side effects"))
        assertTrue(translated.contains("choose “Confirm”"))

        val payment = assessTapRisk("立即购买", screenOf())!!
        val payMessage = riskConfirmationMessage(payment, "com.example.shop", label = "立即购买")
        assertTrue(payMessage.contains("真实订单"))
        assertTrue(PilotEnglishCopy.translate(payMessage).contains("create a real order"))

        val raw = assessRawTapRisk(screenOf(node("删除", top = 300)), 200, 320)!!
        val rawMessage = riskConfirmationMessage(raw, "com.example.app", label = raw.label, x = 200, y = 320)
        val rawTranslated = PilotEnglishCopy.translate(rawMessage)
        assertTrue(rawTranslated.contains("screen coordinates (200, 320)"))
        assertTrue(rawTranslated.contains("near “删除”"))
    }

    @Test
    fun legacyWrappersExposeGeneralRiskReasons() {
        assertTrue(tapRiskReason("卸载应用", screenOf()).orEmpty().contains("删除"))
        assertTrue(rawTapRiskReason(screenOf(node("Send", top = 100)), 200, 150).orEmpty().contains("发送"))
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
