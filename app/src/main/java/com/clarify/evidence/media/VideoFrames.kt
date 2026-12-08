package com.clarify.evidence.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import kotlin.math.max

/** Pulls individual frames out of a video so they can be examined like a still image. */
object VideoFrames {

    /**
     * Returns the frame nearest [timeMs]. When [maxDimension] is set the frame is scaled down so a
     * 4K source does not allocate a full-size bitmap just to draw a preview.
     */
    @Suppress("DEPRECATION")
    fun frameAt(file: File, timeMs: Long, maxDimension: Int? = null): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(
                timeMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST
            )
            if (frame == null || maxDimension == null) {
                frame
            } else {
                scaleDown(frame, maxDimension)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleDown(source: Bitmap, maxDimension: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxDimension) return source
        val scale = maxDimension.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            source,
            max(1, (source.width * scale).toInt()),
            max(1, (source.height * scale).toInt()),
            true
        )
        if (scaled !== source) source.recycle()
        return scaled
    }
}
