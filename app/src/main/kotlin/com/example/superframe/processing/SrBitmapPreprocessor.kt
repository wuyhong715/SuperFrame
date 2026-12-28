package com.example.superframe.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.roundToInt

/** Converts a screen frame to and from the fixed RGB uint8 QuickSRNet contract. */
internal class SrBitmapPreprocessor(private val spec: P0ModelSpec) {
    private val inputSize = spec.inputSize
    private val outputSize = spec.outputSize

    fun encode(frame: Bitmap): EncodedFrame {
        require(frame.width > 0 && frame.height > 0) { "输入帧尺寸无效" }
        val scale = minOf(inputSize.toFloat() / frame.width, inputSize.toFloat() / frame.height)
        val scaledWidth = (frame.width * scale).roundToInt().coerceIn(1, inputSize)
        val scaledHeight = (frame.height * scale).roundToInt().coerceIn(1, inputSize)
        val offsetX = (inputSize - scaledWidth) / 2
        val offsetY = (inputSize - scaledHeight) / 2

        val letterboxed = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
        Canvas(letterboxed).drawColor(Color.BLACK)
        Canvas(letterboxed).drawBitmap(
            frame,
            null,
            android.graphics.Rect(offsetX, offsetY, offsetX + scaledWidth, offsetY + scaledHeight),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        val pixels = IntArray(inputSize * inputSize)
        letterboxed.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        letterboxed.recycle()

        val rgb = ByteArray(inputSize * inputSize * 3)
        var index = 0
        pixels.forEach { pixel ->
            rgb[index++] = ((pixel ushr 16) and 0xff).toByte()
            rgb[index++] = ((pixel ushr 8) and 0xff).toByte()
            rgb[index++] = (pixel and 0xff).toByte()
        }
        return EncodedFrame(rgb, offsetX, offsetY, scaledWidth, scaledHeight)
    }

    fun decode(rgb: ByteArray, encoded: EncodedFrame, outputWidth: Int, outputHeight: Int): Bitmap {
        require(rgb.size >= outputSize * outputSize * 3) {
            "模型输出大小不符合 ${outputSize}×${outputSize} RGB uint8 契约"
        }
        val pixels = IntArray(outputSize * outputSize)
        var index = 0
        pixels.indices.forEach { pixelIndex ->
            val red = rgb[index++].toInt() and 0xff
            val green = rgb[index++].toInt() and 0xff
            val blue = rgb[index++].toInt() and 0xff
            pixels[pixelIndex] = 0xff000000.toInt() or (red shl 16) or (green shl 8) or blue
        }
        val upscaled = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
        upscaled.setPixels(pixels, 0, outputSize, 0, 0, outputSize, outputSize)

        val cropLeft = (encoded.offsetX * outputSize / inputSize).coerceIn(0, outputSize - 1)
        val cropTop = (encoded.offsetY * outputSize / inputSize).coerceIn(0, outputSize - 1)
        val cropWidth = (encoded.scaledWidth * outputSize / inputSize)
            .coerceIn(1, outputSize - cropLeft)
        val cropHeight = (encoded.scaledHeight * outputSize / inputSize)
            .coerceIn(1, outputSize - cropTop)
        val cropped = Bitmap.createBitmap(upscaled, cropLeft, cropTop, cropWidth, cropHeight)
        if (cropped !== upscaled) upscaled.recycle()
        val result = Bitmap.createScaledBitmap(cropped, outputWidth, outputHeight, true)
        if (result !== cropped) cropped.recycle()
        return result
    }

    data class EncodedFrame(
        val rgb: ByteArray,
        val offsetX: Int,
        val offsetY: Int,
        val scaledWidth: Int,
        val scaledHeight: Int,
    )
}
