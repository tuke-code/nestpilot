// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import org.nestbox.app.DeviceChecks

/** Where the assistant UI starts, given the persisted first-run flags. */
internal enum class PilotStart { ONBOARDING, SETUP, CHAT }

internal fun pilotStart(onboardingSeen: Boolean, setupComplete: Boolean): PilotStart = when {
    !onboardingSeen -> PilotStart.ONBOARDING
    setupComplete -> PilotStart.CHAT
    else -> PilotStart.SETUP
}

/**
 * The first unmet preparation item, or READY when chat may open. Checks are
 * complete only when every check is PASS; WARN/UNKNOWN also hold setup back.
 * A created virtual phone is enough: chat starts it automatically.
 */
internal enum class PilotSetupGate { CHECKING, CHECKS, VIRTUAL_PHONE, MODEL, READY }

/** Preparation requires every check to be PASS; advice/unknown also holds it back. */
internal fun pilotChecksComplete(
    loaded: Boolean,
    checks: List<DeviceChecks.Check>,
): Boolean = loaded && checks.isNotEmpty() && checks.all { it.state == DeviceChecks.State.PASS }

internal fun pilotSetupGate(
    checksLoaded: Boolean,
    checksComplete: Boolean,
    vmExists: Boolean,
    modelReady: Boolean,
): PilotSetupGate = when {
    !checksLoaded -> PilotSetupGate.CHECKING
    !checksComplete -> PilotSetupGate.CHECKS
    !vmExists -> PilotSetupGate.VIRTUAL_PHONE
    !modelReady -> PilotSetupGate.MODEL
    else -> PilotSetupGate.READY
}
