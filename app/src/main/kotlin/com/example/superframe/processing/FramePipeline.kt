package com.example.superframe.processing

import android.graphics.Bitmap
import android.os.SystemClock

class FramePipeline(
    private val backend: EnhancementBackend,
    private val config: EnhancementConfig,
) : AutoCloseable {
    private var frameCount = 0L
    private var totalInferenceMs = 0L

    fun process(frame: Bitmap): ProcessedFrame {
        val start = SystemClock.elapsedRealtime()
        val enhanced = backend.enhance(frame, config)
        val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
        frameCount += 1
        totalInferenceMs += elapsed
        return ProcessedFrame(
            bitmap = enhanced,
            inferenceMs = elapsed,
            averageInferenceMs = if (frameCount == 0L) 0L else totalInferenceMs / frameCount,
            frameIndex = frameCount,
        )
    }

    override fun close() = backend.close()
}

data class ProcessedFrame(
    val bitmap: Bitmap,
    val inferenceMs: Long,
    val averageInferenceMs: Long,
    val frameIndex: Long,
)
