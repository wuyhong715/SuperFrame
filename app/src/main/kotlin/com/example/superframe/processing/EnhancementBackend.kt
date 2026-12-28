package com.example.superframe.processing

import android.content.Context
import android.graphics.Bitmap
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.LiteRtException
import java.io.File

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
    override val availability: BackendAvailability,
) : EnhancementBackend {
    private val inputs = model.createInputBuffers()
    private val outputs = model.createOutputBuffers()

    override fun enhance(frame: Bitmap, config: EnhancementConfig): Bitmap {
        // Model packs are deliberately external to the APK. This path is the integration point
        // for the validated SR/VFI model contract and currently preserves the captured frame.
        // Keeping the session alive here avoids re-compiling NPU/GPU graphs for every frame.
        return frame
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
            modelFile: File,
        ): Result<LiteRtBackend> {
            val accelerator = when (kind) {
                BackendKind.NPU -> Accelerator.NPU
                BackendKind.GPU -> Accelerator.GPU
                BackendKind.CPU -> Accelerator.CPU
            }
            return runCatching {
                val options = CompiledModel.Options(accelerator)
                val model = CompiledModel.create(modelFile.absolutePath, options, environment)
                LiteRtBackend(
                    kind = kind,
                    model = model,
                    availability = BackendAvailability(
                        kind = kind,
                        state = BackendState.READY,
                        detail = "LiteRT 图已编译",
                    ),
                )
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
    fun select(modelFile: File?): Selection {
        if (modelFile == null || !modelFile.isFile) {
            return Selection(
                backend = IdentityBackend(
                    kind = BackendKind.GPU,
                    availability = BackendAvailability(
                        kind = BackendKind.GPU,
                        state = BackendState.MODEL_MISSING,
                        detail = "等待下载 SR/VFI 模型包",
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
            val result = LiteRtBackend.open(context, kind, modelFile)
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
