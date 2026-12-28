package com.example.superframe.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

/**
 * Packs a pair of frames for the VFI graph. The native path uses a Vulkan compute shader for the
 * resize and RGBA packing. A Canvas path remains available for devices without Vulkan compute or
 * when the native library cannot be loaded.
 */
class VulkanPreprocessor {
    val usesVulkan: Boolean = VulkanNativeBridge.isAvailable

    fun prepare(first: Bitmap, second: Bitmap, width: Int, height: Int): PreparedPair {
        val rgbaFirst = first.toRgbaBytes()
        val rgbaSecond = second.toRgbaBytes()
        var usedVulkan = false
        val resized = if (VulkanNativeBridge.isAvailable) {
            runCatching {
                VulkanNativeBridge.resizePair(
                    rgbaFirst = rgbaFirst,
                    rgbaSecond = rgbaSecond,
                    sourceWidth = first.width,
                    sourceHeight = first.height,
                    targetWidth = width,
                    targetHeight = height,
                )
            }.onSuccess { usedVulkan = true }.getOrNull()
        } else {
            null
        } ?: resizePairCpu(first, second, width, height)
        return PreparedPair(resized, width, height, usedVulkan)
    }

    fun decodeFrame(rgb: ByteArray, width: Int, height: Int, outputWidth: Int, outputHeight: Int): Bitmap {
        require(rgb.size >= width * height * 3) { "VFI 输出大小不符合 RGB uint8 契约" }
        val pixels = IntArray(width * height)
        var index = 0
        pixels.indices.forEach { pixelIndex ->
            val red = rgb[index++].toInt() and 0xff
            val green = rgb[index++].toInt() and 0xff
            val blue = rgb[index++].toInt() and 0xff
            pixels[pixelIndex] = 0xff000000.toInt() or (red shl 16) or (green shl 8) or blue
        }
        val decoded = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        decoded.setPixels(pixels, 0, width, 0, 0, width, height)
        val result = Bitmap.createScaledBitmap(decoded, outputWidth, outputHeight, true)
        if (result !== decoded) decoded.recycle()
        return result
    }

    data class PreparedPair(
        val rgbaPair: ByteArray,
        val width: Int,
        val height: Int,
        val vulkan: Boolean,
    ) {
        fun toRgbPair(): ByteArray {
            val pixels = width * height
            val result = ByteArray(pixels * 3 * 2)
            var source = 0
            var destination = 0
            repeat(2) {
                repeat(pixels) {
                    result[destination++] = rgbaPair[source++]
                    result[destination++] = rgbaPair[source++]
                    result[destination++] = rgbaPair[source++]
                    source++
                }
            }
            return result
        }
    }

    private fun resizePairCpu(first: Bitmap, second: Bitmap, width: Int, height: Int): ByteArray {
        val firstResized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val secondResized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        Canvas(firstResized).drawBitmap(first, null, android.graphics.Rect(0, 0, width, height), paint)
        Canvas(secondResized).drawBitmap(second, null, android.graphics.Rect(0, 0, width, height), paint)
        val output = firstResized.toRgbaBytes() + secondResized.toRgbaBytes()
        firstResized.recycle()
        secondResized.recycle()
        return output
    }

    private fun Bitmap.toRgbaBytes(): ByteArray {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        val output = ByteArray(pixels.size * 4)
        var index = 0
        pixels.forEach { pixel ->
            output[index++] = ((pixel ushr 16) and 0xff).toByte()
            output[index++] = ((pixel ushr 8) and 0xff).toByte()
            output[index++] = (pixel and 0xff).toByte()
            output[index++] = ((pixel ushr 24) and 0xff).toByte()
        }
        return output
    }

    private object VulkanNativeBridge {
        val isAvailable: Boolean

        init {
            isAvailable = runCatching {
                System.loadLibrary("superframe_vulkan")
                nativeIsAvailable()
            }.getOrDefault(false)
        }

        external fun nativeIsAvailable(): Boolean

        external fun resizePair(
            rgbaFirst: ByteArray,
            rgbaSecond: ByteArray,
            sourceWidth: Int,
            sourceHeight: Int,
            targetWidth: Int,
            targetHeight: Int,
        ): ByteArray
    }
}
