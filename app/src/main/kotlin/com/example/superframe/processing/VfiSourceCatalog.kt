package com.example.superframe.processing

/**
 * Provenance for source VFI checkpoints.
 *
 * These entries intentionally describe source artifacts, not files that the Android runtime
 * can execute. A source checkpoint must pass the conversion and validation process documented
 * in docs/vfi-conversion.md before it can be imported as a LiteRT deployment pack.
 */
enum class VfiSourceKind {
    OFFICIAL_REPOSITORY,
    OFFICIAL_CHECKPOINT,
    COMMUNITY_MIRROR,
}

data class VfiSourceSpec(
    val modelId: VfiModelId,
    val repositoryUrl: String,
    val repositoryCommit: String,
    val checkpointUrl: String?,
    val fallbackUrl: String?,
    val sourceKind: VfiSourceKind,
    val license: String,
    val expectedArtifactName: String,
    val expectedSha256: String?,
    val deploymentReady: Boolean,
    val conversionRequired: Boolean,
    val notes: String,
)

object VfiSourceCatalog {
    /**
     * SHA-256 values below are the Hugging Face LFS object IDs for the pinned mirror archives.
     * They are only used when VFI_SOURCE_MODE=mirror is explicitly selected in the pull script.
     */
    val all: List<VfiSourceSpec> = listOf(
        VfiSourceSpec(
            modelId = VfiModelId.RIFE_V46,
            repositoryUrl = "https://github.com/hzwer/ECCV2022-RIFE",
            repositoryCommit = "5d8adbdd40e12c2c8f91930eff838aebe561c086",
            checkpointUrl = null,
            fallbackUrl = "https://huggingface.co/Bash2X/RIFE-Models/resolve/main/RIFE_v4.6.zip",
            sourceKind = VfiSourceKind.OFFICIAL_REPOSITORY,
            license = "MIT",
            expectedArtifactName = "RIFE_v4.6.zip",
            expectedSha256 = "9ca89704081b666c781c597a76e958f3b64ce2bc6129e9b6e53ec2e55bbbfe41",
            deploymentReady = false,
            conversionRequired = true,
            notes = "官方代码源可追溯到 ECCV2022-RIFE/Practical-RIFE。精确 v4.6 权重没有稳定的官方直链，镜像只作为显式 fallback。",
        ),
        VfiSourceSpec(
            modelId = VfiModelId.RIFE_V422_LITE,
            repositoryUrl = "https://github.com/hzwer/Practical-RIFE",
            repositoryCommit = "0ad9b77d61b63121219e605f0c00649ad05aeab0",
            checkpointUrl = "https://drive.google.com/uc?export=download&id=1Smy6gY7BkS_RzCjPCbMEy-TsX8Ma5B0R",
            fallbackUrl = "https://huggingface.co/Bash2X/RIFE-Models/resolve/main/RIFE_v4.22.lite.zip",
            sourceKind = VfiSourceKind.OFFICIAL_CHECKPOINT,
            license = "MIT",
            expectedArtifactName = "RIFE_v4.22.lite.zip",
            expectedSha256 = "5e123e7a9951940e607353906167a903443be4303ac091d6c6a35a43e35cf840",
            deploymentReady = false,
            conversionRequired = true,
            notes = "官方 Practical-RIFE README 提供 Google Drive 下载。镜像 SHA256 固定用于备用下载校验。",
        ),
        VfiSourceSpec(
            modelId = VfiModelId.IFRNET_S,
            repositoryUrl = "https://github.com/ltkong218/IFRNet",
            repositoryCommit = "b117bcafcf074b2de756b882f8a6ca02c3169bfe",
            checkpointUrl = "https://www.dropbox.com/sh/hrewbpedd2cgdp3/AADbEivu0-CKDQcHtKdMNJPJa?dl=0",
            fallbackUrl = null,
            sourceKind = VfiSourceKind.OFFICIAL_CHECKPOINT,
            license = "MIT",
            expectedArtifactName = "IFRNet_Vimeo90K.pth",
            expectedSha256 = null,
            deploymentReady = false,
            conversionRequired = true,
            notes = "官方 Dropbox 是共享目录而非稳定单文件 URL。首次拉取后必须把 SHA256 写入转换记录，再生成 ANVIL residual 包。",
        ),
    )

    fun get(modelId: VfiModelId): VfiSourceSpec = all.first { it.modelId == modelId }
}
