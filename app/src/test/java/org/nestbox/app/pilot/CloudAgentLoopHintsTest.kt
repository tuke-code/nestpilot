// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudAgentLoopHintsTest {
    @Test
    fun repeatedIdenticalCallsOnlyProduceAnAdvisoryHint() {
        val hints = CloudAgentLoopHints(threshold = 4)
        val args = "{\"text\":\"搜索\"}"
        assertNull(hints.hint("tap_text", args))
        assertNull(hints.hint("tap_text", args))
        assertNull(hints.hint("tap_text", args))
        val first = hints.hint("tap_text", args)
        assertNotNull(first)
        assertTrue(first!!.contains("4"))
        val later = hints.hint("tap_text", args)
        assertNotNull(later)
        assertTrue(later!!.contains("5"))
    }

    @Test
    fun differentArgumentsAreCountedSeparately() {
        val hints = CloudAgentLoopHints(threshold = 2)
        assertNull(hints.hint("input_text", "{\"text\":\"第一段\"}"))
        assertNull(hints.hint("input_text", "{\"text\":\"第二段\"}"))
        assertNotNull(hints.hint("input_text", " {\"text\":\"第一段\"} "))
    }

    @Test
    fun scrollingReadingAndKeyActionsAreNeverHinted() {
        val hints = CloudAgentLoopHints(threshold = 1)
        repeat(5) {
            assertNull(hints.hint("read_screen", "{}"))
            assertNull(hints.hint("swipe", "{\"direction\":\"up\"}"))
            assertNull(hints.hint("press", "{\"key\":\"volume_up\"}"))
        }
    }
}
