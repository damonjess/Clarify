package com.clarify.evidence.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max

object Imaging {

    /** Long edge used for screen previews. Keeps every filter pass responsive on a phone. */
    const val PREVIEW_MAX_DIMENSION = 1280

    /** Long edge used when rendering an export. Bounds the pixel buffers the filter chain needs. */
    const val EXPORT_MAX_DIMENSION = 4096

    /**
     * Decodes a bitmap no larger than [maxDimension] on its long edge, so a 200 MP still does not
     * exhaust memory. EXIF rotation is applied so the picture is shown the right way up.
     *
     * [samplingCeiling] is the largest long edge the decoder may allocate before the precise final
     * scale. Previewing may decode at up to twice the target for a sharper result; exports pass the
     * bound itself so the pixel buffers stay inside the export memory budget.
     */
    fun decode(
        file: File,
        maxDimension: Int = 2048,
        samplingCeiling: Int = maxDimension * 2
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val ceiling = samplingCeiling.coerceAtLeast(maxDimension)
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > ceiling) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null

        // Sampling only halves, so finish with one precise scale to the working bound.
        val longest = maxOf(decoded.width, decoded.height)
        val fitted = if (longest > maxDimension) {
            val scale = maxDimension.toFloat() / longest
            Bitmap.createScaledBitmap(
                decoded,
                max(1, (decoded.width * scale).toInt()),
                max(1, (decoded.height * scale).toInt()),
                true
            )
        } else {
            decoded
        }
        if (fitted !== decoded) decoded.recycle()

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

        if (rotation == 0f) return fitted
        val matrix = Matrix().apply { postRotate(rotation) }
        val rotated = Bitmap.createBitmap(fitted, 0, 0, fitted.width, fitted.height, matrix, true)
        if (rotated !== fitted) fitted.recycle()
        return rotated
    }
}
