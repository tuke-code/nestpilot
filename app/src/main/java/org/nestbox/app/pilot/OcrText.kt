// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
package org.nestbox.app.pilot

/** Maximum OCR labels sent to a model in one visual screen read. */
internal const val MAX_OCR_ELEMENTS = 20

/** Bound the OCR candidates kept before the display limit is applied. */
private const val MAX_OCR_CANDIDATES = 60
private const val MAX_OCR_TEXT_CHARS = 160
private const val OCR_DUPLICATE_RADIUS = 12

/** One line of text recognized from a screenshot, in guest screen pixels. */
internal data class OcrTextLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

/** A screenshot's OCR result plus the image size the coordinates refer to. */
internal data class OcrCapture(
    val lines: List<OcrTextLine>,
    val width: Int,
    val height: Int,
)

/**
 * Cleans ML Kit's lines for tool output: trims whitespace, drops punctuation-
 * only or degenerate boxes, removes near-duplicate reads of the same label,
 * and orders top-to-bottom, left-to-right.
 */
internal fun normalizeOcrLines(lines: List<OcrTextLine>): List<OcrTextLine> {
    val cleaned = ArrayList<OcrTextLine>()
    for (raw in lines) {
        val text = singleLine(raw.text).take(MAX_OCR_TEXT_CHARS)
        if (text.isEmpty() || text.none { it.isLetterOrDigit() }) continue
        val left = minOf(raw.left, raw.right)
        val right = maxOf(raw.left, raw.right)
        val top = minOf(raw.top, raw.bottom)
        val bottom = maxOf(raw.top, raw.bottom)
        if (right - left < 1 || bottom - top < 1) continue
        val candidate = OcrTextLine(text, left, top, right, bottom)
        val duplicate = cleaned.any { existing ->
            existing.text.equals(candidate.text, ignoreCase = true) &&
                kotlin.math.abs(existing.centerX - candidate.centerX) < OCR_DUPLICATE_RADIUS &&
                kotlin.math.abs(existing.centerY - candidate.centerY) < OCR_DUPLICATE_RADIUS
        }
        if (!duplicate) cleaned += candidate
        if (cleaned.size >= MAX_OCR_CANDIDATES) break
    }
    return cleaned.sortedWith(
        compareBy<OcrTextLine> { it.top }.thenBy { it.left }.thenBy { it.bottom }.thenBy { it.right },
    )
}

/** Formats OCR lines like [screenElements], with tap centers and a display limit. */
internal fun formatOcrElements(
    lines: List<OcrTextLine>,
    limit: Int = MAX_OCR_ELEMENTS,
): List<String> {
    if (limit <= 0) return emptyList()
    return normalizeOcrLines(lines).take(limit).map { line ->
        "\"${compactLabel(line.text)}\" @(${line.centerX},${line.centerY})"
    }
}

/** Turns OCR lines into tappable nodes for [findTapNode] when accessibility has no match. */
internal fun ocrScreen(
    lines: List<OcrTextLine>,
    packageName: String,
    width: Int,
    height: Int,
): UiScreen {
    val nodes = normalizeOcrLines(lines).map { line ->
        UiNode(
            text = line.text,
            contentDesc = "",
            packageName = packageName,
            className = "ocr",
            resourceId = "",
            clickable = true,
            focused = false,
            editable = false,
            enabled = true,
            left = line.left,
            top = line.top,
            right = line.right,
            bottom = line.bottom,
        )
    }
    return UiScreen(
        packageName = packageName,
        width = width.coerceAtLeast(1),
        height = height.coerceAtLeast(1),
        nodes = nodes,
    )
}
