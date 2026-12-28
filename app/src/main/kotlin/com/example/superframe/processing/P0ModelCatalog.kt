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

data class P0ModelDownloadSpec(
    val url: String,
    val archiveSha256: String,
    val archiveEntry: String,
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

/** Public Qualcomm AI Hub release assets. The archive hash pins the exact model revision. */
object P0ModelDownloadCatalog {
    private const val BASE_URL = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models"

    private val downloads = mapOf(
        P0ModelId.QUICK_SR_NET_LARGE to P0ModelDownloadSpec(
            url = "$BASE_URL/quicksrnetlarge/releases/v0.70.0/quicksrnetlarge-tflite-w8a8.zip",
            archiveSha256 = "15d0efe7617bafaaf903f93cb9ae7a147ed90377faf3322bfce8b84473f1785c",
            archiveEntry = "quicksrnetlarge-tflite-w8a8/quicksrnetlarge.tflite",
        ),
        P0ModelId.QUICK_SR_NET_MEDIUM to P0ModelDownloadSpec(
            url = "$BASE_URL/quicksrnetmedium/releases/v0.70.0/quicksrnetmedium-tflite-w8a8.zip",
            archiveSha256 = "206a3c77db91d8107158b651501a192507774f5522e8f6feabd75559fd92acfd",
            archiveEntry = "quicksrnetmedium-tflite-w8a8/quicksrnetmedium.tflite",
        ),
        P0ModelId.QUICK_SR_NET_SMALL to P0ModelDownloadSpec(
            url = "$BASE_URL/quicksrnetsmall/releases/v0.70.0/quicksrnetsmall-tflite-w8a8.zip",
            archiveSha256 = "ef6e0f320336eb59d87d12b72393809e558356dfcdcdca2e3592875bc5c87a6a",
            archiveEntry = "quicksrnetsmall-tflite-w8a8/quicksrnetsmall.tflite",
        ),
        P0ModelId.XLSR to P0ModelDownloadSpec(
            url = "$BASE_URL/xlsr/releases/v0.70.0/xlsr-tflite-w8a8.zip",
            archiveSha256 = "eac45694ec85e4082355e7ea322fde142680c2354a504d6a3e91c67170357f78",
            archiveEntry = "xlsr-tflite-w8a8/xlsr.tflite",
        ),
    )

    fun get(id: P0ModelId): P0ModelDownloadSpec =
        downloads[id] ?: error("没有 ${id.value} 的受控下载地址")
}

data class InstalledModel(
    val spec: P0ModelSpec,
    val file: java.io.File,
)
