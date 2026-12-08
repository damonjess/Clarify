package com.clarify.evidence.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File

/** Pulls individual frames out of a video so they can be examined like a still image. */
object VideoFrames {

    @Suppress("DEPRECATION")
    fun frameAt(file: File, timeMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(
                timeMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
