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
        assertEquals(EnhancementRegion.FULL_FRAME, config.superResolutionRegion)
        assertEquals(EnhancementRegion.FULL_FRAME, config.frameInterpolationRegion)
    }

    @Test
    fun settingsCreateIndependentFineGrainedPipelineConfig() {
        val settings = EnhancementSettings(
            superResolutionRegion = EnhancementRegion.CENTER_60,
            frameInterpolationRegion = EnhancementRegion.CENTER_80,
            superResolutionProfile = SuperResolutionProfile.QUALITY,
            superResolutionIntensity = 72,
            frameInterpolationIntensity = 64,
            vfiTarget = VfiTarget.FPS_30,
        )
        val config = settings.toConfig(1920, 1080)
        assertTrue(config.superResolution)
        assertTrue(!config.frameInterpolation)
        assertEquals(EnhancementRegion.CENTER_60, config.superResolutionRegion)
        assertEquals(EnhancementRegion.CENTER_80, config.frameInterpolationRegion)
        assertEquals(72, config.superResolutionIntensity)
        assertEquals(64, config.frameInterpolationIntensity)
        assertEquals(1920, config.inputWidth)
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

    @Test
    fun p0DownloadCatalogPinsHttpsArchivesAndExpectedEntries() {
        P0ModelCatalog.all.forEach { model ->
            val download = P0ModelDownloadCatalog.get(model.id)
            assertTrue(download.url.startsWith("https://"))
            assertEquals(64, download.archiveSha256.length)
            assertTrue(download.archiveEntry.endsWith("/${model.fileName}"))
        }
    }

    @Test
    fun vfiCatalogContainsRequestedModelsWithAnvilFriendlyContracts() {
        assertEquals(
            listOf(VfiModelId.RIFE_V46, VfiModelId.RIFE_V422_LITE, VfiModelId.IFRNET_S),
            VfiModelCatalog.all.map { it.id },
        )
        assertTrue(VfiModelCatalog.all.all { it.inputChannels == 6 && it.outputChannels == 3 })
        assertTrue(VfiModelCatalog.get(VfiModelId.IFRNET_S).operatorProfile.contains("Conv+ReLU"))
        assertEquals(VfiOutputKind.RESIDUAL, VfiModelCatalog.get(VfiModelId.IFRNET_S).outputKind)
        assertEquals(VfiOutputKind.FRAME, VfiModelCatalog.get(VfiModelId.RIFE_V422_LITE).outputKind)
    }

    @Test
    fun vfiCatalogUsesFixedShapesForNpuDeployment() {
        VfiModelCatalog.all.forEach { spec ->
            assertTrue(spec.inputWidth > 0)
            assertTrue(spec.inputHeight > 0)
            assertEquals(1f / 255f, spec.quantizationScale, 0.000001f)
        }
    }

    @Test
    fun vfiSourceCatalogCoversEveryRuntimeModelAndRequiresConversion() {
        assertEquals(VfiModelCatalog.all.map { it.id }, VfiSourceCatalog.all.map { it.modelId })
        VfiSourceCatalog.all.forEach { source ->
            assertTrue(source.repositoryUrl.startsWith("https://"))
            assertEquals(40, source.repositoryCommit.length)
            assertTrue(source.license == "MIT")
            assertTrue(!source.deploymentReady)
            assertTrue(source.conversionRequired)
            source.fallbackUrl?.let { assertTrue(it.startsWith("https://")) }
        }
    }

    @Test
    fun rifeMirrorHashesArePinnedAndIfrnetRequiresManualHashCapture() {
        assertEquals(64, VfiSourceCatalog.get(VfiModelId.RIFE_V46).expectedSha256?.length)
        assertEquals(64, VfiSourceCatalog.get(VfiModelId.RIFE_V422_LITE).expectedSha256?.length)
        assertEquals(null, VfiSourceCatalog.get(VfiModelId.IFRNET_S).expectedSha256)
        assertTrue(VfiSourceCatalog.get(VfiModelId.IFRNET_S).checkpointUrl!!.contains("dropbox.com"))
    }
}
