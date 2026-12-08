package com.clarify.evidence.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareEngineTest {

    @Test
    fun identicalFramesProduceBlackDifference() {
        val frame = intArrayOf(0xFF336699.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        val result = CompareEngine.differencePixels(frame, frame.copyOf(), 4f)!!
        result.forEach { assertEquals(0xFF000000.toInt(), it) }
    }

    @Test
    fun differenceIsPerChannelAndAmplified() {
        val source = intArrayOf(0xFF641400.toInt()) // R=100, G=20, B=0
        val output = intArrayOf(0xFF6E1E0A.toInt()) // R=110, G=30, B=10
        val result = CompareEngine.differencePixels(source, output, 4f)!![0]
        assertEquals(40, (result shr 16) and 0xFF)
        assertEquals(40, (result shr 8) and 0xFF)
        assertEquals(40, result and 0xFF)
        assertEquals(0xFF, (result ushr 24))
    }

    @Test
    fun differenceClampsAtWhite() {
        val result = CompareEngine.differencePixels(
            intArrayOf(0xFF000000.toInt()),
            intArrayOf(0xFFFFFFFF.toInt()),
            32f
        )!![0]
        assertEquals(0xFFFFFFFF.toInt(), result)
    }

    @Test
    fun mismatchedFramesReturnNull() {
        assertNull(CompareEngine.differencePixels(IntArray(2), IntArray(3), 4f))
    }

    @Test
    fun annotationMeasureUsesPreviewDimensions() {
        val annotation = Annotation(
            id = "a",
            kind = AnnotationKind.MEASURE,
            startX = 0f,
            startY = 0f,
            endX = 0.3f,
            endY = 0.4f
        )
        // 0.3 * 300 = 90 px, 0.4 * 400 = 160 px, hypotenuse = 183.6 px.
        assertEquals(183.6f, annotation.lengthPx(300, 400), 0.1f)
        assertTrue(annotation.summary(300, 400).contains("184 px"))
    }

    @Test
    fun videoMarkMatchesTheNearestFrame() {
        val mark = Annotation(
            id = "v",
            kind = AnnotationKind.BOX,
            startX = 0.1f,
            startY = 0.1f,
            endX = 0.2f,
            endY = 0.2f,
            frameMs = 1000L
        )
        assertTrue(mark.isOnFrame(1010L, 30.0))
        assertTrue(!mark.isOnFrame(1040L, 30.0))
        assertTrue(mark.isOnFrame(1080L, 1.0))
    }

    @Test
    fun stillMarkMatchesEveryFrame() {
        val mark = Annotation(
            id = "s",
            kind = AnnotationKind.ARROW,
            startX = 0f,
            startY = 0f,
            endX = 1f,
            endY = 1f
        )
        assertTrue(mark.isOnFrame(0L, null))
        assertTrue(mark.isOnFrame(5000L, 30.0))
    }

    @Test
    fun textAnnotationSummaryIncludesLabel() {
        val annotation = Annotation(
            id = "b",
            kind = AnnotationKind.TEXT,
            startX = 0.5f,
            startY = 0.5f,
            endX = 0.5f,
            endY = 0.5f,
            text = "possible plate"
        )
        assertTrue(annotation.summary(100, 100).contains("possible plate"))
        assertTrue(annotation.summary(100, 100).contains("50%"))
    }
}
