package com.example.superframe.processing

import android.content.Context
import android.graphics.Bitmap
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer

/** The two product-facing acceleration modes. CPU is kept only as an emergency diagnostic path. */
enum class BackendKind(val label: String) {
    NPU("NPU"),
    GPU("GPU"),
    CPU("CPU 兼容")
}

enum class BackendState {
    READY,
    MODEL_MISSING,
    UNSUPPORTED,
    FAILED
}

data class BackendAvailability(
    val kind: BackendKind,
    val state: BackendState,
    val detail: String,
)

data class EnhancementConfig(
    val superResolution: Boolean = true,
    val frameInterpolation: Boolean = true,
    val inputWidth: Int = 1280,
    val inputHeight: Int = 720,
    val superResolutionRegion: EnhancementRegion = EnhancementRegion.FULL_FRAME,
    val frameInterpolationRegion: EnhancementRegion = EnhancementRegion.FULL_FRAME,
    val superResolutionIntensity: Int = 85,
    val frameInterpolationIntensity: Int = 100,
)

interface EnhancementBackend : AutoCloseable {
    val kind: BackendKind
    val availability: BackendAvailability

    /**
     * Processes one frame when a compatible model pack is installed. The prototype uses an
     * identity result until the model pack is installed, so capture and display can be validated
     * independently of model licensing and vendor coverage.
     */
    fun enhance(frame: Bitmap, config: EnhancementConfig): Bitmap
}

class IdentityBackend(
    override val kind: BackendKind,
    override val availability: BackendAvailability,
) : EnhancementBackend {
    override fun enhance(frame: Bitmap, config: EnhancementConfig): Bitmap = frame
    override fun close() = Unit
}

class LiteRtBackend private constructor(
    override val kind: BackendKind,
    private val model: CompiledModel,
    private val modelSpec: P0ModelSpec,
    private val inputs: List<TensorBuffer>,
    private val outputs: List<TensorBuffer>,
    override val availability: BackendAvailability,
) : EnhancementBackend {
    private val preprocessor = SrBitmapPreprocessor(modelSpec)

    init {
        try {
            // Compile and execute once before the first captured frame. This moves graph setup out
            // of the preview's first-frame latency while keeping buffers confined to the capture
            // thread.
            val warmup = ByteArray(modelSpec.inputSize * modelSpec.inputSize * 3)
            inputs.first().writeInt8(warmup)
            model.run(inputs, outputs)
            val warmupOutput = outputs.first().readInt8()
            check(warmupOutput.size == modelSpec.outputSize * modelSpec.outputSize * 3) {
                "${modelSpec.displayName} 输出张量大小不匹配"
            }
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    override fun enhance(frame: Bitmap, config: EnhancementConfig): Bitmap {
        if (!config.superResolution) return frame
        val scopedFrame = frame.cropForScope(config.superResolutionRegion)
        val encoded = preprocessor.encode(scopedFrame)
        inputs.first().writeInt8(encoded.rgb)
        model.run(inputs, outputs)
        val output = outputs.first().readInt8()
        val processed = preprocessor.decode(output, encoded, scopedFrame.width, scopedFrame.height)
        if (scopedFrame !== frame && !scopedFrame.isRecycled) scopedFrame.recycle()
        return frame.overlayScoped(
            processed = processed,
            region = config.superResolutionRegion,
            intensity = config.superResolutionIntensity,
        )
    }

    override fun close() {
        (inputs + outputs).forEach { it.close() }
        model.close()
    }

    companion object {
        private val environment by lazy { Environment.create() }

        fun open(
            context: Context,
            kind: BackendKind,
            installedModel: InstalledModel,
        ): Result<LiteRtBackend> {
            val accelerator = when (kind) {
                BackendKind.NPU -> Accelerator.NPU
                BackendKind.GPU -> Accelerator.GPU
                BackendKind.CPU -> Accelerator.CPU
            }
            return runCatching {
                val options = CompiledModel.Options(accelerator)
                val compiledModel = CompiledModel.create(installedModel.file.absolutePath, options, environment)
                val inputs = mutableListOf<TensorBuffer>()
                val outputs = mutableListOf<TensorBuffer>()
                try {
                    inputs += compiledModel.createInputBuffers()
                    outputs += compiledModel.createOutputBuffers()
                    LiteRtBackend(
                        kind = kind,
                        model = compiledModel,
                        modelSpec = installedModel.spec,
                        inputs = inputs,
                        outputs = outputs,
                        availability = BackendAvailability(
                            kind = kind,
                            state = BackendState.READY,
                            detail = "LiteRT ${installedModel.spec.displayName} 图已编译",
                        ),
                    )
                } catch (error: Throwable) {
                    (inputs + outputs).forEach { it.close() }
                    compiledModel.close()
                    throw error
                }
            }.recoverCatching { error ->
                throw LiteRtBackendException(kind, error)
            }
        }
    }
}

class LiteRtBackendException(
    val backendKind: BackendKind,
    cause: Throwable,
) : RuntimeException("${backendKind.label} 后端不可用: ${cause.message ?: cause::class.simpleName}", cause)

class BackendSelector(private val context: Context) {
    fun select(installedModel: InstalledModel?): Selection {
        if (installedModel == null || !installedModel.file.isFile) {
            return Selection(
                backend = IdentityBackend(
                    kind = BackendKind.GPU,
                    availability = BackendAvailability(
                        kind = BackendKind.GPU,
                        state = BackendState.MODEL_MISSING,
                        detail = "等待导入 P0 SR 模型包",
                    ),
                ),
                attempts = listOf(
                    BackendAvailability(BackendKind.NPU, BackendState.MODEL_MISSING, "模型包未安装"),
                    BackendAvailability(BackendKind.GPU, BackendState.MODEL_MISSING, "模型包未安装"),
                ),
            )
        }

        val attempts = mutableListOf<BackendAvailability>()
        for (kind in preferredBackends) {
            val result = LiteRtBackend.open(context, kind, installedModel)
            result.onSuccess { backend ->
                attempts += backend.availability
                return Selection(backend, attempts.toList())
            }.onFailure { error ->
                attempts += BackendAvailability(kind, BackendState.UNSUPPORTED, error.message.orEmpty())
            }
        }
        return Selection(
            backend = IdentityBackend(
                kind = BackendKind.GPU,
                availability = BackendAvailability(
                    BackendKind.GPU,
                    BackendState.FAILED,
                    "NPU/GPU 均不可用，当前仅显示原始帧",
                ),
            ),
            attempts = attempts,
        )
    }

    data class Selection(
        val backend: EnhancementBackend,
        val attempts: List<BackendAvailability>,
    )

    companion object {
        val preferredBackends: List<BackendKind> = listOf(BackendKind.NPU, BackendKind.GPU)
    }
}
