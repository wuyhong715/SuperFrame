package com.example.superframe.processing

/**
 * Qualcomm AI Hub Models 0.70.0 P0 super-resolution assets.
 *
 * The app downloads these files on demand instead of bundling model weights in the APK.
 * All four assets use the LiteRT TFLite w8a8 contract documented in docs/qaihub-sr-model-selection.md.
 */
enum class P0ModelId(val value: String) {
    QUICK_SR_NET_LARGE("quicksrnetlarge"),
    QUICK_SR_NET_MEDIUM("quicksrnetmedium"),
    QUICK_SR_NET_SMALL("quicksrnetsmall"),
    XLSR("xlsr"),
}

data class P0ModelSpec(
    val id: P0ModelId,
    val displayName: String,
    val fileName: String,
    val inputSize: Int = 128,
    val outputSize: Int = 512,
    val quantizationScale: Float = 1f / 255f,
)

object P0ModelCatalog {
    val default: P0ModelSpec = P0ModelSpec(
        id = P0ModelId.QUICK_SR_NET_LARGE,
        displayName = "QuickSRNetLarge · w8a8",
        fileName = "quicksrnetlarge.tflite",
    )

    val all: List<P0ModelSpec> = listOf(
        default,
        P0ModelSpec(
            id = P0ModelId.QUICK_SR_NET_MEDIUM,
            displayName = "QuickSRNetMedium · w8a8",
            fileName = "quicksrnetmedium.tflite",
        ),
        P0ModelSpec(
            id = P0ModelId.QUICK_SR_NET_SMALL,
            displayName = "QuickSRNetSmall · w8a8",
            fileName = "quicksrnetsmall.tflite",
        ),
        P0ModelSpec(
            id = P0ModelId.XLSR,
            displayName = "XLSR · w8a8",
            fileName = "xlsr.tflite",
        ),
    )

    fun get(id: P0ModelId): P0ModelSpec = all.first { it.id == id }

    fun parse(value: String?): P0ModelSpec? = value
        ?.let { raw -> all.firstOrNull { it.id.value == raw } }

    fun fromFileName(fileName: String): P0ModelSpec? {
        val normalized = fileName.lowercase()
        return all.firstOrNull { normalized.contains(it.id.value) }
    }
}

data class InstalledModel(
    val spec: P0ModelSpec,
    val file: java.io.File,
)
