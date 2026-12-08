package com.clarify.evidence.media

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A reviewer annotation. Coordinates are normalized to the displayed image (0..1), so an
 * annotation survives preview scaling and different screen sizes. They are overlays: they never
 * change the evidence pixels and are not part of the filter chain.
 */
enum class AnnotationKind(val label: String) {
    ARROW("Arrow"),
    BOX("Box"),
    TEXT("Text"),
    MEASURE("Measure");

    companion object {
        fun fromName(name: String): AnnotationKind? = values().firstOrNull { it.name == name }
    }
}

data class Annotation(
    val id: String,
    val kind: AnnotationKind,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val text: String = "",
    /** Video frame this mark belongs to; null for stills and for exhibit-wide marks. */
    val frameMs: Long? = null
) {
    /** Length of a measure/arrow in preview pixels at the given image dimensions. */
    fun lengthPx(width: Int, height: Int): Float {
        if (width <= 0 || height <= 0) return 0f
        val dx = (endX - startX) * width
        val dy = (endY - startY) * height
        return hypot(dx, dy)
    }

    /** A compact, report-safe description that does not imply calibrated world units. */
    fun summary(width: Int, height: Int): String = when (kind) {
        AnnotationKind.ARROW ->
            "Arrow from ${percent(startX)}, ${percent(startY)} to ${percent(endX)}, ${percent(endY)}"
        AnnotationKind.BOX ->
            "Box from ${percent(startX)}, ${percent(startY)} to ${percent(endX)}, ${percent(endY)}"
        AnnotationKind.TEXT ->
            "Label \"${text.ifBlank { "(empty)" }}\" at ${percent(startX)}, ${percent(startY)}"
        AnnotationKind.MEASURE ->
            "Measure ${lengthPx(width, height).roundToInt()} px from " +
                "${percent(startX)}, ${percent(startY)} to ${percent(endX)}, ${percent(endY)}"
    }

    private fun percent(value: Float): String = "${(value.coerceIn(0f, 1f) * 100f).roundToInt()}%"

    /** True when this mark belongs to the frame nearest [currentMs]. Still marks always match. */
    fun isOnFrame(currentMs: Long, frameRate: Double?): Boolean {
        val mark = frameMs ?: return true
        val tolerance = if (frameRate != null && frameRate > 0.5) {
            (1000.0 / frameRate / 2.0).toLong().coerceAtLeast(5L)
        } else {
            20L
        }
        return abs(mark - currentMs) <= tolerance
    }
}
