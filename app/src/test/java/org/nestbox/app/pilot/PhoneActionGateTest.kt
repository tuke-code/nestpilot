// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class PhoneActionGateTest {
    @Test
    fun explicitConfirmationApprovesTheWaitingToolCall() {
        val gate = PhoneActionGate()
        val approved = AtomicBoolean(false)
        val worker = thread { approved.set(gate.requestConfirmation("confirm me", timeoutMillis = 5_000)) }
        try {
            val request = awaitRequest(gate)
            assertTrue(gate.confirm(request.id))
            worker.join(2_000)
            assertTrue(approved.get())
            assertNull(gate.pending.value)
        } finally {
            gate.cancelAll()
        }
    }

    @Test
    fun cancellationDeniesTheWaitingToolCall() {
        val gate = PhoneActionGate()
        val approved = AtomicBoolean(true)
        val worker = thread { approved.set(gate.requestConfirmation("cancel me", timeoutMillis = 5_000)) }
        try {
            val request = awaitRequest(gate)
            assertTrue(gate.cancel(request.id))
            worker.join(2_000)
            assertFalse(approved.get())
            assertNull(gate.pending.value)
        } finally {
            gate.cancelAll()
        }
    }

    @Test
    fun aDifferentRequestIdCannotResolveThePendingDialog() {
        val gate = PhoneActionGate()
        val approved = AtomicBoolean(true)
        val worker = thread { approved.set(gate.requestConfirmation("wrong id", timeoutMillis = 5_000)) }
        try {
            val request = awaitRequest(gate)
            assertFalse(gate.confirm("not-the-request-id"))
            assertNotNull(gate.pending.value)
            assertTrue(gate.cancel(request.id))
            worker.join(2_000)
            assertFalse(approved.get())
        } finally {
            gate.cancelAll()
        }
    }

    @Test
    fun nestedRequestIsRejectedAndCancelAllDeniesTheFirst() {
        val gate = PhoneActionGate()
        val approved = AtomicBoolean(true)
        val worker = thread { approved.set(gate.requestConfirmation("first", timeoutMillis = 5_000)) }
        try {
            awaitRequest(gate)
            assertFalse(gate.requestConfirmation("second", timeoutMillis = 1_000))
            gate.cancelAll()
            worker.join(2_000)
            assertFalse(approved.get())
            assertNull(gate.pending.value)
        } finally {
            gate.cancelAll()
        }
    }

    @Test
    fun waitingWithoutAnAnswerTimesOutAsDenied() {
        val gate = PhoneActionGate()
        val approved = gate.requestConfirmation("timeout", timeoutMillis = 80)
        assertFalse(approved)
        assertNull(gate.pending.value)
    }

    private fun awaitRequest(gate: PhoneActionGate): PhoneConfirmationRequest {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (System.nanoTime() < deadline) {
            gate.pending.value?.let { return it }
            Thread.sleep(5)
        }
        throw AssertionError("The gate never exposed a pending confirmation")
    }
}
