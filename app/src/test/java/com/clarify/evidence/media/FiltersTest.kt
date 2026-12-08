package com.clarify.evidence.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FiltersTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun red(pixel: Int): Int = (pixel shr 16) and 0xFF
    private fun green(pixel: Int): Int = (pixel shr 8) and 0xFF
    private fun blue(pixel: Int): Int = pixel and 0xFF

    private fun frame(width: Int, height: Int, fill: (Int, Int) -> Int): Frame {
        val pixels = IntArray(width * height) { index -> fill(index % width, index / width) }
        return Frame(width, height, pixels)
    }

    private fun instance(type: FilterType, vararg overrides: Pair<String, Float>): FilterInstance =
        FilterInstance.create(type).copy(params = type.defaults() + overrides)

    private fun run(input: Frame, vararg filters: FilterInstance): Frame =
        FilterEngine.apply(input, filters.toList())

    @Test
    fun invertReversesEachChannelAndKeepsAlpha() {
        val output = run(
            frame(1, 1) { _, _ -> rgb(10, 20, 30) },
            instance(FilterType.INVERT)
        )
        val pixel = output.pixels.single()
        assertEquals(245, red(pixel))
        assertEquals(235, green(pixel))
        assertEquals(225, blue(pixel))
        assertEquals(0xFF, (pixel ushr 24) and 0xFF)
    }

    @Test
    fun grayscaleProducesEqualChannels() {
        val output = run(
            frame(1, 1) { _, _ -> rgb(255, 0, 0) },
            instance(FilterType.GRAYSCALE)
        )
        val pixel = output.pixels.single()
        assertEquals(red(pixel), green(pixel))
        assertEquals(green(pixel), blue(pixel))
        assertTrue(red(pixel) in 60..90)
    }

    @Test
    fun exposureScalesAndClips() {
        val output = run(
            frame(2, 1) { x, _ -> if (x == 0) rgb(100, 100, 100) else rgb(200, 200, 200) },
            instance(FilterType.EXPOSURE, "ev" to 1f)
        )
        assertEquals(200, red(output.pixels[0]))
        assertEquals(255, red(output.pixels[1]))
    }

    @Test
    fun rotate90ClockwiseMapsAStripCorrectly() {
        val input = frame(2, 1) { x, _ -> if (x == 0) rgb(255, 0, 0) else rgb(0, 0, 255) }
        val clockwise = run(input, instance(FilterType.ROTATE, "mode" to 1f))
        assertEquals(1, clockwise.width)
        assertEquals(2, clockwise.height)
        assertEquals(255, red(clockwise.pixels[0]))
        assertEquals(255, blue(clockwise.pixels[1]))

        val counterClockwise = run(
            frame(2, 1) { x, _ -> if (x == 0) rgb(255, 0, 0) else rgb(0, 0, 255) },
            instance(FilterType.ROTATE, "mode" to 3f)
        )
        assertEquals(255, blue(counterClockwise.pixels[0]))
        assertEquals(255, red(counterClockwise.pixels[1]))
    }

    @Test
    fun disabledFilterIsSkipped() {
        val output = run(
            frame(1, 1) { _, _ -> rgb(10, 20, 30) },
            instance(FilterType.BRIGHTNESS_CONTRAST, "brightness" to 50f).copy(enabled = false)
        )
        assertEquals(10, red(output.pixels.single()))
    }

    @Test
    fun chainOrderChangesTheResult() {
        val brightnessThenInvert = run(
            frame(1, 1) { _, _ -> rgb(10, 20, 30) },
            instance(FilterType.BRIGHTNESS_CONTRAST, "brightness" to 100f),
            instance(FilterType.INVERT)
        )
        assertEquals(0, red(brightnessThenInvert.pixels.single()))

        val invertThenBrightness = run(
            frame(1, 1) { _, _ -> rgb(10, 20, 30) },
            instance(FilterType.INVERT),
            instance(FilterType.BRIGHTNESS_CONTRAST, "brightness" to 100f)
        )
        assertEquals(255, red(invertThenBrightness.pixels.single()))
    }

    @Test
    fun levelsAtExtremesStaysFiniteAndBlack() {
        val output = run(
            frame(1, 1) { _, _ -> rgb(128, 128, 128) },
            instance(
                FilterType.LEVELS,
                "black" to 100f,
                "white" to 100f,
                "gamma" to 1f
            )
        )
        val pixel = output.pixels.single()
        assertEquals(0, red(pixel))
        assertEquals(0, green(pixel))
        assertEquals(0, blue(pixel))
    }

    @Test
    fun pixelateMakesEachBlockUniform() {
        val output = run(
            frame(4, 4) { x, y -> rgb(x * 10, y * 10, 0) },
            instance(FilterType.PIXELATE, "block" to 2f)
        )
        assertEquals(red(output.pixels[0]), red(output.pixels[1]))
        assertEquals(red(output.pixels[2]), red(output.pixels[3]))
        assertNotEquals(red(output.pixels[0]), red(output.pixels[2]))
        assertEquals(green(output.pixels[0]), green(output.pixels[4]))
    }

    @Test
    fun denoiseAveragesTowardNeighbours() {
        val output = run(
            frame(3, 3) { x, y -> if (x == 1 && y == 1) rgb(255, 255, 255) else rgb(0, 0, 0) },
            instance(FilterType.DENOISE, "radius" to 1f, "strength" to 100f)
        )
        val center = output.pixels[4]
        assertTrue("centre should be dimmed, was ${red(center)}", red(center) in 20..40)
        assertEquals(red(center), green(center))
    }

    @Test
    fun smartAdjustOnAFlatFrameIsStable() {
        val output = run(
            frame(8, 8) { _, _ -> rgb(128, 128, 128) },
            instance(FilterType.SMART_ADJUST)
        )
        for (pixel in output.pixels) {
            assertTrue(red(pixel) in 120..135)
            assertTrue(green(pixel) in 120..135)
            assertTrue(blue(pixel) in 120..135)
        }
    }

    @Test
    fun unsharpMaskLeavesAFlatFrameUnchanged() {
        val output = run(
            frame(5, 5) { _, _ -> rgb(90, 90, 90) },
            instance(FilterType.UNSHARP, "radius" to 2f, "amount" to 200f, "threshold" to 0f)
        )
        assertTrue(output.pixels.all { it == rgb(90, 90, 90) })
    }
}
