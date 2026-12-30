package org.nestbox.app.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalInferenceSettingsTest {
    @Test
    fun defaultsUseGpuAndExpectedSampling() {
        val settings = LocalInferenceSettings()
        assertEquals(LocalComputeBackend.GPU, settings.backend)
        assertEquals(1.0, settings.temperature, 0.0)
        assertEquals(64, settings.topK)
        assertEquals(0.95, settings.topP, 0.0)
        assertEquals(4096, settings.contextTokens)
        assertEquals(1024, settings.thinkingBudget)
        assertTrue(settings.speculativeDecoding)
    }

    @Test
    fun normalizationClampsBothEndsOfEveryRange() {
        val low = LocalInferenceSettings(
            temperature = -1.0,
            topK = 0,
            topP = 0.0,
            contextTokens = 1,
            thinkingBudget = -5,
        ).normalized()
        assertEquals(0.0, low.temperature, 0.0)
        assertEquals(1, low.topK)
        assertEquals(0.05, low.topP, 0.0)
        assertEquals(512, low.contextTokens)
        assertEquals(0, low.thinkingBudget)

        val high = LocalInferenceSettings(
            temperature = 9.0,
            topK = 1000,
            topP = 2.0,
            contextTokens = 1_000_000,
            thinkingBudget = 100_000,
        ).normalized()
        assertEquals(2.0, high.temperature, 0.0)
        assertEquals(100, high.topK)
        assertEquals(1.0, high.topP, 0.0)
        assertEquals(32768, high.contextTokens)
        assertEquals(8192, high.thinkingBudget)
    }
}
