// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalReplyTextTest {
    @Test
    fun stripsDeepSeekStyleReasoningThatStartsWithInsideTheThinkingChannel() {
        val raw = """
            好，用户让我帮他打开设置。作为助手，我应该给出步骤。

            同时，保持回答简洁。
            </think>

            请按照步骤操作，完成后设置会自动生效。
        """.trimIndent()
        assertEquals("请按照步骤操作，完成后设置会自动生效。", visibleLocalReply(raw))
    }

    @Test
    fun removesACompleteThinkBlock() {
        assertEquals(
            "The final answer.",
            visibleLocalReply("<think>hidden chain of thought</think>\nThe final answer."),
        )
    }

    @Test
    fun removesSeveralBlocksAndKeepsTheAnswerBetweenThem() {
        assertEquals(
            "one two",
            visibleLocalReply("<think>a</think>one<thinking>b</thinking> two"),
        )
    }

    @Test
    fun acceptsUpperCasingAndWhitespaceInTags() {
        assertEquals(
            "OK",
            visibleLocalReply("reasoning\n</THINK >\n\nOK"),
        )
        assertEquals(
            "Done",
            visibleLocalReply("<Think >reasoning</Think> Done"),
        )
    }

    @Test
    fun stripsAnUnterminatedOpeningTagAndItsTail() {
        assertEquals("", visibleLocalReply("<think>still thinking and cut off"))
        assertEquals("Prefix", visibleLocalReply("Prefix <think>unfinished"))
    }

    @Test
    fun keepsPlainRepliesUnchanged() {
        val plain = "这是正常回答，包含 <xml> 和代码 <tag> 也没有问题。"
        assertEquals(plain, visibleLocalReply("  $plain\n"))
    }
}
