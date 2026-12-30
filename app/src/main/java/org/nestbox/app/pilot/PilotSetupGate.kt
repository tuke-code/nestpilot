// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

/** Where the assistant UI starts, given the persisted first-run flags. */
internal enum class PilotStart { ONBOARDING, SETUP, CHAT }

internal fun pilotStart(onboardingSeen: Boolean, setupComplete: Boolean): PilotStart = when {
    !onboardingSeen -> PilotStart.ONBOARDING
    setupComplete -> PilotStart.CHAT
    else -> PilotStart.SETUP
}

/** The first unmet preparation item, or READY when chat may open. */
internal enum class PilotSetupGate { CHECKING, CHECKS, VIRTUAL_PHONE, MODEL, READY }

internal fun pilotSetupGate(
    checksLoaded: Boolean,
    checksCanRun: Boolean,
    vmRunning: Boolean,
    modelReady: Boolean,
): PilotSetupGate = when {
    !checksLoaded -> PilotSetupGate.CHECKING
    !checksCanRun -> PilotSetupGate.CHECKS
    !vmRunning -> PilotSetupGate.VIRTUAL_PHONE
    !modelReady -> PilotSetupGate.MODEL
    else -> PilotSetupGate.READY
}
