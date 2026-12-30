package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Test

class PilotSetupGateTest {
    @Test
    fun startPrefersOnboardingThenSetupThenChat() {
        assertEquals(PilotStart.ONBOARDING, pilotStart(onboardingSeen = false, setupComplete = false))
        assertEquals(PilotStart.ONBOARDING, pilotStart(onboardingSeen = false, setupComplete = true))
        assertEquals(PilotStart.SETUP, pilotStart(onboardingSeen = true, setupComplete = false))
        assertEquals(PilotStart.CHAT, pilotStart(onboardingSeen = true, setupComplete = true))
    }

    @Test
    fun setupGateRequiresChecksRunningPhoneAndModel() {
        assertEquals(PilotSetupGate.CHECKING, pilotSetupGate(false, false, false, false))
        assertEquals(PilotSetupGate.CHECKING, pilotSetupGate(false, true, true, true))
        assertEquals(PilotSetupGate.CHECKS, pilotSetupGate(true, false, false, false))
        assertEquals(PilotSetupGate.CHECKS, pilotSetupGate(true, false, true, true))
        assertEquals(PilotSetupGate.VIRTUAL_PHONE, pilotSetupGate(true, true, false, false))
        assertEquals(PilotSetupGate.VIRTUAL_PHONE, pilotSetupGate(true, true, false, true))
        assertEquals(PilotSetupGate.MODEL, pilotSetupGate(true, true, true, false))
        assertEquals(PilotSetupGate.READY, pilotSetupGate(true, true, true, true))
    }
}
