package com.clarify.evidence.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.min

/**
 * The viewer: one chain output on a near-black field, with a zoomable/pannable image, a chain tab
 * and a status overlay. Zoom is relative to the worked preview, not to source pixels: the "pixel"
 * control maps one preview pixel to one screen pixel. The top tab says PREVIEW for that reason.
 */
@Composable
fun ViewerPane(
    bitmap: Bitmap?,
    exhibitName: String,
    bypassed: Boolean,
    loading: Boolean,
    rendering: Boolean,
    frameMs: Long?,
    modifier: Modifier = Modifier
) {
    // Zoom and pan are tied to the current frame dimensions. A Rotate filter changes those
    // dimensions, so the old transform would leave the new frame off-centre; reset it instead.
    val bitmapWidth = bitmap?.width ?: 0
    val bitmapHeight = bitmap?.height ?: 0
    var zoom by remember(exhibitName, bitmapWidth, bitmapHeight) { mutableFloatStateOf(1f) }
    var pan by remember(exhibitName, bitmapWidth, bitmapHeight) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    val fitScale = if (bitmap != null && bitmap.width > 0 && bitmap.height > 0 &&
        viewport.width > 0 && viewport.height > 0
    ) {
        min(
            viewport.width.toFloat() / bitmap.width,
            viewport.height.toFloat() / bitmap.height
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
                    Box(Modifier.size(4.dp).clip(CircleShape).background(Workbench.Good))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "CHAIN 1 · OUTPUT",
                        fontSize = 8.5.sp,
                        letterSpacing = 0.7.sp,
                        color = Workbench.Text
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            WbTag(
                if (bypassed) "SHOW INPUT" else "PREVIEW",
                if (bypassed) Workbench.Warning else Workbench.Faint
            )
            Spacer(Modifier.width(6.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Workbench.Viewer)
                .clipToBounds()
                .onSizeChanged { viewport = it },
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Chain output for $exhibitName",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = zoom,
                            scaleY = zoom,
                            translationX = pan.x,
                            translationY = pan.y
                        )
                        .pointerInput(bitmap) {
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
                        .pointerInput(bitmap) {
                            detectTapGestures(
                                onDoubleTap = {
                                    zoom = 1f
                                    pan = Offset.Zero
                                }
                            )
                        }
                )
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
            ) {
                Text(
                    exhibitName,
                    fontSize = 8.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Workbench.Faint,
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

            if (bypassed) {
                Text(
                    "INPUT · NO FILTERS",
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Workbench.Warning,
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
