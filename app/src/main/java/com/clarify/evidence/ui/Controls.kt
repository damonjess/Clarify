package com.clarify.evidence.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clarify.evidence.media.FilterParam

/**
 * A slider sized for a dense settings panel: label and value on one line, a thin scrub track below.
 * Touching anywhere on the track jumps to that value; dragging keeps updating while the finger is
 * down. The gesture is written as one loop so it does not fight the settings panel's scroll.
 */
@Composable
fun DenseSlider(
    param: FilterParam,
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    DenseValueSlider(
        label = param.label,
        value = value,
        min = param.min,
        max = param.max,
        enabled = enabled,
        display = { param.format(it) },
        onChange = { onChange(param.clamp(it)) },
        modifier = modifier
    )
}

/** The same dense slider for values that are not a [FilterParam], such as compare settings. */
@Composable
fun DenseValueSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    enabled: Boolean,
    display: (Float) -> String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnChange by rememberUpdatedState(onChange)

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = if (enabled) Workbench.Text else Workbench.Faint,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = display(value),
                fontSize = 10.5.sp,
                fontFamily = Workbench.Monospace,
                color = if (enabled) Workbench.Accent else Workbench.Faint
            )
        }
        Spacer(Modifier.height(1.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value,
                        range = min..max
                    )
                    setProgress { target ->
                        if (!enabled) {
                            false
                        } else {
                            latestOnChange(target.coerceIn(min, max))
                            true
                        }
                    }
                }
                .pointerInput(enabled, min, max) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)

                        fun emitAt(x: Float) {
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            val fraction = (x / width).coerceIn(0f, 1f)
                            latestOnChange(min + fraction * (max - min))
                        }

                        emitAt(down.position.x)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            emitAt(change.position.x)
                            change.consume()
                        }
                    }
                }
        ) {
            val centerY = size.height / 2f
            val track = 3.dp.toPx()
            val span = (max - min).takeIf { it > 0f } ?: 1f
            val fraction = ((value - min) / span).coerceIn(0f, 1f)
            drawLine(
                color = Workbench.BorderStrong,
                start = Offset(0f, centerY),
                end = Offset(size.width, centerY),
                strokeWidth = track,
                cap = StrokeCap.Round
            )
            drawLine(
                color = if (enabled) Workbench.Accent else Workbench.Faint,
                start = Offset(0f, centerY),
                end = Offset(size.width * fraction, centerY),
                strokeWidth = track,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = if (enabled) Workbench.Accent else Workbench.Faint,
                radius = 5.dp.toPx(),
                center = Offset(size.width * fraction, centerY)
            )
            drawCircle(
                color = Workbench.Viewer,
                radius = 2.dp.toPx(),
                center = Offset(size.width * fraction, centerY)
            )
        }
    }
}

/** A wrapped set of choice buttons, used for things like rotation mode. */
@Composable
fun ChoiceGrid(
    param: FilterParam,
    value: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                param.label,
                fontSize = 10.5.sp,
                color = if (enabled) Workbench.Text else Workbench.Faint,
                modifier = Modifier.weight(1f)
            )
            Text(
                param.choices.getOrElse(value) { "—" },
                fontSize = 10.5.sp,
                fontFamily = Workbench.Monospace,
                color = Workbench.Accent
            )
        }
        Spacer(Modifier.height(4.dp))
        param.choices.withIndex().chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row.forEach { entry ->
                    val selected = entry.index == value
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) Workbench.AccentDeep else Workbench.PanelRaised)
                            .border(
                                width = 1.dp,
                                color = if (selected) Workbench.Accent else Workbench.Border,
                                shape = RoundedCornerShape(2.dp)
                            )
                            .clickable(enabled = enabled) { onSelect(entry.index) }
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = entry.value,
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = when {
                                !enabled -> Workbench.Faint
                                selected -> Workbench.Accent
                                else -> Workbench.Muted
                            }
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
