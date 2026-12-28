package com.example.superframe.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendContractTest {
    @Test
    fun preferredOrderStartsWithNpuAndFallsBackToGpu() {
        assertEquals(listOf(BackendKind.NPU, BackendKind.GPU), BackendSelector.preferredBackends)
    }

    @Test
    fun configEnablesBothProductCapabilitiesByDefault() {
        val config = EnhancementConfig()
        assertTrue(config.superResolution)
        assertTrue(config.frameInterpolation)
    }
}
