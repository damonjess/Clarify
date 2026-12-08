package com.clarify.evidence.media

import android.graphics.Bitmap
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The groups used by the filter library, in the order they are shown. */
enum class FilterCategory(val label: String) {
    ADJUST("Adjust"),
    CORRECT("Correct"),
    FILTER("Filter")
}

/**
 * One parameter of a filter. Everything is stored as a Float so the whole chain can be written to
 * JSON without a special case for every control; choices are stored as the selected index.
 */
data class FilterParam(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val step: Float = 1f,
    val decimals: Int = 0,
    val unit: String = "",
    val choices: List<String> = emptyList()
) {
    val isChoice: Boolean get() = choices.isNotEmpty()

    /** Snaps a raw value to the allowed range and step. */
    fun clamp(value: Float): Float {
        if (!value.isFinite()) return default
        if (isChoice) return value.roundToInt().coerceIn(0, choices.lastIndex).toFloat()
        val stepped = min + ((value.coerceIn(min, max) - min) / step).roundToInt() * step
        return stepped.coerceIn(min, max)
    }

    fun format(value: Float): String {
        if (isChoice) return choices.getOrElse(value.roundToInt()) { "—" }
        return String.format(Locale.US, "%.${decimals}f%s", value, unit)
    }
}

/**
 * Every process in Clarify is a filter, in the same way professional forensic suites model
 * adjustments. A filter is placed on a chain, configured, disabled, moved or removed at any time;
 * the stored original is never touched.
 */
enum class FilterType(
    val label: String,
    val category: FilterCategory,
    val blurb: String,
    val params: List<FilterParam>
) {
    BRIGHTNESS_CONTRAST(
        label = "Brightness / Contrast",
        category = FilterCategory.ADJUST,
        blurb = "Linear lift on every channel, with contrast pivoting around mid-grey.",
        params = listOf(
            FilterParam("brightness", "Brightness", -100f, 100f, 0f, 1f, 0, ""),
            FilterParam("contrast", "Contrast", -100f, 100f, 0f, 1f, 0, "")
        )
    ),
    EXPOSURE(
        label = "Exposure",
        category = FilterCategory.ADJUST,
        blurb = "Scales the whole frame in photographic stops (EV). One stop doubles the pixel values.",
        params = listOf(
            FilterParam("ev", "Exposure", -3f, 3f, 0f, 0.1f, 1, " EV")
        )
    ),
    WHITE_BALANCE(
        label = "White Balance",
        category = FilterCategory.ADJUST,
        blurb = "Warms or cools the frame and moves the green/magenta axis without clipping highlights first.",
        params = listOf(
            FilterParam("temperature", "Temperature", -100f, 100f, 0f, 1f, 0, ""),
            FilterParam("tint", "Tint", -100f, 100f, 0f, 1f, 0, "")
        )
    ),
    SATURATION(
        label = "Saturation",
        category = FilterCategory.ADJUST,
        blurb = "Scales colour away from its luminance. 0% is monochrome, 100% is unchanged.",
        params = listOf(
            FilterParam("saturation", "Saturation", 0f, 300f, 100f, 1f, 0, "%")
        )
    ),
    LEVELS(
        label = "Levels",
        category = FilterCategory.ADJUST,
        blurb = "Maps a black and white point onto the full range, then applies a gamma curve between them.",
        params = listOf(
            FilterParam("black", "Black point", 0f, 100f, 0f, 1f, 0, "%"),
            FilterParam("white", "White point", 0f, 100f, 100f, 1f, 0, "%"),
            FilterParam("gamma", "Gamma", 0.2f, 3f, 1f, 0.01f, 2, "")
        )
    ),
    SMART_ADJUST(
        label = "Smart Adjust",
        category = FilterCategory.ADJUST,
        blurb = "Finds the 0.5% and 99.5% luminance of the frame and stretches that range toward black and white. Strength blends the result with the input.",
        params = listOf(
            FilterParam("strength", "Strength", 0f, 100f, 100f, 1f, 0, "%"),
            FilterParam("balance", "Balance", -100f, 100f, 0f, 1f, 0, "")
        )
    ),
    UNSHARP(
        label = "Unsharp Mask",
        category = FilterCategory.CORRECT,
        blurb = "Adds back the detail removed by a box blur. Raise the threshold to leave flat areas and noise alone.",
        params = listOf(
            FilterParam("radius", "Radius", 1f, 10f, 2f, 1f, 0, " px"),
            FilterParam("amount", "Amount", 0f, 300f, 100f, 1f, 0, "%"),
            FilterParam("threshold", "Threshold", 0f, 64f, 0f, 1f, 0, "")
        )
    ),
    DENOISE(
        label = "Denoise",
        category = FilterCategory.CORRECT,
        blurb = "A box-blur average blended back over the frame to suppress grain in dim footage.",
        params = listOf(
            FilterParam("radius", "Radius", 1f, 5f, 1f, 1f, 0, " px"),
            FilterParam("strength", "Strength", 0f, 100f, 100f, 1f, 0, "%")
        )
    ),
    ROTATE(
        label = "Rotate / Flip",
        category = FilterCategory.CORRECT,
        blurb = "Re-orients the frame without resampling. Pixel positions move; pixel values are unchanged.",
        params = listOf(
            FilterParam(
                "mode", "Mode", 0f, 5f, 0f, 1f, 0, "",
                choices = listOf(
                    "None", "90° clockwise", "180°", "90° counter-clockwise",
                    "Flip horizontal", "Flip vertical"
                )
            )
        )
    ),
    GRAYSCALE(
        label = "Grayscale",
        category = FilterCategory.FILTER,
        blurb = "Replaces every pixel with its Rec. 601 luminance so shape and tone can be judged without colour.",
        params = emptyList()
    ),
    INVERT(
        label = "Invert",
        category = FilterCategory.FILTER,
        blurb = "Reverses the tonal scale. Useful for reading dark backgrounds and as a check on your own judgement.",
        params = emptyList()
    ),
    EDGE_DETECT(
        label = "Edge Detect",
        category = FilterCategory.FILTER,
        blurb = "A Sobel operator on luminance, showing where pixel values change sharply.",
        params = listOf(
            FilterParam("gain", "Gain", 1f, 10f, 3f, 0.5f, 1, "×")
        )
    ),
    POSTERIZE(
        label = "Posterize",
        category = FilterCategory.FILTER,
        blurb = "Quantises each channel to a fixed number of levels, making banding and compression artefacts easier to see.",
        params = listOf(
            FilterParam("levels", "Levels", 2f, 32f, 8f, 1f, 0, "")
        )
    ),
    PIXELATE(
        label = "Pixelate",
        category = FilterCategory.FILTER,
        blurb = "Averages square blocks of pixels, useful for showing what an area can and cannot resolve. It is not a certified redaction.",
        params = listOf(
            FilterParam("block", "Block size", 2f, 64f, 16f, 1f, 0, " px")
        )
    );

    fun defaults(): Map<String, Float> = params.associate { it.key to it.default }

    companion object {
        /** Looks a filter type up by its persisted name, ignoring unknown entries. */
        fun fromName(name: String): FilterType? = values().firstOrNull { it.name == name }
    }
}

/** One configured filter on a chain. */
data class FilterInstance(
    val id: String,
    val type: FilterType,
    val enabled: Boolean = true,
    val params: Map<String, Float> = type.defaults()
) {
    fun value(param: FilterParam): Float = params[param.key] ?: param.default

    /** All parameter values, for the report and the operation log. */
    fun describe(): String = buildString {
        append(type.label)
        if (type.params.isNotEmpty()) {
            append(" (")
            type.params.forEachIndexed { index, param ->
                if (index > 0) append(", ")
                append(param.label).append(' ').append(param.format(value(param)))
            }
            append(')')
        }
    }

    /** Only the values that differ from the defaults, for the dense chain UI. */
    fun changedSummary(): String {
        if (type.params.isEmpty()) return "No parameters"
        val changed = type.params.filter { abs(value(it) - it.default) > 0.0001f }
        if (changed.isEmpty()) return "Default settings"
        return changed.joinToString(" · ") { "${it.label} ${it.format(value(it))}" }
    }

    companion object {
        fun create(type: FilterType): FilterInstance =
            FilterInstance(UUID.randomUUID().toString(), type)
    }
}

/** A mutable ARGB pixel buffer. One instance is reused through point filters to bound memory. */
internal class Frame(val width: Int, val height: Int, val pixels: IntArray)

/**
 * Runs a chain of filters over a bitmap. Nothing here writes to disk and nothing touches the
 * stored original: the output is a fresh bitmap.
 *
 * The implementation is deliberately plain integer maths so the result is deterministic and the
 * operations can be described exactly in a report. Spatial filters use a separable box kernel;
 * nothing is generated, hallucinated or pulled from another frame.
 */
object FilterEngine {

    private const val ALPHA_MASK = -0x1000000 // 0xFF000000
    private const val SPATIAL_REFERENCE_LONG_EDGE = 1440f

    fun render(source: Bitmap, chain: List<FilterInstance>): Bitmap {
        val frame = Frame(
            source.width,
            source.height,
            IntArray(source.width * source.height).also { pixels ->
                source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            }
        )
        return toBitmap(apply(frame, chain))
    }

    /**
     * Runs the chain in place over [input]. The input buffer is consumed, so callers must hand over
     * ownership of the frame; the app only does this through [render].
     */
    internal fun apply(input: Frame, chain: List<FilterInstance>): Frame {
        var frame = input
        for (filter in chain) {
            if (!filter.enabled) continue
            frame = applyFilter(frame, filter)
        }
        return frame
    }

    private fun toBitmap(frame: Frame): Bitmap =
        Bitmap.createBitmap(frame.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)

    private fun applyFilter(frame: Frame, filter: FilterInstance): Frame {
        val p = filter.params
        return when (filter.type) {
            FilterType.BRIGHTNESS_CONTRAST -> {
                val brightness = (p["brightness"] ?: 0f) / 100f * 255f
                val contrast = 1f + (p["contrast"] ?: 0f) / 100f
                applyLut(
                    frame,
                    lut256 { value -> (value - 128f) * contrast + 128f + brightness }
                )
                frame
            }

            FilterType.EXPOSURE -> {
                val gain = 2f.pow(p["ev"] ?: 0f)
                applyLut(frame, lut256 { value -> value * gain })
                frame
            }

            FilterType.WHITE_BALANCE -> {
                val temperature = (p["temperature"] ?: 0f) / 100f
                val tint = (p["tint"] ?: 0f) / 100f
                val redGain = 1f + 0.35f * temperature
                val greenGain = 1f - 0.25f * tint
                val blueGain = 1f - 0.35f * temperature
                applyChannelLuts(
                    frame,
                    lut256 { value -> value * redGain },
                    lut256 { value -> value * greenGain },
                    lut256 { value -> value * blueGain }
                )
                frame
            }

            FilterType.SATURATION -> {
                val saturation = (p["saturation"] ?: 100f) / 100f
                val pixels = frame.pixels
                for (i in pixels.indices) {
                    val argb = pixels[i]
                    val r = (argb shr 16) and 0xFF
                    val g = (argb shr 8) and 0xFF
                    val b = argb and 0xFF
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    val nr = (luma + (r - luma) * saturation).roundToInt().coerceIn(0, 255)
                    val ng = (luma + (g - luma) * saturation).roundToInt().coerceIn(0, 255)
                    val nb = (luma + (b - luma) * saturation).roundToInt().coerceIn(0, 255)
                    pixels[i] = (argb and ALPHA_MASK) or (nr shl 16) or (ng shl 8) or nb
                }
                frame
            }

            FilterType.LEVELS -> {
                val black = ((p["black"] ?: 0f) / 100f * 255f).coerceIn(0f, 254f)
                val white = ((p["white"] ?: 100f) / 100f * 255f).coerceIn(black + 1f, 255f)
                val gamma = (p["gamma"] ?: 1f).coerceAtLeast(0.01f)
                applyLut(
                    frame,
                    lut256 { value ->
                        val normalised = ((value - black) / (white - black)).coerceIn(0f, 1f)
                        normalised.pow(1f / gamma) * 255f
                    }
                )
                frame
            }

            FilterType.SMART_ADJUST -> {
                smartAdjust(frame, p["strength"] ?: 100f, p["balance"] ?: 0f)
                frame
            }

            FilterType.UNSHARP -> {
                unsharpMask(
                    frame,
                    radius = scaledRadius(p["radius"] ?: 2f, frame, 1),
                    amount = (p["amount"] ?: 100f) / 100f,
                    threshold = p["threshold"] ?: 0f
                )
                frame
            }

            FilterType.DENOISE -> {
                denoise(
                    frame,
                    radius = scaledRadius(p["radius"] ?: 1f, frame, 1),
                    strength = (p["strength"] ?: 100f) / 100f
                )
                frame
            }

            FilterType.ROTATE -> rotateFrame(frame, (p["mode"] ?: 0f).roundToInt().coerceIn(0, 5))

            FilterType.GRAYSCALE -> {
                val pixels = frame.pixels
                for (i in pixels.indices) {
                    val argb = pixels[i]
                    val luma = lumaOf(argb)
                    pixels[i] = (argb and ALPHA_MASK) or (luma shl 16) or (luma shl 8) or luma
                }
                frame
            }

            FilterType.INVERT -> {
                applyLut(frame, IntArray(256) { 255 - it })
                frame
            }

            FilterType.EDGE_DETECT -> edgeDetect(frame, p["gain"] ?: 3f)

            FilterType.POSTERIZE -> {
                val levels = (p["levels"] ?: 8f).roundToInt().coerceIn(2, 32)
                val denominator = (levels - 1).toFloat()
                applyLut(
                    frame,
                    IntArray(256) { value ->
                        (floor(value / 255f * denominator + 0.5f) / denominator * 255f)
                            .roundToInt().coerceIn(0, 255)
                    }
                )
                frame
            }

            FilterType.PIXELATE -> pixelate(frame, scaledRadius(p["block"] ?: 16f, frame, 2))
        }
    }

    // ---------- point operations ----------

    /**
     * Spatial parameters are quoted at a 1440 px reference long edge. Scaling them with the render
     * size keeps a 2 px radius looking the same in the 1280 px preview and a 3000 px export.
     */
    private fun scaledRadius(value: Float, frame: Frame, minimum: Int): Int =
        (value * max(frame.width, frame.height) / SPATIAL_REFERENCE_LONG_EDGE)
            .roundToInt()
            .coerceAtLeast(minimum)
            .coerceAtMost(256)

    private fun lut256(transform: (Int) -> Float): IntArray =
        IntArray(256) { transform(it).roundToInt().coerceIn(0, 255) }

    private fun applyLut(frame: Frame, lut: IntArray) {
        val pixels = frame.pixels
        for (i in pixels.indices) {
            val argb = pixels[i]
            pixels[i] = (argb and ALPHA_MASK) or
                (lut[(argb shr 16) and 0xFF] shl 16) or
                (lut[(argb shr 8) and 0xFF] shl 8) or
                lut[argb and 0xFF]
        }
    }

    private fun applyChannelLuts(frame: Frame, red: IntArray, green: IntArray, blue: IntArray) {
        val pixels = frame.pixels
        for (i in pixels.indices) {
            val argb = pixels[i]
            pixels[i] = (argb and ALPHA_MASK) or
                (red[(argb shr 16) and 0xFF] shl 16) or
                (green[(argb shr 8) and 0xFF] shl 8) or
                blue[argb and 0xFF]
        }
    }

    private fun smartAdjust(frame: Frame, strengthPercent: Float, balance: Float) {
        val strength = (strengthPercent / 100f).coerceIn(0f, 1f)
        if (strength <= 0f) return
        val histogram = IntArray(256)
        val pixels = frame.pixels
        for (pixel in pixels) histogram[lumaOf(pixel)]++

        fun percentile(fraction: Float): Int {
            val target = max(1, (pixels.size * fraction).roundToInt())
            var seen = 0
            for (level in 0..255) {
                seen += histogram[level]
                if (seen >= target) return level
            }
            return 255
        }

        var low = percentile(0.005f)
        var high = percentile(0.995f)
        if (high - low < 8) {
            low = max(0, low - 4)
            high = min(255, high + 4)
        }
        if (high <= low) return

        // Positive balance brightens the midtones; negative balance deepens them.
        val gamma = 2f.pow((balance / 100f).coerceIn(-1f, 1f))
        val lut = IntArray(256) { value ->
            val normalised = ((value - low).toFloat() / (high - low)).coerceIn(0f, 1f)
            val stretched = normalised.pow(1f / gamma) * 255f
            (value + (stretched - value) * strength).roundToInt().coerceIn(0, 255)
        }
        applyLut(frame, lut)
    }

    // ---------- spatial operations ----------

    private fun unsharpMask(frame: Frame, radius: Int, amount: Float, threshold: Float) {
        if (amount <= 0f || frame.pixels.isEmpty()) return
        val blurred = IntArray(frame.pixels.size)
        boxBlur(frame.pixels, frame.width, frame.height, radius, blurred)
        val pixels = frame.pixels
        for (i in pixels.indices) {
            val argb = pixels[i]
            val originalAlpha = argb and ALPHA_MASK
            val br = (blurred[i] shr 16) and 0xFF
            val bg = (blurred[i] shr 8) and 0xFF
            val bb = blurred[i] and 0xFF
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            val dr = (r - br).toFloat()
            val dg = (g - bg).toFloat()
            val db = (b - bb).toFloat()
            if (abs(dr) <= threshold && abs(dg) <= threshold && abs(db) <= threshold) continue
            val nr = (r + dr * amount).roundToInt().coerceIn(0, 255)
            val ng = (g + dg * amount).roundToInt().coerceIn(0, 255)
            val nb = (b + db * amount).roundToInt().coerceIn(0, 255)
            pixels[i] = originalAlpha or (nr shl 16) or (ng shl 8) or nb
        }
    }

    private fun denoise(frame: Frame, radius: Int, strength: Float) {
        if (strength <= 0f || frame.pixels.isEmpty()) return
        val blurred = IntArray(frame.pixels.size)
        boxBlur(frame.pixels, frame.width, frame.height, radius, blurred)
        val pixels = frame.pixels
        val mix = strength.coerceIn(0f, 1f)
        for (i in pixels.indices) {
            val argb = pixels[i]
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            val br = (blurred[i] shr 16) and 0xFF
            val bg = (blurred[i] shr 8) and 0xFF
            val bb = blurred[i] and 0xFF
            val nr = (r + (br - r) * mix).roundToInt().coerceIn(0, 255)
            val ng = (g + (bg - g) * mix).roundToInt().coerceIn(0, 255)
            val nb = (b + (bb - b) * mix).roundToInt().coerceIn(0, 255)
            pixels[i] = (argb and ALPHA_MASK) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /**
     * A separable box blur with a sliding window, so the cost is the same for radius 1 and
     * radius 10. Edges clamp to the nearest pixel.
     */
    private fun boxBlur(source: IntArray, width: Int, height: Int, radius: Int, out: IntArray) {
        if (width <= 0 || height <= 0) return
        if (radius <= 0) {
            source.copyInto(out)
            return
        }
        val diameter = radius * 2 + 1
        val temp = IntArray(source.size)

        for (y in 0 until height) {
            val row = y * width
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            for (offset in -radius..radius) {
                val pixel = source[row + offset.coerceIn(0, width - 1)]
                a += (pixel ushr 24).toLong()
                r += ((pixel shr 16) and 0xFF).toLong()
                g += ((pixel shr 8) and 0xFF).toLong()
                b += (pixel and 0xFF).toLong()
            }
            for (x in 0 until width) {
                temp[row + x] =
                    (((a / diameter).toInt() and 0xFF) shl 24) or
                    (((r / diameter).toInt() and 0xFF) shl 16) or
                    (((g / diameter).toInt() and 0xFF) shl 8) or
                    (((b / diameter).toInt() and 0xFF))
                val leaving = source[row + (x - radius).coerceIn(0, width - 1)]
                val entering = source[row + (x + radius + 1).coerceIn(0, width - 1)]
                a += (entering ushr 24).toLong() - (leaving ushr 24).toLong()
                r += ((entering shr 16) and 0xFF).toLong() - ((leaving shr 16) and 0xFF).toLong()
                g += ((entering shr 8) and 0xFF).toLong() - ((leaving shr 8) and 0xFF).toLong()
                b += (entering and 0xFF).toLong() - (leaving and 0xFF).toLong()
            }
        }

        for (x in 0 until width) {
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            for (offset in -radius..radius) {
                val pixel = temp[offset.coerceIn(0, height - 1) * width + x]
                a += (pixel ushr 24).toLong()
                r += ((pixel shr 16) and 0xFF).toLong()
                g += ((pixel shr 8) and 0xFF).toLong()
                b += (pixel and 0xFF).toLong()
            }
            for (y in 0 until height) {
                out[y * width + x] =
                    (((a / diameter).toInt() and 0xFF) shl 24) or
                    (((r / diameter).toInt() and 0xFF) shl 16) or
                    (((g / diameter).toInt() and 0xFF) shl 8) or
                    (((b / diameter).toInt() and 0xFF))
                val leaving = temp[(y - radius).coerceIn(0, height - 1) * width + x]
                val entering = temp[(y + radius + 1).coerceIn(0, height - 1) * width + x]
                a += (entering ushr 24).toLong() - (leaving ushr 24).toLong()
                r += ((entering shr 16) and 0xFF).toLong() - ((leaving shr 16) and 0xFF).toLong()
                g += ((entering shr 8) and 0xFF).toLong() - ((leaving shr 8) and 0xFF).toLong()
                b += (entering and 0xFF).toLong() - (leaving and 0xFF).toLong()
            }
        }
    }

    private fun edgeDetect(frame: Frame, gain: Float): Frame {
        val width = frame.width
        val height = frame.height
        if (width == 0 || height == 0) return frame
        val luma = ByteArray(width * height)
        for (i in luma.indices) luma[i] = lumaOf(frame.pixels[i]).toByte()
        val out = IntArray(frame.pixels.size)
        for (y in 0 until height) {
            val rowAbove = max(0, y - 1) * width
            val row = y * width
            val rowBelow = min(height - 1, y + 1) * width
            for (x in 0 until width) {
                val columnLeft = max(0, x - 1)
                val columnRight = min(width - 1, x + 1)
                val topLeft = luma[rowAbove + columnLeft].toInt() and 0xFF
                val top = luma[rowAbove + x].toInt() and 0xFF
                val topRight = luma[rowAbove + columnRight].toInt() and 0xFF
                val left = luma[row + columnLeft].toInt() and 0xFF
                val right = luma[row + columnRight].toInt() and 0xFF
                val bottomLeft = luma[rowBelow + columnLeft].toInt() and 0xFF
                val bottom = luma[rowBelow + x].toInt() and 0xFF
                val bottomRight = luma[rowBelow + columnRight].toInt() and 0xFF

                val gx = -topLeft - 2 * left - bottomLeft + topRight + 2 * right + bottomRight
                val gy = -topLeft - 2 * top - topRight + bottomLeft + 2 * bottom + bottomRight
                val magnitude = sqrt((gx * gx + gy * gy).toFloat()) * gain
                val value = magnitude.roundToInt().coerceIn(0, 255)
                out[y * width + x] = (frame.pixels[y * width + x] and ALPHA_MASK) or
                    (value shl 16) or (value shl 8) or value
            }
        }
        return Frame(width, height, out)
    }

    private fun pixelate(frame: Frame, block: Int): Frame {
        val width = frame.width
        val height = frame.height
        val out = IntArray(frame.pixels.size)
        for (blockY in 0 until height step block) {
            for (blockX in 0 until width step block) {
                var a = 0L
                var r = 0L
                var g = 0L
                var b = 0L
                var count = 0
                val maxY = min(blockY + block, height)
                val maxX = min(blockX + block, width)
                for (y in blockY until maxY) {
                    for (x in blockX until maxX) {
                        val pixel = frame.pixels[y * width + x]
                        a += (pixel ushr 24).toLong()
                        r += ((pixel shr 16) and 0xFF).toLong()
                        g += ((pixel shr 8) and 0xFF).toLong()
                        b += (pixel and 0xFF).toLong()
                        count++
                    }
                }
                val average = (((a / count).toInt() and 0xFF) shl 24) or
                    (((r / count).toInt() and 0xFF) shl 16) or
                    (((g / count).toInt() and 0xFF) shl 8) or
                    ((b / count).toInt() and 0xFF)
                for (y in blockY until maxY) {
                    for (x in blockX until maxX) out[y * width + x] = average
                }
            }
        }
        return Frame(width, height, out)
    }

    private fun rotateFrame(frame: Frame, mode: Int): Frame {
        if (mode == 0) return frame
        val width = frame.width
        val height = frame.height
        val pixels = frame.pixels
        return when (mode) {
            1 -> { // 90° clockwise
                val out = IntArray(pixels.size)
                for (y in 0 until height) for (x in 0 until width) {
                    out[x * height + (height - 1 - y)] = pixels[y * width + x]
                }
                Frame(height, width, out)
            }

            2 -> { // 180°
                val out = IntArray(pixels.size)
                for (i in pixels.indices) out[pixels.size - 1 - i] = pixels[i]
                Frame(width, height, out)
            }

            3 -> { // 90° counter-clockwise
                val out = IntArray(pixels.size)
                for (y in 0 until height) for (x in 0 until width) {
                    out[(width - 1 - x) * height + y] = pixels[y * width + x]
                }
                Frame(height, width, out)
            }

            4 -> { // flip horizontal
                val out = IntArray(pixels.size)
                for (y in 0 until height) for (x in 0 until width) {
                    out[y * width + (width - 1 - x)] = pixels[y * width + x]
                }
                Frame(width, height, out)
            }

            else -> { // flip vertical
                val out = IntArray(pixels.size)
                for (y in 0 until height) {
                    val sourceRow = y * width
                    val targetRow = (height - 1 - y) * width
                    pixels.copyInto(out, targetRow, sourceRow, sourceRow + width)
                }
                Frame(width, height, out)
            }
        }
    }

    private fun lumaOf(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 77 + g * 150 + b * 29) shr 8
    }
}
