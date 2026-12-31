// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

private val THINK_BLOCK = Regex(
    "(?is)<(?:think|thinking|thought)\\b[^>]*>.*?</(?:think|thinking|thought)\\s*>",
)
private val THINK_CLOSING = Regex("(?is)</(?:think|thinking|thought)\\s*>")
private val THINK_OPENING = Regex("(?is)<(?:think|thinking|thought)\\b[^>]*>")

/**
 * Removes inline reasoning from a local model reply. DeepSeek-R1 Distill
 * starts inside the template's thinking section and ends it with [think]
 * rather than emitting the opening tag, so everything through the final
 * closing tag is hidden. Plain replies are returned unchanged.
 */
internal fun visibleLocalReply(raw: String): String {
    var text = THINK_BLOCK.replace(raw, "")
    val closing = THINK_CLOSING.findAll(text).lastOrNull()
    if (closing != null) {
        text = text.substring(closing.range.last + 1)
    }
    val unclosed = THINK_OPENING.find(text)
    if (unclosed != null) {
        text = text.substring(0, unclosed.range.first)
    }
    return text.trim()
}
