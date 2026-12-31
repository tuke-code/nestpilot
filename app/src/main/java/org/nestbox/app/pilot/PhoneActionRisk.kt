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

/** Returns why a text tap needs confirmation, or null if it looks harmless. */
internal fun tapRiskReason(label: String, screen: UiScreen): String? {
    if (isPaymentActionLabel(label)) return "这个按钮可能触发付款、购买或下单"
    if (isPaymentPage(screen) && isConfirmActionLabel(label)) {
        return "当前页面看起来包含付款或订单信息，这个按钮可能提交订单或付款"
    }
    return null
}

/**
 * Raw coordinate taps carry no semantic label. Gate every tap on a page that
 * looks like checkout, and also gate any tap that lands on a pay/buy label.
 */
internal fun rawTapRiskReason(screen: UiScreen, x: Int, y: Int): String? {
    if (x !in 0 until screen.width || y !in 0 until screen.height) return null
    val underPoint = screen.nodes
        .filter { it.enabled && x in it.left until it.right && y in it.top until it.bottom }
        .sortedBy { it.width.toLong() * it.height.toLong() }
    for (node in underPoint) {
        val label = node.label
        if (label.isNotEmpty() && isPaymentActionLabel(label)) {
            return "点击位置落在「${compactLabel(label)}」附近，这个按钮可能触发付款、购买或下单"
        }
    }
    if (isPaymentPage(screen)) return "当前页面看起来包含付款或订单信息"
    return null
}
