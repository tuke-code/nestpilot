// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English copy layer: static labels and interpolated UI strings. */
class PilotEnglishCopyTest {
    @Test
    fun translatesBrandLanguageAndChoiceLabels() {
        assertEquals("Jiqiao", PilotEnglishCopy.translate("机巧"))
        assertEquals("Language", PilotEnglishCopy.translate("语言"))
        assertEquals("Models", PilotEnglishCopy.translate("模型"))
        assertEquals("Model", PilotEnglishCopy.translate("使用的模型"))
        assertEquals("Menu and more", PilotEnglishCopy.translate("菜单与更多页面"))
        assertEquals("Local models", PilotEnglishCopy.translate("本地模型"))
        assertEquals(
            "Follow system · 简体中文 · English",
            PilotEnglishCopy.translate("跟随系统 · 简体中文 · English"),
        )
        assertEquals("Copied to clipboard", PilotEnglishCopy.translate("已复制到剪贴板"))
        assertEquals("Close dialog", PilotEnglishCopy.translate("关闭弹窗"))
        assertEquals("Off", PilotEnglishCopy.translate("关闭"))
        assertEquals("Choose a virtual phone", PilotEnglishCopy.translate("选择虚拟手机"))
        assertEquals(
            "Up to 3 at once · 1 running · ROMs: 1",
            PilotEnglishCopy.translate("最多同时运行 3 台 · 1 台运行中 · 1 个 ROM"),
        )
        assertEquals(
            "Operating the virtual phone: opening “com.luna.music”",
            PilotEnglishCopy.translate("正在操作虚拟手机：打开「com.luna.music」"),
        )
        assertEquals(
            "Operating the virtual phone: tapping “搜索”",
            PilotEnglishCopy.translate("正在操作虚拟手机：点击「搜索」"),
        )
        assertEquals(
            "Operating the virtual phone: typing",
            PilotEnglishCopy.translate("正在操作虚拟手机：输入文字"),
        )
        assertEquals(
            "Reading the virtual phone screen",
            PilotEnglishCopy.translate("正在读取虚拟手机界面"),
        )
    }

    @Test
    fun translatesDynamicProgressAndActionMessages() {
        assertEquals(
            "Up to 3 virtual phones can run at once. Stop one first.",
            PilotEnglishCopy.translate("最多同时运行 3 台虚拟手机，请先停止一台"),
        )
        assertEquals("Deleted OpenAI", PilotEnglishCopy.translate("已删除 OpenAI"))
        assertEquals("Test run Gemma 4", PilotEnglishCopy.translate("试运行 Gemma 4"))
        assertEquals("Step 2 of 5", PilotEnglishCopy.translate("第 2 / 5 步"))
        assertEquals("Action 4", PilotEnglishCopy.translate("第 4 个动作"))
        assertEquals("Preparing · 6 steps", PilotEnglishCopy.translate("准备中 · 共 6 步"))
        assertEquals(
            "Selected Android 13 · Running",
            PilotEnglishCopy.translate("已选择 Android 13 · 运行中"),
        )
        assertEquals(
            "Starting Pixel 8 automatically…",
            PilotEnglishCopy.translate("正在自动启动 Pixel 8…"),
        )
        assertEquals("Android 13 · Step 2 of 5", PilotEnglishCopy.translate("Android 13 · 第 2 / 5 步"))
    }

    @Test
    fun translatesRecoveredConversationAndTaskMessages() {
        assertEquals(
            "The app restarted and the previous reply was interrupted. Please send it again.",
            PilotEnglishCopy.translate(INTERRUPTED_REPLY_NOTICE),
        )
        assertEquals(
            "The app restarted and the task was interrupted. Send “Continue” to resume from step 3.",
            PilotEnglishCopy.translate(interruptedTaskNotice(3)),
        )
        assertEquals(
            "Couldn't save this conversation. Check available storage.",
            PilotEnglishCopy.translate(CHAT_SAVE_FAILED_NOTICE),
        )
    }

    @Test
    fun translatesConversationManagementCopy() {
        assertEquals("Conversation deleted", PilotEnglishCopy.translate("已删除对话"))
        assertEquals("All conversations cleared", PilotEnglishCopy.translate("已清空全部对话"))
        assertEquals("Conversations exported", PilotEnglishCopy.translate("已导出全部对话"))
        assertEquals("Delete this conversation?", PilotEnglishCopy.translate("删除这段对话？"))
        assertEquals("Clear all conversations?", PilotEnglishCopy.translate("清空全部对话？"))
        assertEquals("Clear all", PilotEnglishCopy.translate("清空全部"))
        assertEquals("Export all conversations", PilotEnglishCopy.translate("导出全部对话"))
        assertEquals("Clear all conversations", PilotEnglishCopy.translate("清空全部对话"))
        assertEquals(
            "Exported as Markdown text; image files are not included.",
            PilotEnglishCopy.translate("导出为 Markdown 文本，图片文件不包含在导出中。"),
        )
        assertEquals(
            "Delete conversation: My tasks",
            PilotEnglishCopy.translate("删除对话：My tasks"),
        )
    }

    @Test
    fun translatesTaskResilienceActionLogAndRiskTags() {
        assertEquals("Task paused", PilotEnglishCopy.translate("任务已暂停"))
        assertEquals("Continue task", PilotEnglishCopy.translate("继续执行"))
        assertEquals("Stop generating", PilotEnglishCopy.translate("停止生成"))
        assertEquals("Retrying automatically…", PilotEnglishCopy.translate("正在自动重试…"))
        assertEquals("Phone action log", PilotEnglishCopy.translate("手机操作记录"))
        assertEquals("Action log", PilotEnglishCopy.translate("操作记录"))
        assertEquals("Completed actions: 2", PilotEnglishCopy.translate("已完成 2 个操作"))
        assertEquals("3 actions", PilotEnglishCopy.translate("共 3 个动作"))
        assertEquals("No screen change", PilotEnglishCopy.translate("界面无变化"))
        assertEquals(
            "部分内容\n\n(Generation stopped)",
            PilotEnglishCopy.translate("部分内容\n\n（已停止生成）"),
        )
        assertEquals(
            "The model returned no text after one automatic retry, so the task is paused. Tap “Continue task” below.",
            PilotEnglishCopy.translate("模型没有返回文本，已自动重试一次，任务已暂停。可以点击下方“继续执行”。"),
        )
        assertEquals("Payment or order", PilotEnglishCopy.translate("涉及付款或订单"))
        assertEquals("May delete data", PilotEnglishCopy.translate("可能删除数据"))
        assertEquals("May send content", PilotEnglishCopy.translate("可能发送内容"))
        assertEquals("May place a call", PilotEnglishCopy.translate("可能拨打电话"))
        assertEquals("May grant access", PilotEnglishCopy.translate("可能授权权限"))
        assertEquals("May change security settings", PilotEnglishCopy.translate("可能修改安全设置"))
        assertEquals(
            "Not recorded (no streamed chunks)",
            PilotEnglishCopy.translate("未记录（未收到流式片段）"),
        )
    }

    @Test
    fun translatesAutomationBackupAndUpdateCopy() {
        assertEquals("Task templates", PilotEnglishCopy.translate("任务模板"))
        assertEquals("Scheduled tasks", PilotEnglishCopy.translate("定时任务"))
        assertEquals("2 saved", PilotEnglishCopy.translate("2 个已保存"))
        assertEquals("3 scheduled", PilotEnglishCopy.translate("3 个已设置"))
        assertEquals("Delete template: Morning check-in", PilotEnglishCopy.translate("删除模板：Morning check-in"))
        assertEquals("Merge", PilotEnglishCopy.translate("合并导入"))
        assertEquals("Replace all", PilotEnglishCopy.translate("覆盖恢复"))
        assertEquals("Import backup", PilotEnglishCopy.translate("导入备份"))
        assertEquals("Close", PilotEnglishCopy.translate("关闭窗口"))
        assertEquals(
            "The backup contains 2 conversations and 3 images.",
            PilotEnglishCopy.translate("备份包含 2 段对话、3 张图片。"),
        )
        assertEquals("Rename conversation: Battery task", PilotEnglishCopy.translate("重命名对话：Battery task"))
        assertEquals("Search titles and messages", PilotEnglishCopy.translate("搜索标题或消息内容"))
        assertEquals("Next run: 1月1日 21:55", PilotEnglishCopy.translate("下次运行：1月1日 21:55"))
        assertEquals("Check failed: HTTP 500", PilotEnglishCopy.translate("检查失败：HTTP 500"))
        assertEquals(
            "New version 1.0.7 is available (current 1.0.6).",
            PilotEnglishCopy.translate("发现新版本 1.0.7（当前 1.0.6）。"),
        )
    }

    @Test
    fun leavesUnknownContentAndNamesAlone() {
        assertEquals("My Pixel", PilotEnglishCopy.translate("My Pixel"))
        assertEquals("Hello from the model", PilotEnglishCopy.translate("Hello from the model"))
        assertEquals("", PilotEnglishCopy.translate(""))
    }

    @Test
    fun translatesPaymentConfirmationDialogBodies() {
        val risk = "这可能会产生真实订单、扣款或资金变动。只有点「确认执行」后才会点击；取消不会执行。"
        assertEquals(
            "The AI wants to tap “立即购买” in the virtual phone (com.example.shop). " +
                "This button may trigger a payment, purchase, or order.\n" +
                "This could create a real order, charge you, or move money. " +
                "It only taps after you choose “Confirm”; cancelling does nothing.",
            PilotEnglishCopy.translate(
                "AI 想在虚拟手机（com.example.shop）上点击「立即购买」。这个按钮可能触发付款、购买或下单。\n$risk",
            ),
        )
        assertEquals(
            "The AI wants to tap screen coordinates (420, 960) in the virtual phone (com.example.shop). " +
                "This page looks like it contains payment or order information.\n" +
                "This could create a real order, charge you, or move money. " +
                "It only taps after you choose “Confirm”; cancelling does nothing.",
            PilotEnglishCopy.translate(
                "AI 想在虚拟手机（com.example.shop）上点击屏幕坐标 (420, 960)。当前页面看起来包含付款或订单信息。\n$risk",
            ),
        )
        assertEquals(
            "The AI wants to press Enter on this payment or order page in the virtual phone (com.example.shop).\n" +
                "This may submit an order or make a payment. It only presses Enter after you choose “Confirm”; " +
                "cancelling does nothing.",
            PilotEnglishCopy.translate(
                "AI 想在虚拟手机（com.example.shop）的付款或订单页面按下回车键。\n" +
                    "这可能提交订单或付款；只有点「确认执行」后才会按下；取消不会执行。",
            ),
        )
    }
}
