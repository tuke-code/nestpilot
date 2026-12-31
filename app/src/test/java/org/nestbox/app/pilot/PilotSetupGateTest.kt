package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nestbox.app.DeviceChecks

class PilotSetupGateTest {
    @Test
    fun startPrefersOnboardingThenSetupThenChat() {
        assertEquals(PilotStart.ONBOARDING, pilotStart(onboardingSeen = false, setupComplete = false))
        assertEquals(PilotStart.ONBOARDING, pilotStart(onboardingSeen = false, setupComplete = true))
        assertEquals(PilotStart.SETUP, pilotStart(onboardingSeen = true, setupComplete = false))
        assertEquals(PilotStart.CHAT, pilotStart(onboardingSeen = true, setupComplete = true))
    }

    @Test
    fun setupGateRequiresCompletedChecksRunningPhoneAndModel() {
        assertEquals(PilotSetupGate.CHECKING, pilotSetupGate(false, false, false, false))
        assertEquals(PilotSetupGate.CHECKING, pilotSetupGate(false, true, true, true))
        assertEquals(PilotSetupGate.CHECKS, pilotSetupGate(true, false, false, false))
        assertEquals(PilotSetupGate.CHECKS, pilotSetupGate(true, false, true, true))
        assertEquals(PilotSetupGate.VIRTUAL_PHONE, pilotSetupGate(true, true, false, false))
        assertEquals(PilotSetupGate.VIRTUAL_PHONE, pilotSetupGate(true, true, false, true))
        assertEquals(PilotSetupGate.MODEL, pilotSetupGate(true, true, true, false))
        assertEquals(PilotSetupGate.READY, pilotSetupGate(true, true, true, true))
    }

    @Test
    fun everyCheckMustBeNormalAndLoaded() {
        fun check(id: DeviceChecks.Id, state: DeviceChecks.State) =
            DeviceChecks.Check(id, state, 0, 0)

        val allPass = DeviceChecks.Id.entries.map { check(it, DeviceChecks.State.PASS) }
        assertTrue(pilotChecksComplete(true, allPass))
        assertFalse(pilotChecksComplete(false, allPass))
        for (state in listOf(
            DeviceChecks.State.WARN,
            DeviceChecks.State.UNKNOWN,
            DeviceChecks.State.FAIL,
        )) {
            val mixed = allPass.drop(1) + check(DeviceChecks.Id.ABI, state)
            assertFalse(pilotChecksComplete(true, mixed))
        }
        assertFalse(pilotChecksComplete(true, emptyList()))
    }
}
