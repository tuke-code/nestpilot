// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

/** Device class used for an on-device LiteRT-LM engine. */
enum class LocalComputeBackend(val label: String) {
    GPU("GPU"),
    CPU("CPU"),
}

/**
 * Settings for local-model chat and the trial run. They apply to installed
 * LiteRT-LM models whose metadata advertises the corresponding capability;
 * unsupported controls are ignored at runtime and disabled in the sheet when
 * the current model's metadata is read.
 */
data class LocalInferenceSettings(
    val backend: LocalComputeBackend = LocalComputeBackend.GPU,
    val temperature: Double = 1.0,
    val topK: Int = 64,
    val topP: Double = 0.95,
    val contextTokens: Int = 4096,
    val thinkingBudget: Int = 1024,
    val speculativeDecoding: Boolean = true,
) {
    /** Clamp persisted or slider input into ranges accepted by LiteRT-LM. */
    fun normalized(): LocalInferenceSettings = copy(
        temperature = temperature.coerceIn(0.0, 2.0),
        topK = topK.coerceIn(1, 100),
        topP = topP.coerceIn(0.05, 1.0),
        contextTokens = contextTokens.coerceIn(512, 32768),
        thinkingBudget = thinkingBudget.coerceIn(0, 8192),
    )
}
