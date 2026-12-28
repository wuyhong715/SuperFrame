package com.example.superframe.processing

import android.graphics.Bitmap
import android.os.SystemClock

class FramePipeline(
    private val backend: EnhancementBackend,
    private val config: EnhancementConfig,
    interpolationBackend: FrameInterpolationBackend? = null,
) : AutoCloseable {
    private var frameCount = 0L
    private var totalInferenceMs = 0L
    private var previousInput: Bitmap? = null
    private var activeInterpolationBackend: FrameInterpolationBackend? = interpolationBackend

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

    /** Emits an interpolated midpoint followed by the newest content frame when VFI is ready. */
    fun processWithInterpolation(frame: Bitmap): List<ProcessedFrame> {
        val previous = previousInput
        previousInput = frame
        val vfi = activeInterpolationBackend
        if (!config.frameInterpolation || vfi == null || previous == null) {
            return listOf(process(frame))
        }
        if (previous.width != frame.width || previous.height != frame.height) {
            // Android 14 can resize a selected app window while projection remains active. Do
            // not disable VFI permanently just because one pair straddled that resize event.
            return listOf(process(frame))
        }
        if (!hasMeaningfulDifference(previous, frame)) {
            return listOf(process(frame))
        }
        val firstScoped = previous.cropForScope(config.frameInterpolationRegion)
        val secondScoped = frame.cropForScope(config.frameInterpolationRegion)
        val interpolatedScoped = runCatching { vfi.interpolate(firstScoped, secondScoped) }.getOrElse {
            if (firstScoped !== previous && !firstScoped.isRecycled) firstScoped.recycle()
            if (secondScoped !== frame && !secondScoped.isRecycled) secondScoped.recycle()
            activeInterpolationBackend = null
            vfi.close()
            return listOf(process(frame))
        }
        if (firstScoped !== previous && !firstScoped.isRecycled) firstScoped.recycle()
        if (secondScoped !== frame && !secondScoped.isRecycled) secondScoped.recycle()
        val averaged = averageFrame(previous, frame)
        val midpoint = averaged.overlayScoped(
            processed = interpolatedScoped,
            region = config.frameInterpolationRegion,
            intensity = config.frameInterpolationIntensity,
        )
        if (midpoint !== averaged && !averaged.isRecycled) averaged.recycle()
        return listOf(process(midpoint), process(frame))
    }

    override fun close() {
        activeInterpolationBackend?.close()
        backend.close()
    }

    private fun hasMeaningfulDifference(first: Bitmap, second: Bitmap): Boolean {
        val sampleWidth = 12
        val sampleHeight = 8
        var total = 0L
        var samples = 0
        for (y in 0 until sampleHeight) {
            for (x in 0 until sampleWidth) {
                val firstPixel = first.getPixel(first.width * (x + 1) / (sampleWidth + 1), first.height * (y + 1) / (sampleHeight + 1))
                val secondPixel = second.getPixel(second.width * (x + 1) / (sampleWidth + 1), second.height * (y + 1) / (sampleHeight + 1))
                total += kotlin.math.abs(((firstPixel ushr 16) and 0xff) - ((secondPixel ushr 16) and 0xff))
                total += kotlin.math.abs(((firstPixel ushr 8) and 0xff) - ((secondPixel ushr 8) and 0xff))
                total += kotlin.math.abs((firstPixel and 0xff) - (secondPixel and 0xff))
                samples += 3
            }
        }
        return total.toDouble() / samples >= 2.0
    }

    private fun averageFrame(first: Bitmap, second: Bitmap): Bitmap {
        val result = first.copy(Bitmap.Config.ARGB_8888, false)
        val canvas = android.graphics.Canvas(result)
        val paint = android.graphics.Paint().apply { alpha = 128 }
        canvas.drawBitmap(second, null, android.graphics.Rect(0, 0, result.width, result.height), paint)
        return result
    }
}

data class ProcessedFrame(
    val bitmap: Bitmap,
    val inferenceMs: Long,
    val averageInferenceMs: Long,
    val frameIndex: Long,
)
