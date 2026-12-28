package com.example.superframe.processing

/** VFI source models and their Android deployment-pack contracts. */
enum class VfiModelId(val value: String) {
    RIFE_V46("rife-v46"),
    RIFE_V422_LITE("rife-v422-lite"),
    IFRNET_S("ifrnet-s"),
}

enum class VfiOutputKind {
    FRAME,
    RESIDUAL,
}

data class VfiModelSpec(
    val id: VfiModelId,
    val displayName: String,
    val fileName: String,
    val inputWidth: Int = 448,
    val inputHeight: Int = 256,
    val inputChannels: Int = 6,
    val outputChannels: Int = 3,
    val outputKind: VfiOutputKind = VfiOutputKind.FRAME,
    val quantizationScale: Float = 1f / 255f,
    val sourceArtifact: String,
    val operatorProfile: String,
)

object VfiModelCatalog {
    val all: List<VfiModelSpec> = listOf(
        VfiModelSpec(
            id = VfiModelId.RIFE_V46,
            displayName = "RIFE v4.6 · W8A8",
            fileName = "rife-v46-w8a8.tflite",
            sourceArtifact = "RIFE v4.6 flownet.pkl",
            operatorProfile = "IFNet + warp，需验证 NPU 委托",
        ),
        VfiModelSpec(
            id = VfiModelId.RIFE_V422_LITE,
            displayName = "RIFE v4.22-lite · W8A8",
            fileName = "rife-v422-lite-w8a8.tflite",
            sourceArtifact = "Practical-RIFE 4.22 lite flownet.pkl",
            operatorProfile = "轻量 IFNet + warp，优先做 GPU 基线",
        ),
        VfiModelSpec(
            id = VfiModelId.IFRNET_S,
            displayName = "IFRNet-S · ANVIL INT8",
            fileName = "ifrnet-s-anvil-int8.tflite",
            outputKind = VfiOutputKind.RESIDUAL,
            sourceArtifact = "IFRNet_S checkpoint",
            operatorProfile = "Conv+ReLU residual export，禁止 PReLU/DWConv/SCA",
        ),
    )

    val default: VfiModelSpec = all.last()

    fun get(id: VfiModelId): VfiModelSpec = all.first { it.id == id }

    fun parse(value: String?): VfiModelSpec? = value?.let { raw ->
        all.firstOrNull { it.id.value == raw }
    }

    fun fromFileName(fileName: String): VfiModelSpec? {
        val normalized = fileName.lowercase()
        return all.firstOrNull { normalized.contains(it.id.value) }
    }
}

data class InstalledVfiModel(
    val spec: VfiModelSpec,
    val file: java.io.File,
)
