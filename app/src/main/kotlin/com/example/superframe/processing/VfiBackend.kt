package com.example.superframe.processing

import android.content.Context
import android.graphics.Bitmap
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer

interface FrameInterpolationBackend : AutoCloseable {
    val kind: BackendKind
    val availability: BackendAvailability

    fun interpolate(first: Bitmap, second: Bitmap): Bitmap
}

class LiteRtVfiBackend private constructor(
    override val kind: BackendKind,
    private val model: CompiledModel,
    private val spec: VfiModelSpec,
    private val inputs: List<TensorBuffer>,
    private val outputs: List<TensorBuffer>,
    private val preprocessor: VulkanPreprocessor,
    override val availability: BackendAvailability,
) : FrameInterpolationBackend {
    init {
        val warmup = ByteArray(spec.inputWidth * spec.inputHeight * spec.inputChannels)
        inputs.first().writeInt8(warmup)
        model.run(inputs, outputs)
        val output = outputs.first().readInt8()
        check(output.size == spec.inputWidth * spec.inputHeight * spec.outputChannels) {
            "${spec.displayName} 输出张量大小不匹配"
        }
    }

    override fun interpolate(first: Bitmap, second: Bitmap): Bitmap {
        require(first.width == second.width && first.height == second.height) {
            "VFI 输入帧尺寸必须一致"
        }
        val prepared = preprocessor.prepare(first, second, spec.inputWidth, spec.inputHeight)
        inputs.first().writeInt8(prepared.toRgbPair())
        model.run(inputs, outputs)
        val output = outputs.first().readInt8()
        return when (spec.outputKind) {
            VfiOutputKind.FRAME -> preprocessor.decodeFrame(
                output,
                spec.inputWidth,
                spec.inputHeight,
                first.width,
                first.height,
            )
            VfiOutputKind.RESIDUAL -> decodeResidual(output, prepared, first.width, first.height)
        }
    }

    private fun decodeResidual(
        residual: ByteArray,
        prepared: VulkanPreprocessor.PreparedPair,
        outputWidth: Int,
        outputHeight: Int,
    ): Bitmap {
        val base = ByteArray(spec.inputWidth * spec.inputHeight * 3)
        val pair = prepared.toRgbPair()
        var index = 0
        repeat(spec.inputWidth * spec.inputHeight) {
            base[index] = (((pair[index].toInt() and 0xff) + (pair[index + spec.inputWidth * spec.inputHeight * 3].toInt() and 0xff)) / 2).toByte()
            base[index + 1] = (((pair[index + 1].toInt() and 0xff) + (pair[index + spec.inputWidth * spec.inputHeight * 3 + 1].toInt() and 0xff)) / 2).toByte()
            base[index + 2] = (((pair[index + 2].toInt() and 0xff) + (pair[index + spec.inputWidth * spec.inputHeight * 3 + 2].toInt() and 0xff)) / 2).toByte()
            index += 3
        }
        repeat(base.size) { offset ->
            val delta = residual[offset].toInt()
            base[offset] = (base[offset].toInt() + delta).coerceIn(0, 255).toByte()
        }
        return preprocessor.decodeFrame(base, spec.inputWidth, spec.inputHeight, outputWidth, outputHeight)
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
            installedModel: InstalledVfiModel,
            preprocessor: VulkanPreprocessor = VulkanPreprocessor(),
        ): Result<LiteRtVfiBackend> {
            val accelerator = when (kind) {
                BackendKind.NPU -> Accelerator.NPU
                BackendKind.GPU -> Accelerator.GPU
                BackendKind.CPU -> Accelerator.CPU
            }
            return runCatching {
                val model = CompiledModel.create(
                    installedModel.file.absolutePath,
                    CompiledModel.Options(accelerator),
                    environment,
                )
                val inputs = mutableListOf<TensorBuffer>()
                val outputs = mutableListOf<TensorBuffer>()
                try {
                    inputs += model.createInputBuffers()
                    outputs += model.createOutputBuffers()
                    LiteRtVfiBackend(
                        kind = kind,
                        model = model,
                        spec = installedModel.spec,
                        inputs = inputs,
                        outputs = outputs,
                        preprocessor = preprocessor,
                        availability = BackendAvailability(
                            kind = kind,
                            state = BackendState.READY,
                            detail = "LiteRT ${installedModel.spec.displayName} · ${if (preprocessor.usesVulkan) "Vulkan 预处理" else "CPU 预处理"}",
                        ),
                    )
                } catch (error: Throwable) {
                    (inputs + outputs).forEach { it.close() }
                    model.close()
                    throw error
                }
            }.recoverCatching { error ->
                throw LiteRtBackendException(kind, error)
            }
        }
    }
}

class VfiBackendSelector(private val context: Context) {
    fun select(installedModel: InstalledVfiModel?): Selection {
        if (installedModel == null || !installedModel.file.isFile) {
            return Selection(null, emptyList())
        }
        val attempts = mutableListOf<BackendAvailability>()
        for (kind in BackendSelector.preferredBackends) {
            val result = LiteRtVfiBackend.open(context, kind, installedModel)
            result.onSuccess { backend ->
                attempts += backend.availability
                return Selection(backend, attempts.toList())
            }.onFailure { error ->
                attempts += BackendAvailability(kind, BackendState.UNSUPPORTED, error.message.orEmpty())
            }
        }
        return Selection(null, attempts)
    }

    data class Selection(
        val backend: FrameInterpolationBackend?,
        val attempts: List<BackendAvailability>,
    )
}
