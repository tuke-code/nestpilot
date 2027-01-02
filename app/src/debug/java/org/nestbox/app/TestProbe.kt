// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import org.nestbox.app.pilot.OcrCapture
import org.nestbox.app.pilot.OcrTextLine
import org.nestbox.app.pilot.ScreenOcr
import org.nestbox.app.pilot.UiNode
import org.nestbox.app.pilot.UiScreen
import org.nestbox.app.pilot.VirtualPhone
import org.nestbox.app.pilot.formatOcrElements

/**
 * Debug-only manual probes for the phone-agent OCR fallback. Start with
 * `am start -n org.nestpilot.app/org.nestbox.app.TestProbeActivity --es probe
 * <name> --es id <file>` and read files/test-out/<file>.out. These are not
 * shipped in release builds and do not replace the JVM tests.
 */
internal object TestProbe {
    fun run(context: Context, probe: String, container: String): String = when (probe) {
        "ocr-bitmap" -> ocrBitmap()
        "ocr-fake" -> ocrFakeIntegration(context, container)
        "screen" -> VirtualPhone(context, container).readScreen()
        "screen-visual" -> VirtualPhone(context, container).readScreen(visual = true)
        "screen-visual-settings" -> {
            val phone = VirtualPhone(context, container)
            val opened = JSONObject(phone.openSettings())
            val visual = JSONObject(phone.readScreen(visual = true))
            JSONObject().put("open_settings", opened).put("read_screen", visual).toString()
        }
        else -> JSONObject().put("ok", false).put("error", "unknown probe $probe").toString()
    }

    private fun ocrBitmap(): String {
        val bitmap = Bitmap.createBitmap(1080, 720, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 72f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("设置", 100f, 150f, paint)
            canvas.drawText("WLAN 无线网络", 100f, 310f, paint)
            canvas.drawText("保存 Save", 100f, 470f, paint)
            canvas.drawText("2027 01 02", 100f, 630f, paint)
            val lines = ScreenOcr.recognize(bitmap)
            return JSONObject()
                .put("ok", lines.isNotEmpty())
                .put("lines", lines.size)
                .put("text", lines.joinToString(" | ") { it.text })
                .put("elements", JSONArray(formatOcrElements(lines)))
                .toString()
        } finally {
            bitmap.recycle()
        }
    }

    /** Exercises visual read and tap_text OCR fallback without touching a guest. */
    private fun ocrFakeIntegration(context: Context, container: String): String {
        val accessNodes = listOf(
            UiNode(
                text = "其他内容",
                contentDesc = "",
                packageName = "com.example.fake",
                className = "android.widget.TextView",
                resourceId = "",
                clickable = false,
                focused = false,
                editable = false,
                enabled = true,
                left = 0,
                top = 100,
                right = 1080,
                bottom = 200,
            ),
        )
        val screen = UiScreen("com.example.fake", 1080, 1920, accessNodes)
        val capture = OcrCapture(
            lines = listOf(OcrTextLine("截图按钮", 100, 300, 300, 360)),
            width = 1080,
            height = 1920,
        )
        val visualPhone = VirtualPhone(
            context = context,
            containerId = container,
            readyCheck = {},
            screenLoader = { screen },
            ocrLoader = { capture },
        )
        val visualRead = JSONObject(visualPhone.readScreen(visual = true))

        val taps = ArrayList<String>()
        val tapPhone = VirtualPhone(
            context = context,
            containerId = container,
            readyCheck = {},
            screenLoader = { screen },
            tapInput = { x, y, longPress -> taps += "$x,$y,longPress=$longPress" },
            ocrLoader = { capture },
        )
        val tap = JSONObject(tapPhone.tapText("截图按钮"))
        return JSONObject()
            .put("visual_read", visualRead)
            .put("tap_result", tap)
            .put("taps", JSONArray(taps))
            .toString()
    }
}
