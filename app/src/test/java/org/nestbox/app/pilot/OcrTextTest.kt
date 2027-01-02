// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTextTest {
    @Test
    fun normalizeOcrLinesCleansSortsAndDeduplicates() {
        val normalized = normalizeOcrLines(
            listOf(
                OcrTextLine("设置", 100, 300, 200, 340),
                OcrTextLine("设置", 102, 302, 202, 342),
                OcrTextLine("   ", 0, 0, 10, 10),
                OcrTextLine("...", 30, 30, 60, 60),
                OcrTextLine("WLAN", 20, 120, 180, 150),
                OcrTextLine("wlan", 21, 121, 181, 151),
                OcrTextLine("bad", 10, 10, 30, 10),
                OcrTextLine("bluetooth\n设置", 20, 180, 200, 210),
                OcrTextLine("确定", 100, 400, 200, 440),
                OcrTextLine("确定", 500, 400, 600, 440),
            ),
        )
        assertEquals(
            listOf("WLAN", "bluetooth 设置", "设置", "确定", "确定"),
            normalized.map { it.text },
        )
        assertEquals(listOf(150, 550), normalized.takeLast(2).map { it.centerX })
        assertEquals(160, normalizeOcrLines(listOf(OcrTextLine("字".repeat(200), 0, 0, 10, 10))).single().text.length)
    }

    @Test
    fun formatOcrElementsUsesCentersAndLimits() {
        val lines = listOf(
            OcrTextLine("一", 10, 10, 20, 20),
            OcrTextLine("二", 10, 30, 20, 40),
        )
        assertEquals(listOf("\"一\" @(15,15)"), formatOcrElements(lines, limit = 1))
        assertEquals(emptyList<String>(), formatOcrElements(lines, limit = 0))

        val many = (1..25).map { index ->
            OcrTextLine("L$index", 10, index * 30, 30, index * 30 + 20)
        }
        val formatted = formatOcrElements(many)
        assertEquals(MAX_OCR_ELEMENTS, formatted.size)
        assertEquals("\"L1\" @(20,40)", formatted.first())
        assertEquals("\"L20\" @(20,610)", formatted.last())
    }

    @Test
    fun ocrScreenMakesRecognizedTextTappable() {
        val screen = ocrScreen(
            lines = listOf(OcrTextLine("保存", 100, 200, 300, 260)),
            packageName = "com.example.shop",
            width = 1080,
            height = 1920,
        )
        val node = findTapNode(screen, "保存")!!
        assertTrue(node.clickable)
        assertEquals(200, node.centerX)
        assertEquals(230, node.centerY)
        assertEquals("com.example.shop", screen.packageName)
        assertEquals(1080, screen.width)
        assertEquals(1920, screen.height)
    }

    @Test
    fun readScreenToolAdvertisesOptionalVisualRead() {
        val read = JSONObject(READ_SCREEN_TOOL_JSON)
        val visual = read.getJSONObject("parameters")
            .getJSONObject("properties")
            .getJSONObject("visual")
        assertEquals("boolean", visual.getString("type"))
        assertTrue(read.getString("description").contains("visual=true"))
        assertTrue(JSONObject(TAP_TEXT_TOOL_JSON).getString("description").contains("OCR"))
    }
}
