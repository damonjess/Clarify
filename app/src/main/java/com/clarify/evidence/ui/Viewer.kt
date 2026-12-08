package com.clarify.evidence.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clarify.evidence.media.Annotation
import com.clarify.evidence.media.AnnotationKind
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The viewer: a zoomable source/output comparison surface with a non-destructive annotation
 * overlay. Zoom is relative to the worked preview, not to source pixels: the "pixel" control maps
 * one preview pixel to one screen pixel. The top tab says PREVIEW for that reason.
 */
@Composable
fun ViewerPane(
    source: Bitmap?,
    output: Bitmap?,
    exhibitName: String,
    showInput: Boolean,
    compareMode: CompareMode,
    difference: Bitmap?,
    differenceNote: String?,
    blinkMs: Int,
    wipe: Float,
    overlay: Float,
    annotations: List<Annotation>,
    annotationTool: AnnotationTool,
    loading: Boolean,
    rendering: Boolean,
    frameMs: Long?,
    onAddAnnotation: (AnnotationKind, Offset, Offset) -> Unit,
    onRequestText: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val single = if (showInput) source else (output ?: source)
    val reference = when (compareMode) {
        CompareMode.SINGLE -> single
        CompareMode.BLINK -> if (source != null) source else output
        else -> output ?: source
    }
    // Zoom and pan are tied to the frame and mode. A Rotate filter or a mode change should not
    // inherit a transform that leaves the new frame off-centre.
    val bitmapWidth = reference?.width ?: 0
    val bitmapHeight = reference?.height ?: 0
    var zoom by remember(
        exhibitName,
        bitmapWidth,
        bitmapHeight,
        compareMode,
        annotationTool,
        showInput
    ) { mutableFloatStateOf(1f) }
    var pan by remember(
        exhibitName,
        bitmapWidth,
        bitmapHeight,
        compareMode,
        annotationTool,
        showInput
    ) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var blinkSource by remember { mutableStateOf(false) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }

    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(pan)
    val latestSingle by rememberUpdatedState(single)
    val latestOnAddAnnotation by rememberUpdatedState(onAddAnnotation)
    val latestOnRequestText by rememberUpdatedState(onRequestText)

    val fitScale = if (reference != null && reference.width > 0 && reference.height > 0 &&
        viewport.width > 0 && viewport.height > 0
    ) {
        min(
            viewport.width.toFloat() / reference.width,
            viewport.height.toFloat() / reference.height
        ).coerceAtLeast(0.0001f)
    } else {
        1f
    }

    fun setZoom(requested: Float) {
        val target = requested.coerceIn(1f, 12f)
        zoom = target
        val maxX = (viewport.width * (target - 1f)) / 2f
        val maxY = (viewport.height * (target - 1f)) / 2f
        pan = Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
    }

    LaunchedEffect(annotationTool) {
        dragStart = null
        dragCurrent = null
    }

    LaunchedEffect(compareMode, blinkMs) {
        if (compareMode != CompareMode.BLINK) {
            blinkSource = false
            return@LaunchedEffect
        }
        blinkSource = false
        while (true) {
            kotlinx.coroutines.delay(blinkMs.toLong().coerceIn(200L, 2000L))
            blinkSource = !blinkSource
        }
    }

    Column(modifier = modifier.background(Workbench.Viewer)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(Workbench.Chrome)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .height(24.dp)
                    .background(Workbench.Viewer)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    annotationTool != AnnotationTool.OFF -> Workbench.Accent
                                    compareMode != CompareMode.SINGLE -> Workbench.Accent
                                    showInput -> Workbench.Warning
                                    else -> Workbench.Good
                                }
                            )
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            annotationTool != AnnotationTool.OFF ->
                                "ANNOTATE · ${annotationTool.label.uppercase()}"
                            compareMode != CompareMode.SINGLE ->
                                "COMPARE · ${compareMode.label.uppercase()}"
                            showInput -> "CHAIN 1 · INPUT"
                            else -> "CHAIN 1 · OUTPUT"
                        },
                        fontSize = 8.5.sp,
                        letterSpacing = 0.7.sp,
                        color = Workbench.Text,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            WbTag(
                when {
                    annotationTool != AnnotationTool.OFF -> "ANNOTATE"
                    compareMode != CompareMode.SINGLE -> "SOURCE ↔ OUTPUT"
                    showInput -> "SHOW INPUT"
                    else -> "PREVIEW"
                },
                when {
                    annotationTool != AnnotationTool.OFF -> Workbench.Accent
                    compareMode != CompareMode.SINGLE -> Workbench.Accent
                    showInput -> Workbench.Warning
                    else -> Workbench.Faint
                }
            )
            Spacer(Modifier.width(6.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Workbench.Viewer)
                .clipToBounds()
                .onSizeChanged { viewport = it }
                .semantics { contentDescription = "Viewer for $exhibitName" },
            contentAlignment = Alignment.Center
        ) {
            if (reference != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (annotationTool == AnnotationTool.OFF) {
                                Modifier
                                    .pointerInput(reference) {
                                        detectTransformGestures { _, gesturePan, gestureZoom, _ ->
                                            val next = (zoom * gestureZoom).coerceIn(1f, 12f)
                                            val boundX = (size.width * (next - 1f)) / 2f
                                            val boundY = (size.height * (next - 1f)) / 2f
                                            zoom = next
                                            pan = Offset(
                                                (pan.x + gesturePan.x).coerceIn(-boundX, boundX),
                                                (pan.y + gesturePan.y).coerceIn(-boundY, boundY)
                                            )
                                        }
                                    }
                                    .pointerInput(reference) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                zoom = 1f
                                                pan = Offset.Zero
                                            }
                                        )
                                    }
                            } else {
                                Modifier.pointerInput(annotationTool, reference) {
                                    if (annotationTool == AnnotationTool.TEXT) {
                                        detectTapGestures { position ->
                                            latestOnRequestText(
                                                normalizedPoint(
                                                    position,
                                                    size,
                                                    latestSingle,
                                                    latestZoom,
                                                    latestPan
                                                )
                                            )
                                        }
                                    } else {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val start = normalizedPoint(
                                                down.position,
                                                size,
                                                latestSingle,
                                                latestZoom,
                                                latestPan
                                            )
                                            down.consume()
                                            dragStart = start
                                            dragCurrent = start
                                            var end = start
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull() ?: break
                                                if (!change.pressed) break
                                                end = normalizedPoint(
                                                    change.position,
                                                    size,
                                                    latestSingle,
                                                    latestZoom,
                                                    latestPan
                                                )
                                                dragCurrent = end
                                                change.consume()
                                            }
                                            dragStart = null
                                            dragCurrent = null
                                            val distance = (end - start).getDistance()
                                            if (distance > 0.004f) {
                                                latestOnAddAnnotation(annotationTool.toKind(), start, end)
                                            }
                                        }
                                    }
                                }
                            }
                        )
                ) {
                    val full = Rect(0f, 0f, size.width, size.height)
                    when (compareMode) {
                        CompareMode.SINGLE -> {
                            val image = latestSingle ?: return@Canvas
                            val rect = imageRect(image, full, zoom, pan)
                            drawBitmapIn(image, rect)
                            if (annotations.isNotEmpty() && !showInput) {
                                drawAnnotations(annotations, rect, image.width, image.height)
                            }
                            val start = dragStart
                            val current = dragCurrent
                            if (start != null && current != null &&
                                annotationTool != AnnotationTool.OFF &&
                                annotationTool != AnnotationTool.TEXT
                            ) {
                                drawAnnotations(
                                    listOf(
                                        Annotation(
                                            id = "draft",
                                            kind = annotationTool.toKind(),
                                            startX = start.x,
                                            startY = start.y,
                                            endX = current.x,
                                            endY = current.y
                                        )
                                    ),
                                    rect,
                                    image.width,
                                    image.height
                                )
                            }
                        }

                        CompareMode.SIDE -> {
                            val half = size.width / 2f
                            val leftRect = imageRect(
                                source ?: output ?: return@Canvas,
                                Rect(0f, 0f, half, size.height),
                                zoom,
                                pan
                            )
                            val rightRect = imageRect(
                                output ?: source ?: return@Canvas,
                                Rect(half, 0f, size.width, size.height),
                                zoom,
                                pan
                            )
                            clipRect(0f, 0f, half, size.height) {
                                (source ?: output)?.let { drawBitmapIn(it, leftRect) }
                            }
                            clipRect(half, 0f, size.width, size.height) {
                                (output ?: source)?.let { drawBitmapIn(it, rightRect) }
                            }
                            drawLine(
                                Workbench.BorderStrong,
                                Offset(half, 0f),
                                Offset(half, size.height),
                                1.dp.toPx()
                            )
                        }

                        CompareMode.BLINK -> {
                            val frame = if (blinkSource) source else output
                            val image = frame ?: source ?: output ?: return@Canvas
                            drawBitmapIn(image, imageRect(image, full, zoom, pan))
                        }

                        CompareMode.DIFFERENCE -> {
                            val image = difference
                            if (image != null) {
                                drawBitmapIn(image, imageRect(image, full, zoom, pan))
                            } else {
                                val fallback = output ?: source
                                if (fallback != null) {
                                    drawBitmapIn(fallback, imageRect(fallback, full, zoom, pan))
                                }
                            }
                        }

                        CompareMode.WIPE -> {
                            val base = output ?: source ?: return@Canvas
                            val input = source ?: base
                            val outputRect = imageRect(base, full, zoom, pan)
                            val inputRect = imageRect(input, full, zoom, pan)
                            drawBitmapIn(base, outputRect)
                            clipRect(0f, 0f, size.width * wipe.coerceIn(0f, 1f), size.height) {
                                drawBitmapIn(input, inputRect)
                            }
                            val x = size.width * wipe.coerceIn(0f, 1f)
                            drawLine(Workbench.Warning, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                        }

                        CompareMode.OVERLAY -> {
                            val base = output ?: source ?: return@Canvas
                            val input = source ?: base
                            drawBitmapIn(base, imageRect(base, full, zoom, pan))
                            drawBitmapIn(
                                input,
                                imageRect(input, full, zoom, pan),
                                alpha = overlay.coerceIn(0f, 1f)
                            )
                        }
                    }
                }

                when (compareMode) {
                    CompareMode.SIDE, CompareMode.WIPE -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(start = 6.dp, end = 6.dp, top = 32.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        WbTag("SOURCE", Workbench.Warning)
                        WbTag("OUTPUT", Workbench.Accent)
                    }

                    CompareMode.BLINK -> WbTag(
                        if (blinkSource) "SOURCE" else "OUTPUT",
                        if (blinkSource) Workbench.Warning else Workbench.Accent,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    )

                    CompareMode.DIFFERENCE -> WbTag(
                        "DIFFERENCE",
                        Workbench.Accent,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    )

                    CompareMode.OVERLAY -> WbTag(
                        "INPUT ${(overlay.coerceIn(0f, 1f) * 100).roundToInt()}%",
                        Workbench.Warning,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    )

                    CompareMode.SINGLE -> Unit
                }

                differenceNote?.let { note ->
                    if (compareMode == CompareMode.DIFFERENCE) {
                        Text(
                            note,
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Workbench.Warning,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(7.dp)
                        )
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WbIcon(WbGlyph.IMAGE, size = 26.dp, tint = Workbench.Faint)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (loading) "DECODING SOURCE…" else "NO PREVIEW FOR THIS FILE",
                        fontSize = 9.sp,
                        letterSpacing = 1.sp,
                        color = Workbench.Muted
                    )
                }
            }

            if (loading || rendering) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .background(Workbench.Panel.copy(alpha = 0.92f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        strokeWidth = 1.5.dp,
                        color = Workbench.Accent
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (loading) "DECODING…" else "RENDERING CHAIN…",
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Workbench.Muted
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 5.dp, vertical = 3.dp)
            ) {
                Text(
                    exhibitName,
                    fontSize = 8.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Workbench.Text,
                    maxLines = 1
                )
                frameMs?.let {
                    Text(
                        timecode(it),
                        fontSize = 8.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Workbench.Muted
                    )
                }
            }

            if (showInput && compareMode == CompareMode.SINGLE) {
                Text(
                    if (annotations.isEmpty()) "INPUT · NO FILTERS"
                    else "INPUT · NO FILTERS · MARKS HIDDEN",
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Workbench.Warning,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                )
            }

            if (annotationTool != AnnotationTool.OFF && !showInput) {
                Text(
                    when (annotationTool) {
                        AnnotationTool.TEXT -> "ANNOTATION MODE · TAP TO PLACE LABEL"
                        AnnotationTool.MEASURE -> "ANNOTATION MODE · DRAG TO MEASURE"
                        else -> "ANNOTATION MODE · DRAG ON IMAGE"
                    },
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Workbench.Accent,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(Workbench.Chrome)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ViewerControl(WbGlyph.FIT, "Fit", active = zoom <= 1.001f) { setZoom(1f) }
            ViewerControl(WbGlyph.FIT, "Pixel") { setZoom(1f / fitScale) }
            ViewerControl(WbGlyph.ZOOM_OUT, "Out") { setZoom(zoom / 1.5f) }
            ViewerControl(WbGlyph.ZOOM_IN, "In") { setZoom(zoom * 1.5f) }
            Spacer(Modifier.weight(1f))
            Text(
                text = "×${String.format(Locale.US, "%.1f", zoom)} · ${if (zoom <= 1.001f) "FIT" else "PREVIEW"}",
                fontSize = 8.5.sp,
                fontFamily = FontFamily.Monospace,
                color = Workbench.Muted
            )
            Spacer(Modifier.width(6.dp))
        }
    }
}

private fun imageRect(bitmap: Bitmap, area: Rect, zoom: Float, pan: Offset): Rect {
    if (bitmap.width <= 0 || bitmap.height <= 0 || area.width <= 0f || area.height <= 0f) {
        return area
    }
    val fit = min(area.width / bitmap.width, area.height / bitmap.height)
        .coerceAtLeast(0.0001f)
    val scale = fit * zoom
    val width = bitmap.width * scale
    val height = bitmap.height * scale
    val center = area.center + pan
    return Rect(
        center.x - width / 2f,
        center.y - height / 2f,
        center.x + width / 2f,
        center.y + height / 2f
    )
}

private fun normalizedPoint(
    position: Offset,
    size: IntSize,
    bitmap: Bitmap?,
    zoom: Float,
    pan: Offset
): Offset {
    if (bitmap == null || size.width <= 0 || size.height <= 0) return Offset.Zero
    val rect = imageRect(bitmap, Rect(0f, 0f, size.width.toFloat(), size.height.toFloat()), zoom, pan)
    if (rect.width <= 0f || rect.height <= 0f) return Offset.Zero
    return Offset(
        ((position.x - rect.left) / rect.width).coerceIn(0f, 1f),
        ((position.y - rect.top) / rect.height).coerceIn(0f, 1f)
    )
}

private fun AnnotationTool.toKind(): AnnotationKind = when (this) {
    AnnotationTool.ARROW -> AnnotationKind.ARROW
    AnnotationTool.BOX -> AnnotationKind.BOX
    AnnotationTool.TEXT, AnnotationTool.OFF -> AnnotationKind.TEXT
    AnnotationTool.MEASURE -> AnnotationKind.MEASURE
}

private fun DrawScope.drawBitmapIn(bitmap: Bitmap, rect: Rect, alpha: Float = 1f) {
    drawImage(
        image = bitmap.asImageBitmap(),
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bitmap.width, bitmap.height),
        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
        dstSize = IntSize(
            rect.width.roundToInt().coerceAtLeast(1),
            rect.height.roundToInt().coerceAtLeast(1)
        ),
        alpha = alpha.coerceIn(0f, 1f),
        filterQuality = FilterQuality.Medium
    )
}

private fun DrawScope.drawAnnotations(
    annotations: List<Annotation>,
    image: Rect,
    imageWidth: Int,
    imageHeight: Int
) {
    val ink = Color(0xFFFFC857)
    val shadow = Color(0xCC000000)
    val lineWidth = 2.dp.toPx()
    val shadowWidth = 3.5.dp.toPx()

    annotations.forEach { annotation ->
        val start = Offset(
            image.left + annotation.startX.coerceIn(0f, 1f) * image.width,
            image.top + annotation.startY.coerceIn(0f, 1f) * image.height
        )
        val end = Offset(
            image.left + annotation.endX.coerceIn(0f, 1f) * image.width,
            image.top + annotation.endY.coerceIn(0f, 1f) * image.height
        )
        val topLeft = Offset(min(start.x, end.x), min(start.y, end.y))
        val bottomRight = Offset(
            maxOf(start.x, end.x),
            maxOf(start.y, end.y)
        )

        when (annotation.kind) {
            AnnotationKind.ARROW -> {
                drawLine(shadow, start, end, shadowWidth)
                drawLine(ink, start, end, lineWidth)
                val angle = atan2(end.y - start.y, end.x - start.x)
                val head = 9.dp.toPx()
                val left = Offset(
                    end.x - head * cos(angle - 0.45f),
                    end.y - head * sin(angle - 0.45f)
                )
                val right = Offset(
                    end.x - head * cos(angle + 0.45f),
                    end.y - head * sin(angle + 0.45f)
                )
                drawLine(shadow, end, left, shadowWidth)
                drawLine(shadow, end, right, shadowWidth)
                drawLine(ink, end, left, lineWidth)
                drawLine(ink, end, right, lineWidth)
            }

            AnnotationKind.BOX -> {
                drawRect(
                    shadow,
                    topLeft = topLeft,
                    size = androidx.compose.ui.geometry.Size(
                        bottomRight.x - topLeft.x,
                        bottomRight.y - topLeft.y
                    ),
                    style = Stroke(shadowWidth + 1.dp.toPx())
                )
                drawRect(
                    ink,
                    topLeft = topLeft,
                    size = androidx.compose.ui.geometry.Size(
                        bottomRight.x - topLeft.x,
                        bottomRight.y - topLeft.y
                    ),
                    style = Stroke(lineWidth)
                )
            }

            AnnotationKind.MEASURE -> {
                drawLine(shadow, start, end, shadowWidth)
                drawLine(ink, start, end, lineWidth)
                drawCircle(shadow, 4.dp.toPx(), start)
                drawCircle(ink, 2.5.dp.toPx(), start)
                drawCircle(shadow, 4.dp.toPx(), end)
                drawCircle(ink, 2.5.dp.toPx(), end)
                val label = "${annotation.lengthPx(imageWidth, imageHeight).roundToInt()} px"
                drawInkLabel(label, Offset((start.x + end.x) / 2f, (start.y + end.y) / 2f - 8.dp.toPx()))
            }

            AnnotationKind.TEXT -> {
                if (annotation.text.isNotBlank()) {
                    drawInkLabel(annotation.text, start)
                }
            }
        }
    }
}

private fun DrawScope.drawInkLabel(text: String, anchor: Offset) {
    val native = drawContext.canvas.nativeCanvas
    val textPaint = Paint().apply {
        color = 0xFFFFD166.toInt()
        textSize = 10.sp.toPx()
        isAntiAlias = true
        typeface = Typeface.DEFAULT_BOLD
    }
    val backgroundPaint = Paint().apply {
        color = 0xCC000000.toInt()
    }
    val padding = 3.dp.toPx()
    val width = textPaint.measureText(text)
    val x = anchor.x.coerceIn(padding, (size.width - width - padding).coerceAtLeast(padding))
    val y = anchor.y.coerceIn(textPaint.textSize + padding, (size.height - padding).coerceAtLeast(textPaint.textSize + padding))
    native.drawRect(
        x - padding,
        y - textPaint.textSize - padding,
        x + width + padding,
        y + padding,
        backgroundPaint
    )
    native.drawText(text, x, y, textPaint)
}

@Composable
private fun ViewerControl(
    glyph: WbGlyph,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(if (active) Workbench.AccentDeep else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WbIcon(glyph, size = 13.dp, tint = if (active) Workbench.Accent else Workbench.Muted)
        Spacer(Modifier.width(4.dp))
        Text(
            label.uppercase(),
            fontSize = 7.5.sp,
            letterSpacing = 0.3.sp,
            color = if (active) Workbench.Accent else Workbench.Muted
        )
    }
}
