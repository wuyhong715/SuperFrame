package com.example.superframe.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.roundToInt

internal fun Bitmap.scopeRect(region: EnhancementRegion): Rect {
    val width = (width * region.fraction).roundToInt().coerceIn(1, width)
    val height = (height * region.fraction).roundToInt().coerceIn(1, height)
    return Rect(
        (this.width - width) / 2,
        (this.height - height) / 2,
        (this.width + width) / 2,
        (this.height + height) / 2,
    )
}

internal fun Bitmap.cropForScope(region: EnhancementRegion): Bitmap {
    val rect = scopeRect(region)
    return Bitmap.createBitmap(this, rect.left, rect.top, rect.width(), rect.height())
}

internal fun Bitmap.overlayScoped(
    processed: Bitmap,
    region: EnhancementRegion,
    intensity: Int,
): Bitmap {
    if (region == EnhancementRegion.FULL_FRAME && intensity >= 100) return processed
    val result = copy(Bitmap.Config.ARGB_8888, false)
    val destination = if (region == EnhancementRegion.FULL_FRAME) {
        Rect(0, 0, width, height)
    } else {
        scopeRect(region)
    }
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        alpha = intensity.coerceIn(0, 100) * 255 / 100
    }
    Canvas(result).drawBitmap(processed, null, destination, paint)
    processed.recycleIfDifferent(result)
    return result
}

private fun Bitmap.recycleIfDifferent(other: Bitmap) {
    if (this !== other && !isRecycled) recycle()
}
