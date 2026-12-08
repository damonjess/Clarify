package com.clarify.evidence.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.DecimalFormat

/**
 * The adjustment stack. These are display-time and export-time operations only: the stored
 * original is never rewritten, and every export records the exact values used.
 */
data class Adjustments(
    val brightness: Float = 0f,   // -1.0 .. 1.0
    val contrast: Float = 1f,     //  0.2 .. 2.0
    val saturation: Float = 1f,   //  0.0 .. 2.0
    val grayscale: Boolean = false,
    val invert: Boolean = false
) {
    val isNeutral: Boolean
        get() = brightness == 0f && contrast == 1f && saturation == 1f && !grayscale && !invert

    /** A stable, human-readable record of the settings, written into the operation log. */
    fun describe(): String {
        val f = DecimalFormat("0.00")
        return buildString {
            append("brightness ").append(f.format(brightness))
            append(", contrast ").append(f.format(contrast))
            append(", saturation ").append(f.format(saturation))
            if (grayscale) append(", grayscale on")
            if (invert) append(", invert on")
        }
    }
}

object Imaging {

    /**
     * Decodes a bitmap no larger than [maxDimension] on its long edge, so a 200 MP still does not
     * exhaust memory. EXIF rotation is applied so the picture is shown the right way up.
     */
    fun decode(file: File, maxDimension: Int = 2048): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= maxDimension) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null

        val rotation = runCatching {
            when (
                ExifInterface(file.absolutePath)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        if (rotation == 0f) return decoded
        val matrix = Matrix().apply { postRotate(rotation) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    fun colorMatrix(adjustments: Adjustments): ColorMatrix {
        val matrix = ColorMatrix()

        if (adjustments.grayscale) {
            matrix.setSaturation(0f)
        } else {
            matrix.setSaturation(adjustments.saturation)
        }

        val c = adjustments.contrast
        val offset = (1f - c) * 127.5f
        matrix.postConcat(
            ColorMatrix(
                floatArrayOf(
                    c, 0f, 0f, 0f, offset,
                    0f, c, 0f, 0f, offset,
                    0f, 0f, c, 0f, offset,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )

        val b = adjustments.brightness * 255f
        matrix.postConcat(
            ColorMatrix(
                floatArrayOf(
                    1f, 0f, 0f, 0f, b,
                    0f, 1f, 0f, 0f, b,
                    0f, 0f, 1f, 0f, b,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )

        if (adjustments.invert) {
            matrix.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        return matrix
    }

    /** Renders the adjustments into a new bitmap for export. The input bitmap is left untouched. */
    fun apply(source: Bitmap, adjustments: Adjustments): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix(adjustments))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }
}
