// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class PhoneConfirmationRequest(
    val id: String,
    val title: String,
    val message: String,
    val risk: String? = null,
)

/**
 * Bridges a model tool call that needs explicit consent to the chat UI.
 * The model/tool thread blocks on a latch while the user sees the dialog;
 * only an explicit confirmation returns true. Cancellation, lifecycle loss
 * and a timeout all return false.
 */
class PhoneActionGate {
    private class Waiter(val id: String, val latch: CountDownLatch) {
        @Volatile var approved = false
    }

    private val lock = Any()
    private var waiter: Waiter? = null
    private val _pending = MutableStateFlow<PhoneConfirmationRequest?>(null)
    val pending: StateFlow<PhoneConfirmationRequest?> = _pending.asStateFlow()

    fun requestConfirmation(
        message: String,
        risk: String? = null,
        timeoutMillis: Long = DEFAULT_TIMEOUT_MS,
    ): Boolean {
        val id = UUID.randomUUID().toString()
        val current = Waiter(id, CountDownLatch(1))
        synchronized(lock) {
            if (waiter != null) return false
            waiter = current
            _pending.value = PhoneConfirmationRequest(
                id = id,
                title = "确认手机操作",
                message = message,
                risk = risk,
            )
        }
        val completed = try {
            current.latch.await(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        val approved = completed && current.approved
        synchronized(lock) {
            if (waiter === current) {
                waiter = null
                _pending.value = null
            }
        }
        return approved
    }

    fun confirm(id: String): Boolean = resolve(id, approved = true)

    fun cancel(id: String): Boolean = resolve(id, approved = false)

    private fun resolve(id: String, approved: Boolean): Boolean {
        val current: Waiter
        synchronized(lock) {
            val active = waiter ?: return false
            if (active.id != id) return false
            current = active
            current.approved = approved
            waiter = null
            _pending.value = null
        }
        current.latch.countDown()
        return true
    }

    /** Dismisses any waiting request as denied, e.g. when the app is stopped. */
    fun cancelAll() {
        val current: Waiter
        synchronized(lock) {
            val active = waiter ?: return
            current = active
            current.approved = false
            waiter = null
            _pending.value = null
        }
        current.latch.countDown()
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 90_000L
    }
}
