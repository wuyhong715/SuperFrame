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

    @Test
    fun p0CatalogDefaultsToQuickSrNetLarge() {
        assertEquals(P0ModelId.QUICK_SR_NET_LARGE, P0ModelCatalog.default.id)
        assertEquals("quicksrnetlarge.tflite", P0ModelCatalog.default.fileName)
    }

    @Test
    fun p0CatalogHasUniqueIdsAndRecognizesModelFileNames() {
        val ids = P0ModelCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        P0ModelCatalog.all.forEach { spec ->
            assertEquals(spec, P0ModelCatalog.fromFileName("/downloads/${spec.fileName}"))
        }
    }
}
