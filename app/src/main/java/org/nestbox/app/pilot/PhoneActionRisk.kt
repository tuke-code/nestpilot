// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import java.util.Locale

/**
 * Best-effort detection of taps that can place an order, pay, transfer money
 * or subscribe. This is deliberately conservative: a false positive costs one
 * confirmation, while a missing gate can cost money. It cannot understand
 * custom-drawn buttons with no text/description; raw coordinate taps on a
 * page that looks like checkout are gated as a fallback.
 */
private val PAYMENT_ACTION_TERMS = listOf(
    "支付", "付款", "购买", "下单", "提交订单", "确认订单", "立即购买", "立即支付",
    "去支付", "结算", "去结算", "收银台", "买单", "结账", "充值", "提现",
    "转账", "打款", "汇款", "发送红包", "发红包", "打赏", "众筹", "认购",
    "缴纳", "缴费",
    "pay now", "pay", "payment", "purchase", "buy now", "buy", "checkout",
    "check out", "place order", "submit order", "confirm order",
    "complete purchase", "complete payment", "subscribe", "donate",
    "transfer", "send money", "top up", "add funds",
)

private val PAYMENT_NAVIGATION_HINTS = listOf(
    "设置", "管理", "方式", "记录", "历史", "帮助", "说明", "教程", "限额",
    "账单", "详情", "列表", "我的", "客服", "协议", "条款", "规则", "政策",
    "settings", "setting", "manage", "management", "method", "methods",
    "option", "options", "history", "help", "info", "information",
    "details", "detail", "list", "policy", "terms", "limit", "limits",
    "statement", "support",
)

private val PAYMENT_PAGE_TERMS = listOf(
    "应付", "实付", "合计", "总计", "订单金额", "订单总额", "支付方式",
    "付款方式", "收银台", "确认订单", "提交订单", "去结算", "立即支付",
    "立即购买", "确认支付", "商品金额", "购物车", "收货地址",
    "order total", "total due", "amount due", "amount payable", "subtotal",
    "payment method", "payment methods", "pay with", "checkout",
    "order summary", "place order", "submit order", "confirm order",
    "review order", "your cart", "items in cart", "shipping", "discount",
    "price",
)

private val CONFIRM_ACTION_TERMS = listOf(
    "确认", "确定", "继续", "下一步", "提交", "完成", "同意",
    "confirm", "continue", "next", "submit", "done", "complete",
    "proceed", "ok", "agree", "yes",
)

private val MONEY_AMOUNT = Regex("""[¥￥$€£]\s*\d|\d+(?:\.\d{1,2})?\s*(元|CNY|USD|RMB|人民币|美元)""")

internal enum class PhoneRiskKind(val code: String) {
    PAYMENT("payment"),
    DELETE("delete"),
    MESSAGE("message"),
    CALL("call"),
    ACCOUNT("account"),
    PERMISSION("permission"),
    SECURITY("security"),
}

/** A detected risk; [label] is the risky button label, null for a page-level fallback. */
internal data class PhoneActionRisk(
    val kind: PhoneRiskKind,
    val label: String? = null,
    val pageOnly: Boolean = false,
)

private val DELETE_ACTION_TERMS = listOf(
    "删除", "清空", "清除所有", "清除数据", "卸载", "恢复出厂", "格式化", "抹掉",
    "重置", "撤销此设备", "移除账号", "移除设备", "注销账号", "注销账户",
    "delete", "erase", "wipe", "uninstall", "clear all", "clear data", "factory reset",
    "reset", "remove account", "remove device", "deactivate account",
)

private val MESSAGE_ACTION_TERMS = listOf(
    "发送", "发布", "发表", "发帖", "提交评价", "发表评论", "写评论", "回复", "分享", "转发", "群发",
    "send", "post", "publish", "reply", "share", "forward",
)

private val CALL_ACTION_TERMS = listOf(
    "拨打", "呼叫", "拨号", "打电话", "语音通话", "视频通话",
    "call", "dial", "voice call", "video call",
)

private val ACCOUNT_ACTION_TERMS = listOf(
    "登录", "注册", "退出登录", "退出账号", "切换账号", "绑定账号", "绑定", "解绑",
    "sign in", "sign up", "sign out", "log in", "log out", "login", "logout",
    "register", "create account", "switch account", "bind", "unbind", "authorize",
)

private val PERMISSION_ACTION_TERMS = listOf(
    "允许", "授权", "授予", "始终允许", "仅在使用中允许", "同意并继续",
    "allow", "grant", "permit", "authorize access",
)

private val SECURITY_ACTION_TERMS = listOf(
    "修改密码", "重置密码", "更改密码", "设置密码", "输入新密码", "关闭密码", "开启密码",
    "两步验证", "双重验证", "应用锁", "指纹支付", "面容支付", "免密支付", "开启查找手机",
    "关闭查找手机", "恢复出厂设置", "开发者选项", "USB 调试", "usb debugging",
    "change password", "reset password", "set password", "new password", "two-factor",
    "2fa", "app lock", "biometric", "find my device", "developer options", "usb debugging",
)

private val DELETE_PAGE_TERMS = listOf(
    "确认删除", "删除后无法恢复", "删除后不可恢复", "此操作无法撤销", "清除所有数据",
    "清空数据", "恢复出厂设置", "卸载应用", "撤销此设备", "delete this",
    "are you sure you want to delete", "erase all", "wipe all", "clear all data",
    "factory reset", "uninstall", "this action cannot be undone", "cannot be undone",
)

private val MESSAGE_PAGE_TERMS = listOf(
    "收件人", "发送给", "新消息", "新邮件", "消息内容", "发表评论", "写评论", "发布动态",
    "分享到", "recipient", "new message", "new email", "message to", "compose",
    "write a comment", "post to", "share to",
)

private val CALL_PAGE_TERMS = listOf(
    "拨号键盘", "拨打电话", "语音通话", "视频通话", "dial", "voice call", "video call",
    "call phone",
)

private val ACCOUNT_PAGE_TERMS = listOf(
    "登录账号", "注册账号", "创建账号", "退出登录", "授权登录", "绑定账号",
    "login", "log in", "sign in", "sign up", "create account", "link account",
)

private val PERMISSION_PAGE_TERMS = listOf(
    "权限请求", "允许访问", "允许以下权限", "应用权限", "permission request",
    "allow access", "grant permission", "this app can access",
)

private val SECURITY_PAGE_TERMS = listOf(
    "修改密码", "重置密码", "更改密码", "输入新密码", "确认新密码", "两步验证",
    "应用锁", "指纹支付", "面容支付", "免密支付", "change password", "reset password",
    "new password", "two-factor authentication", "app lock",
)

private val PAGE_RISKS = listOf(
    PhoneRiskKind.DELETE to DELETE_PAGE_TERMS,
    PhoneRiskKind.SECURITY to SECURITY_PAGE_TERMS,
    PhoneRiskKind.PERMISSION to PERMISSION_PAGE_TERMS,
    PhoneRiskKind.CALL to CALL_PAGE_TERMS,
    PhoneRiskKind.MESSAGE to MESSAGE_PAGE_TERMS,
    PhoneRiskKind.ACCOUNT to ACCOUNT_PAGE_TERMS,
)

private fun normalizedLabel(raw: String): String = singleLine(raw).lowercase(Locale.ROOT)

private fun screenText(screen: UiScreen): String = buildString {
    for (node in screen.nodes) {
        append(node.text).append(' ').append(node.contentDesc).append(' ')
    }
}.lowercase(Locale.ROOT)

private fun containsTerm(label: String, terms: List<String>): Boolean =
    terms.any { label.contains(it) }

/** True for an explicit pay/buy/order/transfer/subscribe button label. */
internal fun isPaymentActionLabel(label: String): Boolean {
    val value = normalizedLabel(label)
    if (value.isEmpty()) return false
    if (containsTerm(value, PAYMENT_NAVIGATION_HINTS)) return false
    return containsTerm(value, PAYMENT_ACTION_TERMS)
}

/**
 * True when a screen shows prices, order totals, a checkout summary or a
 * payment method. Used together with a confirm-like button label for text
 * taps, and for any raw coordinate tap on the page.
 */
internal fun isPaymentPage(screen: UiScreen): Boolean {
    if (screen.nodes.isEmpty()) return false
    val page = screenText(screen)
    return containsTerm(page, PAYMENT_PAGE_TERMS) || MONEY_AMOUNT.containsMatchIn(page)
}

internal fun isConfirmActionLabel(label: String): Boolean {
    val value = normalizedLabel(label)
    if (value.isEmpty()) return false
    return containsTerm(value, CONFIRM_ACTION_TERMS)
}

private fun directRisk(label: String): PhoneRiskKind? {
    val value = normalizedLabel(label)
    if (value.isEmpty()) return null
    if (isPaymentActionLabel(label)) return PhoneRiskKind.PAYMENT
    if (containsTerm(value, DELETE_ACTION_TERMS)) return PhoneRiskKind.DELETE
    if (containsTerm(value, SECURITY_ACTION_TERMS)) return PhoneRiskKind.SECURITY
    if (containsTerm(value, PERMISSION_ACTION_TERMS)) return PhoneRiskKind.PERMISSION
    if (containsTerm(value, CALL_ACTION_TERMS)) return PhoneRiskKind.CALL
    if (containsTerm(value, MESSAGE_ACTION_TERMS)) return PhoneRiskKind.MESSAGE
    if (containsTerm(value, ACCOUNT_ACTION_TERMS)) return PhoneRiskKind.ACCOUNT
    return null
}

private fun looksLikeConfirmOrApply(label: String): Boolean {
    if (isConfirmActionLabel(label)) return true
    return normalizedLabel(label) in setOf("保存", "save", "应用", "apply")
}

private fun pageRisk(screen: UiScreen): PhoneRiskKind? {
    if (isPaymentPage(screen)) return PhoneRiskKind.PAYMENT
    val page = screenText(screen)
    return PAGE_RISKS.firstOrNull { (_, terms) -> containsTerm(page, terms) }?.first
}

/** Classifies a text tap, including confirm/save buttons on a sensitive page. */
internal fun assessTapRisk(label: String, screen: UiScreen): PhoneActionRisk? {
    if (normalizedLabel(label).isEmpty()) return null
    directRisk(label)?.let { return PhoneActionRisk(it, label = label) }
    if (looksLikeConfirmOrApply(label)) {
        pageRisk(screen)?.let { return PhoneActionRisk(it, label = label, pageOnly = true) }
    }
    return null
}

/**
 * Raw coordinate taps carry no semantic label. Gate taps landing on a risky
 * label, and every tap on a page that looks sensitive as a fallback.
 */
internal fun assessRawTapRisk(screen: UiScreen, x: Int, y: Int): PhoneActionRisk? {
    if (x !in 0 until screen.width || y !in 0 until screen.height) return null
    val underPoint = screen.nodes
        .filter { it.enabled && x in it.left until it.right && y in it.top until it.bottom }
        .sortedBy { it.width.toLong() * it.height.toLong() }
    for (node in underPoint) {
        val label = node.label
        if (label.isEmpty()) continue
        directRisk(label)?.let { return PhoneActionRisk(it, label = label) }
    }
    val risk = pageRisk(screen) ?: return null
    return PhoneActionRisk(risk, pageOnly = true)
}

/** Detects a sensitive page for the Enter key. */
internal fun assessPageRisk(screen: UiScreen): PhoneActionRisk? =
    pageRisk(screen)?.let { PhoneActionRisk(it, pageOnly = true) }

/** Legacy payment-plus-general wrappers retained for callers/tests. */
internal fun tapRiskReason(label: String, screen: UiScreen): String? =
    assessTapRisk(label, screen)?.let { riskReason(it, raw = false) }

internal fun rawTapRiskReason(screen: UiScreen, x: Int, y: Int): String? =
    assessRawTapRisk(screen, x, y)?.let { riskReason(it, raw = true) }

private fun riskReason(risk: PhoneActionRisk, raw: Boolean): String = when (risk.kind) {
    PhoneRiskKind.PAYMENT -> when {
        risk.label == null -> "当前页面看起来包含付款或订单信息"
        raw -> "点击位置落在「${compactLabel(risk.label)}」附近，这个按钮可能触发付款、购买或下单"
        risk.pageOnly -> "当前页面看起来包含付款或订单信息，这个按钮可能提交订单或付款"
        else -> "这个按钮可能触发付款、购买或下单"
    }
    PhoneRiskKind.DELETE -> "这个操作可能删除数据或内容，且可能无法恢复"
    PhoneRiskKind.MESSAGE -> "这个操作可能发送消息、邮件或公开发布内容"
    PhoneRiskKind.CALL -> "这个操作可能拨打真实电话或产生通话费用"
    PhoneRiskKind.ACCOUNT -> "这个操作可能登录、注册或变更账号"
    PhoneRiskKind.PERMISSION -> "这个操作可能授予权限或修改隐私设置"
    PhoneRiskKind.SECURITY -> "这个操作可能修改密码或安全设置"
}

/**
 * User-facing confirmation text for a risk. Payment wording stays unchanged;
 * other categories use one localized warning plus a category tag in the dialog.
 */
internal fun riskConfirmationMessage(
    risk: PhoneActionRisk,
    app: String,
    label: String? = null,
    x: Int? = null,
    y: Int? = null,
    enter: Boolean = false,
): String {
    val shownLabel = label?.let { compactLabel(it) }.orEmpty()
    if (risk.kind == PhoneRiskKind.PAYMENT) {
        val reason = riskReason(risk, raw = x != null && y != null)
        return when {
            enter -> "AI 想在虚拟手机（$app）的付款或订单页面按下回车键。\n这可能提交订单或付款；只有点「确认执行」后才会按下；取消不会执行。"
            x != null && y != null && shownLabel.isNotEmpty() ->
                "AI 想在虚拟手机（$app）上点击屏幕坐标 ($x, $y)。点击位置落在「$shownLabel」附近，这个按钮可能触发付款、购买或下单。\n" +
                    "这可能会产生真实订单、扣款或资金变动。只有点「确认执行」后才会点击；取消不会执行。"
            x != null && y != null ->
                "AI 想在虚拟手机（$app）上点击屏幕坐标 ($x, $y)。当前页面看起来包含付款或订单信息。\n" +
                    "这可能会产生真实订单、扣款或资金变动。只有点「确认执行」后才会点击；取消不会执行。"
            risk.pageOnly ->
                "AI 想在虚拟手机（$app）上点击「$shownLabel」。$reason。\n" +
                    "这可能会产生真实订单、扣款或资金变动。只有点「确认执行」后才会点击；取消不会执行。"
            else ->
                "AI 想在虚拟手机（$app）上点击「$shownLabel」。$reason。\n" +
                    "这可能会产生真实订单、扣款或资金变动。只有点「确认执行」后才会点击；取消不会执行。"
        }
    }
    val pageWarning = "当前页面可能包含删除、发送、拨号、账号或权限等敏感操作，且可能无法撤销。"
    return when {
        enter ->
            "AI 想在虚拟手机（$app）上按下回车键。$pageWarning\n只有点「确认执行」后才会继续；取消不会执行。"
        x != null && y != null && shownLabel.isNotEmpty() ->
            "AI 想在虚拟手机（$app）的屏幕坐标 ($x, $y) 执行点击（附近是「$shownLabel」）。" +
                "这个操作可能有真实副作用，且可能无法撤销。\n只有点「确认执行」后才会继续；取消不会执行。"
        x != null && y != null ->
            "AI 想在虚拟手机（$app）的屏幕坐标 ($x, $y) 执行点击。$pageWarning\n只有点「确认执行」后才会继续；取消不会执行。"
        else ->
            "AI 想在虚拟手机（$app）上点击「$shownLabel」。这个操作可能有真实副作用，且可能无法撤销。" +
                "\n只有点「确认执行」后才会继续；取消不会执行。"
    }
}
