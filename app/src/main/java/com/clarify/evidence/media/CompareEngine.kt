package com.clarify.evidence.media

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Pixel comparison support. Difference is an absolute per-channel difference, amplified and
 * clamped: black means identical, brighter means a larger change. It is a visual aid, not a
 * measure of evidential dissimilarity.
 */
object CompareEngine {

    /** Returns a difference bitmap, or null when the two frames do not share dimensions. */
    fun difference(source: Bitmap, output: Bitmap, gain: Float): Bitmap? {
        if (source.width != output.width || source.height != output.height) return null
        if (source.width <= 0 || source.height <= 0) return null
        val count = source.width * source.height
        val a = IntArray(count)
        val b = IntArray(count)
        source.getPixels(a, 0, source.width, 0, 0, source.width, source.height)
        output.getPixels(b, 0, output.width, 0, 0, output.width, output.height)
        val pixels = differencePixels(a, b, gain) ?: return null
        return Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        }
    }

    /** Pure core of [difference], kept separate so it can be tested on the JVM. */
    internal fun differencePixels(source: IntArray, output: IntArray, gain: Float): IntArray? {
        if (source.size != output.size) return null
        val factor = if (gain.isFinite()) gain.coerceIn(0.25f, 32f) else 4f
        val result = IntArray(source.size)
        for (index in source.indices) {
            val a = source[index]
            val b = output[index]
            val red = ((abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) * factor).toInt())
                .coerceIn(0, 255)
            val green = ((abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) * factor).toInt())
                .coerceIn(0, 255)
            val blue = ((abs((a and 0xFF) - (b and 0xFF)) * factor).toInt())
                .coerceIn(0, 255)
            result[index] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
        }
        return result
    }
}
